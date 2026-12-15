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
import com.gpi.app.widget.LineChartView;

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
    /** Rainfall, leaf wetness and shoot length for the published warning rules (DEC-65). */
    private Double rainMm, wetHours, wetTempC, shootCm;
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
            if (field != null && field.has("parent_id")) farm = com.gpi.app.core.Locations.farmOf(db, field);
        }
        if (in.hasExtra("crop_id")) crop = db.row("SELECT * FROM crops WHERE id=?", in.getLongExtra("crop_id", 0));
        if (in.hasExtra("variety_id")) variety = db.row("SELECT * FROM varieties WHERE id=?", in.getLongExtra("variety_id", 0));
        part = in.getStringExtra("part");
        if (pest != null) part = Pickers.partOf(pest.s("category"));
        useSensor(false);
        render();
    }

    /** Latest reading from a gateway on the chosen field, else on any field of the chosen farm.
     *  With a farm or field chosen, readings of other farms are never used. */
    private void useSensor(boolean toast) {
        Db db = Db.get(this);
        String sql = "SELECT r.* FROM sensor_readings r JOIN sensor_gateways g ON g.id=r.gateway_id WHERE g.field_id ";
        Row last;
        if (field != null) last = db.row(sql + "IN " + com.gpi.app.core.Locations.UNDER + " ORDER BY r.ts DESC LIMIT 1", field.l("id"));
        else if (farm != null) last = db.row(sql + "IN " + com.gpi.app.core.Locations.UNDER + " ORDER BY r.ts DESC LIMIT 1", farm.l("id"));
        else last = GatewayLink.latest(this, -1, -1);
        if (last == null) {
            if (envSource.startsWith("sensor")) {       // drop readings that belong to another place
                temp = rh = soil = light = null;
                sensorFresh = false;
                envSource = "manual";
            }
            if (toast) Ui.toast(this, farm == null && field == null ? "No sensor readings stored."
                    : "No sensor readings for this farm or field. Link a gateway to a field, or enter the conditions.");
            return;
        }
        temp = nn(last.d("temp_c")); rh = nn(last.d("rh")); soil = nn(last.d("soil_pct")); light = nn(last.d("light_idx"));
        sensorFresh = System.currentTimeMillis() - last.l("ts") * 1000 < 6 * 3600000L;
        envSource = "sensor " + Ui.time(last.l("ts") * 1000) + (sensorFresh ? "" : " (older than 6 h)");
    }

    private static Double nn(double d) { return Double.isNaN(d) ? null : d; }

    private void render() {
        LinearLayout body = scrollBody();
        if (!requireModule(LicenseManager.M_PREDICTION, body)) return;
        Ui.hero(this, body, com.gpi.app.R.drawable.mi_trending_up, "Pest Risk Prediction", "Offline model · Field-based · Weather and sensors",
                "Ranks the pests, diseases and weeds of your crop by how well the conditions suit them now.");

        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.selector(this, "🏡", "Farm / Location", farm == null ? "All farms (optional)" : farm.s("name"), v -> Pickers.farm(this, r -> { farm = r; field = null; useSensor(false); render(); }, this::render)));
        c.addView(Ui.divider(this));
        c.addView(Ui.selector(this, "🌱", "Field / Plot", field != null ? field.s("name") : farm == null ? "All fields" : "Whole farm", v -> {
            if (farm == null) { Ui.toast(this, "Select a farm first."); return; }
            Pickers.field(this, farm.l("id"), r -> {
                field = r;
                if (crop == null && r.has("crop_id")) crop = Db.get(this).row("SELECT * FROM crops WHERE id=?", r.l("crop_id"));
                useSensor(false); render();
            }, this::render);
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
        String what = part == null ? "pests, diseases and weeds" : Pickers.partNoun(this, part);
        c.addView(Ui.selector(this, "🎯", "Target", pest == null ? "All " + what + " of this crop with rules" : Pickers.pestLabel(this, pest.l("id")), v ->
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
        env.addView(Ui.muted(this, envSource.startsWith("sensor")
                ? "From the sensor reading of " + envSource.substring("sensor ".length()) + ". You can change the values."
                : "Optional. Type what you measured, or use the latest sensor reading."));
        env.addView(num("Temperature (°C)", "e.g. 24.5", temp, v -> { temp = v; envSource = "manual"; sensorFresh = false; }));
        env.addView(num("Relative humidity (%)", "e.g. 75", rh, v -> { rh = v; envSource = "manual"; sensorFresh = false; }));
        env.addView(num("Soil moisture (relative %)", "e.g. 40", soil, v -> { soil = v; envSource = "manual"; sensorFresh = false; }));
        env.addView(Ui.button(this, "📡 Use latest sensor data", false, v -> { useSensor(true); render(); }));

        LinearLayout wc = Ui.card(this, body);
        wc.addView(Ui.text(this, "Rain and leaf wetness", 16, Ui.TEXT, true));
        wc.addView(Ui.muted(this, "Optional, for the published warning rules. The bundled environmental rules do not use these values."));
        wc.addView(num("Rain in the last 24 h (mm)", "e.g. 12", rainMm, v -> rainMm = v));
        wc.addView(num("Leaf wetness, continuous (hours)", "e.g. 9", wetHours, v -> wetHours = v));
        wc.addView(num("Average temperature during that wet period (°C)", "leave empty to use the temperature above", wetTempC, v -> wetTempC = v));
        wc.addView(num("Shoot length (cm, grapevine)", "e.g. 15", shootCm, v -> shootCm = v));
        wc.addView(Ui.muted(this, "Rules in this version: Hutton criteria (potato late blight, from sensor history), the 3-10 rule (grape downy mildew) and the revised Mills table (apple scab). Each names its source and is a monitoring aid, not a treatment decision."));

        body.addView(Ui.button(this, "📊  Run prediction (offline)", true, v -> run(body)));
        LinearLayout note = Ui.card(this, body);
        note.addView(Ui.text(this, "🧠 Offline model", 15, Ui.TEXT, true));
        note.addView(Ui.muted(this, "Combines pest-specific environmental rules, recent screening counts and data quality. The bundled rules are DRAFT summaries and must be validated locally; use results as monitoring guidance, not as a treatment decision."));
    }

    interface OnNum { void set(Double v); }

    private LinearLayout num(String label, String hint, Double val, OnNum set) {
        LinearLayout box = Ui.v(this);
        box.addView(Ui.text(this, label, 13, Ui.MUTED, true));
        EditText e = Ui.numberEdit(this, hint);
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
        in.weather.rainMm = rainMm; in.weather.wetHours = wetHours; in.weather.wetTempC = wetTempC; in.weather.shootCm = shootCm;
        in.varietyId = variety == null ? null : variety.l("id");
        in.fieldId = field == null ? null : field.l("id");
        in.farmId = farm == null ? null : farm.l("id");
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
            else if (in.farmId != null) v.put("field_id", in.farmId);      // farm-wide forecast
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
                if (in.weather.rainMm != null) o.put("rain_mm", in.weather.rainMm);
                if (in.weather.wetHours != null) o.put("wet_hours", in.weather.wetHours);
                if (in.weather.wetTempC != null) o.put("wet_temp", in.weather.wetTempC);
                if (in.weather.shootCm != null) o.put("shoot_cm", in.weather.shootCm);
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
        scrollToTopNext();                                  // a new page, not a refresh of the form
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

        LinearLayout t3 = Ui.card(this, body);
        t3.addView(Ui.text(this, "Top risks" + (variety == null ? "" : " · " + variety.s("name")), 15, Ui.TEXT, true));
        for (int i = 0; i < Math.min(3, results.size()); i++) {
            RiskEngine.Result r = results.get(i);
            LinearLayout row = Ui.h(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, dp(6), 0, 0);
            row.addView(Ui.text(this, (i + 1) + ".", 14, Ui.MUTED, true), Ui.lp(dp(22), -2));
            row.addView(Ui.italic(this, r.pestName, 14, Ui.TEXT, true), Ui.weight(1));
            row.addView(Ui.levelChip(this, r.level));
            t3.addView(row);
            LinearLayout bar = Ui.h(this);
            bar.setPadding(dp(22), dp(3), 0, dp(2));
            android.view.View fill = new android.view.View(this);
            fill.setBackground(Ui.round(Ui.levelColors(r.level)[1], dp(3)));
            android.view.View rest = new android.view.View(this);
            rest.setBackground(Ui.round(Ui.GREY_LIGHT, dp(3)));
            float sc = (float) Math.max(0.02, Math.min(1, r.score));
            bar.addView(fill, new LinearLayout.LayoutParams(0, dp(6), sc));
            bar.addView(rest, new LinearLayout.LayoutParams(0, dp(6), 1 - sc));
            t3.addView(bar);
        }

        LinearLayout tabBody = Ui.v(this);
        body.addView(Ui.tabs(this, new String[]{"All risks (" + results.size() + ")", "Factors", "History"}, 0, i -> resultTab(tabBody, i)));
        body.addView(tabBody);
        resultTab(tabBody, 0);
        body.addView(Ui.buttonRow(this,
                Ui.button(this, "📄 Save report", false, v -> pdf()),
                Ui.button(this, "↺ New prediction", true, v -> { titleView.setText(com.gpi.app.core.I18n.tr(PredictionActivity.this, "Pest Prediction")); render(); })));
    }

    private void resultTab(LinearLayout body, int tab) {
        body.removeAllViews();
        if (tab == 1) { factors(body); return; }
        if (tab == 2) { history(body); return; }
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
            warnings(c, r);
            c.addView(Ui.buttonRow(this,
                    Ui.button(this, "Details", false, v -> startActivity(ctx(new Intent(this, PestDetailActivity.class), r.pestId, "id"))),
                    Ui.button(this, "🧪 Control plan", true, v -> startActivity(ctx(new Intent(this, ControlActivity.class), r.pestId, "pest_id")))));
        }
    }

    /** What the forecast was computed from. */
    private void factors(LinearLayout body) {
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.text(this, "Conditions used", 15, Ui.TEXT, true));
        c.addView(Ui.kv(this, "Temperature", temp == null ? "—" : Ui.fmt(temp, 1) + " °C"));
        c.addView(Ui.kv(this, "Humidity", rh == null ? "—" : Ui.fmt(rh, 0) + " %"));
        c.addView(Ui.kv(this, "Soil moisture", soil == null ? "—" : Ui.fmt(soil, 0) + " % (relative)"));
        c.addView(Ui.kv(this, "Rain in 24 h", rainMm == null ? "—" : Ui.fmt(rainMm, 1) + " mm"));
        c.addView(Ui.kv(this, "Leaf wetness", wetHours == null ? "—" : Ui.fmt(wetHours, 1) + " h"));
        c.addView(Ui.kv(this, "Source", envSource));
        c.addView(Ui.kv(this, "Scope", field != null ? field.s("name") : farm != null ? farm.s("name") + " (whole farm)" : "All farms"));
        RiskEngine.Result top = results.get(0);
        LinearLayout e = Ui.card(this, body);
        e.addView(Ui.italic(this, top.pestName, 15, Ui.TEXT, true));
        e.addView(Ui.muted(this, "Highest risk. Each line is one rule or record that moved the score."));
        for (String line : top.evidence) e.addView(Ui.body(this, line.startsWith("•") ? line : "• " + line));
    }

    /**
     * Published warning rules for this organism (DEC-65), each with its verdict and source. They are shown
     * next to the score and never folded into it.
     */
    private void warnings(LinearLayout c, RiskEngine.Result r) {
        if (r.warnings.isEmpty()) return;
        c.addView(Ui.divider(this));
        c.addView(Ui.text(this, "Published warning rules", 14, Ui.TEXT, true));
        for (com.gpi.app.logic.WarningRules.Warning w : r.warnings) {
            LinearLayout h = Ui.h(this);
            h.setGravity(Gravity.CENTER_VERTICAL);
            h.addView(Ui.text(this, w.name, 14, Ui.TEXT, true), Ui.weight(1));
            h.addView(Ui.chip(this, w.met == null ? "No data" : w.met ? "Conditions met" : "Not met",
                    w.met == null ? Ui.GREY_LIGHT : w.met ? Ui.RED_LIGHT : Ui.GREEN_LIGHT,
                    w.met == null ? Ui.MUTED : w.met ? Ui.RED : Ui.GREEN));
            c.addView(h);
            c.addView(Ui.body(this, w.detail));
            c.addView(Ui.muted(this, Ui.source(w.source)));
        }
    }

    /** Scores of earlier saved forecasts for the top organisms: real past runs only, no projected curve. */
    private void history(LinearLayout body) {
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.text(this, "Earlier forecasts (last 90 days)", 15, Ui.TEXT, true));
        int[] colors = {0xFFE53935, 0xFFFB8C00, 0xFF1E88E5};
        List<LineChartView.Series> ss = new ArrayList<>();
        int points = 0;
        long since = System.currentTimeMillis() - 90L * 86400000L;
        for (int i = 0; i < Math.min(3, results.size()); i++) {
            RiskEngine.Result r = results.get(i);
            LineChartView.Series s = new LineChartView.Series(r.pestName, colors[i]);
            for (Row x : Db.get(this).rows("SELECT created_at, score FROM prediction_records WHERE pest_id=? AND created_at>=?" +
                    (crop != null ? " AND crop_id=" + crop.l("id") : "") + " ORDER BY created_at", r.pestId, since)) {
                s.add(x.l("created_at"), x.d("score") * 100);
                points++;
            }
            ss.add(s);
        }
        LineChartView chart = new LineChartView(this);
        chart.setSeries(ss);
        chart.setRange(0, 100);
        chart.setEmptyText("No earlier forecasts yet");
        c.addView(chart, Ui.lp(-1, dp(220)));
        c.addView(Ui.muted(this, points <= results.size()
                ? "Only today's run is stored. Run predictions regularly (or let sensors feed them) to see how the risk has moved."
                : "Each point is a forecast saved on this phone (score 0–100). This is the record of past runs, not a projection of the coming days."));
    }

    private Intent ctx(Intent in, long pestId, String key) {
        in.putExtra(key, pestId);
        if (crop != null) in.putExtra("crop_id", crop.l("id"));
        if (variety != null) in.putExtra("variety_id", variety.l("id"));
        return in;
    }

    private void pdf() {
        try {
            ReportBuilder r = new ReportBuilder("Pest Prediction Report", (crop == null ? "" : crop.s("name")) + (field != null ? " · " + field.s("name") : farm != null ? " · " + farm.s("name") : "") + " · next " + period + " days");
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
