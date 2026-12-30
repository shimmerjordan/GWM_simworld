package com.cockpitlab.phone;

import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.provider.Settings;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.net.CarClient;
import com.cockpitlab.core.up.Fetch;
import com.cockpitlab.core.up.Release;
import com.cockpitlab.core.up.Updater;
import com.cockpitlab.droid.Self;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 更新：手机应用自己的，和车机应用的。车机没有外网，或者还是不会自己更新的旧版，就由手机下载好传过去。 */
final class Updates {
    private static final String CAR = "com.cockpitlab.car";

    private final App app;
    private final Link link;
    private final Transfers transfers;
    private final SharedPreferences sp;
    final Updater me, car;
    /** 车机的状况，从主线程抄过来。没连着时版本是空的 */
    private volatile String theirs = "", wait;
    private volatile boolean front;

    Updates(App app, Link link, Transfers transfers) {
        this.app = app;
        this.link = link;
        this.transfers = transfers;
        sp = app.getSharedPreferences("update", Context.MODE_PRIVATE);
        Fetch net = Self.net();
        me = new Updater(new Mine(app), net);
        car = new Updater(new Theirs(), net);
    }

    private final class Mine extends Self {
        Mine(Context c) { super(c); }
        @Override public String app() { return "phone"; }
        @Override public String recall(String k) { return sp.getString(k, ""); }
        @Override public void keep(String k, String v) { sp.edit().putString(k, v).commit(); }
        @Override public void log(String s, boolean bad) { }

        @Override public String hold() {
            return car.busy() ? "正在给车机传新版，传完再换" : transfers.current() != null ? "正在传文件，传完再换" : "采集".equals(wait) ? "正在采集，采完再换" : null;
        }

        @Override public String use(File f, Release r, CarClient.Progress p) throws IOException {
            if (fits(f) == null) return installer(f);
            swap(f, r);
            relaunch(front);
            return "";
        }
    }

    /** 车机的新版：手机下载，传到收件夹，再请车机装上 */
    private final class Theirs implements Updater.Host {
        @Override public String app() { return "car"; }
        @Override public String version() { return theirs; }
        @Override public File dir() { return new File(app.getCacheDir(), "update-car"); }
        @Override public String recall(String k) { return sp.getString("car." + k, ""); }
        @Override public void keep(String k, String v) { sp.edit().putString("car." + k, v).commit(); }
        @Override public Map<String, Object> story() { return null; }
        @Override public void heard() { }
        @Override public void log(String s, boolean bad) { }

        @Override public String check(File f, Release r) {
            PackageInfo p = app.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
            return p != null && CAR.equals(p.packageName) && r.version.equals(p.versionName) ? null : "安装包不对";
        }

        @Override public String hold() {
            return theirs.isEmpty() ? "连上车机以后再传" : "行驶".equals(wait) ? "车停好、挂 P 挡以后再换" : "采集".equals(wait) ? "正在采集，采完再换" : null;
        }

        @Override public String use(final File f, Release r, CarClient.Progress p) throws IOException {
            CarClient c = link.client;
            if (c == null) throw new IOException("和车机断开了");
            try {
                // 上次已经传过去的，不用再传
                if ((long) Json.num(c.get("/api/stat?root=inbox&path=" + CarClient.enc(r.name)), "size", 0) != f.length()) c.upload("inbox", r.name, new CarClient.Source() {
                    @Override public String name() { return f.getName(); }
                    @Override public long size() { return f.length(); }
                    @Override public InputStream open() throws IOException { return new FileInputStream(f); }
                }, true, p);
                String s = Json.str(c.post("/api/do", Json.map("act", "install", "path", r.name)), "msg", "");
                return s.isEmpty() ? "已经传到车机" : s;
            } catch (IOException e) { throw new IOException(Link.say(e)); }
        }
    }

