package org.genesis.preview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Update 78: what her ears do with sound before they listen, without anything of Android, so it can be tested on a computer.
 * Any sound becomes 16,000 samples a second in one channel, and is cut into pieces of at most half a minute, always in a pause.
 */
final class EarsRules {
    private EarsRules() {}
    /** The hearing model wants 16,000 samples a second. The pause finder looks at 512 of them (32 ms) at a time. */
    static final int RATE = 16000, FRAME = 512;

    static long ms(long samples) { return samples * 1000 / RATE; }
    static long samples(long ms) { return ms * RATE / 1000; }

    // ------------------------------------------------------------------------------------------ 16,000 samples a second

    /**
     * Changes the number of samples a second and puts all channels together. It works on blocks of any size and gives the same as in one go.
     * Every new sample is a weighted sum of the old ones around it, so high tones do not come back as false low ones.
     */
    static final class Narrow {
        private final int channels, up, down, reach; private final float[][] weights;
        private float[] near; private int filled; private long first, next;           // the last mixed samples · number of the first of them · number of the next new one

        Narrow(int rate, int channels) {
            if (rate < 4000 || rate > 768000 || channels < 1 || channels > 32) throw new IllegalArgumentException("Unusual sound: " + rate + " Hz, " + channels + " channels");
            this.channels = channels; int a = RATE, b = rate; while (b != 0) { int t = a % b; a = b; b = t; }
            up = RATE / a; down = rate / a; boolean same = up == down;
            reach = same ? 0 : (int) Math.ceil(18 * Math.max(1.0, rate / (double) RATE)); weights = new float[same ? 0 : up][];
            double edge = 0.96 * Math.min(1.0, RATE / (double) rate);                 // a little below the highest tone that both sides can hold
            for (int p = 0; p < weights.length; p++) {
                float[] w = new float[2 * reach]; double sum = 0;
                for (int i = 0; i < w.length; i++) { double x = i - reach + 1 - p / (double) up; w[i] = (float) (wave(edge * x) * hill(x / reach)); sum += w[i]; }
                for (int i = 0; i < w.length; i++) w[i] /= sum;
                weights[p] = w;
            }
            near = new float[Math.max(8192, 8 * reach)]; filled = Math.max(0, reach - 1); first = -filled;      // before the first sample there is silence
        }
        private static double wave(double x) { return Math.abs(x) < 1e-9 ? 1 : Math.sin(Math.PI * x) / (Math.PI * x); }
        /** The Kaiser window: lets the weights run out softly. */
        private static double hill(double x) { return Math.abs(x) >= 1 ? 0 : bessel(7.5 * Math.sqrt(1 - x * x)) / bessel(7.5); }
        private static double bessel(double x) { double s = 1, t = 1; for (int k = 1; k < 40; k++) { t *= x / 2 / k * (x / 2 / k); s += t; } return s; }

        /** @param count numbers in the block; for every moment the channels stand one after the other. */
        short[] feed(float[] block, int count) {
            int n = count / channels; if (filled + n > near.length) near = Arrays.copyOf(near, Math.max(2 * near.length, filled + n));
            for (int i = 0, at = 0; i < n; i++) { float s = 0; for (int c = 0; c < channels; c++) s += block[at++]; near[filled++] = s / channels; }
            return take();
        }
        short[] feed(short[] block, int count) { float[] f = new float[count]; for (int i = 0; i < count; i++) f[i] = block[i] / 32768f; return feed(f, count); }
        /** The last samples, when nothing more comes. */
        short[] end() {
            if (reach == 0) return new short[0];
            long all = ((first + filled) * up + down - 1) / down; short[] rest = feed(new float[channels * (reach + 1)], channels * (reach + 1));      // as many new samples as the old ones last
            return Arrays.copyOf(rest, (int) Math.max(0, rest.length - Math.max(0, next - all)));
        }
        private short[] take() {
            long until = first + filled; int n = 0; short[] out = new short[(int) Math.max(0, (until * up - next * down) / down + 2)];
            for (long at; (at = next * down / up) + reach < until; next++) {
                float s = 0; int from = (int) (at - first);
                if (reach == 0) s = near[from]; else { float[] w = weights[(int) (next * down % up)]; from -= reach - 1; for (int i = 0; i < w.length; i++) s += w[i] * near[from + i]; }
                out[n++] = (short) Math.max(-32768, Math.min(32767, Math.round(s * 32768)));
            }
            int gone = (int) Math.max(0, Math.min(filled, next * down / up - Math.max(0, reach - 1) - first));
            System.arraycopy(near, gone, near, 0, filled - gone); filled -= gone; first += gone; return Arrays.copyOf(out, n);
        }
    }

