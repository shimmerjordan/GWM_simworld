package com.cockpitlab.sim;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.Callable;

/** 极小的测试框架：一组一个线程，互不依赖，同时跑。 */
final class T {
    interface Body { void run() throws Exception; }

    static final class Group {
        final String name;
        final List<String> ok = new ArrayList<>(), bad = new ArrayList<>();
        Group(String name) { this.name = name; }

        void test(String n, Body b) {
            long t = System.nanoTime();
            try { b.run(); ok.add(n); }
            catch (Throwable e) {
                StringBuilder at = new StringBuilder();
                int k = 0;
                // 帮手方法里抛的，要看得出是哪一行叫的它
                for (StackTraceElement x : e.getStackTrace())
                    if (!x.getClassName().endsWith(".T") && !x.getClassName().contains("T$") && (k == 0 || x.getClassName().contains(".sim.")) && k++ < 3) at.append(k > 1 ? " ← " : "").append(x);
                bad.add(n + "\n      " + e + "\n      " + at);
            }
            long ms = (System.nanoTime() - t) / 1000000;
            if (ms > 5000) System.out.println("  慢：" + name + " / " + n + " " + ms + " ms");
        }
    }

    interface Suite { void run(Group g) throws Exception; }

    static final Map<String, Suite> SUITES = new TreeMap<>();

    static void eq(Object want, Object got) {
        if (want instanceof Number a && got instanceof Number b) { if (a.doubleValue() == b.doubleValue()) return; }
        else if (want == null ? got == null : want.equals(got)) return;
        String a = String.valueOf(want), b = String.valueOf(got);
        int i = 0;
        while (i < a.length() && i < b.length() && a.charAt(i) == b.charAt(i)) i++;
        int f = a.length() + b.length() > 200 ? Math.max(0, i - 60) : 0;
        throw new AssertionError((f > 0 ? "从第 " + i + " 个字开始不同：" : "") + "应为 <" + a.substring(f, Math.min(a.length(), f + 140)) + ">，实际 <" + b.substring(Math.min(f, b.length()), Math.min(b.length(), f + 140)) + ">");
    }

    static void near(double want, double got, double tol) {
        if (!(Math.abs(want - got) <= tol)) throw new AssertionError("应接近 " + want + "，实际 " + got);
    }

    static void yes(boolean b, String why) { if (!b) throw new AssertionError(why); }

    static <E extends Throwable> E fails(Class<E> type, Body b) {
        try { b.run(); }
        catch (Throwable t) {
            if (type.isInstance(t)) return type.cast(t);
            throw new AssertionError("应抛 " + type.getSimpleName() + "，实际 " + t, t);
        }
        throw new AssertionError("应抛 " + type.getSimpleName() + "，却没有出错");
    }

    /** GitHub 的机器时快时慢，卡时间的地方都放宽这么多倍 */
    static final int SLOW = System.getenv("GITHUB_ACTIONS") == null ? 1 : 3;

    /** 等条件成立，最多 ms 毫秒 */
    static void await(String what, long ms, Callable<Boolean> c) throws Exception {
        long end = System.nanoTime() + ms * 1000000 * SLOW;
        while (System.nanoTime() < end) { if (c.call()) return; Thread.sleep(15); }
        throw new AssertionError("等了 " + ms + " 毫秒还没有：" + what);
    }

    static File tmp() throws IOException {
        File f = Files.createTempDirectory(new File(System.getProperty("tmp")).toPath(), "t").toFile();
        return f;
    }

    public static void main(String[] a) throws Exception {
        G2d.fonts(new File("assets/fonts/B612-Bold.ttf"));
        CoreTests.add();
        NetTests.add();
        UiTests.add();
        CapTests.add();
        TellTests.add();
        HubTests.add();
        LiveTests.add();
        EnergyTests.add();
        CarTests.add();
        PoseTests.add();
        RunTests.add();
        BenchTests.add();
        BusTests.add();
        KeyTests.add();
        BoardTests.add();
        UpTests.add();
        CamTests.add();
        PocketTests.add();
        AroundTests.add();
        AroundLive.add();
        List<Group> gs = new ArrayList<>();
        List<Thread> ts = new ArrayList<>();
        for (Map.Entry<String, Suite> e : SUITES.entrySet()) {
            if (a.length > 0 && !e.getKey().matches(a[0])) continue;
            Group g = new Group(e.getKey());
            gs.add(g);
            Thread t = new Thread(() -> {
                try { e.getValue().run(g); } catch (Throwable x) { g.bad.add("整组中断 " + x + " @ " + (x.getStackTrace().length > 0 ? x.getStackTrace()[0] : "")); }
            });
            ts.add(t);
            t.start();
        }
        for (Thread t : ts) t.join();
        int ok = 0, bad = 0;
        for (Group g : gs) {
            ok += g.ok.size();
            bad += g.bad.size();
            System.out.println((g.bad.isEmpty() ? "通过 " : "失败 ") + g.name + "：" + g.ok.size() + "/" + (g.ok.size() + g.bad.size()));
            for (String s : g.bad) System.out.println("    ✗ " + s);
        }
        System.out.println("合计 " + ok + " 通过，" + bad + " 失败");
        System.exit(bad == 0 && ok > 0 ? 0 : 1);
    }
}
