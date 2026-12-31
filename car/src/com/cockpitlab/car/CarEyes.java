package com.cockpitlab.car;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Point;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.Size;
import android.view.Display;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.cam.Eyes;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 车机上的摄像头和小窗。只问安卓标准的摄像头接口，它列出几路就是几路。 */
final class CarEyes implements Eyes {
    /** 权限弹窗的编号 */
    static final int ASK = 7;
    private static final long LOOK_AGAIN = 15000;

    private final App app;
    private final AndroidPlatform pf;
    private final CameraManager cm;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Map<String, CamPane> panes = new HashMap<String, CamPane>();
    private Back back;
    private Optics optics;
    private Handler work;
    private volatile List<Cam> cams;
    private volatile long lookedAt;
    private final Map<String, Size> sizes = new java.util.concurrent.ConcurrentHashMap<String, Size>();

    CarEyes(App app, AndroidPlatform pf) {
        this.app = app;
        this.pf = pf;
        cm = (CameraManager) app.getSystemService(Context.CAMERA_SERVICE);
    }

    @Override public void back(Back b) { back = b; }

    /** 第一次真要用时才起线程 */
    private synchronized Optics optics() {
        if (optics == null) {
            HandlerThread t = new HandlerThread("cam-out");
            t.start();
            work = new Handler(t.getLooper());
            optics = new Optics(cm, (id, why) -> back.cam(id, why));
        }
        return optics;
    }

    void quit() {
        for (String k : new ArrayList<String>(panes.keySet())) shut(k);
        Optics o;
        synchronized (this) { o = optics; optics = null; }
        if (o == null) return;
        final Handler w = work;
        o.quit();
        w.postDelayed(() -> w.getLooper().quitSafely(), 500);
    }

    // ------------------------------------------------------------ 有哪几路

    @Override public List<Cam> list() {
        List<Cam> l = cams;
        // 刚开机时摄像头服务可能还没起来，空的过一会儿再问
        if (l != null && (!l.isEmpty() || SystemClock.uptimeMillis() - lookedAt < LOOK_AGAIN)) return l;
        lookedAt = SystemClock.uptimeMillis();
        l = new ArrayList<Cam>();
        try {
            for (String id : cm.getCameraIdList()) {
                Cam c = cam(id);
                if (c != null) l.add(c);
            }
        } catch (CameraAccessException | RuntimeException e) { /* 没有摄像头服务，当没有 */ }
        return cams = l;
    }

    private Cam cam(String id) {
        try {
            CameraCharacteristics c = cm.getCameraCharacteristics(id);
            Size z = pick(c);
            Integer face = c.get(CameraCharacteristics.LENS_FACING), turn = c.get(CameraCharacteristics.SENSOR_ORIENTATION);
            sizes.put(id, z);
            // 系统会按装的方向把画面转正，横着装的转正以后宽高对调
            boolean side = turn != null && turn % 180 == 90;
            int w = side ? z.getHeight() : z.getWidth(), h = side ? z.getWidth() : z.getHeight();
            String what = face == null ? "" : face == CameraCharacteristics.LENS_FACING_FRONT ? "前置，" : face == CameraCharacteristics.LENS_FACING_BACK ? "后置，" : "外接，";
            return new Cam(id, what + w + "×" + h, w, h);
        } catch (CameraAccessException | RuntimeException e) { return null; }
    }

    /** 不超过 1280×960 里最大的。再大手机上也看不出，编码却慢得多 */
    private static Size pick(CameraCharacteristics c) {
        StreamConfigurationMap m = c.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
        Size[] all = m == null ? null : m.getOutputSizes(SurfaceTexture.class);
        Size best = null, least = null;
        if (all != null) for (Size s : all) {
            long a = (long) s.getWidth() * s.getHeight();
            if (least == null || a < (long) least.getWidth() * least.getHeight()) least = s;
            if (a <= 1280 * 960 && (best == null || a > (long) best.getWidth() * best.getHeight())) best = s;
        }
        return best != null ? best : least != null ? least : new Size(1280, 720);
    }

    @Override public String trouble() {
        return list().isEmpty() ? "这台车机没有把摄像头开放给应用" : pf.granted(Manifest.permission.CAMERA) ? null : "还没有允许使用摄像头";
    }

    @Override public String ask() {
        if (pf.granted(Manifest.permission.CAMERA)) return null;
        Activity a = pf.activity;
        if (a == null) return "先在车机上打开座舱工坊，再点一次";
        if (pf.silent(Manifest.permission.CAMERA)) return pf.open(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + app.getPackageName())))
                ? "在打开的页面里点“权限”，允许摄像头" : "系统不再询问了，要到系统设置里允许摄像头";
        a.requestPermissions(new String[]{Manifest.permission.CAMERA}, ASK);
        return null;
    }

    // ------------------------------------------------------------ 看

    private Size size(String cam) {
        Size s = sizes.get(cam);
        return s == null ? new Size(1280, 720) : s;
    }

    private Cam find(String id) throws IOException {
        for (Cam c : list()) if (c.id.equals(id)) return c;
        throw new IOException("没有这一路摄像头");
    }

    /** 摆好以后的宽高。编码器喜欢 16 的倍数 */
    private static int[] shape(Cam c, Look look, int w) {
        int cw = look.lies() ? c.h : c.w, ch = look.lies() ? c.w : c.h;
        float k = Math.min(1, Math.max(cw, ch) <= 0 ? 1 : w / (float) Math.max(cw, ch));
        return new int[]{Math.max(64, Math.round(cw * k / 16) * 16), Math.max(64, Math.round(ch * k / 16) * 16)};
    }

    @Override public Watch watch(String cam, Look look, int w, boolean plain, Sink to) throws IOException {
        int[] z = shape(find(cam), look, w);
        final Optics o = optics();
        Coder c = new Coder(look, z[0], z[1], to, work, x -> o.remove(x, null), plain);
        o.add(cam, size(cam), c);
        return c;
    }

    // ------------------------------------------------------------ 小窗

    @Override public int[] room() {
        Display d = ((DisplayManager) app.getSystemService(Context.DISPLAY_SERVICE)).getDisplay(Display.DEFAULT_DISPLAY);
        if (d == null) return null;
        Point p = new Point();
        d.getSize(p);
        // 上面那一条状态栏不归小窗用，下面和旁边的按钮条系统已经扣掉了
        int id = app.getResources().getIdentifier("status_bar_height", "dimen", "android");
        return new int[]{p.x, p.y - (id == 0 ? 0 : app.getResources().getDimensionPixelSize(id))};
    }

    @Override public String missing(boolean open) {
        if (Settings.canDrawOverlays(app)) return null;
        String s = "没有悬浮窗权限";
        if (!open) return s;
        return pf.open(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + app.getPackageName())))
                ? "先在打开的页面里允许“显示在其他应用上层”，再回来打开" : s + "，车机上也打不开那个设置页";
    }

    @Override public void pane(Pane p) {
        CamPane old = panes.get(p.where);
        if (old != null && p.same(old.p)) { old.move(p); return; }
        if (old != null) { panes.remove(p.where); old.close(); }
        Cockpit c = app.cockpit();
        panes.put(p.where, p.where.equals(CLUSTER) ? new CamPane.Dash(app, p, optics(), size(p.cam), back) : new CamPane.Float(app, c, p, p.what.equals(CAM) ? optics() : null, size(p.cam), back));
    }

    @Override public void shut(String where) {
        CamPane w = panes.remove(where);
        if (w != null) w.close();
    }
}
