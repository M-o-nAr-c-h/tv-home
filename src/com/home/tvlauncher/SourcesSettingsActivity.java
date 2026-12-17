package com.home.tvlauncher;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.tv.TvInputInfo;
import android.media.tv.TvInputManager;
import android.os.Bundle;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Settings > Sources: every input on the TV, with your name, icon, order and hiding for each. The Inputs screen,
 * the Sources widget and Big Tiles' Consoles row all follow these (saved in config.json, see SourcePrefs).
 * Left: the inputs. Right: what you can change on the chosen one.
 */
public class SourcesSettingsActivity extends Activity {

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        View before = getCurrentFocus();
        return KeySound.after(this, e, before, super.dispatchKeyEvent(e));
    }

    private static final int BG = 0xFF0B0E14, LIST = 0xFF1A1F27, ON_SURFACE = 0xFFE3E6EC, ON_VARIANT = 0xFF9AA3B2,
            ON_ACCENT = 0xFF0A1B24;
    private int accent;
    private LinearLayout rows, actions;
    private TextView actionsHead;
    private List<Inputs.Input> inputs = new ArrayList<>();
    private SourcePrefs prefs;
    /** The input whose actions are on the right (its id), and the row view for it. */
    private String chosen;
    /** True while the columns are rebuilt: focus jumps around then and must not change the chosen input. */
    private boolean building;

    private int dp(float v) { return Tiles.dp(this, v); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        accent = VolumeOverlay.accent(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);

        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.HORIZONTAL);
        page.setPadding(dp(55), dp(48), dp(55), dp(30));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(text("Sources", 24, Typeface.BOLD, ON_SURFACE));
        TextView sub = text("Name your inputs, choose their icons and order, and hide the ones you don't use. "
                + "The Inputs screen, the Sources widget and the Consoles row follow these.", 16, Typeface.NORMAL, ON_VARIANT);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = dp(6);
        sl.bottomMargin = dp(16);
        left.addView(sub, sl);
        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        scroll.setPadding(dp(4), dp(4), dp(4), dp(24));
        rows = new LinearLayout(this);
        rows.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(rows);
        left.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        page.addView(left, new LinearLayout.LayoutParams(dp(420), -1));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        actionsHead = text("", 16, Typeface.BOLD, ON_VARIANT);
        right.addView(actionsHead);
        actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(-1, -2);
        al.topMargin = dp(10);
        right.addView(actions, al);
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(dp(320), -1);
        rl.leftMargin = dp(48);
        rl.topMargin = dp(70);
        page.addView(right, rl);

        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        reload(null, -1);
    }

    /** Rebuilds both columns; focus goes to the given input's row, or to action number {@code action}. */
    private void reload(String focusId, int action) {
        building = true;
        prefs = SourcePrefs.load(this);
        inputs = Inputs.all(this, true);
        rows.removeAllViews();
        View focus = null;
        for (int i = 0; i < inputs.size(); i++) {
            final Inputs.Input in = inputs.get(i);
            View r = row(in, i);
            rows.addView(r);
            if (in.id.equals(focusId) || (focus == null && focusId == null && i == 0)) focus = r;
        }
        if (inputs.isEmpty()) rows.addView(text("No inputs found on this TV.", 16, Typeface.NORMAL, ON_VARIANT));
        // the Inputs screen's own look: match the home look, or any one of the looks
        View st = styleRow();
        rows.addView(st);
        if (STYLE.equals(focusId)) focus = st;
        if ((chosen == null || find(chosen) == null) && !inputs.isEmpty()) chosen = inputs.get(0).id;
        showActions();
        if (action >= 0 && action < actions.getChildCount()) actions.getChildAt(action).requestFocus();
        else if (focus != null) focus.requestFocus();
        building = false;
    }

    private static final String STYLE = "\u0000style";

    private View styleRow() {
        int cur = -1;
        for (int i = 0; i < Config.THEMES.length; i++) if (Config.THEMES[i].equals(prefs.style)) cur = i;
        final int next = cur + 1 < Config.THEMES.length ? cur + 1 : -1;
        String now = cur < 0 ? "Match the look" : Config.THEME_NAMES[cur];
        View r = item(-1, "Inputs screen style: " + now, "Next: " + (next < 0 ? "Match the look" : Config.THEME_NAMES[next]), () -> {
            prefs.style = next < 0 ? "" : Config.THEMES[next];
            if (prefs.save(this)) reload(STYLE, -1);
        });
        LinearLayout.LayoutParams lp = r.getLayoutParams() instanceof LinearLayout.LayoutParams
                ? (LinearLayout.LayoutParams) r.getLayoutParams() : new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(18);
        r.setLayoutParams(lp);
        return r;
    }

    private Inputs.Input find(String id) {
        for (Inputs.Input in : inputs) if (in.id.equals(id)) return in;
        return null;
    }

    private boolean tuner(Inputs.Input in) { return in.type == TvInputInfo.TYPE_TUNER; }

    private String title(Inputs.Input in) {
        if (in.custom != null) return in.custom;
        return tuner(in) ? "TV" : in.name;
    }

    private int iconOf(Inputs.Input in) {
        return in.icon >= 0 ? in.icon : tuner(in) ? Icons.ANTENNA : Icons.INPUT;
    }

    private View row(final Inputs.Input in, int i) {
        boolean on = tuner(in) || in.state == TvInputManager.INPUT_STATE_CONNECTED;
        String where = tuner(in) ? "Antenna" : in.port;
        String state = tuner(in) ? "" : on ? "On" : "Empty";
        // the port only when the title doesn't already say it
        String note = (title(in).equals(where) ? state : where + (state.isEmpty() ? "" : " · " + state))
                + (in.hidden ? " · Hidden" : "");
        final View r = item(iconOf(in), title(in), note, () -> {
            if (!in.id.equals(chosen)) { chosen = in.id; showActions(); }
            if (actions.getChildCount() > 0) actions.getChildAt(0).requestFocus();
        });
        r.setAlpha(in.hidden ? 0.5f : 1f);
        r.setOnFocusChangeListener(chain(r.getOnFocusChangeListener(), has -> {
            if (has && !building && !in.id.equals(chosen)) { chosen = in.id; showActions(); }
        }));
        return r;
    }

    interface Focus { void on(boolean has); }

    private View.OnFocusChangeListener chain(final View.OnFocusChangeListener a, final Focus b) {
        return (v, has) -> { if (a != null) a.onFocusChange(v, has); b.on(has); };
    }

    /** The right column: what can be changed on the chosen input. */
    private void showActions() {
        actions.removeAllViews();
        final Inputs.Input in = find(chosen);
        if (in == null) { actionsHead.setText(""); return; }
        actionsHead.setText(title(in));
        final int index = inputs.indexOf(in);
        actions.addView(item(-1, "Rename", in.custom != null ? "Your name" : "Name from the TV", () -> rename(in)));
        int cur = 0;
        for (int k = 0; k < SourcePrefs.ICON_TYPES.length; k++) if (SourcePrefs.ICON_TYPES[k] == iconOf(in)) cur = k;
        final int next = (cur + 1) % SourcePrefs.ICON_KEYS.length;
        actions.addView(item(iconOf(in), "Icon: " + SourcePrefs.ICON_NAMES[cur], "Next: " + SourcePrefs.ICON_NAMES[next], () -> {
            // the input's own default is stored as "no choice", so Reset only shows for a real change
            int dflt = tuner(in) ? Icons.ANTENNA : Icons.INPUT;
            if (SourcePrefs.ICON_TYPES[next] == dflt) prefs.icons.remove(in.id);
            else prefs.icons.put(in.id, SourcePrefs.ICON_KEYS[next]);
            save(in.id, 1);
        }));
        if (index > 0) actions.addView(item(-1, "Move up", null, () -> move(in, -1)));
        if (index < inputs.size() - 1) actions.addView(item(-1, "Move down", null, () -> move(in, 1)));
        final int hideAt = actions.getChildCount();
        actions.addView(item(in.hidden ? Icons.EYE : Icons.EYE_OFF, in.hidden ? "Show again" : "Hide",
                in.hidden ? "Hidden from the Inputs screen and home" : null, () -> {
                    if (in.hidden) prefs.hidden.remove(in.id); else prefs.hidden.add(in.id);
                    save(in.id, hideAt);
                }));
        if (in.custom != null || in.icon >= 0) {
            final int resetAt = actions.getChildCount();
            actions.addView(item(-1, "Reset", "Back to the TV's name and icon", () -> {
                prefs.names.remove(in.id);
                prefs.icons.remove(in.id);
                save(in.id, Math.min(resetAt, 1));
            }));
        }
        for (int k = 0; k < actions.getChildCount(); k++) {
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) actions.getChildAt(k).getLayoutParams();
            lp.topMargin = k == 0 ? 0 : dp(4);
        }
    }

    private void move(Inputs.Input in, int by) {
        List<String> ids = new ArrayList<>();
        for (Inputs.Input x : inputs) ids.add(x.id);
        int i = ids.indexOf(in.id), j = i + by;
        if (i < 0 || j < 0 || j >= ids.size()) return;
        ids.set(i, ids.get(j));
        ids.set(j, in.id);
        prefs.order.clear();
        prefs.order.addAll(ids);
        // keep focus on the same action when it is still there, else on the other move
        int at = by < 0 || j == ids.size() - 1 ? 2 : 3;
        save(in.id, at);
    }

    private void rename(final Inputs.Input in) {
        final EditText e = new EditText(this);
        e.setSingleLine(true);
        e.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(40)});
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        e.setImeOptions(EditorInfo.IME_ACTION_DONE);
        e.setText(in.custom != null ? in.custom : "");
        e.setHint(tuner(in) ? "TV" : in.name);
        e.setSelectAllOnFocus(true);
        FrameLayout box = new FrameLayout(this);
        box.setPadding(dp(20), dp(8), dp(20), 0);
        box.addView(e);
        final AlertDialog d = new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Name for " + (tuner(in) ? "TV" : in.port))
                .setView(box)
                .setPositiveButton("Save", (dlg, w) -> {
                    String n = e.getText().toString().trim();
                    if (n.isEmpty()) prefs.names.remove(in.id); else prefs.names.put(in.id, n);
                    save(in.id, 0);
                })
                .setNegativeButton("Cancel", null)
                .create();
        e.setOnEditorActionListener((v, id, ev) -> {
            if (id == EditorInfo.IME_ACTION_DONE) { d.getButton(AlertDialog.BUTTON_POSITIVE).performClick(); return true; }
            return false;
        });
        d.show();
    }

    private void save(String id, int action) {
        if (!prefs.save(this)) {
            android.widget.Toast.makeText(this, "Couldn't save", android.widget.Toast.LENGTH_SHORT).show();
        }
        chosen = id;
        reload(id, action);
    }

    /** A row in the grouped-list style of the app menu. */
    private View item(int icon, String label, String note, final Runnable action) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.HORIZONTAL);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(16), 0, dp(16), 0);
        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(LIST);
        t.setBackground(bg);
        final Icons ic = icon < 0 ? null : new Icons(icon, ON_VARIANT);
        if (ic != null) {
            ImageView iv = new ImageView(this);
            iv.setImageDrawable(ic);
            LinearLayout.LayoutParams il = new LinearLayout.LayoutParams(dp(20), dp(20));
            il.rightMargin = dp(14);
            t.addView(iv, il);
        }
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        final TextView name = text(label, 16, Typeface.NORMAL, ON_SURFACE);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        texts.addView(name);
        final TextView sub = note == null ? null : text(note, 16, Typeface.NORMAL, ON_VARIANT);
        if (sub != null) { sub.setSingleLine(true); sub.setEllipsize(android.text.TextUtils.TruncateAt.END); texts.addView(sub); }
        t.addView(texts, new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(note == null ? 44 : 54));
        lp.topMargin = dp(4);
        t.setLayoutParams(lp);
        t.setFocusable(true);
        t.setClickable(true);
        t.setContentDescription(label);
        t.setOnClickListener(v -> action.run());
        t.setOnFocusChangeListener((v, has) -> {
            bg.setColor(has ? accent : LIST);
            if (ic != null) ic.setColor(has ? ON_ACCENT : ON_VARIANT);
            name.setTextColor(has ? ON_ACCENT : ON_SURFACE);
            if (sub != null) sub.setTextColor(has ? ON_ACCENT : ON_VARIANT);
            v.animate().scaleX(has ? 1.02f : 1f).scaleY(has ? 1.02f : 1f).setDuration(140)
                    .setInterpolator(new DecelerateInterpolator()).start();
        });
        return t;
    }

    private TextView text(String s, float sp, int style, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextColor(color);
        Ui.size(t, sp);
        t.setTypeface(Typeface.create("sans-serif", style));
        return t;
    }

    /** Back from the actions goes to the input's row first; from the rows it leaves. */
    @Override
    public void onBackPressed() {
        View f = getCurrentFocus();
        if (f != null && f.getParent() == actions) {
            for (int i = 0; i < inputs.size(); i++) if (inputs.get(i).id.equals(chosen)) { rows.getChildAt(i).requestFocus(); return; }
        }
        super.onBackPressed();
    }
}
