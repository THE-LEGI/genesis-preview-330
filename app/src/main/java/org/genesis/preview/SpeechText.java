package org.genesis.preview;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Update 32: turns a chat answer into natural spoken segments for any selected voice.
 * Markup, links and emojis are not read aloud; English numbers, money, units and common
 * abbreviations are spoken as words; pauses follow punctuation, lines and paragraphs, with a
 * short breath before long sentences. Pure Java so every rule is host-tested.
 */
final class SpeechText {
    private SpeechText() {}

    static final class Segment {
        final String text; final int pauseMs; final int ratePercent;
        Segment(String text, int pauseMs) { this(text, pauseMs, 100); }
        Segment(String text, int pauseMs, int ratePercent) { this.text = text; this.pauseMs = pauseMs; this.ratePercent = ratePercent; }
        @Override public String toString() { return text + " [" + pauseMs + "ms, " + ratePercent + "%]"; }
    }

    /** Gentle tempo variation (never more than 4%): short replies like "Sure." a little quicker, the closing sentence a little slower. */
    static int tempo(String sentence, boolean last) {
        int words = wordCount(sentence);
        if (last && words > 3) return 96;
        if (words <= 3) return 104;
        if (sentence.trim().endsWith("?")) return 98;
        return 100;
    }

    static final int MAX_DICTIONARY = 100;
    static final int MAX_ENTRY = 60;
    static final int PAUSE_SENTENCE = 420, PAUSE_QUESTION = 520, PAUSE_EXCLAIM = 460, PAUSE_ELLIPSIS = 650;
    static final int PAUSE_COLON = 380, PAUSE_SEMICOLON = 340, PAUSE_LINE = 350, PAUSE_PARAGRAPH = 800, PAUSE_COMMA = 180;
    static final int BREATH_MS = 120, BREATH_WORDS = 20;

