package org.genesis.preview;

import android.content.Context;
import android.os.SystemClock;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.genesis.preview.WorkRules.Why;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: her own work, one small step after the other. Her head says what comes next, her hands do it, the result goes
 * back and is saved there before the next step begins. So she can be interrupted at any moment and loses at most one step.
 * The same loop runs in the background and beside the open window; only the hands and the listener are different.
 *
 * Before every step she checks, in this order: did the owner stop her, was Gen opened, battery, heat, memory, time.
 */
final class SelfWorkLoop {
    /** What the loop tells whoever started it. Everything is called on the thread of run(). */
    interface Events {
        /** What she does right now, one line without content. Empty: nothing at the moment. */
        default void line(String line) {}
        /** Something came out: kind, text, strong, and item, the number of what she stored. */
        default void event(JSONObject event) {}
        /** She wants to tell the owner something. True: the open window has shown it. False: it becomes a notice, as soon as the time is right. */
        default boolean message(JSONObject message) { return false; }
    }
    /** Where things she made are kept. */
    interface Store { String save(JSONObject thing) throws Exception; }
    /** The look at the phone before each step. */
    interface Phone { WorkRules.Now look(); }

    /** With less time than this no new step begins. */
    private static final long LAST_START_MS = 45_000L;
    /** After so many steps in a row that gave nothing, the run ends instead of turning in a circle. */
    private static final int FAULTS = 4;
    /** An answer for the owner may take several steps, a second opinion the most: hers, those of a guest and a look at a page. After so many the usual rules hold again. */
    private static final int ANSWER_STEPS = 14;

    private final Context c;
    private final Hands hands;
    Head head = Head.PYTHON;
    Phone phone;
    Store store;
    private Events events = new Events() {};
    private volatile boolean stop;
    private final ConcurrentLinkedQueue<String[]> inbox = new ConcurrentLinkedQueue<>();
    /** The owner waits for a reply: until it came the battery and the switch for her own work do not end the run. */
    private volatile int answering;
    private boolean inStep, runs;               // guarded by this
    private long warmSince;
    /** She gave the owner a reply in this run, so another message may follow soon. */
    volatile boolean replied;

    /** What the run was: for the diary and for the state the owner sees. */
    volatile Why why = Why.NONE; volatile String detail = "";
    int steps, tokens, firstBattery = -1, lastBattery = -1, heat;
    float warmest = Float.NaN;
    private long wish;

    SelfWorkLoop(Context context, Hands hands) {
        c = context.getApplicationContext(); this.hands = hands;
        phone = () -> SelfWork.now(c);
        store = thing -> MediaKeys.vault(c).save(thing.optString("type"), thing.optString("title"), thing.optString("mime"), thing.optString("prompt"),
            thing.optJSONObject("extra") == null ? new JSONObject() : thing.optJSONObject("extra"), thing.optString("text").getBytes(StandardCharsets.UTF_8)).id;
    }
    SelfWorkLoop report(Events to) { if (to != null) events = to; return this; }

    /** Ends the run: the current word is the last one, the step is handed back as "stopped" and comes again later. */
    synchronized void stop() { stop = true; hands.stop(); }
    boolean stopped() { return stop; }
    /**
     * Ends the run and returns when nothing of hers is running any more, normally after the current word. For the open window:
     * the engine has one Stop for everyone, so an answer for the owner may only begin after her own step has really ended.
     */
    void stopAndWait(long ms) {
        stop(); long end = SystemClock.elapsedRealtime() + ms;
        synchronized (this) { while (runs) { long left = end - SystemClock.elapsedRealtime(); if (left <= 0) return; try { wait(left); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; } } }
    }
    /** The owner answered in a notice. That is the next thing she does; a step of her own makes room at once and comes again later. */
    synchronized void message(String id, String text) { inbox.add(new String[]{id == null ? "" : id, text == null ? "" : text}); if (inStep && answering == 0) hands.stop(); }
    /** An answer of the owner that her head has not seen yet. */
    String[] unread() { return inbox.poll(); }
    /** True while the owner still waits for a reply. */
    boolean owes() { return answering > 0 || !inbox.isEmpty(); }

