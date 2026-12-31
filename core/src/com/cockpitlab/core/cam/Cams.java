package com.cockpitlab.core.cam;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.Platform;
import com.cockpitlab.core.guard.Guard;
import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.net.HttpServer.Halt;
import com.cockpitlab.core.net.HttpServer.Req;
import com.cockpitlab.core.net.HttpServer.Res;
import com.cockpitlab.core.sig.Sig;
import com.cockpitlab.core.sig.SignalStore;
import com.cockpitlab.core.theme.Theme;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 车上的摄像头：手机远程看、打转向时弹出那一侧、悬浮窗。
 *
 * 只用安卓给普通应用的摄像头接口，车机没有开放出来的，这里就列不出来。小窗都是系统的悬浮窗，离开本应用也在。
 * 头几次打开摄像头和第一次投屏一样小心：先记下“正要打开”，之后车机重启或者应用没了，下次就先停用，等人点了再试。
 */
public final class Cams implements Eyes.Back {
    public static final String[] SEATS = {"front", "rear", "left", "right"}, NAMES = {"前", "后", "左", "右"};
    private static final Map<String, Object> SET = Json.map("remote", true, "turn", false, "turnAt", "center", "turnPos", "side", "turnSize", 1, "turnKeep", 0,
            "float", false, "floatWhat", "gauge", "floatSize", 1, "floatX", 0.98, "floatY", 0.06);
    /** 选项只收这几种 */
    private static final Map<String, String> ONLY = only("turnAt", "center|cluster|both", "turnPos", "side|mid", "floatWhat", "gauge|front|rear|left|right");
    private static final long TRY_MS = 8000, CALM_MS = 10000, STUCK_MS = 8000, PEEK_MS = 3000, LOST_MS = 4000;
    /** 顺利打开过这么多次，就不再每次先记一笔 */
    private static final int PROVEN = 3, MOST_SEATS = 8;

    private final Cockpit c;
    private final Eyes eyes;
    private final TurnCam turn = new TurnCam();
    private final Map<String, Eyes.Pane> open = new LinkedHashMap<String, Eyes.Pane>();
    /** 哪一种小窗开不出来，为什么。改了设置再试 */
    private final Map<String, String> bad = new LinkedHashMap<String, String>();
    private final List<Seat> seats = new ArrayList<Seat>();
    private final Map<String, String> fault = new LinkedHashMap<String, String>();
    private final Map<String, Peek> peeks = new LinkedHashMap<String, Peek>();
    private volatile int side, trying;
    private volatile long tryEnd;
    /** 0 没有在留意，-1 已经记下、等第一张画面，其余是第一张画面的时刻 */
    private long marked;
    private volatile boolean cover, dirty = true, stopped;
    /** 上次看到有几路。刚开机时列不全 */
    private int known = -1;
    private volatile String lock;

    /** 正在看的一部手机 */
    private static final class Seat {
        String who;
        Res res;
        Line line;
        /** 从什么时候起一直没写出去，0 是没有卡着 */
        volatile long stuck;
    }

    /** 设置页上的一格小图：只留最新一张，没人来取就停 */
    private final class Peek implements Eyes.Sink {
        final Eyes.Look look;
        volatile byte[] last;
        /** 最近一次有人来取；什么时候断的，0 是没断 */
        volatile long asked = c.pf.up(), ended;
        private Eyes.Watch from;

        Peek(Eyes.Look look) { this.look = look; }
        @Override public void frame(char kind, byte[] data, long us) { if (kind == 'J') last = data; }
        @Override public void end(String why) { ended = c.pf.up(); last = null; }
        /** 已经不要了就马上关掉 */
        synchronized void from(Eyes.Watch w) { if (ended == 0) from = w; else w.close(); }
        synchronized void close() { ended = c.pf.up(); if (from != null) from.close(); from = null; }
    }

