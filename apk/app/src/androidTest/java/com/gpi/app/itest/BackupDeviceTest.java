package com.gpi.app.itest;

import com.gpi.app.core.Backup;
import com.gpi.app.core.Crypto;
import com.gpi.app.core.Db;
import com.gpi.app.core.IO;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** Encrypted backup and restore of the whole database (SRS 14, OFF-010). */
public class BackupDeviceTest {
    private TestContext c;
    private File dir;

    @Before public void setUp() {
        c = TestContext.fresh();
        dir = c.getExternalFilesDir("Backups");
    }

    @After public void tearDown() { Db.reset(); }

    private static void mark(Db db, String v) {
        db.exec("INSERT OR REPLACE INTO app_settings(key, value) VALUES('devtest_marker', ?)", v);
    }

    private static String marker(Db db) { return db.str("SELECT value FROM app_settings WHERE key='devtest_marker'"); }

    private void refused(File backup, String password, String expected) {
        try {
            Backup.restore(c, backup, password.toCharArray(), dir);
            fail("restore should fail: " + expected);
        } catch (Exception e) {
            assertTrue(e.getMessage(), e.getMessage().contains(expected));
        }
    }

    @Test public void restoreBringsBackTheBackedUpDatabase() throws Exception {
        Db db = Db.get(c);
        mark(db, "before");
        File bk = new File(dir, "devtest.gpibk");
        Backup.create(c, bk, "field pass".toCharArray());
        mark(db, "after");
        db.exec("INSERT INTO resistance_cases(pest_code, moa_system, moa_group, source, origin) VALUES('AMARE', 'HRAC', '2', 'later', 'user')");

        File safety = Backup.restore(c, bk, "field pass".toCharArray(), dir);
        db = Db.get(c);
        assertEquals("before", marker(db));
        assertEquals(0, db.num("SELECT COUNT(*) FROM resistance_cases"));
        DbDeviceTest.assertHealthy(db);
        // the safety copy holds the database as it was just before the restore
        byte[] head = new byte[15];
        System.arraycopy(IO.readAll(safety), 0, head, 0, 15);
        assertEquals("SQLite format 3", new String(head, StandardCharsets.US_ASCII));
        assertTrue(safety.length() > 100000);
    }

    @Test public void wrongPasswordChangesNothing() throws Exception {
        Db db = Db.get(c);
        mark(db, "kept");
        File bk = new File(dir, "devtest.gpibk");
        Backup.create(c, bk, "right".toCharArray());
        mark(db, "current");
        refused(bk, "wrong", "Wrong password");
        assertEquals("current", marker(Db.get(c)));
        assertEquals(0, dir.listFiles((d, n) -> n.startsWith("before_restore_")).length);
    }

    @Test public void anEncryptedFileThatIsNotADatabaseIsRefused() throws Exception {
        Db db = Db.get(c);
        mark(db, "current");
        File plain = new File(dir, "notes.txt"), bk = new File(dir, "notes.gpibk");
        IO.write(plain, new String(new char[300]).replace('\0', 'x').getBytes(StandardCharsets.US_ASCII));
        Crypto.encrypt(plain, bk, "pw".toCharArray());
        refused(bk, "pw", "not a SQLite database");
        IO.write(bk, "hello, not a backup at all, just some text written to a file to be refused".getBytes(StandardCharsets.US_ASCII));
        refused(bk, "pw", "Not a GPI backup file");
        assertEquals("current", marker(Db.get(c)));
    }

    @Test public void backupIsNotReadableWithoutThePassword() throws Exception {
        Db db = Db.get(c);
        mark(db, "secret-marker-7731");
        File bk = new File(dir, "devtest.gpibk");
        Backup.create(c, bk, "pw".toCharArray());
        String raw = new String(IO.readAll(bk), StandardCharsets.ISO_8859_1);
        assertTrue(raw.startsWith("GPIBK1"));
        assertTrue(!raw.contains("SQLite format 3") && !raw.contains("secret-marker-7731"));
    }

}
