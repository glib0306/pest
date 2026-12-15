package com.gpi.app.ai;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * The classifier the phone trains on the user's own photos (on-phone self-study, DEC-52): softmax regression on the
 * frozen feature vectors of the GPI feature extractor. Features are standardised with the training mean and
 * standard deviation; weights are fitted by full-batch Adam with L2 regularisation; probabilities are
 * softmax(logits / T) with a temperature T fitted on held-out photos (Guo et al., 2017).
 *
 * Plain Java without Android classes, so the same code is checked on a PC against the numpy version in
 * self-study (tests/test_head_parity.py).
 */
public final class HeadTrainer {
    private HeadTrainer() {}

    public static final int STEPS = 300;
    public static final double LR = 0.05, L2 = 1e-3;

    /** A trained head: standardisation, weights [dim][classes], bias [classes] and temperature. */
    public static final class Head {
        public final double[] mu, sd, b;
        public final double[][] w;
        public double temperature = 1.0;

        Head(double[] mu, double[] sd, double[][] w, double[] b) { this.mu = mu; this.sd = sd; this.w = w; this.b = b; }

        public int classes() { return b.length; }

        public double[] logits(float[] x) {
            double[] z = new double[b.length];
            System.arraycopy(b, 0, z, 0, b.length);
            for (int j = 0; j < x.length; j++) {
                double v = (x[j] - mu[j]) / sd[j];
                if (v == 0) continue;
                double[] wj = w[j];
                for (int c = 0; c < z.length; c++) z[c] += v * wj[c];
            }
            return z;
        }

        public double[] probs(float[] x) { return softmax(logits(x), temperature); }

        public JSONObject toJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("format", "gpi-head");
            o.put("dim", mu.length).put("classes", b.length).put("temperature", temperature);
            o.put("mu", arr(mu)).put("sd", arr(sd)).put("b", arr(b));
            JSONArray rows = new JSONArray();
            for (double[] r : w) rows.put(arr(r));
            o.put("w", rows);
            return o;
        }

