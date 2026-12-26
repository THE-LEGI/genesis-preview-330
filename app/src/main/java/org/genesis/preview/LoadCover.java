package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Update 78, animation 5 for things that load by themselves (a page, a large picture, a video): a cover lies over them
 * and shows the shape of what will come, or its small picture, with the soft light sweeping across. As soon as it is
 * there the light uncovers it from left to right and the cover is gone. When nothing comes, the cover says why.
 */
@SuppressLint("ViewConstructor")
final class LoadCover extends FrameLayout {
    static final int PAGE = 0, PICTURE = 1, VIDEO = 2;
    private final Motion.Loop loop = new Motion.Loop(this, this::advance); private MotionMath.Sweep sweep = new MotionMath.Sweep();
    private final Paint paint = Motion.paint(), light = Motion.paint(), image = Motion.paint(); private final RectF box = new RectF(); private final Matrix place = new Matrix();
    private final Motion.Look look; private final int ground, kind, bone; private final float d; private final boolean still; private final Bitmap small;
    private LinearLayout words; private LinearGradient band; private float bandWide;

    /** @param ground  the colour of the window  @param small  the small picture of what is coming, or null */
    LoadCover(Context c, Motion.Look look, int ground, int kind, Bitmap small) {
        super(c); this.look = look; this.ground = ground; this.kind = kind; this.small = small; d = c.getResources().getDisplayMetrics().density; still = Motion.off(c);
        bone = MotionMath.mixColor(ground, look.light ? 0xFF000000 : 0xFFFFFFFF, look.light ? 0.09f : 0.11f);
        setWillNotDraw(false); setClickable(true); setContentDescription(Lang.t("Loading", "Lädt")); image.setFilterBitmap(true); if (still) sweep.time = sweep.shown = 1f + MotionMath.Sweep.RUN;
    }
    private int px(float dp) { return Math.round(dp * d); }

    /** It is there: the light uncovers it. After a failure this means nothing (the engine reports its own error page as finished, too). */
    void ready() {
        if (words != null || sweep.revealing() || getVisibility() != VISIBLE) return; setClickable(false); setContentDescription(null); sweep.ready();
        if (still || !isShown()) sweep.reveal = MotionMath.Sweep.REVEAL; if (sweep.finished()) setVisibility(GONE); else loop.start();
    }
    /** Everything from the beginning. */
    void again() {
        if (words != null) { removeView(words); words = null; } sweep = new MotionMath.Sweep(); if (still) sweep.time = sweep.shown = 1f + MotionMath.Sweep.RUN;
        setClickable(true); setContentDescription(Lang.t("Loading", "Lädt")); setVisibility(VISIBLE); if (!still && isAttachedToWindow()) loop.start(); invalidate();
    }
    /** Something else is shown now, so a failure that was told here is over. */
    void leave() { if (words != null) { removeView(words); words = null; setVisibility(GONE); loop.stop(); } }
    boolean waiting() { return getVisibility() == VISIBLE && words == null && !sweep.revealing(); }

