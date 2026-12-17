package com.home.tvlauncher;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Settings read from config.json in the app's external files folder:
 * /sdcard/Android/data/com.home.tvlauncher/files/config.json
 * The wallpaper goes next to it as wallpaper.jpg or wallpaper.png.
 */
final class Config {
    static final String[] DEFAULT_APPS = {
            "com.netflix.ninja",
            "com.amazon.amazonvideo.livingroom",
            "com.google.android.youtube.tv",
            "com.stremio.one",
            "com.crunchyroll.crunchyroid",
            "com.spotify.tv.android",
    };

    String city = "";
    String units = "celsius";
    int wallpaperMinutes = 15;
    /** Every home screen look, in the order the Themes screen shows them. */
    static final String[] THEMES = {"appletv", "glass", "dock", "minimal", "spotlight", "sidebar", "big", "expressive", "slate"};
    static final String[] THEME_NAMES = {"Top Shelf", "Glass", "Dock", "Minimal", "Cinema", "Sidebar", "Big Tiles", "Expressive+", "Slate"};
    /** Home screen look, one of THEMES. */
    String theme = "glass";
    /** The look named in config.json itself, before any pick made on the TV (null if the file is unreadable). */
    String fileTheme = null;
    /** When setup.ps1 -Theme last set the look (TV clock, ms); a later pick on the TV wins over it. */
    long themeSetAt = 0;
    /** Turn Wireless debugging back on after a restart (off unless the owner opts in). */
    boolean keepWirelessDebugging = false;
    /** Until when setup asked for it (ms since 1970); 0 for a setup from before kit 1.2.8. */
    long keepWirelessDebuggingUntil = 0;
    /** M-o-nAr-c-h's own volume bar instead of the TV's (volume keys); false hands them back to the TV. */
    boolean customVolume = true;
    /** M-o-nAr-c-h's own source picker on the remote's Input button; false hands it back to the TV. */
    boolean customSources = true;
    /** M-o-nAr-c-h's quick panel instead of Google TV's for the remote's Settings button. */
    boolean customSettings = true;
    /** The start-up screen (see Splash) on switch-on and after a restart; false gives a plain black cover. */
    boolean splash = true;
    /** Optional app widget to show on the home screen, as "package/.Provider" (see WidgetSlot). */
    String widget = "";
    final List<String> apps = new ArrayList<>(Arrays.asList(DEFAULT_APPS));
    /** Apps to leave off the home screen (Apple TV style lists every app otherwise). */
    final List<String> hide = new ArrayList<>();

    static File dir(Context c) {
        File d = c.getExternalFilesDir(null);
        return d != null ? d : c.getFilesDir();
    }

    static File wallpaperFile(Context c) {
        File d = dir(c);
        for (String n : new String[]{"wallpaper.jpg", "wallpaper.jpeg", "wallpaper.png", "wallpaper.webp"}) {
            File f = new File(d, n);
            if (f.isFile()) return f;
        }
        return null;
    }

    /** Why config.json couldn't be read the last time it was loaded, or null if it was fine. */
    static volatile String problem;

    /** The TV's own JSON files are small; anything bigger than this is refused instead of read into memory. */
    static final long MAX_JSON_FILE = 1024 * 1024;

    /**
     * Reads one of the TV's own JSON files (config, notes, to-dos). On Android 9 and 10 other apps with storage access
     * can write these files, so a huge or deeply nested one becomes an IOException (callers fall back to defaults)
     * instead of an out-of-memory or stack overflow that would crash the home screen every time it opens.
     */
    static JSONObject readJson(File f) throws IOException {
        if (f.length() > MAX_JSON_FILE) throw new IOException(f.getName() + " is too big");
        try {
            return new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
        } catch (StackOverflowError e) {
            throw new IOException(f.getName() + " is nested too deeply");
        } catch (org.json.JSONException e) {
            // not e.getMessage(): Android's JSON reader quotes the whole text there (the town, a push token)
            throw new IOException(f.getName() + " is not valid JSON");
        }
    }

