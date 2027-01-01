package com.cockpitlab.core.sig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 解析 2024 款坦克400 Hi4-T 车外 QNX 系统（slog2info）的只读实时日志。
 * 规则都用 2026-12-29 / 2026-12-30 的实车采集核对过；没有直接证据、靠推断的，在旁边写明“推断”。
 *
 * 一秒有五百多行，所以不用正则：先看是哪个程序写的，再按编号或关键字取数。
 */
public final class QnxParser {
    public static final String SRC = "QNX";
    public static final int PRIO = 12;

    public interface Sink {
        void num(Sig s, double v);
        void text(Sig s, String v);
        /** 只给网页画面用的值 */
        default void live(String k, double v) { }
        /** 文字、数组、对象 */
        default void json(String k, Object v) { }
    }

    /** 转向灯灭了这么久还没再亮，才算关了。实车一亮一灭共 0.71 秒 */
    private static final long TURN_HOLD = 900;
    /** avasSvr 写车速比 PRO 早三十毫秒，两边都收的话旧值会盖掉新值，所以 PRO 只当替补 */
    private static final long ESP_FRESH = 400;
    /** PRO 65578 一行九个数，四个门在第 1、3、5、7 个：左前、右前、左后、右后 */
    private static final String[] DOORS = {"dFL", null, "dFR", null, "dRL", null, "dRR"};
    /** 环视程序写的五个门 */
    private static final String[] AVM_DOORS = {"DriverDoorSts:", "PsngrDoorSts:", "LHRDoorSts:", "RHRDoorSts:", "TrunkDoorSts:"}, AVM_TO = {"dFL", "dFR", "dRL", "dRR", "dT"};
    /** avasSvr 写的五个门，熄火后也有 */
    private static final String[] AVAS_DOORS = {"DrvDoorSts", "PassengerDoorSts", "LRDoorSts", "RRDoorSts", "TrunkSts"};
    /** avasSvr 写的四个轮速，和 PRO 的 65544～65547 是同一个数 */
    private static final String[] AVAS_WHEELS = {"_FLWheelSpd", "_FRWheelSpd", "_RLWheelSpd", "_RRWheelSpd"};

    private String lever;
    private int curGear = -1;
    private double hvVolt = Double.NaN, packCurr = Double.NaN;
    private double lastFuel = Double.NaN, lastSoc = Double.NaN, lastRange = Double.NaN, lastOdo = Double.NaN;
    private double lastSpeed = Double.NaN, lastPower = Double.NaN, lastOutput = Double.NaN, lastIgn = Double.NaN;
    private long espAt, speedAt, engAt;
    private int turn, lamps;
    private boolean hasTurn;
    private long lampL, lampR;
    /** 方向盘往哪边打：1 左，-1 右，0 是还不知道 */
    private int side;
    private double steer = Double.NaN;
    /** 旧日志里最后一次报的车速，和它是什么时候写的 */
    private double pastSpeed = Double.NaN;
    private long pastAt = -1, leverAt;
    /** 车自己记的用电，千瓦时，开了电源从零记，每 0.01 写一次：空调、低压电器、对外放电 */
    private static final String[] USED = {"acKwh", "lowKwh", "outKwh"};
    /** 旧日志里的用电：[第几样, 千瓦时, 写下的时刻] */
    private final List<double[]> used = new ArrayList<double[]>();
    /** CLST 上次说眼下油耗的时刻 */
    private long tcAt;
    /** 挡位、车速、电源都有了准信 */
    private boolean settled, drove;

    public synchronized void reset() {
        forget();
        lastFuel = lastSoc = lastRange = lastOdo = Double.NaN;
        settled = true;
    }

    /** 新接上的：断开的时候挡位、电源、灯都可能变过，等它再说一遍。油量、里程这些变得慢的留着 */
    public synchronized void forget() {
        lever = null;
        curGear = -1;
        hvVolt = packCurr = lastSpeed = lastPower = lastOutput = lastIgn = steer = pastSpeed = Double.NaN;
        espAt = speedAt = engAt = lampL = lampR = leverAt = -100000;
        turn = lamps = side = 0;
        pastAt = -1;
        tcAt = -100000;
        used.clear();
        hasTurn = settled = false;
    }

