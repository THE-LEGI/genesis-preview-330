package org.genesis.preview;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Update 60: the 250 chess achievements, from very easy to very hard. Each one is a plain rule: a number she
 * counts (games, wins, captures, openings played, puzzles solved …) has to reach a mark. The numbers are
 * counted from the games themselves, move by move, so nothing can be claimed that did not happen.
 * No timers, no daily pressure, nothing is ever taken away. Plain Java, tested on the host.
 */
final class ChessAwards {
    private ChessAwards() {}
    static final class Award { String id, stat, en, de, textEn, textDe; int need; String name() { return Lang.german() ? de : en; } String text() { return Lang.german() ? textDe : textEn; } }
    static final List<Award> ALL = new ArrayList<>();
    /** Update 60: her Elo setting falls into five ranges; scores and some achievements are kept per range. */
    static final String[] RANGE = {"", "200–549", "550–849", "850–1149", "1150–1399", "1400–1500"};
    static int band(int elo) { return elo < 550 ? 1 : elo < 850 ? 2 : elo < 1150 ? 3 : elo < 1400 ? 4 : 5; }
    private static final String[] ROMAN = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};

    private static void one(String stat, int need, String en, String de, String textEn, String textDe) {
        Award a = new Award(); a.id = stat + "#" + need; a.stat = stat; a.need = need; a.en = en; a.de = de; a.textEn = textEn; a.textDe = textDe; ALL.add(a);
    }
    /** A ladder: the same thing more and more often. # in the text stands for the number. */
    private static void ladder(String stat, String en, String de, String textEn, String textDe, int... needs) {
        for (int i = 0; i < needs.length; i++) one(stat, needs[i], needs.length == 1 ? en : en + " " + ROMAN[i], needs.length == 1 ? de : de + " " + ROMAN[i], count(textEn, needs[i], false), count(textDe, needs[i], true));
    }
    /** Puts the number into the sentence; with 1 the sentence is turned into the singular. */
    private static String count(String text, int need, boolean german) {
        String out = text.replace("#", String.valueOf(need)); if (need != 1) return out;
        String[][] one = german ? new String[][]{{"1 Partien", "eine Partie"}, {"1 mal", "einmal"}, {"1 verschiedene Eröffnungen", "eine Eröffnung"}, {"1 Revanchen", "eine Revanche"}, {"1 Bauern", "einen Bauern"}, {"1 Rätsel", "ein Rätsel"}}
            : new String[][]{{"1 games", "a game"}, {"1 times", "once"}, {"1 different openings", "an opening"}, {"1 rematches", "a rematch"}, {"1 pawns", "a pawn"}, {"1 puzzles", "a puzzle"}};
        for (String[] pair : one) out = out.replace(pair[0], pair[1]);
        return out;
    }

    static {
        // --- playing and winning
        ladder("games", "Player", "Spieler", "Finish # games.", "Beende # Partien.", 1, 5, 10, 25, 50, 100, 250, 500);
        ladder("wins", "Winner", "Sieger", "Win # games.", "Gewinne # Partien.", 1, 5, 10, 25, 50, 100, 250, 500);
        String[] lvEn = {"Beginner's Bane", "Easy Does It", "Middle Ground", "Strong Stuff", "Giant Slayer"}, lvDe = {"Anfängerschreck", "Leichtes Spiel", "Goldene Mitte", "Starkes Stück", "Riesentöter"};
        for (int l = 1; l <= 5; l++) ladder("win.L" + l, lvEn[l - 1], lvDe[l - 1], "Win # games while her Elo is set to " + RANGE[l] + ".", "Gewinne # Partien, während ihre Elo auf " + RANGE[l] + " steht.", 1, 5, 25);
        ladder("win.L5", "Legend", "Legende", "Win # games while her Elo is set to " + RANGE[5] + ".", "Gewinne # Partien, während ihre Elo auf " + RANGE[5] + " steht.", 50, 100);
        ladder("best.winstreak", "On a Roll", "Lauf", "Win # games in a row.", "Gewinne # Partien in Folge.", 2, 3, 5, 10);
        one("best.lossstreak", 2, "Bad Day", "Schlechter Tag", "Lose twice in a row.", "Verliere zweimal in Folge.");
        one("best.lossstreak", 5, "Never Give Up", "Niemals aufgeben", "Lose five times in a row and keep playing.", "Verliere fünfmal in Folge und spiele trotzdem weiter.");
        ladder("draws", "Peacemaker", "Friedensstifter", "Draw # games.", "Spiele # Partien remis.", 1, 5, 25);
        ladder("wins.white", "White Knight", "Weißer Ritter", "Win # games with White.", "Gewinne # Partien mit Weiß.", 1, 10, 50);
        ladder("wins.black", "Dark Horse", "Dunkles Pferd", "Win # games with Black.", "Gewinne # Partien mit Schwarz.", 1, 10, 50);
        ladder("moves", "Mover", "Zieher", "Make # moves.", "Mache # Züge.", 100, 1000);
        one("loss.L1", 1, "Humbled", "Demut", "Lose a game while her Elo is set to " + RANGE[1] + ".", "Verliere eine Partie, während ihre Elo auf " + RANGE[1] + " steht.");
        // --- on the board
        ladder("captures", "Hunter", "Jäger", "Capture # pieces.", "Schlage # Figuren.", 10, 100, 500, 1000);
        ladder("cap.P", "Pawn Eater", "Bauernfresser", "Capture # pawns.", "Schlage # Bauern.", 50);
        ladder("cap.N", "Horse Tamer", "Pferdebändiger", "Capture # knights.", "Schlage # Springer.", 10, 50);
        ladder("cap.B", "Bishop Hunter", "Läuferjäger", "Capture # bishops.", "Schlage # Läufer.", 10, 50);
        ladder("cap.R", "Tower Breaker", "Turmbrecher", "Capture # rooks.", "Schlage # Türme.", 10, 50);
        ladder("cap.Q", "Queen Hunter", "Damenjäger", "Capture # queens.", "Schlage # Damen.", 5, 25, 100);
        ladder("checks", "Check!", "Schach!", "Give check # times.", "Gib # mal Schach.", 10, 100, 500);
        ladder("castle.short", "Safe House", "Sicheres Haus", "Castle short # times.", "Rochiere # mal kurz.", 1, 10);
        ladder("castle.long", "Long Way Home", "Langer Heimweg", "Castle long # times.", "Rochiere # mal lang.", 1, 10);
        ladder("ep", "In Passing", "Im Vorbeigehen", "Capture en passant # times.", "Schlage # mal en passant.", 1, 5, 25);
        ladder("promo", "Promotion", "Beförderung", "Promote # pawns.", "Wandle # Bauern um.", 1, 10, 50);
        one("promo.N", 1, "Surprise Horse", "Überraschungspferd", "Promote a pawn to a knight.", "Wandle einen Bauern in einen Springer um.");
        one("promo.R", 1, "Modest Tower", "Bescheidener Turm", "Promote a pawn to a rook.", "Wandle einen Bauern in einen Turm um.");
        one("promo.B", 1, "Humble Bishop", "Demütiger Läufer", "Promote a pawn to a bishop.", "Wandle einen Bauern in einen Läufer um.");
        one("capQ.P", 1, "David and Goliath", "David und Goliath", "Capture a queen with a pawn.", "Schlage eine Dame mit einem Bauern.");
        one("capQ.N", 1, "Royal Fork", "Königliche Gabel", "Capture a queen with a knight.", "Schlage eine Dame mit einem Springer.");
        one("capQ.K", 1, "The King Bites", "Der König beißt", "Capture a queen with your king.", "Schlage eine Dame mit deinem König.");
        // --- how the game was won
        one("mate.P", 1, "Small but Deadly", "Klein, aber tödlich", "Checkmate with a pawn.", "Setze mit einem Bauern matt.");
        one("mate.N", 1, "Knight's Kiss", "Springerkuss", "Checkmate with a knight.", "Setze mit einem Springer matt.");
        one("mate.B", 1, "Sniper", "Scharfschütze", "Checkmate with a bishop.", "Setze mit einem Läufer matt.");
        one("mate.K", 1, "King's Reveal", "Königszug", "Checkmate with a king move.", "Setze mit einem Königszug matt.");
        ladder("mate.R", "Rook Roller", "Turmwalze", "Checkmate with a rook # times.", "Setze # mal mit einem Turm matt.", 1, 10, 50);
        ladder("mate.Q", "Queen's Verdict", "Damenurteil", "Checkmate with the queen # times.", "Setze # mal mit der Dame matt.", 1, 10, 50);
        one("mate.castle", 1, "Castled Out", "Mattrochade", "Checkmate by castling.", "Setze durch eine Rochade matt.");
        one("mate.ep", 1, "Passing Shot", "Vorbeimatt", "Checkmate by capturing en passant.", "Setze durch Schlagen en passant matt.");
        one("mate.promo", 1, "Crowning Blow", "Krönender Schlag", "Checkmate by promoting a pawn.", "Setze durch eine Umwandlung matt.");
        one("fast.4", 1, "Scholar", "Schäfer", "Win in 4 moves or fewer.", "Gewinne in höchstens 4 Zügen.");
        one("fast.10", 1, "Lightning", "Blitz", "Win in 10 moves or fewer.", "Gewinne in höchstens 10 Zügen.");
        one("fast.20", 1, "Quick Work", "Kurzer Prozess", "Win in 20 moves or fewer.", "Gewinne in höchstens 20 Zügen.");
        one("fast.30", 1, "No Time Wasted", "Keine Zeit verloren", "Win in 30 moves or fewer.", "Gewinne in höchstens 30 Zügen.");
        one("long.60", 1, "Marathon", "Marathon", "Finish a game of 60 moves or more.", "Beende eine Partie mit 60 Zügen oder mehr.");
        one("long.100", 1, "Ultra Marathon", "Ultramarathon", "Finish a game of 100 moves or more.", "Beende eine Partie mit 100 Zügen oder mehr.");
        one("flawless", 1, "Untouchable", "Unberührbar", "Win without losing a single piece or pawn.", "Gewinne, ohne eine einzige Figur oder einen Bauern zu verlieren.");
        one("nopiece", 1, "Bodyguard", "Leibwächter", "Win without losing a piece (pawns may fall).", "Gewinne, ohne eine Figur zu verlieren (Bauern dürfen fallen).");
        one("comeback", 1, "Comeback", "Comeback", "Win after losing your queen.", "Gewinne, nachdem du deine Dame verloren hast.");
        one("pawnsking", 1, "Farmers' Revolt", "Bauernaufstand", "Win while moving only pawns and the king.", "Gewinne und ziehe dabei nur Bauern und den König.");
        one("onepawn", 1, "One-Man Army", "Ein-Mann-Armee", "Win while moving only one pawn and the king.", "Gewinne und ziehe dabei nur einen Bauern und den König.");
        ladder("best.kingkills", "Killing Spree", "Blutrausch", "Capture # pieces with your king in one game.", "Schlage in einer Partie # Figuren mit deinem König.", 2, 3, 5);
        one("kingonly", 1, "Royal Duty", "Königspflicht", "Win a game in which only your king captured.", "Gewinne eine Partie, in der nur dein König geschlagen hat.");
        one("nocastle", 1, "Open Air", "Frischluft", "Win without castling.", "Gewinne ohne Rochade.");
        one("noqueenmove", 1, "Sleeping Beauty", "Dornröschen", "Win without moving your queen.", "Gewinne, ohne deine Dame zu ziehen.");
        one("allpawns", 1, "Full House", "Volles Haus", "Win with all eight pawns still on the board.", "Gewinne mit allen acht Bauern auf dem Brett.");
        one("pacifist", 1, "Pacifist", "Pazifist", "Win without capturing anything.", "Gewinne, ohne etwas zu schlagen.");
        one("sweep", 1, "Clean Sweep", "Kahlschlag", "Win when the other side has only the king left.", "Gewinne, wenn der Gegner nur noch den König hat.");
        ladder("best.caprun", "Rampage", "Amoklauf", "Capture on # of your moves in a row.", "Schlage in # deiner Züge hintereinander.", 3, 5);
        ladder("best.promos", "Pawn Factory", "Bauernfabrik", "Promote # pawns in one game.", "Wandle in einer Partie # Bauern um.", 2, 3);
        ladder("best.queens", "Queens' Club", "Damenclub", "Have # queens on the board at once.", "Habe # Damen gleichzeitig auf dem Brett.", 2, 3);
        one("best.checks", 10, "Pest", "Nervensäge", "Give check 10 times in one game.", "Gib in einer Partie 10 mal Schach.");
        one("best.ep", 2, "Twice in Passing", "Doppelt vorbei", "Capture en passant twice in one game.", "Schlage in einer Partie zweimal en passant.");
        one("draw.stalemate", 1, "Nowhere to Go", "Kein Ausweg", "Finish a game in stalemate.", "Beende eine Partie mit Patt.");
        one("draw.repeat", 1, "Déjà Vu", "Déjà-vu", "Draw by the same position three times.", "Remis durch dreimal dieselbe Stellung.");
        one("draw.fifty", 1, "Patience", "Geduld", "Draw by the fifty-move rule.", "Remis durch die 50-Züge-Regel.");
        one("draw.material", 1, "Empty Board", "Leeres Brett", "Draw because nobody can mate any more.", "Remis, weil niemand mehr mattsetzen kann.");
        // --- openings
        ladder("openings", "Explorer", "Entdecker", "Play # different openings.", "Spiele # verschiedene Eröffnungen.", 1, 5, 10, 25, 50);
        List<String[]> names = ChessBook.names();
        one("openings", names.size(), "Opening Master", "Eröffnungsmeister", "Play every opening she knows.", "Spiele jede Eröffnung, die sie kennt.");
        for (String[] n : names) one("open:" + n[0], 1, n[0], n[1], "Play a game with the " + n[0] + ".", "Spiele eine Partie mit: " + n[1] + ".");
        // --- learning
        ladder("analyses", "Student", "Schüler", "Let her analyse # games.", "Lass sie # Partien analysieren.", 1, 10, 50);
        one("acc.70", 1, "Solid", "Solide", "Win a game with 70 % accuracy or more.", "Gewinne eine Partie mit mindestens 70 % Genauigkeit.");
        one("acc.80", 1, "Sharp", "Scharf", "Win a game with 80 % accuracy or more.", "Gewinne eine Partie mit mindestens 80 % Genauigkeit.");
        one("acc.90", 1, "Precise", "Präzise", "Win a game with 90 % accuracy or more.", "Gewinne eine Partie mit mindestens 90 % Genauigkeit.");
        one("acc.95", 1, "Machine", "Maschine", "Win a game with 95 % accuracy or more.", "Gewinne eine Partie mit mindestens 95 % Genauigkeit.");
        one("noblunder", 1, "Clean Hands", "Saubere Hände", "Have a game analysed in which you made no blunder.", "Lass eine Partie analysieren, in der du keinen groben Fehler gemacht hast.");
        one("nomistake", 1, "Spotless", "Makellos", "Have a game analysed in which you made no mistake and no blunder.", "Lass eine Partie analysieren, in der du weder Fehler noch grobe Fehler gemacht hast.");
        ladder("puzzles", "Puzzler", "Rätselfreund", "Solve # puzzles.", "Löse # Rätsel.", 1, 10, 50, 100, 250, 500, 1000, 1500);
        ladder("puzzles.2", "Two Steps Ahead", "Zwei Schritte voraus", "Solve # mate-in-two puzzles.", "Löse # Matt-in-zwei-Rätsel.", 10, 100);
        ladder("best.puzzlerun", "Clear Head", "Klarer Kopf", "Solve # puzzles in a row without a hint or a wrong move.", "Löse # Rätsel in Folge ohne Tipp und ohne falschen Zug.", 5, 10, 25);
        // --- looks and little things
        for (int i = 0; i < ChessTint.BOARDS; i++) one("board." + i, 1, ChessTint.EN[i], ChessTint.DE[i], "Finish a game on the " + ChessTint.EN[i] + " board.", "Beende eine Partie auf dem Brett " + ChessTint.DE[i] + ".");
        one("boards", ChessTint.BOARDS, "Rainbow", "Regenbogen", "Finish a game on every board colour.", "Beende eine Partie auf jeder Brettfarbe.");
        for (int i = 0; i < ChessTint.SETS.length; i++) one("set." + i, 1, ChessTint.SET_EN[i] + " Army", ChessTint.SET_DE[i] + "-Armee", "Finish a game with the " + ChessTint.SET_EN[i] + " pieces.", "Beende eine Partie mit den Figuren " + ChessTint.SET_DE[i] + ".");
        one("sets", ChessTint.SETS.length, "Collector of Armies", "Armeesammler", "Finish a game with every piece set.", "Beende eine Partie mit jedem Figurensatz.");
        one("original", 1, "True Colours", "Wahre Farben", "Finish a game with the original piece colours.", "Beende eine Partie mit den Originalfarben der Figuren.");
        ladder("spins", "New Look", "Neuer Look", "Select another board colour.", "Wähle eine andere Brettfarbe.", 1);      // Update 62: the spin is gone; the counter keeps its old name so earned ones stay
        one("named", 1, "Hello, My Name Is", "Hallo, ich heiße", "Give yourself a player name.", "Gib dir einen Spielernamen.");
        one("rules", 1, "By the Book", "Nach Vorschrift", "Open the rules page.", "Öffne die Regelseite.");
        ladder("hints", "Good Advice", "Guter Rat", "Ask for a hint.", "Bitte um einen Tipp.", 1);
        ladder("takebacks", "Second Thoughts", "Zweite Chance", "Take a move back.", "Nimm einen Zug zurück.", 1);
        ladder("rematches", "Again!", "Nochmal!", "Play # rematches.", "Spiele # Revanchen.", 1, 10, 50);
        one("oldgames", 1, "Memory Lane", "Erinnerungen", "Open one of your last games.", "Öffne eine deiner letzten Partien.");
        ladder("awards", "Collector", "Sammler", "Earn # achievements.", "Verdiene # Erfolge.", 50, 100, 200);
    }

    /** Achievements that are reached with these numbers and were not held before. Their ids are added to have. */
    /** Update 62: a picture for every achievement, chosen by what it is about. The longest matching start of the counter's name wins. */
    private static final String[][] ICONS = {
        {"acc.", "🎯"}, {"allpawns", "🧱"}, {"analyses", "🔍"}, {"awards", "🏅"}, {"best.caprun", "🔥"}, {"best.checks", "📣"}, {"best.ep", "👻"}, {"best.kingkills", "🗡"},
        {"best.lossstreak", "🌧"}, {"best.promos", "👑"}, {"best.puzzlerun", "⚡"}, {"best.queens", "👸"}, {"best.winstreak", "🚀"}, {"board.", "🎨"}, {"boards", "🌈"},
        {"capQ", "💔"}, {"cap", "⚔"}, {"captures", "⚔"}, {"castle.long", "🏯"}, {"castle.short", "🏰"}, {"checks", "📣"}, {"comeback", "💪"}, {"draw.fifty", "⏳"},
        {"draw.material", "🍂"}, {"draw.repeat", "🔁"}, {"draw.stalemate", "🧊"}, {"draws", "🤝"}, {"ep", "👻"}, {"fast.", "⏱"}, {"flawless", "💎"}, {"games", "♟"},
        {"hints", "💡"}, {"kingonly", "🤴"}, {"long.", "🐢"}, {"loss", "🌧"}, {"mate.castle", "🏰"}, {"mate.ep", "👻"}, {"mate.promo", "👑"}, {"mate", "☠"}, {"moves", "👣"},
        {"named", "✏"}, {"noblunder", "🛡"}, {"nocastle", "🚶"}, {"nomistake", "🧠"}, {"nopiece", "🕊"}, {"noqueenmove", "🙈"}, {"oldgames", "📜"}, {"onepawn", "☝"},
        {"openings", "📚"}, {"open", "📖"}, {"original", "🖼"}, {"pacifist", "☮"}, {"pawnsking", "🌱"}, {"promo", "👑"}, {"puzzles", "🧩"}, {"rematches", "🥊"},
        {"rules", "🎓"}, {"set.", "🎭"}, {"sets", "🎭"}, {"spins", "🎨"}, {"sweep", "🧹"}, {"takebacks", "↩"}, {"wins.black", "🛡"}, {"wins.white", "⚔"}, {"wins", "🏆"}, {"win", "🏆"}};
    static String icon(Award w) {
        String best = "⭐"; int length = 0;
        for (String[] pair : ICONS) if (w.stat.startsWith(pair[0]) && pair[0].length() > length) { best = pair[1]; length = pair[0].length(); }
        return best;
    }
    /** The step of an achievement inside its ladder: 0 bronze, 1 silver, 2 gold, 3 and more diamond. Single ones are gold. */
    static int tier(Award w) {
        int below = 0, same = 0; for (Award o : ALL) if (o.stat.equals(w.stat)) { same++; if (o.need < w.need) below++; }
        return same == 1 ? 2 : Math.min(3, below);
    }
    static final int[] TIER = {0xFFCD7F32, 0xFFC8CCD6, 0xFFF2D24B, 0xFF7FE3FF};

    static List<Award> fresh(Map<String, Integer> stats, Set<String> have) {
        List<Award> out = new ArrayList<>();
        for (int round = 0; round < 2; round++) {       // twice, because earning some can complete "earn # achievements"
            stats.put("awards", have.size());
            for (Award a : ALL) if (!have.contains(a.id) && get(stats, a.stat) >= a.need) { have.add(a.id); out.add(a); }
        }
        stats.put("awards", have.size());
        return out;
    }

    static int get(Map<String, Integer> stats, String key) { Integer v = stats.get(key); return v == null ? 0 : v; }
    static void add(Map<String, Integer> stats, String key, int by) { stats.put(key, get(stats, key) + by); }
    static void best(Map<String, Integer> stats, String key, int value) { if (value > get(stats, key)) stats.put(key, value); }
    private static void flag(Map<String, Integer> stats, String key, boolean on) { if (on) stats.put(key, 1); }
    private static final String KIND = " PNBRQK";

    /**
     * Counts one finished game into the numbers. moves: the game from the normal start. human: 1 White, -1 Black.
     * Only games played without take-back and hint should be passed in.
     */
    static void game(Map<String, Integer> stats, int[] moves, int human, int level, int board, int set, boolean original) {
        ChessRules b = new ChessRules(); Set<Integer> movedKinds = new HashSet<>(), movedPawns = new HashSet<>();
        int captures = 0, kingKills = 0, lost = 0, lostPieces = 0, checks = 0, eps = 0, promos = 0, run = 0, bestRun = 0, maxQueens = 0, own = 0, lastKind = 0, lastMove = 0; boolean lostQueen = false, castled = false;
        int[] pawnId = new int[64]; for (int s = 0; s < 64; s++) pawnId[s] = Math.abs(b.sq[s]) == ChessRules.P ? s : -1;      // which pawn stands where, to know how many different pawns moved
        for (int m : moves) {
            int from = ChessRules.from(m), to = ChessRules.to(m), kind = Math.abs(b.sq[from]), f = ChessRules.flags(m), victim = Math.abs(b.sq[to]); boolean ep = (f & ChessRules.F_EP) != 0, mine = b.side == human;
            if (ep) victim = ChessRules.P;
            int pawn = pawnId[from]; pawnId[from] = -1; if (ep) pawnId[to + (b.side == 1 ? -8 : 8)] = -1; pawnId[to] = kind == ChessRules.P && ChessRules.promo(m) == 0 ? pawn : -1;
            if (mine) {
                own++; movedKinds.add(kind); if (kind == ChessRules.P) movedPawns.add(pawn); lastKind = kind; lastMove = m;
                if (victim != 0) { captures++; run++; bestRun = Math.max(bestRun, run); add(stats, "captures", 1); add(stats, "cap." + KIND.charAt(victim), 1); if (kind == ChessRules.K) kingKills++;
                    if (victim == ChessRules.Q && (kind == ChessRules.P || kind == ChessRules.N || kind == ChessRules.K)) stats.put("capQ." + KIND.charAt(kind), 1); } else run = 0;
                if (ep) { eps++; add(stats, "ep", 1); }
                if ((f & ChessRules.F_CASTLE) != 0) { castled = true; add(stats, (to & 7) == 6 ? "castle.short" : "castle.long", 1); }
                int p = ChessRules.promo(m); if (p != 0) { promos++; add(stats, "promo", 1); if (p != ChessRules.Q) stats.put("promo." + KIND.charAt(p), 1); }
            } else if (victim != 0) { lost++; if (victim != ChessRules.P) lostPieces++; if (victim == ChessRules.Q) lostQueen = true; }
            b.make(m);
            if (mine) { if (b.inCheck()) { checks++; add(stats, "checks", 1); } int queens = 0; for (int s = 0; s < 64; s++) if (b.sq[s] == ChessRules.Q * human) queens++; maxQueens = Math.max(maxQueens, queens); }
        }
        int state = b.status(); if (state == ChessRules.PLAYING) return;
        boolean won = state == ChessRules.MATE && b.side != human, lostGame = state == ChessRules.MATE && b.side == human; int full = (moves.length + 1) / 2;
        add(stats, "games", 1); add(stats, "moves", own); stats.put("board." + board, 1); stats.put("set." + set, 1); flag(stats, "original", original);
        int boards = 0, sets = 0, openings = 0; for (int i = 0; i < ChessTint.BOARDS; i++) boards += get(stats, "board." + i); for (int i = 0; i < ChessTint.SETS.length; i++) sets += get(stats, "set." + i); stats.put("boards", boards); stats.put("sets", sets);
        String opening = ChessBook.name(b, false); if (!opening.isEmpty()) stats.put("open:" + opening, 1);
        for (String[] n : ChessBook.names()) openings += get(stats, "open:" + n[0]); stats.put("openings", openings);
        best(stats, "best.kingkills", kingKills); best(stats, "best.caprun", bestRun); best(stats, "best.promos", promos); best(stats, "best.queens", maxQueens); best(stats, "best.checks", checks); best(stats, "best.ep", eps);
        flag(stats, "long.60", full >= 60); flag(stats, "long.100", full >= 100);
        if (won) {
            add(stats, "wins", 1); add(stats, "win.L" + level, 1); add(stats, human == 1 ? "wins.white" : "wins.black", 1);
            stats.put("streak.win", get(stats, "streak.win") + 1); stats.put("streak.loss", 0); best(stats, "best.winstreak", get(stats, "streak.win"));
            int f = ChessRules.flags(lastMove); add(stats, "mate." + KIND.charAt(ChessRules.promo(lastMove) != 0 ? ChessRules.P : lastKind), 1);
            flag(stats, "mate.castle", (f & ChessRules.F_CASTLE) != 0); flag(stats, "mate.ep", (f & ChessRules.F_EP) != 0); flag(stats, "mate.promo", ChessRules.promo(lastMove) != 0);
            flag(stats, "fast.4", own <= 4); flag(stats, "fast.10", own <= 10); flag(stats, "fast.20", own <= 20); flag(stats, "fast.30", own <= 30);
            flag(stats, "flawless", lost == 0); flag(stats, "nopiece", lostPieces == 0); flag(stats, "comeback", lostQueen);
            boolean onlyPawnsKing = true; for (int k : movedKinds) if (k != ChessRules.P && k != ChessRules.K) onlyPawnsKing = false;
            flag(stats, "pawnsking", onlyPawnsKing); flag(stats, "onepawn", onlyPawnsKing && movedPawns.size() <= 1);
            flag(stats, "kingonly", captures > 0 && kingKills == captures); flag(stats, "nocastle", !castled); flag(stats, "noqueenmove", !movedKinds.contains(ChessRules.Q)); flag(stats, "pacifist", captures == 0);
            int pawns = 0, theirs = 0; for (int s = 0; s < 64; s++) { if (b.sq[s] == ChessRules.P * human) pawns++; if (b.sq[s] * human < 0) theirs++; }
            flag(stats, "allpawns", pawns == 8); flag(stats, "sweep", theirs == 1);
        } else if (lostGame) {
            add(stats, "losses", 1); flag(stats, "loss.L1", level == 1); stats.put("streak.loss", get(stats, "streak.loss") + 1); stats.put("streak.win", 0); best(stats, "best.lossstreak", get(stats, "streak.loss"));
        } else {
            add(stats, "draws", 1); stats.put("streak.win", 0); stats.put("streak.loss", 0);
            flag(stats, "draw.stalemate", state == ChessRules.STALEMATE); flag(stats, "draw.repeat", state == ChessRules.DRAW_REPEAT); flag(stats, "draw.fifty", state == ChessRules.DRAW_FIFTY); flag(stats, "draw.material", state == ChessRules.DRAW_MATERIAL);
        }
    }

    /** Update 60: the owner's playing strength as a number. Her levels have fixed rough values; they are estimates, not measured. */
    static final int[] LEVEL_ELO = {0, 400, 700, 1000, 1300, 1500};
    static final int START_ELO = 800;
    static int elo(int mine, int level, double result) { return eloAgainst(mine, LEVEL_ELO[level], result); }
    /** The owner's new Elo after a game against her set to the Elo hers. */
    static int eloAgainst(int mine, int hers, double result) { double expected = 1 / (1 + Math.pow(10, (hers - mine) / 400.0)); return Math.max(100, (int) Math.round(mine + 32 * (result - expected))); }
}
