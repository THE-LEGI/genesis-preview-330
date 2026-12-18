package org.genesis.preview;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.RandomAccessFile;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Update 41: a small local error log. It holds what went wrong (errors shown, crashes, failed downloads, self-test
 * results) with time and version, and never chat text, links the owner typed, or page content. It stays on the
 * phone until the owner shares it.
 */
final class DiagLog {
    private DiagLog() {}
    static final int MAX_BYTES = 200 * 1024, LINE = 400;
    private static volatile File file;
    private static volatile String version = "?";
    private static final Object LOCK = new Object();

    static void start(File dir, String appVersion) { file = new File(dir, "diagnostics.log"); version = appVersion == null ? "?" : appVersion; }

    /** Addresses are shortened to their site, so the log never carries a full link. */
    static String tidy(String message) {
        if (message == null) return "";
        String m = message.replaceAll("https?://([^/\\s?#]+)[^\\s]*", "[$1]").replaceAll("[\\r\\n\\t]+", " ").trim();
        return m.length() > LINE ? m.substring(0, LINE) + "…" : m;
    }

    static void add(String kind, String message) {
        File f = file; if (f == null) return;
        String line = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(new Date()) + " v" + version + " " + (kind == null ? "note" : kind) + ": " + tidy(message) + "\n";
        synchronized (LOCK) {
            try {
                if (f.length() > MAX_BYTES) trim(f);
                try (FileOutputStream out = new FileOutputStream(f, true)) { out.write(line.getBytes(StandardCharsets.UTF_8)); }
            } catch (IOException | RuntimeException ignored) {}
        }
    }

    /** A crash: the kind of error and where in GENESIS it happened; no message text of the exception's data. */
    static void crash(String where, Throwable t) {
        if (t == null) return;
        StringWriter w = new StringWriter(); t.printStackTrace(new PrintWriter(w));
        StringBuilder own = new StringBuilder(t.getClass().getName());
        int kept = 0;
        for (String l : w.toString().split("\n")) { l = l.trim(); if (l.startsWith("at org.genesis.") && kept++ < 6) own.append(" | ").append(l.substring(3)); else if (l.startsWith("Caused by:")) own.append(" | ").append(l.split(":")[0]).append(": ").append(l.split(":").length > 1 ? l.split(":")[1].trim() : ""); }
        add("crash " + where, own.toString());
    }

    /** Keeps the newer half when the log is full. */
    private static void trim(File f) throws IOException {
        byte[] keep;
        try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
            long from = Math.max(0, r.length() - MAX_BYTES / 2); r.seek(from);
            keep = new byte[(int) (r.length() - from)]; r.readFully(keep);
        }
        int cut = 0; while (cut < keep.length && keep[cut] != '\n') cut++;
        try (FileOutputStream out = new FileOutputStream(f, false)) { if (cut + 1 < keep.length) out.write(keep, cut + 1, keep.length - cut - 1); }
    }

    static String read() {
        File f = file; if (f == null || !f.isFile()) return "";
        synchronized (LOCK) {
            try (RandomAccessFile r = new RandomAccessFile(f, "r")) { byte[] b = new byte[(int) Math.min(r.length(), MAX_BYTES + 4096)]; r.readFully(b); return new String(b, StandardCharsets.UTF_8); }
            catch (IOException | RuntimeException e) { return ""; }
        }
    }

    static void clear() { File f = file; if (f != null) synchronized (LOCK) { f.delete(); } }
}
