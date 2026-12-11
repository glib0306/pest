package com.gpi.app;

import android.content.ContentValues;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gpi.app.bt.GatewayLink;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseManager;
import com.gpi.app.logic.ReportBuilder;
import com.gpi.app.logic.RiskEngine;
import com.gpi.app.widget.GaugeView;

import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/** Pest prediction (SRS 4.6, 10). Offline rule engine; results are saved locally. */
public class PredictionActivity extends BaseActivity {
    private Row farm, field, crop, variety, pest;
    private int period = 7;
    private Double temp, rh, soil, light;
    private String part;
    private boolean sensorFresh;
    private String envSource = "manual";
    private List<RiskEngine.Result> results;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Predict", NAV_NONE);
        Db db = Db.get(this);
        Intent in = getIntent();
        if (in.hasExtra("pest_id")) pest = db.row("SELECT * FROM pests WHERE id=?", in.getLongExtra("pest_id", 0));
        if (in.hasExtra("field_id")) {
            field = db.row("SELECT * FROM field_locations WHERE id=?", in.getLongExtra("field_id", 0));
            if (field != null && field.has("parent_id")) farm = db.row("SELECT * FROM field_locations WHERE id=?", field.l("parent_id"));
        }
        if (in.hasExtra("crop_id")) crop = db.row("SELECT * FROM crops WHERE id=?", in.getLongExtra("crop_id", 0));
        if (in.hasExtra("variety_id")) variety = db.row("SELECT * FROM varieties WHERE id=?", in.getLongExtra("variety_id", 0));
        part = in.getStringExtra("part");
        if (pest != null) part = Pickers.partOf(pest.s("category"));
        useSensor(false);
        render();
    }

    private void useSensor(boolean toast) {
        long gw = field == null ? -1 : Db.get(this).num("SELECT id FROM sensor_gateways WHERE field_id=? LIMIT 1", field.l("id"));
        Row last = GatewayLink.latest(this, gw > 0 ? gw : -1, -1);
        if (last == null) { if (toast) Ui.toast(this, "No sensor readings stored."); return; }
        temp = nn(last.d("temp_c")); rh = nn(last.d("rh")); soil = nn(last.d("soil_pct")); light = nn(last.d("light_idx"));
        sensorFresh = System.currentTimeMillis() - last.l("ts") * 1000 < 6 * 3600000L;
        envSource = "sensor " + Ui.time(last.l("ts") * 1000) + (sensorFresh ? "" : " (older than 6 h)");
    }

    private static Double nn(double d) { return Double.isNaN(d) ? null : d; }

    private void render() {
        LinearLayout body = scrollBody();
        if (!requireModule(LicenseManager.M_PREDICTION, body)) return;
        LinearLayout hero = Ui.card(this, body);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView e = Ui.text(this, "📈", 36, Ui.TEXT, false);
        e.setGravity(Gravity.CENTER);
        hero.addView(e);
        TextView t = Ui.text(this, "Risk forecast · Offline model · Field-based", 14, Ui.GREEN, true);
        t.setGravity(Gravity.CENTER);
        hero.addView(t);

        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.selector(this, "🏡", "Farm / Location", farm == null ? "Any" : farm.s("name"), v -> Pickers.farm(this, r -> { farm = r; field = null; render(); }, this::render)));
        c.addView(Ui.divider(this));
        c.addView(Ui.selector(this, "🌱", "Field / Plot", field == null ? "Any" : field.s("name"), v -> {
            if (farm == null) { Ui.toast(this, "Select a farm first."); return; }
            Pickers.field(this, farm.l("id"), r -> { field = r; useSensor(false); render(); }, this::render);
        }));
        c.addView(Ui.divider(this));
        c.addView(Ui.selector(this, crop == null ? "🌾" : crop.s("emoji"), "Crop *", crop == null ? null : crop.s("name"), v -> Pickers.crop(this, r -> { crop = r; variety = null; render(); })));
        c.addView(Ui.divider(this));
        LinearLayout vr = Ui.selector(this, "🧬", "Variety", variety == null ? "Not specified" : variety.s("name"), v -> {
            if (crop == null) { Ui.toast(this, "Select a crop first."); return; }
            Pickers.variety(this, crop.l("id"), r -> { variety = r; render(); });
        });
        if (variety != null) {
            boolean lic = LicenseManager.varietyLicensed(this, variety.l("id"));
            vr.addView(Ui.chip(this, lic ? "✓ Licensed" : "Not licensed", lic ? Ui.GREEN_LIGHT : Ui.GREY_LIGHT, lic ? Ui.GREEN : Ui.MUTED), 1);
        }
        c.addView(vr);
        c.addView(Ui.divider(this));
        String[] types = {"All: pests, diseases, weeds", "🐛 Pests", "🍄 Diseases", "🌿 Weeds"};
        c.addView(Ui.selector(this, Pickers.partEmoji(part), "Type", part == null ? "All" : Pickers.partLabel(part), v -> Ui.pick(this, "Type", types, i -> {
            part = i == 0 ? null : Pickers.PARTS[i - 1];
            if (pest != null && part != null && !part.equals(Pickers.partOf(pest.s("category")))) pest = null;
            render();
        })));
        c.addView(Ui.divider(this));
        String what = part == null ? "pests, diseases and weeds" : Pickers.partLabel(part).toLowerCase();
        c.addView(Ui.selector(this, "🎯", "Target", pest == null ? "All " + what + " of this crop with rules" : pest.s("scientific_name"), v ->
                Ui.pick(this, "Target", new String[]{"All " + what + " of the crop", "Choose one…"}, i -> {
                    if (i == 0) { pest = null; render(); } else Pickers.pest(this, crop == null ? null : crop.l("id"), part, r -> { pest = Db.get(this).row("SELECT * FROM pests WHERE id=?", r.l("id")); render(); });
                })));
        c.addView(Ui.divider(this));
        c.addView(Ui.selector(this, "📅", "Prediction period", "Next " + period + " days", v -> {
            int[] d = {3, 7, 14};
            Ui.pick(this, "Period", new String[]{"3 days", "7 days", "14 days"}, i -> { period = d[i]; render(); });
        }));

        LinearLayout env = Ui.card(this, body);
        env.addView(Ui.text(this, "Conditions", 16, Ui.TEXT, true));
        env.addView(Ui.muted(this, "Source: " + envSource));
        env.addView(num("Temperature (°C)", temp, v -> { temp = v; envSource = "manual"; sensorFresh = false; }));
        env.addView(num("Relative humidity (%)", rh, v -> { rh = v; envSource = "manual"; sensorFresh = false; }));
        env.addView(num("Soil moisture (relative %)", soil, v -> { soil = v; envSource = "manual"; sensorFresh = false; }));
        env.addView(Ui.button(this, "📡 Use latest sensor data", false, v -> { useSensor(true); render(); }));

        body.addView(Ui.button(this, "📊  Run prediction (offline)", true, v -> run(body)));
        LinearLayout note = Ui.card(this, body);
        note.addView(Ui.text(this, "🧠 Offline model", 15, Ui.TEXT, true));
        note.addView(Ui.muted(this, "Combines pest-specific environmental rules, recent screening counts and data quality. The bundled rules are DRAFT summaries and must be validated locally; use results as monitoring guidance, not as a treatment decision."));
    }

    interface OnNum { void set(Double v); }

    private LinearLayout num(String label, Double val, OnNum set) {
        LinearLayout box = Ui.v(this);
        box.addView(Ui.text(this, label, 13, Ui.MUTED, true));
        EditText e = Ui.numberEdit(this, label);
        if (val != null) e.setText(Ui.fmt(val, 1));
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                try { set.set(Double.parseDouble(s.toString().trim())); } catch (Exception ex) { set.set(null); }
            }
        });
        box.addView(e);
        return box;
    }

    private void run(LinearLayout body) {
        if (crop == null && pest == null) { Ui.toast(this, "Select a crop (or a pest)."); return; }
        RiskEngine.Inputs in = new RiskEngine.Inputs();
        if (variety != null && !LicenseManager.varietyOpen(this, variety.l("id"), part)) { lockedDialog(variety.s("name")); return; }
        in.temp = temp; in.rh = rh; in.soil = soil; in.light = light; in.sensorFresh = sensorFresh; in.envSource = envSource;
        in.varietyId = variety == null ? null : variety.l("id");
        in.fieldId = field == null ? null : field.l("id");
        in.cropId = crop == null ? null : crop.l("id");
        in.periodDays = period;
        List<Long> pests = new ArrayList<>();
        if (pest != null) pests.add(pest.l("id"));
        else for (Row r : Db.get(this).rows("SELECT DISTINCT h.pest_id FROM pest_hosts h JOIN pests p ON p.id=h.pest_id WHERE h.crop_id=? " +
                (part == null ? "" : "AND p.category IN " + Pickers.catSql(part) + " ") +
                "AND EXISTS (SELECT 1 FROM prediction_models m WHERE m.pest_id=h.pest_id)", crop.l("id"))) pests.add(r.l("pest_id"));
        if (pests.isEmpty()) { Ui.toast(this, "Nothing recorded on this crop has prediction rules yet."); return; }
        results = new ArrayList<>();
        for (Long p : pests) results.add(RiskEngine.evaluate(this, p, in));
        Collections.sort(results, (a, b) -> Double.compare(b.score, a.score));
        save(in);
        showResults();
    }

    private void save(RiskEngine.Inputs in) {
        Db db = Db.get(this);
        db.w().beginTransaction();     // one commit for all results instead of ~3 per organism
        try {
            saveAll(db, in);
            db.w().setTransactionSuccessful();
        } finally { db.w().endTransaction(); }
    }

    private void saveAll(Db db, RiskEngine.Inputs in) {
        for (RiskEngine.Result r : results) {
            ContentValues v = new ContentValues();
            v.put("created_at", System.currentTimeMillis());
            if (in.fieldId != null) v.put("field_id", in.fieldId);
            if (in.cropId != null) v.put("crop_id", in.cropId);
            if (variety != null) v.put("variety_id", variety.l("id"));
            v.put("pest_id", r.pestId);
            v.put("risk_level", r.level);
            v.put("score", r.score);
            v.put("confidence", r.confidence);
            v.put("trend", r.trend);
            v.put("outbreak_period", r.outbreak);
            try {
                JSONObject o = new JSONObject();
                o.put("temp", in.temp); o.put("rh", in.rh); o.put("soil", in.soil); o.put("source", in.envSource);
                v.put("inputs_json", o.toString());
            } catch (Exception ignored) { }
            v.put("evidence", android.text.TextUtils.join("\n", r.evidence));
            v.put("period_days", in.periodDays);
            long id = db.insert("prediction_records", v);
            db.queue("prediction_records", id, "insert");
            if ("Critical".equals(r.level) || "High".equals(r.level))
                db.alert(r.level, "Prediction", r.level + " risk: " + r.pestName, r.advice);
        }
        db.audit("prediction.run", results.size() + " pests");
    }

    private void showResults() {
        LinearLayout body = scrollBody();
        titleView.setText(com.gpi.app.core.I18n.tr(PredictionActivity.this, "Prediction Result"));
        RiskEngine.Result top = results.get(0);
        LinearLayout g = Ui.card(this, body);
        LinearLayout gr = Ui.h(this);
        LinearLayout left = Ui.v(this);
        left.setGravity(Gravity.CENTER_HORIZONTAL);
        GaugeView gauge = new GaugeView(this);
        gauge.setValue((float) top.score);
        left.addView(gauge, Ui.lp(dp(150), dp(84)));
        TextView lv = Ui.text(this, top.level + " risk", 18, Ui.levelColors(top.level)[1], true);
        lv.setGravity(Gravity.CENTER);
        left.addView(lv);
        gr.addView(left, Ui.weight(1));
        LinearLayout right = Ui.v(this);
        right.setBackground(Ui.round(Ui.ORANGE_LIGHT, dp(12)));
        right.setPadding(dp(12), dp(10), dp(12), dp(10));
        right.addView(Ui.text(this, "📅 Period", 13, Ui.MUTED, true));
        right.addView(Ui.text(this, "Next " + period + " days", 15, Ui.TEXT, true));
        right.addView(Ui.text(this, "🎯 Score", 13, Ui.MUTED, true));
        right.addView(Ui.text(this, String.format(Locale.US, "%.0f / 100", top.score * 100), 17, Ui.ORANGE, true));
        right.addView(Ui.text(this, "Data quality: " + top.confidence, 12.5f, Ui.MUTED, false));
        gr.addView(right, Ui.weight(1));
        g.addView(gr);
        g.addView(Ui.chip(this, "DRAFT model: monitoring guidance only", Ui.AMBER_LIGHT, Ui.AMBER));

        body.addView(Ui.section(this, "Predicted risks (" + results.size() + ")" + (variety == null ? "" : " · " + variety.s("name"))));
        for (final RiskEngine.Result r : results) {
            LinearLayout c = Ui.card(this, body);
            LinearLayout h = Ui.h(this);
            LinearLayout m = Ui.v(this);
            m.addView(Ui.italic(this, r.pestName, 16, Ui.TEXT, true));
            m.addView(Ui.muted(this, r.commonName + " · trend: " + r.trend));
            h.addView(m, Ui.weight(1));
            h.addView(Ui.levelChip(this, String.format(Locale.US, "%s (%.0f%%)", r.level, r.score * 100).replace("Insufficient data (0%)", "Insufficient data")));
            c.addView(h);
            c.addView(Ui.kv(this, "Outbreak period", r.outbreak));
            c.addView(Ui.kv(this, "Confidence", r.confidence + " (data quality)"));
            c.addView(Ui.kv(this, "Advice", r.advice));
            c.addView(Ui.muted(this, android.text.TextUtils.join("\n", r.evidence)));
            c.addView(Ui.buttonRow(this,
                    Ui.button(this, "Details", false, v -> startActivity(ctx(new Intent(this, PestDetailActivity.class), r.pestId, "id"))),
                    Ui.button(this, "🧪 Control plan", true, v -> startActivity(ctx(new Intent(this, ControlActivity.class), r.pestId, "pest_id")))));
        }
        body.addView(Ui.buttonRow(this,
                Ui.button(this, "📄 Save report", false, v -> pdf()),
                Ui.button(this, "↺ New prediction", true, v -> { titleView.setText(com.gpi.app.core.I18n.tr(PredictionActivity.this, "Pest Prediction")); render(); })));
    }

    private Intent ctx(Intent in, long pestId, String key) {
        in.putExtra(key, pestId);
        if (crop != null) in.putExtra("crop_id", crop.l("id"));
        if (variety != null) in.putExtra("variety_id", variety.l("id"));
        return in;
    }

    private void pdf() {
        try {
            ReportBuilder r = new ReportBuilder("Pest Prediction Report", (crop == null ? "" : crop.s("name")) + (field == null ? "" : " · " + field.s("name")) + " · next " + period + " days");
            r.heading("Conditions");
            r.kv("Temperature", temp == null ? "—" : Ui.fmt(temp, 1) + " °C");
            r.kv("Humidity", rh == null ? "—" : Ui.fmt(rh, 0) + " %");
            r.kv("Soil moisture", soil == null ? "—" : Ui.fmt(soil, 0) + " % (relative)");
            r.kv("Source", envSource);
            r.heading("Results");
            List<String[]> rows = new ArrayList<>();
            for (RiskEngine.Result x : results) rows.add(new String[]{x.pestName, x.level, String.format(Locale.US, "%.0f", x.score * 100), x.trend, x.confidence});
            r.table(new String[]{"Pest", "Risk", "Score", "Trend", "Data quality"}, new float[]{0.36f, 0.18f, 0.12f, 0.16f, 0.18f}, rows);
            for (RiskEngine.Result x : results) {
                r.heading(x.pestName);
                r.para(x.advice);
                r.para(android.text.TextUtils.join("\n", x.evidence));
            }
            r.space(8);
            r.para("DRAFT rule-based model. Validate against local pest-specific models before making treatment decisions.");
            File f = r.save(new File(com.gpi.app.core.Paths.reports(this), "prediction_" + System.currentTimeMillis() + ".pdf"));
            ReportsActivity.openFile(this, f);
        } catch (Exception e) {
            Ui.toast(this, "Report failed: " + e.getMessage());
        }
    }
}
