package com.gpi.app.core;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteConstraintException;
import android.database.sqlite.SQLiteDatabase;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * Reference data from the bundled SQLite database (assets/db/gpi_seed.db, built by tools/build_seed_db.py).
 *
 * When the bundled version (assets/db/gpi_seed.version) differs from app_settings.seed_version (new install,
 * app update or restored backup), the file is attached as "s" and assets/db/seed_merge.sql runs in one
 * transaction. The merge matches records by natural key, refreshes seeded 'draft' records and keeps
 * reviewed records and user data, so the same routine creates and upgrades the database.
 */
final class Seed {
    private Seed() {}

    static final String ASSET_DB = "db/gpi_seed.db";
    static final String ASSET_VERSION = "db/gpi_seed.version";
    static final String ASSET_MERGE = "db/seed_merge.sql";
    /** Seed table layout this code understands (PRAGMA user_version of gpi_seed.db). */
    static final int SEED_FORMAT = 2;
    private static final String PRUNE_MARK = "-- #PRUNE";

    /** Merges the bundled reference data if it is newer than (or different from) what the database holds. */
    static void runIfNeeded(Context c, SQLiteDatabase db) {
        String bundled;
        try {
            bundled = asset(c, ASSET_VERSION).trim();
        } catch (Exception e) {
            throw new RuntimeException("Reference data missing: " + e.getMessage(), e);
        }
        if (bundled.equals(str(db, "SELECT value FROM app_settings WHERE key='seed_version'"))) return;
        run(c, db);
    }

    static void run(Context c, SQLiteDatabase db) {
        File copy = new File(c.getNoBackupFilesDir(), "gpi_seed.db");
        try {
            String[] parts = statementsAround(asset(c, ASSET_MERGE));
            extract(c, copy);
            db.execSQL("ATTACH DATABASE ? AS s", new Object[]{copy.getPath()});
            try {
                Long format = one(db, "PRAGMA s.user_version");
                if (format == null || format != SEED_FORMAT)
                    throw new IllegalStateException("seed format " + format + ", expected " + SEED_FORMAT);
                db.beginTransaction();
                try {
                    exec(db, parts[0]);
                    prune(db);
                    exec(db, parts[1]);
                    db.setTransactionSuccessful();
                } finally {
                    db.endTransaction();
                }
            } finally {
                db.execSQL("DETACH DATABASE s");
            }
        } catch (Exception e) {
            throw new RuntimeException("Reference data failed: " + e.getMessage(), e);
        } finally {
            //noinspection ResultOfMethodCallIgnored
            copy.delete();
        }
    }

    /** Splits the merge script at the prune mark into two lists of statements (";" at the end of a line). */
    private static String[] statementsAround(String sql) {
        String s = "\n" + sql.replace("\r\n", "\n") + "\n";
        String line = "\n" + PRUNE_MARK + "\n";   // the mark must stand alone on its line
        int mark = s.indexOf(line);
        if (mark < 0 || s.indexOf(line, mark + 1) >= 0)
            throw new IllegalStateException("merge script needs exactly one " + PRUNE_MARK + " line");
        return new String[]{s.substring(0, mark), s.substring(mark + line.length())};
    }

    private static void exec(SQLiteDatabase db, String script) {
        StringBuilder stmt = new StringBuilder();
        for (String line : script.split("\n")) {
            String t = line.trim();
            if (t.isEmpty() || t.startsWith("--")) continue;
            stmt.append(line).append('\n');
            if (t.endsWith(";")) {
                db.execSQL(stmt.toString().trim());
                stmt.setLength(0);
            }
        }
        if (stmt.toString().trim().length() > 0) db.execSQL(stmt.toString().trim());
    }

    /**
     * Removes seeded records that are no longer in the seed (e.g. organisms or varieties not relevant to
     * Northeast Asia). Records still referenced by user data (screenings, predictions, detections…) are
     * kept: those references have no ON DELETE CASCADE, so the delete fails with a constraint error.
     */
    private static void prune(SQLiteDatabase db) {
        for (long id : ids(db, "SELECT id FROM main.pests WHERE verification_status='draft' AND code NOT IN (SELECT code FROM s.pests)")) {
            if (tryDelete(db, "pests", id)) db.delete("pest_fts", "docid=?", new String[]{String.valueOf(id)});
        }
        for (long id : ids(db, "SELECT id FROM main.varieties WHERE verification_status='draft' AND catalog_id IS NOT NULL " +
                "AND catalog_id NOT IN (SELECT catalog_id FROM s.varieties)")) {
            tryDelete(db, "varieties", id);
        }
        for (long id : ids(db, "SELECT c.id FROM main.crops c WHERE c.code NOT IN (SELECT code FROM s.crops) " +
                "AND NOT EXISTS (SELECT 1 FROM main.varieties v WHERE v.crop_id=c.id AND IFNULL(v.verification_status,'')<>'draft')")) {
            tryDelete(db, "crops", id);
        }
    }

    private static boolean tryDelete(SQLiteDatabase db, String table, long id) {
        try {
            return db.delete(table, "id=?", new String[]{String.valueOf(id)}) > 0;
        } catch (SQLiteConstraintException stillUsed) {
            return false;   // referenced by user records: keep
        }
    }

    private static List<Long> ids(SQLiteDatabase db, String sql) {
        List<Long> out = new ArrayList<>();
        Cursor c = db.rawQuery(sql, null);
        try { while (c.moveToNext()) out.add(c.getLong(0)); } finally { c.close(); }
        return out;
    }

    private static void extract(Context c, File to) throws Exception {
        try (InputStream in = c.getAssets().open(ASSET_DB); OutputStream out = new FileOutputStream(to)) {
            byte[] buf = new byte[64 * 1024];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
    }

    private static String asset(Context c, String name) throws Exception {
        return new String(IO.readAll(c.getAssets().open(name)), Charset.forName("UTF-8"));
    }

    static String str(SQLiteDatabase db, String sql, String... args) {
        Cursor c = db.rawQuery(sql, args);
        try { return c.moveToFirst() ? c.getString(0) : null; } finally { c.close(); }
    }

    static Long one(SQLiteDatabase db, String sql, String... args) {
        Cursor c = db.rawQuery(sql, args);
        try { return c.moveToFirst() && !c.isNull(0) ? c.getLong(0) : null; } finally { c.close(); }
    }
}
