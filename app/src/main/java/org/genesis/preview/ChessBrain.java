package org.genesis.preview;

import java.util.Random;

/**
 * Update 58: how Gen chooses a chess move, in plain Java (tested on the host). She looks ahead move by move
 * (alpha-beta search with a quiet-position check), values pieces and where they stand, and plays the best line
 * she finds. Five levels: the low ones look only one or two moves ahead and make small mistakes on purpose,
 * the high ones use a time limit. Everything runs on the phone; nothing is looked up anywhere.
 */
final class ChessBrain {
    static final int LEVELS = 5;
    private static final int MATE = 100000;
    private static final int[] VALUE = {0, 100, 320, 330, 500, 900, 0};
    // Where each piece stands well, seen from White, rank 8 first (the widely used simplified tables by Tomasz Michniewski).
    private static final int[][] PLACE = {
        null,
        {0,0,0,0,0,0,0,0, 50,50,50,50,50,50,50,50, 10,10,20,30,30,20,10,10, 5,5,10,25,25,10,5,5, 0,0,0,20,20,0,0,0, 5,-5,-10,0,0,-10,-5,5, 5,10,10,-20,-20,10,10,5, 0,0,0,0,0,0,0,0},
        {-50,-40,-30,-30,-30,-30,-40,-50, -40,-20,0,0,0,0,-20,-40, -30,0,10,15,15,10,0,-30, -30,5,15,20,20,15,5,-30, -30,0,15,20,20,15,0,-30, -30,5,10,15,15,10,5,-30, -40,-20,0,5,5,0,-20,-40, -50,-40,-30,-30,-30,-30,-40,-50},
        {-20,-10,-10,-10,-10,-10,-10,-20, -10,0,0,0,0,0,0,-10, -10,0,5,10,10,5,0,-10, -10,5,5,10,10,5,5,-10, -10,0,10,10,10,10,0,-10, -10,10,10,10,10,10,10,-10, -10,5,0,0,0,0,5,-10, -20,-10,-10,-10,-10,-10,-10,-20},
        {0,0,0,0,0,0,0,0, 5,10,10,10,10,10,10,5, -5,0,0,0,0,0,0,-5, -5,0,0,0,0,0,0,-5, -5,0,0,0,0,0,0,-5, -5,0,0,0,0,0,0,-5, -5,0,0,0,0,0,0,-5, 0,0,0,5,5,0,0,0},
        {-20,-10,-10,-5,-5,-10,-10,-20, -10,0,0,0,0,0,0,-10, -10,0,5,5,5,5,0,-10, -5,0,5,5,5,5,0,-5, 0,0,5,5,5,5,0,-5, -10,5,5,5,5,5,0,-10, -10,0,5,0,0,0,0,-10, -20,-10,-10,-5,-5,-10,-10,-20},
        {-30,-40,-40,-50,-50,-40,-40,-30, -30,-40,-40,-50,-50,-40,-40,-30, -30,-40,-40,-50,-50,-40,-40,-30, -30,-40,-40,-50,-50,-40,-40,-30, -20,-30,-30,-40,-40,-30,-30,-20, -10,-20,-20,-20,-20,-20,-20,-10, 20,20,0,0,0,0,20,20, 20,30,10,0,0,10,30,20}};
    private static final int[] KING_END = {-50,-40,-30,-20,-20,-30,-40,-50, -30,-20,-10,0,0,-10,-20,-30, -30,-10,20,30,30,20,-10,-30, -30,-10,30,40,40,30,-10,-30, -30,-10,30,40,40,30,-10,-30, -30,-10,20,30,30,20,-10,-30, -30,-30,0,0,0,0,-30,-30, -50,-30,-30,-30,-30,-30,-30,-50};

    private final ChessRules board;
    private final Random random;
    private long deadline, nodes;
    private volatile boolean stop;
    private boolean timedOut;
    int reached;          // how many moves ahead the last search looked
    int lastScore;        // Update 59: what the chosen move is worth for the side to move, in hundredths of a pawn
    long searched;        // positions looked at in the last search

    ChessBrain(ChessRules board, long seed) { this.board = board; this.random = new Random(seed); }

