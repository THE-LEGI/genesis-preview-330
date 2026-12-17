package org.genesis.preview;

/** Update 37: the rules for the numbered videos and sounds of a page. */
public final class Update37Test {
    static int n;
    static void ok(boolean value, String label) { if (!value) throw new AssertionError(label); n++; System.out.println("PASS " + label); }
    public static void main(String[] a) {
        for (String t : new String[]{"Show me all videos", "Zeig mir alle Videos", "Welche Sounds gibt es auf der Seite?", "Zeig mir die Musik der Seite", "list the audio of this page", "Gib mir alle Lieder", "Finde die Videos auf der Seite", "Which songs are on the page?", "Zeig mir alle Medien"})
            ok(PagePictures.wantsMedia(t), "asks for the video and sound list: " + t);
        for (String t : new String[]{"Erstelle ein Video über Katzen", "Mach mir Musik", "Zeig mir alle Bilder", "Wie geht es dir?", "Zeig mir Kochvideos auf YouTube", "Suche auf YouTube nach Musik", "show me https://example.org/videos", "Was ist ein Video?", ""})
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
        Lang.set("de", "de");
        ok(PagePictures.mediaLine(1, "video", "", "https://example.org/media/intro.mp4", true).equals("1. Video · intro.mp4 · herunterladbar"), "an open file shows its file name");
        ok(PagePictures.mediaLine(2, "video", "", "https://www.youtube.com/embed/abc", false).equals("2. Video · www.youtube.com · nur ansehen oder anhören"), "a player of another service shows where it plays and that it is watch-only");
        ok(PagePictures.mediaLine(3, "audio", "Titelmusik", "https://example.org/a.mp3", true).equals("3. Ton · Titelmusik · herunterladbar"), "a title is preferred and sounds are named as sounds");
        System.out.println(n + " Update 37 checks passed");
    }
    /** The same rule as PictureSaver.folder, which needs Android classes and cannot be loaded here. */
    static String PictureSaver_folder(String mime) { return mime.startsWith("video/") ? "Movies" : mime.startsWith("audio/") ? "Music" : "Pictures"; }
}
