package com.cockpitlab.core.cam;

import com.cockpitlab.core.json.Json;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** 环视里不用联网就能核对的部分：拼包、开停、拉直。和它们放在一个包里，才看得到里面。 */
public final class AroundCore {
    public interface Body { void run() throws Exception; }
    public interface To { void test(String name, Body b); }

    private AroundCore() { }

    private static void eq(Object want, Object got) { if (!String.valueOf(want).equals(String.valueOf(got))) throw new AssertionError("应为 <" + want + ">，实际 <" + got + ">"); }
    private static void yes(boolean b, String why) { if (!b) throw new AssertionError(why); }

    // ------------------------------------------------------------ 拼包

    /** 造包、喂进去、记下出来的东西 */
    private static final class Ear implements Rtp.Out {
        final Rtp rtp = new Rtp(this);
        final StringBuilder kinds = new StringBuilder();
        final List<byte[]> data = new ArrayList<>();
        final List<Long> times = new ArrayList<>();
        int seq = 65530, ts = -6000, id = 77;
        long us = 1000000;

        @Override public void frame(char kind, byte[] b, long t) { kinds.append(kind); data.add(b); times.add(t); }

        byte[] pack(byte[] body, boolean end) {
            byte[] o = new byte[12 + body.length];
            o[0] = (byte) 0x80;
            o[1] = (byte) (96 | (end ? 128 : 0));
            o[2] = (byte) (seq >> 8);
            o[3] = (byte) seq;
            for (int i = 0; i < 4; i++) { o[4 + i] = (byte) (ts >> 24 - i * 8); o[8 + i] = (byte) (id >> 24 - i * 8); }
            System.arraycopy(body, 0, o, 12, body.length);
            seq = seq + 1 & 0xffff;
            return o;
        }

        void in(byte[] p) {
            // 真的收包缓冲比包大，后面是上一个包剩下的
            byte[] b = new byte[2048];
            Arrays.fill(b, (byte) 0x77);
            System.arraycopy(p, 0, b, 0, p.length);
            rtp.feed(b, p.length, us);
            us += 200;
        }

        void next() { ts += 3000; us += 33333; }
        String got() { String s = kinds.toString(); kinds.setLength(0); return s; }
    }

    /** 一段画面数据。key 是完整的一张；top 是从最上面画起 */
    private static byte[] nal(boolean key, boolean top, int n, int seed) {
        byte[] b = new byte[n];
        new Random(seed).nextBytes(b);
        b[0] = (byte) (key ? 0x65 : 0x41);
        b[1] = (byte) (b[1] & 127 | (top ? 128 : 0));
        return b;
    }

    private static List<byte[]> split(byte[] nal, int part) {
        List<byte[]> l = new ArrayList<>();
        for (int at = 1; at < nal.length; at += part) {
            int n = Math.min(part, nal.length - at);
            byte[] o = new byte[n + 2];
            o[0] = (byte) (nal[0] & 0xE0 | 28);
            o[1] = (byte) (nal[0] & 31 | (at == 1 ? 128 : 0) | (at + n == nal.length ? 64 : 0));
            System.arraycopy(nal, at, o, 2, n);
            l.add(o);
        }
        return l;
    }