    /** Asks a running search to end as soon as possible. Safe from another thread. */
    void cancel() { stop = true; }

    /** The value of the position for the side to move, in hundredths of a pawn. */
    int value() {
        int score = 0, heavy = 0;
        for (int s = 0; s < 64; s++) { int k = Math.abs(board.sq[s]); if (k == Q || k == R || k == N || k == B) heavy += VALUE[k]; }
        boolean end = heavy <= 2600;
        for (int s = 0; s < 64; s++) {
            int p = board.sq[s]; if (p == 0) continue;
            int k = Math.abs(p), at = p > 0 ? (7 - (s >> 3)) * 8 + (s & 7) : s;
            int v = VALUE[k] + (k == K && end ? KING_END[at] : PLACE[k][at]);
            score += p > 0 ? v : -v;
        }
        return board.side == 1 ? score : -score;
    }
    private static final int Q = ChessRules.Q, R = ChessRules.R, N = ChessRules.N, B = ChessRules.B, K = ChessRules.K, P = ChessRules.P;

    private boolean capture(int m) { return board.sq[ChessRules.to(m)] != 0 || (ChessRules.flags(m) & ChessRules.F_EP) != 0 || ChessRules.promo(m) != 0; }

    /** Best guesses first: the move that was best before, then captures of valuable pieces by cheap ones, then promotions. */
    private void order(int[] m, int n, int first) {
        int[] score = new int[n];
        for (int i = 0; i < n; i++) {
            int victim = Math.abs(board.sq[ChessRules.to(m[i])]), mover = Math.abs(board.sq[ChessRules.from(m[i])]);
            score[i] = m[i] == first ? 1 << 20 : (victim != 0 ? 10000 + VALUE[victim] * 10 - VALUE[mover] : 0) + (ChessRules.promo(m[i]) != 0 ? 9000 + VALUE[ChessRules.promo(m[i])] : 0)
                + ((ChessRules.flags(m[i]) & ChessRules.F_EP) != 0 ? 10900 : 0) + ((ChessRules.flags(m[i]) & ChessRules.F_CASTLE) != 0 ? 50 : 0);
        }
        for (int i = 1; i < n; i++) { int mv = m[i], sc = score[i], j = i - 1; while (j >= 0 && score[j] < sc) { m[j + 1] = m[j]; score[j + 1] = score[j]; j--; } m[j + 1] = mv; score[j + 1] = sc; }
    }

    private boolean out() {
        if (stop) return true;
        if ((++nodes & 1023) == 0 && deadline > 0 && System.nanoTime() > deadline) { timedOut = true; stop = true; }
        return stop;
    }

    private int quiet(int alpha, int beta, int depth) {
        if (out()) return 0;
        int stand = value();
        if (depth <= -6) return stand;
        if (stand >= beta) return beta;
        if (stand > alpha) alpha = stand;
        int[] m = new int[256]; int n = board.legal(m), kept = 0;
        for (int i = 0; i < n; i++) if (capture(m[i])) m[kept++] = m[i];
        order(m, kept, 0);
        for (int i = 0; i < kept; i++) {
            board.make(m[i]); int score = -quiet(-beta, -alpha, depth - 1); board.unmake();
            if (stop) return 0;
            if (score >= beta) return beta;
            if (score > alpha) alpha = score;
        }
        return alpha;
    }

    private int search(int depth, int alpha, int beta, int fromRoot) {
        if (out()) return 0;
        if (board.half >= 100 || board.repeats() >= 1 || board.tooLittleMaterial()) return 0;
        boolean check = board.inCheck();
        if (check && fromRoot < 12) depth++;
        if (depth <= 0) return quiet(alpha, beta, 0);
        int[] m = new int[256]; int n = board.legal(m);
        if (n == 0) return check ? -MATE + fromRoot : 0;
        order(m, n, 0);
        for (int i = 0; i < n; i++) {
            board.make(m[i]); int score = -search(depth - 1, -beta, -alpha, fromRoot + 1); board.unmake();
            if (stop) return 0;
            if (score >= beta) return beta;
            if (score > alpha) alpha = score;
        }
        return alpha;
    }

