package com.cockpitlab.phone;

import android.Manifest;
import android.app.Activity;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.cockpitlab.core.json.Json;
import com.cockpitlab.droid.Self;

import java.util.ArrayList;
import java.util.List;

/** 主界面：没连上时只有“连接”，连上后是投屏、文件、数据、采集、记录五页。 */
public final class MainActivity extends Activity implements Link.Watcher {
    private static final int PICK = 1, PHOTOS = 4, MEDIA = 5, CAPTURE = 3;
    private static final String[] NAMES = {"投屏", "文件", "数据", "采集", "记录"};

    private Link link;
    private ConnectPage connect;
    private Page[] pages;
    private Page now;
    private int tab;
    private TextView title, status, off, lost;
    private LinearLayout tabs;
    private FrameLayout body;
    /** 从别的应用分享进来、还没连上车机时先放着 */
    private List<Uri> waiting = new ArrayList<>();
    Dialog pin;
    Updates.Board board;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Kit.init(this);
        link = App.of(this).link;
        board = App.of(this).updates.new Board(this);
        connect = new ConnectPage(this);
        pages = new Page[]{new ProjectPage(this), new FilesPage(this), new DataPage(this), new CapturePage(this), new LogPage(this)};
        if (b != null) tab = b.getInt("tab", 0);

        LinearLayout root = Kit.col(this), head = Kit.row(this), names = Kit.col(this);
        head.setPadding(Kit.dp(18), Kit.dp(10), Kit.dp(8), Kit.dp(8));
        title = Kit.oneLine(Kit.text(this, "", 22, Kit.INK, true));
        status = Kit.oneLine(Kit.text(this, "", 14, Kit.SUB, false));
        names.addView(title);
        names.addView(status);
        head.addView(names, Kit.share(0));
        off = Kit.button(this, "断开", Kit.PLAIN, v -> link.leave());
        off.setBackground(null);
        off.setTextColor(Kit.SUB);
        head.addView(off);
        root.addView(head);
        lost = Kit.text(this, "", 14, Kit.DARK, true);
        lost.setBackgroundColor(Kit.RED);
        lost.setPadding(Kit.dp(18), Kit.dp(8), Kit.dp(18), Kit.dp(8));
        root.addView(lost, Kit.wide(0));
        root.addView(board.bar, Kit.wide(0));
        body = new FrameLayout(this);
        root.addView(body, Kit.at(Kit.FULL, 0, 1, 0, 0, 0, 0));

