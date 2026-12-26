package org.genesis.preview;

import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Update 52: Gen watches the phone she lives in (her body). This class only judges numbers that were
 * measured elsewhere; it is pure Java so the rules can be tested without a phone. Every limit is written
 * here in one place. Nothing is sent anywhere.
 */
final class BodyRules {
    private BodyRules() {}
    static final int INFO = 0, WARN = 1, SERIOUS = 2;
    static final long HOUR = 3600000L, DAY = 24 * HOUR, KEEP = 7 * DAY;
    static final int MAX_SAMPLES = 420;

    static final class Finding {
        final int level; final String key, text;
        Finding(int level, String key, String text) { this.level = level; this.key = key; this.text = text; }
    }

    /**
     * Update 78: what a notice has to say. All serious findings together, as soon as one of them was not told in the last twelve hours: a new notice
     * takes the place of the old one, so a single finding would hide the others. Empty when everything was told already.
     */
    static List<Finding> worth(List<Finding> serious, java.util.function.ToLongFunction<String> told, long now) {
        for (Finding f : serious) if (now - told.applyAsLong(f.key) >= 12 * HOUR) return serious;
        return new ArrayList<>();
    }
    /** Several findings below each other, one alone as it is. */
    static String lines(List<Finding> all) {
        if (all.size() == 1) return all.get(0).text;
        StringBuilder out = new StringBuilder(); for (Finding f : all) out.append(out.length() == 0 ? "• " : "\n• ").append(f.text); return out.toString();
    }

    /** Battery use in percent per hour between samples that were both taken unplugged, inside [from, to). -1 when under one hour of data. */
    static double drain(JSONArray samples, long from, long to) {
        double drop = 0, hours = 0;
        for (int i = 1; i < samples.length(); i++) {
            JSONObject a = samples.optJSONObject(i - 1), b = samples.optJSONObject(i); if (a == null || b == null) continue;
            long ta = a.optLong("t"), tb = b.optLong("t");
            if (ta < from || tb >= to || tb <= ta || tb - ta > 3 * HOUR) continue;
            if (a.optBoolean("charging") || b.optBoolean("charging")) continue;
            int la = a.optInt("level", -1), lb = b.optInt("level", -1); if (la < 0 || lb < 0 || lb > la) continue;
            drop += la - lb; hours += (tb - ta) / (double) HOUR;
        }
        return hours < 1 ? -1 : drop / hours;
    }

    static String one(double v) { String s = String.valueOf(Math.round(v * 10) / 10.0); return Lang.german() ? s.replace('.', ',') : s; }
    static String size(long bytes) {
        if (bytes < 0) return "?";
        double gb = bytes / 1073741824.0; if (gb >= 1) return one(gb) + " GB";
        return Math.round(bytes / 1048576.0) + " MB";
    }
    static String span(long ms) {
        long minutes = Math.max(0, ms / 60000), h = minutes / 60, m = minutes % 60;
        return h > 0 ? h + " h " + m + " min" : m + " min";
    }

