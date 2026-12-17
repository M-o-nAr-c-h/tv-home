package com.home.tvlauncher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * "Slate": a dark slate screen with a terracotta accent. A glass card at the top shows the highlighted
 * app over the photo of the day; below it, "Your apps" (the ones set in the config) and "More apps".
 * Sizes are dp on a 960 x 540 dp TV screen.
 */
final class SlateLayout extends ThemeLayout {
    static final int SLATE = 0xFF0E1318, OBSIDIAN = 0xFF090C11, TERRACOTTA = 0xFFE06A3B, CORAL = 0xFFF28E63;
    private static final int MUTED = 0xFF8E97A6, PANEL = 0xCC161C26, PANEL_EDGE = 0xFF283040;
    private static final float SIDE = 52, TILE_W = 150, TILE_H = 84, GAP = 14, RING_GAP = 4;

    private ImageView heroBanner;
    private TextView heroName, heroHint, heroLabel;
    private final List<HorizontalScrollView> rows = new ArrayList<>();

    SlateLayout(Activity a, Config c, int w, int h) { super(a, c, w, h); }

    @Override View build() {
        FrameLayout root = new FrameLayout(a);
        root.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{SLATE, OBSIDIAN}));
        root.setClipChildren(false);
        // a soft terracotta glow behind the top card
        GradientDrawable glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        glow.setGradientCenter(0.25f, 0.2f);
        glow.setGradientRadius(screenW * 0.55f);
        glow.setColors(new int[]{0x26E06A3B, 0x0AE06A3B, 0x00000000});
        View glowV = new View(a);
        glowV.setBackground(glow);
        root.addView(glowV, match());

        // ---- top bar: name left; clock and gear right ----
        LinearLayout brand = new LinearLayout(a);
        brand.setOrientation(LinearLayout.HORIZONTAL);
        brand.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(a);
        GradientDrawable dg = new GradientDrawable();
        dg.setShape(GradientDrawable.OVAL);
        dg.setColor(TERRACOTTA);
        dot.setBackground(dg);
        brand.addView(dot, new LinearLayout.LayoutParams(dp(9), dp(9)));
        TextView name = text("M-o-nAr-c-h", 16, "sans-serif-medium", Typeface.NORMAL, Color.WHITE);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-2, -2);
        np.leftMargin = dp(9);
        brand.addView(name, np);
        root.addView(brand, at(-2, -2, Gravity.TOP | Gravity.START, SIDE, 26, 0, 0));

        LinearLayout right = new LinearLayout(a);
        right.setOrientation(LinearLayout.HORIZONTAL);
        right.setGravity(Gravity.CENTER_VERTICAL);
        right.setClipChildren(false);
        TextView date = clock("EEE d MMM", 13, "sans-serif", MUTED);
        right.addView(date);
        TextView time = clock("HH:mm", 15, "sans-serif-medium", Color.WHITE);
        LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(-2, -2);
        tp.leftMargin = dp(12);
        right.addView(time, tp);
        Essentials.Style es = new Essentials.Style();
        es.icons = "slate";
        es.size = 40; es.gap = 10; es.iconDp = 18; es.focusScale = 1.12f;
        es.rest = 0x14FFFFFF; es.restEdge = 0;
        es.focusFill = TERRACOTTA; es.focusEdge = TERRACOTTA; // a filled circle: a thin ring alone was easy to miss
        es.icon = 0xFFD5DAE2; es.focusIcon = 0xFFFFFFFF;
        LinearLayout.LayoutParams gp = new LinearLayout.LayoutParams(-2, -2);
        gp.leftMargin = dp(16);
        right.addView(essentials(es).bar, gp);
        root.addView(right, at(-2, -2, Gravity.TOP | Gravity.END, 0, 28, SIDE, 0));

        // ---- top card: the highlighted app over the photo of the day ----
        FrameLayout hero = new FrameLayout(a);
        hero.setClipToOutline(true);
        hero.setOutlineProvider(rounded(16));
        GradientDrawable heroBg = new GradientDrawable();
        heroBg.setCornerRadius(dp(16));
        heroBg.setColor(PANEL);
        hero.setBackground(heroBg);
        // photo on the right half, fading into the card on the left
        ImageView photo = image(photoOfTheDay());
        hero.addView(photo, new FrameLayout.LayoutParams(dp(560), -1, Gravity.END));
        hero.addView(gradient(GradientDrawable.Orientation.LEFT_RIGHT, 0xFF161C26, 0xE6161C26, 0x66161C26, 0x00161C26),
                new FrameLayout.LayoutParams(dp(560), -1, Gravity.END));
        hero.addView(gradient(GradientDrawable.Orientation.LEFT_RIGHT, 0xFF161C26, 0xFF161C26), new FrameLayout.LayoutParams(dp(300), -1, Gravity.START));
        // terracotta outline with a soft outer glow
        GradientDrawable edge = new GradientDrawable();
        edge.setCornerRadius(dp(16));
        edge.setColor(Color.TRANSPARENT);
        edge.setStroke(dp(1.5f), 0xCCE06A3B);
        hero.setForeground(edge);

        LinearLayout words = new LinearLayout(a);
        words.setOrientation(LinearLayout.VERTICAL);
        heroLabel = text("YOUR APPS", 16, "sans-serif-medium", Typeface.NORMAL, CORAL);
        heroLabel.setLetterSpacing(0.12f);
        words.addView(heroLabel);
        heroName = text("", 26, "sans-serif-medium", Typeface.NORMAL, Color.WHITE);
        // the family card sits in the hero right of the title: then the title gets two lines in the space left of it
        boolean card = NoteCard.shows(a, "slate");
        if (card) heroName.setMaxLines(2); else heroName.setSingleLine(true);
        heroName.setEllipsize(TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams hn = new LinearLayout.LayoutParams(dp(card ? 150 : 330), -2);
        hn.topMargin = dp(8);
        words.addView(heroName, hn);
        heroHint = text("", 16, "sans-serif", Typeface.NORMAL, 0xB3FFFFFF);
        LinearLayout.LayoutParams hh = new LinearLayout.LayoutParams(-2, -2);
        hh.topMargin = dp(6);
        words.addView(heroHint, hh);
        hero.addView(words, at(-2, -2, Gravity.CENTER_VERTICAL | Gravity.START, 26, 0, 0, 0));

        // the app's banner, floating on the photo
        FrameLayout bannerBox = new FrameLayout(a);
        bannerBox.setClipToOutline(true);
        bannerBox.setOutlineProvider(rounded(10));
        bannerBox.setElevation(dp(8));
        GradientDrawable bb = new GradientDrawable();
        bb.setCornerRadius(dp(10));
        bb.setColor(0xFF1C222D);
        bannerBox.setBackground(bb);
        heroBanner = new ImageView(a);
        heroBanner.setScaleType(ImageView.ScaleType.CENTER_CROP);
        bannerBox.addView(heroBanner, match());
        hero.addView(bannerBox, at(dp(192), dp(108), Gravity.CENTER_VERTICAL | Gravity.END, 0, 0, 40, 0));

        root.addView(hero, at(-1, dp(168), Gravity.TOP, SIDE, 76, SIDE, 0));

        // ---- rows ----
        List<AppItem> all = AppItem.collect(a, config);
        List<AppItem> yours = new ArrayList<>(), more = new ArrayList<>();
        for (AppItem it : all) {
            if (it.pkg != null && config.apps.contains(it.pkg)) yours.add(it); else more.add(it);
        }
        if (yours.isEmpty()) { yours.addAll(more); more.clear(); }

        LinearLayout body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setClipChildren(false);
        root.addView(body, at(-1, -2, Gravity.TOP, 0, 252, 0, 0));
        View first = addRow(body, "YOUR APPS", yours, 0);
        ess.firstRow(rows.get(0));
        if (!more.isEmpty()) addRow(body, "MORE APPS", more, 14);

        if (first != null) first.requestFocus();
        return root;
    }

    @Override boolean backToTop() {
        boolean moved = false;
        for (HorizontalScrollView r : rows) if (r.getScrollX() != 0) { r.smoothScrollTo(0, 0); moved = true; }
        if (rows.isEmpty()) return false;
        View firstCell = ((LinearLayout) rows.get(0).getChildAt(0)).getChildAt(0);
        if (firstCell != null && !firstCell.hasFocus()) { firstCell.requestFocus(); moved = true; }
        return moved;
    }

    private View addRow(LinearLayout body, String title, List<AppItem> items, float topGap) {
        TextView h = text(title, 16, "sans-serif-medium", Typeface.NORMAL, MUTED);
        h.setLetterSpacing(0.14f);
        LinearLayout.LayoutParams hp = new LinearLayout.LayoutParams(-2, -2);
        hp.leftMargin = dp(SIDE);
        hp.topMargin = dp(topGap);
        hp.bottomMargin = dp(4);
        body.addView(h, hp);

        final HorizontalScrollView s = new WholeTiles.Row(a);
        s.setHorizontalScrollBarEnabled(false);
        s.setHorizontalFadingEdgeEnabled(false);
        s.setClipToPadding(false);
        s.setClipChildren(false);
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        row.setClipToPadding(false); // the row's own side margin must not clip the highlighted tile
        row.setPadding(dp(SIDE - RING_GAP), dp(4), dp(SIDE), dp(4));
        s.addView(row);
        body.addView(s, new LinearLayout.LayoutParams(-1, -2));
        rows.add(s);

        View first = null;
        for (int i = 0; i < items.size(); i++) {
            final AppItem it = items.get(i);
            final FrameLayout holder = new FrameLayout(a);
            holder.setClipChildren(false);
            FrameLayout t = art(it, 10, 40);
            t.setElevation(dp(2));
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(dp(TILE_W), dp(TILE_H));
            lp.setMargins(dp(RING_GAP), dp(RING_GAP), dp(RING_GAP), dp(RING_GAP));
            holder.addView(t, lp);
            focusable(holder, it);
            final Drawable ring = terracottaRing();
            final String section = title;
            holder.setOnFocusChangeListener((v, has) -> {
                pop(v, has, 1.06f, 0);
                holder.setForeground(has ? ring : null);
                if (has) { showHero(it, section); keepInRow(s, holder); }
            });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
            if (i > 0) cl.leftMargin = dp(GAP - 2 * RING_GAP);
            row.addView(holder, cl);
            if (first == null) first = holder;
        }
        return first;
    }

    private void showHero(AppItem it, String section) {
        heroLabel.setText(section);
        heroName.setText(it.name);
        say(heroHint, it.hint());
        Drawable b = it.banner();
        if (b != null) {
            heroBanner.setScaleType(ImageView.ScaleType.CENTER_CROP);
            heroBanner.setImageDrawable(b);
            heroBanner.setPadding(0, 0, 0, 0);
        } else {
            heroBanner.setScaleType(ImageView.ScaleType.FIT_CENTER);
            heroBanner.setImageDrawable(it.icon != null ? it.icon : new Icons(Icons.GEAR, Color.WHITE));
            heroBanner.setPadding(dp(30), dp(22), dp(30), dp(22));
        }
    }

    /** A terracotta ring with a faint wider glow around it. */
    private Drawable terracottaRing() {
        GradientDrawable glow = new GradientDrawable();
        glow.setCornerRadius(dp(10 + RING_GAP));
        glow.setColor(Color.TRANSPARENT);
        glow.setStroke(dp(4), 0x40E06A3B);
        GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(dp(10 + RING_GAP));
        ring.setColor(Color.TRANSPARENT);
        ring.setStroke(dp(2), TERRACOTTA);
        return new LayerDrawable(new Drawable[]{glow, ring});
    }

    /** Scroll a row sideways so the highlighted tile sits fully on screen, with the side margin. */
    private void keepInRow(final HorizontalScrollView s, final View item) {
        if (WholeTiles.pages(s)) return; // it moves by whole tiles itself
        s.post(() -> {
            int m = dp(SIDE), x = s.getScrollX(), w = s.getWidth();
            android.graphics.Rect r = new android.graphics.Rect();
            item.getDrawingRect(r);
            s.offsetDescendantRectToMyCoords(item, r);
            if (r.right + m > x + w) s.smoothScrollTo(r.right + m - w, 0);
            else if (r.left - m < x) s.smoothScrollTo(Math.max(0, r.left - m), 0);
        });
    }
}
