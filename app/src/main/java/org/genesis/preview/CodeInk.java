package org.genesis.preview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Update 78: which parts of a program get which colour. One small reader for all languages she writes: it knows the words of
 * the language, its comments and its texts, and leaves everything else alone. Needs no Android.
 */
final class CodeInk {
    private CodeInk() {}
    static final int WORD = 1, TEXT = 2, NOTE = 3, NUMBER = 4, CALL = 5;
    /** Longer programs stay in one colour, so the screen never waits. */
    static final int MOST = 40000;

    private static Set<String> set(String words) { return new HashSet<>(Arrays.asList(words.split(" "))); }
    private static final String SHARED = "if else for while do switch case default break continue return true false null new class this static const void int double float char long short byte try catch finally throw import public private protected abstract extends implements interface enum super ";
    private static final Set<String> JS = set(SHARED + "function let var typeof instanceof in of delete async await yield export from undefined get set constructor type namespace readonly string number boolean any unknown never keyof as declare debugger with"),
        JAVA = set(SHARED + "final boolean var package synchronized volatile transient native throws instanceof assert record sealed permits yield strictfp String"),
        C = set(SHARED + "struct union typedef sizeof extern register signed unsigned goto inline volatile auto bool namespace using template typename virtual override friend operator constexpr nullptr delete string std size_t include define ifdef ifndef endif pragma explicit noexcept decltype"),
        SHARP = set(SHARED + "using namespace var string bool object decimal foreach in out ref params readonly sealed override virtual partial async await is as lock get set yield where select from orderby struct delegate event operator base checked unchecked uint ulong dynamic nameof record init when"),
        GO = set("break case chan const continue default defer else fallthrough for func go goto if import interface map package range return select struct switch type var true false nil iota string int int8 int16 int32 int64 uint uint8 uint16 uint32 uint64 byte rune float32 float64 bool error any make len cap append new panic recover"),
        RUST = set("as async await break const continue crate dyn else enum extern false fn for if impl in let loop match mod move mut pub ref return self Self static struct super trait true type unsafe use where while i8 i16 i32 i64 i128 isize u8 u16 u32 u64 u128 usize f32 f64 bool char str String Vec Option Some None Result Ok Err Box"),
        DART = set(SHARED + "final var late required dynamic bool String num List Map Set Future Stream async await yield mixin with on factory get set operator part library export show hide typedef covariant external is as in rethrow assert"),
        PHP = set(SHARED + "function echo print foreach as array list isset unset empty global namespace use trait final instanceof insteadof and or xor not require include require_once include_once string bool mixed callable self parent match fn yield elseif endif endforeach endwhile endfor php TRUE FALSE NULL"),
        KOTLIN = set(SHARED + "fun val var when is in as object companion data sealed override open lateinit init by lazy suspend inline internal package typealias String Int Double Boolean Unit Any guard func let struct protocol extension self nil where defer some inout"),
        PYTHON = set("False None True and as assert async await break class continue def del elif else except finally for from global if import in is lambda nonlocal not or pass raise return try while with yield match case self print range len int str float list dict set tuple bool"),
        LUA = set("and break do else elseif end false for function goto if in local nil not or repeat return then true until while"),
        SQL = set("select from where insert into values update set delete create table drop alter add column primary key foreign references not null unique default check index view join inner left right full outer cross on as and or in is like between exists case when then else end group by order having limit offset union all distinct asc desc with recursive over partition integer text real blob numeric varchar char date time timestamp boolean true false begin commit rollback transaction if cast coalesce count sum avg min max"),
        SHELL = set("if then else elif fi for while do done case esac function in return exit local export echo cd read set unset source sudo test true false"),
        CSS = set("important media keyframes import supports font-face from to and not only"),
        JSON = set("true false null");

    private static final class Rules {
        final Set<String> words; final boolean slashes, hash, dashes, tags, anyCase; final String quotes;
        Rules(Set<String> words, boolean slashes, boolean hash, boolean dashes, boolean tags, boolean anyCase, String quotes) { this.words = words; this.slashes = slashes; this.hash = hash; this.dashes = dashes; this.tags = tags; this.anyCase = anyCase; this.quotes = quotes; }
    }
    private static Rules curly(Set<String> words, String quotes) { return new Rules(words, true, false, false, false, false, quotes); }

