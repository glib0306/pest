package com.gpi.app.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Minimal offline time-series line chart. */
public class LineChartView extends View {
    public static class Series {
        public final String name;
        public final int color;
        public final List<long[]> pts = new ArrayList<>(); // {time ms, value*100}
        public Series(String n, int c) { name = n; color = c; }
        public void add(long t, double v) { if (!Double.isNaN(v)) pts.add(new long[]{t, Math.round(v * 100)}); }
    }

    private final List<Series> series = new ArrayList<>();
    private final float d;
    private String empty = "No data in this period";
    private boolean fixedRange;
    private double fixMin, fixMax;

    public LineChartView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
    }

    public void setSeries(List<Series> s) { series.clear(); series.addAll(s); invalidate(); }
    public void setEmptyText(String s) { empty = s; }
    public void setRange(double min, double max) { fixedRange = true; fixMin = min; fixMax = max; }

    // drawing objects made once, not on every frame
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG), grid = new Paint(), stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final SimpleDateFormat dayFmt = new SimpleDateFormat("dd/MM", Locale.US), timeFmt = new SimpleDateFormat("HH:mm", Locale.US);
    private final Date date = new Date();

    @Override
    protected void onDraw(Canvas cv) {
        Paint p = text;
        p.setTextSize(11 * d);
        float L = 38 * d, R = getWidth() - 10 * d, T = 30 * d, B = getHeight() - 24 * d;
        long minT = Long.MAX_VALUE, maxT = Long.MIN_VALUE;
        double minV = Double.MAX_VALUE, maxV = -Double.MAX_VALUE;
        for (Series s : series) for (long[] pt : s.pts) {
            minT = Math.min(minT, pt[0]); maxT = Math.max(maxT, pt[0]);
            minV = Math.min(minV, pt[1] / 100.0); maxV = Math.max(maxV, pt[1] / 100.0);
        }
        // legend
        float lx = L;
        for (Series s : series) {
            p.setColor(s.color);
            cv.drawRect(lx, 8 * d, lx + 12 * d, 20 * d, p);
            p.setColor(com.gpi.app.core.Ui.TEXT);
            cv.drawText(s.name, lx + 16 * d, 18 * d, p);
            lx += p.measureText(s.name) + 30 * d;
        }
        if (minT == Long.MAX_VALUE) {
            p.setColor(com.gpi.app.core.Ui.MUTED);
            p.setTextSize(14 * d);
            cv.drawText(empty, L, (T + B) / 2, p);
            return;
        }
        if (fixedRange) { minV = Math.min(minV, fixMin); maxV = Math.max(maxV, fixMax); }
        if (maxV - minV < 1) { maxV += 1; minV -= 1; }
        double pad = (maxV - minV) * 0.08;
        minV -= pad; maxV += pad;
        if (maxT == minT) { maxT += 60000; minT -= 60000; }
        // grid
        Paint g = grid;
        g.setColor(com.gpi.app.core.Ui.BORDER);
        g.setStrokeWidth(d);
        p.setColor(com.gpi.app.core.Ui.MUTED);
        for (int i = 0; i <= 4; i++) {
            float y = B - (B - T) * i / 4f;
            cv.drawLine(L, y, R, y, g);
            cv.drawText(String.format(Locale.US, "%.0f", minV + (maxV - minV) * i / 4), 4 * d, y + 4 * d, p);
        }
        SimpleDateFormat f = maxT - minT > 2 * 86400000L ? dayFmt : timeFmt;
        for (int i = 0; i <= 3; i++) {
            long t = minT + (maxT - minT) * i / 3;
            float x = L + (R - L) * i / 3f;
            date.setTime(t);
            String s = f.format(date);
            cv.drawText(s, Math.min(x - p.measureText(s) / 2, R - p.measureText(s)), getHeight() - 6 * d, p);
        }
        for (Series s : series) {
            if (s.pts.isEmpty()) continue;
            Paint lp = stroke;
            lp.setColor(s.color);
            lp.setStyle(Paint.Style.STROKE);
            lp.setStrokeWidth(2.2f * d);
            path.reset();
            boolean first = true;
            for (long[] pt : s.pts) {
                float x = L + (float) ((pt[0] - minT) / (double) (maxT - minT)) * (R - L);
                float y = B - (float) ((pt[1] / 100.0 - minV) / (maxV - minV)) * (B - T);
                if (first) { path.moveTo(x, y); first = false; } else path.lineTo(x, y);
            }
            cv.drawPath(path, lp);
            if (s.pts.size() < 60) {
                lp.setStyle(Paint.Style.FILL);
                for (long[] pt : s.pts) {
                    float x = L + (float) ((pt[0] - minT) / (double) (maxT - minT)) * (R - L);
                    float y = B - (float) ((pt[1] / 100.0 - minV) / (maxV - minV)) * (B - T);
                    cv.drawCircle(x, y, 3 * d, lp);
                }
            }
        }
    }
}
