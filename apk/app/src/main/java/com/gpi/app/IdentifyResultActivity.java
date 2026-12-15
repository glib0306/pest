package com.gpi.app;

import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gpi.app.ai.Confidence;
import com.gpi.app.ai.ImageTools;
import com.gpi.app.ai.ModelRegistry;
import com.gpi.app.bt.GatewayLink;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.I18n;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseManager;
import com.gpi.app.logic.CropContext;
import com.gpi.app.logic.DetectEngine;
import com.gpi.app.logic.RiskEngine;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Detect (SRS 3.4, 5). Fuses the AI image result (when a verified model ran) with the crop/variety,
 * the affected plant part, the user's description and the live sensor conditions, and ranks
 * pests, diseases and weeds with the evidence for each. The user confirms the identification.
 */
public class IdentifyResultActivity extends BaseActivity {
    private static final String[] PLANT_PARTS = {null, "leaf", "stem", "root", "fruit", "flower", "shoot", "grain", "pod", "tuber", "bulb", "bark", "seed", "plant", "field"};
    private static final String[] PLANT_PART_LABELS = {"Any part", "Leaf", "Stem", "Root", "Fruit", "Flower", "Shoot", "Grain", "Pod", "Tuber", "Bulb", "Bark", "Seed", "Whole plant", "Field (weeds)"};

    private String path, qualityJson, preds, model, confLevel;
    private Long chosenPest = null;
    private String chosenName = null;
    private Float chosenConf = null;
    private long savedId = 0;
    private Row crop, variety;
    /** Where the crop and variety came from (AI, license, last time, the user), and a remark on the crop photo. */
    private String cropSrc, varietySrc, cropNote, cropsJson;
    private boolean cropValidated, cropUnsure;
    private String part;
    private int plantPart = 0;
    private Double temp, rh, soil, light;
    private String envSource = "none";
    private LinearLayout candidates, chosenBox, ctxBox, summaryBox;
    private List<ModelRegistry.Prediction> symList = new ArrayList<>();
    private EditText describe;
    private List<ModelRegistry.Prediction> aiList;
    private final List<DetectEngine.Symptom> aiSymptoms = new ArrayList<>();
    private String symptomModel;
    private boolean symValidated, modelValidated;
    /** Multi-image confirmation (DEC-64): further photos of the same plant and how many photos agree on each top answer. */
    private java.util.ArrayList<String> extraPaths;
    private int photos = 1, spAgree, symAgree;
    private static final String NOT_VALIDATED = "⚠ This model has not been validated on real field photos yet, so it never says \"Likely\" and counts for half in the ranking. Check the leaf against the identification keys.";
    private List<DetectEngine.Candidate> lastList;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Detect", NAV_NONE);
        path = getIntent().getStringExtra("path");
        qualityJson = getIntent().getStringExtra("quality");
        preds = getIntent().getStringExtra("preds");
        model = getIntent().getStringExtra("model");
        part = getIntent().getStringExtra("part");
        Db db = Db.get(this);
        if (getIntent().hasExtra("crop_id")) crop = db.row("SELECT * FROM crops WHERE id=?", getIntent().getLongExtra("crop_id", 0));
        if (getIntent().hasExtra("variety_id")) variety = db.row("SELECT * FROM varieties WHERE id=?", getIntent().getLongExtra("variety_id", 0));
        cropsJson = getIntent().getStringExtra("crops");
        cropValidated = getIntent().getBooleanExtra("crop_validated", false);
        resolveCrop(crop, variety);
        readSensors();
        aiList = parsePreds(preds);
        symptomModel = getIntent().getStringExtra("symptom_model");
        symValidated = getIntent().getBooleanExtra("symptom_validated", false);
        modelValidated = getIntent().getBooleanExtra("model_validated", false);
        extraPaths = getIntent().getStringArrayListExtra("extra_paths");
        if (extraPaths != null && !extraPaths.isEmpty()) {
            photos = 1 + extraPaths.size();
            spAgree = getIntent().getIntExtra("species_agree", 0);
            symAgree = getIntent().getIntExtra("symptom_agree", 0);
        }
        symList = parseSymptoms(getIntent().getStringExtra("symptoms"));
        LinearLayout body = scrollBody();

