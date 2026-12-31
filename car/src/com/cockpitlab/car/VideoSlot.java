package com.cockpitlab.car;

import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.SystemClock;
import android.view.Surface;
import android.view.TextureView;
import android.widget.FrameLayout;

import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.theme.MediaBox;

import java.io.File;
import java.io.IOException;
import java.util.Map;

/** 副屏各一个静音播放器。只打开自有轮播目录的本地文件。 */
final class VideoSlot implements TextureView.SurfaceTextureListener {
    interface Events { void end(int seq, String error); }

    private final FrameLayout root;
    private final File dir;
    private final Events events;
    private final int width;
    private ZoneLayer layer;
    private TextureView view;
    private File file;
    private MediaPlayer player;
    private Surface surface;
    private int seq;
    private boolean loop, contain;
    private static final long STALL_MS = 10000;
    private long lastFrame;
    private final Runnable timeout = new Runnable() {
        @Override public void run() {
            if (view == null) return;
            long idle = SystemClock.uptimeMillis() - lastFrame;
            if (lastFrame == 0) finish("视频起播超时");
            else if (idle >= STALL_MS) finish("视频画面停止刷新");
            else root.postDelayed(this, STALL_MS - idle);
        }
    };

    VideoSlot(FrameLayout root, int width, Events events) {
        this.root = root;
        this.width = width;
        this.events = events;
        dir = new File(root.getContext().getFilesDir(), "cockpit/garage/media");
    }

    void show(String json) {
        close();
        if (json == null || json.isEmpty()) return;
        try {
            Map<String, Object> args = Json.obj(Json.parse(json));
            seq = (int) Json.num(args, "seq", 0);
            String name = Json.str(args, "name", "");
            if (!MediaBox.okName(name) || !MediaBox.mimeOf(name).startsWith("video/")) {
                finish("轮播文件格式不支持"); return;
            }
            file = new File(dir, name);
            if (!dir.getCanonicalFile().equals(file.getCanonicalFile().getParentFile()) || !file.isFile()) {
                finish("找不到本地短视频"); return;
            }
            loop = Json.bool(args, "loop", false);
            contain = Json.bool(args, "contain", false);
            float k = root.getWidth() / (float) width;
            int w = Math.round((float) Json.num(args, "w", 0) * k);
            int h = Math.round((float) Json.num(args, "h", 0) * k);
            if (w < 1 || h < 1 || w > root.getWidth() * 3 || h > root.getHeight() * 3) {
                finish("视频区域尺寸无效"); return;
            }
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h);
            lp.leftMargin = Math.round((float) Json.num(args, "x", 0) * k);
            lp.topMargin = Math.round((float) Json.num(args, "y", 0) * k);
            layer = new ZoneLayer(root.getContext(), (float) Json.num(args, "opacity", 100), (float) Json.num(args, "feather", 0));
            view = new TextureView(root.getContext());
            view.setOpaque(false);
            view.setSurfaceTextureListener(this);
            layer.addView(view, new FrameLayout.LayoutParams(-1, -1));
            lastFrame = 0;
            root.postDelayed(timeout, STALL_MS);
            root.addView(layer, 0, lp);
        } catch (IOException | RuntimeException e) { finish("视频初始化失败 " + e.getClass().getSimpleName()); }
    }

    @Override public void onSurfaceTextureAvailable(SurfaceTexture tex, int w, int h) {
        if (view == null) return;
        try {
            final MediaPlayer p = player = new MediaPlayer();
            surface = new Surface(tex);
            p.setSurface(surface);
            p.setVolume(0, 0);
            p.setDataSource(file.getPath());
            p.setLooping(loop);
            p.setOnPreparedListener(m -> {
                if (m != player) return;
                try { fit(m.getVideoWidth(), m.getVideoHeight()); m.start(); }
                catch (RuntimeException e) { finish("视频无法开始播放"); }
            });
            p.setOnVideoSizeChangedListener((m, vw, vh) -> { if (m == player) fit(vw, vh); });
            p.setOnCompletionListener(m -> { if (m == player) finish(""); });
            p.setOnErrorListener((m, what, extra) -> {
                if (m == player) finish("视频解码失败 " + what + "/" + extra);
                return true;
            });
            p.prepareAsync();
        } catch (IOException | RuntimeException e) { finish("视频读取失败 " + e.getClass().getSimpleName()); }
    }

    private void fit(int vw, int vh) {
        if (view == null || vw <= 0 || vh <= 0) return;
        float w = view.getWidth(), h = view.getHeight();
        if (w <= 0 || h <= 0) return;
        float scale = contain ? Math.min(w / vw, h / vh) : Math.max(w / vw, h / vh);
        Matrix m = new Matrix();
        m.setScale(vw * scale / w, vh * scale / h, w / 2, h / 2);
        view.setTransform(m);
    }

    @Override public void onSurfaceTextureSizeChanged(SurfaceTexture tex, int w, int h) { }
    @Override public void onSurfaceTextureUpdated(SurfaceTexture tex) { lastFrame = SystemClock.uptimeMillis(); }
    @Override public boolean onSurfaceTextureDestroyed(SurfaceTexture tex) { release(); return true; }

    private void release() {
        root.removeCallbacks(timeout);
        if (player != null) { player.release(); player = null; }
        if (surface != null) { surface.release(); surface = null; }
    }

    private void finish(String error) {
        int old = seq;
        close();
        events.end(old, error);
    }

    void close() {
        release();
        if (view != null) { view.setSurfaceTextureListener(null); view = null; }
        if (layer != null) { root.removeView(layer); layer = null; }
    }
}
