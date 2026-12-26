package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;
import android.widget.FrameLayout;

/**
 * Update 78, animation 5: while something loads, its place already shows the shape of what will stand there. A soft
 * light sweeps across; when the content is ready the next sweep uncovers it from left to right. Content that is there
 * within a tenth of a second is simply shown, so nothing ever flickers, and nobody has to wait for the animation.
 */
@SuppressLint("ViewConstructor")
final class SkeletonFrame extends FrameLayout {
    /** Rows with a square picture and two lines; tiles side by side; a card with a large picture; only lines of text; low rows with one line. */
    static final int LIST = 0, TILES = 1, CARD = 2, TEXT = 3, ROWS = 4;
    private final MotionMath.Sweep sweep = new MotionMath.Sweep();
    private final Motion.Loop loop = new Motion.Loop(this, this::advance);
    private final Paint paint = Motion.paint(), light = Motion.paint(); private final RectF box = new RectF(); private final Matrix place = new Matrix();
    private final float d; private final int kind, count, columns, card, bone; private boolean ready, still; private LinearGradient band; private float bandWide, high, side, round, apart, below;

    SkeletonFrame(Context c, Motion.Look look, int kind, int count) { this(c, look, kind, count, 3); }
    SkeletonFrame(Context c, Motion.Look look, int kind, int count, int columns) {
        super(c);
        this.kind = kind; this.count = Math.max(1, count); this.columns = Math.max(1, columns); d = c.getResources().getDisplayMetrics().density;
        card = look.surface; bone = MotionMath.mixColor(look.surface, look.light ? 0xFF000000 : 0xFFFFFFFF, look.light ? 0.09f : 0.1f);
        setWillNotDraw(false); setContentDescription(Lang.t("Loading", "Lädt")); still = Motion.off(c);
        light.setStyle(Paint.Style.FILL);
    }

    /**
     * Rows like those of a plain list, without a card behind them: {@code high} from one row to the next and a picture of {@code side} with corners of {@code round} in it, all in dp.
     * They stand exactly where the real rows will stand, so nothing moves when those uncover.
     */
    SkeletonFrame plain(float high, float side, float round) { this.high = high * d; this.side = side * d; this.round = round * d; return this; }

    /** Tiles with two short lines under each picture: {@code gap} dp between them, corners of {@code round} dp, and {@code below} pixels from one picture down to the next (it depends on the size of the writing). */
    SkeletonFrame lined(float gap, float below, float round) { apart = gap * d; this.below = below; this.round = round * d; return this; }

    /** Places the finished content. May be called from the user-interface thread at any time, also before the frame is on screen. */
    void show(View content) {
        if (ready) return; ready = true;
        leave(content); addView(content, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
        setContentDescription(null); sweep.ready(); if (still || !isShown()) sweep.reveal = MotionMath.Sweep.REVEAL;
        if (!sweep.finished()) loop.start(); requestLayout(); invalidate();
    }
    private static void leave(View v) { if (v.getParent() instanceof android.view.ViewGroup) ((android.view.ViewGroup) v.getParent()).removeView(v); }
    boolean loading() { return !ready; }

    private boolean advance(float s) {
        sweep.step(s);
        if (sweep.finished()) { requestLayout(); return false; }
        return !still && (isShown() || ready);
    }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (!sweep.finished() && !still) loop.start(); if (still) { sweep.time = 1f; sweep.shown = 1f + MotionMath.Sweep.RUN; } }
    @Override protected void onDetachedFromWindow() { loop.stop(); super.onDetachedFromWindow(); }
    @Override public void onVisibilityAggregated(boolean seen) { super.onVisibilityAggregated(seen); if (loop == null) return; if (!seen) loop.stop(); else if (!sweep.finished() && !still) loop.start(); }

    private float tile(float w) { return (w - (columns - 1) * between()) / columns; }
    private float between() { return below > 0f ? apart : 8 * d; }
    /** From one row to the next. */
    private float unit() { return high > 0f ? high : kind == LIST ? 76 * d : kind == ROWS ? 60 * d : kind == CARD ? 214 * d : kind == TEXT ? 26 * d : tile(getMeasuredWidth()) + (below > 0f ? below : 8 * d); }
    private int bones() { return Math.round(kind == TILES ? ((count + columns - 1) / columns) * unit() : count * unit()); }
    @Override protected void onMeasure(int w, int h) {
        super.onMeasure(w, h);
        if (sweep.finished()) return;
        int wide = MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED ? getMeasuredWidth() : MeasureSpec.getSize(w);
        setMeasuredDimension(wide, getMeasuredHeight());
        setMeasuredDimension(wide, resolveSize(Math.max(getMeasuredHeight(), bones()), h));
    }

