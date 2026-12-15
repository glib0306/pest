package com.gpi.app.core;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

public class IOTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private Locale saved;

    @Before public void setUp() { saved = Locale.getDefault(); Locale.setDefault(Locale.US); }
    @After public void tearDown() { Locale.setDefault(saved); }

    @Test public void hex() {
        assertEquals("", IO.hex(new byte[0]));
        assertEquals("00017f80ff", IO.hex(new byte[]{0, 1, 0x7f, (byte) 0x80, (byte) 0xff}));
    }

    @Test public void sha256KnownVectors() throws Exception {
        assertEquals("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855", IO.sha256(new byte[0]));
        byte[] abc = "abc".getBytes(StandardCharsets.US_ASCII);
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", IO.sha256(abc));
        File f = tmp.newFile();
        IO.write(f, abc);
        assertEquals(IO.sha256(abc), IO.sha256(f));
    }

    @Test public void copyAndReadAll() throws Exception {
        byte[] data = new byte[200000];
        for (int i = 0; i < data.length; i++) data[i] = (byte) (i * 31);
        File a = tmp.newFile(), b = tmp.newFile();
        IO.copy(new ByteArrayInputStream(data), a);
        IO.copy(a, b);
        assertArrayEquals(data, IO.readAll(b));
    }

    @Test public void humanSize() {
        assertEquals("0 B", IO.humanSize(0));
        assertEquals("1023 B", IO.humanSize(1023));
        assertEquals("1.0 KB", IO.humanSize(1024));
        assertEquals("1.5 KB", IO.humanSize(1536));
        assertEquals("1.0 MB", IO.humanSize(1048576));
        assertEquals("12.3 MB", IO.humanSize(12900000));
    }
}
