package com.home.tvlauncher;

import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.util.DisplayMetrics;
import android.util.TypedValue;

import java.io.InputStream;

/**
 * Sharp app banners at any tile size.
 *
 * Android hands launchers each banner scaled for the screen's density, then a tile shrinks or grows
 * it in one go. Apps that ship a huge banner (one streaming app ships 1920 x 1080 in the low-density folder, so
 * Android doubles it to 3840 x 2160) end up with jagged logo text when squeezed into a small tile,
 * and small banners look blocky on big cards.
 *
 * Here each banner is read once at its real pixel size (capped at MAX_W), and every tile draws a copy
 * shrunk in halving steps to exactly the tile's size, which keeps edges and text smooth.
 */
final class Banners {
    private static final int MAX_W = 760; // a little above the largest banner card (Sidebar, 720 px)

    private Banners() { }

    // Banners decoded once and kept: every Home press, look change and pushed note rebuilds the screen,
    // and decoding each app's banner again each time made Home slow to come back. The key includes the
    // app's install path, which changes when the app is updated, so a new banner is read then.
    // Nobody may recycle or draw into these bitmaps (they are shared).
    private static final android.util.LruCache<String, Bitmap> CACHE =
            new android.util.LruCache<String, Bitmap>((int) Math.min(Runtime.getRuntime().maxMemory() / 8, 48L << 20)) {
                @Override protected int sizeOf(String k, Bitmap b) { return b.getAllocationByteCount(); }
            };
    private static final java.util.Set<String> NONE = java.util.Collections.synchronizedSet(new java.util.HashSet<>());

    /** Lets go of every kept banner when the TV runs short of memory (they are read again when needed). */
    static void trim() { CACHE.evictAll(); }

    /** The app's banner as a bitmap at most MAX_W wide, or null if it has none or it can't be read. */
    static Bitmap master(PackageManager pm, Intent launch, ApplicationInfo ai) {
        String key = ai.packageName + "|" + (launch != null && launch.getComponent() != null
                ? launch.getComponent().getClassName() : "") + "|" + ai.sourceDir;
        Bitmap hit = CACHE.get(key);
        if (hit != null) return hit;
        if (NONE.contains(key)) return null;
        Bitmap b;
        try { b = decode(pm, launch, ai); } catch (IllegalStateException failed) { return null; } // try again next time
        if (b != null) CACHE.put(key, b); else NONE.add(key); // null here means the app really has no banner
        return b;
    }

    private static Bitmap decode(PackageManager pm, Intent launch, ApplicationInfo ai) {
        try {
            int id = 0;
            if (launch != null && launch.getComponent() != null) {
                try { id = pm.getActivityInfo(launch.getComponent(), 0).banner; } catch (Exception ignored) { }
            }
            if (id == 0) id = ai.banner;
            if (id == 0) return null;
            Resources r = pm.getResourcesForApplication(ai);
            TypedValue tv = new TypedValue();
            r.getValue(id, tv, true);
            String file = tv.string == null ? "" : tv.string.toString().toLowerCase();
            boolean raster = (file.endsWith(".png") || file.endsWith(".jpg") || file.endsWith(".jpeg") || file.endsWith(".webp"))
                    && !file.endsWith(".9.png");
            if (raster) {
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                try (InputStream in = r.openRawResource(id, tv)) { BitmapFactory.decodeStream(in, null, o); }
                if (o.outWidth > 0) {
                    int sample = 1;
                    while (o.outWidth / (sample * 2) >= MAX_W) sample *= 2;
                    BitmapFactory.Options d = new BitmapFactory.Options();
                    d.inSampleSize = sample;
                    Bitmap b;
                    try (InputStream in = r.openRawResource(id, tv)) { b = BitmapFactory.decodeStream(in, null, d); }
                    if (b != null) return shrink(b, Math.min(b.getWidth(), MAX_W),
                            Math.round(Math.min(b.getWidth(), MAX_W) * (float) b.getHeight() / b.getWidth()));
                }
            }
            // Vector, layer list, 9-patch...: draw it at the master size.
            Drawable dr = r.getDrawableForDensity(id, DisplayMetrics.DENSITY_XXXHIGH, null);
            if (dr == null) return null;
            int iw = dr.getIntrinsicWidth(), ih = dr.getIntrinsicHeight();
            int w = MAX_W, h = (iw > 0 && ih > 0) ? Math.round(MAX_W * (float) ih / iw) : MAX_W * 9 / 16;
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            dr.setBounds(0, 0, w, h);
            dr.draw(new Canvas(b));
            return b;
        } catch (Exception | OutOfMemoryError e) {
            throw new IllegalStateException(e); // a read error or no memory: not the same as "no banner"
        }
    }

