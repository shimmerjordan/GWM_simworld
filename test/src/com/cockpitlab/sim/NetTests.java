package com.cockpitlab.sim;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.Platform;
import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.net.CarClient;
import com.cockpitlab.core.net.Discovery;
import com.cockpitlab.core.net.FileBox;
import com.cockpitlab.core.net.HttpServer;
import com.cockpitlab.core.sig.Sig;
import com.cockpitlab.core.theme.Themes;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;

import static com.cockpitlab.sim.T.*;

final class NetTests {
    /** 每个测试进程用自己的一段端口，几份测试同时跑也不会撞上 */
    private static final AtomicInteger PORT = new AtomicInteger(20000 + (int) (ProcessHandle.current().pid() % 281) * 100);

    private static int port() {
        while (true) {
            int p = PORT.getAndIncrement();
            try (ServerSocket s = new ServerSocket(p)) { return p; } catch (IOException e) { /* 有别的程序在用，换下一个 */ }
        }
    }

    static final class Rig {
        final Sim s;
        final Cockpit c;
        final int port = port();
        final CarClient cli;

        Rig() throws Exception {
            s = UiTests.sim();
            c = s.app();
            c.prefs.set("port", port);
            c.onUi(() -> { c.debug(true); return null; });
            yes(c.debugOn(), "调试服务没开：" + c.debugError());
            cli = new CarClient("127.0.0.1", port, null, null);
        }

        Rig pair() throws Exception {
            String pin = c.pairing.open(c.pf.up());
            cli.pair(pin, "测试手机");
            return this;
        }

        void stop() throws Exception { c.onUi(() -> { c.debug(false); return null; }); s.quit(); }
    }

    /** 手机那头的文件管理 */
    record Desk(Rig r) {
        Map<String, Object> go(String what, String root, Object... kv) throws IOException {
            Map<String, Object> m = Json.map(kv);
            m.put("do", what);
            m.put("root", root);
            return r.cli.post("/api/files", m);
        }
    }

    static CarClient.Source src(byte[] b) {
        return new CarClient.Source() {
            @Override public String name() { return "x"; }
            @Override public long size() { return b.length; }
            @Override public InputStream open() { return new ByteArrayInputStream(b); }
        };
    }

    static byte[] rnd(int n) { byte[] b = new byte[n]; new Random(n).nextBytes(b); return b; }

    static int code(T.Body b) { return fails(CarClient.ApiError.class, b).code; }

    static String raw(int port, String req) throws Exception {
        try (Socket k = new Socket("127.0.0.1", port)) {
            k.setSoTimeout(4000);
            k.getOutputStream().write(req.getBytes(StandardCharsets.ISO_8859_1));
            k.getOutputStream().flush();
            byte[] b = k.getInputStream().readNBytes(12);
            return new String(b, StandardCharsets.ISO_8859_1);
        }
    }

