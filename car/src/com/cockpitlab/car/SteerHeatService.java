package com.cockpitlab.car;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.content.Context;
import android.content.Intent;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Display;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.sig.SteerHeat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * 标准 Android 无障碍辅助服务：用于点击原厂空调悬浮面板（com.gwm.app.hvac）里的「方向盘加热」按钮。
 *
 * 实车核对（2026-12-30）证实 com.gwm.app.hvac 没有 Activity，是以 SystemUI 全局悬浮窗（HvacService）运行，
 * 因此开启 flagRetrieveInteractiveWindows 跨系统窗口检索，并支持：
 * 1. 按车上录制的精准步骤（控件 ID + 文本 + 归一化坐标）回放；
 * 2. 未标定时按原厂侧栏空调 + 前排空调 + 方向盘加热关键词自动匹配；
 * 3. 一键标定录制与只读控件树摘要导出到黑匣子日志。
 */
public final class SteerHeatService extends AccessibilityService {
    private static final String PKG_HVAC = "com.gwm.app.hvac";
    private static final String PKG_SYSUI = "com.android.systemui";
    private static final String[] DOCK_KEYS = {"空调", "hvac", "climate", "air_cond", "ac_temp", "ac_icon", "iv_ac"};
    private static final String[] FRONT_KEYS = {"前排空调", "前排", "front_hvac", "front_ac", "tab_front"};
    private static final String[] HEAT_KEYS = {"方向盘加热", "方向盘", "steer_heat", "steering_heat", "wheel_heat", "steerwheel", "sw_heat"};

    private static volatile SteerHeatService live;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Object learnLock = new Object();
    private final List<SteerHeat.Step> recorded = new ArrayList<SteerHeat.Step>();
    private volatile boolean learning;
    private volatile long learnEnd, lastRecAt;
    private volatile Boolean learnInit;
    private volatile Cockpit learnCockpit;

    static boolean ready() { return live != null; }

    @Override protected void onServiceConnected() {
        live = this;
        Cockpit c = cockpit();
        if (c != null) c.box.step("方向盘加热", "无障碍辅助服务已连接");
    }

    @Override public boolean onUnbind(Intent intent) {
        if (live == this) live = null;
        learning = false;
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        if (live == this) live = null;
        learning = false;
        super.onDestroy();
    }

    @Override public void onInterrupt() { }

    private Cockpit cockpit() {
        App a = App.of(this);
        return a != null && a.running() ? a.cockpit() : null;
    }

    // ------------------------------------------------------------ 执行开关（后台线程调用）

    static String runToggle(boolean want, List<SteerHeat.Step> steps) {
        SteerHeatService s = live;
        if (s == null) return "车机无障碍辅助服务未开启";
        return s.execute(want, steps);
    }

    static void finishOverlay() {
        SteerHeatService s = live;
        if (s != null) s.dismissHvac();
    }

    static String setLearning(boolean on, Cockpit c) {
        SteerHeatService s = live;
        if (s == null) return on ? "请先开启车机无障碍辅助服务" : null;
        s.toggleLearn(on, c);
        return null;
    }

    static String dump(Cockpit c) {
        SteerHeatService s = live;
        if (s == null) return "无障碍辅助服务未开启，无法查看控件树";
        return s.dumpVisible(c);
    }

    private String execute(boolean want, List<SteerHeat.Step> steps) {
        Point scr = screenSize();
        if (steps != null && !steps.isEmpty()) {
            return runCalibrated(steps, scr);
        }
        return runAuto(scr);
    }

    private String runCalibrated(List<SteerHeat.Step> steps, Point scr) {
        for (int i = 0; i < steps.size(); i++) {
            SteerHeat.Step st = steps.get(i);
            boolean last = i == steps.size() - 1;
            // 第一步如果是点侧栏打开空调，而空调面板已经开着，则直接跳过
            if (!last && !PKG_HVAC.equals(st.pkg) && hasWindow(PKG_HVAC)) continue;
            boolean clicked = false;
            if (!st.id.isEmpty()) clicked = clickById(st.pkg, st.id);
            if (!clicked && !st.text.isEmpty()) clicked = clickByKeywords(st.pkg, new String[]{st.text});
            if (!clicked) {
                float sx = st.x * (scr.x / (float) st.sw);
                float sy = st.y * (scr.y / (float) st.sh);
                clicked = tapAt(sx, sy);
            }
            if (!clicked) return "第 " + (i + 1) + " 步点击失败（" + (st.text.isEmpty() ? st.x + "," + st.y : st.text) + "）";
            if (!last) {
                if (!PKG_HVAC.equals(st.pkg)) waitWindow(PKG_HVAC, 1100);
                else pause(420);
            }
        }
        return null;
    }

