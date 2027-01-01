package com.cockpitlab.core.sig;

/**
 * CAN 报文里的一个信号：在哪个编号的报文里，从第几位起，几位，怎么换算。
 * 位置取自这台车自己的信号清单（can_service_config.json：编号 = 报文 × 65536 + 起始位 × K + 位数 × 16），换算取自公开的长城 DBC，两边位置一致。
 */
final class Can {
    final String key;
    final int id, at, len;
    final double k, b;

    private Can(String key, int id, int at, int len, double k, double b) {
        this.key = key;
        this.id = id;
        this.at = at;
        this.len = len;
        this.k = k;
        this.b = b;
    }

    private static final double PCT = 100 / 254.0, KMH = 0.05625;

    /** ALL 里的顺序。前五个给画面用，油门有两个来源：混动系统算好的，和发动机自己量的 */
    static final int RPM = 0, PEDAL = 1, PEDAL2 = 2, THROTTLE = 3, TORQUE = 4, STEER = 5, WHEEL = 6, SHOWN = 5;

    static final Can[] ALL = {
            new Can("rpm", 0x111, 47, 16, 0.125, 0),
            new Can("pedal", 0x060, 103, 8, PCT, 0), new Can("pedal", 0x271, 31, 8, PCT, 0),
            new Can("throttle", 0x271, 39, 8, PCT, 0),
            new Can("torque", 0x082, 15, 16, 100 / 32768.0, -100),
            // 日志里也有的，拿来核对。方向盘只有大小，没有左右
            new Can("steer", 0x0a1, 15, 15, 0.1, 0),
            new Can("w0", 0x231, 12, 13, KMH, 0), new Can("w1", 0x231, 28, 13, KMH, 0), new Can("w2", 0x246, 12, 13, KMH, 0), new Can("w3", 0x246, 28, 13, KMH, 0),
            // 换算还没核对的，只写进诊断，都是原始的数
            new Can("coolant", 0x371, 31, 8, 1, 0), new Can("baro", 0x371, 15, 8, 1, 0), new Can("outTemp", 0x385, 23, 8, 1, 0), new Can("gearOil", 0x236, 87, 8, 1, 0),
            new Can("ax", 0x245, 15, 16, 1, 0), new Can("ay", 0x245, 31, 16, 1, 0), new Can("hood", 0x19b, 21, 1, 1, 0), new Can("speedA", 0x138, 76, 13, 1, 0), new Can("speedB", 0x265, 12, 13, 1, 0)};

    /**
     * 数旁边说它“有没有效”的几位，和同一条报文里的第二份油门。只在原始报文里看，不去订阅，所以不在 ALL 里。
     * 前四个这台车自己的信号清单里有；转速的那两位和发动机状态只有公开的长城 DBC 里有，这台车上还没见过。
     */
    static final Can PEDAL_OK = new Can("pedal", 0x060, 127, 1, 1, 0), DIAG = new Can("pedalDiag", 0x060, 79, 8, PCT, 0), DIAG_OK = new Can("pedalDiag", 0x060, 85, 1, 1, 0),
            PEDAL2_OK = new Can("pedal2", 0x271, 50, 2, 1, 0), RPM_OK = new Can("rpm", 0x111, 63, 2, 1, 0), ENGINE = new Can("engine", 0x271, 62, 2, 1, 0);

    /** 信号服务里的编号 */
    int sid() { return id * 65536 + at * (32 << 31 - Integer.numberOfLeadingZeros(len)) + len * 16; }

    /** 占几个字节 */
    int bytes() { return (len + 7) / 8; }

    /** 换算成实际的数。全是 1 表示没有，返回 NaN */
    double value(long raw) { return raw < 0 || len > 1 && raw == (1L << len) - 1 ? Double.NaN : raw * k + b; }

    /** at 是最高位，往低位走，走完一个字节接下一个字节的最高位。报文不够长返回 -1 */
    long raw(byte[] d, int off, int n) {
        long v = 0;
        int i = at / 8, j = at % 8;
        for (int c = 0; c < len; c++) {
            if (i >= n) return -1;
            v = v << 1 | d[off + i] >> j & 1;
            if (j-- == 0) { j = 7; i++; }
        }
        return v;
    }
}
