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
            path.reset(); quad(t, 8, 5, 13.75f, 8.5f, 13.75f, 15.5f, 8, 19, 7.2f, 6.2f, 9f, 17.8f); quad(t, 13.75f, 8.5f, 19.5f, 12, 19.5f, 12, 13.75f, 15.5f, 15f, 6.2f, 16.8f, 17.8f);
            paint.setColor(now); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND); paint.setStyle(Paint.Style.FILL_AND_STROKE); paint.setStrokeWidth(MotionMath.mix(1.6f, 2.4f, MotionMath.clamp(t, 0f, 1f))); c.drawPath(path, paint);
        }
        private void quad(float t, float ax, float ay, float bx, float by, float cx, float cy, float dx, float dy, float l, float o, float r, float b) {
            path.moveTo(MotionMath.mix(ax, l, t), MotionMath.mix(ay, o, t)); path.lineTo(MotionMath.mix(bx, r, t), MotionMath.mix(by, o, t)); path.lineTo(MotionMath.mix(cx, r, t), MotionMath.mix(cy, b, t)); path.lineTo(MotionMath.mix(dx, l, t), MotionMath.mix(dy, b, t)); path.close();
        }
        private void one(Canvas c, int now, float size) { c.scale(size, size, 11.9f, 12.1f); GenIcon.one(c, now, paint, path); }
    }
    /** The 1 inside the repeat sign. */
    private static void one(Canvas c, int colour, Paint p, Path path) { path.reset(); path.moveTo(11, 10.6f); path.lineTo(12.4f, 9.8f); path.lineTo(12.4f, 14.4f); p.setColor(colour); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f); c.drawPath(path, p); }

    /** Draws a sign into the middle of a field of this size. The signs are laid out on a grid of 24 units. */
    static void draw(Canvas c, int kind, int colour, float w, float h, float inset, Paint p, Path path, RectF box) {
        float side = Math.min(w, h) * (1 - 2 * inset), u = side / 24f, x = (w - side) / 2, y = (h - side) / 2;
        c.save(); c.translate(x, y); c.scale(u, u);
        p.setColor(colour); p.setStrokeWidth(2f); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); p.setStyle(Paint.Style.FILL); path.reset();
        switch (kind) {
            case PLAY: path.moveTo(8, 5); path.lineTo(19.5f, 12); path.lineTo(8, 19); path.close(); p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(1.6f); c.drawPath(path, p); break;
            case PAUSE: box.set(6, 5, 10.2f, 19); c.drawRoundRect(box, 1.2f, 1.2f, p); box.set(13.8f, 5, 18, 19); c.drawRoundRect(box, 1.2f, 1.2f, p); break;
            case NEXT: case PREV:
                if (kind == PREV) c.scale(-1, 1, 12, 12);
                path.moveTo(5, 6); path.lineTo(14.5f, 12); path.lineTo(5, 18); path.close(); p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(1.4f); c.drawPath(path, p);
                p.setStyle(Paint.Style.FILL); box.set(16.5f, 5.3f, 19.3f, 18.7f); c.drawRoundRect(box, 1.1f, 1.1f, p); break;
            case STOP: box.set(6, 6, 18, 18); c.drawRoundRect(box, 2.2f, 2.2f, p); break;
            case SHUFFLE:
                p.setStyle(Paint.Style.STROKE);
                path.moveTo(3, 7); path.lineTo(7, 7); path.lineTo(15, 17); path.lineTo(20, 17); path.moveTo(17, 14); path.lineTo(20, 17); path.lineTo(17, 20);
                path.moveTo(3, 17); path.lineTo(7, 17); path.lineTo(9, 14.5f); path.moveTo(13, 9.5f); path.lineTo(15, 7); path.lineTo(20, 7); path.moveTo(17, 4); path.lineTo(20, 7); path.lineTo(17, 10); c.drawPath(path, p); break;
            case REPEAT: case REPEAT_ONE:
                p.setStyle(Paint.Style.STROKE);
                path.moveTo(4, 11); path.lineTo(4, 9.5f); path.quadTo(4, 7, 6.5f, 7); path.lineTo(20, 7); path.moveTo(17, 4); path.lineTo(20, 7); path.lineTo(17, 10);
                path.moveTo(20, 13); path.lineTo(20, 14.5f); path.quadTo(20, 17, 17.5f, 17); path.lineTo(4, 17); path.moveTo(7, 14); path.lineTo(4, 17); path.lineTo(7, 20); c.drawPath(path, p);
                if (kind == REPEAT_ONE) one(c, colour, p, path);
                break;
            case STAR: case STAR_ON:
                for (int i = 0; i < 10; i++) { double a = -Math.PI / 2 + i * Math.PI / 5; float r = i % 2 == 0 ? 9f : 3.9f, px = 12 + (float) Math.cos(a) * r, py = 12.6f + (float) Math.sin(a) * r; if (i == 0) path.moveTo(px, py); else path.lineTo(px, py); }
                path.close(); p.setStrokeWidth(1.8f); p.setStyle(kind == STAR_ON ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE); c.drawPath(path, p); break;
            case QUEUE:
                p.setStyle(Paint.Style.STROKE); path.moveTo(4, 7); path.lineTo(20, 7); path.moveTo(4, 12); path.lineTo(20, 12); path.moveTo(4, 17); path.lineTo(12, 17); c.drawPath(path, p);
                p.setStyle(Paint.Style.FILL_AND_STROKE); p.setStrokeWidth(1.2f); path.reset(); path.moveTo(15.5f, 14.6f); path.lineTo(20.5f, 17.3f); path.lineTo(15.5f, 20); path.close(); c.drawPath(path, p); break;
            case LIST: p.setStyle(Paint.Style.STROKE); path.moveTo(8.5f, 7); path.lineTo(20, 7); path.moveTo(8.5f, 12); path.lineTo(20, 12); path.moveTo(8.5f, 17); path.lineTo(20, 17); c.drawPath(path, p);
                p.setStyle(Paint.Style.FILL); c.drawCircle(4.6f, 7, 1.3f, p); c.drawCircle(4.6f, 12, 1.3f, p); c.drawCircle(4.6f, 17, 1.3f, p); break;
            case TIMER: p.setStyle(Paint.Style.STROKE); c.drawCircle(12, 13.5f, 7, p); path.moveTo(12, 13.5f); path.lineTo(12, 9.5f); path.moveTo(12, 13.5f); path.lineTo(15, 13.5f); path.moveTo(9.8f, 3.4f); path.lineTo(14.2f, 3.4f); c.drawPath(path, p); break;
            case CLOSE: p.setStyle(Paint.Style.STROKE); path.moveTo(6.5f, 6.5f); path.lineTo(17.5f, 17.5f); path.moveTo(17.5f, 6.5f); path.lineTo(6.5f, 17.5f); c.drawPath(path, p); break;
            case BACK: p.setStyle(Paint.Style.STROKE); path.moveTo(14.5f, 5.5f); path.lineTo(8, 12); path.lineTo(14.5f, 18.5f); c.drawPath(path, p); break;
            case DOWN: p.setStyle(Paint.Style.STROKE); path.moveTo(5.5f, 9); path.lineTo(12, 15.5f); path.lineTo(18.5f, 9); c.drawPath(path, p); break;
            case NOTE:
                c.drawCircle(8.2f, 17.6f, 3.1f, p); c.drawCircle(17.4f, 15.6f, 3.1f, p); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.9f);
                path.moveTo(10.4f, 17.4f); path.lineTo(10.4f, 6.4f); path.lineTo(19.6f, 4.4f); path.lineTo(19.6f, 15.4f); c.drawPath(path, p); break;
            case SEARCH: p.setStyle(Paint.Style.STROKE); c.drawCircle(10.8f, 10.8f, 6, p); path.moveTo(15.4f, 15.4f); path.lineTo(20, 20); c.drawPath(path, p); break;
            case MORE: c.drawCircle(12, 5.6f, 1.7f, p); c.drawCircle(12, 12, 1.7f, p); c.drawCircle(12, 18.4f, 1.7f, p); break;
            case PLUS: p.setStyle(Paint.Style.STROKE); path.moveTo(12, 5.5f); path.lineTo(12, 18.5f); path.moveTo(5.5f, 12); path.lineTo(18.5f, 12); c.drawPath(path, p); break;
            case PERSON: p.setStyle(Paint.Style.STROKE); c.drawCircle(12, 8.4f, 3.7f, p); path.moveTo(4.8f, 19.6f); path.quadTo(5.4f, 14.4f, 12, 14.4f); path.quadTo(18.6f, 14.4f, 19.2f, 19.6f); c.drawPath(path, p); break;
            case DISC: p.setStyle(Paint.Style.STROKE); c.drawCircle(12, 12, 8.2f, p); c.drawCircle(12, 12, 2.2f, p); break;
            case DOWNLOAD: p.setStyle(Paint.Style.STROKE); path.moveTo(12, 4); path.lineTo(12, 15); path.moveTo(7.5f, 10.8f); path.lineTo(12, 15.3f); path.lineTo(16.5f, 10.8f); path.moveTo(5, 19.5f); path.lineTo(19, 19.5f); c.drawPath(path, p); break;
            case FOLDER: p.setStyle(Paint.Style.STROKE); path.moveTo(3.5f, 7); path.lineTo(3.5f, 18); path.quadTo(3.5f, 19, 4.5f, 19); path.lineTo(19.5f, 19); path.quadTo(20.5f, 19, 20.5f, 18); path.lineTo(20.5f, 9.5f); path.quadTo(20.5f, 8.5f, 19.5f, 8.5f); path.lineTo(12, 8.5f); path.lineTo(10, 6); path.lineTo(4.5f, 6); path.quadTo(3.5f, 6, 3.5f, 7); c.drawPath(path, p); break;
            case READ: p.setStyle(Paint.Style.STROKE); box.set(5, 3.5f, 19, 20.5f); c.drawRoundRect(box, 2, 2, p); path.moveTo(8.5f, 8.5f); path.lineTo(15.5f, 8.5f); path.moveTo(8.5f, 12); path.lineTo(15.5f, 12); path.moveTo(8.5f, 15.5f); path.lineTo(13, 15.5f); c.drawPath(path, p); break;
            case SHARE: p.setStyle(Paint.Style.STROKE); path.moveTo(8.2f, 10.9f); path.lineTo(15.8f, 7.1f); path.moveTo(8.2f, 13.1f); path.lineTo(15.8f, 16.9f); c.drawPath(path, p); p.setStyle(Paint.Style.FILL); c.drawCircle(6, 12, 2.6f, p); c.drawCircle(18, 6, 2.6f, p); c.drawCircle(18, 18, 2.6f, p); break;
            case INFO: p.setStyle(Paint.Style.STROKE); c.drawCircle(12, 12, 8.4f, p); path.moveTo(12, 11.2f); path.lineTo(12, 16.4f); c.drawPath(path, p); p.setStyle(Paint.Style.FILL); c.drawCircle(12, 7.8f, 1.25f, p); break;
            case EYE: p.setStyle(Paint.Style.STROKE); path.moveTo(2.8f, 12); path.quadTo(12, 2.6f, 21.2f, 12); path.quadTo(12, 21.4f, 2.8f, 12); c.drawPath(path, p); c.drawCircle(12, 12, 2.9f, p); break;
            default: break;
        }
        c.restore();
    }
}
