package com.home.tvlauncher;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * "Cinema" (v2 of Spotlight; theme id stays "spotlight"). The screen becomes a cinema frame for the focused app:
 * black letterbox bars, the day's wallpaper photo washed with the app's colour as the backdrop (the wash cross-fades
 * from app to app), its name large in DM Serif Display, and a coverflow row: the centre tile faces you,
 * the others turn 35 degrees away and dim. Essentials as icons in the top bar with the clock.
 * Sizes are dp on a 960 x 540 dp screen.
 */
final class SpotlightLayout extends ThemeLayout {
    private static final float BAR = 60, SIDE = 48, TILE_W = 160, TILE_H = 90, FLOW_Y = 320, NEAR = 184, STEP = 140;
    // the title: 72 sp, shrunk to fit one line of TITLE_W dp, never below 48 sp (then it ends in "...")
    private static final float TITLE_W = 700, TITLE_SP = 72, TITLE_MIN_SP = 48;
    // clear pixels (px, not dp) around each tile picture: a turned tile's edge then falls inside the picture, where the GPU smooths
    // it, instead of on the picture's hard border (which drew as stair-steps)
    private static final int EDGE = 2;

    private V2.AmbientRoot root;
    // the two washes are pictures faded directly: a faded container would be drawn to an extra full-screen buffer
    // first, and with the photo under it that made each move's first frames late on the TV
    private final ImageView[] backs = new ImageView[2];
    private int front = -1;
    private TextView title, sub;
    private final List<View> tiles = new ArrayList<>();
    private float[] dimLevel = new float[0];
    private android.animation.ValueAnimator[] dimAnims = new android.animation.ValueAnimator[0];
    private AppItem shown;

    SpotlightLayout(Activity a, Config c, int w, int h) { super(a, c, w, h); }

    @Override boolean coversWindow() { return true; }

    @Override View build() {
        root = new V2.AmbientRoot(a);
        root.setClipChildren(false);
        // black under the photo: the window background is off, and a wallpaper file with see-through parts mustn't show it
        root.setBackgroundColor(0xFF000000);
        Typeface inter = V2.inter(a);

        // the day's wallpaper photo, sharp, under everything; each app only washes it with its colour
        ImageView photo = new ImageView(a);
        photo.setScaleType(ImageView.ScaleType.CENTER_CROP);
        photo.setImageBitmap(photoOfTheDay());
        root.addView(photo, match());
        for (int i = 0; i < 2; i++) {
            backs[i] = new ImageView(a);
            backs[i].setScaleType(ImageView.ScaleType.FIT_XY);
            backs[i].setAlpha(0f);
            root.addView(backs[i], match());
        }

        // title, left third (no text shadow: the scrim in the backdrop gives the contrast, and a blurred shadow is
        // redrawn on the CPU every time the name changes)
        LinearLayout words = new LinearLayout(a);
        words.setOrientation(LinearLayout.VERTICAL);
        title = text("", 72, "serif", Typeface.NORMAL, 0xFFFFFFFF);
        title.setTypeface(V2.serif(a));
        title.setSingleLine(true);
        title.setEllipsize(TextUtils.TruncateAt.END);
        title.setGravity(Gravity.BOTTOM | Gravity.START); // a fixed height (one 72 sp line), so a shrunk name doesn't move the hint
        words.addView(title, new LinearLayout.LayoutParams(dp(TITLE_W), title.getLineHeight()));
        sub = text("", 20, "sans-serif", Typeface.NORMAL, 0xFFE6E6E6);
        sub.setTypeface(inter);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(dp(500), -2);
        sl.topMargin = dp(9);
        words.addView(sub, sl);
        root.addView(words, at(-2, -2, Gravity.TOP | Gravity.START, SIDE, 110, 0, 0));

        // coverflow
        FrameLayout flow = new FrameLayout(a);
        flow.setClipChildren(false);
        root.addView(flow, match());
        final List<AppItem> items = AppItem.collect(a, config);
        for (int i = 0; i < items.size(); i++) {
            final AppItem it = items.get(i);
            final int index = i;
            // each tile is one picture with its rounded corners baked in: turned in 3D, a plain picture is cheap to
            // draw, while rounded shapes in perspective were slow on the TV
            final ImageView t = new ImageView(a);
            t.setScaleType(ImageView.ScaleType.FIT_XY);
            t.setImageBitmap(withMargin(artBitmap(it, dp(TILE_W), dp(TILE_H), 7, 30), EDGE));
            t.setOutlineProvider(insetRounded(7, EDGE)); // for the centre tile's shadow (no clip)
            focusable(t, it);
            t.setId(View.generateViewId());
            t.setPivotX((dp(TILE_W) + 2 * EDGE) / 2f);
            t.setPivotY((dp(TILE_H) + 2 * EDGE) / 2f);
            t.setCameraDistance(dp(700) * a.getResources().getDisplayMetrics().density);
            final Drawable ring = new android.graphics.drawable.InsetDrawable(ring(7, 2, 0xFFFFFFFF), EDGE);
            t.setOnFocusChangeListener((v, has) -> {
                t.setForeground(has ? ring : null);
                if (has) { arrange(index, true); show(it); }
            });
            FrameLayout.LayoutParams tl = at(dp(TILE_W) + 2 * EDGE, dp(TILE_H) + 2 * EDGE, Gravity.TOP | Gravity.START, 0, 0, 0, 0);
            tl.topMargin = dp(FLOW_Y) - EDGE; // the picture itself stays at FLOW_Y
            flow.addView(t, tl);
            tiles.add(t);
        }
        // Left/Right step through the row in order (every tile has the same layout box and is moved by translation only,
        // so Android's nearest-view search can't)
        for (int i = 0; i < tiles.size(); i++) {
            View t = tiles.get(i);
            t.setNextFocusLeftId(tiles.get(Math.max(0, i - 1)).getId());
            t.setNextFocusRightId(tiles.get(Math.min(tiles.size() - 1, i + 1)).getId());
            t.setNextFocusDownId(t.getId());
        }

        // letterbox bars: essentials and clock in the top one; the bottom one is plain black, as in a cinema
        LinearLayout top = new LinearLayout(a);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.BOTTOM | Gravity.END);
        top.setBackgroundColor(0xFF000000);
        top.setPadding(0, 0, dp(SIDE), dp(9));
        top.setClipChildren(false);
        top.setClipToPadding(false);
        TextClock clock = clock("HH:mm", 22, "sans-serif", 0xFFDDDDDD);
        clock.setTypeface(inter);
        clock.setFontFeatureSettings("tnum");
        clock.setIncludeFontPadding(false);
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
        cl.rightMargin = dp(9);
        cl.bottomMargin = dp(3); // digits centred on the icons' line
        top.addView(clock, cl);
        Essentials.Style es = new Essentials.Style();
        es.icons = "cinema";
        // bare thin icons; the focused one turns white and gets a line under it, like a marquee light
        es.shape = Essentials.Style.BARE;
        es.size = 32; es.gap = 10; es.iconDp = 18; es.weight = 0.75f; es.focusScale = 1.12f;
        es.focusFill = 0xFFFFFFFF; es.icon = 0xFFAAAAAA;
        top.addView(essentials(es).bar);
        root.addView(top, new FrameLayout.LayoutParams(-1, dp(BAR), Gravity.TOP));
        ess.firstRow(flow);

