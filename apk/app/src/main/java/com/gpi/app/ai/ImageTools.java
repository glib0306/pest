package com.gpi.app.ai;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.media.ExifInterface;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Local image processing for identification (SRS 3.4): load, rotate, crop, resize, enhance, compress, quality check. */
public final class ImageTools {
    private ImageTools() {}

    public static final int WORK_SIZE = 1600; // DEC-18: saved photos are at most 1600 px on the long side

    public static Bitmap load(String path, int maxSide) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(path, o);
        if (o.outWidth <= 0) return null;
        int sample = 1;
        while (Math.max(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        Bitmap b = BitmapFactory.decodeFile(path, o2);
        if (b == null) return null;
        b = scaleToMax(b, maxSide);
        int rot = exifRotation(path);
        return rot == 0 ? b : rotate(b, rot);
    }

    public static int exifRotation(String path) {
        try {
            int o = new ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL);
            if (o == ExifInterface.ORIENTATION_ROTATE_90) return 90;
            if (o == ExifInterface.ORIENTATION_ROTATE_180) return 180;
            if (o == ExifInterface.ORIENTATION_ROTATE_270) return 270;
        } catch (IOException ignored) { }
        return 0;
    }

    public static Bitmap scaleToMax(Bitmap b, int maxSide) {
        int max = Math.max(b.getWidth(), b.getHeight());
        if (max <= maxSide) return b;
        float s = (float) maxSide / max;
        return Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * s)), Math.max(1, Math.round(b.getHeight() * s)), true);
    }

    public static Bitmap rotate(Bitmap b, int deg) {
        Matrix m = new Matrix();
        m.postRotate(deg);
        return Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true);
    }

    public static Bitmap crop(Bitmap b, Rect r) {
        int l = Math.max(0, r.left), t = Math.max(0, r.top);
        int w = Math.min(b.getWidth() - l, r.width()), h = Math.min(b.getHeight() - t, r.height());
        if (w < 16 || h < 16) return b;
        return Bitmap.createBitmap(b, l, t, w, h);
    }

    /**
     * Automatic lighting correction (BioGuard SRS VIS-005–008): grey-world white balance (each channel gain limited to
     * 0.7–1.4, so a green canopy is not turned grey), then a gamma that moves the median brightness towards mid-grey
     * (gamma limited to 0.5–2), then the contrast stretch of {@link #enhance}. Optional in the editor: the AI models were
     * trained on uncorrected photos.
     */
    public static Bitmap autoLight(Bitmap b) {
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        long sr = 0, sg = 0, sb = 0;
        int[] hist = new int[256];
        int step = Math.max(1, px.length / 90000), n = 0;
        for (int i = 0; i < px.length; i += step) {
            int p = px[i], r = (p >> 16) & 0xFF, g = (p >> 8) & 0xFF, bl = p & 0xFF;
            sr += r; sg += g; sb += bl;
            hist[(r * 299 + g * 587 + bl * 114) / 1000]++;
            n++;
        }
        if (n == 0) return b;
        double mr = sr / (double) n, mg = sg / (double) n, mb = sb / (double) n, grey = (mr + mg + mb) / 3;
        double gr = clamp(grey / Math.max(1, mr), 0.7, 1.4), gg = clamp(grey / Math.max(1, mg), 0.7, 1.4), gb = clamp(grey / Math.max(1, mb), 0.7, 1.4);
        int median = 0, acc = 0;
        for (int i = 0; i < 256; i++) { acc += hist[i]; if (acc >= n / 2) { median = i; break; } }
        double gamma = clamp(Math.log(0.5) / Math.log(Math.max(1, Math.min(254, median)) / 255.0), 0.5, 2.0);
        int[] lr = new int[256], lg = new int[256], lb = new int[256];
        for (int v = 0; v < 256; v++) {
            lr[v] = curve(v * gr, gamma); lg[v] = curve(v * gg, gamma); lb[v] = curve(v * gb, gamma);
        }
        for (int i = 0; i < px.length; i++) {
            int p = px[i];
            px[i] = (p & 0xFF000000) | (lr[(p >> 16) & 0xFF] << 16) | (lg[(p >> 8) & 0xFF] << 8) | lb[p & 0xFF];
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        out.setPixels(px, 0, w, 0, 0, w, h);
        return enhance(out);
    }

    private static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    private static int curve(double v, double gamma) {
        return (int) Math.round(255 * Math.pow(clamp(v, 0, 255) / 255.0, gamma));
    }

    /** Automatic contrast stretch between the 2nd and 98th luminance percentiles. */
    public static Bitmap enhance(Bitmap b) {
        int[] hist = new int[256];
        int w = b.getWidth(), h = b.getHeight();
        int step = Math.max(1, Math.max(w, h) / 300);
        int n = 0;
        for (int y = 0; y < h; y += step) for (int x = 0; x < w; x += step) {
            int p = b.getPixel(x, y);
            int lum = (((p >> 16) & 0xFF) * 299 + ((p >> 8) & 0xFF) * 587 + (p & 0xFF) * 114) / 1000;
            hist[lum]++;
            n++;
        }
        int lo = 0, hi = 255, acc = 0;
        for (int i = 0; i < 256; i++) { acc += hist[i]; if (acc >= n * 0.02) { lo = i; break; } }
        acc = 0;
        for (int i = 255; i >= 0; i--) { acc += hist[i]; if (acc >= n * 0.02) { hi = i; break; } }
        if (hi - lo < 20) return b;
        float s = 255f / (hi - lo), t = -lo * s;
        ColorMatrix cm = new ColorMatrix(new float[]{s, 0, 0, 0, t, 0, s, 0, 0, t, 0, 0, s, 0, t, 0, 0, 0, 1, 0});
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        p.setColorFilter(new ColorMatrixColorFilter(cm));
        new Canvas(out).drawBitmap(b, 0, 0, p);
        return out;
    }

    public static void saveJpeg(Bitmap b, File f, int quality) throws IOException {
        try (FileOutputStream out = new FileOutputStream(f)) {
            b.compress(Bitmap.CompressFormat.JPEG, quality, out);
        }
    }

    /** Heuristic image quality check (brightness, contrast, sharpness, resolution). */
    public static class Quality {
        public int score;
        public String label;
        public double brightness, contrast, sharpness;
        public int width, height;
        public List<String> warnings = new ArrayList<>();

        public String toJson() {
            try {
                JSONObject o = new JSONObject();
                o.put("score", score); o.put("label", label);
                o.put("brightness", brightness); o.put("contrast", contrast); o.put("sharpness", sharpness);
                o.put("width", width); o.put("height", height);
                o.put("warnings", new JSONArray(warnings));
                return o.toString();
            } catch (Exception e) { return "{}"; }
        }

        public static Quality fromJson(String s) {
            Quality q = new Quality();
            try {
                JSONObject o = new JSONObject(s);
                q.score = o.optInt("score"); q.label = o.optString("label");
                q.brightness = o.optDouble("brightness"); q.contrast = o.optDouble("contrast"); q.sharpness = o.optDouble("sharpness");
                q.width = o.optInt("width"); q.height = o.optInt("height");
                JSONArray w = o.optJSONArray("warnings");
                if (w != null) for (int i = 0; i < w.length(); i++) q.warnings.add(w.getString(i));
            } catch (Exception ignored) { }
            return q;
        }
    }

    public static Quality assess(Bitmap b) {
        Quality q = new Quality();
        q.width = b.getWidth();
        q.height = b.getHeight();
        Bitmap s = scaleToMax(b, 256);
        int w = s.getWidth(), h = s.getHeight();
        double[] g = new double[w * h];
        double sum = 0;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            int p = s.getPixel(x, y);
            double v = 0.299 * ((p >> 16) & 0xFF) + 0.587 * ((p >> 8) & 0xFF) + 0.114 * (p & 0xFF);
            g[y * w + x] = v;
            sum += v;
        }
        double mean = sum / g.length, var = 0;
        for (double v : g) var += (v - mean) * (v - mean);
        q.brightness = mean;
        q.contrast = Math.sqrt(var / g.length);
        // variance of the Laplacian = focus measure
        double ls = 0, ls2 = 0;
        int ln = 0;
        for (int y = 1; y < h - 1; y++) for (int x = 1; x < w - 1; x++) {
            double lap = g[(y - 1) * w + x] + g[(y + 1) * w + x] + g[y * w + x - 1] + g[y * w + x + 1] - 4 * g[y * w + x];
            ls += lap; ls2 += lap * lap; ln++;
        }
        q.sharpness = ln == 0 ? 0 : ls2 / ln - (ls / ln) * (ls / ln);

        int pass = 0;
        if (q.brightness < 60) q.warnings.add("Image is dark. Use more light or avoid shade, or tap ☀ Light before identifying.");
        else if (q.brightness > 205) q.warnings.add("Image is over-exposed. Avoid direct glare, or tap ☀ Light before identifying.");
        else pass++;
        if (q.contrast < 28) q.warnings.add("Low contrast. Place the pest against a plain background."); else pass++;
        if (q.sharpness < 60) q.warnings.add("Image looks blurred. Hold steady and tap to focus."); else pass++;
        if (Math.min(q.width, q.height) < 480) q.warnings.add("Low resolution. Move closer or use a higher camera resolution."); else pass++;
        q.score = pass * 25;
        q.label = q.score >= 75 ? "Good" : q.score >= 50 ? "Acceptable" : "Poor";
        return q;
    }
}