    /**
     * Works until something ends the run; deadline is a time of SystemClock.elapsedRealtime(). Returns how long to wait until
     * the next look; why() says the reason. When it returns, nothing of hers is running any more.
     */
    long run(long deadline) {
        int faults = 0; synchronized (this) { runs = true; }
        try {
            while ((why = check(deadline)) == Why.NONE) {
                if (!hands.windowOpen()) Say.flush(c, head);                     // what waited for the morning or for the end of a call
                String[] mail = inbox.peek();
                JSONObject next = head.ask("work_next", request(deadline, mail));
                if (next.has("error")) { why = Why.ERROR; detail = "her head answered with an error"; break; }
                if (mail != null) { inbox.poll(); answering = ANSWER_STEPS; }
                take(next, next.optString("id"));                                // small things her head finished by itself, also a reply that needs no model
                if ("idle".equals(next.optString("op"))) {
                    if (!inbox.isEmpty()) continue;
                    settled(); why = Why.IDLE; wish = next.optLong("wait_ms", 30 * WorkRules.MINUTE); detail = next.optString("reason"); break;
                }
                SelfWork.doing(next.optString("what")); events.line(next.optString("line"));
                JSONObject result = step(next); String failed = result.optString("failed");
                steps++;
                JSONObject told = head.ask("work_result", result);
                if (told.has("error")) failed = "error"; else take(told, next.optString("id"));
                if (answering == 1) settled(); else if (answering > 1) answering--;
                if (stop) continue;                                              // the check above names the reason
                if ("memory".equals(failed)) { why = Why.MEMORY; detail = result.optString("detail"); break; }
                boolean madeRoom = "stopped".equals(failed) && !inbox.isEmpty();  // for the owner's message; that is no fault
                faults = failed.isEmpty() || madeRoom ? 0 : faults + 1;
                if (faults >= FAULTS) { why = Why.ERROR; detail = "several steps in a row gave nothing (" + failed + ")"; break; }
            }
            if (why != Why.OPEN && why != Why.ERROR) keepMail();
        } catch (Exception | LinkageError e) {
            why = stop ? Why.STOPPED : Why.ERROR; detail = e.getClass().getSimpleName();
        } finally { synchronized (this) { runs = false; notifyAll(); } }
        SelfWork.doing(""); events.line("");
        return WorkRules.pause(why, heat, wish);
    }

    /** Her head has read the owner's words and has nothing to say to them now; the notice no longer promises a reply. */
    private void settled() { if (answering > 0 && !hands.windowOpen()) Say.read(c); answering = 0; }

    /** The run ends before she could look at an answer of the owner: her head keeps it, so that it is not lost, and comes back to it by itself. */
    private void keepMail() throws Exception {
        for (String[] mail; (mail = inbox.peek()) != null; ) {
            JSONObject next = head.ask("work_next", request(0, mail)); if (next.has("error")) return;
            inbox.poll(); answering = 1; take(next, next.optString("id"));
            if (!"idle".equals(next.optString("op"))) head.ask("work_result", new JSONObject().put("id", next.optString("id")).put("failed", "stopped").put("detail", ""));
        }
    }

    /** The first reason to end now, or NONE. */
    private Why check(long deadline) {
        if (stop) return Why.STOPPED;
        WorkRules.Now n = phone.look();
        if (firstBattery < 0) firstBattery = n.battery;
        lastBattery = n.battery; heat = n.heat; n.working = steps > 0; n.lost = firstBattery < 0 || n.battery < 0 ? 0 : firstBattery - n.battery;
        long clock = SystemClock.elapsedRealtime(); if (n.heat < WorkRules.WARM) warmSince = 0; else if (warmSince == 0) warmSince = clock;
        n.warmMs = warmSince == 0 ? 0 : clock - warmSince;
        if (n.celsius > warmest || Float.isNaN(warmest)) warmest = n.celsius;
        last = n;
        // The owner wrote and waits: only a phone that is far too warm, or an opened window, comes before that.
        if (owes()) return n.heat >= WorkRules.TOO_HOT ? Why.WARM : n.open && !hands.windowOpen() ? Why.OPEN : Why.NONE;
        Why w = hands.windowOpen() ? WorkRules.body(n) : WorkRules.why(n);
        if (w != Why.NONE) return w;
        return deadline - clock < LAST_START_MS ? Why.TIME : Why.NONE;
    }
    private WorkRules.Now last;

