package com.home.tvlauncher;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.speech.RecognizerIntent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.Set;

/**
 * Settings > Notes, and Settings > To-do (the same page with {@link #TODO}: the right column is the to-do list,
 * where OK ticks an item and holding OK offers to delete it). While this page is open the phone link is on (address and code shown here); it goes off when
 * you leave the page or after 15 minutes. Left: the link and which looks show the note card. Right: the notes,
 * which can also be deleted here.
 */
public class NotesActivity extends Activity {

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        View before = getCurrentFocus();
        return KeySound.after(this, e, before, super.dispatchKeyEvent(e));
    }

    static final String TODO = "todo";
    private boolean todo;
    private static final int BG = 0xFF0B0E14, LIST = 0xFF1A1F27, ON_SURFACE = 0xFFE3E6EC, ON_VARIANT = 0xFF9AA3B2,
            ON_ACCENT = 0xFF0A1B24;
    private int accent;
    private NotesLink link;
    private LinearLayout linkBox, looks, notes, pushBox;
    private final Handler ui = new Handler(Looper.getMainLooper());
    /** The note waiting for a second OK to be deleted, or null. */
    private String confirmDelete;
    private final Runnable tick = new Runnable() {
        @Override public void run() { showLink(); ui.postDelayed(this, 15000); }
    };

    private int dp(float v) { return Tiles.dp(this, v); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        accent = VolumeOverlay.accent(this);
        todo = getIntent().getBooleanExtra(TODO, false);
        link = new NotesLink(this, () -> ui.post(() -> { showLink(); showNotes(null); }), () -> ui.post(this::askRestore));

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.HORIZONTAL);
        page.setPadding(dp(55), dp(48), dp(55), dp(24));

        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        left.addView(text(todo ? "To-do" : "Notes", 24, Typeface.BOLD, ON_SURFACE));
        TextView sub = text(todo ? "A shared to-do list on the home screen. Add to it on your phone while this page is open."
                : "Notes for the family on the home screen. Write them on your phone while this page is open.",
                16, Typeface.NORMAL, ON_VARIANT);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(-1, -2);
        sl.topMargin = dp(6);
        sl.bottomMargin = dp(14);
        left.addView(sub, sl);
        ScrollView ls = new WholeTiles.Column(this);
        ls.setVerticalScrollBarEnabled(false);
        ls.setClipToPadding(false);
        ls.setPadding(dp(12), dp(6), dp(12), dp(24));
        LinearLayout lcol = new LinearLayout(this);
        lcol.setOrientation(LinearLayout.VERTICAL);
        linkBox = new LinearLayout(this);
        linkBox.setOrientation(LinearLayout.VERTICAL);
        lcol.addView(linkBox);
        TextView lh = text("SHOW NOTES AND TO-DO ON", 16, Typeface.BOLD, ON_VARIANT);
        lh.setLetterSpacing(0.1f);
        LinearLayout.LayoutParams lhl = new LinearLayout.LayoutParams(-2, -2);
        lhl.topMargin = dp(18);
        lhl.bottomMargin = dp(2);
        lcol.addView(lh, lhl);
        looks = new LinearLayout(this);
        looks.setOrientation(LinearLayout.VERTICAL);
        lcol.addView(looks);
        TextView ph = text("PUSH FROM ANYWHERE", 16, Typeface.BOLD, ON_VARIANT);
        ph.setLetterSpacing(0.1f);
        lcol.addView(ph, lhl2());
        pushBox = new LinearLayout(this);
        pushBox.setOrientation(LinearLayout.VERTICAL);
        lcol.addView(pushBox);
        ls.addView(lcol);
        left.addView(ls, new LinearLayout.LayoutParams(-1, 0, 1f));
        page.addView(left, new LinearLayout.LayoutParams(dp(400), -1));

        LinearLayout right = new LinearLayout(this);
        right.setOrientation(LinearLayout.VERTICAL);
        right.addView(text("On the TV", 16, Typeface.BOLD, ON_VARIANT));
        // voice: Google's own voice input types what is said straight onto the list (only when the TV has it)
        if (new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).resolveActivity(getPackageManager()) != null) {
            speakItem = item(todo ? "Speak an item" : "Speak a note", "Google voice input", this::speak);
            LinearLayout.LayoutParams spl = new LinearLayout.LayoutParams(-1, -2);
            spl.topMargin = dp(8);
            spl.leftMargin = dp(4);
            spl.rightMargin = dp(4);
            right.addView(speakItem, spl);
        }
        ScrollView rs = new WholeTiles.Column(this);
        rs.setVerticalScrollBarEnabled(false);
        rs.setClipToPadding(false);
        rs.setPadding(dp(12), dp(8), dp(12), dp(24));
        notes = new LinearLayout(this);
        notes.setOrientation(LinearLayout.VERTICAL);
        rs.addView(notes);
        right.addView(rs, new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout.LayoutParams rl = new LinearLayout.LayoutParams(0, -1, 1f);
        rl.leftMargin = dp(44);
        rl.topMargin = dp(62);
        page.addView(right, rl);

        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        showLooks(-1);
        showPush(false);
        showNotes(null);
    }

    private static final int SPEAK = 41;
    private View speakItem;

    private void speak() {
        Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_PROMPT, todo ? "Say the to-do item" : "Say the note")
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1);
        // the TV has more than one voice app: go straight to the TV's own voice search, so no "Complete action using" list
        String pick = null;
        for (android.content.pm.ResolveInfo r : getPackageManager().queryIntentActivities(i, 0)) {
            String p = r.activityInfo.packageName;
            if (pick == null || "com.google.android.katniss".equals(p)) pick = p + "/" + r.activityInfo.name;
            if ("com.google.android.katniss".equals(p)) break;
        }
        if (pick != null) i.setComponent(android.content.ComponentName.unflattenFromString(pick));
        try {
            startActivityForResult(i, SPEAK);
        } catch (ActivityNotFoundException gone) {
            spoken("Voice input isn't available on this TV.");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != SPEAK) return;
        List<String> heard = data == null ? null : data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
        String t = res != RESULT_OK || heard == null || heard.isEmpty() || heard.get(0) == null ? "" : heard.get(0).trim();
        if (t.isEmpty()) { spoken("No voice input received."); return; }
        t = Character.toUpperCase(t.charAt(0)) + t.substring(1);
        boolean ok = todo ? TodoStore.add(getApplicationContext(), t, "") : NotesStore.add(getApplicationContext(), t, "");
        spoken(ok ? "Added: " + t : todo ? "The list is full (20 items). Delete some first." : "Couldn't add the note.");
        showNotes(null);
        if (speakItem != null) speakItem.requestFocus();
    }

    /** Shows what voice input did, on the Speak item's second line. */
    private void spoken(String what) {
        if (speakItem instanceof LinearLayout && ((LinearLayout) speakItem).getChildCount() > 1
                && ((LinearLayout) speakItem).getChildAt(1) instanceof TextView) {
            ((TextView) ((LinearLayout) speakItem).getChildAt(1)).setText(what);
        }
    }

    private LinearLayout.LayoutParams lhl2() {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.topMargin = dp(18);
        p.bottomMargin = dp(2);
        return p;
    }

    /** The ntfy push switch and, when on, the topic to subscribe to and what to send. */
    private void showPush(boolean focus) {
        pushBox.removeAllViews();
        final String[] on = PushFeed.settings(this);
        View sw = item(on != null ? "ntfy push: on" : "ntfy push: off", null, () -> {
            PushFeed.setOn(getApplicationContext(), on == null);
            showPush(true);
        });
        if (on == null) sw.setAlpha(0.6f);
        pushBox.addView(sw);
        if (on != null) {
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(18), dp(12), dp(18), dp(12));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(16));
            bg.setColor(LIST);
            card.setBackground(bg);
            card.addView(text("In the free ntfy app, subscribe to", 16, Typeface.NORMAL, ON_VARIANT));
            TextView topic = text(on[0].replace("https://", "") + "/" + on[1], 16, Typeface.BOLD, accent);
            topic.setPadding(0, dp(2), 0, dp(6));
            topic.setTextIsSelectable(false);
            card.addView(topic);
            card.addView(text("Send \"todo: buy milk\" for the to-do list, \"done: milk\" to tick it off, anything else for a note. "
                    + "The title is who it's from or for. "
                    + (on[2].isEmpty() ? "Anyone with this address can send, so share it only with the family. "
                            : "This topic is read with an access token. ")
                    + "\"New address\" below makes a new one; the old one then stops working.", 11, Typeface.NORMAL, ON_VARIANT));
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(-1, -2);
            cl.topMargin = dp(4);
            pushBox.addView(card, cl);
            final boolean[] armed = {false};
            final View[] freshRef = new View[1];
            View fresh = item("New address", "The old address stops working", () -> {
                if (!armed[0]) { // one press could cut off every family phone: ask for a second one
                    armed[0] = true;
                    TextView l = firstText(freshRef[0]);
                    if (l != null) l.setText("Press OK again: every phone needs the new address");
                    return;
                }
                PushFeed.setOn(getApplicationContext(), true);
                showPush(true);
            });
            freshRef[0] = fresh;
            fresh.setOnFocusChangeListener(chain(fresh.getOnFocusChangeListener(), has -> {
                if (!has && armed[0]) { armed[0] = false; TextView l = firstText(fresh); if (l != null) l.setText("New address"); }
            }));
            pushBox.addView(fresh);
            // the switch is the last focusable item, so bring the address card below it into view as well
            sw.setOnFocusChangeListener(chain(sw.getOnFocusChangeListener(), has -> {
                if (has) card.post(() -> card.requestRectangleOnScreen(new android.graphics.Rect(0, 0, card.getWidth(), card.getHeight()), false));
            }));
            if (sw.hasFocus()) card.post(() -> card.requestRectangleOnScreen(new android.graphics.Rect(0, 0, card.getWidth(), card.getHeight()), false));
        }
        if (focus) sw.requestFocus();
    }

    @Override
    protected void onStart() {
        super.onStart();
        link.reopen(); // the same code after voice input or the screensaver, a fresh one otherwise
        PushFeed.pageListener = (k, t, w) -> showNotes(null);
        showLink();
        ui.postDelayed(tick, 15000);
    }

    @Override
    protected void onStop() {
        super.onStop();
        ui.removeCallbacks(tick);
        PushFeed.pageListener = null;
        if (asking != null) { asking.dismiss(); asking = null; } // the link drops the restore it was asking about
        link.pause("Switched off when you left this page.");
    }

    static final String TRUSTED_WIFI = "Only on your own home Wi-Fi: the code and your notes are not encrypted on the way.";

    private android.app.AlertDialog asking;

    /** A phone sent a backup to restore: someone at the TV says yes or no (No has the focus). */
    private void askRestore() {
        final NotesLink.Asked a = link.asked();
        if (a == null || isFinishing() || isDestroyed()) return;
        if (asking != null) asking.dismiss();
        Backup.Checked k = a.backup;
        String when = k.made > 0 ? java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT)
                .format(new java.util.Date(k.made)) : "an unknown date";
        String msg = "A phone wants to restore a backup from " + when + " with " + k.notes.size() + (k.notes.size() == 1 ? " note" : " notes")
                + " and " + k.items.size() + (k.items.size() == 1 ? " to-do" : " to-dos")
                + ". It replaces the settings, notes and to-dos on this TV. Only say yes if you sent it.";
        final android.app.AlertDialog d = new android.app.AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Restore a backup from a phone?")
                .setMessage(msg)
                .setPositiveButton("Restore", (x, w) -> link.answer(a, true))
                .setNegativeButton("Don't restore", (x, w) -> link.answer(a, false))
                .setOnCancelListener(x -> link.answer(a, false))
                .create();
        asking = d;
        d.show();
        d.getButton(android.app.AlertDialog.BUTTON_NEGATIVE).requestFocus();
        // nobody answered in time: the phone has been told; close the question too
        ui.postDelayed(() -> { if (d.isShowing() && link.asked() != a) d.dismiss(); }, NotesLink.ASK_MS + 1000);
    }

    private void showLink() {
        // the 15 s refresh rebuilds this box: when focus was in it, it must stay on the rebuilt button, not jump
        // to the first switch on the page, where the next OK would change something else
        boolean hadFocus = linkBox.hasFocus();
        linkBox.removeAllViews();
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(14), dp(18), dp(14));
        GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(16));
        bg.setColor(LIST);
        card.setBackground(bg);
        if (link.running()) {
            card.addView(text("On your phone, on the same Wi-Fi, open", 16, Typeface.NORMAL, ON_VARIANT));
            TextView addr = text(link.address.substring("http://".length()), 22, Typeface.BOLD, ON_SURFACE);
            addr.setPadding(0, dp(2), 0, dp(8));
            card.addView(addr);
            card.addView(text("and enter the code", 16, Typeface.NORMAL, ON_VARIANT));
            String now = link.code; // read once: the server thread may clear it
            String c = now == null ? "" : now.substring(0, 3) + " " + now.substring(3);
            TextView code = text(c, 30, Typeface.BOLD, accent);
            code.setLetterSpacing(0.08f);
            card.addView(code);
            long left = Math.max(0, link.offAt - System.currentTimeMillis()) / 60000 + 1;
            TextView off = text("The same page saves and restores a backup (a restore asks here first). The link switches off when you leave this page, or in " + left + " min.", 16, Typeface.NORMAL, ON_VARIANT);
            off.setPadding(0, dp(6), 0, 0);
            card.addView(off);
            // the link is plain HTTP: anyone on the same Wi-Fi could read the code and the notes on their way
            TextView trust = text(TRUSTED_WIFI, 16, Typeface.BOLD, ON_SURFACE);
            trust.setPadding(0, dp(6), 0, 0);
            card.addView(trust);
            linkBox.addView(card);
        } else {
            card.addView(text("The phone link is off", 16, Typeface.BOLD, ON_SURFACE));
            if (link.stopReason != null) card.addView(text(link.stopReason, 16, Typeface.NORMAL, ON_VARIANT));
            linkBox.addView(card);
            View again = item("Switch the link on again", null, () -> { link.start(); showLink(); });
            linkBox.addView(again);
            if (hadFocus || getCurrentFocus() == null || getCurrentFocus() == linkBox) again.requestFocus();
        }
    }

    private void showLooks(int focus) {
        looks.removeAllViews();
        Set<String> off = NotesStore.off(this);
        for (int i = 0; i < NotesStore.LOOKS.length; i++) {
            final String id = NotesStore.LOOKS[i];
            final int at = i;
            final boolean on = !off.contains(id);
            View v = item(NotesStore.LOOK_NAMES[i] + (on ? ": on" : ": off"), null, () -> {
                Set<String> o = NotesStore.off(this);
                if (on) o.add(id); else o.remove(id);
                NotesStore.setOff(this, o);
                showLooks(at);
            });
            if (!on) v.setAlpha(0.6f);
            looks.addView(v);
        }
        if (focus >= 0 && focus < looks.getChildCount()) looks.getChildAt(focus).requestFocus();
        else if (getCurrentFocus() == null && looks.getChildCount() > 0) looks.getChildAt(0).requestFocus();
    }

    private void showNotes(String focusId) {
        View had = getCurrentFocus();
        boolean inNotes = had != null && had.getParent() == notes;
        if (focusId == null && inNotes && had.getTag() instanceof String) focusId = (String) had.getTag(); // keep the row after a phone edit
        rebuilding = true; // removing the focused row must not count as "moved away"
        try { fillNotes(focusId, inNotes); } finally { rebuilding = false; }
    }

    private boolean rebuilding;

    private void fillNotes(String focusId, boolean inNotes) {
        notes.removeAllViews();
        if (todo) { fillTodo(focusId, inNotes); return; }
        List<NotesStore.Note> list = NotesStore.load(this);
        if (list.isEmpty()) {
            notes.addView(text("No notes yet. Add one from your phone.", 16, Typeface.NORMAL, ON_VARIANT));
            if (inNotes && looks.getChildCount() > 0) looks.getChildAt(0).requestFocus();
            return;
        }
        View focus = null;
        for (final NotesStore.Note n : list) {
            final boolean asking = n.id.equals(confirmDelete);
            String meta = (n.from.isEmpty() ? "" : n.from + " · ") + NotesStore.ago(n.at);
            final View v = item(asking ? "Delete this note?" : n.text, asking ? n.text : meta, () -> {
                if (n.id.equals(confirmDelete)) {
                    confirmDelete = null;
                    NotesStore.delete(this, n.id);
                    showNotes(null);
                } else {
                    confirmDelete = n.id;
                    showNotes(n.id);
                }
            });
            v.setOnFocusChangeListener(chain(v.getOnFocusChangeListener(), has -> {
                // moving away cancels a pending delete
                if (!has && !rebuilding && n.id.equals(confirmDelete)) { confirmDelete = null; ui.post(() -> showNotes(null)); }
            }));
            v.setTag(n.id);
            notes.addView(v);
            if (n.id.equals(focusId)) focus = v;
        }
        if (focus != null) focus.requestFocus();
        else if (inNotes) notes.getChildAt(0).requestFocus();
    }

    private void fillTodo(String focusId, boolean inNotes) {
        List<TodoStore.Item> list = TodoStore.load(this);
        if (list.isEmpty()) {
            notes.addView(text("Nothing to do yet. Add items from your phone.", 16, Typeface.NORMAL, ON_VARIANT));
            if (inNotes && looks.getChildCount() > 0) looks.getChildAt(0).requestFocus();
            return;
        }
        View focus = null;
        for (final TodoStore.Item n : list) {
            final boolean asking = n.id.equals(confirmDelete);
            final View v = item(asking ? "Delete this item?" : (n.done() ? "\u2713  " : "\u25CB  ") + n.text,
                    asking ? n.text : (n.who.isEmpty() ? null : "for " + n.who), () -> {
                if (n.id.equals(confirmDelete)) {
                    confirmDelete = null;
                    TodoStore.delete(this, n.id);
                } else {
                    confirmDelete = null;
                    TodoStore.setDone(this, n.id, !n.done());
                }
                showNotes(n.id);
            });
            v.setOnLongClickListener(x -> { confirmDelete = n.id; showNotes(n.id); return true; });
            v.setOnFocusChangeListener(chain(v.getOnFocusChangeListener(), has -> {
                if (!has && !rebuilding && n.id.equals(confirmDelete)) { confirmDelete = null; ui.post(() -> showNotes(null)); }
            }));
            if (n.done() && !asking) {
                TextView label = (TextView) ((LinearLayout) v).getChildAt(0);
                label.setPaintFlags(label.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
                v.setAlpha(0.7f);
                v.setContentDescription("Done: " + n.text);
            }
            v.setTag(n.id);
            notes.addView(v);
            if (n.id.equals(focusId)) focus = v;
        }
        if (focus != null) focus.requestFocus();
        else if (inNotes) notes.getChildAt(0).requestFocus();
    }

    interface Focus { void on(boolean has); }

    private View.OnFocusChangeListener chain(final View.OnFocusChangeListener a, final Focus b) {
        return (v, has) -> { if (a != null) a.onFocusChange(v, has); b.on(has); };
    }

    /** The first line of text in an item made by {@link #item}. */
    private static TextView firstText(View item) {
        if (item instanceof android.view.ViewGroup && ((android.view.ViewGroup) item).getChildCount() > 0) {
            View v = ((android.view.ViewGroup) item).getChildAt(0);
            if (v instanceof TextView) return (TextView) v;
        }
        return null;
    }

    private View item(String label, String note, final Runnable action) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(16), dp(10), dp(16), dp(10));
        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadius(dp(14));
        bg.setColor(LIST);
        t.setBackground(bg);
        final TextView name = text(label, 16, Typeface.NORMAL, ON_SURFACE);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.addView(name);
        final TextView sub = note == null ? null : text(note, 16, Typeface.NORMAL, ON_VARIANT);
        if (sub != null) { sub.setMaxLines(1); sub.setEllipsize(android.text.TextUtils.TruncateAt.END); t.addView(sub); }
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(4);
        t.setMinimumHeight(dp(44));
        t.setLayoutParams(lp);
        t.setFocusable(true);
        t.setClickable(true);
        t.setContentDescription(label);
        t.setOnClickListener(v -> action.run());
        t.setOnFocusChangeListener((v, has) -> {
            bg.setColor(has ? accent : LIST);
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
}
