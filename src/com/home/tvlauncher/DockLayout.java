package com.home.tvlauncher;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** "Dock": your photo full screen, a big clock top-left, every app in one frosted dock at the bottom. */
final class DockLayout extends ThemeLayout {
    private static final float TILE_W = 76, TILE_H = 43, GAP = 8, RING_GAP = 3, PAD = 17, R_TILE = 7, R_TILE_ON = 12, FADE = 36;

    DockLayout(Activity a, Config c, int w, int h) { super(a, c, w, h); }

    @Override View build() {
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(0xFF0B0F17);
        root.setClipChildren(false);
        Bitmap bg = photoOfTheDay();
        root.addView(image(bg), match());
        root.addView(gradient(GradientDrawable.Orientation.TOP_BOTTOM, 0x59000000, 0x00000000), new FrameLayout.LayoutParams(-1, screenH * 3 / 10, Gravity.TOP));
        root.addView(gradient(GradientDrawable.Orientation.BOTTOM_TOP, 0x73000000, 0x00000000), new FrameLayout.LayoutParams(-1, screenH * 4 / 10, Gravity.BOTTOM));

        LinearLayout clockCol = new LinearLayout(a);
        clockCol.setOrientation(LinearLayout.VERTICAL);
        TextView time = clock("HH:mm", 66, "sans-serif-light", Color.WHITE);
        time.setShadowLayer(dp(8), 0, 0, 0x4D000000);
        clockCol.addView(time, new LinearLayout.LayoutParams(-2, -2));
        TextView date = clock("EEEE d MMMM", 15, "sans-serif-light", 0xD9FFFFFF);
        date.setShadowLayer(dp(6), 0, 0, 0x4D000000);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2);
        dl.topMargin = dp(6);
        clockCol.addView(date, dl);
        root.addView(clockCol, at(-2, -2, Gravity.TOP | Gravity.START, 55, 42, 0, 0));
        // the bar as dock-style rounded squares
        Essentials.Style es = new Essentials.Style();
        es.icons = "dock";
        es.shape = Essentials.Style.SQUARE;
        es.rest = 0x8C14161C; es.restEdge = 0x26FFFFFF; es.focusEdge = 0;
        root.addView(essentials(es).bar, at(-2, -2, Gravity.TOP | Gravity.END, 0, 46, 55, 0));

        // name of the highlighted app, floating above the dock
        final TextView pill = text("", 16, "sans-serif-medium", Typeface.NORMAL, Color.WHITE);
        GradientDrawable pb = new GradientDrawable();
        pb.setCornerRadius(dp(20));
        pb.setColor(0xB3141820);
        pill.setBackground(pb);
        pill.setPadding(dp(10), dp(4), dp(10), dp(4));
        pill.setAlpha(0f);
        root.addView(pill, at(-2, -2, Gravity.BOTTOM | Gravity.START, 0, 0, 0, 122));

        GlassView dock = new GlassView(a, dp(17));
        dock.setBlur(Wallpapers.blur(bg));
        final HorizontalScrollView hsv = new WholeTiles.Row(a);
        hsv.setHorizontalScrollBarEnabled(false);
        // apps that don't fit wait off the dock; it moves along by whole tiles (WholeTiles)
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        row.setClipToPadding(false); // a highlighted tile may grow into the padding
        row.setPadding(dp(PAD), dp(12), dp(PAD), dp(12));
        hsv.addView(row);
        ess.firstRow(row);
        dock.addView(hsv, new FrameLayout.LayoutParams(-1, -2));
        List<AppItem> items = AppItem.collect(a, config);
        // as wide as the apps need, but never wider than the screen (then it scrolls)
        float cell = TILE_W + 2 * RING_GAP;
        int want = dp(items.size() * (cell + GAP) - GAP + 2 * PAD), max = screenW - dp(2 * 48); // inside the TV's 48 dp safe area
        root.addView(dock, at(Math.min(want, max), -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 0, 0, 0, 35));

        // the name pill rides above the highlighted tile (also while the dock scrolls), and hides off the dock
        final View[] on = new View[1];
        final Runnable place = () -> {
            if (on[0] == null) return;
            int[] t = new int[2], o = new int[2];
            on[0].getLocationInWindow(t);
            root.getLocationInWindow(o);
            float x = t[0] - o[0] + on[0].getWidth() / 2f - pill.getWidth() / 2f;
            pill.setTranslationX(Math.max(dp(48), Math.min(x, screenW - dp(48) - pill.getWidth())));
        };
        hsv.setOnScrollChangeListener((v, sx, sy, ox, oy) -> place.run());
        pill.addOnLayoutChangeListener((v, l, t, r2, b, ol, ot, or, ob) -> place.run());

        View first = null;
        for (int i = 0; i < items.size(); i++) {
            final AppItem it = items.get(i);
            // the tile sits in a holder with a small gap, so the ring also shows on white tiles
            final FrameLayout holder = new FrameLayout(a);
            holder.setClipChildren(false);
            final FrameLayout t = art(it, R_TILE, 22);
            FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-1, -1);
            tp.setMargins(dp(RING_GAP), dp(RING_GAP), dp(RING_GAP), dp(RING_GAP));
            holder.addView(t, tp);
            focusable(holder, it);
            // Expressive's tile: corners grow softer on focus, glowing ring, springy pop
            expressiveTile(holder, t, R_TILE, R_TILE_ON, RING_GAP, 1.14f, has -> {
                // the faint edge has fixed corners; the focused tile's corners grow rounder, and it has the ring anyway
                t.setForeground(has ? null : hairline(R_TILE));
                if (has) {
                    on[0] = holder;
                    pill.setText(it.name);
                    pill.setTextColor(accent());
                    keepInRow(hsv, holder, FADE); // clear of the edge fade
                    pill.post(place);
                    pill.animate().alpha(1f).setDuration(motion() ? 150 : 0).start();
                } else {
                    pill.post(() -> { if (!row.hasFocus()) pill.animate().alpha(0f).setDuration(motion() ? 150 : 0).start(); });
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(cell), dp(TILE_H + 2 * RING_GAP));
            if (i > 0) lp.leftMargin = dp(GAP);
            row.addView(holder, lp);
            if (first == null) first = holder;
        }
        if (first != null) first.requestFocus();
        return root;
    }
}