    private String runAuto(Point scr) {
        // 1. 拉起原厂空调悬浮窗
        if (!hasWindow(PKG_HVAC)) {
            boolean opened = clickByKeywords(PKG_SYSUI, DOCK_KEYS);
            if (!opened) {
                // 坦克 400 中控实拍：左侧 144×1080 系统栏中部为温度/空调入口（2880×1080 下约 72, 540）
                opened = tapAt(scr.x * (72f / 2880f), scr.y * (540f / 1080f));
            }
            if (!opened) return "无法点击侧栏空调入口，请点「标定按钮」手动录一遍";
            waitWindow(PKG_HVAC, 1300);
        }
        // 2. 在空调窗口内找「方向盘加热」；若先看到「前排空调」标签则切进去再找
        if (clickByKeywords(PKG_HVAC, HEAT_KEYS)) return null;
        if (clickByKeywords(PKG_HVAC, FRONT_KEYS)) {
            pause(480);
            if (clickByKeywords(PKG_HVAC, HEAT_KEYS)) return null;
        }
        // 再扩大范围跨全部窗口搜索一次「方向盘加热」
        if (clickByKeywords("", new String[]{"方向盘加热", "steer_heat", "steering_heat", "wheel_heat"})) return null;
        Cockpit c = cockpit();
        if (c != null) dumpVisible(c);
        return "已尝试打开原厂空调，但未自动认出「方向盘加热」按钮（可能为无文字图标）。请点「标定按钮」手动点一次以永久记录位置";
    }

    private void dismissHvac() {
        if (!hasWindow(PKG_HVAC)) return;
        performGlobalAction(GLOBAL_ACTION_BACK);
        pause(220);
    }

    // ------------------------------------------------------------ 录制标定

    private void toggleLearn(boolean on, Cockpit c) {
        synchronized (learnLock) {
            recorded.clear();
            learning = on;
            learnCockpit = c;
            learnInit = c == null ? null : c.steerHeatNow();
            learnEnd = on ? SystemClock.uptimeMillis() + 30000L : 0L;
            lastRecAt = 0;
        }
        if (on) {
            ui.postDelayed(learnTimeout, 30500L);
        } else {
            ui.removeCallbacks(learnTimeout);
        }
    }

    private final Runnable learnTimeout = new Runnable() {
        @Override public void run() {
            List<SteerHeat.Step> snap = null;
            Cockpit c;
            synchronized (learnLock) {
                if (!learning) return;
                learning = false;
                c = learnCockpit;
                if (!recorded.isEmpty()) snap = new ArrayList<SteerHeat.Step>(recorded);
                recorded.clear();
            }
            if (c == null) return;
            if (snap != null && !snap.isEmpty()) c.steerHeatLearned(snap);
            else c.steerHeat.learning(false, "30 秒内未录到空调点击，已结束标定", c.pf.up());
        }
    };

    @Override public void onAccessibilityEvent(AccessibilityEvent e) {
        if (!learning || e == null) return;
        if (SystemClock.uptimeMillis() > learnEnd) { learnTimeout.run(); return; }
        if (e.getEventType() != AccessibilityEvent.TYPE_VIEW_CLICKED) return;
        CharSequence pkgCs = e.getPackageName();
        String pkg = pkgCs == null ? "" : pkgCs.toString();
        if (pkg.isEmpty() || pkg.equals(getPackageName())) return;
        boolean relevant = PKG_HVAC.equals(pkg) || PKG_SYSUI.equals(pkg) || pkg.contains("hvac") || pkg.contains("launcher") || pkg.contains("climate");
        if (!relevant) return;

        AccessibilityNodeInfo src = e.getSource();
        if (src == null) return;
        try {
            Rect b = new Rect();
            src.getBoundsInScreen(b);
            if (b.width() <= 0 || b.height() <= 0) return;
            String id = src.getViewIdResourceName() == null ? "" : src.getViewIdResourceName();
            String txt = labelOf(src);
            Point scr = screenSize();
            SteerHeat.Step step = new SteerHeat.Step(pkg, id, txt, b.centerX(), b.centerY(), scr.x, scr.y);
            boolean hitHeat = PKG_HVAC.equals(pkg) && matchesAny(txt + " " + id, HEAT_KEYS);
            long now = SystemClock.uptimeMillis();
            int count;
            synchronized (learnLock) {
                if (!learning) return;
                if (now - lastRecAt < 260 && !recorded.isEmpty()) return;
                lastRecAt = now;
                if (recorded.size() < SteerHeat.MAX_STEPS) recorded.add(step);
                count = recorded.size();
            }
            Cockpit c = learnCockpit;
            if (c != null) c.box.info("方向盘加热", "标定录下第 " + count + " 步：" + pkg + " id=" + id + " text=" + txt + " (" + step.x + "," + step.y + ")");
            if (hitHeat || PKG_HVAC.equals(pkg)) {
                final boolean sure = hitHeat;
                ui.postDelayed(new Runnable() {
                    @Override public void run() { checkLearnDone(sure); }
                }, 480L);
            }
        } finally {
            src.recycle();
        }
    }

