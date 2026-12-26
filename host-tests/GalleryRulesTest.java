package org.genesis.preview;

/** Update 67: the gallery's small decisions. */
public final class GalleryRulesTest {
    static int n;
    private static boolean finds(String query, String words) { return GalleryRules.finds(GalleryRules.asked(query), words); }
    static void ok(boolean c, String name) { if (!c) throw new AssertionError(name); n++; }
    public static void main(String[] args) {
        ok(GalleryRules.shows(GalleryRules.ALL, true) && GalleryRules.shows(GalleryRules.ALL, false), "All shows pictures and videos");
        ok(GalleryRules.shows(GalleryRules.PICTURES, false) && !GalleryRules.shows(GalleryRules.PICTURES, true), "Pictures shows no videos");
        ok(GalleryRules.shows(GalleryRules.VIDEOS, true) && !GalleryRules.shows(GalleryRules.VIDEOS, false), "Videos shows no pictures");
        ok(GalleryRules.columns(360) == 3 && GalleryRules.columns(411) == 3 && GalleryRules.columns(600) == 5 && GalleryRules.columns(2000) == 8 && GalleryRules.columns(100) == 3, "three columns on a phone, more on a wide screen");
        ok(GalleryRules.size(512).equals("512 B") && GalleryRules.size(2048).equals("2 KB") && GalleryRules.size(5L * 1024 * 1024).equals("5.0 MB") && GalleryRules.size(3L * 1024 * 1024 * 1024).equals("3.0 GB"), "sizes read well");
        ok(GalleryRules.sample(4000, 3000, 2048) == 1 && GalleryRules.sample(8000, 6000, 2048) == 2 && GalleryRules.sample(12000, 9000, 2048) == 4 && GalleryRules.sample(800, 600, 2048) == 1, "big pictures are read smaller");
        ok(GalleryRules.hold(500f, 1000f, 400f) == 300f && GalleryRules.hold(-500f, 1000f, 400f) == -300f && GalleryRules.hold(80f, 300f, 400f) == 0f && GalleryRules.hold(100f, 1000f, 400f) == 100f, "a zoomed picture leaves no gap");
        ok(GalleryRules.step(0, -1, 10) == 0 && GalleryRules.step(9, 1, 10) == 9 && GalleryRules.step(4, 1, 10) == 5, "next and previous stay inside the list");
        String snow = GalleryRules.words("IMG_20251225_101500.jpg", "Camera", false, 2025, 12, 25), film = GalleryRules.words("clip.mp4", "Berlin März", true, 2024, 3, 7), odd = GalleryRules.words(null, null, false, 2020, 1, 1);
        ok(finds("", snow) && finds(null, snow) && finds("   ", film), "an empty search finds everything");
        ok(finds("dezember 2025", snow) && finds("December", snow) && finds("25.12.2025", snow) && finds("2025-12-25", snow) && finds("camera foto", snow), "the day, the month in both languages, the album and the kind are found: " + snow);
        ok(finds("berlin video", film) && finds("7.3.2024", film) && finds("07.03.2024", film) && finds("März", film) && finds("maerz", film), "a video of an album, days with and without zeros");
        ok(!finds("november", snow) && !finds("camera video", snow) && !finds("x", null) && finds("januar", odd), "every word must fit; a missing name is no fault");
        ok(GalleryRules.turn(-400, 1000, 0, 900) == 1 && GalleryRules.turn(400, 1000, 0, 900) == -1 && GalleryRules.turn(-200, 1000, 0, 900) == 0, "a picture pushed by a third goes on, otherwise it slides back");
        ok(GalleryRules.turn(-60, 1000, -1500, 900) == 1 && GalleryRules.turn(60, 1000, 1500, 900) == -1 && GalleryRules.turn(0, 1000, -1500, 900) == 1, "a quick swipe is enough");
        ok(GalleryRules.turn(-500, 1000, 1500, 900) == 0, "pushed one way and thrown back: it stays");
        order();
        System.out.println("PASS gallery rules " + n + " checks");
    }
    /** Update 78: after a quick scroll the pictures in view are read first, in reading order, and those scrolled past are not read at all. */
    static void order() {
        GalleryRules.Reader reader = new GalleryRules.Reader(1); java.util.List<String> read = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        java.util.concurrent.CountDownLatch busy = new java.util.concurrent.CountDownLatch(1), done = new java.util.concurrent.CountDownLatch(1);
        reader.ask(1, () -> true, () -> { try { busy.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } });      // the only thread is busy while the owner scrolls
        for (int row = 0; row < 40; row++) for (int col = 0; col < 3; col++) { final int r = row, c = col; reader.ask(10 + row, () -> r >= 36, () -> read.add(r + "." + c)); }
        reader.ask(0, () -> true, done::countDown); busy.countDown();
        try { ok(done.await(10, java.util.concurrent.TimeUnit.SECONDS), "the queue is worked off"); } catch (InterruptedException e) { throw new AssertionError(e); }
        ok(read.toString().equals("[39.0, 39.1, 39.2, 38.0, 38.1, 38.2, 37.0, 37.1, 37.2, 36.0, 36.1, 36.2]"), "the newest row comes first, from left to right, nothing that was scrolled past: " + read);
        reader.close(); reader.ask(99, () -> true, () -> read.add("late")); ok(read.size() == 12, "after closing nothing is read and nothing fails");
    }
}
