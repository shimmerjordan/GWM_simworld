package com.cockpitlab.phone;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.drawable.GradientDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.net.CarClient;
import com.cockpitlab.core.theme.ClusterZones;
import com.cockpitlab.core.theme.HudZones;
import com.cockpitlab.core.theme.Theme;
import com.cockpitlab.droid.Pack;

import android.net.Uri;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 看两块屏现在画的是什么，投、保留、收回、换主题和导航方式。没在投的时候，图是所选主题的样图。 */
final class ProjectPage extends Page {
    private final Map<String, Out> outs = new HashMap<>();
    private final List<Row> rows = new ArrayList<>();
    private final Map<String, Bitmap> pics = new HashMap<>();
    private TextView warn, mapNote;
    /** 新画法的几排，和旧版画法的主题。车机用哪种就显示哪种 */
    private LinearLayout looks, old, themes;
    private ZonesEditor clusterEditor, hudEditor;
    private MediaPanel mediaPanel;
    private WrapPanel wrapPanel;
    private TextView heatState, heatNote, heatOnBtn, heatOffBtn, heatSetBtn, heatLearnBtn, heatClearBtn, heatDumpBtn;
    private String themeKey = "";
    private Thread shots;

    ProjectPage(MainActivity a) { super(a); }

    /** 一路输出：仪表或 HUD */
    private final class Out {
        final String id;
        final LinearLayout box = Kit.col(a), picks = Kit.row(a);
        final HorizontalScrollView pickBar = new HorizontalScrollView(a);
        final TextView state = Kit.text(a, "", 15, Kit.SUB, true), why = Kit.text(a, "", 14, Kit.SUB, false), one, two;
        final ImageView img = new ImageView(a);
        final FrameLayout frame = new FrameLayout(a);
        final FrameLayout keep;
        String pickKey = "";
        int pick = -1;
        /** 刚在手机上选了，车机还没回话 */
        boolean picked;
        float ratio;

        Out(String id, String name, float shape) {
            this.id = id;
            ratio = shape;
            LinearLayout h = Kit.row(a);
            h.addView(Kit.title(a, name), Kit.share(0));
            h.addView(state);
            box.addView(h);
            // 按屏幕本来的比例留位置，图还没到时页面也不跳
            keep = new FrameLayout(a) {
                @Override protected void onMeasure(int w, int hh) {
                    super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(Math.round(View.MeasureSpec.getSize(w) / ratio), View.MeasureSpec.EXACTLY));
                }
            };
            img.setScaleType(ImageView.ScaleType.FIT_CENTER);
            img.setBackgroundColor(0xFF000000);
            img.setContentDescription(Theme.join(name, "画面预览"));
            FrameLayout.LayoutParams in = new FrameLayout.LayoutParams(Kit.FULL, Kit.FULL);
            in.setMargins(Kit.dp(2), Kit.dp(2), Kit.dp(2), Kit.dp(2));
            keep.addView(img, in);
            frame.addView(keep);
            box.addView(frame, Kit.wide(8));
            pickBar.setHorizontalScrollBarEnabled(false);
            pickBar.addView(picks);
            box.addView(pickBar, Kit.wide(10));
            LinearLayout b = Kit.row(a);
            one = Kit.button(a, "", Kit.HOT, null);
            two = Kit.button(a, "", Kit.PLAIN, null);
            b.addView(one, Kit.share(0));
            b.addView(two, Kit.share(10));
            box.addView(b, Kit.wide(10));
            box.addView(why, Kit.wide(8));
        }

