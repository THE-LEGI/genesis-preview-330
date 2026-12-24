package org.genesis.preview;

/** Update 68: the music player's small decisions. */
public final class MusicRulesTest {
    static int n;
    static void ok(boolean c, String name) { if (!c) throw new AssertionError(name); n++; }
    public static void main(String[] args) {
        int[] plain = MusicRules.order(5, false, 3, 1L);
        ok(plain.length == 5 && plain[0] == 0 && plain[4] == 4, "without shuffle the list keeps its order");
        for (long seed = 0; seed < 50; seed++) {
            int[] mixed = MusicRules.order(40, true, 17, seed); boolean[] seen = new boolean[40];
            for (int v : mixed) { ok(v >= 0 && v < 40 && !seen[v], "every song once"); seen[v] = true; }
            ok(mixed[0] == 17, "the chosen song plays first");
        }
        ok(MusicRules.order(0, true, 0, 1L).length == 0 && MusicRules.order(1, true, 0, 1L)[0] == 0, "empty and single lists work");
        boolean differs = false; int[] m = MusicRules.order(40, true, 0, 7L); for (int i = 0; i < 40; i++) if (m[i] != i) differs = true; ok(differs, "shuffle really mixes");
        ok(MusicRules.after(0, 3, MusicRules.REPEAT_OFF) == 1 && MusicRules.after(2, 3, MusicRules.REPEAT_OFF) == -1, "the list ends without repeat");
        ok(MusicRules.after(2, 3, MusicRules.REPEAT_ALL) == 0 && MusicRules.after(1, 3, MusicRules.REPEAT_ONE) == 1 && MusicRules.after(0, 0, MusicRules.REPEAT_ALL) == -1, "repeat all starts over, repeat one stays");
        ok(MusicRules.step(2, 1, 3) == 0 && MusicRules.step(0, -1, 3) == 2 && MusicRules.step(1, 1, 3) == 2 && MusicRules.step(0, 1, 0) == -1, "next and previous go round");
        ok(MusicRules.restarts(3001) && !MusicRules.restarts(3000) && !MusicRules.restarts(0), "previous restarts a song after three seconds");
        ok(MusicRules.nextRepeat(0) == 1 && MusicRules.nextRepeat(1) == 2 && MusicRules.nextRepeat(2) == 0, "the repeat key goes through its three states");
        ok(MusicRules.matches("", "a", "b", "c") && MusicRules.matches(null, "a", "b", "c") && MusicRules.matches("night QUEEN", "A Night at the Opera", "Queen", null), "search finds words in title, artist and album");
        ok(!MusicRules.matches("queen jazz", "Bohemian Rhapsody", "Queen", "A Night at the Opera"), "every word must fit");
        ok(MusicRules.clock(0).equals("0:00") && MusicRules.clock(187000).equals("3:07") && MusicRules.clock(3765000).equals("1:02:45") && MusicRules.clock(-5).equals("0:00"), "times read well");
        ok(MusicRules.shown("<unknown>", "Unknown").equals("Unknown") && MusicRules.shown(" ", "x").equals("x") && MusicRules.shown(" Queen ", "x").equals("Queen"), "missing names get a word");
        System.out.println("PASS music rules " + n + " checks");
    }
}
