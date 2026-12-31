package com.cockpitlab.sim;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.ToDoubleFunction;

/**
 * 假的车内总线：名字服务、转发 CAN 原始报文的服务、信号服务。
 * 消息的格式照公开的 fdbus（2020-09）写，和真的那一份逐字节比过；报文里各个数的位置照这台车的信号清单。
 */
public final class FakeBus implements Closeable {
    static final String FRAMES = "fdbus_mcu_ipc", SIGNALS = "fdbus_can_service";

    private final ServerSocket[] at = new ServerSocket[3];
    private final Set<Socket> open = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;
    /** 车现在的状况，键：rpm pedal throttle torque steer w0..w3 */
    volatile ToDoubleFunction<String> car = k -> 0;

    /** 收到过的、不是订阅的消息。必须一直是空的 */
    final List<String> strange = new CopyOnWriteArrayList<>();
    /** 收到过的订阅：服务 → 编号 */
    final List<String> asked = new CopyOnWriteArrayList<>();

    // ---- 毛病
    /** 名字服务不回答 */
    volatile boolean mute;
    /** 原始报文：""正常，none 不发，other 换一种格式，junk 发坏掉的消息，refuse 说不行，cut 发一会儿就断开 */
    volatile String frames = "", signals = "";
    /** 转速放错地方：发动机停着也有一个大数 */
    volatile boolean wrong;

    public FakeBus() throws IOException { this(0); }

    /** port 是名字服务的端口，0 就随便找 */
    public FakeBus(int port) throws IOException {
        int[] step = {0, 11, 5};
        IOException last = null;
        // 和车上一样：信号服务在名字服务后面第 5 个端口，原始报文在第 11 个
        for (int i = 0; i < 50 && at[2] == null; i++) {
            int base = port > 0 ? port : ThreadLocalRandom.current().nextInt(20000, 40000);
            try {
                for (int k = 0; k < 3; k++) { at[k] = new ServerSocket(); at[k].bind(new InetSocketAddress(InetAddress.getLoopbackAddress(), base + step[k]), 16); }
            } catch (IOException e) {
                last = e;
                for (int k = 0; k < 3; k++) { if (at[k] != null) at[k].close(); at[k] = null; }
            }
        }
        if (at[2] == null) throw last;
        for (int k = 0; k < 3; k++) { int n = k; go(() -> accept(n)); }
    }

    public String address() { return "127.0.0.1:" + at[0].getLocalPort(); }
    /** 现在有几个连接 */
    int links() { return open.size(); }

    private static void go(Runnable r) { Thread t = new Thread(r, "fake-bus"); t.setDaemon(true); t.start(); }

    private void accept(int k) {
        while (!closed) try {
            Socket s = at[k].accept();
            s.setTcpNoDelay(true);
            open.add(s);
            go(() -> { try { serve(s, k); } catch (IOException | InterruptedException e) { /* 走了 */ } finally { drop(s); } });
        } catch (IOException e) { if (!closed) e.printStackTrace(); }
    }

    private void drop(Socket s) { open.remove(s); try { s.close(); } catch (IOException e) { /* 已经断了 */ } }

    /** 全部断开，和服务重启一样 */
    void dropAll() { for (Socket s : open) drop(s); }

    @Override public void close() {
        closed = true;
        for (ServerSocket s : at) try { s.close(); } catch (IOException e) { /* 没关系 */ }
        dropAll();
    }

