package org.genesis.preview;

import android.content.Context;
import android.os.Process;
import android.os.SystemClock;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: her hands while no window of Gen is open: the local model, public pages read as text, and a sealed page for her
 * own programs. Each call blocks the thread of her loop. While the model works a watcher looks after the phone every second,
 * because the engine itself says nothing while it loads or reads.
 *
 * While the owner uses the phone she is quiet: two threads that always give way to other apps, and weights that stay in the file.
 * Only when the owner wrote to her and waits for the reply, she is as fast as in the chat.
 */
class QuietHands implements Hands {
    private static final long WEB_MS = 5 * WorkRules.MINUTE, LAST_PAGE_MS = 20_000L;
    private static final long MB = 1024 * 1024;
    /** Android's scale from -20 to 19: 0 is normal; with 9 other apps get about seven times as much computing time when both want it. */
    private static final int POLITE = 9;

    /** The model in memory was loaded the gentle way. That is slower when it reads, so the chat loads it anew. */
    private static volatile boolean loadedGently;
    /** The guest whose weights are in memory, or "". There is only one model in memory at a time, so the chat has to load its own again. */
    private static volatile String guest = "";
    static String guest() { return guest; }
    /** The model in memory is of no use to the chat: loaded the gentle way, or a guest. */
    static boolean loadedGently() { return (loadedGently || !guest.isEmpty()) && NativeChat.AVAILABLE; }
    static void forgotten() { loadedGently = false; guest = ""; }

    final Context c;
    Head head = Head.PYTHON;                    // only asked which model is installed
    private final QuietBox box; private final LangBox langs;
    private volatile LangPacks.Load mine;       // the language she is loading by herself
    private java.util.function.Consumer<String> tell = text -> {};
    private volatile java.util.function.IntConsumer count = n -> {};
    private final Object step = new Object();
    private boolean stopped, modelRuns;         // guarded by step
    private volatile boolean owner;             // the owner waits for this step
    private String cut = "";                    // guarded by step: why the watcher ended the model
    private AtomicBoolean reading;              // guarded by step: true ends the pages that are being read
    private String checked = "", called = ""; private boolean usable;

    QuietHands(Context context) { c = context.getApplicationContext(); box = new QuietBox(c); langs = new LangBox(c, box); }

    @Override public void ready(boolean forOwner) { synchronized (step) { stopped = false; cut = ""; } owner = forOwner; box.ready(); }
    @Override public void stop() {
        synchronized (step) { stopped = true; if (modelRuns) NativeChat.cancel(); if (reading != null) reading.set(true); step.notifyAll(); }
        box.stop(); LangPacks.Load l = mine; if (l != null) l.stop();
    }
    @Override public void telling(java.util.function.Consumer<String> to) { tell = to; }
    @Override public void counting(java.util.function.IntConsumer to) { count = to; }
    @Override public JSONObject can() {
        try {
            boolean web = SelfWork.web(c), run = android.os.Build.VERSION.SDK_INT < 26 || android.webkit.WebView.getCurrentWebViewPackage() != null;
            GuestStore.Guest first = file() == null ? null : Guests.leader(c); if (first != null && first.label.isEmpty()) first.label = called;                                     // her own model as one of the team: the exam compares it with the guests
            return new JSONObject().put("ask", file() != null).put("web", web).put("run", run).put("langs", run ? languages(web) : new JSONArray()).put("guests", NativeChat.AVAILABLE ? Guests.list(c) : new JSONArray())
                .put("leader", first == null ? JSONObject.NULL : Guests.facts(c, first));
        } catch (JSONException e) { return new JSONObject(); }
    }

    // ---- the model ----

    @Override public String model() { return file() == null ? "" : called; }
    /** The installed model, or null. Her head is asked once per file, not before every step. */
    private File file() {
        if (!NativeChat.AVAILABLE) return null;
        File file = ModelStore.slot(new File(new File(c.getFilesDir(), "genesis-preview"), "native-model")); if (!file.isFile()) return null;
        String mark = file.length() + ":" + file.lastModified();
        if (!mark.equals(checked)) try {
            JSONObject m = head.ask("model_info", new JSONObject());
            usable = !m.has("error") && m.optBoolean("installed") && m.optBoolean("compatible_candidate"); called = m.optString("name"); if (called.isEmpty()) called = file.getName(); checked = mark;
        } catch (Exception e) { return null; }
        return usable ? file : null;
    }

