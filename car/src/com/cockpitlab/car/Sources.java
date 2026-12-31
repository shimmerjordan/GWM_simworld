package com.cockpitlab.car;

import android.Manifest;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.location.GnssStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.sig.Sig;

import java.util.List;

/** 不依赖车辆接口的数据：卫星定位、姿态传感器、高德导航、正在播放的歌。 */
final class Sources implements LocationListener, SensorEventListener {
    static final int ASK_LOCATION = 1, ASK_STORAGE = 2, ASK_CAR = 3;
    private static final String GPS = "定位", AMAP = "高德", MEDIA = "音乐", FILES = "下载目录";

    private final App app;
    private final Cockpit c;
    private final LocationManager lm;
    private final SensorManager sm;
    private final Handler h = new Handler(Looper.getMainLooper());
    private boolean gpsOn, amapOn;
    private String tiltName = "";

    Sources(App app, Cockpit c) {
        this.app = app;
        this.c = c;
        lm = (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
        sm = (SensorManager) app.getSystemService(Context.SENSOR_SERVICE);
    }

    void start() {
        gps();
        tilt();
        app.registerReceiver(amap, new IntentFilter("AUTONAVI_STANDARD_BROADCAST_SEND"));
        amapOn = true;
        c.source(AMAP, "等高德开始导航");
        h.post(media);
        files();
    }

    void stop() {
        h.removeCallbacksAndMessages(null);
        if (gpsOn) { lm.removeUpdates(this); lm.unregisterGnssStatusCallback(gnss); }
        gpsOn = false;
        sm.unregisterListener(this);
        if (amapOn) app.unregisterReceiver(amap);
        amapOn = false;
    }

    private Runnable ask(final String perm, final int code) {
        return () -> {
            MainActivity a = (MainActivity) app.platform().activity;
            if (a != null) a.requestPermissions(new String[]{perm}, code);
        };
    }

    private static final String SILENT = "没有权限，系统也不再询问。到系统设置里允许，或者卸载重装";

    /** 权限弹窗有了结果 */
    void permission(int code, boolean answered) {
        if (answered) app.platform().answered(code == ASK_LOCATION ? Manifest.permission.ACCESS_FINE_LOCATION
                : code == ASK_STORAGE ? Manifest.permission.WRITE_EXTERNAL_STORAGE : code == CarEyes.ASK ? Manifest.permission.CAMERA : "android.car.permission.CAR_SPEED");
        if (code == CarEyes.ASK) c.cams.refresh();
        if (code == ASK_LOCATION) gps();
        if (code == ASK_STORAGE) { c.refreshShared(); files(); }
        // 开放哪些属性是连接时查的，权限变了要重新连一次
        if (code == ASK_CAR && c.carOn()) app.platform().carLink(true);
    }

    private void files() {
        boolean ok = app.platform().granted(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        c.source(FILES, ok ? "手机能存取车机的下载目录" : app.platform().silent(Manifest.permission.WRITE_EXTERNAL_STORAGE) ? SILENT
                : "没有存储权限，手机只能传到应用自己的文件夹", ok ? null : "允许",
                ok ? null : ask(Manifest.permission.WRITE_EXTERNAL_STORAGE, ASK_STORAGE));
    }

    // ------------------------------------------------------------ 定位

    private void gps() {
        if (gpsOn) return;
        if (!app.platform().granted(Manifest.permission.ACCESS_FINE_LOCATION)) {
            c.source(GPS, app.platform().silent(Manifest.permission.ACCESS_FINE_LOCATION) ? SILENT : "没有权限。有了它才有航向、海拔和备用车速", "允许", ask(Manifest.permission.ACCESS_FINE_LOCATION, ASK_LOCATION));
            return;
        }
        if (!lm.getAllProviders().contains(LocationManager.GPS_PROVIDER)) { c.source(GPS, "这台设备没有卫星定位"); return; }
        try {
            lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 500, 0, this);
            lm.registerGnssStatusCallback(gnss);
            gpsOn = true;
            c.source(GPS, lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ? "等卫星" : "系统定位开关是关的");
        } catch (SecurityException e) { c.source(GPS, "系统不让用：" + e.getMessage()); }
    }

    private final GnssStatus.Callback gnss = new GnssStatus.Callback() {
        @Override public void onSatelliteStatusChanged(GnssStatus s) {
            int n = 0;
            for (int i = 0; i < s.getSatelliteCount(); i++) if (s.usedInFix(i)) n++;
            c.feed(Sig.SATS, n, GPS, 5);
        }
    };

    @Override public void onLocationChanged(Location l) {
        c.source(GPS, "正常");
        double v = l.hasSpeed() ? l.getSpeed() * 3.6 : Double.NaN;
        if (!Double.isNaN(v)) c.feed(Sig.SPEED, v < 1.5 ? 0 : v, GPS, 5);
        // 停着的时候航向是乱跳的
        if (l.hasBearing() && v > 5) c.feed(Sig.HEADING, l.getBearing(), GPS, 5);
        if (l.hasAltitude()) c.feed(Sig.ALTITUDE, l.getAltitude(), GPS, 5);
    }

    @Override public void onStatusChanged(String p, int s, Bundle b) { }
    @Override public void onProviderEnabled(String p) { c.source(GPS, "等卫星"); }
    @Override public void onProviderDisabled(String p) { c.source(GPS, "系统定位开关是关的"); }

    // ------------------------------------------------------------ 姿态

    private void tilt() {
        Sensor s = sm.getDefaultSensor(Sensor.TYPE_GRAVITY);
        if (s == null) s = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER);
        if (s == null || !sm.registerListener(this, s, SensorManager.SENSOR_DELAY_UI)) { c.source("姿态", "这台车机没有姿态传感器"); return; }
        tiltName = s.getType() == Sensor.TYPE_GRAVITY ? "重力传感器" : "加速度传感器，急刹急转时会偏";
    }

