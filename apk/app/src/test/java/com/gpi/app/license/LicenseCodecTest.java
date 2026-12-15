package com.gpi.app.license;

import org.junit.Test;

import java.time.LocalDate;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * Offline QR licences (DEC-25, DEC-26). The fixtures were issued by the GPI License Generator CLI with development
 * key 1 for a made-up machine ID, so they check the real signature path end to end. They work only with the
 * development public key; when production keys replace it (GPI-DOC-10 NC-01), issue new fixtures the same way:
 *
 *   node cli.js --machine 0123456789ABCDEF0123456789ABCDEF --owner "Unit test" --crop rice --category 0
 *               --varieties 1001,1002 --parts pd --modules 31 --from 2026-01-01 --until 2027-12-31 --id GPI-UNIT-1
 *   node cli.js --activate "GPI1A:GPI-UNIT-1:0123456789ABCDEF0123456789ABCDEF"
 */
public class LicenseCodecTest {
    static final String MACHINE = "0123456789ABCDEF0123456789ABCDEF";

    static final String LICENSE = "GPI1:AgEACkdQSS1VTklULTEAAAlVbml0IHRlc3QAAARyaWNlAAIAAAPpAAAD6gAAAx8AAAAAT+YAAFK/AAEAIDAxMjM0NTY3ODlBQkNERUYwMTIzNDU2Nzg5QUJDREVGDG8NRyrpqOc09W9ZUry/6sMxsGi1gt4/GeoKCnZz1gkNB+NqVna2JMqU+EThzasH+hQll3Hs8t6UaKk8ElHVcU0hDDh9j0YUUtabd8CLKe08JwCA9eDxOg0g8WBbaUkIQz4aEz9l6FpvP150sYlISJTy7P2P44WES3H5d9k6SxDIZSm7FQikdciq3uepDaxp+5Nl1+2h5qZguqCDJpbzqEtSlwz6ECBsneg4kxZcJPj9Fxe3o9ktcdxPd8gThqvz0YHOniNI7CqptN+rUYNn7A98y+0xsW+lGcELHqlX34/JQZLvsJQxcIQfPK2aoHmnCQ/FTFxuK7tIkfQ1Ob2VAQ==";

    static final String ACTIVATION = "GPI1R:AQEACkdQSS1VTklULTEAIDAxMjM0NTY3ODlBQkNERUYwMTIzNDU2Nzg5QUJDREVGAABRQq1DM6iWbCMAJtarEMoaBeBIyrZ/go6/z9aEyZNT5W59/qkhS7SCR6XuL2GkItzlqQ8RoWXEw9BGSk9S5HBu/qEZxUDI7kWfebHtc2+7v/1MltjwsCRk+tMVGIfnsCW5dAI5C8cthEDn7rO61ncuNdzyrFcilqnF2pW1+ku2uwANGG6Ld9jFbfnv1y0iF8ZFlbH7UbOJb6HFrMgE3g9ND6AlKjdRPvHj9cDEHWvoVGha82WClVwzy4oSUg+AAMretGfAU4JcNKrmCZYda8VFBSIOzlRbCfieZHSPdjOw2LYgw072DyRASNdbKlhI94o2klm+CeKfmSDog6VYu/b62Hs=";

    @Test public void parsesASignedMachineBoundLicense() throws Exception {
        LicenseCodec.License l = LicenseCodec.parseLicense("  " + LICENSE + "\n");
        assertEquals(1, l.keyId);
        assertEquals("GPI-UNIT-1", l.id);
        assertEquals("Unit test", l.owner);
        assertEquals(0, l.category);
        assertEquals("rice", l.crop);
        assertArrayEquals(new int[]{1001, 1002}, l.varieties);
        assertEquals(31 | 0x100 | 0x200, l.modules);   // modules 0-4, parts pest and disease
        assertEquals("", l.jurisdiction);
        assertEquals(LocalDate.of(2026, 1, 1).toEpochDay(), l.issueDay);
        assertEquals(LocalDate.of(2027, 12, 31).toEpochDay(), l.expiryDay);
        assertEquals(MACHINE, l.machineId);
        assertTrue(l.machineBound());
        assertEquals(LICENSE, l.raw);
    }

