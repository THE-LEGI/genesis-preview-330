package org.genesis.preview;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Update 78: the books for offline knowledge: which ones Gen offers, where the newest file of each stands, and how it is loaded.
 * Everything comes from Kiwix, the free library for Wikipedia and other knowledge without internet. Two fixed addresses decide:
 * library.kiwix.org says which files exist, download.kiwix.org says how large a file is and what its SHA-256 is. The file itself
 * may come from any mirror that download.kiwix.org names, because it is only accepted when size and SHA-256 fit.
 * No class of Android is used here, so a test runs every path.
 */
final class BookPacks {
    private BookPacks() {}
    static final String LIBRARY = "https://library.kiwix.org/", FILES = "https://download.kiwix.org/";
    /** Free space that always stays on the card. */
    static final long RESERVE = 512L * 1024 * 1024;
    private static final int CATALOG_MAX = 12 * 1024 * 1024, TICKET_MAX = 8 * 1024 * 1024;

    // ---- the list -------------------------------------------------------------------------------------------------------

    /** One book, or a few small ones that belong together. */
    static final class Pack {
        final String id, language, category; private final String en, de, moreEn, moreDe;
        /** For each file its possible names in the catalogue, the best first. */
        final String[][] names; final String[] flavours;
        Pack(String id, String language, String category, String en, String de, String moreEn, String moreDe, String flavours, String... names) {
            this.id = id; this.language = language; this.category = category; this.en = en; this.de = de; this.moreEn = moreEn; this.moreDe = moreDe; this.flavours = flavours.split("\\|", -1);
            this.names = new String[names.length][]; for (int i = 0; i < names.length; i++) this.names[i] = names[i].split("\\|");
        }
        String title() { return Lang.t(en, de); }
        String more() { return Lang.t(moreEn, moreDe); }
    }
    /** nopic = the whole text without pictures · maxi = with pictures · mini = only the introduction and the fact box of each article. */
    private static final String TEXT = "nopic|maxi|", SHORT = "mini";
    private static Pack wiki(String id, String language, String category, String en, String de, String moreEn, String moreDe, String names) { return new Pack(id, language, category, en, de, moreEn, moreDe, TEXT, names); }
    static final List<Pack> ALL = Collections.unmodifiableList(Arrays.asList(
        wiki("wikipedia-de", "de", "wikipedia", "Wikipedia", "Wikipedia", "Every German article, without pictures. The best book for questions.", "Alle deutschen Artikel, ohne Bilder. Das beste Buch für Fragen.", "wikipedia_de_all"),
        new Pack("wikipedia-de-short", "de", "wikipedia", "Wikipedia, short", "Wikipedia, kurz", "Only the introduction and the facts of each article. Much smaller.", "Nur Einleitung und Fakten jedes Artikels. Viel kleiner.", SHORT, "wikipedia_de_all"),
        wiki("wiktionary-de", "de", "wiktionary", "Dictionary", "Wörterbuch", "Wiktionary: what words mean, their forms and their translations.", "Wiktionary: was Wörter bedeuten, ihre Formen und Übersetzungen.", "wiktionary_de_all"),
        wiki("medicine-de", "de", "wikipedia", "Medicine", "Medizin", "Every article of Wikipedia about illnesses, medicines and the body.", "Alle Artikel der Wikipedia über Krankheiten, Medikamente und den Körper.", "wikipedia_de_medicine"),
        wiki("wikivoyage-de", "de", "wikivoyage", "Travel guide", "Reiseführer", "Wikivoyage: countries, towns, sights, how to get there.", "Wikivoyage: Länder, Orte, Sehenswertes, Anreise.", "wikivoyage_de_all"),
        wiki("ifixit-de", "de", "ifixit", "Repair guides", "Reparaturanleitungen", "iFixit: step by step for phones, computers and other things.", "iFixit: Schritt für Schritt für Handys, Computer und andere Geräte.", "ifixit_de_all"),
        wiki("wikibooks-de", "de", "wikibooks", "Textbooks", "Lehrbücher", "Wikibooks: free textbooks and recipes.", "Wikibooks: freie Lehrbücher und Rezepte.", "wikibooks_de_all"),
        wiki("wikipedia-en", "en", "wikipedia", "Wikipedia", "Wikipedia", "Every English article, without pictures. The largest of all books.", "Alle englischen Artikel, ohne Bilder. Das größte aller Bücher.", "wikipedia_en_all"),
        new Pack("wikipedia-en-short", "en", "wikipedia", "Wikipedia, short", "Wikipedia, kurz", "Only the introduction and the facts of each article.", "Nur Einleitung und Fakten jedes Artikels.", SHORT, "wikipedia_en_all"),
        wiki("wikipedia-simple", "en", "wikipedia", "Simple Wikipedia", "Einfache Wikipedia", "Short articles in easy English. A small book to begin with.", "Kurze Artikel in einfachem Englisch. Ein kleines Buch für den Anfang.", "wikipedia_en-simple_all|wikipedia_en_simple_all|wikipedia_simple_all"),
        wiki("wiktionary-en", "en", "wiktionary", "Dictionary", "Wörterbuch", "Wiktionary: words of nearly every language, explained in English.", "Wiktionary: Wörter fast aller Sprachen, auf Englisch erklärt.", "wiktionary_en_all"),
        wiki("medicine-en", "en", "wikipedia", "Medicine", "Medizin", "Every article of Wikipedia about illnesses, medicines and the body.", "Alle Artikel der Wikipedia über Krankheiten, Medikamente und den Körper.", "wikipedia_en_medicine|mdwiki_en_all"),
        wiki("wikivoyage-en", "en", "wikivoyage", "Travel guide", "Reiseführer", "Wikivoyage: countries, towns, sights, how to get there.", "Wikivoyage: Länder, Orte, Sehenswertes, Anreise.", "wikivoyage_en_all"),
        wiki("ifixit-en", "en", "ifixit", "Repair guides", "Reparaturanleitungen", "iFixit: step by step for phones, computers and other things.", "iFixit: Schritt für Schritt für Handys, Computer und andere Geräte.", "ifixit_en_all"),
        wiki("wikibooks-en", "en", "wikibooks", "Textbooks", "Lehrbücher", "Wikibooks: free textbooks and recipes.", "Wikibooks: freie Lehrbücher und Rezepte.", "wikibooks_en_all"),
        new Pack("devdocs", "en", "devdocs", "Programming", "Programmieren", "The official manuals: Python, JavaScript, TypeScript, C, C++, Java, Go, Rust, PHP, Lua, SQL, HTML, CSS and more. Many small books in English.",
            "Die offiziellen Handbücher: Python, JavaScript, TypeScript, C, C++, Java, Go, Rust, PHP, Lua, SQL, HTML, CSS und mehr. Viele kleine Bücher auf Englisch.", "|nopic|maxi",
            "devdocs_en_python", "devdocs_en_javascript", "devdocs_en_typescript", "devdocs_en_c", "devdocs_en_cpp", "devdocs_en_openjdk", "devdocs_en_go", "devdocs_en_rust", "devdocs_en_php", "devdocs_en_lua", "devdocs_en_sqlite", "devdocs_en_postgresql",
            "devdocs_en_html", "devdocs_en_css", "devdocs_en_dom", "devdocs_en_node", "devdocs_en_react", "devdocs_en_kotlin", "devdocs_en_bash", "devdocs_en_git")));
    static Pack find(String id) { for (Pack p : ALL) if (p.id.equals(id)) return p; return null; }

