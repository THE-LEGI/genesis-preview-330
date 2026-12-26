package org.genesis.preview;

/** Private memory command recognition, without platform-specific regex flags. */
final class LocalMemoryRoute {
    private LocalMemoryRoute() {}
    private static final String[] OVERVIEW = {"unified memory", "memory overview", "unified memory overview", "learning report", "run learning review", "run evolution cycle", "evolution report", "evolution history", "review evolution result"};
    private static final String[] PREFIX = {"recall unified memory", "recall timeline", "review memory conflicts", "remember lesson", "recall correction", "correct last answer", "korrigiere letzte antwort"};

    /** Update 78: "Räum deine Datenbank auf", "Compact your database": the same words as in native_maintenance.py. */
    private static final java.util.regex.Pattern SHRINK = java.util.regex.Pattern.compile("(?:bitte |please )?(?:räume? (?:deine |die )?(?:datenbank|gedächtnisdatei) auf|(?:verkleiner[en]?|komprimier[en]?) (?:deine |die )?(?:datenbank|gedächtnisdatei)|(?:deine |die )?(?:datenbank|gedächtnisdatei) (?:aufräumen|verkleinern|komprimieren)|(?:compact|shrink|tidy(?: up)?|clean up) (?:your |the )?(?:database|memory file))");

    // Python's str.strip()/regex whitespace include NBSP and NEL, unlike Java trim().
    private static boolean space(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c) || c == '\u0085';
    }

    static boolean localOnly(String text) {
        if(text==null)return false;
        int colon=text.indexOf(':');if(colon<0)return false;
        int a=0,b=colon;while(a<b&&space(text.charAt(a)))a++;while(b>a&&space(text.charAt(b-1)))b--;
        return text.substring(a,b).toLowerCase(java.util.Locale.ROOT).equals("local only");
    }

    static boolean offline(String text) {
        if(text==null)return false;
        int colon=text.indexOf(':');int a=0,b=colon<0?text.length():colon;
        while(a<b&&space(text.charAt(a)))a++;while(b>a&&space(text.charAt(b-1)))b--;
        String key=text.substring(a,b).toLowerCase(java.util.Locale.ROOT);
        if(key.equals("offline tools")||key.equals("offline report"))return true;
        return key.equals("offline convert")||key.equals("offline days")||key.equals("offline date")||key.equals("offline statistics");
    }

    static boolean readiness(String text) {
        if(text==null)return false;
        int a=0,b=text.length();while(a<b&&space(text.charAt(a)))a++;while(b>a&&space(text.charAt(b-1)))b--;
        String key=text.substring(a,b).toLowerCase(java.util.Locale.ROOT);
        if(key.endsWith("?"))key=key.substring(0,key.length()-1);
        return key.equals("release readiness")||key.equals("readiness report")||key.equals("system readiness")||key.equals("run integrated self test");
    }

    static boolean selfResearch(String text) {
        if(text==null||text.length()>400||text.trim().startsWith("'")||text.indexOf('\n')>=0||text.indexOf('\r')>=0)return false;
        for(char c:new char[]{';',':','/','@','"','“','`'})if(text.indexOf(c)>=0)return false;
        String key=java.text.Normalizer.normalize(text,java.text.Normalizer.Form.NFKC).toLowerCase(java.util.Locale.ROOT)
            .replaceAll("[^\\p{L}\\p{N}_ ]+", " ").trim().replaceAll(" +", " ");
        key=key.replaceFirst("^(?:hey|hi|hello|hallo|please|bitte) (?:genesis )?", "").replaceFirst(" (?:please|bitte)$", "");
        return key.matches("(?:take research on|do research on|research|investigate|learn about) (?:something|a topic|anything) (?:you (?:want to know more about|want to learn about|are interested in|choose|find interesting)|of your (?:own )?choice)(?: (?:after that|then|and then|and) (?:share|tell me|report) what you(?: ve| have)? learned)?|(?:choose|pick) (?:a|your own) (?:research )?topic and research it|research something on your own|research your own topic|recherchiere ein thema deiner wahl|recherchiere etwas das dich interessiert");
    }

    static boolean investigation(String text) {
        if (text == null) return false;
        if(selfResearch(text))return true;
        int colon=text.indexOf(':');
        if(colon<0){int a=0,b=text.length();while(a<b&&space(text.charAt(a)))a++;while(b>a&&space(text.charAt(b-1)))b--;return text.substring(a,b).toLowerCase(java.util.Locale.ROOT).equals("list investigations");}
        int start=0,end=colon;
        while(start<end&&space(text.charAt(start)))start++;
        while(end>start&&space(text.charAt(end-1)))end--;
        String key=text.substring(start,end).toLowerCase(java.util.Locale.ROOT);
        return key.equals("investigate")||key.equals("investigation plan")||key.equals("review investigation")||key.equals("save investigation")||key.equals("delete investigation");
    }

    static boolean matches(String text) {
        if (text == null) return false;
        int start = 0, end = text.length();
        while (start < end && space(text.charAt(start))) start++;
        while (end > start && space(text.charAt(end - 1))) end--;
        for (String phrase : OVERVIEW) {
            int after = start + phrase.length();
            if ((end == after || (end == after + 1 && text.charAt(after) == '?'))
                    && text.regionMatches(true, start, phrase, 0, phrase.length())) return true;
        }
        for (String phrase : PREFIX) {
            int after = start + phrase.length();
            if (after >= end || !text.regionMatches(true, start, phrase, 0, phrase.length())) continue;
            while (after < end && space(text.charAt(after))) after++;
            // Even invalid or empty payloads must be sent to the local validator, not a cloud model.
            if (after < end && text.charAt(after) == ':') return true;
        }
        return end - start < 80 && SHRINK.matcher(text.substring(start, end).toLowerCase(java.util.Locale.ROOT).replace("ae", "ä").replaceAll("[ .!]+$", "")).matches();
    }
}
