package com.gpi.app;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.cardview.widget.CardView;

import com.gpi.app.ai.ModelRegistry;
import com.gpi.app.bt.GatewayLink;
import com.gpi.app.core.BaseActivity;
import com.gpi.app.core.Db;
import com.gpi.app.core.I18n;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Prefs;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.license.LicenseManager;
import com.gpi.app.logic.TodayPlanner;

import java.util.List;

/** Dashboard (SRS 3.2). */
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

        // ---------- hero ----------
        LinearLayout hero = Ui.v(this);
        hero.setBackgroundResource(R.drawable.hero_bg);
        hero.setPadding(dp(20), dp(18), dp(20), dp(64));
        LinearLayout top = Ui.h(this);
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.drawable.ic_logo);
        top.addView(logo, Ui.lp(dp(34), dp(34)));
        TextView brand = Ui.text(this, "  GPI", 18, Ui.WHITE, true);
        brand.setTypeface(Ui.BLACK);
        brand.setLetterSpacing(0.06f);
        top.addView(brand, Ui.weight(1));
        TextView off = Ui.text(this, "●  Offline-ready", 12, Ui.LIME, true);
        off.setBackground(Ui.round(0x26FFFFFF, dp(40)));
        off.setPadding(dp(12), dp(5), dp(12), dp(5));
        top.addView(off);
        TextView lang = new TextView(this);                       // not translated: always shows the other language
        lang.setText(I18n.zh(this) ? "EN" : "中文");
        lang.setTextColor(Ui.WHITE);
        lang.setTextSize(12);
        lang.setTypeface(Ui.MEDIUM);
        lang.setBackground(Ui.round(0x26FFFFFF, dp(40)));
        lang.setPadding(dp(12), dp(5), dp(12), dp(5));
        lang.setOnClickListener(v -> switchLanguage(I18n.zh(this) ? I18n.EN : I18n.ZH));
        LinearLayout.LayoutParams lp = Ui.wrap();
        lp.setMargins(dp(8), 0, 0, 0);
        top.addView(lang, lp);
        hero.addView(top);
        int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        TextView hi = Ui.text(this, hour < 5 ? "Good night" : hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening", 27, Ui.WHITE, true);
        hi.setTypeface(Ui.BLACK);
        hi.setPadding(0, dp(18), 0, 0);
        hero.addView(hi);
        hero.addView(Ui.text(this, "Green Protection Intelligence", 14.5f, 0xFFCFEBDD, false));

        // live field conditions
        LinearLayout cond = Ui.h(this);
        cond.setPadding(0, dp(16), 0, 0);
        if (last == null) {
            TextView t = Ui.text(this, "📡  Connect the field sensors for live conditions  ›", 13, Ui.WHITE, true);
            t.setBackground(Ui.round(0x22FFFFFF, dp(16)));
            t.setPadding(dp(14), dp(10), dp(14), dp(10));
            t.setOnClickListener(v -> open(SensorActivity.class));
            cond.addView(t, Ui.weight(1));
        } else {
            glass(cond, "🌡", Ui.fmt(last.d("temp_c"), 1) + "°", "Air");
            glass(cond, "💧", Ui.fmt(last.d("rh"), 0) + "%", "Humidity");
            glass(cond, "🌱", Ui.fmt(last.d("soil_pct"), 0) + "%", "Soil");
            glass(cond, "☀", Ui.fmt(last.d("light_idx"), 0) + "%", "Light");
        }
        hero.addView(cond);
        body.addView(hero);

        LinearLayout inner = Ui.v(this);
        inner.setPadding(dp(12), 0, dp(12), 0);
        LinearLayout.LayoutParams ip = Ui.match();
        ip.topMargin = -dp(48);
        body.addView(inner, ip);

        // ---------- diagnose call to action ----------
        CardView cta = new CardView(this);
        cta.setRadius(dp(24));
        cta.setCardElevation(dp(6));
        LinearLayout cb = Ui.v(this);
        cb.setPadding(dp(18), dp(18), dp(18), dp(16));
        LinearLayout ch = Ui.h(this);
        TextView cam = Ui.text(this, "📷", 26, Ui.TEXT, false);
        cam.setGravity(Gravity.CENTER);
        cam.setBackground(Ui.round(Ui.LIME, dp(20)));
        ch.addView(cam, Ui.lp(dp(58), dp(58)));
        LinearLayout ct = Ui.v(this);
        ct.setPadding(dp(14), 0, 0, 0);
        ct.addView(Ui.text(this, "Diagnose a plant", 19, Ui.TEXT, true));
        ct.addView(Ui.muted(this, "Photo + host + sensors → ranked pests, diseases and weeds"));
        ch.addView(ct, Ui.weight(1));
        cb.addView(ch);
        cb.addView(Ui.buttonRow(this,
                Ui.button(this, "📷  Take photo", true, v -> open(IdentifyActivity.class)),
                Ui.button(this, "🔍  Search", false, v -> { android.content.Intent in = new android.content.Intent(this, PestListActivity.class); in.putExtra("mode", "search"); startActivity(in); })));
        TextView note = Ui.text(this, "AI results are preliminary · uncertain cases go to expert review", 12, Ui.MUTED, false);
        note.setGravity(Gravity.CENTER);
        cb.addView(note);
        cta.addView(cb);
        LinearLayout.LayoutParams cp = Ui.match();
        cp.setMargins(dp(4), 0, dp(4), dp(6));
        inner.addView(cta, cp);

        // ---------- today: current risk and the most urgent things to do ----------
        inner.addView(Ui.sectionHeader(this, "Today", "See all ›", v -> open(TodayActivity.class)));
        LinearLayout today = Ui.card(this, inner);
        today.addView(Ui.muted(this, "Planning today…"));
        TodayActivity.plan(this, p -> fillToday(today, p));

        // ---------- the three parts ----------
        inner.addView(Ui.sectionHeader(this, "Explore", "All ›", v -> { android.content.Intent in = new android.content.Intent(this, PestListActivity.class); startActivity(in); }));
        LinearLayout parts = Ui.h(this);
        Class<?>[] partCls = {PestsActivity.class, DiseasesActivity.class, WeedsActivity.class};
        for (int i = 0; i < 3; i++) {
            String p = Pickers.PARTS[i];
            long n = db.num("SELECT COUNT(*) FROM pests WHERE category IN " + Pickers.catSql(p));
            parts.addView(partCard(Pickers.PART_EMOJI[i], Pickers.PART_LABELS[i], n, Ui.partColor(p), Ui.partLight(p), partCls[i]));
        }
        inner.addView(parts);

        // ---------- workflow ----------
        inner.addView(Ui.sectionHeader(this, "Workflow", null, null));
        LinearLayout steps = Ui.h(this);
        steps.addView(step("1", "🔍", "Search", PestListActivity.class, "search"));
        steps.addView(step("2", "📷", "Detect", IdentifyActivity.class, null));
        steps.addView(step("3", "📈", "Predict", PredictionActivity.class, null));
        steps.addView(step("4", "🧪", "Control", ControlActivity.class, null));
        inner.addView(steps);

        // ---------- tools ----------
        long pending = db.num("SELECT COUNT(*) FROM expert_reviews WHERE status='pending'");
        long alerts = db.num("SELECT COUNT(*) FROM alert_records WHERE acknowledged=0");
        long planned = db.num("SELECT COUNT(*) FROM treatments WHERE status='planned'");
        inner.addView(Ui.sectionHeader(this, "Tools", "More ›", v -> open(MoreActivity.class)));
        Object[][] tools = {
            {"🍂", "Damage %", 0L, FieldAnalysisActivity.class},
            {"🪤", "Trap count", 0L, FieldAnalysisActivity.class},
            {"🧑‍🔬", "Expert review", pending, ExpertReviewActivity.class},
            {"📋", "Scouting", 0L, ScreeningActivity.class},
            {"🧴", "Treatments", planned, TreatmentsActivity.class},
            {"📊", "Reports", 0L, ReportsActivity.class},
            {"📡", "Sensors", 0L, SensorActivity.class},
            {"🔔", "Alerts", alerts, AlertsActivity.class},
            {"🧬", "Varieties", 0L, CropListActivity.class},
        };
        for (int i = 0; i < tools.length; i += 3) {
            LinearLayout row = Ui.h(this);
            for (int j = i; j < i + 3; j++) row.addView(tool(tools[j]));
            inner.addView(row);
        }

        // ---------- recent diagnoses ----------
        List<Row> recent = db.rows("SELECT h.*, (SELECT status FROM expert_reviews r WHERE r.inference_id=h.id ORDER BY r.id DESC LIMIT 1) review FROM ai_inference_history h ORDER BY h.created_at DESC LIMIT 3");
        inner.addView(Ui.sectionHeader(this, "Recent diagnoses", "History ›", v -> open(InferenceHistoryActivity.class)));
        LinearLayout rc = Ui.card(this, inner);
        if (recent.isEmpty()) rc.addView(Ui.muted(this, "Your diagnoses appear here with their verification status."));
        for (Row h : recent) {
            LinearLayout r = Ui.h(this);
            r.setPadding(0, dp(5), 0, dp(5));
            LinearLayout m = Ui.v(this);
            m.addView(Ui.italic(this, h.has("result_name") ? h.s("result_name") : "Unidentified", 14.5f, Ui.TEXT, true));
            m.addView(Ui.muted(this, Ui.time(h.l("created_at")) + " · " + h.s("method")));
            r.addView(m, Ui.weight(1));
            r.addView(h.has("review") ? ExpertReviewActivity.statusChip(this, h.s("review")) : Ui.chip(this, "Preliminary", Ui.GREY_LIGHT, Ui.MUTED));
            rc.addView(r);
        }

        // ---------- status footer ----------
        long licensed = LicenseManager.licensedVarietyIds(this, null).size();
        long models = db.num("SELECT COUNT(*) FROM ai_models WHERE status='active'");
        String state = link.state() == GatewayLink.CONNECTED ? "sensors connected" : "sensors offline";
        TextView foot = Ui.text(this, db.num("SELECT COUNT(*) FROM crops") + " hosts · " + db.num("SELECT COUNT(*) FROM varieties") + " varieties · " + licensed + " licensed\n"
                + models + " AI models " + (ModelRegistry.RUNTIME_AVAILABLE ? "ready" : "(manual ID)") + " · " + state + " · DB v" + Db.VERSION
                + (BuildConfig.DEV_UNLOCK ? " · dev build" : "") + (Prefs.clockTampered(this) ? " · ⚠ clock" : ""), 12, Ui.MUTED, false);
        foot.setGravity(Gravity.CENTER);
        foot.setPadding(dp(8), dp(18), dp(8), dp(4));
        inner.addView(foot);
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
        g.setBackground(Ui.round(0x22FFFFFF, dp(16)));
        g.setPadding(dp(4), dp(8), dp(4), dp(8));
        g.addView(Ui.text(this, icon + " " + value, 15, Ui.WHITE, true));
        g.addView(Ui.text(this, label, 11, 0xFFBFE6D3, false));
        g.setOnClickListener(v -> open(SensorActivity.class));
        LinearLayout.LayoutParams p = Ui.weight(1);
        p.setMargins(dp(3), 0, dp(3), 0);
        row.addView(g, p);
    }

    private View partCard(String emoji, String label, long n, int color, int light, Class<?> target) {
        CardView cv = new CardView(this);
        cv.setRadius(dp(20));
        cv.setCardElevation(dp(1.2f));
        LinearLayout box = Ui.v(this);
        box.setPadding(dp(12), dp(14), dp(12), dp(14));
        box.setBackground(Ui.gradient(light, Ui.WHITE, android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, dp(20)));
        TextView e = Ui.text(this, emoji, 24, Ui.TEXT, false);
        box.addView(e);
        TextView c = Ui.text(this, String.valueOf(n), 24, color, true);
        c.setTypeface(Ui.BLACK);
        c.setPadding(0, dp(6), 0, 0);
        box.addView(c);
        box.addView(Ui.text(this, label, 13.5f, Ui.TEXT, true));
        View bar = new View(this);
        bar.setBackground(Ui.round(color, dp(4)));
        LinearLayout.LayoutParams bp = Ui.lp(dp(26), dp(4));
        bp.topMargin = dp(8);
        box.addView(bar, bp);
        cv.addView(box);
        cv.setForeground(getDrawable(Ui.selectable(this)));
        cv.setOnClickListener(v -> open(target));
        LinearLayout.LayoutParams p = Ui.weight(1);
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        cv.setLayoutParams(p);
        return cv;
    }

    private View tool(Object[] t) {
        CardView cv = new CardView(this);
        cv.setRadius(dp(20));
        cv.setCardElevation(dp(1.2f));
        android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
        LinearLayout box = Ui.v(this);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(6), dp(14), dp(6), dp(12));
        TextView e = Ui.text(this, (String) t[0], 22, Ui.TEXT, false);
        e.setGravity(Gravity.CENTER);
        e.setBackground(Ui.round(Ui.GREEN_LIGHT, dp(16)));
        box.addView(e, Ui.lp(dp(46), dp(46)));
        TextView n = Ui.text(this, (String) t[1], 12.5f, Ui.TEXT, true);
        n.setGravity(Gravity.CENTER);
        n.setSingleLine(true);
        n.setPadding(0, dp(6), 0, 0);
        box.addView(n);
        frame.addView(box);
        long count = (Long) t[2];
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
        final String label = (String) t[1];
        cv.setOnClickListener(v -> {
            android.content.Intent in = new android.content.Intent(this, target);
            if (label.startsWith("Trap")) in.putExtra("mode", "trap");
            startActivity(in);
        });
        LinearLayout.LayoutParams p = Ui.weight(1);
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        cv.setLayoutParams(p);
        return cv;
    }

    private View step(String no, String emoji, String label, Class<?> target, String mode) {
        LinearLayout box = Ui.v(this);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(4), dp(12), dp(4), dp(10));
        box.setBackground(Ui.ripple(Ui.outline(Ui.WHITE, Ui.BORDER, dp(1), dp(18)), 0x2013795B));
        TextView n = Ui.text(this, no, 11, Ui.WHITE, true);
        n.setGravity(Gravity.CENTER);
        n.setBackground(Ui.round(Ui.GREEN_DARK, dp(10)));
        box.addView(n, Ui.lp(dp(20), dp(20)));
        TextView e = Ui.text(this, emoji, 22, Ui.TEXT, false);
        e.setGravity(Gravity.CENTER);
        e.setPadding(0, dp(4), 0, 0);
        box.addView(e);
        TextView l = Ui.text(this, label, 13, Ui.GREEN_DARK, true);
        l.setGravity(Gravity.CENTER);
        box.addView(l);
        box.setOnClickListener(v -> {
            android.content.Intent in = new android.content.Intent(this, target);
            if (mode != null) in.putExtra("mode", mode);
            startActivity(in);
        });
        LinearLayout.LayoutParams p = Ui.weight(1);
        p.setMargins(dp(4), dp(4), dp(4), dp(4));
        box.setLayoutParams(p);
        return box;
    }

}
