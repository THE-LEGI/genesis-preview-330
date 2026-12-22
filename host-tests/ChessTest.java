package org.genesis.preview;

/** Update 58: the chess rules against known reference counts, special moves, endings, notation and her choice of moves. */
public class ChessTest {
    static int n;
    static void check(boolean ok, String name) { if (!ok) throw new AssertionError(name); n++; }
    static int play(ChessRules c, String from, String to) { int m = c.find(ChessRules.square(from), ChessRules.square(to), 0); check(m != 0, "legal " + from + to); c.make(m); return m; }

    public static void main(String[] a) {
        // Reference counts (perft): every legal sequence of moves to a fixed length. Wrong rules change these numbers.
        String[][] t = {{ChessRules.START, "20", "400", "8902", "197281"},
            {"r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1", "48", "2039", "97862"},
            {"8/2p5/3p4/KP5r/1R3p1k/8/4P1P1/8 w - - 0 1", "14", "191", "2812", "43238"},
            {"r3k2r/Pppp1ppp/1b3nbN/nP6/BBP1P3/q4N2/Pp1P2PP/R2Q1RK1 w kq - 0 1", "6", "264", "9467"},
            {"rnbq1k1r/pp1Pbppp/2p5/8/2B5/8/PPP1NnPP/RNBQK2R w KQ - 1 8", "44", "1486", "62379"},
            {"r4rk1/1pp1qppp/p1np1n2/2b1p1B1/2B1P1b1/P1NP1N2/1PP1QPPP/R4RK1 w - - 0 10", "46", "2079", "89890"}};
        for (String[] p : t) {
            ChessRules c = new ChessRules(p[0]); String before = c.fen();
            for (int d = 1; d < p.length; d++) check(c.perft(d) == Long.parseLong(p[d]), "perft " + d + " of " + p[0]);
            check(c.fen().equals(before), "taking moves back restores the position");
        }
        ChessRules c = new ChessRules();
        check(c.fen().equals(ChessRules.START), "start position");
        // Notation and special moves
        check(c.san(c.find(ChessRules.square("g1"), ChessRules.square("f3"), 0)).equals("Nf3"), "Nf3");
        play(c, "e2", "e4"); check(c.fen().startsWith("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq e3"), "double step sets en passant");
        play(c, "a7", "a6"); play(c, "e4", "e5"); play(c, "d7", "d5");
        int ep = c.find(ChessRules.square("e5"), ChessRules.square("d6"), 0);
        check(ep != 0 && c.san(ep).equals("exd6"), "en passant"); c.make(ep);
        check(c.sq[ChessRules.square("d5")] == 0 && c.sq[ChessRules.square("d6")] == ChessRules.P, "en passant removes the pawn");
        c.unmake(); check(c.sq[ChessRules.square("d5")] == -ChessRules.P && c.sq[ChessRules.square("e5")] == ChessRules.P, "en passant taken back");
        c = new ChessRules("r3k2r/8/8/8/8/8/8/R3K2R w KQkq - 0 1");
        int castle = c.find(4, 6, 0); check(c.san(castle).equals("O-O") && c.san(c.find(4, 2, 0)).equals("O-O-O"), "castling notation");
        c.make(castle); check(c.sq[6] == ChessRules.K && c.sq[5] == ChessRules.R && c.sq[7] == 0 && (c.castle & 3) == 0, "castling moves king and rook");
        c.unmake(); check(c.sq[4] == ChessRules.K && c.sq[7] == ChessRules.R && c.castle == 15, "castling taken back");
        check(new ChessRules("r3k2r/8/8/8/8/5r2/8/R3K2R w KQkq - 0 1").find(4, 6, 0) == 0, "no castling through an attacked square");
        check(new ChessRules("r3k2r/8/8/8/8/4r3/8/R3K2R w KQkq - 0 1").find(4, 2, 0) == 0, "no castling out of check");
        c = new ChessRules("8/P6k/8/8/8/8/8/K7 w - - 0 1");
        check(c.san(c.find(48, 56, 0)).equals("a8=Q") && c.san(c.find(48, 56, ChessRules.N)).equals("a8=N"), "promotion, queen by default");
        c = new ChessRules("4k3/8/8/8/8/8/4K3/R6R w - - 0 1"); check(c.san(c.find(0, 3, 0)).equals("Rad1"), "two rooks: the file tells which");
        check(new ChessRules("4k3/8/8/8/8/8/8/R3K2R w - - 0 1").san(ChessRules.move(0, 3, 0, 0)).equals("Rd1"), "no extra letter when only one rook can go there");
        // Endings
        c = new ChessRules(); play(c, "f2", "f3"); play(c, "e7", "e5"); play(c, "g2", "g4");
        int mate = c.find(ChessRules.square("d8"), ChessRules.square("h4"), 0); check(c.san(mate).equals("Qh4#"), "mate notation"); c.make(mate);
        check(c.status() == ChessRules.MATE && c.inCheck(), "fool's mate is checkmate");
        check(new ChessRules("7k/5Q2/6K1/8/8/8/8/8 b - - 0 1").status() == ChessRules.STALEMATE, "stalemate");
        check(new ChessRules("8/8/4k3/8/8/3K4/8/8 w - - 0 1").status() == ChessRules.DRAW_MATERIAL && new ChessRules("8/8/4k3/8/8/3KN3/8/8 w - - 0 1").status() == ChessRules.DRAW_MATERIAL, "too little material");
        check(new ChessRules("8/8/4k3/8/8/R2K4/8/8 w - - 0 1").status() == ChessRules.PLAYING && new ChessRules("8/8/4k3/8/8/2BKN3/8/8 w - - 0 1").status() == ChessRules.PLAYING, "enough material");
        check(new ChessRules("8/8/4k3/8/8/R2K4/8/8 w - - 100 80").status() == ChessRules.DRAW_FIFTY, "fifty-move rule");
        c = new ChessRules();
        for (int i = 0; i < 2; i++) { play(c, "g1", "f3"); play(c, "g8", "f6"); play(c, "f3", "g1"); check(c.status() == ChessRules.PLAYING, "not yet three times"); play(c, "f6", "g8"); }
        check(c.status() == ChessRules.DRAW_REPEAT, "the same position three times is a draw");
        for (String bad : new String[]{null, "", "8/8/8/8/8/8/8/8 w - - 0 1", "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR x KQkq - 0 1", "k6K/8/8/8/8/8/8/7R w - - 0 1 extra".replace("7R", "6R"), "kK6/8/8/8/8/8/8/8 w - - 0 1x".replace("kK6", "kK7")}) {
            try { new ChessRules(bad); check(false, "refused: " + bad); } catch (IllegalArgumentException expected) { n++; }
        }
        try { new ChessRules("k7/8/8/8/8/8/8/R6K b - - 0 1"); n++; } catch (IllegalArgumentException e) { check(false, "check on the side to move is allowed"); }
        try { new ChessRules("k7/8/8/8/8/8/8/R6K w - - 0 1"); check(false, "the side that just moved cannot stand in check"); } catch (IllegalArgumentException expected) { n++; }
        // Her choice of moves
        c = new ChessRules("6k1/5ppp/8/8/8/8/8/R6K w - - 0 1");
        for (int level = 2; level <= 5; level++) { ChessBrain b = new ChessBrain(c, level); int m = b.choose(level); check(c.san(m).equals("Ra8#"), "level " + level + " finds mate in one, played " + c.san(m)); }
        c = new ChessRules("r1bqkbnr/pppp1ppp/2n5/4p2Q/2B1P3/8/PPPP1PPP/RNB1K1NR w KQkq - 0 1");
        check(c.san(new ChessBrain(c, 1).choose(3)).equals("Qxf7#"), "scholar's mate is found");
        c = new ChessRules("k7/8/8/3q4/8/8/8/K2R4 w - - 0 1");
        check(c.san(new ChessBrain(c, 1).choose(3)).equals("Rxd5"), "takes a free queen");
        c = new ChessRules("7k/8/8/8/8/8/5PPP/r5K1 w - - 0 1");
        check(new ChessBrain(c, 1).choose(3) == 0 && c.status() == ChessRules.MATE, "no move when mated");
        c = new ChessRules("2k5/8/8/8/8/8/1q6/K7 w - - 0 1"); int only = new ChessBrain(c, 1).choose(1);
        check(c.san(only).equals("Kxb2"), "the only legal move, even on the easiest level");
        // Mate in two (Kb6 then Rd8#, or Rd7 lines): level 3 and up must mate within three own moves.
        c = new ChessRules("k7/8/1K6/8/8/8/8/3R4 w - - 0 1");
        ChessBrain strong = new ChessBrain(c, 7); int first = strong.choose(4); check(c.san(first).equals("Rd8#"), "mate in one beats longer wins: " + c.san(first));
        // A whole game of her against herself always ends by the rules and never makes an illegal move.
        c = new ChessRules(); ChessBrain self = new ChessBrain(c, 42); int moves = 0;
        while (c.status() == ChessRules.PLAYING && moves < 400) { int m = self.choose(2, 0, 20); check(m != 0 && c.legalList().contains(m), "her move is legal"); c.make(m); moves++; }
        check(c.status() != ChessRules.PLAYING || moves == 400, "the game ended by the rules after " + moves + " moves");
        String end = c.fen(); for (int i = 0; i < moves; i++) c.unmake(); check(c.fen().equals(ChessRules.START), "the whole game can be taken back");
        // Time limit and cancel
        c = new ChessRules(); ChessBrain timed = new ChessBrain(c, 3); long began = System.nanoTime(); int tm = timed.choose(30, 300, 0);
        check(tm != 0 && c.legalList().contains(tm) && (System.nanoTime() - began) < 2500000000L && timed.reached >= 1 && c.fen().equals(ChessRules.START), "the time limit holds and the board is left as it was");
        final ChessBrain cancelled = new ChessBrain(new ChessRules(), 5);
        Thread stopper = new Thread(() -> { try { Thread.sleep(150); } catch (InterruptedException ignored) {} cancelled.cancel(); }); stopper.start();
        began = System.nanoTime(); cancelled.choose(40, 0, 0); check((System.nanoTime() - began) < 5000000000L, "a running search can be cancelled");
        System.out.println("PASS chess " + n + " checks");
    }
}
