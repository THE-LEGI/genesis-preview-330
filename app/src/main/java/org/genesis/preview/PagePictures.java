package org.genesis.preview;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Update 36: the numbered pictures of a page the owner read. Plain rules, no Android. */
final class PagePictures {
    private PagePictures() {}
    static final int THUMB_SIDE = 360, PREVIEW_SIDE = 1600, MAX = 40;
    static final String FOLDER = "page-pictures";

    private static final String WORD = "(?:pictures?|images?|photos?|pics?|bilder[n]?|bild|fotos?|grafiken|abbildungen)";
    private static final String WORDS = "(?:pictures|images|photos|pics|bilder[n]?|fotos|grafiken|abbildungen)";
    private static final Pattern PAGE = Pattern.compile("\\b(?:page|site|website|link|seite|webseite|internetseite)\\b");
    private static final Pattern SHOW = asking("show|list|give|display|zeig\\w*|liste\\w*|gib\\w*|welche|which|what", WORDS);
    private static final Pattern LOOK = Pattern.compile("(?:^|\\b)(?:look at|describe|analy[sz]e|sieh\\w*|schau\\w*|beschreib\\w*|analysier\\w*)\\b.{0,30}\\b(?:all|alle|every|jedes|sämtliche)\\b.{0,20}\\b" + WORD + "\\b");
    private static final Pattern NUMBER = Pattern.compile("^(?:(?:please|bitte|gib mir|give me|show me|zeig mir|send me|schick mir|ich will|i want|and|und)\\s+)*(?:(?:the|das|die|den)\\s+)?(?:(?:picture|image|photo|pic|bild|foto|number|nummer|nr\\.?|no\\.?|#)\\s*)*#?(\\d{1,3})\\.?(?:\\s+(?:please|bitte))?[.!]?$");

    private static Pattern asking(String verbs, String words) { return Pattern.compile("(?:^|\\b)(" + verbs + ")\\b(.{0,40}?)\\b" + words + "\\b(.*)$"); }
    private static final Pattern PAGE_WORD = Pattern.compile("\\b(?:page|site|website|webpage|link|article|seite|webseite|internetseite|artikels?)\\b");
    /** Words that may still follow the request: "Zeig mir die Bilder bitte noch mal an", "… you saw", "…, die du gesehen hast". */
    private static final Pattern END = Pattern.compile("(?:[\\s,]*(?:please|bitte|now|jetzt|here|hier|again|noch\\s?mal|nochmal|mal|auf|an|there|da|dort|(?:that\\s+)?you\\s+(?:saw|found|have\\s+seen)|(?:die\\s+)?du\\s+(?:gesehen|gefunden)\\s+hast))*\\s*[.!?]*");
    /** Update 78: the list of the page she read, or a question about the world? "What pictures did Van Gogh paint?" and "Show me pictures of cats" are the latter,
     *  "Show me all pictures", "Zeig mir die Bilder" and "Which pictures did you see?" the former. */
    private static boolean meansPage(Matcher m, String text, boolean seen) {
        String verb = m.group(1), between = " " + m.group(2) + " ", after = m.group(3); boolean question = verb.matches("welche\\w*|which|what");
        if (PAGE_WORD.matcher(question ? after : text).find()) return true;
        boolean remembered = seen && text.matches(".*\\b(?:gesehen|gefunden|seen|saw|found|did\\s+you\\s+see)\\b.*");
        boolean ofOther = after.matches("\\s+(?:of|von|vom|about|über|with|mit|from|aus|by|for|für|zum|zur|zu|to|where|in|im|on|auf|at|that|which|die|der|das|den|wo)\\s+\\S.*");
        if (between.matches(".*\\s(?:all|alle|every|jedes|sämtliche|saemtliche)\\s.*")) return !ofOther || remembered;
        if (question) return remembered;
        if (verb.matches("find|finde?|such\\w*") || !END.matcher(after).matches()) return false;
        if (verb.matches("give|gib\\w*")) return between.matches(".*\\s(?:the|these|those|its|die|diese|ihre)\\s.*");
        return !between.matches(".*\\s(?:a|an|ein|eine|einen|another|noch)\\s.*");
    }

