package com.home.tvlauncher;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.TransitionDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.format.DateFormat;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Apple-TV-style home screen: full-screen photo, small clock/date/weather top-left,
 * round quick buttons top-right, frosted-glass dock of white app logos at the bottom.
 */
public class HomeActivity extends Activity {

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        android.view.View before = getCurrentFocus();
        V2.AmbientRoot.keyDown(getWindow().getDecorView(), e); // any key counts as use, wherever the focus is
        return KeySound.after(this, e, before, super.dispatchKeyEvent(e));
    }
    private static final long WEATHER_EVERY_MS = 30 * 60 * 1000L;
    private static final long TICK_MS = 60 * 1000L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    /** Glass dock sizes in dp: each app's cell, and the most room a white logo may take inside it. */
    private static final int CELL_W = 100, LOGO_W = 66, LOGO_H = 26;
    /** Actual cell width in px: stretched from CELL_W so a whole number of apps fills the bar exactly. */
    private int cellPx;
    /** Soft neon blue for the highlighted dock item. */
    private static final int NEON = Tiles.NEON;
    private final List<View> dockItems = new ArrayList<>();
    private ImageView wallpaper;
    private GlassView dock;
    private LinearLayout dockRow;
    private TextView weather;
    private TextClock ampm;
    private int screenW, screenH;

    private Config config;
    private int focusIndex = 0;
    private String weatherCity = null;
    private long weatherAt = 0;
    private volatile boolean weatherOk = false;
    /** Failed weather tries in a row: the retry waits longer each time (main thread). */
    private int weatherFails = 0;
    private String shownWallpaper = null;
    private long wallpaperAt = 0;
    private String builtTheme;
    /** A look that failed to build since the app started (Glass is shown instead); cleared when a look is picked. */
    static volatile String failedLook;

    /** The look to build: the chosen one, or Glass while the chosen one has failed since the app started (pure, tested). */
    static String lookToBuild(String chosen, String failed) {
        return chosen == null || chosen.equals(failed) ? "glass" : chosen;
    }
    private ThemeLayout atv;
    private String atvStamp;
    private java.util.List<String> builtHide;
    /** Search, Inputs, All apps, Wi-Fi and Settings: one press of Up from the first app row. */
    private Essentials ess;
    /** Glass: the connected HDMI inputs under the weather (read again each time Home shows). */
    private SourcesWidget sources;
    /** An app was installed or removed (e.g. the uninstall finished after Home came back): rebuild. */
    private final android.content.BroadcastReceiver packages = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, Intent i) {
            if (atv != null) checkStamp();
            else buildDock();
        }
    };

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (atv == null && wallpaperDue(SystemClock.elapsedRealtime() - wallpaperAt, config.wallpaperMinutes)) updateWallpaper(true);
            if (atv == null && SystemClock.elapsedRealtime() - weatherAt > (weatherOk ? WEATHER_EVERY_MS : retryAfter(weatherFails))) refreshWeather();
            handler.postDelayed(this, TICK_MS);
        }
    };

    private int dp(float v) { return Tiles.dp(this, v); }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int rw, rh;
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            Rect r = getWindowManager().getMaximumWindowMetrics().getBounds();
            rw = r.width(); rh = r.height();
        } else { // Android 9 and 10
            android.util.DisplayMetrics dm = new android.util.DisplayMetrics();
            getWindowManager().getDefaultDisplay().getRealMetrics(dm);
            rw = dm.widthPixels; rh = dm.heightPixels;
        }
        screenW = Math.max(rw, rh);
        screenH = Math.min(rw, rh);

        config = Config.load(this);
        builtCfgAt = cfgStamp();
        builtTheme = lookToBuild(config.theme, failedLook);
        if (!"glass".equals(builtTheme)) {
            try {
                ThemeLayout look = ThemeLayout.create(builtTheme, this, config, screenW, screenH);
                if (look != null) {
                    String stamp = ThemeLayout.stamp(this);
                    View v = look.build();
                    if (look.ess != null) { ess = look.ess; v = ess.wrap(v); }
                    atv = look;
                    atvStamp = stamp;
                    builtHide = new java.util.ArrayList<>(config.hide);
                    builtNotes = noteKey();
                    builtCardShown = NoteCard.shows(this, builtTheme);
                    setContentView(withWatchRow(builtTheme, NoteCard.wrap(this, builtTheme, v), look.ess));
                    if (look.coversWindow()) getWindow().setBackgroundDrawable(null);
                    weather = atv.weather;
                    return;
                }
            } catch (Throwable t) {
                // A look that fails must never lock the TV out of its home screen: show Glass for now. The chosen
                // look is kept and tried again when the app next starts, or when a look is picked again.
                android.util.Log.e("TVHome", "Look '" + builtTheme + "' failed; using Glass until the app restarts", t);
                atv = null;
                failedLook = builtTheme;
                builtTheme = "glass";
            }
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0xFF0B0F17);
        root.setClipChildren(false);

        wallpaper = new ImageView(this);
        wallpaper.setScaleType(ImageView.ScaleType.FIT_XY);
        root.addView(wallpaper, match());

        // Soft shading so text stays readable on bright photos.
        View topShade = new View(this);
        topShade.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0x8C000000, 0x00000000}));
        root.addView(topShade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (screenH * 0.38f), Gravity.TOP));
        View bottomShade = new View(this);
        bottomShade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0x73000000, 0x00000000}));
        root.addView(bottomShade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                (int) (screenH * 0.45f), Gravity.BOTTOM));

        root.addView(buildClock(), lp(ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.START,
                dp(60), dp(42), 0, 0));
        Essentials.Style glass = new Essentials.Style();
        glass.icons = "glass";
        ess = new Essentials(this, glass);
        root.addView(ess.bar, lp(ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP | Gravity.END,
                0, dp(46), dp(60), 0));

        dock = new GlassView(this, dp(26));
        HorizontalScrollView hsv = new WholeTiles.Row(this);
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setFillViewport(true);
        hsv.setHorizontalFadingEdgeEnabled(false);
        dockRow = new LinearLayout(this);
        dockRow.setOrientation(LinearLayout.HORIZONTAL);
        dockRow.setGravity(Gravity.CENTER);
        dockRow.setClipChildren(false);
        dockRow.setClipToPadding(false); // the highlighted item may grow into the padding
        dockRow.setPadding(dp(14), dp(12), dp(14), dp(10));
        hsv.addView(dockRow, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        dock.addView(hsv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        ess.firstRow(dockRow);
        root.addView(dock, lp(ViewGroup.LayoutParams.MATCH_PARENT, Gravity.BOTTOM, dp(52), 0, dp(52), dp(34)));

        FocusWatch.on(root, (oldF, newF) -> { // see FocusWatch
            int i = dockItems.indexOf(newF);
            if (i >= 0) focusIndex = i;
        });
        builtNotes = noteKey();
        builtCardShown = NoteCard.shows(this, "glass");
        setContentView(withWatchRow("glass", NoteCard.wrap(this, "glass", ess.wrap(root)), ess));
    }

    /** Notes and the looks they show on, as built: home rebuilds when either changes. */
    private String builtNotes;
    /** Whether the family card was showing when the screen was built (Slate makes room for it). */
    private boolean builtCardShown;
    /** A pushed item's notice, shown once the screen has been rebuilt for it. */
    private static String[] pendingPopup;
    /** When config.json last changed (Glass rebuilds if it has changed since it was built). */
    private long builtCfgAt;
    private long cfgStamp() { return new java.io.File(Config.dir(this), "config.json").lastModified(); }

    private String look() { return builtTheme == null ? "glass" : builtTheme; }
    /** Just after midnight: yesterday's ticked items go and "ago" times move on, without rebuilding the screen. */
    private final Runnable midnight = () -> {
        if (isFinishing() || isDestroyed()) return;
        NoteCard.refresh(this, look());
        builtNotes = noteKey();
        handler.postDelayed(this.midnight, TodoStore.today() + 24 * 3600_000L + 60_000L - System.currentTimeMillis());
    };

    /** The look with its "Continue watching" row on top, in the look's free space (filled in the background). */
    private View withWatchRow(String theme, View content, Essentials e) {
        if (WatchRow.place(theme) == null) return content;
        FrameLayout box = new FrameLayout(this);
        box.setClipChildren(false);
        box.addView(content, match());
        WatchRow.attach(this, theme, box, config.hide, e);
        return box;
    }

    private String noteKey() { return NoteCard.stamp(this) + "|" + new java.util.TreeSet<>(NotesStore.off(this)); }

    // ---------- top-left: clock, date, weather ----------
    private View buildClock() {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setBaselineAligned(true);
        TextClock time = new TextClock(this);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("HH:mm");
        time.setTextColor(Color.WHITE);
        Ui.size(time, 52);
        time.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        time.setIncludeFontPadding(false);
        timeRow.addView(time);
        ampm = new TextClock(this);
        ampm.setFormat12Hour("a");
        ampm.setFormat24Hour("");
        ampm.setTextColor(0xE6FFFFFF);
        Ui.size(ampm, 16);
        ampm.setAllCaps(true);
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = dp(8);
        timeRow.addView(ampm, alp);
        col.addView(timeRow);

        TextClock date = new TextClock(this);
        date.setFormat12Hour("EEEE d MMMM");
        date.setFormat24Hour("EEEE d MMMM");
        date.setAllCaps(true);
        date.setLetterSpacing(0.14f);
        date.setTextColor(0xE6FFFFFF);
        Ui.size(date, 16);
        date.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        dlp.topMargin = dp(4);
        col.addView(date, dlp);

        weather = new TextView(this);
        weather.setTextColor(0xD9FFFFFF);
        Ui.size(weather, 16);
        weather.setShadowLayer(dp(4), 0, 0, 0x66000000);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = dp(8);
        col.addView(weather, wlp);

        sources = new SourcesWidget(this, NEON, 13);
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.topMargin = dp(18);
        col.addView(sources, slp);
        return col;
    }

    // ---------- bottom: glass dock ----------
    private void buildDock() {
        // read before the rows go: removing the focused tile hands focus to the first view on screen (Search)
        boolean barHadFocus = ess != null && ess.hasFocus();
        dockRow.removeAllViews();
        dockItems.clear();
        // bar = screen minus its 52 dp side margins; row padding 14 dp each side; 4 dp margin each side of a cell
        float density = getResources().getDisplayMetrics().density;
        float inner = getResources().getDisplayMetrics().widthPixels / density - 2 * 52 - 2 * 14;
        int fit = Math.max(1, (int) (inner / (CELL_W + 8)));
        cellPx = dp(inner / fit - 8);
        PackageManager pm = getPackageManager();
        for (String pkg : config.apps) {
            if (config.hide.contains(pkg)) continue; // hidden with the hold-OK menu
            View item = appItem(pm, pkg);
            if (item != null) dockItems.add(item);
        }
        for (View v : dockItems) {
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(cellPx, ViewGroup.LayoutParams.WRAP_CONTENT);
            l.leftMargin = l.rightMargin = dp(4);
            dockRow.addView(v, l);
        }
        if (dockItems.isEmpty()) { if (ess.first() != null) ess.first().requestFocus(); return; } // no apps: the essentials
        View keep = dockItems.get(Math.min(focusIndex, dockItems.size() - 1));
        // the screen came back (or Google's home flashed up and M-o-nAr-c-h replaced it): if the essentials
        // had focus they keep it, and Down still returns to the app the bar was opened from
        if (barHadFocus && ess.first() != null && ess.bar.hasFocus()) ess.remember(keep);
        else keep.requestFocus();
    }

    private View appItem(PackageManager pm, String pkg) {
        Intent launch = Tiles.launchIntent(pm, pkg);
        if (launch == null) return null;
        String label;
        Bitmap logo = null;
        Drawable icon = null;
        try {
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            label = pm.getApplicationLabel(ai).toString();
            Drawable banner = null;
            if (!Logos.known(pkg)) { // the banner is only needed to work the logo out the first time
                if (launch.getComponent() != null) {
                    try { banner = pm.getActivityBanner(launch.getComponent()); } catch (Exception ignored) { }
                }
                if (banner == null) banner = pm.getApplicationBanner(ai);
            }
            Bitmap master = Banners.master(pm, launch, ai);
            logo = Logos.white(pkg, master, banner, dp(LOGO_W), dp(LOGO_H));
            // no clean white cut-out (photo or gradient banner): show the app's own banner, small
            if (logo == null) icon = master != null ? new Banners.Crisp(master) : pm.getApplicationIcon(ai);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        }
        final Intent intent = launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
        View item = dockItem(logo, icon, label, v -> Tiles.start(this, intent));
        AppMenuActivity.attach(item, pkg);
        return item;
    }

    private View dockItem(Bitmap logo, Drawable icon, String label, View.OnClickListener click) {
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER_HORIZONTAL);
        col.setClipChildren(false);

        FrameLayout box = new FrameLayout(this);
        // highlighted item: soft neon-blue ring with a faint glow and tint behind it
        GradientDrawable glow = new GradientDrawable();
        glow.setCornerRadius(dp(14));
        glow.setColor(0x1F6FD3FF);
        glow.setStroke(dp(6), 0x386FD3FF);
        GradientDrawable edge = new GradientDrawable();
        edge.setCornerRadius(dp(14));
        edge.setColor(Color.TRANSPARENT);
        edge.setStroke(dp(2), NEON);
        final android.graphics.drawable.LayerDrawable hi =
                new android.graphics.drawable.LayerDrawable(new Drawable[]{glow, edge});
        final ImageView iv = new ImageView(this);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (logo != null) {
            iv.setScaleType(ImageView.ScaleType.CENTER); // already shrunk to fit: no rescale, stays crisp
            iv.setImageBitmap(logo);
        } else {
            iv.setImageDrawable(icon);
        }
        if (logo != null) {
            box.addView(iv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT));
        } else {
            if (icon instanceof Banners.Crisp) {
                iv.setClipToOutline(true);
                iv.setOutlineProvider(new android.view.ViewOutlineProvider() {
                    @Override public void getOutline(View v, android.graphics.Outline o) {
                        o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(6));
                    }
                });
                box.addView(iv, new FrameLayout.LayoutParams(dp(LOGO_W + 8), dp((LOGO_W + 8) * 9 / 16f), Gravity.CENTER));
            } else {
                int s = icon instanceof Icons ? dp(26) : dp(40);
                box.addView(iv, new FrameLayout.LayoutParams(s, s, Gravity.CENTER));
            }
        }
        col.addView(box, new LinearLayout.LayoutParams(cellPx, dp(56)));

        TextView t = new TextView(this);
        t.setText(label);
        t.setTextColor(0xCCFFFFFF);
        Ui.size(t, 16);
        Ui.twoLines(t);
        t.setMinLines(2); // every cell two lines high, so the dock's items stay level
        t.setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
        LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
        tl.topMargin = dp(4);
        col.addView(t, tl);

        col.setFocusable(true);
        col.setClickable(true);
        col.setContentDescription(label);
        col.setOnClickListener(click);
        col.setOnFocusChangeListener((v, has) -> {
            box.setBackground(has ? hi : null);
            // white logos and the All-apps grid turn neon blue; colour banners and icons keep their colours
            if (logo != null || icon instanceof Icons) {
                if (has) iv.setColorFilter(NEON, android.graphics.PorterDuff.Mode.SRC_IN); else iv.clearColorFilter();
            }
            t.setTextColor(has ? NEON : 0xCCFFFFFF);
            v.animate().scaleX(has ? 1.06f : 1f).scaleY(has ? 1.06f : 1f).setDuration(120).start();
        });
        return col;
    }

    // ---------- lifecycle ----------
    @Override
    protected void onResume() {
        super.onResume();
        resumedNow = true;
        getSharedPreferences("state", MODE_PRIVATE).edit().putBoolean("home_visible", true).apply();
        LockJob.schedule(this);
        config = Config.load(this);
        if (!lookToBuild(config.theme, failedLook).equals(builtTheme)) { recreate(); return; } // theme changed: rebuild the screen
        if (builtNotes != null && !noteKey().equals(builtNotes)) { recreate(); return; } // notes changed
        if (atv != null) checkStamp(); // read off the main thread; rebuilds when it changed
        if (atv != null && !config.hide.equals(builtHide)) { recreate(); return; } // hidden / shown with the app menu // new apps/photos (no loop: the stamp only changes when files do)
        if (atv == null && cfgStamp() != builtCfgAt) { recreate(); return; } // Glass: settings changed (e.g. from the phone)

        if (ess != null) ess.refresh();
        WatchRow.refresh(this, builtTheme, config.hide); // something watched since: read again in the background
        // pushed notes and to-dos: refresh the card in place and show a short notice (home screen only)
        // (with a look, only once the stamp check knows no rebuild is coming: see checkStamp)
        if (atv == null) showPendingPopup();
        PushFeed.listener = (kind, text, who) -> {
            if (isFinishing() || isDestroyed()) return;
            // Slate sizes its hero title around the card, so the card appearing or going needs a rebuild there
            if ("slate".equals(look()) && NoteCard.shows(this, "slate") != builtCardShown) {
                pendingPopup = new String[]{kind, text, who};
                recreate();
                return;
            }
            NoteCard.refresh(this, look());
            builtNotes = noteKey();
            NoteCard.popup(this, look(), kind, text, who);
        };
        handler.removeCallbacks(midnight);
        handler.postDelayed(midnight, TodoStore.today() + 24 * 3600_000L + 60_000L - System.currentTimeMillis());
        if (atv == null) {
            if (sources != null) sources.update();
            ampm.setVisibility(DateFormat.is24HourFormat(this) ? View.GONE : View.VISIBLE);
            updateWallpaper(wallpaperDue(SystemClock.elapsedRealtime() - wallpaperAt, config.wallpaperMinutes));
            buildDock();
        } else dropKeptWallpaper();
        if (atv == null && (!config.city.equals(weatherCity) || SystemClock.elapsedRealtime() - weatherAt > (weatherOk ? WEATHER_EVERY_MS : retryAfter(weatherFails)))) {
            refreshWeather();
        }
        handler.removeCallbacks(tick);
        handler.postDelayed(tick, TICK_MS);
    }

    @Override
    protected void onStart() {
        super.onStart();
        android.content.IntentFilter f = new android.content.IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addDataScheme("package");
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(packages, f, android.content.Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(packages, f);
        WidgetSlot.start(this);
    }

    /**
     * Whether Android's memory warning {@code level} should empty the picture caches: when the TV runs low
     * (RUNNING_LOW, RUNNING_CRITICAL) or the home screen sits in the background, but not merely because an
     * app was opened (UI_HIDDEN), so Home stays quick to come back (pure, tested).
     */
    static boolean trims(int level) {
        return level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW
                && level != android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN;
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (!trims(level)) return;
        Banners.trim();
        Logos.clear();
        Posters.trim();
        if (atv != null) atv.trim();
    }

    @Override
    protected void onDestroy() {
        WidgetSlot.release(this, config);
        super.onDestroy();
    }

    @Override
    protected void onStop() {
        super.onStop();
        try { unregisterReceiver(packages); } catch (IllegalArgumentException ignored) { }
        WidgetSlot.stop(this);
    }

    @Override
    protected void onPause() {
        super.onPause();
        resumedNow = false;
        getSharedPreferences("state", MODE_PRIVATE).edit().putBoolean("home_visible", false).apply();
        handler.removeCallbacks(tick);
        handler.removeCallbacks(midnight);
        PushFeed.listener = null;
    }

    @Override
    public void onBackPressed() {
        // Home screen: Back has nowhere to go - except where a look uses it (Apple TV style: back up to the top row).
        if (ess != null && ess.onBack()) return;
        if (atv != null) atv.backToTop();
    }

    // ---------- wallpaper ----------
    /** Decodes wallpapers away from the screen's thread; one at a time, so a newer request simply comes next. */
    private static final java.util.concurrent.ExecutorService WALLPAPER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "wallpaper");
        t.setDaemon(true);
        return t;
    });
    /** Bumped by every wallpaper request; a decoded picture is shown only if no newer request came (main thread). */
    private int wallpaperAsk;
    /** A wallpaper is being prepared in the background; further requests wait for it (main thread). */
    private boolean wallpaperBusy;

    /** Whether a picture decoded for request {@code ask} may still be shown, {@code latest} being the newest (pure, tested). */
    static boolean stillWanted(int ask, int latest) { return ask == latest; }

    /** Whether the next wallpaper is due, {@code sinceShown} ms after the last one appeared (pure, tested). The
     *  picture appears a moment after the timer's tick (it is decoded in the background), so the next tick comes a
     *  little under the full time later: without the slack a 1-minute timer would change only every 2 minutes. */
    static boolean wallpaperDue(long sinceShown, int minutes) { return sinceShown > minutes * 60_000L - 5_000L; }

    /** The picture on screen, kept for the next Glass screen of this process (a look change, a note or a phone push
     *  rebuilds the screen): it shows at once, so a rebuilt screen never waits for a photo to be decoded. These are
     *  the same pictures the screen shows, no extra copy, and other looks let them go (main thread only). */
    private static Bitmap keptPic, keptBlur;
    private static String keptKey;

    /** Lets the kept picture go when a look without a wallpaper is on (8 MB at 1080p). */
    static void dropKeptWallpaper() { keptPic = null; keptBlur = null; keptKey = null; }

    private void updateWallpaper(boolean advance) {
        if (wallpaperBusy) return; // one at a time: the timer asks again on its next tick
        if (shownWallpaper == null && keptKey != null) {
            // a rebuilt screen: the picture from before straight away; the background only checks it is still the one
            showWallpaper(keptPic, keptBlur, keptKey);
            advance = false;
        }
        final boolean next = advance;
        final int ask = ++wallpaperAsk;
        final String shown = shownWallpaper;
        final android.content.Context app = getApplicationContext();
        final int w = screenW, h = screenH;
        Runnable work = () -> {
          try {
            List<File> files = Wallpapers.list(app);
            SharedPreferences prefs = app.getSharedPreferences("state", MODE_PRIVATE);
            int idx = prefs.getInt("wallpaper_index", 0);
            if (next && !files.isEmpty() && shown != null) idx = (idx + 1) % files.size();
            if (!files.isEmpty()) idx = idx % files.size();
            File f = files.isEmpty() ? null : files.get(idx);
            String key = f == null ? "builtin" : f.getPath() + ":" + f.lastModified();
            if (key.equals(shown)) return;
            Bitmap full = f == null ? null : Wallpapers.cover(f, w, h);
            if (full == null) {
                full = Wallpapers.fallback(w, h);
                key = "builtin";
            }
            final Bitmap pic = full, blur = Wallpapers.blur(full);
            final String k = key;
            final int at = idx;
            runOnUiThread(() -> {
                if (!stillWanted(ask, wallpaperAsk) || isFinishing() || isDestroyed()) return;
                prefs.edit().putInt("wallpaper_index", at).apply();
                showWallpaper(pic, blur, k);
            });
          } finally {
            runOnUiThread(() -> wallpaperBusy = false);
          }
        };
        // always in the background, the first picture too: decoding and blurring a photo on the main thread froze
        // Home for a moment on every rebuild. Only the very first screen after a restart waits for its picture.
        wallpaperBusy = true;
        WALLPAPER.execute(work);
    }

    private void showWallpaper(Bitmap full, Bitmap blur, String key) {
        BitmapDrawable next = new BitmapDrawable(getResources(), full);
        Drawable current = fadeFrom(wallpaper.getDrawable());
        if (current != null && shownWallpaper != null) {
            TransitionDrawable td = new TransitionDrawable(new Drawable[]{current, next});
            td.setCrossFadeEnabled(true);
            wallpaper.setImageDrawable(td);
            td.startTransition(900);
            // once the fade is over, show only the new picture so the old one can be freed (8 MB at 1080p)
            wallpaper.postDelayed(() -> { if (wallpaper.getDrawable() == td) wallpaper.setImageDrawable(next); }, 1000);
        } else {
            wallpaper.setImageDrawable(next);
        }
        dock.setBlur(blur);
        shownWallpaper = key;
        keptPic = full; keptBlur = blur; keptKey = key;
        wallpaperAt = SystemClock.elapsedRealtime();
    }

    /** What a new wallpaper fades from: the picture showing now, never an earlier cross-fade, which would keep
     *  every older full-screen picture in memory. */
    static Drawable fadeFrom(Drawable current) {
        if (current instanceof TransitionDrawable) {
            TransitionDrawable t = (TransitionDrawable) current;
            int n = t.getNumberOfLayers();
            if (n > 0) return t.getDrawable(n - 1);
        }
        return current;
    }

    // ---------- weather ----------
    /** How long to wait before trying the weather again after {@code fails} failures in a row: 1, 2, 4 ... 30 minutes
     *  (pure, tested), so an offline box or one without Wi-Fi location doesn't ask every minute. */
    static long retryAfter(int fails) {
        if (fails <= 0) return 0;
        return Math.min(60_000L << Math.min(fails - 1, 5), 30 * 60_000L);
    }

    private void weatherFailed() { weatherFails++; }

    private void refreshWeather() {
        if (!config.city.equals(weatherCity)) weatherFails = 0; // a new town: try it straight away
        final String city = config.city;
        final String units = config.units;
        weatherCity = city;
        weatherAt = SystemClock.elapsedRealtime();
        weatherOk = false;
        if (!city.isEmpty()) {
            fetchWeather(() -> Weather.fetch(city, units));
            return;
        }
        // No city configured: use the box's own (Wi-Fi based) location.
        Locator.get(this, loc -> {
            if (loc == null) {
                weatherFailed(); // try again later, waiting longer each time
                return;
            }
            fetchWeather(() -> Weather.fetchAt(loc.getLatitude(), loc.getLongitude(),
                    Locator.placeName(this, loc), units));
        });
    }

    /** Between onResume and onPause. Main thread only. */
    private boolean resumedNow;

    /** A pushed note's short notice, when one is waiting and this screen is showing and staying. */
    private void showPendingPopup() {
        if (pendingPopup == null || !resumedNow || isFinishing() || isDestroyed()) return;
        String[] p = pendingPopup;
        pendingPopup = null;
        NoteCard.popup(this, look(), p[0], p[1], p[2]);
    }

    /** Counts stamp checks, so only the newest one's answer counts. Main thread only. */
    private int stampAsk = 0;

    /**
     * Reads the rebuild stamp on a background thread: it asks the TV for apps, inputs and its Watch Next list,
     * which can be slow. When it changed, the screen rebuilds (on the main thread).
     */
    private void checkStamp() {
        final String built = atvStamp;
        final int ask = ++stampAsk;
        new Thread(() -> {
            String now;
            try { now = ThemeLayout.stamp(HomeActivity.this); } catch (RuntimeException | StackOverflowError | OutOfMemoryError e) { now = null; }
            final String n = now;
            handler.post(() -> {
                if (rebuildFor(!isFinishing() && !isDestroyed(), ask == stampAsk, built, atvStamp, n)) recreate();
                else if (ask == stampAsk) showPendingPopup(); // a rebuild would have lost it; the new screen shows it
            });
        }, "home-stamp").start();
    }

    /**
     * Whether a stamp read in the background should rebuild the screen: the screen is still there, this is the
     * newest check, the screen wasn't rebuilt meanwhile, and the stamp changed (pure, tested).
     */
    static boolean rebuildFor(boolean alive, boolean newest, String built, String current, String now) {
        return alive && newest && now != null && built != null && built.equals(current) && !now.equals(built);
    }

    private interface WeatherCall { String call() throws Exception; }

    private void fetchWeather(WeatherCall call) {
        new Thread(() -> {
            String text;
            try {
                text = call.call();
            } catch (Exception | StackOverflowError | OutOfMemoryError e) {
                text = null; // a bad answer must not take the home screen down
            }
            final String t = text;
            handler.post(() -> {
                if (t == null || t.isEmpty()) weatherFailed();
                else {
                    weatherFails = 0;
                    weatherOk = true;
                    weather.setText(t);
                    weather.setVisibility(View.VISIBLE);
                }
            });
        }, "weather").start();
    }

    // ---------- layout helpers ----------
    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }

    private static FrameLayout.LayoutParams lp(int width, int gravity, int l, int t, int r, int b) {
        FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT, gravity);
        p.setMargins(l, t, r, b);
        return p;
    }
}
