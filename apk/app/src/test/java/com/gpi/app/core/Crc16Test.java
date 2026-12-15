package com.gpi.app.core;

import org.junit.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.Assert.assertEquals;

/** CRC-16/CCITT-FALSE on Bluetooth lines (DEC-11): must match the gateway firmware. */
public class Crc16Test {
    @Test public void standardCheckValue() {
        // the catalogued check value of CRC-16/CCITT-FALSE for the ASCII string "123456789"
        assertEquals(0x29B1, Crc16.of("123456789".getBytes(StandardCharsets.US_ASCII)));
        assertEquals("29B1", Crc16.hex("123456789"));
    }

    @Test public void emptyInputIsTheInitialValue() {
        assertEquals(0xFFFF, Crc16.of(new byte[0]));
        assertEquals("FFFF", Crc16.hex(""));
    }

    @Test public void hexIsFourUpperCaseDigitsWithLeadingZeros() {
        for (String s : new String[]{"A", "{\"t\":21.5}", "GPI", "0"}) {
            String h = Crc16.hex(s);
            assertEquals(4, h.length());
            assertEquals(h, h.toUpperCase(java.util.Locale.ROOT));
            assertEquals(Crc16.of(s.getBytes(StandardCharsets.US_ASCII)), Integer.parseInt(h, 16));
        }
    }

    @Test public void oneChangedCharacterChangesTheCrc() {
        assertEquals(false, Crc16.hex("{\"t\":21.5}").equals(Crc16.hex("{\"t\":21.6}")));
    }
}
