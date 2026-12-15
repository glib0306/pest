package com.gpi.app.data;

import android.content.ContentValues;
import android.content.Context;

import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;

import java.util.List;

/** Varieties (cultivars, hybrids, lines, strains, races) of a crop. */
public final class VarietyRepo {
    private VarietyRepo() {}

    /** Varieties of a crop by name; column nr = resistance records for organisms of {@code part} (all parts when null). */
    public static List<Row> ofCrop(Context c, long cropId, String part) {
        String in = part == null ? "" : " AND p.category IN " + Pickers.catSql(part);
        return Db.get(c).rows("SELECT v.*, (SELECT COUNT(*) FROM variety_reactions r JOIN pests p ON p.id=r.pest_id WHERE r.variety_id=v.id" + in + ") nr " +
                "FROM varieties v WHERE v.crop_id=? ORDER BY v.name", cropId);
    }

    /** License price of a catalog variety, e.g. "USD 20" or "USD 12.50"; null for local records without a price. */
    public static String price(Row v) {
        if (v == null || !v.has("licence_price")) return null;
        double p = v.d("licence_price");
        if (Double.isNaN(p)) return null;
        String amount = p == Math.rint(p) ? String.valueOf((long) p) : String.format(java.util.Locale.US, "%.2f", p);
        return (v.has("licence_currency") ? v.s("licence_currency") + " " : "") + amount;
    }

    public static long count(Context c, long cropId) {
        return Db.get(c).num("SELECT COUNT(*) FROM varieties WHERE crop_id=?", cropId);
    }

    /** Adds a user's local variety record and queues it for export to other devices. */
    public static long addLocal(Context c, long cropId, String name, String type, String user) {
        ContentValues cv = new ContentValues();
        cv.put("crop_id", cropId);
        cv.put("name", name);
        cv.put("variety_type", type);
        cv.put("origin", "Local record");
        cv.put("source", "Added by " + user);
        cv.put("verification_status", "user");
        Db db = Db.get(c);
        long id = db.insert("varieties", cv);
        db.audit("variety.add", name);
        db.queue("varieties", id, "insert");
        return id;
    }

    /** Photo for a variety row: its own, or the crop's marked representative. */
    public static ReferencePhoto photo(Context c, Row variety, Row crop) {
        return MediaRepo.variety(c, variety.l("catalog_id"), crop.s("code"), crop.s("name"));
    }
}
