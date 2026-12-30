package com.cockpitlab.car;

import android.annotation.SuppressLint;
import android.content.Context;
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

import com.cockpitlab.droid.Pack;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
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
            @Override public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest q) { return serve(app, q.getUrl()); }
            @Override public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest q) { return true; }
            @Override public boolean onRenderProcessGone(WebView v, RenderProcessGoneDetail d) { host.gone(d.didCrash()); return true; }
        });
        return w;
    }

    private static WebResourceResponse serve(Context app, Uri u) {
        String p = u.getPath();
        try {
            if (u.toString().startsWith(AT) && p != null && !p.contains("..")) {
                if (p.startsWith("/web/")) return ok(p, Pack.open(app, p.substring(1)));
                File dir = new File(app.getFilesDir(), "cockpit/garage");
                if (p.equals("/photo") || p.matches("/cars/[a-z0-9-]{1,32}/model\\.bin")) return ok(p, new FileInputStream(new File(dir, p)));
            }
        } catch (IOException e) { /* 没有这个文件，下面回 404 */ }
        return new WebResourceResponse("text/plain", "utf-8", 404, "None", new HashMap<String, String>(), new ByteArrayInputStream(new byte[0]));
    }

    private static WebResourceResponse ok(String path, InputStream in) {
        Map<String, String> h = new HashMap<String, String>();
        h.put("Cache-Control", "no-store");
        String e = path.substring(path.lastIndexOf('.') + 1);
        String t = e.equals("html") ? "text/html" : e.equals("js") ? "text/javascript" : e.equals("css") ? "text/css" : e.equals("json") ? "application/json" : e.equals("webp") ? "image/webp"
                : e.equals("woff2") ? "font/woff2" : path.equals("/photo") ? "image/jpeg" : "application/octet-stream";
        boolean text = t.startsWith("text") || t.endsWith("json");
        return new WebResourceResponse(t, text ? "utf-8" : null, 200, "OK", h, in);
    }

    private Pages() { }
}
