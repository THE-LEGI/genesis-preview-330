package org.genesis.preview;

/**
 * Update 78: Gen's small windows are always dark, also when the app is light. This class knows which colour can be read there: the colours of the
 * light pages have their twins from the dark ones, any other colour becomes lighter until it can be read. Plain numbers, so it is tested on a computer.
 */
final class Ink {
    private Ink() {}
    static final int WORDS = 0xFFF2F0F8, QUIET = 0xFFB9B5C6, ACCENT = 0xFFA991F7, PROBLEM = 0xFFD1B5FF;
    /** The colours of the light pages and their twins: words, quiet words, accent, problems. */
    private static final int[][] TWINS = {{0xFF23212C, WORDS}, {0xFF514E61, QUIET}, {0xFF6946B7, ACCENT}, {0xFF623EAC, PROBLEM}};

    private static float part(int v) { float s = (v & 255) / 255f; return s <= 0.04045f ? s / 12.92f : (float) Math.pow((s + 0.055f) / 1.055f, 2.4f); }
    /** How light a colour looks, 0 to 1. */
    static float light(int c) { return 0.2126f * part(c >> 16) + 0.7152f * part(c >> 8) + 0.0722f * part(c); }
    static boolean dark(int ground) { return light(ground) < 0.18f; }
    /** How far apart two colours are for the eye, from 1 (the same) to 21 (black and white). Words need 4.5, large signs 3. */
    static float contrast(int a, int b) { float x = light(a) + 0.05f, y = light(b) + 0.05f; return x > y ? x / y : y / x; }

    /** The colour for words on this ground: the same one when it can be read or when the ground is light, otherwise its twin or a lighter tone of it. */
    static int on(int ground, int colour) {
        int solid = colour | 0xFF000000;
        if (!dark(ground) || contrast(ground, MotionMath.mixColor(ground, solid, (colour >>> 24) / 255f)) >= 3f) return colour;
        for (int[] twin : TWINS) if (twin[0] == colour) return twin[1];
        if ((colour & 0xFFFFFF) == 0) return (colour >>> 24) > 0xB0 ? WORDS : QUIET;      // Android writes with black: strong for words, weak for hints
        int out = solid; for (float t = 0.1f; t <= 1f && contrast(ground, out) < 4.5f; t += 0.1f) out = MotionMath.mixColor(solid, 0xFFFFFFFF, t); return out;
    }
}