    /** Whether a file on the card belongs to this book: "wikipedia_de_all_nopic_2026-01.zim". Returns which one of its names, or -1. */
    static int part(Pack p, String file) {
        Matcher m = Pattern.compile("([^~]+?)(?:~[^_]*)?_(\\d{4}-\\d\\d)[a-z]?\\.zim").matcher(file); if (!m.matches()) return -1;
        for (int i = 0; i < p.names.length; i++) for (String name : p.names[i]) for (String flavour : p.flavours) if (m.group(1).equals(flavour.isEmpty() ? name : name + "_" + flavour)) return i;
        return -1;
    }
    /** "2026-01" out of a file name, or "". */
    static String month(String file) { Matcher m = Pattern.compile("_(\\d{4}-\\d\\d)[a-z]?\\.zim").matcher(file == null ? "" : file); return m.find() ? m.group(1) : ""; }

    // ---- the catalogue --------------------------------------------------------------------------------------------------

    /** A file of the catalogue. */
    static final class Entry {
        final String name, flavour, title, url; final long size;
        Entry(String name, String flavour, String title, String url, long size) { this.name = name; this.flavour = flavour; this.title = title; this.url = url; this.size = size; }
        String file() { return url.substring(url.lastIndexOf('/') + 1); }
        String month() { return BookPacks.month(file()); }
    }
    /** The address that lists every book of one kind in one language. The manuals stand in no category there, they are found by their name. */
    static String catalog(String category, String language) { return LIBRARY + "catalog/v2/entries?" + ("devdocs".equals(category) ? "q" : "category") + "=" + category + "&lang=" + ("de".equals(language) ? "deu" : "eng") + "&count=-1"; }
    private static final Pattern FILE = Pattern.compile("https?://(?:[a-z0-9-]{1,40}\\.){0,2}download\\.kiwix\\.org/(zim/[A-Za-z0-9_-]+/[A-Za-z0-9._~+-]+\\.zim)(?:\\.meta4)?"), LINK = Pattern.compile("<link\\b[^<>]{0,2000}>"), ATTRIBUTE = Pattern.compile("([a-z]+)\\s*=\\s*\"([^\"]*)\"");

