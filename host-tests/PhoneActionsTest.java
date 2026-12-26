package org.genesis.preview;

import java.util.Arrays;
import java.util.List;

/** Update 36: commands that open something on the phone. */
public final class PhoneActionsTest {
    static int n;
    static void ok(boolean value, String label) { if (!value) throw new AssertionError(label); n++; System.out.println("PASS " + label); }
    static void is(String text, String kind, String value) { if (kind == null) { none(text); return; } PhoneActions.Action a = PhoneActions.detect(text); ok(a != null && a.kind.equals(kind) && a.value.equals(value), kind + ": " + text + (a == null ? " -> nothing" : " -> " + a.kind + " [" + a.value + "]")); }
    static void none(String text) { PhoneActions.Action a = PhoneActions.detect(text); ok(a == null, "stays normal chat: " + text + (a == null ? "" : " -> " + a.kind + " [" + a.value + "]")); }
    public static void main(String[] x) {
        for (String t : new String[]{"Öffne Google Maps", "öffne maps", "Open Google Maps", "Starte die Karte", "Google Maps öffnen", "Bitte öffne Google Maps.", "open maps please", "Launch the map"}) is(t, PhoneActions.MAPS, "");
        is("Navigiere nach Berlin Hauptbahnhof", PhoneActions.NAVIGATE, "Berlin Hauptbahnhof");
        is("Navigiere mich zum Kölner Dom", PhoneActions.NAVIGATE, "Kölner Dom");
        is("Navigate to 10 Downing Street, London", PhoneActions.NAVIGATE, "10 Downing Street, London");
        is("Wie komme ich nach Hamburg?", PhoneActions.NAVIGATE, "Hamburg");
        is("Route zur nächsten Tankstelle bitte", PhoneActions.NAVIGATE, "nächsten Tankstelle");
        is("Directions to the airport", PhoneActions.NAVIGATE, "airport");
        is("Take me to Central Park", PhoneActions.NAVIGATE, "Central Park");
        is("Zeig mir den Eiffelturm auf der Karte", PhoneActions.PLACE, "Eiffelturm");
        is("Zeig mir Pizzerien in München auf Google Maps", PhoneActions.PLACE, "Pizzerien in München");
        is("Show me coffee shops on the map", PhoneActions.PLACE, "coffee shops");
        is("Wo ist Reykjavik auf der Karte?", PhoneActions.PLACE, "Reykjavik");
        is("Suche Apotheke auf Maps", PhoneActions.PLACE, "Apotheke");
        is("Öffne Google Maps und suche nach Supermarkt", PhoneActions.PLACE, "Supermarkt");
        is("Open Maps with Berlin Zoo", PhoneActions.PLACE, "Berlin Zoo");
        is("Öffne YouTube", PhoneActions.APP, "YouTube");
        is("Starte die Kamera", PhoneActions.APP, "Kamera");
        is("Open WhatsApp please", PhoneActions.APP, "WhatsApp");
        is("Öffne die Einstellungen", PhoneActions.APP, "Einstellungen");
        is("Spotify öffnen", PhoneActions.APP, "Spotify");
        is("Kannst du bitte die App Galerie öffnen", PhoneActions.APP, "Galerie");
        is("Launch Google Chrome", PhoneActions.APP, "Google Chrome");
        is("Ruf 030 1234567 an", PhoneActions.DIAL, "0301234567");
        is("Call +49 170 1234567", PhoneActions.DIAL, "+491701234567");
        is("Wähle die Nummer 112", PhoneActions.DIAL, "112");
        is("Suche auf YouTube nach Lofi Musik", PhoneActions.YOUTUBE, "Lofi Musik");
        is("Search YouTube for cat videos", PhoneActions.YOUTUBE, "cat videos") ;
        is("Zeig mir Kochvideos auf YouTube", PhoneActions.YOUTUBE, "Kochvideos");
        is("Google nach Wetter Berlin", PhoneActions.WEB, "Wetter Berlin");
        is("Google the weather in Paris", PhoneActions.WEB, "the weather in Paris");
        is("Suche bei Google nach Bahnverbindungen", PhoneActions.WEB, "Bahnverbindungen");
        is("Create a calendar entry dentist", PhoneActions.CALENDAR, "dentist");
        is("New appointment: lunch with Sam", PhoneActions.CALENDAR, "lunch with Sam");
        is("Trag Zahnarzt in den Kalender ein", PhoneActions.CALENDAR, "Zahnarzt");
        is("Put team meeting in my calendar", PhoneActions.CALENDAR, "team meeting");
        is("Write a message to 0170 1234567: I am running ten minutes late", PhoneActions.MESSAGE, "01701234567\nI am running ten minutes late");
        is("Schreib eine SMS an +49 170 1234567: Bin gleich da", PhoneActions.MESSAGE, "+491701234567\nBin gleich da");
        none("What is a calendar entry?");
        none("Write a message to my boss about the delay");
        none("How do I add an appointment in Outlook, step by step, and what do I need to watch out for?");
        PhoneActions.Action a = PhoneActions.detect("Stell einen Timer auf 10 Minuten");
        ok(a != null && a.kind.equals(PhoneActions.TIMER) && a.a == 600, "timer of ten minutes");
        a = PhoneActions.detect("Set a timer for 90 seconds"); ok(a != null && a.kind.equals(PhoneActions.TIMER) && a.a == 90, "timer of ninety seconds");
        a = PhoneActions.detect("Timer für 2 Stunden"); ok(a != null && a.a == 7200, "timer of two hours");
        a = PhoneActions.detect("Start a timer for 5 min"); ok(a != null && a.kind.equals(PhoneActions.TIMER) && a.a == 300, "a timer is not mistaken for an app named 'a timer'");
        for (String t : new String[]{"Create a timer for 2 minutes", "Erstelle einen Timer für 2 Minuten", "Make a timer for 2 minutes", "Timer 2 Minuten", "2 Minuten Timer", "Stell einen 2-Minuten-Timer", "Set a 2 minute timer", "Starte einen Timer von 120 Sekunden"}) { a = PhoneActions.detect(t); ok(a != null && a.kind.equals(PhoneActions.TIMER) && a.a == 120, "two minute timer: " + t); }
        ok(PhoneActions.detect("Timer für 9999 Stunden") == null, "an absurd timer is not handed over");
        a = PhoneActions.detect("Stell einen Wecker auf 7:30"); ok(a != null && a.kind.equals(PhoneActions.ALARM) && a.a == 7 && a.b == 30, "alarm at half past seven");
        a = PhoneActions.detect("Weck mich um 6 Uhr"); ok(a != null && a.a == 6 && a.b == 0, "wake me at six");
        a = PhoneActions.detect("Set an alarm for 7 pm"); ok(a != null && a.a == 19 && a.b == 0, "seven pm is 19:00");
        a = PhoneActions.detect("Set an alarm for 12 am"); ok(a != null && a.a == 0, "twelve am is midnight");
        ok(PhoneActions.detect("Stell einen Wecker auf 25:00") == null && PhoneActions.detect("Set an alarm for 14 pm") == null && PhoneActions.detect("Wecker auf 7:75 stellen") == null, "impossible times are refused");
        for (String t : new String[]{"Was ist Google Maps?", "Wie funktioniert Navigation?", "Erkläre mir, wie man eine Karte liest", "Wo ist der Unterschied zwischen RAM und ROM?", "Ich war gestern in Berlin", "Open source ist gut, oder?", "Ruf mich später an",
            "Call me maybe", "Was hältst du von YouTube?", "Der Timer in meinem Code läuft nicht", "Mein Timer 5 Minuten zu spät", "Ich brauche in 2 Minuten einen Timer", "Start", "Öffne https://example.org", "Zeig mir alle Bilder", "Bild 3", "Erstelle ein Bild von einer Karte", "Wie komme ich an bessere Noten?", "How do I get better at chess?",
            "Kannst du mir erklären, wie ich eine App öffne, die abgestürzt ist und nicht mehr reagiert?", "Öffne dich mir gegenüber ein bisschen mehr, ich will wissen was du denkst", "Google ist eine Firma", "", "Suche nach Katzen"}) none(t);
        // Update 78: requests to her that used to end in the map, in "I found no app called …", in Google or in the calendar.
        for (String t : new String[]{"Start a quiz about history", "Starte ein Quiz", "Start a story about a dragon", "Ein Unternehmen starten", "Eine Firma starten", "Wie kann ich Excel öffnen?", "Wie soll ich die Datei öffnen", "How can I open a business", "Open up about your feelings", "Start over", "Start again", "Starte von vorn", "Starte neu",
            "Wie komme ich zu mehr Geld?", "How do I get to sleep faster?", "How do I get to know new people?", "Take me to the next level", "Bring mich zum Lachen", "How do I get to level 50 in Minecraft?", "Wie komme ich nach der Arbeit schnell runter?", "Wie komme ich nach einer Trennung wieder auf die Beine?", "Wie komme ich zu besseren Noten?", "Bring mich zum Nachdenken", "Take me to the moon",
            "Wie kommt man zu einer guten Idee?", "How do I get to the point in an essay?", "How do we get to a better solution?", "Führe mich zum nächsten Schritt", "Google Pixel 9 oder Galaxy A54?", "Google Pixel 9 or Galaxy A54?", "Google Drive oder Dropbox", "Google Gemini kostet wie viel?", "Google weiß alles", "Google wetter?", "Termin beim Arzt absagen, wie schreibe ich das?", "Termin verschieben", "Appointment letter for a new employee", "Termin beim Finanzamt, was muss ich mitbringen?"}) none(t);
        is("Can you google the weather in Paris?", PhoneActions.WEB, "the weather in Paris"); is("Kannst du bitte Wetter Berlin auf YouTube suchen", null, null);
        is("Google mal Öffnungszeiten Zoo Berlin", PhoneActions.WEB, "Öffnungszeiten Zoo Berlin"); is("Termin: Zahnarzt", PhoneActions.CALENDAR, "Zahnarzt"); is("Mach mir einen Termin beim Friseur", PhoneActions.CALENDAR, "beim Friseur"); is("Neuer Termin: Elternabend", PhoneActions.CALENDAR, "Elternabend"); is("Appointment: team lunch", PhoneActions.CALENDAR, "team lunch");
        is("Bring mich nach Hause", PhoneActions.NAVIGATE, "Zuhause"); is("Navigiere nach Hause", PhoneActions.NAVIGATE, "Zuhause"); is("Take me home to Berlin", null, null); is("Wie komme ich am besten zum Hauptbahnhof?", PhoneActions.NAVIGATE, "Hauptbahnhof"); is("How do I get to the nearest pharmacy?", PhoneActions.NAVIGATE, "nearest pharmacy"); is("Wie kommt man nach Rügen", PhoneActions.NAVIGATE, "Rügen");
        // Where a route is only one way to understand it, she asks once; a clear place opens the map at once.
        for (String t : new String[]{"Wie komme ich zum Phantasialand?", "Take me to ikea", "Bring mich zu Oma", "How do I get to the other side of town?", "Guide me to the lighthouse", "Wie komme ich nach Berlin ohne Auto und möglichst billig?", "Wie komme ich zum Bahnhof und wann fährt der Zug?"}) ok(PhoneActions.askFirst(t) && PhoneActions.detect(t) != null, "she asks first: " + t);
        for (String t : new String[]{"Navigiere nach Berlin Hauptbahnhof", "Navigate to the lighthouse", "Route zu Oma", "Wie komme ich nach Hamburg?", "Take me to Central Park", "Take me to 10 Downing Street, London", "Wie komme ich zum Bahnhof?", "Wie komme ich zum Birkenweg 12", "How do I get to the airport?", "Bring mich zur nächsten Tankstelle", "Bring mich nach Hause", "Bring mich zum Lachen", "Wie geht es dir?", "", null}) ok(!PhoneActions.askFirst(t), "no question needed: " + t);
        // The name of an app, or something to do? Only asked when no installed app has the name.
        for (String t : new String[]{"YouTube", "Netflix", "Clash of Clans", "Call of Duty Mobile", "Candy Crush", "Bing", "Booking", "Samsung Notes", "netflix", "WhatsApp", "Quiz Planet", "Story Maker", "Pokémon GO", "Need for Speed", "Mein Magenta", "1Password", "DB Navigator", "Uhr"}) ok(PhoneActions.likelyApp(t), "can be an app: " + t);
        for (String t : new String[]{"a quiz about history", "ein Quiz", "next exercise", "nächste Runde", "quiz", "Geschichte", "Spiel", "quiz about history", "Geschichte über einen Drachen", "door", "Tür", "Fenster", "explaining photosynthesis", "writing", "mit der Übung", "neues Spiel", "new game", "the long story of how we all met", "Firma", "wie kann ich Excel", "day with a poem", "Fenster im Zimmer", "", null}) ok(!PhoneActions.likelyApp(t), "is no app: " + t);
        List<String> apps = Arrays.asList("Google Maps", "YouTube", "YouTube Music", "Kamera", "WhatsApp", "Einstellungen", "Samsung Internet", "Chrome", "Galerie", "Play Store");
        ok(PhoneActions.pick("YouTube", apps) == 1 && PhoneActions.pick("youtube music", apps) == 2 && PhoneActions.pick("whats app", apps) == 4, "the exact app wins, written loosely or not");
        ok(PhoneActions.pick("Einstell", apps) == 5 && PhoneActions.pick("Internet", apps) == 6 && PhoneActions.pick("Store", apps) == 9, "the beginning or a clear part of the name is enough");
        ok(PhoneActions.pick("Netflix", apps) == -1 && PhoneActions.pick("a", apps) == -1 && PhoneActions.pick("dich mir gegenüber", apps) == -1 && PhoneActions.pick("me", apps) == -1, "an app that is not installed is never guessed");
        Lang.set("de", "de");
        ok(PhoneActions.said(PhoneActions.detect("Navigiere nach Berlin"), null).equals("Ich starte die Route nach: Berlin") && PhoneActions.said(PhoneActions.detect("Öffne YouTube"), "YouTube").equals("Ich öffne YouTube.") && PhoneActions.said(PhoneActions.detect("Timer für 10 Minuten"), null).contains("10 Min.") && PhoneActions.said(PhoneActions.detect("Stell einen Wecker auf 7:05"), null).contains("07:05") && PhoneActions.said(PhoneActions.detect("Ruf 112 an"), null).contains("startest du selbst"), "she says what she hands over, and that a call is started by the owner");
        System.out.println(n + " phone action checks passed");
    }
}
