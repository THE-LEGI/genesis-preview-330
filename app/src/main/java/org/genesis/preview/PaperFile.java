package org.genesis.preview;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: a document Gen has read: its pages as her core made them, and what she wrote about it. It grows while she reads, is saved every moment and sealed
 * like everything private, so what was read once is never read again. Pure Java, so it can be tested on a computer. One thread writes, any thread may read.
 */
final class PaperFile {
    private static final String MAGIC = "GPAPER-1";
    /** What is known of a page: nothing yet · its text · it is only a picture and waits for her eyes · her eyes have read it. */
    static final int NEW = 0, READ = 1, PICTURE = 2, SEEN = 3;

    /** What the file is called · "pdf", "docx", "picture" … · "page", "slide", "sheet", "chapter" or "part" · may it be copied · is a part of the file missing. */
    final String title, kind, unit; final boolean copy, torn; final int count;
    private final List<String> names = new ArrayList<>(); private final String[] pages; private final byte[] state; private final boolean[] late; private final float[] shape;      // shape: height for a width of 1, 0 = unknown
    private final List<JSONObject> notes = new ArrayList<>(); private final List<String> fresh = new ArrayList<>();       // fresh: rows that are not in the file yet
    private SealedRows rows;

    /** @param about what the core said when it opened the file */
    PaperFile(String title, JSONObject about) {
        this.title = title == null ? "" : title; kind = about.optString("kind"); unit = about.optString("unit", "page"); copy = about.optBoolean("copy", true); torn = about.optBoolean("torn"); count = Math.max(1, Math.min(MOST, about.optInt("pages", 1)));
        JSONArray n = about.optJSONArray("names"); if (n != null) for (int i = 0; i < n.length(); i++) names.add(n.optString(i)); pages = new String[count]; state = new byte[count]; late = new boolean[count]; shape = new float[count];
        try { fresh.add(new JSONObject().put("v", 1).put("title", this.title).put("about", new JSONObject().put("kind", kind).put("unit", unit).put("pages", count).put("copy", copy).put("torn", torn).put("names", new JSONArray(names))).toString()); } catch (JSONException e) { throw new IllegalArgumentException(e); }
    }
    private static final int MOST = 20_000;

    // ------------------------------------------------------------------------------------------ which files

    /** The kinds of files the page of a document opens; the core looks into the file itself and says so when it is something else. */
    static final String[] TYPES = {"application/pdf", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.openxmlformats-officedocument.presentationml.slideshow", "application/msword", "application/vnd.oasis.opendocument.text", "application/vnd.oasis.opendocument.spreadsheet", "application/vnd.oasis.opendocument.presentation",
        "application/epub+zip", "application/rtf", "text/rtf", "text/html", "application/xhtml+xml", "text/csv", "text/comma-separated-values", "text/tab-separated-values", "text/markdown", "message/rfc822", "multipart/related", "text/plain"};
    private static final java.util.regex.Pattern ENDING = java.util.regex.Pattern.compile("(?i)\\.(?:pdf|doc[xm]?|dot[xm]|odt|ott|rtf|xls[xm]|xltx|ods|ots|pp[ts]x|pptm|potx|odp|otp|epub|x?html?|mht|mhtml|eml|csv|tsv|md|markdown|txt|text)$");
    /** May this be a document she can read? By its type, or by its ending when the type says little ("application/octet-stream"). Pictures and sounds have pages of their own. */
    static boolean readable(String type, String name) {
        String t = type == null ? "" : type.toLowerCase(java.util.Locale.ROOT).split(";", 2)[0].trim(); for (String known : TYPES) if (known.equals(t)) return true;
        return !t.startsWith("image/") && !t.startsWith("audio/") && !t.startsWith("video/") && name != null && ENDING.matcher(name.trim()).find();
    }

    /** Words of a document that a website sent, as a small web page: her research reads it like any other page. */
    static String web(String title, String text) {
        StringBuilder b = new StringBuilder("<html><head><title>").append(marks(title)).append("</title></head><body><article>"); for (String p : text.split("\\s*\\n\\s*")) if (!p.isEmpty()) b.append("<p>").append(marks(p)).append("</p>"); return b.append("</article></body></html>").toString();
    }
    private static String marks(String t) { return t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }
    /** Does a website send a document instead of a page? By its type; many servers call every file "octet-stream", then the address tells. */
    static boolean sent(String type, String url) {
        String t = type == null ? "" : type.toLowerCase(java.util.Locale.ROOT).trim(); return !t.isEmpty() && !t.startsWith("text/html") && !t.startsWith("text/plain") && !t.startsWith("application/xhtml") && readable(t, last(url));
    }
    /** The name of the file an address ends with. */
    static String last(String url) { String p = url == null ? "" : url.replaceAll("[?#].*$", ""); return p.substring(p.lastIndexOf('/') + 1); }

    // ------------------------------------------------------------------------------------------ pages

