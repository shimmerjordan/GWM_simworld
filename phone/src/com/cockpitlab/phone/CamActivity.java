package com.cockpitlab.phone;

import android.app.Activity;
import android.app.AlertDialog;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.cockpitlab.core.cam.Cams;
import com.cockpitlab.core.cam.Eyes;
import com.cockpitlab.core.json.Json;

import java.util.List;
import java.util.Map;

/** 一路摄像头的大图。下面一排换着看、认位置、转正画面，点一下画面收起来。 */
public final class CamActivity extends Activity implements Link.Watcher {
    private Link link;
    private CamView view;
    private LinearLayout bar, names;
    private TextView seat;
    private String cam = "", drawn = "";

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        link = App.of(this).link;
        cam = b != null ? b.getString("cam", "") : getIntent().getStringExtra("cam");
        if (cam == null) cam = "";
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        FrameLayout f = new FrameLayout(this);
        Kit.full(f);
        view = new CamView(this, link, 1280);
        view.setContentDescription("摄像头画面");
        view.setOnClickListener(v -> Kit.show(bar, bar.getVisibility() != View.VISIBLE));
        f.addView(view, new FrameLayout.LayoutParams(Kit.FULL, Kit.FULL));

        bar = Kit.row(this);
        bar.setBackgroundColor(0xB3000000);
        bar.setPadding(Kit.dp(12), Kit.dp(8), Kit.dp(12), Kit.dp(8));
        HorizontalScrollView s = new HorizontalScrollView(this);
        s.setHorizontalScrollBarEnabled(false);
        names = Kit.row(this);
        s.addView(names);
        bar.addView(s, Kit.share(0));
        seat = tool("位置", v -> seat());
        bar.addView(seat);
        bar.addView(tool("转 90°", v -> look("turn", (look().turn + 90) % 360)));
        bar.addView(tool("左右翻", v -> look("flip", !look().flip)));
        bar.addView(tool("关闭", v -> finish()));
        f.addView(bar, new FrameLayout.LayoutParams(Kit.FULL, Kit.WRAP, Gravity.BOTTOM));
        setContentView(f);
    }

    @Override public void onWindowFocusChanged(boolean on) { super.onWindowFocusChanged(on); if (on) Kit.full(getWindow().getDecorView()); }

    private TextView tool(String s, View.OnClickListener go) {
        TextView t = Kit.flat(this, s, go);
        t.setTextColor(Kit.INK);
        return t;
    }

    private Map<String, Object> now() {
        for (Map<String, Object> m : CamPage.cams(link)) if (Json.str(m, "id", "").equals(cam)) return m;
        return Json.map();
    }

    private Eyes.Look look() { return Eyes.Look.of(Json.obj(now().get("look"))); }

    private void look(String k, Object v) { link.act(null, "act", "camLook", "id", cam, "look", Json.map(k, v)); }

    private void seat() {
        String[] w = new String[Cams.NAMES.length + 1];
        int at = w.length - 1;
        for (int i = 0; i < Cams.NAMES.length; i++) {
            w[i] = Cams.NAMES[i];
            if (Json.str(now(), "seat", "").equals(Cams.SEATS[i])) at = i;
        }
        w[w.length - 1] = "都不是";
        new AlertDialog.Builder(this).setTitle("这一路是哪边的？").setSingleChoiceItems(w, at, (d, i) -> {
            d.dismiss();
            link.act(null, "act", "camSeat", "id", cam, "seat", i < Cams.SEATS.length ? Cams.SEATS[i] : "");
        }).setNegativeButton("取消", null).show();
    }

    @Override public void changed() {
        List<Map<String, Object>> l = CamPage.cams(link);
        if (l.isEmpty()) return;
        boolean here = false;
        for (Map<String, Object> m : l) here |= Json.str(m, "id", "").equals(cam);
        if (!here) cam = Json.str(l.get(0), "id", "");
        StringBuilder k = new StringBuilder(cam);
        for (Map<String, Object> m : l) k.append('|').append(Json.str(m, "id", "")).append(Json.str(m, "name", ""));
        if (!k.toString().equals(drawn)) {
            drawn = k.toString();
            names.removeAllViews();
            for (Map<String, Object> m : l) {
                final String id = Json.str(m, "id", "");
                TextView t = Kit.text(this, Json.str(m, "name", ""), 16, Kit.SUB, true);
                t.setGravity(Gravity.CENTER);
                t.setMinHeight(Kit.dp(44));
                t.setPadding(Kit.dp(18), 0, Kit.dp(18), 0);
                Kit.chip(t, id.equals(cam));
                t.setOnClickListener(v -> { cam = id; changed(); });
                names.addView(t, Kit.at(Kit.WRAP, Kit.WRAP, 0, names.getChildCount() == 0 ? 0 : 8, 0, 0, 0));
            }
        }
        view.of(now());
    }

    @Override protected void onStart() {
        super.onStart();
        link.visible(true);
        link.watch(this);
        view.start();
    }

    @Override protected void onStop() {
        super.onStop();
        view.stop();
        link.unwatch(this);
        link.visible(false);
    }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putString("cam", cam); }
}
