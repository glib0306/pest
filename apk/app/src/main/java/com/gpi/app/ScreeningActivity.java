package com.gpi.app;

import android.content.ContentValues;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import com.gpi.app.ai.ImageTools;
import com.gpi.app.bt.GatewayLink;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Photo;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseManager;
import com.gpi.app.logic.Assessment;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Pest screening workflow (SRS 5): Field → Observe → Record → Assess. */
public class ScreeningActivity extends BaseActivity {

    static class Obs {
        Long pestId; String name; String method = "manual"; Float conf; String image; Long inferenceId;
        double count = Double.NaN, threshold = Double.NaN; String unit = "per plant"; int sample = 10; String notes = "";
    }

    interface OnNum { void set(double v); }

    /** Common name (scientific name) in the interface language; the stored name stays scientific. */
    private String label(Obs o) {
        String l = o.pestId == null ? null : Pickers.pestLabel(this, o.pestId);
        return l != null ? l : o.name;
    }

    private int step = 0;
    private Row farm, field, crop, variety;
    private String stage;
    private Double temp, rh, soil;
    private Float mapX, mapY;   // spot on the farm photo, 0..1
    private String envSource = "manual";
    private double damage = 0;
    private String notes = "";
    private int followDays = 7;
    private final List<Obs> obs = new ArrayList<>();
    private long started;
    private boolean allowed;

    /** System back walks the wizard back one step; leaving with unsaved observations asks first. */
    @Override
    public void onBackPressed() {
        if (step > 0) { step--; scrollToTopNext(); render(); return; }
        if (!obs.isEmpty() && !isFinishing()) {
            new androidx.appcompat.app.AlertDialog.Builder(this).setTitle(com.gpi.app.core.I18n.tr(this, "Discard this screening?"))
                    .setMessage(com.gpi.app.core.I18n.tr(this, "What you entered has not been saved."))
                    .setPositiveButton(com.gpi.app.core.I18n.tr(this, "Discard"), (d, w) -> finish())
                    .setNegativeButton(com.gpi.app.core.I18n.tr(this, "Keep editing"), null).show();
            return;
        }
        super.onBackPressed();
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Pest Screening", NAV_NONE);
        addAction("🕘", "History", v -> open(ScreeningHistoryActivity.class));
        started = System.currentTimeMillis();
        Intent in = getIntent();
        // started from a field on the farm map: farm, field and its crop are known
        if (in.hasExtra("field_id")) {
            field = Db.get(this).row("SELECT * FROM field_locations WHERE id=?", in.getLongExtra("field_id", 0));
            if (field != null && field.has("parent_id")) farm = com.gpi.app.core.Locations.farmOf(Db.get(this), field);
            if (field != null && field.has("crop_id")) crop = Db.get(this).row("SELECT * FROM crops WHERE id=?", field.l("crop_id"));
        }
        // crop and variety found on the Detect screen (chosen, recognised from the photo, license or last time)
        if (in.hasExtra("crop_id")) crop = Db.get(this).row("SELECT * FROM crops WHERE id=?", in.getLongExtra("crop_id", 0));
        if (crop != null && in.hasExtra("variety_id"))
            variety = Db.get(this).row("SELECT * FROM varieties WHERE id=? AND crop_id=?", in.getLongExtra("variety_id", 0), crop.l("id"));
        if (in.hasExtra("image_path")) {
            Obs o = new Obs();
            o.image = in.getStringExtra("image_path");
            o.inferenceId = in.getLongExtra("inference_id", 0);
            if (in.hasExtra("pest_id")) {
                o.pestId = in.getLongExtra("pest_id", 0);
                o.name = Db.get(this).str("SELECT scientific_name FROM pests WHERE id=?", o.pestId);
            }
            if (in.hasExtra("confidence")) { o.conf = in.getFloatExtra("confidence", 0); o.method = "ai"; }
            obs.add(o);
        }
        // only one farm: nothing to choose
        if (farm == null) {
            List<Row> farms = Db.get(this).rows("SELECT * FROM field_locations WHERE parent_id IS NULL");
            if (farms.size() == 1) farm = farms.get(0);
        }
        render();
    }

