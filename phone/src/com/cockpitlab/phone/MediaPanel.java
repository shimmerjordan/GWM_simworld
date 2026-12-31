package com.cockpitlab.phone;

import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.net.CarClient;
import com.cockpitlab.core.theme.MediaBox;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 手机端轮播媒体管理卡片：上传图片（缩到 1920×1080 以内）与短视频（MP4/WebM），
 * 调整轮播间隔、填充方式与播放顺序，实时同步车机仪表与 HUD。
 */
final class MediaPanel {
    private static final int MAX_W = 1920, MAX_H = 1080;
    private static final int[] SECS = {5, 8, 15, 30};

    private final MainActivity a;
    private final Link link;
    final LinearLayout root;
    private final TextView countView, tipView, uploadBtn;
    private final LinearLayout secRow, fitRow, listBox;
    private final TextView[] secBtns = new TextView[SECS.length];
    private final TextView fitCover, fitContain;
    private String listKey = "";
    private volatile boolean uploading;

    MediaPanel(MainActivity a, Link link) {
        this.a = a;
        this.link = link;
        root = Kit.col(a);

        LinearLayout head = Kit.row(a);
        head.addView(Kit.title(a, "轮播图片与短视频"), Kit.share(0));
        countView = Kit.text(a, "", 14, Kit.SUB, true);
        head.addView(countView);
        root.addView(head, Kit.wide(26));

        tipView = Kit.text(a, "主题选“自选背景”，或自定义区域里选“图片/视频”，就会轮流放。图片会缩到 1920×1080 以内；视频用 MP4，30 MB 以内。", 13, Kit.SUB, false);
        root.addView(tipView, Kit.wide(4));

        uploadBtn = Kit.button(a, "+ 从手机上传图片或短视频", Kit.HOT, v -> {
            if (!uploading) a.pickMedia();
        });
        root.addView(uploadBtn, Kit.wide(10));

        secRow = Kit.row(a);
        for (int i = 0; i < SECS.length; i++) {
            final int s = SECS[i];
            secBtns[i] = chip(s + " 秒", false);
            secBtns[i].setOnClickListener(v -> link.act(null, "act", "web", "set", Json.map("mediaSec", s)));
            secRow.addView(secBtns[i], Kit.share(i == 0 ? 0 : 6));
        }
        root.addView(secRow, Kit.wide(8));

        fitRow = Kit.row(a);
        fitCover = chip("铺满裁切", true);
        fitCover.setOnClickListener(v -> link.act(null, "act", "web", "set", Json.map("mediaFit", "cover")));
        fitContain = chip("完整居中", false);
        fitContain.setOnClickListener(v -> link.act(null, "act", "web", "set", Json.map("mediaFit", "contain")));
        fitRow.addView(fitCover, Kit.share(0));
        fitRow.addView(fitContain, Kit.share(6));
        root.addView(fitRow, Kit.wide(8));

        listBox = Kit.col(a);
        root.addView(listBox, Kit.wide(8));
    }

