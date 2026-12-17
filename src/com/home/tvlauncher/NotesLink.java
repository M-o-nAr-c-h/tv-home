package com.home.tvlauncher;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;

/**
 * The phone link for Notes: a tiny web page on the home network, on only while Settings > Notes is open
 * (and never longer than {@link #MAX_ON_MS}). Every request for notes needs the code shown on the TV; after
 * {@link #MAX_WRONG} wrong codes the link switches itself off. It answers only addresses on the local network,
 * only for its own address as Host (no DNS rebinding), up to {@link #WORKERS} phones at once, with small size and
 * time limits (the request's head within {@link #HEAD_MS}, all of it within {@link #REQUEST_MS}).
 */
final class NotesLink {
    static final int PORT = 8790, MAX_WRONG = 5, MAX_BODY = 4096;
    /** A phone on the home network sends its request line and headers at once: a connection that hasn't within
     *  this time (a browser's spare, silent connection, or a stuck one) is closed, so it frees its worker soon. */
    static final long HEAD_MS = 2000;
    /** The whole request, body included. */
    static final long REQUEST_MS = 10000;

    /**
     * Whether a request's code is checked and, when wrong, counted (pure, tested). A browser only lets the TV's own
     * page send the X-Code header, and marks requests from other websites with Sec-Fetch-Site; those, and requests
     * without a code, are refused without counting.
     */
    static boolean counts(String given, String fetchSite) {
        if (given == null) return false;
        return fetchSite == null || fetchSite.equals("same-origin") || fetchSite.equals("none");
    }

    /** Wrong codes so far in this opening of the link, after one more request: only wrong ones count. */
    static int counted(int wrongSoFar, boolean right) { return right ? wrongSoFar : wrongSoFar + 1; }

    /** Counts one code in place, safely when phones ask at the same time; returns the count now (tested). */
    static int count(java.util.concurrent.atomic.AtomicInteger wrongSoFar, boolean right) {
        return right ? wrongSoFar.get() : wrongSoFar.incrementAndGet();
    }

    /** Phones served at once, and how many more may wait; past that a connection is closed straight away. */
    static final int WORKERS = 3, WAITING = 6;

    /** The pool that serves phones, so one slow phone can't hold up the others (plain Java, tested). */
    static java.util.concurrent.ThreadPoolExecutor newPool() {
        java.util.concurrent.ThreadPoolExecutor p = new java.util.concurrent.ThreadPoolExecutor(WORKERS, WORKERS,
                30, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.ArrayBlockingQueue<>(WAITING), r -> {
                    Thread t = new Thread(r, "notes-link-phone");
                    t.setDaemon(true);
                    return t;
                }, new java.util.concurrent.ThreadPoolExecutor.AbortPolicy());
        p.allowCoreThreadTimeOut(true);
        return p;
    }
    static final long MAX_ON_MS = 15 * 60 * 1000L;

    interface Listener { void changed(); }

    private final Context app;
    private final Listener listener;
    private ServerSocket server;
    private Thread thread;
    private volatile boolean running;
    /** This opening of the link; a phone's request keeps the one it arrived under, so a request still running
     *  after the link was stopped or restarted never sees the new code or count, and can't stop the new link. */
    private Opening opening;
    private java.util.concurrent.ThreadPoolExecutor pool;

    /** One opening of the link: its code, its own address and its own wrong-code count. */
    static final class Opening {
        final String code, self;
        final java.util.concurrent.atomic.AtomicInteger wrong = new java.util.concurrent.atomic.AtomicInteger();
        volatile boolean open = true;
        Opening(String code, String self) { this.code = code; this.self = self; }
    }

    /** Whether a request that arrived under {@code asking} may stop the link that is open now (pure, tested). */
    static boolean owns(Opening current, Opening asking) { return asking != null && current == asking && asking.open; }
    volatile String code, address, stopReason;
    volatile long offAt;

    NotesLink(Context c, Listener l, Runnable onAsk) { app = c.getApplicationContext(); listener = l; this.onAsk = onAsk; }

    boolean running() { return running; }

