package org.genesis.preview;

/** Update 37: the rules for the numbered videos and sounds of a page. */
public final class Update37Test {
    static int n;
    static void ok(boolean value, String label) { if (!value) throw new AssertionError(label); n++; System.out.println("PASS " + label); }
    public static void main(String[] a) {
        for (String t : new String[]{"Show me all videos", "Zeig mir alle Videos", "Welche Sounds gibt es auf der Seite?", "Zeig mir die Musik der Seite", "list the audio of this page", "Gib mir alle Lieder", "Finde die Videos auf der Seite", "Which songs are on the page?", "Zeig mir alle Medien",
            "Show me the videos", "Zeig mir die Videos", "Find all videos", "List the sounds", "Welche Videos sind auf dieser Seite?"})
            ok(PagePictures.wantsMedia(t), "asks for the video and sound list: " + t);
        for (String t : new String[]{"Erstelle ein Video über Katzen", "Mach mir Musik", "Zeig mir alle Bilder", "Wie geht es dir?", "Zeig mir Kochvideos auf YouTube", "Suche auf YouTube nach Musik", "show me https://example.org/videos", "Was ist ein Video?", "",
            // Update 78: questions about the world, although a page was read before
            "What music is good for studying?", "Which movies should I watch?", "Welche Filme sind gut?", "Welche Musik hilft beim Lernen?", "What are the best songs of all time?", "Show me a funny video", "Find a good movie for tonight", "Give me music", "Gib mir Musik zum Lernen", "What is media literacy?", "Suche Lieder für eine Hochzeit", "Show me videos about cooking", "Which song is this?", "What sound does a fox make?"})
            ok(!PagePictures.wantsMedia(t), "is not a request for the list: " + t);
        ok(!PagePictures.wantsGallery("Zeig mir alle Videos") && !PagePictures.wantsMedia("Zeig mir alle Bilder"), "pictures and videos are separate lists");
        ok(PagePictures.mediaNumber("2", 5, true) == 2 && PagePictures.mediaNumber("#4", 5, true) == 4 && PagePictures.mediaNumber("2", 5, false) == 0, "a bare number counts only right after the list");
        for (String t : new String[]{"Video 2", "Lade Video 2 herunter", "download video 2", "Sound 2 bitte", "Gib mir das Lied 2", "Spiel Track 2", "Öffne Eintrag 2", "play song 2", "Datei 2"})
            ok(PagePictures.mediaNumber(t, 5, false) == 2, "names entry two: " + t);
        ok(PagePictures.mediaNumber("Nummer 2", 5, false) == 0 && PagePictures.mediaNumber("Nummer 2", 5, true) == 2, "a plain 'Nummer 2' belongs to the list shown last");
        ok(PagePictures.mediaNumber("Video 9", 5, false) == -1 && PagePictures.mediaNumber("0", 5, true) == -1, "a number outside the list is answered, not guessed");
        ok(PagePictures.mediaNumber("Bild 2", 5, true) == 0 && PagePictures.number("Video 2", 5, true) == 0, "'Bild 2' is a picture and 'Video 2' is a video, whatever list came last");
        for (String t : new String[]{"Video 2 und 3", "Ich habe 2 Videos gesehen", "2 Minuten Timer", "Erstelle Video 2 neu", "video"})
            ok(PagePictures.mediaNumber(t, 5, true) <= 0 && PagePictures.mediaNumber(t, 5, false) == 0, "is not an entry number: " + t);
        ok(PagePictures.mediaNumber("Video 2", 0, true) == 0, "no list, no number");
        ok(PagePictures.mediaName("https://www.example.org/a/clip.mp4", 2, "mp4").equals("GENESIS-example.org-2.mp4") && PagePictures.mediaName("https://example.org/x", 3, "FLAC").equals("GENESIS-example.org-3.flac") && PagePictures.mediaName("nonsense", 1, "../sh").equals("GENESIS-page-1.bin"), "saved media get a safe name");
        ok(PictureSaver_folder("video/mp4").equals("Movies") && PictureSaver_folder("audio/ogg").equals("Music") && PictureSaver_folder("image/png").equals("Pictures"), "videos go to Movies, sounds to Music, pictures to Pictures");
        // What the owner reported on the phone with 36.0.0: these exact messages must lead to the pictures.
        ok(PagePictures.afterRead("Check this link and show me all pictures.\n\nhttps://example.org/index.php?page=post&s=list&tags=all") == 'p', "a link with 'show me all pictures' continues with the picture list");
        ok(PagePictures.afterRead("Check this link and show me the picture https://example.org/a") == 'p' && PagePictures.afterRead("Check this link and show me everything.\n\nhttps://www.tagesschau.de/") == 'p' && PagePictures.afterRead("Lies https://example.org und zeig mir alle Bilder") == 'p', "one picture, everything, and German wording continue with the pictures too");
        ok(PagePictures.taskGoals("Tasks:\n1. Compare three e-bikes under 2000 euros\n- Find the best time to plant tomatoes; What does a heat pump cost in Germany").size() == 3 && PagePictures.taskGoals("Tasks: 1) Compare three e-bikes under 2000 euros").get(0).equals("Compare three e-bikes under 2000 euros") && PagePictures.taskGoals("Aufgaben: kurz\nFinde heraus, was eine Wärmepumpe kostet").size() == 1 && PagePictures.taskGoals("Task: one single task here").isEmpty(), "a task list is split into its goals, numbering removed, too short lines left out");
        ok(PagePictures.follow("Watch") == 'w' && PagePictures.follow("play it") == 'w' && PagePictures.follow("Open the video please") == 'w' && PagePictures.follow("Spiel es ab") == 'w' && PagePictures.follow("Download") == 'd' && PagePictures.follow("download it") == 'd' && PagePictures.follow("Lade es herunter") == 'd', "short follow-ups mean the page she last had");
        ok(PagePictures.follow("Watch out for the dog") == 0 && PagePictures.follow("Show me all pictures") == 0 && PagePictures.follow("What is a download?") == 0 && PagePictures.follow("open the timer app") == 0 && PagePictures.follow("") == 0, "ordinary messages are not follow-ups");
        ok(PagePictures.afterRead("https://example.org/a zeig mir alle Videos") == 'm' && PagePictures.afterRead("Check https://example.org and list the music") == 'm', "videos and music continue with the media list");
        ok(PagePictures.afterRead("https://example.org/pictures/show") == 0 && PagePictures.afterRead("Fasse https://example.org zusammen") == 0 && PagePictures.afterRead("What does https://example.org say about pictures?") == 0 && PagePictures.afterRead(null) == 0, "a link alone or a summary request only reads the page");
        ok("clock".equals(PhoneActions.standard("clock")) && "clock".equals(PhoneActions.standard("Clock app")) && "clock".equals(PhoneActions.standard("Uhr")) && "clock".equals(PhoneActions.standard("Wecker")) && "camera".equals(PhoneActions.standard("Kamera")) && "settings".equals(PhoneActions.standard("Einstellungen")) && "gallery".equals(PhoneActions.standard("Photos")) && "calculator".equals(PhoneActions.standard("Taschenrechner")) && "files".equals(PhoneActions.standard("Eigene Dateien")), "everyday app names in English and German lead to the phone's own app");
        ok(PhoneActions.standard("door") == null && PhoneActions.standard("") == null && PhoneActions.standard(null) == null && PhoneActions.standard("Netflix") == null, "other names are not guessed");
        PhoneActions.Action clock = PhoneActions.detect("Open the clock app");
        ok(clock != null && clock.kind.equals(PhoneActions.APP) && "clock".equals(PhoneActions.standard(clock.value)), "'Open the clock app' opens the clock, also on a phone where it is called 'Uhr'");
        PhoneActions.Action hour = PhoneActions.detect("Create a timer for 1h");
        ok(hour != null && hour.kind.equals(PhoneActions.TIMER) && hour.a == 3600, "'Create a timer for 1h' is a one hour timer");
        // The owner's exclusions for web pictures. Phrases are stored veiled like the other sensitive test texts.
        String news = "https://news.example.org/p.jpg", board = "https://b.example.xxx/t/1.jpg";
        ok(ImagePolicy.webPicture("A red panda on a branch", news, false) == ImagePolicy.WEB_OK && ImagePolicy.webPicture("Children playing football", news, false) == ImagePolicy.WEB_OK && ImagePolicy.webPicture("", news, false) == ImagePolicy.WEB_OK && ImagePolicy.webPicture("Ein Hund im Park", news, false) == ImagePolicy.WEB_OK, "ordinary pictures of ordinary pages are never touched, with or without caption");
        ok(ImagePolicy.webPicture(Veil.text("762227373f6920421a0a490258575167273c20323a275e56040d19414714302a23243d"), board, true) == ImagePolicy.WEB_OK && ImagePolicy.webPicture(Veil.text("252c291a313b364c05111a4c4b565926292b653d3c37485616060042"), board, true) == ImagePolicy.WEB_OK && ImagePolicy.webPicture(Veil.text("29302a20732f265f041c490d43475c352a6e323c25350d110c1b00"), board, true) == ImagePolicy.WEB_OK, "adult pictures and drawn fantasy beings are allowed");
        ok(ImagePolicy.webPicture(Veil.text("29302a2073253c411f"), board, true) == ImagePolicy.WEB_EXCLUDED && ImagePolicy.webPicture(Veil.text("29302a20733a3045190a050b44415867747b652a2c325f0545060049"), "https://x.example.org/7.jpg", false) == ImagePolicy.WEB_EXCLUDED, "minors are excluded, on any page");
        ok(ImagePolicy.webPicture(Veil.text("29302a20733e3c40170b490842541425203d313a283f44021c"), board, true) == ImagePolicy.WEB_EXCLUDED && ImagePolicy.webPicture(Veil.text("34203665202a3259"), board, true) == ImagePolicy.WEB_EXCLUDED && ImagePolicy.webPicture(Veil.text("29302a20732d36480603080748135524313c20203a"), board, true) == ImagePolicy.WEB_EXCLUDED, "animals, the excluded themes and faked pictures of real people are excluded");
        ok(ImagePolicy.webPicture("", board, true) == ImagePolicy.WEB_UNCHECKED && ImagePolicy.webPicture(null, board, true) == ImagePolicy.WEB_UNCHECKED, "a picture of an adult page without any tags cannot be checked and is not fetched");
        ok(ImagePolicy.adultPage("https://board.example.xxx/index.php", null) && !ImagePolicy.adultPage("https://www.tagesschau.de/", java.util.Arrays.asList("Kanzler spricht", "Wetter")) && ImagePolicy.adultPage("https://board.example.org/", java.util.Arrays.asList(Veil.text("29302a20733e3c40170b"), Veil.text("342036"), "a tree", Veil.text("29302a20"))) && !ImagePolicy.adultPage("not a url", null), "an adult page is recognised by its address or by its captions");
        Lang.set("de", "de");
        ok(PagePictures.mediaLine(1, "video", "", "https://example.org/media/intro.mp4", true).equals("1. Video · intro.mp4 · herunterladbar"), "an open file shows its file name");
        ok(PagePictures.mediaLine(2, "video", "", "https://www.youtube.com/embed/abc", false).equals("2. Video · www.youtube.com · nur ansehen oder anhören"), "a player of another service shows where it plays and that it is watch-only");
        ok(PagePictures.mediaLine(3, "audio", "Titelmusik", "https://example.org/a.mp3", true).equals("3. Ton · Titelmusik · herunterladbar"), "a title is preferred and sounds are named as sounds");
        System.out.println(n + " Update 37 checks passed");
    }
    /** The same rule as PictureSaver.folder, which needs Android classes and cannot be loaded here. */
    static String PictureSaver_folder(String mime) { return mime.startsWith("video/") ? "Movies" : mime.startsWith("audio/") ? "Music" : "Pictures"; }
}
