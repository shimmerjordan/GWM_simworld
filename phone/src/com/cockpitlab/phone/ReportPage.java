package com.cockpitlab.phone;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.text.InputFilter;
import android.text.InputType;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.log.BlackBox;
import com.cockpitlab.core.net.CarClient;
import com.cockpitlab.core.net.Reports;
import com.cockpitlab.core.net.Tell;
import com.cockpitlab.droid.Mail;
import com.cockpitlab.droid.Self;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** 上报日志：选一类、写几句，连同车机和手机的日志发给作者，换回一个编号。 */
final class ReportPage extends Page {
    private final List<TextView> chips = new ArrayList<>();
    private final SharedPreferences sp;
    private String what = "";
    private EditText text;
    private TextView from, send, share, note, id, told;
    private LinearLayout done;
    private ScrollView view;
    /** 这一页打开以后发出去过 */
    private boolean busy, sent;

    ReportPage(MainActivity a) {
        super(a);
        sp = a.getSharedPreferences("report", Context.MODE_PRIVATE);
    }

    @Override String title() { return "上报日志"; }
    @Override boolean needsCar() { return false; }

    @Override View build() {
        ScrollView s = view = new ScrollView(a);
        LinearLayout p = Kit.page(s);
        p.addView(Kit.text(a, "哪方面的问题？", 15, Kit.SUB, false), Kit.wide(6));
        LinearLayout r = null;
        List<Object> l = Json.arr(InfoPage.about(a).get("what"));
        for (int i = 0; i < (l.size() + 2) / 3 * 3; i++) {
            if (i % 3 == 0) p.addView(r = Kit.row(a), Kit.wide(8));
            if (i >= l.size()) { r.addView(new View(a), Kit.at(0, 1, 1, 8, 0, 0, 0)); continue; }
            final String w = String.valueOf(l.get(i));
            TextView t = Kit.text(a, w, 15, Kit.SUB, true);
            t.setGravity(Gravity.CENTER);
            t.setMinHeight(Kit.dp(46));
            Kit.chip(t, false);
            t.setOnClickListener(v -> { what = what.equals(w) ? "" : w; mark(); });
            chips.add(t);
            r.addView(t, Kit.share(i % 3 == 0 ? 0 : 8));
        }
        text = new EditText(a);
        text.setTextSize(16);
        text.setTextColor(Kit.INK);
        text.setHintTextColor(Kit.OFF);
        text.setHint("说说当时在做什么、看到了什么");
        text.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        text.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        text.setFilters(new InputFilter[]{new InputFilter.LengthFilter(500)});
        text.setMinLines(4);
        text.setGravity(Gravity.TOP);
        text.setBackground(Kit.box(Kit.PANEL, 6));
        text.setPadding(Kit.dp(14), Kit.dp(12), Kit.dp(14), Kit.dp(12));
        p.addView(text, Kit.wide(14));
        from = Kit.text(a, "", 14, Kit.INK, false);
        p.addView(from, Kit.wide(14));
        p.addView(Kit.text(a, InfoPage.word(a, "pack"), 13, Kit.SUB, false), Kit.wide(4));
        LinearLayout b = Kit.row(a);
        share = Kit.button(a, "发给别人", Kit.PLAIN, v -> go(false));
        b.addView(share, Kit.share(0));
        send = Kit.button(a, "发给作者", Kit.HOT, v -> go(true));
        if (Mail.of(a) != null) b.addView(send, Kit.share(10));
        p.addView(b, Kit.wide(16));
        note = Kit.text(a, Mail.of(a) != null ? "" : "这个安装包不能直接发给作者。点“发给别人”，发到群里就行。", 14, Kit.SUB, false);
        p.addView(note, Kit.wide(12));

        done = Kit.col(a);
        done.setBackground(Kit.box(Kit.PANEL, 6));
        done.setPadding(Kit.dp(16), Kit.dp(14), Kit.dp(10), Kit.dp(14));
        done.addView(told = Kit.text(a, "", 14, Kit.GOOD, false));
        LinearLayout h = Kit.row(a);
        id = Kit.text(a, "", 24, Kit.INK, true);
        id.setTypeface(Kit.digits);
        h.addView(id, Kit.share(0));
        h.addView(Kit.button(a, "复制编号", Kit.PLAIN, v -> {
            a.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("report", id.getText()));
            link.toast("已复制 " + id.getText());
        }));
        done.addView(h, Kit.wide(8));
        p.addView(done, Kit.wide(12));
        mark();
        return s;
    }

    private void mark() {
        for (TextView t : chips) Kit.chip(t, t.getText().toString().equals(what));
        String last = sp.getString("id", "");
        id.setText(last);
        told.setText(sent ? "已发给作者。在群里或 GitHub 上说这个编号就行：" : "上一份的编号：");
        told.setTextColor(sent ? Kit.GOOD : Kit.SUB);
        Kit.show(done, !last.isEmpty());
        Kit.show(note, note.length() > 0);
        Kit.paint(send, Kit.HOT, !busy);
        Kit.paint(share, Kit.PLAIN, !busy);
    }

    @Override void update() {
        Kit.set(from, link.mode == Link.ON ? "会带上车机和手机两边的日志。" : "现在没有连车机，只有手机这边的情况。连上再发，更容易查出原因。");
        from.setTextColor(link.mode == Link.ON ? Kit.INK : Kit.LIVE);
    }

    private void go(final boolean direct) {
        if (busy) return;
        String s = text.getText().toString();
        if (what.isEmpty() && s.trim().isEmpty()) { link.toast("先选一类，或者写几句"); return; }
        busy = true;
        note.setTextColor(Kit.SUB);
        note.setText(direct ? "正在打包、发送…" : "正在打包…");
        mark();
        final CarClient c = link.mode == Link.ON ? link.client : null;
        final String say = Reports.said(what, s), phone = phone();
        final Tell t = Mail.of(a);
        link.io.execute(() -> {
            String got = "", bad = "";
            File f = null;
            try {
                byte[] z = pack(say, phone, c);
                if (direct) got = t.send(z);
                else {
                    File d = new File(a.getCacheDir(), "share");
                    d.mkdirs();
                    f = new File(d, "座舱诊断_" + new SimpleDateFormat("MMdd_HHmm", Locale.CHINA).format(new Date()) + ".zip");
                    try (FileOutputStream o = new FileOutputStream(f)) { o.write(z); }
                }
            } catch (IOException | RuntimeException e) { bad = e instanceof IOException ? Link.say(e) : "日志包没有打好"; }
            final String num = got, why = bad;
            final File file = f;
            link.ui.post(() -> {
                busy = false;
                if (!num.isEmpty()) { sent = true; sp.edit().putString("id", num).apply(); }
                note.setTextColor(Kit.RED);
                note.setText(why.isEmpty() ? "" : why + (direct ? "。也可以点“发给别人”。" : ""));
                mark();
                view.post(() -> view.smoothScrollTo(0, view.getChildAt(0).getHeight()));
                if (why.isEmpty() && file != null) ShareProvider.share(a, ShareProvider.uri(file), file.getName());
            });
        });
    }

    private byte[] pack(String say, String phone, CarClient c) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        ZipOutputStream z = new ZipOutputStream(b);
        Reports.entry(z, Reports.SAY, say.getBytes("UTF-8"));
        Reports.entry(z, Reports.PHONE, phone.getBytes("UTF-8"));
        File crash = App.crash(a);
        if (crash.isFile()) try (InputStream in = new FileInputStream(crash)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            Transfers.pipe(in, o);
            Reports.entry(z, "手机/闪退.txt", BlackBox.clean(o.toString("UTF-8")).getBytes("UTF-8"));
        }
        if (c != null) try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(c.bytes("/api/report.zip")))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                Transfers.pipe(in, o);
                Reports.entry(z, e.getName(), o.toByteArray());
            }
        } catch (IOException e) { Reports.entry(z, "车机/没有取到.txt", Link.say(e).getBytes("UTF-8")); }
        z.close();
        return b.toByteArray();
    }

    /** 手机这边的情况。不写地址和文件名 */
    private String phone() {
        DisplayMetrics d = a.getResources().getDisplayMetrics();
        StringBuilder s = new StringBuilder("座舱助手 " + Self.name() + "，安卓 " + Build.VERSION.RELEASE + "，" + Build.MANUFACTURER + " " + Build.MODEL + "\n");
        s.append("系统 ").append(Build.DISPLAY).append("，屏幕 ").append(d.widthPixels).append('×').append(d.heightPixels).append("，").append(d.densityDpi).append(" dpi\n");
        s.append("连接：").append(new String[]{"没有连车机", "正在连", "已连上", "断开了"}[link.mode]).append(link.error.isEmpty() ? "" : "，" + link.error);
        if (link.mode >= Link.ON) s.append("，车机应用 ").append(Json.str(link.state, "version", "没有报版本"));
        s.append("\n配过对的车机 ").append(link.cars.size()).append(" 台\n版本文件：").append(Self.story(a)).append('\n');
        for (Transfers.Item i : App.of(a).transfers.items())
            s.append(i.up ? "上传到 " : "下载自 ").append(i.root).append("：").append(new String[]{"排队", "正在传", "完成", "没成", "等着问"}[i.state]).append("，").append(i.done).append(" / ").append(i.size).append("，").append(i.note).append('\n');
        for (Map<String, Object> u : new Map[]{App.of(a).updates.me.state(), App.of(a).updates.car.state()}) s.append("更新：").append(Json.write(u)).append('\n');
        return BlackBox.clean(s.toString());
    }
}