    /**
     * The books of a catalogue page. It is text from the internet: only entries with a file on download.kiwix.org and a sensible size count.
     * Since autumn 2026 the catalogue names a part of that address (lb.download.kiwix.org). The app always asks the official one, which passes it on.
     */
    static List<Entry> parse(String feed) {
        List<Entry> out = new ArrayList<>(); int at = 0;
        while (out.size() < 5000) {
            int from = feed.indexOf("<entry", at), to = from < 0 ? -1 : feed.indexOf("</entry>", from); if (to < 0) break; at = to + 8;
            String e = feed.substring(from, to), url = null; long size = 0;
            Matcher link = LINK.matcher(e);
            while (link.find()) {
                String type = "", href = ""; long length = 0; Matcher a = ATTRIBUTE.matcher(link.group());
                while (a.find()) switch (a.group(1)) { case "type": type = a.group(2); break; case "href": href = a.group(2); break; case "length": try { length = Long.parseLong(a.group(2).trim()); } catch (NumberFormatException none) { length = 0; } break; default: }
                Matcher f = FILE.matcher(plain(href)); if (type.startsWith("application/x-zim") && f.matches()) { url = FILES + f.group(1); size = length; }
            }
            // The names of the author and the publisher have the same tag as the name of the book.
            String own = e.replaceAll("(?s)<(author|publisher)>.*?</\\1>", "");
            if (url != null && size > 1024 && size < 1L << 40) out.add(new Entry(tag(own, "name"), tag(own, "flavour"), tag(own, "title"), url, size));
        }
        return out;
    }
    private static String tag(String e, String name) { int a = e.indexOf("<" + name + ">"), b = a < 0 ? -1 : e.indexOf("</" + name + ">", a); return b < 0 ? "" : plain(e.substring(a + name.length() + 2, b)).trim(); }
    private static String plain(String s) { return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'").replace("&apos;", "'").replace("&amp;", "&"); }

    /** The newest file for each part of a pack; null where the catalogue has none. */
    static List<Entry> newest(Pack p, List<Entry> all) {
        List<Entry> out = new ArrayList<>();
        for (String[] names : p.names) {
            Entry best = null;
            search: for (String flavour : p.flavours) for (String name : names) {
                for (Entry e : all) {
                    // Most books carry name and flavour apart; some carry both in the name, and manuals carry a version ("python~3.14").
                    boolean fits = e.name.equals(name) && e.flavour.equals(flavour) || !flavour.isEmpty() && e.name.equals(name + "_" + flavour) || flavour.isEmpty() && "devdocs".equals(p.category) && e.name.startsWith(name + "~");
                    if (fits && (best == null || e.month().compareTo(best.month()) > 0 || e.month().equals(best.month()) && version(e.file()).compareTo(version(best.file())) > 0)) best = e;
                }
                if (best != null) break search;
            }
            out.add(best);
        }
        return out;
    }

    /** Numbers with zeros in front, so that version 3.14 comes after 3.9. */
    private static String version(String file) { Matcher m = Pattern.compile("\\d+").matcher(file); StringBuffer b = new StringBuffer(); while (m.find()) m.appendReplacement(b, ("00000000" + m.group()).substring(Math.min(8, m.group().length()))); return m.appendTail(b).toString(); }

    // ---- the network ----------------------------------------------------------------------------------------------------

    /** Opens one address; tests put a small server of their own here. */
    interface Web { HttpURLConnection open(String url, long from) throws IOException; }
    /** What may end or hold a download. */
    interface Guard {
        boolean stopped();
        /** Waits here while the phone has no Wi-Fi, or when a connection broke; returns early when the owner stops. */
        void rest(int seconds) throws IOException;
    }
    interface Progress { void at(long done, long all, boolean checking); }
    static final class Stopped extends IOException { Stopped() { super("stopped"); } }
    /** Kiwix took this file away, because a newer one stands in its place. */
    static final class Gone extends IOException { Gone() { super("gone"); } }

    /** The real network: HTTPS only, no cookies, nothing about the owner, redirects followed by hand. */
    static final Web HTTPS = (url, from) -> {
        URI u = URI.create(url);
        for (int i = 0; i < 6; i++) {
            if (!"https".equals(u.getScheme()) || u.getUserInfo() != null || u.getPort() != -1 && u.getPort() != 443) throw new IOException("Unexpected download location.");
            HttpURLConnection h = (HttpURLConnection) u.toURL().openConnection();
            h.setInstanceFollowRedirects(false); h.setConnectTimeout(20000); h.setReadTimeout(60000); h.setUseCaches(false);
            h.setRequestProperty("User-Agent", "GENESIS-Books"); h.setRequestProperty("Accept-Encoding", "identity");
            if (from > 0) h.setRequestProperty("Range", "bytes=" + from + "-");
            int code; try { code = h.getResponseCode(); } catch (IOException | RuntimeException e) { h.disconnect(); throw new IOException("No connection.", e); }
            if (code != 301 && code != 302 && code != 303 && code != 307 && code != 308) return h;
            String next = h.getHeaderField("Location"); h.disconnect(); if (next == null) throw new IOException("Download redirect missing.");
            try { u = u.resolve(next); } catch (IllegalArgumentException e) { throw new IOException("Invalid download redirect."); }
            // A mirror that is named without HTTPS mostly has it as well; without it the next one is taken.
            if ("http".equals(u.getScheme())) u = URI.create("https" + u.toString().substring(4));
        }
        throw new IOException("Too many download redirects.");
    };

    /** A small text of one of the two official addresses. */
    static String text(Web web, String url, int most) throws IOException {
        if (!url.startsWith(LIBRARY) && !url.startsWith(FILES)) throw new IOException("Unexpected address.");
        HttpURLConnection h = web.open(url, 0);
        try {
            int code = h.getResponseCode(); if (code != 200) throw new IOException("HTTP " + code);
            ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buf = new byte[16384]; int n;
            try (InputStream in = h.getInputStream()) { while ((n = in.read(buf)) != -1) { out.write(buf, 0, n); if (out.size() > most) throw new IOException("The answer is too large."); } }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        } finally { h.disconnect(); }
    }
    static List<Entry> books(Web web, String category, String language) throws IOException { return parse(text(web, catalog(category, language), CATALOG_MAX)); }

    /** What the official address says about a file: size, SHA-256 and where it can be loaded. */
    static final class Ticket {
        final String url, sha; final long size; final List<String> places;
        Ticket(String url, long size, String sha, List<String> places) { this.url = url; this.size = size; this.sha = sha; this.places = places; }
        String file() { return url.substring(url.lastIndexOf('/') + 1); }
        /** Kept beside an unfinished file, so that it goes on later with exactly the same one. */
        String line() { return "1\n" + url + "\n" + size + "\n" + sha + "\n" + String.join("\n", places) + "\n"; }
        static Ticket read(String line) {
            String[] l = line.split("\n"); if (l.length < 5 || !l[0].equals("1") || !l[3].matches("[0-9a-f]{64}") || !l[1].startsWith(FILES)) return null;
            try { return new Ticket(l[1], Long.parseLong(l[2]), l[3], new ArrayList<>(Arrays.asList(l).subList(4, l.length))); } catch (NumberFormatException e) { return null; }
        }
    }
    static Ticket ticket(Web web, Entry e) throws IOException {
        String meta = ""; try { meta = text(web, e.url + ".meta4", TICKET_MAX); } catch (IOException none) { /* the plain checksum file says enough */ }
        Matcher hash = Pattern.compile("<hash\\s+type=\"sha-?256\"\\s*>\\s*([0-9A-Fa-f]{64})\\s*</hash>").matcher(meta), size = Pattern.compile("<size>\\s*(\\d{1,15})\\s*</size>").matcher(meta);
        String sha = hash.find() ? hash.group(1) : ""; long bytes = size.find() ? Long.parseLong(size.group(1)) : e.size;
        if (sha.isEmpty()) { Matcher m = Pattern.compile("^\\s*([0-9A-Fa-f]{64})\\b").matcher(text(web, e.url + ".sha256", 4096)); if (m.find()) sha = m.group(1); }
        if (sha.isEmpty()) throw new IOException(Lang.t("Kiwix does not say how to check this book. I do not load it.", "Kiwix sagt nicht, wie dieses Buch geprüft wird. Ich lade es nicht."));
        Set<String> places = new LinkedHashSet<>(); places.add(e.url);
        Matcher u = Pattern.compile("<url\\b[^<>]{0,200}>\\s*(https://[^<>\\s\"]{8,400})\\s*</url>").matcher(meta); while (u.find() && places.size() < 9) if (plain(u.group(1)).endsWith("/" + e.file())) places.add(plain(u.group(1)));
        return new Ticket(e.url, bytes, sha.toLowerCase(Locale.ROOT), new ArrayList<>(places));
    }

    // ---- one file -------------------------------------------------------------------------------------------------------

    static File part(File folder, String file) { return new File(folder, file + ".part"); }
    static File note(File folder, String file) { return new File(folder, file + ".part.txt"); }
    /** The unfinished files in the folder with what belongs to them. */
    static List<Ticket> unfinished(File folder) {
        List<Ticket> out = new ArrayList<>(); File[] all = folder.listFiles((d, n) -> n.endsWith(".zim.part.txt")); if (all == null) return out; Arrays.sort(all);
        for (File f : all) try { Ticket t = f.length() > 20000 ? null : Ticket.read(read(f)); if (t != null && note(folder, t.file()).equals(f)) out.add(t); } catch (IOException unreadable) { /* begins anew */ }
        return out;
    }
    private static String read(File f) throws IOException { try (InputStream in = new FileInputStream(f)) { byte[] b = new byte[(int) Math.min(f.length(), 20000)]; int n = 0, k; while (n < b.length && (k = in.read(b, n, b.length - n)) > 0) n += k; return new String(b, 0, n, StandardCharsets.UTF_8); } }

    /**
     * Loads one file into the folder and gives it its name only when size and SHA-256 fit. A broken connection is tried again and again, from
     * where it stopped; the owner's Stop keeps what is there. Only a wrong checksum throws everything away.
     */
    static File load(Web web, Ticket t, File folder, Guard guard, Progress progress) throws IOException {
        if (!t.sha.matches("[0-9a-f]{64}") || t.size < 1024 || !t.file().matches("[A-Za-z0-9._~+-]+\\.zim")) throw new IOException("Invalid catalog entry.");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException(Lang.t("I cannot write to the memory card.", "Ich kann nicht auf die Speicherkarte schreiben."));
        final File done = new File(folder, t.file()), part = part(folder, t.file()), note = note(folder, t.file());
        if (part.length() > t.size) part.delete();
        long have = part.length();
        if (folder.getUsableSpace() < t.size - have + RESERVE) throw new IOException(Lang.t("Not enough room: ", "Nicht genug Platz: ") + size(t.size - have + RESERVE) + Lang.t(" are needed, ", " werden gebraucht, ") + size(folder.getUsableSpace()) + Lang.t(" are free.", " sind frei."));
        try (FileOutputStream out = new FileOutputStream(note)) { out.write(t.line().getBytes(StandardCharsets.UTF_8)); }
        MessageDigest sum = null;                                            // counted while it is written; after a stop the whole file is read once at the end
        int failed = 0, place = 0, gone = 0;
        while (have < t.size) {
            if (guard.stopped()) throw new Stopped();
            final long before = have; if (have == 0) sum = sha256();
            try { have = more(web, t, t.places.get(place), part, have, sum, guard, progress); }
            catch (Stopped stop) { throw stop; }
            catch (IOException broken) {
                if (!(broken instanceof Gone)) gone = 0; else if (++gone >= t.places.size()) { part.delete(); note.delete(); throw broken; }
                have = part.length(); sum = null; failed = have > before ? 0 : failed + 1; place = (place + 1) % t.places.size();
                if (!folder.isDirectory()) throw new IOException(Lang.t("The memory card is gone. Put it back and tap Continue.", "Die Speicherkarte ist weg. Leg sie wieder ein und tippe auf Weiter."));
                if (have >= 4294967295L - 1048576 && have <= 4294967296L && failed > 0) throw new IOException(Lang.t("This card cannot hold files above 4 GB. Format it as exFAT, or choose a smaller book.", "Diese Karte kann keine Dateien über 4 GB speichern. Formatiere sie als exFAT oder nimm ein kleineres Buch."));
                if (folder.getUsableSpace() < 4L << 20) throw new IOException(Lang.t("The memory card is full.", "Die Speicherkarte ist voll."));
                if (failed > 9) throw new IOException(Lang.t("The connection breaks again and again. What is loaded stays; tap Continue later.", "Die Verbindung bricht immer wieder ab. Was geladen ist, bleibt; tippe später auf Weiter."));
                guard.rest(failed == 0 ? 1 : Math.min(60, 5 * failed));
            }
        }
        String got = hex(sum != null ? sum : whole(part, t.size, guard, progress));
        if (!got.equals(t.sha)) { part.delete(); note.delete(); throw new IOException(Lang.t("The checksum does not fit, so I threw the file away. Please load it again.", "Die Prüfsumme stimmt nicht, deshalb habe ich die Datei verworfen. Bitte lade sie noch einmal.")); }
        if (!part.renameTo(done)) throw new IOException(Lang.t("I cannot write to the memory card.", "Ich kann nicht auf die Speicherkarte schreiben."));
        note.delete(); return done;
    }

    /** One connection: writes until it ends and returns how much is there now. */
    private static long more(Web web, Ticket t, String place, File part, long have, MessageDigest sum, Guard guard, Progress progress) throws IOException {
        HttpURLConnection h = web.open(place, have);
        try {
            int code = h.getResponseCode();
            if (code == 416 && have > 0) { part.delete(); throw new IOException("HTTP 416"); }
            if (code == 404 || code == 410) throw new Gone();
            if (code != 200 && code != 206) throw new IOException("HTTP " + code);
            if (code == 206 && start(h.getHeaderField("Content-Range"), t.size) != have) throw new IOException("Wrong range.");
            if (code == 200) {
                long said = h.getContentLengthLong(); if (said >= 0 && said != t.size) throw new IOException("Wrong size.");
                if (have > 64L << 20) throw new IOException("This place cannot go on in the middle.");       // another mirror can; gigabytes are not thrown away for this one
                have = 0; if (sum != null) sum.reset();
            }
            try (InputStream in = h.getInputStream(); FileOutputStream out = new FileOutputStream(part, code == 206)) {
                byte[] buf = new byte[256 * 1024]; int n; long told = 0;
                while ((n = in.read(buf)) != -1) {
                    if (guard.stopped()) { out.getFD().sync(); throw new Stopped(); }
                    if (have + n > t.size) throw new IOException("More data than expected.");
                    out.write(buf, 0, n); if (sum != null) sum.update(buf, 0, n); have += n;
                    long now = System.nanoTime(); if (progress != null && (now - told > 400_000_000L || have == t.size)) { told = now; progress.at(have, t.size, false); }
                }
                out.getFD().sync();
            }
            if (have < t.size) throw new IOException("The connection ended early.");
            return have;
        } finally { h.disconnect(); }
    }
    private static long start(String range, long size) { Matcher m = Pattern.compile("bytes (\\d{1,18})-(\\d{1,18})/(\\d{1,18}|\\*)").matcher(range == null ? "" : range.trim()); return m.matches() && Long.parseLong(m.group(2)) == size - 1 ? Long.parseLong(m.group(1)) : -1; }

    private static MessageDigest whole(File f, long size, Guard guard, Progress progress) throws IOException {
        MessageDigest sum = sha256(); byte[] buf = new byte[1 << 20]; int n; long at = 0, told = 0;
        try (InputStream in = new FileInputStream(f)) {
            while ((n = in.read(buf)) != -1) {
                if (guard.stopped()) throw new Stopped();
                sum.update(buf, 0, n); at += n; long now = System.nanoTime(); if (progress != null && now - told > 400_000_000L) { told = now; progress.at(at, size, true); }
            }
        }
        return sum;
    }
    private static MessageDigest sha256() throws IOException { try { return MessageDigest.getInstance("SHA-256"); } catch (java.security.NoSuchAlgorithmException e) { throw new IOException("SHA-256 unavailable."); } }
    private static String hex(MessageDigest d) { StringBuilder s = new StringBuilder(); for (byte b : d.digest()) s.append(String.format(Locale.ROOT, "%02x", b)); return s.toString(); }

    // ---- words ----------------------------------------------------------------------------------------------------------

    /** "812 MB", "23.4 GB" (German: "23,4 GB"). */
    static String size(long bytes) {
        double mb = bytes / 1e6; if (mb < 1) return Lang.t("under 1 MB", "unter 1 MB"); if (mb < 1000) return Math.round(mb) + " MB";
        return String.format(Lang.german() ? Locale.GERMANY : Locale.US, "%.1f GB", mb / 1000);
    }
    /** "January 2026" for "2026-01". */
    static String date(String month) {
        if (!month.matches("\\d{4}-(0[1-9]|1[0-2]).*")) return "";
        String[] names = (Lang.german() ? "Januar Februar März April Mai Juni Juli August September Oktober November Dezember" : "January February March April May June July August September October November December").split(" ");
        return names[Integer.parseInt(month.substring(5, 7)) - 1] + " " + month.substring(0, 4);
    }
}
