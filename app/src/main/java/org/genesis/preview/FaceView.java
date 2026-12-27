package org.genesis.preview;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import android.view.View;

import java.util.Random;

/**
 * Update 78: her living face, all in this one class: 17 states, her inner state, every movement, both themes.
 * Update 79: a feminine look (design 12 of the owner): soft eyes with lids, a shade and two white light points, two lashes at the outer corner of each eye,
 * thin arched brows, and a red mouth that fits the mood: a smile, a laugh, a round o, a wave. Happy eyes close into two soft arches.
 * All of it is numbers of one pose, so it moves with every state and never jumps. Every mood has movements of its own ({@link Machine#act}),
 * and in a change her eyes lead, then head, mouth and sign follow. A small sign on a badge at the top right says what she does: an hourglass
 * while she thinks, a question mark when she is unsure, a magnifier when she is curious, z when she rests. See {@link #sign}. It needs only {@link Motion} and {@link MotionMath}.
 * At most one living face on a screen, all others are still pictures from {@link #still}.
 * No frame is drawn while nothing moves: blinks, glances and movements are single timers, and a minute after the last event she keeps still unless she works.
 */
final class FaceView extends View {
    /** What she does or feels. Four are enough to begin: READY (idle), THINKING, SPEAKING, and {@code show(DONE)} for a happy moment. */
    static final int READY = 0, LISTENING = 1, THINKING = 2, READING = 3, FOCUSED = 4, CURIOUS = 5, SURE = 6, DONE = 7, PROUD = 8, UNSURE = 9, TIRED = 10, RESTING = 11, SURPRISED = 12, UPDATING = 13, SPEAKING = 14, WARNING = 15, ERROR = 16;
    /** The six moods of the old small face, in its order: HAPPY ready, SMILE occupied, NEUTRAL locked, SAD needs the owner, SURPRISED updating, ANGRY error (she is sorry now, never angry). */
    private static final int[] OLD = {READY, THINKING, RESTING, WARNING, UPDATING, ERROR};
    static int of(int mood) { return mood < 0 || mood >= OLD.length ? READY : OLD[mood]; }

    private static final long CALM = 60_000;
    /** Update 79: lashes, brows and the red mouth line, dark and light theme. Warnings and errors still tint everything. */
    static int lashColour(Motion.Look look) { return look.light ? 0xFF5533AB : 0xFF9B7DF6; }
    static int browColour(Motion.Look look) { return look.light ? 0xFF6B4BBE : 0xFFA893F5; }
    static int mouthColour(Motion.Look look) { return look.light ? 0xFFD7263D : 0xFFFF4D63; }
    private final Motion.Look look; private final Machine face = new Machine(); private final Motion.Loop loop = new Motion.Loop(this, this::advance);
    private final Paint head = Motion.paint(), rim = Motion.stroke(1f), eye = Motion.paint(), plain = Motion.paint(), line = Motion.stroke(1f), lash = Motion.paint(), brow = Motion.paint(), shine = Motion.paint(), lip = Motion.stroke(1f);
    private final MotionMath.Spring tint = new MotionMath.Spring(0f, 9f, 1f, 0.004f), ring = new MotionMath.Spring(0f, 9f, 1f, 0.002f);
    private final Path path = new Path(); private final Matrix shade = new Matrix(); private final RectF box = new RectF(); private final float[] o = new float[Machine.EYE], lashes = new float[Machine.LASHES], arch = new float[6], light = new float[7], mid = new float[4], lips = new float[Machine.LIPS]; private final Random random = new Random();
    private final Runnable blink = this::blinkNow, glance = this::glanceNow, back = this::backNow, talk = this::talkNow, act = this::actNow;
    private int signal, shaded, base = READY; private boolean counting, visible, away, acting; private long news, heard; private float size;
    /** Update 79: the sign on the badge, its size (it pops in and out) and the turn of the hourglass. */
    static final int NO_SIGN = 0, SOUND = 1, HOURGLASS = 2, LOOK = 3, ASK = 4, SPARKS = 5, STAR = 6, ZED = 7, SLEEP = 8, BANG = 9, ALERT = 10, DROP = 11, PAGE = 12, TICK = 13;
    /** The sign follows the face: it comes so many seconds after the change. */
    static final float LATER = 0.12f;
    private final MotionMath.Spring mark = new MotionMath.Spring(0f, 18f, 0.62f, 0.004f), turn = new MotionMath.Spring(0f, 11f, 0.82f, 0.5f);
    private final Paint badge = Motion.paint(), ink = Motion.stroke(1f), fill = Motion.paint(), glyph = Motion.paint(); private final Runnable flip = this::flipNow; private int shown = NO_SIGN, wanted = NO_SIGN;

    FaceView(Context c, Motion.Look look) {
        super(c); this.look = look; head.setDither(true); eye.setDither(true); glyph.setTypeface(Typeface.DEFAULT_BOLD); glyph.setTextAlign(Paint.Align.CENTER);
        eye.setShader(look.light ? depth(0xFF4F2EA6, 0xFF7450CC, 0xFFAC90F4) : depth(0xFF7F5BEF, 0xFFA78BF8, 0xFFDBD0FF));
        badge.setColor(look.light ? 0xFFFFFFFF : 0xFF312E3D); lip.setStyle(Paint.Style.FILL_AND_STROKE); lip.setStrokeJoin(Paint.Join.ROUND);
        if (Build.VERSION.SDK_INT >= 35) setRequestedFrameRate(REQUESTED_FRAME_RATE_CATEGORY_NORMAL);
    }

    /** What she does now, one of the states above. Saying the same again changes nothing, so it may be called at every refresh. */
    void state(int state) { if (state == base) return; base = state; removeCallbacks(back); to(state); }
    /** A short expression (done, proud, curious, surprised, unsure); afterwards she goes back to what she is doing. A warning stays until it is over. */
    void show(int state) {
        int ms = shown(state); if (ms == 0) { state(state); return; }
        if (base != WARNING && base != ERROR) hold(state, ms);
    }
    /** The owner writes: while she has nothing else to do she looks down at the text field, until a moment after the last letter. */
    void typing() { if (base == READY || base == TIRED) hold(LISTENING, 1500); }
    private void hold(int state, int ms) { to(state); removeCallbacks(back); postDelayed(back, ms); }
    private void backNow() { to(base); }
    private void to(int state) {
        if (state == face.state()) return;
        int colour = signal(look, state); if (colour != 0) signal = colour;
        boolean live = alive(); face.state(state, live); float to = colour != 0 ? 1f : 0f;
        if (live) { tint.go(to); loop.start(); news(); stir(face.entry()); } else { tint.jump(to); invalidate(); }
        removeCallbacks(talk); if (state == SPEAKING) postDelayed(talk, 90);
        wanted = sign(state); removeCallbacks(flip); if (wanted == HOURGLASS && live) postDelayed(flip, 1400);
        if (!live) { shown = wanted; mark.jump(wanted != NO_SIGN ? 1f : 0f); } else if (shown == NO_SIGN) { shown = wanted; mark.jump(0f); mark.go(wanted != NO_SIGN ? 1f : 0f, 18f, 0.62f, LATER); } else if (shown != wanted) mark.go(0f);
    }
    /** Update 79: the sign that goes with a state; most states need none, her eyes and mouth say enough. */
    static int sign(int state) {
        switch (state) {
            case LISTENING: return SOUND;
            case THINKING: return HOURGLASS;
            case READING: return PAGE;
            case CURIOUS: return LOOK;
            case SURE: return TICK;
            case DONE: return SPARKS;
            case PROUD: return STAR;
            case UNSURE: return ASK;
            case TIRED: return ZED;
            case RESTING: return SLEEP;
            case SURPRISED: return BANG;
            case WARNING: return ALERT;
            case ERROR: return DROP;
            default: return NO_SIGN;
        }
    }
    /** The hourglass turns over now and then while she thinks; between two turns nothing is drawn. After a minute it turns less often: the model needs the power. */
    private void flipNow() { if (face.state() != THINKING || !alive()) return; turn.go(turn.to + 180f); loop.start(); postDelayed(flip, SystemClock.uptimeMillis() - news < CALM ? 2200 : 7000); }
    /** Her inner state, each 0..1. */
    void mood(float energy, float curiosity, float confidence) {
        if (!face.mood(energy, curiosity, confidence)) return;
        if (alive()) loop.start(); else { face.state(face.state(), false); invalidate(); }
    }
    /** Part of a job that is done, 0..1; a negative number takes the ring away. */
    void progress(float part) {
        counting = part >= 0f; if (counting) { if (alive()) ring.go(MotionMath.clamp(part, 0f, 1f)); else ring.jump(MotionMath.clamp(part, 0f, 1f)); } else ring.jump(0f);
        if (alive()) loop.start(); else invalidate();
    }
    /** Loudness of her voice while she speaks. When nobody tells it, her mouth moves by itself as long as she speaks. */
    void speak(float loud) { heard = SystemClock.uptimeMillis(); face.speak(loud); if (alive()) loop.start(); }
    /** The mouth gets a new opening every 110 to 210 ms, never regular, now and then a short pause for breath. */
    private void talkNow() {
        if (face.state() != SPEAKING || !alive()) return;
        boolean breath = random.nextInt(9) == 0; if (SystemClock.uptimeMillis() - heard > 300) { face.speak(breath ? 0f : 0.25f + 0.75f * random.nextFloat()); loop.start(); }
        postDelayed(talk, breath ? 260 : 110 + random.nextInt(100));
    }
    /** The long blink that means "understood". */
    void understood() { if (alive()) { face.blink(true); loop.start(); news(); } }
    /** Something happened (a touch, a message): she is lively again for a minute. */
    void news() { news = SystemClock.uptimeMillis(); plan(); removeCallbacks(glance); if (alive()) postDelayed(glance, 6000 + random.nextInt(4000)); if (!acting) stir(0f); }
    /** Update 79: plans the next movement of her mood, at the earliest after so many seconds. */
    private void stir(float after) { removeCallbacks(act); acting = alive(); if (acting) postDelayed(act, Math.round((after + face.rest(random)) * 1000f)); }
    /** Update 79: every mood has its own movements: she nods, looks around, reads along the lines. A minute after the last event only a mood in which she works goes on, with longer pauses. */
    private void actNow() {
        boolean late = SystemClock.uptimeMillis() - news >= CALM; acting = alive() && (!late || face.busy()); if (!acting) return;
        float wait = face.act(random); if (shown == wanted && mark.to == 1f) mark.speed = -4.5f;   // the sign gives a small pulse with it
        loop.start(); postDelayed(act, Math.round(wait * (late ? 3000f : 1000f)));
    }

