package com.home.tvlauncher;

import android.content.Context;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * M-o-nAr-c-h's own volume bar: a slim frosted pill on the right edge with the level in the look's
 * accent colour (see Tiles.accent). Drawn as an accessibility overlay, so it shows
 * over any app without extra permissions, never takes focus or touches, and fades out after 2 s.
 */
final class VolumeOverlay {
    // TCL's own bar closes 3 s after the last change; ours stays a little longer so it never shows through
    private static final long SHOW_MS = 3200;
    // Sized and placed to fully cover TCL's own volume bar (right edge, 44 x 200 dp, centred), which
    // can't be switched off without root: TCL handles the volume keys before M-o-nAr-c-h can see them.
    private static final float TRACK_H = 160, PILL_W = 52;

    private final Context c;
    private final WindowManager wm;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable hide = this::fadeOut;

    private LinearLayout pill;
    private TextView number;
    private ImageView icon;
    private View fill, glow;
    private GradientDrawable fillBg, glowBg;
    private Icons speaker, muted;
    private boolean added, visible;

    VolumeOverlay(Context c) {
        this.c = c;
        this.wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
    }

    private int dp(float v) { return Tiles.dp(c, v); }

    /** The look's accent (see Tiles.accent). */
    static int accent(Context c) { return Tiles.accent(c); }

    void show(int level, int max, boolean mute) {
        if (!added) add();
        if (!visible) { // colour is picked when the bar appears, so a look change shows next time
            int a = accent(c);
            fillBg.setColor(a);
            glowBg.setColor((a & 0x00FFFFFF) | 0x40000000);
            speaker.setColor(Color.WHITE);
            muted.setColor(a);
        }
        float f = mute || max <= 0 ? 0f : Math.max(0f, Math.min(1f, level / (float) max));
        int h = Math.round(dp(TRACK_H) * f);
        setHeight(fill, h);
        setHeight(glow, h);
        number.setText(String.valueOf(level));
        number.setAlpha(mute ? 0.45f : 1f);
        icon.setImageDrawable(mute ? muted : speaker);

        handler.removeCallbacks(hide);
        if (!visible) {
            visible = true;
            // appear at once, already in place: any fade or slide-in would let TCL's bar show beside it
            pill.animate().cancel();
            pill.setTranslationX(0);
            pill.setAlpha(1f);
        }
        handler.postDelayed(hide, SHOW_MS);
    }

    private void setHeight(View v, int h) {
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) v.getLayoutParams();
        lp.height = h;
        v.setLayoutParams(lp);
        v.setVisibility(h > 0 ? View.VISIBLE : View.INVISIBLE);
    }

    private void fadeOut() {
        visible = false;
        pill.animate().alpha(0f).setDuration(200).start();
    }

    private void add() {
        pill = new LinearLayout(c);
        pill.setOrientation(LinearLayout.VERTICAL);
        pill.setGravity(Gravity.CENTER_HORIZONTAL);
        pill.setPadding(0, dp(14), 0, dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(PILL_W / 2));
        bg.setColor(0xFF10141C); // solid: TCL's bar is underneath
        bg.setStroke(dp(1), 0x26FFFFFF);
        pill.setBackground(bg);
        pill.setAlpha(0f);

        number = new TextView(c);
        number.setTextColor(Color.WHITE);
        Ui.size(number, 16);
        number.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        number.setGravity(Gravity.CENTER);
        pill.addView(number, new LinearLayout.LayoutParams(-1, -2));

        FrameLayout track = new FrameLayout(c);
        track.setClipChildren(false);
        GradientDrawable trackBg = new GradientDrawable();
        trackBg.setCornerRadius(dp(3));
        trackBg.setColor(0x33FFFFFF);
        View rail = new View(c);
        rail.setBackground(trackBg);
        track.addView(rail, new FrameLayout.LayoutParams(dp(6), -1, Gravity.CENTER_HORIZONTAL));
        glowBg = new GradientDrawable();
        glowBg.setCornerRadius(dp(7));
        glow = new View(c);
        glow.setBackground(glowBg);
        track.addView(glow, new FrameLayout.LayoutParams(dp(14), 0, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        fillBg = new GradientDrawable();
        fillBg.setCornerRadius(dp(3));
        fill = new View(c);
        fill.setBackground(fillBg);
        track.addView(fill, new FrameLayout.LayoutParams(dp(6), 0, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(dp(PILL_W), dp(TRACK_H));
        tl.topMargin = dp(10);
        pill.addView(track, tl);

        speaker = new Icons(Icons.SPEAKER, Color.WHITE);
        muted = new Icons(Icons.MUTED, Color.WHITE);
        icon = new ImageView(c);
        LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dp(20), dp(20));
        il.topMargin = dp(12);
        pill.addView(icon, il);

        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                dp(PILL_W), WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.END | Gravity.CENTER_VERTICAL;
        lp.x = dp(36);
        lp.setTitle("M-o-nAr-c-h volume");
        wm.addView(pill, lp);
        added = true;
    }

    void release() {
        handler.removeCallbacks(hide);
        if (added) {
            try { wm.removeView(pill); } catch (Exception ignored) { }
            added = false;
            visible = false;
        }
    }
}