    // ------------------------------------------------------------------------------------------ pauses

    /** A piece of the recording, ready to be heard. "torn" = there was no pause for half a minute, so its last word may be cut in two. */
    static final class Piece {
        /** Number of its first sample in the recording. */
        final long from; final short[] sound; final float[] speech; final boolean torn;
        Piece(long from, short[] sound, float[] speech, boolean torn) { this.from = from; this.sound = sound; this.speech = speech; this.torn = torn; }
        long to() { return from + sound.length; }
    }

    /**
     * Cuts the recording where nobody speaks. More context makes fewer mistakes, and one long piece is quicker than many short ones, so a piece may
     * grow to 28.8 seconds; the longer it already is, the shorter a pause may be to end it. Silence and noise without speech are left out.
     */
    static final class Cutter {
        /** In frames of 32 ms: the longest piece · sound that is kept before the first word and after the last one. */
        static final int MOST = 900, BEFORE = 8, AFTER = 10;
        private static final int SECOND = 31;
        private static final float SPEAKS = 0.5f, SILENT = 0.35f;
        private short[] sound = new short[(MOST + 100) * FRAME]; private float[] speech = new float[MOST + 100];
        private long base; private int frames, seen;               // sample number of the first frame in the memory · how many frames are there · how many were looked at
        private int start = -1, said, run, longest, quiet;         // first frame of the open piece · frames in it with speech, all, right now and at most without a break · frames since somebody spoke
        private final List<Piece> ready = new ArrayList<>();

        /** @param from number of the first sample that will come; more than 0 when an earlier hearing goes on. */
        Cutter(long from) { base = from; }

        /** One more frame, and how likely somebody speaks in it (0..1). */
        void feed(short[] block, int at, float likely) {
            room(frames + 1); System.arraycopy(block, at, sound, frames * FRAME, FRAME); speech[frames++] = likely; look();
        }
        private void room(int n) { if (n > speech.length) { speech = Arrays.copyOf(speech, n + 200); sound = Arrays.copyOf(sound, (n + 200) * FRAME); } }

        private void look() {
            while (seen < frames) {
                float p = speech[seen++];
                if (start < 0) { if (p >= SPEAKS) { start = Math.max(0, seen - 1 - BEFORE); said = run = longest = 1; quiet = 0; } else if (seen > 64) drop(seen - BEFORE); continue; }
                if (p >= SPEAKS) { said++; longest = Math.max(longest, ++run); quiet = 0; } else { run = 0; if (p < SILENT || quiet > 0) quiet++; }
                if (quiet >= enough(seen - quiet - start)) cut(seen - quiet, false);
                else if (seen - start >= MOST) { int at = best(); cut(at < 0 ? thinnest() : at, at < 0); }
            }
        }
        /** How many quiet frames end a piece of this length. A piece under 4 seconds waits long for company: alone it is harder to understand. */
        private static int enough(int length) { int s = length / SECOND; return s < 4 ? 125 : s < 12 ? 40 : s < 20 ? 16 : 7; }
        /** Where the words end before the longest pause in the later part of a full piece, or -1. A later pause counts a little more. */
        private int best() {
            int from = start + MOST * 2 / 5, at = -1; float most = 2.5f;
            for (int i = from, run = 0; i <= seen; i++) {
                if (i < seen && speech[i] < SILENT) { run++; continue; }
                if (run > 0) { float worth = run * (0.6f + 0.4f * (i - from) / (seen - from)); if (worth > most) { most = worth; at = i - run; } }
                run = 0;
            }
            return at;
        }
        /** No pause at all: the moment of the last five seconds that sounds least like speech. */
        private int thinnest() {
            int at = seen - 2; float least = 9;
            for (int i = seen - 5 * SECOND; i < seen - 1; i++) { float v = speech[i - 1] + 2 * speech[i] + speech[i + 1]; if (v <= least) { least = v; at = i; } }
            return at;
        }
        /** Ends the open piece where its words end, and looks at the frames behind it once more. */
        private void cut(int at, boolean torn) {
            int end = at; if (!torn) { int gap = 0; while (at + gap < seen && speech[at + gap] < SILENT && gap < 2 * AFTER) gap++; end = at + (gap + 1) / 2; }
            if (longest >= 4 || said >= 12) ready.add(new Piece(base + (long) start * FRAME, Arrays.copyOfRange(sound, start * FRAME, end * FRAME), Arrays.copyOfRange(speech, start, end), torn));
            start = -1; drop(end); seen = 0;
        }
        /** Forgets the first frames. */
        private void drop(int n) { System.arraycopy(sound, n * FRAME, sound, 0, (frames - n) * FRAME); System.arraycopy(speech, n, speech, 0, frames - n); frames -= n; seen -= n; base += (long) n * FRAME; }

