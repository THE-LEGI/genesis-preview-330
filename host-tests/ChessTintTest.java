package org.genesis.preview;

/** Update 58: the colour rule that fits one piece set to every board. */
public final class ChessTintTest {
    static int n;
    static void ok(boolean c, String name) { if (!c) throw new AssertionError(name); n++; }
    static float value(int c) { return ChessTint.hsv(c)[2]; }
    /** How well two colours can be told apart, 1 (not at all) to 21 (black on white), as in the rules for readable pages. */
    static double contrast(int a, int b) { double x = bright(a), y = bright(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); }
    static double bright(int c) { double sum = 0; double[] part = {0.2126, 0.7152, 0.0722}; for (int i = 0; i < 3; i++) { double v = ((c >> (16 - 8 * i)) & 255) / 255.0; sum += part[i] * (v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4)); } return sum; }
    static float hueGap(float a, float b) { float d = Math.abs(a - b) % 360; return Math.min(d, 360 - d); }

    public static void main(String[] args) {
        ok(ChessTint.BOARDS == 14 && ChessTint.EN.length == 14 && ChessTint.DE.length == 14 && ChessTint.LIGHT.length == 14 && ChessTint.DARK.length == 14, "fourteen boards");
        ok("Ruby".equals(ChessTint.EN[12]) && "Classic".equals(ChessTint.EN[13]) && "Amethyst".equals(ChessTint.EN[0]), "Ruby and Classic come after the twelve, so saved choices keep their board");
        { float[] red = ChessTint.hsv(ChessTint.DARK[12]), grey = ChessTint.hsv(ChessTint.DARK[13]); ok((red[0] < 15 || red[0] > 345) && red[1] > 0.6f, "Ruby is red"); ok(ChessTint.SHOWN.length == ChessTint.BOARDS && ChessTint.SHOWN[0] == 13 && ChessTint.FIRST == 13 && ChessTint.place(13) == 0 && ChessTint.place(0) == 1 && ChessTint.place(12) == 13, "Classic is offered first and is the default"); { boolean[] seen = new boolean[ChessTint.BOARDS]; for (int x : ChessTint.SHOWN) seen[x] = true; for (boolean x : seen) ok(x, "every board is offered once"); }
          ok(ChessTint.LIGHT[13] == 0xFFFFFFFF && ChessTint.light(ChessTint.DARK[13]) < 0.26f && ChessTint.light(ChessTint.DARK[13]) > 0.15f, "Classic: pure white and a very dark grey");
          ok(ChessTint.DUSK.length == 3 && ChessTint.light(ChessTint.DUSK[0]) > ChessTint.light(ChessTint.DUSK[1]) && ChessTint.light(ChessTint.DUSK[1]) > ChessTint.light(ChessTint.DUSK[2]), "Dusk runs from lighter to darker");
          for (int c : ChessTint.DUSK) ok(ChessTint.light(c) > 0.18f && ChessTint.light(c) < 0.6f, "Dusk is a middle tone, so black and white pieces both stand out");
          ok((ChessTint.BAND >>> 24) > 0x18 && (ChessTint.BAND >>> 24) < 0x60 && (ChessTint.BAND & 0xFFFFFF) == 0xFFFFFF, "the band is a light veil");
          ok(grey[1] < 0.05f && ChessTint.hsv(ChessTint.LIGHT[13])[1] < 0.05f, "Classic has no colour");
          int silver = ChessTint.pixel(0xFF2060E0, 255, true, grey) ; float[] x = ChessTint.hsv(silver); ok(x[1] < 0.05f, "on Classic the coloured parts of the pieces turn grey " + x[1]); }
        ok(ChessTint.SETS.length == 4 && ChessTint.SET_EN.length == 4 && ChessTint.SET_DE.length == 4, "four sets");
        for (String name : ChessTint.EN) ok(name.indexOf(' ') < 0, "one word: " + name);
        // colour maths: there and back again
        for (int c : new int[]{0xFF8B3DFF, 0xFF00B37A, 0xFFFFA800, 0xFF3B3D4D, 0xFFFFFFFF, 0xFF000000, 0xFF123456}) { float[] x = ChessTint.hsv(c); int back = ChessTint.rgb(x[0], x[1], x[2]) | 0xFF000000;
            for (int shift = 0; shift <= 16; shift += 8) ok(Math.abs(((c >> shift) & 255) - ((back >> shift) & 255)) <= 1, "round trip " + Integer.toHexString(c)); }
        int outline = 0xFF111018, gold = 0xFFF6C94A, cloth = 0xFFC0202A, stone = 0xFF8A8478;
        for (int b = 0; b < ChessTint.BOARDS; b++) {
            float[] target = ChessTint.hsv(ChessTint.DARK[b]);
            // outline and gold are never touched
            ok(ChessTint.pixel(outline, ChessTint.KEEP, true, target) == outline && ChessTint.pixel(gold, ChessTint.KEEP, false, target) == gold, "kept pixels stay " + b);
            // coloured parts take the hue of the board
            int tinted = ChessTint.pixel(cloth, ChessTint.ACCENT, true, target);
            ok(hueGap(ChessTint.hsv(tinted)[0], target[0]) < 4 || ChessTint.hsv(tinted)[1] < 0.05f, "accent follows board " + ChessTint.EN[b]);
            // the two sides can never be confused: every bright body is much brighter than every dark body
            float darkest = 1, brightest = 0;
            for (int grey = 0x30; grey <= 0xFF; grey += 0x11) { int c = 0xFF000000 | grey << 16 | grey << 8 | grey; darkest = Math.min(darkest, value(ChessTint.pixel(c, ChessTint.BODY, true, target))); brightest = Math.max(brightest, value(ChessTint.pixel(c, ChessTint.BODY, false, target))); }
            ok(darkest > brightest + 0.12f, "bright side is always brighter than dark side " + b);
            ok(value(ChessTint.pixel(stone, ChessTint.BODY, true, target)) > 0.8f && value(ChessTint.pixel(stone, ChessTint.BODY, false, target)) < 0.35f, "stone becomes bright and dark");
            ok((ChessTint.pixel(0x80C0202A, ChessTint.ACCENT, true, target) >>> 24) == 0x80, "transparency is kept");
        }
        for (int b = 0; b < ChessTint.BOARDS; b++) { int[] t = ChessTint.tones(b); ok(ChessTint.light(t[0]) - ChessTint.light(t[1]) >= 0.3f, "taken pieces: bright and dark rows differ clearly on " + ChessTint.EN[b] + " " + (ChessTint.light(t[0]) - ChessTint.light(t[1])));
            ok(ChessTint.hsv(t[1])[1] < 0.08f || hueGap(ChessTint.hsv(t[1])[0], ChessTint.hsv(ChessTint.DARK[b])[0]) < 4, "the dark tone keeps the colour of the board " + b); }
        // Update 78: the controls of the chess pages wear the colour of the board and stay readable on all fourteen
        ok(ChessTint.CONTROL.length == ChessTint.BOARDS, "a control colour for every board");
        for (int b = 0; b < ChessTint.BOARDS; b++) { int c = ChessTint.CONTROL[b]; String on = " on " + ChessTint.EN[b] + " "; boolean plain = b == 8 || b == 13;
            ok((c >>> 24) == 255 && contrast(c, 0xFF484179) >= 3, "seen on a card of the page" + on + contrast(c, 0xFF484179)); ok(contrast(c, 0xFF1D1546) >= 4.5, "dark words on it can be read" + on + contrast(c, 0xFF1D1546));
            ok(contrast(c, 0xFFF8F7FC) >= 1.7, "the white thumb is seen on it" + on + contrast(c, 0xFFF8F7FC)); ok(ChessTint.hsv(c)[1] >= 0.35f, "never grey, or a switch looks switched off" + on);
            ok(plain ? c == 0xFFB39DFF : hueGap(ChessTint.hsv(c)[0], ChessTint.hsv(ChessTint.DARK[b])[0]) < 12, plain ? "a board without a colour keeps the violet" : "the colour of the board" + on); }
        int[] px = {0x00000000, cloth, stone, outline}, mk = {0xFFFFFFFF, 0xFFFFFFFF, 0xFF808080, 0xFF000000};
        ChessTint.apply(px, mk, true, ChessTint.DARK[7]);
        ok(px[0] == 0 && px[3] == outline && px[1] != cloth && px[2] != stone, "a whole picture: empty and outline untouched, the rest coloured");
        System.out.println("PASS chess tint " + n + " checks");
    }
}