    /** Takes a page as the core gave it. A page her eyes have read takes the place of the picture. False when it does not belong here. */
    synchronized boolean put(JSONObject page) {
        int n = page.optInt("n", -1); if (n < 0 || n >= count || page.optJSONArray("parts") == null) return false; String text = page.toString(); hold(n, page, text); fresh.add(text); return true;
    }
    private void hold(int n, JSONObject page, String text) {
        pages[n] = text; state[n] = (byte) (page.optBoolean("seen") ? SEEN : page.optBoolean("scan") ? PICTURE : READ); late[n] = page.optBoolean("late"); double w = page.optDouble("w", 0), h = page.optDouble("h", 0); if (w > 0 && h > 0) shape[n] = (float) (h / w);
    }
    synchronized int state(int n) { return state[n]; }
    /** True when a part of this page could not be read. */
    synchronized boolean late(int n) { return late[n]; }
    /** Height of the page for a width of 1; a sheet of A4 when nobody knows. */
    synchronized float shape(int n) { return shape[n] > 0 ? shape[n] : 1.414f; }
    /** The page as the core made it, or null. */
    synchronized String page(int n) { return pages[n]; }
    /** The first page from here on that is in this state, or -1. */
    synchronized int next(int from, int wanted) { for (int i = Math.max(0, from); i < count; i++) if (state[i] == wanted) return i; return -1; }
    synchronized int how(int wanted) { int n = 0; for (byte s : state) if (s == wanted) n++; return n; }
    /** How many pages were read, from the first one on without a gap. */
    synchronized int read() { int n = next(0, NEW); return n < 0 ? count : n; }

    // ------------------------------------------------------------------------------------------ names

    /** The name the file itself gives this page, or "". */
    String own(int n) { return n < names.size() ? names.get(n).trim() : ""; }
    /** "Page 3", "Slide 3", or the name of a sheet or a chapter. */
    String name(int n) {
        String own = own(n); if (!own.isEmpty()) return own.length() > 60 ? own.substring(0, 59) + "…" : own;
        switch (unit) {
            case "slide": return Lang.t("Slide ", "Folie ") + (n + 1); case "sheet": return Lang.t("Sheet ", "Tabelle ") + (n + 1); case "chapter": return Lang.t("Chapter ", "Kapitel ") + (n + 1);
            case "part": return Lang.t("Section ", "Abschnitt ") + (n + 1); default: return Lang.t("Page ", "Seite ") + (n + 1);
        }
    }
    /** "12 pages", "1 slide". */
    String size() {
        boolean one = count == 1;
        switch (unit) {
            case "slide": return count + (one ? Lang.t(" slide", " Folie") : Lang.t(" slides", " Folien")); case "sheet": return count + (one ? Lang.t(" sheet", " Tabelle") : Lang.t(" sheets", " Tabellen"));
            case "chapter": return count + (one ? Lang.t(" chapter", " Kapitel") : Lang.t(" chapters", " Kapitel")); case "part": return count + (one ? Lang.t(" section", " Abschnitt") : Lang.t(" sections", " Abschnitte"));
            default: return count + (one ? Lang.t(" page", " Seite") : Lang.t(" pages", " Seiten"));
        }
    }

    // ------------------------------------------------------------------------------------------ what she wrote about it

    /** Summaries, answers and lists of what has to be done, the oldest first. */
    synchronized List<JSONObject> notes() { return new ArrayList<>(notes); }
    /** Keeps something Gen wrote about the document, or takes it away again. "id" tells the notes apart. */
    synchronized void note(JSONObject note, boolean gone) { hold(note, gone); try { fresh.add(new JSONObject().put(gone ? "gone" : "note", gone ? note.optLong("id") : note).toString()); } catch (JSONException e) { throw new IllegalArgumentException(e); } }
    private void hold(JSONObject note, boolean gone) { long id = note.optLong("id"); for (int i = notes.size() - 1; i >= 0; i--) if (notes.get(i).optLong("id") == id) notes.remove(i); if (!gone) notes.add(note); }

    // ------------------------------------------------------------------------------------------ saved

    /** Writes what is new at the end of the file. */
    void keep(File f, SealedRows.KeySource phone) throws IOException {
        synchronized (saving) {
            List<String> now; synchronized (this) { if (fresh.isEmpty()) return; now = new ArrayList<>(fresh); if (rows == null) rows = new SealedRows(f, MAGIC); } rows.add(phone, now); synchronized (this) { fresh.subList(0, now.size()).clear(); }
        }
    }
    private final Object saving = new Object();

    /** A document that was read before; null when there is none or it cannot be opened. */
    static PaperFile load(File f, SealedRows.KeySource phone) {
        final PaperFile[] p = {null}; SealedRows s = new SealedRows(f, MAGIC);
        boolean good = s.read(phone, (n, text) -> {
            try {
                JSONObject o = new JSONObject(text);
                if (n == 0) { if (o.optInt("v") != 1 || o.optJSONObject("about") == null) return false; p[0] = new PaperFile(o.optString("title"), o.getJSONObject("about")); p[0].fresh.clear(); return true; }
                PaperFile t = p[0]; synchronized (t) { int at = o.optInt("n", -1); if (o.has("note")) t.hold(o.getJSONObject("note"), false); else if (o.has("gone")) t.hold(new JSONObject().put("id", o.getLong("gone")), true); else if (at >= 0 && at < t.count) t.hold(at, o, text); } return true;
            } catch (JSONException e) { return false; }
        });
        if (!good || p[0] == null) return null; p[0].rows = s; return p[0];
    }

