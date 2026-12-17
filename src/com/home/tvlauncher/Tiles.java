package com.home.tvlauncher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** Builds the focusable, D-pad friendly tiles used on both screens. */
final class Tiles {
    private Tiles() {}

    /** Soft neon blue: Glass's accent (no other look uses it). */
    static final int NEON = 0xFF6FD3FF;

    /**
     * Each look's own accent colour for the highlighted item, so the looks don't all look alike.
     * Expressive+ takes its colours from the picture on its home screen; this is its colour elsewhere.
     */
    static int accent(String theme) {
        switch (theme == null ? "" : Config.alias(theme)) {
            case "slate": return 0xFFE06A3B;      // terracotta
            case "dock": return 0xFFFFC14D;       // amber
            case "minimal": return 0xFF8FE3C8;    // mint
            case "sidebar": return 0xFFFF8FB1;    // rose
            case "big": return 0xFFC6F06A;        // lime
            case "expressive": return 0xFFD0BCFF; // lavender
            case "appletv": return 0xFFAFC6E9;    // Top Shelf: soft silver-blue
            case "spotlight": return 0xFFFFFFFF;  // Cinema: white
            default: return NEON;                 // Glass
        }
    }

    private static String accentStamp;
    private static int accentNow = NEON;

    /**
     * The chosen look's accent. Settings are read again only when config.json or the look picked on the TV
     * (kept apart, see Config.chooseTheme) has changed. Main thread only.
     */
    static int accent(Context c) {
        String stamp = new java.io.File(Config.dir(c), "config.json").lastModified() + ":"
                + c.getSharedPreferences("state", Context.MODE_PRIVATE).getLong("theme_choice_at", 0);
        if (!stamp.equals(accentStamp)) { accentNow = accent(Config.load(c).theme); accentStamp = stamp; }
        return accentNow;
    }

    /** A dark colour for icons and text drawn on the accent. */
    static int onAccent(int accent) { return V2.mix(accent, 0xFF000000, 0.8f); }

    /** A ring in the given colour with a soft glow, for a highlighted tile's or holder's foreground. */
    static Drawable ring(Context c, float radiusDp, int color) {
        android.graphics.drawable.GradientDrawable glow = new android.graphics.drawable.GradientDrawable();
        glow.setCornerRadius(dp(c, radiusDp));
        glow.setColor(Color.TRANSPARENT);
        glow.setStroke(dp(c, 5), (color & 0x00FFFFFF) | 0x40000000);
        android.graphics.drawable.GradientDrawable edge = new android.graphics.drawable.GradientDrawable();
        edge.setCornerRadius(dp(c, radiusDp));
        edge.setColor(Color.TRANSPARENT);
        edge.setStroke(dp(c, 2), color);
        return new android.graphics.drawable.LayerDrawable(new Drawable[]{glow, edge});
    }

    /** The highlight ring in the chosen look's accent. */
    static Drawable accentRing(Context c, float radiusDp) { return ring(c, radiusDp, accent(c)); }

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    /** Launch intent for a package, preferring the TV (leanback) entry point. */
    static Intent launchIntent(PackageManager pm, String pkg) {
        Intent i = pm.getLeanbackLaunchIntentForPackage(pkg);
        if (i == null) i = pm.getLaunchIntentForPackage(pkg);
        return i;
    }

    /** A tile for an installed app, or null if the app isn't installed / can't be launched. */
    static View appTile(Activity a, String pkg, int w, int h) {
        PackageManager pm = a.getPackageManager();
        Intent launch = launchIntent(pm, pkg);
        if (launch == null) return null;
        Drawable banner = null;
        Drawable icon = null;
        String label;
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            label = pm.getApplicationLabel(ai).toString();
            ComponentName cn = launch.getComponent();
            android.graphics.Bitmap art = Banners.master(pm, launch, ai);
            if (art != null) banner = new Banners.Crisp(art);
            if (banner == null && cn != null) {
                try { banner = pm.getActivityBanner(cn); } catch (Exception ignored) { }
            }
            if (banner == null) banner = pm.getApplicationBanner(ai);
            if (banner == null) icon = pm.getApplicationIcon(ai);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
        final Intent intent = launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        return tile(a, banner, icon, null, label, w, h, v -> start(a, intent));
    }

