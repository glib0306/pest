package com.gpi.app.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Farms, fields and plots (AgriGuard: plots inside fields). Locations form a tree in field_locations: a farm has no
 * parent, a field or greenhouse belongs to a farm, a plot belongs to a field. Records made on a plot count for its
 * field and its farm.
 */
public final class Locations {
    private Locations() {}

    /**
     * SQL, in brackets: the location given as the one argument and every location under it, for
     * {@code field_id IN } + UNDER. A farm gives its fields and plots, a field its plots, a plot itself.
     */
    public static final String UNDER = "(WITH RECURSIVE under_loc(id) AS (SELECT CAST(? AS INTEGER) "
            + "UNION ALL SELECT l.id FROM field_locations l JOIN under_loc u ON l.parent_id=u.id) SELECT id FROM under_loc)";

    /** As UNDER, with the id written in (for SQL built without arguments). */
    public static String under(long id) { return UNDER.replace("CAST(? AS INTEGER)", String.valueOf(id)); }

    /** The farm a location belongs to (the location itself for a farm); null if there is none. */
    public static Row farmOf(Db db, Row loc) {
        Row r = loc;
        for (int guard = 0; r != null && r.has("parent_id") && guard < 8; guard++)
            r = db.row("SELECT * FROM field_locations WHERE id=?", r.l("parent_id"));
        return r;
    }

    /** "Farm / Field / Plot" for a location id; empty if it does not exist. */
    public static String path(Db db, long id) {
        List<String> names = new ArrayList<>();
        Row r = db.row("SELECT * FROM field_locations WHERE id=?", id);
        for (int guard = 0; r != null && guard < 8; guard++) {
            names.add(r.s("name"));
            r = r.has("parent_id") ? db.row("SELECT * FROM field_locations WHERE id=?", r.l("parent_id")) : null;
        }
        Collections.reverse(names);
        return android.text.TextUtils.join(" / ", names);
    }
}
