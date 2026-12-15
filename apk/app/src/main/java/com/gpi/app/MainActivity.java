package com.gpi.app;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.cardview.widget.CardView;

import com.gpi.app.bt.GatewayLink;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.I18n;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseManager;
import com.gpi.app.logic.TodayPlanner;

import java.util.List;

/** Dashboard (SRS 3.2): module tiles as in the design, local AI status, conditions, today's plan, recent identifications. */
public class MainActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setupShell("GPI", NAV_HOME);
        header.setVisibility(View.GONE);
    }

    @Override
    protected void onResume() {
        super.onResume();
        render();
    }

    private void render() {
        LinearLayout body = scrollBody();
        body.setPadding(0, 0, 0, dp(20));
        Db db = Db.get(this);
        GatewayLink link = GatewayLink.get(this);
        Row last = GatewayLink.latest(this, -1, -1);

        // ---------- header: logo, name, language ----------
        LinearLayout hero = Ui.v(this);
        hero.setBackgroundResource(R.drawable.hero_bg);
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        hero.setPadding(dp(16), dp(10), dp(16), dp(56));
        LinearLayout top = Ui.h(this);
        TextView off = Ui.text(this, "●  Offline", 12, Ui.LIME, true);
        off.setBackground(Ui.round(0x26FFFFFF, dp(40)));
        off.setPadding(dp(12), dp(5), dp(12), dp(5));
        top.addView(off);
        top.addView(new View(this), Ui.weight(1));
        TextView lang = new TextView(this);                       // not translated: always shows the other language
        lang.setText(I18n.zh(this) ? "EN" : "中文");
        lang.setTextColor(Ui.WHITE);
        lang.setTextSize(12);
        lang.setTypeface(Ui.MEDIUM);
        lang.setBackground(Ui.round(0x26FFFFFF, dp(40)));
        lang.setPadding(dp(12), dp(5), dp(12), dp(5));
        lang.setOnClickListener(v -> switchLanguage(I18n.zh(this) ? I18n.EN : I18n.ZH));
        top.addView(lang);
        hero.addView(top, Ui.match());
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_logo);
        hero.addView(logo, Ui.lp(dp(64), dp(64)));
        TextView brand = Ui.text(this, "Global Pest Intelligence (GPI)", 22, Ui.WHITE, true);
        brand.setTypeface(Ui.BLACK);
        brand.setGravity(Gravity.CENTER);
        brand.setPadding(0, dp(8), 0, 0);
        hero.addView(brand);
        TextView sub = Ui.text(this, "Offline Agricultural Pest Management", 14, 0xFFCFEBDD, false);
        sub.setGravity(Gravity.CENTER);
        hero.addView(sub);
        body.addView(hero);

        LinearLayout inner = Ui.v(this);
        inner.setPadding(dp(10), 0, dp(10), 0);
        LinearLayout.LayoutParams ip = Ui.match();
        ip.topMargin = -dp(44);
        body.addView(inner, ip);

        // ---------- module tiles ----------
        long alerts = db.num("SELECT COUNT(*) FROM alert_records WHERE acknowledged=0");
        Object[][] tiles = {
            {"📷", "AI Pest Identification", "Camera · Gallery · Local AI", IdentifyActivity.class, null, 0L},
            {"🔍", "Pest Search", "& Encyclopedia", PestListActivity.class, "search", 0L},
            {"🐛", "Pests", "Browse & Manage", PestListActivity.class, "part:" + Pickers.PEST, 0L},   // insects and mites only; the tile above is the whole encyclopedia
            {"📋", "Pest Screening", "Field & Crop", ScreeningActivity.class, null, 0L},
            {"🧪", "Control Methods", "IPM · Bio · Chemical", ControlActivity.class, null, 0L},
            {"📈", "Prediction", "Risk & Outbreak", PredictionActivity.class, null, 0L},
            {"📡", "Sensors", "Arduino Nano", SensorActivity.class, null, 0L},
            {"🔳", "QR License", "Variety Permission", LicenseActivity.class, null, 0L},
            {"🌾", "Crops & Varieties", "Field · Vegetable · Fruit", CropListActivity.class, null, 0L},
            {"📊", "Reports", "& Analytics", ReportsActivity.class, null, 0L},
            {"🗺", "Farm Map", "Fields · Pest layers · 3D", MapActivity.class, null, 0L},
            {"📅", "Today", "Plan & Alerts", TodayActivity.class, null, alerts},
        };
        for (int i = 0; i < tiles.length; i += 2) {
            LinearLayout row = Ui.h(this);
            row.addView(tile(tiles[i]));
            row.addView(tile(tiles[i + 1]));
            inner.addView(row);
        }

        // ---------- local AI models ----------
        LinearLayout mc = Ui.card(this, inner);
        LinearLayout mh = Ui.h(this);
        mh.setGravity(Gravity.CENTER_VERTICAL);
        mh.addView(Ui.title(this, "🧠  AI Model (Local)"), Ui.weight(1));
        List<Row> active = db.rows("SELECT m.name, m.type, v.version FROM ai_models m JOIN ai_model_versions v ON v.id=m.active_version_id WHERE m.status='active' ORDER BY m.type");
        mh.addView(active.isEmpty() ? Ui.chip(this, "None active", Ui.GREY_LIGHT, Ui.MUTED) : Ui.chip(this, "Active", Ui.FILL, Ui.WHITE));
        mc.addView(mh);
        if (active.isEmpty()) mc.addView(Ui.muted(this, "No model is active. Detection uses host, symptoms and sensors only."));
        for (Row m : active) mc.addView(Ui.body(this, m.s("name") + " v" + m.s("version") + " · " + I18n.tr(this, typeLabel(m.s("type")))));
        mc.setOnClickListener(v -> open(ModelsActivity.class));

        // ---------- conditions now ----------
        inner.addView(Ui.sectionHeader(this, "Conditions now", "Sensors ›", v -> open(SensorActivity.class)));
        LinearLayout cond = Ui.h(this);
        if (last == null) {
            TextView t = Ui.text(this, "📡  Connect the field sensors for live conditions  ›", 13, Ui.GREEN_DARK, true);
            t.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(16)));
            t.setPadding(dp(14), dp(10), dp(14), dp(10));
            t.setOnClickListener(v -> open(SensorActivity.class));
            cond.addView(t, Ui.weight(1));
        } else {
            glass(cond, "🌡", Ui.fmt(last.d("temp_c"), 1) + " °C", "Temperature");
            glass(cond, "💧", Ui.fmt(last.d("rh"), 0) + " %", "Humidity");
            glass(cond, "🌱", Ui.fmt(last.d("soil_pct"), 0) + " %", "Soil");
            glass(cond, "☀", Ui.fmt(last.d("light_idx"), 0) + " %", "Light");
        }
        inner.addView(cond);

        // ---------- today ----------
        inner.addView(Ui.sectionHeader(this, "Today", "See all ›", v -> open(TodayActivity.class)));
        LinearLayout today = Ui.card(this, inner);
        today.addView(Ui.muted(this, "Planning today…"));
        TodayActivity.plan(this, p -> fillToday(today, p));

        // ---------- recent identifications ----------
        List<Row> recent = db.rows("SELECT h.* FROM ai_inference_history h ORDER BY h.created_at DESC LIMIT 3");
        inner.addView(Ui.sectionHeader(this, "Recent identifications", "History ›", v -> open(InferenceHistoryActivity.class)));
        LinearLayout rc = Ui.card(this, inner);
        if (recent.isEmpty()) rc.addView(Ui.muted(this, "Your identifications appear here."));
        for (Row h : recent) {
            LinearLayout r = Ui.h(this);
            r.setPadding(0, dp(5), 0, dp(5));
            LinearLayout m = Ui.v(this);
            boolean chosen = h.has("result_pest_id");
            m.addView(h.has("result_name") ? Ui.italic(this, h.s("result_name"), 14.5f, Ui.TEXT, true) : Ui.text(this, "Nothing identified", 14.5f, Ui.TEXT, true));
            m.addView(Ui.muted(this, Ui.time(h.l("created_at"))));
            r.addView(m, Ui.weight(1));
            if (chosen) r.addView(Ui.chip(this, "Chosen by you", Ui.GREEN_LIGHT, Ui.GREEN));
            else if (h.has("result_name")) r.addView(Ui.chip(this, "Not confirmed", Ui.AMBER_LIGHT, Ui.AMBER));
            r.setOnClickListener(v -> open(InferenceHistoryActivity.class));
            rc.addView(r);
        }

        // ---------- status footer ----------
        long licensed = LicenseManager.licensedVarietyIds(this, null).size();
        String state = link.state() == GatewayLink.CONNECTED ? "sensors connected" : "sensors offline";
        TextView foot = Ui.text(this, db.num("SELECT COUNT(*) FROM pests") + " organisms · " + db.num("SELECT COUNT(*) FROM crops") + " hosts · "
                + db.num("SELECT COUNT(*) FROM varieties") + " varieties · " + licensed + " licensed\n"
                + state + " · DB v" + Db.VERSION
                + (BuildConfig.DEV_UNLOCK ? " · dev build" : "") + (Prefs.clockTampered(this) ? " · ⚠ clock" : ""), 12, Ui.MUTED, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(dp(8), dp(18), dp(8), dp(4));
        inner.addView(foot);
    }

    private static String typeLabel(String type) {
        return "LeafSymptom".equals(type) ? "Leaf symptom" : "CropClassifier".equals(type) ? "Crop classifier" : "PestClassifier".equals(type) ? "Pest classifier" : "MyOrganisms".equals(type) ? "My organisms" : type;
    }

    /** A module tile: large icon, name and a short line under it, as in the design. */
    private View tile(Object[] t) {
        CardView cv = new CardView(this);
        cv.setRadius(dp(18));
        cv.setCardElevation(dp(2f));
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        LinearLayout box = Ui.v(this);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(8), dp(16), dp(8), dp(14));
        int ic = com.gpi.app.core.Icons.of((String) t[0]);
        if (ic != 0) box.addView(com.gpi.app.core.Icons.view(this, ic, Ui.GREEN, 38));
        else {
            TextView e = Ui.text(this, (String) t[0], 30, Ui.TEXT, false);
            e.setGravity(Gravity.CENTER);
            box.addView(e);
        }
        TextView n = Ui.text(this, (String) t[1], 16, Ui.TEXT, true);
        n.setGravity(Gravity.CENTER);
        n.setPadding(0, dp(6), 0, 0);
        box.addView(n);
        TextView s2 = Ui.text(this, (String) t[2], 12.5f, Ui.MUTED, false);
        s2.setGravity(Gravity.CENTER);
        box.addView(s2);
        frame.addView(box, new android.widget.FrameLayout.LayoutParams(-1, -1));
        long count = (Long) t[5];
        if (count > 0) {
            TextView b = Ui.text(this, count > 99 ? "99+" : String.valueOf(count), 11, Ui.WHITE, true);
            b.setGravity(Gravity.CENTER);
            b.setBackground(Ui.round(Ui.RED, dp(20)));
            b.setPadding(dp(6), dp(1), dp(6), dp(1));
            android.widget.FrameLayout.LayoutParams bp = new android.widget.FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            bp.setMargins(0, dp(8), dp(10), 0);
            frame.addView(b, bp);
        }
        cv.addView(frame);
        cv.setForeground(getDrawable(Ui.selectable(this)));
        final Class<?> target = (Class<?>) t[3];
        final String mode = (String) t[4];
        cv.setOnClickListener(v -> {
            android.content.Intent in = new android.content.Intent(this, target);
            if (mode != null && mode.startsWith("part:")) in.putExtra("part", mode.substring(5));
            else if (mode != null) in.putExtra("mode", mode);
            startActivity(in);
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1);
        p.setMargins(dp(5), dp(5), dp(5), dp(5));
        cv.setLayoutParams(p);
        return cv;
    }

    /** Fills the Today card: current risk, three counters and the top three actions. */
    private void fillToday(LinearLayout card, TodayPlanner.Plan p) {
        card.removeAllViews();
        card.addView(TodayActivity.riskLine(this, p));
        LinearLayout stats = Ui.h(this);
        stats.setPadding(0, dp(10), 0, dp(4));
        stat(stats, p.followupsOverdue, "Follow-ups due", ScreeningHistoryActivity.class);
        stat(stats, p.treatmentsDue, "Treatments due", TreatmentsActivity.class);
        stat(stats, p.openAlerts, "Unread alerts", AlertsActivity.class);
        card.addView(stats);
        int n = Math.min(3, p.actions.size());
        for (int i = 0; i < n; i++) {
            card.addView(Ui.divider(this));
            card.addView(TodayActivity.actionRow(this, p.actions.get(i)));
        }
        if (p.actions.isEmpty()) card.addView(Ui.muted(this, "Nothing is due today."));
        if (p.actions.size() > 3) {
            TextView more = Ui.text(this, "See all " + p.actions.size() + " ›", 13.5f, Ui.GREEN, true);
            more.setGravity(Gravity.CENTER);
            more.setPadding(0, dp(10), 0, 0);
            more.setOnClickListener(v -> open(TodayActivity.class));
            card.addView(more);
        }
    }

    private void stat(LinearLayout row, int n, String label, Class<?> target) {
        LinearLayout box = Ui.v(this);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(4), dp(8), dp(4), dp(8));
        int[] col = n > 0 ? Ui.levelColors("High") : new int[]{Ui.GREEN_LIGHT, Ui.GREEN};
        box.setBackground(Ui.ripple(Ui.round(col[0], dp(14)), 0x2013795B));
        TextView v = Ui.text(this, String.valueOf(n), 20, col[1], true);
        v.setTypeface(Ui.BLACK);
        box.addView(v);
        TextView l = Ui.text(this, label, 11.5f, Ui.TEXT, false);
        l.setGravity(Gravity.CENTER);
        box.addView(l);
        box.setOnClickListener(x -> open(target));
        LinearLayout.LayoutParams lp = Ui.weight(1);
        lp.setMargins(dp(3), 0, dp(3), 0);
        row.addView(box, lp);
    }

    private void glass(LinearLayout row, String icon, String value, String label) {
        LinearLayout g = Ui.v(this);
        g.setGravity(Gravity.CENTER);
        g.setBackground(Ui.ripple(Ui.round(Ui.SURFACE, dp(16)), 0x2013795B));
        g.setElevation(dp(1));
        g.setPadding(dp(4), dp(10), dp(4), dp(10));
        g.addView(Ui.text(this, icon + " " + value, 15, Ui.TEXT, true));
        g.addView(Ui.text(this, label, 11, Ui.MUTED, false));
        g.setOnClickListener(v -> open(SensorActivity.class));
        LinearLayout.LayoutParams p = Ui.weight(1);
        p.setMargins(dp(3), 0, dp(3), 0);
        row.addView(g, p);
    }

}
