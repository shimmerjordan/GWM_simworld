package com.cockpitlab.core.cam;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.cap.CamCmd;
import com.cockpitlab.core.cap.Qnx;
import com.cockpitlab.core.json.Json;

import java.io.IOException;
import java.net.InetAddress;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 环视：车身四周那四个镜头。它们接在仪表系统（QNX）上，安卓这边看不到，要请那边车上自带的录像程序把画面从车里的网线上发过来。
 *
 * 平时什么也不开。有人要看哪一路，才登录进去开哪一路，几秒钟就退出来；没人看了过一会儿停掉，临时文件也删掉。
 * 那边的程序一次最多录半小时，应用突然没了它自己会停；下次启动再去看一眼，还有剩的就停掉。
 *
 * 和 QNX 说话全在一个线程上，所以永远只占一个登录名额。能说的话写死在 CamCmd 里。
 */
final class Around implements AroundFeed.News {
    interface Host {
        /** 出画面了（why 是 null），或者没成。任何线程 */
        void cam(String id, String why);
        /** 能不能用查完了：能用是 null */
        void checked(String why);
    }

    static final int N = AroundPlan.N;
    private static final String[] IDS = {"q4", "q5", "q6", "q7"};
    static final List<Eyes.Cam> LIST = list();
    /**
     * 两种录法。平常用第一种：自己的端口，不写文件。一直没有画面就换第二种：端口和写文件都照同款车上跑通过的样子。
     * 第二种会不会真把录像写进内存还不知道，所以每次只录五分钟。
     */
    private static final int[] PORT = {46104, 46001}, FRAMES = {54000, 9000};
    private static final String TUNE = "/etc/gwalgserver/p02-1/config/avm/camera_info.json";
    /** 安卓模拟器里看到的电脑 */
    private static final String PC = "10.0.2.2";
    /** 登录进去以后最多待这么久；开了一路以后最多等它这么久，看到画面再退出来 */
    private static final long INSIDE = 12000, WATCH = 3000;

    private final Cockpit c;
    private final Host host;
    private final AroundPlan plan = new AroundPlan();
    private final AroundFeed[] feeds = new AroundFeed[N];
    private final Object bell = new Object();
    private boolean rung;
    private Thread worker;
    private volatile boolean checking, over, dead;
    private long overAt;

    /** 下面这些只在干活的线程上用 */
    private Qnx q;
    private long inAt, outAt;
    /** 这次登录看到的、我们自己开的程序 */
    private List<String> ours;
    private int cuts;
    private final int[] how = new int[N];
    private final boolean[] was = new boolean[N], lived = new boolean[N];
    private volatile boolean stay;
    private volatile Lens lens;

    Around(Cockpit c, Host host) {
        this.c = c;
        this.host = host;
        for (int i = 0; i < N; i++) feeds[i] = new AroundFeed(i, this);
        stay = c.prefs.bool("ringStay", false);
        for (int i = 0; i < N; i++) how[i] = (int) c.prefs.num("ringHow", 0) == 1 ? 1 : 0;
        try { lens = Lens.of(Json.obj(c.prefs.raw("ringLens"))); } catch (RuntimeException e) { lens = null; }
        if (c.prefs.raw("ringLeft") == null || c.guard.safeMode()) return;
        // 刚启动时事情多，过一会儿再去看；这期间有人要看哪一路，那一路会先停旧的
        long up = c.pf.up();
        plan.leftover(up + 20000, up + 31 * 60000);
        wake();
    }

    static int index(String id) {
        for (int i = 0; i < N; i++) if (IDS[i].equals(id)) return i;
        return -1;
    }

    private static List<Eyes.Cam> list() {
        List<Eyes.Cam> l = new ArrayList<Eyes.Cam>();
        for (String s : IDS) l.add(new Eyes.Cam(s, "环视 " + Lens.W + "×" + Lens.H, Lens.W, Lens.H));
        return Collections.unmodifiableList(l);
    }

    Lens lens() { Lens l = lens; return l == null ? Lens.CAR : l; }

