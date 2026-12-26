package org.genesis.preview;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Update 31: recognises a chat message that asks GENESIS to make something ("Mal ein Bild von …",
 * "Create a PDF about …", "Programmier mir ein Spiel …"). Only clear commands at the start of the message
 * count, so questions such as "Was ist ein Bild?" stay normal chat. Pure Java so host tests can check it.
 */
final class CreationIntent {
    static final String PICTURE = "picture", GAME = "game", VIDEO = "video", TOOL = "tool", APP = "app";
    /** lang: the language her workshop uses for it, "js" when none is named. */
    final String kind, subject, lang;

    private CreationIntent(String kind, String subject) { this(kind, subject, "js"); }
    private CreationIntent(String kind, String subject, String lang) { this.kind = kind; this.subject = subject; this.lang = lang; }

    private static final String POLITE = "(?:(?:bitte|kannst du|könntest du|kannst du mir|can you|could you|please|hey genesis|genesis)[,!]?\\s+)*";
    private static final String DE_VERB = "(?:erstell|erzeug|generier|mach|schreib|bau|programmier|entwickl|mal|zeichne|design|gestalt)(?:e|en|t)?";
    private static final String EN_VERB = "(?:create|make|generate|write|build|draw|paint|design|code|program|produce|render)";
    private static final String ME = "(?:\\s+(?:mir|uns|me|us|for me))?(?:\\s+(?:bitte|please|mal|kurz|schnell))?";
    private static final String ART = "(?:\\s+(?:ein|eine|einen|einem|an|a|the|mein|my|kurzes|kurze|kleines|kleine|neues|neue|schönes|schöne|short|small|little|new|nice|simple|einfaches|einfache))*";
    private static final String LINK = "(?:\\s*[:,\\-–]\\s*|\\s+(?:von|vom|über|zu|zum|zur|mit|für|of|about|on|showing|with|for|that|where|in dem|bei dem|wo|das|die|der))?";

    private static final Object[][] NOUNS = {
        {PICTURE, "(?:bild|foto|photo|zeichnung|gemälde|illustration|porträt|portrait|picture|image|drawing|painting|artwork|wallpaper|hintergrundbild|poster)"},
        {"pdf", "(?:pdf(?:-dokument|-datei)?|pdf document|pdf file)"},
        {"pptx", "(?:präsentation|powerpoint(?:-präsentation)?|folien|foliensatz|presentation|slides|slide deck|pptx)"},
        {"xlsx", "(?:excel(?:-tabelle|-datei)?|tabelle|tabellenkalkulation|spreadsheet|excel sheet|xlsx)"},
        {"docx", "(?:word(?:-dokument|-datei)?|dokument|brief|bericht|aufsatz|lebenslauf|bewerbung|document|letter|report|essay|resume|cv|docx)"},
        {GAME, "(?:spiel|minispiel|game|minigame|quiz)"},
        {VIDEO, "(?:video|erklärvideo|clip|film|movie|explainer video)"},
        {APP, "(?:mini-?app|app|web-?app|webseite|web ?page|oberfläche)"},
        {TOOL, "(?:werkzeug|tool|rechner|umrechner|converter|calculator|programm|program|skript|script|funktion|function)"},
    };
    private static final Pattern[] PATTERNS = new Pattern[NOUNS.length];
    static {
        for (int i = 0; i < NOUNS.length; i++)
            PATTERNS[i] = Pattern.compile("^" + POLITE + "(?:" + DE_VERB + "|" + EN_VERB + ")" + ME + ART + "\\s+" + NOUNS[i][1] + "\\b" + LINK + "\\s*(.*)$",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);
    }

    private static final Pattern ASK = Pattern.compile("^(?:kannst|könntest|würdest|can|could|would|will)\\s+(?:du|you)\\b.*", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);
    private static final String DE_INF = "(?:erstellen|machen|malen|zeichnen|generieren|erzeugen|schreiben|bauen|programmieren|entwickeln|gestalten|designen)";
    /** "Kannst du mir ein Bild von X malen?": German puts the verb at the end. */
    private static final Pattern[] ASK_DE = new Pattern[NOUNS.length];
    /** "Zeichne einen Drachen", "Draw a cat": drawing verbs alone mean a picture. */
    private static final Pattern DRAW = Pattern.compile("^" + POLITE + "(?:zeichne|zeichnet|male|malt|draw|paint|sketch)" + ME + "\\s+(.{2,})$",
        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);
    static {
        for (int i = 0; i < NOUNS.length; i++)
            ASK_DE[i] = Pattern.compile("^(?:kannst|könntest|würdest)\\s+du" + ME + ART + "\\s+" + NOUNS[i][1] + "\\b" + LINK + "\\s*(.*?)\\s+" + DE_INF + "\\s*[?!.]*$",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);
    }

