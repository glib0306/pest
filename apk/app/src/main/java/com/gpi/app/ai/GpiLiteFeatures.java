package com.gpi.app.ai;

/**
 * GPI Lite image features, version "gpi-feat-v2" (64 numbers per image).
 *
 * Plain Java with no Android classes, so it can be tested on a desktop JVM against the Python
 * implementation in self-study/gpi_selfstudy/features.py. Both sides follow self-study/docs/FEATURES.md:
 * any change here must be made there too, and the feature version must be raised.
 *
 * Steps: the photo is reduced to a 64×64 grid by box averaging (the same rule as Pillow's BOX resize),
 * then colour (hue histogram, saturation, brightness, chromatic coordinates, excess green), texture
 * (gradient orientation, edges, dark and light spots), layout (centre against border, quadrants) and lesions
 * (spots and holes enclosed by green tissue) are measured. Version 2 adds 8 fine features from a 128×128 grid:
 * small enclosed lesions, holes that show the background, yellow halos around brown spots, yellow and white
 * patches inside the leaf, dark spot centres, and the number and size of separate lesions (many small spots
 * against few large holes).
 */
public final class GpiLiteFeatures {
    private GpiLiteFeatures() {}

    public static final String VERSION = "gpi-feat-v2";
    public static final int GRID = 64, FINE = 128;
    public static final int BASE = 52, FINE_SIZE = 12, SIZE = BASE + FINE_SIZE;

    /** All features of a photo given as packed RGB pixels (row by row). */
    public static double[] fromPixels(int[] px, int w, int h) {
        double[] a = compute(boxResize(px, w, h, GRID)), b = computeFine(boxResize(px, w, h, FINE));
        double[] f = new double[SIZE];
        System.arraycopy(a, 0, f, 0, BASE);
        System.arraycopy(b, 0, f, BASE, SIZE - BASE);
        return f;
    }

    /** Pillow's fixed-point precision for 8-bit resampling: weights are integers scaled by 2^22. */
    private static final int PRECISION_BITS = 32 - 8 - 2;

    /**
     * Box resize of packed RGB pixels (0xRRGGBB, alpha ignored) to GRID×GRID: horizontal then vertical pass,
     * each rounded to 8 bits with the same fixed-point arithmetic as Pillow's BOX filter, so the result is identical.
     */
    public static int[] boxResize(int[] px, int w, int h) { return boxResize(px, w, h, GRID); }

    /** Box resize to size×size (see above). */
    public static int[] boxResize(int[] px, int w, int h, int size) {
        int[][] hx = coeffs(w, size);
        int[] tmp = new int[size * h * 3];
        for (int y = 0; y < h; y++) {
            for (int o = 0; o < size; o++) {
                int x0 = hx[o][0], n = hx[o][1];
                long k = weight(n), r = 1L << (PRECISION_BITS - 1), g = r, b = r;
                for (int j = 0; j < n; j++) {
                    int c = px[y * w + x0 + j];
                    r += ((c >> 16) & 0xFF) * k; g += ((c >> 8) & 0xFF) * k; b += (c & 0xFF) * k;
                }
                int i = (y * size + o) * 3;
                tmp[i] = clip8(r); tmp[i + 1] = clip8(g); tmp[i + 2] = clip8(b);
            }
        }
        int[][] vy = coeffs(h, size);
        int[] out = new int[size * size];
        for (int o = 0; o < size; o++) {
            int y0 = vy[o][0], n = vy[o][1];
            long k = weight(n);
            for (int x = 0; x < size; x++) {
                long r = 1L << (PRECISION_BITS - 1), g = r, b = r;
                for (int j = 0; j < n; j++) {
                    int i = ((y0 + j) * size + x) * 3;
                    r += tmp[i] * k; g += tmp[i + 1] * k; b += tmp[i + 2] * k;
                }
                out[o * size + x] = (clip8(r) << 16) | (clip8(g) << 8) | clip8(b);
            }
        }
        return out;
    }

    private static long weight(int n) { return (long) (0.5 + (1.0 / n) * (1 << PRECISION_BITS)); }

    private static int clip8(long ss) {
        long v = ss >> PRECISION_BITS;
        return v < 0 ? 0 : v > 255 ? 255 : (int) v;
    }

