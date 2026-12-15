package com.gpi.app.media;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import com.gpi.app.R;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Loads photos into ImageViews off the main thread.
 * <ul>
 * <li>Sources: {@code asset:img/crop/rice.jpg} (bundled reference photos) or an absolute file path (field photos).</li>
 * <li>Decoding is downsampled to the view size (inSampleSize), so a 12 MP camera photo never reaches memory whole.</li>
 * <li>Memory cache: an LRU of decoded bitmaps sized to 1/8 of the app heap.</li>
 * <li>Disk cache: downscaled thumbnails of file photos in cache/thumbs, so lists of field photos open quickly.
 * Bundled assets need no disk cache: they are read straight from the APK.</li>
 * </ul>
 * A view that is reused for another photo before the first finishes loading never shows the wrong image: each
 * request is tagged on the view and stale results are dropped.
 */
public final class ImageLoader {
    @SuppressLint("StaticFieldLeak")   // holds only the application context (see get), which lives as long as the app
    private static ImageLoader inst;

    private final Context app;
    private final LruCache<String, Bitmap> memory;
    private final ExecutorService pool = Executors.newFixedThreadPool(2);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final File thumbs;

    public static synchronized ImageLoader get(Context c) {
        if (inst == null) inst = new ImageLoader(c.getApplicationContext());
        return inst;
    }

    private ImageLoader(Context c) {
        app = c;
        int kb = (int) (Runtime.getRuntime().maxMemory() / 1024 / 8);
        memory = new LruCache<String, Bitmap>(kb) {
            @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount() / 1024; }
        };
        thumbs = new File(c.getCacheDir(), "thumbs");
    }

    /** Shows {@code source} in {@code view}, decoded for about {@code widthPx} x {@code heightPx}. */
    public void load(ImageView view, String source, int widthPx, int heightPx) {
        final String key = source + "@" + widthPx + "x" + heightPx;
        view.setTag(R.id.image_request, key);
        Bitmap hit = memory.get(key);
        if (hit != null) { view.setImageBitmap(hit); return; }
        view.setImageDrawable(null);
        pool.execute(() -> {
            Bitmap b = decode(source, widthPx, heightPx);
            if (b != null) memory.put(key, b);
            main.post(() -> {
                if (!key.equals(view.getTag(R.id.image_request))) return;   // the view now shows something else
                if (b != null) {
                    view.setAlpha(0f);
                    view.setImageBitmap(b);
                    view.animate().alpha(1f).setDuration(180).start();
                }
            });
        });
    }

    /** True when a bundled asset exists (used to decide between a photo and an emoji badge). */
    public boolean hasAsset(String assetPath) {
        try (InputStream in = app.getAssets().open(assetPath)) { return in != null; } catch (IOException e) { return false; }
    }

    public void clearMemory() { memory.evictAll(); }

    private Bitmap decode(String source, int w, int h) {
        try {
            if (source.startsWith("asset:")) return decodeAsset(source.substring(6), w, h);
            File f = new File(source);
            if (!f.isFile()) return null;
            File t = new File(thumbs, Integer.toHexString((source + f.lastModified() + w + "x" + h).hashCode()) + ".jpg");
            if (t.isFile()) {
                Bitmap b = BitmapFactory.decodeFile(t.getAbsolutePath());
                if (b != null) return b;
            }
            BitmapFactory.Options o = bounds();
            BitmapFactory.decodeFile(source, o);
            o.inSampleSize = sample(o, w, h);
            o.inJustDecodeBounds = false;
            Bitmap b = BitmapFactory.decodeFile(source, o);
            if (b != null && (thumbs.isDirectory() || thumbs.mkdirs())) {
                try (FileOutputStream out = new FileOutputStream(t)) { b.compress(Bitmap.CompressFormat.JPEG, 82, out); } catch (IOException ignored) { /* the cache is optional */ }
            }
            return b;
        } catch (OutOfMemoryError e) {
            memory.evictAll();
            return null;
        }
    }

    private Bitmap decodeAsset(String path, int w, int h) {
        BitmapFactory.Options o = bounds();
        try (InputStream in = app.getAssets().open(path)) { BitmapFactory.decodeStream(in, null, o); } catch (IOException e) { return null; }
        o.inSampleSize = sample(o, w, h);
        o.inJustDecodeBounds = false;
        try (InputStream in = app.getAssets().open(path)) { return BitmapFactory.decodeStream(in, null, o); } catch (IOException e) { return null; }
    }

    private static BitmapFactory.Options bounds() {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        o.inPreferredConfig = Bitmap.Config.RGB_565;     // photos have no alpha; half the memory of ARGB_8888
        return o;
    }

    /** Largest power of two that keeps the decoded image at least as large as the view. */
    static int sample(BitmapFactory.Options o, int w, int h) {
        int s = 1;
        if (w <= 0 || h <= 0) return s;
        while (o.outWidth / (s * 2) >= w && o.outHeight / (s * 2) >= h) s *= 2;
        return s;
    }
}
