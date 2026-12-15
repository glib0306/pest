import com.gpi.app.ai.GpiLiteFeatures;
import com.gpi.app.ai.GpiLiteNet;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.StreamTokenizer;
import java.util.Locale;

/** Reads raw images and a model dump written by test_parity.py; prints features and probabilities. */
public class ParityMain {
    public static void main(String[] a) throws Exception {
        StreamTokenizer net = tok(a[1]);
        int nIn = (int) num(net);
        double[] mean = vec(net, nIn), std = vec(net, nIn);
        int L = (int) num(net);
        double[][][] w = new double[L][][];
        double[][] b = new double[L][];
        for (int l = 0; l < L; l++) {
            int out = (int) num(net), in = (int) num(net);
            w[l] = new double[out][];
            for (int o = 0; o < out; o++) w[l][o] = vec(net, in);
            b[l] = vec(net, out);
        }
        GpiLiteNet model = new GpiLiteNet(mean, std, w, b);
        StreamTokenizer t = tok(a[0]);
        int n = (int) num(t);
        StringBuilder sb = new StringBuilder();
        for (int c = 0; c < n; c++) {
            int wd = (int) num(t), ht = (int) num(t);
            int[] px = new int[wd * ht];
            for (int i = 0; i < px.length; i++) px[i] = (int) num(t);
            double[] f = GpiLiteFeatures.fromPixels(px, wd, ht);
            double[] p = model.predict(f);
            for (double v : f) sb.append(String.format(Locale.US, "%.12g ", v));
            sb.append("|");
            for (double v : p) sb.append(String.format(Locale.US, " %.12g", v));
            sb.append('\n');
        }
        System.out.print(sb);
    }

    static StreamTokenizer tok(String path) throws Exception {
        StreamTokenizer t = new StreamTokenizer(new BufferedReader(new FileReader(path)));
        t.resetSyntax();
        t.wordChars('!', '~');
        t.whitespaceChars(0, ' ');
        return t;
    }

    static double num(StreamTokenizer t) throws Exception { t.nextToken(); return Double.parseDouble(t.sval); }

    static double[] vec(StreamTokenizer t, int n) throws Exception {
        double[] v = new double[n];
        for (int i = 0; i < n; i++) v[i] = num(t);
        return v;
    }
}