    /** 旧日志看完了。最后报的车速是 0，那就是停着：后来动过的话，后面还会有别的。不是 0 的不算数，等新的 */
    public synchronized void caughtUp(long now, Sink out) {
        if (lever != null && pastSpeed < 0.2) speed(0, now, out);
        settled = lever != null && !Double.isNaN(lastIgn) && !Double.isNaN(pastSpeed);
    }

    /** 挡位、车速、电源是不是都有了准信 */
    public synchronized boolean settled() { return settled; }

    /** true 是不再等了，有什么算什么；false 是断过一小会儿，要再听它说一遍 */
    public synchronized void settled(boolean on) { settled = on; }

    /** 见过 PRO 写跑起来的车速 */
    public synchronized boolean drove() { return drove; }

    /** 这会儿断开一下不要紧：没打灯，也不是刚换过挡 */
    public synchronized boolean calm(long now) { return turn == 0 && lamps == 0 && now - leverAt > 3000; }

    public QnxParser() { reset(); }

    /**
     * 解析一行 QNX 日志。
     * history=true 表示启动时扫历史缓冲：用来补齐油量、电量、续航、里程、挡位等慢变初值，
     * 绝不把历史里的非零车速当成当前车速。
     */
    public synchronized boolean feed(String line, long now, boolean history, Sink out) {
        if (line == null) return false;
        if (turn != 0 && !history) turnNow(now, out);
        int p = proc(line);
        if (p < 0) return false;
        if (line.startsWith("PRO.", p)) return pro(line, p, now, history, out);
        if (line.startsWith("avasSvr", p)) return avas(line, p, now, history, out);
        if (line.startsWith("HMI.", p)) return hmi(line, p, out);
        if (line.startsWith("CLST.", p)) return clst(line, p, now, history, out);
        if (line.startsWith("GAUGE.", p)) return gauge(line, p, now, history, out);
        if (line.startsWith("HUD.", p)) return hud(line, p, out);
        if (line.startsWith("vt_avm", p)) return avm(line, p, now, out);
        if (line.startsWith("SAFETY.", p)) return safety(line, p, now, history, out);
        return false;
    }

    // ------------------------------------------------------------ 取字

    /** 第四段是程序名：月 日 时刻 程序 */
    static int proc(String s) {
        int i = 0, n = s.length();
        for (int k = 0; k < 3; k++) {
            while (i < n && s.charAt(i) != ' ') i++;
            while (i < n && s.charAt(i) == ' ') i++;
        }
        return i < n ? i : -1;
    }

    /** 从 i 开始跳过空格读一个数，没有数返回 NaN */
    private static double num(String s, int i) {
        int n = s.length();
        while (i < n && s.charAt(i) == ' ') i++;
        int j = i;
        while (j < n) {
            char c = s.charAt(j);
            if (c >= '0' && c <= '9' || c == '.' || c == '-' && j == i) j++; else break;
        }
        if (j == i) return Double.NaN;
        try { return Double.parseDouble(s.substring(i, j)); } catch (NumberFormatException e) { return Double.NaN; }
    }

    /** key 后面那个数 */
    private static double val(String s, String key, int from) {
        int k = s.indexOf(key, from);
        return k < 0 ? Double.NaN : num(s, k + key.length());
    }

    /** 逗号分开的一串数 */
    private static double[] list(String s, int from, int max) {
        double[] r = new double[max];
        int n = 0;
        while (n < max && from >= 0 && from < s.length()) {
            r[n++] = num(s, from);
            int k = s.indexOf(',', from);
            if (k < 0) break;
            from = k + 1;
        }
        return Arrays.copyOf(r, n);
    }

    private static boolean in(double v, double a, double b) { return v >= a && v <= b; }

    // ------------------------------------------------------------ PRO：车辆信号总线，“broadcast 编号,区域 值…”

