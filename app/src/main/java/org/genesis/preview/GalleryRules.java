package org.genesis.preview;

/** Update 67: the small decisions of the gallery, kept apart from the screen so they can be tested on a computer. */
final class GalleryRules {
    private GalleryRules() {}
    static final int ALL = 0, PICTURES = 1, VIDEOS = 2, ALBUMS = 3;

    /** Does this tab show the item? */
    static boolean shows(int tab, boolean video) { return tab == ALL || tab == ALBUMS || (tab == VIDEOS) == video; }
    /** How many pictures stand side by side: about 120 points each, at least three, at most eight. */
    static int columns(int widthDp) { return Math.max(3, Math.min(8, widthDp / 120)); }
    /** A file size the way people read it. */
    static String size(long bytes) {
        if (bytes < 1024) return Math.max(0, bytes) + " B";
        if (bytes < 1024 * 1024) return Math.round(bytes / 1024.0) + " KB";
        if (bytes < 1024L * 1024 * 1024) return Math.round(bytes / 1024.0 / 1024.0 * 10) / 10.0 + " MB";
        return Math.round(bytes / 1024.0 / 1024.0 / 1024.0 * 100) / 100.0 + " GB";
    }
    /** How much a picture must be shrunk while reading so its longer side is near the wanted size (a power of two). */
    static int sample(int width, int height, int want) { int s = 1; while (Math.max(width, height) / (s * 2) >= want) s *= 2; return s; }
    /** Where a zoomed picture may lie: it never leaves a gap when it is larger than the window and stays in the middle when it is smaller. */
    static float hold(float offset, float drawn, float window) { float free = Math.max(0f, (drawn - window) / 2f); return Math.max(-free, Math.min(free, offset)); }
    /** Update 78: how many can be shared or deleted in one go. Android hands such a list from app to app and refuses very long ones. */
    static final int MANY = 500;
    private static final String[] MONTHS = {"january januar", "february februar", "march märz maerz", "april", "may mai", "june juni", "july juli", "august", "september", "october oktober", "november", "december dezember"};
    /** What the search looks through: the name, the album, the day in numbers, the month in both languages, the year, and what it is. Month from 1 to 12. */
    static String words(String name, String album, boolean video, int year, int month, int day) {
        String m = (month < 10 ? "0" : "") + month, d = (day < 10 ? "0" : "") + day;
        return ((name == null ? "" : name) + " " + (album == null ? "" : album) + " " + day + "." + month + "." + year + " " + d + "." + m + "." + year + " " + year + "-" + m + "-" + d + " " + MONTHS[Math.max(0, Math.min(11, month - 1))] + (video ? " video film" : " picture photo bild foto")).toLowerCase(java.util.Locale.ROOT);
    }
    /** The typed words, taken apart once for the whole list. */
    static String[] asked(String query) { return query == null || query.trim().isEmpty() ? new String[0] : query.trim().toLowerCase(java.util.Locale.ROOT).split("\\s+"); }
    /** Every typed word must occur. An empty search finds everything. */
    static boolean finds(String[] asked, String words) { for (String word : asked) if (words == null || !words.contains(word)) return false; return true; }
    /** Where a swipe ends: 1 = the next picture, -1 = the one before, 0 = it slides back. {@code pushed} is how far the picture was moved (left is below 0), {@code speed} how fast it was let go, {@code enough} the speed of a real swipe. */
    static int turn(float pushed, float width, float speed, float enough) {
        if (Math.abs(speed) >= enough && (pushed == 0f || Math.signum(speed) == Math.signum(pushed))) return speed < 0 ? 1 : -1;
        if (Math.abs(speed) >= enough) return 0;      // pushed one way and thrown back
        return pushed < -width * 0.3f ? 1 : pushed > width * 0.3f ? -1 : 0;
    }

    /** The next or previous position, staying inside the list. */
    static int step(int at, int by, int count) { return Math.max(0, Math.min(count - 1, at + by)); }

    /**
     * Update 78: reads small pictures on threads of its own. What came onto the screen last is read first, each screenful in reading order,
     * and a picture whose place shows something else by now is left out. Before, the pictures in view waited for every one that had been scrolled past.
     */
    static final class Reader {
        interface Wish { boolean still(); }
        private final java.util.concurrent.ThreadPoolExecutor threads; private long number;
        Reader(int count) { threads = new java.util.concurrent.ThreadPoolExecutor(count, count, 0L, java.util.concurrent.TimeUnit.MILLISECONDS, new java.util.concurrent.PriorityBlockingQueue<>()); }
        /** @param round the same number for everything that is asked for in one go, a higher one for what comes later. User-interface thread. */
        void ask(long round, Wish wish, Runnable work) { try { threads.execute(new Turn(round, number++, wish, work)); } catch (java.util.concurrent.RejectedExecutionException ignored) {} }
        void close() { threads.shutdownNow(); }

        private static final class Turn implements Runnable, Comparable<Turn> {
            final long round, number; final Wish wish; final Runnable work;
            Turn(long round, long number, Wish wish, Runnable work) { this.round = round; this.number = number; this.wish = wish; this.work = work; }
            @Override public int compareTo(Turn o) { return round == o.round ? Long.compare(number, o.number) : Long.compare(o.round, round); }
            @Override public void run() { if (wish.still()) work.run(); }
        }
    }
}
