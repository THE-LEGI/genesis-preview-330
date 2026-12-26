package org.genesis.preview;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

/** Update 59: the openings she knows, and her look back at a game. */
public final class ChessBookTest {
    static int n;
    static void ok(boolean c, String name) { if (!c) throw new AssertionError(name); n++; }
    static int sq(String s) { return (s.charAt(0) - 'a') + (s.charAt(1) - '1') * 8; }
    static int[] game(String uci) { ChessRules b = new ChessRules(); String[] parts = uci.split(" "); int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) { out[i] = b.find(sq(parts[i].substring(0, 2)), sq(parts[i].substring(2, 4)), 0); if (out[i] == 0) throw new AssertionError("illegal " + parts[i]); b.make(out[i]); } return out; }

    public static void main(String[] args) {
        Lang.set(Lang.ENGLISH, "en");
        // every line can really be played, move by move
        Set<String> names = new HashSet<>();
        for (String line : ChessBook.LINES) {
            String[] part = line.split("\\|"); ok(part.length == 3 && !part[1].isEmpty() && !part[2].isEmpty(), "three parts: " + line);
            ChessRules b = new ChessRules();
            for (String mv : part[0].split(" ")) { int m = b.find(sq(mv.substring(0, 2)), sq(mv.substring(2, 4)), 0); ok(m != 0, "legal " + mv + " in " + part[1]); b.make(m); }
            names.add(part[1]);
        }
        ok(ChessBook.LINES.length >= 60 && names.size() >= 50, "at least fifty named openings");
        // her first moves differ from game to game
        Set<Integer> firsts = new HashSet<>(); Random dice = new Random(58); for (int i = 0; i < 300; i++) firsts.add(ChessBook.move(new ChessRules(), dice));
        ok(firsts.size() >= 4 && !firsts.contains(0), "several first moves");
        Set<String> replies = new HashSet<>(); for (int i = 0; i < 300; i++) { ChessRules b = new ChessRules(); b.make(game("e2e4")[0]); int m = ChessBook.move(b, dice); ok(m != 0 && b.legalList().contains(m), "legal answer"); replies.add(ChessBook.uci(m)); }
        ok(replies.size() >= 5, "several answers to 1.e4: " + replies);
        // names
        ChessRules b = new ChessRules(); ok(ChessBook.name(b).isEmpty(), "no name before the first move");
        for (int m : game("e2e4 c7c5")) b.make(m); ok(ChessBook.name(b).equals("Sicilian Defence"), "Sicilian");
        b = new ChessRules(); for (int m : game("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 c1e3")) b.make(m); ok(ChessBook.name(b).equals("Sicilian, Najdorf"), "the name stays after the line ends"); ok(ChessBook.move(b, new Random(1)) == 0, "out of book: she thinks herself");
        b = new ChessRules(); for (int m : game("a2a3")) b.make(m); ok(ChessBook.name(b).isEmpty() && ChessBook.move(b, new Random(1)) == 0, "unknown start");
        b = new ChessRules(); b.set("4k3/8/8/8/8/8/8/4K2R w K - 0 1"); ok(ChessBook.move(b, new Random(1)) == 0 && ChessBook.name(b).isEmpty(), "no book in a set-up position");
        b = new ChessRules(); for (int m : game("e2e4 e7e5 g1f3 b8c6 f1b5")) b.make(m); ok(ChessBook.name(b).equals("Ruy Lopez"), "Ruy Lopez");

        // the look back: the fastest mate (2.Qh5?? is not it; this is the fool's mate: 1.f3 e5 2.g4 Qh4#)
        ChessReview r = ChessReview.run(game("f2f3 e7e5 g2g4 d8h4"), 3, 0, null, null);
        ok(r != null && r.moves.size() == 4, "four moves judged");
        ok(r.moves.get(3).label == ChessReview.BEST && r.moves.get(3).san.equals("Qh4#"), "the mating move is the best move");
        ok(r.moves.get(2).label == ChessReview.BLUNDER && r.moves.get(2).why.contains("checkmate"), "the move that allows mate is a blunder, and she says why: " + r.moves.get(2).why);
        ok(r.blackAccuracy > r.whiteAccuracy && r.blackAccuracy >= 90, "the winner played more exactly: " + r.whiteAccuracy + " / " + r.blackAccuracy);
        // a queen given away for nothing
        r = ChessReview.run(game("e2e4 e7e5 d1h5 b8c6 h5f7"), 3, 0, null, null);
        ChessReview.Move gift = r.moves.get(4); ok(gift.label == ChessReview.BLUNDER && gift.loss >= 500 && gift.why.length() > 20 && !gift.bestSan.equals(gift.san), "giving the queen away: " + gift.why);
        ok(r.moves.get(0).label <= ChessReview.GOOD && r.moves.get(0).why.isEmpty(), "a normal first move is fine and needs no words");
        Lang.set(Lang.GERMAN, "de"); ChessRules de = new ChessRules(); for (int m : game("e2e4 c7c5")) de.make(m); ok(ChessBook.name(de).equals("Sizilianische Verteidigung"), "German name");
        ok(ChessReview.run(game("e2e4 e7e5 d1h5 b8c6 h5f7"), 3, 0, null, null).moves.get(4).why.contains("war besser"), "German words");
        ok(ChessReview.taken(-ChessRules.P).equals("den Bauern") && ChessReview.taken(ChessRules.Q).equals("die Dame") && ChessReview.taken(ChessRules.R).equals("den Turm") && ChessReview.taken(ChessRules.N).equals("den Springer"), "a captured piece in German: " + ChessReview.taken(ChessRules.P));
        ChessReview.Move better = ChessReview.run(game("e2e4 d7d5 a2a3 a7a6"), 3, 0, null, null).moves.get(2); ok(!better.bestSan.equals("exd5") || better.why.contains("schlägt den Bauern auf d5"), "a pawn that could be taken: " + better.why);
        Lang.set(Lang.ENGLISH, "en"); ok(ChessReview.taken(ChessRules.P).equals("the pawn"), "and in English");
        // numbers
        ok(Math.abs(ChessReview.chance(0) - 50) < 0.01 && ChessReview.chance(300) > 70 && ChessReview.chance(-300) < 30, "chance curve");
        ok(ChessReview.accuracy(0) > 99.9 && ChessReview.accuracy(50) < 15, "accuracy curve");
        ok(ChessReview.label(0, false) == ChessReview.BEST && ChessReview.label(8, false) == ChessReview.INACCURACY && ChessReview.label(15, false) == ChessReview.MISTAKE && ChessReview.label(30, false) == ChessReview.BLUNDER && ChessReview.label(30, true) == ChessReview.BEST, "labels");
        // cancelling ends it
        ChessReview stop = new ChessReview(); stop.cancel(); ok(ChessReview.run(game("e2e4 e7e5"), 3, 0, null, stop) == null, "cancelled gives nothing");
        // Update 64: the full table of openings
        ChessRules ruy = new ChessRules(); for (int m : game("e2e4 e7e5 g1f3 b8c6 f1b5")) ruy.make(m);
        ok(!ChessBook.loaded() && ChessBook.title(ruy, false).equals(ChessBook.name(ruy, false)), "without the table she still names what she always knew");
        int positions; try (java.io.InputStream in = new java.io.FileInputStream("app/src/main/assets/chess/openings.txt")) { positions = ChessBook.load(in); } catch (java.io.IOException e) { throw new AssertionError("openings table: " + e); }
        ok(ChessBook.loaded() && positions >= 3000, "the table names at least 3,000 positions: " + positions);
        ok(ChessBook.title(ruy, false).equals("Ruy Lopez") && ChessBook.found(ruy)[0].equals("C60") && ChessBook.title(ruy, true).equals("Spanische Partie"), "the Ruy Lopez has its name and code, and a German name");
        ChessRules other = new ChessRules(); for (int m : game("g1f3 b8c6 e2e4 e7e5 f1b5")) other.make(m);
        ok(ChessBook.title(other, false).equals("Ruy Lopez"), "an opening is also named when it was reached by another order of moves");
        ChessRules naj = new ChessRules(); for (int m : game("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6")) naj.make(m);
        ok(ChessBook.title(naj, false).equals("Sicilian Defense: Najdorf Variation") && ChessBook.title(naj, true).equals("Sizilianische Verteidigung: Najdorf Variation"), "a line keeps its own name: " + ChessBook.title(naj, false));
        for (int m : game("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 a2a4 h7h5")) { } ChessRules far = new ChessRules(); for (int m : game("e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6 h2h3 h7h5 a2a3 h5h4")) far.make(m);
        ok(ChessBook.title(far, false).startsWith("Sicilian Defense: Najdorf Variation"), "after the known moves the last name stays: " + ChessBook.title(far, false));
        ok(ChessBook.title(new ChessRules(), false).isEmpty() && ChessBook.german("Unknown Thing: Line") .equals("Unknown Thing: Line"), "no name before the first move; unknown families stay as they are");
        ok(ChessBook.name(naj, false).equals("Sicilian, Najdorf"), "the short names for the achievements did not change");
        System.out.println("PASS chess book and review " + n + " checks");
    }
}
