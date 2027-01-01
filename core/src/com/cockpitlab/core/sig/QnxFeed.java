package com.cockpitlab.core.sig;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.cap.Qnx;
import com.cockpitlab.core.log.LastRun;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 持续只读读取车外 QNX 日志（slog2info），实时向仪表盘喂入车速、挡位、功率、电量、油量、续航、里程等信号。
 *
 * 1. 只占 1 个 QNX 登录名额；一旦开始“采集”，立刻让出连接，采完后自动恢复，避免撞上 QNX 的 8 名额上限。
 * 2. 只执行 Qnx.refuse 白名单里的只读命令（slog2info，带 -b 或 -W），不写任何文件、不碰车厂私有服务。
 * 3. 刚连上时先看一遍已经写下的日志，油量、电量、续航、挡位马上就有，再跟着实时的往下读。
 * 4. 每个值带的是日志写下的时刻。读得慢、日志积压时，旧车速会照样过期，不会当成新的；积压太久就重连。
 * 5. 没有画面要用就断开歇着，有人要马上接着读。谁在用由 {@link Needs} 管。
 */
public final class QnxFeed {
    public static final String LABEL = "实车数据";
    static final String REST = "没有画面要用，先歇着";

    private final Cockpit c;
    private final QnxParser parser = new QnxParser();
    private volatile boolean wanted, paused, resting;
    private volatile long lastTrafficUp, lines;
    private volatile Qnx active;
    private volatile Thread worker;
    /** 上次断开是什么时候，上次开始接是什么时候 */
    private volatile long lost, woke;

    /** 日志晚到超过这么久，持续 LATE_FOR，就断开重来：重连后从最新的一行开始。实车上一般只晚几毫秒 */
    private static final long LATE = 1000, LATE_FOR = 3000;
    /** 断开不到这么久，车门、空调这些就当没变过 */
    private static final long GAP = 30000;
    /** 挡位、车速、电源最多等这么久才有准信：停着时 avasSvr 每 30 秒说一遍 */
    private static final long SUM = 40000;

    /**
     * 平时只看 LESS 这几份：全部日志一秒一百到五百多行，这几份只有十几到一百行，要用的都在里面。
     * 只有停着时的挡位、零车速和电源，是 avasSvr 每 30 秒说一遍，可它开着车时一秒要写三百多行，所以只在刚接上、还没弄清楚时看它。
     * 看旧日志也是这几份：全部的有三四兆，倒一遍要 10～12 秒；只要这几份，一两秒就完。
     * -b 是只看指定的几份，这台车的 slog2info 自带说明里有写，看旧日志时在实车上用过；和 -W 一起用还没在车上试过，不行就退回全部的。
     */
    static final String LESS = "slog2info -b PRO,CLST,GAUGE,HUD,SAFETY,vt_avm", MORE = LESS + ",avasSvr", ALL = "slog2info";
    /** 在这一版车机上核对过：LESS 里有车速。别的版本要见过才算。要是它们不写车速，停着时的 0 就会一直当真 */
    private static final String CHECKED = "1553";
    private volatile String build = "";
    private static final String[] OURS = {"PRO.", "CLST.", "GAUGE.", "HUD.", "SAFETY.", "vt_avm"};
    /** 这边不认 -b，看旧日志只能倒全部；不能挑着跟，只能跟全部 */
    private volatile boolean whole, plain;
    /** 已经读到的最新一行是几点写的 */
    private volatile long newest;
    /** 跟着读的时候，开头最多跳过这么久旧的。一直像是旧的，那是那边的钟往回拨过，就当新的读 */
    private static final long SKIP = 2000, SKIP_MOST = 20000;

    private final class Out implements QnxParser.Sink {
        long at;
        @Override public void num(Sig s, double v) { c.feed(s, v, QnxParser.SRC, QnxParser.PRIO, at); }
        @Override public void text(Sig s, String v) { c.feedText(s, v, QnxParser.SRC, QnxParser.PRIO, at); }
        @Override public void live(String k, double v) { wrote.add(k); c.live.put(k, v, at); }
        @Override public void json(String k, Object v) { wrote.add(k); c.live.json(k, v, at); }
    }

    /** 这里报过哪些只给画面用的值 */
    private final Set<String> wrote = Collections.newSetFromMap(new ConcurrentHashMap<String, Boolean>());
    /** 读日志的线程和界面线程各用一个，时刻不会串 */
    private final Out line = new Out(), again = new Out();
    private final LogClock clock = new LogClock();
    private volatile long lag;

