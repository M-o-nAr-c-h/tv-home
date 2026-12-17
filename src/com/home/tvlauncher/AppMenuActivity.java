package com.home.tvlauncher;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * The menu for one app, opened by holding OK on its tile: Hide from home (or Show on home), App info,
 * Uninstall, Cancel. Uninstall hands over to Android's own confirmation, so nothing is removed without a second OK.
 * Built-in apps can't be removed: their Uninstall row is shown greyed out.
 */
public class AppMenuActivity extends Activity {

    @Override
    public boolean dispatchKeyEvent(android.view.KeyEvent e) {
        android.view.View before = getCurrentFocus();
        return KeySound.after(this, e, before, super.dispatchKeyEvent(e));
    }
    private static final String EXTRA_PKG = "pkg";
    private static final int CARD = 0xFA14181F, LIST = 0xFF1A1F27,
            ON_SURFACE = 0xFFE3E6EC, ON_VARIANT = 0xFF9AA3B2, ON_ACCENT = 0xFF0A1B24;
    private int accent;
    private String pkg;

    /** Holding OK on this view opens the menu for the app (nothing for the Settings / All-apps tiles). */
    static void attach(View v, final String pkg) {
        if (pkg == null) return;
        v.setLongClickable(true);
        v.setOnLongClickListener(x -> {
            Context c = x.getContext();
            c.startActivity(new Intent(c, AppMenuActivity.class).putExtra(EXTRA_PKG, pkg));
            return true;
        });
    }

