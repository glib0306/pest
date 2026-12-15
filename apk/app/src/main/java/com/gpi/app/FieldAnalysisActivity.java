package com.gpi.app;

import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import com.gpi.app.ai.ImageAnalysis;
import com.gpi.app.ai.ImageTools;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.I18n;
import com.gpi.app.core.Photo;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

import java.util.Locale;

/**
 * Field analysis (PDW-IMS modules 4–6): damaged leaf area %, insect counting on sticky traps, and weed cover /
 * density. Measured offline from a photo; the overlay shows what was counted and a sensitivity slider corrects it.
 * Results are saved per field (with the spot marked on the farm photo, if any) for the map, reports and treatment evaluation.
 */
public class FieldAnalysisActivity extends BaseActivity {
    static final String[] MODES = {"damage", "trap", "weed", "survey"};
    static final String[] MODE_LABELS = {"🍂 Leaf damage", "🪤 Trap count", "🌿 Weed cover", "📋 Incidence & severity"};
    /** Severity scales offered for the field survey: highest grade of each. */
    static final int[] SCALES = {4, 5, 9};
    static final String[] UNITS = {"plants", "leaves", "tillers", "fruits", "branches", "quadrats (1 m²)"};
    private int scale = 4, unit = 0;
    private EditText[] gradeEdits;
    private Survey survey;
    private int mode = 0;
    private String path;
    private float sensitivity = 0.5f;
    private ImageAnalysis.Result result;
    private Row crop, pest, variety, farm, field;
    private Float mapX, mapY;   // spot on the farm photo, 0..1
    private boolean saved;
    private LinearLayout resultBox;
    private EditText extra;
    private final Handler ui = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Field analysis", NAV_NONE);
        String m = getIntent().getStringExtra("mode");
        for (int i = 0; i < MODES.length; i++) if (MODES[i].equals(m)) mode = i;
        path = getIntent().getStringExtra("path");
        if (b != null) { mode = b.getInt("mode", mode); path = b.getString("path", path); }
        Db db = Db.get(this);
        Intent in = getIntent();
        if (in.hasExtra("crop_id")) crop = db.row("SELECT * FROM crops WHERE id=?", in.getLongExtra("crop_id", 0));
        if (in.hasExtra("pest_id")) pest = db.row("SELECT * FROM pests WHERE id=?", in.getLongExtra("pest_id", 0));
        if (in.hasExtra("variety_id")) variety = db.row("SELECT * FROM varieties WHERE id=?", in.getLongExtra("variety_id", 0));
        if (in.hasExtra("field_id")) field = db.row("SELECT * FROM field_locations WHERE id=?", in.getLongExtra("field_id", 0));
        if (field != null && field.has("parent_id")) farm = com.gpi.app.core.Locations.farmOf(db, field);
        render();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("mode", mode);
        out.putString("path", path);
    }

    private void render() {
        LinearLayout body = scrollBody();
        // all four methods visible at once (as scrolling tabs, "Incidence & severity" sat off screen)
        body.addView(Ui.tileTabs(this, MODE_LABELS, 4, mode, i -> { mode = i; result = null; saved = false; render(); }));
        if (saved) nextSteps(body);
        LinearLayout c = Ui.card(this, body);
        String[] what = {
            "Damaged leaf area. Photograph one leaf (or leaflet) filling the frame, on a plain background, in diffuse light. Yellowing, brown and necrotic tissue is measured against healthy green tissue. Holes are not counted.",
            "Insect counting. Photograph a yellow or blue sticky trap straight from above, filling the frame. Dark insects on the board are counted; each counted insect is boxed in red so you can check.",
            "Weed cover. Photograph bare soil between crop rows (or before crop emergence) from about 1.5 m. Green vegetation cover is measured; add the number of weeds counted in a quadrat for density."
        };
        if (mode == 3) { surveyForm(body, c); recent(body); return; }
        c.addView(Ui.text(this, MODE_LABELS[mode], 17, Ui.TEXT, true));
        c.addView(Ui.muted(this, what[mode]));
        c.addView(Ui.buttonRow(this,
                Ui.button(this, "📷  Camera", true, v -> Photo.camera(this)),
                Ui.button(this, "🖼  Gallery", false, v -> Photo.gallery(this))));

        LinearLayout ctx = Ui.card(this, body);
        ctx.addView(Ui.selector(this, "🏡", "Field / Plot", field != null ? (farm == null ? "" : farm.s("name") + " · ") + field.s("name") : farm != null ? farm.s("name") : "Not specified",
                v -> Pickers.farm(this, f -> Pickers.field(this, f.l("id"), r -> { farm = f; field = r; mapX = null; mapY = null; render(); }, this::render), this::render)));
        if (farm != null) ctx.addView(Ui.selector(this, "🗺", "Spot on the farm map", mapX != null ? I18n.tr(this, "Marked") : I18n.tr(this, "Optional: tap to mark where you measured"),
                v -> MapActivity.pickPoint(this, farm, field, mapX, mapY, (x, y) -> { mapX = x; mapY = y; render(); })));
        ctx.addView(Ui.selector(this, "🌱", "Crop", crop == null ? null : crop.s("name"), v -> Pickers.crop(this, r -> { crop = r; variety = null; render(); })));
        String part = mode == 2 ? "weed" : null;
        ctx.addView(Ui.selector(this, mode == 2 ? "🌿" : "🐛", mode == 2 ? "Weed species (optional)" : "Organism (optional)", pest == null ? null : Pickers.pestLabel(this, pest.l("id")),
                v -> Pickers.pest(this, crop == null ? null : crop.l("id"), part, r -> { pest = Db.get(this).row("SELECT * FROM pests WHERE id=?", r.l("id")); render(); })));
        extra = Ui.numberEdit(this, mode == 1 ? "Days the trap was exposed (for insects/day)" : mode == 2 ? "Weeds counted in quadrat (optional)" : "Leaves sampled on this plant (optional)");
        ctx.addView(extra);

        resultBox = Ui.v(this);
        body.addView(resultBox);
        if (path != null && !saved) { analyse(); reveal(resultBox); }

        recent(body);
    }

    private void analyse() {
        resultBox.removeAllViews();
        LinearLayout c = Ui.card(this, resultBox);
        c.addView(Ui.muted(this, "Analysing on the device…"));
        final String p = path;
        final int m = mode;
        final float s = sensitivity;
        new Thread(() -> {
            Bitmap bmp = ImageTools.load(p, 1200);
            ImageAnalysis.Result r = bmp == null ? null : m == 0 ? ImageAnalysis.damage(bmp, s) : m == 1 ? ImageAnalysis.trap(bmp, s) : ImageAnalysis.greenCover(bmp, s);
            ui.post(() -> { if (!isFinishing()) show(r); });
        }).start();
    }

    private void show(ImageAnalysis.Result r) {
        result = r;
        resultBox.removeAllViews();
        LinearLayout c = Ui.card(this, resultBox);
        if (r == null) { c.addView(Ui.banner(this, "danger", "The image could not be read.")); return; }
        ImageView iv = new ImageView(this);
        iv.setImageBitmap(r.overlay);
        iv.setAdjustViewBounds(true);
        iv.setClipToOutline(true);
        iv.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(16)));
        c.addView(iv, Ui.match());
        LinearLayout h = Ui.h(this);
        h.setPadding(0, dp(10), 0, 0);
        TextView big = Ui.text(this, mode == 1 ? String.valueOf((int) r.value) : Ui.fmt(r.value, 1) + "%", 34, Ui.GREEN_DARK, true);
        big.setTypeface(Ui.BLACK);
        h.addView(big);
        LinearLayout m = Ui.v(this);
        m.setPadding(dp(12), 0, 0, 0);
        m.addView(Ui.text(this, r.unit, 14, Ui.TEXT, true));
        m.addView(Ui.muted(this, interpret(r)));
        h.addView(m, Ui.weight(1));
        c.addView(h);
        if (r.detail.contains("warning")) c.addView(Ui.banner(this, "warn", "Little plant tissue found: fill the frame with the leaf on a plain background."));
        if (pest != null && pest.has("action_threshold")) c.addView(Ui.banner(this, "info", "🎯 Action threshold for " + pest.s("scientific_name") + ": " + pest.s("action_threshold")));

        c.addView(Ui.text(this, "Sensitivity: adjust until the overlay matches what you see", 13, Ui.MUTED, true));
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress(Math.round(sensitivity * 100));
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int v, boolean u) {}
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) { sensitivity = s.getProgress() / 100f; analyse(); }
        });
        c.addView(sb);
        c.addView(Ui.muted(this, "Colour-based estimate made offline. Check the overlay; for official assessments use the standard rating method for the crop."));
        c.addView(Ui.button(this, "💾  Save measurement", true, v -> save()));
    }

    // ------------------------------------------------------------------ field survey: incidence and severity index

    /** Result of a graded field count. */
    static final class Survey {
        int examined, affected, max;
        int[] counts;
        double incidence, severityIndex;
        String error;

        /**
         * counts[g] = specimens with grade g (0 = healthy). Incidence % = 100 × affected / examined.
         * Severity index % (McKinney) = 100 × Σ(count × grade) / (examined × highest grade).
         */
        static Survey of(int[] counts, int max) {
            Survey s = new Survey();
            s.counts = counts;
            s.max = max;
            long weighted = 0;
            for (int g = 0; g < counts.length; g++) {
                if (counts[g] < 0) { s.error = "Counts cannot be negative."; return s; }
                s.examined += counts[g];
                if (g > 0) s.affected += counts[g];
                weighted += (long) counts[g] * g;
            }
            if (max <= 0) { s.error = "The scale needs a highest grade above 0."; return s; }
            if (s.examined == 0) { s.error = "Enter the number of specimens in at least one grade: nothing was examined."; return s; }
            s.incidence = 100.0 * s.affected / s.examined;
            s.severityIndex = 100.0 * weighted / ((double) s.examined * max);
            return s;
        }
    }

    private void surveyForm(LinearLayout body, LinearLayout c) {
        c.addView(Ui.text(this, MODE_LABELS[3], 17, Ui.TEXT, true));
        c.addView(Ui.muted(this, "Examine a sample of specimens (for example 20 plants along a W walk) and count how many fall in each severity grade of the scale you use; grade 0 is healthy. "
                + "GPI calculates the disease incidence and the severity index. Incidence alone is not yield loss."));
        LinearLayout opts = Ui.h(this);
        TextView sc = Ui.chip(this, "Scale 0–" + scale + " ▾", Ui.SURFACE, Ui.TEXT);
        sc.setBackground(Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1), dp(14)));
        sc.setOnClickListener(v -> Ui.pick(this, "Severity scale", new String[]{"0–4", "0–5", "0–9"}, i -> { scale = SCALES[i]; survey = null; render(); }));
        opts.addView(sc);
        TextView un = Ui.chip(this, "Unit: " + UNITS[unit] + " ▾", Ui.SURFACE, Ui.TEXT);
        un.setBackground(Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1), dp(14)));
        un.setOnClickListener(v -> Ui.pick(this, "Sampling unit", UNITS, i -> { unit = i; render(); }));
        opts.addView(un);
        c.addView(opts);
        gradeEdits = new EditText[scale + 1];
        for (int g = 0; g <= scale; g++) {
            LinearLayout r = Ui.h(this);
            r.setGravity(android.view.Gravity.CENTER_VERTICAL);
            TextView lab = Ui.text(this, g == 0 ? "Grade 0 · healthy" : "Grade " + g + (g == scale ? " · most severe" : ""), 14, Ui.TEXT, g == 0 || g == scale);
            r.addView(lab, Ui.weight(1));
            gradeEdits[g] = Ui.numberEdit(this, "0");
            gradeEdits[g].setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
            r.addView(gradeEdits[g], Ui.lp(dp(110), -2));
            c.addView(r);
        }
        c.addView(Ui.button(this, "🔢  Calculate", true, v -> {
            int[] counts = new int[scale + 1];
            for (int g = 0; g <= scale; g++) {
                String t = gradeEdits[g].getText().toString().trim();
                try { counts[g] = t.isEmpty() ? 0 : Integer.parseInt(t); } catch (Exception e) { Ui.toast(this, "Grade " + g + ": enter a whole number."); return; }
            }
            survey = Survey.of(counts, scale);
            showSurvey();
            reveal(resultBox);
        }));

        LinearLayout ctx = Ui.card(this, body);
        ctx.addView(Ui.selector(this, "🏡", "Field / Plot", field != null ? (farm == null ? "" : farm.s("name") + " · ") + field.s("name") : farm != null ? farm.s("name") : "Not specified",
                v -> Pickers.farm(this, f -> Pickers.field(this, f.l("id"), r -> { farm = f; field = r; mapX = null; mapY = null; render(); }, this::render), this::render)));
        if (farm != null) ctx.addView(Ui.selector(this, "🗺", "Spot on the farm map", mapX != null ? I18n.tr(this, "Marked") : I18n.tr(this, "Optional: tap to mark where you measured"),
                v -> MapActivity.pickPoint(this, farm, field, mapX, mapY, (x, y) -> { mapX = x; mapY = y; render(); })));
        ctx.addView(Ui.selector(this, "🌱", "Crop", crop == null ? null : crop.s("name"), v -> Pickers.crop(this, r -> { crop = r; variety = null; render(); })));
        ctx.addView(Ui.selector(this, "🐛", "Organism (optional)", pest == null ? null : Pickers.pestLabel(this, pest.l("id")),
                v -> Pickers.pest(this, crop == null ? null : crop.l("id"), null, r -> { pest = Db.get(this).row("SELECT * FROM pests WHERE id=?", r.l("id")); render(); })));
        resultBox = Ui.v(this);
        body.addView(resultBox);
    }

    private void showSurvey() {
        resultBox.removeAllViews();
        LinearLayout c = Ui.card(this, resultBox);
        if (survey.error != null) { c.addView(Ui.banner(this, "warn", survey.error)); return; }
        LinearLayout h = Ui.h(this);
        h.addView(metric(Ui.fmt(survey.incidence, 1) + "%", "Incidence"), Ui.weight(1));
        h.addView(metric(Ui.fmt(survey.severityIndex, 1) + "%", "Severity index"), Ui.weight(1));
        c.addView(h);
        c.addView(Ui.kv(this, "Examined", survey.examined + " " + UNITS[unit]));
        c.addView(Ui.kv(this, "Affected", survey.affected + " " + UNITS[unit]));
        c.addView(Ui.kv(this, "Scale", "0–" + survey.max));
        c.addView(Ui.muted(this, "Incidence = 100 × affected ÷ examined. Severity index (McKinney) = 100 × Σ(specimens × grade) ÷ (examined × " + survey.max + ")."));
        if (survey.examined < 10) c.addView(Ui.banner(this, "warn", "Fewer than 10 specimens: the result is very uncertain. Examine more where you can."));
        if (pest != null && pest.has("action_threshold")) c.addView(Ui.banner(this, "info", "🎯 Action threshold for " + pest.s("scientific_name") + ": " + pest.s("action_threshold")));
        c.addView(Ui.button(this, "💾  Save survey", true, v -> saveSurvey()));
    }

    private LinearLayout metric(String value, String label) {
        LinearLayout m = Ui.v(this);
        m.setPadding(0, dp(4), dp(8), dp(8));
        TextView big = Ui.text(this, value, 30, Ui.GREEN_DARK, true);
        big.setTypeface(Ui.BLACK);
        m.addView(big);
        m.addView(Ui.muted(this, label));
        return m;
    }

    private void saveSurvey() {
        if (survey == null || survey.error != null) return;
        try {
            org.json.JSONArray counts = new org.json.JSONArray();
            for (int n : survey.counts) counts.put(n);
            org.json.JSONObject d = new org.json.JSONObject().put("incidence", Math.round(survey.incidence * 10) / 10.0)
                    .put("examined", survey.examined).put("affected", survey.affected).put("scale_max", survey.max)
                    .put("unit", UNITS[unit]).put("counts", counts);
            ContentValues v = new ContentValues();
            v.put("created_at", System.currentTimeMillis());
            v.put("kind", "survey");
            if (crop != null) v.put("crop_id", crop.l("id"));
            if (pest != null) v.put("pest_id", pest.l("id"));
            if (field != null) v.put("field_id", field.l("id"));
            v.put("value", Math.round(survey.severityIndex * 10) / 10.0);
            v.put("unit", "% severity index");
            v.put("method", "graded field count, McKinney index");
            v.put("detail", d.toString());
            v.put("notes", String.format(Locale.US, "Incidence %.1f%% · severity index %.1f%% · %d %s", survey.incidence, survey.severityIndex, survey.examined, UNITS[unit]));
            putSpot(v);
            Db.get(this).insert("field_measurements", v);
            Db.get(this).audit("measure.survey", v.getAsString("notes"));
            Ui.toast(this, "Saved.");
            saved = true;
            survey = null;
            render();
        } catch (Exception e) {
            Ui.toast(this, "Not saved: " + e.getMessage());
        }
    }

    /** After saving: the measurement now counts in the risk forecast, so offer it (and control) for the same context. */
    private void nextSteps(LinearLayout body) {
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.text(this, "✓ Measurement saved", 16, Ui.GREEN, true));
        c.addView(Ui.muted(this, pest == null
                ? "Choose the organism to let this measurement count in its risk forecast."
                : "The forecast for this organism now uses this measurement (for 30 days)."));
        c.addView(Ui.buttonRow(this,
                Ui.button(this, "📈 Predict risk", true, v -> startActivity(next(new Intent(this, PredictionActivity.class)))),
                Ui.button(this, "🧪 Control", false, v -> startActivity(next(new Intent(this, ControlActivity.class))))));
    }

    private Intent next(Intent in) {
        if (pest != null) in.putExtra("pest_id", pest.l("id"));
        if (crop != null) in.putExtra("crop_id", crop.l("id"));
        if (variety != null) in.putExtra("variety_id", variety.l("id"));
        if (field != null) in.putExtra("field_id", field.l("id"));
        return in;
    }

    private String interpret(ImageAnalysis.Result r) {
        if (mode == 0) return r.value < 5 ? "Slight damage (0–5%)" : r.value < 15 ? "Moderate damage (5–15%)" : r.value < 30 ? "Severe damage (15–30%)" : "Very severe damage (>30%)";
        if (mode == 1) {
            double days = num(extra);
            return days > 0 ? String.format(Locale.US, "%.1f insects per trap per day", r.value / days) : "Enter the exposure days for a daily rate";
        }
        double n = num(extra);
        return (r.value < 5 ? "Low" : r.value < 20 ? "Moderate" : "High") + " weed cover" + (n > 0 ? String.format(Locale.US, " · %.0f weeds in quadrat", n) : "");
    }

    private static double num(EditText e) {
        try { return Double.parseDouble(e.getText().toString().trim()); } catch (Exception x) { return 0; }
    }

    private void save() {
        if (result == null) return;
        final ContentValues v = new ContentValues();
        v.put("created_at", System.currentTimeMillis());
        v.put("kind", MODES[mode]);
        v.put("image_path", path);
        if (crop != null) v.put("crop_id", crop.l("id"));
        if (pest != null) v.put("pest_id", pest.l("id"));
        if (field != null) v.put("field_id", field.l("id"));
        v.put("value", result.value);
        v.put("unit", result.unit);
        v.put("method", "colour analysis v1 (offline)");
        double x = num(extra);
        v.put("detail", result.detail.replace("}", ",\"extra\":" + x + "}"));
        v.put("notes", interpret(result));
        Runnable store = () -> {
            Db.get(this).insert("field_measurements", v);
            Db.get(this).audit("measure." + MODES[mode], String.valueOf(result.value));
            Ui.toast(this, v.containsKey("map_x") ? "Saved with its spot on the farm map." : "Saved.");
            saved = true;
            render();
        };
        putSpot(v);
        store.run();
    }

    /** The spot marked on the farm photo (local GIS, DEC-58); no GPS is read. */
    private void putSpot(ContentValues v) {
        if (mapX != null) { v.put("map_x", Math.round(mapX * 10000) / 10000.0); v.put("map_y", Math.round(mapY * 10000) / 10000.0); }
    }

    private void recent(LinearLayout body) {
        java.util.List<Row> rows = Db.get(this).rows("SELECT m.*, c.name crop, p.scientific_name pest FROM field_measurements m LEFT JOIN crops c ON c.id=m.crop_id LEFT JOIN pests p ON p.id=m.pest_id WHERE m.kind=? ORDER BY m.created_at DESC LIMIT 8", MODES[mode]);
        if (rows.isEmpty()) return;
        body.addView(Ui.sectionHeader(this, "Recent measurements", null, null));
        LinearLayout c = Ui.card(this, body);
        for (Row r : rows) {
            String val = "trap".equals(r.s("kind")) ? (int) r.d("value") + " insects" : "survey".equals(r.s("kind")) ? r.s("notes") : Ui.fmt(r.d("value"), 1) + "%";
            c.addView(Ui.row(this, mode == 0 ? "🍂" : mode == 1 ? "🪤" : mode == 2 ? "🌿" : "📋", val + (r.has("pest") ? " · " + r.s("pest") : ""),
                    Ui.time(r.l("created_at")) + (r.has("crop") ? " · " + r.s("crop") : "") + (r.has("map_x") || r.has("lat") ? " · 📍" : ""), null, null));
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        String p = Photo.result(this, req, res, data);
        if (p != null) { path = p; result = null; saved = false; render(); }
    }
}
