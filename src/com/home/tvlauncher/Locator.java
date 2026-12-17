package com.home.tvlauncher;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.CancellationSignal;
import android.os.Handler;
import android.os.Looper;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Approximate (Wi-Fi based) location from the box's own location services. */
final class Locator {
    private Locator() {}

    static boolean allowed(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /** Calls back on the main thread with a location, or null if none could be found within ~15 s. */
    @SuppressWarnings("MissingPermission")
    static void get(Context c, Consumer<Location> cb) {
        Handler main = new Handler(Looper.getMainLooper());
        LocationManager lm = c.getSystemService(LocationManager.class);
        if (lm == null || !allowed(c) || !lm.isLocationEnabled()) {
            main.post(() -> cb.accept(null));
            return;
        }
        Location best = null;
        for (String p : new String[]{LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER}) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (Exception e) { Oops.once("last known location (" + p + ")", e); }
        }
        final Location last = best;
        final int sdk = Build.VERSION.SDK_INT;
        String provider;
        try {
            // hasProvider and the fused provider exist from Android 12 (API 31); older boxes list their providers
            boolean fused = sdk >= 31 && lm.hasProvider(LocationManager.FUSED_PROVIDER);
            boolean network = sdk >= 31 ? lm.hasProvider(LocationManager.NETWORK_PROVIDER)
                    : lm.getAllProviders().contains(LocationManager.NETWORK_PROVIDER);
            provider = provider(sdk, fused, network);
        } catch (Exception e) {
            provider = null;
        }
        if (provider == null) {
            main.post(() -> cb.accept(last));
            return;
        }
        final boolean[] done = {false};
        final CancellationSignal cancel = new CancellationSignal();
        final LocationListener[] older = {null};
        main.postDelayed(() -> {
            if (done[0]) return;
            done[0] = true;
            cancel.cancel();
            if (older[0] != null) try { lm.removeUpdates(older[0]); } catch (Exception ignored) { }
            cb.accept(last);
        }, 15000);
        try {
            if (sdk >= 30) {
                lm.getCurrentLocation(provider, cancel, c.getMainExecutor(), loc -> {
                    if (done[0]) return;
                    done[0] = true;
                    cb.accept(loc != null ? loc : last);
                });
            } else {
                older[0] = singleUpdate(lm, provider, loc -> {
                    if (done[0]) return;
                    done[0] = true;
                    cb.accept(loc != null ? loc : last);
                });
            }
        } catch (Exception e) {
            if (!done[0]) { done[0] = true; main.post(() -> cb.accept(last)); }
        }
    }

    /** The provider to ask for a fresh location, or null: fused from Android 12 (API 31) when the box has it,
     *  else network when the box has it. */
    static String provider(int sdk, boolean hasFused, boolean hasNetwork) {
        if (sdk >= 31 && hasFused) return LocationManager.FUSED_PROVIDER;
        return hasNetwork ? LocationManager.NETWORK_PROVIDER : null;
    }

    /** Android 9 and 10: one location update the old way. All four listener methods are implemented because
     *  they have no default before Android 11. */
    @SuppressWarnings({"MissingPermission", "deprecation"})
    private static LocationListener singleUpdate(LocationManager lm, String provider, Consumer<Location> cb) {
        LocationListener l = new LocationListener() {
            @Override public void onLocationChanged(Location loc) {
                try { lm.removeUpdates(this); } catch (Exception ignored) { }
                cb.accept(loc);
            }
            @Override public void onStatusChanged(String p, int status, Bundle extras) { }
            @Override public void onProviderEnabled(String p) { }
            @Override public void onProviderDisabled(String p) { }
        };
        lm.requestSingleUpdate(provider, l, Looper.getMainLooper());
        return l;
    }

    /** Town name for a location, looked up by the box's own geocoder. Call off the main thread. */
    @SuppressWarnings("deprecation")
    static String placeName(Context c, Location l) {
        try {
            if (!Geocoder.isPresent()) return null;
            List<Address> a = new Geocoder(c, Locale.getDefault()).getFromLocation(l.getLatitude(), l.getLongitude(), 1);
            if (a == null || a.isEmpty()) return null;
            Address ad = a.get(0);
            String n = ad.getLocality();
            if (n == null) n = ad.getSubAdminArea();
            if (n == null) n = ad.getAdminArea();
            return n == null ? null : shorten(n);
        } catch (Exception e) {
            return null;
        }
    }

    /** "City of Springfield Metropolitan Municipality" -> "Springfield". */
    static String shorten(String n) {
        String s = n.trim()
                .replaceFirst("(?i)^(city|municipality|town|county) of ", "")
                .replaceFirst("(?i)\\s+(metropolitan|local|district)?\\s*(municipality|county|district|region)$", "")
                .trim();
        return s.isEmpty() ? n : s;
    }
}
