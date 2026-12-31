package com.cockpitlab.core;

import com.cockpitlab.core.cam.Cams;
import com.cockpitlab.core.cap.Capture;
import com.cockpitlab.core.demo.Demo;
import com.cockpitlab.core.gfx.Gfx;
import com.cockpitlab.core.gfx.Painter;
import com.cockpitlab.core.guard.Guard;
import com.cockpitlab.core.guard.Prefs;
import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.log.BlackBox;
import com.cockpitlab.core.net.DebugApi;
import com.cockpitlab.core.net.Discovery;
import com.cockpitlab.core.net.FileBox;
import com.cockpitlab.core.net.FileDesk;
import com.cockpitlab.core.net.HttpServer;
import com.cockpitlab.core.net.Pairing;
import com.cockpitlab.core.net.Reports;
import com.cockpitlab.core.sig.Amap;
import com.cockpitlab.core.sig.BusFeed;
import com.cockpitlab.core.sig.Live;
import com.cockpitlab.core.sig.QnxFeed;
import com.cockpitlab.core.sig.Sig;
import com.cockpitlab.core.sig.SignalStore;
import com.cockpitlab.core.sig.Song;
import com.cockpitlab.core.sig.SteerHeat;
import com.cockpitlab.core.sig.Tilt;
import com.cockpitlab.core.theme.Layout;
import com.cockpitlab.core.theme.Looks;
import com.cockpitlab.core.theme.MediaBox;
import com.cockpitlab.core.theme.Theme;
import com.cockpitlab.core.theme.ThemeStore;
import com.cockpitlab.core.ui.CenterUi;

import java.io.File;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 中枢。投屏、主题、设置只在界面线程上改；网络线程要动它们就用 onUi 排队。
 */
public final class Cockpit {
    private static final int FREEZE_BEATS = 7, SLOW_BEATS = 3;

    public final Platform pf;
    public final BlackBox box;
    public final Prefs prefs;
    public final Guard guard;
    /** 屏幕上显示的信号，可能是演示数据 */
    public final SignalStore sig = new SignalStore();
    /** 只收真实数据，停车判断只看这一份，演示数据骗不了它 */
    public final SignalStore truth = new SignalStore();
    public final Demo demo = new Demo(sig);
    public final ThemeStore themes;
    public final MediaBox media;
    public final Pairing pairing;
    public final FileBox files = new FileBox();
    public final FileDesk desk;
    public final Reports reports = new Reports(this);
    public final Capture cap;
    public final QnxFeed qnxFeed;
    /** 转速和油门 */
    public final BusFeed bus;
    public final SteerHeat steerHeat;
    /** 高德发来的导航 */
    public final Amap amap;
    /** 正在放的歌和歌词 */
    public final Song song;
    public final Cams cams;
    public final CenterUi ui;
    /** 网页画面用的实时数据 */
    public final Live live;

    private final HttpServer http;
    private final Discovery discovery = new Discovery();
    private final Map<String, Painter> painters = new HashMap<String, Painter>();
    private final Map<String, Src> sources = new LinkedHashMap<String, Src>();
    /** 每次启动都不同，手机靠它发现应用重启过 */
    public final String run = Long.toString(System.nanoTime(), 36);
    private Theme theme;
    private int port;
    private String debugError = "";
    private volatile boolean running;
    /** 发出去还没得到界面线程回应的心跳数 */
    private final AtomicInteger beats = new AtomicInteger();
    /** 有画面投在副屏上。看门狗只看这个，不去拿任何锁 */
    private volatile boolean showing;
    private volatile Thread uiThread;
    private String clockText = "--:--";
    private long clockMinute = -1;

    /** 一个数据来源：现在什么情况，用户能为它做什么 */
    public static final class Src {
        public final String state, action;
        public final Runnable go;
        Src(String state, String action, Runnable go) { this.state = state; this.action = action; this.go = go; }
    }

    public Cockpit(Platform pf) {
        this.pf = pf;
        final Platform p = pf;
        box = new BlackBox(new File(pf.dir(), "logs"), new BlackBox.Clock() {
            @Override public long wall() { return p.wall(); }
        });
        prefs = new Prefs(new File(pf.dir(), "settings.json"));
        guard = new Guard(prefs, pf, Theme.CLUSTER, Theme.HUD);
        themes = new ThemeStore(new File(pf.dir(), "themes"));
        media = new MediaBox(new File(pf.dir(), "garage/media"), prefs);
        theme = themes.orDefault(prefs.str("theme", "rings"));
        pairing = new Pairing(prefs);
        live = new Live(run);
        live.load(memory());
        upgradeWeb();
        live.settings(web());
        files.root("inbox", "收到的文件", pf.inbox(), true);
        files.root("media", "轮播图片与视频", media.dir(), true);
        files.root("themes", "主题", new File(pf.dir(), "themes"), true);
        files.root("images", "主题图片", themes.images(), true);
        files.root("logs", "日志", new File(pf.dir(), "logs"), false);
        refreshShared();
        desk = new FileDesk(this);
        cap = new Capture(this);
        qnxFeed = new QnxFeed(this);
        bus = new BusFeed(this);
        steerHeat = new SteerHeat(prefs);
        amap = new Amap(guide);
        song = new Song(this, pf.dir());
        files.root("captures", "采集包", cap.folder(), false);
        http = new HttpServer(new DebugApi(this));
        cams = new Cams(this, pf.eyes());
        ui = new CenterUi(this);
        box.step("启动", "座舱工坊 " + pf.version() + (guard.safeMode() ? "，安全模式" : ""));
        for (String f : guard.notes()) box.info("保护", f);
        for (String f : guard.findings()) box.warn("保护", f);
        if (prefs.error() != null) box.warn("设置", prefs.error());
        for (String b : themes.broken()) box.warn("主题", b);
        cap.recover();
    }

    // ------------------------------------------------------------ 生命周期

    public void start() {
        if (running) return;
        running = true;
        beats.set(0);
        // 旧版本记下的演示开关不能带到下一次上车。
        sig.setDemo(false);
        if (prefs.bool("demo", false)) prefs.set("demo", false);
        live.settings(web());
        if (prefs.bool("debug", false)) debug(true);
        if (prefs.bool("carlink", false)) carLink(true); else linkSource();
        if (prefs.bool("qnxlink", false)) qnxLink(true); else qnxSource();
        if (Boolean.TRUE.equals(busOn())) bus.start();
        pf.runUi(new Runnable() { @Override public void run() { uiThread = Thread.currentThread(); } });
        takeOver();
        spawn("cockpit-tick", new Runnable() { @Override public void run() { loop(); } });
        spawn("cockpit-disk", new Runnable() { @Override public void run() { disk(); } });
    }

    private static Thread spawn(String name, Runnable r) {
        Thread t = new Thread(r, name);
        t.setDaemon(true);
        t.start();
        return t;
    }

    /** 正常退出：先收窗口、清标记，再停服务 */
    public void stop() {
        if (!running) return;
        for (Guard.Out o : guard.all()) if (live(o)) stopOut(o.name, "应用退出");
        cams.stop();
        bus.stop();
        if (qnxFeed.enabled()) qnxFeed.stop();
        if (carOn()) { pf.carLink(false); guard.end(Guard.LINK); }
        guard.quit();
        remember();
        halt();
        box.step("退出", "正常退出");
        box.close();
    }