    private static byte[] stap(byte[]... nals) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(0x78);
        for (byte[] n : nals) { o.write(n.length >> 8); o.write(n.length); o.write(n, 0, n.length); }
        return o.toByteArray();
    }

    private static byte[] coded(byte[]... nals) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (byte[] n : nals) { o.write(0); o.write(0); o.write(0); o.write(1); o.write(n, 0, n.length); }
        return o.toByteArray();
    }

    private static byte[] tail(byte[] b, int... more) {
        byte[] o = Arrays.copyOf(b, b.length + more.length);
        for (int i = 0; i < more.length; i++) o[b.length + i] = (byte) more[i];
        return o;
    }

    private static void frame(Ear e, byte[] nal, int... drop) {
        List<byte[]> l = split(nal, 1000);
        for (int i = 0; i < l.size(); i++) {
            byte[] p = e.pack(l.get(i), i == l.size() - 1);
            boolean gone = false;
            for (int d : drop) gone |= d == i;
            if (!gone) e.in(p);
        }
        e.next();
    }

    /** 另一种编码器（x264）写的参数，长短、内容都和车上的不同 */
    private static final byte[] SPS2 = {0x67, 0x42, (byte) 0xc0, 0x1f, (byte) 0xd9, 0x00, (byte) 0xa0, 0x3d, (byte) 0xa1, 0x00, 0x00, 0x03, 0x00, 0x01, 0x00, 0x00, 0x03, 0x00, 0x3c, 0x0f, 0x18, 0x31, (byte) 0x92}, PPS2 = {0x68, (byte) 0xcb, (byte) 0x83, (byte) 0xcb, 0x20};

    public static void packets(To g) {
        g.test("参数：后面跟着没用的字节也量得准长短", () -> {
            for (byte[][] x : new byte[][][]{{H264.SPS, H264.PPS}, {SPS2, PPS2}}) {
                for (int[] junk : new int[][]{{}, {0}, {0, 0, 0}, {0x5a, 0x7f, 0xa4, 0xc9, 0xee, 0x13}, {255, 255}, {0x80}}) {
                    eq(x[0].length, H264.sps(tail(x[0], junk), 0, x[0].length + junk.length));
                    eq(x[1].length, H264.pps(tail(x[1], junk), 0, x[1].length + junk.length));
                }
                for (int n = 1; n < x[0].length - 1; n++) eq(-1, H264.sps(x[0], 0, n));
            }
        });

        g.test("一个包一段、几段合在一个包、一段拆成几个包，都拼得回来", () -> {
            Ear e = new Ear();
            byte[] k = nal(true, true, 5000, 1), p = nal(false, true, 700, 2), q = nal(false, true, 3000, 3);
            e.in(e.pack(tail(H264.SPS, 1, 2), false));
            e.in(e.pack(tail(H264.PPS, 0x5a, 0x7f, 0xa4, 0xc9, 0xee, 0x13), false));
            eq("", e.got());
            frame(e, k);
            eq("CK", e.got());
            yes(Arrays.equals(coded(H264.SPS, H264.PPS), e.data.get(0)), "参数不对");
            yes(Arrays.equals(coded(k), e.data.get(1)), "完整的一张不对");
            e.in(e.pack(p, true));
            e.next();
            eq("P", e.got());
            yes(Arrays.equals(coded(p), e.data.get(2)), "一个包的不对");
            frame(e, q);
            eq("P", e.got());
            yes(Arrays.equals(coded(q), e.data.get(3)), "拆开的不对");
            // 参数和画面合在一个包里，参数换了要再说一次
            byte[] k2 = nal(true, true, 600, 4);
            e.in(e.pack(stap(SPS2, PPS2, k2), true));
            eq("CK", e.got());
            yes(Arrays.equals(coded(SPS2, PPS2), e.data.get(4)), "新参数不对");
            // 参数没换就不再说
            e.next();
            e.in(e.pack(stap(SPS2, PPS2, k2), true));
            eq("K", e.got());
            eq(0L, e.rtp.lost);
        });

        g.test("一直没发参数：用车上录像程序的那一份", () -> {
            Ear e = new Ear();
            frame(e, nal(true, true, 100, 1));
            eq("CK", e.got());
            yes(Arrays.equals(coded(H264.SPS, H264.PPS), e.data.get(0)), "参数不对");
        });

        g.test("半路进来的：从完整的一张开始，前面的不要", () -> {
            Ear e = new Ear();
            for (int i = 0; i < 5; i++) frame(e, nal(false, true, 1500, i));
            eq("", e.got());
            frame(e, nal(true, true, 1500, 9));
            frame(e, nal(false, true, 1500, 9));
            eq("CKP", e.got());
        });

        g.test("编号和时刻绕回 0：不断、不乱，每张隔三十三毫秒", () -> {
            Ear e = new Ear();
            frame(e, nal(true, true, 3000, 1));
            for (int i = 0; i < 9; i++) frame(e, nal(false, true, 3000, i));
            eq("CKPPPPPPPPP", e.got());
            for (int i = 2; i < e.times.size(); i++) yes(Math.abs(e.times.get(i) - e.times.get(i - 1) - 33333) < 400, "隔了 " + (e.times.get(i) - e.times.get(i - 1)));
        });

        g.test("丢了一块：这张和后面的都不要，等下一张完整的", () -> {
            Ear e = new Ear();
            frame(e, nal(true, true, 5000, 1));
            frame(e, nal(false, true, 3000, 2));
            for (int lose = 0; lose < 3; lose++) {
                frame(e, nal(false, true, 3000, 3), lose);
                for (int i = 0; i < 6; i++) frame(e, nal(false, true, 3000, i));
                String s = e.got();
                yes(s.equals("CKP") || s.equals("KP") || s.isEmpty(), "花的也给出来了：" + s);
                frame(e, nal(true, true, 5000, 4));
                frame(e, nal(false, true, 800, 5));
                eq("KP", e.got());
            }
            eq(3L, e.rtp.lost);
        });

        g.test("完整的那张自己缺了一块：也不要，再等下一张", () -> {
            for (int lose = 0; lose < 5; lose++) {
                Ear e = new Ear();
                frame(e, nal(true, true, 5000, 1), lose);
                for (int i = 0; i < 4; i++) frame(e, nal(false, true, 2000, i));
                eq("", e.got());
                frame(e, nal(true, true, 5000, 2));
                eq("CK", e.got());
            }
        });

        g.test("一张分成上下两段的：丢了上半张，剩下的不算一张", () -> {
            Ear e = new Ear();
            e.in(e.pack(nal(true, true, 900, 1), false));
            e.in(e.pack(nal(true, false, 900, 2), true));
            eq("CK", e.got());
            yes(e.data.get(1).length == 1808, "两段没有拼在一起");
            e.next();
            e.pack(nal(true, true, 900, 3), false);
            byte[] low = e.pack(nal(true, false, 900, 4), true);
            e.us += 40000;
            e.in(low);
            e.next();
            for (int i = 0; i < 3; i++) frame(e, nal(false, true, 900, i));
            eq("", e.got());
        });

        g.test("来的次序乱了：不算丢，照样拼好", () -> {
            Ear e = new Ear(), f = new Ear();
            List<byte[]> l = new ArrayList<>();
            for (int n = 0; n < 12; n++) {
                List<byte[]> s = split(nal(n % 6 == 0, true, 4000, n), 1000);
                for (int i = 0; i < s.size(); i++) l.add(e.pack(s.get(i), i == s.size() - 1));
                e.next();
            }
            for (byte[] x : l) f.in(x);
            for (int i = 0; i + 1 < l.size(); i += 3) { byte[] t = l.get(i); l.set(i, l.get(i + 1)); l.set(i + 1, t); }
            // 头两个就反着来的话，第一张认不全，等第二张完整的
            e.in(l.get(1));
            for (int i = 0; i < l.size(); i++) if (i != 1) e.in(l.get(i));
            eq("CKPPPPPKPPPPP", f.got());
            eq("CKPPPPPKPPPPP", e.got());
            eq(0L, e.rtp.lost);
            for (int i = 0; i < e.data.size(); i++) yes(Arrays.equals(e.data.get(i), f.data.get(i)), "第 " + i + " 段不一样");
        });

        g.test("少的那个一直不来：三十毫秒后不等了，不会越攒越多", () -> {
            Ear e = new Ear();
            frame(e, nal(true, true, 900, 1));
            e.pack(nal(false, true, 900, 2), true);
            long at = e.us;
            int n = 0;
            while (e.rtp.lost == 0 && n++ < 40) { e.next(); e.us -= 28000; e.in(e.pack(nal(false, true, 900, 3), true)); }
            yes(e.rtp.lost == 1 && e.us - at < 45000, "等了 " + (e.us - at) + " 微秒，丢 " + e.rtp.lost);
            frame(e, nal(true, true, 900, 1));
            eq("CKK", e.got());
            // 一下子少了几千个，也是接着往下
            e.seq = e.seq + 5000 & 0xffff;
            frame(e, nal(false, true, 900, 1));
            frame(e, nal(true, true, 900, 1));
            eq("K", e.got());
            eq(5001L, e.rtp.lost);
        });

        g.test("从来不打“一张结束”的记号：看时刻变了就知道，认熟以后不用多等一张", () -> {
            Ear e = new Ear();
            for (int n = 0; n < 8; n++) {
                for (byte[] x : split(nal(n == 0, true, 2500, n), 1000)) e.in(e.pack(x, false));
                e.next();
                if (n < 3) eq(n == 0 ? "" : n == 1 ? "CK" : "P", e.got());
            }
            eq("PPPPPP", e.got());
        });

        g.test("包头带着别的东西、尾巴垫过：都去掉", () -> {
            Ear e = new Ear();
            byte[] k = nal(true, true, 500, 1), p = e.pack(k, true), o = new byte[p.length + 8 + 12 + 5];
            // 两个来源、一段两个字的扩展、垫了 5 个
            System.arraycopy(p, 0, o, 0, 12);
            o[0] = (byte) (0x80 | 16 | 32 | 2);
            o[12 + 8 + 3] = 2;
            System.arraycopy(k, 0, o, 12 + 8 + 12, k.length);
            o[o.length - 1] = 5;
            e.in(o);
            eq("CK", e.got());
            yes(Arrays.equals(coded(k), e.data.get(1)), "没去干净");
        });

        g.test("录像程序换了一个：旧的停了半秒才认新的；不是画面的包不理", () -> {
            Ear e = new Ear();
            frame(e, nal(true, true, 900, 1));
            Ear n = new Ear();
            n.id = 78;
            n.seq = 3;
            n.ts = 12345;
            byte[] x = n.pack(nal(true, true, 900, 2), true);
            e.in(x);
            e.in(new byte[]{1, 2, 3});
            e.in(new byte[40]);
            frame(e, nal(false, true, 900, 1));
            eq("CKP", e.got());
            long was = e.times.get(2);
            e.us += 600000;
            e.in(x);
            eq("K", e.got());
            yes(e.times.get(3) > was + 500000, "时刻没有接上");
        });

        g.test("那边的钟快一点慢一点：一直跟着，差得多了重新对", () -> {
            for (int per : new int[]{3010, 2990}) {
                Ear e = new Ear();
                for (int i = 0; i < 9000; i++) { e.in(e.pack(nal(i % 15 == 0, true, 50, i), true)); e.ts += per; e.us += 33133; }
                long off = e.times.get(e.times.size() - 1) - e.us;
                yes(Math.abs(off) < 45000, "差了 " + off + " 微秒");
                for (int i = 2; i < e.times.size(); i++) yes(e.times.get(i) > e.times.get(i - 1), "时刻倒着走");
                e.ts += 90000 * 60;
                e.in(e.pack(nal(false, true, 50, 1), true));
                yes(Math.abs(e.times.get(e.times.size() - 1) - e.us) < 1000, "没有重新对");
            }
        });
    }

    // ------------------------------------------------------------ 开和停

    /** 照着 next() 说的做，记下来 */
    private static final class Hand {
        final AroundPlan p = new AroundPlan();
        final StringBuilder did = new StringBuilder();
        long t = 1000000, life = 1800000, delay = 800;
        /** 这几路开了没有画面 */
        int dumb;
        boolean shut;
        final long[] at = new long[4];

        /** 过 ms 毫秒，每 50 毫秒看一次。画面 33 毫秒一张 */
        Hand run(long ms) {
            for (long end = t + ms; t < end; t += 50) {
                for (int i = 0; i < 4; i++) if (p.on(i) && (dumb >> i & 1) == 0 && t - at[i] >= delay) p.heard(i, t);
                AroundPlan.Job j = p.next(t);
                if (j == null) continue;
                did.append(did.length() == 0 ? "" : " ").append(j.start ? "开" + j.one() : "停" + Integer.toBinaryString(j.which)).append('@').append((t - 1000000) / 100 / 10.0);
                if (shut) { if (j.start) p.failed(j.one(), "登录不进去", t); else p.stuck(t); continue; }
                if (j.start) { p.begun(j.one(), t, life); at[j.one()] = t; } else p.stopped(j.which);
            }
            return this;
        }
        String did() { String s = did.toString(); did.setLength(0); return s; }
    }

    public static void plan(To g) {
        g.test("没人看就什么也不做；有人看马上开，走了以后再留二十秒", () -> {
            Hand h = new Hand();
            eq("", h.run(60000).did());
            h.p.join(2, h.t);
            h.run(50);
            eq("开2@60.0", h.did());
            h.run(60000);
            yes(h.p.alive(2), "没在播");
            h.p.leave(2, h.t);
            h.run(10000);
            h.p.join(2, h.t);
            h.run(5000);
            h.p.leave(2, h.t);
            eq("", h.did());
            h.run(30000);
            eq("停100@155.1", h.did());
            yes(!h.p.busy() && !h.p.dirty(), "停了还没放手");
        });

        g.test("四路一起要：最近要的先开，上一路出了画面就开下一路，不死等两秒", () -> {
            Hand h = new Hand();
            for (int i = 0; i < 4; i++) h.p.join(i, h.t + i);
            h.run(5000);
            eq("开3@0.0 开2@0.8 开1@1.6 开0@2.4", h.did());
            // 上一路迟迟没有画面，隔两秒多也接着开
            h = new Hand();
            h.dumb = 8;
            for (int i = 0; i < 4; i++) h.p.join(i, h.t + i);
            h.run(5000);
            eq("开3@0.0 开2@2.2 开1@3.0 开0@3.8", h.did());
        });

        g.test("打转向要的那一路排到最前面，只是热着的让一让", () -> {
            Hand h = new Hand();
            h.p.warm(0, true, h.t);
            h.p.warm(1, true, h.t);
            h.p.join(3, h.t);
            h.run(100);
            h.p.join(1, h.t);
            h.run(5000);
            eq("开3@0.0 开1@0.8 开0@1.6", h.did());
        });

        g.test("没有画面：隔 4、8、16、32、60 秒再试，越试越慢，有人刚来看就快一点", () -> {
            Hand h = new Hand();
            h.dumb = 15;
            h.p.join(0, h.t);
            h.run(260000);
            // 每次等 7 秒才算没成；隔得久的，先去停一次
            eq("开0@0.0 停1@7.0 开0@11.0 停1@18.1 开0@26.1 停1@33.1 开0@49.1 停1@56.2 开0@88.2 停1@95.2 开0@155.2 停1@162.3 开0@222.3 停1@229.3", h.did());
            yes(h.p.why(0) != null && h.p.tries(0) == 7, "没说原因：" + h.p.why(0) + " " + h.p.tries(0));
            h.p.leave(0, h.t);
            eq("", h.run(100000).did());
            h.p.join(0, h.t);
            h.dumb = 0;
            h.run(3000);
            eq("开0@360.0", h.did());
            eq(null, h.p.why(0));
            // 播稳了，前面的就不算了
            h.run(20000);
            eq(0, h.p.tries(0));
        });

        g.test("播着播着断了：四秒没画面就重开", () -> {
            Hand h = new Hand();
            h.p.join(0, h.t);
            h.run(30000);
            h.dumb = 1;
            h.run(4500);
            eq("开0@0.0 开0@34.0", h.did());
            eq("画面断了", h.p.why(0));
            h.dumb = 0;
            h.run(3000);
            eq(null, h.p.why(0));
        });

        g.test("录满之前换新的：正看着的到 29 分钟才换，只是热着的一半就换", () -> {
            Hand h = new Hand();
            h.p.join(0, h.t);
            h.p.warm(1, true, h.t);
            h.run(3600000);
            eq("开0@0.0 开1@0.8 开1@900.8 开0@1740.0 开1@1800.8 开1@2700.8 开0@3480.0", h.did());
            eq(null, h.p.why(0));
            h.p.leave(0, h.t);
            h.p.warm(1, false, h.t);
            h.run(21000);
            eq("停11@3620.0", h.did().replace("停1@3620.0 停10@3620.0", "停11@3620.0"));
        });

        g.test("只是热着的，试几次不成就算了；再开车时重新来", () -> {
            Hand h = new Hand();
            h.dumb = 15;
            h.p.warm(2, true, h.t);
            h.run(1800000);
            eq(5, h.did().split("开").length - 1);
            h.p.warm(2, false, h.t);
            h.p.warm(2, true, h.t);
            h.run(1000);
            yes(h.did().startsWith("开2"), "没有重新来");
        });

        g.test("登录不进去：也是越试越慢，停的时候也一样", () -> {
            Hand h = new Hand();
            h.shut = true;
            h.p.join(0, h.t);
            h.run(30000);
            eq("开0@0.0 开0@4.0 开0@12.0 开0@28.0", h.did());
            eq("登录不进去", h.p.why(0));
            h.p.leave(0, h.t);
            h.shut = false;
            h.p.join(1, h.t);
            h.run(2000);
            h.p.leave(1, h.t);
            h.run(1000);
            h.did();
            h.shut = true;
            h.run(60000);
            eq("停10@52.0 停10@56.0 停10@64.0 停10@80.0", h.did());
            h.shut = false;
            h.run(60000);
            eq("停10@112.0", h.did());
            yes(!h.p.dirty(), "停了还没放手");
        });

        g.test("上次没来得及停的：过一会儿去停；有人先来看，那一路先开，别的接着停", () -> {
            Hand h = new Hand();
            h.p.leftover(h.t + 20000, h.t + 1860000);
            h.run(25000);
            eq("停1111@20.0", h.did());
            h = new Hand();
            h.p.leftover(h.t + 20000, h.t + 1860000);
            h.p.join(1, h.t + 3000);
            h.run(25000);
            eq("开1@0.0 停1101@20.0", h.did());
            // 一直登录不进去，录满的时候它们自己也停了，不用再管
            h = new Hand();
            h.shut = true;
            h.p.leftover(h.t + 20000, h.t + 1860000);
            h.run(1900000);
            yes(!h.p.dirty(), "早就自己停了，还惦记着");
        });

        g.test("退出：不管谁在看，马上都停", () -> {
            Hand h = new Hand();
            h.p.join(0, h.t);
            h.p.warm(3, true, h.t);
            h.run(5000);
            h.did();
            h.p.quit();
            h.run(100);
            eq("停1001@5.0", h.did());
            yes(!h.p.busy(), "还有事");
        });
    }

    // ------------------------------------------------------------ 拉直

    private static final String[] KEY = {"front", "back", "left", "right"};

    public static void lens(To g) {
        g.test("镜头：从画面到方向、从方向回画面，来回对得上", () -> {
            double[] d = new double[3], b = new double[2];
            for (int c = 0; c < 4; c++) for (double u = .02; u < 1; u += .06) for (double v = .02; v < 1; v += .06) {
                if (!Lens.CAR.ray(c, u, v, d)) continue;
                double left = Lens.CAR.look(c, d[0] * 5, d[1] * 5, d[2] * 5, b);
                yes(left > -.01 && Math.abs(b[0] - u) < 1e-5 && Math.abs(b[1] - v) < 1e-5, c + "：" + u + "," + v + " → " + b[0] + "," + b[1]);
            }
        });

        g.test("镜头装在哪、朝哪边：前后左右都对，左边镜头里车头在右、右边镜头里车头在左", () -> {
            double[][] to = {{0, 1}, {0, -1}, {-1, 0}, {1, 0}}, at = {{0, 2.39, .85}, {.05, -2.49, 1.06}, {-1.04, .71, 1.25}, {1.02, .71, 1.24}};
            double[] b = new double[2];
            for (int c = 0; c < 4; c++) {
                for (int i = 0; i < 3; i++) yes(Math.abs(Lens.CAR.place(c)[i] / 100 - at[c][i]) < .01, KEY[c] + " 的位置不对：" + Arrays.toString(Lens.CAR.place(c)));
                yes(Lens.CAR.look(c, to[c][0], to[c][1], -.3, b) > 0 && Math.abs(b[0] - .5) < .02 && b[1] > .3 && b[1] < .6, KEY[c] + " 的正前方不在中间：" + b[0] + "," + b[1]);
            }
            Lens.CAR.look(2, -1, 1, 0, b);
            yes(b[0] > .6, "左：" + b[0]);
            Lens.CAR.look(3, 1, 1, 0, b);
            yes(b[0] < .4, "右：" + b[0]);
        });

        g.test("标定：车上那种写法读得进来，存下去再读一样；不像真的不要", () -> {
            Map<String, Object> m = Lens.CAR.map();
            Lens l = Lens.of(Json.parseObj(Json.write(m)));
            yes(l != null, "自己写的都读不回来");
            double[] a = new double[2], b = new double[2];
            for (int c = 0; c < 4; c++) {
                for (int i = 0; i < 3; i++) yes(Math.abs(l.place(c)[i] - Lens.CAR.place(c)[i]) < .01, "位置变了");
                Lens.CAR.look(c, -.4 + c, .3, -.5, a);
                l.look(c, -.4 + c, .3, -.5, b);
                yes(Math.abs(a[0] - b[0]) < 1e-6 && Math.abs(a[1] - b[1]) < 1e-6, "方向变了");
            }
            eq(null, Lens.of(Json.map()));
            eq(null, Lens.of(Json.parseObj("{\"front\":{\"R_bev\":[1,2,3],\"t\":[]}}")));
            // 左右写反了、焦距离谱、转得不成样子
            Map<String, Object> x = Lens.CAR.map();
            x.put("left", m.get("right"));
            eq(null, Lens.of(x));
            x = Lens.CAR.map();
            x.put("intrinsic_dis", Arrays.<Object>asList(3, 0, 640, 0, 3, 480, 0, 0, 1));
            eq(null, Lens.of(x));
            x = Lens.CAR.map();
            x.put("front", Json.map("R_bev", Arrays.<Object>asList(1, 0, 0, 0, 1, 0, 0, 0, 2), "t", Arrays.<Object>asList(0, 0, 0)));
            eq(null, Lens.of(x));
        });
    }

    /** 给外面画图核对用：拉直以后每一点取原图哪里 */
    public static float[] mesh(int seat, boolean back, Eyes.Look look, float wider, int n, int m) { return Lens.CAR.mesh(seat, back, look.corners(wider), n, m); }

    /** 世界里的一个方向在那个镜头的画面上是哪一点，返回离画面边多少像素 */
    public static double look(int seat, double x, double y, double z, double[] to) { return Lens.CAR.look(seat, x, y, z, to); }
}