    private static String norm(String text) { return text == null ? "" : text.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " "); }

    /** "Show me all pictures", "Zeig mir die Bilder", "Welche Bilder hast du gesehen?" */
    static boolean wantsGallery(String text) {
        String t = norm(text);
        Matcher m = SHOW.matcher(t); return t.length() <= 120 && !t.contains("http") && m.find() && meansPage(m, t, true) && !wantsLookAll(text) && !t.matches("(?:bitte )?mal\\b.*|.*\\b(?:create|make|generate|draw|erstell\\w*|mal(?:e|en|st|t)|generier\\w*|zeichne\\w*)\\b.*");
    }

    /** The request names a web page, so a hint is better than a guess when no page was read yet. */
    static boolean namesPage(String text) { return PAGE.matcher(norm(text)).find(); }

    private static final Pattern ALL = Pattern.compile("\\b(?:show|give|zeig\\w*|gib\\w*)\\b.{0,20}\\b(?:everything|all of it|alles)\\b");
    /** What the owner also asked for in a message that carries a link: 'p' pictures, 'm' videos and sounds, or 0.
     *  "Check this link and show me all pictures. https://…" and "… show me everything" both mean the pictures. */
    static char afterRead(String text) {
        String t = norm(text == null ? "" : text.replaceAll("https://\\S+", " "));
        if (t.isEmpty() || t.length() > 200) return 0;
        // Only a clear "show / give / list" counts here; a question about the page ("what does it say about pictures?") only reads it.
        if (!SHOW_ONE.matcher(t).find()) return 0;
        if (t.matches(".*\\b" + MEDIA + "\\b.*")) return 'm';
        if (t.matches(".*\\b(?:pictures?|images?|photos?|pics?|bild|bilder[n]?|fotos?|gifs?)\\b.*") || ALL.matcher(t).find()) return 'p';
        return 0;
    }
    /** The goals of "Tasks: …": one per line or separated by semicolons, numbering removed, at most five. */
    static java.util.List<String> taskGoals(String text){
        java.util.List<String> out=new java.util.ArrayList<>();
        java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?is)^\\s*(?:tasks|aufgaben|aufträge|auftraege)\\s*[:：](.*)$").matcher(text==null?"":text);if(!m.matches())return out;
        for(String part:m.group(1).split("[\\n;]+")){
            String g=part.replaceFirst("^\\s*(?:[-*•]|\\(?\\d{1,2}[.):])\\s*","").replaceAll("\\s+"," ").trim();
            if(g.length()>=8&&g.length()<=400&&!out.contains(g))out.add(g);
        }
        return out;
    }
    private static final Pattern FOLLOW_WATCH = Pattern.compile("^(?:please |bitte )?(?:watch|play|open|view|show|anschauen|ansehen|abspielen|öffnen|oeffnen|öffne|spiel|spiele|zeig|zeige)(?: (?:it|this|that|them|me|me it|me that|it for me|the (?:video|page|link|site|clip)|that (?:video|page|link)|es|sie|das|ihn|mir|mir das|es mir|es ab|das video|die seite|den link|das video ab))?(?: please| bitte| now| jetzt)?[.!]?$");
    private static final Pattern FOLLOW_LOAD = Pattern.compile("^(?:please |bitte )?(?:download|save|get|herunterladen|runterladen|laden|speichern|speichere|lade|lad)(?: (?:it|this|that|them|the (?:video|file|clip|videos|files)|that video|es|sie|das|ihn|das video|die datei|die videos))?(?: herunter| runter)?(?: please| bitte| now| jetzt)?[.!]?$");
    /** Update 43: a short follow-up about the page she last had: 'w' watch or open it, 'd' download from it, or 0.
     *  "Watch", "play it", "open it", "download it", "lade es herunter". Anything longer is an ordinary message. */
    static char follow(String text) {
        String t = norm(text);
        if (t.isEmpty() || t.length() > 40 || t.contains("http")) return 0;
        if (FOLLOW_LOAD.matcher(t).matches()) return 'd';
        if (FOLLOW_WATCH.matcher(t).matches()) return 'w';
        return 0;
    }
    private static final Pattern SHOW_ONE = Pattern.compile("\\b(?:show|give|get|list|zeig\\w*|gib\\w*|hol\\w*|liste\\w*)\\b");

    /** "Look at all pictures", "Sieh dir alle Bilder an". */
    static boolean wantsLookAll(String text) { String t = norm(text); return t.length() <= 120 && !t.contains("http") && LOOK.matcher(t).find(); }

    /** The picture number the owner named, or 0. A bare number only counts while the list is the latest thing shown. */
    static int number(String text, int count, boolean listJustShown) {
        String t = norm(text);
        if (count <= 0 || t.length() > 60) return 0;
        Matcher m = NUMBER.matcher(t);
        if (!m.matches()) return 0;
        boolean bare = t.matches("#?\\d{1,3}\\.?");
        if (bare && !listJustShown) return 0;
        int n = Integer.parseInt(m.group(1));
        return n >= 1 && n <= count ? n : (listJustShown || !bare ? -1 : 0);
    }

    private static final String MEDIA = "(?:videos?|clips?|filme?|movies?|sounds?|töne|ton|audios?|audiodateien|lieder|songs?|musik|music|tracks?|medien|media|aufnahmen|recordings?)";
    private static final Pattern SHOW_MEDIA = asking("show|list|give|display|find|zeig\\w*|liste\\w*|gib\\w*|finde?|such\\w*|welche|which|what", MEDIA);
    private static final Pattern MEDIA_NUMBER = Pattern.compile("^(?:(?:please|bitte|gib mir|give me|show me|zeig mir|send me|schick mir|ich will|i want|lade|lad|download|öffne|open|spiel|spiele|play|and|und)\\s+)*(?:(?:the|das|die|den)\\s+)?(?:(?:video|clip|film|sound|ton|audio|lied|song|track|titel|datei|file|eintrag|entry|number|nummer|nr\\.?|no\\.?|#)\\s*)*#?(\\d{1,3})\\.?(?:\\s+(?:herunter|runter|ab|please|bitte))*[.!]?$");

    /** "Show me all videos", "Welche Sounds gibt es auf der Seite?", "Zeig mir die Musik". */
    static boolean wantsMedia(String text) {
        String t = norm(text);
        Matcher m = SHOW_MEDIA.matcher(t); return t.length() <= 120 && !t.contains("http") && m.find() && meansPage(m, t, false) && !t.matches(".*\\b(?:create|make|generate|erstell\\w*|generier\\w*|mach\\w*)\\b.*") && !t.matches(".*\\b(?:auf|on|bei|in)\\s+youtube\\b.*");
    }

    /** The entry of the video and sound list the owner named, 0 for none, -1 for a number outside the list. */
    static int mediaNumber(String text, int count, boolean listJustShown) {
        String t = norm(text);
        if (count <= 0 || t.length() > 60) return 0;
        Matcher m = MEDIA_NUMBER.matcher(t);
        if (!m.matches()) return 0;
        boolean bare = t.matches("#?\\d{1,3}\\.?");
        if (bare && !listJustShown) return 0;
        // "Nummer 3" without naming video or sound belongs to the list shown last.
        if (!listJustShown && !t.matches(".*\\b(?:video|clip|film|sound|ton|audio|lied|song|track|titel|datei|file|eintrag|entry)\\b.*")) return 0;
        int n = Integer.parseInt(m.group(1));
        return n >= 1 && n <= count ? n : -1;
    }

    /** A safe file name for a saved video or sound. */
    static String mediaName(String url, int number, String extension) {
        String ext = extension == null ? "" : extension.toLowerCase(Locale.ROOT);
        if (!ext.matches("mp4|webm|mov|ogv|mp3|m4a|aac|ogg|opus|wav|flac")) ext = "bin";
        String base = fileName(url, number, "jpg");
        return base.substring(0, base.length() - 3) + ext;
    }

    /** One line of the numbered video and sound list. */
    static String mediaLine(int number, String kind, String title, String url, boolean open) {
        String name = title == null ? "" : title.trim();
        if (name.isEmpty()) try { java.net.URI u = java.net.URI.create(url); String p = u.getPath() == null ? "" : u.getPath(); name = open && p.contains("/") && p.length() > 1 ? p.substring(p.lastIndexOf('/') + 1) : String.valueOf(u.getHost()); } catch (RuntimeException e) { name = ""; }
        if (name.length() > 70) name = name.substring(0, 70) + "…";
        return number + ". " + ("audio".equals(kind) ? Lang.t("Sound", "Ton") : "Video") + (name.isEmpty() ? "" : " · " + name) + " · " + (open ? Lang.t("can be downloaded", "herunterladbar") : Lang.t("watch or listen only", "nur ansehen oder anhören"));
    }

    /** A safe file name for a saved picture. */
    static String fileName(String url, int number, String extension) {
        String host = "";
        try { String h = java.net.URI.create(url).getHost(); if (h != null) host = h.replaceFirst("^www\\.", "").replaceAll("[^A-Za-z0-9.-]", ""); } catch (RuntimeException ignored) {}
        if (host.length() > 40) host = host.substring(0, 40);
        String ext = extension == null ? "" : extension.toLowerCase(Locale.ROOT);
        if (!ext.matches("jpg|png|webp|gif")) ext = "jpg";
        return "GENESIS-" + (host.isEmpty() ? "page" : host) + "-" + number + "." + ext;
    }

    static String mime(String extension) { return "png".equals(extension) ? "image/png" : "webp".equals(extension) ? "image/webp" : "gif".equals(extension) ? "image/gif" : "image/jpeg"; }

    static String size(long bytes) { return bytes >= 1048576 ? String.format(Locale.ROOT, "%.1f MB", bytes / 1048576.0) : Math.max(1, bytes / 1024) + " KB"; }

    /** One line of the numbered list. */
    static String line(int number, String alt, int width, int height) {
        String a = alt == null ? "" : alt.trim();
        return number + ". " + (a.isEmpty() ? Lang.t("Picture without a caption", "Bild ohne Beschriftung") : a) + (width > 0 && height > 0 ? " (" + width + "×" + height + ")" : "");
    }

    /** Power-of-two sample size so the longer side decodes to at most about `side`. */
    static int sample(int width, int height, int side) { int s = 1; while (Math.max(width, height) / (s * 2) >= side) s *= 2; return s; }
}