    private boolean pro(String s, int p, long now, boolean history, Sink out) {
        if (!history && !used.isEmpty()) usedBefore(s, out);
        int b = s.indexOf("broadcast ", p);
        if (b < 0) return false;
        b += 10;
        int id = 0, n = s.length();
        for (; b < n; b++) {
            char c = s.charAt(b);
            if (c < '0' || c > '9') break;
            id = id * 10 + c - '0';
        }
        b = s.indexOf(' ', b);
        if (b < 0) return false;
        double v = num(s, b);
        if (Double.isNaN(v)) return false;
        int i = (int) v;
        switch (id) {
            // 仅当原厂在实时日志中明确广播全局转速时采用。历史、状态位和配置均不能当转速。
            case 65566:
                if (history || !in(v, 0, 8191.875) || !s.substring(b).trim().matches("[0-9]+(?:[.][0-9]+)?[ ]*;?")
                        || !s.startsWith("broadcast 65566,0 ", s.indexOf("broadcast ", p))) return false;
                out.num(Sig.RPM, v);
                return true;
            case 3342356:
            case 65537:
                if (v > 1) drove = true;
                return history ? past(s, v) : now - espAt > ESP_FRESH && speed(v, now, out);
            case 7012371: if (!history) out.live("shown", v); return true;
            // 四个轮子各自的车速：左前、右前、左后、右后。转弯时里外本来就不一样
            case 65544:
            case 65545:
            case 65546:
            case 65547: return wheel(id - 65544, v, history, out);
            case 7340033:
                if (!in(v, 150, 600)) return false;
                hvVolt = v;
                out.live("volt", v);
                power(history, out);
                return true;
            case 3997716:
                if (!in(v, -600, 1000)) return false;
                packCurr = v;
                out.live("amp", v);
                power(history, out);
                return true;
            case 3997756: return soc(v, out);
            case 3997774: if (in(v, 0, 200)) out.live("kwh", v); return true;
            case 4259857: return lever(i, now, out);
            case 4259841:
                if (i < 0 || i > 9) return false;
                curGear = i;
                if (lever != null) out.text(Sig.GEAR, gearText());
                return true;
            case 7012373: return odo(v, out);
            case 4194329:
                steer = v;
                steer(out);
                return true;
            case 3276821: if (!history) out.live("accel", v); return true;
            case 3407880: if (i == 0 || i == 1) { out.live("acAuto", i); return true; } return false;
            case 3407881: if (i == 0 || i == 1) { out.live("acComp", i); return true; } return false;
            case 3407887: if (i >= 0 && i <= 15) { out.live("acFan", i); return true; } return false;
            case 3407893: if (i == 0 || i == 1) { out.live("acOn", i); return true; } return false;
            case 3407898: if (i == 0 || i == 1) { out.live("acRearOn", i); return true; } return false;
            case 3407900: if (i >= 0 && i <= 15) { out.live("acRearFan", i); return true; } return false;
            case 3407906: if (i == 0 || i == 1) { out.live("acSync", i); return true; } return false;
            case 3407913: if (in(v, -50, 90)) out.live("cabin", v); return true;
            case 3407926: if (i == 0 || i == 1) { out.live("acRearAuto", i); return true; } return false;
            case 3866645: out.live("lock", i); return true;
            case 3866646: return mode(i == 10 ? "std" : i == 15 ? "4h" : i == 12 ? "snow" : i == 11 ? "mud" : i == 13 ? "sand" : i == 0 ? "low" : null, out);
            case 3866745: out.live("pos", i); return true;
            case 3866777: out.live("high", i); return true;
            case 3866778: out.live("low", i); return true;
            case 4194331: if (i == 0 || i == 1) { out.live("steerHeat", i); return true; } return false;
            case 7536642: out.live("brake", i); return true;
            case 4915229: engAt = now; out.live("eng", i); return true;
            case 6422537: out.live("hyb", i); return true;
            case 6488086: out.live("regen", i); return true;
            case 6488088: out.live("flow", i); return true;
            case 5177346: out.live("lockR", i); return true;
            case 8323082: out.live("four", i == 6 ? 4 : i); return true;
            case 5505045: return mode(i == 28 ? "std" : i == 2 ? "snow" : i == 3 ? "mud" : i == 4 ? "sand" : i == 29 ? "4h" : i == 5 ? "low" : null, out);
            case 6619681: if (i == 1 || i == 2) { out.live("steerHeatReq", i == 2 ? 1 : 0); return true; } return false;
            case 65538: out.live("espOff", i); return true;
            case 5242882: out.live("epb", i); return true;
            case 7798788: if (!history) out.live("rear", i == 255 ? -1 : i); return true;
            case 65575: out.live("belt", i); return true;
            case 65578: return doors(s, b, out);
            case 6553607: out.live("hudSw", i); return true;
            case 9306201:
            case 9306202:
            case 9306203: return used(id - 9306201, v, s, history, out);
            // 和 CLST 的 TC data 里那两个是同一个数，只晚不早，所以 CLST 在说就不用它
            case 7012366: if (history || now - tcAt < 1500 || !in(v, 0, 99)) return false; out.live("fuelNow", v); return true;
            case 7012367: if (history || now - tcAt < 1500 || i != 0 && i != 1) return false; out.live("fuelIdle", i); return true;
            default: return false;
        }
    }

