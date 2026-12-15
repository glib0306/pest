package com.gpi.app.logic;

import com.gpi.app.TestSupport;

import org.junit.BeforeClass;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Published warning rules (DEC-65). The Mills values are those of the revised table as published by OMAFRA;
 * the 3-10 thresholds are as published by the extension services named in WarningRules.
 */
public class WarningRulesTest {
    @BeforeClass public static void english() { TestSupport.english(); }

    private static WarningRules.Weather weather(Double rain, Double wetHours, Double wetTemp, Double shoot) {
        WarningRules.Weather w = new WarningRules.Weather();
        w.rainMm = rain;
        w.wetHours = wetHours;
        w.wetTempC = wetTemp;
        w.shootCm = shoot;
        return w;
    }

    @Test public void millsTableRows() {
        assertEquals(40, WarningRules.millsHours(1), 0);
        assertEquals(11, WarningRules.millsHours(10), 0);
        assertEquals(6.5, WarningRules.millsHours(15.5), 0);
        assertEquals(6, WarningRules.millsHours(20), 0);       // 16-24 °C share 6 h
        assertEquals(8, WarningRules.millsHours(25), 0);
        assertEquals(10, WarningRules.millsHours(25.5), 0);
    }

    @Test public void millsUsesTheRowAtOrBelowTheTemperature() {
        assertEquals(11, WarningRules.millsHours(10.9), 0);
        assertEquals(7, WarningRules.millsHours(15.4), 0);
    }

    @Test public void millsGivesNoAnswerOutsideTheTable() {
        assertTrue(Double.isNaN(WarningRules.millsHours(0.9)));
        assertTrue(Double.isNaN(WarningRules.millsHours(25.6)));
    }

    @Test public void millsMetAndNotMet() {
        assertEquals(Boolean.TRUE, WarningRules.mills(null, null, weather(null, 11.0, 10.0, null)).met);
        assertEquals(Boolean.FALSE, WarningRules.mills(null, null, weather(null, 10.5, 10.0, null)).met);
        // the current temperature stands in when the wet-period average is not given
        assertEquals(Boolean.TRUE, WarningRules.mills(null, 20.0, weather(null, 6.0, null, null)).met);
    }

    @Test public void millsWithoutDataOrOutsideTheTableSaysSo() {
        WarningRules.Warning w = WarningRules.mills(null, 12.0, weather(null, null, null, null));
        assertNull(w.met);
        assertTrue(w.detail.startsWith("Not enough data"));
        w = WarningRules.mills(null, null, weather(null, 30.0, 30.0, null));
        assertNull(w.met);
        assertTrue(w.detail.contains("outside the table"));
        assertTrue(w.source.contains("OMAFRA"));
    }

    @Test public void threeTenNeedsAllThreeConditions() {
        assertEquals(Boolean.TRUE, WarningRules.threeTen(null, 10.5, weather(10.0, null, null, 10.0)).met);
        assertEquals(Boolean.FALSE, WarningRules.threeTen(null, 10.0, weather(10.0, null, null, 10.0)).met);   // temperature must be above 10
        assertEquals(Boolean.FALSE, WarningRules.threeTen(null, 15.0, weather(9.9, null, null, 20.0)).met);
        assertEquals(Boolean.FALSE, WarningRules.threeTen(null, 15.0, weather(20.0, null, null, 9.0)).met);
    }

    @Test public void threeTenNamesEveryMissingInput() {
        WarningRules.Warning w = WarningRules.threeTen(null, null, weather(null, null, null, null));
        assertNull(w.met);
        assertTrue(w.detail.contains("rainfall in the last 24 h"));
        assertTrue(w.detail.contains("air temperature"));
        assertTrue(w.detail.contains("shoot length"));
    }

    @Test public void rulesApplyOnlyToTheirOrganisms() {
        assertTrue(WarningRules.has("Phytophthora infestans (Mont.) de Bary"));
        assertTrue(WarningRules.has("Plasmopara viticola"));
        assertTrue(WarningRules.has("venturia inaequalis"));
        assertFalse(WarningRules.has("Pyricularia oryzae"));
        assertFalse(WarningRules.has(null));
        List<WarningRules.Warning> l = WarningRules.forPest(null, "Plasmopara viticola", 15.0, weather(12.0, null, null, 12.0), null);
        assertEquals(1, l.size());
        assertEquals("3-10 rule", l.get(0).name);
        assertEquals(0, WarningRules.forPest(null, "Pyricularia oryzae", 15.0, null, null).size());
    }
}
