package com.gpi.app.ai;

import android.graphics.Bitmap;

/** Test stand-in: the parity images are below the 2048 px limit, so no scaling happens. */
public final class ImageTools {
    public static Bitmap scaleToMax(Bitmap b, int max) {
        if (Math.max(b.getWidth(), b.getHeight()) > max) throw new IllegalStateException("test images must be <= " + max);
        return b;
    }
}
