package com.gpi.app.widget;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Offline coordinate map (no tiles): plots farms, fields and pest observations by GPS position. */
public class FieldMapView extends View {
    public static class Pt {
        public final double lat, lon;
        public final int color;
        public final float radiusDp;
        public final String label;
        public Pt(double lat, double lon, int color, float radiusDp, String label) { this.lat = lat; this.lon = lon; this.color = color; this.radiusDp = radiusDp; this.label = label; }
    }

    public interface OnTap { void tap(Pt p); }

    private final List<Pt> pts = new ArrayList<>();
    private final float d;
    private double minLat, maxLat, minLon, maxLon;
    private OnTap onTap;

    public FieldMapView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
    }

    public void setPoints(List<Pt> p) {
        pts.clear();
        pts.addAll(p);
        minLat = minLon = Double.MAX_VALUE;
        maxLat = maxLon = -Double.MAX_VALUE;
        for (Pt x : pts) {
            minLat = Math.min(minLat, x.lat); maxLat = Math.max(maxLat, x.lat);
            minLon = Math.min(minLon, x.lon); maxLon = Math.max(maxLon, x.lon);
        }
        double span = Math.max(maxLat - minLat, maxLon - minLon);
        double padding = Math.max(span * 0.15, 0.0005);
        minLat -= padding; maxLat += padding; minLon -= padding; maxLon += padding;
        invalidate();
    }

    public void setOnTap(OnTap t) { onTap = t; }

    private float px(double lon) { return (float) ((lon - minLon) / (maxLon - minLon)) * getWidth(); }
    private float py(double lat) { return getHeight() - (float) ((lat - minLat) / (maxLat - minLat)) * getHeight(); }

    @Override
    protected void onDraw(Canvas cv) {
        cv.drawColor(0xFFEFF5EC);
        Paint g = new Paint();
        g.setColor(0xFFD5E3D0);
        g.setStrokeWidth(d);
        for (int i = 1; i < 6; i++) {
            cv.drawLine(getWidth() * i / 6f, 0, getWidth() * i / 6f, getHeight(), g);
            cv.drawLine(0, getHeight() * i / 6f, getWidth(), getHeight() * i / 6f, g);
        }
        Paint t = new Paint(Paint.ANTI_ALIAS_FLAG);
        t.setTextSize(11 * d);
        t.setColor(0xFF5F6F62);
        if (pts.isEmpty()) {
            t.setTextSize(14 * d);
            cv.drawText("No located farms or observations yet", 16 * d, getHeight() / 2f, t);
            return;
        }
        cv.drawText(String.format(Locale.US, "%.4f, %.4f", maxLat, minLon), 4 * d, 14 * d, t);
        String br = String.format(Locale.US, "%.4f, %.4f", minLat, maxLon);
        cv.drawText(br, getWidth() - t.measureText(br) - 4 * d, getHeight() - 6 * d, t);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (Pt x : pts) {
            p.setColor(x.color);
            p.setAlpha(x.radiusDp > 12 ? 90 : 255);
            cv.drawCircle(px(x.lon), py(x.lat), x.radiusDp * d, p);
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        if (e.getAction() == MotionEvent.ACTION_UP && onTap != null && !pts.isEmpty()) {
            Pt best = null;
            double bd = Double.MAX_VALUE;
            for (Pt x : pts) {
                double dd = Math.hypot(px(x.lon) - e.getX(), py(x.lat) - e.getY());
                if (dd < bd) { bd = dd; best = x; }
            }
            if (best != null && bd < 40 * d) onTap.tap(best);
        }
        return true;
    }
}
