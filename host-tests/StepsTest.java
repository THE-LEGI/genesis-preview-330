package org.genesis.preview;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Update 78: the small steps her head leads in the open chat. Head and hands are played by scripts. */
public final class StepsTest {
    private static int passed;
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); passed++; }

    private static final class Head implements Steps.Core {
        final Deque<JSONObject> says = new ArrayDeque<>(); final List<JSONObject> heard = new ArrayList<>(); boolean circle;
        Head say(String json) { says.add(new JSONObject(json)); return this; }
        public JSONObject call(String command, JSONObject d) { check(command.equals("look"), "the command stays the same"); heard.add(d); if (d.optString("op").equals("drop")) return new JSONObject("{'op':'done'}"); return circle ? new JSONObject("{'op':'open','id':1,'html':'x'}") : says.remove(); }
        JSONObject last() { return heard.get(heard.size() - 1); }
    }
    private static final class Made implements Hands {
        final List<String> did = new ArrayList<>(); String fail = ""; boolean stop; float[] sure = {-0.5f, 0.25f, -1.23456f}; int stopAfter = 99;
        private void does(String what) throws Failed { did.add(what); if (did.size() >= stopAfter) stop = true; if (!fail.isEmpty()) throw new Failed(fail, "x"); }
        public JSONObject can() { return new JSONObject(); }
        public Answer ask(JSONObject s) throws Failed { does("ask " + s.optString("prompt")); Answer a = new Answer(); a.text = "words"; a.finish = "eos"; a.millis = 12; a.tokens = 3; a.sure = sure; return a; }
        public JSONArray web(List<String> q, int per) throws Failed { does("web " + q + " " + per); return new JSONArray("[{'title':'T'}]"); }
        public JSONArray run(String html, List<String> in) throws Failed { does("run " + html + in); return new JSONArray("[['1','ok','2']]"); }
        public JSONArray runLang(String lang, String code, List<String> in) throws Failed { does("lang " + lang + code + in); return new JSONArray(); }
        public JSONArray open(String html) throws Failed { does("open " + html); return new JSONArray(); }
        public void ready(boolean owner) { check(owner, "the owner waits for it"); }
        public void stop() { stop = true; }
    }
    private static JSONObject go(Head h, Made m, List<String> lines) throws Exception { return Steps.run(h, "look", new JSONObject("{'op':'begin','turn':7}"), m, () -> m.stop, lines::add); }

    public static void main(String[] args) throws Exception {
        Head h = new Head().say("{'op':'web','id':1,'line':'I look','queries':['a b'],'per_query':3}").say("{'op':'ask','id':2,'line':'I read','prompt':'P'}").say("{'op':'run','id':3,'html':'H','inputs':['1']}")
            .say("{'op':'run','id':4,'lang':'py','code':'C','inputs':['1']}").say("{'op':'open','id':5,'html':'O'}").say("{'op':'done','end':'fits','turn':7}");
        Made m = new Made(); List<String> lines = new ArrayList<>(); JSONObject r = go(h, m, lines);
        check(r.optString("end").equals("fits") && r.optInt("turn") == 7, "the last word of her head comes back");
        check(m.did.toString().equals("[web [a b] 3, ask P, run H[1], lang pyC[1], open O]"), "every step is done once and in order: " + m.did);
        check(h.heard.get(0).optString("op").equals("begin") && h.heard.get(1).optJSONArray("pages").length() == 1 && h.heard.get(1).optInt("id") == 1, "pages go back with the number of the step");
        JSONObject told = h.heard.get(2); check(told.optString("text").equals("words") && told.optInt("millis") == 12 && told.optInt("tokens") == 3 && told.optJSONArray("sure").toString().equals("[-0.5,0.25,-1.2346]"), "her words, the time and how sure she was: " + told);
        check(h.heard.get(3).optJSONArray("outputs").length() == 1 && h.heard.get(5).has("errors"), "what a program gave goes back");
        check(lines.get(0).equals("I look") && lines.get(1).equals("I read"), "the owner sees what she does");

        for (String why : new String[]{"memory", "network", "no_model", "time", "stopped"}) {
            h = new Head().say("{'op':'ask','id':1,'prompt':'P'}"); m = new Made(); m.fail = why; r = go(h, m, lines);
            check(r.optString("end").equals(why) && r.optString("op").equals("done") && h.last().optString("op").equals("drop"), "a step that gives nothing ends it, and her head lets go: " + why);
        }
        h = new Head().say("{'op':'ask','id':1,'prompt':'P'}").say("{'op':'ask','id':2,'prompt':'Q'}"); m = new Made(); m.stopAfter = 1; r = go(h, m, lines);
        check(r.optString("end").equals("stopped") && m.did.size() == 1 && h.last().optString("op").equals("drop"), "Stop counts before the next step");
        h = new Head().say("{'error':'Web research is disabled.'}"); r = go(h, new Made(), lines); check(r.optString("end").equals("error") && r.optString("detail").contains("disabled") && h.heard.size() == 1, "an error of her head is the end");
        h = new Head().say("{'op':'dance','id':1}"); r = go(h, new Made(), lines); check(r.optString("end").equals("error"), "an unknown step is the end");
        h = new Head(); h.circle = true; m = new Made(); r = go(h, m, lines); check(r.optString("end").equals("error") && m.did.size() == 24, "a circle ends by itself: " + m.did.size());
        check(Steps.numbers(null) == null && Steps.numbers(new float[]{1, Float.NaN}) == null && Steps.numbers(new float[]{1, Float.NEGATIVE_INFINITY}) == null, "JSON knows no infinity");
        System.out.println("StepsTest: " + passed + " checks passed");
    }
}
