package android.graphics;

/** Desktop stand-in for android.graphics.Bitmap: just a packed-pixel array (tests only). */
public class Bitmap {
    private final int w, h;
    private final int[] px;
    public Bitmap(int w, int h, int[] px) { this.w = w; this.h = h; this.px = px; }
    public static Bitmap createScaledBitmap(Bitmap src, int w, int h, boolean filter) {
        throw new UnsupportedOperationException("tests pass pixels at the working size");
    }
    public int getWidth() { return w; }
    public int getHeight() { return h; }
    public void getPixels(int[] out, int offset, int stride, int x, int y, int width, int height) {
        for (int r = 0; r < height; r++) System.arraycopy(px, (y + r) * w + x, out, offset + r * stride, width);
    }
}