    // ---- a restore from a phone waits for a yes on the TV ----

    /** How long a phone's restore waits for an answer on the TV. */
    static final long ASK_MS = 2 * 60 * 1000L;

    /** A restore a phone sent (already checked), waiting for the TV's answer. The phone asks for {@link #state}. */
    static final class Asked {
        final Backup.Checked backup;
        final long until;
        /** waiting, applying, done, failed or refused. */
        volatile String state = "waiting", error;
        Asked(Backup.Checked backup, long until) { this.backup = backup; this.until = until; }
    }

    /** What the phone is told at {@code now} (pure, tested): a restore nobody answered in time has expired. */
    static String state(String state, long until, long now) {
        return "waiting".equals(state) && now > until ? "expired" : state;
    }

    /** Whether a restore in this state still holds the TV, so a second one is refused (pure, tested). */
    static boolean busy(String state) { return "waiting".equals(state) || "applying".equals(state); }

    private volatile Asked asked;
    private final Runnable onAsk;

    /** The restore waiting for the TV's answer, or null. */
    Asked asked() {
        Asked a = asked;
        return a != null && "waiting".equals(state(a.state, a.until, System.currentTimeMillis())) ? a : null;
    }

    /** The TV's answer: yes puts the backup in (in the background), no leaves everything as it is. */
    void answer(Asked a, boolean yes) {
        synchronized (this) {
            if (a == null || a != asked || !"waiting".equals(state(a.state, a.until, System.currentTimeMillis()))) return;
            a.state = yes ? "applying" : "refused";
        }
        if (!yes) { changed(); return; }
        new Thread(() -> {
            String err = Backup.apply(app, a.backup);
            a.error = err;
            a.state = err == null ? "done" : "failed";
            changed();
        }, "notes-link-restore").start();
    }

    /** How long a paused link keeps its code: back on the page within this time, a phone that was connected
     *  (voice input or the screensaver covered Notes for a moment) carries on without a new code. */
    static final long KEEP_MS = 5 * 60 * 1000L;

    /** Whether a link paused at {@code pausedAt} reopens with its old code at {@code now}: only soon after, and never
     *  past its own 15-minute end (pure, tested). 0 means it wasn't paused while on. */
    static boolean keeps(long pausedAt, long offAt, long now) {
        return pausedAt > 0 && now >= pausedAt && now - pausedAt <= KEEP_MS && now < offAt;
    }

    /** What pause() kept of the last opening: its code, end time and wrong-code count. */
    private String keptCode;
    private long keptAt, keptOffAt;
    private int keptWrong;

    /** Switches the link off when the page is left, keeping its code for {@link #KEEP_MS} in case it comes back. */
    synchronized void pause(String reason) {
        if (running && opening != null) {
            keptCode = code; keptOffAt = offAt; keptWrong = opening.wrong.get(); keptAt = System.currentTimeMillis();
        } else keptAt = 0; // already off (15 minutes, wrong codes): coming back gives a fresh code
        stop(reason);
    }

    /** Back on the page: the kept code if it was paused a moment ago, else a fresh one. */
    synchronized boolean reopen() {
        long at = keptAt;
        keptAt = 0;
        if (!keeps(at, keptOffAt, System.currentTimeMillis())) return start();
        return open(keptCode, keptOffAt, keptWrong);
    }

    /** Starts with a fresh code; false (and stopReason set) if there is no home-network address. */
    synchronized boolean start() {
        keptAt = 0;
        // a fresh code is a fresh start: a phone with it can't read how an earlier restore went (one still being
        // put in is kept until it finishes)
        Asked a = asked;
        if (a != null && !"applying".equals(a.state)) asked = null;
        return open(String.format(Locale.ROOT, "%06d", new SecureRandom().nextInt(1000000)),
                System.currentTimeMillis() + MAX_ON_MS, 0);
    }

