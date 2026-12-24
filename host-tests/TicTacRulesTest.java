package org.genesis.preview;

import java.util.Random;

/** Update 70: Tic Tac Toe rules and opponent. */
public final class TicTacRulesTest {
    static int n;
    static void ok(boolean c, String name) { if (!c) throw new AssertionError(name); n++; }
    static int game(int size, int levelX, int levelO, long seed) {
        TicTacRules t = new TicTacRules(size); Random r = new Random(seed);
        while (!t.over()) { int m = t.choose(t.side == 1 ? levelX : levelO, r); ok(m >= 0 && t.cells[m] == 0, "a chosen square is free"); ok(t.play(m), "the move is taken"); }
        return t.winner();
    }
    public static void main(String[] args) {
        TicTacRules t = new TicTacRules(3);
        ok(t.lines.length == 8 && new TicTacRules(4).lines.length == 10 && new TicTacRules(5).lines.length == 28, "3x3 has 8 rows, 4x4 has 10 rows of four, 5x5 has 28");
        ok(t.play(0) && !t.play(0) && t.play(3) && t.play(1) && t.play(4) && t.winner() == 0 && t.winning(1) == 2 && t.winning(-1) == 5, "squares are taken once; a row of two is seen");
        ok(t.play(2) && t.winner() == 1 && t.over() && !t.play(8) && t.row().length == 3, "three in a row win and end the round");
        TicTacRules d = new TicTacRules(3); for (int m : new int[]{0, 1, 2, 4, 3, 5, 7, 6, 8}) ok(d.play(m), "legal");
        ok(d.full() && d.winner() == 0 && d.over(), "a full board without a row is a draw");
        for (long seed = 0; seed < 12; seed++) ok(game(3, TicTacRules.HARD, TicTacRules.HARD, seed) == 0, "two strong players always draw on 3x3");
        int lost = 0, won = 0;
        for (long seed = 0; seed < 120; seed++) { if (game(3, TicTacRules.EASY, TicTacRules.HARD, seed) == 1) lost++; if (game(3, TicTacRules.HARD, TicTacRules.EASY, seed) == -1) lost++; if (game(3, TicTacRules.HARD, TicTacRules.EASY, seed) == 1) won++; }
        ok(lost == 0, "the strong level never loses on 3x3"); ok(won > 60, "the strong level beats the easy one most of the time");
        int easyWins = 0; for (long seed = 0; seed < 200; seed++) { TicTacRules g = new TicTacRules(3); Random r = new Random(seed); while (!g.over()) g.play(g.side == 1 ? g.choose(TicTacRules.MEDIUM, r) : g.choose(TicTacRules.EASY, r)); if (g.winner() == -1) easyWins++; }
        ok(easyWins > 0 && easyWins < 100, "the easy level can win sometimes, but the medium one is better");
        long start = System.nanoTime(); for (int size = 4; size <= 5; size++) for (long seed = 0; seed < 3; seed++) { int w = game(size, TicTacRules.HARD, TicTacRules.MEDIUM, seed); ok(w >= -1 && w <= 1, "larger boards finish"); }
        ok((System.nanoTime() - start) / 1_000_000 < 60_000, "the strong level answers in reasonable time on larger boards");
        TicTacRules four = new TicTacRules(5); for (int m : new int[]{0, 5, 1, 6, 2, 7}) four.play(m); ok(four.winner() == 0 && four.choose(TicTacRules.HARD, new Random(1)) == 3, "on 5x5 three are not enough; the strong level completes four");
        System.out.println("PASS tic tac toe rules " + n + " checks");
    }
}
