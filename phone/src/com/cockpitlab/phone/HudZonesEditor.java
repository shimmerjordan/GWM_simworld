package com.cockpitlab.phone;

import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.theme.HudZones;
import com.cockpitlab.core.theme.HudZones.Zone;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 手机端 HUD（480×240）手绘区域与显示内容配置器。
 * 支持空白处拖框新建、点选拖动移位、四角缩放、切换 12 种显示内容，并通过 /api/do web 与车机实时双向同步。
 */
final class HudZonesEditor {
    private final MainActivity a;
    private final Link link;
    final LinearLayout root;
    private final TextView toggleBtn, tipText, whatTitle;
    private final LinearLayout body, zoneChips, itemGrid;
    private final TextView addBtn, delBtn;
    private final Pad pad;

    private List<Zone> zones = HudZones.parse(HudZones.DEFAULT);
    private boolean custom;
    private int sel;
    private boolean addArmed, dragging;
    private String drawnKey = "";
    private String wishZones;
    private Boolean wishCustom;
    private long holdUntil, lastPush;

    HudZonesEditor(MainActivity a, Link link) {
        this.a = a;
        this.link = link;
        root = Kit.col(a);

        LinearLayout head = Kit.row(a);
        head.addView(Kit.title(a, "HUD 区域手绘与配置"), Kit.share(0));
        toggleBtn = chip("", false);
        toggleBtn.setOnClickListener(v -> {
            custom = !custom;
            addArmed = false;
            push(custom, HudZones.format(zones), true);
            refreshUi(true);
        });
        head.addView(toggleBtn);
        root.addView(head, Kit.wide(24));

        tipText = Kit.text(a, "", 13, Kit.SUB, false);
        root.addView(tipText, Kit.wide(4));

        body = Kit.col(a);
        pad = new Pad();
        body.addView(pad, Kit.wide(10));

        LinearLayout tools = Kit.row(a);
        addBtn = smallBtn("+ 画新区域", v -> {
            if (zones.size() >= HudZones.MAX_ZONES) { link.toast("最多可画 8 个区域"); return; }
            addArmed = !addArmed;
            refreshUi(true);
        });
        delBtn = smallBtn("删除", v -> {
            if (sel >= 0 && sel < zones.size()) {
                zones.remove(sel);
                sel = Math.max(0, Math.min(sel, zones.size() - 1));
                addArmed = false;
                commit();
            }
        });
        TextView resetBtn = smallBtn("避让预设", v -> {
            zones = HudZones.parse(HudZones.DEFAULT);
            sel = 0;
            addArmed = false;
            commit();
        });
        TextView clearBtn = smallBtn("清空", v -> {
            zones = new ArrayList<Zone>();
            sel = 0;
            addArmed = true;
            commit();
        });
        tools.addView(addBtn, Kit.share(0));
        tools.addView(delBtn, Kit.share(6));
        tools.addView(resetBtn, Kit.share(6));
        tools.addView(clearBtn, Kit.share(6));
        body.addView(tools, Kit.wide(8));

        HorizontalScrollView zsScroll = new HorizontalScrollView(a);
        zsScroll.setHorizontalScrollBarEnabled(false);
        zoneChips = Kit.row(a);
        zsScroll.addView(zoneChips);
        body.addView(zsScroll, Kit.wide(8));

        whatTitle = Kit.text(a, "", 14, Kit.SUB, true);
        body.addView(whatTitle, Kit.wide(12));

        itemGrid = Kit.col(a);
        body.addView(itemGrid, Kit.wide(6));

        root.addView(body, Kit.wide(0));
        refreshUi(true);
    }

    void update(Map<String, Object> web) {
        if (dragging) return;
        long now = SystemClock.uptimeMillis();
        boolean remoteCustom = Json.bool(web, "hudCustom", false);
        String remoteRaw = web.containsKey("hudZones") ? Json.str(web, "hudZones", HudZones.DEFAULT) : HudZones.DEFAULT;
        String cleanRemote = HudZones.clean(remoteRaw);
        if (cleanRemote == null) cleanRemote = HudZones.DEFAULT;

        if (now < holdUntil) {
            boolean matchC = wishCustom == null || wishCustom.booleanValue() == remoteCustom;
            boolean matchZ = wishZones == null || wishZones.equals(cleanRemote);
            if (matchC && matchZ) { wishCustom = null; wishZones = null; holdUntil = 0; }
            else return;
        }
        custom = remoteCustom;
        zones = HudZones.parse(cleanRemote);
        if (sel >= zones.size()) sel = Math.max(0, zones.size() - 1);
        refreshUi(false);
    }

