package com.gpi.app.itest;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.gpi.app.core.Db;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** New install, reference-data merge and the latest schema upgrade, on the device's own SQLite. */
public class DbDeviceTest {
    private TestContext c;

    @Before public void setUp() { c = TestContext.fresh(); }
    @After public void tearDown() { Db.reset(); }

    /** The counts the seed builder wrote into the bundled gpi_seed.db (meta table). */
    static long seedCount(TestContext c, String table) throws Exception {
        File f = new File(c.getCacheDir(), "seed_copy.db");
        try (InputStream in = c.getAssets().open("db/gpi_seed.db"); OutputStream out = new FileOutputStream(f)) {
            byte[] buf = new byte[65536];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
        }
        SQLiteDatabase s = SQLiteDatabase.openDatabase(f.getPath(), null, SQLiteDatabase.OPEN_READONLY);
        try (Cursor q = s.rawQuery("SELECT value FROM meta WHERE key=?", new String[]{"count_" + table})) {
            assertTrue("no count for " + table, q.moveToFirst());
            return Long.parseLong(q.getString(0));
        } finally {
            s.close();
        }
    }

    static void assertHealthy(Db db) {
        assertEquals("ok", db.str("PRAGMA integrity_check"));
        try (Cursor q = db.q("PRAGMA foreign_key_check")) {
            assertEquals("foreign key problems", 0, q.getCount());
        }
    }

    @Test public void newInstallHasTheSchemaAndAllReferenceData() throws Exception {
        Db db = Db.get(c);
        assertEquals(Db.VERSION, db.num("PRAGMA user_version"));
        for (String t : new String[]{"pests", "crops", "varieties", "pest_synonyms", "knowledge_docs", "control_methods"})
            assertEquals(t, seedCount(c, t), db.num("SELECT COUNT(*) FROM " + t));
        assertEquals(seedCount(c, "pest_synonyms"), db.num("SELECT COUNT(*) FROM pest_synonyms WHERE origin='seed'"));
        assertEquals(db.num("SELECT COUNT(*) FROM pests"), db.num("SELECT COUNT(*) FROM pest_fts"));
        assertNotNull(db.str("SELECT value FROM app_settings WHERE key='seed_version'"));
        assertNotNull(db.str("SELECT value FROM app_settings WHERE key='seed_checked'"));
        assertTrue(c.getDatabasePath(Db.NAME).getName().startsWith("devtest_"));
        assertHealthy(db);
    }

    @Test public void otherScientificNamesAreFoundBySearch() {
        Db db = Db.get(c);
        String name = db.str("SELECT name FROM pest_synonyms WHERE origin='seed' ORDER BY id LIMIT 1");
        long pest = db.num("SELECT pest_id FROM pest_synonyms WHERE name=?", name);
        assertTrue(db.num("SELECT COUNT(*) FROM pest_fts WHERE pest_fts MATCH ? AND docid=?", Db.ftsQuery(name), pest) > 0);
    }

    @Test public void mergeKeepsTheUsersRecordsAndDoesNotDuplicate() {
        Db db = Db.get(c);
        long pest = db.num("SELECT id FROM pests WHERE code='AMARE'");
        long pests = db.num("SELECT COUNT(*) FROM pests"), syn = db.num("SELECT COUNT(*) FROM pest_synonyms WHERE origin='seed'");
        db.exec("INSERT INTO pest_synonyms(pest_id, name, kind, source, origin) VALUES(?, 'Amaranthus devtestus', 'other', 'my notes', 'user')", pest);
        db.exec("INSERT INTO resistance_cases(pest_id, pest_code, moa_system, moa_group, source, origin) VALUES(?, 'AMARE', 'HRAC', '5', 'my field', 'user')", pest);
        // pretend an older reference-data version and a new app install: the next open merges again
        db.exec("UPDATE app_settings SET value='0.0.0 (old)' WHERE key='seed_version'");
        db.exec("DELETE FROM app_settings WHERE key='seed_checked'");
        Db.reset();
        db = Db.get(c);
        assertTrue(!"0.0.0 (old)".equals(db.str("SELECT value FROM app_settings WHERE key='seed_version'")));
        assertEquals(pests, db.num("SELECT COUNT(*) FROM pests"));
        assertEquals(syn, db.num("SELECT COUNT(*) FROM pest_synonyms WHERE origin='seed'"));
        assertEquals(1, db.num("SELECT COUNT(*) FROM pest_synonyms WHERE origin='user' AND name='Amaranthus devtestus' AND pest_id=?", pest));
        assertEquals(1, db.num("SELECT COUNT(*) FROM resistance_cases WHERE origin='user' AND pest_id=?", pest));
        assertHealthy(db);
    }

    @Test public void upgradeFrom13AddsOtherScientificNames() {
        Db db = Db.get(c);
        db.exec("DROP TABLE pest_synonyms");
        db.w().setVersion(13);
        Db.reset();
        db = Db.get(c);                                  // onUpgrade(13, 14) recreates the table
        assertEquals(Db.VERSION, db.num("PRAGMA user_version"));
        assertTrue(db.num("SELECT COUNT(*) FROM sqlite_master WHERE name='idx_pest_synonyms'") == 1);
        assertHealthy(db);
    }
}
