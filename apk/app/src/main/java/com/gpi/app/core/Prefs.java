package com.gpi.app.core;

import android.content.Context;
import android.content.SharedPreferences;

/** Local settings plus the clock-rollback guard (DEC-27). */
public final class Prefs {
    private Prefs() {}
    private static final long DAY = 86400000L;

    public static SharedPreferences sp(Context c) { return c.getSharedPreferences("gpi", Context.MODE_PRIVATE); }

    public static String get(Context c, String k, String def) { return sp(c).getString(k, def); }
    public static void put(Context c, String k, String v) { sp(c).edit().putString(k, v).apply(); }

    public static float getF(Context c, String k, float def) {
        try { return Float.parseFloat(get(c, k, String.valueOf(def))); } catch (Exception e) { return def; }
    }

    public static String user(Context c) { return get(c, "user_name", "Local user"); }
    public static String role(Context c) { return get(c, "user_role", "Admin"); }
    public static String country(Context c) { return get(c, "country", ""); }

    /** Records the newest time ever seen on this device. */
    public static long now(Context c) {
        long t = System.currentTimeMillis();
        SharedPreferences p = sp(c);
        if (t > p.getLong("max_seen", 0)) p.edit().putLong("max_seen", t).apply();
        return t;
    }

    public static void touchClock(Context c) { now(c); }

    /** True when the device clock is more than 24 h behind the newest time seen before. */
    public static boolean clockTampered(Context c) {
        return System.currentTimeMillis() < sp(c).getLong("max_seen", 0) - DAY;
    }

    public static long maxSeen(Context c) { return sp(c).getLong("max_seen", 0); }

    public static long todayEpochDay(Context c) { return now(c) / DAY; }
}
