package com.cockpitlab.core.sig;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.cap.Fdb;
import com.cockpitlab.core.json.Json;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * 发动机转速和油门：从车内总线 FDBus 上读，原厂仪表也是从那里拿的。日志里没有这些。
 *
 * 1. 只订阅，不发指令，Fdb 里没有发指令的代码。开关默认开着，车主可以关。
 * 2. 那边的服务还管着 HUD 和空调。收的线程只收，不干别的；没上电、日志断了就马上断开，画面上用不到的过半分钟也断开。
 * 3. 头一次要停稳。头几次连之前先记一笔，车机因此重启过就锁住，等人点“再试”。只是应用自己没了，不锁。
 * 4. 先听 CAN 原始报文；格式不认识，再听信号服务。后一种的格式没有公开，拿日志里的方向盘角度去对，对上了才用。
 * 5. 读来的数算不算数，由 {@link Valid} 判断。不算数的马上收回，连原因一起交给页面。
 */
public final class BusFeed {
    public static final String LABEL = "内部总线", SRC = "总线";
    private static final int PRIO = QnxParser.PRIO + 1, PROVEN = 3;
    private static final String FRAMES = "fdbus_mcu_ipc", SIGNALS = "fdbus_can_service";
    /** 原始报文的事件号 */
    private static final int FRAME = 0x0100;
    /** 连了多久没事才算这次没事；多久没有用得上的数就算白连；多久没有日志就断开 */
    private static final long CALM = 20000, DULL = 8000, LINK = 6000;
    /** 数没变也要隔这么久说一次：页面两秒没听到就当断了 */
    private static final long AGAIN = 800;
    private static final long[] WAIT = {5000, 10000, 30000, 60000, 300000};
    /** 读着的时候应用自己没了，第几次要歇多久再读。隔了半小时以上的不算“又” */
    private static final long[] REST = {0, 30000, 120000, 600000};
    private static final long AGO = 1800000;
    private static final String[] NAMES = {"转速", "油门", "油门", "节气门", "扭矩"};

    private final Cockpit c;
    private volatile Thread worker;
    private volatile String lock;
    /** 连之前记的那一笔还没划掉 */
    private boolean marked;
    /** 原始报文认不出来，这次运行里不再听它 */
    private volatile boolean strange;
    private volatile Tap tap;
    /** 上一次连接的判断：记过的事换一次连接不再记 */
    private volatile Valid known;
    /** 到这时才接着读 */
    private volatile long rest;
    /** 上次告诉页面的原因 */
    private Map<String, Object> told;
    private volatile long heard;

    /** 到现在一共收到多少条 */
    public long heard() { return heard; }

    public BusFeed(Cockpit c) {
        this.c = c;
        lock = c.prefs.str("busLock", "");
        // 0.6.0 和更早的，应用自己没了也锁
        if (lock.contains("应用突然退出了")) { lock = ""; c.prefs.set("busLock", null); }
        Map<String, Object> m = Json.obj(c.prefs.raw("busMark"));
        if (m.isEmpty()) return;
        String boot = c.pf.bootId();
        if (boot.equals(Json.str(m, "boot", ""))) { exited(boot); return; }
        lock = "上次读的时候，车机重启了。自己熄火或者刚更新的话，点“再试”就行";
        c.prefs.set("busMark", null, "busLock", lock);
        c.box.warn(LABEL, lock);
    }

    /** 车机没重启，只是应用没了：和总线多半没关系，接着读。短时间里一再这样，就一次比一次等得久 */
    private void exited(String boot) {
        Map<String, Object> x = Json.obj(c.prefs.raw("busExit"));
        long now = c.pf.up();
        int n = boot.equals(Json.str(x, "boot", "")) && now - Json.num(x, "at", 0) < AGO ? (int) Json.num(x, "n", 0) + 1 : 0;
        long ms = REST[Math.min(n, REST.length - 1)];
        rest = now + ms;
        c.prefs.set("busMark", null, "busExit", Json.map("boot", boot, "at", now, "n", n));
        c.box.warn(LABEL, "上次读着的时候应用退出了" + (ms == 0 ? "，接着读" : "，连着第 " + (n + 1) + " 次，" + ms / 1000 + " 秒后再读"));
    }

    public synchronized void start() {
        if (worker != null) return;
        Thread t = new Thread(new Runnable() { @Override public void run() { loop(); } }, "bus");
        t.setDaemon(true);
        worker = t;
        t.start();
    }

    /** 不等它断开：断开由它自己的线程做，最多几十毫秒 */
    public synchronized void stop() {
        worker = null;
        mark(false);
    }

