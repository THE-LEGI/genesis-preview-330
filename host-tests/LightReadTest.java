package org.genesis.preview;

import java.util.List;

/** Update 75: reading a page as text only, and finding the result links of a search page, without a browser. */
public final class LightReadTest {
    static int n;
    static void ok(boolean c, String name) { if (!c) throw new AssertionError(name); n++; }
    public static void main(String[] a) {
        StringBuilder body = new StringBuilder(); for (int i = 0; i < 12; i++) body.append("<p>A heat pump moves heat with a compressor &amp; a refrigerant, sentence ").append(i).append(".</p>");
        String page = "<!doctype html><html><head><title> Heat pumps &ndash; how they work </title><style>p{color:red}</style><script>var secret='do not read';</script></head><body>"
            + "<nav><a href='/a'>Menu entry one</a><a href='/b'>Menu entry two</a></nav><header>Site header text</header><!-- hidden comment --><article><h1>Heat pumps</h1>" + body + "<figure><img src='x.jpg'><figcaption>Picture caption</figcaption></figure></article>"
            + "<aside>Related: buy now</aside><form><input type='text' name='q'><button>Search</button></form><footer>Footer &copy; 2026</footer></body></html>";
        String text = LightRead.text(page);
        ok(text.startsWith("Heat pumps\nA heat pump moves heat with a compressor & a refrigerant, sentence 0.") && text.endsWith("sentence 11."), "the article text, in order, with entities decoded: " + text.substring(0, Math.min(60, text.length())));
        ok(!text.contains("secret") && !text.contains("color:red") && !text.contains("Menu entry") && !text.contains("Footer") && !text.contains("buy now") && !text.contains("hidden comment") && !text.contains("Picture caption") && !text.contains("Site header"), "no scripts, styles, menus, forms, comments, captions or footers");
        ok(LightRead.title(page).equals("Heat pumps – how they work"), "the title");
        ok(!LightRead.signIn(page) && LightRead.signIn("<form><input name=p TYPE = \"password\"></form>") && LightRead.signIn("<input type=password>") && !LightRead.signIn(null), "a password field marks a sign-in page");
        String plain = "<html><body><div>Short note</div><div>Second line<br>third line</div><table><tr><td>cell one</td><td>cell two</td></tr></table></body></html>";
        ok(LightRead.text(plain).equals("Short note\nSecond line\nthird line\ncell one\ncell two"), "without an article the whole body, one line per block: " + LightRead.text(plain));
        ok(LightRead.text("<html><body><main>tiny</main><p>" + "Long body text here. ".repeat(60) + "</p></body></html>").startsWith("tiny\nLong body text"), "a tiny main part does not hide the rest");
        ok(LightRead.text(null).isEmpty() && LightRead.text("").isEmpty() && LightRead.text("<script>only code</script>").isEmpty(), "nothing in, nothing out");
        ok(LightRead.text("<body><p>" + "x".repeat(70000) + "</p></body>").length() == 60000, "the text is capped");
        ok(LightRead.entities("a &lt; b &#228; &#x20AC; &unknown; &#0; &auml;&szlig;").equals("a < b ä € &unknown; &#0; äß"), "entities: " + LightRead.entities("a &lt; b &#228; &#x20AC; &unknown; &#0; &auml;&szlig;"));
        ok(LightRead.charset("text/html; charset=ISO-8859-1", null).equals("ISO-8859-1") && LightRead.charset("text/html", "<meta charset=\"windows-1252\">").equals("windows-1252") && LightRead.charset(null, null).equals("UTF-8") && LightRead.charset("text/html; charset=no-such-set-x", "").equals("UTF-8"), "the page's own character set, UTF-8 otherwise");
        ok(LightRead.readable("text/html; charset=utf-8") && LightRead.readable("application/xhtml+xml") && LightRead.readable("text/plain") && LightRead.readable(null) && !LightRead.readable("application/pdf") && !LightRead.readable("image/png") && !LightRead.readable("video/mp4"), "only text pages are read this way");
        // Search results
        String ddg = "<div class=\"result results_links\"><h2 class=\"result__title\"><a rel=\"nofollow\" class=\"result__a\" href=\"//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.org%2Fheat%2Dpumps%3Fa%3D1&amp;rut=abc\">How heat <b>pumps</b> work</a></h2></div>"
            + "<div class=\"result result--ad\"><a class=\"result__a\" href=\"https://duckduckgo.com/y.js?ad_domain=shop.example&amp;u3=https%3A%2F%2Fwww.bing.com%2Faclick\">Buy a heat pump today cheap</a></div>"
            + "<div class=\"result\"><a class=\"result__a\" href=\"//duckduckgo.com/l/?uddg=https%3A%2F%2Fde.wikipedia.org%2Fwiki%2FW%25C3%25A4rmepumpe\">Wärmepumpe – Wikipedia</a></div>"
            + "<div class=\"result\"><a class=\"result__a\" href=\"//duckduckgo.com/l/?uddg=http%3A%2F%2Finsecure.example%2Fpage\">An insecure plain http page</a></div>"
            + "<div class=\"result\"><a class=\"result__a\" href=\"//duckduckgo.com/l/?uddg=https%3A%2F%2Fexample.org%2Fheat%2Dpumps%3Fb%3D2\">The same page listed again</a></div>"
            + "<a href=\"https://duckduckgo.com/settings\">Settings of the search site</a><a href=\"/html/?q=next\">Next page of the results</a>";
        List<String[]> r = LightRead.results(ddg, "https://html.duckduckgo.com/html/?q=heat+pumps");
        ok(r.size() == 2 && r.get(0)[0].equals("https://example.org/heat-pumps?a=1") && r.get(0)[1].equals("How heat pumps work") && r.get(1)[0].equals("https://de.wikipedia.org/wiki/W%C3%A4rmepumpe"), "real results only: no advertising, no http, no doubles, none of the search site's own links: " + r.size());
        String bing = "<ol><li class=\"b_algo\"><h2><a href=\"https://example.com/rivers\" h=\"ID=1\">How rivers shape valleys</a></h2><p>text</p></li><li class=\"b_algo\"><h2> <a href=\"https://example.net/deltas\">River deltas explained simply</a></h2></li></ol><a href=\"https://www.microsoft.com/privacy\">Privacy and cookies page</a><a href=\"https://go.microsoft.com/x\">Another Microsoft link here</a>";
        r = LightRead.results(bing, "https://www.bing.com/search?q=rivers");
        ok(r.size() == 2 && r.get(0)[0].equals("https://example.com/rivers") && r.get(1)[1].equals("River deltas explained simply"), "results inside headings: " + r.size());
        String mojeek = "<ul><li><a class=\"ob\" href=\"https://example.org/a\">example.org › a</a><h2><a class=\"title\" href=\"https://example.org/a\">A long enough title here</a></h2></li></ul>";
        ok(LightRead.results(mojeek, "https://www.mojeek.com/search?q=x").size() == 1, "a result named twice counts once");
        ok(LightRead.results("<a href=\"https://one.example/long\">A plain link with a long enough title</a><a href=\"https://two.example/\">short</a>", "https://search.example/?q=x").size() == 1 && LightRead.results(null, "https://x.example").isEmpty() && LightRead.results("<p>no links</p>", "https://x.example").isEmpty(), "an unknown layout: outgoing links with a real title; nothing otherwise");
        StringBuilder many = new StringBuilder(); for (int i = 0; i < 30; i++) many.append("<h2><a href=\"https://site").append(i).append(".example/p\">Result number ").append(i).append(" title</a></h2>");
        ok(LightRead.results(many.toString(), "https://search.example/?q=x").size() == 10, "ten at most");
        ok(LightRead.results("<a class=\"result__a\" href=\"javascript:alert(1)\">A script link dressed as a result</a><a class=\"result__a\" href=\"https://user:pw@evil.example/x\">An address with sign-in data inside</a>", "https://html.duckduckgo.com/html/?q=x").isEmpty(), "no script links, no addresses with sign-in data");
        System.out.println("PASS LightRead " + n + " checks");
    }
}
