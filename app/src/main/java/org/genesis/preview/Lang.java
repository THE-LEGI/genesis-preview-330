package org.genesis.preview;

/** UI language (Update 30): German first, English as an option. Pure Java so host tests can check it. */
final class Lang {
    private Lang() {}
    static final String SYSTEM = "system", GERMAN = "de", ENGLISH = "en";
    private static volatile boolean german = true;

    /** "system" follows the device: English only on English devices, otherwise German. */
    static boolean resolve(String setting, String deviceLanguage) {
        if (GERMAN.equals(setting)) return true;
        if (ENGLISH.equals(setting)) return false;
        return !"en".equalsIgnoreCase(deviceLanguage == null ? "" : deviceLanguage.trim());
    }

    static void set(String setting, String deviceLanguage) { german = resolve(setting, deviceLanguage); }
    static boolean german() { return german; }
    static String t(String english, String deutsch) { return german ? deutsch : english; }
    /** Fixed interface label in the current language (exact English text as key; unknown stays English). */
    static String ui(String english) {
        if (!german || english == null) return english;
        String de = UiGerman.TEXT.get(english);
        return de == null ? english : de;
    }
    static CharSequence[] ui(CharSequence[] items) {
        if (!german || items == null) return items;
        CharSequence[] out = new CharSequence[items.length];
        for (int i = 0; i < items.length; i++) out[i] = items[i] instanceof String ? ui((String) items[i]) : items[i];
        return out;
    }
    /** Speech and reply language code that matches the UI when nothing else decides. */
    static String code() { return german ? "de" : "en"; }
}
