package com.cockpitlab.core.sig;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.cap.Qnx;

import java.io.IOException;

/**
 * 持续只读读取车外 QNX 日志（slog2info），实时向仪表盘喂入车速、挡位、功率、电量、油量、续航、里程等信号。
 *
 * 1. 只占 1 个 QNX 登录名额；一旦开始“采集”，立刻让出连接，采完后自动恢复，避免撞上 QNX 的 8 名额上限。
 * 2. 只执行 Qnx.refuse 白名单里的只读命令（slog2info，带 -b 或 -W），不写任何文件、不碰车厂私有服务。
 * 3. 刚连上时先看一遍已经写下的日志，油量、电量、续航、挡位马上就有，再跟着实时的往下读。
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

    /**
     * 解析用得着的就这几个程序的日志。车上全部日志有三四兆，倒一遍要 10～12 秒，还从最旧的开始；
     * 只要这几份，四百多 KB，一两秒就完。-b 是只看指定的几份，这台车的 slog2info 自带说明里有写。
     */
    static final String SOME = "slog2info -b PRO,avasSvr,HMI,CLST,GAUGE,HUD,SAFETY,vt_avm", ALL = "slog2info";
    /** 这边不认 -b，只能倒全部 */
    private volatile boolean whole;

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

                // 1. 已经写下的日志：油量、电量、续航、里程、挡位的初值
                if (!whole && !past(q, SOME, 15000, keep)) whole = true;
                if (whole && keep.on()) past(q, ALL, 40000, keep);
                line.at = c.pf.up();
                parser.keepAlive(line);
                if (!keep.on()) break;

                // 2. 进入持续实时日志流
                c.source(LABEL, "正常", "断开", stopAction);
                final long[] okAt = {c.pf.up()};
                final Ears ears = new Ears(okAt[0]);
                final Qnx on = q;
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
                        if (ears.deaf(s, now)) on.again();
                        return keep.on();
                    }
                }, 60 * 60000L, 45000, keep);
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

    /** 看一遍已经写下的日志。返回 false 是这边不认这条命令 */
    private boolean past(Qnx q, String cmd, long ms, final Qnx.Keep keep) throws IOException {
        long from = c.pf.up();
        final int[] n = new int[1];
        Qnx.Done d = q.run(cmd, ms, 12 << 20, new Qnx.Sink() {
            @Override public boolean line(String raw) {
                lastTrafficUp = c.pf.up();
                c.live.alive(lastTrafficUp);
                line.at = lastTrafficUp;
                if (parser.feed(Qnx.human(raw), lastTrafficUp, true, line)) n[0]++;
                return keep.on();
            }
        }, keep);
        c.box.step(LABEL, (cmd.equals(ALL) ? "看了全部旧日志：" : "看了旧日志：") + d.lines + " 行，认得 " + n[0] + " 行，用了 " + (c.pf.up() - from) + " 毫秒" + (d.cut == null ? "" : "，" + d.cut)
                + (d.code > 0 && n[0] == 0 ? "，返回 " + d.code : ""));
        return n[0] > 0 || d.code == 0 || !keep.on();
    }

    /**
     * 跟着读的时候只看得到开始时已经在跑的程序，后起的、重起过的看不到，要重新接。
     * 开着车时 PRO 和 avasSvr 一秒都写好几行，哪个 20 秒没动静就重接一次；还是没有就越等越久，免得熄火以后一直接。
     */
    public static final class Ears {
        static final long FIRST = 20000, MOST = 600000;
        private long pro, avas, from, wait = FIRST;

        public Ears(long now) { pro = avas = from = now; }

        /** 听到一行。该重接了返回 true */
        public boolean deaf(String line, long now) {
            int p = QnxParser.proc(line);
            if (p > 0 && line.startsWith("PRO.", p)) pro = now;
            else if (p > 0 && line.startsWith("avasSvr", p)) avas = now;
            if (pro > from && avas > from) wait = FIRST;
            if (now - Math.max(from, Math.min(pro, avas)) < wait) return false;
            from = now;
            wait = Math.min(MOST, wait * 2);
            return true;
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
