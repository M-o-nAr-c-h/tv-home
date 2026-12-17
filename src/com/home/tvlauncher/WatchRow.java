package com.home.tvlauncher;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * "Continue watching" in every look (1.3.0): the shows apps put on Android's Watch Next list, read off the main thread.
 * Each look gets the row in its own free space ({@link #place}), so nothing else on the screen moves. The space is kept
 * whenever the list may be read, also while it is empty or still loading, so the row never pushes anything when it
 * fills. Big Tiles has its row inside its own layout and uses {@link #load} only.
 */
final class WatchRow {
    private WatchRow() { }

    static final int CARDS = 0;
    static final String TAG = "watch-row";

    /**
     * Where the row sits on the 1920 x 1080 grid: {gravity, side margin, top/bottom margin, width, height, style,
     * heading (1/0)}, or null for a look that has the row in its own layout (Big Tiles) or none (Minimal). Pure, tested.
     */
    static int[] place(String theme) {
        switch (theme == null ? "" : theme) {
            case "glass": return new int[]{Gravity.BOTTOM | Gravity.START, 96, 335, 1150, 110, CARDS, 0};  // above the dock (two-line names)
            case "dock": return new int[]{Gravity.BOTTOM | Gravity.START, 96, 290, 1150, 160, CARDS, 1};   // above the dock
            case "appletv": return new int[]{Gravity.TOP | Gravity.START, 96, 380, 860, 150, CARDS, 1};   // title to shelf
            case "spotlight": return new int[]{Gravity.TOP | Gravity.START, 100, 430, 640, 110, CARDS, 0}; // under the title
            case "sidebar": return new int[]{Gravity.BOTTOM | Gravity.START, 600, 80, 820, 160, CARDS, 1}; // under the big picture
            // Minimal had the shows as words only; with no pictures that was of no use, so since 1.3.6 it has no row
            case "expressive": return new int[]{Gravity.TOP | Gravity.START, 96, 400, 640, 100, CARDS, 0}; // in the hero
            case "slate": return new int[]{Gravity.TOP | Gravity.START, 100, 375, 1200, 90, CARDS, 0};     // under the hero title
            default: return null;
        }
    }

    /** The row's box on the grid: {left, top, right, bottom} (pure, tested). */
    static int[] box(int[] at) {
        int left = (at[0] & Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK) == Gravity.END ? 1920 - at[1] - at[3] : at[1];
        int top = (at[0] & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM ? 1080 - at[2] - at[4] : at[2];
        return new int[]{left, top, left + at[3], top + at[4]};
    }

    /** Whether the space is kept (pure, tested): only when the list may be read; then always, empty or not. */
    static boolean reserves(boolean allowed, int[] at) { return allowed && at != null; }

    /** How many cards fit a row width (pure, tested): each card is its picture (16:9) plus a fixed text column. */
    static int fits(int width, int cardH) { return Math.max(0, (width + GAP) / (cardW(cardH) + GAP)); }

    static final int TEXT_W = 220, GAP = 24;

    static int cardW(int cardH) { return cardH * 16 / 9 + 14 + TEXT_W; }

    private static final ExecutorService BG = Executors.newSingleThreadExecutor();

    /** Reads the list off the main thread and hands it to {@code done} on the main thread (unless the screen is gone). */
    static void load(final Activity a, final java.util.Collection<String> hidden, final java.util.function.Consumer<List<WatchNext.Item>> done) {
        final java.util.Set<String> hide = new HashSet<>(hidden);
        BG.execute(() -> {
            List<WatchNext.Item> list;
            try { list = WatchNext.load(a, hide); } catch (RuntimeException e) { list = new ArrayList<>(); }
            final List<WatchNext.Item> got = list;
            if (!a.isDestroyed()) a.runOnUiThread(() -> { if (!a.isDestroyed()) done.accept(got); });
        });
    }

    /** Adds the (empty) row to the look's frame and fills it in the background. */
    static void attach(Activity a, String theme, FrameLayout box, java.util.Collection<String> hidden, Essentials ess) {
        int[] at = place(theme);
        if (!reserves(WatchNext.allowed(a), at)) return;
        Row row = new Row(a, ess);
        if (ess != null) ess.watchRow(row);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(CardLooks.p(a, at[3]), CardLooks.p(a, at[4]), at[0]);
        boolean bottom = (at[0] & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM;
        if (bottom) lp.bottomMargin = CardLooks.p(a, at[2]); else lp.topMargin = CardLooks.p(a, at[2]);
        lp.setMarginStart(CardLooks.p(a, at[1]));
        box.addView(row, lp);
        refresh(a, theme, hidden);
    }

    /** Reads the list again and refills the row in place (after watching something), keeping the row's size. */
    static void refresh(final Activity a, final String theme, java.util.Collection<String> hidden) {
        final View v = a.getWindow().getDecorView().findViewWithTag(TAG);
        if (!(v instanceof Row)) return;
        final int[] at = place(theme);
        if (at == null) return;
        final int gen = ++generation;
        load(a, hidden, list -> {
            if (gen != generation || !v.isAttachedToWindow()) return; // a newer read is on its way
            String sig = signature(list);
            Row row = (Row) v;
            if (sig.equals(row.sig)) return; // same shows
            // keep focus on the same place in the row (or the nearest card left); out to the apps if it emptied
            View focused = row.findFocus();
            int was = focused == null ? -1 : focusables(row).indexOf(focused);
            row.removeAllViews();
            row.sig = sig;
            if (!list.isEmpty()) row.addView(cards(a, theme, at, list), new FrameLayout.LayoutParams(-1, -1));
            if (focused != null) {
                List<View> now = focusables(row);
                View to = now.isEmpty() ? (row.ess != null ? row.ess.backToApps() : null) : now.get(Math.min(Math.max(was, 0), now.size() - 1));
                if (to != null) to.requestFocus();
            }
        });
    }

    private static int generation;

    private static List<View> focusables(View row) {
        ArrayList<View> l = new ArrayList<>();
        row.addFocusables(l, View.FOCUS_FORWARD);
        return l;
    }

    /**
     * The row's frame. Its focus moves go through the look's essentials rules (Up to the bar, Down back to the app it
     * came from), since the row sits beside the look's own frame, not in it. Holds the shown list's signature.
     */
    static final class Row extends FrameLayout {
        final Essentials ess;
        String sig;

        Row(Activity a, Essentials ess) {
            super(a);
            this.ess = ess;
            setTag(TAG);
            setClipChildren(false);
            setClipToPadding(false);
        }

        @Override public View focusSearch(View focused, int direction) {
            View next = super.focusSearch(focused, direction);
            return ess == null ? next : ess.route(focused, direction, next);
        }
    }

    /** Cards waiting hidden to take the place of a card whose picture fails, and cards whose picture failed. */
    static final String SPARE = "watch-spare", NO_PICTURE = "watch-no-picture";

    /** Spare cards built past the ones that fit, so a card without its picture leaves no hole. */
    static final int SPARES = 6;

    /**
     * 1.3.6: a show is only of use with its picture. Loads the card's picture; without one the card hides (a spare
     * takes its place) and the picture is tried again later, so a short network gap doesn't hide a show for good.
     */
    static void picture(final Activity a, final WatchNext.Item it, final int w, final int h, final ImageView img,
                        final View card, final View whole) {
        picture(a, it, w, h, img, card, whole, 0);
    }

    /** Tries left for a card without its picture: one every {@link Posters#RETRY_MS}, about an hour in all. */
    static final int TRIES = 12;

    private static void picture(final Activity a, final WatchNext.Item it, final int w, final int h, final ImageView img,
                                final View card, final View whole, final int tried) {
        Posters.load(a, it.pkg, it.art, w, h, img, () -> {
            hideCard(card, whole);
            if (tried + 1 < TRIES) retryLater(a, it, w, h, img, card, whole, tried + 1);
        }, () -> showCard(card, whole));
    }

    /** Tries the picture again later, only while the home screen is on show (not under an app or a video). */
    private static void retryLater(final Activity a, final WatchNext.Item it, final int w, final int h, final ImageView img,
                                   final View card, final View whole, final int tried) {
        card.postDelayed(() -> {
            if (!card.isAttachedToWindow() || a.isDestroyed()) return; // the screen was rebuilt or closed
            View row = (View) card.getParent();
            if (row == null || !row.isShown()) { retryLater(a, it, w, h, img, card, whole, tried); return; } // wait, fetch nothing
            picture(a, it, w, h, img, card, whole, tried);
        }, Posters.RETRY_MS + 1000);
    }

    /** Hides a card without its picture (not while it has focus); the first spare, if any, shows instead. */
    static void hideCard(final View card, final View whole) {
        card.post(() -> {
            if (card.hasFocus() || !(card.getParent() instanceof android.view.ViewGroup)) return;
            android.view.ViewGroup p = (android.view.ViewGroup) card.getParent();
            boolean wasShown = card.getVisibility() == View.VISIBLE;
            card.setTag(NO_PICTURE);
            card.setVisibility(View.GONE);
            if (wasShown) {
                for (int i = 0; i < p.getChildCount(); i++) {
                    View v = p.getChildAt(i);
                    if (SPARE.equals(v.getTag())) { v.setTag(null); v.setVisibility(View.VISIBLE); break; }
                }
            }
            relayout(p, whole);
        });
    }

    /** A hidden card whose picture came after all: shown again if there is room, else kept as a spare. */
    static void showCard(final View card, final View whole) {
        card.post(() -> {
            if (!NO_PICTURE.equals(card.getTag()) || !(card.getParent() instanceof android.view.ViewGroup)) return;
            android.view.ViewGroup p = (android.view.ViewGroup) card.getParent();
            int shown = 0;
            for (int i = 0; i < p.getChildCount(); i++) if (p.getChildAt(i).getVisibility() == View.VISIBLE) shown++;
            int room = p.getTag() instanceof int[] ? ((int[]) p.getTag())[0] : Integer.MAX_VALUE;
            if (shown < room) { card.setTag(null); card.setVisibility(View.VISIBLE); } else card.setTag(SPARE);
            relayout(p, whole);
        });
    }

    /** Gaps between the shown cards (the first has none); {@code whole} hides when no card is shown. */
    private static void relayout(android.view.ViewGroup p, View whole) {
        int n = p.getChildCount();
        int gap = p.getTag() instanceof int[] ? ((int[]) p.getTag())[1] : 0; // the row's own gap, kept on the row
        boolean[] shown = new boolean[n];
        for (int i = 0; i < n; i++) shown[i] = p.getChildAt(i).getVisibility() == View.VISIBLE;
        int[] m = gaps(shown, gap);
        boolean any = false;
        for (int i = 0; i < n; i++) {
            if (m[i] < 0) continue;
            any = true;
            View v = p.getChildAt(i);
            android.view.ViewGroup.MarginLayoutParams lp = (android.view.ViewGroup.MarginLayoutParams) v.getLayoutParams();
            if (lp.leftMargin != m[i] || lp.getMarginStart() != m[i]) { lp.leftMargin = m[i]; lp.setMarginStart(m[i]); v.setLayoutParams(lp); }
        }
        if (whole != null) whole.setVisibility(any ? View.VISIBLE : View.INVISIBLE);
    }

    /** The start margin of each card: 0 for the first shown, {@code gap} for the other shown, -1 for hidden (pure, tested). */
    static int[] gaps(boolean[] shown, int gap) {
        int[] m = new int[shown.length];
        boolean first = true;
        for (int i = 0; i < shown.length; i++) {
            if (!shown[i]) { m[i] = -1; continue; }
            m[i] = first ? 0 : gap;
            first = false;
        }
        return m;
    }

    /** What the row shows and opens: a new picture or a new link for the same show rebuilds it too (pure, tested). */
    static String signature(List<WatchNext.Item> list) {
        StringBuilder b = new StringBuilder("w");
        for (WatchNext.Item it : list) b.append('|').append(it.pkg).append(':').append(it.title).append(':').append(it.sub).append(':').append(Math.round(it.progress * 100))
                .append(':').append(it.art).append(':').append(it.link);
        return b.toString();
    }

    private static TextView heading(Activity a, LookStyle s) {
        TextView h = new TextView(a);
        h.setText("CONTINUE WATCHING");
        Ui.size(h, 16);
        h.setLetterSpacing(0.12f);
        h.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        h.setTextColor(0xB3FFFFFF);
        h.setIncludeFontPadding(false);
        h.setShadowLayer(CardLooks.p(a, 4), 0, CardLooks.p(a, 1), 0xCC000000);
        return h;
    }

    private static View cards(Activity a, String theme, int[] at, List<WatchNext.Item> list) {
        LookStyle s = LookStyle.of(theme);
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setClipChildren(false);
        int cardH = at[4];
        if (at[6] == 1) {
            col.addView(heading(a, s));
            cardH -= 48;
        }
        LinearLayout line = new LinearLayout(a);
        line.setOrientation(LinearLayout.HORIZONTAL);
        line.setClipChildren(false);
        LinearLayout.LayoutParams lineLp = new LinearLayout.LayoutParams(-1, CardLooks.p(a, cardH));
        if (at[6] == 1) lineLp.topMargin = CardLooks.p(a, 12);
        col.addView(line, lineLp);
        int fit = fits(at[3], cardH), n = Math.min(list.size(), fit + SPARES);
        line.setTag(new int[]{fit, CardLooks.p(a, GAP)}); // {how many cards may show at once (spares wait hidden), gap}
        for (int i = 0; i < n; i++) {
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(CardLooks.p(a, cardW(cardH)), -1);
            if (i > 0) cl.setMarginStart(CardLooks.p(a, GAP));
            View c = card(a, s, list.get(i), cardH, col);
            if (i >= fit) { c.setVisibility(View.GONE); c.setTag(SPARE); }
            line.addView(c, cl);
        }
        return col;
    }

    /** A card: the show's picture (16:9) with a progress line, and its name on up to two lines beside it. */
    private static View card(final Activity a, LookStyle s, final WatchNext.Item it, int cardH, final View whole) {
        final LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.HORIZONTAL);
        c.setGravity(Gravity.CENTER_VERTICAL);
        int r = Math.round(Math.min(s.radius, 16) * 1.5f);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(CardLooks.p(a, r));
        bg.setColor(0xB3101418);
        c.setBackground(bg);
        FrameLayout pic = new FrameLayout(a);
        GradientDrawable pbg = new GradientDrawable();
        pbg.setCornerRadius(CardLooks.p(a, r));
        pbg.setColor(0xFF1C1F26);
        pic.setBackground(pbg);
        pic.setClipToOutline(true); // not turned in 3D, so the outline clip stays smooth
        ImageView img = new ImageView(a);
        img.setScaleType(ImageView.ScaleType.CENTER_CROP);
        pic.addView(img, new FrameLayout.LayoutParams(-1, -1));
        int pw = CardLooks.p(a, cardH * 16 / 9), ph = CardLooks.p(a, cardH);
        picture(a, it, pw, ph, img, c, whole);
        if (it.progress > 0) {
            View track = new View(a);
            track.setBackgroundColor(0x66000000);
            pic.addView(track, new FrameLayout.LayoutParams(-1, CardLooks.p(a, 6), Gravity.BOTTOM));
            View done = new View(a);
            done.setBackgroundColor(s.accent);
            pic.addView(done, new FrameLayout.LayoutParams(Math.max(CardLooks.p(a, 6), Math.round(pw * it.progress)), CardLooks.p(a, 6),
                    Gravity.BOTTOM | Gravity.START));
        }
        c.addView(pic, new LinearLayout.LayoutParams(pw, ph));
        final TextView name = new TextView(a);
        name.setText(it.sub.isEmpty() ? it.title : it.title + " · " + it.sub);
        Ui.size(name, 16);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        name.setTextColor(0xE6FFFFFF);
        name.setIncludeFontPadding(false);
        Ui.twoLines(name);
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.setMarginStart(CardLooks.p(a, 14));
        nl.setMarginEnd(CardLooks.p(a, 10));
        c.addView(name, nl);
        c.setFocusable(true);
        c.setFocusableInTouchMode(true);
        c.setClickable(true);
        c.setContentDescription(name.getText());
        c.setOnClickListener(v -> Tiles.start(a, it.open));
        final GradientDrawable ring = new GradientDrawable();
        ring.setCornerRadius(CardLooks.p(a, r));
        ring.setStroke(CardLooks.p(a, 4), s.accent);
        c.setOnFocusChangeListener((v, has) -> {
            c.setForeground(has ? ring : null);
            name.setTextColor(has ? s.accent : 0xE6FFFFFF);
            v.animate().scaleX(has ? 1.04f : 1f).scaleY(has ? 1.04f : 1f).setDuration(ThemeLayout.motion() ? 160 : 0).start();
        });
        return c;
    }
}
