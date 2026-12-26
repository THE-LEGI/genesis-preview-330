package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextPaint;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Update 78, animation 4: a row of choices with one pill that glides. The edge in the direction of travel runs ahead,
 * the other one follows; a label changes its colour exactly where the pill covers it. Used for the bottom tabs
 * (icon above the word) and for every short choice (dark/light, English/German, speeds, filters).
 * All words of a row have the same size. Every entry gets the room its word needs, so with big writing or on a small phone
 * the words become smaller together before one of them is cut.
 */
@SuppressLint("ViewConstructor")
final class PillTabs extends LinearLayout {
    interface Pick { void pick(int index); }
    /** Room on both sides of a word (at least, and when there is enough), the smallest writing, and the smallest places for a finger, in dp. */
    private static final float SIDE = 4f, EASY = 8f, SMALL = 10.5f, FINGER = 48f, SLIM = 40f;
    private final MotionMath.Pill pill = new MotionMath.Pill();
    private final Motion.Loop loop = new Motion.Loop(this, this::advance);
    private final Paint paint = Motion.paint(); private final RectF box = new RectF(); private final Rect sign = new Rect(); private final Path clip = new Path();
    private final Motion.Look look; private final float d; private final boolean bar; private final int in; private final Tab[] tabs; private Pick pick; private int at, before = -1, shared, high; private boolean placed;
    /** True when a tap on the entry that is chosen already is told as well. */
    private boolean repeat;
    /** The living view above one of the words, where it belongs, and its side in pixels. {@code late}: it is drawn after the pill. */
    private View alive, late; private int aliveAt, aliveSide;

    /** A short choice. {@code labels} stand side by side and share the width. */
    PillTabs(Context c, Motion.Look look, String[] labels, int selected, Pick pick) { this(c, look, labels, null, null, selected, pick); }

