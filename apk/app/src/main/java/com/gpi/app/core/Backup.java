package com.gpi.app.core;

import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Encrypted database backups (SRS 14, OFF-010; AES-256-GCM through {@link Crypto}). The screens are in
 * DataActivity; this class holds the file work so the device tests (src/androidTest) can check it.
 */
public final class Backup {
    private Backup() {}

    /** Writes the whole database, encrypted with the password, to out. */
    public static void create(Context c, File out, char[] password) throws Exception {
        Db.get(c).num("PRAGMA wal_checkpoint(FULL)");
        Crypto.encrypt(c.getDatabasePath(Db.NAME), out, password);
    }

    /**
     * Replaces the database with the backup. The current database is first copied to safetyDir; that copy is
     * returned. Nothing is changed when the password is wrong or the file is not a GPI backup of a database.
     * The shared Db instance is closed: the next Db.get opens the restored file (and merges newer reference data).
     */
    public static File restore(Context c, File backup, char[] password, File safetyDir) throws Exception {
        byte[] data = Crypto.decrypt(backup, password);
        if (data.length < 100 || !new String(data, 0, 15, StandardCharsets.US_ASCII).equals("SQLite format 3"))
            throw new IOException("Decrypted file is not a SQLite database");
        File dbFile = c.getDatabasePath(Db.NAME);
        Db.get(c).num("PRAGMA wal_checkpoint(FULL)");
        File safety = new File(safetyDir, "before_restore_" + System.currentTimeMillis() + ".db");
        IO.copy(dbFile, safety);
        Db.reset();
        for (String suffix : new String[]{"-wal", "-shm", "-journal"}) {
            File f = new File(dbFile.getPath() + suffix);
            if (f.exists() && !f.delete()) throw new IOException("Could not remove " + f.getName());
        }
        IO.write(dbFile, data);
        return safety;
    }
}