    // ------------------------------------------------------------ 换新版：这一份停下，新的一份接着投

    private static final long RESUME_MS = 3 * 60000;
    private volatile boolean leaving;

    /** 现在不能换新版的原因，能换就是 null */
    public String holdUpdate() {
        if (Boolean.FALSE.equals(truth.parked(pf.up()))) return "停好车、挂 P 挡以后再换";
        return cap.busy() ? "正在采集，采完再换" : null;
    }

    /** 马上要重新启动。记下正在投哪几块，收回来，正常退出 */
    public void handOver() {
        leaving = true;
        List<Object> l = new ArrayList<Object>(left);
        for (Guard.Out o : guard.all()) if (o.state.equals(Guard.ON)) l.add(o.name);
        if (!l.isEmpty()) prefs.set("resume", Json.map("at", pf.wall(), "outs", l));
        stop();
    }

    /** 上一份刚交过来的：它在投的接着投。隔久了就不算，免得哪天突然亮起来 */
    private void takeOver() {
        Map<String, Object> m = Json.obj(prefs.raw("resume"));
        if (m.isEmpty()) return;
        prefs.set("resume", null);
        if (Math.abs(pf.wall() - Json.num(m, "at", 0)) > RESUME_MS) return;
        for (Object o : Json.arr(m.get("outs"))) left.add(String.valueOf(o));
        // 平时等界面打开再投回去；离开应用也留着画面的，现在就投
        if (!foregroundOnly()) pf.runUi(new Runnable() { @Override public void run() { if (running) back(); } });
    }

    /** 只停线程和端口，不碰投屏标记。仿真器用它模拟断电和崩溃 */
    public void halt() {
        running = false;
        bus.kill();
        qnxFeed.stop();
        cams.halt();
        cap.kill();
        http.stop();
        discovery.stop();
    }

    /** 这个线程兼看门狗，所以不能碰磁盘，也不能去拿界面线程可能攥着的锁 */
    private void loop() {
        long lastSecond = 0;
        while (running) {
            long up = pf.up();
            if (lastSecond != 0 && up - lastSecond > 30000 && sig.isDemo()) {
                pf.runUi(() -> { if (sig.isDemo()) demo(false); });
            }
            demo.step(up);
            cams.step(up);
            if (up - lastSecond >= 1000) {
                lastSecond = up;
                // 数心跳而不是比时间：车机休眠再唤醒时钟会跳一大段，比时间会误判成卡死
                if (beats.get() >= FREEZE_BEATS && showing) frozen(beats.getAndSet(0));
                if (beats.get() == SLOW_BEATS) stall();
                if (beats.getAndIncrement() == 0) pf.runUi(new Runnable() {
                    @Override public void run() {
                        beats.set(0);
                        if (running) second();
                    }
                });
            }
            try { Thread.sleep(cams.pace(pf.up())); } catch (InterruptedException e) { return; }
        }
    }

    /** 还没到要退出的程度，先记下卡在哪里 */
    private void stall() {
        final String at = BlackBox.frames(uiThread);
        spawn("cockpit-note", new Runnable() {
            @Override public void run() { box.warn("卡顿", "界面 " + SLOW_BEATS + " 秒没有响应。停在\n" + at); }
        });
    }