    /** The creation request in a chat message, or null when it is an ordinary message. */
    static CreationIntent detect(String text) {
        CreationIntent found = detectAny(text); boolean made = found != null && (found.kind.equals(TOOL) || found.kind.equals(APP));
        if (text == null || found != null && !made || !START.matcher(text).find()) return found;
        String t = text.trim(); List<Place> named = places(t);
        if (named.isEmpty()) {
            if (!made) { Matcher m = ASK_LATE.matcher(t); if (t.length() > 2000 || !m.matches()) return null; found = new CreationIntent(TOOL, m.group(1).trim().isEmpty() ? "" : t); }
            return PLATFORM.matcher(t).find() ? null : found;
        }
        // Update 78: a request that names a language she can run is made in that language. One she can only write stays an ordinary chat message, so she answers with code in it.
        String lang = named.get(0).lang; if (!RUNS.contains(" " + lang + " ") || PLATFORM.matcher(t).find()) return null;
        if (made && found.kind.equals(APP)) return lang.equals("js") ? found : null;                  // an app is a page: JavaScript
        if (!lang.equals("js") && (OUTSIDE.matcher(t).find() || !lang.equals("sql") && STORED.matcher(t).find())) return null;
        String task = made ? found.subject : program(t, named); return task == null ? null : new CreationIntent(TOOL, task, lang);
    }
    /** A program that is asked for with its language in the middle: "a Python program", "Python code that …", "mir in Python ein Programm", "code me a … in Python". Its description, or null when it is something else. */
    private static String program(String t, List<Place> named) {
        String bare = without(t, named); boolean asks = t.endsWith("?"); CreationIntent found = detectAny(bare);
        if (found != null) return found.kind.equals(TOOL) ? found.subject.isEmpty() ? "" : t : null;
        Matcher m = (asks ? ASK_CODE : CODE).matcher(bare); if (m.matches()) return m.group(1).trim().isEmpty() ? "" : t;
        m = ASK_LATE.matcher(bare); if (m.matches()) return m.group(1).trim().isEmpty() ? "" : t;
        m = MAKE.matcher(bare); return !asks && named.get(0).weight < 2 && m.matches() && !ANYTHING.matcher(m.group(1)).find() ? t : null;
    }

