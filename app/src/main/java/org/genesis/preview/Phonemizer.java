package org.genesis.preview;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Update 47: English text to the sounds the natural voice speaks.
 *
 * The voice model was trained on sounds written by the Misaki project (hexgrad/misaki, Apache-2.0).
 * This class follows Misaki's dictionary rules in plain Java: the word list in assets/voice/lexicon.tsv,
 * "the" and "to" before vowels, endings (-s, -ed, -ing), spelled abbreviations and joined words.
 * Misaki uses a grammar model to tell "a record" from "to record"; here a few neighbour words decide.
 * A word nobody listed is split into known words, and as the last step read by simple letter rules.
 *
 * No Android classes: it runs in the host tests exactly as on the phone. Not thread-safe; one voice thread uses it.
 */
final class Phonemizer {
    private static final String VOWELS = "AIOQWYaiuæɑɒɔəɛɜɪʊʌᵻ";
    private static final String CONSONANTS = "bdfhjklmnpstvwzðŋɡɹɾʃʒʤʧθ";
    private static final String US_TAUS = "AIOWYiuæɑəɛɪɹʊʌ";
    private static final String DIPHTHONGS = "AIOQWYʤʧ";
    private static final String PUNCTS = ";:,.!?—…";
    /** Every sign the voice model knows; anything else is dropped before speaking. */
    private static final String ALLOWED = ";:,.!?—… " + VOWELS + CONSONANTS + "ˈˌᵊɐT";
    private static final char PRIMARY = 'ˈ', SECONDARY = 'ˌ';

    private final byte[] data;
    private final int[] lines;
    /** Words of the last call that were not in the word list (read by splitting or by letter rules). */
    final List<String> guessed = new ArrayList<>();

    Phonemizer(byte[] lexicon) {
        data = lexicon;
        int n = 0;
        for (byte b : data) if (b == '\n') n++;
        lines = new int[n];
        int at = 0, i = 0;
        for (int p = 0; p < data.length && i < n; p++) if (data[p] == '\n') { lines[i++] = at; at = p + 1; }
    }

    static Phonemizer load(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(5 << 20);
        byte[] buffer = new byte[1 << 16];
        for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
        return new Phonemizer(out.toByteArray());
    }

    int size() { return lines.length; }

    // ---------------------------------------------------------------- word list