    /** 仪表上停着不动的车速比没有画面更危险，所以宁可退出 */
    private void frozen(final int sec) {
        final String at = BlackBox.frames(uiThread);
        Thread t = spawn("cockpit-last", new Runnable() {
            @Override public void run() {
                box.bad("看门狗", "界面 " + sec + " 秒没有响应，退出应用，让原车画面回来。卡在\n" + at);
                guard.leaving("界面 " + sec + " 秒没有响应");
            }
        });
        // 卡住的原因可能就是存储，写不完也照样退
        try { t.join(1500); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        pf.panic("界面卡住");
    }

    /** 日志和“还活着”的标记都在这个线程上写盘 */
    private void disk() {
        long lastSecond = 0, told = 500, saved = pf.up();
        while (running) {
            box.flush();
            long up = pf.up(), slow = prefs.slowest();
            if (up - lastSecond >= 1000) { lastSecond = up; guard.beat(); cams.tick(up); }
            if (up - saved >= 30000) { saved = up; remember(); }
            if (slow >= told * 2) { told = slow; box.warn("存储", "车机存储很慢，存一次设置花了 " + slow + " 毫秒"); }
            try { Thread.sleep(100); } catch (InterruptedException e) { return; }
        }
    }

    private void second() {
        qnxFeed.tick();
        amap.tick(pf.up());
        if (backAt > 0 && pf.up() - backAt > BACK_WAIT) { backAt = 0; comeBack(); }
        for (String name : guard.tick()) {
            stopOut(name, "试投时间到，没有确认，已自动收回");
            ui.toast(Theme.join(Theme.screenName(name), "没有确认，已自动收回"));
        }
        List<Platform.Screen> now = pf.screens();
        for (Guard.Out o : guard.all()) {
            if (!live(o)) continue;
            boolean there = false;
            for (Platform.Screen s : now) if (s.sign().equals(o.sign)) there = true;
            if (!there) {
                lostScreen(o.name);
                continue;
            }
            // 停在旧车速上的画面比没有画面更危险。只收这一路，别的照常
            String why = pf.trouble(o.name);
            if (why == null) continue;
            closeWindow(o.name);
            boolean locked = guard.broke(o.name, why);
            showing = anyLive();
            box.bad("投屏", Theme.screenName(o.name) + "：" + why + (locked ? "这一路已锁住" : "这块屏以前都正常，先不锁"));
            ui.toast(Theme.screenName(o.name) + "：" + why);
        }
    }

    public static boolean live(Guard.Out o) { return o.state.equals(Guard.ON) || o.state.equals(Guard.TRIAL); }

    public boolean anyLive() {
        for (Guard.Out o : guard.all()) if (live(o)) return true;
        return false;
    }

    // ------------------------------------------------------------ 数据

    /** 真实数据入口，任何线程可调用 */
    public void feed(Sig s, double v, String src, int prio) { feed(s, v, src, prio, pf.up()); }

    /** now 是这个值产生的时刻，不是收到的时刻 */
    public void feed(Sig s, double v, String src, int prio, long now) {
        cap.fed(s, v, src);
        if (!truth.put(s, v, src, prio, now)) return;
        sig.put(s, v, src, prio, now);
        live.put(s.key, v, now);
        if (s == Sig.ODO) live.trip(now, pf.wall());
        if (s == Sig.TURN) cams.turned((int) v, now);
        if (s == Sig.SPEED && v >= 1 && sig.isDemo()) {
            pf.runUi(new Runnable() {
                @Override public void run() { if (sig.isDemo()) { demo(false); ui.toast("车在行驶，已退出演示数据"); } }
            });
        }
    }

    public void feedText(Sig s, String v, String src, int prio) { feedText(s, v, src, prio, pf.up()); }

    public void feedText(Sig s, String v, String src, int prio, long now) {
        if (!truth.putText(s, v, src, prio, now)) return;
        sig.putText(s, v, src, prio, now);
        live.text(s.key, v, now);
        if (s == Sig.GEAR && !"P".equals(v) && sig.isDemo())
            pf.runUi(() -> { if (sig.isDemo()) demo(false); });
    }

    private final Amap.Out guide = new Amap.Out() {
        @Override public void num(Sig s, double v) { feed(s, v, Amap.SRC, 5); }
        @Override public void text(Sig s, String v) { feedText(s, v, Amap.SRC, 5); }
        @Override public void json(String k, Object v) { live.json(k, v, pf.up()); }
        @Override public void state(String t) { source(Amap.SRC, t); }
        @Override public void drop(String k) {
            Sig s = Sig.of(k);
            if (s != null) { truth.drop(s); if (!sig.isDemo()) sig.drop(s); }
            live.drop(k);
        }
    };

    private File memory() { return new File(pf.dir(), "last.json"); }

    /** 油量、里程、胎压这些停车也要看的，记下来下次开机先用 */
    private void remember() {
        try { live.save(memory()); }
        catch (IOException e) { box.warn("存储", "上次的油量和里程没有存下：" + e.getMessage()); }
    }

    // ------------------------------------------------------------ 姿态

    private final Tilt tilt = new Tilt();

    /** 重力方向，单位 m/s²，安卓传感器坐标 */
    public void feedGravity(double x, double y, double z, String src) {
        double p, r;
        synchronized (tilt) {
            double[] g = tilt.feed(x, y, z, pf.up());
            if (!tilt.ready()) {
                List<Object> a = Json.arr(prefs.raw("level"));
                if (a.size() != 3 || !tilt.level(new double[]{num(a.get(0)), num(a.get(1)), num(a.get(2))})) {
                    source("姿态", "有传感器。停在平地后点一下", "设为水平", level);
                    return;
                }
            }
            p = tilt.pitch(g);
            r = tilt.roll(g);
        }
        source("姿态", src, "重设水平", level);
        feed(Sig.PITCH, p, src, 5);
        feed(Sig.ROLL, r, src, 5);
    }

    private final Runnable level = new Runnable() { @Override public void run() { ui.toast(levelNow()); } };

    private static double num(Object o) { return o instanceof Number ? ((Number) o).doubleValue() : Double.NaN; }

    /** 把现在的姿态记成水平。返回给用户看的话 */
    public String levelNow() {
        if (Boolean.FALSE.equals(truth.parked(pf.up()))) return "先停在平地、挂 P 挡再点";
        synchronized (tilt) {
            double[] g = tilt.current();
            if (g == null) return "这台车机没有姿态传感器";
            if (!tilt.level(g)) return "传感器读数不正常，没有记下";
            List<Object> a = new ArrayList<Object>();
            for (double v : g) a.add(Math.round(v * 1000) / 1000.0);
            prefs.set("level", a);
        }
        box.step("姿态", "已记下水平位置");
        return "已记下，现在算水平";
    }

    public void dropSource(String src) {
        for (Sig s : truth.dropFrom(src)) {
            live.drop(s.key);
            if (s == Sig.TURN) cams.turned(0, pf.up());
        }
        sig.dropFrom(src);
    }

    public void demo(boolean on) {
        Boolean p = truth.parked(pf.up());
        if (on && Boolean.FALSE.equals(p)) { ui.toast("行驶中不能开演示数据"); return; }
        sig.setDemo(on);
        live.settings(web());
        for (Painter x : painters.values()) x.forget();
        box.step("数据", on ? "切到演示数据" : "切到实车数据");
    }

    // ------------------------------------------------------------ 车辆接口

    public boolean carOn() { return guard.out(Guard.LINK).state.equals(Guard.ON); }

    /** 连接车辆接口。默认不连，由人打开；连上后不久车机就重启的话，下次启动会锁住 */
    public void carLink(boolean on) {
        if (!on) {
            prefs.set("carlink", null);
            pf.carLink(false);
            guard.end(Guard.LINK);
            box.step("车辆接口", "已断开");
            linkSource();
            return;
        }
        if (carOn()) return;
        box.step("车辆接口", "准备连接");
        try { guard.beginLink(); }
        catch (Guard.Refused r) { box.warn("车辆接口", "没有连。" + r.getMessage()); linkSource(); return; }
        prefs.set("carlink", true);
        linkSource();
        try { pf.carLink(true); }
        catch (RuntimeException e) {
            guard.end(Guard.LINK);
            box.crash("连接车辆接口", e);
            source("车辆接口", "连不上：" + e.getMessage(), "再试", linkOn);
        }
    }

    public static String label(String out) { return out.equals(Guard.LINK) ? "车辆接口" : Theme.screenName(out); }

    private final Runnable linkOn = new Runnable() { @Override public void run() { carLink(true); } };
    private final Runnable linkOff = new Runnable() { @Override public void run() { carLink(false); } };
    private final Runnable qnxOnRun = new Runnable() { @Override public void run() { qnxLink(true); } };
    private final Runnable qnxOffRun = new Runnable() { @Override public void run() { qnxLink(false); } };

    public boolean qnxOn() { return qnxFeed.enabled(); }

    /** 只读连接车外 QNX 日志流：实时读取车速、挡位、功率、油量、电量、续航、总里程 */
    public void qnxLink(boolean on) {
        if (!on) {
            prefs.set("qnxlink", null);
            qnxFeed.stop();
            box.step(QnxFeed.LABEL, "已断开");
            qnxSource();
            return;
        }
        if (guard.safeMode()) {
            box.warn(QnxFeed.LABEL, "安全模式下不连 QNX");
            qnxSource();
            return;
        }
        prefs.set("qnxlink", true);
        qnxFeed.start();
        if (cap.busy()) qnxFeed.pause(true);
    }

    private void qnxSource() {
        if (qnxFeed.enabled()) source(QnxFeed.LABEL, "已连接", "断 QNX", qnxOffRun);
        else source(QnxFeed.LABEL, "未连接。连接后只读读取油量、电量、车速、功率和挡位", "连 QNX", qnxOnRun);
    }

    /** 读不读车内总线。这里没有总线就是 null */
    public Boolean busOn() { return pf.bus().isEmpty() ? null : (Boolean) prefs.bool("bus", true); }

    public void bus(boolean on) {
        prefs.set("bus", on);
        if (on) { bus.start(); return; }
        bus.stop();
        source(BusFeed.LABEL, "已关掉");
    }

    /** 有没有画面要用数据：应用开着，或者投着屏 */
    public boolean watched() { return !away || anyLive(); }

    private volatile boolean away;
    /** 离开应用时收回的屏，回到应用再投上 */
    private final java.util.Set<String> left = new java.util.LinkedHashSet<String>();

    /** 离开应用时收不收回画面。没设过就跟着开机自动投：开机就投的话，画面本来就不靠应用开着 */
    public boolean foregroundOnly() { return prefs.bool("fgOnly", !autoEnabled()); }

    public void foregroundOnly(boolean on) {
        prefs.set("fgOnly", on);
        box.step("投屏", on ? "已开启仅前台投屏（离开应用自动收回）" : "已允许后台保持投屏");
    }

    /** 应用退到后台或关闭时由 Activity 调用 */
    public void onBackground() {
        away = true;
        if (sig.isDemo()) demo(false);
        leave();
    }

    /** 应用回到前台时由 Activity 调用，把离开时收回的投回去。倒车影像盖住中控也算离开，不能每次都让人重新点 */
    public void onForeground() {
        away = false;
        back();
    }

    private void back() {
        List<String> l = new ArrayList<String>(left);
        left.clear();
        for (String o : l) again(guard.out(o));
    }

    private void leave() {
        // 地图开在中控上，投地图的时候本应用必然在后台
        if (!away || !foregroundOnly() || mapShown()) return;
        for (Guard.Out o : guard.all()) {
            if (!live(o)) continue;
            if (o.state.equals(Guard.ON)) left.add(o.name);
            stopOut(o.name, "离开应用，已自动收回");
        }
    }

    private boolean mapShown() {
        if (!mapOk) return false;
        return usesMap(web());
    }

    /** 仪表或 HUD 上有没有摆地图画面 */
    public static boolean usesMap(Map<String, Object> m) {
        Object cluster = m.get("cluster"), hud = m.get("hud"), own = m.get("clusterLayout");
        boolean mine = "own".equals(cluster), theme = "".equals(cluster) || mine && "theme".equals(Json.obj(own).get("bg"));
        return theme && "map".equals(m.get("clusterNav")) || (mine ? Layout.has(own, "map") : Looks.mapped(false, cluster))
                || ("own".equals(hud) ? Layout.has(m.get("hudLayout"), "map") : Looks.mapped(true, hud));
    }

    private void linkSource() {
        Guard.Out o = guard.out(Guard.LINK);
        if (o.state.equals(Guard.LOCKED)) source("车辆接口", o.lockReason, "解除锁定", new Runnable() {
            @Override public void run() { unlock(Guard.LINK); }
        });
        else if (carOn()) source("车辆接口", "正在连接", "断开", linkOff);
        else source("车辆接口", "没有连。连上才有车速和挡位", "连接", linkOn);
    }

    /** 车辆接口的实际情况，由平台报告 */
    public void linkState(String state) { if (carOn()) source("车辆接口", state, "断开", linkOff); }

    public void source(String name, String state) { source(name, state, null, null); }

    /** 数据来源的当前状况，给“数据”页和诊断报告看。action 是按钮上的字，没有就填 null */
    public void source(String name, String state, String action, Runnable go) {
        synchronized (sources) {
            Src old = sources.put(name, new Src(state, action, go));
            if (old != null && state.equals(old.state)) return;
        }
        box.info("数据源", name + "：" + state);
    }

    public Map<String, Src> sources() {
        synchronized (sources) { return new LinkedHashMap<String, Src>(sources); }
    }

    /** 拿到存储权限后重新登记公共下载目录 */
    public void refreshShared() {
        files.root("shared", "车机下载目录", pf.shared(), true);
        files.disks(pf.disks());
        disksAt = pf.up();
    }

    /** U 盘随时会插上、拔掉。有人在看的时候隔几秒认一次 */
    public void lookDisks() { if (pf.up() - disksAt > 4000) refreshShared(); }

    private long disksAt;

    // ------------------------------------------------------------ 方向盘加热远程控制（无障碍点击 + PRO 4194331 闭环确认）

    /** QNX 实时方向盘加热状态（PRO 4194331）；不新鲜或未收到时返回 null */
    public Boolean steerHeatNow() {
        Object v = live.get("steerHeat");
        if (!(v instanceof Number)) return null;
        long now = pf.up();
        if (!sig.isDemo() && live.link() > 0 && now - live.link() < 6000) return ((Number) v).doubleValue() > 0.5;
        return null;
    }

    public Map<String, Object> steerHeatState() {
        Boolean on = steerHeatNow();
        return steerHeat.snapshot(on, on != null, pf.steerHeatReady());
    }

    public boolean heatingParked() {
        long now = pf.up();
        return !sig.isDemo() && "P".equals(truth.text(Sig.GEAR, now)) && truth.num(Sig.SPEED, now) == 0;
    }

    /** 远程或中控触发方向盘加热开关。严格遵守停车安全护栏、幂等防误触和 QNX PRO 4194331 闭环校验 */
    public Map<String, Object> steerHeat(final boolean want, final String who) throws Guard.Refused {
        if (!heatingParked())
            throw new Guard.Refused("moving", "需要实车数据确认 P 挡、车速为零，暂未操作加热");
        if (cap.busy())
            throw new Guard.Refused("busy", "正在采集数据，采完再操作方向盘加热");
        Boolean cur = steerHeatNow();
        if (cur != null && cur.booleanValue() == want) {
            String same = want ? "方向盘加热已经开着了" : "方向盘加热已经关着了";
            steerHeat.note(true, same, pf.up());
            box.step("方向盘加热", who + "：" + same + "（幂等跳过）");
            return Json.map("ok", true, "msg", same, "steerHeat", steerHeatState());
        }
        if (!pf.steerHeatReady()) {
            boolean opened = pf.steerHeatOpenSettings();
            String why = opened ? "已在车机打开无障碍设置，请开启「座舱工坊（方向盘加热辅助）」后再试"
                    : "车机尚未开启无障碍权限，请在车机系统设置 → 无障碍里手动开启「座舱工坊」";
            steerHeat.note(false, why, pf.up());
            throw new Guard.Refused("a11y", why);
        }
        // 那是一个按一下就反过来的按钮，不知道现在开没开，按了可能正好弄反
        if (cur == null) {
            String why = "还不知道加热现在开没开。连上实车数据后，先在车上手动按一次";
            steerHeat.note(false, why, pf.up());
            throw new Guard.Refused("unknown", why);
        }
        if (!steerHeat.begin(want, pf.up()))
            throw new Guard.Refused("busy", "正在切换方向盘加热，请稍候");
        final List<SteerHeat.Step> steps = steerHeat.steps();
        box.step("方向盘加热", who + "：请求" + (want ? "打开" : "关闭") + "（已标定 " + steps.size() + " 步）");
        spawn("steer-heat", new Runnable() {
            @Override public void run() { runSteerHeat(want, steps); }
        });
        return Json.map("ok", true, "msg", want ? "正在打开方向盘加热…" : "正在关闭方向盘加热…", "steerHeat", steerHeatState());
    }

    private void runSteerHeat(boolean want, List<SteerHeat.Step> steps) {
        try {
            String err = pf.steerHeatRun(want, steps);
            if (err != null) {
                steerHeat.finish(false, err, pf.up());
                box.warn("方向盘加热", "执行失败：" + err);
                ui.toast(err);
                return;
            }
            long end = pf.up() + SteerHeat.VERIFY_MS;
            while (running && pf.up() < end) {
                Boolean now = steerHeatNow();
                if (now != null && now.booleanValue() == want) {
                    try { pf.steerHeatFinish(); } catch (RuntimeException ignore) { }
                    String okMsg = want ? "已打开方向盘加热（实车状态确认）" : "已关闭方向盘加热（实车状态确认）";
                    steerHeat.finish(true, okMsg, pf.up());
                    box.step("方向盘加热", okMsg);
                    ui.toast(okMsg);
                    return;
                }
                try { Thread.sleep(100); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            }
            try { pf.steerHeatFinish(); } catch (RuntimeException ignore) { }
            String failMsg = !qnxOn() && !sig.isDemo() && (live.link() == 0 || pf.up() - live.link() >= 10000)
                    ? "已执行点击，但 QNX 未连接无法校验状态（请先连接 QNX 实车数据）"
                    : "已执行点击，但 3.5 秒内未收到 PRO 4194331 状态变化。请点「标定按钮」手动点一次以记录准确位置";
            steerHeat.finish(false, failMsg, pf.up());
            box.warn("方向盘加热", failMsg);
            ui.toast(failMsg);
        } catch (RuntimeException e) {
            steerHeat.finish(false, "执行异常：" + e.getMessage(), pf.up());
            box.crash("方向盘加热", e);
        }
    }

    /** 开启或关闭按钮标定录制（车机上手动点一次空调 → 方向盘加热即可保存精准坐标/控件 ID） */
    public Map<String, Object> steerHeatLearn(boolean on) throws Guard.Refused {
        if (on && Boolean.FALSE.equals(truth.parked(pf.up())))
            throw new Guard.Refused("moving", "请先停稳挂 P 挡再标定空调按钮");
        if (on && !pf.steerHeatReady()) {
            boolean opened = pf.steerHeatOpenSettings();
            throw new Guard.Refused("a11y", opened ? "请先在打开的设置页里开启无障碍权限，再回来点标定"
                    : "请先在车机系统设置 → 无障碍里开启「座舱工坊」");
        }
        String err = pf.steerHeatLearn(on);
        if (err != null) throw new Guard.Refused("a11y", err);
        String m = on ? "已开始标定：请在车机上手动点一次「空调 → 方向盘加热」，状态变化后自动保存" : "已取消标定";
        steerHeat.learning(on, m, pf.up());
        box.step("方向盘加热", m);
        return Json.map("ok", true, "msg", m, "steerHeat", steerHeatState());
    }

    public Map<String, Object> steerHeatClear() {
        pf.steerHeatLearn(false);
        steerHeat.saveSteps(null, pf.up());
        box.step("方向盘加热", "已清除标定，恢复自动识别");
        return Json.map("ok", true, "msg", "已清除按钮标定", "steerHeat", steerHeatState());
    }

    public Map<String, Object> steerHeatSettings() {
        boolean opened = pf.steerHeatOpenSettings();
        String m = opened ? "已在车机上打开无障碍设置页" : "这台车机无法直接跳无障碍设置，请到系统设置 → 无障碍手动开启";
        steerHeat.note(opened, m, pf.up());
        return Json.map("ok", opened, "msg", m, "steerHeat", steerHeatState());
    }

    public Map<String, Object> steerHeatDump() {
        String m = pf.steerHeatDump();
        steerHeat.note(true, m, pf.up());
        box.info("方向盘加热", m);
        return Json.map("ok", true, "msg", m, "steerHeat", steerHeatState());
    }

    /** 无障碍服务标定完成后回传录制好的步骤 */
    public void steerHeatLearned(List<SteerHeat.Step> steps) {
        steerHeat.saveSteps(steps, pf.up());
        String m = "已保存 " + (steps == null ? 0 : steps.size()) + " 步方向盘加热按钮位置";
        box.step("方向盘加热", m);
        ui.toast(m);
    }

    // ------------------------------------------------------------ 投屏

    public Platform.Screen picked(String out) {
        String sign = prefs.str("pick." + out, "");
        for (Platform.Screen s : pf.screens()) if (!s.main && s.sign().equals(sign)) return s;
        return null;
    }

    /** 这一路该用哪块屏：选过的还在就是它，不然按形状认一块。认出来的屏第一次投照样要先试投 */
    public Platform.Screen target(String out) {
        Platform.Screen best = picked(out);
        if (best != null) return best;
        for (Platform.Screen s : pf.screens()) {
            boolean fit = Theme.HUD.equals(out) ? s.w <= 800 && s.h <= 480 : s.w >= 1000 && s.w >= s.h * 1.7;
            if (s.main || !fit) continue;
            // 坦克 400 有两块 1920×720：屏 1 在原厂仪表下面，投上去看不见，屏 2 在上面。所以取编号大的
            if (best == null || (s.presentation != best.presentation ? s.presentation : s.id > best.id)) best = s;
        }
        return best;
    }

    public void pick(String out, Platform.Screen s) { prefs.set("pick." + out, s.sign()); }

    /** 从手机上选屏，和在中控上点那一格一样 */
    public void pick(String out, int display) throws Guard.Refused {
        Guard.Out o = out.equals(Guard.LINK) ? null : guard.out(out);
        if (o == null) throw new Guard.Refused("bad", "没有这一路输出");
        if (live(o)) throw new Guard.Refused("busy", "正在投，停下来才能换屏");
        for (Platform.Screen s : pf.screens()) if (s.id == display && !s.main) { pick(out, s); return; }
        throw new Guard.Refused("gone", "找不到显示屏 " + display);
    }

    /** 这一路画在多大的屏上：正在投的屏，其次是选中的屏，都没有就用主题的设计尺寸 */
    public int[] shape(String out) {
        Guard.Out o = guard.out(out);
        Platform.Screen s = null;
        if (live(o)) for (Platform.Screen x : pf.screens()) if (x.id == o.display) s = x;
        if (s == null) s = picked(out);
        Theme.Layout l = theme.get(out);
        return s != null && s.w > 0 && s.h > 0 ? new int[]{s.w, s.h} : new int[]{l.w, l.h};
    }

    /** 开始投屏。没确认过的屏会变成 15 秒试投 */
    public void project(String out, int display, boolean saidParked) throws Guard.Refused {
        Platform.Screen s = null;
        for (Platform.Screen x : pf.screens()) if (x.id == display) s = x;
        if (s == null) throw new Guard.Refused("gone", "找不到显示屏 " + display);
        if (s.main) throw new Guard.Refused("bad", "中控主屏不用投，直接看“中控”页");
        boolean overlay = prefs.bool("overlay", false);
        String who = Theme.screenName(out);
        if (cap.busy()) throw new Guard.Refused("busy", "正在采集，录的是原车画面，录完再投");
        if (leaving) throw new Guard.Refused("busy", "正在换新版，马上就好");
        String need = pf.missing(s, overlay);
        if (need != null) throw new Guard.Refused("need", need);
        box.step("投屏", who + "：准备投到显示屏 " + s.id + "（" + s.name + " " + s.w + "×" + s.h + (overlay ? "，悬浮窗方式" : "") + "）");
        String state;
        try { state = guard.begin(out, s.id, s.sign(), truth.parked(pf.up()), saidParked); }
        catch (Guard.Refused r) { box.warn("投屏", who + "：没有投。" + r.getMessage()); throw r; }
        showing = true;
        lost.remove(out);
        try { pf.open(out, s, overlay); }
        catch (Exception e) { throw openFailed(out, who, e); }
        catch (LinkageError e) { throw openFailed(out, who, e); }
        pick(out, s);
        box.step("投屏", who + "：窗口已打开，" + (state.equals(Guard.TRIAL) ? "试投 15 秒" : "这块屏确认过，直接投"));
    }

    private Guard.Refused openFailed(String out, String who, Throwable e) {
        try { pf.close(out); } catch (RuntimeException x) { box.warn("投屏", who + "：清理窗口时又出错 " + x); }
        String why = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : "：" + e.getMessage());
        guard.failed(out, why);
        showing = anyLive();
        box.crash(who + "：窗口打不开", e);
        return new Guard.Refused("open", "窗口打不开，已锁住这一路。" + why);
    }

    public void confirm(String out) throws Guard.Refused {
        guard.confirm(out);
        box.step("投屏", Theme.screenName(out) + "：已确认画面正常，保留");
    }

    public void stopOut(String out, String why) {
        Guard.Out o = guard.out(out);
        if (o == null || !live(o)) return;
        closeWindow(out);
        guard.end(out);
        showing = anyLive();
        box.step("投屏", Theme.screenName(out) + "：已停止。" + why);
    }

    /** 恢复某一路对应的原厂屏幕：正在投的先透明刷屏收回；已停止但可能有残影的，主动刷入全透明帧清掉显存残留 */
    public void restoreScreen(String out) {
        Guard.Out o = guard.out(out);
        if (o == null) return;
        left.remove(out);
        if (live(o)) {
            stopOut(out, "恢复原厂屏幕");
            ui.toast("已清空缓冲，恢复原厂" + Theme.screenName(out));
            return;
        }
        Platform.Screen s = target(out);
        if (s == null) { ui.toast("请先选中要恢复的屏幕"); return; }
        boolean overlay = prefs.bool("overlay", false);
        pf.clearDisplay(s, overlay);
        box.step("投屏", Theme.screenName(out) + "：主动清空显示屏 " + s.id + " 缓冲以恢复原厂");
        ui.toast("已向屏 " + s.id + " 刷入透明清屏帧");
    }

    private void closeWindow(String out) {
        try { pf.close(out); }
        catch (RuntimeException e) { box.crash("关闭窗口", e); }
    }

    public void unlock(String out) {
        guard.unlock(out);
        box.step("保护", label(out) + "：已手动解除锁定");
        if (out.equals(Guard.LINK)) linkSource();
    }

    public boolean autoEnabled() { return prefs.bool("auto", true); }

    /** 开机后自动投 */
    public void autoProject() {
        if (!autoEnabled() || guard.safeMode() || cap.busy()) return;
        for (Guard.Out o : guard.all()) again(o);
    }

    /** 投着的屏断开了：车机休眠时会这样。记下来，它再接上时投回去 */
    public void lostScreen(String out) {
        Guard.Out o = guard.out(out);
        if (o == null || !live(o)) return;
        boolean sure = o.state.equals(Guard.ON);
        stopOut(out, "那块屏断开了");
        if (sure && autoEnabled()) lost.add(out);
    }

    /** 有屏幕接上了。车机醒来不发开机广播，只能看这个。等屏幕稳了再投 */
    public void screenBack() { if (!lost.isEmpty()) backAt = pf.up(); }

    private static final long BACK_WAIT = 6000;
    private final java.util.Set<String> lost = java.util.Collections.synchronizedSet(new java.util.LinkedHashSet<String>());
    private volatile long backAt;

    private void comeBack() {
        if (!autoEnabled() || guard.safeMode() || cap.busy()) return;
        for (String out : new ArrayList<String>(lost)) {
            Guard.Out o = guard.out(out);
            if (o == null || picked(out) == null) continue;
            box.step("自动投屏", Theme.screenName(out) + "的屏幕又接上了，投回去");
            again(o);
            lost.remove(out);
        }
    }

    /** 不用人确认就投上：只投确认过、没锁住、还在的那块屏 */
    private void again(Guard.Out o) {
        Platform.Screen s = o == null || guard.safeMode() ? null : picked(o.name);
        if (s == null || !o.state.equals(Guard.OFF) || !guard.trusted(o.name, s.sign())) return;
        try { project(o.name, s.id, false); }
        catch (Guard.Refused r) { box.warn("自动投屏", r.getMessage()); }
    }

    public float[] safe(String out) {
        float[] r = Theme.base(out);
        List<Object> a = Json.arr(prefs.raw("safe." + out));
        if (a.size() == 4) for (int i = 0; i < 4; i++) if (a.get(i) instanceof Number) r[i] = ((Number) a.get(i)).floatValue();
        if (r[2] - r[0] < 0.1f || r[3] - r[1] < 0.1f) return Theme.base(out);
        return r;
    }

    public void safe(String out, float[] r) {
        List<Object> a = new ArrayList<Object>();
        for (float f : r) a.add(Math.round(f * 1000) / 1000.0);
        prefs.set("safe." + out, a);
    }

    // ------------------------------------------------------------ 网页画面的设置

    /** theme 仪表主题；cluster 仪表自绘用哪个模板，空的就是只用主题，own 是自己改过的 clusterLayout；hud、hudLayout 同样 */
    private static final Map<String, Object> WEB = Json.map("theme", "offroad", "cluster", "", "hud", "clean", "clusterNav", "turn", "car", "tank400",
            "mapPart", "mid", "meter", "auto", "paint", "", "photo", "", "hudX", 0, "hudY", 0, "hudZoom", 1, "hudDim", 1,
            "mediaSec", 8, "mediaFit", "cover", "mediaVer", "", "sharp", true,
            "motion", true, "wallDim", 0, "photoSkin", "dial", "photoSrc", "one", "photoFx", "dust",
            "wrap", "", "wrapSkin", "", "wrapHow", "full", "wrapSize", 1, "wrapX", 0, "wrapY", 0, "wrapFlip", false);

    private long mediaSeq;

    /** 0.5 及以前的设置换成现在的写法。换过一次就没有旧的键了 */
    private void upgradeWeb() {
        Map<String, Object> m = Json.obj(prefs.raw("web"));
        Object theme = Looks.renamed(m.get("theme"));
        if (theme == null && !m.containsKey("hudNav") && !m.containsKey("hudCustom") && !m.containsKey("clusterCustom") && !m.containsKey("hudZones")
                && !m.containsKey("clusterZones") && !m.containsKey("zoneFrame") && !m.containsKey("hudFree")) return;
        Map<String, Object> n = new LinkedHashMap<String, Object>(m);
        for (String k : new String[]{"hudNav", "hudCustom", "hudZones", "clusterCustom", "clusterZones", "zoneFrame", "hudFree"}) n.remove(k);
        if (theme != null) n.put("theme", theme);
        boolean frame = Json.bool(m, "zoneFrame", false);
        if (m.get("clusterZones") instanceof String) {
            Map<String, Object> l = Layout.old(false, Json.str(m, "clusterZones", ""), frame, "");
            if (l != null) {
                n.put("clusterLayout", l);
                if (Json.bool(m, "clusterCustom", false)) n.put("cluster", "own");
            }
        } else if (Json.bool(m, "clusterCustom", false)) n.put("cluster", "video");
        String look = Json.str(m, "hud", "clean");
        if (m.get("hudZones") instanceof String) {
            Map<String, Object> l = Layout.old(true, Json.str(m, "hudZones", ""), frame, "mini".equals(look) ? "mono" : "mecha".equals(look) ? "tech" : look);
            if (l != null) {
                n.put("hudLayout", l);
                if (Json.bool(m, "hudCustom", false)) n.put("hud", "own");
            }
        } else if ("map".equals(m.get("hudNav"))) n.put("hud", "map");
        prefs.set("web", n);
        box.step("设置", "画面设置已换成新的写法");
    }

    /** 自己存的模板 [{id, screen, name, layout}] */
    public List<Object> layouts() { return Json.arr(prefs.raw("layouts")); }

    /** 把一份排法存成模板，同一块屏上重名就覆盖。返回给用户看的话 */
    public String saveLayout(String screen, String name, Object layout) {
        boolean hud = Theme.HUD.equals(screen);
        Map<String, Object> l = Layout.clean(hud, layout);
        String s = name == null ? "" : name.trim();
        if (l == null) return "这份排法存不了";
        if (s.isEmpty() || s.length() > 12) return "名字要 1 到 12 个字";
        l.put("name", s);
        List<Object> all = new ArrayList<Object>();
        for (Object o : layouts()) {
            Map<String, Object> q = Json.obj(o);
            if (!(s.equals(q.get("name")) && screen.equals(q.get("screen")))) all.add(o);
        }
        if (all.size() >= Layout.SAVED) return "最多存 " + Layout.SAVED + " 个，先删掉不用的";
        String id = "my." + Long.toString(pf.wall(), 36);
        for (Object o : all) if (id.equals(Json.obj(o).get("id"))) id += "x";
        l.put("base", "");
        all.add(Json.map("id", id, "screen", hud ? Theme.HUD : Theme.CLUSTER, "name", s, "layout", l));
        prefs.set("layouts", all);
        box.step("画面", "存了模板 " + s);
        return "";
    }

    public void dropLayout(String id) {
        List<Object> all = new ArrayList<Object>();
        for (Object o : layouts()) if (!id.equals(Json.obj(o).get("id"))) all.add(o);
        prefs.set("layouts", all);
    }

    /** 现在的设置，没设过的用默认值。demo 是演示场景的名字，空串表示用实车数据 */
    public Map<String, Object> web() {
        Map<String, Object> m = new LinkedHashMap<String, Object>(WEB);
        m.put("clusterLayout", null);
        m.put("hudLayout", null);
        m.putAll(Json.obj(prefs.raw("web")));
        m.put("demo", sig.isDemo() ? prefs.str("scene", "drive") : "");
        m.put("mapOk", mapOk);
        m.put("mapMessage", mapMessage);
        m.put("mediaList", media.compact());
        return m;
    }

    /** 媒体库文件增删改序后调用：递增版本号并即时广播给仪表、HUD 与中控 */
    public Map<String, Object> touchMedia() {
        media.syncOrder();
        return web(Json.map("mediaVer", (++mediaSeq) + "-" + (pf.wall() % 1000000L)));
    }

    private volatile boolean mapOk;
    private volatile String mapMessage = "";
    public void mapMessage(String value) {
        mapMessage = value;
        box.step("导航", value);
    }
    private volatile String wallNote = "";

    /** 会动的背景为什么没有动，仪表的画面自己报上来的。空的就是没事 */
    public void wallNote(String why) { wallNote = why; }

    public String wallNote() { return live(guard.out("cluster")) ? wallNote : ""; }

    /** 是不是换成了旧版画法。旧版用另一套主题 */
    private boolean oldDraw() { return prefs.str("draw", "").equals("old"); }

    /** 能不能取到中控屏上的地图画面。车主允许投屏以后才能 */
    public void mapReady(boolean on) {
        if (mapOk == on) return;
        mapOk = on;
        mapMessage = "";
        box.step("导航", on ? "开始取中控屏的画面" : "不再取中控屏的画面");
        live.settings(web());
        if (!on) leave();
    }

    /** 开机后自动投屏。这时本应用多半不在前台，所以离开就收回那一条也一起关掉 */
    public void auto(boolean on) {
        // 两个开关各管各的：没设过的那个先按现在的样子记下
        if (prefs.raw("fgOnly") == null) prefs.set("fgOnly", foregroundOnly());
        prefs.set("auto", on);
        box.step("投屏", on ? "开机后自动投屏" : "开机后不自动投屏");
        if (on && foregroundOnly()) foregroundOnly(false);
    }

    /** 改设置。只收认识的名字和合适的类型；返回改完的全部设置 */
    public Map<String, Object> web(Map<String, Object> change) {
        Map<String, Object> now = new LinkedHashMap<String, Object>(Json.obj(prefs.raw("web")));
        for (Map.Entry<String, Object> e : change.entrySet()) {
            Object def = WEB.get(e.getKey()), v = e.getValue();
            boolean layout = "clusterLayout".equals(e.getKey()) || "hudLayout".equals(e.getKey());
            if (def == null && !layout) continue;
            if (v == null) { now.remove(e.getKey()); continue; }
            if (layout) {
                Map<String, Object> l = Layout.clean("hudLayout".equals(e.getKey()), v);
                if (l != null) now.put(e.getKey(), l);
                continue;
            }
            if ("mediaSec".equals(e.getKey())) {
                if (v instanceof Number) {
                    int sec = Math.max(3, Math.min(60, (int) Math.round(((Number) v).doubleValue())));
                    now.put("mediaSec", sec);
                }
                continue;
            }
            if ("wrapSkin".equals(e.getKey()) && !Looks.isSkin(v)) continue;
            if ("meter".equals(e.getKey()) && !"auto".equals(v) && !"power".equals(v) && !"output".equals(v) && !"rpm".equals(v)) continue;
            if ("mediaFit".equals(e.getKey())) {
                if ("cover".equals(v) || "contain".equals(v)) now.put("mediaFit", v);
                continue;
            }
            boolean ok = def instanceof Boolean ? v instanceof Boolean : def instanceof Number ? v instanceof Number
                    : v instanceof String && ((String) v).length() <= 40 && ((String) v).matches("[\\w#.-]*");
            if (ok) {
                now.put(e.getKey(), v);
                if ("wrap".equals(e.getKey()) && !change.containsKey("wrapSkin")) now.remove("wrapSkin");
            }
        }
        prefs.set("web", now);
        Map<String, Object> m = web();
        live.settings(m);
        return m;
    }

    /** 换演示场景 */
    public void scene(String id) {
        prefs.set("scene", id);
        live.settings(web());
    }

    // ------------------------------------------------------------ 主题和绘制

    public Theme theme() { return theme; }

    public boolean useTheme(String id) {
        Theme t = themes.find(id);
        if (t == null) return false;
        theme = t;
        prefs.set("theme", id);
        box.info("主题", "使用 " + t.name);
        return true;
    }

    public Painter.Env env(String out) {
        Painter.Env e = new Painter.Env();
        e.demo = sig.isDemo();
        e.safe = safe(out);
        e.base = Theme.base(out);
        // HUD 为风挡光学叠加层，默认透明底避免出现发灰干扰矩形；仪表默认不透明底以防重叠穿帮
        e.transparent = prefs.bool("clear." + out, Theme.HUD.equals(out));
        e.showSafe = ui.calibrating(out);
        e.clock = clock();
        return e;
    }

    private synchronized String clock() {
        long m = pf.wall() / 60000;
        if (m != clockMinute) {
            clockMinute = m;
            clockText = new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date(pf.wall()));
        }
        return clockText;
    }

