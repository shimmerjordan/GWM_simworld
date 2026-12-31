package com.cockpitlab.phone;

import android.graphics.Bitmap;
import android.net.Uri;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.net.CarClient;
import com.cockpitlab.droid.Pics;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Map;

/** 车衣：手机里选一张图片，贴到车机的三维车上。 */
final class WrapPanel {
    /** 车机上只画得出这么细，再大只是传得慢 */
    private static final int SIDE = 2048;

    private final MainActivity a;
    private final Link link;
    final LinearLayout root;
    private final TextView state, pick, drop;
    private boolean busy;

    WrapPanel(MainActivity a, Link link) {
        this.a = a;
        this.link = link;
        root = Kit.col(a);
        LinearLayout h = Kit.row(a), b = Kit.row(a);
        h.addView(Kit.title(a, "车衣"), Kit.share(0));
        h.addView(state = Kit.text(a, "", 15, Kit.SUB, true));
        root.addView(h, Kit.wide(0));
        root.addView(Kit.text(a, "选一张图片，贴到三维车上。透明的地方露出车身颜色。大小和位置在车机的“车辆”页调。", 14, Kit.SUB, false), Kit.wide(4));
        pick = Kit.button(a, "", Kit.HOT, v -> a.pickWrap());
        drop = Kit.button(a, "揭掉", Kit.PLAIN, v -> link.act(null, "act", "web", "set", Json.map("wrap", "")));
        b.addView(pick, Kit.share(0));
        b.addView(drop, Kit.share(10));
        root.addView(b, Kit.wide(10));
    }

    void update(boolean on) {
        Kit.set(state, on ? "已贴上" : "没有贴");
        if (!busy) Kit.set(pick, on ? "换一张图片" : "从手机选图片");
        Kit.paint(pick, on ? Kit.PLAIN : Kit.HOT, !busy);
        Kit.paint(drop, Kit.PLAIN, !busy);
        Kit.show(drop, on);
    }

    void upload(final Uri u) {
        if (busy) return;
        final CarClient c = link.client;
        if (c == null) { link.toast("还没有连上车机，连上后再选一次"); return; }
        busy = true;
        Kit.set(pick, "正在处理图片…");
        a.changed();
        Thread t = new Thread(() -> {
            String bad = null;
            try { send(c, u); }
            catch (IOException | RuntimeException e) { bad = Link.say(e); }
            final String why = bad;
            link.ui.post(() -> {
                busy = false;
                link.toast(why == null ? "车衣贴好了" : why);
                link.poke();
                a.changed();
            });
        }, "wrap-up");
        t.setDaemon(true);
        t.start();
    }

    private void send(CarClient c, Uri u) throws IOException {
        Bitmap b = Pics.open(a.getContentResolver(), u, SIDE, SIDE);
        final ByteArrayOutputStream o = new ByteArrayOutputStream(1 << 20);
        // WebP 带得了透明，又比 PNG 小得多
        b.compress(Bitmap.CompressFormat.WEBP, 90, o);
        b.recycle();
        final byte[] d = o.toByteArray();
        c.upload("wrap", "wrap.webp", new CarClient.Source() {
            @Override public String name() { return "wrap.webp"; }
            @Override public long size() { return d.length; }
            @Override public InputStream open() { return new ByteArrayInputStream(d); }
        }, true, new CarClient.Progress() {
            private int was = -1;
            @Override public void at(long done, long total) {
                final int p = (int) (done * 100 / Math.max(1, total));
                if (p == was) return;
                was = p;
                link.ui.post(() -> { if (busy) Kit.set(pick, "正在传 " + p + "%"); });
            }
            @Override public boolean cancelled() { return false; }
        });
    }
}