        void update(Map<String, Object> o, List<Object> screens) {
            String st = Json.str(o, "state", "off"), lock = Json.str(o, "lock", "");
            boolean trial = st.equals("trial"), on = st.equals("on"), locked = st.equals("locked"), live = trial || on;
            int car = (int) Json.num(o, "pick", -1);
            if (car == pick) picked = false;
            if (!picked) pick = car;
            Kit.set(state, trial ? "试投中，" + (int) Json.num(o, "left", 0) + " 秒后收回" : on ? "正在投 · 屏 " + (int) Json.num(o, "display", -1) : locked ? "已锁住" : "没有投，下面是样图");
            state.setTextColor(live ? Kit.LIVE : locked ? Kit.RED : Kit.SUB);
            frame.setBackgroundColor(live ? Kit.LIVE : Kit.LINE);

            StringBuilder k = new StringBuilder(String.valueOf(pick));
            boolean any = false, there = false;
            for (Object x : screens) { Map<String, Object> s = Json.obj(x); if (!Json.bool(s, "main", false)) k.append('|').append(Json.num(s, "id", 0)).append(Json.str(s, "name", "")); }
            if (!k.toString().equals(pickKey)) {
                pickKey = k.toString();
                picks.removeAllViews();
                for (Object x : screens) {
                    final Map<String, Object> s = Json.obj(x);
                    if (Json.bool(s, "main", false)) continue;
                    final int n = (int) Json.num(s, "id", -1), w = (int) Json.num(s, "w", 0), h = (int) Json.num(s, "h", 0);
                    TextView t = Kit.text(a, "屏 " + n + "\n" + w + "×" + h + (Json.str(s, "name", "").startsWith("ActivityView") ? " 桌面小窗" : ""), 14, Kit.SUB, false);
                    t.setPadding(Kit.dp(14), Kit.dp(8), Kit.dp(14), Kit.dp(8));
                    t.setMinWidth(Kit.dp(96));
                    Kit.chip(t, n == pick);
                    t.setOnClickListener(v -> {
                        pick = n;
                        picked = true;
                        link.act(e -> { picked = false; link.toast(Link.say(e)); a.changed(); }, "act", "pick", "out", id, "display", n);
                        a.changed();
                    });
                    picks.addView(t, Kit.at(Kit.WRAP, Kit.FULL, 0, picks.getChildCount() == 0 ? 0 : 8, 0, 0, 0));
                }
            }
            for (Object x : screens) {
                Map<String, Object> s = Json.obj(x);
                int n = (int) Json.num(s, "id", -1);
                if (Json.bool(s, "main", false)) continue;
                any = true;
                there |= n == pick;
                if (n == (live ? (int) Json.num(o, "display", -1) : car)) shape((float) (Json.num(s, "w", 0) / Json.num(s, "h", 1)));
            }
            Kit.show(pickBar, !live && any);

            boolean safe = Json.bool(link.state, "safeMode", false), sure = Json.bool(o, "trusted", false) && pick == car;
            if (locked) {
                set(one, "解除锁定", Kit.PLAIN, true, v -> { link.act(null, "act", "unlock", "out", id); });
                Kit.show(two, false);
                note(lock, Kit.RED);
            } else if (trial) {
                set(one, "画面正常，保留", Kit.HOT, true, v -> link.act(null, "act", "confirm", "out", id));
                set(two, "收回", Kit.PLAIN, true, v -> link.act(null, "act", "stop", "out", id));
                note("看车上的屏幕，不是看这张图。原车的转向灯、故障灯被挡住了就点收回。", Kit.SUB);
            } else if (on) {
                set(one, "停止", Kit.PLAIN, true, v -> link.act(null, "act", "stop", "out", id));
                Kit.show(two, false);
                note("", Kit.SUB);
            } else {
                set(one, !any ? "车机没有开放副屏" : !there ? "先选一块屏" : sure ? Theme.join("投到", Json.str(o, "name", "")) : "试投 15 秒", Kit.HOT, there && !safe, v -> project(false));
                Kit.show(two, false);
                note(safe ? "车机在安全模式，到车机“记录”页解除后才能投。" : "", Kit.RED);
            }
        }

        private void set(TextView t, String s, int kind, boolean on, View.OnClickListener go) {
            Kit.show(t, true);
            Kit.set(t, s);
            Object was = t.getTag();
            String now = kind + "" + on;
            if (!now.equals(was)) { Kit.paint(t, kind, on); t.setTag(now); }
            t.setOnClickListener(go);
        }

        private void note(String s, int color) {
            Kit.set(why, s);
            why.setTextColor(color);
            Kit.show(why, !s.isEmpty());
        }

        void project(boolean parked) {
            link.act(e -> {
                if (e instanceof CarClient.ApiError && "ask".equals(Json.str(((CarClient.ApiError) e).body, "why", "")))
                    new AlertDialog.Builder(a).setTitle("车停好、挂 P 挡了吗？").setMessage("车机读不到车速和挡位，要你来确认。第一次试投必须停着做。")
                            .setPositiveButton("已停好，试投", (d, w) -> project(true)).setNegativeButton("取消", null).show();
                else link.toast(Link.say(e));
            }, "act", "project", "out", id, "display", pick, "parked", parked);
        }

