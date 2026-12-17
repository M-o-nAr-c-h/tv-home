package com.home.tvlauncher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.widget.FrameLayout;

/**
 * "Frosted glass" panel: draws the part of a blurred copy of the wallpaper that sits behind it,
 * a light white tint and a thin border, clipped to rounded corners.
 */
final class GlassView extends FrameLayout {
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path clip = new Path();
    private final RectF bounds = new RectF();
    private final RectF dst = new RectF();
    private final int[] loc = new int[2];
    private final float radius;
    private Bitmap blur;

    GlassView(Context c, float radius) {
        super(c);
        this.radius = radius;
        setWillNotDraw(false);
        tint.setColor(0x40141C28);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(Tiles.dp(c, 1.2f));
        stroke.setColor(0x4DFFFFFF);
    }

    void setBlur(Bitmap b) {
        blur = b;
        invalidate();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        super.onSizeChanged(w, h, ow, oh);
        bounds.set(0, 0, w, h);
        clip.reset();
        clip.addRoundRect(bounds, radius, radius, Path.Direction.CW);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.save();
        c.clipPath(clip);
        if (blur != null) {
            getLocationInWindow(loc);
            int W = getRootView().getWidth(), H = getRootView().getHeight();
            dst.set(-loc[0], -loc[1], -loc[0] + W, -loc[1] + H);
            c.drawBitmap(blur, null, dst, bitmapPaint);
        }
        c.drawRect(bounds, tint);
        c.restore();
        float s = stroke.getStrokeWidth() / 2f;
        c.drawRoundRect(s, s, bounds.right - s, bounds.bottom - s, radius, radius, stroke);
    }
}
