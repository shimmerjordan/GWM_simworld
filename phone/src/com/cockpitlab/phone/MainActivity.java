package com.cockpitlab.phone;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.Gravity;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.inputmethod.InputMethodManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.cockpitlab.core.json.Json;
import com.cockpitlab.droid.Self;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** 主界面：没连上时是“连接”，连上后是投屏、摄像头、文件、数据、更多五页。采集、使用说明这些从“更多”里打开。 */
public final class MainActivity extends Activity implements Link.Watcher {
    private static final int PICK = 1, PHOTOS = 4, MEDIA = 5, WRAP = 6, FILES = 2, MORE = 4;
    private static final String[] NAMES = {"投屏", "摄像头", "文件", "数据", "更多"};

    private Link link;
    private ConnectPage connect;
    private ProjectPage project;
    private FilesPage files;
    CapturePage capture;
    LogPage log;
    private Page[] pages;
    /** 从“更多”里一层层打开的，最上面的在最前 */
    private final Deque<Page> stack = new ArrayDeque<>();
    private Page now;
    private int tab;
    private TextView back, title, status, off, lost;
    private LinearLayout tabs;
    private FrameLayout body;
    /** 从别的应用分享进来、还没连上车机时先放着 */
    private List<Uri> waiting = new ArrayList<>();
    private Dialog notice;
    Dialog pin;
    Updates.Board board;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Kit.init(this);
        link = App.of(this).link;
        board = App.of(this).updates.new Board(this);
        connect = new ConnectPage(this);
        capture = new CapturePage(this);
        log = new LogPage(this);
        pages = new Page[]{project = new ProjectPage(this), new CamPage(this), files = new FilesPage(this), new DataPage(this), new MorePage(this)};
        if (b != null) tab = b.getInt("tab", 0);

