package com.home.tvlauncher;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.view.View;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** One entry on the home screen: an app, or the M-o-nAr-c-h Settings tile at the end. */
final class AppItem {
    final String name;
    /** The app's package, or null for the Settings item. */
    String pkg;
    private final android.graphics.Bitmap bannerArt;
    final Drawable icon;
    final boolean settings;
    final View.OnClickListener click;

    AppItem(String name, android.graphics.Bitmap bannerArt, Drawable icon, boolean settings, View.OnClickListener click) {
        this.name = name; this.bannerArt = bannerArt; this.icon = icon; this.settings = settings; this.click = click;
    }

    boolean hasBanner() { return bannerArt != null; }

    private int color;

    /** The app's own colour, taken from its artwork once (see V2.appColor). */
    int color() { if (color == 0) color = V2.appColor(this); return color; }

    /** The banner bitmap, or the icon drawn into a small bitmap; null if there is neither. */
    android.graphics.Bitmap art() {
        if (bannerArt != null) return bannerArt;
        if (icon == null) return null;
        try {
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888);
            icon.setBounds(0, 0, 64, 64);
            icon.draw(new android.graphics.Canvas(b));
            return b;
        } catch (Throwable t) { return null; }
    }

    /** A new sharp banner drawable for one view (each view needs its own; they share the bitmap). */
    Drawable banner() { return bannerArt == null ? null : new Banners.Crisp(bannerArt); }

    /** A banner that draws its own rounded corners (radius in px), for tiles that should not clip. */
    Drawable banner(float radius) { return bannerArt == null ? null : new Banners.Crisp(bannerArt).round(radius); }

    /** A line under the name: what the tile is, never which button to press (key instructions were dropped). */
    String hint() { return settings ? "Themes and Android settings" : ""; }

    /** Every launchable TV app: the configured order first, then the rest alphabetically. (Settings is in the essentials bar.) */
    static List<AppItem> collect(Activity a, Config config) {
        PackageManager pm = a.getPackageManager();
        List<AppItem> out = new ArrayList<>();
        Set<String> seen = new HashSet<>(config.hide);
        List<String> pkgs = new ArrayList<>(config.apps);
        List<String> others = new ArrayList<>();
        for (ResolveInfo ri : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
            others.add(ri.activityInfo.packageName);
        }
        java.util.Map<String, String> names = new java.util.HashMap<>(); // each label looked up once, not per comparison
        for (String p : others) names.put(p, label(pm, p));
        Collections.sort(others, (x, y) -> names.get(x).compareToIgnoreCase(names.get(y)));
        pkgs.addAll(others);
        seen.add(a.getPackageName());
        seen.add("com.android.tv.settings");
        for (String p : pkgs) {
            if (!seen.add(p)) continue;
            Intent launch = Tiles.launchIntent(pm, p);
            if (launch == null) continue;
            try {
                ApplicationInfo ai = pm.getApplicationInfo(p, 0);
                android.graphics.Bitmap banner = Banners.master(pm, launch, ai);
                Drawable icon = banner == null ? pm.getApplicationIcon(ai) : null;
                final Intent go = launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                AppItem item = new AppItem(pm.getApplicationLabel(ai).toString(), banner, icon, false, v -> Tiles.start(a, go));
                item.pkg = p;
                out.add(item);
            } catch (PackageManager.NameNotFoundException ignored) { }
        }
        return out;
    }

    private static String label(PackageManager pm, String p) {
        try { return pm.getApplicationLabel(pm.getApplicationInfo(p, 0)).toString(); } catch (Exception e) { return p; }
    }
}
