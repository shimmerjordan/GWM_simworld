package com.cockpitlab.phone;

import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import com.cockpitlab.core.json.Json;

import java.util.LinkedHashMap;
import java.util.Map;

/** 车机现在读到的数据，以及切到演示数据。 */
final class DataPage extends Page {
    private static final String[][] SCENES = {{"city", "城市"}, {"highway", "高速"}, {"trail", "越野"}, {"manual", "手动"}};
    private TextView real, demo, speed;
    private LinearLayout scenes, manual, sources, signals;
    private final Map<String, TextView> sceneBtn = new LinkedHashMap<>(), gearBtn = new LinkedHashMap<>();
    private final Map<String, TextView[]> src = new LinkedHashMap<>(), sig = new LinkedHashMap<>();
    private SeekBar bar;
    private boolean drag;
    private long sentAt;

    DataPage(MainActivity a) { super(a); }

    private TextView pickBtn(String s, View.OnClickListener go) {
        TextView t = Kit.text(a, s, 16, Kit.INK, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Kit.dp(48));
        t.setOnClickListener(go);
        Kit.chip(t, false);
        return t;
    }

    @Override View build() {
        ScrollView s = new ScrollView(a);
        LinearLayout p = Kit.page(s);
        LinearLayout r = Kit.row(a);
        real = pickBtn("实车数据", v -> link.act(null, "act", "demo", "on", false));
        demo = pickBtn("演示数据", v -> link.act(null, "act", "demo", "on", true));
        r.addView(real, Kit.share(0));
        r.addView(demo, Kit.share(8));
        p.addView(r, Kit.wide(8));

        scenes = Kit.row(a);
        for (final String[] x : SCENES) {
            TextView t = pickBtn(x[1], v -> link.act(null, "act", "scene", "id", x[0]));
            sceneBtn.put(x[0], t);
            scenes.addView(t, Kit.share(sceneBtn.size() == 1 ? 0 : 8));
        }
        p.addView(scenes, Kit.wide(8));

        manual = Kit.col(a);
        LinearLayout h = Kit.row(a);
        h.addView(Kit.text(a, "车速", 15, Kit.SUB, false), Kit.share(0));
        speed = Kit.text(a, "0 km/h", 18, Kit.INK, true);
        speed.setTypeface(Kit.digits);
        h.addView(speed);
        manual.addView(h, Kit.wide(12));
        bar = new SeekBar(a);
        bar.setMax(220);
        bar.setContentDescription("演示车速");
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int v, boolean user) {
                speed.setText(v + " km/h");
                // 拖动时最多每 0.15 秒发一次，松手再补最后一次
                if (user && System.nanoTime() - sentAt > 150000000L) send(v);
            }
            @Override public void onStartTrackingTouch(SeekBar b) { drag = true; }
            @Override public void onStopTrackingTouch(SeekBar b) { drag = false; send(b.getProgress()); }
        });
        manual.addView(bar, Kit.at(Kit.FULL, 44, 0, 0, 0, 0, 0));
        LinearLayout g = Kit.row(a);
        for (final String x : new String[]{"P", "R", "N", "D"}) {
            TextView t = pickBtn(x, v -> link.act(null, "act", "sig", "key", "gear", "v", x));
            t.setTypeface(Kit.digits);
            gearBtn.put(x, t);
            g.addView(t, Kit.share(gearBtn.size() == 1 ? 0 : 8));
        }
        manual.addView(g, Kit.wide(6));
        p.addView(manual);

        p.addView(Kit.title(a, "信号"), Kit.wide(26));
        signals = Kit.col(a);
        p.addView(signals, Kit.wide(4));
        p.addView(Kit.title(a, "数据来源"), Kit.wide(26));
        sources = Kit.col(a);
        p.addView(sources, Kit.wide(4));
        return s;
    }

    private void send(int v) {
        sentAt = System.nanoTime();
        link.act(null, "act", "sig", "key", "speed", "v", v);
    }

    @Override void update() {
        boolean d = Json.bool(link.state, "demo", false);
        String sc = Json.str(link.state, "scene", "");
        Kit.chip(real, !d);
        Kit.chip(demo, d);
        Kit.show(scenes, d);
        Kit.show(manual, d && sc.equals("manual"));
        for (Map.Entry<String, TextView> e : sceneBtn.entrySet()) Kit.chip(e.getValue(), e.getKey().equals(sc));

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
            if (k.length() == 0) signals.addView(Kit.text(a, "还没有读到任何数据。要看车速和挡位，先在车机“数据”页连接车辆接口。", 15, Kit.SUB, false), Kit.wide(8));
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
            // 刚发出去的值车机还没回报，先别把滑块拽回来
            if (Json.str(m, "key", "").equals("speed") && !drag && System.nanoTime() - sentAt > 1500000000L) bar.setProgress((int) Math.round(Json.num(m, "v", 0)));
            if (Json.str(m, "key", "").equals("gear")) for (Map.Entry<String, TextView> e : gearBtn.entrySet()) Kit.chip(e.getValue(), e.getKey().equals(s));
        }
    }

    private static String plain(double d) { return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(Math.round(d * 10) / 10.0); }
}
