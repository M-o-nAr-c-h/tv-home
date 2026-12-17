package com.home.tvlauncher;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * A small "Sources" widget: each HDMI input with something plugged in, with a dot that is lit (the look's accent)
 * when the device is on and grey in standby. For reading at a glance only; the Inputs button opens them.
 * Hidden when nothing is plugged in.
 */
final class SourcesWidget extends LinearLayout {
    private final int accent;
    private final float textSp;
    /** The "SOURCES" heading's colour (each look may set its own). */
    private int heading = 0xCCFFFFFF;

    SourcesWidget(Context c, int accent, float textSp) {
        super(c);
        this.accent = accent;
        this.textSp = textSp;
        setOrientation(VERTICAL);
        setFocusable(false);
        update();
    }

    /** Heading in the look's own label colour. */
    SourcesWidget heading(int colour) { heading = colour; update(); return this; }

    /** Read the inputs again (cheap: a list from the TV's input service). */
    void update() {
        removeAllViews();
        List<Inputs.Input> ins = Inputs.hdmi(getContext());
        setVisibility(ins.isEmpty() ? GONE : VISIBLE);
        if (ins.isEmpty()) return;
        TextView head = text("SOURCES", Math.max(11f, textSp * 0.8f), heading, "sans-serif-medium");
        head.setLetterSpacing(0.16f);
        addView(head);
        for (Inputs.Input in : ins) {
            LinearLayout row = new LinearLayout(getContext());
            row.setOrientation(HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            View dot = new View(getContext());
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(in.awake ? accent : 0x66FFFFFF);
            dot.setBackground(g);
            int d = dp(8);
            row.addView(dot, new LayoutParams(d, d));
            LayoutParams nl = new LayoutParams(-2, -2);
            nl.leftMargin = dp(8);
            row.addView(text(in.title(), textSp, 0xE6FFFFFF, "sans-serif"), nl);
            LayoutParams sl = new LayoutParams(-2, -2);
            sl.leftMargin = dp(8);
            row.addView(text(in.awake ? "On" : "Standby", Math.max(11f, textSp * 0.85f), 0xCCFFFFFF, "sans-serif"), sl);
            LayoutParams rl = new LayoutParams(-2, -2);
            rl.topMargin = dp(6);
            addView(row, rl);
        }
    }

    private TextView text(String s, float sp, int color, String face) {
        TextView t = new TextView(getContext());
        t.setText(s);
        Ui.size(t, sp);
        t.setTextColor(color);
        t.setTypeface(Typeface.create(face, Typeface.NORMAL));
        t.setSingleLine(true);
        t.setEllipsize(android.text.TextUtils.TruncateAt.END); // a long word ends in ... instead of being cut mid-letter
        t.setShadowLayer(dp(4), 0, dp(1), 0xB3000000); // stays readable on a busy photo
        return t;
    }

    private int dp(float v) { return Tiles.dp(getContext(), v); }
}
