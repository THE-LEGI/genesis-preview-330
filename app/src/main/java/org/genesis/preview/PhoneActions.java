package org.genesis.preview;

import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Update 36: recognises a chat message that asks GENESIS to open something on the phone ("Öffne Google Maps",
 * "Navigiere nach Berlin", "Zeig mir den Kölner Dom auf der Karte", "Stell einen Timer auf 10 Minuten").
 * Only clear commands count, so ordinary questions stay normal chat. GENESIS only hands the request to the
 * app that belongs to it, in the foreground and visibly; it never acts inside another app. Pure Java.
 * Update 78: "Start a quiz", "How do I get to sleep faster?", "Google Pixel 9 or Galaxy A54?" are for her, not for the phone.
 */
final class PhoneActions {
    static final String MAPS = "maps", PLACE = "place", NAVIGATE = "navigate", APP = "app", DIAL = "dial", ALARM = "alarm", TIMER = "timer", YOUTUBE = "youtube", WEB = "web", CALENDAR = "calendar", MESSAGE = "message";
    static final class Action {
        final String kind, value; final int a, b;
        Action(String kind, String value, int a, int b) { this.kind = kind; this.value = value; this.a = a; this.b = b; }
    }
    private PhoneActions() {}

    private static final int F = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
    private static final String POL = "^(?:(?:bitte|please|hey genesis|genesis|kannst du|könntest du|can you|could you)[,!]?\\s+)*";
    private static final String END = "(?:\\s+(?:bitte|please|mal))?\\s*[.!?]*$";
    private static final String MAPWORD = "(?:der\\s+|the\\s+)?(?:karte|landkarte|google\\s*maps|maps|map)";
    private static final Pattern NAV = Pattern.compile(POL + "(?:navigiere?(?:\\s+mich)?|(?:zeig\\w*\\s+(?:mir\\s+)?)?(?:die\\s+|the\\s+)?(?:route|wegbeschreibung|directions)|navigate(?:\\s+me)?|drive\\s+me)\\s+(?:nach|zum|zur|zu|to|bis\\s+nach|bis)\\s+(.{2,120}?)" + END, F);
    /** Forms that can mean a route or a question to her: "Take me to Central Park" and "Take me to the next level". */
    private static final Pattern NAV_SOFT = Pattern.compile(POL + "(?:bring\\s+mich|führe?\\s+mich|take\\s+me|guide\\s+me|wie\\s+komm(?:e|t|en)?\\s+(?:ich|man|wir)|how\\s+(?:do|can)\\s+(?:i|we)\\s+get)(?:\\s+(?:am\\s+(?:besten|schnellsten)|schnell|jetzt|von\\s+hier|from\\s+here))?\\s+(nach|zum|zur|zu|to|bis\\s+nach|bis)\\s+(.{2,120}?)" + END, F);
    /** What stands on a map, in both languages, also at the end of a German word ("Hauptbahnhof", "Birkenweg"). */
    private static final Pattern ON_A_MAP = Pattern.compile("\\b(?:airport|(?:train|bus|gas|petrol|police|fire|charging)\\s+station|station|bus\\s+stop|hospital|clinic|beach|city\\s+cent(?:er|re)|downtown|hotel|hostel|motel|campsite|restaurant|caf[eé]|bakery|museum|school|university|college|library|supermarket|(?:grocery|book|shoe|hardware|pet)\\s+(?:store|shop)|store|mall|market|pharmacy|drugstore|doctor|dentist|vet|parking(?:\\s+(?:lot|garage|space))?|zoo|stadium|gym|swimming\\s+pool|cinema|theat(?:er|re)|church|mosque|synagogue|temple|cemetery|bank|atm|post\\s+office|police|embassy|town\\s+hall|office|home|street|road|avenue|boulevard|harbou?r|ferry|border|castle|palace|bridge|tower|park|lake|island|metro|subway|nearest|closest)\\b"
        + "|(?:^|\\s|-)\\p{L}*(?:bahnhof|flughafen|krankenhaus|klinik|strand|innenstadt|stadtmitte|zentrum|altstadt|restaurant|hotel|hostel|campingplatz|bäckerei|museum|schule|universität|uni|hochschule|kita|kindergarten|bibliothek|bücherei|supermarkt|einkaufszentrum|markt|apotheke|arzt|ärztin|praxis|tankstelle|ladesäule|parkplatz|parkhaus|park|zoo|stadion|fitnessstudio|schwimmbad|freibad|hallenbad|kino|theater|kirche|moschee|synagoge|tempel|friedhof|bank|geldautomat|geldautomaten|post|polizei|botschaft|rathaus|amt|büro|arbeit|hause|zuhause|straße|strasse|str\\.|weg|platz|allee|gasse|ufer|brücke|turm|schloss|burg|dom|hafen|fähre|grenze|see|insel|haltestelle|u-bahn|s-bahn|autobahn|ausfahrt|messe|campus|halle|arena|friseur|werkstatt|adresse)(?:\\s+\\d{1,4}\\s?[a-z]?)?(?:$|\\s|,)|\\b\\d{5}\\b|\\bnächst(?:e|en|er|es|gelegen\\w*)\\s+\\p{L}*(?:laden|geschäft|toilette|\\w*station)", F);
    /** What people want to get to that is no place: a level, sleep, more money, the point. */
    private static final Pattern NO_PLACE = Pattern.compile("^(?:know|sleep|see|meet|be|become|do|make|have|say|talk|speak|use|play|learn|read|watch|hear|feel|like|love|stop|start|go|live|write|understand|work\\s+(?:on|with|for|from|out)|grips|bed|dinner|lunch|safety|heaven|hell|paradise|mars|space|infinity)\\b"
        + "|\\b(?:level|levels|elo|rank|stage|episode|chapter|season|page|step|slide|platinum|diamond\\s+rank|percent|followers|subscribers|the\\s+(?:point|next\\s+(?:step|stage|one|chapter|question|part)|bottom\\s+of|top\\s+of\\s+(?:my|the)\\s+(?:game|class|list)|end\\s+of|heart\\s+of\\s+(?:the|this)\\s+(?:matter|problem)|root\\s+of|truth|moon|future|past|good\\s+part|settings|menu)|(?:a|the)\\s+(?:better|good|happy|healthy|new)\\s+(?:place|life|job|state|start|solution|result|idea)|solution|conclusion|decision|agreement|your\\s+leader|another\\s+(?:world|planet|dimension)|hogwarts|narnia|mittelerde|middle\\s+earth)\\b"
        + "|^(?:mehr|weniger|viel|besser\\w*|gut\\w*|schnell\\w*|größer\\w*|höher\\w*|tiefer\\w*|neu(?:er|en|em)\\s+(?:kraft|energie|motivation|ideen?|job|liebe))\\b|^(?:lachen|weinen|schlafen|nachdenken|staunen|lächeln|schmunzeln|träumen|einschlafen|runterkommen|aufstehen|abnehmen|punkt|ende|ziel|anfang|thema|schluss|höhepunkt|kern|geld|ruhe|erfolg|reichtum|glück|kraft|vernunft|besinnung|verstand|schlaf|mond|mars|himmel)\\b"
        + "|\\b(?:stufe|rang|noten|muskeln|motivation|selbst(?:vertrauen|bewusstsein|liebe|disziplin)|ergebnis(?:sen)?|lösung(?:en)?|entscheidung(?:en)?|einigung|frieden|wissen|ideen?|freund(?:e|en|in|innen)?|beziehung|job|wohlstand|traum\\w*|kapitel|frage|schritt|folge|staffel|abonnenten|follower\\w*)\\b", F);
    /** "nach" as "after": "Wie komme ich nach der Arbeit runter?", "nach 20 Uhr", "nach zwei Wochen". */
    private static final Pattern AFTER = Pattern.compile("^(?:ein(?:er|em|en)?|der|dem|den|mein\\w*|dein\\w*|sein\\w*|ihr\\w*|unser\\w*|dies\\w*|so|all\\w*|jed\\w*|lang\\w*|kurz\\w*|zwei|drei|vier|fünf|\\d+\\s*(?:uhr|tag\\w*|woche\\w*|monat\\w*|jahr\\w*|stunde\\w*|minute\\w*)|(?:der\\s+)?arbeit|feierabend|mitternacht|oben|unten|vorn\\w*|hinten)\\b", F);
    private static final Pattern PLACE_ON_MAP = Pattern.compile(POL + "(?:zeig\\w*|such\\w*|finde?|show|find|search(?:\\s+for)?|look\\s+up|wo\\s+ist|wo\\s+liegt|where\\s+is)(?:\\s+mir|\\s+me)?\\s+(.{2,120}?)\\s+(?:auf|in|bei|on)\\s+" + MAPWORD + END, F);
    private static final Pattern MAPS_WITH = Pattern.compile(POL + "(?:öffne|oeffne|starte|start|open|launch)\\s+(?:google\\s*)?maps\\s+(?:mit|für|with|for|und\\s+(?:such\\w*|zeig\\w*)(?:\\s+(?:mir|nach))?|and\\s+(?:search|show|find)(?:\\s+(?:me|for))?)\\s+(.{2,120}?)" + END, F);
    private static final Pattern TIMER_P = Pattern.compile(POL + "(?:(?:stell\\w*|setz\\w*|set|start\\w*|mach\\w*|create|make|erstell\\w*)(?:\\s+(?:mir|me))?\\s+)?(?:einen\\s+|den\\s+|a\\s+|the\\s+)?timer\\s+(?:(?:auf|für|von|for|of|to)\\s+)?(\\d{1,4})\\s*(sekunden?|seconds?|sek|sec|s|minuten?|minutes?|min|m|stunden?|hours?|std|h)" + END, F);
    private static final Pattern TIMER_B = Pattern.compile(POL + "(?:(?:stell\\w*|setz\\w*|set|start\\w*|mach\\w*|create|make|erstell\\w*)(?:\\s+(?:mir|me))?\\s+)?(?:einen\\s+|den\\s+|a\\s+|the\\s+)?(\\d{1,4})[\\s-]*(sekunden?|seconds?|sek|sec|s|minuten?|minutes?|min|m|stunden?|hours?|std|h)[\\s-]+timer(?:\\s+(?:stellen|starten|setzen))?" + END, F);
    private static final Pattern ALARM_P = Pattern.compile(POL + "(?:(?:stell\\w*|setz\\w*|set|mach\\w*|create|erstell\\w*)(?:\\s+(?:mir|me))?\\s+(?:einen\\s+|den\\s+|an\\s+|a\\s+|the\\s+)?(?:wecker|alarm)\\s+(?:auf|für|um|for|at|to)|weck\\w*\\s+mich\\s+um|wake\\s+me(?:\\s+up)?\\s+at)\\s+(\\d{1,2})(?:[:.](\\d{2}))?\\s*(uhr|am|pm|a\\.m\\.|p\\.m\\.)?" + END, F);
    private static final Pattern DIAL_P = Pattern.compile(POL + "(?:ruf(?:e)?|wähl(?:e)?|call|dial)\\s+(?:die\\s+(?:nummer\\s+)?|the\\s+number\\s+|number\\s+)?(\\+?[0-9][0-9 ()/\\-]{2,24}?)(?:\\s+an)?" + END, F);
    private static final Pattern YT_A = Pattern.compile(POL + "(?:such\\w*|finde?|search|find|zeig\\w*|show|spiel\\w*|play)(?:\\s+(?:mir|me))?\\s+(?:(?:auf|bei|on|in)\\s+)?youtube\\s+(?:nach\\s+|for\\s+)?(.{2,120}?)" + END, F);
    private static final Pattern YT_B = Pattern.compile(POL + "(?:such\\w*|finde?|search(?:\\s+for)?|find|zeig\\w*|show|spiel\\w*|play)(?:\\s+(?:mir|me))?\\s+(.{2,120}?)\\s+(?:auf|bei|on|in)\\s+youtube" + END, F);
    private static final Pattern WEB_A = Pattern.compile(POL + "(?:google|googel|googl)(?:e|n)?(?:\\s+(?:mal|bitte))?(?:\\s+(?:nach|for))?\\s+(.{2,160}?)" + END, F);
    private static final Pattern WEB_B = Pattern.compile(POL + "(?:such\\w*|search)\\s+(?:bei|auf|mit|on|with)?\\s*google\\s+(?:nach\\s+|for\\s+)?(.{2,160}?)" + END, F);
    private static final Pattern OPEN = Pattern.compile(POL + "(?:öffne|oeffne|starte|start|open|launch|mach(?:e)?\\s+auf)(?:\\s+(?:mir|me))?(?:\\s+(?:die|das|den|the|meine|my))?(?:\\s+app)?\\s+(.{2,40}?)(?:\\s+app)?(?:\\s+auf)?" + END, F);
    private static final Pattern OPEN_AFTER = Pattern.compile(POL + "(?:(?:die|das|den|the|meine|my)\\s+)?(?:app\\s+)?(.{2,40}?)(?:\\s+app)?\\s+(?:öffnen|oeffnen|starten|aufmachen)" + END, F);
    /** What no app is called: "a quiz", "ein Unternehmen", "wie kann ich Excel (öffnen)". */
    private static final Pattern SENTENCE = Pattern.compile("^(?:a|an|ein(?:e|en|em|er|s)?|wie|was|warum|wieso|weshalb|wo|womit|wann|wer|welche\\w*|kann|soll\\w*|darf|muss|möchte|will|würde|ich|wir|man|du|dich|dir|mir|uns|sich|how|what|why|when|who|which|should|would|could|i|we|you|up|yourself|myself|over|again|neu|von\\s+vorn\\w*|nochmal|noch\\s+(?:ein)?mal)\\b", F);
    private static final Pattern THING_START = Pattern.compile("^(?:another|some|new|next|neu(?:e|en|es|er)|nächst(?:e|en|es|er)|weiter(?:e|en|es|er)|andere\\w*|your|dein\\w*|our|unser\\w*|his|her|their|sein(?:e|en)?|ihr(?:e|en)|this|that|these|those|dies\\w*|with|mit|from|von|by|bei|now|jetzt|every|all|alle|everything|alles|(?:explain|writ|tell|read|ask|do|work|play|count|talk|listen|think|learn|train|record|cod|build|mak|search|look|sing|danc|danz)ing)\\b|\\b(?:about|über|against|gegen)\\b", F);
    /** Things people start or open in a talk or a story. As the whole name they are no app; "Quiz Planet" still can be one. */
    private static final Pattern THING = Pattern.compile("^(?:quiz|story|stories|game|round|match|test|exam|lesson|class|course|exercise|workout|training|session|conversation|chat|discussion|debate|interview|meeting|presentation|project|research|study|simulation|experiment|adventure|role\\s?play|countdown|engine|car|fire|war|fight|party|family|business|company|revolution|diet|day|doors?|windows?|gates?|box|chest|book|letter|envelope|drawer|fridge|bottle|package|present|gift|eyes?|mouth|heart|mind|hands?|curtains?|portal|page|link|file|document|image|picture|video|song|tab|account|restaurant|shop|store|bakery"
        + "|geschichten?|spiel|runde|partie|prüfung|lektion|stunde|kurs|übung|sitzung|gespräch|unterhaltung|diskussion|debatte|besprechung|präsentation|projekt|recherche|studium|abenteuer|rollenspiel|motor|auto|feuer|krieg|kampf|feier|familie|firma|unternehmen|geschäft|diät|tag|tür(?:en)?|tor|fenster|kiste|truhe|buch|brief|umschlag|schublade|kühlschrank|flasche|paket|geschenk|augen?|mund|herz|hand|vorhang|vorhänge|seite|datei|dokument|bild|lied|konto|laden|neuanfang|versuch)$", F);
    /** Google as a name, not as a verb: "Google Pixel 9 or Galaxy A54?" */
    private static final Pattern GOOGLE_NAME = Pattern.compile("^(?:maps|pixel|chrome|chromebook|drive|docs|sheets|slides|home|nest|play|pay|wallet|fotos|photos|translate|übersetzer|assistant|gemini|lens|earth|kalender|calendar|mail|meet|classroom|fit|cloud|workspace|tensor|glass|bard|deepmind|inc|llc|analytics|ads|konto|account|suche|tv|cast|chromecast|scholar|trends|forms|keep|tasks|one|fi|authenticator|ist|is|hat|has|war|was|sind|are|kann|can|will|wird|macht|does|und|and|oder|or|gehört|weiß|knows|vs|versus)\\b.*", F);
    private static final Pattern ASKED = Pattern.compile("^(?:(?:bitte|please|hey genesis|genesis)[,!]?\\s+)*(?:kannst du|könntest du|can you|could you)\\b.*", F);
    private static final Pattern IS_MAPS = Pattern.compile("(?:google\\s*)?maps|(?:die\\s+)?(?:land)?karten?|(?:the\\s+)?maps?", F);

