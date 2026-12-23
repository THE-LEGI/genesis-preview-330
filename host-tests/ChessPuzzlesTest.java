package org.genesis.preview;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Update 60: every shipped puzzle is checked against the rules. Run with the path of puzzles.txt. */
public final class ChessPuzzlesTest {
    static int n;
    static void ok(boolean c, String name) { if (!c) throw new AssertionError(name); n++; }

    public static void main(String[] args) throws Exception {
        Lang.set(Lang.ENGLISH, "en");
        List<ChessPuzzles.Puzzle> all = ChessPuzzles.parseAll(new String(Files.readAllBytes(Paths.get(args[0])), StandardCharsets.UTF_8));
        ok(all.size() == 1500, "exactly 1,500 puzzles, found " + all.size());
        Set<String> seen = new HashSet<>(); int one = 0, two = 0, win = 0;
        for (int i = 0; i < all.size(); i++) {
            ChessPuzzles.Puzzle p = all.get(i);
            ok(seen.add(p.fen.split(" ")[0] + p.fen.split(" ")[1]), "no position twice: " + (i + 1));
            ok(ChessPuzzles.sound(p), "puzzle " + (i + 1) + " is sound: " + p.fen + " " + p.kind + " " + p.solution);
            if (p.kind == ChessPuzzles.MATE1) one++; else if (p.kind == ChessPuzzles.MATE2) two++; else win++;
        }
        ok(one >= 300 && two >= 300 && win >= 300, "all three kinds: " + one + " / " + two + " / " + win);
        // playing one of each kind the way the screen does
        for (ChessPuzzles.Puzzle p : all) {
            if (p.kind != ChessPuzzles.MATE2) continue;
            ChessRules b = new ChessRules(); b.set(p.fen); int first = ChessPuzzles.move(b, p.solution);
            ok(ChessPuzzles.right(p, b, 0, first), "the solution is accepted");
            int wrong = 0; for (int m : b.legalList()) if (m != first) { wrong = m; break; } ok(wrong == 0 || !ChessPuzzles.right(p, b, 0, wrong), "another first move is refused");
            b.make(first); int answer = ChessPuzzles.answer(b); ok(answer != 0, "the other side has an answer"); b.make(answer);
            int last = ChessPuzzles.show(p, b, 1); ok(last != 0 && ChessPuzzles.right(p, b, 1, last), "and then there is a mate"); b.make(last); ok(b.status() == ChessRules.MATE, "mate on the board");
            break;
        }
        ok(ChessPuzzles.parse("nonsense") == null && ChessPuzzles.parse("a|b") == null && ChessPuzzles.parse("8/8/8/8/8/8/8/8 w - - 0 1|9|e2e4") == null, "broken lines are skipped");
        ChessPuzzles.Puzzle bad = ChessPuzzles.parse("4k3/8/8/8/8/8/8/4K3 w - - 0 1|1|e1e2"); ok(bad != null && !ChessPuzzles.sound(bad), "a wrong puzzle is noticed");
        ok(ChessPuzzles.task(all.get(0), true).equals("White to move · Mate in 1"), "task text");
        System.out.println("PASS chess puzzles " + n + " checks");
    }
}
