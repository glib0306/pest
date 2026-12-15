package com.gpi.app.ai;

import android.graphics.Bitmap;

import java.util.List;

/** Test stand-in with the two types GpiLiteModel uses (same shape as the app's ModelRegistry). */
public final class ModelRegistry {
    public static class Prediction {
        public String label;
        public float confidence;
        public Prediction(String l, float c) { label = l; confidence = c; }
    }

    public interface Classifier {
        String versionLabel();
        String type();
        List<Prediction> classify(Bitmap image) throws Exception;
    }
}
