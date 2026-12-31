package com.cockpitlab.car;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** 普通任务内页面，只接本次系统授权的返回值。取消或没有授权数据就结束。 */
public final class MapConsentActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        App app = App.of(this);
        if (!app.running()) { finish(); return; }
        if (state == null) {
            MapCast cast = app.platform().cast;
            try {
                startActivityForResult(cast.consent(), MapCast.ASK);
            } catch (RuntimeException e) {
                cast.failed("系统无法打开录屏确认框", e);
                finish();
            }
        }
    }

    @Override protected void onActivityResult(int code, int result, Intent data) {
        super.onActivityResult(code, result, data);
        App app = App.of(this);
        if (code == MapCast.ASK && app.running()) app.platform().cast.answer(result, data);
        finish();
    }
}
