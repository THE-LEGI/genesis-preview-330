package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;

/**
 * Update 78, animation 6: a button that becomes its own progress bar and grows back into a button when the work is
 * done. It only shows numbers that are real: without a known size a light runs through the bar and no percent appears.
 */
@SuppressLint("ViewConstructor")
final class ProgressButton extends Button {
    private final MotionMath.Morph move = new MotionMath.Morph();
    private final Motion.Loop loop = new Motion.Loop(this, this::advance);
    private final Paint paint = Motion.paint(); private final RectF box = new RectF(); private final Path clip = new Path();
    private final Motion.Look look; private final float d; private final boolean full; private String shown = "", note = "", percent = ""; private int percentOf = -1; private float size; private OnClickListener go; private boolean over, calm;

    /** @param full true when the button takes the whole width, false for a button as wide as its words */
    ProgressButton(Context c, Motion.Look look, String label, boolean full) {
        super(c);
        this.look = look; this.full = full; d = c.getResources().getDisplayMetrics().density;
        setAllCaps(false); setMaxLines(1); setBackground(null); setStateListAnimator(null); setTextSize(15); setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); setMinHeight(Math.round(56 * d)); setMinimumHeight(Math.round(56 * d));
        setMinWidth(0); setMinimumWidth(0); setPadding(Math.round(22 * d), 0, Math.round(22 * d), 0); setText(label); setWillNotDraw(false);
        super.setOnClickListener(v -> { if (go != null && !running()) go.onClick(v); });
    }
    @Override public void setOnClickListener(OnClickListener l) { go = l; }
    boolean running() { return move.state == MotionMath.Morph.RUNNING; }
    /** A button beside a more important one: the same words and the same bar on a quiet ground. */
    ProgressButton calm(boolean on) { if (calm != on) { calm = on; invalidate(); } return this; }

    private boolean advance(float s) { boolean more = move.step(s); return more && (isShown() || move.state != MotionMath.Morph.RUNNING); }
    /** With the phone's animations turned off every change jumps to its end; only the light of an unknown size keeps running, because it says that work goes on. */
    private void roll() {
        if (!Motion.off(getContext())) { loop.start(); return; }
        if (!loop.running()) for (int i = 0; i < 90 && move.step(1 / 60f); i++) { }
        if (move.endless && running()) loop.start(); else invalidate();
    }

    /** The button turns into a bar. */
    void start() { over = false; if (running()) return; note = ""; percentOf = -1; move.start(); roll(); }
    /** @param part 0..1, or below 0 while nobody knows how much there is */
    void progress(float part) { if (over) return; if (!running()) start(); move.progress(part); roll(); }   // a late number after the end changes nothing
    /** A short line under the bar instead of the percent, for example "12 of 40 MB". */
    void note(String text) { note = text == null ? "" : text; invalidate(); }
    /** Done: fills up, then grows back into a button with this label and this action. */
    void finish(String label, OnClickListener next) { over = true; setText(label); go = next; move.finish(); roll(); announceForAccessibility(label); }
    /** Stopped or failed: back to a button at once. */
    void back(String label) { over = true; if (label != null) setText(label); move.cancel(); roll(); }
    void reset(String label, OnClickListener next) { over = false; setText(label); go = next; move.reset(); invalidate(); }

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (move.moving()) roll(); }
    @Override protected void onDetachedFromWindow() { loop.stop(); super.onDetachedFromWindow(); }
    @Override public void onVisibilityAggregated(boolean seen) { super.onVisibilityAggregated(seen); if (loop != null && seen && move.moving()) roll(); }
    @Override protected void onTextChanged(CharSequence t, int a, int b, int c) { super.onTextChanged(t, a, b, c); fit(); }
    @Override protected void onSizeChanged(int w, int h, int ow, int oh) { super.onSizeChanged(w, h, ow, oh); fit(); }
    /** The line on which the words really stand. For long words Android would count on two lines, and a row of buttons would push this one down. */
    @Override public int getBaseline() { TextPaint p = getPaint(); return Math.round((getMeasuredHeight() - p.ascent() - p.descent()) / 2f); }
    private void fit() {
        if (d == 0f || getWidth() == 0) return;
        TextPaint p = getPaint(); float normal = getTextSize(), room = getWidth() - getPaddingLeft() - getPaddingRight(); String words = getText().toString();
        size = Motion.fit(p, words, normal, room, 0.78f * normal); shown = Motion.cut(p, words, size, room);
    }

    /** Android moves the content of a button with a single line far to the side; what is drawn here stays in its place. */
    @Override protected void onDraw(Canvas c) { c.save(); c.translate(getScrollX(), getScrollY()); face(c); c.restore(); }
    private void face(Canvas c) {
        float w = getWidth(), h = getHeight(), high = Math.min(46 * d, h), open = move.open.at, wide = MotionMath.clamp(open, 0f, 1f), seen = isEnabled() ? 1f : 0.45f;
        TextPaint p = getPaint(); float normal = getTextSize(); int before = p.getColor(); p.setTextSize(size == 0 ? normal : size); p.setTextAlign(Paint.Align.LEFT);
        float words = p.measureText(shown), button = full ? w : Math.min(w, words + getPaddingLeft() + getPaddingRight()), bar = full ? w : Math.min(w, Math.max(button * 1.64f, 220 * d));
        float bw = MotionMath.mix(button, bar, open) * (full && open < 0f ? 1f + open * 0.5f : 1f), bh = Math.max(6 * d, MotionMath.mix(high, 6 * d, open)), cx = w / 2f, cy = h / 2f - 8 * d * wide; bw = Math.min(bw, w);
        box.set(cx - bw / 2, cy - bh / 2, cx + bw / 2, cy + bh / 2);
        // the finished bar is full of the accent colour and only becomes a button from there, so no colour jumps
        boolean done = move.state == MotionMath.Morph.DONE; int ground = done ? look.accent : MotionMath.mixColor(calm ? look.raised : look.accent, look.off, MotionMath.part(open, 0.15f, 0.95f));
        if (isPressed() && !running()) ground = MotionMath.mixColor(ground, look.light ? 0xFF000000 : 0xFFFFFFFF, 0.16f);
        paint.setColor(MotionMath.alpha(ground, seen)); c.drawRoundRect(box, bh / 2, bh / 2, paint);
        if (isFocused() && !isInTouchMode()) { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2 * d); paint.setColor(look.text); c.drawRoundRect(box, bh / 2, bh / 2, paint); paint.setStyle(Paint.Style.FILL); }
        if (running() && move.percent > 0f) {
            clip.rewind(); clip.addRoundRect(box, bh / 2, bh / 2, Path.Direction.CW); c.save(); c.clipPath(clip); paint.setColor(MotionMath.alpha(look.accent, move.endless ? move.light() : 1f));
            if (move.endless) { float part = bw * 0.32f, x = box.left - part + (bw + part) * ((move.phase * 0.75f) % 1f); box.set(x, box.top, x + part, box.bottom); }
            else box.right = box.left + bw * MotionMath.clamp(move.fill.at, 0f, 1f);
            c.drawRoundRect(box, bh / 2, bh / 2, paint); c.restore();
            int now = Math.round(100 * MotionMath.clamp(move.fill.at, 0f, 1f)); if (now != percentOf) { percentOf = now; percent = now + " %"; }
            String under = !note.isEmpty() ? note : move.endless ? "" : percent;
            if (!under.isEmpty()) { p.setTextSize(12.5f * getResources().getDisplayMetrics().scaledDensity); p.setColor(MotionMath.alpha(look.soft, move.percent)); c.drawText(under, cx - p.measureText(under) / 2f, cy + 9 * d - p.ascent(), p); }
        }
        if (move.label > 0f) { p.setTextSize(size == 0 ? normal : size); p.setColor(MotionMath.alpha(calm && !done ? look.text : look.onAccent, move.label * seen)); Icons.draw(getContext(), c, shown, cx - words / 2f, cy - (p.ascent() + p.descent()) / 2f, p); }
        p.setTextSize(normal); p.setColor(before);
    }
    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        if (running()) { info.setClassName("android.widget.ProgressBar"); info.setClickable(false); if (!move.endless) info.setRangeInfo(AccessibilityNodeInfo.RangeInfo.obtain(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_PERCENT, 0, 100, 100 * move.fill.at)); }
    }
}