    /** 旧日志里的先攒着：这时报上去，会被当成刚跳的 */
    private boolean used(int i, double v, String s, boolean history, Sink out) {
        if (!in(v, 0, 500)) return false;
        if (history) used.add(new double[]{i, v, LogClock.stamp(s)}); else out.live(USED[i], v);
        return true;
    }

    /** 新的一行来了，才算得出旧的几跳各在多少秒以前：{acKwh: [[千瓦时, 秒], …]}。给 Energy 用 */
    private void usedBefore(String s, Sink out) {
        long t = LogClock.stamp(s);
        if (t < 0) return;
        Map<String, List<Object>> m = new LinkedHashMap<String, List<Object>>();
        double[] last = {Double.NaN, Double.NaN, Double.NaN};
        for (double[] a : used) {
            int i = (int) a[0];
            last[i] = a[1];
            if (a[2] < 0 || a[2] > t) continue;
            if (!m.containsKey(USED[i])) m.put(USED[i], new ArrayList<Object>());
            m.get(USED[i]).add(Arrays.<Object>asList(a[1], (t - a[2]) / 1000));
        }
        used.clear();
        out.json("steps", m);
        for (int i = 0; i < last.length; i++) if (!Double.isNaN(last[i])) out.live(USED[i], last[i]);
    }

    /** 尾门不在这一行里。机盖开没开，日志里没有，所以不报 */
    private static boolean doors(String s, int b, Sink out) {
        double[] v = new double[DOORS.length];
        int i = b, n = s.length();
        for (int k = 0; k < v.length; k++) {
            while (i < n && s.charAt(i) == ' ') i++;
            v[k] = num(s, i);
            if (Double.isNaN(v[k])) return false;
            while (i < n && s.charAt(i) != ' ') i++;
        }
        for (int k = 0; k < v.length; k += 2) out.live(DOORS[k], v[k] > 0 ? 1 : 0);
        return true;
    }

    private boolean speed(double v, long now, Sink out) {
        if (!in(v, 0, 400)) return false;
        lastSpeed = v < 0.2 ? 0 : v;
        speedAt = now;
        // 挂着 P 不会跑：换挡的那一行没收到，等它再说一遍
        if (v > 3 && "P".equals(lever)) { lever = null; settled = false; }
        if (sure()) out.num(Sig.SPEED, lastSpeed);
        return true;
    }

    /** 刚接上、还不知道挡位时，不报 0：没有挡位的 0 会被当成停好了，可等红灯也是 0 */
    private boolean sure() { return settled || lever != null || lastSpeed >= 1; }

    /** 旧日志里的车速不当成现在的，只记住最后一次。几个程序的日志是一份接一份来的，所以看写下的时刻 */
    private boolean past(String s, double v) {
        long t = LogClock.stamp(s);
        if (in(v, 0, 400) && (pastAt < 0 || !LogClock.after(pastAt, t))) { pastAt = t; pastSpeed = v; }
        return false;
    }

    private static boolean wheel(int i, double v, boolean history, Sink out) {
        if (history || !in(v, 0, 400)) return false;
        out.live("w" + i, v < 0.2 ? 0 : v);
        return true;
    }

    private boolean soc(double v, Sink out) {
        if (!in(v, 0, 100)) return false;
        lastSoc = v;
        out.num(Sig.SOC, v);
        return true;
    }

    private boolean fuel(double raw, Sink out) {
        if (!in(raw, 0, 1000)) return false;
        lastFuel = raw / 10;
        out.num(Sig.FUEL, lastFuel);
        return true;
    }

