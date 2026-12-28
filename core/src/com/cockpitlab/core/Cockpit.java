package com.cockpitlab.core;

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
import com.cockpitlab.core.net.HttpServer;
import com.cockpitlab.core.net.Pairing;
import com.cockpitlab.core.sig.Sig;
import com.cockpitlab.core.sig.SignalStore;
import com.cockpitlab.core.sig.Tilt;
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
    public final Pairing pairing;
    public final FileBox files = new FileBox();
    public final Capture cap;
    public final CenterUi ui;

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
        theme = themes.orDefault(prefs.str("theme", "rings"));
        pairing = new Pairing(prefs);
        files.root("inbox", "收到的文件", pf.inbox(), true);
        files.root("themes", "主题", new File(pf.dir(), "themes"), true);
        files.root("images", "主题图片", themes.images(), true);
        files.root("logs", "日志", new File(pf.dir(), "logs"), false);
        files.root("shared", "车机下载目录", pf.shared(), true);
        cap = new Capture(this);
        files.root("captures", "采集包", cap.folder(), false);
        http = new HttpServer(new DebugApi(this));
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
        if (prefs.bool("demo", false)) sig.setDemo(true);
        if (prefs.bool("debug", false)) debug(true);
        if (prefs.bool("carlink", false)) carLink(true); else linkSource();
        pf.runUi(new Runnable() { @Override public void run() { uiThread = Thread.currentThread(); } });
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
        if (carOn()) { pf.carLink(false); guard.end(Guard.LINK); }
        guard.quit();
        halt();
        box.step("退出", "正常退出");
        box.close();
    }

    /** 只停线程和端口，不碰投屏标记。仿真器用它模拟断电和崩溃 */
    public void halt() {
        running = false;
        cap.kill();
        http.stop();
        discovery.stop();
    }

    /** 这个线程兼看门狗，所以不能碰磁盘，也不能去拿界面线程可能攥着的锁 */
    private void loop() {
        long lastSecond = 0;
        while (running) {
            long up = pf.up();
            demo.step(up);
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
            try { Thread.sleep(100); } catch (InterruptedException e) { return; }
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
        long lastSecond = 0, told = 500;
        while (running) {
            box.flush();
            long up = pf.up(), slow = prefs.slowest();
            if (up - lastSecond >= 1000) { lastSecond = up; guard.beat(); }
            if (slow >= told * 2) { told = slow; box.warn("存储", "车机存储很慢，存一次设置花了 " + slow + " 毫秒"); }
            try { Thread.sleep(100); } catch (InterruptedException e) { return; }
        }
    }

    private void second() {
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
                stopOut(o.name, "显示屏 " + o.display + " 不见了");
                ui.toast(Theme.join(Theme.screenName(o.name), "那块屏断开了，已停止"));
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
    public void feed(Sig s, double v, String src, int prio) {
        long now = pf.up();
        cap.fed(s, v, src);
        if (!truth.put(s, v, src, prio, now)) return;
        sig.put(s, v, src, prio, now);
        if (s == Sig.SPEED && v > 5 && sig.isDemo()) {
            pf.runUi(new Runnable() {
                @Override public void run() { if (sig.isDemo()) { demo(false); ui.toast("车在行驶，已退出演示数据"); } }
            });
        }
    }

    public void feedText(Sig s, String v, String src, int prio) {
        long now = pf.up();
        if (truth.putText(s, v, src, prio, now)) sig.putText(s, v, src, prio, now);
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

    public void dropSource(String src) { truth.dropFrom(src); sig.dropFrom(src); }

    public void demo(boolean on) {
        Boolean p = truth.parked(pf.up());
        if (on && Boolean.FALSE.equals(p)) { ui.toast("行驶中不能开演示数据"); return; }
        sig.setDemo(on);
        prefs.set("demo", on);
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
    public void refreshShared() { files.root("shared", "车机下载目录", pf.shared(), true); }

    // ------------------------------------------------------------ 投屏

    public Platform.Screen picked(String out) {
        String sign = prefs.str("pick." + out, "");
        for (Platform.Screen s : pf.screens()) if (!s.main && s.sign().equals(sign)) return s;
        return null;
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
        String need = pf.missing(s, overlay);
        if (need != null) throw new Guard.Refused("need", need);
        box.step("投屏", who + "：准备投到显示屏 " + s.id + "（" + s.name + " " + s.w + "×" + s.h + (overlay ? "，悬浮窗方式" : "") + "）");
        String state;
        try { state = guard.begin(out, s.id, s.sign(), truth.parked(pf.up()), saidParked); }
        catch (Guard.Refused r) { box.warn("投屏", who + "：没有投。" + r.getMessage()); throw r; }
        showing = true;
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

    private void closeWindow(String out) {
        try { pf.close(out); }
        catch (RuntimeException e) { box.crash("关闭窗口", e); }
    }

    public void unlock(String out) {
        guard.unlock(out);
        box.step("保护", label(out) + "：已手动解除锁定");
        if (out.equals(Guard.LINK)) linkSource();
    }

    /** 开机后自动投，只投确认过、没锁住、还在的那块屏 */
    public void autoProject() {
        if (!prefs.bool("auto", false) || guard.safeMode()) return;
        for (Guard.Out o : guard.all()) {
            Platform.Screen s = picked(o.name);
            if (s == null || !o.state.equals(Guard.OFF) || !guard.trusted(o.name, s.sign())) continue;
            try { project(o.name, s.id, false); }
            catch (Guard.Refused r) { box.warn("自动投屏", r.getMessage()); }
        }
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
        e.transparent = prefs.bool("clear." + out, false);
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
        List<Object> outs = new ArrayList<Object>(), scr = new ArrayList<Object>(), vals = new ArrayList<Object>(), th = new ArrayList<Object>();
        for (Guard.Out o : guard.all()) {
            Platform.Screen s = picked(o.name);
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
                "sources", srcs, "run", run, "theme", theme.id, "themes", th, "roots", files.roots(), "seq", box.lastSeq(), "logError", box.writeError(),
                "capture", cap.phase());
    }

    /** 诊断报告。去掉配对信息；不含车架号、位置和序列号 */
    public Map<String, Object> report() {
        Map<String, Object> m = state(), env = new LinkedHashMap<String, Object>();
        for (String k : new String[]{"pick.cluster", "pick.hud", "trust.cluster", "trust.hud", "lock.cluster", "lock.hud", "safe.cluster",
                "safe.hud", "carlink", "lock.carlink", "overlay", "auto", "clear.cluster", "clear.hud", "starts"}) if (prefs.raw(k) != null) env.put(k, prefs.raw(k));
        List<Object> vals = new ArrayList<Object>();
        for (Object o : Json.arr(m.get("signals"))) {
            Map<String, Object> v = Json.obj(o);
            String key = Json.str(v, "key", "");
            // 路名、航向、海拔能看出人在哪里，只留“有没有”
            if (key.startsWith("nav") || key.equals("heading") || key.equals("altitude") || key.equals("odo")) v.put("v", "已隐藏");
            vals.add(v);
        }
        m.put("signals", vals);
        m.remove("roots");
        m.put("settings", env);
        m.put("slowestSaveMs", prefs.slowest());
        m.put("environment", pf.facts());
        m.put("time", new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(new Date(pf.wall())));
        return m;
    }
}
