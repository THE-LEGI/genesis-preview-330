package org.genesis.preview;

import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Update 52: the rules of the body check, with made-up measurements. */
public final class BodyRulesTest {
    private static int n;
    private static void ok(boolean value, String label) { if (!value) throw new AssertionError(label); n++; System.out.println("PASS " + label); }
    static final long NOW = 1800000000000L, H = BodyRules.HOUR, GB = 1073741824L;
    private static JSONObject s(long t, int level, boolean charging) throws Exception {
        return new JSONObject().put("t", t).put("level", level).put("charging", charging).put("temp", 300).put("health", 2).put("ram_total", 8 * GB).put("ram_avail", 3 * GB).put("low", false).put("phone_free", 60 * GB).put("phone_total", 128 * GB).put("card_free", 200 * GB).put("card_total", 250 * GB).put("thermal", 0).put("up", 5 * H);
    }
    private static Finding find(List<BodyRules.Finding> l, String key) { for (BodyRules.Finding f : l) if (f.key.equals(key)) return new Finding(f); return null; }
    static final class Finding { final int level; final String text; Finding(BodyRules.Finding f) { level = f.level; text = f.text; } }

    public static void main(String[] args) throws Exception {
        Lang.set(Lang.ENGLISH, "en");
        // a calm week: 2 % per hour, then the same in the last hours
        JSONArray calm = new JSONArray(); int level = 100;
        for (long t = NOW - 40 * H; t <= NOW; t += H) { calm.put(s(t, Math.max(level, 20), false)); level -= 2; }
        List<BodyRules.Finding> f = BodyRules.judge(calm, null, NOW);
        ok(BodyRules.worst(f) == BodyRules.INFO, "a healthy phone gives no warning");
        ok(Math.abs(BodyRules.drain(calm, NOW - 6 * H, NOW + 1) - 2.0) < 0.01, "battery use is percent per hour");
        ok(find(f, "drain").text.contains("2.0 % per hour"), "the report names the battery use");
        // the last hours drain four times faster than usual
        JSONArray fast = new JSONArray(); level = 100;
        for (long t = NOW - 30 * H; t <= NOW; t += H) { fast.put(s(t, Math.max(level, 1), false)); level -= t >= NOW - 6 * H ? 8 : 2; }
        ok(find(BodyRules.judge(fast, null, NOW), "drain").level == BodyRules.WARN, "much faster battery use than usual is a warning");
        // charging time is not counted as use, and a rising level is ignored
        JSONArray charge = new JSONArray(); charge.put(s(NOW - 3 * H, 50, true)).put(s(NOW - 2 * H, 80, true)).put(s(NOW - H, 90, false)).put(s(NOW, 95, false));
        ok(BodyRules.drain(charge, NOW - 6 * H, NOW + 1) < 0, "charging is not battery use");
        // a long gap (phone was off) is not counted
        JSONArray gap = new JSONArray(); gap.put(s(NOW - 10 * H, 90, false)).put(s(NOW, 10, false));
        ok(BodyRules.drain(gap, NOW - 12 * H, NOW + 1) < 0, "a gap of many hours is not guessed across");
        // heat
        JSONArray hot = new JSONArray(); hot.put(s(NOW, 60, false).put("temp", 461));
        ok(find(BodyRules.judge(hot, null, NOW), "temp").level == BodyRules.SERIOUS, "46 degrees is serious");
        hot = new JSONArray(); hot.put(s(NOW, 60, false).put("temp", 410).put("thermal", 2));
        f = BodyRules.judge(hot, null, NOW);
        ok(find(f, "temp").level == BodyRules.WARN && find(f, "thermal").level == BodyRules.WARN, "41 degrees and a slowing phone are warnings");
        // working memory
        JSONArray ram = new JSONArray(); ram.put(s(NOW, 60, false).put("ram_avail", GB / 2));
        ok(find(BodyRules.judge(ram, null, NOW), "ram").level == BodyRules.WARN, "nearly full working memory is a warning");
        // storage
        JSONArray full = new JSONArray(); full.put(s(NOW, 60, false).put("phone_free", GB));
        ok(find(BodyRules.judge(full, null, NOW), "storage").level == BodyRules.SERIOUS, "a nearly full phone is serious");
        JSONArray shrink = new JSONArray(); shrink.put(s(NOW - 20 * H, 60, true)).put(s(NOW, 60, true).put("phone_free", 55 * GB));
        ok(find(BodyRules.judge(shrink, null, NOW), "storage_fast") != null, "5 GB lost in a day is noticed");
        // the card went missing
        JSONArray card = new JSONArray(); JSONObject without = s(NOW, 60, true); without.remove("card_total"); without.remove("card_free");
        card.put(s(NOW - H, 60, true)).put(without);
        ok(find(BodyRules.judge(card, null, NOW), "card").level == BodyRules.WARN, "a missing memory card is a warning");
        // Gen's own endings
        JSONArray exits = new JSONArray().put(new JSONObject().put("t", NOW - H).put("kind", "low_memory")).put(new JSONObject().put("t", NOW - 30 * 24 * H).put("kind", "crash"));
        f = BodyRules.judge(calm, exits, NOW);
        ok(find(f, "gen_memory") != null && find(f, "gen_crash") == null, "her own endings count for seven days only");
        // no data
        ok(BodyRules.judge(new JSONArray(), null, NOW).get(0).key.equals("none"), "no measurements, no claims");
        // trimming
        JSONArray many = new JSONArray(); for (int i = 0; i < 600; i++) many.put(s(NOW - (600 - i) * 60000L, 50, true)); many.put(s(NOW - 9 * 24 * H, 50, true));
        ok(BodyRules.trim(many, NOW).length() <= BodyRules.MAX_SAMPLES, "the measurement file stays small");
        // data outliers
        ok(BodyRules.unusualData(900L << 20, 600L << 20) && !BodyRules.unusualData(200L << 20, 0) && !BodyRules.unusualData(900L << 20, 6000L << 20), "unusual data needs both: much, and much more than usual");
        ok(BodyRules.size(3 * GB / 2).equals("1.5 GB") && BodyRules.span(125 * 60000L).equals("2 h 5 min"), "sizes and times read plainly");
        // battery estimate: 10 % dropped in one hour, app A on screen 30 min, app B 15 min, rest screen off
        JSONArray two = new JSONArray(); two.put(s(NOW - H, 80, false)).put(s(NOW, 70, false));
        java.util.Map<String, List<long[]>> on = new java.util.HashMap<>();
        on.put("a", java.util.Arrays.asList(new long[]{NOW - H, NOW - H / 2})); on.put("b", java.util.Arrays.asList(new long[]{NOW - H / 4, NOW + H}));
        java.util.Map<String, Double> blame = BodyRules.blame(two, on, NOW - 2 * H, NOW + 1);
        ok(Math.abs(blame.get("a") - 5) < 0.01 && Math.abs(blame.get("b") - 2.5) < 0.01 && Math.abs(blame.get("") - 2.5) < 0.01, "the battery estimate shares a drop by time on screen");
        two = new JSONArray(); two.put(s(NOW - H, 80, true)).put(s(NOW, 90, true));
        ok(BodyRules.blame(two, on, NOW - 2 * H, NOW + 1).isEmpty(), "no estimate from charging time");
        // weekly report
        ok(BodyRules.week(two, null, NOW) == null, "no weekly report from a handful of numbers");
        JSONArray weekData = new JSONArray(); level = 100;
        for (long t = NOW - 5 * 24 * H; t <= NOW; t += 2 * H) { weekData.put(s(t, 20 + (level % 80), false).put("temp", t == NOW - 48 * H ? 412 : 300).put("phone_free", (60 - (NOW - t > 60 * H ? 0 : 3)) * GB)); level -= 4; }
        List<String> week = BodyRules.week(weekData, exits, NOW);
        String all = String.join("\n", week);
        ok(week.size() >= 5 && all.contains("41.2 °C (warm)") && all.contains("less by 3.0 GB") && all.contains("closed for low memory 1 time(s)"), "the weekly report names heat, storage change and her own endings");
        // questions about the phone
        ok(BodyRules.asksAboutBody("Why is my phone so slow?") && BodyRules.asksAboutBody("Warum ist mein Akku so schnell leer?") && BodyRules.asksAboutBody("How is the battery health?"), "questions about the phone's state are recognised");
        ok(!BodyRules.asksAboutBody("Which phone should I buy?") && !BodyRules.asksAboutBody("Why is the sky blue?") && !BodyRules.asksAboutBody("Tell me about lithium battery chemistry"), "other questions are left alone");
        Lang.set(Lang.GERMAN, "de");
        ok(find(BodyRules.judge(hot, null, NOW), "temp").text.startsWith("Akkutemperatur"), "German too");
        // Update 78: two serious findings are told together, and a new one is told although another was told an hour ago
        List<BodyRules.Finding> pair = java.util.Arrays.asList(new BodyRules.Finding(BodyRules.SERIOUS, "temp", "Der Akku ist sehr warm."), new BodyRules.Finding(BodyRules.SERIOUS, "storage", "Der Speicher ist fast voll.")); java.util.Map<String, Long> told = new java.util.HashMap<>(); java.util.function.ToLongFunction<String> when = k -> told.getOrDefault(k, 0L);
        ok(BodyRules.worth(pair, when, NOW).size() == 2 && BodyRules.lines(pair).equals("• Der Akku ist sehr warm.\n• Der Speicher ist fast voll.") && BodyRules.lines(pair.subList(0, 1)).equals("Der Akku ist sehr warm."), "every serious finding is told");
        told.put("temp", NOW - H); ok(BodyRules.worth(pair, when, NOW).size() == 2, "a new finding is told, and the old one stays in the notice"); told.put("storage", NOW - 11 * H); ok(BodyRules.worth(pair, when, NOW).isEmpty(), "nothing new: no notice");
        ok(BodyRules.worth(pair, when, NOW + 2 * H).size() == 2 && BodyRules.worth(new java.util.ArrayList<>(), when, NOW).isEmpty(), "after twelve hours again; nothing serious: no notice");
        System.out.println("BodyRulesTest: " + n + " checks passed");
    }
}