    private void checkLearnDone(boolean forceByMatch) {
        List<SteerHeat.Step> snap = null;
        Cockpit c;
        synchronized (learnLock) {
            if (!learning || recorded.isEmpty()) return;
            c = learnCockpit;
            Boolean cur = c == null ? null : c.steerHeatNow();
            boolean flipped = cur != null && (learnInit == null || !cur.equals(learnInit));
            if (forceByMatch || flipped || recorded.size() >= SteerHeat.MAX_STEPS) {
                learning = false;
                snap = new ArrayList<SteerHeat.Step>(recorded);
                recorded.clear();
            }
        }
        if (snap != null && c != null) {
            ui.removeCallbacks(learnTimeout);
            c.steerHeatLearned(snap);
        }
    }

    // ------------------------------------------------------------ 跨窗口查找、手势点击与只读控件树导出

    private boolean hasWindow(String pkg) {
        List<AccessibilityWindowInfo> ws = getWindows();
        if (ws != null) {
            for (int i = 0; i < ws.size(); i++) {
                AccessibilityNodeInfo r = ws.get(i).getRoot();
                if (r == null) continue;
                try {
                    CharSequence p = r.getPackageName();
                    if (p != null && pkg.equals(p.toString())) return true;
                } finally { r.recycle(); }
            }
        }
        AccessibilityNodeInfo act = getRootInActiveWindow();
        if (act != null) {
            try {
                CharSequence p = act.getPackageName();
                return p != null && pkg.equals(p.toString());
            } finally { act.recycle(); }
        }
        return false;
    }

    private void waitWindow(String pkg, long maxMs) {
        long end = SystemClock.uptimeMillis() + maxMs;
        while (SystemClock.uptimeMillis() < end) {
            if (hasWindow(pkg)) { pause(280); return; }
            pause(120);
        }
    }

    private List<AccessibilityNodeInfo> roots(String pkgFilter) {
        List<AccessibilityNodeInfo> out = new ArrayList<AccessibilityNodeInfo>();
        List<AccessibilityWindowInfo> ws = getWindows();
        if (ws != null) {
            for (int i = 0; i < ws.size(); i++) {
                AccessibilityNodeInfo r = ws.get(i).getRoot();
                if (r == null) continue;
                String p = r.getPackageName() == null ? "" : r.getPackageName().toString();
                if (pkgFilter == null || pkgFilter.isEmpty() || pkgFilter.equals(p)) out.add(r);
                else r.recycle();
            }
        }
        if (out.isEmpty()) {
            AccessibilityNodeInfo act = getRootInActiveWindow();
            if (act != null) {
                String p = act.getPackageName() == null ? "" : act.getPackageName().toString();
                if (pkgFilter == null || pkgFilter.isEmpty() || pkgFilter.equals(p)) out.add(act);
                else act.recycle();
            }
        }
        return out;
    }

    private boolean clickById(String pkg, String viewId) {
        List<AccessibilityNodeInfo> rs = roots(pkg);
        try {
            for (int i = 0; i < rs.size(); i++) {
                List<AccessibilityNodeInfo> found = rs.get(i).findAccessibilityNodeInfosByViewId(viewId);
                if (found == null) continue;
                try {
                    for (int j = 0; j < found.size(); j++) {
                        if (clickNodeOrBounds(found.get(j))) return true;
                    }
                } finally {
                    for (int j = 0; j < found.size(); j++) found.get(j).recycle();
                }
            }
        } finally {
            for (int i = 0; i < rs.size(); i++) rs.get(i).recycle();
        }
        return false;
    }

    private boolean clickByKeywords(String pkg, String[] keys) {
        List<AccessibilityNodeInfo> rs = roots(pkg);
        try {
            for (int i = 0; i < rs.size(); i++) {
                AccessibilityNodeInfo hit = findKeywordNode(rs.get(i), keys, 0);
                if (hit != null) {
                    try {
                        if (clickNodeOrBounds(hit)) return true;
                    } finally { hit.recycle(); }
                }
            }
        } finally {
            for (int i = 0; i < rs.size(); i++) rs.get(i).recycle();
        }
        return false;
    }

    private AccessibilityNodeInfo findKeywordNode(AccessibilityNodeInfo n, String[] keys, int depth) {
        if (n == null || depth > 14) return null;
        String id = n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName();
        String lbl = labelOf(n);
        if (matchesAny(lbl + " " + id, keys)) return AccessibilityNodeInfo.obtain(n);
        int cnt = n.getChildCount();
        for (int i = 0; i < cnt; i++) {
            AccessibilityNodeInfo ch = n.getChild(i);
            if (ch == null) continue;
            try {
                AccessibilityNodeInfo hit = findKeywordNode(ch, keys, depth + 1);
                if (hit != null) return hit;
            } finally { ch.recycle(); }
        }
        return null;
    }

