package com.gpi.app.logic;

import android.content.Context;

import com.gpi.app.core.Db;
import com.gpi.app.core.Row;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Resistance to a mode-of-action group (DEC-66, GPI-DOC-12 §10 item 6).
 *
 * <p>GPI ships no resistance case. A case is shown only when it came from a signed package or from the user, and
 * it is always shown with the source it carries. GPI never concludes that an organism is resistant from its own
 * data; what it does report from the user's own records is how often one group has been used on a field, which is
 * a fact about those records and not a claim about resistance.
 */
public final class Resistance {
    private Resistance() {}

    /** Mode-of-action classifications, as the groups are published. */
    public static final String[] SYSTEMS = {"HRAC", "IRAC", "FRAC"};

    /**
     * The classification a group belongs to, from the organism's category: weeds HRAC (herbicides),
     * diseases FRAC (fungicides), everything else IRAC (insecticides and acaricides). The category is mapped
     * through {@link com.gpi.app.core.Pickers#partOf(String)}, the same mapping the rest of the app uses.
     */
    public static String systemFor(String category) {
        String part = com.gpi.app.core.Pickers.partOf(category);
        if ("weed".equals(part)) return "HRAC";
        if ("disease".equals(part)) return "FRAC";
        return "IRAC";
    }

    /** Documented cases for one organism, newest first. */
    public static List<Row> cases(Context c, long pestId) {
        return Db.get(c).rows("SELECT * FROM resistance_cases WHERE pest_id=? ORDER BY first_year DESC, id DESC", pestId);
    }

    /** Documented cases for one organism and one group (group compared without case or spaces). */
    public static List<Row> cases(Context c, long pestId, String moaGroup) {
        List<Row> out = new ArrayList<>();
        if (moaGroup == null || moaGroup.trim().isEmpty()) return out;
        String want = norm(moaGroup);
        for (Row r : cases(c, pestId)) if (norm(r.s("moa_group")).equals(want)) out.add(r);
        return out;
    }

    /** "HRAC 2 · China · first recorded 2015 · source" for one case. */
    public static String line(Row r) {
        StringBuilder b = new StringBuilder();
        b.append(r.s("moa_system")).append(' ').append(r.s("moa_group"));
        if (r.has("country")) b.append(" · ").append(r.s("country"));
        if (r.has("first_year") && r.l("first_year") > 0) b.append(" · ").append(r.l("first_year"));
        if (r.has("active_ingredient")) b.append(" · ").append(r.s("active_ingredient"));
        return b.toString();
    }

    static String norm(String s) { return s == null ? "" : s.replace(" ", "").toUpperCase(Locale.US); }

    /**
     * How often this mode-of-action group was applied against this organism on this field in the last year,
     * counted from the user's own applied treatments. Returns 0 when the group or the field is unknown.
     */
    public static int timesUsed(Context c, Long fieldId, Long pestId, String moaGroup) {
        if (fieldId == null || pestId == null || moaGroup == null || moaGroup.trim().isEmpty()) return 0;
        long since = System.currentTimeMillis() - 365L * 86400000L;
        int n = 0;
        for (Row r : Db.get(c).rows("SELECT moa_group FROM treatments WHERE field_id=? AND pest_id=? AND applied_date>=? AND moa_group IS NOT NULL", fieldId, pestId, since))
            if (norm(r.s("moa_group")).equals(norm(moaGroup))) n++;
        return n;
    }
}
