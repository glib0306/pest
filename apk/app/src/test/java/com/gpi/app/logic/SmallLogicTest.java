package com.gpi.app.logic;

import com.gpi.app.core.Ui;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Smaller rules: match words, resistance classification, internal references and the speed-check median. */
public class SmallLogicTest {
    @Test public void detectMatchWords() {
        assertEquals("Strong match", DetectEngine.label(0.75));
        assertEquals("Good match", DetectEngine.label(0.5));
        assertEquals("Good match", DetectEngine.label(0.749));
        assertEquals("Possible", DetectEngine.label(0.3));
        assertEquals("Weak", DetectEngine.label(0.299));
    }

    @Test public void resistanceClassificationFollowsThePart() {
        assertEquals("HRAC", Resistance.systemFor("grass"));
        assertEquals("HRAC", Resistance.systemFor("broadleaf"));
        assertEquals("FRAC", Resistance.systemFor("fungus"));
        assertEquals("FRAC", Resistance.systemFor("bacterium"));
        assertEquals("IRAC", Resistance.systemFor("insect"));
        assertEquals("IRAC", Resistance.systemFor("mite"));
        assertEquals("IRAC", Resistance.systemFor("unknown category"));
    }

    @Test public void internalDecisionNumbersAreNotShown() {
        assertEquals("Use only registered products.", Ui.plain("Use only registered products (DEC-34)."));
        assertEquals("Text here", Ui.plain("Text (SRS 4.1, see log) here"));
        assertEquals("Keep (EPPO 2024)", Ui.plain("Keep (EPPO 2024)"));
        assertEquals("", Ui.plain(null));
    }

    @Test public void speedCheckReportsTheMedianAndRange() {
        SpeedCheck.Step s = new SpeedCheck.Step("x", new long[]{30, 10, 50, 20, 40});
        assertEquals(30, s.medianMs);
        assertEquals(10, s.minMs);
        assertEquals(50, s.maxMs);
    }
}
