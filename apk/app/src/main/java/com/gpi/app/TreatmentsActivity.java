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
import com.gpi.app.core.I18n;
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
        setupShell(id > 0 ? "Treatment" : create ? "New treatment" : "Treatments", NAV_NONE);
        if (create) {
            draft.put("planned_date", System.currentTimeMillis());
            draft.put("method_type", "Biological");
            if (getIntent().hasExtra("pest_id")) draft.put("pest_id", getIntent().getLongExtra("pest_id", 0));
            if (getIntent().hasExtra("crop_id")) draft.put("crop_id", getIntent().getLongExtra("crop_id", 0));
            if (getIntent().hasExtra("variety_id")) draft.put("variety_id", getIntent().getLongExtra("variety_id", 0));
        }
        initial = new ContentValues(draft);
    }

    private ContentValues initial;

    /** A new plan with something chosen or typed is not dropped by one Back press (or by Back meant to close the keyboard). */
    @Override
    public void onBackPressed() {
        if (getIntent().getBooleanExtra("new", false) && !isFinishing() && (!draft.equals(initial) || hasText(content))) {
            new androidx.appcompat.app.AlertDialog.Builder(this).setTitle(com.gpi.app.core.I18n.tr(this, "Discard this plan?"))
                    .setMessage(com.gpi.app.core.I18n.tr(this, "What you entered has not been saved."))
                    .setPositiveButton(com.gpi.app.core.I18n.tr(this, "Discard"), (d, w) -> finish())
                    .setNegativeButton(com.gpi.app.core.I18n.tr(this, "Keep editing"), null).show();
            return;
        }
        super.onBackPressed();
    }

    private static boolean hasText(android.view.View v) {
        if (v instanceof EditText) return ((EditText) v).getText().toString().trim().length() > 0;
        if (v instanceof android.view.ViewGroup)
            for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) if (hasText(((android.view.ViewGroup) v).getChildAt(i))) return true;
        return false;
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
            case "Biological": return "🍃";   // leaf: Physical (trap) already has a bug icon
            case "Chemical": return "🧪";
            case "Cultural": return "🌾";
            case "Physical": return "🪤";
            case "Mechanical": return "✂";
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
        String pestName = draft.containsKey("pest_id") ? Pickers.pestLabel(this, draft.getAsLong("pest_id")) : null;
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
        // all five methods visible at once (as scrolling tabs, Cultural, Physical and Mechanical sat off screen)
        String[][] tiles = new String[TYPES.length][];
        int[] colors = new int[TYPES.length];
        for (int i = 0; i < TYPES.length; i++) { tiles[i] = new String[]{emoji(TYPES[i]), TYPES[i], ""}; colors[i] = Ui.GREEN; }
        m.addView(Ui.tileGrid(this, tiles, colors, 3, Math.max(sel, 0), i -> { keep(m); draft.put("method_type", TYPES[i]); renderForm(); }));
        boolean chem = "Chemical".equals(draft.getAsString("method_type"));
        if (chem) m.addView(Ui.banner(this, "warn", "Use only a product registered for this crop and target in your country (national pesticide registration) and follow its label: dose, interval, PHI and protective equipment. Rotate IRAC/FRAC/HRAC groups."));
        m.addView(field("product", chem ? "Product (trade name)" : "Agent or action (e.g. pruning)", InputType.TYPE_CLASS_TEXT));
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
        p.addView(field("level_unit", "Unit (e.g. larvae/plant, % leaf area)", InputType.TYPE_CLASS_TEXT));
        p.addView(Ui.muted(this, "Optional: the same level on an untreated check plot. It corrects efficacy for natural changes (Henderson–Tilton)."));
        p.addView(field("check_pre", "Check plot level before (untreated)", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL));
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
            if (k.equals("area_ha") || k.equals("pre_level") || k.equals("check_pre")) { try { draft.put(k, Double.parseDouble(v)); } catch (Exception x) { draft.remove(k); } }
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
        if (r.has("pest_id")) t.addView(Ui.muted(this, Pickers.pestLabel(this, r.l("pest_id"))));
        h.addView(t, Ui.weight(1));
        h.addView(statusChip(r));
        c.addView(h);
        c.addView(Ui.divider(this));
        c.addView(Ui.kv(this, "Method", r.s("method_type")));
        c.addView(Ui.kv(this, "Crop", r.s("crop") + (r.has("variety") ? " · " + r.s("variety") : "")));
        // only what was filled in; a biological agent is an organism, not an active ingredient
        if (r.has("active_ingredient")) c.addView(Ui.kv(this, "Biological".equals(r.s("method_type")) ? "Organism / strain" : "Active ingredient", r.s("active_ingredient")));
        if (r.has("moa_group")) {
            c.addView(Ui.kv(this, "MoA group", r.s("moa_group")));
            resistanceNotes(c, r);
        }
        if (r.has("registration_no")) c.addView(Ui.kv(this, "Registration", r.s("registration_no")));
        if (r.has("dose")) c.addView(Ui.kv(this, "Dose", r.s("dose")));
        if (r.has("area_ha")) c.addView(Ui.kv(this, "Area", Ui.fmt(r.d("area_ha"), 2) + " ha"));
        c.addView(Ui.kv(this, "Planned", Ui.date(r.l("planned_date"))));
        c.addView(Ui.kv(this, "Applied", Ui.time(r.l("applied_date"))));
        if (r.has("phi_days") && r.l("applied_date") > 0)
            c.addView(Ui.banner(this, "warn", "Pre-harvest interval " + r.s("phi_days") + " days: earliest harvest " + Ui.date(r.l("applied_date") + r.l("phi_days") * 86400000L) + "."));
        if (r.has("operator")) c.addView(Ui.kv(this, "Operator", r.s("operator")));
        if (r.has("notes")) c.addView(Ui.kv(this, "Notes", r.s("notes")));
        if (r.has("action_threshold")) c.addView(Ui.banner(this, "info", "🎯 Action threshold: " + r.s("action_threshold")));

        LinearLayout e = Ui.card(this, body);
        e.addView(Ui.text(this, "📉  Effectiveness", 16, Ui.TEXT, true));
        e.addView(Ui.kv(this, "Before", r.has("pre_level") ? Ui.fmt(r.d("pre_level"), 1) + " " + r.s("level_unit") : "not recorded"));
        e.addView(Ui.kv(this, "After", r.has("post_level") ? Ui.fmt(r.d("post_level"), 1) + " " + r.s("level_unit") : "—"));
        if (r.has("check_pre") || r.has("check_post"))
            e.addView(Ui.kv(this, "Check plot", (r.has("check_pre") ? Ui.fmt(r.d("check_pre"), 1) : "—") + " → " + (r.has("check_post") ? Ui.fmt(r.d("check_post"), 1) : "—")));
        if (r.has("efficacy")) {
            TextView big = Ui.text(this, Ui.fmt(r.d("efficacy"), 0) + "%", 34, r.d("efficacy") >= 70 ? Ui.GREEN_DARK : r.d("efficacy") >= 40 ? Ui.AMBER : Ui.RED, true);
            big.setTypeface(Ui.BLACK);
            e.addView(big);
            e.addView(Ui.muted(this, methodText(r.s("efficacy_method")) + " Evaluated " + Ui.date(r.l("evaluated_date")) + "."));
        }

        String status = r.s("status");
        if ("planned".equals(status)) body.addView(Ui.button(this, "✅  Mark as applied now", true, v -> applyNow()));
        if (!"planned".equals(status)) body.addView(Ui.button(this, "📉  " + ("evaluated".equals(status) ? "Re-evaluate" : "Evaluate effectiveness"), true, v -> evaluate(r)));
        body.addView(Ui.dangerButton(this, "🗑  Delete", v -> Ui.confirm(this, "Delete treatment", "Delete this record?", () -> {
            Db.get(this).exec("DELETE FROM treatments WHERE id=?", id);
            finish();
        })));
    }

    private void applyNow() {
        final ContentValues v = new ContentValues();
        v.put("status", "applied");
        v.put("applied_date", System.currentTimeMillis());
        Runnable store = () -> {
            Db.get(this).w().update("treatments", v, "id=?", new String[]{String.valueOf(id)});
            Db.get(this).audit("treatment.apply", "#" + id);
            renderOne();
        };
        store.run();   // the treatment is tied to its field; no GPS is read (DEC-58)
    }

    static final String HENDERSON_TILTON = "henderson-tilton", ABBOTT = "abbott", UNCORRECTED = "uncorrected";

    /** Result of an efficacy calculation: percent (limited to −100..100) and the method used. */
    static final class Efficacy {
        final double percent;
        final String method;
        Efficacy(double percent, String method) { this.percent = Math.max(-100, Math.min(100, percent)); this.method = method; }
    }

    private static boolean ok(Double x) { return x != null && !Double.isNaN(x) && !Double.isInfinite(x) && x >= 0; }

    /**
     * Efficacy from treated-plot levels before (tb) and after (ta) and, when recorded, an untreated check plot before (cb)
     * and after (ca). Null arguments mean "not recorded".
     * <ul>
     * <li>Henderson–Tilton (1955), check plot before and after: E = (1 − (ta × cb) / (tb × ca)) × 100.</li>
     * <li>Abbott (1925), check plot after only: E = (1 − ta / ca) × 100 (assumes both plots started alike).</li>
     * <li>Uncorrected, no check plot: E = (tb − ta) / tb × 100; includes natural changes.</li>
     * </ul>
     * Henderson–Tilton needs all four levels; otherwise Abbott when the check plot has a level after treatment;
     * otherwise uncorrected. Null when neither a pre-treatment nor a check-plot level is usable.
     */
    static Efficacy efficacy(Double tb, Double ta, Double cb, Double ca) {
        if (!ok(ta)) return null;
        boolean hasTb = ok(tb) && tb > 0, hasCb = ok(cb) && cb > 0, hasCa = ok(ca) && ca > 0;
        if (hasTb && hasCb && hasCa) return new Efficacy((1 - (ta * cb) / (tb * ca)) * 100, HENDERSON_TILTON);
        if (hasCa) return new Efficacy((1 - ta / ca) * 100, ABBOTT);
        if (hasTb) return new Efficacy((tb - ta) / tb * 100, UNCORRECTED);
        return null;
    }

    static String methodText(String method) {
        if (HENDERSON_TILTON.equals(method)) return "Henderson–Tilton: corrected with the untreated check plot before and after treatment.";
        if (ABBOTT.equals(method)) return "Abbott: compared with the untreated check plot after treatment; assumes both plots started at the same level.";
        return "Uncorrected reduction (pre − post) / pre. Without an untreated check plot this includes natural changes.";
    }

    private static Double num(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        try { double d = Double.parseDouble(s.trim()); return Double.isNaN(d) || Double.isInfinite(d) || d < 0 ? Double.NaN : d; }
        catch (Exception x) { return Double.NaN; }
    }

    private void evaluate(Row r) {
        int num = InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL;
        String unit = r.has("level_unit") ? " (" + r.s("level_unit") + ")" : "";
        EditText treated = Ui.edit(this, "Treated plot after" + unit, num);
        EditText checkBefore = Ui.edit(this, "Check plot before (optional)", num);
        if (r.has("check_pre")) checkBefore.setText(Ui.fmt(r.d("check_pre"), 2));
        EditText checkAfter = Ui.edit(this, "Check plot after (optional)", num);
        LinearLayout box = Ui.v(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(Ui.muted(this, "Use the same unit as before. An untreated check plot corrects for natural changes."));
        box.addView(treated);
        box.addView(checkBefore);
        box.addView(checkAfter);
        new androidx.appcompat.app.AlertDialog.Builder(this).setTitle(I18n.tr(this, "Level after treatment")).setView(box)
                .setPositiveButton(I18n.tr(this, "OK"), (d, w) -> {
                    Double post = num(treated.getText().toString()), cb = num(checkBefore.getText().toString()), ca = num(checkAfter.getText().toString());
                    if (post == null || post.isNaN() || (cb != null && cb.isNaN()) || (ca != null && ca.isNaN())) { Ui.toast(this, "Enter a number."); return; }
                    ContentValues v = new ContentValues();
                    v.put("post_level", post);
                    if (cb != null) v.put("check_pre", cb); else v.putNull("check_pre");
                    if (ca != null) v.put("check_post", ca); else v.putNull("check_post");
                    v.put("status", "evaluated");
                    v.put("evaluated_date", System.currentTimeMillis());
                    Efficacy eff = efficacy(r.has("pre_level") ? r.d("pre_level") : null, post, cb, ca);
                    if (eff != null) { v.put("efficacy", eff.percent); v.put("efficacy_method", eff.method); }
                    else {
                        v.putNull("efficacy");           // never keep an efficacy from an earlier evaluation
                        v.putNull("efficacy_method");
                        Ui.toast(this, "No pre-treatment or check-plot level: efficacy cannot be calculated.");
                    }
                    Db.get(this).w().update("treatments", v, "id=?", new String[]{String.valueOf(id)});
                    Db.get(this).audit("treatment.evaluate", String.format(Locale.US, "#%d post=%.1f method=%s", id, post, eff == null ? "-" : eff.method));
                    renderOne();
                })
                .setNegativeButton(I18n.tr(this, "Cancel"), null).show();
    }

    /**
     * What is on record about this mode-of-action group (DEC-66): documented resistance of the target, taken from a
     * package or from the user with its source, and how often the user applied the same group on this field in the
     * last year. The second is a fact about the user's own records, not a claim of resistance.
     */
    private void resistanceNotes(LinearLayout c, Row r) {
        if (!r.has("pest_id")) return;
        long pid = r.l("pest_id");
        String group = r.s("moa_group");
        java.util.List<Row> cases = com.gpi.app.logic.Resistance.cases(this, pid, group);
        for (Row rc : cases) {
            c.addView(Ui.banner(this, "warn", com.gpi.app.core.I18n.tr(this, "Resistance to this group is documented for the target organism:")
                    + " " + com.gpi.app.logic.Resistance.line(rc) + ". " + com.gpi.app.core.I18n.tr(this, "Source:") + " " + Ui.source(rc.s("source"))));
        }
        int used = com.gpi.app.logic.Resistance.timesUsed(this, r.has("field_id") ? r.l("field_id") : null, pid, group);
        if (used >= 2)
            c.addView(Ui.banner(this, "warn", com.gpi.app.core.I18n.tr(this, "Your records show this group applied") + " " + used + " "
                    + com.gpi.app.core.I18n.tr(this, "times against this organism on this field in the last year. Repeating one group selects for resistance: rotate to another group where a registered product allows it.")));
    }
}