        /** The end of a torn piece is heard again together with what follows: from this frame of the piece on. Call it right after next(). */
        void again(Piece p, int frame) {
            int n = p.speech.length - frame; if (n <= 0 || p.to() != base || !ready.isEmpty()) return;
            room(frames + n); System.arraycopy(sound, 0, sound, n * FRAME, frames * FRAME); System.arraycopy(speech, 0, speech, n, frames);
            System.arraycopy(p.sound, frame * FRAME, sound, 0, n * FRAME); System.arraycopy(p.speech, frame, speech, 0, n);
            frames += n; base -= (long) n * FRAME; seen = 0; start = -1; look();
        }
        /** Nothing more comes. */
        void end() { if (start >= 0) cut(seen - quiet, false); }
        /** The next finished piece, or null when more sound is needed. */
        Piece next() { return ready.isEmpty() ? null : ready.remove(0); }
        /** Everything before this sample is done: it was given out as a piece, or nobody spoke. */
        long done() { return ready.isEmpty() ? base + (long) (start >= 0 ? start : Math.max(0, seen - BEFORE)) * FRAME : ready.get(0).from; }
    }

    /** How loud a frame is, from 0 (silence) to Transcript.LEVELS (very loud). */
    static int level(short[] sound, int at) {
        double sum = 0; for (int i = at; i < at + FRAME; i++) sum += (double) sound[i] * sound[i];
        double db = 10 * Math.log10(sum / FRAME / (32768.0 * 32768.0) + 1e-9); return (int) Math.round(Math.max(0, Math.min(1, (db + 55) / 47)) * Transcript.LEVELS);
    }

    // ------------------------------------------------------------------------------------------ words

    /**
     * What the writer is asked for: verbatim writes down every word, clean leaves out "um" and slips of the tongue (for a message to Gen).
     * An empty language lets it find out by itself.
     */
    static String task(boolean clean, String language) { return (clean ? "<|clean|>" : "<|verbatim|>") + ("de".equals(language) || "en".equals(language) ? "<|" + language + "|>" : "<|unklang|>"); }