    /** {flag, value} of the exact word, or null. The file is sorted by the bytes of the word. */
    private String[] find(String word) {
        byte[] key = word.getBytes(StandardCharsets.UTF_8);
        int lo = 0, hi = lines.length - 1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1, p = lines[mid], c = 0, k = 0;
            while (true) {
                boolean endKey = k == key.length, endLine = data[p] == '\t';
                if (endKey || endLine) { c = endKey && endLine ? 0 : endKey ? -1 : 1; break; }
                int a = key[k] & 0xff, b = data[p] & 0xff;
                if (a != b) { c = a < b ? -1 : 1; break; }
                k++; p++;
            }
            if (c == 0) {
                int flag = p + 1, start = flag + 2, end = start;
                while (data[end] != '\n') end++;
                return new String[]{String.valueOf((char) data[flag]), new String(data, start, end - start, StandardCharsets.UTF_8)};
            }
            if (c < 0) hi = mid - 1; else lo = mid + 1;
        }
        return null;
    }

    private static String capitalize(String w) { return w.isEmpty() ? w : w.substring(0, 1).toUpperCase(Locale.ROOT) + w.substring(1).toLowerCase(Locale.ROOT); }

    /** Misaki also finds "Hello" under "hello" and "paris" under "Paris". */
    private static String counterpart(String w) {
        if (w.length() < 2) return null;
        String lower = w.toLowerCase(Locale.ROOT);
        if (w.equals(lower)) { String cap = capitalize(w); return cap.equals(w) ? null : cap; }
        return w.equals(capitalize(w)) ? lower : null;
    }

    private String entry(String word, char flag) {
        String[] e = find(word);
        if (e != null && e[0].charAt(0) == flag) return e[1];
        String other = counterpart(word);
        if (other != null) { e = find(other); if (e != null && e[0].charAt(0) == flag) return e[1]; }
        return null;
    }
    private String gold(String word) { return entry(word, 'G'); }
    private String silver(String word) { return entry(word, 'S'); }
    private boolean listed(String word) { return gold(word) != null || silver(word) != null; }

    private static String variant(String value, String tag) {
        for (String part : value.split(";")) { int eq = part.indexOf('='); if (eq > 0 && part.substring(0, eq).equals(tag)) return part.substring(eq + 1); }
        return null;
    }

    // ---------------------------------------------------------------- stress

    private static boolean hasVowel(String ps) { for (int i = 0; i < ps.length(); i++) if (VOWELS.indexOf(ps.charAt(i)) >= 0) return true; return false; }
    private static boolean stressed(String ps) { return ps.indexOf(PRIMARY) >= 0 || ps.indexOf(SECONDARY) >= 0; }

    /** Moves every stress mark to just before the next vowel. */
    private static String restress(String ps) {
        int n = ps.length();
        double[] key = new double[n];
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) {
            key[i] = i; order[i] = i;
            char c = ps.charAt(i);
            if (c == PRIMARY || c == SECONDARY) for (int j = i; j < n; j++) if (VOWELS.indexOf(ps.charAt(j)) >= 0) { key[i] = j - 0.5; break; }
        }
        Arrays.sort(order, (a, b) -> Double.compare(key[a], key[b]));
        StringBuilder out = new StringBuilder(n);
        for (int i : order) out.append(ps.charAt(i));
        return out.toString();
    }

    static String applyStress(String ps, Double stress) {
        if (ps == null || stress == null) return ps;
        double s = stress;
        boolean primary = ps.indexOf(PRIMARY) >= 0, secondary = ps.indexOf(SECONDARY) >= 0;
        if (s < -1) return ps.replace(String.valueOf(PRIMARY), "").replace(String.valueOf(SECONDARY), "");
        if (s == -1 || ((s == 0 || s == -0.5) && primary)) return ps.replace(String.valueOf(SECONDARY), "").replace(PRIMARY, SECONDARY);
        if ((s == 0 || s == 0.5 || s == 1) && !primary && !secondary) return hasVowel(ps) ? restress(SECONDARY + ps) : ps;
        if (s >= 1 && !primary && secondary) return ps.replace(SECONDARY, PRIMARY);
        if (s > 1 && !primary && !secondary) return hasVowel(ps) ? restress(PRIMARY + ps) : ps;
        return ps;
    }

    private static int weight(String ps) { int w = 0; for (int i = 0; i < ps.length(); i++) w += DIPHTHONGS.indexOf(ps.charAt(i)) >= 0 ? 2 : 1; return w; }

    // ---------------------------------------------------------------- one word

    /** What follows the word: null = a pause or the end, TRUE = a vowel sound, FALSE = a consonant. */
    private static final class Context { Boolean vowel; boolean to; }

    private static boolean ascii(String w) {
        for (int i = 0; i < w.length(); i++) { char c = w.charAt(i); if (!(c == '\'' || c == '-' || (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z'))) return false; }
        return true;
    }
    private static boolean alpha(String w) {
        if (w.isEmpty()) return false;
        for (int i = 0; i < w.length(); i++) if (!Character.isLetter(w.charAt(i))) return false;
        return true;
    }
    private static boolean upper(String w) { return w.equals(w.toUpperCase(Locale.ROOT)); }
    private static boolean lower(String w) { return w.equals(w.toLowerCase(Locale.ROOT)); }

    /** Spelled letter by letter, the last letter carries the main stress (USB, AI, GPS). */
    private String letters(String word) {
        StringBuilder all = new StringBuilder();
        for (int i = 0; i < word.length(); i++) {
            char c = word.charAt(i);
            if (!Character.isLetter(c)) continue;
            String[] e = find(String.valueOf(Character.toUpperCase(c)));
            if (e == null) return null;
            all.append(e[1]);
        }
        if (all.length() == 0) return null;
        String ps = applyStress(all.toString(), 0.0);
        int last = ps.lastIndexOf(SECONDARY);
        return last < 0 ? ps : ps.substring(0, last) + PRIMARY + ps.substring(last + 1);
    }

    private String special(String word, String tag, Double stress, Context ctx) {
        switch (word) {
            case "a": case "A": return "DT".equals(tag) ? "ɐ" : "ˈA";
            case "am": case "Am": case "AM":
                if ("AM".equals(word)) return letters(word);
                if (ctx.vowel == null || !"am".equals(word) || (stress != null && stress > 0)) return gold("am");
                return "ɐm";
            case "an": case "An": return "ɐn";
            case "I": return SECONDARY + "I";
            case "to": case "To": return ctx.vowel == null ? gold("to") : ctx.vowel ? "tʊ" : "tə";
            case "in": case "In": return (ctx.vowel == null ? String.valueOf(PRIMARY) : "") + "ɪn";
            case "the": case "The": return Boolean.TRUE.equals(ctx.vowel) ? "ði" : "ðə";
            case "vs": case "Vs": case "VS": return lookup("versus", null, null, ctx);
            case "used": case "Used": case "USED": {
                String v = gold("used");
                if (v == null) return null;
                String pick = variant(v, ctx.to ? "VBD" : "DEFAULT");
                return pick == null ? v : pick;
            }
            case "%": return lookup("percent", null, null, ctx);
            case "&": return lookup("and", null, null, ctx);
            case "+": return lookup("plus", null, null, ctx);
            case "@": return lookup("at", null, null, ctx);
            default: return null;
        }
    }

    private static String parent(String tag) {
        if (tag == null) return null;
        if (tag.startsWith("VB")) return "VERB";
        if (tag.startsWith("NN")) return "NOUN";
        return tag;
    }

    private boolean known(String word) {
        if (listed(word)) return true;
        if (!alpha(word) || !ascii(word)) return false;
        if (word.length() == 1) return true;
        if (upper(word) && gold(word.toLowerCase(Locale.ROOT)) != null) return true;
        return upper(word.substring(1));
    }

    private String lookup(String word, String tag, Double stress, Context ctx) {
        if (upper(word) && gold(word) == null) word = word.toLowerCase(Locale.ROOT);
        String ps = gold(word);
        if (ps == null) ps = silver(word);
        if (ps != null && ps.indexOf('=') >= 0) {
            String pick = null;
            if (ctx != null && ctx.vowel == null) pick = variant(ps, "None");
            if (pick == null && tag != null) { pick = variant(ps, tag); if (pick == null) pick = variant(ps, parent(tag)); }
            if (pick == null) pick = variant(ps, "DEFAULT");
            ps = pick;
        }
        if (ps == null) return letters(word);
        return applyStress(ps, stress);
    }

    private static String plural(String stem) {
        if (stem == null || stem.isEmpty()) return null;
        char last = stem.charAt(stem.length() - 1);
        if ("ptkfθ".indexOf(last) >= 0) return stem + "s";
        if ("szʃʒʧʤ".indexOf(last) >= 0) return stem + "ᵻz";
        return stem + "z";
    }
    private String stemS(String word, String tag, Double stress, Context ctx) {
        if (word.length() < 3 || !word.endsWith("s")) return null;
        String stem;
        if (!word.endsWith("ss") && known(word.substring(0, word.length() - 1))) stem = word.substring(0, word.length() - 1);
        else if ((word.endsWith("'s") || (word.length() > 4 && word.endsWith("es") && !word.endsWith("ies"))) && known(word.substring(0, word.length() - 2))) stem = word.substring(0, word.length() - 2);
        else if (word.length() > 4 && word.endsWith("ies") && known(word.substring(0, word.length() - 3) + "y")) stem = word.substring(0, word.length() - 3) + "y";
        else return null;
        return plural(lookup(stem, tag, stress, ctx));
    }

    private static String past(String stem) {
        if (stem == null || stem.isEmpty()) return null;
        char last = stem.charAt(stem.length() - 1);
        if ("pkfθʃsʧ".indexOf(last) >= 0) return stem + "t";
        if (last == 'd') return stem + "ᵻd";
        if (last != 't') return stem + "d";
        if (stem.length() < 2) return stem + "ɪd";
        if (US_TAUS.indexOf(stem.charAt(stem.length() - 2)) >= 0) return stem.substring(0, stem.length() - 1) + "ɾᵻd";
        return stem + "ᵻd";
    }
    private String stemEd(String word, String tag, Double stress, Context ctx) {
        if (word.length() < 4 || !word.endsWith("d")) return null;
        String stem;
        if (!word.endsWith("dd") && known(word.substring(0, word.length() - 1))) stem = word.substring(0, word.length() - 1);
        else if (word.length() > 4 && word.endsWith("ed") && !word.endsWith("eed") && known(word.substring(0, word.length() - 2))) stem = word.substring(0, word.length() - 2);
        else return null;
        return past(lookup(stem, tag, stress, ctx));
    }

    private static final Pattern DOUBLED = Pattern.compile("([bcdgklmnprstvxz])\\1ing$|cking$");
    private static String progressive(String stem) {
        if (stem == null || stem.isEmpty()) return null;
        if (stem.length() > 1 && stem.charAt(stem.length() - 1) == 't' && US_TAUS.indexOf(stem.charAt(stem.length() - 2)) >= 0) return stem.substring(0, stem.length() - 1) + "ɾɪŋ";
        return stem + "ɪŋ";
    }
    private String stemIng(String word, String tag, Double stress, Context ctx) {
        if (word.length() < 5 || !word.endsWith("ing")) return null;
        String base = word.substring(0, word.length() - 3), stem;
        if (word.length() > 5 && known(base)) stem = base;
        else if (known(base + "e")) stem = base + "e";
        else if (word.length() > 5 && DOUBLED.matcher(word).find() && known(word.substring(0, word.length() - 4))) stem = word.substring(0, word.length() - 4);
        else return null;
        return progressive(lookup(stem, tag, stress, ctx));
    }

    /** One plain word (letters and apostrophes) by Misaki's rules, or null when it is not covered. */
    private String word(String word, String tag, Double stress, Context ctx) {
        String ps = special(word, tag, stress, ctx);
        if (ps != null) return ps;
        String wl = word.toLowerCase(Locale.ROOT);
        if (word.length() > 1 && alpha(word.replace("'", "")) && !word.equals(wl) && !listed(word)
            && (upper(word) || lower(word.substring(1)))
            && (listed(wl) || stemS(wl, tag, stress, ctx) != null || stemEd(wl, tag, stress, ctx) != null || stemIng(wl, tag, stress, ctx) != null)) word = wl;
        if (known(word)) return lookup(word, tag, stress, ctx);
        if (word.endsWith("s'") && known(word.substring(0, word.length() - 2) + "'s")) return lookup(word.substring(0, word.length() - 2) + "'s", tag, stress, ctx);
        if (word.endsWith("'") && known(word.substring(0, word.length() - 1))) return lookup(word.substring(0, word.length() - 1), tag, stress, ctx);
        ps = stemS(word, tag, stress, ctx);
        if (ps != null) return ps;
        ps = stemEd(word, tag, stress, ctx);
        if (ps != null) return ps;
        return stemIng(word, tag, stress == null ? Double.valueOf(0.5) : stress, ctx);
    }

    private String wordOf(String text, String tag, Context ctx) {
        Double stress = lower(text) ? null : upper(text) ? Double.valueOf(2) : Double.valueOf(0.5);
        return word(text, tag, stress, ctx);
    }

    // ---------------------------------------------------------------- words nobody listed

    private static String plain(String w) {
        String n = Normalizer.normalize(w, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return n.replace("ß", "ss").replace("ø", "o").replace("æ", "ae").replace("œ", "oe").replace("ł", "l");
    }

    /** Joins parts into one word: when most parts carry a main stress, the lighter half is lowered. */
    private static String join(List<String> parts, List<String> texts) {
        List<int[]> idx = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) if (!parts.get(i).isEmpty()) idx.add(new int[]{parts.get(i).indexOf(PRIMARY) >= 0 ? 1 : 0, weight(parts.get(i)), i});
        int primaries = 0;
        for (int[] x : idx) primaries += x[0];
        if (idx.size() == 2 && texts.get(idx.get(0)[2]).length() == 1) {
            int i = idx.get(1)[2]; parts.set(i, applyStress(parts.get(i), -0.5));
        } else if (idx.size() >= 2 && primaries > (idx.size() + 1) / 2) {
            idx.sort((a, b) -> a[0] != b[0] ? Integer.compare(a[0], b[0]) : a[1] != b[1] ? Integer.compare(a[1], b[1]) : Integer.compare(a[2], b[2]));
            for (int k = 0; k < idx.size() / 2; k++) { int i = idx.get(k)[2]; parts.set(i, applyStress(parts.get(i), -0.5)); }
        }
        StringBuilder out = new StringBuilder();
        for (String p : parts) out.append(p);
        return out.toString();
    }

    /** "whatsapp" → "whats" + "app": two or three listed words, each at least three letters. */
    private String split(String wl, int depth, Context ctx) {
        for (int cut = wl.length() - 3; cut >= 3; cut--) {
            String head = wl.substring(0, cut), tail = wl.substring(cut);
            if (!listed(head) && stemS(head, null, null, ctx) == null) continue;
            String a = word(head, null, null, ctx);
            if (a == null || a.indexOf(PRIMARY) < 0) continue;
            String b = listed(tail) || stemS(tail, null, null, ctx) != null || stemEd(tail, null, null, ctx) != null || stemIng(tail, null, null, ctx) != null ? word(tail, null, null, ctx) : null;
            if (b == null && depth > 0 && tail.length() >= 6) b = split(tail, depth - 1, ctx);
            if (b == null || !hasVowel(b)) continue;
            return a + applyStress(b, -0.5);
        }
        return null;
    }

    private static final String[][] RULES = {
        {"tion", "ʃən"}, {"sion", "ʒən"}, {"ture", "ʧəɹ"}, {"ough", "O"}, {"augh", "ɔ"}, {"eigh", "A"}, {"igh", "I"}, {"tch", "ʧ"}, {"dge", "ʤ"},
        {"sch", "ʃ"}, {"ch", "ʧ"}, {"sh", "ʃ"}, {"th", "θ"}, {"ph", "f"}, {"wh", "w"}, {"ck", "k"}, {"ng", "ŋ"}, {"qu", "kw"},
        {"ee", "i"}, {"ea", "i"}, {"oo", "u"}, {"ou", "W"}, {"ow", "O"}, {"oi", "Y"}, {"oy", "Y"}, {"ai", "A"}, {"ay", "A"}, {"au", "ɔ"}, {"aw", "ɔ"},
        {"oa", "O"}, {"ie", "i"}, {"ei", "A"}, {"eu", "ju"}, {"ew", "ju"}, {"ue", "u"}, {"ar", "ɑɹ"}, {"er", "əɹ"}, {"ir", "ɜɹ"}, {"ur", "ɜɹ"}, {"or", "ɔɹ"},
    };

    /** Last step: read by letter rules. Understandable, not always right; the owner can correct a word in the pronunciation list. */
    static String spellOut(String raw) {
        String w = raw.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        if (w.isEmpty()) return "";
        StringBuilder out = new StringBuilder();
        int n = w.length();
        boolean anyVowel = false;
        for (int i = 0; i < n; ) {
            char c = w.charAt(i);
            if (i == 0 && n > 2 && (w.startsWith("kn") || w.startsWith("wr") || w.startsWith("gn") || w.startsWith("ps"))) { i++; continue; }
            if (i > 0 && c == w.charAt(i - 1) && "aeiou".indexOf(c) < 0) { i++; continue; }
            String hit = null, to = null;
            for (String[] r : RULES) if (w.startsWith(r[0], i)) { hit = r[0]; to = r[1]; break; }
            if (hit != null) {
                if (hit.equals("ng") && i + 2 < n && "aeiou".indexOf(w.charAt(i + 2)) >= 0) to = "ŋɡ";
                out.append(to); i += hit.length();
                if (hasVowel(to)) anyVowel = true;
                continue;
            }
            boolean last = i == n - 1;
            char next = last ? 0 : w.charAt(i + 1);
            boolean magic = i + 2 == n - 1 && w.charAt(n - 1) == 'e' && "aeiou".indexOf(next) < 0 && next != 'x';
            switch (c) {
                case 'a': out.append(magic ? "A" : last && anyVowel ? "ə" : "æ"); anyVowel = true; break;
                case 'e':
                    if (last && anyVowel) { if (i >= 2 && w.charAt(i - 1) == 'l' && "aeiou".indexOf(w.charAt(i - 2)) < 0) { out.setLength(out.length() - 1); out.append("ᵊl"); } break; }
                    out.append(magic || last ? "i" : "ɛ"); anyVowel = true; break;
                case 'i': out.append(magic ? "I" : last ? "i" : "ɪ"); anyVowel = true; break;
                case 'o': out.append(magic || last ? "O" : "ɑ"); anyVowel = true; break;
                case 'u': out.append(magic ? "u" : "ʌ"); anyVowel = true; break;
                case 'y': out.append(i == 0 ? "j" : last ? (anyVowel ? "i" : "I") : "ɪ"); if (i > 0) anyVowel = true; break;
                case 'c': out.append(next == 'e' || next == 'i' || next == 'y' ? "s" : "k"); break;
                case 'g': out.append(next == 'e' && i + 2 == n ? "ʤ" : "ɡ"); break;
                case 'j': out.append("ʤ"); break;
                case 'q': out.append("k"); break;
                case 'r': out.append("ɹ"); break;
                case 'x': out.append(i == 0 ? "z" : "ks"); break;
                case 's': out.append(i > 0 && !last && "aeiou".indexOf(w.charAt(i - 1)) >= 0 && "aeiou".indexOf(next) >= 0 ? "z" : "s"); break;
                default: out.append(c);
            }
            i++;
        }
        String ps = out.toString();
        return hasVowel(ps) ? restress(PRIMARY + ps) : ps;
    }

    private static final Pattern CAMEL = Pattern.compile("(?<=\\p{Ll})(?=\\p{Lu})|(?<=\\p{Lu})(?=\\p{Lu}\\p{Ll})|(?<=\\p{L})(?=\\d)|(?<=\\d)(?=\\p{L})");

    /** A run of letters and digits without hyphens: listed word, joined parts (WhatsApp, mp3), split, letter rules. */
    private String piece(String text, String tag, Context ctx) {
        if (text.length() > 2 && text.endsWith("'") && !text.endsWith("s'")) text = text.substring(0, text.length() - 1);   // 'quoted'
        String ps = wordOf(text, tag, ctx);
        if (ps != null) return ps;
        String simple = plain(text);
        if (!simple.equals(text)) { ps = wordOf(simple, tag, ctx); if (ps != null) return ps; text = simple; }
        String[] bits = CAMEL.split(text);
        if (bits.length > 1) {
            List<String> parts = new ArrayList<>(), texts = new ArrayList<>();
            boolean digits = false;
            Context inner = new Context(); inner.vowel = ctx.vowel; inner.to = ctx.to;
            for (int i = bits.length - 1; i >= 0; i--) {
                String b = bits[i], p;
                if (b.isEmpty()) continue;
                if (Character.isDigit(b.charAt(0))) { p = number(b, inner); digits = true; }
                else p = piece(b, null, inner);
                parts.add(0, p); texts.add(0, b);
                follow(inner, p);
            }
            if (digits) { StringBuilder sb = new StringBuilder(); for (String p : parts) if (!p.isEmpty()) { if (sb.length() > 0) sb.append(' '); sb.append(p); } return sb.toString(); }
            return join(parts, texts);
        }
        if (text.isEmpty()) return "";
        if (Character.isDigit(text.charAt(0))) return number(text, ctx);
        if (!alpha(text.replace("'", ""))) return "";
        int apostrophe = text.lastIndexOf('\'');
        if (apostrophe > 0 && apostrophe < text.length() - 1) {       // that'll, who'd: the word and its short ending
            String tail = text.substring(apostrophe).toLowerCase(Locale.ROOT);
            if (tail.equals("'t") && text.length() > 4 && text.toLowerCase(Locale.ROOT).endsWith("n't")) return piece(text.substring(0, apostrophe - 1), tag, ctx) + "ᵊnt";
            String ending = tail.equals("'ve") ? "əv" : tail.equals("'re") ? "əɹ" : gold(tail);
            if (ending != null && ending.indexOf('=') < 0) return piece(text.substring(0, apostrophe), tag, ctx) + ending;
        }
        guessed.add(text);
        String wl = text.replace("'", "").toLowerCase(Locale.ROOT);
        if (!ascii(wl)) return "";
        if (!wl.matches(".*[aeiouy].*")) { String spelled = letters(wl); return spelled == null ? "" : spelled; }
        ps = wl.length() >= 6 ? split(wl, 1, ctx) : null;
        return ps != null ? ps : spellOut(wl);
    }

    private String number(String digits, Context ctx) {
        String words;
        if (digits.length() > 15 || (digits.length() > 1 && digits.charAt(0) == '0')) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < digits.length(); i++) { if (i > 0) sb.append(' '); sb.append(SpeechText.words(digits.charAt(i) - '0')); }
            words = sb.toString();
        } else words = SpeechText.words(Long.parseLong(digits));
        String[] ws = words.replace('-', ' ').trim().split("\\s+");
        String[] ps = new String[ws.length];
        Context inner = new Context(); inner.vowel = ctx.vowel;
        for (int i = ws.length - 1; i >= 0; i--) { ps[i] = wordOf(ws[i], null, inner); if (ps[i] == null) ps[i] = ""; follow(inner, ps[i]); }
        StringBuilder sb = new StringBuilder();
        for (String p : ps) if (!p.isEmpty()) { if (sb.length() > 0) sb.append(' '); sb.append(p); }
        return sb.toString();
    }

    /** A whole token; hyphens join parts into one word (well-known, e-mail). */
    private String token(String text, String tag, Context ctx) {
        if (text.indexOf('-') < 0) return piece(text, tag, ctx);
        String whole = wordOf(text, tag, ctx);
        if (whole != null) return whole;
        String[] bits = text.split("-");
        List<String> parts = new ArrayList<>(), texts = new ArrayList<>();
        Context inner = new Context(); inner.vowel = ctx.vowel; inner.to = ctx.to;
        boolean spaced = false;
        for (int i = bits.length - 1; i >= 0; i--) {
            if (bits[i].isEmpty()) continue;
            String p = piece(bits[i], null, inner);
            if (p.indexOf(' ') >= 0 || Character.isDigit(bits[i].charAt(0))) spaced = true;
            parts.add(0, p); texts.add(0, bits[i]);
            follow(inner, p);
        }
        if (spaced) { StringBuilder sb = new StringBuilder(); for (String p : parts) if (!p.isEmpty()) { if (sb.length() > 0) sb.append(' '); sb.append(p); } return sb.toString(); }
        return join(parts, texts);
    }

    private static void follow(Context ctx, String ps) {
        if (ps == null) return;
        for (int i = 0; i < ps.length(); i++) {
            char c = ps.charAt(i);
            if (PUNCTS.indexOf(c) >= 0) { ctx.vowel = null; return; }
            if (VOWELS.indexOf(c) >= 0) { ctx.vowel = Boolean.TRUE; return; }
            if (CONSONANTS.indexOf(c) >= 0) { ctx.vowel = Boolean.FALSE; return; }
        }
    }

    // ---------------------------------------------------------------- the role of a word

    private static Set<String> set(String words) { return new HashSet<>(Arrays.asList(words.split(" "))); }
    private static final Set<String> BEFORE_VERB = set("to i you we they he she it will would can could should must may might shall don't doesn't didn't won't can't cannot couldn't wouldn't shouldn't let's please not never always who i'll you'll we'll they'll he'll she'll it'll i'd you'd we'd they'd");
    private static final Set<String> BEFORE_NOUN = set("the a an this that these those my your his her its our their of in on at for with by from no some any each every one two three new old good big same other another first last next whose which what");
    private static final Set<String> BEFORE_PAST = set("have has had already was were been be being i've you've we've they've having is are am got get gets it's he's she's that's not never");
    private static final Set<String> AFTER_COMMAND = set("the a an this that these those my your his her it them all me us");
    private static final Set<String> BEFORE_ADJ = set("a an the very so more most is are was were be too quite really pretty");

    private static String role(String word, String prev, String next, boolean first) {
        String w = word.toLowerCase(Locale.ROOT);
        if (w.equals("a")) return word.equals("a") || first ? "DT" : null;
        if (w.equals("read") && prev != null && BEFORE_PAST.contains(prev)) return "VBD";
        if (prev != null && BEFORE_VERB.contains(prev)) return "VERB";
        if (prev != null && BEFORE_ADJ.contains(prev) && next != null) return "ADJ";
        if (prev != null && BEFORE_NOUN.contains(prev)) return "NOUN";
        if (prev == null && next != null && AFTER_COMMAND.contains(next.toLowerCase(Locale.ROOT))) return "VERB";
        return null;
    }

    // ---------------------------------------------------------------- a sentence

    private static final Pattern TOKEN = Pattern.compile("[\\p{L}\\p{N}]+(?:['-][\\p{L}\\p{N}]+)*'?|[;:,.!?—…%&+@]");

    private static final class Tok { String text, ps; boolean punct; }

    /** One cleaned sentence (numbers already written as words) to the sounds of the voice. */
    String sounds(String sentence) {
        guessed.clear();
        if (sentence == null) return "";
        String s = Normalizer.normalize(sentence, Normalizer.Form.NFKC).replace('‘', '\'').replace('’', '\'').replace('`', '\'')
            .replace("...", "…").replaceAll("\\s[-–]\\s", " — ").replace('–', '-');
        List<Tok> toks = new ArrayList<>();
        Matcher m = TOKEN.matcher(s);
        while (m.find()) {
            Tok t = new Tok(); t.text = m.group();
            t.punct = t.text.length() == 1 && PUNCTS.indexOf(t.text.charAt(0)) >= 0;
            toks.add(t);
        }
        Context ctx = new Context();
        for (int i = toks.size() - 1; i >= 0; i--) {
            Tok t = toks.get(i);
            if (t.punct) { t.ps = t.text; ctx.vowel = null; ctx.to = false; continue; }
            String prev = i > 0 && !toks.get(i - 1).punct ? toks.get(i - 1).text.toLowerCase(Locale.ROOT) : null;
            String next = i + 1 < toks.size() && !toks.get(i + 1).punct ? toks.get(i + 1).text : null;
            String ps = token(t.text, role(t.text, prev, next, i == 0 || toks.get(i - 1).punct && ".!?…".contains(toks.get(i - 1).text)), ctx);
            t.ps = ps == null ? "" : ps;
            follow(ctx, t.ps);
            ctx.to = t.text.equals("to") || t.text.equals("To");
        }
        StringBuilder out = new StringBuilder();
        for (Tok t : toks) {
            if (t.ps.isEmpty()) continue;
            if (t.punct) { if (out.length() > 0 && (out.charAt(out.length() - 1) != t.ps.charAt(0) || t.ps.charAt(0) != ',')) out.append(t.ps); continue; }
            if (out.length() > 0) out.append(' ');
            out.append(t.ps);
        }
        String ps = out.toString().replace('ɾ', 'T').replace('ʔ', 't');
        StringBuilder clean = new StringBuilder(ps.length());
        for (int i = 0; i < ps.length(); i++) if (ALLOWED.indexOf(ps.charAt(i)) >= 0) clean.append(ps.charAt(i));
        return clean.toString().trim();
    }

    /** The model takes at most 510 signs at once; long sentences are cut at a pause or a space. */
    static List<String> pieces(String sounds, int max) {
        List<String> out = new ArrayList<>();
        String rest = sounds.trim();
        while (rest.length() > max) {
            int cut = -1;
            for (int i = max - 1; i > max / 2; i--) if (PUNCTS.indexOf(rest.charAt(i)) >= 0) { cut = i + 1; break; }
            if (cut < 0) cut = rest.lastIndexOf(' ', max - 1);
            if (cut <= 0) cut = max;
            out.add(rest.substring(0, cut).trim());
            rest = rest.substring(cut).trim();
        }
        if (!rest.isEmpty()) out.add(rest);
        return out;
    }
}
