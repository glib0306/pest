package com.gpi.app.core;

import android.content.Context;

import java.io.File;

/** Local storage layout (SRS 4.9 + DEC-32). Reachable over USB at Android/data/com.gpi.app/files/GPI. */
public final class Paths {
    private Paths() {}

    public static File root(Context c) {
        File base = c.getExternalFilesDir(null);
        if (base == null) base = c.getFilesDir();
        File f = new File(base, "GPI");
        if (!f.exists()) f.mkdirs();
        return f;
    }

    public static File dir(Context c, String sub) {
        File f = new File(root(c), sub);
        if (!f.exists()) f.mkdirs();
        return f;
    }

    public static File images(Context c) { return dir(c, "Images"); }
    public static File reports(Context c) { return dir(c, "Reports"); }
    public static File backups(Context c) { return dir(c, "Backups"); }
    public static File exports(Context c) { return dir(c, "Exports"); }
    public static File packages(Context c) { return dir(c, "Packages"); }
    public static File models(Context c) { return dir(c, "AI/Models"); }
    public static File maps(Context c) { return dir(c, "Maps"); }
    /** Photos taught for on-phone self-study, one folder per organism code (copy to a PC for self-study/). */
    public static File selfStudy(Context c) { return dir(c, "AI/SelfStudy"); }

    public static void ensureAll(Context c) {
        String[] subs = {"Images", "Reports", "Backups", "Exports", "Packages", "Licenses", "Maps", "Learning",
                "AI/Models/PestClassifier", "AI/Models/PestDetector", "AI/Models/LeafSymptom", "AI/Models/CropClassifier",
                "AI/Models/SpeciesComparison", "AI/Models/PestRisk", "AI/Models/KnowledgeAssistant",
                "AI/Labels", "AI/Metadata", "AI/Validation", "AI/ModelReports", "AI/SelfStudy"};
        for (String s : subs) dir(c, s);
    }
}
