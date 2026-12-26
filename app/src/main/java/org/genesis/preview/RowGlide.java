package org.genesis.preview;

import android.annotation.SuppressLint;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.SoundEffectConstants;
import android.view.View;
import android.widget.ListView;

/**
 * Update 78, part of animation 7: in a menu the light glides under the finger from row to row, and the row under the
 * finger is chosen when it is lifted, so one can press, look, slide and let go. Only lists that fit completely are
 * handled this way; a list that scrolls keeps Android's own touch.
 */
final class RowGlide extends Drawable implements View.OnTouchListener {
    private final ListView list; private final float d; private final Motion.Look look; private final Motion.Loop loop;
    private final MotionMath.Spring top = new MotionMath.Spring(0f, 34f, 0.86f, 0.4f), bottom = new MotionMath.Spring(0f, 34f, 0.86f, 0.4f);
    private final Paint paint = Motion.paint(); private final RectF box = new RectF(); private float seen, want; private int row = -1; private long down; private boolean mine;

    static void on(ListView list, Motion.Look look) { RowGlide g = new RowGlide(list, look); list.setOnTouchListener(g); list.getOverlay().add(g); }
    private RowGlide(ListView list, Motion.Look look) { this.list = list; this.look = look; d = list.getResources().getDisplayMetrics().density; loop = new Motion.Loop(list, this::advance); }

    private boolean advance(float s) {
        boolean a = top.step(s), b = bottom.step(s); seen += Math.signum(want - seen) * Math.min(Math.abs(want - seen), s / 0.09f); invalidateSelf(); return a || b || seen != want;
    }
    private void show(int position) {
        View v = position < 0 ? null : list.getChildAt(position - list.getFirstVisiblePosition());
        if (v == null || !list.isEnabled() || !list.getAdapter().isEnabled(position)) { hide(); return; }
        if (position == row) return;
        boolean first = row < 0, glide = !first && !Motion.off(list.getContext()); row = position; want = 1f; setBounds(0, 0, list.getWidth(), list.getHeight());
        if (glide) {
            // The edge in the direction of travel runs ahead, so the light stretches a little between two rows.
            boolean lower = v.getTop() > top.at; top.go(v.getTop(), lower ? 26f : 38f, 0.86f, 0f); bottom.go(v.getBottom(), lower ? 38f : 26f, 0.86f, 0f);
            if (!Motion.quiet) try { list.performHapticFeedback(Build.VERSION.SDK_INT >= 34 ? HapticFeedbackConstants.SEGMENT_FREQUENT_TICK : HapticFeedbackConstants.CLOCK_TICK); } catch (RuntimeException ignored) {}
        } else { top.jump(v.getTop()); bottom.jump(v.getBottom()); }
        loop.start();
    }
    private void hide() { row = -1; want = 0f; loop.start(); }
    private boolean fits() { return list.getCount() > 0 && list.getChildCount() == list.getCount() && !list.canScrollVertically(1) && !list.canScrollVertically(-1) && list.getOnItemLongClickListener() == null; }

    @SuppressLint("ClickableViewAccessibility")   // TalkBack and the keyboard use the list's own click, which is untouched
    @Override public boolean onTouch(View v, MotionEvent e) {
        int what = e.getActionMasked();
        if (what == MotionEvent.ACTION_DOWN) { mine = fits(); down = SystemClock.uptimeMillis(); }
        if (!mine) return false;
        float side = 8 * d, x = Math.max(1, Math.min(list.getWidth() - 1, e.getX())), y = e.getY(); boolean inside = e.getX() > -side && e.getX() < list.getWidth() + side;
        int at = inside ? list.pointToPosition(Math.round(x), Math.round(y)) : -1;
        if (what == MotionEvent.ACTION_DOWN || what == MotionEvent.ACTION_MOVE) { show(at); if (what == MotionEvent.ACTION_DOWN && list.getParent() != null) list.getParent().requestDisallowInterceptTouchEvent(true); return true; }
        if (what == MotionEvent.ACTION_UP) {
            final int chosen = row; if (chosen < 0) { hide(); return true; }
            // A quick tap still shows its light for a moment before the choice happens.
            list.postDelayed(() -> {
                View child = list.getChildAt(chosen - list.getFirstVisiblePosition()); hide(); if (child == null || !list.isAttachedToWindow() || !list.isEnabled()) return;
                Origin.from(child); list.playSoundEffect(SoundEffectConstants.CLICK); list.performItemClick(child, chosen, list.getItemIdAtPosition(chosen));
            }, Math.max(0, 60 - (SystemClock.uptimeMillis() - down)));
            return true;
        }
        if (what == MotionEvent.ACTION_CANCEL) hide();
        return true;
    }

    @Override public void draw(Canvas c) {
        if (seen <= 0f) return;
        float side = 16 * d, gap = 4 * d, half = 0.75f * d; box.set(side + half, top.at + gap + half, list.getWidth() - side - half, bottom.at - gap - half);
        paint.setStyle(Paint.Style.FILL); paint.setColor(MotionMath.alpha(look.accent, 0.2f * seen)); c.drawRoundRect(box, 13 * d, 13 * d, paint);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.5f * d); paint.setColor(MotionMath.alpha(look.accent, seen)); c.drawRoundRect(box, 13 * d, 13 * d, paint);
    }
    @Override public void setAlpha(int alpha) {}
    @Override public void setColorFilter(ColorFilter f) {}
    @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
