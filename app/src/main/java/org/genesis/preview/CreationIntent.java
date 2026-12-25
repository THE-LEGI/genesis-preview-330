package org.genesis.preview;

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
    final String kind, subject;

    private CreationIntent(String kind, String subject) { this.kind = kind; this.subject = subject; }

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
        CreationIntent found = detectAny(text);
        // Update 77: her workshop runs JavaScript only. A request that names another language stays an ordinary chat message, so she answers with code in that language.
        if (found != null && (found.kind.equals(TOOL) || found.kind.equals(APP)) && OTHER_LANGUAGE.matcher(text).find()) return null;
        return found;
    }
    private static final Pattern OTHER_LANGUAGE = Pattern.compile("(?<![\\w+#])(?:python|java(?!script)|kotlin|swift|c\\+\\+|c#|rust|golang|php|ruby|bash|shell|powershell|sql|typescript|android|ios|windows|linux|arduino|excel|vba|lua|perl|dart|flutter|react|node(?:\\.js)?|c)(?![\\w+#])", Pattern.CASE_INSENSITIVE);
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