    /** The rules of a language, or null when its name says that this is no program. */
    private static Rules rules(String language, String code) {
        String l = language == null ? "" : language.trim().toLowerCase(Locale.ROOT).replaceAll("^\\.", "");
        switch (l) {
            case "js": case "javascript": case "jsx": case "mjs": case "node": case "ts": case "tsx": case "typescript": return curly(JS, "\"'`");
            case "java": return curly(JAVA, "\"'");
            case "c": case "h": case "cpp": case "c++": case "cc": case "cxx": case "hpp": case "arduino": case "ino": return curly(C, "\"'");
            case "cs": case "c#": case "csharp": return curly(SHARP, "\"'");
            case "go": case "golang": return curly(GO, "\"'`");
            case "rs": case "rust": return curly(RUST, "\"");
            case "dart": return curly(DART, "\"'");
            case "kotlin": case "kt": case "swift": case "scala": return curly(KOTLIN, "\"'");
            case "php": return new Rules(PHP, true, true, false, false, false, "\"'");
            case "py": case "python": case "python3": return new Rules(PYTHON, false, true, false, false, false, "\"'");
            case "lua": return new Rules(LUA, false, false, true, false, false, "\"'");
            case "sql": case "sqlite": case "mysql": case "postgresql": return new Rules(SQL, false, false, true, false, true, "\"'");
            case "sh": case "bash": case "shell": case "zsh": case "console": case "powershell": return new Rules(SHELL, false, true, false, false, false, "\"'");
            case "yaml": case "yml": case "toml": case "ini": case "dockerfile": case "makefile": case "ruby": case "rb": case "r": case "perl": return new Rules(JSON, false, true, false, false, false, "\"'");
            case "html": case "htm": case "xml": case "svg": case "vue": return new Rules(JS, true, false, false, true, false, "\"'`");
            case "css": case "scss": return new Rules(CSS, true, false, false, false, false, "\"'");
            case "json": case "json5": return curly(JSON, "\"");
            case "": break;
            default: return null;
        }
        // no name: only what is plainly a program
        if (code.trim().startsWith("<") && code.contains("</")) return rules("html", code);
        if (java.util.regex.Pattern.compile("(?m)^\\s*(?:def \\w+\\(.*\\):|import \\w+|from \\w+ import |print\\(|(?:if|for|while) .*:\\s*$)").matcher(code).find()) return rules("python", code);
        if (java.util.regex.Pattern.compile("(?i)^\\s*(?:select\\s.+\\sfrom|insert\\s+into|create\\s+table|update\\s+\\w+\\s+set)\\b", java.util.regex.Pattern.DOTALL).matcher(code).find()) return rules("sql", code);
        if (java.util.regex.Pattern.compile("(?m)[;{]\\s*$").matcher(code).find()) return rules("js", code);
        return null;
    }