    private void serve(Socket s, int k) throws IOException, InterruptedException {
        DataInputStream in = new DataInputStream(s.getInputStream());
        Set<Integer> want = ConcurrentHashMap.newKeySet();
        boolean sending = false;
        while (true) {
            byte[] p = new byte[8];
            in.readFully(p);
            ByteBuffer h = ByteBuffer.wrap(p).order(ByteOrder.LITTLE_ENDIAN);
            int all = h.getInt(), head = h.getInt();
            if (all < 30 || all > 1 << 20 || head < 22) { strange.add("长度 " + all + " " + head); return; }
            byte[] b = new byte[all - 8];
            in.readFully(b);
            ByteBuffer m = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
            if (b[0] != 3 || m.getInt(5) != 0 || m.getInt(17) != b.length - head) { strange.add("类型 " + b[0] + " 编号 " + m.getInt(5)); return; }
            m.position(head);
            for (int n = m.getShort(); n > 0; n--) {
                int code = m.getInt();
                String name = "";
                if (m.get() == 1) { byte[] t = new byte[m.getShort()]; m.get(t); name = new String(t, 0, t.length - 1, StandardCharsets.UTF_8); if (t[t.length - 1] != 0) strange.add("名字没有结尾"); }
                asked.add(k + " " + code + " " + name);
                if (k > 0) want.add(code);
                else if (!mute && code == 7 && (name.equals(FRAMES) || name.equals(SIGNALS))) send(s, 7, where(name, at[name.equals(FRAMES) ? 1 : 2].getLocalPort()), name);
            }
            if (m.hasRemaining()) strange.add("多出 " + m.remaining() + " 字节");
            if (k > 0 && !sending) { sending = true; go(() -> { try { if (k == 1) frames(s, want); else signals(s, want); } catch (IOException | InterruptedException e) { drop(s); } }); }
        }
    }

    // ------------------------------------------------------------ 发出去的

    private static void text(ByteArrayOutputStream o, String s) { byte[] b = s.getBytes(StandardCharsets.UTF_8); o.write(b.length + 1); o.write(b.length + 1 >> 8); o.writeBytes(b); o.write(0); }

