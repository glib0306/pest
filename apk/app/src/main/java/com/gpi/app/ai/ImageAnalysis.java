package com.gpi.app.ai;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Offline image measurements by colour analysis (no model needed): leaf damage %, insects on sticky traps,
 * and green (weed) cover. These are estimates: every result comes with an overlay so the user can check
 * what was counted, and a sensitivity setting to correct it. A trained segmentation/detection model
 * (DeepLabV3+, YOLO) can replace these routines through the AI model manager later.
 */
public final class ImageAnalysis {
    private ImageAnalysis() {}

    public static class Result {
        public double value;          // % or count
        public String unit;
        public String detail;
        public Bitmap overlay;
    }

    private static final int WORK = 640;

    private static Bitmap work(Bitmap src) {
        int w = src.getWidth(), h = src.getHeight();
        float s = Math.min(1f, WORK / (float) Math.max(w, h));
        return s < 1f ? Bitmap.createScaledBitmap(src, Math.round(w * s), Math.round(h * s), true) : src.copy(Bitmap.Config.ARGB_8888, false);
    }

    /**
     * Damaged leaf area: healthy tissue = green hues; damaged tissue = yellow/brown/necrotic hues inside the plant.
     * Background (low saturation, very bright or very dark, or blue) is ignored. sensitivity 0..1 widens the damage class.
     */
    public static Result damage(Bitmap src, float sensitivity) {
        Bitmap b = work(src);
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        float[] hsv = new float[3];
        int healthy = 0, damaged = 0;
        float greenFrom = 62 - 12 * sensitivity;   // hues below this count as yellowing
        int[] out = new int[px.length];
        for (int i = 0; i < px.length; i++) {
            Color.colorToHSV(px[i], hsv);
            float hue = hsv[0], s = hsv[1], v = hsv[2];
            boolean plantish = s > 0.18f && v > 0.12f && v < 0.98f && !(hue > 185 && hue < 300);
            int c = px[i];
            if (plantish && hue >= greenFrom && hue <= 170) { healthy++; out[i] = blend(c, 0xFF22A06B, 0.25f); }
            else if (plantish && (hue < greenFrom || hue > 330) && s > 0.22f - 0.08f * sensitivity) { damaged++; out[i] = blend(c, 0xFFE53935, 0.65f); }
            else if (s > 0.12f && v < 0.28f + 0.1f * sensitivity && v > 0.05f && hasPlantNeighbour(px, w, h, i, hsv)) { damaged++; out[i] = blend(c, 0xFFE53935, 0.65f); }
            else out[i] = blend(c, 0xFF000000, 0.45f);
        }
        Result r = new Result();
        int plant = healthy + damaged;
        r.value = plant == 0 ? 0 : 100.0 * damaged / plant;
        r.unit = "% leaf area";
        r.detail = "{\"healthy_px\":" + healthy + ",\"damaged_px\":" + damaged + ",\"plant_px\":" + plant + ",\"sensitivity\":" + sensitivity + "}";
        r.overlay = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
        if (plant < px.length * 0.05) r.detail = r.detail.replace("}", ",\"warning\":\"little plant tissue found: fill the frame with the leaf on a plain background\"}");
        return r;
    }

    private static boolean hasPlantNeighbour(int[] px, int w, int h, int i, float[] tmp) {
        int x = i % w, y = i / w;
        int[][] d = {{6, 0}, {-6, 0}, {0, 6}, {0, -6}};
        int n = 0;
        for (int[] k : d) {
            int xx = x + k[0], yy = y + k[1];
            if (xx < 0 || yy < 0 || xx >= w || yy >= h) continue;
            Color.colorToHSV(px[yy * w + xx], tmp);
            if (tmp[1] > 0.2f && tmp[0] >= 40 && tmp[0] <= 170) n++;
        }
        return n >= 2;
    }