    public Cams(Cockpit c, Eyes eyes) {
        this.c = c;
        this.eyes = eyes;
        lock = c.prefs.str("camLock", "");
        Map<String, Object> m = Json.obj(c.prefs.raw("camMark"));
        if (!m.isEmpty()) {
            lock = "上次打开摄像头后，" + (c.pf.bootId().equals(Json.str(m, "boot", "")) ? "应用突然退出了" : "车机重启了") + "。自己熄火或者刚更新的话，点“再试”就行";
            c.prefs.set("camMark", null, "camLock", lock);
            c.box.warn("摄像头", lock);
        }
        if (eyes != null) eyes.back(this);
    }

    private static Map<String, String> only(String... kv) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    // ------------------------------------------------------------ 设置

    private Map<String, Object> set() {
        Map<String, Object> m = new LinkedHashMap<String, Object>(SET);
        m.putAll(Json.obj(c.prefs.raw("cams")));
        return m;
    }

    private boolean on(String k) { return Json.bool(set(), k, false); }

    /** 哪个位置用哪一路 */
    private String at(String seat) { return Json.str(Json.obj(c.prefs.raw("camSeats")), seat, ""); }

    private Eyes.Look look(String id) { return Eyes.Look.of(Json.obj(Json.obj(c.prefs.raw("camLooks")).get(id))); }

    private Eyes.Cam cam(String id) {
        for (Eyes.Cam x : list()) if (x.id.equals(id)) return x;
        return null;
    }

    private List<Eyes.Cam> list() { return eyes == null ? new ArrayList<Eyes.Cam>() : eyes.list(); }

    public static String name(String seat) {
        for (int i = 0; i < SEATS.length; i++) if (SEATS[i].equals(seat)) return NAMES[i];
        return "";
    }

    private String title(String id) {
        for (String s : SEATS) if (at(s).equals(id)) return name(s);
        List<Eyes.Cam> l = list();
        for (int i = 0; i < l.size(); i++) if (l.get(i).id.equals(id)) return "第 " + (i + 1) + " 路";
        return id;
    }

    private String trouble() {
        return eyes == null ? "这里没有摄像头" : c.guard.safeMode() ? "安全模式下不开摄像头" : !lock.isEmpty() ? lock : eyes.trouble();
    }

    /** 界面要显示的全部状况，手机和中控共用 */
    public Map<String, Object> state() {
        List<Object> l = new ArrayList<Object>(), w = new ArrayList<Object>();
        for (Eyes.Cam x : list()) {
            String seat = "";
            for (String s : SEATS) if (at(s).equals(x.id)) seat = s;
            l.add(Json.map("id", x.id, "name", title(x.id), "about", x.name, "w", x.w, "h", x.h, "seat", seat, "look", look(x.id).map(), "bad", fault(x.id)));
        }
        synchronized (seats) { for (Seat s : seats) if (!w.contains(s.who)) w.add(s.who); }
        return Json.map("list", l, "trouble", trouble(), "hold", hold(), "good", c.prefs.num("camGood", 0), "locked", !lock.isEmpty(), "set", set(), "who", w, "bad", new LinkedHashMap<String, Object>(bad),
                "need", eyes == null ? null : eyes.missing(false));
    }

    private String fault(String id) { synchronized (fault) { return fault.get(id); } }

