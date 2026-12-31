package com.cockpitlab.core.sig;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.cap.Qnx;

import java.io.IOException;

/**
 * 持续只读读取车外 QNX 日志（slog2info），实时向仪表盘喂入车速、挡位、功率、电量、油量、续航、里程等信号。
 *
 * 1. 只占 1 个 QNX 登录名额；一旦开始“采集”，立刻让出连接，采完后自动恢复，避免撞上 QNX 的 8 名额上限。
 * 2. 只执行 Qnx.refuse 白名单里的只读命令（slog2info / slog2info -W），不写任何文件、不碰车厂私有服务。
 * 3. 连接刚建立时先快扫一遍日志缓冲，立刻拿到油量/电量/续航/挡位初值，再切入实时跟踪。
 * 4. 每个值带的是日志写下的时刻。读得慢、日志积压时，旧车速会照样过期，不会当成新的；积压太久就重连。
 */
public final class QnxFeed {
    public static final String LABEL = "实车数据";

    private final Cockpit c;
    private final QnxParser parser = new QnxParser();
    private volatile boolean wanted, paused;
    private volatile long lastTrafficUp;
    private volatile Qnx active;
    private Thread worker;

    /** 日志晚到超过这么久，持续 LATE_FOR，就断开重来：重连后从最新的一行开始。实车上一般只晚几毫秒 */
    private static final long LATE = 1000, LATE_FOR = 3000;

    private final class Out implements QnxParser.Sink {
        long at;
        @Override public void num(Sig s, double v) { c.feed(s, v, QnxParser.SRC, QnxParser.PRIO, at); }
        @Override public void text(Sig s, String v) { c.feedText(s, v, QnxParser.SRC, QnxParser.PRIO, at); }
        @Override public void live(String k, double v) { c.live.put(k, v, at); }
        @Override public void json(String k, Object v) { c.live.json(k, v, at); }
    }

    /** 读日志的线程和界面线程各用一个，时刻不会串 */
    private final Out line = new Out(), again = new Out();
    private final LogClock clock = new LogClock();
    private volatile long lag;

    /** 日志从写下到读到用了多少毫秒 */
    public long lag() { return lag; }

    public QnxFeed(Cockpit c) { this.c = c; }

    public boolean enabled() { return wanted; }

    public synchronized void start() {
        if (wanted) return;
        wanted = true;
        parser.reset();
        launch();
    }

    public synchronized void stop() {
        wanted = false;
        closeActive();
        worker = null;
        c.dropSource(QnxParser.SRC);
    }

    /** 采集开始前让出 QNX 登录名额，采集结束后恢复 */
    public synchronized void pause(boolean on) {
        if (paused == on) return;
        paused = on;
        if (on) {
            closeActive();
            if (wanted) c.source(LABEL, "正在采集，采完再连", "断开", stopAction);
        } else if (wanted) {
            launch();
        }
    }

    /** 界面线程每秒调用一次：仅在 QNX 实时日志流 5 秒内仍有心跳时，为油量/电量/挡位等慢变信号续命 */
    public void tick() {
        if (!wanted || paused || active == null) return;
        long now = c.pf.up();
        if (now - lastTrafficUp > 5000) return;
        again.at = now - lag;
        parser.keepAlive(again);
        c.live.put("lag", lag, now);
    }

    private final Runnable stopAction = new Runnable() { @Override public void run() { c.qnxLink(false); } };

    private void launch() {
        if (paused || worker != null && worker.isAlive()) return;
        c.source(LABEL, "正在连接", "断开", stopAction);
        worker = new Thread(new Runnable() {
            @Override public void run() { runLoop(); }
        }, "qnx-feed");
        worker.setDaemon(true);
        worker.start();
    }

    private void closeActive() {
        final Qnx q = active;
        active = null;
        if (q == null) return;
        // Android 主线程禁止同步写 socket（Qnx.close 会发 Ctrl+C/exit），放后台线程安全关闭
        Thread t = new Thread(new Runnable() {
            @Override public void run() { q.close(); }
        }, "qnx-close");
        t.setDaemon(true);
        t.start();
    }

    private void runLoop() {
        long backoff = 2000;
        Qnx.Keep keep = new Qnx.Keep() { @Override public boolean on() { return wanted && !paused; } };
        while (keep.on()) {
            Qnx q = null;
            try {
                String[] hp = split(c.pf.qnx());
                q = Qnx.open(hp[0], Integer.parseInt(hp[1]), keep);
                active = q;
                backoff = 2000;
                lastTrafficUp = c.pf.up();
                clock.reset();
                lag = 0;
                // 断开的时候按过没按过不知道，等它再报
                c.live.drop("steerHeat");
                c.source(LABEL, "连上了，正在读", "断开", stopAction);
                c.box.step(LABEL, "连上了");

                // 1. 快扫当前环形缓冲，立即拿到油量/电量/续航/里程/挡位初值
                q.run("slog2info", 5000, 12 << 20, new Qnx.Sink() {
                    @Override public boolean line(String raw) {
                        lastTrafficUp = c.pf.up();
                        c.live.alive(lastTrafficUp);
                        line.at = lastTrafficUp;
                        parser.feed(Qnx.human(raw), lastTrafficUp, true, line);
                        return keep.on();
                    }
                }, keep);
                line.at = c.pf.up();
                parser.keepAlive(line);
                if (!keep.on()) break;

                // 2. 进入持续实时日志流
                c.source(LABEL, "正常", "断开", stopAction);
                final long[] okAt = {c.pf.up()};
                q.follow(new Qnx.Sink() {
                    @Override public boolean line(String raw) throws IOException {
                        long now = c.pf.up();
                        String s = Qnx.human(raw);
                        lastTrafficUp = now;
                        line.at = clock.at(s, now);
                        lag = clock.lag();
                        if (lag < LATE) okAt[0] = now;
                        else if (now - okAt[0] > LATE_FOR) throw new IOException("日志晚到 " + lag / 1000 + " 秒，重新接");
                        c.live.alive(line.at);
                        parser.feed(s, line.at, false, line);
                        return keep.on();
                    }
                }, 10 * 60000L, 45000, keep);
            } catch (IOException e) {
                if (!keep.on()) break;
                String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                c.source(LABEL, "断了，正在重连：" + msg, "断开", stopAction);
                c.box.warn(LABEL, "断了：" + msg);
                long wait = e instanceof Qnx.Refused ? 30000 : backoff;
                backoff = Math.min(30000, backoff * 2);
                sleep(wait, keep);
            } finally {
                if (active == q) active = null;
                if (q != null) q.close();
            }
        }
    }

    private static void sleep(long ms, Qnx.Keep keep) {
        long to = System.nanoTime() + ms * 1000000L;
        try { while (keep.on() && System.nanoTime() < to) Thread.sleep(100); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private static String[] split(String hp) {
        int k = hp.lastIndexOf(':');
        return k < 0 ? new String[]{hp, "23"} : new String[]{hp.substring(0, k), hp.substring(k + 1)};
    }
}
