package org.genesis.preview;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** Update 38: a small coloured face that shows at a glance what GENESIS is doing. Drawn here, no picture files. */
final class Face extends Drawable {
    static final int HAPPY = 0, SMILE = 1, NEUTRAL = 2, SAD = 3, SURPRISED = 4, ANGRY = 5;
    /** Green ready, blue occupied, grey locked, orange problem, violet updating, red error. */
    static final int[] COLOR = {0xFF3DDC84, 0xFF5AA9FF, 0xFF9A9AA8, 0xFFFFA83D, 0xFFB388FF, 0xFFFF5A5F};
    private final int mood;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ink = new Paint(Paint.ANTI_ALIAS_FLAG), line = new Paint(Paint.ANTI_ALIAS_FLAG);

    Face(int mood) {
        this.mood = mood < 0 || mood > 5 ? NEUTRAL : mood;
        fill.setColor(COLOR[this.mood]);
        ink.setColor(0xFF14121C);
        line.setColor(0xFF14121C); line.setStyle(Paint.Style.STROKE); line.setStrokeCap(Paint.Cap.ROUND); line.setStrokeJoin(Paint.Join.ROUND);
    }

    /** Which face fits the state; the order is the order of urgency. */
    static int mood(boolean error, boolean problem, boolean updating, boolean busy, boolean locked) {
        return error ? ANGRY : problem ? SAD : updating ? SURPRISED : busy ? SMILE : locked ? NEUTRAL : HAPPY;
    }

    @Override public void draw(Canvas c) {
        RectF b = new RectF(getBounds());
        float s = Math.min(b.width(), b.height()), cx = b.centerX(), cy = b.centerY(), r = s / 2f;
        c.drawCircle(cx, cy, r, fill);
        line.setStrokeWidth(s * 0.075f);
        float ex = s * 0.17f, ey = cy - s * 0.10f, er = s * 0.065f;
        c.drawCircle(cx - ex, ey, er, ink); c.drawCircle(cx + ex, ey, er, ink);
        float my = cy + s * 0.17f, mw = s * 0.20f;
        Path p = new Path();
        switch (mood) {
            case HAPPY: // open laughing mouth
                p.moveTo(cx - mw, my - s * 0.05f); p.quadTo(cx, my + s * 0.30f, cx + mw, my - s * 0.05f); p.close(); c.drawPath(p, ink); break;
            case SMILE:
                p.moveTo(cx - mw, my - s * 0.02f); p.quadTo(cx, my + s * 0.16f, cx + mw, my - s * 0.02f); c.drawPath(p, line); break;
            case SAD:
                p.moveTo(cx - mw, my + s * 0.08f); p.quadTo(cx, my - s * 0.10f, cx + mw, my + s * 0.08f); c.drawPath(p, line); break;
            case SURPRISED:
                c.drawOval(new RectF(cx - s * 0.07f, my - s * 0.07f, cx + s * 0.07f, my + s * 0.11f), ink);
                c.drawLine(cx - ex - er, ey - s * 0.15f, cx - ex + er, ey - s * 0.17f, line); c.drawLine(cx + ex - er, ey - s * 0.17f, cx + ex + er, ey - s * 0.15f, line); break;
            case ANGRY:
                c.drawLine(cx - mw * 0.8f, my + s * 0.03f, cx + mw * 0.8f, my + s * 0.03f, line);
                c.drawLine(cx - ex - er * 1.6f, ey - s * 0.17f, cx - ex + er * 1.4f, ey - s * 0.08f, line); c.drawLine(cx + ex + er * 1.6f, ey - s * 0.17f, cx + ex - er * 1.4f, ey - s * 0.08f, line); break;
            default:
                c.drawLine(cx - mw * 0.8f, my + s * 0.03f, cx + mw * 0.8f, my + s * 0.03f, line);
        }
    }
    @Override public void setAlpha(int a) { fill.setAlpha(a); }
    @Override public void setColorFilter(ColorFilter f) { fill.setColorFilter(f); }
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
