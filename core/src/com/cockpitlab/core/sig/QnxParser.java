package com.cockpitlab.core.sig;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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
    private boolean steerRight;
    private double steer = Double.NaN;
    private final List<Object> targets = new ArrayList<Object>();
    private int targetAt = -1;
    private final double[][] lines = new double[4][];

    public synchronized void reset() {
        lever = null;
        curGear = -1;
        hvVolt = packCurr = lastFuel = lastSoc = lastRange = lastOdo = lastSpeed = lastPower = lastOutput = lastIgn = steer = Double.NaN;
        espAt = speedAt = engAt = lampL = lampR = -100000;
        turn = lamps = 0;
        hasTurn = steerRight = false;
        targets.clear();
        targetAt = -1;
    }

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
        if (line.startsWith("HMI.", p)) return hmi(line, p, history, out);
        if (line.startsWith("CLST.", p)) return clst(line, p, now, history, out);
        if (line.startsWith("GAUGE.", p)) return gauge(line, p, now, history, out);
        if (line.startsWith("HUD.", p)) return hud(line, p, out);
        if (line.startsWith("vt_avm", p)) return avm(line, p, out);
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
            case 65537: return !history && now - espAt > ESP_FRESH && speed(v, now, out);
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
            case 4259857: return lever(i, out);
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
            case 9306201: if (in(v, 0, 20)) { out.live("acKw", v); return true; } return false;
            default: return false;
        }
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
        out.num(Sig.SPEED, lastSpeed);
        return true;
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

    private boolean lever(int v, Sink out) {
        String g = mapLever(v);
        if (g == null) return false;
        lever = g;
        if (!"D".equals(g) && !"M".equals(g)) curGear = -1;
        out.text(Sig.GEAR, gearText());
        return true;
    }

    private static boolean mode(String m, Sink out) {
        if (m != null) out.json("mode", m);
        return m != null;
    }

    /** 页面里往左为正。实车：符号 1 是右，0 是左（和转向灯对过八次） */
    private void steer(Sink out) { if (!Double.isNaN(steer)) out.live("steer", steerRight ? -steer : steer); }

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
                if (history || !speed(v, now, out)) return false;
                espAt = now;
                return true;
            }
            if (ends(s, k, "EdgesSum")) return false;
            if (ends(s, k, "LTurnLmpSts_R_PBox")) { lamp(true, v > 0, now, history, out); return true; }
            if (ends(s, k, "RTurnLmpSts_R_PBox")) { lamp(false, v > 0, now, history, out); return true; }
            if (ends(s, k, "SteerWheelAngSign")) { steerRight = v > 0; steer(out); return true; }
            if (ends(s, k, "BrkPedalSts_BCM")) { out.live("brake", v); return true; }
            if (ends(s, k, "DCT5_TGS_LEVER")) return lever((int) v, out);
            if (ends(s, k, "SysPowerMod")) return ignition((int) v, out);
            for (int i = 0; i < AVAS_DOORS.length; i++) if (ends(s, k, AVAS_DOORS[i])) { out.live(AVM_TO[i], v > 0 ? 1 : 0); return true; }
            for (int i = 0; i < AVAS_WHEELS.length; i++) if (ends(s, k, AVAS_WHEELS[i])) return wheel(i, v, history, out);
            return false;
        }
        k = s.indexOf("[AVAS-OTHER]", p);
        if (k < 0) return false;
        // 每三十秒一次，停着也有，用来确认挡位、零车速和电源
        lever((int) val(s, "gear:", k), out);
        double spd = val(s, "speed:", k);
        if (!history && val(s, "speedValid:", k) > 0 && now - speedAt > 2000) speed(spd, now, out);
        if (val(s, "powermodValid:", k) > 0) ignition((int) val(s, "power mode:", k), out);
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
                if (in(a[4], 0, 990) && in(a[5], 0, 1)) { out.live("fuelNow", a[4] / 10); out.live("fuelIdle", a[5]); }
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

    private boolean hmi(String s, int p, boolean history, Sink out) {
        int k = s.indexOf("NTF_", p);
        if (k > 0) {
            if (history) return false;
            if (s.startsWith("NTF_AllTartgets i=", k)) return target(s, k, out);
            if (s.startsWith("NTF_LineAndRoad i=", k)) return lane(s, k, out);
            return false;
        }
        k = s.indexOf("[AlwaysOnCtrl.cpp]", p);
        if (k > 0) {
            k = s.indexOf("] ", k);
            if (k < 0) return false;
            if (s.startsWith("fuel ", k + 2)) return fuel(num(s, k + 7), out);
            if (s.startsWith("TC dte ", k + 2)) return range(num(s, k + 9), out);
            if (s.startsWith("soc ", k + 2)) return soc(num(s, k + 6), out);
        }
        return false;
    }

    /** 周围的车。一批二十行，单位 0.1 米，往前、往右为正；从车头量起是推断 */
    private boolean target(String s, int k, Sink out) {
        int i = (int) num(s, k + 18);
        if (i <= targetAt) targets.clear();
        targetAt = i;
        if (i > 0 && val(s, " d=", k) == 1) {
            double x = val(s, " x=", k), y = val(s, " y=", k);
            if (in(x, -500, 2500) && in(y, -300, 300) && (x != 0 || y != 0))
                targets.add(Arrays.<Object>asList(y / 10, Math.round((x / 10 + 4.7) * 10) / 10.0, val(s, "[t=", k) == 2 ? 1 : 0, i == 1 ? 1 : 0));
        }
        if (i == 19) {
            out.json("tgt", new ArrayList<Object>(targets));
            targets.clear();
            targetAt = -1;
        }
        return true;
    }

    /** 车道线。编号 0 到 3 是线，4、5 是路沿；横向单位厘米，往右为正 */
    private boolean lane(String s, int k, Sink out) {
        int i = (int) num(s, k + 18);
        if (i < 0 || i > 5) return false;
        if (i < 4) { lines[i] = new double[]{val(s, "c0=", k), val(s, " c2=", k)}; return true; }
        if (i == 4) return true;
        double l = Double.NaN, r = Double.NaN, c = 0;
        int n = 0;
        for (double[] a : lines) {
            if (a == null || a[0] == 0 || Double.isNaN(a[0])) continue;
            if (a[0] < 0 && !(l >= a[0])) l = a[0];
            if (a[0] > 0 && !(r <= a[0])) r = a[0];
            c += a[1];
            n++;
        }
        // 没认出车道线时不报，页面按方向盘画弯
        if (n > 0) {
            java.util.Map<String, Object> m = new java.util.LinkedHashMap<String, Object>();
            m.put("c", Math.max(-0.012, Math.min(0.012, c / n * 1e-6)));
            m.put("l", Double.isNaN(l) ? 0 : 1);
            m.put("r", Double.isNaN(r) ? 0 : 1);
            out.json("lane", m);
        }
        return true;
    }

    /** 环视程序：五个门、360 开关和当前视角，还有电源挡位 */
    private boolean avm(String s, int p, Sink out) {
        double power = val(s, "SysPowerMod value:", p);
        if (!Double.isNaN(power)) return ignition((int) power, out);
        int k = s.indexOf("DriverDoorSts:", p);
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
        if (lastSpeed == 0.0) out.num(Sig.SPEED, 0.0);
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
