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
    /** The next or previous position, staying inside the list. */
    static int step(int at, int by, int count) { return Math.max(0, Math.min(count - 1, at + by)); }
}
