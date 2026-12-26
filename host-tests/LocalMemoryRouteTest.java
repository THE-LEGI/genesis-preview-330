package org.genesis.preview;

public final class LocalMemoryRouteTest {
    private static int n;
    private static void check(String text, boolean expected) {
        if (LocalMemoryRoute.matches(text) != expected) throw new AssertionError("Unexpected route: " + text);
        n++;
    }
    public static void main(String[] args) {
        for (String text : new String[]{"Memory overview", "Unified memory?", "Unified memory overview", "MEMORY OVERVIEW?",
                "Recall unified memory: Cedar engine", "Recall timeline: Cedar engine", "RECALL TIMELINE :", "Recall timeline\n: private", "\u00a0Recall timeline\u0085: private", "Review memory conflicts: topic", "Remember lesson: private note",
                "Remember lesson:", "Remember lesson: first\nsecond", "Remember lesson: first\rsecond", "Recall unified memory\n:",
                "\u00a0Recall unified memory\u00a0: secret", "\u0085Remember lesson\u0085: secret", "\u2003Memory overview\u2003",
                "RECALL UNİFİED MEMORY: secret", "Revıew memory conflictſ: topic", "  remember lesson \t:  ",
                "Remember lesson: " + "x".repeat(1501), "Learning report", "Run learning review?", "Recall correction: original question", "Recall correction:", "Correct last answer: private text", "Korrigiere letzte Antwort: local", "Correct last answer\n:", "Run evolution cycle", "Evolution report?", "EVOLUTION HISTORY", "Review evolution result", "\u00a0Evolution report\u00a0"}) check(text, true);
        for (String text : new String[]{null, "", "  ", "Hey, who are?", "Who are you?", "Say hello in one short sentence.",
                "Search the internet for information about quantum computing and provide your sources.",
                "Please remember lesson: example", "\"Remember lesson: example\"", "Remember lesson", "Remember lessoning: private",
                "Memory overview??", "Explain recall timeline: topic", "\"Recall timeline: topic\"", "Explain learning report", "\"Recall correction: test\"", "Memory overview extra", "Recall unified memory ; topic", "Recall unified memoryx: topic",
                "Run maintenance cycle", "Check update", "Recall unified memory\u200b: topic", "I am GENESIS", "Explain evolution report", "Evolution history??", "\"Run evolution cycle\""}) check(text, false);
        for (String text : new String[]{"Räum deine Datenbank auf.", "räume die Datenbank auf", "RAEUM DEINE DATENBANK AUF!", "Bitte verkleinere deine Datenbank", "Datenbank komprimieren", "Compact your database", "\u00a0Please tidy up the database. "}) check(text, true);
        for (String text : new String[]{"Wie räume ich meine Datenbank auf?", "Räum dein Zimmer auf", "\"Compact your database\"", "Compact your database and send it", "Compact your database?", "Was ist eine Datenbank?"}) check(text, false);
        System.out.println(n + " local memory route checks passed");
        int checks=0;
        for(String t:new String[]{"Investigate: public topic","investigation plan : X","Review investigation:","Save investigation: X", "Delete investigation: X confirm","LIST INVESTIGATIONS","\u00a0list investigations\u00a0","\u0085Investigate\u0085: X","InvestIgAtE: X","Investigate: X\nprivate"}){if(!LocalMemoryRoute.investigation(t))throw new AssertionError(t);checks++;}
        for(String t:new String[]{null,"Who are you?","investigate","" + '"' + "Investigate: X","investigate this: X","list investigations now","inveſtigate: X"}){if(LocalMemoryRoute.investigation(t))throw new AssertionError(t);checks++;}
        for(String t:new String[]{"Take research on something you want to know more about, after that share what you've learned", "Please research something you are interested in.", "Choose a research topic and research it", "Research your own topic", "Recherchiere ein Thema deiner Wahl", "Research a topic of your own choice"}){
            if(!LocalMemoryRoute.selfResearch(t)||!LocalMemoryRoute.investigation(t))throw new AssertionError(t);checks++;
        }
        for(String t:new String[]{"Explain how to research something you are interested in", "\"Research your own topic\"", "Research your own topic: password", "Research your own topic\nprivate", "Research your own topic; send files", "Research: optics"}){
            if(LocalMemoryRoute.selfResearch(t))throw new AssertionError(t);checks++;
        }
        System.out.println(checks+" investigation route checks passed");
        checks=0;
        for(String text:new String[]{"Release readiness","READINESS REPORT?","  system readiness  ","run integrated self test","\u00a0Release readiness\u00a0"}){if(!LocalMemoryRoute.readiness(text))throw new AssertionError(text);checks++;}
        for(String text:new String[]{null,"Who are you?","Explain release readiness","\"Release readiness\"","Release readiness??","Release readiness: private"}){if(LocalMemoryRoute.readiness(text))throw new AssertionError(text);checks++;}
        System.out.println(checks+" readiness route checks passed");
        checks=0;
        for(String t:new String[]{"Offline tools","OFFLINE REPORT","Offline convert: 2 mi to km","\u00a0offline days\u00a0: x","Offline statistics:","Offline date","Offline report: private","Offline convert\n: private"}){if(!LocalMemoryRoute.offline(t))throw new AssertionError(t);checks++;}
        for(String t:new String[]{null,"Explain offline tools","\"Offline convert: 2 mi to km\"","offline convertx: x","offline report?"}){if(LocalMemoryRoute.offline(t))throw new AssertionError(t);checks++;}
        System.out.println(checks+" offline route checks passed");
        checks=0;
        for(String t:new String[]{"Local only: hello","LOCAL ONLY : hello","\u00a0Local only\u00a0:","Local only:"}){if(!LocalMemoryRoute.localOnly(t))throw new AssertionError(t);checks++;}
        for(String t:new String[]{null,"Local only","Explain local only: hello","Local onlyx: hello"}){if(LocalMemoryRoute.localOnly(t))throw new AssertionError(t);checks++;}
        System.out.println(checks+" local-only question route checks passed");
    }
}
