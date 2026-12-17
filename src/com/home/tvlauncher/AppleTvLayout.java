package com.home.tvlauncher;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.AccelerateDecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * "Top Shelf" (v2 of Apple TV style; theme id stays "appletv"). The empty top of the screen becomes a shelf that
 * fills with the focused app's colour and name; two rows of 16:9 tiles below. The focused tile grows, tilts
 * toward the last press and a white sheen sweeps across it. Clock and essentials in a frosted pill, top right.
 * Type: Inter. Colour source: the focused app's own colour. Sizes are dp on a 960 x 540 dp screen.
 */
final class AppleTvLayout extends ThemeLayout {
    private static final int BASE = 0xFF0B0D10, TEXT = 0xFFF5F5F7, SECONDARY = 0xFFC7C7CC;
    private static final float SIDE = 48, TILE_W = 176, TILE_H = 99, GAP = 20, ROW1_Y = 292, PITCH = 117, PAD = 20, R = 9;
    private static final int FIRST_ROW = 7;

    private TextView name, hint;
    private View wash;
    private int washColor = 0xFF333840;
    private ValueAnimator washAnim;
    private final List<HorizontalScrollView> rows = new ArrayList<>();
    private View firstTile, lastFocused;

    AppleTvLayout(Activity a, Config config, int screenW, int screenH) { super(a, config, screenW, screenH); }

    @Override boolean coversWindow() { return true; }

