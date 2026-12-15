package com.gpi.app.core;

import android.annotation.SuppressLint;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.util.ArrayList;
import java.util.List;

/**
 * Local SQLite database (SRS 24). All tables listed in the SRS, plus FTS4 search tables,
 * audit_log and license_revocations. Foreign keys are enforced.
 */
public class Db extends SQLiteOpenHelper {
    public static final String NAME = "gpi.db";
    public static final int VERSION = 14;

    @SuppressLint("StaticFieldLeak")   // holds only the application context (see get), which lives as long as the app
    private static Db inst;
    private final Context ctx;

    public static synchronized Db get(Context c) {
        if (inst == null) inst = new Db(c.getApplicationContext());
        return inst;
    }

    /** Closes the shared instance (used before restoring a backup). */
    public static synchronized void reset() {
        if (inst != null) { inst.close(); inst = null; }
    }

    private Db(Context c) {
        super(c, NAME, null, VERSION);
        ctx = c;
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        db.setForeignKeyConstraintsEnabled(true);
        // One connection, rollback journal: the reference-data merge attaches a second database,
        // which Android only supports without write-ahead logging.
        db.disableWriteAheadLogging();
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        for (String s : SCHEMA) db.execSQL(s);
        // reference data is merged in onOpen (ATTACH is not allowed inside the open transaction)
    }

    /**
     * Brings the reference data (crops, varieties, organisms, rules, library) up to the version bundled in
     * assets/db/gpi_seed.db. Runs on a new install, after an app update and after restoring an older backup.
     */
    @Override
    public void onOpen(SQLiteDatabase db) {
        if (!db.isReadOnly()) Seed.runIfNeeded(ctx, db);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldV, int newV) {
        // One step per version, never dropping user tables (SRS 14).
        if (oldV < 2) {
            // v2: pests, diseases and weeds worldwide; trees and flowers; variety reactions
            db.execSQL("ALTER TABLE pests ADD COLUMN regions TEXT");
            db.execSQL(VARIETY_REACTIONS);
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_pests_regions ON pests(regions)");
        }
        if (oldV < 3) {
            // v3: professional edition: EPPO codes, action thresholds, reviewed content
            db.execSQL("ALTER TABLE pests ADD COLUMN eppo_code TEXT");
            db.execSQL("ALTER TABLE pests ADD COLUMN action_threshold TEXT");
        }
        if (oldV < 4) {
            // v4: regional edition: presence in the region, quarantine status, Chinese names
            db.execSQL("ALTER TABLE pests ADD COLUMN countries TEXT");
            db.execSQL("ALTER TABLE pests ADD COLUMN quarantine TEXT");
            db.execSQL("ALTER TABLE crops ADD COLUMN name_zh TEXT");
            db.execSQL(EXPERT_REVIEWS);
            db.execSQL(MEASUREMENTS);
            db.execSQL(TREATMENTS);
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_review_status ON expert_reviews(status, created_at)");
        }
        // v5: regional data (seed 4.1.0); no schema change.
        if (oldV < 6) {
            // v6: reference photos of crops and varieties; GPI no longer records location, so stored coordinates are erased.
            db.execSQL(MEDIA);
            for (String t : new String[]{"screening_records", "field_measurements", "treatments", "field_locations"})
                db.execSQL("UPDATE " + t + " SET lat=NULL, lon=NULL WHERE lat IS NOT NULL OR lon IS NOT NULL");
            db.execSQL("UPDATE field_locations SET boundary_json=NULL WHERE boundary_json IS NOT NULL");
        }
        if (oldV < 7) {
            // v7: license price of each variety (filled by the reference-data merge, seed 4.4.0)
            db.execSQL("ALTER TABLE varieties ADD COLUMN licence_price REAL");
            db.execSQL("ALTER TABLE varieties ADD COLUMN licence_currency TEXT");
        }
        if (oldV < 8) {
            // v8: untreated check plot for efficacy corrected by Henderson-Tilton or Abbott
            db.execSQL("ALTER TABLE treatments ADD COLUMN check_pre REAL");
            db.execSQL("ALTER TABLE treatments ADD COLUMN check_post REAL");
            db.execSQL("ALTER TABLE treatments ADD COLUMN efficacy_method TEXT");
        }
        if (oldV < 9) {
            // v9: the user's notes on entries and search history (BioGuard SRS DIC-009/010/030/035)
            db.execSQL(USER_NOTES);
            db.execSQL(SEARCH_HISTORY);
        }
        if (oldV < 10) {
            // v10: photos the user taught for on-phone self-study (DEC-52)
            db.execSQL(SELF_STUDY_SAMPLES);
        }
        if (oldV < 11) {
            // v11: positions on the farm photo (local GIS, DEC-58) instead of GPS
            db.execSQL("ALTER TABLE screening_records ADD COLUMN map_x REAL");
            db.execSQL("ALTER TABLE screening_records ADD COLUMN map_y REAL");
            db.execSQL("ALTER TABLE field_measurements ADD COLUMN map_x REAL");
            db.execSQL("ALTER TABLE field_measurements ADD COLUMN map_y REAL");
        }
        if (oldV < 12) {
            // v12: further photos of the same plant in one identification (multi-image confirmation, DEC-64)
            db.execSQL("ALTER TABLE ai_inference_history ADD COLUMN extra_images TEXT");
        }
        if (oldV < 13) {
            // v13: pollinator risk per registered product and documented herbicide-resistance cases (DEC-66)
            db.execSQL("ALTER TABLE pesticide_products ADD COLUMN pollinator_risk TEXT");
            db.execSQL("ALTER TABLE pesticide_products ADD COLUMN pollinator_source TEXT");
            db.execSQL(RESISTANCE_CASES);
        }
        if (oldV < 14) {
            // v14: other scientific names of organisms, each with its source (DEC-68)
            db.execSQL(PEST_SYNONYMS);
            db.execSQL(PEST_SYNONYMS_INDEX);
        }
        // Reference data is versioned separately (meta.seed_label inside assets/db/gpi_seed.db) and merged in onOpen.
    }

