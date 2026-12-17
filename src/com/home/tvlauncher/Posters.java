package com.home.tvlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Pictures for the "Continue watching" row: fetched off the main thread from the address the app gave
 * (https, or the app's own content provider), shrunk to the card size, and kept in memory so a rebuilt
 * home screen shows them at once. Nothing is written to disk.
 */
final class Posters {
    private Posters() { }

    private static final int MAX_BYTES = 4 * 1024 * 1024;
    /** The Android-only parts, made on first use (so the plain-JVM logic checks can load this class). */
    private static final class Live {
        private static final LruCache<String, Bitmap> CACHE = new LruCache<String, Bitmap>(16 * 1024 * 1024) {
            @Override protected int sizeOf(String k, Bitmap b) { return b.getByteCount(); }
        };
        private static final ExecutorService POOL = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "posters");
            t.setDaemon(true);
            return t;
        });
        private static final Handler UI = new Handler(Looper.getMainLooper());
        /** Cuts a connection that is still going at its deadline. */
        private static final java.util.concurrent.ScheduledThreadPoolExecutor TIMER = timer();
        /** One reader per app for pictures from its own provider, so a stuck app only holds up its own pictures. */
        private static final java.util.concurrent.ConcurrentHashMap<String, ExecutorService> APP_READERS = new java.util.concurrent.ConcurrentHashMap<>();
        /** Apps whose provider didn't answer in time, and until when they are skipped. */
        private static final java.util.concurrent.ConcurrentHashMap<String, Long> STUCK = new java.util.concurrent.ConcurrentHashMap<>();
        private static ExecutorService reader(String pkg) {
            return APP_READERS.computeIfAbsent(pkg, p -> Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "posters-app");
                t.setDaemon(true);
                return t;
            }));
        }
        /** Name lookups, so a slow one can be given up on at the deadline. */
        private static final ExecutorService DNS = Executors.newFixedThreadPool(2, r -> { // a stuck lookup can't pile up threads
            Thread t = new Thread(r, "posters-dns");
            t.setDaemon(true);
            return t;
        });
        private static java.util.concurrent.ScheduledThreadPoolExecutor timer() {
            java.util.concurrent.ScheduledThreadPoolExecutor t = new java.util.concurrent.ScheduledThreadPoolExecutor(1, r -> {
                Thread th = new Thread(r, "posters-timer");
                th.setDaemon(true);
                return th;
            });
            t.setRemoveOnCancelPolicy(true);
            return t;
        }
    }

    private static final long DEADLINE_MS = 20000;
    /** How long an app whose pictures didn't answer in time is skipped. */
    private static final long STUCK_MS = 10 * 60 * 1000L;
    /** Redirects followed by hand, each one checked like the first address. */
    static final int MAX_HOPS = 3;

    /** Whether fetch number {@code hop} (0 = the first address) may still go out (pure, tested). */
    static boolean mayFetch(int hop) { return hop >= 0 && hop <= MAX_HOPS; }
    /** At most this many failed addresses are remembered; past that the oldest is forgotten. */
    static final int MAX_FAILED = 256;

    /**
     * Remembers a failed address. A full list forgets only its oldest one (pass a set that keeps the order they were
     * added in), so it can't grow without end and the others aren't all tried again (pure, tested).
     */
    static void markFailed(java.util.Set<String> failed, String uri) {
        synchronized (failed) {
            if (failed.remove(uri)) { failed.add(uri); return; } // already there: now the newest
            if (failed.size() >= MAX_FAILED) {
                java.util.Iterator<String> oldest = failed.iterator();
                oldest.next();
                oldest.remove();
            }
            failed.add(uri);
        }
    }

    /** Addresses that failed (not tried again for {@link #RETRY_MS}, or until they become the oldest of a full list). */
    private static final java.util.Set<String> FAILED = java.util.Collections.synchronizedSet(new java.util.LinkedHashSet<>());
    private static final java.util.Map<String, java.util.List<ImageView>> WAITING = new java.util.HashMap<>();

    /**
     * Shows the picture in {@code into} when it arrives (unless the view was given another one meanwhile).
     * {@code pkg}: the app that published the item; a content:// picture must come from that app's own provider.
     */
    static void load(Context c, final String pkg, final String uri, final int widthPx, final int heightPx, final ImageView into) {
        load(c, pkg, uri, widthPx, heightPx, into, null, null);
    }

    /**
     * As above; on the main thread {@code failed} runs when there is no picture to show, {@code shown} when it is
     * shown (1.3.6: a card without its picture is hidden until its picture comes).
     */
    static void load(Context c, final String pkg, final String uri, final int widthPx, final int heightPx, final ImageView into,
                     final Runnable failed, final Runnable shown) {
        // a failed address is tried again after a while: a short network gap must not hide a show for good
        if (uri != null && FAILED.contains(uri) && retryDue(FAILED_AT.get(uri), System.currentTimeMillis())) { FAILED.remove(uri); FAILED_AT.remove(uri); }
        if (uri == null || FAILED.contains(uri)) { if (failed != null) failed.run(); return; }
        into.setTag(uri);
        loaded = true;
        Bitmap hit = Live.CACHE.get(uri);
        if (hit != null) { into.setImageBitmap(hit); if (shown != null) shown.run(); return; }
        synchronized (WAITING) {
            if (failed != null || shown != null) AFTER.put(into, new Runnable[]{failed, shown});
            java.util.List<ImageView> w = WAITING.get(uri);
            if (w != null) { w.add(into); return; } // already on its way
            w = new java.util.ArrayList<>();
            w.add(into);
            WAITING.put(uri, w);
        }
        final Context app = c.getApplicationContext();
        Live.POOL.execute(() -> {
            Bitmap b = fetch(app, pkg, uri, widthPx, heightPx);
            if (b == null) {
                FAILED_AT.put(uri, System.currentTimeMillis()); // first, so a load in between sees the time
                markFailed(FAILED, uri);
                if (FAILED_AT.size() > 2 * MAX_FAILED) synchronized (FAILED) { FAILED_AT.keySet().retainAll(FAILED); } // dropped ones
            } else Live.CACHE.put(uri, b);
            final java.util.List<ImageView> views;
            synchronized (WAITING) { views = WAITING.remove(uri); }
            if (views == null) return;
            Live.UI.post(() -> {
                for (ImageView v : views) {
                    Runnable[] after;
                    synchronized (WAITING) { after = AFTER.remove(v); }
                    if (!uri.equals(v.getTag())) continue;
                    if (b != null) v.setImageBitmap(b);
                    Runnable r = after == null ? null : after[b != null ? 1 : 0];
                    if (r != null) r.run();
                }
            });
        });
    }

    /**
     * What to run when a waiting picture fails or is shown {failed, shown}, by its picture view. Guarded by WAITING;
     * every entry is taken out when its fetch ends (fetches always end, by their deadline at the latest).
     */
    private static final java.util.Map<ImageView, Runnable[]> AFTER = new java.util.HashMap<>();

    /** How long a failed address is left alone before it is tried again (1.3.6; before, until the app restarted). */
    static final long RETRY_MS = 5 * 60 * 1000L;

    /** When each failed address failed. */
    private static final java.util.concurrent.ConcurrentHashMap<String, Long> FAILED_AT = new java.util.concurrent.ConcurrentHashMap<>();

    /** Whether a failed address may be tried again (pure, tested). */
    static boolean retryDue(Long failedAt, long now) { return failedAt == null || now - failedAt >= RETRY_MS; }

    /** Lets go of the kept posters when the TV runs short of memory (only if any were loaded). */
    static void trim() { if (loaded) Live.CACHE.evictAll(); }

    /** Set once the poster parts are made, so trimming never makes them just to empty them. */
    private static volatile boolean loaded;

    /** How much to shrink a picture so it is still at least the card's size: a power of two (pure, tested). */
    static int sample(int w, int h, int wantW, int wantH) {
        int s = 1;
        if (w <= 0 || h <= 0) return s;
        while (w / (s * 2) >= Math.max(1, wantW) && h / (s * 2) >= Math.max(1, wantH)) s *= 2;
        return s;
    }

    /** Big enough pictures only: anything that would still be over 4 megapixels after shrinking is skipped. */
    static boolean tooBig(int w, int h, int sample) {
        return (long) (w / sample) * (h / sample) > 4_000_000L;
    }

    /**
     * A host that could point into the home network is not fetched: numbers in any form (decimal, octal,
     * 0x hex), IPv6, a name with no dot, a trailing dot, and local names such as {@code *.local}.
     * Public names only (pure, tested).
     */
    static boolean refusedHost(String host) {
        if (host == null || host.isEmpty()) return true;
        String h = host.toLowerCase(java.util.Locale.ROOT);
        if (h.startsWith("[") || h.indexOf(':') >= 0) return true;
        if (h.indexOf('.') < 0 || h.startsWith(".") || h.endsWith(".") || h.contains("..")) return true;
        for (String end : LOCAL_ENDS) if (h.endsWith(end)) return true;
        for (String part : h.split("\\.")) if (!number(part)) return false;
        return true; // every part is a number: an address, however it is written
    }

    private static final String[] LOCAL_ENDS = {
            ".localhost", ".local", ".lan", ".internal", ".home.arpa", ".home", ".box", ".corp", ".localdomain", ".intranet" };

    /**
     * An address in the home network or the TV itself: private, loopback, link-local, carrier-grade NAT,
     * unique-local IPv6, multicast or unspecified, also inside an IPv4-mapped IPv6 address (pure, tested).
     */
    static boolean homeAddress(byte[] a) {
        if (a == null) return true;
        if (a.length == 16) {
            boolean mapped = a[10] == (byte) 0xff && a[11] == (byte) 0xff;
            for (int i = 0; i < 10 && mapped; i++) if (a[i] != 0) mapped = false;
            boolean compat = (a[12] | a[13]) != 0; // ::a.b.c.d (old IPv4-compatible form), not :: or ::1
            for (int i = 0; i < 12 && compat; i++) if (a[i] != 0) compat = false;
            boolean nat64 = a[0] == 0 && a[1] == 0x64 && a[2] == (byte) 0xff && a[3] == (byte) 0x9b; // 64:ff9b::/96
            for (int i = 4; i < 12 && nat64; i++) if (a[i] != 0) nat64 = false;
            if (mapped || compat || nat64) return homeAddress(new byte[] { a[12], a[13], a[14], a[15] });
            int b0 = a[0] & 0xff, b1 = a[1] & 0xff;
            if (b0 == 0x20 && b1 == 0x02) return homeAddress(new byte[] { a[2], a[3], a[4], a[5] }); // 6to4
            if ((b0 & 0xfe) == 0xfc) return true;                // fc00::/7 unique local
            if (b0 == 0xfe && (b1 & 0xc0) == 0x80) return true;  // fe80::/10 link-local
            if (b0 == 0xff) return true;                         // multicast
            for (int i = 0; i < 15; i++) if (a[i] != 0) return false;
            return a[15] == 0 || a[15] == 1;                     // :: and ::1
        }
        if (a.length != 4) return true;
        int b0 = a[0] & 0xff, b1 = a[1] & 0xff;
        return b0 == 0 || b0 == 10 || b0 == 127 || b0 >= 224
                || (b0 == 169 && b1 == 254) || (b0 == 172 && b1 >= 16 && b1 <= 31)
                || (b0 == 192 && b1 == 168) || (b0 == 100 && b1 >= 64 && b1 <= 127)
                || (b0 == 192 && b1 == 0 && (a[2] & 0xff) == 0) || (b0 == 198 && (b1 == 18 || b1 == 19));
    }

    private static boolean number(String part) {
        String digits = part.startsWith("0x") ? part.substring(2) : part;
        for (char ch : digits.toCharArray())
            if (!(Character.isDigit(ch) || (part.startsWith("0x") && ch >= 'a' && ch <= 'f'))) return false;
        return true;
    }

    /** Where a redirect leads when it may be followed (https, a public name), else null (pure, tested). */
    static String nextHop(String current, int code, String location) {
        if (!(code == 301 || code == 302 || code == 303 || code == 307 || code == 308)) return null;
        if (location == null || location.trim().isEmpty()) return null;
        try {
            URL next = new URL(new URL(current), location.trim());
            if (!"https".equalsIgnoreCase(next.getProtocol()) || refusedHost(next.getHost())) return null;
            return next.toString();
        } catch (java.net.MalformedURLException e) {
            return null;
        }
    }

    private static Bitmap fetch(Context c, String pkg, String uri, int widthPx, int heightPx) {
        try {
            byte[] data;
            long until = System.currentTimeMillis() + DEADLINE_MS;
            if (uri.startsWith("https://")) {
                data = null;
                String at = uri;
                for (int hop = 0; data == null; hop++) {
                    if (!mayFetch(hop)) return null;
                    URL url = new URL(at);
                    if (!"https".equals(url.getProtocol()) || refusedHost(url.getHost())) return null;
                    int left = NotesLink.Deadline.left(System.currentTimeMillis(), until);
                    if (left <= 0) return null; // a timeout of 0 would mean "wait for ever"
                    // a public name may still point into the home network: look it up and check the addresses
                    final String host = url.getHost();
                    java.util.concurrent.Future<java.net.InetAddress[]> look =
                            Live.DNS.submit(() -> java.net.InetAddress.getAllByName(host));
                    java.net.InetAddress[] found;
                    try {
                        found = look.get(left, java.util.concurrent.TimeUnit.MILLISECONDS);
                    } catch (java.util.concurrent.TimeoutException slow) {
                        look.cancel(true);
                        return null;
                    }
                    for (java.net.InetAddress a : found) if (homeAddress(a.getAddress())) return null;
                    left = NotesLink.Deadline.left(System.currentTimeMillis(), until);
                    if (left <= 0) return null;
                    HttpURLConnection h = (HttpURLConnection) url.openConnection();
                    // the name is looked up again to connect, and could point somewhere else this time: the address
                    // actually connected to is checked too, before anything is sent
                    if (h instanceof javax.net.ssl.HttpsURLConnection) {
                        ((javax.net.ssl.HttpsURLConnection) h).setSSLSocketFactory(PublicOnly.shared());
                    } else {
                        return null;
                    }
                    java.util.concurrent.ScheduledFuture<?> cut =
                            Live.TIMER.schedule(h::disconnect, left, java.util.concurrent.TimeUnit.MILLISECONDS);
                    try {
                        h.setInstanceFollowRedirects(false); // each hop is checked above
                        h.setConnectTimeout(Math.min(10000, left));
                        h.setReadTimeout(Math.min(15000, left));
                        h.setRequestProperty("User-Agent", "M-o-nAr-c-h");
                        int code = h.getResponseCode();
                        if (code == 200) {
                            data = read(new NotesLink.Deadline(h.getInputStream(), until));
                        } else {
                            at = nextHop(at, code, h.getHeaderField("Location"));
                            if (at == null) return null;
                        }
                    } finally {
                        cut.cancel(false);
                        h.disconnect();
                    }
                }
            } else if (uri.startsWith("content://")) {
                android.net.Uri u = android.net.Uri.parse(uri);
                android.content.pm.ProviderInfo who = u.getAuthority() == null ? null
                        : c.getPackageManager().resolveContentProvider(u.getAuthority(), 0);
                if (who == null || pkg == null || !pkg.equals(who.packageName)) return null; // only the app's own pictures
                Long skipUntil = Live.STUCK.get(pkg);
                if (skipUntil != null && System.currentTimeMillis() < skipUntil) return null; // it didn't answer lately
                final android.content.ContentResolver cr = c.getContentResolver();
                final long by = until;
                // opening and reading can both block in the other app: give up at the deadline either way
                java.util.concurrent.Future<byte[]> got = Live.reader(pkg).submit(() -> read(new NotesLink.Deadline(cr.openInputStream(u), by)));
                try {
                    data = got.get(Math.max(1, NotesLink.Deadline.left(System.currentTimeMillis(), until)), java.util.concurrent.TimeUnit.MILLISECONDS);
                } catch (java.util.concurrent.TimeoutException slow) {
                    got.cancel(true);
                    Live.STUCK.put(pkg, System.currentTimeMillis() + STUCK_MS);
                    return null;
                }
            } else {
                return null; // plain http and file paths are not fetched
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, o);
            if (o.outWidth <= 0 || o.outHeight <= 0) return null;
            int sample = sample(o.outWidth, o.outHeight, widthPx, heightPx);
            if (tooBig(o.outWidth, o.outHeight, sample)) return null;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            return BitmapFactory.decodeByteArray(data, 0, data.length, o);
        } catch (Exception | OutOfMemoryError e) {
            return null;
        }
    }

    /** Refuses a connection whose other end is a home or local address (pure, tested). */
    static void checkPeer(java.net.InetAddress peer) throws IOException {
        if (peer == null || homeAddress(peer.getAddress())) throw new IOException("poster address is on the home network");
    }

    /**
     * Wraps the secure connection's socket maker: the plain socket it is handed is already connected, so its
     * address is the one the picture would really come from. A home or local one is closed before TLS starts.
     */
    static final class PublicOnly extends javax.net.ssl.SSLSocketFactory {
        private final javax.net.ssl.SSLSocketFactory inner;
        PublicOnly(javax.net.ssl.SSLSocketFactory inner) { this.inner = inner; }
        private static PublicOnly one;
        /** One for every poster, so connections to the same server can be reused. */
        static synchronized PublicOnly shared() {
            if (one == null) one = new PublicOnly(javax.net.ssl.HttpsURLConnection.getDefaultSSLSocketFactory());
            return one;
        }

        private static java.net.Socket checked(java.net.Socket s) throws IOException {
            try {
                checkPeer(s.getInetAddress());
                return s;
            } catch (IOException e) {
                try { s.close(); } catch (IOException ignored) { }
                throw e;
            }
        }

        @Override public java.net.Socket createSocket(java.net.Socket s, String host, int port, boolean autoClose) throws IOException {
            checked(s);
            return inner.createSocket(s, host, port, autoClose);
        }
        @Override public java.net.Socket createSocket(String host, int port) throws IOException {
            return checked(inner.createSocket(host, port));
        }
        @Override public java.net.Socket createSocket(String host, int port, java.net.InetAddress local, int localPort) throws IOException {
            return checked(inner.createSocket(host, port, local, localPort));
        }
        @Override public java.net.Socket createSocket(java.net.InetAddress host, int port) throws IOException {
            return checked(inner.createSocket(host, port));
        }
        @Override public java.net.Socket createSocket(java.net.InetAddress host, int port, java.net.InetAddress local, int localPort) throws IOException {
            return checked(inner.createSocket(host, port, local, localPort));
        }
        @Override public java.net.Socket createSocket() throws IOException {
            throw new java.net.SocketException("unconnected sockets are not used for posters");
        }
        @Override public String[] getDefaultCipherSuites() { return inner.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return inner.getSupportedCipherSuites(); }
    }

    private static byte[] read(InputStream in) throws IOException {
        if (in == null) throw new IOException("no picture");
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = s.read(buf)) > 0) {
                if (out.size() + n > MAX_BYTES) throw new IOException("too big");
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }
}
