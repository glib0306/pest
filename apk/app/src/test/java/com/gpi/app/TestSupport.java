package com.gpi.app;

import com.gpi.app.core.I18n;
import com.gpi.app.core.Row;

/** Helpers shared by the JVM unit tests. */
public final class TestSupport {
    private TestSupport() {}

    /**
     * Fixes the interface language to English, so I18n.tr returns its text unchanged without a Context
     * (the language is normally read once from the phone's settings).
     */
    public static void english() {
        try {
            java.lang.reflect.Field f = I18n.class.getDeclaredField("current");
            f.setAccessible(true);
            f.set(null, I18n.EN);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("I18n.current not found: update TestSupport", e);
        }
    }

    /** A database row from column/value pairs. */
    public static Row row(String... kv) {
        Row r = new Row();
        for (int i = 0; i + 1 < kv.length; i += 2) r.put(kv[i], kv[i + 1]);
        return r;
    }
}