    // Update 46: a calendar entry and a message draft. Both only open the other app filled in; the owner saves or sends there.
    private static final String ENTRY = "(?:calendar\\s+(?:entry|event)|appointment|kalendereintrag|termin)";
    private static final Pattern CAL_A = Pattern.compile(POL + "(?:(?:create|add|make|new|erstell\\w*|mach\\w*|neuer|neuen|leg\\w*)\\s+(?:(?:mir|me)\\s+)?(?:(?:a|an|the|einen|ein|den)\\s+)?(?:(?:new|neuen)\\s+)?" + ENTRY + "\\s*(?:for|called|named|titled|für|namens|mit\\s+dem\\s+titel)?\\s*[:：]?|" + ENTRY + "\\s*[:：])\\s+(.{2,100}?)" + END, F);
    private static final Pattern CAL_B = Pattern.compile(POL + "(?:put|add|trag\\w*|schreib\\w*)\\s+(.{2,100}?)\\s+(?:(?:in|into|to)\\s+(?:my\\s+|the\\s+)?calendar|in\\s+(?:den|meinen)\\s+kalender(?:\\s+ein)?)" + END, F);
    private static final Pattern MSG = Pattern.compile(POL + "(?:write|send|text|schreib\\w*|schick\\w*|sende?)\\s+(?:(?:a|an|eine)\\s+)?(?:message|sms|text|nachricht)\\s+(?:to|an)\\s+(?:the\\s+number\\s+|die\\s+nummer\\s+)?(\\+?[0-9][0-9 ()/\\-]{2,24}?)\\s*[:：,]\\s*(.{1,400})$", F);
    static Action detect(String text) {
        String t = text == null ? "" : text.trim().replaceAll("\\s+", " ");
        if (t.length() < 4 || t.length() > 460 || t.contains("\n") || t.toLowerCase(Locale.ROOT).contains("http")) return null;
        Matcher m;
        if (t.length() > 200 && !MSG.matcher(t).matches()) return null;
        if ((m = TIMER_P.matcher(t)).matches() || (m = TIMER_B.matcher(t)).matches()) {
            long n = Long.parseLong(m.group(1)); String u = m.group(2).toLowerCase(Locale.ROOT);
            long seconds = u.startsWith("s") && !u.startsWith("st") ? n : u.startsWith("m") ? n * 60 : n * 3600;
            return seconds >= 1 && seconds <= 86400 ? new Action(TIMER, "", (int) seconds, 0) : null;
        }
        if ((m = ALARM_P.matcher(t)).matches()) {
            int h = Integer.parseInt(m.group(1)), min = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
            String half = m.group(3) == null ? "" : m.group(3).toLowerCase(Locale.ROOT).replace(".", "");
            if (half.equals("pm") && h >= 1 && h < 12) h += 12; else if (half.equals("am") && h == 12) h = 0;
            if ((half.equals("am") || half.equals("pm")) && Integer.parseInt(m.group(1)) > 12) return null;
            return h <= 23 && min <= 59 ? new Action(ALARM, "", h, min) : null;
        }
        if (t.length() <= 460 && (m = MSG.matcher(t)).matches()) {
            String number = m.group(1).replaceAll("[^0-9+]", ""), body = m.group(2).trim();
            return number.replace("+", "").length() >= 3 && !body.isEmpty() ? new Action(MESSAGE, number + "\n" + body, 0, 0) : null;
        }
        if ((m = CAL_B.matcher(t)).matches() || (m = CAL_A.matcher(t)).matches()) {
            if (t.endsWith("?") && !ASKED.matcher(t).matches()) return null;      // "Termin absagen, wie schreibe ich das?" is a question to her
            String title = m.group(1).trim().replaceAll("^[\"„“'‚‘]+|[\"“”'’]+$", "");
            return title.length() >= 2 ? new Action(CALENDAR, title, 0, 0) : null;
        }
        if ((m = NAV.matcher(t)).matches()) return place(NAVIGATE, m.group(1));
        if ((m = NAV_SOFT.matcher(t)).matches()) return route(m.group(1), m.group(2)) == CHAT ? null : place(NAVIGATE, m.group(2));
        if ((m = MAPS_WITH.matcher(t)).matches()) return place(PLACE, m.group(1));
        if ((m = PLACE_ON_MAP.matcher(t)).matches()) return place(PLACE, m.group(1));
        if ((m = DIAL_P.matcher(t)).matches()) {
            String number = m.group(1).replaceAll("[^0-9+]", "");
            return number.replace("+", "").length() >= 3 ? new Action(DIAL, number, 0, 0) : null;
        }
        if ((m = YT_A.matcher(t)).matches() || (m = YT_B.matcher(t)).matches()) return new Action(YOUTUBE, m.group(1).trim(), 0, 0);
        if ((m = OPEN.matcher(t)).matches() || (m = OPEN_AFTER.matcher(t)).matches()) {
            String name = m.group(1).trim();
            if (IS_MAPS.matcher(name).matches()) return new Action(MAPS, "", 0, 0);
            return name.matches("[\\p{L}\\p{N}][\\p{L}\\p{N} .+&'\\-]{1,39}") && !SENTENCE.matcher(name).find() ? new Action(APP, name, 0, 0) : null;
        }
        if ((m = WEB_B.matcher(t)).matches()) return new Action(WEB, m.group(1).trim(), 0, 0);
        if ((m = WEB_A.matcher(t)).matches()) {
            String q = m.group(1).trim();
            // "Google ist eine Firma" is a statement about Google and "Google Pixel or Galaxy?" a question, not a search.
            return GOOGLE_NAME.matcher(q).matches() || (t.endsWith("?") && !ASKED.matcher(t).matches()) ? null : new Action(WEB, q, 0, 0);
        }
        return null;
    }

