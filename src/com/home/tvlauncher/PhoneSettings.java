package com.home.tvlauncher;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The phone page's Settings tab (through the phone link, code needed): the look, which apps come first or are hidden,
 * the inputs' names, order and hiding, and the town for the weather. Only these personal choices can be changed
 * here; everything the phone sends is checked against what is really on the TV.
 */
final class PhoneSettings {
    static final int MAX_BODY = 32 * 1024, MAX_APPS = 80, MAX_CITY = 60, MAX_INPUT_NAME = 40;

    private PhoneSettings() { }

    /** Launchable TV apps as package -> label, M-o-nAr-c-h and the TV's Settings left out (as on the home screen). */
    private static Map<String, String> apps(Context c) {
        PackageManager pm = c.getPackageManager();
        Map<String, String> out = new HashMap<>();
        for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
            String p = ri.activityInfo.packageName;
            if (p.equals(c.getPackageName()) || p.equals("com.android.tv.settings")) continue;
            out.put(p, String.valueOf(ri.loadLabel(pm)));
        }
        return out;
    }

    static String state(Context c) throws Exception {
        Config cfg = Config.load(c);
        JSONObject o = new JSONObject();
        o.put("look", cfg.theme);
        JSONArray looks = new JSONArray();
        for (int i = 0; i < Config.THEMES.length; i++) looks.put(new JSONObject().put("id", Config.THEMES[i]).put("name", Config.THEME_NAMES[i]));
        o.put("looks", looks);

        // apps: favourites in their order, then the rest by name
        Map<String, String> all = apps(c);
        List<String> rest = new ArrayList<>();
        for (String p : all.keySet()) if (!cfg.apps.contains(p)) rest.add(p);
        Collections.sort(rest, (x, y) -> all.get(x).compareToIgnoreCase(all.get(y)));
        JSONArray apps = new JSONArray();
        for (String p : cfg.apps) if (all.containsKey(p)) apps.put(app(p, all.get(p), true, cfg.hide.contains(p)));
        for (String p : rest) apps.put(app(p, all.get(p), false, cfg.hide.contains(p)));
        o.put("apps", apps);

        JSONArray inputs = new JSONArray();
        for (Inputs.Input in : Inputs.all(c, true))
            inputs.put(new JSONObject().put("id", in.id).put("port", in.port).put("name", in.name)
                    .put("custom", in.custom == null ? "" : in.custom).put("hidden", in.hidden));
        o.put("inputs", inputs);
        o.put("city", cfg.city).put("units", "fahrenheit".equals(cfg.units) ? "fahrenheit" : "celsius");
        return o.toString();
    }

    private static JSONObject app(String pkg, String label, boolean favourite, boolean hidden) throws Exception {
        return new JSONObject().put("pkg", pkg).put("label", label).put("favourite", favourite).put("hidden", hidden);
    }

    /** Applies one change; returns an error to show, or null when it worked. */
    static String apply(Context c, JSONObject o) {
        try {
            switch (o.optString("action")) {
                case "look": return look(c, o.optString("look"));
                case "apps": return apps(c, o.optJSONArray("favourites"), o.optJSONArray("hidden"));
                case "inputs": return inputs(c, o.optJSONArray("inputs"));
                case "town": return town(c, o.optString("city"), o.optString("units"));
                default: return "Bad request";
            }
        } catch (Exception e) {
            android.util.Log.w("TVHome", "phone settings: " + e);
            return "Bad request";
        }
    }

    private static String look(Context c, String look) {
        look = Config.alias(look);
        if (!Config.isTheme(look)) return "That look doesn't exist.";
        Config.chooseTheme(c, look);
        return null;
    }

    private static String apps(Context c, JSONArray fav, JSONArray hid) throws Exception {
        if (fav == null || hid == null || fav.length() > MAX_APPS || hid.length() > MAX_APPS) return "Bad request";
        Map<String, String> all = apps(c);
        Set<String> favourites = new LinkedHashSet<>(), hidden = new LinkedHashSet<>();
        for (int i = 0; i < fav.length(); i++) {
            String p = fav.optString(i);
            if (!all.containsKey(p)) return "One of those apps isn't on the TV any more. Reload the page.";
            favourites.add(p);
        }
        for (int i = 0; i < hid.length(); i++) {
            String p = hid.optString(i);
            if (!all.containsKey(p)) return "One of those apps isn't on the TV any more. Reload the page.";
            hidden.add(p);
        }
        // apps that are in the lists but not installed now (e.g. the defaults) keep their place for later;
        // read inside the edit, so a change made on the TV meanwhile isn't lost
        boolean ok = Config.edit(c, j -> {
            Config cfg = Config.load(c);
            List<String> keepApps = new ArrayList<>(favourites), keepHide = new ArrayList<>(hidden);
            for (String p : cfg.apps) if (!all.containsKey(p) && !keepApps.contains(p)) keepApps.add(p);
            for (String p : cfg.hide) if (!all.containsKey(p) && !keepHide.contains(p)) keepHide.add(p);
            j.put("apps", new JSONArray(keepApps)).put("hide", new JSONArray(keepHide));
        });
        return ok ? null : "Couldn't save on the TV.";
    }

    private static String inputs(Context c, JSONArray list) throws Exception {
        if (list == null || list.length() > 32) return "Bad request";
        synchronized (Config.FILE_LOCK) { return inputsLocked(c, list); } // read and write as one step (save re-enters the lock)
    }

    private static String inputsLocked(Context c, JSONArray list) throws Exception {
        Set<String> known = new HashSet<>();
        for (Inputs.Input in : Inputs.all(c, true)) known.add(in.id);
        SourcePrefs p = SourcePrefs.load(c);
        List<String> order = new ArrayList<>();
        Map<String, String> names = new HashMap<>();
        Set<String> hidden = new HashSet<>();
        for (int i = 0; i < list.length(); i++) {
            JSONObject in = list.optJSONObject(i);
            if (in == null) return "Bad request";
            String id = in.optString("id");
            if (!known.contains(id)) return "That input isn't on the TV any more. Reload the page.";
            if (order.contains(id)) continue;
            order.add(id);
            String name = NotesStore.clean(in.optString("name"), MAX_INPUT_NAME).replace('\n', ' ').trim();
            if (!name.isEmpty()) names.put(id, name);
            if (in.optBoolean("hidden")) hidden.add(id);
        }
        // inputs the phone didn't list (e.g. one plugged in meanwhile) keep what they had
        for (String id : p.order) if (!order.contains(id)) order.add(id);
        for (Map.Entry<String, String> e : p.names.entrySet()) if (!containsId(list, e.getKey())) names.put(e.getKey(), e.getValue());
        for (String id : p.hidden) if (!containsId(list, id)) hidden.add(id);
        p.order.clear(); p.order.addAll(order);
        p.names.clear(); p.names.putAll(names);
        p.hidden.clear(); p.hidden.addAll(hidden);
        return p.save(c) ? null : "Couldn't save on the TV.";
    }

    private static boolean containsId(JSONArray list, String id) {
        for (int i = 0; i < list.length(); i++) {
            JSONObject in = list.optJSONObject(i);
            if (in != null && id.equals(in.optString("id"))) return true;
        }
        return false;
    }

    private static String town(Context c, String city, String units) {
        String name = NotesStore.clean(city, MAX_CITY).replace('\n', ' ').trim();
        String u = units == null ? "" : units.toLowerCase(Locale.ROOT);
        if (!u.equals("celsius") && !u.equals("fahrenheit")) return "Bad request";
        // a town typed on the phone is meant from now on, so an old "until" date no longer applies
        boolean ok = Config.edit(c, j -> { j.put("city", name).put("units", u); j.remove("city_until"); });
        return ok ? null : "Couldn't save on the TV.";
    }
}