        public static Head fromJson(JSONObject o) throws JSONException {
            double[] mu = vec(o.getJSONArray("mu")), sd = vec(o.getJSONArray("sd")), b = vec(o.getJSONArray("b"));
            JSONArray rows = o.getJSONArray("w");
            if (rows.length() != mu.length || sd.length != mu.length) throw new JSONException("head.json: dimensions do not match");
            double[][] w = new double[rows.length()][];
            for (int i = 0; i < w.length; i++) {
                w[i] = vec(rows.getJSONArray(i));
                if (w[i].length != b.length) throw new JSONException("head.json: row " + i + " has " + w[i].length + " classes");
            }
            Head h = new Head(mu, sd, w, b);
            h.temperature = o.optDouble("temperature", 1.0);
            return h;
        }
    }

    /** Trains on feature vectors x with class indices y (0 .. classes-1). */
    /** Called every few steps while training runs (for a progress bar). */
    public interface Progress { void step(int done, int total); }

    public static Head train(float[][] x, int[] y, int classes) { return train(x, y, classes, STEPS, LR, L2, null); }

    public static Head train(float[][] x, int[] y, int classes, int steps, double lr, double l2, Progress progress) {
        int n = x.length, d = x[0].length;
        double[] mu = new double[d], sd = new double[d];
        for (float[] r : x) for (int j = 0; j < d; j++) mu[j] += r[j];
        for (int j = 0; j < d; j++) mu[j] /= n;
        for (float[] r : x) for (int j = 0; j < d; j++) { double v = r[j] - mu[j]; sd[j] += v * v; }
        for (int j = 0; j < d; j++) sd[j] = Math.sqrt(sd[j] / n) + 1e-6;
        double[][] z = new double[n][d];
        for (int i = 0; i < n; i++) for (int j = 0; j < d; j++) z[i][j] = (x[i][j] - mu[j]) / sd[j];

        double[][] w = new double[d][classes], mw = new double[d][classes], vw = new double[d][classes];
        double[] b = new double[classes], mb = new double[classes], vb = new double[classes];
        double[][] g = new double[n][classes], gw = new double[d][classes];
        for (int t = 1; t <= steps; t++) {
            for (int i = 0; i < n; i++) {
                double[] s = new double[classes];
                System.arraycopy(b, 0, s, 0, classes);
                for (int j = 0; j < d; j++) {
                    double v = z[i][j];
                    double[] wj = w[j];
                    for (int c = 0; c < classes; c++) s[c] += v * wj[c];
                }
                double[] p = softmax(s, 1.0);
                for (int c = 0; c < classes; c++) g[i][c] = (p[c] - (y[i] == c ? 1 : 0)) / n;
            }
            // weight gradient, row by row so memory is read in order
            for (int j = 0; j < d; j++) for (int c = 0; c < classes; c++) gw[j][c] = l2 * w[j][c];
            for (int i = 0; i < n; i++) {
                double[] zi = z[i], gi = g[i];
                for (int j = 0; j < d; j++) {
                    double v = zi[j];
                    if (v == 0) continue;
                    double[] gj = gw[j];
                    for (int c = 0; c < classes; c++) gj[c] += v * gi[c];
                }
            }
            double c1 = 1 - Math.pow(0.9, t), c2 = 1 - Math.pow(0.999, t);
            for (int j = 0; j < d; j++) {
                for (int c = 0; c < classes; c++) {
                    double gr = gw[j][c];
                    mw[j][c] = 0.9 * mw[j][c] + 0.1 * gr;
                    vw[j][c] = 0.999 * vw[j][c] + 0.001 * gr * gr;
                    w[j][c] -= lr * (mw[j][c] / c1) / (Math.sqrt(vw[j][c] / c2) + 1e-8);
                }
            }
            for (int c = 0; c < classes; c++) {
                double gr = 0;
                for (int i = 0; i < n; i++) gr += g[i][c];
                mb[c] = 0.9 * mb[c] + 0.1 * gr;
                vb[c] = 0.999 * vb[c] + 0.001 * gr * gr;
                b[c] -= lr * (mb[c] / c1) / (Math.sqrt(vb[c] / c2) + 1e-8);
            }
            if (progress != null && (t % 10 == 0 || t == steps)) progress.step(t, steps);
        }
        return new Head(mu, sd, w, b);
    }

    /** Temperature with the lowest negative log-likelihood on held-out vectors (grid 0.5 .. 5). */
    public static double fitTemperature(Head h, float[][] x, int[] y) {
        if (x.length == 0) return 1.0;
        double[][] lg = new double[x.length][];
        for (int i = 0; i < x.length; i++) lg[i] = h.logits(x[i]);
        double best = 1.0, bestNll = Double.MAX_VALUE;
        for (double t = 0.5; t <= 5.0001; t += 0.05) {
            double nll = 0;
            for (int i = 0; i < x.length; i++) nll -= Math.log(Math.max(softmax(lg[i], t)[y[i]], 1e-12));
            if (nll < bestNll) { bestNll = nll; best = t; }
        }
        return best;
    }

    public static double[] softmax(double[] z, double t) {
        double max = Double.NEGATIVE_INFINITY, sum = 0;
        for (double v : z) max = Math.max(max, v / t);
        double[] p = new double[z.length];
        for (int i = 0; i < z.length; i++) { p[i] = Math.exp(z[i] / t - max); sum += p[i]; }
        for (int i = 0; i < z.length; i++) p[i] /= sum;
        return p;
    }

    static int argmax(double[] p) { int k = 0; for (int i = 1; i < p.length; i++) if (p[i] > p[k]) k = i; return k; }

    private static JSONArray arr(double[] v) throws JSONException {
        JSONArray a = new JSONArray();
        for (double x : v) a.put((float) x);   // float precision is enough and halves the file
        return a;
    }

    private static double[] vec(JSONArray a) throws JSONException {
        double[] v = new double[a.length()];
        for (int i = 0; i < v.length; i++) v[i] = a.getDouble(i);
        return v;
    }
}
