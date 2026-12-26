package org.genesis.preview;

import java.util.ArrayList;
import java.util.List;

/**
 * Update 30: light chat formatting (no Android types, so it is unit-tested on the host).
 * Fenced code blocks become separate blocks; in normal text, headings, bullet and numbered lists,
 * **bold** and `inline code` are recognised. Everything else is shown exactly as written; model
 * output can never create links, images or HTML through this.
 */
final class ChatFormat {
    private ChatFormat() {}
    static final int BOLD = 1, CODE = 2, HEADING = 3, BULLET = 4, NUMBER = 5, ITALIC = 6, SUBHEADING = 7, RULE = 8;
    static final int MAX_BLOCKS = 64;

    static final class Block {
        final boolean code; final String text, language;
        Block(boolean code, String text, String language) { this.code = code; this.text = text; this.language = language; }
    }

    /** Text with markers removed, plus spans {start, end, kind} over that text. */
    static final class Styled {
        final String text; final List<int[]> spans;
        Styled(String text, List<int[]> spans) { this.text = text; this.spans = spans; }
    }

    static List<Block> blocks(String input) {
        List<Block> out = new ArrayList<>();
        if (input == null || input.isEmpty()) { out.add(new Block(false, "", "")); return out; }
        String[] lines = input.split("\n", -1);
        StringBuilder text = new StringBuilder(), code = null; String language = "";
        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.startsWith("```") && out.size() < MAX_BLOCKS - 2) {
                if (code == null) {
                    if (text.length() > 0) { out.add(new Block(false, stripEnd(text), "")); text.setLength(0); }
                    code = new StringBuilder(); language = trimmed.substring(3).trim().replaceAll("[^A-Za-z0-9+#._-]", "");
                    if (language.length() > 20) language = language.substring(0, 20);
                } else {
                    out.add(new Block(true, stripEnd(code), language)); code = null; language = "";
                }
                continue;
            }
            StringBuilder target = code != null ? code : text;
            if (target.length() > 0) target.append('\n');
            target.append(line);
        }
        // An unfinished fence (for example a cut-off answer) still shows as code.
        if (code != null) out.add(new Block(true, stripEnd(code), language));
        if (text.length() > 0 || out.isEmpty()) out.add(new Block(false, stripEnd(text), ""));
        List<Block> cleaned = new ArrayList<>();
        for (Block b : out) if (b.code || !b.text.trim().isEmpty() || out.size() == 1) cleaned.add(b);
        return cleaned.isEmpty() ? out : cleaned;
    }

    private static String stripEnd(CharSequence s) {
        int end = s.length();
        while (end > 0 && (s.charAt(end - 1) == '\n' || s.charAt(end - 1) == ' ')) end--;
        int start = 0;
        while (start < end && s.charAt(start) == '\n') start++;
        return s.subSequence(start, end).toString();
    }

    private static final java.util.regex.Pattern MATH = java.util.regex.Pattern.compile("\\$\\$([^$]{1,400}?)\\$\\$|\\\\\\[(.{1,400}?)\\\\\\]|\\\\\\((.{1,400}?)\\\\\\)|\\$([^$\\n]{1,300}?)\\$");
    /** Update 78: a command ends where its letters end. Before, "\\rightarrow" was read as "\\right" with "arrow" behind it, and "\\leftarrow" as "\\le" with "ftarrow". */
    private static final java.util.regex.Pattern COMMAND = java.util.regex.Pattern.compile("\\\\([A-Za-z]+|[%,;:! #&_|\\{\\}])");
    /** The braces a formula really shows (all others only hold parts together and go), and the edge of plain words, so "\\times\\text{Breite}" is not read as one long command. */
    private static final char OPEN = '\uE000', SHUT = '\uE001', EDGE = '\uE002';
    private static final java.util.Map<String, String> SYMBOLS = new java.util.HashMap<>();
    static {
        for (String name : "left right big Big bigg Bigg bigl bigr Bigl Bigr displaystyle textstyle limits nolimits !".split(" ")) SYMBOLS.put(name, "");
        for (String name : "sin cos tan cot sec csc arcsin arccos arctan sinh cosh tanh log ln lg exp lim max min sup inf gcd det dim ker deg arg".split(" ")) SYMBOLS.put(name, name);
        String[] pairs = ("times × cdot · div ÷ pm ± mp ∓ ast * star ⋆ bullet • oplus ⊕ otimes ⊗ approx ≈ neq ≠ ne ≠ leq ≤ geq ≥ le ≤ ge ≥ leqslant ≤ geqslant ≥ lt < gt > ll ≪ gg ≫ sim ∼ simeq ≃ cong ≅ equiv ≡ propto ∝ "
            + "to → rightarrow → longrightarrow → leftarrow ← gets ← longleftarrow ← leftrightarrow ↔ Rightarrow ⇒ Longrightarrow ⇒ implies ⇒ Leftarrow ⇐ Leftrightarrow ⇔ Longleftrightarrow ⇔ iff ⇔ mapsto ↦ uparrow ↑ downarrow ↓ rightleftharpoons ⇌ "
            + "in ∈ notin ∉ ni ∋ subset ⊂ subseteq ⊆ supset ⊃ supseteq ⊇ cup ∪ cap ∩ emptyset ∅ varnothing ∅ setminus ∖ forall ∀ exists ∃ nexists ∄ neg ¬ lnot ¬ land ∧ wedge ∧ lor ∨ vee ∨ "
            + "sum ∑ prod ∏ int ∫ iint ∬ oint ∮ partial ∂ nabla ∇ infty ∞ degree ° circ ° angle ∠ perp ⊥ parallel ∥ mid | vert | triangle △ square □ prime ′ hbar ℏ ell ℓ ldots … dots … cdots … vdots ⋮ therefore ∴ because ∵ "
            + "langle ⟨ rangle ⟩ lfloor ⌊ rfloor ⌋ lceil ⌈ rceil ⌉ checkmark ✓ % % # # & & _ _ | ‖ bmod mod "
            + "alpha α beta β gamma γ delta δ epsilon ε varepsilon ε zeta ζ eta η theta θ vartheta ϑ iota ι kappa κ lambda λ mu μ nu ν xi ξ pi π varpi ϖ rho ρ varrho ϱ sigma σ varsigma ς tau τ upsilon υ phi φ varphi φ chi χ psi ψ omega ω "
            + "Gamma Γ Delta Δ Theta Θ Lambda Λ Xi Ξ Pi Π Sigma Σ Upsilon Υ Phi Φ Psi Ψ Omega Ω").split(" ");
        for (int i = 0; i < pairs.length; i += 2) SYMBOLS.put(pairs[i], pairs[i + 1]);
        for (String name : new String[]{",", ";", ":", " "}) SYMBOLS.put(name, " "); SYMBOLS.put("quad", "  "); SYMBOLS.put("qquad", "  ");
        SYMBOLS.put("{", String.valueOf(OPEN)); SYMBOLS.put("}", String.valueOf(SHUT)); SYMBOLS.put("lbrace", String.valueOf(OPEN)); SYMBOLS.put("rbrace", String.valueOf(SHUT));
    }
    /** Every command that is known becomes its sign; the others stay as they were written. A function keeps its distance: "2\\sin\\theta" is 2 sin θ. */
    private static String signs(String s) {
        java.util.regex.Matcher m = COMMAND.matcher(s); StringBuilder out = new StringBuilder(); int at = 0;
        while (m.find()) {
            out.append(s, at, m.start()); at = m.end(); String name = m.group(1), sign = SYMBOLS.get(name); boolean word = name.equals(sign) && name.length() > 1;
            if (word && out.length() > 0 && Character.isLetterOrDigit(out.charAt(out.length() - 1))) out.append(' ');
            out.append(sign == null ? m.group() : sign); if (word && at < s.length() && (Character.isLetterOrDigit(s.charAt(at)) || s.charAt(at) == '\\' || s.charAt(at) == EDGE)) out.append(' ');
        }
        return out.append(s, at, s.length()).toString();
    }
    private static final java.util.regex.Pattern RAISED = java.util.regex.Pattern.compile("([\\^_])(?:\\{ ?([-+]?)([0-9]{1,6}) ?\\}|([-+]?)([0-9]{1,6})(?![0-9]|[.,][0-9]))"), GROUP = java.util.regex.Pattern.compile("([\\^_])\\{([^{}]*)\\}");
    private static final String UP = "⁰¹²³⁴⁵⁶⁷⁸⁹⁻⁺", DOWN = "₀₁₂₃₄₅₆₇₈₉₋₊";
    /** What stands above or below the line: 10^{23} is 10²³ and H_2O is H₂O; longer parts keep brackets, because 2^(n+1) is not 2^n+1. */
    private static String raised(String s) {
        java.util.regex.Matcher m = RAISED.matcher(s); StringBuilder out = new StringBuilder(); int at = 0;
        while (m.find()) {
            out.append(s, at, m.start()); at = m.end(); String row = m.group(1).equals("^") ? UP : DOWN, sign = m.group(2) != null ? m.group(2) : m.group(4), digits = m.group(3) != null ? m.group(3) : m.group(5);
            if (!sign.isEmpty()) out.append(row.charAt(sign.equals("-") ? 10 : 11)); for (char c : digits.toCharArray()) out.append(row.charAt(c - '0'));
        }
        s = out.append(s, at, s.length()).toString(); m = GROUP.matcher(s); out = new StringBuilder(); at = 0;
        while (m.find()) { String in = m.group(2).trim(); boolean one = true; for (int i = 0; i < in.length(); i++) if (!Character.isLetterOrDigit(in.charAt(i))) one = false; out.append(s, at, m.start()).append(m.group(1)).append(one ? in : "(" + in + ")"); at = m.end(); }
        return out.append(s, at, s.length()).toString();
    }

    /**
     * Small models often answer with LaTeX ("$ \\frac{45}{60} = 0.75 $"). Show simple formulas as readable
     * text. Only text between math delimiters that contains a TeX command, ^, _ or = is changed, so
     * prices like "$5 and $10" stay as written. Anything not understood keeps its original characters.
     */
    static String plainMath(String text) {
        if (text == null || (text.indexOf('$') < 0 && text.indexOf("\\(") < 0 && text.indexOf("\\[") < 0)) return text;
        java.util.regex.Matcher m = MATH.matcher(text); StringBuffer out = new StringBuffer();
        while (m.find()) {
            String body = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3) != null ? m.group(3) : m.group(4);
            boolean math = body.indexOf('\\') >= 0 || body.indexOf('^') >= 0 || body.indexOf('_') >= 0 || body.indexOf('=') >= 0;
            m.appendReplacement(out, java.util.regex.Matcher.quoteReplacement(math ? texToText(body).trim() : m.group()));
        }
        m.appendTail(out);
        return out.toString();
    }

    static String texToText(String s) {
        String r = s;
        for (int round = 0; round < 4; round++) {
            String before = r;
            r = r.replaceAll("\\\\[dt]?frac\\{([^{}]*)\\}\\{([^{}]*)\\}", "($1)/($2)")
                 .replaceAll("\\\\sqrt\\{([^{}]*)\\}", "√($1)")
                 .replaceAll("\\\\(?:text|mathrm|mathbf|mathit|mathsf|operatorname|boxed|textbf|textit|mbox)\\{([^{}]*)\\}", EDGE + "$1" + EDGE);
            if (r.equals(before)) break;
        }
        // Simple fractions do not need brackets: (45)/(60) -> 45/60
        r = r.replaceAll("\\(([A-Za-z0-9.,\uE002]+)\\)/\\(([A-Za-z0-9.,\uE002]+)\\)", "$1/$2");
        r = signs(r.replaceAll("\\^ ?(?:\\{ ?\\\\circ ?\\}|\\\\circ(?![A-Za-z]))", "°"));      // "90^\\circ" is 90°
        r = raised(r).replace("{", "").replace("}", "").replace(OPEN, '{').replace(SHUT, '}').replace(String.valueOf(EDGE), "");
        return r.replaceAll(" {2,}", " ");
    }

    static Styled inline(String input) {
        StringBuilder out = new StringBuilder(); List<int[]> spans = new ArrayList<>();
        String[] lines = (input == null ? "" : input).split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out.append('\n');
            String line = lines[i]; int lineStart = out.length();
            String trimmed = line.replaceFirst("^\\s+", "");
            int indent = line.length() - trimmed.length();
            int heading = 0;
            while (heading < trimmed.length() && heading < 4 && trimmed.charAt(heading) == '#') heading++;
            if (heading > 0 && heading < trimmed.length() && trimmed.charAt(heading) == ' ') {
                appendInline(out, spans, trimmed.substring(heading + 1).trim());
                // Update 51: "#" and "##" are large headings, "###" and "####" smaller ones.
                spans.add(new int[]{lineStart, out.length(), heading <= 2 ? HEADING : SUBHEADING});
                continue;
            }
            // A line of only ---, *** or ___ is a dividing line, not text.
            if (trimmed.matches("(-{3,}|\\*{3,}|_{3,})\\s*")) {
                out.append("────────────");
                spans.add(new int[]{lineStart, out.length(), RULE});
                continue;
            }
            if ((trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("• ")) && trimmed.length() > 2) {
                out.append(indent >= 2 ? "    ◦ " : "• ");
                appendInline(out, spans, trimmed.substring(2).trim());
                spans.add(new int[]{lineStart, out.length(), BULLET});
                continue;
            }
            int digits = 0;
            while (digits < trimmed.length() && digits < 3 && Character.isDigit(trimmed.charAt(digits))) digits++;
            if (digits > 0 && trimmed.length() > digits + 1 && (trimmed.charAt(digits) == '.' || trimmed.charAt(digits) == ')') && trimmed.charAt(digits + 1) == ' ') {
                out.append(trimmed, 0, digits).append(". ");
                appendInline(out, spans, trimmed.substring(digits + 2).trim());
                spans.add(new int[]{lineStart, out.length(), NUMBER});
                continue;
            }
            appendInline(out, spans, line);
        }
        return new Styled(out.toString(), spans);
    }

    /** **bold**, *italic* and `code`; unmatched markers stay visible as typed. */
    private static void appendInline(StringBuilder out, List<int[]> spans, String s) {
        int i = 0;
        while (i < s.length()) {
            char c = s.charAt(i);
            if (c == '`') {
                int end = s.indexOf('`', i + 1);
                if (end > i + 1) { int start = out.length(); out.append(s, i + 1, end); spans.add(new int[]{start, out.length(), CODE}); i = end + 1; continue; }
            } else if (c == '*' && i + 1 < s.length() && s.charAt(i + 1) == '*') {
                int end = s.indexOf("**", i + 2);
                if (end > i + 2) {
                    int start = out.length(); appendInline(out, spans, s.substring(i + 2, end));
                    spans.add(new int[]{start, out.length(), BOLD}); i = end + 2; continue;
                }
            } else if (c == '*' && i + 1 < s.length() && !Character.isWhitespace(s.charAt(i + 1)) && s.charAt(i + 1) != '*'
                       && (i == 0 || !Character.isLetterOrDigit(s.charAt(i - 1)))) {
                // *italic*: opens before a word, closes right after one, on the same line. "2 * 3" and "a*b" stay as typed.
                int end = s.indexOf('*', i + 1);
                if (end > i + 1 && !Character.isWhitespace(s.charAt(end - 1)) && (end + 1 >= s.length() || s.charAt(end + 1) != '*')) {
                    int start = out.length(); appendInline(out, spans, s.substring(i + 1, end));
                    spans.add(new int[]{start, out.length(), ITALIC}); i = end + 1; continue;
                }
            }
            out.append(c); i++;
        }
    }
}