    private void commit() {
        custom = true;
        push(true, HudZones.format(zones), true);
        refreshUi(true);
    }

    private void push(boolean on, String raw, boolean force) {
        long now = SystemClock.uptimeMillis();
        wishCustom = Boolean.valueOf(on);
        wishZones = raw;
        holdUntil = now + 2600;
        if (!force && now - lastPush < 100) return;
        lastPush = now;
        link.act(e -> { wishCustom = null; wishZones = null; holdUntil = 0; link.toast(Link.say(e)); a.changed(); },
                "act", "web", "set", Json.map("hudCustom", Boolean.valueOf(on), "hudZones", raw));
    }

    private void refreshUi(boolean force) {
        String raw = HudZones.format(zones);
        String key = custom + "|" + addArmed + "|" + sel + "|" + raw;
        if (!force && key.equals(drawnKey)) return;
        drawnKey = key;

        Kit.set(toggleBtn, custom ? "已启用手绘区域" : "开启手绘区域");
        Kit.chip(toggleBtn, custom);
        Kit.set(tipText, !custom ? "与车机实时同步：开启后可在 480×240 画布上自由画框并指定每块区域显示内容。"
                : addArmed ? "请在下方画布按住拖动，画出一个新区域…"
                : "空白处拖动新建；点选区域后拖动移位，拉四角调大小（与车机实时同步）。");
        Kit.show(body, custom);
        if (!custom) return;

        Kit.chip(addBtn, addArmed);
        addBtn.setEnabled(zones.size() < HudZones.MAX_ZONES);
        Zone cur = sel >= 0 && sel < zones.size() ? zones.get(sel) : null;
        delBtn.setEnabled(cur != null);
        delBtn.setAlpha(cur != null ? 1f : 0.4f);

        zoneChips.removeAllViews();
        for (int i = 0; i < zones.size(); i++) {
            final int idx = i;
            Zone z = zones.get(i);
            TextView c = chip((i + 1) + " · " + HudZones.label(z.what), i == sel);
            c.setOnClickListener(v -> {
                sel = idx;
                addArmed = false;
                refreshUi(true);
            });
            zoneChips.addView(c, Kit.at(Kit.WRAP, Kit.WRAP, 0, i == 0 ? 0 : 6, 0, 0, 0));
        }

        Kit.show(whatTitle, cur != null);
        Kit.show(itemGrid, cur != null);
        if (cur != null) {
            Kit.set(whatTitle, "区域 " + (sel + 1) + " 显示什么（" + cur.x + "," + cur.y + "  " + cur.w + "×" + cur.h + "）");
            itemGrid.removeAllViews();
            LinearLayout row = null;
            for (int i = 0; i < HudZones.ITEMS.length; i += 2) {
                if ((i / 2) % 3 == 0) {
                    row = Kit.row(a);
                    itemGrid.addView(row, Kit.wide(i == 0 ? 0 : 6));
                }
                final String id = HudZones.ITEMS[i], nm = HudZones.ITEMS[i + 1];
                TextView b = chip(nm, id.equals(cur.what));
                b.setOnClickListener(v -> {
                    if (sel >= 0 && sel < zones.size()) {
                        zones.get(sel).what = id;
                        addArmed = false;
                        commit();
                    }
                });
                row.addView(b, Kit.share((i / 2) % 3 == 0 ? 0 : 6));
            }
        }
        pad.invalidate();
    }

    private TextView chip(String text, boolean on) {
        TextView t = Kit.text(a, text, 14, Kit.SUB, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Kit.dp(40));
        t.setPadding(Kit.dp(12), Kit.dp(4), Kit.dp(12), Kit.dp(4));
        Kit.chip(t, on);
        return t;
    }

    private TextView smallBtn(String text, View.OnClickListener go) {
        TextView t = chip(text, false);
        t.setOnClickListener(go);
        return t;
    }

    /** 480×240 等比例交互画布 */
    private final class Pad extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();

        private static final int NONE = 0, MOVE = 1, NEW = 2, NW = 3, NE = 4, SW = 5, SE = 6;
        private int mode = NONE;
        private float ox, oy;
        private int bx, by, bw, bh;
        private int dx, dy, dw, dh;

        Pad() {
            super(a);
            line.setStyle(Paint.Style.STROKE);
            dash.setStyle(Paint.Style.STROKE);
            dash.setPathEffect(new DashPathEffect(new float[]{10f, 8f}, 0));
            txt.setTextAlign(Paint.Align.CENTER);
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            setMeasuredDimension(w, Math.max(1, w / 2));
        }