    private boolean clickNodeOrBounds(AccessibilityNodeInfo target) {
        AccessibilityNodeInfo cur = AccessibilityNodeInfo.obtain(target);
        for (int hop = 0; hop < 4 && cur != null; hop++) {
            if (cur.isClickable() && cur.isEnabled()) {
                boolean ok = cur.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                cur.recycle();
                if (ok) return true;
                break;
            }
            AccessibilityNodeInfo p = cur.getParent();
            cur.recycle();
            cur = p;
        }
        if (cur != null) cur.recycle();
        Rect b = new Rect();
        target.getBoundsInScreen(b);
        return b.width() > 0 && b.height() > 0 && tapAt(b.centerX(), b.centerY());
    }

    private boolean tapAt(float x, float y) {
        Path p = new Path();
        p.moveTo(x, y);
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(p, 0, 60))
                .build();
        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] ok = {false};
        boolean sent = dispatchGesture(g, new GestureResultCallback() {
            @Override public void onCompleted(GestureDescription gestureDescription) { ok[0] = true; latch.countDown(); }
            @Override public void onCancelled(GestureDescription gestureDescription) { latch.countDown(); }
        }, ui);
        if (!sent) return false;
        try { latch.await(600, TimeUnit.MILLISECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        return ok[0];
    }

    private String dumpVisible(Cockpit c) {
        List<String> lines = new ArrayList<String>();
        List<AccessibilityNodeInfo> rs = roots("");
        try {
            for (int i = 0; i < rs.size(); i++) {
                AccessibilityNodeInfo r = rs.get(i);
                String pkg = r.getPackageName() == null ? "" : r.getPackageName().toString();
                if (!PKG_HVAC.equals(pkg) && !PKG_SYSUI.equals(pkg) && !pkg.contains("hvac")) continue;
                collectDump(r, pkg, lines, 0);
            }
        } finally {
            for (int i = 0; i < rs.size(); i++) rs.get(i).recycle();
        }
        if (c != null) {
            if (lines.isEmpty()) c.box.info("空调控件", "当前未看到系统栏或原厂空调窗口（请先打开原厂空调页再导出）");
            else {
                StringBuilder b = new StringBuilder("共 " + lines.size() + " 项：");
                for (int i = 0; i < lines.size(); i++) b.append('\n').append(lines.get(i));
                c.box.info("空调控件", b.toString());
            }
        }
        return lines.isEmpty() ? "当前未检测到原厂空调窗口，请先点开空调面板后再点导出"
                : "已导出 " + lines.size() + " 个系统栏/空调控件到黑匣子日志，可在手机「记录」页查看";
    }

    private void collectDump(AccessibilityNodeInfo n, String pkg, List<String> out, int depth) {
        if (n == null || depth > 12 || out.size() >= 80) return;
        String id = n.getViewIdResourceName() == null ? "" : n.getViewIdResourceName();
        String lbl = labelOf(n);
        if (n.isClickable() || !id.isEmpty() || !lbl.isEmpty()) {
            Rect b = new Rect();
            n.getBoundsInScreen(b);
            if (b.width() > 0 && b.height() > 0) {
                out.add(pkg + " | " + (n.isClickable() ? "C " : "  ") + "id=" + id + " txt=" + lbl
                        + " (" + b.left + "," + b.top + "," + b.right + "," + b.bottom + ")");
            }
        }
        int cnt = n.getChildCount();
        for (int i = 0; i < cnt && out.size() < 80; i++) {
            AccessibilityNodeInfo ch = n.getChild(i);
            if (ch == null) continue;
            try { collectDump(ch, pkg, out, depth + 1); }
            finally { ch.recycle(); }
        }
    }

    private Point screenSize() {
        Point p = new Point(2880, 1080);
        DisplayManager dm = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        if (dm != null) {
            Display d = dm.getDisplay(Display.DEFAULT_DISPLAY);
            if (d != null) d.getRealSize(p);
        }
        return p;
    }

    private static String labelOf(AccessibilityNodeInfo n) {
        StringBuilder b = new StringBuilder();
        if (n.getText() != null) b.append(n.getText());
        if (n.getContentDescription() != null) {
            if (b.length() > 0) b.append(' ');
            b.append(n.getContentDescription());
        }
        return b.toString().trim();
    }

    private static boolean matchesAny(String hay, String[] keys) {
        if (hay == null || hay.isEmpty()) return false;
        String lo = hay.toLowerCase(Locale.ROOT);
        for (int i = 0; i < keys.length; i++) {
            if (!keys[i].isEmpty() && lo.contains(keys[i].toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    private static void pause(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
