package com.cockpitlab.core.cam;

/** 打转向时该看哪一边。双闪两边都亮，哪边也不看。 */
public final class TurnCam {
    public static final int NONE = 0, RIGHT = 1, LEFT = 2, BOTH = 3;
    /** 打双闪时两边的灯不是同时报上来的，先报的那一下不能当成打转向 */
    private static final long SETTLE = 120;

    private int now;
    private long since, until;
    private boolean lit, mute;

    public synchronized void feed(int v, long t) {
        if (v == LEFT || v == RIGHT) {
            if (v != now) { mute = false; since = t; }
            now = v;
            lit = true;
        } else {
            if (lit) until = t;
            // 关双闪时两边也不是同时灭的，只亮了一下的那边不算
            if (lit && t - since < SETTLE) now = NONE;
            lit = false;
            if (v == BOTH) now = NONE;
        }
    }

    /** 车上的人把小窗点掉了，这一次不再弹 */
    public synchronized void dismiss() { mute = true; }

    /** 现在该看哪边。keep 是转向灯停了以后再多留多久 */
    public synchronized int at(long t, long keep) {
        if (now != NONE && !lit && t - until > keep) now = NONE;
        return mute || t - since < SETTLE ? NONE : now;
    }
}
