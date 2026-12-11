package com.gpi.app.logic;

import android.content.Context;

import com.gpi.app.AlertsActivity;
import com.gpi.app.ExpertReviewActivity;
import com.gpi.app.PredictionActivity;
import com.gpi.app.ScreeningActivity;
import com.gpi.app.ScreeningDetailActivity;
import com.gpi.app.SensorActivity;
import com.gpi.app.TreatmentsActivity;
import com.gpi.app.core.Row;
import com.gpi.app.core.Ui;
import com.gpi.app.data.TodayRepo;
import com.gpi.app.license.LicenseManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Builds the home screen's "Today" summary: the current risk (latest sensor conditions and recent counts run
 * through {@link RiskEngine} for the organisms of the crops in use) and a ranked list of things to do.
 * Runs on a background thread; it only reads the database.
 */
public final class TodayPlanner {
    private TodayPlanner() {}

    /** Readings older than this are not used as "current" conditions. */
    static final long FRESH_MS = 6 * 3600000L;

    public static final class Action {
        public final int priority;          // lower is more urgent
        public final String icon, title, detail, level;
        public final Class<?> target;
        public final long id;               // record to open (0: the list screen)

        Action(int priority, String icon, String title, String detail, String level, Class<?> target, long id) {
            this.priority = priority;
            this.icon = icon;
            this.title = title;
            this.detail = detail;
            this.level = level;
            this.target = target;
            this.id = id;
        }
    }

    public static final class Plan {
        /** Highest current risk, or null when there is not enough data. */
        public RiskEngine.Result risk;
        public String riskBasis = "";       // what the estimate is based on
        public boolean sensorsFresh;
        public int followupsOverdue, treatmentsDue, openAlerts, pendingReviews;
        public final List<Action> actions = new ArrayList<>();
    }