    // ------------------------------------------------------------------------------------------ as it is shown

    /**
     * A part of a page: 'h' a heading, 'p' words, 'i' a point of a list, 't' a table, 'e' what stands at the edge of the page. depth: of a heading or a point; 1 for a
     * table whose first row names the columns. box: its place on the page in thousandths, or null.
     */
    static final class Part {
        final int page, depth; final char kind; final String text, mark; final String[][] cells; final int[] box; private String plain;
        Part(int page, char kind, String text, String mark, int depth, String[][] cells, int[] box) { this.page = page; this.kind = kind; this.text = text; this.mark = mark; this.depth = depth; this.cells = cells; this.box = box; }
        /** The words as the search reads them; every letter stays at its place. */
        private String plain() { return plain == null ? plain = Transcript.plain(text) : plain; }
    }

    /** The parts of a page the core has put in order ("paper_view"). */
    static List<Part> parts(int page, JSONArray from) {
        List<Part> out = new ArrayList<>(); if (from == null) return out;
        for (int i = 0; i < from.length(); i++) {
            JSONObject o = from.optJSONObject(i); if (o == null) continue; String k = o.optString("k"); JSONArray x = o.optJSONArray("x"); int[] box = x == null || x.length() != 4 ? null : new int[]{x.optInt(0), x.optInt(1), x.optInt(2), x.optInt(3)};
            if (k.equals("t")) { String[][] cells = cells(o.optJSONArray("r")); if (cells.length > 0) out.add(new Part(page, 't', said(cells), "", o.optBoolean("head") ? 1 : 0, cells, box)); continue; }
            String text = o.optString("t").trim(); if (text.isEmpty()) continue; char kind = k.equals("h") || k.equals("i") || k.equals("e") ? k.charAt(0) : 'p';
            out.add(new Part(page, kind, text, kind == 'i' ? o.optString("m") : "", kind == 'h' || kind == 'i' ? o.optInt("d", 1) : 0, null, box));
        }
        return out;
    }
    /** The cells of a table; a cell in brackets repeats its neighbour and is left empty here. */
    private static String[][] cells(JSONArray rows) {
        if (rows == null) return new String[0][]; int wide = 0; for (int i = 0; i < rows.length(); i++) { JSONArray r = rows.optJSONArray(i); if (r != null) wide = Math.max(wide, r.length()); } if (wide == 0) return new String[0][];
        String[][] out = new String[rows.length()][wide];
        for (int i = 0; i < out.length; i++) { JSONArray r = rows.optJSONArray(i); for (int c = 0; c < wide; c++) { Object v = r == null || c >= r.length() ? "" : r.opt(c); out[i][c] = v instanceof JSONArray ? "" : v == null ? "" : String.valueOf(v).trim(); } }
        return out;
    }
    /** All cells as one text: tabs between the cells, a line for each row. The search looks through it. */
    private static String said(String[][] cells) { StringBuilder b = new StringBuilder(); for (int i = 0; i < cells.length; i++) { if (i > 0) b.append('\n'); for (int c = 0; c < cells[i].length; c++) b.append(c > 0 ? "\t" : "").append(cells[i][c].replace('\t', ' ').replace('\n', ' ')); } return b.toString(); }

    /** A place where the words of the search stand: number of the part, first letter, letter behind the last one. */
    static final class Hit { final int part, from, to; Hit(int part, int from, int to) { this.part = part; this.from = from; this.to = to; } }
    /** Finds the words as they are typed; small letters and letters without their marks find the others too ("uber" finds "Über"). A blank finds the end of a line as well. */
    static List<Hit> find(List<Part> parts, String asked) {
        String q = Transcript.plain(asked == null ? "" : asked.trim().replaceAll("\\s+", " ")); if (q.isEmpty()) return Collections.emptyList(); List<Hit> hits = new ArrayList<>();
        for (int i = 0; i < parts.size(); i++) { String t = parts.get(i).plain().replace('\n', ' ').replace('\t', ' ').replace('\u00a0', ' '); for (int at = 0; (at = t.indexOf(q, at)) >= 0; at += q.length()) hits.add(new Hit(i, at, at + q.length())); }
        return hits;
    }
    /** The place of a cell in the words of its table: {from, to}. */
    static int[] cell(Part table, int row, int column) {
        int at = 0; for (int r = 0; r <= row; r++) for (int c = 0; c < table.cells[r].length; c++) { int n = table.cells[r][c].length(); if (r == row && c == column) return new int[]{at, at + n}; at += n + 1; } return new int[]{0, 0};
    }
}
