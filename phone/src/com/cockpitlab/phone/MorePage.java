package com.cockpitlab.phone;

import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.cockpitlab.core.json.Json;

/** “更多”：采集、车机记录、使用说明、上报日志、交流群、支持作者、致谢，和两个应用的版本。没连车机也能打开。 */
final class MorePage extends Page {
    private LinearLayout car;
    private View theirs;
    private TextView capture;

    MorePage(MainActivity a) { super(a); }

    @Override String title() { return "更多"; }
    @Override boolean needsCar() { return false; }

    /** 点了打开另一页的一行，返回名字下面的小字 */
    private TextView row(LinearLayout to, String name, String about, final View.OnClickListener go) {
        LinearLayout r = Kit.row(a), t = Kit.col(a);
        r.setMinimumHeight(Kit.dp(64));
        r.setBackground(Kit.press(Kit.BG, 0));
        t.addView(Kit.text(a, name, 17, Kit.INK, true));
        TextView s = Kit.text(a, about, 13, Kit.SUB, false);
        t.addView(s);
        r.addView(t, Kit.share(0));
        r.addView(Kit.text(a, "›", 24, Kit.OFF, false), Kit.at(Kit.WRAP, Kit.WRAP, 0, 12, 0, 4, 4));
        r.setOnClickListener(go);
        to.addView(r, Kit.wide(0));
        to.addView(Kit.line(a));
        return s;
    }

    @Override View build() {
        ScrollView s = new ScrollView(a);
        LinearLayout p = Kit.page(s);
        car = Kit.col(a);
        capture = row(car, "采集", "", v -> a.push(a.capture));
        row(car, "车机记录", "车机应用做过什么、哪里出过错", v -> a.push(a.log));
        p.addView(car, Kit.wide(0));
        row(p, "使用说明", "每样功能怎么用", v -> a.push(new InfoPage(a, "guide", "使用说明")));
        row(p, "上报日志", "哪里不对，发给作者", v -> a.push(new ReportPage(a)));
        row(p, "交流群", "进群交流、反馈", v -> a.push(new InfoPage(a, "group", "交流群")));
        row(p, "支持作者", "自愿打赏", v -> a.push(new InfoPage(a, "thanks", "支持作者")));
        row(p, "致谢", "用到的和参考过的项目", v -> a.push(new InfoPage(a, "works", "致谢")));
        row(p, "免费说明", "免费开源，不许拿去卖", v -> a.push(new InfoPage(a, "free", "免费说明")));
        p.addView(Kit.title(a, "版本"), Kit.wide(28));
        p.addView(theirs = a.board.line(App.of(a).updates.car, "车机　座舱工坊"), Kit.wide(8));
        p.addView(a.board.line(App.of(a).updates.me, "手机　座舱助手"), Kit.wide(8));
        return s;
    }

    @Override void update() {
        boolean on = link.mode == Link.ON || link.mode == Link.LOST;
        Kit.show(car, on);
        Kit.show(theirs, on);
        Kit.set(capture, Json.str(link.state, "capture", "idle").equals("idle") ? "照提示一步步录实车数据" : "正在采集，点开看");
    }
}
