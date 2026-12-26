package org.genesis.preview;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: the sealed page in which a program of another language runs: which file answers which address, what the app says to
 * the page, and what a run means. Nothing of Android is in here, so a real browser on the build computer runs exactly this.
 * LangBox puts it into the page engine of the phone.
 */
final class LangPage {
    private LangPage() {}
    /** A name that ends in .invalid never exists on the internet. A request that is not answered here finds nothing. */
    static final String HOME = "https://pack.invalid/";
    /** A phone in the background may be twenty times slower than a computer, so loading a language and compiling get much time. The owner or the loop can stop them at any moment. */
    private static final int PREPARE_MS = 240_000;
    private static final long LOOK_MS = 120;
    /** This much of an output she reads herself. The same as for JavaScript. */
    static final int MINE = 4000;
    /** A program that prints more than this is stopped. */
    private static final int FLOOD = 400_000;

    // ---- what the page gets ----

    static final class Answer {
        final int status; final String mime, charset; final InputStream body; final Map<String, String> head = new HashMap<>();
        Answer(int status, String mime, String charset, InputStream body, String policy) {
            this.status = status; this.mime = mime; this.charset = charset; this.body = body; head.put("Cache-Control", "no-store"); head.put("X-Content-Type-Options", "nosniff"); if (policy != null) head.put("Content-Security-Policy", policy);
        }
    }
    static String address(String id) { return HOME + id + "/index.html"; }
    /**
     * The page, its script, or a file from the list of this one language. Every other address is refused. The policy goes with each
     * of them, because a worker takes its policy only from the answer to its own file.
     */
    static Answer answer(LangPacks packs, String id, String url) {
        String front = HOME + id + "/";
        if (url != null && url.startsWith(front)) try {
            String place = url.substring(front.length()), policy = packs.pack(id).csp; boolean page = place.equals("index.html");
            if (page || place.equals("runner.js")) return new Answer(200, page ? "text/html" : "text/javascript", "utf-8", new ByteArrayInputStream(packs.asset(id, place)), policy);
            File f = packs.file(id, place); if (f != null) return new Answer(200, mime(place), null, new FileInputStream(f), policy);
        } catch (IOException ignored) {}
        return new Answer(403, "text/plain", "utf-8", new ByteArrayInputStream(new byte[0]), null);
    }
    private static String mime(String place) {
        String end = place.substring(place.lastIndexOf('.') + 1);
        return end.equals("js") || end.equals("mjs") ? "text/javascript" : end.equals("wasm") ? "application/wasm" : end.equals("json") ? "application/json" : "application/octet-stream";
    }

    // ---- what the app says to the page ----

    /** One open page. say: does a line of script and gives back the text that came out of it; it throws when the page is gone or the run was stopped. */
    interface Door { String say(String script) throws Hands.Failed; void rest(long ms) throws Hands.Failed; }
    /** The window in which the owner runs a program. Her own work needs none of it. */
    interface Look { default void running() {} default boolean enough() { return false; } }
    private static final Look NOBODY = new Look() {};

    private static final String UP = "(function(w,g){if(!g)return 'null';if(!w.__genesisUp){w.__genesisUp={};g.load().then(function(){w.__genesisUp={ok:true}},function(e){w.__genesisUp={out:String(e&&e.message||e)}})}return JSON.stringify(w.__genesisUp)})(window,window.__genesisLang)";
    private static final String STOP = "String(window.__genesisLang.stop())";
    private static String start(LangPacks.Pack p, String code, String input, int slower) { return "String(window.__genesisLang.start(" + JSONObject.quote(code) + "," + JSONObject.quote(input) + ",{timeoutMs:" + p.limitMs * slower + ",prepareMs:" + PREPARE_MS + ",maxOutput:" + FLOOD + "}))"; }
    private static String poll(String run) { return "JSON.stringify(window.__genesisLang.poll(" + run + "))"; }