    /** 办一件事。不认识的返回 null。在界面线程上 */
    public Map<String, Object> act(String act, Map<String, Object> m, boolean inCar) throws Halt {
        if (act.equals("camSet")) return change(Json.obj(m.get("set")), inCar);
        if (act.equals("camSeat")) {
            String id = Json.str(m, "id", ""), seat = Json.str(m, "seat", "");
            if (cam(id) == null) throw new Halt(404, "没有这一路摄像头");
            Map<String, Object> s = new LinkedHashMap<String, Object>(Json.obj(c.prefs.raw("camSeats")));
            for (String k : SEATS) if (id.equals(s.get(k))) s.remove(k);
            if (!name(seat).isEmpty()) s.put(seat, id);
            c.prefs.set("camSeats", s);
            // 两边缺了一边，打转向就没得看
            if (on("turn") && (at("left").isEmpty() || at("right").isEmpty())) put("turn", false);
        } else if (act.equals("camLook")) {
            String id = Json.str(m, "id", "");
            if (cam(id) == null) throw new Halt(404, "没有这一路摄像头");
            Map<String, Object> s = new LinkedHashMap<String, Object>(Json.obj(c.prefs.raw("camLooks"))), now = look(id).map();
            now.putAll(Json.obj(m.get("look")));
            s.put(id, Eyes.Look.of(now).map());
            c.prefs.set("camLooks", s);
        } else if (act.equals("camTry")) {
            String s = Json.str(m, "side", "");
            if (!s.isEmpty()) { sides(); allow(); }
            trying = s.equals("left") ? TurnCam.LEFT : s.equals("right") ? TurnCam.RIGHT : TurnCam.NONE;
            tryEnd = c.pf.up() + TRY_MS;
        } else if (act.equals("camAsk")) {
            still(inCar);
            String s = eyes == null ? "这里没有摄像头" : eyes.ask();
            return Json.map("ok", true, "msg", s == null ? "" : s, "cams", state());
        } else if (act.equals("camWindow")) {
            still(inCar);
            String s = eyes == null ? null : eyes.missing(true);
            return Json.map("ok", true, "msg", s == null ? "" : s, "cams", state());
        } else if (act.equals("camAgain")) {
            lock = "";
            c.prefs.set("camLock", null, "camGood", null);
            synchronized (fault) { fault.clear(); }
            c.box.step("摄像头", "重新启用");
        } else return null;
        bad.clear();
        refresh();
        return Json.map("ok", true, "cams", state());
    }

    /** 会在车机上打开系统页面的，车在开着时不让手机来点 */
    private void still(boolean inCar) throws Halt {
        if (!inCar && Boolean.FALSE.equals(c.truth.parked(c.pf.up()))) throw new Halt(409, "车在开着。停好、挂 P 挡以后再点");
    }

    private void put(String k, Object v) {
        Map<String, Object> s = new LinkedHashMap<String, Object>(Json.obj(c.prefs.raw("cams")));
        s.put(k, v);
        c.prefs.set("cams", s);
    }

    private void sides() throws Halt {
        if (cam(at("left")) == null || cam(at("right")) == null) throw new Halt(409, "先给“左”和“右”各选一路摄像头");
    }

    private Map<String, Object> change(Map<String, Object> want, boolean inCar) throws Halt {
        Map<String, Object> s = new LinkedHashMap<String, Object>(Json.obj(c.prefs.raw("cams")));
        for (Map.Entry<String, Object> e : want.entrySet()) {
            String k = e.getKey();
            Object def = SET.get(k), v = e.getValue();
            if (def == null) continue;
            if (k.equals("remote") && !inCar) throw new Halt(403, "这个开关只能在车机上改");
            if (def instanceof Boolean ? !(v instanceof Boolean) : def instanceof Number ? !(v instanceof Number) : !(v instanceof String) || !((String) v).matches(ONLY.get(k))) continue;
            if (k.equals("floatWhat") && !v.equals(Eyes.GAUGE) && cam(at((String) v)) == null) throw new Halt(409, "先给“" + name((String) v) + "”选一路摄像头");
            s.put(k, k.equals("turnKeep") ? Math.max(0, Math.min(10, ((Number) v).intValue())) : v);
        }
        if ((Boolean.TRUE.equals(want.get("turn")) || Boolean.TRUE.equals(want.get("float")) || want.containsKey("turnAt")) && eyes != null && eyes.missing(false) != null) still(inCar);
        if (Boolean.TRUE.equals(want.get("turn"))) { sides(); allow(); }
        if (Json.bool(s, "turn", false) && (want.containsKey("turn") || want.containsKey("turnAt"))) window(Json.str(s, "turnAt", Eyes.CENTER));
        if (Boolean.TRUE.equals(want.get("float"))) window(Eyes.CENTER);
        c.prefs.set("cams", s);
        bad.clear();
        if (Boolean.FALSE.equals(want.get("remote"))) kick("车机上关掉了远程看");
        refresh();
        return Json.map("ok", true, "cams", state());
    }

