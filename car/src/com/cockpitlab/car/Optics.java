package com.cockpitlab.car;

import android.annotation.SuppressLint;
import android.graphics.Bitmap;
import android.graphics.SurfaceTexture;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLExt;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.opengl.Matrix;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Size;
import android.view.Surface;

import com.cockpitlab.core.cam.Eyes;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 摄像头画面的总管：自己一个线程、一套 OpenGL。一路摄像头只开一次，同一张画面分给几个去处：手机、小窗、设置页上的小图。
 *
 * 去处那一头不取画面也不会卡住这里：交换画面不等待。界面线程只管递话，从不等摄像头。
 */
final class Optics {
    /** 没人看了还留一小会儿：连着打两次转向，第二次马上就有画面 */
    private static final long LINGER = 2500, QUIET = 1200, DEAD = 5000, AGAIN = 3000, AGAIN_MOST = 30000;
    private static final int RECORDABLE = 0x3142;

    /** 画面的一个去处。都在本线程上调用 */
    abstract static class Out {
        final Eyes.Look look;
        final int w, h;
        /** 两张之间至少隔多久，毫秒 */
        long gap;
        private long last;
        Surface surface;
        private EGLSurface egl;
        /** 圆角和边框，像素。0 就是不要 */
        float round, line;
        boolean dead;
        /** drawn 说够了，不是出错 */
        private boolean enough;

        Out(Eyes.Look look, int w, int h) { this.look = look; this.w = w; this.h = h; }

        /** 一张画好了，还没交换。返回 false 表示这个去处够了，可以收 */
        abstract boolean drawn(long ns);
        /** 打不开或者断了。返回 true 表示还想等它好 */
        abstract boolean failed(String why);
        /** 有一阵没有新画面了。on 是又有了 */
        void quiet(boolean on) { }
        void gone() { }
    }

    interface News { void cam(String id, String why); }

    private final CameraManager cm;
    private final News news;
    private final HandlerThread thread = new HandlerThread("optics");
    final Handler h;
    private final Map<String, Feed> feeds = new HashMap<String, Feed>();
    private EGLDisplay dpy;
    private EGLContext ctx;
    private EGLConfig cfg;
    private EGLSurface idle;
    private int prog, pos, uv, box;
    private final float[] m = new float[16], p = new float[4], q = new float[4];
    private final FloatBuffer quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer(),
            tex = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();

    Optics(CameraManager cm, News news) {
        this.cm = cm;
        this.news = news;
        thread.start();
        h = new Handler(thread.getLooper());
        // 画面左上、右上、左下、右下
        quad.put(new float[]{-1, 1, 1, 1, -1, -1, 1, -1}).position(0);
    }

    // ------------------------------------------------------------ 加去处、减去处，任何线程

    void add(final String cam, final Size size, final Out o) {
        h.post(() -> {
            if (o.dead) return;
            try { start(); }
            catch (RuntimeException e) { o.failed("画面处理开不起来：" + e.getMessage()); return; }
            Feed f = feeds.get(cam);
            if (f == null) feeds.put(cam, f = new Feed(cam, size));
            f.outs.add(o);
            f.used = SystemClock.uptimeMillis();
            // 本来就开着、有画面的，不会再报一次，这里补上，免得一直当成没开成
            if (f.dev != null && f.seen > 0) news.cam(cam, null);
            if (f.bad != null && !o.failed(f.bad)) { drop(o); f.outs.remove(o); }
            f.open();
            h.removeCallbacks(watch);
            h.postDelayed(watch, 300);
        });
    }

    void remove(final Out o, final Runnable then) {
        h.post(() -> {
            drop(o);
            for (Feed f : feeds.values()) if (f.outs.remove(o)) f.used = SystemClock.uptimeMillis();
            if (then != null) then.run();
        });
    }

    /** 收之前先送几张全透明的。副屏上窗口直接没了的话，最后一张会一直留着 */
    void wipe(final Out o, final int n, final Runnable then) {
        h.post(() -> {
            for (int i = 0; i < n && blank(o); i++) SystemClock.sleep(18);
            drop(o);
            for (Feed f : feeds.values()) if (f.outs.remove(o)) f.used = SystemClock.uptimeMillis();
            then.run();
        });
    }

