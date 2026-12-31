package com.cockpitlab.phone;

import android.app.AlertDialog;
import android.widget.SeekBar;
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
import com.cockpitlab.core.theme.ClusterZones;
import com.cockpitlab.core.theme.HudZones;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 手机端双屏（仪表 1920×720 / HUD 480×240）手绘区域与显示元素配置器。
 * 支持空白处拖框新建、点选拖动移位、四角缩放、切换各类数据与图片/视频轮播元素，并与车机实时双向同步。
 */
final class ZonesEditor {
    private static final class Box {
        String what;
        int x, y, w, h, opacity = 100, feather;
        Box(String what, int x, int y, int w, int h, int opacity, int feather) {
            this(what, x, y, w, h);
            this.opacity = opacity;
            this.feather = feather;
        }
        Box(String what, int x, int y, int w, int h) { this.what = what; this.x = x; this.y = y; this.w = w; this.h = h; }
    }

    private final MainActivity a;
    private final Link link;
    private final boolean isCluster;
    private final int canvasW, canvasH, minW, minH, maxZones, snapStep;
    private final String customKey, zonesKey, defZones, titleStr, resetStr;
    private final String[] items;

    final LinearLayout root;
    private final TextView toggleBtn, tipText, whatTitle;
    private final LinearLayout body, zoneChips, itemGrid;
    private final TextView addBtn, delBtn, frameBtn;
    private final Pad pad;
    private final TextView editBtn;
    private final LinearLayout tools;
    private boolean editing;

    private List<Box> zones;
    private boolean custom, zoneFrame;
    private int sel;
    private boolean addArmed, dragging;
    private String drawnKey = "";
    private String wishZones;
    private Boolean wishCustom;
    private long holdUntil, lastPush;

    static ZonesEditor forCluster(MainActivity a, Link link) { return new ZonesEditor(a, link, true); }
    static ZonesEditor forHud(MainActivity a, Link link) { return new ZonesEditor(a, link, false); }

