package org.genesis.preview;

/** Update 68: the small decisions of the music player, kept apart from the screen and the service so they can be tested on a computer. */
final class MusicRules {
    private MusicRules() {}
    static final int REPEAT_OFF = 0, REPEAT_ALL = 1, REPEAT_ONE = 2;
    static final int[] SLEEP_MINUTES = {0, 10, 15, 30, 45, 60, 90};

    /** The order the songs are played in: as listed, or mixed with the chosen song first. Every song comes exactly once. */
    static int[] order(int count, boolean shuffle, int first, long seed) {
        int[] out = new int[Math.max(0, count)];
        for (int i = 0; i < out.length; i++) out[i] = i;
        if (!shuffle || out.length < 2) return out;
        java.util.Random random = new java.util.Random(seed);
        for (int i = out.length - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = out[i]; out[i] = out[j]; out[j] = t; }
        if (first >= 0 && first < out.length) for (int i = 0; i < out.length; i++) if (out[i] == first) { out[i] = out[0]; out[0] = first; break; }
        return out;
    }
    /** Update 69: puts one more entry into the playing order at this place. */
    static int[] insert(int[] order, int place, int value) {
        int at = Math.max(0, Math.min(order.length, place)); int[] out = new int[order.length + 1];
        System.arraycopy(order, 0, out, 0, at); out[at] = value; System.arraycopy(order, at, out, at + 1, order.length - at); return out;
    }
    /** Takes the entry at this place out of the playing order. */
    static int[] remove(int[] order, int place) {
        if (place < 0 || place >= order.length) return order; int[] out = new int[order.length - 1];
        System.arraycopy(order, 0, out, 0, place); System.arraycopy(order, place + 1, out, place, order.length - place - 1); return out;
    }
    /**
     * Shuffle is switched while music plays. Everything up to "keep" stays as it is: what was played, the running song and the songs the owner put next.
     * On: the rest is mixed. Off: the rest follows in list order, starting after the running song and going round.
     */
    static int[] reshuffle(int[] order, int keep, int running, boolean on, long seed) {
        int from = Math.max(0, Math.min(order.length, keep + 1)); int[] out = order.clone(); int n = out.length - from; if (n < 2) return out;
        if (on) { java.util.Random random = new java.util.Random(seed); for (int i = n - 1; i > 0; i--) { int j = random.nextInt(i + 1); int t = out[from + i]; out[from + i] = out[from + j]; out[from + j] = t; } return out; }
        int[] rest = java.util.Arrays.copyOfRange(out, from, out.length); java.util.Arrays.sort(rest); int start = 0; while (start < n && rest[start] < running) start++;
        for (int i = 0; i < n; i++) out[from + i] = rest[(start + i) % n]; return out;
    }
    /** How many songs the owner put next are still waiting after the player moved to this place. */
    static int waiting(int pos, int nextCount, int newPos) { return newPos == pos ? nextCount : newPos < pos ? 0 : Math.max(0, pos + nextCount - newPos); }
    /** What plays when a song has ended by itself; -1 means the list is over and the music stops. */
    static int after(int at, int count, int repeat) {
        if (count <= 0) return -1;
        if (repeat == REPEAT_ONE) return at;
        if (at + 1 < count) return at + 1;
        return repeat == REPEAT_ALL ? 0 : -1;
    }
    /** Update 78: where to go on when a song cannot be played: the next one, also with "repeat one". At the end of the list it goes round only when the owner wants the list repeated; -1 means the music stops. */
    static int pass(int at, int count, int repeat) { return repeat == REPEAT_OFF ? after(at, count, REPEAT_OFF) : step(at, 1, count); }
    /** One message for the songs that were skipped before this one played. */
    static String skipped(java.util.List<String> titles) {
        if (titles.size() == 1) return Lang.t("“" + brief(titles.get(0)) + "” could not be played, so I skipped it.", "„" + brief(titles.get(0)) + "“ ließ sich nicht abspielen, ich habe es übersprungen.");
        return Lang.t(titles.size() + " songs could not be played, so I skipped them.", titles.size() + " Titel ließen sich nicht abspielen, ich habe sie übersprungen.");
    }
    /** Why the music stopped: the last song could not be played, or several in a row. */
    static String silent(java.util.List<String> titles) {
        if (titles.size() == 1) return Lang.t("“" + brief(titles.get(0)) + "” could not be played.", "„" + brief(titles.get(0)) + "“ ließ sich nicht abspielen.");
        return Lang.t(titles.size() + " songs in a row could not be played. Is the memory card with your music in the phone?", titles.size() + " Titel hintereinander ließen sich nicht abspielen. Steckt die Speicherkarte mit deiner Musik im Handy?");
    }
    private static String brief(String title) { String t = shown(title, "?"); return t.length() <= 40 ? t : t.substring(0, Character.isHighSurrogate(t.charAt(38)) ? 38 : 39).trim() + "…"; }
    /** The next or previous song when the owner taps the key; it goes round at both ends. */
    static int step(int at, int by, int count) { if (count <= 0) return -1; return ((at + by) % count + count) % count; }
    /** "Previous" starts the running song again when it has played for more than three seconds, as music players do. */
    static boolean restarts(int positionMillis) { return positionMillis > 3000; }
    static int nextRepeat(int repeat) { return repeat == REPEAT_OFF ? REPEAT_ALL : repeat == REPEAT_ALL ? REPEAT_ONE : REPEAT_OFF; }
    private static final java.util.regex.Pattern MARKS = java.util.regex.Pattern.compile("\\p{M}+"), GAPS = java.util.regex.Pattern.compile("\\s+");
    /** Update 78: a name the way people look for it, in small letters and without marks: "bjork" finds Björk, and Ärzte stands with A in a list and not behind Z. */
    static String plain(String name) {
        if (name == null) return ""; boolean simple = true; for (int i = 0; simple && i < name.length(); i++) simple = name.charAt(i) < 128;
        String s = simple ? name : MARKS.matcher(java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFD)).replaceAll(""); s = s.toLowerCase(java.util.Locale.ROOT);
        return simple ? s : s.replace("ß", "ss").replace("ø", "o").replace("æ", "ae").replace("œ", "oe").replace("ł", "l");
    }
    /** What the search looks through. It is put together once for each song, so typing stays quick with thousands of them. */
    static String words(String title, String artist, String album) { return plain((title == null ? "" : title) + " " + (artist == null ? "" : artist) + " " + (album == null ? "" : album)); }
    /** The typed words. */
    static String[] asked(String query) { String q = plain(query).trim(); return q.isEmpty() ? new String[0] : GAPS.split(q); }
    /** Every typed word must occur. An empty search finds everything. */
    static boolean finds(String[] asked, String words) { for (String word : asked) if (words == null || !words.contains(word)) return false; return true; }
    /** Does a song fit the search? Every typed word must stand in the title, the artist or the album. */
    static boolean matches(String query, String title, String artist, String album) { return finds(asked(query), words(title, artist, album)); }
    /** Where the sleep timer stands when this page did not set it itself: the smallest choice that covers the time left; the first one means off. */
    static int sleepPlace(long leftMillis) { if (leftMillis <= 0) return 0; int i = 1; while (i < SLEEP_MINUTES.length - 1 && leftMillis > SLEEP_MINUTES[i] * 60_000L) i++; return i; }
    /**
     * The colour a picture is remembered by. The pixels are sorted into twelve colour groups; the strongest group and its two neighbours give the colour.
     * A simple average turns a colourful cover into mud, and a single pixel is only luck. A picture without colours gives its grey.
     */
    static int tone(int[] pixels) {
        double[][] sum = new double[13][4]; double colour = 0;
        for (int p : pixels) {
            int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255, hi = Math.max(r, Math.max(g, b)), lo = Math.min(r, Math.min(g, b)); double c = hi - lo, much = c / 255;
            double hue = c == 0 ? 0 : hi == r ? (g - b) / c + 6 : hi == g ? (b - r) / c + 2 : (r - g) / c + 4; add(sum[(int) Math.floor(hue * 2) % 12], r, g, b, much); add(sum[12], r, g, b, 1); colour += much;
        }
        if (sum[12][3] == 0) return 0xFF000000; double[] best = sum[12];
        if (colour > 0.04 * sum[12][3]) { double most = -1; for (int i = 0; i < 12; i++) { double[] a = sum[(i + 11) % 12], m = sum[i], z = sum[(i + 1) % 12]; double n = a[3] / 2 + m[3] + z[3] / 2; if (n > most) { most = n; best = new double[]{a[0] + m[0] + z[0], a[1] + m[1] + z[1], a[2] + m[2] + z[2], a[3] + m[3] + z[3]}; } } }
        return 0xFF000000 | (int) Math.round(best[0] / best[3]) << 16 | (int) Math.round(best[1] / best[3]) << 8 | (int) Math.round(best[2] / best[3]);
    }
    private static void add(double[] to, int r, int g, int b, double much) { to[0] += r * much; to[1] += g * much; to[2] += b * much; to[3] += much; }
    /** 3:07 or 1:02:45. */
    static String clock(long millis) {
        long t = Math.max(0, millis / 1000), h = t / 3600, m = (t % 3600) / 60, s = t % 60;
        return h > 0 ? h + ":" + (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s : m + ":" + (s < 10 ? "0" : "") + s;
    }
    /** A name to show when the file carries none. */
    static String shown(String name, String fallback) { return name == null || name.trim().isEmpty() || "<unknown>".equalsIgnoreCase(name.trim()) ? fallback : name.trim(); }
}
