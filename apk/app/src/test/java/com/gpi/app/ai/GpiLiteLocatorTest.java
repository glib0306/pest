package com.gpi.app.ai;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Sliding-window localiser. The workSize and positions values were computed by the Python twin
 * (self-study/gpi_selfstudy/locate.py), which must find exactly the same windows.
 */
public class GpiLiteLocatorTest {
    static final String[] LABELS = {"leaf_spot", "healthy", "rust"};

    static int[] image(int w, int h) {
        int[] px = new int[w * h];
        for (int i = 0; i < px.length; i++) px[i] = ((i * 7) % 200) << 8 | 40;
        return px;
    }

    @Test public void workSizeMatchesPython() {
        assertArrayEquals(new int[]{640, 480}, GpiLiteLocator.workSize(4000, 3000));
        assertArrayEquals(new int[]{640, 480}, GpiLiteLocator.workSize(640, 480));
        assertArrayEquals(new int[]{480, 640}, GpiLiteLocator.workSize(3000, 4001));
        assertArrayEquals(new int[]{100, 50}, GpiLiteLocator.workSize(100, 50));
    }

    @Test public void positionsMatchPython() {
        assertArrayEquals(new int[]{0, 28, 56, 84, 112, 140}, GpiLiteLocator.positions(200, 60));
        assertArrayEquals(new int[]{0, 30, 60}, GpiLiteLocator.positions(120, 60));
        assertArrayEquals(new int[]{0, 22, 43, 65, 87, 109, 130, 152}, GpiLiteLocator.positions(200, 48));
        assertArrayEquals(new int[]{0, 24, 48, 72}, GpiLiteLocator.positions(120, 48));
        assertArrayEquals(new int[]{0}, GpiLiteLocator.positions(50, 60));
        assertArrayEquals(new int[]{0, 85, 171, 256, 342, 427}, GpiLiteLocator.positions(640, 213));
    }

    @Test public void backgroundLabels() {
        assertTrue(GpiLiteLocator.background("healthy"));
        assertTrue(GpiLiteLocator.background("Not_A_Leaf"));
        assertTrue(GpiLiteLocator.background("other"));
        assertTrue(GpiLiteLocator.background("not_a_pest"));
        assertFalse(GpiLiteLocator.background("leaf_spot"));
    }

    @Test public void everyWindowASymptomKeepsAtMostSixRegionsInsideThePhoto() {
        int w = 200, h = 120;
        GpiLiteLocator.Result r = GpiLiteLocator.locate(image(w, h), w, h, LABELS, f -> new double[]{0.9, 0.05, 0.05}, 0.5);
        assertEquals(6 * 3 + 8 * 4, r.windows);                 // side 60 and side 48 grids (see positionsMatchPython)
        assertTrue(r.regions.size() >= 1 && r.regions.size() <= GpiLiteLocator.MAX_REGIONS);
        for (GpiLiteLocator.Region g : r.regions) {
            assertEquals("leaf_spot", g.label);
            assertTrue(g.x >= 0 && g.y >= 0 && g.x + g.w <= w && g.y + g.h <= h);
        }
        for (int i = 0; i < r.regions.size(); i++) for (int j = i + 1; j < r.regions.size(); j++) {
            GpiLiteLocator.Region a = r.regions.get(i), b = r.regions.get(j);
            int ix = Math.min(a.x + a.w, b.x + b.w) - Math.max(a.x, b.x), iy = Math.min(a.y + a.h, b.y + b.h) - Math.max(a.y, b.y);
            double inter = ix <= 0 || iy <= 0 ? 0 : (double) ix * iy;
            assertTrue("kept regions overlap too much", inter / (a.w * a.h + b.w * b.h - inter) <= GpiLiteLocator.IOU);
        }
    }

    @Test public void backgroundOrWeakWindowsGiveNoRegions() {
        int w = 160, h = 100;
        assertTrue(GpiLiteLocator.locate(image(w, h), w, h, LABELS, f -> new double[]{0.1, 0.8, 0.1}, 0.5).regions.isEmpty());
        assertTrue(GpiLiteLocator.locate(image(w, h), w, h, LABELS, f -> new double[]{0.4, 0.3, 0.3}, 0.5).regions.isEmpty());
    }

    @Test public void strongestWindowIsKeptFirst() {
        int w = 200, h = 120;
        int[] px = image(w, h);
        // score by the window's mean brightness feature position: a scorer that prefers one feature value
        GpiLiteLocator.Result r = GpiLiteLocator.locate(px, w, h, LABELS, f -> {
            double s = 0.5 + 0.4 * Math.abs(Math.sin(f[0] * 1000));
            return new double[]{0, 1 - s, s};
        }, 0.5);
        for (int i = 1; i < r.regions.size(); i++) assertTrue(r.regions.get(i - 1).score >= r.regions.get(i).score);
    }
}