    /** 要用的小窗现在开得出来吗，开不出来就说缺什么 */
    private void window(String at) throws Halt {
        if (!at.equals(Eyes.CLUSTER)) {
            String s = eyes == null ? "这里开不了小窗" : eyes.missing(true);
            if (s != null) throw new Halt(409, s);
        }
        if (!at.equals(Eyes.CENTER) && cluster() == null) throw new Halt(409, "先在“仪表”里投一次，确认画面正常，才能弹到仪表上");
    }

    /** 仪表那块屏。只用车主确认过画面正常的 */
    private Platform.Screen cluster() {
        Platform.Screen s = c.target(Theme.CLUSTER);
        return s != null && c.guard.trusted(Theme.CLUSTER, s.sign()) ? s : null;
    }

    // ------------------------------------------------------------ 头几次小心一点

    /** 现在为什么不能打开摄像头，能就返回 null */
    private String hold() {
        String s = trouble();
        return s != null ? s : c.prefs.num("camGood", 0) < 1 && Boolean.FALSE.equals(c.truth.parked(c.pf.up())) ? "第一次打开摄像头，先停好车、挂 P 挡" : null;
    }

    private void allow() throws Halt {
        String s = hold();
        if (s != null) throw new Halt(409, s);
    }

    /** 打开之前先落盘。任何线程 */
    private void mark(String id) throws Halt {
        synchronized (fault) {
            fault.remove(id);
            if (c.prefs.num("camGood", 0) >= PROVEN || marked != 0) return;
            if (!c.prefs.set("camMark", Json.map("boot", c.pf.bootId(), "cam", id))) throw new Halt(507, "保护标记存不进去，先不打开。" + c.prefs.error());
            marked = -1;
        }
    }

    /** 出画面以后稳了一阵，就算这次没事 */
    private void calm(long up) {
        synchronized (fault) {
            if (marked <= 0 || up - marked < CALM_MS) return;
            marked = 0;
            c.prefs.set("camMark", null, "camGood", c.prefs.num("camGood", 0) + 1);
        }
    }

    @Override public void cam(String id, String why) {
        synchronized (fault) {
            if (why == null) { fault.remove(id); if (marked < 0) marked = c.pf.up(); }
            else {
                fault.put(id, why);
                // 打不开也算有了结果，车机好好的
                if (marked < 0) { marked = 0; c.prefs.set("camMark", null); }
            }
        }
        if (why != null) c.box.warn("摄像头", title(id) + "：" + why);
        dirty = true;
    }

    // ------------------------------------------------------------ 小窗

    /** 转向灯变了。任何线程 */
    public void turned(int v, long at) { turn.feed(v, at); }

    /** 有小窗要开，或者手机正在看，后台服务就不能退 */
    public boolean busy() {
        if (eyes == null || c.guard.safeMode()) return false;
        synchronized (seats) { if (!seats.isEmpty()) return true; }
        return on("turn") || on("float");
    }

    /** 开机后要不要起来：小窗开着的话，没人打开应用也得在 */
    public static boolean wanted(com.cockpitlab.core.guard.Prefs p) {
        Map<String, Object> m = Json.obj(p.raw("cams"));
        return Json.bool(m, "turn", false) || Json.bool(m, "float", false);
    }

