package com.home.tvlauncher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.os.Build;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Source picker for the remote's Input button: M-o-nAr-c-h, the TV tuner and every HDMI port. Each look has its own
 * design, built from that look's colours, corners and type (Settings > Sources can pick another look's design):
 * Top Shelf a shelf that drops from the status pill, Glass frosted panes, Expressive+ a rounded side sheet, Big Tiles
 * a grid of big tiles, Dock a bottom bar with a pop-up card, Sidebar a side list, Cinema a title card, Minimal words
 * only, Slate a numbered index. Everything is laid out on a 1920 x 1080 grid and scaled to the screen; there is room
 * for every source, so nothing scrolls or is cut. Back, or Input again, closes it.
 */
public class SourcesActivity extends Activity {

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        android.view.View before = getCurrentFocus();
        return KeySound.after(this, e, before, super.dispatchKeyEvent(e));
    }

    private static final int GREEN = 0xFF34D399, W = 0xFFFFFFFF;

    /** One source on the screen. */
    private static final class Src {
        int icon; String name, status; boolean on, live; Runnable open;
        int hdmi; // 1-based number among the ports, 0 for the others
    }

    /** Recolours one source's view for focused / not focused. */
    private interface Paint { void apply(boolean focused); }

    private String id;
    private int accent;
    private float scale;
    private final List<Src> items = new ArrayList<>();
    private int ports, live;
    private View first;
    /** Called when a source gets the focus (Dock's card and Cinema's title follow it). */
    private java.util.function.IntConsumer follow;
    private FrameLayout root;

    /** Size on the 1920 x 1080 design grid, in pixels on this screen. */
    private int p(float v) { return Math.round(v * scale); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        id = Config.alias(SourcePrefs.inputsLook(this)); // Settings > Sources > Style, or the home look
        accent = Tiles.accent(id);
        android.util.DisplayMetrics dm = getResources().getDisplayMetrics();
        scale = Math.min(dm.widthPixels / 1920f, dm.heightPixels / 1080f);
        collect();

        root = new FrameLayout(this);
        root.setOnClickListener(v -> finish());
        View panel;
        switch (id) {
            case "appletv": panel = topShelf(); break;
            case "expressive": panel = expressive(); break;
            case "big": panel = bigTiles(); break;
            case "dock": panel = dock(); break;
            case "sidebar": panel = sidebar(); break;
            case "spotlight": panel = cinema(); break;
            case "minimal": panel = minimal(); break;
            case "slate": panel = slate(); break;
            default: panel = glass(); break;
        }
        unclip(root); // a highlighted source grows past its row; nothing may cut it
        setContentView(root);

        // ease into place
        panel.setAlpha(0f);
        panel.setTranslationY(p(24));
        panel.animate().alpha(1f).translationY(0).setDuration(220).setInterpolator(new DecelerateInterpolator()).start();
        if (first != null) first.requestFocus();
    }

    private static void unclip(View v) {
        if (!(v instanceof android.view.ViewGroup)) return;
        android.view.ViewGroup g = (android.view.ViewGroup) v;
        g.setClipChildren(false);
        g.setClipToPadding(false);
        for (int i = 0; i < g.getChildCount(); i++) unclip(g.getChildAt(i));
    }

    /** The sources, in order: home, then the TV's own inputs. */
    private void collect() {
        Src home = new Src();
        home.icon = Icons.HOME; home.name = "M-o-nAr-c-h"; home.status = "Home screen"; home.on = true;
        home.open = () -> startActivity(new Intent(this, HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        items.add(home);
        for (final Inputs.Input in : Inputs.all(this)) {
            boolean tuner = in.type == TvInputInfo.TYPE_TUNER;
            boolean on = tuner || in.state == TvInputManager.INPUT_STATE_CONNECTED;
            boolean named = in.custom != null || (!tuner && !in.name.equals(in.port)); // your name, or one from HDMI-CEC
            Src s = new Src();
            s.name = named ? in.title() : tuner ? "TV" : in.port;
            s.status = tuner ? "Antenna" : on ? (named ? in.port + " · On" : "On") : "Empty";
            s.icon = in.icon >= 0 ? in.icon : tuner ? Icons.ANTENNA : Icons.INPUT;
            s.on = on;
            s.live = on && !tuner;
            if (!tuner) s.hdmi = ++ports;
            if (s.live) live++;
            s.open = () -> Tiles.start(this, in.open);
            items.add(s);
        }
    }

    /** The source to start on: the first port that's in use, else M-o-nAr-c-h. */
    private int startAt() {
        for (int i = 0; i < items.size(); i++) if (items.get(i).live) return i;
        return 0;
    }

    // ---------------------------------------------------------------- shared pieces

    private TextView t(String s, float size, String font, int color) {
        TextView v = new TextView(this);
        v.setText(s);
        Ui.sizePx(v, p(size));
        v.setTypeface(Typeface.create(font, Typeface.NORMAL));
        v.setTextColor(color);
        v.setIncludeFontPadding(false);
        v.setSingleLine(true);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        return v;
    }

    /** A heading: never shortened. */
    private TextView title(String s, float size) {
        TextView v = t(s, size, "sans-serif-light", W);
        v.setEllipsize(null);
        v.setSingleLine(false);
        v.setMaxLines(1);
        return v;
    }

    private TextView caps(String s, float size, String font, int color, float spacing) {
        TextView v = t(s.toUpperCase(Locale.ROOT), size, font, color);
        v.setLetterSpacing(spacing);
        return v;
    }

    private static GradientDrawable fill(int color, float radiusPx) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(color);
        g.setCornerRadius(radiusPx);
        return g;
    }

    private ImageView icon(Icons ic, float size) {
        ImageView v = new ImageView(this);
        v.setImageDrawable(ic);
        v.setLayoutParams(new LinearLayout.LayoutParams(p(size), p(size)));
        return v;
    }

    /** An icon centred in a shape. */
    private FrameLayout well(Icons ic, float box, float glyph, GradientDrawable bg) {
        FrameLayout f = new FrameLayout(this);
        f.setBackground(bg);
        ImageView iv = new ImageView(this);
        iv.setImageDrawable(ic);
        f.addView(iv, new FrameLayout.LayoutParams(p(glyph), p(glyph), Gravity.CENTER));
        f.setLayoutParams(new LinearLayout.LayoutParams(p(box), p(box)));
        return f;
    }

    /** "● On" / "Empty": the status line, with the green dot for a port in use. */
    private LinearLayout status(Src s, TextView text, float size) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        if (s.live) {
            View d = new View(this);
            GradientDrawable g = new GradientDrawable();
            g.setShape(GradientDrawable.OVAL);
            g.setColor(GREEN);
            d.setBackground(g);
            LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(p(size * .55f), p(size * .55f));
            dl.rightMargin = p(size * .4f);
            l.addView(d, dl);
        }
        l.addView(text);
        return l;
    }

    private static LinearLayout.LayoutParams lin(int w, int h) { return new LinearLayout.LayoutParams(w, h); }

    private LinearLayout box(int orientation) {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(orientation);
        return l;
    }

    private View gap(float w, float h) {
        View v = new View(this);
        v.setLayoutParams(lin(w < 0 ? 0 : p(w), h < 0 ? 0 : p(h)));
        return v;
    }

    private View grow() {
        View v = new View(this);
        v.setLayoutParams(new LinearLayout.LayoutParams(0, 0, 1f));
        return v;
    }

    /** Places a view at a spot on the 1920 x 1080 grid (negative = not set). */
    private FrameLayout.LayoutParams at(int w, int h, int gravity, float l, float tp, float r, float bt) {
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(w, h, gravity);
        lp.setMargins(l < 0 ? 0 : p(l), tp < 0 ? 0 : p(tp), r < 0 ? 0 : p(r), bt < 0 ? 0 : p(bt));
        return lp;
    }

    /** The full-screen layer behind the design: a shade, and a blur of the home screen where the TV supports it. */
    private void backdrop(Drawable shade, boolean blur) {
        View v = new View(this);
        v.setBackground(shade);
        root.addView(v, new FrameLayout.LayoutParams(-1, -1));
        if (!blur) return;
        if (canBlur()) {
            WindowManager.LayoutParams a = getWindow().getAttributes();
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND);
            a.setBlurBehindRadius(p(30));
            getWindow().setAttributes(a);
        } else {
            View dim = new View(this); // no blur on this TV: push the home further back instead
            dim.setBackgroundColor(0x66000000);
            root.addView(dim, new FrameLayout.LayoutParams(-1, -1));
        }
    }

    /** Whether this TV can blur what's behind a window (many TVs can't). */
    private boolean canBlur() {
        return Build.VERSION.SDK_INT >= 31 && getSystemService(WindowManager.class).isCrossWindowBlurEnabled();
    }

    private static GradientDrawable gradient(GradientDrawable.Orientation o, int... colors) {
        return new GradientDrawable(o, colors);
    }

    /** Makes a view one pickable source. */
    private View pickable(View v, int index, Paint paint) {
        final Src s = items.get(index);
        v.setFocusable(true);
        v.setClickable(true);
        v.setContentDescription(s.name + ", " + s.status);
        v.setOnClickListener(x -> { s.open.run(); finish(); });
        v.setOnFocusChangeListener((x, has) -> {
            paint.apply(has);
            if (has && follow != null) follow.accept(index);
        });
        paint.apply(false);
        if (index == startAt()) first = v;
        return v;
    }

    private static void zoom(View v, float k, float dy) {
        v.animate().scaleX(k).scaleY(k).translationY(dy).setDuration(160).setInterpolator(new DecelerateInterpolator()).start();
    }

    /** A ring along a view's edge (drawn as its foreground). */
    private Drawable ring(int color, float width, float radius) {
        GradientDrawable g = new GradientDrawable();
        g.setCornerRadius(p(radius));
        g.setColor(Color.TRANSPARENT);
        g.setStroke(p(width), color);
        return g;
    }

    private static int alpha(int color, float a) { return (color & 0x00FFFFFF) | (Math.round(a * 255) << 24); }

    // ---------------------------------------------------------------- Top Shelf: a tinted shelf from the status pill

    private View topShelf() {
        backdrop(gradient(GradientDrawable.Orientation.LEFT_RIGHT, 0x80000000, 0xC0000000), true);
        LinearLayout panel = box(LinearLayout.VERTICAL);
        panel.setPadding(p(18), p(26), p(18), p(18));
        panel.setBackground(fill(0xFF1E1F24, p(32)));
        panel.setElevation(p(24));
        LinearLayout lab = box(LinearLayout.HORIZONTAL);
        lab.setPadding(p(16), 0, p(16), p(14));
        lab.addView(caps("Sources", 32, "sans-serif-medium", W, .12f));
        lab.addView(caps(" · " + items.size(), 32, "sans-serif-medium", 0x8CFFFFFF, .12f));
        panel.addView(lab);
        float rowH = Math.min(88, (1080 - 160 - 60 - 80) / (float) items.size());
        for (int i = 0; i < items.size(); i++) {
            final Src s = items.get(i);
            if (i > 0) {
                View line = new View(this);
                line.setBackgroundColor(0x14FFFFFF);
                LinearLayout.LayoutParams ll = lin(-1, Math.max(1, p(1)));
                ll.leftMargin = p(90); ll.rightMargin = p(18);
                panel.addView(line, ll);
            }
            final LinearLayout row = box(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(p(18), 0, p(18), 0);
            final GradientDrawable bg = fill(Color.TRANSPARENT, p(22));
            row.setBackground(bg);
            final Icons ic = new Icons(s.icon, W);
            final GradientDrawable circle = new GradientDrawable();
            circle.setShape(GradientDrawable.OVAL);
            final FrameLayout well = well(ic, 56, 28, circle);
            row.addView(well);
            final TextView name = t(s.name, 32, "sans-serif-medium", W);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
            nl.leftMargin = p(20);
            row.addView(name, nl);
            final TextView st = t(s.status, 32, "sans-serif", 0xFFB5B5B8);
            row.addView(status(s, st, 22));
            panel.addView(pickable(row, i, f -> {
                bg.setColor(f ? W : Color.TRANSPARENT);
                circle.setColor(f ? 0xFF1E1F24 : 0xFF34353B);
                name.setTextColor(f ? 0xFF111111 : W);
                st.setTextColor(f ? 0x8C000000 : 0xFFB5B5B8);
                float dim = s.on || f ? 1f : .5f;
                name.setAlpha(dim); well.setAlpha(dim);
                row.setElevation(f ? p(10) : 0);
                zoom(row, f ? 1.04f : 1f, 0);
            }), lin(-1, p(rowH)));
        }
        root.addView(panel, at(p(560), -2, Gravity.TOP | Gravity.END, -1, 160, 98, -1));
        return panel;
    }

    // ---------------------------------------------------------------- Glass: frosted panes in front of a blurred home

    private View glass() {
        backdrop(new android.graphics.drawable.ColorDrawable(canBlur() ? 0xA6000000 : 0xC8000000), true);
        FrameLayout layer = new FrameLayout(this);
        LinearLayout head = box(LinearLayout.VERTICAL);
        head.addView(title("Sources", 76));
        TextView sub = caps(items.size() + " inputs" + (live > 0 ? " · " + liveName() + " in use" : ""), 32, "sans-serif", 0xB3FFFFFF, .2f);
        LinearLayout.LayoutParams sl = lin(-2, -2);
        sl.topMargin = p(10);
        head.addView(sub, sl);
        layer.addView(head, at(p(1000), -2, Gravity.TOP | Gravity.START, 182, 250, -1, -1));

        int n = items.size();
        float gapW = 28, tw = Math.min(236, (1556 - gapW * (n - 1)) / n);
        LinearLayout row = box(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        for (int i = 0; i < n; i++) {
            final Src s = items.get(i);
            final LinearLayout tile = box(LinearLayout.VERTICAL);
            tile.setPadding(p(26), p(30), p(26), p(24));
            final GradientDrawable pane = gradient(GradientDrawable.Orientation.TOP_BOTTOM, 0x38FFFFFF, 0x1AFFFFFF, 0x14FFFFFF);
            pane.setCornerRadius(p(40));
            // with no blur behind, the pane gets a dark frosted base so the home's logos don't read through
            tile.setBackground(canBlur() ? pane : new LayerDrawable(new Drawable[]{fill(0xE6161C25, p(40)), pane}));
            final Icons ic = new Icons(s.icon, W);
            final GradientDrawable dot = new GradientDrawable();
            dot.setShape(GradientDrawable.OVAL);
            tile.addView(well(ic, 76, 36, dot));
            tile.addView(grow());
            TextView name = t(s.name, 32, "sans-serif-medium", W);
            tile.addView(name);
            TextView st = t(s.status, 32, "sans-serif", 0xCCFFFFFF);
            LinearLayout.LayoutParams stl = lin(-2, -2);
            stl.topMargin = p(4);
            tile.addView(status(s, st, 19), stl);
            if (Build.VERSION.SDK_INT >= 28) tile.setOutlineSpotShadowColor(accent);
            LinearLayout.LayoutParams tl = lin(p(tw), p(250));
            if (i > 0) tl.leftMargin = p(gapW);
            row.addView(pickable(tile, i, f -> {
                pane.setColors(f ? new int[]{0x47FFFFFF, 0x24FFFFFF, 0x1FFFFFFF} : new int[]{0x38FFFFFF, 0x1AFFFFFF, 0x14FFFFFF});
                pane.setStroke(p(f ? 3 : 1.5f), f ? accent : 0x47FFFFFF);
                dot.setColor(f ? accent : 0x1FFFFFFF);
                dot.setStroke(f ? 0 : Math.max(1, p(1)), 0x38FFFFFF);
                ic.setColor(f ? 0xFF00344A : W);
                tile.setAlpha(s.on || f ? 1f : .7f);
                tile.setElevation(f ? p(30) : p(8));
                zoom(tile, f ? 1.07f : 1f, f ? -p(22) : 0);
            }), tl);
        }
        layer.addView(row, at(-2, -2, Gravity.TOP | Gravity.CENTER_HORIZONTAL, -1, 420, -1, -1));
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        return layer;
    }

    private String liveName() {
        for (Src s : items) if (s.live) return s.name;
        return "";
    }

    // ---------------------------------------------------------------- Expressive+: a big rounded side sheet of pills

    private View expressive() {
        backdrop(gradient(GradientDrawable.Orientation.LEFT_RIGHT, 0x660A0614, 0xD90A0614), true);
        LinearLayout sheet = box(LinearLayout.VERTICAL);
        sheet.setPadding(p(36), p(44), p(36), p(44));
        sheet.setBackground(fill(0xFF221D33, p(56)));
        sheet.setElevation(p(30));
        TextView chip = caps("Sources · " + items.size(), 32, "sans-serif-medium", 0xFF1A1230, .06f);
        chip.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        chip.setPadding(p(16), p(7), p(16), p(7));
        chip.setBackground(fill(accent, p(99)));
        sheet.addView(chip, lin(-2, -2));
        TextView h = t("Switch input", 46, "sans-serif-medium", 0xFFF3EDFF);
        LinearLayout.LayoutParams hl = lin(-2, -2);
        hl.topMargin = p(18); hl.leftMargin = p(4); hl.bottomMargin = p(4);
        sheet.addView(h, hl);

        List<Integer> ready = new ArrayList<>(), empty = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) (items.get(i).on ? ready : empty).add(i);
        float need = ready.size() * 105 + empty.size() * 87 + (empty.isEmpty() ? 1 : 2) * 58 + 150 + 88;
        float k = Math.min(1f, 1000 / need);
        group(sheet, "Ready", ready, 100 * k, false);
        if (!empty.isEmpty()) group(sheet, "Nothing plugged in", empty, 82 * k, true);
        root.addView(sheet, at(p(660), -2, Gravity.END | Gravity.CENTER_VERTICAL, -1, -1, 40, -1));
        return sheet;
    }

    private void group(LinearLayout sheet, String label, List<Integer> which, float rowH, boolean small) {
        TextView g = t(label, 32, "sans-serif-medium", 0xFFCBBEF0);
        LinearLayout.LayoutParams gl = lin(-2, -2);
        gl.topMargin = p(24); gl.leftMargin = p(8); gl.bottomMargin = p(12);
        sheet.addView(g, gl);
        for (int j = 0; j < which.size(); j++) {
            final int i = which.get(j);
            final Src s = items.get(i);
            final boolean top = j == 0, bottom = j == which.size() - 1;
            final LinearLayout row = box(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(p(22), 0, p(28), 0);
            final GradientDrawable bg = new GradientDrawable();
            row.setBackground(bg);
            final Icons ic = new Icons(s.icon, 0xFFE8DDFF);
            final GradientDrawable shape = new GradientDrawable();
            float box = small ? 50 : 60;
            row.addView(well(ic, box, box / 2, shape));
            final TextView name = t(s.name, 32, "sans-serif-medium", 0xFFF3EDFF);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
            nl.leftMargin = p(22);
            row.addView(name, nl);
            final TextView st = t(s.status, 32, "sans-serif-medium", 0xFFCBBEF0);
            st.setPadding(p(14), p(6), p(14), p(6));
            final GradientDrawable stBg = fill(0x14FFFFFF, p(99));
            st.setBackground(stBg);
            row.addView(st);
            LinearLayout.LayoutParams rl = lin(-1, p(rowH));
            if (j > 0) rl.topMargin = p(5);
            sheet.addView(pickable(row, i, f -> {
                float big = p(34), lil = p(10), pill = p(50);
                float t = f ? pill : top ? big : lil, b = f ? pill : bottom ? big : lil;
                bg.setCornerRadii(new float[]{t, t, t, t, b, b, b, b});
                bg.setColor(f ? accent : 0xFF2E2745);
                name.setTextColor(f ? 0xFF1A1230 : small ? 0x99F3EDFF : 0xFFF3EDFF);
                if (f) { shape.setShape(GradientDrawable.OVAL); shape.setColor(0xFF1A1230); }
                else { shape.setShape(GradientDrawable.RECTANGLE); shape.setCornerRadius(p(small ? 16 : 20)); shape.setColor(small ? 0xFF352D50 : 0xFF463C68); }
                ic.setColor(f ? accent : 0xFFE8DDFF);
                stBg.setColor(f ? 0x241A1230 : s.live ? 0x2E34D399 : 0x14FFFFFF);
                st.setTextColor(f ? 0xFF1A1230 : s.live ? 0xFF7EF0C0 : 0xFFCBBEF0);
                row.setElevation(f ? p(12) : 0);
                zoom(row, f ? 1.03f : 1f, 0);
            }), rl);
        }
    }

    // ---------------------------------------------------------------- Big Tiles: chunky tiles and a paper note

    private View bigTiles() {
        backdrop(new android.graphics.drawable.ColorDrawable(0xFF0E1014), false);
        FrameLayout layer = new FrameLayout(this);
        LinearLayout head = box(LinearLayout.VERTICAL);
        head.addView(title("Sources", 84));
        LinearLayout.LayoutParams hl = lin(-2, -2);
        hl.topMargin = p(20);
        head.addView(caps("Consoles & TV", 32, "sans-serif", 0xB3FFFFFF, .2f), hl);
        layer.addView(head, at(p(900), -2, Gravity.TOP | Gravity.START, 204, 170, -1, -1));

        // the paper note: what's on now
        LinearLayout note = box(LinearLayout.VERTICAL);
        note.setPadding(p(26), p(22), p(26), p(22));
        note.setBackground(fill(0xFFFFEFA8, p(6)));
        note.setRotation(-1.5f);
        note.setElevation(p(10));
        TextView nl = caps("On now", 32, "sans-serif-condensed", 0xFF6B5A12, .14f);
        nl.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        note.addView(nl);
        String on = live == 0 ? "Nothing is switched on" : live == 1 ? liveName() + " is switched on" : live + " devices are on";
        int empty = 0;
        for (Src s : items) if (!s.on) empty++;
        LinearLayout.LayoutParams ll = lin(-2, -2);
        ll.topMargin = p(10);
        note.addView(t(on, 32, "casual", 0xF2302A12), ll);
        if (empty > 0) {
            LinearLayout.LayoutParams l2 = lin(-2, -2);
            l2.topMargin = p(6);
            note.addView(t(empty + (empty == 1 ? " port is empty" : " ports are empty"), 32, "casual", 0xF2302A12), l2);
        }
        layer.addView(note, at(p(420), -2, Gravity.TOP | Gravity.END, -1, 165, 204, -1));

        int n = items.size(), cols = 3, rows = (n + cols - 1) / cols;
        float tileH = Math.min(250, (1080 - 360 - 70 - 36 * (rows - 1)) / (float) rows);
        LinearLayout grid = box(LinearLayout.VERTICAL);
        grid.setClipChildren(false);
        for (int r = 0; r < rows; r++) {
            LinearLayout line = box(LinearLayout.HORIZONTAL);
            line.setClipChildren(false);
            for (int c = 0; c < cols && r * cols + c < n; c++) {
                final int i = r * cols + c;
                final Src s = items.get(i);
                final LinearLayout tile = box(LinearLayout.VERTICAL);
                tile.setPadding(p(38), p(34), p(38), p(30));
                tile.setBackground(fill(s.on ? 0xFF2A303B : 0xFF1C2028, p(44)));
                final Icons ic = new Icons(s.icon, W);
                final ImageView iv = icon(ic, Math.min(84, tileH * .34f));
                tile.addView(iv);
                tile.addView(grow());
                final TextView name = t(s.name, 42, "sans-serif-medium", W);
                tile.addView(name);
                TextView st = t(s.status, 32, "sans-serif", 0xA6FFFFFF);
                LinearLayout.LayoutParams stl = lin(-2, -2);
                stl.topMargin = p(6);
                tile.addView(status(s, st, 24), stl);
                final Drawable mark = new LayerDrawable(new Drawable[]{ring(accent, 7, 44)});
                LinearLayout.LayoutParams tl = lin(p(480), p(tileH));
                if (c > 0) tl.leftMargin = p(36);
                line.addView(pickable(tile, i, f -> {
                    tile.setForeground(f ? mark : null);
                    ic.setColor(f ? accent : W);
                    float dim = s.on || f ? 1f : .7f;
                    iv.setAlpha(dim); name.setAlpha(dim);
                    tile.setElevation(f ? p(20) : 0);
                    zoom(tile, f ? 1.05f : 1f, 0);
                }), tl);
            }
            LinearLayout.LayoutParams rl = lin(-2, -2);
            if (r > 0) rl.topMargin = p(36);
            grid.addView(line, rl);
        }
        layer.addView(grid, at(-2, -2, Gravity.TOP | Gravity.START, 204, 360, -1, -1));
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        return layer;
    }

    // ---------------------------------------------------------------- Dock: a sharp bar, the picked source pops up a card

    private View dock() {
        backdrop(gradient(GradientDrawable.Orientation.TOP_BOTTOM, 0x73000000, 0xC0000000, 0xEB000000), true);
        final Typeface mono = Typeface.create("monospace", Typeface.BOLD);
        FrameLayout layer = new FrameLayout(this);

        LinearLayout bar = box(LinearLayout.HORIZONTAL);
        GradientDrawable bb = fill(0xFF0B0C0F, p(6));
        bb.setStroke(Math.max(1, p(1.5f)), 0x40FFFFFF);
        bar.setBackground(bb);
        bar.setElevation(p(16));
        LinearLayout lab = box(LinearLayout.VERTICAL);
        lab.setGravity(Gravity.CENTER_VERTICAL);
        lab.setPadding(p(30), 0, p(20), 0);
        TextView l1 = caps("Sources", 32, "monospace", accent, .18f);
        l1.setTypeface(mono);
        lab.addView(l1);
        TextView l2 = caps(items.size() + " inputs", 32, "monospace", 0x80FFFFFF, .12f);
        LinearLayout.LayoutParams l2p = lin(-2, -2);
        l2p.topMargin = p(6);
        lab.addView(l2, l2p);
        bar.addView(lab, lin(p(230), -1));
        View div = new View(this);
        div.setBackgroundColor(0x2EFFFFFF);
        bar.addView(div, lin(Math.max(1, p(1.5f)), -1));

        final List<View> segs = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) {
            final Src s = items.get(i);
            final LinearLayout sg = box(LinearLayout.VERTICAL);
            sg.setGravity(Gravity.CENTER);
            final GradientDrawable bg = fill(Color.TRANSPARENT, p(3));
            sg.setBackground(bg);
            final Icons ic = new Icons(s.icon, W);
            sg.addView(icon(ic, 40));
            final TextView name = t(s.name, 32, "sans-serif-medium", W);
            name.setPadding(p(8), 0, p(8), 0);
            LinearLayout.LayoutParams nl = lin(-2, -2);
            nl.topMargin = p(10);
            sg.addView(name, nl);
            LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(0, -1, 1f);
            sl.setMargins(p(6), p(12), p(6), p(12));
            bar.addView(pickable(sg, i, f -> {
                bg.setColor(f ? 0xFF17191E : Color.TRANSPARENT);
                bg.setStroke(f ? p(2.5f) : 0, accent);
                int ink = f || s.on ? W : 0x9EFFFFFF;
                name.setTextColor(ink); ic.setColor(ink);
            }), sl);
            segs.add(sg);
        }
        layer.addView(bar, at(-1, p(160), Gravity.BOTTOM, 96, -1, 96, 56));

        // the pop-up card above the picked source
        final FrameLayout pop = new FrameLayout(this);
        pop.setClipChildren(false);
        View notch = new View(this);
        GradientDrawable nb = fill(0xFF0B0C0F, 0);
        nb.setStroke(Math.max(1, p(1.5f)), accent);
        notch.setBackground(nb);
        notch.setRotation(45);
        pop.addView(notch, at(p(20), p(20), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL, -1, -1, -1, 0));
        LinearLayout card = box(LinearLayout.VERTICAL);
        card.setPadding(p(30), p(26), p(30), p(26));
        GradientDrawable cb = fill(0xFF0B0C0F, p(4));
        cb.setStroke(Math.max(1, p(1.5f)), accent);
        card.setBackground(cb);
        final TextView k = caps("", 32, "monospace", accent, .18f);
        k.setTypeface(mono);
        card.addView(k);
        LinearLayout big = box(LinearLayout.HORIZONTAL);
        big.setGravity(Gravity.CENTER_VERTICAL);
        final ImageView bigIc = icon(new Icons(Icons.INPUT, W), 46);
        big.addView(bigIc);
        final TextView bigName = t("", 46, "sans-serif-medium", W);
        LinearLayout.LayoutParams bn = new LinearLayout.LayoutParams(0, -2, 1f);
        bn.leftMargin = p(18);
        big.addView(bigName, bn);
        LinearLayout.LayoutParams bl = lin(-1, -2);
        bl.topMargin = p(10); bl.bottomMargin = p(14);
        card.addView(big, bl);
        final TextView spec1 = t("", 32, "monospace", 0xBFFFFFFF), spec2 = t("", 32, "monospace", 0xBFFFFFFF);
        card.addView(spec1);
        LinearLayout.LayoutParams s2 = lin(-2, -2);
        s2.topMargin = p(6);
        card.addView(spec2, s2);
        pop.addView(card, at(-1, -2, Gravity.BOTTOM, -1, -1, -1, 10));
        layer.addView(pop, at(p(440), -2, Gravity.BOTTOM | Gravity.START, 0, -1, -1, 236));

        follow = i -> {
            Src s = items.get(i);
            k.setText(String.format(Locale.ROOT, "SOURCE %02d", i + 1));
            bigIc.setImageDrawable(new Icons(s.icon, W));
            bigName.setText(s.name);
            spec1.setText(spec("STATUS", (s.live ? "● " : "") + s.status.toUpperCase(Locale.ROOT)));
            spec2.setText(spec("PORT", s.hdmi > 0 ? s.hdmi + " OF " + ports : "—"));
            final View sg = segs.get(i);
            pop.post(() -> {
                int[] a = new int[2], r = new int[2];
                sg.getLocationInWindow(a);
                root.getLocationInWindow(r);
                float mid = a[0] - r[0] + sg.getWidth() / 2f;
                float x = Math.max(p(96), Math.min(root.getWidth() - p(96) - pop.getWidth(), mid - pop.getWidth() / 2f));
                pop.setTranslationX(x);
                notch.setTranslationX(mid - x - pop.getWidth() / 2f);
            });
        };
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        return layer;
    }

    private CharSequence spec(String key, String value) {
        android.text.SpannableString s = new android.text.SpannableString(String.format(Locale.ROOT, "%-8s%s", key, value));
        s.setSpan(new android.text.style.ForegroundColorSpan(0x73FFFFFF), 0, key.length(), 0);
        int dot = value.indexOf('●');
        if (dot >= 0) s.setSpan(new android.text.style.ForegroundColorSpan(GREEN), 8 + dot, 9 + dot, 0);
        return s;
    }

    // ---------------------------------------------------------------- Sidebar: the side column widens into a list

    private View sidebar() {
        backdrop(new android.graphics.drawable.ColorDrawable(0x66000000), true);
        FrameLayout side = new FrameLayout(this);
        side.setBackgroundColor(0xFF111317);
        side.setElevation(p(20));
        View edge = new View(this);
        edge.setBackgroundColor(accent);
        side.addView(edge, new FrameLayout.LayoutParams(p(5), -1, Gravity.END));
        LinearLayout col = box(LinearLayout.VERTICAL);
        col.setPadding(p(40), p(64), p(40), p(40));
        col.addView(title("Sources", 62));
        TextView sub = t(items.size() + " inputs · " + live + " in use", 32, "sans-serif", 0x99FFFFFF);
        LinearLayout.LayoutParams sl = lin(-2, -2);
        sl.topMargin = p(12);
        col.addView(sub, sl);
        List<Integer> ready = new ArrayList<>(), empty = new ArrayList<>();
        for (int i = 0; i < items.size(); i++) (items.get(i).on ? ready : empty).add(i);
        float rowH = Math.min(92, (1080 - 64 - 120 - 2 * 66 - 40) / (float) items.size());
        sideGroup(col, "Ready", ready, rowH);
        if (!empty.isEmpty()) sideGroup(col, "Empty ports", empty, rowH);
        side.addView(col, new FrameLayout.LayoutParams(-1, -1));
        root.addView(side, at(p(600), -1, Gravity.START, -1, -1, -1, -1));
        return side;
    }

    private void sideGroup(LinearLayout col, String label, List<Integer> which, float rowH) {
        TextView g = caps(label, 32, "sans-serif-medium", accent, .14f);
        LinearLayout.LayoutParams gl = lin(-2, -2);
        gl.topMargin = p(40); gl.leftMargin = p(10); gl.bottomMargin = p(10);
        col.addView(g, gl);
        for (final int i : which) {
            final Src s = items.get(i);
            final LinearLayout row = box(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(p(18), 0, p(18), 0);
            final GradientDrawable bg = fill(Color.TRANSPARENT, p(14));
            row.setBackground(bg);
            final Icons ic = new Icons(s.icon, W);
            final GradientDrawable sq = fill(0xFF22252C, p(14));
            row.addView(well(ic, 64, 30, sq));
            final TextView name = t(s.name, 32, "sans-serif-medium", W);
            LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
            nl.leftMargin = p(22);
            row.addView(name, nl);
            final TextView st = t(s.status, 32, "sans-serif", 0x8CFFFFFF);
            row.addView(status(s, st, 21));
            GradientDrawable bar = fill(accent, p(3));
            final LayerDrawable mark = new LayerDrawable(new Drawable[]{bar});
            mark.setLayerGravity(0, Gravity.START | Gravity.FILL_VERTICAL);
            mark.setLayerWidth(0, p(5));
            mark.setLayerInset(0, 0, p(18), 0, p(18));
            col.addView(pickable(row, i, f -> {
                bg.setColor(f ? alpha(accent, .2f) : Color.TRANSPARENT);
                row.setForeground(f ? mark : null);
                sq.setColor(f ? accent : 0xFF22252C);
                ic.setColor(f ? 0xFF3A0D1C : s.on ? W : 0x9EFFFFFF);
                name.setTextColor(f || s.on ? W : 0x9EFFFFFF);
            }), lin(-1, p(rowH)));
        }
    }

    // ---------------------------------------------------------------- Cinema: a dark room, the picked source as the title

    private View cinema() {
        GradientDrawable dark = new GradientDrawable();
        dark.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        dark.setColors(new int[]{0xFF101010, 0xFF000000});
        dark.setGradientCenter(.2f, .4f);
        dark.setGradientRadius(p(1500));
        backdrop(dark, false);
        FrameLayout layer = new FrameLayout(this);
        final ImageView gv = new ImageView(this);
        layer.addView(gv, at(p(520), p(520), Gravity.TOP | Gravity.END, -1, 90, 70, -1));

        LinearLayout hero = box(LinearLayout.VERTICAL);
        final TextView k = caps("", 32, "sans-serif", 0x99FFFFFF, .32f);
        hero.addView(k);
        final TextView title = t("", 168, "serif", W);
        LinearLayout.LayoutParams tl = lin(-1, -2);
        tl.topMargin = p(26); tl.bottomMargin = p(22);
        hero.addView(title, tl);
        final TextView st = t("", 32, "sans-serif", 0xBFFFFFFF);
        st.setLetterSpacing(.04f);
        hero.addView(st);
        layer.addView(hero, at(p(1100), -2, Gravity.TOP | Gravity.START, 100, 200, -1, -1));

        LinearLayout row = box(LinearLayout.HORIZONTAL);
        row.setClipChildren(false);
        for (int i = 0; i < items.size(); i++) {
            final Src s = items.get(i);
            final LinearLayout tile = box(LinearLayout.VERTICAL);
            tile.setPadding(p(20), p(18), p(20), p(18));
            final GradientDrawable bg = fill(0xFF161616, p(16));
            tile.setBackground(bg);
            final Icons ic = new Icons(s.icon, W);
            tile.addView(icon(ic, 32));
            tile.addView(grow());
            final TextView name = t(s.name, 32, "sans-serif-medium", W);
            tile.addView(name);
            final TextView sb = t(s.status, 32, "sans-serif", 0x99FFFFFF);
            LinearLayout.LayoutParams sbl = lin(-2, -2);
            sbl.topMargin = p(4);
            tile.addView(status(s, sb, 19), sbl);
            final Drawable mark = new LayerDrawable(new Drawable[]{ring(0x40FFFFFF, 8, 16), ring(W, 3, 16)});
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, p(150), 1f);
            if (i > 0) lp.leftMargin = p(22);
            row.addView(pickable(tile, i, f -> {
                bg.setColor(f ? 0xFF1D1D1D : s.on ? 0xFF161616 : 0xFF0E0E0E);
                bg.setStroke(f ? 0 : Math.max(1, p(1)), 0x14FFFFFF);
                tile.setForeground(f ? mark : null);
                int ink = f || s.on ? W : 0x9EFFFFFF;
                name.setTextColor(ink); ic.setColor(ink);
                tile.setElevation(f ? p(16) : 0);
                zoom(tile, f ? 1.1f : 1f, f ? -p(8) : 0);
            }), lp);
        }
        layer.addView(row, at(-1, -2, Gravity.BOTTOM, 100, -1, 100, 96));

        follow = i -> {
            Src s = items.get(i);
            k.setText(("Source " + (i + 1) + " of " + items.size()).toUpperCase(Locale.ROOT));
            title.setText(s.name);
            android.text.SpannableString line = new android.text.SpannableString((s.live ? "● " : "") + s.status);
            if (s.live) line.setSpan(new android.text.style.ForegroundColorSpan(GREEN), 0, 1, 0);
            st.setText(line);
            gv.setImageDrawable(new Icons(s.icon, 0x0AFFFFFF));
        };
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        return layer;
    }

    // ---------------------------------------------------------------- Minimal: words, nothing else

    private View minimal() {
        backdrop(new android.graphics.drawable.ColorDrawable(0xFF0A0A0A), false);
        FrameLayout layer = new FrameLayout(this);
        layer.addView(caps("Sources", 32, "sans-serif", 0x8CFFFFFF, .32f), at(-2, -2, Gravity.TOP | Gravity.START, 240, 170, -1, -1));
        LinearLayout list = box(LinearLayout.VERTICAL);
        float rowH = Math.min(106, (1080 - 250 - 60) / (float) items.size());
        float size = Math.min(76, rowH * .72f);
        for (int i = 0; i < items.size(); i++) {
            final Src s = items.get(i);
            final LinearLayout row = box(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            final TextView name = t(s.name, size, "sans-serif-thin", W);
            name.setPadding(0, p(13), 0, p(13));
            final LayerDrawable line = new LayerDrawable(new Drawable[]{fill(accent, 0)});
            line.setLayerGravity(0, Gravity.BOTTOM | Gravity.FILL_HORIZONTAL);
            line.setLayerHeight(0, p(3));
            row.addView(name, lin(-2, -2));
            final TextView st = caps(s.status, 32, "sans-serif", 0x8CFFFFFF, .28f);
            LinearLayout.LayoutParams sl = lin(-2, -2);
            sl.leftMargin = p(34);
            row.addView(st, sl);
            list.addView(pickable(row, i, f -> {
                name.setTypeface(Typeface.create(f ? "sans-serif-light" : "sans-serif-thin", Typeface.NORMAL));
                name.setTextColor(f ? W : s.on ? 0x8CFFFFFF : 0x75FFFFFF); // empty ports dimmer, but still readable
                name.setBackground(f ? line : null);
                st.setTextColor(f ? accent : 0x8CFFFFFF);
            }), lin(-2, p(rowH)));
        }
        layer.addView(list, at(-2, -2, Gravity.TOP | Gravity.START, 240, 250, -1, -1));
        root.addView(layer, new FrameLayout.LayoutParams(-1, -1));
        return layer;
    }

    // ---------------------------------------------------------------- Slate: a numbered index in the coral-rimmed frame

    private View slate() {
        backdrop(gradient(GradientDrawable.Orientation.TOP_BOTTOM, 0xD10A0E14, 0xF70A0E14, 0xF70A0E14), true);
        int rule = alpha(accent, .35f);
        LinearLayout frame = box(LinearLayout.VERTICAL);
        GradientDrawable fb = fill(0xFF161C26, p(28));
        fb.setStroke(p(2), LookStyle.SLATE_RIM);
        frame.setBackground(fb);
        frame.setClipToOutline(true);
        frame.setPadding(p(2), p(34), p(2), p(2));
        frame.setElevation(p(16));
        LinearLayout hd = box(LinearLayout.HORIZONTAL);
        hd.setPadding(p(42), 0, p(42), p(26));
        hd.addView(caps("Sources", 32, "sans-serif-medium", accent, .16f), new LinearLayout.LayoutParams(0, -2, 1f));
        hd.addView(caps(items.size() + " inputs · " + live + " in use", 32, "sans-serif-medium", 0x8CFFFFFF, .16f));
        frame.addView(hd);
        View top = new View(this);
        top.setBackgroundColor(rule);
        frame.addView(top, lin(-1, Math.max(1, p(1))));
        LinearLayout cols = box(LinearLayout.HORIZONTAL);
        int n = items.size();
        float numSize = n > 7 ? 56 : 72, nameSize = n > 7 ? 26 : 32;
        for (int i = 0; i < n; i++) {
            final Src s = items.get(i);
            if (i > 0) {
                View v = new View(this);
                v.setBackgroundColor(rule);
                cols.addView(v, lin(Math.max(1, p(1)), -1));
            }
            final LinearLayout c = box(LinearLayout.VERTICAL);
            c.setPadding(p(32), p(34), p(24), 0);
            final TextView no = t(String.format(Locale.ROOT, "%02d", i + 1), numSize, "sans-serif-light", 0x59FFFFFF);
            c.addView(no);
            final Icons ic = new Icons(s.icon, 0xB3FFFFFF);
            ImageView iv = icon(ic, 40);
            ((LinearLayout.LayoutParams) iv.getLayoutParams()).topMargin = p(40);
            ((LinearLayout.LayoutParams) iv.getLayoutParams()).bottomMargin = p(18);
            c.addView(iv);
            final TextView name = t(s.name, nameSize, "sans-serif-medium", W);
            c.addView(name);
            final TextView st = caps(s.status, 32, "sans-serif-medium", 0xB3FFFFFF, .16f);
            LinearLayout.LayoutParams stl = lin(-2, -2);
            stl.topMargin = p(10);
            c.addView(status(s, st, 18), stl);
            final GradientDrawable bar = fill(accent, p(3));
            final LayerDrawable mark = new LayerDrawable(new Drawable[]{bar});
            mark.setLayerGravity(0, Gravity.TOP | Gravity.FILL_HORIZONTAL);
            mark.setLayerHeight(0, p(5));
            mark.setLayerInset(0, p(32), 0, p(32), 0);
            cols.addView(pickable(c, i, f -> {
                c.setBackgroundColor(f ? 0xFF232730 : Color.TRANSPARENT);
                c.setForeground(f ? mark : null);
                no.setTextColor(f ? accent : 0x59FFFFFF);
                c.setAlpha(s.on || f ? 1f : .62f);
                ic.setColor(f ? W : 0xB3FFFFFF);
                st.setTextColor(f ? W : 0xB3FFFFFF);
            }), new LinearLayout.LayoutParams(0, -1, 1f));
        }
        frame.addView(cols, new LinearLayout.LayoutParams(-1, 0, 1f));
        root.addView(frame, at(-1, p(430), Gravity.BOTTOM, 60, -1, 60, 70));
        return frame;
    }

    // ---------------------------------------------------------------- closing

    /** Input pressed again while open: close (the service starts this activity again). */
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        finish();
    }

    @Override
    public boolean onKeyDown(int code, KeyEvent e) {
        if (code == KeyEvent.KEYCODE_TV_INPUT) { finish(); return true; }
        return super.onKeyDown(code, e);
    }

    @Override
    protected void onPause() {
        super.onPause();
        overridePendingTransition(0, android.R.anim.fade_out);
    }
}
