package org.genesis.preview;

import java.util.ArrayList;
import java.util.List;

/**
 * Update 58: the rules of chess, in plain Java without Android types so they are tested on the host.
 * Complete rules: castling, en passant, promotion, check, checkmate, stalemate, the fifty-move rule,
 * threefold repetition and too little material. Squares are 0..63, a1 = 0, h1 = 7, a8 = 56.
 * White pieces are positive, black negative. A move is one int: from | to<<6 | promotion<<12 | flags<<16.
 */
final class ChessRules {
    static final int P = 1, N = 2, B = 3, R = 4, Q = 5, K = 6;
    static final int WK = 1, WQ = 2, BK = 4, BQ = 8;
    static final int F_EP = 1, F_CASTLE = 2, F_DOUBLE = 4;
    static final int PLAYING = 0, MATE = 1, STALEMATE = 2, DRAW_FIFTY = 3, DRAW_REPEAT = 4, DRAW_MATERIAL = 5;
    static final String START = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1";

    final int[] sq = new int[64];
    int side = 1, castle, ep = -1, half, full = 1, ply;
    private int kingW = 4, kingB = 60;
    private boolean standard = true;
    /** Update 59: true when this game began from the normal starting position (openings only make sense then). */
    boolean startedNormally() { return standard; }
    private int[] uMove = new int[256], uCap = new int[256], uCastle = new int[256], uEp = new int[256], uHalf = new int[256];
    private long[] uKey = new long[256];

    private static final int[] KNIGHT = {1, 2, 2, 1, 2, -1, 1, -2, -1, -2, -2, -1, -2, 1, -1, 2};
    private static final int[] KING = {1, 0, 1, 1, 0, 1, -1, 1, -1, 0, -1, -1, 0, -1, 1, -1};
    private static final int[] DIAG = {1, 1, -1, 1, -1, -1, 1, -1};
    private static final int[] ORTH = {1, 0, 0, 1, -1, 0, 0, -1};
    private static final int[] RIGHTS = new int[64];
    private static final long[][] ZOBRIST = new long[13][64];
    private static final long[] ZOBRIST_EXTRA = new long[32];
    static {
        RIGHTS[4] = WK | WQ; RIGHTS[0] = WQ; RIGHTS[7] = WK; RIGHTS[60] = BK | BQ; RIGHTS[56] = BQ; RIGHTS[63] = BK;
        long x = 0x9E3779B97F4A7C15L;   // fixed seed: the same position always has the same key
        for (int p = 0; p < 13; p++) for (int s = 0; s < 64; s++) { x ^= x << 13; x ^= x >>> 7; x ^= x << 17; ZOBRIST[p][s] = x; }
        for (int i = 0; i < 32; i++) { x ^= x << 13; x ^= x >>> 7; x ^= x << 17; ZOBRIST_EXTRA[i] = x; }
    }

    ChessRules() { set(START); }
    ChessRules(String fen) { set(fen); }

    static int from(int m) { return m & 63; }
    static int to(int m) { return (m >> 6) & 63; }
    static int promo(int m) { return (m >> 12) & 7; }
    static int flags(int m) { return (m >> 16) & 7; }
    static int move(int from, int to, int promo, int flags) { return from | to << 6 | promo << 12 | flags << 16; }
    static String name(int s) { return "" + (char) ('a' + (s & 7)) + (char) ('1' + (s >> 3)); }
    static int square(String name) {
        if (name == null || name.length() != 2) return -1;
        int f = name.charAt(0) - 'a', r = name.charAt(1) - '1';
        return f < 0 || f > 7 || r < 0 || r > 7 ? -1 : r * 8 + f;
    }