    private static byte[] where(String name, int port) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        text(o, name);
        text(o, "qnx");
        o.write(0);
        o.write(2);
        o.write(0);
        text(o, "ipc:///tmp/fdb-ipc" + port);
        text(o, "tcp://193.18.1.200:" + port);
        o.writeBytes(new byte[]{1, 0, 0, 1});
        return o.toByteArray();
    }

    /** 类型 4 的事件。头里带发出的时刻，有名字的还带名字，所以头不止 22 个字节 */
    private static void send(Socket s, int code, byte[] data, String name) throws IOException {
        ByteArrayOutputStream x = new ByteArrayOutputStream();
        if (name != null) text(x, name);
        x.writeBytes(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(System.nanoTime()).array());
        out(s, 4, code, data, name == null ? 4 : 6, x.toByteArray());
    }

    private static void out(Socket s, int type, int code, byte[] data, int options, byte[] more) throws IOException {
        int head = 22 + more.length;
        ByteBuffer b = ByteBuffer.allocate(8 + head + data.length).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(8 + head + data.length).putInt(head).put((byte) type).putInt(1).putInt(code).putInt(0).putInt(0).putInt(data.length).put((byte) options).put(more).put(data);
        synchronized (s) { s.getOutputStream().write(b.array()); }
    }

    /** at 是最高位，数的位往低处走，走完一个字节到下一个字节的最高位 */
    static void put(byte[] d, int at, int len, long v) {
        for (int i = len - 1, b = at; i >= 0; i--) { if ((v >> i & 1) != 0) d[b / 8] |= (byte) (1 << b % 8); b = b % 8 == 0 ? b + 15 : b - 1; }
    }

    private long n(String k, double scale, double base) { return Math.round((car.applyAsDouble(k) - base) / scale); }

    private byte[] data(int id) {
        byte[] d = new byte[id == 0x60 || id == 0x138 || id == 0x236 ? 64 : 8];
        switch (id) {
            case 0x111 -> { if (wrong) put(d, 47, 16, 43690); else put(d, 47, 16, n("rpm", 0.125, 0)); }
            case 0x60 -> put(d, 103, 8, n("pedal", 100 / 254.0, 0));
            case 0x271 -> { put(d, 31, 8, n("pedal", 100 / 254.0, 0)); put(d, 39, 8, n("throttle", 100 / 254.0, 0)); }
            case 0x82 -> put(d, 15, 16, n("torque", 100 / 32768.0, -100));
            case 0xa1 -> { double a = car.applyAsDouble("steer"); put(d, 15, 15, Math.round(Math.abs(a) * 10)); put(d, 16, 1, a > 0 ? 1 : 0); }
            case 0x231 -> { put(d, 12, 13, n("w0", 0.05625, 0)); put(d, 28, 13, n("w1", 0.05625, 0)); }
            case 0x246 -> { put(d, 12, 13, n("w2", 0.05625, 0)); put(d, 28, 13, n("w3", 0.05625, 0)); }
            case 0x371 -> { put(d, 31, 8, 174); put(d, 15, 8, 101); }
            case 0x385 -> put(d, 23, 8, 84);
            default -> new Random(id).nextBytes(d);
        }
        return d;
    }

    private static final int[] IDS = {0x111, 0x60, 0x271, 0x82, 0xa1, 0x231, 0x246, 0x371, 0x385, 0x14f, 0x2d3, 0x345, 0x3e1};

    private void frames(Socket s, Set<Integer> want) throws IOException, InterruptedException {
        for (int i = 0; ; i++) {
            Thread.sleep(3);
            if (!want.contains(0x0100) || frames.equals("none")) continue;
            if (frames.equals("refuse")) { ByteArrayOutputStream o = new ByteArrayOutputStream(); o.writeBytes(new byte[]{-2, -1, -1, -1, 1}); text(o, "no"); out(s, 7, 0x0100, o.toByteArray(), 0, new byte[0]); return; }
            if (frames.equals("junk")) { synchronized (s) { s.getOutputStream().write(new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9}); } return; }
            if (frames.equals("cut") && i > 400) { drop(s); return; }
            int id = IDS[i % IDS.length];
            byte[] d = data(id);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            if (frames.equals("other")) o.writeBytes(new byte[]{(byte) id, (byte) (id >> 8), 0, 0, (byte) d.length});
            else o.writeBytes(new byte[]{0x0a, (byte) (d.length + 7), 1, 0, (byte) d.length, 0, 0, (byte) (id >> 8), (byte) id});
            o.writeBytes(d);
            send(s, 0x0100, o.toByteArray(), null);
        }
    }

    /** 编号 → 键、几个字节、一格多少、从几算起。大的在前 */
    private static final Map<Integer, Object[]> SIGS = Map.of(17915648, new Object[]{"rpm", 2, 0.125, 0.0}, 6317952, new Object[]{"pedal", 1, 100 / 254.0, 0.0},
            40970112, new Object[]{"throttle", 1, 100 / 254.0, 0.0}, 8527616, new Object[]{"torque", 2, 100 / 32768.0, -100.0}, 10555376, new Object[]{"steer", 2, 0.1, 0.0});

    private void signals(Socket s, Set<Integer> want) throws IOException, InterruptedException {
        while (true) {
            Thread.sleep(100);
            if (signals.equals("none")) continue;
            for (Map.Entry<Integer, Object[]> e : SIGS.entrySet()) {
                if (!want.contains(e.getKey())) continue;
                Object[] x = e.getValue();
                int k = (Integer) x[1];
                long v = Math.round((Math.abs(x[0].equals("torque") ? 0 : car.applyAsDouble((String) x[0])) + (x[0].equals("torque") ? car.applyAsDouble("torque") : 0) - (Double) x[3]) / (Double) x[2]);
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                // 车上的格式没人知道。这里随便编一种：前面有编号，后面还跟着两个字节
                o.writeBytes(ByteBuffer.allocate(4).putInt(e.getKey()).array());
                for (int i = k - 1; i >= 0; i--) o.write((int) (v >> 8 * i));
                o.writeBytes(new byte[]{0x18, 1});
                send(s, e.getKey(), o.toByteArray(), null);
            }
        }
    }
}
