package com.home.tvlauncher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/**
 * M-o-nAr-c-h Settings, opened from the Settings tile: pick a look (OK applies it straight away),
 * or go on to the TV's own Android settings.
 */
public class ThemesActivity extends Activity {

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        android.view.View before = getCurrentFocus();
        return KeySound.after(this, e, before, super.dispatchKeyEvent(e));
    }
    private static final int COLS = 3;
    private static final float CARD_W = 180, CARD_H = 101;

    private int dp(float v) { return Tiles.dp(this, v); }

    private TextView updates, watchRow;
    private static final int ASK_WATCH = 31;

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] results) {
        super.onRequestPermissionsResult(code, perms, results);
        if (code != ASK_WATCH || watchRow == null) return;
        if (WatchNext.allowed(this)) {
            View next = watchRow.focusSearch(View.FOCUS_DOWN);
            watchRow.setVisibility(View.GONE);
            if (next != null) next.requestFocus();
        } else if (!shouldShowRequestPermissionRationale(WatchNext.PERMISSION)) {
            // "don't ask again" (or a TV that never asks): Android shows no question any more, so open the
            // app's own page in Android settings instead
            watchRow.setText("Continue watching: allow in app info");
            watchRow.setOnClickListener(v -> {
                try {
                    startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            android.net.Uri.parse("package:" + getPackageName())));
                } catch (RuntimeException e) {
                    watchRow.setText("Continue watching: the setup kit can allow it");
                }
            });
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (updates != null) updates.setText(Updater.available(this) ? "Update available" : "Updates");
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Config config = Config.load(this);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0B0E14);
        List<File> walls = Wallpapers.list(this);
        Bitmap photo = walls.isEmpty() ? null : Wallpapers.cover(walls.get(0), 640, 360);
        if (photo != null) {
            ImageView bg = new ImageView(this);
            bg.setScaleType(ImageView.ScaleType.CENTER_CROP);
            bg.setImageBitmap(Wallpapers.blur(photo));
            root.addView(bg, new FrameLayout.LayoutParams(-1, -1));
            View dim = new View(this);
            dim.setBackgroundColor(0xB30B0E14);
            root.addView(dim, new FrameLayout.LayoutParams(-1, -1));
        }

        // left: menu
        LinearLayout menu = new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.addView(text("M-o-nAr-c-h", 20, Typeface.BOLD, Color.WHITE));
        TextView themes = text("Themes", 16, Typeface.BOLD, Color.WHITE);
        GradientDrawable sel = new GradientDrawable();
        sel.setCornerRadius(dp(6));
        sel.setColor(0x1FFFFFFF);
        themes.setBackground(sel);
        themes.setPadding(dp(11), dp(8), dp(11), dp(8));
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-1, -2);
        tl.topMargin = dp(20);
        menu.addView(themes, tl);
        // All apps: every app, hidden ones included (hold OK on one to show it on home again)
        menu.addView(menuRow("Sources", new Intent(this, SourcesSettingsActivity.class)), rowParams());
        menu.addView(menuRow("Notes", new Intent(this, NotesActivity.class)), rowParams());
        menu.addView(menuRow("To-do", new Intent(this, NotesActivity.class).putExtra(NotesActivity.TODO, true)), rowParams());
        menu.addView(menuRow("All apps", new Intent(this, AllAppsActivity.class)), rowParams());
        if (!WatchNext.allowed(this)) {
            // the "Continue watching" row (every look but Minimal) needs Android's TV listings permission: ask here, once
            watchRow = menuRow("Continue watching", null);
            watchRow.setOnClickListener(v -> requestPermissions(new String[] {WatchNext.PERMISSION}, ASK_WATCH));
            menu.addView(watchRow, rowParams());
        }
        updates = menuRow(Updater.available(this) ? "Update available" : "Updates", new Intent(this, UpdateActivity.class));
        menu.addView(updates, rowParams());
        menu.addView(menuRow("Android settings", new Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)), rowParams());
        FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(dp(200), -2, Gravity.TOP | Gravity.START);
        ml.setMargins(dp(55), dp(55), 0, 0);
        root.addView(menu, ml);

        // right: one card per look
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setClipChildren(false);
        scroll.setPadding(dp(10), dp(8), dp(10), dp(36));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        TextView head = text("Pick a look. It applies straight away.", 16, Typeface.NORMAL, 0xB3FFFFFF);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-2, -2);
        hl.bottomMargin = dp(16);
        // a broken config.json silently gives defaults on the home screen: say so here, where someone looks
        Config.load(this);
        String bad = Config.problem;
        if (bad != null) {
            TextView warn = text("The settings file (config.json) has a mistake, so default settings are in use. Ask the person who set up this TV. (" + bad + ")",
                    16, Typeface.NORMAL, 0xFFFFC76A);
            LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(dp(820), -2);
            wl.bottomMargin = dp(10);
            col.addView(warn, wl);
        }
        col.addView(head, hl);
        scroll.addView(col);
        FrameLayout.LayoutParams sl = new FrameLayout.LayoutParams(-1, -1, Gravity.TOP | Gravity.START);
        sl.setMargins(dp(290), dp(55), 0, 0);
        root.addView(scroll, sl);

        View current = null;
        LinearLayout row = null;
        for (int i = 0; i < Config.THEMES.length; i++) {
            if (i % COLS == 0) {
                row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setClipChildren(false);
                LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-2, -2);
                if (i > 0) rl.topMargin = dp(14);
                col.addView(row, rl);
            }
            final String id = Config.THEMES[i];
            boolean isCurrent = id.equals(config.theme);
            View c = card(id, Config.THEME_NAMES[i], isCurrent);
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-2, -2);
            if (i % COLS != 0) cl.leftMargin = dp(20);
            row.addView(c, cl);
            if (isCurrent) current = c.findViewWithTag("card");
        }
        setContentView(root);
        if (current != null) current.requestFocus();
    }

    private View card(final String id, String name, boolean isCurrent) {
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setClipChildren(false);

        FrameLayout card = new FrameLayout(this);
        card.setTag("card");
        card.setClipToOutline(true);
        card.setOutlineProvider(new ViewOutlineProvider() {
            @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(8)); }
        });
        card.setBackgroundColor(0xFF222630);
        ImageView pic = new ImageView(this);
        pic.setScaleType(ImageView.ScaleType.CENTER_CROP);
        int res = getResources().getIdentifier("theme_" + id, "drawable", getPackageName());
        if (res != 0) pic.setImageResource(res);
        card.addView(pic, new FrameLayout.LayoutParams(-1, -1));
        if (isCurrent) {
            TextView badge = text("✓ Current", 16, Typeface.BOLD, 0xFF111317);
            GradientDrawable b = new GradientDrawable();
            b.setCornerRadius(dp(10));
            b.setColor(Color.WHITE);
            badge.setBackground(b);
            badge.setPadding(dp(7), dp(2), dp(7), dp(2));
            FrameLayout.LayoutParams bl = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.END);
            bl.setMargins(0, dp(6), dp(6), 0);
            card.addView(badge, bl);
        }
        cell.addView(card, new LinearLayout.LayoutParams(dp(CARD_W), dp(CARD_H)));

        final TextView label = text(name, 16, Typeface.NORMAL, 0xBFFFFFFF);
        label.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(dp(CARD_W), -2);
        ll.topMargin = dp(7);
        cell.addView(label, ll);

        final int accent = Tiles.accent(this);
        final android.graphics.drawable.Drawable ring = Tiles.ring(this, 8, accent);
        card.setFocusable(true);
        card.setClickable(true);
        card.setContentDescription(name + (isCurrent ? ", current look" : ""));
        card.setOnFocusChangeListener((v, has) -> {
            float s = has ? 1.08f : 1f;
            v.animate().scaleX(s).scaleY(s).translationZ(has ? dp(10) : 0).setDuration(160).start();
            card.setForeground(has ? ring : null);
            label.setTextColor(has ? accent : 0xBFFFFFFF);
            label.setTypeface(Typeface.create("sans-serif", has ? Typeface.BOLD : Typeface.NORMAL));
        });
        card.setOnClickListener(v -> {
            Config.chooseTheme(this, id);
            android.util.Log.i("TVHome", "Theme picked on the TV: " + id);
            // back to the home screen, which rebuilds itself in the new look
            startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP));
            finish();
        });
        return cell;
    }

    private TextView text(String s, float sp, int style, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        Ui.size(t, sp);
        t.setTypeface(Typeface.create("sans-serif", style));
        t.setTextColor(color);
        return t;
    }

    private LinearLayout.LayoutParams rowParams() {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
        l.topMargin = dp(4);
        return l;
    }

    /** A row of the side menu: dim text, white pill with dark text when highlighted. */
    private TextView menuRow(String label, final Intent open) {
        final TextView row = text(label, 16, Typeface.NORMAL, 0x99FFFFFF);
        row.setPadding(dp(11), dp(8), dp(11), dp(8));
        final GradientDrawable hi = new GradientDrawable();
        hi.setCornerRadius(dp(6));
        hi.setColor(0xF2FFFFFF);
        row.setFocusable(true);
        row.setClickable(true);
        row.setOnClickListener(v -> Tiles.start(this, open));
        row.setOnFocusChangeListener((v, has) -> {
            row.setBackground(has ? hi : null);
            row.setTextColor(has ? 0xFF111317 : 0x99FFFFFF);
        });
        return row;
    }
}