    static Config load(Context c) {
        Config cfg = new Config();
        problem = null;
        File f = new File(dir(c), "config.json");
        try {
            if (!f.exists()) {
                cfg.save(f);
            }
            JSONObject o = Config.readJson(f);
            cfg.city = o.optString("city", "").trim();
            // Optional "city_until": "YYYY-MM-DD" - after that date the city is ignored and location is used.
            String until = o.optString("city_until", "").trim();
            if (!until.isEmpty() && !cfg.city.isEmpty()) {
                try {
                    if (java.time.LocalDate.now().isAfter(java.time.LocalDate.parse(until))) cfg.city = "";
                } catch (Exception e) { Oops.once("reading city_until", e); }
            }
            cfg.units = o.optString("units", "celsius").trim();
            cfg.wallpaperMinutes = Math.max(1, o.optInt("wallpaper_minutes", 15));
            String th = alias(o.optString("theme", "glass").trim().toLowerCase(java.util.Locale.ROOT));
            cfg.theme = isTheme(th) ? th : "glass";
            cfg.themeSetAt = o.optLong("theme_set_at", 0);
            cfg.keepWirelessDebugging = o.optBoolean("keep_wireless_debugging", false);
            cfg.keepWirelessDebuggingUntil = o.optLong("keep_wireless_debugging_until", 0);
            cfg.customVolume = o.optBoolean("custom_volume", true);
            cfg.customSources = o.optBoolean("custom_sources", true);
            cfg.customSettings = o.optBoolean("custom_settings", true);
            cfg.splash = o.optBoolean("splash", true);
            cfg.widget = o.optString("widget", "").trim();
            JSONArray h = o.optJSONArray("hide");
            if (h != null) for (int i = 0; i < h.length(); i++) cfg.hide.add(h.getString(i).trim());
            JSONArray a = o.optJSONArray("apps");
            if (a != null) {
                cfg.apps.clear();
                for (int i = 0; i < a.length(); i++) cfg.apps.add(a.getString(i).trim());
            }
            cfg.fileTheme = cfg.theme;
        } catch (Exception e) {
            // A broken config file just means defaults; the home screen must always open. Settings says so.
            String why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            problem = why.length() > 90 ? why.substring(0, 90) + "..." : why;
        }
        // A look picked on the TV (Themes screen) wins, unless someone has since set a different
        // "theme" in config.json (e.g. setup.ps1 -Theme). Re-saving config.json unchanged keeps the TV's pick.
        // A look picked on the TV loses only to a newer setup.ps1 -Theme, or to someone editing the
        // "theme" in config.json to a different look. An unreadable config.json never discards the pick.
        android.content.SharedPreferences p = c.getSharedPreferences("state", Context.MODE_PRIVATE);
        String chosen = alias(p.getString("theme_choice", null));
        String base = alias(p.getString("theme_choice_base", null));
        boolean overridden = cfg.themeSetAt > p.getLong("theme_choice_at", 0)
                || (cfg.fileTheme != null && base != null && !base.equals(cfg.fileTheme));
        if (chosen != null && isTheme(chosen) && !overridden) cfg.theme = chosen;
        return cfg;
    }

    /** Old names of looks that were replaced: "oled" (OLED Black) became "expressive". */
    static String alias(String t) { return "oled".equals(t) ? "expressive" : t; }

    static boolean isTheme(String t) {
        for (String x : THEMES) if (x.equals(t)) return true;
        return false;
    }

    /** Remember a look picked on the TV itself (and which config.json theme it overrides). */
    static void chooseTheme(Context c, String theme) {
        HomeActivity.failedLook = null; // a look picked again is tried again
        String base = load(c).fileTheme; // null when config.json is unreadable: then only a newer -Theme overrides
        c.getSharedPreferences("state", Context.MODE_PRIVATE).edit()
                .putString("theme_choice", theme).putString("theme_choice_base", base)
                .putLong("theme_choice_at", System.currentTimeMillis()).commit();
    }

    /** One lock for every read-change-write of config.json, so two changes at once can't undo each other. */
    static final Object FILE_LOCK = new Object();

    interface Change { void apply(JSONObject o) throws Exception; }

    /** Reads config.json (or starts empty), applies the change and saves it in one step. Every other key is kept. */
    static boolean edit(Context c, Change change) {
        File f = new File(dir(c), "config.json");
        synchronized (FILE_LOCK) {
            try {
                JSONObject o = f.exists() ? Config.readJson(f) : new JSONObject();
                change.apply(o);
                File tmp = new File(f.getPath() + ".tmp");
                Files.write(tmp.toPath(), o.toString(2).getBytes(StandardCharsets.UTF_8));
                Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
                return true;
            } catch (Exception e) {
                android.util.Log.e("TVHome", "Could not update config.json", e);
                return false;
            }
        }
    }

    private void save(File f) {
        try {
            JSONObject o = new JSONObject();
            o.put("city", city);
            o.put("units", units);
            o.put("wallpaper_minutes", wallpaperMinutes);
            o.put("theme", theme);
            o.put("keep_wireless_debugging", keepWirelessDebugging);
            o.put("apps", new JSONArray(apps));
            // several threads load the config at once on a first run: write it whole, once, under the lock
            synchronized (FILE_LOCK) {
                if (f.exists()) return;
                File tmp = new File(f.getPath() + ".new");
                Files.write(tmp.toPath(), o.toString(2).getBytes(StandardCharsets.UTF_8));
                Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE);
            }
        } catch (Exception e) { Oops.once("writing the first settings file", e); }
    }
}
