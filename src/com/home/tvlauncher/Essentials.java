package com.home.tvlauncher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * The five essentials every look shows: Search, Inputs, All apps, Wi-Fi and Settings.
 * One press of Up from the first app row lands on them; Down (or Back) returns to the app you left.
 * Left and Right stay inside the bar. Each look styles the bar with a {@link Style} and places {@link #bar}.
 */
final class Essentials {
    /** How a look draws its essentials. Sizes in dp, text in sp. */
    static final class Style {
        float size = 44, gap = 12, iconDp = 21;
        // dark glass at rest and a solid disc in the look's accent when focused, so both read on bright photos too
        int rest = 0x73101418, restEdge = 0x40FFFFFF, focusFill = Tiles.NEON, focusEdge = Color.WHITE;
        int icon = Color.WHITE, focusIcon = ON_NEON;
        float focusScale = 1.15f;
        /**
         * Button shape: discs (the default), rounded squares, bare icons that get an underline, a pill that shows
         * its word when focused, or a square with its word underneath. Each look picks one, so their bars differ.
         */
        static final int ROUND = 0, SQUARE = 1, BARE = 2, PILL = 3, TILE = 4;
        int shape = ROUND;
        /** Icon line weight (1 = normal); code-drawn icons only. */
        float weight = 1f;
        /** The look's own top-bar icon set (see Icons.vector), or null for the code-drawn icons. */
        String icons;
        /** Words instead of icons (Minimal). */
        boolean words;
        float textSp = 22;
        int text = 0xCCFFFFFF, focusText = Tiles.NEON;
        /** Tabs (Expressive+): Home, Apps and Inputs as words in pills, then Search, Wi-Fi and Settings as icons. */
        boolean tabs;
        /** Tabs: the current tab's fill, and Apps/Inputs fold away until the bar has focus. */
        int current = 0x22FFFFFF;
        boolean fold;
        /** Typeface for words and tabs (null: the look's default), and its variable-font settings. */
        Typeface face;
        String variation;

        private static final int ON_NEON = 0xFF00344A;

        /** Use the look's accent where the look kept the neon-blue defaults. */
        void accent(int c) {
            if (focusFill == Tiles.NEON) focusFill = c;
            if (focusText == Tiles.NEON) focusText = c;
            if (focusIcon == ON_NEON) focusIcon = Tiles.onAccent(c);
        }
    }

    final LinearLayout bar;
    private final Activity a;
    private final Style s;
    private final List<View> buttons = new ArrayList<>();
    private final List<View> firstRow = new ArrayList<>();
    private final List<View> folds = new ArrayList<>();
    private boolean unfolded;
    /** Fold state: wide = the tabs have their full size in the layout; k = 0 folded, 1 open, as drawn. */
    private boolean wide, measuring;
    private float k;
    private android.animation.ValueAnimator foldAnim;
    /** Views that move while folding, and how far each sits from its open place when folded. */
    private View[] moved;
    private float[] shift;
    /** The bar's parent (Expressive's pill) and its background edges, which move the same way. */
    private ViewGroup pill;
    private Edges edges;
    private float edgeL, edgeR;
    private View remembered;
    /** The wrapped screen (focus searches that must skip the bar run inside it). */
    private ViewGroup root;
    private View wifiDot;
    private TextView wifiWord;
    private GradientDrawable wordDot;

    Essentials(Activity a, Style style) {
        this.a = a;
        this.s = style;
        bar = new LinearLayout(a);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setClipChildren(false);
        bar.setClipToPadding(false);
        final Intent search = searchIntent(a);
        if (s.tabs) {
            // Home is the screen you are on: it just goes back down to the app you came from
            View home = tab("Home", true, () -> { View r = back(); if (r != null) r.requestFocus(); else if (!firstRow.isEmpty()) firstRow.get(0).requestFocus(); });
            View apps = tab("Apps", false, () -> Tiles.start(a, new Intent(a, AllAppsActivity.class)));
            View inputs = tab("Inputs", false, () -> Tiles.start(a, new Intent(a, SourcesActivity.class)));
            if (s.fold) { folds.add(apps); folds.add(inputs); }
            if (search != null) add(Icons.SEARCH, "Search", () -> Tiles.start(a, search));
            View wifi = add(Icons.WIFI, "Wi-Fi", () ->
                    Tiles.start(a, new Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
            add(Icons.GEAR, "Settings", () -> Tiles.start(a, new Intent(a, ThemesActivity.class)));
            addOfflineDot(wifi);
            refresh();
            for (View f : folds) f.setFocusable(false);
            if (!folds.isEmpty()) narrow();
            return;
        }
        if (search != null) add(Icons.SEARCH, "Search", () -> Tiles.start(a, search));
        add(Icons.INPUT, "Inputs", () -> Tiles.start(a, new Intent(a, SourcesActivity.class)));
        add(Icons.GRID, "All apps", () -> Tiles.start(a, new Intent(a, AllAppsActivity.class)));
        View wifi = add(Icons.WIFI, "Wi-Fi", () ->
                Tiles.start(a, new Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
        add(Icons.GEAR, "Settings", () -> Tiles.start(a, new Intent(a, ThemesActivity.class)));
        addOfflineDot(wifi);
        refresh();
    }

    /**
     * Google TV search with its on-screen keyboard (the assistant request with Android's "keyboard input" hint;
     * on the TCL this opens Google's KeyboardSearchActivity). Else a plain global search, which on Google TV is
     * voice search, as from the remote's mic. Null if nothing on this box answers either.
     */
    static Intent searchIntent(Context c) {
        Intent typed = new Intent(Intent.ACTION_ASSIST).putExtra(Intent.EXTRA_ASSIST_INPUT_HINT_KEYBOARD, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (answers(c, typed)) return typed;
        Intent global = new Intent("android.search.action.GLOBAL_SEARCH").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return answers(c, global) ? global : null;
    }

    /** One app answers this (not nothing, and not Android's "open with" chooser on a box with several). */
    private static boolean answers(Context c, Intent i) {
        android.content.ComponentName cn = i.resolveActivity(c.getPackageManager());
        return cn != null && !"android".equals(cn.getPackageName());
    }

    /** Views (or containers of views) that count as the first app row: Up from them goes to the bar. */
    void firstRow(View v) { if (v != null) firstRow.add(v); }

    /** The look's "Continue watching" row (1.3.0), which sits above its first row: Up from the apps reaches it. */
    private View watch;
    /** The app that Up left to step into the row, for Down from the row. */
    private View beforeRow;
    void watchRow(View row) { watch = row; }

    /** True while one of the essentials has focus because the user moved there (not Android's first focus). */
    boolean hasFocus() { return bar.hasFocus() && remembered != null; }

    /** The app Down and Back return to (for screens that rebuild their rows while the bar has focus). */
    void remember(View v) { remembered = v; }

    /** The bar's first essential (where Up lands). */
    View first() { return buttons.isEmpty() ? null : buttons.get(0); }

    /** Call when the screen comes back: updates the Wi-Fi offline dot. */
    void refresh() {
        boolean on = online();
        if (wifiDot != null) wifiDot.setVisibility(on ? View.GONE : View.VISIBLE);
        if (wifiWord != null) wifiWord.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, on ? null : wordDot, null);
    }

    /** Back pressed: if the bar has focus, return to the app it came from. */
    boolean onBack() {
        View f = a.getCurrentFocus();
        if (f == null || !inside(f, bar)) return false;
        View r = back();
        if (r == null) return false;
        r.requestFocus();
        return true;
    }

    /** Wrap a look's screen so its focus moves follow the essentials rules. */
    FrameLayout wrap(View content) {
        final FrameLayout root = new FrameLayout(a) {
            @Override public View focusSearch(View focused, int direction) {
                return route(focused, direction, super.focusSearch(focused, direction));
            }
        };
        this.root = root;
        root.setClipChildren(false);
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));
        // once focus is back on an app, the bar no longer has an app to return to
        FocusWatch.on(root, (was, now) -> { // added and removed with the screen: see FocusWatch
            if (now != null && !inside(now, bar)) remembered = null;
            // one line per move for test scripts; off unless switched on with: adb shell setprop log.tag.TVHomeFocus VERBOSE
            if (now != null && android.util.Log.isLoggable("TVHomeFocus", android.util.Log.VERBOSE)) android.util.Log.v("TVHomeFocus", (inside(now, bar) ? "ess:" : "app:") + now.getContentDescription());
            if (!folds.isEmpty()) fold(now != null && inside(now, bar));
        });
        // the Wi-Fi dot follows the connection while the screen is up, not only when it comes back
        final ConnectivityManager cm = (ConnectivityManager) a.getSystemService(Context.CONNECTIVITY_SERVICE);
        final ConnectivityManager.NetworkCallback net = new ConnectivityManager.NetworkCallback() {
            @Override public void onAvailable(android.net.Network n) { bar.post(Essentials.this::refresh); }
            @Override public void onLost(android.net.Network n) { bar.post(Essentials.this::refresh); }
            @Override public void onCapabilitiesChanged(android.net.Network n, NetworkCapabilities c) { bar.post(Essentials.this::refresh); }
        };
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) {
                try { cm.registerDefaultNetworkCallback(net); } catch (Exception e) { Oops.once("watching the network", e); }
            }
            @Override public void onViewDetachedFromWindow(View v) {
                try { cm.unregisterNetworkCallback(net); } catch (Exception ignored) { }
            }
        });
        return root;
    }

    // ---------- focus rules ----------
    View route(View focused, int dir, View next) {
        if (focused == null) return next;
        if (watch != null && inside(focused, watch)) return fromRow(focused, dir, next);
        if (inside(focused, bar)) {
            if (dir == View.FOCUS_DOWN) {
                View r = back();
                if (r != null) return r;
                return next != null && !inside(next, bar) ? next : null;
            }
            // Left and Right step to the next essential (not Android's nearest-view search, which can pick
            // a tile that looks close because its row is scrolled); nothing leaves the bar except Down
            int i = indexOf(focused);
            if (dir == View.FOCUS_LEFT && i > 0) return buttons.get(i - 1);
            if (dir == View.FOCUS_RIGHT && i >= 0 && i < buttons.size() - 1) return buttons.get(i + 1);
            return null;
        }
        if (dir == View.FOCUS_UP && inFirstRow(focused)) {
            View card = rowAbove(focused);
            if (card != null) { beforeRow = focused; return card; }
        }
        if (dir == View.FOCUS_UP && inFirstRow(focused) && first() != null) {
            remembered = focused;
            return first();
        }
        // the bar is reached only with Up from the first row. Anything else that Android's nearest-view search
        // sends into the bar (it can, in looks that scroll their rows by moving them) looks again without the bar.
        if (next != null && inside(next, bar)) return withoutBar(focused, dir);
        return next;
    }

    /** In the row: Left and Right stay in it, Up goes to the bar (like the first row), Down back to the apps. */
    private View fromRow(View focused, int dir, View next) {
        if (dir == View.FOCUS_UP) {
            if (first() == null) return null;
            remembered = focused;
            return first();
        }
        if (dir == View.FOCUS_DOWN) {
            View r = beforeRow;
            if (r != null && r.isAttachedToWindow() && r.isShown()) return r;
            return next != null && !inside(next, bar) && !inside(next, watch) ? next : backToApps();
        }
        // Left and Right move along the row; leaving it sideways is fine (Sidebar: back to the list), not into the bar
        return next != null && !inside(next, bar) ? next : null;
    }

    /** The row's card nearest above {@code v}, when the row is shown, has cards and sits above it; else null. */
    private View rowAbove(View v) {
        if (watch == null || !watch.isShown()) return null;
        java.util.ArrayList<View> cards = new java.util.ArrayList<>();
        watch.addFocusables(cards, View.FOCUS_UP);
        if (cards.isEmpty()) return null;
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        int top = at[1], mid = at[0] + v.getWidth() / 2;
        View best = null;
        int bestD = Integer.MAX_VALUE;
        for (View c : cards) {
            int[] ca = new int[2];
            c.getLocationOnScreen(ca);
            if (ca[1] + c.getHeight() / 2 > top) continue; // not above (its middle is below the app's top)
            int d = Math.abs(ca[0] + c.getWidth() / 2 - mid);
            if (d < bestD) { bestD = d; best = c; }
        }
        return best;
    }

    /** Somewhere sensible among the apps when the row lets go of focus (Down with nothing below, or emptied). */
    View backToApps() {
        View r = beforeRow;
        if (r != null && r.isAttachedToWindow() && r.isShown()) return r;
        for (View row : firstRow) if (row.isShown()) {
            java.util.ArrayList<View> l = new java.util.ArrayList<>();
            row.addFocusables(l, View.FOCUS_DOWN);
            if (!l.isEmpty()) return l.get(0);
        }
        return first();
    }

    private View withoutBar(View focused, int dir) {
        if (root == null) return null;
        int was = bar.getDescendantFocusability();
        bar.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        try {
            return android.view.FocusFinder.getInstance().findNextFocus(root, focused, dir);
        } finally {
            bar.setDescendantFocusability(was);
        }
    }

    private View back() {
        View r = remembered;
        return r != null && r.isAttachedToWindow() && r.isShown() ? r : null;
    }

    private int indexOf(View v) {
        for (int i = 0; i < buttons.size(); i++) if (inside(v, buttons.get(i))) return i;
        return -1;
    }

    private boolean inFirstRow(View v) {
        for (View row : firstRow) if (inside(v, row)) return true;
        return false;
    }

    private static boolean inside(View v, View container) {
        for (View x = v; x != null; ) {
            if (x == container) return true;
            ViewParent p = x.getParent();
            x = p instanceof View ? (View) p : null;
        }
        return false;
    }

    // ---------- buttons ----------
    private int dp(float v) { return Tiles.dp(a, v); }

    private View add(int iconType, String label, final Runnable action) {
        final View b = s.words ? word(label) : button(iconType, label);
        b.setFocusable(true);
        b.setFocusableInTouchMode(true);
        b.setClickable(true);
        b.setContentDescription(label);
        b.setOnClickListener(v -> action.run());
        if (s.words && !buttons.isEmpty()) {
            // a drawn dot centred on the words' line (a "·" character sat on the baseline and read as a full stop)
            View dot = new View(a);
            GradientDrawable dd = new GradientDrawable();
            dd.setShape(GradientDrawable.OVAL);
            dd.setColor(s.text);
            dot.setBackground(dd);
            int d = Math.max(2, dp(s.textSp * 0.16f));
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(d, d);
            dl.gravity = Gravity.CENTER_VERTICAL;
            dl.leftMargin = dl.rightMargin = dp(s.gap / 2);
            bar.addView(dot, dl);
        }
        LinearLayout.LayoutParams l = s.words || s.shape == Style.TILE ? new LinearLayout.LayoutParams(-2, -2)
                : s.shape == Style.PILL ? new LinearLayout.LayoutParams(-2, dp(s.size))
                : new LinearLayout.LayoutParams(dp(s.size), dp(s.size));
        if (!s.words && !buttons.isEmpty()) l.leftMargin = dp(s.gap);
        bar.addView(b, l);
        buttons.add(b);
        return b;
    }

    /** An icon button in the look's shape (see Style.shape). */
    private View button(int iconType, String label) {
        final FrameLayout b = new FrameLayout(a);
        b.setClipChildren(false);
        final Icons icon = new Icons(a, s.icons, iconType, s.icon);
        icon.weight = s.weight;
        ImageView iv = new ImageView(a);
        iv.setImageDrawable(icon);
        final GradientDrawable bg = new GradientDrawable();
        bg.setColor(s.rest);
        if (s.restEdge != 0) bg.setStroke(dp(1), s.restEdge);
        TextView word = null;
        View line = null;
        switch (s.shape) {
            case Style.BARE: { // no backing: the icon takes the accent and a short line grows under it
                b.addView(iv, new FrameLayout.LayoutParams(dp(s.iconDp), dp(s.iconDp), Gravity.CENTER));
                line = new View(a);
                GradientDrawable ld = new GradientDrawable();
                ld.setColor(s.focusFill);
                ld.setCornerRadius(dp(1));
                line.setBackground(ld);
                line.setScaleX(0f);
                b.addView(line, new FrameLayout.LayoutParams(dp(s.iconDp), dp(2), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
                break;
            }
            case Style.PILL: { // a pill holding the icon; the word slides in beside it when focused
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                int pad = (dp(s.size) - dp(s.iconDp)) / 2;
                row.setPadding(pad, 0, pad, 0);
                bg.setCornerRadius(dp(s.size));
                row.setBackground(bg);
                row.addView(iv, new LinearLayout.LayoutParams(dp(s.iconDp), dp(s.iconDp)));
                word = label(label, s.focusIcon);
                word.setVisibility(View.GONE);
                LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-2, -2);
                wl.leftMargin = dp(8);
                row.addView(word, wl);
                b.addView(row, new FrameLayout.LayoutParams(-2, -1));
                break;
            }
            case Style.TILE: { // a rounded square with the word under it
                LinearLayout col = new LinearLayout(a);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setGravity(Gravity.CENTER_HORIZONTAL);
                col.setClipChildren(false);
                FrameLayout sq = new FrameLayout(a);
                bg.setCornerRadius(dp(s.size * 0.3f));
                sq.setBackground(bg);
                sq.addView(iv, new FrameLayout.LayoutParams(dp(s.iconDp), dp(s.iconDp), Gravity.CENTER));
                col.addView(sq, new LinearLayout.LayoutParams(dp(s.size), dp(s.size)));
                word = label(label, s.text);
                LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(-2, -2);
                wl.topMargin = dp(6);
                col.addView(word, wl);
                b.addView(col, new FrameLayout.LayoutParams(-2, -2));
                b.setTag(sq); // the Wi-Fi offline dot goes on the square
                break;
            }
            default: { // ROUND and SQUARE: the button itself is the backing
                if (s.shape == Style.SQUARE) bg.setCornerRadius(dp(s.size * 0.28f));
                else bg.setShape(GradientDrawable.OVAL);
                b.setBackground(bg);
                b.addView(iv, new FrameLayout.LayoutParams(dp(s.iconDp), dp(s.iconDp), Gravity.CENTER));
            }
        }
        final TextView w = word;
        final View ul = line;
        final boolean bare = s.shape == Style.BARE, tile = s.shape == Style.TILE;
        b.setOnFocusChangeListener((v, has) -> {
            // two signals: it grows, and its colours change
            if (bare) {
                icon.setColor(has ? s.focusFill : s.icon);
                if (ThemeLayout.motion()) ul.animate().scaleX(has ? 1f : 0f).setDuration(160).start();
                else ul.setScaleX(has ? 1f : 0f);
            } else {
                bg.setColor(has ? s.focusFill : s.rest);
                if (has) bg.setStroke(dp(2), s.focusEdge);
                else if (s.restEdge != 0) bg.setStroke(dp(1), s.restEdge);
                else bg.setStroke(0, Color.TRANSPARENT);
                icon.setColor(has ? s.focusIcon : s.icon);
            }
            if (w != null && tile) w.setTextColor(has ? s.focusFill : s.text);
            if (w != null && !tile) w.setVisibility(has ? View.VISIBLE : View.GONE);
            float k = has ? (ThemeLayout.motion() ? s.focusScale : 1f + (s.focusScale - 1f) / 2f) : 1f;
            v.animate().scaleX(k).scaleY(k).setDuration(140).start();
        });
        return b;
    }

    /** A small word for PILL and TILE buttons. */
    private TextView label(String text, int color) {
        TextView t = new TextView(a);
        t.setText(text);
        Ui.size(t, s.shape == Style.TILE ? 16 : 17);
        t.setTypeface(s.face != null ? s.face : Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setTextColor(color);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END); // a long word ends in ... instead of being cut mid-letter
        if (s.shape == Style.TILE) t.setShadowLayer(dp(4), 0, dp(1), 0xCC000000); // the word sits on the photo
        return t;
    }

    private View word(String label) {
        final TextView t = new TextView(a);
        t.setText(label);
        Ui.size(t, s.textSp);
        t.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        t.setTextColor(s.text);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setShadowLayer(dp(4), 0, 0, 0x80000000);
        // the accent underline is drawn on the word itself, growing out from the middle when focused
        // (a separate line view stretched the first word across the whole bar)
        GradientDrawable lineD = new GradientDrawable();
        lineD.setColor(s.focusText);
        final android.graphics.drawable.ClipDrawable line = new android.graphics.drawable.ClipDrawable(
                lineD, Gravity.CENTER_HORIZONTAL, android.graphics.drawable.ClipDrawable.HORIZONTAL);
        android.graphics.drawable.LayerDrawable bg = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{line});
        bg.setLayerHeight(0, dp(2));
        bg.setLayerGravity(0, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL);
        t.setBackground(bg);
        t.setPadding(0, 0, 0, dp(7));
        t.setOnFocusChangeListener((v, has) -> {
            t.setTextColor(has ? s.focusText : s.text);
            t.setTypeface(Typeface.create(has ? "sans-serif-medium" : "sans-serif-light", Typeface.NORMAL));
            int to = has ? 10000 : 0;
            Object old = t.getTag();
            if (old instanceof android.animation.Animator) ((android.animation.Animator) old).cancel();
            if (!ThemeLayout.motion()) { line.setLevel(to); return; }
            android.animation.ValueAnimator an = android.animation.ValueAnimator.ofInt(line.getLevel(), to);
            an.setDuration(200);
            an.addUpdateListener(x -> line.setLevel((int) x.getAnimatedValue()));
            t.setTag(an);
            an.start();
        });
        return t;
    }

    /** A tab: a word in a pill (Expressive+). */
    private View tab(String label, boolean current, final Runnable action) {
        final TextView t = new TextView(a);
        t.setText(label);
        Ui.size(t, s.textSp);
        t.setTypeface(s.face != null ? s.face : Typeface.create("sans-serif-medium", Typeface.NORMAL));
        if (s.variation != null) t.setFontVariationSettings(s.variation);
        t.setTextColor(s.icon);
        t.setIncludeFontPadding(false);
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(13), 0, dp(13), 0);
        final int restFill = current ? s.current : s.rest;
        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(s.size));
        bg.setColor(restFill);
        t.setBackground(bg);
        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setClickable(true);
        t.setContentDescription(label);
        t.setOnClickListener(v -> action.run());
        t.setOnFocusChangeListener((v, has) -> {
            bg.setColor(has ? s.focusFill : restFill);
            t.setTextColor(has ? s.focusIcon : s.icon);
            float k = has ? (ThemeLayout.motion() ? s.focusScale : 1f + (s.focusScale - 1f) / 2f) : 1f;
            v.animate().scaleX(k).scaleY(k).setDuration(140).start();
        });
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-2, dp(s.size));
        if (!buttons.isEmpty()) l.leftMargin = dp(s.gap);
        bar.addView(t, l);
        buttons.add(t);
        return t;
    }

    /**
     * Fold the Apps and Inputs tabs away (bar not focused) or open them (bar focused), with a spring.
     * The layout changes twice at most: to full size when opening starts, back to folded when closing ends.
     * In between only translation, clipping and alpha change, so no frame needs a new layout.
     */
    private void fold(boolean open) {
        if (open == unfolded) return;
        unfolded = open;
        if (foldAnim != null) foldAnim.cancel();
        // folded tabs can't take focus
        for (View f : folds) { f.setFocusable(open); if (open) f.setFocusableInTouchMode(true); }
        if (!ThemeLayout.motion()) {
            if (open) { widen(); clear(1f); k = 1f; } else narrow();
            return;
        }
        if (!open && (measuring || moved == null)) { narrow(); return; }
        if (open && !wide) {
            // FLIP: note where everything is now, lay out once at full size, then start each view at its old place
            collect();
            final float[] before = places();
            widen();
            measuring = true;
            bar.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    bar.getViewTreeObserver().removeOnPreDrawListener(this);
                    if (!measuring) return true;
                    measuring = false;
                    float[] after = places();
                    int n = moved.length;
                    for (int i = 0; i < n; i++) shift[i] = before[i] - after[i];
                    edgeL = before[n] - after[n];
                    edgeR = before[n + 1] - after[n + 1];
                    show(0f);
                    run(1f);
                    return true;
                }
            });
            return;
        }
        run(open ? 1f : 0f);
    }

    private void run(float to) {
        android.animation.ValueAnimator an = android.animation.ValueAnimator.ofFloat(k, to);
        an.setDuration(to > 0f ? 380 : 250);
        an.setInterpolator(to > 0f ? V2.SPRING : V2.SOFT);
        an.addUpdateListener(x -> show((float) x.getAnimatedValue()));
        // closed: give the space back with one layout
        if (to == 0f) an.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override public void onAnimationEnd(android.animation.Animator x) { if (!unfolded && foldAnim == x) narrow(); }
        });
        foldAnim = an;
        an.start();
    }

    /** Draw the fold at v (0 folded, 1 open) on top of the full-size layout. Positions follow the old layout animation. */
    private void show(float v) {
        k = v;
        float r = 1f - v, a = Math.min(1f, Math.max(0f, v));
        for (int i = 0; i < moved.length; i++) {
            View m = moved[i];
            if (folds.contains(m)) {
                // a tab shows as a centred slice v of its width, as when its width itself grew
                int w = (Integer) m.getTag(R.id.fold_width);
                m.setTranslationX(r * (shift[i] - w / 2f));
                clip.set(Math.round(w * r / 2f), 0, Math.round(w * (1f + v) / 2f), m.getHeight());
                m.setClipBounds(clip);
                m.setAlpha(a);
            } else {
                m.setTranslationX(r * shift[i]);
            }
        }
        if (edges != null) {
            edges.l = r * edgeL;
            edges.r = r * edgeR;
            pill.invalidate();
            pill.invalidateOutline();
        }
    }
    private final android.graphics.Rect clip = new android.graphics.Rect();

    /** Reset everything drawn by show(); the folds get alpha a. */
    private void clear(float a) {
        if (moved != null) for (View m : moved) m.setTranslationX(0f);
        for (View f : folds) { f.setClipBounds(null); f.setAlpha(a); }
        if (edges != null) { edges.l = edges.r = 0f; pill.invalidate(); pill.invalidateOutline(); }
    }

    /** Full-size tabs in the layout. */
    private void widen() {
        for (View f : folds) size(f, true);
        wide = true;
    }

    /** No width and no gap in the layout: the icons sit where they would without the tabs. */
    private void narrow() {
        measuring = false;
        for (View f : folds) size(f, false);
        clear(0f);
        wide = false;
        k = 0f;
    }

    private void size(View f, boolean open) {
        LinearLayout.LayoutParams l = (LinearLayout.LayoutParams) f.getLayoutParams();
        if (f.getTag(R.id.fold_width) == null) {
            f.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
            f.setTag(R.id.fold_width, f.getMeasuredWidth());
            f.setTag(R.id.fold_gap, l.leftMargin);
        }
        l.width = open ? (Integer) f.getTag(R.id.fold_width) : 0;
        l.leftMargin = open ? (Integer) f.getTag(R.id.fold_gap) : 0;
        f.setLayoutParams(l);
    }

    /**
     * What moves when the tabs fold: the bar's own views and the other views in its parent (Expressive's
     * pill with the clock). The parent's background gets wrapped so its edges can move too.
     */
    private void collect() {
        if (moved != null) return;
        List<View> m = new ArrayList<>();
        ViewParent p = bar.getParent();
        if (p instanceof ViewGroup) {
            pill = (ViewGroup) p;
            for (int i = 0; i < pill.getChildCount(); i++) if (pill.getChildAt(i) != bar) m.add(pill.getChildAt(i));
            android.graphics.drawable.Drawable bg = pill.getBackground();
            if (bg != null) { edges = new Edges(bg); pill.setBackground(edges); }
        }
        for (int i = 0; i < bar.getChildCount(); i++) m.add(bar.getChildAt(i));
        moved = m.toArray(new View[0]);
        shift = new float[moved.length];
    }

    /** Layout x of each moved view, then the parent's left and right edges (translation not counted). */
    private float[] places() {
        int n = moved.length;
        float[] x = new float[n + 2];
        for (int i = 0; i < n; i++) x[i] = layoutX(moved[i]);
        if (pill != null) { x[n] = layoutX(pill); x[n + 1] = x[n] + pill.getWidth(); }
        return x;
    }

    private static float layoutX(View v) {
        float x = 0;
        for (View p = v; p != null; ) {
            x += p.getLeft() - p.getScrollX();
            ViewParent q = p.getParent();
            p = q instanceof View ? (View) q : null;
        }
        return x + v.getScrollX();
    }

    /** A background drawn with its left and right edges moved by l and r pixels (shadow outline too). */
    private static final class Edges extends android.graphics.drawable.Drawable {
        final android.graphics.drawable.Drawable d;
        float l, r;
        Edges(android.graphics.drawable.Drawable d) { this.d = d; }
        private void place() {
            android.graphics.Rect b = getBounds();
            d.setBounds(b.left + Math.round(l), b.top, b.right + Math.round(r), b.bottom);
        }
        @Override public void draw(android.graphics.Canvas c) { place(); d.draw(c); }
        @Override public void getOutline(android.graphics.Outline o) { place(); d.getOutline(o); }
        @Override public void setAlpha(int alpha) { d.setAlpha(alpha); }
        @Override public void setColorFilter(android.graphics.ColorFilter cf) { d.setColorFilter(cf); }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    /** A small amber dot on the Wi-Fi essential, shown while the TV has no internet. */
    private void addOfflineDot(View wifi) {
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(0xFFFFB020);
        g.setStroke(dp(1.5f), 0xFF000000);
        if (wifi instanceof FrameLayout) {
            wifiDot = new View(a);
            wifiDot.setBackground(g);
            wifiDot.setVisibility(View.GONE);
            FrameLayout host = wifi.getTag() instanceof FrameLayout ? (FrameLayout) wifi.getTag() : (FrameLayout) wifi;
            host.addView(wifiDot, new FrameLayout.LayoutParams(dp(11), dp(11), Gravity.TOP | Gravity.END));
        } else if (wifi instanceof TextView) { // words: the dot follows the word
            g.setSize(dp(9), dp(9));
            wifiWord = (TextView) wifi;
            wordDot = g;
            wifiWord.setCompoundDrawablePadding(dp(6));
        }
    }

    /** Online = the active network reaches the internet. A "force-offline" file in M-o-nAr-c-h's folder fakes offline (for testing). */
    private boolean online() {
        if (new File(Config.dir(a), "force-offline").exists()) return false;
        try {
            ConnectivityManager cm = (ConnectivityManager) a.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkCapabilities nc = cm.getNetworkCapabilities(cm.getActiveNetwork());
            // VALIDATED: the connection actually reaches the internet (Wi-Fi joined but no internet counts as offline)
            return nc != null && nc.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED);
        } catch (Exception e) {
            return true; // can't tell: don't warn
        }
    }
}
