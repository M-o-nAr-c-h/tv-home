package com.home.tvlauncher;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

/**
 * One file with the person's M-o-nAr-c-h choices: the personal parts of config.json (look, apps, inputs, town...),
 * the notes, the to-do list and the look picked on the TV. Made and restored through the phone link (code needed).
 * Photos and wallpapers are not included.
 *
 * A restore only ever changes the {@link #PERSONAL} settings: how the TV is wired up (push feed, which remote keys
 * M-o-nAr-c-h takes over, widgets, wireless debugging) always stays as this TV has it. Everything in the file is
 * checked before anything is written, the three files are then swapped in together, and the TV first keeps a dated
 * copy of what it had (the newest {@link #KEEP_COPIES}).
 */
final class Backup {
    static final String KIND = "monarch-backup";
    static final int VERSION = 1;
    static final int MAX_BYTES = 1024 * 1024;
    static final int KEEP_COPIES = 3;
    /** The config.json keys a backup carries back. Any other key stays as the TV has it. */
    static final List<String> PERSONAL = Arrays.asList(
            "city", "city_until", "units", "wallpaper_minutes", "theme", "theme_set_at", "apps", "hide", "sources", "notes_off");

    private Backup() { }

    static String make(Context c) throws Exception {
        return make(c, false).toString(2);
    }

    /** config.json's text with every "token" value left out, readable or not (pure, tested). */
    static String withoutToken(String text) {
        return text == null ? "" : text.replaceAll("(\"token\"\\s*:\\s*)\"(?:[^\"\\\\]|\\\\.)*\"", "$1\"(left out)\"");
    }