    private synchronized boolean open(String useCode, long useOffAt, int wrongSoFar) {
        stop(null);
        InetAddress ip = lanAddress(app);
        if (ip == null) { stopReason = "The TV isn't on a home network."; return false; }
        try {
            server = new ServerSocket();
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress(ip, PORT), 4);
            server.setSoTimeout(1000); // wake every second, so the 15-minute limit is kept even when nobody connects
        } catch (Exception e) {
            android.util.Log.w("TVHome", "notes link: " + e);
            stopReason = "Couldn't open the link. Try again in a minute, or restart the TV.";
            return false;
        }
        code = useCode;
        address = "http://" + ip.getHostAddress() + ":" + PORT;
        opening = new Opening(code, address.substring("http://".length()));
        opening.wrong.set(wrongSoFar); // a kept code keeps its wrong-code count too
        stopReason = null;
        pool = newPool();
        offAt = useOffAt;
        running = true;
        final ServerSocket s = server;
        final java.util.concurrent.ThreadPoolExecutor phones = pool;
        final Opening op = opening;
        thread = new Thread(() -> loop(s, phones, op), "notes-link");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    synchronized void stop(String reason) {
        boolean was = running;
        running = false;
        if (server != null) try { server.close(); } catch (Exception ignored) { }
        server = null;
        if (pool != null) pool.shutdown(); // phones being answered finish (each has 10 seconds at most)
        pool = null;
        if (opening != null) opening.open = false; // requests still running answer nothing more
        opening = null;
        // a restore nobody answered is dropped with the link; one being put in, or done, is kept, so a phone that
        // comes back to the same code still learns how it went
        Asked a = asked;
        if (a != null && "waiting".equals(a.state)) { a.state = "refused"; asked = null; }
        code = null;
        if (was) stopReason = reason;
    }

    /** Stops the link only if it is still the opening {@code asking} belongs to. */
    private synchronized boolean stopIfOwn(Opening asking, String reason) {
        if (!owns(opening, asking)) return false;
        stop(reason);
        return true;
    }

    /** Whether a link's accept loop still owns its socket: a closed one means it was stopped or a newer start()
     *  took over, so an error from it is expected and not logged (pure, tested). */
    static boolean listening(boolean running, boolean closed) { return running && !closed; }

    private void loop(ServerSocket s, java.util.concurrent.ThreadPoolExecutor phones, Opening op) {
        while (listening(running, s.isClosed())) {
            if (System.currentTimeMillis() > offAt) { if (stopIfOwn(op, "Switched off after 15 minutes.")) changed(); return; }
            Socket c;
            try {
                c = s.accept();
            } catch (java.net.SocketTimeoutException idle) {
                continue; // no one connected this second
            } catch (Exception e) {
                if (!listening(running, s.isClosed())) return; // stopped or restarted: nothing went wrong
                Oops.once("notes link: accepting a phone", e);
                try { Thread.sleep(100); } catch (InterruptedException stop) { return; } // never spin on a lasting error
                continue;
            }
            final long at = System.currentTimeMillis(); // the phone's time limits count from here, queue included
            InetAddress from = c.getInetAddress();
            if (!(from.isSiteLocalAddress() || from.isLinkLocalAddress() || from.isLoopbackAddress())) { close(c); continue; }
            try {
                phones.execute(() -> serve(c, op, at));
            } catch (java.util.concurrent.RejectedExecutionException busy) {
                close(c); // too many at once (or the link just stopped): this phone can try again
            }
        }
    }

    /** Answers one phone on a pool thread; one bad request closes its connection, not the app. */
    private void serve(Socket c, Opening op, long at) {
        try (Socket sc = c) {
            sc.setSoTimeout(5000);
            handle(sc, op, at);
        } catch (Exception | StackOverflowError e) {
            // nothing to tell: the phone sees its connection close
        }
    }

    private static void close(Socket c) {
        try { c.close(); } catch (Exception ignored) { }
    }

    private void changed() { if (listener != null) listener.changed(); }

    // ---- HTTP ----

    /** For the tests: a link with no app behind it, which can answer only before any notes are read or changed. */
    NotesLink() { app = null; listener = null; onAsk = null; }

