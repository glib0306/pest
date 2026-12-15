package com.gpi.app.data;

import android.content.Context;

import com.gpi.app.core.Db;
import com.gpi.app.core.Pickers;
import com.gpi.app.core.Row;

import java.util.List;

/** Read access to crops and hosts, with the counts the lists show. Screens use this instead of SQL. */
public final class CropRepo {
    private CropRepo() {}

    private static String listSql() {
        return "SELECT c.*, (SELECT COUNT(*) FROM varieties v WHERE v.crop_id=c.id) nv, " +
                count("np", Pickers.PEST) + ", " + count("nd", Pickers.DISEASE) + ", " + count("nw", Pickers.WEED) + " FROM crops c WHERE ";
    }

    private static String count(String alias, String part) {
        return "(SELECT COUNT(*) FROM pest_hosts h JOIN pests p ON p.id=h.pest_id WHERE h.crop_id=c.id AND p.category IN " + Pickers.catSql(part) + ") " + alias;
    }

    /** Crops of a host category, by name; columns nv (varieties), np/nd/nw (pests, diseases, weeds). */
    public static List<Row> byCategory(Context c, String category) {
        return Db.get(c).rows(listSql() + "c.category=? ORDER BY c.name", category);
    }

    /** Crops whose name, scientific or Chinese name, or one of whose varieties, matches {@code q}. */
    public static List<Row> search(Context c, String q) {
        String like = "%" + q + "%";
        return Db.get(c).rows(listSql() + "(c.name LIKE ? OR c.scientific_name LIKE ? OR c.name_zh LIKE ? " +
                "OR c.id IN (SELECT crop_id FROM varieties WHERE name LIKE ?)) ORDER BY c.name", like, like, like, like);
    }

    public static long countInCategory(Context c, String category) {
        return Db.get(c).num("SELECT COUNT(*) FROM crops WHERE category=?", category);
    }

    public static Row get(Context c, long id) {
        return Db.get(c).row("SELECT * FROM crops WHERE id=?", id);
    }

    public static ReferencePhoto photo(Context c, Row crop) {
        return MediaRepo.crop(c, crop.s("code"));
    }
}
