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
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseManager;
import com.gpi.app.logic.DetectEngine;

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
    private String part;
    private int plantPart = 0;
    private Double temp, rh, soil, light;
    private String envSource = "none";
    private LinearLayout candidates, chosenBox, ctxBox;
    private EditText describe;
    private List<ModelRegistry.Prediction> aiList;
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
        readSensors();
        aiList = parsePreds(preds);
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
        }

        // 2. AI evidence
        LinearLayout ai = Ui.card(this, body);
        ai.addView(Ui.title(this, "🧠  AI image evidence"));
        if (aiList.isEmpty()) {
            ai.addView(Ui.chip(this, path == null ? "No photo" : "No model result", Ui.GREY_LIGHT, Ui.MUTED));
            ai.addView(Ui.muted(this, (path == null ? "Detection from symptoms and conditions only. " : "No verified model ran on this photo, so the image gives no species evidence. ")
                    + "GPI ranks candidates from your crop, the affected part, your description and the sensor conditions."));
        } else {
            confLevel = Confidence.level(aiList);
            boolean likely = Confidence.LIKELY.equals(confLevel), possible = Confidence.POSSIBLE.equals(confLevel);
            ai.addView(Ui.chip(this, confLevel, likely ? Ui.GREEN_LIGHT : possible ? Ui.AMBER_LIGHT : Ui.RED_LIGHT, likely ? Ui.GREEN : possible ? Ui.AMBER : Ui.RED));
            ai.addView(Ui.muted(this, "Model: " + model + ". Top results are combined with the field evidence below."));
        }

        // 3. context: what, where, conditions
        ctxBox = Ui.v(this);
        body.addView(ctxBox);
        renderContext();

        body.addView(Ui.section(this, "Ranked candidates"));
        candidates = Ui.v(this);
        body.addView(candidates);
        chosenBox = Ui.v(this);
        body.addView(chosenBox);
        body.addView(Ui.buttonRow(this,
                Ui.button(this, "💾  Save", false, v -> save(false)),
                Ui.button(this, "➕  Add to Screening", true, v -> save(true))));
        fill();
    }

    private void readSensors() {
        Row last = GatewayLink.latest(this, -1, -1);
        if (last == null) return;
        temp = nn(last.d("temp_c")); rh = nn(last.d("rh")); soil = nn(last.d("soil_pct")); light = nn(last.d("light_idx"));
        boolean fresh = System.currentTimeMillis() - last.l("ts") * 1000 < 6 * 3600000L;
        envSource = "sensor " + Ui.time(last.l("ts") * 1000) + (fresh ? "" : " (older than 6 h)");
    }

    private static Double nn(double d) { return Double.isNaN(d) ? null : d; }

    private void renderContext() {
        ctxBox.removeAllViews();
        LinearLayout c = Ui.card(this, ctxBox);
        c.addView(Ui.title(this, "🌱  Field evidence"));
        c.addView(Ui.selector(this, crop == null ? "🌾" : crop.s("emoji"), "Crop / host", crop == null ? "Any" : crop.s("name"),
                v -> Pickers.crop(this, r -> { crop = r; variety = null; renderContext(); fill(); })));
        c.addView(Ui.divider(this));
        c.addView(Ui.selector(this, "🧬", "Variety", variety == null ? "Not specified" : variety.s("name"), v -> {
            if (crop == null) { Ui.toast(this, "Select a crop first."); return; }
            Pickers.variety(this, crop.l("id"), r -> { variety = r; renderContext(); fill(); });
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
        List<DetectEngine.Candidate> list = DetectEngine.rank(this, in, 12);
        lastList = list;
        referralCard(list);
        LinearLayout c = Ui.card(this, candidates);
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
            m.addView(Ui.muted(this, k.commonName + " · " + Pickers.catLabel(k.category).replaceAll("s$", "")));
            r.addView(m, Ui.weight(1));
            int[] col = k.score >= 0.5 ? new int[]{Ui.GREEN_LIGHT, Ui.GREEN} : k.score >= 0.3 ? new int[]{Ui.AMBER_LIGHT, Ui.AMBER} : new int[]{Ui.GREY_LIGHT, Ui.MUTED};
            r.addView(Ui.chip(this, String.format(Locale.US, "%s %.0f%%", DetectEngine.label(k.score), k.score * 100), col[0], col[1]));
            c.addView(r);
            c.addView(Ui.muted(this, android.text.TextUtils.join("\n", k.evidence)));
            LinearLayout br = Ui.h(this);
            TextView choose = Ui.chip(this, "✔ Choose", Ui.GREEN, Ui.WHITE);
            choose.setOnClickListener(v -> choose(k.pestId, k.name, k.aiConf));
            br.addView(choose);
            TextView details = Ui.chip(this, isOpen ? "Details ›" : "🔒 Details", Ui.WHITE, Ui.GREEN);
            details.setBackground(Ui.outline(Ui.WHITE, Ui.BORDER, dp(1), dp(14)));
            details.setOnClickListener(v -> {
                if (!isOpen) { lockedDialog(k.name); return; }
                startActivity(ctx(new Intent(this, PestDetailActivity.class), k.pestId, "id"));
            });
            br.addView(details);
            c.addView(br);
        }
        c.addView(Ui.muted(this, "Scores combine AI (if any), host, symptoms and conditions. Confirm by comparing the identification keys; ask an expert when unsure."));
    }

    /** Reason the result needs an expert, or null when the evidence is strong. Results are preliminary either way. */
    private String uncertainty(List<DetectEngine.Candidate> list) {
        if (list.isEmpty()) return "no candidate matched the evidence";
        DetectEngine.Candidate top = list.get(0);
        if (top.score < 0.5) return String.format(Locale.US, "weak evidence (top score %.0f%%)", top.score * 100);
        if (list.size() > 1 && top.score - list.get(1).score < 0.12) return "top candidates are too close to separate";
        if (!aiList.isEmpty() && !Confidence.LIKELY.equals(confLevel)) return "AI image confidence is not high (" + confLevel + ")";
        return null;
    }

    private void referralCard(List<DetectEngine.Candidate> list) {
        String why = uncertainty(list);
        LinearLayout c = Ui.card(this, candidates);
        LinearLayout h = Ui.h(this);
        h.addView(Ui.text(this, why == null ? "🟢  Preliminary assessment" : "🟠  Uncertain result", 16, Ui.TEXT, true), Ui.weight(1));
        h.addView(Ui.chip(this, why == null ? "Preliminary" : "Verify", why == null ? Ui.GREEN_LIGHT : Ui.ORANGE_LIGHT, why == null ? Ui.GREEN_DARK : Ui.ORANGE));
        c.addView(h);
        if (why == null) {
            c.addView(Ui.muted(this, "The evidence points clearly to one organism, but AI and field evidence are never a final diagnosis. Check the identification keys before treating; ask an expert if anything does not match."));
            c.addView(Ui.button(this, "🧑‍🔬  Request expert verification", false, v -> refer(null)));
        } else {
            c.addView(Ui.banner(this, "danger", "Expert verification recommended: " + why + ". Do not base control decisions on this result alone."));
            c.addView(Ui.button(this, "🧑‍🔬  Refer to expert", true, v -> refer(why)));
        }
    }

    private void refer(String why) {
        saveRecord();
        List<DetectEngine.Candidate> list = lastList == null ? new ArrayList<>() : lastList;
        ContentValues v = new ContentValues();
        v.put("created_at", System.currentTimeMillis());
        if (savedId > 0) v.put("inference_id", savedId);
        v.put("image_path", path);
        if (crop != null) v.put("crop_id", crop.l("id"));
        if (variety != null) v.put("variety_id", variety.l("id"));
        v.put("part", part);
        v.put("plant_part", PLANT_PARTS[plantPart]);
        v.put("description", describeText);
        Long sp = chosenPest != null ? chosenPest : list.isEmpty() ? null : list.get(0).pestId;
        String sn = chosenPest != null ? chosenName : list.isEmpty() ? null : list.get(0).name;
        if (sp != null) v.put("suggested_pest_id", sp);
        v.put("suggested_name", sn);
        if (!list.isEmpty()) v.put("score", list.get(0).score);
        v.put("reason", why == null ? "requested by the user" : why);
        StringBuilder cands = new StringBuilder();
        for (int i = 0; i < list.size() && i < 5; i++) {
            if (cands.length() > 0) cands.append("; ");
            cands.append(list.get(i).name).append(String.format(Locale.US, " %.0f%%", list.get(i).score * 100));
        }
        v.put("candidates", cands.toString());
        StringBuilder env = new StringBuilder();
        if (temp != null) env.append(Ui.fmt(temp, 1)).append("°C  ");
        if (rh != null) env.append(Ui.fmt(rh, 0)).append("% RH  ");
        if (soil != null) env.append("soil ").append(Ui.fmt(soil, 0)).append("%  ");
        env.append("(").append(envSource).append(")");
        v.put("conditions", env.toString());
        v.put("status", "pending");
        long rid = Db.get(this).insert("expert_reviews", v);
        Db.get(this).audit("expert.refer", "case " + rid + (sn == null ? "" : ": " + sn));
        Intent in = new Intent(this, ExpertReviewActivity.class);
        in.putExtra("id", rid);
        startActivity(in);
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
            c.addView(Ui.buttonRow(this,
                    Ui.button(this, "📈 Predict", false, v -> startActivity(ctx(new Intent(this, PredictionActivity.class), pid, "pest_id"))),
                    Ui.button(this, "🧪 Control", true, v -> startActivity(ctx(new Intent(this, ControlActivity.class), pid, "pest_id")))));
        }
        Ui.toast(this, "Selected " + name);
    }

    private void save(boolean toScreening) {
        saveRecord();
        if (toScreening) {
            Intent in = new Intent(this, ScreeningActivity.class);
            if (path != null) in.putExtra("image_path", path);
            in.putExtra("inference_id", savedId);
            if (chosenPest != null) in.putExtra("pest_id", chosenPest.longValue());
            if (chosenConf != null) in.putExtra("confidence", chosenConf.floatValue());
            startActivity(in);
        } else {
            Ui.toast(this, "Saved to detection history.");
        }
    }

    private void saveRecord() {
        if (savedId == 0) {
            ContentValues v = new ContentValues();
            v.put("created_at", System.currentTimeMillis());
            v.put("image_path", path);
            v.put("model_version", model);
            v.put("method", chosenConf != null ? "ai+field" : chosenPest != null ? "field evidence" : "unidentified");
            if (chosenPest != null) v.put("result_pest_id", chosenPest);
            v.put("result_name", chosenName);
            if (chosenConf != null) v.put("confidence", chosenConf);
            v.put("confidence_level", confLevel);
            v.put("quality_json", qualityJson);
            savedId = Db.get(this).insert("ai_inference_history", v);
            Db.get(this).audit("detect.save", chosenName == null ? "unidentified" : chosenName);
            Db.get(this).queue("ai_inference_history", savedId, "insert");
        }
    }
}
