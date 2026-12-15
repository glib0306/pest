package com.gpi.app.widget;

import android.animation.ValueAnimator;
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
import android.util.LongSparseArray;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 3D view of the farm map (SRS 11): the bird's-eye photo lies on the ground as a slab, and every drawn field stands
 * on it as a block whose colour and height show the chosen layer (higher = more pest pressure, higher forecast risk
 * or more treatments). Same photo coordinates as {@link FarmMapView}; no GPS, elevation data or internet.
 * Rendering is a small perspective projection on a Canvas: the photo is placed with a homography
 * (Matrix.setPolyToPoly), blocks are drawn far to near with back walls culled and simple directional shading.
 * Gestures: one finger moves the map, pinch zooms, two fingers twist to rotate and slide up or down to tilt,
 * double-tap resets, the compass turns north up.
 */
public class Farm3DView extends View {

    public interface OnArea { void tap(FarmMapView.Area a); }

    private static final float NEAR = 0.02f, HMAX = 0.085f, SLAB = 0.025f;
    private static final float MIN_PITCH = 18, MAX_PITCH = 89, MIN_DIST = 0.3f, MAX_DIST = 3.2f;
    /** Label positions tried in turn (dx, dy in dp from the anchor): on it, above, below, then to the sides. */
    static final float[] SLOTS = {0, 0, 0, -26, 0, 26, 0, -52, 0, 52, -60, 0, 60, 0, -60, -26, 60, -26, -60, 26, 60, 26, 0, -78, 0, 78,
            -110, 0, 110, 0, -110, -52, 110, -52, -110, 52, 110, 52, 0, -104};
    private static final float HOME_YAW = -18, HOME_PITCH = 52, HOME_DIST = 1.15f;

    private final float d;
    private Bitmap photo;
    private final List<FarmMapView.Area> areas = new ArrayList<>();
    private final List<FarmMapView.Mark> marks = new ArrayList<>();
    private final LongSparseArray<Float> heights = new LongSparseArray<>();
    private long selected = -1;
    private OnArea onArea;
    private boolean intro = true;

