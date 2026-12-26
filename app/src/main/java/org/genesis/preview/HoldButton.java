package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.MotionEvent;
import android.widget.Button;

/**
 * Update 78, animation 2: a button for everything that cannot be undone. Nothing happens on a tap. While it is held,
 * red runs across it; only when it is full does it act. Letting go early runs the red back.
 * The time is counted by the frame clock itself, never by an animator, so a phone with animations turned off still
 * needs the full hold. A click from TalkBack or a keyboard asks a plain question first (see {@link #plain} and {@link #asked}).
 */
@SuppressLint("ViewConstructor")
final class HoldButton extends Button {
    interface Done { void run(); }
    private final MotionMath.Hold move = new MotionMath.Hold();
    private final Motion.Loop loop = new Motion.Loop(this, this::advance);
    private final Paint paint = Motion.paint(), line; private final RectF box = new RectF(); private final Path path = new Path(), shape = new Path();
    private final Motion.Look look; private final float d; private final String done; private final Done action; private Done plain;
    private String shown = "", shownDone = ""; private float size, sizeDone, frame, round = 12f; private boolean icon = true, ticked = true, calm, asked;

    /** @param label  what holding does, for example "Hold to delete"
     *  @param done   what stands there afterwards, for example "Deleted"
     *  @param action runs exactly once, in the moment the button is full */
    HoldButton(Context c, Motion.Look look, String label, String done, Done action) {
        super(c);
        this.look = look; this.done = done; this.action = action; d = c.getResources().getDisplayMetrics().density; line = Motion.stroke(1.7f * d);
        setAllCaps(false); setMaxLines(1); setBackground(null); setStateListAnimator(null); setTextSize(15); setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        setMinHeight(Math.round(48 * d)); setMinimumHeight(Math.round(48 * d)); setMinWidth(0); setMinimumWidth(0); setPadding(Math.round(18 * d), 0, Math.round(18 * d), 0);
        setText(label); setWillNotDraw(false);
    }
    /** What a normal click does instead (TalkBack, keyboard, switch control). Without it such a click asks "Do you really want this?". */
    HoldButton plain(Done plain) { this.plain = plain; return this; }
    /** The button stands in a window that already asks the question, so a click from TalkBack or a keyboard acts at once. */
    HoldButton asked() { asked = true; return this; }
    HoldButton icon(boolean on) { icon = on; fit(); return this; }
    /** Without the tick: for actions that still have to be checked, for example with a passphrase. */
    HoldButton tick(boolean on) { ticked = on; return this; }
    /** The shape of the buttons beside it: a transparent frame and the roundness of the corners, both in dp. */
    HoldButton shape(float frame, float round) { this.frame = frame * d; this.round = round; invalidate(); return this; }

