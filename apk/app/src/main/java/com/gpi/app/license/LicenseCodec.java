package com.gpi.app.license;

import android.util.Base64;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.util.Arrays;

/**
 * Offline QR license format (DEC-25, DEC-26). Verification only: the APK holds public keys,
 * the private keys stay in GPI QR License Studio.
 *
 *   License QR:     "GPI1:"  + Base64( payload | RSA-2048 SHA256withRSA signature (256 bytes) )
 *   Activation req: "GPI1A:" + licenseId + ":" + deviceHash        (shown by the phone, unsigned)
 *   Activation:     "GPI1R:" + Base64( payload | signature )        (issued by the Studio)
 *
 * License payload (DataOutputStream): byte ver=1, byte keyId, UTF licenseId, byte type, UTF owner,
 * byte category, UTF crop, short n, int[n] varietyCatalogIds, int modules, UTF jurisdiction,
 * int issueEpochDay, int expiryEpochDay, short deviceLimit.
 * Payload version 2 (machine-bound license from GPI QR License Generator) appends UTF machineId: the 32-hex
 * device hash of the one phone the license is for. Such a license is activated on import and works only there.
 * The modules int carries module bits 0-5 and part bits 8-10 (pest, disease, weed). A license with
 * no part bit covers all three parts.
 * Activation payload: byte ver=1, byte keyId, UTF licenseId, UTF deviceHash, int activatedEpochDay.
 */
public final class LicenseCodec {
    private LicenseCodec() {}

    public static final String PREFIX = "GPI1:", ACT_REQ = "GPI1A:", ACT_RESP = "GPI1R:", MACHINE = "GPI1M:";
    static final int MAX_LICENSE_VERSION = 2;
    static final int SIG_LEN = 256;

    /** DEC-31: current key (1) and next key (2). Development keys: replace before production. */
    private static final String[] KEYS = {
        null,
        "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA2nfbm4jcSL/a99ntsAZA/89KvCdKQwAiaePrP7m59u0nLLQk0AbZOtWgWBzyS1UwAQ+Y8tBy+QuyR9Qv9GFUNdKDO75KD54oMSkTPZlKDpkLI7TvfElbHSZX2Tt/xVSr6wf8itkoeCqp8LmbikTZzc2YGrGfCnMXaADZvSrS8d7lONn4NfZECKxPNZDQw12nrLO9bSon+rhTwHRyfADhHGQHar1wl3uQoOvHlPJEkWCcidaN/mkAyRLduzlCcrXIYF602tZrUg5bdP+UIlk/R8P2ANMOSKn5McQbOdk1mfJJeNhmeK51cEPzCkJ6xZZXIXWlM65SHIwub+BxukfWfwIDAQAB",
        "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAw4yBodKSHqDY0KYqsi0VtFNjBt4pHv7dvre5zSOFlOAagPtbYqjhAi02A7zgHDuAL40K2Hav+x+eAVwkhh2Xfqe/nmy5KzyXFGd62p3omOBn5/Bq+HYHjweuA26k8Rz4vuvHPqxTRG0OwWn8VrPVQSQhJPwkGTdpsNxCLQkKIFm/JAevTZcICF7iSPpM2pKSnPdaPChRARxOj9Q3QFRkhrfGkurPtMSkUaTDWIfwXlkKdgH+oL95rz3zdyDDKxVGyFdJ2cNyHxwdkcG76lTm9IZof5AxMrTSAM53+kRj59HW0fQ/J5Rz6TnBZFglXhGTQX37GaIh6GPtiDLyqhFBTQIDAQAB"
    };

    /** Category byte. New categories are appended so that older licenses keep their meaning; 4 = all. */
    public static final String[] CATEGORIES = {"Field crops", "Vegetables", "Fruits", "Sericulture", "All categories", "Trees", "Flowers"};
    public static final String[] CATEGORY_CODES = {"crop", "vegetable", "fruit", "sericulture", "*", "tree", "flower"};
    public static final int CATEGORY_ALL = 4;

    public static class LicenseException extends Exception {
        public LicenseException(String m) { super(m); }
    }

    public static class License {
        public int keyId, type, category, modules, issueDay, expiryDay, deviceLimit;
        public String id, owner, crop, jurisdiction, raw;
        /** Machine ID the license is bound to (payload v2), or "" for an unbound license. */
        public String machineId = "";
        public int[] varieties;

        public boolean machineBound() { return machineId != null && machineId.length() > 0; }
    }

    public static class Activation {
        public int keyId, activatedDay;
        public String licenseId, deviceHash, raw;
    }

    public static int[] keyIds() { return new int[]{1, 2}; }

