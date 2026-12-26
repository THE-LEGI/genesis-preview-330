package org.genesis.preview;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Update 78: exact live data. Python (native_live) understands the question, names the addresses and reads the answers; this class only opens
 * them: HTTPS, the fixed hosts below, no cookies, no login, a size limit, short waiting times and two tries. Nothing is sent but the address.
 * No Android classes here, so that a test on the computer can check all of it. The switch of the owner lies in {@link LiveScreen}.
 */
final class LiveData {
    private LiveData() {}

    /** Every service and why she asks it. native_live.HOSTS is the same list; a test compares both. Any other address is refused. */
    static final Set<String> HOSTS = new HashSet<>(Arrays.asList(
        "geocoding-api.open-meteo.com",       // finds a place by its name
        "api.open-meteo.com",                 // weather now, by hour and by day
        "air-quality-api.open-meteo.com",     // air and pollen
        "api.frankfurter.dev",                // reference rates of central banks
        "api.coinbase.com",                   // price of Bitcoin and other coins
        "openholidaysapi.org",                // public and school holidays
        "api.openligadb.de",                  // matches and tables of the German football leagues
        "www.tagesschau.de",                  // news in German
        "rss.dw.com",                         // news in German and English
        "feeds.bbci.co.uk",                   // news in English
        "www.heise.de",                       // news about technology
        "world.openfoodfacts.org",            // what is in food
        "earthquake.usgs.gov"));              // earthquakes

    interface Core { JSONObject call(String command, JSONObject data) throws Exception; }
    interface Door { HttpURLConnection open(URL url) throws IOException; }

    private static final int CONNECT = 5000, READ = 8000, ROUND = 18000, MOST = 4 << 20;
    /** Replaced by the test, which has a server of its own. */
    static Door door = url -> (HttpURLConnection) url.openConnection();
    /** At most six lines at once; they end by themselves when nothing was asked for a while. */
    private static final ThreadPoolExecutor LINES = new ThreadPoolExecutor(6, 6, 20, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> { Thread t = new Thread(r, "live-data"); t.setDaemon(true); return t; });
    static { LINES.allowCoreThreadTimeOut(true); }
    private static final Map<String, Kept> KEPT = new LinkedHashMap<>();
    private static JSONObject card; private static String cardFor = "";

    private static final class Kept { final String body; final long until; Kept(String body, long until) { this.body = body; this.until = until; } }
    /** The service said no; asking again at once would not help. */
    static final class Refused extends IOException { Refused(String why) { super(why); } }

    /** Would a live service answer this message? Python has the rules; nothing is opened and nothing changed. */
    static boolean wants(Core core, String text) {
        try { return core.call("live_ask", new JSONObject().put("text", text).put("online", true).put("look", true)).optBoolean("wanted"); }
        catch (Exception problem) { return false; }
    }

    /**
     * The exact answer to a live question, or null when it is none. asking runs once, before the first address is opened.
     * A service that is silent leads to an answer that says so ("failed"), never to an invented number.
     */
    static JSONObject answer(Core core, String text, boolean online, BooleanSupplier stopped, Runnable asking) throws Exception {
        synchronized (LiveData.class) { card = null; cardFor = ""; }
        JSONObject out = core.call("live_ask", new JSONObject().put("text", text).put("online", online)), got = new JSONObject();
        for (int round = 0; out.optJSONArray("requests") != null && round < 4; round++) {
            if (stopped.getAsBoolean()) return new JSONObject().put("error", "Cancelled.");
            if (round == 0 && asking != null) asking.run();
            open(out.getJSONArray("requests"), got, stopped);
            if (stopped.getAsBoolean()) return new JSONObject().put("error", "Cancelled.");
            out = core.call("live_next", new JSONObject().put("job", out.getJSONObject("job")).put("got", got));
        }
        if (out.optString("answer").isEmpty()) return null;
        synchronized (LiveData.class) { card = out.optJSONObject("card"); cardFor = card == null ? "" : text; }
        return out;
    }

    /** The values of the card for the message that was answered last, or null. */
    static synchronized JSONObject card(String text) { return text != null && text.equals(cardFor) ? card : null; }
    static void forget() { synchronized (KEPT) { KEPT.clear(); } synchronized (LiveData.class) { card = null; cardFor = ""; } }

