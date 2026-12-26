package org.genesis.preview;

/**
 * Update 78: the movements behind her animated controls, as plain numbers without Android, so every one of them can
 * be tested on a computer. The views only draw what these small machines say. All of them can be interrupted at any
 * moment: a new target takes over the current place and speed, nothing jumps.
 */
final class MotionMath {
    private MotionMath() {}

    static float clamp(float v, float low, float high) { return v < low ? low : Math.min(v, high); }
    static float mix(float a, float b, float t) { return a + (b - a) * t; }
    /** Part of the way from {@code from} to {@code to}, limited to 0..1. */
    static float part(float v, float from, float to) { return to == from ? (v >= to ? 1f : 0f) : clamp((v - from) / (to - from), 0f, 1f); }
    static float easeOut(float t) { float r = 1f - clamp(t, 0f, 1f); return 1f - r * r * r; }
    static float easeInOut(float t) { float c = clamp(t, 0f, 1f); return c < 0.5f ? 4f * c * c * c : 1f - (float) Math.pow(-2f * c + 2f, 3) / 2f; }

    /** Mixes two colours channel by channel (0xAARRGGBB). */
    static int mixColor(int a, int b, float t) {
        float k = clamp(t, 0f, 1f); int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) { int x = (a >>> shift) & 255, y = (b >>> shift) & 255; out |= Math.round(x + (y - x) * k) << shift; }
        return out;
    }
    static int alpha(int color, float a) { return (color & 0x00FFFFFF) | (Math.round(((color >>> 24) & 255) * clamp(a, 0f, 1f)) << 24); }

    /** How wide some words are when they are written in a size. */
    interface Wide { float of(float size); }
    /**
     * The size in which words fit into {@code room}: {@code normal} when they do, otherwise smaller with about 3 % to spare. It measures again after
     * every step: letters are rounded to whole pixels and do not shrink evenly, so words shrunk to the exact width still lost their end on some phones.
     * It never goes below {@code least}; what does not fit then has to be shortened.
     */
    static float fit(Wide words, float normal, float room, float least) {
        float size = normal, wide = words.of(size);
        for (int i = 0; i < 9 && wide > room && size > least; i++) { size = Math.max(least, size * Math.min(0.99f, 0.97f * Math.max(0f, room) / wide)); wide = words.of(size); }
        return size;
    }
    /**
     * Shares a width among places that stand side by side: as equal as possible, but none gets less than it needs.
     * When they need more than there is, all of them give up the same part.
     */
    static float[] share(float[] need, float room) {
        float[] out = new float[need.length]; float sum = 0f; for (float one : need) sum += one;
        if (sum >= room) { for (int i = 0; i < out.length; i++) out[i] = need[i] * room / sum; return out; }
        float left = room; int open = need.length; boolean[] full = new boolean[need.length];
        for (boolean again = true; again && open > 0; ) { again = false; for (int i = 0; i < need.length; i++) if (!full[i] && need[i] > left / open) { full[i] = again = true; left -= need[i]; open--; break; } }
        for (int i = 0; i < out.length; i++) out[i] = full[i] ? need[i] : left / open;
        return out;
    }

    /**
     * A damped spring, solved exactly, so it is stable at 60, 120 or a stuttering 20 frames a second.
     * {@code pace} is the natural frequency in rad/s, {@code damp} the damping ratio (1 = no overshoot).
     */
    static final class Spring {
        float at, speed, to; private float pace, damp, wait; private final float grain;
        Spring(float start, float pace, float damp, float grain) { at = to = start; this.pace = pace; this.damp = damp; this.grain = grain; }
        void jump(float value) { at = to = value; speed = 0f; wait = 0f; }
        void go(float target) { to = target; wait = 0f; }
        /** New target with its own character; the spring keeps its place and speed until {@code delay} seconds have passed. */
        void go(float target, float pace, float damp, float delay) { this.pace = pace; this.damp = damp; to = target; wait = Math.max(0f, delay); }
        void tune(float pace, float damp) { this.pace = pace; this.damp = damp; }
        boolean moving() { return Math.abs(at - to) > grain || Math.abs(speed) > grain * 20f; }
        /** Moves on by {@code s} seconds; true while it still moves. */
        boolean step(float s) {
            if (s <= 0f) return moving();
            if (wait > 0f) { float used = Math.min(wait, s); wait -= used; s -= used; if (s <= 0f) return true; }
            if (!moving()) { at = to; speed = 0f; return false; }
            double e = at - to, w = pace, z = damp;
            if (z < 0.999) {
                double d = w * Math.sqrt(1 - z * z), b = (speed + z * w * e) / d, k = Math.exp(-z * w * s), c = Math.cos(d * s), n = Math.sin(d * s);
                at = (float) (to + k * (e * c + b * n));
                speed = (float) (k * (-z * w * (e * c + b * n) + d * (-e * n + b * c)));
            } else {
                double b = speed + w * e, k = Math.exp(-w * s);
                at = (float) (to + k * (e + b * s));
                speed = (float) (k * (b - w * (e + b * s)));
            }
            if (!moving()) { at = to; speed = 0f; return false; }
            return true;
        }
    }

    /** 1 · Switch: the thumb stretches while pressed, travels stretched and becomes round again with a small bounce. */
    static final class Toggle {
        /** The stretched thumb is this much wider than the round one. */
        static final float STRETCH = 0.55f;
        final Spring place = new Spring(0f, 21f, 0.9f, 0.002f), stretch = new Spring(0f, 27f, 0.62f, 0.004f);
        boolean pressed;
        boolean on() { return place.to > 0.5f; }
        void set(boolean on, boolean animate) { if (animate) place.go(on ? 1f : 0f); else { place.jump(on ? 1f : 0f); if (!pressed) stretch.jump(0f); } }
        /** The finger drags the thumb itself (0 = left end, 1 = right end). */
        void drag(float at) { place.jump(clamp(at, 0f, 1f)); }
        boolean step(float s) {
            boolean a = place.step(s);
            stretch.to = pressed || Math.abs(place.to - place.at) > 0.3f ? 1f : 0f;
            return stretch.step(s) | a;
        }
        /** Width of the thumb in diameters. */
        float width() { return 1f + STRETCH * clamp(stretch.at, -0.12f, 1.12f); }
        /** Colour of the track, 0 = off, 1 = on. */
        float tone() { return clamp(place.at, 0f, 1f); }
    }

    /** 2 · Hold to confirm: fills only while the finger stays down; letting go early runs the fill back. */
    static final class Hold {
        static final float SECONDS = 1.1f;
        final Spring scale = new Spring(1f, 24f, 0.55f, 0.0008f), back = new Spring(0f, 17f, 1f, 0.002f);
        float fill, after; boolean holding, done;
        void press() { if (!done) { holding = true; back.jump(0f); scale.go(0.98f); } }
        void release() { if (holding && !done) { holding = false; back.jump(fill); back.go(0f); scale.go(1f); } }
        void reset() { holding = done = false; fill = after = 0f; back.jump(0f); scale.jump(1f); }
        /** True exactly once: in the step in which the hold is complete. */
        boolean step(float s) {
            scale.step(s);
            if (done) { after += s; return false; }
            if (holding) {
                fill = Math.min(1f, fill + s / SECONDS);
                if (fill >= 1f) { done = true; holding = false; after = 0f; scale.jump(0.98f); scale.speed = 2.1f; scale.go(1f); return true; }
            } else { back.step(s); fill = clamp(back.at, 0f, 1f); }
            return false;
        }
        boolean moving() { return holding || back.moving() || scale.moving() || (done && after < 0.6f); }
        /** 0 = the first label, 1 = the "done" label. */
        float doneLabel() { return done ? part(after, 0.05f, 0.2f) : 0f; }
        float oldLabel() { return done ? 1f - part(after, 0f, 0.09f) : 1f; }
    }

    /** 4 · Gliding pill: the edge in the direction of travel runs ahead, the other one follows a moment later. */
    static final class Pill {
        final Spring left = new Spring(0f, 24f, 0.9f, 0.3f), right = new Spring(0f, 24f, 0.9f, 0.3f);
        /** Seconds since the pill set off; the covered words change their strength softly in the first moments. */
        float time = 1f; private boolean set;
        void jump(float l, float r) { left.jump(l); right.jump(r); set = true; time = 1f; }
        void go(float l, float r) {
            if (!set) { jump(l, r); return; }
            if (l == left.to && r == right.to) return;
            time = 0f; boolean forward = l + r > left.at + right.at;
            Spring lead = forward ? right : left, trail = forward ? left : right;
            lead.go(forward ? r : l, 25f, 0.88f, 0f);
            trail.go(forward ? l : r, 21f, 0.8f, 0.11f);
        }
        boolean step(float s) { time += s; boolean a = left.step(s); return right.step(s) | a; }
        boolean moving() { return left.moving() || right.moving(); }
        /** Strength of a covered word: the new one becomes full, the one before fades to a hint. */
        float word(boolean chosen, boolean before) { return chosen ? mix(0.45f, 1f, part(time, 0.04f, 0.2f)) : before ? mix(1f, 0.45f, part(time, 0.04f, 0.2f)) : 0.45f; }
    }

    /** 5 · Placeholder: a soft light sweeps across, rests, sweeps again; the last sweep uncovers the real content. */
    static final class Sweep {
        static final float RUN = 0.8f, REST = 1.05f, REVEAL = 0.62f, APPEAR = 0.1f, FADE = 0.12f, HALF = 0.2f;
        float time, reveal = -1f, shown;
        /** Seconds the placeholder has been there; it stays invisible at first, so quick content never flickers. */
        void step(float s) { if (reveal >= 0f) reveal += s; else { time += s; if (time > APPEAR) shown += s; } }
        /** The content is ready: uncover it now, or at once when the placeholder was never seen. */
        void ready() { if (reveal < 0f) reveal = time <= APPEAR ? REVEAL + 1f : 0f; }
        boolean revealing() { return reveal >= 0f; }
        boolean finished() { return reveal >= REVEAL; }
        /** Strength of the placeholder, 0..1. */
        float strength() { return part(shown, 0f, FADE); }
        /** Middle of the light band as a part of the width, or a value outside when it rests. */
        float band() {
            if (reveal >= 0f) return mix(-HALF, 1f + HALF, easeInOutSoft(reveal / REVEAL));
            float t = shown % (RUN + REST);
            return t < RUN ? mix(-HALF, 1f + HALF, t / RUN) : -1f;
        }
        /** How much of the width already shows the real content. */
        float uncovered() { return reveal < 0f ? 0f : finished() ? 1f : clamp(band(), 0f, 1f); }
        private static float easeInOutSoft(float t) { float c = clamp(t, 0f, 1f); return c * c * (3f - 2f * c); }
    }

    /** 6 · Button becomes its own progress bar and grows back into a button when the work is done. */
    static final class Morph {
        static final int IDLE = 0, RUNNING = 1, DONE = 2;
        /** 0 = button, 1 = thin bar. Slightly below 0 = the short bounce when it is a button again. */
        final Spring open = new Spring(0f, 20f, 0.95f, 0.003f), fill = new Spring(0f, 9f, 1f, 0.002f);
        int state = IDLE; float label = 1f, percent, held, phase, unknown; boolean endless, finishing;
        void start() { if (state == RUNNING) return; state = RUNNING; finishing = false; endless = true; held = unknown = 0f; fill.jump(0f); open.tune(20f, 0.95f); }
        /** Strength of the running light: it only appears when no number came for a moment, so a known size never flashes it. */
        float light() { return endless ? part(unknown, 0.25f, 0.5f) : 0f; }
        /** Progress 0..1, or below 0 when nobody can say how far it is. */
        void progress(float p) { if (state != RUNNING) start(); if (finishing) return; endless = p < 0f; if (p >= 0f) fill.go(Math.max(fill.to, clamp(p, 0f, 1f))); }
        void finish() { if (state != RUNNING) { state = DONE; return; } finishing = true; endless = false; fill.go(1f, 14f, 1f, 0f); }
        /** Back to a button at once, without the finished look (stopped or failed). */
        void cancel() { if (state == IDLE) return; state = IDLE; finishing = false; open.tune(20f, 0.78f); open.go(0f); }
        void reset() { state = IDLE; finishing = endless = false; open.jump(0f); fill.jump(0f); label = 1f; percent = 0f; held = 0f; }
        boolean step(float s) {
            phase += s;
            if (state == RUNNING) {
                label = Math.max(0f, label - s / 0.1f);
                if (label <= 0f) open.go(1f);
                open.step(s);
                if (open.at > 0.9f) { percent = Math.min(1f, percent + s / 0.12f); fill.step(s); if (endless) unknown += s; }
                if (finishing && fill.at > 0.995f && open.at > 0.9f) { held += s; if (held >= 0.15f) { state = DONE; finishing = false; open.tune(21f, 0.62f); open.go(0f); } }
            } else {
                percent = Math.max(0f, percent - s / 0.08f);
                open.step(s);
                if (open.at < 0.25f) label = Math.min(1f, label + s / 0.16f);
            }
            return moving();
        }
        boolean moving() { return state == RUNNING ? (label > 0f || open.moving() || fill.moving() || endless || finishing || percent < 1f) : (open.moving() || label < 1f || percent > 0f); }
    }

    /** 7 · Menu: grows out of the corner of the button that opened it and goes back into it, faster. */
    static final class Pop {
        static final float SMALL = 0.3f;
        final Spring scale;
        float fade; boolean closing; private float closeTime, closeFrom = 1f, fadeFrom = 1f;
        /** How far it springs over its final size in the video. */
        static final float OVER = 0.05f;
        Pop() { this(SMALL, OVER); }
        /** @param over how far it may spring over its final size, as a part of that size (0 = not at all) */
        Pop(float from, float over) { scale = new Spring(from, 20f, dampFor(Math.min(over, OVER) / Math.max(0.01f, 1f - from)), 0.001f); scale.go(1f); }
        /** The damping with which a spring runs over its target by this part of its way. */
        static float dampFor(float part) { if (part <= 0.002f) return 1f; double l = Math.log(Math.min(0.5f, part)); return (float) (-l / Math.sqrt(Math.PI * Math.PI + l * l)); }
        /** The bounce that keeps a card from {@code low} to {@code high} inside {@code min}..{@code max} when it grows from {@code pivot}. */
        static float room(float low, float high, float pivot, float min, float max) {
            float a = pivot - low <= 1f ? OVER : Math.max(0f, low - min) / (pivot - low), b = high - pivot <= 1f ? OVER : Math.max(0f, max - high) / (high - pivot); return Math.min(OVER, Math.min(a, b));
        }
        /** A small menu starts tiny like in the video; a window that fills the screen starts bigger, so the eye can follow it. */
        static float startFor(float widthDp, float heightDp) { return mix(SMALL, 0.62f, part(widthDp * heightDp, 320f * 330f, 400f * 720f)); }
        void close() { if (closing) return; closing = true; closeTime = 0f; closeFrom = scale.at; fadeFrom = fade; }
        boolean step(float s) {
            if (closing) { closeTime += s; float t = part(closeTime, 0f, 0.15f); scale.at = mix(closeFrom, 0.45f, t * t); fade = fadeFrom * (1f - t); return t < 1f; }
            fade = Math.min(1f, fade + s / 0.09f);
            return scale.step(s) | fade < 1f;
        }
        boolean closed() { return closing && closeTime >= 0.15f; }
    }

    /** Where a window stands and from which of its points it grows. All numbers are pixels on the screen. */
    static final class Place {
        int x, y; float pivotX, pivotY; boolean attached;
        /** Third of a length: 0 = start, 1 = middle, 2 = end. */
        static int third(float at, float length) { return length <= 0f ? 1 : at < length / 3f ? 0 : at > length * 2f / 3f ? 2 : 1; }

        /**
         * A menu next to the thing that was tapped: below it when there is room, else above it, else as near as the screen allows.
         * The window is {@code inset} bigger on every side than the card the owner sees. Left, top, right, bottom of the anchor and of the free screen.
         */
        static Place menu(int al, int at, int ar, int ab, int fl, int ft, int fr, int fb, int w, int h, int inset, int gap) {
            Place p = new Place(); p.attached = true;
            int cardH = h - 2 * inset, below = fb - ab - gap, above = at - gap - ft;
            p.x = (al + ar) / 2 <= (fl + fr) / 2 ? al - inset : ar + inset - w;
            if (cardH <= below) p.y = ab + gap - inset; else if (cardH <= above) p.y = at - gap - cardH - inset;
            else { p.attached = false; p.y = below >= above ? fb - cardH - inset - gap : ft - inset + gap; }
            p.x = limit(p.x, fl, fr, w, inset); p.y = limit(p.y, ft, fb, h, inset); p.pivot((al + ar) / 2f, (at + ab) / 2f, w, h, inset); return p;
        }
        /** A window in the middle: only its growing point follows the finger. */
        static Place middle(int x, int y, float fromX, float fromY, int w, int h, int inset) { Place p = new Place(); p.x = x; p.y = y; p.pivot(fromX, fromY, w, h, inset); return p; }
        private void pivot(float fromX, float fromY, int w, int h, int inset) { pivotX = clamp(fromX - x, inset, Math.max(inset, w - inset)); pivotY = clamp(fromY - y, inset, Math.max(inset, h - inset)); }
        /** The card may touch the free screen's edge, its transparent frame may hang over. */
        private static int limit(int v, int low, int high, int size, int inset) { int min = low - inset, max = high + inset - size; return max < min ? (min + max) / 2 : Math.max(min, Math.min(max, v)); }
    }

    /** 8 · Search: the round button stretches into a field; the hint comes last. */
    static final class Expand {
        final Spring open = new Spring(0f, 16f, 0.82f, 0.002f); float hint;
        void go(boolean wide) { open.tune(wide ? 16f : 21f, wide ? 0.82f : 1f); open.go(wide ? 1f : 0f); }
        void jump(boolean wide) { open.jump(wide ? 1f : 0f); hint = wide ? 1f : 0f; }
        boolean step(float s) {
            boolean a = open.step(s);
            hint = open.to > 0.5f ? (open.at > 0.93f ? Math.min(1f, hint + s / 0.14f) : hint) : Math.max(0f, hint - s / 0.07f);
            return a || (open.to > 0.5f ? hint < 1f : hint > 0f);
        }
    }
}
