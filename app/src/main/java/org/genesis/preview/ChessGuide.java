package org.genesis.preview;

import java.util.List;

/**
 * Update 62: the text and the pictures of the chess rules page. Plain Java, so the positions are checked by tests.
 * Each page: piece letter (or ""), English title, German title, English text, German text, position (FEN or ""),
 * squares whose legal moves get dots (or ""), arrows as from-to pairs (or "").
 */
final class ChessGuide {
    private ChessGuide() {}
    private static final String ALONE = "8/7k/8/8/3%s4/8/8/7K w - - 0 1";

    static final String[][] PAGES = {
        {"", "The board", "Das Brett", "64 squares, 8 by 8. Each player has a light square in the right-hand corner. Rows are numbered 1 to 8, columns are named a to h, so every square has a name such as e4. Each side starts with 16 pieces: 8 pawns, 2 rooks, 2 knights, 2 bishops, a queen and a king. The queen starts on a square of her own colour.",
            "64 Felder, 8 mal 8. Jeder Spieler hat rechts unten ein helles Feld. Die Reihen heißen 1 bis 8, die Linien a bis h, so hat jedes Feld einen Namen wie e4. Jede Seite beginnt mit 16 Figuren: 8 Bauern, 2 Türme, 2 Springer, 2 Läufer, eine Dame und ein König. Die Dame steht am Anfang auf einem Feld ihrer eigenen Farbe.", ChessRules.START, "", ""},
        {"", "The goal", "Das Ziel", "Attack the other king so that it cannot escape. That is checkmate, and the game is won. White (the Attacker) moves first, then the players take turns. You must move on your turn; passing is not allowed. A king is never actually captured.",
            "Greife den anderen König so an, dass er nicht entkommen kann. Das ist Schachmatt, und die Partie ist gewonnen. Weiß (der Angreifer) zieht zuerst, dann wird abwechselnd gezogen. Wer am Zug ist, muss ziehen; aussetzen gibt es nicht. Ein König wird nie wirklich geschlagen.", "", "", ""},
        {"K", "King", "König", "One square in any direction. It may never move onto a square that an enemy piece attacks, and the two kings may never stand next to each other. Worth the whole game.",
            "Ein Feld in jede Richtung. Er darf nie auf ein Feld ziehen, das eine gegnerische Figur angreift, und die zwei Könige dürfen nie nebeneinander stehen. Er ist die ganze Partie wert.", "8/7k/8/8/3K4/8/8/8 w - - 0 1", "d4", ""},
        {"Q", "Queen", "Dame", "Any number of squares straight or diagonally, until something is in the way. She cannot jump. The strongest piece, worth about 9 pawns.",
            "Beliebig weit gerade oder schräg, bis etwas im Weg steht. Sie kann nicht springen. Die stärkste Figur, etwa 9 Bauern wert.", String.format(ALONE, "Q"), "d4", ""},
        {"R", "Rook", "Turm", "Any number of squares straight: forward, back, left or right. It cannot jump. Worth about 5 pawns. Rooks are strong on open lines and take part in castling.",
            "Beliebig weit gerade: vor, zurück, links oder rechts. Er kann nicht springen. Etwa 5 Bauern wert. Türme sind auf offenen Linien stark und nehmen an der Rochade teil.", String.format(ALONE, "R"), "d4", ""},
        {"B", "Bishop", "Läufer", "Any number of squares diagonally. It cannot jump and always stays on squares of one colour, so each side has one bishop for light and one for dark squares. Worth about 3 pawns.",
            "Beliebig weit schräg. Er kann nicht springen und bleibt immer auf Feldern einer Farbe, darum hat jede Seite einen Läufer für helle und einen für dunkle Felder. Etwa 3 Bauern wert.", String.format(ALONE, "B"), "d4", ""},
        {"N", "Knight", "Springer", "Two squares straight and one to the side, like an L. It is the only piece that jumps over others. It always lands on a square of the other colour. Worth about 3 pawns.",
            "Zwei Felder gerade und eins zur Seite, wie ein L. Er ist die einzige Figur, die über andere springt. Er landet immer auf einem Feld der anderen Farbe. Etwa 3 Bauern wert.", String.format(ALONE, "N"), "d4", ""},
        {"P", "Pawn", "Bauer", "One square straight forward, if that square is empty. From its start square it may go two, if both are empty. It captures differently from how it moves: one square diagonally forward. It never moves or captures backwards. In the picture the lower pawn may go one or two squares; the upper one may go forward or capture left or right.",
            "Ein Feld gerade vorwärts, wenn dieses Feld frei ist. Von seinem Startfeld darf er zwei gehen, wenn beide frei sind. Er schlägt anders als er zieht: ein Feld schräg vorwärts. Er zieht und schlägt nie rückwärts. Im Bild darf der untere Bauer ein oder zwei Felder gehen; der obere darf vorwärts oder links oder rechts schlagen.", "8/7k/8/2p1p3/3P4/8/4P3/7K w - - 0 1", "d4 e2", ""},
        {"", "Capturing", "Schlagen", "Move onto a square with an enemy piece: that piece leaves the board and yours takes its place. You never have to capture. You cannot capture your own pieces.",
            "Ziehe auf ein Feld mit einer gegnerischen Figur: Diese Figur verlässt das Brett und deine nimmt ihren Platz ein. Schlagen ist nie Pflicht. Eigene Figuren kann man nicht schlagen.", "8/7k/8/8/2n5/8/4B3/7K w - - 0 1", "", "e2c4"},
        {"", "Check", "Schach", "Your king is attacked. You must end it at once, in one of three ways: move the king to a safe square, capture the attacker, or put a piece in between (not possible against a knight). A move that leaves your own king in check is not allowed.",
            "Dein König ist angegriffen. Du musst das sofort beenden, auf eine von drei Arten: den König auf ein sicheres Feld ziehen, den Angreifer schlagen oder eine Figur dazwischen stellen (gegen einen Springer nicht möglich). Ein Zug, der den eigenen König im Schach lässt, ist nicht erlaubt.", "4k3/8/8/8/8/8/8/4R2K b - - 0 1", "", "e1e8"},
        {"", "Checkmate", "Schachmatt", "The king is in check and none of the three ways out works. The game ends at once; the side that gave mate wins. In the picture the black king is attacked by the rook and its own pawns block every escape.",
            "Der König steht im Schach und keiner der drei Auswege geht. Die Partie endet sofort; wer mattgesetzt hat, gewinnt. Im Bild greift der Turm den schwarzen König an, und seine eigenen Bauern versperren jede Flucht.", "R5k1/5ppp/8/8/8/8/8/7K b - - 0 1", "", "a8g8"},
        {"", "Stalemate", "Patt", "The player to move is not in check but has no legal move at all. The game is a draw. Watch out for it when you are far ahead: in the picture Black is to move and cannot move anywhere.",
            "Der Spieler am Zug steht nicht im Schach, hat aber gar keinen erlaubten Zug. Die Partie ist remis. Achte darauf, wenn du weit vorn liegst: Im Bild ist Schwarz am Zug und kann nirgendwohin.", "k7/8/1QK5/8/8/8/8/8 b - - 0 1", "", ""},
        {"", "Castling", "Rochade", "The only move with two pieces: the king goes two squares toward a rook, and that rook jumps to the other side of the king. Short castling is toward the near rook, long castling toward the far one. Allowed only if: the king has not moved yet; that rook has not moved yet; no piece stands between them; the king is not in check; and the king does not cross or land on an attacked square. The rook may be attacked. In Gen: pick up the king or the rook and tap the gold mark.",
            "Der einzige Zug mit zwei Figuren: Der König geht zwei Felder zu einem Turm, und dieser Turm springt auf die andere Seite des Königs. Kurze Rochade geht zum nahen Turm, lange zum fernen. Erlaubt nur, wenn: der König noch nicht gezogen hat; dieser Turm noch nicht gezogen hat; keine Figur dazwischen steht; der König nicht im Schach steht; und der König kein angegriffenes Feld überquert oder betritt. Der Turm darf angegriffen sein. In Gen: König oder Turm aufnehmen und die goldene Markierung antippen.", "4k3/8/8/8/8/8/8/R3K2R w KQ - 0 1", "", "e1g1 h1f1 e1c1 a1d1"},
        {"", "En passant", "En passant", "A special pawn capture. If an enemy pawn moves two squares from its start and lands right beside your pawn, you may capture it as if it had moved only one square: your pawn goes diagonally to the square it passed, and the enemy pawn is removed. Only on the very next move; after that the chance is gone.",
            "Ein besonderer Bauernschlag. Zieht ein gegnerischer Bauer von seinem Startfeld zwei Felder und landet direkt neben deinem Bauern, darfst du ihn schlagen, als wäre er nur ein Feld gezogen: Dein Bauer geht schräg auf das übersprungene Feld, und der gegnerische Bauer wird entfernt. Nur im direkt folgenden Zug; danach ist die Chance vorbei.", "4k3/8/8/3pP3/8/8/8/4K3 w - d6 0 1", "", "d7d5 e5d6"},
        {"", "Promotion", "Umwandlung", "A pawn that reaches the last row must become a queen, rook, bishop or knight of its own colour. You choose; almost always the queen is best. You may have several queens. A knight is sometimes better because it can give a check the queen cannot.",
            "Ein Bauer, der die letzte Reihe erreicht, muss zu Dame, Turm, Läufer oder Springer der eigenen Farbe werden. Du wählst; fast immer ist die Dame am besten. Mehrere Damen sind erlaubt. Ein Springer ist manchmal besser, weil er ein Schach geben kann, das die Dame nicht kann.", "8/4P2k/8/8/8/8/8/7K w - - 0 1", "", "e7e8"},
        {"", "Draws", "Remis", "Nobody wins when: it is stalemate; the same position with the same player to move comes three times; 50 moves by each side pass without a capture or a pawn move; or neither side has enough pieces left to give mate (king against king, or king with one bishop or one knight against a king, as in the picture).",
            "Niemand gewinnt, wenn: es Patt ist; dieselbe Stellung mit demselben Spieler am Zug dreimal entsteht; 50 Züge jeder Seite ohne Schlagen und ohne Bauernzug vergehen; oder keine Seite mehr genug Figuren zum Mattsetzen hat (König gegen König, oder König mit einem Läufer oder einem Springer gegen König, wie im Bild).", "8/7k/8/8/8/8/8/6NK w - - 0 1", "", ""},
        {"", "What the pieces are worth", "Was die Figuren wert sind", "A rough guide for trades: pawn 1, knight 3, bishop 3, rook 5, queen 9. The king has no number, because losing it loses the game. Giving a rook for a bishop or knight usually loses 2 points. The numbers are a help, not a rule: a well-placed piece is worth more.",
            "Eine grobe Hilfe beim Tauschen: Bauer 1, Springer 3, Läufer 3, Turm 5, Dame 9. Der König hat keine Zahl, denn ihn zu verlieren verliert die Partie. Einen Turm für Läufer oder Springer zu geben kostet meist 2 Punkte. Die Zahlen sind eine Hilfe, keine Regel: Eine gut stehende Figur ist mehr wert.", "", "", ""},
        {"", "Reading the move list", "Die Zugliste lesen", "Each move names the piece and the square it goes to. K king, Q queen, R rook, B bishop, N knight; a pawn has no letter. Nf3: a knight goes to f3. e4: a pawn goes to e4. x means captures (Bxc4). + means check, # means checkmate. O-O is short castling, O-O-O long castling. =Q means the pawn became a queen.",
            "Jeder Zug nennt die Figur und das Zielfeld. K König, Q Dame, R Turm, B Läufer, N Springer; ein Bauer hat keinen Buchstaben. Nf3: Ein Springer geht nach f3. e4: Ein Bauer geht nach e4. x heißt schlägt (Bxc4). + heißt Schach, # heißt Schachmatt. O-O ist die kurze Rochade, O-O-O die lange. =Q heißt, der Bauer wurde zur Dame.", "", "", ""},
        {"", "A good start", "Ein guter Anfang", "Four simple ideas for the first ten moves: put a pawn or two in the centre; bring out knights and bishops before the queen; castle early so the king is safe; do not move the same piece twice without a reason. Before every move, ask: what does the other side threaten?",
            "Vier einfache Ideen für die ersten zehn Züge: ein oder zwei Bauern ins Zentrum; Springer und Läufer vor der Dame entwickeln; früh rochieren, damit der König sicher steht; dieselbe Figur nicht ohne Grund zweimal ziehen. Frage vor jedem Zug: Was droht die andere Seite?", "", "", ""},
        {"", "Clean games", "Saubere Partien", "Only clean games count. If you use Take back or Hint even once, the game is still played to the end, but it is not counted: no win, loss or draw in your score, no change of your Elo, and no achievement. Games you only look at again, and puzzles, never change the score either. The score itself is shown on the chess start page.",
            "Nur saubere Partien zählen. Wenn du auch nur einmal Zurück oder Tipp benutzt, wird die Partie zu Ende gespielt, aber nicht gezählt: kein Sieg, keine Niederlage und kein Remis im Stand, keine Änderung deiner Elo und kein Erfolg. Partien, die du nur noch einmal ansiehst, und Rätsel ändern den Stand ebenfalls nie. Der Stand steht auf der Schach-Startseite.", ChessRules.START, "", ""},
        {"", "Playing in Gen", "Spielen in Gen", "Tap a piece and then a marked square, or drag the piece there. Gold marks show special moves. Attacker plays White and moves first; Defender plays Black. Take back undoes your last move, Hint shows a good move. A game counts for your score, your Elo and the achievements only if you used neither. After a game, Analysis shows your best moves and mistakes. The Elo numbers are estimates.",
            "Tippe eine Figur und dann ein markiertes Feld an, oder ziehe die Figur dorthin. Goldene Markierungen zeigen Sonderzüge. Der Angreifer spielt Weiß und zieht zuerst; der Verteidiger spielt Schwarz. „Zurück“ nimmt deinen letzten Zug zurück, „Tipp“ zeigt einen guten Zug. Eine Partie zählt nur dann für Stand, Elo und Erfolge, wenn du keins von beiden benutzt hast. Nach der Partie zeigt die Analyse deine besten Züge und Fehler. Die Elo-Zahlen sind Schätzungen.", "", "", ""},
    };

