package org.genesis.preview;

import java.util.ArrayList;
import java.util.List;

/**
 * Update 47: what the natural voice says in one breath. Sentences that belong together and have a
 * similar mood are spoken in one go, so the melody runs across them like a person's; a sentence with a
 * different mood, or after a long pause, starts a new breath with its own pitch level and tempo.
 * A very short sentence always joins its neighbour: spoken alone, the voice model makes it too high.
 * No Android classes: the host tests run exactly what the phone runs.
 */
final class VoicePlan {
    private VoicePlan() {}

    static final class Part {
        String sounds; int pauseMs, sentences; float tempo, energy;
    }

    /** Whether the next sentence joins the breath: not after a long pause, not too long; the first breath stays short so she starts quickly. */
    static boolean joins(int have, int add, int pauseBefore, boolean first) {
        return pauseBefore < 700 && have + 1 + add <= (first ? 110 : 240);
    }

    /** Plays the sound lower (factor below 1) or higher by reading it slower or faster; made at speed / factor, the length stays the same. */
    static float[] repitch(float[] y, float factor) {
        if (y == null || y.length < 2 || Math.abs(factor - 1f) < 0.001f) return y;
        int n = (int) (y.length / factor);
        float[] out = new float[n];
        for (int i = 0; i < n; i++) {
            float at = i * factor;
            int a = (int) at;
            if (a >= y.length - 1) { out[i] = y[y.length - 1]; continue; }
            float t = at - a;
            out[i] = y[a] * (1f - t) + y[a + 1] * t;
        }
        return out;
    }

    static List<Part> of(Phonemizer phonemizer, List<SpeechText.Segment> plan) {
        List<Part> parts = new ArrayList<>();
        boolean opens = true;
        for (int i = 0; i < plan.size(); i++) {
            SpeechText.Segment segment = plan.get(i);
            String sounds = phonemizer.sounds(segment.text);
            if (sounds.isEmpty()) continue;
            boolean closes = i == plan.size() - 1 || segment.pauseMs >= 700;
            float energy = VoiceMood.energy(segment.text, i, opens, closes);
            float tempo = VoiceMood.tempo(segment.text, i) * segment.ratePercent / 100f;
            opens = closes;
            Part last = parts.isEmpty() ? null : parts.get(parts.size() - 1);
            if (last != null && (Math.abs(last.energy - energy) < 0.2f || sounds.length() < 30 || last.sounds.length() < 30) && joins(last.sounds.length(), sounds.length(), last.pauseMs, parts.size() == 1)) {
                last.sounds = last.sounds + " " + sounds;
                last.tempo = (last.tempo * last.sentences + tempo) / (last.sentences + 1);
                last.energy = (last.energy * last.sentences + energy) / (last.sentences + 1);
                last.sentences++; last.pauseMs = segment.pauseMs;
            } else {
                Part p = new Part(); p.sounds = sounds; p.pauseMs = segment.pauseMs; p.tempo = tempo; p.energy = energy; p.sentences = 1;
                parts.add(p);
            }
        }
        return parts;
    }
}
