package android.util;

/**
 * Stand-in for android.util.Base64 in JVM unit tests only (src/test is never packaged into the app).
 * The Android class is a stub on the JVM; this one has the same methods, backed by java.util.Base64,
 * so code that decodes licences can be tested as it runs on a phone.
 */
public final class Base64 {
    private Base64() {}

    public static final int DEFAULT = 0, NO_PADDING = 1, NO_WRAP = 2, CRLF = 4, URL_SAFE = 8, NO_CLOSE = 16;

    public static byte[] decode(String str, int flags) {
        return (flags & URL_SAFE) != 0 ? java.util.Base64.getUrlDecoder().decode(str.trim())
                : java.util.Base64.getMimeDecoder().decode(str);
    }

    public static byte[] decode(byte[] input, int flags) {
        return decode(new String(input, java.nio.charset.StandardCharsets.US_ASCII), flags);
    }

    public static String encodeToString(byte[] input, int flags) {
        java.util.Base64.Encoder e = (flags & URL_SAFE) != 0 ? java.util.Base64.getUrlEncoder() : java.util.Base64.getEncoder();
        if ((flags & NO_PADDING) != 0) e = e.withoutPadding();
        return e.encodeToString(input);
    }
}
