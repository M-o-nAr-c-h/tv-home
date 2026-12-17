package com.home.tvlauncher;

import android.accessibilityservice.AccessibilityService;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;

/**
 * Makes the Home button open M-o-nAr-c-h.
 *
 * 1. The Home key itself is caught (key filtering) and opens M-o-nAr-c-h directly, so the stock
 *    launcher never appears, however often or fast Home is pressed.
 * 2. Fallback: if the stock launcher still comes to the front some other way (start-up, Back
 *    out of an app, a key the filter didn't see), its window opening, or any movement on it,
 *    sends the TV straight back to M-o-nAr-c-h.
 *
 * The stock launcher is detected at runtime, stays installed and enabled, and comes back as soon
 * as this service is turned off. Only key codes and which app is in front are looked at; no
 * screen content is read.
 */
public class HomeRedirectService extends AccessibilityService {
    private static final long MIN_GAP_MS = 300;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable delayed = this::doRedirect;
    // Loop guard: more than 25 switches in 10 s means M-o-nAr-c-h itself is failing (e.g. crashing on
    // start); then step aside for 30 s so the box stays usable with its own home screen.
    private final long[] recent = new long[25];
    private int recentPos = 0;
    private long pausedUntil = 0;
    private long lastRedirect = 0;
    private String homePkg;
    /** When the stock home was last looked for while none was known (uptime ms, 0 = never). */
    private long homeLookAt = 0;
    private String homeCls;

