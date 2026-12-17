package com.home.tvlauncher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextClock;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/**
 * Base for the home-screen looks (everything except the original Glass screen).
 * Sizes are dp on a 960 x 540 dp TV screen (1920 x 1080 px at 320 dpi).
 */
abstract class ThemeLayout {
    final Activity a;
    final Config config;
    final int screenW, screenH;
    /** Weather is not shown on these looks, but HomeActivity may still set it. */
    final TextView weather;
    private List<File> files;
    private Bitmap fallbackPhoto;
    /** Only a few decoded photos are kept; a big photo folder must not fill the TV's memory. */
    private final java.util.LinkedHashMap<Integer, Bitmap> cache = new java.util.LinkedHashMap<Integer, Bitmap>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<Integer, Bitmap> e) { return size() > 4; }
    };

    /** Lets go of the decoded photos kept for this look when the TV runs short of memory. */
    void trim() {
        cache.clear();
        fallbackPhoto = null;
    }

    ThemeLayout(Activity a, Config config, int screenW, int screenH) {
        this.a = a; this.config = config; this.screenW = screenW; this.screenH = screenH;
        this.weather = new TextView(a);
    }

    abstract View build();

    /** The look's essentials bar (Search, Inputs, All apps, Wi-Fi, Settings); every look makes one in build(). */
    Essentials ess;

    /** Make this look's essentials bar in the given style. */
    Essentials essentials(Essentials.Style style) {
        style.accent(accent());
        ess = new Essentials(a, style);
        return ess;
    }

    /** True if the look paints every pixel itself, so the window's own background can be dropped (one less layer). */
    boolean coversWindow() { return false; }

    /** Back pressed on the home screen; return true if the look handled it. */
    boolean backToTop() { return false; }

    static ThemeLayout create(String theme, Activity a, Config c, int w, int h) {
        switch (theme) {
            case "appletv": return new AppleTvLayout(a, c, w, h);
            case "dock": return new DockLayout(a, c, w, h);
            case "minimal": return new MinimalLayout(a, c, w, h);
            case "spotlight": return new SpotlightLayout(a, c, w, h);
            case "sidebar": return new SidebarLayout(a, c, w, h);
            case "big": return new BigTilesLayout(a, c, w, h);
            case "expressive": return new ExpressiveLayout(a, c, w, h);
            case "slate": return new SlateLayout(a, c, w, h);
            default: return null; // "glass" is built by HomeActivity itself
        }
    }

    /** Changes to settings or photos since the screen was built mean it should be rebuilt. */
    static String stamp(Activity a) {
        StringBuilder s = new StringBuilder();
        File cfg = new File(Config.dir(a), "config.json");
        s.append(cfg.lastModified()).append(':');
        for (File f : Wallpapers.list(a)) s.append(f.getName()).append(f.lastModified()).append(',');
        // installed / removed apps also mean a rebuild, so every app stays reachable
        List<String> pkgs = new ArrayList<>();
        for (android.content.pm.ResolveInfo ri : a.getPackageManager().queryIntentActivities(
                new android.content.Intent(android.content.Intent.ACTION_MAIN).addCategory(android.content.Intent.CATEGORY_LEANBACK_LAUNCHER), 0)) {
            pkgs.add(ri.activityInfo.packageName);
        }
        java.util.Collections.sort(pkgs);
        s.append('|').append(pkgs);
        // a console switched on, off or plugged in changes the Big Tiles "Consoles" row and the Sidebar's Sources
        String look = Config.load(a).theme;
        if ("big".equals(look) || "sidebar".equals(look)) for (Inputs.Input in : Inputs.hdmi(a)) s.append('|').append(in.id).append(in.awake);
        // something watched since: Big Tiles fills its "Continue watching" row once per build, so it rebuilds
        // (the other looks refill their row in place on every return to the home screen)
        if ("big".equals(look)) s.append("|w").append(WatchNext.signature(a, new java.util.HashSet<>(Config.load(a).hide)));
        return s.toString();
    }

    // ---------- shared helpers ----------
    int dp(float v) { return Tiles.dp(a, v); }

    static boolean motion() { return ValueAnimator.areAnimatorsEnabled(); }

    /** The photo files (the list is read once per build). */
    List<File> photoFiles() {
        if (files == null) files = Wallpapers.list(a);
        return files;
    }

    /**
     * Photo number i, decoded only when needed, at photoWidth() (the full screen unless the look asks less). The numbering shifts by one
     * every day, so a big photo folder shows a different selection each day. A drawn gradient if none.
     */
    Bitmap photo(int i) {
        List<File> fs = photoFiles();
        int pw = photoW(), ph = photoH();
        if (!fs.isEmpty()) {
            int k = photoKey(i);
            Bitmap b = cache.get(k);
            if (b == null) {
                b = Wallpapers.cover(fs.get(k), pw, ph);
                if (b != null) cache.put(k, b);
            }
            if (b != null) return b;
        }
        if (fallbackPhoto == null) fallbackPhoto = Wallpapers.fallback(pw, ph);
        return fallbackPhoto;
    }

    /** Which photo file photo(i) shows (an index into photoFiles()), or -1 when there are no photo files. */
    int photoKey(int i) {
        List<File> fs = photoFiles();
        return fs.isEmpty() ? -1 : Math.floorMod(i + Calendar.getInstance().get(Calendar.DAY_OF_YEAR), fs.size());
    }

    /** Size photo(i) is decoded at. */
    int photoW() { return Math.min(screenW, photoWidth()); }
    int photoH() { return photoW() * screenH / screenW; }

    /** Widest a photo is decoded: the full screen, so it stays sharp; a look that changes photo often may ask less. */
    int photoWidth() { return screenW; }

    /** One photo for the day, for looks with one fixed background. */
    Bitmap photoOfTheDay() { return photo(0); }

    /** After focus moves inside a scrolling list, keep the whole item (label included) clear of the edge fade. */
    void keepInView(final android.widget.ScrollView s, final View item, final int margin) {
        if (WholeTiles.pages(s)) return; // it moves by whole rows itself
        s.post(() -> {
            android.graphics.Rect r = new android.graphics.Rect();
            item.getDrawingRect(r);
            s.offsetDescendantRectToMyCoords(item, r);
            // the visible band is inside the padding (the fade is drawn at the padding edge)
            int y = s.getScrollY(), top = y + s.getPaddingTop(), bottom = y + s.getHeight() - s.getPaddingBottom();
            if (r.bottom + margin > bottom) s.smoothScrollTo(0, y + r.bottom + margin - bottom);
            else if (r.top - margin < top) s.smoothScrollTo(0, Math.max(0, y - (top - (r.top - margin))));
        });
    }

    static FrameLayout.LayoutParams match() { return new FrameLayout.LayoutParams(-1, -1); }

    FrameLayout.LayoutParams at(int w, int h, int gravity, float l, float t, float r, float b) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(w, h, gravity);
        p.setMargins(dp(l), dp(t), dp(r), dp(b));
        return p;
    }

    TextView text(String s, float sp, String family, int style, int color) {
        TextView t = new TextView(a);
        t.setText(s);
        Ui.size(t, sp);
        t.setTypeface(Typeface.create(family, style));
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    TextClock clock(String format, float sp, String family, int color) {
        TextClock c = new TextClock(a);
        String f12 = format.replace("HH:mm", "h:mm");
        c.setFormat24Hour(format);
        c.setFormat12Hour(f12);
        Ui.size(c, sp);
        c.setTypeface(Typeface.create(family, Typeface.NORMAL));
        c.setTextColor(color);
        c.setIncludeFontPadding(false);
        return c;
    }

    ImageView image(Bitmap b) {
        ImageView iv = new ImageView(a);
        iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
        iv.setImageBitmap(b);
        return iv;
    }

    View gradient(GradientDrawable.Orientation o, int... colors) {
        View v = new View(a);
        v.setBackground(new GradientDrawable(o, colors));
        return v;
    }

    ViewOutlineProvider rounded(float r) {
        final int rr = dp(r);
        return new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), rr); }
        };
    }

    /** This look's accent colour (see Tiles.accent). */
    int accent() { return Tiles.accent(config.theme); }

    /** Highlight ring in the look's accent. */
    android.graphics.drawable.Drawable accentRing(float radius) { return Tiles.ring(a, radius, accent()); }

    GradientDrawable ring(float radius, float width, int color) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(radius));
        g.setColor(Color.TRANSPARENT);
        g.setStroke(dp(width), color);
        return g;
    }

    /** The app's artwork in a rounded box: its TV banner, else its icon, else the Settings gear. */
    FrameLayout art(AppItem it, float radius, float iconDp) { return art(it, radius, iconDp, true); }

    /**
     * clip = false: no outline clip; the banner draws its own rounded corners. Much cheaper for tiles that are turned
     * in 3D (an outline clip on a rotated view is slow to draw on the TV).
     */
    FrameLayout art(AppItem it, float radius, float iconDp, boolean clip) {
        FrameLayout f = new FrameLayout(a);
        f.setClipToOutline(clip);
        f.setOutlineProvider(rounded(radius));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(radius));
        if (it.settings) { bg.setOrientation(GradientDrawable.Orientation.TL_BR); bg.setColors(new int[]{0xFF5B6472, 0xFF2B3039}); }
        else bg.setColor(0xFF1C1F26);
        f.setBackground(bg);
        ImageView iv = new ImageView(a);
        if (it.hasBanner()) {
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(clip ? it.banner() : it.banner(dp(radius)));
            f.addView(iv, match());
        } else {
            iv.setImageDrawable(it.icon != null ? it.icon : new Icons(Icons.GEAR, Color.WHITE));
            int s = dp(it.icon != null ? iconDp : iconDp * 0.75f);
            f.addView(iv, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
        }
        f.setForeground(hairline(radius));
        return f;
    }

    /** A faint light edge, so near-black banners (Apple TV, Stremio, Spotify) don't melt into a dark screen. */
    android.graphics.drawable.Drawable hairline(float radius) {
        GradientDrawable edge = new GradientDrawable();
        edge.setCornerRadius(dp(radius));
        edge.setStroke(Math.max(1, dp(0.5f)), 0x24FFFFFF);
        return edge;
    }

    /**
     * The app's artwork (banner, or icon on its plate) drawn once into a picture of w x h px, corners rounded by
     * radius dp (0 = square). A picture is much cheaper to draw than a view tree when the tile is turned or reshaped.
     */
    Bitmap artBitmap(AppItem it, int w, int h, float radius, float iconDp) {
        FrameLayout art = art(it, radius, iconDp, false);
        art.setForeground(null); // pictures get reshaped (wavy focus, turned tiles): a straight edge line would show
        art.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        art.layout(0, 0, w, h);
        Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(b);
        if (radius > 0) {
            android.graphics.Path clip = new android.graphics.Path();
            clip.addRoundRect(0, 0, w, h, dp(radius), dp(radius), android.graphics.Path.Direction.CW);
            c.clipPath(clip);
        }
        art.draw(c);
        return b;
    }

    /** Make a view a remote-selectable tile. */
    void focusable(View v, AppItem it) {
        v.setFocusable(true);
        v.setFocusableInTouchMode(true);
        v.setClickable(true);
        v.setContentDescription(it.name);
        v.setOnClickListener(it.click);
        AppMenuActivity.attach(v, it.pkg); // hold OK: Uninstall / Hide / App info
    }

    /** Sets a line of text, and takes it out of the layout while it's empty. */
    static void say(TextView t, String s) {
        t.setText(s);
        t.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
    }

    interface FocusExtra { void on(boolean has); }

    /**
     * Expressive's app tile: corners that grow softer on focus (rOff -> rOn dp), a glowing ring in the look's accent
     * just outside the tile (ringGap dp), and a springy pop. `tile` sits inside `holder`, the focusable view.
     */
    View.OnFocusChangeListener expressiveTile(final View holder, View tile, final float rOff, final float rOn, final float ringGap,
                        final float scale, final FocusExtra extra) {
        final Morph morph = new Morph(tile, rOff);
        final GradientDrawable ringGlow = new GradientDrawable(), ringEdge = new GradientDrawable();
        ringGlow.setColor(Color.TRANSPARENT);
        ringGlow.setStroke(dp(5), (accent() & 0x00FFFFFF) | 0x40000000);
        ringEdge.setColor(Color.TRANSPARENT);
        ringEdge.setStroke(dp(2), accent());
        final android.graphics.drawable.Drawable ring = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{ringGlow, ringEdge});
        View.OnFocusChangeListener l = (v, has) -> {
            spring(v, has, scale);
            morph.to(has ? rOn : rOff, r -> {
                ringGlow.setCornerRadius(dp(r + ringGap));
                ringEdge.setCornerRadius(dp(r + ringGap));
                ring.invalidateSelf();
            });
            holder.setForeground(has ? ring : null);
            if (extra != null) extra.on(has);
        };
        holder.setOnFocusChangeListener(l);
        return l;
    }

    /** Spatial spring: a light overshoot on the way in; calm and quick when animations are off. */
    void spring(View v, boolean has, float scale) {
        boolean m = motion();
        float s = has ? (m ? scale : 1f + (scale - 1f) / 3f) : 1f;
        v.animate().scaleX(s).scaleY(s).translationZ(has ? dp(10) : 0)
                .setInterpolator(has && m ? new OvershootInterpolator(1.6f) : new DecelerateInterpolator())
                .setDuration(m ? 320 : 120).start();
    }

    interface RadiusListener { void at(float radiusDp); }

    /** Animates a view's rounded clip (and its background) between two corner radii. */
    final class Morph extends ViewOutlineProvider {
        private final View v;
        private float r;
        private ValueAnimator anim;

        Morph(View v, float start) {
            this.v = v;
            this.r = start;
            v.setOutlineProvider(this);
        }

        @Override public void getOutline(View view, Outline o) { o.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(r)); }

        void to(float target, RadiusListener l) {
            if (anim != null) anim.cancel();
            if (!motion()) { set(target, l); return; }
            anim = ValueAnimator.ofFloat(r, target);
            anim.setDuration(260);
            anim.setInterpolator(new DecelerateInterpolator());
            anim.addUpdateListener(x -> set((float) x.getAnimatedValue(), l));
            anim.start();
        }

        private void set(float radius, RadiusListener l) {
            r = radius;
            if (v.getBackground() instanceof GradientDrawable) ((GradientDrawable) v.getBackground()).setCornerRadius(dp(r));
            v.invalidateOutline();
            l.at(r);
        }
    }

    /** Grow (and optionally lift) a tile when highlighted; gentler when animations are off. */
    void pop(View v, boolean has, float scale, float liftDp) {
        boolean m = motion();
        float s = has ? (m ? scale : 1f + (scale - 1f) / 3f) : 1f;
        v.animate().scaleX(s).scaleY(s).translationY(has && m ? -dp(liftDp) : 0).translationZ(has ? dp(10) : 0)
                .setInterpolator(new DecelerateInterpolator()).setDuration(m ? 220 : 120).start();
    }

    /** Scroll a row sideways so the highlighted item sits fully in view, with a side margin. */
    void keepInRow(final android.widget.HorizontalScrollView s, final View item, final float marginDp) {
        if (WholeTiles.pages(s)) return; // it moves by whole tiles itself
        s.post(() -> {
            int m = dp(marginDp), x = s.getScrollX(), w = s.getWidth();
            android.graphics.Rect r = new android.graphics.Rect();
            item.getDrawingRect(r);
            s.offsetDescendantRectToMyCoords(item, r);
            if (r.right + m > x + w) s.smoothScrollTo(r.right + m - w, 0);
            else if (r.left - m < x) s.smoothScrollTo(Math.max(0, r.left - m), 0);
        });
    }

    /** Two stacked images that crossfade to a new picture. */
    final class Fader {
        final ImageView[] v = new ImageView[2];
        private int front = 0;
        private Bitmap shown;

        Fader(FrameLayout parent) {
            for (int i = 0; i < 2; i++) {
                v[i] = new ImageView(a);
                v[i].setScaleType(ImageView.ScaleType.CENTER_CROP);
                v[i].setAlpha(0f);
                parent.addView(v[i], match());
            }
        }

        void show(Bitmap b) {
            if (b == shown) return;
            boolean first = shown == null;
            shown = b;
            int back = 1 - front;
            v[back].setImageBitmap(b);
            v[back].animate().cancel();
            v[front].animate().cancel();
            if (first || !motion()) { v[back].setAlpha(1f); v[front].setAlpha(0f); }
            else { v[back].animate().alpha(1f).setDuration(500).start(); v[front].animate().alpha(0f).setDuration(500).start(); }
            front = back;
        }
    }
}
