package com.home.tvlauncher;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;

/**
 * How each look draws its panels (the family card and the Sources lists), so they match the look around them:
 * Glass is clear frosted glass, Top Shelf a tinted solid shelf, Dock sharp, Sidebar split by an accent bar, Big Tiles
 * a paper sticky note, Expressive+ rows as separate rounded blocks, Slate solid with an accent line on top.
 */
final class LookStyle {
    final String id;
    final int accent;
    /** Panel fill, edge (0 = none), corner radius (dp). */
    int fill = 0xB3101418, edge = 0x33FFFFFF;
    float radius = 18;
    /** Text colours on the panel. */
    int text = 0xF2FFFFFF, muted = 0xA6FFFFFF, label;
    /** Small heading ("NOTE", "TO-DO", "SOURCES"): letter spacing and font. */
    float labelSpacing = 0.12f;
    String labelFont = "sans-serif-medium", font = "sans-serif";
    /** Glass: a soft sheen across the top. */
    boolean sheen;
    /** Hairlines between rows (Top Shelf). */
    boolean hairlines;
    /** Each row is its own rounded block (Expressive+); the row fill. */
    boolean segmented;
    int rowFill = 0x22FFFFFF;
    /** An accent bar along the start edge (Sidebar) or across the top (Slate). */
    boolean barStart, barTop;
    /** Slate: the card hangs from the hero's coral rim (top on the rim line, same line round its sides), as one shape. */
    boolean hang;
    static final int SLATE_RIM = 0xCCE06A3B;
    /** Paper sticky note (Big Tiles): tilt in degrees. */
    float tilt;
    /** Label drawn as a filled chip (Expressive+). */
    boolean labelChip;
    /** Tick boxes: square (true) or round. */
    boolean squareTicks;

    private LookStyle(String id, int accent) {
        this.id = id;
        this.accent = accent;
        this.label = 0x99FFFFFF;
    }

    static LookStyle of(String theme) {
        LookStyle s = new LookStyle(theme, Tiles.accent(theme));
        switch (theme) {
            case "glass": // clear Liquid-Glass-like pane
                s.fill = 0x8C141A22; s.edge = 0x4DFFFFFF; s.radius = 22; s.sheen = true;
                break;
            case "appletv": // tinted, solid shelf
                s.fill = 0xF21E1F24; s.edge = 0; s.radius = 16; s.hairlines = true; s.label = s.accent;
                break;
            case "dock": // sharp
                s.fill = 0xE60B0C0F; s.edge = 0x40FFFFFF; s.radius = 3; s.label = s.accent;
                s.labelFont = "monospace"; s.labelSpacing = 0.18f; s.squareTicks = true;
                break;
            case "sidebar": // split: an accent bar down the side
                s.fill = 0xE6111317; s.edge = 0; s.radius = 12; s.barStart = true; s.label = s.accent;
                break;
            case "big": // a paper sticky note
                s.fill = 0xFFFFEFA8; s.edge = 0; s.radius = 4; s.tilt = -1.5f;
                s.text = 0xF2302A12; s.muted = 0xB3302A12; s.label = 0xCC6B5A12; s.squareTicks = true;
                s.font = "casual"; s.labelFont = "sans-serif-condensed";
                break;
            case "expressive": // Material 3 Expressive: segmented rows, label chip
                s.fill = 0xF0221D33; s.edge = 0; s.radius = 28; s.segmented = true; s.rowFill = 0xFF2E2745;
                s.labelChip = true; s.label = 0xFF1A1230; s.labelSpacing = 0.06f;
                break;
            case "slate": // solid with an accent line on top
                s.fill = 0xF7161C26; s.edge = SLATE_RIM; s.radius = 14; s.hang = true; s.label = s.accent;
                break;
            case "minimal": // words only
                break;
            case "spotlight": // Cinema: black, white ring
                break;
            default:
                break;
        }
        return s;
    }

    /** The panel background. */
    Drawable panel(Context c) {
        float r = dp(c, radius);
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(r);
        if (hang) {
            bg.setCornerRadii(new float[]{0, 0, 0, 0, r, r, r, r});
            bg.setColor(fill);
            bg.setStroke(dp(c, 1.5f), SLATE_RIM); // the hero's own rim width and colour
            return bg;
        }
        bg.setColor(fill);
        if (edge != 0) bg.setStroke(Math.max(1, dp(c, id.equals("dock") ? 1 : 0.6f)), edge);
        if (sheen) {
            GradientDrawable shine = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                    new int[]{0x26FFFFFF, 0x00FFFFFF, 0x00FFFFFF});
            shine.setCornerRadius(r);
            return new LayerDrawable(new Drawable[]{bg, shine});
        }
        if (barStart || barTop) {
            GradientDrawable bar = new GradientDrawable();
            bar.setColor(accent);
            bar.setCornerRadius(dp(c, 2));
            LayerDrawable l = new LayerDrawable(new Drawable[]{bg, bar});
            int w = dp(c, barTop ? 3 : 4), inset = (int) (r * 0.6f);
            if (barStart) l.setLayerInset(1, 0, inset, -1, inset);
            if (barStart) l.setLayerWidth(1, w);
            if (barTop) { l.setLayerInset(1, inset, 0, inset, -1); l.setLayerHeight(1, w); }
            return l;
        }
        return bg;
    }

    /** One row's own block (segmented looks only). */
    Drawable row(Context c, boolean first, boolean last) {
        GradientDrawable g = new GradientDrawable();
        float big = dp(c, 20), small = dp(c, 6);
        float t = first ? big : small, b = last ? big : small;
        g.setCornerRadii(new float[]{t, t, t, t, b, b, b, b});
        g.setColor(rowFill);
        return g;
    }

    /** The label chip (Expressive+). */
    Drawable chip(Context c) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(dp(c, 12));
        g.setColor(accent);
        return g;
    }

    Typeface face(int style) { return Typeface.create(font, style); }
    Typeface labelFace() { return Typeface.create(labelFont, Typeface.BOLD); }

    /** Each "for" name always gets the same colour, so the family can spot their own items. */
    static int personColour(String name) {
        int[] p = {0xFFFF8A80, 0xFFFFD180, 0xFFA5D6A7, 0xFF80D8FF, 0xFFB39DDB, 0xFFF48FB1, 0xFF80CBC4, 0xFFFFAB91};
        String k = name.trim().toLowerCase(java.util.Locale.ROOT);
        return p[(k.hashCode() & 0x7FFFFFFF) % p.length];
    }

    static int dp(Context c, float v) { return Tiles.dp(c, v); }
}
