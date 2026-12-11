package com.gpi.app;

import android.app.DatePickerDialog;
import android.content.ContentValues;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Geo;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Treatment management (PDW-IMS module 12): plan → apply → evaluate. Chemical treatments must use products
 * registered for the crop and target in the user's country and follow the label (PHI, dose, re-entry).
 * Efficacy = reduction of the infestation level between the pre- and post-treatment assessments.
 */
public class TreatmentsActivity extends BaseActivity {
    static final String[] TYPES = {"Biological", "Chemical", "Cultural", "Physical", "Mechanical"};
    private static final String[] TABS = {"Planned", "Applied", "Evaluated", "All"};
    private int tab = 0;
    private long id;
    private final ContentValues draft = new ContentValues();

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        id = getIntent().getLongExtra("id", 0);
        boolean create = getIntent().getBooleanExtra("new", false);
        setupShell(id > 0 ? "Treatment #" + id : create ? "New treatment" : "Treatments", NAV_NONE);
        if (create) {
            draft.put("planned_date", System.currentTimeMillis());
            draft.put("method_type", "Biological");
            if (getIntent().hasExtra("pest_id")) draft.put("pest_id", getIntent().getLongExtra("pest_id", 0));
            if (getIntent().hasExtra("crop_id")) draft.put("crop_id", getIntent().getLongExtra("crop_id", 0));
            if (getIntent().hasExtra("variety_id")) draft.put("variety_id", getIntent().getLongExtra("variety_id", 0));
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (id > 0) renderOne(); else if (getIntent().getBooleanExtra("new", false)) renderForm(); else renderList();
    }

    // ------------------------------------------------------------------ list

    private void renderList() {
        LinearLayout body = scrollBody();
        Db db = Db.get(this);
        LinearLayout hero = Ui.v(this);
        hero.setBackground(Ui.gradient(Ui.GREEN_DARK, Ui.GREEN, android.graphics.drawable.GradientDrawable.Orientation.TL_BR, dp(22)));
        hero.setPadding(dp(18), dp(16), dp(18), dp(16));
        hero.addView(Ui.text(this, "🧴  Treatment management", 19, Ui.WHITE, true));
        hero.addView(Ui.text(this, "Plan, record and evaluate every intervention. Prefer biological and cultural options; use only registered products and follow the label.", 13.5f, 0xFFD9F2E6, false));
        LinearLayout st = Ui.h(this);
        st.setPadding(0, dp(10), 0, 0);
        stat(st, String.valueOf(db.num("SELECT COUNT(*) FROM treatments WHERE status='planned'")), "Planned");
        stat(st, String.valueOf(db.num("SELECT COUNT(*) FROM treatments WHERE status='applied'")), "Applied");
        stat(st, String.valueOf(db.num("SELECT COUNT(*) FROM treatments WHERE status='evaluated'")), "Evaluated");
        String eff = db.str("SELECT ROUND(AVG(efficacy)) FROM treatments WHERE efficacy IS NOT NULL");
        stat(st, eff == null ? "—" : eff + "%", "Mean efficacy");
        hero.addView(st);
        LinearLayout.LayoutParams hp = Ui.match();
        hp.setMargins(dp(4), dp(6), dp(4), dp(6));
        body.addView(hero, hp);
        body.addView(Ui.button(this, "➕  New treatment plan", true, v -> { Intent in = new Intent(this, TreatmentsActivity.class); in.putExtra("new", true); startActivity(in); }));
        body.addView(Ui.tabs(this, TABS, tab, i -> { tab = i; renderList(); }));
        String where = tab == 3 ? "" : "WHERE t.status='" + new String[]{"planned", "applied", "evaluated"}[tab] + "' ";
        List<Row> rows = db.rows("SELECT t.*, c.name crop, p.scientific_name pest FROM treatments t LEFT JOIN crops c ON c.id=t.crop_id LEFT JOIN pests p ON p.id=t.pest_id " + where + "ORDER BY COALESCE(t.applied_date, t.planned_date) DESC LIMIT 200");
        LinearLayout c = Ui.card(this, body);
        if (rows.isEmpty()) { c.addView(Ui.muted(this, "No treatments here. Plan one from a Control recommendation or with the button above.")); return; }
        boolean first = true;
        for (Row r : rows) {
            if (!first) c.addView(Ui.divider(this));
            first = false;
            String title = (r.has("product") ? r.s("product") : r.s("method_type")) + (r.has("pest") ? " → " + r.s("pest") : "");
            String sub = r.s("method_type") + (r.has("crop") ? " · " + r.s("crop") : "") + " · " + Ui.date(r.l(r.has("applied_date") ? "applied_date" : "planned_date"));
            LinearLayout row = Ui.row(this, emoji(r.s("method_type")), title, sub, null, v -> {
                Intent in = new Intent(this, TreatmentsActivity.class);
                in.putExtra("id", r.l("id"));
                startActivity(in);
            });
            row.addView(statusChip(r));
            c.addView(row);
        }
    }