    private boolean range(double v, Sink out) {
        if (!in(v, 0, 3000)) return false;
        lastRange = v;
        out.num(Sig.RANGE, v);
        return true;
    }

    private boolean odo(double v, Sink out) {
        if (!in(v, 0, 2000000)) return false;
        // 仪表程序给的是去掉小数的，总线上的带一位小数。同一公里内留着带小数的
        if (v == Math.rint(v) && Math.floor(lastOdo) == v) return true;
        lastOdo = v;
        out.num(Sig.ODO, v);
        return true;
    }

    private boolean lever(int v, long now, Sink out) {
        String g = mapLever(v);
        if (g == null) return false;
        if (!g.equals(lever)) leverAt = now;
        lever = g;
        if (!"D".equals(g) && !"M".equals(g)) curGear = -1;
        out.text(Sig.GEAR, gearText());
        return true;
    }

    private static boolean mode(String m, Sink out) {
        if (m != null) out.json("mode", m);
        return m != null;
    }

    /** 页面里往左为正。实车：符号 1 是右，0 是左（和转向灯对过八次）。还不知道往哪边就不报，免得画反；差不多摆正的时候不分左右 */
    private void steer(Sink out) { if (side != 0 && !Double.isNaN(steer)) out.live("steer", side * steer); else if (steer < 0.5) out.live("steer", 0); }

    private boolean side(double v, Sink out) {
        side = v > 0 ? -1 : 1;
        steer(out);
        return true;
    }

    private void power(boolean history, Sink out) {
        if (Double.isNaN(hvVolt) || Double.isNaN(packCurr)) return;
        double kw = hvVolt * packCurr / 1000.0;
        if (kw >= Sig.POWER.min && kw <= Sig.POWER.max) {
            lastPower = kw;
            if (!history) out.num(Sig.POWER, kw);
        }
    }

    /**
     * 原厂动力表的指针，发动机和电机都算在内。100 是零，往上是出力，往下是回收；充电时写 61438，表示无效。
     * 指针动了才写一行，最快 0.2 秒一次。满刻度等于全车最大功率是推断。
     */
    private void output(double v, boolean history, Sink out) {
        lastOutput = in(v, 0, 200) ? v - 100 : Double.NaN;
        if (!history && !Double.isNaN(lastOutput)) out.num(Sig.OUTPUT, lastOutput);
    }

    // ------------------------------------------------------------ avasSvr：低速提示音程序，车速最早从这里出来

    private boolean avas(String s, int p, long now, boolean history, Sink out) {
        int k = s.indexOf(" value:", p);
        if (k > 0) {
            double v = num(s, k + 7);
            if (Double.isNaN(v)) return false;
            if (ends(s, k, "ESP_FD2_VehSpd")) {
                if (history) return past(s, v);
                if (!speed(v, now, out)) return false;
                espAt = now;
                return true;
            }
            if (ends(s, k, "EdgesSum")) return false;
            if (ends(s, k, "LTurnLmpSts_R_PBox")) { lamp(true, v > 0, now, history, out); return true; }
            if (ends(s, k, "RTurnLmpSts_R_PBox")) { lamp(false, v > 0, now, history, out); return true; }
            if (ends(s, k, "SteerWheelAngSign")) return side(v, out);
            if (ends(s, k, "BrkPedalSts_BCM")) { out.live("brake", v); return true; }
            if (ends(s, k, "DCT5_TGS_LEVER")) return lever((int) v, now, out);
            if (ends(s, k, "SysPowerMod")) return ignition((int) v, out);
            for (int i = 0; i < AVAS_DOORS.length; i++) if (ends(s, k, AVAS_DOORS[i])) { out.live(AVM_TO[i], v > 0 ? 1 : 0); return true; }
            for (int i = 0; i < AVAS_WHEELS.length; i++) if (ends(s, k, AVAS_WHEELS[i])) return wheel(i, v, history, out);
            return false;
        }
        k = s.indexOf("[AVAS-OTHER]", p);
        if (k < 0) return false;
        // 每三十秒一次，停着也有，用来确认挡位、零车速和电源
        double gear = val(s, "gear:", k), spd = val(s, "speed:", k);
        if (!Double.isNaN(gear)) lever((int) gear, now, out);
        if (val(s, "speedValid:", k) > 0) if (history) past(s, spd); else if (now - speedAt > 2000) speed(spd, now, out);
        if (val(s, "powermodValid:", k) > 0) ignition((int) val(s, "power mode:", k), out);
        if (!history) settled = true;
        // 发动机变了 PRO 才写一行，连上以前变的就看不到，靠这里补。1 停着，3 转着，6 正在停：录下来的 44 行都和 PRO 的 0、2、8 一致
        double run = val(s, "engineRuning:", k);
        if (now - engAt > 3000 && (run == 1 || run == 3 || run == 6)) out.live("eng", run == 1 ? 0 : run == 3 ? 2 : 8);
        return true;
    }

