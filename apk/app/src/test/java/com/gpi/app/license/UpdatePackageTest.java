package com.gpi.app.license;

import org.json.JSONObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Signed update packages (.gpipkg, DEC-31). RES_CN, RES_ALL, REG_CN and REV were issued by the generator CLI
 * (QR/generator/pkg.js) with development key 1 from made-up test rows; the refusal fixtures sign manifests the
 * generator itself would refuse, to check that the app refuses them too. When production keys replace the
 * development key (GPI-DOC-10 NC-01), issue new fixtures the same way:
 *
 *   node pkg.js --type resistance    --in res.csv --seq 1 --country CN --id PKG-RES-CN-TEST
 *   node pkg.js --type resistance    --in res.csv --seq 2 --id PKG-RES-ALL-TEST
 *   node pkg.js --type registrations --in reg.csv --seq 3 --country cn --id PKG-REG-CN-TEST
 *   node pkg.js --type revocations   --in rev.csv --seq 1 --id PKG-REV-TEST
 */
public class UpdatePackageTest {
    static final String RES_CN = "GPIPKG1:AQF7InR5cGUiOiJyZXNpc3RhbmNlIiwiaWQiOiJQS0ctUkVTLUNOLVRFU1QiLCJzZXEiOjEsImNyZWF0ZWQiOiIyMDI2LTEyLTE1Ii"
            + "wiY291bnRyeSI6IkNOIiwiaXRlbXMiOlt7InBlc3RfY29kZSI6IkFNQVJFIiwibW9hX3N5c3RlbSI6IkhSQUMiLCJtb2FfZ3JvdXAiOiIyIiwi"
            + "Y291bnRyeSI6IkNOIiwiZmlyc3RfeWVhciI6MjAxMCwiYWN0aXZlX2luZ3JlZGllbnQiOiJ0ZXN0IGFpIiwibm90ZSI6ImZpeHR1cmUiLCJzb3"
            + "VyY2UiOiJUZXN0IGZpeHR1cmUgc291cmNlIn1dfX1/m6PMuUpfnf/NxBWI+MLX3oMUukxyQ/nIImFQvFdTOtv3NTBv933X6z2pWXYjbqCYkq8c"
            + "IRR36zIGe7zhEYZVFU9H/8RbOk55m+y0DrewQOkJB+X/E2wdCt7oXz/ElQErXabngZyaJppxf7PljDs5eBD/KR7Et0Hb9HvWVynBIkLsxv7f6Z"
            + "9UshHO0v+NzTpt9coXXUPrCbCqrnWXIJHZvFrANDI1LJuumnEydYn4D8y+/VYb7DZ2R8kKoZUENI93Usd5bGT4aNMA2cFQlnt9rKrcu9eWg+2h"
            + "Pa1uyJxq7/I002X3mAnI5gRYSNGRSmwqWhrlOeuywaecZriDzcc=";

    static final String RES_ALL = "GPIPKG1:AQF7InR5cGUiOiJyZXNpc3RhbmNlIiwiaWQiOiJQS0ctUkVTLUFMTC1URVNUIiwic2VxIjoyLCJjcmVhdGVkIjoiMjAyNi0xMi0xNS"
            + "IsIml0ZW1zIjpbeyJwZXN0X2NvZGUiOiJBTUFSRSIsIm1vYV9zeXN0ZW0iOiJIUkFDIiwibW9hX2dyb3VwIjoiMiIsImNvdW50cnkiOiJDTiIs"
            + "ImZpcnN0X3llYXIiOjIwMTAsImFjdGl2ZV9pbmdyZWRpZW50IjoidGVzdCBhaSIsIm5vdGUiOiJmaXh0dXJlIiwic291cmNlIjoiVGVzdCBmaX"
            + "h0dXJlIHNvdXJjZSJ9XX2BDcXbcWPixhQlu6XUwXpZcHL2u6qaQGTPffagzdJg5Mos0gzCMsucVulFgFE/eLcVxJbhR10OHYU0iN+L+SFSD5wk"
            + "zLAyIDJnRqjlHyDJYAqi3j9TwdjDOam8MGsiOqjFwQ04m4nIx7OcK9wlSAcFbtieIPNPqZevYln98H2HaZJQPp7cm/JW+QXs4oQRs4E6nuOg4U"
            + "gzvNqXiPS590T/xPW3geDP9eBgrt07AZ0gJsnrYH9BJ89S/u/Mj5vJ/5h+CP4Mta5gM4DpAq/+bGWnysyu75Nr6d+fGkoZJtswCgNOlJSZdiYr"
            + "3HN1COKXhD3xpLYCkU4lMjP9dQlb+lQy";