    // ---------- owner pronunciation dictionary: one "word = spoken form" per line ----------
    static Map<String, String> dictionary(String raw) {
        Map<String, String> out = new LinkedHashMap<>();
        if (raw == null) return out;
        for (String line : raw.split("\n")) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String word = line.substring(0, eq).trim(), say = line.substring(eq + 1).trim();
            if (word.isEmpty() || say.isEmpty() || word.length() > MAX_ENTRY || say.length() > MAX_ENTRY) continue;
            if (!word.matches("[\\p{L}\\p{N}][\\p{L}\\p{N}'.+&-]*") || say.matches(".*[<>{}\\[\\]`].*")) continue;
            out.put(word.toLowerCase(Locale.ROOT), say);
            if (out.size() >= MAX_DICTIONARY) break;
        }
        return out;
    }

    // ---------- cleaning ----------
    /** The list of sources at the end of an answer: it is there to be tapped, not to be heard. */
    private static final Pattern SOURCES = Pattern.compile("\\n\\n(?:Sources|Quellen):\\n\\[1\\] [\\s\\S]*\\z");
    private static final Pattern CODE_BLOCK = Pattern.compile("```[\\s\\S]*?(?:```|\\z)");
    private static final Pattern MD_LINK = Pattern.compile("\\[([^\\]\\n]{1,200})\\]\\((?:https?://|www\\.)[^)\\s]{1,2000}\\)");
    private static final Pattern URL = Pattern.compile("(?:https?://|www\\.)[^\\s)]+");
    private static final Pattern INLINE_CODE = Pattern.compile("`([^`\\n]{0,200})`");
    private static final Pattern HEADING = Pattern.compile("^\\s{0,3}#{1,6}\\s+");
    private static final Pattern BULLET = Pattern.compile("^\\s*(?:[-*•+]|\\d{1,3}[.)])\\s+");
    private static final Pattern QUOTE = Pattern.compile("^\\s*>+\\s?");
    private static final Pattern RULE = Pattern.compile("^\\s*(?:[-*_]\\s*){3,}$");
    private static final Pattern TABLE_SEPARATOR = Pattern.compile("^\\s*\\|?\\s*:?-{2,}:?\\s*(?:\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$");

    /** Clean text for speech; lines are kept so the segmenter can pause between them. */
    static String clean(String text, String lang, Map<String, String> dictionary) {
        if (text == null) return "";
        boolean en = !"de".equals(lang);
        String s = text.replace("\r\n", "\n").replace('\r', '\n');
        s = SOURCES.matcher(s).replaceFirst("");
        s = CODE_BLOCK.matcher(s).replaceAll(Matcher.quoteReplacement("\n" + (en ? "The code is shown in the chat." : "Den Code siehst du im Chat.") + "\n"));
        s = MD_LINK.matcher(s).replaceAll("$1");
        s = URL.matcher(s).replaceAll(en ? "a link" : "ein Link");
        s = INLINE_CODE.matcher(s).replaceAll("$1");
        StringBuilder lines = new StringBuilder();
        for (String line : s.split("\n", -1)) {
            if (TABLE_SEPARATOR.matcher(line).matches() && line.contains("|")) continue;
            if (RULE.matcher(line).matches()) { lines.append('\n'); continue; }
            boolean structured = HEADING.matcher(line).find() || BULLET.matcher(line).find();
            line = HEADING.matcher(line).replaceFirst("");
            line = QUOTE.matcher(line).replaceFirst("");
            line = BULLET.matcher(line).replaceFirst("");
            if (line.contains("|")) { line = line.replaceAll("^\\s*\\|", "").replaceAll("\\|\\s*$", "").replaceAll("\\s*\\|\\s*", ", "); structured = true; }
            line = line.replace("**", "").replace("__", "").replace("~~", "");
            line = line.replaceAll("(?<![\\p{L}\\p{N}])[*_]([^*_\\n]{1,200})[*_](?![\\p{L}\\p{N}])", "$1");
            line = line.replaceAll("(?<=\\p{L})_(?=\\p{L})", " ");
            line = line.trim();
            if (structured && !line.isEmpty() && !endsSentence(line)) line = line + ".";
            lines.append(line).append('\n');
        }
        s = lines.toString();
        s = s.replaceAll("\\s+[—–]\\s+|\\s*—\\s*", ", ");
        s = s.replaceAll("\\s\\(([^()\\n]{1,120})\\)", ", $1,").replaceAll(",([.!?;:])", "$1").replaceAll("([:;]),", "$1");
        s = s.replaceAll("[\"“”„«»]", "");
        s = mathSigns(s, en);
        if (en) s = symbolsEnglish(s);
        s = dropPictographs(s);
        s = applyDictionary(s, dictionary);
        if (en) { s = abbreviationsEnglish(s); s = numbersEnglish(s); s = capitalWords(s, dictionary); }
        s = s.replace("*", "").replace("#", " ").replace("_", " ").replace("~", " ");
        s = s.replaceAll("[ \\t\\u00a0]+", " ").replaceAll(" +([,.!?;:])", "$1").replaceAll("\\n{3,}", "\n\n");
        StringBuilder trimmed = new StringBuilder();
        for (String line : s.split("\n", -1)) trimmed.append(line.trim()).append('\n');
        return trimmed.toString().replaceAll("\\n{3,}", "\n\n").trim();
    }

    private static boolean endsSentence(String line) {
        char c = line.charAt(line.length() - 1);
        return ".!?:;…".indexOf(c) >= 0;
    }

    private static String dropPictographs(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); ) {
            int cp = s.codePointAt(i); i += Character.charCount(cp);
            boolean picture = (cp >= 0x1F000 && cp <= 0x1FAFF) || (cp >= 0x2600 && cp <= 0x27BF) || (cp >= 0x2B00 && cp <= 0x2BFF)
                || (cp >= 0x2190 && cp <= 0x21FF) || (cp >= 0x2300 && cp <= 0x23FF) || cp == 0xFE0F || cp == 0xFE0E || cp == 0x200D || cp == 0x20E3
                || (cp >= 0xE0020 && cp <= 0xE007F);
            if (!picture) out.appendCodePoint(cp);
        }
        return out.toString();
    }

    private static String applyDictionary(String s, Map<String, String> dictionary) {
        if (dictionary == null || dictionary.isEmpty()) return s;
        for (Map.Entry<String, String> e : dictionary.entrySet()) {
            Pattern p = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(e.getKey()) + "(?![\\p{L}\\p{N}])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            s = p.matcher(s).replaceAll(Matcher.quoteReplacement(e.getValue()));
        }
        return s;
    }

    // ---------- signs of mathematics (Update 78: her exact answers use them) ----------
    private static final String UP = "⁰¹²³⁴⁵⁶⁷⁸⁹", DOWN = "₀₁₂₃₄₅₆₇₈₉";
    private static final Pattern SIGNS = Pattern.compile("[²³⁴⁵⁶⁷⁸⁹⁰¹⁻√∛π∞≈≠≤≥±÷×·−′″₀₁₂₃₄₅₆₇₈₉∫°^]");
    private static final String[][] SQUARE = {{"mm", "millimeters", "millimeter"}, {"cm", "centimeters", "zentimeter"}, {"dm", "decimeters", "dezimeter"}, {"km", "kilometers", "kilometer"}, {"m", "meters", "meter"}, {"ft", "feet", "fuß"}, {"in", "inches", "zoll"}};

    /** "x² ≈ 7.07" as words, in both languages. The voices of phones read such signs differently or leave them out. */
    static String mathSigns(String s, boolean en) {
        if (!SIGNS.matcher(s).find()) return s;
        for (String[] u : SQUARE) {
            s = s.replaceAll("(?<=[\\d\\s])" + u[0] + "²", Matcher.quoteReplacement(en ? " square " + u[1] : " Quadrat" + u[2])).replaceAll("(?<=[\\d\\s])" + u[0] + "³", Matcher.quoteReplacement(en ? " cubic " + u[1] : " Kubik" + u[2]));
        }
        s = s.replaceAll("([a-zA-Z])[′']{1}\\((\\w)\\)", en ? "$1 prime of $2" : "$1 Strich von $2").replaceAll("([a-zA-Z])(?:″|′′)\\((\\w)\\)", en ? "$1 double prime of $2" : "$1 zwei Strich von $2");
        s = s.replaceAll("(?<=\\d)(?=[a-zA-Z](?![a-zA-Z]))", " ").replaceAll("(?<=[\\d)²³⁴⁵⁶⁷⁸⁹πx])/(?=[\\d(√πx])", en ? " over " : " durch ");        // 5x is "5 x", x³/6 is "x cubed over 6"
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i); int up = UP.indexOf(c), low = DOWN.indexOf(c);
            if (up >= 0 || c == '⁻') {
                StringBuilder n = new StringBuilder(); int k = i;
                for (; k < s.length() && (UP.indexOf(s.charAt(k)) >= 0 || s.charAt(k) == '⁻'); k++) n.append(s.charAt(k) == '⁻' ? (en ? "minus " : "minus ") : String.valueOf(UP.indexOf(s.charAt(k))));
                String p = n.toString(); out.append(en ? "2".equals(p) ? " squared" : "3".equals(p) ? " cubed" : " to the power of " + p : " hoch " + p); i = k - 1;
                if (k < s.length() && (Character.isLetterOrDigit(s.charAt(k)) || s.charAt(k) == '(')) out.append(' ');
                continue;
            }
            if (low >= 0) { out.append(' ').append(low); if (i + 1 < s.length() && DOWN.indexOf(s.charAt(i + 1)) < 0 && Character.isLetterOrDigit(s.charAt(i + 1))) out.append(' '); continue; }
            String w = null;
            switch (c) {
                case '√': w = en ? "square root of" : "Wurzel aus"; break;
                case '∛': w = en ? "cube root of" : "dritte Wurzel aus"; break;
                case 'π': w = en ? "pie" : "Pi"; break;
                case '∞': w = en ? "infinity" : "unendlich"; break;
                case '≈': w = en ? "is about" : "ist ungefähr"; break;
                case '≠': w = en ? "is not" : "ist nicht"; break;
                case '≤': w = en ? "is at most" : "ist höchstens"; break;
                case '≥': w = en ? "is at least" : "ist mindestens"; break;
                case '^': w = en ? "to the power of" : "hoch"; break;
                case '±': w = en ? "plus or minus" : "plus minus"; break;
                case '÷': w = en ? "divided by" : "geteilt durch"; break;
                case '×': case '·': w = en ? "times" : "mal"; break;
                case '−': w = "minus"; break;
                case '∫': w = en ? "integral of" : "Integral von"; break;
                default: break;
            }
            if (w == null) { out.append(c); continue; }
            if (c == '·' && !(i > 0 && i + 1 < s.length() && !Character.isWhitespace(s.charAt(i - 1)) && !Character.isWhitespace(s.charAt(i + 1)))) { out.append(c); continue; }      // " · " between two words is a pause, not a sum
            if (out.length() > 0 && !Character.isWhitespace(out.charAt(out.length() - 1)) && "([".indexOf(out.charAt(out.length() - 1)) < 0) out.append(' ');
            out.append(w); if (i + 1 < s.length() && !Character.isWhitespace(s.charAt(i + 1)) && ".,;:!?)]".indexOf(s.charAt(i + 1)) < 0) out.append(' ');
        }
        s = out.toString();
        return en ? s : s.replaceAll("\\s=\\s", " gleich ");
    }

    // ---------- English symbols, abbreviations, units ----------
    private static String symbolsEnglish(String s) {
        s = s.replaceAll("\\s*(?:→|->|=>)\\s*", " to ");
        s = s.replaceAll("\\s+&\\s+", " and ");
        s = s.replaceAll("(?<=\\p{L})&(?=\\p{L})", " and ");
        s = s.replaceAll("(\\d)\\s*×\\s*(\\d)", "$1 times $2");
        s = s.replaceAll("(?<=\\s|^)\\+(?=\\s)", "plus");
        s = s.replaceAll("\\s=\\s", " equals ");
        s = s.replaceAll("(?<=\\s|^)~\\s?(?=\\d)", "about ");
        s = s.replaceAll("(?<=\\s|^)#(?=\\d)", "number ");
        s = s.replaceAll("(?<=\\p{L})(?<!\\d\\s{0,2}[a-zA-Z]{1,3})/(?=\\p{L})", " or ");        // "and/or", but not 120 km/h
        s = s.replace("…", "...");
        return s;
    }

    private static final String[][] ABBREVIATIONS = {
        {"e.g.", "for example"}, {"i.e.", "that is"}, {"etc.", "and so on"}, {"vs.", "versus"}, {"approx.", "approximately"},
        {"Dr.", "Doctor"}, {"Mr.", "Mister"}, {"Mrs.", "Missus"}, {"Ms.", "Miz"}, {"St.", "Saint"}, {"Jr.", "Junior"},
        {"min.", "minutes"}, {"sec.", "seconds"}, {"hrs.", "hours"}, {"ca.", "about"}, {"w/", "with"}, {"w/o", "without"}
    };

    private static String abbreviationsEnglish(String s) {
        for (String[] a : ABBREVIATIONS) {
            Pattern p = Pattern.compile("(?<![\\p{L}\\p{N}])" + Pattern.quote(a[0]) + "(?=\\s|$|[,;:!?])");
            // An abbreviation's own dot never ends the sentence ("etc." at the end keeps one full stop).
            Matcher m = p.matcher(s); StringBuffer out = new StringBuffer();
            while (m.find()) {
                int after = m.end(); boolean end = after >= s.length() || (s.charAt(after) == '\n') || (after + 1 < s.length() && Character.isUpperCase(s.charAt(after + 1)) && s.charAt(after) == ' ');
                String word = a[1] + (end && a[0].endsWith(".") && "etc.".equals(a[0]) ? "." : "");
                m.appendReplacement(out, Matcher.quoteReplacement(word));
            }
            m.appendTail(out); s = out.toString();
        }
        s = s.replaceAll("(?<![\\p{L}])vs(?![\\p{L}])", "versus");
        s = s.replaceAll("(?<![\\p{L}])No\\.\\s?(?=\\d)", "number ");
        return s;
    }

    private static final String[][] UNITS = {
        {"km/h", "kilometers per hour", "kilometer per hour"}, {"m/s", "meters per second", "meter per second"}, {"mph", "miles per hour", "mile per hour"},
        {"°C", "degrees Celsius", "degree Celsius"}, {"°F", "degrees Fahrenheit", "degree Fahrenheit"}, {"°", "degrees", "degree"},
        {"%", "percent", "percent"}, {"km", "kilometers", "kilometer"}, {"kg", "kilograms", "kilogram"}, {"cm", "centimeters", "centimeter"},
        {"mm", "millimeters", "millimeter"}, {"ml", "milliliters", "milliliter"}, {"mg", "milligrams", "milligram"},
        {"GB", "gigabytes", "gigabyte"}, {"MB", "megabytes", "megabyte"}, {"KB", "kilobytes", "kilobyte"}, {"TB", "terabytes", "terabyte"},
        {"GHz", "gigahertz", "gigahertz"}, {"MHz", "megahertz", "megahertz"}, {"kWh", "kilowatt hours", "kilowatt hour"},
        {"lbs", "pounds", "pound"}, {"ft", "feet", "foot"}, {"mi", "miles", "mile"}, {"h", "hours", "hour"}, {"ms", "milliseconds", "millisecond"}
    };

    // ---------- English numbers ----------
    private static final String[] ONES = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten",
        "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen"};
    private static final String[] TENS = {"", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety"};

    static String words(long n) {
        if (n < 0) return "minus " + words(-n);
        if (n < 20) return ONES[(int) n];
        if (n < 100) return TENS[(int) (n / 10)] + (n % 10 == 0 ? "" : "-" + ONES[(int) (n % 10)]);
        if (n < 1000) return ONES[(int) (n / 100)] + " hundred" + (n % 100 == 0 ? "" : " " + words(n % 100));
        String[] names = {"thousand", "million", "billion", "trillion"}; long[] sizes = {1000L, 1000000L, 1000000000L, 1000000000000L};
        for (int i = sizes.length - 1; i >= 0; i--)
            if (n >= sizes[i]) return words(n / sizes[i]) + " " + names[i] + (n % sizes[i] == 0 ? "" : " " + words(n % sizes[i]));
        return Long.toString(n);
    }

    static String ordinal(long n) {
        String w = words(n);
        String[][] irregular = {{"one", "first"}, {"two", "second"}, {"three", "third"}, {"five", "fifth"}, {"eight", "eighth"}, {"nine", "ninth"}, {"twelve", "twelfth"}};
        for (String[] r : irregular) if (w.endsWith(r[0])) return w.substring(0, w.length() - r[0].length()) + r[1];
        if (w.endsWith("y")) return w.substring(0, w.length() - 1) + "ieth";
        return w + "th";
    }

    static String year(int y) {
        if (y >= 2000 && y <= 2009) return words(y);
        if (y % 100 == 0) return words(y / 100) + " hundred";
        int hi = y / 100, lo = y % 100;
        return words(hi) + " " + (lo < 10 ? "oh " + words(lo) : words(lo));
    }

    private static String digits(String d) {
        StringBuilder out = new StringBuilder();
        for (char c : d.toCharArray()) if (Character.isDigit(c)) { if (out.length() > 0) out.append(' '); out.append(ONES[c - '0']); }
        return out.toString();
    }

    private static String number(String raw) {
        String plain = raw.replace(",", "");
        boolean negative = plain.startsWith("-"); if (negative) plain = plain.substring(1);
        String whole = plain, fraction = "";
        int dot = plain.indexOf('.'); if (dot >= 0) { whole = plain.substring(0, dot); fraction = plain.substring(dot + 1); }
        if (whole.isEmpty()) whole = "0";
        String spoken = whole.length() > 13 ? digits(whole) : words(Long.parseLong(whole));
        if (!fraction.isEmpty()) spoken += " point " + digits(fraction);
        return (negative ? "minus " : "") + spoken;
    }

    private static boolean singular(String raw) { return raw.replace(",", "").matches("-?0*1(?:\\.0+)?"); }

    private static final Pattern MONEY = Pattern.compile("([$€£])\\s?(\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.(\\d{1,2}))?(?!\\d)|(\\d{1,3}(?:,\\d{3})+|\\d+)(?:[.,](\\d{1,2}))?\\s?([€£])");
    private static final Pattern TIME = Pattern.compile("(?<![\\d:])([01]?\\d|2[0-3]):([0-5]\\d)(?![\\d:])(\\s?([AaPp])\\.?[Mm](?:\\.(?=\\s+\\p{Ll}))?(?![\\p{L}]))?");
    private static final Pattern ORDINAL = Pattern.compile("(?<![\\d.,])(\\d{1,9})(st|nd|rd|th)(?![\\p{L}])");
    private static final Pattern YEAR = Pattern.compile("(?<![\\d.,$€£#-])(1[1-9]\\d\\d|20\\d\\d)(s)?(?![\\d.,]?\\d)(?!\\s?(?:%|°|km|kg|cm|mm|GB|MB|people|users|times|items|euros|dollars))");
    private static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}\\d.,])(-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?)(?![\\d])");

    private static String numbersEnglish(String s) {
        s = replace(MONEY, s, m -> {
            String symbol = m.group(1) != null ? m.group(1) : m.group(6), whole = m.group(1) != null ? m.group(2) : m.group(4), cents = m.group(1) != null ? m.group(3) : m.group(5);
            String unit = "$".equals(symbol) ? "dollar" : "€".equals(symbol) ? "euro" : "pound";
            String out = number(whole) + " " + unit + (singular(whole) ? "" : "s");
            if (cents != null && Integer.parseInt(cents.length() == 1 ? cents + "0" : cents) > 0) {
                int c = Integer.parseInt(cents.length() == 1 ? cents + "0" : cents);
                out += " and " + words(c) + " " + ("€".equals(symbol) ? "cent" : "$".equals(symbol) ? "cent" : "penny") + (c == 1 ? "" : "€".equals(symbol) || "$".equals(symbol) ? "s" : "").replace("pennys", "pence");
                if ("£".equals(symbol) && c != 1) out = out.replace("penny", "pence");
            }
            return out;
        });
        s = replace(TIME, s, m -> {
            int h = Integer.parseInt(m.group(1)), min = Integer.parseInt(m.group(2));
            String suffix = m.group(4) == null ? "" : (Character.toLowerCase(m.group(4).charAt(0)) == 'a' ? " AM" : " PM");
            String minutes = min == 0 ? (suffix.isEmpty() ? " o'clock" : "") : " " + (min < 10 ? "oh " + words(min) : words(min));
            return words(h) + minutes + suffix;
        });
        s = replace(ORDINAL, s, m -> ordinal(Long.parseLong(m.group(1))));
        s = replace(YEAR, s, m -> {
            String y = year(Integer.parseInt(m.group(1)));
            if (m.group(2) != null) y = y.endsWith("y") ? y.substring(0, y.length() - 1) + "ies" : y + "s";
            return y;
        });
        for (String[] u : UNITS) {
            Pattern p = Pattern.compile("(?<![\\p{L}\\d.,])(-?(?:\\d{1,3}(?:,\\d{3})+|\\d+)(?:\\.\\d+)?)\\s?" + Pattern.quote(u[0]) + "(?![\\p{L}\\d])");
            s = replace(p, s, m -> number(m.group(1)) + " " + (singular(m.group(1)) ? u[2] : u[1]));
        }
        s = s.replaceAll("(?<![\\p{L}\\d])(\\d+)\\s?-\\s?(\\d+)(?![\\d])", "$1 to $2");
        s = replace(NUMBER, s, m -> number(m.group(1)));
        return s;
    }

    /** Words in capitals (5+ letters with a vowel) are read as words, not spelled: GENESIS → Genesis. */
    private static String capitalWords(String s, Map<String, String> dictionary) {
        Matcher m = Pattern.compile("(?<![\\p{L}])(\\p{Lu}{5,})(?![\\p{L}])").matcher(s); StringBuffer out = new StringBuffer();
        while (m.find()) {
            String w = m.group(1); boolean vowel = w.matches(".*[AEIOUY].*");
            String r = vowel && (dictionary == null || !dictionary.containsKey(w.toLowerCase(Locale.ROOT))) ? w.charAt(0) + w.substring(1).toLowerCase(Locale.ROOT) : w;
            m.appendReplacement(out, Matcher.quoteReplacement(r));
        }
        m.appendTail(out); return out.toString();
    }

    private interface Rewrite { String apply(Matcher m); }
    private static String replace(Pattern p, String s, Rewrite r) {
        Matcher m = p.matcher(s); StringBuffer out = new StringBuffer();
        while (m.find()) m.appendReplacement(out, Matcher.quoteReplacement(r.apply(m)));
        m.appendTail(out); return out.toString();
    }

    // ---------- segmentation with pauses ----------
    private static final Pattern SENTENCE_END = Pattern.compile("(\\.{3}|[.!?]+[\"')\\]]*)(?=\\s+|$)");

    /**
     * Speech segments with the pause to keep after each. pausePercent (50-150) scales all pauses.
     * limit is the engine's maximum input per utterance. Throws for empty or oversized text.
     */
    static List<Segment> segments(String text, String lang, Map<String, String> dictionary, int pausePercent, int limit) {
        return segments(text, lang, dictionary, pausePercent, limit, 100);
    }

    enum Tone { WARM, BRIGHT, GENTLE }
    private static final Pattern BRIGHT_WORDS = Pattern.compile("(?i)(?<![\\p{L}])(great|awesome|amazing|congratulations|congrats|yay|fantastic|wonderful|exciting|excited|perfect|love it|well done|super|toll|super|klasse|glückwunsch|wunderbar|perfekt)(?![\\p{L}])");
    private static final Pattern GENTLE_WORDS = Pattern.compile("(?i)(?<![\\p{L}])(sorry|unfortunately|sadly|sad|loss|grief|condolences|difficult|careful|warning|danger|dangerous|hurt|pain|sick|afraid|worried|important|leider|traurig|vorsicht|achtung|schwierig|tut mir leid|wichtig)(?![\\p{L}])");

    /** The answer's overall mood decides tempo and pause length: lively, warm (default) or gentle. */
    static Tone tone(String cleaned) {
        int bright = count(BRIGHT_WORDS, cleaned), gentle = count(GENTLE_WORDS, cleaned);
        for (int i = 0; i < cleaned.length(); i++) if (cleaned.charAt(i) == '!') bright++;
        if (gentle >= 1 && gentle >= bright) return Tone.GENTLE;
        if (bright >= 2) return Tone.BRIGHT;
        return Tone.WARM;
    }
    private static int count(Pattern p, String s) { Matcher m = p.matcher(s); int n = 0; while (m.find()) n++; return n; }

    /** Repeatable small variation (±12%) so no two pauses sound machine-identical. */
    static int jitter(String sentence, int index) {
        int h = sentence.hashCode() * 31 + index * 0x9E3779B1;
        h ^= (h >>> 16); h *= 0x45d9f3b; h ^= (h >>> 16);
        return Math.floorMod(h, 25) - 12;
    }

    /**
     * speedPercent is the chosen speaking speed: faster speech uses proportionally shorter pauses,
     * slower speech longer ones (square-root scaling, as people do).
     */
    static List<Segment> segments(String text, String lang, Map<String, String> dictionary, int pausePercent, int limit, int speedPercent) {
        if (text == null || text.length() > VoicePolicy.MAX_TEXT || limit < 40) throw new IllegalArgumentException("Invalid speech text or limit");
        String cleaned = clean(text, lang, dictionary);
        if (cleaned.trim().isEmpty()) throw new IllegalArgumentException("No speech text");
        Tone tone = tone(cleaned);
        double speed = Math.max(60, Math.min(150, speedPercent));
        double scale = Math.max(50, Math.min(150, pausePercent)) / 100.0 * Math.sqrt(100.0 / speed)
            * (tone == Tone.BRIGHT ? 0.9 : tone == Tone.GENTLE ? 1.15 : 1.0);
        int toneRate = tone == Tone.BRIGHT ? 3 : tone == Tone.GENTLE ? -4 : 0;
        List<String> parts = new ArrayList<>(); List<Integer> pauses = new ArrayList<>();
        String[] paragraphs = cleaned.split("\\n\\s*\\n");
        for (int p = 0; p < paragraphs.length; p++) {
            String[] lines = paragraphs[p].split("\\n");
            for (int l = 0; l < lines.length; l++) {
                String line = lines[l].trim(); if (line.isEmpty()) continue;
                Matcher m = SENTENCE_END.matcher(line); int start = 0;
                while (m.find()) {
                    String sentence = line.substring(start, m.end()).trim();
                    if (!sentence.isEmpty()) addSentence(parts, pauses, sentence, pauseFor(m.group(1)), limit);
                    start = m.end();
                }
                String rest = line.substring(start).trim();
                if (!rest.isEmpty()) addSentence(parts, pauses, rest, pauseFor(rest), limit);
                if (!pauses.isEmpty()) pauses.set(pauses.size() - 1, Math.max(pauses.get(pauses.size() - 1), PAUSE_LINE));
            }
            if (!pauses.isEmpty() && p < paragraphs.length - 1) pauses.set(pauses.size() - 1, Math.max(pauses.get(pauses.size() - 1), PAUSE_PARAGRAPH));
        }
        if (parts.isEmpty()) throw new IllegalArgumentException("No speech text");
        List<Segment> out = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) {
            int pause = pauses.get(i);
            if (i + 1 < parts.size() && wordCount(parts.get(i + 1)) >= BREATH_WORDS) pause += BREATH_MS;   // a breath before a long sentence
            if (i == parts.size() - 1) pause = 0;
            boolean lastOfSentence = pauses.get(i) != PAUSE_COMMA;
            int ms = (int) Math.round(pause * scale * (100 + jitter(parts.get(i), i)) / 100.0);
            int rate = (lastOfSentence ? tempo(parts.get(i), i == parts.size() - 1) : 100) + toneRate;
            out.add(new Segment(parts.get(i), ms, Math.max(94, Math.min(106, rate))));
        }
        return out;
    }

    private static int pauseFor(String end) {
        String e = end.replaceAll("[\"')\\]]+$", "");
        if (e.endsWith("...")) return PAUSE_ELLIPSIS;
        if (e.endsWith("?")) return PAUSE_QUESTION;
        if (e.endsWith("!")) return PAUSE_EXCLAIM;
        if (e.endsWith(":")) return PAUSE_COLON;
        if (e.endsWith(";")) return PAUSE_SEMICOLON;
        if (e.endsWith(".")) return PAUSE_SENTENCE;
        return PAUSE_LINE;
    }

    static int wordCount(String s) { String t = s.trim(); return t.isEmpty() ? 0 : t.split("\\s+").length; }

    /** Over-long sentences split at a comma, semicolon or conjunction near the limit, with a short comma pause. */
    private static void addSentence(List<String> parts, List<Integer> pauses, String sentence, int pause, int limit) {
        String s = sentence;
        while (s.length() > limit) {
            int cut = -1;
            for (int i = limit; i > limit / 2; i--) {
                char c = s.charAt(i - 1);
                if ((c == ',' || c == ';') && i < s.length() && s.charAt(i) == ' ') { cut = i; break; }
            }
            if (cut < 0) { int and = s.lastIndexOf(" and ", limit); if (and > limit / 2) cut = and; }
            if (cut < 0) { int space = s.lastIndexOf(' ', limit); cut = space > limit / 2 ? space : limit; }
            if (Character.isHighSurrogate(s.charAt(cut - 1))) cut--;
            parts.add(s.substring(0, cut).trim()); pauses.add(PAUSE_COMMA);
            s = s.substring(cut).trim();
        }
        if (!s.isEmpty()) { parts.add(s); pauses.add(pause); }
    }
}
