package com.gpi.app.ai;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;

/** Confidence words (DEC-20) and the cap for models not validated on field photos. */
public class ConfidenceTest {
    static List<ModelRegistry.Prediction> p(Object... labelConf) {
        List<ModelRegistry.Prediction> out = new ArrayList<>();
        for (int i = 0; i + 1 < labelConf.length; i += 2)
            out.add(new ModelRegistry.Prediction((String) labelConf[i], ((Number) labelConf[i + 1]).floatValue()));
        return out;
    }

    @Test public void emptyOrNullIsUnknown() {
        assertEquals(Confidence.UNKNOWN, Confidence.level(null));
        assertEquals(Confidence.UNKNOWN, Confidence.level(Collections.<ModelRegistry.Prediction>emptyList()));
    }

    @Test public void likelyNeedsHighScoreAndClearMargin() {
        assertEquals(Confidence.LIKELY, Confidence.level(p("a", 0.85, "b", 0.10)));
        assertEquals(Confidence.LIKELY, Confidence.level(p("a", 0.80, "b", 0.60)));       // exactly on both thresholds
        assertEquals(Confidence.POSSIBLE, Confidence.level(p("a", 0.85, "b", 0.70)));     // margin 0.15 < 0.20
        assertEquals(Confidence.POSSIBLE, Confidence.level(p("a", 0.79, "b", 0.01)));     // below 0.80
        assertEquals(Confidence.LIKELY, Confidence.level(p("a", 0.95)));                  // no runner-up
    }

    @Test public void possibleAndUnknownByScore() {
        assertEquals(Confidence.POSSIBLE, Confidence.level(p("a", 0.50, "b", 0.40)));
        assertEquals(Confidence.UNKNOWN, Confidence.level(p("a", 0.49, "b", 0.40)));
    }

    @Test public void backgroundAnswerIsAlwaysUnknown() {
        for (String bg : Arrays.asList("other", "not_a_pest", "NOT_A_LEAF"))
            assertEquals(bg, Confidence.UNKNOWN, Confidence.level(p(bg, 0.99, "a", 0.01)));
    }

    @Test public void customThresholdsFromMetadata() {
        assertEquals(Confidence.LIKELY, Confidence.level(p("a", 0.70, "b", 0.20), 0.70f, 0.30f, 0.40f));
        assertEquals(Confidence.UNKNOWN, Confidence.level(p("a", 0.35), 0.70f, 0.30f, 0.40f));
    }

    @Test public void unvalidatedModelNeverSaysLikely() {
        assertEquals(Confidence.POSSIBLE, Confidence.cap(Confidence.LIKELY, false));
        assertEquals(Confidence.LIKELY, Confidence.cap(Confidence.LIKELY, true));
        assertEquals(Confidence.UNKNOWN, Confidence.cap(Confidence.UNKNOWN, false));
        assertEquals(Confidence.POSSIBLE, Confidence.level(p("a", 0.95, "b", 0.01), false));
    }
}
