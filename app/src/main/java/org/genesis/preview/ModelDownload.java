package org.genesis.preview;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URI;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * Model download (Update 30): only from Hugging Face over HTTPS, resumable, and accepted only when
 * the size and SHA-256 match the catalog entry exactly. Nothing about the owner is sent: the
 * request carries no cookies, tokens or identifiers beyond a generic user agent.
 */
final class ModelDownload {
    private ModelDownload() {}
    interface Opener { HttpURLConnection open(URI uri, long from) throws IOException; }
    interface Progress { void update(long done, long total); }
    /** Update 78: the line broke off, or the server is busy right now. The same may work a little later; every other fault would come again. */
    static final class Broken extends IOException { Broken(String why) { super(why); } }
    /** Update 78: how a load that nobody watches waits. */
    interface Way {
        /** The owner does not want it any more. */
        boolean stopped();
        /** There is no internet right now, or only one that costs data volume and the owner has not allowed that. */
        boolean closed();
        /** Comes back after so many seconds, when the way is open then, or at once when the load was stopped. */
        void rest(int seconds);
    }
    private static final int TRIES = 6;
    /** The same as {@link #fetch}, with patience: it waits while the way is closed, and when the line breaks off it goes on where it was. It gives up after some tries that brought nothing. */
    static String patiently(Way way, Opener opener, URI url, File part, long size, String sha256, long maxBytes, Progress progress) throws IOException {
        for (int failed = 0; ; ) {
            way.rest(failed == 0 ? 0 : Math.min(60, 3 << failed)); if (way.stopped()) throw new IOException("Download paused.");
            final long before = part.length(); final boolean[] shut = {false};
            try { return fetch(opener, url, part, size, sha256, maxBytes, () -> way.stopped() || (shut[0] = way.closed()), progress); }
            catch (IOException e) {
                if (way.stopped()) throw e; if (shut[0]) { failed = 0; continue; }
                failed = part.length() > before ? 1 : failed + 1; if (!(e instanceof Broken) || failed > TRIES) throw e;
            }
        }
    }

    static boolean allowedStart(URI u) {
        return u != null && "https".equals(u.getScheme()) && "huggingface.co".equals(lower(u.getHost())) && u.getUserInfo() == null
            && (u.getPort() == -1 || u.getPort() == 443) && u.getRawPath() != null && u.getRawPath().contains("/resolve/") && u.getRawQuery() == null && u.getRawFragment() == null;
    }

    /** Hugging Face serves files from its own CDN hosts after a redirect. */
    static boolean allowedRedirect(URI u) {
        if (u == null || !"https".equals(u.getScheme()) || u.getUserInfo() != null || (u.getPort() != -1 && u.getPort() != 443)) return false;
        String h = lower(u.getHost());
        return h.equals("huggingface.co") || h.endsWith(".huggingface.co") || h.equals("hf.co") || h.endsWith(".hf.co");
    }

    private static String lower(String s) { return s == null ? "" : s.toLowerCase(Locale.ROOT); }

    /** Start offset from "bytes a-b/total" when it continues exactly at {@code from} up to the end; else -1. */
    static long contentRangeStart(String header, long from, long size) {
        if (header == null) return -1;
        String h = header.trim();
        if (!h.startsWith("bytes ")) return -1;
        try {
            String[] parts = h.substring(6).split("/");
            if (parts.length != 2) return -1;
            String[] range = parts[0].split("-");
            if (range.length != 2) return -1;
            long a = Long.parseLong(range[0].trim()), b = Long.parseLong(range[1].trim()), total = Long.parseLong(parts[1].trim());
            return a == from && b == size - 1 && total == size ? a : -1;
        } catch (NumberFormatException e) { return -1; }
    }

    static String hex(byte[] bytes) { return ModelStore.hex(bytes); }

    /**
     * Download into {@code part}, resuming a previous partial file. Returns the verified SHA-256.
     * A wrong size or checksum deletes the partial file so the next attempt starts clean.
     */
    static String fetch(Opener opener, URI url, File part, long size, String sha256, BooleanSupplier cancelled, Progress progress) throws IOException {
        return fetch(opener, url, part, size, sha256, ModelStore.MAX_BYTES, cancelled, progress);
    }

    /** Picture models (Update 31) are larger than chat models; they pass their own size limit. */
    static final long PICTURE_MAX_BYTES = 8L * 1024 * 1024 * 1024;

