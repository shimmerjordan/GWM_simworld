package com.cockpitlab.car;

import android.graphics.Canvas;
import android.graphics.Picture;
import android.os.Parcel;
import android.os.Process;
import android.os.SystemClock;
import android.view.Surface;

import com.cockpitlab.core.json.Json;

import java.util.Map;

/**
 * 把录好的画面送到一块副屏上。每块屏一个线程，用 CPU 画：那块屏不取画面时，只有这个线程停在 lockCanvas 里。
 */
final class Feeder extends Thread {
    /** 等着送的最新一帧和用完可以再录的空本 */
    private Picture next, spare;
    private Runnable after;
    /** 系统刚给的画布和送图线程正在用的画布 */
    private Surface want, now;
    private boolean quit, busy;
    /** 手上这一帧从什么时候开始送，0 表示没有在送。用不含休眠的时钟，车机睡一觉起来不会误判 */
    private long since;
    private int frames, cost, slowest, longestWait;
    private long drawn, posted;
    private String error = "";

    Feeder(String out) {
        super("out-" + out);
        setDaemon(true);
    }

    // ------------------------------------------------------------ 界面线程调用，都不会等

    synchronized boolean idle() { return !busy && next == null; }

    synchronized Picture blank() {
        Picture p = spare != null ? spare : new Picture();
        spare = null;
        return p;
    }

    synchronized void back(Picture p) { spare = p; }

    synchronized void show(Picture p, Runnable done) {
        next = p;
        after = done;
        notifyAll();
    }

    /**
     * 换画布。送图线程用自己复制的一份：系统收回窗口时要锁住原来那份，两边共用的话，
     * 送图线程卡在里面，界面线程也会被拖住。
     */
    synchronized void surface(Surface s) {
        if (want != null && want != now) want.release();
        want = s == null || !s.isValid() ? null : copy(s);
        since = busy && want != null ? SystemClock.uptimeMillis() : 0;
        notifyAll();
    }

    synchronized void quit() {
        quit = true;
        notifyAll();
    }

    synchronized long waiting() { return since == 0 ? 0 : SystemClock.uptimeMillis() - since; }

    /** 最近一帧用了多少毫秒，不含等屏幕的时间 */
    synchronized int cost() { return cost; }

    synchronized int frames() { return frames; }

    synchronized Map<String, Object> stats() {
        int n = Math.max(1, frames);
        return Json.map("frames", frames, "drawMs", drawn / n, "postMs", posted / n, "slowestMs", slowest, "longestWaitMs", longestWait,
                "waitingMs", since == 0 ? 0 : SystemClock.uptimeMillis() - since, "surface", want != null, "error", error);
    }

    private static Surface copy(Surface s) {
        Parcel p = Parcel.obtain();
        try {
            s.writeToParcel(p, 0);
            p.setDataPosition(0);
            return Surface.CREATOR.createFromParcel(p);
        } finally { p.recycle(); }
    }

    // ------------------------------------------------------------ 送图线程

    @Override public void run() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_DISPLAY);
        while (true) {
            Surface old, use;
            Picture p = null;
            Runnable done = null;
            synchronized (this) {
                while (!quit && now == want && (next == null || want == null)) pause(0);
                old = now;
                use = now = quit ? null : want;
                if (use != null && next != null) {
                    p = next;
                    done = after;
                    next = null;
                    after = null;
                    busy = true;
                    if (since == 0) since = SystemClock.uptimeMillis();
                }
            }
            // 同一块屏同时只认一个画布，先放掉旧的
            if (old != use && old != null) old.release();
            if (p != null) deliver(use, p, done);
            else if (use == null) synchronized (this) {
                if (!quit) continue;
                if (want != null) want.release();
                return;
            }
        }
    }

    private void pause(long ms) {
        try { wait(ms); } catch (InterruptedException e) { /* 只用来叫醒 */ }
    }

    private void deliver(Surface s, Picture p, Runnable done) {
        String bad = draw(s, p);
        boolean over;
        synchronized (this) {
            busy = false;
            over = bad == null || want != s;
            if (over) {
                since = 0;
                spare = p;
            } else {
                // 没送成：歇一下再送同一帧。since 不清，时间久了核心会收回窗口
                error = bad;
                next = p;
                after = done;
                if (!quit) pause(200);
            }
        }
        if (over && done != null) done.run();
    }

    private String draw(Surface s, Picture p) {
        long t0 = SystemClock.uptimeMillis();
        try {
            Canvas k = s.lockCanvas(null);
            long t1 = SystemClock.uptimeMillis(), t2;
            // 录好的画面第一笔就是清屏，这里不用再清
            try { k.drawPicture(p); }
            finally { t2 = SystemClock.uptimeMillis(); s.unlockCanvasAndPost(k); }
            long t3 = SystemClock.uptimeMillis();
            synchronized (this) {
                frames++;
                cost = (int) (t3 - t1);
                drawn += t2 - t1;
                posted += t3 - t2;
                slowest = Math.max(slowest, cost);
                longestWait = (int) Math.max(longestWait, t1 - t0);
            }
            return null;
        } catch (RuntimeException e) {
            // 窗口正好被收走时会到这里
            return e.toString();
        }
    }
}
