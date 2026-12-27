package org.genesis.preview;

import static org.genesis.preview.FaceView.Machine.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/**
 * Update 79: her face as numbers, without a phone. In every mood, inner state, look, blink, movement and on every way between two moods:
 * eyes and mouth are simple closed shapes, the light points stay inside the eyes, the lashes start on the eyes, nothing touches the brows or the sign,
 * nothing leaves her head, left is the mirror of right, no picture jumps, and after each movement she is back in the pose of her mood.
 * "full" as the first argument checks about five times as many faces.
 */
public final class FaceMachineTest {
    private static final int MOODS = 17, SURPRISED = 12, SPEAKING = 14;
    /** The least room of each kind, as part of the face diameter, and where it was found. */
    private static final class Room {
        final Map<String, double[]> least = new TreeMap<>(); final Map<String, String> where = new TreeMap<>(); int faces;
        final float[] o = new float[EYE], q = new float[4], l = new float[7], lips = new float[LIPS], one = new float[2 * 48], two = new float[2 * 48], mouth = new float[2 * 32];
        final float[][] lash = new float[2][LASHES], brow = new float[2][6], thin = new float[4][2 * 8], arch = new float[2][2 * 12];
        void low(String kind, double room, String at) { double[] a = least.computeIfAbsent(kind, k -> new double[] {9}); if (room < a[0]) { a[0] = room; where.put(kind, at); } }
        void add(Room r) { faces += r.faces; for (String k : r.least.keySet()) low(k, r.least.get(k)[0], r.where.get(k)); }
    }

    private static int cubic(float[] p, int a, int n, float[] to, int k) {
        for (int i = 0; i < n; i++, k += 2) { float t = i / (float) n, u = 1 - t; for (int e = 0; e < 2; e++) to[k + e] = u * u * u * p[a + e] + 3 * u * u * t * p[a + 2 + e] + 3 * u * t * t * p[a + 4 + e] + t * t * t * p[a + 6 + e]; } return k;
    }
    private static int quad(float[] p, int a, int n, float[] to, int k) {
        for (int i = 0; i < n; i++, k += 2) { float t = i / (float) n, u = 1 - t; for (int e = 0; e < 2; e++) to[k + e] = u * u * p[a + e] + 2 * u * t * p[a + 2 + e] + t * t * p[a + 4 + e]; } return k;
    }
    /** The outline of an eye as 48 points. */
    private static float[] eyeLine(float[] o, float[] to) {
        int k = cubic(o, 2, 10, to, 0); k = quad(o, 8, 4, to, k); k = cubic(o, 12, 10, to, k); k = cubic(o, 20, 10, to, k); k = quad(o, 26, 4, to, k); cubic(o, 30, 10, to, k); return to;
    }
    private static double side(float ax, float ay, float bx, float by, float cx, float cy) { return (double) (bx - ax) * (cy - ay) - (double) (by - ay) * (cx - ax); }
    private static boolean cuts(float[] p) {
        int n = p.length / 2; final double z = 1e-9;
        for (int i = 0; i < n; i++) for (int j = i + 2; j < n; j++) {
            if (i == 0 && j == n - 1) continue; int a = 2 * i, b = 2 * ((i + 1) % n), c = 2 * j, d = 2 * ((j + 1) % n);
            if (Math.max(p[a], p[b]) < Math.min(p[c], p[d]) || Math.max(p[c], p[d]) < Math.min(p[a], p[b]) || Math.max(p[a + 1], p[b + 1]) < Math.min(p[c + 1], p[d + 1]) || Math.max(p[c + 1], p[d + 1]) < Math.min(p[a + 1], p[b + 1])) continue;
            double e = side(p[a], p[a + 1], p[b], p[b + 1], p[c], p[c + 1]), f = side(p[a], p[a + 1], p[b], p[b + 1], p[d], p[d + 1]), g = side(p[c], p[c + 1], p[d], p[d + 1], p[a], p[a + 1]), h = side(p[c], p[c + 1], p[d], p[d + 1], p[b], p[b + 1]);
            if ((e > z && f < -z || e < -z && f > z) && (g > z && h < -z || g < -z && h > z)) return true;
        }
        return false;
    }
    private static double far(float x, float y, float ax, float ay, float bx, float by) {
        double dx = bx - ax, dy = by - ay, l = dx * dx + dy * dy, t = l < 1e-14 ? 0 : Math.max(0, Math.min(1, ((x - ax) * dx + (y - ay) * dy) / l)); return Math.hypot(x - ax - t * dx, y - ay - t * dy);
    }
    /** How far a point is inside an outline; below 0 = outside. */
    private static double inside(float[] p, float x, float y) {
        double d = 9; boolean in = false; int n = p.length / 2;
        for (int i = 0, j = n - 1; i < n; j = i++) { float ax = p[2 * i], ay = p[2 * i + 1], bx = p[2 * j], by = p[2 * j + 1]; d = Math.min(d, far(x, y, ax, ay, bx, by)); if ((ay > y) != (by > y) && x < (bx - ax) * (y - ay) / (by - ay) + ax) in = !in; }
        return in ? d : -d;
    }

