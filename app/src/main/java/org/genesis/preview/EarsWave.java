package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Build;
import android.widget.SeekBar;

/**
 * Update 78: a recording as a picture: how loud every moment is, how far Gen has listened, and what is played right now. A finger on it goes to that
 * moment. It only shows what is known: the part she has not heard yet stays a row of dots.
 */
@SuppressLint("ViewConstructor")
final class EarsWave extends SeekBar {
    private static final float BAR = 2.5f, STEP = 4.5f, DOT = 2.5f;
    private final Motion.Look look; private final float d; private final Paint paint = Motion.paint(); private final RectF bar = new RectF();
    private byte[] loud = {}; private int heard, length;

    EarsWave(Context c, Motion.Look look) {
        super(c); this.look = look; d = c.getResources().getDisplayMetrics().density;
        setThumb(null); setProgressDrawable(null); setBackground(null); setSplitTrack(false); setPadding(0, 0, 0, 0); setMinimumHeight(Math.round(48 * d)); setMax(1); setContentDescription(Lang.t("Place in the recording", "Stelle in der Aufnahme"));
    }
    /** @param heard how far she has listened · length of the recording, both in milliseconds */
    void show(byte[] loud, int heard, int length) { this.loud = loud; this.heard = heard; this.length = Math.max(1, length); if (getMax() != this.length) setMax(this.length); invalidate(); }
    /** The moment that is played. */
    void at(int ms) { if (getProgress() == ms) return; setProgress(ms); if (Build.VERSION.SDK_INT >= 30) setStateDescription(Transcript.clock(ms)); }

    private int level(long from, long to) { int most = 0; for (int i = (int) (from / Transcript.STEP), n = (int) Math.min(loud.length - 1, Math.max(from, to - 1) / Transcript.STEP); i <= n; i++) most = Math.max(most, loud[i]); return most; }

    @SuppressLint("MissingSuperCall")
    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), most = h - 14 * d, played = w * getProgress() / Math.max(1, getMax()); int n = Math.max(1, (int) ((w + (STEP - BAR) * d) / (STEP * d))); float step = (w - BAR * d) / Math.max(1, n - 1);
        for (int i = 0; i < n; i++) {
            long from = (long) i * length / n, to = (long) (i + 1) * length / n; boolean known = from < heard; float tall = Math.max(DOT * d, known ? most * level(from, to) / Transcript.LEVELS : 0), x = i * step;
            bar.set(x, (h - tall) / 2, x + BAR * d, (h + tall) / 2); boolean before = getProgress() > 0 && x + BAR * d / 2 <= played;
            paint.setColor(before ? look.accent : known ? MotionMath.alpha(look.soft, 0.75f) : look.edge); c.drawRoundRect(bar, BAR * d / 2, BAR * d / 2, paint);
        }
        if (getProgress() > 0) { paint.setColor(look.accent); c.drawRoundRect(Math.min(w - 2 * d, Math.max(0, played - d)), 3 * d, Math.min(w, Math.max(2 * d, played + d)), h - 3 * d, d, d, paint); }      // where it plays
    }
}