    /** 日志从写下到读到用了多少毫秒 */
    public long lag() { return lag; }

    /** 到现在一共读了多少行实时的 */
    public long lines() { return lines; }

    public QnxFeed(Cockpit c) { this.c = c; }

    public boolean enabled() { return wanted; }

    // ------------------------------------------------------------ 开、关、让路、歇着

    public synchronized void start() {
        if (wanted) return;
        wanted = true;
        build = String.valueOf(c.pf.facts().get("build"));
        resting = !c.needed(Needs.LOG);
        woke = c.pf.up();
        parser.reset();
        parser.forget();
        say(resting ? REST : "正在连接");
        Thread t = new Thread(new Runnable() { @Override public void run() { loop(); } }, "qnx-feed");
        t.setDaemon(true);
        worker = t;
        t.start();
    }

    public synchronized void stop() {
        wanted = false;
        worker = null;
        closeActive();
        notifyAll();
        c.dropSource(QnxParser.SRC);
    }

    /** 采集开始前让出 QNX 登录名额，采集结束后恢复 */
    public synchronized void pause(boolean on) {
        if (paused == on) return;
        paused = on;
        if (on) closeActive(); else wake();
        if (wanted) say(on ? "正在采集，采完再连" : resting ? REST : "正在连接");
    }

    /** 看一眼还有没有人要用：没有就断开歇着，有就马上接着读。任何线程 */
    public synchronized void look() {
        boolean r = wanted && !c.needed(Needs.LOG);
        if (r == resting) return;
        resting = r;
        if (!r) wake();
        else {
            closeActive();
            parser.forget();
            c.dropSource(QnxParser.SRC);
        }
        if (wanted && !paused) say(r ? REST : "正在连接");
    }

    private void wake() {
        woke = c.pf.up();
        parser.forget();
        notifyAll();
    }

    /** 刚开始接，挡位和车速还没有准信。连不上的话不会一直这样 */
    public boolean waking() { return wanted && !paused && !resting && !parser.settled() && c.pf.up() - woke < (active == null ? 15000 : SUM + 5000); }

    /** 界面线程每秒调用一次：仅在 QNX 实时日志流 5 秒内仍有心跳时，为油量/电量/挡位等慢变信号续命 */
    public void tick() {
        if (!wanted || paused || resting || active == null) return;
        long now = c.pf.up();
        if (now - lastTrafficUp > 5000) return;
        again.at = now - lag;
        parser.keepAlive(again);
        c.live.put("lag", lag, now);
    }

    private final Runnable stopAction = new Runnable() { @Override public void run() { c.qnxLink(false); } };

    private void say(String s) { c.source(LABEL, s, "断开", stopAction); }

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

    private boolean mine() { return worker == Thread.currentThread(); }

    /** 歇着、给采集让路的时候停在这里。该连了返回 true，用不着这个线程了返回 false */
    private synchronized boolean ready() {
        while (mine() && (paused || resting)) {
            try { wait(); } catch (InterruptedException e) { return false; }
        }
        return mine();
    }

    // ------------------------------------------------------------ 连上、看旧的、跟着读

    private void loop() {
        long wait = 2000;
        Qnx.Keep keep = new Qnx.Keep() { @Override public boolean on() { return mine() && !paused && !resting; } };
        while (ready()) {
            Qnx q = null;
            try {
                String[] hp = split(c.pf.qnx());
                q = Qnx.open(hp[0], Integer.parseInt(hp[1]), keep);
                active = q;
                wait = 2000;
                hello();
                if (!whole && !past(q, MORE, 15000, keep)) whole = true;
                if (whole && keep.on()) past(q, ALL, 40000, keep);
                line.at = c.pf.up();
                parser.caughtUp(line.at, line);
                parser.keepAlive(line);
                if (keep.on() && c.past.asks()) life(q, keep);
                if (keep.on()) follow(q, keep);
            } catch (IOException e) {
                if (!keep.on()) continue;
                String own = own(e);
                say(own != null ? "断了，正在重连：" + own : q == null ? "连不上仪表系统。车机刚开机时要等一会儿，会自动再试" : "和仪表系统断开了，正在重连");
                c.box.warn(LABEL, (q == null ? "连不上：" : "断了：") + (own == null ? e.toString() : own));
                sleep(e instanceof Qnx.Refused ? 30000 : wait, keep);
                wait = Math.min(30000, wait * 2);
            } finally {
                if (active == q) active = null;
                if (q != null) { lost = c.pf.up(); q.close(); }
            }
        }
    }