    /** 画一整块输出屏。返回 true 表示指针还在动，需要很快再画一帧 */
    public boolean drawOut(String out, Gfx g, int w, int h) {
        Painter p = painters.get(out);
        if (p == null) painters.put(out, p = new Painter());
        return drawWith(p, out, g, w, h, env(out));
    }

    public boolean drawWith(Painter p, String out, Gfx g, int w, int h, Painter.Env e) {
        Theme.Layout l = theme.get(out);
        float k = Math.min(w / (float) l.w, h / (float) l.h);
        g.save();
        g.translate((w - l.w * k) / 2, (h - l.h * k) / 2);
        g.scale(k);
        p.draw(g, l, sig, pf.up(), e);
        g.restore();
        return p.moving();
    }

    public byte[] shot(final String what, final int width, final boolean jpeg) throws Exception {
        byte[] real = jpeg ? pf.grab(what, width) : null;
        if (real != null) return real;
        if (jpeg && !what.equals(Theme.CENTER) && !oldDraw()) {
            // 没在投的时候，给手机看所选主题的样图
            boolean hud = what.equals(Theme.HUD);
            byte[] b = pf.asset("web/art/thumb/" + (hud ? "hud-" : "") + web().get(hud ? "hud" : "theme") + ".webp");
            if (b != null) return b;
        }
        final int[] size = what.equals(Theme.CENTER) ? ui.lastSize() : shape(what);
        final int w = Math.max(120, Math.min(width <= 0 ? size[0] : width, size[0])), h = Math.max(1, Math.round(w * size[1] / (float) size[0]));
        // 只有画的那一下占用界面线程，压缩图片在调用者的网络线程上做
        final Exception[] bad = {null};
        byte[] b = pf.render(w, h, jpeg, new Platform.Draw() {
            @Override public void draw(final Gfx g, final int cw, final int ch) {
                try {
                    onUi(new Callable<Object>() {
                        @Override public Object call() {
                            if (what.equals(Theme.CENTER)) {
                                g.scale(cw / (float) size[0]);
                                // 当作一次真正的重画：应用在后台时，手机点的位置也能对上
                                ui.draw(g, size[0], size[1]);
                            } else drawWith(new Painter(), what, g, cw, ch, env(what));
                            return null;
                        }
                    });
                } catch (Exception e) { bad[0] = e; }
            }
        });
        if (bad[0] != null) throw bad[0];
        return b;
    }