    private static final int EASY = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL;
    private static final Pattern START = Pattern.compile("^\\s*(?:" + POLITE + "(?:" + DE_VERB + "|" + EN_VERB + "|coden?)|(?:kannst|könntest|würdest)\\s+du|(?:can|could|would|will)\\s+you)(?![a-zäöüß])", EASY);
    /** "Kannst du mir ein Programm schreiben, das Primzahlen ausgibt?": the verb stands in the middle. */
    private static final Pattern ASK_LATE = Pattern.compile("^(?:kannst|könntest|würdest)\\s+du" + ME + ART + "\\s+(?:werkzeug|tool|rechner|umrechner|programm|skript|script|funktion|code)(?![a-zäöüß])[^,]*?\\s+" + DE_INF + "\\s*,\\s*(?:(?:das|der|die|den|mit|welche[rs]?|womit|um)(?![a-zäöüß])\\s*)?(.*?)[?!.\\s]*$", EASY);
    /** Words that only mean a program when a language is named beside them. */
    private static final String CODES = "\\s+(?:(?:source ?|quell-?)?code|algorithmus|algorithm|snippet|routine|einzeiler|one-?liner)(?![a-zäöüß])";
    private static final Pattern CODE = Pattern.compile("^" + POLITE + "(?:" + DE_VERB + "|" + EN_VERB + ")" + ME + ART + CODES + "[,:]?" + LINK + "\\s*(.*)$", EASY);
    private static final Pattern ASK_CODE = Pattern.compile("^(?:(?:can|could|would|will)\\s+you\\s+(?:please\\s+)?" + EN_VERB + ME + ART + CODES + "|(?:kannst|könntest|würdest)\\s+du" + ME + ART + CODES + "(?=.*\\s" + DE_INF + "[?!.\\s]*$))[,:]?" + LINK + "\\s*(.*?)[?!.\\s]*$", EASY);
    /** "Code me a prime number checker", "Programmiere mir einen Zähler". */
    private static final Pattern MAKE = Pattern.compile("^" + POLITE + "(?:program|code|programmier(?:e|en|t)?|entwickl?(?:e|le)?)" + ME + "\\s+(\\S.{5,})$", EASY);
    private static final Pattern ANYTHING = Pattern.compile("^(?:some|any)thing|^etwas(?![a-zäöüß])|^irgend", EASY);
    private static final String FREE = "(?<![0-9A-Za-zÄÖÜäöüß_])", REST = "(?![0-9A-Za-zÄÖÜäöüß_])";
    /** Another system or a library for pages: her workshop has neither, whatever language it is. */
    private static final Pattern PLATFORM = Pattern.compile("(?<![0-9A-Za-zÄÖÜäöüß_+#])(?:android|ios|iphone|windows|linux|mac ?os|arduino|raspberry|excel|vba|react|angular|vue|node(?:\\.?js)?|flutter|unity|django|flask|fastapi|laravel|wordpress|spring ?boot)(?![0-9A-Za-zÄÖÜäöüß_+#])", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** What a program would need that only gets text and gives text back. Then she writes it in the chat, where nobody claims that it ran. */
    private static final Pattern OUTSIDE = Pattern.compile(FREE + "(?:(?:down|up)load[a-z]*|(?:herunter|hoch|runter)(?:zu)?l[aä]d[a-z]*|web ?(?:page|site|server|scrap[a-z]*|cam)s?|websites?|webseiten?|internetseiten?|internet|scrap(?:e|er|es|ing)|crawl[a-z]*|apis?|schnittstellen?|https?[ -]?(?:requests?|anfragen?|server|client)|servers?|sockets?"
        + "|e-?mails?(?! ?-?add?ress)|sms|(?:chat ?|discord ?|telegram ?)?bots?|discord|telegram|whatsapp|browser|selenium|files?|folders?|director(?:y|ies)|dateien?|datei|ordnern?|ordner|verzeichnis[a-z]*|usb|bluetooth|camera|webcam|kamera|micro(?:phone|fon)|mikrofon|sensors?|sensoren|printer|drucker"
        + "|guis?|windows?|fenstern?|fenster|buttons?|knopf|knöpfen?|knöpfe|schaltflächen?|(?:grafische |benutzer)?oberflächen?|dialog(?:box|fenster)?|tkinter|pygame|pyqt[0-9]?|qt|swing|javafx|wpf|winforms|opengl|sdl2?|sfml|login ?pages?|html ?(?:pages?|seiten?)|images?|photos?|pictures?|bild(?:er|ern)?|fotos?|videos?|audio[a-z]*|mp3|musik|pdfs?|threads?|multithread[a-z]*)" + REST, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    /** SQL brings its own database; every other language would need one from outside. */
    private static final Pattern STORED = Pattern.compile(FREE + "(?:databases?|datenbank(?:en)?|mysql|mariadb|postgres(?:ql)?|mongodb|redis)" + REST, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    // ---- which language does a text name? The same tables and rules as in native_langs.py; a test compares them and runs the same sentences through both. ----

    /** The languages she can run: JavaScript and those of LangPacks. */
    private static final String RUNS = " js python typescript sql java c cpp csharp go php rust dart lua ";
    /** Names that mean nothing else. */
    private static final String[][] CLEAR = {
        {"python", "python(?:\\s?[23](?:\\.\\d+)?)?"}, {"js", "java\\s?script|ecmascript"}, {"typescript", "type\\s?script"}, {"java", "java(?!\\s?script)"}, {"cpp", "c/c\\+\\+|c\\+\\+|cpp"},
        {"csharp", "c#|c[ -]?sharp"}, {"sql", "sql(?:ite)?"}, {"php", "php"}, {"go", "golang"}, {"lua", "lua"}, {"dart", "dartlang"}, {"rust", "rustlang"}, {"kotlin", "kotlin"}, {"flutter", "flutter"},
        {"arduino", "arduino"}, {"powershell", "power\\s?shell"}, {"bash", "bash|zsh"}, {"perl", "perl"}, {"haskell", "haskell"}, {"vba", "vba"}, {"mysql", "mysql|mariadb|postgres(?:ql)?|pl/sql|t-sql"},
        {"objc", "objective-?c"}, {"fsharp", "f#"}, {"matlab", "matlab"}, {"fortran", "fortran"}, {"cobol", "cobol"}, {"erlang", "erlang"}, {"elixir", "elixir"}, {"clojure", "clojure"}, {"ocaml", "ocaml"},
        {"delphi", "delphi"}, {"gdscript", "gdscript"}, {"solidity", "solidity"}, {"assembly", "assembler|assembly"}, {"autohotkey", "autohotkey"}
    };
    /** Names that are also ordinary words or single letters: they count only beside "program", "code" and the like, or after "in" at the end of a thought. */
    private static final String[][] ODD = {
        {"go", "go"}, {"c", "c"}, {"rust", "rust"}, {"dart", "dart"}, {"typescript", "ts"}, {"js", "js"}, {"r", "r"}, {"swift", "swift"}, {"ruby", "ruby"}, {"scheme", "scheme"}, {"pascal", "pascal"},
        {"julia", "julia"}, {"prolog", "prolog"}, {"scala", "scala"}, {"lisp", "lisp"}, {"basic", "basic"}, {"bash", "shell"}, {"batch", "batch"}, {"zig", "zig"}, {"nim", "nim"}, {"ada", "ada"},
        {"scratch", "scratch"}
    };
    private static final String A = "(?<![0-9A-Za-zÄÖÜäöüß_+#./°-])", Z = "(?![0-9A-Za-zÄÖÜäöüß_+#])", L = FREE, R = REST;
    private static final String WORK = "(?:programm?(?:s|e|en)?|s[ck]ripte?(?:s|n)?|(?:quell)?codes?|fun[ck]tion(?:s|en)?|snippets?|routinen?|one-?liner|einzeiler)";
    private static final String END = "(?=\\s*(?:[.,;:!?)]|$)|\\s+(?:that|which|to|for|and|please|using|der|die|das|den|dem|welche[rs]?|zum|zur|um|für|und|bitte|schreib[a-z]*|programmier[a-z]*|erstell[a-z]*|bau[a-z]*|geschrieben)" + R + ")";
    private static final String BEFORE_GO = "(?:" + L + "(?:an?|the|some|any|my|one|small|little|short|simple|new|eine?[nmrs]?|meine?[nmrs]?|kleine[snr]?|kurze[snr]?|einfache[snr]?|neue[snr]?|mir|me|writ(?:e|ing)|schreibe?|create|make|build|erstelle?)\\s+)";
    private static final String CLEARLY = "(?:(?=" + WORK + ")|" + Z + ")", BESIDE = "(?=[ -]?" + WORK + Z + ")", INSIDE = "(?<!from )(?<!not )(?<!nicht )" + L + "in\\s+";
    private static final String OVER = L + "(?:translate|convert|port|rewrite|übersetze?|übertrage?|wandle?|konvertiere?|portiere?)" + R + "[^.!?\\n]{0,60}\\s(?:to|into|nach)\\s+";
    private static final Pattern MAKES = name("[ -]?" + WORK + Z), INTO = name(L + "(?:into|to|nach)\\s+$"), IN = name(L + "(?:in|using|with|mit|language|sprache)\\s+$"),
        NOT = name(L + "(?:not|nicht|no|kein|keine|without|ohne|statt|anstatt|instead\\s+of|rather\\s+than|from|von)\\s+(?:in\\s+)?$"),
        DEGREES = name("celsius|fahrenheit|kelvin|temperatur|°|" + L + "(?:grad|degrees?|dur|moll|major|minor|chords?|akkorde?|vitamin)" + R), PRESSURE = name(L + "(?:bar|psi|hpa|atm|torr|druck|pressure)" + R),
        QUOTED = name("\"[^\"\\n]{0,80}\"|„[^“”\\n]{0,80}[“”]|“[^”\\n]{0,80}”|»[^«\\n]{0,80}«|'[^'\\n]{1,40}'" + R);
    private static Pattern name(String p) { return Pattern.compile(p, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE); }
    private static final List<Object[]> NAMES = new ArrayList<>();
    static {
        for (String[] n : CLEAR) NAMES.add(new Object[]{n[0], name(A + "(" + n[1] + ")" + CLEARLY)});
        for (String[] n : ODD) NAMES.add(new Object[]{n[0], name((n[0].equals("go") ? BEFORE_GO : A) + "(" + n[1] + ")" + BESIDE)});
        for (String front : new String[]{INSIDE, OVER}) for (String[] n : ODD) NAMES.add(new Object[]{n[0], name(front + "(" + n[1] + ")" + Z + END)});
    }

    /** A place that names a language. weight: 0 for "to X", 1 for "in X" and "an X program", 2 for the bare name. */
    private static final class Place { int weight, start, end; String lang; }
    private static List<Place> places(String text) {
        StringBuilder b = new StringBuilder(text); Matcher q = QUOTED.matcher(text); while (q.find()) for (int i = q.start(); i < q.end(); i++) b.setCharAt(i, ' ');      // "count the word 'python'" names nothing
        String bare = b.toString(); List<Place> out = new ArrayList<>();
        for (Object[] n : NAMES) {
            Matcher m = ((Pattern) n[1]).matcher(bare);
            while (m.find()) {
                Place p = new Place(); p.lang = (String) n[0]; p.start = m.start(1); p.end = m.end(1); String before = bare.substring(Math.max(0, p.start - 60), p.start);
                if (NOT.matcher(before).find() || p.lang.equals("c") && DEGREES.matcher(bare).find() || p.lang.equals("pascal") && PRESSURE.matcher(bare).find()) continue;
                p.weight = INTO.matcher(before).find() ? 0 : IN.matcher(before).find() || MAKES.matcher(bare).region(p.end, bare.length()).lookingAt() ? 1 : 2; out.add(p);
            }
        }
        Collections.sort(out, (x, y) -> x.weight != y.weight ? x.weight - y.weight : x.start != y.start ? x.start - y.start : x.end != y.end ? x.end - y.end : x.lang.compareTo(y.lang));
        return out;
    }
    /** The language in which her workshop makes this: the one that is named when she can run it, otherwise "js". */
    static String language(String text) { List<Place> named = text == null ? new ArrayList<>() : places(text.length() > 4000 ? text.substring(0, 4000) : text); return named.isEmpty() || !RUNS.contains(" " + named.get(0).lang + " ") ? "js" : named.get(0).lang; }
    /** The text without the name of its language, only to see what is asked for. */
    private static String without(String text, List<Place> named) {
        List<Place> all = new ArrayList<>(named); Collections.sort(all, (x, y) -> y.start - x.start); String lang = named.get(0).lang; int last = Integer.MAX_VALUE;
        for (Place p : all) if (p.lang.equals(lang) && p.end <= last) { last = p.start; text = text.substring(0, p.start).replaceFirst("(?i)(?:^|\\s+)(?:in|using|with|mit|into|to|nach)\\s+$", " ") + text.substring(p.end).replaceFirst("^[ -]+", ""); }
        return text.replaceAll("\\s+([.,;:!?])", "$1").replaceAll("[ \\t]{2,}", " ").trim();
    }

    private static CreationIntent detectAny(String text) {
        if (text == null) return null;
        String t = text.trim();
        if (t.length() < 6 || t.length() > 2000) return null;
        if (t.endsWith("?")) {
            if (!ASK.matcher(t).matches()) return null;   // "Was ist ein Bild?" stays a question
            for (int i = 0; i < ASK_DE.length; i++) {
                Matcher m = ASK_DE[i].matcher(t);
                if (!m.matches()) continue;
                String kind = (String) NOUNS[i][0], subject = m.group(1).trim();
                return new CreationIntent(kind, subject.isEmpty() ? "" : kind.equals(PICTURE) ? subject : t);
            }
            t = t.replaceAll("\\?+$", "").trim();
        }
        for (int i = 0; i < PATTERNS.length; i++) {
            Matcher m = PATTERNS[i].matcher(t);
            if (!m.matches()) continue;
            String subject = m.group(1).trim().replaceAll("[.!]+$", "").trim();
            // A picture prompt is the description itself; other creators get the whole request as context.
            // "Mach ein Bild" alone is still a request; the dialog then asks for the details.
            String kind = (String) NOUNS[i][0];
            return new CreationIntent(kind, subject.isEmpty() ? "" : kind.equals(PICTURE) ? subject : t);
        }
        Matcher d = DRAW.matcher(t);
        if (d.matches()) {
            String subject = d.group(1).trim().replaceAll("[.!]+$", "").replaceAll("^(?:ein|eine|einen|a|an)\\s+(?:bild|picture|image)\\s+(?:von|of)\\s+", "").trim();
            if (!subject.isEmpty()) return new CreationIntent(PICTURE, subject);
        }
        return null;
    }

    boolean document() { return kind.equals("docx") || kind.equals("pdf") || kind.equals("xlsx") || kind.equals("pptx"); }

    @Override public String toString() { return kind.toUpperCase(Locale.ROOT) + ":" + subject; }
}