    /** 车主关掉了 */
    public synchronized void off() {
        stop();
        tell(all("内部总线关着"));
    }

    /** 仿真器用它模拟断电和崩溃：那一笔留着 */
    public synchronized void kill() {
        worker = null;
        marked = false;
    }

    private boolean mine() { return worker == Thread.currentThread(); }

    private final Runnable again = new Runnable() {
        @Override public void run() {
            stop();
            lock = "";
            rest = 0;
            strange = false;
            known = null;
            c.prefs.set("busLock", null, "busGood", null, "busExit", null);
            start();
        }
    };

    private void say(String s, boolean stuck) { if (mine()) c.source(LABEL, s, stuck ? "再试" : null, stuck ? again : null); }

    /** 还没连上，或者不该连：四项都没有数，是同一个原因。只要第一句 */
    private static Map<String, Object> all(String why) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (String k : Valid.KEYS) m.put(k, why.split("。")[0]);
        return m;
    }

    /** 关掉以后，旧的线程不能再改它 */
    private synchronized void why(Map<String, Object> m) { if (mine()) tell(m); }

    private void tell(Map<String, Object> m) { if (!m.equals(told)) c.live.json("why", told = m, c.pf.up()); }

    private synchronized void mark(boolean on) {
        if (marked == on || on && c.prefs.num("busGood", 0) >= PROVEN) return;
        marked = on;
        c.prefs.set("busMark", on ? Json.map("boot", c.pf.bootId()) : null);
    }

    /** 现在为什么不该连，能连返回 null */
    private String hold() {
        if (!lock.isEmpty()) return lock;
        if (c.guard.safeMode()) return "安全模式下不读";
        if (!c.needed(Needs.BUS)) return QnxFeed.REST;
        long now = c.pf.up(), link = c.live.link();
        if (now < rest) return "应用连着退出了几次，过一会儿再读";
        if (link == 0 || now - link > LINK) return "等实车数据";
        SignalStore.Val ign = c.truth.last(Sig.IGNITION);
        if (ign != null && ign.num != 4) return "没上电";
        return c.prefs.num("busGood", 0) < 1 && !c.heatingParked() ? "头一次要停好车、挂 P 挡" : null;
    }

    private void loop() {
        int bad = 0;
        while (mine()) {
            String why = hold();
            if (why != null) {
                why(all(why));
                say(why, !lock.isEmpty() || c.pf.up() < rest);
                bad = 0;
                nap(500);
                continue;
            }
            try {
                session();
                bad = 0;
            } catch (IOException e) {
                String s = QnxFeed.own(e);
                if (s == null) { c.box.info(LABEL, e.toString()); s = "出错了"; }
                long wait = WAIT[Math.min(bad++, WAIT.length - 1)];
                c.box.warn(LABEL, "没读到：" + s);
                say("没读到：" + s, true);
                why(all("没读到：" + s));
                for (long to = c.pf.up() + wait; mine() && c.pf.up() < to && hold() == null; ) nap(200);
            } catch (RuntimeException e) {
                c.box.crash(LABEL, e);
                say("出错了，先停下", true);
                why(all("出错了，先停下"));
                return;
            }
        }
    }

    private static void nap(long ms) { try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

    /** 从问地址到断开。正常断开就返回，没读到东西就抛异常 */
    private void session() throws IOException {
        why(all("正在连接"));
        say("正在连接", false);
        mark(true);
        try {
            Map<String, Integer> at = null;
            String host = null, why = "没有地址";
            int base = 0;
            for (String hp : c.pf.bus()) {
                int k = hp.lastIndexOf(':');
                base = Integer.parseInt(hp.substring(k + 1));
                try {
                    at = Fdb.where(hp.substring(0, k), base, 1500, FRAMES, SIGNALS);
                    host = hp.substring(0, k);
                    break;
                } catch (IOException e) { why = "连不上"; c.box.info(LABEL, hp + " 连不上：" + e.getMessage()); }
            }
            if (host == null) throw new IOException(why);
            // 名字服务不肯说，就用这台车两次开机都一样的端口
            Integer raw = at.get(FRAMES), sig = at.get(SIGNALS);
            c.box.info(LABEL, host + " 上：原始报文 " + (raw == null ? "没登记" : "端口 " + raw) + "，信号服务 " + (sig == null ? "没登记" : "端口 " + sig));
            if (!strange) {
                if (listen(host, raw == null ? base + 11 : raw, true)) return;
                if (!mine() || hold() != null) return;
                strange = tap.dull;
            }
            if (!listen(host, sig == null ? base + 5 : sig, false) && mine() && hold() == null) throw new IOException(tap.why);
        } finally { if (mine()) mark(false); }
    }

    /** 连上一个服务，一直听到不该听了为止。返回有没有听到用得上的 */
    private boolean listen(String host, int port, boolean frames) {
        final Tap t = tap = new Tap(host + ":" + port, frames, known);
        known = t.valid;
        Fdb f = null;
        try {
            f = Fdb.open(host, port, 2000);
            final boolean[] asked = new boolean[Can.ALL.length];
            if (frames) f.listen(FRAME); else f.listen(topics(asked));
            final Fdb link = f;
            Thread r = new Thread(new Runnable() { @Override public void run() { t.read(link); } }, "bus-read");
            r.setDaemon(true);
            r.start();
            long looked = 0;
            boolean calm = false;
            while (mine() && t.why == null) {
                nap(40);
                show(t);
                long now = c.pf.up();
                if (now - looked < 500) continue;
                looked = now;
                if (hold() != null) break;
                // 画面换了，要的多了就再订几个。不要了的不去退订，用不到了整个断开
                if (!frames) f.listen(topics(asked));
                t.compare();
                if (!t.good && now - t.from > DULL && (frames || t.n == 0)) { t.dull = true; t.why = t.n == 0 ? "连上了，但没有数据" : "报文的格式不认识"; break; }
                if (t.same + t.off > 40 && t.off > t.same) { t.good = false; t.dull = true; t.why = "读到的数和仪表对不上"; break; }
                say(t.state(log("eng")), false);
                for (String s : t.valid.notes()) c.box.warn(LABEL, s);
                if (!calm && now - t.from > CALM) { calm = true; mark(false); if (c.prefs.num("busGood", 0) < PROVEN) c.prefs.set("busGood", c.prefs.num("busGood", 0) + 1, "busExit", null); }
            }
        } catch (IOException e) { t.why = "端口 " + port + " 连不上"; }
        finally {
            t.on = false;
            if (f != null) f.close();
            for (int k = 0; k < Valid.KEYS.length; k++) drop(k);
            c.box.step(LABEL, "断开" + (t.why == null ? "" : "，" + t.why) + "。" + Json.write(t.facts()));
        }
        return t.good;
    }

    /** 信号服务里还要订哪几个：画面上要的，加上拿来核对的方向盘和轮速 */
    private int[] topics(boolean[] asked) {
        int[] r = new int[asked.length];
        int n = 0;
        for (int i = 0; i < Can.WHEEL + 4; i++) {
            if (asked[i] || i < Can.SHOWN && !c.needed(Needs.of(Can.ALL[i].key) & Needs.BUS)) continue;
            asked[i] = true;
            r[n++] = Can.ALL[i].sid();
        }
        return Arrays.copyOf(r, n);
    }

    /** 算数的、画面上要的交给画面，不算数的马上收回 */
    private void show(Tap t) {
        long now = c.pf.up(), last;
        synchronized (t) { last = t.last; }
        t.valid.look(now, last, log("eng"), c.truth.num(Sig.SPEED, now), c.truth.text(Sig.GEAR, now), log("brake"));
        for (int k = 0; k < Valid.KEYS.length; k++) {
            double x = c.needed(Needs.RPM << k) ? t.valid.num(k) : Double.NaN;
            if (Double.isNaN(x)) {
                if (t.told[k] > 0) drop(k);
                t.told[k] = 0;
                continue;
            }
            long at = t.valid.at(k);
            boolean fresh = at > t.shown[k];
            if (!fresh && x == t.was[k] && now - t.told[k] < AGAIN) continue;
            if (fresh) t.shown[k] = at;
            t.was[k] = x;
            t.told[k] = now;
            if (k == 0) c.feed(Sig.RPM, x, SRC, PRIO, fresh ? at : now); else c.live.put(Valid.KEYS[k], x, fresh ? at : now);
        }
        why(t.valid.why());
    }

    private void drop(int k) { if (k == 0) c.dropSource(SRC); else c.live.drop(Valid.KEYS[k]); }

    /** 日志里最后说的，没说过就是 NaN */
    private double log(String k) {
        Object o = c.live.get(k);
        return o instanceof Number ? ((Number) o).doubleValue() : Double.NaN;
    }

    /** 给诊断看 */
    public Map<String, Object> facts() {
        Tap t = tap;
        return t == null ? null : t.facts();
    }

    /** 收的那一边，只记最新的数 */
    private final class Tap implements Fdb.Sink {
        final String place;
        final boolean frames;
        final double[] v = new double[Can.ALL.length], was = new double[Valid.KEYS.length];
        /** 每个数最后一次收到的时刻；交给画面的四项，各是哪一刻收到的、哪一刻说的 */
        final long[] at = new long[v.length], shown = new long[Valid.KEYS.length], told = new long[Valid.KEYS.length];
        final long from = c.pf.up();
        final Valid valid;
        /** good 是认得出格式，dull 是连得上但用不了 */
        volatile boolean on = true, good, dull;
        volatile String why;
        long n, last, gap;
        /** 和日志对上、对不上各几次 */
        int same, off;
        /** 报文编号 → 几条、最长隔多久、上次什么时候、通道、多长 */
        private final Map<Integer, long[]> ids = new TreeMap<Integer, long[]>();
        private final List<String> odd = new ArrayList<String>();
        /** 不带数据的短消息，说的可能是“这个报文停了、又来了”：编号和最后一个字节 → 几次 */
        private final Map<String, Integer> brief = new TreeMap<String, Integer>();
        /** 信号服务的消息里，数的后面还有几个字节。-1 是还不知道 */
        private int tail = -1, tries;
        private final int[] hits = new int[24];

        Tap(String place, boolean frames, Valid before) { this.place = place; this.frames = frames; valid = new Valid(before); }

        void read(Fdb f) {
            try { while (on) if (!f.read(this)) { why = "对面断开了"; return; } }
            catch (IOException e) {
                String s = QnxFeed.own(e);
                if (on) why = s == null ? "断开了" : s;
                if (on && s == null) c.box.info(LABEL, "断开：" + e);
            }
        }

        @Override public void refused(String s) { why = s; }

        @Override public synchronized void event(int code, byte[] b, int off, int len) {
            long now = c.pf.up();
            heard++;
            if (n++ > 0) gap = Math.max(gap, now - last);
            last = now;
            boolean known = frames ? code == FRAME && frame(b, off, off + len, now) : signal(code, b, off, len, now);
            if (!known && odd.size() < 6) odd.add(code + ":" + hex(b, off, Math.min(len, 48)));
        }

        /** 0a、长度，然后是：通道、?、数据长度、?、编号三个字节、数据。一条消息里可能有几份 */
        private boolean frame(byte[] b, int p, int end, long now) {
            boolean any = false;
            while (p + 1 < end && b[p] == 0x0a) {
                int len = 0, s = 0;
                p++;
                do { len |= (b[p] & 127) << s; s += 7; } while (b[p++] < 0 && p < end && s < 21);
                if (len == 6 && p + len <= end) {
                    String k = "0x" + Integer.toHexString((b[p + 2] & 255) << 16 | (b[p + 3] & 255) << 8 | b[p + 4] & 255) + ":" + (b[p + 5] & 255);
                    if (brief.containsKey(k) || brief.size() < 80) brief.put(k, brief.containsKey(k) ? brief.get(k) + 1 : 1);
                    return true;
                }
                if (len < 8 || p + len > end || (b[p + 2] & 255) != len - 7) return any;
                int id = (b[p + 4] & 255) << 16 | (b[p + 5] & 255) << 8 | b[p + 6] & 255;
                note(id, b[p] & 255, len - 7, now);
                for (int i = 0; i < v.length; i++) if (Can.ALL[i].id == id) keep(i, Can.ALL[i].raw(b, p + 7, len - 7), now);
                valid.report(id, b, p + 7, len - 7, now);
                p += len;
                any = true;
            }
            // 认得出编号就算格式对：发动机没转时，车上可能不发转速
            if (ids.size() > 4) good |= any;
            return any;
        }

        private boolean signal(int code, byte[] b, int off, int len, long now) {
            boolean any = false;
            for (int i = 0; i < v.length; i++) {
                Can s = Can.ALL[i];
                if (s.sid() != code) continue;
                note(code, 0, len, now);
                if (tail < 0 && i == Can.STEER) learn(b, off, len);
                if (tail < 0 || len < tail + s.bytes()) continue;
                long raw = big(b, off + len - tail - s.bytes(), s.bytes());
                keep(i, raw, now);
                if (i < Can.SHOWN) valid.number(i, s.value(raw), now);
                good = any = true;
            }
            return any;
        }

        /** 拿日志里的方向盘角度，找出数在倒数第几个字节 */
        private void learn(byte[] b, int off, int len) {
            Object o = c.live.get("steer");
            if (!(o instanceof Number)) return;
            double want = Math.abs(((Number) o).doubleValue()) / Can.ALL[Can.STEER].k;
            if (want < 20) return;
            tries++;
            for (int t = 0; t < hits.length && t + 2 <= len; t++)
                if (Math.abs(big(b, off + len - t - 2, 2) - want) <= 15 && ++hits[t] >= 3 && hits[t] >= tries * 0.9) tail = t;
        }

        private long big(byte[] b, int p, int k) {
            long x = 0;
            for (int i = 0; i < k; i++) x = x << 8 | b[p + i] & 255;
            return x;
        }

        private void keep(int i, long raw, long now) {
            double x = Can.ALL[i].value(raw);
            if (Double.isNaN(x)) return;
            v[i] = x;
            at[i] = now;
        }

        private void note(int id, int channel, int len, long now) {
            long[] x = ids.get(id);
            if (x == null) { if (ids.size() >= 400) return; ids.put(id, x = new long[]{0, 0, now, channel, len}); }
            x[0]++;
            x[1] = Math.max(x[1], now - x[2]);
            x[2] = now;
        }

        /** 日志里也有的几个数，两边比一比 */
        synchronized void compare() {
            long now = c.pf.up();
            for (int i = Can.STEER; i < Can.WHEEL + 4; i++) {
                Object o = c.live.get(Can.ALL[i].key);
                if (!(o instanceof Number) || now - at[i] > 500 || now - c.live.at(Can.ALL[i].key) > 700) continue;
                double a = Math.abs(((Number) o).doubleValue()), d = Math.abs(a - v[i]);
                if (d <= 5 + a * 0.2) same++; else off++;
            }
        }

        synchronized String state(double eng) {
            if (n == 0) return "连上了，还没有数据";
            if (!frames && tail < 0) return "连上了，转一下方向盘来核对";
            if (!good) return "连上了，还没有转速";
            if (Valid.CLASH.equals(valid.why().get(Valid.KEYS[0]))) return "读到的转速和发动机状态对不上，没有显示";
            StringBuilder s = new StringBuilder();
            for (int i = 0; i < Can.SHOWN; i++) if (at[i] > 0 && s.indexOf(NAMES[i]) < 0) s.append(s.length() == 0 ? "正常：" : "、").append(NAMES[i]);
            if (at[Can.RPM] > 0) return s.toString();
            if (s.length() == 0) s.append("正常");
            return s + (eng == 0 ? "。发动机没转，转速是 0" : !(eng > 0) ? "。发动机转起来才有转速" : c.pf.up() - from < 5000 ? "。还没有转速" : "。发动机转着，车上却没有发转速");
        }

        synchronized Map<String, Object> facts() {
            long now = c.pf.up(), sec = Math.max(1, (last > 0 ? last : now) - from) / 1000;
            Map<String, Object> m = Json.map("at", place, "way", frames ? "原始报文" : "信号服务", "sec", sec, "count", n, "gap", gap, "same", same, "off", off, "why", why, "tail", tail), x = new LinkedHashMap<String, Object>(), d = new LinkedHashMap<String, Object>();
            for (int i = 0; i < v.length; i++) if (at[i] > 0) x.put(Can.ALL[i].key + (i == Can.PEDAL2 ? "2" : ""), Math.round(v[i] * 100) / 100.0);
            for (Map.Entry<Integer, long[]> e : ids.entrySet()) { long[] y = e.getValue(); d.put("0x" + Integer.toHexString(e.getKey()), y[0] + "/" + y[1] + "/" + y[3] + "/" + y[4]); }
            m.put("now", x);
            m.putAll(valid.facts());
            m.put("odd", new ArrayList<String>(odd));
            m.put("ids", d);
            m.put("brief", new LinkedHashMap<String, Object>(brief));
            return m;
        }
    }

    /** 不认识的消息留几条样子，好照着改。连着六个以上的字母数字可能是车架号，涂掉 */
    static String hex(byte[] b, int off, int len) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < len; ) {
            int k = i;
            while (k < len && (b[off + k] >= '0' && b[off + k] <= '9' || b[off + k] >= 'A' && b[off + k] <= 'Z')) k++;
            boolean hide = k - i >= 6;
            for (int to = Math.max(k, i + 1); i < to; i++) if (hide) s.append("**"); else s.append(Character.forDigit(b[off + i] >> 4 & 15, 16)).append(Character.forDigit(b[off + i] & 15, 16));
        }
        return s.toString();
    }
}
