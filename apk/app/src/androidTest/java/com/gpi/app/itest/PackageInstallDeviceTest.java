package com.gpi.app.itest;

import com.gpi.app.core.Db;
import com.gpi.app.license.UpdatePackage;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Signed update packages written into the database (DEC-31, DEC-66, DEC-71): what each type replaces and keeps,
 * and the replay check per type and country. Fixtures: see Fixtures.
 */
public class PackageInstallDeviceTest {
    private Db db;

    @Before public void setUp() { db = Db.get(TestContext.fresh()); }
    @After public void tearDown() { Db.reset(); }

    private int install(String text) throws Exception {
        UpdatePackage p = UpdatePackage.parse(text);
        assertNull(p.id, p.refusal(db));
        return p.apply(db);
    }

    private String refusal(String text) throws Exception { return UpdatePackage.parse(text).refusal(db); }

    @Test public void resistanceCasesPerCountry() throws Exception {
        long amare = db.num("SELECT id FROM pests WHERE code='AMARE'");
        assertEquals(2, install(Fixtures.RES_CN_1));
        assertEquals(2, db.num("SELECT COUNT(*) FROM resistance_cases WHERE origin='package' AND country='CN'"));
        assertEquals(amare, db.num("SELECT pest_id FROM resistance_cases WHERE pest_code='AMARE'"));
        db.exec("INSERT INTO resistance_cases(pest_id, pest_code, moa_system, moa_group, country, source, origin) VALUES(?, 'AMARE', 'HRAC', '5', 'CN', 'my field', 'user')", amare);

        assertEquals(1, install(Fixtures.RES_KR_1));    // other country: its own sequence
        assertEquals(1, db.num("SELECT COUNT(*) FROM resistance_cases WHERE country='KR' AND pest_id IS NULL AND pest_code='NOSUCH'"));

        assertEquals(1, install(Fixtures.RES_CN_2));    // replaces the CN package rows only
        assertEquals(1, db.num("SELECT COUNT(*) FROM resistance_cases WHERE origin='package' AND country='CN'"));
        assertEquals("9", db.str("SELECT moa_group FROM resistance_cases WHERE origin='package' AND country='CN'"));
        assertEquals(1, db.num("SELECT COUNT(*) FROM resistance_cases WHERE origin='user'"));
        assertEquals(1, db.num("SELECT COUNT(*) FROM resistance_cases WHERE country='KR'"));

        assertEquals("resistance:CN", db.str("SELECT type FROM offline_packages WHERE package_id='DEV-RES-CN-2'"));
        assertTrue(refusal(Fixtures.RES_CN_2).contains("already installed"));
        assertTrue(refusal(Fixtures.RES_CN_OLD).contains("newer or equal"));   // new id, old sequence: a replay
    }

    @Test public void registrationsReplaceOneCountry() throws Exception {
        assertEquals(2, install(Fixtures.REG_CN_1));
        assertEquals("high", db.str("SELECT pollinator_risk FROM pesticide_products WHERE product_name='Alpha'"));
        assertEquals("Fixture label", db.str("SELECT pollinator_source FROM pesticide_products WHERE product_name='Alpha'"));
        assertEquals(7, db.num("SELECT phi_days FROM pesticide_products WHERE product_name='Alpha'"));
        assertEquals(1, install(Fixtures.REG_KR_1));
        assertEquals(1, install(Fixtures.REG_CN_2));
        assertEquals("Gamma", db.str("SELECT group_concat(product_name) FROM pesticide_products WHERE country='CN'"));
        assertEquals("Delta", db.str("SELECT group_concat(product_name) FROM pesticide_products WHERE country='KR'"));
        assertEquals("2", db.str("SELECT version FROM offline_packages WHERE type='registrations:CN' AND package_id='DEV-REG-CN-2'"));
        assertTrue(refusal(Fixtures.REG_CN_1).contains("already installed"));
    }

    @Test public void revocations() throws Exception {
        assertEquals(2, install(Fixtures.REV_1));
        assertEquals(20788, db.num("SELECT revoked_day FROM license_revocations WHERE license_id='GPI-DEV-1'"));
        assertTrue(db.str("SELECT revoked_day FROM license_revocations WHERE license_id='GPI-DEV-2'") == null);
        assertTrue(refusal(Fixtures.REV_1).contains("already installed"));
        assertEquals(1, db.num("SELECT COUNT(*) FROM audit_log WHERE action='package.install' AND detail LIKE 'DEV-REV-1 %'"));
    }

    @Test public void libraryDocumentIsReplacedWithItsSearchIndex() throws Exception {
        long docs = db.num("SELECT COUNT(*) FROM knowledge_docs");
        assertEquals(1, install(Fixtures.KNOW_1));
        assertEquals(docs + 1, db.num("SELECT COUNT(*) FROM knowledge_docs"));
        assertEquals(1, db.num("SELECT COUNT(*) FROM knowledge_fts WHERE knowledge_fts MATCH 'Zyxwvut'"));
        assertEquals(1, install(Fixtures.KNOW_2));
        assertEquals(docs + 1, db.num("SELECT COUNT(*) FROM knowledge_docs"));
        assertEquals(0, db.num("SELECT COUNT(*) FROM knowledge_fts WHERE knowledge_fts MATCH 'Zyxwvut'"));
        assertEquals(1, db.num("SELECT COUNT(*) FROM knowledge_fts WHERE knowledge_fts MATCH 'Qponml'"));
        DbDeviceTest.assertHealthy(db);
    }
}