    @Test public void parsesASignedActivation() throws Exception {
        LicenseCodec.Activation a = LicenseCodec.parseActivation(ACTIVATION);
        assertEquals(1, a.keyId);
        assertEquals("GPI-UNIT-1", a.licenseId);
        assertEquals(MACHINE, a.deviceHash);
        assertEquals(LocalDate.of(2026, 12, 15).toEpochDay(), a.activatedDay);
    }

    @Test public void aChangedLicenseIsRejected() {
        // byte 17 is the first letter of the owner: "Unit test" becomes "Rnit test", and the signature no longer matches
        String b64 = LICENSE.substring(LicenseCodec.PREFIX.length());
        byte[] all = java.util.Base64.getDecoder().decode(b64);
        all[17] ^= 0x07;
        expectRejected(LicenseCodec.PREFIX + java.util.Base64.getEncoder().encodeToString(all), "Signature check failed");
    }

    @Test public void aChangedSignatureIsRejected() {
        byte[] all = java.util.Base64.getDecoder().decode(LICENSE.substring(LicenseCodec.PREFIX.length()));
        all[all.length - 1] ^= 0x01;
        expectRejected(LicenseCodec.PREFIX + java.util.Base64.getEncoder().encodeToString(all), "Signature check failed");
    }

    @Test public void wrongPrefixShortDataAndNullAreRejected() {
        expectRejected(ACTIVATION, "not a GPI license");
        expectRejected("GPI1:AAAA", "too short");
        expectRejected(null, "Empty");
        try {
            LicenseCodec.parseActivation(LICENSE);
            fail("a licence is not an activation");
        } catch (LicenseCodec.LicenseException e) {
            assertTrue(e.getMessage(), e.getMessage().contains("not a GPI activation code"));
        }
    }

    @Test public void unknownKeyIsRejected() {
        byte[] all = java.util.Base64.getDecoder().decode(LICENSE.substring(LicenseCodec.PREFIX.length()));
        all[1] = 9;   // key id 9 does not exist
        expectRejected(LicenseCodec.PREFIX + java.util.Base64.getEncoder().encodeToString(all), "unknown key");
    }

    @Test public void newerFormatVersionAsksForAnUpdate() {
        byte[] all = java.util.Base64.getDecoder().decode(LICENSE.substring(LicenseCodec.PREFIX.length()));
        all[0] = 3;
        expectRejected(LicenseCodec.PREFIX + java.util.Base64.getEncoder().encodeToString(all), "Update the app");
    }

    @Test public void machineIdNormalisingAndGrouping() {
        assertEquals(MACHINE, LicenseCodec.normalizeMachineId("GPI1M:0123-4567-89ab-cdef-0123-4567-89AB-CDEF"));
        assertEquals(MACHINE, LicenseCodec.normalizeMachineId(" gpi1m:0123 4567 89ab cdef 0123 4567 89ab cdef "));
        assertEquals("", LicenseCodec.normalizeMachineId(null));
        assertEquals("0123-4567-89AB-CDEF-0123-4567-89AB-CDEF", LicenseCodec.groupMachineId(MACHINE));
        assertEquals("ABCD-EF", LicenseCodec.groupMachineId("ABCDEF"));
    }

    @Test public void categoryNames() {
        assertEquals("Field crops", LicenseCodec.categoryName(0));
        assertEquals("All categories", LicenseCodec.categoryName(LicenseCodec.CATEGORY_ALL));
        assertEquals("Category 99", LicenseCodec.categoryName(99));
        assertEquals(LicenseCodec.CATEGORIES.length, LicenseCodec.CATEGORY_CODES.length);
    }

    private static void expectRejected(String text, String messagePart) {
        try {
            LicenseCodec.parseLicense(text);
            fail("accepted: " + text);
        } catch (LicenseCodec.LicenseException e) {
            assertTrue(e.getMessage(), e.getMessage().contains(messagePart));
        }
    }
}
