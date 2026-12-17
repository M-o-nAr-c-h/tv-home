package com.home.tvlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.PackageManager;
import android.provider.Settings;

/**
 * Keeps the Home-button redirect switched on. Android (or an update) can clear the accessibility
 * setting; with WRITE_SECURE_SETTINGS (granted once over ADB) M-o-nAr-c-h puts it back when the TV starts
 * (and after an app update), not in between, so switching it off in Settings lasts until the next start.
 */
final class Lock {
    private Lock() {}

    static boolean canLock(Context c) {
        return c.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED;
    }

    /**
     * Turns Wireless debugging back on (the user asked for this so the PC can reach the box after a
     * restart). Only computers already approved on the box can connect.
     */
    static void ensureWirelessDebugging(Context c) {
        if (!canLock(c)) return;
        if (!wantsWirelessDebugging(c)) return; // opt-in only
        try {
            // Respect it if Developer options as a whole has been switched off.
            if (Settings.Global.getInt(c.getContentResolver(), Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) != 1) return;
            if (Settings.Global.getInt(c.getContentResolver(), "adb_wifi_enabled", 0) != 1) {
                Settings.Global.putInt(c.getContentResolver(), "adb_wifi_enabled", 1);
            }
        } catch (Exception e) { Oops.once("keeping Wireless debugging on", e); }
    }

    /** Set over ADB by setup.ps1 -KeepWirelessDebugging; other apps can't write global settings. */
    static final String KEEP_WIFI_ADB = "monarch_keep_wireless_debugging";
    /** Until when (ms since 1970, TV clock) setup asked for it: 7 days after it ran; running setup again renews it. */
    static final String KEEP_WIFI_ADB_UNTIL = "monarch_keep_wireless_debugging_until";
    static final long KEEP_WIFI_ADB_MS = 7L * 24 * 60 * 60 * 1000;

    /**
     * Until when Wireless debugging is still turned back on (pure, tested): the time setup recorded, or, for a
     * setup from before kit 1.2.8 that recorded none, 7 days after M-o-nAr-c-h first noticed the request.
     */
    static long keepUntil(long recorded, long firstSeen) {
        return recorded > 0 ? recorded : firstSeen + KEEP_WIFI_ADB_MS;
    }

    /** Whether to turn it back on now (pure, tested). A clock before {@link #CLOCK_SANE} isn't set yet (a box
     *  without a clock battery starts in the past until it gets the time from the internet): then not. */
    static boolean keepNow(boolean asked, long until, long now) { return asked && now >= CLOCK_SANE && now < until; }

    /** 1 Dec 2026: no TV running this version has a real clock before it. */
    static final long CLOCK_SANE = 1796083200000L;

    /**
     * The opt-in to turn Wireless debugging back on after restarts. On Android 11 and newer config.json sits
     * in storage only this app (and ADB) can reach, so its setting counts. On Android 9 and 10 any app with
     * storage access could edit config.json, so there only the global setting written over ADB counts.
     */
    static boolean wantsWirelessDebugging(Context c) {
        boolean global = Settings.Global.getInt(c.getContentResolver(), KEEP_WIFI_ADB, 0) == 1;
        Config cfg = global || android.os.Build.VERSION.SDK_INT < 30 ? null : Config.load(c);
        boolean asked = global || (cfg != null && cfg.keepWirelessDebugging);
        android.content.SharedPreferences st = c.getSharedPreferences("state", Context.MODE_PRIVATE);
        if (!asked) { st.edit().remove("wifi_adb_first_seen").apply(); return false; }
        long recorded = global ? Settings.Global.getLong(c.getContentResolver(), KEEP_WIFI_ADB_UNTIL, 0)
                : cfg.keepWirelessDebuggingUntil;
        long now = System.currentTimeMillis();
        long first = st.getLong("wifi_adb_first_seen", 0);
        if (first == 0) {
            if (now < CLOCK_SANE) return false; // the clock isn't set yet: decide at the next check
            first = now;
            st.edit().putLong("wifi_adb_first_seen", now).apply();
        }
        return keepNow(true, keepUntil(recorded, first), now);
    }

    /** True if this app's redirect service is in the accessibility list (full or short name). */
    static boolean listed(Context c) {
        String cur = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (cur == null) return false;
        ComponentName cn = new ComponentName(c, HomeRedirectService.class);
        String wrapped = ":" + cur + ":";
        return wrapped.contains(":" + cn.flattenToString() + ":") || wrapped.contains(":" + cn.flattenToShortString() + ":");
    }