    /** 自己写的原因是中文，能直接给人看；系统的是英文，返回 null */
    static String own(Exception e) {
        String s = e.getMessage();
        for (int i = 0; s != null && i < s.length(); i++) if (s.charAt(i) >= 0x4e00 && s.charAt(i) <= 0x9fff) return s;
        return null;
    }

    private void hello() {
        long now = c.pf.up();
        // 断开久了，车门、灯、空调可能早就变了。先收回，旧日志里有的马上又会有
        if (lost > 0 && now - lost > GAP) for (String k : wrote) c.live.drop(k);
        // 断开的时候按过没按过不知道，等它再报
        c.live.drop("steerHeat");
        parser.forget();
        lastTrafficUp = woke = now;
        clock.reset();
        lag = 0;
        newest = -1;
        say("连上了，正在读");
        c.box.step(LABEL, "连上了");
    }

    /** 看一遍已经写下的日志：油量、电量、续航、里程、挡位的初值。返回 false 是这边不认这条命令 */
    private boolean past(Qnx q, String cmd, long ms, final Qnx.Keep keep) throws IOException {
        long from = c.pf.up();
        final int[] n = new int[1];
        Qnx.Done d = q.run(cmd, ms, 12 << 20, new Qnx.Sink() {
            @Override public boolean line(String raw) {
                String s = Qnx.human(raw);
                line.at = lastTrafficUp = c.pf.up();
                c.live.alive(line.at);
                long t = LogClock.stamp(s);
                if (t >= 0 && !LogClock.unset(t) && (newest < 0 || LogClock.after(t, newest))) newest = t;
                if (parser.feed(s, line.at, true, line)) n[0]++;
                return keep.on();
            }
        }, keep);
        c.box.step(LABEL, (cmd.equals(ALL) ? "看了全部旧日志：" : "看了旧日志：") + d.lines + " 行，认得 " + n[0] + " 行，用了 " + (c.pf.up() - from) + " 毫秒" + (d.cut == null ? "" : "，" + d.cut)
                + (d.code > 0 && n[0] == 0 ? "，返回 " + d.code : ""));
        return n[0] > 0 || d.code == 0 || !keep.on();
    }

    /** 上次突然断了：看一眼 QNX 上管开关机的程序写了什么，是整机重启还是只有安卓重启 */
    private void life(Qnx q, final Qnx.Keep keep) throws IOException {
        final List<String> a = new ArrayList<String>();
        q.run(LastRun.LIFE, 3000, 1 << 18, new Qnx.Sink() {
            @Override public boolean line(String raw) { a.add(Qnx.human(raw)); return keep.on(); }
        }, keep);
        c.past.qnx(a);
    }

    /** 实时的一段一段跟着读，直到不用读了，或者断线 */
    private void follow(Qnx q, Qnx.Keep keep) throws IOException {
        say("正常");
        Ears ears = new Ears(c.pf.up());
        // 挑着跟没有声音：跟一会儿全部的，看是它不管用，还是那几个程序本来就没写
        Tail odd = null;
        while (keep.on()) {
            Tail t = new Tail(q, keep, ears, odd);
            if (t.cmd.equals(LESS) && parser.drove() && !build.equals(CHECKED) && !build.equals(c.prefs.str("logSpeed", ""))) c.prefs.set("logSpeed", build);
            long first = t.cmd.equals(ALL) ? 45000 : 6000, quiet = t.cmd.equals(ALL) ? 45000 : 15000;
            Qnx.End e = q.tail(t.cmd + " -W", t, 60 * 60000L, first, quiet, keep);
            if (e == Qnx.End.ENOUGH) return;
            if (t.cmd.equals(ALL)) {
                if (e == Qnx.End.STOPPED) throw new IOException("日志自己停了");
                if (e == Qnx.End.QUIET) throw new IOException("45 秒没有新日志");
                if (t.back) odd = null; else if (odd != null) odd.fresh = true;
            } else if (e == Qnx.End.STOPPED) plain("这边不能挑着跟");
            else if (e == Qnx.End.QUIET) odd = t;
        }
    }

    /** 少的那几份里有没有车速 */
    private boolean tells() { return parser.drove() || build.equals(CHECKED) || build.equals(c.prefs.str("logSpeed", "")); }

