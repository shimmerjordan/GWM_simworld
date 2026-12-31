package com.cockpitlab.phone;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.cockpitlab.core.json.Json;
import com.cockpitlab.droid.Pack;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Map;

/** 使用说明、交流群、支持作者、致谢、免费说明。内容和车机上的“关于”页是同一份：web/about/about.json */
final class InfoPage extends Page {
    private static Map<String, Object> about;
    private final String kind, title;
    private LinearLayout p;

    InfoPage(MainActivity a, String kind, String title) {
        super(a);
        this.kind = kind;
        this.title = title;
    }

    @Override String title() { return title; }
    @Override boolean needsCar() { return false; }
    @Override void update() { }

    static Map<String, Object> about(Context c) {
        if (about == null) try (InputStream in = Pack.open(c, "about/about.json")) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            Transfers.pipe(in, o);
            about = Json.parseObj(o.toString("UTF-8"));
        } catch (IOException | Json.ParseError e) { about = Json.map(); }
        return about;
    }

    static String word(Context c, String k) { return Json.str(about(c), k, ""); }

    private void para(String s, int color, float top) { p.addView(Kit.text(a, s, 16, color, false), Kit.wide(top)); }

    private void open(String url) {
        try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); }
        catch (ActivityNotFoundException e) { link.toast("手机上没有浏览器"); }
    }

    private static String site(String url) { return url.replaceFirst("^https?://(www\\.)?", "").replaceFirst("/$", ""); }

    @Override View build() {
        ScrollView s = new ScrollView(a);
        p = Kit.page(s);
        Map<String, Object> m = about(a);
        if (kind.equals("guide")) guide(Json.arr(m.get("guide")));
        else if (kind.equals("works")) works(Json.arr(m.get("works")));
        else if (kind.equals("free")) {
            para(word(a, "notice"), Kit.INK, 8);
            para(word(a, "disclaim"), Kit.SUB, 14);
            para(word(a, "invite"), Kit.SUB, 14);
            p.addView(Kit.button(a, "看源码", Kit.PLAIN, v -> open(word(a, "repo"))), Kit.wide(24));
        } else {
            code(Json.obj(m.get(kind)), 0);
            if (kind.equals("group")) code(Json.obj(m.get("issues")), 36);
        }
        return s;
    }

    private void guide(List<Object> l) {
        for (Object o : l) {
            Map<String, Object> g = Json.obj(o);
            p.addView(Kit.title(a, Json.str(g, "t", "")), Kit.wide(p.getChildCount() == 0 ? 6 : 26));
            for (Object x : Json.arr(g.get("p"))) para(String.valueOf(x), 0xFFCFD4D8, 6);
        }
    }

    private void works(List<Object> l) {
        for (Object o : l) {
            List<Object> w = Json.arr(o);
            final String url = String.valueOf(w.get(2));
            work(String.valueOf(w.get(0)), String.valueOf(w.get(1)), url);
        }
        work("作者", word(a, "author"), word(a, "repo"));
    }

    private void work(String name, String what, final String url) {
        LinearLayout c = Kit.col(a);
        c.setPadding(0, Kit.dp(12), 0, Kit.dp(12));
        c.addView(Kit.text(a, name, 16, Kit.INK, true));
        c.addView(Kit.text(a, what, 14, Kit.SUB, false), Kit.wide(2));
        if (!url.isEmpty()) {
            c.addView(Kit.oneLine(Kit.text(a, site(url), 13, Kit.LIVE, false)), Kit.wide(2));
            c.setBackground(Kit.press(Kit.BG, 0));
            c.setOnClickListener(v -> open(url));
        }
        p.addView(c, Kit.wide(0));
        p.addView(Kit.line(a));
    }

    /** 一张二维码。手机扫不了自己的屏幕，所以能直接打开，或者存到相册再扫 */
    private void code(Map<String, Object> q, float top) {
        final String url = Json.str(q, "link", ""), name = Json.str(q, "title", "");
        Bitmap b = null;
        try (InputStream in = Pack.open(a, "about/" + Json.str(q, "img", ""))) { b = BitmapFactory.decodeStream(in); } catch (IOException e) { /* 少一张图，下面的按钮照样能用 */ }
        final Bitmap pic = b;
        ImageView i = new ImageView(a);
        i.setImageBitmap(b);
        i.setContentDescription(name + "二维码");
        i.setBackground(Kit.box(0xFFFFFFFF, 10));
        i.setPadding(Kit.dp(8), Kit.dp(8), Kit.dp(8), Kit.dp(8));
        LinearLayout.LayoutParams l = Kit.at(248, 248, 0, 0, top + 14, 0, 0);
        l.gravity = Gravity.CENTER_HORIZONTAL;
        p.addView(i, l);
        TextView t = Kit.title(a, name), s = Kit.text(a, Json.str(q, "text", ""), 15, Kit.SUB, false);
        t.setGravity(Gravity.CENTER);
        s.setGravity(Gravity.CENTER);
        p.addView(t, Kit.wide(14));
        p.addView(s, Kit.wide(2));
        LinearLayout r = Kit.row(a);
        r.addView(Kit.button(a, "保存到相册", Kit.PLAIN, v -> save(pic, name)), Kit.share(0));
        if (!url.isEmpty()) r.addView(Kit.button(a, "直接打开", Kit.MAIN, v -> open(url)), Kit.share(10));
        p.addView(r, Kit.wide(14));
        if (url.isEmpty()) {
            TextView h = Kit.text(a, "存好以后，在微信“扫一扫”里点“相册”，选这张图。", 14, Kit.SUB, false);
            h.setGravity(Gravity.CENTER);
            p.addView(h, Kit.wide(12));
        }
    }

    private void save(final Bitmap b, final String name) {
        if (b == null) return;
        if (!a.askStorage()) { link.toast("允许存储以后，再点一次"); return; }
        link.io.execute(() -> {
            String s = "已存到相册";
            try { App.of(a).transfers.album(b, "座舱工坊_" + name + ".png"); } catch (IOException | RuntimeException e) { s = "没有存成：" + Link.say(e); }
            final String t = s;
            link.ui.post(() -> link.toast(t));
        });
    }
}
