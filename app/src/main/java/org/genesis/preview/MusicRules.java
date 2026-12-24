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
    /** The next or previous song when the owner taps the key; it goes round at both ends. */
    static int step(int at, int by, int count) { if (count <= 0) return -1; return ((at + by) % count + count) % count; }
    /** "Previous" starts the running song again when it has played for more than three seconds, as music players do. */
    static boolean restarts(int positionMillis) { return positionMillis > 3000; }
    static int nextRepeat(int repeat) { return repeat == REPEAT_OFF ? REPEAT_ALL : repeat == REPEAT_ALL ? REPEAT_ONE : REPEAT_OFF; }
    /** Does a song fit the search? Every typed word must stand in the title, the artist or the album. */
    static boolean matches(String query, String title, String artist, String album) {
        if (query == null || query.trim().isEmpty()) return true;
        String all = ((title == null ? "" : title) + " " + (artist == null ? "" : artist) + " " + (album == null ? "" : album)).toLowerCase(java.util.Locale.ROOT);
        for (String word : query.trim().toLowerCase(java.util.Locale.ROOT).split("\\s+")) if (!all.contains(word)) return false;
        return true;
    }
    /** 3:07 or 1:02:45. */
    static String clock(long millis) {
        long t = Math.max(0, millis / 1000), h = t / 3600, m = (t % 3600) / 60, s = t % 60;
        return h > 0 ? h + ":" + (m < 10 ? "0" : "") + m + ":" + (s < 10 ? "0" : "") + s : m + ":" + (s < 10 ? "0" : "") + s;
    }
    /** A name to show when the file carries none. */
    static String shown(String name, String fallback) { return name == null || name.trim().isEmpty() || "<unknown>".equalsIgnoreCase(name.trim()) ? fallback : name.trim(); }
}
