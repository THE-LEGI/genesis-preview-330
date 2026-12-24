package org.genesis.preview;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Builds app/src/main/assets/chess/openings.txt from the open list of chess openings
 * (lichess-org/chess-openings, public domain, CC0). Run on a computer, not on the phone:
 *   javac -d out app/src/main/java/org/genesis/preview/ChessRules.java scripts/openings/OpeningsTool.java
 *   java -cp out org.genesis.preview.OpeningsTool a.tsv b.tsv c.tsv d.tsv e.tsv > app/src/main/assets/chess/openings.txt
 * Every line of the result: moves as from-square to-square | ECO code | name.
 */
final class OpeningsTool {
    public static void main(String[] files) throws IOException {
        PrintStream out = new PrintStream(new FileOutputStream(FileDescriptor.out), false, "UTF-8"); int bad = 0, good = 0;
        for (String file : files) try (BufferedReader in = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null) {
                String[] part = line.split("\t"); if (part.length != 3 || part[0].equals("eco")) continue;
                ChessRules board = new ChessRules(); StringBuilder moves = new StringBuilder(); boolean ok = true;
                for (String word : part[2].trim().split("\\s+")) {
                    if (word.endsWith(".")) continue;
                    String want = word.replaceAll("[+#!?]", ""); int found = 0; int[] all = new int[256]; int n = board.legal(all);
                    for (int i = 0; i < n; i++) if (board.san(all[i]).replaceAll("[+#]", "").equals(want)) { found = all[i]; break; }
                    if (found == 0) { ok = false; break; }
                    if (moves.length() > 0) moves.append(' ');
                    moves.append(ChessRules.name(ChessRules.from(found))).append(ChessRules.name(ChessRules.to(found))); board.make(found);
                }
                if (!ok || part[1].contains("|")) { bad++; System.err.println("skipped: " + line); continue; }
                out.println(moves + "|" + part[0] + "|" + part[1]); good++;
            }
        }
        out.flush(); System.err.println(good + " openings written, " + bad + " skipped");
    }
}
