package com.home.tvlauncher;

import android.animation.Animator;
import android.animation.TimeInterpolator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.widget.FrameLayout;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Shared kit for the v2 looks (Top Shelf, Cinema, Expressive+ and later batches): bundled fonts,
 * colour maths, the effects tier, spring timing and ambient motion that stops off screen.
 */
final class V2 {
    private V2() { }

    // ---------- fonts (OFL, Latin subset, res/font) ----------
    private static Typeface inter, serif, flex;

    static Typeface inter(Context c) { if (inter == null) inter = font(c, R.font.inter); return inter; }
    static Typeface serif(Context c) { if (serif == null) serif = font(c, R.font.dm_serif_display); return serif; }
    static Typeface flex(Context c) { if (flex == null) flex = font(c, R.font.roboto_flex); return flex; }

    private static Typeface font(Context c, int id) {
        try { return c.getResources().getFont(id); } catch (Throwable t) { return Typeface.SANS_SERIF; }
    }

    /** The same family at another weight (a missing weight is drawn bolder by Android, as a browser does). */
    static Typeface weight(Typeface t, int w) { return Typeface.create(t, w, false); }

    // ---------- effects tier ----------
    /**
     * The focus glow only on Android 13+ and only when not forced off. A file named "force-lite" in
     * M-o-nAr-c-h's folder turns it off on any box, as on Android 9-12 (for testing).
     */
    static boolean fx(Context c) {
        return android.os.Build.VERSION.SDK_INT >= 33 && !new File(Config.dir(c), "force-lite").exists();
    }

    // ---------- timing ----------
    /** A light spring: overshoots about 14 % (peak near 27 % of the time) and settles. */
    static final TimeInterpolator SPRING = t -> t >= 1f ? 1f : (float) (1 - Math.exp(-6.5 * t) * Math.cos(9.5 * t));
    /** Soft ease-out with no overshoot. */
    static final TimeInterpolator SOFT = t -> (float) (1 - Math.pow(1 - t, 3));

    // ---------- colour ----------
    static int alpha(int c, float a) { return (Math.round(a * 255) << 24) | (c & 0xFFFFFF); }

    static int mix(int a, int b, float t) {
        return Color.rgb(Math.round(Color.red(a) + (Color.red(b) - Color.red(a)) * t),
                Math.round(Color.green(a) + (Color.green(b) - Color.green(a)) * t),
                Math.round(Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t));
    }

    /** OKLCH (L 0..1, C, hue in degrees) to an sRGB colour, clipped into gamut. */
    static int oklch(double L, double C, double hDeg) {
        double h = Math.toRadians(hDeg), a = C * Math.cos(h), b = C * Math.sin(h);
        double l_ = L + 0.3963377774 * a + 0.2158037573 * b;
        double m_ = L - 0.1055613458 * a - 0.0638541728 * b;
        double s_ = L - 0.0894841775 * a - 1.2914855480 * b;
        double l = l_ * l_ * l_, m = m_ * m_ * m_, s = s_ * s_ * s_;
        double r = 4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s;
        double g = -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s;
        double bl = -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s;
        return Color.rgb(gamma(r), gamma(g), gamma(bl));
    }

    private static int gamma(double x) {
        x = Math.max(0, Math.min(1, x));
        double v = x <= 0.0031308 ? 12.92 * x : 1.055 * Math.pow(x, 1 / 2.4) - 0.055;
        return (int) Math.round(v * 255);
    }