    // ------------------------------------------------------------ 看

    /** 看一路。给的是压好的 H.264，从完整的一张开始。中间断了重开，还接着给，不会说结束。任何线程 */
    Eyes.Watch watch(int i, final Eyes.Sink to) {
        final AroundFeed f = feeds[i];
        if (!plan.alive(i)) f.ask();
        f.add(to);
        plan.join(i, c.pf.up());
        wake();
        return new Eyes.Watch() {
            private boolean shut;
            @Override public void fresh() { }
            @Override public void close() {
                synchronized (this) { if (shut) return; shut = true; }
                f.remove(to);
                plan.leave(f.i, c.pf.up());
                wake();
            }
        };
    }

    /** 打转向要用的那两路先热着：画面一直收着，不解码 */
    void warm(int i, boolean on) {
        if (i >= 0 && plan.warm(i, on, c.pf.up())) wake();
    }

    /** 这一路现在有画面 */
    boolean alive(int i) { return plan.alive(i); }

    /** 去查一查这台车能不能用，查完告诉 host */
    void check() { checking = true; wake(); }

    boolean checking() { return checking; }

    /** 那边还有我们开的程序，后台服务先别退 */
    boolean busy() { return checking || plan.dirty(); }

    void tick(long up) { for (AroundFeed f : feeds) f.tick(up); }

    /** 这一路现在为什么没有画面，好好的就是 null */
    String why(int i) { return plan.why(i); }

    Map<String, Object> state(int i) {
        Map<String, Object> m = feeds[i].state();
        m.put("on", plan.on(i));
        m.put("live", plan.alive(i));
        m.put("users", plan.users(i));
        m.put("tries", plan.tries(i));
        return m;
    }

    @Override public void heard(AroundFeed f) {
        if (!plan.heard(f.i, c.pf.up())) return;
        wake();
        host.cam(IDS[f.i], null);
    }

    /** 应用要退出了。停掉那边的程序要登录一次，在后台做；来不及做完也不要紧，下次启动会接着停 */
    void stop() {
        if (over) return;
        overAt = System.nanoTime();
        plan.quit();
        for (AroundFeed f : feeds) f.shut();
        over = true;
        synchronized (bell) { rung = true; bell.notifyAll(); }
        if (plan.dirty()) wake();
    }

    /** 仿真器用它模拟断电和崩溃：什么都不收拾 */
    void halt() {
        dead = over = true;
        for (AroundFeed f : feeds) f.shut();
        synchronized (bell) { bell.notifyAll(); }
    }

    // ------------------------------------------------------------ 干活的线程

    private void wake() {
        synchronized (bell) {
            rung = true;
            bell.notifyAll();
            if (worker != null || dead) return;
            worker = new Thread(new Runnable() { @Override public void run() { work(); } }, "around");
            worker.setDaemon(true);
            worker.start();
        }
    }

    private void rest(long ms) {
        synchronized (bell) {
            try { if (!rung && !dead) bell.wait(ms); }
            catch (InterruptedException e) { dead = true; }
            rung = false;
        }
    }

    private final Qnx.Keep keep = new Qnx.Keep() {
        // 退出时只留几秒收拾
        @Override public boolean on() { return !dead && (!over || System.nanoTime() - overAt < 6000000000L); }
    };

    private void work() {
        while (keep.on()) {
            AroundPlan.Job j = null;
            try {
                if (checking && !over) { check(in()); continue; }
                j = plan.next(c.pf.up());
                notice();
                if (j == null) {
                    if (over && !plan.dirty()) break;
                    if (q != null && !linger()) out();
                    // 没有事就一直睡，有人来看会叫醒
                    rest(q != null ? 60 : plan.busy() ? 250 : 0);
                } else if (j.start) start(j.one());
                else finish(j.which);
            } catch (IOException e) { trouble(j, e.getMessage()); }
            catch (RuntimeException e) { trouble(j, "出错了：" + e); }
        }
        out();
    }

