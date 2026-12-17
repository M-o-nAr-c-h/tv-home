package com.home.tvlauncher;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Simple line icons drawn in code, or a look's own top-bar icon set (vector drawables). */
final class Icons extends Drawable {
    static final int WIFI = 0, GEAR = 1, GRID = 2, PAD = 3, SPEAKER = 4, MUTED = 5, ANTENNA = 6, HOME = 7, INPUT = 8,
            PICTURE = 9, BLUETOOTH = 10, LEAF = 11, MOON = 12, PALETTE = 13, BELL = 14,
            TRASH = 15, EYE_OFF = 16, INFO = 17, EYE = 18, SEARCH = 19,
            BOX = 20, PC = 21, DISC = 22, STICK = 23, SOUNDBAR = 24;

    private final int type;
    /** Line weight: 1 normal, below 1 thinner (Cinema), above 1 bolder (Big Tiles). Filled parts stay as they are. */
    float weight = 1f;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final android.graphics.Path path = new android.graphics.Path();
    /** A vector from the look's own icon set (res/drawable/ic_<set>_<name>.xml), drawn instead of the code icon. */
    private final Drawable vec;

    Icons(int type, int color) {
        this(null, null, type, color);
    }

    /**
     * The icon from a look's own set ("glass", "dock", ...; the ic_<set>_* drawables, all drawn for this project),
     * or the code-drawn one when the set is null or has no such icon.
     */
    Icons(android.content.Context ctx, String set, int type, int color) {
        this.type = type;
        p.setColor(color);
        p.setStrokeCap(Paint.Cap.ROUND);
        int id = set == null ? 0 : vector(set, type);
        vec = id == 0 ? null : ctx.getDrawable(id).mutate();
        if (vec != null) vec.setTint(color);
    }

    private static final String[] SETS = {"glass", "shelf", "dock", "cinema", "sidebar", "tiles", "expressive", "slate"};
    private static final int[][] SET_IDS = {
            {R.drawable.ic_glass_search, R.drawable.ic_glass_input, R.drawable.ic_glass_grid, R.drawable.ic_glass_wifi, R.drawable.ic_glass_gear},
            {R.drawable.ic_shelf_search, R.drawable.ic_shelf_input, R.drawable.ic_shelf_grid, R.drawable.ic_shelf_wifi, R.drawable.ic_shelf_gear},
            {R.drawable.ic_dock_search, R.drawable.ic_dock_input, R.drawable.ic_dock_grid, R.drawable.ic_dock_wifi, R.drawable.ic_dock_gear},
            {R.drawable.ic_cinema_search, R.drawable.ic_cinema_input, R.drawable.ic_cinema_grid, R.drawable.ic_cinema_wifi, R.drawable.ic_cinema_gear},
            {R.drawable.ic_sidebar_search, R.drawable.ic_sidebar_input, R.drawable.ic_sidebar_grid, R.drawable.ic_sidebar_wifi, R.drawable.ic_sidebar_gear},
            {R.drawable.ic_tiles_search, R.drawable.ic_tiles_input, R.drawable.ic_tiles_grid, R.drawable.ic_tiles_wifi, R.drawable.ic_tiles_gear},
            {R.drawable.ic_expressive_search, R.drawable.ic_expressive_input, R.drawable.ic_expressive_grid, R.drawable.ic_expressive_wifi, R.drawable.ic_expressive_gear},
            {R.drawable.ic_slate_search, R.drawable.ic_slate_input, R.drawable.ic_slate_grid, R.drawable.ic_slate_wifi, R.drawable.ic_slate_gear},
    };

    /** The set's drawable for this icon, or 0 (sets cover the top bar's five: search, inputs, all apps, Wi-Fi, settings). */
    static int vector(String set, int type) {
        int col = type == SEARCH ? 0 : type == INPUT ? 1 : type == GRID ? 2 : type == WIFI ? 3 : type == GEAR ? 4 : -1;
        if (col < 0) return 0;
        for (int i = 0; i < SETS.length; i++) if (SETS[i].equals(set)) return SET_IDS[i][col];
        return 0;
    }

