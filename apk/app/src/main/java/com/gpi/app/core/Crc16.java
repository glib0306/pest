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

    public static String hex(String s) {
        return String.format("%04X", of(s.getBytes(Charset.forName("US-ASCII"))));
    }
}