    /** Scale to w x h, halving first while the bitmap is more than twice too big (one big squeeze makes jagged edges). */
    static Bitmap shrink(Bitmap b, int w, int h) {
        w = Math.max(1, w); h = Math.max(1, h);
        while (b.getWidth() >= w * 2 && b.getHeight() >= h * 2) {
            b = Bitmap.createScaledBitmap(b, b.getWidth() / 2, b.getHeight() / 2, true);
        }
        if (b.getWidth() != w || b.getHeight() != h) b = Bitmap.createScaledBitmap(b, w, h, true);
        return b;
    }

    /**
     * A drawable that fills whatever size its view gives it (centre-cropped, like CENTER_CROP) with a
     * copy of the master made for that size. It has no intrinsic size, so ImageView hands it the
     * view's own bounds instead of scaling it with a matrix. One per view: they share the master.
     */
    static final class Crisp extends Drawable {
        private final Bitmap master;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
        private Bitmap cache;
        private float radius;
        private android.graphics.BitmapShader shader;
        private Bitmap shaderFor;
        private final android.graphics.Matrix matrix = new android.graphics.Matrix();
        private final android.graphics.RectF rect = new android.graphics.RectF();

        Crisp(Bitmap master) { this.master = master; }

        /** Draw with rounded corners (px) instead of relying on the view's outline clip. */
        Crisp round(float r) { radius = r; invalidateSelf(); return this; }

        @Override public void draw(Canvas c) {
            Rect b = getBounds();
            int w = b.width(), h = b.height();
            if (w <= 0 || h <= 0) return;
            // Re-make the copy when the tile is bigger than it, or much smaller. While a tile grows
            // (Spotlight), make it with headroom so it isn't re-made on every animation frame.
            if (cache == null || w > cache.getWidth() || h > cache.getHeight() || cache.getWidth() > w * 1.7f) {
                boolean growing = cache != null && w > cache.getWidth();
                float k = growing ? 1.6f : 1f;
                cache = make(Math.round(w * k), Math.round(h * k));
            }
            if (cache == null) return;
            if (radius <= 0) { c.drawBitmap(cache, null, b, paint); return; }
            if (shaderFor != cache) {
                shader = new android.graphics.BitmapShader(cache, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP);
                shaderFor = cache;
            }
            matrix.setScale((float) w / cache.getWidth(), (float) h / cache.getHeight());
            matrix.postTranslate(b.left, b.top);
            shader.setLocalMatrix(matrix);
            paint.setShader(shader);
            rect.set(b);
            c.drawRoundRect(rect, radius, radius, paint);
            paint.setShader(null);
        }

        private Bitmap make(int w, int h) {
            try {
                // centre-crop the master to the tile's shape, then shrink in steps
                float target = (float) w / h, src = (float) master.getWidth() / master.getHeight();
                int cw = master.getWidth(), ch = master.getHeight();
                if (src > target) cw = Math.round(ch * target); else ch = Math.round(cw / target);
                Bitmap crop = (cw == master.getWidth() && ch == master.getHeight()) ? master
                        : Bitmap.createBitmap(master, (master.getWidth() - cw) / 2, (master.getHeight() - ch) / 2, cw, ch);
                return shrink(crop, w, h);
            } catch (Exception | OutOfMemoryError e) {
                return cache;
            }
        }

        @Override public void setAlpha(int alpha) { paint.setAlpha(alpha); invalidateSelf(); }
        @Override public void setColorFilter(ColorFilter cf) { paint.setColorFilter(cf); invalidateSelf(); }
        @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    }
}
