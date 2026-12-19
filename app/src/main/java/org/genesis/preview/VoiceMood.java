package org.genesis.preview;

import java.util.regex.Pattern;

/**
 * Update 47: how lively a sentence is spoken. People do not speak every sentence at the same pitch and
 * tempo: good news is higher and quicker, a sorry is lower and slower, the first sentence of a thought
 * starts higher than the last one ends, and no two sentences are quite alike.
 *
 * Measured on a real female speaker (Expresso recordings, 45 sentences per feeling): happy is 2.4 semitones
 * above neutral, sad 1.6 below with half the melody and 22 % slower; from sentence to sentence her pitch
 * level differs by 2.9 semitones and her tempo by 16 %. The voice model alone differs by 0.6 and 7 %.
 *
 * "Energy" runs from -0.4 (low, calm) over 0 to 1.0 (bright); VoiceMix holds one melody for each step.
 */
final class VoiceMood {
    private VoiceMood() {}

    static final float MIN = -0.4f, MAX = 1.0f, STEP = 0.2f, NEUTRAL = 0.25f;
    static final int STEPS = 8;

    private static final Pattern BRIGHT = Pattern.compile("(?i)(?<![\\p{L}])(great|awesome|amazing|congratulations|congrats|yay|fantastic|wonderful|exciting|excited|perfect|love|loved|well done|good news|good morning|good evening|hello|hi|welcome|thanks|thank you|glad|happy|nice|done|finished|ready|success|successful|worked|works|yes|of course|sure|fun|funny|beautiful|brilliant|excellent)(?![\\p{L}])");
    private static final Pattern GENTLE = Pattern.compile("(?i)(?<![\\p{L}])(sorry|unfortunately|sadly|sad|loss|lost|grief|condolences|hurt|pain|sick|ill|afraid|worried|worry|tired|lonely|alone|died|death|miss|hard time|take care|rest|calm|relax|slowly|gently|sleep|good night)(?![\\p{L}])");
    private static final Pattern SERIOUS = Pattern.compile("(?i)(?<![\\p{L}])(warning|danger|dangerous|careful|important|error|failed|failure|cannot|can't|could not|couldn't|not possible|impossible|must not|never|risk|problem|wrong|blocked|refused|not allowed|stop|urgent|password|payment)(?![\\p{L}])");

    /** A small, fixed variation for this sentence in [-1, 1]: the same sentence always gets the same value. */
    static float vary(String sentence, int index, int salt) {
        int h = (sentence == null ? 0 : sentence.hashCode()) * 31 + index * 131 + salt * 7919;
        h ^= h >>> 15; h *= 0x2c1b3c6d; h ^= h >>> 12; h *= 0x297a2d39; h ^= h >>> 15;
        return ((h >>> 8) & 0xffff) / 32767.5f - 1f;
    }

    private static int words(String s) { String t = s == null ? "" : s.trim(); return t.isEmpty() ? 0 : t.split("\\s+").length; }

    /** @param first the sentence opens the answer or follows a long pause; @param last it is followed by a long pause or ends the answer. */
    static float energy(String sentence, int index, boolean first, boolean last) {
        String s = sentence == null ? "" : sentence;
        boolean gentle = GENTLE.matcher(s).find(), serious = SERIOUS.matcher(s).find(), bright = BRIGHT.matcher(s).find();
        int n = words(s);
        float e;
        // A clear feeling sets the level; position and chance only move it a little.
        if (gentle) e = -0.35f + 0.08f * vary(s, index, 1);
        else if (serious) e = -0.1f + 0.1f * vary(s, index, 1);
        else if (bright) e = (s.contains("!") ? 0.9f : 0.75f) + 0.1f * vary(s, index, 1);
        else {
            e = NEUTRAL;
            if (s.contains("!")) e += 0.3f;
            if (s.trim().endsWith("?")) e += 0.15f;
            if (first) e += 0.25f;
            if (last && !first) e -= 0.2f;
            if (n >= 18) e -= 0.1f;
            e += 0.3f * vary(s, index, 1);
        }
        // The voice model speaks very short sentences high by itself; more brightness on top sounds shrill.
        if (n > 0 && n <= 4) e = Math.min(e, 0f);
        return Math.max(MIN, Math.min(MAX, e));
    }

    /** Tempo against her normal tempo: slower when gentle or short and weighty, quicker when bright or long. */
    static float tempo(String sentence, int index) {
        String s = sentence == null ? "" : sentence;
        float t = 1f;
        if (GENTLE.matcher(s).find()) t *= 0.90f;
        else if (SERIOUS.matcher(s).find()) t *= 0.95f;
        else if (BRIGHT.matcher(s).find()) t *= 1.05f;
        int n = words(s);
        if (n > 0 && n <= 4) t *= 0.95f;
        if (n >= 16) t *= 1.04f;
        t *= 1f + 0.05f * vary(s, index, 2);
        return Math.max(0.82f, Math.min(1.14f, t));
    }

    /** Pitch factor for calm, low moments. The melody ladder cannot go far down without losing the falling sentence
     *  endings, so below neutral the sound is also played a little lower: up to one semitone at the calmest step
     *  (a real speaker's sad voice measured 1.6 semitones below her neutral one). 1 = unchanged. */
    static float pitch(float energy) {
        return energy >= 0 ? 1f : (float) Math.pow(2, Math.max(MIN, energy) * 2.5 / 12.0);
    }

    /** The step of the melody ladder for an energy: 0 (lowest) to STEPS - 1 (brightest). */
    static int step(float energy) {
        int i = Math.round((Math.max(MIN, Math.min(MAX, energy)) - MIN) / STEP);
        return Math.max(0, Math.min(STEPS - 1, i));
    }
    static float energyOf(int step) { return MIN + STEP * step; }
}
