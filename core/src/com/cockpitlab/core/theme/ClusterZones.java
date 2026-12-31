package com.cockpitlab.core.theme;

import com.cockpitlab.core.json.Json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 仪表盘（1920×720）自定义手绘区域与显示项模型。车机中控、手机助手与仪表投屏共用同一套编码和校验。
 * 格式：what:x,y,w,h[,不透明度0~100,羽化0~50]（坐标按 1920×720 整数像素，空串表示清空画布）。
 */
public final class ClusterZones {
    public static final int W = 1920, H = 720, MIN_W = 120, MIN_H = 72, MAX_ZONES = 10;

    /** 默认预设：严格落在坦克 400 原厂左右双表与顶底指示灯之间的中心安全区（612–1302 × 128–580），不遮挡原厂元素 */
    public static final String DEFAULT = "media:620,136,676,344;status:620,490,676,86";

    public static final String[] ITEMS = {
            "speed", "车速",
            "power", "动力/转速",
            "gear", "挡位模式",
            "energy", "油量电量",
            "media", "图片/视频",
            "car3d", "3D 车模",
            "map", "地图画面",
            "nav", "转向提示",
            "offroad", "越野姿态",
            "tyre", "四轮胎压",
            "info", "行车信息",
            "status", "续航告警",
            "turn", "转向灯",
            "heat", "加热空调",
            "clock", "大时钟"
    };

    private static final Map<String, String> NAMES = new LinkedHashMap<String, String>();
    static {
        for (int i = 0; i < ITEMS.length; i += 2) NAMES.put(ITEMS[i], ITEMS[i + 1]);
    }

    public static final class Zone {
        public String what;
        public int x, y, w, h, opacity, feather;

        public Zone(String what, int x, int y, int w, int h) {
            this(what, x, y, w, h, 100, 0);
        }

        public Zone(String what, int x, int y, int w, int h, int opacity, int feather) {
            this.opacity = clamp(opacity, 0, 100);
            this.feather = clamp(feather, 0, 50);
            this.what = NAMES.containsKey(what) ? what : "speed";
            this.w = clamp(w, MIN_W, W);
            this.h = clamp(h, MIN_H, H);
            this.x = clamp(x, 0, W - this.w);
            this.y = clamp(y, 0, H - this.h);
        }

        public void setBounds(int nx, int ny, int nw, int nh) {
            this.w = clamp(nw, MIN_W, W);
            this.h = clamp(nh, MIN_H, H);
            this.x = clamp(nx, 0, W - this.w);
            this.y = clamp(ny, 0, H - this.h);
        }
    }

    private ClusterZones() { }

    public static String label(String what) {
        String s = NAMES.get(what);
        return s == null ? what : s;
    }

    public static List<Object> itemList() {
        List<Object> l = new ArrayList<Object>();
        for (int i = 0; i < ITEMS.length; i += 2) l.add(Json.map("id", ITEMS[i], "name", ITEMS[i + 1]));
        return l;
    }

    /** 校验并规整化区域字符串；语法非法或含未知类型时返回 null */
    public static String clean(String raw) {
        if (raw == null || raw.length() > 900) return null;
        String s = raw.trim();
        if (s.isEmpty()) return "";
        List<Zone> list = new ArrayList<Zone>();
        String[] parts = s.split(";");
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i].trim();
            if (p.isEmpty()) continue;
            if (list.size() >= MAX_ZONES) break;
            int colon = p.indexOf(':');
            if (colon <= 0 || colon >= p.length() - 1) return null;
            String what = p.substring(0, colon).trim();
            if (!NAMES.containsKey(what)) return null;
            String[] nums = p.substring(colon + 1).split(",", -1);
            if (nums.length != 4 && nums.length != 6) return null;
            try {
                for (String field : nums) if (!Float.isFinite(Float.parseFloat(field.trim()))) return null;
                int x = Math.round(Float.parseFloat(nums[0].trim()));
                int y = Math.round(Float.parseFloat(nums[1].trim()));
                int w = Math.round(Float.parseFloat(nums[2].trim()));
                int h = Math.round(Float.parseFloat(nums[3].trim()));
                list.add(new Zone(what, x, y, w, h, nums.length == 6 ? Math.round(Float.parseFloat(nums[4])) : 100,
                        nums.length == 6 ? Math.round(Float.parseFloat(nums[5])) : 0));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return format(list);
    }

    public static List<Zone> parse(String raw) {
        String c = clean(raw);
        List<Zone> list = new ArrayList<Zone>();
        if (c == null || c.isEmpty()) return list;
        String[] parts = c.split(";");
        for (int i = 0; i < parts.length; i++) {
            String p = parts[i];
            int colon = p.indexOf(':');
            if (colon <= 0) continue;
            String[] nums = p.substring(colon + 1).split(",", -1);
            if (nums.length != 4 && nums.length != 6) continue;
            list.add(new Zone(p.substring(0, colon), Integer.parseInt(nums[0]), Integer.parseInt(nums[1]),
                    Integer.parseInt(nums[2]), Integer.parseInt(nums[3]),
                    nums.length == 6 ? Integer.parseInt(nums[4]) : 100, nums.length == 6 ? Integer.parseInt(nums[5]) : 0));
        }
        return list;
    }

    public static String format(List<Zone> list) {
        if (list == null || list.isEmpty()) return "";
        StringBuilder b = new StringBuilder();
        int n = Math.min(MAX_ZONES, list.size());
        for (int i = 0; i < n; i++) {
            Zone z = list.get(i);
            if (i > 0) b.append(';');
            b.append(z.what).append(':').append(z.x).append(',').append(z.y).append(',').append(z.w).append(',').append(z.h);
            if (z.opacity != 100 || z.feather != 0) b.append(',').append(z.opacity).append(',').append(z.feather);
        }
        return b.toString();
    }

    public static boolean has(String raw, String what) {
        if (raw == null || what == null) return false;
        for (Zone z : parse(raw)) if (what.equals(z.what)) return true;
        return false;
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