    /**
     * Bundled reference photos (assets/img/...) with their attribution. kind: crop (key = crops.code) or
     * variety (key = varieties.catalog_id). Replaced as a whole by each reference-data merge.
     */
    static final String MEDIA = "CREATE TABLE IF NOT EXISTS media(kind TEXT NOT NULL, key TEXT NOT NULL, file TEXT NOT NULL, title TEXT, " +
            "author TEXT, license TEXT, license_url TEXT, source_url TEXT, PRIMARY KEY(kind, key))";

    static final String VARIETY_REACTIONS = "CREATE TABLE IF NOT EXISTS variety_reactions(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "variety_id INTEGER NOT NULL REFERENCES varieties(id) ON DELETE CASCADE, pest_id INTEGER NOT NULL REFERENCES pests(id) ON DELETE CASCADE, " +
            "reaction TEXT NOT NULL, note TEXT, source TEXT, UNIQUE(variety_id, pest_id))";

    /**
     * Expert verification of preliminary diagnoses. No longer used: the expert-review workflow was removed;
     * the table stays so that older databases and the upgrade path remain valid.
     * status: pending, confirmed, corrected, inconclusive.
     */
    static final String EXPERT_REVIEWS = "CREATE TABLE IF NOT EXISTS expert_reviews(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "created_at INTEGER, inference_id INTEGER REFERENCES ai_inference_history(id) ON DELETE SET NULL, image_path TEXT, " +
            "crop_id INTEGER REFERENCES crops(id), variety_id INTEGER REFERENCES varieties(id), part TEXT, plant_part TEXT, description TEXT, " +
            "suggested_pest_id INTEGER REFERENCES pests(id), suggested_name TEXT, score REAL, reason TEXT, candidates TEXT, conditions TEXT, " +
            "status TEXT NOT NULL DEFAULT 'pending', expert_name TEXT, expert_org TEXT, verified_pest_id INTEGER REFERENCES pests(id), " +
            "verified_name TEXT, expert_note TEXT, reviewed_at INTEGER)";

