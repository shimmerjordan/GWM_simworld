package com.cockpitlab.phone;

import android.app.AlertDialog;
import android.view.Gravity;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.net.CarClient;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 车机上的文件：看、传、下载、删、装。 */
final class FilesPage extends Page {
    private String root = "inbox", path = "", rootKey = "", carId = "";
    private LinearLayout roots, jobs, list;
    private TextView where, info, send;
    private final Map<Transfers.Item, Job> rows = new HashMap<>();
    private int turn, doneBefore;

    FilesPage(MainActivity a) { super(a); }

    @Override View build() {
        LinearLayout all = Kit.col(a);
        ScrollView s = new ScrollView(a);
        LinearLayout p = Kit.page(s);
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        roots = Kit.row(a);
        hs.addView(roots);
        p.addView(hs, Kit.wide(8));
        jobs = Kit.col(a);
        p.addView(jobs, Kit.wide(4));
        LinearLayout h = Kit.row(a);
        where = Kit.oneLine(Kit.title(a, ""));
        h.addView(where, Kit.share(0));
        TextView again = Kit.button(a, "刷新", Kit.PLAIN, v -> load());
        again.setBackground(null);
        again.setTextColor(Kit.SUB);
        h.addView(again);
        p.addView(h, Kit.wide(8));
        info = Kit.text(a, "", 14, Kit.SUB, false);
        p.addView(info);
        list = Kit.col(a);
        p.addView(list, Kit.wide(8));
        all.addView(s, Kit.at(Kit.FULL, 0, 1, 0, 0, 0, 0));
        send = Kit.button(a, "传文件到这里", Kit.MAIN, v -> a.pick());
        all.addView(send, Kit.at(Kit.FULL, Kit.WRAP, 0, 18, 10, 18, 12));
        return all;
    }

    String root() { return root; }
    String path() { return path; }

    void go(String r, String p) {
        root = r;
        path = p;
        rootKey = "";
        a.changed();
        load();
    }

    @Override void show() { load(); }

    @Override boolean back() {
        if (path.isEmpty()) return false;
        go(root, path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "");
        return true;
    }

    @Override void update() {
        String id = link.car == null ? "" : link.car.id;
        if (!id.equals(carId)) { carId = id; root = "inbox"; path = ""; rootKey = ""; list.removeAllViews(); if (shown) load(); }
        StringBuilder k = new StringBuilder(root + path);
        for (Object o : link.list("roots")) k.append('|').append(Json.str(Json.obj(o), "id", ""));
        if (!k.toString().equals(rootKey) && !link.list("roots").isEmpty()) {
            rootKey = k.toString();
            roots.removeAllViews();
            for (Object o : link.list("roots")) {
                final String r = Json.str(Json.obj(o), "id", "");
                TextView t = Kit.text(a, Json.str(Json.obj(o), "name", r), 15, Kit.SUB, true);
                t.setGravity(Gravity.CENTER);
                t.setMinHeight(Kit.dp(46));
                t.setPadding(Kit.dp(16), 0, Kit.dp(16), 0);
                Kit.chip(t, r.equals(root));
                t.setOnClickListener(v -> go(r, ""));
                roots.addView(t, Kit.at(Kit.WRAP, Kit.WRAP, 0, roots.getChildCount() == 0 ? 0 : 8, 0, 0, 0));
            }
        }
        Map<String, Object> r = now();
        Kit.set(where, path.isEmpty() ? Json.str(r, "name", "") : path);
        boolean w = Json.bool(r, "write", false);
        Kit.show(send, w);
        String tip = w ? "车机还剩 " + Kit.size((long) Json.num(r, "free", 0)) : "这里只能看和下载";
        if (root.equals("themes")) tip = "主题是 .json 文件，传进来马上能用";
        if (root.equals("images")) tip = "主题里用的图片，只收 png 和 jpg";
        if (root.equals("inbox") && r != null && !has("shared")) tip += "。想直接放进车机的下载目录，先在车机“数据”页允许";
        Kit.set(info, tip);
        jobs();
    }

    private Map<String, Object> now() {
        for (Object o : link.list("roots")) if (Json.str(Json.obj(o), "id", "").equals(root)) return Json.obj(o);
        return Json.map();
    }