    private TextView statusChip(Row r) {
        switch (r.s("status")) {
            case "applied": return Ui.chip(this, "Applied", Ui.BLUE_LIGHT, Ui.BLUE);
            case "evaluated": {
                if (!r.has("efficacy")) return Ui.chip(this, "Evaluated", Ui.GREY_LIGHT, Ui.MUTED);
                double e = r.d("efficacy");
                int[] col = e >= 70 ? new int[]{Ui.GREEN_LIGHT, Ui.GREEN_DARK} : e >= 40 ? new int[]{Ui.AMBER_LIGHT, Ui.AMBER} : new int[]{Ui.RED_LIGHT, Ui.RED};
                return Ui.chip(this, Ui.fmt(e, 0) + "% efficacy", col[0], col[1]);
            }
            default: return Ui.chip(this, "Planned", Ui.AMBER_LIGHT, Ui.AMBER);
        }
    }

    static String emoji(String type) {
        switch (type == null ? "" : type) {
            case "Biological": return "🐞";
            case "Chemical": return "🧪";
            case "Cultural": return "🌾";
            case "Physical": return "🪤";
            case "Mechanical": return "✂️";
            default: return "🧴";
        }
    }

    private void stat(LinearLayout row, String v, String label) {
        LinearLayout c = Ui.v(this);
        c.addView(Ui.text(this, v, 20, Ui.WHITE, true));
        c.addView(Ui.text(this, label, 11.5f, 0xFFBFE6D3, false));
        row.addView(c, Ui.weight(1));
    }

    // ------------------------------------------------------------------ new plan