    /** Image-based field measurements: kind = damage (% leaf area), trap (insects counted), weed (cover % / plants per m²). */
    static final String MEASUREMENTS = "CREATE TABLE IF NOT EXISTS field_measurements(id INTEGER PRIMARY KEY AUTOINCREMENT, created_at INTEGER, kind TEXT NOT NULL, " +
            "image_path TEXT, field_id INTEGER REFERENCES field_locations(id) ON DELETE SET NULL, crop_id INTEGER REFERENCES crops(id), pest_id INTEGER REFERENCES pests(id), " +
            "value REAL, unit TEXT, method TEXT, detail TEXT, lat REAL, lon REAL, notes TEXT)";

    /** Treatment management: plan → applied → evaluated (efficacy from pre/post levels, corrected with an untreated check plot when recorded). */
    static final String TREATMENTS = "CREATE TABLE IF NOT EXISTS treatments(id INTEGER PRIMARY KEY AUTOINCREMENT, created_at INTEGER, " +
            "field_id INTEGER REFERENCES field_locations(id) ON DELETE SET NULL, crop_id INTEGER REFERENCES crops(id), variety_id INTEGER REFERENCES varieties(id), " +
            "pest_id INTEGER REFERENCES pests(id), method_type TEXT, product TEXT, active_ingredient TEXT, moa_group TEXT, registration_no TEXT, dose TEXT, area_ha REAL, " +
            "planned_date INTEGER, applied_date INTEGER, phi_days INTEGER, status TEXT NOT NULL DEFAULT 'planned', pre_level REAL, post_level REAL, level_unit TEXT, " +
            "efficacy REAL, evaluated_date INTEGER, operator TEXT, notes TEXT, lat REAL, lon REAL, check_pre REAL, check_post REAL, efficacy_method TEXT)";

    /**
     * Documented resistance of an organism to a mode-of-action group (DEC-66). GPI ships no case: each row comes
     * from an imported package or from the user, and every row carries the source it was taken from.
     * system: HRAC (herbicides), IRAC (insecticides) or FRAC (fungicides); moa_group: the group as published.
     */
    static final String RESISTANCE_CASES = "CREATE TABLE IF NOT EXISTS resistance_cases(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "pest_id INTEGER REFERENCES pests(id) ON DELETE CASCADE, pest_code TEXT, moa_system TEXT NOT NULL, moa_group TEXT NOT NULL, " +
            "country TEXT, first_year INTEGER, active_ingredient TEXT, note TEXT, source TEXT NOT NULL, origin TEXT, created_at INTEGER)";

    /**
     * Other scientific names of an organism (DEC-68): former names, synonyms, anamorph or teleomorph names and names
     * used in the literature. origin: seed (replaced by each reference-data merge) or user (kept). A row without a
     * source is never stored.
     */
    static final String PEST_SYNONYMS = "CREATE TABLE IF NOT EXISTS pest_synonyms(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "pest_id INTEGER NOT NULL REFERENCES pests(id) ON DELETE CASCADE, name TEXT NOT NULL, kind TEXT NOT NULL, note TEXT, " +
            "source TEXT NOT NULL, origin TEXT NOT NULL DEFAULT 'user', created_at INTEGER)";
    static final String PEST_SYNONYMS_INDEX = "CREATE INDEX IF NOT EXISTS idx_pest_synonyms ON pest_synonyms(pest_id)";

    static final String PK = "id INTEGER PRIMARY KEY AUTOINCREMENT, ";

    /** The user's notes on entries, keyed by the stable entry code (UserData). */
    static final String USER_NOTES = "CREATE TABLE IF NOT EXISTS user_notes(id INTEGER PRIMARY KEY AUTOINCREMENT, pest_code TEXT NOT NULL UNIQUE, " +
            "body TEXT NOT NULL, created_at INTEGER, updated_at INTEGER)";
    /** Searches that led to an entry (UserData). */
    static final String SEARCH_HISTORY = "CREATE TABLE IF NOT EXISTS search_history(query TEXT PRIMARY KEY, uses INTEGER NOT NULL DEFAULT 1, last_used INTEGER)";
    /** Photos the user taught for on-phone self-study (SelfStudy): label = organism code; features cached as float32 bytes. */
    static final String SELF_STUDY_SAMPLES = "CREATE TABLE IF NOT EXISTS self_study_samples(id INTEGER PRIMARY KEY AUTOINCREMENT, " +
            "label TEXT NOT NULL, image_path TEXT NOT NULL, source TEXT, features BLOB, features_mirror BLOB, features_version TEXT, " +
            "created_at INTEGER, UNIQUE(image_path, label))";