    private ZonesEditor(MainActivity a, Link link, boolean isCluster) {
        this.a = a;
        this.link = link;
        this.isCluster = isCluster;
        editing = isCluster;
        if (isCluster) {
            canvasW = ClusterZones.W; canvasH = ClusterZones.H;
            minW = ClusterZones.MIN_W; minH = ClusterZones.MIN_H;
            maxZones = ClusterZones.MAX_ZONES; snapStep = 10;
            customKey = "clusterCustom"; zonesKey = "clusterZones";
            defZones = ClusterZones.DEFAULT; items = ClusterZones.ITEMS;
            titleStr = "仪表盘区域手绘与配置"; resetStr = "恢复模板";
        } else {
            canvasW = HudZones.W; canvasH = HudZones.H;
            minW = HudZones.MIN_W; minH = HudZones.MIN_H;
            maxZones = HudZones.MAX_ZONES; snapStep = 2;
            customKey = "hudCustom"; zonesKey = "hudZones";
            defZones = HudZones.DEFAULT; items = HudZones.ITEMS;
            titleStr = "HUD 区域手绘与配置"; resetStr = "恢复模板";
        }
        zones = parseBoxes(defZones);
        root = Kit.col(a);

        LinearLayout head = Kit.row(a);
        head.addView(Kit.title(a, titleStr), Kit.share(0));
        toggleBtn = chip("", false);
        toggleBtn.setOnClickListener(v -> {
            custom = !custom;
            editing = isCluster;
            addArmed = false;
            push(custom, formatBoxes(zones), true);
            refreshUi(true);
        });
        head.addView(toggleBtn);
        root.addView(head, Kit.wide(24));

        tipText = Kit.text(a, "", 13, Kit.SUB, false);
        root.addView(tipText, Kit.wide(4));

        body = Kit.col(a);
        editBtn = smallBtn("编辑区域", v -> {
            editing = !editing;
            addArmed = false;
            refreshUi(true);
        });
        body.addView(editBtn, Kit.wide(8));
        pad = new Pad();
        body.addView(pad, Kit.wide(10));

        tools = Kit.row(a);
        addBtn = smallBtn("+ 画新区域", v -> {
            if (zones.size() >= maxZones) { link.toast("最多可画 " + maxZones + " 个区域"); return; }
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
        TextView resetBtn = smallBtn(resetStr, v -> {
            new AlertDialog.Builder(a).setTitle("恢复默认区域模板？")
                    .setMessage("将替换这块屏的手绘布局，保留已上传的图片和视频。")
                    .setNegativeButton("取消", null).setPositiveButton("恢复", (d, w) -> {
                        if (!editing) return;
                        zones = parseBoxes(defZones);
                        sel = 0;
                        addArmed = false;
                        editing = isCluster;
                        commit();
                    }).show();
        });
        TextView clearBtn = smallBtn("清空", v -> {
            zones = new ArrayList<Box>();
            sel = 0;
            addArmed = true;
            commit();
        });
        frameBtn = smallBtn("边框：无", v -> {
            zoneFrame = !zoneFrame;
            link.act(e -> { link.toast(Link.say(e)); a.changed(); }, "act", "web", "set", Json.map("zoneFrame", Boolean.valueOf(zoneFrame)));
            refreshUi(true);
        });
        tools.addView(addBtn, Kit.share(0));
        tools.addView(delBtn, Kit.share(6));
        tools.addView(frameBtn, Kit.share(6));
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

    private String cleanRaw(String raw) {
        String s = isCluster ? ClusterZones.clean(raw) : HudZones.clean(raw);
        return s == null ? defZones : s;
    }

    private List<Box> parseBoxes(String raw) {
        List<Box> out = new ArrayList<Box>();
        if (isCluster) {
            for (ClusterZones.Zone z : ClusterZones.parse(raw)) out.add(new Box(z.what, z.x, z.y, z.w, z.h, z.opacity, z.feather));
        } else {
            for (HudZones.Zone z : HudZones.parse(raw)) out.add(new Box(z.what, z.x, z.y, z.w, z.h, z.opacity, z.feather));
        }
        return out;
    }

    private String formatBoxes(List<Box> list) {
        if (list == null || list.isEmpty()) return "";
        StringBuilder b = new StringBuilder();
        int n = Math.min(maxZones, list.size());
        for (int i = 0; i < n; i++) {
            Box z = list.get(i);
            if (i > 0) b.append(';');
            b.append(z.what).append(':').append(z.x).append(',').append(z.y).append(',').append(z.w).append(',').append(z.h);
            if (z.opacity != 100 || z.feather != 0) b.append(',').append(z.opacity).append(',').append(z.feather);
        }
        return b.toString();
    }

    private String labelOf(String what) {
        return isCluster ? ClusterZones.label(what) : HudZones.label(what);
    }

    private void clampBox(Box z, int nx, int ny, int nw, int nh) {
        z.w = Math.max(minW, Math.min(canvasW, nw));
        z.h = Math.max(minH, Math.min(canvasH, nh));
        z.x = Math.max(0, Math.min(canvasW - z.w, nx));
        z.y = Math.max(0, Math.min(canvasH - z.h, ny));
    }

    void update(Map<String, Object> web) {
        if (dragging) return;
        long now = SystemClock.uptimeMillis();
        boolean remoteCustom = Json.bool(web, customKey, false);
        String remoteRaw = web.containsKey(zonesKey) ? Json.str(web, zonesKey, defZones) : defZones;
        String cleanRemote = cleanRaw(remoteRaw);

        if (now < holdUntil) {
            boolean matchC = wishCustom == null || wishCustom.booleanValue() == remoteCustom;
            boolean matchZ = wishZones == null || wishZones.equals(cleanRemote);
            if (matchC && matchZ) { wishCustom = null; wishZones = null; holdUntil = 0; }
            else return;
        }
        if (!remoteCustom) editing = isCluster;
        custom = remoteCustom;
        zoneFrame = Json.bool(web, "zoneFrame", false);
        zones = parseBoxes(cleanRemote);
        if (sel >= zones.size()) sel = Math.max(0, zones.size() - 1);
        refreshUi(false);
    }

    private void commit() {
        custom = true;
        push(true, formatBoxes(zones), true);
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
                "act", "web", "set", Json.map(customKey, Boolean.valueOf(on), zonesKey, raw));
    }

    private void refreshUi(boolean force) {
        String raw = formatBoxes(zones);
        String key = editing + "|" + custom + "|" + zoneFrame + "|" + addArmed + "|" + sel + "|" + raw;
        if (!force && key.equals(drawnKey)) return;
        drawnKey = key;

        Kit.set(toggleBtn, custom ? "已启用手绘区域" : "开启手绘区域");
        Kit.chip(toggleBtn, custom);
        Kit.set(tipText, !custom ? "透明叠加、默认无边框、不遮挡原厂元素；开启后可在 " + canvasW + "×" + canvasH + " 画布自由画框并配图片/视频轮播。"
                : !editing ? "当前只读，滑动画布不会改变布局。点编辑区域后可调整或恢复模板。"
                : addArmed ? "请在下方画布按住拖动，画出一个新区域…"
                : "红虚线为原厂元素位；媒体区在最底层，数据组件可叠放其上（与车机实时同步）。");
        Kit.show(body, custom);
        if (!custom) return;

        Kit.show(editBtn, !isCluster);
        Kit.set(editBtn, editing ? "完成编辑，返回只读" : "只读 · 编辑区域");
        Kit.show(tools, editing);
        Kit.show((View) zoneChips.getParent(), editing);
        Kit.chip(addBtn, addArmed);
        addBtn.setEnabled(zones.size() < maxZones);
        Kit.set(frameBtn, zoneFrame ? "边框：开" : "边框：无");
        Kit.chip(frameBtn, zoneFrame);
        Box cur = sel >= 0 && sel < zones.size() ? zones.get(sel) : null;
        delBtn.setEnabled(cur != null);
        delBtn.setAlpha(cur != null ? 1f : 0.4f);

        zoneChips.removeAllViews();
        for (int i = 0; i < zones.size(); i++) {
            final int idx = i;
            Box z = zones.get(i);
            TextView c = chip((i + 1) + " · " + labelOf(z.what), i == sel);
            c.setOnClickListener(v -> {
                sel = idx;
                addArmed = false;
                refreshUi(true);
            });
            zoneChips.addView(c, Kit.at(Kit.WRAP, Kit.WRAP, 0, i == 0 ? 0 : 6, 0, 0, 0));
        }

        Kit.show(whatTitle, editing && cur != null);
        Kit.show(itemGrid, editing && cur != null);
        if (cur != null) {
            Kit.set(whatTitle, "区域 " + (sel + 1) + " 显示什么（" + cur.x + "," + cur.y + "  " + cur.w + "×" + cur.h + "）");
            itemGrid.removeAllViews();
            addSlider("不透明度", cur.opacity, 100, false);
            addSlider("边缘羽化", cur.feather, 50, true);
            LinearLayout row = null;
            for (int i = 0; i < items.length; i += 2) {
                if ((i / 2) % 3 == 0) {
                    row = Kit.row(a);
                    itemGrid.addView(row, Kit.wide(i == 0 ? 0 : 6));
                }
                final String id = items[i], nm = items[i + 1];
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

    void lockHud() {
        if (isCluster || !editing) return;
        editing = dragging = addArmed = false;
        refreshUi(true);
    }

    private void addSlider(String title, int value, int max, boolean fade) {
        LinearLayout row = Kit.row(a);
        TextView caption = Kit.text(a, title + " " + value + "%", 14, Kit.INK, false);
        row.addView(caption, Kit.at(Kit.dp(120), Kit.WRAP, 0, 0, 0, 0, 0));
        SeekBar slider = new SeekBar(a);
        slider.setMax(max);
        slider.setProgress(value);
        slider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) { dragging = true; }
            @Override public void onProgressChanged(SeekBar bar, int v, boolean user) {
                if (!user || !editing || sel < 0 || sel >= zones.size()) return;
                Box cur = zones.get(sel);
                if (fade) cur.feather = v; else cur.opacity = v;
                Kit.set(caption, title + " " + v + "%");
                pad.invalidate();
                if (!dragging) push(true, formatBoxes(zones), true);
            }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                if (editing) commit();
            }
        });
        row.addView(slider, Kit.share(0));
        itemGrid.addView(row, Kit.wide(6));
    }

    private TextView chip(String text, boolean on) {
        TextView t = Kit.text(a, text, 14, Kit.SUB, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(Kit.dp(40));
        t.setPadding(Kit.dp(10), Kit.dp(4), Kit.dp(10), Kit.dp(4));
        Kit.chip(t, on);
        return t;
    }

    private TextView smallBtn(String text, View.OnClickListener go) {
        TextView t = chip(text, false);
        t.setOnClickListener(go);
        return t;
    }

    /** 等比例交互画布：仪表 1920×720（8:3），HUD 480×240（2:1） */
    private final class Pad extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dash = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint txt = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float unit;

        private static final int NONE = 0, MOVE = 1, NEW = 2, NW = 3, NE = 4, SW = 5, SE = 6;
        private int mode = NONE;
        private float ox, oy;
        private int bx, by, bw, bh;
        private int dx, dy, dw, dh;

        Pad() {
            super(a);
            unit = canvasW / 480f;
            line.setStyle(Paint.Style.STROKE);
            dash.setStyle(Paint.Style.STROKE);
            dash.setPathEffect(new DashPathEffect(new float[]{10f * unit, 8f * unit}, 0));
            txt.setTextAlign(Paint.Align.CENTER);
        }

        @Override protected void onMeasure(int wSpec, int hSpec) {
            int w = MeasureSpec.getSize(wSpec);
            setMeasuredDimension(w, Math.max(1, Math.round(w * (canvasH / (float) canvasW))));
        }

        private float scale() { return getWidth() > 0 ? getWidth() / (float) canvasW : 1f; }
        private int snap(float v) { return Math.round(v / snapStep) * snapStep; }

        @Override protected void onDraw(Canvas c) {
            float k = scale();
            c.save();
            c.scale(k, k);

            fill.setColor(0xFF090D12);
            c.drawRect(0, 0, canvasW, canvasH, fill);

            line.setStrokeWidth(1f * unit);
            line.setColor(0x14FFFFFF);
            int gx = isCluster ? 120 : 40, gy = isCluster ? 90 : 40;
            for (int x = gx; x < canvasW; x += gx) c.drawLine(x, 0, x, canvasH, line);
            for (int y = gy; y < canvasH; y += gy) c.drawLine(0, y, canvasW, y, line);

            if (isCluster) {
                dash.setStrokeWidth(1.4f * unit);
                dash.setColor(0x38FFFFFF);
                c.drawRect(612, 128, 1302, 580, dash);
                drawOem(c, 185, 160, 396, 392, "原厂左表", unit);
                drawOem(c, 1335, 160, 392, 392, "原厂右表", unit);
                drawOem(c, 405, 56, 965, 72, "原厂顶灯/挡位", unit);
                drawOem(c, 490, 586, 940, 52, "原厂油电条", unit);
            } else {
                dash.setStrokeWidth(1.2f);
                dash.setColor(0x38FFFFFF);
                c.drawRect(25, 2, 441, 228, dash);
                drawOem(c, 120, 89, 100, 48, "原厂车速", 1f);
                drawOem(c, 152, 143, 39, 42, "限速", 1f);
                drawOem(c, 225, 33, 132, 101, "原厂车道", 1f);
            }

            float fBig = 12f * unit, fSub = 10f * unit, handle = 5f * unit;
            // 媒体区始终在最底层：先画媒体区再画前景数据组件
            for (int pass = 0; pass < 2; pass++) {
                for (int i = 0; i < zones.size(); i++) {
                    Box z = zones.get(i);
                    boolean isM = "media".equals(z.what);
                    if (isM != (pass == 0)) continue;
                    boolean on = i == sel;
                    fill.setColor(on ? 0x3DFF8B2B : isM ? 0x296FE3A4 : 0x265BC0FF);
                    c.drawRect(z.x, z.y, z.x + z.w, z.y + z.h, fill);
                    line.setStrokeWidth((on ? 2.2f : 1.4f) * unit);
                    line.setColor(on ? Kit.LIVE : isM ? 0xFF6FE3A4 : 0xFF5BC0FF);
                    c.drawRect(z.x, z.y, z.x + z.w, z.y + z.h, line);

                    c.save();
                    c.clipRect(z.x + 2 * unit, z.y + 2 * unit, z.x + z.w - 2 * unit, z.y + z.h - 2 * unit);
                    txt.setColor(on ? 0xFFFFFFFF : 0xFFD6EEFF);
                    txt.setTextSize(fBig);
                    txt.setFakeBoldText(true);
                    boolean showDim = on && z.h >= 34f * unit;
                    float cy = z.y + z.h / 2f + fBig * 0.34f - (showDim ? fSub * 0.6f : 0f);
                    c.drawText((i + 1) + "·" + labelOf(z.what), z.x + z.w / 2f, cy, txt);
                    if (showDim) {
                        txt.setTextSize(fSub);
                        txt.setFakeBoldText(false);
                        txt.setColor(0xCCFFFFFF);
                        c.drawText(z.w + "×" + z.h, z.x + z.w / 2f, cy + fSub * 1.3f, txt);
                    }
                    c.restore();

                    if (on) {
                        fill.setColor(Kit.LIVE);
                        drawHandle(c, z.x, z.y, handle);
                        drawHandle(c, z.x + z.w, z.y, handle);
                        drawHandle(c, z.x, z.y + z.h, handle);
                        drawHandle(c, z.x + z.w, z.y + z.h, handle);
                    }
                }
            }

            if (mode == NEW && dw >= minW * 0.3f && dh >= minH * 0.3f) {
                fill.setColor(0x386CCB92);
                c.drawRect(dx, dy, dx + dw, dy + dh, fill);
                dash.setColor(Kit.GOOD);
                dash.setStrokeWidth(2f * unit);
                c.drawRect(dx, dy, dx + dw, dy + dh, dash);
                txt.setColor(0xFFEAFFF2);
                txt.setTextSize(11f * unit);
                txt.setFakeBoldText(true);
                c.drawText(dw + "×" + dh, dx + dw / 2f, dy + dh / 2f + 4f * unit, txt);
            }
            c.restore();
        }

        private void drawOem(Canvas c, int x, int y, int w, int h, String label, float u) {
            fill.setColor(0x16FF5A48);
            c.drawRect(x, y, x + w, y + h, fill);
            dash.setColor(0x6BFF6A58);
            dash.setStrokeWidth(1.1f * u);
            c.drawRect(x, y, x + w, y + h, dash);
            txt.setColor(0x9EFFA094);
            txt.setTextSize(10.5f * u);
            txt.setFakeBoldText(false);
            c.drawText(label, x + w / 2f, y + h / 2f + 4f * u, txt);
        }

        private void drawHandle(Canvas c, float x, float y, float h) {
            r.set(x - h, y - h, x + h, y + h);
            c.drawRect(r, fill);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (!editing) return false;
            float k = scale();
            float lx = Math.max(0f, Math.min(canvasW, e.getX() / k));
            float ly = Math.max(0f, Math.min(canvasH, e.getY() / k));
            int act = e.getActionMasked();

            if (act == MotionEvent.ACTION_DOWN) {
                if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                dragging = true;
                ox = lx;
                oy = ly;
                if (!addArmed && sel >= 0 && sel < zones.size()) {
                    Box z = zones.get(sel);
                    int hitCorner = corner(z, lx, ly);
                    if (hitCorner != NONE) {
                        mode = hitCorner;
                        bx = z.x; by = z.y; bw = z.w; bh = z.h;
                        return true;
                    }
                }
                if (!addArmed) {
                    for (int pass = 0; pass < 2; pass++) {
                        for (int i = zones.size() - 1; i >= 0; i--) {
                            Box z = zones.get(i);
                            if ("media".equals(z.what) != (pass == 1)) continue;
                            if (lx >= z.x && lx <= z.x + z.w && ly >= z.y && ly <= z.y + z.h) {
                                sel = i;
                                mode = MOVE;
                                bx = z.x; by = z.y; bw = z.w; bh = z.h;
                                invalidate();
                                return true;
                            }
                        }
                    }
                }
                if (zones.size() >= maxZones) {
                    dragging = false;
                    addArmed = false;
                    link.toast("最多可画 " + maxZones + " 个区域");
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
                    Box z = zones.get(sel);
                    int ddx = snap(lx - ox), ddy = snap(ly - oy);
                    if (mode == MOVE) {
                        clampBox(z, bx + ddx, by + ddy, bw, bh);
                    } else {
                        int x0 = bx, y0 = by, x1 = bx + bw, y1 = by + bh;
                        if (mode == NW || mode == SW) x0 = Math.max(0, Math.min(x1 - minW, bx + ddx));
                        if (mode == NE || mode == SE) x1 = Math.min(canvasW, Math.max(x0 + minW, bx + bw + ddx));
                        if (mode == NW || mode == NE) y0 = Math.max(0, Math.min(y1 - minH, by + ddy));
                        if (mode == SW || mode == SE) y1 = Math.min(canvasH, Math.max(y0 + minH, by + bh + ddy));
                        clampBox(z, x0, y0, x1 - x0, y1 - y0);
                    }
                    Kit.set(whatTitle, "区域 " + (sel + 1) + " 显示什么（" + z.x + "," + z.y + "  " + z.w + "×" + z.h + "）");
                    invalidate();
                    push(true, formatBoxes(zones), false);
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
                    if (act == MotionEvent.ACTION_UP && dw >= minW && dh >= minH && zones.size() < maxZones) {
                        Set<String> used = new HashSet<String>();
                        for (Box z : zones) used.add(z.what);
                        String pick = items[0];
                        for (int i = 0; i < items.length; i += 2) {
                            if (!used.contains(items[i])) { pick = items[i]; break; }
                        }
                        Box nb = new Box(pick, dx, dy, dw, dh);
                        clampBox(nb, dx, dy, dw, dh);
                        zones.add(nb);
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

        private int corner(Box z, float lx, float ly) {
            float hr = 22f * unit;
            if (Math.abs(lx - z.x) <= hr && Math.abs(ly - z.y) <= hr) return NW;
            if (Math.abs(lx - (z.x + z.w)) <= hr && Math.abs(ly - z.y) <= hr) return NE;
            if (Math.abs(lx - z.x) <= hr && Math.abs(ly - (z.y + z.h)) <= hr) return SW;
            if (Math.abs(lx - (z.x + z.w)) <= hr && Math.abs(ly - (z.y + z.h)) <= hr) return SE;
            return NONE;
        }
    }
}