    /** 变成全透明的。在本线程上 */
    boolean blank(Out o) {
        if (o.egl == null || !EGL14.eglMakeCurrent(dpy, o.egl, o.egl, ctx)) return false;
        GLES20.glClearColor(0, 0, 0, 0);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        return EGL14.eglSwapBuffers(dpy, o.egl);
    }

    void quit() {
        h.post(() -> {
            for (Feed f : new ArrayList<Feed>(feeds.values())) { for (Out o : new ArrayList<Out>(f.outs)) drop(o); f.close(); }
            feeds.clear();
            if (dpy != null) {
                EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                EGL14.eglDestroySurface(dpy, idle);
                EGL14.eglDestroyContext(dpy, ctx);
                EGL14.eglReleaseThread();
                dpy = null;
            }
            thread.quitSafely();
        });
    }

    private void drop(Out o) {
        if (o.dead) return;
        o.dead = true;
        if (o.egl != null) {
            EGL14.eglMakeCurrent(dpy, idle, idle, ctx);
            EGL14.eglDestroySurface(dpy, o.egl);
            o.egl = null;
        }
        o.gone();
    }

    /** 没人看的关掉，断了流的说一声，打不开的过一会儿再试 */
    private final Runnable watch = new Runnable() {
        @Override public void run() {
            long now = SystemClock.uptimeMillis();
            for (Feed f : new ArrayList<Feed>(feeds.values())) {
                if (f.outs.isEmpty()) { if (now - f.used > LINGER) { f.close(); feeds.remove(f.id); } continue; }
                if (f.bad != null) { if (now - f.failedAt > f.wait) { f.bad = null; f.open(); } continue; }
                long still = now - Math.max(f.seen, f.asked);
                if (still > DEAD) f.fail(f.seen == 0 ? "打开了，但一直没有画面" : "画面断了");
                else if (still > QUIET && f.seen > 0 && !f.quiet) { f.quiet = true; for (Out o : new ArrayList<Out>(f.outs)) o.quiet(false); }
            }
            if (!feeds.isEmpty()) h.postDelayed(this, 300);
        }
    };

    // ------------------------------------------------------------ 一路摄像头

    private final class Feed {
        final String id;
        final Size size;
        final List<Out> outs = new ArrayList<Out>();
        private CameraDevice dev;
        private SurfaceTexture st;
        private Surface in;
        private int name;
        private boolean opening, quiet;
        /** 第几次打开。上一次的回话来晚了就不理 */
        private int turn;
        long used, asked, seen, failedAt, wait;
        String bad;

        Feed(String id, Size size) { this.id = id; this.size = size; }