    // ------------------------------------------------------------ 调试服务

    public boolean debugOn() { return http.running(); }
    public int port() { return port; }
    public String debugError() { return debugError; }

    public void debug(boolean on) {
        prefs.set("debug", on);
        if (!on) {
            http.stop();
            discovery.stop();
            pairing.shut();
            box.step("调试", "手机调试已关闭");
            return;
        }
        debugError = "";
        try { port = http.start((int) prefs.num("port", Discovery.HTTP_PORT)); }
        catch (IOException e) {
            debugError = "端口被占用，手机调试没有打开：" + e.getMessage();
            box.bad("调试", debugError);
            return;
        }
        try {
            discovery.start(new Discovery.Info() {
                @Override public Map<String, Object> info() { return hello(); }
            });
        } catch (IOException e) {
            // 找不到车机时还可以手动输地址，所以不算失败
            debugError = "手机搜不到车机，请在手机上手动输入地址";
            box.warn("调试", "自动发现没有打开：" + e.getMessage());
        }
        box.step("调试", "手机调试已打开，端口 " + port);
    }

    public Map<String, Object> hello() {
        String id = prefs.str("id", "");
        if (id.isEmpty()) prefs.set("id", id = UUID.randomUUID().toString().substring(0, 8));
        return Json.map("app", "cockpitlab", "proto", 1, "id", id, "name", prefs.str("carName", "我的坦克400"),
                "port", port, "version", pf.version());
    }

