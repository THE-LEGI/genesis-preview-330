package org.genesis.preview;

/** Update 78: in the dark windows every colour of the light pages can be read, and nothing else is changed. */
public final class InkTest {
    static int n;
    static void check(boolean ok, String what) { n++; if (!ok) throw new AssertionError(what); }
    static String hex(int c) { return String.format("%08X", c); }

    public static void main(String[] a) {
        final int card = 0xFF17161D, row = 0xFF24222D;
        check(Math.abs(Ink.contrast(0xFF000000, 0xFFFFFFFF) - 21f) < 0.01f && Ink.contrast(card, card) == 1f && Math.abs(Ink.contrast(0xFF777777, 0xFFFFFFFF) - 4.48f) < 0.02f, "contrast as the accessibility rules measure it");
        check(Ink.dark(card) && Ink.dark(row) && Ink.dark(0xFF3A3173) && !Ink.dark(0xFFECE9F2) && !Ink.dark(0xFFA991F7), "which grounds are dark");
        // the fault: words of the light page on the dark card
        check(Ink.contrast(card, 0xFF23212C) < 1.2f, "the old words could not be seen");
        for (int ground : new int[] {card, row}) for (int light : new int[] {0xFF23212C, 0xFF514E61, 0xFF6946B7, 0xFF623EAC, 0xDE000000, 0x8A000000, 0x61000000, 0xFF000000}) check(Ink.contrast(ground, Ink.on(ground, light)) >= 4.5f, hex(light) + " becomes readable: " + hex(Ink.on(ground, light)));
        check(Ink.on(card, 0xFF23212C) == Ink.WORDS && Ink.on(card, 0xFF514E61) == Ink.QUIET && Ink.on(card, 0xFF6946B7) == Ink.ACCENT && Ink.on(card, 0xFF623EAC) == Ink.PROBLEM && Ink.on(card, 0xDE000000) == Ink.WORDS && Ink.on(card, 0x8A000000) == Ink.QUIET, "each one gets its own twin");
        // what can be read stays, and so does everything on a light ground
        for (int fine : new int[] {0xFFF2F1F7, 0xFFB5B4C4, 0xFFA991F7, 0xFFD1B5FF, 0xFFFFA83D, 0xFFFF9BAC, 0x73FFFFFF, 0xFF8A8796}) check(Ink.on(card, fine) == fine, hex(fine) + " stays");
        for (int any : new int[] {0xFF23212C, 0xFFFFFFFF, 0x8A000000}) check(Ink.on(0xFFECE9F2, any) == any, "on a light ground nothing changes");
        java.util.Random dice = new java.util.Random(3); for (int i = 0; i < 20000; i++) {
            int colour = dice.nextInt() | 0xFF000000, good = Ink.on(card, colour); if (good == colour ? Ink.contrast(card, colour) < 3f : Ink.contrast(card, good) < 4.5f) throw new AssertionError(hex(colour) + " > " + hex(good)); if (Ink.on(card, good) != good) throw new AssertionError("changes every time: " + hex(colour));
        } n++;
        System.out.println("PASS ink " + n + " checks");
    }
}
