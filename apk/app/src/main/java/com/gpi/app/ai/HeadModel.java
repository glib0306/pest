package com.gpi.app.ai;

import android.content.Context;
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
 * A model trained on the phone from the user's own photos (DEC-52): head.json, a {@link HeadTrainer.Head} applied
 * to the vector of the shared {@link FeatureExtractor}. metadata.json has "format": "gpi-head" and names the
 * extractor version it was trained with; a head trained with another extractor is refused, because its
 * numbers would not mean the same.
 */
public final class HeadModel extends AiModel {
    public static final String FORMAT = "gpi-head";

    private final HeadTrainer.Head head;
    private final FeatureExtractor fx;

    private HeadModel(String[] labels, String type, JSONObject meta, boolean zh, HeadTrainer.Head head, FeatureExtractor fx) {
        super(labels, type, meta, zh);
        this.head = head;
        this.fx = fx;
    }

    public static HeadModel load(Context c, File file, String type, JSONObject meta, boolean zh) throws Exception {
        JSONArray lab = meta.optJSONArray("labels");
        if (lab == null || lab.length() < 2) throw new IllegalArgumentException("metadata.json lists no labels");
        String[] labels = new String[lab.length()];
        for (int i = 0; i < labels.length; i++) {
            Object o = lab.get(i);
            labels[i] = o instanceof JSONObject ? ((JSONObject) o).getString("id") : String.valueOf(o);
        }
        FeatureExtractor fx = FeatureExtractor.get(c);
        String want = meta.optString("features", "");
        if (!want.equals(fx.version))
            throw new IllegalArgumentException("trained with feature extractor " + want + ", this app has " + fx.version);
        HeadTrainer.Head h = HeadTrainer.Head.fromJson(new JSONObject(new String(IO.readAll(file), Charset.forName("UTF-8"))));
        if (h.classes() != labels.length) throw new IllegalArgumentException("head has " + h.classes() + " classes but " + labels.length + " labels");
        if (h.mu.length != fx.dim()) throw new IllegalArgumentException("head expects " + h.mu.length + " features, extractor gives " + fx.dim());
        return new HeadModel(labels, type, meta, zh, h, fx);
    }

    @Override
    public List<ModelRegistry.Prediction> classify(Bitmap image) {
        double[] p = head.probs(fx.embed(image));
        List<ModelRegistry.Prediction> out = new ArrayList<>();
        for (int i = 0; i < p.length; i++) out.add(new ModelRegistry.Prediction(labels[i], (float) p[i]));
        Collections.sort(out, (a, b) -> Float.compare(b.confidence, a.confidence));
        return out;
    }
}
