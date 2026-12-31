package com.cockpitlab.car;

import android.Manifest;
import android.content.BroadcastReceiver;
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
import android.os.Bundle;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.sig.Amap;
import com.cockpitlab.core.sig.Sig;

import java.util.HashMap;
import java.util.Map;

/** 不依赖车辆接口的数据：卫星定位、姿态传感器、高德导航、正在播放的歌。 */
final class Sources implements LocationListener, SensorEventListener {
    static final int ASK_LOCATION = 1, ASK_STORAGE = 2, ASK_CAR = 3;
    private static final String GPS = "定位", AMAP = Amap.SRC, FILES = "存储";

    private final App app;
    private final Cockpit c;
    private final LocationManager lm;
    private final SensorManager sm;
    private final Player player;
    private boolean gpsOn, amapOn;
    private String tiltName = "";

    Sources(App app, Cockpit c) {
        this.app = app;
        this.c = c;
        lm = (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
        sm = (SensorManager) app.getSystemService(Context.SENSOR_SERVICE);
        player = new Player(app, c);
    }

    Player player() { return player; }

    void start() {
        gps();
        tilt();
        app.registerReceiver(amap, new IntentFilter(Amap.ACTION));
        amapOn = true;
        c.source(AMAP, "等高德开始导航");
        player.start();
        files();
    }

    void stop() {
        player.stop();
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
        c.source(FILES, ok ? "能管理车机里的文件" : app.platform().silent(Manifest.permission.WRITE_EXTERNAL_STORAGE) ? SILENT
                : "没有权限，手机只能传到应用自己的文件夹", ok ? null : "允许",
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

    private final BroadcastReceiver amap = new BroadcastReceiver() {
        @Override public void onReceive(Context x, Intent i) {
            try {
                Bundle b = i.getExtras();
                if (b == null) return;
                Map<String, Object> m = new HashMap<String, Object>();
                for (String k : b.keySet()) {
                    Object o = b.get(k);
                    if (o instanceof Number || o instanceof Boolean) m.put(k, o);
                    else if (o instanceof CharSequence && ((CharSequence) o).length() <= 65536) m.put(k, o.toString());
                }
                c.amap.got(m, c.pf.up());
            } catch (RuntimeException e) {
                // 任何应用都能发这个广播，内容不可信，坏的直接丢
                c.source(AMAP, "收到看不懂的内容");
            }
        }
    };
}
