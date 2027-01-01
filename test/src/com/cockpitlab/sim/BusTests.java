package com.cockpitlab.sim;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.net.PageApi;
import com.cockpitlab.core.sig.BusFeed;
import com.cockpitlab.core.sig.Needs;
import com.cockpitlab.core.sig.Sig;
import com.cockpitlab.core.sig.Valid;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import static com.cockpitlab.sim.T.*;

/** 从车内总线读转速和油门：只订阅、读得对、有毛病就停下 */
final class BusTests {
    /** 一台接着假总线的车。日志那一边由 tick 顶替 */
    private static final class Rig implements AutoCloseable {
        final FakeBus b = new FakeBus();
        final Map<String, Double> car = new ConcurrentHashMap<>(Map.of("rpm", 812.5, "pedal", 12.6, "throttle", 7.1, "torque", 23.0, "steer", -37.4, "w0", 0.0));
        final Sim s;
        volatile boolean log = true, open = true;
        volatile String gear = "P";
        volatile double speed, eng = 2, ign = 4;

        Rig(java.util.function.Consumer<Rig> first) throws Exception {
            b.car = k -> car.getOrDefault(k, 0.0);
            s = new Sim(tmp(), UiTests.SCREENS);
            s.machine.bus = List.of(b.address());
            first.accept(this);
            s.start();
            Thread t = new Thread(() -> { while (open) { tick(); try { Thread.sleep(50); } catch (InterruptedException e) { return; } } }, "rig");
            t.setDaemon(true);
            t.start();
        }

        Cockpit c() { return s.app(); }

        private void tick() {
            Cockpit c = c();
            if (c == null || !log) return;
            long now = c.pf.up();
            c.live.alive(now);
            c.feed(Sig.SPEED, speed, "t", 99);
            c.feedText(Sig.GEAR, gear, "t", 99);
            c.feed(Sig.IGNITION, ign, "t", 99);
            c.live.put("steer", car.get("steer"), now);
            c.live.put("eng", eng, now);
        }

        /** 时间过去这么久，日志一直在走 */
        void pass(long ms) throws Exception { pass(ms, 1500); }
        void pass(long ms, long step) throws Exception { for (; ms > 0; ms -= step) { s.machine.advance(Math.min(ms, step)); Thread.sleep(90); } }

        /** 时间一直走到这件事成了。机器卡一下就会断开重连，从头数起，所以不能定死走多久 */
        void until(String what, java.util.concurrent.Callable<Boolean> x) throws Exception { for (int i = 0; i < 60 && !x.call(); i++) pass(1500); await(what, 3000, x); }

        double rpm() { return c().truth.num(Sig.RPM, c().pf.up()); }
        double live(String k) { return c().live.get(k) instanceof Number n && c().pf.up() - c().live.at(k) < 2000 ? n.doubleValue() : Double.NaN; }
        String state() { Cockpit.Src x = c().sources().get(BusFeed.LABEL); return x == null ? "" : x.state; }
        void says(String what) throws Exception { try { await(what, 9000, () -> state().contains(what)); } catch (AssertionError e) { throw new AssertionError(e.getMessage() + "，现在是“" + state() + "”"); } }
        void reads() throws Exception { try { await("读到转速", 9000, () -> Math.abs(rpm() - car.get("rpm")) < 2); } catch (AssertionError e) { throw new AssertionError(e.getMessage() + "，现在是“" + state() + "” " + rpm()); } }
        /** 页面上写的原因，有数时是 null */
        Object why(String k) { return Json.obj(c().live.get("why")).get(k); }
        /** ms 毫秒里一直成立 */
        void stays(String what, long ms, java.util.function.BooleanSupplier x) throws Exception {
            for (long end = System.nanoTime() + ms * 1000000; System.nanoTime() < end; Thread.sleep(20)) if (!x.getAsBoolean()) throw new AssertionError(what + " 没有一直成立，现在是“" + state() + "” " + c().live.get("why"));
        }
        void again() throws Exception { c().onUi(() -> { c().sources().get(BusFeed.LABEL).go.run(); return null; }); }
        /** 仪表投上了，人去看别的应用了。画面只说要这几样 */
        void cast(String need) throws Exception {
            c().onUi(() -> { c().foregroundOnly(false); c().project("cluster", c().target("cluster").id, true); c().confirm("cluster"); c().onBackground(); return null; });
            need(need);
        }
        /** 过一会儿就说没有画面要用，也断开了 */
        void rests() throws Exception {
            until("歇着", () -> state().equals("没有画面要用，先歇着"));
            await("断开", 1000, () -> b.links() == 0);
        }
        void need(String need) { c().stat("cluster", Json.map("fps", 60, "need", need)); }

