package com.gpi.app.ai;

import android.content.ContentValues;
import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;

import com.gpi.app.core.Db;
import com.gpi.app.core.IO;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Row;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Locale;

/**
 * Local AI model lifecycle (SRS 4.9, 4.10): scan, validate checksum, activate, disable, restore.
 * Models live in GPI/AI/Models/<Type>/<ModelId>/ with metadata.json and model.gpim (GPI Lite) or model.tflite (DEC-45).
 *
 * Inference runs behind the {@link Classifier} interface (SRS 4.8) with the built-in GPI Lite engine
 * ({@link GpiLiteModel}): plain Java, no separate runtime; convolutional models run with TensorFlow Lite ({@link TfliteModel}). A baseline LeafSymptom model ships inside the
 * app (assets/ai) and is installed and activated on first start; models trained or re-trained with the
 * self-study project are copied in by USB or SD card. No inference is ever sent off the device.
 */
public final class ModelRegistry {
    private ModelRegistry() {}

    public static final String[] TYPES = {"PestClassifier", "MyOrganisms", "PestDetector", "LeafSymptom", "CropClassifier", "SpeciesComparison", "PestRisk", "KnowledgeAssistant"};
    /** Types the identification screen runs: species classifier, the user's own organisms (Teach GPI), leaf symptom model and crop classifier. */
    public static final String[] RUN_TYPES = {"PestClassifier", "MyOrganisms", "LeafSymptom", "CropClassifier"};
    /** Types whose labels are organism codes: their answers are merged into one species list. */
    public static final String[] SPECIES_TYPES = {"PestClassifier", "MyOrganisms"};

    static boolean isBackground(String label) {
        return "other".equalsIgnoreCase(label) || "not_a_pest".equalsIgnoreCase(label) || "not_a_leaf".equalsIgnoreCase(label);
    }

    /**
     * Merges the answers of several species models (organism codes as labels). An organism gets the highest
     * probability any model gives it; "other" gets the lowest of the models' "other" probabilities, because a photo
     * shows none of the known organisms only when no model recognises it. Sorted, highest first.
     */
    public static List<Prediction> mergeSpecies(List<List<Prediction>> answers) {
        java.util.Map<String, Float> best = new java.util.LinkedHashMap<>();
        float other = 1f;
        boolean anyOther = false;
        for (List<Prediction> a : answers) {
            float o = 0f;
            for (Prediction p : a) {
                if (isBackground(p.label)) { o += p.confidence; continue; }
                Float b = best.get(p.label);
                if (b == null || p.confidence > b) best.put(p.label, p.confidence);
            }
            other = Math.min(other, o);
            anyOther = true;
        }
        List<Prediction> out = new ArrayList<>();
        for (java.util.Map.Entry<String, Float> e : best.entrySet()) out.add(new Prediction(e.getKey(), e.getValue()));
        if (anyOther && other > 0) out.add(new Prediction("other", other));
        java.util.Collections.sort(out, (x, y) -> Float.compare(y.confidence, x.confidence));
        return out;
    }
    /**
     * Multi-image confirmation (DEC-64): one answer per photo of the same plant, combined by the mean confidence of
     * each label over all photos. A label missing from one photo's answer counts as 0 there, so it can only lose.
     */
    public static List<Prediction> mean(List<List<Prediction>> perPhoto) {
        java.util.Map<String, Float> sum = new java.util.LinkedHashMap<>();
        for (List<Prediction> a : perPhoto)
            for (Prediction p : a) { Float s = sum.get(p.label); sum.put(p.label, (s == null ? 0f : s) + p.confidence); }
        List<Prediction> out = new ArrayList<>();
        int n = Math.max(1, perPhoto.size());
        for (java.util.Map.Entry<String, Float> e : sum.entrySet()) out.add(new Prediction(e.getKey(), e.getValue() / n));
        java.util.Collections.sort(out, (x, y) -> Float.compare(y.confidence, x.confidence));
        return out;
    }

    /** How many photos have the combined answer's top label as their own top label. */
    public static int agreeing(List<List<Prediction>> perPhoto, List<Prediction> combined) {
        if (combined.isEmpty()) return 0;
        int n = 0;
        for (List<Prediction> a : perPhoto) if (!a.isEmpty() && a.get(0).label.equals(combined.get(0).label)) n++;
        return n;
    }

    static final String BUNDLED = "ai";

    /** Result of one model prediction. */
    public static class Prediction {
        public String label;
        public float confidence;
        public Prediction(String l, float c) { label = l; confidence = c; }
    }

