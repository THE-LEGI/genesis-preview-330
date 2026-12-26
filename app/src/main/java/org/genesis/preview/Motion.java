package org.genesis.preview;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Choreographer;
import android.view.HapticFeedbackConstants;
import android.view.View;

/**
 * Update 78: what all her animated controls share: the colours of the theme, one frame loop that only runs while
 * something moves, and the phone's own "Remove animations" switch, which is always respected.
 */
final class Motion {
    private Motion() {}

    /** Colours of a control. Dark and light follow the app; other screens (chess, music) hand in their own. */
    static final class Look {
        final int surface, raised, edge, text, soft, accent, onAccent, off, danger, dangerSoft, dangerEdge, dangerText;
        final boolean light;
        Look(boolean light, int surface, int raised, int edge, int text, int soft, int accent, int onAccent, int off) {
            this.light = light; this.surface = surface; this.raised = raised; this.edge = edge; this.text = text; this.soft = soft; this.accent = accent; this.onAccent = onAccent; this.off = off;
            danger = light ? 0xFFC62A47 : 0xFFD9364F; dangerSoft = light ? 0xFFFBE8EB : 0xFF2B1219; dangerEdge = light ? 0xFFE7B4BD : 0xFF61232F; dangerText = light ? 0xFFA81F39 : 0xFFFF9BAC;
        }
        static final Look DARK = new Look(false, 0xFF16151C, 0xFF24222D, 0xFF322F3E, 0xFFF2F1F7, 0xFFB5B4C4, 0xFFA991F7, 0xFF171222, 0xFF3A3842);
        static final Look LIGHT = new Look(true, 0xFFECE9F2, 0xFFFFFFFF, 0xFFD5D0E0, 0xFF23212C, 0xFF514E61, 0xFF6946B7, 0xFFFFFFFF, 0xFF837E92);
        static Look of(boolean light) { return light ? LIGHT : DARK; }
        /** The same look with another accent, for example the colours of the chosen chess board. */
        Look accent(int accent, int onAccent) { return new Look(light, surface, raised, edge, text, soft, accent, onAccent, off); }
    }

