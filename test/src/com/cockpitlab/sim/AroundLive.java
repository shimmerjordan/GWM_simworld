package com.cockpitlab.sim;

import com.cockpitlab.core.cam.CamWire;
import com.cockpitlab.core.cam.Eyes;
import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.net.CarClient;
import com.cockpitlab.core.net.PageApi;
import com.cockpitlab.core.sig.Sig;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import static com.cockpitlab.sim.T.*;

/** 环视从头走到尾：假的 QNX，真的登录、真的收包，一直到手机和小窗。 */
final class AroundLive {
    /** 一台有环视的车。一直有人报挡位和车速，和真的一样 */
    private static final class Car implements AutoCloseable {
        /** 几组同时在跑，收画面的端口一共只能往后挪五次，电脑也忙不过来。所以最多三台一起开着 */
        private static final Semaphore ROOM = new Semaphore(3);
        { ROOM.acquireUninterruptibly(); }
        final FakeQnx q = new FakeQnx(0, false);
        final NetTests.Rig r = new NetTests.Rig().pair();
        final Sim s = r.s;
        private final ScheduledExecutorService feed = Executors.newSingleThreadScheduledExecutor(x -> { Thread t = new Thread(x, "feed"); t.setDaemon(true); return t; });

        Car() throws Exception {
            q.cam.warm = 150;
            s.qnx(q);
            feed.scheduleAtFixedRate(s::feedOnce, 0, 200, TimeUnit.MILLISECONDS);
        }

        Map<String, Object> act(Object... kv) { return Json.parseObj(new PageApi(s.app()).call(Json.write(Json.map(kv)))); }
        Map<String, Object> set(Object... kv) { return act("act", "camSet", "set", Json.map(kv)); }
        Map<String, Object> cams() { return Json.obj(act("act", "state").get("cams")); }
        Map<String, Object> ring() { return Json.obj(cams().get("ring")); }
        List<Object> list() { return Json.arr(cams().get("list")); }
        Map<String, Object> cam(int n) { return Json.obj(list().get(n - 4)); }
        Map<String, Object> run(int n) { return Json.obj(cam(n).get("run")); }

        Car open() throws Exception {
            eq(null, set("ring", true).get("error"));
            await("查完打开", 5000, () -> Json.bool(ring(), "on", false));
            return this;
        }

        /** 以前顺利开成过、位置也认过，正在路上开着 */
        Car road() throws Exception {
            open();
            s.app().prefs.set("ringGood", 3);
            act("act", "camSure");
            s.set(Sig.SPEED, 40.0);
            s.set(Sig.GEAR, "D");
            s.feedOnce();
            return this;
        }

        void turn(int v) { s.set(Sig.TURN, (double) v); s.feedOnce(); }

        /** 钟一秒一秒地快进，画面照常在来 */
        void pass(long ms) throws Exception { for (long t = 0; t < ms; t += 1000) { s.machine.advance(1000); Thread.sleep(60); } }

        /** 快进到成立为止。电脑忙的时候真的钟也在走，所以不按次数算 */
        void until(String what, java.util.concurrent.Callable<Boolean> x) throws Exception { for (int i = 0; i < 90 && !x.call(); i++) pass(1000); wait(what, 3000, x); }

        Phone phone(int cam) throws IOException { return new Phone(this, r.cli.open("/api/cam?raw=1&w=640&id=q" + cam, 8000), cam); }

        /** 没等到的时候，看看应用自己记了什么 */
        String tale() {
            StringBuilder b = new StringBuilder("；在录 " + q.recording() + " 路");
            for (var l : s.app().box.after(0, 500)) if (l.tag.equals("环视") || l.tag.equals("摄像头")) b.append("\n        ").append(l.wall % 100000).append(' ').append(l.msg);
            for (Object o : list()) b.append("\n        ").append(Json.write(Json.obj(o).get("run")));
            return b.toString();
        }

        void wait(String what, long ms, java.util.concurrent.Callable<Boolean> x) throws Exception {
            try { await(what, ms, x); } catch (AssertionError e) { throw new AssertionError(e.getMessage() + tale()); }
        }