    private void plain(String why) {
        plain = true;
        c.box.info(LABEL, why + "，这次改成跟全部的日志");
    }

    /** 跟着读的一段：定下跟哪几份，一行一行交给解析，该换一种跟法时说一声 */
    private final class Tail implements Qnx.Sink {
        final String cmd;
        private final Qnx q;
        private final Qnx.Keep keep;
        private final Ears ears;
        private final Tail odd;
        private final long from = c.pf.up();
        private long okAt = from;
        /** 跳过旧的：从哪一刻、日志里的几点算起，头一行是什么时候到的 */
        private long skipAt = -1, skipT, first;
        /** fresh 是来过新的一行了；back 是那几个程序又在写了，可以接着挑 */
        private boolean fresh, back;

        Tail(Qnx q, Qnx.Keep keep, Ears ears, Tail odd) {
            this.q = q;
            this.keep = keep;
            this.ears = ears;
            this.odd = odd;
            cmd = plain || odd != null ? ALL : parser.settled() && tells() ? LESS : MORE;
        }

        @Override public boolean line(String raw) throws IOException {
            if (!keep.on()) return false;
            long now = c.pf.up();
            String s = Qnx.human(raw);
            long t = LogClock.stamp(s);
            if (s.contains(Qnx.BORN) || !fresh && old(t, now)) return keep.on();
            fresh = true;
            lines++;
            lastTrafficUp = now;
            if (t >= 0) newest = t;
            line.at = clock.at(s, now);
            lag = clock.lag();
            if (lag < LATE) okAt = now;
            else if (now - okAt > LATE_FOR) throw new IOException("日志晚到 " + lag / 1000 + " 秒，重新接");
            c.live.alive(line.at);
            parser.feed(s, line.at, false, line);
            if (ears.deaf(s, now)) { parser.settled(false); q.again(); } else turn(s, now);
            return keep.on();
        }

        /** 万一它先把旧的倒一遍：旧的不能当成新的。一口气倒出来的，日志里的时刻跑得比真的快得多；照平常的快慢走，就是新的 */
        private boolean old(long t, long now) {
            if (t < 0 || newest < 0 || !LogClock.unset(t) && !LogClock.after(newest, t + 3000)) return false;
            if (skipAt < 0) first = now;
            if (skipAt < 0 || now - skipAt >= 1000 && t - skipT > 3 * (now - skipAt)) { skipAt = now; skipT = t; }
            return now - skipAt < SKIP && now - first < SKIP_MOST;
        }

        /** 该换一种跟法了没有 */
        private void turn(String s, long now) {
            if (cmd.equals(MORE)) {
                if (now - from > SUM) parser.settled(true);
                if (parser.settled() && tells() && parser.calm(now)) q.again();
            } else if (cmd.equals(LESS)) {
                // 换跟法的那一下没听到换挡：车动了还说是 P，就回去再听一遍
                if (!parser.settled() && now - from > 5000) q.again();
            } else if (odd != null && !plain && !back && ours(s)) {
                // 换成全部的马上就有，那就是挑着跟不管用；过了一阵才有，是它们刚才没写
                if (!odd.fresh && now - from < 3000) plain("挑着跟没有声音");
                else { back = true; q.again(); }
            }
        }
    }

    private static boolean ours(String s) {
        int p = QnxParser.proc(s);
        for (String x : OURS) if (p > 0 && s.startsWith(x, p)) return true;
        return false;
    }

    /**
     * 跟着读的时候只看得到开始时已经在跑的程序，后起的、重起过的看不到，要重新接。
     * 上着电时 PRO 和 CLST 最多静一两秒，哪个 20 秒没动静就重接一次；还是没有就越等越久，免得熄火以后一直接。
     */
    public static final class Ears {
        static final long FIRST = 20000, MOST = 600000;
        private long pro, clst, from, wait = FIRST;

        public Ears(long now) { pro = clst = from = now; }

        /** 听到一行。该重接了返回 true */
        public boolean deaf(String line, long now) {
            int p = QnxParser.proc(line);
            if (p > 0 && line.startsWith("PRO.", p)) pro = now;
            else if (p > 0 && line.startsWith("CLST.", p)) clst = now;
            if (pro > from && clst > from) wait = FIRST;
            if (now - Math.max(from, Math.min(pro, clst)) < wait) return false;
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
