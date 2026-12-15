package com.gpi.app.logic;

/**
 * Screening assessment (SRS 5): combines counts against user-entered regional action thresholds
 * and visible damage severity into an infestation level 0-5 and a risk word. Level 0 = no visible symptoms and no
 * pest recorded (AgriGuard SRS §3.2 scale 0–5; DEC-63).
 */
public final class Assessment {
    private Assessment() {}

    public static int damageLevel(double pct) {
        if (Double.isNaN(pct) || pct <= 0) return 0;     // nothing visible
        if (pct < 5) return 1;
        if (pct < 15) return 2;
        if (pct < 30) return 3;
        if (pct < 50) return 4;
        return 5;
    }

    public static String damageWord(double pct) {
        String[] w = {"None", "Trace", "Light", "Moderate", "Severe", "Very severe"};
        return w[damageLevel(pct)];
    }

    /** ratio = average count per sampling unit / action threshold. */
    public static int countLevel(double ratio) {
        if (Double.isNaN(ratio)) return 0;
        if (ratio < 0.5) return 1;
        if (ratio < 1.0) return 2;
        if (ratio < 1.5) return 3;
        if (ratio < 3.0) return 4;
        return 5;
    }

    public static String risk(int level) {
        switch (level) {
            case 5: return "Critical";
            case 4: return "High";
            case 3: return "Moderate";
            default: return "Low";
        }
    }

    public static String levelWord(int level) {
        String[] w = {"No visible symptoms (0)", "Very low (1)", "Low (2)", "Moderate (3)", "High (4)", "Very high (5)"};
        return level >= 0 && level <= 5 ? w[level] : "—";
    }

    /** A stored level: NULL (older or incomplete records) is "—", never read as level 0. */
    public static String levelWord(com.gpi.app.core.Row r, String col) {
        return r.has(col) ? levelWord(r.i(col)) : "—";
    }

    /**
     * Level from damage and count levels. 0 only when nothing is visible and no pest was recorded: a pest seen
     * without an action threshold is still at least level 1.
     */
    public static int combine(int damageLevel, int countLevel, boolean anyPestRecorded) {
        int l = Math.max(damageLevel, countLevel);
        return l == 0 && anyPestRecorded ? 1 : l;
    }
}
