package org.genesis.preview;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: a second opinion while the owner waits in the open window: "are you sure?", "ask the others", or the button under an answer.
 * Her head (native_team.py) says what comes next, the hands do it, one step after the other: first she answers the question anew without looking at
 * her answer, then a guest of her team answers it without seeing hers. One model is in memory at a time, so they change at most once.
 *
 * A new message of the owner goes first and never waits for a guest: {@link #giveWay} ends this after the current word, and she gets the rest by herself later.
 * Everything runs on the thread that calls {@link #words} or {@link #about}; giveWay and stop may come from any thread and return at once.
 * Made by {@link Guests#opinion}. No Android in here, so it is tested on a computer.
 */
final class Opinion {
    /** Her head: the Python side. */
    interface Core { JSONObject ask(String command, JSONObject data) throws Exception; }

    private static volatile Opinion now;

    private final Core core; private final Hands hands; private final BooleanSupplier stopped; private final Consumer<String> line;
    private volatile boolean gaveWay, ended;

    /** stopped: the owner pressed Stop. line: what goes on right now, empty when it is over. */
    Opinion(Core core, Hands hands, BooleanSupplier stopped, Consumer<String> line) { this.core = core; this.hands = hands; this.stopped = stopped; this.line = line; }

    // ---- for the window ----

    /** The owner's words. Null: they ask for no opinion, or there is nothing to check, and the chat answers as always. Otherwise a finished answer like one of the app's tools ("answer", "origin"), or "error". */
    JSONObject words(String text) throws Exception {
        if (text == null || text.length() > 2000 || core.ask("opinion", new JSONObject().put("op", "asked").put("text", text)).optString("wants").isEmpty()) return null;
        return run(new JSONObject().put("text", text));
    }
    /** The button under an answer of hers. */
    JSONObject about(String question, String answer) throws Exception {
        JSONObject r = run(new JSONObject().put("question", question).put("answer", answer));
        return r != null ? r : said(Lang.t("There is nothing in this that I could check.", "Darin ist nichts, was ich prüfen könnte."));
    }

    /** The owner wrote something new while this runs: it makes room, and she goes on with it by herself afterwards. False: nothing runs. */
    static boolean giveWay() { Opinion o = now; if (o == null) return false; o.gaveWay = true; o.hands.stop(); return true; }
    /** The owner pressed Stop. */
    static void stop() { Opinion o = now; if (o != null) { o.ended = true; o.hands.stop(); } }
    static boolean running() { return now != null; }

    // ---- one step after the other ----

    private boolean over() { return ended || stopped.getAsBoolean(); }
    private static JSONObject said(String text) throws JSONException { return new JSONObject().put("answer", text).put("origin", "Team"); }

    /** From the first step to the end. Null: her head sees nothing to check here. */
    private JSONObject run(JSONObject begin) throws Exception {
        now = this;
        try {
            JSONObject next = core.ask("opinion", begin.put("op", "begin").put("can", hands.can()));
            while (true) {
                if (next.has("error")) return next;
                String op = next.optString("op"); if (op.equals("no")) return null; if (op.equals("done")) return next;
                final String what = next.optString("line"); JSONObject back = new JSONObject().put("op", "took").put("id", next.optInt("id")); String why = "";
                hands.ready(true); hands.telling(t -> line.accept(t.isEmpty() ? what : t)); line.accept(what);
                if (over() || gaveWay) why = "stopped";
                else try { Hands.Answer a = hands.ask(next); back.put("text", a.text).put("millis", a.millis).put("tokens", a.tokens); }
                catch (Hands.Failed e) { why = e.why; DiagLog.add("team", "opinion: " + e.why + " " + e.getMessage()); }
                if (over()) { core.ask("opinion", new JSONObject().put("op", "forget")); return new JSONObject().put("error", "Cancelled."); }
                if (gaveWay) return core.ask("opinion", (why.isEmpty() ? back : new JSONObject()).put("op", "later"));          // an answer that is there already is not thrown away
                if (!why.isEmpty() && !"guest".equals(next.optString("who"))) { core.ask("opinion", new JSONObject().put("op", "forget")); return said(trouble(why)); }      // her own model cannot answer now: then there is no opinion at all
                if (!why.isEmpty()) back.put("failed", why);
                next = core.ask("opinion", back);
            }
        } finally { now = null; line.accept(""); }
    }

    private static String trouble(String why) {
        switch (why) {
            case "memory": return Lang.t("There is not enough free memory for a second opinion right now. Close other apps and try again.", "Für eine zweite Meinung ist gerade nicht genug Arbeitsspeicher frei. Schließ andere Apps und versuch es noch einmal.");
            case "stopped": return Lang.t("The phone is too hot for a second opinion. Let it cool down, then try again.", "Das Handy ist für eine zweite Meinung zu heiß. Lass es abkühlen und versuch es dann noch einmal.");
            case "no_model": return Lang.t("I need a language model first. You find it under Settings → Local language model.", "Ich brauche zuerst ein Sprachmodell. Du findest es unter Einstellungen → Lokales Sprachmodell.");
            case "time": return Lang.t("It took too long, so I stopped.", "Es hat zu lange gedauert, deshalb habe ich aufgehört.");
            default: return Lang.t("The second opinion did not work out just now.", "Die zweite Meinung hat gerade nicht geklappt.");
        }
    }
}
