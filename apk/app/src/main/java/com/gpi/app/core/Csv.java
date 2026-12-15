package com.gpi.app.core;

import android.database.Cursor;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.Charset;

/** Writes a query result as UTF-8 CSV. */
public final class Csv {
    private Csv() {}

    public static int write(Db db, File out, String sql, Object... args) throws IOException {
        Cursor c = db.q(sql, args);
        int n = 0;
        try (Writer w = new OutputStreamWriter(new FileOutputStream(out), Charset.forName("UTF-8"))) {
            String[] cols = c.getColumnNames();
            for (int i = 0; i < cols.length; i++) { if (i > 0) w.write(','); w.write(esc(cols[i])); }
            w.write("\r\n");
            while (c.moveToNext()) {
                for (int i = 0; i < cols.length; i++) {
                    if (i > 0) w.write(',');
                    w.write(c.isNull(i) ? "" : esc(c.getString(i)));
                }
                w.write("\r\n");
                n++;
            }
        } finally { c.close(); }
        return n;
    }

    static String esc(String s) {
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) return "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }
}