    /** Sets the position from FEN. Throws IllegalArgumentException for anything that is not a playable position. */
    void set(String fen) {
        if (fen == null) throw new IllegalArgumentException("No position");
        standard = START.equals(fen.trim());
        String[] part = fen.trim().split("\\s+");
        if (part.length < 4) throw new IllegalArgumentException("Incomplete position");
        int[] board = new int[64]; String[] rows = part[0].split("/");
        if (rows.length != 8) throw new IllegalArgumentException("Board needs 8 rows");
        int whiteKing = -1, blackKing = -1;
        for (int r = 0; r < 8; r++) {
            int f = 0;
            for (char c : rows[r].toCharArray()) {
                if (c >= '1' && c <= '8') { f += c - '0'; continue; }
                int piece = "PNBRQK".indexOf(Character.toUpperCase(c)) + 1;
                if (piece == 0 || f > 7) throw new IllegalArgumentException("Bad board");
                int s = (7 - r) * 8 + f++; board[s] = Character.isUpperCase(c) ? piece : -piece;
                if (board[s] == K) { if (whiteKing >= 0) throw new IllegalArgumentException("Two white kings"); whiteKing = s; }
                if (board[s] == -K) { if (blackKing >= 0) throw new IllegalArgumentException("Two black kings"); blackKing = s; }
            }
            if (f != 8) throw new IllegalArgumentException("Bad row");
        }
        if (whiteKing < 0 || blackKing < 0) throw new IllegalArgumentException("Each side needs a king");
        if (!part[1].equals("w") && !part[1].equals("b")) throw new IllegalArgumentException("Bad side");
        System.arraycopy(board, 0, sq, 0, 64); kingW = whiteKing; kingB = blackKing;
        side = part[1].equals("w") ? 1 : -1; castle = 0;
        if (part[2].indexOf('K') >= 0 && sq[4] == K && sq[7] == R) castle |= WK;
        if (part[2].indexOf('Q') >= 0 && sq[4] == K && sq[0] == R) castle |= WQ;
        if (part[2].indexOf('k') >= 0 && sq[60] == -K && sq[63] == -R) castle |= BK;
        if (part[2].indexOf('q') >= 0 && sq[60] == -K && sq[56] == -R) castle |= BQ;
        ep = square(part[3]);
        try { half = part.length > 4 ? Math.max(0, Integer.parseInt(part[4])) : 0; full = part.length > 5 ? Math.max(1, Integer.parseInt(part[5])) : 1; }
        catch (NumberFormatException e) { throw new IllegalArgumentException("Bad counters"); }
        ply = 0;
        if (attacked(side == 1 ? kingB : kingW, side)) throw new IllegalArgumentException("The side not to move is in check");
    }

    String fen() {
        StringBuilder out = new StringBuilder();
        for (int r = 7; r >= 0; r--) {
            int empty = 0;
            for (int f = 0; f < 8; f++) {
                int p = sq[r * 8 + f];
                if (p == 0) { empty++; continue; }
                if (empty > 0) { out.append(empty); empty = 0; }
                char c = "PNBRQK".charAt(Math.abs(p) - 1); out.append(p > 0 ? c : Character.toLowerCase(c));
            }
            if (empty > 0) out.append(empty);
            if (r > 0) out.append('/');
        }
        out.append(side == 1 ? " w " : " b ");
        String rights = ((castle & WK) != 0 ? "K" : "") + ((castle & WQ) != 0 ? "Q" : "") + ((castle & BK) != 0 ? "k" : "") + ((castle & BQ) != 0 ? "q" : "");
        out.append(rights.isEmpty() ? "-" : rights).append(' ').append(ep < 0 ? "-" : name(ep)).append(' ').append(half).append(' ').append(full);
        return out.toString();
    }

    /** One number for the position (pieces, side, castling rights, en passant file): equal positions give equal keys. */
    long key() {
        long k = 0;
        for (int s = 0; s < 64; s++) if (sq[s] != 0) k ^= ZOBRIST[sq[s] + 6][s];
        if (side == 1) k ^= ZOBRIST_EXTRA[0];
        k ^= ZOBRIST_EXTRA[1 + castle];
        if (ep >= 0) k ^= ZOBRIST_EXTRA[17 + (ep & 7)];
        return k;
    }

    int king(int ofSide) { return ofSide == 1 ? kingW : kingB; }
    boolean inCheck() { return attacked(king(side), -side); }

