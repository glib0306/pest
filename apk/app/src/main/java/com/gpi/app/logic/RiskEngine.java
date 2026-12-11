package com.gpi.app.logic;

import android.content.Context;

import com.gpi.app.core.Db;
import com.gpi.app.core.Row;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Rule-based pest risk estimate (SRS 4.6, DEC-22).
 * Combines environmental rules per pest with recent screening counts and reports the data quality.
 * All seeded rules are DRAFT, so results are monitoring guidance only.
 */
public final class RiskEngine {
    private RiskEngine() {}

    public static class Inputs {
        public Double temp, rh, soil, light;
        public boolean sensorFresh;
        public String envSource = "manual";
        public Long fieldId, cropId, varietyId;
        public int periodDays = 7;
    }

    /**
     * Share (0..1) of the weighted environmental rules of an organism met by the inputs,
     * or null when no rule could be evaluated. Evidence lines are appended to {@code evidence}.
     */
    public static Double envFit(Context c, long pestId, Inputs in, List<String> evidence) {
        double wMet = 0, wEval = 0;
        int rules = 0;
        for (Row rule : Db.get(c).rows("SELECT * FROM prediction_models WHERE pest_id=?", pestId)) {
            rules++;
            Double v = value(in, rule.s("param"));
            String name = paramName(rule.s("param"));
            String range = Ui2.range(rule.d("min_v"), rule.d("max_v"), unit(rule.s("param")));
            if (v == null) { if (evidence != null) evidence.add("• " + name + " " + range + ": no data"); continue; }
            double w = rule.d("weight");
            if (Double.isNaN(w)) w = 1;
            wEval += w;
            boolean met = v >= rule.d("min_v") && v <= rule.d("max_v");
            if (met) wMet += w;
            if (evidence != null) evidence.add((met ? "• Favourable: " : "• Not favourable: ") + name + " " + String.format(Locale.US, "%.1f", v) + unit(rule.s("param")) + " (rule " + range + ")");
        }
        if (rules == 0 && evidence != null) evidence.add("• No environmental rule for this organism yet.");
        return wEval > 0 ? wMet / wEval : null;
    }

    /** Multiplier for a recorded variety reaction (resistant varieties lower the risk). */
    public static double reactionFactor(String reaction) {
        if (reaction == null) return 1.0;
        String r = reaction.toLowerCase(Locale.US);
        if (r.contains("immune")) return 0.3;
        if (r.contains("moderately resistant") || r.contains("tolerant")) return 0.8;
        if (r.contains("resistant")) return 0.6;
        if (r.contains("highly susceptible")) return 1.2;
        if (r.contains("susceptible")) return 1.1;
        return 1.0;
    }

    public static class Result {
        public long pestId;
        public String pestName, commonName;
        public String level;
        public double score;
        public String confidence;
        public String trend = "Unknown";
        public String outbreak;
        public String advice;
        public boolean draft = true;
        public List<String> evidence = new ArrayList<>();
    }

