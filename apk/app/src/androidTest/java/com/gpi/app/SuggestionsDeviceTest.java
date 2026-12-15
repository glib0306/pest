package com.gpi.app;

import com.gpi.app.core.Db;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** Name suggestions under the search box (BioGuard DIC-028), on the test database (itest.TestContext). */
public class SuggestionsDeviceTest {
    private Db db;

    @Before public void setUp() { db = Db.get(com.gpi.app.itest.TestAccess.freshContext()); }
    @After public void tearDown() { Db.reset(); }

    @Test public void scientificAndCommonNamesThatStartWithTheText() {
        List<String> s = PestListActivity.suggestions(db, "Spodo", 5);
        assertFalse(s.isEmpty());
        for (String n : s) assertTrue(n, n.toLowerCase().startsWith("spodo"));
        assertTrue(s.contains("Spodoptera frugiperda") || s.size() == 5);
        assertTrue(PestListActivity.suggestions(db, "fall army", 5).contains("Fall armyworm"));
    }

    @Test public void otherScientificNamesAndChinese() {
        String syn = db.str("SELECT name FROM pest_synonyms WHERE origin='seed' ORDER BY id LIMIT 1");
        assertTrue(PestListActivity.suggestions(db, syn.substring(0, 6), 50).contains(syn));
        String zh = db.str("SELECT name FROM pest_names WHERE language='zh' AND name<>'' ORDER BY id LIMIT 1");
        assertTrue(zh, PestListActivity.suggestions(db, zh.substring(0, Math.min(2, zh.length())), 50).contains(zh) || zh.length() < 2);
    }

    @Test public void shortTextTheSameNameAndWildcardsGiveNothingOdd() {
        assertTrue(PestListActivity.suggestions(db, "S", 5).isEmpty());
        assertFalse(PestListActivity.suggestions(db, "Spodoptera frugiperda", 5).contains("Spodoptera frugiperda"));
        assertTrue(PestListActivity.suggestions(db, "%%", 5).isEmpty());
        assertTrue(PestListActivity.suggestions(db, "__", 5).isEmpty());
        assertEquals(3, PestListActivity.suggestions(db, "Sp", 3).size());
    }
}
