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
        rows(); damaged(); pages(); goesOn(); notes(); shown(); search(); names(); files();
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
}
