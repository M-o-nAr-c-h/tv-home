package com.home.tvlauncher;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.tv.TvContract;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * "Continue watching": the shows and films that apps put on Android TV's Watch Next list. Readable only with
 * Android's "TV listings" permission (granted by the kit or asked in Settings). Many apps now only tell Google's
 * own home through Google's servers, so the list holds what apps still publish on the TV itself.
 */
final class WatchNext {
    private WatchNext() { }

    static final String PERMISSION = "android.permission.READ_TV_LISTINGS";
    static final int MAX = 10;

    static final class Item {
        String pkg, title, sub, art;
        /** The app's own link for the item, as it published it (part of the row's signature). */
        String link;
        Intent open;
        long at;
        /** 0..1, or -1 when unknown. */
        float progress = -1;
    }

    static boolean allowed(Context c) {
        return c.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED;
    }

    private static final String[] COLS = {
            TvContract.WatchNextPrograms.COLUMN_PACKAGE_NAME,
            TvContract.WatchNextPrograms.COLUMN_TITLE,
            TvContract.WatchNextPrograms.COLUMN_EPISODE_TITLE,
            TvContract.WatchNextPrograms.COLUMN_SEASON_DISPLAY_NUMBER,
            TvContract.WatchNextPrograms.COLUMN_EPISODE_DISPLAY_NUMBER,
            TvContract.WatchNextPrograms.COLUMN_POSTER_ART_URI,
            TvContract.WatchNextPrograms.COLUMN_THUMBNAIL_URI,
            TvContract.WatchNextPrograms.COLUMN_INTENT_URI,
            TvContract.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS,
            TvContract.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
            TvContract.WatchNextPrograms.COLUMN_DURATION_MILLIS,
            TvContract.WatchNextPrograms.COLUMN_BROWSABLE,
    };

    /**
     * The show's picture: the poster, else the thumbnail, else null when the app gave neither in a form that can be
     * fetched (an https address, or a content:// one; pure, tested). A row of names without pictures was of no use,
     * so since 1.3.6 such shows are left out.
     */
    static String picture(String poster, String thumb) {
        for (String u : new String[]{poster, thumb}) {
            String t = u == null ? "" : u.trim();
            if (t.startsWith("https://") || t.startsWith("content://")) return t;
        }
        return null;
    }

    /** The list, newest first, only items that open in their own installed, shown app. Empty when not allowed. */

    static List<Item> load(Context c, java.util.Set<String> hidden) {
        List<Item> out = new ArrayList<>();
        if (!allowed(c)) return out;
        PackageManager pm = c.getPackageManager();
        // TvProvider refuses a selection from apps like this one: read everything and pick here
        try (Cursor q = c.getContentResolver().query(TvContract.WatchNextPrograms.CONTENT_URI, COLS, null, null, null)) {
            if (q == null) return out;
            while (q.moveToNext()) {
                Item it = new Item();
                it.pkg = q.getString(0);
                if (it.pkg == null || it.pkg.equals(c.getPackageName()) || (hidden != null && hidden.contains(it.pkg))) continue;
                if (!q.isNull(11) && q.getInt(11) == 0) continue; // the app asked for it not to be shown
                it.title = NotesStore.clean(q.getString(1), 80).replace('\n', ' ');
                if (it.title.isEmpty()) continue;
                it.sub = episode(q.getString(3), q.getString(4), NotesStore.clean(q.getString(2), 80).replace('\n', ' '));
                it.art = picture(q.getString(5), q.getString(6));
                if (it.art == null) continue; // 1.3.6: a show without its picture is not shown at all
                it.link = q.getString(7);
                it.open = intent(pm, it.pkg, it.link);
                if (it.open == null) continue;
                it.at = q.isNull(8) ? 0 : q.getLong(8);
                long pos = q.isNull(9) ? 0 : q.getLong(9), len = q.isNull(10) ? 0 : q.getLong(10);
                if (len > 0 && pos > 0) it.progress = Math.min(1f, pos / (float) len);
                out.add(it);
            }
        } catch (RuntimeException e) {
            return new ArrayList<>(); // permission taken away, or a TV without the TV provider
        }
        Collections.sort(out, (x, y) -> Long.compare(y.at, x.at));
        return out.size() > MAX ? new ArrayList<>(out.subList(0, MAX)) : out;
    }