    /** 网络线程借用界面线程办事 */
    public <T> T onUi(Callable<T> c) throws Exception {
        FutureTask<T> f = new FutureTask<T>(c);
        pf.runUi(f);
        try { return f.get(6, TimeUnit.SECONDS); }
        catch (ExecutionException e) {
            if (e.getCause() instanceof Exception) throw (Exception) e.getCause();
            throw e;
        } catch (TimeoutException e) {
            f.cancel(false);
            throw new HttpServer.Halt(503, "车机界面 6 秒没有响应");
        }
    }

    // ------------------------------------------------------------ 状态

    public Map<String, Object> state() {
        long up = pf.up();
        lookDisks();
        List<Object> outs = new ArrayList<Object>(), scr = new ArrayList<Object>(), vals = new ArrayList<Object>(), th = new ArrayList<Object>();
        for (Guard.Out o : guard.all()) {
            Platform.Screen s = target(o.name);
            outs.add(Json.map("id", o.name, "name", Theme.screenName(o.name), "state", o.state, "display", o.display,
                    "left", guard.trialLeft(o.name), "lock", o.lockReason, "pick", s == null ? -1 : s.id,
                    "trusted", s != null && guard.trusted(o.name, s.sign())));
        }
        for (Platform.Screen s : pf.screens())
            scr.add(Json.map("id", s.id, "name", s.name, "w", s.w, "h", s.h, "dpi", s.dpi, "main", s.main, "open", s.presentation));
        for (Sig s : Sig.values()) {
            SignalStore.Val v = sig.last(s);
            if (v == null) continue;
            vals.add(Json.map("key", s.key, "name", s.label, "unit", s.unit, "v", s.textual() ? v.text : (Object) (Math.round(v.num * 100) / 100.0),
                    "src", v.src, "age", up - v.at, "fresh", up - v.at <= s.maxAge));
        }
        for (Theme t : themes.all()) th.add(Json.map("id", t.id, "name", t.name, "builtin", t.builtin));
        Boolean pk = truth.parked(up);
        Map<String, Object> srcs = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, Src> e : sources().entrySet()) srcs.put(e.getKey(), e.getValue().state);
        return Json.map("version", pf.version(), "name", hello().get("name"), "safeMode", guard.safeMode(), "findings", guard.findings(),
                "demo", sig.isDemo(), "scene", demo.scene(), "parked", pk, "outs", outs, "screens", scr, "signals", vals,
                "sources", srcs, "run", run, "theme", theme.id, "themes", th, "roots", files.roots(), "job", desk.state(), "seq", box.lastSeq(), "logError", box.writeError(),
                "capture", cap.phase(), "web", web(), "media", media.list(), "looks", oldDraw() ? null : Looks.all(), "steerHeat", steerHeatState(), "cams", cams.state(), "up", update());
    }

    /** 应用更新到哪一步了，没有这个功能就是 null */
    public Map<String, Object> update() { return pf.updates() == null ? null : pf.updates().state(); }

    /** 诊断报告。去掉配对信息；不含车架号、位置和序列号 */
    public Map<String, Object> report() {
        Map<String, Object> m = state(), env = new LinkedHashMap<String, Object>();
        for (String k : new String[]{"pick.cluster", "pick.hud", "trust.cluster", "trust.hud", "lock.cluster", "lock.hud", "safe.cluster",
                "safe.hud", "carlink", "qnxlink", "bus", "busGood", "busLock", "lock.carlink", "overlay", "auto", "fgOnly", "clear.cluster", "clear.hud", "starts"}) if (prefs.raw(k) != null) env.put(k, prefs.raw(k));
        List<Object> vals = new ArrayList<Object>();
        for (Object o : Json.arr(m.get("signals"))) {
            Map<String, Object> v = Json.obj(o);
            String key = Json.str(v, "key", "");
            // 路名、航向、海拔能看出人在哪里，只留“有没有”
            if (key.startsWith("nav") || key.equals("heading") || key.equals("altitude") || key.equals("odo")) v.put("v", "已隐藏");
            vals.add(v);
        }
        m.put("signals", vals);
        Reports.hide(m);
        m.put("settings", env);
        m.put("bus", bus.facts());
        m.put("slowestSaveMs", prefs.slowest());
        m.put("environment", pf.facts());
        m.put("time", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date(pf.wall())));
        return m;
    }
}
