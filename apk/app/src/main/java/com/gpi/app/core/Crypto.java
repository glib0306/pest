package com.gpi.app.core;

import java.io.File;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.Arrays;

import javax.crypto.Cipher;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;

/** Password-protected backups (DEC-16): PBKDF2 key + AES-256-GCM. File = "GPIBK1" | salt(16) | iv(12) | ciphertext. */
public final class Crypto {
    private Crypto() {}

    private static final byte[] MAGIC = {'G', 'P', 'I', 'B', 'K', '1'};
    private static final int ITER = 20000;

    private static SecretKeySpec key(char[] pw, byte[] salt) throws Exception {
        SecretKeyFactory f = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1");
        byte[] k = f.generateSecret(new PBEKeySpec(pw, salt, ITER, 256)).getEncoded();
        return new SecretKeySpec(k, "AES");
    }

    public static void encrypt(File in, File out, char[] pw) throws Exception {
        byte[] salt = new byte[16], iv = new byte[12];
        SecureRandom r = new SecureRandom();
        r.nextBytes(salt);
        r.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key(pw, salt), new GCMParameterSpec(128, iv));
        byte[] ct = c.doFinal(IO.readAll(in));
        byte[] all = new byte[MAGIC.length + 16 + 12 + ct.length];
        System.arraycopy(MAGIC, 0, all, 0, MAGIC.length);
        System.arraycopy(salt, 0, all, MAGIC.length, 16);
        System.arraycopy(iv, 0, all, MAGIC.length + 16, 12);
        System.arraycopy(ct, 0, all, MAGIC.length + 28, ct.length);
        IO.write(out, all);
    }

    public static byte[] decrypt(File in, char[] pw) throws Exception {
        byte[] all = IO.readAll(in);
        if (all.length < 40 || !Arrays.equals(Arrays.copyOfRange(all, 0, MAGIC.length), MAGIC))
            throw new IOException("Not a GPI backup file");
        byte[] salt = Arrays.copyOfRange(all, MAGIC.length, MAGIC.length + 16);
        byte[] iv = Arrays.copyOfRange(all, MAGIC.length + 16, MAGIC.length + 28);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key(pw, salt), new GCMParameterSpec(128, iv));
        try {
            return c.doFinal(all, MAGIC.length + 28, all.length - MAGIC.length - 28);
        } catch (javax.crypto.AEADBadTagException e) {
            throw new IOException("Wrong password or damaged backup file");
        }
    }

    /** PBKDF2 hash for local PINs (DEC-15). Returns "saltHex:hashHex". */
    public static String hashPin(String pin) {
        try {
            byte[] salt = new byte[16];
            new SecureRandom().nextBytes(salt);
            return IO.hex(salt) + ":" + IO.hex(key(pin.toCharArray(), salt).getEncoded());
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    public static boolean checkPin(String pin, String stored) {
        try {
            String[] p = stored.split(":");
            byte[] salt = unhex(p[0]);
            return IO.hex(key(pin.toCharArray(), salt).getEncoded()).equals(p[1]);
        } catch (Exception e) { return false; }
    }

    static byte[] unhex(String s) {
        byte[] b = new byte[s.length() / 2];
        for (int i = 0; i < b.length; i++) b[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return b;
    }
}
