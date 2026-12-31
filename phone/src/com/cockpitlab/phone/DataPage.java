package com.cockpitlab.phone;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.cockpitlab.core.json.Json;

import java.util.LinkedHashMap;
import java.util.Map;

/** 车机现在读到了哪些数据，从哪里来的。 */
final class DataPage extends Page {
    private LinearLayout sources, signals;
    private final Map<String, TextView[]> src = new LinkedHashMap<>(), sig = new LinkedHashMap<>();

    DataPage(MainActivity a) { super(a); }

    @Override String title() { return "信号"; }

    @Override View build() {
        ScrollView s = new ScrollView(a);
        LinearLayout p = Kit.page(s);
        p.addView(Kit.title(a, "数据来源"), Kit.wide(8));
        sources = Kit.col(a);
        p.addView(sources, Kit.wide(4));
        p.addView(Kit.title(a, "读到的值"), Kit.wide(26));
        signals = Kit.col(a);
        p.addView(signals, Kit.wide(4));
        return s;
    }

    @Override void update() {
        for (Map.Entry<String, Object> e : Json.obj(link.state.get("sources")).entrySet()) {
            TextView[] t = src.get(e.getKey());
            if (t == null) {
                t = new TextView[]{Kit.text(a, "", 14, Kit.SUB, false)};
                src.put(e.getKey(), t);
                sources.addView(Kit.text(a, e.getKey(), 16, Kit.INK, true), Kit.wide(12));
                sources.addView(t[0], Kit.wide(2));
            }
            Kit.set(t[0], String.valueOf(e.getValue()));
        }

        // 切换实车和演示时信号会换一批，整个重建最简单
        StringBuilder k = new StringBuilder();
        for (Object o : link.list("signals")) k.append(Json.str(Json.obj(o), "key", "")).append(',');
        if (!k.toString().equals(signals.getTag())) {
            signals.setTag(k.toString());
            signals.removeAllViews();
            sig.clear();
            if (k.length() == 0) signals.addView(Kit.text(a, "还没有读到数据", 15, Kit.SUB, false), Kit.wide(8));
            for (Object o : link.list("signals")) {
                Map<String, Object> m = Json.obj(o);
                LinearLayout r = Kit.row(a);
                r.setMinimumHeight(Kit.dp(46));
                TextView v = Kit.text(a, "", 17, Kit.INK, true), at = Kit.text(a, "", 13, Kit.SUB, false);
                at.setGravity(Gravity.END);
                r.addView(Kit.text(a, Json.str(m, "name", ""), 15, Kit.SUB, false), Kit.at(84, Kit.WRAP, 0, 0, 0, 0, 0));
                r.addView(Kit.oneLine(v), Kit.share(0));
                r.addView(at, Kit.at(Kit.WRAP, Kit.WRAP, 0, 8, 0, 0, 0));
                signals.addView(r, Kit.wide(0));
                signals.addView(Kit.line(a));
                sig.put(Json.str(m, "key", ""), new TextView[]{v, at});
            }
        }
        for (Object o : link.list("signals")) {
            Map<String, Object> m = Json.obj(o);
            TextView[] t = sig.get(Json.str(m, "key", ""));
            if (t == null) continue;
            boolean f = Json.bool(m, "fresh", false);
            Object v = m.get("v");
            String s = v instanceof Number ? plain(((Number) v).doubleValue()) : String.valueOf(v), u = Json.str(m, "unit", "");
            Kit.set(t[0], u.isEmpty() ? s : s + " " + u);
            t[0].setTextColor(f ? Kit.INK : Kit.OFF);
            Kit.set(t[1], Json.str(m, "src", "") + (f ? "" : "，断了 " + (long) (Json.num(m, "age", 0) / 1000) + " 秒"));
        }
    }

    private static String plain(double d) { return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(Math.round(d * 10) / 10.0); }
}