    /** True when the phone shall not animate (accessibility setting or battery saver): controls then jump to their end. */
    static boolean off(Context c) {
        try {
            if (Build.VERSION.SDK_INT >= 26) return !ValueAnimator.areAnimatorsEnabled();
            return android.provider.Settings.Global.getFloat(c.getContentResolver(), android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f;
        } catch (RuntimeException e) { return false; }
    }

    interface Step { /** Moves on by the given seconds; true while something still moves. */ boolean step(float seconds); }

    /** One loop per control. It follows the display's own beat and stops by itself, so a resting control costs nothing. */
    static final class Loop implements Choreographer.FrameCallback {
        private final View view; private final Step step; private final boolean redraw; private long last; private boolean on;
        Loop(View view, Step step) { this(view, step, true); }
        /** @param redraw false when a step only moves the whole view (scale, place), so its content is not drawn again */
        Loop(View view, Step step, boolean redraw) { this.view = view; this.step = step; this.redraw = redraw; }
        void start() { if (on) return; on = true; last = 0; Choreographer.getInstance().postFrameCallback(this); if (redraw) view.invalidate(); }
        void stop() { if (!on) return; on = false; Choreographer.getInstance().removeFrameCallback(this); }
        boolean running() { return on; }
        @Override public void doFrame(long now) {
            if (!on) return;
            float seconds = last == 0 ? 1 / 120f : Math.max(0f, Math.min(0.064f, (now - last) / 1e9f)); last = now;
            boolean more = step.step(seconds);
            if (redraw) view.invalidate();
            if (more && on && view.isAttachedToWindow()) Choreographer.getInstance().postFrameCallback(this); else on = false;
        }
    }

    /** True while a screen without any vibration is open (chess: the owner wants none there). */
    static volatile boolean quiet;
    /** A short tick under the finger when something was confirmed. The phone's own touch-feedback setting decides. */
    static void confirmTick(View v) { if (!quiet) try { v.performHapticFeedback(Build.VERSION.SDK_INT >= 30 ? HapticFeedbackConstants.CONFIRM : HapticFeedbackConstants.LONG_PRESS); } catch (RuntimeException ignored) {} }

    /** The light ticks Android 14 knows for a switch and for a step to the next choice. Older phones stay silent instead of buzzing. */
    static void toggleTick(View v, boolean on) { feel(v, on ? HapticFeedbackConstants.TOGGLE_ON : HapticFeedbackConstants.TOGGLE_OFF); }
    static void stepTick(View v) { feel(v, HapticFeedbackConstants.SEGMENT_TICK); }
    private static void feel(View v, int what) { if (!quiet && Build.VERSION.SDK_INT >= 34) try { v.performHapticFeedback(what); } catch (RuntimeException ignored) {} }

    /** The size in which words fit into one line, never below {@code least} (see {@link MotionMath#fit}). The paint keeps its own size. */
    static float fit(TextPaint p, String words, float normal, float room, float least) { float size = MotionMath.fit(s -> { p.setTextSize(s); return p.measureText(words); }, normal, room, least); p.setTextSize(normal); return size; }
    /** The words as they are drawn in this size: only what does not fit even then ends in "…". The paint keeps its own size. */
    static String cut(TextPaint p, String words, float size, float room) { float before = p.getTextSize(); p.setTextSize(size); String s = TextUtils.ellipsize(words, p, Math.max(1f, room), TextUtils.TruncateAt.END).toString(); p.setTextSize(before); return s; }

    static Paint paint() { return new Paint(Paint.ANTI_ALIAS_FLAG); }
    static Paint stroke(float width) { Paint p = paint(); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(width); p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeJoin(Paint.Join.ROUND); return p; }

    /** Magnifier, drawn in a box of side {@code s} around (cx, cy). */
    static void magnifier(Canvas c, float cx, float cy, float s, Paint line) {
        float r = s * 0.31f, x = cx - s * 0.08f, y = cy - s * 0.08f, k = r * 0.7071f;
        c.drawCircle(x, y, r, line); c.drawLine(x + k, y + k, cx + s * 0.38f, cy + s * 0.38f, line);
    }
    static void cross(Canvas c, float cx, float cy, float s, Paint line) { float k = s * 0.27f; c.drawLine(cx - k, cy - k, cx + k, cy + k, line); c.drawLine(cx + k, cy - k, cx - k, cy + k, line); }
    /** Rubbish bin outline. */
    static void bin(Canvas c, float cx, float cy, float s, Paint line, RectF box, Path path) {
        float w = s * 0.29f, top = cy - s * 0.24f, bottom = cy + s * 0.38f;
        c.drawLine(cx - s * 0.38f, top, cx + s * 0.38f, top, line);
        path.rewind(); path.moveTo(cx - w, top); path.lineTo(cx - w * 0.84f, bottom - s * 0.05f); path.quadTo(cx - w * 0.82f, bottom, cx - w * 0.62f, bottom);
        path.lineTo(cx + w * 0.62f, bottom); path.quadTo(cx + w * 0.82f, bottom, cx + w * 0.84f, bottom - s * 0.05f); path.lineTo(cx + w, top); c.drawPath(path, line);
        path.rewind(); path.moveTo(cx - s * 0.13f, top); path.lineTo(cx - s * 0.13f, top - s * 0.08f); path.quadTo(cx - s * 0.13f, top - s * 0.14f, cx - s * 0.07f, top - s * 0.14f);
        path.lineTo(cx + s * 0.07f, top - s * 0.14f); path.quadTo(cx + s * 0.13f, top - s * 0.14f, cx + s * 0.13f, top - s * 0.08f); path.lineTo(cx + s * 0.13f, top); c.drawPath(path, line);
        c.drawLine(cx - s * 0.09f, cy - s * 0.04f, cx - s * 0.09f, cy + s * 0.2f, line); c.drawLine(cx + s * 0.09f, cy - s * 0.04f, cx + s * 0.09f, cy + s * 0.2f, line);
    }
    static void tick(Canvas c, float cx, float cy, float s, Paint line, Path path) { path.rewind(); path.moveTo(cx - s * 0.3f, cy + s * 0.02f); path.lineTo(cx - s * 0.08f, cy + s * 0.24f); path.lineTo(cx + s * 0.32f, cy - s * 0.22f); c.drawPath(path, line); }
}
