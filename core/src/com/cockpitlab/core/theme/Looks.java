package com.cockpitlab.core.theme;

import com.cockpitlab.core.json.Json;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 网页画面有哪些主题，给手机应用列出来选。名字和 web/js/center.js 里的一样，测试会核对。 */
public final class Looks {
    private static final String[] CLUSTER = {"titan", "出击", "rouge", "红夜", "rider", "夜骑", "photo", "自选背景", "offroad", "越野", "cat", "萌猫", "race", "赛道", "gt", "跑车", "mecha", "机甲", "neon", "霓虹", "jade", "国风", "retro", "复古",
            "swiss", "平面", "stock", "原厂加 3D"};
    private static final String[] HUD = {"clean", "清晰", "mini", "极简", "race", "赛道", "mecha", "机甲", "cat", "萌猫", "jade", "国风", "trail", "越野"};
    private static final String[] NAV = {"off", "不显示", "turn", "转向提示", "map", "地图画面"};

    private static final String[] PHOTO_SRC = {"one", "一张图片", "list", "图片视频轮播"};
    private static final String[] PHOTO_SKIN = {"dial", "圆表", "armor", "机甲框", "ring", "红圈表", "arc", "大弧表"};

    private static final String[] PAINT = {"", "跟车型", "#f1f2f3", "白", "#17191b", "黑", "#8b9197", "灰", "#4a5a48", "军绿", "#b9a27a", "沙", "#2c4a6e", "蓝", "#8e1f1c", "红", "#d9731f", "橙", "#e8b7c4", "粉"};
    private static final String[] WRAP = {"full", "整车", "tile", "平铺", "door", "车门", "hood", "机盖"};

    private Looks() { }

    /** 键和画面设置里的一样：theme 仪表主题，photoSrc、photoSkin 自选背景用什么和表的样式，hud HUD 样式，clusterNav、hudNav 导航怎么显示，paint 车身颜色，wrapHow 车衣怎么贴，clusterItems、hudItems 自定义区域可放什么 */
    public static Map<String, Object> all() {
        return Json.map("theme", list(CLUSTER), "photoSrc", list(PHOTO_SRC), "photoSkin", list(PHOTO_SKIN), "hud", list(HUD), "clusterNav", list(NAV), "hudNav", list(NAV),
                "paint", list(PAINT), "wrapHow", list(WRAP), "clusterItems", ClusterZones.itemList(), "hudItems", HudZones.itemList());
    }

    private static List<Object> list(String[] a) {
        List<Object> l = new ArrayList<Object>();
        for (int i = 0; i < a.length; i += 2) l.add(Json.map("id", a[i], "name", a[i + 1]));
        return l;
    }
}