    private static final String DE = " der die das und ist nicht ich ein eine zu den mit auf für sich es im dem von auch war wir sie er dass wie aber noch nur haben hat wird sind ",
        EN = " the and of to is that it was for on with as he be at by this had not are but from they you we have his her which there ";
    /** "de" or "en" when the text clearly is German or English, otherwise "". At least every sixth word has to be one of the most common ones. */
    static String language(String text) {
        int de = 0, en = 0, all = 0; for (String w : text.toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}]+")) if (!w.isEmpty()) { all++; if (DE.contains(" " + w + " ")) de++; if (EN.contains(" " + w + " ")) en++; }
        return all < 8 ? "" : de * 6 >= all && de > 2 * en ? "de" : en * 6 >= all && en > 2 * de ? "en" : "";
    }

    /** Somebody who spoke for two minutes should not lose everything because of a few words too many: the end is left out, and "…" shows it. */
    static String fits(String text, int most) { if (text.length() <= most) return text; int at = text.lastIndexOf(' ', most - 2); return text.substring(0, at < most / 2 ? most - 2 : at) + " …"; }

    /**
     * The writer knows the place of a word only roughly. Where a pause lies, the word before it ends and the word behind it begins there exactly, and no
     * word begins before somebody speaks. A click or a breath of at most 160 ms that stands alone in a pause is no word.
     */
    static List<Transcript.Word> placed(List<Transcript.Word> words, Piece p) {
        int n = words.size(), m = p.speech.length, begins = (int) ms(p.from), frame = 1000 * FRAME / RATE; if (n == 0) return words;
        List<int[]> said = new ArrayList<>();      // the stretches in which somebody speaks: first frame, the one behind the last
        for (int a = 0, b; a < m; a = b) { b = a + 1; if (p.speech[a] < 0.35f) continue; while (b < m && p.speech[b] >= 0.35f) b++; int[] last = said.isEmpty() ? null : said.get(said.size() - 1); if (last != null && a - last[1] < 3) last[1] = b; else said.add(new int[]{a, b}); }
        for (int i = 0; i < said.size() && said.size() > 1; ) { int[] s = said.get(i); if (s[1] - s[0] <= 5 && (i == 0 || s[0] - said.get(i - 1)[1] >= 10) && (i + 1 == said.size() || said.get(i + 1)[0] - s[1] >= 10)) said.remove(i); else i++; }
        if (said.isEmpty()) return words;
        int[] from = new int[n], to = new int[n], go = new int[n], stop = new int[n]; for (int i = 0; i < n; i++) { from[i] = words.get(i).from - begins; to[i] = words.get(i).to - begins; go[i] = stop[i] = -1; }
        go[0] = said.get(0)[0] * frame; stop[n - 1] = said.get(said.size() - 1)[1] * frame;
        for (int k = 1, used = -1, had = 0; k < said.size(); k++) {      // every pause goes to the nearest border between two words
            int a = said.get(k - 1)[1] * frame, b = said.get(k)[0] * frame, best = -1, least = 600; for (int i = 0; i + 1 < n; i++) { int far = to[i] < a ? a - to[i] : Math.max(0, to[i] - b); if (far < least || far == least && far > 0 && best >= 0) { least = far; best = i; } }
            if (best < 0 || best < used || best == used && least >= had) continue; stop[best] = a; go[best + 1] = b; used = best; had = least;
        }
        for (int s = 0, e; s < n; s = e + 1) {      // the words between two pauses keep their places as far as they fit in
            e = s; while (stop[e] < 0) e++; int low = go[s], high = Math.max(low + 1, stop[e]), least = Math.max(1, Math.min(60, (high - low) / (e - s + 1)));
            from[s] = low; for (int i = s + 1; i <= e; i++) from[i] = Math.max(from[i], from[i - 1] + least); for (int i = e; i > s; i--) from[i] = Math.max(low, Math.min(from[i], high - least * (e - i + 1))); for (int i = s; i <= e; i++) to[i] = i < e ? from[i + 1] : high;
        }
        List<Transcript.Word> out = new ArrayList<>(n); for (int i = 0; i < n; i++) { Transcript.Word w = words.get(i); out.add(new Transcript.Word(begins + from[i], begins + Math.max(from[i] + 1, to[i]), w.sure, w.text)); }
        return out;
    }
    /** How many words of a torn piece are surely whole: the ones that end a second and a half before the cut. 0 = better keep everything. */
    static int whole(List<Transcript.Word> words, Piece p) {
        int limit = (int) ms(p.to()) - 1500, n = 0; while (n < words.size() && words.get(n).to <= limit) n++;
        return n < words.size() && n > 0 && words.get(n - 1).to - ms(p.from) >= 8000 ? n : 0;
    }
    /** The frame of the piece in which the last of these words ends; from there the sound is heard again. */
    static int frameAfter(List<Transcript.Word> words, Piece p) { return (int) Math.max(1, Math.min(p.speech.length - 1, (words.get(words.size() - 1).to - ms(p.from)) * RATE / 1000 / FRAME)); }
}
