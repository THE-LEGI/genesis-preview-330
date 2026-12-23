package org.genesis.preview;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Update 59: the openings Gen knows. Each line is a well-known opening with its name. She picks among the lines
 * that fit the game so far, so her games start differently each time; when the game leaves the lines, she thinks
 * for herself. The same table gives the name of the opening on the board. Plain Java, tested on the host:
 * every line must be playable move by move.
 */
final class ChessBook {
    private ChessBook() {}
    /** moves (from-square, to-square) | English name | German name */
    static final String[] LINES = {
        "e2e4|King's Pawn Opening|Königsbauernspiel", "d2d4|Queen's Pawn Opening|Damenbauernspiel", "c2c4|English Opening|Englische Eröffnung", "g1f3|Réti Opening|Réti-Eröffnung", "f2f4|Bird's Opening|Bird-Eröffnung",
        "e2e4 e7e5|Open Game|Offenes Spiel", "e2e4 c7c5|Sicilian Defence|Sizilianische Verteidigung", "e2e4 e7e6|French Defence|Französische Verteidigung", "e2e4 c7c6|Caro-Kann Defence|Caro-Kann-Verteidigung",
        "d2d4 d7d5|Closed Game|Geschlossenes Spiel", "d2d4 g8f6|Indian Defence|Indische Verteidigung", "d2d4 d7d5 c2c4|Queen's Gambit|Damengambit",
        "e2e4 e7e5 g1f3 b8c6 f1c4|Italian Game|Italienische Partie", "e2e4 e7e5 g1f3 b8c6 f1c4 f8c5 c2c3 g8f6 d2d3|Giuoco Piano|Giuoco Piano",
        "e2e4 e7e5 g1f3 b8c6 f1c4 g8f6 d2d3 f8e7|Two Knights Defence|Zweispringerspiel",
        "e2e4 e7e5 g1f3 b8c6 f1b5|Ruy Lopez|Spanische Partie", "e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6 e1g1 f8e7|Ruy Lopez, Closed|Spanisch, Geschlossen",
        "e2e4 e7e5 g1f3 b8c6 f1b5 g8f6 e1g1 f6e4|Ruy Lopez, Berlin Defence|Spanisch, Berliner Verteidigung",
        "e2e4 e7e5 g1f3 b8c6 d2d4 e5d4 f3d4 g8f6 b1c3|Scotch Game|Schottische Partie", "e2e4 e7e5 g1f3 b8c6 b1c3 g8f6 f1b5 f8b4|Four Knights Game|Vierspringerspiel",
        "e2e4 e7e5 g1f3 g8f6 f3e5 d7d6 e5f3 f6e4 d2d4|Petrov's Defence|Russische Verteidigung", "e2e4 e7e5 g1f3 d7d6 d2d4 e5d4 f3d4 g8f6|Philidor Defence|Philidor-Verteidigung",
        "e2e4 e7e5 b1c3 g8f6 f2f4 d7d5|Vienna Game|Wiener Partie", "e2e4 e7e5 f2f4 e5f4 g1f3 g7g5|King's Gambit|Königsgambit",
        "e2e4 e7e5 f1c4 g8f6 d2d3 c7c6|Bishop's Opening|Läuferspiel", "e2e4 e7e5 d2d4 e5d4 d1d4 b8c6 d4e3|Centre Game|Mittelgambit",
        "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 a7a6|Sicilian, Najdorf|Sizilianisch, Najdorf", "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4 f3d4 g8f6 b1c3 g7g6|Sicilian, Dragon|Sizilianisch, Drachen",
        "e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 d7d6|Sicilian, Classical|Sizilianisch, Klassisch", "e2e4 c7c5 g1f3 b8c6 d2d4 c5d4 f3d4 g8f6 b1c3 e7e5|Sicilian, Sveshnikov|Sizilianisch, Sweschnikow",
        "e2e4 c7c5 g1f3 e7e6 d2d4 c5d4 f3d4 b8c6|Sicilian, Taimanov|Sizilianisch, Taimanow", "e2e4 c7c5 c2c3 g8f6 e4e5 f6d5 d2d4|Sicilian, Alapin|Sizilianisch, Alapin",
        "e2e4 c7c5 b1c3 b8c6 g2g3 g7g6 f1g2 f8g7|Closed Sicilian|Geschlossenes Sizilianisch",
        "e2e4 e7e6 d2d4 d7d5 e4e5 c7c5 c2c3 b8c6 g1f3|French, Advance|Französisch, Vorstoß", "e2e4 e7e6 d2d4 d7d5 b1c3 f8b4 e4e5 c7c5|French, Winawer|Französisch, Winawer",
        "e2e4 e7e6 d2d4 d7d5 b1c3 g8f6 c1g5 f8e7|French, Classical|Französisch, Klassisch", "e2e4 e7e6 d2d4 d7d5 b1d2 g8f6 e4e5 f6d7|French, Tarrasch|Französisch, Tarrasch",
        "e2e4 e7e6 d2d4 d7d5 e4d5 e6d5 g1f3|French, Exchange|Französisch, Abtausch",
        "e2e4 c7c6 d2d4 d7d5 b1c3 d5e4 c3e4 c8f5 e4g3 f5g6|Caro-Kann, Classical|Caro-Kann, Klassisch", "e2e4 c7c6 d2d4 d7d5 e4e5 c8f5 g1f3 e7e6|Caro-Kann, Advance|Caro-Kann, Vorstoß",
        "e2e4 c7c6 d2d4 d7d5 e4d5 c6d5 f1d3|Caro-Kann, Exchange|Caro-Kann, Abtausch",
        "e2e4 d7d5 e4d5 d8d5 b1c3 d5a5 d2d4 g8f6|Scandinavian Defence|Skandinavische Verteidigung", "e2e4 g8f6 e4e5 f6d5 d2d4 d7d6 g1f3|Alekhine's Defence|Aljechin-Verteidigung",
        "e2e4 d7d6 d2d4 g8f6 b1c3 g7g6 g1f3 f8g7|Pirc Defence|Pirc-Verteidigung", "e2e4 g7g6 d2d4 f8g7 b1c3 d7d6|Modern Defence|Moderne Verteidigung",
        "d2d4 d7d5 c2c4 e7e6 b1c3 g8f6 c1g5 f8e7 e2e3 e8g8|Queen's Gambit Declined|Abgelehntes Damengambit", "d2d4 d7d5 c2c4 d5c4 g1f3 g8f6 e2e3 e7e6 f1c4|Queen's Gambit Accepted|Angenommenes Damengambit",
        "d2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 d5c4 a2a4|Slav Defence|Slawische Verteidigung", "d2d4 d7d5 c2c4 c7c6 g1f3 g8f6 b1c3 e7e6 e2e3|Semi-Slav Defence|Halbslawische Verteidigung",
        "d2d4 d7d5 c1f4 g8f6 e2e3 c7c5 c2c3 b8c6 g1f3|London System|Londoner System", "d2d4 g8f6 c1f4 d7d5 e2e3|London System|Londoner System",
        "d2d4 g8f6 c2c4 g7g6 b1c3 f8g7 e2e4 d7d6 g1f3 e8g8|King's Indian Defence|Königsindische Verteidigung", "d2d4 g8f6 c2c4 g7g6 b1c3 d7d5 c4d5 f6d5 e2e4 d5c3 b2c3|Grünfeld Defence|Grünfeld-Verteidigung",
        "d2d4 g8f6 c2c4 e7e6 b1c3 f8b4 e2e3 e8g8|Nimzo-Indian Defence|Nimzoindische Verteidigung", "d2d4 g8f6 c2c4 e7e6 g1f3 b7b6 g2g3 c8b7|Queen's Indian Defence|Damenindische Verteidigung",
        "d2d4 g8f6 c2c4 e7e6 g2g3 d7d5 f1g2 f8e7 g1f3|Catalan Opening|Katalanische Eröffnung", "d2d4 g8f6 c2c4 c7c5 d4d5 e7e6 b1c3 e6d5 c4d5 d7d6|Benoni Defence|Benoni-Verteidigung",
        "d2d4 f7f5 g2g3 g8f6 f1g2 e7e6 g1f3|Dutch Defence|Holländische Verteidigung",
        "c2c4 e7e5 b1c3 g8f6 g1f3 b8c6 g2g3|English, Four Knights|Englisch, Vierspringer", "c2c4 c7c5 g1f3 g8f6 b1c3 b8c6|English, Symmetrical|Englisch, Symmetrisch",
        "g1f3 d7d5 c2c4 e7e6 g2g3 g8f6 f1g2|Réti Opening|Réti-Eröffnung", "g1f3 d7d5 g2g3 g8f6 f1g2 e7e6 e1g1|King's Indian Attack|Königsindischer Angriff",
        "f2f4 d7d5 g1f3 g8f6 e2e3 g7g6|Bird's Opening|Bird-Eröffnung"};