    /** 每 0.1 秒一次，在计时线程上，不能碰磁盘也不能久等 */
    public void step(long up) {
        if (eyes == null || stopped) return;
        synchronized (seats) {
            for (Seat s : seats) if (s.stuck != 0 && up - s.stuck > STUCK_MS) s.res.kill();
        }
        // 日志断了、采集时让出了连接，转向灯就没人报了。当它灭了，不然小窗收不掉
        SignalStore.Val t = c.truth.last(Sig.TURN);
        if (t != null && up - t.at > LOST_MS) turn.feed(TurnCam.NONE, up);
        int want = up < tryEnd && trying != TurnCam.NONE ? trying : on("turn") ? turn.at(up, (long) Json.num(set(), "turnKeep", 0) * 1000) : TurnCam.NONE;
        boolean hide = factory(up);
        if (want == side && hide == cover && !dirty) return;
        // 上一次开不出来的，新打一次转向再试
        final boolean anew = want != side && want != TurnCam.NONE;
        side = want;
        cover = hide;
        dirty = false;
        c.pf.runUi(new Runnable() {
            @Override public void run() {
                if (anew) { bad.remove(Eyes.CENTER); bad.remove(Eyes.CLUSTER); }
                refresh();
            }
        });
    }

    /** 每秒一次，在写盘的线程上 */
    public void tick(long up) {
        if (eyes == null || stopped) return;
        calm(up);
        if (on("turn") || on("float")) {
            int n = list().size();
            if (n != known) { known = n; dirty = true; }
        }
        List<Peek> old = new ArrayList<Peek>();
        synchronized (peeks) {
            for (String k : new ArrayList<String>(peeks.keySet())) if (up - peeks.get(k).asked > PEEK_MS) old.add(peeks.remove(k));
        }
        for (Peek p : old) p.close();
    }

    /** 中控上正显示着原厂的倒车影像或者环视，不去盖它 */
    private boolean factory(long up) {
        if (Integer.valueOf(1).equals(number(c.live.get("avmOn"))) && up - c.live.link() < 6000) return true;
        SignalStore.Val g = c.truth.last(Sig.GEAR);
        return g != null && "R".equals(g.text) && up - g.at <= Sig.GEAR.maxAge;
    }

    private static Integer number(Object o) { return o instanceof Number ? ((Number) o).intValue() : null; }

    /** 按现在的情况算出该开哪些小窗，和已经开着的比，多的收、缺的开。在界面线程上 */
    public void refresh() {
        if (eyes == null || stopped) return;
        Map<String, Eyes.Pane> want = c.guard.safeMode() ? new LinkedHashMap<String, Eyes.Pane>() : want();
        for (String k : new ArrayList<String>(open.keySet())) if (!want.containsKey(k)) { open.remove(k); eyes.shut(k); }
        for (Map.Entry<String, Eyes.Pane> e : want.entrySet()) {
            Eyes.Pane p = e.getValue(), o = open.get(e.getKey());
            if (bad.containsKey(e.getKey()) || p.same(o) && p.x == o.x && p.y == o.y) continue;
            try {
                if (p.what.equals(Eyes.CAM) && !p.same(o)) mark(p.cam);
                open.put(e.getKey(), p);
                eyes.pane(p);
            } catch (Exception x) { drop(e.getKey(), x.getMessage() == null ? x.getClass().getSimpleName() : x.getMessage()); }
        }
    }

    private void drop(String where, String why) {
        open.remove(where);
        bad.put(where, why);
        // 小窗自己没开出来，不关摄像头的事，别记成车机重启
        synchronized (fault) { if (marked < 0) { marked = 0; c.prefs.set("camMark", null); } }
        c.box.warn("小窗", why);
    }