    /** For each output index: {first input index, count}. Input pixel x belongs to the box when its centre lies inside it. */
    private static int[][] coeffs(int in, int out) {
        int[][] c = new int[out][2];
        double scale = in / (double) out;
        for (int o = 0; o < out; o++) {
            double center = (o + 0.5) * scale, support = 0.5 * Math.max(scale, 1.0);
            int xmin = Math.max(0, (int) (center - support + 0.5));
            int xmax = Math.min(in, (int) (center + support + 0.5));
            int first = -1, n = 0;
            double ss = 1.0 / Math.max(scale, 1.0);
            for (int x = xmin; x < xmax; x++) {
                double t = (x - center + 0.5) * ss;
                if (t > -0.5 && t <= 0.5) { if (first < 0) first = x; n++; }
            }
            if (n == 0) { first = Math.min(in - 1, (int) center); n = 1; }
            c[o][0] = first;
            c[o][1] = n;
        }
        return c;
    }

    /** The first 52 features, from a GRID×GRID packed RGB image. */
    public static double[] compute(int[] g64) {
        final int N = GRID * GRID;
        double[] f = new double[BASE];
        double[] gray = new double[N], exg = new double[N], hue = new double[N], sat = new double[N], val = new double[N];
        boolean[] chroma = new boolean[N];
        double[] hist = new double[12];
        double dark = 0, bright = 0, grey = 0;
        double sS = 0, sS2 = 0, sV = 0, sV2 = 0, sr = 0, sg = 0, sb = 0, sg2 = 0, sE = 0, sE2 = 0, eHi = 0;
        for (int i = 0; i < N; i++) {
            int c = g64[i];
            int R = (c >> 16) & 0xFF, G = (c >> 8) & 0xFF, B = c & 0xFF;
            int mx = Math.max(R, Math.max(G, B)), mn = Math.min(R, Math.min(G, B));
            double v = mx / 255.0, s = mx == 0 ? 0 : (mx - mn) / (double) mx, h = 0;
            if (mx != mn) {
                double d = mx - mn;
                if (mx == R) h = 60 * ((G - B) / d);
                else if (mx == G) h = 60 * ((B - R) / d + 2);
                else h = 60 * ((R - G) / d + 4);
                if (h < 0) h += 360;
                if (h >= 360) h -= 360;
            }
            hue[i] = h; sat[i] = s; val[i] = v;
            boolean ch = s >= 0.2 && v >= 0.15;
            chroma[i] = ch;
            if (ch) hist[Math.min(11, (int) Math.floor(h / 30))] += 1;
            else if (v < 0.15) dark++;
            else if (v > 0.75) bright++;
            else grey++;
            sS += s; sS2 += s * s; sV += v; sV2 += v * v;
            double sum = R + G + B + 1.0, r1 = R / sum, g1 = G / sum, b1 = B / sum;
            sr += r1; sg += g1; sb += b1; sg2 += g1 * g1;
            double e = 2 * g1 - r1 - b1;
            exg[i] = e;
            sE += e; sE2 += e * e;
            if (e > 0.1) eHi++;
            gray[i] = 0.299 * R + 0.587 * G + 0.114 * B;
        }
        int k = 0;
        for (int b = 0; b < 12; b++) f[k++] = hist[b] / N;                       // F1 hue histogram
        f[k++] = dark / N; f[k++] = grey / N; f[k++] = bright / N;                // F2 achromatic
        f[k++] = sS / N; f[k++] = std(sS, sS2, N);                                // F3 saturation, value
        f[k++] = sV / N; f[k++] = std(sV, sV2, N);
        f[k++] = sr / N; f[k++] = sg / N; f[k++] = sb / N; f[k++] = std(sg, sg2, N); // F4 chromatic coordinates
        f[k++] = sE / N; f[k++] = std(sE, sE2, N); f[k++] = eHi / N;              // F5 excess green

        // F6 gradient orientation, F7 local spots (interior pixels)
        double[] ob = new double[6];
        double tot = 0, edges = 0, darkSpot = 0, lightSpot = 0;
        final int M = (GRID - 2) * (GRID - 2);
        for (int y = 1; y < GRID - 1; y++) {
            for (int x = 1; x < GRID - 1; x++) {
                int i = y * GRID + x;
                double gx = gray[i + 1] - gray[i - 1], gy = gray[i + GRID] - gray[i - GRID];
                double mag = Math.sqrt(gx * gx + gy * gy);
                double ang = Math.toDegrees(Math.atan2(gy, gx));
                if (ang < 0) ang += 180;
                if (ang >= 180) ang -= 180;
                ob[Math.min(5, (int) Math.floor(ang / 30))] += mag;
                tot += mag;
                if (mag > 40) edges++;
                double m = 0;
                for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) m += gray[i + dy * GRID + dx];
                double d = gray[i] - m / 9.0;
                if (d < -25) darkSpot++;
                else if (d > 25) lightSpot++;
            }
        }
        for (int b = 0; b < 6; b++) f[k++] = ob[b] / (tot + 1e-6);
        f[k++] = tot / M / 255.0;
        f[k++] = edges / M;
        f[k++] = darkSpot / M;
        f[k++] = lightSpot / M;

