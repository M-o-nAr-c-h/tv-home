package com.home.tvlauncher;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * The family card over the home screen (view only): the newest note, then the to-do list, drawn in each look's own
 * style (see {@link LookStyle}) and placed where the look has room. Nothing is added when there is nothing to show,
 * the look has no room, or the card is switched off for it.
 */
final class NoteCard {
    private NoteCard() { }

    /** Changes when notes, the to-do list or the day change, so home can rebuild. */
    static String stamp(Activity a) {
        return NotesStore.file(a).lastModified() + "/" + TodoStore.file(a).lastModified() + "/" + TodoStore.today();
    }

    /** Whether the family card will show in this look (so a look can make room for it). */
    static boolean shows(Activity a, String theme) {
        return place(theme) != null && !NotesStore.off(a).contains(theme)
                && (!NotesStore.load(a).isEmpty() || !TodoStore.load(a).isEmpty());
    }

    /** Returns {@code content} with the family card over it, or {@code content} unchanged. */
    static View wrap(Activity a, String theme, View content) {
        if (place(theme) == null) return content;
        FrameLayout box = new FrameLayout(a);
        box.setTag(BOX);
        box.addView(content, new FrameLayout.LayoutParams(-1, -1));
        addCard(a, theme, box, content);
        return box;
    }

    private static final String BOX = "family-box", CARD = "family-card";

    /** Rebuilds the card in place (after a push), without rebuilding the screen, so focus stays where it is. */
    static void refresh(Activity a, String theme) {
        View v = a.getWindow().getDecorView().findViewWithTag(BOX);
        if (!(v instanceof FrameLayout)) return;
        FrameLayout box = (FrameLayout) v;
        View old = box.findViewWithTag(CARD);
        if (old != null) box.removeView(old);
        addCard(a, theme, box, box.getChildAt(0));
    }

