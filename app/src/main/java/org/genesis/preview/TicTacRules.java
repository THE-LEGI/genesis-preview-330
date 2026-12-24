package org.genesis.preview;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Update 70: the rules and the opponent of Tic Tac Toe (noughts and crosses), an old game that belongs to nobody.
 * Boards of 3, 4 and 5 squares a side. On 3×3 three in a row win; on the larger boards four in a row.
 * What is known about the game: on 3×3 two careful players always draw, so the strong level cannot be beaten there, only held to a draw.
 * The larger boards give real wins. Plain Java, tested on a computer.
 */
final class TicTacRules {
    static final int EASY = 0, MEDIUM = 1, HARD = 2;
    final int n, need; final int[] cells; final int[][] lines; int side = 1, count;

    TicTacRules(int size) {
        n = Math.max(3, Math.min(5, size)); need = n == 3 ? 3 : 4; cells = new int[n * n];
        List<int[]> all = new ArrayList<>(); int[][] ways = {{1, 0}, {0, 1}, {1, 1}, {1, -1}};
        for (int r = 0; r < n; r++) for (int c = 0; c < n; c++) for (int[] w : ways) {
            int er = r + w[1] * (need - 1), ec = c + w[0] * (need - 1); if (er < 0 || er >= n || ec < 0 || ec >= n) continue;
            int[] line = new int[need]; for (int k = 0; k < need; k++) line[k] = (r + w[1] * k) * n + c + w[0] * k; all.add(line);
        }
        lines = all.toArray(new int[0][]);
    }
    boolean play(int at) { if (at < 0 || at >= cells.length || cells[at] != 0 || over()) return false; cells[at] = side; side = -side; count++; return true; }
    private void put(int at) { cells[at] = side; side = -side; count++; }
    private void take(int at) { cells[at] = 0; side = -side; count--; }
    /** The squares of the winning row, or null. */
    int[] row() { for (int[] l : lines) { int first = cells[l[0]]; if (first == 0) continue; boolean same = true; for (int k = 1; k < l.length && same; k++) same = cells[l[k]] == first; if (same) return l; } return null; }
    /** 1 when X has a row, -1 when O has one, 0 otherwise. */
    int winner() { int[] l = row(); return l == null ? 0 : cells[l[0]]; }
    boolean full() { return count >= cells.length; }
    boolean over() { return full() || row() != null; }

    private List<Integer> free() { List<Integer> out = new ArrayList<>(); for (int i = 0; i < cells.length; i++) if (cells[i] == 0) out.add(i); return out; }
    /** A square that wins at once for this side, or -1. */
    int winning(int who) {
        for (int[] l : lines) { int mine = 0, empty = -1, other = 0; for (int s : l) { if (cells[s] == who) mine++; else if (cells[s] == 0) empty = s; else other++; } if (mine == need - 1 && other == 0 && empty >= 0) return empty; }
        return -1;
    }
    /** How good the position is for X: rows that only one side has stones in count, the more stones the more. */
    private int judge() {
        int sum = 0;
        for (int[] l : lines) { int x = 0, o = 0; for (int s : l) { if (cells[s] == 1) x++; else if (cells[s] == -1) o++; } if (x > 0 && o == 0) sum += x == 1 ? 1 : x == 2 ? 8 : 60; else if (o > 0 && x == 0) sum -= o == 1 ? 1 : o == 2 ? 8 : 60; }
        return sum;
    }
    private int search(int depth, int alpha, int beta) {
        int w = winner(); if (w != 0) return w * (100000 + depth);      // a quick win is worth more than a slow one
        if (full()) return 0; if (depth == 0) return judge();
        if (side == 1) { int best = Integer.MIN_VALUE; for (int i = 0; i < cells.length; i++) if (cells[i] == 0) { put(i); best = Math.max(best, search(depth - 1, alpha, beta)); take(i); alpha = Math.max(alpha, best); if (alpha >= beta) break; } return best; }
        int best = Integer.MAX_VALUE; for (int i = 0; i < cells.length; i++) if (cells[i] == 0) { put(i); best = Math.min(best, search(depth - 1, alpha, beta)); take(i); beta = Math.min(beta, best); if (alpha >= beta) break; } return best;
    }
    /** The best squares for the side to move, looked at this many moves deep. */
    private List<Integer> bestMoves(int depth) {
        List<Integer> out = new ArrayList<>(); int top = 0;
        for (int i : free()) { put(i); int v = search(depth - 1, Integer.MIN_VALUE, Integer.MAX_VALUE) * -side; take(i); if (out.isEmpty() || v > top) { out.clear(); out.add(i); top = v; } else if (v == top) out.add(i); }
        return out;
    }
    /** How deep the strong level looks: the whole game on 3×3, a few moves ahead on the larger boards. */
    int depth() { return n == 3 ? 9 : n == 4 ? (count < 3 ? 5 : 7) : (count < 4 ? 4 : 5); }

    /** The square Gen chooses. Easy plays mostly at random, Medium takes wins and stops rows but plans little, Hard plays as well as it can. */
    int choose(int level, Random random) {
        List<Integer> free = free(); if (free.isEmpty() || row() != null) return -1;
        int win = winning(side), block = winning(-side);
        if (level == EASY) {
            if (win >= 0 && random.nextInt(100) < 45) return win; if (block >= 0 && random.nextInt(100) < 35) return block;
            return free.get(random.nextInt(free.size()));
        }
        if (win >= 0) return win;
        if (level == MEDIUM) {
            if (block >= 0 && random.nextInt(100) < 88) return block;
            if (random.nextInt(100) < 45) { List<Integer> good = bestMoves(2); return good.get(random.nextInt(good.size())); }
            return free.get(random.nextInt(free.size()));
        }
        if (block >= 0 && n == 3) return block;
        if (count == 0) { int mid = n / 2; if (n == 3) { int[] strong = {0, 2, 4, 6, 8}; return strong[random.nextInt(strong.length)]; } return (mid - random.nextInt(n % 2 == 0 ? 2 : 1)) * n + mid - random.nextInt(n % 2 == 0 ? 2 : 1); }
        List<Integer> good = bestMoves(depth()); return good.get(random.nextInt(good.size()));
    }
}
