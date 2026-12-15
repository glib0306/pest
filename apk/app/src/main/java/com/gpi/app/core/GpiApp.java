package com.gpi.app.core;

import android.app.Application;

public class GpiApp extends Application {
    private static GpiApp inst;

    public static GpiApp get() { return inst; }

    @Override
    public void onCreate() {
        super.onCreate();
        inst = this;
        Prefs.touchClock(this);
        Paths.ensureAll(this);
        // The database is opened by SplashActivity on a background thread (first run merges reference data).
    }
}
