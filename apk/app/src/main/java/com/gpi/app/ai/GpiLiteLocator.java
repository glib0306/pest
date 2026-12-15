package com.gpi.app.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Sliding-window localiser for GPI Lite: shows where on the photo a symptom is.
 *
 * The photo (already scaled so its long side is at most WORK pixels) is covered by square windows at two
 * sizes, half and a third of the short side, each overlapping its neighbours by half. Every window is
 * measured with the usual GPI Lite features and classified by the model. Windows whose top label is a
 * symptom (not healthy / other / not_a_pest / not_a_leaf) and reaches at least "Possible" become candidate
 * regions; overlapping candidates are merged by keeping the strongest (non-maximum suppression).
 *
 * Plain Java with integer window arithmetic, so the Python twin (self-study/gpi_selfstudy/locate.py) finds
 * exactly the same windows. Spec: self-study/docs/FEATURES.md, section 7.
 */
public final class GpiLiteLocator {
    private GpiLiteLocator() {}

    /** Long side of the working image. */
    public static final int WORK = 640;
    /** Window sides as fractions of the short side: 1/2 and 1/3. */
    private static final int[] DIVISORS = {2, 3};
    public static final int MIN_SIDE = 48, MAX_REGIONS = 6;
    /** Suppression: drop a candidate that overlaps a kept region this much (IoU) or lies mostly inside it. */
    public static final double IOU = 0.3, INSIDE = 0.6;
    private static final String[] BACKGROUND = {"healthy", "other", "not_a_pest", "not_a_leaf"};

    /** Probabilities for one window's features, in label order. */
    public interface Scorer { double[] probs(double[] features); }

    public static final class Region {
        public final String label;
        public final double score;
        public final int x, y, w, h;
        Region(String label, double score, int x, int y, int w, int h) {
            this.label = label; this.score = score; this.x = x; this.y = y; this.w = w; this.h = h;
        }
    }

    public static final class Result {
        public final int width, height, windows;
        public final List<Region> regions;
        Result(int width, int height, int windows, List<Region> regions) {
            this.width = width; this.height = height; this.windows = windows; this.regions = regions;
        }
    }

    /** Working size for a photo of w×h: long side WORK at most, rounded half up. */
    public static int[] workSize(int w, int h) {
        int m = Math.max(w, h);
        if (m <= WORK) return new int[]{w, h};
        return new int[]{Math.max(1, (w * WORK + m / 2) / m), Math.max(1, (h * WORK + m / 2) / m)};
    }

    /** Evenly spread window starts along a side of length len, about half a window apart, first and last flush. */
    static int[] positions(int len, int side) {
        if (len <= side) return new int[]{0};
        int n = ((len - side) * 2 + side - 1) / side + 1;
        int[] p = new int[n];
        for (int i = 0; i < n; i++) p[i] = (2 * i * (len - side) + (n - 1)) / (2 * (n - 1));
        return p;
    }

    public static boolean background(String label) {
        for (String b : BACKGROUND) if (b.equalsIgnoreCase(label)) return true;
        return false;
    }

    /** px: packed RGB of the working image (w×h). minScore: least top probability for a region (the model's "Possible"). */
    public static Result locate(int[] px, int w, int h, String[] labels, Scorer scorer, double minScore) {
        List<Region> cand = new ArrayList<>();
        int windows = 0, shortSide = Math.min(w, h);
        for (int div : DIVISORS) {
            int side = Math.max(Math.min(MIN_SIDE, shortSide), shortSide / div);
            int[] xs = positions(w, side), ys = positions(h, side);
            int[] crop = new int[side * side];
            for (int y : ys) for (int x : xs) {
                for (int r = 0; r < side; r++) System.arraycopy(px, (y + r) * w + x, crop, r * side, side);
                double[] p = scorer.probs(GpiLiteFeatures.fromPixels(crop, side, side));
                windows++;
                int top = 0;
                for (int i = 1; i < p.length; i++) if (p[i] > p[top]) top = i;
                if (p[top] >= minScore && !background(labels[top])) cand.add(new Region(labels[top], p[top], x, y, side, side));
            }
        }
        // strongest first; equal scores keep scan order (stable sort)
        Collections.sort(cand, (a, b) -> Double.compare(b.score, a.score));
        List<Region> kept = new ArrayList<>();
        for (Region c : cand) {
            boolean drop = false;
            for (Region k : kept) {
                double inter = overlap(c, k), small = Math.min(area(c), area(k));
                if (inter / (area(c) + area(k) - inter) > IOU || inter / small > INSIDE) { drop = true; break; }
            }
            if (!drop) kept.add(c);
            if (kept.size() == MAX_REGIONS) break;
        }
        return new Result(w, h, windows, kept);
    }

    private static double area(Region r) { return (double) r.w * r.h; }

    private static double overlap(Region a, Region b) {
        int ix = Math.min(a.x + a.w, b.x + b.w) - Math.max(a.x, b.x);
        int iy = Math.min(a.y + a.h, b.y + b.h) - Math.max(a.y, b.y);
        return ix <= 0 || iy <= 0 ? 0 : (double) ix * iy;
    }
}
