package com.home.tvlauncher;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;

/**
 * Settings > Updates: this version, the newest release on GitHub, "Check now", and "Install" when a newer
 * release is there. Installing downloads and checks the file (see {@link Updater}); Android then asks to confirm.
 */
public class UpdateActivity extends Activity {

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        View before = getCurrentFocus();
        return KeySound.after(this, e, before, super.dispatchKeyEvent(e));
    }

    private static final int BG = 0xFF0B0E14, LIST = 0xFF1A1F27, ON_SURFACE = 0xFFE3E6EC, ON_VARIANT = 0xFF9AA3B2,
            ON_ACCENT = 0xFF0A1B24, WARN = 0xFFFFC76A;
    /** True while this screen is in front: only then may Android's confirm screen be opened for an install. */
    static volatile boolean open;
    /**
     * Android's confirm screen is up over this screen: the stock-home redirect waits. Ends with the installer's
     * answer, or as soon as another app's screen (M-o-nAr-c-h's home included) comes to the front, because then
     * the person has left the confirm screen (see {@link #stillConfirming}).
     */
    static volatile boolean confirming;
    /** Android's confirm screen was opened and hasn't answered yet (for the message when coming back here). */
    static volatile boolean awaitingAnswer;
    /** The package of the confirm screen that was opened, and when (elapsedRealtime). */
    static volatile String confirmPkg;
    static volatile long confirmAt;
    /**
     * The wait never lasts longer than this: if the person left the confirm screen in a way no window event
     * shows (Home handled by the TV itself, so only Google's home comes up), the redirect comes back by itself.
     */
    static final long CONFIRM_MAX_MS = 5 * 60 * 1000L;

    /**
     * Whether the confirm screen is still what the person is looking at, after one window-state event
     * ({@code pkg}/{@code cls} null for "no event", only the age then counts). The stock home stirring behind
     * the see-through confirm screen is no change: that is what the wait is for.
     */
    static boolean stillConfirming(boolean confirming, long ageMs, String pkg, String cls, String confirmPkg,
                                   String ownPkg, String stockHomePkg) {
        if (!confirming) return false;
        if (ageMs < 0 || ageMs > CONFIRM_MAX_MS) return false;
        if (pkg == null || cls == null || !cls.contains("Activity")) return true; // no event, dialogs, toasts, popups
        if (pkg.equals(confirmPkg) || pkg.equals(stockHomePkg)) return true;
        if ("android".equals(pkg) || cls.contains("Dream")) return true; // the screensaver: no change
        return pkg.equals(ownPkg) && cls.endsWith(".UpdateActivity");
    }

    /** True while the stock-home redirect should wait for the confirm screen; ends the wait once it is too old. */
    static boolean waiting() {
        if (!confirming) return false;
        if (stillConfirming(true, android.os.SystemClock.elapsedRealtime() - confirmAt, null, null, null, null, null)) return true;
        confirming = false;
        return false;
    }
    private volatile boolean stopped;
    private int accent;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private LinearLayout box;
    private TextView status;
    private volatile boolean busy;

    private int dp(float v) { return Tiles.dp(this, v); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        accent = VolumeOverlay.accent(this);
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(55), dp(48), dp(55), dp(24));
        page.addView(text("Updates", 24, Typeface.BOLD, ON_SURFACE));
        TextView sub = text("M-o-nAr-c-h looks for a new release on GitHub once a day. Installing one keeps your settings, "
                + "notes and to-dos.", 16, Typeface.NORMAL, ON_VARIANT);
        LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(dp(560), -2);
        sl.topMargin = dp(6);
        sl.bottomMargin = dp(18);
        page.addView(sub, sl);
        box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        page.addView(box, new LinearLayout.LayoutParams(dp(460), -2));
        status = text("", 16, Typeface.NORMAL, ON_VARIANT);
        LinearLayout.LayoutParams stl = new LinearLayout.LayoutParams(dp(560), -2);
        stl.topMargin = dp(14);
        page.addView(status, stl);
        root.addView(page, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
    }

    /** The install-result listener this screen set (main thread). */
    private UpdateResult.Listener mine;

    @Override
    protected void onResume() {
        super.onResume();
        open = true;
        UpdateResult.listener = mine = new UpdateResult.Listener() {
            @Override
            public void result(String msg) {
                ui.post(() -> { busy = false; say(msg, !"Updated.".equals(msg)); show(true); });
            }

            @Override
            public boolean confirm(Intent confirm) {
                if (isFinishing()) return false;
                try {
                    startActivity(confirm); // called on the main thread (UpdateResult runs there)
                    return true;
                } catch (RuntimeException e) {
                    return false;
                }
            }
        };
        if (!busy) show(true);
        if (awaitingAnswer) {
            // back from Android's confirm screen: some versions send no answer when it is dismissed
            ui.postDelayed(() -> {
                if (!awaitingAnswer || isFinishing()) return;
                awaitingAnswer = false;
                confirming = false;
                busy = false;
                say("The update wasn't installed. Choose Install to try again.", true);
                show(true);
            }, 4000);
        }
    }

    @Override
    protected void onPause() {
        super.onPause();
        open = false;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        stopped = true;
        // only this screen's own listener: a newer Updates screen may already have set its own
        if (UpdateResult.listener == mine) UpdateResult.listener = null;
    }

    /** Rebuilds the facts and buttons from what is known. */
    private void show(boolean focus) {
        box.removeAllViews();
        Updater.Info i = Updater.info(this);
        String mine = Updater.current(this);
        box.addView(text("This TV has version " + mine + ".", 16, Typeface.NORMAL, ON_SURFACE));
        String latest;
        if (i.checkedAt == 0) latest = "Not checked yet.";
        else if (i.latest == null) latest = "No release found. Checked " + NotesStore.ago(i.checkedAt) + ".";
        else latest = "Newest release: " + i.latest + ". Checked " + NotesStore.ago(i.checkedAt) + ".";
        TextView l = text(latest, 16, Typeface.NORMAL, ON_VARIANT);
        LinearLayout.LayoutParams ll = new LinearLayout.LayoutParams(-2, -2);
        ll.topMargin = dp(4);
        box.addView(l, ll);
        if (i.error != null) {
            TextView e = text("Last check: " + i.error, 16, Typeface.NORMAL, WARN);
            box.addView(e, ll);
        }
        View first = null;
        box.addView(new View(this), new LinearLayout.LayoutParams(-1, dp(10))); // a fixed gap: a wrap-size View fills the rest
        if (!Updater.available(this) && Updater.newer(i.latest, mine)) {
            TextView n = text("That release has no file this TV can install.", 16, Typeface.NORMAL, WARN);
            box.addView(n, ll);
        }
        if (Updater.available(this)) {
            String v = i.latest.startsWith("v") ? i.latest.substring(1) : i.latest;
            first = item("Install version " + v, "Android asks you to confirm", this::install);
            box.addView(first);
        }
        View check = item("Check now", null, this::checkNow);
        box.addView(check);
        if (first == null) first = check;
        if (focus) first.requestFocus();
    }

    private void checkNow() {
        if (busy) return;
        busy = true;
        say("Checking…", false);
        new Thread(() -> {
            String problem = Updater.check(this);
            ui.post(() -> {
                busy = false;
                if (isFinishing()) return;
                if (problem != null) say(problem, true);
                else say(Updater.available(this) ? "A new version is ready to install." : "You have the newest version.", false);
                show(true);
            });
        }, "update-check").start();
    }

    private void install() {
        if (busy) return;
        if (!getPackageManager().canRequestPackageInstalls()) {
            say("Android needs to let M-o-nAr-c-h install apps first. Switch it on for M-o-nAr-c-h in the screen that "
                    + "opens, then come back and choose Install again.", true);
            try {
                startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + getPackageName())));
            } catch (ActivityNotFoundException e) {
                say("Android needs to let M-o-nAr-c-h install apps first: Android settings > Apps > Special app access > "
                        + "Install unknown apps > M-o-nAr-c-h.", true);
            }
            return;
        }
        busy = true;
        say("Downloading…", false);
        new Thread(() -> {
            try {
                File f = Updater.download(this, pc -> {
                    if (stopped) throw new IOException("Stopped.");
                    ui.post(() -> { if (busy) say("Downloading… " + pc + "%", false); });
                });
                if (stopped) { f.delete(); return; }
                ui.post(() -> say("Checked. Waiting for Android…", false));
                Updater.install(this, f);
                // busy stays on until Android answers (UpdateResult)
            } catch (IOException e) {
                ui.post(() -> { busy = false; say(e.getMessage() == null ? "The update failed." : e.getMessage(), true); });
            }
        }, "update-install").start();
    }

    private void say(String s, boolean warn) {
        status.setText(s);
        status.setTextColor(warn ? WARN : ON_VARIANT);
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
        t.addView(name);
        final TextView sub = note == null ? null : text(note, 16, Typeface.NORMAL, ON_VARIANT);
        if (sub != null) t.addView(sub);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(6);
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
