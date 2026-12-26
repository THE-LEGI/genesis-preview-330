package org.genesis.preview;

/** Update 36: the rules for the numbered pictures of a page. */
public final class Update36Test {
    static int n;
    static void ok(boolean value, String label) { if (!value) throw new AssertionError(label); n++; System.out.println("PASS " + label); }
    public static void main(String[] a) {
        for (String t : new String[]{"Show me all pictures", "show all the images of the page", "Zeig mir alle Bilder", "zeige mir die Bilder der Seite", "Welche Bilder hast du gesehen?", "Which pictures did you see?", "Liste alle Fotos auf", "gib mir alle bilder",
            "Show me the pictures", "Zeig mir die Bilder", "Zeig mir die Bilder bitte noch mal", "Give me the photos", "Which pictures are on the page?", "Welche Fotos sind auf der Seite?", "Show the images of the article", "Zeig mir alle Bilder, die du gesehen hast", "show me all the pictures you saw", "Display all images"})
            ok(PagePictures.wantsGallery(t), "asks for the list: " + t);
        for (String t : new String[]{"Create a picture of a cat", "Erstelle Bilder von einem Hund", "Zeig mir ein Bild von einer Katze", "How are you?", "show me https://example.org/pictures", "Sieh dir alle Bilder an", "Male mir Bilder und zeig sie", "",
            // Update 78: questions about the world, although a page was read before
            "What pictures did Van Gogh paint?", "Which photos are good for a passport?", "Welche Bilder malte Picasso?", "Show me pictures of cats", "Zeig mir Bilder von Katzen", "Show me all pictures of Van Gogh", "Zeig mir die Fotos von gestern", "What does the page say about pictures?", "Which images work best for a blog?", "Welche Fotos eignen sich für einen Lebenslauf?", "What are images?"})
            ok(!PagePictures.wantsGallery(t), "is not a request for the list: " + t);
        for (String t : new String[]{"Look at all pictures", "Sieh dir alle Bilder an", "schau dir bitte alle Bilder der Seite an", "Describe all the images", "Beschreibe alle Bilder"})
            ok(PagePictures.wantsLookAll(t), "asks her to look at all: " + t);
        ok(!PagePictures.wantsLookAll("Look at this picture") && !PagePictures.wantsLookAll("Zeig mir alle Bilder"), "showing is not looking");
        ok(PagePictures.namesPage("Zeig mir alle Bilder der Seite") && PagePictures.namesPage("show the pictures of that website") && !PagePictures.namesPage("Zeig mir alle Bilder"), "a request that names a page is recognised");
        ok(PagePictures.number("3", 12, true) == 3 && PagePictures.number("#7", 12, true) == 7 && PagePictures.number("12.", 12, true) == 12, "a bare number right after the list means that picture");
        ok(PagePictures.number("3", 12, false) == 0 && PagePictures.number("42", 50, false) == 0, "a bare number later in the chat is an ordinary message");
        for (String t : new String[]{"Bild 3", "bild nr. 3", "Picture 3", "picture number 3 please", "Gib mir Bild 3", "Zeig mir das Bild 3", "Nummer 3 bitte", "give me the picture #3", "die 3", "Bitte Bild 3."})
            ok(PagePictures.number(t, 12, false) == 3, "names picture three: " + t);
        ok(PagePictures.number("Bild 13", 12, false) == -1 && PagePictures.number("0", 12, true) == -1 && PagePictures.number("99", 12, true) == -1, "a number outside the list is answered, not guessed");
        ok(PagePictures.number("Bild 3", 0, true) == 0 && PagePictures.number("3", 0, true) == 0, "no list, no number");
        for (String t : new String[]{"3 apples please", "I have 3 cats", "Was ist 3 mal 4?", "Bild 3 und 4", "2024", "Erstelle Bild 3 neu mit Sonne", "picture"})
            ok(PagePictures.number(t, 12, true) <= 0 && PagePictures.number(t, 12, false) == 0, "is not a picture number: " + t);
        ok(PagePictures.fileName("https://www.Example.org/a/b.jpg", 3, "jpg").equals("GENESIS-Example.org-3.jpg") && PagePictures.fileName("not a url", 4, "exe").equals("GENESIS-page-4.jpg") && PagePictures.fileName("https://example.org/x", 5, "WEBP").equals("GENESIS-example.org-5.webp"), "saved pictures get a safe name");
        ok(!PagePictures.fileName("https://exa/../mple.org/../../x", 1, "../png").contains("/") && !PagePictures.fileName("https://" + "a".repeat(200) + ".org/x", 1, "png").contains(".."), "a file name never contains a path");
        ok(PagePictures.mime("png").equals("image/png") && PagePictures.mime("webp").equals("image/webp") && PagePictures.mime("gif").equals("image/gif") && PagePictures.mime("jpg").equals("image/jpeg"), "the file type follows the real picture format");
        ok(PagePictures.size(900).equals("1 KB") && PagePictures.size(412000).equals("402 KB") && PagePictures.size(5 * 1048576).equals("5.0 MB"), "sizes are readable");
        ok(PagePictures.sample(4000, 3000, 360) == 8 && PagePictures.sample(300, 200, 360) == 1 && PagePictures.sample(720, 400, 360) == 2 && PagePictures.sample(8000, 6000, 1600) == 4, "large pictures are decoded small for the preview");
        Lang.set("en", "en");
        ok(PagePictures.line(2, "A red panda", 800, 600).equals("2. A red panda (800×600)") && PagePictures.line(1, " ", 0, 0).equals("1. Picture without a caption"), "the numbered line shows caption and size");
        System.out.println(n + " Update 36 checks passed");
    }
}
