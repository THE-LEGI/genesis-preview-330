package org.genesis.preview;

/** Update 39: which addresses the browser view opens, what counts as a file, and how times are shown. */
public final class ViewerRulesTest {
    static int n;
    static void ok(boolean value, String label) { if (!value) throw new AssertionError(label); n++; System.out.println("PASS " + label); }
    public static void main(String[] x) {
        ok(ViewerRules.allowed("https://example.org") && ViewerRules.allowed("https://example.org/index.php?page=post&s=list&tags=all") && ViewerRules.allowed("https://cdn.example.org:8443/a/b.mp4#t=3"), "ordinary HTTPS pages and files open");
        ok(!ViewerRules.allowed("http://example.org/") && !ViewerRules.allowed("file:///sdcard/a.html") && !ViewerRules.allowed("intent://scan/#Intent;end") && !ViewerRules.allowed("javascript:alert(1)") && !ViewerRules.allowed("content://media/1") && !ViewerRules.allowed(null) && !ViewerRules.allowed(""), "plain http, files, other apps and scripts do not open");
        ok(!ViewerRules.allowed("https://localhost/") && !ViewerRules.allowed("https://192.168.1.1/admin") && !ViewerRules.allowed("https://10.0.0.2:8443/") && !ViewerRules.allowed("https://[::1]/") && !ViewerRules.allowed("https://router.local/") && !ViewerRules.allowed("https://intranet/") && !ViewerRules.allowed("https://db.internal/x"), "addresses inside the phone or the home network do not open");
        ok(!ViewerRules.allowed("https://user:secret@example.org/") && !ViewerRules.allowed("https://example.org@evil.example/"), "addresses that carry a user name or password do not open");
        ok("video".equals(ViewerRules.kind("https://e.org/a/Clip.MP4?x=1")) && "audio".equals(ViewerRules.kind("https://e.org/song.flac#t")) && "image".equals(ViewerRules.kind("https://e.org/p.webp")) && "".equals(ViewerRules.kind("https://e.org/watch?v=1")) && "".equals(ViewerRules.kind(null)), "the file kind comes from the name, not from parameters");
        ok("0:00".equals(ViewerRules.clock(0)) && "0:01".equals(ViewerRules.clock(1999)) && "3:20".equals(ViewerRules.clock(200000)) && "33:14".equals(ViewerRules.clock(1994000)) && "1:02:03".equals(ViewerRules.clock(3723000)) && "0:00".equals(ViewerRules.clock(-5)), "times read like a player shows them");
        System.out.println(n + " viewer rule checks passed");
    }
}