    public static Result evaluate(Context c, long pestId, Inputs in) {
        Db db = Db.get(c);
        Result r = new Result();
        r.pestId = pestId;
        Row p = db.row("SELECT p.scientific_name, (SELECT group_concat(name,' · ') FROM (SELECT name FROM pest_names n WHERE n.pest_id=p.id AND n.is_primary=1 ORDER BY n.language)) cn FROM pests p WHERE p.id=?", pestId);
        r.pestName = p == null ? "?" : p.s("scientific_name");
        r.commonName = p == null ? "" : p.s("cn");

        // 1. environmental rules (sensor or manual conditions)
        Double env = envFit(c, pestId, in, r.evidence);

        // 2. recent population from screening
        Double pop = null;
        List<Row> counts = db.rows(
            "SELECT pc.count, pc.threshold, s.started_at FROM pest_counts pc JOIN screening_records s ON s.id=pc.screening_id " +
            "WHERE pc.pest_id=? " + (in.fieldId != null ? "AND s.field_id=" + in.fieldId + " " : "") +
            "ORDER BY s.started_at DESC LIMIT 3", pestId);
        if (!counts.isEmpty()) {
            Row last = counts.get(0);
            double thr = last.d("threshold");
            if (!Double.isNaN(thr) && thr > 0) {
                double ratio = last.d("count") / thr;
                pop = Math.min(1.0, ratio);
                r.evidence.add(String.format(Locale.US, "• Last count %.1f vs action threshold %.1f (%.0f%%)", last.d("count"), thr, ratio * 100));
            } else {
                pop = last.d("count") > 0 ? 0.4 : 0.0;
                r.evidence.add(String.format(Locale.US, "• Last count %.1f (no threshold recorded)", last.d("count")));
            }
            if (counts.size() >= 2) {
                double a = counts.get(0).d("count"), b = counts.get(1).d("count");
                r.trend = a > b * 1.2 ? "Increasing" : a < b * 0.8 ? "Decreasing" : "Stable";
            }
        } else {
            r.evidence.add("• No screening counts recorded for this pest" + (in.fieldId != null ? " in this field." : "."));
        }

        // 3. combine
        if (env != null && pop != null) r.score = 0.6 * env + 0.4 * pop;
        else if (env != null) r.score = env * 0.85;
        else if (pop != null) r.score = pop;
        else r.score = 0;
        if ("Increasing".equals(r.trend)) r.score = Math.min(1, r.score + 0.1);

        // 3b. variety resistance
        if (in.varietyId != null) {
            Row vr = db.row("SELECT r.reaction, v.name FROM variety_reactions r JOIN varieties v ON v.id=r.variety_id WHERE r.variety_id=? AND r.pest_id=?", in.varietyId, pestId);
            if (vr != null) {
                double f = reactionFactor(vr.s("reaction"));
                r.score = Math.max(0, Math.min(1, r.score * f));
                r.evidence.add("• Variety " + vr.s("name") + ": " + vr.s("reaction") + String.format(Locale.US, " (risk × %.1f)", f));
            } else {
                r.evidence.add("• No resistance record for the selected variety: treated as susceptible.");
            }
        }

        if (env == null && pop == null) r.level = "Insufficient data";
        else if (r.score >= 0.75 && pop != null && pop >= 1.0) r.level = "Critical";
        else if (r.score >= 0.5) r.level = "High";
        else if (r.score >= 0.25) r.level = "Moderate";
        else r.level = "Low";

        // 4. data quality
        int have = 0, total = 5;
        if (in.temp != null) have++;
        if (in.rh != null) have++;
        if (in.soil != null) have++;
        if (!counts.isEmpty()) have++;
        if (in.sensorFresh) have++;
        r.confidence = have >= 4 ? "High" : have >= 2 ? "Medium" : "Low";
        r.evidence.add("• Data quality: " + have + " of " + total + " inputs (temperature, humidity, soil, recent counts, fresh sensor data).");

        r.outbreak = ("High".equals(r.level) || "Critical".equals(r.level)) && "Increasing".equals(r.trend)
                ? "Possible within the next " + in.periodDays + " days" : "Not indicated by current data";
        switch (r.level) {
            case "Critical": r.advice = "Inspect fields now. Action threshold is exceeded: choose control options under IPM, non-chemical first, then registered products only."; break;
            case "High": r.advice = "Increase scouting to every 2–3 days, check traps and economic thresholds before acting."; break;
            case "Moderate": r.advice = "Scout weekly and keep traps serviced. Conditions are partly favourable."; break;
            case "Low": r.advice = "Routine monitoring. Conditions are not favourable at present."; break;
            default: r.advice = "Record a screening or connect sensors to obtain an estimate.";
        }
        return r;
    }

    static Double value(Inputs in, String param) {
        switch (param) {
            case "temp": return in.temp;
            case "rh": return in.rh;
            case "soil": return in.soil;
            case "light": return in.light;
            default: return null;
        }
    }

    static String paramName(String p) {
        switch (p) {
            case "temp": return "Temperature";
            case "rh": return "Humidity";
            case "soil": return "Soil moisture";
            case "light": return "Light index";
            default: return p;
        }
    }

    static String unit(String p) {
        switch (p) {
            case "temp": return " °C";
            case "rh": case "soil": case "light": return " %";
            default: return "";
        }
    }

    /** Small formatting helper kept local to the logic package. */
    static final class Ui2 {
        static String range(double a, double b, String unit) {
            return String.format(Locale.US, "%.0f–%.0f%s", a, b, unit);
        }
    }
}
