package org.genesis.preview;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.os.SystemClock;
import android.view.View;
import android.widget.ImageView;

/**
 * Update 78, animation 5 for many small pictures: every place that waits for its picture shows the same light, so one
 * sweep seems to run over the whole grid. When a picture arrives, it is uncovered from left to right.
 */
final class Shimmer extends Drawable {
    private final Motion.Look look; private final float d, round; private final Paint paint = Motion.paint(), light = Motion.paint(), picture = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF(); private final Matrix place = new Matrix(); private final int[] at = new int[2]; private final long born = SystemClock.uptimeMillis(); private final boolean still;
    private LinearGradient band; private float bandWide; private Bitmap ready; private long arrived; private final Rect from = new Rect();

    private Shimmer(View v, Motion.Look look, float round) { this.look = look; d = v.getResources().getDisplayMetrics().density; this.round = round * d; still = Motion.off(v.getContext()); }

    /** The place is empty now and waits for its picture. @param round corners in dp */
    static void wait(ImageView v, Motion.Look look, float round) { v.setImageDrawable(new Shimmer(v, look, round)); }
    /** The picture has arrived. Shown at once when nobody had time to see the placeholder. */
    static void show(ImageView v, Bitmap b) {
        Drawable now = v.getDrawable();
        if (b != null && now instanceof Shimmer && !((Shimmer) now).still && v.isShown() && SystemClock.uptimeMillis() - ((Shimmer) now).born > 120 && v.getScaleType() == ImageView.ScaleType.CENTER_CROP) { Shimmer s = (Shimmer) now; s.ready = b; s.arrived = SystemClock.uptimeMillis(); s.invalidateSelf(); }
        else v.setImageBitmap(b);
    }

    @Override public void draw(Canvas c) {
        Rect r = getBounds(); float w = r.width(), h = r.height(); if (w <= 0 || h <= 0) return; long now = SystemClock.uptimeMillis();
        float gone = ready == null ? 0f : MotionMath.easeInOut((now - arrived) / 340f), edge = r.left + w * gone, seen = still ? 1f : MotionMath.part(now - born, 90, 210);
        if (ready != null) {
            if (gone >= 1f) { if (getCallback() instanceof ImageView) { final ImageView v = (ImageView) getCallback(); final Bitmap b = ready; v.post(() -> { if (v.getDrawable() == Shimmer.this) v.setImageBitmap(b); }); } edge = r.right; }
            float k = Math.max(w / ready.getWidth(), h / ready.getHeight()); int cw = Math.round(w / k), ch = Math.round(h / k), cl = (ready.getWidth() - cw) / 2, ct = (ready.getHeight() - ch) / 2; from.set(cl, ct, cl + cw, ct + ch);
            c.save(); c.clipRect(r.left, r.top, edge, r.bottom); c.drawBitmap(ready, from, r, picture); c.restore(); if (gone >= 1f) return;
        }
        box.set(r); c.save(); c.clipRect(edge, r.top, r.right, r.bottom); paint.setColor(MotionMath.alpha(MotionMath.mixColor(look.surface, look.light ? 0xFF000000 : 0xFFFFFFFF, 0.05f), seen)); c.drawRoundRect(box, round, round, paint); c.restore();
        if (still) return;
        // One light for all: its place depends on the clock and on where this picture stands on the screen.
        float screen = 411 * d, wide = 150 * d, left = 0; if (getCallback() instanceof View) { View v = (View) getCallback(); v.getLocationInWindow(at); left = at[0]; screen = Math.max(1, v.getRootView().getWidth()); }
        float t = (now % Math.round((MotionMath.Sweep.RUN + MotionMath.Sweep.REST) * 1000)) / 1000f / MotionMath.Sweep.RUN, x = ready != null ? edge : r.left - left + MotionMath.mix(-wide / 2, screen + wide / 2, t);
        if (t < 1f || ready != null) {
            if (band == null || bandWide != wide) { bandWide = wide; band = new LinearGradient(0, 0, wide, 0, new int[] {0x00FFFFFF, 0x24FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP); }
            place.setTranslate(x - wide / 2, 0); band.setLocalMatrix(place); light.setShader(band); light.setAlpha(Math.round(255 * seen)); c.drawRoundRect(box, round, round, light); invalidateSelf();
        } else scheduleSelf(this::invalidateSelf, now + 40);
        if (seen < 1f) invalidateSelf();
    }
    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter f) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