        View bot = new View(a);
        bot.setBackgroundColor(0xFF000000);
        root.addView(bot, new FrameLayout.LayoutParams(-1, dp(BAR), Gravity.BOTTOM));

        dimLevel = new float[tiles.size()];
        dimAnims = new android.animation.ValueAnimator[tiles.size()];
        if (!tiles.isEmpty()) {
            arrange(0, false);
            show(items.get(0));
            tiles.get(0).requestFocus();
        }
        return root;
    }

    /**
     * Coverflow: the focused tile centred and facing you at 1.15; two tiles each side, turned 35 degrees and dimmed,
     * spaced so none covers another, also mid-move (a turned tile is about 134 dp wide on screen). The third and fourth
     * tiles each side are see-through, so they slide in and out of sight instead of popping.
     */
    private void arrange(int focus, boolean animate) {
        boolean m = animate && motion();
        float w = dp(TILE_W) + 2 * EDGE, centre = screenW / 2f;
        for (int i = 0; i < tiles.size(); i++) {
            View t = tiles.get(i);
            int d = i - focus, ad = Math.abs(d);
            float cx = d == 0 ? centre : centre + Math.signum(d) * (dp(NEAR) + (ad - 1) * dp(STEP));
            float x = cx - w / 2f, ry = d == 0 ? 0 : -Math.signum(d) * 35f, k = d == 0 ? 1.15f : 1f;
            float alpha = ad > 2 ? 0f : 1f, z = d == 0 ? dp(12) : -ad;
            t.setTranslationZ(z);
            t.setVisibility(ad > 4 ? View.INVISIBLE : View.VISIBLE);
            final ImageView iv = (ImageView) t;
            final int idx = i;
            float dimTo = d == 0 ? 0f : 0.28f; // enough to step back; more turned white banners a muddy grey
            if (m) {
                t.animate().translationX(x).rotationY(ry).scaleX(k).scaleY(k).alpha(alpha)
                        .setInterpolator(V2.SOFT).setDuration(480).start();
                if (dimAnims[i] != null) dimAnims[i].cancel(); // one per tile, so held keys don't stack them
                dimAnims[i] = null;
                if (dimLevel[i] != dimTo) {
                    android.animation.ValueAnimator an = android.animation.ValueAnimator.ofFloat(dimLevel[i], dimTo);
                    an.setDuration(300);
                    an.addUpdateListener(x2 -> dim(iv, idx, (float) x2.getAnimatedValue()));
                    dimAnims[i] = an;
                    an.start();
                }
            } else {
                t.animate().cancel();
                if (dimAnims[i] != null) dimAnims[i].cancel();
                dimAnims[i] = null;
                t.setTranslationX(x); t.setRotationY(ry); t.setScaleX(k); t.setScaleY(k); t.setAlpha(alpha);
                dim(iv, idx, dimTo);
            }
        }
    }

    /** Darken a tile by a fraction (0.4 = shown at 60 %) with a colour filter: no extra layer to draw. */
    private void dim(ImageView t, int i, float level) {
        dimLevel[i] = level;
        if (level <= 0.001f) { t.clearColorFilter(); return; }
        int g = Math.round(255 * (1 - level));
        t.setColorFilter(new android.graphics.LightingColorFilter(Color.rgb(g, g, g), 0));
    }

    /** Shrink the title in 2 sp steps until the name fits on its line, down to TITLE_MIN_SP. */
    private void fitTitle() {
        android.text.TextPaint p = title.getPaint();
        String s = title.getText().toString();
        float avail = dp(TITLE_W) - title.getPaddingLeft() - title.getPaddingRight(), sp = TITLE_SP;
        Ui.size(title, sp);
        while (sp > TITLE_MIN_SP && p.measureText(s) > avail) Ui.size(title, sp -= 2);
    }

    /** New colour wash and title for the focused app: the wash cross-fades in 400 ms. */
    private void show(AppItem it) {
        if (it == shown) return;
        shown = it;
        title.setText(it.name);
        fitTitle();
        say(sub, it.hint());
        int next = front < 0 ? 0 : 1 - front;
        ImageView nb = backs[next];
        nb.animate().cancel();
        Bitmap pic = drawn.get(it);
        if (pic == null) { pic = backdrop(it); drawn.put(it, pic); }
        nb.setImageBitmap(pic);
        boolean m = motion() && front >= 0;
        if (m) {
            nb.setAlpha(0f);
            nb.animate().alpha(1f).setDuration(400).start();
            backs[front].animate().alpha(0f).setDuration(400).start();
        } else {
            nb.setAlpha(1f);
            if (front >= 0) backs[front].setAlpha(0f);
        }
        front = next;
    }

    /** Backdrops already drawn, by app (a few only). */
    private final java.util.LinkedHashMap<AppItem, Bitmap> drawn = new java.util.LinkedHashMap<AppItem, Bitmap>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<AppItem, Bitmap> e) { return size() > 8; }
    };

    /**
     * The app's colour wash over the photo: its colour as a see-through diagonal gradient, a soft vignette, and a dark
     * scrim at the left behind the title. Drawn once per app into a small picture and shown scaled up to the whole
     * screen (gradients stay smooth).
     */
    private Bitmap backdrop(AppItem it) {
        final int W = 320, H = 180, c = it.color();
        Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
        android.graphics.Canvas cv = new android.graphics.Canvas(out);
        android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        int deep = V2.mix(c, 0xFF000000, 0.35f) & 0x00FFFFFF, darker = V2.mix(c, 0xFF000000, 0.7f) & 0x00FFFFFF;
        p.setShader(new android.graphics.LinearGradient(0, 0, W, H, 0x9E000000 | deep, 0x73000000 | darker,
                android.graphics.Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, W, H, p);
        p.setShader(new android.graphics.RadialGradient(W * 0.7f, H * 0.45f, W * 0.6f, 0x00000000, 0x8C000000,
                android.graphics.Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, W, H, p);
        // scrim behind the title: 45 % black at the left, clear by 70 %
        p.setShader(new android.graphics.LinearGradient(0, 0, W, 0, new int[]{0x73000000, 0x4D000000, 0x00000000},
                new float[]{0f, 0.45f, 0.7f}, android.graphics.Shader.TileMode.CLAMP));
        cv.drawRect(0, 0, W, H, p);
        return out;
    }

    /** The picture with m clear pixels on every side. */
    private static Bitmap withMargin(Bitmap b, int m) {
        Bitmap out = Bitmap.createBitmap(b.getWidth() + 2 * m, b.getHeight() + 2 * m, Bitmap.Config.ARGB_8888);
        new android.graphics.Canvas(out).drawBitmap(b, m, m, null);
        b.recycle();
        return out;
    }

    /** A rounded outline inset by m px (the tile's clear margin). */
    private android.view.ViewOutlineProvider insetRounded(float r, final int m) {
        final int rr = dp(r);
        return new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) {
                o.setRoundRect(m, m, v.getWidth() - m, v.getHeight() - m, rr);
            }
        };
    }

    /** Back: to the first app. */
    @Override boolean backToTop() {
        if (tiles.isEmpty() || tiles.get(0).hasFocus()) return false;
        tiles.get(0).requestFocus();
        return true;
    }
}
