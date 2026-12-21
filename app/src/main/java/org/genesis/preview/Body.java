package org.genesis.preview;

import android.app.ActivityManager;
import android.app.AppOpsManager;
import android.app.usage.NetworkStats;
import android.app.usage.NetworkStatsManager;
import android.app.usage.StorageStats;
import android.app.usage.StorageStatsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import android.os.StatFs;
import android.os.SystemClock;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Update 52: measures the phone Gen lives in. Battery, heat, working memory, storage, running time and her own
 * endings need no permission. What other apps do (time in use, data, size) is only read when the owner has
 * switched on Android's "Usage access" for Gen himself. Android does not show a normal app the battery use or
 * working memory of other apps, so she does not claim to know them. Measurements stay in a small file on the
 * phone and are never sent.
 */
final class Body {
    private Body() {}
    static final String PREF = "genesis_body", WATCH = "watch";
    private static final Object LOCK = new Object();

    static boolean watching(Context c) { return c.getSharedPreferences(PREF, 0).getBoolean(WATCH, true); }
    static void watch(Context c, boolean on) { c.getSharedPreferences(PREF, 0).edit().putBoolean(WATCH, on).apply(); }
    private static File file(Context c) { File d = new File(c.getFilesDir(), "body"); if (!d.isDirectory()) d.mkdirs(); return new File(d, "samples.json"); }

