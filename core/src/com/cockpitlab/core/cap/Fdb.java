package com.cockpitlab.core.cap;

import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 车内总线 FDBus 的客户端，只听不说。那条总线也收指令，所以除了“订阅”，别的消息这里没有代码能拼出来。
 * 格式照公开的 fdbus 源码（2020 年 9 月，和车上日志里的行号对得上）自己写的，数都是小端。
 *
 * 对面的服务还管着 HUD 和空调，收得慢、发半条都会拖住它：收的缓冲开大，一条消息一次写完，不用了马上断开。
 */
public final class Fdb implements Closeable {
    private static final int SUBSCRIBE = 3, EVENT = 4, STATUS = 7;
    private static final int PREFIX = 8, HEAD = 22, BIGGEST = 1 << 20;
    /** 名字服务的事件：某个服务在哪 */
    private static final int WHERE = 7;

    public interface Sink {
        /** 来了一条。b 只在这次调用里有效 */
        void event(int code, byte[] b, int off, int len);
        /** 对面说不行 */
        void refused(String why);
    }

    private final Socket s;
    private final InputStream in;
    private byte[] buf = new byte[65536];
    private int have;

    private Fdb(Socket s) throws IOException {
        this.s = s;
        in = s.getInputStream();
    }

    public static Fdb open(String host, int port, int ms) throws IOException {
        Socket s = new Socket();
        try {
            // 连接之前设才有用。按一秒几百条算，读的线程停半分钟对面也不会等
            s.setReceiveBufferSize(BIGGEST);
            s.setTcpNoDelay(true);
            s.connect(new InetSocketAddress(host, port), ms);
            s.setSoTimeout(500);
            return new Fdb(s);
        } catch (IOException e) {
            s.close();
            throw e;
        }
    }

    /** 订阅。可以分几次，后面的加在前面的上。没有退订：退订时名单空着，会把别人订的也一起退掉 */
    public void listen(int... codes) throws IOException { if (codes.length > 0) s.getOutputStream().write(ask(codes, null)); }

    /** 整个类只会拼这一种消息。names 不是 null 时，第几个编号只要第几个名字的 */
    static byte[] ask(int[] codes, String[] names) {
        ByteArrayOutputStream p = new ByteArrayOutputStream(), o = new ByteArrayOutputStream();
        put(p, codes.length, 2);
        for (int i = 0; i < codes.length; i++) {
            put(p, codes[i], 4);
            p.write(names == null ? 0 : 1);
            if (names == null) continue;
            put(p, names[i].length() + 1, 2);
            for (char c : names[i].toCharArray()) p.write(c);
            p.write(0);
        }
        put(o, PREFIX + HEAD + p.size(), 4);
        put(o, HEAD, 4);
        o.write(SUBSCRIBE);
        put(o, 1, 4);
        put(o, 0, 4);
        put(o, 0, 4);
        put(o, 0, 4);
        put(o, p.size(), 4);
        o.write(0);
        o.write(p.toByteArray(), 0, p.size());
        return o.toByteArray();
    }

    private static void put(ByteArrayOutputStream o, int v, int n) { for (int i = 0; i < n; i++) o.write(v >>> 8 * i); }

    /** 来了几条就交出去几条，没有就等半秒。对面断开了返回 false */
    public boolean read(Sink to) throws IOException {
        int n;
        try { n = in.read(buf, have, buf.length - have); }
        catch (SocketTimeoutException e) { return true; }
        if (n < 0) return false;
        have += n;
        int at = 0;
        long all = 0;
        while (have - at >= PREFIX) {
            all = num(buf, at, 4);
            long head = num(buf, at + 4, 4);
            if (head < HEAD || all < PREFIX + head || all > BIGGEST) throw new IOException("收到的数据不是总线的格式");
            if (have - at < all) break;
            int kind = buf[at + 8], code = (int) num(buf, at + 13, 4), off = at + PREFIX + (int) head, len = (int) all - PREFIX - (int) head;
            if (kind == EVENT) to.event(code, buf, off, len);
            else if (kind == STATUS) to.refused("对面拒绝了" + (len < 4 ? "" : "（" + (int) num(buf, off, 4) + "）"));
            at += (int) all;
            all = 0;
        }
        have -= at;
        byte[] to2 = all > buf.length ? new byte[(int) all] : buf;
        System.arraycopy(buf, at, to2, 0, have);
        buf = to2;
        return true;
    }

    /** 这几个服务各在哪个端口。没登记的不在里面 */
    public static Map<String, Integer> where(String host, int port, int ms, String... names) throws IOException {
        final Map<String, Integer> r = new LinkedHashMap<String, Integer>();
        Fdb f = open(host, port, ms);
        try {
            int[] codes = new int[names.length];
            Arrays.fill(codes, WHERE);
            f.s.getOutputStream().write(ask(codes, names));
            long end = System.nanoTime() + ms * 1000000L;
            Sink to = new Sink() {
                @Override public void event(int code, byte[] b, int off, int len) {
                    int[] at = {off, off + len};
                    String name = text(b, at);
                    text(b, at);
                    at[0]++;
                    int n = at[0] + 2 > at[1] ? 0 : (int) num(b, at[0], 2);
                    at[0] += 2;
                    for (; n > 0 && at[0] < at[1]; n--) {
                        String a = text(b, at);
                        if (a.matches("tcp://[0-9.]+:\\d{1,5}")) r.put(name, Integer.parseInt(a.substring(a.lastIndexOf(':') + 1)));
                    }
                }
                @Override public void refused(String why) { }
            };
            while (r.size() < names.length && System.nanoTime() < end && f.read(to)) { }
        } finally { f.close(); }
        return r;
    }

    /** 两个字节的长度（算上结尾的 0），然后是字 */
    private static String text(byte[] b, int[] at) {
        if (at[0] + 2 > at[1]) return "";
        int n = (int) num(b, at[0], 2), from = at[0] + 2;
        at[0] = from + n;
        StringBuilder s = new StringBuilder();
        for (int i = from; i < at[0] - 1 && i < at[1]; i++) s.append((char) (b[i] & 255));
        return s.toString();
    }

    private static long num(byte[] b, int at, int n) {
        long v = 0;
        for (int i = n - 1; i >= 0; i--) v = v << 8 | b[at + i] & 255;
        return v;
    }

    @Override public void close() {
        try { s.close(); } catch (IOException e) { /* 本来就要断 */ }
    }
}
