package org.genesis.preview;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: the guests on this phone (see GuestStore): where they are, what her head has to know about them, and what the owner does with them:
 * loading one, making one the leader, removing one. Each of these belongs to no window, so it goes on when the page is closed. One at a time.
 *
 * Her chat model stays on the phone itself, because every question needs it at once. A guest is needed now and then and is large, so it lies on the
 * memory card when there is one, whatever the owner chose for the pictures. The engine reads it from there only while it loads it.
 */
final class Guests {
    private Guests() {}

    static File dir(Context c) { return new File(new File(c.getFilesDir(), "genesis-preview"), "native-model"); }
    private static List<File> places; private static long asked;
    /** Where guests may lie: the card first. Asking Android for the card takes a moment, and this is asked before every step of her work. */
    static synchronized List<File> places(Context c) {
        long now = SystemClock.elapsedRealtime(); if (places != null && now - asked < 3000) return places;
        List<File> out = new ArrayList<>(); File card = StorageHome.card(c); if (card != null) out.add(new File(card, "guests")); out.add(new File(c.getFilesDir(), "guests")); places = out; asked = now; return out;
    }
    static synchronized void forgetPlaces() { places = null; }
    /** Only this app can write there. */
    static boolean onPhone(Context c, File f) { return f.getAbsolutePath().startsWith(c.getFilesDir().getAbsolutePath() + File.separator); }