    /** Model interface (SRS 4.8): implemented by AiModel (GPI Lite engine or TensorFlow Lite). */
    public interface Classifier {
        String versionLabel();
        String type();
        List<Prediction> classify(Bitmap image) throws Exception;
    }

    private static final Map<String, AiModel> cache = new HashMap<>();

    /** The active, verified model of a type, or null when none is active or it cannot be loaded. */
    public static synchronized AiModel active(Context c, String type) {
        Row r = Db.get(c).row("SELECT v.path, v.checksum, v.metadata_json FROM ai_models m JOIN ai_model_versions v ON v.id=m.active_version_id " +
                "WHERE m.type=? AND m.status='active' AND v.verified=1 ORDER BY m.id LIMIT 1", type);
        if (r == null) return null;
        boolean zh = com.gpi.app.core.I18n.zh(c);
        String key = r.s("path") + "#" + r.s("checksum") + (zh ? "#zh" : "");
        AiModel m = cache.get(key);
        if (m != null) return m;
        try {
            File f = new File(r.s("path"));
            if (!f.exists() || !IO.sha256(f).equals(r.s("checksum"))) return null;   // changed since it was verified
            m = load(c, f, type, new JSONObject(r.s("metadata_json")), zh);
            cache.put(key, m);
            return m;
        } catch (Exception e) {
            return null;
        }
    }

    /** Loads a model file with the engine its format needs (metadata.json "format": "tflite", "gpi-head", or GPI Lite). */
    public static AiModel load(Context c, File file, String type, JSONObject meta, boolean zh) throws Exception {
        if (HeadModel.FORMAT.equals(meta.optString("format"))) return HeadModel.load(c, file, type, meta, zh);
        if (TfliteModel.FORMAT.equals(meta.optString("format")) || file.getName().endsWith(".tflite"))
            return TfliteModel.load(file, type, meta, zh);
        return GpiLiteModel.load(file, type, meta, zh);
    }

    /** Active models the identification screen runs, in RUN_TYPES order. */
    public static List<AiModel> activeClassifiers(Context c) {
        List<AiModel> out = new ArrayList<>();
        for (String t : RUN_TYPES) { AiModel m = active(c, t); if (m != null) out.add(m); }
        return out;
    }

    /**
     * Installs the models shipped in assets/ai/<Type>/<ModelId>/ into GPI/AI/Models (first start, or when the
     * app brings a newer copy), verifies them, and activates each one when its type has no active model yet.
     * A bundled model whose metadata.json lists "replaces": ["<old model id>"] takes over from that model when the
     * old one is active (for example the TFLite leaf model replacing the GPI Lite baseline, DEC-45).
     * A model the user disabled stays disabled.
     */
    public static void installBundled(Context c) {
        try {
            AssetManager am = c.getAssets();
            String[] types = am.list(BUNDLED);
            if (types == null) return;
            boolean changed = false;
            List<String> keys = new ArrayList<>();
            java.util.Map<String, JSONArray> replaces = new java.util.HashMap<>();
            for (String type : types) {
                String[] ids = am.list(BUNDLED + "/" + type);
                if (ids == null) continue;
                for (String id : ids) {
                    String src = BUNDLED + "/" + type + "/" + id;
                    String[] files = am.list(src);
                    if (files == null || files.length == 0) continue;
                    File dst = new File(Paths.models(c), type + "/" + id);
                    if (!dst.exists()) dst.mkdirs();
                    for (String f : files) {
                        byte[] want = IO.readAll(am.open(src + "/" + f));
                        File out = new File(dst, f);
                        if (out.exists() && IO.sha256(out).equals(IO.sha256(want))) continue;
                        java.io.FileOutputStream os = new java.io.FileOutputStream(out);
                        try { os.write(want); } finally { os.close(); }
                        changed = true;
                    }
                    JSONObject m = new JSONObject(new String(IO.readAll(new File(dst, "metadata.json")), Charset.forName("UTF-8")));
                    keys.add(type + "/" + m.optString("id", id) + "@" + m.optString("version", "0"));
                    if (m.optJSONArray("replaces") != null) replaces.put(type + "/" + m.optString("id", id), m.optJSONArray("replaces"));
                }
            }
            Db db = Db.get(c);
            boolean missing = false;
            for (String k : keys) {
                String key = k.substring(0, k.indexOf('@')), ver = k.substring(k.indexOf('@') + 1);
                if (db.num("SELECT COUNT(*) FROM ai_model_versions v JOIN ai_models m ON m.id=v.model_id WHERE m.model_key=? AND v.version=?", key, ver) == 0) missing = true;
            }
            if (changed || missing) scan(c);
            for (String k : keys) {
                String key = k.substring(0, k.indexOf('@')), ver = k.substring(k.indexOf('@') + 1);
                Row m = db.row("SELECT * FROM ai_models WHERE model_key=?", key);
                if (m == null) continue;
                Row v = db.row("SELECT id, verified FROM ai_model_versions WHERE model_id=? AND version=?", m.l("id"), ver);
                if (v == null || v.l("verified") != 1) continue;
                boolean typeActive = db.num("SELECT COUNT(*) FROM ai_models WHERE type=? AND status='active'", m.s("type")) > 0;
                boolean userDisabled = db.num("SELECT COUNT(*) FROM audit_log WHERE action='ai.disable' AND detail=?", String.valueOf(m.l("id"))) > 0;
                if (!typeActive && !userDisabled) activate(c, m.l("id"), v.l("id"));
                else if (!userDisabled && !"active".equals(m.s("status")) && replacesActive(db, m.s("type"), replaces.get(key)))
                    activate(c, m.l("id"), v.l("id"));   // a new bundled model replaces the old one of its type
                else if ("active".equals(m.s("status")) && m.l("active_version_id") != v.l("id") && olderThan(db, m.l("active_version_id"), ver))
                    activate(c, m.l("id"), v.l("id"));   // app update brought a newer bundled version
            }
        } catch (Exception ignored) {
            // the app works without models; the AI screen shows what is installed
        }
    }