    /** Package-private for the tests, which run it on a loopback socket. */
    void handle(Socket c, Opening op, long acceptedAt) throws Exception {
        InputStream raw = c.getInputStream(); // unbuffered, so the head and body readers don't lose bytes between them
        // the head's 2 seconds count from when the phone connected (a silent one that queued is let go at once);
        // the whole request's 10 seconds from now, so a large restore that had to queue still has its full time
        String head = readHeadBy(raw, acceptedAt + HEAD_MS, c);
        InputStream in = new Deadline(raw, System.currentTimeMillis() + REQUEST_MS, c);
        if (head == null) return;
        String[] lines = head.split("\r\n");
        String[] first = lines[0].split(" ");
        if (first.length < 3) { send(c, 400, "text/plain", "Bad request"); return; }
        String method = first[0], path = first[1];
        String host = null, given = null, site = null;
        int length = 0;
        for (int i = 1; i < lines.length; i++) {
            int k = lines[i].indexOf(':');
            if (k <= 0) continue;
            String name = lines[i].substring(0, k).trim().toLowerCase(Locale.ROOT), v = lines[i].substring(k + 1).trim();
            if (name.equals("host")) host = v;
            else if (name.equals("x-code")) given = v;
            else if (name.equals("sec-fetch-site")) site = v.toLowerCase(Locale.ROOT);
            else if (name.equals("content-length")) try { length = Integer.parseInt(v); } catch (NumberFormatException e) { length = -1; }
        }
        if (!op.open) return; // the link was stopped while this phone waited: it just sees the connection close
        String self = op.self;
        if (host == null || !host.equals(self)) { send(c, 421, "text/plain", "Wrong host"); return; }
        boolean restore = path.equals("/api/restore"), backup = path.equals("/api/backup"), settings = path.equals("/api/settings");
        int max = restore ? Backup.MAX_BYTES : settings ? PhoneSettings.MAX_BODY : MAX_BODY;
        if (length < 0 || length > max) { send(c, 413, "text/plain", "Too large"); return; }

        if (method.equals("GET") && (path.equals("/") || path.equals("/index.html"))) { send(c, 200, "text/html; charset=utf-8", raw(R.raw.notes_page)); return; }
        if (method.equals("GET") && path.equals("/app.js")) { send(c, 200, "text/javascript; charset=utf-8", raw(R.raw.notes_app_js)); return; }
        if (method.equals("GET") && path.equals("/app.css")) { send(c, 200, "text/css; charset=utf-8", raw(R.raw.notes_app_css)); return; }
        boolean todo = path.equals("/api/todo");
        if (!todo && !backup && !restore && !settings && !path.equals("/api/notes")) { send(c, 404, "text/plain", "Not found"); return; }
        if (!method.equals("GET") && !method.equals("POST")) { send(c, 405, "text/plain", "Method not allowed"); return; }

        if (!counts(given, site)) {
            // no code at all, or sent by another website open in a browser on the home Wi-Fi: refused, but not
            // counted, so a web page can't switch the link off for the family
            send(c, 403, "application/json", "{\"error\":\"Open this page from the address on the TV.\"}");
            return;
        }
        boolean right = false;
        int w;
        // one code check at a time per opening: phones served together can't all pass the limit at once, so no
        // more than MAX_WRONG wrong codes are ever compared
        synchronized (op) {
            if (op.wrong.get() >= MAX_WRONG) w = -1;
            else {
                String expect = op.code;
                right = expect != null && given != null && java.security.MessageDigest.isEqual(
                        expect.getBytes(StandardCharsets.UTF_8), given.getBytes(StandardCharsets.UTF_8));
                // a right code doesn't clear the count: guessing can't go on while the family uses the page
                w = count(op.wrong, right);
            }
        }
        if (w < 0) {
            // the link is closing after too many wrong codes: nothing more is checked, not even a right one
            send(c, 403, "application/json", "{\"error\":\"Too many wrong codes. The link is off; open Notes or To-do on the TV again.\"}");
            return;
        }
        if (!right) {
            if (w >= MAX_WRONG) {
                if (stopIfOwn(op, "Switched off after " + MAX_WRONG + " wrong codes.")) {
                    send(c, 403, "application/json", "{\"error\":\"Too many wrong codes. The link is off; open Notes or To-do on the TV again.\"}");
                    changed();
                } else { // this phone's opening already ended; a newer link may be on with a new code
                    send(c, 403, "application/json", "{\"error\":\"The link on the TV has changed. Use the address and code shown there now.\"}");
                }
            } else {
                int left = MAX_WRONG - w;
                send(c, 403, "application/json", "{\"error\":\"That code doesn't match the one on the TV. "
                        + left + (left == 1 ? " try" : " tries") + " left.\"}");
            }
            return;
        }
        // the body is read only once the code is right, so a caller without it never gets to send one
        byte[] body = new byte[length];
        for (int got = 0; got < length; ) {
            int n = in.read(body, got, length - got);
            if (n < 0) return;
            got += n;
        }
        if (!op.open) return; // stopped while the body came in: change nothing
        if (settings) {
            if (method.equals("POST")) {
                JSONObject o;
                try { o = parse(body); }
                catch (Exception e) { send(c, 400, "application/json", "{\"error\":\"Bad request\"}"); return; }
                String error = PhoneSettings.apply(app, o);
                if (error != null) { send(c, 400, "application/json", new JSONObject().put("error", error).toString()); return; }
                changed();
            }
            send(c, 200, "application/json", PhoneSettings.state(app));
            return;
        }
        if (backup) {
            if (!method.equals("GET")) { send(c, 405, "text/plain", "Method not allowed"); return; }
            send(c, 200, "application/json", Backup.make(app));
            return;
        }
        if (restore) {
            if (method.equals("GET")) { // the phone asks how its restore is going
                Asked a = asked;
                JSONObject o = new JSONObject().put("state", a == null ? "none" : state(a.state, a.until, System.currentTimeMillis()));
                if (a != null && a.error != null) o.put("error", a.error);
                send(c, 200, "application/json", o.toString());
                return;
            }
            Backup.Checked k = Backup.read(new String(body, StandardCharsets.UTF_8));
            if (k.error != null) { send(c, 400, "application/json", new JSONObject().put("error", k.error).toString()); return; }
            // nothing is written yet: someone at the TV has to say yes (a phone on the Wi-Fi alone can't replace it all)
            synchronized (this) {
                if (!owns(opening, op)) return; // the link stopped while the file was checked: ask nothing
                Asked now = asked;
                if (now != null && busy(state(now.state, now.until, System.currentTimeMillis()))) {
                    send(c, 409, "application/json", "{\"error\":\"Another restore is waiting for an answer on the TV.\"}");
                    return;
                }
                asked = new Asked(k, System.currentTimeMillis() + ASK_MS);
            }
            if (onAsk != null) onAsk.run();
            send(c, 202, "application/json", "{\"state\":\"waiting\"}");
            return;
        }
        if (method.equals("POST")) {
            JSONObject o;
            try { o = parse(body); }
            catch (Exception e) { send(c, 400, "application/json", "{\"error\":\"Bad request\"}"); return; }
            String action = o.optString("action");
            String error = todo ? todoAction(action, o) : noteAction(action, o);
            if (error != null) { send(c, 400, "application/json", new JSONObject().put("error", error).toString()); return; }
            changed();
        }
        send(c, 200, "application/json", todo ? todoList() : list());
    }

