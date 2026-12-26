package org.genesis.preview;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: what was said in a recording: words with their times, put together to lines. It grows while Gen listens, is saved after every piece, and can
 * be searched or written as text or subtitles. Pure Java, so it can be tested on a computer. One thread writes it, any thread may read it.
 */
final class Transcript {
    /** A word and its place in the recording in milliseconds. "sure" (0..100) tells how certain she was. The text begins with a blank where one belongs. */
    static final class Word {
        final int from, to, sure; final String text;
        Word(int from, int to, int sure, String text) { this.from = from; this.to = Math.max(from, to); this.sure = sure; this.text = text; }
    }
    /** One or a few sentences that belong together. */
    static final class Line {
        final List<Word> words = new ArrayList<>(); private String text = "";
        int from() { return words.get(0).from; }
        int to() { return words.get(words.size() - 1).to; }
        String text() { return text; }
        private void add(Word w) { words.add(w); text = words.size() == 1 ? w.text.trim() : text + w.text; }
        /** Where in the text the word with this number stands: {from, to}. */
        int[] place(int n) {
            int at = 0; for (int i = 0; i < n; i++) at += i == 0 ? words.get(0).text.trim().length() : words.get(i).text.length();
            String w = words.get(n).text; if (n == 0) return new int[]{0, w.trim().length()};
            int blank = 0; while (blank < w.length() && w.charAt(blank) == ' ') blank++; return new int[]{at + blank, at + w.length()};
        }
        /** The word that is heard at this time, or -1. */
        int at(int ms) { for (int i = 0; i < words.size(); i++) if (ms < words.get(i).to || i + 1 == words.size() || ms < words.get(i + 1).from) return ms >= words.get(i).from ? i : -1; return -1; }
    }

    final String title; final int length;                        // length of the recording in milliseconds, 0 = unknown
    private final List<Line> lines = new ArrayList<>();
    private int until; private boolean whole;
    /** How loud the recording is: one number from 0 to LEVELS for every STEP milliseconds. It draws the wave under the text. */
    static final int STEP = 256, LEVELS = 51;
    private byte[] loud = new byte[256]; private int louds, kept;           // how many are known · how many stand in the file
    private final List<JSONObject> notes = new ArrayList<>();

    Transcript(String title, int length) { this.title = title == null ? "" : title; this.length = Math.max(0, length); }

    /** How far she has listened, in milliseconds. */
    synchronized int until() { return until; }
    /** True when the whole recording was heard. */
    synchronized boolean whole() { return whole; }
    synchronized boolean empty() { return lines.isEmpty(); }
    synchronized List<Line> lines() { return new ArrayList<>(lines); }
    synchronized List<Word> words() { List<Word> all = new ArrayList<>(); for (Line l : lines) all.addAll(l.words); return all; }

    /** Adds what was heard in one piece. Returns the number of the first line that is new or has changed. */
    synchronized int add(List<Word> words, int until) {
        int changed = words.isEmpty() ? lines.size() : Math.max(0, lines.size() - 1); if (!words.isEmpty() && !lines.isEmpty() && breaks(lines.get(lines.size() - 1), words.get(0))) changed = lines.size();
        for (Word w : words) {
            if (w.text.trim().isEmpty()) continue;
            if (lines.isEmpty() || breaks(lines.get(lines.size() - 1), w)) lines.add(new Line());
            lines.get(lines.size() - 1).add(w);
        }
        this.until = Math.max(this.until, until); return changed;
    }
    synchronized void finish() { whole = true; until = Math.max(until, length); }
    /** How loud it is at this place, 0..LEVELS. */
    synchronized void loud(int place, int level) { if (place < 0 || place > 4_000_000) return; if (place >= loud.length) loud = java.util.Arrays.copyOf(loud, Math.max(place + 1, 2 * loud.length)); loud[place] = (byte) Math.max(loud[place], Math.min(LEVELS, level)); louds = Math.max(louds, place + 1); }
    synchronized byte[] loud() { return java.util.Arrays.copyOf(loud, louds); }

    /** What Gen wrote about the recording: summaries and answers, the oldest first. */
    synchronized List<JSONObject> notes() { return new ArrayList<>(notes); }

    // ------------------------------------------------------------------------------------------ lines