    /** "who":"guest" with the id of a guest: that one answers instead of her own model. It gets the words of this step and nothing else. */
    @Override public Answer ask(JSONObject s) throws Failed {
        boolean asGuest = "guest".equals(s.optString("who")); GuestStore.Guest g = asGuest ? GuestStore.one(Guests.dir(c), s.optString("guest")) : null;
        File file = asGuest ? g == null ? null : Guests.find(c, g) : file(); if (file == null) throw new Failed("no_model", asGuest ? "this guest is not here" : "no usable model is installed");
        String path = file.getAbsolutePath(), inside = guest; boolean warm = NativeChat.cached(path);
        if (!warm && (asGuest || !inside.isEmpty())) { NativeChat.release(); guest = ""; }                        // one model at a time: the other one goes first, and only then the free memory is counted
        WorkRules.Now now = SelfWork.now(c); boolean quiet = now.screenOn && !owner, gentle = quiet || now.heat >= WorkRules.WARM || SelfWork.gentle(c);
        if (warm && loadedGently && !gentle && !asGuest) { NativeChat.release(); warm = false; now = SelfWork.now(c); }       // the phone is free now: the fast way is worth loading it again
        if (now.memoryShort || !warm && !WorkRules.roomFor(file.length() / MB, now.freeMb, now.screenOn)) { NativeChat.release(); guest = ""; throw new Failed("memory", now.freeMb + " MB free"); }
        final long came = SystemClock.elapsedRealtime(); final boolean fresh = !warm && asGuest;
        if (fresh) check(g, file);
        boolean tight = now.freeMb < 768; int[] threads = GenerationPolicy.threads(SelfWork.allowedCores(), quiet, now.heat >= WorkRules.WARM, tight);
        GenerationPolicy policy = GenerationPolicy.work(s.optInt("tokens", 400), s.optInt("seconds", 300), (float) s.optDouble("temperature", 0.6), s.optInt("think", 0));
        int kv = GenerationPolicy.kvBudgetMb(now.freeMb * MB, file.length(), warm, tight); String[] before = history(s.optJSONArray("history"), tight);
        if (!warm) { loadedGently = gentle; guest = asGuest ? g.id : ""; }
        final int[] last = {3, 0}; final boolean[] timed = {!fresh}; final long[] wrote = {0, 0}; long start = SystemClock.elapsedRealtime(); Thread watcher = new Thread(this::watch, "genesis-watch");
        synchronized (step) {
            if (stopped) throw new Failed("stopped", "");
            NativeChat.resetCancel(); modelRuns = true;                                  // from here on stop() and the watcher end the model
        }
        String mine = name(); int polite = quiet ? POLITE : 0; pace(mine, polite); worker = mine; manner = polite;
        watcher.start();
        try {
            NativeChat.next(s.optInt("seed", 0), gentle);
            NativeChat.Progress note = (bytes, stage, tokens, millis, reused, cached) -> { if (stage >= 1 && !timed[0]) { timed[0] = true; Guests.loaded(c, g.id, SystemClock.elapsedRealtime() - came); } if (stage >= 2) { last[0] = stage; last[1] = tokens; if (wrote[0] == 0) { wrote[0] = SystemClock.elapsedRealtime(); wrote[1] = tokens; } count.accept(tokens); } };
            String raw = NativeChat.askForm(path, s.optString("prompt"), before, s.optString("system", NativeChat.DEFAULT_SYSTEM), threads[0], threads[1], policy, kv, s.optString("grammar"), note);
            Answer a = new Answer(); a.text = Reasoning.answer(raw).trim(); a.finish = last[0] >= 3 ? GenerationPolicy.finish(last[0]) : ""; a.tokens = last[1];
            a.millis = SystemClock.elapsedRealtime() - start; a.sure = NativeChat.sureness();
            if (!quiet && wrote[0] > 0) { GuestStore.Guest who = asGuest ? g : Guests.leader(c); if (who != null) Guests.wrote(c, who.id, (int) (a.tokens - wrote[1]), SystemClock.elapsedRealtime() - wrote[0]); }      // at the gentle pace it says nothing about the model
            return a;
        } catch (IllegalStateException e) {
            synchronized (step) { if (stopped) throw new Failed("stopped", ""); if (!cut.isEmpty()) { if (cut.equals("memory")) { NativeChat.release(); guest = ""; } throw new Failed(cut, "after " + (SystemClock.elapsedRealtime() - start) / 1000 + " s"); } }
            String why = String.valueOf(e.getMessage());                                 // a fixed sentence of the engine, never content
            throw new Failed(why.contains("time limit") || why.contains("Time limit") ? "time" : why.contains("RAM") || why.contains("allocation") ? "memory" : "error", why);
        } finally {
            synchronized (step) { modelRuns = false; NativeChat.resetCancel(); step.notifyAll(); }
            if (manner != 0) pace(mine, 0);
        }
    }

