package com.cockpitlab.phone;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Build;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import com.cockpitlab.core.cam.CamWire;
import com.cockpitlab.core.cam.Eyes;
import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.net.CarClient;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Map;

/** 一路摄像头的画面：自己连车机、解码、断了重连。停住的画面会骗人，所以一断就盖上，写明原因。 */
final class CamView extends FrameLayout implements TextureView.SurfaceTextureListener {
    /** 多久没有新画面就算停了 */
    private static final long STILL = 2500;

    private final Link link;
    private final TextureView video;
    private final ImageView stills;
    private final TextView note;
    private final int wide;
    private String cam = "", shape = "";
    private float aspect = 4 / 3f;
    private volatile Thread puller;
    /** 上一个收画面的线程。它放开画布以后，新的才能接上 */
    private Thread before;
    private volatile CarClient.Stream stream;
    private volatile Surface surface;
    private volatile long seen;
    private boolean on;

    /** wide 是要多宽的画面 */
    CamView(Context c, Link link, int wide) {
        super(c);
        this.link = link;
        this.wide = wide;
        setBackgroundColor(0xFF000000);
        video = new TextureView(c);
        video.setSurfaceTextureListener(this);
        stills = new ImageView(c);
        stills.setScaleType(ImageView.ScaleType.FIT_CENTER);
        note = Kit.text(c, "正在打开…", 14, Kit.SUB, false);
        note.setGravity(Gravity.CENTER);
        note.setPadding(Kit.dp(12), 0, Kit.dp(12), 0);
        note.setBackgroundColor(0xFF000000);
        addView(video, new LayoutParams(Kit.FULL, Kit.FULL, Gravity.CENTER));
        addView(stills, new LayoutParams(Kit.FULL, Kit.FULL, Gravity.CENTER));
        addView(note, new LayoutParams(Kit.FULL, Kit.FULL));
    }

    /** 看哪一路。m 是车机报来的那一条 */
    void of(Map<String, Object> m) {
        double w = Json.num(m, "w", 4), h = Json.num(m, "h", 3);
        Eyes.Look k = Eyes.Look.of(Json.obj(m.get("look")));
        float a = w > 0 && h > 0 ? (float) (k.lies() ? h / w : w / h) : 4 / 3f;
        if (a != aspect) { aspect = a; requestLayout(); }
        String id = Json.str(m, "id", ""), now = id + Json.write(k.map());
        if (now.equals(shape)) return;
        // 换了一路，或者转了方向：车机要重新开始送
        cam = id;
        shape = now;
        if (on) { stop(); start(); }
    }