    /** A new line begins after a long pause, after a sentence when the line is long enough to read, and in a very long sentence at a comma. */
    private static boolean breaks(Line l, Word next) {
        Word last = l.words.get(l.words.size() - 1); int pause = next.from - last.to, size = l.text.length();
        if (pause >= 2500) return true;
        if (sentenceEnds(last.text, next.text)) return size >= 60 || pause >= 900;
        return size >= 260 && (endsWith(last.text, ",;:–") || pause >= 400) || size >= 400;
    }
    private static final String SHORT = " dr prof nr st mr mrs ms vs bzw ca usw etc z b d h u a o ä sog str tel max min inkl evtl ggf jan feb aug sept okt nov dez jr sr no ";
    /** True when a sentence ends between these words; "Dr. Weber", "z. B. heute" and "am 3. Mai" go on. */
    static boolean sentenceEnds(String word, String next) {
        String w = word.trim(); int n = w.length(); while (n > 0 && "\"'»«“”’)]".indexOf(w.charAt(n - 1)) >= 0) n--;
        if (n == 0) return false; char c = w.charAt(n - 1);
        if ("。！？".indexOf(c) >= 0) return true;
        if (".!?…".indexOf(c) < 0) return false;
        String after = next == null ? "" : next.trim(); int f = 0; while (f < after.length() && !Character.isLetterOrDigit(after.charAt(f))) f++;
        if (f < after.length() && Character.isLowerCase(after.charAt(f))) return false;
        if (c != '.') return true;
        String bare = w.substring(0, n - 1); int d = bare.lastIndexOf('.'); if (d >= 0) bare = bare.substring(d + 1);
        while (!bare.isEmpty() && !Character.isLetterOrDigit(bare.charAt(0))) bare = bare.substring(1);
        if (bare.isEmpty()) return true;
        if (bare.length() <= 2 && Character.isDigit(bare.charAt(0)) && Character.isDigit(bare.charAt(bare.length() - 1))) return false;      // "am 3. Mai", "der 20. Juli"
        return !SHORT.contains(" " + bare.toLowerCase(Locale.ROOT) + " ");
    }
    private static boolean endsWith(String word, String signs) { String w = word.trim(); return !w.isEmpty() && signs.indexOf(w.charAt(w.length() - 1)) >= 0; }

    // ------------------------------------------------------------------------------------------ search

    /** A place where the words of the search stand: line, first letter, letter behind the last one. */
    static final class Hit { final int line, from, to; Hit(int line, int from, int to) { this.line = line; this.from = from; this.to = to; } }
    /** Finds the words as they are typed; small letters and letters without their marks find the others too ("uber" finds "Über"). */
    List<Hit> find(String asked) {
        List<Hit> hits = new ArrayList<>(); String q = plain(asked == null ? "" : asked.trim().replaceAll("\\s+", " ")); if (q.isEmpty()) return hits; List<Line> all = lines();
        for (int i = 0; i < all.size(); i++) { String t = plain(all.get(i).text()); for (int at = 0; (at = t.indexOf(q, at)) >= 0; at += q.length()) hits.add(new Hit(i, at, at + q.length())); }
        return hits;
    }
    /** Every letter stays one letter, so a place in the result is the same place in the text. */
    static String plain(String s) {
        char[] c = s.toCharArray();
        for (int i = 0; i < c.length; i++) { if (c[i] >= 128 && Character.isLetter(c[i])) { String d = java.text.Normalizer.normalize(String.valueOf(c[i]), java.text.Normalizer.Form.NFD); if (!d.isEmpty() && d.charAt(0) < 128) c[i] = d.charAt(0); } c[i] = c[i] == '’' ? '\'' : Character.toLowerCase(c[i]); }
        return new String(c);
    }

    // ------------------------------------------------------------------------------------------ as a file

