package com.cockpitlab.car;

import android.accessibilityservice.AccessibilityService;
import android.content.Context;
import android.content.Intent;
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

/**
 * 标准 Android 无障碍辅助服务：用于点击原厂空调悬浮面板（com.gwm.app.hvac）里的「方向盘加热」按钮。
 *
 * 实车核对（2026-12-30）证实 com.gwm.app.hvac 没有 Activity，是以 SystemUI 全局悬浮窗（HvacService）运行，
 * 因此开启 flagRetrieveInteractiveWindows 跨系统窗口检索，并支持：
 * 只点击已核对的可见控件。旧版的一步标定只包含面板内的按钮，面板收起时必须先打开入口。
 */
public final class SteerHeatService extends AccessibilityService {
    private static final String PKG_HVAC = "com.gwm.app.hvac";
    private static final String PKG_SYSUI = "com.android.systemui";
    private static final String DOCK_ID = PKG_SYSUI + ":id/gwm_fan_speed";
    private static final String HEAT_ID = PKG_HVAC + ":id/steel_heatView";
    private volatile boolean openedHere;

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
        openedHere = false;
        Cockpit c = cockpit();
        Boolean before = c == null ? null : c.steerHeatNow();
        if (before == null || !c.heatingParked() || c.cap.busy()) return "没有实时停车或加热状态，已停止";
        if (before.booleanValue() == want) return null;
        if (!hasWindow(PKG_HVAC)) {
            if (!clickExact(PKG_SYSUI, DOCK_ID)) return "找不到空调入口，请先手动打开前排空调";
            openedHere = true;
            waitWindow(PKG_HVAC, 1500);
        }
        // 不能把标定中录下的任意点击或绝对坐标当成加热命令。
        String id = HEAT_ID;
        for (SteerHeat.Step step : steps) {
            if (PKG_HVAC.equals(step.pkg) && step.id.startsWith(PKG_HVAC + ":id/")
                    && (HEAT_ID.equals(step.id) || "方向盘加热".equals(step.text))) id = step.id;
        }
        if (!hasWindow(PKG_HVAC)) return "未看到原厂空调面板，未操作加热";
        Boolean now = c.steerHeatNow();
        if (!c.heatingParked() || now == null || c.cap.busy()) return "实车状态变化，已停止";
        if (now.booleanValue() == want) return null;
        if (!clickExact(PKG_HVAC, id)) return "当前页没有可点击的方向盘加热按钮，请确认在前排空调页";
        return null;
    }

    private void dismissHvac() {
        if (!openedHere) return;
        openedHere = false;
        AccessibilityNodeInfo active = getRootInActiveWindow();
        if (active == null) return;
        try { if (!PKG_HVAC.contentEquals(String.valueOf(active.getPackageName()))) return; }
        finally { active.recycle(); }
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
                if (!recorded.isEmpty() && PKG_HVAC.equals(recorded.get(recorded.size() - 1).pkg)) snap = new ArrayList<SteerHeat.Step>(recorded);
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
            boolean hitHeat = PKG_HVAC.equals(pkg) && (HEAT_ID.equals(id) || "方向盘加热".equals(txt));
            if (!hitHeat && !(PKG_SYSUI.equals(pkg) && DOCK_ID.equals(id))) return;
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
            if (forceByMatch || (flipped && PKG_HVAC.equals(recorded.get(recorded.size() - 1).pkg))) {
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

    private boolean clickExact(String pkg, String id) {
        List<AccessibilityNodeInfo> rs = roots(pkg);
        try {
            for (AccessibilityNodeInfo root : rs) {
                List<AccessibilityNodeInfo> hits = root.findAccessibilityNodeInfosByViewId(id);
                if (hits == null || hits.isEmpty()) continue;
                try {
                    if (hits.size() != 1) return false;
                    AccessibilityNodeInfo n = hits.get(0);
                    return id.equals(n.getViewIdResourceName()) && pkg.equals(String.valueOf(n.getPackageName()))
                            && n.isVisibleToUser() && n.isEnabled() && n.isClickable()
                            && n.performAction(AccessibilityNodeInfo.ACTION_CLICK);
                } finally { for (AccessibilityNodeInfo n : hits) n.recycle(); }
            }
        } finally { for (AccessibilityNodeInfo root : rs) root.recycle(); }
        return false;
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

    private static void pause(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}