    private void trouble(AroundPlan.Job j, String why) {
        long up = c.pf.up();
        boolean inside = q != null;
        out();
        if (over) return;
        if (checking) { checking = false; host.checked(why); return; }
        if (j == null) return;
        if (!j.start) { plan.stuck(up); c.box.warn("环视", "停录像程序没成：" + why); return; }
        // 连都没连上，别的几路也不用再各敲一遍门
        for (int i = 0; i < N; i++) if (i == j.one() || !inside && plan.wanted(i) && !plan.on(i)) { plan.failed(i, why, up); host.cam(IDS[i], why); }
    }

    /** 看看有没有哪一路断了、没开成 */
    private void notice() {
        for (int i = 0; i < N; i++) {
            boolean on = plan.on(i);
            String why = plan.why(i);
            if (was[i] && !on && why != null) lost(i, why);
            if (plan.alive(i) && !lived[i]) works(how[i]);
            lived[i] = plan.alive(i);
            was[i] = on;
        }
    }

    /** 这种录法出画面了：几路都照它来，下次启动也是 */
    private void works(int way) {
        for (int i = 0; i < N; i++) if (!plan.on(i)) how[i] = way;
        if ((int) c.prefs.num("ringHow", 0) != way) c.prefs.set("ringHow", way);
    }

    private void lost(int i, String why) {
        long got = feeds[i].packets(), up = c.pf.up();
        if (lived[i]) {
            // 一退出登录画面就全断，连着两次，那就是它离不开登录：以后开着的时候不退出来
            if (outAt != 0 && up - outAt < AroundPlan.SILENT + 3000 && !stay && !plan.others(i, up) && ++cuts >= 2) {
                stay = true;
                c.prefs.set("ringStay", true);
                plan.fixed(up);
                c.box.warn("环视", "一退出登录画面就断，以后看的时候一直登录着");
            }
        } else if (got == 0) how[i] ^= 1;
        else why = "数据来了，但是拼不出画面";
        c.box.info("环视", label(i) + why + "（收到 " + got + " 个包" + (got == 0 ? "，下次换第 " + (how[i] + 1) + " 种录法" : "") + "）");
        host.cam(IDS[i], why);
    }

    private static String label(int i) { return "第 " + (CamCmd.FIRST + i) + " 路："; }

    // ------------------------------------------------------------ 和 QNX 说话

    private Qnx in() throws IOException {
        if (q != null) return q;
        String at = c.pf.qnx();
        int k = at == null ? -1 : at.lastIndexOf(':');
        if (k < 0) throw new IOException("这里没有仪表系统");
        q = Qnx.open(at.substring(0, k), Integer.parseInt(at.substring(k + 1)), "cam", keep);
        inAt = c.pf.up();
        ours = null;
        return q;
    }

    private void out() {
        if (q == null) return;
        q.close();
        q = null;
        outAt = c.pf.up();
    }

    /** 事情办完了，还要不要在里面待一会儿 */
    private boolean linger() {
        long up = c.pf.up();
        boolean fresh = false, any = false;
        for (int i = 0; i < N; i++) {
            any |= plan.on(i);
            fresh |= plan.on(i) && !plan.alive(i) && up - plan.begun(i) < WATCH;
        }
        return stay && any || (fresh || plan.soon()) && up - inAt < INSIDE;
    }