    /** What the measurements say. samples: oldest first. exits: Gen's own endings ({t, kind}), may be null. */
    static List<Finding> judge(JSONArray samples, JSONArray exits, long now) {
        List<Finding> out = new ArrayList<>();
        JSONObject last = samples == null || samples.length() == 0 ? null : samples.optJSONObject(samples.length() - 1);
        if (last == null) { out.add(new Finding(INFO, "none", Lang.t("No measurements yet.", "Noch keine Messwerte."))); return out; }

        // Battery
        int level = last.optInt("level", -1); boolean charging = last.optBoolean("charging");
        if (level >= 0) out.add(new Finding(INFO, "battery", Lang.t("Battery: ", "Akku: ") + level + " %" + (charging ? Lang.t(", charging", ", lädt") : "")));
        double recent = drain(samples, now - 6 * HOUR, now + 1), usual = drain(samples, now - KEEP, now - 6 * HOUR);
        if (recent >= 0) {
            String line = Lang.t("Battery use, last hours: ", "Akkuverbrauch, letzte Stunden: ") + one(recent) + Lang.t(" % per hour", " % pro Stunde") + (usual >= 0 ? Lang.t(" (usual: ", " (üblich: ") + one(usual) + ")" : "");
            if (usual >= 1 && recent >= 2 * usual && recent >= 6) out.add(new Finding(WARN, "drain", line + Lang.t(". That is much more than usual. Something is using a lot of power.", ". Das ist viel mehr als üblich. Etwas braucht viel Strom.")));
            else if (recent >= 15) out.add(new Finding(WARN, "drain", line + Lang.t(". That is high. Normal for games or video, unusual when the phone just lies there.", ". Das ist viel. Normal bei Spielen oder Video, ungewöhnlich, wenn das Handy nur liegt.")));
            else out.add(new Finding(INFO, "drain", line + "."));
        }
        double temp = last.optInt("temp", 0) / 10.0;
        if (temp > 0) {
            String line = Lang.t("Battery temperature: ", "Akkutemperatur: ") + one(temp) + " °C";
            if (temp >= 45) out.add(new Finding(SERIOUS, "temp", line + Lang.t(". Too hot. Stop charging and heavy apps and let the phone cool down.", ". Zu heiß. Laden und schwere Apps beenden und das Handy abkühlen lassen.")));
            else if (temp >= 40) out.add(new Finding(WARN, "temp", line + Lang.t(". Warm. Heat ages the battery.", ". Warm. Hitze lässt den Akku altern.")));
            else out.add(new Finding(INFO, "temp", line + "."));
        }
        int health = last.optInt("health", 2);
        if (health == 3 || health == 4 || health == 5 || health == 6 || health == 7) {
            String what = health == 3 ? Lang.t("overheated", "überhitzt") : health == 4 ? Lang.t("worn out", "verbraucht") : health == 5 ? Lang.t("over voltage", "Überspannung") : health == 7 ? Lang.t("too cold", "zu kalt") : Lang.t("fault", "Fehler");
            out.add(new Finding(health == 7 ? WARN : SERIOUS, "health", Lang.t("Android reports the battery state as: ", "Android meldet als Akkuzustand: ") + what + "."));
        }
        int thermal = last.optInt("thermal", 0);
        if (thermal >= 3) out.add(new Finding(SERIOUS, "thermal", Lang.t("The phone is very hot and slows itself down.", "Das Handy ist sehr heiß und bremst sich selbst.")));
        else if (thermal == 2) out.add(new Finding(WARN, "thermal", Lang.t("The phone is warm and begins to slow itself down.", "Das Handy ist warm und beginnt, sich zu bremsen.")));

        // Working memory
        long ramTotal = last.optLong("ram_total"), ramFree = last.optLong("ram_avail");
        if (ramTotal > 0) {
            int lowCount = 0, dayCount = 0;
            for (int i = 0; i < samples.length(); i++) { JSONObject s = samples.optJSONObject(i); if (s == null || s.optLong("t") < now - DAY) continue; dayCount++; if (s.optBoolean("low") || (s.optLong("ram_total") > 0 && s.optLong("ram_avail") * 10 < s.optLong("ram_total"))) lowCount++; }
            String line = Lang.t("Working memory free: ", "Arbeitsspeicher frei: ") + size(ramFree) + Lang.t(" of ", " von ") + size(ramTotal);
            if (last.optBoolean("low") || ramFree * 10 < ramTotal) out.add(new Finding(WARN, "ram", line + Lang.t(". Little is free. Apps get closed and the phone feels slow. Closing apps you do not use helps.", ". Wenig ist frei. Apps werden beendet und das Handy wirkt langsam. Ungenutzte Apps schließen hilft.")));
            else if (dayCount >= 6 && lowCount * 10 >= dayCount * 3) out.add(new Finding(WARN, "ram", line + Lang.t(". In the last day it was often nearly full.", ". Am letzten Tag war er oft fast voll.")));
            else out.add(new Finding(INFO, "ram", line + "."));
        }

        // Storage
        long phoneFree = last.optLong("phone_free", -1), phoneTotal = last.optLong("phone_total", 0);
        if (phoneFree >= 0 && phoneTotal > 0) {
            String line = Lang.t("Phone storage free: ", "Handyspeicher frei: ") + Lang.size(phoneFree) + Lang.t(" of ", " von ") + Lang.size(phoneTotal);
            if (phoneFree * 20 < phoneTotal || phoneFree < 1500L * 1048576) out.add(new Finding(SERIOUS, "storage", line + Lang.t(". Nearly full. A full phone gets slow and apps fail.", ". Fast voll. Ein volles Handy wird langsam und Apps versagen.")));
            else if (phoneFree * 10 < phoneTotal) out.add(new Finding(WARN, "storage", line + Lang.t(". Getting full.", ". Wird voll.")));
            else out.add(new Finding(INFO, "storage", line + "."));
            long before = -1;
            for (int i = 0; i < samples.length(); i++) { JSONObject s = samples.optJSONObject(i); if (s != null && s.optLong("t") >= now - DAY && s.optLong("phone_free", -1) >= 0) { before = s.optLong("phone_free"); break; } }
            if (before - phoneFree > 2L * 1073741824) out.add(new Finding(WARN, "storage_fast", Lang.t("The phone storage lost ", "Der Handyspeicher hat in einem Tag ") + Lang.size(before - phoneFree) + Lang.t(" in one day. Something writes a lot.", " verloren. Etwas schreibt viel.")));
        }
        long cardTotal = last.optLong("card_total", 0), cardFree = last.optLong("card_free", -1);
        boolean cardSeen = false; for (int i = 0; i < samples.length(); i++) { JSONObject s = samples.optJSONObject(i); if (s != null && s.optLong("card_total", 0) > 0) { cardSeen = true; break; } }
        if (cardTotal > 0) {
            String line = Lang.t("Memory card free: ", "Speicherkarte frei: ") + Lang.size(cardFree) + Lang.t(" of ", " von ") + Lang.size(cardTotal);
            out.add(new Finding(cardFree * 20 < cardTotal ? WARN : INFO, "card", line + (cardFree * 20 < cardTotal ? Lang.t(". Nearly full.", ". Fast voll.") : ".")));
        } else if (cardSeen) out.add(new Finding(WARN, "card", Lang.t("The memory card is missing. It was there before. My big files and creations are on it.", "Die Speicherkarte fehlt. Vorher war sie da. Meine großen Dateien und Werke liegen darauf.")));

        // Running time
        long up = last.optLong("up", 0);
        if (up > 14 * DAY) out.add(new Finding(INFO, "uptime", Lang.t("The phone has been running for ", "Das Handy läuft seit ") + (up / DAY) + Lang.t(" days without a restart. A restart often makes it faster.", " Tagen ohne Neustart. Ein Neustart macht es oft schneller.")));

        // Gen herself
        if (exits != null) {
            int lowMemory = 0, crashes = 0, frozen = 0;
            for (int i = 0; i < exits.length(); i++) { JSONObject e = exits.optJSONObject(i); if (e == null || e.optLong("t") < now - KEEP) continue; String k = e.optString("kind"); if ("low_memory".equals(k)) lowMemory++; else if ("crash".equals(k)) crashes++; else if ("frozen".equals(k)) frozen++; }
            if (lowMemory > 0) out.add(new Finding(WARN, "gen_memory", Lang.t("In the last 7 days Android closed me ", "In den letzten 7 Tagen hat Android mich ") + lowMemory + Lang.t(" time(s) because working memory ran out.", "-mal beendet, weil der Arbeitsspeicher ausging.")));
            if (crashes > 0) out.add(new Finding(WARN, "gen_crash", Lang.t("In the last 7 days I crashed ", "In den letzten 7 Tagen bin ich ") + crashes + Lang.t(" time(s). Tell Hex, with the error report from Settings.", "-mal abgestürzt. Sag es Hex, mit dem Fehlerbericht aus den Einstellungen.")));
            if (frozen > 0) out.add(new Finding(WARN, "gen_frozen", Lang.t("In the last 7 days I froze ", "In den letzten 7 Tagen bin ich ") + frozen + Lang.t(" time(s) and Android closed me.", "-mal eingefroren und Android hat mich beendet.")));
        }
        return out;
    }