    /** One face. sign: how large the sign at the top right is now, 0..1.2. */
    private static void look(FaceView.Machine m, Room r, float sign, String at) {
        MotionMath.Spring[] v = m.v; double ca = Math.cos(Math.toRadians(v[TILT].at)), sa = Math.sin(Math.toRadians(v[TILT].at)); r.faces++;
        for (int e = 0; e < 2; e++) {
            int i = e == 0 ? -1 : 1; float[] o = r.o, l = r.l, lash = r.lash[e], brow = r.brow[e], p = e == 0 ? r.one : r.two;
            eye(v, i, 1f, o); lashes(v, i, 1f, o, lash, r.q); brow(v, i, 1f, o, brow); light(v, o, l); float x = o[0], y = o[1];
            for (float f : o) if (Float.isNaN(f) || Float.isInfinite(f)) throw new AssertionError("no number: " + at);
            turn(v, 1f, o, 2, 38, x, y); turn(v, 1f, lash, 0, LASHES, x, y); turn(v, 1f, brow, 0, 6, 0f, 0f); turn(v, 1f, l, 0, 4, x, y);
            if (cuts(eyeLine(o, p))) throw new AssertionError("the outline of an eye cuts itself: " + at);
            if (l[6] > 0.05f) { r.low("large light point in the eye", inside(p, l[0], l[1]) - l[4], at); r.low("small light point in the eye", inside(p, l[2], l[3]) - l[5], at); r.low("light points apart", Math.hypot(l[0] - l[2], l[1] - l[3]) - l[4] - l[5], at); }
            float[] b = r.arch[e]; quad(brow, 0, 12, b, 0);
            for (int n = 0; n < LASHES; n += 6) {
                float[] t = r.thin[2 * e + n / 6]; quad(lash, n, 8, t, 0); r.low("lash starts on the eye", inside(p, lash[n], lash[n + 1]) + 0.0125, at);
                for (int k = 0; k < t.length; k += 2) { double d = 9; for (int z = 0; z + 3 < b.length; z += 2) d = Math.min(d, far(t[k], t[k + 1], b[z], b[z + 1], b[z + 2], b[z + 3])); r.low("lash away from the brow", d - 0.0115, at); r.low("lash in her head", 0.5 - Math.hypot(t[k], t[k + 1]) - 0.0125 * (1 - k / (double) t.length), at); }
            }
            for (int k = 0; k < b.length; k += 2) { r.low("brow in her head", 0.5 - Math.hypot(b[k], b[k + 1]) - 0.0155, at); r.low("brow away from the eye", -inside(p, b[k], b[k + 1]) - 0.0155, at); }
            for (int k = 0; k < p.length; k += 2) r.low("eye in her head", 0.5 - Math.hypot(p[k], p[k + 1]), at);
            if (sign > 0.02f && i > 0) {
                double u = (SIGN + 0.009) * sign;
                for (int k = 0; k < b.length; k += 2) r.low("brow away from the sign", Math.hypot(b[k] * ca - b[k + 1] * sa - SIGN_AT, b[k] * sa + b[k + 1] * ca + SIGN_AT) - u - 0.0155 + 0.0085 * k / b.length, at);
                for (int n = 0; n < LASHES; n += 6) r.low("lash away from the sign", Math.hypot(lash[n + 4] * ca - lash[n + 5] * sa - SIGN_AT, lash[n + 4] * sa + lash[n + 5] * ca + SIGN_AT) - u - 0.002, at);
            }
        }
        float[] m2 = r.lips, p = r.mouth; mouth(v, 1f, m2); turn(v, 1f, m2, 0, 14, 0f, 0f); cubic(m2, 6, 16, p, cubic(m2, 0, 16, p, 0));
        if (cuts(p)) throw new AssertionError("the outline of her mouth cuts itself: " + at);
        double wide = LIP * (1 + 0.75 * m2[14]) / 2;
        for (int k = 0; k < p.length; k += 2) { r.low("mouth in her head", 0.5 - Math.hypot(p[k], p[k + 1]) - wide, at); r.low("mouth away from the eyes", Math.min(-inside(r.one, p[k], p[k + 1]), -inside(r.two, p[k], p[k + 1])) - wide, at); }
        if (Math.abs(v[TILT].at) < 1e-6 && Math.abs(v[GAZE_X].at) < 1e-6) {
            double d = 0; for (int n = 0; n < LASHES; n += 2) d = Math.max(d, Math.max(Math.abs(r.lash[0][n] + r.lash[1][n]), Math.abs(r.lash[0][n + 1] - r.lash[1][n + 1])));
            for (int n = 0; n < 6; n += 2) d = Math.max(d, Math.max(Math.abs(r.brow[0][n] + r.brow[1][n]), Math.abs(r.brow[0][n + 1] - r.brow[1][n + 1]))); r.low("left is the mirror of right", 1e-5 - d, at);
        }
    }