    private Map<String, Eyes.Pane> want() {
        Map<String, Eyes.Pane> w = new LinkedHashMap<String, Eyes.Pane>();
        Map<String, Object> s = set();
        boolean ok = hold() == null;
        int[] room = eyes.room();
        if (side != TurnCam.NONE && ok) {
            String seat = side == TurnCam.LEFT ? "left" : "right", at = Json.str(s, "turnAt", ""), pos = Json.str(s, "turnPos", "").equals("mid") ? "mid" : seat;
            Eyes.Cam x = cam(at(seat));
            if (x != null) {
                int z = (int) Json.num(s, "turnSize", 1);
                if (!at.equals(Eyes.CLUSTER) && !cover && room != null && eyes.missing(false) == null)
                    w.put(Eyes.CENTER, pane(Eyes.CENTER, x, name(seat), -1, onCenter(pos, z, aspect(x), room[0], room[1])));
                Platform.Screen q = at.equals(Eyes.CENTER) ? null : cluster();
                if (q != null) w.put(Eyes.CLUSTER, pane(Eyes.CLUSTER, x, name(seat), q.id, onCluster(pos, z, aspect(x), q.w, q.h)));
            }
        }
        if (Json.bool(s, "float", false) && !cover && room != null && eyes.missing(false) == null) {
            String what = Json.str(s, "floatWhat", Eyes.GAUGE);
            Eyes.Cam x = what.equals(Eyes.GAUGE) ? null : cam(at(what));
            int[] r = afloat((int) Json.num(s, "floatSize", 1), x == null ? 2 : aspect(x), Json.num(s, "floatX", 1), Json.num(s, "floatY", 0), room[0], room[1]);
            if (x == null) w.put(Eyes.FLOAT, new Eyes.Pane(Eyes.FLOAT, Eyes.GAUGE, "", "", Eyes.Look.PLAIN, -1, r[0], r[1], r[2], r[3]));
            else if (ok) w.put(Eyes.FLOAT, pane(Eyes.FLOAT, x, name(what), -1, r));
        }
        String who = watching();
        // 有人远程看的时候，车上的人要看得见
        if (!who.isEmpty() && room != null && eyes.missing(false) == null) {
            int h = room[1] / 20, wide = h * 9;
            w.put(Eyes.NOTE, new Eyes.Pane(Eyes.NOTE, Eyes.TEXT, "", who + " 正在看摄像头", Eyes.Look.PLAIN, -1, (room[0] - wide) / 2, 0, wide, h));
        }
        return w;
    }

    private Eyes.Pane pane(String where, Eyes.Cam x, String title, int display, int[] r) {
        return new Eyes.Pane(where, Eyes.CAM, x.id, title, look(x.id), display, r[0], r[1], r[2], r[3]);
    }

    private double aspect(Eyes.Cam x) {
        double a = x.w > 0 && x.h > 0 ? x.w / (double) x.h : 4 / 3.0;
        return look(x.id).lies() ? 1 / a : a;
    }

    private static int[] box(double h, double aspect, double most) {
        double w = h * aspect;
        if (w > most) { h *= most / w; w = most; }
        return new int[]{(int) Math.round(w), (int) Math.round(h)};
    }

    /** 中控上：左转在左边、右转在右边，上面留一点，不挡最上面那排 */
    static int[] onCenter(String pos, int size, double aspect, int w, int h) {
        int[] b = box(h * new double[]{.42, .52, .64}[in(size)], aspect, w * .46);
        int gap = Math.round(w * .012f), x = pos.equals("left") ? gap : pos.equals("right") ? w - gap - b[0] : (w - b[0]) / 2;
        return new int[]{x, Math.round(h * .13f), b[0], b[1]};
    }

    /** 仪表上：躲开原厂那几盏一直在最上面的灯。它们的位置按 1920×720 记的 */
    static int[] onCluster(String pos, int size, double aspect, int w, int h) {
        double k = w / 1920.0;
        int[] b = box(new int[]{280, 340, 396}[in(size)] * k, aspect, 540 * k);
        int x = (int) Math.round(pos.equals("left") ? 240 * k : pos.equals("right") ? 1674 * k - b[0] : (w - b[0]) / 2.0);
        return new int[]{x, (int) Math.round(556 * h / 720.0) - b[1], b[0], b[1]};
    }

