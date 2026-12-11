package com.gpi.app.core;

import java.nio.charset.Charset;

/** CRC-16/CCITT-FALSE (poly 0x1021, init 0xFFFF). Used on Bluetooth JSON lines (DEC-11). */
public final class Crc16 {
    private Crc16() {}

    public static int of(byte[] data) {
        int crc = 0xFFFF;
        for (byte b : data) {
            crc ^= (b & 0xFF) << 8;
            for (int i = 0; i < 8; i++) crc = (crc & 0x8000) != 0 ? ((crc << 1) ^ 0x1021) & 0xFFFF : (crc << 1) & 0xFFFF;
        }
        return crc;
    }

    private static final Charset ASCII = Charset.forName("US-ASCII");
    private static final char[] HEX = "0123456789ABCDEF".toCharArray();

    /** Four upper-case hex digits (called for every Bluetooth line, so no String.format). */
    public static String hex(String s) {
        int c = of(s.getBytes(ASCII));
        return new String(new char[]{HEX[(c >> 12) & 15], HEX[(c >> 8) & 15], HEX[(c >> 4) & 15], HEX[c & 15]});
    }
}
