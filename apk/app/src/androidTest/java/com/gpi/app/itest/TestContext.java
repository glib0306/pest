package com.gpi.app.itest;

import android.content.Context;
import android.content.ContextWrapper;
import android.content.SharedPreferences;
import android.database.DatabaseErrorHandler;
import android.database.sqlite.SQLiteDatabase;

import com.gpi.app.core.Db;

import java.io.File;

/**
 * The app's context with its own database, settings and folders, all named "devtest", so the device tests
 * never read or change the user's data. Db.get(...) asks for the application context: this returns itself.
 */
final class TestContext extends ContextWrapper {
    private static final String P = "devtest_";
    private final File root;

    private TestContext(Context base) {
        super(base);
        root = new File(base.getCacheDir(), "devtest");
    }

    /** A clean test context: no database, settings or files from an earlier test. */
    static TestContext fresh() {
        Db.reset();
        TestContext c = new TestContext(GpiTestRunner.target());
        c.deleteDatabase(Db.NAME);
        c.getSharedPreferences("gpi", MODE_PRIVATE).edit().clear().commit();
        delete(c.root);
        return c;
    }

    private static void delete(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) delete(k);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    private File dir(String name) {
        File d = new File(root, name);
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    @Override public Context getApplicationContext() { return this; }
    @Override public File getDatabasePath(String name) { return super.getDatabasePath(P + name); }
    @Override public SQLiteDatabase openOrCreateDatabase(String name, int mode, SQLiteDatabase.CursorFactory f) {
        return super.openOrCreateDatabase(P + name, mode, f);
    }
    @Override public SQLiteDatabase openOrCreateDatabase(String name, int mode, SQLiteDatabase.CursorFactory f, DatabaseErrorHandler h) {
        return super.openOrCreateDatabase(P + name, mode, f, h);
    }
    @Override public boolean deleteDatabase(String name) { return super.deleteDatabase(P + name); }
    @Override public SharedPreferences getSharedPreferences(String name, int mode) { return super.getSharedPreferences(P + name, mode); }
    @Override public File getFilesDir() { return dir("files"); }
    @Override public File getNoBackupFilesDir() { return dir("nobackup"); }
    @Override public File getCacheDir() { return dir("cache"); }
    @Override public File getExternalFilesDir(String type) { return dir(type == null ? "external" : "external/" + type); }
}