    private boolean has(String id) {
        for (Object o : link.list("roots")) if (Json.str(Json.obj(o), "id", "").equals(id)) return true;
        return link.list("roots").isEmpty();
    }

    // ------------------------------------------------------------ 列表

    void load() {
        if (link.client == null) return;
        final int me = ++turn;
        final String r = root, p = path;
        link.ask(c -> c.get("/api/files?root=" + CarClient.enc(r) + "&path=" + CarClient.enc(p)), m -> { if (me == turn) fill(Json.arr(m.get("items"))); }, e -> {
            if (me != turn) return;
            list.removeAllViews();
            list.addView(Kit.text(a, Link.say(e), 15, Kit.RED, false), Kit.wide(8));
        });
    }

    private void fill(List<Object> items) {
        list.removeAllViews();
        if (!path.isEmpty()) {
            TextView up = Kit.text(a, "返回上一级", 16, Kit.SUB, true);
            up.setGravity(Gravity.CENTER_VERTICAL);
            up.setMinHeight(Kit.dp(52));
            up.setBackground(Kit.press(Kit.BG, 0));
            up.setOnClickListener(v -> back());
            list.addView(up, Kit.wide(0));
            list.addView(Kit.line(a));
        }
        if (items.isEmpty()) list.addView(Kit.text(a, "这里还没有文件。", 15, Kit.SUB, false), Kit.wide(12));
        SimpleDateFormat f = new SimpleDateFormat("M月d日 HH:mm", Locale.CHINA);
        for (Object o : items) {
            final Map<String, Object> m = Json.obj(o);
            final String n = Json.str(m, "name", ""), full = path.isEmpty() ? n : path + "/" + n;
            final boolean dir = Json.bool(m, "dir", false);
            final long size = (long) Json.num(m, "size", 0);
            LinearLayout r = Kit.row(a), t = Kit.col(a);
            r.setMinimumHeight(Kit.dp(62));
            r.setBackground(Kit.press(Kit.BG, 0));
            t.addView(Kit.text(a, n, 16, Kit.INK, true));
            String at = f.format(new Date((long) Json.num(m, "at", 0)));
            t.addView(Kit.text(a, dir ? "文件夹" : n.endsWith(".part") ? "没传完，再传一次同名文件会接着传" : Kit.size(size) + "　" + at, 13, Kit.SUB, false));
            r.addView(t, Kit.at(0, Kit.WRAP, 1, 0, 9, 12, 9));
            if (!dir && Kit.apk(n)) {
                TextView b = Kit.button(a, "安装", Kit.PLAIN, v -> install(root, full, n));
                b.setMinHeight(Kit.dp(42));
                r.addView(b);
            }
            r.setOnClickListener(v -> { if (dir) go(root, full); else menu(n, full, size); });
            list.addView(r, Kit.wide(0));
            list.addView(Kit.line(a));
        }
    }

    private void menu(final String n, final String full, final long size) {
        final boolean w = Json.bool(now(), "write", false);
        List<String> what = new ArrayList<>();
        what.add("下载到手机");
        if (Kit.apk(n)) what.add("在车机上安装");
        if (w) what.add("删除");
        final String r = root;
        new AlertDialog.Builder(a).setTitle(n).setItems(what.toArray(new String[0]), (d, i) -> {
            String s = what.get(i);
            if (s.startsWith("下载")) { a.askStorage(); App.of(a).transfers.download(r, full, size); }
            else if (s.startsWith("在车机")) install(r, full, n);
            else new AlertDialog.Builder(a).setTitle("删除 " + n + "？").setMessage("从车机上删掉，不能恢复。").setPositiveButton("删除", (x, y) ->
                    link.ask(c -> c.delete("/api/file?root=" + CarClient.enc(r) + "&path=" + CarClient.enc(full)), v -> load(), null)).setNegativeButton("取消", null).show();
        }).show();
    }

    private void install(String r, String full, String n) { link.act(null, "act", "install", "root", r, "path", full); }

    // ------------------------------------------------------------ 传输

