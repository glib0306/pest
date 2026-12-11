package com.gpi.app.ai;

import android.content.ContentValues;
import android.content.Context;
import android.graphics.Bitmap;

import com.gpi.app.core.Db;
import com.gpi.app.core.IO;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Row;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Local AI model lifecycle (SRS 4.9, 4.10): scan, validate checksum, activate, disable, restore.
 * Models are copied to GPI/AI/Models/<Type>/<ModelId>/ with model.tflite + metadata.json (+ labels.txt).
 *
 * Inference runs behind the {@link Classifier} interface (SRS 4.8). This build does not bundle an
 * inference runtime yet, so verified models are listed but not executed, and the app uses manual
 * identification. No inference is ever sent off the device.
 */
public final class ModelRegistry {
    private ModelRegistry() {}

    public static final String[] TYPES = {"PestClassifier", "PestDetector", "LeafSymptom", "SpeciesComparison", "PestRisk", "KnowledgeAssistant"};
    public static final boolean RUNTIME_AVAILABLE = false;
    public static final String RUNTIME_NOTE = "The TensorFlow Lite runtime is not bundled in this build (planned for Phase 07). Models can be installed and verified, but not executed yet.";

    /** Result of one model prediction. */
    public static class Prediction {
        public String label;
        public float confidence;
        public Prediction(String l, float c) { label = l; confidence = c; }
    }

    /** Model interface: implementations wrap a local runtime. */
    public interface Classifier {
        String versionLabel();
        List<Prediction> classify(Bitmap image) throws Exception;
    }

    /** Returns the active, verified pest classifier, or null if none can run on this build. */
    public static Classifier activeClassifier(Context c) {
        if (!RUNTIME_AVAILABLE) return null;
        return null;
    }

    public static List<String> scan(Context c) {
        List<String> log = new ArrayList<>();
        Db db = Db.get(c);
        File root = Paths.models(c);
        for (String type : TYPES) {
            File td = new File(root, type);
            File[] dirs = td.listFiles();
            if (dirs == null) continue;
            for (File d : dirs) {
                if (!d.isDirectory()) continue;
                try {
                    File meta = new File(d, "metadata.json");
                    if (!meta.exists()) { log.add("✗ " + type + "/" + d.getName() + ": metadata.json missing"); continue; }
                    JSONObject m = new JSONObject(new String(IO.readAll(meta), Charset.forName("UTF-8")));
                    String id = m.optString("id", d.getName());
                    String version = m.optString("version", "0");
                    File model = new File(d, m.optString("file", "model.tflite"));
                    boolean ok;
                    String msg;
                    String sum = model.exists() ? IO.sha256(model) : "";
                    if (!model.exists()) { ok = false; msg = "Model file " + model.getName() + " missing"; }
                    else if (!m.has("checksum")) { ok = false; msg = "metadata.json has no checksum"; }
                    else if (!m.optString("checksum").toLowerCase(Locale.US).replace("sha256:", "").equals(sum)) { ok = false; msg = "Checksum mismatch: file is damaged or was modified"; }
                    else { ok = true; msg = "Checksum verified (SHA-256)"; }
                    String key = type + "/" + id;
                    long mid = db.num("SELECT id FROM ai_models WHERE model_key=?", key);
                    if (mid == 0) {
                        ContentValues v = new ContentValues();
                        v.put("model_key", key);
                        v.put("type", type);
                        v.put("name", m.optString("name", id));
                        v.put("status", "disabled");
                        mid = db.insert("ai_models", v);
                    }
                    ContentValues v = new ContentValues();
                    v.put("model_id", mid);
                    v.put("version", version);
                    v.put("path", model.getAbsolutePath());
                    v.put("checksum", sum);
                    v.put("metadata_json", m.toString());
                    v.put("installed_at", System.currentTimeMillis());
                    v.put("verified", ok ? 1 : 0);
                    v.put("verify_message", msg);
                    db.w().insertWithOnConflict("ai_model_versions", null, v, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE);
                    log.add((ok ? "✓ " : "✗ ") + key + " v" + version + ": " + msg);
                } catch (Exception e) {
                    log.add("✗ " + type + "/" + d.getName() + ": " + e.getMessage());
                }
            }
        }
        if (log.isEmpty()) log.add("No model folders found.");
        db.audit("ai.scan", log.size() + " entries");
        return log;
    }

    public static List<Row> models(Context c) {
        return Db.get(c).rows("SELECT m.*, v.version, v.verified, v.verify_message, v.metadata_json, v.checksum, v.path FROM ai_models m LEFT JOIN ai_model_versions v ON v.id = m.active_version_id ORDER BY m.type, m.name");
    }

    public static List<Row> versions(Context c, long modelId) {
        return Db.get(c).rows("SELECT * FROM ai_model_versions WHERE model_id=? ORDER BY installed_at DESC", modelId);
    }

    public static String activate(Context c, long modelId, long versionId) {
        Db db = Db.get(c);
        Row v = db.row("SELECT * FROM ai_model_versions WHERE id=?", versionId);
        if (v == null) return "Version not found";
        if (v.l("verified") != 1) return "Only verified models can be activated.";
        db.exec("UPDATE ai_models SET status='active', active_version_id=? WHERE id=?", versionId, modelId);
        db.audit("ai.activate", modelId + " v" + v.s("version"));
        return null;
    }

    public static void disable(Context c, long modelId) {
        Db.get(c).exec("UPDATE ai_models SET status='disabled' WHERE id=?", modelId);
        Db.get(c).audit("ai.disable", String.valueOf(modelId));
    }
}
