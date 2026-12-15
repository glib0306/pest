package com.gpi.app.itest;

import com.gpi.app.PestListActivity;
import com.gpi.app.core.Db;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * BioGuard NFR-006: the encyclopedia with 100,000 entries. The test database gets 100,000 made-up organisms
 * ("Synthetica 000001" …, each with a common name and a search-index row) next to the 400 real ones, then the
 * encyclopedia search is timed with the screen's own query (PestListActivity.listQuery, no crop or filter). Times are reported, not judged here: the SRS
 * target and the reference phones are not agreed yet (GPI-DOC-11 NFR-001 to NFR-005). Takes a few minutes, so it is not
 * in GpiTestRunner.ALL; start it by name (-e class com.gpi.app.itest.ScaleDeviceTest).
 */
public class ScaleDeviceTest {
    static final int N = 100000, CHUNK = 10000, RUNS = 3;

    private Db db;
    private GpiTestRunner r;

    @Before public void setUp() {
        r = GpiTestRunner.instance();
        db = Db.get(TestContext.fresh());
        long t0 = System.currentTimeMillis();
        for (int from = 1; from <= N; from += CHUNK) {
            int to = from + CHUNK - 1;
            db.w().beginTransaction();
            try {
                db.exec("WITH RECURSIVE n(i) AS (SELECT ? UNION ALL SELECT i + 1 FROM n WHERE i < ?) "
                        + "INSERT INTO pests(code, scientific_name, category, overview) "
                        + "SELECT 'SYN' || i, 'Synthetica ' || printf('%06d', i), 'insect', 'Made-up test entry ' || i || ' for the scale test' FROM n", from, to);
                db.exec("INSERT INTO pest_names(pest_id, name, language, is_primary) SELECT id, 'Scale moth ' || substr(code, 4), 'en', 1 "
                        + "FROM pests WHERE code LIKE 'SYN%' AND CAST(substr(code, 4) AS INTEGER) BETWEEN ? AND ?", from, to);
                db.exec("INSERT INTO pest_fts(docid, sci, names, category) SELECT id, scientific_name, 'Scale moth ' || substr(code, 4), category "
                        + "FROM pests WHERE code LIKE 'SYN%' AND CAST(substr(code, 4) AS INTEGER) BETWEEN ? AND ?", from, to);
                db.w().setTransactionSuccessful();
            } finally {
                db.w().endTransaction();
            }
            r.note("scale: " + to + " entries added");
        }
        r.note("scale: 100,000 entries added in " + (System.currentTimeMillis() - t0) + " ms");
    }

    @After public void tearDown() { Db.reset(); }

    /**
     * Median time of RUNS list loads as the encyclopedia screen does them (PestListActivity.listQuery): the shown
     * rows (at most LIMIT) and, when the limit is reached, the count of all matches.
     */
    private long time(String label, String q, long expectTotal) {
        long[] ms = new long[RUNS];
        for (int i = 0; i < RUNS; i++) {
            long t = System.nanoTime();
            PestListActivity.ListQuery lq = PestListActivity.listQuery(q, null, null, null, null, "", null);
            int shown = db.rows(lq.sql, lq.args).size();
            long total = shown < PestListActivity.LIMIT ? shown : db.num(lq.countSql, lq.countArgs);
            ms[i] = (System.nanoTime() - t) / 1000000;
            assertTrue(label + ": " + shown + " shown", shown <= PestListActivity.LIMIT);
            if (expectTotal >= 0) assertEquals(label, expectTotal, total);
            else assertTrue(label + ": " + total, total >= -expectTotal);   // negative: at least that many
            r.note("scale: " + label + " run " + (i + 1) + ": " + ms[i] + " ms, " + shown + " shown of " + total);
        }
        Arrays.sort(ms);
        r.note(String.format(java.util.Locale.US, "scale: %s: median %d ms (%d–%d)", label, ms[RUNS / 2], ms[0], ms[RUNS - 1]));
        return ms[RUNS / 2];
    }

    @Test public void searchWith100000Entries() {
        long real = db.num("SELECT COUNT(*) FROM pests WHERE code NOT LIKE 'SYN%'");
        assertEquals(N + real, db.num("SELECT COUNT(*) FROM pests"));
        assertEquals("ok", db.str("PRAGMA integrity_check"));
        time("one exact name (\"Synthetica 054321\")", "Synthetica 054321", 1);
        time("a real organism (\"Spodoptera frugiperda\")", "Spodoptera frugiperda", -1);
        time("a word in every made-up name (\"scale moth\"; real texts about scale insects match too)", "scale moth", -N);
        time("the whole list, no search", "", N + real);
        long[] ms = new long[RUNS];
        for (int i = 0; i < RUNS; i++) {
            long t = System.nanoTime();
            List<String> sug = PestListActivity.suggestions(db, "Synthetica 0543", 5);
            ms[i] = (System.nanoTime() - t) / 1000000;
            assertEquals(5, sug.size());
        }
        Arrays.sort(ms);
        r.note(String.format(java.util.Locale.US, "scale: name suggestions while typing (\"Synthetica 0543\"): median %d ms (%d–%d)", ms[RUNS / 2], ms[0], ms[RUNS - 1]));
    }
}