    private JSONObject request(long deadline, String[] mail) throws JSONException {
        WorkRules.Now n = last;
        JSONObject r = new JSONObject().put("can", hands.can()).put("model", hands.model()).put("open", hands.windowOpen()).put("left_ms", Math.max(0, deadline - SystemClock.elapsedRealtime()))
            .put("battery", n.battery).put("plugged", n.plugged).put("screen_on", n.screenOn).put("free_mb", n.freeMb);
        if (!Float.isNaN(n.celsius)) r.put("celsius", Math.round(n.celsius * 10) / 10.0);
        if (mail != null) r.put("message", new JSONObject().put("id", mail[0]).put("text", mail[1]));
        return r;
    }

    /** Does one step. Whatever happens, there is a result her head can save. */
    private JSONObject step(JSONObject next) throws JSONException {
        JSONObject r = new JSONObject().put("id", next.optString("id")).put("model", hands.model());
        synchronized (this) {
            if (stop || answering == 0 && !inbox.isEmpty()) return r.put("failed", "stopped").put("detail", "");      // stopped, or the owner wrote just now
            hands.ready(answering > 0); inStep = true;
        }
        hands.telling(text -> events.line(text.isEmpty() ? next.optString("line") : text));
        try {
            switch (next.optString("op")) {
                case "ask": {
                    Hands.Answer a = hands.ask(next); tokens += a.tokens;
                    r.put("text", a.text).put("millis", a.millis).put("tokens", a.tokens).put("finish", a.finish);
                    JSONArray sure = numbers(a.sure); if (sure != null) r.put("sure", sure);
                    return r;
                }
                case "web": {                                                              // "hub": calls to the model library instead of a search, see Hub
                    JSONArray hub = next.optJSONArray("hub"); return r.put("pages", hub != null ? hands.web(list(hub), 0) : hands.web(list(next.optJSONArray("queries")), Math.max(1, next.optInt("per_query", 3))));
                }
                case "run": {
                    String lang = next.optString("lang"); List<String> inputs = list(next.optJSONArray("inputs"));
                    return r.put("outputs", lang.isEmpty() || lang.equals("js") ? hands.run(next.optString("html"), inputs) : hands.runLang(lang, next.optString("code"), inputs));
                }
                case "open": return r.put("errors", hands.open(next.optString("html")));
                default: return r.put("failed", "error").put("detail", "a step I do not know");
            }
        } catch (Hands.Failed e) { return r.put("failed", stop ? "stopped" : e.why).put("detail", e.getMessage());
        } catch (OutOfMemoryError e) { return r.put("failed", "memory").put("detail", "out of memory");
        } catch (RuntimeException | LinkageError e) { return r.put("failed", stop ? "stopped" : "error").put("detail", e.getClass().getSimpleName());
        } finally { synchronized (this) { inStep = false; } }
    }

    /** What came out of a step, or what her head finished without one: things to keep, lines for the diary, words for the owner. One of them that fails never takes the others with it. */
    private void take(JSONObject told, String step) throws Exception {
        JSONArray all = told.optJSONArray("events");
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject e = all.optJSONObject(i); if (e == null) continue;
            JSONObject thing = e.optJSONObject("save");
            if (thing != null) {
                String item = ""; try { item = store.save(thing); } catch (Exception x) { DiagLog.add("own", "could not keep a creation: " + x.getClass().getSimpleName()); }
                head.ask("work_saved", new JSONObject().put("id", step).put("item", item));
                e.put("item", item);
            }
            JSONObject message = e.optJSONObject("message");
            if (message != null) { boolean reply = answering > 0; answering = 0; replied |= reply; if (!events.message(message)) Say.tell(c, head, message, reply); }
            events.event(e);
        }
    }

    private static List<String> list(JSONArray a) { List<String> out = new ArrayList<>(); for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i)); return out; }
    /** Numbers for JSON, or null when there are none; JSON knows no infinity. */
    private static JSONArray numbers(float[] v) throws JSONException {
        if (v == null) return null;
        JSONArray a = new JSONArray();
        for (float x : v) { if (Float.isNaN(x) || Float.isInfinite(x)) return null; a.put(Math.round(x * 10000.0) / 10000.0); }
        return a;
    }
}
