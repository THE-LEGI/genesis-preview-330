package org.genesis.preview;

/**
 * Update 58: the twelve board colours, and the rule that lets one drawn piece set fit every board.
 * Each piece picture comes with a mask: which pixels are its coloured parts (cloth, gems, glow, leaves),
 * which are its body, and which stay untouched (outline and gold). Coloured parts take the board colour;
 * the body is made clearly bright for one side and clearly dark for the other, so the two sides can never
 * be confused. Plain Java, tested on the host.
 */
final class ChessTint {
    private ChessTint() {}
    static final int KEEP = 0, BODY = 128, ACCENT = 255;
    static final String[] EN = {"Amethyst", "Moss", "Wood", "Ocean", "Slate", "Midnight", "Blossom", "Jade", "Charcoal", "Sand", "Ice", "Honey", "Ruby", "Classic"};
    static final String[] DE = {"Amethyst", "Moos", "Holz", "Ozean", "Schiefer", "Mitternacht", "Blüte", "Jade", "Kohle", "Sand", "Eis", "Honig", "Rubin", "Klassik"};
    static final int[] LIGHT = {0xFFEBDCFF, 0xFFE6F2B8, 0xFFFFD9A0, 0xFFC4F1FF, 0xFFDCE6F5, 0xFF9FB0FF, 0xFFFFE0EC, 0xFFCFFBE6, 0xFFC9CBD6, 0xFFFFF0C9, 0xFFF0FCFF, 0xFFFFF0A8, 0xFFFFD6D6, 0xFFFFFFFF};
    static final int[] DARK = {0xFF8B3DFF, 0xFF5E9A1F, 0xFFC7651A, 0xFF0A84D6, 0xFF4F6FA8, 0xFF2B2FA8, 0xFFFF4F93, 0xFF00B37A, 0xFF3B3D4D, 0xFFE3A857, 0xFF4FC3F7, 0xFFFFA800, 0xFFE01B2F, 0xFF3A3A3A};      // Classic: a very dark grey, not pure black, so black pieces stay visible on it
    static final int BOARDS = 14;      // Update 61: Ruby (red) and Classic (black and white) joined the twelve
    /**
     * Update 78: the colour of the controls on the chess pages (switch, pills, sliders, chosen frames). A tone between the dark and the light
     * squares of the board: bright enough for the dark page, dark enough for the white thumb of a switch. Charcoal and Classic have no colour
     * of their own and keep the violet of the pages, because a grey switch looks switched off.
     */
    static final int[] CONTROL = {0xFFB47FFF, 0xFF82B145, 0xFFD88640, 0xFF4CACE5, 0xFF7C9CD4, 0xFF8490EA, 0xFFFF62A0, 0xFF38C898, 0xFFB39DFF, 0xFFE3A857, 0xFF4FC3F7, 0xFFFFA800, 0xFFEF6C78, 0xFFB39DFF};
    static final String[] SETS = {"heraldry", "space", "forest", "royal"};
    static final String[] SET_EN = {"Heraldry", "Space", "Forest", "Royal"};
    static final String[] SET_DE = {"Wappen", "Weltraum", "Wald", "Königlich"};

    static String boardName(int i) { return Lang.german() ? DE[i] : EN[i]; }
    static String setName(int i) { return Lang.german() ? SET_DE[i] : SET_EN[i]; }

    /** Hue 0..360, saturation 0..1, value 0..1. */
    static float[] hsv(int c) {
        float r = ((c >> 16) & 255) / 255f, g = ((c >> 8) & 255) / 255f, b = (c & 255) / 255f;
        float mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b)), d = mx - mn, h = 0;
        if (d > 1e-6f) { if (mx == r) h = ((g - b) / d) % 6; else if (mx == g) h = (b - r) / d + 2; else h = (r - g) / d + 4; h *= 60; if (h < 0) h += 360; }
        return new float[]{h, mx > 0 ? d / mx : 0, mx};
    }

    static int rgb(float h, float s, float v) {
        float x = ((h / 60f) % 6 + 6) % 6; int i = (int) Math.floor(x); float f = x - i, p = v * (1 - s), q = v * (1 - s * f), t = v * (1 - s * (1 - f)), r, g, b;
        switch (i) { case 0: r = v; g = t; b = p; break; case 1: r = q; g = v; b = p; break; case 2: r = p; g = v; b = t; break; case 3: r = p; g = q; b = v; break; case 4: r = t; g = p; b = v; break; default: r = v; g = p; b = q; }
        return (Math.round(r * 255) << 16) | (Math.round(g * 255) << 8) | Math.round(b * 255);
    }

    private static float unit(float v) { return v < 0 ? 0 : v > 1 ? 1 : v; }

    /** One pixel of a piece for one board: mask says what kind of pixel it is, target is the board's dark colour. */
    static int pixel(int c, int mask, boolean light, float[] target) {
        if (mask < 64) return c;
        float[] x = hsv(c); float h = x[0], s = x[1], v = x[2];
        if (mask >= 192) { h = target[0]; s = target[1] < 0.08f ? 0 : unit(s * Math.max(target[1], 0.35f) / 0.8f);      // on a black-and-white board the coloured parts turn silver-grey
            v = unit(v * (0.6f + 0.4f * target[2])); }
        else if (light) { s *= 0.35f; v = 0.62f + 0.38f * v; }
        else { s *= 0.5f; v = 0.12f + 0.36f * v; }
        return (c & 0xFF000000) | rgb(h, s, v);
    }

    /** Update 59: the two tones for the rows of taken pieces: {bright, dark}. Taken from the board, and pushed apart when the board's two colours are close. */
    /** Update 62: the order in which the boards are offered. Classic comes first and is the board of a new installation; the numbers saved on the phone stay as they were. */
    static final int[] SHOWN = {13, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12};
    static final int FIRST = 13;
    static int place(int board) { for (int i = 0; i < SHOWN.length; i++) if (SHOWN[i] == board) return i; return 0; }
    /** Update 62: taken pieces are plain white and plain black on every board. */
    static final int TAKEN_WHITE = 0xFFFFFFFF, TAKEN_BLACK = 0xFF000000;
    /** Update 62: "Dusk", the background of the playing screen (top, middle, bottom), and the lighter band laid over it. */
    static final int[] DUSK = {0xFF6F6AA8, 0xFF4A4780, 0xFF34325C};
    static final int BAND = 0x29FFFFFF;

    static int[] tones(int board) {
        float[] l = hsv(LIGHT[board]), d = hsv(DARK[board]);
        float lv = Math.max(l[2], 0.92f), ls = Math.min(l[1], 0.3f), dv = d[2], ds = Math.max(d[1], 0.45f);
        if (light(rgb(l[0], ls, lv)) - light(rgb(d[0], ds, dv)) < 0.42f) dv = Math.min(dv, 0.5f);
        return new int[]{0xFF000000 | rgb(l[0], ls, lv), 0xFF000000 | rgb(d[0], ds, dv)};
    }
    /** How bright a colour looks, 0..1. */
    static float light(int c) { return (0.299f * ((c >> 16) & 255) + 0.587f * ((c >> 8) & 255) + 0.114f * (c & 255)) / 255f; }

    /** A whole picture in place. The mask picture is grey: its red channel is read. */
    static void apply(int[] pixels, int[] mask, boolean light, int boardDark) {
        float[] target = hsv(boardDark);
        for (int i = 0; i < pixels.length; i++) if ((pixels[i] >>> 24) != 0) pixels[i] = pixel(pixels[i], (mask[i] >> 16) & 255, light, target);
    }
}
