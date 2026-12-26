package org.genesis.preview;

import java.util.Locale;

/**
 * Update 34: rules for learning from the screen. Plain logic, tested on the build computer.
 * Only apps the owner allowed are read, typed text and password fields are never read, and
 * apps that handle money, passwords or identity are always skipped.
 */
final class ScreenPolicy {
    private ScreenPolicy() {}
    static final int MIN_CHARS = 80, MAX_CHARS = 6000, MAX_NODES = 600;
    /** Shortest time between two notes from the same app. */
    static final long GAP_MS = 8000;

    private static final String[] NEVER = {
        "bank", "sparkasse", "volksbank", "raiffeisen", "paypal", "wallet", "pay.", ".pay", "klarna", "transferwise", "com.wise", "revolut", "n26", "number26", "finanz", "finance", "steuer", "depot", "traderepublic", "scalable", "comdirect", "dkb", "ing.diba", "postbank", "commerz", "santander", "targobank", "hypovereins",
        "trade", "broker", "crypto", "coinbase", "binance", "kraken", "bitpanda", "ledger", "metamask", "trust.wallet",
        "password", "passwort", "keepass", "bitwarden", "1password", "lastpass", "dashlane", "enpass", "nordpass", "keeper", "authenticator", "authy", ".otp", "2fa", "pushtan", "phototan", ".tan", "securego",
        "ausweis", ".eid", "elster", "health", "tk.app", "barmer", "aok.", "insurance",
        "inputmethod", "keyboard", "honeyboard", "gboard", "swiftkey",
        "com.android.systemui", "com.android.settings", "com.samsung.android.lool", "com.android.vending", "packageinstaller", "permissioncontroller", "biometrics", "keyguard", "lockscreen", "knox", "securefolder", "samsung.android.samsungpass", "samsung.android.spay",
        "org.genesis.preview"
    };

    /** Private conversations of other people: read only when the owner switched this on separately. */
    private static final String[] PRIVATE = {"whatsapp", "telegram", "signal", "messenger", "messaging", "threema", "viber", "wechat", "line.android", "snapchat", "discord", "skype", "teams",
        "mail", "gm", "outlook", "k9", "protonmail", "tutanota", "mms", "sms", "dialer", "contacts", "incallui", "gallery", "photos", "tinder", "bumble", "grindr", "lovoo"};

    static boolean privateApp(String pkg) {
        if (pkg == null) return true;
        String p = pkg.toLowerCase(Locale.ROOT);
        for (String word : PRIVATE) {
            if (word.equals("gm") ? p.equals("com.google.android.gm") : p.contains(word)) return true;
        }
        return false;
    }

    /** The decision for one app: never-list first, then the owner's own block list, then the private-apps switch. */
    static boolean readable(String pkg, java.util.Set<String> ownerBlocked, boolean privateAppsAllowed) {
        if (!validPackage(pkg) || alwaysSkipped(pkg)) return false;
        if (ownerBlocked != null && ownerBlocked.contains(pkg)) return false;
        return privateAppsAllowed || !privateApp(pkg);
    }

    /** True for apps that are never read, whatever the owner chose. */
    static boolean alwaysSkipped(String pkg) {
        if (pkg == null || pkg.isEmpty()) return true;
        String p = pkg.toLowerCase(Locale.ROOT);
        for (String word : NEVER) if (p.contains(word)) return true;
        return false;
    }

    static boolean validPackage(String pkg) { return pkg != null && pkg.length() <= 120 && pkg.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+"); }

    /** App name safe to store: letters, digits and a few signs, at most 60 characters. */
    static String label(String raw, String pkg) {
        String s = raw == null ? "" : raw.replaceAll("[^A-Za-z0-9 ._\\-+&()äöüÄÖÜß]", " ").trim().replaceAll(" +", " ");
        if (s.isEmpty()) { s = pkg == null ? "App" : pkg.replaceAll("[^A-Za-z0-9._]", ""); }
        return s.length() > 60 ? s.substring(0, 60).trim() : s;
    }

    /** One readable line from a screen element, or "" when it should not be kept. */
    static String line(CharSequence text) {
        if (text == null) return "";
        String s = text.toString().replace('\u00a0', ' ').replaceAll("[\\p{Cntrl}&&[^\n]]", " ").replaceAll("[ \\t]+", " ").trim();
        if (s.length() < 2) return "";
        return s.length() > 1500 ? s.substring(0, 1500) : s;
    }

    /** Words that mark a screen where something secret is being entered or shown. */
    static boolean sensitiveScreen(String allText) {
        String t = allText.toLowerCase(Locale.ROOT);
        String[] marks = {"enter your password", "passwort eingeben", "enter password", "enter pin", "pin eingeben", "verification code", "bestätigungscode", "einmalcode", "one-time code", "security code", "sicherheitscode",
            "recovery phrase", "seed phrase", "wiederherstellungsphrase", "card number", "kartennummer", "cvv", "cvc", "sign in to", "anmelden bei", "log in to your", "two-factor", "zwei-faktor",
            "enter your pin", "enter the code", "code eingeben", "gib den code ein", "geben sie den code ein", "tan eingeben", "prüfziffer", "prüfnummer", "forgot password", "forgot your password", "passwort vergessen", "kennwort vergessen"};
        for (String m : marks) if (t.contains(m)) return true;
        return false;
    }

    /** Whether a new note should be written now. */
    static boolean due(long now, long lastForApp, int textLength, boolean sameAsLast) {
        return textLength >= MIN_CHARS && !sameAsLast && (lastForApp <= 0 || now - lastForApp >= GAP_MS || now < lastForApp);
    }

    // ---- Update 35: screen pictures (optional, off unless the owner switches them on) ----
    /** At most one picture every three minutes, so the phone stays fast and the inbox small. */
    static final long PICTURE_GAP_MS = 180000;
    static final int PICTURE_SIDE = 896;

    static boolean pictureDue(long now, long last) { return last <= 0 || now - last >= PICTURE_GAP_MS; }
}
