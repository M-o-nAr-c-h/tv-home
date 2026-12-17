package com.home.tvlauncher;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Family notes, kept only on the TV in notes.json next to config.json (newest first), plus which looks show them
 * (config.json "notes_off": look ids where the note card is switched off).
 */
final class NotesStore {
    static final int MAX_NOTES = 20, MAX_TEXT = 280, MAX_FROM = 30;
    /** Looks with room for a note card (Minimal and Cinema stay clean). */
    static final String[] LOOKS = {"glass", "appletv", "dock", "sidebar", "big", "expressive", "slate", "spotlight", "minimal"};
    static final String[] LOOK_NAMES = {"Glass", "Top Shelf", "Dock", "Sidebar", "Big Tiles", "Expressive+", "Slate", "Cinema", "Minimal"};

    static final class Note {
        final String id, text, from;
        final long at;
        Note(String id, String text, String from, long at) { this.id = id; this.text = text; this.from = from; this.at = at; }
    }

    private NotesStore() { }

    static File file(Context c) { return Private.file(c, Private.NOTES); }

    static synchronized List<Note> load(Context c) {
        List<Note> out = new ArrayList<>();
        try {
            File f = file(c);
            if (!f.exists()) return out;
            JSONArray a = Config.readJson(f).optJSONArray("notes");
            if (a == null) return out;
            for (int i = 0; i < a.length() && out.size() < MAX_NOTES; i++) {
                JSONObject n = a.optJSONObject(i);
                if (n == null) continue;
                String text = clean(n.optString("text"), MAX_TEXT);
                if (text.isEmpty()) continue;
                out.add(new Note(n.optString("id"), text, clean(n.optString("from"), MAX_FROM), n.optLong("at")));
            }
        } catch (Exception e) {
            android.util.Log.w("TVHome", "notes.json: " + e);
        }
        return out;
    }

    static synchronized boolean save(Context c, List<Note> notes) {
        try {
            JSONArray a = new JSONArray();
            for (int i = 0; i < notes.size() && i < MAX_NOTES; i++) {
                Note n = notes.get(i);
                a.put(new JSONObject().put("id", n.id).put("text", n.text).put("from", n.from).put("at", n.at));
            }
            File f = file(c), tmp = new File(f.getPath() + ".tmp");
            Files.write(tmp.toPath(), new JSONObject().put("notes", a).toString(2).getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (Exception e) {
            android.util.Log.e("TVHome", "Could not save notes.json", e);
            return false;
        }
    }

    /** Adds a note at the top; the oldest drops off past MAX_NOTES. Returns false if the text is empty. */
    static synchronized boolean add(Context c, String text, String from) {
        text = clean(text, MAX_TEXT);
        if (text.isEmpty()) return false;
        List<Note> notes = load(c);
        notes.add(0, new Note(Long.toString(System.currentTimeMillis(), 36) + Integer.toString(new java.security.SecureRandom().nextInt(1296), 36),
                text, clean(from, MAX_FROM), System.currentTimeMillis()));
        while (notes.size() > MAX_NOTES) notes.remove(notes.size() - 1);
        return save(c, notes);
    }

    static synchronized boolean edit(Context c, String id, String text, String from) {
        text = clean(text, MAX_TEXT);
        if (text.isEmpty()) return false;
        List<Note> notes = load(c);
        for (int i = 0; i < notes.size(); i++) {
            if (notes.get(i).id.equals(id)) {
                notes.set(i, new Note(id, text, clean(from, MAX_FROM), notes.get(i).at));
                return save(c, notes);
            }
        }
        return false;
    }

    static synchronized boolean delete(Context c, String id) {
        List<Note> notes = load(c);
        for (int i = 0; i < notes.size(); i++) if (notes.get(i).id.equals(id)) { notes.remove(i); return save(c, notes); }
        return false;
    }

    /** Trims, drops control characters (new lines are kept, at most 2 in a row) and caps the length by characters. */
    static String clean(String s, int max) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        int nl = 0;
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i);
            i += Character.charCount(cp);
            if (cp == '\r') continue;
            if (cp == '\n') { if (++nl <= 2) b.append('\n'); continue; }
            if (Character.isISOControl(cp)) continue;
            // format characters (right-to-left overrides, zero-width marks) could disguise text; keep only the emoji joiner
            if (Character.getType(cp) == Character.FORMAT && cp != 0x200D) continue;
            if (cp == ' ' || cp == '\t') { b.appendCodePoint(cp); continue; } // spaces don't break a run of blank lines
            nl = 0;
            b.appendCodePoint(cp);
        }
        String t = b.toString().trim();
        if (t.codePointCount(0, t.length()) > max) t = t.substring(0, t.offsetByCodePoints(0, max)).trim();
        return t;
    }

    /** Look ids where the note card is switched off (config.json "notes_off"). */
    static Set<String> off(Context c) {
        Set<String> out = new HashSet<>();
        try {
            File f = new File(Config.dir(c), "config.json");
            if (!f.exists()) return out;
            JSONArray a = Config.readJson(f).optJSONArray("notes_off");
            if (a != null) for (int i = 0; i < a.length(); i++) out.add(a.optString(i));
        } catch (Exception e) {
            android.util.Log.w("TVHome", "notes_off in config.json: " + e);
        }
        return out;
    }

    static boolean setOff(Context c, Set<String> off) {
        return Config.edit(c, o -> o.put("notes_off", new JSONArray(new ArrayList<>(off))));
    }

    /** "just now", "5 min ago", "3 h ago", "2 days ago". */
    static String ago(long at) {
        long m = Math.max(0, (System.currentTimeMillis() - at) / 60000);
        if (m < 1) return "just now";
        if (m < 60) return m + " min ago";
        if (m < 60 * 24) return (m / 60) + " h ago";
        long d = m / (60 * 24);
        return d == 1 ? "yesterday" : d + " days ago";
    }
}
