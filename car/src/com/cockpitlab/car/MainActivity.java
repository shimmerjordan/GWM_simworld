package com.cockpitlab.car;

import android.app.Activity;
import android.content.Context;
import android.graphics.Canvas;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;

import com.cockpitlab.core.Cockpit;

/** 中控界面。内容全部由核心画，这里只负责转交画布和触摸。 */
public final class MainActivity extends Activity {
    private CenterView view;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Cockpit c = App.of(this).cockpit();
        App.of(this).wake(null);
        view = new CenterView(this, c);
        setContentView(view);
    }

    @Override protected void onStart() {
        super.onStart();
        // 服务可能在后台自己退出过，这时要接上新的一套
        Cockpit c = App.of(this).cockpit();
        if (view.c != c) { view = new CenterView(this, c); setContentView(view); }
        App.of(this).wake(null);
        App.of(this).platform().activity = this;
        view.invalidate();
    }

    @Override protected void onStop() {
        super.onStop();
        AndroidPlatform p = App.of(this).platform();
        if (p != null && p.activity == this) p.activity = null;
    }

    @Override public void onBackPressed() {
        Cockpit c = App.of(this).cockpit();
        if (c.ui.page().equals("project")) moveTaskToBack(true);
        else { c.ui.go("project"); view.invalidate(); }
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] r) {
        // 结果是空的，说明弹窗被打断了，没有真的回答
        if (App.of(this).running()) App.of(this).sources().permission(code, r.length > 0);
    }

    private static final class CenterView extends View {
        private final AGfx g = new AGfx();
        final Cockpit c;

        CenterView(Context ctx, Cockpit c) { super(ctx); this.c = c; }

        @Override protected void onDraw(Canvas canvas) {
            c.ui.draw(g.on(canvas), getWidth(), getHeight());
            // 采集时屏幕别自己灭
            if (getKeepScreenOn() != c.cap.busy()) setKeepScreenOn(c.cap.busy());
            long wait = c.ui.idle();
            if (wait <= 16) postInvalidateOnAnimation(); else postInvalidateDelayed(wait);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            int t = a == MotionEvent.ACTION_DOWN ? 0 : a == MotionEvent.ACTION_MOVE ? 1 : a == MotionEvent.ACTION_UP ? 2 : a == MotionEvent.ACTION_CANCEL ? 3 : -1;
            if (t < 0) return false;
            c.ui.touch(t, e.getX(), e.getY());
            invalidate();
            return true;
        }
    }
}