    /** Every byte of a guest's file is looked at before the engine loads it. From a memory card that takes about as long as loading it, and the loading itself is quick afterwards. */
    private void check(GuestStore.Guest g, File weights) throws Failed {
        tell.accept(Lang.t("Loading ", "Lädt ") + g.name() + "…"); boolean whole;
        try { whole = Guests.ready(c, g, weights, () -> { synchronized (step) { return stopped; } }) != null; }
        catch (java.io.IOException e) { synchronized (step) { if (stopped) throw new Failed("stopped", ""); } throw new Failed("no_model", "the file of the guest cannot be read"); }
        finally { tell.accept(""); }
        if (!whole) { DiagLog.add("team", g.id + ": its file is damaged"); throw new Failed("no_model", "the file of the guest is damaged"); }
    }

    /**
     * What was said before, in whole pairs of question and answer. The oldest ones go first when it gets too long. A list that
     * names who speaks (user, text, assistant, text …) is understood too.
     */
    static String[] history(JSONArray a, boolean tight) {
        List<String> all = new ArrayList<>(); int size = a == null ? 0 : a.length(); boolean named = size > 1;
        for (int i = 0; i < size; i += 2) named &= "user".equals(a.optString(i)) || "assistant".equals(a.optString(i));
        for (int i = named ? 1 : 0; i < size; i += named ? 2 : 1) if (!named || "user".equals(a.optString(i - 1)) == (all.size() % 2 == 0)) all.add(a.optString(i));
        int n = all.size() / 2 * 2; String[] h = all.subList(Math.max(0, n - 32), n).toArray(new String[0]);
        return GenerationPolicy.trimBytes(h, GenerationPolicy.historyBudget("adaptive", false, false, tight));
    }

    private volatile String worker = ""; private volatile int manner;

    /** Every second while the model works: does the phone still have room, is it cool enough, does the owner need it? */
    private void watch() {
        while (true) {
            synchronized (step) {
                if (modelRuns) try { step.wait(1000); } catch (InterruptedException e) { return; }
                if (!modelRuns) return;
            }
            WorkRules.Now now = SelfWork.now(c);
            String why = !windowOpen() && now.open || now.heat >= WorkRules.TOO_HOT ? "stopped" : now.memoryShort ? "memory" : "";
            synchronized (step) {
                if (!modelRuns) return;
                if (!why.isEmpty() && cut.isEmpty()) { cut = why; NativeChat.cancel(); }
                // The owner took the phone in the middle of a step: she gives way at once and does not lose what she has written.
                int polite = now.screenOn && !owner ? POLITE : 0; if (polite != manner) { manner = polite; pace(worker, polite); }
            }
        }
    }

    /** Sets the priority of the thread that works and of all threads the engine made for it; those carry its name. */
    private static void pace(String name, int priority) {
        String[] all = new File("/proc/self/task").list();
        for (int i = 0; all != null && i < all.length; i++) try (BufferedReader r = new BufferedReader(new FileReader("/proc/self/task/" + all[i] + "/comm"))) {
            if (name.equals(r.readLine())) Process.setThreadPriority(Integer.parseInt(all[i]), priority);
        } catch (java.io.IOException | RuntimeException ignored) {}
    }
    /** The name of this thread as the system knows it, at most 15 letters. */
    private static String name() { try (BufferedReader r = new BufferedReader(new FileReader("/proc/self/task/" + Process.myTid() + "/comm"))) { return String.valueOf(r.readLine()); } catch (java.io.IOException | RuntimeException e) { return "?"; } }

    // ---- pages ----

