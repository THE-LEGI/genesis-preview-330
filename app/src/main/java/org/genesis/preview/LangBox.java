package org.genesis.preview;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.os.Build;
import android.os.SystemClock;
import android.webkit.ServiceWorkerClient;
import android.webkit.ServiceWorkerController;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import java.io.File;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: runs programs in the other languages on the phone. The language itself runs in a page that is sealed like the one of
 * QuietBox: the app answers every request of it from its own files, everything else is refused, and the network is off. What
 * is said to the page stands in LangPage. Every call blocks its thread and ends soon after stop().
 */
final class LangBox {
    /** The page itself does not work while a program runs (that happens in a worker), so it answers quickly unless its engine is stuck. */
    private static final long CALL_MS = 30_000L;

    private static LangPacks packs; private static File place; private static long asked; private static int engine = -1;

    /** The languages of this phone; they lie on the memory card when the owner keeps large data there. */
    static synchronized LangPacks packs(Context context) {
        if (packs == null) { Context c = context.getApplicationContext(); packs = new LangPacks(() -> place(c), path -> c.getAssets().open("langs/" + path), null); }
        return packs;
    }
    /** Asking Android for the card takes a moment, and this is asked for every file. */
    private static synchronized File place(Context c) {
        long now = SystemClock.elapsedRealtime(); if (place == null || now - asked > 1000) { place = StorageHome.dir(c, "languages"); asked = now; }
        return place;
    }
    /** The version of the phone's page engine, or 0 when Android does not say it. */
    static synchronized int engine() {
        if (engine < 0) try { PackageInfo i = Build.VERSION.SDK_INT >= 26 ? WebView.getCurrentWebViewPackage() : null; engine = i == null || i.versionName == null ? 0 : Integer.parseInt(i.versionName.split("\\.")[0].trim()); } catch (RuntimeException | LinkageError e) { engine = 0; }
        return engine;
    }
    /** What stands in the way of this language on this phone, or "". */
    static String hindrance(LangPacks.Pack p) {
        int now = engine(); if (now == 0 || now >= p.webview) return "";
        return Lang.t(p.name + " needs “Android System WebView” " + p.webview + " or newer. This phone has " + now + ". Update it in the Play Store.", p.name + " braucht „Android System WebView“ ab Version " + p.webview + ". Dieses Handy hat " + now + ". Aktualisiere es im Play Store.");
    }

    private final Context c; private final QuietBox box;
    private QuietBox.Page page; private String shown = ""; private boolean stuck;       // only the one thread that works with this box

    /** box: the one whose stop() ends the work. */
    LangBox(Context context, QuietBox box) { c = context.getApplicationContext(); this.box = box; }

