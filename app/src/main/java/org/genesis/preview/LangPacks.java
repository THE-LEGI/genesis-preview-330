package org.genesis.preview;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: the programming languages she can run besides JavaScript. A language is a pack of fixed files. The app knows the
 * address, the size and the SHA-256 of every archive and of every file in it (assets/langs/NAME/pack.json) and takes nothing else.
 *
 * An archive is checked before it is opened, and every file before it is kept. A file is stored under its own SHA-256: so C and
 * C++ share what is equal, and no name out of an archive ever becomes a path. A load that was stopped goes on where it ended.
 * Pure Java, so that host tests can check it. Nothing is run here; that happens only in the sealed page of LangBox.
 */
final class LangPacks {
    /** The app's own files below assets/langs/. */
    interface Assets { InputStream open(String path) throws IOException; }
    /** The folder for languages. It changes when the owner moves large data to the memory card or takes the card out. */
    interface Home { File dir(); }
    /** The owner pressed Stop, or the phone needs the time for something else. What is loaded stays. */
    static final class Stopped extends IOException { Stopped() { super(Lang.t("Stopped. What is loaded stays.", "Gestoppt. Was geladen ist, bleibt.")); } }
    /** A fault that is already told in the owner's words. */
    private static final class Told extends IOException { Told(String english, String german) { super(Lang.t(english, german)); } }

    /** In the order in which they are shown: the most used first. */
    static final String[] IDS = {"python", "typescript", "sql", "java", "c", "cpp", "csharp", "go", "php", "rust", "dart", "lua"};
    /** Their names, and the endings of their files. */
    private static final String[] NAMES = {"Python", "TypeScript", "SQL", "Java", "C", "C++", "C#", "Go", "PHP", "Rust", "Dart", "Lua"}, ENDS = {".py", ".ts", ".sql", ".java", ".c", ".cpp", ".cs", ".go", ".php", ".rs", ".dart", ".lua"};
    /** Up to this size she may load a language by herself, on Wi-Fi. A larger one is the owner's decision. */
    static final long ALONE = 30L * 1024 * 1024;
    /** This much stays free on the card. */
    private static final long RESERVE = 300L * 1024 * 1024;
    private static final long ITEM_MAX = 200L * 1024 * 1024;

