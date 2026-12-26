package org.genesis.preview;

/** The language of the app: English, and German when the owner has chosen it (update 78). Pure Java so host tests can check it. */
final class Lang {
    private Lang() {}
    static final String GERMAN = "de", ENGLISH = "en";
    private static volatile boolean german;

    /** The choice in the settings. The language of the phone does not count. Older versions could store "system" for "like the phone"; that is English now, too. */
    static void set(String setting) { german = GERMAN.equals(setting); }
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
    /** So many bytes, the way Android's own storage page says it: 2.5 GB, 474 MB. */
    static String size(long bytes) {
        double v = bytes / 1000.0; String unit = " KB"; if (v >= 999.5) { v /= 1000; unit = " MB"; } if (v >= 999.5) { v /= 1000; unit = " GB"; }
        if (v >= 9.95 || unit.equals(" KB")) return Math.max(bytes > 0 ? 1 : 0, Math.round(v)) + unit;
        long tenth = Math.round(v * 10); return tenth / 10 + (tenth % 10 == 0 ? "" : t(".", ",") + tenth % 10) + unit;
    }
    /** How much of something is here: 1.1 of 2.5 GB. */
    static String part(long done, long all) {
        long tenth = Math.round(done / 1e8); return (all >= 999_500_000L ? tenth / 10 + t(".", ",") + tenth % 10 : String.valueOf(Math.round(done / 1e6))) + t(" of ", " von ") + size(all);
    }
    /** Speech and reply language code that matches the UI when nothing else decides. */
    static String code() { return german ? GERMAN : ENGLISH; }
}