    static PublicKey key(int id) throws LicenseException {
        if (id <= 0 || id >= KEYS.length || KEYS[id] == null) throw new LicenseException("Signed with an unknown key (key " + id + "). Update the app.");
        try {
            byte[] der = Base64.decode(KEYS[id], Base64.DEFAULT);
            return KeyFactory.getInstance("RSA").generatePublic(new X509EncodedKeySpec(der));
        } catch (Exception e) {
            throw new LicenseException("Public key error: " + e.getMessage());
        }
    }

    private static byte[][] splitAndVerify(String body) throws LicenseException { return splitAndVerify(body, 1); }

    /** Payload of a signed record (version byte, key id, data) after its signature has been checked; used by UpdatePackage. */
    static byte[] verifiedPayload(String body, int maxVersion) throws LicenseException { return splitAndVerify(body, maxVersion)[0]; }

    private static byte[][] splitAndVerify(String body, int maxVersion) throws LicenseException {
        byte[] all;
        try { all = Base64.decode(body.trim(), Base64.DEFAULT); } catch (IllegalArgumentException e) { throw new LicenseException("Not valid Base64 data."); }
        if (all.length <= SIG_LEN + 2) throw new LicenseException("Data too short to be a signed GPI record.");
        byte[] payload = Arrays.copyOfRange(all, 0, all.length - SIG_LEN);
        byte[] sig = Arrays.copyOfRange(all, all.length - SIG_LEN, all.length);
        if (payload[0] < 1 || payload[0] > maxVersion) throw new LicenseException("Unsupported format version " + payload[0] + ". Update the app.");
        int keyId = payload[1] & 0xFF;
        try {
            Signature s = Signature.getInstance("SHA256withRSA");
            s.initVerify(key(keyId));
            s.update(payload);
            if (!s.verify(sig)) throw new LicenseException("Signature check failed: the record was modified or not issued by GPI License Studio.");
        } catch (LicenseException e) {
            throw e;
        } catch (Exception e) {
            throw new LicenseException("Signature check failed: " + e.getMessage());
        }
        return new byte[][]{payload};
    }

    public static License parseLicense(String text) throws LicenseException {
        if (text == null) throw new LicenseException("Empty");
        text = text.trim();
        if (!text.startsWith(PREFIX)) throw new LicenseException("This is not a GPI license (expected prefix GPI1:).");
        byte[] payload = splitAndVerify(text.substring(PREFIX.length()), MAX_LICENSE_VERSION)[0];
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
            License l = new License();
            int version = in.readByte();
            l.keyId = in.readUnsignedByte();
            l.id = in.readUTF();
            l.type = in.readUnsignedByte();   // license type: kept in the format, no longer issued or shown
            l.owner = in.readUTF();
            l.category = in.readUnsignedByte();
            l.crop = in.readUTF();
            int n = in.readUnsignedShort();
            l.varieties = new int[n];
            for (int i = 0; i < n; i++) l.varieties[i] = in.readInt();
            l.modules = in.readInt();
            l.jurisdiction = in.readUTF();
            l.issueDay = in.readInt();
            l.expiryDay = in.readInt();
            l.deviceLimit = in.readUnsignedShort();
            if (version >= 2) l.machineId = normalizeMachineId(in.readUTF());
            l.raw = text;
            return l;
        } catch (Exception e) {
            throw new LicenseException("License data is malformed.");
        }
    }

    public static Activation parseActivation(String text) throws LicenseException {
        if (text == null || !text.trim().startsWith(ACT_RESP)) throw new LicenseException("This is not a GPI activation code (expected prefix GPI1R:).");
        text = text.trim();
        byte[] payload = splitAndVerify(text.substring(ACT_RESP.length()))[0];
        try {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
            Activation a = new Activation();
            in.readByte();
            a.keyId = in.readUnsignedByte();
            a.licenseId = in.readUTF();
            a.deviceHash = in.readUTF();
            a.activatedDay = in.readInt();
            a.raw = text;
            return a;
        } catch (Exception e) {
            throw new LicenseException("Activation data is malformed.");
        }
    }

    /** Upper-case hex without prefix, spaces or dashes ("GPI1M:1a2b-…" -> "1A2B…"). */
    public static String normalizeMachineId(String s) {
        if (s == null) return "";
        s = s.trim();
        if (s.toUpperCase(java.util.Locale.US).startsWith(MACHINE)) s = s.substring(MACHINE.length());
        StringBuilder b = new StringBuilder();
        for (char ch : s.toCharArray()) if (Character.digit(ch, 16) >= 0) b.append(Character.toUpperCase(ch));
        return b.toString();
    }

    /** Machine ID for people: 8 groups of 4 ("1A2B-3C4D-…"). */
    public static String groupMachineId(String id) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < id.length(); i += 4) {
            if (i > 0) b.append('-');
            b.append(id, i, Math.min(id.length(), i + 4));
        }
        return b.toString();
    }

    public static String categoryName(int c) { return c >= 0 && c < CATEGORIES.length ? CATEGORIES[c] : "Category " + c; }
}