    /** 悬浮窗：fx、fy 是左上角在能挪的范围里的位置，0~1 */
    static int[] afloat(int size, double aspect, double fx, double fy, int w, int h) {
        int[] b = box(h * (aspect > 1.9 ? new double[]{.2, .28, .38} : new double[]{.3, .4, .54})[in(size)], aspect, w * .5);
        return new int[]{(int) Math.round(clamp(fx) * (w - b[0])), (int) Math.round(clamp(fy) * (h - b[1])), b[0], b[1]};
    }

    private static int in(int v) { return Math.max(0, Math.min(2, v)); }
    private static double clamp(double v) { return Double.isNaN(v) ? 0 : Math.max(0, Math.min(1, v)); }

    @Override public void moved(String where, int x, int y) {
        Eyes.Pane p = open.get(where);
        int[] r = eyes.room();
        if (p == null || r == null) return;
        open.put(where, new Eyes.Pane(p.where, p.what, p.cam, p.title, p.look, p.display, x, y, p.w, p.h));
        if (!where.equals(Eyes.FLOAT)) return;
        Map<String, Object> s = new LinkedHashMap<String, Object>(Json.obj(c.prefs.raw("cams")));
        s.put("floatX", Math.round(clamp(x / (double) Math.max(1, r[0] - p.w)) * 1000) / 1000.0);
        s.put("floatY", Math.round(clamp(y / (double) Math.max(1, r[1] - p.h)) * 1000) / 1000.0);
        c.prefs.set("cams", s);
    }

    @Override public void closed(String where) {
        if (where.equals(Eyes.FLOAT)) { put("float", false); c.box.step("悬浮窗", "在屏上关掉了"); }
        else if (!where.equals(Eyes.NOTE)) { turn.dismiss(); tryEnd = 0; side = TurnCam.NONE; }
        refresh();
    }

    @Override public void failed(String where, String why) { if (open.containsKey(where)) { eyes.shut(where); drop(where, why); } }

    /** 应用要退出了 */
    public void stop() {
        stopped = true;
        kick("座舱工坊退出了");
        if (eyes == null) return;
        synchronized (peeks) { for (Peek p : peeks.values()) p.close(); peeks.clear(); }
        for (String k : new ArrayList<String>(open.keySet())) eyes.shut(k);
        open.clear();
        synchronized (fault) { if (marked != 0) { marked = 0; c.prefs.set("camMark", null); } }
    }

    // ------------------------------------------------------------ 给手机和中控页看

    /** 设置页上的小图：马上给最新的一张，还没有就返回 null。一直有人来取就一直开着。任何线程 */
    public byte[] peek(String id, int w) throws Exception {
        if (cam(id) == null) throw new Halt(404, "没有这一路摄像头");
        Eyes.Look k = look(id);
        long up = c.pf.up();
        Peek p, old;
        synchronized (peeks) {
            old = peeks.get(id);
            if (old != null) {
                old.asked = up;
                // 断了的隔一会儿再试，不能一直敲门
                if (old.look.equals(k) && (old.ended == 0 || up - old.ended < PEEK_MS)) return old.last;
            }
            allow();
            peeks.put(id, p = new Peek(k));
            if (old != null && old.ended == 0) p.last = old.last;
        }
        if (old != null) old.close();
        try {
            mark(id);
            p.from(eyes.watch(id, k, Math.max(160, Math.min(1280, w)), true, p));
        } catch (Exception e) { p.close(); throw e; }
        return p.last;
    }

    private String watching() {
        StringBuilder b = new StringBuilder();
        List<String> l = new ArrayList<String>();
        synchronized (seats) { for (Seat s : seats) if (!l.contains(s.who)) l.add(s.who); }
        for (String s : l) b.append(b.length() == 0 ? "" : "、").append(s);
        return b.toString();
    }

