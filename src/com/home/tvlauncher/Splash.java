package com.home.tvlauncher;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The start-up screen: "M-o-nAr-c-h" in white on black with a thin line in the look's accent colour. It is
 * the wake cover (see HomeRedirectService) when the TV comes out of standby, and shows once after a restart.
 * It stays at least MIN_MS after the screen comes on, then fades out once M-o-nAr-c-h's home is drawn.
 * "splash": false in config.json gives the plain black cover instead, and nothing after a restart.
 */
final class Splash {
    private Splash() { }

    /** Shortest time on screen: long enough that the home screen's tiles have drawn before it fades (seen on the TCL). */
    static final long MIN_MS = 1500;
    /** Time M-o-nAr-c-h's home gets to draw after its window comes to the front. */
    static final long DRAW_MS = 250;
    /** After a restart it shows only while the TV has been on for less than this. */
    static final long RESTART_WINDOW_MS = 5 * 60 * 1000L;
    /** Fade-out length. */
    static final long FADE_MS = 300;

    /**
     * How long to wait before lifting the cover once M-o-nAr-c-h's home is in front: at least DRAW_MS, and
     * with the splash until it has been on screen MIN_MS. shownAt 0 (or a plain cover): just DRAW_MS.
     */
    static long liftDelay(boolean splash, long shownAt, long now) {
        if (!splash || shownAt <= 0) return DRAW_MS;
        return Math.max(DRAW_MS, MIN_MS - (now - shownAt));
    }

    /**
     * Whether to show the splash when the helper starts: switched on, not shown yet since M-o-nAr-c-h started,
     * the TV only just started, and nothing but a home screen (or nothing yet) in front.
     */
    static boolean atRestart(boolean enabled, boolean shownBefore, long uptime, String front, String ours, String stock) {
        if (!enabled || shownBefore || uptime < 0 || uptime >= RESTART_WINDOW_MS) return false;
        return front == null || front.isEmpty() || front.equals(ours) || (stock != null && front.equals(stock));
    }

    /** The screen itself, filling the window. */
    static View make(Context c, int accent) {
        FrameLayout root = new FrameLayout(c);
        root.setBackgroundColor(0xFF000000);
        LinearLayout col = new LinearLayout(c);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView name = new TextView(c);
        name.setText("M-o-nAr-c-h");
        name.setTextColor(0xFFFFFFFF);
        Ui.size(name, 56);
        name.setTypeface(V2.weight(V2.inter(c), 500));
        name.setLetterSpacing(0.02f);
        name.setIncludeFontPadding(false);
        col.addView(name, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        View line = new View(c);
        GradientDrawable g = new GradientDrawable();
        g.setColor(accent);
        g.setCornerRadius(Tiles.dp(c, 2));
        line.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Tiles.dp(c, 160), Tiles.dp(c, 4));
        lp.topMargin = Tiles.dp(c, 20);
        col.addView(line, lp);
        root.addView(col, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        return root;
    }
}
