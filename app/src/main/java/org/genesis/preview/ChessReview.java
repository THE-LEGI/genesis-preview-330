package org.genesis.preview;

import java.util.ArrayList;
import java.util.List;

/**
 * Update 59: a look back at a finished game. For every move Gen searches the position again, compares the move
 * that was played with the best one she finds, and says in plain words what was wrong and what was better.
 * The judgement is only as good as her own search (a few moves deep); it is not a master's verdict.
 * Plain Java, tested on the host.
 */
final class ChessReview {
    static final int BEST = 0, GOOD = 1, INACCURACY = 2, MISTAKE = 3, BLUNDER = 4;
    static final class Move { int move, best, label, loss, score; boolean white; double accuracy; String san, bestSan, why = ""; }
    interface Progress { void at(int done, int total); }

    final List<Move> moves = new ArrayList<>();
    int whiteAccuracy, blackAccuracy;
    private volatile boolean cancelled; private volatile ChessBrain running;

    void cancel() { cancelled = true; ChessBrain b = running; if (b != null) b.cancel(); }
    boolean cancelled() { return cancelled; }

    static String labelName(int label) {
        switch (label) { case BEST: return Lang.t("Best move", "Bester Zug"); case GOOD: return Lang.t("Good", "Gut"); case INACCURACY: return Lang.t("Inaccuracy", "Ungenauigkeit"); case MISTAKE: return Lang.t("Mistake", "Fehler"); default: return Lang.t("Blunder", "Grober Fehler"); }
    }
    static String mark(int label) { return label == INACCURACY ? "?!" : label == MISTAKE ? "?" : label == BLUNDER ? "??" : ""; }
    static String piece(int kind) {
        switch (Math.abs(kind)) { case ChessRules.P: return Lang.t("pawn", "Bauer"); case ChessRules.N: return Lang.t("knight", "Springer"); case ChessRules.B: return Lang.t("bishop", "Läufer"); case ChessRules.R: return Lang.t("rook", "Turm"); case ChessRules.Q: return Lang.t("queen", "Dame"); default: return Lang.t("king", "König"); }
    }

    /** The same piece when it is captured, with its article: "den Bauern", "die Dame". */
    static String taken(int kind) { int k = Math.abs(kind); String word = piece(kind); return Lang.t("the " + word, (k == ChessRules.Q ? "die " : "den ") + word + (k == ChessRules.P ? "n" : "")); }

    /** The chance to win in percent for a score in hundredths of a pawn (the curve Lichess publishes for its accuracy numbers). */
    static double chance(int score) { double cp = Math.max(-2000, Math.min(2000, score)); return 50 + 50 * (2 / (1 + Math.exp(-0.00368208 * cp)) - 1); }
    static double accuracy(double lost) { return Math.max(0, Math.min(100, 103.1668 * Math.exp(-0.04354 * Math.max(0, lost)) - 3.1669)); }
    static int label(double lost, boolean same) { return same || lost < 2 ? BEST : lost < 6 ? GOOD : lost < 12 ? INACCURACY : lost < 22 ? MISTAKE : BLUNDER; }

