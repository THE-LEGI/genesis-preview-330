package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Update 78, animation 4: a row of choices with one pill that glides. The edge in the direction of travel runs ahead,
 * the other one follows; a label changes its colour exactly where the pill covers it. Used for the bottom tabs
 * (icon above the word) and for every short choice (dark/light, English/German, speeds, filters).
 */
@SuppressLint("ViewConstructor")
final class PillTabs extends LinearLayout {
    interface Pick { void pick(int index); }
    private final MotionMath.Pill pill = new MotionMath.Pill();
    private final Motion.Loop loop = new Motion.Loop(this, this::advance);
    private final Paint paint = Motion.paint(); private final RectF box = new RectF(); private final Path clip = new Path();
    private final Motion.Look look; private final float d; private final boolean bar; private Pick pick; private int at, before = -1; private boolean placed;
    /** Below 0 when the owner may tap the chosen entry again without a reaction. */
    private boolean repeat;

    /** A short choice. {@code labels} stand side by side and share the width. */
    PillTabs(Context c, Motion.Look look, String[] labels, int selected, Pick pick) { this(c, look, labels, null, null, selected, pick); }

    /** The bottom bar when {@code icons} is given: a drawable resource per entry, shown above its word. */
    PillTabs(Context c, Motion.Look look, String[] labels, int[] icons, int selected, Pick pick) { this(c, look, labels, icons, null, selected, pick); }
    /** @param full the filled twin of every sign; it is drawn where the pill covers the entry */
    PillTabs(Context c, Motion.Look look, String[] labels, int[] icons, int[] full, int selected, Pick pick) {
        super(c);
        this.look = look; this.pick = pick; bar = icons != null; at = Math.max(0, Math.min(selected, labels.length - 1)); d = c.getResources().getDisplayMetrics().density; paint.setColor(look.accent);
        setOrientation(HORIZONTAL); setWillNotDraw(false); setBaselineAligned(false); int in = Math.round((bar ? 5 : 4) * d); setPadding(in, in, in, in);
        GradientDrawable ground = new GradientDrawable(); ground.setColor(look.surface); ground.setCornerRadius(100 * d); ground.setStroke(Math.max(1, Math.round(d)), look.edge); setBackground(ground);
        for (int i = 0; i < labels.length; i++) { final int index = i; Tab t = new Tab(c, labels[i], bar ? icons[i] : 0, full == null ? 0 : full[i]); t.setOnClickListener(v -> tapped(index)); addView(t, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1)); }
        mark();
    }
    PillTabs repeat(boolean on) { repeat = on; return this; }
    int selected() { return at; }

    private void tapped(int index) { if (index == at && !repeat) return; if (index != at) Motion.stepTick(this); select(index); if (pick != null) pick.pick(index); }
    /** Moves the pill without telling anybody. */
    void select(int index) {
        if (index < 0 || index >= getChildCount()) return;
        if (index != at) before = at; at = index; mark(); aim(isLaidOut() && isShown() && !Motion.off(getContext()));
    }
    private void mark() { for (int i = 0; i < getChildCount(); i++) { getChildAt(i).setSelected(i == at); getChildAt(i).setContentDescription(((Tab) getChildAt(i)).word + (i == at ? Lang.t(", selected", ", ausgewählt") : "")); } }
    private void aim(boolean glide) {
        View v = getChildAt(at); if (v == null || v.getWidth() == 0) return;
        float l = v.getLeft(), r = v.getRight();
        if (glide && placed) { pill.go(l, r); loop.start(); } else { pill.jump(l, r); placed = true; invalidate(); }
    }
    private boolean advance(float s) { return pill.step(s); }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) { super.onLayout(changed, l, t, r, b); if (changed || !placed) aim(false); }
    @Override protected void onDetachedFromWindow() { loop.stop(); placed = false; super.onDetachedFromWindow(); }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); requestLayout(); }

    @Override protected void dispatchDraw(Canvas c) {
        super.dispatchDraw(c);                                              // every label in its resting colour
        if (!placed) return;
        float edge = getPaddingLeft() * 0.25f, l = Math.max(edge, pill.left.at), r = Math.min(getWidth() - edge, pill.right.at), t = getPaddingTop(), b = getHeight() - getPaddingBottom(), round = Math.min((b - t) / 2f, 26 * d);
        if (r - l < 2) return;
        box.set(l, t, r, b); paint.setColor(MotionMath.alpha(look.accent, isEnabled() ? 1f : 0.5f)); c.drawRoundRect(box, round, round, paint);
        clip.rewind(); clip.addRoundRect(box, round, round, Path.Direction.CW); c.save(); c.clipPath(clip);
        for (int i = 0; i < getChildCount(); i++) {
            Tab v = (Tab) getChildAt(i); if (v.getRight() < l || v.getLeft() > r) continue;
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
            setMinHeight(Math.round((bar ? 50 : 40) * d)); setMinimumHeight(Math.round((bar ? 50 : 40) * d)); int side = Math.round(6 * d); setPadding(side, 0, side, 0);
        }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh);
            TextPaint p = getPaint(); float normal = getTextSize(), room = Math.max(1, w - 6 * d); float need = p.measureText(word);
            size = need > room ? Math.max(0.76f, room / need) * normal : normal; p.setTextSize(size); shown = TextUtils.ellipsize(word, p, room, TextUtils.TruncateAt.END).toString(); p.setTextSize(normal);
        }
        @Override protected void onDraw(Canvas c) {
            if (isFocused() && !isInTouchMode()) { PillTabs.this.paint.setColor(MotionMath.alpha(look.accent, 0.35f)); box.set(0, 0, getWidth(), getHeight()); c.drawRoundRect(box, 20 * d, 20 * d, PillTabs.this.paint); }
            c.save(); c.translate(getScrollX(), getScrollY()); paint(c, look.soft, isPressed() ? 0.6f : 1f, false); c.restore();
        }
        void paint(Canvas c, int color, float alpha, boolean covered) {
            TextPaint p = getPaint(); float normal = getTextSize(); int before = p.getColor(); p.setTextSize(size == 0 ? normal : size); p.setColor(MotionMath.alpha(color, alpha)); p.setTextAlign(Paint.Align.LEFT);
            float w = p.measureText(shown), x = (getWidth() - w) / 2f, h = p.descent() - p.ascent();
            if (!bar) Icons.draw(getContext(), c, shown, x, getHeight() / 2f - (p.ascent() + p.descent()) / 2f, p);
            else {
                float s = 24 * d, gap = 2 * d, top = (getHeight() - s - gap - h) / 2f; Drawable icon = covered ? over : rest;
                if (icon != null) { int il = Math.round((getWidth() - s) / 2f), it = Math.round(top); icon.setBounds(il, it, il + Math.round(s), it + Math.round(s)); icon.setAlpha(Math.round(255 * alpha)); icon.draw(c); }
                c.drawText(shown, x, top + s + gap - p.ascent(), p);
            }
            p.setTextSize(normal); p.setColor(before);
        }
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) { super.onInitializeAccessibilityNodeInfo(info); info.setCheckable(true); info.setChecked(isSelected()); }
        @Override public CharSequence getAccessibilityClassName() { return bar ? "android.widget.Button" : "android.widget.RadioButton"; }
    }
}
