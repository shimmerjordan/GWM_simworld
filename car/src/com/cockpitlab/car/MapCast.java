package com.cockpitlab.car;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Handler;
import android.os.Looper;
import android.view.Surface;

import com.cockpitlab.core.Cockpit;

import java.util.HashMap;
import java.util.Map;

/**
 * 把中控屏上的画面送到仪表和 HUD 上的“地图窗口”里，用的是安卓自带的录屏，所以什么导航软件都行。
 * 要车主在系统弹窗里点允许；车机重启、应用退出以后要重新点。画面只送到自己的副屏，不存也不传。
 */
final class MapCast {
    static final int ASK = 4;
    /** 我们自己建的虚拟屏叫这个名字，列屏幕时要跳过 */
    static final String NAME = "cockpit-map-";

    private static final class Show {
        Surface s;
        int w, h;
        VirtualDisplay d;
    }

    private final App app;
    private final Cockpit c;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, Show> shows = new HashMap<String, Show>();
    private MediaProjection p;

    MapCast(App app, Cockpit c) { this.app = app; this.c = c; }

    private MediaProjectionManager manager() { return (MediaProjectionManager) app.getSystemService(Context.MEDIA_PROJECTION_SERVICE); }

    /** 弹出系统的询问。弹不出来就抛异常 */
    void ask(Activity a) {
        if (p != null) return;
        a.startActivityForResult(manager().createScreenCaptureIntent(), ASK);
    }

    void answer(int result, Intent data) {
        if (result != Activity.RESULT_OK || data == null) { c.ui.toast("没有允许，地图画面不能用"); return; }
        p = manager().getMediaProjection(result, data);
        if (p == null) return;
        p.registerCallback(new MediaProjection.Callback() {
            @Override public void onStop() { off(); }
        }, ui);
        c.mapReady(true);
        for (String k : shows.keySet()) attach(k);
        // 地图开在中控屏上，本应用就到后台去了，这时画面要留着
        if (c.foregroundOnly()) { c.foregroundOnly(false); c.ui.toast("可以打开地图了。切到地图时，仪表和 HUD 的画面会留着"); }
        else c.ui.toast("可以打开地图了");
    }

    void stop() {
        MediaProjection x = p;
        off();
        if (x != null) x.stop();
    }

    private void off() {
        if (p == null) return;
        p = null;
        for (Show s : shows.values()) { if (s.d != null) s.d.release(); s.d = null; }
        c.mapReady(false);
    }

    /** 某块屏要一块地图，s 是它那边的画布；不要了就传 null */
    void surface(String out, Surface s, int w, int h) {
        Show old = shows.remove(out);
        if (old != null) {
            if (old.d != null) old.d.release();
            old.s.release();
        }
        if (s == null) return;
        Show n = new Show();
        n.s = s;
        n.w = w;
        n.h = h;
        shows.put(out, n);
        attach(out);
    }

    private void attach(String out) {
        Show s = shows.get(out);
        if (p == null || s == null || s.d != null) return;
        try {
            s.d = p.createVirtualDisplay(NAME + out, s.w, s.h, 160, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, s.s, null, ui);
            c.box.step("导航", "地图画面送到" + Cockpit.label(out) + " " + s.w + "×" + s.h);
        } catch (RuntimeException e) { c.box.crash("地图画面", e); }
    }
}