    static final String REG_CN = "GPIPKG1:AQF7InR5cGUiOiJyZWdpc3RyYXRpb25zIiwiaWQiOiJQS0ctUkVHLUNOLVRFU1QiLCJzZXEiOjMsImNyZWF0ZWQiOiIyMDI2LTEyLT"
            + "E1IiwiY291bnRyeSI6IkNOIiwiaXRlbXMiOlt7InByb2R1Y3RfbmFtZSI6IkZpeHR1cmUgcHJvZHVjdCIsImFjdGl2ZV9pbmdyZWRpZW50Ijoi"
            + "dGVzdCBhaSIsIm1vYV9ncm91cCI6IjRBIiwicmVnaXN0cmF0aW9uX25vIjoiUEQtVEVTVC0xIiwidGFyZ2V0X3Blc3RzIjoiYXBoaWRzIiwiY3"
            + "JvcHMiOiJyaWNlIiwicGhpX2RheXMiOjcsInJlaV9ob3VycyI6MTIsInZhbGlkX3VudGlsIjoiMjAyNy0xMi0zMSIsInBvbGxpbmF0b3Jfcmlz"
            + "ayI6ImhpZ2giLCJwb2xsaW5hdG9yX3NvdXJjZSI6IkZpeHR1cmUgbGFiZWwifV19jernoNxu2B+Ruj4pLfYznYM4/bRbLrNZ+UNPwY1YsODhYi"
            + "29B39nMFbfZLlEmHanHvwF6Ja3jO1F9Mm6YSHfu9Tb59JNJEmPyrZ+icgjllCT3lY9N+FSD0szIsarGYWlaHm9RqgN7XyVazAtKhcsMwIFqazV"
            + "WrYp3IPjcja3nvCoG7rS2kHmq+Vxxq0YEf0KHapUWLApoZYxs43W5O6ypkLzUj57/1x14j7QOHz8IXWsUqkp91XudYI/nLTQejWe/gsPtluY5K"
            + "KF2X4mL2L6wakwr5AIhA3SRKccHr4Yg37aLG6t9g/J+SKCEDIfLP5ufYMx/+MXa+gKPd9SDjMNOg==";

    static final String REV = "GPIPKG1:AQF7InR5cGUiOiJyZXZvY2F0aW9ucyIsImlkIjoiUEtHLVJFVi1URVNUIiwic2VxIjoxLCJjcmVhdGVkIjoiMjAyNi0xMi0xNSIsIm"
            + "l0ZW1zIjpbeyJsaWNlbnNlX2lkIjoiR1BJLVRFU1QtMSIsImRheSI6IjIwMjYtMTItMDEifV19b450ltpi0/HZl63zdJA2D6kPp48MNGRH+f6Z"
            + "DR8CHnoWw4ysXyKc9EsSSPCjvhGDbvP5MxOnPFBuQTRrE7C/iIdjjMQGqupSPJT7gqlaZKW3nisJz4/IgRIGBOa7aofOw+30fC59ezAo4XsmjY"
            + "EPxZ+ntauZ4gsYo5bNRypn8JcODujXweunAT64c+vcqRESgyLBbQ8+AGYVVbtHCBMbTqhQZlQ+kO+ecJ0JZP1dfmc8Ah7U94cKN6rVIjnZH5Cb"
            + "YlOR3mCACJzgxzP/vx6988PzlvxZNo090JVzxpDT6IOSulEPyEqL8YKFKl1r/mHBsqBHQDX2PFOq8cBVdZAnlg==";