    private int dp(float v) { return Tiles.dp(this, v); }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        pkg = getIntent().getStringExtra(EXTRA_PKG);
        PackageManager pm = getPackageManager();
        ApplicationInfo ai;
        try { ai = pm.getApplicationInfo(pkg, 0); } catch (Exception e) { finish(); return; }
        accent = VolumeOverlay.accent(this);
        final boolean removable = (ai.flags & ApplicationInfo.FLAG_SYSTEM) == 0;
        final boolean hidden = Config.load(this).hide.contains(pkg);
        // home shows TV (leanback) apps only; phone-style apps in All apps can't be hidden from it
        final boolean onHome = hidden || (pm.getLeanbackLaunchIntentForPackage(pkg) != null
                && !"com.android.tv.settings".equals(pkg));
        String name = pm.getApplicationLabel(ai).toString();

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(0x99000000);
        root.setOnClickListener(v -> finish());

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20), dp(20), dp(20), dp(20));
        GradientDrawable cb = new GradientDrawable();
        cb.setCornerRadius(dp(32));
        cb.setColor(CARD);
        cb.setStroke(dp(1), 0x1FFFFFFF);
        card.setBackground(cb);
        card.setElevation(dp(16));
        card.setClipChildren(false);
        card.setClipToPadding(false);
        card.setClickable(true); // a click on the card itself must not fall through and close the menu

        // ---- header: the app's banner and name ----
        LinearLayout head = new LinearLayout(this);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout art = new FrameLayout(this);
        art.setClipToOutline(true);
        art.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(18)); }
        });
        art.setBackgroundColor(0xFF1C1F26);
        ImageView iv = new ImageView(this);
        Drawable banner = null;
        Intent launch = Tiles.launchIntent(pm, pkg);
        if (launch != null) {
            android.graphics.Bitmap m = Banners.master(pm, launch, ai);
            if (m != null) banner = new Banners.Crisp(m);
        }
        if (banner != null) {
            iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
            iv.setImageDrawable(banner);
            art.addView(iv, new FrameLayout.LayoutParams(-1, -1));
        } else {
            iv.setImageDrawable(pm.getApplicationIcon(ai));
            art.addView(iv, new FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER));
        }
        head.addView(art, new LinearLayout.LayoutParams(dp(128), dp(72)));
        LinearLayout names = new LinearLayout(this);
        names.setOrientation(LinearLayout.VERTICAL);
        TextView title = text(name, 22, Typeface.BOLD, ON_SURFACE);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        names.addView(title);
        names.addView(text(hidden ? "Hidden from home" : onHome ? "On your home screen" : "Not shown on home", 16, Typeface.NORMAL, ON_VARIANT));
        LinearLayout.LayoutParams nl = new LinearLayout.LayoutParams(0, -2, 1f);
        nl.leftMargin = dp(16);
        head.addView(names, nl);
        LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(-1, -2);
        hl.bottomMargin = dp(16);
        card.addView(head, hl);

        // ---- the grouped list ----
        // Uninstall can't be undone, so it is never the first or focused item: an extra OK press only hides the app
        View hide = !onHome ? null : item(hidden ? Icons.EYE : Icons.EYE_OFF, hidden ? "Show on home" : "Hide from home", null, 0, true, () -> {
            if (!setHidden(this, pkg, !hidden))
                android.widget.Toast.makeText(this, "Couldn't change M-o-nAr-c-h's settings file", android.widget.Toast.LENGTH_LONG).show();
            finish();
        });
        if (hide != null) card.addView(hide);
        View info = item(Icons.INFO, "App info", null, hide != null ? 1 : 0, true, () -> {
            Tiles.start(this, new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + pkg)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            finish();
        });
        card.addView(info);
        View uninstall = item(Icons.TRASH, "Uninstall", removable ? "Removes the app from this TV" : "Built in, can't be removed", 1, removable, () -> {
            Tiles.start(this, new Intent(Intent.ACTION_DELETE, Uri.parse("package:" + pkg)));
            finish();
        });
        card.addView(uninstall);
        card.addView(item(-1, "Cancel", null, 2, true, this::finish));

        root.addView(card, new FrameLayout.LayoutParams(dp(420), -2, Gravity.CENTER));
        setContentView(root);
        (hide != null ? hide : info).requestFocus();

        if (ThemeLayout.motion()) {
            card.setScaleX(0.92f); card.setScaleY(0.92f); card.setAlpha(0f);
            card.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(260)
                    .setInterpolator(new OvershootInterpolator(1.4f)).start();
        }
    }

    /** A row of the grouped list: outer corners round, inner ones small (Expressive lists). */
    private View item(int icon, String label, String note, int pos, boolean enabled, final Runnable action) {
        LinearLayout t = new LinearLayout(this);
        t.setOrientation(LinearLayout.HORIZONTAL);
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(16), 0, dp(16), 0);
        float big = dp(22), small = dp(5);
        float top = pos == 0 ? big : small, bottom = pos == 2 ? big : small;
        final GradientDrawable bg = new GradientDrawable();
        bg.setCornerRadii(new float[]{top, top, top, top, bottom, bottom, bottom, bottom});
        bg.setColor(LIST);
        t.setBackground(bg);
        final Icons ic = icon < 0 ? null : new Icons(icon, ON_VARIANT);
        ImageView iv = new ImageView(this);
        if (ic != null) iv.setImageDrawable(ic);
        t.addView(iv, new LinearLayout.LayoutParams(dp(18), dp(18)));
        LinearLayout texts = new LinearLayout(this);
        texts.setOrientation(LinearLayout.VERTICAL);
        final TextView name = text(label, 16, Typeface.NORMAL, ON_SURFACE);
        texts.addView(name);
        final TextView sub = note == null ? null : text(note, 16, Typeface.NORMAL, ON_VARIANT);
        if (sub != null) texts.addView(sub);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -2, 1f);
        np.leftMargin = dp(14);
        t.addView(texts, np);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(note == null ? 44 : 52));
        if (pos > 0) lp.topMargin = dp(3);
        t.setLayoutParams(lp);
        if (!enabled) { t.setAlpha(0.45f); return t; }

        t.setFocusable(true);
        t.setFocusableInTouchMode(true);
        t.setClickable(true);
        t.setContentDescription(label);
        t.setOnClickListener(v -> action.run());
        t.setOnFocusChangeListener((v, has) -> {
            bg.setColor(has ? accent : LIST);
            if (ic != null) ic.setColor(has ? ON_ACCENT : ON_VARIANT);
            name.setTextColor(has ? ON_ACCENT : ON_SURFACE);
            if (sub != null) sub.setTextColor(has ? ON_ACCENT : ON_VARIANT);
            boolean m = ThemeLayout.motion();
            float s = has ? (m ? 1.03f : 1.01f) : 1f;
            v.animate().scaleX(s).scaleY(s).setDuration(m ? 220 : 100)
                    .setInterpolator(has && m ? new OvershootInterpolator(1.6f) : new DecelerateInterpolator()).start();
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

    /**
     * Hide an app from the home screen (or show it again) by editing config.json's "hide" list.
     * Every other key in the file is kept as it is.
     */
    static boolean setHidden(Context c, String pkg, boolean hide) {
        return Config.edit(c, o -> {
            // only the hide list changes: the app's place ("apps" order) is kept, so it comes back where it was
            List<String> hidden = new ArrayList<>(Config.load(c).hide);
            hidden.remove(pkg);
            if (hide) hidden.add(pkg);
            o.put("hide", new JSONArray(hidden));
        });
    }
}