    /** k 之前正好是 name */
    private static boolean ends(String s, int k, String name) { return s.startsWith(name, k - name.length()); }

    private boolean ignition(int v, Sink out) {
        lastIgn = v == 0 ? 2 : v == 1 ? 3 : 4;
        out.num(Sig.IGNITION, lastIgn);
        return true;
    }

    // ------------------------------------------------------------ 转向灯：日志里是灯泡的一亮一灭，这里还原成“开着没有”

    private void lamp(boolean left, boolean on, long now, boolean history, Sink out) {
        if (history) return;
        hasTurn = true;
        int bit = left ? 2 : 1;
        lamps = on ? lamps | bit : lamps & ~bit;
        if (on) { if (left) lampL = now; else lampR = now; }
        out.live("blink", lamps > 0 ? 1 : 0);
        turnNow(now, out);
    }

    private void turnNow(long now, Sink out) {
        int t = (now - lampL < TURN_HOLD ? 2 : 0) | (now - lampR < TURN_HOLD ? 1 : 0);
        if (t == turn) return;
        turn = t;
        out.num(Sig.TURN, t);
    }

    // ------------------------------------------------------------ GAUGE、CLST、HUD、HMI、环视

    private boolean gauge(String s, int p, long now, boolean history, Sink out) {
        double v = val(s, "energyPre.PowerPointer ", p);
        if (!Double.isNaN(v)) output(v, history, out);
        v = val(s, "PowerBattery_Percent ", p);
        if (!Double.isNaN(v)) return soc(v, out);
        if (history || now - speedAt <= 1200) return false;
        v = val(s, "speedo.VehSpdReal ", p);
        if (!Double.isNaN(v)) return speed(v / 100, now, out);
        v = val(s, "speedo.VehSpdCalculated ", p);
        // 表显比实际多 3% 再加 1.25
        return !Double.isNaN(v) && speed(v < 15 ? 0 : (v / 10 - 1.25) / 1.03, now, out);
    }

    private static final String[] WHEELS = {"FL: ", "FR: ", "RL: ", "RR: "};