    @Override protected void dispatchDraw(Canvas c) {
        if (sweep.finished()) { super.dispatchDraw(c); return; }
        float w = getWidth(), h = getHeight(), edge = sweep.uncovered() * w, strength = sweep.revealing() ? 1f : sweep.strength();
        if (ready && edge > 0f) { c.save(); c.clipRect(0, 0, edge, h); super.dispatchDraw(c); c.restore(); }
        if (strength <= 0f) return;
        c.save(); c.clipRect(edge, 0, w, h); layer(c, w, strength, false); c.restore();
        float at = sweep.band(); if (at < -0.5f) return;
        float wide = Math.max(90 * d, w * MotionMath.Sweep.HALF * 2f);
        if (band == null || bandWide != wide) { bandWide = wide; band = new LinearGradient(0, 0, wide, 0, new int[] {0x00FFFFFF, 0x26FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP); light.setShader(band); }
        place.setTranslate(at * w - wide / 2f, 0); band.setLocalMatrix(place); light.setShader(band);
        layer(c, w, strength, true);
    }

    /** All placeholder shapes once: first in their own grey, then (glow) only their cards lit by the band. */
    private void layer(Canvas c, float w, float strength, boolean glow) {
        float unit = unit(), gap = 8 * d;
        for (int i = 0; i < count; i++) {
            if (kind == TILES) {
                float side = tile(w), x = (i % columns) * (side + between()), y = (i / columns) * unit; piece(c, x, y, x + side, y + side, below > 0f ? round : 12 * d, bone, strength, glow); if (below <= 0f) continue;
                float l = x + 4 * d, m = y + side + (below - 14 * d) / 2f; piece(c, l, m - 10 * d, l + side * (0.72f - 0.14f * (i % 3)), m + d, 5.5f * d, bone, strength, glow); piece(c, l, m + 8 * d, l + side * (0.5f - 0.1f * ((i + 1) % 3)), m + 16 * d, 4 * d, bone, strength, glow); continue;
            }
            float y = i * unit, b = y + unit - gap;
            if (kind == TEXT) { float end = i == count - 1 ? w * 0.55f : w * (0.86f + 0.12f * ((i * 7) % 3) / 2f); piece(c, 0, y + 6 * d, end, y + 18 * d, 6 * d, bone, strength, glow); continue; }
            if (high > 0f) {
                float m = y + unit / 2f, x = 20 * d + side, room = w - x - 52 * d; piece(c, 6 * d, m - side / 2f, 6 * d + side, m + side / 2f, round, bone, strength, glow);
                piece(c, x, m - 14 * d, x + room * (0.86f - 0.17f * (i % 3)), m - 3 * d, 6 * d, bone, strength, glow); piece(c, x, m + 5 * d, x + room * (0.6f - 0.12f * ((i + 1) % 3)), m + 14 * d, 5 * d, bone, strength, glow); continue;
            }
            piece(c, 0, y, w, b, 16 * d, card, strength, glow); if (glow) continue;
            float in = 14 * d;
            if (kind == CARD) {
                float p = b - 62 * d; piece(c, in, y + in, w - in, p, 10 * d, bone, strength, false); piece(c, in, p + 12 * d, w * 0.62f, p + 24 * d, 6 * d, bone, strength, false); piece(c, in, p + 32 * d, w * 0.4f, p + 42 * d, 5 * d, bone, strength, false);
            } else if (kind == ROWS) {
                float m = (y + b) / 2; piece(c, in, m - 6 * d, w * (0.42f + 0.1f * (i % 3)), m + 6 * d, 6 * d, bone, strength, false); piece(c, w - in - 34 * d, m - 5 * d, w - in, m + 5 * d, 5 * d, bone, strength, false);
            } else {
                float s = b - y - 2 * in, x = in + s + 12 * d, m = (y + b) / 2; piece(c, in, y + in, in + s, b - in, 10 * d, bone, strength, false);
                piece(c, x, m - 14 * d, x + (w - x - in) * (0.72f - 0.14f * (i % 3)), m - 3 * d, 6 * d, bone, strength, false); piece(c, x, m + 5 * d, x + (w - x - in) * (0.5f - 0.1f * ((i + 1) % 3)), m + 14 * d, 5 * d, bone, strength, false);
            }
        }
    }
    private void piece(Canvas c, float l, float t, float r, float b, float round, int color, float strength, boolean glow) {
        if (b <= t || r <= l) return; box.set(l, t, r, b);
        if (glow) { light.setAlpha(Math.round(255 * strength)); c.drawRoundRect(box, round, round, light); }
        else { paint.setColor(MotionMath.alpha(color, strength)); c.drawRoundRect(box, round, round, paint); }
    }
}
