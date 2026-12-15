package com.gpi.app.logic;

import android.content.Context;

import com.gpi.app.core.Db;
import com.gpi.app.core.Row;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Rule-based pest risk estimate (SRS 4.6, DEC-22).
 * Combines environmental rules per pest with recent screening counts and photo measurements (leaf damage,
 * trap counts, weed cover) and reports the data quality.
 * All seeded rules are DRAFT, so results are monitoring guidance only.
 */
public final class RiskEngine {
    private RiskEngine() {}

    public static class Inputs {
        public Double temp, rh, soil, light;
        public boolean sensorFresh;
        public String envSource = "manual";
        /** Rainfall, leaf wetness and shoot length for the published warning rules (DEC-65); not used by the seeded rules. */
        public WarningRules.Weather weather = new WarningRules.Weather();
        public Long fieldId, cropId, varietyId;
        /** Used only when fieldId is null: limits screening counts to the fields of this farm. */
        public Long farmId;
        public int periodDays = 7;
    }

    /**
     * Share (0..1) of the weighted environmental rules of an organism met by the inputs,
     * or null when no rule could be evaluated. Evidence lines are appended to {@code evidence}.
     */
    public static Double envFit(Context c, long pestId, Inputs in, List<String> evidence) {
        return envFit(Db.get(c).rows("SELECT * FROM prediction_models WHERE pest_id=?", pestId), in, evidence);
    }

    /** As above, for rules already loaded (see {@link #rulesByPest}). */
    public static Double envFit(List<Row> rules, Inputs in, List<String> evidence) {
        double wMet = 0, wEval = 0;
        if (rules == null || rules.isEmpty()) {
            if (evidence != null) evidence.add("• No environmental rule for this organism yet.");
            return null;
        }
        for (Row rule : rules) {
            String param = rule.s("param");
            Double v = value(in, param);
            double lo = rule.d("min_v"), hi = rule.d("max_v");
            String name = paramName(param);
            String range = Ui2.range(lo, hi, unit(param));
            if (v == null || Double.isNaN(v)) { if (evidence != null) evidence.add("• " + name + " " + range + ": no data"); continue; }
            double w = rule.d("weight");
            if (Double.isNaN(w) || w < 0) w = 1;
            wEval += w;
            // a missing bound is open-ended
            boolean met = (Double.isNaN(lo) || v >= lo) && (Double.isNaN(hi) || v <= hi);
            if (met) wMet += w;
            if (evidence != null) evidence.add((met ? "• Favourable: " : "• Not favourable: ") + name + " " + String.format(Locale.US, "%.1f", v) + unit(param) + " (rule " + range + ")");
        }
        return wEval > 0 ? wMet / wEval : null;
    }

    /** Every environmental rule, grouped by organism, in one query. */
    public static android.util.LongSparseArray<List<Row>> rulesByPest(Context c) {
        android.util.LongSparseArray<List<Row>> out = new android.util.LongSparseArray<>();
        for (Row r : Db.get(c).rows("SELECT pest_id, param, min_v, max_v, weight FROM prediction_models ORDER BY pest_id, id")) {
            List<Row> l = out.get(r.l("pest_id"));
            if (l == null) out.put(r.l("pest_id"), l = new ArrayList<>());
            l.add(r);
        }
        return out;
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
        /** Published warning rules that apply to this organism (DEC-65); empty when none is implemented for it. */
        public List<WarningRules.Warning> warnings = new ArrayList<>();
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
        // 1b. published rules that use rainfall or leaf wetness. They are reported with their source and do not
        // change the score: no published source says how to weigh them against the draft environmental rules.
        r.warnings = WarningRules.forPest(c, r.pestName, in.temp, in.weather, in.fieldId);

        // 2. recent population from screening
        Double pop = null;
        // scope: one field; else every field of one farm (and the farm itself); else all records
        String countSql = "SELECT pc.count, pc.threshold, s.started_at FROM pest_counts pc JOIN screening_records s ON s.id=pc.screening_id " +
                "WHERE pc.pest_id=? AND pc.count IS NOT NULL " +
                (in.fieldId != null || in.farmId != null ? "AND s.field_id IN " + com.gpi.app.core.Locations.UNDER + " " : "") +
                "ORDER BY s.started_at DESC, pc.id DESC LIMIT 2";
        List<Row> counts = in.fieldId != null ? db.rows(countSql, pestId, in.fieldId)
                : in.farmId != null ? db.rows(countSql, pestId, in.farmId) : db.rows(countSql, pestId);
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
            r.evidence.add("• No screening counts recorded for this pest" + (in.fieldId != null ? " in this field." : in.farmId != null ? " on this farm." : "."));
        }