    /** True when the square is attacked by a piece of the given side. */
    boolean attacked(int s, int by) {
        int f = s & 7, r = s >> 3;
        int pr = r - by;
        if (pr >= 0 && pr < 8) {
            if (f > 0 && sq[pr * 8 + f - 1] == P * by) return true;
            if (f < 7 && sq[pr * 8 + f + 1] == P * by) return true;
        }
        for (int i = 0; i < 16; i += 2) {
            int nf = f + KNIGHT[i], nr = r + KNIGHT[i + 1];
            if (nf >= 0 && nf < 8 && nr >= 0 && nr < 8 && sq[nr * 8 + nf] == N * by) return true;
            nf = f + KING[i]; nr = r + KING[i + 1];
            if (nf >= 0 && nf < 8 && nr >= 0 && nr < 8 && sq[nr * 8 + nf] == K * by) return true;
        }
        for (int i = 0; i < 8; i += 2) {
            for (int nf = f + DIAG[i], nr = r + DIAG[i + 1]; nf >= 0 && nf < 8 && nr >= 0 && nr < 8; nf += DIAG[i], nr += DIAG[i + 1]) {
                int p = sq[nr * 8 + nf]; if (p == 0) continue;
                if (p == B * by || p == Q * by) return true;
                break;
            }
            for (int nf = f + ORTH[i], nr = r + ORTH[i + 1]; nf >= 0 && nf < 8 && nr >= 0 && nr < 8; nf += ORTH[i], nr += ORTH[i + 1]) {
                int p = sq[nr * 8 + nf]; if (p == 0) continue;
                if (p == R * by || p == Q * by) return true;
                break;
            }
        }
        return false;
    }

    private void pawnMove(int[] out, int[] n, int from, int to, int flags) {
        int r = to >> 3;
        if (r == 7 || r == 0) { for (int p = Q; p >= N; p--) out[n[0]++] = move(from, to, p, flags); }
        else out[n[0]++] = move(from, to, 0, flags);
    }

    /** Moves by the rules of each piece, without looking at whether the own king is left in check. Returns the count. */
    int pseudo(int[] out) {
        int[] n = {0};
        for (int s = 0; s < 64; s++) {
            int p = sq[s]; if (p * side <= 0) continue;
            int f = s & 7, r = s >> 3, kind = Math.abs(p);
            if (kind == P) {
                int one = s + side * 8;
                if (one >= 0 && one < 64) {
                    if (sq[one] == 0) {
                        pawnMove(out, n, s, one, 0);
                        if (r == (side == 1 ? 1 : 6) && sq[one + side * 8] == 0) out[n[0]++] = move(s, one + side * 8, 0, F_DOUBLE);
                    }
                    for (int df = -1; df <= 1; df += 2) {
                        int nf = f + df; if (nf < 0 || nf > 7) continue;
                        int t = one + df;
                        if (sq[t] * side < 0) pawnMove(out, n, s, t, 0);
                        else if (t == ep && sq[t] == 0) out[n[0]++] = move(s, t, 0, F_EP);
                    }
                }
            } else if (kind == N || kind == K) {
                int[] step = kind == N ? KNIGHT : KING;
                for (int i = 0; i < 16; i += 2) {
                    int nf = f + step[i], nr = r + step[i + 1];
                    if (nf < 0 || nf > 7 || nr < 0 || nr > 7) continue;
                    int t = nr * 8 + nf; if (sq[t] * side <= 0) out[n[0]++] = move(s, t, 0, 0);
                }
                if (kind == K) {
                    int home = side == 1 ? 4 : 60;
                    if (s == home && !attacked(home, -side)) {
                        if ((castle & (side == 1 ? WK : BK)) != 0 && sq[home + 1] == 0 && sq[home + 2] == 0 && sq[home + 3] == R * side
                            && !attacked(home + 1, -side) && !attacked(home + 2, -side)) out[n[0]++] = move(home, home + 2, 0, F_CASTLE);
                        if ((castle & (side == 1 ? WQ : BQ)) != 0 && sq[home - 1] == 0 && sq[home - 2] == 0 && sq[home - 3] == 0 && sq[home - 4] == R * side
                            && !attacked(home - 1, -side) && !attacked(home - 2, -side)) out[n[0]++] = move(home, home - 2, 0, F_CASTLE);
                    }
                }
            } else {
                for (int pass = 0; pass < 2; pass++) {
                    if (pass == 0 && kind == R || pass == 1 && kind == B) continue;
                    int[] dir = pass == 0 ? DIAG : ORTH;
                    for (int i = 0; i < 8; i += 2)
                        for (int nf = f + dir[i], nr = r + dir[i + 1]; nf >= 0 && nf < 8 && nr >= 0 && nr < 8; nf += dir[i], nr += dir[i + 1]) {
                            int t = nr * 8 + nf;
                            if (sq[t] * side > 0) break;
                            out[n[0]++] = move(s, t, 0, 0);
                            if (sq[t] != 0) break;
                        }
                }
            }
        }
        return n[0];
    }

