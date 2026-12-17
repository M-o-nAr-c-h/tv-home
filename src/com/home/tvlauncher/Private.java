package com.home.tvlauncher;

import android.content.Context;
import android.os.Build;

import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

/**
 * Where the family's own data lives. On Android 9 and 10 any app with storage permission can read and change the
 * app's folder on shared storage, so there the notes, to-dos, the push link and the before-restore copies are kept
 * in the app's private storage instead (moved there once). From Android 11 the shared folder is closed to other
 * apps, and everything stays where it always was, so the kit can reach it.
 */
final class Private {
    private Private() { }

    /** The family's files that move (config.json, with the look, town and app list, stays for the kit). */
    static final String NOTES = "notes.json", TODO = "todo.json", PUSH = "push.json";
    /** Written once the push link was handled the first time: a push link that turns up in config.json after
     *  that was put there by someone else (another app), so it is removed, not used. */
    static final String MOVED_MARK = "moved-to-private";

    /** Whether this Android version keeps the family's files private (pure, tested). */
    static boolean used(int sdk) { return sdk < 30; }

    static boolean used() { return used(Build.VERSION.SDK_INT); }

    /**
     * What to do with a shared notes, to-do or before-restore file (pure, tested): "keep" when there is none;
     * "move" it into private storage when private storage has none (the first time, or files pushed back after a
     * reinstall); "drop" it (delete) when private storage already has its own, which always wins.
     */
    static String plan(boolean shared, boolean mine) {
        if (!shared) return "keep";
        return mine ? "drop" : "move";
    }

    /**
     * What to do with a push link found in config.json (pure, tested): "keep" when there is none; "move" it only
     * the very first time and only when there is no private one; otherwise "drop" it from config.json.
     */
    static String pushPlan(boolean movedBefore, boolean inConfig, boolean mine) {
        if (!inConfig) return "keep";
        return movedBefore || mine ? "drop" : "move";
    }

    /** Names whose copy failed in this process: those are still read from the shared folder, so nothing is lost. */
    private static final Set<String> failed = new HashSet<>();
    /** The push link couldn't be taken out of config.json in this process: read it from there until it can. */
    private static volatile boolean pushInConfig = false;
    private static volatile boolean ready = false;

    /** Whether the push link is still read from config.json in this process (its move failed). */
    static boolean pushStillShared() { return pushInConfig; }

    /** The push link was just saved in private storage (or switched off): config.json no longer counts. */
    static void pushSaved() { pushInConfig = false; }

    /** The folder the family's files live in on this TV. */
    static File dir(Context c) {
        ensure(c);
        return used() ? c.getFilesDir() : Config.dir(c);
    }

    /** One of the family's files (notes, to-dos, push link), after the one-time move. */
    static File file(Context c, String name) {
        ensure(c);
        if (!used()) return new File(Config.dir(c), name);
        synchronized (failed) {
            if (failed.contains(name)) return new File(Config.dir(c), name);
        }
        return new File(c.getFilesDir(), name);
    }

    /**
     * Moves the family's files out of the shared folder (Android 9 and 10 only), once per process. Lock order:
     * Private.class first, then FILE_LOCK (Config.edit inside). Callers may hold the notes or to-do lock; a restore
     * calls this (Private.dir) before it takes FILE_LOCK and those locks, so by then this has finished.
     */
    static void ensure(Context c) {
        if (ready || !used()) return;
        synchronized (Private.class) {
            if (ready) return;
            File shared = Config.dir(c), mine = c.getFilesDir();
            // shared storage not there right now: try again on the next use rather than decide anything
            if (shared.getAbsoluteFile().equals(mine.getAbsoluteFile())) return;
            for (String n : new String[]{NOTES, TODO}) move(new File(shared, n), new File(mine, n));
            File[] old = shared.listFiles((d, n) -> n.startsWith("before-restore-") && n.endsWith(".json"));
            if (old != null) {
                Arrays.sort(old);
                for (File f : old) move(f, new File(mine, f.getName()));
            }
            File mark = new File(mine, MOVED_MARK);
            boolean pushOk = movePush(c, mark.exists(), new File(shared, "config.json"), new File(mine, PUSH));
            if (pushOk && !mark.exists()) {
                try { mark.createNewFile(); } catch (Exception e) { Oops.once("marking the move to private storage", e); }
            }
            ready = true;
        }
    }

    /** One file: copied, compared byte for byte, swapped in, then the shared one deleted. */
    private static void move(File from, File to) {
        String what = plan(from.exists(), to.exists());
        if (what.equals("keep")) return;
        if (what.equals("move")) {
            try {
                File tmp = new File(to.getPath() + ".new");
                Files.copy(from.toPath(), tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
                if (!Arrays.equals(Files.readAllBytes(from.toPath()), Files.readAllBytes(tmp.toPath()))) {
                    tmp.delete();
                    throw new java.io.IOException("copy differs");
                }
                Files.move(tmp.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE);
            } catch (Exception e) {
                // not in private storage: keep using the shared file in this process, so nothing is lost
                android.util.Log.w("TVHome", "private move of " + from.getName() + ": " + e);
                synchronized (failed) { failed.add(from.getName()); }
                return;
            }
        }
        // the private copy is in place (and wins from now on): a shared file that can't be deleted is only left over
        if (!from.delete() && from.exists()) android.util.Log.w("TVHome", "couldn't delete shared " + from.getName());
    }
    /** The push link: taken out of config.json; kept in private push.json only the first time. */
    private static boolean movePush(Context c, boolean before, File cfg, File to) {
        if (!cfg.exists()) return true;
        String what = "keep";
        try {
            JSONObject p = Config.readJson(cfg).optJSONObject("push");
            what = pushPlan(before, p != null, to.exists());
            if (what.equals("keep")) return true;
            if (what.equals("move")) {
                File tmp = new File(to.getPath() + ".new");
                Files.write(tmp.toPath(), new JSONObject().put("push", p).toString(2).getBytes(StandardCharsets.UTF_8));
                Files.move(tmp.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE);
            }
            return Config.edit(c, o -> o.remove("push"));
        } catch (Exception e) {
            android.util.Log.w("TVHome", "private move of the push link: " + e);
            // the family's own link (first time) that couldn't be moved: keep using it from config.json for now;
            // a link that turned up later is never used
            if (what.equals("move") && !to.exists()) pushInConfig = true;
            return false;
        }
    }
}
