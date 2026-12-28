package com.cockpitlab.core.cap;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 停车采集时照着做的动作。每一步只变一样东西，这样日志里跟着变的就是它。
 * 全程 P 挡，或者踩住刹车；没有一步需要车动。
 */
public final class Steps {
    private Steps() { }

    public static final class Step {
        /** 分析时认它，改文案不改它 */
        public final String id;
        public final String group, text, hint;
        /** 大于 0 表示不用按，到时间自己往下走 */
        public final int auto;
        Step(String id, String group, String text, String hint, int auto) { this.id = id; this.group = group; this.text = text; this.hint = hint; this.auto = auto; }
    }

    private static final String FOOT = "刹车一直踩住，前后不要站人";
    private static final String MODE = "切完等两秒再按。车不让切就跳过";

    private static final String[][] ALL = {
            {"still.a", "静止", "先别动任何东西", "P 挡，手刹拉好，门关好，安全带系上", "8"},

            {"brake.on", "刹车和挡位", "踩住刹车，别松", FOOT},
            {"gear.r", "刹车和挡位", "踩着刹车，挂 R", FOOT},
            {"gear.n", "刹车和挡位", "踩着刹车，挂 N", FOOT},
            {"gear.d", "刹车和挡位", "踩着刹车，挂 D", FOOT},
            {"gear.p", "刹车和挡位", "踩着刹车，挂回 P", FOOT},
            {"brake.off", "刹车和挡位", "确认是 P 挡，松开刹车", "手刹也要拉着"},
            {"throttle", "刹车和挡位", "P 挡，轻点一下油门", "看仪表上的转速或功率有没有动"},

            {"belt.off", "安全带和车门", "解开主驾安全带", ""},
            {"belt.on", "安全带和车门", "系上主驾安全带", ""},
            {"door.open", "安全带和车门", "打开主驾车门", "先看一眼后面有没有车"},
            {"door.close", "安全带和车门", "关上主驾车门", ""},

            {"turn.left", "灯光", "打左转灯", "让它闪几下再按"},
            {"turn.right", "灯光", "打右转灯", "让它闪几下再按"},
            {"turn.off", "灯光", "关掉转向灯", ""},
            {"hazard.on", "灯光", "打开双闪", ""},
            {"hazard.off", "灯光", "关掉双闪", ""},
            {"lamp.low", "灯光", "打开近光灯", ""},
            {"lamp.high", "灯光", "打开远光灯", "前面没有人和车再开"},
            {"lamp.auto", "灯光", "灯光恢复成平时的样子", "一般是自动"},

            {"power.ev", "动力和驾驶模式", "切到纯电", MODE},
            {"power.hev", "动力和驾驶模式", "切到混动", MODE},
            {"power.smart", "动力和驾驶模式", "切到智慧，或者平时用的那个", MODE},
            {"drive.next", "动力和驾驶模式", "换一个驾驶模式", "比如标准换成运动"},
            {"drive.back", "动力和驾驶模式", "换回原来的驾驶模式", ""},

            {"hud.off", "HUD", "关掉 HUD", "在车机设置里。本来就关着的话跳过这一组"},
            {"hud.on", "HUD", "打开 HUD", ""},
            {"hud.height", "HUD", "把 HUD 调高一点，再调回来", ""},
            {"hud.light", "HUD", "把 HUD 调亮一点，再调回来", ""},

            {"cluster.page", "仪表", "用方向盘按键把仪表的每一页都翻一遍", "慢一点，每页停两秒"},
            {"cluster.theme", "仪表", "换一个仪表主题", "没有这个设置就跳过"},
            {"cluster.back", "仪表", "换回原来的仪表主题", ""},

            {"nav.on", "导航和音乐", "随便开始一个导航", "等仪表或 HUD 上出现箭头再按"},
            {"nav.off", "导航和音乐", "结束导航", ""},
            {"music.on", "导航和音乐", "放一首歌", ""},
            {"music.off", "导航和音乐", "暂停", ""},

            {"still.b", "静止", "好了，别动，等它录完", "", "5"},
    };

    private static final List<Step> PARK;

    static {
        List<Step> a = new ArrayList<Step>();
        for (String[] s : ALL) a.add(new Step(s[0], s[1], s[2], s[3], s.length > 4 ? Integer.parseInt(s[4]) : 0));
        PARK = Collections.unmodifiableList(a);
    }

    public static List<Step> park() { return PARK; }
}
