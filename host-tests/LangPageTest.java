package org.genesis.preview;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.*;
import java.util.regex.*;
import org.json.*;

/** Update 78: what the sealed page of a language gets, what the app says to it, and what a run means. A made-up page answers here; a real browser ran the same class with every language. */
public final class LangPageTest {
    private static int passed;
    private static void ok(boolean c, String what) { if (!c) throw new AssertionError("FAIL " + what); passed++; System.out.println("PASS " + what); }
    private static final Pattern START = Pattern.compile("String\\(window\\.__genesisLang\\.start\\((.*)\\)\\)", Pattern.DOTALL), POLL = Pattern.compile("JSON\\.stringify\\(window\\.__genesisLang\\.poll\\((\\d+)\\)\\)");

    /** A page that gives prepared results. Every result is asked for a few times before it is there. */
    static final class Made implements LangPage.Door {
        final Deque<String> results = new ArrayDeque<>(); final List<JSONArray> starts = new ArrayList<>(); final List<Long> rests = new ArrayList<>(); String load = "{\"ok\":true}", number = null, now; int ups, polls, stops, looks = 2;
        Made(String... r) { results.addAll(Arrays.asList(r)); }
        @Override public String say(String s) {
            if (s.contains("__genesisUp")) return ups++ < 2 ? "{}" : load;
            Matcher m = START.matcher(s); if (m.matches()) { try { starts.add(new JSONArray("[" + m.group(1) + "]")); } catch (JSONException e) { throw new AssertionError(s); } now = results.poll(); polls = 0; return number != null ? number : "" + starts.size(); }
            m = POLL.matcher(s); if (m.matches()) { if (Integer.parseInt(m.group(1)) != starts.size()) throw new AssertionError("another run was asked for"); return ++polls <= looks ? "null" : now; }
            if (s.equals("String(window.__genesisLang.stop())")) { stops++; return "undefined"; }
            throw new AssertionError("the app said something unknown: " + s);
        }
        @Override public void rest(long ms) { rests.add(ms); }
    }
    static String good(String out) { return new JSONObject().put("ok", true).put("out", out).put("ms", 5).toString(); }
    static String bad(String out, String... marks) { JSONObject o = new JSONObject().put("ok", false).put("out", out).put("printed", "").put("ms", 5); for (String m : marks) o.put(m, true); return o.toString(); }
    static String row(JSONArray all, int i) { JSONArray r = all.getJSONArray(i); return r.getString(0) + "|" + r.getString(1) + "|" + r.getString(2); }
    static String why(java.util.concurrent.Callable<?> c) { try { c.call(); return "nothing"; } catch (Hands.Failed e) { return e.why + ": " + e.getMessage(); } catch (Exception e) { return e.toString(); } }

    public static void main(String[] a) throws Exception { Lang.set(Lang.ENGLISH); requests(); runs(); faults(); owner(); System.out.println(passed + " language page checks passed"); }

    static LangPacks shipped(File store) { File at = new File("app/src/main/assets/langs"); return new LangPacks(() -> store, path -> new FileInputStream(new File(at, path)), null); }