    /** The icon's side (dp) in a tile {@code h} dp high, leaving two 16 sp name lines below it (pure, tested). */
    static int iconFor(int h) { return Math.max(24, Math.min(52, h - 50)); }

    /** A generic tile: a banner image, or an icon/glyph above a label. */
    static View tile(Activity a, Drawable banner, Drawable icon, String glyph, String label,
                     int w, int h, View.OnClickListener click) {
        final int radius = dp(a, 14);
        FrameLayout f = new FrameLayout(a);

        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x33FFFFFF);
        bg.setCornerRadius(radius);
        f.setBackground(bg);
        f.setClipToOutline(true);

        final Drawable ring = accentRing(a, radius / a.getResources().getDisplayMetrics().density);

        if (banner != null) {
            ImageView iv = new ImageView(a);
            iv.setImageDrawable(banner);
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            f.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            LinearLayout col = new LinearLayout(a);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER);
            if (icon != null) {
                ImageView iv = new ImageView(a);
                iv.setImageDrawable(icon);
                // leaves room for two 16 sp lines of name under it (an 84 high tile once cut the second line)
                int side = iconFor(h);
                col.addView(iv, new LinearLayout.LayoutParams(dp(a, side), dp(a, side)));
            } else if (glyph != null) {
                TextView g = new TextView(a);
                g.setText(glyph);
                g.setTextColor(Color.WHITE);
                Ui.size(g, h >= 100 ? 34 : 24);
                g.setGravity(Gravity.CENTER);
                col.addView(g);
            }
            TextView t = new TextView(a);
            t.setText(label);
            t.setTextColor(Color.WHITE);
            Ui.size(t, 16);
            t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            t.setGravity(Gravity.CENTER);
            Ui.twoLines(t); // up to two lines, "..." only after the second
            t.setPadding(dp(a, 8), dp(a, 6), dp(a, 8), 0);
            col.addView(t);
            f.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        }

        f.setContentDescription(label);
        f.setFocusable(true);
        f.setFocusableInTouchMode(true);
        f.setClickable(true);
        f.setOnClickListener(click);
        f.setOnFocusChangeListener((v, has) -> {
            v.animate().scaleX(has ? 1.08f : 1f).scaleY(has ? 1.08f : 1f).setDuration(140).start();
            ((FrameLayout) v).setForeground(has ? ring : null);
            v.setElevation(has ? dp(a, 12) : 0);
        });
        f.setLayoutParams(new LinearLayout.LayoutParams(w, h));
        return f;
    }

    static void start(Activity a, Intent i) {
        try {
            a.startActivity(i);
        } catch (Exception e) {
            Toast.makeText(a, "Can't open that app", Toast.LENGTH_SHORT).show();
        }
    }

    /** Lays tiles out in rows of {@code cols}. */
    static LinearLayout grid(Activity a, List<View> tiles, int cols, int gap) {
        LinearLayout g = new LinearLayout(a);
        g.setOrientation(LinearLayout.VERTICAL);
        g.setClipChildren(false);
        g.setClipToPadding(false);
        LinearLayout row = null;
        for (int i = 0; i < tiles.size(); i++) {
            if (i % cols == 0) {
                row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setClipChildren(false);
                row.setClipToPadding(false);
                LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (i > 0) rlp.topMargin = gap;
                g.addView(row, rlp);
            }
            View t = tiles.get(i);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) t.getLayoutParams();
            if (i % cols != 0) lp.leftMargin = gap;
            row.addView(t, lp);
        }
        return g;
    }
}