    private void room() {
        if (ply < uMove.length) return;
        int size = uMove.length * 2;
        uMove = java.util.Arrays.copyOf(uMove, size); uCap = java.util.Arrays.copyOf(uCap, size); uCastle = java.util.Arrays.copyOf(uCastle, size);
        uEp = java.util.Arrays.copyOf(uEp, size); uHalf = java.util.Arrays.copyOf(uHalf, size); uKey = java.util.Arrays.copyOf(uKey, size);
    }

    void make(int m) {
        room();
        int from = from(m), to = to(m), flags = flags(m), piece = sq[from], cap = sq[to];
        uMove[ply] = m; uCastle[ply] = castle; uEp[ply] = ep; uHalf[ply] = half; uKey[ply] = key();
        if ((flags & F_EP) != 0) { int at = to - side * 8; cap = sq[at]; sq[at] = 0; }
        uCap[ply++] = cap;
        half = Math.abs(piece) == P || cap != 0 ? 0 : half + 1;
        sq[to] = promo(m) != 0 ? promo(m) * side : piece; sq[from] = 0;
        if (piece == K) kingW = to; else if (piece == -K) kingB = to;
        if ((flags & F_CASTLE) != 0) {
            if ((to & 7) == 6) { sq[to - 1] = sq[to + 1]; sq[to + 1] = 0; }
            else { sq[to + 1] = sq[to - 2]; sq[to - 2] = 0; }
        }
        ep = (flags & F_DOUBLE) != 0 ? from + side * 8 : -1;
        castle &= ~(RIGHTS[from] | RIGHTS[to]);
        if (side == -1) full++;
        side = -side;
    }

    void unmake() {
        int m = uMove[--ply], from = from(m), to = to(m), flags = flags(m);
        side = -side; if (side == -1) full--;
        int piece = promo(m) != 0 ? P * side : sq[to];
        sq[from] = piece; sq[to] = 0;
        if (piece == K) kingW = from; else if (piece == -K) kingB = from;
        if ((flags & F_EP) != 0) sq[to - side * 8] = uCap[ply]; else sq[to] = uCap[ply];
        if ((flags & F_CASTLE) != 0) {
            if ((to & 7) == 6) { sq[to + 1] = sq[to - 1]; sq[to - 1] = 0; }
            else { sq[to - 2] = sq[to + 1]; sq[to + 1] = 0; }
        }
        castle = uCastle[ply]; ep = uEp[ply]; half = uHalf[ply];
    }

    int lastMove() { return ply == 0 ? 0 : uMove[ply - 1]; }
    int capturedBy(int index) { return uCap[index]; }
    int moveAt(int index) { return uMove[index]; }
    /** Update 60: the piece that was taken by the move at this index (0 when none), with its sign. */
    int capturedAt(int index) { return uCap[index]; }

