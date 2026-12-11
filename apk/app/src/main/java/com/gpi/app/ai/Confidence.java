package com.gpi.app.ai;

import java.util.List;

/** DEC-20 confidence rules. Thresholds can be overridden per model in metadata.json. */
public final class Confidence {
    private Confidence() {}

    public static final String LIKELY = "Likely", POSSIBLE = "Possible, please verify", UNKNOWN = "Unknown";

    public static String level(List<ModelRegistry.Prediction> p, float likely, float margin, float possible) {
        if (p == null || p.isEmpty()) return UNKNOWN;
        ModelRegistry.Prediction top = p.get(0);
        if ("other".equalsIgnoreCase(top.label) || "not_a_pest".equalsIgnoreCase(top.label)) return UNKNOWN;
        float second = p.size() > 1 ? p.get(1).confidence : 0f;
        if (top.confidence >= likely && top.confidence - second >= margin) return LIKELY;
        if (top.confidence >= possible) return POSSIBLE;
        return UNKNOWN;
    }

    public static String level(List<ModelRegistry.Prediction> p) { return level(p, 0.80f, 0.20f, 0.50f); }
}