    /**
     * An estimate of where the battery went: every drop between two unplugged measurements is shared out by how long
     * each app was on the screen in that time. What is left (screen off, background) is filed under "". Percent points.
     * This is her own reckoning from her measurements, not Android's per-app figure, and the report says so.
     */
    static java.util.Map<String, Double> blame(JSONArray samples, java.util.Map<String, List<long[]>> onScreen, long from, long to) {
        java.util.Map<String, Double> out = new java.util.HashMap<>();
        for (int i = 1; i < samples.length(); i++) {
            JSONObject a = samples.optJSONObject(i - 1), b = samples.optJSONObject(i); if (a == null || b == null) continue;
            long ta = a.optLong("t"), tb = b.optLong("t");
            if (ta < from || tb > to || tb <= ta || tb - ta > 3 * HOUR || a.optBoolean("charging") || b.optBoolean("charging")) continue;
            int drop = a.optInt("level", -1) - b.optInt("level", -1); if (a.optInt("level", -1) < 0 || b.optInt("level", -1) < 0 || drop <= 0) continue;
            double length = tb - ta, used = 0;
            java.util.Map<String, Double> part = new java.util.HashMap<>();
            for (java.util.Map.Entry<String, List<long[]>> e : onScreen.entrySet()) {
                long overlap = 0; for (long[] seg : e.getValue()) overlap += Math.max(0, Math.min(seg[1], tb) - Math.max(seg[0], ta));
                if (overlap > 0) { part.put(e.getKey(), (double) overlap); used += overlap; }
            }
            double scale = used > length ? length / used : 1;
            for (java.util.Map.Entry<String, Double> e : part.entrySet()) { Double had = out.get(e.getKey()); out.put(e.getKey(), (had == null ? 0 : had) + drop * e.getValue() * scale / length); }
            double rest = drop * Math.max(0, length - used * scale) / length; Double had = out.get(""); out.put("", (had == null ? 0 : had) + rest);
        }
        return out;
    }