    @Override public JSONArray web(List<String> queries, int perQuery) throws Failed {
        if (!SelfWork.web(c)) throw new Failed("network", "");
        final AtomicBoolean end = new AtomicBoolean(); final JSONArray[] pages = new JSONArray[1];
        synchronized (step) { if (stopped) throw new Failed("stopped", ""); reading = end; }
        // A thread of its own: a page that does not answer can take half a minute, and Stop must not wait for it.
        Thread t = new Thread(() -> {
            JSONArray got; try { got = pages(queries, perQuery, end); } catch (RuntimeException | LinkageError e) { got = new JSONArray(); }
            synchronized (step) { pages[0] = got; step.notifyAll(); }
        }, "genesis-read");
        t.start();
        long limit = SystemClock.elapsedRealtime() + WEB_MS;
        synchronized (step) {
            try {
                while (pages[0] == null && !stopped) {
                    long left = limit - SystemClock.elapsedRealtime();
                    if (left <= 0) { if (end.getAndSet(true)) break; limit += LAST_PAGE_MS; continue; }      // the time is over: what was read so far still counts
                    step.wait(left);
                }
            } catch (InterruptedException e) { Thread.currentThread().interrupt(); stopped = true; }
            finally { end.set(true); reading = null; }
            if (stopped) throw new Failed("stopped", "");
            if (pages[0] == null) throw new Failed("time", "");
        }
        if (pages[0].length() == 0 && !SelfWork.web(c)) throw new Failed("network", "");
        return pages[0];
    }
    /** Pages as text. The network is looked at before every page: when Wi-Fi goes away she does not go on with mobile data on her own. No page per question: these are calls to the model library. */
    JSONArray pages(List<String> queries, int perQuery, AtomicBoolean end) { if (perQuery == 0) return Hub.read(Hub::web, queries, () -> end.get() || !SelfWork.web(c)); return Viewer.lightResearch(c, queries, perQuery, () -> end.get() || !SelfWork.web(c)); }

    // ---- her own programs ----

    @Override public JSONArray run(String html, List<String> inputs) throws Failed { room(); return box.run(html, inputs); }
    @Override public JSONArray open(String html) throws Failed { room(); return box.open(html); }
    /** The page engine needs memory of its own. When that is short, the model makes room and is loaded again later. */
    private void room() { room(1024); }
    private void room(int mb) { WorkRules.Now n = SelfWork.now(c); if (n.freeMb < mb && NativeChat.AVAILABLE) { NativeChat.release(); guest = ""; } }

    /** Languages that are here, and small ones she may load by herself at this moment. */
    private JSONArray languages(boolean web) {
        LangPacks packs = LangBox.packs(c); JSONArray out = new JSONArray(); boolean alone = web && place();
        for (String id : LangPacks.IDS) try { if (LangBox.hindrance(packs.pack(id)).isEmpty() && (packs.installed(id) || alone && packs.need(id) <= LangPacks.ALONE)) out.put(id); } catch (java.io.IOException ignored) {}
        return out;
    }
    /** The owner chose the memory card and it is not there: then she waits instead of filling the phone. */
    private boolean place() { return !StorageHome.wanted(c) || StorageHome.card(c) != null; }

    @Override public JSONArray runLang(String lang, String code, List<String> inputs) throws Failed {
        LangPacks packs = LangBox.packs(c); int need;
        try {
            LangPacks.Pack p = packs.pack(lang); List<String> modules = packs.missing(lang, code); need = p.memoryMb;
            if (!packs.installed(lang) || !modules.isEmpty()) bring(packs, p, modules);
        } catch (java.io.IOException e) { throw new Failed("pack", lang); }
        room(Math.max(1024, need + 512)); long free = SelfWork.now(c).freeMb; if (free < need) throw new Failed("memory", free + " MB free, " + need + " needed");
        return langs.run(lang, code, inputs, owner ? 1 : 2);                             // in the background the small cores work: twice the time, as for JavaScript
    }
    /** A small language she loads by herself, on Wi-Fi and with a line that says so. */
    private void bring(LangPacks packs, LangPacks.Pack p, List<String> modules) throws Failed, java.io.IOException {
        long need = packs.need(p.id, modules); if (need > LangPacks.ALONE || !place() || !SelfWork.web(c)) throw new Failed("pack", p.id);
        String size = LangPacks.mb(need); tell.accept(Lang.t("Loading " + p.name + " (" + size + ")…", "Lädt " + p.name + " (" + size + ")…"));
        long[] looked = {0};
        try {
            packs.load(p.id, modules, () -> {
                LangPacks.Load l = LangPacks.loading(); if (l != null && l.id.equals(p.id)) mine = l;
                long now = SystemClock.elapsedRealtime(); if (now - looked[0] > 2000) { looked[0] = now; if (!SelfWork.web(c)) return true; }      // Wi-Fi went away: she does not go on with mobile data
                synchronized (step) { return stopped; }
            });
        } catch (java.io.IOException e) {
            synchronized (step) { if (stopped) throw new Failed("stopped", ""); }
            DiagLog.add("own", "language " + p.id + " could not be loaded: " + e.getMessage()); throw e;
        } finally { mine = null; tell.accept(""); }
    }
}
