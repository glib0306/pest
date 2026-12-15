package com.gpi.app.ai;

import android.graphics.Bitmap;

import com.gpi.app.core.IO;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A GPI Lite model loaded from model.gpim. Runs on the phone in plain Java: no inference runtime,
 * no network. Labels may carry a title and symptom keywords (metadata.json "labels").
 */
public final class GpiLiteModel extends AiModel {
    public static final String FORMAT = "gpi-lite";
    private static final int MAX_SIDE = 2048;   // larger photos are scaled first (memory); the 64×64 box grid hides the difference

    private final GpiLiteNet[] nets;

    private GpiLiteModel(GpiLiteNet[] nets, String[] labels, String type, JSONObject meta, boolean zh) {
        super(labels, type, meta, zh);
        this.nets = nets;
    }

    /** Loads and checks a model. Throws with a readable message when the file is not a usable GPI Lite model. */
    public static GpiLiteModel load(File file, String type, JSONObject meta) throws Exception { return load(file, type, meta, false); }

    /** zh: label titles in Chinese when metadata.json has title_zh. */
    public static GpiLiteModel load(File file, String type, JSONObject meta, boolean zh) throws Exception {
        JSONObject m = new JSONObject(new String(IO.readAll(file), Charset.forName("UTF-8")));
        if (!FORMAT.equals(m.optString("format"))) throw new IllegalArgumentException("Not a GPI Lite model (format " + m.optString("format", "?") + ")");
        if (!GpiLiteFeatures.VERSION.equals(m.optString("features"))) throw new IllegalArgumentException("Model needs features " + m.optString("features") + "; this app has " + GpiLiteFeatures.VERSION);
        // one network, or an ensemble ("members") whose probabilities are averaged
        JSONArray mem = m.optJSONArray("members");
        GpiLiteNet[] nets;
        if (mem == null) nets = new GpiLiteNet[]{net(m)};
        else {
            if (mem.length() == 0) throw new IllegalArgumentException("Ensemble without members");
            nets = new GpiLiteNet[mem.length()];
            for (int i = 0; i < nets.length; i++) nets[i] = net(mem.getJSONObject(i));
        }
        for (GpiLiteNet n : nets) if (n.outputs() != nets[0].outputs()) throw new IllegalArgumentException("Ensemble members differ in outputs");
        GpiLiteNet net = nets[0];
        JSONArray lab = m.getJSONArray("labels");
        String[] labels = new String[lab.length()];
        for (int i = 0; i < labels.length; i++) labels[i] = lab.getString(i);
        if (labels.length != net.outputs()) throw new IllegalArgumentException("Model has " + net.outputs() + " outputs but " + labels.length + " labels");
        return new GpiLiteModel(nets, labels, type, meta, zh);
    }

    private static GpiLiteNet net(JSONObject m) throws Exception {
        double[] mean = vec(m.getJSONArray("mean")), std = vec(m.getJSONArray("std"));
        if (mean.length != GpiLiteFeatures.SIZE) throw new IllegalArgumentException("Model expects " + mean.length + " features");
        JSONArray layers = m.getJSONArray("layers");
        double[][][] w = new double[layers.length()][][];
        double[][] b = new double[layers.length()][];
        for (int l = 0; l < layers.length(); l++) {
            JSONObject L = layers.getJSONObject(l);
            JSONArray rows = L.getJSONArray("w");
            w[l] = new double[rows.length()][];
            for (int o = 0; o < rows.length(); o++) w[l][o] = vec(rows.getJSONArray(o));
            b[l] = vec(L.getJSONArray("b"));
        }
        return new GpiLiteNet(mean, std, w, b);
    }

    private static double[] vec(JSONArray a) throws Exception {
        double[] v = new double[a.length()];
        for (int i = 0; i < v.length; i++) v[i] = a.getDouble(i);
        return v;
    }

    /** The features of a photo (GpiLiteFeatures.SIZE numbers), as used by every GPI Lite model. */
    public static double[] features(Bitmap img) {
        Bitmap b = ImageTools.scaleToMax(img, MAX_SIDE);
        int w = b.getWidth(), h = b.getHeight();
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);
        return GpiLiteFeatures.fromPixels(px, w, h);
    }

    @Override
    public List<ModelRegistry.Prediction> classify(Bitmap image) {
        return classify(features(image));
    }

    /** Probabilities in label order (mean over ensemble members). */
    public double[] probs(double[] features) {
        double[] p = new double[labels.length];
        for (GpiLiteNet n : nets) {
            double[] q = n.predict(features);
            for (int i = 0; i < p.length; i++) p[i] += q[i] / nets.length;
        }
        return p;
    }

    public List<ModelRegistry.Prediction> classify(double[] features) {
        double[] p = probs(features);
        List<ModelRegistry.Prediction> out = new ArrayList<>();
        for (int i = 0; i < p.length; i++) out.add(new ModelRegistry.Prediction(labels[i], (float) p[i]));
        Collections.sort(out, (a, c) -> Float.compare(c.confidence, a.confidence));
        return out;
    }

    /**
     * Where on the photo this model sees its classes (sliding windows, see GpiLiteLocator).
     * Region coordinates are in the working image (result width × height).
     */
    @Override
    public GpiLiteLocator.Result locate(Bitmap img) {
        int[] ws = GpiLiteLocator.workSize(img.getWidth(), img.getHeight());
        Bitmap b = ws[0] == img.getWidth() && ws[1] == img.getHeight() ? img : Bitmap.createScaledBitmap(img, ws[0], ws[1], true);
        int[] px = new int[ws[0] * ws[1]];
        b.getPixels(px, 0, ws[0], 0, 0, ws[0], ws[1]);
        return locate(px, ws[0], ws[1]);
    }

    /** As above, on packed RGB pixels already at the working size. */
    public GpiLiteLocator.Result locate(int[] px, int w, int h) {
        return GpiLiteLocator.locate(px, w, h, labels, this::probs, possible);
    }
}
