package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Update 78: a thin line that shows how far a page or a piece of work is. It glides between the real steps and leaves by itself when everything is there. */
@SuppressLint("ViewConstructor")
final class LoadLine extends View {
    private final Paint paint = Motion.paint(); private final RectF box = new RectF(); private final Motion.Loop loop = new Motion.Loop(this, this::advance);
    private final int color, track; private float want, shown, strength; private boolean on;

    /** @param track  the colour of the part that is still missing; 0 draws none */
    LoadLine(Context c, int color, int track) { super(c); this.color = color; this.track = track; setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }

    /** @param part  0..1; 1 fills the line and lets it go */
    void to(float part) {
        float p = MotionMath.clamp(part, 0f, 1f); if (!on && p >= 1f) return;
        if (!on) { on = true; shown = 0f; }
        want = Math.max(p, want < 1f ? want : 0f);
        if (Motion.off(getContext()) || !isAttachedToWindow()) { shown = want; strength = want < 1f ? 1f : 0f; if (want >= 1f) reset(); invalidate(); } else loop.start();
    }
    /** Something new begins: the line starts at its left end again. */
    void begin() { on = true; want = shown = 0f; to(0.04f); }
    private void reset() { on = false; want = shown = strength = 0f; }
    float shown() { return shown; }

    private boolean advance(float s) {
        shown += (want - shown) * (1f - (float) Math.exp(-11f * s)); if (Math.abs(want - shown) < 0.003f) shown = want;
        float goal = on && (want < 1f || shown < 1f) ? 1f : 0f; strength += Math.signum(goal - strength) * Math.min(Math.abs(goal - strength), s / 0.18f);
        if (goal == 0f && strength == 0f) { reset(); return false; }
        return shown != want || strength != goal;
    }
    @Override protected void onDetachedFromWindow() { loop.stop(); super.onDetachedFromWindow(); }
    @Override protected void onDraw(Canvas c) {
        if (strength <= 0f) return; float w = getWidth(), h = getHeight(), r = h / 2f;
        if (track != 0) { box.set(0, 0, w, h); paint.setColor(MotionMath.alpha(track, strength)); c.drawRoundRect(box, r, r, paint); }
        box.set(-r, 0, shown * w, h); paint.setColor(MotionMath.alpha(color, strength)); c.drawRoundRect(box, r, r, paint);
    }
}
