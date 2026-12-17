package com.home.tvlauncher;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** "Sidebar": clock and app list in a frosted panel on the left, a big preview of the chosen app on the right. */
final class SidebarLayout extends ThemeLayout {
    private static final float PANEL_W = 270, THUMB_W = 64, THUMB_H = 36, RING_GAP = 2, R_THUMB = 6, R_CARD = 24;
    private Fader bg;
    private FrameLayout card;
    private TextView title, hint;

    /*
     * Photos are decoded ahead, while the list is still. Decoding one at the moment the highlight moved made every frame of
     * that move slow on the TV (it shares its memory with the graphics chip): about 45 ms a frame instead of 28.
     * They are kept as hardware bitmaps, which live in graphics memory only, so there is no second copy and nothing to upload.
     */
    private static final int READY_MAX = 8, SETTLE_MS = 800, AHEAD = 4;
    private static final ExecutorService DECODER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sidebar-photos");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        return t;
    });
    private final HashMap<Integer, Bitmap> ready = new HashMap<>(); // by photoKey

    @Override void trim() {
        super.trim();
        ready.clear(); // the photo on screen stays; the others are decoded again when their row comes near
    }
    private final HashSet<Integer> loading = new HashSet<>();
    private final Handler ui = new Handler(Looper.getMainLooper());
    private View root;
    private int focused, count;
    private volatile boolean gone; // detached: queued decodes are skipped
    private final Runnable settle = () -> preload(focused - AHEAD + 1, focused + AHEAD + 1);

    SidebarLayout(Activity a, Config c, int w, int h) { super(a, c, w, h); }

    /** A new photo with each app: kept at 1280 px wide, as full-width photos were slower here and used 30 MB more. */
    @Override int photoWidth() { return 1280; }

    @Override View build() {
        final FrameLayout root = new FrameLayout(a);
        this.root = root;
        root.setBackgroundColor(0xFF0A0C12);
        root.setClipChildren(false);
        bg = new Fader(root);
        root.addView(gradient(GradientDrawable.Orientation.BOTTOM_TOP, 0x8C000000, 0x00000000), new FrameLayout.LayoutParams(-1, screenH / 2, Gravity.BOTTOM));

        // right: preview of the highlighted app
        LinearLayout prev = new LinearLayout(a);
        prev.setOrientation(LinearLayout.VERTICAL);
        card = new FrameLayout(a);
        card.setElevation(dp(20));
        card.setClipToOutline(true);
        card.setOutlineProvider(rounded(R_CARD));
        // 1.6x a TV banner's 320 x 180 px: bigger only stretched the banner soft
        prev.addView(card, new LinearLayout.LayoutParams(dp(256), dp(144)));
        title = text("", 28, "sans-serif", Typeface.BOLD, Color.WHITE);
        title.setShadowLayer(dp(10), 0, 0, 0x99000000);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(-2, -2);
        tl.topMargin = dp(17);
        prev.addView(title, tl);
        hint = text("", 16, "sans-serif", Typeface.NORMAL, 0xCCFFFFFF);
        hint.setShadowLayer(dp(6), 0, 0, 0x99000000);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-2, -2);
        hl.topMargin = dp(5);
        prev.addView(hint, hl);
        root.addView(prev, at(-2, -2, Gravity.TOP | Gravity.START, PANEL_W + 50, 120, 0, 0));

        // left: frosted panel
        GlassView panel = new GlassView(a, 0);
        panel.setBlur(Wallpapers.blur(photoOfTheDay()));
        View tint = new View(a);
        tint.setBackgroundColor(0xA60A0C12);
        panel.addView(tint, match());
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(35), dp(32), dp(20), 0);
        col.addView(clock("HH:mm", 32, "sans-serif-light", Color.WHITE), new LinearLayout.LayoutParams(-2, -2));
        TextView date = clock("EEEE d MMMM", 10, "sans-serif", 0xA6FFFFFF);
        LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(-2, -2);
        dl.topMargin = dp(4);
        dl.bottomMargin = dp(16);
        col.addView(date, dl);
        // the connected HDMI inputs, between the date and the app list
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-2, -2);
        sl.bottomMargin = dp(16);
        col.addView(new SourcesWidget(a, accent(), 11).heading(LookStyle.of("sidebar").label), sl);
        final ScrollView scroll = new WholeTiles.Column(a);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(false); // no fade strip at the bottom of the list
        scroll.setClipToPadding(false);
        scroll.setPadding(0, 0, 0, dp(24));
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        col.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        panel.addView(col, match());
        root.addView(panel, new FrameLayout.LayoutParams(dp(PANEL_W), -1, Gravity.START));
        // the bar as pills that show their word when focused, like the sidebar's named rows
        Essentials.Style es = new Essentials.Style();
        es.icons = "sidebar";
        es.shape = Essentials.Style.PILL;
        es.size = 40; es.iconDp = 19; es.gap = 8; es.focusScale = 1.05f; es.focusEdge = 0;
        root.addView(essentials(es).bar, at(-2, -2, Gravity.TOP | Gravity.END, 0, 34, 55, 0));

        List<AppItem> items = AppItem.collect(a, config);
        count = items.size();
        View first = null;
        for (int i = 0; i < items.size(); i++) {
            final AppItem it = items.get(i);
            final int index = i;
            LinearLayout row = new LinearLayout(a);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), 0, dp(8), 0);
            row.setClipChildren(false);
            final FrameLayout thumb = new FrameLayout(a);
            thumb.setClipChildren(false);
            final FrameLayout t = art(it, R_THUMB, 18);
            FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(-1, -1);
            tp.setMargins(dp(RING_GAP), dp(RING_GAP), dp(RING_GAP), dp(RING_GAP));
            thumb.addView(t, tp);
            row.addView(thumb, new LinearLayout.LayoutParams(dp(THUMB_W + 2 * RING_GAP), dp(THUMB_H + 2 * RING_GAP)));
            // the row is what takes focus; the thumbnail gets Expressive's tile treatment with it
            // focus shows as the row's fill, bar and coloured name; a ring on the thumbnail too was one cue too many
            final View.OnFocusChangeListener thumbFocus = (v, has) -> { };
            final TextView name = text(it.name, 16, "sans-serif", Typeface.NORMAL, 0xBFFFFFFF);
            Ui.twoLines(name); // up to two lines, "..." only after the second
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
            nl.leftMargin = dp(11);
            row.addView(name, nl);
            final GradientDrawable hi = new GradientDrawable();
            hi.setCornerRadius(dp(7));
            hi.setColor((accent() & 0x00FFFFFF) | 0x29000000);
            final GradientDrawable bar = new GradientDrawable();
            bar.setColor(accent());
            bar.setCornerRadius(dp(2));
            final android.graphics.drawable.LayerDrawable sel = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{hi, bar});
            sel.setLayerSize(1, dp(2.5f), dp(18));
            sel.setLayerGravity(1, Gravity.START | Gravity.CENTER_VERTICAL);
            focusable(row, it);
            row.setOnFocusChangeListener((v, has) -> {
                thumbFocus.onFocusChange(thumb, has);
                v.setBackground(has ? sel : null);
                name.setTextColor(has ? accent() : 0xBFFFFFFF);
                name.setTypeface(Typeface.create("sans-serif", has ? Typeface.BOLD : Typeface.NORMAL));
                if (has) {
                    show(it, index);
                    keepInView(scroll, v, dp(28));
                    focused = index;
                    ui.removeCallbacks(settle);
                    ui.postDelayed(settle, SETTLE_MS);
                }
            });
            LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(-1, dp(THUMB_H + 2 * RING_GAP + 8));
            rl.topMargin = i > 0 ? dp(3) : 0;
            list.addView(row, rl);
            if (first == null) first = row;
        }
        ess.firstRow(first); // only the top of the list: Up from further down moves up the list
        if (first != null) first.requestFocus();
        final Runnable firstRows = () -> preload(0, READY_MAX);
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { gone = false; ui.postDelayed(firstRows, 500); } // after the first frames
            @Override public void onViewDetachedFromWindow(View v) {
                gone = true;
                loading.clear();
                ui.removeCallbacks(firstRows);
                ui.removeCallbacks(settle);
                ready.clear();
            }
        });
        return root;
    }

    /** Decode, off the main thread, the photos for list rows from..to-1 (nearest first) that are not ready yet. */
    private void preload(int from, int to) {
        if (!root.isAttachedToWindow()) return;
        from = Math.max(0, from);
        to = Math.min(count, to);
        ArrayList<Integer> rows = new ArrayList<>();
        for (int i = from; i < to; i++) rows.add(i);
        java.util.Collections.sort(rows, (x, y) -> Math.abs(x - focused) - Math.abs(y - focused)); // nearest first
        ArrayList<Integer> want = new ArrayList<>();
        for (int i : rows) {
            int k = photoKey(i);
            if (k >= 0 && !want.contains(k)) want.add(k);
        }
        ready.keySet().retainAll(want); // drop photos the rows nearby do not use
        final List<File> fs = photoFiles();
        final int w = photoW(), h = photoH();
        for (final int k : want) {
            if (ready.containsKey(k) || loading.contains(k) || ready.size() + loading.size() >= READY_MAX) continue;
            loading.add(k);
            final File f = fs.get(k);
            DECODER.execute(() -> {
                if (gone) return; // the screen was rebuilt while this waited
                Bitmap b = Wallpapers.cover(f, w, h);
                Bitmap hw = b == null ? null : b.copy(Bitmap.Config.HARDWARE, false);
                if (hw != null) b.recycle();
                final Bitmap out = hw != null ? hw : b;
                ui.post(() -> {
                    loading.remove(k);
                    if (out != null && root.isAttachedToWindow()) ready.put(k, out);
                });
            });
        }
    }

    private void show(AppItem it, int index) {
        Bitmap p = ready.get(photoKey(index));
        bg.show(p != null ? p : photo(index));
        card.removeAllViews();
        card.addView(art(it, R_CARD, 90), match());
        title.setText(it.name);
        say(hint, it.hint());
    }
}
