package com.gpi.app.core;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;

import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;

/** Offline GPS fix (satellite GPS needs no internet; the first fix can take a few minutes outdoors). */
public final class Geo {
    private Geo() {}

    public interface Callback { void done(Location loc, String error); }

    public static final int REQ = 4101;

    public static boolean hasPermission(Context c) {
        return ContextCompat.checkSelfPermission(c, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    public static void request(Activity a) {
        ActivityCompat.requestPermissions(a, new String[]{Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, REQ);
    }

    @SuppressLint("MissingPermission")
    public static void fix(Activity a, final Callback cb) {
        if (!hasPermission(a)) { request(a); cb.done(null, "Location permission needed. Allow it and try again."); return; }
        final LocationManager lm = (LocationManager) a.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null || !lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            cb.done(null, "GPS is switched off. Enable Location (GPS) in system settings.");
            return;
        }
        final Handler h = new Handler(Looper.getMainLooper());
        final boolean[] finished = {false};
        final LocationListener l = new LocationListener() {
            @Override public void onLocationChanged(Location loc) {
                if (finished[0]) return;
                finished[0] = true;
                lm.removeUpdates(this);
                cb.done(loc, null);
            }
            @Override public void onStatusChanged(String p, int s, Bundle e) {}
            @Override public void onProviderEnabled(String p) {}
            @Override public void onProviderDisabled(String p) {}
        };
        lm.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, l, Looper.getMainLooper());
        h.postDelayed(() -> {
            if (finished[0]) return;
            finished[0] = true;
            lm.removeUpdates(l);
            Location last = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER);
            if (last != null) cb.done(last, null);
            else cb.done(null, "No GPS fix within 90 s. Move to open sky and try again.");
        }, 90000);
    }
}
