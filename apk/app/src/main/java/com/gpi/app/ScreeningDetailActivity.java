package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.LinearLayout;

import com.gpi.app.ai.ImageTools;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Paths;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.logic.Assessment;
import com.gpi.app.logic.ReportBuilder;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Screening result: Summary, Pests, Damage, Advice. */
public class ScreeningDetailActivity extends BaseActivity {
    private long id;
    private Row s;
    /** "Farm / Field / Plot" of the screening, and its farm (for the map). */
    private String place;
    private Long farmId;
    private LinearLayout tabBody;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        id = getIntent().getLongExtra("id", 0);
        setupShell("Screening Result", NAV_NONE);
        s = Db.get(this).row("SELECT s.*, f.name fname, p.name farm, p.id farm_id, c.name cname, v.name vname FROM screening_records s " +
                "LEFT JOIN field_locations f ON f.id=s.field_id LEFT JOIN field_locations p ON p.id=f.parent_id " +
                "LEFT JOIN crops c ON c.id=s.crop_id LEFT JOIN varieties v ON v.id=s.variety_id WHERE s.id=?", id);
        if (s == null) { finish(); return; }
        place = s.has("field_id") ? com.gpi.app.core.Locations.path(Db.get(this), s.l("field_id")) : "—";   // "Farm / Field / Plot"
        Row farmRow = s.has("field_id") ? com.gpi.app.core.Locations.farmOf(Db.get(this), Db.get(this).row("SELECT * FROM field_locations WHERE id=?", s.l("field_id"))) : null;
        farmId = farmRow == null ? null : farmRow.l("id");
        LinearLayout body = scrollBody();
        long nObs = Db.get(this).num("SELECT COUNT(*) FROM screening_observations WHERE screening_id=?", id);
        body.addView(Ui.tabs(this, new String[]{"Summary", "Pests (" + nObs + ")", "Damage", "Advice"}, 0, this::show));
        tabBody = Ui.v(this);
        body.addView(tabBody);
        body.addView(Ui.buttonRow(this,
                Ui.button(this, "📄  PDF report", false, v -> pdf()),
                Ui.button(this, "📈  Predict risk", true, v -> {
                    Intent in = new Intent(this, PredictionActivity.class);
                    in.putExtra("field_id", s.l("field_id"));
                    in.putExtra("crop_id", s.l("crop_id"));
                    startActivity(in);
                })));
        show(0);
    }

    private void show(int t) {
        tabBody.removeAllViews();
        Db db = Db.get(this);
        LinearLayout c = Ui.card(this, tabBody);
        switch (t) {
            case 0: {
                LinearLayout r1 = Ui.h(this);
                r1.addView(Ui.text(this, "Infestation level", 14, Ui.GREEN, true), Ui.weight(1));
                int[] lc = Ui.levelColors(s.s("risk_level"));
                r1.addView(Ui.chip(this, Assessment.levelWord(s, "infestation_level"), lc[0], lc[1]));
                c.addView(r1);
                LinearLayout r2 = Ui.h(this);
                r2.addView(Ui.text(this, "Risk assessment", 14, Ui.GREEN, true), Ui.weight(1));
                r2.addView(Ui.levelChip(this, s.s("risk_level")));
                c.addView(r2);
                c.addView(Ui.body(this, s.s("assessment")));
                LinearLayout d = Ui.card(this, tabBody);
                d.addView(Ui.text(this, "📋 Screening record", 16, Ui.TEXT, true));
                d.addView(Ui.kv(this, "Date & time", Ui.time(s.l("started_at"))));
                d.addView(Ui.kv(this, "Location", place + (s.has("map_x") ? " · " + com.gpi.app.core.I18n.tr(this, "marked on the farm map") : "")));
                d.addView(Ui.kv(this, "Crop & variety", s.s("cname") + " / " + (s.has("vname") ? s.s("vname") : "not specified")));
                d.addView(Ui.kv(this, "Growth stage", s.s("stage")));
                d.addView(Ui.kv(this, "Environment", env(this, s.has("temp_c") ? s.d("temp_c") : null, s.has("rh") ? s.d("rh") : null, s.has("soil_pct") ? s.d("soil_pct") : null, s.s("env_source"))));
                d.addView(Ui.kv(this, "Follow-up", Ui.date(s.l("followup_date"))));
                d.addView(Ui.kv(this, "Recorded by", s.s("recorded_by")));
                if (s.has("notes")) d.addView(Ui.kv(this, "Notes", s.s("notes")));
                if (farmId != null) d.addView(Ui.button(this, "🗺  Show on the farm map", false, v -> {
                    android.content.Intent in = new android.content.Intent(this, MapActivity.class);
                    in.putExtra("farm_id", farmId);
                    if (s.has("field_id")) in.putExtra("field_id", s.l("field_id"));
                    startActivity(in);
                }));
                break;
            }
            case 1: {
                List<Row> obs = db.rows("SELECT o.*, p.category, pc.count, pc.unit, pc.threshold, pc.above_threshold, pc.sample_size FROM screening_observations o " +
                        "LEFT JOIN pests p ON p.id=o.pest_id LEFT JOIN pest_counts pc ON pc.screening_id=o.screening_id AND pc.pest_id=o.pest_id WHERE o.screening_id=?", id);
                if (obs.isEmpty()) c.addView(Ui.muted(this, "No pests observed in this screening."));
                for (Row o : obs) {
                    LinearLayout r = Ui.h(this);
                    r.setPadding(0, dp(6), 0, dp(6));
                    if (o.has("image_path") && new File(o.s("image_path")).exists()) {
                        ImageView iv = new ImageView(this);
                        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                        iv.setImageBitmap(ImageTools.load(o.s("image_path"), 200));
                        r.addView(iv, Ui.lp(dp(76), dp(76)));
                    } else r.addView(Ui.badge(this, Pickers.catEmoji(o.s("category")), Ui.GREEN_LIGHT, 60));
                    LinearLayout m = Ui.v(this);
                    m.setPadding(dp(12), 0, 0, 0);
                    m.addView(Ui.italic(this, obsName(o), 16, Ui.TEXT, true));
                    android.view.ViewGroup ch = new com.gpi.app.widget.FlowRow(this);
                    ch.addView(Ui.chip(this, "Detected", Ui.RED_LIGHT, Ui.RED));
                    ch.addView(Ui.chip(this, "ai".equals(o.s("method")) ? String.format(Locale.US, "AI %.1f%%", o.d("confidence") * 100) : "Manual ID", Ui.GREY_LIGHT, Ui.MUTED));
                    m.addView(ch);
                    if (o.has("count")) m.addView(Ui.muted(this, String.format(Locale.US, "Count %.1f %s (n=%d)%s", o.d("count"), o.s("unit"), o.l("sample_size"),
                            o.has("threshold") ? String.format(Locale.US, " · threshold %.1f%s", o.d("threshold"), o.l("above_threshold") == 1 ? " · EXCEEDED" : "") : "")));
                    r.addView(m, Ui.weight(1));
                    if (o.has("pest_id")) {
                        final long pid = o.l("pest_id");
                        r.setOnClickListener(v -> { Intent in = new Intent(this, PestDetailActivity.class); in.putExtra("id", pid); startActivity(in); });
                    }
                    c.addView(r);
                }
                break;
            }
            case 2: {
                c.addView(Ui.kv(this, "Damage severity", String.format(Locale.US, "%.0f%% (%s)", s.d("damage_percent"), Assessment.damageWord(s.d("damage_percent")))));
                c.addView(Ui.kv(this, "Infestation level", Assessment.levelWord(s, "infestation_level")));
                c.addView(Ui.muted(this, "Severity classes: <5% trace · 5–15% light · 15–30% moderate · 30–50% severe · >50% very severe."));
                for (Row sym : db.rows("SELECT DISTINCT ps.plant_part, ps.symptom, p.scientific_name FROM screening_observations o JOIN pest_symptoms ps ON ps.pest_id=o.pest_id JOIN pests p ON p.id=o.pest_id WHERE o.screening_id=?", id)) {
                    c.addView(Ui.divider(this));
                    c.addView(Ui.kv(this, Ui.cap(sym.s("plant_part")), sym.s("symptom") + " (" + sym.s("scientific_name") + ")"));
                }
                break;
            }
            default: {
                c.addView(Ui.muted(this, "Integrated Pest Management: prevention and non-chemical options first. Chemical control: registered products in your country only."));
                List<Row> methods = db.rows("SELECT DISTINCT m.*, p.scientific_name FROM screening_observations o JOIN control_methods m ON m.pest_id=o.pest_id JOIN pests p ON p.id=o.pest_id " +
                        "WHERE o.screening_id=? ORDER BY p.scientific_name, CASE m.method_type WHEN 'IPM' THEN 0 WHEN 'Biological' THEN 1 WHEN 'Cultural' THEN 2 WHEN 'Physical' THEN 3 WHEN 'Mechanical' THEN 4 ELSE 5 END", id);
                if (methods.isEmpty()) c.addView(Ui.body(this, "No identified pests with control references. Continue monitoring."));
                String last = "";
                for (Row m : methods) {
                    if (!last.equals(m.s("scientific_name"))) { c.addView(Ui.italic(this, m.has("pest_id") ? Pickers.pestLabel(this, m.l("pest_id")) : m.s("scientific_name"), 16, Ui.TEXT, true)); last = m.s("scientific_name"); }
                    c.addView(Ui.chip(this, m.s("method_type"), "Chemical".equals(m.s("method_type")) ? Ui.ORANGE_LIGHT : Ui.GREEN_LIGHT, "Chemical".equals(m.s("method_type")) ? Ui.ORANGE : Ui.GREEN));
                    c.addView(Ui.body(this, m.s("description")));
                    c.addView(Ui.divider(this));
                }
            }
        }
    }

    private void pdf() {
        try {
            Db db = Db.get(this);
            ReportBuilder r = new ReportBuilder("Pest Screening Report", "Screening #" + id + " · " + place);
            r.heading("Screening record");
            r.kv("Date & time", Ui.time(s.l("started_at")));
            r.kv("Crop / variety", s.s("cname") + " / " + (s.has("vname") ? s.s("vname") : "not specified"));
            r.kv("Growth stage", s.s("stage"));
            r.kv("Environment", env(this, s.has("temp_c") ? s.d("temp_c") : null, s.has("rh") ? s.d("rh") : null, s.has("soil_pct") ? s.d("soil_pct") : null, s.s("env_source")));
            r.kv("Damage", String.format(Locale.US, "%.0f%% (%s)", s.d("damage_percent"), Assessment.damageWord(s.d("damage_percent"))));
            r.kv("Infestation level", Assessment.levelWord(s, "infestation_level"));
            r.kv("Risk", s.s("risk_level"));
            r.kv("Recorded by", s.s("recorded_by"));
            r.heading("Assessment");
            r.para(s.s("assessment"));
            r.heading("Observations");
            List<String[]> rows = new ArrayList<>();
            for (Row o : db.rows("SELECT o.*, pc.count, pc.unit, pc.threshold FROM screening_observations o LEFT JOIN pest_counts pc ON pc.screening_id=o.screening_id AND pc.pest_id=o.pest_id WHERE o.screening_id=?", id))
                rows.add(new String[]{obsName(o), o.s("method"), o.has("count") ? Ui.fmt(o.d("count"), 1) + " " + o.s("unit") : "—", o.has("threshold") ? Ui.fmt(o.d("threshold"), 1) : "—"});
            r.table(new String[]{"Pest", "ID method", "Count", "Threshold"}, new float[]{0.4f, 0.15f, 0.3f, 0.15f}, rows);
            r.heading("Notes");
            r.para(s.has("notes") ? s.s("notes") : "—");
            r.space(10);
            r.para("Generated offline by GPI. Reference data is draft until verified by local experts. Use only pesticide products registered in your country.");
            File f = r.save(new File(Paths.reports(this), "screening_" + id + "_" + System.currentTimeMillis() + ".pdf"));
            Db.get(this).audit("report.screening", f.getName());
            ReportsActivity.openFile(this, f);
        } catch (Exception e) {
            Ui.toast(this, "Report failed: " + e.getMessage());
        }
    }

    /** Temperature, humidity and soil moisture as recorded, leaving out what was not measured. */
    static String env(android.content.Context c, Double t, Double rh, Double soil, String src) {
        java.util.List<String> parts = new java.util.ArrayList<>();
        if (t != null) parts.add(Ui.fmt(t, 1) + " °C");
        if (rh != null) parts.add(Ui.fmt(rh, 0) + " % RH");
        if (soil != null) parts.add(Ui.fmt(soil, 0) + " % soil");
        if (parts.isEmpty()) return com.gpi.app.core.I18n.tr(c, "Not recorded");
        return android.text.TextUtils.join(" · ", parts) + (src == null || src.isEmpty() ? "" : " (" + com.gpi.app.core.I18n.tr(c, src) + ")");
    }

    /** Common name (scientific name) when the pest is known; the stored name otherwise. */
    private String obsName(Row o) {
        String l = o.has("pest_id") ? Pickers.pestLabel(this, o.l("pest_id")) : null;
        return l != null ? l : o.has("pest_name") ? o.s("pest_name") : "Unidentified";
    }
}