    static int square(String name) { return (name.charAt(0) - 'a') + (name.charAt(1) - '1') * 8; }

    /** The squares the pieces on the given squares may legally move to. */
    static int[] dots(String fen, String from) {
        if (from.isEmpty()) return new int[0];
        ChessRules b = new ChessRules(); b.set(fen); List<Integer> all = b.legalList(); int[] out = new int[all.size()]; int n = 0;
        for (String name : from.split(" ")) { int s = square(name); for (int m : all) if (ChessRules.from(m) == s) out[n++] = ChessRules.to(m); }
        return java.util.Arrays.copyOf(out, n);
    }

    /**
     * Update 78: the search in the rules and in the achievements. Every word of the question has to be in the text; capitals, accents and ß do not matter.
     * Gives null when a word is missing, otherwise the first and the last-plus-one letter of every place in the text, so that it can be marked.
     */
    static int[] find(String text, String question) {
        StringBuilder plain = new StringBuilder(), words = new StringBuilder(); int[] from = new int[text.length() * 3 + 1];      // from[i]: the letter of the text that plain letter i stands for; none becomes more than three
        for (int i = 0; i < text.length(); i++) { int n = plain.length(); plain(text.charAt(i), plain); while (n < plain.length()) from[n++] = i; }
        for (int i = 0; i < question.length(); i++) plain(question.charAt(i), words);
        int[] out = new int[16]; int n = 0; String all = words.toString().trim().replaceAll("\\s+", " ");
        for (String word : plain.indexOf(all) >= 0 ? new String[]{all} : all.split(" ")) {      // words that stand together are one place
            if (word.isEmpty()) continue;
            int at = plain.indexOf(word); if (at < 0) return null;
            for (; at >= 0; at = plain.indexOf(word, at + word.length())) { if (n == out.length) out = java.util.Arrays.copyOf(out, n * 2); out[n++] = from[at]; out[n++] = from[at + word.length() - 1] + 1; }
        }
        return java.util.Arrays.copyOf(out, n);
    }
    private static void plain(char c, StringBuilder out) {
        if (c < 128) { out.append(c >= 'A' && c <= 'Z' ? (char) (c + 32) : c); return; }
        if (c == 'ß' || c == 'ẞ') { out.append("ss"); return; }
        for (char d : java.text.Normalizer.normalize(String.valueOf(c), java.text.Normalizer.Form.NFD).toCharArray()) if (Character.getType(d) != Character.NON_SPACING_MARK) out.append(Character.toLowerCase(d));
    }

    /** Arrows as from | to << 6. */
    static int[] arrows(String text) {
        if (text.isEmpty()) return new int[0];
        String[] parts = text.split(" "); int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) out[i] = square(parts[i].substring(0, 2)) | square(parts[i].substring(2, 4)) << 6;
        return out;
    }
}
