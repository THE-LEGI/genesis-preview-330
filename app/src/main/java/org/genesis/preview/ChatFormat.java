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
    // Longer commands first, so "\\left" is never read as "\\le" + "ft".
    private static final String[][] SYMBOLS = {{"\\left", ""}, {"\\right", ""}, {"\\rightarrow", "→"}, {"\\times", "×"}, {"\\cdot", "·"}, {"\\div", "÷"},
        {"\\pm", "±"}, {"\\approx", "≈"}, {"\\neq", "≠"}, {"\\leq", "≤"}, {"\\geq", "≥"}, {"\\le", "≤"}, {"\\ge", "≥"}, {"\\pi", "π"},
        {"\\infty", "∞"}, {"\\to", "→"}, {"\\degree", "°"}, {"\\circ", "°"}, {"\\%", "%"}, {"\\,", " "}, {"\\;", " "}, {"\\!", ""}, {"\\quad", "  "}};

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
                 .replaceAll("\\\\(?:text|mathrm|mathbf|operatorname|boxed|textbf)\\{([^{}]*)\\}", "$1");
            if (r.equals(before)) break;
        }
        // Simple fractions do not need brackets: (45)/(60) -> 45/60
        r = r.replaceAll("\\(([A-Za-z0-9.,]+)\\)/\\(([A-Za-z0-9.,]+)\\)", "$1/$2");
        for (String[] pair : SYMBOLS) r = r.replace(pair[0], pair[1]);
        r = r.replace("^{2}", "²").replace("^{3}", "³").replace("^2", "²").replace("^3", "³").replaceAll("\\^\\{([^{}]*)\\}", "^$1");
        r = r.replace("{", "").replace("}", "");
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