    void update(Map<String, Object> web, List<Object> media) {
        int sec = (int) Math.round(Json.num(web, "mediaSec", 8));
        String fit = Json.str(web, "mediaFit", "cover");
        Kit.set(countView, media.size() + " / " + MediaBox.MAX_ITEMS);
        for (int i = 0; i < SECS.length; i++) Kit.chip(secBtns[i], sec == SECS[i]);
        Kit.chip(fitCover, !"contain".equals(fit));
        Kit.chip(fitContain, "contain".equals(fit));
        Kit.paint(uploadBtn, Kit.HOT, !uploading && media.size() < MediaBox.MAX_ITEMS);

        StringBuilder k = new StringBuilder();
        for (Object o : media) {
            Map<String, Object> m = Json.obj(o);
            k.append(Json.str(m, "name", "")).append('|').append(Json.str(m, "kind", "")).append('|').append((long) Json.num(m, "size", 0)).append(';');
        }
        String ks = k.toString();
        if (ks.equals(listKey)) return;
        listKey = ks;

        listBox.removeAllViews();
        if (media.isEmpty()) {
            listBox.addView(Kit.text(a, "还没有上传轮播图片或短视频。", 14, Kit.SUB, false), Kit.wide(4));
            return;
        }
        for (int i = 0; i < media.size(); i++) {
            final int idx = i;
            Map<String, Object> m = Json.obj(media.get(i));
            final String name = Json.str(m, "name", "");
            boolean vid = "vid".equals(Json.str(m, "kind", ""));
            long size = (long) Json.num(m, "size", 0);

            LinearLayout row = Kit.row(a);
            row.setPadding(Kit.dp(10), Kit.dp(8), Kit.dp(10), Kit.dp(8));
            row.setBackground(Kit.box(Kit.PANEL, 8));

            TextView badge = Kit.text(a, vid ? "视频" : "图片", 12, vid ? Kit.LIVE : Kit.GOOD, true);
            badge.setGravity(Gravity.CENTER);
            badge.setPadding(Kit.dp(8), Kit.dp(4), Kit.dp(8), Kit.dp(4));
            badge.setBackground(Kit.box(Kit.FILL, 6));
            row.addView(badge, Kit.at(Kit.WRAP, Kit.WRAP, 0, 0, 0, 10, 0));

            LinearLayout meta = Kit.col(a);
            meta.addView(Kit.oneLine(Kit.text(a, name, 14, Kit.INK, true)));
            meta.addView(Kit.text(a, Kit.size(size), 12, Kit.SUB, false));
            row.addView(meta, Kit.share(0));

            if (idx > 0) {
                TextView up = miniBtn("↑", v -> link.act(null, "act", "mediaMove", "name", name, "dir", -1));
                row.addView(up, Kit.at(Kit.WRAP, Kit.WRAP, 0, 6, 0, 0, 0));
            }
            if (idx < media.size() - 1) {
                TextView dn = miniBtn("↓", v -> link.act(null, "act", "mediaMove", "name", name, "dir", 1));
                row.addView(dn, Kit.at(Kit.WRAP, Kit.WRAP, 0, 6, 0, 0, 0));
            }
            TextView del = miniBtn("删", v -> new AlertDialog.Builder(a).setTitle("删除轮播文件？").setMessage(name)
                    .setPositiveButton("删除", (d, w) -> link.act(null, "act", "mediaDrop", "name", name))
                    .setNegativeButton("取消", null).show());
            del.setTextColor(Kit.RED);
            row.addView(del, Kit.at(Kit.WRAP, Kit.WRAP, 0, 6, 0, 0, 0));

            listBox.addView(row, Kit.wide(i == 0 ? 0 : 6));
        }
    }

    /** 后台线程逐个压缩静态图或直传短视频到车机 root="media" */
    void upload(final List<Uri> uris) {
        if (uris == null || uris.isEmpty() || uploading) return;
        final CarClient cli = link.client;
        if (cli == null) { link.toast("还没有连上车机"); return; }
        uploading = true;
        Kit.set(uploadBtn, "正在准备上传…");
        Kit.paint(uploadBtn, Kit.PLAIN, false);
        Thread t = new Thread(() -> {
            int ok = 0;
            String lastErr = null;
            for (int i = 0; i < uris.size(); i++) {
                final int idx = i + 1, totalN = uris.size();
                try {
                    uploadOne(cli, uris.get(i), idx, totalN);
                    ok++;
                } catch (Exception e) {
                    lastErr = e.getMessage() == null ? "上传失败" : e.getMessage();
                }
            }
            final int okCount = ok;
            final String err = lastErr;
            link.ui.post(() -> {
                uploading = false;
                Kit.set(uploadBtn, "+ 从手机上传图片或短视频");
                if (okCount > 0) link.toast("已上传 " + okCount + " 个轮播文件" + (err != null ? "（部分失败：" + err + "）" : ""));
                else if (err != null) link.toast(err);
                link.poke();
                a.changed();
            });
        }, "media-up");
        t.setDaemon(true);
        t.start();
    }

