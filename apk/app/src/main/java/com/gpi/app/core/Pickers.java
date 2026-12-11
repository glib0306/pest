package com.gpi.app.core;

import android.content.ContentValues;
import android.content.Context;
import android.text.InputType;

import com.gpi.app.license.LicenseManager;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Shared selection dialogs for farms, fields, crops, varieties, stages and pests. */
public final class Pickers {
    private Pickers() {}

    public interface OnRow { void row(Row r); }

    /** The three main parts of GPI. Every organism category belongs to exactly one part. */
    public static final String PEST = "pest", DISEASE = "disease", WEED = "weed";
    public static final String[] PARTS = {PEST, DISEASE, WEED};
    public static final String[] PART_LABELS = {"Pests", "Diseases", "Weeds"};
    public static final String[] PART_EMOJI = {"🐛", "🍄", "🌿"};

    /** Organism categories: code -> {plural label, emoji, part}. */
    public static final Map<String, String[]> CATS = new LinkedHashMap<>();
    static {
        CATS.put("insect", new String[]{"Insects", "🐛", PEST});
        CATS.put("mite", new String[]{"Mites", "🕷", PEST});
        CATS.put("nematode", new String[]{"Nematodes", "🦠", PEST});
        CATS.put("mollusk", new String[]{"Mollusks", "🐌", PEST});
        CATS.put("rodent", new String[]{"Rodents", "🐀", PEST});
        CATS.put("bird", new String[]{"Birds", "🐦", PEST});
        CATS.put("storage", new String[]{"Storage pests", "🐞", PEST});
        CATS.put("livestock", new String[]{"Livestock pests", "🐄", PEST});
        CATS.put("sericulture", new String[]{"Sericulture pests", "🦋", PEST});
        CATS.put("fungus", new String[]{"Fungal diseases", "🍄", DISEASE});
        CATS.put("bacterium", new String[]{"Bacterial diseases", "🧫", DISEASE});
        CATS.put("virus", new String[]{"Viral diseases", "🧬", DISEASE});
        CATS.put("silkworm_disease", new String[]{"Silkworm diseases", "🧪", DISEASE});
        CATS.put("broadleaf", new String[]{"Broadleaf weeds", "🌿", WEED});
        CATS.put("grass", new String[]{"Grass weeds", "🌾", WEED});
        CATS.put("sedge", new String[]{"Sedges", "🌱", WEED});
        CATS.put("parasitic", new String[]{"Parasitic weeds", "🥀", WEED});
        CATS.put("aquatic", new String[]{"Aquatic weeds", "💧", WEED});
    }

    public static String catEmoji(String cat) { String[] v = CATS.get(cat); return v == null ? "🐛" : v[1]; }
    public static String catLabel(String cat) { String[] v = CATS.get(cat); return v == null ? Ui.cap(cat) : v[0]; }
    public static String partOf(String cat) { String[] v = CATS.get(cat); return v == null ? PEST : v[2]; }

    public static int partIndex(String part) {
        for (int i = 0; i < PARTS.length; i++) if (PARTS[i].equals(part)) return i;
        return -1;
    }
    public static String partLabel(String part) { int i = partIndex(part); return i < 0 ? "Pests, diseases & weeds" : PART_LABELS[i]; }
    public static String partEmoji(String part) { int i = partIndex(part); return i < 0 ? "🔍" : PART_EMOJI[i]; }
    /** Singular noun: pest / disease / weed. */
    public static String partWord(String part) { return part == null ? "entry" : part; }

