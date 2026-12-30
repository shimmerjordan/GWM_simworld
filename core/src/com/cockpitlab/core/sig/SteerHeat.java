package com.cockpitlab.core.sig;

import com.cockpitlab.core.guard.Prefs;
import com.cockpitlab.core.json.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 方向盘加热远程控制的状态机与标定步骤存储。
 * 原理：经车主手动开启的标准 Android 无障碍服务点击原厂空调悬浮窗里的「方向盘加热」，
 * 再通过 QNX 只读日志 PRO 4194331（CAN 0x244）闭环确认真实开关状态。不碰任何长城私有服务，不写 QNX。
 */
public final class SteerHeat {
    public static final int MAX_STEPS = 4;
    public static final long VERIFY_MS = 3500;
    public static final String PREF_STEPS = "steerHeatSteps";

    /** 标定录下的一步点击：可按控件 ID/文字匹配，也可按屏幕坐标兜底 */
    public static final class Step {
        public final String pkg, id, text;
        public final int x, y, sw, sh;

        public Step(String pkg, String id, String text, int x, int y, int sw, int sh) {
            this.pkg = cut(pkg, 80);
            this.id = cut(id, 120);
            this.text = cut(text, 40);
            this.x = Math.max(0, Math.min(4096, x));
            this.y = Math.max(0, Math.min(4096, y));
            this.sw = Math.max(1, Math.min(4096, sw));
            this.sh = Math.max(1, Math.min(4096, sh));
        }

        public Map<String, Object> toMap() {
            return Json.map("pkg", pkg, "id", id, "text", text, "x", x, "y", y, "sw", sw, "sh", sh);
        }

        public static Step fromMap(Map<String, Object> m) {
            if (m == null || m.isEmpty()) return null;
            int x = (int) Json.num(m, "x", -1), y = (int) Json.num(m, "y", -1);
            int sw = (int) Json.num(m, "sw", 2880), sh = (int) Json.num(m, "sh", 1080);
            String pkg = Json.str(m, "pkg", ""), id = Json.str(m, "id", ""), text = Json.str(m, "text", "");
            if (x < 0 || y < 0 || (pkg.isEmpty() && id.isEmpty() && text.isEmpty() && x == 0 && y == 0)) return null;
            return new Step(pkg, id, text, x, y, sw > 0 ? sw : 2880, sh > 0 ? sh : 1080);
        }

        private static String cut(String s, int max) {
            if (s == null) return "";
            String t = s.trim();
            return t.length() > max ? t.substring(0, max) : t;
        }
    }

    private final Prefs prefs;
    private boolean busy, learning, ok = true;
    private String msg = "";
    private long at;

    public SteerHeat(Prefs prefs) { this.prefs = prefs; }

    public synchronized boolean begin(boolean want, long now) {
        if (busy) return false;
        busy = true;
        learning = false;
        msg = want ? "正在打开方向盘加热…" : "正在关闭方向盘加热…";
        at = now;
        return true;
    }

    public synchronized void finish(boolean success, String text, long now) {
        busy = false;
        ok = success;
        msg = text == null ? "" : text;
        at = now;
    }

    public synchronized void note(boolean success, String text, long now) {
        ok = success;
        msg = text == null ? "" : text;
        at = now;
    }

    public synchronized void learning(boolean on, String text, long now) {
        learning = on;
        if (text != null) { msg = text; at = now; }
    }

    public synchronized boolean busy() { return busy; }
    public synchronized boolean learning() { return learning; }

    public List<Step> steps() {
        List<Step> out = new ArrayList<Step>();
        for (Object o : Json.arr(prefs.raw(PREF_STEPS))) {
            if (out.size() >= MAX_STEPS) break;
            Step s = Step.fromMap(Json.obj(o));
            if (s != null) out.add(s);
        }
        return out;
    }

    public synchronized void saveSteps(List<Step> list, long now) {
        List<Object> arr = new ArrayList<Object>();
        if (list != null) {
            for (int i = 0; i < list.size() && i < MAX_STEPS; i++) arr.add(list.get(i).toMap());
        }
        prefs.set(PREF_STEPS, arr.isEmpty() ? null : arr);
        learning = false;
        ok = true;
        msg = arr.isEmpty() ? "已清除按钮标定，恢复自动识别" : "已保存 " + arr.size() + " 步原厂空调按钮位置";
        at = now;
    }

    public synchronized Map<String, Object> snapshot(Boolean on, boolean fresh, boolean serviceReady) {
        List<Step> st = steps();
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("on", on);
        m.put("fresh", fresh);
        m.put("service", serviceReady);
        m.put("busy", busy);
        m.put("learning", learning);
        m.put("learned", st.size());
        m.put("ok", ok);
        m.put("msg", msg);
        m.put("at", at);
        return m;
    }
}
