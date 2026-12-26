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
        ok(MusicRules.matches("bjork", "Jóga", "Björk", "Homogenic") && MusicRules.matches("BJÖRK joga", "Jóga", "Björk", "Homogenic") && MusicRules.matches("strasse", "Straße nach Süden", null, null) && MusicRules.matches("motorhead", "Ace of Spades", "Motörhead", null) && MusicRules.matches("trentemoller", "Moan", "Trentemøller", null), "a name is found without its marks");
        ok(MusicRules.asked("  night   QUEEN ").length == 2 && MusicRules.asked(" ").length == 0 && MusicRules.asked(null).length == 0 && MusicRules.finds(new String[0], null) && !MusicRules.finds(new String[]{"a"}, null), "the typed words are taken apart once");
        String[] names = {"Zoo", "Ärzte", "abba", "Énya", "Übermorgen", "Udo", "'39"}; java.util.Arrays.sort(names, (x, y) -> MusicRules.plain(x).compareTo(MusicRules.plain(y)));
        ok(java.util.Arrays.equals(names, new String[]{"'39", "abba", "Ärzte", "Énya", "Übermorgen", "Udo", "Zoo"}), "names with marks stand where people look for them");
        ok(MusicRules.sleepPlace(0) == 0 && MusicRules.sleepPlace(-5) == 0 && MusicRules.sleepPlace(1) == 1 && MusicRules.sleepPlace(600_000) == 1 && MusicRules.sleepPlace(600_001) == 2 && MusicRules.sleepPlace(31 * 60_000L) == 4 && MusicRules.sleepPlace(90 * 60_000L) == 6 && MusicRules.sleepPlace(999 * 60_000L) == 6, "the sleep timer finds its place");
        int[] art = new int[100]; java.util.Arrays.fill(art, 0xFFF4F4F4); for (int i = 0; i < 40; i++) art[i] = 0xFFC02020; for (int i = 40; i < 55; i++) art[i] = 0xFF20A0C0; int tone = MusicRules.tone(art);
        ok((tone >> 16 & 255) > 150 && (tone >> 8 & 255) < 80 && (tone & 255) < 80, "a cover gives its strongest colour, not a grey mix"); int[] grey = new int[50]; java.util.Arrays.fill(grey, 0xFF808080);
        ok(MusicRules.tone(grey) == 0xFF808080 && MusicRules.tone(new int[0]) == 0xFF000000 && MusicRules.tone(new int[]{0xFFFF0000, 0xFFFF0010, 0xFFFF1000}) >>> 16 == 0xFFFF, "grey stays grey, and red at the end of the circle stays red");
        ok(MusicRules.clock(0).equals("0:00") && MusicRules.clock(187000).equals("3:07") && MusicRules.clock(3765000).equals("1:02:45") && MusicRules.clock(-5).equals("0:00"), "times read well");
        ok(MusicRules.shown("<unknown>", "Unknown").equals("Unknown") && MusicRules.shown(" ", "x").equals("x") && MusicRules.shown(" Queen ", "x").equals("Queen"), "missing names get a word");
        int[] q = {0, 1, 2};
        ok(java.util.Arrays.equals(MusicRules.insert(q, 1, 9), new int[]{0, 9, 1, 2}) && java.util.Arrays.equals(MusicRules.insert(q, 99, 9), new int[]{0, 1, 2, 9}) && java.util.Arrays.equals(MusicRules.insert(new int[0], 0, 4), new int[]{4}), "a song is put at its place");
        ok(java.util.Arrays.equals(MusicRules.remove(new int[]{0, 9, 1, 2}, 1), q) && MusicRules.remove(q, 7) == q, "a song is taken out again");
        int[] grown = {0}; grown = MusicRules.insert(grown, 1, 5); grown = MusicRules.insert(grown, 2, 6); grown = MusicRules.insert(grown, 3, 7);
        ok(java.util.Arrays.equals(grown, new int[]{0, 5, 6, 7}), "songs put next play in the order they were added");
        int[] base = {4, 9, 0, 1, 2, 3, 5, 6, 7, 8};
        for (long seed = 0; seed < 20; seed++) { int[] r = MusicRules.reshuffle(base, 1, 4, true, seed); ok(r[0] == 4 && r[1] == 9, "the running song and the chosen next stay"); int sum = 0; for (int v : r) sum += v; ok(sum == 45 && r.length == 10, "no song is lost by shuffling"); }
        ok(java.util.Arrays.equals(MusicRules.reshuffle(new int[]{4, 9, 8, 0, 7, 1, 6, 2, 5, 3}, 1, 4, false, 0L), new int[]{4, 9, 5, 6, 7, 8, 0, 1, 2, 3}), "without shuffle the rest follows in list order after the running song");
        ok(MusicRules.waiting(3, 2, 4) == 1 && MusicRules.waiting(3, 2, 5) == 0 && MusicRules.waiting(3, 2, 9) == 0 && MusicRules.waiting(3, 2, 2) == 0 && MusicRules.waiting(3, 2, 3) == 2 && MusicRules.waiting(3, 0, 4) == 0, "the count of waiting songs follows the player");
        // Update 78: songs that cannot be played
        ok(MusicRules.pass(1, 3, MusicRules.REPEAT_OFF) == 2 && MusicRules.pass(2, 3, MusicRules.REPEAT_OFF) == -1 && MusicRules.pass(2, 3, MusicRules.REPEAT_ALL) == 0 && MusicRules.pass(1, 3, MusicRules.REPEAT_ONE) == 2 && MusicRules.pass(0, 0, MusicRules.REPEAT_ALL) == -1, "a broken song leads to the next one, and the list does not start over by itself");
        Lang.set(Lang.GERMAN, "de"); java.util.List<String> one = java.util.Collections.singletonList("Mein Lied"), three = java.util.Arrays.asList("a", "b", "c");
        ok(MusicRules.skipped(one).equals("„Mein Lied“ ließ sich nicht abspielen, ich habe es übersprungen.") && MusicRules.skipped(three).startsWith("3 Titel ließen sich nicht abspielen") && MusicRules.silent(three).contains("Speicherkarte") && !MusicRules.silent(one).contains("Speicherkarte"), "one message for skipped songs");
        String longOne = MusicRules.skipped(java.util.Collections.singletonList("x".repeat(38) + "🎵🎵 and more")); ok(longOne.contains("x…“") && longOne.length() < 100, "a long title is shortened, never inside a sign: " + longOne);
        Lang.set(Lang.ENGLISH, "en"); ok(MusicRules.skipped(one).equals("“Mein Lied” could not be played, so I skipped it.") && MusicRules.silent(three).startsWith("3 songs in a row"), "English too");
        System.out.println("PASS music rules " + n + " checks");
    }
}
