package com.cockpitlab.car;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Shader;
import android.widget.FrameLayout;

/** 只对这一层做透明和羽化，下面的原厂内容和邻近区域保持原样。 */
final class ZoneLayer extends FrameLayout {
    private final float edge;
    private final Paint mask = new Paint();
    private Shader across, down;

    ZoneLayer(Context context, float opacity, float feather) {
        super(context);
        setAlpha(Math.max(0, Math.min(100, opacity)) / 100f);
        edge = Math.max(0, Math.min(50, feather)) / 100f;
        mask.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
    }

    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        if (edge <= 0 || w == 0 || h == 0) return;
        float d = Math.min(w, h) * edge;
        int[] colors = {Color.TRANSPARENT, Color.BLACK, Color.BLACK, Color.TRANSPARENT};
        across = new LinearGradient(0, 0, w, 0, colors, new float[]{0, d / w, 1 - d / w, 1}, Shader.TileMode.CLAMP);
        down = new LinearGradient(0, 0, 0, h, colors, new float[]{0, d / h, 1 - d / h, 1}, Shader.TileMode.CLAMP);
    }

    @Override protected void dispatchDraw(Canvas canvas) {
        if (across == null) { super.dispatchDraw(canvas); return; }
        int w = getWidth(), h = getHeight(), count = canvas.saveLayer(0, 0, w, h, null);
        super.dispatchDraw(canvas);
        mask.setShader(across);
        canvas.drawRect(0, 0, w, h, mask);
        mask.setShader(down);
        canvas.drawRect(0, 0, w, h, mask);
        canvas.restoreToCount(count);
    }
}
