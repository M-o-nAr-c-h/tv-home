package com.home.tvlauncher;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.service.dreams.DreamService;
import android.text.format.DateFormat;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/**
 * M-o-nAr-c-h screensaver: the M-o-nAr-c-h wallpapers, slowly zooming and cross-fading, with the clock,
 * date and weather placed well inside the screen edges so a TV that crops the picture
 * (overscan) can't cut them off. The clock block drifts slightly every minute against burn-in.
 */
public class TvHomeDream extends DreamService {
    private static final long PHOTO_MS = 45_000L;
    private static final float SAFE_X = 0.09f, SAFE_Y = 0.12f; // fraction of the screen kept clear at the edges

    private final Handler handler = new Handler(Looper.getMainLooper());
    private ImageView front, back;
    private LinearLayout clockBlock;
    private TextView weather;
    private TextClock ampm;
    private List<File> files;
    private int index;
    private int W, H;
    private int drift;
    /** Photos are decoded here, never on the main thread, so the fade and the slow zoom don't stutter. */
    private static final java.util.concurrent.ExecutorService DECODE = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "dream-photo");
        t.setDaemon(true);
        return t;
    });
    /** Bumped when the screensaver stops: a photo still being decoded then is dropped, not shown (main thread). */
    private int dreamRun;

    private final Runnable nextPhoto = new Runnable() {
        @Override public void run() {
            showNext();
            handler.postDelayed(this, PHOTO_MS);
        }
    };

    /** When the weather last arrived (elapsedRealtime), 0 = not yet. Main thread. */
    private long weatherOkAt = 0;

    private final Runnable minuteTick = new Runnable() {
        @Override public void run() {
            // Small drift (max ~2% of the screen) so nothing stays on the same pixels for hours.
            drift = (drift + 1) % 8;
            float dx = (float) Math.sin(drift * Math.PI / 4) * W * 0.02f;
            float dy = (float) Math.cos(drift * Math.PI / 4) * H * 0.015f;
            clockBlock.animate().translationX(dx).translationY(dy).setDuration(4000).start();
            // roughly every 4 minutes until it succeeds, then every 30 minutes
            if (drift % 4 == 0 && (weatherOkAt == 0 || android.os.SystemClock.elapsedRealtime() - weatherOkAt > 30 * 60_000L)) refreshWeather();
            handler.postDelayed(this, 60_000L);
        }
    };

    private int sp(float v) {
        return (int) TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
    }

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        setInteractive(false);
        setFullscreen(true);
        setScreenBright(true);

        DisplayMetrics dm = getResources().getDisplayMetrics();
        W = Math.max(dm.widthPixels, dm.heightPixels);
        H = Math.min(dm.widthPixels, dm.heightPixels);

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.BLACK);
        FrameLayout photos = new FrameLayout(this);
        back = photoView();
        front = photoView();
        photos.addView(back, match());
        photos.addView(front, match());
        root.addView(photos, match());

        View shade = new View(this);
        shade.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                new int[]{0x99000000, 0x33000000, 0x00000000}));
        root.addView(shade, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, (int) (H * 0.55f), Gravity.BOTTOM));

        clockBlock = new LinearLayout(this);
        clockBlock.setOrientation(LinearLayout.VERTICAL);

        LinearLayout timeRow = new LinearLayout(this);
        timeRow.setOrientation(LinearLayout.HORIZONTAL);
        timeRow.setBaselineAligned(true);
        TextClock time = new TextClock(this);
        time.setFormat12Hour("h:mm");
        time.setFormat24Hour("HH:mm");
        styled(time, 84, Color.WHITE, "sans-serif-light");
        time.setIncludeFontPadding(false);
        timeRow.addView(time);
        ampm = new TextClock(this);
        ampm.setFormat12Hour("a");
        ampm.setFormat24Hour("");
        ampm.setAllCaps(true);
        styled(ampm, 22, 0xE6FFFFFF, "sans-serif");
        LinearLayout.LayoutParams alp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        alp.leftMargin = sp(10);
        timeRow.addView(ampm, alp);
        clockBlock.addView(timeRow);

        TextClock date = new TextClock(this);
        date.setFormat12Hour("EEEE d MMMM");
        date.setFormat24Hour("EEEE d MMMM");
        date.setAllCaps(true);
        date.setLetterSpacing(0.14f);
        styled(date, 16, 0xE6FFFFFF, "sans-serif-medium");
        clockBlock.addView(date);

        weather = new TextView(this);
        styled(weather, 18, 0xD9FFFFFF, "sans-serif");
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        wlp.topMargin = sp(10);
        clockBlock.addView(weather, wlp);

        FrameLayout.LayoutParams clp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START);
        clp.leftMargin = (int) (W * SAFE_X);
        clp.bottomMargin = (int) (H * SAFE_Y);
        root.addView(clockBlock, clp);

        setContentView(root);
    }

    private ImageView photoView() {
        ImageView v = new ImageView(this);
        v.setScaleType(ImageView.ScaleType.FIT_XY);
        return v;
    }

    private void styled(TextView t, float size, int color, String family) {
        t.setTextColor(color);
        Ui.size(t, size);
        t.setTypeface(Typeface.create(family, Typeface.NORMAL));
        t.setShadowLayer(sp(6), 0, sp(1), 0x80000000);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        ampm.setVisibility(DateFormat.is24HourFormat(this) ? View.GONE : View.VISIBLE);
        files = Wallpapers.list(this);
        index = getSharedPreferences("state", MODE_PRIVATE).getInt("wallpaper_index", 0);
        weather.setVisibility(View.GONE);
        showNext();
        handler.postDelayed(nextPhoto, PHOTO_MS);
        handler.postDelayed(minuteTick, 60_000L);
        refreshWeather();
    }

    @Override
    public void onDreamingStopped() {
        dreamRun++;
        handler.removeCallbacksAndMessages(null);
        super.onDreamingStopped();
    }

    /** Whether a photo decoded during run {@code asked} may still be shown, {@code now} being the current run (pure, tested). */
    static boolean stillDreaming(int asked, int now) { return asked == now; }

    private void showNext() {
        final List<File> list = files;
        if (list != null && !list.isEmpty()) index = (index + 1) % list.size();
        final int at = index, w = W, h = H, run = dreamRun;
        DECODE.execute(() -> {
            Bitmap b = list == null || list.isEmpty() ? null : Wallpapers.cover(list.get(at), w, h);
            if (b == null) b = Wallpapers.fallback(w, h);
            final Bitmap bmp = b;
            handler.post(() -> { if (stillDreaming(run, dreamRun)) swapIn(bmp, at); });
        });
    }

    private void swapIn(Bitmap bmp, int at) {
        // Swap: the old front fades out, the new photo fades in and slowly zooms (Ken Burns).
        ImageView incoming = back;
        back = front;
        front = incoming;
        incoming.setImageBitmap(bmp);
        incoming.bringToFront(); // within the photo layer only; shading and clock stay on top
        incoming.setAlpha(0f);
        incoming.setScaleX(1f);
        incoming.setScaleY(1f);
        incoming.setPivotX(at % 2 == 0 ? W * 0.3f : W * 0.7f);
        incoming.setPivotY(H * 0.5f);
        incoming.animate().alpha(1f).setDuration(2500).start();
        incoming.animate().scaleX(1.08f).scaleY(1.08f).setDuration(PHOTO_MS + 3000).start();
    }

    private void refreshWeather() {
        Config c = Config.load(this);
        if (!c.city.isEmpty()) {
            fetch(() -> Weather.fetch(c.city, c.units));
        } else {
            Locator.get(this, loc -> {
                if (loc != null) fetch(() -> Weather.fetchAt(loc.getLatitude(), loc.getLongitude(),
                        Locator.placeName(this, loc), c.units));
            });
        }
    }

    private interface Call { String run() throws Exception; }

    private void fetch(Call call) {
        new Thread(() -> {
            String t;
            try { t = call.run(); } catch (Exception | StackOverflowError | OutOfMemoryError e) { t = null; }
            final String text = t;
            handler.post(() -> {
                if (text != null && !text.isEmpty()) {
                    weatherOkAt = android.os.SystemClock.elapsedRealtime();
                    weather.setText(text);
                    weather.setVisibility(View.VISIBLE);
                }
            });
        }, "dream-weather").start();
    }

    private static FrameLayout.LayoutParams match() {
        return new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
    }
}