    static final String[] SCHEMA = {
        "CREATE TABLE crops(" + PK + "code TEXT UNIQUE NOT NULL, catalog_no INTEGER, name TEXT NOT NULL, scientific_name TEXT, family TEXT, category TEXT NOT NULL, subcategory TEXT, origin TEXT, season TEXT, overview TEXT, emoji TEXT, name_zh TEXT)",
        "CREATE TABLE varieties(" + PK + "crop_id INTEGER NOT NULL REFERENCES crops(id) ON DELETE CASCADE, catalog_id INTEGER UNIQUE, name TEXT NOT NULL, variety_type TEXT, origin TEXT, notes TEXT, source TEXT, verification_status TEXT DEFAULT 'draft', licence_price REAL, licence_currency TEXT)",
        "CREATE INDEX idx_var_crop ON varieties(crop_id)",
        "CREATE TABLE crop_stages(" + PK + "crop_id INTEGER REFERENCES crops(id) ON DELETE CASCADE, category TEXT, stage_order INTEGER, name TEXT NOT NULL)",

        "CREATE TABLE pests(" + PK + "code TEXT UNIQUE NOT NULL, scientific_name TEXT NOT NULL, authority TEXT, category TEXT NOT NULL, order_name TEXT, family TEXT, tags TEXT, overview TEXT, identification TEXT, lifecycle_summary TEXT, distribution TEXT, seasonal TEXT, environment TEXT, damage TEXT, monitoring TEXT, prevention TEXT, sources TEXT, verification_status TEXT DEFAULT 'draft', last_updated TEXT, regions TEXT, eppo_code TEXT, action_threshold TEXT, countries TEXT, quarantine TEXT)",
        "CREATE INDEX idx_pests_cat ON pests(category)",
        "CREATE INDEX idx_pests_regions ON pests(regions)",
        VARIETY_REACTIONS,
        MEDIA,
        EXPERT_REVIEWS,
        MEASUREMENTS,
        "ALTER TABLE field_measurements ADD COLUMN map_x REAL",
        "ALTER TABLE field_measurements ADD COLUMN map_y REAL",
        TREATMENTS,
        "CREATE INDEX idx_review_status ON expert_reviews(status, created_at)",
        "CREATE TABLE pest_taxonomy(" + PK + "pest_id INTEGER NOT NULL REFERENCES pests(id) ON DELETE CASCADE, rank TEXT NOT NULL, name TEXT NOT NULL, rank_order INTEGER)",
        "CREATE TABLE pest_names(" + PK + "pest_id INTEGER NOT NULL REFERENCES pests(id) ON DELETE CASCADE, name TEXT NOT NULL, language TEXT DEFAULT 'en', is_primary INTEGER DEFAULT 0)",
        "CREATE INDEX idx_pest_names ON pest_names(pest_id)",
        PEST_SYNONYMS,
        PEST_SYNONYMS_INDEX,
        "CREATE TABLE pest_images(" + PK + "pest_id INTEGER NOT NULL REFERENCES pests(id) ON DELETE CASCADE, path TEXT NOT NULL, caption TEXT, source TEXT, license TEXT)",
        "CREATE TABLE pest_symptoms(" + PK + "pest_id INTEGER NOT NULL REFERENCES pests(id) ON DELETE CASCADE, crop_id INTEGER REFERENCES crops(id), plant_part TEXT, symptom TEXT NOT NULL)",
        "CREATE TABLE pest_hosts(" + PK + "pest_id INTEGER NOT NULL REFERENCES pests(id) ON DELETE CASCADE, crop_id INTEGER REFERENCES crops(id), host_name TEXT NOT NULL, host_status TEXT)",
        "CREATE INDEX idx_hosts_pest ON pest_hosts(pest_id)",
        "CREATE INDEX idx_hosts_crop ON pest_hosts(crop_id)",
        "CREATE TABLE pest_lifecycle(" + PK + "pest_id INTEGER NOT NULL REFERENCES pests(id) ON DELETE CASCADE, stage_order INTEGER, stage TEXT NOT NULL, description TEXT)",

        "CREATE TABLE control_methods(" + PK + "pest_id INTEGER REFERENCES pests(id) ON DELETE CASCADE, crop_id INTEGER REFERENCES crops(id), method_type TEXT NOT NULL, title TEXT, description TEXT NOT NULL, region TEXT, evidence_source TEXT, effectiveness TEXT, environmental_impact TEXT, human_safety TEXT, resistance_mgmt TEXT, restrictions TEXT, verification_status TEXT DEFAULT 'draft')",
        "CREATE INDEX idx_ctrl_pest ON control_methods(pest_id)",
        "CREATE TABLE pesticide_products(" + PK + "country TEXT NOT NULL, product_name TEXT NOT NULL, active_ingredient TEXT, moa_group TEXT, registration_no TEXT, target_pests TEXT, crops TEXT, phi_days INTEGER, rei_hours INTEGER, source TEXT, valid_until TEXT, pollinator_risk TEXT, pollinator_source TEXT)",
        RESISTANCE_CASES,

        "CREATE TABLE field_locations(" + PK + "parent_id INTEGER REFERENCES field_locations(id) ON DELETE CASCADE, type TEXT NOT NULL, name TEXT NOT NULL, lat REAL, lon REAL, area_ha REAL, boundary_json TEXT, crop_id INTEGER REFERENCES crops(id), notes TEXT, created_at INTEGER)",

        "CREATE TABLE screening_records(" + PK + "uuid TEXT, field_id INTEGER REFERENCES field_locations(id) ON DELETE SET NULL, crop_id INTEGER REFERENCES crops(id), variety_id INTEGER REFERENCES varieties(id), stage TEXT, started_at INTEGER, completed_at INTEGER, temp_c REAL, rh REAL, soil_pct REAL, env_source TEXT, damage_percent REAL, infestation_level INTEGER, risk_level TEXT, assessment TEXT, followup_date INTEGER, notes TEXT, recorded_by TEXT, lat REAL, lon REAL, map_x REAL, map_y REAL)",
        "CREATE INDEX idx_scr_field ON screening_records(field_id, started_at)",
        "CREATE TABLE screening_observations(" + PK + "screening_id INTEGER NOT NULL REFERENCES screening_records(id) ON DELETE CASCADE, pest_id INTEGER REFERENCES pests(id), pest_name TEXT, method TEXT, confidence REAL, image_path TEXT, notes TEXT, inference_id INTEGER)",
        "CREATE TABLE pest_counts(" + PK + "screening_id INTEGER NOT NULL REFERENCES screening_records(id) ON DELETE CASCADE, pest_id INTEGER REFERENCES pests(id), count REAL, unit TEXT, sample_size INTEGER, threshold REAL, above_threshold INTEGER)",
        "CREATE INDEX idx_counts_pest ON pest_counts(pest_id)",
        "CREATE TABLE monitoring_records(" + PK + "field_id INTEGER REFERENCES field_locations(id) ON DELETE CASCADE, crop_id INTEGER REFERENCES crops(id), recorded_at INTEGER, type TEXT NOT NULL, value TEXT, notes TEXT, recorded_by TEXT)",

        "CREATE TABLE sensor_gateways(" + PK + "serial TEXT, bt_name TEXT, bt_address TEXT UNIQUE, firmware TEXT, registered_at INTEGER, last_seen INTEGER, field_id INTEGER REFERENCES field_locations(id) ON DELETE SET NULL)",
        "CREATE TABLE sensor_nodes(" + PK + "gateway_id INTEGER NOT NULL REFERENCES sensor_gateways(id) ON DELETE CASCADE, node_address INTEGER NOT NULL, name TEXT, status TEXT, last_seen INTEGER, field_id INTEGER REFERENCES field_locations(id) ON DELETE SET NULL, UNIQUE(gateway_id, node_address))",
        "CREATE TABLE sensor_readings(" + PK + "gateway_id INTEGER NOT NULL REFERENCES sensor_gateways(id) ON DELETE CASCADE, node_address INTEGER NOT NULL, ts INTEGER NOT NULL, temp_c REAL, rh REAL, soil_raw INTEGER, light_raw INTEGER, soil_pct REAL, light_idx REAL, status_bits INTEGER, received_at INTEGER, UNIQUE(gateway_id, node_address, ts))",
        "CREATE INDEX idx_read_ts ON sensor_readings(ts)",
        "CREATE TABLE sensor_calibrations(" + PK + "gateway_id INTEGER NOT NULL REFERENCES sensor_gateways(id) ON DELETE CASCADE, node_address INTEGER NOT NULL, soil_dry INTEGER, soil_wet INTEGER, temp_offset REAL DEFAULT 0, rh_offset REAL DEFAULT 0, updated_at INTEGER, UNIQUE(gateway_id, node_address))",

        "CREATE TABLE prediction_models(" + PK + "pest_id INTEGER NOT NULL REFERENCES pests(id) ON DELETE CASCADE, name TEXT, param TEXT NOT NULL, min_v REAL, max_v REAL, weight REAL DEFAULT 1, description TEXT, source TEXT, verification_status TEXT DEFAULT 'draft')",
        "CREATE TABLE prediction_records(" + PK + "created_at INTEGER, field_id INTEGER REFERENCES field_locations(id) ON DELETE SET NULL, crop_id INTEGER REFERENCES crops(id), variety_id INTEGER REFERENCES varieties(id), pest_id INTEGER REFERENCES pests(id), risk_level TEXT, score REAL, confidence TEXT, trend TEXT, outbreak_period TEXT, inputs_json TEXT, evidence TEXT, period_days INTEGER)",

        "CREATE TABLE ai_models(" + PK + "model_key TEXT UNIQUE NOT NULL, type TEXT NOT NULL, name TEXT, status TEXT DEFAULT 'disabled', active_version_id INTEGER)",
        "CREATE TABLE ai_model_versions(" + PK + "model_id INTEGER NOT NULL REFERENCES ai_models(id) ON DELETE CASCADE, version TEXT, path TEXT, checksum TEXT, metadata_json TEXT, installed_at INTEGER, verified INTEGER DEFAULT 0, verify_message TEXT, UNIQUE(model_id, version))",
        "CREATE TABLE ai_inference_history(" + PK + "created_at INTEGER, image_path TEXT, model_version TEXT, method TEXT, result_pest_id INTEGER REFERENCES pests(id), result_name TEXT, confidence REAL, confidence_level TEXT, quality_json TEXT, warnings TEXT, screening_id INTEGER REFERENCES screening_records(id) ON DELETE SET NULL, extra_images TEXT)",
        "CREATE TABLE ai_datasets(" + PK + "name TEXT, source TEXT, license TEXT, image_count INTEGER, notes TEXT)",

        "CREATE TABLE alert_records(" + PK + "created_at INTEGER, level TEXT, source TEXT, title TEXT, message TEXT, acknowledged INTEGER DEFAULT 0)",
        "CREATE INDEX idx_alert_time ON alert_records(created_at)",

        "CREATE TABLE licenses(" + PK + "license_id TEXT UNIQUE NOT NULL, type INTEGER, owner TEXT, category INTEGER, crop TEXT, modules INTEGER, jurisdiction TEXT, issue_day INTEGER, expiry_day INTEGER, device_limit INTEGER, key_id INTEGER, raw TEXT, imported_at INTEGER, activated INTEGER DEFAULT 0, activation_raw TEXT)",
        "CREATE TABLE license_varieties(" + PK + "license_row_id INTEGER NOT NULL REFERENCES licenses(id) ON DELETE CASCADE, catalog_id INTEGER NOT NULL)",
        "CREATE TABLE license_devices(" + PK + "license_row_id INTEGER NOT NULL REFERENCES licenses(id) ON DELETE CASCADE, device_hash TEXT, activated_at INTEGER)",
        "CREATE TABLE license_revocations(" + PK + "license_id TEXT UNIQUE NOT NULL, revoked_day INTEGER, source TEXT)",

        "CREATE TABLE data_sources(" + PK + "code TEXT UNIQUE, name TEXT, url TEXT, license TEXT, notes TEXT)",
        "CREATE TABLE offline_packages(" + PK + "package_id TEXT, type TEXT, version TEXT, created TEXT, installed_at INTEGER, status TEXT, manifest_json TEXT)",
        "CREATE TABLE sync_queue(" + PK + "created_at INTEGER, entity TEXT, entity_id INTEGER, action TEXT, payload TEXT, exported_at INTEGER)",
        "CREATE TABLE app_settings(key TEXT PRIMARY KEY, value TEXT)",
        "CREATE TABLE audit_log(" + PK + "ts INTEGER, user TEXT, action TEXT, detail TEXT)",
        "CREATE TABLE knowledge_docs(" + PK + "title TEXT, category TEXT, body TEXT, source TEXT)",

        "CREATE VIRTUAL TABLE pest_fts USING fts4(sci, names, category, taxonomy, hosts, symptoms, damage, distribution, seasonal)",
        "CREATE VIRTUAL TABLE knowledge_fts USING fts4(title, body)",
        USER_NOTES,
        SEARCH_HISTORY,
        SELF_STUDY_SAMPLES
    };