    void setColor(int color) {
        p.setColor(color);
        if (vec != null) vec.setTint(color);
        invalidateSelf();
    }

    @Override
    public void draw(Canvas c) {
        Rect b = getBounds();
        if (vec != null) {
            vec.setBounds(b);
            vec.draw(c);
            return;
        }
        float w = b.width(), h = b.height(), x0 = b.left, y0 = b.top;
        float cx = x0 + w / 2f;
        switch (type) {
            case WIFI: {
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.085f));
                // sized to fill the same box as the other icons (it used to look a size smaller)
                float cy = y0 + h * 0.84f;
                for (float rad : new float[]{w * 0.21f, w * 0.39f, w * 0.57f}) {
                    r.set(cx - rad, cy - rad, cx + rad, cy + rad);
                    c.drawArc(r, -135, 90, false, p);
                }
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, cy, w * 0.07f, p);
                break;
            }
            case GEAR: {
                float cy = y0 + h / 2f;
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 8; i++) {
                    c.save();
                    c.rotate(i * 45f, cx, cy);
                    r.set(cx - w * 0.075f, cy - w * 0.46f, cx + w * 0.075f, cy - w * 0.25f);
                    c.drawRoundRect(r, w * 0.03f, w * 0.03f, p);
                    c.restore();
                }
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.13f));
                c.drawCircle(cx, cy, w * 0.25f, p);
                break;
            }
            case GRID: { // four rounded squares as outlines, in the same line style as the other icons
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.075f));
                float s = w * 0.34f, gap = w * 0.14f, start = x0 + (w - 2 * s - gap) / 2f;
                float top = y0 + (h - 2 * s - gap) / 2f;
                for (int i = 0; i < 2; i++) {
                    for (int j = 0; j < 2; j++) {
                        float left = start + j * (s + gap), t = top + i * (s + gap);
                        r.set(left, t, left + s, t + s);
                        c.drawRoundRect(r, s * 0.25f, s * 0.25f, p);
                    }
                }
                break;
            }
            case PAD: { // a game controller: rounded body, cross on the left, two buttons on the right
                float cy = y0 + h / 2f;
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.07f));
                r.set(x0 + w * 0.06f, cy - h * 0.26f, x0 + w * 0.94f, cy + h * 0.26f);
                c.drawRoundRect(r, h * 0.26f, h * 0.26f, p);
                float lx = x0 + w * 0.31f, arm = w * 0.09f;
                c.drawLine(lx - arm, cy, lx + arm, cy, p);
                c.drawLine(lx, cy - arm, lx, cy + arm, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(x0 + w * 0.63f, cy + h * 0.05f, w * 0.05f, p);
                c.drawCircle(x0 + w * 0.74f, cy - h * 0.06f, w * 0.05f, p);
                break;
            }
            case SPEAKER:
            case MUTED: { // speaker cone, then sound waves or a cross
                float cy = y0 + h / 2f;
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.moveTo(x0 + w * 0.10f, cy - h * 0.14f);
                path.lineTo(x0 + w * 0.26f, cy - h * 0.14f);
                path.lineTo(x0 + w * 0.48f, cy - h * 0.34f);
                path.lineTo(x0 + w * 0.48f, cy + h * 0.34f);
                path.lineTo(x0 + w * 0.26f, cy + h * 0.14f);
                path.lineTo(x0 + w * 0.10f, cy + h * 0.14f);
                path.close();
                c.drawPath(path, p);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.08f));
                if (type == SPEAKER) {
                    for (float rad : new float[]{w * 0.16f, w * 0.30f}) {
                        r.set(x0 + w * 0.50f - rad, cy - rad, x0 + w * 0.50f + rad, cy + rad);
                        c.drawArc(r, -45, 90, false, p);
                    }
                } else {
                    float mx = x0 + w * 0.76f, d = w * 0.13f;
                    c.drawLine(mx - d, cy - d, mx + d, cy + d, p);
                    c.drawLine(mx - d, cy + d, mx + d, cy - d, p);
                }
                break;
            }
            case ANTENNA: { // a small TV with rabbit ears
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.07f));
                r.set(x0 + w * 0.10f, y0 + h * 0.38f, x0 + w * 0.90f, y0 + h * 0.90f);
                c.drawRoundRect(r, w * 0.08f, w * 0.08f, p);
                c.drawLine(cx, y0 + h * 0.36f, x0 + w * 0.30f, y0 + h * 0.10f, p);
                c.drawLine(cx, y0 + h * 0.36f, x0 + w * 0.70f, y0 + h * 0.10f, p);
                break;
            }
            case HOME: { // house outline
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.08f));
                p.setStrokeJoin(Paint.Join.ROUND);
                path.reset();
                path.moveTo(x0 + w * 0.12f, y0 + h * 0.48f);
                path.lineTo(cx, y0 + h * 0.12f);
                path.lineTo(x0 + w * 0.88f, y0 + h * 0.48f);
                path.moveTo(x0 + w * 0.24f, y0 + h * 0.40f);
                path.lineTo(x0 + w * 0.24f, y0 + h * 0.88f);
                path.lineTo(x0 + w * 0.76f, y0 + h * 0.88f);
                path.lineTo(x0 + w * 0.76f, y0 + h * 0.40f);
                c.drawPath(path, p);
                break;
            }
            case SEARCH: { // a magnifier: a ring with a handle to the lower right
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.1f));
                float gx = x0 + w * 0.42f, gy = y0 + h * 0.42f, gr = w * 0.27f;
                c.drawCircle(gx, gy, gr, p);
                p.setStrokeWidth(weight * (w * 0.12f));
                c.drawLine(gx + gr * 0.72f, gy + gr * 0.72f, x0 + w * 0.88f, y0 + h * 0.88f, p);
                break;
            }
            case INPUT: { // a screen with an arrow coming in from the left (an input port)
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.07f));
                r.set(x0 + w * 0.26f, y0 + h * 0.18f, x0 + w * 0.92f, y0 + h * 0.74f);
                c.drawRoundRect(r, w * 0.07f, w * 0.07f, p);
                c.drawLine(x0 + w * 0.44f, y0 + h * 0.90f, x0 + w * 0.74f, y0 + h * 0.90f, p);
                float ay = y0 + h * 0.46f;
                c.drawLine(x0 + w * 0.06f, ay, x0 + w * 0.56f, ay, p);
                c.drawLine(x0 + w * 0.44f, ay - h * 0.11f, x0 + w * 0.56f, ay, p);
                c.drawLine(x0 + w * 0.44f, ay + h * 0.11f, x0 + w * 0.56f, ay, p);
                break;
            }
            case PICTURE: { // a framed picture: mountains and a sun
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.07f));
                p.setStrokeJoin(Paint.Join.ROUND);
                r.set(x0 + w * 0.08f, y0 + h * 0.18f, x0 + w * 0.92f, y0 + h * 0.82f);
                c.drawRoundRect(r, w * 0.08f, w * 0.08f, p);
                path.reset();
                path.moveTo(x0 + w * 0.16f, y0 + h * 0.74f);
                path.lineTo(x0 + w * 0.40f, y0 + h * 0.46f);
                path.lineTo(x0 + w * 0.58f, y0 + h * 0.64f);
                path.lineTo(x0 + w * 0.68f, y0 + h * 0.54f);
                path.lineTo(x0 + w * 0.84f, y0 + h * 0.74f);
                c.drawPath(path, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(x0 + w * 0.68f, y0 + h * 0.36f, w * 0.07f, p);
                break;
            }
            case BLUETOOTH: { // the rune
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.08f));
                p.setStrokeJoin(Paint.Join.ROUND);
                path.reset();
                path.moveTo(x0 + w * 0.28f, y0 + h * 0.30f);
                path.lineTo(x0 + w * 0.70f, y0 + h * 0.66f);
                path.lineTo(cx, y0 + h * 0.86f);
                path.lineTo(cx, y0 + h * 0.14f);
                path.lineTo(x0 + w * 0.70f, y0 + h * 0.34f);
                path.lineTo(x0 + w * 0.28f, y0 + h * 0.70f);
                c.drawPath(path, p);
                break;
            }
            case LEAF: { // a leaf with its middle vein
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.08f));
                path.reset();
                path.moveTo(x0 + w * 0.18f, y0 + h * 0.84f);
                path.cubicTo(x0 + w * 0.10f, y0 + h * 0.30f, x0 + w * 0.50f, y0 + h * 0.12f, x0 + w * 0.86f, y0 + h * 0.14f);
                path.cubicTo(x0 + w * 0.88f, y0 + h * 0.52f, x0 + w * 0.66f, y0 + h * 0.88f, x0 + w * 0.18f, y0 + h * 0.84f);
                c.drawPath(path, p);
                c.drawLine(x0 + w * 0.18f, y0 + h * 0.84f, x0 + w * 0.62f, y0 + h * 0.40f, p);
                break;
            }
            case MOON: { // a crescent
                p.setStyle(Paint.Style.FILL);
                path.reset();
                path.addCircle(x0 + w * 0.46f, y0 + h * 0.52f, w * 0.36f, android.graphics.Path.Direction.CW);
                android.graphics.Path cut = new android.graphics.Path();
                cut.addCircle(x0 + w * 0.66f, y0 + h * 0.36f, w * 0.30f, android.graphics.Path.Direction.CW);
                path.op(cut, android.graphics.Path.Op.DIFFERENCE);
                c.drawPath(path, p);
                break;
            }
            case PALETTE: { // four dots in a ring: the looks
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.07f));
                float cy = y0 + h / 2f;
                c.drawCircle(cx, cy, w * 0.40f, p);
                p.setStyle(Paint.Style.FILL);
                for (int i = 0; i < 4; i++) {
                    double a = Math.toRadians(-150 + i * 60);
                    c.drawCircle(cx + (float) Math.cos(a) * w * 0.20f, cy + (float) Math.sin(a) * w * 0.20f + h * 0.04f, w * 0.065f, p);
                }
                break;
            }
            case BELL: { // a bell
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.08f));
                p.setStrokeJoin(Paint.Join.ROUND);
                path.reset();
                path.moveTo(x0 + w * 0.18f, y0 + h * 0.74f);
                path.lineTo(x0 + w * 0.82f, y0 + h * 0.74f);
                path.lineTo(x0 + w * 0.72f, y0 + h * 0.60f);
                path.lineTo(x0 + w * 0.72f, y0 + h * 0.42f);
                path.cubicTo(x0 + w * 0.72f, y0 + h * 0.14f, x0 + w * 0.28f, y0 + h * 0.14f, x0 + w * 0.28f, y0 + h * 0.42f);
                path.lineTo(x0 + w * 0.28f, y0 + h * 0.60f);
                path.close();
                c.drawPath(path, p);
                c.drawLine(x0 + w * 0.42f, y0 + h * 0.88f, x0 + w * 0.58f, y0 + h * 0.88f, p);
                break;
            }
            case TRASH: { // a bin: lid with handle, body with two lines
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.08f));
                p.setStrokeJoin(Paint.Join.ROUND);
                c.drawLine(x0 + w * 0.16f, y0 + h * 0.26f, x0 + w * 0.84f, y0 + h * 0.26f, p);
                c.drawLine(x0 + w * 0.40f, y0 + h * 0.14f, x0 + w * 0.60f, y0 + h * 0.14f, p);
                path.reset();
                path.moveTo(x0 + w * 0.24f, y0 + h * 0.26f);
                path.lineTo(x0 + w * 0.30f, y0 + h * 0.86f);
                path.lineTo(x0 + w * 0.70f, y0 + h * 0.86f);
                path.lineTo(x0 + w * 0.76f, y0 + h * 0.26f);
                c.drawPath(path, p);
                c.drawLine(x0 + w * 0.43f, y0 + h * 0.42f, x0 + w * 0.43f, y0 + h * 0.70f, p);
                c.drawLine(x0 + w * 0.57f, y0 + h * 0.42f, x0 + w * 0.57f, y0 + h * 0.70f, p);
                break;
            }
            case EYE:
            case EYE_OFF: { // an eye; crossed out for "hide"
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.08f));
                float cy = y0 + h / 2f;
                path.reset();
                path.moveTo(x0 + w * 0.10f, cy);
                path.quadTo(cx, y0 + h * 0.08f, x0 + w * 0.90f, cy);
                path.quadTo(cx, y0 + h * 0.92f, x0 + w * 0.10f, cy);
                c.drawPath(path, p);
                c.drawCircle(cx, cy, w * 0.12f, p);
                if (type == EYE_OFF) c.drawLine(x0 + w * 0.18f, y0 + h * 0.84f, x0 + w * 0.82f, y0 + h * 0.16f, p);
                break;
            }
            case INFO: { // an "i" in a circle
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.08f));
                float cy = y0 + h / 2f;
                c.drawCircle(cx, cy, w * 0.38f, p);
                c.drawLine(cx, y0 + h * 0.46f, cx, y0 + h * 0.70f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(cx, y0 + h * 0.32f, w * 0.055f, p);
                break;
            }
            case BOX: { // a decoder: a flat box with a light and a vent
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.075f));
                r.set(x0 + w * 0.08f, y0 + h * 0.34f, x0 + w * 0.92f, y0 + h * 0.70f);
                c.drawRoundRect(r, w * 0.07f, w * 0.07f, p);
                c.drawLine(x0 + w * 0.50f, y0 + h * 0.52f, x0 + w * 0.76f, y0 + h * 0.52f, p);
                c.drawLine(x0 + w * 0.20f, y0 + h * 0.70f, x0 + w * 0.20f, y0 + h * 0.80f, p);
                c.drawLine(x0 + w * 0.80f, y0 + h * 0.70f, x0 + w * 0.80f, y0 + h * 0.80f, p);
                p.setStyle(Paint.Style.FILL);
                c.drawCircle(x0 + w * 0.26f, y0 + h * 0.52f, w * 0.05f, p);
                break;
            }
            case PC: { // a laptop: screen and base
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.075f));
                p.setStrokeJoin(Paint.Join.ROUND);
                r.set(x0 + w * 0.18f, y0 + h * 0.20f, x0 + w * 0.82f, y0 + h * 0.66f);
                c.drawRoundRect(r, w * 0.06f, w * 0.06f, p);
                c.drawLine(x0 + w * 0.06f, y0 + h * 0.80f, x0 + w * 0.94f, y0 + h * 0.80f, p);
                break;
            }
            case DISC: { // a disc with its hole
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.075f));
                float cy = y0 + h / 2f;
                c.drawCircle(cx, cy, w * 0.38f, p);
                c.drawCircle(cx, cy, w * 0.10f, p);
                r.set(cx - w * 0.25f, cy - w * 0.25f, cx + w * 0.25f, cy + w * 0.25f);
                c.drawArc(r, 200, 50, false, p);
                break;
            }
            case STICK: { // a streaming stick with its HDMI plug
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.075f));
                r.set(x0 + w * 0.12f, y0 + h * 0.36f, x0 + w * 0.68f, y0 + h * 0.64f);
                c.drawRoundRect(r, h * 0.12f, h * 0.12f, p);
                r.set(x0 + w * 0.68f, y0 + h * 0.43f, x0 + w * 0.88f, y0 + h * 0.57f);
                c.drawRect(r, p);
                break;
            }
            case SOUNDBAR: { // a long bar with speaker dots
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(weight * (w * 0.075f));
                r.set(x0 + w * 0.04f, y0 + h * 0.38f, x0 + w * 0.96f, y0 + h * 0.62f);
                c.drawRoundRect(r, h * 0.12f, h * 0.12f, p);
                p.setStyle(Paint.Style.FILL);
                for (float fx : new float[]{0.24f, 0.42f, 0.58f, 0.76f}) c.drawCircle(x0 + w * fx, y0 + h * 0.50f, w * 0.04f, p);
                break;
            }
        }
    }

    @Override public void setAlpha(int alpha) { p.setAlpha(alpha); if (vec != null) vec.setAlpha(alpha); }
    @Override public void setColorFilter(ColorFilter cf) { p.setColorFilter(cf); if (vec != null) vec.setColorFilter(cf); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