    private static double lin(int c) { double v = c / 255.0; return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); }

    /** sRGB to OKLab {L, a, b}. */
    static double[] oklab(int c) {
        double r = lin(Color.red(c)), g = lin(Color.green(c)), b = lin(Color.blue(c));
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        return new double[]{0.2104542553 * l + 0.7936177850 * m - 0.0040720468 * s,
                1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s,
                0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s};
    }

    /** The picture's main hue in OKLCH degrees (chroma-weighted), or Expressive+'s lavender for a grey picture. */
    static double hue(Bitmap b) {
        double grey = hueOf(Tiles.accent("expressive"));
        if (b == null) return grey;
        Bitmap s;
        try { s = Bitmap.createScaledBitmap(b, 32, 18, true); } catch (Throwable t) { return grey; }
        double sa = 0, sb = 0, w = 0;
        for (int y = 0; y < s.getHeight(); y++) for (int x = 0; x < s.getWidth(); x++) {
            double[] lab = oklab(s.getPixel(x, y));
            double ch = Math.hypot(lab[1], lab[2]);
            if (lab[0] < 0.15) continue;
            sa += lab[1] * ch; sb += lab[2] * ch; w += ch;
        }
        if (s != b) s.recycle();
        if (w < 0.5 || Math.hypot(sa, sb) / w < 0.02) return grey;
        return (Math.toDegrees(Math.atan2(sb, sa)) + 360) % 360;
    }

    static double hueOf(int c) { double[] l = oklab(c); return (Math.toDegrees(Math.atan2(l[2], l[1])) + 360) % 360; }

    /**
     * An app's own colour, from its banner (or icon): the strongest hue family, as a clear mid-tone.
     * Grey or black-and-white artwork gives a neutral slate.
     */
    static int appColor(AppItem it) {
        Bitmap src = it.art();
        if (src == null) return 0xFF4A5260;
        Bitmap s;
        try { s = Bitmap.createScaledBitmap(src, 32, 18, true); } catch (Throwable t) { return 0xFF4A5260; }
        float[] hsv = new float[3];
        double[] wt = new double[12], r = new double[12], g = new double[12], bl = new double[12];
        for (int y = 0; y < s.getHeight(); y++) for (int x = 0; x < s.getWidth(); x++) {
            int c = s.getPixel(x, y);
            if (Color.alpha(c) < 128) continue;
            Color.colorToHSV(c, hsv);
            if (hsv[1] < 0.3f || hsv[2] < 0.2f) continue;
            double k = hsv[1] * hsv[2];
            int i = Math.min(11, (int) (hsv[0] / 30f));
            wt[i] += k; r[i] += Color.red(c) * k; g[i] += Color.green(c) * k; bl[i] += Color.blue(c) * k;
        }
        if (s != src) s.recycle();
        int best = 0;
        for (int i = 1; i < 12; i++) if (wt[i] > wt[best]) best = i;
        if (wt[best] < 6) return 0xFF4A5260; // under ~2 % of the picture is coloured
        int c = Color.rgb((int) (r[best] / wt[best]), (int) (g[best] / wt[best]), (int) (bl[best] / wt[best]));
        Color.colorToHSV(c, hsv);
        hsv[1] = Math.max(0.55f, hsv[1]);
        hsv[2] = Math.max(0.55f, Math.min(0.85f, hsv[2]));
        return Color.HSVToColor(hsv);
    }

    // ---------- drawn backgrounds ----------
    /** A linear gradient with colour stops at given positions (0..1), top to bottom or left to right. */
    static Drawable linear(final boolean vertical, final int[] colors, final float[] pos) {
        return new ShaderDrawable() {
            @Override Shader shader(int w, int h) {
                return new LinearGradient(0, 0, vertical ? 0 : w, vertical ? h : 0, colors, pos, Shader.TileMode.CLAMP);
            }
        };
    }

    /** A radial gradient centred at (cx, cy) as fractions of the size, radius rx/ry as fractions of w/h. */
    static Drawable radial(final float cx, final float cy, final float rx, final float ry, final int[] colors, final float[] pos) {
        return new ShaderDrawable() {
            @Override Shader shader(int w, int h) {
                RadialGradient g = new RadialGradient(0, 0, 1, colors, pos, Shader.TileMode.CLAMP);
                android.graphics.Matrix m = new android.graphics.Matrix();
                m.setScale(Math.max(1, rx * w), Math.max(1, ry * h));
                m.postTranslate(cx * w, cy * h);
                g.setLocalMatrix(m);
                return g;
            }
        };
    }

    abstract static class ShaderDrawable extends Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private int sw = -1, sh = -1;
        abstract Shader shader(int w, int h);
        @Override public void draw(Canvas c) {
            int w = getBounds().width(), h = getBounds().height();
            if (w <= 0 || h <= 0) return;
            if (w != sw || h != sh) { p.setShader(shader(w, h)); sw = w; sh = h; }
            c.save();
            c.translate(getBounds().left, getBounds().top);
            c.drawRect(0, 0, w, h, p);
            c.restore();
        }
        @Override public void setAlpha(int a) { p.setAlpha(a); invalidateSelf(); }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { p.setColorFilter(f); invalidateSelf(); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    // ---------- ambient motion ----------
    /**
     * A screen root that runs its slow background animations only while it is on screen, Android's animations
     * are on and someone used the remote lately; they pause when M-o-nAr-c-h is covered or left alone for
     * {@link #REST_AFTER_MS}, and carry on from where they stopped at the next key press.
     */
    static final class AmbientRoot extends FrameLayout {
        /** No key for this long and the background motion rests (it would otherwise redraw for hours). */
        static final long REST_AFTER_MS = 2 * 60 * 1000L;
        private final List<Animator> loops = new ArrayList<>();
        private boolean shown;
        /** When a key was last pressed, or the screen last came back (elapsedRealtime). */
        private long lastUse = android.os.SystemClock.elapsedRealtime();
        private final Runnable rest = this::apply;

        /** Whether the background motion runs (pure, tested). */
        static boolean moves(boolean shown, boolean motion, long sinceUse) {
            return shown && motion && sinceUse < REST_AFTER_MS;
        }

        /** How long until the motion should rest, or -1 when nothing needs to wake (pure, tested). */
        static long restIn(boolean go, boolean any, long sinceUse) {
            return go && any ? Math.max(0, REST_AFTER_MS - sinceUse) : -1;
        }

        /** Marks the look's root, so the screen can find it to report key presses (see {@link #used}). */
        static final Object TAG = new Object();

        AmbientRoot(Context c) { super(c); setTag(TAG); }

        /** Register a (repeating or long) animator; it is started when the screen shows. */
        void loop(Animator an) { loops.add(an); apply(); }

        /** A long one-off animation (e.g. a Ken Burns settle): starts now if on screen, pauses off screen, forgotten when done. */
        void once(final Animator an) {
            loops.add(an);
            an.addListener(new android.animation.AnimatorListenerAdapter() {
                @Override public void onAnimationEnd(Animator x) { loops.remove(an); }
                @Override public void onAnimationCancel(Animator x) { loops.remove(an); }
            });
            apply();
        }

        /** Stop a once() animation and forget it (also when it never started, which sends no cancel event). */
        void drop(Animator an) { if (an == null) return; an.cancel(); loops.remove(an); }

        /** Runnables waiting to run, each with the wrapper actually posted (it forgets itself when it runs). */
        private final java.util.Map<Runnable, Runnable> posted = new java.util.HashMap<>();

        /** postDelayed that is undone if the screen goes away first. */
        void later(final Runnable r, long ms) {
            unlater(r);
            Runnable w = () -> { posted.remove(r); r.run(); };
            posted.put(r, w);
            postDelayed(w, ms);
        }

        /** Undo a later(). */
        void unlater(Runnable r) {
            if (r == null) return;
            Runnable w = posted.remove(r);
            if (w != null) removeCallbacks(w);
        }

        /** Runs or pauses every registered animation as {@link #moves} says, and wakes again when it should rest. */
        private void apply() {
            removeCallbacks(rest);
            long since = android.os.SystemClock.elapsedRealtime() - lastUse;
            boolean go = moves(shown, ThemeLayout.motion(), since);
            for (Animator an : new ArrayList<>(loops)) {
                if (go) { if (an.isPaused()) an.resume(); else if (!an.isStarted()) an.start(); }
                else if (an.isStarted() && !an.isPaused()) an.pause();
            }
            long wake = restIn(go, !loops.isEmpty(), since);
            if (wake >= 0) postDelayed(rest, wake);
        }

        /**
         * A key was pressed anywhere on the screen (the activity calls this, so a key counts even when focus is
         * outside this root, e.g. on the notes card): the motion goes on, or wakes from resting.
         */
        void used() {
            boolean resting = !moves(shown, ThemeLayout.motion(), android.os.SystemClock.elapsedRealtime() - lastUse);
            lastUse = android.os.SystemClock.elapsedRealtime();
            if (resting) apply();
            else if (!loops.isEmpty()) { removeCallbacks(rest); postDelayed(rest, REST_AFTER_MS); }
        }

        /** Reports a key press to the look's root in this window, if the look has one. */
        static void keyDown(android.view.View decor, android.view.KeyEvent e) {
            if (decor == null || e.getAction() != android.view.KeyEvent.ACTION_DOWN) return;
            android.view.View r = decor.findViewWithTag(TAG);
            if (r instanceof AmbientRoot) ((AmbientRoot) r).used();
        }

        @Override protected void onWindowVisibilityChanged(int v) {
            super.onWindowVisibilityChanged(v);
            boolean back = v == VISIBLE && !shown;
            shown = v == VISIBLE;
            if (back) lastUse = android.os.SystemClock.elapsedRealtime(); // coming back counts as use
            apply();
        }

        @Override protected void onDetachedFromWindow() {
            super.onDetachedFromWindow();
            // a copy: cancelling a once() animation removes it from the list
            removeCallbacks(rest);
            for (Animator an : new ArrayList<>(loops)) an.cancel();
            loops.clear();
            for (Runnable w : posted.values()) removeCallbacks(w);
            posted.clear();
        }
    }
}