        // 1. photo and quality
        if (path != null) {
            LinearLayout top = Ui.card(this, body);
            LinearLayout tr = Ui.h(this);
            Bitmap bmp = ImageTools.load(path, 600);
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(bmp);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(12)));
            iv.setClipToOutline(true);
            tr.addView(iv, Ui.lp(dp(110), dp(110)));
            LinearLayout q = Ui.v(this);
            q.setPadding(dp(12), 0, 0, 0);
            ImageTools.Quality qual = ImageTools.Quality.fromJson(qualityJson == null ? "{}" : qualityJson);
            q.addView(Ui.text(this, "Image quality", 15, Ui.TEXT, true));
            String ql = qual.label == null || qual.label.isEmpty() ? "—" : qual.label;
            q.addView(Ui.chip(this, ql, "Good".equals(ql) ? Ui.GREEN_LIGHT : "Acceptable".equals(ql) ? Ui.AMBER_LIGHT : Ui.RED_LIGHT,
                    "Good".equals(ql) ? Ui.GREEN : "Acceptable".equals(ql) ? Ui.AMBER : Ui.RED));
            q.addView(Ui.muted(this, "Score " + qual.score + "/100 · " + qual.width + "×" + qual.height));
            tr.addView(q, Ui.weight(1));
            top.addView(tr);
            for (String w : qual.warnings) top.addView(Ui.muted(this, "⚠ " + w));
            if (photos > 1) {
                top.addView(Ui.text(this, I18n.tr(this, "Combined from") + " " + photos + " " + I18n.tr(this, "photos of the same plant"), 14, Ui.TEXT, true));
                LinearLayout strip = Ui.h(this);
                strip.setPadding(0, dp(6), 0, 0);
                for (String ep : extraPaths) {
                    ImageView ev = new ImageView(this);
                    ev.setImageBitmap(ImageTools.load(ep, 300));
                    ev.setScaleType(ImageView.ScaleType.CENTER_CROP);
                    ev.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(10)));
                    ev.setClipToOutline(true);
                    LinearLayout.LayoutParams lp = Ui.lp(dp(64), dp(64));
                    lp.setMargins(0, 0, dp(8), 0);
                    strip.addView(ev, lp);
                }
                top.addView(strip);
            }
        }

        // 2. one answer: variety, state, forecast, control (filled by fill())
        summaryBox = Ui.v(this);
        body.addView(summaryBox);

        // 3. tabs: candidates, AI evidence, context
        final LinearLayout[] panes = {Ui.v(this), Ui.v(this), Ui.v(this)};
        body.addView(Ui.tabs(this, new String[]{"Candidates", "AI evidence", "Context"}, 0, i -> {
            for (int k = 0; k < panes.length; k++) panes[k].setVisibility(k == i ? android.view.View.VISIBLE : android.view.View.GONE);
        }));
        for (LinearLayout p : panes) body.addView(p);
        panes[1].setVisibility(android.view.View.GONE);
        panes[2].setVisibility(android.view.View.GONE);

        LinearLayout ai = Ui.card(this, panes[1]);
        ai.addView(Ui.title(this, "🧠  AI image evidence"));
        if (aiList.isEmpty() && symList.isEmpty()) {
            ai.addView(Ui.chip(this, path == null ? "No photo" : "No model result", Ui.GREY_LIGHT, Ui.MUTED));
            ai.addView(Ui.muted(this, (path == null ? "Detection from symptoms and conditions only. " : "No active model ran on this photo, so the image gives no evidence. ")
                    + "GPI ranks candidates from your crop, the affected part, your description and the sensor conditions."));
        }
        if (!symList.isEmpty()) {
            String lvl = symLevel();
            ModelRegistry.Prediction top = symList.get(0);
            boolean likely = Confidence.LIKELY.equals(lvl), possible = Confidence.POSSIBLE.equals(lvl);
            ai.addView(Ui.text(this, "Leaf symptom", 15, Ui.TEXT, true));
            ai.addView(Ui.chip(this, (Confidence.UNKNOWN.equals(lvl) ? "Unclear" : symptomTitle(top.label)) + String.format(Locale.US, " %.0f%%", top.confidence * 100),
                    likely ? Ui.GREEN_LIGHT : possible ? Ui.AMBER_LIGHT : Ui.GREY_LIGHT, likely ? Ui.GREEN : possible ? Ui.AMBER : Ui.MUTED));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(3, symList.size()); i++)
                sb.append(i == 0 ? "" : " · ").append(symptomTitle(symList.get(i).label)).append(String.format(Locale.US, " %.0f%%", symList.get(i).confidence * 100));
            ai.addView(Ui.muted(this, sb + "\nModel: " + symptomModel + ". " + lvl + ". The symptom adds evidence to candidates whose description mentions it."));
            if (photos > 1 && !Confidence.UNKNOWN.equals(lvl)) ai.addView(Ui.muted(this, agreeText(symAgree)));
            if (!symValidated) ai.addView(Ui.muted(this, NOT_VALIDATED));
            addRegions(ai, getIntent().getStringExtra("regions"));
        }
        if (!aiList.isEmpty()) {
            confLevel = aiLevel();
            boolean likely = Confidence.LIKELY.equals(confLevel), possible = Confidence.POSSIBLE.equals(confLevel);
            if (!symList.isEmpty()) ai.addView(Ui.text(this, "Species", 15, Ui.TEXT, true));
            ai.addView(Ui.chip(this, confLevel, likely ? Ui.GREEN_LIGHT : possible ? Ui.AMBER_LIGHT : Ui.RED_LIGHT, likely ? Ui.GREEN : possible ? Ui.AMBER : Ui.RED));
            ai.addView(Ui.muted(this, "Model: " + model + ". Top results are combined with the field evidence below."));
            if (photos > 1 && !Confidence.UNKNOWN.equals(confLevel)) ai.addView(Ui.muted(this, agreeText(spAgree)));
            if (!modelValidated) ai.addView(Ui.muted(this, NOT_VALIDATED));
        }
        String cropsJ = getIntent().getStringExtra("crops");
        if (cropsJ != null) {
            ai.addView(Ui.text(this, "Crop", 15, Ui.TEXT, true));
            StringBuilder sb = new StringBuilder();
            try {
                org.json.JSONArray a = new org.json.JSONArray(cropsJ);
                for (int i = 0; i < Math.min(3, a.length()); i++) {
                    org.json.JSONObject o = a.getJSONObject(i);
                    sb.append(i == 0 ? "" : " · ").append(o.optString("title", o.optString("label"))).append(String.format(Locale.US, " %.0f%%", o.optDouble("conf") * 100));
                }
            } catch (Exception ignored) { }
            ai.addView(Ui.muted(this, sb + "\nModel: " + getIntent().getStringExtra("crop_model") + ". When you did not choose a crop, its best crop answer is used and marked \"please check\" unless it is Likely. The variety is never read from the photo."));
            if (!cropValidated) ai.addView(Ui.muted(this, "⚠ The crop model has not been validated on field photos yet: check the crop."));
        }
        ai.addView(Ui.muted(this, "AI results are preliminary and run only on this phone."));

        // context: what, where, conditions
        ctxBox = Ui.v(this);
        panes[2].addView(ctxBox);
        renderContext();

        candidates = Ui.v(this);
        panes[0].addView(candidates);
        chosenBox = Ui.v(this);
        panes[0].addView(chosenBox);
        body.addView(Ui.buttonRow(this,
                Ui.button(this, "✔  Done", false, v -> save(false)),
                Ui.button(this, "➕  Add to Screening", true, v -> save(true))));
        fill();
        // an analysed photo goes into the identification history at once, so leaving the screen never loses it;
        // choosing an organism, changing the crop or leaving updates the same record
        if (path != null) saveRecord();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (savedId != 0) saveRecord();
    }

    private void readSensors() {
        Row last = GatewayLink.latest(this, -1, -1);
        if (last == null) return;
        temp = nn(last.d("temp_c")); rh = nn(last.d("rh")); soil = nn(last.d("soil_pct")); light = nn(last.d("light_idx"));
        boolean fresh = System.currentTimeMillis() - last.l("ts") * 1000 < 6 * 3600000L;
        envSource = "sensor " + Ui.time(last.l("ts") * 1000) + (fresh ? "" : " (older than 6 h)");
    }

    /** Fills crop and variety from the user's choice, the crop model, the licenses or last time (CropContext). */
    private void resolveCrop(Row chosenCrop, Row chosenVariety) {
        CropContext.Result r = CropContext.resolve(this, chosenCrop, chosenVariety, cropsJson, cropValidated, part);
        crop = r.crop; variety = r.variety;
        cropSrc = r.cropSource; varietySrc = r.varietySource; cropNote = r.note; cropUnsure = r.cropUnsure;
    }

    /** The crop model's top three crop answers (codes), offered first in the crop picker. */
    private List<String> photoCrops() {
        List<String> out = new ArrayList<>();
        try {
            if (cropsJson != null) {
                org.json.JSONArray a = new org.json.JSONArray(cropsJson);
                for (int i = 0; i < a.length() && out.size() < 3; i++) {
                    String lab = a.getJSONObject(i).optString("label");
                    if (!"not_a_plant".equals(lab) && !"other_plant".equals(lab)) out.add(lab);
                }
            }
        } catch (Exception ignored) { }
        return out;
    }

    private static String withSource(String name, String src) { return src == null ? name : name + "  ·  " + src; }

    private static Double nn(double d) { return Double.isNaN(d) ? null : d; }

    private void renderContext() {
        ctxBox.removeAllViews();
        LinearLayout c = Ui.card(this, ctxBox);
        c.addView(Ui.title(this, "🌱  Field evidence"));
        c.addView(Ui.selector(this, crop == null ? "🌾" : crop.s("emoji"), "Crop / host", crop == null ? "Any" : withSource(crop.s("name"), cropSrc),
                v -> Pickers.crop(this, photoCrops(), r -> { resolveCrop(r, null); CropContext.remember(this, r, null); renderContext(); fill(); })));
        c.addView(Ui.divider(this));
        c.addView(Ui.selector(this, "🧬", "Variety", variety == null ? "Not specified" : withSource(variety.s("name"), varietySrc), v -> {
            if (crop == null) { Ui.toast(this, "Select a crop first."); return; }
            Pickers.variety(this, crop.l("id"), r -> { variety = r; varietySrc = I18n.tr(this, "chosen by you"); CropContext.remember(this, crop, r); renderContext(); fill(); });
        }));
        c.addView(Ui.divider(this));
        String[] types = {"All: pests, diseases, weeds", "🐛 Pest", "🍄 Disease", "🌿 Weed"};
        c.addView(Ui.selector(this, Pickers.partEmoji(part), "Looking for", part == null ? "All" : Ui.cap(part), v -> Ui.pick(this, "Looking for", types, i -> {
            part = i == 0 ? null : Pickers.PARTS[i - 1];
            renderContext(); fill();
        })));
        c.addView(Ui.divider(this));
        c.addView(Ui.selector(this, "🍃", "Affected part", PLANT_PART_LABELS[plantPart], v -> Ui.pick(this, "Affected part", PLANT_PART_LABELS, i -> { plantPart = i; renderContext(); fill(); })));
        c.addView(Ui.divider(this));
        describe = Ui.search(this, "Describe: e.g. yellow spots, holes, white powder, wilting…");
        describe.setText(describeText);
        describe.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b2, int x) {}
            public void onTextChanged(CharSequence s, int a, int b2, int x) {}
            public void afterTextChanged(Editable s) {
                describeText = s.toString();
                // re-rank once typing pauses instead of on every keystroke
                debounce.removeCallbacks(refill);
                debounce.postDelayed(refill, 300);
            }
        });
        c.addView(describe);

        LinearLayout env = Ui.card(this, ctxBox);
        env.addView(Ui.title(this, "📡  Conditions now"));
        if (temp == null && rh == null && soil == null) {
            env.addView(Ui.muted(this, "No sensor data. Connect the GPI gateway (Sensors) so detection can use temperature, humidity and soil moisture."));
        } else {
            env.addView(Ui.body(this, String.format(Locale.US, "%s · %s · %s",
                    temp == null ? "— °C" : Ui.fmt(temp, 1) + " °C", rh == null ? "— % RH" : Ui.fmt(rh, 0) + " % RH", soil == null ? "soil —" : "soil " + Ui.fmt(soil, 0) + " %")));
            env.addView(Ui.muted(this, "Source: " + envSource));
        }
        env.addView(Ui.button(this, "📡 Refresh from sensors", false, v -> { readSensors(); renderContext(); fill(); }));
    }

    private String describeText = "";
    private final Runnable refill = this::fill;
    private final android.os.Handler debounce = new android.os.Handler(android.os.Looper.getMainLooper());

    @Override
    protected void onDestroy() {
        debounce.removeCallbacks(refill);
        super.onDestroy();
    }

    private List<ModelRegistry.Prediction> parsePreds(String s) {
        List<ModelRegistry.Prediction> out = new ArrayList<>();
        if (s == null) return out;
        try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) { JSONObject o = a.getJSONObject(i); out.add(new ModelRegistry.Prediction(o.getString("label"), (float) o.getDouble("conf"))); }
        } catch (Exception ignored) { }
        return out;
    }

    private static final int[] REGION_COLOURS = {0xFFE63946, 0xFFF4A261, 0xFF2A9D8F, 0xFF457B9D, 0xFF8338EC, 0xFFFFBE0B};

    /** Sliding-window result: the photo with a numbered box around each area where the model sees a symptom. */
    private void addRegions(LinearLayout card, String json) {
        if (path == null) return;
        if (json == null) {
            if (!symValidated) {
                card.addView(Ui.text(this, "Where on the photo", 15, Ui.TEXT, true));
                card.addView(Ui.muted(this, "Symptom areas are shown only for models validated on real field photos."));
            }
            return;
        }
        try {
            JSONArray a = new JSONArray(json);
            card.addView(Ui.text(this, "Where on the photo", 15, Ui.TEXT, true));
            if (a.length() == 0) {
                card.addView(Ui.muted(this, "No separate symptom area found: no part of the photo shows a symptom more clearly than the whole."));
                return;
            }
            Bitmap src = ImageTools.load(path, 1000);
            if (src == null) return;
            Bitmap bmp = src.copy(Bitmap.Config.ARGB_8888, true);
            android.graphics.Canvas cv = new android.graphics.Canvas(bmp);
            float W = bmp.getWidth(), H = bmp.getHeight(), lw = Math.max(3f, W / 220f);
            android.graphics.Paint box = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            box.setStyle(android.graphics.Paint.Style.STROKE);
            box.setStrokeWidth(lw);
            android.graphics.Paint fill = new android.graphics.Paint();
            android.graphics.Paint txt = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
            txt.setColor(0xFFFFFFFF);
            txt.setTextSize(Math.max(18f, W / 32f));
            txt.setFakeBoldText(true);
            List<String> order = new ArrayList<>();
            StringBuilder legend = new StringBuilder();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                String label = o.getString("label");
                if (!order.contains(label)) order.add(label);
                int col = REGION_COLOURS[order.indexOf(label) % REGION_COLOURS.length];
                float x = (float) o.getDouble("x") * W, y = (float) o.getDouble("y") * H;
                float x2 = x + (float) o.getDouble("w") * W, y2 = y + (float) o.getDouble("h") * H;
                box.setColor(col);
                cv.drawRect(x + lw / 2, y + lw / 2, x2 - lw / 2, y2 - lw / 2, box);
                String tag = (i + 1) + "  " + String.format(Locale.US, "%.0f%%", o.getDouble("conf") * 100);
                fill.setColor(col);
                cv.drawRect(x, y, x + txt.measureText(tag) + lw * 4, y + txt.getTextSize() * 1.35f, fill);
                cv.drawText(tag, x + lw * 2, y + txt.getTextSize() * 1.05f, txt);
                legend.append(i == 0 ? "" : "\n").append(i + 1).append(". ").append(symptomTitle(label))
                        .append(String.format(Locale.US, " %.0f%%", o.getDouble("conf") * 100));
            }
            ImageView iv = new ImageView(this);
            iv.setImageBitmap(bmp);
            iv.setAdjustViewBounds(true);
            iv.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(12)));
            iv.setClipToOutline(true);
            card.addView(iv, Ui.match());
            card.addView(Ui.body(this, legend.toString()));
            card.addView(Ui.muted(this, "Each box is a part of the photo where the model sees the symptom (sliding windows). Look closely at these areas; boxes are a guide, not a measurement."));
        } catch (Exception e) {
            card.addView(Ui.muted(this, "Symptom areas could not be shown: " + e.getMessage()));
        }
    }

    private final java.util.Map<String, String> symptomTitles = new java.util.HashMap<>();

    private String symptomTitle(String label) {
        String t = symptomTitles.get(label);
        return t == null ? label : t;
    }

    /** LeafSymptom output: also fills aiSymptoms (title, search words, confidence) for the ranking. */
    private List<ModelRegistry.Prediction> parseSymptoms(String s) {
        List<ModelRegistry.Prediction> out = new ArrayList<>();
        if (s == null) return out;
        try {
            JSONArray a = new JSONArray(s);
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                float conf = (float) o.getDouble("conf");
                out.add(new ModelRegistry.Prediction(o.getString("label"), conf));
                symptomTitles.put(o.getString("label"), o.optString("title", o.getString("label")));
                if (o.has("keywords")) aiSymptoms.add(new DetectEngine.Symptom(o.optString("title"), o.getString("keywords"), conf));
            }
        } catch (Exception ignored) { }
        return out;
    }

    private void fill() {
        if (candidates == null) return;
        candidates.removeAllViews();
        DetectEngine.Inputs in = new DetectEngine.Inputs();
        in.cropId = crop == null ? null : crop.l("id");
        in.varietyId = variety == null ? null : variety.l("id");
        in.part = part;
        in.plantPart = PLANT_PARTS[plantPart];
        in.text = describeText;
        in.env.temp = temp; in.env.rh = rh; in.env.soil = soil; in.env.light = light;
        for (ModelRegistry.Prediction p : aiList) in.ai.put(p.label, p.confidence);
        in.aiSymptoms.addAll(aiSymptoms);
        in.aiValidated = modelValidated;
        in.aiSymptomsValidated = symValidated;
        in.cropUnsure = cropUnsure;
        List<DetectEngine.Candidate> list = DetectEngine.rank(this, in, 12);
        lastList = list;
        if (savedId != 0) saveRecord();   // the history follows a new crop, part or description
        LinearLayout c = Ui.card(this, candidates);
        renderSummary();
        if (list.isEmpty()) {
            c.addView(Ui.body(this, "Not enough evidence yet. Choose the crop, the affected part, or describe what you see."));
            return;
        }
        java.util.Set<Long> open = LicenseManager.openEntryIds(this);
        boolean varietyOpen = variety != null && LicenseManager.varietyOpen(this, variety.l("id"), part);
        int rank = 0;
        for (final DetectEngine.Candidate k : list) {
            if (rank > 0) c.addView(Ui.divider(this));
            rank++;
            final boolean isOpen = varietyOpen || open == null || open.contains(k.pestId);
            LinearLayout r = Ui.h(this);
            r.setPadding(0, dp(4), 0, dp(2));
            r.addView(Ui.badge(this, isOpen ? Pickers.catEmoji(k.category) : "🔒", Ui.GREEN_LIGHT, 44));
            LinearLayout m = Ui.v(this);
            m.setPadding(dp(10), 0, dp(4), 0);
            m.addView(Ui.italic(this, rank + ". " + k.name, 15.5f, Ui.TEXT, true));
            m.addView(Ui.muted(this, k.commonName + " · " + Pickers.catSingular(this, k.category)));
            r.addView(m, Ui.weight(1));
            int[] col = k.score >= 0.5 ? new int[]{Ui.GREEN_LIGHT, Ui.GREEN} : k.score >= 0.3 ? new int[]{Ui.AMBER_LIGHT, Ui.AMBER} : new int[]{Ui.GREY_LIGHT, Ui.MUTED};
            r.addView(Ui.chip(this, String.format(Locale.US, "%s %.0f%%", DetectEngine.label(k.score), k.score * 100), col[0], col[1]));
            c.addView(r);
            c.addView(Ui.muted(this, android.text.TextUtils.join("\n", k.evidence)));
            LinearLayout br = Ui.h(this);
            TextView choose = Ui.chip(this, "✔ Choose", Ui.FILL, Ui.WHITE);
            choose.setOnClickListener(v -> choose(k.pestId, k.name, k.aiConf));
            br.addView(choose);
            TextView details = Ui.chip(this, isOpen ? "Details ›" : "🔒 Details", Ui.SURFACE, Ui.GREEN);
            details.setBackground(Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1), dp(14)));
            details.setOnClickListener(v -> {
                if (!isOpen) { lockedDialog(k.name); return; }
                startActivity(ctx(new Intent(this, PestDetailActivity.class), k.pestId, "id"));
            });
            br.addView(details);
            c.addView(br);
        }
        c.addView(Ui.muted(this, "Scores combine AI (if any), host, symptoms and conditions. Compare the identification keys before choosing."));
    }

    private Intent ctx(Intent in, long pestId, String key) {
        in.putExtra(key, pestId);
        if (crop != null) in.putExtra("crop_id", crop.l("id"));
        if (variety != null) in.putExtra("variety_id", variety.l("id"));
        return in;
    }

    private void choose(Long pestId, String name, Float conf) {
        chosenPest = pestId;
        chosenName = name;
        chosenConf = conf;
        chosenBox.removeAllViews();
        LinearLayout c = Ui.card(this, chosenBox);
        c.addView(Ui.text(this, "Identified", 13, Ui.MUTED, true));
        c.addView(Ui.italic(this, name, 20, Ui.TEXT, true));
        c.addView(Ui.chip(this, conf == null ? "Chosen by user · preliminary" : String.format(Locale.US, "AI %.1f%% · chosen by user · preliminary", conf * 100), Ui.AMBER_LIGHT, Ui.AMBER));
        if (pestId != null) {
            String cn = Db.get(this).str("SELECT group_concat(name,' · ') FROM (SELECT name FROM pest_names WHERE pest_id=? AND is_primary=1 ORDER BY language)", pestId);
            c.addView(Ui.body(this, cn == null ? "" : cn));
            final long pid = pestId;
            c.addView(Ui.muted(this, "The Detect summary at the top now shows the forecast and control for this organism. Next: measure how much damage there is (or count the insects on a trap)."));
        }
        renderSummary();
        if (savedId != 0) saveRecord();
        Ui.toast(this, "Selected " + name);
    }

    /**
     * One answer at the top: crop and variety, the plant's state (leaf symptom and organism), the risk forecast for that
     * organism with the current conditions, and the first control steps. Uses the organism the user chose, otherwise the
     * top candidate when it is at least a possible match (marked "not confirmed").
     */
    private void renderSummary() {
        if (summaryBox == null) return;
        summaryBox.removeAllViews();
        Db db = Db.get(this);
        LinearLayout c = Ui.card(this, summaryBox);
        c.addView(Ui.title(this, "📋  Detect summary"));
        // crop and variety: shown with where they came from; when missing, chosen right here
        if (crop == null) {
            c.addView(Ui.selector(this, "🌾", "Crop", I18n.tr(this, "Tap to choose: the crop narrows the list to its own pests and diseases"),
                    v -> Pickers.crop(this, photoCrops(), r -> { resolveCrop(r, null); CropContext.remember(this, r, null); renderContext(); fill(); })));
        } else {
            // one tap changes a crop filled in from the photo (DEC-54)
            c.addView(Ui.selector(this, crop.has("emoji") ? crop.s("emoji") : "🌾", "Crop", withSource(crop.s("name"), cropSrc),
                    v -> Pickers.crop(this, photoCrops(), r -> { resolveCrop(r, null); CropContext.remember(this, r, null); renderContext(); fill(); })));
            if (variety == null)
                c.addView(Ui.selector(this, "🧬", "Variety", I18n.tr(this, "Tap to choose: a photo cannot show the variety"),
                        v -> Pickers.variety(this, crop.l("id"), r -> { variety = r; varietySrc = I18n.tr(this, "chosen by you"); CropContext.remember(this, crop, r); renderContext(); fill(); })));
            else c.addView(Ui.kv(this, "Variety", withSource(variety.s("name"), varietySrc)));
        }
        if (cropNote != null) c.addView(Ui.muted(this, "⚠ " + cropNote));

        // state: what the photo shows, and which organism
        if (!symList.isEmpty()) {
            ModelRegistry.Prediction s = symList.get(0);
            String lvl = symLevel();
            c.addView(Ui.kv(this, "Leaf state", Confidence.UNKNOWN.equals(lvl)
                    ? I18n.tr(this, "Unclear") + String.format(Locale.US, " (AI %.0f%%)", s.confidence * 100)
                    : I18n.tr(this, symptomTitle(s.label)) + String.format(Locale.US, " (AI %.0f%%, ", s.confidence * 100) + I18n.tr(this, lvl) + ")"));
        }
        DetectEngine.Candidate top = lastList == null || lastList.isEmpty() ? null : lastList.get(0);
        Long pid = chosenPest;
        String name = chosenName;
        String how;
        if (pid != null) how = "chosen by you";
        else if (top != null && top.score >= 0.3) { pid = top.pestId; name = top.name; how = I18n.tr(this, DetectEngine.label(top.score)) + " · " + I18n.tr(this, "not confirmed"); }
        else how = null;
        if (pid == null) {
            c.addView(Ui.kv(this, "Organism", "None identified"));
            boolean healthy = !symList.isEmpty() && "healthy".equals(symList.get(0).label)
                    && !Confidence.UNKNOWN.equals(symLevel());
            c.addView(Ui.muted(this, healthy
                    ? "The leaf looks healthy and no pest, disease or weed matches well. Keep monitoring; nothing to control now."
                    : crop == null && !symList.isEmpty()
                    ? "Many pests and diseases cause this symptom on different crops, so GPI does not name one yet. Choose the crop above: the list then shows only that crop's own pests and diseases."
                    : crop != null && cropUnsure && !symList.isEmpty()
                    ? "The crop above is the photo's unsure guess. Tap it to confirm or change it: with a confirmed crop, GPI can match the leaf symptom to that crop's pests and diseases."
                    : crop != null
                    ? "Nothing in the photo points to one pest, disease or weed of this crop. If you see damage, choose the affected part or describe it in the Context tab; otherwise keep monitoring."
                    : "The evidence is too weak to name an organism. Choose the crop, the affected part and what you are looking for, or describe what you see."));
            return;
        }
        final long id = pid;
        // organism with its reference photo, so the user can compare it with the leaf in hand
        Row pr = db.row("SELECT code, category FROM pests WHERE id=?", id);
        LinearLayout orow = Ui.h(this);
        orow.setGravity(android.view.Gravity.CENTER_VERTICAL);
        orow.setPadding(0, dp(6), 0, dp(6));
        orow.addView(com.gpi.app.media.PhotoViews.thumb(this, pr == null ? null : com.gpi.app.data.MediaRepo.pest(this, pr.s("code")),
                Pickers.partEmoji(pr == null ? null : Pickers.partOf(pr.s("category"))), 64), Ui.lp(dp(64), dp(64)));
        LinearLayout ot = Ui.v(this);
        ot.setPadding(dp(12), 0, 0, 0);
        ot.addView(Ui.muted(this, "Organism"));
        ot.addView(Ui.text(this, name, 16, Ui.TEXT, true));
        ot.addView(Ui.chip(this, how, "chosen by you".equals(how) ? Ui.GREEN_LIGHT : Ui.AMBER_LIGHT, "chosen by you".equals(how) ? Ui.GREEN : Ui.AMBER));
        orow.addView(ot, Ui.weight(1));
        final long openId = id;
        orow.setOnClickListener(v -> startActivity(ctx(new Intent(this, PestDetailActivity.class), openId, "id")));
        c.addView(orow);
        java.util.Set<Long> open = LicenseManager.openEntryIds(this);
        boolean isOpen = (variety != null && LicenseManager.varietyOpen(this, variety.l("id"), part)) || open == null || open.contains(id);
        if (!isOpen) {
            c.addView(Ui.muted(this, "🔒 Forecast and control details for this entry need a license for the crop variety."));
            return;
        }
        if (variety != null) {
            String re = db.str("SELECT reaction FROM variety_reactions WHERE variety_id=? AND pest_id=?", variety.l("id"), id);
            c.addView(Ui.kv(this, "Variety reaction", re == null || re.isEmpty() ? "No resistance record (treated as susceptible)" : re));
        }

        // predict: the same risk engine as the Predict screen, with the conditions shown below
        RiskEngine.Inputs ri = new RiskEngine.Inputs();
        ri.temp = temp; ri.rh = rh; ri.soil = soil; ri.light = light;
        ri.sensorFresh = envSource.startsWith("sensor") && !envSource.contains("older");
        ri.envSource = envSource;
        ri.cropId = crop == null ? null : crop.l("id");
        ri.varietyId = variety == null ? null : variety.l("id");
        RiskEngine.Result r = RiskEngine.evaluate(this, id, ri);
        boolean noData = "Insufficient data".equals(r.level);
        c.addView(Ui.kv(this, "Risk now", noData ? r.level : r.level + String.format(Locale.US, " (%.0f%%) · data quality ", r.score * 100) + r.confidence));
        if (r.advice != null) c.addView(Ui.muted(this, r.advice));

        // control: first steps, non-chemical first
        String thr = db.str("SELECT action_threshold FROM pests WHERE id=?", id);
        if (thr != null && !thr.isEmpty()) {
            // the stored threshold is often worked out for one crop and region; do not present another crop's as this one's
            boolean forThisCrop = crop == null || thr.toLowerCase(Locale.ROOT).contains(crop.s("name").toLowerCase(Locale.ROOT));
            if (forThisCrop) c.addView(Ui.kv(this, "Action threshold", thr));
            else c.addView(Ui.kv(this, "Action threshold", I18n.tr(this, "None recorded for") + " " + I18n.tr(this, crop.s("name")) + ". "
                    + I18n.tr(this, "Example from another crop, for orientation only:") + " " + thr));
        }
        List<Row> ms = db.rows("SELECT method_type, title, description FROM control_methods WHERE pest_id=? ORDER BY CASE method_type " +
                "WHEN 'IPM' THEN 0 WHEN 'Biological' THEN 1 WHEN 'Cultural' THEN 2 WHEN 'Physical' THEN 3 WHEN 'Mechanical' THEN 4 ELSE 5 END, id LIMIT 4", id);
        c.addView(Ui.text(this, "Control", 15, Ui.TEXT, true));
        if (ms.isEmpty()) c.addView(Ui.muted(this, "No control methods recorded for this organism."));
        for (Row m : ms) {
            String t = m.s("title") == null || m.s("title").isEmpty() ? m.s("description") : m.s("title");
            if (t != null && t.length() > 140) t = t.substring(0, 137) + "…";
            c.addView(Ui.body(this, "• " + com.gpi.app.core.I18n.tr(this, m.s("method_type")) + ": " + t));
        }
        if (top != null && chosenPest == null) c.addView(Ui.muted(this, "Check the identification keys and tap ✔ Choose on the right candidate to confirm it."));
        c.addView(Ui.button(this, "📏 Measure damage / trap count", true, v -> {
            Intent in = ctx(new Intent(this, FieldAnalysisActivity.class), id, "pest_id");
            if (path != null) in.putExtra("path", path);
            String cat = Db.get(this).str("SELECT category FROM pests WHERE id=?", id);
            in.putExtra("mode", "weed".equals(Pickers.partOf(cat)) ? "weed" : "damage");
            startActivity(in);
        }));
        c.addView(Ui.buttonRow(this,
                Ui.button(this, "📈 Full forecast", false, v -> startActivity(ctx(new Intent(this, PredictionActivity.class), id, "pest_id"))),
                Ui.button(this, "🧪 All control methods", false, v -> startActivity(ctx(new Intent(this, ControlActivity.class), id, "pest_id")))));
    }

    private void save(boolean toScreening) {
        saveRecord();
        CropContext.remember(this, crop, variety);   // saving confirms them: offered first next time
        if (toScreening) {
            Intent in = new Intent(this, ScreeningActivity.class);
            if (path != null) in.putExtra("image_path", path);
            in.putExtra("inference_id", savedId);
            if (chosenPest != null) in.putExtra("pest_id", chosenPest.longValue());
            if (chosenConf != null) in.putExtra("confidence", chosenConf.floatValue());
            if (crop != null) in.putExtra("crop_id", crop.l("id"));
            if (variety != null) in.putExtra("variety_id", variety.l("id"));
            startActivity(in);
        } else {
            Ui.toast(this, "Saved in the identification history.");
            finish();
        }
    }

    /**
     * Inserts the identification, or updates it once saved. Until the user chooses an organism the record holds the
     * top candidate with method "not confirmed" and no result_pest_id, so self-study never learns from it.
     */
    private void saveRecord() {
        // the same rule as the summary: a top candidate below "Possible" is not named
        DetectEngine.Candidate top = chosenPest == null && lastList != null && !lastList.isEmpty() && lastList.get(0).score >= 0.3 ? lastList.get(0) : null;
        ContentValues v = new ContentValues();
        v.put("model_version", model != null ? model : symptomModel);
        v.put("method", chosenConf != null ? "ai+field" : chosenPest != null ? "field evidence" : top != null ? "not confirmed" : "unidentified");
        if (chosenPest != null) v.put("result_pest_id", chosenPest); else v.putNull("result_pest_id");
        v.put("result_name", chosenPest != null ? chosenName : top == null ? null : top.name);
        if (chosenPest != null && chosenConf != null) v.put("confidence", chosenConf);
        else if (top != null && top.aiConf != null) v.put("confidence", top.aiConf);
        else v.putNull("confidence");
        v.put("confidence_level", confLevel);
        Db db = Db.get(this);
        if (savedId == 0) {
            v.put("created_at", System.currentTimeMillis());
            v.put("image_path", path);
            v.put("quality_json", qualityJson);
            if (extraPaths != null && !extraPaths.isEmpty()) v.put("extra_images", new org.json.JSONArray(extraPaths).toString());
            savedId = db.insert("ai_inference_history", v);
            db.audit("detect.save", chosenName == null ? "unidentified" : chosenName);
            db.queue("ai_inference_history", savedId, "insert");
        } else {
            db.update("ai_inference_history", v, savedId);
        }
    }

    /** Confidence of the species answer; photos that disagree on the top answer keep it below Likely (DEC-64). */
    private String aiLevel() {
        String l = Confidence.level(aiList, modelValidated);
        return photos > 1 && spAgree < photos ? Confidence.cap(l, false) : l;
    }

    /** Confidence of the leaf-symptom answer, with the same rule for photos that disagree. */
    private String symLevel() {
        String l = Confidence.level(symList, symValidated);
        return photos > 1 && symAgree < photos ? Confidence.cap(l, false) : l;
    }

    private String agreeText(int agree) {
        return agree == photos
                ? (photos == 2 ? I18n.tr(this, "Both photos give the same top answer.") : I18n.tr(this, "All") + " " + photos + " " + I18n.tr(this, "photos give the same top answer."))
                : agree + " " + I18n.tr(this, "of") + " " + photos + " " + I18n.tr(this, "photos give this top answer, so it stays below Likely. Check the plant again.");
    }
}