    private boolean clst(String s, int p, long now, boolean history, Sink out) {
        int k = s.indexOf("TurnLamp left:", p);
        if (k > 0) {
            lamp(true, num(s, k + 14) > 0, now, history, out);
            lamp(false, val(s, "right:", k) > 0, now, history, out);
            return true;
        }
        k = s.indexOf("ADAS CAN signale name: ", p);
        if (k > 0) {
            double v = val(s, ", value: ", k += 23);
            if (Double.isNaN(v)) return false;
            if (s.startsWith("SteerWheelAngSign,", k)) return side(v, out);
            if (!s.startsWith("BrkPedalSts_BCM,", k)) return false;
            out.live("brake", v);
            return true;
        }
        if (s.indexOf("[BroadcastTPMS]", p) > 0) {
            for (int i = 0; i < 4; i++) {
                k = s.indexOf(WHEELS[i], p);
                if (k < 0) continue;
                double[] a = list(s, k + 4, 7);
                // 第三个是千帕，第六个减 40 是摄氏度
                if (a.length < 6 || !in(a[2], 50, 600)) return false;
                out.live("tp" + i, a[2]);
                out.live("tt" + i, a[5] - 40);
                return true;
            }
            return false;
        }
        k = s.indexOf("TC data:", p);
        if (k > 0) {
            double[] a = list(s, k + 8, 14);
            if (a.length > 13 && in(a[13], 0, 1000)) out.live("ev", a[13]);
            // 前八个：本次里程、长期里程（0.1 km），本次油耗、长期油耗（0.1 L/100 km），眼下油耗、它的单位（1 是 0.1 L/h，0 是 0.1 L/100 km），本次均速、长期均速。
            // 第十、十一个是本次用时的时和分，停久了从头算。没有数时是 65535
            if (a.length > 11) {
                if (in(a[0], 0, 60000)) out.live("tripKm", a[0] / 10);
                if (in(a[9], 0, 999) && in(a[10], 0, 59)) out.live("tripMin", a[9] * 60 + a[10]);
                out.live("tripFuel", in(a[2], 0, 500) ? a[2] / 10 : -1);
                out.live("tripV", in(a[6], 0, 250) ? a[6] : -1);
                if (in(a[3], 1, 500)) out.live("fuelAvg", a[3] / 10);
                if (in(a[7], 1, 200)) out.live("speedAvg", a[7]);
                if (in(a[4], 0, 990) && in(a[5], 0, 1)) { tcAt = now; out.live("fuelNow", a[4] / 10); out.live("fuelIdle", a[5]); }
            }
            return a.length > 8 && range(a[8], out);
        }
        double v = val(s, "Fuel data :", p);
        if (!Double.isNaN(v)) return fuel(v, out);
        v = val(s, "ODO value =", p);
        if (!Double.isNaN(v)) return odo(v, out);
        v = val(s, "nDriveMode =", p);
        if (!Double.isNaN(v)) {
            int i = (int) v;
            return mode(i == 6 ? "std" : i == 12 ? "snow" : i == 5 ? "mud" : i == 7 ? "sand" : i == 8 ? "4h" : i == 9 ? "low" : null, out);
        }
        // 这里的 ePowerMode 是眼下那条提示的属性，不是电源挡位
        return false;
    }

    private boolean hud(String s, int p, Sink out) {
        int k = s.indexOf("Broadcast settings to HMI. ", p);
        if (k > 0) {
            out.live("hudSw", val(s, " DisplaySwitch:", k));
            out.live("hudDrv", val(s, "DriverDisplaySwitch:", k));
            out.live("hudNavi", val(s, "NaviDisplaySwitch:", k));
            // 1 是只在中间显示车速和限速。发给 IVI 的那一行总写 0，不能用
            out.live("hudFw", val(s, "Framework:", k));
            return true;
        }
        k = s.indexOf("DriveMode, before:", p);
        if (k > 0) {
            double v = val(s, "current:", k);
            if (Double.isNaN(v)) return false;
            int i = (int) v;
            return mode(i == 23 ? "std" : i == 24 ? "4h" : i == 5 ? "snow" : i == 6 ? "mud" : i == 7 ? "sand" : i == 8 ? "low" : null, out);
        }
        k = s.indexOf("ADAS pilot data", p);
        if (k < 0) return false;
        // 1、2 在没开巡航时都出现过；3 以上算开着，推断
        out.live("acc", val(s, "AccStatus:", k) >= 3 ? 1 : 0);
        out.live("accSet", val(s, "AccSpeed:", k));
        out.live("tja", val(s, "TjaIcaStatus:", k) >= 3 ? 1 : 0);
        out.live("bsdL", val(s, "BSDLeftRearWarning:", k));
        out.live("bsdR", val(s, "BSDRightRearWarning:", k));
        return true;
    }

    private boolean hmi(String s, int p, Sink out) {
        int k = s.indexOf("[AlwaysOnCtrl.cpp]", p);
        if (k > 0) {
            k = s.indexOf("] ", k);
            if (k < 0) return false;
            if (s.startsWith("fuel ", k + 2)) return fuel(num(s, k + 7), out);
            if (s.startsWith("TC dte ", k + 2)) return range(num(s, k + 9), out);
            if (s.startsWith("soc ", k + 2)) return soc(num(s, k + 6), out);
        }
        return false;
    }

