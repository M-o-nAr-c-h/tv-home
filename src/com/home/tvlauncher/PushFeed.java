package com.home.tvlauncher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.Locale;

/**
 * Notes and to-dos pushed from anywhere through an ntfy topic (config.json "push": {"server", "topic", "token"}; off
 * when there is no topic; "token" is optional, an ntfy access token for a topic only its holders may read). The family sends from the free ntfy phone app: "todo: buy milk" adds a to-do, "done: milk" ticks it,
 * anything else becomes a note; the message title becomes who it's from / for. The TV only listens (one long-lived
 * HTTPS stream from the launcher's always-on service), reconnects with back-off, and never runs anything it receives.
 */
final class PushFeed {
    static final String DEFAULT_SERVER = "https://ntfy.sh";
    /** At most this many messages an hour are taken, so a flood can't fill the list. */
    static final int MAX_PER_HOUR = 30;
    private static final int MAX_LINE = 16 * 1024;

    /** What arrived, for the home screen's pop-up. */
    interface Listener { void arrived(String kind, String text, String who); }
    static final String NOTE = "note", TODO = "todo", DONE = "done";

    /** Set by the home screen while it is showing (main thread): card refresh and pop-up. */
    static volatile Listener listener;
    /** Set by Settings > Notes / To-do while open, so its list updates too. */
    static volatile Listener pageListener;

    private static volatile Thread thread;
    private static volatile boolean running;
    private static volatile HttpURLConnection open;
    private static final ArrayDeque<Long> recent = new ArrayDeque<>();
    /** Made on first use, so the pure helpers above can be tested without Android. */
    private static final class Ui { static final Handler H = new Handler(Looper.getMainLooper()); }

    private PushFeed() { }

    /**
     * {server, topic, token} from the settings, or null when push is off (pure, tested). The server must be https
     * (else ntfy.sh); the token is "" when there is none or it doesn't look like one.
     */
    static String[] clean(String server, String topic, String token) {
        String t = topic == null ? "" : topic.trim();
        if (!t.matches("[A-Za-z0-9_-]{12,64}")) return null;
        String srv = server == null ? DEFAULT_SERVER : server.trim();
        if (!srv.startsWith("https://")) srv = DEFAULT_SERVER; // never plain http over the internet
        while (srv.endsWith("/")) srv = srv.substring(0, srv.length() - 1);
        String k = token == null ? "" : token.trim();
        if (!k.matches("[A-Za-z0-9_-]{8,128}")) k = "";
        return new String[]{srv, t, k};
    }

    /** The Authorization header for a token, or null without one (pure, tested). */
    static String auth(String token) { return token == null || token.isEmpty() ? null : "Bearer " + token; }

    /** {server, topic, token}, or null when push is off. */
    static String[] settings(Context c) {
        try {
            // Android 9 and 10: only the private push.json counts (other apps can edit config.json there)
            File f = Private.used() && !pushShared(c) ? Private.file(c, Private.PUSH) : new File(Config.dir(c), "config.json");
            if (!f.exists()) return null;
            JSONObject p = Config.readJson(f).optJSONObject("push");
            if (p == null) return null;
            return clean(p.optString("server", DEFAULT_SERVER), p.optString("topic"), p.optString("token"));
        } catch (Exception e) {
            android.util.Log.w("TVHome", "push in config.json: " + e);
            return null;
        }
    }

    /**
     * Switches push on with a new long random topic, or off ({@code on} false). When it is on already, this gives it a
     * new topic: the old address stops working. The server and access token stay. Returns the settings, or null.
     */
    static String[] setOn(Context c, boolean on) {
        final String[] was = settings(c);
        boolean saved = Private.used() ? savePrivate(c, on, was) : Config.edit(c, o -> {
            if (on) {
                o.put("push", newLink(was));
            } else {
                o.remove("push");
            }
        });
        // only messages sent from now on count
        if (saved) c.getSharedPreferences("state", Context.MODE_PRIVATE).edit().remove("push_last").putLong("push_since", System.currentTimeMillis() / 1000).apply();
        restart(c);
        return settings(c);
    }

    private static boolean pushShared(Context c) { Private.ensure(c); return Private.pushStillShared(); }

