package com.gpi.app.data;

import android.content.Context;

import com.gpi.app.core.Db;
import com.gpi.app.core.Row;

import java.util.HashMap;
import java.util.Map;

/**
 * Reference photos of crops and varieties (table {@code media}, merged from the bundled reference database).
 * The table is small, so it is read once and kept in memory; {@link #invalidate()} drops it after a restore.
 */
public final class MediaRepo {
    private static Map<String, ReferencePhoto> cache;

    private MediaRepo() {}

    public static synchronized void invalidate() { cache = null; }

    private static synchronized Map<String, ReferencePhoto> all(Context c) {
        if (cache == null) {
            Map<String, ReferencePhoto> m = new HashMap<>();
            for (Row r : Db.get(c).rows("SELECT * FROM media")) {
                m.put(r.s("kind") + ":" + r.s("key"), new ReferencePhoto("asset:" + r.s("file"), r.s("title"), r.s("author"),
                        r.s("license"), r.s("license_url"), r.s("source_url"), false, null));
            }
            cache = m;
        }
        return cache;
    }

    /** Photo of a crop (by crops.code), or null. */
    public static ReferencePhoto crop(Context c, String cropCode) {
        return cropCode == null ? null : all(c).get("crop:" + cropCode);
    }

    /** Photo of a pest, disease or weed (by pests.code), or null. */
    public static ReferencePhoto pest(Context c, String pestCode) {
        return pestCode == null ? null : all(c).get("pest:" + pestCode);
    }

    /**
     * Photo of a variety: its own photo when one is licensed for it, otherwise the crop's photo marked
     * "representative". Null when neither exists.
     */
    public static ReferencePhoto variety(Context c, long catalogId, String cropCode, String cropName) {
        if (catalogId > 0) {
            ReferencePhoto own = all(c).get("variety:" + catalogId);
            if (own != null) return own;
        }
        ReferencePhoto cp = crop(c, cropCode);
        return cp == null ? null : cp.asRepresentative(cropName);
    }
}
