package com.gpi.app.widget;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * GIS farm map on a bird's-eye photo of the farm (drone, aerial or any overhead picture). Fields are polygons in
 * photo coordinates (0..1 of the photo's width and height), so no GPS or map service is needed. Draws the photo,
 * one thematic layer (each field filled with its colour) and the field names; pinch to zoom, drag to pan, tap a
 * field to select it. In drawing mode each tap adds a corner of a new boundary.
 */
public class FarmMapView extends View {

    /** One field on the map. */
    public static class Area {
        public final long id;
        public final String name, badge;
        public final float[] pts;      // x0, y0, x1, y1, ... in photo coordinates 0..1
        public final int color;        // thematic colour; the fill uses it half transparent
        public Area(long id, String name, String badge, float[] pts, int color) { this.id = id; this.name = name; this.badge = badge; this.pts = pts; this.color = color; }
    }

    public interface OnArea { void tap(Area a); }
    public interface OnChange { void changed(int corners); }
    public interface OnPoint { void point(float x, float y); }

    /** A spot marked on the photo (a screening or a measurement): photo coordinates 0..1 and colour. */
    public static class Mark {
        public final float x, y; public final int color;
        public Mark(float x, float y, int color) { this.x = x; this.y = y; this.color = color; }
    }

    private final float d;
    private Bitmap photo;
    private final List<Area> areas = new ArrayList<>();
    private long selected = -1;
    private OnArea onArea;

    // drawing mode
    private boolean drawing;
    private final List<float[]> draft = new ArrayList<>();
    private OnChange onChange;

    // point mode: a tap places one mark (where pests were found), in photo coordinates 0..1
    private OnPoint onPoint;
    private float[] pin;
    private final List<Mark> marks = new ArrayList<>();
    private float[] fit;   // polygon to frame when the view gets its size

    // view transform: photo pixels -> screen
    private final Matrix m = new Matrix();
    private final Matrix inv = new Matrix();
    private float zoom = 1f;
    private final ScaleGestureDetector scaler;
    private final GestureDetector gestures;

    private final List<RectF> placed = new ArrayList<>();
    // drawing objects made once, not on every frame: the plain sheet (no photo yet) and the boxes of record marks
    private final RectF sheet = new RectF(), sheetShaderRect = new RectF();
    private final Paint sheetPaint = new Paint(), sheetGrid = new Paint();
    private final List<RectF> markBoxes = new ArrayList<>();
    private final List<Area> order = new ArrayList<>();
    private final RectF cornerTag = new RectF();
    private final java.util.Comparator<Area> bySelectedThenSize = (p, q) -> p.id == selected ? -1 : q.id == selected ? 1 : Double.compare(share(p.pts), share(q.pts));

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            text = new Paint(Paint.ANTI_ALIAS_FLAG), pill = new Paint(Paint.ANTI_ALIAS_FLAG), bmp = new Paint(Paint.FILTER_BITMAP_FLAG);

    public FarmMapView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        text.setTextSize(12 * d);
        text.setFakeBoldText(true);
        scaler = new ScaleGestureDetector(c, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override public boolean onScale(ScaleGestureDetector s) {
                float f = Math.max(1f / zoom, Math.min(8f / zoom, s.getScaleFactor()));
                zoom *= f;
                m.postScale(f, f, s.getFocusX(), s.getFocusY());
                clamp();
                invalidate();
                return true;
            }
        });
        gestures = new GestureDetector(c, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDown(MotionEvent e) { return true; }
            @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                m.postTranslate(-dx, -dy);
                clamp();
                invalidate();
                return true;
            }
            @Override public boolean onSingleTapUp(MotionEvent e) { performClick(); tap(e.getX(), e.getY()); return true; }
            @Override public boolean onDoubleTap(MotionEvent e) { reset(); return true; }
        });
    }

    // ------------------------------------------------------------------ data

    public void setPhoto(Bitmap b) { photo = b; reset(); }
    public boolean hasPhoto() { return photo != null; }

    public void setAreas(List<Area> a) { areas.clear(); areas.addAll(a); invalidate(); }
    public void setSelected(long id) { selected = id; invalidate(); }
    public void setOnArea(OnArea cb) { onArea = cb; }

    public void startDrawing(OnChange cb) { drawing = true; draft.clear(); onChange = cb; invalidate(); }
    public void stopDrawing() { drawing = false; draft.clear(); invalidate(); }
    public boolean isDrawing() { return drawing; }

    /** Each tap moves the mark to that spot of the photo. */
    public void startPointing(OnPoint cb) { onPoint = cb; invalidate(); }
    public void setPin(Float x, Float y) { pin = x == null || y == null ? null : new float[]{x, y}; invalidate(); }
    public void setMarks(List<Mark> m) { marks.clear(); marks.addAll(m); invalidate(); }
    /** Frames this polygon (photo coordinates) instead of the whole photo, e.g. the field being screened. */
    public void fitTo(float[] pts) { fit = pts != null && pts.length >= 6 ? pts : null; reset(); }
    public void undoCorner() { if (!draft.isEmpty()) draft.remove(draft.size() - 1); if (onChange != null) onChange.changed(draft.size()); invalidate(); }
    /** Corners drawn so far, x0, y0, x1, y1, ... in photo coordinates 0..1. */
    public float[] draft() {
        float[] out = new float[draft.size() * 2];
        for (int i = 0; i < draft.size(); i++) { out[2 * i] = draft.get(i)[0]; out[2 * i + 1] = draft.get(i)[1]; }
        return out;
    }

    // ------------------------------------------------------------------ geometry

    private float pw() { return photo != null ? photo.getWidth() : 1600; }
    private float ph() { return photo != null ? photo.getHeight() : 1000; }

    /** Whole photo fitted in the view. */
    private void reset() {
        m.reset();
        zoom = 1f;
        int w = getWidth(), h = getHeight();
        if (w > 0 && h > 0) {
            float s = Math.min(w / pw(), h / ph());
            m.postScale(s, s);
            m.postTranslate((w - pw() * s) / 2, (h - ph() * s) / 2);
            if (fit != null) {
                float x0 = 1, y0 = 1, x1 = 0, y1 = 0;
                for (int i = 0; i < fit.length / 2; i++) { x0 = Math.min(x0, fit[2 * i]); x1 = Math.max(x1, fit[2 * i]); y0 = Math.min(y0, fit[2 * i + 1]); y1 = Math.max(y1, fit[2 * i + 1]); }
                float bw = Math.max(0.02f, x1 - x0) * pw() * s, bh = Math.max(0.02f, y1 - y0) * ph() * s;
                float f = Math.max(1f, Math.min(6f, Math.min(w / bw, h / bh) * 0.7f));
                float[] c = {(x0 + x1) / 2 * pw(), (y0 + y1) / 2 * ph()};
                m.mapPoints(c);
                m.postScale(f, f, c[0], c[1]);
                m.postTranslate(w / 2f - c[0], h / 2f - c[1]);
                zoom = f;
                clamp();
            }
        }
        invalidate();
    }

    /** Keeps the photo on screen: it cannot be dragged away entirely. */
    private void clamp() {
        RectF r = new RectF(0, 0, pw(), ph());
        m.mapRect(r);
        float dx = 0, dy = 0, w = getWidth(), h = getHeight();
        if (r.width() <= w) dx = (w - r.width()) / 2 - r.left; else if (r.left > 0) dx = -r.left; else if (r.right < w) dx = w - r.right;
        if (r.height() <= h) dy = (h - r.height()) / 2 - r.top; else if (r.top > 0) dy = -r.top; else if (r.bottom < h) dy = h - r.bottom;
        m.postTranslate(dx, dy);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); reset(); }

    private float[] toScreen(float nx, float ny) { float[] p = {nx * pw(), ny * ph()}; m.mapPoints(p); return p; }

    private float[] toPhoto(float sx, float sy) {
        m.invert(inv);
        float[] p = {sx, sy};
        inv.mapPoints(p);
        return new float[]{p[0] / pw(), p[1] / ph()};
    }

    private static boolean inside(float[] poly, float x, float y) {
        boolean in = false;
        for (int i = 0, j = poly.length / 2 - 1; i < poly.length / 2; j = i++) {
            float xi = poly[2 * i], yi = poly[2 * i + 1], xj = poly[2 * j], yj = poly[2 * j + 1];
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) in = !in;
        }
        return in;
    }

    /** Area-weighted centre of a polygon (falls back to the corner average for degenerate shapes). */
    public static float[] centre(float[] p) {
        double a = 0, cx = 0, cy = 0;
        int n = p.length / 2;
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            double cr = p[2 * i] * p[2 * j + 1] - p[2 * j] * p[2 * i + 1];
            a += cr; cx += (p[2 * i] + p[2 * j]) * cr; cy += (p[2 * i + 1] + p[2 * j + 1]) * cr;
        }
        if (Math.abs(a) < 1e-9) {
            float sx = 0, sy = 0;
            for (int i = 0; i < n; i++) { sx += p[2 * i]; sy += p[2 * i + 1]; }
            return new float[]{sx / Math.max(1, n), sy / Math.max(1, n)};
        }
        return new float[]{(float) (cx / (3 * a)), (float) (cy / (3 * a))};
    }

    /** Share of the photo the polygon covers (0..1). */
    public static double share(float[] p) {
        double a = 0;
        int n = p.length / 2;
        for (int i = 0; i < n; i++) { int j = (i + 1) % n; a += p[2 * i] * p[2 * j + 1] - p[2 * j] * p[2 * i + 1]; }
        return Math.abs(a) / 2;
    }

    private void tap(float sx, float sy) {
        float[] q = toPhoto(sx, sy);
        if (onPoint != null) {
            if (q[0] < 0 || q[0] > 1 || q[1] < 0 || q[1] > 1) return;
            pin = q;
            onPoint.point(q[0], q[1]);
            invalidate();
            return;
        }
        if (drawing) {
            if (q[0] < 0 || q[0] > 1 || q[1] < 0 || q[1] > 1) return;
            draft.add(q);
            if (onChange != null) onChange.changed(draft.size());
            invalidate();
            return;
        }
        // smallest field under the finger wins (a plot inside a larger block)
        Area best = null;
        double bestShare = Double.MAX_VALUE;
        for (Area a : areas) {
            if (a.pts.length >= 6 && inside(a.pts, q[0], q[1])) {
                double s = share(a.pts);
                if (s < bestShare) { bestShare = s; best = a; }
            }
        }
        if (best != null) selected = best.id;
        invalidate();
        if (onArea != null) onArea.tap(best);
    }

    /** A tap on the map counts as a click for accessibility services (the field under it is chosen in tap()). */
    @Override
    public boolean performClick() { return super.performClick(); }

    @SuppressLint("ClickableViewAccessibility")   // performClick() is called for a tap, in onSingleTapUp
    @Override
    public boolean onTouchEvent(MotionEvent e) {
        getParent().requestDisallowInterceptTouchEvent(true);   // the map pans and zooms; the page does not scroll under it
        scaler.onTouchEvent(e);
        if (!scaler.isInProgress()) gestures.onTouchEvent(e);
        return true;
    }

    // ------------------------------------------------------------------ drawing

    private Path path(float[] pts, boolean close) {
        Path p = new Path();
        for (int i = 0; i < pts.length / 2; i++) {
            float[] s = toScreen(pts[2 * i], pts[2 * i + 1]);
            if (i == 0) p.moveTo(s[0], s[1]); else p.lineTo(s[0], s[1]);
        }
        if (close) p.close();
        return p;
    }

    @Override
    protected void onDraw(Canvas cv) {
        cv.drawColor(0xFF1F2A22);
        if (photo != null) {
            cv.drawBitmap(photo, m, bmp);
        } else {
            // no photo yet: a plain field-green sheet with a light grid stands in for it
            RectF r = sheet;
            r.set(0, 0, pw(), ph());
            m.mapRect(r);
            if (!r.equals(sheetShaderRect)) {               // a new gradient only when the sheet moved or zoomed
                sheetPaint.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom, 0xFFDDEBD8, 0xFFC8DEC2, Shader.TileMode.CLAMP));
                sheetShaderRect.set(r);
            }
            cv.drawRect(r, sheetPaint);
            Paint gl = sheetGrid;
            gl.setColor(0x33FFFFFF);
            gl.setStrokeWidth(d);
            for (int i = 1; i < 10; i++) {
                float x = r.left + r.width() * i / 10f, y = r.top + r.height() * i / 10f;
                cv.drawLine(x, r.top, x, r.bottom, gl);
                cv.drawLine(r.left, y, r.right, y, gl);
            }
        }
        for (Area a : areas) {
            if (a.pts.length < 6) continue;
            Path p = path(a.pts, true);
            boolean sel = a.id == selected;
            fill.setColor(a.color);
            fill.setAlpha(sel ? 150 : 105);
            cv.drawPath(p, fill);
            line.setColor(sel ? Color.WHITE : a.color);
            line.setStrokeWidth((sel ? 3.5f : 2f) * d);
            cv.drawPath(p, line);
        }
        // labels on top of every field: kept on screen, a label that would cover another moves up on a leader
        // line, and if there is still no room the field shows a dot in its colour (tap it for the details)
        placed.clear();
        int marksUsed = 0;
        cornerTag.set(0, 0, 150 * d, 40 * d);
        placed.add(cornerTag);                              // the layer name in the corner
        // marks of earlier records under the labels; the labels keep clear of them
        for (Mark k : marks) {
            float[] ms = toScreen(k.x, k.y);
            pill.setColor(Color.WHITE);
            cv.drawCircle(ms[0], ms[1], 6.5f * d, pill);
            pill.setColor(k.color);
            cv.drawCircle(ms[0], ms[1], 4.5f * d, pill);
            if (markBoxes.size() <= marksUsed) markBoxes.add(new RectF());
            RectF box = markBoxes.get(marksUsed++);
            box.set(ms[0] - 7 * d, ms[1] - 7 * d, ms[0] + 7 * d, ms[1] + 7 * d);
            placed.add(box);
        }
        order.clear();
        order.addAll(areas);
        java.util.Collections.sort(order, bySelectedThenSize);
        for (Area a : order) {
            if (a.pts.length < 6) continue;
            float[] c = centre(a.pts);
            float[] s = toScreen(c[0], c[1]);
            RectF r = null;
            for (int k = 0; k < Farm3DView.SLOTS.length / 2 && r == null; k++) {
                RectF t = labelRect(s[0] + Farm3DView.SLOTS[2 * k] * d, s[1] + Farm3DView.SLOTS[2 * k + 1] * d, a.name, a.badge);
                boolean free = true;
                for (RectF q : placed) if (RectF.intersects(q, t)) { free = false; break; }
                if (free) r = t;
            }
            if (r == null) {
                pill.setColor(Color.WHITE);
                cv.drawCircle(s[0], s[1], 5 * d, pill);
                pill.setColor(a.color);
                cv.drawCircle(s[0], s[1], 3.5f * d, pill);
                continue;
            }
            placed.add(r);
            Farm3DView.leader(cv, line, r, s[0], s[1], d);
            label(cv, r, a.name, a.badge, a.color);
        }
        if (drawing && !draft.isEmpty()) {
            float[] pts = draft();
            line.setColor(0xFFFFD54F);
            line.setStrokeWidth(2.5f * d);
            cv.drawPath(path(pts, pts.length >= 6), line);
            fill.setColor(0xFFFFD54F);
            fill.setAlpha(255);
            for (int i = 0; i < pts.length / 2; i++) {
                float[] s = toScreen(pts[2 * i], pts[2 * i + 1]);
                cv.drawCircle(s[0], s[1], 5 * d, fill);
            }
        }
        if (pin != null) drawPin(cv, toScreen(pin[0], pin[1]));
        if (zoom > 1.01f) {
            text.setColor(Color.WHITE);
            String z = String.format(java.util.Locale.US, "%.1f×", zoom);
            cv.drawText(z, getWidth() - text.measureText(z) - 8 * d, 18 * d, text);
        }
    }

    /** A map pin whose point is at p. */
    private void drawPin(Canvas cv, float[] p) {
        float r = 9 * d, cy = p[1] - 2.2f * r;
        Path pth = new Path();
        pth.moveTo(p[0], p[1]);
        pth.lineTo(p[0] - r * 0.75f, cy + r * 0.6f);
        pth.lineTo(p[0] + r * 0.75f, cy + r * 0.6f);
        pth.close();
        pill.setColor(0xFFD32F2F);
        cv.drawPath(pth, pill);
        cv.drawCircle(p[0], cy, r, pill);
        pill.setColor(Color.WHITE);
        cv.drawCircle(p[0], cy, r * 0.42f, pill);
    }

    private RectF labelRect(float x, float y, String name, String badge) {
        text.setTextSize(12 * d);
        float w = text.measureText(name) + (badge == null ? 0 : text.measureText(badge) + 10 * d) + 14 * d, h = 22 * d;
        float left = Math.max(4 * d, Math.min(getWidth() - 4 * d - w, x - w / 2));
        return new RectF(left, y - h / 2, left + w, y + h / 2);
    }

    private void label(Canvas cv, RectF r, String name, String badge, int color) {
        text.setTextSize(12 * d);
        float bw = badge == null ? 0 : text.measureText(badge) + 10 * d;
        float h = r.height(), y = r.centerY();
        pill.setColor(0xE6FFFFFF);
        cv.drawRoundRect(r, h / 2, h / 2, pill);
        text.setColor(0xFF15201A);
        cv.drawText(name, r.left + 7 * d, y + 4.2f * d, text);
        if (badge != null) {
            RectF b = new RectF(r.right - bw - 3 * d, r.top + 3 * d, r.right - 3 * d, r.bottom - 3 * d);
            pill.setColor(color);
            cv.drawRoundRect(b, b.height() / 2, b.height() / 2, pill);
            text.setColor(Color.WHITE);
            cv.drawText(badge, b.left + 5 * d, y + 4.2f * d, text);
        }
    }
}
