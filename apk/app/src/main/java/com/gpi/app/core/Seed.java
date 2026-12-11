package com.gpi.app.core;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.charset.Charset;
import java.util.HashMap;
import java.util.Map;

/**
 * Loads the bundled reference data (assets/seed/*.json). Idempotent: records that already exist
 * (by code, catalog ID or title) are kept, so the same routine creates a new database and upgrades an
 * existing one without touching user data. Every seeded record is marked 'draft' until reviewed.
 */
final class Seed {
    private Seed() {}

    static final String TODAY = "2026-12-11";
    static final String SEED_VERSION = "4.1.0";

    static void run(Context c, SQLiteDatabase db) {
        try {
            Map<String, Long> crops = crops(db, load(c, "seed/crops.json"));
            stages(db, crops);
            pests(db, load(c, "seed/pests.json"), crops);
            knowledge(db, load(c, "seed/knowledge.json"));
            sources(db, load(c, "seed/sources.json"));
            reactions(db, load(c, "seed/reactions.json"));
            prune(db, load(c, "seed/crops.json"), load(c, "seed/pests.json"));
            // link free-text hosts to crops that now exist
            db.execSQL("UPDATE pest_hosts SET crop_id=(SELECT id FROM crops WHERE crops.code=pest_hosts.host_name) WHERE crop_id IS NULL AND host_name IN (SELECT code FROM crops)");
            ContentValues v = new ContentValues();
            v.put("key", "seed_version");
            v.put("value", SEED_VERSION + " (" + TODAY + ")");
            db.insertWithOnConflict("app_settings", null, v, SQLiteDatabase.CONFLICT_REPLACE);
        } catch (Exception e) {
            throw new RuntimeException("Seed data failed: " + e.getMessage(), e);
        }
    }

    private static JSONArray load(Context c, String asset) throws Exception {
        return new JSONArray(new String(IO.readAll(c.getAssets().open(asset)), Charset.forName("UTF-8")));
    }