    static String fetch(Opener opener, URI url, File part, long size, String sha256, long maxBytes, BooleanSupplier cancelled, Progress progress) throws IOException {
        if (!sha256.matches("[0-9a-f]{64}") || size < 1024 || size > maxBytes || maxBytes > PICTURE_MAX_BYTES) throw new IOException("Invalid catalog entry.");
        MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); } catch (Exception e) { throw new IOException("SHA-256 unavailable."); }
        if (part.length() > size) part.delete();
        long have = part.isFile() ? part.length() : 0;
        File dir = part.getAbsoluteFile().getParentFile();
        if (dir == null || (!dir.isDirectory() && !dir.mkdirs())) throw new IOException("Cannot create model folder.");
        if (dir.getUsableSpace() < (size - have) + ModelStore.RESERVE) throw new IOException("Not enough free storage for this model.");
        if (have > 0) {   // re-read what is already there so the final checksum covers the whole file
            try (InputStream in = new FileInputStream(part)) {
                byte[] buf = new byte[256 * 1024]; int n;
                while ((n = in.read(buf)) != -1) { if (cancelled.getAsBoolean()) throw new IOException("Download paused."); digest.update(buf, 0, n); }
            }
        }
        for (int attempt = 0; attempt < 2 && have < size; attempt++) {
            HttpURLConnection h = opener.open(url, have);
            try {
                int code = h.getResponseCode();
                boolean append;
                if (code == 206 && have > 0 && contentRangeStart(h.getHeaderField("Content-Range"), have, size) == have) append = true;
                else if (code == 200) {
                    long declared = h.getContentLengthLong();
                    if (declared >= 0 && declared != size) { part.delete(); throw new IOException("Model size on the server does not match the catalog."); }
                    append = false;
                } else if (code == 416 && have > 0) { part.delete(); have = 0; digest.reset(); continue; }
                else if (code == 408 || code == 429 || code >= 500) throw new Broken("Download failed (HTTP " + code + ").");
                else throw new IOException("Download failed (HTTP " + code + ").");
                if (!append) { digest.reset(); have = 0; }
                try (InputStream in = h.getInputStream(); FileOutputStream out = new FileOutputStream(part, append)) {
                    byte[] buf = new byte[256 * 1024]; int n; long lastReport = -1;
                    while ((n = read(in, buf)) != -1) {
                        if (cancelled.getAsBoolean()) { out.getFD().sync(); throw new IOException("Download paused. Start it again to continue."); }
                        if (have + n > size) { out.close(); part.delete(); throw new IOException("Server sent more data than expected."); }
                        out.write(buf, 0, n); digest.update(buf, 0, n); have += n;
                        if (progress != null && (have - lastReport >= 4L * 1024 * 1024 || have == size)) { progress.update(have, size); lastReport = have; }
                    }
                    out.getFD().sync();
                }
            } finally { h.disconnect(); }
        }
        if (have != size) throw new Broken("Download incomplete. Start it again to continue.");
        String got = hex(digest.digest());
        if (!got.equals(sha256)) { part.delete(); throw new IOException("Checksum mismatch: the file was discarded."); }
        return got;
    }

    /** A fault of the line, told apart from one of the storage. */
    private static int read(InputStream in, byte[] buf) throws IOException { try { return in.read(buf); } catch (IOException e) { throw new Broken("The connection broke off. Start it again to continue."); } }

    /** Production opener: HTTPS only, manual redirects limited to Hugging Face hosts. */
    static Opener https(BooleanSupplier cancelled) {
        return (uri, from) -> {
            URI u = uri; boolean first = true;
            for (int i = 0; i < 6; i++) {
                if (cancelled.getAsBoolean()) throw new IOException("Download paused.");
                if (first ? !allowedStart(u) : !allowedRedirect(u)) throw new IOException("Unexpected download location.");
                HttpURLConnection h = (HttpURLConnection) u.toURL().openConnection();
                h.setInstanceFollowRedirects(false); h.setConnectTimeout(20000); h.setReadTimeout(60000); h.setUseCaches(false);
                h.setRequestProperty("User-Agent", "GENESIS-Model-Manager"); h.setRequestProperty("Accept-Encoding", "identity");
                if (from > 0) h.setRequestProperty("Range", "bytes=" + from + "-");
                int code;
                try { code = h.getResponseCode(); } catch (IOException e) { h.disconnect(); throw new Broken("No connection to Hugging Face. Check the internet connection."); }
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) {
                    String next = h.getHeaderField("Location"); h.disconnect();
                    if (next == null) throw new IOException("Download redirect missing.");
                    try { u = u.resolve(next); } catch (IllegalArgumentException e) { throw new IOException("Invalid download redirect."); }
                    first = false; continue;
                }
                return h;
            }
            throw new IOException("Too many download redirects.");
        };
    }
}
