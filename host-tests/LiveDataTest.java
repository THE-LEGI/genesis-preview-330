package org.genesis.preview;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/** Update 78: the reader for live data, against a small server on this computer that breaks, waits, forwards and sends too much. */
public final class LiveDataTest {
    private static int passed;
    private static final List<String> ASKED = Collections.synchronizedList(new ArrayList<>());
    private static final AtomicInteger SHAKY = new AtomicInteger();
    private static volatile String agent = "", cookie = "";

    private static void ok(boolean value, String label) { if (!value) throw new AssertionError(label); passed++; }

    private static void send(HttpExchange x, int code, String type, byte[] body) throws java.io.IOException {
        x.getResponseHeaders().set("Content-Type", type); x.sendResponseHeaders(code, body.length == 0 ? -1 : body.length); if (body.length > 0) try (OutputStream o = x.getResponseBody()) { o.write(body); } x.close();
    }

    private static HttpServer server() throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); s.setExecutor(Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; }));
        s.createContext("/", x -> {
            String path = x.getRequestURI().toString(); ASKED.add(path); agent = String.valueOf(x.getRequestHeaders().getFirst("User-Agent")); cookie = String.valueOf(x.getRequestHeaders().getFirst("Cookie"));
            x.getResponseHeaders().add("Set-Cookie", "spy=1; Path=/");
            byte[] none = new byte[0];
            if (path.startsWith("/good")) send(x, 200, "application/json; charset=utf-8", "{\"name\":\"Köln\"}".getBytes(StandardCharsets.UTF_8));
            else if (path.startsWith("/latin")) send(x, 200, "text/xml", "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><a>Köln</a>".getBytes(StandardCharsets.ISO_8859_1));
            else if (path.startsWith("/header")) send(x, 200, "text/xml; charset=ISO-8859-1", "<a>Köln</a>".getBytes(StandardCharsets.ISO_8859_1));
            else if (path.startsWith("/shaky")) { if (SHAKY.incrementAndGet() % 2 == 1) send(x, 503, "text/html", "busy".getBytes()); else send(x, 200, "application/json", "[1]".getBytes()); }
            else if (path.startsWith("/dead")) send(x, 500, "text/html", "x".getBytes());
            else if (path.startsWith("/many")) send(x, 429, "text/html", "slow down".getBytes());
            else if (path.startsWith("/none")) send(x, 404, "application/json", "{\"status\":0}".getBytes());
            else if (path.startsWith("/gone")) send(x, 404, "text/html", "<html>".getBytes());
            else if (path.startsWith("/moved")) { x.getResponseHeaders().set("Location", "/good?moved"); send(x, 301, "text/html", none); }
            else if (path.startsWith("/away")) { x.getResponseHeaders().set("Location", "https://evil.example/x"); send(x, 302, "text/html", none); }
            else if (path.startsWith("/plain")) { x.getResponseHeaders().set("Location", "http://api.open-meteo.com/x"); send(x, 302, "text/html", none); }
            else if (path.startsWith("/round")) { x.getResponseHeaders().set("Location", "/round"); send(x, 302, "text/html", none); }
            else if (path.startsWith("/big")) send(x, 200, "application/json", new byte[(4 << 20) + 5]);
            else if (path.startsWith("/slow")) { try { Thread.sleep(1500); } catch (InterruptedException ignored) {} send(x, 200, "application/json", "{}".getBytes()); }
            else send(x, 404, "text/html", none);
        });
        s.start(); return s;
    }

    private static String refused(String url) {
        try { LiveData.read(url, 0); return "answered"; } catch (LiveData.Refused no) { return "refused"; } catch (java.io.IOException broken) { return "broken"; }
    }

    private static JSONObject ask(String name, String path, int keep) throws Exception { return new JSONObject().put("name", name).put("url", "https://api.open-meteo.com" + path).put("keep", keep); }

    public static void main(String[] args) throws Exception {
        HttpServer server = server(); int port = server.getAddress().getPort(); String base = "https://api.open-meteo.com";
        final List<String> opened = Collections.synchronizedList(new ArrayList<>());
        LiveData.door = url -> { opened.add(url.toString()); return (HttpURLConnection) new URL("http://127.0.0.1:" + port + url.getFile()).openConnection(); };

        ok(LiveData.read(base + "/good", 0).equals("{\"name\":\"Köln\"}"), "a plain answer");
        ok(agent.equals("GENESIS/78 (Android; private use)") && !agent.contains("@"), "the name of the app, no address of a person");
        LiveData.read(base + "/good", 0); ok(cookie.equals("null"), "no cookie goes back");
        ok(LiveData.read(base + "/latin", 0).contains("Köln") && LiveData.read(base + "/header", 0).contains("Köln"), "other alphabets of bytes");
        ok(LiveData.read(base + "/moved", 0).contains("Köln"), "a move on the same service");
        for (String bad : new String[]{"/away", "/plain", "/round", "/many", "/gone", "/big"}) ok(refused(base + bad).equals("refused"), "refused: " + bad);
        for (String bad : new String[]{"http://api.open-meteo.com/good", "https://evil.example/good", "https://api.open-meteo.com:8443/good", "https://me@api.open-meteo.com/good", "https://api.open-meteo.com.evil.example/good", "ftp://api.open-meteo.com/good"}) {
            int before = opened.size(); ok(refused(bad).equals("refused") && opened.size() == before, "never opened: " + bad);
        }
        ok(LiveData.read(base + "/none", 0).equals("{\"status\":0}"), "404 with an answer in JSON is an answer");
        ok(LiveData.read(base + "/shaky", 0).equals("[1]"), "the second try helps");
        int before = ASKED.size(); ok(refused(base + "/dead").equals("broken") && ASKED.size() == before + 2, "two tries, then it is over");
        before = ASKED.size(); LiveData.read(base + "/good?a", 60); LiveData.read(base + "/good?a", 60); ok(ASKED.size() == before + 1, "kept for a while");
        LiveData.forget(); LiveData.read(base + "/good?a", 60); ok(ASKED.size() == before + 2, "forgotten");

        // The whole way with a core that asks in two rounds.
        final List<String> calls = new ArrayList<>(); final JSONObject[] seen = {null}; final int[] asking = {0};
        LiveData.Core core = (command, data) -> {
            calls.add(command);
            if (command.equals("live_ask")) return !data.getString("text").startsWith("Wetter") ? new JSONObject().put("wanted", false) : new JSONObject().put("job", new JSONObject().put("kind", "x")).put("requests", new JSONArray().put(ask("place", "/good", 60)));
            seen[0] = new JSONObject(data.getJSONObject("got").toString());
            if (!seen[0].has("a")) return new JSONObject().put("job", data.getJSONObject("job")).put("requests", new JSONArray().put(ask("a", "/shaky", 0)).put(ask("b", "/gone", 0)).put(ask("c", "/slow?1", 0)).put(ask("d", "/slow?2", 0)).put(ask("e", "/slow?3", 0)));
            return new JSONObject().put("answer", "11 °C").put("card", new JSONObject().put("kind", "weather"));
        };
        long begin = System.nanoTime(); JSONObject out = LiveData.answer(core, "Wetter in Köln", true, () -> false, () -> asking[0]++); long took = (System.nanoTime() - begin) / 1000000L;
        ok(out.getString("answer").equals("11 °C") && calls.toString().equals("[live_ask, live_next, live_next]") && asking[0] == 1, "two rounds: " + calls);
        ok(seen[0].getString("place").contains("Köln") && seen[0].getString("a").equals("[1]") && seen[0].isNull("b") && seen[0].getString("c").equals("{}"), "what each address said: " + seen[0]);
        ok(took < 3500, "side by side, not one after the other: " + took + " ms");
        ok(LiveData.card("Wetter in Köln") != null && LiveData.card("Hallo") == null && LiveData.card(null) == null, "the card belongs to its question");
        ok(LiveData.answer(core, "Hallo", true, () -> false, null) == null && LiveData.card("Wetter in Köln") == null, "no live question: nothing, and the old card is gone");
        final long stop = System.nanoTime() + 300000000L; begin = System.nanoTime();
        out = LiveData.answer(core, "Wetter jetzt", true, () -> System.nanoTime() > stop, null);
        ok("Cancelled.".equals(out.optString("error")) && (System.nanoTime() - begin) / 1000000L < 1200, "Stop is felt at once");
        ok(LiveData.answer((c, d) -> new JSONObject().put("error", "x"), "Wetter", true, () -> false, null) == null, "a fault of the core: the usual way goes on");
        final int[] rounds = {0};
        LiveData.Core endless = (c, d) -> { rounds[0]++; return new JSONObject().put("job", new JSONObject()).put("requests", new JSONArray().put(ask("a", "/good", 60))); };
        ok(LiveData.answer(endless, "Wetter", true, () -> false, null) == null && rounds[0] == 5, "never more than four rounds");
        ok(LiveData.wants((c, d) -> new JSONObject().put("wanted", d.getBoolean("look")), "Wetter") && !LiveData.wants((c, d) -> { throw new IllegalStateException(); }, "Wetter"), "only looking changes nothing");
        server.stop(0);
        System.out.println("LiveDataTest: " + passed + " checks passed");
    }
}