    /** Her move for this level (1 easiest to 5 strongest), or 0 when there is no legal move or the search was cancelled before any result. */
    int choose(int level) {
        level = Math.max(1, Math.min(LEVELS, level));
        int maxDepth = level == 1 ? 1 : level == 2 ? 2 : level == 3 ? 3 : level == 4 ? 6 : 9;
        long millis = level <= 3 ? 6000 : level == 4 ? 1500 : 4000;
        int noise = level == 1 ? 140 : level == 2 ? 45 : 0;
        return choose(maxDepth, millis, noise);
    }

    /** Update 59: what one given move is worth for the side to move, looking this many moves ahead. Used to judge a played move. */
    int scoreOf(int move, int depth) {
        stop = false; timedOut = false; nodes = 0; deadline = 0;
        board.make(move); int score = -search(Math.max(0, depth - 1), -MATE * 2, MATE * 2, 1); board.unmake();
        return score;
    }
    static boolean mate(int score) { return Math.abs(score) > MATE - 1000; }

    /** Update 60: the owner sets her strength as an Elo number instead of five steps. */
    static final int ELO_MIN = 200, ELO_MAX = 1500, ELO_STEP = 50;
    /** How far she looks ahead at this Elo. */
    static int depthFor(int elo) { return elo < 550 ? 1 : elo < 850 ? 2 : elo < 1150 ? 3 : elo < 1300 ? 4 : elo < 1400 ? 6 : 9; }
    /** How big her deliberate mistakes are at this Elo, in hundredths of a pawn. Zero from 1000 up. */
    static int noiseFor(int elo) { return elo >= 1000 ? 0 : elo >= 700 ? 45 * (1000 - elo) / 300 : elo >= 400 ? 45 + 95 * (700 - elo) / 300 : 140 + 180 * (400 - elo) / 200; }
    /** How long she may think at this Elo, in milliseconds. */
    static long millisFor(int elo) { return elo < 1150 ? 6000 : elo < 1400 ? 1500 : 1500 + 2500L * (elo - 1400) / 100; }
    /** Below 500 she sometimes plays any legal move at all, as a real beginner does. In percent. */
    static int randomFor(int elo) { return elo >= 500 ? 0 : (500 - elo) / 10; }

    /** Her move at this Elo. The numbers are rough: her real strength is not measured yet. */
    int chooseElo(int elo) {
        elo = Math.max(ELO_MIN, Math.min(ELO_MAX, elo));
        if (random.nextInt(100) < randomFor(elo)) { int[] m = new int[256]; int n = board.legal(m); if (n > 0) return m[random.nextInt(n)]; }
        return choose(depthFor(elo), millisFor(elo), noiseFor(elo));
    }

    int choose(int maxDepth, long millis, int noise) {
        stop = false; timedOut = false; nodes = 0; reached = 0; lastScore = 0;
        deadline = millis > 0 ? System.nanoTime() + millis * 1000000L : 0;
        int[] m = new int[256]; int n = board.legal(m);
        if (n == 0) return 0;
        // Shuffle first, so equal moves are not always played in the same order.
        for (int i = n - 1; i > 0; i--) { int j = random.nextInt(i + 1), t = m[i]; m[i] = m[j]; m[j] = t; }
        int best = m[0];
        for (int depth = 1; depth <= maxDepth; depth++) {
            order(m, n, best);
            int alpha = -MATE * 2, found = 0, foundScore = -MATE * 2;
            for (int i = 0; i < n; i++) {
                board.make(m[i]);
                int score = noise > 0 ? -search(depth - 1, -MATE * 2, MATE * 2, 1) : -search(depth - 1, -MATE * 2, -alpha, 1);
                board.unmake();
                if (stop) break;
                // A mate is never thrown away by a deliberate mistake.
                if (noise > 0 && Math.abs(score) < MATE - 1000) score += random.nextInt(noise * 2 + 1) - noise;
                if (score > foundScore) { foundScore = score; found = m[i]; }
                if (noise == 0 && score > alpha) alpha = score;
            }
            if (stop) break;      // an unfinished round is not trusted; the last finished one counts
            best = found; reached = depth; lastScore = foundScore;
            if (foundScore > MATE - 1000) break;   // a forced mate is found; no need to look further
        }
        searched = nodes; stop = false;
        return best;
    }
}