    /** "S2 · E5 · Title" from the parts that are there. */
    static String episode(String season, String ep, String title) {
        season = season == null ? null : NotesStore.clean(season, 8);
        ep = ep == null ? null : NotesStore.clean(ep, 8);
        StringBuilder s = new StringBuilder();
        if (season != null && !season.trim().isEmpty() && season.trim().length() <= 4) s.append('S').append(season.trim());
        if (ep != null && !ep.trim().isEmpty() && ep.trim().length() <= 4) {
            if (s.length() > 0) s.append(" · ");
            s.append('E').append(ep.trim());
        }
        if (title != null && !title.isEmpty()) {
            if (s.length() > 0) s.append(" · ");
            s.append(title);
        }
        return s.toString();
    }

    /**
     * The item's link, made safe: it must open a screen of the same app that published it, with no
     * other app chosen through a selector and no file access handed over.
     */
    static Intent intent(PackageManager pm, String pkg, String uri) {
        if (uri == null || uri.isEmpty() || uri.length() > 4096) return null;
        Intent i;
        try {
            i = Intent.parseUri(uri, Intent.URI_INTENT_SCHEME);
        } catch (Exception e) {
            return null;
        }
        if (!sameApp(i.getComponent() == null ? null : i.getComponent().getPackageName(), i.getPackage(), pkg)) return null;
        i.setSelector(null);
        i.setPackage(pkg);
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        android.content.pm.ResolveInfo r = pm.resolveActivity(i, 0);
        if (r == null || r.activityInfo == null || !pkg.equals(r.activityInfo.packageName) || !r.activityInfo.exported) return null;
        if (i.getComponent() == null) i.setComponent(new ComponentName(r.activityInfo.packageName, r.activityInfo.name));
        return i;
    }

    /** The link may name no app, or only the app that published the item. */
    static boolean sameApp(String componentPkg, String intentPkg, String publisher) {
        if (publisher == null) return false;
        if (componentPkg != null && !componentPkg.equals(publisher)) return false;
        return intentPkg == null || intentPkg.equals(publisher);
    }

    /**
     * Changes when what the row would show changes (part of the home screen's rebuild stamp): only rows that could
     * be shown, and progress in 5% steps, so an app nudging its own entries doesn't rebuild the home screen each time.
     * No links are checked and no pictures fetched, to keep it quick.
     */
    static String signature(Context c, java.util.Set<String> hidden) {
        if (!allowed(c)) return "";
        List<String> rows = new ArrayList<>();
        try (Cursor q = c.getContentResolver().query(TvContract.WatchNextPrograms.CONTENT_URI, COLS, null, null, null)) {
            if (q == null) return "";
            while (q.moveToNext()) {
                String pkg = q.getString(0);
                if (pkg == null || pkg.equals(c.getPackageName()) || (hidden != null && hidden.contains(pkg))) continue;
                if (!q.isNull(11) && q.getInt(11) == 0) continue;
                if (picture(q.getString(5), q.getString(6)) == null) continue; // not shown, so not counted
                long pos = q.isNull(9) ? 0 : q.getLong(9), len = q.isNull(10) ? 0 : q.getLong(10);
                int step = len > 0 ? (int) Math.min(20, pos * 20 / len) : -1;
                // the picture and the link too: an app that only changes those must still change the row
                rows.add(pkg + '|' + q.getString(1) + '|' + q.getString(4) + '|' + step + '|' + (q.isNull(8) ? 0 : q.getLong(8) / 60000)
                        + '|' + q.getString(5) + '|' + q.getString(6) + '|' + q.getString(7));
            }
        } catch (RuntimeException e) {
            return "";
        }
        Collections.sort(rows);
        return String.valueOf(rows.hashCode()) + ':' + rows.size();
    }
}