    /** One file of a pack. to: its address in the sealed page. from: its name in the archive, or null when the archive itself is the file. */
    static final class Item {
        final long size; final String sha, to, from;
        Item(long size, String sha, String to, String from) { this.size = size; this.sha = sha; this.to = to; this.from = from; }
    }
    static class Archive {
        final String url, sha; final long size; final Item[] items;
        Archive(JSONObject o) throws JSONException, IOException {
            url = o.getString("url"); sha = o.getString("sha256"); size = o.getLong("size"); JSONArray a = o.getJSONArray("files"); items = new Item[a.length()];
            for (int i = 0; i < items.length; i++) { JSONArray f = a.getJSONArray(i); items[i] = new Item(f.getLong(0), f.getString(1), f.getString(2), f.isNull(3) ? null : f.getString(3)); fits(items[i]); }
            if (items.length == 0 || !SHA.matcher(sha).matches() || size < 1 || size > ITEM_MAX || !allowed(address(url))) throw new IOException("Invalid language list.");
        }
        private static void fits(Item i) throws IOException { if (i.size < 0 || i.size > ITEM_MAX || !SHA.matcher(i.sha).matches() || !PLACE.matcher(i.to).matches() || i.to.contains("..")) throw new IOException("Invalid language list."); }
    }
    /** A part that only some programs need, such as pandas for Python. */
    static final class Module extends Archive {
        final String id, version, licence; final String[] imports, needs;
        Module(JSONObject o) throws JSONException, IOException { super(o); id = o.getString("id"); version = o.getString("version"); licence = o.getString("licence"); imports = strings(o.getJSONArray("imports")); needs = strings(o.getJSONArray("needs")); }
    }
    static final class Pack {
        final String id, name, engine, licence, home, csp, input, code, output; private final String english, german; final int webview, limitMs, memoryMb; final Pattern broken; final List<Archive> archives = new ArrayList<>(); final List<Module> modules = new ArrayList<>();
        private final String mark; private final Map<String, Item> places = new HashMap<>();
        Pack(JSONObject o) throws JSONException, IOException {
            id = o.getString("id"); name = o.getString("name"); engine = o.getString("engine"); english = o.getJSONObject("about").getString("en"); german = o.getJSONObject("about").getString("de"); licence = o.getString("licence"); home = o.getString("home"); csp = o.getString("csp");
            webview = o.getInt("webview"); limitMs = o.getInt("limit_ms"); memoryMb = o.getInt("memory_mb"); String c = o.optString("compile"); broken = c.isEmpty() ? null : Pattern.compile(c);
            JSONObject e = o.getJSONObject("example"); input = e.getString("input"); code = e.getString("code"); output = e.getString("output");
            JSONArray d = o.getJSONArray("downloads"), m = o.optJSONArray("modules"); StringBuilder all = new StringBuilder();
            for (int i = 0; i < d.length(); i++) { Archive a = new Archive(d.getJSONObject(i)); archives.add(a); for (Item x : a.items) { all.append(x.sha).append(x.to).append('\n'); places.put(x.to, x); } }
            for (int i = 0; m != null && i < m.length(); i++) { Module a = new Module(m.getJSONObject(i)); modules.add(a); for (Item x : a.items) places.put(x.to, x); }
            mark = sha(all.toString());
        }
        /** What the language is good for, in one short sentence. */
        String about() { return Lang.t(english, german); }
        /** True for an error text of a program that never started. Then every other input would give the same text. */
        boolean unstarted(String text) { return broken != null && broken.matcher(text).find(); }
        Module module(String id) { for (Module m : modules) if (m.id.equals(id)) return m; return null; }
    }

    private static final Pattern SHA = Pattern.compile("[0-9a-f]{64}"), PLACE = Pattern.compile("pack/[A-Za-z0-9_@+.\\-][A-Za-z0-9_@+.\\-/]{0,300}");
    private final Home home; private final Assets assets; private final ModelDownload.Opener opener;
    private final Map<String, Pack> packs = new ConcurrentHashMap<>();
    /** What was found out about a language: the time of its note and whether every file is there. */
    private final Map<String, Object[]> seen = new ConcurrentHashMap<>();
    /** Files whose SHA-256 was right in this run of the app, with their time and size. */
    private final Map<String, String> sound = new ConcurrentHashMap<>();
    private File last;                          // guarded by seen: the folder those two speak of

    /** opener: null for the real network. */
    LangPacks(Home home, Assets assets, ModelDownload.Opener opener) { this.home = home; this.assets = assets; this.opener = opener; }

    // ---- the lists ----

    static boolean known(String id) { return Arrays.asList(IDS).contains(id); }
    /** "C++" for cpp, "" for JavaScript and for everything unknown. */
    static String name(String id) { return known(id) ? NAMES[Arrays.asList(IDS).indexOf(id)] : ""; }
    /** ".cpp" for cpp: so a program leaves the app as a file that other programs know. */
    static String ending(String id) { return known(id) ? ENDS[Arrays.asList(IDS).indexOf(id)] : ""; }
    Pack pack(String id) throws IOException {
        if (!known(id)) throw new IOException("Unknown language.");
        Pack p = packs.get(id); if (p != null) return p;
        try { p = new Pack(new JSONObject(new String(asset(id, "pack.json"), StandardCharsets.UTF_8))); } catch (JSONException e) { throw new IOException("Invalid language list."); }
        packs.put(id, p); return p;
    }
    /** The app's own page and script of a language. */
    byte[] asset(String id, String name) throws IOException { try (InputStream in = assets.open(id + "/" + name)) { return all(in); } }

    // ---- what is there ----