        // 2b. photo measurements of this organism (Field analysis), same scope, last MEASURE_DAYS days
        boolean measured = false;
        List<Object> args = new ArrayList<>();
        args.add(pestId);
        args.add(System.currentTimeMillis() - MEASURE_DAYS * 86400000L);
        String scope = "";
        // a field includes its plots, a farm its fields and plots
        if (in.fieldId != null) { scope = "AND field_id IN " + com.gpi.app.core.Locations.UNDER + " "; args.add(in.fieldId); }
        else if (in.farmId != null) { scope = "AND field_id IN " + com.gpi.app.core.Locations.UNDER + " "; args.add(in.farmId); }
        List<Row> ms = db.rows("SELECT kind, value, detail, created_at FROM field_measurements WHERE pest_id=? AND created_at>=? " + scope +
                "ORDER BY created_at DESC, id DESC", args.toArray());
        Row lastTrap = null, prevTrap = null, lastDamage = null, lastCover = null, lastSurvey = null;
        for (Row m : ms) {
            String k = m.s("kind");
            if ("trap".equals(k)) { if (lastTrap == null) lastTrap = m; else if (prevTrap == null) prevTrap = m; }
            else if ("damage".equals(k) && lastDamage == null) lastDamage = m;
            else if ("weed".equals(k) && lastCover == null) lastCover = m;
            else if ("survey".equals(k) && lastSurvey == null) lastSurvey = m;
        }
        if (lastTrap != null) {
            measured = true;
            double n = lastTrap.d("value"), days = exposureDays(lastTrap.s("detail"));
            double pt = n > 0 ? 0.4 : 0.0;                      // like a count without a threshold
            pop = pop == null ? pt : Math.max(pop, pt);
            r.evidence.add(String.format(Locale.US, "• Trap photo: %.0f insects", n) + (days > 0 ? String.format(Locale.US, " (%.1f per day)", n / days) : "") + ".");
            if ("Unknown".equals(r.trend) && prevTrap != null) {
                double a = perDay(lastTrap), b = perDay(prevTrap);
                r.trend = a > b * 1.2 ? "Increasing" : a < b * 0.8 ? "Decreasing" : "Stable";
            }
        }
        if (lastDamage != null) {
            measured = true;
            double d = lastDamage.d("value"), pd = Math.min(1.0, d / FULL_PERCENT);
            pop = pop == null ? pd : Math.max(pop, pd);
            r.evidence.add(String.format(Locale.US, "• Leaf damage photo: %.1f%% damaged area (pressure %.2f).", d, pd));
        }
        if (lastSurvey != null) {
            // graded field count: the severity index is used like a damage percentage; incidence is shown, not used as loss
            measured = true;
            double si = lastSurvey.d("value"), ps = Math.min(1.0, si / FULL_PERCENT);
            double inc = 0;
            try { inc = new org.json.JSONObject(lastSurvey.s("detail")).optDouble("incidence", 0); } catch (Exception ignored) { }
            pop = pop == null ? ps : Math.max(pop, ps);
            r.evidence.add(String.format(Locale.US, "• Field survey: incidence %.1f%%, severity index %.1f%% (pressure %.2f).", inc, si, ps));
        }
        if (lastCover != null) {
            measured = true;
            double d = lastCover.d("value"), pc = Math.min(1.0, d / FULL_PERCENT);
            pop = pop == null ? pc : Math.max(pop, pc);
            r.evidence.add(String.format(Locale.US, "• Weed cover photo: %.1f%% cover (pressure %.2f).", d, pc));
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
        if (!counts.isEmpty() || measured) have++;
        if (in.sensorFresh) have++;
        r.confidence = have >= 4 ? "High" : have >= 2 ? "Medium" : "Low";
        r.evidence.add("• Data quality: " + have + " of " + total + " inputs (temperature, humidity, soil, recent counts or photo measurements, fresh sensor data).");
        List<String> miss = new ArrayList<>();                  // say what is missing, not only how much
        if (in.temp == null) miss.add("air temperature");
        if (in.rh == null) miss.add("relative humidity");
        if (in.soil == null) miss.add("soil moisture");
        if (counts.isEmpty() && !measured) miss.add("recent counts or photo measurements");
        if (!in.sensorFresh) miss.add("fresh sensor data");
        if (!miss.isEmpty()) {
            StringBuilder m = new StringBuilder();
            for (String x : miss) m.append(m.length() == 0 ? "" : com.gpi.app.core.I18n.zh(c) ? "、" : ", ").append(com.gpi.app.core.I18n.tr(c, x));
            r.evidence.add(com.gpi.app.core.I18n.tr(c, "• Missing: ") + m + com.gpi.app.core.I18n.tr(c, ". The bundled rules do not use rainfall or leaf wetness; the published warning rules below do."));
        }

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

    /** Photo measurements older than this are not used. */
    static final int MEASURE_DAYS = 30;
    /** Damaged area or weed cover (%) that counts as full population pressure: "very severe" damage starts at 30 %. */
    static final double FULL_PERCENT = 30.0;

    /** Exposure days of a trap measurement, stored as "extra" in its detail JSON (0 when not entered). */
    static double exposureDays(String detail) {
        if (detail == null) return 0;
        try { return new org.json.JSONObject(detail).optDouble("extra", 0); } catch (Exception e) { return 0; }
    }

    static double perDay(Row trap) {
        double days = exposureDays(trap.s("detail"));
        return days > 0 ? trap.d("value") / days : trap.d("value");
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
            if (Double.isNaN(a) && Double.isNaN(b)) return "any";
            if (Double.isNaN(a)) return String.format(Locale.US, "≤ %.0f%s", b, unit);
            if (Double.isNaN(b)) return String.format(Locale.US, "≥ %.0f%s", a, unit);
            return String.format(Locale.US, "%.0f–%.0f%s", a, b, unit);
        }
    }
}
