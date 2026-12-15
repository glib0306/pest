package com.gpi.app.core;

import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

/**
 * Text contrast of the app's colour pairs in the light and the dark theme (BioGuard USA-005). Contrast ratio and
 * relative luminance as defined by W3C, Web Content Accessibility Guidelines (WCAG) 2.1, success criterion 1.4.3:
 * at least 4.5:1 for normal text. Each pair below is used in the app (text colour on its background).
 */
public class ContrastTest {
    @After public void lightAgain() { Ui.applyTheme("light"); }

    static double channel(int v) {
        double c = v / 255.0;
        return c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    static double luminance(int argb) {
        return 0.2126 * channel(argb >> 16 & 255) + 0.7152 * channel(argb >> 8 & 255) + 0.0722 * channel(argb & 255);
    }

    static double ratio(int a, int b) {
        double la = luminance(a), lb = luminance(b);
        return (Math.max(la, lb) + 0.05) / (Math.min(la, lb) + 0.05);
    }

    private static int[][] pairs() {
        return new int[][]{
                {Ui.TEXT, Ui.BG}, {Ui.TEXT, Ui.SURFACE}, {Ui.MUTED, Ui.SURFACE}, {Ui.MUTED, Ui.BG},
                {Ui.WHITE, Ui.FILL}, {Ui.WHITE, Ui.GREEN_DARK}, {Ui.GREEN, Ui.SURFACE}, {Ui.GREEN, Ui.BG},
                // chips and level labels: text in the strong colour on its light tint
                {Ui.GREEN, Ui.GREEN_LIGHT}, {Ui.RED, Ui.RED_LIGHT}, {Ui.ORANGE, Ui.ORANGE_LIGHT}, {Ui.AMBER, Ui.AMBER_LIGHT},
                {Ui.BLUE, Ui.BLUE_LIGHT}, {Ui.MUTED, Ui.GREY_LIGHT}, {Ui.PEST, Ui.PEST_LIGHT}, {Ui.DISEASE, Ui.DISEASE_LIGHT},
                {Ui.WEED, Ui.WEED_LIGHT},
                {Ui.RED, Ui.SURFACE}, {Ui.AMBER, Ui.SURFACE}, {Ui.TEAL, Ui.SURFACE}, {Ui.BLUE, Ui.SURFACE},
        };
    }

    private static void check(String theme, double min) {
        StringBuilder bad = new StringBuilder();
        for (int[] p : pairs()) {
            double r = ratio(p[0], p[1]);
            if (r < min) bad.append(String.format(java.util.Locale.US, "\n%08X on %08X: %.2f", p[0], p[1], r));
        }
        assertTrue(theme + " theme, below " + min + ":1:" + bad, bad.length() == 0);
    }

    @Test public void formulaMatchesKnownValues() {
        assertTrue(Math.abs(ratio(0xFF000000, 0xFFFFFFFF) - 21) < 1e-9);
        assertTrue(Math.abs(ratio(0xFF777777, 0xFFFFFFFF) - 4.48) < 0.01);   // the well-known grey just below 4.5
    }

    @Test public void lightTheme() { Ui.applyTheme("light"); check("Light", 4.5); }

    @Test public void darkTheme() { Ui.applyTheme("dark"); check("Dark", 4.5); }

    /** High contrast for bright daylight (BioGuard USA-006): the enhanced level, 7:1 (WCAG 2.1 SC 1.4.6). */
    @Test public void highContrastTheme() { Ui.applyTheme("contrast"); check("High contrast", 7.0); }
}
