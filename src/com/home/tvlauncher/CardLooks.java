package com.home.tvlauncher;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The family card's design in each look: the newest note and the to-do list, drawn in that look's own language.
 * Top Shelf two solid platters, Glass one frosted window, Expressive+ a segmented chip bar, Big Tiles paper notes,
 * Dock a spec sheet, Sidebar a family panel with faces, Cinema a film caption, Minimal two thin lines, Slate a pull
 * quote and a numbered list. Sizes are on a 1920 x 1080 grid, scaled to the screen. {@link NoteCard} places the card
 * and keeps it out of the way.
 */
final class CardLooks {
    private CardLooks() { }

    private static final int W = 0xFFFFFFFF;

    /** Where the card sits: {gravity, width, vertical margin, side margin} on the 1920 x 1080 grid, or null. */
    static int[] place(String theme) {
        int[] at = place0(theme);
        if (at != null) at[1] = smaller(at[1]);
        return at;
    }

    /** 1.3.0: the card is about a quarter smaller than before (width, height budget and padding). */
    static final float SMALLER = 0.75f;
    static int smaller(int gridPx) { return Math.round(gridPx * SMALLER); }

    private static int[] place0(String theme) {
        switch (theme) {
            case "glass": return new int[]{Gravity.TOP | Gravity.END, 600, 208, 120};
            case "appletv": return new int[]{Gravity.TOP | Gravity.END, 1120, 168, 96};
            case "dock": return new int[]{Gravity.TOP | Gravity.END, 600, 208, 96};
            case "big": return new int[]{Gravity.BOTTOM | Gravity.END, 1120, 80, 120}; // beside Consoles, under the apps
            case "expressive": return new int[]{Gravity.TOP | Gravity.START, 1000, 52, 96}; // the band left of the bar
            case "slate": return new int[]{Gravity.TOP | Gravity.START, 880, 152, 460}; // in the hero, title to artwork
            case "sidebar": return new int[]{Gravity.BOTTOM | Gravity.END, 520, 72, 80};
            case "spotlight": return new int[]{Gravity.BOTTOM | Gravity.START, 640, 210, 100}; // above the letterbox
            case "minimal": return new int[]{Gravity.TOP | Gravity.CENTER_HORIZONTAL, 1400, 680, 0}; // under the date
            default: return null;
        }
    }

    /** The card's width when only one of note / to-do is there (two-part designs shrink to one part). */
    static int width(String theme, boolean note, boolean todo) {
        int w = place(theme)[1];
        if (note && todo) return w;
        switch (theme) {
            case "appletv": case "big": return smaller(600);
            case "slate": return smaller(460);
            default: return w;
        }
    }

    /** The tallest the card may be (grid px): the free space on each home, so it never reaches the apps or the bar. */
    static int budget(String theme) {
        return Math.max(80, smaller(budget0(theme)));
    }

    private static int budget0(String theme) {
        switch (theme) {
            case "glass": case "dock": return 560;
            case "appletv": return 380;
            case "big": return 300;
            case "slate": return 250; // ends above the Continue watching row under the hero title
            case "sidebar": return 600;
            case "expressive": return 80;
            case "spotlight": return 420;
            default: return 220;
        }
    }