    private void render() {
        LinearLayout body = scrollBody();
        allowed = requireModule(LicenseManager.M_SCREENING, body);
        if (!allowed) return;
        body.addView(stepper());
        switch (step) {
            case 0: stepField(body); break;
            case 1: stepObserve(body); break;
            case 2: stepRecord(body); break;
            default: stepAssess(body);
        }
    }

    private LinearLayout stepper() {
        LinearLayout r = Ui.h(this);
        r.setBackground(Ui.round(Ui.SURFACE, dp(14)));
        r.setPadding(dp(4), dp(10), dp(4), dp(10));
        String[] names = {"Field", "Observe", "Record", "Assess"};
        for (int i = 0; i < 4; i++) {
            LinearLayout c = Ui.v(this);
            c.setGravity(Gravity.CENTER);
            TextView n = Ui.text(this, String.valueOf(i + 1), 15, i <= step ? Ui.WHITE : Ui.MUTED, true);
            n.setGravity(Gravity.CENTER);
            n.setBackground(i <= step ? Ui.round(Ui.GREEN, dp(16)) : Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1.5f), dp(16)));
            c.addView(n, Ui.lp(dp(32), dp(32)));
            TextView l = Ui.text(this, names[i], 13, i == step ? Ui.GREEN : Ui.MUTED, i == step);
            l.setGravity(Gravity.CENTER);
            c.addView(l);
            r.addView(c, Ui.weight(1));
        }
        LinearLayout.LayoutParams p = Ui.match();
        p.setMargins(dp(4), dp(4), dp(4), dp(6));
        r.setLayoutParams(p);
        return r;
    }

    // ---------------- step 1: field ----------------
    private void stepField(LinearLayout body) {
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.selector(this, "🏡", "Farm / Location *", farm == null ? null : farm.s("name"), v -> Pickers.farm(this, r -> { farm = r; field = null; mapX = null; mapY = null; render(); }, this::render)));
        c.addView(Ui.divider(this));
        c.addView(Ui.selector(this, "🌱", "Field / Plot *", field == null ? null : field.s("name") + " (" + field.s("type") + ")", v -> {
            if (farm == null) { Ui.toast(this, "Select a farm first."); return; }
            Pickers.field(this, farm.l("id"), r -> {
                field = r;
                mapX = null; mapY = null;
                if (crop == null && r.has("crop_id")) crop = Db.get(this).row("SELECT * FROM crops WHERE id=?", r.l("crop_id"));
                render();
            }, this::render);
        }));
        c.addView(Ui.divider(this));
        c.addView(Ui.selector(this, crop == null ? "🌾" : crop.s("emoji"), "Crop *", crop == null ? null : crop.s("name"), v -> Pickers.crop(this, r -> { crop = r; variety = null; stage = null; render(); })));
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
        c.addView(Ui.selector(this, "🌸", "Growth stage *", stage, v -> {
            if (crop == null) { Ui.toast(this, "Select a crop first."); return; }
            Pickers.stage(this, crop.l("id"), r -> { stage = r.s("name"); render(); });
        }));

        // where in the field: a spot on the farm photo (local GIS, DEC-58), never a GPS fix
        LinearLayout g = Ui.card(this, body);
        g.addView(Ui.text(this, "📍 Location on the farm map", 15, Ui.TEXT, true));
        boolean photo = farm != null && MapActivity.farmPhoto(this, farm.l("id")) != null;
        boolean drawn = field != null && MapActivity.boundary(field.s("boundary_json")) != null;
        g.addView(Ui.muted(this, mapX != null ? "Marked on the farm map. It appears there as a dot in the colour of the risk level."
                : !photo ? "Optional. Add a bird's-eye photo of the farm in Farm Map to mark where you scout. No GPS or internet is used."
                : drawn ? "Optional. The field outline on the farm map is used; tap below to mark the exact spot."
                : "Optional. Tap below to mark the spot on the farm photo; this field is not drawn on the map yet."));
        g.addView(Ui.button(this, mapX == null ? "🗺  Mark on the farm map" : "🗺  Move the mark", false, v -> {
            if (farm == null) { Ui.toast(this, "Choose the farm."); return; }
            MapActivity.pickPoint(this, farm, field, mapX, mapY, (x, y) -> { mapX = x; mapY = y; render(); });
        }));

        body.addView(Ui.button(this, "Next: Observe pests  →", true, v -> {
            String missing = farm == null ? "Choose the farm." : field == null ? "Choose the field." : crop == null ? "Choose the crop." : stage == null ? "Choose the growth stage." : null;
            if (missing != null) { Ui.toast(this, missing); return; }
            step = 1; scrollToTopNext(); render();
        }));
    }

    // ---------------- step 2: observe ----------------
    private void stepObserve(LinearLayout body) {
        LinearLayout row = Ui.h(this);
        String[][] acts = {{"📷", "Take photo"}, {"🖼️", "From gallery"}, {"📝", "Add observation"}};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            LinearLayout t = Ui.v(this);
            t.setGravity(Gravity.CENTER);
            t.setBackground(Ui.round(Ui.SURFACE, dp(14)));
            t.setPadding(0, dp(14), 0, dp(14));
            TextView e = Ui.text(this, acts[i][0], 26, Ui.GREEN, false);   // the same green line icons as elsewhere
            e.setGravity(Gravity.CENTER);
            t.addView(e);
            TextView n = Ui.text(this, acts[i][1], 13, Ui.TEXT, true);
            n.setGravity(Gravity.CENTER);
            t.addView(n);
            t.setOnClickListener(v -> {
                if (k == 0) Photo.camera(this);
                else if (k == 1) Photo.gallery(this);
                else addObservation(null);
            });
            LinearLayout.LayoutParams p = Ui.weight(1);
            p.setMargins(dp(4), dp(4), dp(4), dp(4));
            row.addView(t, p);
        }
        body.addView(row);

        LinearLayout list = Ui.card(this, body);
        list.addView(Ui.text(this, "Observations (" + obs.size() + ")", 16, Ui.TEXT, true));
        if (obs.isEmpty()) list.addView(Ui.muted(this, "No pests recorded yet. If none are found, continue: a clean result is also a valid screening."));
        for (int i = 0; i < obs.size(); i++) {
            final Obs o = obs.get(i);
            list.addView(Ui.divider(this));
            LinearLayout r = Ui.h(this);
            if (o.image != null) {
                ImageView iv = new ImageView(this);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                iv.setImageBitmap(ImageTools.load(o.image, 160));
                r.addView(iv, Ui.lp(dp(56), dp(56)));
            }
            LinearLayout m = Ui.v(this);
            m.setPadding(dp(10), 0, 0, 0);
            m.addView(Ui.italic(this, o.name == null ? "Unidentified (tap to choose)" : label(o), 15, Ui.TEXT, true));
            m.addView(Ui.muted(this, o.method.equals("ai") && o.conf != null ? String.format(Locale.US, "AI %.1f%%", o.conf * 100) : "Manual"));
            r.addView(m, Ui.weight(1));
            TextView del = Ui.text(this, "✕", 18, Ui.RED, true);
            del.setPadding(dp(10), dp(6), dp(10), dp(6));
            del.setOnClickListener(v -> { obs.remove(o); render(); });
            r.addView(del);
            r.setOnClickListener(v -> Pickers.pest(this, crop.l("id"), p -> { o.pestId = p.l("id"); o.name = p.s("scientific_name"); o.method = "manual"; o.conf = null; render(); }));
            list.addView(r);
        }
        list.addView(Ui.button(this, "🤖 Identify with AI screen", false, v -> open(IdentifyActivity.class)));

        LinearLayout env = Ui.card(this, body);
        env.addView(Ui.text(this, "🌡️ Environmental observations", 16, Ui.TEXT, true));
        env.addView(Ui.muted(this, envSource.startsWith("sensor")
                ? "From the sensor reading of " + envSource.substring("sensor reading ".length()) + ". You can change the values."
                : "Optional. Type what you measured, or use the latest sensor reading."));
        EditText t = numField(env, "Temperature (°C)", "e.g. 24.5", true, temp, v -> { temp = v; envSource = "manual"; });
        EditText h = numField(env, "Relative humidity (%)", "e.g. 75", false, rh, v -> { rh = v; envSource = "manual"; });
        EditText s = numField(env, "Soil moisture (relative %)", "e.g. 40", false, soil, v -> { soil = v; envSource = "manual"; });
        env.addView(Ui.button(this, "📡 Use latest sensor reading", false, v -> {
            Row last = GatewayLink.latest(this, field != null ? gatewayForField() : -1, -1);
            if (last == null) { Ui.toast(this, "No sensor readings stored."); return; }
            temp = nan(last.d("temp_c")); rh = nan(last.d("rh")); soil = nan(last.d("soil_pct"));
            envSource = "sensor reading " + Ui.time(last.l("ts") * 1000);
            render();
        }));

        body.addView(Ui.buttonRow(this,
                Ui.button(this, "←  Back", false, v -> { step = 0; scrollToTopNext(); render(); }),
                Ui.button(this, "Next: Record  →", true, v -> { step = 2; scrollToTopNext(); render(); })));
    }

    private long gatewayForField() {
        return Db.get(this).num("SELECT id FROM sensor_gateways WHERE field_id=? LIMIT 1", field.l("id"));
    }

    private static Double nan(double d) { return Double.isNaN(d) ? null : d; }

    private void addObservation(String image) {
        Pickers.pest(this, crop == null ? null : crop.l("id"), p -> {
            Obs o = new Obs();
            o.pestId = p.l("id");
            o.name = p.s("scientific_name");
            o.image = image;
            obs.add(o);
            render();
        });
    }

    private EditText numField(LinearLayout parent, String label, String hint, boolean negative, Double value, OnNum set) {
        parent.addView(Ui.text(this, label, 13, Ui.MUTED, true));
        EditText e = Ui.numberEdit(this, hint);
        if (value != null && !Double.isNaN(value)) e.setText(Ui.fmt(value, 1));
        e.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) {
                double v;
                try { v = Double.parseDouble(s.toString().trim()); } catch (Exception ex) { v = Double.NaN; }
                // values are finite; counts, samples and thresholds are also non-negative (a temperature may be below 0)
                set.set(Double.isInfinite(v) || (v < 0 && !negative) ? Double.NaN : v);
            }
        });
        parent.addView(e);
        return e;
    }

    // ---------------- step 3: record ----------------
    private void stepRecord(LinearLayout body) {
        if (obs.isEmpty()) {
            Ui.card(this, body).addView(Ui.muted(this, "No pests observed. Record overall damage below, or go back to add observations."));
        }
        for (final Obs o : obs) {
            LinearLayout c = Ui.card(this, body);
            c.addView(Ui.italic(this, o.name == null ? "Unidentified pest" : label(o), 17, Ui.TEXT, true));
            numField(c, "Average count per sampling unit", "e.g. 3", false, o.count, v -> o.count = v);
            TextView unit = Ui.chip(this, "Unit: " + o.unit + " ▾", Ui.SURFACE, Ui.TEXT);
            unit.setBackground(Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1), dp(14)));
            unit.setOnClickListener(v -> {
                String[] units = {"per plant", "per leaf", "per hill", "per trap", "per m²", "per 10 sweeps", "per fruit", "per kg (storage)", "per larva (silkworm)"};
                Ui.pick(this, "Sampling unit", units, i -> { o.unit = units[i]; unit.setText(com.gpi.app.core.I18n.tr(ScreeningActivity.this, "Unit: " + o.unit + " ▾")); });
            });
            c.addView(unit);
            numField(c, "Samples inspected", "e.g. 20", false, (double) o.sample, v -> o.sample = Double.isNaN(v) ? 0 : (int) v);
            numField(c, "Action threshold (regional guideline, same unit)", "Leave empty if unknown", false, o.threshold, v -> o.threshold = v);
            c.addView(Ui.muted(this, "Enter the threshold from your local extension service. Leave empty if unknown."));
        }
        LinearLayout d = Ui.card(this, body);
        d.addView(Ui.text(this, "Damage severity", 16, Ui.TEXT, true));
        final TextView dv = Ui.text(this, String.format(Locale.US, "%.0f%% · %s", damage, Assessment.damageWord(damage)), 15, Ui.GREEN, true);
        d.addView(dv);
        SeekBar sb = new SeekBar(this);
        sb.setMax(100);
        sb.setProgress((int) damage);
        sb.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean u) { damage = p; dv.setText(com.gpi.app.core.I18n.tr(ScreeningActivity.this, String.format(Locale.US, "%.0f%% · %s", damage, Assessment.damageWord(damage)))); }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        d.addView(sb);
        d.addView(Ui.muted(this, "Estimated share of plant tissue (or plants) visibly damaged."));
        d.addView(Ui.text(this, "Notes", 13, Ui.MUTED, true));
        EditText ne = Ui.edit(this, "Notes", android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        ne.setText(notes);
        ne.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            public void onTextChanged(CharSequence s, int a, int b, int c) {}
            public void afterTextChanged(Editable s) { notes = s.toString(); }
        });
        d.addView(ne);
        body.addView(Ui.buttonRow(this,
                Ui.button(this, "←  Back", false, v -> { step = 1; scrollToTopNext(); render(); }),
                Ui.button(this, "Next: Assess  →", true, v -> { step = 3; scrollToTopNext(); render(); })));
    }

    // ---------------- step 4: assess ----------------
    private int level;
    private String risk, assessmentText, assessmentLead;

    private void compute() {
        int dl = Assessment.damageLevel(damage);
        int cl = 0;
        boolean anyThr = false;
        StringBuilder sb = new StringBuilder();
        for (Obs o : obs) {
            if (!Double.isNaN(o.threshold) && o.threshold > 0 && !Double.isNaN(o.count)) {
                anyThr = true;
                double ratio = o.count / o.threshold;
                cl = Math.max(cl, Assessment.countLevel(ratio));
                if (ratio >= 1) sb.append("Action threshold reached for ").append(label(o)).append(String.format(Locale.US, " (%.1f %s vs %.1f). ", o.count, o.unit, o.threshold));
            }
        }
        level = Assessment.combine(dl, cl, !obs.isEmpty());
        risk = Assessment.risk(level);
        if (sb.length() > 0) sb.append("Consider control options under IPM (non-chemical first; registered products only). ");
        else if (!obs.isEmpty()) sb.append("Below action thresholds or no thresholds entered: continue monitoring. ");
        else sb.append("No pests observed. ");
        if (!anyThr && !obs.isEmpty()) sb.append("Assessment is based on damage only because no action thresholds were entered. ");
        assessmentLead = sb.toString();                       // shown under the damage row, which already says it
        sb.append("Damage: ").append(Assessment.damageWord(damage).toLowerCase(Locale.US)).append(String.format(Locale.US, " (%.0f%%).", damage));
        assessmentText = sb.toString();
    }

    private void stepAssess(LinearLayout body) {
        compute();
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.text(this, "Assessment", 17, Ui.TEXT, true));
        LinearLayout r1 = Ui.h(this);
        r1.addView(Ui.text(this, "Infestation level", 14, Ui.GREEN, true), Ui.weight(1));
        int[] lc = Ui.levelColors(risk);
        r1.addView(Ui.chip(this, Assessment.levelWord(level), lc[0], lc[1]));
        c.addView(r1);
        LinearLayout r2 = Ui.h(this);
        r2.addView(Ui.text(this, "Risk assessment", 14, Ui.GREEN, true), Ui.weight(1));
        r2.addView(Ui.levelChip(this, risk));
        c.addView(r2);
        c.addView(Ui.kv(this, "Damage severity", String.format(Locale.US, "%.0f%% (%s)", damage, Assessment.damageWord(damage))));
        if (!assessmentLead.trim().isEmpty()) c.addView(Ui.body(this, assessmentLead));

        LinearLayout s = Ui.card(this, body);
        s.addView(Ui.text(this, "Screening record", 16, Ui.TEXT, true));
        s.addView(Ui.kv(this, "Date & time", Ui.time(started)));
        s.addView(Ui.kv(this, "Location", farm.s("name") + " / " + field.s("name") + (mapX != null ? " · " + com.gpi.app.core.I18n.tr(this, "marked on the farm map") : "")));
        s.addView(Ui.kv(this, "Crop & variety", crop.s("name") + " / " + (variety == null ? "not specified" : variety.s("name"))));
        s.addView(Ui.kv(this, "Growth stage", stage));
        s.addView(Ui.kv(this, "Pests", obs.size() + " observed"));
        s.addView(Ui.kv(this, "Environment", ScreeningDetailActivity.env(this, temp, rh, soil, null)));
        TextView fu = Ui.chip(this, "Follow-up in " + followDays + " days ▾", Ui.SURFACE, Ui.TEXT);
        fu.setBackground(Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1), dp(14)));
        fu.setOnClickListener(v -> {
            int[] days = {3, 7, 14, 21};
            Ui.pick(this, "Schedule follow-up", new String[]{"3 days", "7 days", "14 days", "21 days"}, i -> { followDays = days[i]; fu.setText(com.gpi.app.core.I18n.tr(ScreeningActivity.this, "Follow-up in " + followDays + " days ▾")); });
        });
        s.addView(fu);
        body.addView(Ui.buttonRow(this,
                Ui.button(this, "←  Back", false, v -> { step = 2; scrollToTopNext(); render(); }),
                Ui.button(this, "💾  Save record", true, v -> save())));
    }

    private static Double valid(Double d) { return d == null || Double.isNaN(d) ? null : d; }

    private void save() {
        compute();
        Db db = Db.get(this);
        long id;
        db.w().beginTransaction();
        try {
            ContentValues v = new ContentValues();
            v.put("uuid", UUID.randomUUID().toString());
            v.put("field_id", field.l("id"));
            if (mapX != null) { v.put("map_x", Math.round(mapX * 10000) / 10000.0); v.put("map_y", Math.round(mapY * 10000) / 10000.0); }
            v.put("crop_id", crop.l("id"));
            if (variety != null) v.put("variety_id", variety.l("id"));
            v.put("stage", stage);
            v.put("started_at", started);
            v.put("completed_at", System.currentTimeMillis());
            if (valid(temp) != null) v.put("temp_c", temp);
            if (valid(rh) != null) v.put("rh", rh);
            if (valid(soil) != null) v.put("soil_pct", soil);
            v.put("env_source", envSource);
            v.put("damage_percent", damage);
            v.put("infestation_level", level);
            v.put("risk_level", risk);
            v.put("assessment", assessmentText);
            v.put("followup_date", System.currentTimeMillis() + followDays * 86400000L);
            v.put("notes", notes);
            v.put("recorded_by", Prefs.user(this));
            id = db.insert("screening_records", v);
            for (Obs o : obs) {
                ContentValues ov = new ContentValues();
                ov.put("screening_id", id);
                if (o.pestId != null) ov.put("pest_id", o.pestId);
                ov.put("pest_name", o.name);
                ov.put("method", o.method);
                if (o.conf != null) ov.put("confidence", o.conf);
                ov.put("image_path", o.image);
                if (o.inferenceId != null && o.inferenceId > 0) {
                    ov.put("inference_id", o.inferenceId);
                    db.exec("UPDATE ai_inference_history SET screening_id=? WHERE id=?", id, o.inferenceId);
                }
                db.insert("screening_observations", ov);
                if (o.pestId != null && !Double.isNaN(o.count)) {
                    ContentValues cv = new ContentValues();
                    cv.put("screening_id", id);
                    cv.put("pest_id", o.pestId);
                    cv.put("count", o.count);
                    cv.put("unit", o.unit);
                    cv.put("sample_size", o.sample);
                    if (!Double.isNaN(o.threshold) && o.threshold > 0) {   // same rule as compute(): 0 = no threshold
                        cv.put("threshold", o.threshold);
                        cv.put("above_threshold", o.count >= o.threshold ? 1 : 0);
                    }
                    db.insert("pest_counts", cv);
                }
            }
            if ("High".equals(risk) || "Critical".equals(risk))
                db.alert(risk, "Screening", "Screening: " + risk + " risk in " + field.s("name"), assessmentText);
            db.audit("screening.save", "#" + id + " " + field.s("name") + " " + risk);
            db.queue("screening_records", id, "insert");
            db.w().setTransactionSuccessful();
        } finally { db.w().endTransaction(); }
        Ui.toast(this, "Screening saved.");
        Intent in = new Intent(this, ScreeningDetailActivity.class);
        in.putExtra("id", id);
        startActivity(in);
        finish();
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        String p = Photo.result(this, req, res, data);
        if (p == null) return;
        Ui.pick(this, "Photo added: what did you find?", new String[]{"Choose pest from list", "Unidentified"}, i -> {
            if (i == 0) addObservation(p);
            else { Obs o = new Obs(); o.image = p; obs.add(o); render(); }
        });
    }
}
