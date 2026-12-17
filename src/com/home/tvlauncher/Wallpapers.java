package com.home.tvlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Wallpaper files: files/wallpapers/*.jpg|png|webp plus files/wallpaper.* (all rotate). */
final class Wallpapers {
    private Wallpapers() {}

    static List<File> list(Context c) {
        List<File> out = new ArrayList<>();
        File dir = new File(Config.dir(c), "wallpapers");
        File[] fs = dir.listFiles();
        if (fs != null) {
            Arrays.sort(fs);
            for (File f : fs) if (isImage(f)) out.add(f);
        }
        File single = Config.wallpaperFile(c);
        if (single != null) out.add(0, single);
        return out;
    }

    private static boolean isImage(File f) {
        String n = f.getName().toLowerCase();
        return f.isFile() && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp"));
    }

    /** Decodes and centre-crops an image to exactly W x H. */
    static Bitmap cover(File f, int W, int H) {
        try {
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            int sample = 1;
            while (o.outWidth / (sample * 2) >= W && o.outHeight / (sample * 2) >= H) sample *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = sample;
            Bitmap src = BitmapFactory.decodeFile(f.getPath(), o);
            if (src == null) return null;
            float scale = Math.max((float) W / src.getWidth(), (float) H / src.getHeight());
            int cw = Math.round(W / scale), ch = Math.round(H / scale);
            int sx = (src.getWidth() - cw) / 2, sy = (src.getHeight() - ch) / 2;
            Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
            new Canvas(out).drawBitmap(src, new Rect(sx, sy, sx + cw, sy + ch), new Rect(0, 0, W, H),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            src.recycle();
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    /** Built-in fallback: a dusk-sky gradient, so the glass dock still has something to blur. */
    static Bitmap fallback(int W, int H) {
        Bitmap out;
        try { out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); }
        catch (Throwable t) { W = 64; H = 36; out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); }
        GradientDrawable g = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{0xFF27365E, 0xFF5E4B7A, 0xFFB56A7E, 0xFFE3A586});
        g.setBounds(0, 0, W, H);
        g.draw(new Canvas(out));
        return out;
    }

    /** Cheap, strong blur: shrink a lot with filtering; drawn scaled up it looks frosted. */
    static Bitmap blur(Bitmap full) {
        try { return blurOrThrow(full); } catch (Throwable t) { return null; } // low memory: just no frosted glass
    }

    private static Bitmap blurOrThrow(Bitmap full) {
        int W = full.getWidth(), H = full.getHeight();
        Bitmap a = Bitmap.createScaledBitmap(full, Math.max(1, W / 4), Math.max(1, H / 4), true);
        Bitmap b = Bitmap.createScaledBitmap(a, Math.max(1, W / 12), Math.max(1, H / 12), true);
        Bitmap c = Bitmap.createScaledBitmap(b, Math.max(1, W / 32), Math.max(1, H / 32), true);
        a.recycle();
        b.recycle();
        return c;
    }
}