    // ---------- query helpers ----------

    public SQLiteDatabase w() { return getWritableDatabase(); }

    public static String[] args(Object[] a) {
        if (a == null || a.length == 0) return null;
        String[] r = new String[a.length];
        for (int i = 0; i < a.length; i++) r[i] = a[i] == null ? null : String.valueOf(a[i]);
        return r;
    }

    public Cursor q(String sql, Object... a) { return getReadableDatabase().rawQuery(sql, args(a)); }

    public List<Row> rows(String sql, Object... a) {
        List<Row> out = new ArrayList<>();
        Cursor c = q(sql, a);
        try {
            String[] cols = c.getColumnNames();
            while (c.moveToNext()) {
                Row r = new Row();
                for (int i = 0; i < cols.length; i++) r.put(cols[i], c.isNull(i) ? null : c.getString(i));
                out.add(r);
            }
        } finally { c.close(); }
        return out;
    }

    public Row row(String sql, Object... a) {
        List<Row> r = rows(sql, a);
        return r.isEmpty() ? null : r.get(0);
    }

    public String str(String sql, Object... a) {
        Cursor c = q(sql, a);
        try { return c.moveToFirst() && !c.isNull(0) ? c.getString(0) : null; } finally { c.close(); }
    }

    public long num(String sql, Object... a) {
        Cursor c = q(sql, a);
        try { return c.moveToFirst() && !c.isNull(0) ? c.getLong(0) : 0; } finally { c.close(); }
    }

