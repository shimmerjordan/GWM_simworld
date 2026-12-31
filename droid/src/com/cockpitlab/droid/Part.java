package com.cockpitlab.droid;

import java.io.IOException;
import java.io.InputStream;

/**
 * 网页要一个文件的后半截时（Range），交给浏览器内核的流。
 * 内核拿到流以后会自己再跳过前面那一截，可我们给的已经从那里开始，所以它跳的那一下只当跳过了。
 * 内核不跳也没关系。
 */
public final class Part extends InputStream {
    private final InputStream in;
    private final long total;
    /** 内核还会来跳多少 */
    private long skip;
    private boolean read;

    /** in 已经停在 from 上，total 是整个文件多大，不知道就是 -1 */
    public Part(InputStream in, long from, long total) {
        this.in = in;
        this.total = total;
        skip = from;
    }

    /** 头一次读以前问的是整个有多大，内核拿它来算要多少 */
    @Override public int available() throws IOException { return read || total < 0 ? in.available() : (int) Math.min(Integer.MAX_VALUE, total); }

    @Override public long skip(long n) throws IOException {
        if (read || skip <= 0) return in.skip(n);
        long k = Math.min(n, skip);
        skip -= k;
        return k;
    }

    @Override public int read() throws IOException { read = true; return in.read(); }
    @Override public int read(byte[] b, int off, int len) throws IOException { read = true; return in.read(b, off, len); }
    @Override public void close() throws IOException { in.close(); }
}
