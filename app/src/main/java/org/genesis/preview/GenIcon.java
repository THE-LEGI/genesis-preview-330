package org.genesis.preview;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/**
 * Update 69: small drawn signs for keys (play, pause, next, shuffle and so on). They are drawn as clean lines in one colour,
 * so they look the same on every phone and fit the page, instead of the phone's coloured emoji pictures.
 */
final class GenIcon extends View {
    static final int PLAY = 0, PAUSE = 1, NEXT = 2, PREV = 3, STOP = 4, SHUFFLE = 5, REPEAT = 6, REPEAT_ONE = 7, STAR = 8, STAR_ON = 9, QUEUE = 10, TIMER = 11, CLOSE = 12, BACK = 13, DOWN = 14, NOTE = 15, SEARCH = 16, MORE = 17, PLUS = 18, LIST = 19, PERSON = 20, DISC = 21, DOWNLOAD = 22, FOLDER = 23, READ = 24, SHARE = 25, INFO = 26, EYE = 27;
    private int kind, colour; private float inset = 0.18f;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private final Path path = new Path(); private final RectF box = new RectF();

    GenIcon(Context c, int kind, int colour) { super(c); this.kind = kind; this.colour = colour; }
    void set(int kind) { if (this.kind != kind) { int was = this.kind; this.kind = kind; if (soft != null) soft.turned(was); invalidate(); } }
    void tint(int colour) { if (this.colour != colour) { if (soft != null) soft.coloured(); this.colour = colour; invalidate(); } }
    /** How much room stays free around the sign, as a part of the view (0.18 by default). */
    GenIcon inset(float part) { inset = part; return this; }

    /** Update 78: a key that shows a state (play, shuffle, repeat, favourite) changes it softly. All other signs stay as light as they were. */
    GenIcon lively() { if (soft == null) soft = new Soft(); return this; }
    /** A small dot under the sign says: this is switched on. Colour alone is easily missed. */
    GenIcon lit(boolean on) { lively(); soft.lit(on); return this; }
    private Soft soft;

    @Override protected void onDraw(Canvas c) { if (soft != null && soft.busy()) soft.draw(c); else draw(c, kind, colour, getWidth(), getHeight(), inset, paint, path, box); }
    @Override protected void onDetachedFromWindow() { if (soft != null) soft.rest(); super.onDetachedFromWindow(); }

    /** Play turns into pause, the star fills from its middle, the 1 of "repeat one" grows, a colour blends into the next. */
    private final class Soft {
        private final MotionMath.Spring turn = new MotionMath.Spring(1f, 24f, 0.92f, 0.004f), dot = new MotionMath.Spring(0f, 26f, 0.62f, 0.004f), pop = new MotionMath.Spring(1f, 26f, 0.4f, 0.002f);
        private final Motion.Loop loop = new Motion.Loop(GenIcon.this, this::step); private int was = -1, from; private float blend = 1f;
        private boolean still() { return !isLaidOut() || !isShown() || Motion.off(getContext()); }
        boolean busy() { return loop.running() || dot.at > 0f; }
        void rest() { loop.stop(); turn.jump(1f); dot.jump(dot.to); pop.jump(1f); blend = 1f; }
        void turned(int old) {
            if (still()) { turn.jump(1f); return; }
            if (kind == was && turn.moving()) { turn.at = 1f - turn.at; turn.speed = -turn.speed; } else { turn.jump(0f); }      // tapped again on the way: back from where it is
            was = old; turn.go(1f); if (kind == STAR_ON) { pop.jump(1f); pop.speed = 6f; } loop.start();
        }
        void coloured() { from = shade(); if (still()) blend = 1f; else { blend = 0f; loop.start(); } }
        void lit(boolean on) { float to = on ? 1f : 0f; if (dot.to == to) return; if (still()) { dot.jump(to); invalidate(); } else { dot.go(to, on ? 26f : 34f, on ? 0.62f : 1f, 0f); loop.start(); } }
        private int shade() { return blend >= 1f ? colour : MotionMath.mixColor(from, colour, blend); }
        private boolean step(float s) { boolean a = turn.step(s), b = dot.step(s), c = pop.step(s); blend = Math.min(1f, blend + s / 0.18f); return a || b || c || blend < 1f; }