    public long insert(String table, ContentValues v) { return w().insertOrThrow(table, null, v); }

    public int update(String table, ContentValues v, long id) { return w().update(table, v, "id=?", new String[]{String.valueOf(id)}); }

    public void exec(String sql, Object... a) {
        if (a == null || a.length == 0) w().execSQL(sql); else w().execSQL(sql, a);
    }

    public void audit(String action, String detail) {
        ContentValues v = new ContentValues();
        v.put("ts", System.currentTimeMillis());
        v.put("user", Prefs.user(ctx) + " (" + Prefs.role(ctx) + ")");
        v.put("action", action);
        v.put("detail", detail);
        w().insert("audit_log", null, v);
    }

    public void alert(String level, String source, String title, String message) {
        ContentValues v = new ContentValues();
        v.put("created_at", System.currentTimeMillis());
        v.put("level", level);
        v.put("source", source);
        v.put("title", title);
        v.put("message", message);
        w().insert("alert_records", null, v);
    }

    public void queue(String entity, long id, String action) {
        ContentValues v = new ContentValues();
        v.put("created_at", System.currentTimeMillis());
        v.put("entity", entity);
        v.put("entity_id", id);
        v.put("action", action);
        w().insert("sync_queue", null, v);
    }

    /** Builds a safe FTS4 MATCH expression: every word becomes a prefix term. Returns null if empty. */
    public static String ftsQuery(String input) {
        if (input == null) return null;
        String clean = input.replaceAll("[^\\p{L}\\p{N} ]", " ").trim();
        if (clean.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (String w : clean.split("\\s+")) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(w).append('*');
        }
        return sb.toString();
    }
}