        @Override public void close() throws Exception {
            try { feed.shutdownNow(); if (s.app() == r.c) r.stop(); else s.quit(); q.close(); }
            finally { ROOM.release(); }
        }
    }

    /** 手机那头看着一路，收到的都记下来 */
    private static final class Phone implements AutoCloseable {
        private final Car c;
        private final CarClient.Stream in;
        final int seat;
        final StringBuffer kinds = new StringBuffer();
        final List<CamWire.Frame> got = Collections.synchronizedList(new ArrayList<>());
        /** 头一张等了多少毫秒 */
        volatile long first = -1;
        volatile String said = "", ended;
        /** 车机说画面是原样的，要手机照这个摆 */
        volatile Map<String, Object> lie;

        Phone(Car c, CarClient.Stream in, int cam) {
            this.c = c;
            this.in = in;
            seat = FakeCamcorder.SEAT[cam - 4];
            long from = System.nanoTime();
            Thread t = new Thread(() -> {
                try {
                    for (CamWire.Frame f; (f = CamWire.read(in.in)) != null; ) {
                        if (f.kind == 'N') { said = f.text(); continue; }
                        if (f.kind == 'L') { lie = Json.parseObj(f.text()); continue; }
                        if (f.kind == 'E') { ended = f.text(); return; }
                        if (f.kind != 'C' && first < 0) first = (System.nanoTime() - from) / 1000000;
                        got.add(f);
                        kinds.append(f.kind);
                    }
                } catch (IOException e) { /* 断了 */ }
                if (ended == null) ended = "断了";
            }, "phone");
            t.setDaemon(true);
            t.start();
        }

        void more(int n) throws Exception { int want = kinds.length() + n; c.wait("再来 " + n + " 张", 12000, () -> kinds.length() >= want); }

        /** 收到的是不是都解得开：从完整的一张开始，一张接一张不缺。返回看到几张 */
        int whole() throws IOException {
            Map<Integer, Integer> at = new HashMap<>();
            int n = 0, was = -1, seen = 0;
            for (byte[] b : FakeCamcorder.clip(seat)) if ((b[0] & 31) == 1 || (b[0] & 31) == 5) at.put(sum(b), n++);
            for (CamWire.Frame f : new ArrayList<>(got)) {
                if (f.kind == 'C') continue;
                // 前面多四个字节的起始码
                Integer i = at.get(sum(Arrays.copyOfRange(f.data, 4, f.data.length)));
                yes(i != null, "收到了一张录像里没有的画面");
                eq(i % 15 == 0, f.kind == 'K');
                yes(f.kind == 'K' || i == was + 1, "第 " + i + " 张接在第 " + was + " 张后面，会花");
                was = i;
                seen++;
            }
            return seen;
        }

        private static int sum(byte[] b) { return Arrays.hashCode(b); }

        @Override public void close() { in.close(); }
    }

    private static long middle(List<Long> l) { List<Long> s = new ArrayList<>(l); Collections.sort(s); return s.get(s.size() / 2); }

    private static Map<String, Eyes.Pane> panes(Car c) { return c.s.platform().eyes.panes(); }

    /** 某个小窗从 from 起过了多久有画面 */
    private static long shown(Car c, String where, String cam, long from) throws Exception {
        SimEyes e = c.s.platform().eyes;
        c.wait(where + " 出画面", 9000, () -> { Eyes.Pane p = e.panes().get(where); SimEyes.Ring r = p == null ? null : e.ring(p); return r != null && r.cam.equals(cam) && r.got > 0; });
        SimEyes.Ring r = e.ring(e.panes().get(where));
        return (r.from - from) / 1000000 + r.first;
    }