    /** game: the moves from the normal start. depth and millis limit her search per move. Returns null when cancelled. */
    static ChessReview run(int[] game, int depth, long millis, Progress progress, ChessReview into) {
        ChessReview r = into != null ? into : new ChessReview(); ChessRules board = new ChessRules();
        for (int i = 0; i < game.length; i++) {
            if (r.cancelled) return null;
            Move m = new Move(); m.move = game[i]; m.white = board.side == 1; m.san = board.san(game[i]);
            ChessBrain brain = new ChessBrain(board, 7 + i); r.running = brain;
            m.best = brain.choose(depth, millis, 0); int bestScore = brain.lastScore, reached = Math.max(1, brain.reached);
            if (r.cancelled) return null;
            if (m.best == 0) m.best = game[i];
            m.bestSan = board.san(m.best);
            int played = m.best == game[i] ? bestScore : brain.scoreOf(game[i], reached);
            if (played > bestScore) { bestScore = played; m.best = game[i]; m.bestSan = m.san; }      // the played move turned out at least as good
            m.score = played; m.loss = Math.max(0, bestScore - played);
            double lost = chance(bestScore) - chance(played);
            m.label = label(lost, m.best == game[i]); m.accuracy = accuracy(lost);
            if (m.label >= INACCURACY) m.why = why(board, m, bestScore, played);
            r.moves.add(m); board.make(game[i]);
            if (progress != null) progress.at(i + 1, game.length);
        }
        r.running = null;
        // What the answer to a weak move actually was: one more sentence, now that the next move is known.
        ChessRules replay = new ChessRules();
        for (int i = 0; i < r.moves.size(); i++) {
            Move m = r.moves.get(i); replay.make(m.move);
            if (m.label >= MISTAKE && i + 1 < r.moves.size()) { Move next = r.moves.get(i + 1); int victim = replay.sq[ChessRules.to(next.best)];
                if (victim != 0 && Math.abs(victim) != ChessRules.P && !ChessBrain.mate(m.score)) m.why += " " + Lang.t("The strongest answer is " + next.bestSan + ", which takes " + taken(victim) + " on " + ChessRules.name(ChessRules.to(next.best)) + ".", "Die stärkste Antwort ist " + next.bestSan + " und schlägt " + taken(victim) + " auf " + ChessRules.name(ChessRules.to(next.best)) + "."); }
        }
        double w = 0, b = 0; int wn = 0, bn = 0;
        for (Move m : r.moves) { if (m.white) { w += m.accuracy; wn++; } else { b += m.accuracy; bn++; } }
        r.whiteAccuracy = wn == 0 ? 0 : (int) Math.round(w / wn); r.blackAccuracy = bn == 0 ? 0 : (int) Math.round(b / bn);
        return r.cancelled ? null : r;
    }

    /** Only facts she can see on the board go into the words. board is the position before the move. */
    private static String why(ChessRules board, Move m, int bestScore, int played) {
        StringBuilder out = new StringBuilder();
        if (ChessBrain.mate(bestScore) && bestScore > 0 && !(ChessBrain.mate(played) && played > 0)) out.append(Lang.t("There was a forced checkmate, starting with " + m.bestSan + ".", "Es gab ein erzwungenes Schachmatt, beginnend mit " + m.bestSan + "."));
        else if (ChessBrain.mate(played) && played < 0) out.append(Lang.t("This move allows a forced checkmate. " + m.bestSan + " would have held on.", "Dieser Zug erlaubt ein erzwungenes Schachmatt. " + m.bestSan + " hätte noch gehalten."));
        else {
            int victim = board.sq[ChessRules.to(m.best)]; boolean passing = (ChessRules.flags(m.best) & ChessRules.F_EP) != 0;
            if (victim != 0 || passing) out.append(Lang.t(m.bestSan + " was better: it takes " + taken(passing ? ChessRules.P : victim) + " on " + ChessRules.name(ChessRules.to(m.best)) + ".", m.bestSan + " war besser: Der Zug schlägt " + taken(passing ? ChessRules.P : victim) + " auf " + ChessRules.name(ChessRules.to(m.best)) + "."));
            else if (m.bestSan.endsWith("+")) out.append(Lang.t(m.bestSan + " was better: it gives check and keeps the pressure on.", m.bestSan + " war besser: Der Zug gibt Schach und hält den Druck aufrecht."));
            else if ((ChessRules.flags(m.best) & ChessRules.F_CASTLE) != 0) out.append(Lang.t("Castling (" + m.bestSan + ") was better: it brings the king to safety and the rook into play.", "Die Rochade (" + m.bestSan + ") war besser: Sie bringt den König in Sicherheit und den Turm ins Spiel."));
            else out.append(Lang.t(m.bestSan + " was better.", m.bestSan + " war besser."));
            if (m.loss >= 50) { String pawns = String.valueOf(Math.round(m.loss / 10.0) / 10.0); out.append(' ').append(Lang.t("The move played gives away about " + pawns + " pawns in value.", "Der gespielte Zug verschenkt etwa " + pawns.replace('.', ',') + " Bauern an Wert.")); }
        }
        return out.toString();
    }
}
