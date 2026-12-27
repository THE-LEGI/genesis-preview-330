package org.genesis.preview;

import java.util.List;
import java.util.Random;

/** Update 78: the colours of a program. Run with: javac -d out CodeInk.java CodeInkTest.java */
public final class CodeInkTest {
    private static int done;
    private static void check(boolean good, String what) { if (!good) throw new AssertionError(what); done++; }
    /** The program with letters instead of its signs: w word, t text, n note, 1 number, c call, . the rest. */
    private static String seen(String code, String lang) {
        char[] out = new char[code.length()]; java.util.Arrays.fill(out, '.'); int last = 0;
        for (int[] m : CodeInk.marks(code, lang)) { check(m[0] >= last && m[1] > m[0] && m[1] <= code.length(), "in order: " + code); last = m[1]; for (int i = m[0]; i < m[1]; i++) out[i] = " wtn1c".charAt(m[2]); }
        return new String(out);
    }
    private static int wrong; private static void same(String lang, String code, String want) { String got = seen(code, lang); if (!got.equals(want)) { wrong++; System.out.println(lang + "\n" + code.replace("\n", "|") + "\n" + got + "\n" + want + " <- wanted"); return; } check(true, lang + "\n" + code.replace("\n", "|") + "\n" + got + "\nwanted\n" + want); }

    public static void main(String[] a) {
        same("js", "const x = 5; // hi", "wwwww.....1..nnnnn");
        same("javascript", "run(\"a\\\"b\", 'c')", "ccc.tttttt..ttt.");
        same("js", "x.return(`a\nb`)", "..cccccc.ttttt.");
        same("python", "def f(a): # note\n  return 'x'", "www.c.....nnnnnn...wwwwww.ttt");
        same("py", "s = \"\"\"a\n#b\"\"\"", "....tttttttttt");
        same("sql", "SELECT a FROM t -- x", "wwwwww...wwww...nnnn");
        same("lua", "local a = 1 --[[ b\nc ]] end", "wwwww.....1.nnnnnnnnnnn.www");
        same("rust", "fn f<'a>(x: &'a str) { println!(\"a\") }", "ww..............www....ccccccc..ttt...");
        same("html", "<p class=\"a\">Hi 5</p><!-- x --><script>let a=1</script>", "ww.......tttw....wwwwnnnnnnnnnnwwwwwwwwwww...1wwwwwwwww");
        same("css", "a { color: red; } /* b */", "..................nnnnnnn");
        same("json", "{\"a\": true, \"b\": 1.5e3}", ".ttt..wwww..ttt..11111.");
        same("java", "int n = 0x1F; String s = \"http://a\";", "www.....1111..wwwwww.....tttttttttt.");
        same("", "for (let i = 0; i < 3; i++) {", "www..www.....1......1........");
        same("", "print(\"Hi\")", "wwwww.tttt.");
        same("text", "if this is a text", "................."); same("", "just some words, 5 of them", ".........................."); same("mermaid", "if 1", "....");
        same("js", "const s = 'open\nlet b", "wwwww.....ttttt.www..");
        same("js", "/* open", "nnnnnnn"); same("html", "<script>let", "wwwwwwwwwww"); same("html", "<", ".");
        check(CodeInk.marks(null, "js").isEmpty() && CodeInk.marks("", "js").isEmpty() && CodeInk.marks(new String(new char[CodeInk.MOST + 1]).replace('\0', 'a'), "js").isEmpty(), "nothing to do");
        // any text at all is read to its end, in every language, and quickly
        Random r = new Random(5); String signs = "ab1 \n\"'`/*-#<>!=.(){}[]\\$_&;:\u00e4\u2028"; String[] all = "js java c cpp cs go rust dart kotlin php python lua sql bash yaml html css json".split(" "); long t = System.nanoTime();
        for (int k = 0; k < 40000; k++) { StringBuilder s = new StringBuilder(); for (int i = r.nextInt(60); i > 0; i--) s.append(signs.charAt(r.nextInt(signs.length()))); seen(s.toString(), all[k % all.length]); }
        StringBuilder big = new StringBuilder(); while (big.length() < CodeInk.MOST - 40) big.append("const a = run(\"x\", 5); // note\n"); List<int[]> m = CodeInk.marks(big.toString(), "js"); check(m.size() > 6000, "a long program");
        check(System.nanoTime() - t < 20_000_000_000L, "quick");
        // readable in both looks
        for (int kind = 1; kind <= 5; kind++) for (int ground : new int[]{0xFF393741, 0xFF24222D, 0xFF322F3E, 0xFFD8D5DE, 0xFFE9E9EA, 0xFFFFFFFF}) { boolean day = light(ground) > 0.4; double c = contrast(CodeInk.color(kind, day), ground); check(c >= 4.5, "colour " + kind + " on " + Integer.toHexString(ground) + ": " + c); }
        check(wrong == 0, wrong + " wrong");
        System.out.println("PASS code colours " + done + " checks");
    }
    private static double light(int c) { double s = 0; int[] at = {16, 8, 0}; double[] w = {0.2126, 0.7152, 0.0722}; for (int i = 0; i < 3; i++) { double v = (c >> at[i] & 255) / 255.0; s += w[i] * (v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4)); } return s; }
    private static double contrast(int a, int b) { double x = light(a) + 0.05, y = light(b) + 0.05; return Math.max(x, y) / Math.min(x, y); }
}