    @Override public void onSensorChanged(SensorEvent e) { c.feedGravity(e.values[0], e.values[1], e.values[2], tiltName); }
    @Override public void onAccuracyChanged(Sensor s, int a) { }

    // ------------------------------------------------------------ 高德车机版的标准广播

    private static double num(Bundle b, String k) {
        Object o = b.get(k);
        if (o instanceof Number) return ((Number) o).doubleValue();
        if (o instanceof String) try { return Double.parseDouble((String) o); } catch (NumberFormatException e) { return Double.NaN; }
        return Double.NaN;
    }

    private void nav(Sig s, double v) { if (!Double.isNaN(v) && v >= 0) c.feed(s, v, AMAP, 5); }

    private final BroadcastReceiver amap = new BroadcastReceiver() {
        @Override public void onReceive(Context x, Intent i) {
            try {
                Bundle b = i.getExtras();
                if (b == null) return;
                int type = (int) num(b, "KEY_TYPE");
                if (type == 10019) {
                    int st = (int) num(b, "EXTRA_STATE");
                    // 2 退出，9 结束导航，12 结束模拟导航
                    if (st == 2 || st == 9 || st == 12) { c.dropSource(AMAP); c.source(AMAP, "导航结束"); }
                    return;
                }
                if (type != 10001) return;
                double icon = num(b, "NEW_ICON");
                if (Double.isNaN(icon) || icon <= 0) icon = num(b, "ICON");
                if (Double.isNaN(icon) || icon <= 0) { c.dropSource(AMAP); c.source(AMAP, "没有在导航"); return; }
                c.source(AMAP, "正在导航");
                nav(Sig.NAV_ICON, icon);
                nav(Sig.NAV_DIST, num(b, "SEG_REMAIN_DIS"));
                nav(Sig.NAV_LEFT_M, num(b, "ROUTE_REMAIN_DIS"));
                nav(Sig.NAV_LEFT_S, num(b, "ROUTE_REMAIN_TIME"));
                nav(Sig.LIMIT, num(b, "LIMITED_SPEED"));
                nav(Sig.CAM_DIST, num(b, "CAMERA_DIST"));
                String next = b.getString("NEXT_ROAD_NAME"), cur = b.getString("CUR_ROAD_NAME");
                if (next != null) c.feedText(Sig.NAV_ROAD, next, AMAP, 5);
                if (cur != null) c.feedText(Sig.NAV_CUR, cur, AMAP, 5);
            } catch (RuntimeException e) {
                // 任何应用都能发这个广播，内容不可信，坏的直接丢
                c.source(AMAP, "收到看不懂的内容");
            }
        }
    };

    // ------------------------------------------------------------ 音乐

    private final Runnable media = new Runnable() {
        @Override public void run() {
            h.postDelayed(this, 2000);
            MediaSessionManager m = (MediaSessionManager) app.getSystemService(Context.MEDIA_SESSION_SERVICE);
            try {
                List<MediaController> l = m.getActiveSessions(new ComponentName(app, MediaListener.class));
                for (MediaController x : l) {
                    PlaybackState p = x.getPlaybackState();
                    MediaMetadata d = x.getMetadata();
                    if (p == null || p.getState() != PlaybackState.STATE_PLAYING || d == null || d.getString(MediaMetadata.METADATA_KEY_TITLE) == null) continue;
                    c.feedText(Sig.TITLE, d.getString(MediaMetadata.METADATA_KEY_TITLE), MEDIA, 5);
                    String a = d.getString(MediaMetadata.METADATA_KEY_ARTIST);
                    c.feedText(Sig.ARTIST, a == null ? "" : a, MEDIA, 5);
                    c.source(MEDIA, "正在播放");
                    return;
                }
                c.dropSource(MEDIA);
                c.source(MEDIA, "没有在播放");
            } catch (SecurityException e) {
                c.source(MEDIA, "要允许“读取通知”才知道歌名", "去允许", () -> {
                    if (!app.platform().open(new Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) c.ui.toast("车机上没有这个设置页，要用 ADB 授权");
                });
            }
        }
    };
}