    private static Map<String, Long> crops(SQLiteDatabase db, JSONArray a) throws Exception {
        Map<String, Long> ids = new HashMap<>();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            ContentValues v = new ContentValues();
            int no = o.getInt("no");
            v.put("code", o.getString("code"));
            v.put("catalog_no", no);
            v.put("name", o.getString("name"));
            v.put("scientific_name", o.optString("sci"));
            v.put("family", o.optString("family"));
            v.put("category", o.getString("cat"));
            v.put("subcategory", o.optString("sub"));
            v.put("origin", o.optString("origin"));
            v.put("season", o.optString("season"));
            v.put("overview", o.optString("overview"));
            v.put("emoji", o.optString("emoji", "🌱"));
            v.put("name_zh", o.optString("zh"));
            Long old = one(db, "SELECT id FROM crops WHERE code=?", o.getString("code"));
            long id;
            if (old != null) { id = old; v.remove("code"); db.update("crops", v, "id=?", new String[]{String.valueOf(id)}); }
            else id = db.insertOrThrow("crops", null, v);
            ids.put(o.getString("code"), id);
            JSONArray vars = o.optJSONArray("varieties");
            if (vars == null) continue;
            for (int j = 0; j < vars.length(); j++) {
                JSONArray x = vars.getJSONArray(j);
                int catalogId = catalogId(no, j, x);
                ContentValues vv = new ContentValues();
                vv.put("crop_id", id);
                vv.put("catalog_id", catalogId);   // DEC-25: stable catalog IDs shared with License Studio
                vv.put("name", x.getString(0));
                vv.put("variety_type", x.getString(1));
                vv.put("origin", x.optString(2));
                vv.put("notes", x.optString(3));
                vv.put("source", "GPI seed catalog " + TODAY);
                vv.put("verification_status", "draft");
                long done = db.insertWithOnConflict("varieties", null, vv, SQLiteDatabase.CONFLICT_IGNORE);
                if (done == -1) {   // existing catalog ID: refresh seeded (draft) records only
                    vv.remove("crop_id"); vv.remove("catalog_id");
                    db.update("varieties", vv, "catalog_id=? AND verification_status='draft'", new String[]{String.valueOf(catalogId)});
                }
            }
        }
        return ids;
    }

    /** Explicit catalog ID (5th element) since seed 4.0.0; older seeds used the position. IDs never change once issued. */
    static int catalogId(int cropNo, int index, JSONArray x) {
        return x.length() > 4 && !x.isNull(4) ? x.optInt(4) : cropNo * 1000 + index + 1;
    }

    /**
     * Removes seeded records that are no longer in the seed (e.g. hosts, varieties and organisms not relevant to
     * Northeast Asia). Records still referenced by user data (screenings, predictions, detections…) are
     * kept: those references have no ON DELETE CASCADE, so the delete fails with a constraint error.
     */
    private static void prune(SQLiteDatabase db, JSONArray crops, JSONArray pests) throws Exception {
        java.util.Set<String> pestCodes = new java.util.HashSet<>();
        for (int i = 0; i < pests.length(); i++) pestCodes.add(pests.getJSONObject(i).getString("code"));
        java.util.Set<String> cropCodes = new java.util.HashSet<>();
        java.util.Set<Long> catalogIds = new java.util.HashSet<>();
        for (int i = 0; i < crops.length(); i++) {
            JSONObject o = crops.getJSONObject(i);
            cropCodes.add(o.getString("code"));
            JSONArray vars = o.optJSONArray("varieties");
            if (vars == null) continue;
            for (int j = 0; j < vars.length(); j++) catalogIds.add((long) catalogId(o.getInt("no"), j, vars.getJSONArray(j)));
        }
        for (Object[] r : rows(db, "SELECT id, code FROM pests WHERE verification_status='draft'")) {
            if (pestCodes.contains((String) r[1])) continue;
            if (tryDelete(db, "pests", (Long) r[0])) db.delete("pest_fts", "docid=?", new String[]{String.valueOf(r[0])});
        }
        for (Object[] r : rows(db, "SELECT id, catalog_id FROM varieties WHERE verification_status='draft' AND catalog_id IS NOT NULL")) {
            if (!catalogIds.contains(Long.parseLong((String) r[1]))) tryDelete(db, "varieties", (Long) r[0]);
        }
        for (Object[] r : rows(db, "SELECT id, code FROM crops")) {
            if (cropCodes.contains((String) r[1])) continue;
            if (one(db, "SELECT COUNT(*) FROM varieties WHERE crop_id=? AND verification_status<>'draft'", String.valueOf(r[0])) > 0) continue;
            tryDelete(db, "crops", (Long) r[0]);
        }
        // free-text hosts left behind by removed crops
        db.execSQL("UPDATE pest_hosts SET crop_id=NULL WHERE crop_id IS NOT NULL AND crop_id NOT IN (SELECT id FROM crops)");
    }

    private static boolean tryDelete(SQLiteDatabase db, String table, long id) {
        try {
            return db.delete(table, "id=?", new String[]{String.valueOf(id)}) > 0;
        } catch (android.database.sqlite.SQLiteConstraintException stillUsed) {
            return false;   // referenced by user records: keep
        }
    }

    private static java.util.List<Object[]> rows(SQLiteDatabase db, String sql) {
        java.util.List<Object[]> out = new java.util.ArrayList<>();
        Cursor c = db.rawQuery(sql, null);
        try { while (c.moveToNext()) out.add(new Object[]{c.getLong(0), c.getString(1)}); } finally { c.close(); }
        return out;
    }

    private static void stages(SQLiteDatabase db, Map<String, Long> crops) {
        String[][] byCat = {
            {"crop", "Seedling / emergence", "Vegetative (tillering / leaf growth)", "Stem elongation", "Flowering / heading", "Grain or boll filling", "Maturity / harvest"},
            {"vegetable", "Nursery / seedling", "Transplanting / establishment", "Vegetative growth", "Flowering", "Fruiting / head or bulb formation", "Harvest"},
            {"fruit", "Dormancy", "Bud break", "Flowering", "Fruit set", "Fruit development", "Harvest", "Post-harvest"},
            {"tree", "Seed / nursery", "Planting / establishment", "Sapling", "Pole stage", "Mature stand", "Harvest / rotation"},
            {"flower", "Propagation (seed, cutting, bulb)", "Vegetative growth", "Bud formation", "Flowering", "Harvest (cut flowers)", "Post-harvest"},
        };
        for (String[] s : byCat) {
            Long have = one(db, "SELECT COUNT(*) FROM crop_stages WHERE crop_id IS NULL AND category=?", s[0]);
            if (have != null && have > 0) continue;
            for (int i = 1; i < s.length; i++) stage(db, null, s[0], i, s[i]);
        }
        Long silk = crops.get("silkworm");
        if (silk != null && one(db, "SELECT COUNT(*) FROM crop_stages WHERE crop_id=?", String.valueOf(silk)) == 0) {
            String[] st = {"Egg (incubation)", "1st instar", "2nd instar", "3rd instar", "4th instar", "5th instar", "Spinning", "Pupa", "Moth"};
            for (int i = 0; i < st.length; i++) stage(db, silk, "sericulture", i + 1, st[i]);
        }
        Long mul = crops.get("mulberry");
        if (mul != null && one(db, "SELECT COUNT(*) FROM crop_stages WHERE crop_id=?", String.valueOf(mul)) == 0) {
            String[] st = {"Pruning", "Sprouting", "Shoot growth", "Leaf harvest"};
            for (int i = 0; i < st.length; i++) stage(db, mul, "sericulture", i + 1, st[i]);
        }
    }

    private static void stage(SQLiteDatabase db, Long cropId, String cat, int order, String name) {
        ContentValues v = new ContentValues();
        if (cropId != null) v.put("crop_id", cropId);
        v.put("category", cat);
        v.put("stage_order", order);
        v.put("name", name);
        db.insert("crop_stages", null, v);
    }

    private static void pests(SQLiteDatabase db, JSONArray a, Map<String, Long> crops) throws Exception {
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            Long existing = one(db, "SELECT id FROM pests WHERE code=?", o.getString("code"));
            if (existing != null) {
                String status = str(db, "SELECT verification_status FROM pests WHERE id=?", String.valueOf(existing));
                if (!"draft".equals(status)) { refreshPest(db, existing, o, crops); continue; }   // reviewed/user record: hosts only
                clearSeeded(db, existing);
            }
            ContentValues v = new ContentValues();
            v.put("code", o.getString("code"));
            v.put("regions", o.optString("regions"));
            v.put("eppo_code", o.optString("eppo"));
            v.put("action_threshold", o.optString("threshold"));
            v.put("countries", o.optString("countries"));
            v.put("quarantine", o.optString("quarantine"));
            v.put("scientific_name", o.getString("sci"));
            v.put("authority", o.optString("auth"));
            v.put("category", o.getString("cat"));
            v.put("order_name", o.optString("order"));
            v.put("family", o.optString("family"));
            v.put("tags", o.optString("tags"));
            v.put("overview", o.optString("overview"));
            v.put("identification", o.optString("id"));
            v.put("lifecycle_summary", o.optString("life"));
            v.put("distribution", o.optString("dist"));
            v.put("seasonal", o.optString("season"));
            v.put("environment", o.optString("env"));
            v.put("damage", o.optString("damage"));
            v.put("monitoring", o.optString("monitor"));
            v.put("prevention", o.optString("prevent"));
            v.put("sources", o.optString("src"));
            v.put("verification_status", "draft");
            v.put("last_updated", TODAY);
            long pid;
            if (existing != null) { pid = existing; db.update("pests", v, "id=?", new String[]{String.valueOf(pid)}); }
            else pid = db.insertOrThrow("pests", null, v);

            // taxonomy
            String[] ranks = {"Kingdom", "Phylum", "Class", "Order", "Family", "Genus"};
            String[] tax = o.optString("tax").split("\\|");
            for (int r = 0; r < tax.length && r < ranks.length; r++) {
                if (tax[r].trim().isEmpty()) continue;
                ContentValues t = new ContentValues();
                t.put("pest_id", pid); t.put("rank", ranks[r]); t.put("name", tax[r].trim()); t.put("rank_order", r);
                db.insert("pest_taxonomy", null, t);
            }
            // names
            String[] names = o.optString("names").split("\\|");
            for (int n = 0; n < names.length; n++) {
                if (names[n].trim().isEmpty()) continue;
                ContentValues t = new ContentValues();
                t.put("pest_id", pid); t.put("name", names[n].trim()); t.put("language", "en"); t.put("is_primary", n == 0 ? 1 : 0);
                db.insert("pest_names", null, t);
            }
            zhNames(db, pid, o);
            // hosts  "code:M|code:m|free text:m"
            StringBuilder hostText = new StringBuilder();
            for (String h : o.optString("hosts").split("\\|")) {
                if (h.trim().isEmpty()) continue;
                String[] p = h.split(":");
                String name = p[0].trim();
                ContentValues t = new ContentValues();
                t.put("pest_id", pid);
                Long cid = crops.get(name);
                if (cid != null) t.put("crop_id", cid);
                t.put("host_name", name);
                t.put("host_status", p.length > 1 && p[1].equals("M") ? "major" : "minor");
                db.insert("pest_hosts", null, t);
                hostText.append(name).append(' ');
            }
            // lifecycle  "Stage=desc|Stage=desc"
            String[] life = o.optString("stages").split("\\|");
            for (int s = 0; s < life.length; s++) {
                if (life[s].trim().isEmpty()) continue;
                String[] p = life[s].split("=", 2);
                ContentValues t = new ContentValues();
                t.put("pest_id", pid); t.put("stage_order", s); t.put("stage", p[0].trim()); t.put("description", p.length > 1 ? p[1].trim() : "");
                db.insert("pest_lifecycle", null, t);
            }
            // symptoms "part=text|part=text"
            StringBuilder symText = new StringBuilder();
            for (String s : o.optString("symptoms").split("\\|")) {
                if (s.trim().isEmpty()) continue;
                String[] p = s.split("=", 2);
                ContentValues t = new ContentValues();
                t.put("pest_id", pid); t.put("plant_part", p[0].trim()); t.put("symptom", p.length > 1 ? p[1].trim() : p[0].trim());
                db.insert("pest_symptoms", null, t);
                symText.append(s).append(' ');
            }
            // control methods
            String src = o.optString("src");
            control(db, pid, "Biological", o.optString("bio"), src);
            control(db, pid, "Cultural", o.optString("cult"), src);
            control(db, pid, "Physical", o.optString("phys"), src);
            control(db, pid, "Mechanical", o.optString("mech"), src);
            control(db, pid, "Chemical", o.optString("chem"), src);
            control(db, pid, "IPM", o.optString("ipm"), src);
            // draft risk rules [param,min,max,weight]
            JSONArray risk = o.optJSONArray("risk");
            if (risk != null) {
                for (int r = 0; r < risk.length(); r++) {
                    JSONArray x = risk.getJSONArray(r);
                    ContentValues t = new ContentValues();
                    t.put("pest_id", pid);
                    t.put("name", "Draft environmental rule");
                    t.put("param", x.getString(0));
                    t.put("min_v", x.getDouble(1));
                    t.put("max_v", x.getDouble(2));
                    t.put("weight", x.optDouble(3, 1));
                    t.put("description", o.optString("rnote"));
                    t.put("source", "Qualitative summary of general literature. DRAFT, not validated.");
                    t.put("verification_status", "draft");
                    db.insert("prediction_models", null, t);
                }
            }
            // full-text index
            StringBuilder taxText = new StringBuilder();
            for (String t : tax) taxText.append(t).append(' ');
            ContentValues f = new ContentValues();
            f.put("docid", pid);
            f.put("sci", o.getString("sci"));
            f.put("names", o.optString("names").replace('|', ' ') + " " + o.optString("zh").replace('|', ' ') + " " + o.optString("tags"));
            f.put("category", o.getString("cat"));
            f.put("taxonomy", taxText.toString());
            f.put("hosts", hostText.toString());
            f.put("symptoms", symText.toString());
            f.put("damage", o.optString("damage") + " " + o.optString("id"));
            f.put("distribution", o.optString("dist"));
            f.put("seasonal", o.optString("season") + " " + o.optString("env"));
            db.insert("pest_fts", null, f);
        }
    }

    private static void control(SQLiteDatabase db, long pid, String type, String text, String src) {
        if (text == null || text.trim().isEmpty()) return;
        ContentValues v = new ContentValues();
        v.put("pest_id", pid);
        v.put("method_type", type);
        v.put("title", type + " control");
        v.put("description", text);
        v.put("region", "General. Check applicability for your region.");
        v.put("evidence_source", src);
        v.put("effectiveness", "Varies with conditions; record your field results in GPI.");
        switch (type) {
            case "Chemical":
                v.put("environmental_impact", "Depends on product. Check the national label.");
                v.put("human_safety", "Follow the registered label: PPE, re-entry interval and pre-harvest interval.");
                v.put("resistance_mgmt", "Rotate IRAC/FRAC mode-of-action groups; do not repeat a group on consecutive generations.");
                v.put("restrictions", "Use only products registered in your country for this crop and pest (DEC-34).");
                break;
            case "Biological":
                v.put("environmental_impact", "Low. Conserves natural enemies.");
                v.put("human_safety", "Low risk.");
                break;
            default:
                v.put("environmental_impact", "Low.");
                v.put("human_safety", "Low risk.");
        }
        v.put("verification_status", "draft");
        db.insert("control_methods", null, v);
    }

    private static void knowledge(SQLiteDatabase db, JSONArray a) throws Exception {
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            if (one(db, "SELECT id FROM knowledge_docs WHERE title=?", o.getString("title")) != null) continue;
            ContentValues v = new ContentValues();
            v.put("title", o.getString("title"));
            v.put("category", o.optString("cat"));
            v.put("body", o.getString("body"));
            v.put("source", o.optString("src"));
            long id = db.insertOrThrow("knowledge_docs", null, v);
            ContentValues f = new ContentValues();
            f.put("docid", id);
            f.put("title", o.getString("title"));
            f.put("body", o.getString("body"));
            db.insert("knowledge_fts", null, f);
        }
    }

    private static void sources(SQLiteDatabase db, JSONArray a) throws Exception {
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.getJSONObject(i);
            if (one(db, "SELECT id FROM data_sources WHERE code=?", o.getString("code")) != null) continue;
            ContentValues v = new ContentValues();
            v.put("code", o.getString("code"));
            v.put("name", o.getString("name"));
            v.put("url", o.optString("url"));
            v.put("license", o.optString("license"));
            v.put("notes", o.optString("notes"));
            db.insert("data_sources", null, v);
        }
    }

    /** Removes the seeded detail rows of a draft record before it is rewritten from the new seed. */
    private static void clearSeeded(SQLiteDatabase db, long pid) {
        String[] a = {String.valueOf(pid)};
        db.delete("pest_taxonomy", "pest_id=?", a);
        db.delete("pest_names", "pest_id=?", a);
        db.delete("pest_hosts", "pest_id=?", a);
        db.delete("pest_lifecycle", "pest_id=?", a);
        db.delete("pest_symptoms", "pest_id=?", a);
        db.delete("control_methods", "pest_id=? AND verification_status='draft'", a);
        db.delete("prediction_models", "pest_id=? AND verification_status='draft'", a);
        db.delete("pest_fts", "docid=?", a);
    }

    static String str(SQLiteDatabase db, String sql, String... args) {
        Cursor c = db.rawQuery(sql, args);
        try { return c.moveToFirst() ? c.getString(0) : null; } finally { c.close(); }
    }

    /** Reviewed record on upgrade: keep its text, update regions and add hosts that are new in this seed version. */
    private static void refreshPest(SQLiteDatabase db, long pid, JSONObject o, Map<String, Long> crops) {
        ContentValues v = new ContentValues();
        v.put("regions", o.optString("regions"));
        v.put("countries", o.optString("countries"));
        v.put("quarantine", o.optString("quarantine"));
        db.update("pests", v, "id=?", new String[]{String.valueOf(pid)});
        if (one(db, "SELECT COUNT(*) FROM pest_names WHERE pest_id=? AND language='zh'", String.valueOf(pid)) == 0) zhNames(db, pid, o);
        for (String h : o.optString("hosts").split("\\|")) {
            if (h.trim().isEmpty()) continue;
            String[] p = h.split(":");
            String name = p[0].trim();
            if (one(db, "SELECT id FROM pest_hosts WHERE pest_id=? AND host_name=?", String.valueOf(pid), name) != null) continue;
            ContentValues t = new ContentValues();
            t.put("pest_id", pid);
            Long cid = crops.get(name);
            if (cid != null) t.put("crop_id", cid);
            t.put("host_name", name);
            t.put("host_status", p.length > 1 && p[1].equals("M") ? "major" : "minor");
            db.insert("pest_hosts", null, t);
        }
    }

    /** Chinese (simplified) names, main name first: "稻瘟病|稻热病". */
    private static void zhNames(SQLiteDatabase db, long pid, JSONObject o) {
        String[] zh = o.optString("zh").split("\\|");
        for (int n = 0; n < zh.length; n++) {
            if (zh[n].trim().isEmpty()) continue;
            ContentValues t = new ContentValues();
            t.put("pest_id", pid); t.put("name", zh[n].trim()); t.put("language", "zh"); t.put("is_primary", n == 0 ? 1 : 0);
            db.insert("pest_names", null, t);
        }
    }

    /** Variety reactions: [cropCode, varietyName, pestCode, reaction, note, source]. */
    private static void reactions(SQLiteDatabase db, JSONArray a) throws Exception {
        for (int i = 0; i < a.length(); i++) {
            JSONArray x = a.getJSONArray(i);
            Long vid = one(db, "SELECT v.id FROM varieties v JOIN crops c ON c.id=v.crop_id WHERE c.code=? AND v.name=?", x.getString(0), x.getString(1));
            Long pid = one(db, "SELECT id FROM pests WHERE code=?", x.getString(2));
            if (vid == null || pid == null) continue;
            ContentValues v = new ContentValues();
            v.put("variety_id", vid);
            v.put("pest_id", pid);
            v.put("reaction", x.getString(3));
            v.put("note", x.optString(4));
            v.put("source", x.optString(5));
            db.insertWithOnConflict("variety_reactions", null, v, SQLiteDatabase.CONFLICT_IGNORE);
        }
    }

    static Long one(SQLiteDatabase db, String sql, String... args) {
        Cursor c = db.rawQuery(sql, args);
        try { return c.moveToFirst() && !c.isNull(0) ? c.getLong(0) : null; } finally { c.close(); }
    }

    static long count(SQLiteDatabase db, String table) {
        Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + table, null);
        try { return c.moveToFirst() ? c.getLong(0) : 0; } finally { c.close(); }
    }
}