    static void requests() throws Exception {
        LangPacks p = shipped(new File("/nowhere"));
        for (String id : LangPacks.IDS) {
            LangPage.Answer page = LangPage.answer(p, id, LangPage.address(id)), runner = LangPage.answer(p, id, LangPage.HOME + id + "/runner.js"); String policy = p.pack(id).csp;
            ok(page.status == 200 && page.mime.equals("text/html") && policy.equals(page.head.get("Content-Security-Policy")) && runner.status == 200 && runner.mime.equals("text/javascript") && policy.equals(runner.head.get("Content-Security-Policy")) && "nosniff".equals(page.head.get("X-Content-Type-Options")) && "no-store".equals(page.head.get("Cache-Control")), id + ": the page and its script come with the strict policy");
        }
        for (String url : new String[]{null, "", "https://pack.invalid/", "https://pack.invalid/lua/", "https://pack.invalid/lua/pack.json", "https://pack.invalid/python/index.html", "https://pack.invalid/lua/../python/index.html", "https://pack.invalid/lua/index.html?x", "https://pack.invalid.example/lua/index.html", "http://pack.invalid/lua/index.html", "https://example.org/", "https://registry.npmjs.org/wasmoon", "file:///etc/hosts", "data:text/html,x", "blob:https://pack.invalid/1", "https://pack.invalid/lua/pack/glue.wasm"}) {
            LangPage.Answer r = LangPage.answer(p, "lua", url); ok(r.status == 403 && r.body.read() < 0 && !r.head.containsKey("Content-Security-Policy"), "refused: " + url);
        }
        // a made-up language with small files on the card
        File store = Files.createTempDirectory("lang-page-test").toFile(); Map<String, byte[]> files = new LinkedHashMap<>(); JSONArray list = new JSONArray(); StringBuilder mark = new StringBuilder(); new File(store, "files").mkdirs();
        for (String n : new String[]{"pack/a.js", "pack/b.mjs", "pack/c.wasm", "pack/d.json", "pack/e.zip", "pack/f"}) { byte[] b = ("content of " + n).getBytes(StandardCharsets.UTF_8); String sha = ModelStore.hex(MessageDigest.getInstance("SHA-256").digest(b)); files.put(n, b); list.put(new JSONArray().put(b.length).put(sha).put(n).put("package/" + n)); mark.append(sha).append(n).append('\n'); Files.write(new File(store, "files/" + sha).toPath(), b); }
        JSONObject o = new JSONObject(new String(Files.readAllBytes(new File("app/src/main/assets/langs/lua/pack.json").toPath()), StandardCharsets.UTF_8)); o.getJSONArray("downloads").getJSONObject(0).put("files", list); while (o.getJSONArray("downloads").length() > 1) o.getJSONArray("downloads").remove(1);
        Files.write(new File(store, "lua.json").toPath(), new JSONObject().put("whole", true).put("list", ModelStore.hex(MessageDigest.getInstance("SHA-256").digest(mark.toString().getBytes(StandardCharsets.UTF_8)))).toString().getBytes(StandardCharsets.UTF_8));
        LangPacks own = new LangPacks(() -> store, path -> new ByteArrayInputStream(o.toString().getBytes(StandardCharsets.UTF_8)), null); ok(own.installed("lua"), "the made-up language is there");
        String[] kinds = {"text/javascript", "text/javascript", "application/wasm", "application/json", "application/octet-stream", "application/octet-stream"}; int i = 0;
        for (Map.Entry<String, byte[]> f : files.entrySet()) { LangPage.Answer r = LangPage.answer(own, "lua", LangPage.HOME + "lua/" + f.getKey()); ByteArrayOutputStream got = new ByteArrayOutputStream(); for (int c; (c = r.body.read()) >= 0; ) got.write(c); r.body.close(); ok(r.status == 200 && r.mime.equals(kinds[i++]) && Arrays.equals(got.toByteArray(), f.getValue()) && r.head.get("Content-Security-Policy").equals(own.pack("lua").csp), f.getKey() + " is answered with its bytes, its kind and the policy"); }
        File one = new File(store, "files/" + list.getJSONArray(2).getString(1)); byte[] bent = files.get("pack/c.wasm").clone(); bent[0] ^= 1; Files.write(one.toPath(), bent); one.setLastModified(System.currentTimeMillis() + 9000);
        ok(LangPage.answer(own, "lua", LangPage.HOME + "lua/pack/c.wasm").status == 403 && !one.exists() && !own.installed("lua"), "a file that was changed on the card is refused, thrown away and missed");
    }