    private void start(int i) throws IOException {
        long from = c.pf.up();
        Qnx q = in();
        int cam = CamCmd.FIRST + i, way = how[i];
        kill(1 << i);
        int port = feeds[i].listen(InetAddress.getByName(q.local()), PORT[way] + i);
        // 模拟器里的应用要自己先往外发一个包，外面的才进得来。车上不发
        if (c.pf.qnx().startsWith(PC + ":")) feeds[i].knock(InetAddress.getByName(PC), port);
        for (CamCmd x : CamCmd.write(cam, q.local(), port, FRAMES[way], way)) q.run(x, 3000, keep);
        if (!read(CamCmd.config(cam), 4096).equals(CamCmd.expect(cam, q.local(), port, FRAMES[way], way))) throw new IOException("录像设置没写进去");
        // 先落盘再开：应用突然没了，下次启动知道要去收拾
        if (c.prefs.raw("ringLeft") == null) c.prefs.set("ringLeft", true);
        q.run(CamCmd.start(cam, way == 1), 3000, keep);
        feeds[i].ask();
        plan.begun(i, c.pf.up(), FRAMES[way] * 1000L / 30);
        was[i] = true;
        lived[i] = false;
        c.box.info("环视", label(i) + "已请它录，发到端口 " + port + "，用了 " + (c.pf.up() - from) + " 毫秒" + (way == 1 ? "（第二种录法）" : ""));
    }

    /** 停掉这几路，删掉临时文件 */
    private void finish(int which) throws IOException {
        in();
        ours = null;
        kill(which);
        for (int i = 0; i < N; i++) if ((which >> i & 1) != 0) {
            // 上次没画面，看看它自己说了什么
            if (how[i] == 1 && plan.why(i) != null) { String s = read(CamCmd.log(CamCmd.FIRST + i), 2000); if (!s.isEmpty()) c.box.info("环视", label(i) + "录像程序说 " + s); }
            q.run(CamCmd.clean(CamCmd.FIRST + i), 3000, keep);
            feeds[i].shut();
        }
        plan.stopped(which);
        if (!plan.dirty()) c.prefs.set("ringLeft", null);
        c.box.info("环视", "已停掉第 " + names(which) + " 路");
    }

    private static String names(int which) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < N; i++) if ((which >> i & 1) != 0) b.append(b.length() == 0 ? "" : "、").append(CamCmd.FIRST + i);
        return b.toString();
    }

    /** 我们自己开的程序，请它停；半秒还不停就强行停 */
    private void kill(int which) throws IOException {
        for (int n = 0; ; n++) {
            if (ours == null) ours = running();
            List<String> l = new ArrayList<String>();
            for (String s : ours) if ((which >> CamCmd.mine(s) - CamCmd.FIRST & 1) != 0) l.add(s);
            if (l.isEmpty()) return;
            if (n == 8) throw new IOException("旧的录像程序停不掉");
            if (n == 0 || n == 4) for (String s : l) q.run(CamCmd.kill(s, n > 0), 3000, keep);
            ours = null;
            try { Thread.sleep(150); } catch (InterruptedException e) { throw new IOException("已停止"); }
        }
    }

    private List<String> running() throws IOException {
        final List<String> l = new ArrayList<String>();
        String cut = q.run("pidin ar", 8000, 1 << 18, new Qnx.Sink() {
            @Override public boolean line(String s) { if (CamCmd.mine(s) > 0) l.add(s); return true; }
        }, keep).cut;
        if (cut != null) throw new IOException("看不到仪表系统在跑什么：" + cut);
        return l;
    }

    private String read(String file, int most) throws IOException {
        final StringBuilder b = new StringBuilder();
        int code = q.run("cat " + file, 5000, most, new Qnx.Sink() {
            @Override public boolean line(String s) { b.append(b.length() == 0 ? "" : "\n").append(s); return true; }
        }, keep).code;
        return code == 0 ? Qnx.human(b.toString()) : "";
    }

    /** 这台车有没有那个录像程序；顺便把镜头的标定读回来，只读一次 */
    private void check(Qnx q) throws IOException {
        if (q.run(CamCmd.find(), 4000, keep).code != 0) throw new IOException("这台车的仪表系统里没有录像程序，用不了");
        Lens l = null;
        try { l = Lens.of(Json.parseObj(read(TUNE, 1 << 16))); } catch (RuntimeException e) { /* 没有这个文件，或者不是这个写法 */ }
        c.box.info("环视", l == null ? "没读到镜头的标定，用坦克 400 的" : "镜头的标定读到了：" + l);
        if (l != null) { lens = l; c.prefs.set("ringLens", l.map()); }
        checking = false;
        host.checked(null);
    }
}
