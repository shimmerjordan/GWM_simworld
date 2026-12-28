package com.cockpitlab.core;

import com.cockpitlab.core.cap.Capture;
import com.cockpitlab.core.cap.Tape;
import com.cockpitlab.core.gfx.Gfx;
import com.cockpitlab.core.guard.Guard;

import java.io.Closeable;
import java.io.File;
import java.util.List;
import java.util.Map;

/** 核心对外部环境的全部要求。车机 APK 和电脑仿真器各实现一份，其余代码完全相同。 */
public interface Platform extends Guard.Clock {
    final class Screen {
        public final int id, w, h, dpi;
        public final String name;
        public final boolean main;
        /** 系统标明可以给普通应用投放内容 */
        public final boolean presentation;

        public Screen(int id, String name, int w, int h, int dpi, boolean main, boolean presentation) {
            this.id = id;
            this.name = name;
            this.w = w;
            this.h = h;
            this.dpi = dpi;
            this.main = main;
            this.presentation = presentation;
        }

        /** 用来认出“还是上次那块屏”。编号、名称、尺寸任何一个变了都要重新试投 */
        public String sign() { return id + "|" + name + "|" + w + "x" + h; }
    }

    interface Draw { void draw(Gfx g, int w, int h); }

    interface TextBack { void text(String s); }

    /** 应用私有目录：设置、日志、主题 */
    File dir();
    /** 手机传来的文件 */
    File inbox();
    /** 车机公共下载目录，没有权限时为 null */
    File shared();

    List<Screen> screens();

    /** 投之前还缺什么（例如悬浮窗权限）。不缺返回 null；缺的话返回给用户看的话，并尽量打开对应的设置页 */
    String missing(Screen s, boolean overlay);
    /** 在界面线程上创建窗口，失败必须抛异常 */
    void open(String out, Screen s, boolean overlay) throws Exception;
    void close(String out);
    /** 画面送不到屏幕上时，返回给用户看的原因；正常返回 null */
    String trouble(String out);

    void runUi(Runnable r);

    /** 离屏画一张图并编码。jpeg 为 false 时用 PNG */
    byte[] render(int w, int h, boolean jpeg, Draw d) throws Exception;

    /** 诊断报告里的环境信息，不含车架号、位置、序列号 */
    Map<String, Object> facts();

    /** 打开系统安装界面，最后一步由人在车机屏幕上确认。返回给用户看的话 */
    String install(File apk) throws Exception;

    void askText(String title, String initial, TextBack back);

    /** 连接或断开车辆接口。真车上是只读的标准 Car API，仿真器里是虚拟车 */
    void carLink(boolean on);

    // ---- 采集，全部只读

    /** 车外 QNX 的地址，“主机:端口” */
    String qnx();
    /** 本机 ADB 的端口 */
    int adbPort();
    /** 把平台这边能读的参数一项一项交给 shelf。在后台线程上调用，可以慢 */
    void collect(Capture.Shelf shelf) throws Exception;
    /** 采集期间盯着会变的东西，变了就往 tape 上记。关掉返回值就停 */
    Closeable watch(Tape tape) throws Exception;
    /** 补采清单里的一行。s 为 null 时只回答认不认识 */
    boolean extra(String line, Capture.Sheet s) throws Exception;

    /** 界面卡死时的最后手段：退出自己，让原车画面回来 */
    void panic(String why);

    String version();
}