    /** The bottom bar when {@code icons} is given: a drawable resource per entry, shown above its word (0 = none, for the place of a {@link #living} view). */
    PillTabs(Context c, Motion.Look look, String[] labels, int[] icons, int selected, Pick pick) { this(c, look, labels, icons, null, selected, pick); }
    /** @param full the filled twin of every sign; it is drawn where the pill covers the entry */
    PillTabs(Context c, Motion.Look look, String[] labels, int[] icons, int[] full, int selected, Pick pick) {
        super(c);
        this.look = look; this.pick = pick; bar = icons != null; at = Math.max(0, Math.min(selected, labels.length - 1)); d = c.getResources().getDisplayMetrics().density; paint.setColor(look.accent);
        // The entries reach from the upper to the lower edge, so a finger finds them easily; only the pill keeps its distance.
        setOrientation(HORIZONTAL); setWillNotDraw(false); setBaselineAligned(false); in = Math.round((bar ? 5 : 4) * d); setPadding(in, 0, in, 0); high = Math.round((bar ? 60 : 48) * d);
        GradientDrawable ground = new GradientDrawable(); ground.setColor(look.surface); ground.setCornerRadius((bar ? 25 : 100) * d); ground.setStroke(Math.max(1, Math.round(d)), look.edge); setBackground(ground);
        tabs = new Tab[labels.length]; for (int i = 0; i < labels.length; i++) { final int index = i; Tab t = tabs[i] = new Tab(c, labels[i], bar ? icons[i] : 0, full == null ? 0 : full[i]); t.setOnClickListener(v -> tapped(index)); addView(t, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1)); }
        mark();
    }
    PillTabs repeat(boolean on) { repeat = on; return this; }
    /**
     * A living view instead of the sign of one entry, for example her face: {@code dp} wide and high, above the word and over the pill.
     * It only shows something. Taps and the words for TalkBack belong to its entry.
     */
    PillTabs living(int index, View v, float dp) {
        if (alive != null) removeView(alive); alive = v; aliveAt = Math.max(0, Math.min(index, tabs.length - 1)); aliveSide = Math.round(dp * d); if (v == null) return this;
        v.setClickable(false); v.setFocusable(false); v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS); addView(v, new LayoutParams(0, 0)); return this;
    }
    int selected() { return at; }

    private void tapped(int index) { if (index == at && !repeat) return; if (index != at) Motion.stepTick(this); select(index); if (pick != null) pick.pick(index); }
    /** Moves the pill without telling anybody. */
    void select(int index) {
        if (index < 0 || index >= tabs.length) return;
        if (index != at) before = at; at = index; mark(); aim(isLaidOut() && isShown() && !Motion.off(getContext()));
    }
    private void mark() { for (int i = 0; i < tabs.length; i++) { tabs[i].setSelected(i == at); tabs[i].setContentDescription(tabs[i].word + (i == at ? Lang.t(", selected", ", ausgewählt") : "")); } }
    private void aim(boolean glide) {
        if (tabs.length == 0 || tabs[at].getWidth() == 0) return; float l = tabs[at].getLeft(), r = tabs[at].getRight();
        if (glide && placed) { pill.go(l, r); loop.start(); } else { pill.jump(l, r); placed = true; invalidate(); }
    }
    private boolean advance(float s) { return pill.step(s); }

    /** Shares the width among the entries: as equal as possible, but none gets less than its word needs. When that is more than there is, all words become smaller together. */
    private void share(float room) {
        if (tabs.length == 0) return; final float least = Math.min((bar ? FINGER : SLIM) * d, room / tabs.length), normal = tabs[0].getTextSize(); final float[] need = new float[tabs.length];
        float size = MotionMath.fit(s -> need(need, s, SIDE * d, least), normal, room + 0.5f, Math.min(normal, SMALL * d));
        if (size == normal) MotionMath.fit(side -> need(need, normal, side, least), EASY * d, room + 0.5f, SIDE * d);      // room is left: first the long words get some air, so none of them sits tight in its pill
        float[] part = MotionMath.share(need, room); for (int i = 0; i < tabs.length; i++) ((LayoutParams) tabs[i].getLayoutParams()).weight = part[i];
        float words = tabs[0].high(size); high = Math.round(Math.max((bar ? 60 : 48) * d, words + (bar ? 46 : 16) * d));      // bigger writing makes the row a little higher instead of narrower inside
    }
    /** What every entry needs for its word in this size with so much room on both sides. Returns the sum. */
    private float need(float[] out, float size, float side, float least) { float all = 0f; for (int i = 0; i < out.length; i++) all += out[i] = Math.max(least, tabs[i].wide(size) + 2 * side + 1); return all; }
    @Override protected void onMeasure(int w, int h) {
        int room = MeasureSpec.getMode(w) == MeasureSpec.UNSPECIFIED ? 0 : MeasureSpec.getSize(w) - getPaddingLeft() - getPaddingRight(); if (room > 0 && room != shared) share(shared = room);
        super.onMeasure(w, h);
        if (alive != null) { int side = MeasureSpec.makeMeasureSpec(aliveSide, MeasureSpec.EXACTLY); alive.measure(side, side); }
    }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b); if (tabs.length == 0) return;
        float normal = tabs[0].getTextSize(), size = normal; for (Tab one : tabs) size = Math.min(size, Motion.fit(one.getPaint(), one.word, normal, one.getWidth() - 2 * SIDE * d, Math.min(normal, SMALL * d))); for (Tab one : tabs) one.write(size);
        if (alive != null) { Tab over = tabs[aliveAt]; over.sign(sign); int x = (over.getLeft() + over.getRight() - aliveSide) / 2, y = over.getTop() + sign.bottom + Math.round(1.5f * d) - aliveSide; alive.layout(x, y, x + aliveSide, y + aliveSide); }
        if (changed || !placed || pill.left.to != tabs[at].getLeft() || pill.right.to != tabs[at].getRight()) aim(false);
    }
    @Override protected void onDetachedFromWindow() { loop.stop(); placed = false; super.onDetachedFromWindow(); }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); requestLayout(); }

    @Override protected boolean drawChild(Canvas c, View child, long time) { return child != late && super.drawChild(c, child, time); }
    @Override protected void dispatchDraw(Canvas c) {
        late = alive; super.dispatchDraw(c); late = null;                   // every label in its resting colour
        if (placed) pill(c);
        if (alive != null && alive.getVisibility() == VISIBLE) drawChild(c, alive, getDrawingTime());
    }
    private void pill(Canvas c) {
        float edge = in * 0.25f, l = Math.max(edge, pill.left.at), r = Math.min(getWidth() - edge, pill.right.at), t = in, b = getHeight() - in, round = Math.min((b - t) / 2f, (bar ? 20 : 26) * d);
        if (r - l < 2) return;
        box.set(l, t, r, b); paint.setColor(MotionMath.alpha(look.accent, isEnabled() ? 1f : 0.5f)); c.drawRoundRect(box, round, round, paint);
        clip.rewind(); clip.addRoundRect(box, round, round, Path.Direction.CW); c.save(); c.clipPath(clip);
        for (int i = 0; i < tabs.length; i++) {
            Tab v = tabs[i]; if (v.getRight() < l || v.getLeft() > r) continue;
            c.save(); c.translate(v.getLeft(), v.getTop()); v.paint(c, look.onAccent, pill.word(i == at, i == before), true); c.restore();
        }
        c.restore();
    }

    /** One entry. It draws itself, so the row can draw it a second time in the colour that stands on the pill. */
    private final class Tab extends TextView {
        final String word; private String shown; private float size; private final Drawable rest, over;
        Tab(Context c, String word, int icon, int full) {
            super(c);
            this.word = word; shown = word; rest = icon == 0 ? null : c.getDrawable(icon); over = icon == 0 ? null : c.getDrawable(full == 0 ? icon : full);
            if (rest != null) { rest.mutate().setTint(look.soft); over.mutate().setTint(look.onAccent); }
            setText(word); setTextSize(bar ? 12 : 14); setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); setMaxLines(1); setGravity(android.view.Gravity.CENTER); setClickable(true); setFocusable(true);
            int side = Math.round(6 * d); setPadding(side, 0, side, 0);
        }
        float wide(float size) { TextPaint p = getPaint(); float normal = getTextSize(); p.setTextSize(size); float w = p.measureText(word); p.setTextSize(normal); return w; }
        float high(float size) { TextPaint p = getPaint(); float normal = getTextSize(); p.setTextSize(size); float h = p.descent() - p.ascent(); p.setTextSize(normal); return h; }
        /** The size of its word from now on. Only a word that has no room even in the smallest writing ends in "…". */
        void write(float size) { this.size = size; shown = Motion.cut(getPaint(), word, size, getWidth() - 2 * SIDE * d); }
        /** Where the sign stands: in the middle, above the word. */
        void sign(Rect out) { float s = 24 * d, top = (getHeight() - s - 2 * d - high(size == 0 ? getTextSize() : size)) / 2f; int il = Math.round((getWidth() - s) / 2f), it = Math.round(top); out.set(il, it, il + Math.round(s), it + Math.round(s)); }
        @Override protected void onMeasure(int w, int h) { super.onMeasure(w, h); if (getMeasuredHeight() < high) setMeasuredDimension(getMeasuredWidth(), resolveSize(high, h)); }
        @Override protected void drawableStateChanged() { super.drawableStateChanged(); if (alive != null && this == tabs[aliveAt]) alive.setAlpha(isPressed() ? 0.6f : 1f); }
        @Override protected void onDraw(Canvas c) {
            c.save(); c.translate(getScrollX(), getScrollY());
            if (isFocused() && !isInTouchMode()) { PillTabs.this.paint.setColor(MotionMath.alpha(look.accent, 0.35f)); box.set(0, in, getWidth(), getHeight() - in); c.drawRoundRect(box, 20 * d, 20 * d, PillTabs.this.paint); }
            paint(c, look.soft, isPressed() ? 0.6f : 1f, false); c.restore();
        }
        void paint(Canvas c, int color, float alpha, boolean covered) {
            TextPaint p = getPaint(); float normal = getTextSize(); int before = p.getColor(); if (bar) sign(sign); p.setTextSize(size == 0 ? normal : size); p.setColor(MotionMath.alpha(color, alpha)); p.setTextAlign(Paint.Align.LEFT);
            float x = (getWidth() - p.measureText(shown)) / 2f;
            if (!bar) Icons.draw(getContext(), c, shown, x, getHeight() / 2f - (p.ascent() + p.descent()) / 2f, p);
            else {
                Drawable icon = alive != null && this == tabs[aliveAt] ? null : covered ? over : rest;
                if (icon != null) { icon.setBounds(sign); icon.setAlpha(Math.round(255 * alpha)); icon.draw(c); }
                c.drawText(shown, x, sign.bottom + 2 * d - p.ascent(), p);
            }
            p.setTextSize(normal); p.setColor(before);
        }
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) { super.onInitializeAccessibilityNodeInfo(info); info.setCheckable(true); info.setChecked(isSelected()); }
        @Override public CharSequence getAccessibilityClassName() { return bar ? "android.widget.Button" : "android.widget.RadioButton"; }
    }
}