    private boolean advance(float s) {
        if (move.step(s)) { Motion.confirmTick(this); if (action != null) action.run(); announce(); }
        if (!calm) { setScaleX(move.scale.at); setScaleY(move.scale.at); }
        return move.moving();
    }
    private void announce() { try { setContentDescription(done); } catch (RuntimeException ignored) {} }
    boolean confirmed() { return move.done; }
    /** Makes the button usable again, for example when a row of a list is used for the next entry. */
    void again() { move.reset(); setContentDescription(null); setScaleX(1f); setScaleY(1f); invalidate(); }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled() || move.done) return true;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: calm = Motion.off(getContext()); setPressed(true); move.press(); loop.start(); return true;
            case MotionEvent.ACTION_MOVE:
                if (move.fill > 0.12f && getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);   // a slightly moving thumb must not start scrolling now
                float out = 14 * d; if (e.getX() < -out || e.getY() < -out || e.getX() > getWidth() + out || e.getY() > getHeight() + out) letGo();
                return true;
            case MotionEvent.ACTION_UP: case MotionEvent.ACTION_CANCEL: letGo(); return true;
            default: return true;
        }
    }
    private void letGo() { setPressed(false); if (move.holding) { move.release(); loop.start(); } }
    @Override public boolean performClick() {
        super.performClick();
        if (!isEnabled() || move.done) return true;
        if (plain != null) plain.run();
        else if (asked) act();
        else DialogStyle.builder(getContext()).tap().setTitle(getText()).setMessage(Lang.t("Do you really want this?", "Willst du das wirklich?")).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Yes", "Ja"), (d, w) -> act()).show();
        return true;
    }
    private void act() { if (move.done) return; move.fill = 1f; move.done = true; if (action != null) action.run(); announce(); invalidate(); }
    @Override protected void onDetachedFromWindow() { loop.stop(); if (move.holding) move.reset(); super.onDetachedFromWindow(); }

    @Override protected void onTextChanged(CharSequence t, int a, int b, int c) { super.onTextChanged(t, a, b, c); fit(); }
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); fit(); }
    @Override protected void onMeasure(int w, int h) {
        super.onMeasure(w, h);
        int need = (int) Math.ceil(getPaint().measureText(getText().toString()) + (icon ? 25 * d : 0)) + getPaddingLeft() + getPaddingRight();      // up: words with exactly their own room are not made smaller
        // The state tells a row of buttons that this one does not fit, so the row puts its buttons below each other.
        if (MeasureSpec.getMode(w) != MeasureSpec.EXACTLY && getMeasuredWidth() < need) setMeasuredDimension(resolveSizeAndState(need, w, 0), getMeasuredHeight());
    }
    /** The line on which the words really stand. For long words Android would count on two lines, and a row of buttons would push this one down. */
    @Override public int getBaseline() { TextPaint p = getPaint(); return Math.round((getMeasuredHeight() - p.ascent() - p.descent()) / 2f); }
    /** Fits both labels into one line: first a little smaller, then shortened. */
    private void fit() {
        if (d == 0f || done == null || getWidth() == 0) return;
        TextPaint p = getPaint(); float normal = getTextSize(), room = getWidth() - getPaddingLeft() - getPaddingRight() - (icon ? 25 * d : 0); String a = getText().toString();
        size = Motion.fit(p, a, normal, room, 0.78f * normal); shown = Motion.cut(p, a, size, room); sizeDone = Motion.fit(p, done, normal, room, 0.78f * normal); shownDone = Motion.cut(p, done, sizeDone, room);
    }

    /** Android moves the content of a button with a single line sideways; what is drawn here stays in its place. */
    @Override protected void onDraw(Canvas c) { c.save(); c.translate(getScrollX(), getScrollY()); face(c); c.restore(); }
    private void face(Canvas c) {
        float w = getWidth(), h = getHeight(), half = 0.75f * d, r = Math.min(round * d, h / 2 - frame), seen = isEnabled() ? 1f : 0.4f;
        box.set(frame + half, frame + half, w - frame - half, h - frame - half);
        paint.setStyle(Paint.Style.FILL); paint.setColor(MotionMath.alpha(look.dangerSoft, seen)); c.drawRoundRect(box, r, r, paint);
        float edge = move.fill <= 0f ? 0f : frame + (w - 2 * frame) * move.fill;
        if (edge > 0f) {
            shape.rewind(); shape.addRoundRect(box, r, r, Path.Direction.CW);
            c.save(); c.clipRect(0, 0, edge, h); paint.setColor(MotionMath.alpha(look.danger, seen)); c.drawPath(shape, paint); c.restore();
        }
        if (move.fill < 1f) { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.5f * d); paint.setColor(MotionMath.alpha(isFocused() && !isInTouchMode() ? look.danger : look.dangerEdge, seen)); c.drawRoundRect(box, r, r, paint); paint.setStyle(Paint.Style.FILL); }
        float old = move.oldLabel(), fresh = move.doneLabel();
        if (old > 0f) {
            if (move.fill < 1f) { c.save(); c.clipRect(edge, 0, w, h); words(c, shown, size, icon ? 1 : 0, look.dangerText, old * seen); c.restore(); }
            if (edge > 0f) { c.save(); c.clipRect(0, 0, edge, h); words(c, shown, size, icon ? 1 : 0, 0xFFFFFFFF, old * seen); c.restore(); }
        }
        if (fresh > 0f) words(c, shownDone, sizeDone, ticked ? 2 : 0, 0xFFFFFFFF, fresh);
    }
    /** @param mark 0 = none, 1 = bin before the words, 2 = tick after them */
    private void words(Canvas c, String text, float size, int mark, int color, float alpha) {
        TextPaint p = getPaint(); float normal = getTextSize(); int before = p.getColor(); p.setTextSize(size); p.setColor(MotionMath.alpha(color, alpha)); p.setTextAlign(Paint.Align.LEFT);
        float tw = p.measureText(text), s = 17 * d, gap = 8 * d, all = tw + (mark == 0 ? 0 : s + gap), x = (getWidth() - all) / 2f, cy = getHeight() / 2f, base = cy - (p.ascent() + p.descent()) / 2f;
        line.setColor(MotionMath.alpha(color, alpha));
        if (mark == 1) { Motion.bin(c, x + s / 2, cy, s, line, box, path); c.drawText(text, x + s + gap, base, p); }
        else { Icons.draw(getContext(), c, text, x, base, p); if (mark == 2) Motion.tick(c, x + tw + gap + s / 2, cy, s * 0.9f, line, path); }
        p.setTextSize(normal); p.setColor(before);
    }
}
