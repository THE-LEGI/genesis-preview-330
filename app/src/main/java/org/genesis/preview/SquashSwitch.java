package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.ViewConfiguration;
import android.widget.CompoundButton;

/**
 * Update 78, animation 1: an on/off switch whose thumb stretches under the finger, travels stretched and becomes
 * round again. Takes the place of every check box; text stands on the left, the switch on the right, and the whole
 * width reacts to a tap. The thumb can also be dragged.
 */
@SuppressLint("ViewConstructor")
final class SquashSwitch extends CompoundButton {
    private static final float WIDE = 50f, HIGH = 28f, GAP = 14f;
    private final MotionMath.Toggle move = new MotionMath.Toggle();
    private final Motion.Loop loop = new Motion.Loop(this, this::advance);
    private final Paint paint = Motion.paint();
    private final RectF box = new RectF();
    private final Motion.Look look; private final float d; private final int slop;
    private boolean dragging, onSwitch; private float downX, downAt; private VelocityTracker speed;

    SquashSwitch(Context c, Motion.Look look) {
        super(c);
        this.look = look; d = c.getResources().getDisplayMetrics().density; slop = ViewConfiguration.get(c).getScaledTouchSlop();
        setButtonDrawable((Drawable) null); setTextColor(look.text); setTextSize(14); setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        setMinHeight(Math.round(48 * d)); setMinimumHeight(Math.round(48 * d)); setClickable(true); setFocusable(true);
        move.set(isChecked(), false); say();
    }

    private boolean advance(float s) { return move.step(s); }
    @Override public boolean performClick() { boolean done = super.performClick(); Motion.toggleTick(this, isChecked()); return done; }
    private void say() { if (Build.VERSION.SDK_INT >= 30) setStateDescription(isChecked() ? Lang.t("On", "An") : Lang.t("Off", "Aus")); }

    @Override public void setChecked(boolean on) {
        super.setChecked(on);
        if (move == null || loop == null) return;            // the base class calls this before this one is ready
        if (move.on() != isChecked()) { boolean animate = isLaidOut() && isShown() && !Motion.off(getContext()); move.set(isChecked(), animate); if (animate) loop.start(); else invalidate(); }
        say();
    }
    @Override protected void drawableStateChanged() {
        super.drawableStateChanged();
        if (move == null || loop == null || move.pressed == isPressed()) return;
        move.pressed = isPressed();
        if (!Motion.off(getContext()) && isLaidOut()) loop.start();
    }
    @Override protected void onDetachedFromWindow() { loop.stop(); move.pressed = false; move.set(isChecked(), false); super.onDetachedFromWindow(); }

    @Override public int getCompoundPaddingRight() { return super.getCompoundPaddingRight() + Math.round((WIDE + (getText() == null || getText().length() == 0 ? 0f : GAP)) * d); }

    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!isEnabled()) return super.onTouchEvent(e);
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_DOWN) { downX = e.getX(); downAt = move.place.at; dragging = false; onSwitch = downX >= getWidth() - getPaddingRight() - (WIDE + GAP) * d; if (speed != null) speed.recycle(); speed = onSwitch ? VelocityTracker.obtain() : null; }
        if (speed != null) speed.addMovement(e);
        float way = (WIDE - HIGH) * d;
        if (what == MotionEvent.ACTION_MOVE && onSwitch && !dragging && Math.abs(e.getX() - downX) > slop) {
            dragging = true; downX = e.getX(); downAt = move.place.at; if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            MotionEvent stop = MotionEvent.obtain(e); stop.setAction(MotionEvent.ACTION_CANCEL); super.onTouchEvent(stop); stop.recycle();   // from here on it is a drag, not a tap
            setPressed(true);
        }
        if (dragging) {
            if (what == MotionEvent.ACTION_MOVE) { move.drag(downAt + (e.getX() - downX) / way); loop.start(); return true; }
            if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) {
                dragging = false; setPressed(false); float pace = 0; if (speed != null) { speed.computeCurrentVelocity(1000); pace = speed.getXVelocity() / way; speed.recycle(); speed = null; }
                boolean on = what == MotionEvent.ACTION_UP ? move.place.at + pace * 0.08f > 0.5f : isChecked();
                move.set(isChecked(), false); move.place.at = MotionMath.clamp(downAt + (e.getX() - downX) / way, 0f, 1f);   // glide on from where the finger left it
                if (on != isChecked()) performClick();
                if (Motion.off(getContext())) { move.set(isChecked(), false); invalidate(); } else { move.set(isChecked(), true); loop.start(); }
                return true;
            }
        }
        if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) if (speed != null) { speed.recycle(); speed = null; }
        return super.onTouchEvent(e);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        float w = WIDE * d, h = HIGH * d, left = getScrollX() + getWidth() - getPaddingRight() - w, top = getScrollY() + getPaddingTop() + (getHeight() - getPaddingTop() - getPaddingBottom() - h) / 2f;
        float pad = h * 0.085f, size = h - 2 * pad, seen = isEnabled() ? 1f : 0.45f;
        if (isFocused() && !isInTouchMode()) { paint.setColor(MotionMath.alpha(look.accent, 0.45f)); box.set(left - 3 * d, top - 3 * d, left + w + 3 * d, top + h + 3 * d); c.drawRoundRect(box, h, h, paint); }
        paint.setColor(MotionMath.alpha(MotionMath.mixColor(look.off, look.accent, move.tone()), seen)); box.set(left, top, left + w, top + h); c.drawRoundRect(box, h / 2, h / 2, paint);
        float tw = size * move.width(), x = MotionMath.clamp(left + pad + move.place.at * (w - 2 * pad - tw), left + pad * 0.5f, left + w - pad * 0.5f - tw), y = top + pad;
        paint.setColor(MotionMath.alpha(0x40000000, seen)); box.set(x, y + 1.2f * d, x + tw, y + size + 1.2f * d); c.drawRoundRect(box, size / 2, size / 2, paint);
        paint.setColor(MotionMath.alpha(0xFFF8F7FC, seen)); box.set(x, y, x + tw, y + size); c.drawRoundRect(box, size / 2, size / 2, paint);
    }

    @Override public CharSequence getAccessibilityClassName() { return "android.widget.Switch"; }
}
