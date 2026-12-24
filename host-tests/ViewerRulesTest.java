package org.genesis.preview;

/** Update 39: which addresses the browser view opens, what counts as a file, and how times are shown. */
public final class ViewerRulesTest {
    static int n;
    static void ok(boolean value, String label) { if (!value) throw new AssertionError(label); n++; System.out.println("PASS " + label); }
    public static void main(String[] x) {
        ok(ViewerRules.fits(-1, 5) && ViewerRules.fits(100, -1) && ViewerRules.fits(1000, 1000 + 32L * 1024 * 1024) && !ViewerRules.fits(1000, 1000) && !ViewerRules.fits(3L << 30, 1L << 30), "a file fits when its size or the free room is unknown, or when the room is enough with a reserve");
        ok(ViewerRules.fresh(1000, 1000) && ViewerRules.fresh(1000, 9000) && !ViewerRules.fresh(1000, 9001) && !ViewerRules.fresh(0, 500) && !ViewerRules.fresh(5000, 1000), "a download counts as asked for only shortly after a touch");
        ok(ViewerRules.allowed("https://example.org") && ViewerRules.allowed("https://example.org/index.php?page=post&s=list&tags=all") && ViewerRules.allowed("https://cdn.example.org:8443/a/b.mp4#t=3"), "ordinary HTTPS pages and files open");
        ok(!ViewerRules.allowed("http://example.org/") && !ViewerRules.allowed("file:///sdcard/a.html") && !ViewerRules.allowed("intent://scan/#Intent;end") && !ViewerRules.allowed("javascript:alert(1)") && !ViewerRules.allowed("content://media/1") && !ViewerRules.allowed(null) && !ViewerRules.allowed(""), "plain http, files, other apps and scripts do not open");
        ok(!ViewerRules.allowed("https://localhost/") && !ViewerRules.allowed("https://192.168.1.1/admin") && !ViewerRules.allowed("https://10.0.0.2:8443/") && !ViewerRules.allowed("https://[::1]/") && !ViewerRules.allowed("https://router.local/") && !ViewerRules.allowed("https://intranet/") && !ViewerRules.allowed("https://db.internal/x"), "addresses inside the phone or the home network do not open");
        ok(!ViewerRules.allowed("https://user:secret@example.org/") && !ViewerRules.allowed("https://example.org@evil.example/"), "addresses that carry a user name or password do not open");
        ok("video".equals(ViewerRules.kind("https://e.org/a/Clip.MP4?x=1")) && "audio".equals(ViewerRules.kind("https://e.org/song.flac#t")) && "image".equals(ViewerRules.kind("https://e.org/p.webp")) && "".equals(ViewerRules.kind("https://e.org/watch?v=1")) && "".equals(ViewerRules.kind(null)), "the file kind comes from the name, not from parameters");
        ok("0:00".equals(ViewerRules.clock(0)) && "0:01".equals(ViewerRules.clock(1999)) && "3:20".equals(ViewerRules.clock(200000)) && "33:14".equals(ViewerRules.clock(1994000)) && "1:02:03".equals(ViewerRules.clock(3723000)) && "0:00".equals(ViewerRules.clock(-5)), "times read like a player shows them");
        ok("holiday film.mp4".equals(ViewerRules.fileName("attachment; filename=\"holiday film.mp4\"", "https://e.org/get_file/3/abc/?download=1")) && "Über uns.png".equals(ViewerRules.fileName("attachment; filename*=UTF-8''%C3%9Cber%20uns.png", "https://e.org/x")), "the server's own file name is used when it gives one");
        ok("clip.mp4".equals(ViewerRules.fileName(null, "https://e.org/v/clip.mp4?token=1#t")) && "abc".equals(ViewerRules.fileName(null, "https://e.org/get_file/3/abc/?download=1")) && "passwd".equals(ViewerRules.fileName("attachment; filename=\"../../etc/passwd\"", "https://e.org/x")) && ViewerRules.fileName(null, "https://e.org/").startsWith("e.org"), "otherwise the name comes from the address, and never leaves its folder");
        ok("image/jpeg".equals(ViewerRules.mime("image", "a.JPG")) && "audio/mpeg".equals(ViewerRules.mime("audio", "s.mp3")) && "video/mp4".equals(ViewerRules.mime("video", "v.mp4")) && "video/x-matroska".equals(ViewerRules.mime("video", "v.mkv")) && "video/*".equals(ViewerRules.mime("video", "noending")), "a file without a declared type gets one from its name");
        ok("jpg".equals(ViewerRules.extension("image/jpeg")) && "mp3".equals(ViewerRules.extension("audio/mpeg")) && "mp4".equals(ViewerRules.extension("video/mp4")) && "webm".equals(ViewerRules.extension("video/webm")) && "bin".equals(ViewerRules.extension("")), "a file without an ending gets the usual one for its type");
        System.out.println(n + " viewer rule checks passed");
    }
}
