package com.home.tvlauncher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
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
 * "Big Tiles": the photo of the day full screen, a big clock and date, a row of large app tiles,
 * a "Consoles" row with a card for each HDMI input that has something plugged in, and last a "Continue watching"
 * row (when allowed, from the Watch Next list apps publish). When the rows don't all fit, moving down slides them
 * up and the clock and top buttons fade out of the way.
 * Sizes are dp on a 960 x 540 dp TV screen.
 */
final class BigTilesLayout extends ThemeLayout {
    private static final float SIDE = 60, TILE_W = 150, TILE_H = 85, GAP = 18;
    private static final float CARD_W = 200, CARD_H = 56, CARD_R = 28, RING_GAP = 5;

    private HorizontalScrollView apps;
    private LinearLayout body;
    private View clockCol, bar;

    BigTilesLayout(Activity a, Config c, int w, int h) { super(a, c, w, h); }

    @Override View build() {
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(0xFF0B0F17);
        root.setClipChildren(false);
        root.addView(image(photoOfTheDay()), match());
        // keep the clock and tiles readable on any photo: darker on the left and at the bottom
        root.addView(gradient(GradientDrawable.Orientation.LEFT_RIGHT, 0x80000000, 0x26000000, 0x00000000), match());
        root.addView(gradient(GradientDrawable.Orientation.BOTTOM_TOP, 0x99000000, 0x33000000, 0x00000000),
                new FrameLayout.LayoutParams(-1, screenH * 6 / 10, Gravity.BOTTOM));

        // clock and date, top-left
        LinearLayout clockCol = new LinearLayout(a);
        this.clockCol = clockCol;
        clockCol.setOrientation(LinearLayout.VERTICAL);
        TextView time = clock("HH:mm", 72, "sans-serif-thin", Color.WHITE);
        time.setShadowLayer(dp(8), 0, 0, 0x4D000000);
        clockCol.addView(time, new LinearLayout.LayoutParams(-2, -2));
        TextView date = clock("EEEE d MMMM", 17, "sans-serif-light", 0xD9FFFFFF);
        date.setShadowLayer(dp(6), 0, 0, 0x4D000000);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2);
        dl.topMargin = dp(12);
        clockCol.addView(date, dl);
        root.addView(clockCol, at(-2, -2, Gravity.TOP | Gravity.START, SIDE, 34, 0, 0));

        // essentials top right (Up from the apps row reaches them)
        // the bar as big squares with their word underneath, bold icons to match the big tiles
        Essentials.Style es = new Essentials.Style();
        es.icons = "tiles";
        es.shape = Essentials.Style.TILE;
        es.size = 52; es.iconDp = 24; es.weight = 1.25f; es.gap = 14; es.focusScale = 1.08f;
        es.rest = 0x66101418; es.restEdge = 0; es.focusEdge = 0;
        es.text = 0xF2FFFFFF; // words under the squares: near-white (grey was lost on a bright sky)
        bar = essentials(es).bar;
        root.addView(bar, at(-2, -2, Gravity.TOP | Gravity.END, 0, 40, SIDE, 0));

        body = new LinearLayout(a);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setClipChildren(false);
        // taller than the screen on purpose: a height capped at the screen would squeeze the lower rows, and
        // slideTo() then couldn't tell they don't fit
        root.addView(body, at(-1, screenH * 2, Gravity.TOP, 0, 176, 0, 0));

        // ---- Apps ----
        body.addView(heading("APPS"), headingParams());
        apps = new WholeTiles.Row(a);
        apps.setHorizontalScrollBarEnabled(false);
        apps.setHorizontalFadingEdgeEnabled(false);
        apps.setClipToPadding(false);
        apps.setClipChildren(false);
        // the side margin is padding inside the row, not on the scroller: the scroller clips its own
        // padding, which cut off the left of the highlighted first tile
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        row.setClipToPadding(false);
        row.setPadding(dp(SIDE - RING_GAP), dp(8), dp(SIDE), dp(4));
        apps.addView(row);
        ess.firstRow(row);
        body.addView(apps, new LinearLayout.LayoutParams(-1, -2));