    /** The colour of a state that needs attention, also for the words next to the face; 0 = nothing special, use the normal colours. */
    static int signal(Motion.Look look, int state) {
        return state == WARNING ? (look.light ? 0xFF9A5B00 : 0xFFFFA83D) : state == ERROR ? (look.light ? look.danger : look.dangerText) : state == RESTING ? look.soft : 0;
    }
    private boolean advance(float s) {
        boolean more = face.step(s) | tint.step(s) | ring.step(s) | mark.step(s) | turn.step(s);
        if (shown != wanted && mark.to == 0f && mark.at < 0.05f) { shown = wanted; if (wanted != NO_SIGN) mark.go(1f); more = true; }
        return more;
    }
    private boolean alive() {
        if (!visible || !isAttachedToWindow() || Motion.off(getContext())) return false;
        PowerManager p = getContext().getSystemService(PowerManager.class); return p == null || !p.isPowerSaveMode();
    }
    private void plan() {
        removeCallbacks(blink);
        if (alive() && face.state() != RESTING && SystemClock.uptimeMillis() - news < CALM) postDelayed(blink, Math.round(face.nextBlink(random) * 1000f));
    }
    private void blinkNow() { if (!alive()) return; face.blink(false); loop.start(); plan(); }
    private void glanceNow() {
        if (!alive() || face.state() != READY && !away) return;
        away = !away && SystemClock.uptimeMillis() - news < CALM; face.glance(away ? (random.nextBoolean() ? 1f : -1f) * (0.22f + 0.18f * random.nextFloat()) : 0f, away ? 0.25f * (random.nextFloat() - 0.5f) : 0f); loop.start();
        if (away) postDelayed(glance, 500 + random.nextInt(700)); else if (SystemClock.uptimeMillis() - news < CALM) postDelayed(glance, 6000 + random.nextInt(4000));
    }
    @Override public void onVisibilityAggregated(boolean on) {
        super.onVisibilityAggregated(on); visible = on;
        if (on) { news(); if (face.state() == SPEAKING) postDelayed(talk, 90); if (wanted == HOURGLASS) postDelayed(flip, 1400); return; }
        removeCallbacks(blink); removeCallbacks(glance); removeCallbacks(back); removeCallbacks(talk); removeCallbacks(flip); removeCallbacks(act); acting = false; loop.stop(); shown = wanted; mark.jump(wanted != NO_SIGN ? 1f : 0f); turn.jump(Math.round(turn.to / 360f) * 360f); away = false; int colour = signal(look, base); if (colour != 0) signal = colour;
        face.state(base, false); tint.jump(colour != 0 ? 1f : 0f); ring.jump(ring.to);
    }

