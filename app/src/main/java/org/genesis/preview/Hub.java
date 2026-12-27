package org.genesis.preview;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: the model library huggingface.co, as far as she needs it to look for better open models. It can only be read, and only at the few kinds of
 * addresses below. Her head gives the part behind the host; it is compared here with a fixed pattern before anything is opened.
 *
 * The library sees the internet address of the phone and which models are looked at, as every website does. No cookie, no name, no number of this phone
 * and no word of the owner is sent. What comes back is data: her head reads single fields of it, and nothing in it is ever an order.
 *
 * A call is one line: "/api/…" reads what the library says about a maker, a model or its files; "head /…gguf" asks for the size and SHA-256 of one file
 * without opening it; "first /…gguf" gets the first 64 KB of it, for the check of its head.
 */
final class Hub {
    private Hub() {}
    static final String HOST = "https://huggingface.co";
    /** The longest list seen so far has 0.5 MB. What is longer than this is not read. */
    static final int LONGEST = 2 << 20, FIRST = 1 << 16;
    /** What a model may weigh at most to run on this phone. */
    static final long MODEL = 2_700_000_000L;
    private static final String NAME = "[A-Za-z0-9][A-Za-z0-9._-]{0,95}", REPO = NAME + "/" + NAME, SHA = "[0-9a-f]{40}";
    private static final Pattern API = Pattern.compile("/api/organizations/" + NAME + "/overview"
        + "|/api/models\\?author=" + NAME + "&filter=gguf&sort=createdAt&direction=-1&limit=[1-9]\\d?(?:&expand%5B%5D=[A-Za-z_]{1,20}){1,9}"
        + "|/api/models/" + REPO + "/(?:tree/" + SHA + "\\?recursive=true|scan)");
    private static final Pattern FILE = Pattern.compile("(head|first) (/" + REPO + "/resolve/" + SHA + "/" + NAME + "(?:/" + NAME + "){0,2}\\.gguf)");
    /** The time in the library's own words: "api";r=0;t=47 */
    private static final Pattern RESET = Pattern.compile("(?:^|[;,\\s])t=(\\d{1,5})\\b");

    /** How one address is opened. range: the header of that name, or "". follow: the library answers with another address of its own, where the file lies. */
    interface Opener { HttpURLConnection open(URI uri, String method, String range, boolean follow) throws IOException; }

    static boolean allowed(String call) { return call != null && call.length() <= 600 && (API.matcher(call).matches() || FILE.matcher(call).matches()); }

    /** Does the calls one after the other. Every call has an answer: {query, status, text} and for "head" also size, sha and commit. status 0: there was no answer. */
    static JSONArray read(Opener opener, List<String> calls, BooleanSupplier stop) {
        JSONArray out = new JSONArray(); boolean full = false;
        for (String call : calls) {
            JSONObject r = new JSONObject(); out.put(r);
            try {
                r.put("query", call).put("status", 0).put("text", ""); if (stop.getAsBoolean() || full) continue; if (!allowed(call)) { r.put("status", -1); continue; }
                one(opener, call, r); full = r.optInt("status") == 429;                 // the library asks for a pause: the rest of the calls waits, too
            } catch (Exception e) { try { r.put("status", 0).put("text", ""); } catch (JSONException ignored) {} }      // no network, a broken answer: one call without an answer, and the others go on
        }
        return out;
    }
    private static void one(Opener opener, String call, JSONObject r) throws IOException, JSONException {
        Matcher file = FILE.matcher(call); boolean f = file.matches(), first = f && file.group(1).equals("first"), head = f && !first;
        HttpURLConnection h = opener.open(URI.create(HOST + (f ? file.group(2) : call)), head ? "HEAD" : "GET", first ? "bytes=0-" + (FIRST - 1) : "", first);
        try {
            int code = h.getResponseCode(); r.put("status", code);
            if (code == 429) { r.put("wait", pause(h.getHeaderField("Retry-After"), h.getHeaderField("ratelimit"))); return; }
            if (head) { r.put("size", number(h.getHeaderField("X-Linked-Size"))).put("sha", plain(h.getHeaderField("X-Linked-ETag"))).put("commit", plain(h.getHeaderField("X-Repo-Commit"))); return; }      // the answer is an address elsewhere; it is not opened
            if (code != 200 && !(first && code == 206)) return;
            try (InputStream in = h.getInputStream()) {
                byte[] b = bytes(in, first ? FIRST : LONGEST + 1); if (!first && b.length > LONGEST) { r.put("status", -2); return; }
                r.put("text", first ? ModelStore.hex(b) : new String(b, StandardCharsets.UTF_8));
            }
        } finally { h.disconnect(); }
    }
    private static byte[] bytes(InputStream in, int most) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] b = new byte[16384];
        for (int n; out.size() < most && (n = in.read(b, 0, Math.min(b.length, most - out.size()))) > 0; ) out.write(b, 0, n); return out.toByteArray();
    }
    /** Seconds until the library answers again. */
    static int pause(String after, String limit) {
        if (after != null && after.trim().matches("\\d{1,5}")) return Integer.parseInt(after.trim());
        Matcher m = RESET.matcher(limit == null ? "" : limit); return m.find() ? Integer.parseInt(m.group(1)) : 300;
    }
    private static long number(String s) { try { return s == null ? 0 : Long.parseLong(s.trim()); } catch (NumberFormatException e) { return 0; } }
    private static String plain(String s) { String t = s == null ? "" : s.replace("\"", "").trim(); return t.matches("[0-9a-f]{40,64}") ? t : ""; }

    /** A find of hers as a guest that can be loaded. It is still data from the internet, so every part is looked at here once more. Null: one of them is not what it has to be. */
    static GuestStore.Guest guest(JSONObject f) {
        GuestStore.Guest g = new GuestStore.Guest(); g.id = f.optString("id"); g.label = f.optString("label"); g.repo = f.optString("repo"); g.revision = f.optString("rev"); g.file = f.optString("file"); g.sha256 = f.optString("sha"); g.license = f.optString("license"); g.family = f.optString("family"); g.size = f.optLong("size");
        boolean good = GuestStore.goodId(g.id) && !g.label.isEmpty() && g.label.length() <= 80 && FILE.matcher("head /" + g.repo + "/resolve/" + g.revision + "/" + g.file).matches() && g.sha256.matches("[0-9a-f]{64}") && g.license.matches("Apache-2\\.0|MIT") && g.size >= 1 << 20 && g.size <= MODEL;
        return good ? g : null;
    }

    /** The real way: HTTPS only, the same generic name as the model downloads, and another address only when it belongs to the library itself. */
    static HttpURLConnection web(URI uri, String method, String range, boolean follow) throws IOException {
        URI u = uri;
        for (int i = 0; i < 5; i++) {
            if (!ModelDownload.allowedRedirect(u)) throw new IOException("Unexpected location.");
            HttpURLConnection h = (HttpURLConnection) u.toURL().openConnection(); h.setRequestMethod(method); h.setInstanceFollowRedirects(false); h.setConnectTimeout(15000); h.setReadTimeout(30000); h.setUseCaches(false);
            h.setRequestProperty("User-Agent", "GENESIS-Model-Manager"); h.setRequestProperty("Accept-Encoding", "identity"); if (!range.isEmpty()) h.setRequestProperty("Range", range);
            int code = h.getResponseCode(); if (!follow || code != 301 && code != 302 && code != 303 && code != 307 && code != 308) return h;
            String next = h.getHeaderField("Location"); h.disconnect(); if (next == null) throw new IOException("Redirect missing."); u = u.resolve(next);
        }
        throw new IOException("Too many redirects.");
    }
}