    /** 1:02:45, or 2:45 in a recording under an hour. */
    static String clock(int ms) { int s = Math.max(0, ms) / 1000; return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60); }

    /** The text to read; with the time before every line when wanted. */
    String text(boolean times) {
        StringBuilder b = new StringBuilder(); for (Line l : lines()) { if (b.length() > 0) b.append(times ? "\n" : "\n\n"); if (times) b.append('[').append(clock(l.from())).append("] "); b.append(l.text()); }
        return b.toString();
    }

    /** One subtitle: at most two rows. */
    static final class Cue { final int from, to; final String text; Cue(int from, int to, String text) { this.from = from; this.to = to; this.text = text; } }
    private static final int ROW = 42, LONGEST = 6500, SHORTEST = 1000, BETWEEN = 80;

    /**
     * Subtitles as they are usually made: at most two rows of 42 letters and six and a half seconds. A new one begins after a sentence, at a pause,
     * or where a comma stands; it stays for at least one second when the next one leaves room for that.
     */
    List<Cue> cues() {
        List<Word> all = words(); List<Cue> out = new ArrayList<>(); int i = 0;
        while (i < all.size()) {
            int end = i, good = -1; StringBuilder b = new StringBuilder(all.get(i).text.trim());
            while (end + 1 < all.size()) {
                Word w = all.get(end), n = all.get(end + 1); int pause = n.from - w.to;
                if (pause >= 700 || sentenceEnds(w.text, n.text) && (b.length() >= 20 || pause >= 300)) { good = -1; break; }
                if ((b.length() + n.text.length() > 2 * ROW || rows(b + n.text) == null || n.to - all.get(i).from > LONGEST)) break;
                if (endsWith(w.text, ",;:–") && b.length() >= 30 || pause >= 250 && b.length() >= 20) good = end;
                b.append(n.text); end++;
                if (end + 1 == all.size()) good = -1;
            }
            if (good > i && good < end) end = good;
            b.setLength(0); for (int k = i; k <= end; k++) b.append(k == i ? all.get(k).text.trim() : all.get(k).text);
            int from = all.get(i).from, to = Math.max(all.get(end).to, from + SHORTEST); if (end + 1 < all.size()) to = Math.max(from + 1, Math.min(to, all.get(end + 1).from - BETWEEN));
            String r = rows(b.toString()); out.add(new Cue(from, to, r == null ? b.toString() : r)); i = end + 1;
        }
        return out;
    }
    /** The text in one row or in two rows of about the same length, or null when it does not fit. */
    static String rows(String t) {
        if (t.length() <= ROW) return t; int at = -1, worst = Integer.MAX_VALUE;
        for (int i = t.indexOf(' '); i >= 0; i = t.indexOf(' ', i + 1)) {
            int a = i, b = t.length() - i - 1; if (a > ROW || b > ROW) continue;
            int bad = Math.abs(a - b) - (",.;:!?".indexOf(t.charAt(i - 1 < 0 ? 0 : i - 1)) >= 0 ? 12 : 0); if (bad < worst) { worst = bad; at = i; }
        }
        return at < 0 ? null : t.substring(0, at) + "\n" + t.substring(at + 1);
    }
    private static String stamp(int ms, char point) { return String.format(Locale.ROOT, "%02d:%02d:%02d%c%03d", ms / 3600000, ms / 60000 % 60, ms / 1000 % 60, point, ms % 1000); }
    String srt() { StringBuilder b = new StringBuilder(); int n = 0; for (Cue c : cues()) b.append(++n).append('\n').append(stamp(c.from, ',')).append(" --> ").append(stamp(c.to, ',')).append('\n').append(c.text).append("\n\n"); return b.toString(); }
    String vtt() {
        StringBuilder b = new StringBuilder("WEBVTT\n\n");
        for (Cue c : cues()) b.append(stamp(c.from, '.')).append(" --> ").append(stamp(c.to, '.')).append('\n').append(c.text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")).append("\n\n");
        return b.toString();
    }

    // ------------------------------------------------------------------------------------------ saved

    /**
     * What people said is private, so the file is sealed like the creations of the owner: the key of the phone opens the small key of this one file, and
     * that key opens every row (AES-256-GCM). The number of a row is part of its seal, so no row can be exchanged, moved or left out in the middle.
     */
    private static final byte[] MAGIC = "GHEARD-1".getBytes(StandardCharsets.US_ASCII);
    private static final int MOST_ROW = 4 << 20;
    private SecretKey key; private long end; private int count;      // key of the file · where its last complete row ends · how many rows it has

    private static byte[] seal(SecretKey k, byte[] plain, String place) throws IOException {
        try { Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, k); c.updateAAD(place.getBytes(StandardCharsets.US_ASCII)); byte[] iv = c.getIV(), body = c.doFinal(plain); if (iv == null || iv.length != 12) throw new IOException("Unexpected IV.");
            return ByteBuffer.allocate(4 + 12 + body.length).putInt(body.length).put(iv).put(body).array(); }
        catch (GeneralSecurityException e) { throw new IOException("Encryption failed."); }
    }
    private static byte[] unseal(SecretKey k, DataInputStream in, String place) throws IOException {
        int n = in.readInt(); if (n < 16 || n > MOST_ROW) throw new IOException("Damaged."); byte[] iv = new byte[12], body = new byte[n]; in.readFully(iv); in.readFully(body);
        try { Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(128, iv)); c.updateAAD(place.getBytes(StandardCharsets.US_ASCII)); return c.doFinal(body); }
        catch (GeneralSecurityException e) { throw new IOException("Damaged."); }
    }

    /**
     * Adds one piece at the end of the file; words == null writes that the whole recording was heard. What stands there already is never written again, so a
     * full memory or an empty battery can cost only the last piece. A transcript that was not read from this file begins the file anew.
     * @param phone the key of the phone, asked for only when the file is new
     */
    void keep(File f, KeySource phone, List<Word> words, int until) throws IOException {
        try {
            JSONObject r = new JSONObject(); if (words == null) r.put("end", true); else { JSONArray a = new JSONArray(); for (Word w : words) a.put(new JSONArray().put(w.from).put(w.to).put(w.sure).put(w.text)); r.put("u", until).put("w", a); }
            synchronized (this) { int to = words == null ? louds : Math.min(louds, until / STEP); if (to > kept) { StringBuilder b = new StringBuilder(); for (int i = kept; i < to; i++) b.append(SIGNS.charAt(loud[i])); r.put("l", b.toString()).put("a", kept); kept = to; } }
            keep(f, phone, r);
        } catch (JSONException e) { throw new IOException(e); }
    }
    private static final String SIGNS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz";
    /** Keeps something Gen wrote about the recording, or takes it away again (gone = true). "id" tells the notes apart. */
    void note(File f, KeySource phone, JSONObject note, boolean gone) throws IOException { note(note, gone); try { keep(f, phone, new JSONObject().put(gone ? "gone" : "note", gone ? note.optLong("id") : note)); } catch (JSONException e) { throw new IOException(e); } }
    private synchronized void note(JSONObject note, boolean gone) { long id = note.optLong("id"); for (int i = notes.size() - 1; i >= 0; i--) if (notes.get(i).optLong("id") == id) notes.remove(i); if (!gone) notes.add(note); }

    private synchronized void keep(File f, KeySource phone, JSONObject r) throws IOException {
        File dir = f.getParentFile(); if (dir != null && !dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create the folder.");
        try (RandomAccessFile o = new RandomAccessFile(f, "rw")) {
            if (key == null) {
                byte[] own = new byte[32]; new SecureRandom().nextBytes(own); byte[] first = seal(phone.key(), own, "key"); key = new SecretKeySpec(own, "AES"); o.setLength(0); o.write(MAGIC); o.write(first); end = o.getFilePointer(); count = 0;
                row(o, new JSONObject().put("v", 1).put("title", title).put("ms", length));
            }
            row(o, r); o.getFD().sync();
        } catch (JSONException e) { throw new IOException(e); }
    }
    private void row(RandomAccessFile o, JSONObject r) throws IOException { o.setLength(end); o.seek(end); o.write(seal(key, r.toString().getBytes(StandardCharsets.UTF_8), "row " + count)); end = o.getFilePointer(); count++; }

    interface KeySource { SecretKey key() throws IOException; }
    /** Reads a saved transcript; null when there is none or it cannot be opened. A last row that was not written completely is left out. */
    static Transcript load(File f, KeySource phone) {
        if (!f.isFile() || f.length() > 64L * 1024 * 1024) return null; Transcript t = null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(f), 1 << 16))) {
            byte[] magic = new byte[MAGIC.length]; in.readFully(magic); if (!java.util.Arrays.equals(magic, MAGIC)) return null;
            byte[] own = unseal(phone.key(), in, "key"); SecretKey key = new SecretKeySpec(own, "AES"); long at = MAGIC.length + 4 + 12 + own.length + 16;
            for (int n = 0; ; n++) {
                byte[] plain = unseal(key, in, "row " + n); JSONObject o = new JSONObject(new String(plain, StandardCharsets.UTF_8)); at += 4 + 12 + plain.length + 16;
                if (t == null) { if (o.optInt("v") != 1) return null; t = new Transcript(o.optString("title"), o.optInt("ms")); t.key = key; }
                else if (o.has("note")) t.note(o.getJSONObject("note"), false);
                else if (o.has("gone")) t.note(new JSONObject().put("id", o.getLong("gone")), true);
                else {
                    String l = o.optString("l"); for (int i = 0, a = o.optInt("a"); i < l.length(); i++) t.loud(a + i, Math.max(0, SIGNS.indexOf(l.charAt(i)))); t.kept = t.louds;
                    if (o.optBoolean("end")) t.finish(); else { List<Word> words = new ArrayList<>(); JSONArray a = o.getJSONArray("w"); for (int i = 0; i < a.length(); i++) { JSONArray w = a.getJSONArray(i); words.add(new Word(w.getInt(0), w.getInt(1), w.getInt(2), w.getString(3))); } t.add(words, o.getInt("u")); } }
                t.end = at; t.count = n + 1;
            }
        } catch (IOException | JSONException e) { return t; }      // the end of the file, or a row that is not complete
    }
}