    /** 环视程序：五个门、360 开关和当前视角，还有挡位和电源挡位 */
    private boolean avm(String s, int p, long now, Sink out) {
        double power = val(s, "SysPowerMod value:", p);
        if (!Double.isNaN(power)) return ignition((int) power, out);
        int k = s.indexOf("[VTHMI_SetVehclGearSts]", p);
        if (k > 0) {
            // 后面的方括号里是代码的行号，再后面才是挡位，和 PRO 4259857 是同一个数
            k = s.indexOf(']', k + 23);
            double v = k < 0 ? Double.NaN : num(s, k + 1);
            return !Double.isNaN(v) && lever((int) v, now, out);
        }
        k = s.indexOf("DriverDoorSts:", p);
        if (k > 0) {
            for (int i = 0; i < 5; i++) {
                double v = val(s, AVM_DOORS[i], k);
                if (!Double.isNaN(v)) out.live(AVM_TO[i], v > 0 ? 1 : 0);
            }
            return true;
        }
        k = s.indexOf("[VTVDO_DisplayOnOff]", p);
        if (k > 0) {
            int e = s.indexOf(']', k + 20);
            if (e > 0) {
                double v = num(s, e + 1);
                if (v == 0 || v == 1) { out.live("avmOn", (int) v); return true; }
            }
            return false;
        }
        k = s.indexOf("renderId:", p);
        if (k > 0 && k + 9 < s.length()) {
            String view = s.indexOf("FRONT", k + 9) > 0 ? "front" : s.indexOf("REAR", k + 9) > 0 ? "rear"
                    : s.indexOf("LEFT", k + 9) > 0 ? "left" : s.indexOf("RIGHT", k + 9) > 0 ? "right" : null;
            if (view != null) { out.json("avmView", view); return true; }
        }
        return false;
    }

    /** 安全报警灯服务：EV 指示灯、后差速锁灯、转向灯兜底（2026-12-30 实车验证） */
    private boolean safety(String s, int p, long now, boolean history, Sink out) {
        int k = s.indexOf("setTTStatus, TT id = ", p);
        if (k < 0) return false;
        double id = num(s, k + 21), cur = val(s, "StatusCurr = ", k);
        if (Double.isNaN(id) || Double.isNaN(cur)) return false;
        int v = cur > 0 ? 1 : 0;
        switch ((int) id) {
            case 62: out.live("evLamp", v); return true;
            case 84: out.live("lockR", v); return true;
            case 38: lamp(true, v > 0, now, history, out); return true;
            case 39: lamp(false, v > 0, now, history, out); return true;
            default: return false;
        }
    }

    // ------------------------------------------------------------ 续命

    /**
     * 只要 QNX 日志流仍在活跃吐数据，就给变化较慢的信号保活（例如油量、电量、续航、总里程、挡位、
     * 停车时的 0 车速）。
     * 安全红线：绝不给行驶中的非零车速保活——行驶中车速断流 2 秒必须按设计过期为 “--”。
     */
    public synchronized void keepAlive(Sink out) {
        if (!Double.isNaN(lastFuel)) out.num(Sig.FUEL, lastFuel);
        if (!Double.isNaN(lastSoc)) out.num(Sig.SOC, lastSoc);
        if (!Double.isNaN(lastRange)) out.num(Sig.RANGE, lastRange);
        if (!Double.isNaN(lastOdo)) out.num(Sig.ODO, lastOdo);
        if (!Double.isNaN(lastIgn)) out.num(Sig.IGNITION, lastIgn);
        if (!Double.isNaN(lastPower)) out.num(Sig.POWER, lastPower);
        if (!Double.isNaN(lastOutput)) out.num(Sig.OUTPUT, lastOutput);
        if (lever != null) out.text(Sig.GEAR, gearText());
        if (hasTurn) out.num(Sig.TURN, turn);
        // 仅在确定停稳（0 km/h）时保活 0，避免等红灯/停车时车速闪烁成 --
        if (lastSpeed == 0.0 && sure()) out.num(Sig.SPEED, 0.0);
    }

    private String gearText() {
        if (("D".equals(lever) || "M".equals(lever)) && curGear >= 1 && curGear <= 9) return lever + curGear;
        return lever;
    }

    private static String mapLever(int v) {
        if (v == 0) return "P";
        if (v == 5) return "D";
        if (v == 6) return "N";
        if (v == 7) return "R";
        if (v == 8) return "M";
        return null;
    }
}