    private void renderForm() {
        LinearLayout body = scrollBody();
        Db db = Db.get(this);
        String cropName = draft.containsKey("crop_id") ? db.str("SELECT name FROM crops WHERE id=?", draft.getAsLong("crop_id")) : null;
        String pestName = draft.containsKey("pest_id") ? db.str("SELECT scientific_name FROM pests WHERE id=?", draft.getAsLong("pest_id")) : null;
        LinearLayout c = Ui.card(this, body);
        c.addView(Ui.text(this, "Target", 16, Ui.TEXT, true));
        c.addView(Ui.selector(this, "🌱", "Crop", cropName, v -> Pickers.crop(this, r -> { draft.put("crop_id", r.l("id")); renderForm(); })));
        c.addView(Ui.selector(this, "🎯", "Pest, disease or weed", pestName, v -> Pickers.pest(this, draft.getAsLong("crop_id"), r -> { draft.put("pest_id", r.l("id")); renderForm(); })));
        if (draft.containsKey("pest_id")) {
            List<Row> recs = db.rows("SELECT method_type, description FROM control_methods WHERE pest_id=? ORDER BY CASE method_type WHEN 'IPM' THEN 0 WHEN 'Biological' THEN 1 WHEN 'Cultural' THEN 2 WHEN 'Physical' THEN 3 WHEN 'Mechanical' THEN 4 ELSE 5 END", draft.getAsLong("pest_id"));
            if (!recs.isEmpty()) c.addView(Ui.button(this, "📖  Use a recommendation from the database", false, v -> {
                String[] items = new String[recs.size()];
                for (int i = 0; i < items.length; i++) items[i] = recs.get(i).s("method_type") + ": " + clip(recs.get(i).s("description"), 120);
                Ui.pick(this, "Recommendations", items, i -> {
                    String t = recs.get(i).s("method_type");
                    draft.put("method_type", "IPM".equals(t) ? "Cultural" : t);
                    draft.put("notes", recs.get(i).s("description"));
                    renderForm();
                });
            }));
        }

        LinearLayout m = Ui.card(this, body);
        m.addView(Ui.text(this, "Method", 16, Ui.TEXT, true));
        int sel = java.util.Arrays.asList(TYPES).indexOf(draft.getAsString("method_type"));
        String[] labels = new String[TYPES.length];
        for (int i = 0; i < TYPES.length; i++) labels[i] = emoji(TYPES[i]) + " " + TYPES[i];
        m.addView(Ui.tabs(this, labels, Math.max(sel, 0), i -> { keep(m); draft.put("method_type", TYPES[i]); renderForm(); }));
        boolean chem = "Chemical".equals(draft.getAsString("method_type"));
        if (chem) m.addView(Ui.banner(this, "warn", "Use only a product registered for this crop and target in your country (national pesticide registration) and follow its label: dose, interval, PHI and protective equipment. Rotate IRAC/FRAC/HRAC groups."));
        m.addView(field("product", chem ? "Product (trade name)" : "Agent / action (e.g. Trichogramma release, pruning)", InputType.TYPE_CLASS_TEXT));
        if (chem || "Biological".equals(draft.getAsString("method_type"))) {
            m.addView(field("active_ingredient", chem ? "Active ingredient" : "Organism / strain", InputType.TYPE_CLASS_TEXT));
            if (chem) {
                m.addView(field("moa_group", "Mode-of-action group (IRAC / FRAC / HRAC)", InputType.TYPE_CLASS_TEXT));
                m.addView(field("registration_no", "Registration number (from the label)", InputType.TYPE_CLASS_TEXT));
                m.addView(field("phi_days", "Pre-harvest interval (days)", InputType.TYPE_CLASS_NUMBER));
            }
        }
        m.addView(field("dose", "Dose / rate (as on the label)", InputType.TYPE_CLASS_TEXT));
        m.addView(field("area_ha", "Area (ha)", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL));
        m.addView(field("operator", "Operator", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS));
        m.addView(field("notes", "Notes", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE));
        m.addView(Ui.selector(this, "📅", "Planned date", Ui.date(draft.getAsLong("planned_date")), v -> pickDate(d -> { keep(m); draft.put("planned_date", d); renderForm(); })));

        LinearLayout p = Ui.card(this, body);
        p.addView(Ui.text(this, "Infestation before treatment", 16, Ui.TEXT, true));
        p.addView(Ui.muted(this, "Needed to evaluate efficacy later. Use a count, % damage or % cover, and the same unit after treatment."));
        p.addView(field("pre_level", "Pre-treatment level", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL));
        p.addView(field("level_unit", "Unit (e.g. insects/trap, % leaf area, larvae/plant)", InputType.TYPE_CLASS_TEXT));
        Row last = lastMeasurement();
        if (last != null) p.addView(Ui.button(this, "Use last measurement: " + Ui.fmt(last.d("value"), 1) + " " + last.s("unit"), false, v -> {
            keep(m); keep(p); draft.put("pre_level", last.d("value")); draft.put("level_unit", last.s("unit")); renderForm();
        }));

        body.addView(Ui.button(this, "💾  Save plan", true, v -> {
            keep(m); keep(p);
            if (!draft.containsKey("pest_id")) { Ui.toast(this, "Choose the target organism."); return; }
            draft.put("created_at", System.currentTimeMillis());
            draft.put("status", "planned");
            long nid = Db.get(this).insert("treatments", draft);
            Db.get(this).audit("treatment.plan", "#" + nid);
            Intent in = new Intent(this, TreatmentsActivity.class);
            in.putExtra("id", nid);
            startActivity(in);
            finish();
        }));
    }

    private Row lastMeasurement() {
        if (!draft.containsKey("pest_id") && !draft.containsKey("crop_id")) return null;
        return Db.get(this).row("SELECT value, unit FROM field_measurements WHERE (pest_id=? OR crop_id=?) ORDER BY created_at DESC LIMIT 1",
                draft.containsKey("pest_id") ? draft.getAsLong("pest_id") : -1, draft.containsKey("crop_id") ? draft.getAsLong("crop_id") : -1);
    }

