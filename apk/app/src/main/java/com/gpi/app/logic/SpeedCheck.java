package com.gpi.app.logic;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Build;
import android.os.SystemClock;

import com.gpi.app.ai.AiModel;
import com.gpi.app.ai.ImageTools;
import com.gpi.app.ai.ModelRegistry;
import com.gpi.app.core.Db;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Speed check on the phone in hand (GPI-DOC-12 §10 item 9, DEC-69).
 *
 * <p>Times the steps an identification runs, on a fixed test photo, with the AI models active on this phone, plus
 * one encyclopedia search. Each step runs once to warm up and then {@link #RUNS} times; the median is reported. The
 * result names the phone, so runs on different phones can be compared. It measures this phone only: GPI states no
 * speed for phones it was not run on.
 *
 * <p>The pauses the identification screen adds between steps so they can be read are not part of these times.
 */
public final class SpeedCheck {
    private SpeedCheck() {}

    public static final int RUNS = 5;
    /** Bundled reference photo used as the test image, enlarged to the size GPI keeps of a camera photo. */
    public static final String PHOTO = "img/pest/PHYTIN.jpg";
    public static final int PHOTO_W = 1600, PHOTO_H = 1200;

    public static final class Step {
        public final String name;
        public final long medianMs, minMs, maxMs;
        Step(String name, long[] ms) {
            this.name = name;
            long[] s = ms.clone();
            Arrays.sort(s);
            medianMs = s[s.length / 2];
            minMs = s[0];
            maxMs = s[s.length - 1];
        }
    }

    public static final class Result {
        public final List<Step> steps = new ArrayList<>();
        /** Sum of the medians of the steps one single-photo identification runs. */
        public long identifyMs;
        public String device, android, memory, cores, notes = "";
        /** True when the phone reports itself as an emulator: then the times describe the computer running it. */
        public boolean emulator;
    }

    interface Job { void run() throws Exception; }

    private static Step time(String name, Job j) throws Exception { return time(name, null, j); }

    /** before runs ahead of each timed run and is not counted. */
    private static Step time(String name, Runnable before, Job j) throws Exception {
        if (before != null) before.run();
        j.run();                                    // warm-up: first use loads code
        long[] ms = new long[RUNS];
        for (int i = 0; i < RUNS; i++) {
            if (before != null) before.run();
            long t = SystemClock.elapsedRealtimeNanos();
            j.run();
            ms[i] = (SystemClock.elapsedRealtimeNanos() - t) / 1_000_000L;
        }
        return new Step(name, ms);
    }

    /**
     * Common signs of an emulator. Some emulators report a real phone's maker and model, so the system property
     * ro.boot.qemu / ro.kernel.qemu is read as well. A phone that hides all of these is not detected.
     * The property is read through the hidden SystemProperties class; where that is refused, only the build
     * fields count, so nothing breaks.
     */
    @android.annotation.SuppressLint("PrivateApi")
    static boolean emulator() {
        String f = (Build.FINGERPRINT + " " + Build.HARDWARE + " " + Build.PRODUCT + " " + Build.MODEL).toLowerCase(Locale.US);
        if (f.contains("generic") || f.contains("emulator") || f.contains("goldfish") || f.contains("ranchu")
                || f.contains("sdk_gphone") || f.contains("vbox")) return true;
        for (String k : new String[]{"ro.boot.qemu", "ro.kernel.qemu"}) {
            try {
                Object v = Class.forName("android.os.SystemProperties").getMethod("get", String.class).invoke(null, k);
                if ("1".equals(v)) return true;
            } catch (Exception ignored) {
                // not readable on this phone: rely on the build fields above
            }
        }
        return false;
    }

    /** Runs the check; takes several seconds, so call it off the main thread. */
    public static Result run(Context c) throws Exception {
        Result r = new Result();
        r.device = (Build.MANUFACTURER + " " + Build.MODEL).trim();
        r.android = "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")";
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        if (am != null) am.getMemoryInfo(mi);
        r.memory = String.format(Locale.US, "%.1f GB", mi.totalMem / 1073741824.0);
        r.cores = String.valueOf(Runtime.getRuntime().availableProcessors());
        r.emulator = emulator();

        final Bitmap[] photo = new Bitmap[1];
        Step load = time("Prepare the photo (decode, scale to 1600 px)", () -> {
            Bitmap small;
            try (InputStream in = c.getAssets().open(PHOTO)) { small = BitmapFactory.decodeStream(in); }
            Bitmap big = Bitmap.createScaledBitmap(small, PHOTO_W, PHOTO_H, true);
            photo[0] = ImageTools.scaleToMax(big, ImageTools.WORK_SIZE);
        });
        r.steps.add(load);
        r.identifyMs += load.medianMs;
        final Bitmap img = photo[0];
        Step q = time("Photo quality check", () -> ImageTools.assess(img));
        r.steps.add(q);
        r.identifyMs += q.medianMs;

        List<AiModel> active = ModelRegistry.activeClassifiers(c);
        if (active.isEmpty()) r.notes = "No AI model is active, so no model was timed.";
        // Models built on the shared feature extractor (HeadModel) read the features it keeps of the last photo,
        // as they do in an identification: the extractor is timed once on its own, on a photo it has not seen
        // (a mutable copy with one pixel touched before each run), and the models after it on the same photo.
        boolean shared = false;
        for (AiModel m : active) shared |= m instanceof com.gpi.app.ai.HeadModel;
        if (shared) {
            final com.gpi.app.ai.FeatureExtractor fx = com.gpi.app.ai.FeatureExtractor.get(c);
            final Bitmap probe = img.copy(Bitmap.Config.ARGB_8888, true);
            Step f = time("Shared photo features (" + fx.version + ")", () -> probe.setPixel(0, 0, probe.getPixel(0, 0) ^ 1), () -> fx.embed(probe));
            r.steps.add(f);
            r.identifyMs += f.medianMs;
            fx.embed(img);   // the models below then find the features of this photo, as in an identification
        }
        for (final AiModel m : active) {
            Step s = time(m.type() + " (" + m.versionLabel() + ")", () -> m.classify(img));
            r.steps.add(s);
            r.identifyMs += s.medianMs;
            if ("LeafSymptom".equals(m.type()) && m.locate(img) != null) {
                Step l = time("Symptom areas on the photo (" + m.versionLabel() + ")", () -> m.locate(img));
                r.steps.add(l);
                // the identification screen runs this only for a model validated on real field photos
                if (m.fieldValidated()) r.identifyMs += l.medianMs;
            }
        }
        final Db db = Db.get(c);
        r.steps.add(time("Encyclopedia search (\"rice\")", () -> db.rows(
                "SELECT p.id FROM pests p WHERE p.id IN (SELECT docid FROM pest_fts WHERE pest_fts MATCH ?) " +
                "OR p.id IN (SELECT pest_id FROM pest_names WHERE name LIKE ?) OR p.id IN (SELECT pest_id FROM pest_synonyms WHERE name LIKE ?)",
                "rice*", "%rice%", "%rice%")));
        return r;
    }
}