    static String uci(int move) { return ChessRules.name(ChessRules.from(move)) + ChessRules.name(ChessRules.to(move)); }

    /** The game so far as text, the way the lines are written. */
    static String played(ChessRules board) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < board.ply; i++) { if (i > 0) out.append(' '); out.append(uci(board.moveAt(i))); }
        return out.toString();
    }

    private static boolean starts(String text, String prefix) { return text.equals(prefix) || text.startsWith(prefix + " "); }

    /** A move from a line that fits the game so far, or 0 when she has to think for herself. */
    static int move(ChessRules board, Random random) {
        if (board.ply > 0 && !board.startedNormally()) return 0;
        String so = played(board); List<String> next = new ArrayList<>();
        for (String line : LINES) {
            String moves = line.substring(0, line.indexOf('|'));
            if (so.isEmpty() ? true : starts(moves, so) && moves.length() > so.length()) next.add(so.isEmpty() ? moves.split(" ")[0] : moves.substring(so.length() + 1).split(" ")[0]);
        }
        if (next.isEmpty()) return 0;
        String pick = next.get(random.nextInt(next.size()));
        int from = (pick.charAt(0) - 'a') + (pick.charAt(1) - '1') * 8, to = (pick.charAt(2) - 'a') + (pick.charAt(3) - '1') * 8;
        return board.find(from, to, 0);
    }

    static String name(ChessRules board) { return name(board, Lang.german()); }
    /** The name of the opening on the board, or "" when the game began with something she has no name for. */
    static String name(ChessRules board, boolean german) {
        if (board.ply == 0 || !board.startedNormally()) return "";
        String so = played(board), best = ""; int length = -1;
        for (String line : LINES) {
            int bar = line.indexOf('|'); String moves = line.substring(0, bar);
            if (starts(so, moves) && moves.length() > length) { length = moves.length(); String[] names = line.substring(bar + 1).split("\\|"); best = german ? names[1] : names[0]; }
        }
        return best;
    }

    /** Update 60: every opening name once, as {English, German}, in the order of the table. */
    static java.util.List<String[]> names() {
        java.util.List<String[]> out = new ArrayList<>(); java.util.Set<String> seen = new java.util.HashSet<>();
        for (String line : LINES) { String[] part = line.split("\\|"); if (seen.add(part[1])) out.add(new String[]{part[1], part[2]}); }
        return out;
    }
}
