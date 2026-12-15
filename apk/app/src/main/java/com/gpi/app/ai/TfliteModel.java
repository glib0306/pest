package com.gpi.app.ai;

import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;
import org.tensorflow.lite.Interpreter;

import java.io.File;
import java.io.FileInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A convolutional image classifier (for example MobileNetV3 with a GPI head) run by TensorFlow Lite on the phone
 * (DEC-45). Made by self-study/cnn.py; metadata.json describes it:
 * <pre>
 *   "format": "tflite", "file": "model.tflite",
 *   "input": {"size": 224, "scale": 1.0, "offset": 0.0},   // pixel value v (0..255) becomes v * scale + offset
 *   "output": "logits",                                    // or "probabilities"
 *   "calibration": {"temperature": 1.7},                   // temperature scaling of the logits
 *   "labels": [...], "thresholds": {...}, "validation": {...}
 * </pre>
 * The photo is scaled to size × size (whole photo, no crop), as in training. Probabilities are softmax(logits / T).
 */
public final class TfliteModel extends AiModel {
    public static final String FORMAT = "tflite";

    private final Interpreter tflite;
    private final int size;
    private final float scale, offset, temperature;
    private final boolean logits;

    private TfliteModel(Interpreter tflite, String[] labels, String type, JSONObject meta, boolean zh) {
        super(labels, type, meta, zh);
        this.tflite = tflite;
        JSONObject in = meta.optJSONObject("input");
        size = in == null ? 224 : in.optInt("size", 224);
        scale = in == null ? 1f : (float) in.optDouble("scale", 1.0);
        offset = in == null ? 0f : (float) in.optDouble("offset", 0.0);
        JSONObject cal = meta.optJSONObject("calibration");
        float t = cal == null ? 1f : (float) cal.optDouble("temperature", 1.0);
        temperature = t > 0.05f && t < 20f ? t : 1f;
        logits = !"probabilities".equals(meta.optString("output", "logits"));
    }

    public static TfliteModel load(File file, String type, JSONObject meta, boolean zh) throws Exception {
        JSONArray lab = meta.optJSONArray("labels");
        if (lab == null || lab.length() < 2) throw new IllegalArgumentException("metadata.json lists no labels");
        String[] labels = new String[lab.length()];
        for (int i = 0; i < labels.length; i++) {
            Object o = lab.get(i);
            labels[i] = o instanceof JSONObject ? ((JSONObject) o).getString("id") : String.valueOf(o);
        }
        MappedByteBuffer buf;
        try (FileInputStream fis = new FileInputStream(file); FileChannel ch = fis.getChannel()) {
            buf = ch.map(FileChannel.MapMode.READ_ONLY, 0, ch.size());
        }
        Interpreter.Options opt = new Interpreter.Options();
        opt.setNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())));
        Interpreter it = new Interpreter(buf, opt);
        int[] inShape = it.getInputTensor(0).shape(), outShape = it.getOutputTensor(0).shape();
        int want = meta.optJSONObject("input") == null ? 224 : meta.optJSONObject("input").optInt("size", 224);
        if (inShape.length != 4 || inShape[1] != want || inShape[2] != want || inShape[3] != 3) {
            it.close();
            throw new IllegalArgumentException("Model input is " + java.util.Arrays.toString(inShape) + ", expected [1, " + want + ", " + want + ", 3]");
        }
        if (outShape[outShape.length - 1] != labels.length) {
            it.close();
            throw new IllegalArgumentException("Model has " + outShape[outShape.length - 1] + " outputs but " + labels.length + " labels");
        }
        return new TfliteModel(it, labels, type, meta, zh);
    }

    /** Probabilities in label order. */
    public synchronized double[] probs(Bitmap img) {
        Bitmap b = Bitmap.createScaledBitmap(img, size, size, true);
        int[] px = new int[size * size];
        b.getPixels(px, 0, size, 0, 0, size, size);
        ByteBuffer in = ByteBuffer.allocateDirect(4 * 3 * size * size).order(ByteOrder.nativeOrder());
        for (int p : px) {
            in.putFloat(((p >> 16) & 0xFF) * scale + offset);
            in.putFloat(((p >> 8) & 0xFF) * scale + offset);
            in.putFloat((p & 0xFF) * scale + offset);
        }
        in.rewind();
        float[][] out = new float[1][labels.length];
        tflite.run(in, out);
        double[] q = new double[labels.length];
        if (!logits) {
            for (int i = 0; i < q.length; i++) q[i] = out[0][i];
            return q;
        }
        double max = Double.NEGATIVE_INFINITY, sum = 0;
        for (float v : out[0]) max = Math.max(max, v / temperature);
        for (int i = 0; i < q.length; i++) { q[i] = Math.exp(out[0][i] / temperature - max); sum += q[i]; }
        for (int i = 0; i < q.length; i++) q[i] /= sum;
        return q;
    }

    @Override
    public synchronized void close() { tflite.close(); }

    @Override
    public List<ModelRegistry.Prediction> classify(Bitmap image) {
        double[] p = probs(image);
        List<ModelRegistry.Prediction> out = new ArrayList<>();
        for (int i = 0; i < p.length; i++) out.add(new ModelRegistry.Prediction(labels[i], (float) p[i]));
        Collections.sort(out, (a, c) -> Float.compare(c.confidence, a.confidence));
        return out;
    }
}