    static void add() {
        T.SUITES.put("环视开关", g -> {
            g.test("开关：先查有没有录像程序，查完换成四路；关掉就换回来；手机改不了", () -> {
                try (Car c = new Car()) {
                    eq(4, c.list().size());
                    eq("0", Json.obj(c.list().get(0)).get("id"));
                    eq(false, c.ring().get("on"));
                    yes(String.valueOf(c.ring().get("about")).contains("只取画面"), "没有说清楚做什么");
                    eq(403, NetTests.code(() -> c.r.cli.post("/api/do", Json.map("act", "camSet", "set", Json.map("ring", true)))));
                    c.open();
                    List<String> ids = new ArrayList<>(), seats = new ArrayList<>();
                    for (Object o : c.list()) { ids.add(Json.str(Json.obj(o), "id", "")); seats.add(Json.str(Json.obj(o), "seat", "")); }
                    eq("[q4, q5, q6, q7]", ids.toString());
                    eq("[left, rear, right, front]", seats.toString());
                    await("查完就退出登录", 2000, () -> c.q.logins() == 0);
                    eq(0, c.q.recorded.get());
                    // 位置还没人看过，不能拿来打转向
                    yes(String.valueOf(c.set("turn", true).get("error")).contains("标对了位置"), "没拦住");
                    eq(null, c.act("act", "camSure").get("error"));
                    eq(null, c.set("turn", true).get("error"));
                    eq(true, c.ring().get("sure"));
                    eq(null, c.set("ring", false).get("error"));
                    eq("0", Json.obj(c.list().get(0)).get("id"));
                    eq(false, Json.obj(c.cams().get("set")).get("turn"));
                }
            });

            g.test("没有录像程序、连不上仪表系统：开关不打开，说得清为什么", () -> {
                try (Car c = new Car()) {
                    c.q.noCam = true;
                    c.set("ring", true);
                    await("查完", 5000, () -> c.ring().get("why") != null);
                    yes(String.valueOf(c.ring().get("why")).contains("没有录像程序"), "没说原因：" + c.ring().get("why"));
                    eq(false, c.ring().get("on"));
                    eq("0", Json.obj(c.list().get(0)).get("id"));
                    c.q.close();
                    c.set("ring", true);
                    await("又查完", 9000, () -> !Json.bool(c.ring(), "busy", true));
                    yes(c.ring().get("why") != null && !Json.bool(c.ring(), "on", true), "连不上也打开了");
                }
            });

            g.test("读回这台车自己的标定；文件不对就用坦克 400 的", () -> {
                try (Car c = new Car()) {
                    c.q.file("/etc/gwalgserver/p02-1/config/avm/camera_info.json", "{\"front\": 3}");
                    c.open();
                    eq(null, c.s.app().prefs.raw("ringLens"));
                    float[] a = c.s.app().cams.mesh("q7", new Eyes.Look("flat", 0, false, 1, 0, 0), 1, 32, 24);
                    eq(33 * 25 * 3, a.length);
                    eq(null, c.s.app().cams.mesh("q7", Eyes.Look.PLAIN, 1, 32, 24));
                }
            });

            g.test("第一次只能停好车再开：在走、不知道停没停都不行", () -> {
                try (Car c = new Car().open()) {
                    c.s.set(Sig.SPEED, 30.0);
                    c.s.set(Sig.GEAR, "D");
                    c.s.feedOnce();
                    eq(409, NetTests.code(() -> c.phone(4)));
                    yes(String.valueOf(c.cams().get("hold")).contains("挂 P 挡"), "没说要停好车");
                    c.feed.shutdownNow();
                    c.s.machine.advance(9000);
                    yes(String.valueOf(c.cams().get("hold")).contains("实车数据"), "不知道停没停也没拦：" + c.cams().get("hold"));
                    eq(409, NetTests.code(() -> c.phone(4)));
                    // 等红灯时挡位断了几秒：别处当它停着，这里不算
                    c.s.app().feed(Sig.SPEED, 0, "自检", 10);
                    eq(true, c.s.app().truth.parked(c.s.app().pf.up()));
                    yes(String.valueOf(c.cams().get("hold")).contains("挂 P 挡"), "挂着 D 挡等红灯也放行了：" + c.cams().get("hold"));
                    eq(409, NetTests.code(() -> c.phone(4)));
                    eq(0, c.q.recorded.get());
                }
            });

            g.test("设置页的小图：慢慢地来，没人看就停", () -> {
                try (Car c = new Car().open()) {
                    byte[][] b = {null};
                    await("有图", 9000, () -> (b[0] = c.s.app().cams.peek("q5", 320)) != null);
                    var img = javax.imageio.ImageIO.read(new ByteArrayInputStream(b[0]));
                    eq(320, img.getWidth());
                    int sky = img.getRGB(110, 20);
                    yes((sky >> 16 & 255) > (sky & 255) + 60, "后面镜头的天是橙的，这里是 " + Integer.toHexString(sky));
                    await("没人看就停", 9000, () -> c.s.machine.camsOpen.get() == 0);
                }
            });
        });

        T.SUITES.put("环视观看", g -> {
            g.test("手机看一路：原样转发，开好就退出登录；后来的马上有画面；都走了过一会儿停掉、删干净", () -> {
                try (Car c = new Car().open()) {
                    Phone a = c.phone(4);
                    a.more(40);
                    yes(a.kinds.toString().startsWith("CK"), "开头是 " + a.kinds);
                    yes(a.whole() >= 38, "少了");
                    eq(1, a.lie.get("zoom"));
                    eq(1, c.q.recording());
                    await("退出登录", 4000, () -> c.q.logins() == 0);
                    Phone b = c.phone(4);
                    b.more(20);
                    yes(b.first < 500 * SLOW, "后来的等了 " + b.first + " 毫秒");
                    b.whole();
                    eq(1, c.q.recorded.get());
                    System.out.println("  环视 第一个看的 " + a.first + " 毫秒（录像程序自己要 " + c.q.cam.warm + "），后来的 " + b.first + " 毫秒");
                    await("算出快慢", 3000, () -> Json.num(c.run(4), "fps", 0) > 26);
                    Map<String, Object> m = c.run(4);
                    eq(true, m.get("live"));
                    eq(2, m.get("users"));
                    eq(0, m.get("lost"));
                    yes(Json.num(m, "first", 0) > 100 && Json.num(m, "kbps", 0) > 300, "状况不对：" + m);
                    // 只是转个方向、放大，手机自己会；拉直的要在车机上重做
                    eq(null, c.act("act", "camLook", "id", "q4", "look", Json.map("turn", 90, "zoom", 2)).get("error"));
                    try (Phone x = c.phone(4)) { x.more(3); x.whole(); eq(90, x.lie.get("turn")); eq(2, x.lie.get("zoom")); }
                    eq(null, c.act("act", "camLook", "id", "q4", "look", Json.map("view", "flat")).get("error"));
                    try (Phone x = c.phone(4)) { x.more(2); eq("JJ", x.kinds.substring(0, 2)); eq(null, x.lie); }
                    a.close();
                    b.close();
                    await("都走了", 5000, () -> Json.num(c.run(4), "users", 9) == 0);
                    c.pass(8000);
                    eq(1, c.q.recording());
                    c.until("停掉", () -> c.q.recording() == 0 && c.q.file("/tmp/ck_cam4.cfg") == null);
                    await("记号也去掉、退出登录", 3000, () -> c.s.app().prefs.raw("ringLeft") == null && c.q.logins() == 0);
                    eq(1, c.q.recorded.get());
                    yes(c.q.peak <= 1, "同时登录了 " + c.q.peak + " 个");
                }
            });

            g.test("四路一起看：一路接一路地开，都是完整的，一共只登录一个", () -> {
                try (Car c = new Car().open()) {
                    Phone[] l = new Phone[4];
                    long t = System.nanoTime();
                    for (int i = 0; i < 4; i++) l[i] = c.phone(4 + i);
                    for (Phone x : l) c.wait("出画面", 12000, () -> x.first >= 0);
                    System.out.println("  环视 四路都有画面用了 " + (System.nanoTime() - t) / 1000000 + " 毫秒：" + l[0].first + "、" + l[1].first + "、" + l[2].first + "、" + l[3].first);
                    for (Phone x : l) x.more(45);
                    for (Phone x : l) x.whole();
                    eq(4, c.q.recording());
                    await("退出登录", 4000, () -> c.q.logins() == 0);
                    eq(1, c.q.peak);
                    // 车机上按了关，手机马上知道，那边都停掉
                    c.set("ring", false);
                    await("断开", 2000, () -> l[0].ended != null && l[3].ended != null);
                    yes(l[0].ended.contains("关掉了环视"), l[0].ended);
                    c.until("都停了", () -> c.q.recording() == 0);
                }
            });

            g.test("连不上：手机上说得清，越试越慢，好了自己接上", () -> {
                try (Car c = new Car().open()) {
                    c.q.others = 8;
                    Phone a = c.phone(4);
                    await("说原因", 20000, () -> a.said.contains("还在试"));
                    yes(c.cam(4).get("bad") != null && Json.num(c.run(4), "tries", 0) >= 1, "状况里没有原因：" + c.cam(4));
                    c.q.others = 0;
                    c.pass(6000);
                    a.more(5);
                    eq(null, c.cam(4).get("bad"));
                    a.whole();
                }
            });
        });

        T.SUITES.put("环视故障", g -> {
            g.test("丢包、乱序：不花，丢了的等下一张完整的；拔掉再来也接着播", () -> {
                try (Car c = new Car().open()) {
                    c.q.cam.loss = 1.5;
                    c.q.cam.swap = 9;
                    Phone a = c.phone(6);
                    a.more(120);
                    int n = a.whole();
                    Map<String, Object> m = c.run(6);
                    yes(Json.num(m, "lost", 0) > 0 && Json.num(m, "dropped", 0) > 0, "没有丢过：" + m);
                    c.q.cam.loss = c.q.cam.swap = 0;
                    // 录像程序自己没了：四秒没有画面就重开，手机不用重连
                    long t = System.nanoTime();
                    c.q.recorder(6).kill();
                    await("重开了一次", 9000, () -> c.q.recorded.get() == 2 && c.q.recording() == 1);
                    a.more(30);
                    System.out.println("  环视 丢百分之一点五：收到 " + n + " 张都不花，" + m.get("lost") + " 个包没到，扔了 " + m.get("dropped") + " 张；录像程序没了，" + (System.nanoTime() - t) / 1000000 + " 毫秒后又看了 30 张");
                    eq(null, a.ended);
                    a.whole();
                }
            });

            g.test("不写文件就没画面的车：自动换第二种录法，记住，下一路直接用它", () -> {
                try (Car c = new Car().open()) {
                    c.q.cam.fussy = true;
                    Phone a = c.phone(4);
                    await("开了第一次", 5000, () -> c.q.recorded.get() == 1);
                    Thread.sleep(300);
                    c.pass(8000);
                    await("说在试", 3000, () -> a.said.contains("还在试"));
                    c.pass(5000);
                    a.more(10);
                    a.whole();
                    eq(1, (int) c.s.app().prefs.num("ringHow", 0));
                    yes(c.q.file("/tmp/ck_cam4.cfg").contains("OutFile=/tmp/ck_cam4.out"), "没有换录法");
                    int n = c.q.recorded.get();
                    Phone b = c.phone(6);
                    b.more(5);
                    eq(n + 1, c.q.recorded.get());
                }
            });
        });

        T.SUITES.put("环视登录", g -> {
            g.test("读日志的一直登录着：环视另占一个，最多两个，日志不断", () -> {
                try (Car c = new Car()) {
                    c.s.app().onUi(() -> { c.s.app().qnxLink(true); return null; });
                    await("日志登录了", 5000, () -> c.q.logins() == 1);
                    c.open();
                    Phone a = c.phone(4);
                    a.more(10);
                    await("环视退出来，日志还在", 4000, () -> c.q.logins() == 1);
                    eq(2, c.q.peak);
                    c.q.put("turnL", 1);
                    await("日志照样在读", 3000, () -> c.s.app().live.get("turn") != null);
                }
            });

            g.test("一退出登录就断的车：两次以后学会一直登录着", () -> {
                try (Car c = new Car().open()) {
                    c.q.cam.clingy = true;
                    Phone a = c.phone(4);
                    await("学会了", 30000, () -> c.s.app().prefs.bool("ringStay", false));
                    a.more(100);
                    eq(1, c.q.logins());
                    a.whole();
                    a.close();
                    await("走了", 5000, () -> Json.num(c.run(4), "users", 9) == 0);
                    c.until("看完照样退出来", () -> c.q.logins() == 0 && c.q.recording() == 0);
                }
            });
        });

        T.SUITES.put("环视收尾", g -> {
            g.test("应用突然没了：下次启动停掉自己开的，别人开的不动", () -> {
                try (Car c = new Car().open()) {
                    FakeCamcorder other = c.q.stranger("/tmp/fe_1.cfg", "QcarcamInput=7\nFrameWidth=1280\nFrameHeight=960\nOutputFrameWidth=1280\nOutputFrameHeight=960\nInputFormat=3\nEnableNetworkSink=1\nEnableRTP=1\nPayLoadType=RTP_H264\nFPS=30\nNumFrames=100000\nOutFile=/tmp/fe_1.h264\nRemoteIP=127.0.0.1\nDestPort=9\n");
                    Phone a = c.phone(4), b = c.phone(5);
                    a.more(5);
                    b.more(5);
                    eq(3, c.q.recording());
                    await("退出登录", 4000, () -> c.q.logins() == 0);
                    c.s.crash("测试");
                    Thread.sleep(300);
                    eq(3, c.q.recording());
                    c.s.start();
                    yes(c.s.app().prefs.raw("ringLeft") != null, "没有记下来");
                    Thread.sleep(300);
                    eq(3, c.q.recording());
                    c.until("停掉自己的", () -> c.q.recording() == 1);
                    yes(!other.dead, "把别人的停了");
                    await("删掉文件", 3000, () -> c.q.file("/tmp/ck_cam4.cfg") == null && c.q.file("/tmp/ck_cam5.cfg") == null);
                    yes(c.q.file("/tmp/fe_1.cfg") != null, "删了别人的文件");
                    await("记号去掉", 3000, () -> c.s.app().prefs.raw("ringLeft") == null);
                    for (String x : c.q.ran) yes(!x.startsWith("kill") || !x.endsWith(" " + other.pid), "去停别人的：" + x);
                }
            });

            g.test("应用退出：先停掉再走，不挡着退出", () -> {
                try (Car c = new Car().open()) {
                    Phone a = c.phone(4);
                    a.more(5);
                    long t = System.nanoTime();
                    c.s.quit();
                    yes(System.nanoTime() - t < 1500000000L * SLOW, "退出卡了 " + (System.nanoTime() - t) / 1000000 + " 毫秒");
                    await("停掉", 5000, () -> c.q.recording() == 0);
                    await("退出登录", 3000, () -> c.q.logins() == 0);
                }
            });

            g.test("不听话的录像程序：请它停不理，半秒后强行停", () -> {
                try (Car c = new Car().open()) {
                    c.q.cam.deaf = true;
                    Phone a = c.phone(7);
                    a.more(5);
                    a.close();
                    await("走了", 5000, () -> Json.num(c.run(7), "users", 9) == 0);
                    c.until("强行停", () -> c.q.recording() == 0);
                    yes(c.q.ran.stream().anyMatch(x -> x.startsWith("kill -9 ")), "没有强行停");
                }
            });
        });

        T.SUITES.put("环视小窗", g -> {
            g.test("打转向：开着车时左右先热着，打了灯 0.3 秒内有画面，默认是后视", () -> {
                try (Car c = new Car().road()) {
                    eq(0, c.q.recording());
                    // 冷的：没热过，从登录开始
                    long t = System.nanoTime();
                    c.act("act", "camTry", "side", "left");
                    long cold = shown(c, "center", "q4", t);
                    eq(null, c.set("turn", true).get("error"));
                    await("左右都热着", 9000, () -> Json.bool(c.run(4), "live", false) && Json.bool(c.run(6), "live", false));
                    eq(2, c.q.recording());
                    c.act("act", "camTry", "side", "");
                    await("收掉", 2000, () -> panes(c).isEmpty());
                    List<Long> l = new ArrayList<>();
                    for (int i = 0; i < 6; i++) {
                        Thread.sleep(170 + i * 37);
                        t = System.nanoTime();
                        c.turn(i % 2 == 0 ? 2 : 1);
                        l.add(shown(c, "center", i % 2 == 0 ? "q4" : "q6", t));
                        eq("back", panes(c).get("center").look.view);
                    }
                    System.out.println("  环视 打转向到有画面：冷的 " + cold + " 毫秒，热着的 " + l);
                    // 电脑正忙时个别的会慢，看多数
                    yes(middle(l) < 300, "慢了：" + l);
                    // 应用自己也记着，在车上照这个看
                    List<String> said = new ArrayList<>();
                    for (var x : c.s.app().box.after(0, 500)) if (x.msg.startsWith("中控的转向小窗等了")) said.add(x.msg.replaceAll("\\D", ""));
                    eq(7, said.size());
                    l.clear();
                    for (String x : said.subList(1, 7)) l.add(Long.parseLong(x));
                    yes(middle(l) < 300, "自己记的慢了：" + said);
                    eq(2, c.q.recording());
                    // 小窗里真的是那一边，朝后看
                    byte[] j = c.s.platform().eyes.shot("center", 320);
                    var img = javax.imageio.ImageIO.read(new ByteArrayInputStream(j));
                    eq(320, img.getWidth());
                    java.nio.file.Files.write(new java.io.File("out/snap/转向小窗-右.jpg").toPath(), j);
                    int sky = img.getRGB(160, 6);
                    yes((sky & 255) > 150 && (sky >> 8 & 255) < (sky & 255), "右边镜头的天是紫的，这里是 " + Integer.toHexString(sky));
                    c.turn(0);
                    await("收", 2000, () -> panes(c).isEmpty());
                    // 停好车以后不用热着了
                    c.s.set(Sig.SPEED, 0.0);
                    c.s.set(Sig.GEAR, "P");
                    c.until("停车后停掉", () -> c.q.recording() == 0);
                }
            });

            g.test("网页画面里的一块：要了就有，换边就换，不要了就停；没有画面时说为什么", () -> {
                try (Car c = new Car().open()) {
                    var a = c.s.app();
                    long t = System.nanoTime();
                    a.onUi(() -> { a.cams.spot("slot:cluster/a", 2, "left", "", 480, 270); a.cams.spot("slot:cluster/b", 2, "front", "flat", 400, 300); return null; });
                    shown(c, "slot:cluster/a", "q4", t);
                    shown(c, "slot:cluster/b", "q7", t);
                    eq("back", panes(c).get("slot:cluster/a").look.view);
                    eq("flat", panes(c).get("slot:cluster/b").look.view);
                    eq("", c.s.platform().eyes.said.get("slot:cluster/a"));
                    a.onUi(() -> { a.cams.spot("slot:cluster/a", 2, "right", "raw", 480, 270); return null; });
                    shown(c, "slot:cluster/a", "q6", t);
                    eq("raw", panes(c).get("slot:cluster/a").look.view);
                    c.q.cam.mute = 1 << 6;
                    await("断了要说", 12000, () -> !"".equals(c.s.platform().eyes.said.get("slot:cluster/a")));
                    c.q.cam.mute = 0;
                    await("好了就不说了", 15000, () -> "".equals(c.s.platform().eyes.said.get("slot:cluster/a")));
                    a.onUi(() -> { a.cams.unspot("slot:cluster/a"); a.cams.unspot("slot:cluster/b"); return null; });
                    eq(0, panes(c).size());
                    // 只断了一路，不能赖退出登录
                    eq(null, a.prefs.raw("ringStay"));
                    // 屏上的小窗也一样，一直没画面要说
                    c.act("act", "camSure");
                    c.q.cam.mute = 1 << 4;
                    c.act("act", "camTry", "side", "left");
                    c.wait("小窗里说了", 12000, () -> { String x = c.s.platform().eyes.said.get("center"); if (x == null || x.isEmpty()) c.act("act", "camTry", "side", "left"); return x != null && !x.isEmpty(); });
                    c.q.cam.mute = 0;
                    c.act("act", "camTry", "side", "");
                    c.until("都停了", () -> c.q.recording() == 0);
                }
            });
        });
    }

    private AroundLive() { }
}