    /**
     * Insects on a yellow or blue sticky trap: dark, low-saturation blobs on the coloured board are counted with
     * connected components; very small specks are noise and very large blobs are split by the median insect size.
     */
    public static Result trap(Bitmap src, float sensitivity) {
        Bitmap b = work(src);
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        float[] hsv = new float[3];
        boolean[] dark = new boolean[px.length];
        // board brightness reference = median V
        float[] vs = new float[px.length / 16 + 1];
        int k = 0;
        for (int i = 0; i < px.length; i += 16) { Color.colorToHSV(px[i], hsv); vs[k++] = hsv[2]; }
        float[] vv = java.util.Arrays.copyOf(vs, k);
        java.util.Arrays.sort(vv);
        float board = vv[k / 2];
        float thr = board * (0.48f + 0.25f * sensitivity);
        for (int i = 0; i < px.length; i++) {
            Color.colorToHSV(px[i], hsv);
            dark[i] = hsv[2] < thr;
        }
        // connected components (4-neighbour, iterative)
        int[] label = new int[px.length];
        List<int[]> blobs = new ArrayList<>();   // {area, minx, miny, maxx, maxy}
        int[] stack = new int[px.length];
        int minArea = Math.max(4, (int) (w * h * 0.00002f * (1.6f - sensitivity)));
        int maxArea = (int) (w * h * 0.02f);
        int id = 0;
        for (int i = 0; i < px.length; i++) {
            if (!dark[i] || label[i] != 0) continue;
            id++;
            int sp = 0, area = 0, minx = w, miny = h, maxx = 0, maxy = 0;
            stack[sp++] = i;
            label[i] = id;
            while (sp > 0) {
                int p = stack[--sp];
                area++;
                int x = p % w, y = p / w;
                if (x < minx) minx = x; if (x > maxx) maxx = x; if (y < miny) miny = y; if (y > maxy) maxy = y;
                if (x > 0 && dark[p - 1] && label[p - 1] == 0) { label[p - 1] = id; stack[sp++] = p - 1; }
                if (x < w - 1 && dark[p + 1] && label[p + 1] == 0) { label[p + 1] = id; stack[sp++] = p + 1; }
                if (y > 0 && dark[p - w] && label[p - w] == 0) { label[p - w] = id; stack[sp++] = p - w; }
                if (y < h - 1 && dark[p + w] && label[p + w] == 0) { label[p + w] = id; stack[sp++] = p + w; }
            }
            // ignore blobs touching the border (trap frame, fingers, shadows)
            boolean border = minx == 0 || miny == 0 || maxx == w - 1 || maxy == h - 1;
            if (area >= minArea && area <= maxArea && !border) blobs.add(new int[]{area, minx, miny, maxx, maxy});
        }
        List<Integer> areas = new ArrayList<>();
        for (int[] bl : blobs) areas.add(bl[0]);
        Collections.sort(areas);
        int median = areas.isEmpty() ? 1 : areas.get(areas.size() / 2);
        int count = 0;
        for (int[] bl : blobs) {
            float ratio = bl[0] / (float) Math.max(median, 1);
            count += ratio > 2.2f ? Math.round(ratio) : 1;   // touching insects: split by median size
        }

        Bitmap ov = b.copy(Bitmap.Config.ARGB_8888, true);
        Canvas cv = new Canvas(ov);
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(Math.max(2, w / 260f));
        p.setColor(0xFFE53935);
        for (int[] bl : blobs) cv.drawRect(bl[1] - 2, bl[2] - 2, bl[3] + 2, bl[4] + 2, p);
        Result r = new Result();
        r.value = count;
        r.unit = "insects per trap";
        r.detail = "{\"blobs\":" + blobs.size() + ",\"median_area_px\":" + median + ",\"threshold\":" + thr + ",\"sensitivity\":" + sensitivity + "}";
        r.overlay = ov;
        return r;
    }

    /**
     * Green (weed) cover with the Excess Green index ExG = 2g − r − b on chromatic coordinates; use on bare soil
     * between crop rows or before crop emergence. The threshold is chosen automatically (Otsu) and shifted by sensitivity.
     */
    public static Result greenCover(Bitmap src, float sensitivity) {
        Bitmap b = work(src);
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        float[] exg = new float[px.length];
        int[] hist = new int[256];
        for (int i = 0; i < px.length; i++) {
            int c = px[i];
            float r = Color.red(c), g = Color.green(c), bl = Color.blue(c), sum = r + g + bl + 1e-3f;
            float e = 2 * g / sum - r / sum - bl / sum;          // -1..2
            exg[i] = e;
            hist[Math.max(0, Math.min(255, (int) ((e + 1) / 3 * 255)))]++;
        }
        int t = otsu(hist, px.length);
        float thr = t / 255f * 3 - 1 - 0.06f * (sensitivity - 0.5f) * 2;
        thr = Math.max(thr, 0.05f);
        int green = 0;
        int[] out = new int[px.length];
        for (int i = 0; i < px.length; i++) {
            if (exg[i] > thr) { green++; out[i] = blend(px[i], 0xFF22A06B, 0.55f); }
            else out[i] = blend(px[i], 0xFF000000, 0.35f);
        }
        Result r = new Result();
        r.value = 100.0 * green / px.length;
        r.unit = "% green cover";
        r.detail = "{\"green_px\":" + green + ",\"threshold\":" + thr + ",\"sensitivity\":" + sensitivity + "}";
        r.overlay = Bitmap.createBitmap(out, w, h, Bitmap.Config.ARGB_8888);
        return r;
    }

    private static int otsu(int[] hist, int total) {
        double sum = 0;
        for (int i = 0; i < 256; i++) sum += i * (double) hist[i];
        double sumB = 0, best = 0;
        int wB = 0, t = 128;
        for (int i = 0; i < 256; i++) {
            wB += hist[i];
            if (wB == 0) continue;
            int wF = total - wB;
            if (wF == 0) break;
            sumB += i * (double) hist[i];
            double mB = sumB / wB, mF = (sum - sumB) / wF;
            double between = (double) wB * wF * (mB - mF) * (mB - mF);
            if (between > best) { best = between; t = i; }
        }
        return t;
    }

    private static int blend(int c, int tint, float a) {
        int r = (int) (Color.red(c) * (1 - a) + Color.red(tint) * a);
        int g = (int) (Color.green(c) * (1 - a) + Color.green(tint) * a);
        int b = (int) (Color.blue(c) * (1 - a) + Color.blue(tint) * a);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }
}