        void draw(Canvas c) {
            float side = Math.min(getWidth(), getHeight()) * (1 - 2 * inset), u = side / 24f, t = MotionMath.clamp(turn.at, 0f, 1f); int now = shade(); boolean turning = turn.at != 1f && was >= 0;
            c.save(); c.translate((getWidth() - side) / 2, (getHeight() - side) / 2); c.scale(u, u); if (pop.at != 1f) c.scale(pop.at, pop.at, 12, 12.6f);
            int low = Math.min(was, kind), high = Math.max(was, kind);
            if (!turning) GenIcon.draw(c, kind, now, 24, 24, 0f, paint, path, box);
            else if (low == PLAY && high == PAUSE) halves(c, now, kind == PAUSE ? turn.at : 1f - turn.at);
            else if (low == STAR && high == STAR_ON) { float full = kind == STAR_ON ? t : 1f - t; GenIcon.draw(c, STAR, now, 24, 24, 0f, paint, path, box); if (full > 0.02f) { c.scale(full, full, 12, 12.6f); GenIcon.draw(c, STAR_ON, now, 24, 24, 0f, paint, path, box); } }
            else if (low == REPEAT && high == REPEAT_ONE) { float one = kind == REPEAT_ONE ? t : 1f - t; GenIcon.draw(c, REPEAT, now, 24, 24, 0f, paint, path, box); one(c, MotionMath.alpha(now, one), 0.5f + 0.5f * one); }
            else { GenIcon.draw(c, was, MotionMath.alpha(now, 1f - t), 24, 24, 0f, paint, path, box); GenIcon.draw(c, kind, MotionMath.alpha(now, t), 24, 24, 0f, paint, path, box); }
            c.restore();
            if (dot.at > 0.02f) { paint.setStyle(Paint.Style.FILL); paint.setColor(now); c.drawCircle(getWidth() / 2f, getHeight() / 2f + side * 0.5f + 3.2f * u, 1.75f * u * dot.at, paint); }
        }
        /** The two halves of the play sign (0) become the two bars of the pause sign (1). */
        private void halves(Canvas c, int now, float t) {
            path.reset(); quad(t, 7.5f, 3.75f, 14.25f, 7.875f, 14.25f, 16.125f, 7.5f, 20.25f, 5.25f, 4.5f, 9f, 19.5f); quad(t, 14.25f, 7.875f, 21f, 12f, 21f, 12f, 14.25f, 16.125f, 15f, 4.5f, 18.75f, 19.5f);
            paint.setColor(now); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND); paint.setStyle(Paint.Style.FILL_AND_STROKE); paint.setStrokeWidth(3f); c.drawPath(path, paint);
        }
        private void quad(float t, float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, float l, float o, float r, float b) {
            path.moveTo(MotionMath.mix(ax, l, t), MotionMath.mix(ay, o, t)); path.lineTo(MotionMath.mix(bx, r, t), MotionMath.mix(by, o, t)); path.lineTo(MotionMath.mix(cx, r, t), MotionMath.mix(cy, b, t)); path.lineTo(MotionMath.mix(dx, l, t), MotionMath.mix(dy, b, t)); path.close();
        }
        private void one(Canvas c, int now, float size) { c.scale(size, size, 11.9f, 12.1f); GenIcon.one(c, now, paint, path); }
    }
    /** The 1 inside the repeat sign. */
    private static void one(Canvas c, int colour, Paint p, Path path) { p.setStyle(Paint.Style.FILL); p.setColor(colour); c.drawPath(GenSigns.one(), p); }

    /** Draws a sign into the middle of a field of this size. The shapes live in {@link GenSigns}. */
    static void draw(Canvas c, int kind, int colour, float w, float h, float inset, Paint p, Path path, RectF box) { GenSigns.draw(c, kind, colour, w, h, inset, p); }
}
