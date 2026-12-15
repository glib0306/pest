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
        CATS.put("sericulture", new String[]{"Sericulture pests", "🪲", PEST});   // 🦋 stays the sericulture crop group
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
    /** One organism's kind ("Broadleaf weed"); in Chinese the label itself, which has no plural. */
    public static String catSingular(Context c, String cat) {
        return I18n.zh(c) ? I18n.tr(c, catLabel(cat)) : catLabel(cat).replaceAll("s$", "");
    }
    public static String partOf(String cat) { String[] v = CATS.get(cat); return v == null ? PEST : v[2]; }

    public static int partIndex(String part) {
        for (int i = 0; i < PARTS.length; i++) if (PARTS[i].equals(part)) return i;
        return -1;
    }
    public static String partLabel(String part) { int i = partIndex(part); return i < 0 ? "Pests, diseases & weeds" : PART_LABELS[i]; }
    /** The label inside a sentence: lowercase in English, the Chinese label in Chinese (a lowercased label has no translation). */
    public static String partNoun(Context c, String part) {
        return I18n.zh(c) ? I18n.tr(c, partLabel(part)) : partLabel(part).toLowerCase(java.util.Locale.ROOT);
    }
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
    public static final String[] CROP_CAT_EMOJI = {"🌽", "🥕", "🍎", "🌳", "🌷", "🦋"};

    public static String cropCatLabel(String c) {
        for (int i = 0; i < CROP_CATS.length; i++) if (CROP_CATS[i].equals(c)) return CROP_CAT_LABELS[i];
        return Ui.cap(c);
    }

    static final String CROP_ORDER = "CASE category WHEN 'crop' THEN 0 WHEN 'vegetable' THEN 1 WHEN 'fruit' THEN 2 WHEN 'tree' THEN 3 WHEN 'flower' THEN 4 ELSE 5 END";

    public static void fromRows(Context c, String title, List<Row> rows, String[] labels, OnRow cb) {
        if (rows.isEmpty()) { Ui.toast(c, "Nothing to choose yet."); return; }
        Ui.pick(c, title, labels, i -> cb.row(rows.get(i)));
    }

    public static void crop(Context c, OnRow cb) { crop(c, null, cb); }

    /** Crop picker; the crops in suggested (by code, e.g. the photo's best guesses) are listed first and marked. */
    public static void crop(Context c, List<String> suggested, OnRow cb) {
        List<Row> all = Db.get(c).rows("SELECT * FROM crops ORDER BY " + CROP_ORDER + ", name");
        List<Row> rows = new java.util.ArrayList<>();
        if (suggested != null) for (String code : suggested) for (Row r : all) if (code.equals(r.s("code")) && !rows.contains(r)) rows.add(r);
        int top = rows.size();
        for (Row r : all) if (!rows.contains(r)) rows.add(r);
        String[] l = new String[rows.size()];
        for (int i = 0; i < l.length; i++)
            l[i] = (i < top ? "📷 " : "") + rows.get(i).s("emoji") + "  " + rows.get(i).s("name") + "  ·  " + (i < top ? "Photo guess" : cropCatLabel(rows.get(i).s("category")));
        fromRows(c, "Select crop", rows, l, cb);
    }

    public static void variety(Context c, long cropId, OnRow cb) {
        List<Row> rows = Db.get(c).rows("SELECT * FROM varieties WHERE crop_id=? ORDER BY name", cropId);
        String[] l = new String[rows.size()];
        java.util.Set<Long> licensed = LicenseManager.licensedVarietyIds(c, null);
        for (int i = 0; i < l.length; i++) {
            Row r = rows.get(i);
            String price = com.gpi.app.data.VarietyRepo.price(r);
            l[i] = r.s("name") + "  (" + r.s("variety_type") + ")" + (licensed.contains(r.l("id")) ? "  ✓ Licensed"
                    : price != null ? "  · License " + price : "");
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
        // each field, then the plots inside it ("Field › Plot"): a record can be made on a whole field or on one plot
        List<Row> rows = new ArrayList<>();
        List<String> l = new ArrayList<>();
        for (Row r : Db.get(c).rows("SELECT * FROM field_locations WHERE parent_id=? ORDER BY name", farmId)) {
            rows.add(r);
            l.add(("greenhouse".equals(r.s("type")) ? "🏠  " : "🌱  ") + r.s("name") + "  (" + I18n.tr(c, r.s("type")) + ")");
            for (Row p : Db.get(c).rows("SELECT * FROM field_locations WHERE parent_id=? ORDER BY name", r.l("id"))) {
                rows.add(p);
                l.add("      ▫️  " + r.s("name") + " › " + p.s("name"));
            }
        }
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

    /** A chosen organism as a grower reads it: "Fall armyworm (Spodoptera frugiperda)", common name in the interface language. */
    public static String pestLabel(Context c, long pestId) {
        String lang = I18n.zh(c) ? "zh" : "en";
        Row r = Db.get(c).row("SELECT p.scientific_name, (SELECT name FROM pest_names n WHERE n.pest_id=p.id AND n.language IN ('en', ?) " +
                "ORDER BY n.language=? DESC, n.is_primary DESC LIMIT 1) cn FROM pests p WHERE p.id=?", lang, lang, pestId);
        if (r == null) return null;
        return r.has("cn") ? r.s("cn") + " (" + r.s("scientific_name") + ")" : r.s("scientific_name");
    }

    /** Pests, diseases and weeds: those recorded on the crop first, then all others. */
    public static void pest(Context c, Long cropId, OnRow cb) { pest(c, cropId, null, cb); }

    public static void pest(Context c, Long cropId, String part, OnRow cb) {
        String sql = "SELECT p.id, p.scientific_name, p.category, (SELECT group_concat(name,' · ') FROM (SELECT name FROM pest_names n WHERE n.pest_id=p.id AND n.is_primary=1 ORDER BY n.language)) cn, " +
                (cropId != null ? "(SELECT COUNT(*) FROM pest_hosts h WHERE h.pest_id=p.id AND h.crop_id=" + cropId + ")" : "0") + " host " +
                "FROM pests p " + (part != null ? "WHERE p.category IN " + catSql(part) + " " : "") + "ORDER BY host DESC, COALESCE(cn, p.scientific_name) COLLATE NOCASE";   // sorted by the name shown first
        List<Row> rows = Db.get(c).rows(sql);
        String[] l = new String[rows.size()];
        for (int i = 0; i < l.length; i++) {
            Row r = rows.get(i);
            // common name first (what a grower knows), scientific name as the muted second line
            String cn = r.has("cn") ? r.s("cn") : r.s("scientific_name");
            l[i] = catEmoji(r.s("category")) + "  " + cn + (r.l("host") > 0 ? "  ★" : "") + (r.has("cn") ? "\n" + r.s("scientific_name") : "");
        }
        String what = part == null ? "pest, disease or weed" : part;
        fromRows(c, cropId != null ? "Select " + what + " (★ on this crop)" : "Select " + what, rows, l, cb);
    }
}