    /** Loads the language into the page. It stays there for all runs in this page. */
    static void up(Door d, LangPacks.Pack p) throws Hands.Failed {
        long end = System.nanoTime() + PREPARE_MS * 1_000_000L;
        for (long wait = 20; ; wait = Math.min(LOOK_MS, wait * 2)) {
            JSONObject r = object(d.say(UP)); if (r == null) throw new Hands.Failed("error", "the page of " + p.name + " did not start");
            if (r.optBoolean("ok")) return;
            if (r.has("out")) throw new Hands.Failed("error", r.optString("out"));
            if (System.nanoTime() > end) throw new Hands.Failed("time", p.name + " was not ready in time");
            d.rest(wait);
        }
    }

    /** One run: ok, out (what it printed, or its fault), printed (what it printed before the fault), ms, and why it was ended: timeout, flood, stopped, crashed. */
    static JSONObject once(Door d, LangPacks.Pack p, String code, String input, int slower, Look look) throws Hands.Failed {
        String run = d.say(start(p, code, input, slower)); if (!run.matches("\\d{1,9}")) throw new Hands.Failed("error", "the page of " + p.name + " did not take the program");
        long end = System.nanoTime() + (2L * PREPARE_MS + (long) p.limitMs * slower) * 1_000_000L; boolean asked = false; look.running();
        for (long wait = 10; ; wait = Math.min(LOOK_MS, wait * 2)) {
            JSONObject r = object(d.say(poll(run)));
            if (r != null) { if (r.optBoolean("loadFailed")) throw new Hands.Failed("error", r.optString("out")); return r; }
            if (!asked && look.enough()) { asked = true; d.say(STOP); wait = 10; }
            if (System.nanoTime() > end) throw new Hands.Failed("time", "the page of " + p.name + " did not end the program");
            d.rest(wait);
        }
    }

    /**
     * Sends every input once through a program: [[input, "ok" or "error", output], …], in the same order. Two things need no second
     * run: a program that does not compile gives the same text for every input, and after two endless runs a third says nothing new.
     */
    static JSONArray run(Door d, LangPacks.Pack p, String code, List<String> inputs, int slower) throws Hands.Failed {
        JSONArray out = new JSONArray(); String same = null; int endless = 0;
        for (String input : inputs) {
            if (same != null) { put(out, input, false, same); continue; }
            JSONObject r = once(d, p, code, input, slower, NOBODY);
            if (r.optBoolean("crashed")) r = once(d, p, code, input, slower, NOBODY);     // the engine fell over: once can be chance, twice is the program
            String text = r.optString("out"); put(out, input, r.optBoolean("ok"), text);
            if (r.optBoolean("ok")) continue;
            if (p.unstarted(text)) same = text;
            if (r.optBoolean("timeout") && ++endless == 2) same = "Not run: the program did not end with two other inputs either.";
        }
        return out;
    }
    private static void put(JSONArray out, String input, boolean ok, String text) { out.put(new JSONArray().put(input).put(ok ? "ok" : "error").put(text.length() > MINE ? text.substring(0, MINE) : text)); }

    /** For the owner: the fault of a run in one plain sentence, or "" when the text of the language itself says it best. */
    static String said(JSONObject r, LangPacks.Pack p) {
        int s = p.limitMs / 1000;
        return r.optBoolean("stopped") ? Lang.t("You stopped it.", "Du hast es gestoppt.")
            : r.optBoolean("timeout") ? Lang.t("It was still running after " + s + " seconds and was stopped. Perhaps a loop never ends.", "Es lief nach " + s + " Sekunden immer noch und wurde gestoppt. Vielleicht endet eine Schleife nie.")
            : r.optBoolean("flood") ? Lang.t("It printed far too much and was stopped. Perhaps a loop never ends.", "Es hat viel zu viel ausgegeben und wurde gestoppt. Vielleicht endet eine Schleife nie.")
            : r.optBoolean("crashed") ? Lang.t("It broke off. Perhaps it needed too much memory.", "Es ist abgebrochen. Vielleicht brauchte es zu viel Speicher.") : "";
    }
    private static JSONObject object(String text) { try { return text == null || text.equals("null") ? null : new JSONObject(text); } catch (JSONException e) { return null; } }
}
