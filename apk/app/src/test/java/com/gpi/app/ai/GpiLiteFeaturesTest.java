package com.gpi.app.ai;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

/**
 * GPI Lite features must equal the self-study Python twin (gpi_selfstudy/features.py) exactly, or a model trained
 * on the computer gives other answers on the phone. EXPECTED was computed by the Python twin (Pillow BOX resize)
 * for the formula image below; self-study/tests/test_parity.py checks the same rule on real photos.
 */
public class GpiLiteFeaturesTest {
    static final int W = 97, H = 73;

    /** Leaf-green background with a brown blotch and a yellow ring: pure formula, identical in Python. */
    static int[] image() {
        int[] px = new int[W * H];
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) {
            int dx = x - 40, dy = y - 30, d = dx * dx + dy * dy, r, g, b;
            if (d < 100) { r = 120; g = 70; b = 30; }
            else if (d < 200) { r = 220; g = 200; b = 40; }
            else { r = (x * 3 + y) % 60 + 40; g = (x * y) % 80 + 120; b = (x + 2 * y) % 50 + 20; }
            px[y * W + x] = r << 16 | g << 8 | b;
        }
        return px;
    }

    static final double[] EXPECTED = {
            0.041259765625, 0.043701171875, 0.05859375, 0.73095703125,
            0.12548828125, 0.0, 0.0, 0.0,
            0.0, 0.0, 0.0, 0.0,
            0.0, 0.0, 0.0, 0.7242690787287229,
            0.09091258068430728, 0.61962699142155, 0.09333586083942047, 0.27795124879704486,
            0.5596593968637424, 0.158709786349591, 0.07911593407615405, 0.6826577585808444,
            0.237425623420383, 0.95849609375, 0.2284987139819982, 0.18532328372523976,
            0.13500042652147717, 0.14205382300470742, 0.1589775305732577, 0.15014622218265003,
            0.09556493284066675, 0.11420395421436004, 0.01586888657648283, 0.012747138397502602,
            -0.19963820963291712, 0.01834660947712885, 0.7822265625, 0.2177734375,
            0.958984375, 0.041015625, 0.92578125, 0.07421875,
            0.9931640625, 0.0068359375, 0.0010669511869831954, 0.0,
            0.004267804747932782, 0.0, 0.9150390625, 0.6155785046142146,
            0.0, 0.0008021390374331551, 0.0, 0.00267379679144385,
            0.01229946524064171, 0.014784603619678817, 0.0, 0.0,
            0.26737967914438504, 0.0, 0.1, 0.0006684491978609625,
    };

    @Test public void matchesThePythonTwin() {
        double[] f = GpiLiteFeatures.fromPixels(image(), W, H);
        assertEquals(GpiLiteFeatures.SIZE, f.length);
        assertEquals(64, f.length);
        for (int i = 0; i < f.length; i++) assertEquals("feature " + i, EXPECTED[i], f[i], 1e-9);
    }

    @Test public void deterministicAndFinite() {
        double[] a = GpiLiteFeatures.fromPixels(image(), W, H), b = GpiLiteFeatures.fromPixels(image(), W, H);
        assertArrayEquals(a, b, 0);
        for (double v : a) assertFalse(Double.isNaN(v) || Double.isInfinite(v));
    }

    @Test public void uniformImageGivesFiniteFeatures() {
        int[] px = new int[50 * 40];
        java.util.Arrays.fill(px, 0x3C8C28);
        for (double v : GpiLiteFeatures.fromPixels(px, 50, 40)) assertFalse(Double.isNaN(v) || Double.isInfinite(v));
    }

    @Test public void boxResizeOfAUniformImageIsUniform() {
        int[] px = new int[33 * 21];
        java.util.Arrays.fill(px, 0x123456);
        int[] g = GpiLiteFeatures.boxResize(px, 33, 21);
        assertEquals(GpiLiteFeatures.GRID * GpiLiteFeatures.GRID, g.length);
        for (int v : g) assertEquals(0x123456, v & 0xFFFFFF);
    }
}