    /**
     * Update 54: the week in a few lines. Only when she has watched for at least three days and has 24 measurements;
     * otherwise null, because a "week" from a handful of numbers would be a guess.
     */
    static List<String> week(JSONArray samples, JSONArray exits, long now) {
        long first = Long.MAX_VALUE, last = 0; int count = 0, low = 0, hottest = 0; long leastRam = Long.MAX_VALUE, storageFirst = -1, storageLast = -1;
        for (int i = 0; i < samples.length(); i++) {
            JSONObject s = samples.optJSONObject(i); if (s == null) continue; long t = s.optLong("t"); if (t < now - KEEP || t > now + HOUR) continue;
            count++; first = Math.min(first, t); last = Math.max(last, t);
            hottest = Math.max(hottest, s.optInt("temp", 0));
            long total = s.optLong("ram_total"), free = s.optLong("ram_avail", -1);
            if (total > 0 && free >= 0) { leastRam = Math.min(leastRam, free); if (s.optBoolean("low") || free * 10 < total) low++; }
            long pf = s.optLong("phone_free", -1); if (pf >= 0) { if (storageFirst < 0) storageFirst = pf; storageLast = pf; }
        }
        if (count < 24 || last - first < 3 * DAY) return null;
        List<String> out = new ArrayList<>();
        out.add(Lang.t("My week with this phone (", "Meine Woche mit diesem Handy (") + count + Lang.t(" measurements):", " Messwerte):"));
        double use = drain(samples, now - KEEP, now + 1);
        if (use >= 0) out.add("• " + Lang.t("Battery without cable: on average ", "Akku ohne Kabel: im Schnitt ") + one(use) + Lang.t(" % per hour", " % pro Stunde") + (use >= 10 ? Lang.t(" (high)", " (viel)") : "") + ".");
        if (hottest > 0) out.add("• " + Lang.t("Warmest battery: ", "Wärmster Akku: ") + one(hottest / 10.0) + " °C" + (hottest >= 450 ? Lang.t(" (too hot)", " (zu heiß)") : hottest >= 400 ? Lang.t(" (warm)", " (warm)") : "") + ".");
        if (leastRam != Long.MAX_VALUE) out.add("• " + Lang.t("Least free working memory: ", "Wenigster freier Arbeitsspeicher: ") + size(leastRam) + Lang.t("; nearly full in ", "; fast voll in ") + low + Lang.t(" of ", " von ") + count + Lang.t(" measurements.", " Messwerten."));
        if (storageFirst >= 0 && storageLast >= 0) {
            long change = storageLast - storageFirst;
            out.add("• " + Lang.t("Phone storage: ", "Handyspeicher: ") + Lang.size(storageLast) + Lang.t(" free, ", " frei, ") + (Math.abs(change) < 200L * 1048576 ? Lang.t("about the same as at the start", "etwa wie am Anfang") : (change < 0 ? Lang.t("less by ", "weniger um ") : Lang.t("more by ", "mehr um ")) + Lang.size(Math.abs(change))) + ".");
        }
        int lowMemory = 0, crashes = 0, frozen = 0;
        if (exits != null) for (int i = 0; i < exits.length(); i++) { JSONObject e = exits.optJSONObject(i); if (e == null || e.optLong("t") < now - KEEP) continue; String k = e.optString("kind"); if ("low_memory".equals(k)) lowMemory++; else if ("crash".equals(k)) crashes++; else if ("frozen".equals(k)) frozen++; }
        out.add("• " + (lowMemory + crashes + frozen == 0 ? Lang.t("I ran without being closed by Android and without a crash.", "Ich lief, ohne von Android beendet zu werden und ohne Absturz.") : Lang.t("I was closed for low memory ", "Ich wurde wegen Speichermangel ") + lowMemory + Lang.t(" time(s), crashed ", "-mal beendet, stürzte ") + crashes + Lang.t(" time(s), froze ", "-mal ab, fror ") + frozen + Lang.t(" time(s).", "-mal ein.")));
        return out;
    }

