package com.home.tvlauncher;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * The family to-do list, kept only on the TV in todo.json next to config.json, in the order items were added.
 * A ticked item stays (crossed out) for the rest of that day and is dropped from midnight on. Which looks show it
 * follows the note card's switch (config.json "notes_off").
 */
final class TodoStore {
    static final int MAX_ITEMS = 20, MAX_TEXT = 120, MAX_FOR = 30;

    static final class Item {
        final String id, text, who;
        final long at;
        /** When it was ticked, or 0 while it is still to do. */
        final long doneAt;
        Item(String id, String text, String who, long at, long doneAt) {
            this.id = id; this.text = text; this.who = who; this.at = at; this.doneAt = doneAt;
        }
        boolean done() { return doneAt > 0; }
    }

    private TodoStore() { }

    static File file(Context c) { return Private.file(c, Private.TODO); }

    /** Midnight at the start of today, local time. */
    static long today() {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 0);
        k.set(Calendar.MINUTE, 0);
        k.set(Calendar.SECOND, 0);
        k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }

    /** The list, without items ticked before today. */
    static synchronized List<Item> load(Context c) {
        List<Item> out = new ArrayList<>();
        long since = today();
        try {
            File f = file(c);
            if (!f.exists()) return out;
            JSONArray a = Config.readJson(f).optJSONArray("items");
            if (a == null) return out;
            for (int i = 0; i < a.length() && out.size() < MAX_ITEMS; i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                String text = NotesStore.clean(o.optString("text"), MAX_TEXT).replace('\n', ' ');
                long doneAt = Math.max(0, o.optLong("done"));
                if (text.isEmpty() || (doneAt > 0 && doneAt < since)) continue;
                out.add(new Item(o.optString("id"), text, NotesStore.clean(o.optString("for"), MAX_FOR).replace('\n', ' '),
                        o.optLong("at"), doneAt));
            }
        } catch (Exception e) {
            android.util.Log.w("TVHome", "todo.json: " + e);
        }
        return out;
    }

    static synchronized boolean save(Context c, List<Item> items) {
        try {
            JSONArray a = new JSONArray();
            for (int i = 0; i < items.size() && i < MAX_ITEMS; i++) {
                Item n = items.get(i);
                a.put(new JSONObject().put("id", n.id).put("text", n.text).put("for", n.who).put("at", n.at).put("done", n.doneAt));
            }
            File f = file(c), tmp = new File(f.getPath() + ".tmp");
            Files.write(tmp.toPath(), new JSONObject().put("items", a).toString(2).getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (Exception e) {
            android.util.Log.e("TVHome", "Could not save todo.json", e);
            return false;
        }
    }

    /** Adds an item at the end. Returns false if the text is empty or the list is full. */
    static synchronized boolean add(Context c, String text, String who) {
        text = NotesStore.clean(text, MAX_TEXT).replace('\n', ' ');
        if (text.isEmpty()) return false;
        List<Item> items = load(c);
        if (items.size() >= MAX_ITEMS) return false;
        items.add(new Item(Long.toString(System.currentTimeMillis(), 36) + Integer.toString(new java.security.SecureRandom().nextInt(1296), 36),
                text, NotesStore.clean(who, MAX_FOR).replace('\n', ' '), System.currentTimeMillis(), 0));
        return save(c, items);
    }

    static synchronized boolean edit(Context c, String id, String text, String who) {
        text = NotesStore.clean(text, MAX_TEXT).replace('\n', ' ');
        if (text.isEmpty()) return false;
        List<Item> items = load(c);
        for (int i = 0; i < items.size(); i++) {
            Item n = items.get(i);
            if (n.id.equals(id)) {
                items.set(i, new Item(id, text, NotesStore.clean(who, MAX_FOR).replace('\n', ' '), n.at, n.doneAt));
                return save(c, items);
            }
        }
        return false;
    }

    /** Ticks or unticks an item. */
    static synchronized boolean setDone(Context c, String id, boolean done) {
        List<Item> items = load(c);
        for (int i = 0; i < items.size(); i++) {
            Item n = items.get(i);
            if (n.id.equals(id)) {
                items.set(i, new Item(n.id, n.text, n.who, n.at, done ? System.currentTimeMillis() : 0));
                return save(c, items);
            }
        }
        return false;
    }

    static synchronized boolean delete(Context c, String id) {
        List<Item> items = load(c);
        for (int i = 0; i < items.size(); i++) if (items.get(i).id.equals(id)) { items.remove(i); return save(c, items); }
        return false;
    }

    /** The open item whose text is exactly {@code want} (any case); else the one open item that contains it
     *  (3+ characters). Null when nothing or several match: never a guess between several. */
    static Item match(List<Item> items, String want) {
        if (want == null) return null;
        want = want.trim().toLowerCase(java.util.Locale.ROOT);
        if (want.isEmpty()) return null;
        Item part = null;
        int parts = 0;
        for (Item i : items) {
            if (i.done()) continue;
            String have = i.text.toLowerCase(java.util.Locale.ROOT);
            if (have.equals(want)) return i;
            if (want.length() >= 3 && have.contains(want)) { part = i; parts++; }
        }
        return parts == 1 ? part : null;
    }

    /** How many are still to do. */
    static int left(List<Item> items) {
        int n = 0;
        for (Item i : items) if (!i.done()) n++;
        return n;
    }
}