    /** 一条传输。每次刷新只改字和进度，不重建 */
    private final class Job {
        final Transfers.Item it;
        final LinearLayout box = Kit.col(a);
        final TextView name = Kit.oneLine(Kit.text(a, "", 16, Kit.INK, true)), note = Kit.text(a, "", 13, Kit.SUB, false), go, off;
        final ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);

        Job(final Transfers.Item it) {
            this.it = it;
            box.setBackground(Kit.box(Kit.PANEL, 6));
            box.setPadding(Kit.dp(14), Kit.dp(12), Kit.dp(8), Kit.dp(10));
            LinearLayout r = Kit.row(a), t = Kit.col(a);
            name.setText(it.name);
            t.addView(name);
            t.addView(note);
            r.addView(t, Kit.share(0));
            go = Kit.button(a, "", Kit.PLAIN, v -> act());
            off = Kit.button(a, "", Kit.PLAIN, v -> { if (it.live()) App.of(a).transfers.cancel(it); else App.of(a).transfers.remove(it); });
            off.setBackground(null);
            go.setMinHeight(Kit.dp(42));
            off.setMinHeight(Kit.dp(42));
            r.addView(go);
            r.addView(off);
            box.addView(r);
            bar.setMax(100);
            bar.setProgressTintList(android.content.res.ColorStateList.valueOf(Kit.INK));
            bar.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(Kit.OFF));
            box.addView(bar, Kit.at(Kit.FULL, 6, 0, 0, 8, 6, 2));
        }

        private boolean apk() { return it.up && it.root.equals("inbox") && Kit.apk(it.name); }

        private void act() {
            Transfers t = App.of(a).transfers;
            if (it.state == Transfers.ASK) t.again(it, true);
            else if (it.state == Transfers.BAD) t.again(it, it.replace);
            else if (it.state == Transfers.DONE) {
                if (apk()) install(it.root, it.path, it.name);
                else if (it.saved != null) ShareProvider.share(a, it.saved, it.name);
            }
        }

        void update() {
            int s = it.state;
            bar.setProgress(it.percent());
            Kit.show(bar, s == Transfers.RUN || s == Transfers.WAIT);
            String n = s == Transfers.WAIT ? "排队中" : s == Transfers.DONE ? (it.up ? "已传到车机，" + Kit.size(it.size) : "已存到手机的 下载/座舱助手") : it.note;
            if (s == Transfers.RUN && n.isEmpty()) n = it.done == 0 ? "正在核对文件…" : it.percent() + "%　" + Kit.size(it.done) + " / " + Kit.size(it.size) + (it.speed > 0 ? "　" + Kit.size(it.speed) + "/秒" : "");
            Kit.set(note, n);
            note.setTextColor(s == Transfers.BAD && !it.cancel ? Kit.RED : s == Transfers.DONE ? Kit.GOOD : Kit.SUB);
            String g = s == Transfers.ASK ? "替换" : s == Transfers.BAD ? it.done > 0 && it.done < it.size ? "接着传" : "重试" : s == Transfers.DONE ? apk() ? "在车机上安装" : it.up ? "" : "分享" : "";
            Kit.set(go, g);
            Kit.show(go, !g.isEmpty());
            Kit.set(off, it.live() ? "取消" : "清掉");
            off.setTextColor(Kit.SUB);
        }
    }

    private void jobs() {
        List<Transfers.Item> l = App.of(a).transfers.items();
        Collections.reverse(l);
        int done = 0;
        for (Transfers.Item i : l) if (i.up && i.state == Transfers.DONE) done++;
        if (done > doneBefore && shown) load();
        doneBefore = done;
        rows.keySet().retainAll(l);
        List<View> want = new ArrayList<>();
        for (Transfers.Item i : l) {
            Job j = rows.get(i);
            if (j == null) rows.put(i, j = new Job(i));
            j.update();
            want.add(j.box);
        }
        boolean same = want.size() == jobs.getChildCount();
        for (int i = 0; same && i < want.size(); i++) same = jobs.getChildAt(i) == want.get(i);
        if (same) return;
        jobs.removeAllViews();
        for (View v : want) jobs.addView(v, Kit.wide(8));
    }
}
