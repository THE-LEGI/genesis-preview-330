package org.genesis.preview;

/** Update 78: which pages in a browser are never read while Gen learns from the screen, and what is taken out of the text before it is kept. */
public final class ScreenPagesTest {
    private static int n;
    private static void ok(boolean good, String what) { n++; if (!good) throw new AssertionError(what); }
    private static void kind(int want, String shown, String title) {
        String address = ScreenPages.address(shown); ok(!address.isEmpty(), "an address: " + shown); int got = ScreenPages.page(address, title);
        ok(got == want, shown + " (" + title + "): " + got + " instead of " + want);
    }
    private static String again(String s, int times) { StringBuilder b = new StringBuilder(); for (int i = 0; i < times; i++) b.append(s); return b.toString(); }

    public static void main(String[] args) {
        // the app
        for (String p : new String[] {"com.android.chrome", "com.sec.android.app.sbrowser", "org.mozilla.firefox", "org.mozilla.focus", "com.microsoft.emmx", "com.opera.browser", "com.brave.browser", "com.duckduckgo.mobile.android", "com.vivaldi.browser", "com.kiwibrowser.browser"}) ok(ScreenPages.browser(p), "a browser: " + p);
        for (String p : new String[] {"com.game.fun", "de.spiegel.android.app.spon", "com.google.android.youtube", null}) ok(!ScreenPages.browser(p), "no browser: " + p);

        // the address bar
        ok(ScreenPages.address("https://www.Example.com/Path?q=1").equals("example.com/path?q=1") && ScreenPages.address("de.wikipedia.org/wiki/Vulkan").equals("de.wikipedia.org/wiki/vulkan"), "with and without https");
        ok(ScreenPages.address("\u200eheise.de").equals("heise.de") && ScreenPages.address("example.com. Suchen oder Adresse eingeben").equals("example.com") && ScreenPages.address("müller-brot.de").equals("müller-brot.de") && ScreenPages.address("localhost.dev:8080/a").equals("localhost.dev/a"), "marks, following words, umlauts, a port");
        for (String s : new String[] {"", "Suchen oder Webadresse eingeben", "wetter morgen", "12:45", "Version 78.1", "bericht.pdf wurde heruntergeladen", "3 offene Tabs", "192.168.178.1"}) ok(ScreenPages.address(s).isEmpty(), "no address: " + s);
        ok(ScreenPages.address(null).isEmpty() && ScreenPages.address(again("a", 5000)).isEmpty() && ScreenPages.address(again("a.", 5000)).length() < 700, "nothing, one endless word, endless points");

        // never read: money, payment, sign-in, health, identity
        for (String s : new String[] {"sparkasse-koelnbonn.de/de/home.html", "www.commerzbank.de", "banking.ing.de/app", "ing.de", "www.ing-diba.de", "dkb.de", "app.n26.com", "meine.deutsche-bank.de", "volksbank-ulm.de", "comdirect.de", "consorsbank.de", "www.paypal.com/myaccount/summary", "klarna.com", "app.traderepublic.com", "wise.com",
            "pay.google.com", "www.amazon.de/gp/checkout/select", "shop.example.de/kasse", "example.com/zahlung/karte", "coinbase.com", "chase.com", "wellsfargo.com",
            "accounts.google.com/v3/signin", "login.microsoftonline.com", "github.com/login", "github.com/login?return_to=%2F", "example.org/sign-in", "example.org/user/sign_in", "forum.example.de/ucp.php?mode=login", "example.de/mein-konto", "example.com/account/orders", "id.sonos.com", "mein.ionos.de", "auth.example.net", "example.com/passwort-vergessen", "vault.bitwarden.com",
            "doctolib.de/hautarzt/koeln", "www.tk.de/service", "aok.de", "ikk-classic.de", "barmer.de", "gesund.bund.de/kopfschmerzen", "netdoktor.de", "apotheken-umschau.de", "mychart.example-hospital.org", "nhs.uk", "www.spiegel.de/gesundheit/artikel", "krankenhaus-porz.de",
            "elster.de/eportal", "ausweisapp.bund.de"}) kind(ScreenPages.NEVER, s, "Startseite");
        kind(ScreenPages.NEVER, "example.com", "Anmelden – Beispiel"); kind(ScreenPages.NEVER, "example.com", "Log in to continue"); kind(ScreenPages.NEVER, "example.com", "Mein Online-Banking"); kind(ScreenPages.NEVER, "google.com/search?q=x", "migräne symptome - Google Suche");
        ok(ScreenPages.page("", "Umsätze und Kontostand") == ScreenPages.NEVER && ScreenPages.page("wikipedia.org\npaypal.com", "") == ScreenPages.NEVER, "the title alone is enough, and so is one of two addresses");

        // mail and messages: like the apps for them, only when the owner allowed private apps
        for (String s : new String[] {"mail.google.com/mail/u/0", "outlook.live.com/mail/0", "navigator.web.de/mail", "bap.navigator.gmx.net/mail", "3c.gmx.net/mail/client", "mail.proton.me/u/0/inbox", "icloud.com/mail", "web.whatsapp.com", "web.telegram.org/k", "messages.google.com/web", "instagram.com/direct/inbox", "facebook.com/messages/t/1", "teams.microsoft.com", "photos.google.com", "webmail.example.de"}) kind(ScreenPages.TALK, s, "Übersicht");
        kind(ScreenPages.TALK, "example.com", "Posteingang (3)"); kind(ScreenPages.NEVER, "mail.google.com", "Bei Gmail anmelden");

        // ordinary reading goes on
        for (String s : new String[] {"de.wikipedia.org/wiki/Vulkan", "www.tagesschau.de/ausland/europa/artikel-100.html", "heise.de/news/Neue-Handys-im-Test-1234567.html", "mein-schoener-garten.de/rosen", "chefkoch.de/rezepte/1", "github.com/openai/whisper", "reddit.com/r/android/comments/1", "youtube.com/watch?v=abc", "web.de/magazine/wissen", "gmx.net", "my-hammer.de", "ing-buero-meier.de", "example.com/blog/how-to-build-a-login-page", "bbc.co.uk/news/world", "id-magazine.com", "stackoverflow.com/questions/1/how-do-i-sort", "kicker.de"}) kind(ScreenPages.OPEN, s, "Rosen im Sommer richtig schneiden");

        // private tabs
        for (String s : new String[] {"2 offene Inkognito-Tabs", "Incognito", "Geheimmodus", "Secret mode", "Privater Modus", "InPrivate"}) ok(ScreenPages.privateTab("example.com\n" + s), "a private tab: " + s); ok(!ScreenPages.privateTab("example.com\n3 offene Tabs, zum Wechseln tippen\nStartseite"), "an ordinary tab");

        // the address bar hides while scrolling
        ScreenPages.Addresses a = new ScreenPages.Addresses(); String chrome = "com.android.chrome", other = "org.mozilla.firefox";
        ok(a.of(chrome, "", "Neues").equals(""), "a browser that has shown no address yet"); ok(a.of(chrome, "example.com", "Neues").equals("example.com") && a.of(chrome, "", "Neues").equals("example.com"), "hidden, same title: still the same page");
        ok(a.of(chrome, "", "Mein Konto") == null, "hidden, another title: not known, so not read"); ok(a.of(other, "", "Neues").equals(""), "every browser for itself"); a.of(chrome, "dkb.de", ""); ok(a.of(chrome, "", "") == null, "without a title nothing is guessed");

        // the words on the screen, in every app
        ok(ScreenPages.words("Guten Morgen\nGirokonto\nKontostand\n1.234,56 €\nÜberweisen") == ScreenPages.NEVER && ScreenPages.words("Your available balance: $ 1,204.11") == ScreenPages.NEVER && ScreenPages.words("Guthaben 12,50 EUR") == ScreenPages.NEVER, "a balance with an amount");
        ok(ScreenPages.words("Übersicht\nUmsätze\nÜberweisung\nDaueraufträge\nPostfach") == ScreenPages.NEVER, "the menu of a bank"); ok(ScreenPages.words("Lieferadresse\nZahlungsart\nJetzt kaufen") == ScreenPages.NEVER && ScreenPages.words("Shipping address\nPayment method\nPlace order") == ScreenPages.NEVER, "paying in a shop");
        ok(ScreenPages.words("Meine Befunde\nMedikationsplan\nTermine") == ScreenPages.NEVER, "a patient file"); ok(ScreenPages.words("Posteingang (12)\nGesendet\nEntwürfe 3\nPapierkorb") == ScreenPages.TALK && ScreenPages.words("Inbox\nSent\nDrafts\nTrash") == ScreenPages.TALK, "the folders of a mailbox");
        ok(ScreenPages.words("Alle Artikel\nZahlungsarten\nVersand\nRosenschere\n24,99 €\nIn den Warenkorb") == ScreenPages.OPEN, "a product page with its footer");
        ok(ScreenPages.words("So funktioniert der neue Dauerauftrag, den viele Banken jetzt anbieten.\nWer eine Überweisung in Echtzeit schickt, zahlt ab Oktober keine Gebühr mehr dafür.\nAuch Umsätze werden sofort angezeigt, sagt der Verband der Sparkassen am Montag.") == ScreenPages.OPEN, "an article about banks stays readable");
        ok(ScreenPages.words("") == ScreenPages.OPEN && ScreenPages.words("Vulkane\nWie sie entstehen\nLava ist geschmolzenes Gestein.") == ScreenPages.OPEN, "ordinary text"); long t = System.nanoTime(); ScreenPages.words(again("kontostand " + again("x", 70), 80)); ScreenPages.clean(again("1 2 ", 1500)); ScreenPages.clean(again("aB3", 2000)); ok((System.nanoTime() - t) / 1000000 < 1500, "long screens do not take long");

        // fields
        ok(ScreenPages.secretField(1 | 0x80, "") && ScreenPages.secretField(1 | 0xe0, null) && ScreenPages.secretField(2 | 0x10, null) && ScreenPages.secretField(1 | 0x80 | 0x80000, null), "password fields by their kind, also when the password is made visible");
        for (String s : new String[] {"Passwort", "PIN", "com.app:id/et_pin", "Kartennummer", "Card number", "CVV", "IBAN des Empfängers", "SMS-Code: verification", "one-time code", "Bestätigungscode"}) ok(ScreenPages.secretField(1, s), "a field for something secret: " + s);
        for (String s : new String[] {"Suchen", "Kommentar schreiben", "Spinner", "instant search", "com.app:id/shopping_list", null}) ok(!ScreenPages.secretField(1, s), "an ordinary field: " + s); ok(!ScreenPages.secretField(1 | 0x10, "com.android.chrome:id/url_bar"), "an address bar");

        // what is taken out before a note is kept
        String cleaned = ScreenPages.clean("Vulkane\nPasswort: sommer2024\nKarte 4111 1111 1111 1111 gültig\nIBAN DE89 3704 0044 0532 0130 00\nAn DE89 3704 0044 0532 0130 00 gezahlt\nLava ist heiß.\nPasswort\nhunter\nWeiter lesen\nDein Einmalcode\n483 920\nEnde");
        ok(cleaned.equals("Vulkane\nKarte [number removed] gültig\nAn [account removed] gezahlt\nLava ist heiß.\nWeiter lesen\nEnde"), "values go, the text around them stays: " + cleaned.replace("\n", " | "));
        ok(ScreenPages.clean("Visa •••• 1234 wird belastet").equals("Visa [number removed] wird belastet") && ScreenPages.clean("Schlüssel " + "sk_" + "live_" + "a1b2".repeat(6) + " hier").equals("Schlüssel [key removed] hier"), "a hidden card number and a long key");
        ok(ScreenPages.clean("Dein Code lautet AB12CD und gilt zehn Minuten lang für alle Geräte").isEmpty() && ScreenPages.clean("Your code is 48-39-20, please do not share it with anybody else at all").isEmpty(), "codes with letters or hyphens");
        String keep = "Ein gutes Passwort ist lang, einmalig und steht nirgends im Klartext auf einem Zettel.\nDer Vulkan ist 3357 Meter hoch, 1991 brach er zuletzt aus.\nMaxx 2024 gewinnt"; ok(ScreenPages.clean(keep).equals(keep), "ordinary sentences and numbers stay");
        ok(ScreenPages.clean("").isEmpty() && ScreenPages.clean("\n \n").isEmpty(), "nothing in, nothing out");
        System.out.println("PASS screen pages " + n + " checks");
    }
}