        LinearLayout root = Kit.col(this), head = Kit.row(this), names = Kit.col(this);
        head.setPadding(Kit.dp(18), Kit.dp(10), Kit.dp(8), Kit.dp(8));
        back = Kit.flat(this, "‹", v -> onBackPressed());
        back.setTextSize(30);
        back.setPadding(0, 0, 0, Kit.dp(6));
        back.setTextColor(Kit.INK);
        back.setContentDescription("返回");
        head.addView(back, Kit.at(44, 50, 0, -10, 0, 4, 0));
        title = Kit.oneLine(Kit.text(this, "", 22, Kit.INK, true));
        status = Kit.oneLine(Kit.text(this, "", 14, Kit.SUB, false));
        names.addView(title);
        names.addView(status);
        head.addView(names, Kit.share(0));
        off = Kit.flat(this, "断开", v -> { if (on()) link.leave(); else push(pages[MORE]); });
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
            t.addView(mark, Kit.at(Kit.FULL, 3, 0, 14, 0, 14, 0));
            t.addView(x, Kit.at(Kit.FULL, 54, 0, 0, 0, 0, 0));
            t.setOnClickListener(v -> { tab = n; stack.clear(); changed(); });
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
        welcome();
    }

    /** 免费说明，每个版本第一次打开时说一次 */
    private void welcome() {
        final SharedPreferences p = getSharedPreferences("app", Context.MODE_PRIVATE);
        if (p.getString("noticed", "").equals(Self.name())) return;
        notice = new AlertDialog.Builder(this).setTitle("使用声明").setMessage(InfoPage.word(this, "notice") + "\n\n" + InfoPage.word(this, "disclaim"))
                .setPositiveButton("知道了", (d, w) -> p.edit().putString("noticed", Self.name()).apply()).setCancelable(false).show();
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
        if (notice != null) notice.dismiss();
        board.end();
        super.onDestroy();
    }

    @Override public void onBackPressed() {
        if (now != null && now.back()) return;
        if (stack.isEmpty()) { super.onBackPressed(); return; }
        stack.pop();
        changed();
    }

    /** 在现在这页上面再打开一页 */
    void push(Page p) {
        if (stack.contains(p)) return;
        stack.push(p);
        changed();
    }

    private boolean on() { return link.mode == Link.ON || link.mode == Link.LOST; }

    // ------------------------------------------------------------ 刷新

    @Override public void changed() {
        boolean on = on();
        if (on && !waiting.isEmpty()) {
            tab = FILES;
            stack.clear();
            // 先清空再传：开始传会马上再刷新一次界面，又走到这里
            List<Uri> l = waiting;
            waiting = new ArrayList<>();
            App.of(this).transfers.upload(l, "inbox", "");
        }
        if (!on) stack.removeIf(Page::needsCar);
        Page top = stack.peek();
        Kit.show(back, top != null);
        Kit.set(title, top != null ? top.title() : on ? Json.str(link.state, "name", link.car.name) : "座舱助手");
        Kit.set(status, on ? link.car.host + (Json.str(link.state, "version", "").isEmpty() ? "" : "　车机版本 " + Json.str(link.state, "version", ""))
                : link.mode == Link.BUSY ? "正在连 " + link.car.name + "…" : waiting.isEmpty() ? "还没有连车机" : "连上后就传 " + waiting.size() + " 个文件");
        Kit.show(off, top == null);
        Kit.set(off, on ? "断开" : "更多");
        Kit.show(tabs, on);
        Kit.show(lost, link.mode == Link.LOST);
        Kit.set(lost, link.mode == Link.LOST ? "和车机断开了，正在重连。" + link.error : "");
        // 断线后画面是旧的，压暗一点，别把旧车速当成现在的
        body.setAlpha(link.mode == Link.LOST ? 0.4f : 1);
        if (on && pin != null) { pin.dismiss(); pin = null; }
        open(top != null ? top : on ? pages[tab] : connect);
        for (int i = 0; i < tabs.getChildCount(); i++) {
            LinearLayout t = (LinearLayout) tabs.getChildAt(i);
            t.getChildAt(0).setBackgroundColor(i == tab ? Kit.INK : 0);
            ((TextView) t.getChildAt(1)).setTextColor(i == tab ? Kit.INK : Kit.SUB);
            if (i == MORE) Kit.set((TextView) t.getChildAt(1), Json.str(link.state, "capture", "idle").equals("idle") ? NAMES[i] : "采集中");
            t.setSelected(i == tab);
        }
        now.update();
    }

    private void open(Page p) {
        if (p == now) return;
        if (now != null && now.shown) { now.shown = false; now.hide(); }
        View had = getCurrentFocus();
        if (had != null) getSystemService(InputMethodManager.class).hideSoftInputFromWindow(had.getWindowToken(), 0);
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
        if (code != PICK && code != PHOTOS && code != MEDIA && code != WRAP || result != RESULT_OK || i == null) return;
        List<Uri> l = new ArrayList<>();
        if (i.getClipData() != null) for (int k = 0; k < i.getClipData().getItemCount(); k++) l.add(i.getClipData().getItemAt(k).getUri());
        else if (i.getData() != null) l.add(i.getData());
        if (code == WRAP) { if (!l.isEmpty()) project.uploadWrap(l.get(0)); }
        else if (code == PHOTOS) capture.photos(l);
        else if (code == MEDIA) project.uploadMedia(l);
        else App.of(this).transfers.upload(l, files.root(), files.path());
    }

    void pickMedia() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"image/*", "video/mp4", "video/webm"})
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try { startActivityForResult(i, MEDIA); }
        catch (ActivityNotFoundException e) { link.toast("手机上没有文件选择器"); }
    }

    void pickPhotos() { pickPhotos(PHOTOS, true); }

    void pickWrap() { pickPhotos(WRAP, false); }

    private void pickPhotos(int code, boolean many) {
        Intent old = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, many);
        Intent i = Build.VERSION.SDK_INT < 33 ? old : new Intent(MediaStore.ACTION_PICK_IMAGES).setType("image/*");
        if (i != old && many) i.putExtra(MediaStore.EXTRA_PICK_IMAGES_MAX, Math.min(60, MediaStore.getPickImagesMaxLimit()));
        try {
            try { startActivityForResult(i, code); } catch (ActivityNotFoundException e) { startActivityForResult(old, code); }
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

    /** 现在能不能往手机的公共文件夹里存。不能就弹窗问，问完要再点一次 */
    boolean askStorage() {
        if (Build.VERSION.SDK_INT >= 29 || checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return true;
        requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE}, 3);
        return false;
    }

    /** 开始一件要在后台做的事之前 */
    void askBoth() { askNotify(); askStorage(); }
}
