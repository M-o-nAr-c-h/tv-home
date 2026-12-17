package com.home.tvlauncher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

/**
 * M-o-nAr-c-h's quick panel for the remote's Settings button, shown instead of Google TV's panel.
 * Material 3 Expressive style: a tall sheet on the right with big tonal tiles that open TCL's own
 * Picture, Sound, Wi-Fi and other pages directly, plus a grouped list for the looks, all settings and
 * Google's own panel (notifications, account). The highlighted tile fills with the look's accent and its
 * corners morph rounder. Back, or Settings again, closes it.
 */
public class QuickPanelActivity extends Activity {
    /** True while this panel is up: Settings pressed again then lets Google's own panel through. */
    static volatile boolean isOpen = false;
    /** When the panel last closed (uptime ms). */
    static volatile long closedAt = 0;
    /** When the panel last opened (uptime ms). */
    static volatile long openedAt = 0;
    private static java.lang.ref.WeakReference<QuickPanelActivity> current;

    /** Close the panel if it is up (Google's own panel is taking over). */
    static void close() {
        QuickPanelActivity p = current == null ? null : current.get();
        if (p != null) p.finish();
    }

    private static final int SHEET = 0xFA14181F, TILE = 0xFF20252E, LIST = 0xFF1A1F27,
            ON_SURFACE = 0xFFE3E6EC, ON_VARIANT = 0xFF9AA3B2, ON_ACCENT = 0xFF0A1B24;
    private static final float W = 372, TILE_H = 54, R_TILE = 18, R_TILE_ON = 27;
    private int accent;
    private long createdAt;

