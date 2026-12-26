package org.genesis.preview;

/** Update 62: every picture on the rules page is a correct position and shows what its text says. */
public final class ChessGuideTest {
    static int n;
    static void ok(boolean c, String name) { if (!c) throw new AssertionError(name); n++; }
    static String[] page(String title) { for (String[] p : ChessGuide.PAGES) if (p[1].equals(title)) return p; throw new AssertionError("no page " + title); }
    static ChessRules at(String title) { ChessRules b = new ChessRules(); b.set(page(title)[5]); return b; }
    static int dots(String title) { String[] p = page(title); return ChessGuide.dots(p[5], p[6]).length; }

    public static void main(String[] args) {
        ok(ChessGuide.PAGES.length >= 20, "at least twenty pages");
        int pictures = 0;
        for (String[] p : ChessGuide.PAGES) {
            ok(p.length == 8 && !p[1].isEmpty() && !p[2].isEmpty() && p[3].length() > 60 && p[4].length() > 60, "complete in both languages: " + p[1]);
            if (p[5].isEmpty()) { ok(p[6].isEmpty() && p[7].isEmpty(), "no marks without a picture: " + p[1]); continue; }
            pictures++; ChessRules b = new ChessRules(); b.set(p[5]);
            ok(b.fen().split(" ")[0].equals(p[5].split(" ")[0]), "position reads back: " + p[1]);
            ok(b.king(1) >= 0 && b.king(-1) >= 0, "both kings are there: " + p[1]);
            b.side = -b.side; boolean wrong = b.inCheck(); b.side = -b.side; ok(!wrong, "the side that just moved is not in check: " + p[1]);
            for (int m : ChessGuide.arrows(p[7])) ok((m & 63) != ((m >> 6) & 63) && (m >> 12) == 0, "arrow has two squares: " + p[1]);
        }
        ok(pictures >= 14, "at least fourteen pictures " + pictures);
        ok(ChessGuide.square("a1") == 0 && ChessGuide.square("h8") == 63 && ChessGuide.square("e4") == 28, "square names");
        ok(dots("King") == 8 && dots("Queen") == 27 && dots("Rook") == 14 && dots("Bishop") == 13 && dots("Knight") == 8, "each piece shows all its squares");
        ok(dots("Pawn") == 5, "pawn: one or two forward, and forward or capture left or right " + dots("Pawn"));
        ok(at("Check").inCheck() && at("Check").status() == ChessRules.PLAYING, "the check picture is a check with a way out");
        ok(at("Checkmate").status() == ChessRules.MATE, "the checkmate picture is checkmate");
        ok(at("Stalemate").status() == ChessRules.STALEMATE && !at("Stalemate").inCheck(), "the stalemate picture is stalemate");
        ok(at("Draws").status() == ChessRules.DRAW_MATERIAL, "the draw picture has too little material");
        ChessRules c = at("Castling"); ok(c.find(ChessGuide.square("e1"), ChessGuide.square("g1"), 0) != 0 && c.find(ChessGuide.square("e1"), ChessGuide.square("c1"), 0) != 0, "both castlings are legal in the picture");
        ChessRules e = at("En passant"); int ep = e.find(ChessGuide.square("e5"), ChessGuide.square("d6"), 0); ok(ep != 0 && (ChessRules.flags(ep) & ChessRules.F_EP) != 0, "en passant is legal in the picture");
        ChessRules p = at("Promotion"); ok(p.find(ChessGuide.square("e7"), ChessGuide.square("e8"), ChessRules.Q) != 0 && p.find(ChessGuide.square("e7"), ChessGuide.square("e8"), ChessRules.N) != 0, "promotion is legal in the picture");
        ChessRules x = at("Capturing"); int cap = x.find(ChessGuide.square("e2"), ChessGuide.square("c4"), 0); ok(cap != 0 && x.sq[ChessGuide.square("c4")] < 0, "the capture in the picture is legal");
        // Update 78: the search in the rules and the achievements
        ok(java.util.Arrays.equals(ChessGuide.find("Weiß zieht", "WEISS"), new int[]{0, 4}) && java.util.Arrays.equals(ChessGuide.find("Der Läufer", "laufer"), new int[]{4, 10}) && java.util.Arrays.equals(ChessGuide.find("Laufer", "läufer"), new int[]{0, 6}), "capitals, accents and ß do not matter, and the place fits the text");
        ok(ChessGuide.find("King", "queen") == null && ChessGuide.find("King and queen", "queen rook") == null && ChessGuide.find("", "a") == null, "a missing word means not found");
        ok(ChessGuide.find("King", "").length == 0 && ChessGuide.find("King", "   ").length == 0 && ChessGuide.find("", "").length == 0, "an empty question finds everything and marks nothing");
        ok(java.util.Arrays.equals(ChessGuide.find("En passant", "pass  en"), new int[]{3, 7, 0, 2}) && java.util.Arrays.equals(ChessGuide.find("check, checkmate", "check"), new int[]{0, 5, 7, 12}), "words in any order, and every place of a word");
        ok(java.util.Arrays.equals(ChessGuide.find("En passant. An enemy pawn", " en   passant "), new int[]{0, 10}) && java.util.Arrays.equals(ChessGuide.find("mate, check", "check mate"), new int[]{6, 11, 0, 4}), "words that stand together are one place");
        ok(ChessGuide.find("a a a a a a a a a a a a a a a a a a a a", "a").length == 40 && ChessGuide.find("ßßß", "ss").length == 6, "many places");
        for (String[] page : ChessGuide.PAGES) for (int k = 1; k < 3; k++) { int found = 0; for (String[] q : ChessGuide.PAGES) if (ChessGuide.find(q[k] + "\n" + q[k + 2], page[k]) != null) found++; int[] own = ChessGuide.find(page[k] + "\n" + page[k + 2], page[k]);
            ok(own != null && own.length >= 2 && own[0] == 0 && found < ChessGuide.PAGES.length, "a page is found by its title: " + page[k]);
            for (int i = 0; i < own.length; i += 2) ok(own[i] < own[i + 1] && own[i + 1] <= page[k].length() + 1 + page[k + 2].length(), "places are inside the text: " + page[k]); }
        // Update 63: replay speeds and the cut of a profile picture
        ok(ChessReplay.SPEEDS.length == 6 && ChessReplay.SPEEDS[0] == 0.25f && ChessReplay.SPEEDS[5] == 3f && ChessReplay.SPEEDS[ChessReplay.NORMAL] == 1f, "six speeds from 0.25 to 3, normal is 1");
        ok(ChessReplay.delay(ChessReplay.NORMAL) == 1000 && ChessReplay.delay(0) == 4000 && ChessReplay.delay(5) == 333 && ChessReplay.delay(99) == 333 && ChessReplay.delay(-1) == 4000, "one move a second at 1x");
        ok("0.25×".equals(ChessReplay.label(0)) && "1×".equals(ChessReplay.label(3)) && "3×".equals(ChessReplay.label(5)), "speed names");
        { int at = 0; for (int i = 0; i < 6; i++) at = ChessReplay.next(at); ok(at == 0 && ChessReplay.next(5) == 0, "the speed button goes round"); }
        ok(java.util.Arrays.equals(ChessReplay.square(400, 300), new int[]{50, 0, 300}) && java.util.Arrays.equals(ChessReplay.square(300, 400), new int[]{0, 50, 300}) && java.util.Arrays.equals(ChessReplay.square(256, 256), new int[]{0, 0, 256}), "the middle square of a picture");
        ok(ChessReplay.sample(4000, 3000, 256) == 8 && ChessReplay.sample(256, 256, 256) == 1 && ChessReplay.sample(100, 100, 256) == 1 && ChessReplay.sample(600, 5000, 256) == 2, "big pictures are read smaller, never below the wanted size");
        ok(ChessReplay.cover(400, 300, 264f) == 264f / 300 && ChessReplay.cover(300, 400, 264f) == 264f / 300, "the picture always fills the round window");
        ok(ChessReplay.hold(50f, 400f, 264f) == 0f && ChessReplay.hold(-500f, 400f, 264f) == -136f && ChessReplay.hold(-60f, 400f, 264f) == -60f && ChessReplay.hold(10f, 264f, 264f) == 0f, "the picture cannot be moved out of the window");
        System.out.println("PASS chess guide " + n + " checks");
    }
}
