package com.gpi.app.core;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/** Encrypted backups (AES-GCM, PBKDF2) and local PIN hashes (DEC-15). */
public class CryptoTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    private File plain(String text) throws IOException {
        File f = tmp.newFile();
        IO.write(f, text.getBytes(StandardCharsets.UTF_8));
        return f;
    }

    private static void decryptFails(File f, char[] pw, String expected) throws Exception {
        try {
            Crypto.decrypt(f, pw);
            fail("decrypt should fail: " + expected);
        } catch (IOException e) {
            assertEquals(expected, e.getMessage());
        }
    }

    @Test public void backupRoundTrip() throws Exception {
        File in = plain("GPI backup test — 中文 ✓"), out = tmp.newFile();
        Crypto.encrypt(in, out, "correct horse".toCharArray());
        byte[] enc = IO.readAll(out);
        assertEquals("GPIBK1", new String(enc, 0, 6, StandardCharsets.US_ASCII));
        assertEquals(IO.readAll(in).length + 6 + 16 + 12 + 16, enc.length);   // magic, salt, iv, GCM tag
        assertArrayEquals(IO.readAll(in), Crypto.decrypt(out, "correct horse".toCharArray()));
    }

    @Test public void sameInputEncryptsDifferently() throws Exception {
        File in = plain("same text"), a = tmp.newFile(), b = tmp.newFile();
        Crypto.encrypt(in, a, "pw".toCharArray());
        Crypto.encrypt(in, b, "pw".toCharArray());
        assertNotEquals(IO.hex(IO.readAll(a)), IO.hex(IO.readAll(b)));         // fresh salt and IV each time
    }

    @Test public void wrongPasswordOrDamageIsRefused() throws Exception {
        File in = plain("secret field notes"), out = tmp.newFile();
        Crypto.encrypt(in, out, "right".toCharArray());
        decryptFails(out, "wrong".toCharArray(), "Wrong password or damaged backup file");
        byte[] b = IO.readAll(out);
        b[b.length - 20] ^= 1;
        IO.write(out, b);
        decryptFails(out, "right".toCharArray(), "Wrong password or damaged backup file");
    }

    @Test public void otherFilesAreNotBackups() throws Exception {
        decryptFails(plain("PK\u0003\u0004 this is a zip file, not a backup at all......"), "x".toCharArray(), "Not a GPI backup file");
        decryptFails(plain("GPIBK1 short"), "x".toCharArray(), "Not a GPI backup file");
    }

    @Test public void pinHashIsSaltedAndChecks() {
        String a = Crypto.hashPin("1234"), b = Crypto.hashPin("1234");
        assertTrue(a.matches("[0-9a-f]{32}:[0-9a-f]{64}"));
        assertNotEquals(a, b);
        assertTrue(Crypto.checkPin("1234", a));
        assertTrue(Crypto.checkPin("1234", b));
        assertFalse(Crypto.checkPin("1235", a));
        assertFalse(Crypto.checkPin("", a));
    }

    @Test public void malformedStoredPinIsFalseNotACrash() {
        assertFalse(Crypto.checkPin("1234", ""));
        assertFalse(Crypto.checkPin("1234", "nocolon"));
        assertFalse(Crypto.checkPin("1234", "zz:00"));
    }

    @Test public void unhexReversesHex() {
        byte[] b = {0, 1, (byte) 0x7f, (byte) 0x80, (byte) 0xff};
        assertArrayEquals(b, Crypto.unhex(IO.hex(b)));
    }
}
