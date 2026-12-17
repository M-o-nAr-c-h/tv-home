package com.home.tvlauncher;

import android.text.TextUtils;
import android.util.TypedValue;
import android.widget.TextView;

/** The one place text gets its size and name lines (1.3.0): nothing on the TV is smaller than 16 sp. */
final class Ui {
    private Ui() { }

    /** The smallest text size anywhere, in sp. */
    static final float MIN_SP = 16f;
    /** The same on the 1920 x 1080 grid the notes card and Sources lists use (16 sp at 320 dpi). */
    static final float MIN_GRID_PX = 32f;

    /** The size to use for a wanted size (pure, tested): never under {@link #MIN_SP}. */
    static float sp(float want) { return Math.max(MIN_SP, want); }

    /** The same for grid pixels (pure, tested). */
    static float gridPx(float want) { return Math.max(MIN_GRID_PX, want); }

    static void size(TextView t, float sp) { t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp(sp)); }

    /** A size in real pixels, raised to 16 sp on this screen if smaller. */
    static void sizePx(TextView t, float px) {
        float min = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, MIN_SP, t.getResources().getDisplayMetrics());
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, Math.max(min, px));
    }

    /** An app or show name: up to two lines, "..." only after the second. */
    static void twoLines(TextView t) {
        t.setSingleLine(false);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
    }
}
