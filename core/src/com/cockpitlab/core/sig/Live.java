package com.cockpitlab.core.sig;

import com.cockpitlab.core.guard.Prefs;
import com.cockpitlab.core.json.Json;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 给网页画面用的实时数据表。比 {@link Sig} 多得多，按名字存，每个值带收到的时刻。
 *
 * 页面每一帧来问一次“序号 n 之后变了什么”，只拿变了的，所以从收到日志到画出来最多差一帧。
 * 值过没过期由页面按时刻判断，这里不替它决定。
 */
public final class Live {
    /** 断电以后还要能显示的：停车时油量、里程不该变成“--”。hudFw 只在改设置时报一次，也要记住 */
    private static final Set<String> KEEP = new HashSet<String>(Arrays.asList("fuel", "soc", "odo", "ev", "range", "kwh", "tripKm", "tripMin", "tripFuel", "tripV",
            "tp0", "tp1", "tp2", "tp3", "tt0", "tt1", "tt2", "tt3", "hudFw"));
    /** 同一个值反复来，多久才算一次新的。车速例外：页面靠它算加速度，每次都要 */
    private static final long SAME_MS = 250;
    /** 停了这么久再开，算一段新行程 */
    private static final long TRIP_GAP = 2 * 3600 * 1000L;

    private static final class V {
        Object v;
        long at, seq;
    }

    private final Map<String, V> vals = new LinkedHashMap<String, V>();
    private final String run;
    private long seq = 1, cleared, link, setSeq;
    private Map<String, Object> set = new LinkedHashMap<String, Object>();
    private boolean dirty;
    private double tripOdo = Double.NaN;
    private long tripWall, seenWall;

    public Live(String run) { this.run = run; }

    /** 日志还在走。只记时刻，页面靠它判断慢变的值还算不算数 */
    public synchronized void alive(long now) { link = now; }

    public synchronized long link() { return link; }

    public synchronized void put(String k, double v, long now) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return;
        double r = Math.round(v * 10000) / 10000.0;
        set(k, r == Math.rint(r) && Math.abs(r) < 1e15 ? (Object) (long) r : (Object) r, now);
    }

    public synchronized void text(String k, String v, long now) { if (v != null) set(k, v.length() > 80 ? v.substring(0, 80) : v, now); }

    /** 已经拼好的数组或对象 */
    public synchronized void json(String k, Object v, long now) { set(k, v, now); }

    private void set(String k, Object v, long now) {
        V x = vals.get(k);
        if (x == null) vals.put(k, x = new V());
        else if (v.equals(x.v) && now - x.at < (k.equals("speed") ? 1 : SAME_MS)) return;
        if (KEEP.contains(k) && !v.equals(x.v)) dirty = true;
        x.v = v;
        x.at = now;
        x.seq = ++seq;
        notifyAll();
    }

    public synchronized Object get(String k) { V x = vals.get(k); return x == null ? null : x.v; }
    public synchronized long at(String k) { V x = vals.get(k); return x == null ? 0 : x.at; }

    /** 来源没了。停车也要看的那几个留着，只标成旧的 */
    public synchronized void drop(String k) {
        V x = vals.get(k);
        if (x == null) return;
        if (KEEP.contains(k)) { x.at = 0; x.seq = ++seq; } else { vals.remove(k); cleared = ++seq; }
        notifyAll();
    }

    /** 设置变了，让页面马上换 */
    public synchronized void settings(Map<String, Object> m) {
        set = new LinkedHashMap<String, Object>(m);
        setSeq = ++seq;
        notifyAll();
    }

    /** after 之后变了的东西；什么都没变返回空串。日志心跳单独变时，每秒带一次就够 */
    public synchronized String diff(long after, long now, long toldLink) {
        boolean all = after <= 0 || after > seq || after < cleared;
        if (!all && after == seq && link - toldLink < 1000) return "";
        Map<String, Object> v = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, V> e : vals.entrySet()) {
            V x = e.getValue();
            if (all || x.seq > after) v.put(e.getKey(), Arrays.asList(x.v, x.at));
        }
        Map<String, Object> m = Json.map("now", now, "seq", seq, "run", run, "link", link);
        if (all) m.put("clear", true);
        if (all || setSeq > after) m.put("set", set);
        m.put("v", v);
        return Json.write(m);
    }

    /** 同上，顺便把这一份到了第几号、心跳是几点记进 at */
    public synchronized String diff(long after, long now, long[] at) {
        String s = diff(after, now, at[1]);
        if (!s.isEmpty()) { at[0] = seq; at[1] = link; }
        return s;
    }

    /** 等到有新东西，或者等够 ms */
    public synchronized void await(long after, long ms) throws InterruptedException {
        if (seq == after) wait(ms);
    }

    public synchronized long seq() { return seq; }

    // ------------------------------------------------------------ 行程和记忆

    /** 有新的总里程时调用，算出本次行程。原厂行车电脑的数来了，页面就用原厂的 */
    public synchronized void trip(long now, long wall) {
        Object o = get("odo");
        if (!(o instanceof Number)) return;
        double odo = ((Number) o).doubleValue();
        if (Double.isNaN(tripOdo) || odo < tripOdo || wall - seenWall > TRIP_GAP || wall < seenWall - 60000) {
            tripOdo = odo;
            tripWall = wall;
            dirty = true;
        }
        seenWall = wall;
        put("trip", odo - tripOdo, now);
        put("tripT", Math.max(0, wall - tripWall) / 1000, now);
    }

    /** 读回上次记下的值。时刻记成 0，页面知道这是旧的 */
    public synchronized void load(File f) {
        if (!f.isFile() || f.length() > 65536) return;
        try {
            Map<String, Object> m = Json.parseObj(Prefs.read(f));
            for (Map.Entry<String, Object> e : Json.obj(m.get("v")).entrySet())
                if (KEEP.contains(e.getKey()) && e.getValue() instanceof Number && !vals.containsKey(e.getKey()))
                    put(e.getKey(), ((Number) e.getValue()).doubleValue(), 0);
            tripOdo = Json.num(m, "tripOdo", Double.NaN);
            tripWall = (long) Json.num(m, "tripWall", 0);
            seenWall = (long) Json.num(m, "seenWall", 0);
            dirty = false;
        } catch (IOException e) {
            // 读不到就当没有，开车后日志里都会再来一遍
        } catch (Json.ParseError e) {
            // 内容坏了也当没有
        }
    }

    /** 有变化才写 */
    public void save(File f) throws IOException {
        byte[] b;
        synchronized (this) {
            if (!dirty) return;
            dirty = false;
            Map<String, Object> v = new LinkedHashMap<String, Object>();
            for (Map.Entry<String, V> e : vals.entrySet()) if (KEEP.contains(e.getKey())) v.put(e.getKey(), e.getValue().v);
            Map<String, Object> m = Json.map("v", v, "tripWall", tripWall, "seenWall", seenWall);
            if (!Double.isNaN(tripOdo)) m.put("tripOdo", tripOdo);
            b = Json.write(m).getBytes("UTF-8");
        }
        Prefs.writeAtomic(f, b);
    }

    /** 给测试和诊断看 */
    public synchronized List<String> keys() { return new java.util.ArrayList<String>(vals.keySet()); }
}