    /** Opens several addresses side by side; what does not answer in time stays empty (null). */
    private static void open(JSONArray requests, JSONObject got, BooleanSupplier stopped) throws JSONException {
        int n = Math.min(12, requests.length()); Future<?>[] running = new Future<?>[n]; String[] names = new String[n]; long until = now() + ROUND;
        for (int i = 0; i < n; i++) {
            JSONObject r = requests.getJSONObject(i); String url = r.getString("url"); int keep = Math.max(0, Math.min(86400, r.optInt("keep"))); names[i] = r.getString("name");
            running[i] = LINES.submit(() -> read(url, keep));
        }
        for (int i = 0; i < n; i++) {
            Object body = JSONObject.NULL;
            while (body == JSONObject.NULL && now() < until && !stopped.getAsBoolean())
                try { body = running[i].get(Math.min(150, Math.max(1, until - now())), TimeUnit.MILLISECONDS); if (body == null) body = JSONObject.NULL; break; }
                catch (TimeoutException wait) { /* look at Stop, then wait on */ }
                catch (InterruptedException stop) { Thread.currentThread().interrupt(); break; }
                catch (java.util.concurrent.ExecutionException silent) { break; }
            running[i].cancel(true); got.put(names[i], body);
        }
    }

    /** One address: from memory for some minutes, else from the service, with a second try when the line broke. */
    static String read(String address, int keep) throws IOException {
        synchronized (KEPT) { Kept k = KEPT.get(address); if (k != null) { if (now() < k.until) return k.body; KEPT.remove(address); } }
        String body = null;
        for (int turn = 0; body == null; turn++)
            try { body = fetch(address); }
            catch (Refused no) { throw no; }
            catch (IOException broken) { if (turn > 0) throw broken; pause(700); }
        if (keep > 0) synchronized (KEPT) {
            KEPT.put(address, new Kept(body, now() + keep * 1000L)); long size = 0;
            for (Kept k : KEPT.values()) size += k.body.length();
            for (java.util.Iterator<Kept> i = KEPT.values().iterator(); i.hasNext() && (KEPT.size() > 40 || size > 6 << 20); ) { size -= i.next().body.length(); i.remove(); }
        }
        return body;
    }

    private static String fetch(String address) throws IOException {
        URL url = new URL(address); long until = now() + READ + CONNECT;
        for (int hop = 0; hop < 3; hop++) {
            if (!"https".equals(url.getProtocol()) || !HOSTS.contains(url.getHost()) || url.getPort() != -1 || url.getUserInfo() != null) throw new Refused("Not a known service.");
            HttpURLConnection c = door.open(url);
            try {
                c.setInstanceFollowRedirects(false); c.setConnectTimeout(CONNECT); c.setReadTimeout(READ); c.setUseCaches(false);
                c.setRequestProperty("User-Agent", "LiveData/1.0 (Android; private use)"); c.setRequestProperty("Accept", "application/json, application/rss+xml, application/atom+xml, text/xml, */*;q=0.5");
                int code = c.getResponseCode();
                if (code == 301 || code == 302 || code == 303 || code == 307 || code == 308) { String to = c.getHeaderField("Location"); if (to == null) throw new Refused("HTTP " + code); url = new URL(url, to); continue; }
                String type = String.valueOf(c.getContentType()).toLowerCase(Locale.ROOT);
                // "Product not found" comes as 404 with an answer in JSON; the reader understands it.
                if (code == 404 && type.contains("json") && c.getErrorStream() != null) return text(c.getErrorStream(), type, until);
                if (code >= 400 && code < 500) throw new Refused("HTTP " + code);
                if (code != 200) throw new IOException("HTTP " + code);
                return text(c.getInputStream(), type, until);
            } finally { c.disconnect(); }
        }
        throw new Refused("Too many redirects.");
    }

    private static final Pattern CHARSET = Pattern.compile("charset=\"?([\\w-]{3,20})"), XML = Pattern.compile("^\\s*<\\?xml[^>]{0,120}encoding=[\"']([\\w-]{3,20})");
    private static String text(InputStream in, String type, long until) throws IOException {
        ByteArrayOutputStream all = new ByteArrayOutputStream(); byte[] part = new byte[16384];
        for (int n; (n = in.read(part)) >= 0; ) {
            all.write(part, 0, n);
            if (all.size() > MOST) throw new Refused("The answer is too long.");
            if (now() > until) throw new Refused("The answer comes too slowly.");
            if (Thread.interrupted()) throw new Refused("Stopped.");
        }
        byte[] bytes = all.toByteArray(); Charset set = StandardCharsets.UTF_8;
        Matcher named = CHARSET.matcher(type);
        if (!named.find()) named = XML.matcher(new String(bytes, 0, Math.min(200, bytes.length), StandardCharsets.ISO_8859_1));
        else named.reset();
        if (named.find()) try { set = Charset.forName(named.group(1)); } catch (IllegalArgumentException unknown) { /* then it is read as UTF-8 */ }
        return new String(bytes, set);
    }

    private static long now() { return System.nanoTime() / 1000000L; }
    private static void pause(long millis) { try { Thread.sleep(millis); } catch (InterruptedException stop) { Thread.currentThread().interrupt(); } }
}
