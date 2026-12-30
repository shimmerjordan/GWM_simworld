package com.cockpitlab.core.up;

import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.net.CarClient;
import com.cockpitlab.core.net.FileBox;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Map;

/**
 * 上网的只有这里：查最新是哪一版，把安装包下载回来。只和 GitHub 说话，跳到别的网址就停。
 * 不带任何和人、和车有关的内容。
 */
public final class Fetch {
    /** 用户点了取消 */
    static final class Stopped extends IOException { }

    /** 每次没下到东西，多等这么久再试；自己查没查到，过这么久再查一次。测试时改短 */
    public volatile long pauseMs = 1000, retryMs = 60000;
    private static final int HOPS = 6, MISSES = 6;
    private static final long SPARE = 50L << 20, KEEP_MS = 10 * 60000;

    private final String api, web;
    private Map<String, Object> last;
    private boolean lastSide;
    private long lastAt;

    /** api 是接口上这个仓库的地址，web 是网页上的 */
    public Fetch(String api, String web) {
        this.api = api;
        this.web = web;
    }

    private boolean ours(URL u) throws IOException {
        String h = u.getHost();
        if (u.getProtocol().equals("https") && (h.equals("api.github.com") || h.equals("github.com") || h.endsWith(".githubusercontent.com"))) return true;
        // 测试用的安装包里，这两个地址指向电脑上的假网站
        URL a = new URL(api);
        return u.getProtocol().equals(a.getProtocol()) && u.getAuthority().equals(a.getAuthority());
    }

    private HttpURLConnection open(String url, String accept, long from) throws IOException {
        URL u = new URL(url);
        for (int i = 0; i < HOPS; i++) {
            if (!ours(u)) throw new IOException("被转到了不认识的网址 " + u.getHost());
            HttpURLConnection c = (HttpURLConnection) u.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(25000);
            c.setRequestProperty("User-Agent", "app-update");
            c.setRequestProperty("Accept", accept);
            c.setRequestProperty("Accept-Encoding", "identity");
            if (from > 0) c.setRequestProperty("Range", "bytes=" + from + "-");
            int code = c.getResponseCode();
            if (code == 200 || code == 206) return c;
            String to = c.getHeaderField("Location");
            c.disconnect();
            if (code / 100 == 3 && to != null) { u = new URL(u, to); continue; }
            throw new IOException(code == 403 || code == 429 ? "GitHub 说查得太勤，过一小时再试" : code == 404 ? "发布页上没有找到" : "GitHub 回了 " + code);
        }
        throw new IOException("网址转来转去，停下了");
    }

    private Map<String, Object> json(String url, String accept) throws IOException {
        HttpURLConnection c = open(url, accept, 0);
        try {
            InputStream in = c.getInputStream();
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) {
                o.write(b, 0, n);
                if (o.size() > 1 << 20) throw new IOException("回答太长");
            }
            return Json.parseObj(o.toString("UTF-8"));
        } catch (Json.ParseError e) { throw new IOException("回答看不懂"); }
        finally { c.disconnect(); }
    }

    /** 最新的一版里，给 app 用的安装包。again 为 false 时，十分钟内查过就不再查：手机要给自己和车机各看一次 */
    synchronized Release look(String app, boolean again) throws IOException {
        long now = System.nanoTime() / 1000000;
        if (again || last == null || now - lastAt > KEEP_MS) {
            IOException first = null;
            try { last = json(api + "/releases/latest", "application/vnd.github+json"); lastSide = false; }
            catch (IOException e) {
                // 不登录每小时只能查 60 次，还是按外网地址算的，手机流量常常和别人共用一个。这时改看网页上那一份
                try { last = json(web + "/releases/latest/download/update.json", "*/*"); lastSide = true; }
                catch (IOException x) { first = e; }
            }
            if (first != null) throw first;
            lastAt = now;
        }
        Release r = lastSide ? Release.side(last, app, web) : Release.api(last, app, web);
        if (r == null) throw new IOException("最新的一版里没有找到安装包");
        return r;
    }

    // ------------------------------------------------------------ 下载

    /** 已经完整地在那里了 */
    static boolean whole(File f, Release r) throws IOException {
        return f.isFile() && (r.size == 0 || f.length() == r.size) && (r.sha.isEmpty() || r.sha.equalsIgnoreCase(FileBox.sha256(f)));
    }

    /** 下载到 to，断了从断点接着下。连着几次一点都没下到才放弃 */
    void load(Release r, File to, CarClient.Progress p) throws IOException {
        File part = new File(to.getPath() + ".part");
        if (to.getParentFile().getUsableSpace() < r.size * 3 + SPARE) throw new IOException("存储空间不够");
        IOException why = null;
        boolean done = false;
        for (int miss = 0, turn = 0; !done; ) {
            if (miss >= MISSES) throw why != null ? why : new IOException("没有下载完");
            long had = part.length();
            try { done = pull(r.urls.get(turn % r.urls.size()), r, part, p); }
            catch (Stopped e) { throw e; }
            catch (IOException e) { why = e; }
            if (done || part.length() > had) { miss = 0; continue; }
            miss++;
            turn++;
            for (int i = 0; i < miss * 10; i++) {
                if (p.cancelled()) throw new Stopped();
                try { Thread.sleep(pauseMs / 10); } catch (InterruptedException e) { throw new Stopped(); }
            }
        }
        if (!r.sha.isEmpty() && !r.sha.equalsIgnoreCase(FileBox.sha256(part))) {
            part.delete();
            throw new IOException("下载的文件不对，再试一次");
        }
        if (to.exists() && !to.delete() || !part.renameTo(to)) throw new IOException("存不进去");
    }

    /** 下一段。返回 true 表示下完了 */
    private boolean pull(String url, Release r, File part, CarClient.Progress p) throws IOException {
        long had = part.length();
        if (r.size > 0 && had == r.size) return true;
        if (r.size > 0 && had > r.size) { part.delete(); had = 0; }
        HttpURLConnection c = open(url, "application/octet-stream", had);
        try {
            boolean more = c.getResponseCode() == 206 && String.valueOf(c.getHeaderField("Content-Range")).startsWith("bytes " + had + "-");
            if (!more) had = 0;
            long len = c.getContentLengthLong(), all = r.size > 0 ? r.size : len > 0 ? had + len : 0;
            InputStream in = c.getInputStream();
            FileOutputStream o = new FileOutputStream(part, more);
            try {
                byte[] b = new byte[32768];
                p.at(had, all);
                for (int n; (n = in.read(b)) > 0; ) {
                    if (p.cancelled()) throw new Stopped();
                    o.write(b, 0, n);
                    p.at(had += n, all);
                    if (r.size > 0 && had > r.size) throw new IOException("比说好的大");
                }
            } finally { o.close(); in.close(); }
            return all == 0 || had == all;
        } finally { c.disconnect(); }
    }
}
