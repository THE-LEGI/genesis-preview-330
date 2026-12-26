package org.genesis.preview;

import com.sun.net.httpserver.HttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.atomic.*;
import java.util.function.BooleanSupplier;
import java.util.zip.GZIPOutputStream;
import org.json.*;

/** Update 78: the packs of her programming languages: reading archives, hashes, sharing, stop and restart, wrong files, tricks with paths. */
public final class LangPacksTest {
    private static int passed;
    private static void ok(boolean c, String what) { if (!c) throw new AssertionError("FAIL " + what); passed++; System.out.println("PASS " + what); }
    interface Run { void go() throws Exception; }
    private static String fault(Run r) { try { r.go(); return null; } catch (Exception e) { return e.getClass().getSimpleName() + ": " + e.getMessage(); } }
    private static final BooleanSupplier GO = () -> false;

    // ---- a small writer of archives, also of bad ones ----

    static final class Entry { String name, kind, front = ""; byte[] data; int type; Entry(String name, byte[] data) { this(name, data, '0', "ustar"); } Entry(String name, byte[] data, int type, String kind) { this.name = name; this.data = data; this.type = type; this.kind = kind; } Entry front(String f) { front = f; return this; } }
    static byte[] header(String name, long size, int type, boolean ustar, String front) {
        byte[] h = new byte[512]; put(h, 0, name, 100); put(h, 100, "0000644\0", 8); put(h, 108, "0000000\0", 8); put(h, 116, "0000000\0", 8); put(h, 124, String.format("%011o ", size), 12); put(h, 136, "00000000000 ", 12); h[156] = (byte) type;
        if (ustar) { put(h, 257, "ustar\0" + "00", 8); put(h, 345, front, 155); } else put(h, 257, "ustar  \0", 8);
        return sum(h);
    }
    static byte[] sum(byte[] h) { put(h, 148, "        ", 8); int n = 0; for (byte b : h) n += b & 255; put(h, 148, String.format("%06o\0 ", n), 8); return h; }
    static void put(byte[] h, int at, String s, int most) { byte[] b = s.getBytes(StandardCharsets.UTF_8); System.arraycopy(b, 0, h, at, Math.min(b.length, most)); }
    static byte[] tar(Object... all) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        for (Object x : all) {
            if (x instanceof byte[]) { o.write((byte[]) x); continue; }
            Entry e = (Entry) x;
            if (e.kind.equals("pax")) { byte[] note = (pax("comment", "ä long note = with signs") + pax("path", e.name)).getBytes(StandardCharsets.UTF_8); block(o, header("PaxHeader/x", note.length, 'x', true, ""), note); block(o, header("short", e.data.length, e.type, true, ""), e.data); }
            else if (e.kind.equals("gnu")) { byte[] n = (e.name + "\0").getBytes(StandardCharsets.UTF_8); block(o, header("././@LongLink", n.length, 'L', false, ""), n); block(o, header(e.name.substring(0, Math.min(99, e.name.length())), e.data.length, e.type, false, ""), e.data); }
            else block(o, header(e.name, e.data.length, e.type, true, e.front), e.data);
        }
        o.write(new byte[1024]); return o.toByteArray();
    }
    /** The length at the start of the line counts itself. */
    static String pax(String key, String value) { String rest = " " + key + "=" + value + "\n"; int size = rest.getBytes(StandardCharsets.UTF_8).length, len = size + 1; while (String.valueOf(len).length() + size != len) len = String.valueOf(len).length() + size; return len + rest; }
    static void block(ByteArrayOutputStream o, byte[] h, byte[] data) throws IOException { o.write(h); o.write(data); o.write(new byte[(512 - data.length % 512) % 512]); }
    static byte[] gz(byte[] b) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); try (GZIPOutputStream z = new GZIPOutputStream(o)) { z.write(b); } return o.toByteArray(); }
    static String sha(byte[] b) throws Exception { return ModelStore.hex(MessageDigest.getInstance("SHA-256").digest(b)); }
    static byte[] random(int seed, int n) { byte[] b = new byte[n]; new Random(seed).nextBytes(b); return b; }

    // ---- made-up lists ----

    static JSONArray file(byte[] data, String to, String from) throws Exception { return new JSONArray().put(data.length).put(sha(data)).put(to).put(from == null ? JSONObject.NULL : from); }
    static JSONObject archive(String url, byte[] data, JSONArray... files) throws Exception { return new JSONObject().put("url", url).put("size", data.length).put("sha256", sha(data)).put("files", new JSONArray(Arrays.asList(files))); }
    static JSONObject list(String id, JSONObject... downloads) throws Exception {
        return new JSONObject().put("id", id).put("name", id.toUpperCase(Locale.ROOT)).put("engine", "test 1").put("about", new JSONObject().put("en", "For tests.").put("de", "Für Tests.")).put("licence", "MIT").put("home", "https://example.org").put("csp", "default-src 'none'")
            .put("webview", 130).put("limit_ms", 10000).put("memory_mb", 100).put("compile", "^main:\\d+: error").put("example", new JSONObject().put("input", "a").put("code", "b").put("output", "c")).put("downloads", new JSONArray(Arrays.asList(downloads)));
    }
    static JSONObject module(JSONObject archive, String id, List<String> imports, List<String> needs) throws Exception { return archive.put("id", id).put("version", "1.0").put("licence", "BSD").put("imports", new JSONArray(imports)).put("needs", new JSONArray(needs)); }

    static final Map<String, JSONObject> LISTS = new HashMap<>();
    static final Map<String, byte[]> SERVED = new HashMap<>();
    static final LangPacks.Assets ASSETS = path -> { JSONObject o = LISTS.get(path.replace("/pack.json", "")); if (o == null) throw new FileNotFoundException(path); return new ByteArrayInputStream(o.toString().getBytes(StandardCharsets.UTF_8)); };
    static final AtomicInteger requests = new AtomicInteger(), cut = new AtomicInteger(-1), cuts = new AtomicInteger(), code = new AtomicInteger(200); static final AtomicReference<String> range = new AtomicReference<>(); static final AtomicBoolean slow = new AtomicBoolean();
    static final String NPM = "https://registry.npmjs.org/";

    public static void main(String[] a) throws Exception {
        Lang.set(Lang.GERMAN); archives(); lists(); real();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(r -> { Thread t = new Thread(r); t.setDaemon(true); return t; }));
        server.createContext("/", ex -> {
            requests.incrementAndGet(); byte[] data = SERVED.get(ex.getRequestURI().getPath()); String r = ex.getRequestHeaders().getFirst("Range"); range.set(r); int from = r == null ? 0 : Integer.parseInt(r.substring(6, r.length() - 1));
            if (code.get() != 200 || data == null) { if (code.get() == 302) ex.getResponseHeaders().set("Location", "https://example.org/other.tgz"); ex.sendResponseHeaders(data == null ? 404 : code.get(), -1); ex.close(); return; }
            boolean end = cuts.get() > 0 && cuts.getAndDecrement() > 0; int to = end ? Math.min(data.length, from + cut.get()) : data.length;
            if (from > 0) { ex.getResponseHeaders().set("Content-Range", "bytes " + from + "-" + (data.length - 1) + "/" + data.length); ex.sendResponseHeaders(206, end ? 0 : data.length - from); } else ex.sendResponseHeaders(200, end ? 0 : data.length);
            try (OutputStream o = ex.getResponseBody()) { for (int i = from; i < to; i += 16384) { o.write(data, i, Math.min(16384, to - i)); o.flush(); if (slow.get()) try { Thread.sleep(20); } catch (InterruptedException e) { return; } } } catch (IOException gone) {}
        });
        server.start();
        try {
            int port = server.getAddress().getPort();
            ModelDownload.Opener wire = (u, from) -> {
                if (!LangPacks.allowed(u)) throw new IOException("address");
                HttpURLConnection h = (HttpURLConnection) new URL("http://127.0.0.1:" + port + u.getRawPath()).openConnection(Proxy.NO_PROXY); h.setInstanceFollowRedirects(false); h.setReadTimeout(5000); if (from > 0) h.setRequestProperty("Range", "bytes=" + from + "-"); return h;
            };
            loads(wire); sharing(wire); stops(wire); wrong(wire); modules(wire); places(wire); sizes(wire);
        } finally { server.stop(0); }
        System.out.println(passed + " language pack checks passed");
    }

    static List<String> names(byte[] tar) throws IOException { List<String> out = new ArrayList<>(); try (LangPacks.Tar t = new LangPacks.Tar(new ByteArrayInputStream(tar))) { while (t.next()) { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[100]; for (int n; (n = t.read(b, 0, b.length)) > 0; ) o.write(b, 0, n); out.add((t.file ? "" : "-") + t.name + ":" + o.size()); } } return out; }

    static void archives() throws Exception {
        String deep = "package/" + "folder/".repeat(30) + "file.js";
        byte[] one = random(1, 700), two = random(2, 1024), none = new byte[0];
        byte[] t = tar(new Entry("package/a.js", one), new Entry("package/dir", none, '5', "ustar"), new Entry("b.js", two).front("package/long/front"), new Entry(deep, one, '0', "pax"), new Entry(deep + "x", two, '0', "gnu"), new Entry("package/empty", none), new Entry("package/old", one, 0, "ustar"), new Entry("package/last", one));
        ok(names(t).equals(Arrays.asList("package/a.js:700", "-package/dir:0", "package/long/front/b.js:1024", deep + ":700", deep + "x:1024", "package/empty:0", "package/old:700", "package/last:700")), "plain, split, extended and old long names are read, folders are known as such");
        byte[] big = header("package/big", 0, '0', true, ""); big[124] = (byte) 0x80; for (int i = 125; i < 136; i++) big[i] = 0; big[134] = 2; big[135] = 88; sum(big);
        ByteArrayOutputStream o = new ByteArrayOutputStream(); block(o, big, random(3, 600)); o.write(new byte[1024]);
        ok(names(o.toByteArray()).equals(Arrays.asList("package/big:600")), "sizes in the binary form are read");
        ok(names(tar(new Entry("package/link", none, '2', "ustar"), new Entry("package/hard", none, '1', "ustar"), new Entry("package/dev", none, '3', "ustar"), new Entry("package/a", one))).equals(Arrays.asList("-package/link:0", "-package/hard:0", "-package/dev:0", "package/a:700")), "links and devices are never files");
        byte[] bent = t.clone(); bent[3] ^= 1; ok(fault(() -> names(bent)) != null, "a header with a wrong sum ends the reading");
        ok(fault(() -> names(Arrays.copyOf(t, 1000))) != null && fault(() -> names(Arrays.copyOf(t, 700))) != null, "a cut archive is noticed");
        byte[] note = "99999 path=x\n".getBytes(StandardCharsets.UTF_8); ByteArrayOutputStream p = new ByteArrayOutputStream(); block(p, header("x", note.length, 'x', true, ""), note);
        ok(fault(() -> names(p.toByteArray())) != null, "a wrong length in a long name is noticed");
        byte[] huge = header("x", 1L << 30, 'x', true, ""); ok(fault(() -> names(huge)) != null, "a note without measure is refused before it is read");
    }

    static void lists() throws Exception {
        ok(LangPacks.allowed(URI.create("https://registry.npmjs.org/pyodide/-/pyodide-314.0.8.tgz")) && LangPacks.allowed(URI.create("https://cdn.jsdelivr.net/pyodide/v314.0.8/full/six-1.17.0-py2.py3-none-any.whl")), "the two fixed addresses are allowed");
        for (String bad : new String[]{"http://registry.npmjs.org/a/-/a.tgz", "https://registry.npmjs.org.evil.example/a.tgz", "https://user@registry.npmjs.org/a.tgz", "https://registry.npmjs.org:8443/a.tgz", "https://registry.npmjs.org/a.tgz?x=1", "https://registry.npmjs.org/a/../b.tgz", "https://registry.npmjs.org/a.exe", "https://cdn.jsdelivr.net/npm/a.whl", "https://example.org/a.tgz", "file:///a.tgz"}) ok(!LangPacks.allowed(URI.create(bad)), "refused: " + bad);
        byte[] f = random(4, 2000), z = gz(tar(new Entry("package/a", f)));
        for (String place : new String[]{"pack/../../evil", "../evil", "/etc/evil", "pack/", "runner.js", "pack\\evil", "pack/a\0b"}) { LISTS.put("lua", list("lua", archive(NPM + "a.tgz", z, file(f, place, "package/a")))); ok(fault(() -> new LangPacks(() -> new File("/nowhere"), ASSETS, null).pack("lua")) != null, "a list with the place " + place.replace("\0", "0") + " is refused"); }
        LISTS.put("lua", list("lua", archive("https://example.org/a.tgz", z, file(f, "pack/a", "package/a")))); ok(fault(() -> new LangPacks(() -> new File("/nowhere"), ASSETS, null).pack("lua")) != null, "a list with another address is refused");
        ok(fault(() -> new LangPacks(() -> new File("/nowhere"), ASSETS, null).pack("../lua")) != null, "an unknown name is refused"); LISTS.clear();
    }

    /** The lists that are in the app. */
    static void real() throws Exception {
        File at = new File("app/src/main/assets/langs"); LangPacks p = new LangPacks(() -> new File("/nowhere"), path -> new FileInputStream(new File(at, path)), null); Set<String> there = new TreeSet<>(Arrays.asList(at.list()));
        ok(there.equals(new TreeSet<>(Arrays.asList(LangPacks.IDS))) && there.size() == 12, "the twelve lists in the app are the twelve languages");
        for (String id : LangPacks.IDS) {
            LangPacks.Pack k = p.pack(id); long sum = 0; for (LangPacks.Archive a : k.archives) sum += a.size;
            ok(k.name.equals(LangPacks.name(id)) && LangPacks.ending(id).matches("\\.[a-z]{1,5}"), "the name and the ending of a file are known without the list: " + k.name + ", " + LangPacks.ending(id));
            ok(k.id.equals(id) && !k.about().isEmpty() && p.need(id) == sum && p.size(id) > 100_000 && !p.installed(id) && k.webview >= 130 && k.limitMs >= 10_000, id + ": " + k.engine + ", " + sum + " bytes to load, " + p.size(id) + " on the card");
            String page = new String(p.asset(id, "index.html"), StandardCharsets.UTF_8); ok(page.contains("content=\"" + k.csp + "\"") && k.csp.startsWith("default-src 'none'; ") && k.csp.matches("[^*]*connect-src https://pack\\.invalid;[^*]*") && !k.csp.replace("https://pack.invalid", "").contains("http"), id + ": page and list have the same strict policy");
            ok(!p.asset(id, "runner.js").toString().isEmpty() && k.code.length() > 50 && k.output.contains("total 12, average 4.00"), id + ": runner and example are there");
        }
        ok(LangPacks.name("js").isEmpty() && LangPacks.ending("js").isEmpty() && LangPacks.name(null).isEmpty() && LangPacks.ending("../x").isEmpty(), "JavaScript and unknown names have none");
        ok(p.need("cpp") - p.need("c") > 4_000_000 && p.pack("cpp").archives.get(0).sha.equals(p.pack("c").archives.get(0).sha), "C++ builds on the files of C");
        LangPacks.Pack py = p.pack("python"); for (LangPacks.Module m : py.modules) for (String n : m.needs) ok(py.module(n) != null, "the module " + m.id + " finds " + n);
        ok(p.missing("python", "import numpy as np\nfrom sklearn.linear_model import LinearRegression").equals(Arrays.asList("numpy", "scikit-learn", "scipy", "joblib", "threadpoolctl")), "a program that uses sklearn gets everything it is built on");
        ok(p.pack("java").unstarted("Main.java:3: error: ';' expected") && !p.pack("java").unstarted("Exception in thread \"main\" java.lang.ArithmeticException"), "a program that does not compile is told from one that fails");
    }

    static LangPacks packs(File root, ModelDownload.Opener wire) { return new LangPacks(() -> root, ASSETS, wire); }
    static File folder() throws IOException { File f = Files.createTempDirectory("lang-packs-test").toFile(); f.deleteOnExit(); return new File(f, "languages"); }
    static Set<String> stored(File root) { Set<String> s = new TreeSet<>(); String[] l = new File(root, "files").list(); if (l != null) s.addAll(Arrays.asList(l)); return s; }
    static int parts(File root) { String[] l = new File(root, "parts").list(); return l == null ? 0 : l.length; }
    static byte[] read(File f) throws IOException { return Files.readAllBytes(f.toPath()); }

    static final byte[] A = random(10, 300_000), B = random(11, 5000), C = random(12, 200_000), D = random(13, 9000);

    static void loads(ModelDownload.Opener wire) throws Exception {
        byte[] z = gz(tar(new Entry("package/../../../escaped", random(5, 100)), new Entry("/tmp/lang-packs-escaped", random(6, 100)), new Entry("package/a.wasm", A), new Entry("package/unlisted.js", B), new Entry("package/lib/b.js", B, '0', "pax")));
        SERVED.put("/one.tgz", z); LISTS.put("lua", list("lua", archive(NPM + "one.tgz", z, file(A, "pack/a.wasm", "package/a.wasm"), file(B, "pack/lib/b.js", "package/lib/b.js"))));
        File root = folder(); LangPacks p = packs(root, wire);
        ok(!p.installed("lua") && !p.begun("lua") && p.need("lua") == z.length && p.size("lua") == A.length + B.length && p.installed().isEmpty(), "before the load nothing is there");
        AtomicLong seen = new AtomicLong(), most = new AtomicLong(); AtomicBoolean back = new AtomicBoolean(), done = new AtomicBoolean();
        Thread look = new Thread(() -> { while (!done.get()) { LangPacks.Load l = LangPacks.loading(); if (l != null) { long n = l.done(); if (n < seen.get()) back.set(true); seen.set(n); most.set(l.all); } } }); look.start(); slow.set(true);
        p.load("lua", List.of(), GO); slow.set(false); done.set(true); look.join();
        ok(most.get() == z.length && seen.get() > 0 && !back.get() && LangPacks.loading() == null, "the numbers grow up to the real size and never go back");
        ok(p.installed("lua") && p.need("lua") == 0 && p.installed().equals(List.of("lua")) && stored(root).equals(new TreeSet<>(Arrays.asList(sha(A), sha(B)))) && parts(root) == 0, "only the listed files are kept, each under its SHA-256");
        ok(!new File("/tmp/lang-packs-escaped").exists() && new TreeSet<>(Arrays.asList(root.list())).equals(new TreeSet<>(Arrays.asList("files", "parts", "lua.json"))) && root.getParentFile().list().length == 1, "no name out of the archive became a path");
        ok(Arrays.equals(read(p.file("lua", "pack/lib/b.js")), B) && p.file("lua", "pack/unlisted.js") == null && p.file("lua", "pack/../lua.json") == null && p.file("lua", "../lua.json") == null, "a page gets the listed files and nothing else");
        requests.set(0); p.load("lua", List.of(), GO); ok(requests.get() == 0, "what is there is not loaded again");
        ok(packs(root, wire).installed("lua"), "a new start of the app finds it");
        File f = p.file("lua", "pack/a.wasm"); byte[] bent = A.clone(); bent[7] ^= 1; Files.write(f.toPath(), bent); f.setLastModified(System.currentTimeMillis() + 5000);
        ok(p.file("lua", "pack/a.wasm") == null && !p.installed("lua") && p.begun("lua") && p.need("lua") == z.length, "a file that was changed on the card is thrown away, and she knows that it is missing");
        p.load("lua", List.of(), GO); ok(p.installed("lua") && Arrays.equals(read(p.file("lua", "pack/a.wasm")), A), "the next load repairs it");
        Files.write(new File(root, "files/" + "0".repeat(64)).toPath(), A); Files.write(new File(root, "parts/x.new").toPath(), A); p.tidy(); ok(stored(root).size() == 2 && parts(root) == 0, "leftovers are cleared away");
        byte[] y = gz(tar(new Entry("package/a.wasm", A), new Entry("package/c.js", C))); SERVED.put("/new.tgz", y);
        LISTS.put("lua", list("lua", archive(NPM + "new.tgz", y, file(A, "pack/a.wasm", "package/a.wasm"), file(C, "pack/c.js", "package/c.js")))); LangPacks q = packs(root, wire);
        ok(!q.installed("lua") && q.begun("lua") && q.need("lua") == y.length, "with a newer app the language asks for its new files");
        q.load("lua", List.of(), GO); ok(q.installed("lua") && stored(root).equals(new TreeSet<>(Arrays.asList(sha(A), sha(C)))), "and the old ones go");
        q.delete("lua"); ok(!q.installed("lua") && !q.begun("lua") && stored(root).isEmpty() && q.need("lua") == y.length, "a deleted language leaves nothing behind");
    }

    static void sharing(ModelDownload.Opener wire) throws Exception {
        byte[] both = gz(tar(new Entry("package/a", A), new Entry("package/b", B))), more = gz(tar(new Entry("package/c", C))); SERVED.put("/both.tgz", both); SERVED.put("/more.tgz", more);
        JSONObject x = archive(NPM + "both.tgz", both, file(A, "pack/clang", "package/a"), file(B, "pack/lib", "package/b"));
        LISTS.put("c", list("c", x)); LISTS.put("cpp", list("cpp", x, archive(NPM + "more.tgz", more, file(C, "pack/cxx", "package/c"))));
        File root = folder(); LangPacks p = packs(root, wire); ok(p.need("cpp") == both.length + more.length, "C++ alone needs both archives");
        p.load("c", List.of(), GO); ok(p.installed("c") && !p.installed("cpp") && p.need("cpp") == more.length, "with C there, C++ needs only the rest");
        requests.set(0); p.load("cpp", List.of(), GO); ok(requests.get() == 1 && p.installed("cpp") && p.installed("c") && stored(root).size() == 3, "equal files are stored once");
        ok(p.frees("c") == 0 && p.frees("cpp") == C.length, "only what nobody else needs would become free");
        p.delete("c"); ok(!p.installed("c") && p.installed("cpp") && stored(root).size() == 3 && p.file("cpp", "pack/clang") != null && p.need("c") == 0, "deleting C does not break C++");
        p.load("c", List.of(), GO); ok(p.installed("c"), "C comes back without a download");
        p.delete("cpp"); ok(p.installed("c") && !p.installed("cpp") && stored(root).size() == 2, "deleting C++ keeps C"); p.delete("c"); ok(stored(root).isEmpty(), "with the last one everything goes");
    }

    static void stops(ModelDownload.Opener wire) throws Exception {
        byte[] first = gz(tar(new Entry("package/a", A))), second = gz(tar(new Entry("package/c", C), new Entry("package/d", D))); SERVED.put("/first.tgz", first); SERVED.put("/second.tgz", second);
        LISTS.put("go", list("go", archive(NPM + "first.tgz", first, file(A, "pack/a", "package/a")), archive(NPM + "second.tgz", second, file(C, "pack/c", "package/c"), file(D, "pack/d", "package/d")))); long all = first.length + second.length;
        File root = folder(); LangPacks p = packs(root, wire); slow.set(true);
        String e = fault(() -> p.load("go", List.of(), () -> { LangPacks.Load l = LangPacks.loading(); return l != null && l.done() > first.length + 60_000; }));
        ok(e != null && e.startsWith("Stopped") && !p.installed("go") && p.begun("go") && p.need("go") < all - first.length - 50_000 && p.need("go") > 0 && LangPacks.loading() == null, "Stop in the second archive keeps the first one and the part of the second");
        long left = p.need("go"); LangPacks q = packs(root, wire); ok(q.need("go") == left && !q.installed("go"), "that is so after a new start of the app too");
        slow.set(false); requests.set(0); q.load("go", List.of(), GO); ok(requests.get() == 1 && ("bytes=" + (second.length - left) + "-").equals(range.get()) && q.installed("go") && parts(root) == 0, "the next load asks only for the missing bytes");
        q.delete("go"); slow.set(true); Thread t = new Thread(() -> { while (LangPacks.loading() == null || LangPacks.loading().done() < 40_000) Thread.yield(); LangPacks.loading().stop(); }); t.start(); long at = System.nanoTime();
        e = fault(() -> q.load("go", List.of(), GO)); t.join(); slow.set(false); ok(e != null && e.startsWith("Stopped") && System.nanoTime() - at < 5_000_000_000L && q.begun("go"), "Stop on the load itself ends it at once");
        q.delete("go"); ok(!q.begun("go") && parts(root) == 0 && q.need("go") == all, "the loaded part can be thrown away");
        AtomicInteger looks = new AtomicInteger(); e = fault(() -> q.load("go", List.of(), () -> { LangPacks.Load l = LangPacks.loading(); return l != null && l.opening() && looks.incrementAndGet() > 2; }));
        ok(e != null && e.startsWith("Stopped") && !q.installed("go"), "Stop while unpacking"); requests.set(0); q.load("go", List.of(), GO); ok(requests.get() == 1 && q.installed("go"), "goes on without loading that archive again");
        q.delete("go"); cut.set(50_000); cuts.set(2); requests.set(0); q.load("go", List.of(), GO); ok(q.installed("go") && requests.get() >= 3, "a short loss of the network is bridged without asking");
        for (String speech : new String[]{Lang.ENGLISH, Lang.GERMAN}) {
            Lang.set(speech); q.delete("go"); cut.set(1); cuts.set(99); e = fault(() -> q.load("go", List.of(), GO)); cuts.set(0);
            ok(e != null && e.contains(speech.equals(Lang.GERMAN) ? "Verbindung" : "connection was lost") && q.begun("go"), "a longer loss is said in plain words, in both languages: " + e);
        }
        AtomicReference<String> other = new AtomicReference<>(); slow.set(true); Thread u = new Thread(() -> other.set(String.valueOf(fault(() -> packs(root, wire).load("go", List.of(), GO))))); u.start(); while (LangPacks.loading() == null) Thread.yield();
        ok(!LangPacks.moving(), "nothing is moved while a language is loaded"); slow.set(false); q.load("go", List.of(), GO); u.join(); ok(other.get().equals("null") && q.installed("go"), "two who want the same language do not disturb each other");
    }

    static void wrong(ModelDownload.Opener wire) throws Exception {
        byte[] z = gz(tar(new Entry("package/a", A))), bent = z.clone(); bent[1000] ^= 1; JSONObject l = archive(NPM + "w.tgz", z, file(A, "pack/a", "package/a")); LISTS.put("php", list("php", l)); File root = folder(); LangPacks p = packs(root, wire);
        SERVED.put("/w.tgz", bent); requests.set(0); String e = fault(() -> p.load("php", List.of(), GO)); ok(e != null && e.contains("andere Datei") && stored(root).isEmpty() && parts(root) == 0 && !p.installed("php") && requests.get() == 1, "an archive with a wrong hash is never opened: " + e);
        SERVED.put("/w.tgz", Arrays.copyOf(z, z.length + 5)); ok(fault(() -> p.load("php", List.of(), GO)) != null && stored(root).isEmpty(), "nor one with a wrong size");
        SERVED.put("/w.tgz", z); code.set(302); e = fault(() -> p.load("php", List.of(), GO)); ok(e != null && e.contains("HTTP 302") && stored(root).isEmpty(), "a redirect is not followed"); code.set(404); e = fault(() -> p.load("php", List.of(), GO)); ok(e != null && e.contains("HTTP 404"), "a missing file is said: " + e); code.set(200);
        l.getJSONArray("files").put(0, file(B, "pack/a", "package/a")); LISTS.put("php", list("php", l)); ok(fault(() -> packs(root, wire).load("php", List.of(), GO)) != null && stored(root).isEmpty(), "a file with another size than in the list is not kept");
        byte[] same = A.clone(); same[9] ^= 1; l.getJSONArray("files").put(0, file(same, "pack/a", "package/a")); LISTS.put("php", list("php", l)); ok(fault(() -> packs(root, wire).load("php", List.of(), GO)) != null && stored(root).isEmpty() && parts(root) <= 1, "nor one with another hash");
        l.getJSONArray("files").put(0, file(A, "pack/a", "package/b")); LISTS.put("php", list("php", l)); ok(fault(() -> packs(root, wire).load("php", List.of(), GO)) != null && !packs(root, wire).installed("php"), "a missing file is noticed");
        byte[] link = gz(tar(new Entry("package/a", new byte[0], '2', "ustar"), new Entry("package/x", random(9, 2000)))); SERVED.put("/w.tgz", link); LISTS.put("php", list("php", archive(NPM + "w.tgz", link, file(new byte[0], "pack/a", "package/a")))); ok(fault(() -> packs(root, wire).load("php", List.of(), GO)) != null && stored(root).isEmpty(), "a link never stands for a file");
    }

    static void modules(ModelDownload.Opener wire) throws Exception {
        byte[] z = gz(tar(new Entry("package/a", A))), num = random(20, 40_000), pan = random(21, 30_000), six = random(22, 2000); SERVED.put("/py.tgz", z); SERVED.put("/pyodide/v1/num.whl", num); SERVED.put("/pyodide/v1/pan.whl", pan); SERVED.put("/pyodide/v1/six.whl", six);
        String at = "https://cdn.jsdelivr.net/pyodide/v1/"; JSONObject o = list("python", archive(NPM + "py.tgz", z, file(A, "pack/a", "package/a")));
        o.put("modules", new JSONArray().put(module(archive(at + "num.whl", num, file(num, "pack/wheels/num.whl", null)), "numpy", List.of("numpy"), List.of())).put(module(archive(at + "pan.whl", pan, file(pan, "pack/wheels/pan.whl", null)), "pandas", List.of("pandas"), List.of("numpy", "six"))).put(module(archive(at + "six.whl", six, file(six, "pack/wheels/six.whl", null)), "six", List.of("six"), List.of())));
        LISTS.put("python", o); File root = folder(); LangPacks p = packs(root, wire); p.load("python", List.of(), GO); long base = p.need("python");
        ok(p.installed("python") && base == 0 && stored(root).size() == 1 && p.need("python", List.of("pandas")) == num.length + pan.length + six.length && p.file("python", "pack/wheels/num.whl") == null, "the modules are not loaded with the language");
        ok(p.missing("python", "import sys\nprint(1)").isEmpty() && p.missing("python", "# import pandas\nx = 'import numpy'").isEmpty(), "a program without modules needs none");
        ok(p.missing("python", "import sys, numpy as np").equals(List.of("numpy")) && p.missing("python", "try:\n    from pandas.io import x\nexcept ImportError:\n    pass").equals(List.of("pandas", "numpy", "six")) && p.missing("python", "import numpy.linalg # pandas").equals(List.of("numpy")) && p.missing("python", "import numpython").isEmpty(), "the imports of a program say which ones");
        p.load("python", p.missing("python", "import pandas"), GO); ok(p.module("python", "pandas") && p.module("python", "six") && p.missing("python", "import pandas").isEmpty() && Arrays.equals(read(p.file("python", "pack/wheels/num.whl")), num) && parts(root) == 0, "they are loaded together with what they need, unopened");
        requests.set(0); p.load("python", List.of(), GO); ok(requests.get() == 0 && p.module("python", "pandas"), "a later load of the language keeps them");
        p.deleteModules("python"); ok(p.installed("python") && !p.module("python", "numpy") && stored(root).size() == 1, "the modules can go and the language stays");
        SERVED.remove("/pyodide/v1/six.whl"); ok(fault(() -> p.load("python", List.of("pandas"), GO)) != null && p.installed("python") && !p.missing("python", "import pandas").isEmpty(), "a module that cannot be loaded does not break the language"); p.delete("python"); ok(stored(root).isEmpty() && parts(root) == 0, "all of it goes");
    }

    static void places(ModelDownload.Opener wire) throws Exception {
        byte[] z = gz(tar(new Entry("package/a", A))); SERVED.put("/m.tgz", z); LISTS.put("sql", list("sql", archive(NPM + "m.tgz", z, file(A, "pack/a", "package/a"))));
        File phone = folder(), card = folder(); AtomicReference<File> home = new AtomicReference<>(phone); LangPacks p = new LangPacks(home::get, ASSETS, wire); p.load("sql", List.of(), GO); ok(p.installed("sql"), "loaded onto the phone");
        home.set(card); ok(!p.installed("sql") && p.file("sql", "pack/a") == null, "another place, another state"); home.set(phone); ok(p.installed("sql") && p.file("sql", "pack/a") != null, "and back again");
        ok(LangPacks.moving(), "a move may begin when nothing is loaded"); AtomicBoolean end = new AtomicBoolean(); AtomicReference<String> e = new AtomicReference<>(); Thread t = new Thread(() -> e.set(fault(() -> p.load("sql", List.of(), end::get)))); t.start(); Thread.sleep(300); ok(t.isAlive() && LangPacks.loading() == null, "a load waits until the move is over");
        end.set(true); t.join(3000); ok(!t.isAlive() && e.get().startsWith("Stopped"), "and can be stopped while it waits");
        StorageMove.moveAll(phone.getParentFile(), card.getParentFile(), new String[]{"languages"}, GO, null); LangPacks.moved(); home.set(card); ok(p.installed("sql") && Arrays.equals(read(p.file("sql", "pack/a")), A) && stored(phone).isEmpty(), "a language moves to the card with the other large data");
        p.delete("sql"); slow.set(true); e.set(null); Thread u = new Thread(() -> e.set(fault(() -> p.load("sql", List.of(), GO)))); u.start(); while (LangPacks.loading() == null || LangPacks.loading().done() < 20_000) Thread.yield(); home.set(phone); u.join(); slow.set(false); ok(e.get() != null && !p.installed("sql") && stored(phone).isEmpty(), "when the card goes in the middle of a load, nothing ends up in the wrong place");
    }

    /** What the owner reads about sizes and faults. */
    static void sizes(ModelDownload.Opener wire) throws Exception {
        Lang.set(Lang.ENGLISH); String e = LangPacks.mb(0) + "|" + LangPacks.mb(160_431) + "|" + LangPacks.mb(1_594_114) + "|" + LangPacks.mb(2L << 20) + "|" + LangPacks.mb(6_487_361) + "|" + LangPacks.mb(10_440_000) + "|" + LangPacks.mb(59_046_954); Lang.set(Lang.GERMAN);
        ok(e.equals("1 KB|157 KB|1.5 MB|2 MB|6.2 MB|10 MB|56 MB") && LangPacks.mb(6_487_361).equals("6,2 MB"), "sizes are short and right, in both languages: " + e);
        byte[] both = gz(tar(new Entry("package/a", A), new Entry("package/b", B))), more = gz(tar(new Entry("package/c", C))), num = random(30, 20_000); SERVED.put("/both.tgz", both); SERVED.put("/more.tgz", more); SERVED.put("/pyodide/v2/num.whl", num);
        JSONObject x = archive(NPM + "both.tgz", both, file(A, "pack/clang", "package/a"), file(B, "pack/lib", "package/b")); LISTS.put("c", list("c", x)); LISTS.put("cpp", list("cpp", x, archive(NPM + "more.tgz", more, file(C, "pack/cxx", "package/c"))));
        JSONObject o = list("python", archive(NPM + "more.tgz", more, file(C, "pack/py", "package/c"))); o.put("modules", new JSONArray().put(module(archive("https://cdn.jsdelivr.net/pyodide/v2/num.whl", num, file(num, "pack/wheels/num.whl", null)), "numpy", List.of("numpy"), List.of()))); LISTS.put("python", o);
        File root = folder(); LangPacks p = packs(root, wire); ok(p.taken() == 0, "nothing takes no room"); p.load("c", List.of(), GO); slow.set(true);
        ok(fault(() -> p.load("cpp", List.of(), () -> { LangPacks.Load l = LangPacks.loading(); return l != null && l.done() > 60_000; })) != null, "C++ is stopped half way"); slow.set(false);
        long half = more.length - p.need("cpp"); ok(half > 50_000 && p.taken() == A.length + B.length + half && p.frees("cpp") == half && p.frees("c") == 0, "what was only begun counts too, and deleting it would free just that");
        p.delete("cpp"); ok(p.taken() == A.length + B.length && p.frees("c") == A.length + B.length, "and then it is gone");
        p.load("python", List.of("numpy"), GO); List<String> here = new ArrayList<>(); ok(p.modules("python", here) == num.length && here.equals(List.of("numpy")) && p.frees("python") == C.length + num.length && p.taken() == A.length + B.length + C.length + num.length, "the modules that are here, with their size");
        File file = new File(folder(), "x"); file.getParentFile().mkdirs(); Files.write(file.toPath(), A); String f = fault(() -> packs(file, wire).load("c", List.of(), GO)); ok(f != null && f.contains("Ordner für Sprachen"), "no folder: " + f);
        File odd = folder(); LangPacks q = packs(odd, wire); new File(odd, "files/" + sha(A) + "/in").mkdirs(); f = fault(() -> q.load("c", List.of(), GO)); ok(f != null && f.contains("speichern") && LangPacks.loading() == null && LangPacks.moving(), "a place that does not take the file is said in plain words, and the next load is free: " + f); LangPacks.moved();
    }
}