    @Override View build() {
        V2.AmbientRoot root = new V2.AmbientRoot(a);
        root.setClipChildren(false);
        Typeface inter = V2.inter(a), semi = V2.weight(inter, 600);

        // the photo, faint, fading out toward the rows, drawn once into one picture with the base colour (one layer
        // to draw instead of three); it drifts 2 % over 40 s and back. Below it, the base colour only.
        View below = new View(a);
        below.setBackgroundColor(BASE);
        root.addView(below, at(-1, -1, Gravity.TOP, 0, 330, 0, 0));
        ImageView photo = new ImageView(a);
        photo.setScaleType(ImageView.ScaleType.FIT_XY);
        photo.setImageBitmap(shelfPicture());
        root.addView(photo, at(-1, dp(350), Gravity.TOP, -10, -10, -10, 0));
        if (motion()) {
            photo.setPivotX(screenW / 2f);
            ObjectAnimator drift = ObjectAnimator.ofPropertyValuesHolder(photo,
                    PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, 1.02f), PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, 1.02f),
                    PropertyValuesHolder.ofFloat(View.TRANSLATION_X, 0f, -dp(6)));
            drift.setDuration(40_000);
            drift.setRepeatCount(ValueAnimator.INFINITE);
            drift.setRepeatMode(ValueAnimator.REVERSE);
            drift.setInterpolator(new AccelerateDecelerateInterpolator());
            root.loop(drift);
        }

        // the shelf wash: the focused app's colour at 45 %, strongest top left, fading to the photo at the edges
        wash = new View(a);
        Drawable wd = V2.radial(0.25f, 0f, 1.3f, 340f / 250f, new int[]{0x73FFFFFF, 0x73FFFFFF, 0x00FFFFFF}, new float[]{0f, 0.25f, 0.72f});
        wd.setColorFilter(new PorterDuffColorFilter(washColor, PorterDuff.Mode.SRC_IN));
        wash.setBackground(wd);
        root.addView(wash, at(-1, dp(250), Gravity.TOP, 0, 0, 0, 0));

        // shelf text: app name 44 sp semibold, one-line hint 20 sp
        LinearLayout shelf = new LinearLayout(a);
        shelf.setOrientation(LinearLayout.VERTICAL);
        name = text("", 44, "sans-serif", Typeface.NORMAL, TEXT);
        name.setTypeface(semi);
        name.setLetterSpacing(-0.02f);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        // no text shadow: a blurred shadow is redrawn on the CPU every time the name changes (slow frames)
        shelf.addView(name, new LinearLayout.LayoutParams(dp(650), -2));
        hint = text("", 20, "sans-serif", Typeface.NORMAL, SECONDARY);
        hint.setTypeface(inter);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(dp(650), -2);
        hl.topMargin = dp(7);
        shelf.addView(hint, hl);
        root.addView(shelf, at(-2, -2, Gravity.TOP | Gravity.START, SIDE, 125, 0, 0));

        // frosted pill, top right: clock 24 sp, then the essentials
        LinearLayout pill = new LinearLayout(a);
        pill.setOrientation(LinearLayout.HORIZONTAL);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setClipChildren(false);
        pill.setClipToPadding(false);
        GradientDrawable pb = new GradientDrawable();
        pb.setCornerRadius(dp(40));
        pb.setColor(0x2EFFFFFF);
        pb.setStroke(dp(1), 0x33FFFFFF);
        pill.setBackground(pb);
        pill.setPadding(dp(16), dp(5), dp(6), dp(5));
        TextClock clock = clock("HH:mm", 24, "sans-serif", TEXT);
        clock.setTypeface(semi);
        clock.setFontFeatureSettings("tnum");
        LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
        cl.rightMargin = dp(7);
        pill.addView(clock, cl);
        Essentials.Style es = new Essentials.Style();
        es.icons = "shelf";
        es.size = 36; es.gap = 5; es.iconDp = 18; es.focusScale = 1.12f;
        es.rest = 0; es.restEdge = 0; es.focusFill = TEXT; es.focusEdge = TEXT; es.icon = TEXT; es.focusIcon = BASE;
        pill.addView(essentials(es).bar);
        root.addView(pill, at(-2, -2, Gravity.TOP | Gravity.END, 0, 27, SIDE, 0));

        // two rows of tiles
        List<AppItem> items = AppItem.collect(a, config);
        List<List<AppItem>> split = new ArrayList<>();
        split.add(new ArrayList<>(items.subList(0, Math.min(FIRST_ROW, items.size()))));
        if (items.size() > FIRST_ROW) split.add(new ArrayList<>(items.subList(FIRST_ROW, items.size())));
        for (int r = 0; r < split.size(); r++) {
            HorizontalScrollView s = row(split.get(r));
            root.addView(s, at(-1, dp(TILE_H + 2 * PAD), Gravity.TOP, 0, ROW1_Y - PAD + r * PITCH, 0, 0));
            rows.add(s);
        }
        if (!rows.isEmpty()) ess.firstRow(rows.get(0));

        if (!items.isEmpty()) { show(items.get(0), false); }
        if (firstTile != null) firstTile.requestFocus();
        return root;
    }

    private HorizontalScrollView row(List<AppItem> items) {
        final HorizontalScrollView s = new WholeTiles.Row(a);
        s.setHorizontalScrollBarEnabled(false);
        s.setClipToPadding(false);
        s.setClipChildren(false);
        s.setHorizontalFadingEdgeEnabled(false);
        s.setPadding(dp(SIDE), dp(PAD), dp(SIDE), dp(PAD));
        LinearLayout line = new LinearLayout(a);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setClipChildren(false);
        s.addView(line, new FrameLayout.LayoutParams(-2, -1));
        for (int i = 0; i < items.size(); i++) {
            View t = tile(items.get(i), s);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(TILE_W), dp(TILE_H));
            if (i > 0) lp.leftMargin = dp(GAP);
            line.addView(t, lp);
            if (firstTile == null) firstTile = t;
        }
        return s;
    }

    private View tile(final AppItem it, final HorizontalScrollView s) {
        // the artwork is one picture with its corners rounded in (cheap to draw, also when tilted); the sheen draws its
        // own rounded shape with a smoothed paint, so the tile never clips to its outline (a clip on a tilted tile
        // showed stair-steps along the corners)
        final FrameLayout t = new FrameLayout(a);
        t.setOutlineProvider(rounded(R));
        // EDGE clear pixels round the picture (as in Cinema): when the tile tilts on focus, its edge falls inside the
        // picture, where the GPU smooths it, instead of on the picture's hard border, which showed stair-steps.
        // The picture is EDGE larger on each side so the artwork keeps its size; the hairline moves to the tile.
        final int EDGE = 2;
        ImageView pic = new ImageView(a);
        pic.setScaleType(ImageView.ScaleType.FIT_XY);
        android.graphics.Bitmap art = artBitmap(it, dp(TILE_W), dp(TILE_H), R, 40);
        android.graphics.Bitmap edged = android.graphics.Bitmap.createBitmap(art.getWidth() + 2 * EDGE, art.getHeight() + 2 * EDGE,
                android.graphics.Bitmap.Config.ARGB_8888);
        new android.graphics.Canvas(edged).drawBitmap(art, EDGE, EDGE, null);
        art.recycle();
        pic.setImageBitmap(edged);
        t.setClipChildren(false);
        t.addView(pic, new FrameLayout.LayoutParams(edged.getWidth(), edged.getHeight(), Gravity.CENTER));
        final android.graphics.drawable.Drawable line = hairline(R);
        t.setForeground(line);
        final Sheen shine = new Sheen(dp(R), EDGE);
        final View sheen = new View(a);
        sheen.setBackground(shine);
        t.addView(sheen, new FrameLayout.LayoutParams(-1, -1));
        final android.animation.ValueAnimator[] sweep = new android.animation.ValueAnimator[1];
        focusable(t, it);
        t.setPivotX(dp(TILE_W) / 2f);
        t.setPivotY(dp(TILE_H) / 2f);
        t.setCameraDistance(dp(900) * 1.5f);
        final Drawable ring = ring(R, 2, 0xEBFFFFFF);
        t.setOnFocusChangeListener((v, has) -> {
            boolean m = motion();
            if (has) {
                float rx = 0, ry = 0;
                if (m && lastFocused != null && lastFocused != v && lastFocused.isAttachedToWindow()) {
                    // tilt toward the last press (kept while the tile stays focused)
                    int[] o = new int[2], n = new int[2];
                    lastFocused.getLocationOnScreen(o); v.getLocationOnScreen(n);
                    int dx = n[0] - o[0], dy = n[1] - o[1];
                    if (Math.abs(dx) >= Math.abs(dy)) ry = Math.signum(dx) * 6f; else rx = -Math.signum(dy) * 6f;
                }
                lastFocused = v;
                t.setForeground(ring);
                float k = m ? 1.12f : 1.04f;
                v.animate().scaleX(k).scaleY(k).rotationX(rx).rotationY(ry).translationZ(dp(12))
                        .setInterpolator(V2.SOFT).setDuration(m ? 320 : 120).start();
                if (m) {
                    if (sweep[0] != null) sweep[0].cancel();
                    sweep[0] = android.animation.ValueAnimator.ofFloat(-1f, 1f);
                    sweep[0].setDuration(600);
                    sweep[0].setInterpolator(V2.SOFT);
                    sweep[0].addUpdateListener(an -> shine.setPos((float) an.getAnimatedValue()));
                    sweep[0].start();
                }
                keepInRow(s, v, 62);
                show(it, true);
            } else {
                t.setForeground(line); // back to the resting hairline
                if (sweep[0] != null) sweep[0].cancel();
                shine.setPos(Sheen.OFF);
                v.animate().scaleX(1f).scaleY(1f).rotationX(0).rotationY(0).translationZ(0)
                        .setInterpolator(V2.SOFT).setDuration(m ? 260 : 120).start();
            }
        });
        return t;
    }

    /** The photo is only drawn into the 1280 px shelf picture, so decoding it bigger would just cost memory. */
    @Override int photoWidth() { return 1280; }

    /** Base colour, the photo of the day at 30 % (cover-cropped) and the fade to the base, as one bitmap. */
    private android.graphics.Bitmap shelfPicture() {
        int w = 1280, h = Math.round(w * 350f / 980f);
        android.graphics.Bitmap out = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
        android.graphics.Canvas c = new android.graphics.Canvas(out);
        c.drawColor(BASE);
        android.graphics.Bitmap p = photoOfTheDay();
        float k = Math.max((float) w / p.getWidth(), (float) h / p.getHeight());
        float pw = p.getWidth() * k, ph = p.getHeight() * k;
        android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG);
        paint.setAlpha(77);
        c.drawBitmap(p, null, new android.graphics.RectF((w - pw) / 2, (h - ph) / 2, (w + pw) / 2, (h + ph) / 2), paint);
        android.graphics.Paint fade = new android.graphics.Paint();
        fade.setShader(new android.graphics.LinearGradient(0, 0, 0, h, new int[]{V2.alpha(BASE, 0), V2.alpha(BASE, 0), BASE},
                new float[]{0f, 0.55f, 1f}, android.graphics.Shader.TileMode.CLAMP));
        c.drawRect(0, 0, w, h, fade);
        return out;
    }

    /** The shelf shows the focused app: its name, hint and colour (the colour cross-fades in 300 ms). */
    private void show(AppItem it, boolean animate) {
        name.setText(it.name);
        say(hint, it.hint());
        final int from = washColor, to = it.color();
        if (washAnim != null) washAnim.cancel();
        if (!animate || !motion()) { tint(to); return; }
        washAnim = ValueAnimator.ofArgb(from, to);
        washAnim.setDuration(300);
        washAnim.addUpdateListener(x -> tint((int) x.getAnimatedValue()));
        washAnim.start();
    }

    private void tint(int c) {
        washColor = c;
        wash.getBackground().setColorFilter(new PorterDuffColorFilter(c, PorterDuff.Mode.SRC_IN));
    }

    /** Back: to the first app of the top row, rows scrolled to the start. */
    @Override boolean backToTop() {
        boolean moved = false;
        for (HorizontalScrollView r : rows) if (r.getScrollX() != 0) { r.smoothScrollTo(0, 0); moved = true; }
        if (firstTile != null && !firstTile.hasFocus()) { firstTile.requestFocus(); moved = true; }
        return moved;
    }

    /**
     * The focus sheen: a bright band at 15 degrees swept across the picture, drawn inside the picture's rounded shape
     * with a smoothed paint, so the tile needs no outline clip while it is tilted.
     */
    static final class Sheen extends android.graphics.drawable.Drawable {
        static final float OFF = 2f;
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Matrix m = new android.graphics.Matrix();
        private final float radius;
        private final int inset;
        private android.graphics.LinearGradient band;
        /** Where the band is: -1 (left edge) to 1 (right edge); anything outside draws nothing. */
        private float pos = OFF;

        Sheen(float radius, int inset) { this.radius = radius; this.inset = inset; }

        /** Whether a band position draws anything (pure, tested). */
        static boolean visible(float pos) { return pos > -1f && pos < 1f; }

        void setPos(float p) { pos = p; invalidateSelf(); }

        @Override protected void onBoundsChange(android.graphics.Rect b) {
            float half = b.width() * 0.225f;
            band = new android.graphics.LinearGradient(-half, 0, half, 0, new int[]{0x00FFFFFF, 0x80FFFFFF, 0x00FFFFFF},
                    new float[]{0f, 0.5f, 1f}, android.graphics.Shader.TileMode.CLAMP);
            paint.setShader(band);
        }

        @Override public void draw(android.graphics.Canvas c) {
            if (!visible(pos) || band == null) return;
            android.graphics.Rect b = getBounds();
            m.setRotate(15);
            m.postTranslate(b.exactCenterX() + pos * b.width() * 0.9f, b.exactCenterY());
            band.setLocalMatrix(m);
            c.drawRoundRect(b.left + inset, b.top + inset, b.right - inset, b.bottom - inset, radius, radius, paint);
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { paint.setColorFilter(cf); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }
}
