package com.cockpitlab.car;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.graphics.Color;
import android.net.Uri;
import android.view.View;
import android.webkit.ConsoleMessage;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import com.cockpitlab.core.sig.Song;
import com.cockpitlab.core.theme.MediaBox;
import com.cockpitlab.droid.Pack;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.HashMap;
import java.util.Map;

/**
 * 显示我们自己那几页的浏览器。所有请求都在这里回答：安装包里的网页、车主导入的车模和图片。
 * 别的地址一律回“没有”，所以它碰不到网络。
 */
final class Pages {
    /** .invalid 是保留的后缀，永远解析不出地址 */
    static final String AT = "https://cockpit.invalid/";

    interface Host {
        /** 页面自己报的错 */
        void log(String text);
        /** 画网页的进程没了，这个 WebView 不能再用 */
        void gone(boolean crashed);
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    static WebView make(Context ctx, Object bridge, final Host host) {
        final Context app = ctx.getApplicationContext();
        // 自检用的包才是能调试的，自检脚本靠它在页面里点东西、问东西
        if ((app.getApplicationInfo().flags & ApplicationInfo.FLAG_DEBUGGABLE) != 0) WebView.setWebContentsDebuggingEnabled(true);
        WebView w = new WebView(ctx);
        w.setBackgroundColor(Color.TRANSPARENT);
        w.setOverScrollMode(View.OVER_SCROLL_NEVER);
        w.setVerticalScrollBarEnabled(false);
        w.setHorizontalScrollBarEnabled(false);
        w.setHapticFeedbackEnabled(false);
        // 按过方向盘按键一类的实体键后，系统会给有焦点的控件盖一层 6% 的白。HUD 上就成了一块灰底
        w.setDefaultFocusHighlightEnabled(false);
        w.setLongClickable(false);
        w.setOnLongClickListener(v -> true);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setCacheMode(WebSettings.LOAD_NO_CACHE);
        s.setUseWideViewPort(true);
        s.setLoadWithOverviewMode(true);
        s.setSupportZoom(false);
        s.setMediaPlaybackRequiresUserGesture(false);
        // 系统里把字调大了，页面不能跟着变，不然全排乱
        s.setTextZoom(100);
        w.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false);
        w.addJavascriptInterface(bridge, "Bridge");
        w.setWebChromeClient(new WebChromeClient() {
            @Override public boolean onConsoleMessage(ConsoleMessage m) {
                if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) host.log(m.message() + " " + Uri.parse(String.valueOf(m.sourceId())).getLastPathSegment() + ":" + m.lineNumber());
                return true;
            }
        });
        w.setWebViewClient(new WebViewClient() {
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest q) { return serve(app, q); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest q) { return true; }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { host.gone(d.didCrash()); return true; }
        });
        return w;
    }

    private static WebResourceResponse serve(Context app, WebResourceRequest q) {
        Uri u = q.getUrl();
        String p = u.getPath();
        try {
            if (u.toString().startsWith(AT) && p != null && !p.contains("..")) {
                if (p.startsWith("/web/")) return ok(p, Pack.open(app, p.substring(1)));
                // 退出以后网页可能还来要东西，不能因此又把核心叫起来
                boolean on = App.of(app).running();
                if (on && p.startsWith("/cam/")) {
                    byte[] b = App.of(app).cockpit().cams.peek(p.substring(5), 480);
                    if (b != null) return new WebResourceResponse("image/jpeg", null, 200, "OK", new HashMap<String, String>(), new ByteArrayInputStream(b));
                }
                if (on && p.startsWith("/file/")) {
                    int i = p.indexOf('/', 6);
                    File f = App.of(app).cockpit().files.picture(p.substring(6, Math.max(6, i)), p.substring(i + 1));
                    return new WebResourceResponse(MediaBox.mimeOf(f.getName()), null, 200, "OK", new HashMap<String, String>(), new FileInputStream(f));
                }
                File dir = new File(app.getFilesDir(), "cockpit/garage");
                if (p.equals("/photo") || p.equals("/wrap") || p.matches("/cars/[a-z0-9-]{1,32}/model\\.bin")) return ok(p, new FileInputStream(new File(dir, p)));
                if (p.equals("/cover")) return ok(p, new FileInputStream(Song.coverFile(new File(app.getFilesDir(), "cockpit"))));
                if (p.startsWith("/media/")) {
                    String name = p.substring(7);
                    if (MediaBox.okName(name)) {
                        File f = new File(new File(dir, "media"), name);
                        if (f.isFile()) return media(f, MediaBox.mimeOf(name), q.getRequestHeaders());
                    }
                }
            }
        } catch (Exception e) { /* 没有这个文件、摄像头开不了，下面都回 404 */ }
        return new WebResourceResponse("text/plain", "utf-8", 404, "None", new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
    }

    /** 媒体文件支持 HTTP Range（206 Partial Content），保证 WebView 硬件视频解码器流畅起播、拖拽与无卡顿循环 */
    private static WebResourceResponse media(File f, String mime, Map<String, String> req) throws IOException {
        long len = f.length(), from = 0, to = len - 1;
        String range = null;
        if (req != null) {
            for (Map.Entry<String, String> e : req.entrySet()) {
                if ("range".equalsIgnoreCase(e.getKey())) { range = e.getValue(); break; }
            }
        }
        boolean part = false;
        if (range != null && range.startsWith("bytes=") && len > 0) {
            String spec = range.substring(6).trim();
            int comma = spec.indexOf(',');
            if (comma >= 0) spec = spec.substring(0, comma).trim();
            int dash = spec.indexOf('-');
            if (dash >= 0) {
                try {
                    String a = spec.substring(0, dash).trim(), b = spec.substring(dash + 1).trim();
                    if (!a.isEmpty()) {
                        from = Math.max(0, Long.parseLong(a));
                        to = b.isEmpty() ? len - 1 : Math.min(len - 1, Long.parseLong(b));
                        if (from <= to && from < len) part = true;
                    }
                } catch (NumberFormatException ignore) { /* 回退 200 */ }
            }
        }
        Map<String, String> h = new HashMap<String, String>();
        h.put("Cache-Control", "no-store");
        h.put("Accept-Ranges", "bytes");
        if (part) {
            long count = to - from + 1;
            h.put("Content-Range", "bytes " + from + "-" + to + "/" + len);
            h.put("Content-Length", Long.toString(count));
            return new WebResourceResponse(mime, null, 206, "Partial Content", h, new SliceStream(f, from, count));
        }
        h.put("Content-Length", Long.toString(len));
        return new WebResourceResponse(mime, null, 200, "OK", h, new FileInputStream(f));
    }

    private static final class SliceStream extends InputStream {
        private final RandomAccessFile raf;
        private long left;

        SliceStream(File f, long from, long count) throws IOException {
            raf = new RandomAccessFile(f, "r");
            raf.seek(from);
            left = count;
        }

        @Override public int read() throws IOException {
            if (left <= 0) return -1;
            int v = raf.read();
            if (v >= 0) left--;
            return v;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (left <= 0) return -1;
            int n = raf.read(b, off, (int) Math.min(len, left));
            if (n > 0) left -= n;
            return n;
        }

        @Override public void close() throws IOException { raf.close(); }
    }

    private static WebResourceResponse ok(String path, InputStream in) {
        Map<String, String> h = new HashMap<String, String>();
        h.put("Cache-Control", "no-store");
        String e = path.substring(path.lastIndexOf('.') + 1);
        String t = e.equals("html") ? "text/html" : e.equals("js") ? "text/javascript" : e.equals("css") ? "text/css" : e.equals("json") ? "application/json" : e.equals("webp") ? "image/webp"
                : e.equals("woff2") ? "font/woff2" : path.equals("/photo") || path.equals("/cover") ? "image/jpeg" : path.equals("/wrap") ? "image/webp" : "application/octet-stream";
        boolean text = t.startsWith("text") || t.endsWith("json");
        return new WebResourceResponse(t, text ? "utf-8" : null, 200, "OK", h, in);
    }

    private Pages() { }
}