    /** Question words that mean: tell me about the phone's state. Both a phone word and a state word must be there. */
    static final java.util.regex.Pattern BODY_THING = java.util.regex.Pattern.compile("\\b(?:phone|battery|charge|storage|ram|working memory|device|handy|akku|speicher|arbeitsspeicher|ger[äa]t|smartphone)\\b", java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);
    static final java.util.regex.Pattern BODY_STATE = java.util.regex.Pattern.compile("\\b(?:slow|slower|hot|warm|heat|drain\\w*|empty|full|lag\\w*|health|healthy|usage|state|status|how is|how's|why|langsam\\w*|hei[sß]\\w*|leer\\w*|voll\\w*|ruckel\\w*|zustand|verbrauch\\w*|warum|wieso|wie geht)\\b", java.util.regex.Pattern.CASE_INSENSITIVE | java.util.regex.Pattern.UNICODE_CASE);
    static boolean asksAboutBody(String text) { return text != null && text.length() <= 300 && BODY_THING.matcher(text).find() && BODY_STATE.matcher(text).find(); }

    static int worst(List<Finding> findings) { int w = INFO; for (Finding f : findings) w = Math.max(w, f.level); return w; }

    /** Keeps the last seven days and at most MAX_SAMPLES entries. */
    static JSONArray trim(JSONArray samples, long now) {
        JSONArray out = new JSONArray();
        int start = Math.max(0, samples.length() - MAX_SAMPLES);
        for (int i = start; i < samples.length(); i++) { JSONObject s = samples.optJSONObject(i); if (s != null && s.optLong("t") >= now - KEEP && s.optLong("t") <= now + HOUR) out.put(s); }
        return out;
    }

    /** One app that used far more data in the last day than on its average day before: more than 3 times and more than 300 MB. */
    static boolean unusualData(long lastDay, long sixDaysBefore) { return lastDay > 300L * 1048576 && lastDay > 3 * Math.max(1, sixDaysBefore / 6); }
}