    /** {start, end, kind}, in order and never overlapping. */
    static List<int[]> marks(String code, String language) {
        List<int[]> out = new ArrayList<>();
        if (code == null || code.isEmpty() || code.length() > MOST) return out;
        Rules r = rules(language, code); if (r == null) return out;
        int n = code.length(), i = 0; boolean script = !r.tags; int tag = 0;                // tag: 1 = the name of a tag comes, 2 = inside a tag
        while (i < n) {
            char c = code.charAt(i); int from = i;
            if (r.tags && !script) {
                if (code.startsWith("<!--", i)) { i = after(code, "-->", i + 4); out.add(new int[]{from, i, NOTE}); continue; }
                if (tag == 0) {
                    if (c == '<' && i + 1 < n && (Character.isLetter(code.charAt(i + 1)) || code.charAt(i + 1) == '/' || code.charAt(i + 1) == '!')) {
                        i++; while (i < n && (code.charAt(i) == '/' || code.charAt(i) == '!')) i++; int a = i; while (i < n && (Character.isLetterOrDigit(code.charAt(i)) || code.charAt(i) == '-' || code.charAt(i) == ':')) i++;
                        out.add(new int[]{from, i, WORD}); String name = code.substring(a, i).toLowerCase(Locale.ROOT); tag = (name.equals("script") || name.equals("style")) && code.charAt(from + 1) != '/' ? 3 : 2; continue;
                    }
                    i++; continue;
                }
                if (c == '>') { out.add(new int[]{from, ++i, WORD}); script = tag == 3; tag = 0; continue; }
                if (c == '"' || c == '\'') { i = after(code, String.valueOf(c), i + 1); out.add(new int[]{from, i, TEXT}); continue; }
                i++; continue;
            }
            if (r.tags && c == '<' && (code.regionMatches(true, i, "</script", 0, 8) || code.regionMatches(true, i, "</style", 0, 7))) { script = false; tag = 0; continue; }
            if (r.slashes && c == '/' && i + 1 < n && code.charAt(i + 1) == '/' && !(i > 0 && code.charAt(i - 1) == ':')) { i = lineEnd(code, i); out.add(new int[]{from, i, NOTE}); continue; }
            if (r.slashes && c == '/' && i + 1 < n && code.charAt(i + 1) == '*') { i = after(code, "*/", i + 2); out.add(new int[]{from, i, NOTE}); continue; }
            if (r.hash && c == '#' && (i == 0 || Character.isWhitespace(code.charAt(i - 1)))) { i = lineEnd(code, i); out.add(new int[]{from, i, NOTE}); continue; }
            if (r.dashes && c == '-' && i + 1 < n && code.charAt(i + 1) == '-') { i = code.startsWith("--[[", i) ? after(code, "]]", i + 4) : lineEnd(code, i); out.add(new int[]{from, i, NOTE}); continue; }
            if (r.quotes.indexOf(c) >= 0) {
                String three = "" + c + c + c;
                if (c != '`' && code.startsWith(three, i)) i = after(code, three, i + 3);
                else { i++; while (i < n && code.charAt(i) != c && (c == '`' || code.charAt(i) != '\n')) i += code.charAt(i) == '\\' ? 2 : 1; i = Math.min(n, i < n && code.charAt(i) == '\n' ? i : i + 1); }
                out.add(new int[]{from, i, TEXT}); continue;
            }
            if (Character.isDigit(c)) {
                i++; while (i < n && (Character.isLetterOrDigit(code.charAt(i)) || code.charAt(i) == '_' || code.charAt(i) == '.' && i + 1 < n && Character.isDigit(code.charAt(i + 1)))) i++;
                out.add(new int[]{from, i, NUMBER}); continue;
            }
            if (Character.isLetter(c) || c == '_' || c == '$') {
                i++; while (i < n && (Character.isLetterOrDigit(code.charAt(i)) || code.charAt(i) == '_' || code.charAt(i) == '$')) i++;
                String word = code.substring(from, i); boolean part = from > 0 && code.charAt(from - 1) == '.';
                if (!part && r.words.contains(r.anyCase ? word.toLowerCase(Locale.ROOT) : word)) out.add(new int[]{from, i, WORD});
                else if (i < n && (code.charAt(i) == '(' || code.charAt(i) == '!' && i + 1 < n && code.charAt(i + 1) == '(')) out.add(new int[]{from, i, CALL});
                continue;
            }
            i++;
        }
        return out;
    }

    private static int after(String s, String end, int from) { int at = s.indexOf(end, Math.min(from, s.length())); return at < 0 ? s.length() : at + end.length(); }
    private static int lineEnd(String s, int from) { int at = s.indexOf('\n', from); return at < 0 ? s.length() : at; }

    /** Checked: at least 4.5 to 1 on the ground of a code block, in both looks. */
    static int color(int kind, boolean light) {
        switch (kind) {
            case WORD: return light ? 0xFF5B3FD0 : 0xFFB9A6FF;
            case TEXT: return light ? 0xFF17693A : 0xFF8BD5A0;
            case NOTE: return light ? 0xFF56566A : 0xFFABA9BC;
            case NUMBER: return light ? 0xFF8A4B00 : 0xFFF2B866;
            default: return light ? 0xFF1455A8 : 0xFF8CC0FF;
        }
    }
}
