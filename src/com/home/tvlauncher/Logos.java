package com.home.tvlauncher;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;

import java.util.HashMap;
import java.util.Map;

/**
 * Turns an app's colourful TV banner into a white logo on a transparent background:
 * the banner's background colour (most common colour along its border) becomes transparent,
 * everything that differs from it becomes white. The result is trimmed to the logo itself.
 */
final class Logos {
    private Logos() {}

    /** At most this many apps' logos are kept; the least recently used goes first. */
    static final int MAX_LOGOS = 128;

    /** Logo per app; a null value means "no clean cut-out", remembered too so it isn't worked out again. */
    private static final Map<String, Bitmap> CACHE = new java.util.LinkedHashMap<String, Bitmap>(32, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Bitmap> e) { return size() > MAX_LOGOS; }
    };

    /** Whether this app's logo (or that it has none) is already known, so its banner needn't be loaded. */
    static synchronized boolean known(String key) {
        CACHE.get(key); // counts as a use, so a logo on screen isn't the first to go
        return CACHE.containsKey(key);
    }

    /** Remembers a logo (or null: none); also used by the logic checks. */
    static synchronized void remember(String key, Bitmap logo) { CACHE.put(key, logo); }

    /** White logo from a banner, shrunk in smooth steps to fit maxW x maxH pixels. */
    static synchronized Bitmap white(String key, Bitmap master, Drawable banner, int maxW, int maxH) {
        if (CACHE.containsKey(key)) return CACHE.get(key);
        Bitmap src = master;
        if (src == null && banner != null) {
            src = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888);
            banner.setBounds(0, 0, 640, 360);
            banner.draw(new Canvas(src));
        }
        if (src == null) return null;
        Bitmap out = make(src);
        if (out != null) {
            float f = Math.min(1f, Math.min(maxW / (float) out.getWidth(), maxH / (float) out.getHeight()));
            int tw = Math.max(1, Math.round(out.getWidth() * f)), th = Math.max(1, Math.round(out.getHeight() * f));
            if (f < 1f) out = Banners.shrink(out, tw, th);
        }
        CACHE.put(key, out); // null too: a photo banner stays a photo banner until the app changes
        return out;
    }

    static synchronized void clear() { CACHE.clear(); }

    private static Bitmap make(Bitmap src) {
        final int w = src.getWidth(), h = src.getHeight();
        Bitmap b = src.copy(Bitmap.Config.ARGB_8888, true);
        int[] px = new int[w * h];
        b.getPixels(px, 0, w, 0, 0, w, h);

        // Background = average of the most common (quantised) colour on the border.
        Map<Integer, int[]> buckets = new HashMap<>();
        int bestKey = 0, bestCount = -1;
        for (int i = 0; i < w * h; i++) {
            int x = i % w, y = i / w;
            if (x > 2 && x < w - 3 && y > 2 && y < h - 3) continue;
            int p = px[i];
            int k = ((p >> 20) & 0xF) << 8 | ((p >> 12) & 0xF) << 4 | ((p >> 4) & 0xF);
            int[] acc = buckets.get(k);
            if (acc == null) { acc = new int[4]; buckets.put(k, acc); }
            acc[0] += (p >> 16) & 0xFF; acc[1] += (p >> 8) & 0xFF; acc[2] += p & 0xFF; acc[3]++;
            if (acc[3] > bestCount) { bestCount = acc[3]; bestKey = k; }
        }
        int[] bg = buckets.get(bestKey);
        int br = bg[0] / bg[3], bgG = bg[1] / bg[3], bb = bg[2] / bg[3];

        // A photo or strong gradient behind the logo (Disney+): edge colours stray far from one
        // background colour. Then the background at each spot is taken from that row's left and right
        // ends (blended across), and only what is clearly brighter than it counts as logo.
        long spread = 0, n = 0;
        for (int i = 0; i < w * h; i++) {
            int x = i % w, y = i / w;
            if (x > 2 && x < w - 3 && y > 2 && y < h - 3) continue;
            int p = px[i];
            int dr = ((p >> 16) & 0xFF) - br, dg = ((p >> 8) & 0xFF) - bgG, db = (p & 0xFF) - bb;
            spread += (long) Math.sqrt(dr * dr + dg * dg + db * db); n++;
        }
        final boolean gradient = spread / n > 50;
        float[] rowL = new float[h], rowR = new float[h];
        if (gradient) for (int y = 0; y < h; y++) {
            float l = 0, r = 0;
            for (int x = 0; x < 4; x++) { l += lum(px[y * w + x]); r += lum(px[y * w + w - 1 - x]); }
            rowL[y] = l / 4; rowR[y] = r / 4;
        }

        // How far the logo's own colour is from the background: the typical distance of clearly-logo
        // pixels. Edge pixels are a blend of the two, so their share of that distance is how much of
        // the pixel is logo. Using it as the opacity keeps the banner's smooth (anti-aliased) edges
        // instead of turning every part-covered pixel solid white, which made letters fat and ragged.
        float[] dists = new float[w * h];
        int[] hist = new int[443];
        for (int i = 0; i < w * h; i++) {
            int p = px[i];
            if (gradient) {
                int x = i % w, y = i / w;
                float t = x / (float) (w - 1);
                float bgLum = rowL[y] + (rowR[y] - rowL[y]) * t;
                dists[i] = Math.min(442f, Math.max(0f, lum(p) - bgLum) * 1.5f);
            } else {
                int dr = ((p >> 16) & 0xFF) - br, dg = ((p >> 8) & 0xFF) - bgG, db = (p & 0xFF) - bb;
                dists[i] = (float) Math.sqrt(dr * dr + dg * dg + db * db);
            }
            if (dists[i] > 60) hist[(int) dists[i]]++;
        }
        int logoPx = 0;
        for (int v : hist) logoPx += v;
        float full = 120;
        for (int d = 442, seen = 0; d > 60 && logoPx > 0; d--) {
            seen += hist[d];
            if (seen >= logoPx / 2) { full = d; break; } // median of the logo pixels
        }
        // below the floor it's background: jpeg noise, or a soft gradient (Stremio, Apple TV), measured
        // as the 97th-percentile distance of the banner's own border pixels
        int[] edgeHist = new int[443];
        int edgeN = 0;
        for (int i = 0; i < w * h; i++) {
            int x = i % w, y = i / w;
            if (x > 2 && x < w - 3 && y > 2 && y < h - 3) continue;
            edgeHist[(int) dists[i]]++; edgeN++;
        }
        float edgeTop = 0;
        for (int d = 0, seen = 0; d < 443; d++) { seen += edgeHist[d]; if (seen >= edgeN * 97 / 100) { edgeTop = d; break; } }
        float floorV = Math.min(Math.max(18, edgeTop + 8), full - 40);
        if (gradient) floorV = Math.max(floorV, Math.min(70, full - 40)); // keep a soft glow in the picture out
        final float floor = floorV;

        int minX = w, minY = h, maxX = -1, maxY = -1;
        for (int i = 0; i < w * h; i++) {
            int p = px[i];
            int a0 = (p >>> 24);
            int a = (int) Math.max(0, Math.min(255, (dists[i] - floor) * 255 / (full - floor)));
            a = a * a0 / 255;
            px[i] = (a << 24) | 0xFFFFFF;
            if (a > 40) {
                int x = i % w, y = i / w;
                if (x < minX) minX = x; if (x > maxX) maxX = x;
                if (y < minY) minY = y; if (y > maxY) maxY = y;
            }
        }
        if (maxX < 0) return null; // nothing stood out: let the caller fall back
        // a logo is mostly gaps; a solid white block means a photo banner, so use the icon instead
        long solid = 0;
        for (int y = minY; y <= maxY; y++) for (int x = minX; x <= maxX; x++) if ((px[y * w + x] >>> 24) > 200) solid++;
        if (solid > 0.55 * (maxX - minX + 1) * (maxY - minY + 1)) return null;
        b.setHasAlpha(true); // a copy of an opaque jpg banner would otherwise ignore the cut-out
        b.setPixels(px, 0, w, 0, 0, w, h);
        int pad = 2;
        minX = Math.max(0, minX - pad); minY = Math.max(0, minY - pad);
        maxX = Math.min(w - 1, maxX + pad); maxY = Math.min(h - 1, maxY + pad);
        return Bitmap.createBitmap(b, minX, minY, maxX - minX + 1, maxY - minY + 1);
    }

    private static float lum(int p) {
        return 0.299f * ((p >> 16) & 0xFF) + 0.587f * ((p >> 8) & 0xFF) + 0.114f * (p & 0xFF);
    }
}