    private static final int CHAT = 0, ASK = 1, ROUTE = 2;
    /** Whether "take me to …" means a place on the map: surely not, maybe, surely. */
    private static int route(String preposition, String object) {
        String p = preposition.toLowerCase(Locale.ROOT), o = object.trim(); boolean nach = p.endsWith("nach");
        if (nach && o.matches("(?iu)(?:hause|zuhause)\\b.*")) return ROUTE;
        if (nach && AFTER.matcher(o).find()) return CHAT;
        if (NO_PLACE.matcher(o.replaceFirst("(?iu)^(?:the|a|an|der|die|das|dem|den|einem|einer|einen)\\s+(?=(?:lachen|punkt|ende|ziel|anfang|thema|schluss|höhepunkt|kern|erfolg|mond|himmel)\\b)", "")).find()) return CHAT;
        if (o.split(" ").length > 8 || o.matches("(?iu).*\\s(?:und|and|ohne|without|wenn|if|aber|but)\\s.*")) return ASK;
        if (nach || ON_A_MAP.matcher(o).find()) return ROUTE;
        // English writes only names with capital letters: "Central Park", "10 Downing Street, London".
        return p.equals("to") && o.matches(".*(?:^|\\s)\\p{Lu}\\p{Ll}+.*") ? ROUTE : ASK;
    }
    /** True when a route is only one way to understand the sentence; then she asks once instead of guessing. */
    static boolean askFirst(String text) {
        String t = text == null ? "" : text.trim().replaceAll("\\s+", " "); Action a = detect(t); if (a == null || !NAVIGATE.equals(a.kind)) return false;
        Matcher m = NAV_SOFT.matcher(t); return !NAV.matcher(t).matches() && m.matches() && route(m.group(1), m.group(2)) == ASK;
    }
    /** Whether these words can be the name of an app at all. Asked when no installed app has the name: "Start the next exercise" is for her. */
    static boolean likelyApp(String name) {
        String n = name == null ? "" : name.trim().replaceAll("\\s+", " ");
        return !n.isEmpty() && n.split(" ").length <= 4 && !SENTENCE.matcher(n).find() && !THING_START.matcher(n).find() && !THING.matcher(n.split("(?iu)\\s+(?:with|for|in|im|mit|für|von|to|zu|at|am|auf|on)\\s+")[0]).matches();
    }