    /** Android 9 and 10: the push link in private push.json (written whole, then swapped in). */
    private static boolean savePrivate(Context c, boolean on, String[] was) {
        File f = Private.file(c, Private.PUSH);
        try {
            if (Private.pushStillShared()) Config.edit(c, o -> o.remove("push")); // an old link left in config.json
            if (!on) {
                boolean gone = !f.exists() || f.delete();
                if (gone) Private.pushSaved();
                return gone;
            }
            File tmp = new File(f.getPath() + ".new");
            Files.write(tmp.toPath(), new JSONObject().put("push", newLink(was)).toString(2).getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            Private.pushSaved();
            return true;
        } catch (Exception e) {
            android.util.Log.w("TVHome", "push link: " + e);
            return false;
        }
    }

    /** A new push link with a long random topic: on the server and with the token of {@code was}, if any. */
    private static JSONObject newLink(String[] was) throws org.json.JSONException {
        String alphabet = "abcdefghijkmnpqrstuvwxyz23456789";
        SecureRandom r = new SecureRandom();
        StringBuilder t = new StringBuilder("mnr-");
        for (int i = 0; i < 22; i++) t.append(alphabet.charAt(r.nextInt(alphabet.length())));
        JSONObject o = new JSONObject().put("server", was != null ? was[0] : DEFAULT_SERVER).put("topic", t.toString());
        if (was != null && !was[2].isEmpty()) o.put("token", was[2]);
        return o;
    }

    static synchronized void start(Context c) {
        if (thread != null || settings(c) == null) return;
        final Context app = c.getApplicationContext();
        running = true;
        thread = new Thread(() -> loop(app), "push-feed");
        thread.setDaemon(true);
        thread.start();
    }

    static synchronized void stop() {
        running = false;
        final HttpURLConnection h = open;
        open = null;
        // closing the stream may touch the network, so never on the main thread
        if (h != null) new Thread(() -> { try { h.disconnect(); } catch (Exception ignored) { } }, "push-close").start();
        if (thread != null) thread.interrupt();
        thread = null;
    }

    static void restart(Context c) { stop(); start(c); }

    static boolean on() { return running; }

    private static void loop(Context c) {
        Thread me = Thread.currentThread();
        try {
            run(c, me);
        } catch (RuntimeException | StackOverflowError | OutOfMemoryError e) {
            // this thread runs in the same process as the Home button service: an error here must not end it
            android.util.Log.w("TVHome", "push feed stopped: " + e);
        } finally {
            // however it ends (push switched off, an error), leave a clean state so start() can begin again
            synchronized (PushFeed.class) {
                if (thread == me) { thread = null; running = false; }
            }
        }
    }

    private static void run(Context c, Thread me) {
        long wait = 5000;
        while (running && thread == me) {
            String[] s = settings(c);
            if (s == null) break;
            SharedPreferences p = c.getSharedPreferences("state", Context.MODE_PRIVATE);
            String last = p.getString("push_last", null);
            String since = last != null ? last : Long.toString(p.getLong("push_since", System.currentTimeMillis() / 1000));
            HttpURLConnection h = null;
            try {
                h = (HttpURLConnection) new URL(s[0] + "/" + s[1] + "/json?since=" + since).openConnection();
                h.setConnectTimeout(15000);
                h.setReadTimeout(120000); // ntfy sends a keepalive about every 45 s
                h.setInstanceFollowRedirects(false); // the token goes only to the server set up, never on to another one
                h.setRequestProperty("User-Agent", "tv-launcher");
                String a = auth(s[2]); // never logged
                if (a != null) h.setRequestProperty("Authorization", a);
                synchronized (PushFeed.class) {
                    if (thread != me || !running) break; // stopped while connecting
                    open = h;
                }
                if (h.getResponseCode() != 200) throw new java.io.IOException("HTTP " + h.getResponseCode());
                BufferedReader in = new BufferedReader(new InputStreamReader(h.getInputStream(), StandardCharsets.UTF_8));
                for (String line; running && thread == me && (line = Lines.read(in, MAX_LINE)) != null; ) {
                    if (line == Lines.TOO_LONG) continue;
                    JSONObject o;
                    try { o = new JSONObject(line); } catch (Exception | StackOverflowError bad) { continue; }
                    wait = 5000; // real data from the server: reset the back-off
                    if (!"message".equals(o.optString("event"))) continue;
                    String id = o.optString("id");
                    if (!id.matches("[A-Za-z0-9]{1,32}")) continue;
                    p.edit().putString("push_last", id).apply();
                    take(c, o.optString("message"), o.optString("title"));
                }
            } catch (Exception e) {
                if (running) android.util.Log.w("TVHome", "push feed: " + e.getMessage());
            } finally {
                synchronized (PushFeed.class) { if (open == h) open = null; }
                if (h != null) try { h.disconnect(); } catch (Exception ignored) { }
            }
            if (!running || thread != me) break;
            try { Thread.sleep(wait); } catch (InterruptedException stopped) { break; }
            wait = Math.min(wait * 2, 5 * 60 * 1000L); // back off up to 5 minutes
        }
    }

    /** One message: a to-do, a tick, or a note. */
    static void take(Context c, String message, String title) {
        if (message == null || message.trim().isEmpty() || message.length() > 2000) return;
        synchronized (recent) {
            long now = System.currentTimeMillis();
            while (!recent.isEmpty() && now - recent.peekFirst() > 3600_000L) recent.pollFirst();
            if (recent.size() >= MAX_PER_HOUR) { android.util.Log.w("TVHome", "push feed: over " + MAX_PER_HOUR + "/hour, skipped"); return; }
            recent.addLast(now);
        }
        String m = message.trim(), low = m.toLowerCase(Locale.ROOT);
        String who = NotesStore.clean(title, NotesStore.MAX_FROM);
        String kind, text;
        if (low.startsWith("todo:") || low.startsWith("to-do:") || low.startsWith("to do:")) {
            text = m.substring(m.indexOf(':') + 1).trim();
            if (!TodoStore.add(c, text, who)) return;
            kind = TODO;
        } else if (low.startsWith("done:")) {
            String want = m.substring(5).trim().toLowerCase(Locale.ROOT);
            if (want.isEmpty()) return;
            TodoStore.Item hit = TodoStore.match(TodoStore.load(c), want);
            if (hit == null || !TodoStore.setDone(c, hit.id, true)) return;
            kind = DONE;
            text = hit.text;
        } else {
            if (!NotesStore.add(c, m, who)) return;
            kind = NOTE;
            text = NotesStore.clean(m, NotesStore.MAX_TEXT);
        }
        final String k = kind, t = NotesStore.clean(text, 200), w = who;
        Ui.H.post(() -> {
            Listener l = listener, p = pageListener;
            if (l != null) l.arrived(k, t, w);
            if (p != null) p.arrived(k, t, w);
        });
    }
}
