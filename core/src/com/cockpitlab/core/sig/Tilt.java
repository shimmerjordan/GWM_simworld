package com.cockpitlab.core.sig;

/**
 * 用重力方向算车身姿态。中控屏的安装角度各车不同，所以先在平地记一次重力方向当作“水平”，
 * 再假定屏幕朝向车内（屏幕法线指向车尾），就能得出车头方向。没记过水平就不给数，免得把安装角当成坡度。
 */
public final class Tilt {
    private double[] up, fwd, right;
    private double[] smooth;
    private long last;

    /** g 是静止时传感器读数（安卓约定：指向天空，约 9.8）。方向不可用时返回 false */
    public boolean level(double[] g) {
        double n = len(g);
        if (g.length != 3 || !(n >= 7 && n <= 12.5)) return false;
        double[] u = {g[0] / n, g[1] / n, g[2] / n};
        // 屏幕法线 z 指向车尾，车头方向就是 -z 去掉竖直分量
        double[] f = {u[2] * u[0], u[2] * u[1], u[2] * u[2] - 1};
        double m = len(f);
        // 屏幕几乎平躺时分不出前后
        if (m < 0.25) return false;
        for (int i = 0; i < 3; i++) f[i] /= m;
        up = u;
        fwd = f;
        right = new double[]{f[1] * u[2] - f[2] * u[1], f[2] * u[0] - f[0] * u[2], f[0] * u[1] - f[1] * u[0]};
        return true;
    }

    public boolean ready() { return up != null; }

    /** 滤掉颠簸后的重力方向 */
    public double[] feed(double x, double y, double z, long now) {
        double dt = smooth == null ? 0 : Math.max(0, Math.min(1000, now - last));
        last = now;
        if (smooth == null) smooth = new double[]{x, y, z};
        double k = 1 - Math.exp(-dt / 450.0);
        smooth[0] += (x - smooth[0]) * k;
        smooth[1] += (y - smooth[1]) * k;
        smooth[2] += (z - smooth[2]) * k;
        return smooth.clone();
    }

    public double[] current() { return smooth == null ? null : smooth.clone(); }

    /** 抬头为正 */
    public double pitch(double[] g) { return Math.toDegrees(Math.atan2(dot(g, fwd), dot(g, up))); }
    /** 右侧低为正 */
    public double roll(double[] g) { return Math.toDegrees(Math.atan2(-dot(g, right), dot(g, up))); }

    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    private static double len(double[] a) { return Math.sqrt(dot(a, a)); }
}