        @SuppressLint("MissingPermission")
        void open() {
            if (dev != null || opening || bad != null) return;
            opening = true;
            quiet = false;
            seen = 0;
            asked = SystemClock.uptimeMillis();
            final int me = ++turn;
            EGL14.eglMakeCurrent(dpy, idle, idle, ctx);
            int[] t = new int[1];
            GLES20.glGenTextures(1, t, 0);
            name = t[0];
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, name);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE);
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE);
            st = new SurfaceTexture(name);
            st.setDefaultBufferSize(size.getWidth(), size.getHeight());
            st.setOnFrameAvailableListener(x -> { if (me == turn) frame(); }, h);
            in = new Surface(st);
            try {
                cm.openCamera(id, new CameraDevice.StateCallback() {
                    @Override public void onOpened(CameraDevice d) {
                        if (me != turn) { d.close(); return; }
                        opening = false;
                        dev = d;
                        begin(me);
                    }
                    @Override public void onDisconnected(CameraDevice d) { d.close(); if (me == turn) fail("被别的应用占去了"); }
                    @Override public void onError(CameraDevice d, int code) { d.close(); if (me == turn) fail(say(code)); }
                }, h);
            } catch (CameraAccessException e) { fail(e.getReason() == CameraAccessException.CAMERA_IN_USE ? say(1) : e.getReason() == CameraAccessException.MAX_CAMERAS_IN_USE ? say(2) : e.getReason() == CameraAccessException.CAMERA_DISABLED ? say(3) : say(4)); }
            catch (SecurityException e) { fail("没有允许使用摄像头"); }
            catch (RuntimeException e) { fail("打不开：" + e.getMessage()); }
        }

        private void begin(final int me) {
            try {
                final CaptureRequest.Builder b = dev.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
                b.addTarget(in);
                dev.createCaptureSession(Collections.singletonList(in), new CameraCaptureSession.StateCallback() {
                    @Override public void onConfigured(CameraCaptureSession s) {
                        if (me != turn || dev == null) return;
                        try { s.setRepeatingRequest(b.build(), null, h); }
                        catch (CameraAccessException | RuntimeException e) { fail("开始不了：" + e.getMessage()); }
                    }
                    @Override public void onConfigureFailed(CameraCaptureSession s) { if (me == turn) fail("这一路的画面格式用不了"); }
                }, h);
            } catch (CameraAccessException | RuntimeException e) { fail("开始不了：" + e.getMessage()); }
        }

        void fail(String why) {
            close();
            bad = why;
            // 一直打不开的，越试越慢，不和原厂的应用抢
            wait = seen > 0 || wait == 0 ? AGAIN : Math.min(AGAIN_MOST, wait * 2);
            failedAt = SystemClock.uptimeMillis();
            news.cam(id, why);
            for (Out o : new ArrayList<Out>(outs)) if (!o.failed(why)) { drop(o); outs.remove(o); }
        }

        void close() {
            turn++;
            opening = false;
            if (dev != null) { try { dev.close(); } catch (RuntimeException e) { /* 摄像头服务先没了 */ } }
            dev = null;
            if (in != null) in.release();
            if (st != null) { st.setOnFrameAvailableListener(null); st.release(); }
            if (name != 0 && dpy != null) { EGL14.eglMakeCurrent(dpy, idle, idle, ctx); GLES20.glDeleteTextures(1, new int[]{name}, 0); }
            in = null;
            st = null;
            name = 0;
        }

        private void frame() {
            EGL14.eglMakeCurrent(dpy, idle, idle, ctx);
            try { st.updateTexImage(); }
            catch (RuntimeException e) { fail("画面取不出来"); return; }
            long now = SystemClock.uptimeMillis();
            if (seen == 0) news.cam(id, null);
            seen = now;
            if (quiet) { quiet = false; for (Out o : new ArrayList<Out>(outs)) o.quiet(true); }
            st.getTransformMatrix(m);
            for (Out o : new ArrayList<Out>(outs)) {
                // 留 6 毫秒的余地，免得 30 帧的摄像头要 15 帧时忽快忽慢
                if (o.dead || now - o.last < o.gap - 6) continue;
                o.last = now;
                boolean on;
                try { on = show(o, st.getTimestamp()); }
                catch (RuntimeException e) { on = false; }
                if (!on) { if (!o.enough) o.failed("画面送不过去"); drop(o); outs.remove(o); used = now; }
            }
        }

        private boolean show(Out o, long ns) {
            if (o.egl == null) o.egl = o.surface == null ? EGL14.eglCreatePbufferSurface(dpy, cfg, new int[]{EGL14.EGL_WIDTH, o.w, EGL14.EGL_HEIGHT, o.h, EGL14.EGL_NONE}, 0)
                    : EGL14.eglCreateWindowSurface(dpy, cfg, o.surface, new int[]{EGL14.EGL_NONE}, 0);
            if (o.egl == null || o.egl == EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(dpy, o.egl, o.egl, ctx)) { o.egl = null; return false; }
            // 那一头不取也不等它
            if (o.surface != null) EGL14.eglSwapInterval(dpy, 0);
            draw(o);
            if (!o.drawn(ns)) { o.enough = true; return false; }
            if (o.surface == null) return true;
            EGLExt.eglPresentationTimeANDROID(dpy, o.egl, ns);
            return EGL14.eglSwapBuffers(dpy, o.egl);
        }

        private void draw(Out o) {
            float[] c = o.look.corners(), t = new float[8];
            for (int i = 0; i < 4; i++) {
                p[0] = c[i * 2];
                p[1] = 1 - c[i * 2 + 1];
                p[2] = 0;
                p[3] = 1;
                Matrix.multiplyMV(q, 0, m, 0, p, 0);
                t[i * 2] = q[0];
                t[i * 2 + 1] = q[1];
            }
            tex.put(t).position(0);
            GLES20.glViewport(0, 0, o.w, o.h);
            GLES20.glClearColor(0, 0, 0, 0);
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
            GLES20.glUseProgram(prog);
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0);
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, name);
            GLES20.glUniform4f(box, o.w, o.h, o.round, o.line);
            GLES20.glEnableVertexAttribArray(pos);
            GLES20.glEnableVertexAttribArray(uv);
            GLES20.glVertexAttribPointer(pos, 2, GLES20.GL_FLOAT, false, 0, quad);
            GLES20.glVertexAttribPointer(uv, 2, GLES20.GL_FLOAT, false, 0, tex);
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        }
    }

    private static String say(int code) {
        return code == 1 ? "被别的应用占着" : code == 2 ? "车机不让同时开这么多路" : code == 3 ? "系统不让用摄像头" : code == 5 ? "系统的摄像头服务出错了" : "摄像头出错了";
    }

    /** 在 drawn 里调用：把刚画好的读出来 */
    static Bitmap read(int w, int h) {
        ByteBuffer b = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
        GLES20.glReadPixels(0, 0, w, h, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, b);
        b.rewind();
        Bitmap a = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        a.copyPixelsFromBuffer(b);
        // 读出来是上下颠倒的
        android.graphics.Matrix f = new android.graphics.Matrix();
        f.postScale(1, -1);
        Bitmap r = Bitmap.createBitmap(a, 0, 0, w, h, f, false);
        a.recycle();
        return r;
    }

    // ------------------------------------------------------------ OpenGL

    private void start() {
        if (dpy != null) return;
        EGLDisplay d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] v = new int[2], n = new int[1];
        if (!EGL14.eglInitialize(d, v, 0, v, 1)) throw new IllegalStateException("EGL " + EGL14.eglGetError());
        EGLConfig[] c = new EGLConfig[1];
        int[] want = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT | EGL14.EGL_PBUFFER_BIT, RECORDABLE, 1, EGL14.EGL_NONE};
        if (!EGL14.eglChooseConfig(d, want, 0, c, 0, 1, n, 0) || n[0] < 1) {
            want[12] = EGL14.EGL_NONE;
            if (!EGL14.eglChooseConfig(d, want, 0, c, 0, 1, n, 0) || n[0] < 1) throw new IllegalStateException("没有合用的画面格式");
        }
        EGLContext x = EGL14.eglCreateContext(d, c[0], EGL14.EGL_NO_CONTEXT, new int[]{EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        EGLSurface s = EGL14.eglCreatePbufferSurface(d, c[0], new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
        if (x == null || x == EGL14.EGL_NO_CONTEXT || !EGL14.eglMakeCurrent(d, s, s, x)) throw new IllegalStateException("EGL " + EGL14.eglGetError());
        prog = GLES20.glCreateProgram();
        GLES20.glAttachShader(prog, shader(GLES20.GL_VERTEX_SHADER, "attribute vec2 a;attribute vec2 b;varying vec2 t;varying vec2 o;uniform vec4 s;void main(){gl_Position=vec4(a,0.,1.);t=b;o=(a*.5+.5)*s.xy;}"));
        // 圆角外面透明，边上一圈浅灰。颜色已经乘过透明度
        GLES20.glAttachShader(prog, shader(GLES20.GL_FRAGMENT_SHADER, "#extension GL_OES_EGL_image_external : require\nprecision highp float;varying vec2 t;varying vec2 o;uniform samplerExternalOES i;uniform vec4 s;"
                + "void main(){vec3 c=texture2D(i,t).rgb;float k=1.;if(s.z>0.){vec2 q=abs(o-s.xy*.5)-s.xy*.5+s.z;float d=length(max(q,0.))+min(max(q.x,q.y),0.)-s.z;"
                + "k=clamp(-d,0.,1.);c=mix(c,vec3(.72,.75,.78),clamp(d+s.w,0.,1.));}gl_FragColor=vec4(c*k,k);}"));
        GLES20.glLinkProgram(prog);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(prog, GLES20.GL_LINK_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException(GLES20.glGetProgramInfoLog(prog));
        pos = GLES20.glGetAttribLocation(prog, "a");
        uv = GLES20.glGetAttribLocation(prog, "b");
        box = GLES20.glGetUniformLocation(prog, "s");
        cfg = c[0];
        ctx = x;
        idle = s;
        dpy = d;
    }

    private static int shader(int type, String src) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, src);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException(GLES20.glGetShaderInfoLog(s));
        return s;
    }
}
