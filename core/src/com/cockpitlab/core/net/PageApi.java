package com.cockpitlab.core.net;

import com.cockpitlab.core.Cockpit;
import com.cockpitlab.core.Platform;
import com.cockpitlab.core.guard.Guard;
import com.cockpitlab.core.json.Json;
import com.cockpitlab.core.theme.Theme;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * 网页画面找核心办事的唯一入口：一句 JSON 进，一句 JSON 出。
 * 车机里由 WebView 的 Bridge 调，仿真器里由本机 HTTP 调，走的是同一段代码。
 */
public final class PageApi {
    /** 平台自己的事：选图片、车模、导航投屏。核心不认识的动作交给它，返回 null 表示它也不认识 */
    public interface Extra { Object act(String act, Map<String, Object> m) throws Exception; }

    private final Cockpit c;
    private final DebugApi api;
    private volatile Extra extra;

    public PageApi(Cockpit c) {
        this.c = c;
        api = new DebugApi(c);
    }

    public void extra(Extra e) { extra = e; }

    /** 任何线程可调用，不抛异常 */
    public String call(String json) {
        Object r;
        try {
            Map<String, Object> m = Json.parseObj(json);
            r = run(Json.str(m, "act", ""), m);
        } catch (HttpServer.Halt e) {
            Map<String, Object> x = Json.map("error", e.getMessage());
            if (e.more != null) x.putAll(e.more);
            r = x;
        } catch (Exception e) {
            c.box.crash("页面操作", e);
            r = Json.map("error", e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
        }
        return Json.write(r);
    }

    private Object run(final String act, final Map<String, Object> m) throws Exception {
        if (act.equals("state")) return c.onUi(new Callable<Object>() { @Override public Object call() { return state(); } });
        if (act.equals("source")) return c.onUi(new Callable<Object>() {
            @Override public Object call() {
                Cockpit.Src s = c.sources().get(Json.str(m, "name", ""));
                if (s != null && s.go != null) s.go.run();
                return state();
            }
        });
        if (act.equals("auto")) return c.onUi(new Callable<Object>() { @Override public Object call() { c.auto(Json.bool(m, "on", false)); return state(); } });
        if (act.equals("restoreAll")) return c.onUi(new Callable<Object>() {
            @Override public Object call() {
                for (Guard.Out o : c.guard.all()) if (!o.name.equals(Guard.LINK)) c.restoreScreen(o.name);
                return state();
            }
        });
        if (act.startsWith("cam")) return c.onUi(new Callable<Object>() {
            @Override public Object call() throws Exception {
                Object v = c.cams.act(act, m, true);
                if (v == null) throw new HttpServer.Halt(400, "没有这个动作：" + act);
                return v;
            }
        });
        if (act.equals("files")) return c.desk.act(m, "中控");
        if (act.equals("tell")) return c.reports.act(m);
        // 使用声明看过了。记的是版本，所以更新以后会再问一次
        if (act.equals("noticed")) { c.prefs.set("noticed", c.pf.version()); return Json.map("ok", true); }
        // 使用引导看过一遍了；要不要联网找歌词
        if (act.equals("guided")) { c.prefs.set("guided", true); return Json.map("ok", true); }
        if (act.equals("lrc")) { c.song.online(Json.bool(m, "on", false)); return Json.map("ok", true); }
        if (act.equals("demo") && m.containsKey("scene")) c.scene(Json.str(m, "scene", "drive"));
        Extra e = extra;
        Object v = e == null ? null : e.act(act, m);
        return v != null ? v : api.act(m, "中控");
    }

    /** 中控首页要显示的全部状况 */
    private Map<String, Object> state() {
        List<Object> outs = new ArrayList<Object>(), scr = new ArrayList<Object>(), src = new ArrayList<Object>();
        for (Guard.Out o : c.guard.all()) {
            if (o.name.equals(Guard.LINK)) continue;
            Platform.Screen p = c.target(o.name);
            outs.add(Json.map("id", o.name, "name", Theme.screenName(o.name), "state", o.state, "left", c.guard.trialLeft(o.name), "lock", o.lockReason,
                    "pick", p == null ? -1 : p.id, "trusted", p != null && c.guard.trusted(o.name, p.sign())));
        }
        for (Platform.Screen s : c.pf.screens()) if (!s.main) scr.add(Json.map("id", s.id, "name", s.name, "w", s.w, "h", s.h));
        for (Map.Entry<String, Cockpit.Src> e : c.sources().entrySet())
            src.add(Json.map("name", e.getKey(), "state", e.getValue().state, "action", e.getValue().action));
        Map<String, Object> r = Json.map("version", c.pf.version(), "outs", outs, "screens", scr, "sources", src, "demo", c.sig.isDemo(), "qnx", c.qnxOn(),
                "parked", c.truth.parked(c.pf.up()), "auto", c.autoEnabled(), "fgOnly", c.foregroundOnly(), "capture", c.cap.phase(), "say", Arrays.asList(c.ui.said()), "wall", c.wallNote(), "set", c.web(), "layouts", c.layouts(), "media", c.media.list(), "steerHeat", c.steerHeatState(), "cams", c.cams.state(), "job", c.desk.state(), "tell", c.reports.state(),
                "notice", !c.pf.version().equals(c.prefs.str("noticed", "")), "guided", c.prefs.bool("guided", false), "song", Json.map("online", c.song.online(), "asked", c.song.asked()), "up", c.update());
        Extra e = extra;
        // 平台自己的状况：能不能用系统的选图、转向提示从哪来
        try { Object x = e == null ? null : e.act("facts", r); if (x != null) r.putAll(Json.obj(x)); } catch (Exception x) { c.box.crash("页面操作", x); }
        return r;
    }
}
