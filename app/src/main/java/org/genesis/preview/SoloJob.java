package org.genesis.preview;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Update 76: Gen works on her own while the app is closed. Android wakes this job about once an hour, and only while the
 * phone is charging and on Wi-Fi. One run does at most one study of her own (or one step that needs only the local
 * model) and then ends; Android gives a run about ten minutes.
 *
 * What stays as it is: the owner's switch (off until he turns it on), self-study on, her daily number, public https
 * pages only, sign-in pages skipped. She reads pages as text only here; a page that needs a real browser is left out.
 * A notice with Stop is shown the whole time, and without permission to show it nothing runs. With password protection
 * on her data stays closed and nothing runs. Opening Gen stops the run at once. Nothing is installed, bought or sent.
 */
public final class SoloJob extends JobService {
    private static final int ID = 90076, NOTICE = 90077;
    private static final String CHANNEL = "genesis_solo", PREFS = "genesis_solo";
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    private static volatile boolean stop;
    private static volatile Thread worker;

    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE); }
    static boolean on(Context c) { return prefs(c).getBoolean("on", false); }
    static void set(Context c, boolean on) { prefs(c).edit().putBoolean("on", on).apply(); ensure(c); }
    /** The last run in one line, for the window "Her own work": time and what happened. Never content. */
    static String last(Context c) {
        long t = prefs(c).getLong("last", 0); if (t <= 0) return "";
        return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.ROOT).format(new java.util.Date(t)) + " · " + prefs(c).getString("result", "");
    }
    static void ensure(Context c) {
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class); if (js == null) return;
            if (!on(c)) { js.cancel(ID); return; }
            if (js.getPendingJob(ID) != null) return;
            js.schedule(new JobInfo.Builder(ID, new ComponentName(c, SoloJob.class)).setPeriodic(60 * 60000L).setRequiresCharging(true)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setPersisted(true).build());
        } catch (RuntimeException ignored) {}
    }
    static boolean noticeAllowed(Context c) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm == null || !nm.areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT >= 26) { NotificationChannel ch = nm.getNotificationChannel(CHANNEL); if (ch != null && ch.getImportance() == NotificationManager.IMPORTANCE_NONE) return false; }
        return true;
    }
    /** Gen was opened, or the owner tapped Stop: the run ends at once. The caller waits until the model and her data are free again. */
    static void stopAndWait() {
        stop = true; if (!RUNNING.get()) return;
        if (NativeChat.AVAILABLE) NativeChat.cancel();
        Thread t = worker; if (t != null && t != Thread.currentThread()) try { t.join(25000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }
    /** The Stop button of the notice. */
    public static final class Stop extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) { stop = true; if (RUNNING.get() && NativeChat.AVAILABLE) NativeChat.cancel(); }
    }

    @Override public boolean onStartJob(final JobParameters params) {
        final Context c = getApplicationContext();
        if (!on(c) || MainActivity.alive() || !RUNNING.compareAndSet(false, true)) return false;
        stop = false;
        Thread t = new Thread(() -> {
            String result;
            try { result = run(c); } catch (Throwable e) { result = "ended early: " + e.getClass().getSimpleName(); }
            try { if (NativeChat.AVAILABLE) NativeChat.release(); } catch (Throwable ignored) {}
            try { NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm != null) nm.cancel(NOTICE); } catch (RuntimeException ignored) {}
            prefs(c).edit().putLong("last", System.currentTimeMillis()).putString("result", result).apply();
            DiagLog.add("solo", result);
            worker = null; RUNNING.set(false);
            try { jobFinished(params, false); } catch (RuntimeException ignored) {}
        }, "genesis-solo");
        worker = t; t.start();
        return true;
    }
    @Override public boolean onStopJob(JobParameters params) { stop = true; if (NativeChat.AVAILABLE) NativeChat.cancel(); return false; }

    private static void notice(Context c, String line) {
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm == null) return;
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CHANNEL, Lang.t("Gen works on her own", "Gen arbeitet selbstständig"), NotificationManager.IMPORTANCE_LOW));
            PendingIntent show = PendingIntent.getActivity(c, NOTICE, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            PendingIntent halt = PendingIntent.getBroadcast(c, NOTICE + 1, new Intent(c, Stop.class), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);OneNotice.join(c,b);
            b.setLargeIcon(android.graphics.drawable.Icon.createWithResource(c, R.drawable.genesis_face));
            // The notice never shows what she studies.
            nm.notify(NOTICE, b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(Lang.t("Gen works on her own", "Gen arbeitet selbstständig")).setContentText(line)
                .setContentIntent(show).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
                .addAction(android.R.drawable.ic_menu_close_clear_cancel, Lang.t("Stop", "Stopp"), halt).build());
        } catch (RuntimeException ignored) {}
    }
    private static JSONObject dispatch(PyObject bridge, String command, JSONObject data) throws Exception {
        return new JSONObject(bridge.callAttr("dispatch", command, data.toString()).toString());
    }
    /** One answer of the local model, or null when no model is installed. Throws when memory is short or the run was stopped. */
    private static String ask(Context c, PyObject bridge, String about, String prompt, long deadline) throws Exception {
        if (!NativeChat.AVAILABLE) return null;
        JSONObject model = dispatch(bridge, "model_info", new JSONObject());
        if (model.has("error") || !model.optBoolean("installed") || !model.optBoolean("compatible_candidate")) return null;
        File file = ModelStore.slot(new File(new File(c.getFilesDir(), "genesis-preview"), "native-model")); String path = file.getAbsolutePath();
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE); ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo(); am.getMemoryInfo(mi);
        boolean warm = NativeChat.cached(path);
        if (mi.lowMemory || (warm ? mi.availMem < 512L * 1024 * 1024 : !ModelStore.fitsRam(file.length(), mi.availMem))) { NativeChat.release(); throw new IllegalStateException("not enough free memory"); }
        boolean tight = mi.availMem < 768L * 1024 * 1024; int[] threads = GenerationPolicy.threads(Math.max(1, Runtime.getRuntime().availableProcessors()), false, false, tight);
        JSONObject context = dispatch(bridge, "native_context", new JSONObject().put("text", about.length() > 2000 ? about.substring(0, 2000) : about).put("budget", 1000).put("recall_owner_notes", false).put("owner_profile", false));
        if (context.has("error")) throw new IllegalStateException("no context");
        GenerationPolicy policy = GenerationPolicy.forProfile(about, false, "adaptive", tight);
        int kv = GenerationPolicy.kvBudgetMb(mi.availMem, file.length(), warm, tight);
        String raw = NativeChat.ask(path, prompt, new String[0], context.optString("system"), threads[0], threads[1], policy, kv,
            (bytes, stage, tokens, millis, reused, cached) -> { if (stop || MainActivity.alive() || SystemClock.elapsedRealtime() > deadline) NativeChat.cancel(); });
        if (stop) throw new IllegalStateException("stopped");
        return Reasoning.answer(raw).trim();
    }

    private static String run(Context c) throws Exception {
        Lang.set(c.getSharedPreferences("MainActivity", MODE_PRIVATE).getString("ui_language", Lang.SYSTEM), java.util.Locale.getDefault().getLanguage());
        if (!noticeAllowed(c)) return "not started: notifications are off, and I never work unseen";
        android.os.PowerManager pm = (android.os.PowerManager) c.getSystemService(Context.POWER_SERVICE);
        if (Build.VERSION.SDK_INT >= 29 && pm != null && pm.getCurrentThermalStatus() >= 2) return "not started: the phone is warm";
        File host = new File(c.getFilesDir(), "genesis-preview"); if (!host.isDirectory()) return "not started: Gen is not set up yet";
        final long started = SystemClock.elapsedRealtime(), deadline = started + 8 * 60000L;
        notice(c, Lang.t("Starting. The phone is charging and on Wi-Fi.", "Starte. Das Handy lädt und ist im WLAN."));
        if (!Python.isStarted()) Python.start(new AndroidPlatform(c));
        PyObject bridge = Python.getInstance().getModule("native_bridge");
        JSONObject up = new JSONObject(bridge.callAttr("startup_json", host.getAbsolutePath(), MainActivity.installBundledCore(c, host).getAbsolutePath()).toString());
        if (up.has("error")) return "not started: her data could not be opened";
        bridge.callAttr("set_language", Lang.code());
        JSONObject status = dispatch(bridge, "resume", new JSONObject());
        if (!status.optBoolean("unlocked")) return "not started: password protection is on, her data stays closed";
        if (!status.optBoolean("self_study")) return "not started: self-study is off";
        bridge.callAttr("reset_research"); if (NativeChat.AVAILABLE) NativeChat.resetCancel();
        String told = "nothing to do";
        for (int round = 0; round < 3 && !stop && !MainActivity.alive(); round++) {
            if (deadline - SystemClock.elapsedRealtime() < 5 * 60000L && round > 0) break;      // a study needs several minutes; the next run continues
            JSONObject plan = dispatch(bridge, "study_next", new JSONObject());
            if (plan.has("error")) return "not started: " + plan.optString("error");
            if (plan.has("idle")) {
                String step = plan.optString("step");
                if (step.isEmpty()) { told = "nothing to do: " + plan.optString("idle"); break; }
                notice(c, Lang.t("Thinking about my own work…", "Ich denke über meine eigene Arbeit nach…"));
                told = step(c, bridge, step, deadline);
                if (!told.endsWith("done")) break;
                continue;
            }
            notice(c, Lang.t("Planning a search of my own…", "Ich plane eine eigene Suche…"));
            String proposal = plan.optString("open");
            try { String own = ask(c, bridge, plan.optString("goal"), plan.getString("prompt"), deadline); if (own != null && !own.isEmpty()) proposal = own; }
            catch (IllegalStateException e) { if (stop || MainActivity.alive()) return "stopped"; }
            JSONObject r = dispatch(bridge, "study_next", new JSONObject().put("id", plan.optInt("id")).put("kind", plan.optString("kind")).put("answer", proposal.length() > 4000 ? proposal.substring(0, 4000) : proposal));
            JSONArray qs = r.optJSONArray("queries");
            if (r.has("error") || r.has("idle") || qs == null || qs.length() == 0) { told = "one point was not usable as a public search"; continue; }
            List<String> queries = new ArrayList<>(); for (int i = 0; i < qs.length() && i < 7; i++) queries.add(qs.optString(i));
            final String kind = r.optString("kind"), text = r.optString("text"), goal = r.optString("goal");
            notice(c, Lang.t("Reading public pages as text…", "Ich lese öffentliche Seiten als Text…"));
            JSONArray pages = Viewer.lightResearch(c, queries, "check".equals(kind) ? 4 : 3, () -> stop || MainActivity.alive());
            if (stop || MainActivity.alive()) { dispatch(bridge, "study_failed", new JSONObject()); return "stopped"; }
            if (pages.length() == 0) { dispatch(bridge, "study_failed", new JSONObject()); told = "a search of my own found no page I could read as text"; continue; }
            notice(c, Lang.t("Writing down what I found…", "Ich schreibe auf, was ich gefunden habe…"));
            if ("check".equals(kind)) {
                JSONObject first = dispatch(bridge, "fact_check", new JSONObject().put("pages", pages).put("password", "").put("confirmed", true));
                if (first.has("error")) { dispatch(bridge, "study_failed", new JSONObject()); told = "a fact check could not be done"; continue; }
                JSONObject result = first;
                if (first.has("prompt")) {
                    String verdict = "";
                    try { String own = ask(c, bridge, "Self-study: fact check", first.getString("prompt"), deadline); if (own != null) verdict = own; }
                    catch (IllegalStateException e) { if (stop || MainActivity.alive()) return "stopped"; }
                    result = dispatch(bridge, "fact_check", new JSONObject().put("answer", verdict.length() > 4000 ? verdict.substring(0, 4000) : verdict).put("password", "").put("confirmed", true));
                    if (result.has("error")) { told = "a fact check could not be finished"; continue; }
                }
                record(bridge, Lang.t("Self-study: fact check", "Selbststudium: Merksatz prüfen"), result.optString("answer"), "tool", "", result.optString("origin") + " · while Gen was closed (charging, Wi-Fi)");
                told = "one key fact checked, done";
                continue;
            }
            JSONObject result = dispatch(bridge, "web_answer", new JSONObject().put("text", text).put("topic", goal).put("pages", pages).put("password", "").put("confirmed", true).put("task", true).put("more", false));
            if (result.has("error")) { dispatch(bridge, "study_failed", new JSONObject()); told = "the pages could not be used"; continue; }
            String summary = null;
            if (result.has("synthesis_prompt")) {
                try { summary = ask(c, bridge, text, result.getString("synthesis_prompt"), deadline); }
                catch (IllegalStateException e) { if (stop || MainActivity.alive()) { dispatch(bridge, "study_failed", new JSONObject()); return "stopped"; } }
            }
            JSONObject merged = summary == null || summary.isEmpty() ? null : dispatch(bridge, "research_synthesis", new JSONObject().put("text", text).put("topic", goal).put("answer", summary.length() > 16000 ? summary.substring(0, 16000) : summary));
            if (merged == null || merged.has("error")) { dispatch(bridge, "study_failed", new JSONObject()); told = "pages read, but no report could be written this time"; continue; }
            String note = Lang.t("I worked on this by myself while Gen was closed (the phone was charging and on Wi-Fi; your switch is on). I searched for: ", "Daran habe ich selbst gearbeitet, während Gen geschlossen war (das Handy lud und war im WLAN; dein Schalter ist an). Gesucht habe ich nach: ") + String.join(" | ", queries) + ".";
            JSONObject model = dispatch(bridge, "model_info", new JSONObject());
            record(bridge, text, note + "\n\n" + merged.optString("answer"), "model", model.optString("name", model.optString("architecture")), result.optString("origin") + " · written by the local model, citations checked · started by herself while Gen was closed");
            told = "one study with a report, done";
        }
        // Her daily report is put together here too, so it is ready when the owner opens Gen.
        try { dispatch(bridge, "daily", new JSONObject()); } catch (Exception ignored) {}
        return told + " · " + ((SystemClock.elapsedRealtime() - started) / 1000) + " s";
    }
    /** One step that needs only the local model: a project plan, a project result, a topic of her own, an idea, her page. */
    private static String step(Context c, PyObject bridge, String step, long deadline) throws Exception {
        final boolean drive = step.startsWith("project_") || step.equals("idea");
        final String command = drive ? "drive_step" : step.equals("own_topic") ? "own_topic" : "self_page_write";
        JSONObject plan = dispatch(bridge, command, new JSONObject().put("step", step));
        if (plan.has("error") || plan.has("idle")) return "step " + step + " not due";
        if (plan.has("saved")) return "step " + step + " done";
        String answer;
        try { answer = ask(c, bridge, plan.optString("goal"), plan.getString("prompt"), deadline); }
        catch (IllegalStateException e) { return stop || MainActivity.alive() ? "stopped" : "step " + step + " waits: " + e.getMessage(); }
        if (answer == null) {
            if (step.equals("project_result")) { dispatch(bridge, "drive_step", new JSONObject().put("step", step).put("no_model", true)); return "step " + step + " done"; }
            return "step " + step + " waits: no local model";
        }
        JSONObject kept = dispatch(bridge, command, new JSONObject().put("step", step).put("answer", answer.length() > 6000 ? answer.substring(0, 6000) : answer));
        return kept.has("error") ? "step " + step + " not kept" : "step " + step + " done";
    }
    private static void record(PyObject bridge, String text, String answer, String kind, String model, String origin) throws Exception {
        dispatch(bridge, "record_chat", new JSONObject().put("text", text.length() > 2000 ? text.substring(0, 2000) : text).put("stopped", false)
            .put("answer", answer.length() > 16000 ? answer.substring(0, 16000) : answer).put("kind", kind).put("model", model).put("tool_origin", origin).put("problem", ""));
    }
}
