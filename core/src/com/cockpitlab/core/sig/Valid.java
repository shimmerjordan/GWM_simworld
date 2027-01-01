package com.cockpitlab.core.sig;

import com.cockpitlab.core.json.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * 总线上的转速、油门、节气门、扭矩现在算不算数；不算数，是为什么。
 *
 * 1. 报文里的东西变了，那边才转发一条。油门踩着不动，可以几分钟没有下一条。所以总线还在走，最后那个数就还算数。
 *    转速不一样：发动机转着它就一直在变，一秒半没有新的就不算了。
 * 2. 日志说发动机停着，转速就是 0。别的时候，没有就是没有，不编。
 * 3. 报文里有几位标志，说数有没有效。意思是照公开的表猜的，这台车上还没见过，所以只记下来，不拿它藏数。
 */
public final class Valid {
    public static final String NONE = "车上还没发", STILL = "发动机转起来才有", BAD = "车上说这个数无效", CLASH = "和发动机状态对不上", STALE = "车上停发了", DEAD = "总线没有动静";
    /** 给画面的四项 */
    static final String[] KEYS = {"rpm", "pedal", "throttle", "torque"};

    /** 总线多久没有一条算断；转着的转速多久没有新的就不算 */
    private static final long QUIET = 1000, SPIN = 1500;
    /** 写着“没有”要站住多久才当真；怪数后面多久没有下文就当真；和发动机对不上多久才藏；多久的怪事才记一笔 */
    private static final long STAND = 300, ALONE = 400, PROOF = 3000, LONG = 10000;
    /** 转速最高到多少；两处油门差多少以内算一样，动了多少才算动过，都是百分点 */
    private static final double TOP = 7000, NEAR = 4, MOVED = 5;
    /** 挡位稳住以后，转速该和车速成比例。齿比照 9AT，265/65 R18 轮胎，主减速比 4.1 是按坦克 500 取的，所以只用来记一笔 */
    private static final double[] RATIO = {0, 5.288, 3.243, 2.252, 1.636, 1.211, 1, 0.867, 0.717, 0.598};
    private static final double PER = 4.1 * 60 / 3.6 / 2.5186;

    /** 一个数最后的样子。odd 是还没当真的怪数，gone 是从什么时候起写着“没有” */
    private static final class One {
        double v, odd;
        long at, oddAt, gone;
        int odds;
    }

    /** 公开的表里：0 无效，1 有效；两位的还有 2 正在准备，3 保留。beside 是它旁边的数，没写的拿转速对照 */
    private static final class Flag {
        final Can bits, beside;
        final long[] n = new long[4];
        final double[] lo = {1e9, 1e9, 1e9, 1e9}, hi = {-1e9, -1e9, -1e9, -1e9};

        Flag(Can bits, Can beside) { this.bits = bits; this.beside = beside; }
    }

    private static final class Raw {
        byte[] top = new byte[8], was = new byte[8], last = new byte[8];
        double most = -1000;
    }

    private final One[] ones = new One[Can.SHOWN];
    private final Flag[] flags = {new Flag(Can.RPM_OK, Can.ALL[Can.RPM]), new Flag(Can.PEDAL_OK, Can.ALL[Can.PEDAL]), new Flag(Can.PEDAL2_OK, Can.ALL[Can.PEDAL2]), new Flag(Can.DIAG_OK, Can.DIAG), new Flag(Can.ENGINE, null)};
    private final Map<Integer, Raw> raws = new TreeMap<Integer, Raw>();
    private final Map<String, String> notes = new LinkedHashMap<String, String>();
    private final double[] num = {Double.NaN, Double.NaN, Double.NaN, Double.NaN}, ratio = new double[RATIO.length];
    private final long[] at = new long[KEYS.length], ratios = new long[RATIO.length];
    private final String[] why = {STILL, NONE, NONE, NONE};
    private boolean alive, clashed;
    private long clashAt, apartAt, footAt, gearAt, ratioAt;
    /** 第一处油门最后一次来的时候，第二处是多少 */
    private double beside;
    private String gear;
    private int skipped;

    /** before 是上一次连接留下的：记过的事不再记 */
    public Valid(Valid before) {
        for (int i = 0; i < ones.length; i++) ones[i] = new One();
        if (before != null) synchronized (before) { for (String k : before.notes.keySet()) notes.put(k, null); }
    }

    public Valid() { this(null); }

    // ------------------------------------------------------------ 收

