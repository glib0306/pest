package com.gpi.app.ai;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

/** The plain-Java GPI Lite network, checked against values worked out by hand. */
public class GpiLiteNetTest {
    @Test public void hiddenLayerReluAndSoftmax() {
        // standardise: x = (f - 1) / 2; hidden = relu([x0 - x1, x1 - x0]); out = [h0, h1]
        GpiLiteNet n = new GpiLiteNet(new double[]{1, 1}, new double[]{2, 2},
                new double[][][]{{{1, -1}, {-1, 1}}, {{1, 0}, {0, 1}}}, new double[][]{{0, 0}, {0, 0}});
        assertEquals(2, n.inputs());
        assertEquals(2, n.outputs());
        double[] p = n.predict(new double[]{5, 1});              // x = (2, 0), hidden (2, 0)
        double e = Math.exp(2);
        assertEquals(e / (e + 1), p[0], 1e-12);
        assertEquals(1 / (e + 1), p[1], 1e-12);
        p = n.predict(new double[]{1, 1});                       // all zero: equal odds
        assertEquals(0.5, p[0], 1e-12);
    }

    @Test public void zeroStdIsTreatedAsOne() {
        GpiLiteNet n = new GpiLiteNet(new double[]{0}, new double[]{0}, new double[][][]{{{1}, {0}}}, new double[][]{{0, 0}});
        double[] p = n.predict(new double[]{1});
        assertEquals(Math.E / (Math.E + 1), p[0], 1e-12);
    }

    @Test public void largeLogitsDoNotOverflow() {
        GpiLiteNet n = new GpiLiteNet(new double[]{0}, new double[]{1}, new double[][][]{{{1000}, {0}}}, new double[][]{{0, 0}});
        double[] p = n.predict(new double[]{1});
        assertEquals(1.0, p[0], 1e-12);
        assertEquals(0.0, p[1], 1e-12);
    }

    @Test public void sizeMismatchesAreRefused() {
        try { new GpiLiteNet(new double[]{0, 0}, new double[]{1}, new double[][][]{{{1, 1}}}, new double[][]{{0}}); fail(); }
        catch (IllegalArgumentException expected) { /* mean/std */ }
        try { new GpiLiteNet(new double[]{0}, new double[]{1}, new double[][][]{{{1}}}, new double[][]{{0, 0}}); fail(); }
        catch (IllegalArgumentException expected) { /* weights/bias */ }
        try { new GpiLiteNet(new double[]{0}, new double[]{1}, new double[][][]{{{1, 2}}}, new double[][]{{0}}); fail(); }
        catch (IllegalArgumentException expected) { /* inputs */ }
    }
}