    /** 画面按原来的比例放在中间，四周留黑 */
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        int w = r - l, h = b - t, vw = Math.min(w, Math.round(h * aspect)), vh = Math.min(h, Math.round(w / aspect));
        video.layout((w - vw) / 2, (h - vh) / 2, (w + vw) / 2, (h + vh) / 2);
    }

    void start() {
        on = true;
        if (puller != null || cam.isEmpty()) return;
        tell("正在打开…");
        seen = 0;
        final Thread old = before;
        Thread t = new Thread(() -> {
            try { if (old != null) old.join(3000); } catch (InterruptedException e) { return; }
            pull();
        }, "cam-" + cam);
        puller = before = t;
        t.setDaemon(true);
        t.start();
        removeCallbacks(still);
        postDelayed(still, 1000);
    }

    void stop() {
        on = false;
        puller = null;
        removeCallbacks(still);
        final CarClient.Stream s = stream;
        stream = null;
        // 断开要和车机说一声，不能在界面线程上
        if (s != null) link.io.execute(s::close);
    }

    private final Runnable still = new Runnable() {
        @Override public void run() {
            if (!on) return;
            if (seen != 0 && System.nanoTime() / 1000000 - seen > STILL) { seen = 0; tell("画面停了，在等…"); }
            postDelayed(this, 500);
        }
    };

    private void tell(final String s) {
        post(() -> { Kit.set(note, s); Kit.show(note, !s.isEmpty()); });
    }

    private void fresh() {
        boolean first = seen == 0;
        seen = System.nanoTime() / 1000000;
        if (first) tell("");
    }

    // ------------------------------------------------------------ 收画面，在自己的线程上

    private void pull() {
        final Thread me = Thread.currentThread();
        final String id = cam;
        int wait = 1500;
        while (puller == me) {
            String why = "画面断了，正在重连…";
            CarClient c = link.client;
            Decoder d = null;
            try {
                if (c == null) throw new IOException("没有连上车机");
                CarClient.Stream s = c.open("/api/cam?id=" + CarClient.enc(id) + "&w=" + wide, 6000);
                stream = s;
                if (puller != me) { s.close(); return; }
                for (CamWire.Frame f; puller == me && (f = CamWire.read(s.in)) != null; ) {
                    if (f.kind == 'E') { why = f.text(); break; }
                    if (f.kind == 'N') continue;
                    wait = 1500;
                    if (f.kind == 'J') { picture(f.data); continue; }
                    if (f.kind == 'C') { if (d != null) d.close(); d = new Decoder(f.data); continue; }
                    if (d != null && !d.feed(f)) { d.close(); d = null; throw new IOException("手机解不开这路画面"); }
                }
            } catch (IOException | RuntimeException e) { if (puller == me) why = Link.say(e); }
            finally {
                if (d != null) d.close();
                CarClient.Stream s = stream;
                if (s != null && puller == me) s.close();
            }
            if (puller != me) return;
            seen = 0;
            tell(why);
            // 一直不行就慢慢来，别老去敲车机
            try { Thread.sleep(wait); } catch (InterruptedException e) { return; }
            wait = Math.min(8000, wait * 2);
        }
    }

    private void picture(byte[] b) {
        final Bitmap m = BitmapFactory.decodeByteArray(b, 0, b.length);
        if (m == null) return;
        post(() -> { stills.setImageBitmap(m); });
        fresh();
    }

    private final class Decoder {
        private final MediaCodec mc;
        private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
        private Surface to;
        /** 等到一张完整的才开始，不然是一片花 */
        private boolean going;

        Decoder(byte[] head) throws IOException {
            for (int i = 0; surface == null && i < 40; i++) try { Thread.sleep(50); } catch (InterruptedException e) { throw new IOException("已停止"); }
            to = surface;
            if (to == null) throw new IOException("画面还没准备好");
            MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, wide, Math.max(16, Math.round(wide / aspect)));
            f.setByteBuffer("csd-0", ByteBuffer.wrap(head));
            f.setInteger(MediaFormat.KEY_PRIORITY, 0);
            if (Build.VERSION.SDK_INT >= 30) f.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
            mc = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            try { mc.configure(f, to, null, 0); mc.start(); }
            catch (RuntimeException e) { mc.release(); throw new IOException("手机解不开这路画面"); }
            post(() -> stills.setImageDrawable(null));
        }

        /** 返回 false 表示解码器不行了 */
        boolean feed(CamWire.Frame f) {
            if (f.kind == 'K') going = true;
            if (!going) return true;
            try {
                int i = mc.dequeueInputBuffer(20000);
                // 来不及就丢，等下一张完整的
                if (i < 0) going = false;
                else {
                    ByteBuffer b = mc.getInputBuffer(i);
                    if (b.capacity() < f.data.length) { mc.queueInputBuffer(i, 0, 0, 0, 0); going = false; }
                    else { b.clear(); b.put(f.data); mc.queueInputBuffer(i, 0, f.data.length, f.us, 0); }
                }
                show(4000);
                return true;
            } catch (IllegalStateException e) { return false; }
        }

        /** 解出来的马上放，积了几张就只放最新的 */
        private void show(long wait) {
            int last = -1;
            for (int i; (i = mc.dequeueOutputBuffer(info, last < 0 ? wait : 0)) != MediaCodec.INFO_TRY_AGAIN_LATER; ) {
                if (i < 0) continue;
                if (last >= 0) mc.releaseOutputBuffer(last, false);
                last = i;
            }
            if (last < 0) return;
            mc.releaseOutputBuffer(last, true);
            fresh();
        }

        void close() {
            try { mc.stop(); } catch (IllegalStateException e) { /* 已经坏了 */ }
            mc.release();
        }
    }

    // ------------------------------------------------------------ 画布

    @Override public void onSurfaceTextureAvailable(SurfaceTexture t, int w, int h) { surface = new Surface(t); }
    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture t, int w, int h) { }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture t) { }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture t) {
        Surface s = surface;
        surface = null;
        // 解码器还写着的话，它自己会发现画布没了
        if (s != null) s.release();
        return true;
    }

    @Override public void setVisibility(int v) { super.setVisibility(v); if (v != View.VISIBLE) stop(); }
}
