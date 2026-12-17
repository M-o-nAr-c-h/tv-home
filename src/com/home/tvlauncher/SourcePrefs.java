package com.home.tvlauncher;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Your choices for the TV's inputs, kept in config.json under "sources":
 * {"order": [input ids], "names": {id: name}, "icons": {id: icon}, "hidden": [input ids], "style": look}.
 * "style" is the look the Inputs screen is drawn in; empty or missing = the current home look.
 * Input ids are Android's TV input ids for this box. Every place that lists inputs applies them (see Inputs).
 */
final class SourcePrefs {
    /** Icon choices: the config word and the Icons type. */
    static final String[] ICON_KEYS = {"input", "console", "box", "pc", "disc", "stick", "soundbar", "antenna"};
    static final String[] ICON_NAMES = {"Input", "Game console", "Decoder", "Computer", "Disc player", "Streaming stick", "Soundbar", "Antenna"};
    static final int[] ICON_TYPES = {Icons.INPUT, Icons.PAD, Icons.BOX, Icons.PC, Icons.DISC, Icons.STICK, Icons.SOUNDBAR, Icons.ANTENNA};

    final List<String> order = new ArrayList<>();
    final Map<String, String> names = new HashMap<>();
    final Map<String, String> icons = new HashMap<>();
    final Set<String> hidden = new HashSet<>();
    /** The Inputs screen's look ("" = match the home look). */
    String style = "";

    private SourcePrefs() { }

    static SourcePrefs load(Context c) {
        SourcePrefs p = new SourcePrefs();
        try {
            File f = new File(Config.dir(c), "config.json");
            if (!f.exists()) return p;
            JSONObject s = Config.readJson(f).optJSONObject("sources");
            if (s == null) return p;
            JSONArray o = s.optJSONArray("order");
            if (o != null) for (int i = 0; i < o.length(); i++) p.order.add(o.optString(i));
            JSONArray h = s.optJSONArray("hidden");
            if (h != null) for (int i = 0; i < h.length(); i++) p.hidden.add(h.optString(i));
            String st = Config.alias(s.optString("style", "").trim().toLowerCase(java.util.Locale.ROOT));
            p.style = Config.isTheme(st) ? st : "";
            JSONObject n = s.optJSONObject("names");
            if (n != null) for (java.util.Iterator<String> k = n.keys(); k.hasNext(); ) {
                String id = k.next(), v = n.optString(id, "").trim();
                if (!v.isEmpty()) p.names.put(id, v);
            }
            JSONObject ic = s.optJSONObject("icons");
            if (ic != null) for (java.util.Iterator<String> k = ic.keys(); k.hasNext(); ) {
                String id = k.next();
                p.icons.put(id, ic.optString(id));
            }
        } catch (Exception e) {
            android.util.Log.w("TVHome", "sources in config.json: " + e);
        }
        return p;
    }

    /** Writes "sources" back into config.json; every other key in the file is kept as it is. */
    boolean save(Context c) {
        return Config.edit(c, o -> {
            JSONObject s = new JSONObject();
            s.put("order", new JSONArray(order));
            s.put("names", new JSONObject(names));
            s.put("icons", new JSONObject(icons));
            s.put("hidden", new JSONArray(new ArrayList<>(hidden)));
            if (!style.isEmpty()) s.put("style", style);
            o.put("sources", s);
        });
    }

    /** The look the Inputs screen uses: the chosen style, else the home look. */
    static String inputsLook(Context c) {
        String s = load(c).style;
        return s.isEmpty() ? Config.load(c).theme : s;
    }

    /** The Icons type chosen for an input, or -1 (each screen then uses its own default). */
    int icon(String id) {
        String k = icons.get(id);
        for (int i = 0; i < ICON_KEYS.length; i++) if (ICON_KEYS[i].equals(k)) return ICON_TYPES[i];
        return -1;
    }

    /** Names, icons and hiding applied, then sorted by your order (inputs not yet in it keep their place after). */
    void apply(List<Inputs.Input> list, boolean keepHidden) {
        List<Inputs.Input> out = new ArrayList<>();
        for (Inputs.Input in : list) {
            in.custom = names.get(in.id);
            in.icon = icon(in.id);
            in.hidden = hidden.contains(in.id);
            if (keepHidden || !in.hidden) out.add(in);
        }
        final List<Inputs.Input> base = new ArrayList<>(out);
        java.util.Collections.sort(out, (x, y) -> {
            int ix = order.indexOf(x.id), iy = order.indexOf(y.id);
            if (ix < 0) ix = order.size() + base.indexOf(x);
            if (iy < 0) iy = order.size() + base.indexOf(y);
            return Integer.compare(ix, iy);
        });
        list.clear();
        list.addAll(out);
    }
}
