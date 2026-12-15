package com.gpi.app.ai;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;

import com.gpi.app.core.Db;
import com.gpi.app.core.IO;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Row;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * On-phone self-study (DEC-52): the user teaches GPI organisms with their own photos, and the phone trains a
 * species classifier (type PestClassifier, labels = organism codes) without any computer or network.
 *
 * Photos come from the user's confirmed identifications (the organism chosen on the result screen) or are added
 * with a label on the self-study screen; they are copied to GPI/AI/SelfStudy/&lt;code&gt;/, so they can also be used
 * by the self-study project on a PC. Training computes each photo's feature vector once (and of its mirror image),
 * adds the bundled background photos as the class "other", keeps about one photo in five of every organism with at
 * least ten photos aside, trains {@link HeadTrainer} on the rest and measures it on the photos kept aside. The model is
 * written as a normal model folder with a SHA-256 checksum, verified by {@link ModelRegistry#scan} and activated.
 *
 * The labels are the user's own, so the measured accuracy is agreement with the user's labels, not a field
 * validation against reference identifications: the model stays capped at "Possible, please verify" like every
 * model that has not passed the field-validation gate.
 */
public final class SelfStudy {
    private SelfStudy() {}

    public static final String TYPE = "MyOrganisms", MODEL_ID = "gpi-my-organisms", OTHER = "other";
    public static final int MIN_PER_LABEL = 5, MIN_LABELS = 1, HOLDOUT_FROM = 10;

    /** Photos per organism code, most first. */
    public static List<Row> counts(Context c) {
        return Db.get(c).rows("SELECT s.label, COUNT(*) n, p.scientific_name sci, p.category FROM self_study_samples s " +
                "LEFT JOIN pests p ON p.code=s.label GROUP BY s.label ORDER BY n DESC, s.label");
    }

    public static long total(Context c) { return Db.get(c).num("SELECT COUNT(*) FROM self_study_samples"); }

    /** Adds a photo for an organism: a copy (longer side at most 1024 px) is kept in GPI/AI/SelfStudy/&lt;code&gt;/. */
    public static boolean add(Context c, Bitmap img, String code, String source) throws Exception {
        File dir = new File(Paths.selfStudy(c), code);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("Cannot create " + dir);
        File out = new File(dir, source + "_" + System.currentTimeMillis() + ".jpg");
        ImageTools.saveJpeg(ImageTools.scaleToMax(img, 1024), out, 90);
        ContentValues v = new ContentValues();
        v.put("label", code);
        v.put("image_path", out.getAbsolutePath());
        v.put("source", source);
        v.put("created_at", System.currentTimeMillis());
        return Db.get(c).w().insertWithOnConflict("self_study_samples", null, v, android.database.sqlite.SQLiteDatabase.CONFLICT_IGNORE) > 0;
    }

    /** Adds the photos of identifications where the user chose an organism; each photo only once. Returns the number added. */
    public static int importConfirmed(Context c) throws Exception {
        Db db = Db.get(c);
        int added = 0;
        for (Row r : db.rows("SELECT h.id, h.image_path, p.code FROM ai_inference_history h JOIN pests p ON p.id=h.result_pest_id " +
                "WHERE IFNULL(h.image_path,'')<>'' ORDER BY h.id")) {
            String src = "id" + r.s("id");
            if (db.num("SELECT COUNT(*) FROM self_study_samples WHERE source=? AND label=?", src, r.s("code")) > 0) continue;
            File f = new File(r.s("image_path"));
            if (!f.isFile()) continue;
            Bitmap b = ImageTools.load(f.getAbsolutePath(), 1024);
            if (b == null) continue;
            if (add(c, b, r.s("code"), src)) added++;
        }
        db.audit("selfstudy.import", added + " photos");
        return added;
    }

    /** Removes all photos of one organism (files and rows). */
    public static void removeLabel(Context c, String code) {
        Db db = Db.get(c);
        for (Row r : db.rows("SELECT image_path FROM self_study_samples WHERE label=?", code)) {
            File f = new File(r.s("image_path"));
            if (f.getAbsolutePath().startsWith(Paths.selfStudy(c).getAbsolutePath())) //noinspection ResultOfMethodCallIgnored
                f.delete();
        }
        db.exec("DELETE FROM self_study_samples WHERE label=?", code);
        db.audit("selfstudy.remove", code);
    }

    /** Outcome of a training run. */
    public static final class Result {
        public String error, version;
        public int trainPhotos, testPhotos, labels, likely, likelyRight, right;
        public final Map<String, int[]> perLabel = new LinkedHashMap<>();   // code -> {right, total} on held-out photos
        public double accuracy() { return testPhotos == 0 ? Double.NaN : right / (double) testPhotos; }
        public double likelyPrecision() { return likely == 0 ? Double.NaN : likelyRight / (double) likely; }
    }

    public interface Progress { void update(int percent, String what); }

    /** Trains a new version of the user's organism model, installs and activates it. Run on a background thread. */
    public static Result train(Context c, Progress progress) throws Exception {
        Result res = new Result();
        Db db = Db.get(c);
        FeatureExtractor fx = FeatureExtractor.get(c);

        // labels with enough photos (and still in the reference data)
        List<String> labels = new ArrayList<>();
        for (Row r : db.rows("SELECT s.label, COUNT(*) n FROM self_study_samples s JOIN pests p ON p.code=s.label GROUP BY s.label HAVING n>=? ORDER BY s.label", MIN_PER_LABEL))
            labels.add(r.s("label"));
        if (labels.size() < MIN_LABELS) {
            res.error = "Teach at least " + MIN_PER_LABEL + " photos of an organism first.";
            return res;
        }

        // feature vectors, computed once per photo and extractor version
        List<String> paths = new ArrayList<>(), labs = new ArrayList<>();
        List<float[]> fv = new ArrayList<>(), fm = new ArrayList<>();
        StringBuilder in = new StringBuilder();
        for (String l : labels) in.append(in.length() == 0 ? "?" : ",?");
        String[] args = labels.toArray(new String[0]);
        int total = (int) db.num("SELECT COUNT(*) FROM self_study_samples WHERE label IN (" + in + ")", (Object[]) args), done = 0;
        try (Cursor cur = db.w().rawQuery("SELECT id, label, image_path, features, features_mirror, features_version FROM self_study_samples WHERE label IN (" + in + ") ORDER BY id", args)) {
            while (cur.moveToNext()) {
                long id = cur.getLong(0);
                String label = cur.getString(1), path = cur.getString(2);
                float[] a = null, b = null;
                if (fx.version.equals(cur.getString(5)) && !cur.isNull(3) && !cur.isNull(4)) {
                    a = FeatureExtractor.fromBytes(cur.getBlob(3));
                    b = FeatureExtractor.fromBytes(cur.getBlob(4));
                } else {
                    Bitmap img = ImageTools.load(path, 1024);
                    if (img != null) {
                        a = fx.embed(img);
                        b = fx.embedMirrored(img);
                        ContentValues v = new ContentValues();
                        v.put("features", FeatureExtractor.toBytes(a));
                        v.put("features_mirror", FeatureExtractor.toBytes(b));
                        v.put("features_version", fx.version);
                        db.w().update("self_study_samples", v, "id=?", new String[]{String.valueOf(id)});
                    }
                }
                done++;
                if (progress != null) progress.update(5 + 45 * done / Math.max(1, total), "Reading photos " + done + " / " + total);
                if (a == null) continue;   // photo deleted outside GPI
                paths.add(path);
                labs.add(label);
                fv.add(a);
                fm.add(b);
            }
        }

        // split: about one photo in five of every organism with at least HOLDOUT_FROM photos is kept aside
        Map<String, Integer> perLabel = new LinkedHashMap<>();
        for (String l : labs) perLabel.put(l, perLabel.containsKey(l) ? perLabel.get(l) + 1 : 1);
        List<String> classes = new ArrayList<>(labels);
        classes.add(OTHER);
        List<float[]> trX = new ArrayList<>(), teX = new ArrayList<>();
        List<Integer> trY = new ArrayList<>(), teY = new ArrayList<>();
        for (int i = 0; i < fv.size(); i++) {
            int y = classes.indexOf(labs.get(i));
            if (y < 0) continue;
            boolean test = perLabel.get(labs.get(i)) >= HOLDOUT_FROM && bucket(paths.get(i)) < 0.2;
            if (test) { teX.add(fv.get(i)); teY.add(y); }
            else { trX.add(fv.get(i)); trY.add(y); trX.add(fm.get(i)); trY.add(y); }
        }
        float[][] bg = fx.background();
        int other = classes.size() - 1;
        for (int i = 0; i < bg.length; i++) {
            if (i % 5 == 0) { teX.add(bg[i]); teY.add(other); } else { trX.add(bg[i]); trY.add(other); }
        }
        res.trainPhotos = trX.size();
        res.labels = labels.size();

        if (progress != null) progress.update(50, "Training");
        HeadTrainer.Head head = HeadTrainer.train(trX.toArray(new float[0][]), unbox(trY), classes.size(), HeadTrainer.STEPS, HeadTrainer.LR, HeadTrainer.L2,
                (d, t) -> { if (progress != null) progress.update(50 + 40 * d / t, "Training " + d + " / " + t); });
        float[][] tx = teX.toArray(new float[0][]);
        int[] ty = unbox(teY);
        head.temperature = HeadTrainer.fitTemperature(head, tx, ty);

        // measured on the photos kept aside (the user's own labels); background photos count as "other"
        for (String l : classes) res.perLabel.put(l, new int[2]);
        for (int i = 0; i < tx.length; i++) {
            double[] p = head.probs(tx[i]);
            int k = HeadTrainer.argmax(p);
            double second = 0;
            for (int j = 0; j < p.length; j++) if (j != k) second = Math.max(second, p[j]);
            boolean ok = k == ty[i];
            res.testPhotos++;
            if (ok) res.right++;
            int[] pl = res.perLabel.get(classes.get(ty[i]));
            pl[1]++;
            if (ok) pl[0]++;
            if (p[k] >= 0.80 && p[k] - second >= 0.20 && k != other) { res.likely++; if (ok) res.likelyRight++; }
        }

        if (progress != null) progress.update(92, "Installing");
        res.version = install(c, classes, head, res, perLabel, fx);
        db.audit("selfstudy.train", res.version + ": " + labels.size() + " organisms, " + res.testPhotos + " held-out, accuracy " + String.format(Locale.US, "%.3f", res.accuracy()));
        return res;
    }

    private static String install(Context c, List<String> classes, HeadTrainer.Head head, Result res, Map<String, Integer> counts, FeatureExtractor fx) throws Exception {
        Db db = Db.get(c);
        long n = db.num("SELECT COUNT(*) FROM ai_model_versions v JOIN ai_models m ON m.id=v.model_id WHERE m.model_key=?", TYPE + "/" + MODEL_ID);
        String version = "1." + (n + 1);
        File dir = new File(new File(Paths.models(c), TYPE), MODEL_ID + "_v" + version);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("Cannot create " + dir);
        File hf = new File(dir, "head.json");
        IO.write(hf, head.toJson().toString().getBytes(Charset.forName("UTF-8")));

        JSONObject meta = new JSONObject();
        meta.put("id", MODEL_ID).put("name", "My organisms (self-study on this phone)").put("version", version).put("type", TYPE);
        meta.put("format", HeadModel.FORMAT).put("file", "head.json").put("features", fx.version);
        JSONArray lab = new JSONArray();
        for (String code : classes) {
            JSONObject o = new JSONObject().put("id", code);
            if (OTHER.equals(code)) o.put("title", "Other (not taught)").put("title_zh", "其他（未学习）");
            else {
                Row p = db.row("SELECT p.scientific_name, (SELECT name FROM pest_names WHERE pest_id=p.id AND language='zh' ORDER BY is_primary DESC LIMIT 1) zh FROM pests p WHERE p.code=?", code);
                o.put("title", p == null ? code : p.s("scientific_name"));
                if (p != null && p.has("zh")) o.put("title_zh", p.s("zh"));
            }
            lab.put(o);
        }
        meta.put("labels", lab);
        meta.put("thresholds", new JSONObject().put("likely", 0.80).put("margin", 0.20).put("possible", 0.50));
        JSONObject ds = new JSONObject();
        for (Map.Entry<String, Integer> e : counts.entrySet()) ds.put(e.getKey(), e.getValue());
        meta.put("dataset", new JSONObject().put("description", "the user's own photos, labelled by the user on this phone; background photos as 'other'")
                .put("classes", ds).put("training_vectors", res.trainPhotos));
        meta.put("calibration", new JSONObject().put("method", "temperature scaling on held-out photos").put("temperature", head.temperature));
        meta.put("validation", new JSONObject().put("field", false)
                .put("own_labels", ownLabels(res))
                .put("note", "Measured against the user's own labels, not reference identifications: capped at Possible."));
        meta.put("training", new JSONObject().put("method", "softmax regression on frozen features (HeadTrainer)").put("steps", HeadTrainer.STEPS)
                .put("lr", HeadTrainer.LR).put("l2", HeadTrainer.L2).put("mirror", true));
        meta.put("notice", "AI results are preliminary; confirm with field evidence.");
        meta.put("created", new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(new Date()));
        meta.put("checksum", "sha256:" + IO.sha256(hf));
        IO.write(new File(dir, "metadata.json"), meta.toString(1).getBytes(Charset.forName("UTF-8")));

        ModelRegistry.scan(c);
        long mid = db.num("SELECT id FROM ai_models WHERE model_key=?", TYPE + "/" + MODEL_ID);
        long vid = db.num("SELECT id FROM ai_model_versions WHERE model_id=? AND version=?", mid, version);
        String err = ModelRegistry.activate(c, mid, vid);
        if (err != null) throw new IllegalStateException(err);
        return version;
    }

    private static JSONObject ownLabels(Result res) throws Exception {
        JSONObject o = new JSONObject().put("photos", res.testPhotos).put("likely", res.likely).put("likely_right", res.likelyRight);
        if (res.testPhotos > 0) o.put("accuracy", res.accuracy());   // JSON has no NaN
        return o;
    }

    /** Fixed 0..1 value of a photo path, so the same photos are kept aside in every training run. */
    static double bucket(String path) {
        try {
            byte[] h = MessageDigest.getInstance("SHA-1").digest(new File(path).getName().getBytes(Charset.forName("UTF-8")));
            return ((h[0] & 0xFF) << 8 | (h[1] & 0xFF)) / 65536.0;
        } catch (Exception e) {
            return 1.0;
        }
    }

    private static int[] unbox(List<Integer> v) { int[] a = new int[v.size()]; for (int i = 0; i < a.length; i++) a[i] = v.get(i); return a; }
}
