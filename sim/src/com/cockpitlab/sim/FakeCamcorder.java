package com.cockpitlab.sim;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * 假的录像程序：照设置文件，把 sim/cam 里的一段录像一圈一圈地用 RTP 发出去，一秒 30 张。
 *
 * 和车上的一样：先发解码要用的参数，PPS 后面跟着一截没用的字节；一张画面拆成几个包，最后一个打结束记号；15 张里有一张完整的；发够张数自己退出。
 * 包的编号和时刻都从快要绕回 0 的地方开始，每次跑都会碰到绕回。
 */
final class FakeCamcorder extends Thread {
    /** 出的毛病，几路共用，随时能改 */
    static final class Trouble {
        /** 开始以后多久才有第一张（毫秒）；每一百个包丢几个；每隔几个包就把相邻两个调个儿，0 是不调 */
        volatile int warm = 700, swap;
        volatile double loss;
        /** 哪几路不出声（第 4 路是 1<<4）；写到空设备就不出画面；不管怎样，一退出登录它就跟着停；不理好好说的“停” */
        volatile int mute;
        volatile boolean fussy, clingy, deaf;
        /** 不打“一张结束了”的记号；参数只在开头发一次 */
        volatile boolean noMark, once;
        /** 各路的镜头对着哪边，见 Scene.NAME */
        volatile int[] seat = SEAT;
    }

    /** 平常：左、后、右、前 */
    static final int[] SEAT = {2, 1, 3, 0};

    private static final Map<Integer, List<byte[]>> CLIPS = new HashMap<>();
    private static final int PART = 1400;

    final int pid, cam;
    final String args;
    /** 不理会挂断信号 */
    final boolean immune;
    private final Trouble bad;
    private final int port, most;
    private final InetAddress to;
    private final Gate gate;
    private final boolean nowhere;
    private final Random dice = new Random(7);
    volatile boolean dead;
    /** 发了几张、几个包 */
    volatile int frames, packets;
    private int seq = 65500;
    private DatagramSocket s;
    private byte[] held;

    FakeCamcorder(int pid, String args, String cfg, boolean immune, Trouble bad) throws IOException {
        super("fake-camcorder-" + pid);
        setDaemon(true);
        Map<String, String> m = new HashMap<>();
        for (String l : cfg.split("\n")) { int k = l.indexOf('='); if (k > 0) m.put(l.substring(0, k).trim(), l.substring(k + 1).trim()); }
        this.pid = pid;
        this.args = args;
        this.immune = immune;
        this.bad = bad;
        cam = Integer.parseInt(m.get("QcarcamInput"));
        port = Integer.parseInt(m.get("DestPort"));
        most = Integer.parseInt(m.get("NumFrames"));
        nowhere = m.get("OutFile").equals("/dev/null");
        for (String k : new String[]{"FrameWidth=1280", "FrameHeight=960", "OutputFrameWidth=1280", "OutputFrameHeight=960", "InputFormat=3", "EnableNetworkSink=1", "EnableRTP=1", "PayLoadType=RTP_H264", "FPS=30"})
            if (!k.endsWith("=" + m.get(k.substring(0, k.indexOf('='))))) throw new IOException("设置不对：" + k);
        to = InetAddress.getByName(m.get("RemoteIP"));
        // 这个地址不在这台电脑上：是安卓模拟器里的应用
        gate = NetworkInterface.getByInetAddress(to) == null ? Gate.at(port) : null;
    }