    /** Runs a note change; returns an error message, or null when it worked. */
    private String noteAction(String action, JSONObject o) {
        switch (action) {
            case "add": return NotesStore.add(app, o.optString("text"), o.optString("from")) ? null : "Write something first.";
            case "edit": return NotesStore.edit(app, o.optString("id"), o.optString("text"), o.optString("from")) ? null : "Write something first.";
            case "delete": return NotesStore.delete(app, o.optString("id")) ? null : "That note is gone.";
            default: return "Bad request";
        }
    }

    /** Runs a to-do change; returns an error message, or null when it worked. */
    private String todoAction(String action, JSONObject o) {
        String id = o.optString("id");
        switch (action) {
            case "add":
                if (NotesStore.clean(o.optString("text"), TodoStore.MAX_TEXT).isEmpty()) return "Write something first.";
                return TodoStore.add(app, o.optString("text"), o.optString("for")) ? null
                        : "The list is full (" + TodoStore.MAX_ITEMS + " items). Delete some first.";
            case "edit":
                if (NotesStore.clean(o.optString("text"), TodoStore.MAX_TEXT).isEmpty()) return "Write something first.";
                return TodoStore.edit(app, id, o.optString("text"), o.optString("for")) ? null : "That item is gone.";
            case "done": return TodoStore.setDone(app, id, o.optBoolean("done")) ? null : "That item is gone.";
            case "delete": return TodoStore.delete(app, id) ? null : "That item is gone.";
            default: return "Bad request";
        }
    }