    /** 一条原始报文 */
    public synchronized void report(int id, byte[] b, int off, int n, long now) {
        for (int i = 0; i < Can.SHOWN; i++) {
            long raw = Can.ALL[i].id == id ? Can.ALL[i].raw(b, off, n) : -1;
            if (raw >= 0) number(i, Can.ALL[i].value(raw), now);
        }
        for (Flag f : flags) {
            int k = f.bits.id == id ? (int) f.bits.raw(b, off, n) : -1;
            if (k < 0) continue;
            double x = f.beside != null ? f.beside.value(f.beside.raw(b, off, n)) : ones[Can.RPM].at > 0 ? ones[Can.RPM].v : Double.NaN;
            f.n[k]++;
            if (Double.isNaN(x)) continue;
            f.lo[k] = Math.min(f.lo[k], x);
            f.hi[k] = Math.max(f.hi[k], x);
        }
        sample(id, b, off, n);
    }

    /** 收到一个数。NaN 是车上写着“没有” */
    synchronized void number(int i, double x, long now) {
        One o = ones[i];
        if (Double.isNaN(x) || i == Can.RPM && x > TOP) { if (o.gone == 0) o.gone = now; return; }
        if (i == Can.RPM && o.at > 0 && far(x, o.v, now - o.at)) {
            // 转速一步跳不了这么多。只有一条的不理，连着几条才是真的
            o.odds = o.odds > 0 && !far(x, o.odd, now - o.oddAt) ? o.odds + 1 : 1;
            o.odd = x;
            o.oddAt = now;
            if (o.odds == 1) skipped++;
            if (o.odds < 3) return;
        }
        take(i, x, now);
    }

    /** 发动机一毫秒最多变 10 转，再留 500 转的余地 */
    private static boolean far(double a, double b, long ms) { return Math.abs(a - b) > 500 + 10.0 * ms; }

    private void take(int i, double x, long now) {
        One o = ones[i];
        o.v = x;
        o.at = now;
        o.gone = 0;
        o.odds = 0;
        if (i == Can.PEDAL) beside = ones[Can.PEDAL2].v;
    }

    /** 留三条样子：数最大的那条、倒数第二条、最后一条。下次看报告，标志和计数器在哪几位就清楚了 */
    private void sample(int id, byte[] b, int off, int n) {
        int i = id == 0x111 ? Can.RPM : id == 0x060 ? Can.PEDAL : id == 0x271 ? Can.PEDAL2 : id == 0x082 ? Can.TORQUE : -1, from = id == 0x060 ? 8 : 0;
        if (i < 0 || n < from + 8) return;
        Raw r = raws.get(id);
        if (r == null) raws.put(id, r = new Raw());
        byte[] x = r.was;
        r.was = r.last;
        r.last = x;
        System.arraycopy(b, off + from, x, 0, 8);
        double v = Can.ALL[i].value(Can.ALL[i].raw(b, off, n));
        if (v > r.most) { r.most = v; System.arraycopy(x, 0, r.top, 0, 8); }
    }

    // ------------------------------------------------------------ 判断

    /** 每隔几十毫秒判断一次。heard 是总线上最后一次有动静的时刻，后面几个是日志里说的，没有就是 NaN 和 null */
    public synchronized void look(long now, long heard, double eng, double speed, String g, double brake) {
        alive = heard > 0 && now - heard < QUIET;
        One r = ones[Can.RPM];
        // 变了才有下一条：怪数后面没有下文，它就是现在的数
        if (r.odds > 0 && now - r.oddAt > ALONE) take(Can.RPM, r.odd, r.oddAt);
        rpm(now, eng);
        pedal(now);
        plain(2, Can.THROTTLE, now);
        plain(3, Can.TORQUE, now);
        gearing(now, eng, speed, g);
        boolean foot = brake > 0 && !(speed >= 1) && num[1] > MOVED;
        if (!foot) footAt = 0; else if (footAt == 0) footAt = now;
        else if (now - footAt > LONG) note("foot", "车停着、踩着刹车，油门却一直有 " + Math.round(num[1]) + "%");
    }

    private void set(int k, double x, long t, String s) {
        num[k] = s == null ? x : Double.NaN;
        at[k] = t;
        why[k] = s;
    }

    /** 只看这个数自己：能用返回 null */
    private String bad(int i, long now) {
        One o = ones[i];
        if (o.gone > 0 && (o.at == 0 || now - o.gone > STAND)) return BAD;
        return o.at == 0 ? NONE : alive ? null : DEAD;
    }

    private void rpm(long now, double eng) {
        One o = ones[Can.RPM];
        String s = bad(Can.RPM, now);
        if (s == null && o.v > 0 && now - o.at > SPIN) s = STALE;
        boolean off = s == null && (eng == 0 && o.v > 400 || eng == 2 && o.v < 300);
        if (!off) clashAt = 0; else if (clashAt == 0) clashAt = now;
        // 认定对不上以后，再来的也不给看，直到有一条对得上
        if (s == null && !off) clashed = false;
        if (off && (clashed || now - clashAt >= PROOF)) {
            s = CLASH;
            clashed = true;
            note("clash", "转速 " + Math.round(o.v) + " 和发动机状态 " + (int) eng + " 对不上，不显示");
        }
        if (s != null && s != CLASH && eng == 0) set(0, 0, 0, null);
        else set(0, o.v, o.at, s == NONE && !(eng > 0) ? STILL : s);
    }