    /** 让正在看的手机都断开。还能看的会自己再连上 */
    public void kick(String why) {
        synchronized (seats) { for (Seat s : seats) s.line.end(why); }
    }

    /** 一直往外送一路画面，直到手机不看了。在网络线程上 */
    public void live(Req q, Res r, String who) throws Exception {
        String id = q.q("id", "");
        if (!on("remote")) throw new Halt(403, "车机上关掉了远程看");
        if (cam(id) == null) throw new Halt(404, "没有这一路摄像头");
        allow();
        // 每一路占一条连接，都占满了，连“停止投屏”都点不动
        synchronized (seats) { if (seats.size() >= MOST_SEATS) throw new Halt(409, "看的手机太多了，等一会儿"); }
        mark(id);
        Line line = new Line();
        Seat me = new Seat();
        me.who = who;
        me.res = r;
        me.line = line;
        Eyes.Watch w = eyes.watch(id, look(id), (int) Math.max(160, Math.min(1920, q.qn("w", 640))), false, line);
        line.from = w;
        boolean first;
        synchronized (seats) { first = watching().isEmpty(); seats.add(me); }
        if (first) c.box.step("摄像头", who + " 开始远程看");
        dirty = true;
        // 正在打开的时候关掉了
        if (stopped || !on("remote")) line.end("车机上关掉了远程看");
        try {
            DataOutputStream o = new DataOutputStream(new BufferedOutputStream(r.stream("application/octet-stream"), 65536));
            while (true) {
                CamWire.Frame f = line.take(1500);
                me.stuck = c.pf.up();
                CamWire.write(o, f == null ? CamWire.text('N', "") : f);
                o.flush();
                me.stuck = 0;
                if (f != null && f.kind == 'E') break;
            }
        } finally {
            w.close();
            boolean last;
            synchronized (seats) { seats.remove(me); last = seats.isEmpty(); }
            if (last) c.box.step("摄像头", "没有人在远程看了");
            dirty = true;
        }
    }

    /** 等着送出去的画面。手机收得慢就丢掉旧的，从下一张完整的接着送，不越积越多 */
    static final class Line implements Eyes.Sink {
        private static final int MOST = 45, HEAVY = 3 << 20;
        private final ArrayDeque<CamWire.Frame> q = new ArrayDeque<CamWire.Frame>();
        private CamWire.Frame head;
        private int bytes;
        /** 丢过东西，要等下一张完整的才能接着送 */
        private boolean broken = true, over;
        volatile Eyes.Watch from;

        @Override public void frame(char kind, byte[] data, long us) {
            boolean ask = false;
            synchronized (this) {
                if (over) return;
                CamWire.Frame f = new CamWire.Frame(kind, us, data);
                if (kind == 'C') head = f;
                if (kind == 'J') { q.clear(); bytes = 0; }
                if (q.size() >= MOST || bytes > HEAVY) {
                    q.clear();
                    bytes = 0;
                    broken = true;
                    if (head != null && kind != 'C') { q.add(head); bytes += head.data.length; }
                }
                if (kind == 'K') broken = false;
                if (kind == 'P' && broken) ask = true;
                else { q.add(f); bytes += data.length; notifyAll(); }
            }
            Eyes.Watch w = from;
            if (ask && w != null) w.fresh();
        }

        @Override public synchronized void end(String why) {
            if (over) return;
            over = true;
            q.clear();
            bytes = 0;
            broken = true;
            q.add(CamWire.text('E', why));
            notifyAll();
        }

        synchronized CamWire.Frame take(long ms) throws InterruptedException {
            if (q.isEmpty()) wait(ms);
            CamWire.Frame f = q.poll();
            if (f != null) bytes -= f.data.length;
            return f;
        }
    }
}