        // F8 centre minus border, F9 quadrants
        double cE = 0, cV = 0, bE = 0, bV = 0, cn = 0, bn = 0;
        double[] q = new double[8];
        for (int y = 0; y < GRID; y++) {
            for (int x = 0; x < GRID; x++) {
                int i = y * GRID + x;
                boolean centre = x >= 16 && x < 48 && y >= 16 && y < 48;
                if (centre) { cE += exg[i]; cV += val[i]; cn++; } else { bE += exg[i]; bV += val[i]; bn++; }
                if (chroma[i]) {
                    int qi = (y >= GRID / 2 ? 2 : 0) + (x >= GRID / 2 ? 1 : 0);
                    double h = hue[i];
                    if (h >= 60 && h < 180) q[qi * 2] += 1;
                    else if (h < 60 || h >= 330) q[qi * 2 + 1] += 1;
                }
            }
        }
        f[k++] = cE / cn - bE / bn;
        f[k++] = cV / cn - bV / bn;
        double qn = (GRID / 2) * (GRID / 2);
        for (int b = 0; b < 8; b++) f[k++] = q[b] / qn;

        // F10 lesions: non-green pixels with green tissue on at least 3 of 4 sides at distance 2 (spots) and 5 (holes)
        boolean[] green = new boolean[N];
        double greenN = 0, greenV = 0;
        for (int i = 0; i < N; i++) {
            green[i] = chroma[i] && hue[i] >= 60 && hue[i] < 180;
            if (green[i]) { greenN++; greenV += val[i]; }
        }
        double[] enc = new double[4];   // r2 dark, r2 light, r5 dark, r5 light
        int[] radii = {2, 5};
        for (int y = 0; y < GRID; y++) {
            for (int x = 0; x < GRID; x++) {
                int i = y * GRID + x;
                if (green[i]) continue;
                boolean darkish = val[i] < 0.45 || (chroma[i] && (hue[i] < 60 || hue[i] >= 330));
                for (int r = 0; r < 2; r++) {
                    int d = radii[r], n = 0;
                    if (x - d >= 0 && green[i - d]) n++;
                    if (x + d < GRID && green[i + d]) n++;
                    if (y - d >= 0 && green[i - d * GRID]) n++;
                    if (y + d < GRID && green[i + d * GRID]) n++;
                    if (n >= 3) enc[r * 2 + (darkish ? 0 : 1)] += 1;
                }
            }
        }
        for (int b = 0; b < 4; b++) f[k++] = enc[b] / (greenN + 1);
        f[k++] = greenN / N;
        f[k++] = greenN > 0 ? greenV / greenN : 0;
        return f;
    }

    /** The 12 fine features (F11, F12), from a FINE×FINE packed RGB image. */
    public static double[] computeFine(int[] g) {
        final int G = FINE, N = G * G;
        boolean[] green = new boolean[N], brown = new boolean[N], yellow = new boolean[N], white = new boolean[N];
        int[] rgb = new int[N * 3];
        double[] gray = new double[N];
        double mR = 0, mG = 0, mB = 0, nb = 0, greenN = 0, yellowN = 0;
        for (int i = 0; i < N; i++) {
            int c = g[i];
            int R = (c >> 16) & 0xFF, Gr = (c >> 8) & 0xFF, B = c & 0xFF;
            rgb[i * 3] = R; rgb[i * 3 + 1] = Gr; rgb[i * 3 + 2] = B;
            int mx = Math.max(R, Math.max(Gr, B)), mn = Math.min(R, Math.min(Gr, B));
            double v = mx / 255.0, s = mx == 0 ? 0 : (mx - mn) / (double) mx, h = 0;
            if (mx != mn) {
                double d = mx - mn;
                if (mx == R) h = 60 * ((Gr - B) / d);
                else if (mx == Gr) h = 60 * ((B - R) / d + 2);
                else h = 60 * ((R - Gr) / d + 4);
                if (h < 0) h += 360;
                if (h >= 360) h -= 360;
            }
            boolean ch = s >= 0.2 && v >= 0.15;
            green[i] = ch && h >= 60 && h < 180;
            brown[i] = !green[i] && (v < 0.45 || (ch && (h < 40 || h >= 330)));
            yellow[i] = ch && h >= 40 && h < 60 && v >= 0.4;
            white[i] = s < 0.2 && v > 0.7;
            if (green[i]) greenN++;
            if (yellow[i]) yellowN++;
            gray[i] = 0.299 * R + 0.587 * Gr + 0.114 * B;
            int x = i % G, y = i / G;
            if (x < 4 || x >= G - 4 || y < 4 || y >= G - 4) { mR += R; mG += Gr; mB += B; nb++; }
        }
        mR /= nb; mG /= nb; mB /= nb;
        double enc3Brown = 0, enc3Other = 0, enc8Bg = 0, enc8NotBg = 0, halo = 0, yIn = 0, wIn = 0, centres = 0;
        for (int y = 0; y < G; y++) {
            for (int x = 0; x < G; x++) {
                int i = y * G + x;
                if (!green[i]) {
                    if (sides(green, x, y, 3) >= 3) { if (brown[i]) enc3Brown++; else enc3Other++; }
                    if (sides(green, x, y, 8) >= 3) {
                        double dist = Math.abs(rgb[i * 3] - mR) + Math.abs(rgb[i * 3 + 1] - mG) + Math.abs(rgb[i * 3 + 2] - mB);
                        if (dist < 60) enc8Bg++; else enc8NotBg++;
                    }
                }
                if (yellow[i]) {
                    boolean near = false;
                    for (int d = 1; d <= 2 && !near; d++)
                        near = (x - d >= 0 && brown[i - d]) || (x + d < G && brown[i + d])
                                || (y - d >= 0 && brown[i - d * G]) || (y + d < G && brown[i + d * G]);
                    if (near) halo++;
                    if (sides(green, x, y, 4) >= 2) yIn++;
                }
                if (white[i] && sides(green, x, y, 4) >= 2) wIn++;
                if (brown[i] && x > 0 && y > 0 && x < G - 1 && y < G - 1) {
                    double sum = 0;
                    boolean min = true;
                    for (int dy = -1; dy <= 1; dy++) for (int dx = -1; dx <= 1; dx++) {
                        if (dx == 0 && dy == 0) continue;
                        double o = gray[i + dy * G + dx];
                        sum += o;
                        if (o <= gray[i]) min = false;
                    }
                    if (min && gray[i] < sum / 8.0 - 10) centres++;
                }
            }
        }
        // F12 lesion blobs: 4-connected groups of non-green pixels enclosed by green (sides at distance 3 or 8)
        boolean[] lesion = new boolean[N];
        for (int y = 0; y < G; y++) for (int x = 0; x < G; x++) {
            int i = y * G + x;
            lesion[i] = !green[i] && (sides(green, x, y, 3) >= 3 || sides(green, x, y, 8) >= 3);
        }
        boolean[] seen = new boolean[N];
        int[] stack = new int[N];
        double small = 0, large = 0, areaSum = 0, blobs = 0, maxArea = 0;
        for (int i = 0; i < N; i++) {
            if (!lesion[i] || seen[i]) continue;
            int sp = 0, area = 0;
            stack[sp++] = i;
            seen[i] = true;
            while (sp > 0) {
                int p = stack[--sp];
                area++;
                int x = p % G, y = p / G;
                if (x > 0 && lesion[p - 1] && !seen[p - 1]) { seen[p - 1] = true; stack[sp++] = p - 1; }
                if (x < G - 1 && lesion[p + 1] && !seen[p + 1]) { seen[p + 1] = true; stack[sp++] = p + 1; }
                if (y > 0 && lesion[p - G] && !seen[p - G]) { seen[p - G] = true; stack[sp++] = p - G; }
                if (y < G - 1 && lesion[p + G] && !seen[p + G]) { seen[p + G] = true; stack[sp++] = p + G; }
            }
            if (area < 2) continue;
            blobs++;
            areaSum += area;
            if (area > maxArea) maxArea = area;
            if (area <= 40) small++; else large++;
        }
        double gn = greenN + 1;
        return new double[]{enc3Brown / gn, enc3Other / gn, enc8Bg / gn, enc8NotBg / gn, halo / gn,
                yIn / (greenN + yellowN + 1), wIn / gn, centres / gn,
                small * 1000 / gn, large * 1000 / gn, blobs > 0 ? areaSum / blobs / 100.0 : 0, maxArea / gn};
    }

    /** How many of the 4 pixels at distance d (left, right, up, down) are set in mask. */
    private static int sides(boolean[] m, int x, int y, int d) {
        final int G = FINE;
        int n = 0;
        if (x - d >= 0 && m[y * G + x - d]) n++;
        if (x + d < G && m[y * G + x + d]) n++;
        if (y - d >= 0 && m[(y - d) * G + x]) n++;
        if (y + d < G && m[(y + d) * G + x]) n++;
        return n;
    }

    private static double std(double s, double s2, int n) {
        double m = s / n, var = s2 / n - m * m;
        return var > 0 ? Math.sqrt(var) : 0;
    }
}
