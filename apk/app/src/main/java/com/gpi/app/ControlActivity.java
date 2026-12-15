package com.gpi.app;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseManager;

import java.util.ArrayList;
import java.util.List;

/** Control methods (SRS 8). Pesticide products come only from imported national registration packages (DEC-34). */
public class ControlActivity extends BaseActivity {
    private static final String[] TYPES = {null, "IPM", "Biological", "Cultural", "Physical", "Mechanical", "Chemical"};
    private static final String[] LABELS = {"All", "IPM", "Biological", "Cultural", "Physical", "Mechanical", "Chemical"};
    private int type = 0;
    private Long pestId, cropId, varietyId;
    private String part;
    private LinearLayout situation;
    private TextView pestChip, cropChip;
    private LinearLayout list;
    private String query = "";
    private List<Row> rows = new ArrayList<>();
    private int shown;
    private static final int PAGE = 20;
    private final android.os.Handler debounce = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable reloadLater = this::reload;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Control Methods", NAV_NONE);
        if (getIntent().hasExtra("pest_id")) pestId = getIntent().getLongExtra("pest_id", 0);
        if (getIntent().hasExtra("crop_id")) cropId = getIntent().getLongExtra("crop_id", 0);
        if (getIntent().hasExtra("variety_id")) varietyId = getIntent().getLongExtra("variety_id", 0);
        part = getIntent().getStringExtra("part");
        LinearLayout body = scrollBody();
        LinearLayout info = Ui.card(this, body);
        info.addView(Ui.text(this, "Integrated Pest Management", 16, Ui.TEXT, true));
        info.addView(Ui.muted(this, "Prevent → monitor → act at thresholds → prefer biological, cultural and physical methods → chemical control as a last resort with registered products → evaluate."));
        pestChip = Ui.chip(this, "", Ui.SURFACE, Ui.TEXT);
        pestChip.setBackground(Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1), dp(14)));
        pestChip.setOnClickListener(v -> Ui.pick(this, "Target", new String[]{"All", "Choose pest, disease or weed…"}, i -> {
            if (i == 0) { pestId = null; reload(); } else Pickers.pest(this, cropId, part, r -> { pestId = r.l("id"); reload(); });
        }));
        cropChip = Ui.chip(this, "", Ui.SURFACE, Ui.TEXT);
        cropChip.setBackground(Ui.outline(Ui.SURFACE, Ui.BORDER, dp(1), dp(14)));
        cropChip.setOnClickListener(v -> Ui.pick(this, "Crop", new String[]{"All crops", "Choose a crop…"}, i -> {
            if (i == 0) { cropId = null; varietyId = null; reload(); } else Pickers.crop(this, r -> { cropId = r.l("id"); varietyId = null; reload(); });
        }));
        android.view.ViewGroup chips = new com.gpi.app.widget.FlowRow(this);   // chips wrap onto a new line
        chips.addView(pestChip);
        android.widget.Space gap = new android.widget.Space(this);
        chips.addView(gap, Ui.lp(dp(8), 1));
        chips.addView(cropChip);
        info.addView(chips);
        android.widget.EditText search = Ui.search(this, "Search organism or method…");
        search.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence x, int a, int b, int c) {}
            public void onTextChanged(CharSequence x, int a, int b, int c) {}
            public void afterTextChanged(android.text.Editable e) {
                query = e.toString().trim();
                debounce.removeCallbacks(reloadLater);
                debounce.postDelayed(reloadLater, 300);
            }
        });
        LinearLayout.LayoutParams slp = Ui.match();
        slp.topMargin = dp(8);
        info.addView(search, slp);
        situation = Ui.v(this);
        body.addView(situation);
        body.addView(Ui.tabs(this, LABELS, 0, i -> { type = i; reload(); }));
        list = Ui.v(this);
        body.addView(list);
        reload();
    }

    private void reload() {
        Db db = Db.get(this);
        pestChip.setText(com.gpi.app.core.I18n.tr(ControlActivity.this, pestId == null ? "All " + (part == null ? "entries" : Pickers.partNoun(ControlActivity.this, part)) + " ▾" : db.str("SELECT scientific_name FROM pests WHERE id=?", pestId) + " ▾"));
        cropChip.setText(com.gpi.app.core.I18n.tr(ControlActivity.this, cropId == null ? "All crops ▾" : db.str("SELECT name FROM crops WHERE id=?", cropId) + " ▾"));
        list.removeAllViews();
        situation.removeAllViews();
        final java.util.Set<Long> open = LicenseManager.openEntryIds(this);
        if (pestId != null) {
            String cat = db.str("SELECT category FROM pests WHERE id=?", pestId);
            boolean ok = open == null || open.contains(pestId) || (varietyId != null && LicenseManager.varietyOpen(this, varietyId, Pickers.partOf(cat)));
            if (!ok) { lockCard(list, "Control plan locked", "Scan the QR license of a variety of a host crop to open the control plan."); return; }
            showSituation(db, pestId, cat);
        }
        if ("Chemical".equals(TYPES[type])) {
            LinearLayout w = Ui.card(this, list);
            w.addView(Ui.text(this, "⚠ Chemical control references", 15, Ui.ORANGE, true));
            String country = Prefs.country(this);
            long products = db.num("SELECT COUNT(*) FROM pesticide_products WHERE country=?", country);
            w.addView(Ui.body(this, products > 0
                    ? products + " registered products for " + country + " are installed from the national registration package."
                    : "No national pesticide registration package is installed" + (country.isEmpty() ? " (set your country in Settings)" : " for " + country) + ". GPI shows only general mode-of-action guidance and never invents product names or doses."));
            w.addView(Ui.muted(this, "Always follow the label: dose, PPE, re-entry interval, pre-harvest interval. Rotate IRAC/FRAC/HRAC mode-of-action groups."));
            if (products > 0) {
                long withBee = db.num("SELECT COUNT(*) FROM pesticide_products WHERE country=? AND pollinator_risk IS NOT NULL AND pollinator_risk<>''", country);
                w.addView(Ui.muted(this, withBee > 0
                        ? withBee + " " + com.gpi.app.core.I18n.tr(this, "of them state a pollinator risk, shown with the product below. GPI repeats what the registration package states and adds nothing.")
                        : com.gpi.app.core.I18n.tr(this, "The installed registration package states no pollinator risk for any product. GPI leaves that field empty rather than estimating it; check the label before spraying a flowering crop.")));
            }
            if (pestId != null) beeAndResistance(w, db, pestId, country);
        }
        StringBuilder sql = new StringBuilder("SELECT m.*, p.scientific_name, (SELECT name FROM pest_names n WHERE n.pest_id=m.pest_id AND n.language IN ('en', ?) ORDER BY n.language=? DESC, n.is_primary DESC LIMIT 1) common_name FROM control_methods m LEFT JOIN pests p ON p.id=m.pest_id WHERE 1=1 ");
        List<Object> args = new ArrayList<>();
        String lang = com.gpi.app.core.I18n.zh(this) ? "zh" : "en";       // common name in the interface language
        args.add(lang); args.add(lang);
        if (TYPES[type] != null) { sql.append("AND m.method_type=? "); args.add(TYPES[type]); }
        if (pestId != null) { sql.append("AND m.pest_id=? "); args.add(pestId); }
        if (pestId == null && part != null) sql.append("AND p.category IN ").append(Pickers.catSql(part)).append(" ");
        if (pestId == null && cropId != null) {               // organisms of this crop; methods for another crop left out
            sql.append("AND m.pest_id IN (SELECT pest_id FROM pest_hosts WHERE crop_id=?) AND (m.crop_id IS NULL OR m.crop_id=?) ");
            args.add(cropId); args.add(cropId);
        }
        if (!query.isEmpty()) {
            String q = "%" + query + "%";
            sql.append("AND (p.scientific_name LIKE ? OR m.title LIKE ? OR m.description LIKE ? OR m.pest_id IN (SELECT pest_id FROM pest_names WHERE name LIKE ?) OR m.pest_id IN (SELECT pest_id FROM pest_synonyms WHERE name LIKE ?)) ");
            args.add(q); args.add(q); args.add(q); args.add(q); args.add(q);
        }
        sql.append("ORDER BY p.scientific_name, CASE m.method_type WHEN 'IPM' THEN 0 WHEN 'Biological' THEN 1 WHEN 'Cultural' THEN 2 WHEN 'Physical' THEN 3 WHEN 'Mechanical' THEN 4 ELSE 5 END");
        // the query runs off the main thread so the screen opens at once; a newer reload makes this one stale
        final int gen = ++loadGen;
        final TextView loading = Ui.muted(this, "Loading…");
        list.addView(loading);
        final Long pid = pestId;
        final String sqlF = sql.toString();
        final Object[] argsF = args.toArray();
        new Thread(() -> {
            final List<Row> found = new ArrayList<>();
            int h = 0;
            for (Row m : db.rows(sqlF, argsF)) {
                if (open == null || pid != null || open.contains(m.l("pest_id"))) found.add(m); else h++;
            }
            final int hidden = h;
            runOnUiThread(() -> {
                if (gen != loadGen || isFinishing()) return;
                list.removeView(loading);
                rows = found;
                if (hidden > 0) list.addView(Ui.muted(this, "🔒 " + hidden + " methods of unlicensed entries are hidden. Scan a variety QR license to open them."));
                list.addView(Ui.section(this, com.gpi.app.core.I18n.zh(this) ? rows.size() + " 种方法" : rows.size() + " methods"));
                int draft = 0;
                for (Row m : rows) if ("draft".equals(m.s("verification_status"))) draft++;
                if (draft > 0) list.addView(Ui.muted(this, draft == rows.size()
                        ? "All are draft summaries for general use: check that a method applies in your region, and record your own field results in GPI."
                        : "Methods without a status are draft summaries for general use: check that a method applies in your region, and record your own field results in GPI."));
                if (rows.isEmpty()) list.addView(Ui.muted(this, "No methods match. Clear the search or choose another crop or type."));
                shown = 0;
                more();
            });
        }).start();
    }

    private int loadGen;
    // texts that every bundled method carries; said once above the list instead of on each card
    private static final String GENERIC_REGION = "General. Check applicability for your region.";
    private static final String GENERIC_EFFECT = "Varies with conditions; record your field results in GPI.";

    /** Adds the next page of method cards; a button at the end loads more. */
    private void more() {
        if (list.getChildCount() > 0 && "more".equals(list.getChildAt(list.getChildCount() - 1).getTag())) list.removeViewAt(list.getChildCount() - 1);
        int end = Math.min(rows.size(), shown + PAGE);
        for (Row m : rows.subList(shown, end)) {
            LinearLayout c = Ui.card(this, list);
            LinearLayout h = Ui.h(this);
            boolean chem = "Chemical".equals(m.s("method_type"));
            h.addView(Ui.chip(this, m.s("method_type"), chem ? Ui.ORANGE_LIGHT : Ui.GREEN_LIGHT, chem ? Ui.ORANGE : Ui.GREEN));
            TextView pn = Ui.italic(this, m.s("scientific_name"), 15, Ui.TEXT, true);
            h.addView(pn, Ui.weight(1));
            c.addView(h);
            if (m.has("common_name")) c.addView(Ui.muted(this, m.s("common_name")));
            c.addView(Ui.body(this, m.s("description")));
            if (m.has("region") && !GENERIC_REGION.equals(m.s("region"))) c.addView(Ui.kv(this, "Region", m.s("region")));
            if (m.has("effectiveness") && !GENERIC_EFFECT.equals(m.s("effectiveness"))) c.addView(Ui.kv(this, "Effectiveness", m.s("effectiveness")));
            c.addView(Ui.kv(this, "Environment", m.s("environmental_impact")));
            c.addView(Ui.kv(this, "Human safety", m.s("human_safety")));
            if (m.has("resistance_mgmt")) c.addView(Ui.kv(this, "Resistance", m.s("resistance_mgmt")));
            if (m.has("restrictions")) c.addView(Ui.kv(this, "Restrictions", Ui.plain(m.s("restrictions"))));
            if (m.has("evidence_source")) c.addView(Ui.muted(this, com.gpi.app.core.I18n.tr(this, "Sources: ") + m.s("evidence_source").replace("|", "; ")));
            if (!"draft".equals(m.s("verification_status"))) c.addView(Ui.chip(this, "Status: " + m.s("verification_status"), Ui.AMBER_LIGHT, Ui.AMBER));
            final long pid = m.l("pest_id");
            ((android.view.View) c.getParent()).setOnClickListener(v -> {
                Intent in = new Intent(this, PestDetailActivity.class);
                in.putExtra("id", pid);
                if (cropId != null) in.putExtra("crop_id", cropId.longValue());
                if (varietyId != null) in.putExtra("variety_id", varietyId.longValue());
                startActivity(in);
            });
        }
        shown = end;
        if (shown < rows.size()) {
            android.view.View btn = Ui.button(this, com.gpi.app.core.I18n.tr(this, "Show more") + " (" + (rows.size() - shown) + ")", false, v -> more());
            btn.setTag("more");
            list.addView(btn);
        }
    }

    @Override
    protected void onDestroy() {
        debounce.removeCallbacks(reloadLater);
        super.onDestroy();
    }

    /** Variety reaction + latest predicted risk + live conditions → what to do now. */
    private void showSituation(Db db, long pid, String cat) {
        String part = Pickers.partOf(cat);
        LinearLayout c = Ui.card(this, situation);
        c.addView(Ui.text(this, "📋  Your situation", 16, Ui.TEXT, true));
        String reaction = null;
        if (varietyId != null) {
            Row vr = db.row("SELECT v.name, (SELECT reaction FROM variety_reactions r WHERE r.variety_id=v.id AND r.pest_id=?) reaction FROM varieties v WHERE v.id=?", pid, varietyId);
            if (vr != null) {
                reaction = vr.has("reaction") ? vr.s("reaction") : null;
                c.addView(Ui.kv(this, "Variety", vr.s("name") + " · " + (reaction == null ? "no resistance record" : reaction)));
            }
        }
        String thr = db.str("SELECT action_threshold FROM pests WHERE id=?", pid);
        if (thr != null && !thr.isEmpty()) c.addView(Ui.kv(this, "Action threshold", thr));
        Row pr = db.row("SELECT risk_level, created_at FROM prediction_records WHERE pest_id=? ORDER BY created_at DESC LIMIT 1", pid);
        c.addView(Ui.kv(this, "Latest risk", pr == null ? "Not predicted yet" : pr.s("risk_level") + " · " + Ui.time(pr.l("created_at"))));
        Row last = com.gpi.app.bt.GatewayLink.latest(this, -1, -1);
        Double t = null, h = null, s = null;
        if (last != null) {
            t = nn(last.d("temp_c")); h = nn(last.d("rh")); s = nn(last.d("soil_pct"));
            c.addView(Ui.kv(this, "Conditions", (t == null ? "—" : Ui.fmt(t, 1) + " °C") + " · " + (h == null ? "—" : Ui.fmt(h, 0) + " % RH") + " · soil " + (s == null ? "—" : Ui.fmt(s, 0) + " %") + " (" + Ui.time(last.l("ts") * 1000) + ")"));
        } else {
            c.addView(Ui.kv(this, "Conditions", "No sensor data"));
        }

        List<String> adv = new ArrayList<>();
        String re = reaction == null ? "" : reaction.toLowerCase(java.util.Locale.US);
        // same reaction words as RiskEngine.reactionFactor (seed uses resistant, moderately resistant, tolerant, …susceptible)
        if (re.contains("resistant") || re.contains("immune") || re.contains("tolerant")) adv.add("This variety is recorded as " + reaction + ": monitoring is usually enough. Act only if action thresholds are exceeded.");
        else if (re.contains("susceptible")) adv.add("This variety is " + reaction + ": scout more often and use preventive measures early.");
        String level = pr == null ? "" : pr.s("risk_level");
        if ("High".equals(level) || "Critical".equals(level)) adv.add(level + " risk: act now with the IPM steps below, non-chemical methods first.");
        if (t != null && t > 30) adv.add("Hot: if a spray is needed, apply early morning or evening to reduce drift and evaporation and to protect pollinators.");
        if (Pickers.DISEASE.equals(part) && h != null && h >= 85) adv.add("Humid: infection conditions are present. Protective measures work best before infection; improve air flow and avoid overhead irrigation.");
        if (Pickers.DISEASE.equals(part) && h != null && h < 60) adv.add("Dry air: infection risk is lower now. Keep monitoring.");
        if (Pickers.PEST.equals(part) && t != null && t < 12) adv.add("Cool: insect activity and development are slow, so pressure builds slowly.");
        if (Pickers.WEED.equals(part) && s != null) {
            if (s >= 80) adv.add("Wet soil: wait until the soil is workable before mechanical weeding or tillage.");
            else if (s < 25) adv.add("Dry soil: soil-applied (pre-emergence) herbicides need moisture to work (check the label). Hand weeding is easier in moist soil.");
            else adv.add("Soil moisture suits weed emergence: a stale seedbed or timely weeding now is effective, before weeds set seed.");
        }
        if (adv.isEmpty()) adv.add("Follow the integrated plan below and keep monitoring.");
        LinearLayout a = Ui.v(this);
        a.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(10)));
        a.setPadding(dp(10), dp(8), dp(10), dp(8));
        for (String x : adv) a.addView(Ui.body(this, "• " + x));
        LinearLayout.LayoutParams lp = Ui.match();
        lp.topMargin = dp(6);
        c.addView(a, lp);
        c.addView(Ui.button(this, "🧴  Plan a treatment", true, v -> {
            Intent in = new Intent(this, TreatmentsActivity.class);
            in.putExtra("new", true);
            in.putExtra("pest_id", pid);
            if (cropId != null) in.putExtra("crop_id", cropId.longValue());
            if (varietyId != null) in.putExtra("variety_id", varietyId.longValue());
            startActivity(in);
        }));
        c.addView(Ui.button(this, "📈  Update prediction", false, v -> {
            Intent in = new Intent(this, PredictionActivity.class);
            in.putExtra("pest_id", pid);
            if (cropId != null) in.putExtra("crop_id", cropId.longValue());
            if (varietyId != null) in.putExtra("variety_id", varietyId.longValue());
            startActivity(in);
        }));
    }

    private static Double nn(double d) { return Double.isNaN(d) ? null : d; }

    /**
     * Registered products for this target with what the package states about pollinators, and the documented
     * resistance of this organism (DEC-66). Both are repeated from their source; GPI judges neither.
     */
    private void beeAndResistance(LinearLayout w, Db db, long pid, String country) {
        Row p = db.row("SELECT scientific_name, category FROM pests WHERE id=?", pid);
        if (p == null) return;
        String sci = p.s("scientific_name");
        java.util.List<Row> prods = db.rows("SELECT product_name, moa_group, pollinator_risk, pollinator_source, source FROM pesticide_products " +
                "WHERE country=? AND (target_pests LIKE ? OR target_pests LIKE ?) ORDER BY product_name LIMIT 20",
                country, "%" + sci + "%", "%" + p.s("category") + "%");
        for (Row r : prods) {
            w.addView(Ui.divider(this));
            w.addView(Ui.text(this, r.s("product_name") + (r.has("moa_group") ? " · " + r.s("moa_group") : ""), 14, Ui.TEXT, true));
            w.addView(Ui.kv(this, "Pollinator risk", r.has("pollinator_risk") ? r.s("pollinator_risk")
                    : com.gpi.app.core.I18n.tr(this, "not stated in the registration package")));
            if (r.has("pollinator_source")) w.addView(Ui.muted(this, "Source: " + Ui.source(r.s("pollinator_source"))));
        }
        java.util.List<Row> cases = com.gpi.app.logic.Resistance.cases(this, pid);
        if (!cases.isEmpty()) {
            w.addView(Ui.divider(this));
            w.addView(Ui.text(this, com.gpi.app.core.I18n.tr(this, "Documented resistance") + " (" + com.gpi.app.logic.Resistance.systemFor(p.s("category")) + ")", 14, Ui.TEXT, true));
            for (Row rc : cases)
                w.addView(Ui.muted(this, com.gpi.app.logic.Resistance.line(rc) + " · " + Ui.source(rc.s("source"))));
            w.addView(Ui.muted(this, com.gpi.app.core.I18n.tr(this, "Avoid these groups where a registered alternative exists, and rotate groups between applications.")));
        }
    }
}
