package org.genesis.preview;

/** The language of the app: English, and German when the owner has chosen it (update 78). Pure Java so host tests can check it. */
final class Lang {
    private Lang() {}
    static final String GERMAN = "de", ENGLISH = "en";
    private static volatile boolean german;

    /** The choice in the settings. The language of the phone does not count. Older versions could store "system" for "like the phone"; that is English now, too. */
    static void set(String setting) { german = GERMAN.equals(setting); }
    static void set(String setting, String device) { set(setting); }                     // until the parts of update 78 are together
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
    static String code() { return german ? GERMAN : ENGLISH; }
}