    static void runs() throws Exception {
        LangPacks.Pack p = shipped(new File("/nowhere")).pack("java"); String odd = "a\"b\\c\n\u2028ü😀</script>`${x}`";
        Made d = new Made(good("1"), bad("Exception in thread \"main\" java.lang.ArithmeticException"), good("x".repeat(9000))); LangPage.up(d, p); ok(d.ups == 3 && d.rests.size() == 2, "the page is asked until the language is ready");
        JSONArray r = LangPage.run(d, p, "class Main{} // " + odd, Arrays.asList(odd, "", "z"), 3);
        ok(row(r, 0).equals(odd + "|ok|1") && row(r, 1).startsWith("|error|Exception") && r.getJSONArray(2).getString(2).length() == LangPage.MINE && d.starts.size() == 3, "every input gives one row, in order; a very long output is cut");
        ok(d.starts.get(0).getString(0).equals("class Main{} // " + odd) && d.starts.get(0).getString(1).equals(odd) && d.starts.get(0).getJSONObject(2).getInt("timeoutMs") == p.limitMs * 3 && d.starts.get(0).getJSONObject(2).getInt("prepareMs") > 60_000 && d.starts.get(0).getJSONObject(2).getInt("maxOutput") > 100_000, "program and input arrive as they are, with the limits");
        d = new Made(bad("Main.java:3: error: ';' expected")); r = LangPage.run(d, p, "x", Arrays.asList("1", "2", "3"), 1);
        ok(d.starts.size() == 1 && row(r, 0).equals("1|error|Main.java:3: error: ';' expected") && row(r, 2).equals("3|error|Main.java:3: error: ';' expected"), "a program that does not compile is tried once, and every input tells why");
        d = new Made(bad("Stopped after 10 s", "timeout"), good("2"), bad("Stopped after 10 s", "timeout")); r = LangPage.run(d, p, "x", Arrays.asList("1", "2", "3", "4", "5"), 1);
        ok(d.starts.size() == 3 && row(r, 1).equals("2|ok|2") && row(r, 3).startsWith("4|error|Not run:") && row(r, 4).startsWith("5|error|Not run:"), "after two endless runs the others are not tried, and that is said");
        d = new Made(bad("the engine broke off", "crashed"), good("7"), good("8")); r = LangPage.run(d, p, "x", Arrays.asList("1", "2"), 1); ok(d.starts.size() == 3 && row(r, 0).equals("1|ok|7") && row(r, 1).equals("2|ok|8"), "a crash is tried once more");
        d = new Made(bad("one", "crashed"), bad("two", "crashed"), good("8")); r = LangPage.run(d, p, "x", Arrays.asList("1", "2"), 1); ok(d.starts.size() == 3 && row(r, 0).equals("1|error|two") && row(r, 1).equals("2|ok|8"), "a second crash is the program's own");
        ok(LangPage.run(new Made(), p, "x", Collections.emptyList(), 1).length() == 0, "no input, no run");
    }

    static void faults() throws Exception {
        LangPacks.Pack p = shipped(new File("/nowhere")).pack("lua"); List<String> one = Collections.singletonList("1");
        Made d = new Made(); d.load = "{\"out\":\"glue.wasm could not be read\"}"; Made x = d; ok(why(() -> { LangPage.up(x, p); return 0; }).equals("error: glue.wasm could not be read"), "a language that does not load says why");
        Made y = new Made(); y.load = "null"; ok(why(() -> { LangPage.up(y, p); return 0; }).startsWith("error: the page of Lua did not start"), "a page without its script is noticed");
        Made z = new Made(bad("runtime files are damaged", "loadFailed")); ok(why(() -> LangPage.run(z, p, "x", one, 1)).equals("error: runtime files are damaged"), "a language that fails while it starts is no fault of the program");
        Made n = new Made(good("1")); n.number = "undefined"; ok(why(() -> LangPage.run(n, p, "x", one, 1)).startsWith("error: the page of Lua did not take the program"), "a page that does not take the program is noticed");
        LangPage.Door halted = new LangPage.Door() { @Override public String say(String s) { return "null"; } @Override public void rest(long ms) throws Hands.Failed { throw new Hands.Failed("stopped", ""); } }; LangPage.Door busy = new LangPage.Door() { @Override public String say(String s) { return s.contains("start(") ? "1" : "null"; } @Override public void rest(long ms) throws Hands.Failed { halted.rest(ms); } };
        ok(why(() -> LangPage.run(busy, p, "x", one, 1)).equals("stopped: "), "Stop ends the waiting");
        Made s = new Made(bad("Stopped", "stopped")); s.looks = 5; int[] told = {0}; JSONObject r = LangPage.once(s, p, "x", "1", 1, new LangPage.Look() { @Override public void running() { told[0]++; } @Override public boolean enough() { return s.polls >= 2; } });
        ok(s.stops == 1 && told[0] == 1 && r.optBoolean("stopped"), "the owner's Stop is said to the page once, and what was printed still comes");
    }

    static void owner() throws Exception {
        LangPacks.Pack p = shipped(new File("/nowhere")).pack("lua"); String[] marks = {"stopped", "timeout", "flood", "crashed"}; Set<String> all = new HashSet<>();
        for (String m : marks) { Lang.set(Lang.ENGLISH); String e = LangPage.said(new JSONObject().put(m, true), p); Lang.set(Lang.GERMAN); String g = LangPage.said(new JSONObject().put(m, true), p); ok(!e.isEmpty() && !g.isEmpty() && !e.equals(g) && all.add(e) && all.add(g), m + ": " + g); }
        ok(LangPage.said(new JSONObject().put("ok", false).put("out", "main.lua:1: x"), p).isEmpty(), "a fault of the program is told by the language itself"); Lang.set(Lang.ENGLISH); ok(LangPage.said(new JSONObject().put("timeout", true), p).contains(" " + p.limitMs / 1000 + " seconds"), "the time it had is named");
    }
}