    public static List<String> catsOf(String part) {
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String[]> e : CATS.entrySet()) if (part == null || e.getValue()[2].equals(part)) out.add(e.getKey());
        return out;
    }

    /** SQL list literal of the categories of a part, e.g. ('fungus','bacterium'). Built from constants only. */
    public static String catSql(String part) {
        StringBuilder sb = new StringBuilder("(");
        for (String c : catsOf(part)) { if (sb.length() > 1) sb.append(','); sb.append('\'').append(c).append('\''); }
        return sb.append(')').toString();
    }

    /** Host categories (crops, vegetables, fruits, trees, flowers, sericulture). */
    public static final String[] CROP_CATS = {"crop", "vegetable", "fruit", "tree", "flower", "sericulture"};
    public static final String[] CROP_CAT_LABELS = {"Field crops", "Vegetables", "Fruits", "Trees", "Flowers", "Sericulture"};
    public static final String[] CROP_CAT_EMOJI = {"🌾", "🥕", "🍎", "🌳", "🌸", "🐛"};

    public static String cropCatLabel(String c) {
        for (int i = 0; i < CROP_CATS.length; i++) if (CROP_CATS[i].equals(c)) return CROP_CAT_LABELS[i];
        return Ui.cap(c);
    }

    static final String CROP_ORDER = "CASE category WHEN 'crop' THEN 0 WHEN 'vegetable' THEN 1 WHEN 'fruit' THEN 2 WHEN 'tree' THEN 3 WHEN 'flower' THEN 4 ELSE 5 END";

    public static void fromRows(Context c, String title, List<Row> rows, String[] labels, OnRow cb) {
        if (rows.isEmpty()) { Ui.toast(c, "Nothing to choose yet."); return; }
        Ui.pick(c, title, labels, i -> cb.row(rows.get(i)));
    }

    public static void crop(Context c, OnRow cb) {
        List<Row> rows = Db.get(c).rows("SELECT * FROM crops ORDER BY " + CROP_ORDER + ", name");
        String[] l = new String[rows.size()];
        for (int i = 0; i < l.length; i++) l[i] = rows.get(i).s("emoji") + "  " + rows.get(i).s("name") + "  ·  " + cropCatLabel(rows.get(i).s("category"));
        fromRows(c, "Select crop", rows, l, cb);
    }

    public static void variety(Context c, long cropId, OnRow cb) {
        List<Row> rows = Db.get(c).rows("SELECT * FROM varieties WHERE crop_id=? ORDER BY name", cropId);
        String[] l = new String[rows.size()];
        java.util.Set<Long> licensed = LicenseManager.licensedVarietyIds(c, null);
        for (int i = 0; i < l.length; i++) {
            Row r = rows.get(i);
            l[i] = r.s("name") + "  (" + r.s("variety_type") + ")" + (licensed.contains(r.l("id")) ? "  ✓ Licensed" : "");
        }
        fromRows(c, "Select variety", rows, l, cb);
    }

    public static List<Row> stages(Context c, long cropId) {
        Db db = Db.get(c);
        List<Row> own = db.rows("SELECT * FROM crop_stages WHERE crop_id=? ORDER BY stage_order", cropId);
        if (!own.isEmpty()) return own;
        String cat = db.str("SELECT category FROM crops WHERE id=?", cropId);
        return db.rows("SELECT * FROM crop_stages WHERE crop_id IS NULL AND category=? ORDER BY stage_order", cat);
    }

    public static void stage(Context c, long cropId, OnRow cb) {
        List<Row> rows = stages(c, cropId);
        String[] l = new String[rows.size()];
        for (int i = 0; i < l.length; i++) l[i] = rows.get(i).s("name");
        fromRows(c, "Growth stage", rows, l, cb);
    }

    public static void farm(Context c, OnRow cb, Runnable onAdded) {
        List<Row> rows = Db.get(c).rows("SELECT * FROM field_locations WHERE parent_id IS NULL ORDER BY name");
        List<String> l = new ArrayList<>();
        for (Row r : rows) l.add("🏡  " + r.s("name"));
        l.add("＋ Add farm");
        Ui.pick(c, "Farm / location", l.toArray(new String[0]), i -> {
            if (i == rows.size()) addLocation(c, null, "farm", onAdded); else cb.row(rows.get(i));
        });
    }

    public static void field(Context c, long farmId, OnRow cb, Runnable onAdded) {
        List<Row> rows = Db.get(c).rows("SELECT * FROM field_locations WHERE parent_id=? ORDER BY name", farmId);
        List<String> l = new ArrayList<>();
        for (Row r : rows) l.add(("greenhouse".equals(r.s("type")) ? "🏠  " : "🌱  ") + r.s("name") + "  (" + r.s("type") + ")");
        l.add("＋ Add field or greenhouse");
        Ui.pick(c, "Field / plot", l.toArray(new String[0]), i -> {
            if (i == rows.size()) {
                Ui.pick(c, "Type", new String[]{"Field", "Greenhouse"}, t -> addLocation(c, farmId, t == 0 ? "field" : "greenhouse", onAdded));
            } else cb.row(rows.get(i));
        });
    }

    public static void addLocation(Context c, Long parentId, String type, Runnable done) {
        Ui.input(c, "New " + type, "Name", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS, name -> {
            if (name.isEmpty()) return;
            ContentValues v = new ContentValues();
            if (parentId != null) v.put("parent_id", parentId);
            v.put("type", type);
            v.put("name", name);
            v.put("created_at", System.currentTimeMillis());
            long id = Db.get(c).insert("field_locations", v);
            Db.get(c).audit("location.add", type + " " + name);
            Db.get(c).queue("field_locations", id, "insert");
            if (done != null) done.run();
        });
    }

    /** Pests, diseases and weeds: those recorded on the crop first, then all others. */
    public static void pest(Context c, Long cropId, OnRow cb) { pest(c, cropId, null, cb); }

    public static void pest(Context c, Long cropId, String part, OnRow cb) {
        String sql = "SELECT p.id, p.scientific_name, p.category, (SELECT group_concat(name,' · ') FROM (SELECT name FROM pest_names n WHERE n.pest_id=p.id AND n.is_primary=1 ORDER BY n.language)) cn, " +
                (cropId != null ? "(SELECT COUNT(*) FROM pest_hosts h WHERE h.pest_id=p.id AND h.crop_id=" + cropId + ")" : "0") + " host " +
                "FROM pests p " + (part != null ? "WHERE p.category IN " + catSql(part) + " " : "") + "ORDER BY host DESC, p.scientific_name";
        List<Row> rows = Db.get(c).rows(sql);
        String[] l = new String[rows.size()];
        for (int i = 0; i < l.length; i++) {
            Row r = rows.get(i);
            l[i] = catEmoji(r.s("category")) + "  " + r.s("scientific_name") + " — " + r.s("cn") + (r.l("host") > 0 ? "  ★" : "");
        }
        String what = part == null ? "pest, disease or weed" : part;
        fromRows(c, cropId != null ? "Select " + what + " (★ = recorded on this crop)" : "Select " + what, rows, l, cb);
    }
}