    /** All moves that are allowed in this position. Returns the count. */
    int legal(int[] out) {
        int[] all = new int[256]; int n = pseudo(all), kept = 0;
        for (int i = 0; i < n; i++) {
            make(all[i]);
            if (!attacked(king(-side), side)) out[kept++] = all[i];
            unmake();
        }
        return kept;
    }

    List<Integer> legalList() { int[] m = new int[256]; int n = legal(m); List<Integer> out = new ArrayList<>(n); for (int i = 0; i < n; i++) out.add(m[i]); return out; }

    /** How often the present position stood on the board before, since the last capture or pawn move. */
    int repeats() {
        long now = key(); int count = 0;
        for (int i = ply - 2; i >= 0 && i >= ply - half; i -= 2) if (uKey[i] == now) count++;
        return count;
    }

    boolean tooLittleMaterial() {
        int minor = 0, lightBishops = 0, darkBishops = 0, knights = 0;
        for (int s = 0; s < 64; s++) {
            int k = Math.abs(sq[s]);
            if (k == P || k == R || k == Q) return false;
            if (k == N) { knights++; minor++; }
            if (k == B) { minor++; if ((((s & 7) + (s >> 3)) & 1) == 0) darkBishops++; else lightBishops++; }
        }
        if (minor <= 1) return true;
        return knights == 0 && (lightBishops == 0 || darkBishops == 0);   // only bishops on one colour
    }

    int status() {
        int[] m = new int[256];
        if (legal(m) == 0) return inCheck() ? MATE : STALEMATE;
        if (tooLittleMaterial()) return DRAW_MATERIAL;
        if (half >= 100) return DRAW_FIFTY;
        if (repeats() >= 2) return DRAW_REPEAT;
        return PLAYING;
    }

    /** The legal move for these squares, or 0. A pawn reaching the last row promotes to the given piece (queen when 0). */
    int find(int from, int to, int promotion) {
        int[] m = new int[256]; int n = legal(m);
        for (int i = 0; i < n; i++) if (from(m[i]) == from && to(m[i]) == to && (promo(m[i]) == 0 || promo(m[i]) == (promotion == 0 ? Q : promotion))) return m[i];
        return 0;
    }

    /** The move in the usual short notation, for example Nf3, exd5, O-O, e8=Q+, Qh7#. Call before the move is made. */
    String san(int m) {
        int from = from(m), to = to(m), kind = Math.abs(sq[from]);
        StringBuilder out = new StringBuilder();
        if ((flags(m) & F_CASTLE) != 0) out.append((to & 7) == 6 ? "O-O" : "O-O-O");
        else {
            boolean capture = sq[to] != 0 || (flags(m) & F_EP) != 0;
            if (kind == P) { if (capture) out.append((char) ('a' + (from & 7))); }
            else {
                out.append("PNBRQK".charAt(kind - 1));
                int[] all = new int[256]; int n = legal(all); boolean other = false, sameFile = false, sameRank = false;
                for (int i = 0; i < n; i++) {
                    int f = from(all[i]);
                    if (f == from || to(all[i]) != to || sq[f] != sq[from]) continue;
                    other = true; if ((f & 7) == (from & 7)) sameFile = true; if ((f >> 3) == (from >> 3)) sameRank = true;
                }
                if (other) { if (!sameFile) out.append((char) ('a' + (from & 7))); else if (!sameRank) out.append((char) ('1' + (from >> 3))); else out.append(name(from)); }
            }
            if (capture) out.append('x');
            out.append(name(to));
            if (promo(m) != 0) out.append('=').append("PNBRQK".charAt(promo(m) - 1));
        }
        make(m);
        if (inCheck()) { int[] reply = new int[256]; out.append(legal(reply) == 0 ? '#' : '+'); }
        unmake();
        return out.toString();
    }

    /** Counts all move sequences of the given length. Only for testing the rules against known numbers. */
    long perft(int depth) {
        if (depth == 0) return 1;
        int[] m = new int[256]; int n = legal(m);
        if (depth == 1) return n;
        long total = 0;
        for (int i = 0; i < n; i++) { make(m[i]); total += perft(depth - 1); unmake(); }
        return total;
    }
}
