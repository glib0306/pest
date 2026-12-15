package com.gpi.app.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Semicircular risk gauge: Low / Moderate / High / Critical. value 0..1. */
public class GaugeView extends View {
    private float value = 0;
    private final float d;

    public GaugeView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
    }

    public void setValue(float v) { value = Math.max(0, Math.min(1, v)); invalidate(); }

    // drawing objects made once, not on every frame
    private static final int[] COLORS = {0xFF43A047, 0xFFFBC02D, 0xFFF57C00, 0xFFD32F2F};
    private final RectF oval = new RectF();
    private final Paint arc = new Paint(Paint.ANTI_ALIAS_FLAG), needle = new Paint(Paint.ANTI_ALIAS_FLAG);

    @Override
    protected void onDraw(Canvas cv) {
        float w = getWidth(), h = getHeight();
        float stroke = 16 * d;
        float r = Math.min(w / 2, h) - stroke;
        float cx = w / 2, cy = h - 6 * d;
        oval.set(cx - r, cy - r, cx + r, cy + r);
        arc.setStyle(Paint.Style.STROKE);
        arc.setStrokeWidth(stroke);
        for (int i = 0; i < 4; i++) {
            arc.setColor(COLORS[i]);
            cv.drawArc(oval, 180 + i * 45 + 1, 43, false, arc);
        }
        double ang = Math.PI + value * Math.PI;
        Paint n = needle;
        n.setColor(com.gpi.app.core.Ui.TEXT);
        n.setStrokeWidth(4 * d);
        n.setStrokeCap(Paint.Cap.ROUND);
        cv.drawLine(cx, cy, cx + (float) Math.cos(ang) * (r - stroke), cy + (float) Math.sin(ang) * (r - stroke), n);
        cv.drawCircle(cx, cy, 7 * d, n);
    }
}