    private String todoList() throws Exception {
        JSONArray a = new JSONArray();
        for (TodoStore.Item n : TodoStore.load(app))
            a.put(new JSONObject().put("id", n.id).put("text", n.text).put("for", n.who).put("done", n.done()));
        return new JSONObject().put("items", a).put("max", TodoStore.MAX_ITEMS).toString();
    }

    private String list() throws Exception {
        JSONArray a = new JSONArray();
        for (NotesStore.Note n : NotesStore.load(app))
            a.put(new JSONObject().put("id", n.id).put("text", n.text).put("from", n.from).put("ago", NotesStore.ago(n.at)));
        return new JSONObject().put("notes", a).put("max", NotesStore.MAX_NOTES).toString();
    }

    /**
     * A stream that gives up once its time is over: a phone's connection gets 10 seconds in all, so a slow
     * client can't hold the link open past its 15 minutes (also used for poster downloads). With the
     * socket given, each read waits only for the time left, and once the time is up bytes already received are
     * still read (never waited for), so a phone that queued behind others isn't cut off.
     */
    static final class Deadline extends java.io.FilterInputStream {
        private final long until;
        private final Socket socket;
        Deadline(InputStream in, long until) { this(in, until, null); }
        Deadline(InputStream in, long until, Socket socket) { super(in); this.until = until; this.socket = socket; }
        /** The longest one read may wait, as when the connection was accepted. */
        static final int READ_MAX_MS = 5000;
        /** How long the next read may wait: the time left, but never more than {@link #READ_MAX_MS} (pure, tested). */
        static int readWait(int left) { return Math.min(left, READ_MAX_MS); }
        /** Milliseconds left before {@code until}, never below 0 (pure, tested). */
        static int left(long now, long until) {
            long d = until - now;
            return d <= 0 ? 0 : (int) Math.min(d, Integer.MAX_VALUE);
        }
        /** Whether a read may go ahead: time left, or bytes already here that need no waiting (pure, tested). */
        static boolean mayRead(int left, int waiting) { return left > 0 || waiting > 0; }
        private void check() throws java.io.IOException {
            int left = left(System.currentTimeMillis(), until);
            // time is up, but what has already arrived is still read: a phone that waited in the queue behind
            // silent connections sent its request long ago; only waiting for more is refused
            // (phone link only, where the socket is given; poster downloads keep the plain limit)
            int here = left > 0 || socket == null ? 0 : in.available();
            if (!mayRead(left, here)) throw new java.net.SocketTimeoutException("too slow");
            if (socket != null && left > 0) socket.setSoTimeout(readWait(left));
        }
        @Override public int read() throws java.io.IOException { check(); return super.read(); }
        @Override public int read(byte[] b, int off, int len) throws java.io.IOException { check(); return super.read(b, off, len); }
    }

    /** How deep {@code [} and {@code {} may nest in a phone's body or a backup; real ones use 4 at most. */
    static final int MAX_DEPTH = 64;

    /** A phone's JSON body, refused before parsing when it nests too deeply (so it can't overflow the stack). */
    private static JSONObject parse(byte[] body) throws Exception {
        String text = new String(body, StandardCharsets.UTF_8);
        if (tooDeep(text)) throw new IllegalArgumentException("nested too deeply");
        return new JSONObject(text);
    }