    static void add() {
        SUITES.put("配对", g -> {
            g.test("没配对什么都碰不到", () -> {
                Rig r = new Rig();
                eq("cockpitlab", r.cli.hello().get("app"));
                for (String p : new String[]{"/api/state", "/api/logs", "/api/shot", "/api/report", "/api/report.zip", "/api/files?root=inbox", "/api/stat?root=inbox&path=a", "/api/file?root=logs&path=a", "/api/xyz"})
                    eq(401, code(() -> r.cli.get(p)));
                eq(401, code(() -> r.cli.post("/api/do", Json.map("act", "demo", "on", true))));
                eq(401, code(() -> r.cli.delete("/api/file?root=inbox&path=a")));
                eq(401, code(() -> new CarClient("127.0.0.1", r.port, "0".repeat(48), null).get("/api/state")));
                r.stop();
            });
            g.test("没打开配对时猜不了", () -> {
                Rig r = new Rig();
                eq(403, code(() -> r.cli.pair("000000", "x")));
                r.stop();
            });
            g.test("输错五次换码并锁 30 秒", () -> {
                Rig r = new Rig();
                String pin = r.c.pairing.open(r.c.pf.up());
                String bad = pin.equals("111111") ? "222222" : "111111";
                for (int i = 0; i < 4; i++) eq(403, code(() -> r.cli.pair(bad, "x")));
                eq(429, code(() -> r.cli.pair(bad, "x")));
                String now = r.c.pairing.pin(r.c.pf.up());
                yes(!pin.equals(now), "配对码没换");
                eq(429, code(() -> r.cli.pair(now, "x")));
                r.s.machine.advance(31000);
                r.cli.pair(r.c.pairing.pin(r.c.pf.up()), "x");
                yes(r.cli.get("/api/state").containsKey("signals"), "配对后用不了");
                r.stop();
            });
            g.test("配对码三分钟过期、只能用一次", () -> {
                Rig r = new Rig();
                String pin = r.c.pairing.open(r.c.pf.up());
                r.s.machine.advance(181000);
                eq(403, code(() -> r.cli.pair(pin, "x")));
                String p2 = r.c.pairing.open(r.c.pf.up());
                r.cli.pair(p2, "一号");
                eq(403, code(() -> new CarClient("127.0.0.1", r.port, null, null).pair(p2, "二号")));
                r.stop();
            });
            g.test("车机上移除手机后口令立即失效，设置里不存明文", () -> {
                Rig r = new Rig().pair();
                r.cli.get("/api/state");
                yes(!Files.readString(new File(r.c.pf.dir(), "settings.json").toPath()).contains(r.cli.token()), "口令明文存盘了");
                r.c.pairing.remove(0);
                eq(401, code(() -> r.cli.get("/api/state")));
                r.stop();
            });
            g.test("同一部手机重新配对只留一条，旧口令作废", () -> {
                Rig r = new Rig();
                CarClient a = new CarClient("127.0.0.1", r.port, null, null), b = new CarClient("127.0.0.1", r.port, null, null);
                a.pair(r.c.pairing.open(r.c.pf.up()), "小米", "id-1");
                b.pair(r.c.pairing.open(r.c.pf.up()), "小米", "id-1");
                eq(1, r.c.pairing.peers().size());
                eq(401, code(() -> a.get("/api/state")));
                a.pair(r.c.pairing.open(r.c.pf.up()), "小米", "id-2");
                eq(2, r.c.pairing.peers().size());
                b.get("/api/state");
                // 同名的两部手机，在线状态也要分得清
                yes(r.c.pairing.online(r.c.pairing.peers().get(0), r.c.pf.up()), "刚来过却显示没连");
                yes(!r.c.pairing.online(r.c.pairing.peers().get(1), r.c.pf.up() + 13000), "走了 13 秒还显示连着");
                r.stop();
            });
            g.test("重启后配对还在", () -> {
                Rig r = new Rig().pair();
                r.s.reboot("测试");
                r.s.start();
                await("调试服务恢复", 3000, () -> r.s.app().debugOn());
                yes(r.cli.get("/api/state").containsKey("outs"), "重启后要重新配对");
                r.s.app().onUi(() -> { r.s.app().debug(false); return null; });
                r.s.quit();
            });
            g.test("只放行局域网地址", () -> {
                for (String a : new String[]{"192.168.1.5", "10.0.2.2", "172.20.10.2", "127.0.0.1", "169.254.3.4", "fe80::1", "fd00::1"})
                    yes(HttpServer.localPeer(InetAddress.getByName(a)), "误拒 " + a);
                for (String a : new String[]{"8.8.8.8", "172.32.0.1", "2001:4860::1", "100.200.1.1"})
                    yes(!HttpServer.localPeer(InetAddress.getByName(a)), "放行了 " + a);
            });
        });

        SUITES.put("采集接口", g -> {
            g.test("没配对看不到也动不了", () -> {
                Rig r = new Rig();
                eq(401, code(() -> r.cli.get("/api/capture")));
                eq(401, code(() -> r.cli.post("/api/capture", Json.map("do", "start", "mode", "park"))));
                eq(401, code(() -> r.cli.get("/api/files?root=captures")));
                yes(!r.c.cap.busy(), "没配对也开始了");
                r.stop();
            });
            g.test("手机上开始、走两步、直接读参数，再把包下载回来、从车上删掉", () -> {
                Rig r = new Rig().pair();
                try (FakeQnx q = new FakeQnx(0, true)) {
                    r.s.qnx(q);
                    Map<String, Object> m = r.cli.post("/api/capture", Json.map("do", "start", "mode", "park"));
                    eq("steps", m.get("phase"));
                    eq("停车采集", m.get("title"));
                    eq(409, code(() -> r.cli.post("/api/capture", Json.map("do", "start", "mode", "drive"))));
                    eq("steps", r.cli.get("/api/state").get("capture"));
                    await("第一步", 5000, () -> Json.obj(r.cli.get("/api/capture").get("step")).get("id").equals("still.a") && r.c.cap.lines('M') > 0);
                    r.s.machine.advance(9000);
                    await("第二步", 5000, () -> Json.obj(r.cli.get("/api/capture").get("step")).get("id").equals("brake.on"));
                    r.s.machine.advance(400);
                    r.cli.post("/api/capture", Json.map("do", "note", "text", "踩晚了一点"));
                    r.cli.post("/api/capture", Json.map("do", "next"));
                    await("记下了", 3000, () -> Json.bool(Json.obj(r.cli.get("/api/capture").get("step")), "settling", false));
                    r.s.machine.advance(700);
                    await("第三步", 5000, () -> Json.obj(r.cli.get("/api/capture").get("step")).get("id").equals("gear.r"));
                    r.s.machine.advance(400);
                    r.cli.post("/api/capture", Json.map("do", "read"));
                    await("采完", 30000, () -> r.cli.get("/api/capture").get("phase").equals("idle"));
                    m = r.cli.get("/api/capture");
                    yes(Json.str(m, "said", "").startsWith("已存好"), String.valueOf(m.get("said")));
                    Map<String, Object> p = Json.obj(Json.arr(m.get("packs")).get(0));
                    String name = Json.str(p, "name", "");
                    File to = new File(tmp(), name);
                    r.cli.download("/api/file?root=captures&path=" + CarClient.enc(name), to, (long) Json.num(p, "size", 0), null);
                    Map<String, String> z = CapTests.unzip(to);
                    yes(z.get("timeline.txt").contains("note 踩晚了一点") && z.containsKey("qnx/pidin-ar.txt"), "包不对 " + z.keySet());
                    // 手机不能往这里放东西，也不能借它删别处的
                    eq(403, code(() -> r.cli.upload("captures", "a.zip", src(rnd(10)), false, null)));
                    yes(code(() -> r.cli.post("/api/capture", Json.map("do", "delete", "name", "../settings.json"))) >= 400, "删到别处去了");
                    yes(new File(r.c.pf.dir(), "settings.json").isFile(), "设置被删了");
                    m = r.cli.post("/api/capture", Json.map("do", "delete", "name", name));
                    eq(0, Json.arr(m.get("packs")).size());
                    eq(409, code(() -> r.cli.post("/api/capture", Json.map("do", "delete", "name", name))));
                }
                r.stop();
            });
            g.test("乱填的都有回话，什么也不会发生", () -> {
                Rig r = new Rig().pair();
                for (Object[] x : new Object[][]{{"do", "start"}, {"do", "start", "mode", "x"}, {"do", "start", "mode", "extra"}, {"do", "start", "mode", "extra", "list", List.of("qnx reboot")}, {"do", "start", "mode", "extra", "list", "qnx date"},
                        {"do", "next"}, {"do", "stop"}, {"do", ""}, {"do", "note", "text", "x"}, {}}) eq(409, code(() -> r.cli.post("/api/capture", Json.map(x))));
                yes(!r.c.cap.busy(), "开始了");
                r.stop();
            });
        });

        SUITES.put("传文件", g -> {
            g.test("上传、列表、下载一致", () -> {
                Rig r = new Rig().pair();
                byte[] b = rnd(3_000_017);
                r.cli.upload("inbox", "子目录/歌 单&=+%.bin", src(b), false, null);
                List<Object> l = Json.arr(r.cli.get("/api/files?root=inbox&path=" + CarClient.enc("子目录")).get("items"));
                eq("歌 单&=+%.bin", Json.obj(l.get(0)).get("name"));
                File to = new File(tmp(), "回来.bin");
                r.cli.download("/api/file?root=inbox&path=" + CarClient.enc("子目录/歌 单&=+%.bin"), to, b.length, null);
                yes(java.util.Arrays.equals(b, Files.readAllBytes(to.toPath())), "内容不一致");
                r.stop();
            });
            g.test("被拒绝时手机能看到原因", () -> {
                Rig r = new Rig().pair();
                CarClient.ApiError e = fails(CarClient.ApiError.class, () -> r.cli.upload("logs", "a", src(rnd(9_000_000)), true, null));
                yes(e.getMessage().contains("只读"), e.getMessage());
                CarClient.Source huge = new CarClient.Source() {
                    @Override public String name() { return "x"; }
                    @Override public long size() { return 1L << 50; }
                    @Override public InputStream open() { return new ByteArrayInputStream(new byte[9]); }
                };
                eq(507, code(() -> r.cli.upload("inbox", "新目录/huge", huge, false, null)));
                // 绕过预检直接发，也要能收到拒绝理由
                java.net.HttpURLConnection h = (java.net.HttpURLConnection) new java.net.URL("http://127.0.0.1:" + r.port + "/api/file?root=logs&path=a&offset=0&total=6000000").openConnection();
                h.setRequestMethod("PUT");
                h.setDoOutput(true);
                h.setRequestProperty("Authorization", "Bearer " + r.cli.token());
                h.setFixedLengthStreamingMode(6_000_000);
                byte[] six = rnd(6_000_000);          // 先备好再连：车机拒绝后只多等半秒
                try (java.io.OutputStream o = h.getOutputStream()) { o.write(six); }
                eq(403, h.getResponseCode());
                r.stop();
            });
            g.test("空文件也能传", () -> {
                Rig r = new Rig().pair();
                r.cli.upload("inbox", "empty", src(new byte[0]), false, null);
                eq(0, new File(r.c.pf.inbox(), "empty").length());
                yes(new File(r.c.pf.inbox(), "empty").isFile(), "没有落地");
                r.stop();
            });
            g.test("传一半断线，再传从断点继续", () -> {
                Rig r = new Rig().pair();
                byte[] b = rnd(4_000_000);
                fails(IOException.class, () -> r.cli.upload("inbox", "big.apk", src(b), false, new CarClient.Progress() {
                    long d;
                    @Override public void at(long done, long total) { d = done; }
                    @Override public boolean cancelled() { return d > 1_500_000; }
                }));
                File part = new File(r.c.pf.inbox(), "big.apk.part");
                await("半截文件留下", 3000, () -> part.length() > 1_000_000);
                Thread.sleep(200);
                long[] first = {-1};
                r.cli.upload("inbox", "big.apk", src(b), false, new CarClient.Progress() {
                    @Override public void at(long done, long total) { if (first[0] < 0) first[0] = done; }
                    @Override public boolean cancelled() { return false; }
                });
                yes(first[0] > 1_000_000, "没有续传，从 " + first[0] + " 开始");
                yes(java.util.Arrays.equals(b, Files.readAllBytes(new File(r.c.pf.inbox(), "big.apk").toPath())), "续传后内容不对");
                yes(!part.exists(), "半截文件没清");
                r.stop();
            });
            g.test("半截文件是别的内容时，校验会发现", () -> {
                Rig r = new Rig().pair();
                byte[] b = rnd(500_000);
                r.c.pf.inbox().mkdirs();
                Files.write(new File(r.c.pf.inbox(), "a.zip.part").toPath(), rnd(100_001));
                CarClient.ApiError e = fails(CarClient.ApiError.class, () -> r.cli.upload("inbox", "a.zip", src(b), false, null));
                eq(true, e.body.get("corrupt"));
                yes(!new File(r.c.pf.inbox(), "a.zip").exists(), "坏文件落地了");
                r.cli.upload("inbox", "a.zip", src(b), false, null);
                r.stop();
            });
            g.test("同名文件不会悄悄覆盖", () -> {
                Rig r = new Rig().pair();
                r.cli.upload("inbox", "a", src(rnd(10)), false, null);
                eq(true, fails(CarClient.ApiError.class, () -> r.cli.upload("inbox", "a", src(rnd(20)), false, null)).body.get("exists"));
                eq(10, new File(r.c.pf.inbox(), "a").length());
                r.cli.upload("inbox", "a", src(rnd(20)), true, null);
                eq(20, new File(r.c.pf.inbox(), "a").length());
                r.stop();
            });
            g.test("出不了允许的文件夹", () -> {
                Rig r = new Rig().pair();
                for (String p : new String[]{"../settings.json", "a/../../settings.json", "..", "./a", "a\\..\\b", "a\u0000b", "/../app/settings.json"}) {
                    int c = code(() -> r.cli.get("/api/file?root=inbox&path=" + CarClient.enc(p)));
                    yes(c == 400 || c == 403 || c == 404, p + " 返回 " + c);
                    c = code(() -> r.cli.upload("inbox", p, src(rnd(5)), true, null));
                    yes(c == 400 || c == 403, "写 " + p + " 返回 " + c);
                }
                eq(404, code(() -> r.cli.get("/api/files?root=app")));
                eq(403, code(() -> r.cli.upload("logs", "a", src(rnd(5)), true, null)));
                eq(403, code(() -> r.cli.delete("/api/file?root=logs&path=a")));
                eq(400, code(() -> r.cli.delete("/api/file?root=inbox&path=")));
                r.stop();
            });
            g.test("建文件夹、改名、复制、移动、成批删除", () -> {
                Rig r = new Rig().pair();
                File sd = r.c.pf.disks().get(0).dir;
                Desk d = new Desk(r);
                eq(true, d.go("mkdir", "disk", "path", "旅行/第一天").get("ok"));
                yes(new File(sd, "旅行/第一天").isDirectory(), "没有建出来");
                Files.write(new File(sd, "旅行/a.jpg").toPath(), rnd(1000));
                Files.write(new File(sd, "旅行/第一天/b.jpg").toPath(), rnd(2000));
                eq(409, code(() -> d.go("mkdir", "disk", "path", "旅行")));
                Map<String, Object> n = d.go("count", "disk", "paths", List.of("旅行"));
                eq("2 2 3000", (int) Json.num(n, "files", 0) + " " + (int) Json.num(n, "dirs", 0) + " " + (int) Json.num(n, "bytes", 0));
                d.go("rename", "disk", "path", "旅行/a.jpg", "name", "日出.jpg");
                yes(new File(sd, "旅行/日出.jpg").isFile() && !new File(sd, "旅行/a.jpg").exists(), "没有改名");
                for (String bad : new String[]{"", "  ", "a/b", "..", "b\\c"}) yes(code(() -> d.go("rename", "disk", "path", "旅行/日出.jpg", "name", bad)) == 400, "名字“" + bad + "”没有拦住");
                // 复制到同一个地方，不盖掉原来的
                Map<String, Object> j = d.go("copy", "disk", "paths", List.of("旅行/日出.jpg"), "toRoot", "disk", "toPath", "旅行");
                eq("复制了 1 个文件", Json.obj(j.get("job")).get("msg"));
                eq(1000L, new File(sd, "旅行/日出 (2).jpg").length());
                d.go("copy", "disk", "paths", List.of("旅行"), "toRoot", "shared", "toPath", "");
                yes(java.util.Arrays.equals(Files.readAllBytes(new File(sd, "旅行/第一天/b.jpg").toPath()), Files.readAllBytes(new File(r.c.pf.shared(), "旅行/第一天/b.jpg").toPath())), "整个文件夹没有复制对");
                eq("移动了 3 个文件", Json.obj(d.go("move", "shared", "paths", List.of("旅行"), "toRoot", "disk", "toPath", "Music").get("job")).get("msg"));
                yes(!new File(r.c.pf.shared(), "旅行").exists() && new File(sd, "Music/旅行/第一天/b.jpg").isFile(), "没有搬过去");
                eq(409, code(() -> d.go("move", "disk", "paths", List.of("旅行"), "toRoot", "disk", "toPath", "旅行/第一天")));
                eq(409, code(() -> d.go("move", "disk", "paths", List.of("Music/旅行"), "toRoot", "disk", "toPath", "Music")));
                eq("删除了 6 个文件", Json.obj(d.go("delete", "disk", "paths", List.of("旅行", "Music/旅行")).get("job")).get("msg"));
                yes(!new File(sd, "旅行").exists() && new File(sd, "Music").isDirectory() && new File(sd, "Music").list().length == 0, "没有删干净");
                eq(404, code(() -> d.go("delete", "disk", "paths", List.of("旅行"))));
                eq(400, code(() -> d.go("delete", "disk", "paths", List.of())));
                r.stop();
            });
            g.test("系统的文件夹不能删，U 盘只能看和拷出来", () -> {
                Rig r = new Rig();
                File usb = new File(r.s.machine.dir, "usb");
                usb.mkdirs();
                Files.write(new File(usb, "歌.mp3").toPath(), rnd(5000));
                r.pair();
                Desk d = new Desk(r);
                File sd = r.c.pf.disks().get(0).dir;
                new File(sd, "Android/data/别的应用").mkdirs();
                Files.write(new File(sd, "Android/data/别的应用/x").toPath(), rnd(5));
                for (String p : new String[]{"Android", "Download", "Music", "/Music", "Music/", "Android/data/别的应用/x", "android/data"}) {
                    eq(403, code(() -> d.go("delete", "disk", "paths", List.of(p))));
                    eq(403, code(() -> d.go("rename", "disk", "path", p, "name", "x")));
                    eq(403, code(() -> d.go("move", "disk", "paths", List.of(p), "toRoot", "shared", "toPath", "")));
                }
                eq(400, code(() -> d.go("delete", "disk", "paths", List.of(""))));
                eq(403, code(() -> r.cli.delete("/api/file?root=disk&path=" + CarClient.enc("Android/data/别的应用/x"))));
                eq(403, code(() -> r.cli.upload("disk", "Android/data/y", src(rnd(5)), true, null)));
                r.cli.upload("shared", "x", src(rnd(5)), true, null);
                eq(403, code(() -> d.go("copy", "shared", "paths", List.of("x"), "toRoot", "logs", "toPath", "")));
                // 刚插上的 U 盘，过几秒就认出来
                r.s.machine.advance(5000);
                List<Object> roots = Json.arr(r.cli.get("/api/state").get("roots"));
                eq("inbox shared disk usb-1234-ABCD media themes images captures logs", roots.stream().map(o -> Json.str(Json.obj(o), "id", "")).collect(java.util.stream.Collectors.joining(" ")));
                eq(403, code(() -> d.go("delete", "usb-1234-ABCD", "paths", List.of("歌.mp3"))));
                eq(403, code(() -> d.go("copy", "disk", "paths", List.of("Music"), "toRoot", "usb-1234-ABCD", "toPath", "")));
                d.go("copy", "usb-1234-ABCD", "paths", List.of("歌.mp3"), "toRoot", "disk", "toPath", "Music");
                eq(5000L, new File(sd, "Music/歌.mp3").length());
                // 拔掉
                yes(new File(usb, "歌.mp3").delete() && usb.delete(), "删不掉测试文件夹");
                r.s.machine.advance(5000);
                r.cli.get("/api/state");
                yes(fails(CarClient.ApiError.class, () -> r.cli.get("/api/files?root=usb-1234-ABCD")).getMessage().contains("拔掉"), "没说 U 盘拔掉了");
                r.stop();
            });
            g.test("大文件复制看得到进度，能停下，不留半截", () -> {
                Rig r = new Rig().pair();
                Desk d = new Desk(r);
                File sd = r.c.pf.disks().get(0).dir, big = new File(sd, "电影.mkv");
                try (java.io.RandomAccessFile f = new java.io.RandomAccessFile(big, "rw")) { f.setLength(400L << 20); }
                r.c.desk.waitMs = 0;
                Map<String, Object> j = Json.obj(d.go("copy", "disk", "paths", List.of("电影.mkv"), "toRoot", "disk", "toPath", "Music").get("job"));
                eq(false, j.get("over"));
                eq(409, code(() -> d.go("delete", "disk", "paths", List.of("电影.mkv"))));
                await("开始复制", 5000, () -> { Map<String, Object> s = r.c.desk.state(); return s != null && (Json.num(s, "done", 0) > 0 || Json.bool(s, "over", false)); });
                d.go("stop", "disk");
                await("停下", 5000, () -> Json.bool(r.c.desk.state(), "over", false));
                eq("已停下", r.c.desk.state().get("bad"));
                eq(0, new File(sd, "Music").list().length);
                yes(big.isFile(), "原来的文件不见了");
                eq("车机存储", Json.str(Json.obj(Json.arr(r.cli.get("/api/state").get("roots")).get(2)), "name", ""));
                r.s.machine.advance(10000);
                eq(null, r.c.desk.state());
                yes(big.delete(), "测试文件删不掉");
                r.stop();
            });
            g.test("主题和轮播的文件夹有规矩，删掉正在用的主题会换回来", () -> {
                Rig r = new Rig().pair();
                Desk d = new Desk(r);
                r.cli.upload("themes", "night.json", src(Themes.builtin().get(1).copy("night", "夜路").toJson().getBytes("UTF-8")), true, null);
                r.cli.post("/api/do", Json.map("act", "theme", "id", "night"));
                eq(409, code(() -> d.go("rename", "themes", "path", "night.json", "name", "x.txt")));
                eq(409, code(() -> d.go("mkdir", "media", "path", "x")));
                r.cli.upload("inbox", "x.json", src("{}".getBytes("UTF-8")), true, null);
                eq(409, code(() -> d.go("copy", "inbox", "paths", List.of("x.json"), "toRoot", "themes", "toPath", "")));
                d.go("delete", "themes", "paths", List.of("night.json"));
                await("换回自带的主题", 3000, () -> r.c.theme().id.equals("rings"));
                r.stop();
            });
            g.test("主题先检查再落盘，传完马上能用", () -> {
                Rig r = new Rig().pair();
                eq(400, code(() -> r.cli.upload("themes", "a.json", src("{坏".getBytes("UTF-8")), true, null)));
                eq(400, code(() -> r.cli.upload("themes", "../a.json", src("{}".getBytes("UTF-8")), true, null)));
                yes(r.c.themes.find("a") == null, "坏主题进来了");
                byte[] t = Themes.builtin().get(1).copy("night", "夜路").toJson().getBytes("UTF-8");
                r.cli.upload("themes", "night.json", src(t), true, null);
                r.cli.post("/api/do", Json.map("act", "theme", "id", "night"));
                eq("夜路", r.c.theme().name);
                r.cli.delete("/api/file?root=themes&path=night.json");
                eq("rings", r.c.theme().id);
                eq(400, code(() -> r.cli.upload("images", "a.exe", src(rnd(5)), true, null)));
                r.stop();
            });
            g.test("安装只认 apk，行驶中不装", () -> {
                Rig r = new Rig().pair();
                r.cli.upload("inbox", "a.txt", src(rnd(5)), false, null);
                r.cli.upload("inbox", "b.apk", src(rnd(5)), false, null);
                eq(404, code(() -> r.cli.post("/api/do", Json.map("act", "install", "path", "a.txt"))));
                r.cli.post("/api/do", Json.map("act", "install", "path", "b.apk"));
                eq("b.apk", r.s.machine.lastInstall);
                r.s.set(com.cockpitlab.core.sig.Sig.SPEED, 50.0);
                r.s.feedOnce();
                eq(409, code(() -> r.cli.post("/api/do", Json.map("act", "install", "path", "b.apk"))));
                r.stop();
            });
        });

        SUITES.put("调试接口", g -> {
            g.test("远程投屏走同样的保护", () -> {
                Rig r = new Rig().pair();
                r.s.feedOnce();
                r.cli.post("/api/do", Json.map("act", "project", "out", "cluster", "display", 2));
                Map<String, Object> o = Json.obj(Json.arr(r.cli.get("/api/state").get("outs")).get(0));
                eq("trial", o.get("state"));
                eq(409, code(() -> r.cli.post("/api/do", Json.map("act", "project", "out", "hud", "display", 2))));
                eq(409, code(() -> r.cli.post("/api/do", Json.map("act", "project", "out", "hud", "display", 0))));
                eq(409, code(() -> r.cli.post("/api/do", Json.map("act", "project", "out", "nope", "display", 3))));
                r.cli.post("/api/do", Json.map("act", "confirm", "out", "cluster"));
                r.cli.post("/api/do", Json.map("act", "stop", "out", "cluster"));
                eq(400, code(() -> r.cli.post("/api/do", Json.map("act", "shell", "cmd", "reboot"))));
                r.stop();
            });
            g.test("手机上选屏，预览按那块屏的尺寸画", () -> {
                Rig r = new Rig().pair();
                for (int[] want : new int[][]{{3, 480, 240}, {2, 1920, 720}}) {
                    r.cli.post("/api/do", Json.map("act", "pick", "out", "cluster", "display", want[0]));
                    eq((long) want[0], (long) Json.num(Json.obj(Json.arr(r.cli.get("/api/state").get("outs")).get(0)), "pick", -1));
                    java.awt.image.BufferedImage b = javax.imageio.ImageIO.read(new ByteArrayInputStream(r.cli.bytes("/api/shot?screen=cluster&w=1920&type=png")));
                    eq(want[1] + "×" + want[2], b.getWidth() + "×" + b.getHeight());
                }
                eq(409, code(() -> r.cli.post("/api/do", Json.map("act", "pick", "out", "cluster", "display", 0))));
                eq(409, code(() -> r.cli.post("/api/do", Json.map("act", "pick", "out", "cluster", "display", 9))));
                eq(409, code(() -> r.cli.post("/api/do", Json.map("act", "pick", "out", "carlink", "display", 2))));
                r.cli.post("/api/do", Json.map("act", "project", "out", "cluster", "display", 2));
                eq(409, code(() -> r.cli.post("/api/do", Json.map("act", "pick", "out", "cluster", "display", 3))));
                r.stop();
            });
            g.test("没手动选屏时自动选：一样大的两块取编号大的，手动选的优先", () -> {
                Rig r = new Rig().pair();
                // 坦克 400 实车上的样子：屏 1 在原厂仪表下面，屏 2 在上面
                Platform.Screen main = new Platform.Screen(0, "中控", 2736, 980, 160, true, true);
                Platform.Screen under = new Platform.Screen(1, "HDMI 屏幕", 1920, 720, 213, false, true), over = new Platform.Screen(2, "HDMI 屏幕", 1920, 720, 213, false, true);
                Platform.Screen hud = new Platform.Screen(3, "HDMI 屏幕", 480, 240, 71, false, true), dumb = new Platform.Screen(7, "录屏", 1920, 720, 160, false, false);
                r.s.machine.screens(List.of(main, under, over, hud, dumb));
                eq(2, r.c.target("cluster").id);
                eq(3, r.c.target("hud").id);
                List<Object> outs = Json.arr(r.cli.get("/api/state").get("outs"));
                eq(2L, (long) Json.num(Json.obj(outs.get(0)), "pick", -1));
                eq(3L, (long) Json.num(Json.obj(outs.get(1)), "pick", -1));
                r.cli.post("/api/do", Json.map("act", "pick", "out", "cluster", "display", 1));
                eq(1, r.c.target("cluster").id);
                r.s.machine.screens(List.of(main, dumb));
                eq(7, r.c.target("cluster").id);
                eq(null, r.c.target("hud"));
                r.stop();
            });
            g.test("手机能换网页画面的主题：名单和中控页一致，没在投时给样图，旧版画法时不给名单", () -> {
                Rig r = new Rig().pair();
                String js = Files.readString(new File("web/js/center.js").toPath());
                Map<String, Object> looks = Json.obj(r.cli.get("/api/state").get("looks"));
                for (String[] q : new String[][]{{"theme", "const THEMES = [", ""}, {"hud", "const HUDS = [", "hud-"}}) {
                    int i = js.indexOf(q[1]), n = 0;
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\['(\\w+)', '([^']+)', '").matcher(js.substring(i, js.indexOf("]];", i) + 3));
                    for (Object o : Json.arr(looks.get(q[0]))) {
                        yes(m.find(), "中控页里少了 " + o);
                        eq(m.group(1) + " " + m.group(2), Json.str(Json.obj(o), "id", "") + " " + Json.str(Json.obj(o), "name", ""));
                        yes(new File("web/art/thumb/" + q[2] + m.group(1) + ".webp").length() > 1000, "没有样图 " + m.group(1));
                        n++;
                    }
                    yes(n > 5 && !m.find(), q[0] + " 名单不全");
                }
                for (String k : new String[]{"photoSrc", "photoSkin"}) {
                    int i = js.indexOf("seg('" + k + "'"), n = 0;
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\['(\\w+)', '([^']+)'\\]").matcher(js.substring(i, js.indexOf("]])", i) + 2));
                    for (Object o : Json.arr(looks.get(k))) {
                        yes(m.find(), "中控页里少了 " + o);
                        eq(m.group(1) + " " + m.group(2), Json.str(Json.obj(o), "id", "") + " " + Json.str(Json.obj(o), "name", ""));
                        n++;
                    }
                    yes(n > 1 && !m.find(), k + " 选项不全");
                    r.cli.post("/api/do", Json.map("act", "web", "set", Json.map(k, Json.obj(Json.arr(looks.get(k)).get(1)).get("id"))));
                    eq(Json.obj(Json.arr(looks.get(k)).get(1)).get("id"), Json.obj(r.cli.get("/api/state").get("web")).get(k));
                }
                for (String[] q : new String[][]{{"paint", "const PAINT = [", "\\['([#\\w]*)', '[^']+', '([^']+)'\\]"}, {"wrapHow", "const WRAPS = [", "\\['(\\w+)', '([^']+)'\\]"}}) {
                    int i = js.indexOf(q[1]), n = 0;
                    java.util.regex.Matcher m = java.util.regex.Pattern.compile(q[2]).matcher(js.substring(i, js.indexOf("]];", i) + 2));
                    for (Object o : Json.arr(looks.get(q[0]))) {
                        yes(m.find(), "中控页里少了 " + o);
                        eq(m.group(1) + " " + m.group(2), Json.str(Json.obj(o), "id", "") + " " + Json.str(Json.obj(o), "name", ""));
                        n++;
                    }
                    yes(n > 3 && !m.find(), q[0] + " 选项不全");
                }
                r.cli.post("/api/do", Json.map("act", "web", "set", Json.map("theme", "cat", "hudNav", "map")));
                Map<String, Object> web = Json.obj(r.cli.get("/api/state").get("web"));
                eq("cat map turn", Json.str(web, "theme", "") + " " + Json.str(web, "hudNav", "") + " " + Json.str(web, "clusterNav", ""));
                // HUD 与仪表盘自定义区域显示项名单与中控页一致，且手机与车机双向实时同步
                int hi = js.indexOf("const HUD_ITEMS = [");
                java.util.regex.Matcher hm = java.util.regex.Pattern.compile("\\['(\\w+)', '([^']+)'\\]").matcher(js.substring(hi, js.indexOf("];", hi) + 2));
                int hn = 0;
                for (Object o : Json.arr(looks.get("hudItems"))) {
                    yes(hm.find(), "中控页里少了 HUD 区域项 " + o);
                    eq(hm.group(1) + " " + hm.group(2), Json.str(Json.obj(o), "id", "") + " " + Json.str(Json.obj(o), "name", ""));
                    hn++;
                }
                yes(hn == 13 && !hm.find(), "hudItems 名单不一致");
                int ci = js.indexOf("const CLUSTER_ITEMS = [");
                java.util.regex.Matcher cm = java.util.regex.Pattern.compile("\\['(\\w+)', '([^']+)'\\]").matcher(js.substring(ci, js.indexOf("];", ci) + 2));
                int cn = 0;
                for (Object o : Json.arr(looks.get("clusterItems"))) {
                    yes(cm.find(), "中控页里少了仪表区域项 " + o);
                    eq(cm.group(1) + " " + cm.group(2), Json.str(Json.obj(o), "id", "") + " " + Json.str(Json.obj(o), "name", ""));
                    cn++;
                }
                yes(cn == 15 && !cm.find(), "clusterItems 名单不一致");
                com.cockpitlab.core.net.PageApi carPage = new com.cockpitlab.core.net.PageApi(r.c);
                eq(false, Json.obj(Json.parseObj(carPage.call("{\"act\":\"state\"}")).get("set")).get("zoneFrame"));
                r.cli.post("/api/do", Json.map("act", "web", "set", Json.map("hudCustom", true, "hudZones", "gear:360,40,80,50;media:28,36,86,156",
                        "clusterCustom", true, "clusterZones", "media:620,136,676,344;status:620,490,676,86", "zoneFrame", true, "mediaSec", 15, "mediaFit", "contain")));
                Map<String, Object> carSet = Json.obj(Json.parseObj(carPage.call("{\"act\":\"state\"}")).get("set"));
                eq(true, carSet.get("hudCustom"));
                eq("gear:360,40,80,50;media:28,36,86,156", carSet.get("hudZones"));
                eq(true, carSet.get("clusterCustom"));
                eq("media:620,136,676,344;status:620,490,676,86", carSet.get("clusterZones"));
                eq(true, carSet.get("zoneFrame"));
                eq(15L, (long) Json.num(carSet, "mediaSec", 0));
                eq("contain", carSet.get("mediaFit"));
                carPage.call("{\"act\":\"web\",\"set\":{\"zoneFrame\":false,\"hudZones\":\"speed:32,40,84,72;offroad:356,40,84,96\",\"clusterZones\":\"car3d:620,136,676,344;status:620,490,676,86\"}}");
                Map<String, Object> phoneWeb = Json.obj(r.cli.get("/api/state").get("web"));
                eq(false, phoneWeb.get("zoneFrame"));
                eq("speed:32,40,84,72;offroad:356,40,84,96", phoneWeb.get("hudZones"));
                eq("car3d:620,136,676,344;status:620,490,676,86", phoneWeb.get("clusterZones"));
                yes(java.util.Arrays.equals(Files.readAllBytes(new File("web/art/thumb/cat.webp").toPath()), r.cli.bytes("/api/shot?screen=cluster&type=jpg")), "没在投时不是样图");
                r.c.prefs.set("draw", "old");
                eq(null, r.cli.get("/api/state").get("looks"));
                eq(0xFF, r.cli.bytes("/api/shot?screen=cluster&type=jpg")[0] & 0xFF);
                r.stop();
            });
            g.test("车衣：手机送来的图片直接换上，不是图片、太大的不收，揭掉以后设置是空的", () -> {
                Rig r = new Rig().pair();
                java.util.function.Supplier<Map<String, Object>> web = () -> { try { return Json.obj(r.cli.get("/api/state").get("web")); } catch (IOException e) { throw new RuntimeException(e); } };
                File f = new File(com.cockpitlab.core.net.Garage.dir(r.c), "wrap");
                eq("", web.get().get("wrap"));
                byte[] one = Files.readAllBytes(new File("web/art/thumb/cat.webp").toPath()), two = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1};
                r.cli.upload("wrap", "wrap.webp", src(one), true, null);
                String was = Json.str(web.get(), "wrap", "");
                yes(!was.isEmpty() && java.util.Arrays.equals(one, Files.readAllBytes(f.toPath())), "没有换上");
                eq(400, fails(CarClient.ApiError.class, () -> r.cli.upload("wrap", "wrap.webp", src("hello, not a picture".getBytes(StandardCharsets.UTF_8)), true, null)).code);
                eq(413, fails(CarClient.ApiError.class, () -> r.cli.upload("wrap", "wrap.webp", src(new byte[(12 << 20) + 1]), true, null)).code);
                yes(was.equals(web.get().get("wrap")) && java.util.Arrays.equals(one, Files.readAllBytes(f.toPath())), "没收下的图把原来的弄丢了");
                Thread.sleep(3);
                r.cli.upload("wrap", "wrap.webp", src(two), true, null);
                yes(!was.equals(web.get().get("wrap")) && java.util.Arrays.equals(two, Files.readAllBytes(f.toPath())), "换第二张没有换上，或者画面不知道换了");
                r.cli.post("/api/do", Json.map("act", "web", "set", Json.map("wrapHow", "door", "wrapSize", 1.5, "wrapX", -0.25, "wrapFlip", true)));
                Map<String, Object> w = web.get();
                eq("door 1.5 -0.25 true", w.get("wrapHow") + " " + w.get("wrapSize") + " " + w.get("wrapX") + " " + w.get("wrapFlip"));
                r.cli.post("/api/do", Json.map("act", "web", "set", Json.map("wrap", "")));
                eq("", web.get().get("wrap"));
                r.stop();
            });
            g.test("自定义仪表与HUD媒体轮播：上传图片短视频、格式拦截、排序与删除同步", () -> {
                Rig r = new Rig().pair();
                com.cockpitlab.core.net.PageApi carPage = new com.cockpitlab.core.net.PageApi(r.c);
                com.cockpitlab.core.net.Garage garage = new com.cockpitlab.core.net.Garage(r.c);
                carPage.extra((act, m) -> garage.act(act, m));
                // 1. 拦截不支持的扩展名
                byte[] bad = "hello".getBytes(StandardCharsets.UTF_8);
                CarClient.ApiError badErr = fails(CarClient.ApiError.class, () -> r.cli.upload("media", "bad.txt", new CarClient.Source() {
                    @Override public String name() { return "bad.txt"; }
                    @Override public long size() { return bad.length; }
                    @Override public InputStream open() { return new ByteArrayInputStream(bad); }
                }, true, null));
                eq(400, badErr.code);
                // 2. 手机上传静态图片与短视频到 media 根目录
                byte[] jpg = new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 16, 'J', 'F', 'I', 'F', 0, 1, 1, 0, 0, 1};
                byte[] mp4 = new byte[]{0, 0, 0, 20, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm', 0, 0, 2, 0, 'm', 'p', '4', '1'};
                r.cli.upload("media", "photo1.jpg", new CarClient.Source() {
                    @Override public String name() { return "photo1.jpg"; }
                    @Override public long size() { return jpg.length; }
                    @Override public InputStream open() { return new ByteArrayInputStream(jpg); }
                }, true, null);
                r.cli.upload("media", "clip1.mp4", new CarClient.Source() {
                    @Override public String name() { return "clip1.mp4"; }
                    @Override public long size() { return mp4.length; }
                    @Override public InputStream open() { return new ByteArrayInputStream(mp4); }
                }, true, null);
                // 3. 中控侧通过 Garage 分块上传第 3 个文件（GIF）
                String gifB64 = java.util.Base64.getEncoder().encodeToString("GIF89a\u0001\u0000\u0001\u0000\u0000\u0000\u0000;".getBytes(StandardCharsets.ISO_8859_1));
                Map<String, Object> saved = Json.parseObj(carPage.call(Json.write(Json.map("act", "save", "kind", "media", "name", "anim.gif", "at", 0, "last", true, "data", gifB64))));
                eq(true, saved.get("ok"));
                Map<String, Object> st = r.cli.get("/api/state");
                List<Object> ml = Json.arr(st.get("media"));
                eq(3, ml.size());
                eq("photo1.jpg", Json.str(Json.obj(ml.get(0)), "name", ""));
                eq("img", Json.str(Json.obj(ml.get(0)), "kind", ""));
                eq("clip1.mp4", Json.str(Json.obj(ml.get(1)), "name", ""));
                eq("vid", Json.str(Json.obj(ml.get(1)), "kind", ""));
                eq("anim.gif", Json.str(Json.obj(ml.get(2)), "name", ""));
                String v1 = Json.str(Json.obj(st.get("web")), "mediaVer", "");
                yes(!v1.isEmpty(), "未刷新 mediaVer");
                eq(3, Json.arr(Json.obj(st.get("web")).get("mediaList")).size());
                // 4. 调整轮播顺序：把 clip1.mp4 上移到第 1 位
                r.cli.post("/api/do", Json.map("act", "mediaMove", "name", "clip1.mp4", "dir", -1));
                Map<String, Object> st2 = r.cli.get("/api/state");
                List<Object> ml2 = Json.arr(st2.get("media"));
                eq("clip1.mp4", Json.str(Json.obj(ml2.get(0)), "name", ""));
                eq("photo1.jpg", Json.str(Json.obj(ml2.get(1)), "name", ""));
                yes(!v1.equals(Json.str(Json.obj(st2.get("web")), "mediaVer", "")), "调序后未刷新 mediaVer");
                // 5. 删除单项并核对双端同步
                r.cli.post("/api/do", Json.map("act", "mediaDrop", "name", "photo1.jpg"));
                Map<String, Object> carSt = Json.parseObj(carPage.call("{\"act\":\"state\"}"));
                eq(2, Json.arr(carSt.get("media")).size());
                eq(2, Json.arr(Json.obj(carSt.get("set")).get("mediaList")).size());
                r.stop();
            });
            g.test("方向盘加热远程控制：权限拦截、行驶保护、幂等、闭环确认、超时与标定", () -> {
                Rig r = new Rig().pair();
                // 不确认 P 挡和静止状态时不能打开面板
                eq(409, code(() -> r.cli.post("/api/do", Json.map("act", "steerHeat", "on", true))));
                r.c.feed(Sig.SPEED, 0, "QNX", 12);
                r.c.feedText(Sig.GEAR, "P", "QNX", 12);
                // 1. 未开启无障碍：409 a11y
                CarClient.ApiError e1 = fails(CarClient.ApiError.class, () -> r.cli.post("/api/do", Json.map("act", "steerHeat", "on", true)));
                eq(409, e1.code);
                eq("a11y", Json.str(e1.body, "why", ""));
                // 2. 开启无障碍但车在行驶：409 moving
                r.s.machine.a11yReady = true;
                r.c.feed(Sig.SPEED, 36, "QNX", 12);
                CarClient.ApiError e2 = fails(CarClient.ApiError.class, () -> r.cli.post("/api/do", Json.map("act", "steerHeat", "on", true)));
                eq(409, e2.code);
                eq("moving", Json.str(e2.body, "why", ""));
                // 3. 停稳挂 P 挡 + 已有实时状态 0：请求关闭触发幂等跳过，不调平台点击
                r.c.feed(Sig.SPEED, 0, "QNX", 12);
                r.c.feedText(Sig.GEAR, "P", "QNX", 12);
                long now = r.c.pf.up();
                r.c.live.alive(now);
                r.c.live.put("steerHeat", 0, now);
                int[] clicks = {0};
                r.s.machine.onSteerHeat = want -> {
                    clicks[0]++;
                    long t = r.c.pf.up();
                    r.c.live.alive(t);
                    r.c.live.put("steerHeat", want ? 1 : 0, t);
                    return null;
                };
                Map<String, Object> same = r.cli.post("/api/do", Json.map("act", "steerHeat", "on", false));
                eq(true, same.get("ok"));
                eq(0, clicks[0]);
                yes(Json.str(same, "msg", "").contains("已经关着"), "未幂等提示：" + same);
                // 4. 请求开启：触发点击并经 PRO 4194331 闭环确认成功
                r.s.machine.steerHeatFinished = false;
                r.cli.post("/api/do", Json.map("act", "steerHeat", "on", true));
                T.await("闭环确认开启", 3000, () -> !r.c.steerHeat.busy() && Boolean.TRUE.equals(r.c.steerHeatNow()));
                eq(1, clicks[0]);
                yes(r.s.machine.steerHeatFinished, "确认后未收起空调窗");
                Map<String, Object> sh = Json.obj(r.cli.get("/api/state").get("steerHeat"));
                eq(true, sh.get("on"));
                eq(true, sh.get("ok"));
                yes(Json.str(sh, "msg", "").contains("实车状态确认"), "未标明实车确认：" + sh);
                // 5. 模拟点击未命中：PRO 4194331 保持 1，推进时钟触发超时失败提示
                r.s.machine.steerHeatFinished = false;
                boolean[] ran = {false};
                r.s.machine.onSteerHeat = want -> {
                    ran[0] = true;
                    return null;
                };
                r.cli.post("/api/do", Json.map("act", "steerHeat", "on", false));
                T.await("超时报错", 3000, () -> {
                    if (ran[0]) r.s.machine.advance(600);
                    return !r.c.steerHeat.busy();
                });
                sh = Json.obj(r.cli.get("/api/state").get("steerHeat"));
                eq(false, sh.get("ok"));
                yes(r.s.machine.steerHeatFinished, "超时后未收起空调窗");
                // 6. 标定录制、持久化、导出与清除
                r.cli.post("/api/do", Json.map("act", "steerHeatLearn", "on", true));
                yes(r.s.machine.steerHeatLearning && r.c.steerHeat.learning(), "未进入标定态");
                r.c.steerHeatLearned(List.of(
                        new com.cockpitlab.core.sig.SteerHeat.Step("com.android.systemui", "id/ac", "空调", 72, 540, 2880, 1080),
                        new com.cockpitlab.core.sig.SteerHeat.Step("com.gwm.app.hvac", "id/steer_heat", "方向盘加热", 620, 480, 2880, 1080)));
                sh = Json.obj(r.cli.get("/api/state").get("steerHeat"));
                eq(2L, (long) Json.num(sh, "learned", 0));
                eq(false, sh.get("learning"));
                yes(Json.str(r.cli.post("/api/do", Json.map("act", "steerHeatDump")), "msg", "").contains("导出"), "控件树导出失败");
                r.cli.post("/api/do", Json.map("act", "steerHeatClear"));
                eq(0L, (long) Json.num(Json.obj(r.cli.get("/api/state").get("steerHeat")), "learned", -1));
                r.stop();
            });
            g.test("应用没在车机屏幕上时，打不开采集页，也说得出原因", () -> {
                Rig r = new Rig().pair();
                yes(fails(CarClient.ApiError.class, () -> r.cli.post("/api/do", Json.map("act", "tools", "on", true))).getMessage().contains("没有在车机上打开"), "没说原因");
                r.stop();
            });
            g.test("截图能解码，远程点按有效", () -> {
                Rig r = new Rig().pair();
                for (String s : new String[]{"cluster", "hud", "center"}) {
                    java.awt.image.BufferedImage b = javax.imageio.ImageIO.read(new ByteArrayInputStream(r.cli.bytes("/api/shot?screen=" + s + "&w=900&type=png")));
                    yes(b != null && b.getWidth() <= 900 && b.getWidth() > 400, s + " 截图不对");
                }
                eq(400, code(() -> r.cli.bytes("/api/shot?screen=x")));
                // 左侧导航第四项“数据”
                r.cli.post("/api/do", Json.map("act", "tap", "x", 100.0 / 2736, "y", 515.0 / 980));
                eq("data", r.c.ui.page());
                // 应用在后台时不会重画。连着点两下，第二下点的必须是新页面上的按钮
                Probe data = r.c.onUi(() -> {
                    Probe q = new Probe();
                    r.c.ui.draw(q, 2736, 980);
                    r.c.ui.go("project");
                    r.c.ui.draw(new Probe(), 2736, 980);
                    return q;
                });
                Probe.Txt to = data.find("演示");
                r.cli.post("/api/do", Json.map("act", "tap", "x", 100.0 / 2736, "y", 515.0 / 980));
                r.cli.post("/api/do", Json.map("act", "tap", "x", (to.x() + to.w() / 2) / 2736, "y", to.y() / 980));
                yes(r.c.sig.isDemo(), "第二下点空了");
                r.stop();
            });
            g.test("日志有新内容就马上返回", () -> {
                Rig r = new Rig().pair();
                long seq = (long) Json.num(r.cli.get("/api/logs?limit=5"), "seq", 0);
                Thread t = new Thread(() -> { try { Thread.sleep(400); } catch (InterruptedException e) { return; } r.c.box.info("t", "新的一条"); });
                t.start();
                long t0 = System.nanoTime();
                Map<String, Object> m = r.cli.get("/api/logs?after=" + seq + "&wait=6000");
                long ms = (System.nanoTime() - t0) / 1000000;
                yes(ms > 200 && ms < 3000, "等了 " + ms);
                eq("新的一条", Json.obj(Json.arr(m.get("items")).get(0)).get("msg"));
                r.stop();
            });
            g.test("应用重启后手机的日志能接上", () -> {
                Rig r = new Rig().pair();
                for (int i = 0; i < 400; i++) r.c.box.info("t", "旧" + i);
                Map<String, Object> m = r.cli.get("/api/logs?limit=5");
                r.s.crash("测试");
                r.s.start();
                await("调试服务恢复", 3000, () -> r.s.app().debugOn());
                Map<String, Object> n = r.cli.get("/api/logs?after=" + (long) Json.num(m, "seq", 0) + "&run=" + m.get("run"));
                yes(!m.get("run").equals(n.get("run")) && !Json.arr(n.get("items")).isEmpty(), "重启后日志断了");
                r.s.app().onUi(() -> { r.s.app().debug(false); return null; });
                r.s.quit();
            });
            g.test("诊断报告不带位置、路名和口令", () -> {
                Rig r = new Rig().pair();
                r.c.feedText(com.cockpitlab.core.sig.Sig.NAV_ROAD, "某某小区东路", "导航", 10);
                r.c.feed(com.cockpitlab.core.sig.Sig.ODO, 18236, "车", 10);
                byte[] z = r.cli.bytes("/api/report.zip");
                java.util.zip.ZipInputStream in = new java.util.zip.ZipInputStream(new ByteArrayInputStream(z));
                StringBuilder all = new StringBuilder();
                int n = 0;
                while (in.getNextEntry() != null) { all.append(new String(in.readAllBytes(), "UTF-8")); n++; }
                yes(n >= 2, "包里只有 " + n + " 个文件");
                yes(all.indexOf("某某小区东路") < 0, "带了路名");
                yes(all.indexOf("18236") < 0, "带了里程");
                yes(all.indexOf(r.cli.token()) < 0 && all.indexOf("\"hash\"") < 0, "带了配对信息");
                r.stop();
            });
            g.test("乱七八糟的请求不会把服务打挂", () -> {
                Rig r = new Rig().pair();
                String[] bad = {"GET\r\n\r\n", "GET /api/hello HTTP/9\r\n\r\n", "GET /%zz HTTP/1.1\r\n\r\n", "POST /api/pair HTTP/1.1\r\nTransfer-Encoding: chunked\r\n\r\n",
                        "POST /api/pair HTTP/1.1\r\nContent-Length: -5\r\n\r\n", "POST /api/pair HTTP/1.1\r\nContent-Length: 3\r\n\r\n{x}"};
                String[] want = {"400", "400", "400", "411", "400", "400"};
                for (int i = 0; i < bad.length; i++) { String a = raw(r.port, bad[i]); yes(a.contains(want[i]), bad[i].trim() + " → " + a); }
                // 二十个连上不说话的连接
                Socket[] idle = new Socket[20];
                for (int i = 0; i < idle.length; i++) idle[i] = new Socket("127.0.0.1", r.port);
                for (Socket k : idle) k.close();
                await("还能正常回应", 5000, () -> { try { return r.cli.hello() != null; } catch (IOException e) { return false; } });
                r.stop();
            });
            g.test("别的连接占着不放，新连接照样马上有回应", () -> {
                Rig r = new Rig().pair();
                // 手机和电脑用完一个连接都会留着，等下次再用。四十个远超过同时能服务的数量
                List<Socket> held = new ArrayList<>();
                long worst = 0;
                for (int i = 0; i < 40; i++) {
                    Socket k = new Socket("127.0.0.1", r.port);
                    held.add(k);
                    k.setSoTimeout(3000);
                    long t0 = System.nanoTime();
                    k.getOutputStream().write("GET /api/hello HTTP/1.1\r\nHost: x\r\n\r\n".getBytes());
                    int b;
                    try { b = k.getInputStream().read(); } catch (IOException e) { throw new AssertionError("第 " + (i + 1) + " 个连接：" + e.getMessage()); }
                    eq((int) 'H', b);
                    worst = Math.max(worst, (System.nanoTime() - t0) / 1000000);
                }
                yes(worst < 1000, "最慢等了 " + worst + " 毫秒");
                for (Socket k : held) k.close();
                r.stop();
            });
            g.test("关掉后端口立刻释放", () -> {
                Rig r = new Rig().pair();
                r.c.onUi(() -> { r.c.debug(false); return null; });
                fails(IOException.class, () -> r.cli.hello());
                r.c.onUi(() -> { r.c.debug(true); return null; });
                r.cli.hello();
                r.stop();
            });
            g.test("广播能找到车机", () -> {
                Rig r = new Rig();
                List<Discovery.Found> f = Discovery.scan(1500, null);
                yes(!f.isEmpty(), "没找到");
                r.stop();
            });
            g.test("界面卡住时接口返回 503，不会一直挂着", () -> {
                Rig r = new Rig().pair();
                r.s.freezeUi(9000);
                eq(503, code(() -> r.cli.get("/api/state")));
                eq("cockpitlab", r.cli.hello().get("app"));
                r.s.crash("测试完");
            });
            g.test("文件哈希", () -> eq("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", FileBox.sha256(new ByteArrayInputStream("abc".getBytes()))));
        });
    }
}
