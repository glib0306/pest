package com.gpi.app.logic;

import android.content.Context;

import com.gpi.app.core.Db;
import com.gpi.app.core.I18n;
import com.gpi.app.core.Row;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Published disease warning rules that use rainfall or leaf wetness (DEC-65, GPI-DOC-12 §10 item 5).
 *
 * <p>Only rules published by an extension service or in the literature are implemented, with their source named
 * on screen. GPI does not invent a rule and does not fill a published rule's missing input with a guess: when an
 * input is missing the rule reports "not enough data" and says which input it needs.
 *
 * <p>A warning is a monitoring aid, not a treatment decision, and none of these rules has been validated by GPI
 * in the user's own region.
 */
public final class WarningRules {
    private WarningRules() {}

    /** One rule's answer for the organism being predicted. */
    public static final class Warning {
        /** Rule name as published, e.g. "Hutton criteria". */
        public final String name;
        /** true = the rule's conditions are met, false = not met, null = not enough data. */
        public final Boolean met;
        /** What the rule found, in the user's words. */
        public final String detail;
        /** Where the rule comes from, shown with the result. */
        public final String source;
        Warning(String name, Boolean met, String detail, String source) {
            this.name = name; this.met = met; this.detail = detail; this.source = source;
        }
    }

    /** Inputs these rules need beyond the common ones; all optional. */
    public static final class Weather {
        /** Rainfall in the last 24 hours (mm). */
        public Double rainMm;
        /** Hours of continuous leaf wetness in the current or latest wet period. */
        public Double wetHours;
        /** Mean air temperature during that wet period (°C); the current temperature is used when it is not given. */
        public Double wetTempC;
        /** Shoot length (cm), for the grape 3-10 rule. */
        public Double shootCm;
    }

    /**
     * Every published rule that applies to this organism, by its scientific name.
     * Returns an empty list when no published rule is implemented for it.
     */
    public static List<Warning> forPest(Context c, String scientificName, Double tempC, Weather w, Long fieldId) {
        List<Warning> out = new ArrayList<>();
        if (scientificName == null) return out;
        String n = scientificName.toLowerCase(Locale.US);
        if (n.startsWith("phytophthora infestans")) out.add(hutton(c, fieldId));
        if (n.startsWith("plasmopara viticola")) out.add(threeTen(c, tempC, w));
        if (n.startsWith("venturia inaequalis")) out.add(mills(c, tempC, w));
        return out;
    }

    /** True when at least one rule is implemented for this organism. */
    public static boolean has(String scientificName) {
        if (scientificName == null) return false;
        String n = scientificName.toLowerCase(Locale.US);
        return n.startsWith("phytophthora infestans") || n.startsWith("plasmopara viticola") || n.startsWith("venturia inaequalis");
    }

    // ------------------------------------------------------------------ potato late blight

    static final String HUTTON_SRC = "Hutton criteria, AHDB Potatoes national warning system for Great Britain (2017), from Dancey, Skelsey and Cooke, James Hutton Institute. Replaced the Smith Period.";

    /**
     * Hutton criteria: two consecutive days, each with a minimum air temperature of 10 °C and at least six hours
     * with a relative humidity of 90 % or more.
     *
     * <p>GPI reads these from the stored sensor readings of the last three days, so it needs a connected sensor:
     * typed-in conditions are a single moment and cannot show six hours. An hour counts as humid when a reading in
     * that hour is at 90 % or more, so a gap in the readings lowers the count rather than raising it.
     */
    /** Hours of readings a day needs before GPI judges it; a day measured in part could hide humid hours. */
    static final int MIN_COVERAGE = 20;

