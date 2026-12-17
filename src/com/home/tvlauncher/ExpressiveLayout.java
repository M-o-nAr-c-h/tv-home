package com.home.tvlauncher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * "Expressive+" (v2 of Expressive; theme id stays "expressive"). Material 3 Expressive pushed: colours are a tonal
 * palette built from the wallpaper (Material You style, lavender for a grey picture); a hero card with the photo in
 * a window 60 % wide; two grouped rows whose focused tile morphs into an M3 shape (cookie in the first row, clover in
 * the second) with a spring and a glowing ring; the hero name and banner slide in from the direction of the press;
 * a floating toolbar that opens into tabs (Home, Apps, Inputs) when focused. Type: Roboto Flex.
 * Sizes are dp on a 960 x 540 dp screen.
 */
final class ExpressiveLayout extends ThemeLayout {
    private static final float SIDE = 48, TILE_W = 140, TILE_H = 79, GAP = 14, PAD = 17, R_REST = 14;
    private static final float[] ROW_Y = {298, 415};

    private int surf, hi, pri, onp, on, var;
    private boolean fx;
    private LinearLayout words;
    private FrameLayout bannerBox;
    private android.widget.ImageView heroBanner;
    /** Hero banners already drawn, by app (a few only). */
    private final java.util.LinkedHashMap<AppItem, Bitmap> heroPics = new java.util.LinkedHashMap<AppItem, Bitmap>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<AppItem, Bitmap> e) { return size() > 8; }
    };
    private TextView heroName, heroHint;
    private AppItem heroApp;
    private V2.AmbientRoot root;
    private Runnable heroLater;
    private View lastFocused;
    private final List<HorizontalScrollView> rows = new ArrayList<>();
    private View firstTile;

    ExpressiveLayout(Activity a, Config c, int w, int h) { super(a, c, w, h); }

    @Override boolean coversWindow() { return true; }

    @Override View build() {
        fx = V2.fx(a);
        android.graphics.Bitmap photo = photoOfTheDay();
        double h = V2.hue(photo);
        surf = V2.oklch(.17, .025, h); hi = V2.oklch(.25, .045, h); pri = V2.oklch(.84, .12, h);
        onp = V2.oklch(.26, .07, h); on = V2.oklch(.95, .015, h); var = V2.oklch(.78, .035, h);
        Typeface flex = V2.flex(a);

        root = new V2.AmbientRoot(a);
        root.setBackgroundColor(surf);
        root.setClipChildren(false);

        // ---- floating toolbar: clock, then tabs Home / Apps / Inputs (Apps and Inputs unfold on focus) and icons ----
        LinearLayout bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        GradientDrawable bb = new GradientDrawable();
        bb.setCornerRadius(dp(40));
        bb.setColor(hi);
        bar.setBackground(bb);
        bar.setPadding(dp(5), dp(5), dp(5), dp(5));
        bar.setElevation(dp(5));
        TextClock clock = clock("HH:mm", 22, "sans-serif", on);
        clock.setTypeface(flex);
        clock.setFontVariationSettings("'wght' 600");
        clock.setFontFeatureSettings("tnum");
        clock.setPadding(dp(11), 0, dp(10), 0);
        bar.addView(clock);
        Essentials.Style es = new Essentials.Style();
        es.icons = "expressive";
        es.tabs = true; es.fold = true;
        es.size = 34; es.gap = 3; es.iconDp = 18; es.focusScale = 1.1f; es.textSp = 20;
        es.rest = 0; es.restEdge = 0; es.current = V2.alpha(pri, 0.22f);
        es.focusFill = pri; es.focusEdge = pri; es.icon = on; es.focusIcon = onp;
        es.face = flex; es.variation = "'wght' 600, 'wdth' 110";
        bar.addView(essentials(es).bar);
        root.addView(bar, at(-2, -2, Gravity.TOP | Gravity.END, 0, 27, SIDE, 0));

        // ---- hero card ----
        FrameLayout hero = new FrameLayout(a);
        hero.setClipToOutline(true);
        hero.setOutlineProvider(rounded(28));
        GradientDrawable hb = new GradientDrawable();
        hb.setCornerRadius(dp(28));
        hb.setColor(hi);
        hero.setBackground(hb);
        int heroW = screenW - dp(2 * SIDE);
        FrameLayout window = new FrameLayout(a);
        window.setClipToOutline(true);
        window.setOutlineProvider(rounded(20));
        window.addView(image(photo), match());
        hero.addView(window, at(Math.round(heroW * 0.6f), -1, Gravity.END, 0, 12, 12, 12));
        bannerBox = new FrameLayout(a);
        bannerBox.setElevation(dp(10));
        bannerBox.setOutlineProvider(rounded(10));
        heroBanner = new android.widget.ImageView(a);
        heroBanner.setScaleType(android.widget.ImageView.ScaleType.FIT_XY);
        bannerBox.addView(heroBanner, match());
        window.addView(bannerBox, at(dp(180), dp(101), Gravity.BOTTOM | Gravity.START, 18, 0, 0, 18));
        // an optional view-only widget from another app (config "widget"), on the plain right side of the photo
        View widget = WidgetSlot.create(a, config);
        if (widget != null) window.addView(widget, at(dp(250), dp(141), Gravity.END | Gravity.CENTER_VERTICAL, 0, 0, 12, 0));

        words = new LinearLayout(a);
        words.setOrientation(LinearLayout.VERTICAL);
        heroName = text("", 48, "sans-serif", Typeface.NORMAL, on);
        heroName.setTypeface(flex);
        heroName.setFontVariationSettings("'wght' 800, 'wdth' 115");
        heroName.setLetterSpacing(-0.02f);
        heroName.setSingleLine(true);
        heroName.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(heroName, new LinearLayout.LayoutParams(dp(300), -2));
        heroHint = text("", 20, "sans-serif", Typeface.NORMAL, var);
        heroHint.setTypeface(flex);
        heroHint.setSingleLine(true);
        heroHint.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(300), -2);
        hl.topMargin = dp(7);
        words.addView(heroHint, hl);
        hero.addView(words, at(-2, -2, Gravity.CENTER_VERTICAL | Gravity.START, 28, 0, 0, 0)); // the name, centred in the card
        root.addView(hero, at(-1, dp(175), Gravity.TOP, SIDE, 83, SIDE, 0));

        // ---- two grouped rows ----
        List<AppItem> all = AppItem.collect(a, config);
        List<AppItem> yours = new ArrayList<>(), more = new ArrayList<>();
        for (AppItem it : all) {
            if (it.pkg != null && config.apps.contains(it.pkg)) yours.add(it); else more.add(it);
        }
        if (yours.isEmpty() || more.isEmpty()) {
            List<AppItem> list = yours.isEmpty() ? more : yours;
            yours = new ArrayList<>(list.subList(0, Math.min(7, list.size())));
            more = new ArrayList<>(list.subList(Math.min(7, list.size()), list.size()));
        }
        addRow(root, "Your apps", yours, 0);
        if (!more.isEmpty()) addRow(root, "More apps", more, 1);
        if (!rows.isEmpty()) ess.firstRow(rows.get(0));

        if (!all.isEmpty()) showHero(yours.isEmpty() ? all.get(0) : yours.get(0), null, null);
        if (firstTile != null) firstTile.requestFocus();
        return root;
    }

    private void addRow(FrameLayout root, String label, List<AppItem> items, final int r) {
        TextView lab = text(label, 20, "sans-serif", Typeface.NORMAL, var);
        lab.setTypeface(V2.flex(a));
        lab.setFontVariationSettings("'wght' 600");
        root.addView(lab, at(-2, -2, Gravity.TOP | Gravity.START, SIDE, ROW_Y[r] - 32, 0, 0)); // clear of the focus glow

        final HorizontalScrollView s = new WholeTiles.Row(a);
        s.setHorizontalScrollBarEnabled(false);
        s.setHorizontalFadingEdgeEnabled(false);
        s.setClipToPadding(false);
        s.setClipChildren(false);
        s.setPadding(dp(SIDE), dp(PAD), dp(SIDE), dp(PAD));
        LinearLayout line = new LinearLayout(a);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setClipChildren(false);
        s.addView(line, new FrameLayout.LayoutParams(-2, -1));
        root.addView(s, at(-1, dp(TILE_H + 2 * PAD), Gravity.TOP, 0, ROW_Y[r] - PAD, 0, 0));
        rows.add(s);
        for (int i = 0; i < items.size(); i++) {
            final AppItem it = items.get(i);
            final ShapeTile t = new ShapeTile(r == 0 ? COOKIE : CLOVER, artBitmap(it, dp(TILE_W), dp(TILE_H), 0, 34));
            focusable(t, it);
            t.setOnFocusChangeListener((v, has) -> {
                boolean m = motion();
                t.morph(has);
                float k = has ? (m ? 1.08f : 1.03f) : 1f;
                v.animate().scaleX(k).scaleY(k).setInterpolator(has && m ? V2.SPRING : V2.SOFT).setDuration(m ? 520 : 120).start();
                if (has) {
                    keepInRow(s, v, 48);
                    showHero(it, lastFocused, v);
                    lastFocused = v;
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(TILE_W), dp(TILE_H));
            if (i > 0) lp.leftMargin = dp(GAP);
            line.addView(t, lp);
            if (firstTile == null) firstTile = t;
        }
    }

    /** Hero shows the focused app; its words and banner slide in from the side the press came from. */
    private void showHero(AppItem it, View from, View to) {
        if (it == heroApp) return;
        heroApp = it;
        heroName.setText(it.name);
        say(heroHint, it.hint());
        root.unlater(heroLater);
        heroLater = null;
        Bitmap pic = heroPics.get(it);
        if (pic == null && heroPics.isEmpty()) { pic = artBitmap(it, dp(180), dp(101), 10, 40); heroPics.put(it, pic); } // first: at once
        if (pic != null) heroBanner.setImageBitmap(pic);
        else {
            // not drawn yet: wait until focus stops, so holding Left/Right doesn't draw one per app passed
            heroBanner.setImageDrawable(null);
            heroLater = () -> {
                heroLater = null;
                if (heroApp != it) return;
                Bitmap p = artBitmap(it, dp(180), dp(101), 10, 40);
                heroPics.put(it, p);
                heroBanner.setImageBitmap(p);
            };
            root.later(heroLater, 90);
        }
        if (from == null || to == null || !motion() || !from.isAttachedToWindow()) return;
        int[] o = new int[2], n = new int[2];
        from.getLocationOnScreen(o); to.getLocationOnScreen(n);
        int dx = n[0] - o[0], dy = n[1] - o[1];
        float sx = Math.abs(dx) >= Math.abs(dy) ? Math.signum(dx) * dp(35) : 0, sy = Math.abs(dx) >= Math.abs(dy) ? 0 : dp(20);
        slide(words, sx, sy, 420);
        slide(bannerBox, sx, sy, 480);
    }

    private static void slide(View v, float sx, float sy, int ms) {
        v.animate().cancel();
        v.setTranslationX(sx); v.setTranslationY(sy); v.setAlpha(0f);
        v.animate().translationX(0).translationY(0).alpha(1f).setInterpolator(V2.SPRING).setDuration(ms).start();
    }

    @Override boolean backToTop() {
        boolean moved = false;
        for (HorizontalScrollView r : rows) if (r.getScrollX() != 0) { r.smoothScrollTo(0, 0); moved = true; }
        if (firstTile != null && !firstTile.hasFocus()) { firstTile.requestFocus(); moved = true; }
        return moved;
    }

    // ---------- shape morph ----------
    private static final int COOKIE = 0, CLOVER = 1, N = 240; // 20 points per cookie lobe: the outline reads as a curve, not a chain of lines

    /** The glow around each shape, drawn once (blurring a path on every frame was too slow on the TV). */
    private final Bitmap[] glows = new Bitmap[2];
    private static final float GLOW_PAD = 16;

    private Bitmap glow(int kind, int w, int h) {
        if (glows[kind] != null) return glows[kind];
        int pad = dp(GLOW_PAD);
        float[] pts = points(kind, w, h);
        Path p = new Path();
        for (int i = 0; i < N; i++) { if (i == 0) p.moveTo(pts[0] + pad, pts[1] + pad); else p.lineTo(pts[2 * i] + pad, pts[2 * i + 1] + pad); }
        p.close();
        Bitmap b = Bitmap.createBitmap(w + 2 * pad, h + 2 * pad, Bitmap.Config.ARGB_8888);
        Paint g = new Paint(Paint.ANTI_ALIAS_FLAG);
        g.setStyle(Paint.Style.STROKE);
        g.setStrokeWidth(dp(6));
        g.setColor(V2.alpha(pri, 0.7f));
        g.setMaskFilter(new BlurMaskFilter(dp(10), BlurMaskFilter.Blur.NORMAL));
        new Canvas(b).drawPath(p, g);
        glows[kind] = b;
        return b;
    }

    /**
     * A tile that morphs from a rounded rectangle into an M3 shape (cookie or clover) when focused, with a ring that
     * follows the shape and a glow. It paints its artwork (one picture) straight into the shape: no clip, no layer.
     */
    final class ShapeTile extends View {
        private final int kind;
        private final Bitmap art;
        private float[] rest, shape;
        private final Path path = new Path();
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG),
                glowPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final android.graphics.Matrix m = new android.graphics.Matrix();
        private float p;
        private ValueAnimator anim;

        ShapeTile(int kind, Bitmap art) {
            super(a);
            this.kind = kind;
            this.art = art;
            fill.setShader(new BitmapShader(art, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
            ring.setStyle(Paint.Style.STROKE);
            ring.setStrokeWidth(dp(2.5f));
            ring.setStrokeJoin(Paint.Join.ROUND);
            ring.setColor(pri);
            setOutlineProvider(null);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            rest = points(-1, w, h);
            shape = points(kind, w, h);
            m.setScale((float) w / art.getWidth(), (float) h / art.getHeight());
            fill.getShader().setLocalMatrix(m);
            setP(p);
        }

        void morph(boolean on) {
            if (anim != null) anim.cancel();
            float to = on ? 1f : 0f;
            if (!motion()) { setP(to); return; }
            anim = ValueAnimator.ofFloat(p, to);
            anim.setDuration(on ? 620 : 300);
            anim.setInterpolator(on ? V2.SPRING : V2.SOFT);
            anim.addUpdateListener(x -> setP((float) x.getAnimatedValue()));
            anim.start();
        }

        private void setP(float v) {
            p = v;
            if (rest != null && p > 0.001f) {
                path.rewind();
                for (int i = 0; i < N; i++) {
                    float x = rest[2 * i] + (shape[2 * i] - rest[2 * i]) * p, y = rest[2 * i + 1] + (shape[2 * i + 1] - rest[2 * i + 1]) * p;
                    if (i == 0) path.moveTo(x, y); else path.lineTo(x, y);
                }
                path.close();
            }
            invalidate();
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w == 0 || rest == null) return;
            if (p <= 0.001f) { float r = dp(R_REST); c.drawRoundRect(0, 0, w, h, r, r, fill); return; }
            float k = Math.min(1f, Math.max(0f, p));
            if (fx) {
                glowPaint.setAlpha(Math.round(255 * k));
                int pad = dp(GLOW_PAD);
                c.drawBitmap(glow(kind, w, h), -pad, -pad, glowPaint);
            }
            c.drawPath(path, fill);
            ring.setAlpha(Math.round(255 * k));
            c.drawPath(path, ring);
        }
    }

    /** N points around the outline: -1 = the rounded-rect rest shape, else cookie or clover. */
    private float[] points(int kind, int w, int h) {
        float[] out = new float[2 * N];
        double a2 = w / 2.0, b2 = h / 2.0, r = dp(R_REST);
        for (int k = 0; k < N; k++) {
            double t = k * Math.PI * 2 / N, c = Math.cos(t), s = Math.sin(t), x, y;
            if (kind < 0) {
                double ang = Math.atan2(s * b2, c * a2), dx = Math.cos(ang), dy = Math.sin(ang);
                double R = rayRect(dx, dy, a2, b2, r);
                x = dx * R; y = dy * R;
            } else {
                double se = Math.pow(Math.pow(Math.abs(c), 4) + Math.pow(Math.abs(s), 4), -0.25);
                double m = kind == COOKIE ? .955 + .045 * Math.cos(12 * t) : .9 - .1 * Math.cos(4 * t);
                x = a2 * c * se * m; y = b2 * s * se * m;
            }
            out[2 * k] = (float) (x + a2);
            out[2 * k + 1] = (float) (y + b2);
        }
        return out;
    }

    /** Distance along a ray from the centre to a rounded rectangle's edge (bisection on its signed distance). */
    private static double rayRect(double cx, double cy, double a, double b, double r) {
        double lo = 0, hi = a + b;
        for (int k = 0; k < 28; k++) {
            double s = (lo + hi) / 2, x = Math.abs(s * cx), y = Math.abs(s * cy), qx = x - a + r, qy = y - b + r;
            double d = Math.hypot(Math.max(qx, 0), Math.max(qy, 0)) + Math.min(Math.max(qx, qy), 0) - r;
            if (d > 0) hi = s; else lo = s;
        }
        return lo;
    }
}