    // camera orbiting a target point on the ground
    private float yaw = HOME_YAW, pitch = HOME_PITCH, dist = HOME_DIST, tx, tz;
    private float camX, camY, camZ, rx, rz, ux, uy, uz, fx, fy, fz, focal, ox, oy;
    private ValueAnimator anim;

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG),
            text = new Paint(Paint.ANTI_ALIAS_FLAG), pill = new Paint(Paint.ANTI_ALIAS_FLAG), bmp = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Matrix mat = new Matrix(), gradM = new Matrix();
    private final LinearGradient skyShader = new LinearGradient(0, 0, 0, 1, 0xFF9CC3DD, 0xFFDDE8E2, Shader.TileMode.CLAMP),
            hazeShader = new LinearGradient(0, 0, 0, 1, 0xFF8FA58C, 0xFF22301F, Shader.TileMode.CLAMP);
    private final Paint sky = new Paint(), haze = new Paint();
    private final float[] src = new float[8], dst = new float[8], pr = new float[3];

    /** One face ready to draw: projected outline, depth for sorting, colour, and the field it belongs to. */
    private static final class Face {
        final float[] xy; final float depth; final int color; final FarmMapView.Area area; final boolean roof;
        Face(float[] xy, float depth, int color, FarmMapView.Area area, boolean roof) { this.xy = xy; this.depth = depth; this.color = color; this.area = area; this.roof = roof; }
    }
    private final List<Face> drawn = new ArrayList<>();

    public Farm3DView(Context c) {
        super(c);
        d = c.getResources().getDisplayMetrics().density;
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeJoin(Paint.Join.ROUND);
        text.setTextSize(12 * d);
        text.setFakeBoldText(true);
        slop = ViewConfiguration.get(c).getScaledTouchSlop();
        sky.setShader(skyShader);
        haze.setShader(hazeShader);
    }

    // ------------------------------------------------------------------ data

    public void setPhoto(Bitmap b) { photo = b; invalidate(); }
    public boolean hasPhoto() { return photo != null; }
    /** Fields, and for each field id a height from 0 (flat) to 1 (highest). */
    public void setAreas(List<FarmMapView.Area> a, LongSparseArray<Float> h) { areas.clear(); areas.addAll(a); heights.clear(); for (int i = 0; i < h.size(); i++) heights.put(h.keyAt(i), h.valueAt(i)); invalidate(); }
    public void setSelected(long id) { selected = id; invalidate(); }
    /** Spots marked on the photo (screenings, measurements), drawn as small pins standing on the ground. */
    public void setMarks(List<FarmMapView.Mark> m) { marks.clear(); marks.addAll(m); invalidate(); }
    public void setOnArea(OnArea cb) { onArea = cb; }

    private float depthH() { return photo != null ? (float) photo.getHeight() / photo.getWidth() : 0.62f; }

    // ------------------------------------------------------------------ camera and projection

    private void camera() {
        double p = Math.toRadians(pitch), y = Math.toRadians(yaw);
        float dx = (float) (Math.cos(p) * Math.sin(y)), dy = (float) Math.sin(p), dz = (float) (Math.cos(p) * Math.cos(y));
        camX = tx + dist * dx; camY = dist * dy; camZ = tz + dist * dz;
        fx = -dx; fy = -dy; fz = -dz;
        float rl = (float) Math.hypot(fz, fx);
        rx = -fz / rl; rz = fx / rl;                       // right = forward × up (horizontal)
        ux = -rz * fy; uy = rz * fx - rx * fz; uz = rx * fy; // up = right × forward
        focal = Math.min(getWidth(), getHeight() * 1.4f) * 1.15f;
        ox = getWidth() / 2f; oy = getHeight() * 0.52f;
    }

    /** Projects a world point; pr = {screen x, screen y, depth}. False if it is behind the camera. */
    private boolean project(float x, float y, float z) {
        float dx = x - camX, dy = y - camY, dz = z - camZ;
        float zc = dx * fx + dy * fy + dz * fz;
        if (zc < NEAR) return false;
        pr[0] = ox + focal * (dx * rx + dz * rz) / zc;
        pr[1] = oy - focal * (dx * ux + dy * uy + dz * uz) / zc;
        pr[2] = zc;
        return true;
    }

    private float wx(float u) { return u - 0.5f; }
    private float wz(float v) { return (v - 0.5f) * depthH(); }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        if (intro && w > 0) {   // a short fly-in from the top view shows that the map is 3D
            intro = false;
            pitch = MAX_PITCH; yaw = 0; dist = HOME_DIST * 1.15f;
            animateTo(HOME_YAW, HOME_PITCH, HOME_DIST, 0, 0, 1100);
        }
    }

    @Override
    protected void onDraw(Canvas cv) {
        if (getWidth() == 0) return;
        camera();
        // sky above the horizon, dark ground below it
        float horizon = oy - focal * (float) Math.tan(Math.toRadians(pitch));
        cv.drawColor(0xFF22301F);
        if (horizon > 0) {   // unit gradients stretched to the horizon, so nothing is allocated per frame
            gradM.setScale(1, horizon);
            skyShader.setLocalMatrix(gradM);
            cv.drawRect(0, 0, getWidth(), horizon, sky);
            gradM.setScale(1, 60 * d);
            gradM.postTranslate(0, horizon);
            hazeShader.setLocalMatrix(gradM);
            cv.drawRect(0, horizon, getWidth(), horizon + 60 * d, haze);
        }
        float H = depthH();
        drawSlab(cv, H);
        drawGround(cv, H);
        drawFields(cv);
        drawCompass(cv);
    }

    /** The visible sides of the photo slab, so the farm reads as a model on a table. */
    private void drawSlab(Canvas cv, float H) {
        float[][] c = {{-0.5f, -H / 2}, {0.5f, -H / 2}, {0.5f, H / 2}, {-0.5f, H / 2}};
        for (int i = 0; i < 4; i++) {
            float[] a = c[i], b = c[(i + 1) % 4];
            float nx = b[1] - a[1], nz = -(b[0] - a[0]);           // outward normal of this side
            float mx = (a[0] + b[0]) / 2, mz = (a[1] + b[1]) / 2;
            if ((camX - mx) * nx + (camZ - mz) * nz <= 0) continue;
            float[] q = quad(a[0], 0, a[1], b[0], 0, b[1], b[0], -SLAB, b[1], a[0], -SLAB, a[1]);
            if (q == null) continue;
            fill.setColor(i % 2 == 0 ? 0xFF5D4632 : 0xFF4A3828);
            cv.drawPath(path(q), fill);
        }
    }

    private void drawGround(Canvas cv, float H) {
        if (photo == null) {
            float[] q = quad(-0.5f, 0, -H / 2, 0.5f, 0, -H / 2, 0.5f, 0, H / 2, -0.5f, 0, H / 2);
            fill.setColor(0xFFCFE2C8);
            if (q != null) cv.drawPath(path(q), fill);
            else drawTiles(cv, H, null);
            line.setColor(0x55FFFFFF);
            line.setStrokeWidth(d);
            for (int i = 1; i < 10; i++) {
                segment(cv, wx(i / 10f), -H / 2, wx(i / 10f), H / 2);
                segment(cv, -0.5f, wz(i / 10f), 0.5f, wz(i / 10f));
            }
            return;
        }
        float pw = photo.getWidth(), ph = photo.getHeight();
        float[] q = quad(-0.5f, 0, -H / 2, 0.5f, 0, -H / 2, 0.5f, 0, H / 2, -0.5f, 0, H / 2);
        if (q != null) {
            src[0] = 0; src[1] = 0; src[2] = pw; src[3] = 0; src[4] = pw; src[5] = ph; src[6] = 0; src[7] = ph;
            System.arraycopy(q, 0, dst, 0, 8);
            if (mat.setPolyToPoly(src, 0, dst, 0, 4)) cv.drawBitmap(photo, mat, bmp);
        } else {
            drawTiles(cv, H, photo);   // camera close to the ground: draw the parts in front of it piece by piece
        }
    }

    private void drawTiles(Canvas cv, float H, Bitmap b) {
        int n = 12;
        for (int j = 0; j < n; j++) for (int i = 0; i < n; i++) {
            float u0 = i / (float) n, u1 = (i + 1) / (float) n, v0 = j / (float) n, v1 = (j + 1) / (float) n;
            float[] q = quad(wx(u0), 0, wz(v0), wx(u1), 0, wz(v0), wx(u1), 0, wz(v1), wx(u0), 0, wz(v1));
            if (q == null) continue;
            if (b == null) { cv.drawPath(path(q), fill); continue; }
            float pw = b.getWidth(), ph = b.getHeight();
            src[0] = u0 * pw; src[1] = v0 * ph; src[2] = u1 * pw; src[3] = v0 * ph; src[4] = u1 * pw; src[5] = v1 * ph; src[6] = u0 * pw; src[7] = v1 * ph;
            System.arraycopy(q, 0, dst, 0, 8);
            if (!mat.setPolyToPoly(src, 0, dst, 0, 4)) continue;
            cv.save();
            cv.clipPath(path(q));
            cv.drawBitmap(b, mat, bmp);
            cv.restore();
        }
    }

    private void segment(Canvas cv, float x0, float z0, float x1, float z1) {
        if (!project(x0, 0, z0)) return;
        float a = pr[0], b = pr[1];
        if (!project(x1, 0, z1)) return;
        cv.drawLine(a, b, pr[0], pr[1], line);
    }

    /** Four projected corners, or null if any is behind the camera. */
    private float[] quad(float... w) {
        float[] out = new float[8];
        for (int k = 0; k < 4; k++) {
            if (!project(w[3 * k], w[3 * k + 1], w[3 * k + 2])) return null;
            out[2 * k] = pr[0]; out[2 * k + 1] = pr[1];
        }
        return out;
    }

    private static Path path(float[] xy) {
        Path p = new Path();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
        p.close();
        return p;
    }

    private static int shade(int c, float f) {
        return Color.argb(Color.alpha(c), Math.min(255, (int) (Color.red(c) * f)), Math.min(255, (int) (Color.green(c) * f)), Math.min(255, (int) (Color.blue(c) * f)));
    }

    private float heightOf(FarmMapView.Area a) {
        Float h = heights.get(a.id);
        return 0.004f + (h == null ? 0 : Math.max(0, Math.min(1, h))) * HMAX;
    }

    private void drawFields(Canvas cv) {
        drawn.clear();
        List<Face> faces = new ArrayList<>();
        // direction towards the light: the upper left (north-west) of the photo
        final float lx = -0.6f, lz = -0.8f;
        for (FarmMapView.Area a : areas) {
            int n = a.pts.length / 2;
            if (n < 3) continue;
            float h = heightOf(a);
            double area2 = 0;
            for (int i = 0; i < n; i++) { int j = (i + 1) % n; area2 += wx(a.pts[2 * i]) * wz(a.pts[2 * j + 1]) - wx(a.pts[2 * j]) * wz(a.pts[2 * i + 1]); }
            float sign = area2 > 0 ? 1 : -1;
            for (int i = 0; i < n; i++) {
                int j = (i + 1) % n;
                float x0 = wx(a.pts[2 * i]), z0 = wz(a.pts[2 * i + 1]), x1 = wx(a.pts[2 * j]), z1 = wz(a.pts[2 * j + 1]);
                float nx = (z1 - z0) * sign, nz = -(x1 - x0) * sign;          // outward normal in the ground plane
                float mx = (x0 + x1) / 2, mz = (z0 + z1) / 2;
                if ((camX - mx) * nx + (camZ - mz) * nz <= 0) continue;          // wall faces away from the camera
                float[] q = quad(x0, 0, z0, x1, 0, z1, x1, h, z1, x0, h, z0);
                if (q == null) continue;
                float nl = (float) Math.hypot(nx, nz);
                float lit = 0.55f + 0.4f * Math.max(0, (nx * lx + nz * lz) / Math.max(1e-6f, nl));
                faces.add(new Face(q, depthOf(mx, h / 2, mz), (shade(a.color, lit) & 0x00FFFFFF) | 0xC8000000, a, false));
            }
            float[] top = new float[n * 2];
            float depth = 0;
            boolean ok = true;
            for (int i = 0; i < n && ok; i++) {
                ok = project(wx(a.pts[2 * i]), h, wz(a.pts[2 * i + 1]));
                top[2 * i] = pr[0]; top[2 * i + 1] = pr[1]; depth += pr[2];
            }
            if (ok) faces.add(new Face(top, depth / n - 1e-4f, a.color, a, true));
        }
        Collections.sort(faces, (p, q) -> Float.compare(q.depth, p.depth));   // far to near
        for (Face f : faces) {
            Path p = path(f.xy);
            boolean sel = f.area.id == selected;
            fill.setColor(f.color);
            if (f.roof) fill.setAlpha(sel ? 165 : 115);
            cv.drawPath(p, fill);
            line.setColor(sel ? Color.WHITE : shade(f.area.color, 0.65f));
            line.setStrokeWidth((sel ? 2.5f : 1f) * d);
            cv.drawPath(p, line);
            drawn.add(f);
        }
        // labels above each block, far to near so near labels stay readable
        List<float[]> labels = new ArrayList<>();
        for (int k = 0; k < areas.size(); k++) {
            FarmMapView.Area a = areas.get(k);
            if (a.pts.length < 6) continue;
            float[] c = FarmMapView.centre(a.pts);
            if (project(wx(c[0]), heightOf(a), wz(c[1]))) labels.add(new float[]{pr[0], pr[1], pr[2], k});
        }
        // place near labels first; a label that would cover another moves up on a leader line, or shrinks to a dot
        Collections.sort(labels, (p, q) -> areas.get((int) p[3]).id == selected ? -1 : areas.get((int) q[3]).id == selected ? 1 : Float.compare(p[2], q[2]));
        List<RectF> placed = new ArrayList<>();
        placed.add(new RectF(compassX() - 22 * d, 0, getWidth(), compassY() + 34 * d));   // keep the compass clear
        placed.add(new RectF(0, 0, 150 * d, 40 * d));                                  // and the layer name
        drawMarks(cv, placed);                                                         // marks under the labels, kept clear
        List<Object[]> toDraw = new ArrayList<>();
        for (float[] l : labels) {
            FarmMapView.Area a = areas.get((int) l[3]);
            float x = l[0], y0 = l[1] - 14 * d;
            RectF r = null;
            for (int k = 0; k < SLOTS.length / 2 && r == null; k++) {
                RectF t = labelRect(x + SLOTS[2 * k] * d, y0 + SLOTS[2 * k + 1] * d, a.name, a.badge);
                boolean free = true;
                for (RectF q : placed) if (RectF.intersects(q, t)) { free = false; break; }
                if (free) r = t;
            }
            if (r != null) placed.add(r);
            toDraw.add(new Object[]{a, r, l});
        }
        for (int i = toDraw.size() - 1; i >= 0; i--) {          // draw far to near
            FarmMapView.Area a = (FarmMapView.Area) toDraw.get(i)[0];
            RectF r = (RectF) toDraw.get(i)[1];
            float[] l = (float[]) toDraw.get(i)[2];
            if (r == null) {                                     // no room: a dot in the layer colour, tap the block for details
                pill.setColor(Color.WHITE);
                cv.drawCircle(l[0], l[1], 5 * d, pill);
                pill.setColor(a.color);
                cv.drawCircle(l[0], l[1], 3.5f * d, pill);
                continue;
            }
            leader(cv, line, r, l[0], l[1], d);
            label(cv, r, a.name, a.badge, a.color);
        }
    }

    /** A thin line from the nearest edge of a moved label to its field. */
    static void leader(Canvas cv, Paint line, RectF r, float x, float y, float d) {
        if (r.contains(x, y)) return;
        float ex = Math.max(r.left + r.height() / 2, Math.min(r.right - r.height() / 2, x));
        float ey = y < r.top ? r.top : y > r.bottom ? r.bottom : r.centerY();
        if (y >= r.top && y <= r.bottom) ex = x < r.left ? r.left : r.right;
        line.setColor(0xCCFFFFFF);
        line.setStrokeWidth(1.5f * d);
        cv.drawLine(x, y, ex, ey, line);
        line.setStyle(Paint.Style.FILL);
        cv.drawCircle(x, y, 2.5f * d, line);
        line.setStyle(Paint.Style.STROKE);
    }

    private RectF labelRect(float x, float y, String name, String badge) {
        text.setTextSize(12 * d);
        float w = text.measureText(name) + (badge == null ? 0 : text.measureText(badge) + 10 * d) + 14 * d, h = 22 * d;
        float left = Math.max(4 * d, Math.min(getWidth() - 4 * d - w, x - w / 2));   // keep the whole label on screen
        return new RectF(left, y - h / 2, left + w, y + h / 2);
    }

    private void drawMarks(Canvas cv, List<RectF> placed) {
        for (FarmMapView.Mark k : marks) {
            float x = wx(k.x), z = wz(k.y);
            if (!project(x, 0, z)) continue;
            float bx = pr[0], by = pr[1];
            if (!project(x, 0.035f, z)) continue;
            line.setColor(0xEEFFFFFF);
            line.setStrokeWidth(2 * d);
            cv.drawLine(bx, by, pr[0], pr[1], line);
            pill.setColor(Color.WHITE);
            cv.drawCircle(pr[0], pr[1], 6.5f * d, pill);
            pill.setColor(k.color);
            cv.drawCircle(pr[0], pr[1], 4.5f * d, pill);
            placed.add(new RectF(pr[0] - 7 * d, pr[1] - 7 * d, pr[0] + 7 * d, pr[1] + 7 * d));
        }
    }

    private float depthOf(float x, float y, float z) { return (x - camX) * fx + (y - camY) * fy + (z - camZ) * fz; }

    private void label(Canvas cv, RectF r, String name, String badge, int color) {
        text.setTextSize(12 * d);
        float bw = badge == null ? 0 : text.measureText(badge) + 10 * d;
        float h = r.height(), y = r.centerY();
        pill.setColor(0x33000000);
        cv.drawRoundRect(new RectF(r.left, r.top + 1.5f * d, r.right, r.bottom + 1.5f * d), h / 2, h / 2, pill);
        pill.setColor(0xF0FFFFFF);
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

    private float compassX() { return getWidth() - 26 * d; }
    private float compassY() { return 26 * d; }

    /** North arrow (top of the photo is north); tap it to turn north up and look from the default angle. */
    private void drawCompass(Canvas cv) {
        float cx = compassX(), cy = compassY(), r = 17 * d;
        pill.setColor(0xCCFFFFFF);
        cv.drawCircle(cx, cy, r, pill);
        cv.save();
        cv.rotate(-yaw, cx, cy);
        Path n = new Path();
        n.moveTo(cx, cy - r + 4 * d); n.lineTo(cx - 5 * d, cy); n.lineTo(cx + 5 * d, cy); n.close();
        fill.setColor(0xFFD32F2F);
        cv.drawPath(n, fill);
        Path s = new Path();
        s.moveTo(cx, cy + r - 4 * d); s.lineTo(cx - 5 * d, cy); s.lineTo(cx + 5 * d, cy); s.close();
        fill.setColor(0xFF607D8B);
        cv.drawPath(s, fill);
        cv.restore();
        text.setTextSize(9 * d);
        text.setColor(0xFF15201A);
        String lab = Math.round(pitch) + "°";
        cv.drawText(lab, cx - text.measureText(lab) / 2, cy + r + 12 * d, text);
        text.setTextSize(12 * d);
    }

    // ------------------------------------------------------------------ gestures

    private final int slop;
    private int mode;                 // 0 none, 1 one finger, 2 two fingers, 3 waiting for all fingers up
    private float lx, ly, downX, downY, lAng, lSpan, lMidY;
    private boolean moved;
    private long downAt, lastTapAt;

    @Override
    public boolean onTouchEvent(MotionEvent e) {
        getParent().requestDisallowInterceptTouchEvent(true);
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                if (anim != null) anim.cancel();
                mode = 1; lx = downX = e.getX(); ly = downY = e.getY(); moved = false; downAt = e.getEventTime();
                return true;
            case MotionEvent.ACTION_POINTER_DOWN:
                if (e.getPointerCount() == 2) { mode = 2; moved = true; twoStart(e); }
                return true;
            case MotionEvent.ACTION_MOVE:
                if (mode == 1) {
                    float x = e.getX(), y = e.getY();
                    if (!moved && Math.hypot(x - downX, y - downY) > slop) moved = true;
                    if (moved) pan(x - lx, y - ly);
                    lx = x; ly = y;
                } else if (mode == 2 && e.getPointerCount() >= 2) {
                    float dxp = e.getX(1) - e.getX(0), dyp = e.getY(1) - e.getY(0);
                    float ang = (float) Math.toDegrees(Math.atan2(dyp, dxp)), span = (float) Math.hypot(dxp, dyp), midY = (e.getY(0) + e.getY(1)) / 2;
                    float da = ang - lAng;
                    if (da > 180) da -= 360;
                    if (da < -180) da += 360;
                    yaw -= da;
                    if (span > 10 && lSpan > 10) dist = clampF(dist * lSpan / span, MIN_DIST, MAX_DIST);
                    pitch = clampF(pitch + (midY - lMidY) * 0.25f, MIN_PITCH, MAX_PITCH);
                    lAng = ang; lSpan = span; lMidY = midY;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_POINTER_UP:
                mode = 3;
                return true;
            case MotionEvent.ACTION_UP:
                if (mode == 1 && !moved && e.getEventTime() - downAt < 400) {
                    if (e.getEventTime() - lastTapAt < 300) { lastTapAt = 0; home(); }
                    else { lastTapAt = e.getEventTime(); performClick(); tap(e.getX(), e.getY()); }
                }
                mode = 0;
                return true;
            default:
                mode = 0;
                return true;
        }
    }

    @Override
    public boolean performClick() { return super.performClick(); }

    private void twoStart(MotionEvent e) {
        float dxp = e.getX(1) - e.getX(0), dyp = e.getY(1) - e.getY(0);
        lAng = (float) Math.toDegrees(Math.atan2(dyp, dxp)); lSpan = (float) Math.hypot(dxp, dyp); lMidY = (e.getY(0) + e.getY(1)) / 2;
    }

    /** Moves the target on the ground so the photo follows the finger. */
    private void pan(float dx, float dy) {
        camera();
        float k = dist / focal * 1.05f;
        float gl = (float) Math.hypot(fx, fz);
        float gx = fx / gl, gz = fz / gl;
        float sp = (float) Math.max(0.45, Math.sin(Math.toRadians(pitch)));
        tx -= rx * dx * k; tz -= rz * dx * k;
        tx += gx * dy * k / sp; tz += gz * dy * k / sp;
        float H = depthH();
        tx = clampF(tx, -0.5f, 0.5f); tz = clampF(tz, -H / 2, H / 2);
        invalidate();
    }

    private void tap(float x, float y) {
        if (Math.hypot(x - compassX(), y - compassY()) < 24 * d) { animateTo(0, HOME_PITCH, dist, tx, tz, 500); return; }
        FarmMapView.Area hit = null;
        for (int i = drawn.size() - 1; i >= 0 && hit == null; i--) if (inside(drawn.get(i).xy, x, y)) hit = drawn.get(i).area;
        selected = hit == null ? -1 : hit.id;
        invalidate();
        if (onArea != null) onArea.tap(hit);
    }

    private static boolean inside(float[] poly, float x, float y) {
        boolean in = false;
        for (int i = 0, j = poly.length / 2 - 1; i < poly.length / 2; j = i++) {
            float xi = poly[2 * i], yi = poly[2 * i + 1], xj = poly[2 * j], yj = poly[2 * j + 1];
            if ((yi > y) != (yj > y) && x < (xj - xi) * (y - yi) / (yj - yi) + xi) in = !in;
        }
        return in;
    }

    /** Back to the default oblique view of the whole farm. */
    public void home() { animateTo(HOME_YAW, HOME_PITCH, HOME_DIST, 0, 0, 600); }

    /** Straight down, north up: the same view as the 2D map. */
    public void topView() { animateTo(0, MAX_PITCH, 1.3f, 0, 0, 600); }

    private void animateTo(float y1, float p1, float d1, float x1, float z1, long ms) {
        if (anim != null) anim.cancel();
        final float y0 = yaw, p0 = pitch, d0 = dist, x0 = tx, z0 = tz;
        float dy = y1 - y0;
        while (dy > 180) dy -= 360;
        while (dy < -180) dy += 360;
        final float yawTo = y0 + dy;
        anim = ValueAnimator.ofFloat(0, 1);
        anim.setDuration(ms);
        anim.setInterpolator(new DecelerateInterpolator(1.6f));
        anim.addUpdateListener(v -> {
            float f = (float) v.getAnimatedValue();
            yaw = y0 + (yawTo - y0) * f; pitch = p0 + (p1 - p0) * f; dist = d0 + (d1 - d0) * f; tx = x0 + (x1 - x0) * f; tz = z0 + (z1 - z0) * f;
            invalidate();
        });
        anim.start();
    }

    @Override
    protected void onDetachedFromWindow() { if (anim != null) anim.cancel(); super.onDetachedFromWindow(); }

    private static float clampF(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
}