    /** True when the active model of this type is one of the listed model IDs. */
    private static boolean replacesActive(Db db, String type, JSONArray ids) {
        if (ids == null) return false;
        Row a = db.row("SELECT model_key FROM ai_models WHERE type=? AND status='active'", type);
        if (a == null) return false;
        for (int i = 0; i < ids.length(); i++)
            if ((type + "/" + ids.optString(i)).equals(a.s("model_key"))) return true;
        return false;
    }

    private static boolean olderThan(Db db, long versionId, String bundled) {
        Row r = db.row("SELECT version FROM ai_model_versions WHERE id=?", versionId);
        return r != null && compareVersions(r.s("version"), bundled) < 0;
    }

    static int compareVersions(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? parse(x[i]) : 0, q = i < y.length ? parse(y[i]) : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }

    private static int parse(String s) { try { return Integer.parseInt(s.replaceAll("\\D", "")); } catch (Exception e) { return 0; } }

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
                    File model = new File(d, m.optString("file", TfliteModel.FORMAT.equals(m.optString("format")) ? "model.tflite" : HeadModel.FORMAT.equals(m.optString("format")) ? "head.json" : "model.gpim"));
                    boolean ok;
                    String msg;
                    String sum = model.exists() ? IO.sha256(model) : "";
                    if (!model.exists()) { ok = false; msg = "Model file " + model.getName() + " missing"; }
                    else if (!m.has("checksum")) { ok = false; msg = "metadata.json has no checksum"; }
                    else if (!m.optString("checksum").toLowerCase(Locale.US).replace("sha256:", "").equals(sum)) { ok = false; msg = "Checksum mismatch: file is damaged or was modified"; }
                    else {
                        try {
                            load(c, model, type, m, false).close();
                            ok = true;
                            msg = "Checksum verified (SHA-256) · runs on this device";
                        } catch (Exception e) {
                            ok = false;
                            msg = "Checksum verified, but the model cannot run in GPI: " + e.getMessage();
                        }
                    }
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
                    // update in place: replacing the row would change its id and orphan active_version_id
                    long vid = db.num("SELECT id FROM ai_model_versions WHERE model_id=? AND version=?", mid, version);
                    if (vid == 0) db.insert("ai_model_versions", v);
                    else db.w().update("ai_model_versions", v, "id=?", new String[]{String.valueOf(vid)});
                    cache.clear();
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
        Row m = db.row("SELECT type FROM ai_models WHERE id=?", modelId);
        // one active model per type: the identification screen runs exactly one of each
        if (m != null) db.exec("UPDATE ai_models SET status='disabled' WHERE type=? AND id<>? AND status='active'", m.s("type"), modelId);
        db.exec("UPDATE ai_models SET status='active', active_version_id=? WHERE id=?", versionId, modelId);
        db.audit("ai.activate", modelId + " v" + v.s("version"));
        return null;
    }

    public static void disable(Context c, long modelId) {
        Db.get(c).exec("UPDATE ai_models SET status='disabled' WHERE id=?", modelId);
        Db.get(c).audit("ai.disable", String.valueOf(modelId));
    }
}