    /** 清单变了，或者是安卓 8：打开系统的安装界面 */
    private String installer(File f) throws IOException {
        if (!app.getPackageManager().canRequestPackageInstalls() && open(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + app.getPackageName()))))
            return "先在打开的页面里允许安装应用，再回来点“再试一次”";
        if (!open(new Intent(Intent.ACTION_VIEW).setDataAndType(ShareProvider.uri(f), "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)))
            throw new IOException("手机打不开安装界面");
        return "已打开系统的安装界面，点“更新”就行";
    }

    private boolean open(Intent i) {
        try { app.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); return true; }
        catch (ActivityNotFoundException | SecurityException e) { return false; }
    }

    // ------------------------------------------------------------ 界面

    private static String s(Map<String, Object> m, String k) { return Json.str(m, k, ""); }
    private static String mb(double n) { return String.format(java.util.Locale.CHINA, "%.1f", n / 1048576); }

    /** 主界面上的提示条、对话框，和写着版本的那几行 */
    final class Board implements Runnable {
        private final MainActivity a;
        final TextView bar;
        private final List<Line> lines = new ArrayList<>();
        private Dialog box;
        private TextView title, text;
        private ProgressBar run;
        private LinearLayout keys;
        /** 对话框里说的是哪一个；用户点了检查、正在等结果的是哪一个 */
        private Updater on, asked;
        private String shown = "";

        Board(MainActivity a) {
            this.a = a;
            bar = Kit.text(a, "", 15, Kit.DARK, true);
            bar.setBackgroundColor(Kit.LIVE);
            bar.setPadding(Kit.dp(18), Kit.dp(11), Kit.dp(18), Kit.dp(11));
            bar.setOnClickListener(v -> { on = car; tick(); });
            Kit.show(bar, false);
        }

        /** “座舱助手 0.4.0　检查更新”这样的一行 */
        View line(Updater u, String name) {
            Line l = new Line(u, name);
            lines.add(l);
            l.update();
            return l.row;
        }

        private final class Line {
            final Updater u;
            final String name;
            final LinearLayout row = Kit.row(a), col = Kit.col(a);
            final TextView top = Kit.text(a, "", 16, Kit.INK, false), sub = Kit.text(a, "", 14, Kit.SUB, false), key;

            Line(Updater u, String name) {
                this.u = u;
                this.name = name;
                col.addView(top);
                col.addView(sub);
                row.addView(col, Kit.share(0));
                key = Kit.button(a, "检查更新", Kit.PLAIN, v -> { asked = u; u.act("look"); tick(); });
                row.addView(key);
            }

            void update() {
                Map<String, Object> m = u.state();
                Kit.set(top, name + " " + s(m, "now"));
                String t = s(m, "step").equals("find") ? "正在查…" : !s(m, "step").isEmpty() ? "" : !s(m, "why").isEmpty() ? s(m, "why") : Json.bool(m, "can", false) ? "有新版 " + s(m, "ver") : "";
                Kit.set(sub, t);
                Kit.show(sub, !t.isEmpty());
            }
        }

        void start() {
            front = true;
            me.look(false);
            car.look(false);
            link.ui.removeCallbacks(this);
            run();
        }

        void stop() {
            front = false;
            link.ui.removeCallbacks(this);
        }

        void end() { if (box != null) box.dismiss(); box = null; }

        @Override public void run() {
            tick();
            link.ui.postDelayed(this, 400);
        }

        private void tick() {
            boolean live = link.mode == Link.ON;
            theirs = live ? Json.str(link.state, "version", "") : "";
            wait = !live ? null : Boolean.FALSE.equals(link.state.get("parked")) ? "行驶" : !Json.str(link.state, "capture", "idle").equals("idle") ? "采集" : null;
            for (Line l : lines) l.update();
            Map<String, Object> m = me.state(), c = car.state();
            if (did(me, m, "座舱助手")) return;
            if (did(car, c, "车机上的座舱工坊")) {
                // 传过去的包用完了，别留在车机的收件夹里
                String f = Release.file("car", s(c, "did"));
                link.ask(x -> x.delete("/api/file?root=inbox&path=" + CarClient.enc(f)), null, e -> { });
                return;
            }
            if (asked != null && !s(asked.state(), "step").equals("find")) { if (talks(asked.state())) on = asked; asked = null; }
            if (on == null && talks(m)) on = me;
            // 车机的新版只在上面亮一条，点了才问；已经开始的要看着
            if (on == null && !s(c, "step").isEmpty() && talks(c)) on = car;
            if (on != null && !talks(on.state())) on = null;
            Kit.show(bar, on == null && Json.bool(c, "ask", false));
            Kit.set(bar, "车机应用有新版 " + s(c, "ver") + "，点这里更新");
            if (on == null) end(); else show(on.state(), on == car);
        }

        private boolean did(Updater u, Map<String, Object> m, String name) {
            if (s(m, "did").isEmpty()) return false;
            link.toast(name + "已更新到 " + s(m, "did"));
            u.act("ok");
            return true;
        }

        /** 有话要在对话框里说 */
        private boolean talks(Map<String, Object> m) {
            String p = s(m, "step");
            return !p.isEmpty() && !p.equals("find") || m.containsKey("back") || Json.bool(m, "ask", false);
        }

        private void show(Map<String, Object> m, boolean theirs) {
            String step = s(m, "step"), ver = s(m, "ver"), who = theirs ? "车机应用" : "手机应用", h, t;
            boolean can = Json.bool(m, "can", false);
            double done = Json.num(m, "done", 0), all = Json.num(m, "total", 0);
            String[] k;
            if (m.containsKey("back")) { h = s(m, "back") + " 打不开，已退回 " + s(m, "now"); t = "原因：" + s(m, "fault"); k = new String[]{"知道了", "ok"}; }
            else if (step.equals("get")) { h = "正在下载 " + ver; t = all > 0 ? mb(done) + " / " + mb(all) + " MB" : "正在连接…"; k = new String[]{"取消", "later"}; }
            else if (step.equals("use")) {
                h = theirs ? "正在传到车机" : "正在换上 " + ver;
                t = theirs ? all > 0 ? mb(done) + " / " + mb(all) + " MB" : "" : "应用会自己重新打开，几秒就好。";
                k = theirs ? new String[]{"取消", "later"} : new String[0];
            }
            else if (step.equals("hold")) { h = ver + " 下载好了"; t = s(m, "why") + "。"; k = new String[]{"以后再说", "later", theirs ? "传到车机" : "换上", "go"}; }
            else if (step.equals("told")) { h = who + "更新到 " + ver; t = s(m, "why") + "。"; k = new String[]{"再试一次", "get", "知道了", "ok"}; }
            else if (step.equals("bad")) { h = ver.isEmpty() ? "没有查到新版" : "没有更新成"; t = s(m, "why") + "。"; k = new String[]{"关闭", "ok", "再试一次", ver.isEmpty() || !can ? "look" : "get"}; }
            else { h = who + "有新版 " + ver; t = "现在是 " + s(m, "now") + "。\n\n" + s(m, "notes"); k = new String[]{"忽略此版本", "skip", "以后再说", "later", "更新", "get"}; }

            if (box == null) make();
            Kit.set(title, h);
            Kit.set(text, t);
            Kit.show(run, all > 0);
            run.setProgress(all > 0 ? (int) (done * 1000 / all) : 0);
            String now = String.join(",", k);
            if (now.equals(shown)) return;
            shown = now;
            keys.removeAllViews();
            for (int i = 0; i < k.length; i += 2) {
                final String act = k[i + 1];
                boolean main = i == k.length - 2;
                TextView b = Kit.button(a, k[i], main ? Kit.HOT : Kit.PLAIN, v -> { if (on != null) on.act(act); if (!act.equals("get") && !act.equals("go") && !act.equals("look")) on = null; tick(); });
                b.setTextSize(15);
                b.setPadding(Kit.dp(13), 0, Kit.dp(13), 0);
                keys.addView(b, Kit.at(Kit.WRAP, Kit.WRAP, 0, i == 0 ? 0 : 8, 0, 0, 0));
            }
        }

        private void make() {
            shown = "";
            LinearLayout l = Kit.col(a);
            l.setPadding(Kit.dp(22), Kit.dp(20), Kit.dp(22), Kit.dp(18));
            title = Kit.title(a, "");
            l.addView(title);
            text = Kit.text(a, "", 15, Kit.SUB, false);
            ScrollView s = new ScrollView(a);
            s.addView(text);
            // 说明长的时候在里面滚，按钮一直看得见
            l.addView(s, Kit.at(Kit.FULL, Kit.WRAP, 1, 0, 10, 0, 0));
            run = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
            run.setMax(1000);
            l.addView(run, Kit.wide(12));
            keys = Kit.row(a);
            keys.setGravity(android.view.Gravity.END);
            l.addView(keys, Kit.wide(18));
            box = new Dialog(a);
            box.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE);
            box.setContentView(l);
            box.setCancelable(false);
            box.getWindow().setBackgroundDrawable(Kit.box(Kit.PANEL, 10));
            box.getWindow().setLayout(Math.min(a.getResources().getDisplayMetrics().widthPixels - Kit.dp(32), Kit.dp(460)), ViewGroup.LayoutParams.WRAP_CONTENT);
            box.show();
        }
    }
}
