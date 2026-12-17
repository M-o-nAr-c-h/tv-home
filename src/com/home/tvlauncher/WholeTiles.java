package com.home.tvlauncher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Rect;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

/**
 * App rows that only ever show whole tiles. When a row holds more tiles than fit, it works out how many whole
 * tiles fit, spreads them evenly over the width, moves along by whole tiles as the focus moves, and hides
 * anything outside that window, so no tile is ever cut in half at the edge of the row.
 * Rows that fit as they are stay exactly as they were.
 */
final class WholeTiles {

    private WholeTiles() { }

    /**
     * Moves a listener from one view to another: off the old one, and onto the new one exactly once (taken off
     * first, so a view that comes back doesn't get it twice). Plain Java, tested.
     */
    static <T> void moveListener(T from, T to, java.util.function.Consumer<T> off, java.util.function.Consumer<T> on) {
        if (from != null && from != to) off.accept(from);
        if (to != null) { off.accept(to); on.accept(to); }
    }

    /** A scroller that pages by whole tiles (the layouts' own scroll helpers step aside for it). */
    interface Paged { boolean paging(); }

    static boolean pages(View scroller) {
        return scroller instanceof Paged && ((Paged) scroller).paging();
    }

    /** A horizontal row: the drop-in replacement for HorizontalScrollView. */
    static final class Row extends HorizontalScrollView implements Paged {
        private final Core core = new Core(this, false);

        Row(Context c) {
            super(c);
            setHorizontalScrollBarEnabled(false);
            setHorizontalFadingEdgeEnabled(false);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            core.fit();
        }

        @Override protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
            return core.paging ? 0 : super.computeScrollDeltaToGetChildRectOnScreen(rect);
        }

        @Override public void requestChildFocus(View child, View focused) {
            super.requestChildFocus(child, focused);
            core.show(focused);
        }

        @Override protected void dispatchDraw(Canvas c) {
            if (!core.paging) { super.dispatchDraw(c); return; }
            int s = c.save();
            core.clip(c);
            super.dispatchDraw(c);
            c.restoreToCount(s);
        }

        @Override public boolean arrowScroll(int direction) {
            // Android's own version scrolls past the end padding when there is nowhere further to go
            return core.paging ? core.arrow(direction) : super.arrowScroll(direction);
        }

