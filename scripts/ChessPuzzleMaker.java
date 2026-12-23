package org.genesis.preview;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Update 60: makes the chess puzzles that ship with the app. It lets two weak players (her own engine with
 * mistakes switched on) play many games and keeps positions with exactly one solution:
 *   1 = mate in one, 2 = mate in two, T = one move that clearly wins material.
 * Every puzzle is checked by the rules engine before it is written. Run on a computer, not on the phone:
 *   java org.genesis.preview.ChessPuzzleMaker <seed> <mate1> <mate2> <tactics>   (prints one puzzle per line, as they are found)
 */
public final class ChessPuzzleMaker {
    static String uci(int m) { int p = ChessRules.promo(m); return ChessRules.name(ChessRules.from(m)) + ChessRules.name(ChessRules.to(m)) + (p == 0 ? "" : String.valueOf(" pnbrq".charAt(p))); }

    static boolean matesNow(ChessRules b, int m) { b.make(m); boolean mate = b.status() == ChessRules.MATE; b.unmake(); return mate; }
    static int mateInOne(ChessRules b, int[] count) { int[] m = new int[256]; int n = b.legal(m), found = 0; count[0] = 0; for (int i = 0; i < n; i++) if (matesNow(b, m[i])) { count[0]++; found = m[i]; } return found; }

    /** True when after this move every answer allows a mate in one (and there is at least one answer). */
    static boolean forcesMate(ChessRules b, int move) {
        b.make(move); int[] r = new int[256]; int n = b.legal(r); boolean all = n > 0; int[] c = new int[1];
        for (int i = 0; i < n && all; i++) { b.make(r[i]); if (mateInOne(b, c) == 0) all = false; b.unmake(); }
        b.unmake(); return all;
    }

    public static void main(String[] args) {
        long seed = Long.parseLong(args[0]); int want1 = Integer.parseInt(args[1]), want2 = Integer.parseInt(args[2]), wantT = Integer.parseInt(args[3]);
        Random random = new Random(seed); Set<String> seen = new HashSet<>(); List<String> one = new ArrayList<>(), two = new ArrayList<>(), tac = new ArrayList<>();
        int[] c = new int[1];
        while (one.size() < want1 || two.size() < want2 || tac.size() < wantT) {
            ChessRules b = new ChessRules(); int lastTo = -1; boolean lastCapture = false;
            for (int ply = 0; ply < 140 && b.status() == ChessRules.PLAYING; ply++) {
                if (ply >= 12) {
                    String key = b.fen().split(" ")[0] + b.side;
                    if (seen.add(key)) {
                        int m1 = mateInOne(b, c);
                        if (m1 != 0) { if (c[0] == 1 && one.size() < want1) { one.add(b.fen() + "|1|" + uci(m1)); System.out.println(one.get(one.size() - 1)); System.out.flush(); } }
                        else {
                            int[] m = new int[256]; int n = b.legal(m), forced = 0, how = 0;
                            if (two.size() < want2) for (int i = 0; i < n && how < 2; i++) if (forcesMate(b, m[i])) { how++; forced = m[i]; }
                            if (how == 1) { two.add(b.fen() + "|2|" + uci(forced)); System.out.println(two.get(two.size() - 1)); System.out.flush(); }
                            else if (how == 0 && tac.size() < wantT && !b.inCheck() && !lastCapture) {
                                // one move that is clearly better than every other and wins material
                                ChessBrain brain = new ChessBrain(b, 1); int stand = brain.value(); int quick = brain.choose(2, 0, 0); if (quick == 0 || brain.lastScore < stand + 200) { /* nothing to win at a glance */ } else {
                                int best = brain.choose(4, 0, 0), bestScore = brain.lastScore;
                                if (best != 0 && !ChessBrain.mate(bestScore) && bestScore >= stand + 250 && bestScore > -150 && bestScore < 1200) {
                                    int second = -1000000; for (int i = 0; i < n; i++) if (m[i] != best) second = Math.max(second, brain.scoreOf(m[i], 4));
                                    if (n > 1 && bestScore - second >= 250 && brain.scoreOf(best, 5) >= stand + 200) { tac.add(b.fen() + "|T|" + uci(best)); System.out.println(tac.get(tac.size() - 1)); System.out.flush(); }
                                } }
                            }
                        }
                    }
                }
                int move = ply < 8 ? ChessBook.move(b, random) : 0;
                if (move == 0) move = new ChessBrain(b, random.nextLong()).choose(1 + random.nextInt(2), 0, 60 + random.nextInt(140));
                if (move == 0) break;
                lastCapture = b.sq[ChessRules.to(move)] != 0; lastTo = ChessRules.to(move); b.make(move);
            }
            System.err.println(one.size() + " " + two.size() + " " + tac.size());
        }
    }
}