    private EditText field(String key, String hint, int type) {
        EditText e = Ui.edit(this, hint, type);
        e.setTag(key);
        if (draft.containsKey(key) && draft.get(key) != null) e.setText(String.valueOf(draft.get(key)));
        return e;
    }

    /** Copies the edit fields of a card into the draft. */
    private void keep(LinearLayout box) {
        for (int i = 0; i < box.getChildCount(); i++) {
            if (!(box.getChildAt(i) instanceof EditText)) continue;
            EditText e = (EditText) box.getChildAt(i);
            String k = (String) e.getTag(), v = e.getText().toString().trim();
            if (k == null) continue;
            if (v.isEmpty()) { draft.remove(k); continue; }
            if (k.equals("area_ha") || k.equals("pre_level")) { try { draft.put(k, Double.parseDouble(v)); } catch (Exception x) { draft.remove(k); } }
            else if (k.equals("phi_days")) { try { draft.put(k, Integer.parseInt(v)); } catch (Exception x) { draft.remove(k); } }
            else draft.put(k, v);
        }
    }

    interface OnDate { void date(long ms); }

    private void pickDate(OnDate cb) {
        Calendar c = Calendar.getInstance();
        new DatePickerDialog(this, (dp, y, mo, d) -> { Calendar s = Calendar.getInstance(); s.set(y, mo, d, 9, 0); cb.date(s.getTimeInMillis()); },
                c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private static String clip(String s, int n) { return s.length() > n ? s.substring(0, n) + "…" : s; }

    // ------------------------------------------------------------------ one treatment

    private void renderOne() {
        LinearLayout body = scrollBody();
        Db db = Db.get(this);
        Row r = db.row("SELECT t.*, c.name crop, v.name variety, p.scientific_name pest, p.action_threshold FROM treatments t LEFT JOIN crops c ON c.id=t.crop_id LEFT JOIN varieties v ON v.id=t.variety_id LEFT JOIN pests p ON p.id=t.pest_id WHERE t.id=?", id);
        if (r == null) { body.addView(Ui.banner(this, "danger", "Treatment not found.")); return; }
        LinearLayout c = Ui.card(this, body);
        LinearLayout h = Ui.h(this);
        h.addView(Ui.badge(this, emoji(r.s("method_type")), Ui.GREEN_LIGHT, 52));
        LinearLayout t = Ui.v(this);
        t.setPadding(dp(12), 0, 0, 0);
        t.addView(Ui.text(this, r.has("product") ? r.s("product") : r.s("method_type") + " treatment", 18, Ui.TEXT, true));
        t.addView(Ui.italic(this, r.s("pest"), 14, Ui.MUTED, false));
        h.addView(t, Ui.weight(1));
        h.addView(statusChip(r));
        c.addView(h);
        c.addView(Ui.divider(this));
        c.addView(Ui.kv(this, "Method", r.s("method_type")));
        c.addView(Ui.kv(this, "Crop", r.s("crop") + (r.has("variety") ? " · " + r.s("variety") : "")));
        c.addView(Ui.kv(this, "Active ingredient", r.s("active_ingredient")));
        if (r.has("moa_group")) c.addView(Ui.kv(this, "MoA group", r.s("moa_group")));
        if (r.has("registration_no")) c.addView(Ui.kv(this, "Registration", r.s("registration_no")));
        c.addView(Ui.kv(this, "Dose", r.s("dose")));
        c.addView(Ui.kv(this, "Area", r.has("area_ha") ? Ui.fmt(r.d("area_ha"), 2) + " ha" : ""));
        c.addView(Ui.kv(this, "Planned", Ui.date(r.l("planned_date"))));
        c.addView(Ui.kv(this, "Applied", Ui.time(r.l("applied_date")) + (r.has("lat") ? " · 📍 " + Ui.fmt(r.d("lat"), 5) + ", " + Ui.fmt(r.d("lon"), 5) : "")));
        if (r.has("phi_days") && r.l("applied_date") > 0)
            c.addView(Ui.banner(this, "warn", "Pre-harvest interval " + r.s("phi_days") + " days: earliest harvest " + Ui.date(r.l("applied_date") + r.l("phi_days") * 86400000L) + "."));
        c.addView(Ui.kv(this, "Operator", r.s("operator")));
        c.addView(Ui.kv(this, "Notes", r.s("notes")));
        if (r.has("action_threshold")) c.addView(Ui.banner(this, "info", "🎯 Action threshold: " + r.s("action_threshold")));

        LinearLayout e = Ui.card(this, body);
        e.addView(Ui.text(this, "📉  Effectiveness", 16, Ui.TEXT, true));
        e.addView(Ui.kv(this, "Before", r.has("pre_level") ? Ui.fmt(r.d("pre_level"), 1) + " " + r.s("level_unit") : "not recorded"));
        e.addView(Ui.kv(this, "After", r.has("post_level") ? Ui.fmt(r.d("post_level"), 1) + " " + r.s("level_unit") : "—"));
        if (r.has("efficacy")) {
            TextView big = Ui.text(this, Ui.fmt(r.d("efficacy"), 0) + "%", 34, r.d("efficacy") >= 70 ? Ui.GREEN_DARK : r.d("efficacy") >= 40 ? Ui.AMBER : Ui.RED, true);
            big.setTypeface(Ui.BLACK);
            e.addView(big);
            e.addView(Ui.muted(this, "Reduction of the infestation level (pre − post) / pre, evaluated " + Ui.date(r.l("evaluated_date")) + ". Without an untreated check plot this includes natural changes; use Henderson–Tilton with a check plot for trials."));
        }

        String status = r.s("status");
        if ("planned".equals(status)) body.addView(Ui.button(this, "✅  Mark as applied now", true, v -> applyNow()));
        if (!"planned".equals(status)) body.addView(Ui.button(this, "📉  " + ("evaluated".equals(status) ? "Re-evaluate" : "Evaluate effectiveness"), true, v -> evaluate(r)));
        body.addView(Ui.button(this, "🗑  Delete", false, v -> Ui.confirm(this, "Delete treatment", "Delete this record?", () -> {
            Db.get(this).exec("DELETE FROM treatments WHERE id=?", id);
            finish();
        })));
    }

    private void applyNow() {
        ContentValues v = new ContentValues();
        v.put("status", "applied");
        v.put("applied_date", System.currentTimeMillis());
        Runnable store = () -> {
            Db.get(this).w().update("treatments", v, "id=?", new String[]{String.valueOf(id)});
            Db.get(this).audit("treatment.apply", "#" + id);
            renderOne();
        };
        if (Geo.hasPermission(this)) Geo.fix(this, (loc, err) -> {
            if (loc != null) { v.put("lat", loc.getLatitude()); v.put("lon", loc.getLongitude()); }
            store.run();
        });
        else store.run();
    }

    /** Efficacy % = (pre − post) / pre × 100, limited to −100..100; null without a positive pre-treatment level. */
    static Double efficacy(double pre, double post) {
        if (Double.isNaN(pre) || Double.isInfinite(pre) || pre <= 0 || Double.isNaN(post)) return null;
        return Math.max(-100, Math.min(100, (pre - post) / pre * 100));
    }

    private void evaluate(Row r) {
        Ui.input(this, "Level after treatment", "Same unit as before" + (r.has("level_unit") ? " (" + r.s("level_unit") + ")" : ""), "",
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL, s -> {
            double post;
            try { post = Double.parseDouble(s); } catch (Exception x) { Ui.toast(this, "Enter a number."); return; }
            if (Double.isNaN(post) || Double.isInfinite(post) || post < 0) { Ui.toast(this, "Enter a number."); return; }
            ContentValues v = new ContentValues();
            v.put("post_level", post);
            v.put("status", "evaluated");
            v.put("evaluated_date", System.currentTimeMillis());
            Double eff = efficacy(r.d("pre_level"), post);
            if (eff != null) v.put("efficacy", eff);
            else {
                v.putNull("efficacy");           // never keep an efficacy from an earlier evaluation
                Ui.toast(this, "No pre-treatment level: efficacy cannot be calculated.");
            }
            Db.get(this).w().update("treatments", v, "id=?", new String[]{String.valueOf(id)});
            Db.get(this).audit("treatment.evaluate", String.format(Locale.US, "#%d post=%.1f", id, post));
            renderOne();
        });
    }
}
