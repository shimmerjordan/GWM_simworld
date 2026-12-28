package com.cockpitlab.sim;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.Platform;

import javax.swing.JFrame;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * 用法：java -jar 仿真器.jar [--home 工程目录] [--profile tank400] [--data 数据目录] [--serve 端口]
 * 带上 --serve 就不开窗口，只在那个端口等手机或 car.py 来连，配对码写在屏幕上。
 */
public final class SimMain {
    private static List<Profile> profiles;
    private static File data;
    private static JFrame frame;
    private static Sim sim;

    public static void main(String[] a) throws Exception {
        File home = new File(arg(a, "--home", "."));
        String want = arg(a, "--profile", "tank400");
        data = new File(arg(a, "--data", new File(home, "sim-data").getPath()));
        System.setProperty("sun.java2d.uiScale.enabled", "true");
        G2d.fonts(new File(home, "assets/fonts/B612-Bold.ttf"));
        profiles = Profile.all(new File(home, "profiles"));
        Profile p = profiles.stream().filter(x -> x.id.equals(want)).findFirst().orElse(profiles.get(0));
        ScheduledExecutorService feed = Executors.newSingleThreadScheduledExecutor(r -> { Thread t = new Thread(r, "sim-can"); t.setDaemon(true); return t; });
        feed.scheduleAtFixedRate(() -> { Sim s = sim; if (s != null) s.feedOnce(); }, 100, 100, TimeUnit.MILLISECONDS);
        String port = arg(a, "--serve", "");
        if (port.isEmpty()) SwingUtilities.invokeLater(() -> open(p));
        else serve(p, Integer.parseInt(port));
    }

    private static void serve(Profile p, int port) throws Exception {
        Sim s = new Sim(new File(data, p.id), screens(p));
        FakeQnx q = qnx();
        if (q != null) s.qnx(q);
        Cockpit c = s.start();
        sim = s;
        c.onUi(() -> { c.debug(false); c.prefs.set("port", port); c.debug(true); return null; });
        System.out.println(c.debugOn() ? "配对码 " + c.pairing.open(c.pf.up()) : c.debugError());
        System.out.flush();
        Thread.currentThread().join();
    }

    private static String arg(String[] a, String k, String def) {
        for (int i = 0; i + 1 < a.length; i++) if (a[i].equals(k)) return a[i + 1];
        return def;
    }

    static List<Platform.Screen> screens(Profile p) {
        List<Platform.Screen> s = new ArrayList<>();
        for (Profile.Panel k : p.panels) s.add(k.screen);
        return s;
    }

    private static FakeQnx qnx;

    private static FakeQnx qnx() {
        // 换车型时接着用同一个
        if (qnx == null) try { qnx = new FakeQnx(0, true); } catch (java.io.IOException e) { System.err.println("假的 QNX 没起来：" + e.getMessage()); }
        return qnx;
    }

    private static FakeAdbd adb;

    private static FakeAdbd adb() {
        if (adb == null) try { adb = new FakeAdbd(0); } catch (java.io.IOException e) { System.err.println("假的 ADB 没起来：" + e.getMessage()); }
        return adb;
    }

    private static void open(Profile p) {
        Sim s = new Sim(new File(data, p.id), screens(p));
        FakeQnx q = qnx();
        if (q != null) s.qnx(q);
        FakeAdbd d = adb();
        if (d != null) {
            s.adb(d);
            // 真车上这个窗弹在车机屏幕中间
            d.onAsk = () -> SwingUtilities.invokeLater(() -> {
                if (JOptionPane.showConfirmDialog(frame, "允许 USB 调试吗？", "车机屏幕上会弹出这个", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) d.tap = true;
            });
        }
        s.start();
        sim = s;
        frame = SimWindow.open(s, p, () -> {
            Profile n = profiles.get((profiles.indexOf(p) + 1) % profiles.size());
            JFrame old = frame;
            for (java.awt.event.WindowListener l : old.getWindowListeners()) old.removeWindowListener(l);
            old.dispose();
            s.quit();
            open(n);
        });
        frame.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) { s.quit(); System.exit(0); }
        });
    }
}