        @Override public void close() {
            open = false;
            s.quit();
            b.close();
            eq(List.of(), b.strange);
        }
    }

    /** 只测判断，不连总线，时刻自己走 */
    private static final class Judge {
        final Valid v = new Valid();
        long now = 100000, heard;
        double eng = Double.NaN, speed = Double.NaN, brake;
        String gear = "P";
        /** 总线上还有别的报文 */
        boolean alive = true;

        private static long pct(double x) { return Double.isNaN(x) ? 255 : Math.round(x * 2.54); }
        private Judge send(int id, byte[] d) { v.report(id, d, 0, d.length, now); return this; }
        Judge rpm(double x, int flag) { byte[] d = new byte[8]; FakeBus.put(d, 47, 16, Math.round(x * 8)); FakeBus.put(d, 63, 2, flag); return send(0x111, d); }
        Judge pedal(double x, int flag) { byte[] d = new byte[64]; FakeBus.put(d, 103, 8, pct(x)); FakeBus.put(d, 127, 1, flag); return send(0x060, d); }
        Judge ecm(double pedal, double throttle, int flag) { byte[] d = new byte[8]; FakeBus.put(d, 31, 8, pct(pedal)); FakeBus.put(d, 39, 8, pct(throttle)); FakeBus.put(d, 50, 2, flag); return send(0x271, d); }
        /** 每 40 毫秒判断一次 */
        Judge pass(long ms) {
            for (long to = now + ms; now < to; ) { now = Math.min(to, now + 40); if (alive) heard = now; v.look(now, heard, eng, speed, gear, brake); }
            return this;
        }
        double num(int k) { return v.num(k); }
        String why(String k) { return (String) v.why().get(k); }
    }

    /** 在信号服务那里订了哪些编号 */
    private static List<String> subs(Rig r) { return r.b.asked.stream().filter(x -> x.startsWith("2 ")).map(x -> x.split(" ")[1]).toList(); }