    /** Builds the largest card that fits: fewer to-do rows, then fewer note lines, until it's within the budget. */
    static View build(Activity a, String theme, List<NotesStore.Note> notes, List<TodoStore.Item> todo, int widthPx) {
        int max = p(a, budget(theme));
        int rows = theme.equals("big") || theme.equals("appletv") || theme.equals("slate") || theme.equals("sidebar") ? 3 : 4;
        if (notes.isEmpty()) rows += 2;
        int lines = 3;
        while (true) {
            View c = make(a, theme, notes, todo, rows, lines);
            // measured the way the screen lays it out (at most the screen's height), so a stretching part shows here
            c.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(a.getResources().getDisplayMetrics().heightPixels, View.MeasureSpec.AT_MOST));
            if (c.getMeasuredHeight() <= max) return c;
            if (rows > 1) rows--;
            else if (lines > 1) lines--;
            else if (rows > 0) rows--;
            else return c; // smallest it gets; the guard still keeps it out of the way
        }
    }

    private static View make(Activity a, String theme, List<NotesStore.Note> notes, List<TodoStore.Item> todo, int rows, int lines) {
        Data d = new Data(notes, todo);
        View v;
        switch (theme) {
            case "appletv": v = topShelf(a, d, rows, lines); break;
            case "expressive": v = expressive(a, d); break;
            case "big": v = bigTiles(a, d, rows, lines); break;
            case "dock": v = dock(a, d, rows, lines); break;
            case "sidebar": v = sidebar(a, d, rows, lines); break;
            case "spotlight": v = cinema(a, d, lines); break;
            case "minimal": v = minimal(a, d); break;
            case "slate": v = slate(a, d, rows, lines); break;
            default: v = glass(a, d, rows, lines); break;
        }
        v.setFocusable(false);
        v.setContentDescription(d.said());
        return v;
    }

    /** What the card shows, worked out once. */
    private static final class Data {
        final NotesStore.Note note, prev;
        final int notes, left;
        final List<TodoStore.Item> items; // still to do first, then today's ticked ones
        final boolean hasTodo;

        Data(List<NotesStore.Note> n, List<TodoStore.Item> t) {
            note = n.isEmpty() ? null : n.get(0);
            prev = n.size() > 1 ? n.get(1) : null;
            notes = n.size();
            hasTodo = !t.isEmpty();
            left = TodoStore.left(t);
            items = new ArrayList<>();
            for (TodoStore.Item i : t) if (!i.done()) items.add(i);
            for (TodoStore.Item i : t) if (i.done()) items.add(i);
        }

        String noteLabel() { return notes > 1 ? "Note · " + notes : "Note"; }
        String todoCount() { return left == 0 ? "All done" : left + " left"; }
        String ago() { return NotesStore.ago(note.at); }
        String by() { return note.from.isEmpty() ? ago() : note.from + " · " + ago(); }
        /** The next thing to do, or "All done". */
        String next() { return left == 0 || items.isEmpty() ? "All done" : items.get(0).text; }
        int more(int shown) { return Math.max(0, items.size() - shown); }

        String said() {
            StringBuilder s = new StringBuilder();
            if (note != null) s.append("Note: ").append(note.text).append(note.from.isEmpty() ? "" : ", from " + note.from).append(". ");
            if (hasTodo) {
                s.append("To-do, ").append(left).append(" left");
                for (TodoStore.Item it : items) s.append(", ").append(it.done() ? "done: " : "").append(it.text);
            }
            return s.toString();
        }
    }

    // ---------------------------------------------------------------- shared pieces

    /** Padding inside the card: a quarter less than before (1.3.0). */
    static int pad(Activity a, float v) { return p(a, v * SMALLER); }

    static int p(Activity a, float v) {
        android.util.DisplayMetrics m = a.getResources().getDisplayMetrics();
        return Math.round(v * Math.min(m.widthPixels / 1920f, m.heightPixels / 1080f));
    }

    private static TextView t(Activity a, CharSequence s, float size, String font, int style, int color) {
        TextView v = new TextView(a);
        v.setText(s);
        Ui.sizePx(v, p(a, size));
        v.setTypeface(Typeface.create(font, style));
        v.setTextColor(color);
        v.setIncludeFontPadding(false);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        return v;
    }

    /** Body text over several lines, cut with "…" after {@code lines}. */
    private static TextView body(Activity a, CharSequence s, float size, String font, int style, int color, int lines) {
        TextView v = t(a, s, size, font, style, color);
        v.setSingleLine(false);
        v.setMaxLines(Math.max(1, lines));
        v.setLineSpacing(0, 1.12f);
        return v;
    }

    private static TextView caps(Activity a, String s, float size, String font, int style, int color, float spacing) {
        TextView v = t(a, s.toUpperCase(Locale.ROOT), size, font, style, color);
        v.setLetterSpacing(spacing);
        return v;
    }

    private static void shadow(Activity a, TextView v) { v.setShadowLayer(p(a, 10), 0, p(a, 2), 0x99000000); }

    private static GradientDrawable fill(int color, float r) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(r);
        return g;
    }

    private static LinearLayout box(Activity a, int orientation) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(orientation);
        return l;
    }

    private static LinearLayout.LayoutParams lp(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    private static LinearLayout.LayoutParams top(Activity a, float m) {
        LinearLayout.LayoutParams l = lp(-1, -2);
        l.topMargin = p(a, m);
        return l;
    }

    private static LinearLayout.LayoutParams rowLp(Activity a, float topMargin, float height) {
        LinearLayout.LayoutParams l = lp(-1, p(a, height));
        l.topMargin = p(a, topMargin);
        return l;
    }

    private static View line(Activity a, int color, float thick) {
        View v = new View(a);
        v.setBackgroundColor(color);
        v.setLayoutParams(lp(-1, Math.max(1, p(a, thick))));
        return v;
    }

    /** "● Sam": a person's name with their colour dot. */
    private static TextView who(Activity a, String name, float size, String font, int color) {
        TextView v = t(a, name, size, font, Typeface.NORMAL, color);
        GradientDrawable dot = new GradientDrawable();
        dot.setShape(GradientDrawable.OVAL);
        dot.setColor(LookStyle.personColour(name));
        int d = p(a, size * .55f);
        dot.setSize(d, d);
        v.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null);
        v.setCompoundDrawablePadding(p(a, size * .4f));
        v.setMaxWidth(p(a, 200));
        return v;
    }

    /** A round face with the person's first letter. */
    private static TextView face(Activity a, String name, float size, int ink) {
        String letter = name.isEmpty() ? "?" : name.substring(0, name.offsetByCodePoints(0, 1)).toUpperCase(Locale.ROOT);
        TextView v = t(a, letter, size * .42f, "sans-serif-medium", Typeface.BOLD, ink);
        v.setGravity(Gravity.CENTER);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(LookStyle.personColour(name));
        v.setBackground(g);
        v.setLayoutParams(lp(p(a, size), p(a, size)));
        return v;
    }

    /** A tick box: round or square, an outline, filled when done. */
    private static View tick(Activity a, boolean done, int color, float size, float stroke, float radius, int fillOpen) {
        View v = new View(a);
        GradientDrawable g = new GradientDrawable();
        if (radius < 0) g.setShape(GradientDrawable.OVAL); else g.setCornerRadius(p(a, radius));
        g.setColor(done ? color : fillOpen);
        g.setStroke(Math.max(1, p(a, stroke)), color);
        v.setBackground(g);
        v.setLayoutParams(lp(p(a, size), p(a, size)));
        return v;
    }

    /** One to-do row: [tick] [words, ticked ones struck through] [trailing]. */
    private static LinearLayout row(Activity a, TodoStore.Item it, View tick, TextView words, View trailing, float height, float gap) {
        LinearLayout r = box(a, LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.addView(tick);
        if (it.done()) words.setPaintFlags(words.getPaintFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.leftMargin = p(a, gap);
        r.addView(words, wl);
        if (trailing != null) {
            LinearLayout.LayoutParams tl = trailing.getLayoutParams() instanceof LinearLayout.LayoutParams
                    ? (LinearLayout.LayoutParams) trailing.getLayoutParams() : lp(-2, -2);
            tl.leftMargin = p(a, 14);
            r.addView(trailing, tl);
        }
        if (it.done()) r.setAlpha(.6f);
        r.setLayoutParams(lp(-1, p(a, height)));
        return r;
    }

    private static CharSequence two(String a, int ca, String b, int cb) {
        SpannableStringBuilder s = new SpannableStringBuilder(a);
        s.setSpan(new ForegroundColorSpan(ca), 0, a.length(), 0);
        int at = s.length();
        s.append(b);
        s.setSpan(new ForegroundColorSpan(cb), at, s.length(), 0);
        return s;
    }

    // ---------------------------------------------------------------- Top Shelf: two solid platters on the shelf band

    private static View topShelf(Activity a, Data d, int rows, int lines) {
        LinearLayout c = box(a, LinearLayout.HORIZONTAL);
        boolean both = d.note != null && d.hasTodo;
        if (d.note != null) {
            LinearLayout pl = platter(a);
            pl.addView(t(a, two(d.noteLabel().toUpperCase(Locale.ROOT), W, "", W), 32, "sans-serif-medium", Typeface.NORMAL, W));
            ((TextView) pl.getChildAt(0)).setLetterSpacing(.12f);
            pl.addView(body(a, d.note.text, 34, "sans-serif-medium", Typeface.NORMAL, W, lines), top(a, 22));
            LinearLayout by = box(a, LinearLayout.HORIZONTAL);
            if (!d.note.from.isEmpty()) {
                TextView w = who(a, d.note.from, 32, "sans-serif", 0x8CFFFFFF);
                LinearLayout.LayoutParams wl = lp(-2, -2);
                wl.rightMargin = p(a, 14);
                by.addView(w, wl);
            }
            by.addView(t(a, d.ago(), 32, "sans-serif", Typeface.NORMAL, 0x8CFFFFFF));
            pl.addView(by, top(a, 18));
            if (d.prev != null && lines >= 3) {
                View hr = line(a, 0x14FFFFFF, 1);
                ((LinearLayout.LayoutParams) hr.getLayoutParams()).topMargin = p(a, 26);
                pl.addView(hr);
                pl.addView(t(a, d.prev.text, 32, "sans-serif", Typeface.NORMAL, 0xBFFFFFFF), top(a, 18));
                pl.addView(t(a, (d.prev.from.isEmpty() ? "" : d.prev.from + " · ") + NotesStore.ago(d.prev.at), 32, "sans-serif", Typeface.NORMAL, 0x80FFFFFF), top(a, 6));
            }
            c.addView(pl, both ? lp(p(a, 420), -1) : new LinearLayout.LayoutParams(0, -1, 1f));
        }
        if (d.hasTodo) {
            LinearLayout pl = platter(a);
            pl.addView(t(a, two("TO-DO", W, " · " + d.todoCount().toUpperCase(Locale.ROOT), 0x80FFFFFF), 32, "sans-serif-medium", Typeface.NORMAL, W));
            ((TextView) pl.getChildAt(0)).setLetterSpacing(.12f);
            int n = Math.min(rows, d.items.size());
            for (int i = 0; i < n; i++) {
                TodoStore.Item it = d.items.get(i);
                LinearLayout r = row(a, it, tick(a, it.done(), 0xB3FFFFFF, 26, 2, -1, 0),
                        t(a, it.text, 32, "sans-serif", Typeface.NORMAL, W),
                        it.who.isEmpty() ? null : who(a, it.who, 32, "sans-serif", 0x99FFFFFF), 62, 18);
                pl.addView(r, rowLp(a, i == 0 ? 10 : 0, 62));
                if (i < n - 1) pl.addView(line(a, 0x14FFFFFF, 1));
            }
            if (d.more(n) > 0) pl.addView(t(a, "+ " + d.more(n) + " more", 32, "sans-serif", Typeface.NORMAL, 0x80FFFFFF), top(a, 14));
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(0, -1, 1f);
            if (d.note != null) tl.leftMargin = p(a, 24);
            c.addView(pl, tl);
        }
        return c;
    }

    private static LinearLayout platter(Activity a) {
        LinearLayout pl = box(a, LinearLayout.VERTICAL);
        pl.setPadding(pad(a, 34), pad(a, 30), pad(a, 34), pad(a, 28));
        pl.setBackground(fill(0xFF1E1F24, p(a, 32)));
        pl.setElevation(p(a, 12));
        return pl;
    }

    // ---------------------------------------------------------------- Glass: one floating frosted window

    private static View glass(Activity a, Data d, int rows, int lines) {
        int neon = Tiles.accent("glass");
        LinearLayout c = box(a, LinearLayout.VERTICAL);
        c.setPadding(pad(a, 36), pad(a, 34), pad(a, 36), pad(a, 30));
        GradientDrawable base = fill(0xB8141A22, p(a, 44)); // no blur on most TVs: a darker frosted base keeps it readable
        base.setStroke(Math.max(1, p(a, 1.5f)), 0x4DFFFFFF);
        GradientDrawable sheen = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0x33FFFFFF, 0x0DFFFFFF, 0x00FFFFFF});
        sheen.setCornerRadius(p(a, 44));
        c.setBackground(new LayerDrawable(new Drawable[]{base, sheen}));
        c.setElevation(p(a, 16));
        if (d.note != null) {
            c.addView(caps(a, d.noteLabel(), 32, "sans-serif", Typeface.NORMAL, 0xB3FFFFFF, .2f));
            c.addView(body(a, d.note.text, 36, "sans-serif-light", Typeface.NORMAL, W, lines), top(a, 14));
            c.addView(t(a, d.by(), 32, "sans-serif", Typeface.NORMAL, 0xA6FFFFFF), top(a, 10));
        }
        if (d.hasTodo) {
            if (d.note != null) {
                View hr = line(a, 0x2EFFFFFF, 1);
                LinearLayout.LayoutParams hl = lp(-1, Math.max(1, p(a, 1)));
                hl.topMargin = p(a, 26); hl.bottomMargin = p(a, 20);
                c.addView(hr, hl);
            }
            c.addView(t(a, two("TO-DO · ", 0xB3FFFFFF, d.todoCount().toUpperCase(Locale.ROOT), neon), 32, "sans-serif", Typeface.NORMAL, W));
            ((TextView) c.getChildAt(c.getChildCount() - 1)).setLetterSpacing(.2f);
            int n = Math.min(rows, d.items.size());
            for (int i = 0; i < n; i++) {
                TodoStore.Item it = d.items.get(i);
                LinearLayout r = row(a, it, tick(a, it.done(), (neon & 0x00FFFFFF) | 0xCC000000, 30, 1.5f, -1, 0x14FFFFFF),
                        t(a, it.text, 32, "sans-serif", Typeface.NORMAL, W),
                        it.who.isEmpty() ? null : who(a, it.who, 32, "sans-serif", 0xA6FFFFFF), 56, 16);
                c.addView(r, rowLp(a, i == 0 ? 12 : 0, 56));
            }
            if (d.more(n) > 0) c.addView(t(a, "+ " + d.more(n) + " more", 32, "sans-serif", Typeface.NORMAL, 0x8CFFFFFF), top(a, 8));
        }
        return c;
    }

    // ---------------------------------------------------------------- Expressive+: a segmented chip bar

    private static View expressive(Activity a, Data d) {
        LinearLayout c = box(a, LinearLayout.HORIZONTAL);
        boolean both = d.note != null && d.hasTodo;
        if (d.note != null) {
            String face = d.note.from;
            c.addView(segment(a, d.noteLabel().toUpperCase(Locale.ROOT), true, d.note.text.replace('\n', ' '), face, true, !both),
                    new LinearLayout.LayoutParams(0, -1, 1f));
        }
        if (d.hasTodo) {
            String face = d.left == 0 || d.items.isEmpty() ? "" : d.items.get(0).who;
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -1, 1f);
            if (both) l.leftMargin = p(a, 6);
            c.addView(segment(a, d.left == 0 ? "TO-DO" : d.left + " TO DO", false, d.next(), face, !both, true), l);
        }
        c.setLayoutParams(new FrameLayout.LayoutParams(-1, p(a, 80)));
        return c;
    }

    private static View segment(Activity a, String chipText, boolean primary, String words, String face, boolean roundStart, boolean roundEnd) {
        LinearLayout s = box(a, LinearLayout.HORIZONTAL);
        s.setGravity(Gravity.CENTER_VERTICAL);
        s.setPadding(pad(a, 12), 0, pad(a, 18), 0);
        float big = p(a, 40), lil = p(a, 12), st = roundStart ? big : lil, en = roundEnd ? big : lil;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF2E2745);
        bg.setCornerRadii(new float[]{st, st, en, en, en, en, st, st});
        s.setBackground(bg);
        TextView chip = caps(a, chipText, 32, "sans-serif-medium", Typeface.BOLD, primary ? 0xFF1A1230 : 0xFFE8DDFF, .04f);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(pad(a, 22), 0, pad(a, 22), 0);
        chip.setBackground(fill(primary ? Tiles.accent("expressive") : 0xFF4A3F70, p(a, 28)));
        s.addView(chip, lp(-2, p(a, 56)));
        TextView w = t(a, words, 32, "sans-serif", Typeface.NORMAL, 0xFFF3EDFF);
        LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, -2, 1f);
        wl.leftMargin = p(a, 16);
        s.addView(w, wl);
        if (!face.isEmpty()) {
            TextView f = face(a, face, 44, 0xFF1A1230);
            ((LinearLayout.LayoutParams) f.getLayoutParams()).leftMargin = p(a, 12);
            s.addView(f);
        }
        return s;
    }

    // ---------------------------------------------------------------- Big Tiles: paper notes beside Consoles

    private static final int INK = 0xF2302A12;

    private static View bigTiles(Activity a, Data d, int rows, int lines) {
        LinearLayout c = box(a, LinearLayout.HORIZONTAL);
        c.setClipChildren(false);
        c.setPadding(0, pad(a, 14), 0, pad(a, 6)); // room for the tape and the tilt
        boolean both = d.note != null && d.hasTodo;
        if (d.note != null) {
            LinearLayout in = box(a, LinearLayout.VERTICAL);
            in.addView(caps(a, d.noteLabel(), 32, "sans-serif-medium", Typeface.BOLD, 0xFF6B5A12, .14f));
            in.addView(body(a, d.note.text, 34, "casual", Typeface.NORMAL, INK, lines), top(a, 12));
            if (lines > 1) in.addView(t(a, "— " + (d.note.from.isEmpty() ? "" : d.note.from + ", ") + d.ago(), 32, "casual", Typeface.NORMAL, 0xB3302A12), top(a, 14));
            c.addView(paper(a, in, 0xFFFFEFA8, -1.5f), both ? lp(p(a, 420), -2) : new LinearLayout.LayoutParams(0, -2, 1f));
        }
        if (d.hasTodo) {
            LinearLayout in = box(a, LinearLayout.VERTICAL);
            in.addView(caps(a, "To-do · " + d.todoCount(), 32, "sans-serif-medium", Typeface.BOLD, 0xFF4A6B12, .14f));
            int n = Math.min(rows, d.items.size());
            for (int i = 0; i < n; i++) {
                TodoStore.Item it = d.items.get(i);
                LinearLayout r = row(a, it, tick(a, it.done(), 0xFF302A12, 26, 2.5f, 4, 0),
                        t(a, it.text, 32, "casual", Typeface.NORMAL, INK),
                        it.who.isEmpty() ? null : who(a, it.who, 32, "casual", 0xBF302A12), 53, 14);
                LinearLayout cell = box(a, LinearLayout.VERTICAL); // a ruled line under each row, like a notepad
                cell.addView(r);
                cell.addView(line(a, 0xFFCFE3F0, 2));
                in.addView(cell, i == 0 ? top(a, 8) : lp(-1, -2));
            }
            if (d.more(n) > 0) in.addView(t(a, "+ " + d.more(n) + " more", 32, "sans-serif-medium", Typeface.NORMAL, 0xFF4A6B12), top(a, 8));
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, -2, 1f);
            if (d.note != null) l.leftMargin = p(a, 40);
            c.addView(paper(a, in, 0xFFFBF8EE, 1f), l);
        }
        return c;
    }

    /** A sheet of paper with a strip of lime tape across its top edge. */
    private static View paper(Activity a, View content, int colour, float tilt) {
        FrameLayout f = new FrameLayout(a);
        f.setClipChildren(false);
        content.setPadding(pad(a, 32), pad(a, 26), pad(a, 32), pad(a, 30));
        content.setBackground(fill(colour, p(a, 6)));
        content.setElevation(p(a, 10));
        FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(-1, -2);
        cl.topMargin = p(a, 12);
        f.addView(content, cl);
        View tape = new View(a);
        android.graphics.drawable.GradientDrawable tapeFill = new android.graphics.drawable.GradientDrawable();
        tapeFill.setColor((Tiles.accent("big") & 0x00FFFFFF) | 0xD9000000);
        tapeFill.setCornerRadius(1.5f); // a shape is drawn smoothed when turned; a plain colour fill showed stair-steps
        tape.setBackground(tapeFill);
        tape.setRotation(-2);
        tape.setElevation(p(a, 12));
        f.addView(tape, new FrameLayout.LayoutParams(p(a, 120), p(a, 26), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        f.setRotation(tilt);
        return f;
    }

    // ---------------------------------------------------------------- Dock: a sharp spec sheet

    private static View dock(Activity a, Data d, int rows, int lines) {
        int amber = Tiles.accent("dock");
        LinearLayout c = box(a, LinearLayout.VERTICAL);
        GradientDrawable bg = fill(0xFF0B0C0F, p(a, 4));
        bg.setStroke(Math.max(1, p(a, 1.5f)), 0x40FFFFFF);
        c.setBackground(bg);
        c.setElevation(p(a, 14));
        if (d.note != null) {
            c.addView(dockHead(a, String.format(Locale.ROOT, "NOTES %02d", d.notes), d.ago().toUpperCase(Locale.ROOT), amber, 16));
            c.addView(line(a, 0x26FFFFFF, 1.5f));
            LinearLayout b = box(a, LinearLayout.VERTICAL);
            b.setPadding(pad(a, 26), pad(a, 22), pad(a, 26), pad(a, 22));
            b.addView(body(a, d.note.text, 32, "sans-serif-medium", Typeface.NORMAL, W, lines));
            if (!d.note.from.isEmpty()) b.addView(caps(a, "From " + d.note.from, 32, "monospace", Typeface.NORMAL, 0x80FFFFFF, .1f), top(a, 10));
            c.addView(b);
        }
        if (d.hasTodo) {
            if (d.note != null) {
                View dash = new View(a);
                GradientDrawable g = new GradientDrawable();
                g.setShape(GradientDrawable.LINE);
                g.setStroke(Math.max(1, p(a, 1.5f)), 0x38FFFFFF, p(a, 8), p(a, 6));
                dash.setBackground(g);
                dash.setLayerType(View.LAYER_TYPE_SOFTWARE, null); // dashes need software drawing
                c.addView(dash, lp(-1, p(a, 4)));
            }
            c.addView(dockHead(a, d.left == 0 ? "TO-DO" : String.format(Locale.ROOT, "TO-DO %02d", d.left), d.left == 0 ? "ALL DONE" : "LEFT", amber, 16));
            LinearLayout b = box(a, LinearLayout.VERTICAL);
            b.setPadding(pad(a, 26), 0, pad(a, 26), pad(a, 14));
            int n = Math.min(rows, d.items.size());
            for (int i = 0; i < n; i++) {
                TodoStore.Item it = d.items.get(i);
                TextView tag = it.who.isEmpty() ? null : caps(a, it.who, 32, "monospace", Typeface.NORMAL, LookStyle.personColour(it.who), .12f);
                if (tag != null) tag.setMaxWidth(p(a, 160));
                b.addView(row(a, it, tick(a, it.done(), 0x99FFFFFF, 24, 2, 2, 0), t(a, it.text, 32, "sans-serif", Typeface.NORMAL, W), tag, 54, 16));
            }
            if (d.more(n) > 0) b.addView(caps(a, "+" + d.more(n) + " more", 32, "monospace", Typeface.NORMAL, 0x73FFFFFF, .14f), top(a, 6));
            c.addView(b);
        }
        return c;
    }

    private static View dockHead(Activity a, String left, String right, int amber, float pad) {
        LinearLayout h = box(a, LinearLayout.HORIZONTAL);
        h.setPadding(pad(a, 26), pad(a, pad), pad(a, 26), pad(a, pad));
        TextView l = t(a, left, 32, "monospace", Typeface.BOLD, amber);
        l.setLetterSpacing(.18f);
        h.addView(l, new LinearLayout.LayoutParams(0, -2, 1f));
        TextView r = t(a, right, 32, "monospace", Typeface.NORMAL, 0x80FFFFFF);
        r.setLetterSpacing(.18f);
        h.addView(r);
        return h;
    }

    // ---------------------------------------------------------------- Sidebar: a family panel with faces

    private static View sidebar(Activity a, Data d, int rows, int lines) {
        int rose = Tiles.accent("sidebar");
        FrameLayout f = new FrameLayout(a);
        // the rose bar down the start edge is a layer of the background, so it can't stretch the card
        LayerDrawable bg = new LayerDrawable(new Drawable[]{fill(0xFF111317, p(a, 26)), fill(rose, p(a, 3))});
        bg.setLayerGravity(1, Gravity.START | Gravity.FILL_VERTICAL);
        bg.setLayerWidth(1, p(a, 5));
        bg.setLayerInset(1, 0, p(a, 26), 0, p(a, 26));
        f.setBackground(bg);
        f.setElevation(p(a, 14));
        LinearLayout c = box(a, LinearLayout.VERTICAL);
        c.setPadding(pad(a, 38), pad(a, 30), pad(a, 32), pad(a, 26));
        if (d.note != null) {
            c.addView(caps(a, d.noteLabel(), 32, "sans-serif-medium", Typeface.NORMAL, rose, .14f));
            LinearLayout say = box(a, LinearLayout.HORIZONTAL);
            if (!d.note.from.isEmpty()) {
                TextView fc = face(a, d.note.from, 52, 0xFF111317);
                ((LinearLayout.LayoutParams) fc.getLayoutParams()).rightMargin = p(a, 16);
                say.addView(fc);
            }
            LinearLayout bub = box(a, LinearLayout.VERTICAL);
            bub.setPadding(pad(a, 20), pad(a, 16), pad(a, 20), pad(a, 16));
            float r6 = p(a, 6), r22 = p(a, 22);
            GradientDrawable bb = new GradientDrawable();
            bb.setColor(0xFF22252C);
            bb.setCornerRadii(new float[]{r6, r6, r22, r22, r22, r22, r22, r22});
            bub.setBackground(bb);
            bub.addView(body(a, d.note.text, 32, "sans-serif", Typeface.NORMAL, W, lines));
            bub.addView(t(a, d.ago(), 32, "sans-serif", Typeface.NORMAL, 0x8CFFFFFF), top(a, 6));
            say.addView(bub, new LinearLayout.LayoutParams(0, -2, 1f));
            LinearLayout.LayoutParams sl = top(a, 16);
            sl.bottomMargin = p(a, d.hasTodo ? 26 : 0);
            c.addView(say, sl);
        }
        if (d.hasTodo) {
            c.addView(caps(a, "To-do · " + d.todoCount(), 32, "sans-serif-medium", Typeface.NORMAL, rose, .14f));
            int n = Math.min(rows, d.items.size());
            for (int i = 0; i < n; i++) {
                TodoStore.Item it = d.items.get(i);
                c.addView(row(a, it, tick(a, it.done(), 0xB3FFFFFF, 26, 2, -1, 0), t(a, it.text, 32, "sans-serif", Typeface.NORMAL, W),
                        it.who.isEmpty() ? null : face(a, it.who, 38, 0xFF111317), 58, 18), rowLp(a, i == 0 ? 8 : 0, 58));
            }
            if (d.more(n) > 0) c.addView(t(a, "+ " + d.more(n) + " more", 32, "sans-serif", Typeface.NORMAL, 0x80FFFFFF), top(a, 6));
        }
        f.addView(c, new FrameLayout.LayoutParams(-1, -2));
        return f;
    }

    // ---------------------------------------------------------------- Cinema: a film caption, low on the left

    private static View cinema(Activity a, Data d, int lines) {
        LinearLayout c = box(a, LinearLayout.VERTICAL);
        if (d.note != null) {
            String k = d.noteLabel() + (d.note.from.isEmpty() ? "" : " · " + d.note.from) + " · " + d.ago();
            TextView kv = caps(a, k, 32, "sans-serif", Typeface.NORMAL, 0xBFFFFFFF, .32f);
            shadow(a, kv);
            c.addView(kv);
            TextView q = body(a, "“" + d.note.text.replace('\n', ' ') + "”", 46, "serif", Typeface.ITALIC, W, Math.min(2, lines));
            shadow(a, q);
            LinearLayout.LayoutParams ql = top(a, 14);
            ql.bottomMargin = p(a, d.hasTodo ? 26 : 0);
            c.addView(q, ql);
        }
        if (d.hasTodo) {
            if (d.note != null) {
                View rule = new View(a);
                rule.setBackgroundColor(W);
                LinearLayout.LayoutParams rl = lp(p(a, 90), Math.max(1, p(a, 2)));
                rl.bottomMargin = p(a, 20);
                c.addView(rule, rl);
            }
            TextView lab = caps(a, d.left == 0 ? "To-do · all done" : d.left + " to do", 32, "sans-serif-medium", Typeface.NORMAL, W, .1f);
            shadow(a, lab);
            c.addView(lab);
            StringBuilder s = new StringBuilder();
            for (TodoStore.Item it : d.items) if (!it.done()) s.append(s.length() == 0 ? "" : "  ·  ").append(it.text);
            if (s.length() > 0) {
                TextView line = body(a, s.toString(), 32, "sans-serif", Typeface.NORMAL, 0xCCFFFFFF, 2);
                shadow(a, line);
                c.addView(line, top(a, 6));
            }
        }
        return c;
    }

    // ---------------------------------------------------------------- Minimal: two thin lines under the date

    private static View minimal(Activity a, Data d) {
        LinearLayout c = box(a, LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER_HORIZONTAL);
        if (d.note != null) {
            String tail = d.note.from.isEmpty() ? "" : "  — " + d.note.from;
            TextView q = t(a, two(d.note.text.replace('\n', ' '), 0xE6FFFFFF, tail, 0x80FFFFFF), 34, "sans-serif-thin", Typeface.NORMAL, W);
            q.setGravity(Gravity.CENTER);
            shadow(a, q);
            c.addView(q, lp(-2, -2));
        }
        if (d.hasTodo) {
            String words = (d.left == 0 ? "To-do · all done" : d.left + " to do · " + d.next()).toUpperCase(Locale.ROOT);
            TextView td = t(a, words, 32, "sans-serif", Typeface.NORMAL, 0xC7FFFFFF);
            td.setLetterSpacing(.28f);
            GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            dot.setColor(Tiles.accent("minimal"));
            dot.setSize(p(a, 9), p(a, 9));
            td.setCompoundDrawablesRelativeWithIntrinsicBounds(dot, null, null, null);
            td.setCompoundDrawablePadding(p(a, 14));
            shadow(a, td);
            LinearLayout.LayoutParams l = lp(-2, -2);
            l.topMargin = p(a, d.note != null ? 22 : 0);
            c.addView(td, l);
        }
        return c;
    }

    // ---------------------------------------------------------------- Slate: a pull quote and a numbered list

    private static View slate(Activity a, Data d, int rows, int lines) {
        int coral = Tiles.accent("slate");
        LinearLayout c = box(a, LinearLayout.HORIZONTAL);
        boolean both = d.note != null && d.hasTodo;
        if (d.note != null) {
            LinearLayout col = box(a, LinearLayout.VERTICAL);
            col.setPadding(pad(a, 34), pad(a, 36), pad(a, 34), pad(a, 30));
            col.addView(caps(a, d.noteLabel(), 32, "sans-serif-medium", Typeface.NORMAL, coral, .16f));
            TextView mark = t(a, "“", 90, "serif", Typeface.NORMAL, coral);
            LinearLayout.LayoutParams ml = top(a, 14);
            ml.height = p(a, 52);
            c.setClipChildren(false);
            col.addView(mark, ml);
            col.addView(body(a, d.note.text, 32, "sans-serif-light", Typeface.NORMAL, W, lines), top(a, 0));
            col.addView(caps(a, "— " + (d.note.from.isEmpty() ? "" : d.note.from + ", ") + d.ago(), 32, "sans-serif-medium", Typeface.NORMAL, 0x99FFFFFF, .16f), top(a, 16));
            c.addView(col, new LinearLayout.LayoutParams(0, -2, 1f));
        }
        if (both) {
            View vr = new View(a);
            vr.setBackgroundColor((coral & 0x00FFFFFF) | 0x80000000);
            LinearLayout.LayoutParams vl = lp(Math.max(1, p(a, 1)), -1);
            vl.topMargin = vl.bottomMargin = p(a, 36);
            c.addView(vr, vl);
        }
        if (d.hasTodo) {
            LinearLayout col = box(a, LinearLayout.VERTICAL);
            col.setPadding(pad(a, 34), pad(a, 36), pad(a, 34), pad(a, 30));
            col.addView(caps(a, "To-do · " + d.todoCount(), 32, "sans-serif-medium", Typeface.NORMAL, coral, .16f));
            int n = Math.min(rows, d.items.size());
            for (int i = 0; i < n; i++) {
                TodoStore.Item it = d.items.get(i);
                TextView num = t(a, String.format(Locale.ROOT, "%02d", i + 1), 32, "sans-serif-light", Typeface.NORMAL, coral);
                num.setLayoutParams(lp(p(a, 40), -2));
                LinearLayout r = row(a, it, num, t(a, it.text, 32, "sans-serif", Typeface.NORMAL, W),
                        it.who.isEmpty() ? null : who(a, it.who, 32, "sans-serif", 0x99FFFFFF), 58, 10);
                LinearLayout cell = box(a, LinearLayout.VERTICAL);
                cell.addView(r);
                cell.addView(line(a, 0x14FFFFFF, 1));
                col.addView(cell, i == 0 ? top(a, 12) : lp(-1, -2));
            }
            if (d.more(n) > 0) col.addView(caps(a, "+ " + d.more(n) + " more", 32, "sans-serif-medium", Typeface.NORMAL, 0x80FFFFFF, .16f), top(a, 14));
            c.addView(col, new LinearLayout.LayoutParams(0, -2, 1.1f));
        }
        return c;
    }
}