    /** It did not come: why, and a button to try once more (null: there is nothing to try). */
    void failed(String why, final Runnable once) {
        if (words != null) removeView(words); loop.stop(); sweep = new MotionMath.Sweep(); setVisibility(VISIBLE); setClickable(true); setContentDescription(null);
        words = new LinearLayout(getContext()); words.setOrientation(LinearLayout.VERTICAL); words.setGravity(Gravity.CENTER_HORIZONTAL); words.setPadding(px(28), px(20), px(28), px(20));
        TextView t = new TextView(getContext()); t.setText(why); t.setTextSize(15); t.setTextColor(look.text); t.setGravity(Gravity.CENTER); t.setLineSpacing(px(2), 1f); t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); words.addView(t);
        if (once != null) {
            Button b = new Button(getContext()); b.setAllCaps(false); b.setText(Lang.t("Try again", "Nochmal versuchen")); b.setTextSize(15); b.setTextColor(look.text); b.setMinHeight(px(48)); b.setMinimumHeight(px(48)); b.setPadding(px(22), 0, px(22), 0); b.setStateListAnimator(null);
            GradientDrawable g = new GradientDrawable(); g.setColor(look.raised); g.setCornerRadius(px(24)); g.setStroke(Math.max(1, px(1)), look.edge); b.setBackground(new RippleDrawable(ColorStateList.valueOf(look.accent & 0x00FFFFFF | 0x40000000), g, null));
            b.setOnClickListener(v -> { again(); once.run(); }); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2); p.topMargin = px(18); words.addView(b, p);
        }
        addView(words, new LayoutParams(-1, -2, Gravity.CENTER)); invalidate();
    }

    private boolean advance(float s) { sweep.step(s); if (sweep.finished()) { setVisibility(GONE); return false; } return !still && isShown() && words == null; }
    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (!still && !sweep.finished() && words == null) loop.start(); }
    @Override protected void onDetachedFromWindow() { loop.stop(); super.onDetachedFromWindow(); }
    @Override public void onVisibilityAggregated(boolean seen) { super.onVisibilityAggregated(seen); if (loop == null) return; if (!seen) loop.stop(); else if (!still && !sweep.finished() && words == null) loop.start(); }

    @Override protected void dispatchDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), edge = sweep.uncovered() * w; if (edge >= w) return;
        c.save(); c.clipRect(edge, 0, w, h); c.drawColor(ground);
        if (words != null) super.dispatchDraw(c);
        else {
            float strength = sweep.revealing() ? 1f : sweep.strength(); if (strength > 0f) shapes(c, w, h, strength, false);
            float at = sweep.band();
            if (at > -0.5f) {
                float wide = Math.max(90 * d, w * MotionMath.Sweep.HALF * 2f); if (band == null || bandWide != wide) { bandWide = wide; band = new LinearGradient(0, 0, wide, 0, new int[] {0x00FFFFFF, 0x30FFFFFF, 0x00FFFFFF}, null, Shader.TileMode.CLAMP); }
                place.setTranslate(at * w - wide / 2f, 0); band.setLocalMatrix(place); light.setShader(band); shapes(c, w, h, strength, true);
            }
        }
        c.restore();
    }
    /** The shape of what is coming: first in its own grey, then lit by the band. */
    private void shapes(Canvas c, float w, float h, float strength, boolean glow) {
        if (kind == PAGE) {
            float m = 20 * d, wide = Math.min(w - 2 * m, 640 * d), high = wide * 0.52f, y = 24 * d;
            piece(c, m, y, m + wide * 0.78f, y + 22 * d, 8 * d, strength, glow); piece(c, m, y + 32 * d, m + wide * 0.5f, y + 54 * d, 8 * d, strength, glow); y += 74 * d;
            piece(c, m, y, m + wide, y + high, 16 * d, strength, glow); y += high + 22 * d;
            for (int i = 0; y + 12 * d < h - 16 * d; i++, y += i % 4 == 0 ? 40 * d : 25 * d) piece(c, m, y, m + wide * (i % 4 == 3 ? 0.55f : 0.9f + 0.1f * ((i * 7) % 3) / 2f), y + 12 * d, 6 * d, strength, glow);
            return;
        }
        float ratio = small != null && small.getWidth() > 0 ? small.getHeight() / (float) small.getWidth() : kind == VIDEO ? 9f / 16f : 0.75f, wide = w, high = w * ratio; if (high > h) { high = h; wide = high / ratio; }
        float l = (w - wide) / 2f, t = (h - high) / 2f; box.set(l, t, l + wide, t + high);
        if (small != null && !glow) { image.setAlpha(Math.round(255 * 0.62f * strength)); c.drawBitmap(small, null, box, image); } else piece(c, l, t, l + wide, t + high, 0, strength, glow);
    }
    private void piece(Canvas c, float l, float t, float r, float b, float round, float strength, boolean glow) {
        if (r <= l || b <= t) return; box.set(l, t, r, b); Paint p = glow ? light : paint; if (glow) light.setAlpha(Math.round(255 * strength)); else paint.setColor(MotionMath.alpha(bone, strength)); c.drawRoundRect(box, round, round, p);
    }
}
