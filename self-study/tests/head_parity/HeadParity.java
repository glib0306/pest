import com.gpi.app.ai.HeadTrainer;
import java.io.*;
import java.nio.*;
import java.nio.file.*;

/** Trains HeadTrainer on vectors from a .bin file and writes test probabilities (PC check of the on-phone trainer). */
public class HeadParity {
    static float[][] mat(ByteBuffer b, int n, int d) { float[][] m = new float[n][d]; for (int i = 0; i < n; i++) for (int j = 0; j < d; j++) m[i][j] = b.getFloat(); return m; }
    public static void main(String[] a) throws Exception {
        ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(Paths.get(a[0]))).order(ByteOrder.LITTLE_ENDIAN);
        int n = b.getInt(), m = b.getInt(), d = b.getInt(), k = b.getInt();
        float[][] x = mat(b, n, d); int[] y = new int[n]; for (int i = 0; i < n; i++) y[i] = b.getInt();
        float[][] tx = mat(b, m, d); int[] ty = new int[m]; for (int i = 0; i < m; i++) ty[i] = b.getInt();
        long t0 = System.nanoTime();
        HeadTrainer.Head h = HeadTrainer.train(x, y, k);
        double sec = (System.nanoTime() - t0) / 1e9;
        double temp = HeadTrainer.fitTemperature(h, tx, ty);
        try (DataOutputStream o = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(a[1])))) {
            ByteBuffer ob = ByteBuffer.allocate(8 * (1 + m * k)).order(ByteOrder.LITTLE_ENDIAN);
            ob.putDouble(temp);
            for (float[] r : tx) for (double v : h.logits(r)) ob.putDouble(v);
            o.write(ob.array());
        }
        System.out.printf("trained n=%d d=%d k=%d in %.1f s, temperature %.2f%n", n, d, k, sec, temp);
    }
}
