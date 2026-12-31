package com.cockpitlab.sim;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.net.PageApi;
import com.cockpitlab.core.sig.BusFeed;
import com.cockpitlab.core.sig.Sig;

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
        void pass(long ms) throws Exception { for (; ms > 0; ms -= 1500) { s.machine.advance(Math.min(ms, 1500)); Thread.sleep(90); } }

        double rpm() { return c().truth.num(Sig.RPM, c().pf.up()); }
        double live(String k) { return c().live.get(k) instanceof Number n && c().pf.up() - c().live.at(k) < 2000 ? n.doubleValue() : Double.NaN; }
        String state() { Cockpit.Src x = c().sources().get(BusFeed.LABEL); return x == null ? "" : x.state; }
        void says(String what) throws Exception { try { await(what, 9000, () -> state().contains(what)); } catch (AssertionError e) { throw new AssertionError(e.getMessage() + "，现在是“" + state() + "”"); } }
        void reads() throws Exception { try { await("读到转速", 9000, () -> Math.abs(rpm() - car.get("rpm")) < 1); } catch (AssertionError e) { throw new AssertionError(e.getMessage() + "，现在是“" + state() + "” " + rpm()); } }
        void again() throws Exception { c().onUi(() -> { c().sources().get(BusFeed.LABEL).go.run(); return null; }); }

        @Override public void close() {
            open = false;
            s.quit();
            b.close();
            eq(List.of(), b.strange);
        }
    }

    static void add() {
        SUITES.put("总线", g -> {
            g.test("默认就开着，停着车连上，转速、油门、扭矩都对", () -> {
                // 头一个地址连不上，就用下一个
                try (Rig r = new Rig(x -> x.s.machine.bus = List.of("127.0.0.1:1", x.b.address()))) {
                    eq(true, r.c().busOn());
                    r.reads();
                    await("油门", 2000, () -> Math.abs(r.live("pedal") - 12.6) < 0.3 && Math.abs(r.live("throttle") - 7.1) < 0.3 && Math.abs(r.live("torque") - 23) < 0.1);
                    r.says("正常，读到转速、油门、节气门、扭矩");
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
                    r.pass(21000);
                    await("记下这次没事", 3000, () -> r.c().prefs.num("busGood", 0) == 1 && r.c().prefs.raw("busMark") == null);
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
                    r.s.quit();
                    r.s.start();
                    Thread.sleep(800);
                    eq(0, r.b.links());
                    eq(false, r.c().busOn());
                    r.c().onUi(() -> { r.c().bus(true); return null; });
                    r.reads();
                }
            });
            g.test("日志断了、断电了、没有画面要用，都马上断开", () -> {
                try (Rig r = new Rig(x -> { })) {
                    r.reads();
                    r.ign = 2;
                    r.says("没上电");
                    await("断开", 1000, () -> r.b.links() == 0);
                    r.ign = 4;
                    r.reads();
                    r.c().onUi(() -> { r.c().onBackground(); return null; });
                    r.says("没有画面要用");
                    await("断开", 1000, () -> r.b.links() == 0);
                    r.c().onUi(() -> { r.c().onForeground(); return null; });
                    r.reads();
                    r.log = false;
                    r.s.machine.advance(7000);
                    r.says("等实车数据");
                    await("断开", 1000, () -> r.b.links() == 0);
                    yes(Double.isNaN(r.rpm()), "转速还在");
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
                    r.says("正常，读到转速");
                    await("油门", 2000, () -> Math.abs(r.live("pedal") - 12.6) < 0.3);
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
                    await("油门", 9000, () -> Math.abs(r.live("pedal") - 12.6) < 0.3);
                    r.pass(4000);
                    r.says("对不上，没有显示");
                    r.pass(3000);
                    yes(Double.isNaN(r.rpm()), "还在显示 " + r.rpm());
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
    }
}