        @Override public boolean paging() { return core.paging; }
    }

    /** A vertical list (Sidebar): the drop-in replacement for ScrollView. */
    static final class Column extends ScrollView implements Paged {
        private final Core core = new Core(this, true);

        Column(Context c) {
            super(c);
            setVerticalScrollBarEnabled(false);
            setVerticalFadingEdgeEnabled(false);
        }

        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            core.fit();
        }

        @Override protected int computeScrollDeltaToGetChildRectOnScreen(Rect rect) {
            return core.paging ? 0 : super.computeScrollDeltaToGetChildRectOnScreen(rect);
        }

        @Override public void requestChildFocus(View child, View focused) {
            super.requestChildFocus(child, focused);
            core.show(focused);
        }

        @Override protected void dispatchDraw(Canvas c) {
            if (!core.paging) { super.dispatchDraw(c); return; }
            int s = c.save();
            core.clip(c);
            super.dispatchDraw(c);
            c.restoreToCount(s);
        }

        @Override public boolean arrowScroll(int direction) {
            // Android's own version scrolls past the end padding when there is nowhere further to go
            return core.paging ? core.arrow(direction) : super.arrowScroll(direction);
        }

        @Override public boolean paging() { return core.paging; }
    }

    /** The shared maths, for either direction. */
    private static final class Core {
        private static final int FAR = 100000;
        final FrameLayout v;
        final boolean vert;
        boolean paging;
        private int fitCount = -1, fitSize = -1, fitSpan = -1;

        Core(FrameLayout v, boolean vert) { this.v = v; this.vert = vert; }

        private ViewGroup row() {
            return v.getChildCount() > 0 && v.getChildAt(0) instanceof ViewGroup ? (ViewGroup) v.getChildAt(0) : null;
        }

        private int lo(View c) { return vert ? c.getTop() : c.getLeft(); }
        private int hi(View c) { return vert ? c.getBottom() : c.getRight(); }
        private int len(View c) { return vert ? c.getHeight() : c.getWidth(); }
        private int size() { return vert ? v.getHeight() : v.getWidth(); }
        private int scroll() { return vert ? v.getScrollY() : v.getScrollX(); }

        /** Where whole tiles may sit, in the scroller's own coordinates (before scrolling). */
        private int start(ViewGroup r) {
            return vert ? v.getPaddingTop() + r.getPaddingTop() : v.getPaddingLeft() + r.getPaddingLeft();
        }

        private int end(ViewGroup r) {
            return size() - (vert ? v.getPaddingBottom() + r.getPaddingBottom() : v.getPaddingRight() + r.getPaddingRight());
        }

        /**
         * The tiles, in order, with their start and end inside the row. A plain group (no background, not
         * focusable, laid out the same way) is opened up, so a settings list of sections still moves by whole items.
         */
        private java.util.List<Object[]> units(ViewGroup r) {
            // worked out once per layout (clip() runs on every frame while a row scrolls); any change inside
            // the row lays it out again, which empties this
            if (r == unitsRow && unitsCache != null) return unitsCache;
            if (r != unitsRow) {
                // one listener, moved to the new row (a replaced row keeps none, a returning row gets one)
                moveListener(unitsRow, r, x -> x.removeOnLayoutChangeListener(rowLaidOut), x -> x.addOnLayoutChangeListener(rowLaidOut));
                unitsRow = r;
            }
            java.util.List<Object[]> out = new java.util.ArrayList<>();
            add(r, 0, out, true);
            unitsCache = out;
            return out;
        }

        private ViewGroup unitsRow;
        private java.util.List<Object[]> unitsCache;
        private final View.OnLayoutChangeListener rowLaidOut =
                (view, l, t, rt, b, ol, ot, orr, ob) -> { if (view == unitsRow) unitsCache = null; };

        private boolean opened;

        private void add(ViewGroup g, int base, java.util.List<Object[]> out, boolean top) {
            if (top) opened = false;
            for (int i = 0; i < g.getChildCount(); i++) {
                View c = g.getChildAt(i);
                if (c.getVisibility() == View.GONE || len(c) == 0) continue;
                if (c instanceof android.widget.LinearLayout && !c.isFocusable() && c.getBackground() == null
                        && ((android.widget.LinearLayout) c).getOrientation() == (vert ? android.widget.LinearLayout.VERTICAL : android.widget.LinearLayout.HORIZONTAL)
                        && ((ViewGroup) c).getChildCount() > 0) {
                    opened = true;
                    add((ViewGroup) c, base + lo(c), out, false);
                } else {
                    out.add(new Object[]{c, base + lo(c), base + hi(c)});
                }
            }
        }

        private static int at(Object[] u, int k) { return (Integer) u[k]; }

        /** The smallest gap between neighbouring tiles as laid out now (0 with fewer than two). */
        private int gap(java.util.List<Object[]> u) {
            int g = Integer.MAX_VALUE;
            for (int i = 1; i < u.size(); i++) g = Math.min(g, Math.max(0, at(u.get(i), 1) - at(u.get(i - 1), 2)));
            return g == Integer.MAX_VALUE ? 0 : g;
        }

        void fit() {
            final ViewGroup r = row();
            if (r == null) return;
            int size = size();
            java.util.List<Object[]> u = units(r);
            int n = u.size(), span = n == 0 ? 0 : at(u.get(n - 1), 2) - at(u.get(0), 1);
            if (n == fitCount && size == fitSize && span == fitSpan) return;
            fitCount = n;
            fitSize = size;
            fitSpan = span;
            if (n == 0 || size == 0) { paging = false; return; }
            int avail = end(r) - start(r);
            paging = at(u.get(n - 1), 2) - at(u.get(0), 1) > avail + 1;
            if (!paging || opened || n < 2) return;
            // spread the tiles so a whole number of them fills the row exactly (only when they're all one size)
            final int w = at(u.get(0), 2) - at(u.get(0), 1), g = at(u.get(1), 1) - at(u.get(0), 2);
            for (Object[] t : u) if (at(t, 2) - at(t, 1) != w) return;
            int k = Math.max(1, (avail + g) / (w + g));
            if (k < 2) return;
            final int d = (avail - k * w) / (k - 1) - g;
            if (d == 0) return;
            final java.util.List<Object[]> fixed = u;
            v.post(() -> {
                for (int i = 1; i < fixed.size(); i++) {
                    View c = (View) fixed.get(i)[0];
                    if (!(c.getLayoutParams() instanceof ViewGroup.MarginLayoutParams)) continue;
                    ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) c.getLayoutParams();
                    if (vert) lp.topMargin += d; else lp.leftMargin += d;
                    c.setLayoutParams(lp);
                }
            });
        }

        /** Brings the focused tile into the window, moving by whole tiles. */
        void show(View focused) {
            if (!paging) return;
            ViewGroup r = row();
            if (r == null) return;
            java.util.List<Object[]> u = units(r);
            Object[] hit = null;
            for (View c = focused; c != null && hit == null; ) {
                for (Object[] t : u) if (t[0] == c) { hit = t; break; }
                ViewParent p = c.getParent();
                c = p instanceof View && p != v ? (View) p : null;
            }
            if (hit == null) return;
            int off = vert ? r.getTop() : r.getLeft(); // the row inside the scroller
            int s = scroll(), st = start(r), en = end(r);
            int cl = off + at(hit, 1), ch = off + at(hit, 2);
            int target = s;
            if (cl < s + st - 1) target = cl - st;
            else if (ch > s + en + 1) {
                int need = ch - (en - st); // the window must start at or after this, at the start of a tile
                for (Object[] t : u) {
                    int tl = off + at(t, 1);
                    if (tl >= need - 1) { target = tl - st; break; }
                }
            }
            int content = (vert ? r.getHeight() + v.getPaddingTop() + v.getPaddingBottom()
                    : r.getWidth() + v.getPaddingLeft() + v.getPaddingRight());
            target = Math.max(0, Math.min(target, Math.max(0, content - size())));
            if (target == s) return;
            if (vert) ((ScrollView) v).smoothScrollTo(0, target);
            else ((HorizontalScrollView) v).smoothScrollTo(target, 0);
        }

        /** Moves the focus to the next tile only, never scrolling past the end. */
        boolean arrow(int direction) {
            View cur = v.findFocus();
            if (cur == v) cur = null;
            View next = android.view.FocusFinder.getInstance().findNextFocus(v, cur, direction);
            // at either end of a row: stay put (tiles scrolled out of view are still there, and the focus must never jump
            // to one of those in another row); at either end of a list the focus may leave it, as with a plain ScrollView
            if (next == null || next == cur) return !vert;
            return next.requestFocus(direction);
        }

        /** Hides whatever lies outside the window; a highlighted tile may still grow into the gap. */
        void clip(Canvas c) {
            ViewGroup r = row();
            if (r == null) return;
            java.util.List<Object[]> u = units(r);
            int m = Math.max(0, gap(u) - 1), s = scroll(), off = vert ? r.getTop() : r.getLeft();
            int ws = s + start(r), we = s + end(r);
            // from the first to the last tile that is wholly inside the window (tiles may differ in size)
            int a = Integer.MAX_VALUE, b = Integer.MIN_VALUE;
            for (Object[] t : u) {
                int tl = off + at(t, 1), th = off + at(t, 2);
                if (tl >= ws - 1 && th <= we + 1) { a = Math.min(a, tl); b = Math.max(b, th); }
            }
            if (a > b) { a = ws; b = ws; } // nothing whole in view: show nothing rather than a part
            a -= m;
            b += m;
            if (vert) c.clipRect(-FAR, a, FAR, b);
            else c.clipRect(a, -FAR, b, FAR);
        }
    }
}