    // On this TCL the volume keys never reach the key filter (the TV handles them first), so TV
    // Home's bar is shown whenever the music volume or mute changes, drawn on top of TCL's bar.
    private final android.content.BroadcastReceiver volumeWatch = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) {
            if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                settingsFront = false; // a switch-off after standby is not someone at the Settings screen
                handler.removeCallbacks(uncover); // a removal left over from a quick wake must not lift the new cover
                if (homeFront || stockHomeShowing) addCover();
                return;
            }
            if (Intent.ACTION_SCREEN_ON.equals(i.getAction())) {
                quietUntil = SystemClock.elapsedRealtime() + QUIET_MS;
                if (cover != null) { coverShownAt = SystemClock.elapsedRealtime(); handler.postDelayed(uncover, COVER_MAX_MS); }
                return;
            }
            int stream = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1);
            if (stream != android.media.AudioManager.STREAM_MUSIC) return;
            if (SystemClock.elapsedRealtime() < quietUntil && !levelMoved(i)) return; // the TV switching its sound back on
            showVolume();
        }
    };

    // When the TV is switched on (and at boot), TCL un-mutes the speakers itself. That arrives as a mute
    // change with the level unchanged and used to pop up M-o-nAr-c-h's volume bar with nobody pressing anything.
    // For a few seconds after the screen comes on, only a real change of level shows the bar.
    private static final long QUIET_MS = 5000;
    private long quietUntil = 0;

    /** True if this broadcast is a real change of level, or a mute (not the TV's own un-mute). */
    private static boolean levelMoved(Intent i) {
        if ("android.media.STREAM_MUTE_CHANGED_ACTION".equals(i.getAction()))
            return i.getBooleanExtra("android.media.EXTRA_STREAM_VOLUME_MUTED", false);
        int now = i.getIntExtra("android.media.EXTRA_VOLUME_STREAM_VALUE", -1);
        int was = i.getIntExtra("android.media.EXTRA_PREV_VOLUME_STREAM_VALUE", -1);
        return now >= 0 && was >= 0 && now != was;
    }

    private void showVolume() {
        try {
            if (!cfg().customVolume) return;
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            int s = android.media.AudioManager.STREAM_MUSIC;
            if (volume == null) volume = new VolumeOverlay(this);
            volume.show(am.getStreamVolume(s), am.getStreamMaxVolume(s), am.isStreamMute(s));
        } catch (Exception ex) {
            android.util.Log.w("TVHome", "volume bar: " + ex);
        }
    }

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        Lock.setUserTurnedOff(this, false); // switched (back) on: keep it on from now
        android.content.IntentFilter vf = new android.content.IntentFilter("android.media.VOLUME_CHANGED_ACTION");
        vf.addAction("android.media.STREAM_MUTE_CHANGED_ACTION");
        vf.addAction(Intent.ACTION_SCREEN_ON);
        vf.addAction(Intent.ACTION_SCREEN_OFF);
        registerReceiver(volumeWatch, vf);
        quietUntil = SystemClock.elapsedRealtime() + QUIET_MS; // also just after boot or a restart
        findStockHome();
        findSettings();
        PushFeed.start(this); // notes and to-dos pushed from anywhere, when switched on in Settings > Notes
        // Just after a restart the stock home screen is already showing: replace it once.
        // Same if M-o-nAr-c-h was on screen when it was closed (app update, crash).
        android.content.SharedPreferences st = getSharedPreferences("state", MODE_PRIVATE);
        boolean wasHome = st.getBoolean("home_visible", false);
        // Settings > Updates just replaced M-o-nAr-c-h: Android leaves its own home on screen afterwards
        long upd = st.getLong("self_update_at", 0);
        boolean updated = upd > 0 && Math.abs(System.currentTimeMillis() - upd) < 10 * 60 * 1000L;
        // (a reconnect while Android's confirm screen is still up is not the new version starting: leave it be)
        if (UpdateActivity.waiting()) return;
        if (upd > 0) st.edit().remove("self_update_at").apply();
        splashAtRestart();
        if (SystemClock.elapsedRealtime() < 5 * 60 * 1000L || wasHome || updated) doRedirect();
    }

    private final java.util.HashMap<String, Boolean> systemApps = new java.util.HashMap<>();

    /** Whether a package came with the TV (looked up once each; one this app can't see counts as not). */
    private boolean systemApp(String pkg) {
        if (pkg == null || pkg.isEmpty() || !pkg.contains("settings")) return false;
        Boolean known = systemApps.get(pkg);
        if (known != null) return known;
        boolean sys;
        try { sys = (getPackageManager().getApplicationInfo(pkg, 0).flags & android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0; }
        catch (Exception e) { sys = false; }
        systemApps.put(pkg, sys);
        return sys;
    }

    /** The apps that answer Android's Settings and Accessibility-settings screens on this TV. */
    private void findSettings() {
        settingsPkgs.clear();
        PackageManager pm = getPackageManager();
        for (String action : new String[]{android.provider.Settings.ACTION_SETTINGS,
                android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS}) {
            try {
                for (ResolveInfo r : pm.queryIntentActivities(new Intent(action), 0)) {
                    if (r.activityInfo != null) settingsPkgs.add(r.activityInfo.packageName);
                }
            } catch (RuntimeException e) { Oops.once("finding the settings apps", e); }
        }
        settingsPkgs.remove(getPackageName());
    }

    /** The launcher Android would open for Home, ignoring M-o-nAr-c-h itself, setup wizards and Settings. */
    private void findStockHome() {
        PackageManager pm = getPackageManager();
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        ActivityInfo pick = null;
        ResolveInfo def = pm.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY);
        if (def != null && usable(def.activityInfo)) pick = def.activityInfo;
        if (pick == null) {
            for (ResolveInfo r : pm.queryIntentActivities(home, 0)) {
                if (usable(r.activityInfo)) { pick = r.activityInfo; break; }
            }
        }
        if (pick != null) {
            homePkg = pick.packageName;
            homeCls = pick.name;
        }
    }

    private boolean usable(ActivityInfo ai) {
        if (ai == null) return false;
        String p = ai.packageName;
        return !p.equals(getPackageName()) && !"android".equals(p) && !p.contains("resolver")
                && !p.contains("setup") && !p.equals("com.android.tv.settings") && !p.equals("com.android.settings");
    }

    // ---- 1. The Home key ----
    @Override
    protected boolean onKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_VOLUME_UP || k == KeyEvent.KEYCODE_VOLUME_DOWN || k == KeyEvent.KEYCODE_VOLUME_MUTE)
            return volumeKey(e);
        if (k == KeyEvent.KEYCODE_TV_INPUT) return inputKey(e);
        // TCL's remote sends NOTIFICATION for its Settings (gear) button; others send SETTINGS
        if (k == KeyEvent.KEYCODE_SETTINGS || k == KeyEvent.KEYCODE_NOTIFICATION) return settingsKey(e);
        if (k != KeyEvent.KEYCODE_HOME) return false;
        if (SystemClock.uptimeMillis() < pausedUntil) return false; // guard active: let the system handle Home
        if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) {
            handler.removeCallbacks(delayed);
            doRedirect();
        }
        return true; // consume both down and up: the stock launcher is never asked to open
    }

    // ---- Volume keys: M-o-nAr-c-h's own volume bar ----
    // The volume is changed here without the TV's own bar (no FLAG_SHOW_UI), then M-o-nAr-c-h's bar is
    // shown. If anything goes wrong, or "custom_volume" is false in config.json, the key is left to
    // the TV as normal.
    private VolumeOverlay volume;
    private boolean volumeTaken;

    private boolean volumeKey(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return volumeTaken; // matching key-up
        if (e.getRepeatCount() == 0) volumeTaken = cfg().customVolume;
        if (!volumeTaken) return false;
        try {
            android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
            int s = android.media.AudioManager.STREAM_MUSIC;
            int k = e.getKeyCode();
            if (k == KeyEvent.KEYCODE_VOLUME_MUTE) {
                if (e.getRepeatCount() == 0) am.adjustStreamVolume(s, android.media.AudioManager.ADJUST_TOGGLE_MUTE, 0);
            } else {
                am.adjustStreamVolume(s, k == KeyEvent.KEYCODE_VOLUME_UP
                        ? android.media.AudioManager.ADJUST_RAISE : android.media.AudioManager.ADJUST_LOWER, 0);
            }
            if (volume == null) volume = new VolumeOverlay(this);
            volume.show(am.getStreamVolume(s), am.getStreamMaxVolume(s), am.isStreamMute(s));
            return true;
        } catch (Exception ex) {
            android.util.Log.w("TVHome", "volume: " + ex);
            volumeTaken = false;
            return false;
        }
    }

    // ---- Input key: M-o-nAr-c-h's own source picker ("custom_sources" false leaves it to the TV) ----
    private boolean inputTaken;

    private boolean inputKey(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) inputTaken = cfg().customSources;
            return inputTaken;
        }
        if (inputTaken && !e.isCanceled()) {
            try {
                startActivity(new Intent(this, SourcesActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ex) {
                android.util.Log.w("TVHome", "sources: " + ex);
            }
        }
        return inputTaken;
    }

    // ---- Settings key: M-o-nAr-c-h's quick panel at once, before Google's panel can show ----
    // With M-o-nAr-c-h's panel already up, the key is left to the system, which opens Google's own panel
    // (replaceGooglePanel then closes M-o-nAr-c-h's). If this key never reaches the filter, the window
    // swap in replaceGooglePanel still works, only with Google's panel showing for a moment.
    private boolean settingsTaken;

    private boolean settingsKey(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) {
                settingsTaken = cfg().customSettings && !QuickPanelActivity.isOpen;
                // pressed again on M-o-nAr-c-h's panel: Google's own panel opens, leave it alone
                if (QuickPanelActivity.isOpen) { passPanelUntil = SystemClock.uptimeMillis() + 1500; QuickPanelActivity.close(); }
            }
            return settingsTaken;
        }
        if (settingsTaken && !e.isCanceled()) {
            lastPanelSwap = SystemClock.uptimeMillis();
            try {
                startActivity(new Intent(this, QuickPanelActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ex) {
                android.util.Log.w("TVHome", "quick panel: " + ex);
            }
        }
        return settingsTaken;
    }

    // On this TCL the Input key never reaches the key filter: the TV's own system grabs it first and
    // opens its "Inputs" quick panel (com.tcl.suspension QuickPanelDialog). So when that panel opens,
    // close it with Back and show M-o-nAr-c-h's picker instead.
    private long lastSourcesSwap = 0;

    private void replaceTclInputs() {
        long now = SystemClock.uptimeMillis();
        if (now - lastSourcesSwap < 800) return;
        if (!cfg().customSources) return;
        lastSourcesSwap = now;
        performGlobalAction(GLOBAL_ACTION_BACK);
        handler.postDelayed(() -> {
            try {
                startActivity(new Intent(this, SourcesActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ex) {
                android.util.Log.w("TVHome", "sources: " + ex);
            }
        }, 120);
    }

    // The remote's Settings button opens Google TV's quick panel (launcherx "DashboardHandler"); it is
    // sent from SystemUI, so the key itself never reaches this service. Swap the panel for M-o-nAr-c-h's.
    private long lastPanelSwap = 0, passPanelUntil = 0;

    private void replaceGooglePanel() {
        long now = SystemClock.uptimeMillis();
        // Settings pressed again on M-o-nAr-c-h's panel: let Google's through (it sends several window
        // events while it opens, so leave it alone for a moment, not just for the first one)
        if (now < passPanelUntil) return;
        if (QuickPanelActivity.isOpen) {
            // a late event from the panel just swapped out (Google's launcher starting cold), not a second press
            if (now - QuickPanelActivity.openedAt < 800) return;
            passPanelUntil = now + 1500;
            QuickPanelActivity.close();
            return;
        }
        // Google's panel showing again right after M-o-nAr-c-h's closed: the first Back missed it (Google's
        // launcher was starting cold) and it was left behind. Just close it.
        if (now - QuickPanelActivity.closedAt < 700) {
            performGlobalAction(GLOBAL_ACTION_BACK);
            return;
        }
        if (now - lastPanelSwap < 800) return;
        if (!cfg().customSettings) return;
        lastPanelSwap = now;
        performGlobalAction(GLOBAL_ACTION_BACK);
        handler.postDelayed(() -> {
            try {
                startActivity(new Intent(this, QuickPanelActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Exception ex) {
                android.util.Log.w("TVHome", "quick panel: " + ex);
            }
        }, 120);
    }

    // ---- Wake cover ----
    // After a long standby, Google's launcher puts its own home in front when the TV is switched on, and it
    // showed for a second or two before M-o-nAr-c-h replaced it. So when the TV goes to standby with a home
    // screen in front, a black cover goes over everything. On waking it stays until M-o-nAr-c-h's home is
    // drawn, another app comes to the front (an input, an app), or COVER_MAX_MS has passed. With "splash" on (the
    // default) the cover is the start-up screen (Splash): at least Splash.MIN_MS on screen, then it fades out.
    private static final long COVER_MAX_MS = 4000;
    private android.view.View cover;
    private boolean homeFront = true; // M-o-nAr-c-h's or the stock home screen is the screen in front
    private boolean settingsFront = false; // the Settings app is the screen in front (see Lock.settingsFront)
    private final java.util.HashSet<String> settingsPkgs = new java.util.HashSet<>(); // apps answering Settings screens
    private final Runnable uncover = this::removeCover;
    private boolean coverIsSplash = false; // the cover shows the start-up screen (Splash), not plain black
    private long coverShownAt = 0; // when the cover came on screen (elapsedRealtime), 0 while the screen is off
    private static boolean splashShown = false; // the after-restart splash, once per start of M-o-nAr-c-h

    /** Once after a restart: the start-up screen over the home screen, lifted like the wake cover. */
    private void splashAtRestart() {
        String front = null;
        try {
            android.view.accessibility.AccessibilityNodeInfo r = getRootInActiveWindow();
            if (r != null && r.getPackageName() != null) front = r.getPackageName().toString();
        } catch (Exception ignored) { }
        boolean show = Splash.atRestart(cfg().splash, splashShown, SystemClock.elapsedRealtime(), front, getPackageName(), homePkg);
        splashShown = true; // decided once per start: a later reconnect (a screen readout) never shows it
        if (!show) return;
        if (!screenOn()) return;
        addCover();
        if (cover == null) return;
        coverShownAt = SystemClock.elapsedRealtime();
        // M-o-nAr-c-h's home already in front sends no new window: lift after the shortest time
        handler.postDelayed(uncover, getPackageName().equals(front) ? Splash.MIN_MS : COVER_MAX_MS);
        android.util.Log.i("TVHome", "start-up screen after restart");
    }

    private void addCover() {
        if (cover != null) return;
        try {
            android.view.WindowManager wm = (android.view.WindowManager) getSystemService(WINDOW_SERVICE);
            boolean splash = cfg().splash;
            android.view.View v = null;
            if (splash) {
                try { v = Splash.make(this, Tiles.accent(this)); } catch (RuntimeException ex) { splash = false; } // plain black instead
            }
            if (v == null) {
                v = new android.view.View(this);
                v.setBackgroundColor(0xFF000000);
            }
            android.view.WindowManager.LayoutParams lp = new android.view.WindowManager.LayoutParams(
                    android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT,
                    android.view.WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                            | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    splash ? android.graphics.PixelFormat.TRANSLUCENT : android.graphics.PixelFormat.OPAQUE); // the splash fades out
            wm.addView(v, lp);
            cover = v;
            coverIsSplash = splash;
            coverShownAt = screenOn() ? SystemClock.elapsedRealtime() : 0;
            android.util.Log.i("TVHome", splash ? "wake cover on (start-up screen)" : "wake cover on");
        } catch (Exception ex) {
            android.util.Log.w("TVHome", "wake cover: " + ex);
        }
    }

    private void removeCover() { removeCover(true); }

    private void removeCover(boolean fade) {
        handler.removeCallbacks(uncover);
        if (cover == null) return;
        final android.view.View v = cover;
        final android.view.WindowManager wm = (android.view.WindowManager) getSystemService(WINDOW_SERVICE);
        cover = null;
        coverShownAt = 0;
        if (fade && coverIsSplash && screenOn()) {
            // the start-up screen fades out; a new cover may already be up by the time it has gone
            v.animate().alpha(0f).setDuration(Splash.FADE_MS).withEndAction(() -> {
                try { wm.removeView(v); } catch (Exception ignored) { }
            }).start();
        } else {
            try { wm.removeView(v); } catch (Exception ignored) { }
        }
        android.util.Log.i("TVHome", "wake cover off");
    }

    // config.json read again only when the file changes: the key filter asks on every volume, Input and
    // Settings press, and a full read and parse each time slowed the key. Only read here, never changed.
    private Config cfg;
    private long cfgStamp = -1;

    private Config cfg() {
        java.io.File f = new java.io.File(Config.dir(this), "config.json");
        long stamp = f.lastModified() ^ (f.length() << 40);
        if (cfg == null || stamp != cfgStamp) { cfg = Config.load(this); cfgStamp = stamp; }
        return cfg;
    }

    private boolean screenOn() {
        return ((android.os.PowerManager) getSystemService(POWER_SERVICE)).isInteractive();
    }

    // Unbound while running: if the service is no longer in the accessibility list, someone switched it
    // off in Settings, so Lock leaves it off. An update or a crash kills the process without this call,
    // and a system unbind (shutdown) keeps the service listed, so neither counts.
    @Override
    public boolean onUnbind(Intent intent) {
        // Only when the Settings app is the screen in front, however long it has been open: anything else
        // clearing the setting (a tool, a settings restore) is not a person's choice, and Lock puts the redirect
        // back as before. A shutdown or restart unbinds with the service still listed, so that never counts.
        if (settingsFront && !Lock.listed(this)) {
            Lock.setUserTurnedOff(this, true);
            android.util.Log.i("TVHome", "redirect switched off in Settings: left off");
        }
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        removeCover(false);
        try { unregisterReceiver(volumeWatch); } catch (Exception ignored) { }
        if (volume != null) volume.release();
        PushFeed.stop();
        super.onDestroy();
    }

    // ---- 2. Fallback on window / focus events ----
    // True only while the stock launcher's main home screen is the window in front.
    // Its other windows (the remote's Settings-button quick panel "DashboardHandler",
    // its own settings pages) set this false, so focus moving inside them is left alone.
    private boolean stockHomeShowing = false;

    @Override
    public void onAccessibilityEvent(AccessibilityEvent e) {
        if (e == null) return;
        if (homePkg == null) {
            // no stock home found yet: look again at most once a minute, not on every event in every app
            long now = SystemClock.uptimeMillis();
            if (homeLookAt == 0 || now - homeLookAt > 60_000) { homeLookAt = now; findStockHome(); }
        }
        CharSequence pkg = e.getPackageName();
        int type = e.getEventType();
        // TCL's own volume bar opened (also when the volume is already at 0 or 100 and so doesn't
        // change): cover it with M-o-nAr-c-h's
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && e.getClassName() != null
                && e.getClassName().toString().endsWith("TclVolumeDialog")) {
            showVolume();
            return;
        }
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != null
                && "com.tcl.suspension".contentEquals(pkg) && e.getClassName() != null
                && e.getClassName().toString().endsWith("QuickPanelDialog")) {
            replaceTclInputs();
            return;
        }
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && pkg != null && homePkg != null
                && homePkg.contentEquals(pkg) && e.getClassName() != null
                && e.getClassName().toString().contains(".dashboard.Dashboard")) {
            replaceGooglePanel();
            return;
        }
        boolean fromStock = pkg != null && homePkg != null && homePkg.contentEquals(pkg);
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            CharSequence cls = e.getClassName();
            String c = cls == null ? "" : cls.toString();
            // Android's update confirm screen left for another screen (Home, an app, an input): stop waiting on it
            if (UpdateActivity.confirming && !UpdateActivity.stillConfirming(true,
                    SystemClock.elapsedRealtime() - UpdateActivity.confirmAt, pkg == null ? null : pkg.toString(),
                    c, UpdateActivity.confirmPkg, getPackageName(), homePkg)) {
                UpdateActivity.confirming = false;
            }
            if (!fromStock) {
                // Another app's screen came to the front (toasts and small popups are ignored).
                String p = pkg == null ? "" : pkg.toString();
                // the Settings app in front: a redirect switched off now was switched off by a person
                settingsFront = Lock.settingsFront(settingsFront, p, c, Lock.settingsPackage(p, settingsPkgs, systemApp(p)));
                // the screensaver (Android's DreamActivity) shows over whatever was in front: it changes nothing here
                boolean dream = "android".equals(p) || c.contains("Dream");
                if (c.contains("Activity") && !dream) {
                    stockHomeShowing = false;
                    boolean ours = getPackageName().equals(p) && c.endsWith(".HomeActivity");
                    homeFront = ours;
                    // the wake cover: off once M-o-nAr-c-h's home has had a moment to draw, or at once for anything else
                    if (cover != null && screenOn()) {
                        long now = SystemClock.elapsedRealtime();
                        if (coverShownAt <= 0) coverShownAt = now; // the window came before the screen-on news
                        if (ours) handler.postDelayed(uncover, Splash.liftDelay(coverIsSplash, coverShownAt, now));
                        else removeCover();
                    }
                }
                return;
            }
            // The stock launcher's main screen only, not its other windows.
            if (c.equals(homeCls) || c.endsWith(".home.HomeActivity")) {
                stockHomeShowing = true;
                settingsFront = false;
                homeFront = true;
                handler.removeCallbacks(uncover); // Google's home came up after M-o-nAr-c-h's: keep it covered
                if (cover != null && screenOn()) handler.postDelayed(uncover, COVER_MAX_MS); // but never for good
                requestRedirect();
            } else if (c.contains(".")) {
                stockHomeShowing = false;
            }
        } else if (type == AccessibilityEvent.TYPE_VIEW_FOCUSED) {
            // Someone is moving around on the stock home screen itself: replace it.
            if (fromStock && stockHomeShowing) requestRedirect();
        }
    }

    /** Redirect now, or a moment later if one just happened. Never dropped. */
    private void requestRedirect() {
        long now = SystemClock.uptimeMillis();
        if (now < pausedUntil) return;
        // M-o-nAr-c-h's quick panel is up: Google's home showing behind it (it appears when Google's panel
        // closes on a cold start) must not be covered now, or M-o-nAr-c-h's home would push the panel away.
        if (QuickPanelActivity.isOpen) return;
        // Android's update confirm screen is up over Settings > Updates: Google's home can stir behind the
        // see-through dialog, and opening M-o-nAr-c-h's home now would close the dialog's screen
        if (UpdateActivity.waiting()) return;
        handler.removeCallbacks(delayed);
        long wait = lastRedirect + MIN_GAP_MS - now;
        if (wait > 0) handler.postDelayed(delayed, wait);
        else doRedirect();
    }

    private void doRedirect() {
        long now = SystemClock.uptimeMillis();
        long oldest = recent[recentPos];
        if (oldest != 0 && now - oldest < 10_000) {
            pausedUntil = now + 30_000;
            return;
        }
        recent[recentPos] = now;
        recentPos = (recentPos + 1) % recent.length;
        lastRedirect = now;
        try {
            startActivity(new Intent(this, HomeActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP
                            | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (Exception e) { Oops.once("opening home from the Home button", e); }
    }

    @Override
    public void onInterrupt() { }
}