        /** 预览框跟着真实屏幕的比例走 */
        private void shape(float r) {
            if (!(r > 0) || Math.abs(r - ratio) < 0.01f) return;
            ratio = Math.max(0.8f, Math.min(6, r));
            keep.requestLayout();
        }
    }

    /** 一排能选的：仪表主题、自选背景用什么、HUD 样式、车身颜色、车衣怎么贴、导航怎么显示 */
    private final class Row {
        final String key;
        final LinearLayout in = Kit.row(a);
        private final View box;
        /** 刚在手机上选的，车机还没回话之前先按选好的显示 */
        private String drawn = "", wish;
        private long until;

        Row(String key, String title, boolean small) {
            this.key = key;
            LinearLayout all = Kit.col(a);
            all.addView(small ? Kit.text(a, title, 15, Kit.SUB, false) : Kit.title(a, title), Kit.wide(0));
            HorizontalScrollView s = new HorizontalScrollView(a);
            s.setHorizontalScrollBarEnabled(false);
            s.addView(in);
            all.addView(s, Kit.wide(small ? 6 : 10));
            looks.addView(all, Kit.wide(small ? 12 : 28));
            box = all;
            rows.add(this);
        }

        /** 有的几排只在选了“自选背景”、贴了车衣时才用得上，别的时候收起来。旧版车机应用没有这几样，也收起来 */
        void only(boolean on, List<Object> items) { Kit.show(box, on && !items.isEmpty()); }

        void update(String now, List<Object> items) {
            if (wish != null && (wish.equals(now) || SystemClock.uptimeMillis() > until)) wish = null;
            String cur = wish == null ? now : wish;
            if (drawn.equals(cur + items)) return;
            drawn = cur + items;
            in.removeAllViews();
            for (Object o : items) {
                final String id = Json.str(Json.obj(o), "id", ""), name = Json.str(Json.obj(o), "name", id);
                View v = key.equals("paint") ? dot(id, name, id.equals(cur)) : key.equals("theme") || key.equals("hud") ? card((key.equals("hud") ? "hud-" : "") + id, name, id.equals(cur)) : word(name, id.equals(cur));
                v.setOnClickListener(x -> {
                    wish = id;
                    until = SystemClock.uptimeMillis() + 4000;
                    link.act(e -> { wish = null; link.toast(Link.say(e)); a.changed(); }, "act", "web", "set", Json.map(key, id));
                    a.changed();
                });
                in.addView(v, Kit.at(Kit.WRAP, Kit.WRAP, 0, in.getChildCount() == 0 ? 0 : 8, 0, 0, 0));
            }
        }
    }

    private TextView word(String name, boolean on) {
        TextView t = Kit.text(a, name, 16, Kit.SUB, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Kit.dp(48));
        t.setPadding(Kit.dp(18), 0, Kit.dp(18), 0);
        Kit.chip(t, on);
        return t;
    }

    /** 车身颜色：一个圆点和名字。“跟车型”没有自己的颜色，画成两半 */
    private View dot(String color, String name, boolean on) {
        final int c = color.isEmpty() ? 0 : Color.parseColor(color);
        LinearLayout l = Kit.col(a);
        View v = new View(a) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            @Override protected void onDraw(Canvas g) {
                float m = getWidth() / 2f, r = m - Kit.dp(3);
                p.setStyle(Paint.Style.FILL);
                p.setColor(c == 0 ? 0xFFF1F2F3 : c);
                g.drawCircle(m, m, r, p);
                if (c == 0) { p.setColor(0xFF2B3035); g.drawArc(m - r, m - r, m + r, m + r, -45, 180, true, p); }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(Kit.dp(on ? 2.5f : 1));
                p.setColor(on ? Kit.LIVE : Kit.LINE);
                g.drawCircle(m, m, r, p);
            }
        };
        TextView t = Kit.text(a, name, 13, on ? Kit.INK : Kit.SUB, on);
        t.setGravity(Gravity.CENTER);
        l.setGravity(Gravity.CENTER_HORIZONTAL);
        l.addView(v, Kit.at(48, 48, 0, 0, 0, 0, 0));
        l.addView(t, Kit.wide(4));
        l.setMinimumWidth(Kit.dp(56));
        l.setContentDescription(name);
        l.setClickable(true);
        return l;
    }

    /** 样图和名字 */
    private View card(String pic, String name, boolean on) {
        Bitmap b = pics.get(pic);
        if (b == null) try (InputStream in = Pack.open(a, "thumb/" + pic + ".webp")) { pics.put(pic, b = BitmapFactory.decodeStream(in)); } catch (IOException e) { b = null; }
        if (b == null) return word(name, on);
        LinearLayout c = Kit.col(a);
        ImageView i = new ImageView(a);
        i.setImageBitmap(b);
        TextView t = Kit.text(a, name, 15, on ? Kit.INK : Kit.SUB, on);
        t.setGravity(Gravity.CENTER);
        c.addView(i, Kit.at(168, Math.round(168f * b.getHeight() / b.getWidth()), 0, 0, 0, 0, 0));
        c.addView(t, Kit.wide(6));
        c.setPadding(Kit.dp(4), Kit.dp(4), Kit.dp(4), Kit.dp(8));
        GradientDrawable d = Kit.box(on ? Kit.FILL : Kit.PANEL, 6);
        d.setStroke(Kit.dp(on ? 1.5f : 0), Kit.LIVE);
        c.setBackground(d);
        c.setClickable(true);
        return c;
    }

    @Override View build() {
        ScrollView s = new ScrollView(a);
        LinearLayout p = Kit.page(s);
        warn = Kit.text(a, "", 14, Kit.RED, false);
        p.addView(warn, Kit.wide(0));
        outs.put("cluster", new Out("cluster", "仪表", 1920 / 720f));
        outs.put("hud", new Out("hud", "HUD", 2f));
        p.addView(outs.get("cluster").box, Kit.wide(8));
        p.addView(outs.get("hud").box, Kit.wide(28));

        // 方向盘加热远程控制（无障碍辅助 + PRO 4194331 实车状态确认）
        LinearLayout heatHead = Kit.row(a);
        heatHead.addView(Kit.title(a, "方向盘加热"), Kit.share(0));
        heatState = Kit.text(a, "", 15, Kit.SUB, true);
        heatHead.addView(heatState);
        p.addView(heatHead, Kit.wide(26));
        heatNote = Kit.text(a, "", 13, Kit.SUB, false);
        p.addView(heatNote, Kit.wide(4));
        LinearLayout heatBtns = Kit.row(a);
        heatOnBtn = Kit.button(a, "打开加热", Kit.HOT, v -> link.act(null, "act", "steerHeat", "on", true));
        heatOffBtn = Kit.button(a, "关闭加热", Kit.PLAIN, v -> link.act(null, "act", "steerHeat", "on", false));
        heatBtns.addView(heatOnBtn, Kit.share(0));
        heatBtns.addView(heatOffBtn, Kit.share(10));
        p.addView(heatBtns, Kit.wide(8));
        heatSetBtn = Kit.button(a, "在车机打开无障碍设置", Kit.PLAIN, v -> link.act(null, "act", "steerHeatSettings"));
        p.addView(heatSetBtn, Kit.wide(8));
        LinearLayout heatTools = Kit.row(a);
        heatLearnBtn = Kit.button(a, "标定按钮", Kit.PLAIN, v -> {
            boolean learning = Json.bool(Json.obj(link.state.get("steerHeat")), "learning", false);
            link.act(null, "act", "steerHeatLearn", "on", !learning);
        });
        heatClearBtn = Kit.button(a, "清除标定", Kit.PLAIN, v -> link.act(null, "act", "steerHeatClear"));
        heatDumpBtn = Kit.button(a, "空调控件树", Kit.PLAIN, v -> link.act(null, "act", "steerHeatDump"));
        heatTools.addView(heatLearnBtn, Kit.share(0));
        heatTools.addView(heatClearBtn, Kit.share(6));
        heatTools.addView(heatDumpBtn, Kit.share(6));
        p.addView(heatTools, Kit.wide(8));

        looks = Kit.col(a);
        p.addView(looks, Kit.wide(0));
        rows.clear();
        new Row("theme", "仪表主题", false);
        new Row("meter", "动力表", true);
        new Row("photoSrc", "背景用什么", true);
        new Row("photoSkin", "表的样式", true);
        clusterEditor = ZonesEditor.forCluster(a, link);
        looks.addView(clusterEditor.root, Kit.wide(0));
        new Row("hud", "HUD 样式", false);
        hudEditor = ZonesEditor.forHud(a, link);
        looks.addView(hudEditor.root, Kit.wide(0));
        mediaPanel = new MediaPanel(a, link);
        looks.addView(mediaPanel.root, Kit.wide(0));
        new Row("paint", "车身颜色", false);
        new Row("wrapSkin", "内置车衣", true);
        wrapPanel = new WrapPanel(a, link);
        looks.addView(wrapPanel.root, Kit.wide(28));
        new Row("wrapHow", "贴法", true);
        looks.addView(Kit.title(a, "导航"), Kit.wide(28));
        new Row("clusterNav", "仪表", true);
        new Row("hudNav", "HUD", true);
        mapNote = Kit.text(a, "地图画面还没有允许，到车机「导航」页顶部点「允许地图画面」。", 14, Kit.SUB, false);
        looks.addView(mapNote, Kit.wide(8));

        old = Kit.col(a);
        p.addView(old, Kit.wide(0));
        old.addView(Kit.title(a, "主题"), Kit.wide(28));
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        themes = Kit.row(a);
        hs.addView(themes);
        old.addView(hs, Kit.wide(10));

        p.addView(Kit.title(a, "车机上的座舱工坊"), Kit.wide(28));
        p.addView(Kit.text(a, "在手机上看它的界面，点哪里就等于在车机上点哪里。", 14, Kit.SUB, false), Kit.wide(4));
        p.addView(Kit.button(a, "打开遥控", Kit.PLAIN, v -> a.startActivity(new Intent(a, RemoteActivity.class))), Kit.wide(10));
        return s;
    }

    @Override void update() {
        Map<String, Object> st = link.state;
        List<Object> f = link.list("findings");
        Kit.set(warn, f.isEmpty() ? "" : String.valueOf(f.get(0)));
        Kit.show(warn, !f.isEmpty());
        for (Object o : link.list("outs")) {
            Out x = outs.get(Json.str(Json.obj(o), "id", ""));
            if (x != null) x.update(Json.obj(o), link.list("screens"));
        }
        updateHeat(Json.obj(st.get("steerHeat")));
        Map<String, Object> l = Json.obj(st.get("looks")), web = Json.obj(st.get("web"));
        Kit.show(looks, !l.isEmpty());
        Kit.show(old, l.isEmpty());
        boolean own = Json.str(web, "theme", "").equals("photo"), worn = !Json.str(web, "wrap", "").isEmpty() || !Json.str(web, "wrapSkin", "").isEmpty();
        for (Row r : rows) {
            List<Object> items = Json.arr(l.get(r.key));
            r.update(Json.str(web, r.key, ""), items);
            r.only(r.key.startsWith("photo") ? own : !r.key.equals("wrapHow") || worn, items);
        }
        if (clusterEditor != null) clusterEditor.update(web);
        if (hudEditor != null) hudEditor.update(web);
        if (mediaPanel != null) mediaPanel.update(web, link.list("media"));
        Kit.show(wrapPanel.root, l.containsKey("wrapHow"));
        wrapPanel.update(worn);
        boolean clusterMap = Json.bool(web, "clusterCustom", false) ? ClusterZones.has(Json.str(web, "clusterZones", ""), "map") : Json.str(web, "clusterNav", "").equals("map");
        boolean hudMap = Json.bool(web, "hudCustom", false) ? HudZones.has(Json.str(web, "hudZones", ""), "map") : Json.str(web, "hudNav", "").equals("map");
        String detail = Json.str(web, "mapMessage", "");
        Kit.set(mapNote, detail.isEmpty() ? "请在车机「导航 → 允许地图画面」点系统弹窗的「立即开始」，会共享中控内容。" : detail);
        Kit.show(mapNote, (!Json.bool(web, "mapOk", false) || !detail.isEmpty()) && (clusterMap || hudMap));
        String now = Json.str(st, "theme", "");
        StringBuilder k = new StringBuilder(now);
        for (Object o : link.list("themes")) k.append('|').append(Json.str(Json.obj(o), "id", "")).append(Json.str(Json.obj(o), "name", ""));
        if (k.toString().equals(themeKey)) return;
        themeKey = k.toString();
        themes.removeAllViews();
        for (Object o : link.list("themes")) {
            final String id = Json.str(Json.obj(o), "id", "");
            TextView t = word(Json.str(Json.obj(o), "name", id), id.equals(now));
            t.setOnClickListener(v -> link.act(null, "act", "theme", "id", id));
            themes.addView(t, Kit.at(Kit.WRAP, Kit.WRAP, 0, themes.getChildCount() == 0 ? 0 : 8, 0, 0, 0));
        }
    }

    void uploadMedia(List<Uri> uris) { if (mediaPanel != null) mediaPanel.upload(uris); }

    void uploadWrap(Uri u) { view(); wrapPanel.upload(u); }

    private void updateHeat(Map<String, Object> sh) {
        if (heatState == null) return;
        Object onVal = sh.get("on");
        Boolean on = onVal instanceof Boolean ? (Boolean) onVal : null;
        boolean svc = Json.bool(sh, "service", false);
        boolean busy = Json.bool(sh, "busy", false);
        boolean learning = Json.bool(sh, "learning", false);
        boolean ok = Json.bool(sh, "ok", true);
        int learned = (int) Json.num(sh, "learned", 0);
        String msg = Json.str(sh, "msg", "");

        String stText = busy ? "切换中…" : learning ? "标定录制中…"
                : on == null ? "状态未知（需连 QNX）" : on.booleanValue() ? "已开启" : "已关闭";
        Kit.set(heatState, stText);
        heatState.setTextColor(busy || learning || Boolean.TRUE.equals(on) ? Kit.LIVE : on == null ? Kit.OFF : Kit.SUB);

        String sub = (svc ? "无障碍辅助已就绪" + (learned > 0 ? "（已标定 " + learned + " 步）" : "（自动识别）")
                : "车机未开启无障碍辅助权限（仅停车 P 挡可用）") + (msg.isEmpty() ? "" : "\n" + msg);
        Kit.set(heatNote, sub);
        heatNote.setTextColor(!ok && !msg.isEmpty() ? Kit.RED : Kit.SUB);

        Kit.paint(heatOnBtn, Boolean.TRUE.equals(on) ? Kit.PLAIN : Kit.HOT, !busy);
        Kit.paint(heatOffBtn, Boolean.TRUE.equals(on) ? Kit.HOT : Kit.PLAIN, !busy);
        Kit.show(heatSetBtn, !svc);
        Kit.set(heatLearnBtn, learning ? "取消标定" : "标定按钮");
        Kit.paint(heatLearnBtn, learning ? Kit.HOT : Kit.PLAIN, svc && !busy);
        Kit.show(heatClearBtn, learned > 0);
        Kit.paint(heatClearBtn, Kit.PLAIN, !busy);
        Kit.paint(heatDumpBtn, Kit.PLAIN, svc && !busy);
    }

    // ------------------------------------------------------------ 预览图

    @Override void show() {
        final Thread t = new Thread(this::pull, "shots");
        shots = t;
        t.setDaemon(true);
        t.start();
    }

    @Override void hide() { shots = null; if (hudEditor != null) hudEditor.lockHud(); }

    private void pull() {
        Thread me = Thread.currentThread();
        int w = Math.min(960, a.getResources().getDisplayMetrics().widthPixels);
        while (shots == me) {
            long t = System.nanoTime();
            CarClient c = link.client;
            boolean ok = false;
            if (c != null) for (final String id : new String[]{"cluster", "hud"}) {
                if (shots != me) return;
                try {
                    byte[] b = c.bytes("/api/shot?screen=" + id + "&w=" + w + "&type=jpg");
                    final Bitmap m = BitmapFactory.decodeByteArray(b, 0, b.length);
                    ok = true;
                    if (m != null) link.ui.post(() -> { if (shots == me) outs.get(id).img.setImageBitmap(m); });
                } catch (java.io.IOException | RuntimeException e) { ok = false; }
            }
            // 一秒最多两张，不和车机抢资源
            long left = (ok ? 500 : 1500) - (System.nanoTime() - t) / 1000000;
            try { Thread.sleep(Math.max(80, left)); } catch (InterruptedException e) { return; }
        }
    }
}