    static final String UNKNOWN_TYPE = "GPIPKG1:AQF7InR5cGUiOiJ3ZWF0aGVyIiwiaWQiOiJQS0ctWCIsInNlcSI6MSwiY3JlYXRlZCI6IjIwMjYtMTItMTUiLCJpdGVtcyI6W3t9XX"
            + "1Dk2SEG2FwyAJ49RysCBWwr6YBlREzkYaZoCzm6HvqfRuu+GzoZ5FKSvWeaS0bovRfhuGlYPDfh1aUp8Dn8H7o9DrvI4YzulFEaYgjhExP5jCS"
            + "6UgPs69svH3gemkjq2r10BaFobfz4ii5A+kHeBUZvvpEvFoBSVFxQ85MHZ2F9cSbdIZPYFKj/RxdkxEEQRq528UYMcvpDsxCvGd1t5QZDZ26Ze"
            + "hJbOSTzc5uZIne2de/wUC67rJyUY4hju4vsHFjdpfw6kQwNwQab9EMNlHyo4B7lcbByLASngIlzkHCx/wteZjcgBx8ng7dJkez9oY9+HsJg4dS"
            + "/yOnMEKs5Aj4";

    static final String REG_NO_COUNTRY = "GPIPKG1:AQF7InR5cGUiOiJyZWdpc3RyYXRpb25zIiwiaWQiOiJQS0ctUiIsInNlcSI6MSwiY3JlYXRlZCI6IjIwMjYtMTItMTUiLCJpdGVtcy"
            + "I6W3t9XX168KcsWNXqZyd3pw9GHUNhpg0EOx61PIDvsLhZccC+vAt/ldcMLm4nV+FQ8lU4MnOe8AD3MHskl0ZWc3kNEo9a9H0gL2RzBbRVCH4G"
            + "6mtJS6TlJOb4n1SN9jK7jHw8PqQJbUGuV+SLn0RoA8vcXKaAQMYIkRG6XPLrQxGx9L8Fpe4oclKHL+ejSXsyBoh0qhGuAHiZ0/2p2AfuCo+meu"
            + "Z0X+UO1UeaIAD2oa06vE/HGrZ5lZ82IRxLnZLJ6JrCFIZo09XjNaJIHS6MFmfj8hl+Xp+wGFYsWmonGUna4VvRX3ofI/Od61/pu3MlIBT3lAZD"
            + "AQlzJCUMeMpMSRS+UBJl";

    static final String NO_SEQ = "GPIPKG1:AQF7InR5cGUiOiJrbm93bGVkZ2UiLCJpZCI6IlBLRy1LIiwiY3JlYXRlZCI6IjIwMjYtMTItMTUiLCJpdGVtcyI6W119Hr0OnZ8yNf"
            + "ujd178wKEc/yhEYiirTxfASO+KNXqS53XbjQZJtI773CBzDLdwccxYCtJZK2VDwLSYL2cSp32OZ2zx2X+d5fzZP0algPVH+aytiMxznIwfIzfu"
            + "tAUpEKQZrsinEfK5w8PxLsuHegkhH0YS4dcVx3wFxg1YD0TLgFv1/j/jPo/FcA6/YKpMUQjpqFvEId24Q7+QQXkxmOKiss3ItzUsYOxRP3QMB9"
            + "AyqTVuD036t/R4J7SxUxH59D6EEqTDxW/pAqdBImnBoZNtyfUPB6zS5TTmQU8eZrkKaOOPN218L9P7CZeu0axJ1pFS9NUFXr9g7J8QF2EaX5cL"
            + "ag==";

    static final String BAD_JSON = "GPIPKG1:AQF7bm90IGpzb25r2A1Rnta0cwJ2vrSzdRY6jxIuJwLUhMQygv0cygkAgF6uweXc6k2B3zmq2W6gCB7X9pLbnQOkao9ChtIeGnmmfK"
            + "pNd6S98nYAeD7szXQQX9Zmc2p7Xbt81bfJqT+ezFq0pelTi0Rk+/uSWae+I2o4C7aJvwKWZ1/XTxZ7P7cJ3ojQaxH3CUHBmmdGdjQtVe7+Ed69"
            + "WHWiwQGgAOMOoVYeVLWWcLD324k5CMGiWqA+8CeUZe2G2AUknPNAVMofeEBqA+5WFupNQETRTBjiIKrYwWUQHAU2q3VUzaKJrHDBC/MxX8ZUt+"
            + "H0FxC+NonYp5Y4fJuUwjGtuj46s63LnqC3";

