package org.genesis.preview;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: a small piece of work her head leads while the owner looks on: ask the model, read pages, run a program. Her head names one step,
 * her hands do it, what came out goes back, and so on until her head says "done". Used in the open chat; her own work has its own loop
 * (SelfWorkLoop), the workshop its own page. Nothing of Android is needed here, so a test runs every path.
 */
final class Steps {
    private Steps() {}
    interface Core { JSONObject call(String command, JSONObject data) throws Exception; }
    /** No piece of work in the chat needs more. It ends a circle that nobody foresaw. */
    private static final int MOST = 24;

    /**
     * Works until the end and returns the last word of her head: {"op":"done", "end":…}. When a step gives nothing her head is told to let go
     * ("drop") and the end is the reason: stopped, memory, no_model, time, network, pack or error. first: what begins the work.
     */
    static JSONObject run(Core core, String command, JSONObject first, Hands hands, BooleanSupplier stopped, Consumer<String> line) throws Exception {
        JSONObject next = core.call(command, first); String why = "error";
        for (int i = 0; i < MOST; i++) {
            if (next.has("error")) return ended("error").put("detail", next.optString("error"));
            if ("done".equals(next.optString("op"))) return next;
            line.accept(next.optString("line"));
            JSONObject back = new JSONObject().put("op", "took").put("id", next.optInt("id"));
            try {
                hands.ready(true);
                if (stopped.getAsBoolean()) throw new Hands.Failed("stopped", "");
                switch (next.optString("op")) {
                    case "ask": {
                        Hands.Answer a = hands.ask(next);
                        back.put("text", a.text).put("millis", a.millis).put("tokens", a.tokens).put("finish", a.finish);
                        JSONArray sure = numbers(a.sure); if (sure != null) back.put("sure", sure);
                        break;
                    }
                    case "web": back.put("pages", hands.web(list(next.optJSONArray("queries")), Math.max(1, next.optInt("per_query", 3)))); break;
                    case "run": {
                        String lang = next.optString("lang"); List<String> in = list(next.optJSONArray("inputs"));
                        back.put("outputs", lang.isEmpty() || lang.equals("js") ? hands.run(next.optString("html"), in) : hands.runLang(lang, next.optString("code"), in)); break;
                    }
                    case "open": back.put("errors", hands.open(next.optString("html"))); break;
                    default: throw new Hands.Failed("error", "a step I do not know");
                }
            } catch (Hands.Failed e) { why = stopped.getAsBoolean() ? "stopped" : e.why; next = null; break; }
            next = core.call(command, back);
        }
        core.call(command, new JSONObject().put("op", "drop"));
        return ended(why);
    }

    private static JSONObject ended(String why) throws JSONException { return new JSONObject().put("op", "done").put("end", why); }
    private static List<String> list(JSONArray a) { List<String> out = new ArrayList<>(); for (int i = 0; a != null && i < a.length(); i++) out.add(a.optString(i)); return out; }

    /** Numbers for JSON, or null when there are none; JSON knows no infinity. */
    static JSONArray numbers(float[] v) throws JSONException {
        if (v == null) return null;
        JSONArray a = new JSONArray();
        for (float x : v) { if (Float.isNaN(x) || Float.isInfinite(x)) return null; a.put(Math.round(x * 10000.0) / 10000.0); }
        return a;
    }
}