    /** With {@code raw}, also the exact text of config.json (for the TV's own before-restore copy, even if unreadable). */
    private static JSONObject make(Context c, boolean raw) throws Exception {
        JSONObject out = new JSONObject();
        out.put("kind", KIND).put("version", VERSION).put("made", System.currentTimeMillis());
        out.put("look", Config.load(c).theme);
        File f = new File(Config.dir(c), "config.json");
        String text = f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8) : "";
        JSONObject cfg = new JSONObject();
        try { if (!text.isEmpty()) cfg = new JSONObject(text); } catch (Exception e) { android.util.Log.w("TVHome", "backup: config.json unreadable"); }
        JSONObject mine = new JSONObject();
        for (String k : PERSONAL) if (cfg.has(k)) mine.put(k, cfg.get(k));
        // the push feed's access token never goes into a backup, not even the TV's own before-restore copy
        // (a restore keeps the TV's push settings, so the copy doesn't need it)
        JSONObject push = cfg.optJSONObject("push");
        if (push != null) push.remove("token");
        out.put("config", raw ? cfg : mine);
        if (raw) out.put("config_text", withoutToken(text));
        out.put("notes", notesJson(NotesStore.load(c)));
        out.put("todo", todoJson(TodoStore.load(c)));
        return out;
    }

    private static JSONArray notesJson(List<NotesStore.Note> notes) throws Exception {
        JSONArray a = new JSONArray();
        for (NotesStore.Note n : notes) a.put(new JSONObject().put("id", n.id).put("text", n.text).put("from", n.from).put("at", n.at));
        return a;
    }

    private static JSONArray todoJson(List<TodoStore.Item> items) throws Exception {
        JSONArray a = new JSONArray();
        for (TodoStore.Item i : items)
            a.put(new JSONObject().put("id", i.id).put("text", i.text).put("for", i.who).put("at", i.at).put("done", i.doneAt));
        return a;
    }

    /** A backup file that passed every check, ready for {@link #apply}; or the reason it didn't ({@link #error}). */
    static final class Checked {
        String error, look;
        long made;
        JSONObject cfg;
        List<NotesStore.Note> notes;
        List<TodoStore.Item> items;
        static Checked failed(String why) { Checked k = new Checked(); k.error = why; return k; }
    }

    /** Replaces settings, notes and to-dos with the backup's. Returns an error to show, or null when it worked. */
    static String restore(Context c, String json) {
        Checked k = read(json);
        return k.error != null ? k.error : apply(c, k);
    }

    /** Checks a backup file completely; nothing is written (the phone's restore waits for a yes on the TV after this). */
    static Checked read(String json) {
        JSONObject b;
        if (json == null || NotesLink.tooDeep(json)) return Checked.failed("That file isn't a M-o-nAr-c-h backup.");
        try { b = new JSONObject(json); } catch (Exception e) { return Checked.failed("That file isn't a M-o-nAr-c-h backup."); }
        if (!KIND.equals(b.optString("kind"))) return Checked.failed("That file isn't a M-o-nAr-c-h backup.");
        Object v = b.opt("version");
        if (!(v instanceof Number) || ((Number) v).intValue() < 1) return Checked.failed("That file isn't a M-o-nAr-c-h backup.");
        if (((Number) v).intValue() > VERSION) return Checked.failed("That backup is from a newer M-o-nAr-c-h. Update this TV first.");
        JSONObject cfg = b.optJSONObject("config");
        JSONArray noteArr = b.optJSONArray("notes"), todoArr = b.optJSONArray("todo");
        if (cfg == null || noteArr == null || todoArr == null) return Checked.failed("That backup is incomplete. Nothing was changed.");
        String bad = check(cfg);
        if (bad != null) return Checked.failed("That backup's settings aren't right (" + bad + "). Nothing was changed.");
        try { tidy(cfg, System.currentTimeMillis()); }
        catch (Exception e) { return Checked.failed("That backup's settings aren't right (unreadable). Nothing was changed."); }

        List<NotesStore.Note> notes = new ArrayList<>();
        for (int i = 0; i < noteArr.length() && notes.size() < NotesStore.MAX_NOTES; i++) {
            JSONObject n = noteArr.optJSONObject(i);
            if (n == null) continue;
            String text = NotesStore.clean(n.optString("text"), NotesStore.MAX_TEXT);
            if (text.isEmpty()) continue;
            notes.add(new NotesStore.Note(id(n, i), text, NotesStore.clean(n.optString("from"), NotesStore.MAX_FROM), when(n)));
        }
        List<TodoStore.Item> items = new ArrayList<>();
        for (int i = 0; i < todoArr.length() && items.size() < TodoStore.MAX_ITEMS; i++) {
            JSONObject n = todoArr.optJSONObject(i);
            if (n == null) continue;
            String text = NotesStore.clean(n.optString("text"), TodoStore.MAX_TEXT).replace('\n', ' ');
            if (text.isEmpty()) continue;
            items.add(new TodoStore.Item(id(n, i), text, NotesStore.clean(n.optString("for"), TodoStore.MAX_FOR).replace('\n', ' '),
                    when(n), Math.max(0, n.optLong("done"))));
        }
        Checked k = new Checked();
        k.cfg = cfg; k.notes = notes; k.items = items;
        k.look = Config.alias(b.optString("look"));
        k.made = Math.max(0, b.optLong("made"));
        return k;
    }

    /** Puts a checked backup in: keeps a dated copy, then swaps the three files in together. */
    static synchronized String apply(Context c, Checked k) {
        JSONObject cfg = k.cfg;
        List<NotesStore.Note> notes = k.notes;
        List<TodoStore.Item> items = k.items;
        // ---- keep a dated copy, stage the three files, then swap them in together ----
        // before-restore copies hold the notes and to-dos too, so they live with them (private on Android 9 and 10)
        File dir = Private.dir(c), cf = new File(Config.dir(c), "config.json"), nf = NotesStore.file(c), tf = TodoStore.file(c);
        synchronized (Config.FILE_LOCK) {
            synchronized (NotesStore.class) {
                synchronized (TodoStore.class) {
                    try {
                        File copy = new File(dir, "before-restore-" + new java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.ROOT)
                                .format(new java.util.Date()) + ".json");
                        Files.write(copy.toPath(), make(c, true).toString(2).getBytes(StandardCharsets.UTF_8));
                        prune(dir);

                        JSONObject merged = new JSONObject();
                        try { if (cf.isFile()) merged = Config.readJson(cf); }
                        catch (Exception e) { merged = new JSONObject(); } // unreadable: the dated copy has its text
                        for (String key : PERSONAL) { merged.remove(key); if (cfg.has(key)) merged.put(key, cfg.get(key)); }

                        File ct = stage(cf, merged.toString(2));
                        File nt = stage(nf, new JSONObject().put("notes", notesJson(notes)).toString(2));
                        File tt = stage(tf, new JSONObject().put("items", todoJson(items)).toString(2));
                        swapAll(new File[]{ct, nt, tt}, new File[]{cf, nf, tf});
                    } catch (Exception e) {
                        for (File f : new File[]{cf, nf, tf}) new File(f.getPath() + ".restore").delete(); // staged, not used
                        android.util.Log.e("TVHome", "restore failed", e);
                        return "Couldn't save on the TV. The TV kept a copy of what it had before (before-restore files).";
                    }
                }
            }
        }

        if (Config.isTheme(k.look)) Config.chooseTheme(c, k.look);
        return null;
    }

    // list caps sit well above anything real (the TV keeps uninstalled favourites, so a list can pass the
    // Settings tab's 80): they only stop a made-up file from filling the TV's settings
    static final int MAX_APP_LIST = 500, MAX_LOOK_LIST = 32, MAX_INPUTS = 128, MAX_ENTRY = 255, MAX_MINUTES = 1440;

    /**
     * Brings a backup's settings inside what the TV could have set itself (types already checked): a look
     * time no later than now, the Settings tab's town and units rules, a real end date, and capped lists.
     */
    static void tidy(JSONObject cfg, long now) throws Exception {
        if (cfg.has("theme_set_at")) cfg.put("theme_set_at", setAt(cfg.getLong("theme_set_at"), now));
        if (cfg.has("city")) cfg.put("city", city(cfg.getString("city")));
        if (cfg.has("units")) cfg.put("units", units(cfg.getString("units")));
        if (cfg.has("city_until") && !dateOk(cfg.getString("city_until"))) cfg.remove("city_until");
        if (cfg.has("wallpaper_minutes")) cfg.put("wallpaper_minutes", minutes(cfg.getLong("wallpaper_minutes")));
        cap(cfg, "apps", MAX_APP_LIST);
        cap(cfg, "hide", MAX_APP_LIST);
        cap(cfg, "notes_off", MAX_LOOK_LIST);
        JSONObject s = cfg.optJSONObject("sources");
        if (s != null) {
            cap(s, "order", MAX_INPUTS);
            cap(s, "hidden", MAX_INPUTS);
            capMap(s, "names", true);
            capMap(s, "icons", false);
        }
    }

    /** A look time from the future becomes now; a negative one 0 (pure, tested). */
    static long setAt(long at, long now) { return at < 0 ? 0 : Math.min(at, now); }

    /** The Settings tab's town rule: cleaned, one line, at most 60 characters (pure, tested). */
    static String city(String s) { return NotesStore.clean(s, PhoneSettings.MAX_CITY).replace('\n', ' ').trim(); }

    /** celsius or fahrenheit; anything else is celsius (pure, tested). */
    static String units(String s) {
        return s != null && "fahrenheit".equals(s.trim().toLowerCase(java.util.Locale.ROOT)) ? "fahrenheit" : "celsius";
    }

    /** A real YYYY-MM-DD date (pure, tested). */
    static boolean dateOk(String s) {
        if (s == null || !s.trim().matches("\\d{4}-\\d{2}-\\d{2}")) return false;
        try { java.time.LocalDate.parse(s.trim()); return true; } catch (Exception e) { return false; }
    }

    /** Wallpaper change time kept between 1 minute and a day (pure, tested). */
    static int minutes(long m) { return (int) Math.max(1, Math.min(MAX_MINUTES, m)); }

    /** At most {@code max} entries; an entry over {@link #MAX_ENTRY} characters is dropped (pure, tested). */
    static List<String> capList(List<String> in, int max) {
        List<String> out = new ArrayList<>();
        for (String s : in) {
            if (out.size() >= max) break;
            if (s != null && s.length() <= MAX_ENTRY) out.add(s);
        }
        return out;
    }

    /** An input's name, as the Settings tab keeps it: cleaned, one line, at most 40 characters (pure, tested). */
    static String inputName(String s) { return NotesStore.clean(s, PhoneSettings.MAX_INPUT_NAME).replace('\n', ' ').trim(); }

    private static void cap(JSONObject o, String k, int max) throws Exception {
        JSONArray a = o.optJSONArray(k);
        if (a == null) return;
        List<String> in = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) in.add(a.getString(i));
        o.put(k, new JSONArray(capList(in, max)));
    }

    private static void capMap(JSONObject o, String k, boolean name) throws Exception {
        JSONObject m = o.optJSONObject(k);
        if (m == null) return;
        JSONObject out = new JSONObject();
        int n = 0;
        for (Iterator<String> it = m.keys(); it.hasNext() && n < MAX_INPUTS; ) {
            String key = it.next(), v = m.getString(key);
            if (key.length() > MAX_ENTRY) continue;
            if (name) v = inputName(v);
            if (v.length() > MAX_ENTRY || (name && v.isEmpty())) continue;
            out.put(key, v);
            n++;
        }
        o.put(k, out);
    }

    /** Null when every personal setting in {@code cfg} has the type config.json needs, else the first key that doesn't. */
    static String check(JSONObject cfg) {
        try {
            for (String k : new String[]{"city", "city_until", "units", "theme"})
                if (cfg.has(k) && !(cfg.get(k) instanceof String)) return k;
            for (String k : new String[]{"wallpaper_minutes", "theme_set_at"})
                if (cfg.has(k) && !(cfg.get(k) instanceof Number)) return k;
            for (String k : new String[]{"apps", "hide", "notes_off"})
                if (cfg.has(k) && !strings(cfg.get(k))) return k;
            if (cfg.has("sources")) {
                if (!(cfg.get("sources") instanceof JSONObject)) return "sources";
                JSONObject s = cfg.getJSONObject("sources");
                for (String k : new String[]{"order", "hidden"}) if (s.has(k) && !strings(s.get(k))) return "sources " + k;
                for (String k : new String[]{"names", "icons"}) {
                    if (!s.has(k)) continue;
                    if (!(s.get(k) instanceof JSONObject)) return "sources " + k;
                    JSONObject m = s.getJSONObject(k);
                    for (Iterator<String> it = m.keys(); it.hasNext(); ) if (!(m.get(it.next()) instanceof String)) return "sources " + k;
                }
                if (s.has("style") && !(s.get("style") instanceof String)) return "sources style";
            }
            return null;
        } catch (Exception e) {
            return "unreadable";
        }
    }

    private static boolean strings(Object o) throws Exception {
        if (!(o instanceof JSONArray)) return false;
        JSONArray a = (JSONArray) o;
        for (int i = 0; i < a.length(); i++) if (!(a.get(i) instanceof String)) return false;
        return true;
    }

    /**
     * Moves each staged file over its target. If one move fails, the targets already replaced get their old
     * content back (or are removed again if they didn't exist), the staged files left are deleted, and the
     * failure is thrown, so the three files are never left out of step (plain files only; tested).
     */
    static void swapAll(File[] staged, File[] targets) throws Exception {
        byte[][] old = new byte[targets.length][];
        int done = 0;
        try {
            for (int i = 0; i < targets.length; i++) if (targets[i].isFile()) old[i] = Files.readAllBytes(targets[i].toPath());
            for (; done < targets.length; done++) {
                Files.move(staged[done].toPath(), targets[done].toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
        } catch (Exception e) {
            for (int i = done - 1; i >= 0; i--) {
                try {
                    if (old[i] == null) { Files.deleteIfExists(targets[i].toPath()); continue; }
                    File back = new File(targets[i].getPath() + ".undo");
                    try {
                        Files.write(back.toPath(), old[i]);
                        Files.move(back.toPath(), targets[i].toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                    } finally {
                        Files.deleteIfExists(back.toPath()); // gone after a good move; a half-written one is removed
                    }
                } catch (Exception undo) {
                    e.addSuppressed(undo); // the dated before-restore copy still has it
                }
            }
            for (int i = done; i < staged.length; i++) {
                try { Files.deleteIfExists(staged[i].toPath()); } catch (Exception ignored) { }
            }
            throw e;
        }
    }

    private static File stage(File f, String text) throws Exception {
        File tmp = new File(f.getPath() + ".restore");
        Files.write(tmp.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return tmp;
    }

    /** Keeps only the newest {@link #KEEP_COPIES} before-restore copies. */
    private static void prune(File dir) {
        File[] all = dir.listFiles((d, n) -> n.startsWith("before-restore-") && n.endsWith(".json"));
        if (all == null || all.length <= KEEP_COPIES) return;
        Arrays.sort(all, (x, y) -> y.getName().compareTo(x.getName())); // names sort by date, newest first
        for (int i = KEEP_COPIES; i < all.length; i++) //noinspection ResultOfMethodCallIgnored
            all[i].delete();
    }

    /** When it was written; a missing or future time counts as now. */
    private static long when(JSONObject n) {
        long at = n.optLong("at"), now = System.currentTimeMillis();
        return at <= 0 || at > now ? now : at;
    }

    private static String id(JSONObject n, int i) {
        String id = n.optString("id").trim();
        return id.isEmpty() || id.length() > 40 ? Long.toHexString(System.currentTimeMillis()) + "-" + i : id;
    }
}
