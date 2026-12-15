package com.gpi.app.ai;

import java.util.List;

/** DEC-20 confidence rules. Thresholds can be overridden per model in metadata.json. */
public final class Confidence {
    private Confidence() {}

    public static final String LIKELY = "Likely", POSSIBLE = "Possible, please verify", UNKNOWN = "Unknown";

    public static String level(List<ModelRegistry.Prediction> p, float likely, float margin, float possible) {
        if (p == null || p.isEmpty()) return UNKNOWN;
        ModelRegistry.Prediction top = p.get(0);
        if ("other".equalsIgnoreCase(top.label) || "not_a_pest".equalsIgnoreCase(top.label) || "not_a_leaf".equalsIgnoreCase(top.label)) return UNKNOWN;
        float second = p.size() > 1 ? p.get(1).confidence : 0f;
        // the tolerance keeps a gap exactly on the margin on the "Likely" side, as in self-study's evaluate.py:
        // in float arithmetic 0.80 - 0.60 is 0.19999999, which would otherwise miss a margin of 0.20
        if (top.confidence >= likely && top.confidence - second >= margin - 1e-6f) return LIKELY;
        if (top.confidence >= possible) return POSSIBLE;
        return UNKNOWN;
    }

    public static String level(List<ModelRegistry.Prediction> p) { return level(p, 0.80f, 0.20f, 0.50f); }

    /**
     * A model not validated on real field photos never says "Likely": at most "Possible, please verify"
     * (metadata.json "validation": {"field": true} unlocks it; self-study: study.py validate).
     */
    public static String cap(String level, boolean fieldValidated) {
        return !fieldValidated && LIKELY.equals(level) ? POSSIBLE : level;
    }

    public static String level(List<ModelRegistry.Prediction> p, boolean fieldValidated) { return cap(level(p), fieldValidated); }
}