        List<AppItem> items = new ArrayList<>();
        for (AppItem it : AppItem.collect(a, config)) items.add(it);
        View first = null;
        for (int i = 0; i < items.size(); i++) {
            final AppItem it = items.get(i);
            LinearLayout cell = new LinearLayout(a);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setClipChildren(false);
            final FrameLayout t = art(it, 12, 44);
            t.setElevation(dp(2));
            // the highlight ring sits a few dp outside the tile, so it shows even on white banners
            final FrameLayout holder = new FrameLayout(a);
            holder.setClipChildren(false);
            FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(dp(TILE_W), dp(TILE_H));
            tp.setMargins(dp(RING_GAP), dp(RING_GAP), dp(RING_GAP), dp(RING_GAP));
            holder.addView(t, tp);
            cell.addView(holder, new LinearLayout.LayoutParams(-2, -2));
            final TextView label = text(it.name, 16, "sans-serif", Typeface.NORMAL, 0xE6FFFFFF);
            Ui.twoLines(label); // up to two lines, "..." only after the second
            label.setShadowLayer(dp(4), 0, dp(1), 0xCC000000); // readable on a bright sky too
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(dp(TILE_W), -2);
            ll.topMargin = dp(3);
            ll.leftMargin = dp(RING_GAP);
            cell.addView(label, ll);
            focusable(holder, it);
            final android.graphics.drawable.Drawable ring = accentRing(12 + RING_GAP);
            holder.setOnFocusChangeListener((v, has) -> {
                pop(v, has, 1.06f, 0);
                holder.setForeground(has ? ring : null);
                label.setTextColor(has ? accent() : 0xE6FFFFFF);
                if (has) { keepInRow(apps, cell, SIDE); slideTo(apps); }
            });
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
            if (i > 0) cl.leftMargin = dp(GAP - 2 * RING_GAP);
            row.addView(cell, cl);
            if (first == null) first = holder;
        }

        // ---- Consoles (HDMI inputs with something plugged in) ----
        List<Inputs.Input> inputs = Inputs.hdmi(a);
        if (!inputs.isEmpty()) {
            LinearLayout.LayoutParams hp = headingParams();
            hp.topMargin = dp(22);
            body.addView(heading("CONSOLES"), hp);
            HorizontalScrollView cs = new WholeTiles.Row(a);
            cs.setHorizontalScrollBarEnabled(false);
            cs.setHorizontalFadingEdgeEnabled(false);
            cs.setClipToPadding(false);
            cs.setClipChildren(false);
            LinearLayout crow = new LinearLayout(a);
            crow.setOrientation(LinearLayout.HORIZONTAL);
            crow.setClipChildren(false);
            crow.setClipToPadding(false);
            crow.setPadding(dp(SIDE), dp(6), dp(SIDE), dp(6));
            cs.addView(crow);
            body.addView(cs, new LinearLayout.LayoutParams(-1, -2));
            for (int i = 0; i < inputs.size(); i++) {
                View card = card(inputs.get(i), cs);
                LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(dp(CARD_W), dp(CARD_H));
                if (i > 0) cp.leftMargin = dp(GAP);
                crow.addView(card, cp);
            }
        }

        // ---- Continue watching (when allowed): the last row, read in the background, so no row moves when it
        // fills and the notes card beside Consoles stays clear; the heading shows once there is something on it ----
        if (WatchNext.allowed(a)) {
            LinearLayout.LayoutParams hp = headingParams();
            hp.topMargin = dp(22);
            final View watchHead = heading("CONTINUE WATCHING");
            watchHead.setVisibility(View.INVISIBLE);
            body.addView(watchHead, hp);
            HorizontalScrollView ws = new WholeTiles.Row(a);
            ws.setHorizontalScrollBarEnabled(false);
            ws.setHorizontalFadingEdgeEnabled(false);
            ws.setClipToPadding(false);
            ws.setClipChildren(false);
            final LinearLayout wrow = new LinearLayout(a);
            wrow.setOrientation(LinearLayout.HORIZONTAL);
            wrow.setClipChildren(false);
            wrow.setClipToPadding(false);
            wrow.setPadding(dp(SIDE - RING_GAP), dp(8), dp(SIDE), dp(4));
            ws.addView(wrow);
            body.addView(ws, new LinearLayout.LayoutParams(-1, dp(WATCH_ROW_H)));
            wrow.setTag(new int[]{Integer.MAX_VALUE, dp(GAP - 2 * RING_GAP)}); // {every card may show, gap}
            final HorizontalScrollView scroller = ws;
            WatchRow.load(a, config.hide, watch -> {
                watchHead.setVisibility(watch.isEmpty() ? View.INVISIBLE : View.VISIBLE);
                wrow.removeAllViews();
                for (int i = 0; i < watch.size(); i++) {
                    View cell = show(watch.get(i), scroller, watchHead);
                    LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
                    if (i > 0) cl.leftMargin = dp(GAP - 2 * RING_GAP);
                    wrow.addView(cell, cl);
                }
            });
        }