    @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
        size = Math.min(w - getPaddingLeft() - getPaddingRight(), h - getPaddingTop() - getPaddingBottom()); if (size <= 0f) return;
        head.setShader(new RadialGradient(0f, -0.22f * size, 0.75f * size, look.light ? 0xFFFFFFFF : 0xFF312E3D, look.light ? 0xFFEFEBF8 : 0xFF1A1822, Shader.TileMode.CLAMP));
    }
    /** Update 79: an eye is dark below the upper lid and light at the bottom, as light falls into a real eye. So the white light points shine. The shade has the height 1 and is laid over each eye. */
    private static Shader depth(int top, int middle, int bottom) { return new LinearGradient(0f, 0f, 0f, 1f, new int[]{top, middle, bottom}, new float[]{0f, 0.55f, 1f}, Shader.TileMode.CLAMP); }
    /** A darker and stronger tone of a colour, never a grey one. */
    private static int deep(int colour, double power) {
        int out = 0xFF; for (int k = 16; k >= 0; k -= 8) out = out << 8 | (int) Math.round(255 * Math.pow((colour >> k & 255) / 255.0, power)); return out;
    }
    @Override protected void onDraw(Canvas c) {
        float s = size; if (s <= 0f) return;
        MotionMath.Spring[] v = face.v; float edge = Math.max(0.75f * getResources().getDisplayMetrics().density, 0.018f * s), r = s / 2f - edge / 2f, t = MotionMath.clamp(tint.at, 0f, 1f);
        int colour = MotionMath.mixColor(look.accent, signal, t);
        c.save(); c.translate(getPaddingLeft() + (getWidth() - getPaddingLeft() - getPaddingRight()) / 2f, getPaddingTop() + (getHeight() - getPaddingTop() - getPaddingBottom()) / 2f);
        c.drawCircle(0f, 0f, r, head); rim.setColor(look.edge); rim.setStrokeWidth(edge); c.drawCircle(0f, 0f, r, rim);
        if (counting) { line.setColor(colour); line.setStrokeWidth(0.052f * s); float a = 0.474f * s; box.set(-a, -a, a, a); c.drawArc(box, -90f, 360f * MotionMath.clamp(ring.at, 0f, 1f), false, line); }
        c.save(); c.rotate(v[Machine.TILT].at);
        if (t > 0f && shaded != signal) { shaded = signal; plain.setShader(depth(deep(signal, look.light ? 1.15 : 1.7), deep(signal, look.light ? 1.0 : 1.15), MotionMath.mixColor(signal, 0xFFFFFFFF, look.light ? 0.36f : 0.45f))); }
        plain.setAlpha(Math.round(255f * t));
        lash.setColor(MotionMath.mixColor(lashColour(look), signal, t)); brow.setColor(MotionMath.mixColor(browColour(look), signal, t));
        for (int i = -1; i <= 1; i += 2) {
            Machine.eye(v, i, s, o); Machine.lashes(v, i, s, o, lashes, mid); Machine.brow(v, i, s, o, arch); Machine.light(v, o, light);
            Machine.turn(v, s, o, 2, 38, o[0], o[1]); Machine.turn(v, s, lashes, 0, Machine.LASHES, o[0], o[1]); Machine.turn(v, s, arch, 0, 6, 0f, 0f); Machine.turn(v, s, light, 0, 4, o[0], o[1]);
            float root = MotionMath.mix(0.0125f, 0.0085f, MotionMath.part(o[52], 0.35f, 0.9f)) * s;
            for (int n = 0; n < Machine.LASHES; n += 6) taper(c, lashes, n, root, 0.002f * s, lash);
            taper(c, arch, 0, 0.0155f * s, 0.007f * s, brow);
            path.rewind(); path.moveTo(o[2], o[3]);
            path.cubicTo(o[4], o[5], o[6], o[7], o[8], o[9]); path.quadTo(o[10], o[11], o[12], o[13]); path.cubicTo(o[14], o[15], o[16], o[17], o[18], o[19]); path.lineTo(o[20], o[21]);
            path.cubicTo(o[22], o[23], o[24], o[25], o[26], o[27]); path.quadTo(o[28], o[29], o[30], o[31]); path.cubicTo(o[32], o[33], o[34], o[35], o[36], o[37]); path.close();
            float high = (o[9] + o[13]) / 2f, shut = MotionMath.part(o[52], 0.25f, 0.8f); shade.setScale(1f, Math.max(0.19f * s, (o[27] + o[31]) / 2f - high)); shade.postTranslate(0f, high);
            if (t < 1f) { eye.getShader().setLocalMatrix(shade); c.drawPath(path, eye); } if (t > 0f) { plain.getShader().setLocalMatrix(shade); c.drawPath(path, plain); }
            if (shut > 0f) { int full = lash.getAlpha(); lash.setAlpha(Math.round(full * shut)); c.drawPath(path, lash); lash.setAlpha(full); }   // a closed eye is one line in the colour of her lashes
            if (light[6] > 0.01f) {   // Update 79: the white light points
                shine.setColor(0xFFFFFFFF); shine.setAlpha(Math.round(245f * light[6])); c.drawCircle(light[0], light[1], light[4], shine);
                shine.setAlpha(Math.round(205f * light[6])); c.drawCircle(light[2], light[3], light[5], shine);
            }
        }
        mouth(c, s, v, MotionMath.mixColor(mouthColour(look), signal, t)); c.restore();
        badge(c, s, edge, colour); c.restore();
    }
    /** Update 79: the small badge at the top right with her sign. u is its radius; every sign fits into it. */
    private void badge(Canvas c, float s, float edge, int colour) {
        float m = mark.at; if (shown == NO_SIGN || m < 0.02f) return;
        float u = Machine.SIGN * s, x = Machine.SIGN_AT * s, y = -x;
        c.save(); c.translate(x, y); c.scale(m, m); c.rotate(-50f * (1f - MotionMath.clamp(m, 0f, 1f)));   // it turns a little while it comes and goes
        c.drawCircle(0f, 0f, u, badge); rim.setStrokeWidth(edge); c.drawCircle(0f, 0f, u, rim);
        ink.setColor(colour); ink.setStrokeWidth(0.15f * u); fill.setColor(colour); glyph.setColor(colour);
        switch (shown) {
            case HOURGLASS: {
                float a = turn.at % 180f; c.save(); c.rotate(turn.at);
                path.rewind(); path.moveTo(-0.36f * u, -0.56f * u); path.lineTo(0.36f * u, -0.56f * u); path.lineTo(0.05f * u, -0.02f * u); path.lineTo(0.36f * u, 0.56f * u); path.lineTo(-0.36f * u, 0.56f * u); path.lineTo(-0.05f * u, -0.02f * u); path.close(); c.drawPath(path, ink);
                c.drawLine(-0.5f * u, -0.62f * u, 0.5f * u, -0.62f * u, ink); c.drawLine(-0.5f * u, 0.62f * u, 0.5f * u, 0.62f * u, ink);
                if (a < 25f || a > 155f) { float g = turn.at % 360f > 90f && turn.at % 360f < 270f ? -1f : 1f;   // the sand lies at the bottom, whichever end is down
                    path.rewind(); path.moveTo(-0.24f * u, 0.5f * u * g); path.lineTo(0.24f * u, 0.5f * u * g); path.lineTo(0f, 0.2f * u * g); path.close(); c.drawPath(path, fill);
                    path.rewind(); path.moveTo(-0.13f * u, -0.3f * u * g); path.lineTo(0.13f * u, -0.3f * u * g); path.lineTo(0f, -0.1f * u * g); path.close(); c.drawPath(path, fill); }
                c.restore(); break;
            }
            case ASK: text(c, "?", 1.35f * u, 0.47f * u); break;
            case BANG: text(c, "!", 1.35f * u, 0.47f * u); break;
            case ZED: text(c, "z", 1.25f * u, 0.36f * u); break;
            case SLEEP: { c.save(); c.translate(-0.26f * u, 0.18f * u); text(c, "z", 0.85f * u, 0.25f * u); c.restore(); c.save(); c.translate(0.22f * u, -0.18f * u); text(c, "z", 1.05f * u, 0.3f * u); c.restore(); break; }
            case LOOK: Motion.magnifier(c, 0f, 0f, 1.35f * u, ink); break;
            case TICK: Motion.tick(c, 0f, 0f, 1.6f * u, ink, path); break;
            case SPARKS: star4(c, -0.12f * u, 0.08f * u, 0.6f * u); star4(c, 0.42f * u, -0.4f * u, 0.3f * u); break;
            case STAR: {
                path.rewind(); for (int k = 0; k < 10; k++) { double a = Math.PI * k / 5 - Math.PI / 2; float r = (k % 2 == 0 ? 0.68f : 0.3f) * u; if (k == 0) path.moveTo((float) Math.cos(a) * r, (float) Math.sin(a) * r + 0.05f * u); else path.lineTo((float) Math.cos(a) * r, (float) Math.sin(a) * r + 0.05f * u); }
                path.close(); c.drawPath(path, fill); break;
            }
            case SOUND: {
                c.drawCircle(-0.36f * u, 0f, 0.11f * u, fill);
                box.set(-0.36f * u - 0.42f * u, -0.42f * u, -0.36f * u + 0.42f * u, 0.42f * u); c.drawArc(box, -45f, 90f, false, ink);
                box.set(-0.36f * u - 0.78f * u, -0.78f * u, -0.36f * u + 0.78f * u, 0.78f * u); c.drawArc(box, -42f, 84f, false, ink); break;
            }
            case PAGE: {
                box.set(-0.42f * u, -0.56f * u, 0.42f * u, 0.56f * u); c.drawRoundRect(box, 0.12f * u, 0.12f * u, ink);
                for (int k = 0; k < 3; k++) { float ly = (-0.24f + 0.24f * k) * u; c.drawLine(-0.2f * u, ly, (k == 2 ? 0.06f : 0.2f) * u, ly, ink); } break;
            }
            case ALERT: {
                path.rewind(); path.moveTo(0f, -0.6f * u); path.lineTo(0.62f * u, 0.5f * u); path.lineTo(-0.62f * u, 0.5f * u); path.close(); c.drawPath(path, ink);
                c.drawLine(0f, -0.16f * u, 0f, 0.13f * u, ink); c.drawCircle(0f, 0.32f * u, 0.08f * u, fill); break;
            }
            case DROP: {
                path.rewind(); path.moveTo(0f, -0.62f * u); path.cubicTo(0.18f * u, -0.3f * u, 0.46f * u, -0.02f * u, 0.46f * u, 0.22f * u); path.cubicTo(0.46f * u, 0.48f * u, 0.25f * u, 0.64f * u, 0f, 0.64f * u);
                path.cubicTo(-0.25f * u, 0.64f * u, -0.46f * u, 0.48f * u, -0.46f * u, 0.22f * u); path.cubicTo(-0.46f * u, -0.02f * u, -0.18f * u, -0.3f * u, 0f, -0.62f * u); path.close(); c.drawPath(path, fill); break;
            }
            default: break;
        }
        c.restore();
    }
    private void text(Canvas c, String t, float size, float base) { glyph.setTextSize(size); c.drawText(t, 0f, base, glyph); }
    private void star4(Canvas c, float x, float y, float r) {
        float k = 0.18f * r; path.rewind(); path.moveTo(x, y - r); path.quadTo(x + k, y - k, x + r, y); path.quadTo(x + k, y + k, x, y + r); path.quadTo(x - k, y + k, x - r, y); path.quadTo(x - k, y - k, x, y - r); path.close(); c.drawPath(path, fill);
    }
    /** Update 79: a bent line (start, bend, end from p[n]) that gets thinner: a is half its width at the start, b at the end. For lashes and brows. */
    private void taper(Canvas c, float[] p, int n, float a, float b, Paint paint) {
        float x0 = p[n], y0 = p[n + 1], x1 = p[n + 2], y1 = p[n + 3], x2 = p[n + 4], y2 = p[n + 5], m = (a + b) / 2f;
        float l0 = Math.max(1e-4f, (float) Math.hypot(x1 - x0, y1 - y0)), l1 = Math.max(1e-4f, (float) Math.hypot(x2 - x1, y2 - y1)), l = Math.max(1e-4f, (float) Math.hypot(x2 - x0, y2 - y0));
        float ax = -(y1 - y0) / l0, ay = (x1 - x0) / l0, bx = -(y2 - y1) / l1, by = (x2 - x1) / l1, mx = -(y2 - y0) / l, my = (x2 - x0) / l;
        path.rewind(); path.moveTo(x0 + ax * a, y0 + ay * a); path.quadTo(x1 + mx * m, y1 + my * m, x2 + bx * b, y2 + by * b); path.lineTo(x2 - bx * b, y2 - by * b); path.quadTo(x1 - mx * m, y1 - my * m, x0 - ax * a, y0 - ay * a); path.close();
        c.drawPath(path, paint); c.drawCircle(x0, y0, a, paint); c.drawCircle(x2, y2, b, paint);
    }
    /** Update 79: her mouth is always one closed shape between two bent lines, thin at its corners: a line when it is closed, dark inside when it is open. */
    private void mouth(Canvas c, float s, MotionMath.Spring[] v, int colour) {
        float[] m = lips; Machine.mouth(v, s, m); Machine.turn(v, s, m, 0, 14, 0f, 0f); float open = m[14];
        path.rewind(); path.moveTo(m[0], m[1]); path.cubicTo(m[2], m[3], m[4], m[5], m[6], m[7]); path.cubicTo(m[8], m[9], m[10], m[11], m[12], m[13]); path.close();
        lip.setColor(colour); lip.setStrokeWidth(Machine.LIP * s * (1f + 0.75f * open)); c.drawPath(path, lip);
        if (open > 0.02f) { fill.setColor(MotionMath.mixColor(colour, 0xFF2A0610, 0.78f)); fill.setAlpha(Math.round(255f * open)); c.drawPath(path, fill);
            float tongue = open * MotionMath.part(v[Machine.SMILE].at, 0.28f, 0.4f), wide = m[6] - m[0], deep = (m[9] + m[11]) / 2f * 0.75f + (m[1] + m[7]) / 8f; if (tongue < 0.02f) return;
            c.save(); c.clipPath(path); fill.setColor(MotionMath.mixColor(colour, 0xFFFFFFFF, 0.20f)); fill.setAlpha(Math.round(255f * tongue));
            box.set(m[0] + 0.20f * wide, deep - 0.20f * wide, m[6] - 0.20f * wide, deep + 0.30f * wide); c.drawOval(box, fill); c.restore(); }
    }

    /** The same face as a still picture, for notifications, old messages and lists. Main thread only. */
    static Bitmap still(Context c, Motion.Look look, int state, int px) {
        FaceView v = new FaceView(c, look); v.face.state(state, false); v.wanted = v.shown = sign(state); v.mark.jump(v.shown != NO_SIGN ? 1f : 0f); v.signal = signal(look, state); v.tint.jump(v.signal != 0 ? 1f : 0f); v.layout(0, 0, px, px);
        Bitmap b = Bitmap.createBitmap(px, px, Bitmap.Config.ARGB_8888); v.draw(new Canvas(b)); return b;
    }

    /** The pose for a mood word of native_mind.py. */
    static int poseOf(String mood) {
        switch (mood) {
            case "hot": return WARNING;
            case "tired": return TIRED;
            case "surprised": return SURPRISED;
            case "stuck": case "unsure": return UNSURE;
            case "content": return PROUD;   // her last piece of work passed its check
            case "curious": return CURIOUS;
            case "focused": return FOCUSED;
            default: return READY;
        }
    }
    /** Update 79: the line under her name says that she reads: then her eyes follow the lines. */
    static boolean reads(String line) { return READS.matcher(line).find(); }
    private static final java.util.regex.Pattern READS = java.util.regex.Pattern.compile("^(?:Reading|I read|Researching|Lese|Ich lese|Recherchiere) ");
    /** How long a short expression is shown before she goes back to what she is doing, in ms; 0 = as long as it is true. Strong looks wear out when they stay. */
    static int shown(int pose) { return pose == SURPRISED ? 900 : pose == DONE ? 1600 : pose == PROUD ? 2400 : pose == CURIOUS || pose == SURE ? 2500 : pose == UNSURE ? 8000 : 0; }
    /**
     * Energy, curiosity and confidence for {@link #mood}, from the needs of native_mind.py (0 = fine, 1 = strong, below 0 = not measured).
     * A full battery makes her a little lively, not excited. What was not measured stays neutral: she shows nothing that is not true.
     */
    static float[] inner(float energy, float coolness, float curiosity, float certainty) {
        float body = Math.max(energy, coolness);
        return new float[]{body < 0f ? 0.5f : 0.65f - 0.65f * Math.min(1f, body), curiosity < 0f ? 0.5f : Math.min(1f, curiosity), certainty < 0f ? 0.5f : 0.75f - 0.6f * Math.min(1f, certainty)};
    }

    /** Everything that moves, as plain numbers without Android, so it can be tested on a computer.
     * An eye is always ONE closed shape of four soft corners and two bent edges. Open, half closed, closed and smiling are
     * the same shape with other numbers, so nothing ever jumps. Lengths are parts of the face diameter, angles are degrees.
     * Call {@link #step} for every frame while it returns true.
     */
    static final class Machine {
        /** The numbers of a pose. UP and LOW: part of the eye covered by the upper and the lower lid; ANGLE: + = inner end lower. */
        static final int SIZE = 0, OPEN = 1, GAZE_X = 2, GAZE_Y = 3, TILT = 4, RISE = 5, UP_L = 6, UP_R = 7, ANGLE_L = 8, ANGLE_R = 9, LOW_L = 10, LOW_R = 11, ARCH = 12, SHUT = 13, CURL = 14, MOUTH = 15, SMILE = 16, SPEAK = 17, SHIFT = 18, SKEW = 19, SHAPE = 20, BROW = 21, COUNT = 22;

        private static final float[][] POSE = {
            {1, 1, 0, 0, 0, 0, .04f, .04f, 0, 0, .04f, .04f, .4f, 0, -.6f, .25f, .45f, 0, 0, 0, .75f, 0}, // READY: ready
            {1, 1.02f, 0, .55f, 0, 0, 0, 0, -3, -3, .04f, .04f, .4f, 0, -.6f, .17f, .45f, 0, 0, 0, .95f, .008f}, // LISTENING: listening
            {1, 1, -.6f, -.75f, 0, 0, .14f, .14f, -4, -4, .06f, .06f, .3f, 0, -.6f, .14f, .12f, 0, -.03f, -.45f, .6f, .004f}, // THINKING: thinking
            {1, 1, -.65f, .45f, 0, 0, .32f, .32f, 2, 2, 0, 0, .2f, 0, -.6f, .16f, .25f, 0, 0, 0, .7f, 0}, // READING: reading
            {1, 1, 0, .2f, 0, 0, .25f, .25f, 9, 9, .14f, .14f, 0, 0, -.6f, .17f, .05f, 0, 0, 0, .35f, -.012f}, // FOCUSED: focused
            {1.04f, 1, .22f, -.1f, 6, 0, 0, 0, -4, -4, 0, 0, 0, 0, -.6f, .15f, .25f, .34f, 0, 0, 1, .008f}, // CURIOUS: curious
            {1, 1, 0, 0, 0, -.015f, .05f, .05f, 3, 3, .22f, .22f, .5f, 0, -.6f, .27f, .6f, 0, 0, -.55f, .85f, .004f}, // SURE: sure
            {1, 1, 0, 0, 0, -.015f, 0, 0, 0, 0, 0, 0, 0, 1, .95f, .3f, 1, .42f, 0, 0, .7f, .008f}, // DONE: happy, done: two soft arches (Update 79)
            {1, 1, 0, 0, 0, -.03f, .05f, .05f, 0, 0, .36f, .36f, .9f, 0, -.6f, .29f, .85f, 0, 0, -.25f, 1, .006f}, // PROUD: proud
            {1, 1, -.4f, .3f, -6, 0, .14f, .14f, -8, -8, .03f, .03f, 0, 0, -.6f, .2f, 0, 0, 0, .9f, .85f, .004f}, // UNSURE: both eyes alike (Update 79): unsure
            {1, 1, 0, .3f, 0, .03f, .46f, .46f, -7, -7, 0, 0, 0, 0, -.6f, .16f, -.25f, 0, 0, 0, .75f, -.006f}, // TIRED: tired
            {1, 1, 0, 0, 0, .035f, 0, 0, 0, 0, 0, 0, 0, 1, -.7f, .16f, .4f, 0, 0, 0, .7f, 0}, // RESTING: resting
            {1.1f, 1, 0, 0, 0, 0, 0, 0, -4, -4, 0, 0, 0, 0, -.6f, .15f, 0, .7f, 0, 0, 1, .008f}, // SURPRISED: surprised
            {1, 1, .35f, -.6f, 0, 0, .06f, .06f, 0, 0, .04f, .04f, .3f, 0, -.6f, .17f, .4f, 0, 0, 0, .7f, .004f}, // UPDATING: updating 64 %
            {1, 1, 0, .05f, 0, 0, .03f, .03f, 0, 0, .06f, .06f, .4f, 0, -.6f, .21f, .4f, .62f, 0, 0, .85f, .004f}, // SPEAKING: speaking
            {1, 1, 0, .1f, 0, 0, .16f, .16f, -14, -14, 0, 0, 0, 0, -.6f, .19f, -.5f, 0, 0, .25f, .7f, 0}, // WARNING: warning
            {1, 1, 0, .6f, -5, 0, .24f, .24f, -18, -18, .06f, .06f, 0, 0, -.6f, .19f, -.75f, 0, 0, 0, .9f, 0}, // ERROR: error, sorry
        };
        /**
         * Update 79: her movements. For every mood first the one that belongs to the change into it, then the ones that come now and then while it lasts.
         * Four numbers each: time in seconds, which number of the pose, how far it goes away from the pose, tempo (1 = as usual, less = slower). 0 brings it back.
         */
        private static final float[][][] MOVES = {
            {{0, BROW, .012f, 1, .24f, BROW, 0, 1}, // READY: a short greeting with the brows
                {0, SMILE, .3f, .8f, 0, LOW_L, .09f, .8f, 0, LOW_R, .09f, .8f, 0, BROW, .008f, 1, 1.1f, SMILE, 0, .7f, 1.1f, LOW_L, 0, .7f, 1.1f, LOW_R, 0, .7f, 1.1f, BROW, 0, 1},
                {0, TILT, 4, .8f, 0, GAZE_X, .14f, .8f, .1f, SMILE, .18f, 1, 1.3f, TILT, 0, .8f, 1.3f, GAZE_X, 0, .8f, 1.4f, SMILE, 0, 1},
                {0, TILT, -4, .8f, 0, GAZE_X, -.14f, .8f, .1f, SMILE, .18f, 1, 1.3f, TILT, 0, .8f, 1.3f, GAZE_X, 0, .8f, 1.4f, SMILE, 0, 1},
                {0, BROW, .014f, 1, 0, GAZE_Y, -.25f, .8f, .55f, BROW, 0, 1, .75f, GAZE_Y, 0, .8f}},
            {{0, BROW, .014f, 1, .05f, TILT, -4, .9f, .45f, BROW, 0, 1, .9f, TILT, 0, .8f}, // LISTENING: leans to the owner, then nods
                {0, RISE, .02f, 1.3f, 0, GAZE_Y, .2f, .8f, .16f, RISE, 0, 1.3f, .16f, GAZE_Y, 0, .8f, .38f, RISE, .015f, 1.3f, .54f, RISE, 0, 1.3f},
                {0, TILT, 5, .8f, 0, BROW, .01f, 1, 1.4f, TILT, 0, .8f, 1.4f, BROW, 0, 1},
                {0, TILT, -5, .8f, 0, BROW, .01f, 1, .3f, SMILE, .2f, 1, 1.4f, TILT, 0, .8f, 1.4f, BROW, 0, 1, 1.4f, SMILE, 0, 1}},
            {{.16f, BROW, .012f, 1, .5f, BROW, 0, 1}, // THINKING: her eyes wander
                {0, GAZE_X, 1.15f, .6f, 0, SHIFT, .055f, .9f, 0, TILT, 4, .8f, 1.25f, GAZE_X, 0, .6f, 1.25f, SHIFT, 0, .9f, 1.25f, TILT, 0, .8f},
                {0, GAZE_X, .6f, .6f, 0, GAZE_Y, -.15f, .6f, 0, BROW, .014f, 1, 0, MOUTH, -.03f, 1, .9f, BROW, 0, 1, .9f, GAZE_X, 0, .6f, .9f, GAZE_Y, 0, .6f, .9f, MOUTH, 0, 1},
                {0, UP_L, .12f, .8f, 0, UP_R, .12f, .8f, 0, LOW_L, .06f, .8f, 0, LOW_R, .06f, .8f, 0, BROW, -.010f, 1, .9f, UP_L, 0, .8f, .9f, UP_R, 0, .8f, .9f, LOW_L, 0, .8f, .9f, LOW_R, 0, .8f, .9f, BROW, 0, 1}},
            {{.2f, GAZE_Y, .1f, 1, .5f, GAZE_Y, 0, 1}, // READING: along two lines, word by word
                {0, GAZE_X, .22f, 1, .17f, GAZE_X, .46f, 1, .36f, GAZE_X, .68f, 1, .52f, GAZE_X, .92f, 1, .76f, GAZE_X, 0, .7f, .76f, GAZE_Y, .16f, .7f, .98f, GAZE_X, .25f, 1, 1.15f, GAZE_X, .5f, 1, 1.34f, GAZE_X, .72f, 1, 1.5f, GAZE_X, .95f, 1, 1.74f, GAZE_X, 0, .7f, 1.74f, GAZE_Y, 0, .7f},
                {0, GAZE_X, .25f, 1, .18f, GAZE_X, .5f, 1, .34f, BROW, .016f, 1, .34f, UP_L, -.1f, 1, .34f, UP_R, -.1f, 1, .62f, GAZE_X, .75f, 1, .8f, BROW, 0, 1, .8f, UP_L, 0, .8f, .8f, UP_R, 0, .8f, .96f, GAZE_X, 0, .7f}},
            {{.1f, UP_L, .07f, 1, .1f, UP_R, .07f, 1, .1f, BROW, -.008f, 1, .5f, UP_L, 0, 1, .5f, UP_R, 0, 1, .5f, BROW, 0, 1}, // FOCUSED: a sharper look, then a check to both sides
                {0, UP_L, .09f, .8f, 0, UP_R, .09f, .8f, 0, LOW_L, .06f, .8f, 0, LOW_R, .06f, .8f, .85f, UP_L, 0, .8f, .85f, UP_R, 0, .8f, .85f, LOW_L, 0, .8f, .85f, LOW_R, 0, .8f},
                {0, GAZE_X, -.4f, .8f, .5f, GAZE_X, .4f, .7f, 1.05f, GAZE_X, 0, .8f},
                {0, RISE, .014f, 1.3f, 0, GAZE_Y, .25f, .8f, .5f, RISE, 0, 1, .5f, GAZE_Y, 0, .8f}},
            {{0, BROW, .016f, 1, .02f, TILT, 3, 1, .3f, TILT, 0, 1, .4f, BROW, 0, 1}, // CURIOUS: the head goes from one side to the other
                {0, TILT, -12, .85f, 0, GAZE_X, -.44f, .6f, .05f, BROW, .012f, 1, 1, TILT, 0, .85f, 1, GAZE_X, 0, .6f, 1, BROW, 0, 1}},
            {{.08f, RISE, .024f, 1.3f, .08f, GAZE_Y, .22f, .8f, .26f, RISE, -.006f, 1.3f, .26f, GAZE_Y, 0, .8f, .44f, RISE, 0, 1}, // SURE: a clear nod
                {0, RISE, .02f, 1.3f, 0, BROW, .01f, 1, .18f, RISE, 0, 1.3f, .4f, BROW, 0, 1}},
            {{.06f, RISE, .012f, 1.6f, .15f, RISE, -.042f, 1.5f, .15f, TILT, -4, 1, .34f, RISE, .006f, 1.5f, .46f, RISE, -.03f, 1.5f, .46f, TILT, 4, 1, .64f, RISE, 0, 1.2f, .74f, TILT, 0, 1}, // DONE: two hops for joy, then she sways
                {0, TILT, -5, 1, 0, RISE, -.016f, 1.4f, .18f, RISE, 0, 1.4f, .32f, TILT, 5, 1, .32f, RISE, -.016f, 1.4f, .5f, RISE, 0, 1.4f, .68f, TILT, 0, 1}},
            {{.05f, RISE, .012f, 1.4f, .18f, RISE, -.018f, 1, .18f, TILT, -3, .8f, 1, RISE, 0, .7f, 1, TILT, 0, .7f}, // PROUD: grows a little
                {0, LOW_L, .08f, .7f, 0, LOW_R, .08f, .7f, 0, SMILE, .15f, .8f, 0, BROW, .008f, 1, .9f, LOW_L, 0, .7f, .9f, LOW_R, 0, .7f, .9f, SMILE, 0, .8f, .9f, BROW, 0, 1}},
            {{.2f, SKEW, -.7f, .8f, .5f, SKEW, 0, .8f}, // UNSURE: looks to one side, then to the other
                {0, TILT, 11, .6f, 0, GAZE_X, .8f, .4f, 0, BROW, .01f, 1, 1.15f, TILT, 0, .6f, 1.15f, GAZE_X, 0, .4f, 1.15f, BROW, 0, 1},
                {0, SKEW, -.7f, .8f, .3f, SKEW, 0, .8f, .6f, SKEW, -.7f, .8f, .9f, SKEW, 0, .8f}},
            {{.1f, UP_L, .16f, .4f, .1f, UP_R, .16f, .4f, .1f, RISE, .008f, .5f, .8f, UP_L, 0, .6f, .8f, UP_R, 0, .6f, .8f, RISE, 0, .6f}, // TIRED: the lids sink; later a yawn, a nod off with a start, a slow look
                {0, SPEAK, .8f, .3f, 0, UP_L, .3f, .3f, 0, UP_R, .3f, .3f, 0, BROW, .018f, .4f, 0, RISE, -.014f, .4f, 1.05f, SPEAK, 0, .45f, 1.05f, UP_L, 0, .3f, 1.05f, UP_R, 0, .3f, 1.05f, BROW, 0, .5f, 1.05f, RISE, 0, .4f},
                {0, UP_L, .34f, .12f, 0, UP_R, .34f, .12f, 0, RISE, .03f, .2f, 1.6f, UP_L, -.1f, 1, 1.6f, UP_R, -.1f, 1, 1.6f, RISE, -.012f, 1.2f, 1.6f, BROW, .02f, 1, 2.1f, UP_L, 0, .4f, 2.1f, UP_R, 0, .4f, 2.1f, RISE, 0, .5f, 2.1f, BROW, 0, .6f},
                {0, UP_L, .22f, .2f, 0, UP_R, .22f, .2f, 1.1f, UP_L, 0, .5f, 1.1f, UP_R, 0, .5f},
                {0, GAZE_X, .35f, .3f, 0, TILT, 4, .5f, 1.6f, GAZE_X, 0, .3f, 1.6f, TILT, 0, .5f}},
            {{.2f, RISE, .01f, .3f, 1, RISE, 0, .3f}, // RESTING: slow breath
                {0, RISE, -.013f, .13f, 0, BROW, .005f, .2f, 1.6f, RISE, 0, .13f, 1.6f, BROW, 0, .2f}},
            {{0, SIZE, .10f, 1.5f, 0, RISE, -.03f, 1.6f, 0, BROW, .014f, 1, .13f, SIZE, 0, 1, .16f, RISE, 0, 1.2f, .34f, BROW, 0, 1}, // SURPRISED: the eyes jump open
                {0, TILT, 3, 1.6f, .09f, TILT, -3, 1.6f, .18f, TILT, 0, 1.6f}},
            {{.2f, BROW, .01f, 1, .5f, BROW, 0, 1}, // UPDATING: her eyes go once around the ring
                {0, GAZE_X, .3f, .4f, 0, GAZE_Y, .6f, .4f, .32f, GAZE_X, -.35f, .4f, .32f, GAZE_Y, 1.15f, .4f, .64f, GAZE_X, -1, .4f, .64f, GAZE_Y, .6f, .4f, .96f, GAZE_X, -.7f, .4f, .96f, GAZE_Y, .05f, .4f, 1.3f, GAZE_X, 0, .4f, 1.3f, GAZE_Y, 0, .4f}},
            {{0, BROW, .012f, 1, .3f, BROW, 0, 1}, // SPEAKING: brows and head go with the words
                {0, BROW, .014f, 1, 0, RISE, -.013f, 1.4f, .16f, RISE, .004f, 1.4f, .3f, BROW, 0, 1, .32f, RISE, 0, 1},
                {0, TILT, 4, .8f, 0, GAZE_X, .16f, .7f, .95f, TILT, 0, .8f, .95f, GAZE_X, 0, .7f},
                {0, TILT, -4, .8f, 0, GAZE_X, -.16f, .7f, .95f, TILT, 0, .8f, .95f, GAZE_X, 0, .7f},
                {0, RISE, .015f, 1.3f, .15f, RISE, 0, 1.3f},
                {0, GAZE_X, -.45f, .7f, 0, GAZE_Y, -.35f, .7f, .6f, GAZE_X, 0, .7f, .6f, GAZE_Y, 0, .7f}},
            {{.2f, GAZE_X, -.3f, .7f, .32f, GAZE_X, .3f, .7f, .44f, GAZE_X, -.2f, .7f, .56f, GAZE_X, 0, .7f}, // WARNING: a short shake: look here
                {0, BROW, .014f, 1, 0, RISE, -.013f, 1.3f, .26f, BROW, 0, 1, .26f, RISE, 0, 1}},
            {{.2f, GAZE_X, -.55f, .22f, .52f, GAZE_X, .55f, .22f, .84f, GAZE_X, -.35f, .22f, 1.16f, GAZE_X, 0, .22f}, // ERROR: a slow no, then a sigh
                {0, RISE, -.012f, .5f, 0, BROW, .01f, .5f, .55f, RISE, .022f, .35f, .55f, UP_L, .14f, .4f, .55f, UP_R, .14f, .4f, .55f, BROW, 0, .5f, 1.5f, RISE, 0, .4f, 1.5f, UP_L, 0, .4f, 1.5f, UP_R, 0, .4f}},
        };
        /** Seconds between two movements of a mood: the least, and how much longer it may be. */
        private static final float[][] REST = {{2, 2.8f}, {1.4f, 2}, {1.2f, 1.8f}, {.2f, .4f}, {1, 1.6f}, {.7f, .7f}, {1.2f, 1}, {.3f, .3f}, {1, 1}, {.8f, 1}, {2.5f, 3.5f}, {.6f, .5f}, {.5f, .3f}, {.8f, 1}, {.4f, 1}, {2, 2}, {1.6f, 2}};
        /** For every number: pace in rad/s, damping, delay in seconds when the change is seen. Eyes first, then head, then mouth. */
        private static final float[][] FEEL = {
            {26, .72f, 0}, {26, .72f, 0}, {52, .9f, 0}, {52, .9f, 0}, {13, .60f, .05f}, {15, .66f, .03f}, {30, .85f, 0}, {30, .85f, 0}, {30, .85f, 0}, {30, .85f, 0}, {30, .85f, 0}, {30, .85f, 0}, {30, .85f, 0}, {24, .8f, 0}, {30, .85f, 0}, {22, .74f, .06f}, {20, .64f, .06f}, {22, .80f, .06f}, {20, .74f, .06f}, {20, .74f, .06f}, {20, .9f, .04f}, {30, .56f, 0}
        };

        static final float EYE_W = 0.180f, EYE_H = 0.262f, EYE_X = 0.182f, EYE_Y = -0.05f, MOUTH_Y = 0.222f, LINE = 0.05f;
        /** Length of the number list that {@link #eye} fills. 50..: half width, highest point, how closed, bottom, slope of the upper lid, bend of the closed line; from 56 on it is work space. */
        static final int EYE = 60;
        /** Update 79: the mouth line is smaller and thinner than in Update 78. LASHES: two lashes per eye, each a bent line with six numbers (root, bend, tip). */
        static final float SMALL = 0.8f, LIP = 0.027f;
        static final int LASHES = 12, LIPS = 15;
        /** The sign at the top right: its radius and its place to the right and up. It swings over by 8 % when it comes, and even then nothing of it is cut off. */
        static final float SIGN = 0.102f, SIGN_AT = 0.379f;
        /** How tense a round corner is: 0.5523 is a quarter of a circle or of an oval, towards 1 the same curve becomes a soft square. */
        private static final float OVAL = 0.5523f, SQUARE = 0.80f, LID = 0.90f;

        /**
         * One eye. i = -1 left, 1 right; s = face diameter. o[0], o[1] is the centre; then relative to it: left side (2, 3), corner (4..9),
         * upper edge as a quad (10..13), corner (14..19), right side (20, 21), corner (22..27), lower edge (28..31), corner (32..37).
         * Update 79: an open eye has no straight part at all. Its four corners meet in the middle, so it is one soft curve: an oval or a soft square (SHAPE).
         * A lid makes only its own half flat, the other half stays round, like the lid of a real eye.
         */
        static void eye(MotionMath.Spring[] v, int i, float s, float[] o) {
            int r = i > 0 ? 1 : 0;
            float k = v[SIZE].at, shut = v[SHUT].at;   // Update 79: both eyes keep one size; an eye that grew when she looked aside looked odd
            float x = EYE_W * s * k * (1f + 0.18f * shut) / 2f, h = EYE_H * s * k * v[OPEN].at, line = LINE * s * MotionMath.mix(0.78f, 1f, MotionMath.part(v[CURL].at, 0f, 0.5f));
            o[0] = i * EYE_X * s;   // Update 79: where she looks comes from turn(), like a real face that turns, not from a shift
            o[1] = (EYE_Y + v[RISE].at) * s;
            float up = v[UP_L + r].at, low = v[LOW_L + r].at, seen = Math.max(0f, 1f - up - low) * (1f - shut), closed = MotionMath.part(0.36f - seen, 0f, 0.30f);
            float yt = -h / 2f + h * (up + (1f - up - low) * 0.62f * shut), yb = yt + h * seen, mid = (yt + yb) / 2f;
            if (yb - yt < line) { yt = mid - line / 2f; yb = mid + line / 2f; }
            float tall = yb - yt, a = MotionMath.clamp((float) Math.tan(Math.toRadians(v[ANGLE_L + r].at)) * -i * x * (1f - shut), -0.38f * tall, 0.38f * tall);
            float upper = MotionMath.part(up, 0f, 0.34f), lower = MotionMath.part(low, 0f, 0.30f), smile = MotionMath.part(MotionMath.clamp(v[ARCH].at, 0f, 1f) * lower, 0.3f, 1f) * (1f - closed);
            float curl = closed * v[CURL].at * 0.075f * s, soft = MotionMath.mix(SQUARE, OVAL, MotionMath.clamp(v[SHAPE].at, 0f, 1f)), cap = Math.min(x, tall / 2f);
            float rt = MotionMath.mix(x, cap, closed), rb = MotionMath.mix(x * (1f - 0.60f * smile), cap, closed);
            edge(-x, yt - a, x, yt + a, curl, rt, rt, o, 38, 56);
            edge(x, yb, -x, yb, curl + smile * 0.13f * h, rb, rb, o, 44, 58);
            // the corner points: where the ends of the two edges would meet the sides
            float tl = o[39] + o[56] * (-x - o[38]), tr = o[43] + o[57] * (x - o[42]), br = o[45] + o[58] * (x - o[44]), bl = o[49] + o[59] * (-x - o[48]);
            float wide = 0.48f + 0.24f * (lower - upper), sl = tl + (bl - tl) * wide, sr = tr + (br - tr) * wide;   // the widest point goes away from the lid
            float ta = MotionMath.mix(MotionMath.mix(soft, LID, upper), OVAL, closed), ts = MotionMath.mix(MotionMath.mix(soft, 0.72f, upper), OVAL, closed);
            float bowl = (soft + OVAL) / 2f, ba = MotionMath.mix(MotionMath.mix(bowl, 0.76f, lower * (1f - smile)), OVAL, closed), bs = MotionMath.mix(MotionMath.mix(bowl, 0.66f, lower), OVAL, closed);
            o[2] = -x; o[3] = sl;
            corner(-x, sl, -x, tl, o[38], o[39], ts, ta, o, 4);
            o[10] = o[40]; o[11] = o[41]; o[12] = o[42]; o[13] = o[43];
            corner(o[42], o[43], x, tr, x, sr, ta, ts, o, 14);
            o[20] = x; o[21] = sr;
            corner(x, sr, x, br, o[44], o[45], bs, ba, o, 22);
            o[28] = o[46]; o[29] = o[47]; o[30] = o[48]; o[31] = o[49];
            corner(o[48], o[49], -x, bl, -x, sl, ba, bs, o, 32);
            o[50] = x; o[51] = yt - 0.6f * Math.abs(a); o[52] = closed; o[53] = yb; o[54] = a / x; o[55] = curl;
        }
        /** A bent edge between two corners, cut where the round corners begin: start, control point, end; then into m, m + 1 how steep it is at both ends. */
        private static void edge(float x0, float y0, float x2, float y2, float rise, float ra, float rb, float[] o, int n, int m) {
            float x1 = (x0 + x2) / 2f, y1 = (y0 + y2) / 2f - 2f * rise, l = Math.abs(x2 - x0), t = Math.min(0.5f, ra / l), u = 1f - Math.min(0.5f, rb / l);
            o[n] = (1 - t) * (1 - t) * x0 + 2 * t * (1 - t) * x1 + t * t * x2;
            o[n + 1] = (1 - t) * (1 - t) * y0 + 2 * t * (1 - t) * y1 + t * t * y2;
            o[n + 2] = (1 - t) * (1 - u) * x0 + (t * (1 - u) + u * (1 - t)) * x1 + t * u * x2;
            o[n + 3] = (1 - t) * (1 - u) * y0 + (t * (1 - u) + u * (1 - t)) * y1 + t * u * y2;
            o[n + 4] = (1 - u) * (1 - u) * x0 + 2 * u * (1 - u) * x1 + u * u * x2;
            o[n + 5] = (1 - u) * (1 - u) * y0 + 2 * u * (1 - u) * y1 + u * u * y2;
            o[m] = 2f * ((1 - t) * (y1 - y0) + t * (y2 - y1)) / (x2 - x0); o[m + 1] = 2f * ((1 - u) * (y1 - y0) + u * (y2 - y1)) / (x2 - x0);
        }
        /** A round corner from s to e around the point c. a, b: how tense it leaves s and reaches e. */
        private static void corner(float sx, float sy, float cx, float cy, float ex, float ey, float a, float b, float[] o, int n) {
            o[n] = sx + a * (cx - sx); o[n + 1] = sy + a * (cy - sy); o[n + 2] = ex + b * (cx - ex); o[n + 3] = ey + b * (cy - ey); o[n + 4] = ex; o[n + 5] = ey;
        }
        /** The outline between the top of the eye (t = 0) and its outer side (1), after {@link #eye}: the point in q[0], q[1] and the direction outwards in q[2], q[3]. */
        private static void rim(float[] o, int i, float t, float[] q) {
            int n = i > 0 ? 12 : 8, d = 2 * i; float u = 1f - t, a = u * u * u, b = 3f * u * u * t, c = 3f * u * t * t, e = t * t * t;
            q[0] = a * o[n] + b * o[n + d] + c * o[n + 2 * d] + e * o[n + 3 * d]; q[1] = a * o[n + 1] + b * o[n + d + 1] + c * o[n + 2 * d + 1] + e * o[n + 3 * d + 1];
            float dx = u * u * (o[n + d] - o[n]) + 2f * u * t * (o[n + 2 * d] - o[n + d]) + t * t * (o[n + 3 * d] - o[n + 2 * d]), dy = u * u * (o[n + d + 1] - o[n + 1]) + 2f * u * t * (o[n + 2 * d + 1] - o[n + d + 1]) + t * t * (o[n + 3 * d + 1] - o[n + 2 * d + 1]);
            float l = Math.max(1e-6f, (float) Math.hypot(dx, dy)); q[2] = i * dy / l; q[3] = -i * dx / l;
        }
        /** For the two lashes: where they start on the outline (0 top, 1 side), direction in degrees (0 = up, 90 = outwards) and length; then on a closed line: place (1 = outer end), direction and length for a hanging lash and for one on a happy arch. */
        private static final float[][] LASH = {{.82f, 86, .092f, .97f, 102, .088f, .96f, 80, .088f}, {.56f, 58, .076f, .62f, 132, .086f, .82f, 50, .070f}};
        /**
         * Update 79: the two lashes of one eye, relative to its centre, after {@link #eye} filled o. Each lash is a bent line (root, bend, tip) that gets thinner towards its tip.
         * It always starts on the real outline of the eye, so it moves with the lid. Closed eye: it hangs from the line, or points up from a happy arch.
         */
        static void lashes(MotionMath.Spring[] v, int i, float s, float[] o, float[] out, float[] q) {
            float x = o[50], shut = MotionMath.part(o[52], 0.35f, 0.9f), happy = MotionMath.part(v[CURL].at, 0f, 0.5f), centre = o[53] - 0.4f * LINE * s;
            for (int n = 0; n < 2; n++) {
                float[] l = LASH[n]; rim(o, i, l[0], q);
                float g = MotionMath.mix(l[3], l[6], happy), rx = MotionMath.mix(q[0] - q[2] * 0.012f * s, i * x * g, shut), ry = MotionMath.mix(q[1] - q[3] * 0.012f * s, centre - o[55] * (1f - g * g), shut);
                double w = Math.toRadians(MotionMath.mix(l[1], MotionMath.mix(l[4], l[7], happy), shut)); float dx = i * (float) Math.sin(w), dy = (float) -Math.cos(w);
                float len = MotionMath.mix(l[2], MotionMath.mix(l[5], l[8], happy), shut) * s, lift = 0.22f * len; int m = n * 6;
                out[m] = rx; out[m + 1] = ry;
                out[m + 2] = rx + dx * len * 0.56f; out[m + 3] = ry + dy * len * 0.56f + 0.5f * lift;
                out[m + 4] = rx + dx * len; out[m + 5] = ry + dy * len - lift;
            }
        }
        /** Update 79: the two light points of one eye after {@link #eye}: the large one (0, 1) and the small one (2, 3) relative to the eye centre, their radii (4, 5) and how much they show (6).
         * One light from the top left for both eyes, as in a real eye. They stay below the lid, follow her look a little, and get smaller until they are gone when the eye closes. */
        static void light(MotionMath.Spring[] v, float[] o, float[] out) {
            float seen = 1f - MotionMath.part(o[52], 0.05f, 0.45f), x = o[50], top = (o[9] + o[13]) / 2f, tall = o[53] - top, m = Math.min(x, 0.52f * tall) * MotionMath.mix(0.5f, 1f, seen), wide = MotionMath.clamp(v[SHAPE].at, 0f, 1f);
            float big = m * MotionMath.mix(0.30f, 0.37f, wide), dot = m * MotionMath.mix(0.13f, 0.17f, wide), gx = v[GAZE_X].at * 0.10f * x, gy = v[GAZE_Y].at * 0.05f * tall;
            out[0] = -0.30f * x + gx; out[1] = Math.max(top + 0.31f * tall + gy, top + o[54] * out[0] + 1.35f * big);
            for (int k = 1; k < 8; k++) {   // the lid leaves it only so much room at the corner
                float t = k / 8f, u = 1f - t, a = u * u * u, b = 3f * u * u * t, c = 3f * u * t * t, d = t * t * t;
                big = Math.min(big, 0.92f * (float) Math.hypot(a * o[2] + b * o[4] + c * o[6] + d * o[8] - out[0], a * o[3] + b * o[5] + c * o[7] + d * o[9] - out[1]));
            }
            out[4] = big;
            out[2] = 0.34f * x + gx; out[3] = Math.min(top + 0.70f * tall + gy, o[29] - 2.2f * dot); out[5] = dot;
            out[6] = seen;
        }
        /**
         * Update 79: her mouth in face coordinates: left corner (0, 1), upper line as a cubic to the right corner (2..7), lower line back (8..13), then how open it is (14).
         * SMILE lifts the corners, SPEAK opens it: with a smile it opens downwards like a laugh, without one it becomes a round o. SKEW above 0 makes a wave (unsure), below 0 lifts one corner.
         */
        static void mouth(MotionMath.Spring[] v, float s, float[] out) {
            float open = MotionMath.part(v[SPEAK].at, 0.10f, 1f), part = MotionMath.part(open, 0f, 0.22f), smile = MotionMath.clamp(v[SMILE].at, -1f, 1f), laugh = MotionMath.clamp(1.3f * smile, 0f, 1f);
            float w = Math.max(0.05f * s, v[MOUTH].at * s * SMALL), h = (w - LIP * s * (1f + 0.75f * part)) / 2f, x = v[SHIFT].at * s, y = (MOUTH_Y + v[RISE].at * 0.8f) * s, gap = open * 0.13f * s;
            float q = smile * Math.min(0.085f * s, 0.26f * w), wave = Math.max(0f, v[SKEW].at) * 0.030f * s * (1f - part), side = Math.max(0f, -v[SKEW].at) * 0.030f * s;
            float l = y - 0.5f * q - 0.3f * wave + 0.25f * side, r = y - 0.5f * q + 0.3f * wave - side, mid = y + 0.52f * q, thick = 0.013f * s;
            float up = MotionMath.mix(mid, (l + r) / 2f + 0.42f * q, laugh * part) - thick / 2f - gap * MotionMath.mix(0.5f, 0.04f, laugh), low = mid + thick / 2f + gap * MotionMath.mix(0.5f, 0.90f, laugh);
            float cu = (8f * up - l - r) / 6f, cl = (8f * low - l - r) / 6f, bu = h * MotionMath.mix(0.45f, MotionMath.mix(1f, 0.55f, laugh), part), bl = h * MotionMath.mix(0.45f, MotionMath.mix(1f, 0.94f, laugh), part);
            out[0] = x - h; out[1] = l; out[2] = x - bu; out[3] = cu + 1.7f * wave; out[4] = x + bu; out[5] = cu - 1.7f * wave; out[6] = x + h; out[7] = r;
            out[8] = x + bl; out[9] = cl - 1.7f * wave; out[10] = x - bl; out[11] = cl + 1.7f * wave; out[12] = x - h; out[13] = l; out[14] = part;
        }
        /** Update 79: one arched brow in face coordinates (inner end, bend, outer end), after {@link #eye} filled o. Sad lids lift its inner end; over a closed eye it moves down, over a happy arch up. */
        static void brow(MotionMath.Spring[] v, int i, float s, float[] o, float[] out) {
            int r = i > 0 ? 1 : 0; float x = 0.09f * s, z = MotionMath.part(o[52], 0.35f, 0.85f), happy = MotionMath.part(v[CURL].at, 0f, 0.5f), top = o[51] + o[1] - (0.082f + v[BROW].at) * s;
            float lift = (float) Math.tan(Math.toRadians(v[ANGLE_L + r].at)) * 0.13f * s, d = z * MotionMath.mix(0.012f * s, -o[55] - 0.012f * s, happy) + i * 0.0025f * s * v[TILT].at;
            out[0] = o[0] - i * x * 0.80f; out[1] = top + 0.012f * s + lift + d;
            out[2] = o[0] + i * x * 0.30f; out[3] = top - 0.036f * s + 0.3f * lift + d;
            out[4] = o[0] + i * x * 1.18f; out[5] = top + 0.020f * s + d;
        }
        /** Update 79: her head as a ball of the face's radius that turns where she looks. Points p[from..to) (x, y pairs, relative to ox, oy)
         * become points on the turned face: parts near the edge get narrower and never leave her head, and lashes, brows and mouth stay where they belong. */
        static final float TURN_X = 10f, TURN_Y = 9f;
        static void turn(MotionMath.Spring[] v, float s, float[] p, int from, int to, float ox, float oy) {
            double a = Math.toRadians(v[GAZE_X].at * TURN_X), b = Math.toRadians(v[GAZE_Y].at * TURN_Y); float ca = (float) Math.cos(a), sa = (float) Math.sin(a), cb = (float) Math.cos(b), sb = (float) Math.sin(b), r = 0.5f * s;
            for (int k = from; k + 1 < to; k += 2) {
                float x = ox + p[k], y = oy + p[k + 1], z = (float) Math.sqrt(Math.max(0f, r * r - x * x - y * y)), x1 = x * ca + z * sa, z1 = z * ca - x * sa;
                p[k] = x1; p[k + 1] = y * cb + z1 * sb;
            }
        }
        final MotionMath.Spring[] v = new MotionMath.Spring[COUNT];
        private final float[] goal = new float[COUNT], extra = new float[COUNT]; private float[] move; private int next, last; private float clock;
        private int state = READY, phase; private float held, hold, energy = 0.5f, curiosity = 0.5f, confidence = 0.5f, glanceX, glanceY; private boolean slow, turn;

        Machine() {
            pose();
            for (int i = 0; i < COUNT; i++) v[i] = new MotionMath.Spring(goal[i], FEEL[i][0], FEEL[i][1], i == TILT || i == ANGLE_L || i == ANGLE_R ? 0.10f : 0.005f);
        }
        int state() { return state; }

        /** What she does now. A big change happens behind closed eyes, a small one is seen. */
        void state(int next, boolean animate) {
            if (next == state && animate) return;
            state = next; glanceX = glanceY = 0f; move = null; last = 0; java.util.Arrays.fill(extra, 0f); pose();
            if (!animate) { phase = 0; for (int i = 0; i < COUNT; i++) v[i].jump(goal[i]); return; }
            if (phase == 0 && next != SURPRISED && goal[SHUT] < 0.5f && v[SHUT].to < 0.5f && far()) { turn = true; close(false); v[RISE].go(v[RISE].at + 0.014f, 34f, 1f, 0f); } else follow();   // her head dips a little while the eyes are shut, so it turns in an arc
            begin(0);
        }
        /** Starts movement n of this mood; 0 is the one that belongs to the change into it. */
        void begin(int n) {
            for (int i = 0; i < COUNT; i++) if (extra[i] != 0f) { extra[i] = 0f; if (phase == 1) turn = true; else v[i].go(goal[i], FEEL[i][0], FEEL[i][1], 0f); }   // an unfinished movement ends first
            move = MOVES[state][n]; next = 0; clock = 0f;
        }
        /** How many movements a mood has, the one of the change included. */
        static int moves(int state) { return MOVES[state].length; }
        /** Seconds until the last step of the movement that runs now; 0 = none. */
        float until() { return move == null ? 0f : move[move.length - 4]; }
        /** Update 79: one of the movements of this mood, never the same twice in a row when there is another one. Returns the seconds until the next one. */
        float act(java.util.Random random) {
            int many = MOVES[state].length - 1, n = 1 + random.nextInt(many); if (n == last && many > 1) n = 1 + n % many; last = n;
            begin(n); return move[move.length - 4] + rest(random);
        }
        /** The pause between two movements. */
        float rest(java.util.Random random) { return REST[state][0] + REST[state][1] * random.nextFloat(); }
        /** The seconds that the movement of a change needs. */
        float entry() { float[] m = MOVES[state][0]; return m[m.length - 4]; }
        /** She does something that lasts: then she also moves when nothing new happens for a longer time. */
        boolean busy() { return state >= LISTENING && state <= FOCUSED || state == UPDATING || state == SPEAKING; }
        /** Goes on with the movement; true while it is not over. */
        private boolean play(float s) {
            if (move == null) return false; clock += s;
            while (next < move.length && move[next] <= clock) {
                int i = (int) move[next + 1]; extra[i] = move[next + 2];
                if (phase == 1) turn = true; else v[i].go(goal[i] + extra[i], FEEL[i][0] * move[next + 3], FEEL[i][1], 0f);
                next += 4;
            }
            if (next >= move.length) move = null; return move != null;
        }
        /** Her inner state, each 0..1; 0.5 changes nothing. False when it is the same as before. */
        boolean mood(float energy, float curiosity, float confidence) {
            float e = MotionMath.clamp(energy, 0f, 1f), q = MotionMath.clamp(curiosity, 0f, 1f), c = MotionMath.clamp(confidence, 0f, 1f);
            if (e == this.energy && q == this.curiosity && c == this.confidence) return false;
            this.energy = e; this.curiosity = q; this.confidence = c; pose(); follow(); return true;
        }
        /** A short look to the side: -1..1 in both directions, 0, 0 looks back. */
        void glance(float x, float y) { glanceX = x; glanceY = y; pose(); follow(); }
        /** slow = the long, warm blink that means "understood". */
        void blink(boolean slow) { if (phase == 0 && goal[SHUT] < 0.5f) close(slow); }

        /** Loudness 0..1 of her voice while she speaks; the mouth follows it. */
        void speak(float loud) { if (state == SPEAKING) v[SPEAK].go(MotionMath.mix(0.16f, 0.90f, MotionMath.clamp(loud, 0f, 1f)), 45f, 0.90f, 0f); }
        /** Goes to the new goal: seen when the eyes are open, unseen when they are shut, and later when they are just closing. */
        private void follow() { if (phase == 1) turn = true; else aim(phase == 0); }
        private void close(boolean slow) { this.slow = slow; phase = 1; held = 0f; hold = slow ? 0.080f : 0.033f; v[SHUT].go(1f, slow ? 22f : 62f, 1f, 0f); }
        private boolean far() {
            return Math.abs(goal[GAZE_X] - v[GAZE_X].at) + Math.abs(goal[GAZE_Y] - v[GAZE_Y].at) > 0.6f || Math.abs(goal[UP_L] - v[UP_L].at) > 0.25f || Math.abs(goal[LOW_L] - v[LOW_L].at) > 0.25f;
        }
        private void aim(boolean seen) {
            float droop = Math.max(0f, 0.5f - energy) * 2f, lift = Math.max(0f, energy - 0.5f) * 2f, tempo = 1f - 0.35f * droop + 0.15f * lift;
            for (int i = 0; i < COUNT; i++) if (i != SHUT || phase == 0) v[i].go(goal[i] + extra[i], FEEL[i][0] * tempo, FEEL[i][1], seen ? FEEL[i][2] : 0f);
        }
        private void pose() {
            System.arraycopy(POSE[state], 0, goal, 0, COUNT);
            goal[GAZE_X] = MotionMath.clamp(goal[GAZE_X] + glanceX, -1f, 1f); goal[GAZE_Y] = MotionMath.clamp(goal[GAZE_Y] + glanceY, -1f, 1f);
            if (state >= DONE && state != SPEAKING) return;   // clear signals stay clear
            float droop = Math.max(0f, 0.5f - energy) * 2f, lift = Math.max(0f, energy - 0.5f) * 2f, ask = Math.max(0f, curiosity - 0.5f) * 2f, doubt = Math.max(0f, 0.5f - confidence) * 2f, sure = Math.max(0f, confidence - 0.5f) * 2f;
            goal[UP_L] += 0.36f * droop; goal[UP_L] += 0.10f * doubt; goal[UP_R] += 0.36f * droop + 0.10f * doubt; goal[ANGLE_L] -= 6f * droop + 4f * doubt; goal[ANGLE_R] -= 6f * droop + 4f * doubt;
            goal[RISE] += 0.025f * droop - 0.015f * sure; goal[TILT] += 6f * ask; goal[GAZE_X] = MotionMath.clamp(goal[GAZE_X] + 0.22f * ask, -1f, 1f);
            goal[SHAPE] += 0.2f * ask - 0.15f * sure; goal[LOW_L] += 0.11f * sure; goal[LOW_R] += 0.11f * sure; goal[ARCH] += 0.4f * sure; goal[SKEW] += 0.55f * doubt; goal[SMILE] += 0.22f * sure - 0.30f * doubt - 0.25f * droop;
        }
        /** Moves on by s seconds; true while something still moves. */
        boolean step(float s) {
            boolean more = play(s);
            for (MotionMath.Spring p : v) more |= p.step(s);
            if (phase == 1 && v[SHUT].at > 0.93f) { phase = 2; if (turn) { turn = false; aim(false); } }
            else if (phase == 2 && (held += s) >= hold) { phase = 0; v[SHUT].go(goal[SHUT], slow ? 14f : 24f, slow ? 0.95f : 0.80f, 0f); return true; }
            return more || phase != 0;
        }
        /** Seconds until the next blink: never regular, never under 2.5 s, rare while she listens, reads or works. */
        float nextBlink(java.util.Random random) {
            boolean busy = state >= LISTENING && state <= FOCUSED || state == UPDATING;
            float least = busy ? 8f : 2.5f, mean = busy ? 4f : 2.5f;
            return least + Math.min(3f * mean, (float) (-mean * Math.log(1.0 - random.nextDouble())));
        }
    }
}