    private int dp(float v) { return Tiles.dp(this, v); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        accent = VolumeOverlay.accent(this);
        createdAt = SystemClock.uptimeMillis();

        FrameLayout root = new FrameLayout(this);
        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.RIGHT_LEFT, new int[]{0xB3000000, 0x00000000}));
        root.addView(shade, new FrameLayout.LayoutParams(dp(640), -1, Gravity.END));
        root.setOnClickListener(v -> finish());

        LinearLayout sheet = new LinearLayout(this);
        sheet.setOrientation(LinearLayout.VERTICAL);
        sheet.setPadding(dp(20), dp(18), dp(20), dp(18));
        GradientDrawable sb = new GradientDrawable();
        sb.setCornerRadius(dp(32));
        sb.setColor(SHEET);
        sb.setStroke(dp(1), 0x1FFFFFFF);
        sheet.setBackground(sb);
        sheet.setElevation(dp(16));
        sheet.setClipChildren(false);
        sheet.setClipToPadding(false);

        // ---- header: date over a big bold time; "M-o-nAr-c-h" chip on the right ----
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.BOTTOM);
        LinearLayout when = new LinearLayout(this);
        when.setOrientation(LinearLayout.VERTICAL);
        when.addView(clock("EEE d MMM", 13, Typeface.NORMAL, ON_VARIANT));
        when.addView(clock("HH:mm", 34, Typeface.BOLD, ON_SURFACE));
        head.addView(when, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView chip = text("M-o-nAr-c-h", 16, Typeface.NORMAL, accent);
        chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        GradientDrawable cb = new GradientDrawable();
        cb.setCornerRadius(dp(10));
        cb.setColor((accent & 0x00FFFFFF) | 0x29000000);
        chip.setBackground(cb);
        chip.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams chp = new LinearLayout.LayoutParams(-2, -2);
        chp.bottomMargin = dp(8);
        head.addView(chip, chp);
        sheet.addView(head, new LinearLayout.LayoutParams(-1, -2));

        // ---- tiles, two per row ----
        Intent sources = new Intent(this, SourcesActivity.class);
        Intent energy = new Intent("com.android.tv.settings.action.ENERGY_SAVING");
        Intent dream = new Intent(Intent.ACTION_MAIN).setComponent(new ComponentName("com.android.systemui", "com.android.systemui.Somnambulator"));
        Object[][] tiles = {
                {Icons.PICTURE, "Picture", new Intent("android.settings.DISPLAY_SETTINGS")},
                {Icons.SPEAKER, "Sound", new Intent("com.android.tv.action.VIEW_SOUND_SETTINGS")},
                {Icons.INPUT, "Sources", sources},
                {Icons.WIFI, "Wi-Fi", new Intent("android.settings.WIFI_SETTINGS")},
                {Icons.BLUETOOTH, "Remotes & Bluetooth", new Intent("com.android.tv.settings.ACCESSORIES_CONNECTED_DEVICES")},
                {Icons.PAD, "Game mode", new Intent("com.android.tv.settings.gamemode")},
                {Icons.LEAF, "Energy saving", energy},
                {Icons.MOON, "Screensaver now", dream},
        };
        View first = null;
        LinearLayout row = null;
        for (int i = 0; i < tiles.length; i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setClipChildren(false);
                LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(TILE_H));
                rp.topMargin = dp(i == 0 ? 16 : 8);
                sheet.addView(row, rp);
            }
            View t = tile((Integer) tiles[i][0], (String) tiles[i][1], (Intent) tiles[i][2]);
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(0, -1, 1f);
            if (i % 2 == 1) tp.leftMargin = dp(10);
            row.addView(t, tp);
            if (first == null) first = t;
        }

        // ---- grouped list ----
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setClipChildren(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(16);
        sheet.addView(list, lp);
        list.addView(item(Icons.PALETTE, "M-o-nAr-c-h looks", new Intent(this, ThemesActivity.class), 0));
        list.addView(item(Icons.GEAR, "All settings", new Intent("android.settings.SETTINGS"), 2));

        // Google's panel (notifications, account) can't be opened by an app: a second press of the Settings key lets
        // it through. No on-screen line says so (the screens carry no key instructions); the README does.

        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(dp(W), -1, Gravity.END);
        sp.setMargins(0, dp(16), dp(16), dp(16));
        root.addView(sheet, sp);
        setContentView(root);
        isOpen = true;
        openedAt = SystemClock.uptimeMillis();
        current = new java.lang.ref.WeakReference<>(this);

        if (ThemeLayout.motion()) {
            sheet.setTranslationX(dp(48));
            sheet.setAlpha(0f);
            sheet.animate().translationX(0).alpha(1f).setDuration(260).setInterpolator(new DecelerateInterpolator()).start();
        }
        if (first != null) first.requestFocus();
    }

    /** A tonal tile; highlighted it fills with the accent and its corners morph into a pill. */
    private View tile(int icon, String label, final Intent open) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.HORIZONTAL);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(16), 0, dp(10), 0);
        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(R_TILE));
        bg.setColor(TILE);
        t.setBackground(bg);
        final Icons ic = new Icons(icon, ON_SURFACE);
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(ic);
        t.addView(iv, new LinearLayout.LayoutParams(dp(20), dp(20)));
        final TextView name = text(label, 16, Typeface.NORMAL, ON_SURFACE);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setMaxLines(2);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1f);
        np.leftMargin = dp(12);
        t.addView(name, np);
        focusable(t, label, open);
        t.setOnFocusChangeListener((v, has) -> {
            bg.setColor(has ? accent : TILE);
            ic.setColor(has ? ON_ACCENT : ON_SURFACE);
            name.setTextColor(has ? ON_ACCENT : ON_SURFACE);
            morph(bg, has ? R_TILE_ON : R_TILE);
            spring(v, has, 1.05f);
        });
        return t;
    }

    /** A row of the grouped list: outer corners round (24 dp), inner ones small, as in Expressive lists. */
    private View item(int icon, String label, final Intent open, int pos) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.HORIZONTAL);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(16), 0, dp(16), 0);
        float big = dp(22), small = dp(5);
        float top = pos == 0 ? big : small, bottom = pos == 2 ? big : small;
        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
        bg.setColor(LIST);
        t.setBackground(bg);
        final Icons ic = new Icons(icon, ON_VARIANT);
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(ic);
        t.addView(iv, new LinearLayout.LayoutParams(dp(18), dp(18)));
        final TextView name = text(label, 16, Typeface.NORMAL, ON_SURFACE);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1f);
        np.leftMargin = dp(14);
        t.addView(name, np);
        final TextView arrow = text("›", 18, Typeface.NORMAL, ON_VARIANT);
        t.addView(arrow);
        focusable(t, label, open);
        t.setOnFocusChangeListener((v, has) -> {
            bg.setColor(has ? accent : LIST);
            ic.setColor(has ? ON_ACCENT : ON_VARIANT);
            name.setTextColor(has ? ON_ACCENT : ON_SURFACE);
            arrow.setTextColor(has ? ON_ACCENT : ON_VARIANT);
            spring(v, has, 1.03f);
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(40));
        if (pos > 0) lp.topMargin = dp(3);
        t.setLayoutParams(lp);
        return t;
    }

    private void focusable(View t, String label, final Intent open) {
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setClickable(true);
        t.setContentDescription(label);
        t.setOnClickListener(v -> {
            Tiles.start(this, open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
        });
    }

    private void morph(final GradientDrawable bg, float target) {
        final float from = bg.getCornerRadius(), to = dp(target);
        if (!ThemeLayout.motion()) { bg.setCornerRadius(to); return; }
        ValueAnimator va = ValueAnimator.ofFloat(from, to);
        va.setDuration(240);
        va.setInterpolator(new DecelerateInterpolator());
        va.addUpdateListener(x -> bg.setCornerRadius((float) x.getAnimatedValue()));
        va.start();
    }

    private void spring(View v, boolean has, float scale) {
        boolean m = ThemeLayout.motion();
        float s = has ? (m ? scale : 1f + (scale - 1f) / 3f) : 1f;
        v.animate().scaleX(s).scaleY(s).translationZ(has ? dp(6) : 0)
                .setInterpolator(has && m ? new OvershootInterpolator(1.6f) : new DecelerateInterpolator())
                .setDuration(m ? 300 : 120).start();
    }

    private TextClock clock(String format, float sp, int style, int color) {
        TextClock c = new TextClock(this);
        c.setFormat24Hour(format);
        c.setFormat12Hour(format.replace("HH:mm", "h:mm"));
        Ui.size(c, sp);
        c.setTypeface(Typeface.create("sans-serif", style));
        c.setTextColor(color);
        c.setIncludeFontPadding(false);
        return c;
    }

    private TextView text(String s, float sp, int style, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        Ui.size(t, sp);
        t.setTypeface(Typeface.create("sans-serif", style));
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        return t;
    }

    /** Settings pressed again while open: close. */
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        finish();
    }

    /**
     * The service closes Google's panel with a Back press just before this opens; when Google's launcher
     * starts cold that Back can arrive late and would close this panel, so Back is ignored at first.
     */
    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getKeyCode() == KeyEvent.KEYCODE_BACK && SystemClock.uptimeMillis() - createdAt < 600) return true;
        android.view.View before = getCurrentFocus();
        return KeySound.after(this, e, before, super.dispatchKeyEvent(e));
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_SETTINGS || code == KeyEvent.KEYCODE_NOTIFICATION) { finish(); return true; }
        return super.onKeyDown(code, e);
    }

    @Override
    protected void onDestroy() {
        // an older panel finishing late must not mark a newer, showing panel as closed
        QuickPanelActivity now = current == null ? null : current.get();
        if (now == null || now == this) {
            isOpen = false;
            closedAt = SystemClock.uptimeMillis();
        }
        super.onDestroy();
    }

    @Override
    protected void onPause() {
        super.onPause();
        overridePendingTransition(0, android.R.anim.fade_out);
    }
}