        private float scale() { return getWidth() > 0 ? getWidth() / (float) HudZones.W : 1f; }
        private int snap(float v) { return Math.round(v / 2f) * 2; }

        @Override protected void onDraw(Canvas c) {
            float k = scale();
            c.save();
            c.scale(k, k);

            fill.setColor(0xFF090D12);
            c.drawRect(0, 0, HudZones.W, HudZones.H, fill);

            line.setStrokeWidth(1f);
            line.setColor(0x14FFFFFF);
            for (int x = 40; x < HudZones.W; x += 40) c.drawLine(x, 0, x, HudZones.H, line);
            for (int y = 40; y < HudZones.H; y += 40) c.drawLine(0, y, HudZones.W, y, line);

            dash.setStrokeWidth(1.2f);
            dash.setColor(0x38FFFFFF);
            c.drawRect(25, 2, 441, 228, dash);

            // 原厂 HUD 固定占位参考框
            drawOem(c, 120, 89, 100, 48, "原厂车速");
            drawOem(c, 152, 143, 39, 42, "限速");
            drawOem(c, 225, 33, 132, 101, "原厂车道");

            for (int i = 0; i < zones.size(); i++) {
                Zone z = zones.get(i);
                boolean on = i == sel;
                fill.setColor(on ? 0x3DFF8B2B : 0x265BC0FF);
                c.drawRect(z.x, z.y, z.x + z.w, z.y + z.h, fill);
                line.setStrokeWidth(on ? 2.2f : 1.4f);
                line.setColor(on ? Kit.LIVE : 0xFF5BC0FF);
                c.drawRect(z.x, z.y, z.x + z.w, z.y + z.h, line);

                c.save();
                c.clipRect(z.x + 2, z.y + 2, z.x + z.w - 2, z.y + z.h - 2);
                txt.setColor(on ? 0xFFFFFFFF : 0xFFD6EEFF);
                txt.setTextSize(12f);
                txt.setFakeBoldText(true);
                float cy = z.y + z.h / 2f + 4f - (on && z.h >= 34 ? 6f : 0f);
                c.drawText((i + 1) + "·" + HudZones.label(z.what), z.x + z.w / 2f, cy, txt);
                if (on && z.h >= 34) {
                    txt.setTextSize(10f);
                    txt.setFakeBoldText(false);
                    txt.setColor(0xCCFFFFFF);
                    c.drawText(z.w + "×" + z.h, z.x + z.w / 2f, cy + 13f, txt);
                }
                c.restore();

                if (on) {
                    fill.setColor(Kit.LIVE);
                    drawHandle(c, z.x, z.y);
                    drawHandle(c, z.x + z.w, z.y);
                    drawHandle(c, z.x, z.y + z.h);
                    drawHandle(c, z.x + z.w, z.y + z.h);
                }
            }

            if (mode == NEW && dw >= 8 && dh >= 8) {
                fill.setColor(0x386CCB92);
                c.drawRect(dx, dy, dx + dw, dy + dh, fill);
                dash.setColor(Kit.GOOD);
                dash.setStrokeWidth(2f);
                c.drawRect(dx, dy, dx + dw, dy + dh, dash);
                txt.setColor(0xFFEAFFF2);
                txt.setTextSize(11f);
                txt.setFakeBoldText(true);
                c.drawText(dw + "×" + dh, dx + dw / 2f, dy + dh / 2f + 4f, txt);
            }
            c.restore();
        }

        private void drawOem(Canvas c, int x, int y, int w, int h, String label) {
            fill.setColor(0x16FF5A48);
            c.drawRect(x, y, x + w, y + h, fill);
            dash.setColor(0x6BFF6A58);
            dash.setStrokeWidth(1.1f);
            c.drawRect(x, y, x + w, y + h, dash);
            txt.setColor(0x9EFFA094);
            txt.setTextSize(10.5f);
            txt.setFakeBoldText(false);
            c.drawText(label, x + w / 2f, y + h / 2f + 4f, txt);
        }