    private interface Part { void go(Room r) throws Exception; }
    private static FaceView.Machine in(int mood, int inner) { FaceView.Machine m = new FaceView.Machine(); if (inner < 8) m.mood(inner & 1, inner >> 1 & 1, inner >> 2 & 1); m.state(mood, false); return m; }
    private static float[] at(FaceView.Machine m) { float[] a = new float[COUNT]; for (int i = 0; i < COUNT; i++) a[i] = m.v[i].at; return a; }

    public static void main(String[] args) throws Exception {
        final boolean full = args.length > 0 && args[0].equals("full"); final float frame = full ? 0.008f : 0.016f; final int[] inners = full ? new int[] {0, 1, 2, 3, 4, 5, 6, 7, 8} : new int[] {0, 5, 8};
        List<Part> parts = new ArrayList<>();
        for (int i = 0; i < MOODS; i++) {
            final int st = i, sign = FaceView.sign(i) != 0 ? 1 : 0;
            parts.add(r -> {   // every mood in every inner state, looking to every side
                look(in(st, 8), r, sign, "mood " + st);
                for (int a = 0; a < 27; a++) { float e = (a % 3) / 2f, q = (a / 3 % 3) / 2f, c = a / 9 / 2f; FaceView.Machine m = new FaceView.Machine(); m.mood(e, q, c); m.state(st, false); look(m, r, sign, "mood " + st + " inner " + e + " " + q + " " + c);
                    for (int g = full ? 0 : a % 2; g < 9; g += full ? 1 : 2) { m.glance(0.4f * (g % 3 - 1), 0.3f * (g / 3 - 1)); for (int k = 0; k < 200; k++) m.step(0.016f); look(m, r, sign, "mood " + st + " inner " + e + " " + q + " " + c + " look " + g); } }
            });
            parts.add(r -> {   // every way from one mood to another, picture by picture; the sign follows a little later
                for (int to = 0; to < MOODS; to++) { FaceView.Machine m = in(st, 8); MotionMath.Spring mark = new MotionMath.Spring(0f, 18f, 0.62f, 0.004f); mark.go(FaceView.sign(to) != 0 ? 1f : 0f, 18f, 0.62f, FaceView.LATER); m.state(to, true); float[] was = at(m);
                    for (float t = 0; t < 1.4f; t += frame) { m.step(frame); mark.step(frame); look(m, r, mark.at, "way from " + st + " to " + to + " at " + Math.round(t * 1000) + " ms"); float[] now = at(m);
                        for (int n : new int[] {GAZE_X, GAZE_Y, SMILE, SPEAK, SKEW, SHAPE}) r.low("no jump", 0.75 - Math.abs(now[n] - was[n]) * 0.016 / frame, "way from " + st + " to " + to + " number " + n); r.low("no jump of the head", 5.0 - Math.abs(now[TILT] - was[TILT]) * 0.016 / frame, "way from " + st + " to " + to); was = now; } }
                FaceView.Machine m = in(st, 8); m.blink(true); for (float t = 0; t < 0.8f; t += frame) { m.step(frame); look(m, r, sign, "blink in " + st); }
            });
            for (int k = 0; k < FaceView.Machine.moves(st); k++) {
                final int mv = k;
                parts.add(r -> {   // every movement of this mood, also with a blink in the middle; the first one comes together with the sign
                    for (int inner : inners) for (int blink = 0; blink < 3; blink++) {
                        FaceView.Machine m = in(st, inner); m.begin(mv); float end = m.until() + 0.6f; MotionMath.Spring mark = new MotionMath.Spring(mv == 0 ? 0f : sign, 18f, 0.62f, 0.004f); mark.go(sign, 18f, 0.62f, FaceView.LATER); boolean shut = blink == 0;
                        for (float t = 0; t < end; t += 1.5f * frame) { if (!shut && t > end / (1 + 2 * blink)) { shut = true; m.blink(blink == 2); } m.step(1.5f * frame); mark.step(1.5f * frame); look(m, r, mark.at, "mood " + st + " movement " + mv + " inner " + inner + " blink " + blink + " at " + Math.round(t * 1000) + " ms"); }
                    }
                    FaceView.Machine m = in(st, 8); float[] pose = at(m); m.begin(mv); for (int n = 0; n < 900; n++) m.step(0.008f); float[] now = at(m);
                    for (int n = 0; n < COUNT; n++) if (Math.abs(now[n] - pose[n]) > 0.02f) throw new AssertionError("mood " + st + ", movement " + mv + ": number " + n + " does not come back: " + pose[n] + " / " + now[n]);
                    if (m.step(0.016f)) throw new AssertionError("mood " + st + ", movement " + mv + " never ends");
                });
            }
        }
        for (int i = 0; i < (full ? 12 : 4); i++) {
            final int seed = 79 + i;
            parts.add(r -> {   // everything at once: changes, movements, blinks, looks and her voice at random moments, also with lost pictures
                Random z = new Random(seed); FaceView.Machine m = new FaceView.Machine(); String way = "start";
                for (int k = 0; k < 5000; k++) {
                    if (z.nextInt(40) == 0) { int to = z.nextInt(MOODS); m.state(to, true); way = "to " + to; } if (z.nextInt(60) == 0) m.act(z); if (z.nextInt(90) == 0) m.blink(z.nextBoolean());
                    if (z.nextInt(300) == 0) m.mood(z.nextFloat(), z.nextFloat(), z.nextFloat()); if (z.nextInt(80) == 0) m.glance(z.nextFloat() * 0.8f - 0.4f, z.nextFloat() * 0.25f - 0.12f); if (m.state() == SPEAKING && z.nextInt(12) == 0) m.speak(z.nextFloat());
                    m.step(z.nextInt(30) == 0 ? 0.064f : 0.012f); look(m, r, 0f, "random walk " + seed + "." + k + " " + way);
                }
            });
        }
        Room all = new Room(); long begun = System.nanoTime();
        parts.parallelStream().map(p -> { Room r = new Room(); try { p.go(r); } catch (Exception e) { throw new RuntimeException(e); } return r; }).forEachOrdered(all::add);
        StringBuilder bad = new StringBuilder();
        for (String k : all.least.keySet()) { String line = String.format(Locale.ROOT, "  %-30s %8.4f   %s%n", k, all.least.get(k)[0], all.where.get(k)); if (full || all.least.get(k)[0] < 0) System.out.print(line); if (all.least.get(k)[0] < 0) bad.append(line); }
        if (bad.length() > 0) throw new AssertionError("no room:\n" + bad);

        // the movements themselves: every mood has some, a change brings one at once, and a pause follows
        for (int st = 0; st < MOODS; st++) {
            FaceView.Machine m = in(st, 8); Random z = new Random(st); if (FaceView.Machine.moves(st) < 2) throw new AssertionError("mood " + st + " has no movement of its own");
            FaceView.Machine other = in(st == 0 ? 1 : 0, 8); other.state(st, true); if (other.until() <= 0f || other.entry() != other.until()) throw new AssertionError("no movement with the change into " + st);
            for (int k = 0; k < 40; k++) { float wait = m.act(z); if (wait < m.until() + 0.15f || wait > 12f) throw new AssertionError("mood " + st + " waits " + wait + " s"); }
            float[] before = at(m); int moved = 0; for (int k = 0; k < 60; k++) { m.step(0.016f); if (!Arrays.equals(before, at(m))) moved++; } if (moved < 5) throw new AssertionError("mood " + st + " does not move");
        }
        // a movement that is cut off by the next one leaves nothing behind
        for (int st = 0; st < MOODS; st++) for (int a = 1; a < FaceView.Machine.moves(st); a++) for (int b = 1; b < FaceView.Machine.moves(st); b++) {
            FaceView.Machine m = in(st, 8); float[] pose = at(m); m.begin(a); float half = m.until() * 0.6f; for (float t = 0; t < half; t += 0.016f) m.step(0.016f); m.begin(b); for (int k = 0; k < 500; k++) m.step(0.016f);
            float[] now = at(m); for (int n = 0; n < COUNT; n++) if (Math.abs(now[n] - pose[n]) > 0.02f) throw new AssertionError("mood " + st + ", movement " + b + " after half of " + a + ": number " + n + " stays at " + now[n] + ", not " + pose[n]);
        }
        // surprise is quick: the eyes are wide open within a tenth of a second and no blink comes first
        FaceView.Machine m = in(0, 8); m.state(SURPRISED, true); for (float t = 0; t < 0.1f; t += 0.01f) m.step(0.01f); if (m.v[SIZE].at < 1.08f || m.v[SHUT].at > 0.01f) throw new AssertionError("surprise is slow: " + m.v[SIZE].at + " " + m.v[SHUT].at);
        // the sign swings over when it comes, and it still stays inside the picture
        MotionMath.Spring mark = new MotionMath.Spring(0f, 18f, 0.62f, 0.004f); mark.go(1f); float widest = 0f; for (int k = 0; k < 200; k++) { mark.step(0.004f); widest = Math.max(widest, mark.at); }
        if (widest < 1.05f || SIGN_AT + (SIGN + 0.009f) * widest > 0.5f) throw new AssertionError("the sign is cut off: " + (SIGN_AT + (SIGN + 0.009f) * widest));
        // her face agrees with the line under her name
        for (String line : new String[] {"Reading the page…", "Reading public pages as text…", "Researching public sources…", "I read 3 pages about it…", "Lese die Seite…", "Lese öffentliche Seiten als Text…", "Recherchiere in öffentlichen Quellen…", "Ich lese eine Seite darüber…"}) if (!FaceView.reads(line)) throw new AssertionError("she reads: " + line);
        for (String line : new String[] {"", "I start…", "Sorting what I read…", "Sortiere, was ich gelesen habe…", "Looking for better open models…", "Already read", "Leser"}) if (FaceView.reads(line)) throw new AssertionError("she does not read: " + line);
        if (FaceView.poseOf("content") != FaceView.PROUD || FaceView.shown(FaceView.PROUD) < 2000) throw new AssertionError("work that passed its check makes her proud");
        // the same inner state again costs no picture
        if (!m.mood(0.2f, 0.5f, 0.5f) || m.mood(0.2f, 0.5f, 0.5f)) throw new AssertionError("the same inner state counts as a change");
        System.out.println("FaceMachineTest passed: " + all.faces + " faces" + (full ? " in " + (System.nanoTime() - begun) / 1_000_000_000L + " s" : ""));
    }
}