    public static Plan build(Context c) {
        Plan p = new Plan();
        long now = System.currentTimeMillis();

        // ---------- current risk ----------
        Row last = TodayRepo.latestReading(c);
        RiskEngine.Inputs in = new RiskEngine.Inputs();
        if (last != null && now - last.l("ts") * 1000 < FRESH_MS) {
            in.temp = num(last, "temp_c");
            in.rh = num(last, "rh");
            in.soil = num(last, "soil_pct");
            in.light = num(last, "light_idx");
            in.sensorFresh = true;
            in.envSource = "sensor";
            p.sensorsFresh = true;
        }
        Set<Long> licensed = LicenseManager.licensedVarietyIds(c, null);
        Set<Long> crops = TodayRepo.cropsInFocus(c, licensed);
        Set<Long> counted = TodayRepo.recentlyCounted(c);
        Set<Long> candidates = TodayRepo.pestsOf(c, crops);
        if (p.sensorsFresh || !counted.isEmpty()) {
            // environment first, cheaply, from the rules in memory; then the full evaluation for the best few
            List<long[]> byEnv = new ArrayList<>();
            if (p.sensorsFresh) {
                Map<Long, List<Row>> rules = RiskEngine.rulesByPest(c);
                for (Long id : candidates.isEmpty() ? rules.keySet() : candidates) {
                    List<Row> r = rules.get(id);
                    Double fit = r == null ? null : RiskEngine.envFit(r, in, new ArrayList<>());
                    if (fit != null) byEnv.add(new long[]{id, Math.round(fit * 1000)});
                }
                Collections.sort(byEnv, (a, b) -> Long.compare(b[1], a[1]));
            }
            List<Long> evaluate = new ArrayList<>();
            for (int i = 0; i < Math.min(6, byEnv.size()); i++) evaluate.add(byEnv.get(i)[0]);
            for (Long id : counted) if (candidates.isEmpty() || candidates.contains(id)) if (!evaluate.contains(id)) evaluate.add(id);
            for (Long id : evaluate) {
                RiskEngine.Result r = RiskEngine.evaluate(c, id, in);
                if ("Insufficient data".equals(r.level)) continue;
                if (p.risk == null || rank(r.level) > rank(p.risk.level) || (rank(r.level) == rank(p.risk.level) && r.score > p.risk.score)) p.risk = r;
            }
            p.riskBasis = (p.sensorsFresh ? "sensor reading " + ago(now - last.l("ts") * 1000) : "recent counts")
                    + (crops.isEmpty() ? " · all hosts" : " · " + crops.size() + (crops.size() == 1 ? " crop" : " crops") + " in use");
        }
        if (p.risk != null && rank(p.risk.level) >= 2)
            p.actions.add(new Action(rank(p.risk.level) >= 3 ? 0 : 2, "⚠", p.risk.level + " risk: " + p.risk.pestName,
                    p.risk.advice, p.risk.level, PredictionActivity.class, 0));

        // ---------- alerts ----------
        p.openAlerts = (int) TodayRepo.openAlerts(c);
        Row alert = TodayRepo.newestOpenAlert(c);
        if (alert != null) {
            String lv = alert.s("level").toLowerCase(java.util.Locale.ROOT);
            p.actions.add(new Action(lv.equals("critical") ? 1 : lv.equals("high") ? 3 : 6, "🔔",
                    p.openAlerts == 1 ? alert.s("title") : p.openAlerts + " unread alerts · " + alert.s("title"),
                    alert.s("source") + " · " + Ui.time(alert.l("created_at")), alert.s("level"), AlertsActivity.class, 0));
        }

        // ---------- scouting follow-ups ----------
        List<Row> fu = TodayRepo.overdueFollowups(c);
        p.followupsOverdue = fu.size();
        for (Row r : fu) {
            long days = Math.max(1, (now - r.l("followup_date")) / TodayRepo.DAY);
            String where = r.has("field") ? r.s("field") : r.has("crop") ? r.s("crop") : "a field";
            p.actions.add(new Action(r.s("risk_level").matches("(?i)high|critical") ? 2 : 4, "📋", "Re-scout " + where,
                    "Follow-up was due " + days + (days == 1 ? " day ago" : " days ago") + (r.has("risk_level") ? " · last risk " + r.s("risk_level") : ""),
                    r.s("risk_level"), ScreeningDetailActivity.class, r.l("id")));
        }

        // ---------- treatments ----------
        List<Row> due = TodayRepo.treatmentsDue(c);
        p.treatmentsDue = due.size();
        for (Row r : due) {
            boolean late = r.l("planned_date") > 0 && r.l("planned_date") < now - TodayRepo.DAY;
            p.actions.add(new Action(late ? 3 : 4, "🧴", "Apply " + label(r) + (r.has("pest") ? " against " + r.s("pest") : ""),
                    r.l("planned_date") > 0 ? (late ? "Planned for " : "Planned for today · ") + Ui.date(r.l("planned_date")) : "No date planned",
                    late ? "High" : "Moderate", TreatmentsActivity.class, r.l("id")));
        }
        for (Row r : TodayRepo.treatmentsToEvaluate(c))
            p.actions.add(new Action(5, "📉", "Evaluate " + label(r), "Applied " + Ui.date(r.l("applied_date")) + (r.has("pest") ? " · " + r.s("pest") : "") + ": record the pest level after treatment",
                    "Moderate", TreatmentsActivity.class, r.l("id")));
        for (Row r : TodayRepo.phiRunning(c)) {
            long until = r.l("applied_date") + r.l("phi_days") * TodayRepo.DAY;
            p.actions.add(new Action(7, "⏳", "No harvest before " + Ui.date(until),
                    "Pre-harvest interval of " + label(r) + (r.has("field") ? " · " + r.s("field") : r.has("crop") ? " · " + r.s("crop") : ""),
                    "Low", TreatmentsActivity.class, r.l("id")));
        }

        // ---------- expert reviews ----------
        p.pendingReviews = (int) TodayRepo.pendingReviews(c);
        if (p.pendingReviews > 0)
            p.actions.add(new Action(6, "🧑‍🔬", p.pendingReviews + (p.pendingReviews == 1 ? " diagnosis waits" : " diagnoses wait") + " for expert verification",
                    "Preliminary results must be confirmed before acting on them", "Moderate", ExpertReviewActivity.class, 0));

        // ---------- sensors ----------
        List<Row> gws = TodayRepo.gateways(c);
        if (!gws.isEmpty() && !p.sensorsFresh) {
            long seen = gws.get(0).l("last_seen");
            p.actions.add(new Action(8, "📡", "Sensors are offline", seen > 0 ? "Last data " + ago(now - seen) + ". Connect the gateway for live conditions." : "Connect the gateway for live conditions.",
                    "Low", SensorActivity.class, 0));
        }
        if (p.actions.isEmpty() && crops.isEmpty())
            p.actions.add(new Action(9, "🌱", "Start a scouting round", "Record a field, its crop and what you see: GPI then plans your day from it.",
                    "Low", ScreeningActivity.class, 0));

        Collections.sort(p.actions, (a, b) -> Integer.compare(a.priority, b.priority));
        return p;
    }

    static int rank(String level) {
        if (level == null) return 0;
        switch (level) {
            case "Critical": return 4;
            case "High": return 3;
            case "Moderate": return 2;
            case "Low": return 1;
            default: return 0;
        }
    }

    private static Double num(Row r, String k) {
        double d = r.d(k);
        return Double.isNaN(d) ? null : d;
    }

    private static String label(Row r) {
        return r.has("product") ? r.s("product") : r.has("method_type") ? r.s("method_type") + " treatment" : "treatment";
    }

    static String ago(long ms) {
        long m = ms / 60000;
        if (m < 1) return "just now";
        if (m < 60) return m + " min ago";
        long h = m / 60;
        if (h < 48) return h + " h ago";
        return (h / 24) + " days ago";
    }
}