    // Someone switched the redirect off in Settings > Accessibility while M-o-nAr-c-h was running.
    // Then it is left off (no putting it back every 15 minutes) until it is switched on again there.
    private static final String USER_OFF = "redirect_user_off";

    /**
     * Whether the Settings app is the screen in front, after one window-state event. A window of Settings' own
     * (TV Settings' main screen is "MainSettings", not "...Activity") starts it; after that any window of a Settings
     * package keeps it, as its pages and the "Stop service?" question are fragments and Android's own dialogs. A
     * window of Android's own classes from Settings doesn't start it: TV Settings sends one (a FrameLayout) as it
     * closes, after the next screen is already in front (1.3.6, seen on the TCL). Any other app's window ends it
     * (whatever its class: an app's screen need not be named "...Activity"), except toasts and popups, the system
     * UI (volume, panels) and the screensaver, which show over Settings without replacing it.
     */
    static boolean settingsFront(boolean was, String pkg, String cls, boolean settingsPackage) {
        if (settingsPackage) return was || (cls != null && !cls.isEmpty() && !cls.startsWith("android."));
        if (cls == null || cls.isEmpty() || pkg == null || pkg.isEmpty()) return was;
        if (cls.contains("Toast") || cls.contains("Popup")) return was;
        if ("android".equals(pkg) || "com.android.systemui".equals(pkg) || cls.contains("Dream")) return was;
        return false;
    }

    /** The apps that answer Android's Settings screens, or a package named like a settings app that came with the
     *  TV ({@code system}; a maker's own settings screens) or any such package if Android named no Settings app.
     *  So an app someone installed with "settings" in its name can't pass for the TV's Settings. */
    static boolean settingsPackage(String pkg, java.util.Set<String> answering, boolean system) {
        if (pkg == null || pkg.isEmpty()) return false;
        if (answering != null && answering.contains(pkg)) return true;
        boolean named = answering == null || answering.isEmpty();
        return (named || system) && pkg.contains("settings");
    }

    static boolean userTurnedOff(Context c) {
        return c.getSharedPreferences("state", Context.MODE_PRIVATE).getBoolean(USER_OFF, false);
    }

    static void setUserTurnedOff(Context c, boolean off) {
        c.getSharedPreferences("state", Context.MODE_PRIVATE).edit().putBoolean(USER_OFF, off).commit();
    }

    /**
     * Whether the redirect may be switched back on now (pure, tested): only when the TV (or this app, after an
     * update) has just started, never on a Home visit or the 15-minute check, and not if the person switched it off.
     * A switch-off lasts until the TV next starts ({@link #tvStarted} clears it).
     */
    static boolean mayTurnOn(boolean enabled, boolean atStart, boolean userOff, boolean canLock) {
        return !enabled && atStart && !userOff && canLock;
    }

    /** Set over ADB by restore.ps1 when it puts back a list without the helper: then it stays off, restarts too,
     *  until setup.ps1 switches it on again (which removes this). */
    static final String KEPT_OFF = "monarch_helper_kept_off";

    static boolean keptOff(Context c) {
        try { return Settings.Global.getInt(c.getContentResolver(), KEPT_OFF, 0) == 1; } catch (Exception e) { return false; }
    }

    /** The TV has started: a switch-off from before counts no longer. */
    static void tvStarted(Context c) { setUserTurnedOff(c, false); }

    /**
     * Returns true if the redirect is (now) enabled. {@code atStart}: called just after the TV or the app started,
     * the only times it is put back if Android (or the person) switched it off.
     */
    static boolean ensure(Context c, boolean atStart) {
        String me = new ComponentName(c, HomeRedirectService.class).flattenToString();
        String cur = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        boolean listed = listed(c);
        boolean on = Settings.Secure.getInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1;
        if (listed && on) return true;
        if (!mayTurnOn(false, atStart, userTurnedOff(c) || keptOff(c), canLock(c))) return false;
        try {
            if (!listed) {
                String next = (cur == null || cur.isEmpty() || "null".equals(cur)) ? me : cur + ":" + me;
                Settings.Secure.putString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next);
            }
            if (!on) Settings.Secure.putInt(c.getContentResolver(), Settings.Secure.ACCESSIBILITY_ENABLED, 1);
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
