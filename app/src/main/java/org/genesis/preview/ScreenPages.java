package org.genesis.preview;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Update 78: which pages Gen never reads while she learns from the screen. {@link ScreenPolicy} knows the app, but a browser shows the bank,
 * the mailbox and the newspaper in one and the same app. So here the address, the title and the words of the page decide. The address
 * serves this decision only, it is never kept. Plain logic, tested on the build computer.
 */
final class ScreenPages {
    private ScreenPages() {}
    /** A page is open to her, a talk with other people (mail, messages: only when the owner allowed private apps), or never read. */
    static final int OPEN = 0, TALK = 1, NEVER = 2;

    private static final String[] BROWSERS = {"browser", "chrome", "chromium", "firefox", "fenix", "fennec", "mozilla", "opera", "brave", "emmx", "duckduckgo", "vivaldi", "ecosia", "cromite", "bromite", "qwant", "startpage"};
    static boolean browser(String pkg) { return pkg != null && has(pkg.toLowerCase(Locale.ROOT), BROWSERS); }

    // ---- the address ----
    private static final Pattern ADDRESS = Pattern.compile("(?:https?://)?((?:[\\p{L}\\p{N}](?:[\\p{L}\\p{N}-]{0,61}[\\p{L}\\p{N}])?\\.){1,9}(?!(?:pdf|jpe?g|png|gif|webp|zip|apk|docx?|xlsx?|pptx?|txt|csv|mp3|mp4)\\b)\\p{L}{2,24})(?::\\d{1,5})?(?=$|[/?#\\s.,;:])([/?#]\\S*)?", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /** The address at the beginning of what an address bar shows, small letters, without "https://" and "www.". Anything else, also a typed search, gives "". */
    static String address(CharSequence shown) {
        if (shown == null) return "";
        String s = (shown.length() > 600 ? shown.subSequence(0, 600) : shown).toString().replaceAll("[\\p{Cf}\\p{Cc}]", "").trim();
        Matcher m = ADDRESS.matcher(s); if (!m.lookingAt()) return "";
        String a = (m.group(1) + (m.group(2) == null ? "" : m.group(2))).toLowerCase(Locale.ROOT); return a.startsWith("www.") ? a.substring(4) : a;
    }

    /** Parts of names that speak for themselves, wherever they stand in the name of a website. */
    private static final String[] NEVER_IN_NAME = {
        "bank", "sparkasse", "raiffeisen", "comdirect", "consors", "paypal", "klarna", "giropay", "paydirekt", "paysafe", "skrill", "revolut", "traderepublic", "scalable", "flatex", "degiro", "broker", "justtrade", "etoro",
        "coinbase", "binance", "bitpanda", "bitvavo", "kraken", "crypto", "wallet", "schufa", "kredit", "finanzamt", "steuer", "versicher", "insurance", "payment", "checkout", "bezahl", "zahlung", "americanexpress", "mastercard", "barclay", "santander", "wellsfargo", "capitalone", "postfinance",
        "login", "signin", "anmeld", "password", "passwort", "keepass", "lastpass", "bitwarden", "dashlane", "nordpass", "kundenkonto", "kundenportal", "kundencenter", "myaccount", "meinkonto",
        "health", "gesund", "krank", "arzt", "aerzt", "doctor", "doktor", "doctolib", "jameda", "klinik", "clinic", "hospital", "medic", "medizin", "apothek", "pharma", "patient", "therap", "barmer", "knappschaft", "webmd", "symptom", "diagnos", "psych", "schwanger", "pregnan", "onmeda",
        "ausweis", "bundid", "rentenversicherung", "arbeitsagentur", "jobcenter"};
    /** Short names count only when they stand alone: "ing.de" is a bank, "ing-buero-meier.de" is not. */
    private static final Set<String> NEVER_NAME = set("ing", "ing-diba", "dkb", "n26", "hvb", "gls", "c24", "wise", "bunq", "monzo", "hsbc", "ubs", "zkb", "chase", "visa", "amex", "stripe", "elster", "1password", "tk", "aok", "dak", "ikk", "ikk-classic", "hkk", "kkh", "sbk", "nhs", "ada");
    /** In front of the name of a website they mean its customers' area: "mein.anbieter.de", but not "mein-schoener-garten.de". */
    private static final Set<String> NEVER_FRONT = set("mein", "meine", "my", "id", "idp", "identity", "account", "accounts", "konto", "auth", "oauth", "sso", "secure", "logon", "pay", "pass", "banking");
    private static final String[] TALK_IN_NAME = {"webmail", "mailbox", "tutanota", "posteo", "fastmail", "protonmail", "roundcube", "whatsapp", "telegram", "messenger", "threema", "discord", "skype", "snapchat", "tinder", "bumble", "grindr", "lovoo", "parship", "chat.google"};
    private static final Set<String> TALK_NAME = set("mail", "email", "outlook", "owa", "tuta", "inbox"), TALK_FRONT = set("navigator", "3c", "messages", "teams", "photos", "fotos");
    /** Parts of the way behind the name: "/login", "/mein-konto", "/checkout" … (written without hyphens here). */
    private static final Set<String> NEVER_WAY = set("login", "logon", "signin", "signon", "anmelden", "anmeldung", "einloggen", "auth", "authorize", "oauth", "oauth2", "sso", "saml", "2fa", "mfa", "otp", "password", "passwort", "kennwort", "forgotpassword", "passwortvergessen", "resetpassword",
        "register", "registrieren", "registrierung", "signup", "account", "accounts", "myaccount", "konto", "meinkonto", "kundenkonto", "banking", "onlinebanking", "checkout", "kasse", "pay", "payment", "payments", "bezahlen", "zahlung", "zahlungsart", "billing", "health", "gesundheit", "medizin", "patient");
    private static final Set<String> TALK_WAY = set("mail", "webmail", "inbox", "posteingang", "messages", "messaging", "message", "dm");
    private static final String[] NEVER_TITLE = {"anmelden", "einloggen", "log in", "login", "log-in", "sign in", "signin", "sign-in", "sign up", "registrieren", "passwort", "password", "kennwort", "onlinebanking", "online-banking", "online banking", "kontostand", "kontoübersicht", "kontoumsätze", "überweisung", "account balance",
        "checkout", "zur kasse", "zahlungsart", "payment", "krankenkasse", "krankheit", "patient", "befund", "diagnose", "diagnosis", "symptom", "medikament", "medication", "therapie", "therapy", "arzttermin", "gesundheit", "health"};
    private static final String[] TALK_TITLE = {"posteingang", "postfach", "inbox", "webmail", "gmail", "whatsapp web", "direktnachricht", "direct message"};

    /** What address and title say about a page. Several addresses may be given, one in each line: the strictest one counts. */
    static int page(String address, String title) {
        int worst = OPEN;
        for (String one : (address == null ? "" : address).split("\n")) worst = Math.max(worst, place(one));
        String t = title == null ? "" : title.toLowerCase(Locale.ROOT);
        return has(t, NEVER_TITLE) ? NEVER : has(t, TALK_TITLE) ? Math.max(worst, TALK) : worst;
    }
    private static int place(String address) {
        int cut = 0; while (cut < address.length() && "/?#:".indexOf(address.charAt(cut)) < 0) cut++;
        String name = address.substring(0, cut); String[] parts = name.split("\\."), way = address.substring(cut).replaceAll("[-_]|%20", "").split("[/?#&=.;]"); int n = parts.length;
        if (has(name, NEVER_IN_NAME) || any(parts, NEVER_NAME, n - 1) || any(parts, NEVER_FRONT, n - 2) || any(way, NEVER_WAY, way.length)) return NEVER;
        return has(name, TALK_IN_NAME) || any(parts, TALK_NAME, n - 1) || any(parts, TALK_FRONT, n - 2) || any(way, TALK_WAY, way.length) || address.startsWith("instagram.com/direct") ? TALK : OPEN;
    }

    /** What browsers write on their own controls while a private tab is open. */
    private static final String[] PRIVATE_TAB = {"incognito", "inkognito", "inprivate", "secret mode", "geheimmodus", "geheimer modus", "private mode", "private tab", "private browsing", "privater modus", "privater tab", "privaten tab", "private tabs", "privates surfen", "privates fenster"};
    static boolean privateTab(CharSequence own) { return has(own.toString().toLowerCase(Locale.ROOT), PRIVATE_TAB); }

    /** The address bar hides while the owner scrolls, the title stays. So the address seen last with the same title still belongs to the page. */
    static final class Addresses {
        private final Map<String, String[]> last = new HashMap<>();
        /** The address of the page, "" when this browser has never shown one, or null when it is not known: then the page is not read. */
        String of(String pkg, String shown, String title) {
            if (!shown.isEmpty()) { last.put(pkg, new String[]{title, shown}); return shown; }
            String[] l = last.get(pkg); return l == null ? "" : !title.isEmpty() && l[0].equals(title) ? l[1] : null;
        }
    }

    // ---- the words on the screen ----
    /** Labels of pages about money, orders and illness, and the folders of a mailbox. A single word says nothing; the labels of one kind come together. */
    private static final String[] MONEY = {"kontostand", "umsätze", "überweisung", "dauerauftr", "girokonto", "tagesgeld", "sparkonto", "finanzübersicht", "kontoübersicht", "gesamtvermögen", "freistellungsauftr", "account balance", "available balance", "current balance", "recent transactions", "direct debit", "standing order", "checking account", "savings account", "current account"},
        ORDER = {"zahlungsart", "rechnungsadresse", "lieferadresse", "zahlungspflichtig bestellen", "kostenpflichtig bestellen", "payment method", "billing address", "shipping address", "place your order", "place order"},
        CARE = {"versichertennummer", "krankenkasse", "arztbrief", "befunde", "laborwerte", "medikationsplan", "e-rezept", "impfpass", "krankmeldung", "krankschreibung", "patientenakte", "test results", "medical record", "prescriptions", "vorerkrankung", "blutgruppe", "blood type"};
    private static final Set<String> MAIL = set("posteingang", "gesendet", "entwürfe", "papierkorb", "spam", "junk", "ungelesen", "e-mail schreiben", "neue e-mail", "inbox", "sent", "drafts", "trash", "unread", "compose", "outbox", "postausgang");
    private static final String AMOUNT = "(?:[-+\u2212]?\\d[\\d.,' \u00a0]*\\s?(?:€|eur\\b|\\$|usd\\b|£|gbp\\b|chf\\b)|(?:€|\\$|£|chf|eur)\\s?[-+\u2212]?\\d)";
    private static final Pattern BALANCE = Pattern.compile("(?:kontostand|verfügbarer betrag|guthaben|saldo|account balance|available balance|current balance|total balance)[^\\d€$£]{0,60}" + AMOUNT);

    /** What the text of a screen says about it, in every app. Labels are short; a long line that speaks about banks is an article. */
    static int words(String text) {
        String all = text.toLowerCase(Locale.ROOT); if (BALANCE.matcher(all).find()) return NEVER;
        Set<String> money = new HashSet<>(), order = new HashSet<>(), care = new HashSet<>(), mail = new HashSet<>();
        for (String line : all.split("\n")) {
            if (line.length() > 40) continue;
            collect(line, MONEY, money); collect(line, ORDER, order); collect(line, CARE, care);
            String bare = line.replaceAll("[\\d()+,.:•·]", " ").trim(); if (MAIL.contains(bare)) mail.add(bare);
        }
        return money.size() > 2 || order.size() > 1 || care.size() > 1 ? NEVER : mail.size() > 2 ? TALK : OPEN;
    }

    // ---- fields and values ----
    private static final Pattern SECRET_FIELD = Pattern.compile("passwor|kennwort|passphrase|passcode|kartennummer|card.?number|cardnumber|kontonummer|account.?number|sicherheitscode|security.?code|prüf(?:ziffer|nummer)|einmalcode|one.?time.?code|verification|bestätigungscode|(?<![\\p{L}\\p{N}])(?:pin|puk|tan|otp|cvv|cvc|iban|2fa|totp|mfa)(?![\\p{L}\\p{N}])");
    /** A field for something secret: by its kind (Android's input type, also when the eye beside it shows the password), or by its hint and name. */
    static boolean secretField(int inputType, CharSequence about) {
        int kind = inputType & 15, form = inputType & 0xff0;
        if (kind == 1 && (form == 0x80 || form == 0xe0) || kind == 2 && form == 0x10) return true;
        return about != null && SECRET_FIELD.matcher(about.toString().toLowerCase(Locale.ROOT).replace('_', ' ')).find();
    }

    private static final String EDGE = "(?<![\\p{L}\\p{N}_])", END = "(?![\\p{L}\\p{N}_])";
    private static final Pattern SECRET_WORD = Pattern.compile("(?i)" + EDGE + "(?:pass(?:wor[dt]|phrase|code)?|kennwort|pin|puk|tan|otp|cvv|cvc|(?:security|verification|sicherheits|bestätigungs|zugangs|freischalt|einmal)?[ -]?code|prüf(?:ziffer|nummer)|recovery (?:key|phrase)|seed phrase|private key|api[ _-]?key|token|secret|kontonummer|account number|kartennummer|card number|iban|zugangsdaten)" + END);
    private static final Pattern CODE = Pattern.compile("(?<!\\d)(?:\\d{4,8}|\\d{3}[ -]\\d{3,4}|\\d{2}[ -]\\d{2}[ -]\\d{2}(?:[ -]\\d{2})?)(?!\\d)");
    private static final Pattern KEY = Pattern.compile(EDGE + "(?=[A-Za-z0-9_\\-]*\\d)(?=[A-Za-z0-9_\\-]*[A-Za-z])[A-Za-z0-9_\\-]{24,}(?![\\p{L}\\p{N}])");
    private static final Pattern MIXED = Pattern.compile(EDGE + "(?=[A-Za-z0-9]*\\d)(?=[A-Za-z0-9]*[A-Za-z])[A-Za-z0-9]{5,}" + END);
    private static final Pattern LONG_NUMBER = Pattern.compile("(?<!\\d)\\d(?:[ \\-]?\\d){11,60}"), HIDDEN_NUMBER = Pattern.compile("(?:(?:[•●]{2,}|[*·]{3,}|" + EDGE + "[xX]{4})[ -]?){1,8}\\d{2,4}(?!\\d)");
    private static final Pattern IBAN = Pattern.compile(EDGE + "[A-Z]{2}\\d{2}(?: ?[A-Z0-9]{4}){3,7}(?: ?[A-Z0-9]{1,4})?" + END);
    private static final Pattern VALUE = Pattern.compile("\\S+|[\\d \\-/]+");

    /** Takes out what could be a password, a card or account number or a code, before anything is kept. {@code native_screen.scrub} does the same once more. */
    static String clean(String text) {
        StringBuilder out = new StringBuilder(); boolean label = false;
        for (String raw : text.split("[\r\n]")) {
            String line = raw.trim().replaceAll("\\s+", " "); if (line.isEmpty()) continue;
            if (label && VALUE.matcher(line).matches()) { label = false; continue; }              // "Password" stands above its value
            label = false;
            if (SECRET_WORD.matcher(line).find()) {
                label = line.length() < 40;
                if (label || line.indexOf(':') >= 0 || line.indexOf('=') >= 0 || CODE.matcher(line).find() || MIXED.matcher(line).find()) continue;
            }
            line = IBAN.matcher(line).replaceAll("[account removed]"); line = LONG_NUMBER.matcher(line).replaceAll("[number removed]");
            line = HIDDEN_NUMBER.matcher(line).replaceAll("[number removed]"); line = KEY.matcher(line).replaceAll("[key removed]");
            out.append(line).append('\n');
        }
        return out.toString().trim();
    }

    private static Set<String> set(String... words) { return new HashSet<>(Arrays.asList(words)); }
    private static boolean has(String text, String[] words) { for (String w : words) if (text.contains(w)) return true; return false; }
    private static void collect(String line, String[] words, Set<String> found) { for (String w : words) if (line.contains(w)) found.add(w); }
    /** One of the first {@code n} parts is such a word. */
    private static boolean any(String[] parts, Set<String> words, int n) { for (int i = 0; i < n; i++) if (words.contains(parts[i])) return true; return false; }
}
