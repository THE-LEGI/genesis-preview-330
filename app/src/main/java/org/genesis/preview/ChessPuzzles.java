package org.genesis.preview;

import java.util.ArrayList;
import java.util.List;

/**
 * Update 60: the chess puzzles. Each has a position and one solution: mate in one, mate in two, or one move
 * that wins material. They were made by her own engine and are checked again by the rules here.
 * No timer and no order: every puzzle can be opened at any time. Plain Java, tested on the host.
 */
final class ChessPuzzles {
    private ChessPuzzles() {}
    static final char MATE1 = '1', MATE2 = '2', WIN = 'T';
    static final class Puzzle { String fen, solution; char kind; }

    /** One line of the file: position | kind | solution. Null when the line is not a puzzle. */
    static Puzzle parse(String line) {
        if (line == null) return null; String[] part = line.trim().split("\\|");
        if (part.length != 3 || part[1].length() != 1 || part[2].length() < 4 || "12T".indexOf(part[1].charAt(0)) < 0) return null;
        Puzzle p = new Puzzle(); p.fen = part[0]; p.kind = part[1].charAt(0); p.solution = part[2]; return p;
    }

    static List<Puzzle> parseAll(String text) { List<Puzzle> out = new ArrayList<>(); for (String line : text.split("\n")) { Puzzle p = parse(line); if (p != null) out.add(p); } return out; }

    /** The solution as a move on this board, or 0 when it does not fit. */
    static int move(ChessRules b, String uci) {
        if (uci.length() < 4) return 0;
        int from = (uci.charAt(0) - 'a') + (uci.charAt(1) - '1') * 8, to = (uci.charAt(2) - 'a') + (uci.charAt(3) - '1') * 8, promo = uci.length() > 4 ? " pnbrq".indexOf(uci.charAt(4)) : 0;
        if (from < 0 || from > 63 || to < 0 || to > 63 || promo < 0) return 0;
        int m = b.find(from, to, promo); return m != 0 && b.legalList().contains(m) ? m : 0;
    }

    static boolean mates(ChessRules b, int m) { b.make(m); boolean mate = b.status() == ChessRules.MATE; b.unmake(); return mate; }

    /** Is this move right at this step (0 = first move, 1 = the second move of a mate in two)? */
    static boolean right(Puzzle p, ChessRules b, int step, int m) {
        if (p.kind == MATE1 || step == 1) return mates(b, m);
        return m == move(b, p.solution);
    }

    /** The other side's answer in a mate in two: every answer loses, so the first legal one is taken. */
    static int answer(ChessRules b) { int[] m = new int[256]; return b.legal(m) > 0 ? m[0] : 0; }

    /** A right move to show: the solution at the first step, any mating move at the second. */
    static int show(Puzzle p, ChessRules b, int step) {
        if (step == 0) return move(b, p.solution);
        int[] m = new int[256]; int n = b.legal(m); for (int i = 0; i < n; i++) if (mates(b, m[i])) return m[i]; return 0;
    }

    /** Checks a puzzle against the rules: the position is playable, the solution is legal, and mates really are mates. */
    static boolean sound(Puzzle p) {
        ChessRules b = new ChessRules();
        try { b.set(p.fen); } catch (RuntimeException e) { return false; }
        if (b.status() != ChessRules.PLAYING) return false;
        int m = move(b, p.solution); if (m == 0) return false;
        if (p.kind == MATE1) { int[] all = new int[256]; int n = b.legal(all), mates = 0; for (int i = 0; i < n; i++) if (mates(b, all[i])) mates++; return mates == 1 && mates(b, m); }
        if (p.kind == MATE2) {
            if (mates(b, m)) return false;
            b.make(m); int[] r = new int[256]; int n = b.legal(r); boolean all = n > 0;
            for (int i = 0; i < n && all; i++) { b.make(r[i]); if (show(p, b, 1) == 0) all = false; b.unmake(); }
            b.unmake(); return all;
        }
        return !mates(b, m);
    }

    static String task(Puzzle p, boolean white) {
        String who = white ? Lang.t("White to move", "Weiß am Zug") : Lang.t("Black to move", "Schwarz am Zug");
        return who + " · " + (p.kind == MATE1 ? Lang.t("Mate in 1", "Matt in 1") : p.kind == MATE2 ? Lang.t("Mate in 2", "Matt in 2") : Lang.t("Win material", "Material gewinnen"));
    }
}