    /** Runs every input once for the owner: [[input, "ok" or "error", output], …]. For whoever has only a question for Stop. Her own work beside the window ends first. */
    static JSONArray run(Context c, String lang, String code, List<String> inputs, BooleanSupplier stop) throws Hands.Failed {
        QuietBox box = new QuietBox(c); AtomicBoolean over = new AtomicBoolean();
        new Thread(() -> { while (!over.get()) { if (stop.getAsBoolean()) { box.stop(); return; } SystemClock.sleep(100); } }, "genesis-stop").start();
        try { GenSide.stopAndWait(5000); LangBox b = new LangBox(c, box); room(c, b.pack(lang, code)); return b.run(lang, code, inputs, 1); } finally { over.set(true); }
    }
    /** The chat model makes room when too little memory is free for this language; the next question loads it again. While she is writing an answer nobody takes it from her: then this waits only a moment. */
    static void room(Context c, LangPacks.Pack p) {
        if (SelfWork.now(c).freeMb >= p.memoryMb + 512 || !NativeChat.AVAILABLE) return;
        Thread t = new Thread(NativeChat::release, "genesis-room"); t.start(); try { t.join(3000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    /** Sends every input once through a program: [[input, "ok" or "error", output], …]. slower: how many times the usual time it gets. */
    JSONArray run(String lang, String code, List<String> inputs, int slower) throws Hands.Failed {
        LangPacks.Pack p = pack(lang, code);
        try { return LangPage.run(door(p), p, code, inputs, slower); } catch (Hands.Failed e) { throw plain(e, p, code); } finally { close(); }
    }
    /** One run for the owner. The page stays open, so that the next run begins at once; close() ends it. */
    JSONObject play(String lang, String code, String input, LangPage.Look look) throws Hands.Failed {
        LangPacks.Pack p = pack(lang, code);
        try { return LangPage.once(door(p), p, code, input, 1, look); } catch (Hands.Failed e) { close(); throw plain(e, p, code); }
    }
    void close() { if (page == null) return; page.tell("window.__genesisLang&&window.__genesisLang.stop()"); page.close(stuck); page = null; shown = ""; stuck = false; workers(null); }

    private LangPacks.Pack pack(String lang, String code) throws Hands.Failed {
        try {
            LangPacks all = packs(c); LangPacks.Pack p = all.pack(lang); if (!hindrance(p).isEmpty()) throw new Hands.Failed("error", "the page engine " + engine() + " is too old for " + p.name);
            if (!whole(all, p, code)) throw new Hands.Failed("pack", lang);
            return p;
        } catch (java.io.IOException e) { throw new Hands.Failed("pack", lang); }
    }
    private static boolean whole(LangPacks all, LangPacks.Pack p, String code) { return all.installed(p.id) && all.missing(p.id, code).isEmpty(); }
    /** A language that did not start because one of its files is damaged has to be loaded again. */
    private Hands.Failed plain(Hands.Failed e, LangPacks.Pack p, String code) {
        if (!e.why.equals("stopped")) DiagLog.add("own", "language " + p.id + ", " + e.why + ": " + e.getMessage());
        return e.why.equals("error") && !whole(packs(c), p, code) ? new Hands.Failed("pack", p.id) : e;
    }

    /** The open page of this language, a new one if there is none. */
    private LangPage.Door door(LangPacks.Pack p) throws Hands.Failed {
        if (page == null || !shown.equals(p.id)) {
            close(); String id = p.id; LangPacks all = packs(c);
            QuietBox.Source source = new QuietBox.Source() {
                @Override public void open(WebView w) { workers(this); w.loadUrl(LangPage.address(id)); }
                @Override public WebResourceResponse answer(String url) { LangPage.Answer a = LangPage.answer(all, id, url); return new WebResourceResponse(a.mime, a.charset, a.status, a.status == 200 ? "OK" : "Blocked", a.head, a.body); }
            };
            page = box.new Page(source); shown = id;
            if (!page.loaded()) { stuck = true; throw new Hands.Failed("time", "the page of " + p.name + " did not open"); }
        }
        QuietBox.Page mine = page;
        LangPage.Door d = new LangPage.Door() {
            @Override public String say(String script) throws Hands.Failed {
                String value = mine.value(script, CALL_MS); if (value == null) { stuck = true; throw new Hands.Failed("time", "the page engine does not answer"); }
                try { return new JSONArray("[" + value + "]").optString(0, "null"); } catch (JSONException e) { return "null"; }
            }
            @Override public void rest(long ms) throws Hands.Failed { box.rest(ms); }
        };
        LangPage.up(d, p); return d;
    }

    /** The requests of a worker reach the page's own client since version 130. In case a phone does it the older way, the same answers wait there too, for this one address. */
    private static void workers(QuietBox.Source source) {
        new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> {
            try {
                ServiceWorkerController.getInstance().setServiceWorkerClient(source == null ? null : new ServiceWorkerClient() {
                    @Override public WebResourceResponse shouldInterceptRequest(WebResourceRequest r) { String url = String.valueOf(r.getUrl()); return url.startsWith(LangPage.HOME) ? source.answer(url) : null; }
                });
            } catch (RuntimeException | LinkageError ignored) {}
        });
    }
}
