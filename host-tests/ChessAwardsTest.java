package org.genesis.preview;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Update 60: the 250 achievements and how they are counted from real games. */
public final class ChessAwardsTest {
    static int n;
    static void ok(boolean c, String name) { if (!c) throw new AssertionError(name); n++; }
    static int sq(String s) { return (s.charAt(0) - 'a') + (s.charAt(1) - '1') * 8; }
    static int[] game(String uci) { ChessRules b = new ChessRules(); String[] parts = uci.split(" "); int[] out = new int[parts.length];
        for (int i = 0; i < parts.length; i++) { out[i] = b.find(sq(parts[i].substring(0, 2)), sq(parts[i].substring(2, 4)), 0); if (out[i] == 0) throw new AssertionError("illegal " + parts[i]); b.make(out[i]); } return out; }
    static Set<String> names(List<ChessAwards.Award> list) { Set<String> out = new HashSet<>(); for (ChessAwards.Award a : list) out.add(a.en); return out; }

    public static void main(String[] args) {
        Lang.set(Lang.ENGLISH, "en");
        ok(ChessAwards.ALL.size() == 250, "exactly 250 achievements, found " + ChessAwards.ALL.size());
        Set<String> ids = new HashSet<>(), en = new HashSet<>(), de = new HashSet<>();
        for (ChessAwards.Award a : ChessAwards.ALL) {
            ok(ids.add(a.id), "id once: " + a.id); ok(en.add(a.en), "name once: " + a.en); ok(de.add(a.de), "German name once: " + a.de);
            ok(a.need >= 1 && !a.en.isEmpty() && !a.de.isEmpty() && a.textEn.endsWith(".") && a.textDe.endsWith(".") && !a.textEn.contains("#") && !a.textDe.contains("#"), "complete: " + a.id);
            ok(a.en.length() <= 26 && a.textEn.indexOf('.') == a.textEn.length() - 1, "short name, one sentence: " + a.en + " / " + a.textEn);
        }
        for (ChessAwards.Award a : ChessAwards.ALL) ok(!a.textEn.matches(".*\\b1 \\w+s\\b.*") && !a.textDe.contains(" 1 "), "singular is written as singular: " + a.textEn + " / " + a.textDe);
        // Scholar's mate with White: 1.e4 e5 2.Bc4 Nc6 3.Qh5 Nf6 4.Qxf7#
        Map<String, Integer> stats = new HashMap<>(); Set<String> have = new HashSet<>();
        ChessAwards.game(stats, game("e2e4 e7e5 f1c4 b8c6 d1h5 g8f6 h5f7"), 1, 3, 4, 2, false);
        Set<String> got = names(ChessAwards.fresh(stats, have));
        for (String want : new String[]{"Player I", "Winner I", "Middle Ground I", "White Knight I", "Scholar", "Lightning", "Quick Work", "Untouchable", "Bodyguard", "Open Air", "Queen's Verdict I", "Explorer I", "Slate", "Forest Army"}) ok(got.contains(want), "earned: " + want + " in " + got);
        for (String not : new String[]{"Pacifist", "Sleeping Beauty", "Farmers' Revolt", "Dark Horse I", "True Colours", "Bad Day", "Comeback"}) ok(!got.contains(not), "not earned: " + not);
        ok(ChessAwards.get(stats, "captures") == 1 && ChessAwards.get(stats, "cap.P") == 1 && ChessAwards.get(stats, "checks") == 1 && ChessAwards.get(stats, "moves") == 4, "numbers from the game");
        ok(ChessAwards.fresh(stats, have).isEmpty(), "nothing is earned twice");
        // The same game seen from Black: a loss
        Map<String, Integer> black = new HashMap<>(); Set<String> haveB = new HashSet<>();
        ChessAwards.game(black, game("e2e4 e7e5 f1c4 b8c6 d1h5 g8f6 h5f7"), -1, 1, 0, 0, true);
        got = names(ChessAwards.fresh(black, haveB)); ok(got.contains("Humbled") && got.contains("True Colours") && !got.contains("Winner I") && ChessAwards.get(black, "wins") == 0, "a loss counts as a loss: " + got);
        ChessAwards.game(black, game("e2e4 e7e5 f1c4 b8c6 d1h5 g8f6 h5f7"), -1, 1, 0, 0, true);
        ok(names(ChessAwards.fresh(black, haveB)).contains("Bad Day"), "two losses in a row");
        // Fool's mate with Black: 1.f3 e5 2.g4 Qh4# — won in two moves, no capture at all
        Map<String, Integer> fool = new HashMap<>(); ChessAwards.game(fool, game("f2f3 e7e5 g2g4 d8h4"), -1, 2, 1, 1, false);
        got = names(ChessAwards.fresh(fool, new HashSet<String>())); ok(got.contains("Pacifist") && got.contains("Dark Horse I") && got.contains("Full House") && got.contains("Scholar") && !got.contains("Sleeping Beauty"), "fool's mate: " + got);
        // An unfinished game counts nothing
        Map<String, Integer> open = new HashMap<>(); ChessAwards.game(open, game("e2e4 e7e5"), 1, 3, 0, 0, false); ok(ChessAwards.get(open, "games") == 0 && ChessAwards.fresh(open, new HashSet<String>()).isEmpty(), "an unfinished game earns nothing");
        // Castling and en passant are counted: 1.e4 a6 2.e5 d5 3.exd6 (en passant) … then short castling
        Map<String, Integer> sp = new HashMap<>(); ChessAwards.game(sp, game("e2e4 a7a6 e4e5 d7d5 e5d6 a6a5 g1f3 a5a4 f1c4 a4a3 e1g1 a3b2 d6c7 b2a1 c7d8"), 1, 1, 0, 0, false);
        ok(ChessAwards.get(sp, "games") == 0, "still running, so the game itself is not counted"); ok(ChessAwards.get(sp, "ep") == 1 && ChessAwards.get(sp, "castle.short") == 1 && ChessAwards.get(sp, "promo") == 1, "special moves counted");
        // Earning many completes the collector ladder
        Map<String, Integer> many = new HashMap<>(); Set<String> haveM = new HashSet<>(); for (ChessAwards.Award a : ChessAwards.ALL) if (!a.stat.equals("awards")) many.put(a.stat, Math.max(ChessAwards.get(many, a.stat), a.need));
        ChessAwards.fresh(many, haveM); ok(haveM.size() == 250, "everything can be earned: " + haveM.size());
        // Elo: winning raises, losing lowers, beating a stronger level gives more
        ok(ChessAwards.elo(800, 3, 1) > 800 && ChessAwards.elo(800, 3, 0) < 800 && ChessAwards.elo(800, 5, 1) > ChessAwards.elo(800, 1, 1) && ChessAwards.elo(100, 5, 0) >= 100, "Elo steps");
        // Her Elo setting: a higher number never makes her weaker in any setting, and every setting gives a legal move
        for (int e = ChessBrain.ELO_MIN; e < ChessBrain.ELO_MAX; e += ChessBrain.ELO_STEP) {
            ok(ChessBrain.depthFor(e + 50) >= ChessBrain.depthFor(e) && ChessBrain.noiseFor(e + 50) <= ChessBrain.noiseFor(e) && ChessBrain.randomFor(e + 50) <= ChessBrain.randomFor(e), "stronger with a higher number at " + e);
            ok(ChessAwards.band(e + 50) >= ChessAwards.band(e), "ranges in order");
        }
        ok(ChessBrain.noiseFor(200) > 250 && ChessBrain.noiseFor(1000) == 0 && ChessBrain.randomFor(200) == 30 && ChessBrain.randomFor(500) == 0 && ChessBrain.depthFor(1500) == 9 && ChessBrain.millisFor(1500) == 4000, "the ends of the scale");
        ok(ChessAwards.band(200) == 1 && ChessAwards.band(700) == 2 && ChessAwards.band(1000) == 3 && ChessAwards.band(1300) == 4 && ChessAwards.band(1500) == 5, "five ranges");
        for (int e : new int[]{200, 350, 500, 700, 900, 1100}) for (int seed = 0; seed < 6; seed++) { ChessRules b = new ChessRules(); for (int m : game("e2e4 e7e5 g1f3")) b.make(m); int m = new ChessBrain(b, seed).chooseElo(e); ok(m != 0 && b.legalList().contains(m), "a legal move at Elo " + e); }
        ok(ChessAwards.eloAgainst(800, 1500, 1) > ChessAwards.eloAgainst(800, 200, 1) && ChessAwards.eloAgainst(800, 800, 0.5) == 800, "the owner's Elo follows her setting");
        Lang.set(Lang.GERMAN, "de"); ok(ChessAwards.ALL.get(0).name().equals("Spieler I") && ChessAwards.ALL.get(0).text().equals("Beende eine Partie."), "German"); Lang.set(Lang.ENGLISH, "en");
        // Update 62: a picture and a step for every achievement
        java.util.Set<String> pictures = new java.util.HashSet<>();
        for (ChessAwards.Award w : ChessAwards.ALL) { String icon = ChessAwards.icon(w); ok(!icon.isEmpty() && !"⭐".equals(icon), "own picture for " + w.id + " (" + w.stat + ")"); pictures.add(icon); int t = ChessAwards.tier(w); ok(t >= 0 && t < ChessAwards.TIER.length, "step " + w.id); }
        ok(pictures.size() >= 40, "many different pictures " + pictures.size());
        { ChessAwards.Award first = null, last = null; for (ChessAwards.Award w : ChessAwards.ALL) if (w.stat.equals("games")) { if (first == null) first = w; last = w; } ok(ChessAwards.tier(first) == 0 && ChessAwards.tier(last) == 3, "ladders go from bronze to diamond"); }
        System.out.println("PASS chess awards " + n + " checks");
    }
}