        if (first != null) first.requestFocus();
        return root;
    }

    /** Back on the home screen: return to the first app. */
    @Override boolean backToTop() {
        if (apps == null || apps.getScrollX() == 0) return false;
        apps.smoothScrollTo(0, 0);
        View first = ((LinearLayout) apps.getChildAt(0)).getChildAt(0);
        if (first instanceof LinearLayout) ((LinearLayout) first).getChildAt(0).requestFocus(); // the tile holder
        return true;
    }

    private View card(final Inputs.Input in, final HorizontalScrollView scroller) {
        final FrameLayout card = new FrameLayout(a);
        // a calm dark glass card (bright red/blue cards clashed with the look's accent); the accent shows in the dot
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xB3101418);
        bg.setStroke(Math.max(1, dp(0.5f)), 0x33FFFFFF);
        bg.setCornerRadius(dp(CARD_R));
        card.setBackground(bg);
        card.setClipToOutline(true);
        card.setOutlineProvider(rounded(CARD_R));
        card.setElevation(dp(2));

        LinearLayout inner = new LinearLayout(a);
        inner.setOrientation(LinearLayout.HORIZONTAL);
        inner.setGravity(Gravity.CENTER_VERTICAL);
        inner.setPadding(dp(18), 0, dp(18), 0);
        ImageView icon = new ImageView(a);
        icon.setImageDrawable(new Icons(in.icon >= 0 ? in.icon : Icons.PAD, Color.WHITE));
        inner.addView(icon, new LinearLayout.LayoutParams(dp(28), dp(28)));
        LinearLayout words = new LinearLayout(a);
        words.setOrientation(LinearLayout.VERTICAL);
        TextView name = text(in.title(), 16, "sans-serif-medium", Typeface.NORMAL, Color.WHITE);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(name);
        LinearLayout sub = new LinearLayout(a);
        sub.setOrientation(LinearLayout.HORIZONTAL);
        sub.setGravity(Gravity.CENTER_VERTICAL);
        View dot = new View(a);
        GradientDrawable dg = new GradientDrawable();
        dg.setShape(GradientDrawable.OVAL);
        dg.setColor(in.awake ? accent() : 0xFFB0B4BC); // accent: on; grey: standby
        dot.setBackground(dg);
        LinearLayout.LayoutParams dp7 = new LinearLayout.LayoutParams(dp(6), dp(6));
        dp7.rightMargin = dp(7);
        sub.addView(dot, dp7);
        String where = in.title().equals(in.port) ? (in.awake ? "On" : "Standby") : in.port;
        sub.addView(text(where, 16, "sans-serif", Typeface.NORMAL, 0xE6FFFFFF));
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(-2, -2);
        sp.topMargin = dp(3);
        words.addView(sub, sp);
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, -2, 1f);
        wp.leftMargin = dp(12);
        inner.addView(words, wp);
        card.addView(inner, match());

        card.setFocusable(true);
        card.setFocusableInTouchMode(true);
        card.setClickable(true);
        card.setContentDescription(in.title());
        card.setOnClickListener(v -> Tiles.start(a, in.open));
        final android.graphics.drawable.Drawable ring = accentRing(CARD_R);
        card.setOnFocusChangeListener((v, has) -> {
            pop(v, has, 1.06f, 0);
            card.setForeground(has ? ring : null);
            if (has) { keepInRow(scroller, card, SIDE); slideTo(scroller); }
        });
        return card;
    }

    /** The Continue watching row's kept height: a card with its ring, and a two-line title under it. */
    static final float WATCH_ROW_H = TILE_H + 2 * RING_GAP + 8 + 4 + 3 + 46;

    /** A "Continue watching" card: the picture the app gave, a progress line, and the title underneath. */
    private View show(final WatchNext.Item it, final HorizontalScrollView scroller, final View head) {
        LinearLayout cell = new LinearLayout(a);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setClipChildren(false);
        final FrameLayout t = new FrameLayout(a);
        t.setClipToOutline(true);
        t.setOutlineProvider(rounded(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(12));
        bg.setColor(0xFF1C1F26);
        t.setBackground(bg);
        t.setElevation(dp(2));
        // until (or unless) the picture arrives: the title on the dark card
        TextView stand = text(it.title, 16, "sans-serif-medium", Typeface.NORMAL, 0xCCFFFFFF);
        stand.setGravity(Gravity.CENTER);
        stand.setMaxLines(2);
        stand.setEllipsize(TextUtils.TruncateAt.END);
        stand.setPadding(dp(10), 0, dp(10), 0);
        t.addView(stand, match());
        ImageView pic = new ImageView(a);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        t.addView(pic, match());
        WatchRow.picture(a, it, dp(TILE_W), dp(TILE_H), pic, cell, head);
        if (it.progress > 0) {
            View track = new View(a);
            track.setBackgroundColor(0x66000000);
            t.addView(track, new FrameLayout.LayoutParams(-1, dp(4), Gravity.BOTTOM));
            View done = new View(a);
            done.setBackgroundColor(accent());
            t.addView(done, new FrameLayout.LayoutParams(Math.max(dp(4), Math.round(dp(TILE_W) * it.progress)), dp(4),
                    Gravity.BOTTOM | Gravity.START));
        }
        final FrameLayout holder = new FrameLayout(a);
        holder.setClipChildren(false);
        FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(dp(TILE_W), dp(TILE_H));
        tp.setMargins(dp(RING_GAP), dp(RING_GAP), dp(RING_GAP), dp(RING_GAP));
        holder.addView(t, tp);
        cell.addView(holder, new LinearLayout.LayoutParams(-2, -2));
        String line = it.sub.isEmpty() ? it.title : it.title + " · " + it.sub;
        final TextView label = text(line, 16, "sans-serif", Typeface.NORMAL, 0xE6FFFFFF);
        Ui.twoLines(label); // up to two lines, "..." only after the second
        label.setShadowLayer(dp(4), 0, dp(1), 0xCC000000);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(dp(TILE_W), -2);
        ll.topMargin = dp(3);
        ll.leftMargin = dp(RING_GAP);
        cell.addView(label, ll);
        holder.setFocusable(true);
        holder.setFocusableInTouchMode(true);
        holder.setClickable(true);
        holder.setContentDescription(line);
        holder.setOnClickListener(v -> Tiles.start(a, it.open));
        final android.graphics.drawable.Drawable ring = accentRing(12 + RING_GAP);
        holder.setOnFocusChangeListener((v, has) -> {
            pop(v, has, 1.06f, 0);
            holder.setForeground(has ? ring : null);
            label.setTextColor(has ? accent() : 0xE6FFFFFF);
            if (has) { keepInRow(scroller, cell, SIDE); slideTo(scroller); }
        });
        return cell;
    }

    /**
     * Rows that don't all fit: slide them up just enough for {@code row} to show whole, and fade the clock and
     * the buttons above while they are slid up (the first row always brings everything back).
     */
    private void slideTo(final View row) {
        if (body == null) return;
        body.post(() -> {
            int bottom = body.getTop() + row.getBottom() + dp(4);
            int shift = Math.min(0, screenH - dp(16) - bottom);
            if (row == apps) shift = 0;
            if (Math.abs(body.getTranslationY() - shift) < 1) return;
            boolean m = motion();
            body.animate().translationY(shift).setDuration(m ? 220 : 0).start();
            float alpha = shift < 0 ? 0f : 1f;
            for (View v : new View[] {clockCol, bar}) if (v != null) v.animate().alpha(alpha).setDuration(m ? 180 : 0).start();
        });
    }

    private TextView heading(String s) {
        TextView t = text(s, 16, "sans-serif-medium", Typeface.NORMAL, 0xB3FFFFFF);
        t.setLetterSpacing(0.2f);
        t.setShadowLayer(dp(4), 0, 0, 0x80000000);
        return t;
    }

    private LinearLayout.LayoutParams headingParams() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.leftMargin = dp(SIDE);
        p.bottomMargin = dp(6);
        return p;
    }
}