        tabs = Kit.row(this);
        tabs.setBackgroundColor(Kit.BAR);
        for (int i = 0; i < NAMES.length; i++) {
            final int n = i;
            LinearLayout t = Kit.col(this);
            View mark = new View(this);
            TextView x = Kit.text(this, NAMES[i], 16, Kit.SUB, true);
            x.setGravity(Gravity.CENTER);
            t.addView(mark, Kit.at(Kit.FULL, 3, 0, 18, 0, 18, 0));
            t.addView(x, Kit.at(Kit.FULL, 54, 0, 0, 0, 0, 0));
            t.setOnClickListener(v -> { tab = n; changed(); });
            tabs.addView(t, Kit.share(0));
        }
        root.addView(tabs, Kit.wide(0));
        setContentView(root);
        root.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                root.getViewTreeObserver().removeOnPreDrawListener(this);
                Self.shown(MainActivity.this);
                return true;
            }
        });
        take(getIntent());
        if (b == null && link.mode == Link.NONE && !link.cars.isEmpty()) link.connect(link.cars.get(0));
    }

    @Override protected void onSaveInstanceState(Bundle b) { super.onSaveInstanceState(b); b.putInt("tab", tab); }

    @Override protected void onNewIntent(Intent i) { super.onNewIntent(i); take(i); changed(); }

    @Override protected void onStart() {
        super.onStart();
        link.visible(true);
        link.watch(this);
        board.start();
        if (now != null && !now.shown) { now.shown = true; now.show(); }
    }

    @Override protected void onStop() {
        super.onStop();
        link.unwatch(this);
        board.stop();
        link.visible(false);
        if (now != null) { now.shown = false; now.hide(); }
    }

    @Override protected void onDestroy() {
        if (pin != null) pin.dismiss();
        board.end();
        super.onDestroy();
    }

    @Override public void onBackPressed() { if (now == null || !now.back()) super.onBackPressed(); }

    // ------------------------------------------------------------ 刷新

    @Override public void changed() {
        boolean on = link.mode == Link.ON || link.mode == Link.LOST;
        Kit.set(title, on ? Json.str(link.state, "name", link.car.name) : "座舱助手");
        Kit.set(status, on ? link.car.host + (Json.str(link.state, "version", "").isEmpty() ? "" : "　车机版本 " + Json.str(link.state, "version", ""))
                : link.mode == Link.BUSY ? "正在连 " + link.car.name + "…" : waiting.isEmpty() ? "还没有连车机" : "连上后就传 " + waiting.size() + " 个文件");
        Kit.show(off, on);
        Kit.show(tabs, on);
        Kit.show(lost, link.mode == Link.LOST);
        Kit.set(lost, link.mode == Link.LOST ? "和车机断开了，正在重连。" + link.error : "");
        // 断线后画面是旧的，压暗一点，别把旧车速当成现在的
        body.setAlpha(link.mode == Link.LOST ? 0.4f : 1);
        if (on && pin != null) { pin.dismiss(); pin = null; }
        if (on && !waiting.isEmpty()) {
            tab = 1;
            // 先清空再传：开始传会马上再刷新一次界面，又走到这里
            List<Uri> l = waiting;
            waiting = new ArrayList<>();
            App.of(this).transfers.upload(l, "inbox", "");
        }
        open(on ? pages[tab] : connect);
        for (int i = 0; i < tabs.getChildCount(); i++) {
            LinearLayout t = (LinearLayout) tabs.getChildAt(i);
            t.getChildAt(0).setBackgroundColor(i == tab ? Kit.INK : 0);
            ((TextView) t.getChildAt(1)).setTextColor(i == tab ? Kit.INK : Kit.SUB);
            if (i == CAPTURE) Kit.set((TextView) t.getChildAt(1), Json.str(link.state, "capture", "idle").equals("idle") ? NAMES[i] : "采集中");
            t.setSelected(i == tab);
        }
        now.update();
    }

    private void open(Page p) {
        if (p == now) return;
        if (now != null && now.shown) { now.shown = false; now.hide(); }
        now = p;
        body.removeAllViews();
        body.addView(p.view());
        p.update();
        p.shown = true;
        p.show();
    }

    // ------------------------------------------------------------ 选文件、收分享

    void pick() {
        askNotify();
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(i, PICK); }
        catch (ActivityNotFoundException e) { link.toast("手机上没有文件选择器"); }
    }

    @Override protected void onActivityResult(int code, int result, Intent i) {
        super.onActivityResult(code, result, i);
        if (code != PICK && code != PHOTOS && code != MEDIA || result != RESULT_OK || i == null) return;
        List<Uri> l = new ArrayList<>();
        if (i.getClipData() != null) for (int k = 0; k < i.getClipData().getItemCount(); k++) l.add(i.getClipData().getItemAt(k).getUri());
        else if (i.getData() != null) l.add(i.getData());
        if (code == PHOTOS) { ((CapturePage) pages[CAPTURE]).photos(l); return; }
        if (code == MEDIA) { ((ProjectPage) pages[0]).uploadMedia(l); return; }
        FilesPage f = (FilesPage) pages[1];
        App.of(this).transfers.upload(l, f.root(), f.path());
    }

    void pickMedia() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/mp4", "video/webm"})
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(i, MEDIA); }
        catch (ActivityNotFoundException e) { link.toast("手机上没有文件选择器"); }
    }

    void pickPhotos() {
        Intent old = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        Intent i = Build.VERSION.SDK_INT < 33 ? old : new Intent(MediaStore.ACTION_PICK_IMAGES).putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, Math.min(60, MediaStore.getPickImagesMaxLimit()));
        try {
            try { startActivityForResult(i, PHOTOS); } catch (ActivityNotFoundException e) { startActivityForResult(old, PHOTOS); }
        } catch (ActivityNotFoundException e) { link.toast("手机上没有相册选择器"); }
    }

    private void take(Intent i) {
        if (i == null || i.getAction() == null || !i.getAction().startsWith("android.intent.action.SEND")) return;
        List<Uri> l = new ArrayList<>();
        ClipData c = i.getClipData();
        if (c != null) for (int k = 0; k < c.getItemCount(); k++) if (c.getItemAt(k).getUri() != null) l.add(c.getItemAt(k).getUri());
        if (l.isEmpty() && i.getAction().equals(Intent.ACTION_SEND)) {
            Uri u = i.getParcelableExtra(Intent.EXTRA_STREAM);
            if (u != null) l.add(u);
        } else if (l.isEmpty()) {
            ArrayList<Uri> a = i.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
            if (a != null) l.addAll(a);
        }
        // 处理过就清掉，转屏重建时不会再传一遍
        setIntent(new Intent(this, MainActivity.class));
        if (l.isEmpty()) link.toast("分享过来的不是文件");
        waiting.addAll(l);
    }

    private void askNotify() {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 2);
    }

    void askStorage() {
        askNotify();
        if (Build.VERSION.SDK_INT < 29 && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 3);
    }
}
