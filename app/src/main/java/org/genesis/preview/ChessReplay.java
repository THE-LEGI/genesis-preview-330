package org.genesis.preview;

/** Update 63: the speeds of the replay (a finished game played back like a video). Plain Java, so tests can check it. */
final class ChessReplay {
    private ChessReplay() {}
    static final float[] SPEEDS = {0.25f, 0.5f, 0.75f, 1f, 2f, 3f};
    static final int NORMAL = 3;
    /** At 1x one move is shown each second. */
    static long delay(int speed) { return Math.round(1000 / SPEEDS[Math.max(0, Math.min(SPEEDS.length - 1, speed))]); }
    static String label(int speed) { float s = SPEEDS[Math.max(0, Math.min(SPEEDS.length - 1, speed))]; return (s == Math.round(s) ? String.valueOf(Math.round(s)) : String.valueOf(s)) + "×"; }
    static int next(int speed) { return (speed + 1) % SPEEDS.length; }
    /** The side of the biggest square that fits in a picture, and where it starts, as {left, top, side}. */
    static int[] square(int width, int height) { int side = Math.min(width, height); return new int[]{(width - side) / 2, (height - side) / 2, side}; }
    /** Update 63: where a picture of the given drawn size may lie so that it always covers a window of the given size. */
    static float hold(float at, float drawn, float window) { return Math.min(0f, Math.max(window - drawn, at)); }
    /** The smallest zoom at which a picture covers a square window. */
    static float cover(int width, int height, float window) { return window / Math.min(width, height); }
    /** How much a picture must be shrunk while reading so that its shorter side is still at least the wanted size (a power of two). */
    static int sample(int width, int height, int want) { int n = 1; while (Math.min(width, height) / (n * 2) >= want) n *= 2; return n; }
}