    static File find(Context c, GuestStore.Guest g) { return GuestStore.find(g, places(c)); }
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("genesis_models", 0); }

    // ---- for her head ----

    /** The guests that can answer now, for her head: what each one is and how long it took to load. The leader is no guest, also when a copy of its file lies among them. */
    static JSONArray list(Context c) throws JSONException {
        JSONArray out = new JSONArray(); GuestStore.Guest first = leader(c); for (GuestStore.Guest g : GuestStore.all(dir(c))) if (!g.broken && (first == null || !first.id.equals(g.id)) && find(c, g) != null) out.put(facts(c, g)); return out;
    }
    static JSONObject facts(Context c, GuestStore.Guest g) throws JSONException {
        return new JSONObject().put("id", g.id).put("label", g.name()).put("arch", g.arch).put("family", g.family).put("size", g.size).put("sha", g.sha256).put("thinks", g.thinks).put("load_ms", prefs(c).getLong("load_" + g.id, 0)).put("speed", Math.round(prefs(c).getFloat("speed_" + g.id, 0) * 10) / 10.0);
    }
    /** The chat model as one of the team, or null when there is none: an entry of the list, a former guest, or a file of the owner's own. */
    static GuestStore.Guest leader(Context c) {
        File now = ModelStore.slot(dir(c)); if (!now.isFile()) return null; long size = now.length(); SharedPreferences p = prefs(c);
        String sha = p.getLong("chat_size", size) == size ? p.getString("chat_sha256", "") : ""; if (!sha.matches("[0-9a-f]{64}")) sha = "";
        for (GuestStore.Guest g : GuestStore.all(dir(c))) if (g.size == size && (sha.isEmpty() || sha.equals(g.sha256))) return g;
        for (ModelCatalog.Entry e : ModelCatalog.ENTRIES) if (e.size == size && (sha.isEmpty() || sha.equals(e.sha256)) && !e.slot.equals(ModelStore.EMBED)) return GuestStore.of(e);
        GuestStore.Guest own = new GuestStore.Guest(); own.id = "own-" + (sha.isEmpty() ? Long.toString(size) : sha.substring(0, 12)); own.size = size; own.sha256 = sha; own.thinks = true; return own;
    }
    static void loaded(Context c, String id, long ms) { prefs(c).edit().putLong("load_" + id, ms).apply(); }
    /** How fast a model writes on this phone, in words a second, as a slow average: one hot minute does not decide anything. Short answers say little, so they do not count. */
    static void wrote(Context c, String id, int words, long ms) {
        if (words < 40 || ms <= 0) return; SharedPreferences p = prefs(c); float now = words * 1000f / ms, old = p.getFloat("speed_" + id, 0); p.edit().putFloat("speed_" + id, old <= 0 ? now : old * 0.8f + now * 0.2f).apply();
    }

    /** A second opinion for the open window. */
    static Opinion opinion(Context c, Opinion.Core head, BooleanSupplier stopped, java.util.function.Consumer<String> line) {
        return new Opinion(head, new QuietHands(c) { @Override public boolean windowOpen() { return true; } }, stopped, line);
    }

    /** The weights of a guest, every byte checked when they lie on the card. Null: they are not what they were. */
    static File ready(Context c, GuestStore.Guest g, File weights, BooleanSupplier stop) throws IOException { return GuestStore.sound(dir(c), g, weights, !onPhone(c, weights), stop) ? weights : null; }

    // ---- what the owner does ----

    /** LOAD: from the internet. CHECK: is every byte right? LEAD: the models are exchanged. */
    enum Work { LOAD, CHECK, LEAD }
    static final class Job {
        final String id, label; final AtomicBoolean stop = new AtomicBoolean(); volatile Work work; volatile long done, all;
        /** The owner allowed mobile data for it. */ volatile boolean mobile; /** It waits until there is Wi-Fi, or any internet at all. */ volatile boolean waits;
        Job(String id, String label, Work work, long all) { this.id = id; this.label = label; this.work = work; this.all = all; }
    }
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Main thread only. why: what went wrong the last time, and with whom. */
    private static Job job; private static String who = "", why = ""; private static Runnable rest; private static final Set<Runnable> WATCH = new LinkedHashSet<>();

    static Job job() { return job; }
    static String trouble(String id) { return who.equals(id) ? why : ""; }
    static void watch(Runnable r, boolean on) { if (on) WATCH.add(r); else WATCH.remove(r); }
    private static void tell() { for (Runnable r : new ArrayList<>(WATCH)) r.run(); }
    static boolean working() { return job != null; }
    /** The same, for the app when it goes to the background. over: runs once when the work has ended. */
    static boolean working(Runnable over) { rest = working() ? over : null; return working(); }
    static void stop() { Job j = job; if (j != null) j.stop.set(true); }

    private interface Task { void run(Job j) throws Exception; }
    private static boolean begin(Context c, Job j, Task task, Runnable over) {
        if (job != null) return false; job = j; who = why = ""; tell();
        new Thread(() -> {
            String fault = "";
            try { task.run(j); } catch (Exception | LinkageError e) { fault = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); DiagLog.add("team", j.id + ": " + j.work + " ended: " + fault); }
            final String said = j.stop.get() ? "" : fault; final boolean good = fault.isEmpty();
            MAIN.post(() -> { job = null; who = j.id; why = said; forgetPlaces(); WorkService.progress(c, "", -1); tell(); if (good && over != null) over.run(); if (rest != null) { Runnable r = rest; rest = null; r.run(); } });
        }, "genesis-guest").start();
        return true;
    }
    private static void at(Context c, Job j, long done, long all, long[] shown, String line) {
        j.done = done; j.all = all; long now = SystemClock.elapsedRealtime(); if (now - shown[0] < 700 && done < all) return; shown[0] = now;
        WorkService.progress(c, line, all <= 0 ? 0 : (int) (1000 * done / all)); MAIN.post(Guests::tell);
    }

    /** Nobody has to watch a load: it waits for Wi-Fi, unless the owner has allowed mobile data for it, and goes on where it was when the line breaks off. */
    private static ModelDownload.Way way(final Context c, final Job j) {
        return new ModelDownload.Way() {
            private long asked = -10_000; private boolean shut;
            @Override public boolean stopped() { return j.stop.get(); }
            @Override public boolean closed() { long now = SystemClock.elapsedRealtime(); if (now - asked > 2000) { asked = now; shut = !BookService.online(c) || !j.mobile && BookService.mobile(c); } return shut; }
            @Override public void rest(int seconds) {
                long until = SystemClock.elapsedRealtime() + seconds * 1000L;
                while (!stopped() && (closed() || SystemClock.elapsedRealtime() < until)) { waits(shut); try { Thread.sleep(shut ? 2500 : 300); } catch (InterruptedException e) { j.stop.set(true); } }
                waits(false);
            }
            private void waits(boolean now) { if (j.waits == now) return; j.waits = now; if (now) WorkService.progress(c, waiting(c), j.all <= 0 ? 0 : (int) (1000 * j.done / j.all)); MAIN.post(Guests::tell); }
        };
    }
    static String waiting(Context c) { return BookService.online(c) ? Lang.t("Waits for Wi-Fi", "Wartet auf WLAN") : Lang.t("Waits for the internet", "Wartet auf das Internet"); }
    /** What is still to be loaded of it. */
    static long missing(Context c, GuestStore.Guest g) { return Math.max(0, g.size - GuestStore.part(places(c).get(0), g.id).length()); }

    /** Loads a guest and takes it in: size and SHA-256 must be exactly those of the list, and plain code looks at the head of the file before the engine does. mobile: the owner allowed mobile data for it. */
    static boolean load(Context context, Head head, GuestStore.Guest g, boolean mobile, Runnable over) {
        final Context c = context.getApplicationContext(); final long[] shown = {0}; final Job job = new Job(g.id, g.name(), Work.LOAD, g.size); job.mobile = mobile;
        return begin(c, job, j -> {
            forgetPlaces(); File folder = places(c).get(0), part = GuestStore.part(folder, g.id); java.net.URI url = java.net.URI.create("https://huggingface.co/" + g.repo + "/resolve/" + g.revision + "/" + g.file);
            j.done = part.length();
            ModelDownload.patiently(way(c, j), ModelDownload.https(j.stop::get), url, part, g.size, g.sha256, ModelStore.MAX_BYTES, (done, all) -> at(c, j, done, all, shown, Lang.t("Loading ", "Lädt ") + g.name()));
            j.work = Work.CHECK; MAIN.post(Guests::tell);
            GuestStore.admit(dir(c), folder, g, j.stop::get, f -> {
                JSONObject info = head.ask("staged_model_info", new JSONObject().put("path", f.getAbsolutePath()).put("slot", ModelStore.GUEST)); if (info.has("error")) throw new IOException(info.optString("error"));
                if (!info.optBoolean("compatible_candidate")) throw new IOException("Unsupported model."); g.arch = info.optString("architecture"); g.family = info.optString("family"); g.added = System.currentTimeMillis();
            });
        }, over);
    }

    /** Exchanges the leader: next is one of the guests. The engine lets go of its model first. */
    static boolean lead(Context context, Head head, GuestStore.Guest next, Runnable over) {
        final Context c = context.getApplicationContext(); final long[] shown = {0};
        return begin(c, new Job(next.id, next.name(), Work.LEAD, next.size), j -> {
            forgetPlaces(); File weights = find(c, next); if (weights == null) throw new IOException("The file of this model is not here."); GuestStore.Guest old = leader(c);
            if (old != null && old.id.startsWith("own-")) { JSONObject info = head.ask("model_info", new JSONObject()); old.label = info.optString("name"); old.arch = info.optString("architecture"); if (old.label.isEmpty()) old.label = Lang.t("Your own model", "Dein eigenes Modell"); }
            JSONObject told = head.ask("team", new JSONObject().put("op", "promote").put("confirmed", true).put("id", next.id).put("facts", facts(c, next)).put("from", old == null ? JSONObject.NULL : facts(c, old))); if (told.has("error")) throw new IOException(told.optString("error"));
            if (old != null && old.added == 0) old.added = System.currentTimeMillis();
            GenSide.stopAndWait(20_000); if (NativeChat.AVAILABLE) NativeChat.release();
            GuestStore.lead(dir(c), places(c).get(0), next, weights, old, onPhone(c, weights), j.stop::get, (done, all) -> at(c, j, done, all, shown, Lang.t("Exchanging the models…", "Tausche die Modelle…")));
            GenSide.stopAndWait(20_000); if (NativeChat.AVAILABLE) NativeChat.release(); prefs(c).edit().putString("chat_sha256", next.sha256).putLong("chat_size", next.size).putString("chat_id", next.id).commit();
        }, over);
    }

    /** The owner removes a guest. The leader is no guest and is never touched here. False: something of it could not be deleted. */
    static boolean remove(Context c, String id) {
        GuestStore.Guest first = leader(c); if (first != null && first.id.equals(id) || job != null && job.id.equals(id)) return false;
        if (QuietHands.guest().equals(id) && NativeChat.AVAILABLE) NativeChat.release(); forgetPlaces();
        boolean gone = GuestStore.remove(dir(c), id, places(c)); prefs(c).edit().remove("load_" + id).remove("speed_" + id).apply(); who = why = ""; tell(); return gone;
    }
}