    private static Action place(String kind, String raw) {
        String p = raw.trim().replaceAll("^(?:den|die|das|dem|der|the)\\s+(?=\\S)", ""); if (NAVIGATE.equals(kind) && p.matches("(?iu)(?:nach\\s+)?hause")) p = "Zuhause";      // the map knows the saved home under this name
        return p.length() >= 2 ? new Action(kind, p, 0, 0) : null;
    }

    /** Everyday names of the apps every phone has, in English and German. The phone's own app for it is opened,
     *  whatever it is called there ("clock" opens "Uhr" on a German Samsung). */
    private static final String[][] STANDARD = {
        {"clock", "clock|clock app|alarm clock|alarms|timer|stopwatch|uhr|die uhr|uhr app|wecker|stoppuhr"},
        {"camera", "camera|cam|kamera"}, {"settings", "settings|phone settings|system settings|einstellungen|handy einstellungen|systemeinstellungen"},
        {"calendar", "calendar|kalender"}, {"contacts", "contacts|kontakte|adressbuch|address book"}, {"browser", "browser|web browser|internet|internetbrowser"},
        {"gallery", "gallery|photos|pictures|galerie|fotos|bilder"}, {"calculator", "calculator|rechner|taschenrechner"}, {"phone", "phone|dialer|telefon|telefon app"},
        {"messages", "messages|sms|texts|nachrichten"}, {"files", "files|file manager|my files|dateien|eigene dateien|dateimanager"}, {"music", "music|music player|musik|musikplayer"}, {"email", "email|e-mail|mail|mails"}};