    /** 一段录像拆成一段一段（去掉起始码） */
    static List<byte[]> clip(int seat) throws IOException {
        synchronized (CLIPS) {
            List<byte[]> l = CLIPS.get(seat);
            if (l != null) return l;
            byte[] b;
            try (InputStream in = FakeCamcorder.class.getResourceAsStream("/sim/cam/" + seat + ".h264")) { b = in != null ? in.readAllBytes() : Files.readAllBytes(new File("sim/cam/" + seat + ".h264").toPath()); }
            l = new ArrayList<>();
            int from = -1;
            for (int i = 0; i + 2 < b.length; i++) if (b[i] == 0 && b[i + 1] == 0 && b[i + 2] == 1) {
                if (from >= 0) l.add(java.util.Arrays.copyOfRange(b, from, b[i - 1] == 0 ? i - 1 : i));
                from = i + 3;
                i += 2;
            }
            l.add(java.util.Arrays.copyOfRange(b, from, b.length));
            // 编码器自己的说明不发
            l.removeIf(x -> (x[0] & 31) == 6);
            CLIPS.put(seat, l);
            return l;
        }
    }

    @Override public void run() {
        try (DatagramSocket x = new DatagramSocket()) {
            s = x;
            List<byte[]> all = clip(bad.seat[cam - 4]);
            byte[] sps = null, pps = null;
            List<byte[]> pics = new ArrayList<>();
            for (byte[] n : all) { int t = n[0] & 31; if (t == 7) sps = n; else if (t == 8) pps = n; else pics.add(n); }
            byte[] tail = java.util.Arrays.copyOf(pps, pps.length + 6);
            for (int i = 0; i < 6; i++) tail[pps.length + i] = (byte) (0x5a + i * 37);
            sleep(bad.warm);
            long from = System.nanoTime();
            int ts = -90000;
            for (int n = 0; n < most && !dead; n++, ts += 3000) {
                long wait = from + n * 33333333L - System.nanoTime();
                if (wait > 0) sleep(wait / 1000000, (int) (wait % 1000000));
                if ((bad.mute >> cam & 1) != 0 || bad.fussy && nowhere) continue;
                byte[] p = pics.get(n % pics.size());
                if (n == 0 || (p[0] & 31) == 5 && !bad.once) { send(sps, 0, sps.length, null, ts, false); send(tail, 0, tail.length, null, ts, false); }
                picture(p, ts);
                frames++;
            }
        } catch (IOException e) { if (!dead) System.out.println("假的录像程序停了：" + e); }
        catch (InterruptedException e) { /* 被停掉 */ }
        dead = true;
    }

    private void picture(byte[] p, int ts) throws IOException {
        if (p.length <= PART) { send(p, 0, p.length, null, ts, true); return; }
        for (int at = 1; at < p.length; at += PART) {
            int n = Math.min(PART, p.length - at);
            boolean end = at + n == p.length;
            send(p, at, n, new byte[]{(byte) (p[0] & 0xE0 | 28), (byte) (p[0] & 31 | (at == 1 ? 128 : 0) | (end ? 64 : 0))}, ts, end);
        }
    }

    private void send(byte[] b, int at, int n, byte[] head, int ts, boolean end) throws IOException {
        int h = head == null ? 0 : head.length;
        byte[] o = new byte[12 + h + n];
        o[0] = (byte) 0x80;
        o[1] = (byte) (96 | (end && !bad.noMark ? 128 : 0));
        o[2] = (byte) (seq >> 8);
        o[3] = (byte) seq;
        for (int i = 0; i < 4; i++) { o[4 + i] = (byte) (ts >> 24 - i * 8); o[8 + i] = (byte) (pid * 7919 >> 24 - i * 8); }
        if (h > 0) System.arraycopy(head, 0, o, 12, h);
        System.arraycopy(b, at, o, 12 + h, n);
        seq = seq + 1 & 0xffff;
        packets++;
        if (bad.loss > 0 && dice.nextDouble() * 100 < bad.loss) return;
        if (bad.swap > 0 && held == null && packets % bad.swap == 0) { held = o; return; }
        put(o);
        if (held != null) { put(held); held = null; }
    }

    private void put(byte[] o) throws IOException {
        if (gate != null) gate.send(o);
        else s.send(new DatagramPacket(o, o.length, to, port));
    }

    void kill() { dead = true; interrupt(); }
}