    /** True when a phone's body or a backup nests more than {@link #MAX_DEPTH} deep (pure, tested). */
    static boolean tooDeep(String s) { return tooDeep(s, MAX_DEPTH); }

    /**
     * True when brackets outside JSON strings nest more than {@code max} deep, or when the text isn't plain
     * JSON (pure, tested). Android's parser also takes 'single-quoted' strings and comments, which could hide
     * brackets from this count, so outside "double-quoted" strings only plain JSON characters are allowed.
     * The phone page and the TV's own backups only ever write plain JSON.
     */
    static boolean tooDeep(String s, int max) {
        if (s == null) return false;
        int depth = 0;
        boolean inString = false, escaped = false;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (inString) {
                if (escaped) escaped = false;
                else if (ch == '\\') escaped = true;
                else if (ch == '"') inString = false;
            } else if (ch == '"') {
                inString = true;
            } else if (ch == '[' || ch == '{') {
                if (++depth > max) return true;
            } else if (ch == ']' || ch == '}') {
                if (depth > 0) depth--;
            } else if (!plain(ch)) {
                return true;
            }
        }
        return false;
    }

    /** Characters plain JSON has outside strings: space (and a text editor's byte-order mark), : and , and numbers, true, false, null. */
    private static boolean plain(char ch) {
        return ch == ' ' || ch == '\uFEFF' || ch == '\t' || ch == '\r' || ch == '\n' || ch == ':' || ch == ','
                || ch == '-' || ch == '+' || ch == '.' || (ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z');
    }

    /** The request's head, which must have arrived by {@code until} (tested with a slow stream). */
    static String readHeadBy(InputStream raw, long until, Socket s) throws Exception {
        return readHead(new Deadline(raw, until, s));
    }

    private static String readHead(InputStream in) throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        int state = 0;
        while (b.size() < 8192) {
            int ch = in.read();
            if (ch < 0) return null;
            b.write(ch);
            state = (ch == '\r' && (state == 0 || state == 2)) ? state + 1 : (ch == '\n' && (state == 1 || state == 3)) ? state + 1 : 0;
            if (state == 4) return new String(b.toByteArray(), StandardCharsets.ISO_8859_1);
        }
        return null;
    }

    private byte[] raw(int id) throws Exception {
        try (InputStream in = app.getResources().openRawResource(id)) {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) > 0; ) b.write(buf, 0, n);
            return b.toByteArray();
        }
    }

    private static void send(Socket c, int status, String type, String body) throws Exception {
        send(c, status, type, body.getBytes(StandardCharsets.UTF_8));
    }

    private static void send(Socket c, int status, String type, byte[] body) throws Exception {
        String head = "HTTP/1.1 " + status + " " + (status / 100 == 2 ? "OK" : "Error") + "\r\n"
                + "Content-Type: " + type + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Cache-Control: no-store\r\n"
                + "X-Content-Type-Options: nosniff\r\n"
                + "Referrer-Policy: no-referrer\r\n"
                + "Content-Security-Policy: default-src 'none'; script-src 'self'; style-src 'self'; connect-src 'self'; img-src 'self'; form-action 'self'; base-uri 'none'; frame-ancestors 'none'\r\n"
                + "Connection: close\r\n\r\n";
        OutputStream out = c.getOutputStream();
        out.write(head.getBytes(StandardCharsets.ISO_8859_1));
        out.write(body);
        out.flush();
    }

    /** The TV's IPv4 address on its home network (Wi-Fi or Ethernet), or null. */
    static InetAddress lanAddress(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            Network n = cm == null ? null : cm.getActiveNetwork();
            LinkProperties lp = n == null ? null : cm.getLinkProperties(n);
            if (lp == null) return null;
            List<LinkAddress> all = lp.getLinkAddresses();
            for (LinkAddress la : all) {
                InetAddress a = la.getAddress();
                if (a instanceof Inet4Address && a.isSiteLocalAddress()) return a;
            }
        } catch (Exception e) {
            android.util.Log.w("TVHome", "notes link address: " + e);
        }
        return null;
    }
}