        private void drawHandle(Canvas c, float x, float y) {
            r.set(x - 5f, y - 5f, x + 5f, y + 5f);
            c.drawRect(r, fill);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float k = scale();
            float lx = Math.max(0f, Math.min(HudZones.W, e.getX() / k));
            float ly = Math.max(0f, Math.min(HudZones.H, e.getY() / k));
            int act = e.getActionMasked();

            if (act == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                dragging = true;
                ox = lx;
                oy = ly;
                if (!addArmed && sel >= 0 && sel < zones.size()) {
                    Zone z = zones.get(sel);
                    int hitCorner = corner(z, lx, ly);
                    if (hitCorner != NONE) {
                        mode = hitCorner;
                        bx = z.x; by = z.y; bw = z.w; bh = z.h;
                        return true;
                    }
                }
                if (!addArmed) {
                    for (int i = zones.size() - 1; i >= 0; i--) {
                        Zone z = zones.get(i);
                        if (lx >= z.x && lx <= z.x + z.w && ly >= z.y && ly <= z.y + z.h) {
                            sel = i;
                            mode = MOVE;
                            bx = z.x; by = z.y; bw = z.w; bh = z.h;
                            invalidate();
                            return true;
                        }
                    }
                }
                if (zones.size() >= HudZones.MAX_ZONES) {
                    dragging = false;
                    addArmed = false;
                    link.toast("最多可画 8 个区域");
                    refreshUi(true);
                    return false;
                }
                mode = NEW;
                dx = snap(lx); dy = snap(ly); dw = 0; dh = 0;
                invalidate();
                return true;
            }

            if (act == MotionEvent.ACTION_MOVE && mode != NONE) {
                if (mode == NEW) {
                    int x0 = Math.min(snap(ox), snap(lx)), y0 = Math.min(snap(oy), snap(ly));
                    int x1 = Math.max(snap(ox), snap(lx)), y1 = Math.max(snap(oy), snap(ly));
                    dx = x0; dy = y0; dw = x1 - x0; dh = y1 - y0;
                    invalidate();
                    return true;
                }
                if (sel >= 0 && sel < zones.size()) {
                    Zone z = zones.get(sel);
                    int ddx = snap(lx - ox), ddy = snap(ly - oy);
                    if (mode == MOVE) {
                        z.setBounds(bx + ddx, by + ddy, bw, bh);
                    } else {
                        int x0 = bx, y0 = by, x1 = bx + bw, y1 = by + bh;
                        if (mode == NW || mode == SW) x0 = Math.max(0, Math.min(x1 - HudZones.MIN_W, bx + ddx));
                        if (mode == NE || mode == SE) x1 = Math.min(HudZones.W, Math.max(x0 + HudZones.MIN_W, bx + bw + ddx));
                        if (mode == NW || mode == NE) y0 = Math.max(0, Math.min(y1 - HudZones.MIN_H, by + ddy));
                        if (mode == SW || mode == SE) y1 = Math.min(HudZones.H, Math.max(y0 + HudZones.MIN_H, by + bh + ddy));
                        z.setBounds(x0, y0, x1 - x0, y1 - y0);
                    }
                    Kit.set(whatTitle, "区域 " + (sel + 1) + " 显示什么（" + z.x + "," + z.y + "  " + z.w + "×" + z.h + "）");
                    invalidate();
                    push(true, HudZones.format(zones), false);
                }
                return true;
            }

            if (act == MotionEvent.ACTION_UP || act == MotionEvent.ACTION_CANCEL) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                int was = mode;
                mode = NONE;
                dragging = false;
                if (was == NEW) {
                    addArmed = false;
                    if (act == MotionEvent.ACTION_UP && dw >= HudZones.MIN_W && dh >= HudZones.MIN_H && zones.size() < HudZones.MAX_ZONES) {
                        Set<String> used = new HashSet<String>();
                        for (Zone z : zones) used.add(z.what);
                        String pick = "gear";
                        for (int i = 0; i < HudZones.ITEMS.length; i += 2) {
                            if (!used.contains(HudZones.ITEMS[i])) { pick = HudZones.ITEMS[i]; break; }
                        }
                        zones.add(new Zone(pick, dx, dy, dw, dh));
                        sel = zones.size() - 1;
                        commit();
                        return true;
                    }
                    refreshUi(true);
                    return true;
                }
                if (was != NONE) commit();
                return true;
            }
            return super.onTouchEvent(e);
        }

        private int corner(Zone z, float lx, float ly) {
            float r = 20f;
            if (Math.abs(lx - z.x) <= r && Math.abs(ly - z.y) <= r) return NW;
            if (Math.abs(lx - (z.x + z.w)) <= r && Math.abs(ly - z.y) <= r) return NE;
            if (Math.abs(lx - z.x) <= r && Math.abs(ly - (z.y + z.h)) <= r) return SW;
            if (Math.abs(lx - (z.x + z.w)) <= r && Math.abs(ly - (z.y + z.h)) <= r) return SE;
            return NONE;
        }
    }
}