    boolean installed(String id) {
        synchronized (seen) {
            File note = note(id); long time = note.lastModified(); if (time == 0) return false;
            Object[] s = seen.get(id); if (s != null && (Long) s[0] == time) return (Boolean) s[1];
            boolean good = false; try { Pack p = pack(id); JSONObject n = read(note); good = n.optBoolean("whole") && p.mark.equals(n.optString("list")) && whole(p.archives); } catch (IOException ignored) {}
            seen.put(id, new Object[]{time, good}); return good;
        }
    }
    /** A load was stopped before the language was complete, or the app has a newer list for it. */
    boolean begun(String id) { return note(id).isFile() && !installed(id); }
    List<String> installed() { List<String> out = new ArrayList<>(); for (String id : IDS) if (installed(id)) out.add(id); return out; }
    boolean module(String lang, String module) { try { Module m = pack(lang).module(module); return m != null && installed(lang) && names(lang).contains(module) && whole(m); } catch (IOException e) { return false; } }

    /** Bytes that still have to be loaded for a language, without what an earlier load already brought. */
    long need(String id) { try { return left(pack(id).archives); } catch (IOException e) { return 0; } }
    long need(String id, Collection<String> modules) { try { return left(archives(pack(id), modules)); } catch (IOException e) { return 0; } }
    private long left(List<? extends Archive> all) { long n = 0; Set<String> once = new HashSet<>(); for (Archive a : all) if (once.add(a.sha) && !whole(a)) n += a.size - Math.min(a.size, part(a).length()); return n; }
    /** Bytes a language takes on the card, without modules. A file that two languages share counts for both. */
    long size(String id) { try { return kept(pack(id).archives); } catch (IOException e) { return 0; } }
    static long kept(List<? extends Archive> all) { long n = 0; Set<String> once = new HashSet<>(); for (Archive a : all) for (Item i : a.items) if (once.add(i.sha)) n += i.size; return n; }
    /** Bytes that become free when a language is deleted, also when it was only begun: files another language needs stay. */
    long frees(String id) {
        Set<String> others = used(id); long n = 0; Set<String> once = new HashSet<>();
        try { Pack p = pack(id); for (Item i : p.places.values()) if (once.add(i.sha) && !others.contains(i.sha)) n += file(i).length(); for (Archive a : p.archives) n += part(a).length(); } catch (IOException ignored) {}
        return n;
    }
    /** The modules of a language that are here, and the bytes they take. */
    long modules(String id, List<String> here) {
        long n = 0; try { for (Module m : pack(id).modules) if (module(id, m.id)) { here.add(m.id); n += kept(Arrays.asList(m)); } } catch (IOException ignored) {}
        return n;
    }
    /** Bytes that all languages take, with what was only begun. */
    long taken() { long n = 0; for (File d : new File[]{files(), parts()}) { File[] all = d.listFiles(); if (all != null) for (File f : all) n += f.length(); } return n; }
    /** A size for the owner: 157 KB, 6.2 MB, 42 MB. */
    static String mb(long bytes) {
        double m = bytes / 1048576.0; if (m < 1) return Math.max(1, Math.round(bytes / 1024.0)) + " KB"; if (m >= 9.95) return Math.round(m) + " MB";
        long tenth = Math.round(m * 10); return tenth / 10 + (tenth % 10 == 0 ? "" : Lang.t(".", ",") + tenth % 10) + " MB";
    }
    private boolean whole(List<? extends Archive> all) { for (Archive a : all) if (!whole(a)) return false; return true; }
    private boolean whole(Archive a) { for (Item i : a.items) if (!there(i)) return false; return true; }
    private boolean there(Item i) { File f = file(i); return f.length() == i.size && f.isFile(); }

