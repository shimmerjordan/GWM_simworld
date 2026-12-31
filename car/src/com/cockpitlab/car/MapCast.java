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

    void ask(Activity a) {
        if (p != null) return;
        c.mapMessage("请在中控系统弹窗确认截取屏幕，会镜像中控画面");
        a.startActivity(new Intent(a, MapConsentActivity.class));
    }

    Intent consent() {
        return manager().createScreenCaptureIntent();
    }

    void failed(String why, RuntimeException error) {
        c.mapMessage(why);
        if (error != null) c.box.warn("导航", error.getClass().getSimpleName());
        c.ui.toast(why);
    }

    void answer(int result, Intent data) {
        if (result != Activity.RESULT_OK) {
            failed("系统未批准屏幕共享（返回码 " + result + "），未投地图", null);
            return;
        }
        if (data == null) { failed("系统返回的授权数据为空，未投地图", null); return; }
        if (p != null) return;
        try {
            final MediaProjection next = manager().getMediaProjection(result, data);
            if (next == null) { failed("系统没有提供屏幕共享会话", null); return; }
            next.registerCallback(new MediaProjection.Callback() {
                @Override public void onStop() { if (p == next) off(); }
            }, ui);
            p = next;
        } catch (RuntimeException e) { failed("系统无法建立屏幕共享会话", e); return; }
        c.mapReady(true);
        for (String k : shows.keySet()) attach(k);
        c.ui.toast("可以打开地图了。投着地图时，切到别的应用画面也留着");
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
            if (s.d == null) c.mapMessage("授权成功，系统未创建地图显示窗口");
            else c.box.step("导航", "地图画面送到" + Cockpit.label(out) + " " + s.w + "×" + s.h);
        } catch (RuntimeException e) { c.mapMessage("授权成功，地图显示窗口创建失败"); c.box.crash("地图画面", e); }
    }
}
