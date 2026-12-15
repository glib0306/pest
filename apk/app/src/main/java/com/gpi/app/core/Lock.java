package com.gpi.app.core;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;

/**
 * App lock with the admin PIN (DEC-67, GPI-DOC-12 §10 item 7).
 *
 * <p>The lock covers the screen: after the app has been away from the foreground for longer than the grace time,
 * the PIN is asked for before anything is shown again. It does not encrypt the database, and it cannot: GPI has no
 * key to encrypt it with that the phone's own screen lock does not already hold. Backups carry their own password.
 *
 * <p>The grace time exists because taking a photo or picking one from the gallery leaves the app: locking the
 * moment GPI loses the foreground would ask for the PIN in the middle of an identification.
 */
public final class Lock {
    private Lock() {}

    /** Preference keys. */
    public static final String ON = "app_lock", GRACE = "app_lock_grace";
    /** Grace times offered, in seconds; 0 locks as soon as the app leaves the foreground. */
    public static final int[] GRACE_CHOICES = {0, 30, 60, 300};

    /** Activities of this app that are currently started. */
    private static int started;
    /** When the last one stopped (0 while the app is in the foreground). */
    private static long awaySince;
    /** True once the PIN has been entered, until the app goes away for longer than the grace time. */
    private static boolean open;
    /** Set while the lock screen itself is showing, so it is never asked for twice. */
    private static boolean asking;

    public static boolean enabled(Context c) {
        return "1".equals(Prefs.get(c, ON, "")) && !Prefs.get(c, "admin_pin", "").isEmpty();
    }

    public static int graceSeconds(Context c) {
        try { return Integer.parseInt(Prefs.get(c, GRACE, "60")); } catch (Exception e) { return 60; }
    }

    /** Called by every screen as it starts: shows the lock screen when the PIN is due. */
    public static void onStart(Activity a) {
        started++;
        if (!enabled(a)) { open = true; return; }
        if (awaySince > 0 && System.currentTimeMillis() - awaySince > graceSeconds(a) * 1000L) open = false;
        awaySince = 0;
        if (!open && !asking && !(a instanceof com.gpi.app.LockActivity)) {
            asking = true;
            Intent i = new Intent(a, com.gpi.app.LockActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            a.startActivity(i);
        }
    }

    /** Called by every screen as it stops; the clock starts when the last one has gone. */
    public static void onStop(Activity a) {
        if (--started <= 0) { started = 0; awaySince = System.currentTimeMillis(); }
    }

    /** The PIN was entered. */
    public static void unlocked() { open = true; asking = false; }

    /** The lock screen closed without a PIN (the app is being left). */
    public static void cancelled() { asking = false; }

    /** Asks for the PIN again the next time a screen starts: used when the lock is switched on. */
    public static void relock() { open = false; awaySince = 0; }

    /** Treats the app as unlocked for now: used when the lock is switched off. */
    public static void release() { open = true; asking = false; }
}
