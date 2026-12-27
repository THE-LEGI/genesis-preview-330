package org.genesis.preview;

import com.sun.net.httpserver.HttpServer;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Update 78: the list of books, the catalogue of Kiwix, and a download that survives broken connections, a stop, a wrong file and a full card. */
public final class BookPacksTest {
    private static int passed;
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); passed++; }

    /** One entry as the library writes it (form taken from the tests of libkiwix). */
    private static String entry(String name, String flavour, String file, long size) {
        return "  <entry>\n    <id>urn:uuid:0c45160e-f917-760a-9159-dfe3c53cdcdd</id>\n    <title>Title &amp; more</title>\n    <updated>2026-01-08T00:00:00Z</updated>\n    <summary>Text</summary>\n    <language>deu</language>\n    <name>" + name + "</name>\n    <flavour>" + flavour + "</flavour>\n"
            + "    <category>wikipedia</category>\n    <tags>wikipedia;_ftindex:yes</tags>\n    <articleCount>284</articleCount>\n    <mediaCount>369</mediaCount>\n    <link type=\"text/html\" href=\"/content/x\" />\n    <author>\n      <name>Wikipedia</name>\n    </author>\n    <publisher>\n      <name>openZIM</name>\n    </publisher>\n"
            + "    <dc:issued>2026-01-08T00:00:00Z</dc:issued>\n    <link rel=\"http://opds-spec.org/acquisition/open-access\" type=\"application/x-zim\" href=\"" + file + "\" length=\"" + size + "\" />\n  </entry>\n";
    }
    private static final String ZIM = "https://download.kiwix.org/zim/";

    private static void catalogue() {
        String feed = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<feed xmlns=\"http://www.w3.org/2005/Atom\" xmlns:dc=\"http://purl.org/dc/terms/\">\n  <totalResults>7</totalResults>\n"
            + entry("wikipedia_de_all", "maxi", "http://download.kiwix.org/zim/wikipedia/wikipedia_de_all_maxi_2026-01.zim.meta4", 50_000_000_000L)
            + entry("wikipedia_de_all", "nopic", ZIM + "wikipedia/wikipedia_de_all_nopic_2025-07.zim.meta4", 20_000_000_000L)
            + entry("wikipedia_de_all", "nopic", ZIM + "wikipedia/wikipedia_de_all_nopic_2026-01.zim.meta4", 21_500_000_000L)
            + entry("wikipedia_de_all", "mini", ZIM + "wikipedia/wikipedia_de_all_mini_2026-02.zim.meta4", 4_000_000_000L)
            + entry("wikipedia_de_all", "nopic", "https://elsewhere.example/zim/wikipedia/wikipedia_de_all_nopic_2027-01.zim.meta4", 5_000_000_000L)
            + entry("wikipedia_de_all", "nopic", ZIM + "../../x/wikipedia_de_all_nopic_2027-01.zim", 5_000_000_000L)
            + entry("wikipedia_de_medicine", "nopic", ZIM + "wikipedia/wikipedia_de_medicine_nopic_2026-01.zim.meta4", -5) + "</feed>";
        List<BookPacks.Entry> all = BookPacks.parse(feed);
        check(all.size() == 4, "only files on download.kiwix.org with a sensible size count: " + all.size());
        check(all.get(0).name.equals("wikipedia_de_all") && all.get(0).flavour.equals("maxi") && all.get(0).title.equals("Title & more") && all.get(0).size == 50_000_000_000L, "name, flavour, title and size, not the names of author and publisher");
        check(all.get(0).url.equals(ZIM + "wikipedia/wikipedia_de_all_maxi_2026-01.zim"), "always HTTPS, and the file itself");
        check(BookPacks.newest(BookPacks.find("wikipedia-de"), all).get(0).file().equals("wikipedia_de_all_nopic_2026-01.zim"), "text without pictures, the newest one");
        check(BookPacks.newest(BookPacks.find("wikipedia-de-short"), all).get(0).month().equals("2026-02"), "the short form");
        check(BookPacks.newest(BookPacks.find("medicine-de"), all).get(0) == null, "what is not there stays empty");
        String code = entry("devdocs_en_python", "", ZIM + "devdocs/devdocs_en_python_2026-08.zim.meta4", 4_000_000L) + entry("devdocs_en_lua~5.4", "", ZIM + "devdocs/devdocs_en_lua~5.4_2026-08.zim.meta4", 400_000L) + entry("devdocs_en_lua~5.10", "", ZIM + "devdocs/devdocs_en_lua~5.10_2026-08.zim.meta4", 500_000L)
            + entry("devdocs_en_c", "", ZIM + "devdocs/devdocs_en_c_2026-08.zim.meta4", 900_000L);
        BookPacks.Pack dev = BookPacks.find("devdocs"); List<BookPacks.Entry> some = BookPacks.newest(dev, BookPacks.parse(code)); int there = 0; for (BookPacks.Entry e : some) if (e != null) there++;
        check(there == 3 && some.get(0).file().equals("devdocs_en_python_2026-08.zim") && some.get(9).file().equals("devdocs_en_lua~5.10_2026-08.zim"), "manuals with and without a version, the highest version");
        check(BookPacks.part(dev, "devdocs_en_lua~5.10_2026-08.zim") == 9 && BookPacks.part(dev, "devdocs_en_css_2026-07.zim") >= 0 && BookPacks.part(dev, "devdocs_en_cooking_2026-07.zim") < 0, "which files belong to a pack");
        BookPacks.Pack wiki = BookPacks.find("wikipedia-de");
        check(BookPacks.part(wiki, "wikipedia_de_all_nopic_2026-01.zim") == 0 && BookPacks.part(wiki, "wikipedia_de_all_maxi_2026-01.zim") == 0 && BookPacks.part(wiki, "wikipedia_de_all_mini_2026-01.zim") < 0 && BookPacks.part(wiki, "wikipedia_de_medicine_nopic_2026-01.zim") < 0, "the short form is another book");
        check(BookPacks.parse("<entry><entry></entry>").isEmpty() && BookPacks.parse("").isEmpty() && BookPacks.parse("<entry>" + "<link ".repeat(5000)).isEmpty(), "broken text gives nothing");
        check(BookPacks.catalog("wikipedia", "de").equals("https://library.kiwix.org/catalog/v2/entries?category=wikipedia&lang=deu&count=-1"), "the address of the catalogue");
        check(BookPacks.catalog("devdocs", "en").equals("https://library.kiwix.org/catalog/v2/entries?q=devdocs&lang=eng&count=-1"), "the manuals have no category in the real catalogue");
        // The real library names a part of the official address since autumn 2026; the app asks the official one, and nobody else.
        List<BookPacks.Entry> now = BookPacks.parse(entry("wikipedia_en-simple_all", "nopic", "https://lb.download.kiwix.org/zim/wikipedia/wikipedia_en-simple_all_nopic_2026-09.zim", 1_094_000_000L) + entry("a", "", "https://lb.download.kiwix.org.evil.example/zim/other/a_2026-09.zim", 5_000_000L)
            + entry("b", "", "https://evildownload.kiwix.org/zim/other/b_2026-09.zim", 5_000_000L) + entry("c", "", "https://a.b.c.download.kiwix.org/zim/other/c_2026-09.zim", 5_000_000L));
        check(now.size() == 1 && now.get(0).url.equals(ZIM + "wikipedia/wikipedia_en-simple_all_nopic_2026-09.zim"), "a part of the official address counts, look-alikes do not: " + now.size());
        check(BookPacks.newest(BookPacks.find("wikipedia-simple"), now).get(0) == now.get(0) && BookPacks.part(BookPacks.find("wikipedia-simple"), "wikipedia_en-simple_all_nopic_2026-09.zim") == 0 && BookPacks.part(BookPacks.find("wikipedia-simple"), "wikipedia_en_simple_all_nopic_2026-01.zim") == 0, "the new name of the simple Wikipedia, and the old one");
        for (BookPacks.Pack p : BookPacks.ALL) check(!p.title().isEmpty() && p.more().length() < 190 && p.names.length > 0 && BookPacks.ALL.stream().filter(x -> x.id.equals(p.id)).count() == 1, p.id);
        check(BookPacks.size(812_400_000L).equals("812 MB") && BookPacks.size(23_440_000_000L).matches("23[.,]4 GB") && BookPacks.month("wikipedia_de_all_nopic_2026-01.zim").equals("2026-01"), "sizes and months");
    }

    // ---- a small server that behaves badly on purpose ----

    private static byte[] book; private static int cut, asked, ranges; private static boolean noRanges, wrong, short416; private static String metaText = "";
    private static final class Play implements BookPacks.Guard {
        volatile boolean stop; int rests; Runnable whenResting = () -> {};
        @Override public boolean stopped() { return stop; }
        @Override public void rest(int seconds) { rests++; whenResting.run(); }
    }
    private static String sha(byte[] b) throws Exception { StringBuilder s = new StringBuilder(); for (byte x : MessageDigest.getInstance("SHA-256").digest(b)) s.append(String.format("%02x", x)); return s.toString(); }

    private static void download() throws Exception {
        book = new byte[700_000]; new java.util.Random(7).nextBytes(book); String name = "wikipedia_de_all_nopic_2026-01.zim", url = ZIM + "wikipedia/" + name;
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); int port = server.getAddress().getPort();
        server.createContext("/", x -> {
            String path = x.getRequestURI().getPath(); asked++;
            if (path.endsWith(".meta4")) { byte[] b = metaText.getBytes(StandardCharsets.UTF_8); x.sendResponseHeaders(metaText.isEmpty() ? 404 : 200, metaText.isEmpty() ? -1 : b.length); if (!metaText.isEmpty()) x.getResponseBody().write(b); x.close(); return; }
            if (path.endsWith(".sha256")) { byte[] b; try { b = (sha(book) + "  " + name + "\n").getBytes(StandardCharsets.UTF_8); } catch (Exception e) { throw new IOException(e); } x.sendResponseHeaders(200, b.length); x.getResponseBody().write(b); x.close(); return; }
            if (path.startsWith("/gone/")) { x.sendResponseHeaders(404, -1); x.close(); return; }
            if (path.startsWith("/dead/")) { x.sendResponseHeaders(503, -1); x.close(); return; }
            int from = 0; String range = x.getRequestHeaders().getFirst("Range"); if (range != null) { ranges++; if (!noRanges) from = Integer.parseInt(range.replaceAll("bytes=(\\d+)-", "$1")); }
            byte[] all = book; if (wrong) { all = book.clone(); all[5]++; }
            if (from > 0) x.getResponseHeaders().add("Content-Range", "bytes " + from + "-" + (all.length - 1) + "/" + all.length);
            x.sendResponseHeaders(from > 0 ? 206 : 200, all.length - from);
            int end = cut > 0 ? Math.min(all.length, from + cut) : all.length;
            try { x.getResponseBody().write(all, from, end - from); x.getResponseBody().flush(); } catch (IOException gone) { /* the other side stopped */ }
            if (end < all.length) x.getHttpContext(); x.close();
        });
        server.start();
        // The real addresses, answered by the small server.
        BookPacks.Web web = (address, from) -> { HttpURLConnection h = (HttpURLConnection) new URL("http://127.0.0.1:" + port + new URL(address).getPath()).openConnection(); if (from > 0) h.setRequestProperty("Range", "bytes=" + from + "-"); return h; };
        File folder = Files.createTempDirectory("books").toFile();
        try {
            BookPacks.Entry e = new BookPacks.Entry("wikipedia_de_all", "nopic", "", url, book.length);
            BookPacks.Ticket t = BookPacks.ticket(web, e);
            check(t.sha.equals(sha(book)) && t.size == book.length && t.places.size() == 1, "without a meta file the plain checksum file says enough");
            metaText = "<?xml version=\"1.0\"?><metalink xmlns=\"urn:ietf:params:xml:ns:metalink\"><file name=\"" + name + "\"><size>" + book.length + "</size><hash type=\"md5\">x</hash><hash type=\"sha-256\">" + sha(book) + "</hash>"
                + "<url location=\"de\" priority=\"1\">https://mirror.example/dead/" + name + "</url><url priority=\"2\">http://mirror.example/a/" + name + "</url><url priority=\"3\">https://mirror.example/b/" + name + "</url><url>https://mirror.example/b/other.zim</url></file></metalink>";
            t = BookPacks.ticket(web, e);
            check(t.places.equals(Arrays.asList(url, "https://mirror.example/dead/" + name, "https://mirror.example/b/" + name)), "the mirrors with HTTPS that hold this very file: " + t.places);
            check(BookPacks.Ticket.read(t.line()).line().equals(t.line()) && BookPacks.Ticket.read("1\nhttps://evil.example/x.zim\n5\n" + t.sha + "\nx") == null, "the note beside an unfinished file");

            Play g = new Play(); List<Long> seen = new ArrayList<>();
            File f = BookPacks.load(web, t, folder, g, (done, all, checking) -> seen.add(done));
            check(Arrays.equals(Files.readAllBytes(f.toPath()), book) && f.getName().equals(name) && folder.list().length == 1 && seen.get(seen.size() - 1) == book.length, "a straight download leaves only the book");
            check(f.delete(), "tidy");

            cut = 200_000; ranges = 0; g = new Play(); f = BookPacks.load(web, t, folder, g, null);
            check(Arrays.equals(Files.readAllBytes(f.toPath()), book) && ranges >= 3 && g.rests >= 3, "it goes on after every broken connection, over the mirrors: " + ranges); check(f.delete(), "tidy");

            cut = 100_000; Play stop = new Play(); stop.whenResting = () -> stop.stop = true;
            try { BookPacks.load(web, t, folder, stop, null); check(false, "stopped"); } catch (BookPacks.Stopped s) { check(BookPacks.part(folder, name).length() == 100_000, "what is loaded stays after a stop"); }
            check(BookPacks.unfinished(folder).size() == 1 && BookPacks.unfinished(folder).get(0).sha.equals(t.sha), "and the app knows how to go on");
            cut = 0; boolean[] reading = {false}; f = BookPacks.load(web, BookPacks.unfinished(folder).get(0), folder, new Play(), (d, a, checking) -> reading[0] |= checking);
            check(Arrays.equals(Files.readAllBytes(f.toPath()), book) && folder.list().length == 1, "it goes on from there"); check(f.delete(), "tidy");

            wrong = true; try { BookPacks.load(web, t, folder, new Play(), null); check(false, "wrong"); } catch (IOException x) { check((x.getMessage().contains("checksum") || x.getMessage().contains("Prüfsumme")) && folder.list().length == 0, "a changed file is thrown away"); } wrong = false;

            Files.write(BookPacks.part(folder, name).toPath(), Arrays.copyOf(book, 300_000)); noRanges = true; f = BookPacks.load(web, t, folder, new Play(), null);
            check(Arrays.equals(Files.readAllBytes(f.toPath()), book), "a place that cannot go on begins again"); noRanges = false; check(f.delete(), "tidy");

            BookPacks.Ticket dead = new BookPacks.Ticket(url, book.length, t.sha, Arrays.asList("https://mirror.example/dead/" + name)); Play tired = new Play();
            try { BookPacks.load(web, dead, folder, tired, null); check(false, "dead"); } catch (IOException x) { check(tired.rests == 9, "after ten tries without a byte she says so"); }

            Files.write(BookPacks.part(folder, name).toPath(), Arrays.copyOf(book, 300_000)); BookPacks.Ticket old = new BookPacks.Ticket(url, book.length, t.sha, Arrays.asList("https://mirror.example/gone/" + name, "https://mirror.example/gone/x/" + name));
            try { BookPacks.load(web, old, folder, new Play(), null); check(false, "gone"); } catch (BookPacks.Gone x) { check(folder.list().length == 0, "a file that Kiwix took away: nothing of it stays, so the newest one can come"); }

            BookPacks.Ticket huge = new BookPacks.Ticket(url, 1L << 50, t.sha, t.places);
            try { BookPacks.load(web, huge, folder, new Play(), null); check(false, "huge"); } catch (IOException x) { check(x.getMessage().contains("GB"), "no room: said before anything is loaded"); }
            for (String bad : new String[]{"http://download.kiwix.org/x", "https://download.kiwix.org.evil.example/x", "file:///etc/passwd"}) { try { BookPacks.text(web, bad, 100); check(false, bad); } catch (IOException x) { passed++; } }
            try { BookPacks.HTTPS.open("http://download.kiwix.org/x", 0); check(false, "http"); } catch (IOException x) { check(x.getMessage().contains("location"), "never without HTTPS"); }
            try { BookPacks.text(web, ZIM + name + ".sha256", 20); check(false, "size"); } catch (IOException x) { check(x.getMessage().contains("large"), "an answer that is too large"); }
        } finally { server.stop(0); File[] left = folder.listFiles(); if (left != null) for (File x : left) x.delete(); folder.delete(); }
    }

    public static void main(String[] a) throws Exception { catalogue(); download(); System.out.println("BookPacksTest: " + passed + " checks passed"); System.exit(0); }
}