    private void pedal(long now) {
        One p = ones[Can.PEDAL], q = ones[Can.PEDAL2];
        String a = bad(Can.PEDAL, now), b = bad(Can.PEDAL2, now);
        boolean apart = a == null && b == null && Math.abs(q.v - p.v) > NEAR;
        if (!apart) apartAt = 0; else if (apartAt == 0) apartAt = now;
        else if (now - apartAt > PROOF) note("pedals", "两处油门不一样：" + Math.round(p.v) + "% 和 " + Math.round(q.v) + "%");
        // 第一处好一会儿没有新的，第二处却动了：第一处停了
        boolean stuck = apart && now - p.at > QUIET && Math.abs(q.v - beside) > MOVED;
        if (b == null && (a != null || stuck)) set(1, q.v, q.at, null);
        else set(1, p.v, p.at, a == NONE ? b : a);
    }

    private void plain(int k, int i, long now) { set(k, ones[i].v, ones[i].at, bad(i, now)); }

    private void gearing(long now, double eng, double speed, String g) {
        if (g == null || !g.equals(gear)) { gear = g; gearAt = now; }
        int n = g != null && g.length() == 2 && (g.charAt(0) == 'D' || g.charAt(0) == 'M') ? g.charAt(1) - '0' : 0;
        if (eng != 2 || !(num[0] >= 1100) || !(speed >= 30) || n < 2 || n > 9 || now - gearAt < 1500) { ratioAt = 0; return; }
        double want = speed * PER * RATIO[n], q = num[0] / want;
        ratios[n]++;
        ratio[n] += q;
        if (q > 0.7 && q < 1.4) ratioAt = 0; else if (ratioAt == 0) ratioAt = now;
        else if (now - ratioAt > LONG) note("ratio", "转速 " + Math.round(num[0]) + "，按 " + Math.round(speed) + " km/h、" + g + " 算大约是 " + Math.round(want) + "，差得多。照样显示");
    }

    // ------------------------------------------------------------ 说

    /** 现在算数的数，没有就是 NaN */
    public synchronized double num(int k) { return num[k]; }

    /** 它是什么时候收到的。0 是照日志说的，不是收来的 */
    synchronized long at(int k) { return at[k]; }

    /** 没有数的那几项，各是为什么 */
    public synchronized Map<String, Object> why() {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        for (int k = 0; k < KEYS.length; k++) if (why[k] != null) m.put(KEYS[k], why[k]);
        return m;
    }

    private void note(String key, String text) { if (!notes.containsKey(key)) notes.put(key, text); }

    /** 新记下的事，每件只给一次 */
    public synchronized List<String> notes() {
        List<String> l = new ArrayList<String>();
        for (Map.Entry<String, String> e : notes.entrySet()) if (e.getValue() != null) { l.add(e.getValue()); e.setValue(null); }
        return l;
    }

    /** 给报告：标志每个码出现几次、那时的数最小最大；报文的样子；各挡转速是算出来的几倍，数了几次 */
    public synchronized Map<String, Object> facts() {
        Map<String, Object> f = new LinkedHashMap<String, Object>(), r = new LinkedHashMap<String, Object>(), g = new LinkedHashMap<String, Object>();
        for (Flag x : flags) {
            Map<String, Object> c = new LinkedHashMap<String, Object>();
            for (int k = 0; k < 4; k++) if (x.n[k] > 0) c.put("" + k, x.n[k] + (x.lo[k] > x.hi[k] ? "" : "/" + one(x.lo[k]) + "/" + one(x.hi[k])));
            if (!c.isEmpty()) f.put(x.bits.key, c);
        }
        for (Map.Entry<Integer, Raw> e : raws.entrySet()) r.put("0x" + Integer.toHexString(e.getKey()), hex(e.getValue().top) + " " + hex(e.getValue().was) + " " + hex(e.getValue().last));
        for (int n = 0; n < ratios.length; n++) if (ratios[n] > 0) g.put("D" + n, String.format(Locale.US, "%.2f/%d", ratio[n] / ratios[n], ratios[n]));
        return Json.map("no", why(), "flags", f, "raw", r, "ratio", g, "skip", skipped);
    }

    private static String one(double x) { return String.format(Locale.US, "%.1f", x); }

    private static String hex(byte[] b) {
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(Character.forDigit(x >> 4 & 15, 16)).append(Character.forDigit(x & 15, 16));
        return s.toString();
    }
}
