package com.home.tvlauncher;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.content.pm.Signature;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The update check. Once a day (and from Settings > Updates) it reads the latest release of the public
 * GitHub repository; nothing about the TV is sent, apart from what any web request shows (its address).
 * Settings shows "Update available" when that release is newer. Installing downloads the APK only from
 * this repository's release links, checks it against GitHub's sha256, the package name, a higher version
 * and the same signing key, and then hands it to Android, which asks the person to confirm.
 */
final class Updater {
    private Updater() { }

    static final String API = "https://api.github.com/repos/M-o-nAr-c-h/tv-home/releases/latest";
    static final String DOWNLOAD_PREFIX = "https://github.com/M-o-nAr-c-h/tv-home/releases/download/";
    static final String ASSET_START = "M-o-nAr-c-h-";
    static final int MAX_JSON = 256 * 1024, MAX_APK = 20 * 1024 * 1024;
    static final long DAY = 24 * 60 * 60 * 1000L;
    private static final String PREFS = "updates";

    // ---- pure checks (tests/LogicTest) ----

    /** Compares version names like "v1.10" and "1.9.2" by their numbers; a "-test" style tail is ignored. */
    static int compare(String a, String b) {
        int[] x = parts(a), y = parts(b);
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int p = i < x.length ? x[i] : 0, q = i < y.length ? y[i] : 0;
            if (p != q) return p < q ? -1 : 1;
        }
        return 0;
    }

    /** The numbers of a version name, or an empty array when it has none. */
    static int[] parts(String v) {
        if (v == null) return new int[0];
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        int cut = 0;
        while (cut < s.length() && (Character.isDigit(s.charAt(cut)) || s.charAt(cut) == '.')) cut++;
        s = s.substring(0, cut);
        if (s.isEmpty() || s.startsWith(".")) return new int[0];
        String[] bits = s.split("\\.");
        int[] out = new int[Math.min(bits.length, 4)];
        for (int i = 0; i < out.length; i++) {
            if (bits[i].isEmpty() || bits[i].length() > 6) return new int[0];
            out[i] = Integer.parseInt(bits[i]);
        }
        return out;
    }

    /** True when {@code latest} is a real version and higher than {@code current}. */
    static boolean newer(String latest, String current) {
        return parts(latest).length > 0 && compare(latest, current) > 0;
    }

    /** Only this repository's own release files, as a plain https link to an .apk. */
    static boolean okUrl(String url) {
        if (url == null || !url.startsWith(DOWNLOAD_PREFIX) || !url.endsWith(".apk")) return false;
        String rest = url.substring(DOWNLOAD_PREFIX.length());
        if (rest.contains("..") || rest.contains("//")) return false;
        for (char ch : rest.toCharArray()) {
            boolean ok = (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9')
                    || ch == '.' || ch == '-' || ch == '_' || ch == '/';
            if (!ok) return false;
        }
        return rest.indexOf('/') > 0 && rest.indexOf('/') == rest.lastIndexOf('/');
    }

    /** GitHub's "sha256:<64 hex>" digest as lower-case hex, or null. */
    static String sha(String digest) {
        if (digest == null || !digest.startsWith("sha256:")) return null;
        String h = digest.substring(7).toLowerCase(java.util.Locale.ROOT);
        if (h.length() != 64) return null;
        for (char ch : h.toCharArray()) if (!((ch >= '0' && ch <= '9') || (ch >= 'a' && ch <= 'f'))) return null;
        return h;
    }

    // ---- what is known ----

    static final class Info {
        String latest, url, sha;
        long size, checkedAt;
        String error;
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Info info(Context c) {
        SharedPreferences p = prefs(c);
        Info i = new Info();
        i.latest = p.getString("latest", null);
        i.url = p.getString("url", null);
        i.sha = p.getString("sha", null);
        i.size = p.getLong("size", 0);
        i.checkedAt = p.getLong("checked_at", 0);
        i.error = p.getString("error", null);
        if (i.url != null && !okUrl(i.url)) { // saved by a different build (a test one): not to be trusted
            i.latest = i.url = i.sha = null;
            i.size = i.checkedAt = 0;
        }
        return i;
    }

    static String current(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "0";
        }
    }

    /** A newer release with a file that can be installed. */
    static boolean available(Context c) {
        Info i = info(c);
        return i.url != null && i.sha != null && newer(i.latest, current(c));
    }

    /** Runs a check when the last one is about a day old. Call off the main thread. */
    static void checkIfDue(Context c) {
        if (System.currentTimeMillis() - info(c).checkedAt > DAY - 60 * 60 * 1000L) check(c);
    }

    /** Asks GitHub for the latest release. Call off the main thread. Returns null or a short problem. */
    static synchronized String check(Context c) {
        String problem = null;
        String latest = null, url = null, sum = null;
        long size = 0;
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(API).openConnection();
            h.setConnectTimeout(15000);
            h.setReadTimeout(20000);
            h.setRequestProperty("User-Agent", "M-o-nAr-c-h");
            h.setRequestProperty("Accept", "application/vnd.github+json");
            int code = h.getResponseCode();
            if (code == 404) {
                problem = "No release found.";
            } else if (code != 200) {
                android.util.Log.w("TVHome", "update check: GitHub answered " + code);
                problem = code == 403 || code == 429 ? "GitHub is busy. The TV tries again tomorrow."
                        : "GitHub couldn't answer just now. The TV tries again tomorrow.";
            } else {
                JSONObject o = new JSONObject(read(h.getInputStream(), MAX_JSON));
                if (o.optBoolean("draft") || o.optBoolean("prerelease")) {
                    problem = "No release found.";
                } else {
                    latest = o.optString("tag_name", null);
                    if (parts(latest).length == 0) { problem = "The release has no version number."; latest = null; }
                    JSONArray assets = o.optJSONArray("assets");
                    for (int k = 0; latest != null && assets != null && k < assets.length(); k++) {
                        JSONObject a = assets.optJSONObject(k);
                        if (a == null) continue;
                        String name = a.optString("name");
                        String u = a.optString("browser_download_url", null);
                        String s = sha(a.optString("digest", null));
                        long n = a.optLong("size");
                        if (name.startsWith(ASSET_START) && name.endsWith(".apk") && okUrl(u) && s != null
                                && n > 0 && n <= MAX_APK) {
                            url = u; sum = s; size = n;
                            break;
                        }
                    }
                }
            }
        } catch (Exception | StackOverflowError e) {
            problem = "Couldn't reach GitHub.";
        } finally {
            if (h != null) h.disconnect();
        }
        SharedPreferences.Editor ed = prefs(c).edit();
        if (problem == null) {
            ed.putLong("checked_at", System.currentTimeMillis());
            ed.putString("latest", latest).putString("url", url).putString("sha", sum).putLong("size", size).remove("error");
        } else {
            ed.putString("error", problem); // keep what an earlier check found; the daily job tries again
        }
        ed.apply();
        return problem;
    }

    private static String read(InputStream in, int max) throws IOException {
        try (InputStream s = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = s.read(buf)) > 0) {
                if (out.size() + n > max) throw new IOException("too big");
                out.write(buf, 0, n);
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    // ---- install ----

    /** Throws to stop the download (the screen was closed). */
    interface Progress { void at(int percent) throws IOException; }

    /** Downloads the release file and checks it. Call off the main thread. Returns the file, or throws with a short reason. */
    static File download(Context c, Progress p) throws IOException {
        Info i = info(c);
        if (i.url == null || i.sha == null || !okUrl(i.url)) throw new IOException("There's no update to install.");
        File dir = new File(c.getCacheDir(), "update");
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("No room to save the update.");
        File[] old = dir.listFiles();
        if (old != null) for (File f : old) f.delete();
        File f = new File(dir, "update.apk");
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL(i.url).openConnection();
            h.setConnectTimeout(15000);
            h.setReadTimeout(30000);
            h.setRequestProperty("User-Agent", "M-o-nAr-c-h");
            h.setInstanceFollowRedirects(true); // github.com sends the file from its download host
            if (h.getResponseCode() != 200) throw new IOException("The download didn't start (" + h.getResponseCode() + ").");
            if (!"https".equals(h.getURL().getProtocol())) throw new IOException("The download wasn't secure.");
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            long total = i.size > 0 ? i.size : h.getContentLength();
            long got = 0;
            int last = -1;
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                byte[] buf = new byte[32768];
                int n;
                while ((n = in.read(buf)) > 0) {
                    got += n;
                    if (got > MAX_APK) throw new IOException("The file is bigger than an update should be.");
                    md.update(buf, 0, n);
                    out.write(buf, 0, n);
                    int pc = total > 0 ? (int) Math.min(99, got * 100 / total) : 0;
                    if (pc != last && p != null) { p.at(pc); last = pc; }
                }
            }
            if (!hex(md.digest()).equals(i.sha)) throw new IOException("The file doesn't match the release, so it wasn't installed.");
            String bad = verify(c, f);
            if (bad != null) throw new IOException(bad);
            return f;
        } catch (IOException e) {
            f.delete();
            throw e;
        } catch (Exception e) {
            f.delete();
            throw new IOException("The download failed.");
        } finally {
            if (h != null) h.disconnect();
        }
    }

    /** Same app, higher version, same signing key. Returns null when the file is fine. */
    @SuppressWarnings("deprecation")
    static String verify(Context c, File f) {
        PackageManager pm = c.getPackageManager();
        int flags = android.os.Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo file = pm.getPackageArchiveInfo(f.getPath(), flags);
        if (file == null) return "The file isn't an app.";
        if (!c.getPackageName().equals(file.packageName)) return "The file is a different app.";
        PackageInfo mine;
        try {
            mine = pm.getPackageInfo(c.getPackageName(), flags);
        } catch (PackageManager.NameNotFoundException e) {
            return "Couldn't read this app's own details.";
        }
        if (code(file) <= code(mine)) return "The file isn't newer than what's installed.";
        Signature[] a = signers(file), b = signers(mine);
        if ((a == null || a.length == 0) && android.os.Build.VERSION.SDK_INT >= 28) {
            // some Android 9-11 builds leave the signing info of a file empty: ask the older way
            PackageInfo old = pm.getPackageArchiveInfo(f.getPath(), PackageManager.GET_SIGNATURES);
            a = old == null ? null : old.signatures;
            try {
                b = pm.getPackageInfo(c.getPackageName(), PackageManager.GET_SIGNATURES).signatures;
            } catch (PackageManager.NameNotFoundException e) {
                b = null;
            }
        }
        if (a == null || b == null || a.length == 0 || !sameSet(a, b)) return "The file isn't signed with the same key, so it wasn't installed.";
        return null;
    }

    @SuppressWarnings("deprecation")
    private static long code(PackageInfo p) {
        return android.os.Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
    }

    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo p) {
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            return p.signingInfo == null ? null : p.signingInfo.getApkContentsSigners();
        }
        return p.signatures;
    }

    private static boolean sameSet(Signature[] a, Signature[] b) {
        if (a.length != b.length) return false;
        String[] x = new String[a.length], y = new String[b.length];
        for (int i = 0; i < a.length; i++) { x[i] = a[i].toCharsString(); y[i] = b[i].toCharsString(); }
        Arrays.sort(x);
        Arrays.sort(y);
        return Arrays.equals(x, y);
    }

    static String hex(byte[] b) {
        StringBuilder s = new StringBuilder(b.length * 2);
        for (byte x : b) s.append(String.format(java.util.Locale.ROOT, "%02x", x & 0xff));
        return s.toString();
    }

    /**
     * Abandons M-o-nAr-c-h's own earlier install sessions (left by a confirm screen that never answered, an older
     * version or a crash). Only one install runs at a time, so none of them is still wanted.
     */
    private static void clearOld(PackageInstaller pi) {
        try {
            List<Integer> mine = new ArrayList<>();
            for (PackageInstaller.SessionInfo si : pi.getMySessions()) mine.add(si.getSessionId());
            for (int id : leftovers(mine, -1)) {
                try { pi.abandonSession(id); } catch (RuntimeException e) { Oops.once("clearing an old install session", e); }
            }
        } catch (RuntimeException e) { Oops.once("listing old install sessions", e); }
    }

    /** The sessions to abandon: all of ours except {@code keep} (pure, tested). */
    static List<Integer> leftovers(List<Integer> mine, int keep) {
        List<Integer> out = new ArrayList<>();
        if (mine == null) return out;
        for (Integer id : mine) if (id != null && id >= 0 && id != keep && !out.contains(id)) out.add(id);
        return out;
    }

    /** The install session started last in this process (-1: none); only its answers count. */
    static volatile int currentSession = -1;

    /** Whether an installer answer belongs to the current install; one without a session id counts (pure, tested). */
    static boolean current(int answered, int current) { return answered < 0 || answered == current; }

    /** Hands the checked file to Android's installer, which asks the person to confirm. */
    static int install(Context c, File f) throws IOException {
        PackageInstaller pi = c.getPackageManager().getPackageInstaller();
        PackageInstaller.SessionParams params = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        params.setAppPackageName(c.getPackageName());
        params.setSize(f.length());
        // always ask, also once M-o-nAr-c-h has installed itself before
        if (android.os.Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED);
        clearOld(pi);
        int id = pi.createSession(params);
        currentSession = id; // before commit: the answer can come at once
        PackageInstaller.Session s;
        try {
            s = pi.openSession(id);
        } catch (IOException | RuntimeException e) {
            try { pi.abandonSession(id); } catch (RuntimeException ignored) { }
            throw e instanceof IOException ? (IOException) e : new IOException("Android couldn't start the install.");
        }
        try {
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite("base.apk", 0, f.length())) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                s.fsync(out);
            }
            Intent done = new Intent(c, UpdateResult.class).setPackage(c.getPackageName());
            int pf = PendingIntent.FLAG_UPDATE_CURRENT | (android.os.Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            // the Home redirect brings M-o-nAr-c-h back once the new version is running (HomeRedirectService)
            c.getSharedPreferences("state", Context.MODE_PRIVATE).edit()
                    .putLong("self_update_at", System.currentTimeMillis()).commit();
            s.commit(PendingIntent.getBroadcast(c, id, done, pf).getIntentSender());
            return id;
        } catch (IOException | RuntimeException e) {
            s.abandon();
            throw e instanceof IOException ? (IOException) e : new IOException("Android couldn't start the install.");
        } finally {
            s.close();
            f.delete(); // Android has its own copy now
        }
    }
}
