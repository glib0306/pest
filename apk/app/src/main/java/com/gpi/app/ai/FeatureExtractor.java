package com.gpi.app.ai;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.Matrix;

import com.gpi.app.core.IO;

import org.json.JSONObject;
import org.tensorflow.lite.Interpreter;

import java.io.FileInputStream;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.Charset;

/**
 * The GPI feature extractor (DEC-52): the frozen ImageNet MobileNetV3-Large backbone of the preinstalled CNN models,
 * exported by self-study/cnn.py features to assets/ai_base/. It turns a photo into a vector of 960 numbers; the
 * models the phone trains from the user's own photos ({@link HeadTrainer}) work on these vectors.
 *
 * The photo is scaled to 224 × 224 as a whole, as for the other TensorFlow Lite models. The asset also holds the
 * vectors of 180 background photos (healthy leaves and scenes without plants): the "other" class of every model
 * trained on the phone, so a photo of something the user never taught is not forced onto a taught organism.
 */
public final class FeatureExtractor {
    public static final String DIR = "ai_base/gpi-features_v1.0.0";
    private static FeatureExtractor instance;

    private final Interpreter tflite;
    private final int size, dim;
    public final String version;
    private float[][] background;
    private final Context app;

    private FeatureExtractor(Context c) throws Exception {
        app = c.getApplicationContext();
        JSONObject meta;
        try (InputStream in = app.getAssets().open(DIR + "/metadata.json")) {
            meta = new JSONObject(new String(IO.readAll(in), Charset.forName("UTF-8")));
        }
        size = meta.getJSONObject("input").optInt("size", 224);
        dim = meta.getInt("dim");
        version = meta.optString("id", "gpi-features") + " v" + meta.optString("version", "?");
        MappedByteBuffer buf;
        try (AssetFileDescriptor fd = app.getAssets().openFd(DIR + "/model.tflite");
             FileInputStream fis = fd.createInputStream(); FileChannel ch = fis.getChannel()) {
            buf = ch.map(FileChannel.MapMode.READ_ONLY, fd.getStartOffset(), fd.getDeclaredLength());
        }
        Interpreter.Options opt = new Interpreter.Options();
        opt.setNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())));
        tflite = new Interpreter(buf, opt);
        int out = tflite.getOutputTensor(0).shape()[1];
        if (out != dim) { tflite.close(); throw new IllegalStateException("Feature extractor gives " + out + " values, metadata says " + dim); }
    }

    /** The shared extractor, loaded on first use. Call from a background thread. */
    public static synchronized FeatureExtractor get(Context c) throws Exception {
        if (instance == null) instance = new FeatureExtractor(c);
        return instance;
    }

    public int dim() { return dim; }

    /** Feature vector of a photo. */
    // the last photo embedded: the species model and the user's own model (Teach GPI) read the same photo
    private java.lang.ref.WeakReference<Bitmap> lastImg;
    private int lastGen;
    private float[] lastOut;

    public synchronized float[] embed(Bitmap img) {
        if (lastImg != null && img == lastImg.get() && img.getGenerationId() == lastGen && lastOut != null) return lastOut.clone();
        float[] v = run(img);
        lastImg = new java.lang.ref.WeakReference<>(img); lastGen = img.getGenerationId(); lastOut = v.clone();
        return v;
    }

    private float[] run(Bitmap img) {
        Bitmap b = Bitmap.createScaledBitmap(img, size, size, true);
        int[] px = new int[size * size];
        b.getPixels(px, 0, size, 0, 0, size, size);
        ByteBuffer in = ByteBuffer.allocateDirect(4 * 3 * size * size).order(ByteOrder.nativeOrder());
        for (int p : px) {
            in.putFloat((p >> 16) & 0xFF);
            in.putFloat((p >> 8) & 0xFF);
            in.putFloat(p & 0xFF);
        }
        in.rewind();
        float[][] out = new float[1][dim];
        tflite.run(in, out);
        return out[0];
    }

    /** Feature vector of the mirror image: a second training example from the same photo. */
    public float[] embedMirrored(Bitmap img) {
        Matrix m = new Matrix();
        m.preScale(-1, 1);
        return embed(Bitmap.createBitmap(img, 0, 0, img.getWidth(), img.getHeight(), m, false));
    }

    /** Vectors of the background photos ("other" class), read once from background.bin. */
    public synchronized float[][] background() throws Exception {
        if (background != null) return background;
        byte[] raw;
        try (InputStream in = app.getAssets().open(DIR + "/background.bin")) { raw = IO.readAll(in); }
        ByteBuffer bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        if (raw.length < 12 || bb.get(0) != 'G' || bb.get(1) != 'P' || bb.get(2) != 'I' || bb.get(3) != 'F')
            throw new IllegalStateException("background.bin is not a GPI feature file");
        int n = bb.getInt(4), d = bb.getInt(8);
        if (d != dim || raw.length != 12 + 4L * n * d) throw new IllegalStateException("background.bin does not match the extractor");
        bb.position(12);
        float[][] v = new float[n][d];
        for (int i = 0; i < n; i++) for (int j = 0; j < d; j++) v[i][j] = bb.getFloat();
        background = v;
        return v;
    }

    /** Vector stored in the database as little-endian float32 bytes. */
    public static byte[] toBytes(float[] v) {
        ByteBuffer bb = ByteBuffer.allocate(4 * v.length).order(ByteOrder.LITTLE_ENDIAN);
        for (float x : v) bb.putFloat(x);
        return bb.array();
    }

    public static float[] fromBytes(byte[] b) {
        ByteBuffer bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
        float[] v = new float[b.length / 4];
        for (int i = 0; i < v.length; i++) v[i] = bb.getFloat();
        return v;
    }
}
