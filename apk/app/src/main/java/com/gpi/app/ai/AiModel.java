package com.gpi.app.ai;

import android.graphics.Bitmap;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * An installed image model, whatever engine runs it (SRS 4.8):
 * <ul>
 * <li>{@link GpiLiteModel}: model.gpim, the built-in GPI Lite engine (colour and texture features + small network);</li>
 * <li>{@link TfliteModel}: model.tflite, a convolutional network (e.g. MobileNetV3) run by TensorFlow Lite (DEC-45).</li>
 * </ul>
 * ModelRegistry.load picks the engine. Both read the same metadata.json: label titles and keywords, confidence thresholds and the field-validation record.
 * A model not validated on real field photos never reports "Likely" (DEC-40).
 */
public abstract class AiModel implements ModelRegistry.Classifier {
    protected final String[] labels;
    private final String type, label;
    private final Map<String, String> titles = new HashMap<>(), keywords = new HashMap<>();
    final float likely, margin, possible;
    private final boolean fieldValidated;

    protected AiModel(String[] labels, String type, JSONObject meta, boolean zh) {
        this.labels = labels;
        this.type = type;
        this.label = meta.optString("name", meta.optString("id", "AI model")) + " v" + meta.optString("version", "?");
        JSONArray info = meta.optJSONArray("labels");
        if (info != null) for (int i = 0; i < info.length(); i++) {
            JSONObject o = info.optJSONObject(i);
            if (o == null) continue;
            String t = o.optString("title", o.optString("id"));
            titles.put(o.optString("id"), zh && o.has("title_zh") ? o.optString("title_zh") : t);
            if (o.has("keywords")) keywords.put(o.optString("id"), o.optString("keywords"));
        }
        JSONObject t = meta.optJSONObject("thresholds");
        likely = t == null ? 0.80f : (float) t.optDouble("likely", 0.80);
        margin = t == null ? 0.20f : (float) t.optDouble("margin", 0.20);
        possible = t == null ? 0.50f : (float) t.optDouble("possible", 0.50);
        JSONObject v = meta.optJSONObject("validation");
        fieldValidated = v != null && v.optBoolean("field", false);
    }

    /** True only when metadata.json records a passed validation on real, labelled field photos. */
    public boolean fieldValidated() { return fieldValidated; }

    @Override public String versionLabel() { return label; }
    @Override public String type() { return type; }
    public String title(String id) { String t = titles.get(id); return t == null || t.isEmpty() ? id : t; }
    public String keywords(String id) { return keywords.get(id); }

    /** Predictions for a photo, most likely first. */
    @Override public abstract List<ModelRegistry.Prediction> classify(Bitmap image) throws Exception;

    /** Releases native resources (TensorFlow Lite interpreter). */
    public void close() {}

    /** Where on the photo the model sees its classes, or null when this engine cannot show areas. */
    public GpiLiteLocator.Result locate(Bitmap img) { return null; }

    /** Confidence level with this model's own thresholds (metadata.json "thresholds"), capped until field-validated. */
    public String level(List<ModelRegistry.Prediction> p) { return Confidence.cap(Confidence.level(p, likely, margin, possible), fieldValidated); }
}