    /** The standard app a name stands for ("clock", "camera", …), or null. */
    static String standard(String name) {
        String n = name == null ? "" : name.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").replaceAll("\\s+app$", "").replaceAll("-", " ");
        for (String[] row : STANDARD) for (String word : row[1].split("\\|")) if (word.equals(n)) return row[0];
        return null;
    }

    private static String key(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", ""); }

    /** Index of the installed app the owner named, or -1. Exact name first, then a name that starts with it, then one that contains it. */
    static int pick(String wanted, List<String> labels) {
        String w = key(wanted);
        if (w.length() < 2) return -1;
        int starts = -1, contains = -1;
        for (int i = 0; i < labels.size(); i++) {
            String l = key(labels.get(i));
            if (l.equals(w)) return i;
            if (starts < 0 && l.startsWith(w)) starts = i;
            if (contains < 0 && w.length() >= 4 && l.contains(w)) contains = i;
        }
        return starts >= 0 ? starts : contains;
    }

    /** What GENESIS says in the chat when she hands the request over. */
    static String said(Action a, String appName) {
        switch (a.kind) {
            case MAPS: return Lang.t("I am opening the map.", "Ich öffne die Karte.");
            case PLACE: return Lang.t("I am showing this on the map: ", "Ich zeige das auf der Karte: ") + a.value;
            case NAVIGATE: return Lang.t("I am starting the route to: ", "Ich starte die Route nach: ") + a.value;
            case APP: return Lang.t("I am opening ", "Ich öffne ") + appName + ".";
            case DIAL: return Lang.t("I am opening the dialer with ", "Ich öffne die Telefon-App mit ") + a.value + Lang.t(". You start the call yourself.", ". Den Anruf startest du selbst.");
            case ALARM: return Lang.t("I am setting an alarm for ", "Ich stelle einen Wecker auf ") + String.format(Locale.ROOT, "%02d:%02d", a.a, a.b) + Lang.t(" in the clock app.", " Uhr in der Uhr-App.");
            case TIMER: return Lang.t("I am starting a timer of ", "Ich starte einen Timer von ") + (a.a % 3600 == 0 ? a.a / 3600 + Lang.t(" h", " Std.") : a.a % 60 == 0 ? a.a / 60 + Lang.t(" min", " Min.") : a.a + Lang.t(" s", " Sek.")) + Lang.t(" in the clock app.", " in der Uhr-App.");
            case CALENDAR: return Lang.t("I am opening a new calendar entry: ", "Ich öffne einen neuen Kalendereintrag: ") + a.value + Lang.t(". You set the time and save it yourself.", ". Zeit einstellen und speichern machst du selbst.");
            case MESSAGE: return Lang.t("I am opening a message to ", "Ich öffne eine Nachricht an ") + a.value.split("\n", 2)[0] + Lang.t(" with your text. You send it yourself.", " mit deinem Text. Abschicken machst du selbst.");
            case YOUTUBE: return Lang.t("I am searching YouTube for: ", "Ich suche auf YouTube nach: ") + a.value;
            default: return Lang.t("I am opening a Google search for: ", "Ich öffne eine Google-Suche nach: ") + a.value;
        }
    }
}
