package com.gpi.app.ai;

import org.json.JSONObject;
import org.junit.Test;

import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** On-phone self-study head: softmax, training on separable data, JSON round trip, temperature fit. */
public class HeadTrainerTest {
    /** Three well-separated clusters in 4 dimensions, deterministic. */
    static float[][] x(int n, long seed, int[] y) {
        Random r = new Random(seed);
        float[][] x = new float[n][4];
        for (int i = 0; i < n; i++) {
            y[i] = i % 3;
            for (int j = 0; j < 4; j++) x[i][j] = (float) (r.nextGaussian() * 0.3 + (j == y[i] ? 3 : 0));
        }
        return x;
    }

    @Test public void softmaxSumsToOneAndTemperatureFlattens() {
        double[] z = {2, 1, 0};
        double[] p1 = HeadTrainer.softmax(z, 1), p3 = HeadTrainer.softmax(z, 3);
        double s = 0;
        for (double v : p1) s += v;
        assertEquals(1, s, 1e-12);
        assertTrue(p3[0] < p1[0] && p3[2] > p1[2]);
        double[] big = HeadTrainer.softmax(new double[]{1000, 0}, 1);
        assertEquals(1, big[0], 1e-12);
    }

    @Test public void learnsSeparableClasses() {
        int[] y = new int[90], yt = new int[30];
        float[][] x = x(90, 1, y), xt = x(30, 2, yt);
        HeadTrainer.Head h = HeadTrainer.train(x, y, 3);
        assertEquals(3, h.classes());
        int right = 0;
        for (int i = 0; i < xt.length; i++) if (HeadTrainer.argmax(h.probs(xt[i])) == yt[i]) right++;
        assertEquals(30, right);
    }

    @Test public void progressIsReported() {
        int[] y = new int[9];
        final int[] last = {0};
        HeadTrainer.train(x(9, 3, y), y, 3, 25, HeadTrainer.LR, HeadTrainer.L2, (done, total) -> { assertEquals(25, total); last[0] = done; });
        assertEquals(25, last[0]);
    }

    @Test public void jsonRoundTrip() throws Exception {
        int[] y = new int[30];
        float[][] x = x(30, 4, y);
        HeadTrainer.Head h = HeadTrainer.train(x, y, 3, 50, HeadTrainer.LR, HeadTrainer.L2, null);
        h.temperature = 1.7;
        JSONObject o = new JSONObject(h.toJson().toString());
        assertEquals("gpi-head", o.getString("format"));
        HeadTrainer.Head back = HeadTrainer.Head.fromJson(o);
        assertEquals(1.7, back.temperature, 0);
        for (float[] r : x) {
            double[] a = h.probs(r), b = back.probs(r);
            for (int c = 0; c < 3; c++) assertEquals(a[c], b[c], 1e-5);   // head.json stores floats (half the size)
        }
    }

    @Test public void fromJsonRefusesMismatchedDimensions() throws Exception {
        int[] y = new int[9];
        JSONObject o = HeadTrainer.train(x(9, 5, y), y, 3, 5, HeadTrainer.LR, HeadTrainer.L2, null).toJson();
        o.getJSONArray("w").remove(0);
        try { HeadTrainer.Head.fromJson(o); fail(); } catch (org.json.JSONException expected) { /* dimensions */ }
    }

    @Test public void temperatureStaysOnTheGrid() {
        int[] y = new int[60], yt = new int[30];
        HeadTrainer.Head h = HeadTrainer.train(x(60, 6, y), y, 3, 100, HeadTrainer.LR, HeadTrainer.L2, null);
        double t = HeadTrainer.fitTemperature(h, x(30, 7, yt), yt);
        assertTrue(t >= 0.5 && t <= 5.0001);
        assertEquals(1.0, HeadTrainer.fitTemperature(h, new float[0][], new int[0]), 0);
    }
}