    private static void refused(String text, String expected) {
        try {
            UpdatePackage.parse(text);
            fail("should refuse: " + expected);
        } catch (LicenseCodec.LicenseException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(expected));
        }
    }

    @Test public void resistancePackageIsAccepted() throws Exception {
        UpdatePackage p = UpdatePackage.parse(RES_CN);
        assertEquals(UpdatePackage.RESISTANCE, p.type);
        assertEquals("PKG-RES-CN-TEST", p.id);
        assertEquals(1, p.seq);
        assertEquals(1, p.keyId);
        assertEquals("CN", p.country);
        JSONObject o = p.items.getJSONObject(0);
        assertEquals("AMARE", o.getString("pest_code"));
        assertEquals("HRAC", o.getString("moa_system"));
        assertEquals("CN", o.getString("country"));
        assertEquals(2010, o.getInt("first_year"));
        assertEquals("Test fixture source", o.getString("source"));
    }

    @Test public void resistanceScopeIsPerCountryOnlyWhenNamed() throws Exception {
        assertEquals("resistance:CN", UpdatePackage.parse(RES_CN).scope());
        UpdatePackage all = UpdatePackage.parse(RES_ALL);
        assertEquals("", all.country);
        assertEquals("resistance", all.scope());
    }

    @Test public void registrationPackageKeepsPollinatorFields() throws Exception {
        UpdatePackage p = UpdatePackage.parse(REG_CN);
        assertEquals(UpdatePackage.REGISTRATIONS, p.type);
        assertEquals("CN", p.country);
        assertEquals("registrations:CN", p.scope());
        JSONObject o = p.items.getJSONObject(0);
        assertEquals("PD-TEST-1", o.getString("registration_no"));
        assertEquals("high", o.getString("pollinator_risk"));
        assertEquals("Fixture label", o.getString("pollinator_source"));
    }

    @Test public void revocationPackage() throws Exception {
        UpdatePackage p = UpdatePackage.parse(REV);
        assertEquals("revocations", p.scope());
        assertEquals("GPI-TEST-1", p.items.getJSONObject(0).getString("license_id"));
    }

    @Test public void summaryNamesTheContent() throws Exception {
        assertTrue(UpdatePackage.parse(RES_CN).summary().startsWith("1 documented resistance cases · package PKG-RES-CN-TEST · sequence 1"));
        assertTrue(UpdatePackage.parse(REG_CN).summary().startsWith("1 registered products for CN"));
        assertTrue(UpdatePackage.parse(REV).summary().startsWith("1 license revocations"));
    }

    @Test public void refusesBadPackages() {
        refused(null, "Empty file");
        refused("hello", "Not a GPI update package");
        refused(UNKNOWN_TYPE, "Unknown package type \"weather\"");
        refused(REG_NO_COUNTRY, "must name its country");
        refused(NO_SEQ, "manifest is incomplete");
        refused(BAD_JSON, "not valid JSON");
    }

    @Test public void refusesTamperedPackage() {
        String body = RES_CN.substring(UpdatePackage.PREFIX.length());
        char[] c = body.toCharArray();
        int i = 40;                                            // inside the manifest, before the signature
        c[i] = c[i] == 'A' ? 'B' : 'A';
        try {
            UpdatePackage.parse(UpdatePackage.PREFIX + new String(c));
            fail("tampered package accepted");
        } catch (LicenseCodec.LicenseException expected) {
            // signature check fails
        }
    }

    @Test public void epochDay() {
        assertEquals(0, UpdatePackage.epochDay("1970-01-01"));
        assertEquals(20437, UpdatePackage.epochDay("2025-12-15"));
        assertEquals(0, UpdatePackage.epochDay("not a day"));
    }
}