    private void uploadOne(CarClient cli, final Uri u, final int idx, final int totalN) throws Exception {
        final ContentResolver cr = a.getContentResolver();
        String rawName = displayName(cr, u);
        String mime = cr.getType(u);
        String ext = MediaBox.extOf(rawName);
        if (!MediaBox.okName("a." + ext) && mime != null) {
            if (mime.contains("mp4")) ext = "mp4";
            else if (mime.contains("webm")) ext = "webm";
            else if (mime.contains("gif")) ext = "gif";
            else if (mime.contains("png")) ext = "png";
            else if (mime.contains("webp")) ext = "webp";
            else if (mime.contains("jpeg") || mime.contains("jpg")) ext = "jpg";
        }
        if (!MediaBox.okName("a." + ext)) throw new IOException("不支持的文件类型：" + rawName);
        boolean staticImg = ext.equals("jpg") || ext.equals("jpeg") || ext.equals("png") || ext.equals("webp");
        File tmp = null;
        try {
            final CarClient.Source src;
            final String uploadName;
            if (staticImg) {
                tmp = File.createTempFile("media_", ".tmp", a.getCacheDir());
                boolean png = downscaleImage(cr, u, tmp, ext.equals("png") || ext.equals("webp"));
                uploadName = safeName(rawName, png ? "png" : "jpg");
                final File f = tmp;
                src = new CarClient.Source() {
                    @Override public String name() { return uploadName; }
                    @Override public long size() { return f.length(); }
                    @Override public InputStream open() throws IOException { return new FileInputStream(f); }
                };
            } else {
                long sz = sizeOf(cr, u);
                if (sz > MediaBox.MAX_BYTES) throw new IOException(rawName + " 超过 30 MB 上限");
                if (sz <= 0) {
                    tmp = File.createTempFile("media_v_", ".tmp", a.getCacheDir());
                    long copied = 0;
                    try (InputStream in = cr.openInputStream(u); FileOutputStream out = new FileOutputStream(tmp)) {
                        if (in == null) throw new IOException("打不开 " + rawName);
                        byte[] buf = new byte[65536];
                        for (int n; (n = in.read(buf)) > 0; ) {
                            copied += n;
                            if (copied > MediaBox.MAX_BYTES) throw new IOException(rawName + " 超过 30 MB 上限");
                            out.write(buf, 0, n);
                        }
                    }
                    uploadName = safeName(rawName, ext);
                    final File f = tmp;
                    src = new CarClient.Source() {
                        @Override public String name() { return uploadName; }
                        @Override public long size() { return f.length(); }
                        @Override public InputStream open() throws IOException { return new FileInputStream(f); }
                    };
                } else {
                    uploadName = safeName(rawName, ext);
                    final long finalSz = sz;
                    src = new CarClient.Source() {
                        @Override public String name() { return uploadName; }
                        @Override public long size() { return finalSz; }
                        @Override public InputStream open() throws IOException {
                            InputStream in = cr.openInputStream(u);
                            if (in == null) throw new IOException("打不开 " + rawName);
                            return in;
                        }
                    };
                }
            }
            cli.upload("media", uploadName, src, true, new CarClient.Progress() {
                private int lastPct = -1;
                @Override public void at(long done, long total) {
                    int pct = total <= 0 ? 0 : (int) Math.min(100, done * 100 / total);
                    if (pct != lastPct && (pct == 100 || pct - lastPct >= 5)) {
                        lastPct = pct;
                        link.ui.post(() -> Kit.set(uploadBtn, "正在上传 (" + idx + "/" + totalN + ") " + pct + "%…"));
                    }
                }
                @Override public boolean cancelled() { return false; }
            });
        } finally {
            if (tmp != null) tmp.delete();
        }
    }