    static void add() {
        SUITES.put("总线", g -> {
            g.test("默认就开着，停着车连上，转速、油门、扭矩都对", () -> {
                // 头一个地址连不上，就用下一个
                try (Rig r = new Rig(x -> x.s.machine.bus = List.of("127.0.0.1:1", x.b.address()))) {
                    eq(true, r.c().busOn());
                    r.reads();
                    await("油门", 2000, () -> Math.abs(r.live("pedal") - 12.6) < 0.7 && Math.abs(r.live("throttle") - 7.1) < 0.7 && Math.abs(r.live("torque") - 23) < 0.1);
                    r.says("正常：转速、油门、节气门、扭矩");
                    eq(List.of("0 7 fdbus_mcu_ipc", "0 7 fdbus_can_service", "1 256 "), r.b.asked);
                    eq(1, r.b.links());
                    r.car.put("rpm", 2340.0);
                    r.car.put("pedal", 0.0);
                    r.reads();
                    await("松开油门", 2000, () -> r.live("pedal") == 0);
                    Map<String, Object> f = r.c().bus.facts();
                    yes(Json.num(Json.obj(f.get("now")), "coolant", 0) == 174 && Json.obj(f.get("ids")).containsKey("0x111") && Json.num(f, "same", 0) > 0 && Json.num(f, "off", 9) == 0, "诊断不对 " + f);
                }
            });
            g.test("头一次要停稳；稳过一次以后，开着车也能连", () -> {
                try (Rig r = new Rig(x -> { x.gear = "D"; x.speed = 30; })) {
                    r.says("头一次要停好车");
                    eq(List.of(), r.b.asked);
                    r.gear = "P";
                    r.speed = 0;
                    r.reads();
                    r.gear = "D";
                    r.says("头一次要停好车");
                    await("断开", 1000, () -> r.b.links() == 0);
                    r.gear = "P";
                    r.reads();
                    r.pass(9000);
                    eq(0, (int) r.c().prefs.num("busGood", 0));
                    r.until("记下这次没事", () -> r.c().prefs.num("busGood", 0) == 1 && r.c().prefs.raw("busMark") == null);
                    r.gear = "D";
                    r.speed = 40;
                    r.b.dropAll();
                    Thread.sleep(300);
                    r.reads();
                }
            });
            g.test("关掉就断开，页面上没有转速；下次启动还是关着；再打开又有", () -> {
                try (Rig r = new Rig(x -> { })) {
                    r.reads();
                    eq(false, LiveTests.ask(new PageApi(r.c()), "bus", "on", false).get("bus"));
                    await("断开", 1000, () -> r.b.links() == 0);
                    await("转速没了", 1000, () -> r.c().live.get("rpm") == null && r.c().live.get("pedal") == null);
                    eq("已关掉", r.state());
                    eq("内部总线关着", r.why("rpm"));
                    eq("内部总线关着", r.why("torque"));
                    r.s.quit();
                    r.s.start();
                    Thread.sleep(800);
                    eq(0, r.b.links());
                    eq(false, r.c().busOn());
                    eq("内部总线关着", r.why("pedal"));
                    r.c().onUi(() -> { r.c().bus(true); return null; });
                    r.reads();
                }
            });
            g.test("日志断了、断电了，马上断开；没有画面要用，过半分钟再断；要用了马上接上", () -> {
                try (Rig r = new Rig(x -> { })) {
                    r.reads();
                    r.ign = 2;
                    r.says("没上电");
                    await("写出原因", 1000, () -> "没上电".equals(r.why("rpm")) && "没上电".equals(r.why("pedal")));
                    await("断开", 1000, () -> r.b.links() == 0);
                    r.ign = 4;
                    r.reads();
                    r.c().onUi(() -> { r.c().onBackground(); return null; });
                    r.pass(21000);
                    yes(!r.state().contains("没有画面要用"), "走开一会儿就歇了");
                    r.reads();
                    r.rests();
                    eq("没有画面要用，先歇着", r.why("rpm"));
                    yes(Double.isNaN(r.rpm()), "转速还在");
                    r.c().onUi(() -> { r.c().onForeground(); return null; });
                    r.reads();
                    r.log = false;
                    r.s.machine.advance(7000);
                    r.says("等实车数据");
                    await("断开", 1000, () -> r.b.links() == 0);
                    yes(Double.isNaN(r.rpm()), "转速还在");
                }
            });
            g.test("画面上没有转速、油门就不连；要了转速才连，只给转速；再要油门，不用重新连", () -> {
                try (Rig r = new Rig(x -> { })) {
                    r.reads();
                    r.cast("steer gps");
                    r.rests();
                    int n = r.b.asked.size();
                    r.pass(6000);
                    eq(n, r.b.asked.size());
                    r.need("rpm");
                    r.reads();
                    r.stays("只有转速", 900, () -> Double.isNaN(r.live("pedal")) && Double.isNaN(r.live("throttle")) && Double.isNaN(r.live("torque")) && !Double.isNaN(r.rpm()));
                    n = r.b.asked.size();
                    r.need("rpm pedal");
                    await("油门", 2000, () -> Math.abs(r.live("pedal") - 12.6) < 0.7);
                    eq(n, r.b.asked.size());
                    // 老的画面不说要什么，就全给
                    r.c().stat("cluster", Json.map("fps", 60));
                    await("四项都有", 2000, () -> Math.abs(r.live("throttle") - 7.1) < 0.7 && Math.abs(r.live("torque") - 23) < 0.1);
                    // 不要转速了，过半分钟收回，油门照样有
                    r.need("pedal");
                    r.until("转速收回", () -> Double.isNaN(r.rpm()) && r.c().live.get("rpm") == null);
                    await("油门照样有", 9000, () -> Math.abs(r.live("pedal") - 12.6) < 0.7);
                    yes(Double.isNaN(r.rpm()), "转速又有了");
                }
            });
            g.test("信号服务：只订要用的和拿来核对的；要的多了在原来的连接上加", () -> {
                try (Rig r = new Rig(x -> { x.b.frames = "other"; x.ign = 2; })) {
                    r.cast("rpm");
                    // 刚起来的头半分钟是全要
                    r.until("只剩转速要用", () -> !r.c().needed(Needs.PEDAL));
                    eq(List.of(), r.b.asked);
                    r.ign = 4;
                    r.says("还没有转速");
                    r.pass(9000);
                    r.reads();
                    eq(List.of("17915648", "10555376", "36768976", "36773072", "38145232", "38149328"), subs(r));
                    int n = r.b.asked.size();
                    r.need("rpm pedal");
                    await("油门", 3000, () -> Math.abs(r.live("pedal") - 12.6) < 0.7);
                    eq(List.of("2 6317952 ", "2 40968064 "), r.b.asked.subList(n, r.b.asked.size()));
                    eq(1, r.b.links());
                }
            });
            g.test("名字服务不回答：用车上固定的那两个端口", () -> {
                try (Rig r = new Rig(x -> x.b.mute = true)) { r.reads(); }
            });
            g.test("原始报文换了格式：改听信号服务，方向盘对上了才用", () -> {
                try (Rig r = new Rig(x -> { x.b.frames = "other"; x.car.put("steer", 0.0); })) {
                    r.says("还没有转速");
                    r.pass(9000);
                    r.says("转一下方向盘");
                    yes(Double.isNaN(r.rpm()), "没核对就用了");
                    await("留下消息的样子", 3000, () -> Json.write(r.c().bus.facts()).contains("17915648:"));
                    r.car.put("steer", 41.0);
                    r.reads();
                    r.says("正常：转速");
                    await("油门", 2000, () -> Math.abs(r.live("pedal") - 12.6) < 0.7);
                }
            });
            g.test("说不行、没数据、发坏消息、中途断开：说得出原因，点“再试”能接上", () -> {
                try (Rig r = new Rig(x -> { x.b.frames = "refuse"; x.b.signals = "none"; })) {
                    r.pass(1000);
                    await("改听信号服务", 5000, () -> r.b.asked.stream().anyMatch(x -> x.startsWith("2 ")));
                    r.pass(9000);
                    r.says("没读到：连上了，但没有数据");
                    r.b.frames = "junk";
                    r.again();
                    await("又听了一次原始报文", 5000, () -> r.b.asked.stream().filter(x -> x.startsWith("1 ")).count() == 2);
                    r.pass(9000);
                    r.says("没读到：连上了，但没有数据");
                    r.b.frames = "";
                    r.again();
                    r.reads();
                    r.b.dropAll();
                    r.pass(100);
                    r.reads();
                }
            });
            g.test("转速和发动机状态对不上，就不给人看；油门照样有", () -> {
                try (Rig r = new Rig(x -> { x.eng = 0; x.b.wrong = true; })) {
                    await("油门", 9000, () -> Math.abs(r.live("pedal") - 12.6) < 0.7);
                    r.pass(4000);
                    r.says("对不上，没有显示");
                    await("收回", 1000, () -> Double.isNaN(r.rpm()));
                    eq(Valid.CLASH, r.why("rpm"));
                    r.stays("不显示", 1500, () -> Double.isNaN(r.rpm()));
                    r.b.wrong = false;
                    r.eng = 2;
                    r.reads();
                }
            });
            g.test("头几次连着的时候车机重启：锁住，点“再试”才连", () -> {
                try (Rig r = new Rig(x -> { })) {
                    r.reads();
                    r.s.reboot("测试");
                    r.s.start();
                    r.says("车机重启了");
                    eq("上次读的时候，车机重启了", r.why("rpm"));
                    int n = r.b.asked.size();
                    Thread.sleep(700);
                    eq(n, r.b.asked.size());
                    r.again();
                    r.reads();
                    // 正常退出不算
                    r.s.quit();
                    r.s.start();
                    r.reads();
                }
            });
        });

        SUITES.put("总线判断", g -> {
            g.test("踩着不动的油门一直算数，总线没动静了才不算", () -> {
                Judge j = new Judge().ecm(12, 7.1, 1).pedal(20, 1).pass(170000);
                near(20, j.num(1), 0.3);
                near(7.1, j.num(2), 0.3);
                eq(Valid.NONE, j.why("torque"));
                j.alive = false;
                j.pass(900);
                near(20, j.num(1), 0.3);
                j.pass(200);
                yes(Double.isNaN(j.num(1)) && Double.isNaN(j.num(2)), "总线断了还有数");
                eq(Valid.DEAD, j.why("pedal"));
            });
            g.test("转着的转速一秒半没有新的就不算；最后说的是 0，就一直是 0", () -> {
                Judge j = new Judge().rpm(800, 1).pass(1480);
                eq(800, j.num(0));
                j.pass(80);
                yes(Double.isNaN(j.num(0)), "还有数");
                eq(Valid.STALE, j.why("rpm"));
                eq(0, j.rpm(0, 1).pass(60000).num(0));
            });
            g.test("日志说发动机停着，转速是 0；日志没说过，就不编", () -> {
                Judge j = new Judge().pass(5000);
                yes(Double.isNaN(j.num(0)), "编了一个数");
                eq(Valid.STILL, j.why("rpm"));
                j.eng = 2;
                eq(Valid.NONE, j.pass(40).why("rpm"));
                j.eng = 0;
                eq(0, j.pass(40).num(0));
                eq(null, j.why("rpm"));
                // 最后一条不是 0，也没有下文
                j.eng = 8;
                eq(120, j.rpm(120, 1).pass(40).num(0));
                j.eng = 0;
                eq(0, j.pass(1600).num(0));
            });
            g.test("和发动机状态对不上，三秒后不给看，只记一次；对上了马上又有", () -> {
                Judge j = new Judge();
                j.eng = 0;
                for (int i = 0; i < 28; i++) j.rpm(5461 + i % 3, 1).pass(100);
                near(5461, j.num(0), 3);
                for (int i = 0; i < 20; i++) j.rpm(5461 + i % 3, 1).pass(100);
                yes(Double.isNaN(j.num(0)), "还有数");
                eq(Valid.CLASH, j.why("rpm"));
                eq(1, j.v.notes().size());
                // 断一会儿再来，还是对不上：不用再等三秒
                eq(0, j.pass(2000).num(0));
                yes(Double.isNaN(j.rpm(5461, 1).pass(40).num(0)), "又给看了");
                eq(0, j.v.notes().size());
                eq(0, new Valid(j.v).notes().size());
                j.eng = 2;
                near(5461, j.rpm(5461, 1).pass(40).num(0), 3);
                for (int i = 0; i < 40; i++) j.rpm(0, 1).pass(100);
                eq(Valid.CLASH, j.why("rpm"));
            });
            g.test("一条怪数不理；连着三条，或者后面没有下文，才当真", () -> {
                Judge j = new Judge().rpm(800, 1).pass(40).rpm(6500, 1).pass(40);
                eq(800, j.num(0));
                eq(805, j.rpm(805, 1).pass(40).num(0));
                for (int i = 0; i < 2; i++) j.rpm(3000 + i, 1).pass(10);
                eq(805, j.num(0));
                eq(3002, j.rpm(3002, 1).pass(40).num(0));
                j.rpm(300, 1).pass(360);
                eq(3002, j.num(0));
                eq(300, j.pass(120).num(0));
                // 正常踩下去，一秒涨几千转，不算怪
                for (int i = 0; i < 20; i++) eq(300 + i * 250, j.rpm(300 + i * 250, 1).pass(40).num(0));
            });
            g.test("写着“没有”的、大得不对的：站住了才算没有", () -> {
                Judge j = new Judge().pedal(20, 1).rpm(900, 1).pass(40);
                j.pedal(Double.NaN, 1).rpm(7800, 1).pass(200);
                near(20, j.num(1), 0.3);
                eq(900, j.num(0));
                j.pass(160);
                eq(Valid.BAD, j.why("pedal"));
                eq(Valid.BAD, j.why("rpm"));
                // 第二处还有，就用第二处的
                near(18, j.ecm(18, 9, 1).pass(40).num(1), 0.3);
                near(25, j.pedal(25, 1).pass(40).num(1), 0.3);
            });
            g.test("标志怎么写都不藏数，每个码几次、那时多大都记着", () -> {
                Judge j = new Judge().rpm(800, 0).pedal(20, 0).ecm(20, 8, 2).pass(5000 - 3600);
                eq(800, j.num(0));
                near(20, j.num(1), 0.3);
                j.rpm(820, 0).rpm(840, 3).pass(40);
                Map<String, Object> f = j.v.facts(), rpm = Json.obj(Json.obj(f.get("flags")).get("rpm"));
                eq("2/800.0/820.0", rpm.get("0"));
                eq("1/840.0/840.0", rpm.get("3"));
                // 数最大的、倒数第二条、最后一条
                eq("00000000001a40c0 000000000019a000 00000000001a40c0", Json.obj(f.get("raw")).get("0x111"));
            });
            g.test("两处油门：先用混动那边的；它停了、另一边在动，就换过去", () -> {
                Judge j = new Judge().ecm(20, 8, 1).pedal(20, 1).pass(2000);
                near(20, j.num(1), 0.3);
                near(20, j.ecm(23, 8, 1).pass(40).num(1), 0.3);
                near(40, j.ecm(40, 8, 1).pass(40).num(1), 0.3);
                near(41, j.pedal(41, 1).pass(40).num(1), 0.3);
                // 一直差着一截的不算停：还是用第一处
                for (int i = 0; i < 50; i++) near(41 + i % 2, j.ecm(60, 8 + i % 3, 1).pedal(41 + i % 2, 1).pass(100).num(1), 0.3);
                yes(j.v.notes().toString().contains("两处油门不一样"), "没记下");
            });
            g.test("和车速、挡位差得多，踩着刹车还有油门：只记一笔，照样显示", () -> {
                Judge j = new Judge();
                j.eng = 2;
                j.speed = 60;
                j.gear = "D5";
                for (int i = 0; i < 60; i++) j.rpm(1970 + i % 4, 1).pass(100);
                eq(0, j.v.notes().size());
                yes(Json.obj(j.v.facts().get("ratio")).get("D5").toString().startsWith("1.00/"), "" + j.v.facts().get("ratio"));
                for (int i = 0; i < 110; i++) j.rpm(4200 + i % 4, 1).pass(100);
                near(4200, j.num(0), 5);
                yes(j.v.notes().toString().contains("算大约是 19"), "没记下");
                j.speed = 0;
                j.brake = 1;
                near(30, j.pedal(30, 1).pass(11000).num(1), 0.3);
                yes(j.v.notes().toString().contains("踩着刹车"), "没记下");
            });
            g.test("踩住不动，油门、节气门、扭矩一直有；转着的转速没有新的，很快就收回", () -> {
                try (Rig r = new Rig(x -> { })) {
                    r.reads();
                    await("四项都有", 3000, () -> r.live("pedal") > 12 && r.live("throttle") > 6 && r.live("torque") > 22 && r.why("rpm") == null);
                    r.b.still = true;
                    await("转速收回", 2600, () -> Double.isNaN(r.rpm()) && r.c().live.get("rpm") == null);
                    eq(Valid.STALE, r.why("rpm"));
                    r.stays("油门、节气门、扭矩", 3500, () -> r.live("pedal") > 12 && r.live("throttle") > 6 && r.live("torque") > 22);
                    r.b.still = false;
                    r.reads();
                    // 脚不动，只有转速卡住：也一样
                    r.b.frozen = true;
                    await("转速又收回", 2600, () -> Double.isNaN(r.rpm()));
                    r.b.frozen = false;
                    r.reads();
                }
            });
            g.test("发动机停着：转速写 0，设置里说明白；转起来就有", () -> {
                try (Rig r = new Rig(x -> { x.eng = 0; x.car.put("rpm", 0.0); x.car.put("pedal", 0.0); })) {
                    r.says("正常：油门、节气门、扭矩。发动机没转，转速是 0");
                    eq(0, r.rpm());
                    eq(null, r.why("rpm"));
                    r.stays("转速 0", 2500, () -> r.live("rpm") == 0);
                    r.eng = 1;
                    r.car.put("rpm", 260.0);
                    Thread.sleep(200);
                    r.eng = 2;
                    r.car.put("rpm", 1180.0);
                    r.reads();
                    r.says("正常：转速");
                    // 停下来以后，那边最后说一次 0，就再也没有了
                    r.car.put("rpm", 0.0);
                    r.eng = 0;
                    await("回到 0", 2000, () -> r.rpm() == 0);
                    r.stays("还是 0", 2500, () -> r.live("rpm") == 0);
                }
            });
            g.test("标志说无效，数还是照样显示，标志和原始的字节写进报告；一条怪数不显示", () -> {
                try (Rig r = new Rig(x -> { x.b.flags.put("rpm", 0); x.b.flags.put("pedal", 0); x.b.flags.put("pedal2", 3); })) {
                    r.reads();
                    await("油门", 2000, () -> Math.abs(r.live("pedal") - 12.6) < 0.7);
                    r.b.jump = 6500;
                    r.stays("转速没有乱跳", 1200, () -> Math.abs(r.rpm() - 812.5) < 3);
                    eq(0, r.b.jump);
                    Map<String, Object> f = Json.obj(r.c().report().get("bus")), flags = Json.obj(f.get("flags"));
                    yes(Json.obj(flags.get("rpm")).get("0").toString().matches("\\d+/81\\d\\.\\d/6500\\.0") && Json.obj(flags.get("pedal2")).containsKey("3") && Json.obj(flags.get("pedalDiag")).containsKey("1"), "标志没记下 " + flags);
                    yes(Json.str(Json.obj(f.get("raw")), "0x111", "").matches("([0-9a-f]{16} ){2}[0-9a-f]{16}") && Json.obj(f.get("raw")).containsKey("0x60") && Json.num(f, "skip", 0) == 1, "原始字节没记下 " + f.get("raw"));
                }
            });
            g.test("应用自己没了不锁，接着读；一再这样就等一会儿；以前锁住的也放开", () -> {
                try (Rig r = new Rig(x -> { })) {
                    r.reads();
                    r.s.crash("测试");
                    r.s.start();
                    r.reads();
                    // 撑过一分钟再退，不然先进安全模式
                    r.ign = 2;
                    r.says("没上电");
                    r.pass(65000, 5000);
                    r.ign = 4;
                    r.reads();
                    r.s.crash("测试");
                    r.s.start();
                    r.says("应用连着退出了几次");
                    eq("应用连着退出了几次，过一会儿再读", r.why("rpm"));
                    int n = r.b.asked.size();
                    Thread.sleep(500);
                    eq(n, r.b.asked.size());
                    r.pass(31000, 5000);
                    r.reads();
                    r.until("没事了就不再记着", () -> r.c().prefs.raw("busExit") == null);
                    r.c().prefs.set("busLock", "上次读的时候，应用突然退出了。自己熄火或者刚更新的话，点“再试”就行");
                    r.s.quit();
                    r.s.start();
                    r.reads();
                    eq(null, r.c().prefs.raw("busLock"));
                }
            });
        });
    }
}
