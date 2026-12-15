package com.gpi.app.ai;

/**
 * GPI Lite network: standardised features → dense layers (ReLU) → softmax. Plain Java, no runtime library.
 * Weights come from model.gpim (JSON) written by the self-study project.
 */
public final class GpiLiteNet {
    final double[] mean, std;
    final double[][][] w;   // w[layer][out][in]
    final double[][] b;     // b[layer][out]

    public GpiLiteNet(double[] mean, double[] std, double[][][] w, double[][] b) {
        this.mean = mean; this.std = std; this.w = w; this.b = b;
        if (mean.length != std.length) throw new IllegalArgumentException("mean/std size differ");
        int in = mean.length;
        for (int l = 0; l < w.length; l++) {
            if (w[l].length != b[l].length) throw new IllegalArgumentException("layer " + l + ": weights and bias differ");
            for (double[] row : w[l]) if (row.length != in) throw new IllegalArgumentException("layer " + l + ": expected " + in + " inputs");
            in = w[l].length;
        }
    }

    public int inputs() { return mean.length; }
    public int outputs() { return b[b.length - 1].length; }

    /** Class probabilities for one feature vector. */
    public double[] predict(double[] features) {
        double[] x = new double[mean.length];
        for (int i = 0; i < x.length; i++) x[i] = (features[i] - mean[i]) / (std[i] > 1e-9 ? std[i] : 1.0);
        for (int l = 0; l < w.length; l++) {
            double[] y = new double[w[l].length];
            for (int o = 0; o < y.length; o++) {
                double s = b[l][o];
                double[] row = w[l][o];
                for (int i = 0; i < row.length; i++) s += row[i] * x[i];
                y[o] = l < w.length - 1 ? Math.max(0, s) : s;
            }
            x = y;
        }
        double mx = Double.NEGATIVE_INFINITY, sum = 0;
        for (double v : x) mx = Math.max(mx, v);
        for (int i = 0; i < x.length; i++) { x[i] = Math.exp(x[i] - mx); sum += x[i]; }
        for (int i = 0; i < x.length; i++) x[i] /= sum;
        return x;
    }
}