    /** 手机照片像素很高，先缩到 1920×1080 以内再发给车机；有透明通道才存 PNG，否则存 JPEG 86 */
    private static boolean downscaleImage(ContentResolver cr, Uri u, File dst, boolean preferAlpha) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = cr.openInputStream(u)) {
            if (in == null) throw new IOException("图片打不开");
            BitmapFactory.decodeStream(in, null, o);
        }
        if (o.outWidth < 1 || o.outHeight < 1) throw new IOException("图片损坏或不支持");
        o.inJustDecodeBounds = false;
        o.inSampleSize = 1;
        while (o.outWidth / o.inSampleSize > MAX_W * 2 || o.outHeight / o.inSampleSize > MAX_H * 2) o.inSampleSize *= 2;
        Bitmap b;
        try (InputStream in = cr.openInputStream(u)) {
            if (in == null) throw new IOException("图片打不开");
            b = BitmapFactory.decodeStream(in, null, o);
        }
        if (b == null) throw new IOException("图片解码失败");
        float k = Math.min(1f, Math.min(MAX_W / (float) b.getWidth(), MAX_H / (float) b.getHeight()));
        Bitmap out = b;
        if (k < 0.99f) {
            out = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true);
            b.recycle();
        }
        boolean png = preferAlpha && out.hasAlpha();
        try (FileOutputStream fos = new FileOutputStream(dst)) {
            out.compress(png ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, 86, fos);
        } finally { out.recycle(); }
        return png;
    }

    private static String safeName(String raw, String ext) {
        String stem = raw == null ? "" : raw;
        int slash = Math.max(stem.lastIndexOf('/'), stem.lastIndexOf('\\'));
        if (slash >= 0) stem = stem.substring(slash + 1);
        int dot = stem.lastIndexOf('.');
        if (dot > 0) stem = stem.substring(0, dot);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < stem.length() && b.length() < 28; i++) {
            char c = stem.charAt(i);
            if (c >= 32 && c != '/' && c != '\\' && c != '?' && c != '#' && c != '%' && c != '"' && c != '\''
                    && c != '<' && c != '>' && c != '*' && c != ':' && c != '|' && c != '.') b.append(c);
            else if (b.length() > 0 && b.charAt(b.length() - 1) != '_') b.append('_');
        }
        String base = b.toString().trim();
        if (base.isEmpty()) base = "m";
        return base + "_" + Long.toString(System.currentTimeMillis() % 100000L, 36) + "." + ext.toLowerCase(Locale.ROOT);
    }

    private static String displayName(ContentResolver cr, Uri u) {
        try (Cursor cur = cr.query(u, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cur != null && cur.moveToFirst()) { String n = cur.getString(0); if (n != null && !n.isEmpty()) return n; }
        } catch (RuntimeException ignore) { }
        String seg = u.getLastPathSegment();
        return seg == null ? "media.jpg" : seg;
    }

    private static long sizeOf(ContentResolver cr, Uri u) {
        try (Cursor cur = cr.query(u, new String[]{OpenableColumns.SIZE}, null, null, null)) {
            if (cur != null && cur.moveToFirst() && !cur.isNull(0)) return cur.getLong(0);
        } catch (RuntimeException ignore) { }
        try (AssetFileDescriptor fd = cr.openAssetFileDescriptor(u, "r")) {
            if (fd != null && fd.getLength() > 0) return fd.getLength();
        } catch (IOException | RuntimeException ignore) { }
        return -1;
    }

    private TextView chip(String text, boolean on) {
        TextView t = Kit.text(a, text, 14, Kit.SUB, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Kit.dp(40));
        t.setPadding(Kit.dp(10), Kit.dp(4), Kit.dp(10), Kit.dp(4));
        Kit.chip(t, on);
        return t;
    }

    private TextView miniBtn(String text, android.view.View.OnClickListener go) {
        TextView t = Kit.text(a, text, 14, Kit.INK, true);
        t.setGravity(Gravity.CENTER);
        t.setMinWidth(Kit.dp(36));
        t.setMinHeight(Kit.dp(36));
        t.setPadding(Kit.dp(8), 0, Kit.dp(8), 0);
        t.setBackground(Kit.box(Kit.FILL, 6));
        t.setOnClickListener(go);
        return t;
    }
}
