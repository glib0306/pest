package com.gpi.app.ai;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static com.gpi.app.ai.ConfidenceTest.p;
import static org.junit.Assert.assertEquals;

/** Combining several photos (DEC-64) and several species models. */
public class ModelRegistryMathTest {
    private static final float EPS = 1e-6f;

    @Test public void meanAveragesOverPhotosAndSortsByConfidence() {
        List<List<ModelRegistry.Prediction>> per = Arrays.asList(p("a", 0.6, "b", 0.4), p("b", 0.8, "a", 0.2));
        List<ModelRegistry.Prediction> m = ModelRegistry.mean(per);
        assertEquals("b", m.get(0).label);
        assertEquals(0.6f, m.get(0).confidence, EPS);
        assertEquals(0.4f, m.get(1).confidence, EPS);
    }

    @Test public void labelMissingFromOnePhotoCountsAsZeroThere() {
        List<ModelRegistry.Prediction> m = ModelRegistry.mean(Arrays.asList(p("a", 0.9), p("b", 0.9)));
        assertEquals(0.45f, m.get(0).confidence, EPS);
        assertEquals(0.45f, m.get(1).confidence, EPS);
    }

    @Test public void agreeingCountsPhotosWhoseTopMatchesTheCombinedTop() {
        List<List<ModelRegistry.Prediction>> per = Arrays.asList(p("a", 0.9, "b", 0.1), p("a", 0.6, "b", 0.4), p("b", 0.7, "a", 0.3));
        List<ModelRegistry.Prediction> m = ModelRegistry.mean(per);
        assertEquals("a", m.get(0).label);
        assertEquals(2, ModelRegistry.agreeing(per, m));
        assertEquals(0, ModelRegistry.agreeing(per, ModelRegistry.mean(Arrays.<List<ModelRegistry.Prediction>>asList())));
    }

    @Test public void mergeSpeciesKeepsTheBestScorePerLabelAndTheSmallestBackground() {
        List<ModelRegistry.Prediction> m = ModelRegistry.mergeSpecies(Arrays.asList(
                p("APHIGO", 0.5, "other", 0.5), p("APHIGO", 0.3, "TETRUR", 0.6, "other", 0.1)));
        float aphigo = Float.NaN, tetrur = Float.NaN, other = Float.NaN;
        for (ModelRegistry.Prediction x : m) {
            if (x.label.equals("APHIGO")) aphigo = x.confidence;
            if (x.label.equals("TETRUR")) tetrur = x.confidence;
            if (x.label.equals("other")) other = x.confidence;
        }
        assertEquals(0.5f, aphigo, EPS);
        assertEquals(0.6f, tetrur, EPS);
        assertEquals(0.1f, other, EPS);   // one model recognised the photo, so "other" is the lower of the two
    }
}
