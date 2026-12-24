package org.genesis.preview;

/** Update 67: the gallery's small decisions. */
public final class GalleryRulesTest {
    static int n;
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
        System.out.println("PASS gallery rules " + n + " checks");
    }
}