    static Warning hutton(Context c, Long fieldId) {
        long now = System.currentTimeMillis(), dayMs = 86400000L;
        List<Row> rows = Db.get(c).rows("SELECT ts, temp_c, rh FROM sensor_readings WHERE ts>=? AND temp_c IS NOT NULL AND rh IS NOT NULL ORDER BY ts", now - 4 * dayMs);
        // local calendar days, so "day" means the user's day and not a UTC day
        java.util.Map<Long, double[]> minT = new java.util.TreeMap<>();               // day -> {lowest temperature}
        java.util.Map<Long, java.util.Set<Long>> humid = new java.util.TreeMap<>();   // day -> hours with RH >= 90
        java.util.Map<Long, java.util.Set<Long>> seen = new java.util.TreeMap<>();    // day -> hours with any reading
        java.util.TimeZone tz = java.util.TimeZone.getDefault();
        for (Row r : rows) {
            long ts = r.l("ts"), local = ts + tz.getOffset(ts), day = local / dayMs, hour = local / 3600000L;
            double t = r.d("temp_c"), h = r.d("rh");
            double[] m = minT.get(day);
            if (m == null) minT.put(day, new double[]{t}); else m[0] = Math.min(m[0], t);
            java.util.Set<Long> s = seen.get(day);
            if (s == null) seen.put(day, s = new java.util.HashSet<Long>());
            s.add(hour);
            if (h >= 90) {
                java.util.Set<Long> hs = humid.get(day);
                if (hs == null) humid.put(day, hs = new java.util.HashSet<Long>());
                hs.add(hour);
            }
        }
        // the two most recent whole days: today is still running, so it is never judged
        long today = (now + tz.getOffset(now)) / dayMs;
        long d2 = today - 1, d1 = today - 2;
        int cov1 = seen.containsKey(d1) ? seen.get(d1).size() : 0, cov2 = seen.containsKey(d2) ? seen.get(d2).size() : 0;
        if (cov1 < MIN_COVERAGE || cov2 < MIN_COVERAGE)
            return new Warning("Hutton criteria", null,
                    I18n.tr(c, "Not enough data: this rule needs hourly temperature and humidity from a connected sensor over the last two whole days.")
                    + String.format(Locale.US, " %s %d h, %s %d h.", I18n.tr(c, "Measured the day before yesterday"), cov1, I18n.tr(c, "yesterday"), cov2),
                    HUTTON_SRC);
        boolean met = true;
        StringBuilder sb = new StringBuilder();
        java.text.SimpleDateFormat fmt = new java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US);
        for (long d : new long[]{d1, d2}) {
            int hrs = humid.containsKey(d) ? humid.get(d).size() : 0;
            double lo = minT.get(d)[0];
            met &= lo >= 10 && hrs >= 6;
            sb.append(sb.length() == 0 ? "" : " ")
              .append(String.format(Locale.US, "%s: %s %.1f °C, %d h ≥ 90 %% RH.", fmt.format(new java.util.Date(d * dayMs - tz.getRawOffset())), I18n.tr(c, "lowest"), lo, hrs));
        }
        String verdict = met
                ? I18n.tr(c, "Both days meet the criteria: a blight risk period. Check the crop and your region's blight warnings.")
                : I18n.tr(c, "The last two whole days do not both meet the criteria (10 °C lowest and 6 h at 90 % RH or more).");
        return new Warning("Hutton criteria", met, verdict + " " + sb, HUTTON_SRC);
    }

    // ------------------------------------------------------------------ grape downy mildew

    static final String TEN_SRC = "The 3-10 (10:10:24) rule for primary infection, as published by extension services, for example Department of Primary Industries and Regional Development, Western Australia, \"Downy mildew of grapevines\", and Michigan State University Extension.";

    /** 3-10 rule: shoots at least 10 cm, air temperature above 10 °C, and 10 mm of rain within 24 hours. */
    static Warning threeTen(Context c, Double tempC, Weather w) {
        Double rain = w == null ? null : w.rainMm, shoot = w == null ? null : w.shootCm;
        List<String> missing = new ArrayList<>();
        if (rain == null) missing.add(I18n.tr(c, "rainfall in the last 24 h"));
        if (tempC == null) missing.add(I18n.tr(c, "air temperature"));
        if (shoot == null) missing.add(I18n.tr(c, "shoot length"));
        if (!missing.isEmpty()) {
            StringBuilder m = new StringBuilder();
            for (String s : missing) m.append(m.length() == 0 ? "" : I18n.zh(c) ? "、" : ", ").append(s);
            return new Warning("3-10 rule", null, I18n.tr(c, "Not enough data. This rule needs: ") + m + ".", TEN_SRC);
        }
        boolean met = shoot >= 10 && tempC > 10 && rain >= 10;
        String detail = String.format(Locale.US, "%s %.0f cm (≥ 10), %s %.1f °C (> 10), %s %.1f mm (≥ 10).",
                I18n.tr(c, "Shoots"), shoot, I18n.tr(c, "temperature"), tempC, I18n.tr(c, "rain in 24 h"), rain);
        return new Warning("3-10 rule", met, detail + " " + I18n.tr(c, met
                ? "All three conditions are met: a primary infection is possible. Not every such period leads to infection."
                : "Not all three conditions are met."), TEN_SRC);
    }

    // ------------------------------------------------------------------ apple scab

    static final String MILLS_SRC = "Revised Mills table, minimum wetting hours for ascospore infection. OMAFRA, \"Relationship of temperature and moisture to apple scab infection\", adapted from Stensvand et al. 1997 (Phytopathology 87:1046-1053) and Carisse 2006 (AAFC 10203E).";

    /** Average temperature (°C) during the wet period, and the hours of wetting it needs for infection. */
    static final double[][] MILLS = {
        {1, 40}, {2, 34}, {3, 30}, {4, 27}, {5, 21}, {6, 18}, {7, 15}, {8, 13}, {9, 12}, {10, 11},
        {11, 9}, {12, 8}, {13, 8}, {14, 7}, {15, 7}, {15.5, 6.5}, {16, 6}, {24, 6}, {25, 8}, {25.5, 10}
    };

    /** Wetting hours the table asks for at this average temperature; NaN outside the table (below 1 °C, above 25.5 °C). */
    public static double millsHours(double avgTempC) {
        if (avgTempC < 1 || avgTempC > 25.5) return Double.NaN;
        double best = Double.NaN, bestT = -999;
        for (double[] row : MILLS) if (row[0] <= avgTempC && row[0] > bestT) { bestT = row[0]; best = row[1]; }
        return best;
    }

    /** Apple scab: hours of leaf wetness against the revised Mills table at the wet period's average temperature. */
    static Warning mills(Context c, Double tempC, Weather w) {
        Double hours = w == null ? null : w.wetHours;
        Double avg = w == null || w.wetTempC == null ? tempC : w.wetTempC;
        if (hours == null || avg == null)
            return new Warning("Revised Mills table", null,
                    I18n.tr(c, "Not enough data. This rule needs the hours of continuous leaf wetness and the average temperature during that wet period."), MILLS_SRC);
        double need = millsHours(avg);
        if (Double.isNaN(need))
            return new Warning("Revised Mills table", null,
                    String.format(Locale.US, "%.1f °C ", avg) + I18n.tr(c, "is outside the table (1–25.5 °C), so it gives no answer."), MILLS_SRC);
        boolean met = hours >= need;
        String detail = String.format(Locale.US, "%s %.1f h, %s %.1f h %s %.1f °C.",
                I18n.tr(c, "Leaf wetness"), hours, I18n.tr(c, "the table asks for"), need, I18n.tr(c, "at an average of"), avg);
        return new Warning("Revised Mills table", met, detail + " " + I18n.tr(c, met
                ? "An infection period: ascospores can infect. Lesions appear days later."
                : "Below the hours needed for infection at this temperature."), MILLS_SRC);
    }
}
