package com.home.tvlauncher;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/** "Minimal": a huge thin clock over a darkened photo, and the app names as plain words. */
final class MinimalLayout extends ThemeLayout {
    MinimalLayout(Activity a, Config c, int w, int h) { super(a, c, w, h); }

    @Override View build() {
        FrameLayout root = new FrameLayout(a);
        root.setBackgroundColor(Color.BLACK);
        root.addView(image(photoOfTheDay()), match());
        View dim = new View(a);
        dim.setBackgroundColor(0x8C000000);
        root.addView(dim, match());

        LinearLayout center = new LinearLayout(a);
        center.setOrientation(LinearLayout.VERTICAL);
        center.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView time = clock("HH:mm", 120, "sans-serif-thin", Color.WHITE);
        center.addView(time, new LinearLayout.LayoutParams(-2, -2));
        TextView date = clock("EEEE d MMMM", 14, "sans-serif-light", 0xBFFFFFFF);
        date.setAllCaps(true);
        date.setLetterSpacing(0.3f);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2);
        dl.topMargin = dp(10);
        center.addView(date, dl);
        root.addView(center, at(-1, -2, Gravity.TOP, 0, 140, 0, 0));
        Essentials.Style es = new Essentials.Style();
        es.words = true;
        es.gap = 18;
        es.text = 0xB3FFFFFF;
        root.addView(essentials(es).bar, at(-2, -2, Gravity.TOP | Gravity.END, 0, 36, 60, 0));

        HorizontalScrollView hsv = new WholeTiles.Row(a);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setHorizontalFadingEdgeEnabled(false); // whole tiles only (WholeTiles), no fade
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        hsv.addView(row);
        ess.firstRow(row);
        root.addView(hsv, at(-2, -2, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, 60, 0, 60, 52));

        List<AppItem> items = AppItem.collect(a, config);
        View first = null;
        for (int i = 0; i < items.size(); i++) {
            AppItem it = items.get(i);
            LinearLayout cell = new LinearLayout(a);
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_HORIZONTAL);
            cell.setPadding(dp(1), dp(5), dp(1), 0);
            final TextView name = text(it.name, 16, "sans-serif-light", Typeface.NORMAL, 0xA6FFFFFF);
            Ui.twoLines(name); // up to two lines, "..." only after the second
            cell.addView(name);
            final View line = new View(a);
            line.setBackgroundColor(accent());
            line.setScaleX(0f);
            LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-1, dp(1.5f));
            ll.topMargin = dp(5);
            cell.addView(line, ll);
            focusable(cell, it);
            cell.setOnFocusChangeListener((v, has) -> {
                name.setTextColor(has ? accent() : 0xA6FFFFFF);
                name.setTypeface(Typeface.create(has ? "sans-serif-medium" : "sans-serif-light", Typeface.NORMAL));
                line.animate().scaleX(has ? 1f : 0f).setDuration(motion() ? 220 : 0).start();
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            if (i > 0) lp.leftMargin = dp(15);
            row.addView(cell, lp);
            if (first == null) first = cell;
        }
        if (first != null) first.requestFocus();
        return root;
    }
}