    private static final Pattern IMPORT = Pattern.compile("(?m)^[ \\t]*(?:from[ \\t]+([\\w.]+)[ \\t]+import\\b|import[ \\t]+([^#;\\n]+))");
    /** The modules a program uses that are in our list and not on the phone yet, with everything they need themselves. */
    List<String> missing(String id, String code) {
        List<String> out = new ArrayList<>();
        try {
            Pack p = pack(id); if (p.modules.isEmpty() || code == null) return out;
            Set<String> names = new HashSet<>(); Matcher m = IMPORT.matcher(code);
            while (m.find()) for (String n : (m.group(1) != null ? m.group(1) : m.group(2)).split(",")) names.add(n.trim().split("[\\s.]", 2)[0]);
            List<String> asked = new ArrayList<>(); for (Module x : p.modules) for (String n : x.imports) if (names.contains(n) && !asked.contains(x.id)) asked.add(x.id);
            for (String n : with(p, asked)) if (!module(id, n)) out.add(n);
        } catch (IOException ignored) {}
        return out;
    }
    /** Modules together with those they are built on. */
    private static Set<String> with(Pack p, Collection<String> modules) {
        Set<String> all = new LinkedHashSet<>(); List<String> open = new ArrayList<>(modules);
        while (!open.isEmpty()) { Module m = p.module(open.remove(0)); if (m != null && all.add(m.id)) open.addAll(Arrays.asList(m.needs)); }
        return all;
    }
    private static List<Archive> archives(Pack p, Collection<String> modules) { List<Archive> all = new ArrayList<>(p.archives); for (String n : with(p, modules)) all.add(p.module(n)); return all; }

    /**
     * A file of an installed language for the sealed page, or null. Its SHA-256 is looked at once per run of the app and again when
     * the file has changed, because other apps can write to a memory card. A file that is not right is thrown away.
     */
    File file(String id, String place) throws IOException {
        Item i = pack(id).places.get(place); if (i == null) return null;
        if (!there(i)) { seen.clear(); return null; }
        File f = file(i); String now = f.length() + ":" + f.lastModified(); if (now.equals(sound.get(i.sha))) return f;
        if (!i.sha.equals(hash(f))) { f.delete(); seen.clear(); sound.remove(i.sha); return null; }
        sound.put(i.sha, now); return f;
    }

    // ---- loading ----

    /** One load at a time, for all pages and for her own work. Whoever looks at it sees the same numbers. */
    private static final ReentrantLock ONE = new ReentrantLock(true);
    private static volatile Load now;
    /** The load that is running, or null. */
    static Load loading() { return now; }

    /** What is being loaded, with real numbers. */
    static final class Load {
        final String id; final long all; private long before; private File part; private volatile boolean stop, opening; private volatile HttpURLConnection wire;
        private Load(String id, long all) { this.id = id; this.all = all; }
        /** Bytes that are here now, out of {@link #all}. */
        synchronized long done() { return Math.min(all, before + (part == null ? 0 : part.length())); }
        private synchronized void at(File now) { part = now; }
        private synchronized void through(Archive a) { part = null; before += a.size; }
        /** True while a loaded archive is unpacked. */
        boolean opening() { return opening; }
        boolean stopping() { return stop; }
        /** Ends the load at once, also when the network does not answer. */
        void stop() { stop = true; HttpURLConnection h = wire; if (h != null) new Thread(h::disconnect, "genesis-unload").start(); }
    }

