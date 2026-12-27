package org.genesis.preview;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/** Update 78: what the app keeps of a document, without a phone: sealed rows, pages, notes, going on after a stop, the search, tables. */
public final class PaperTest {
    private static int passed;
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); passed++; }
    private static final SecretKey PHONE = new SecretKeySpec(new byte[32], "AES"), OTHER = new SecretKeySpec(new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16}, "AES");

    public static void main(String[] args) throws Exception {
        rows(); damaged(); pages(); goesOn(); notes(); shown(); search(); names(); files(); pictures(); sheets(); web();
        System.out.println("PaperTest: " + passed + " checks passed");
    }
    private static File file() throws IOException { File f = File.createTempFile("paper", ".paper"); f.delete(); f.deleteOnExit(); return f; }
    private static List<String> read(File f, SecretKey key) { List<String> out = new ArrayList<>(); return new SealedRows(f, "GPAPER-1").read(() -> key, (n, t) -> { out.add(t); return true; }) ? out : null; }

    // ---------------------------------------------------------------------------------------- sealed rows

    private static void rows() throws Exception {
        File f = file(); SealedRows s = new SealedRows(f, "GPAPER-1"); int[] asked = {0}; SealedRows.KeySource key = () -> { asked[0]++; return PHONE; };
        s.add(key, Arrays.asList("Kündigungsfrist: drei Monate", "€ 65,01")); s.add(key, Arrays.asList("dritte Zeile")); check(asked[0] == 1, "the key of the phone is needed once, for the small key of the file"); check(s.count() == 3, "three rows");
        check(read(f, PHONE).equals(Arrays.asList("Kündigungsfrist: drei Monate", "€ 65,01", "dritte Zeile")), "they come back in their order"); String raw = new String(Files.readAllBytes(f.toPath()), StandardCharsets.ISO_8859_1); check(!raw.contains("Monate") && !raw.contains("65,01"), "nothing of them can be read in the file"); check(raw.startsWith("GPAPER-1"), "the kind of the file");
        check(read(f, OTHER) == null, "another phone cannot open it"); check(!new SealedRows(f, "GEARS--1").read(() -> PHONE, (n, t) -> true), "another kind of file"); check(!new SealedRows(file(), "GPAPER-1").read(() -> PHONE, (n, t) -> true), "no file");
        SealedRows again = new SealedRows(f, "GPAPER-1"); check(again.read(() -> PHONE, (n, t) -> true) && again.count() == 3, "read"); again.add(() -> { throw new IOException("not needed"); }, Arrays.asList("vierte")); check(read(f, PHONE).size() == 4, "a file that was read goes on without the key of the phone");
        s = new SealedRows(f, "GPAPER-1"); s.add(key, Arrays.asList("neu")); check(read(f, PHONE).equals(Arrays.asList("neu")), "a file that was not read before begins anew"); s.add(key, new ArrayList<>()); check(s.count() == 1, "nothing to add");
        File g = file(); SealedRows fails = new SealedRows(g, "GPAPER-1"); try { fails.add(() -> { throw new IOException("no key"); }, Arrays.asList("x")); check(false, "without the key of the phone nothing is written"); } catch (IOException e) { check(g.length() == 0, "nothing was written"); }
        char[] big = new char[17 << 20]; Arrays.fill(big, 'a'); try { s.add(key, Arrays.asList("gut", new String(big))); check(false, "too long"); } catch (IOException e) { check(read(f, PHONE).equals(Arrays.asList("neu")) || read(f, PHONE).size() == 2, "a row that is too long"); } s.add(key, Arrays.asList("danach")); check(read(f, PHONE).equals(Arrays.asList("neu", "danach")), "after an error the next row stands where it belongs");
    }
    private static void damaged() throws Exception {
        File f = file(); SealedRows s = new SealedRows(f, "GPAPER-1"); List<String> all = new ArrayList<>(); List<Long> ends = new ArrayList<>(); for (int i = 0; i < 12; i++) { String t = "Seite " + i + " mit etwas Text"; all.add(t); s.add(() -> PHONE, Arrays.asList(t)); ends.add(f.length()); }
        byte[] good = Files.readAllBytes(f.toPath()); Random r = new Random(78);
        for (int k = 0; k < 60; k++) {                                              // the battery was empty in the middle of a row
            int cut = r.nextInt(good.length); Files.write(f.toPath(), Arrays.copyOf(good, cut)); List<String> back = read(f, PHONE); int whole = 0; while (whole < 12 && ends.get(whole) <= cut) whole++;
            check(back == null ? cut < ends.get(0) : back.equals(all.subList(0, whole)), "cut at " + cut + ": " + (back == null ? null : back.size()) + " of " + whole);
            if (back != null && whole > 0) { SealedRows t = new SealedRows(f, "GPAPER-1"); t.read(() -> PHONE, (n, x) -> true); t.add(() -> PHONE, Arrays.asList("weiter")); back = read(f, PHONE); check(back.size() == whole + 1 && back.get(whole).equals("weiter"), "it goes on behind the last whole row"); }
        }
        for (int k = 0; k < 60; k++) {                                              // a changed byte: nothing false is ever shown
            byte[] bad = good.clone(); bad[r.nextInt(bad.length)] ^= (byte) (1 + r.nextInt(255)); Files.write(f.toPath(), bad); List<String> back = read(f, PHONE); check(back == null || all.subList(0, back.size()).equals(back), "a changed file shows only what is right");
        }
        int a = (int) (long) ends.get(3), b = (int) (long) ends.get(4), c = (int) (long) ends.get(5); byte[] turned = good.clone(); System.arraycopy(good, b, turned, a, c - b); System.arraycopy(good, a, turned, a + c - b, b - a); Files.write(f.toPath(), turned); check(read(f, PHONE).size() == 4, "exchanged rows are not accepted");
        byte[] less = new byte[good.length - (b - a)]; System.arraycopy(good, 0, less, 0, a); System.arraycopy(good, b, less, a, good.length - b); Files.write(f.toPath(), less); check(read(f, PHONE).size() == 4, "a row that was taken out is noticed");
        try (RandomAccessFile o = new RandomAccessFile(f, "rw")) { o.setLength(0); o.writeBytes("GPAPER-1"); o.writeInt(Integer.MAX_VALUE); } check(read(f, PHONE) == null, "a length nobody has");
    }

    // ---------------------------------------------------------------------------------------- pages and notes

    private static JSONObject about(int pages) throws Exception { return new JSONObject().put("kind", "pdf").put("unit", "page").put("pages", pages).put("names", new JSONArray()).put("copy", true).put("torn", false); }
    private static JSONObject page(int n, String text) throws Exception { return new JSONObject().put("n", n).put("w", 595).put("h", 842).put("parts", new JSONArray().put(new JSONObject().put("k", "p").put("t", text).put("x", new JSONArray("[70,100,900,140]")))); }

    private static void pages() throws Exception {
        PaperFile p = new PaperFile("Brief.pdf", about(5)); check(p.count == 5 && p.read() == 0 && p.next(0, PaperFile.NEW) == 0 && p.copy && !p.torn, "a new document");
        check(p.put(page(0, "eins")) && p.put(page(1, "zwei")) && p.put(page(3, "vier")), "pages"); check(p.read() == 2 && p.next(0, PaperFile.NEW) == 2 && p.next(3, PaperFile.NEW) == 4 && p.how(PaperFile.READ) == 3, "how far she is");
        check(!p.put(page(5, "x")) && !p.put(page(-1, "x")) && !p.put(new JSONObject().put("n", 2)), "what does not belong here"); check(Math.abs(p.shape(0) - 842f / 595) < 0.001 && p.shape(2) == 1.414f, "the shape of a page");
        check(p.put(page(2, "").put("scan", true)) && p.state(2) == PaperFile.PICTURE && p.next(0, PaperFile.PICTURE) == 2, "a page that is only a picture"); check(p.put(new JSONObject().put("n", 2).put("seen", true).put("parts", new JSONArray())) && p.state(2) == PaperFile.SEEN && Math.abs(p.shape(2) - 842f / 595) < 0.001, "her eyes have read it, its shape stays");
        check(p.put(page(4, "fünf").put("late", true)) && p.late(4) && !p.late(0) && p.read() == 5 && p.next(0, PaperFile.NEW) == -1, "the end"); check(new PaperFile(null, new JSONObject()).count == 1 && new PaperFile("x", about(9_000_000)).count == 20_000, "strange numbers of pages");
    }
    private static void goesOn() throws Exception {
        File f = file(); PaperFile p = new PaperFile("Vertrag.pdf", about(4).put("copy", false).put("torn", true).put("names", new JSONArray("[\"a\",\"\",\"c\"]"))); p.put(page(0, "eins")); p.keep(f, () -> PHONE); long size = f.length(); p.keep(f, () -> PHONE); check(f.length() == size, "nothing new, nothing written");
        p.put(page(1, "zwei ü €")); p.keep(f, () -> PHONE); PaperFile q = PaperFile.load(f, () -> PHONE); check(q != null && q.title.equals("Vertrag.pdf") && q.count == 4 && !q.copy && q.torn && q.own(0).equals("a") && q.own(1).isEmpty() && q.own(3).isEmpty(), "what the file is");
        check(q.read() == 2 && q.next(0, PaperFile.NEW) == 2 && new JSONObject(q.page(1)).getJSONArray("parts").getJSONObject(0).getString("t").equals("zwei ü €") && q.page(2) == null, "she goes on at the third page"); size = f.length(); q.keep(f, () -> PHONE); check(f.length() == size, "what was read is not written again");
        q.put(page(2, "drei")); q.put(page(3, "vier")); q.keep(f, () -> PHONE); check(PaperFile.load(f, () -> PHONE).read() == 4 && f.length() > size, "all of it"); check(PaperFile.load(f, () -> OTHER) == null && PaperFile.load(file(), () -> PHONE) == null, "not for others");
        SealedRows s = new SealedRows(f, "GPAPER-1"); s.add(() -> PHONE, Arrays.asList("{\"v\":2}")); check(PaperFile.load(f, () -> PHONE) == null, "a file of a later version"); s = new SealedRows(f, "GPAPER-1"); s.add(() -> PHONE, Arrays.asList("kein JSON")); check(PaperFile.load(f, () -> PHONE) == null, "no JSON"); s = new SealedRows(f, "GPAPER-1"); s.add(() -> PHONE, new ArrayList<>(Arrays.asList(" "))); check(PaperFile.load(f, () -> PHONE) == null, "an empty row");
    }
    private static void notes() throws Exception {
        File f = file(); PaperFile p = new PaperFile("x", about(1)); p.put(page(0, "a")); p.note(new JSONObject().put("id", 1).put("kind", "ask").put("text", "Ja."), false); p.note(new JSONObject().put("id", 2).put("kind", "summary").put("text", "Kurz."), false); p.keep(f, () -> PHONE);
        PaperFile q = PaperFile.load(f, () -> PHONE); check(q.notes().size() == 2 && q.notes().get(1).optString("text").equals("Kurz."), "what she wrote is there again"); q.note(new JSONObject().put("id", 1).put("kind", "ask").put("text", "Doch."), false); q.note(new JSONObject().put("id", 2), true); q.keep(f, () -> PHONE);
        q = PaperFile.load(f, () -> PHONE); check(q.notes().size() == 1 && q.notes().get(0).optString("text").equals("Doch."), "changed and taken away"); check(q.read() == 1, "the pages stay");
    }

    // ---------------------------------------------------------------------------------------- how it is shown and searched

    private static List<PaperFile.Part> sample() throws Exception {
        return PaperFile.parts(2, new JSONArray("[{\"k\":\"h\",\"t\":\"Ihre Rechnung\",\"d\":2},{\"k\":\"p\",\"t\":\"Über 1.049,01 € für\\nStraße\\u00a012\",\"x\":[1,2,3,4]},{\"k\":\"i\",\"t\":\"Zähler\",\"m\":\"3.\",\"d\":1},{\"k\":\"e\",\"t\":\"Seite 3\",\"w\":\"low\"},{\"k\":\"p\",\"t\":\"  \"},"
            + "{\"k\":\"t\",\"head\":true,\"r\":[[\"Position\",\"Menge\",\"Betrag\"],[\"Strom\",[\"Strom\"],\"894,21 €\"],[\"\",\"\",\"65,01 €\"]]},{\"k\":\"t\",\"r\":[]},{\"k\":\"t\",\"r\":[[\"\"],[\"Übertrag\"]]},7]"));
    }
    private static void shown() throws Exception {
        List<PaperFile.Part> p = sample(); check(p.size() == 6, "empty parts are left out: " + p.size()); check(p.get(0).kind == 'h' && p.get(0).depth == 2 && p.get(0).page == 2 && p.get(0).box == null, "a heading"); check(p.get(1).box != null && p.get(1).box[3] == 4, "its place"); check(p.get(2).kind == 'i' && p.get(2).mark.equals("3."), "a point"); check(p.get(3).kind == 'e', "the edge");
        PaperFile.Part t = p.get(4); check(t.kind == 't' && t.depth == 1 && t.cells.length == 3 && t.cells[1][1].isEmpty() && t.cells[1][2].equals("894,21 €"), "a table; a merged cell is not said twice"); check(p.get(5).depth == 0, "no head"); check(PaperFile.parts(0, null).isEmpty(), "nothing");
        for (PaperFile.Part x : new PaperFile.Part[]{t, p.get(5)}) for (int r = 0; r < x.cells.length; r++) for (int c = 0; c < x.cells[r].length; c++) { int[] at = PaperFile.cell(x, r, c); check(x.text.substring(at[0], at[1]).equals(x.cells[r][c]), "the place of cell " + r + "/" + c); }
    }
    private static void search() throws Exception {
        List<PaperFile.Part> p = sample(); check(PaperFile.find(p, "uber").size() == 2 && PaperFile.find(p, "ÜBER").size() == 2, "small letters without marks find the others"); PaperFile.Hit h = PaperFile.find(p, "straße 12").get(0); check(h.part == 1 && p.get(1).text.substring(h.from, h.to).equals("Straße\u00a012"), "a blank finds every kind of blank"); check(PaperFile.find(p, "für straße").size() == 1, "and the end of a line");
        check(PaperFile.find(p, "65,01").get(0).part == 4 && PaperFile.find(p, "894,21 €").size() == 1, "in a table"); check(PaperFile.find(p, "").isEmpty() && PaperFile.find(p, "   ").isEmpty() && PaperFile.find(p, null).isEmpty() && PaperFile.find(p, "gibt es nicht").isEmpty(), "nothing to find"); check(PaperFile.find(PaperFile.parts(0, new JSONArray("[{\"k\":\"p\",\"t\":\"aaaa\"}]")), "aa").size() == 2, "places do not overlap");
    }
    private static void names() throws Exception {
        String[][] all = {{"page", "Seite 3", "4 Seiten", "Page 3", "4 pages"}, {"slide", "Folie 3", "4 Folien", "Slide 3", "4 slides"}, {"sheet", "Tabelle 3", "4 Tabellen", "Sheet 3", "4 sheets"}, {"chapter", "Kapitel 3", "4 Kapitel", "Chapter 3", "4 chapters"}, {"part", "Abschnitt 3", "4 Abschnitte", "Section 3", "4 sections"}};
        for (String[] w : all) { PaperFile p = new PaperFile("x", about(4).put("unit", w[0])); Lang.set("de"); check(p.name(2).equals(w[1]) && p.size().equals(w[2]), w[1]); Lang.set("en"); check(p.name(2).equals(w[3]) && p.size().equals(w[4]), w[3]); }
        check(new PaperFile("x", about(1)).size().equals("1 page"), "one page"); PaperFile p = new PaperFile("x", about(2).put("unit", "sheet").put("names", new JSONArray("[\"Preise 2026\"]"))); check(p.name(0).equals("Preise 2026") && p.name(1).equals("Sheet 2"), "sheets have names of their own");
    }
    private static void files() {
        for (String t : PaperFile.TYPES) check(PaperFile.readable(t, null), t); check(PaperFile.readable("Application/PDF; charset=binary", null) && PaperFile.readable("text/html;charset=utf-8", "x"), "large letters and what stands behind the type");
        for (String n : "Rechnung.pdf Vertrag.DOCX brief.doc alt.rtf buch.epub seite.html seite.xhtml mail.eml preise.csv preise.xlsx folien.pptx folien.ppsx notiz.md notiz.txt text.odt tabelle.ods vortrag.odp archiv.mht".split(" ")) check(PaperFile.readable("application/octet-stream", n) && PaperFile.readable(null, n) && PaperFile.readable("", " " + n + " "), n);
        for (String n : "update.gupdate modell.gguf bild.jpg lied.mp3 film.mp4 app.apk archiv.zip pdf Rechnung.pdf.zip .pdfx".split(" ")) check(!PaperFile.readable("application/octet-stream", n) && !PaperFile.readable(null, n), n);
        check(!PaperFile.readable("image/png", "Seite.pdf") && !PaperFile.readable("audio/mpeg", "a.txt") && !PaperFile.readable("video/mp4", null) && !PaperFile.readable("application/zip", null) && !PaperFile.readable(null, null), "pictures, sounds and films have pages of their own");
    }

    // ---------------------------------------------------------------------------------------- pages that are only pictures

    private static final int W = 1000, H = 1414;
    /** A made-up page: lines of strokes that are built like letters. Most are as tall as an "n", some reach up, few reach down. */
    private static final class Made {
        final byte[] grey = new byte[W * H]; final List<int[]> lines = new ArrayList<>();
        Made(int n, int step, Random r) { Arrays.fill(grey, (byte) 240); for (int y = 140; y < 1000; y += step) line(130, y, 640 + r.nextInt(180), n, r); }
        /** @param y the line the letters stand on */
        void line(int x, int y, int wide, int n, Random r) {
            lines.add(new int[]{x, y - 2 * n, x + wide, y + n / 2 + 1});
            for (int end = x + wide; x + n < end; x += r.nextInt(6) == 0 ? 2 * n : n + 2) { int kind = r.nextInt(10), up = kind < 3 ? n + n * 6 / 10 : n, down = kind == 9 ? n / 2 : 0; box(x, y - up, 2, up + down); box(x + n - 3, y - n, 2, n); box(x, y - n, n - 1, 2); if (kind % 2 == 0) box(x, y - 2, n - 1, 2); }
        }
        void box(int x, int y, int w, int h) { for (int v = y; v < y + h; v++) for (int u = x; u < x + w; u++) if (u >= 0 && v >= 0 && u < W && v < H) grey[v * W + u] = 40; }
    }
    /** The page turned by some degrees around its middle; what lies outside is as light as "ground". */
    private static byte[] turned(byte[] g, double degrees, int ground) {
        byte[] out = new byte[W * H]; double r = Math.toRadians(degrees), c = Math.cos(r), s = Math.sin(r);
        for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { double u = x - W / 2.0, v = y - H / 2.0; int p = (int) Math.round(c * u + s * v + W / 2.0), q = (int) Math.round(c * v - s * u + H / 2.0); out[y * W + x] = p < 0 || q < 0 || p >= W || q >= H ? (byte) ground : g[q * W + p]; } return out;
    }
    /** Pages with columns are read column by column; a table stays whole. */
    private static void columns() {
        Random r = new Random(7); for (double a : new double[]{0, -1.4, 2.2}) for (int n : new int[]{7, 9}) {
            Made two = new Made(n, 5000, r); two.lines.clear(); Arrays.fill(two.grey, (byte) 240); int step = 3 * n; for (int y = 120; y < 190; y += step) two.line(130, y, 730, n, r); for (int y = 240; y < 1000; y += step) { two.line(130, y, y % 5 == 0 ? 180 : 330, n, r); if (y < 800) two.line(520, y, y % 7 == 0 ? 200 : 340, n, r); } for (int y = 1050; y < 1200; y += step) two.line(130, y, 730, n, r);
            List<int[]> parts = PaperPicture.parts(PaperPicture.look(turned(two.grey, a, 240), W, H)); check(parts.size() == 4 && parts.get(1)[3] == parts.get(2)[2] && parts.get(1)[2] == 0 && parts.get(1)[3] > 300 && parts.get(1)[3] < 460 && parts.get(2)[1] < parts.get(1)[1], "a heading, two columns, the rest (tilt " + a + ", n " + n + "): " + told(parts));
        }
        Made three = new Made(5, 5000, r); Arrays.fill(three.grey, (byte) 240); for (int y = 140; y < 1200; y += 14) for (int k = 0; k < 3; k++) three.line(100 + 280 * k, y, 236 + r.nextInt(20), 5, r); List<int[]> parts = PaperPicture.parts(PaperPicture.look(three.grey, W, H)); check(parts.size() == 3 && parts.get(0)[3] == parts.get(1)[2] && parts.get(1)[3] == parts.get(2)[2], "three columns of small print: " + told(parts));
        Made table = new Made(8, 5000, r); Arrays.fill(table.grey, (byte) 240); for (int y = 140; y < 1000; y += 26) { table.line(130, y, 120 + r.nextInt(120), 8, r); table.line(400, y, 80, 8, r); table.line(540, y, 60 + r.nextInt(100), 8, r); table.line(790, y, 80, 8, r); } check(PaperPicture.parts(PaperPicture.look(table.grey, W, H)).size() == 1, "a table is no page with columns");
        Made list = new Made(8, 5000, r); Arrays.fill(list.grey, (byte) 240); for (int y = 140; y < 1000; y += 26) { list.line(130, y, 60 + r.nextInt(150), 8, r); list.line(500, y, 200 + r.nextInt(150), 8, r); } check(PaperPicture.parts(PaperPicture.look(list.grey, W, H)).size() == 1, "names and what belongs to them stay together");
        Made plain = new Made(9, 26, r); check(PaperPicture.parts(PaperPicture.look(plain.grey, W, H)).size() == 1, "a letter has one column");
    }
    private static String told(List<int[]> parts) { StringBuilder b = new StringBuilder(); for (int[] p : parts) b.append(Arrays.toString(p)); return b.toString(); }
    private static byte[] quarter(byte[] g, int w, int h) { byte[] out = new byte[w * h]; for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) out[x * h + h - 1 - y] = g[y * w + x]; return out; }

    private static void pictures() {
        Random r = new Random(78); Made m = new Made(9, 26, r); PaperPicture.Look l = PaperPicture.look(m.grey, W, H);
        check(!l.empty() && l.quarters == 0 && l.tilt == 0, "a level page: " + l.quarters + " " + l.tilt); check(Math.abs(l.letter - 9) <= 1, "how tall an n is: " + l.letter); check(l.left > 95 && l.left < 131 && l.top > 90 && l.top < 131 && l.right > 760 && l.right < 990 && l.bottom > 980 && l.bottom < 1040, "where the writing stands: " + l.left + " " + l.top + " " + l.right + " " + l.bottom);
        for (double a : new double[]{-6.5, -3, -1.2, 0.8, 2.5, 5}) { PaperPicture.Look x = PaperPicture.look(turned(m.grey, a, 240), W, H); check(x.quarters == 0 && Math.abs(x.tilt - a) < 0.2, "tilted by " + a + ": " + x.tilt); }
        byte[] g = m.grey; int w = W, h = H; for (int q = 1; q < 4; q++) { g = quarter(g, w, h); int k = w; w = h; h = k; PaperPicture.Look x = PaperPicture.look(g, w, h); check(x.quarters == 4 - q, "turned " + q + " times: " + x.quarters); }
        byte[] dust = m.grey.clone(); for (int i = 0; i < 400; i++) { int x = r.nextInt(W - 4), y = r.nextInt(H - 4); for (int k = 0; k < 7; k++) dust[(y + k / 3) * W + x + k % 3] = 20; } for (int x = 0; x < W; x++) dust[700 * W + x] = dust[701 * W + x] = 20; PaperPicture.Look d = PaperPicture.look(dust, W, H);
        check(d.quarters == 0 && Math.abs(d.tilt) < 0.2 && Math.abs(d.left - l.left) < 50 && Math.abs(d.right - l.right) < 50 && Math.abs(d.top - l.top) < 50 && Math.abs(d.bottom - l.bottom) < 50, "dust and a scratch: " + d.left + " " + d.top + " " + d.right + " " + d.bottom);
        byte[] table = new byte[W * H]; Arrays.fill(table, (byte) 60); for (int y = 0; y < H; y++) for (int x = 0; x < W; x++) { int u = (x - 120) * 5 / 4, v = (y - 120) * 5 / 4; if (u >= 0 && v >= 0 && u < W && v < H) table[y * W + x] = (byte) ((m.grey[v * W + u] & 255) * (H - y / 3) / H); } PaperPicture.Look p = PaperPicture.look(table, W, H);
        check(p.quarters == 0 && p.left > 180 && p.left < 235 && p.top > 180 && p.right < 960 && p.bottom < 980, "a letter on a dark table, with a shadow: " + p.left + " " + p.top + " " + p.right + " " + p.bottom);
        byte[] night = new byte[W * H]; for (int i = 0; i < night.length; i++) night[i] = (byte) Math.max(0, Math.min(255, Math.round((table[i] & 255) * 0.3 + r.nextGaussian() * 4))); PaperPicture.Look n = PaperPicture.look(night, W, H);
        check(n.quarters == 0 && Math.abs(n.left - p.left) < 30 && Math.abs(n.right - p.right) < 30 && Math.abs(n.top - p.top) < 30 && Math.abs(n.bottom - p.bottom) < 30, "the same letter in a dark room: " + n.left + " " + n.top + " " + n.right + " " + n.bottom);
        check(l.light == 1 && p.light == 1 && n.light > 2.8 && n.light < 4.5, "a photo without much light becomes lighter: " + l.light + " " + p.light + " " + n.light); for (PaperPicture.Piece x : PaperPicture.pieces(n, W, H, 9, 28, 640, 2600)) check(x.light == n.light, "every piece of it");
        byte[] three = {10, 60, (byte) 200}; PaperPicture.lighter(three, 1); check(three[0] == 10 && three[2] == (byte) 200, "nothing changes"); PaperPicture.lighter(three, 3); check(three[0] == 30 && three[1] == (byte) 180 && three[2] == (byte) 255, "three times lighter");
        byte[] none = new byte[W * H]; Arrays.fill(none, (byte) 235); check(PaperPicture.look(none, W, H).empty() && PaperPicture.pieces(none, W, H, 9, 28, 640, 2600).isEmpty(), "an empty page"); Arrays.fill(none, (byte) 0); check(PaperPicture.look(none, W, H).empty(), "a black page"); check(PaperPicture.look(new byte[1], 1, 1).empty() && PaperPicture.look(new byte[40], 40, 1).empty(), "nearly nothing");
        for (int i = 0; i < 12; i++) { byte[] any = new byte[200 * 150]; r.nextBytes(any); check(PaperPicture.look(any, 200, 150).empty(), "nothing but noise"); for (int k = 0; k < any.length; k++) any[k] = (byte) (any[k] < 0 ? 240 : i * 15); for (PaperPicture.Piece x : PaperPicture.pieces(any, 200, 150, 9, 28, 640, 2600)) check(x.w > 0 && x.h > 0 && x.w * x.h < 4_000_000, "black and white dots break nothing"); }
        columns(); m.line(420, 1330, 60, 9, r); for (int most : new int[]{300, 640}) for (int cell : new int[]{28, 32}) for (double a : new double[]{0, 2.5}) whole(m, a, cell, most);
    }
    /** Every line stands in exactly one piece, whole and not cut; the pieces fit the steps of the model. */
    private static void whole(Made m, double a, int cell, int most) {
        List<PaperPicture.Piece> all = PaperPicture.pieces(turned(m.grey, a, 240), W, H, 9, cell, most, 2600); int steps = 0, last = 0; double r = Math.toRadians(a), c = Math.cos(r), s = Math.sin(r); check(all.size() > 1, "more than one piece");
        for (PaperPicture.Piece p : all) { check(p.w % cell == 0 && p.h % cell == 0 && p.from >= 0 && p.from < p.to && p.to <= p.h, "steps"); check(p.w / cell * (p.h / cell) <= most * 1.25, "not too large: " + p.w + "x" + p.h); steps += p.w / cell * (p.h / cell); }
        check(steps < 2600, "a large gap is not shown: " + steps);
        for (int[] l : m.lines) {
            int in = 0; for (int k = 0; k < all.size(); k++) { PaperPicture.Piece p = all.get(k); boolean good = true; for (int e = 0; e < 4; e++) { double u = l[e % 2 * 2] - W / 2.0, v = l[1 + e / 2 * 2] - H / 2.0, x = c * u - s * v + W / 2.0, y = s * u + c * v + H / 2.0, px = p.a * x + p.c * y + p.e, py = p.b * x + p.d * y + p.f; good &= px > -3 && px < p.w + 3 && py > p.from - 4 && py < p.to + 4; } if (good) { in++; check(k >= last, "from the top to the bottom"); last = k; } }
            check(in == 1, "a line stands whole in one piece: " + in + " (tilt " + a + ", cell " + cell + ", most " + most + ", line " + l[3] + ")");
        }
        PaperPicture.Piece p = all.get(0); byte[] rgb = new byte[p.w * p.h * 3]; for (int y = 0; y < p.h; y++) Arrays.fill(rgb, y * p.w * 3, (y + 1) * p.w * 3, (byte) y); PaperPicture.rims(rgb, p); check(rgb[0] == (byte) p.from && rgb[rgb.length - 1] == (byte) (p.to - 1), "above and below nothing of the next piece is seen");
    }
    /** A PDF from a website goes the same way as a page of it: through LightRead. */
    private static void web() {
        StringBuilder t = new StringBuilder(); for (int i = 0; i < 40; i++) t.append("Absatz ").append(i).append(": 3 < 5 & 7 > 2, „so“ steht es da.\n\n"); String page = PaperFile.web("Satzung & <Regeln>", t.toString());
        check(LightRead.title(page).equals("Satzung & <Regeln>") && LightRead.text(page).equals(t.toString().replaceAll("\\n+", "\n").trim()) && !LightRead.signIn(page), "the words come through as they are"); check(LightRead.text(PaperFile.web("", "<script>x</script> <input type=password> [1]\n<b>fett</b>")).equals("<script>x</script> <input type=password> [1]\n<b>fett</b>") && !LightRead.signIn(PaperFile.web("", "<input type=password>")), "what looks like code is only text");
        check(PaperFile.sent("application/pdf", "https://a.de/x") && PaperFile.sent("Application/PDF; charset=binary", "https://a.de/x?y=1") && PaperFile.sent("application/octet-stream", "https://a.de/dir/Satzung.PDF?dl=1") && PaperFile.sent("application/vnd.openxmlformats-officedocument.wordprocessingml.document", "https://a.de/"), "documents");
        check(!PaperFile.sent("text/html; charset=utf-8", "https://a.de/x.pdf") && !PaperFile.sent("text/plain", "https://a.de/x.txt") && !PaperFile.sent("image/png", "https://a.de/x.pdf") && !PaperFile.sent("application/octet-stream", "https://a.de/x.zip") && !PaperFile.sent("application/octet-stream", "https://a.de/?file=x.pdf") && !PaperFile.sent(null, "https://a.de/x.pdf") && !PaperFile.sent("application/zip", null), "no documents"); check(PaperFile.last("https://a.de/b/c.pdf?d=/e.f#g").equals("c.pdf") && PaperFile.last(null).isEmpty(), "the name of the file");
    }
    private static void sheets() {
        PaperPicture.Words s = PaperPicture.Words.of("1\t97\t120\n# Rechnung\n449,50 €"); check(s.whole && s.sure == 97 && s.text.equals("# Rechnung\n449,50 €"), "what the engine says about a page"); PaperPicture.Words two = PaperPicture.Words.of(Arrays.asList(s, new PaperPicture.Words(" ", true, 99), new PaperPicture.Words("Ende\n", false, 60))); check(two.text.equals("# Rechnung\n449,50 €\n\f\nEnde") && !two.whole && two.sure == 60, "the pieces of a page, one below the other"); check(!PaperPicture.Words.of("0\t40\t2\n").whole && PaperPicture.Words.of("0\t40\t2\n").text.isEmpty(), "a page that was cut off");
        for (String bad : new String[]{"", "1", "text without a head"}) try { PaperPicture.Words.of(bad); check(false, "refused: " + bad); } catch (IllegalStateException e) { check(true, ""); }
        check(Arrays.equals(PaperPicture.half(new int[]{0xFF000000, 0xFFFFFFFF, 0xFF000000, 0xFFFFFFFF}, 2, 2), new byte[]{(byte) 128, (byte) 128, (byte) 128}), "the middle of four points"); check(PaperPicture.grey(new byte[]{(byte) 255, 0, 0})[0] == 76, "red as grey");
    }
}