    private static void addCard(Activity a, String theme, FrameLayout box, View content) {
        int[] at = place(theme); // gravity, width, top/bottom margin, side margin (1920 x 1080 grid)
        if (at == null || NotesStore.off(a).contains(theme)) return;
        List<NotesStore.Note> notes = NotesStore.load(a);
        List<TodoStore.Item> todo = TodoStore.load(a);
        if (notes.isEmpty() && todo.isEmpty()) return;
        int w = CardLooks.p(a, CardLooks.width(theme, !notes.isEmpty(), !todo.isEmpty()));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, -2, at[0]);
        boolean bottom = (at[0] & Gravity.VERTICAL_GRAVITY_MASK) == Gravity.BOTTOM;
        if (bottom) lp.bottomMargin = CardLooks.p(a, at[2]); else lp.topMargin = CardLooks.p(a, at[2]);
        if ((at[0] & Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK) == Gravity.START) lp.leftMargin = CardLooks.p(a, at[3]);
        else if ((at[0] & Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK) == Gravity.END) lp.rightMargin = CardLooks.p(a, at[3]);
        View card = CardLooks.build(a, theme, notes, todo, w); // the look's own design (see CardLooks)
        FrameLayout holder = new FrameLayout(a); // carries the tag, so the guard's own state tag stays on the card
        holder.setTag(CARD);
        holder.setClipChildren(false);
        holder.addView(card, new FrameLayout.LayoutParams(-1, -2));
        box.setClipChildren(false);
        box.addView(holder, lp);
        guard(content, card, theme);
    }

    private static java.lang.ref.WeakReference<View> shownPopup;

    /**
     * A short notice on the home screen when something arrives by push: top centre, in the look's style, about
     * 8 seconds, never focusable. Only the home screen calls this, so it never covers apps or video.
     */
    static void popup(Activity a, String theme, String kind, String text, String who) {
        LookStyle s = LookStyle.of(place(theme) == null ? "glass" : theme);
        android.view.ViewGroup decor = (android.view.ViewGroup) a.getWindow().getDecorView();
        LinearLayout c = new LinearLayout(a);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setPadding(dp(a, 18), dp(a, 12), dp(a, 18), dp(a, 12));
        c.setBackground(s.hang ? s.panel(a).mutate() : s.panel(a));
        if (s.hang) ((GradientDrawable) c.getBackground()).setCornerRadius(dp(a, s.radius));
        c.setElevation(dp(a, 16));
        String head = PushFeed.TODO.equals(kind) ? "ADDED TO TO-DO" : PushFeed.DONE.equals(kind) ? "TICKED OFF" : "NEW NOTE";
        if (!who.isEmpty()) head += PushFeed.TODO.equals(kind) ? " · FOR " + who.toUpperCase(java.util.Locale.ROOT) : PushFeed.NOTE.equals(kind) ? " · FROM " + who.toUpperCase(java.util.Locale.ROOT) : "";
        c.addView(label(a, s, head));
        TextView t = text(a, s, text.replace('\n', ' '), 16, s.text, Typeface.NORMAL);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(t, margins(a, 4, 0));
        c.setContentDescription(head + ": " + text);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        lp.topMargin = dp(a, 22);
        c.setMinimumWidth(dp(a, 260));
        t.setMaxWidth(dp(a, 480));
        View prev = shownPopup == null ? null : shownPopup.get();
        if (prev != null && prev.getParent() == decor) decor.removeView(prev); // a newer one replaces it
        shownPopup = new java.lang.ref.WeakReference<>(c);
        decor.addView(c, lp);
        c.announceForAccessibility(head + ": " + text);
        c.setAlpha(0f);
        c.setTranslationY(-dp(a, 16));
        c.animate().alpha(1f).translationY(0).setDuration(220).start();
        c.postDelayed(() -> c.animate().alpha(0f).translationY(-dp(a, 16)).setDuration(260)
                .withEndAction(() -> { if (c.getParent() == decor) decor.removeView(c); }).start(), 8000);
    }

    /**
     * Keeps the card out of the way: after every layout, scroll or focus change it checks whether it sits over
     * anything that matters (a focusable tile or button, text, a logo) and fades out while it does, back in once the
     * space is clear. Backgrounds (anything that fully contains the card, or big photos) don't count.
     */
    private static void guard(final View content, final View card, final String theme) {
        // many layouts and scroll steps arrive per frame while a row moves: one check waits at a time
        final boolean[] queued = {false};
        final Runnable check = () -> { queued[0] = false; checkNow(content, card, theme); };
        final Runnable soon = () -> { if (!queued[0]) { queued[0] = true; card.post(check); } };
        final android.view.ViewTreeObserver.OnGlobalLayoutListener layout = soon::run;
        final android.view.ViewTreeObserver.OnScrollChangedListener scroll = soon::run;
        final android.view.ViewTreeObserver.OnGlobalFocusChangeListener focus = (o, n) -> card.postDelayed(() -> checkNow(content, card, theme), 260);
        // on and off with the card, through the card's own window (1.3.1). The old way took the content's observer
        // before it was on screen and asked it again on the way out, when the content (child 0) had already left:
        // the removes hit an empty stand-in and the window kept the listeners, and with them the old screen.
        final Runnable on = () -> {
            android.view.ViewTreeObserver o = card.getViewTreeObserver();
            o.addOnGlobalLayoutListener(layout);
            o.addOnScrollChangedListener(scroll);
            o.addOnGlobalFocusChangeListener(focus);
        };
        card.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { on.run(); }
            @Override public void onViewDetachedFromWindow(View v) {
                android.view.ViewTreeObserver o = v.getViewTreeObserver();
                o.removeOnGlobalLayoutListener(layout);
                o.removeOnScrollChangedListener(scroll);
                o.removeOnGlobalFocusChangeListener(focus);
            }
        });
        if (card.isAttachedToWindow()) on.run(); // refresh() adds the card to a box that is already on screen
    }

    private static void checkNow(View content, View card, String theme) {
        if (!card.isAttachedToWindow() || card.getWidth() == 0) return;
        // the card's outline on screen, with its tilt (Big Tiles' sticky note) and scale taken into account
        View parent = (View) card.getParent();
        int[] at = new int[2];
        parent.getLocationOnScreen(at);
        android.graphics.RectF f = new android.graphics.RectF(0, 0, card.getWidth(), card.getHeight());
        card.getMatrix().mapRect(f);
        f.offset(at[0] + card.getLeft(), at[1] + card.getTop());
        int slack = dp((Activity) card.getContext(), 2);
        android.graphics.Rect box = new android.graphics.Rect((int) f.left + slack, (int) f.top + slack,
                (int) f.right - slack, (int) f.bottom - slack);
        View hit = covered(content, box, content.getWidth() * content.getHeight());
        boolean hide = hit != null;
        Object was = card.getTag();
        if (Boolean.valueOf(hide).equals(was)) return;
        card.setTag(hide);
        card.animate().alpha(hide ? 0f : 1f).setDuration(180).start();
        if (android.util.Log.isLoggable("TVHomeCard", android.util.Log.INFO) || hide) {
            String what = hit == null ? "" : hit.getClass().getSimpleName() + " " + describe(hit) + " (card " + box.toShortString() + ")";
            android.util.Log.i("TVHomeCard", theme + (hide ? " hidden: covers " + what : " shown: space clear"));
        }
    }

    /** The first view that matters under {@code box}, or null. */
    private static View covered(View v, android.graphics.Rect box, int screen) {
        if (v.getVisibility() != View.VISIBLE || v.getAlpha() < 0.05f || v.getWidth() == 0 || v.getHeight() == 0) return null;
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        android.graphics.Rect r = new android.graphics.Rect(at[0], at[1],
                at[0] + (int) (v.getWidth() * v.getScaleX()), at[1] + (int) (v.getHeight() * v.getScaleY()));
        if (!android.graphics.Rect.intersects(r, box)) return null;
        boolean background = r.contains(box);
        boolean group = v instanceof android.view.ViewGroup;
        // a tile or button counts as a whole; a row or scroller that only holds tiles is looked into instead
        if (v.isFocusable() && !background && !(group && holdsFocusable((android.view.ViewGroup) v))) return v;
        if (group) {
            android.view.ViewGroup g = (android.view.ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View hit = covered(g.getChildAt(i), box, screen);
                if (hit != null) return hit;
            }
            return null;
        }
        if (background) return null;
        if (v instanceof TextView) {
            TextView t = (TextView) v;
            if (t.getText().length() == 0) return null;
            return android.graphics.Rect.intersects(inked(t, r), box) ? v : null; // the words, not the whole box
        }
        // logos and banners count; big background photos (a tenth of the screen or more) don't
        if (v instanceof android.widget.ImageView)
            return ((android.widget.ImageView) v).getDrawable() != null && r.width() * r.height() < screen / 10 ? v : null;
        return null;
    }

    /** Where a TextView's words actually are, inside its box {@code r} (on screen). */
    private static android.graphics.Rect inked(TextView t, android.graphics.Rect r) {
        android.text.Layout l = t.getLayout();
        if (l == null) return r;
        float w = 0;
        for (int i = 0; i < l.getLineCount(); i++) w = Math.max(w, l.getLineWidth(i));
        int words = (int) Math.ceil(w) + t.getTotalPaddingLeft() + t.getTotalPaddingRight();
        if (words >= r.width()) return r;
        int g = Gravity.getAbsoluteGravity(t.getGravity(), t.getLayoutDirection()) & Gravity.HORIZONTAL_GRAVITY_MASK;
        int left = g == Gravity.RIGHT ? r.right - words : g == Gravity.CENTER_HORIZONTAL ? r.centerX() - words / 2 : r.left;
        int h = t.getTotalPaddingTop() + l.getHeight() + t.getTotalPaddingBottom();
        return new android.graphics.Rect(left, r.top, left + words, r.top + Math.min(r.height(), h));
    }

    private static boolean holdsFocusable(android.view.ViewGroup g) {
        for (int i = 0; i < g.getChildCount(); i++) {
            View c = g.getChildAt(i);
            if (c.isFocusable()) return true;
            if (c instanceof android.view.ViewGroup && holdsFocusable((android.view.ViewGroup) c)) return true;
        }
        return false;
    }

    private static String describe(View v) {
        CharSequence d = v.getContentDescription();
        if (d == null && v instanceof TextView) d = ((TextView) v).getText();
        return d == null ? "" : "'" + d.toString().replace('\n', ' ') + "'";
    }

    /** Where the card sits in each look (see {@link CardLooks#place}), or null for no card. */
    static int[] place(String theme) { return CardLooks.place(theme); }

    private static TextView label(Activity a, LookStyle s, String words) {
        TextView t = text(a, s, words, 16, s.label, Typeface.BOLD);
        t.setTypeface(s.labelFace());
        t.setLetterSpacing(s.labelSpacing);
        if (s.labelChip) {
            t.setBackground(s.chip(a));
            t.setPadding(dp(a, 9), dp(a, 3), dp(a, 9), dp(a, 3));
            t.setShadowLayer(0, 0, 0, 0);
        }
        return t;
    }

    private static LinearLayout.LayoutParams margins(Activity a, float top, float bottom) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(a, top);
        lp.bottomMargin = dp(a, bottom);
        return lp;
    }

    private static TextView text(Activity a, LookStyle s, String words, float sp, int color, int style) {
        TextView t = new TextView(a);
        t.setText(words);
        Ui.size(t, sp);
        t.setTextColor(color);
        t.setTypeface(s.face(style));
        // a soft shadow helps on photos; paper and solid panels don't need it
        if (!s.id.equals("big")) t.setShadowLayer(dp(a, 3), 0, dp(a, 1), 0x66000000);
        return t;
    }

    private static int dp(Activity a, float v) { return Tiles.dp(a, v); }
}
