package com.gpi.app.logic;

import com.gpi.app.core.Row;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static com.gpi.app.TestSupport.row;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/** The environmental part of the risk score and its helpers (RiskEngine). */
public class RiskEngineTest {
    private static Row rule(String param, String min, String max, String weight) {
        return row("param", param, "min_v", min, "max_v", max, "weight", weight);
    }

    private static RiskEngine.Inputs inputs(Double temp, Double rh) {
        RiskEngine.Inputs in = new RiskEngine.Inputs();
        in.temp = temp;
        in.rh = rh;
        return in;
    }

    @Test public void noRulesGivesNullAndSaysSo() {
        List<String> ev = new ArrayList<>();
        assertNull(RiskEngine.envFit(Collections.<Row>emptyList(), inputs(20.0, 80.0), ev));
        assertEquals(1, ev.size());
        assertTrue(ev.get(0).contains("No environmental rule"));
    }

    @Test public void weightedShareOfRulesMet() {
        List<Row> rules = Arrays.asList(rule("temp", "20", "30", "3"), rule("rh", "85", "100", "1"));
        List<String> ev = new ArrayList<>();
        assertEquals(0.75, RiskEngine.envFit(rules, inputs(25.0, 70.0), ev), 1e-9);   // temp met (3), humidity not (1)
        assertEquals(2, ev.size());
        assertTrue(ev.get(0).startsWith("• Favourable: Temperature 25.0 °C"));
        assertTrue(ev.get(1).startsWith("• Not favourable: Humidity 70.0 %"));
    }

    @Test public void boundsAreInclusiveAndAMissingBoundIsOpen() {
        assertEquals(1.0, RiskEngine.envFit(Arrays.asList(rule("temp", "20", "30", "1")), inputs(20.0, null), null), 1e-9);
        assertEquals(1.0, RiskEngine.envFit(Arrays.asList(rule("temp", "20", "30", "1")), inputs(30.0, null), null), 1e-9);
        assertEquals(1.0, RiskEngine.envFit(Arrays.asList(rule("temp", "", "30", "1")), inputs(-40.0, null), null), 1e-9);
        assertEquals(0.0, RiskEngine.envFit(Arrays.asList(rule("temp", "20", "", "1")), inputs(19.9, null), null), 1e-9);
    }

    @Test public void missingInputIsNotCountedAsUnfavourable() {
        List<Row> rules = Arrays.asList(rule("temp", "20", "30", "1"), rule("soil", "40", "60", "1"));
        List<String> ev = new ArrayList<>();
        assertEquals(1.0, RiskEngine.envFit(rules, inputs(25.0, null), ev), 1e-9);
        assertTrue(ev.get(1).endsWith(": no data"));
        assertNull(RiskEngine.envFit(Arrays.asList(rule("soil", "40", "60", "1")), inputs(25.0, null), null));
    }

    @Test public void missingOrNegativeWeightCountsAsOne() {
        List<Row> rules = Arrays.asList(rule("temp", "20", "30", ""), rule("rh", "85", "100", "-2"));
        assertEquals(0.5, RiskEngine.envFit(rules, inputs(25.0, 50.0), null), 1e-9);
    }

    @Test public void varietyReactionFactors() {
        assertEquals(1.0, RiskEngine.reactionFactor(null), 0);
        assertEquals(0.3, RiskEngine.reactionFactor("Immune"), 0);
        assertEquals(0.8, RiskEngine.reactionFactor("Moderately resistant"), 0);
        assertEquals(0.8, RiskEngine.reactionFactor("tolerant"), 0);
        assertEquals(0.6, RiskEngine.reactionFactor("Resistant"), 0);
        assertEquals(1.2, RiskEngine.reactionFactor("Highly susceptible"), 0);
        assertEquals(1.1, RiskEngine.reactionFactor("Susceptible"), 0);
        assertEquals(1.0, RiskEngine.reactionFactor("not tested"), 0);
    }

    @Test public void rangeText() {
        assertEquals("any", RiskEngine.Ui2.range(Double.NaN, Double.NaN, " °C"));
        assertEquals("≤ 30 °C", RiskEngine.Ui2.range(Double.NaN, 30, " °C"));
        assertEquals("≥ 85 %", RiskEngine.Ui2.range(85, Double.NaN, " %"));
        assertEquals("20–30 °C", RiskEngine.Ui2.range(20, 30, " °C"));
    }

    @Test public void trapCountsPerDayOfExposure() {
        assertEquals(7.0, RiskEngine.exposureDays("{\"extra\":7}"), 0);
        assertEquals(0.0, RiskEngine.exposureDays(null), 0);
        assertEquals(0.0, RiskEngine.exposureDays("not json"), 0);
        assertEquals(3.0, RiskEngine.perDay(row("value", "21", "detail", "{\"extra\":7}")), 1e-9);
        assertEquals(21.0, RiskEngine.perDay(row("value", "21", "detail", "{}")), 1e-9);   // no exposure entered: raw count
    }
}