    /** One measurement of the phone, right now. */
    static JSONObject sample(Context c) {
        JSONObject o = new JSONObject();
        try {
            o.put("t", System.currentTimeMillis()); o.put("up", SystemClock.elapsedRealtime());
            Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (b != null) {
                int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (level >= 0 && scale > 0) o.put("level", level * 100 / scale);
                int status = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
                o.put("charging", status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL || b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0);
                o.put("temp", b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)); o.put("health", b.getIntExtra(BatteryManager.EXTRA_HEALTH, 2));
            }
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            if (am != null) { ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo(); am.getMemoryInfo(m); o.put("ram_total", m.totalMem); o.put("ram_avail", m.availMem); o.put("low", m.lowMemory); }
            try { StatFs s = new StatFs(c.getFilesDir().getPath()); o.put("phone_free", s.getAvailableBytes()); o.put("phone_total", s.getTotalBytes()); } catch (RuntimeException ignored) {}
            File card = StorageHome.card(c);
            if (card != null) try { StatFs s = new StatFs(card.getPath()); o.put("card_free", s.getAvailableBytes()); o.put("card_total", s.getTotalBytes()); } catch (RuntimeException ignored) {}
            if (Build.VERSION.SDK_INT >= 29) { PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE); if (pm != null) o.put("thermal", pm.getCurrentThermalStatus()); }
        } catch (Exception ignored) {}
        return o;
    }

    static JSONArray samples(Context c) {
        synchronized (LOCK) {
            File f = file(c); if (!f.isFile() || f.length() > 2 * 1024 * 1024) return new JSONArray();
            try (FileInputStream in = new FileInputStream(f)) { byte[] data = new byte[(int) f.length()]; int n = 0, r; while (n < data.length && (r = in.read(data, n, data.length - n)) > 0) n += r; return new JSONArray(new String(data, 0, n, StandardCharsets.UTF_8)); }
            catch (Exception e) { return new JSONArray(); }
        }
    }

    /** Measures and remembers. Measurements closer than ten minutes replace each other, so the file stays small. */
    static JSONArray record(Context c) {
        synchronized (LOCK) {
            JSONArray all = samples(c); JSONObject now = sample(c); long t = now.optLong("t");
            JSONObject last = all.length() == 0 ? null : all.optJSONObject(all.length() - 1);
            if (last != null && t - last.optLong("t") < 10 * 60000L && t >= last.optLong("t")) all.remove(all.length() - 1);
            all.put(now); all = BodyRules.trim(all, t);
            File f = file(c), tmp = new File(f.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(all.toString().getBytes(StandardCharsets.UTF_8)); } catch (Exception e) { return all; }
            if (!tmp.renameTo(f)) tmp.delete();
            return all;
        }
    }

    /** Why Gen herself ended lately (Android 11 and newer keep this list for every app about itself). */
    static JSONArray exits(Context c) {
        JSONArray out = new JSONArray();
        if (Build.VERSION.SDK_INT < 30) return out;
        try {
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE); if (am == null) return out;
            for (android.app.ApplicationExitInfo e : am.getHistoricalProcessExitReasons(c.getPackageName(), 0, 24)) {
                int r = e.getReason();
                String kind = r == android.app.ApplicationExitInfo.REASON_LOW_MEMORY ? "low_memory" : r == android.app.ApplicationExitInfo.REASON_CRASH || r == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE ? "crash" : r == android.app.ApplicationExitInfo.REASON_ANR ? "frozen" : "";
                if (!kind.isEmpty()) out.put(new JSONObject().put("t", e.getTimestamp()).put("kind", kind));
            }
        } catch (Exception ignored) {}
        return out;
    }

    /** Has the owner switched on Android's usage access for Gen? */
    static boolean usageAllowed(Context c) {
        try {
            AppOpsManager ops = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE); if (ops == null) return false;
            int mode = Build.VERSION.SDK_INT >= 29 ? ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.getPackageName()) : ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), c.getPackageName());
            return mode == AppOpsManager.MODE_ALLOWED;
        } catch (RuntimeException e) { return false; }
    }

    private static String label(PackageManager pm, String pkg) {
        try { CharSequence l = pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)); if (l != null && l.length() > 0) return l.toString(); } catch (Exception ignored) {}
        return pkg;
    }

    private static List<Map.Entry<String, Long>> top(Map<String, Long> m, int n) {
        List<Map.Entry<String, Long>> l = new ArrayList<>(m.entrySet());
        Collections.sort(l, (a, b) -> Long.compare(b.getValue(), a.getValue()));
        return l.size() > n ? l.subList(0, n) : l;
    }

    private static Map<String, Long> data(Context c, long from, long to) {
        Map<String, Long> out = new HashMap<>();
        NetworkStatsManager nm = (NetworkStatsManager) c.getSystemService(Context.NETWORK_STATS_SERVICE); if (nm == null) return out;
        PackageManager pm = c.getPackageManager();
        for (int type : new int[]{android.net.ConnectivityManager.TYPE_WIFI, android.net.ConnectivityManager.TYPE_MOBILE}) {
            NetworkStats stats = null;
            try {
                stats = nm.querySummary(type, null, from, to); NetworkStats.Bucket b = new NetworkStats.Bucket();
                while (stats.hasNextBucket()) {
                    stats.getNextBucket(b); long bytes = b.getRxBytes() + b.getTxBytes(); if (bytes <= 0) continue;
                    String[] names = pm.getPackagesForUid(b.getUid()); if (names == null || names.length == 0) continue;
                    Long had = out.get(names[0]); out.put(names[0], (had == null ? 0 : had) + bytes);
                }
            } catch (Exception ignored) {
            } finally { if (stats != null) try { stats.close(); } catch (Exception ignored) {} }
        }
        return out;
    }

    /** When each app was on the screen between from and to, from Android's usage events. Only with usage access. */
    private static Map<String, List<long[]>> onScreen(Context c, long from, long to) {
        Map<String, List<long[]>> out = new HashMap<>();
        try {
            UsageStatsManager um = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE); if (um == null) return out;
            android.app.usage.UsageEvents events = um.queryEvents(from, to); android.app.usage.UsageEvents.Event e = new android.app.usage.UsageEvents.Event();
            Map<String, Long> open = new HashMap<>(); int seen = 0;
            while (events != null && events.hasNextEvent() && seen++ < 60000) {
                events.getNextEvent(e); String pkg = e.getPackageName(); if (pkg == null) continue;
                if (e.getEventType() == 1) { if (!open.containsKey(pkg)) open.put(pkg, e.getTimeStamp()); }// came to the screen
                else if (e.getEventType() == 2 || e.getEventType() == 23) { Long start = open.remove(pkg); if (start != null && e.getTimeStamp() > start) { List<long[]> l = out.get(pkg); if (l == null) { l = new ArrayList<>(); out.put(pkg, l); } l.add(new long[]{start, e.getTimeStamp()}); } }// left the screen
            }
            for (Map.Entry<String, Long> still : open.entrySet()) { List<long[]> l = out.get(still.getKey()); if (l == null) { l = new ArrayList<>(); out.put(still.getKey(), l); } l.add(new long[]{still.getValue(), to}); }
        } catch (Exception ignored) {}
        return out;
    }

    /** Her estimate of which apps the battery went to in the last day. */
    private static List<String> batteryLines(Context c, JSONArray samples, long now) {
        List<String> lines = new ArrayList<>(); PackageManager pm = c.getPackageManager();
        try {
            Map<String, Double> blame = BodyRules.blame(samples, onScreen(c, now - BodyRules.DAY, now), now - BodyRules.DAY, now + 1);
            double total = 0; for (Double v : blame.values()) total += v; if (total < 3) return lines;
            List<Map.Entry<String, Double>> l = new ArrayList<>(blame.entrySet()); Collections.sort(l, (a, b) -> Double.compare(b.getValue(), a.getValue()));
            lines.add(Lang.t("Where the battery went, last 24 hours (my estimate, ", "Wohin der Akku ging, letzte 24 Stunden (meine Schätzung, ") + Math.round(total) + Lang.t(" % measured unplugged):", " % ohne Ladekabel gemessen):"));
            int shown = 0;
            for (Map.Entry<String, Double> e : l) { if (e.getValue() < 0.5 || shown++ >= 6) continue; lines.add("  • " + (e.getKey().isEmpty() ? Lang.t("Screen off and background", "Bildschirm aus und Hintergrund") : label(pm, e.getKey())) + " · " + Lang.t("about ", "etwa ") + BodyRules.one(e.getValue()) + " %"); }
        } catch (Exception ignored) {}
        return lines;
    }

    /** What the apps did. Lines for the report; warnings go into the list given. Only with usage access. */
    static List<String> apps(Context c, long now, List<BodyRules.Finding> warnings) {
        List<String> lines = new ArrayList<>(); PackageManager pm = c.getPackageManager();
        try {
            UsageStatsManager um = (UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            Map<String, UsageStats> day = um == null ? null : um.queryAndAggregateUsageStats(now - BodyRules.DAY, now);
            if (day != null && !day.isEmpty()) {
                Map<String, Long> front = new HashMap<>(), back = new HashMap<>();
                for (Map.Entry<String, UsageStats> e : day.entrySet()) {
                    long f = e.getValue().getTotalTimeInForeground(); if (f >= 60000) front.put(e.getKey(), f);
                    if (Build.VERSION.SDK_INT >= 29) { long s = e.getValue().getTotalTimeForegroundServiceUsed(); if (s >= 10 * 60000L && !e.getKey().equals(c.getPackageName())) back.put(e.getKey(), s); }
                }
                if (!front.isEmpty()) { lines.add(Lang.t("Most used apps, last 24 hours:", "Meistgenutzte Apps, letzte 24 Stunden:")); for (Map.Entry<String, Long> e : top(front, 5)) lines.add("  • " + label(pm, e.getKey()) + " · " + BodyRules.span(e.getValue())); }
                if (!back.isEmpty()) { lines.add(Lang.t("Longest at work in the background, last 24 hours:", "Am längsten im Hintergrund tätig, letzte 24 Stunden:")); for (Map.Entry<String, Long> e : top(back, 5)) lines.add("  • " + label(pm, e.getKey()) + " · " + BodyRules.span(e.getValue())); }
            }
        } catch (Exception ignored) {}
        try {
            Map<String, Long> last = data(c, now - BodyRules.DAY, now), before = data(c, now - 7 * BodyRules.DAY, now - BodyRules.DAY);
            if (!last.isEmpty()) {
                lines.add(Lang.t("Most internet data, last 24 hours:", "Meiste Internetdaten, letzte 24 Stunden:"));
                for (Map.Entry<String, Long> e : top(last, 5)) {
                    Long old = before.get(e.getKey()); boolean odd = !before.isEmpty() && BodyRules.unusualData(e.getValue(), old == null ? 0 : old);
                    lines.add("  • " + label(pm, e.getKey()) + " · " + BodyRules.size(e.getValue()) + (odd ? Lang.t("  ← unusual", "  ← ungewöhnlich") : ""));
                    if (odd) warnings.add(new BodyRules.Finding(BodyRules.WARN, "data:" + e.getKey(), label(pm, e.getKey()) + Lang.t(" used ", " hat in einem Tag ") + BodyRules.size(e.getValue()) + Lang.t(" of data in one day, far more than on its usual day.", " Daten verbraucht, weit mehr als an einem üblichen Tag.")));
                }
            }
        } catch (Exception ignored) {}
        try {
            List<String> fresh = new ArrayList<>(); Map<String, Long> sizes = new HashMap<>();
            StorageStatsManager sm = Build.VERSION.SDK_INT >= 26 ? (StorageStatsManager) c.getSystemService(Context.STORAGE_STATS_SERVICE) : null;
            for (PackageInfo p : pm.getInstalledPackages(0)) {
                if (p.applicationInfo == null || (p.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0 && (p.applicationInfo.flags & ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0) continue;
                if (!p.packageName.equals(c.getPackageName())) {
                    if (now - p.firstInstallTime < 3 * BodyRules.DAY) fresh.add(label(pm, p.packageName) + Lang.t(" (new)", " (neu)"));
                    else if (now - p.lastUpdateTime < 3 * BodyRules.DAY) fresh.add(label(pm, p.packageName) + Lang.t(" (updated)", " (aktualisiert)"));
                }
                if (sm != null && Build.VERSION.SDK_INT >= 26) try { StorageStats s = sm.queryStatsForPackage(android.os.storage.StorageManager.UUID_DEFAULT, p.packageName, android.os.Process.myUserHandle()); sizes.put(p.packageName, s.getAppBytes() + s.getDataBytes() + s.getCacheBytes()); } catch (Exception ignored) {}
            }
            if (!sizes.isEmpty()) { lines.add(Lang.t("Largest apps on the phone:", "Größte Apps auf dem Handy:")); for (Map.Entry<String, Long> e : top(sizes, 5)) lines.add("  • " + label(pm, e.getKey()) + " · " + BodyRules.size(e.getValue())); }
            if (!fresh.isEmpty()) { lines.add(Lang.t("New or updated in the last 3 days (first suspects if the phone changed):", "Neu oder aktualisiert in den letzten 3 Tagen (erste Verdächtige, wenn sich das Handy verändert hat):")); for (int i = 0; i < Math.min(8, fresh.size()); i++) lines.add("  • " + fresh.get(i)); }
        } catch (Exception ignored) {}
        return lines;
    }

    static final class Report { int level; String text = ""; String headline = ""; }

    /** Measures now and writes the full report. Call off the main thread. */
    static Report report(Context c) {
        long now = System.currentTimeMillis(); JSONArray samples = record(c);
        List<BodyRules.Finding> findings = BodyRules.judge(samples, exits(c), now);
        boolean allowed = usageAllowed(c); List<String> appLines = allowed ? apps(c, now, findings) : new ArrayList<String>();
        if (allowed) appLines.addAll(0, batteryLines(c, samples, now));
        Report r = new Report(); r.level = BodyRules.worst(findings);
        StringBuilder s = new StringBuilder();
        r.headline = r.level == BodyRules.SERIOUS ? Lang.t("Something needs your attention.", "Etwas braucht deine Aufmerksamkeit.") : r.level == BodyRules.WARN ? Lang.t("Mostly fine, with points to look at.", "Im Großen in Ordnung, mit Punkten zum Ansehen.") : Lang.t("Everything looks fine.", "Alles sieht gut aus.");
        s.append(r.headline).append("\n");
        for (int level = BodyRules.SERIOUS; level >= BodyRules.INFO; level--) for (BodyRules.Finding f : findings) if (f.level == level) s.append("\n").append(level == BodyRules.SERIOUS ? "🔴 " : level == BodyRules.WARN ? "🟡 " : "🟢 ").append(f.text);
        s.append("\n");
        if (allowed) { if (appLines.isEmpty()) s.append("\n").append(Lang.t("Android gave me no app figures yet.", "Android hat mir noch keine App-Zahlen gegeben.")); for (String line : appLines) s.append("\n").append(line); }
        else s.append("\n").append(Lang.t("Apps: to see which apps are used most, load the most data and are largest, switch on \"Usage access\" for Gen. The button below opens that Android page.", "Apps: Damit ich sehe, welche Apps am meisten genutzt werden, die meisten Daten laden und am größten sind, schalte den „Nutzungszugriff“ für Gen ein. Der Knopf unten öffnet diese Android-Seite."));
        List<String> week = BodyRules.week(samples, exits(c), now);
        if (week != null) { s.append("\n"); for (String line : week) s.append("\n").append(line); }
        s.append("\n\n").append(Lang.t("Measurements so far: ", "Messwerte bisher: ")).append(samples.length()).append(Lang.t(". The longer I watch, the better I know what is usual.", ". Je länger ich beobachte, desto besser weiß ich, was üblich ist."));
        s.append("\n").append(Lang.t("Limit: Android does not show me the battery use or working memory of single other apps. The battery list above is my own estimate from what was on the screen while the battery dropped. Android's exact figures: the button \"Android's battery page\", and for memory Settings → Battery and device care → Memory.", "Grenze: Android zeigt mir nicht den Akkuverbrauch oder Arbeitsspeicher einzelner anderer Apps. Die Akku-Liste oben ist meine eigene Schätzung aus dem, was auf dem Bildschirm war, während der Akku sank. Androids genaue Zahlen: der Knopf „Androids Akku-Seite“, und für den Speicher Einstellungen → Akku und Gerätewartung → Arbeitsspeicher."));
        r.text = s.toString();
        return r;
    }

    /** The weekly report when one is due (seven days after the last one), else null. Marks it as given. */
    static String weekDue(Context c) {
        android.content.SharedPreferences p = c.getSharedPreferences(PREF, 0); long now = System.currentTimeMillis();
        if (now - p.getLong("week_time", 0) < 7 * BodyRules.DAY) return null;
        List<String> week = BodyRules.week(samples(c), exits(c), now); if (week == null) return null;
        StringBuilder s = new StringBuilder(); for (String line : week) s.append(s.length() == 0 ? "" : "\n").append(line);
        p.edit().putLong("week_time", now).putBoolean("week_new", true).apply();
        return s.toString();
    }

    /** The numbers she gives her own brain when the owner asks about the phone: the report without the hints for the owner. */
    static String forAnswer(Context c) {
        String text = report(c).text; int cut = text.indexOf(Lang.t("Measurements so far: ", "Messwerte bisher: "));
        return (cut > 0 ? text.substring(0, cut) : text).trim();
    }

    /** The serious findings of the stored measurements plus one new one; cheap, for the background watch. */
    static List<BodyRules.Finding> serious(Context c) {
        List<BodyRules.Finding> out = new ArrayList<>();
        for (BodyRules.Finding f : BodyRules.judge(record(c), exits(c), System.currentTimeMillis())) if (f.level == BodyRules.SERIOUS) out.add(f);
        return out;
    }
}
