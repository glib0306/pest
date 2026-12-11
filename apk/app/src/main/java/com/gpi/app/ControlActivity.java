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
    private TextView pestChip;
    private LinearLayout list;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("Control", NAV_NONE);
        if (getIntent().hasExtra("pest_id")) pestId = getIntent().getLongExtra("pest_id", 0);
        if (getIntent().hasExtra("crop_id")) cropId = getIntent().getLongExtra("crop_id", 0);
        if (getIntent().hasExtra("variety_id")) varietyId = getIntent().getLongExtra("variety_id", 0);
        part = getIntent().getStringExtra("part");
        LinearLayout body = scrollBody();
        LinearLayout info = Ui.card(this, body);
        info.addView(Ui.text(this, "Integrated Pest Management", 16, Ui.TEXT, true));
        info.addView(Ui.muted(this, "Prevent → monitor → act at thresholds → prefer biological, cultural and physical methods → chemical control as a last resort with registered products → evaluate."));
        pestChip = Ui.chip(this, "", Ui.WHITE, Ui.TEXT);
        pestChip.setBackground(Ui.outline(Ui.WHITE, Ui.BORDER, dp(1), dp(14)));
        pestChip.setOnClickListener(v -> Ui.pick(this, "Target", new String[]{"All", "Choose pest, disease or weed…"}, i -> {
            if (i == 0) { pestId = null; reload(); } else Pickers.pest(this, cropId, part, r -> { pestId = r.l("id"); reload(); });
        }));
        info.addView(pestChip);
        situation = Ui.v(this);
        body.addView(situation);
        body.addView(Ui.tabs(this, LABELS, 0, i -> { type = i; reload(); }));
        list = Ui.v(this);
        body.addView(list);
        reload();
    }

    private void reload() {
        Db db = Db.get(this);
        pestChip.setText(com.gpi.app.core.I18n.tr(ControlActivity.this, pestId == null ? "All " + (part == null ? "entries" : Pickers.partLabel(part).toLowerCase()) + " ▾" : db.str("SELECT scientific_name FROM pests WHERE id=?", pestId) + " ▾"));
        list.removeAllViews();
        situation.removeAllViews();
        java.util.Set<Long> open = LicenseManager.openEntryIds(this);
        if (pestId != null) {
            String cat = db.str("SELECT category FROM pests WHERE id=?", pestId);
            boolean ok = open == null || open.contains(pestId) || (varietyId != null && LicenseManager.varietyOpen(this, varietyId, Pickers.partOf(cat)));
            if (!ok) { lockCard(list, "Control plan locked", "Scan the QR licence of a variety of a host crop to open the control plan."); return; }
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
            w.addView(Ui.muted(this, "Always follow the label: dose, PPE, re-entry interval, pre-harvest interval. Rotate IRAC/FRAC mode-of-action groups."));
        }
        StringBuilder sql = new StringBuilder("SELECT m.*, p.scientific_name FROM control_methods m LEFT JOIN pests p ON p.id=m.pest_id WHERE 1=1 ");
        List<Object> args = new ArrayList<>();
        if (TYPES[type] != null) { sql.append("AND m.method_type=? "); args.add(TYPES[type]); }
        if (pestId != null) { sql.append("AND m.pest_id=? "); args.add(pestId); }
        if (pestId == null && part != null) sql.append("AND p.category IN ").append(Pickers.catSql(part)).append(" ");
        sql.append("ORDER BY p.scientific_name, CASE m.method_type WHEN 'IPM' THEN 0 WHEN 'Biological' THEN 1 WHEN 'Cultural' THEN 2 WHEN 'Physical' THEN 3 WHEN 'Mechanical' THEN 4 ELSE 5 END LIMIT 300");
        List<Row> rows = new ArrayList<>();
        int hidden = 0;
        for (Row m : db.rows(sql.toString(), args.toArray())) {
            if (open == null || pestId != null || open.contains(m.l("pest_id"))) rows.add(m); else hidden++;
        }
        if (hidden > 0) list.addView(Ui.muted(this, "🔒 " + hidden + " methods of unlicensed entries are hidden. Scan a variety QR licence to open them."));
        list.addView(Ui.section(this, rows.size() + " methods"));
        for (Row m : rows) {
            LinearLayout c = Ui.card(this, list);
            LinearLayout h = Ui.h(this);
            boolean chem = "Chemical".equals(m.s("method_type"));
            h.addView(Ui.chip(this, m.s("method_type"), chem ? Ui.ORANGE_LIGHT : Ui.GREEN_LIGHT, chem ? Ui.ORANGE : Ui.GREEN));
            TextView pn = Ui.italic(this, m.s("scientific_name"), 15, Ui.TEXT, true);
            h.addView(pn, Ui.weight(1));
            c.addView(h);
            c.addView(Ui.body(this, m.s("description")));
            c.addView(Ui.kv(this, "Target pest", m.s("scientific_name")));
            c.addView(Ui.kv(this, "Region", m.s("region")));
            c.addView(Ui.kv(this, "Evidence", m.s("evidence_source")));
            c.addView(Ui.kv(this, "Effectiveness", m.s("effectiveness")));
            c.addView(Ui.kv(this, "Environment", m.s("environmental_impact")));
            c.addView(Ui.kv(this, "Human safety", m.s("human_safety")));
            if (m.has("resistance_mgmt")) c.addView(Ui.kv(this, "Resistance", m.s("resistance_mgmt")));
            if (m.has("restrictions")) c.addView(Ui.kv(this, "Restrictions", m.s("restrictions")));
            c.addView(Ui.chip(this, "Status: " + m.s("verification_status"), Ui.AMBER_LIGHT, Ui.AMBER));
            final long pid = m.l("pest_id");
            ((android.view.View) c.getParent()).setOnClickListener(v -> {
                Intent in = new Intent(this, PestDetailActivity.class);
                in.putExtra("id", pid);
                if (cropId != null) in.putExtra("crop_id", cropId.longValue());
                if (varietyId != null) in.putExtra("variety_id", varietyId.longValue());
                startActivity(in);
            });
        }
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
}