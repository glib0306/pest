package com.gpi.app.logic;

import com.gpi.app.TestSupport;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

/** Screening scale 0-5 (SRS 5, DEC-63). */
public class AssessmentTest {
    @Test public void damageLevelBoundaries() {
        assertEquals(0, Assessment.damageLevel(0));
        assertEquals(0, Assessment.damageLevel(-1));
        assertEquals(0, Assessment.damageLevel(Double.NaN));
        assertEquals(1, Assessment.damageLevel(0.1));
        assertEquals(1, Assessment.damageLevel(4.99));
        assertEquals(2, Assessment.damageLevel(5));
        assertEquals(3, Assessment.damageLevel(15));
        assertEquals(4, Assessment.damageLevel(30));
        assertEquals(4, Assessment.damageLevel(49.9));
        assertEquals(5, Assessment.damageLevel(50));
        assertEquals(5, Assessment.damageLevel(100));
    }

    @Test public void damageWords() {
        assertEquals("None", Assessment.damageWord(0));
        assertEquals("Very severe", Assessment.damageWord(80));
    }

    @Test public void countLevelAgainstActionThreshold() {
        assertEquals(0, Assessment.countLevel(Double.NaN));
        assertEquals(1, Assessment.countLevel(0));
        assertEquals(2, Assessment.countLevel(0.5));
        assertEquals(3, Assessment.countLevel(1.0));   // at the threshold
        assertEquals(4, Assessment.countLevel(1.5));
        assertEquals(5, Assessment.countLevel(3.0));
    }

    @Test public void riskWords() {
        assertEquals("Low", Assessment.risk(0));
        assertEquals("Low", Assessment.risk(2));
        assertEquals("Moderate", Assessment.risk(3));
        assertEquals("High", Assessment.risk(4));
        assertEquals("Critical", Assessment.risk(5));
    }

    @Test public void levelZeroOnlyWithNothingVisibleAndNoPest() {
        assertEquals(0, Assessment.combine(0, 0, false));
        assertEquals(1, Assessment.combine(0, 0, true));    // a pest seen without a threshold is at least 1
        assertEquals(4, Assessment.combine(4, 2, true));
        assertEquals(5, Assessment.combine(1, 5, false));
    }

    @Test public void storedLevelWords() {
        assertEquals("No visible symptoms (0)", Assessment.levelWord(0));
        assertEquals("Very high (5)", Assessment.levelWord(5));
        assertEquals("—", Assessment.levelWord(6));
        assertEquals("—", Assessment.levelWord(-1));
        // a NULL level (older or incomplete record) is never shown as level 0
        assertEquals("—", Assessment.levelWord(TestSupport.row(), "infestation_level"));
        assertEquals("Low (2)", Assessment.levelWord(TestSupport.row("infestation_level", "2"), "infestation_level"));
    }
}