    /** Loads what is missing for a language and for these modules of it. Blocks; throws Stopped after stop. What is already there is not loaded again. */
    void load(String id, Collection<String> modules, BooleanSupplier stop) throws IOException {
        Pack p = pack(id); Set<String> names = with(p, modules); alone(stop);
        try {
            names.addAll(names(id)); File root = root(); long bytes = 0, room = RESERVE; Set<String> once = new HashSet<>(); List<Archive> open = new ArrayList<>();
            for (Archive a : archives(p, names)) if (once.add(a.sha) && !whole(a)) { open.add(a); bytes += a.size; room += a.size - Math.min(a.size, part(a).length()) + kept(Arrays.asList(a)); }
            if (!files().isDirectory() && !files().mkdirs() || !parts().isDirectory() && !parts().mkdirs()) throw new Told("The folder for languages cannot be made.", "Der Ordner für Sprachen lässt sich nicht anlegen.");
            if (root.getUsableSpace() < room) throw noRoom(room);
            Load l = now = new Load(id, bytes); BooleanSupplier end = () -> l.stop || stop.getAsBoolean();
            write(id, p, names, installed(id));                                          // from here on a tidy-up leaves the new files alone
            for (Archive a : open) { if (!root.equals(root())) throw new Told("The memory card is gone.", "Die Speicherkarte ist weg."); bring(l, a, end); }
            write(id, p, names, true);
        } catch (Told | Stopped e) { throw e; } catch (IOException e) { throw stored(e); } finally { now = null; try { sweep(); } finally { ONE.unlock(); } }
    }
    /** Waits until no language is being loaded, and keeps it so until ONE is given back. */
    private static void alone(BooleanSupplier stop) throws Stopped {
        try { while (!ONE.tryLock(100, TimeUnit.MILLISECONDS)) if (stop.getAsBoolean()) throw new Stopped(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new Stopped(); }
    }

    private void bring(Load l, Archive a, BooleanSupplier end) throws IOException {
        File part = part(a); l.at(part);
        for (int again = 0; ; again++) {
            if (end.getAsBoolean()) throw new Stopped();
            try { ModelDownload.fetch(opener != null ? opener : (u, from) -> https(l, u, from), URI.create(a.url), part, a.size, a.sha, a.size, end, null); break; }
            catch (IOException e) {
                if (end.getAsBoolean()) throw new Stopped();
                if (again >= 2 || !part.isFile() && again > 0 || wrong(e)) throw said(e);  // a short loss of the network: go on with the part that is there
                try { Thread.sleep(800L << again); } catch (InterruptedException x) { Thread.currentThread().interrupt(); throw new Stopped(); }
            } finally { l.wire = null; }
        }
        l.through(a); l.opening = true;
        try {
            if (a.items.length == 1 && a.items[0].from == null) { if (a.items[0].size != a.size || !a.items[0].sha.equals(a.sha)) throw damaged(); move(part, file(a.items[0])); }
            else { unpack(part, a.items, end); part.delete(); }
        } finally { l.opening = false; }
    }
    private static boolean wrong(IOException e) { String m = String.valueOf(e.getMessage()); return m.contains("Checksum") || m.contains("does not match") || m.contains("more data"); }
    /** The faults of ModelDownload in words that fit a language. */
    private static IOException said(IOException e) {
        String m = String.valueOf(e.getMessage()); int at = m.indexOf("HTTP ");
        if (e instanceof java.net.UnknownHostException || e instanceof java.net.ConnectException || e instanceof java.net.NoRouteToHostException) return new Told("No connection to the internet.", "Keine Verbindung zum Internet.");
        if (wrong(e)) return new Told("The server sent a different file than expected. It was thrown away.", "Der Server hat eine andere Datei geschickt als erwartet. Sie wurde weggeworfen.");
        if (m.contains("free storage") || m.contains("ENOSPC") || m.contains("No space")) return noRoom(0);
        if (at >= 0) return new Told("The server did not send the file (" + m.substring(at, Math.min(m.length(), at + 8)) + "). Try again later.", "Der Server hat die Datei nicht geschickt (" + m.substring(at, Math.min(m.length(), at + 8)) + "). Versuch es später noch einmal.");
        return new Told("The connection was lost. What is loaded stays; the next try goes on from there.", "Die Verbindung ist abgebrochen. Was geladen ist, bleibt; beim nächsten Mal geht es dort weiter.");
    }
    /** What came was right, but the card or the phone did not keep it. */
    private static IOException stored(IOException e) {
        String m = String.valueOf(e.getMessage()); if (m.contains("ENOSPC") || m.contains("No space")) return noRoom(0);
        return new Told("A file could not be stored. Is the memory card in its place?", "Eine Datei ließ sich nicht speichern. Steckt die Speicherkarte richtig?");
    }
    private static IOException noRoom(long bytes) {
        long mb = (bytes + (1 << 20) - 1) >> 20;
        return new Told("There is not enough free space" + (mb > 0 ? ": " + mb + " MB are needed." : "."), "Es ist nicht genug Platz frei" + (mb > 0 ? ": " + mb + " MB sind nötig." : "."));
    }

    /** Takes exactly the listed files out of a .tgz whose SHA-256 was right. */
    private void unpack(File archive, Item[] items, BooleanSupplier end) throws IOException {
        Map<String, Item> open = new HashMap<>(); for (Item i : items) open.put(i.from, i);
        try (Tar tar = new Tar(new BufferedInputStream(new GZIPInputStream(new FileInputStream(archive), 1 << 16), 1 << 16))) {
            while (!open.isEmpty() && tar.next()) {
                if (end.getAsBoolean()) throw new Stopped();
                Item i = tar.file ? open.remove(tar.name) : null; if (i == null) continue;
                if (tar.size != i.size) throw damaged();
                File fresh = new File(parts(), i.sha + ".new"); MessageDigest d = digest(); byte[] b = new byte[1 << 16];
                try (FileOutputStream out = new FileOutputStream(fresh)) { for (int n; (n = tar.read(b, 0, b.length)) > 0; ) { if (end.getAsBoolean()) { out.close(); fresh.delete(); throw new Stopped(); } out.write(b, 0, n); d.update(b, 0, n); } out.getFD().sync(); }
                if (!ModelStore.hex(d.digest()).equals(i.sha)) { fresh.delete(); throw damaged(); }
                move(fresh, file(i));
            }
        }
        if (!open.isEmpty()) throw damaged();
    }
    private static void move(File from, File to) throws IOException { if (!from.renameTo(to) && !(to.delete() && from.renameTo(to))) throw new Told("A file cannot be stored.", "Eine Datei lässt sich nicht speichern."); }
    private static IOException damaged() { return new Told("The file is damaged and was not used.", "Die Datei ist beschädigt und wurde nicht benutzt."); }

    /** Only the two fixed addresses, always encrypted, without a cookie or anything about the owner. A redirect is refused by fetch. */
    private static HttpURLConnection https(Load l, URI u, long from) throws IOException {
        if (!allowed(u)) throw new IOException("Unexpected download location.");
        HttpURLConnection h = l.wire = (HttpURLConnection) u.toURL().openConnection();
        h.setInstanceFollowRedirects(false); h.setConnectTimeout(20000); h.setReadTimeout(30000); h.setUseCaches(false); h.setRequestProperty("User-Agent", "GENESIS-Languages"); h.setRequestProperty("Accept-Encoding", "identity");
        if (from > 0) h.setRequestProperty("Range", "bytes=" + from + "-");
        return h;
    }
    static boolean allowed(URI u) {
        if (u == null || !"https".equals(u.getScheme()) || u.getHost() == null || u.getUserInfo() != null || u.getPort() != -1 && u.getPort() != 443 || u.getRawQuery() != null || u.getRawFragment() != null || u.getRawPath() == null || u.getRawPath().contains("..")) return false;
        return u.getHost().equals("registry.npmjs.org") && u.getRawPath().endsWith(".tgz") || u.getHost().equals("cdn.jsdelivr.net") && u.getRawPath().startsWith("/pyodide/") && u.getRawPath().endsWith(".whl");
    }
    private static URI address(String url) { try { return URI.create(url); } catch (IllegalArgumentException e) { return null; } }

    // ---- deleting and moving ----

    /** Takes a language away, or the part of it that was loaded. Files that another language needs stay. */
    void delete(String id) { Load l = now; if (l != null && l.id.equals(id)) l.stop(); note(id).delete(); seen.remove(id); sweep(); }
    /** Takes the modules of a language away and keeps the language. */
    void deleteModules(String id) throws IOException { if (note(id).isFile()) write(id, pack(id), new HashSet<>(), installed(id)); sweep(); }
    /** Clears away what no language on the phone needs any more, for example after an update of the app. */
    void tidy() { if (ONE.tryLock()) try { sweep(); } finally { ONE.unlock(); } }
    /** For the move of large data between phone and card: true when nothing is being loaded; then nothing begins until {@link #moved}. */
    static boolean moving() { return ONE.tryLock(); }
    static void moved() { ONE.unlock(); }

    /** Removes every file that no language on the phone needs. */
    private synchronized void sweep() {
        Set<String> used = used(""), open = new HashSet<>(); Load l = now;
        for (String id : IDS) if (note(id).isFile()) try { for (Archive a : archives(pack(id), names(id))) open.add(part(a).getName()); } catch (IOException e) { return; }
        File[] all = files().listFiles(); if (all != null) for (File f : all) if (!used.contains(f.getName())) f.delete();
        all = parts().listFiles(); if (all != null) for (File f : all) if (!open.contains(f.getName()) && (l == null || !f.getName().endsWith(".new"))) f.delete();
    }
    /** The files of all languages that are there or were begun, except one. */
    private Set<String> used(String except) {
        Set<String> used = new HashSet<>();
        for (String id : IDS) if (!id.equals(except) && note(id).isFile()) try { for (Archive a : archives(pack(id), names(id))) for (Item i : a.items) used.add(i.sha); } catch (IOException ignored) {}
        return used;
    }

    // ---- places and notes ----

    private File root() {
        File now = home.dir();
        synchronized (seen) { if (!now.equals(last)) { last = now; seen.clear(); sound.clear(); } }
        return now;
    }
    private File files() { return new File(root(), "files"); }
    private File parts() { return new File(root(), "parts"); }
    private File file(Item i) { return new File(files(), i.sha); }
    private File part(Archive a) { return new File(parts(), a.sha + ".part"); }
    private File note(String id) { return new File(root(), id + ".json"); }
    /** The modules of a language that were asked for. */
    private Set<String> names(String id) { Set<String> s = new LinkedHashSet<>(); JSONArray a = read(note(id)).optJSONArray("modules"); for (int i = 0; a != null && i < a.length(); i++) s.add(a.optString(i)); return s; }
    private void write(String id, Pack p, Collection<String> modules, boolean whole) throws IOException {
        File note = note(id), fresh = new File(note.getPath() + ".new");
        try (FileOutputStream out = new FileOutputStream(fresh)) { out.write(new JSONObject().put("list", p.mark).put("whole", whole).put("modules", new JSONArray(modules)).toString().getBytes(StandardCharsets.UTF_8)); out.getFD().sync(); } catch (JSONException e) { throw new IOException(e); }
        synchronized (seen) { move(fresh, note); seen.remove(id); }
    }
    private static JSONObject read(File note) { try (InputStream in = new FileInputStream(note)) { return new JSONObject(new String(all(in), StandardCharsets.UTF_8)); } catch (IOException | JSONException e) { return new JSONObject(); } }

    private static byte[] all(InputStream in) throws IOException { ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] b = new byte[1 << 14]; for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n); return out.toByteArray(); }
    private static MessageDigest digest() throws IOException { try { return MessageDigest.getInstance("SHA-256"); } catch (NoSuchAlgorithmException e) { throw new IOException("SHA-256 unavailable."); } }
    private static String sha(String s) throws IOException { return ModelStore.hex(digest().digest(s.getBytes(StandardCharsets.UTF_8))); }
    private static String hash(File f) throws IOException { MessageDigest d = digest(); byte[] b = new byte[1 << 16]; try (InputStream in = new FileInputStream(f)) { for (int n; (n = in.read(b)) > 0; ) d.update(b, 0, n); } return ModelStore.hex(d.digest()); }
    private static String[] strings(JSONArray a) { String[] s = new String[a.length()]; for (int i = 0; i < s.length; i++) s[i] = a.optString(i); return s; }

    /**
     * Reads a tar archive from front to back. It knows plain files with their long names in all three common forms and skips
     * everything else: folders, links and devices are never made. A header whose own sum is wrong ends the reading.
     */
    static final class Tar implements java.io.Closeable {
        private static final int BLOCK = 512, NAME_MAX = 4096;
        private final InputStream in; private long left, fill; private final byte[] h = new byte[BLOCK];
        String name; long size; boolean file;
        Tar(InputStream in) { this.in = in; }

        /** The next entry, or false at the end. */
        boolean next() throws IOException {
            String longName = null; long longSize = -1;
            while (true) {
                skip(left + fill); left = fill = 0;
                if (!block()) return false;
                size = number(124, 12); int type = h[156] & 255; left = size; fill = (BLOCK - size % BLOCK) % BLOCK;
                if (type == 'x') { byte[] b = body(1 << 20); String s = pax(b, "path"); if (s != null) longName = s; s = pax(b, "size"); if (s != null) try { longSize = Long.parseLong(s); } catch (NumberFormatException e) { throw damaged(); } continue; }
                if (type == 'L') { longName = text(body(NAME_MAX + 1), 0, NAME_MAX); continue; }
                if (type == 'g' || type == 'K') continue;                                 // notes for all entries and long names of links: nothing we use
                if (longSize >= 0) { size = left = longSize; fill = (BLOCK - size % BLOCK) % BLOCK; }
                String front = text(h, 257, 5).equals("ustar") && h[262] == 0 ? text(h, 345, 155) : "";
                name = longName != null ? longName : front.isEmpty() ? text(h, 0, 100) : front + "/" + text(h, 0, 100);
                file = type == '0' || type == 0 || type == '7'; if (!file) { if (type == '1' || type == '2' || type == '5') left = fill = 0; }
                return true;
            }
        }
        /** Reads from the current entry; 0 or less at its end. */
        int read(byte[] b, int at, int most) throws IOException { if (left == 0) return -1; int n = in.read(b, at, (int) Math.min(most, left)); if (n <= 0) throw damaged(); left -= n; return n; }
        @Override public void close() throws IOException { in.close(); }

        private boolean block() throws IOException {
            int n = 0; while (n < BLOCK) { int r = in.read(h, n, BLOCK - n); if (r < 0) { if (n == 0) return false; throw damaged(); } n += r; }
            long sum = 0; boolean empty = true; for (int i = 0; i < BLOCK; i++) { int v = h[i] & 255; if (v != 0) empty = false; sum += i >= 148 && i < 156 ? ' ' : v; }
            if (empty) return false;                                                    // an empty block ends the archive
            if (sum != number(148, 8)) throw damaged();
            return true;
        }
        private byte[] body(int most) throws IOException { if (left > most) throw damaged(); byte[] b = new byte[(int) left]; for (int n = 0; n < b.length; ) n += read(b, n, b.length - n); return b; }
        private void skip(long n) throws IOException { while (n > 0) { long s = in.skip(n); if (s <= 0) { if (in.read() < 0) throw damaged(); s = 1; } n -= s; } }
        /** A number in octal digits, or in the binary form for very large ones. */
        private long number(int at, int len) throws IOException {
            if ((h[at] & 0x80) != 0) { long v = h[at] & 0x3f; for (int i = 1; i < len; i++) { if (v >> 47 != 0) throw damaged(); v = v << 8 | h[at + i] & 255; } return v; }
            long v = 0; boolean digit = false;
            for (int i = at; i < at + len; i++) { int c = h[i]; if (c == 0 || c == ' ') { if (digit) break; continue; } if (c < '0' || c > '7') throw damaged(); v = v * 8 + c - '0'; digit = true; }
            return v;
        }
        private static String text(byte[] b, int at, int most) { int end = at; while (end < b.length && end < at + most && b[end] != 0) end++; return new String(b, at, end - at, StandardCharsets.UTF_8); }
        /** One value out of lines "27 path=the/long/name". */
        private static String pax(byte[] b, String key) throws IOException {
            String found = null;
            for (int at = 0; at < b.length; ) {
                int space = at; while (space < b.length && b[space] != ' ') space++;
                int len; try { len = Integer.parseInt(new String(b, at, space - at, StandardCharsets.UTF_8)); } catch (NumberFormatException e) { throw damaged(); }
                if (len <= space - at + 1 || at + len > b.length) throw damaged();
                String line = new String(b, space + 1, len - (space - at) - 2, StandardCharsets.UTF_8); if (line.startsWith(key + "=")) found = line.substring(key.length() + 1);
                at += len;
            }
            return found != null && found.length() > NAME_MAX ? null : found;
        }
    }
}
