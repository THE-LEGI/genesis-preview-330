package org.genesis.preview;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.app.NotificationManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.BatteryManager;
import android.os.Build;
import android.os.PowerManager;
import com.chaquo.python.PyObject;
import com.chaquo.python.Python;
import com.chaquo.python.android.AndroidPlatform;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;
import org.genesis.preview.WorkRules.End;
import org.genesis.preview.WorkRules.Why;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: her own work while Gen is closed. This is the one place for its switches, its state and its next start. A look
 * loads neither the model nor Python, so it costs almost nothing. The rules themselves stand in WorkRules.
 *
 * Two ways to work, always the same loop: with the owner's permission for unrestricted battery use, or after a tap of the
 * owner, a service that goes on for hours; otherwise a chain of jobs of up to 25 minutes. Both show a notice with Stop the
 * whole time. Without permission for notices nothing runs, and with password protection on her data stays closed.
 */
final class SelfWork {
    private SelfWork() {}

    /** The window of Gen, while it exists. Then the owner's answer from a notice goes there and not to the background. */
    interface OpenApp {
        /** True when the window took the answer. */
        boolean reply(String id, String text);
        /** The owner tapped Stop in a notice of her own work. */
        void stop();
    }
    static volatile OpenApp openApp;

    private static final int OLD_JOB = 90076, OLD_NOTICE = 90077;
    private static final int RUNS = 40;

    static SharedPreferences prefs(Context c) {
        SharedPreferences p = c.getApplicationContext().getSharedPreferences("genesis_self", Context.MODE_PRIVATE);
        if (!p.getBoolean("taken_over", false)) takeOver(c.getApplicationContext(), p);
        return p;
    }
    /** Once after the update: the owner's old switch is kept, the old hourly job is taken out. */
    private static synchronized void takeOver(Context c, SharedPreferences p) {
        if (p.getBoolean("taken_over", false)) return;
        boolean on = c.getSharedPreferences("genesis_solo", Context.MODE_PRIVATE).getBoolean("on", false);
        p.edit().putBoolean("on", on).putBoolean("taken_over", true).apply();
        try { JobScheduler js = c.getSystemService(JobScheduler.class); if (js != null) js.cancel(OLD_JOB); } catch (RuntimeException ignored) {}
        try { NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm != null) nm.cancel(OLD_NOTICE); } catch (RuntimeException ignored) {}
    }

    // ---- the owner's switches ----

    static boolean on(Context c) { return prefs(c).getBoolean("on", false); }
    static void set(Context c, boolean on) {
        prefs(c).edit().putBoolean("on", on).remove("paused").remove("stopped").remove("halted").apply();
        BodyJob.ensure(c);                                           // the hourly look
        if (on) look(c, true); else { halt(); cancel(c); }
        changed(c);
    }
    /** Stop in the notice is final: she ends at once and stays off until the owner switches her on again. */
    static void stop(Context c) {
        prefs(c).edit().putBoolean("on", false).putLong("stopped", System.currentTimeMillis()).remove("paused").apply();
        halt(); cancel(c); changed(c);
    }
    static void pause(Context c) {
        long now = System.currentTimeMillis();
        prefs(c).edit().putLong("paused", WorkRules.tomorrow(now, TimeZone.getDefault())).apply();
        halt(); cancel(c); plan(c, WorkRules.JOB_A, Why.PAUSED, 0); changed(c);
    }
    static boolean paused(Context c) { return on(c) && prefs(c).getLong("paused", 0) > System.currentTimeMillis(); }
    /** Pages also on mobile data. Off until the owner allows it. */
    static boolean mobile(Context c) { return prefs(c).getBoolean("mobile", false); }
    static void mobile(Context c, boolean allowed) { prefs(c).edit().putBoolean("mobile", allowed).apply(); }
    /** The owner ended her in Android's own list of active apps. She waits until Gen is opened. */
    static void halted(Context c) { prefs(c).edit().putBoolean("halted", true).apply(); }
    /** The owner opened Gen: what only the window can change is asked anew. */
    static void opened(Context c) { anew(c); look(c, false); changed(c); }
    private static void anew(Context c) { prefs(c).edit().remove("halted").remove("sealed").remove("study_off").apply(); }

    // ---- the window of Gen ----

    /**
     * Leaving Gen with Home, or with Back from Android 12 on, closes nothing: the window and her open data stay. So the window
     * lends her head to her own work while it lies behind other apps, and takes it back when the owner returns or when there is
     * something to do for the owner. Otherwise Gen would count as open for hours, and nothing would ever happen.
     */
    private static volatile long lent;                                                  // since when, by SystemClock.elapsedRealtime(); 0 = not lent
    /** The owner often comes back after a moment. So long she leaves the model and what it has read as they are. */
    static final long SETTLE = 90_000L;
    /** The window goes behind other apps, her data is open and nothing is going on in it. Call it while the window is still visible; then Android allows the service. */
    static void lend(Context c) { if (!on(c)) return; lent = android.os.SystemClock.elapsedRealtime(); anew(c); look(c, true); changed(c); }
    /** The owner is back. Does not wait; before the window uses the model it calls handOver. */
    static void takeBack() { if (lent == 0) return; lent = 0; halt(); }
    /** The window is closed for good. A run that is going on simply goes on. */
    static void gone(Context c) { lent = 0; look(c, false); changed(c); }
    /** Gen is open: there is a window the owner uses, or something for the owner is still being finished in it. */
    static boolean open() { return lent == 0 && MainActivity.alive(); }
    /** How long she still leaves a window alone that the owner has just left. */
    static long settle() { long since = lent; return since == 0 || !MainActivity.alive() ? 0 : Math.max(0, since + SETTLE - android.os.SystemClock.elapsedRealtime()); }

    // ---- the phone at this moment ----

    static WorkRules.Now now(Context c) {
        SharedPreferences p = prefs(c); WorkRules.Now n = new WorkRules.Now();
        n.clock = System.currentTimeMillis(); n.on = p.getBoolean("on", false); n.pausedUntil = p.getLong("paused", 0); n.halted = p.getBoolean("halted", false);
        n.notices = SelfWorkNotice.allowed(c); n.sealed = p.getBoolean("sealed", false); n.studyOff = p.getBoolean("study_off", false);
        n.open = open(); n.busy = OneNotice.busy() || CreatorService.running();
        Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b != null) {
            int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100), warmth = b.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE);
            n.battery = level < 0 || scale <= 0 ? -1 : level * 100 / scale; n.plugged = b.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
            if (warmth != Integer.MIN_VALUE) n.celsius = warmth / 10f;
        }
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        if (pm != null) { n.saver = pm.isPowerSaveMode(); n.screenOn = pm.isInteractive(); }
        ActivityManager.MemoryInfo m = memory(c); n.freeMb = m.availMem >> 20; n.memoryShort = WorkRules.memoryShort(m.lowMemory, n.freeMb, n.screenOn);
        n.heat = Heat.step(c, n.celsius);
        return n;
    }
    static Why why(Context c) { return WorkRules.why(now(c)); }
    static ActivityManager.MemoryInfo memory(Context c) {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo(); ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (am != null) am.getMemoryInfo(m); return m;
    }
    /** May she read public pages right now? */
    static boolean web(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE); if (cm == null) return false;
            NetworkCapabilities k = cm.getNetworkCapabilities(cm.getActiveNetwork()); if (k == null) return false;
            return WorkRules.web(k.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && k.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED), k.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED),
                Build.VERSION.SDK_INT >= 28 && !k.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING), mobile(c));
        } catch (RuntimeException e) { return false; }
    }
    /** The cores Android gives this app at the moment. In the background these are often fewer, so ask while the work is running. */
    static int allowedCores() {
        int all = Math.max(1, Runtime.getRuntime().availableProcessors());
        try (BufferedReader r = new BufferedReader(new FileReader("/proc/self/status"))) {
            for (String line; (line = r.readLine()) != null; ) if (line.startsWith("Cpus_allowed_list:")) return WorkRules.cores(line.substring(18), all);
        } catch (java.io.IOException | RuntimeException ignored) {}
        return all;
    }
    /** Memory was short for her in the background before: from then on the weights stay in the file, which is slower and needs far less memory. */
    static boolean gentle(Context c) { return prefs(c).getBoolean("gentle", false); }

    // ---- what Android allows ----

    /** Unrestricted battery use, given by the owner. Without it Android holds back her starts by up to half an hour and ends no run later than after 30 minutes. */
    static boolean unrestricted(Context c) { PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE); return pm != null && pm.isIgnoringBatteryOptimizations(c.getPackageName()); }
    /** Android's own question for it. Only the owner can say yes. */
    static Intent unrestrictedAsk(Context c) { return new Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + c.getPackageName())); }

    // ---- the next start ----

    /**
     * Looks whether she can work and starts or plans it. Called every hour, after a restart of the phone or an update of the
     * app, when Gen was opened, and by a tap of the owner, which Android accepts as a reason to start the service.
     */
    static synchronized void look(Context context, boolean tapped) {
        Context c = context.getApplicationContext();
        remember(c);
        if (!on(c)) { cancel(c); return; }
        if (running() || SelfWorkService.active()) return;
        Why w = why(c);
        if (w == Why.NONE && (tapped || unrestricted(c)) && SelfWorkService.start(c)) return;
        JobScheduler js = c.getSystemService(JobScheduler.class); if (js == null) return;
        // A run that waits for its turn is left alone. One that waits for the charger is planned anew, because the battery may be full enough by now.
        if (!tapped && (waitsForTime(js, WorkRules.JOB_A) || waitsForTime(js, WorkRules.JOB_B)) && WorkRules.keepsTime(w, plannedFor(c))) return;
        js.cancel(WorkRules.JOB_B);                                                  // one chain, never two
        plan(c, WorkRules.JOB_A, w, 0);
    }
    private static Why plannedFor(Context c) { try { return Why.valueOf(prefs(c).getString("next_why", "NONE")); } catch (IllegalArgumentException e) { return Why.NONE; } }
    private static boolean waitsForTime(JobScheduler js, int job) { JobInfo j = js.getPendingJob(job); return j != null && !j.isRequireCharging(); }
    static void cancel(Context c) {
        try { JobScheduler js = c.getSystemService(JobScheduler.class); if (js != null) { js.cancel(WorkRules.JOB_A); js.cancel(WorkRules.JOB_B); } } catch (RuntimeException ignored) {}
        prefs(c).edit().remove("next").apply();
    }
    /** She rests inside the service for a while; the owner sees why and until when. */
    static void resting(Context c, Why why, long ms) { prefs(c).edit().putLong("next", System.currentTimeMillis() + ms).putString("next_why", why.name()).apply(); changed(c); }
    /** Plans the next look. ended: why the last run ended. wish: how long her head wants to wait when it had nothing to do. */
    static void plan(Context c, int job, Why ended, long wish) {
        if (!on(c)) return;
        WorkRules.Now n = now(c); Why why = WorkRules.why(n); if (why == Why.NONE) why = ended;             // what speaks against it now counts more than what ended the last run
        long[] next = WorkRules.next(why, n.heat, wish, n.plugged);
        if (why == Why.PAUSED) next[0] = Math.max(WorkRules.MINUTE, n.pausedUntil - n.clock);
        next[0] = Math.max(next[0], Math.max(5_000L, settle()));
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class); if (js == null) return;
            js.schedule(new JobInfo.Builder(job, new ComponentName(c, SelfWorkJob.class)).setMinimumLatency(next[0]).setRequiresCharging(next[1] == 1).setPersisted(true).build());
            prefs(c).edit().putLong("next", next[1] == 1 ? 0 : n.clock + next[0]).putString("next_why", why.name()).apply();
        } catch (RuntimeException e) { DiagLog.add("own", "Android refused to plan her next run: " + e.getClass().getSimpleName()); }
    }

    // ---- one run ----

    /** Opens her head in the background. A seam of its own so that a test can put a made-up one in its place. */
    interface Opener { Why open(Context c) throws Exception; }
    static Opener opener = SelfWork::open;
    interface Maker { SelfWorkLoop make(Context c); }
    static Maker maker = c -> new SelfWorkLoop(c, new QuietHands(c));

    private static final Object RUN = new Object();
    private static SelfWorkLoop loop;           // guarded by RUN: there is never more than one run in the background
    private static volatile String line = "";

    static boolean running() { synchronized (RUN) { return loop != null; } }
    /** Takes the place of the one run. False: another run has it, or Gen was just opened. */
    static boolean claim(SelfWorkLoop mine) { synchronized (RUN) { if (loop != null || open()) return false; loop = mine; return true; } }
    /** The same, but waits for a run that is just ending. */
    static boolean claim(SelfWorkLoop mine, long ms) {
        long end = android.os.SystemClock.elapsedRealtime() + ms;
        synchronized (RUN) {
            while (!claim(mine)) {
                long left = end - android.os.SystemClock.elapsedRealtime(); if (left <= 0 || open()) return false;
                try { RUN.wait(Math.min(left, 500)); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
            }
            return true;
        }
    }
    /** Gives the owner's answer to the run that is going on. False: there is none. */
    static boolean pass(String id, String text) { synchronized (RUN) { if (loop == null || loop.stopped()) return false; loop.message(id, text); return true; } }
    /** Ends the run without waiting for it. */
    static void halt() { SelfWorkLoop l; synchronized (RUN) { l = loop; } if (l != null) l.stop(); SelfWorkService.wake(); }

    /** Gen was opened, or there is something to do for the owner. Her work ends after the current word, behind other apps and beside the window; the loaded model stays for the chat. Returns when her head and the model are free, at once when she does nothing. */
    static void handOver(long limitMs) {
        lent = 0; halt(); GenSide.stopAndWait(limitMs); if (!ended(limitMs)) return;     // still saving after all this time; the engine is not touched
        // Weights that were loaded the gentle way are slower when they read. The chat loads them the fast way; that takes a moment, once.
        if (QuietHands.loadedGently()) { QuietHands.forgotten(); try { NativeChat.release(); } catch (RuntimeException ignored) {} }
    }
    /** Ends the run behind other apps and waits for it. True when nothing of it is left. */
    static boolean ended(long limitMs) {
        halt(); long end = android.os.SystemClock.elapsedRealtime() + limitMs;
        synchronized (RUN) {
            while (loop != null) {
                long left = end - android.os.SystemClock.elapsedRealtime(); if (left <= 0) return false;
                try { RUN.wait(left); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
            }
        }
        return true;
    }

    /**
     * One run on the calling thread, which must hold the claim: opens her head, works until something ends it, writes the line
     * for the diary and gives the claim back. Returns how long to wait until the next look; l.why says the reason. The model
     * stays loaded when keep says so for that wait, and always for the window of Gen that was just opened.
     */
    static long work(Context c, SelfWorkLoop l, long deadline, java.util.function.LongPredicate keep) {
        remember(c); long start = System.currentTimeMillis(), pause;
        prefs(c).edit().putLong("run", start).remove("next").apply();
        try {
            Why shut = opener.open(c);
            if (shut != Why.NONE) { l.why = shut; pause = WorkRules.pause(shut, l.heat, 0); }
            else { Say.flush(c, l.head); pause = l.run(deadline); }
        } catch (Exception | LinkageError e) { l.why = Why.ERROR; l.detail = e.getClass().getSimpleName(); pause = WorkRules.pause(Why.ERROR, 0, 0); }
        if (!keep.test(pause)) letGo();
        boolean owed = l.owes();
        for (String[] mail; (mail = l.unread()) != null; ) { OpenApp app = openApp; if (app != null && app.reply(mail[0], mail[1])) owed = false; }
        if (owed) Say.cannotAnswer(c, l.why);
        write(c, start, System.currentTimeMillis(), l.why.name(), l); show("");
        DiagLog.add("own", l.why.name().toLowerCase(Locale.ROOT) + (l.detail.isEmpty() || l.why == Why.IDLE ? "" : " (" + l.detail + ")") + ", " + l.steps + " steps, " + l.tokens + " tokens, battery " + l.firstBattery + " to " + l.lastBattery + " %, up to " + l.warmest + " °C");
        synchronized (RUN) { if (loop == l) loop = null; RUN.notifyAll(); }
        return pause;
    }
    interface Visit { void with(Head head) throws Exception; }
    /** Opens her head for a moment without beginning a run, for example to show messages that waited. Does nothing while a run is going on or Gen is open. */
    static void visit(Context c, Visit v) {
        SelfWorkLoop place = maker.make(c); if (!claim(place)) return;
        try { if (opener.open(c) == Why.NONE) v.with(place.head); } catch (Exception | LinkageError e) { DiagLog.add("own", "visit: " + e.getClass().getSimpleName()); }
        finally { synchronized (RUN) { if (loop == place) loop = null; RUN.notifyAll(); } look(c, false); }     // a run that wanted to begin meanwhile gets its turn
    }
    /** Frees the memory of the model, unless Gen was opened and needs it for the chat. */
    static void letGo() { try { if (NativeChat.AVAILABLE && !open()) NativeChat.release(); } catch (RuntimeException ignored) {} }

    /** Python, her data and the language, in the same order as when Gen is opened. Returns why it stays closed, or NONE. A window that lent her head has done all that already; starting anew would lock the owner's session. */
    private static Why open(Context c) throws Exception {
        if (lent != 0 && MainActivity.alive()) return ready(c, "status");
        String version = ""; try { version = String.valueOf(c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName); } catch (android.content.pm.PackageManager.NameNotFoundException ignored) {}
        DiagLog.start(c.getFilesDir(), version); language(c);
        File host = new File(c.getFilesDir(), "genesis-preview"); if (!host.isDirectory()) return Why.ERROR;     // Gen was never set up
        if (!Python.isStarted()) Python.start(new AndroidPlatform(c));
        PyObject bridge = Python.getInstance().getModule("native_bridge");
        JSONObject up = new JSONObject(bridge.callAttr("startup_json", host.getAbsolutePath(), MainActivity.installBundledCore(c, host).getAbsolutePath()).toString());
        if (up.has("error")) return Why.ERROR;
        bridge.callAttr("set_language", Lang.code());
        return ready(c, "resume");
    }
    private static Why ready(Context c, String how) throws Exception {
        JSONObject status = Head.PYTHON.ask(how, new JSONObject());
        // Password protection: her data stays closed, and only the owner can open it. She asks again after Gen was opened, not every hour.
        if (!status.optBoolean("unlocked")) { prefs(c).edit().putBoolean("sealed", true).apply(); return Why.SEALED; }
        if (!status.optBoolean("self_study")) { prefs(c).edit().putBoolean("study_off", true).apply(); return Why.STUDY_OFF; }
        Python.getInstance().getModule("native_bridge").callAttr("reset_research");
        return Why.NONE;
    }
    static void language(Context c) { Lang.set(c.getSharedPreferences("MainActivity", Context.MODE_PRIVATE).getString("ui_language", Lang.ENGLISH)); }

    // ---- what the owner sees ----

    static final int OFF = 0, WAITS = 1, WORKS = 2;
    static int state(Context c) { return !on(c) ? OFF : running() ? WORKS : WAITS; }
    private static volatile String what = "";
    /** What she is working on, in the owner's words. Only for the window of Gen: it can hold content, so it never goes into a notice, the tile, the widget or a file. */
    static String what() { return what; }
    static void doing(String now) { what = now == null ? "" : now; }
    /** What she does right now, without content. */
    static void show(String now) { line = now == null ? "" : now; }
    static String line() { String l = line; return l.isEmpty() ? Lang.t("I am looking for my next step…", "Ich suche meinen nächsten Schritt …") : l; }

    /** One honest line for the notice, the tile, the widget and the window: what she does, or why she waits and until when. */
    static String stateLine(Context c) {
        SharedPreferences p = prefs(c);
        if (!on(c)) { long t = p.getLong("stopped", 0); return t > 0 ? Lang.t("Stopped by you at ", "Von dir gestoppt um ") + clock(t) : Lang.t("Off", "Aus"); }
        if (running()) return Lang.t("Works: ", "Arbeitet: ") + line();
        WorkRules.Now n = now(c); Why w = WorkRules.why(n); long next = p.getLong("next", 0);
        if (w == Why.PAUSED) return Lang.t("Pause until ", "Pause bis ") + clock(n.pausedUntil);
        if (w == Why.NONE) {
            boolean idle = Why.IDLE.name().equals(p.getString("next_why", "")) && next > n.clock;
            return (idle ? Lang.t("Nothing to do right now. ", "Gerade nichts zu tun. ") : "") + (next > n.clock ? Lang.t("Goes on at about ", "Weiter etwa um ") + clock(next) : Lang.t("Starts as soon as Android lets her", "Startet, sobald Android es erlaubt"));
        }
        return Lang.t("Waits: ", "Wartet: ") + reason(w, n);
    }
    /** Why she does not work, in words. */
    static String reason(Why w, WorkRules.Now n) {
        String warm = Float.isNaN(n.celsius) ? "" : " (" + Math.round(n.celsius) + " °C)";
        switch (w) {
            case OFF: return Lang.t("switched off", "ausgeschaltet");
            case PAUSED: return Lang.t("paused by you", "von dir pausiert");
            case HALTED: return Lang.t("you stopped me in the phone's settings; I go on when you open Gen", "du hast mich in den Handy-Einstellungen gestoppt; ich mache weiter, wenn du Gen öffnest");
            case NO_NOTICE: return Lang.t("I may not show notices, and I never work unseen", "ich darf keine Hinweise zeigen, und heimlich arbeite ich nie");
            case SEALED: return Lang.t("password protection is on, so my data stays closed", "der Passwortschutz ist an, deshalb bleiben meine Daten zu");
            case STUDY_OFF: return Lang.t("self-study is switched off", "das Selbststudium ist aus");
            case OPEN: return Lang.t("Gen is open", "Gen ist offen");
            case BUSY: return Lang.t("I am finishing something for you first", "ich mache zuerst etwas für dich fertig");
            case BATTERY: return n.plugged ? Lang.t("the cable gives less power than I use", "das Kabel liefert weniger Strom, als ich brauche") : Lang.t("the battery is below 20 %; I go on at the charger", "der Akku ist unter 20 %; am Ladekabel mache ich weiter");
            case SAVER: return Lang.t("the phone is saving power", "das Handy spart gerade Strom");
            case WARM: return Lang.t("the phone is warm", "das Handy ist warm") + warm;
            case MEMORY: return Lang.t("the phone needs its memory itself", "das Handy braucht seinen Speicher gerade selbst");
            case IDLE: return Lang.t("nothing to do right now", "gerade nichts zu tun");
            case TIME: return Lang.t("Android's time for one run was over", "Androids Zeit für einen Lauf war um");
            case STOPPED: return Lang.t("the run was stopped", "der Lauf wurde gestoppt");
            case ERROR: return Lang.t("something went wrong; I try again", "etwas ging schief; ich versuche es wieder");
            default: return "";
        }
    }
    /** What would let her work more, or keeps her from working at all, with the next step for the owner. Empty when all is well. */
    static String advice(Context c) {
        if (!on(c)) return "";
        ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        if (Build.VERSION.SDK_INT >= 28 && am != null && am.isBackgroundRestricted())
            return Lang.t("Battery use for Gen is set to \"Restricted\". So I cannot work while Gen is closed. Please change it to \"Unrestricted\".", "Der Akkuverbrauch für Gen steht auf „Eingeschränkt“. Darum kann ich nicht arbeiten, wenn Gen zu ist. Bitte stell ihn auf „Nicht eingeschränkt“.");
        if (Build.VERSION.SDK_INT >= 28 && !unrestricted(c)) {
            android.app.usage.UsageStatsManager u = (android.app.usage.UsageStatsManager) c.getSystemService(Context.USAGE_STATS_SERVICE);
            int group = 0; try { if (u != null) group = u.getAppStandbyBucket(); } catch (RuntimeException ignored) {}
            if (group >= 40) return Lang.t("The phone has put Gen to sleep. On a Samsung: Settings → Battery → Background usage limits → Never auto sleeping apps, tap + and choose Gen.", "Das Handy hat Gen schlafen gelegt. Bei Samsung: Einstellungen → Akku → Grenzen für die Hintergrundnutzung → Apps, die nie schlafen; tippe auf + und wähle Gen.");
        }
        if (!unrestricted(c)) return Lang.t("Right now Android lets me work in runs of up to 25 minutes, with breaks of up to half an hour. For hours without breaks I need unrestricted battery use.", "Im Moment lässt Android mich in Abschnitten bis 25 Minuten arbeiten, mit Pausen bis zu einer halben Stunde. Für Stunden ohne Pause brauche ich uneingeschränkte Akkunutzung.");
        return "";
    }
    private static String clock(long t) {
        boolean today = new SimpleDateFormat("yyyyDDD", Locale.ROOT).format(new Date(t)).equals(new SimpleDateFormat("yyyyDDD", Locale.ROOT).format(new Date()));
        return new SimpleDateFormat(today ? "HH:mm" : Lang.t("d MMM HH:mm", "d. MMM HH:mm"), Lang.german() ? Locale.GERMAN : Locale.ENGLISH).format(new Date(t));
    }
    /** Tile and widget show the new state; the tile only knows three of them. */
    static void changed(Context c) { int now = state(c); if (now != told) { told = now; GenTile.refresh(c); } GenesisWidget.updateAll(c); }
    private static volatile int told = -1;

    // ---- diary ----

    /** One line per run, numbers only: from, to, reason, battery, warmest, tokens, steps. */
    private static synchronized void write(Context c, long from, long to, String why, SelfWorkLoop l) {
        SharedPreferences p = prefs(c); JSONArray old = runs(p), all = new JSONArray();
        try {
            JSONObject r = new JSONObject().put("a", from).put("b", to).put("w", why);
            if (l != null) { r.put("n", l.steps).put("k", l.tokens).put("p", l.firstBattery).put("q", l.lastBattery); if (!Float.isNaN(l.warmest)) r.put("t", Math.round(l.warmest * 10)); }
            for (int i = Math.max(0, old.length() - RUNS + 1); i < old.length(); i++) all.put(old.get(i));
            all.put(r);
        } catch (JSONException e) { return; }
        p.edit().putString("runs", all.toString()).remove("run").apply();
    }
    private static JSONArray runs(SharedPreferences p) { try { return new JSONArray(p.getString("runs", "[]")); } catch (JSONException e) { return new JSONArray(); } }
    static void forgetRuns(Context c) { prefs(c).edit().remove("runs").apply(); }
    /** The last run in one line, or empty. */
    static String last(Context c) { JSONArray a = runs(prefs(c)); return a.length() == 0 ? "" : told(a.optJSONObject(a.length() - 1)); }
    /** Her runs, the newest first, one line each. */
    static String diary(Context c) { JSONArray a = runs(prefs(c)); StringBuilder b = new StringBuilder(); for (int i = a.length() - 1; i >= 0; i--) b.append(told(a.optJSONObject(i))).append('\n'); return b.toString().trim(); }
    private static String told(JSONObject r) {
        if (r == null) return "";
        StringBuilder b = new StringBuilder(clock(r.optLong("a"))).append(" – ").append(new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(r.optLong("b"))));
        int steps = r.optInt("n");
        if (r.has("n")) b.append(" · ").append(steps).append(steps == 1 ? Lang.t(" step", " Schritt") : Lang.t(" steps", " Schritte"));
        if (r.optInt("p", -1) >= 0 && r.optInt("q", -1) >= 0) b.append(Lang.t(" · battery ", " · Akku ")).append(r.optInt("p")).append(" → ").append(r.optInt("q")).append(" %");
        if (r.has("t")) b.append(Lang.t(" · up to ", " · bis ")).append(Math.round(r.optInt("t") / 10f)).append(" °C");
        String w = r.optString("w"), why;
        try { WorkRules.Now n = new WorkRules.Now(); why = reason(Why.valueOf(w), n); } catch (IllegalArgumentException e) { why = ended(w); }
        return why.isEmpty() ? b.toString() : b.append(" · ").append(why).toString();
    }

    // ---- why Android ended her last time ----

    private static boolean remembered;
    /** Once per start of the app: was a run cut off, and by whom? */
    private static void remember(Context c) {
        if (remembered) return; remembered = true;
        SharedPreferences p = prefs(c); long start = p.getLong("run", 0); if (start == 0) return;       // the last run ended by itself
        long at = start; End end = End.OTHER;
        if (Build.VERSION.SDK_INT >= 30) try {
            boolean updated = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).lastUpdateTime > start;
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            boolean known = false;
            for (ApplicationExitInfo x : am.getHistoricalProcessExitReasons(c.getPackageName(), 0, 16)) {
                if (x.getTimestamp() < start) break;                                                 // the newest comes first; the run was cut off by the oldest one after its start
                if (c.getPackageName().equals(x.getProcessName())) { known = true; at = x.getTimestamp(); end = WorkRules.end(x.getReason(), x.getDescription(), updated); }
            }
            if (!known && System.currentTimeMillis() - android.os.SystemClock.elapsedRealtime() > start) end = End.RESTARTED;
        } catch (Exception ignored) {}
        SharedPreferences.Editor e = p.edit().putLong("cut_at", at).putString("cut", end.name());
        if (end == End.MEMORY) e.putBoolean("gentle", true);
        if (end == End.OWNER) e.putBoolean("halted", true);
        e.apply(); write(c, start, at, "END_" + end.name(), null);
        DiagLog.add("own", "the last run was cut off: " + end.name().toLowerCase(Locale.ROOT));
    }
    /** What ended her when she did not end by herself, as a sentence for the owner. Empty when nothing did. */
    static String lastEnd(Context c) {
        SharedPreferences p = prefs(c); long at = p.getLong("cut_at", 0); if (at == 0) return "";
        String text = ended("END_" + p.getString("cut", "")); return text.isEmpty() ? "" : clock(at) + ": " + text;
    }
    private static String ended(String code) {
        switch (code) {
            case "END_MEMORY": return Lang.t("the phone needed its memory and ended my work; everything before was saved, and from now on I use less memory", "das Handy brauchte seinen Speicher und hat meine Arbeit beendet; alles davor war gespeichert, und ab jetzt brauche ich weniger Speicher");
            case "END_OWNER": return Lang.t("I was stopped in the phone's settings", "ich wurde in den Handy-Einstellungen gestoppt");
            case "END_TOO_MUCH_WORK": return Lang.t("Android ended me because I used too much computing time", "Android hat mich beendet, weil ich zu viel Rechenzeit brauchte");
            case "END_UPDATED": return Lang.t("an update of Gen ended the run", "ein Update von Gen hat den Lauf beendet");
            case "END_RESTARTED": return Lang.t("the phone was switched off or restarted", "das Handy wurde ausgeschaltet oder neu gestartet");
            case "END_NORMAL": return Lang.t("the run ended when Gen was closed", "der Lauf endete, als Gen geschlossen wurde");
            case "END_OTHER": return Lang.t("Android ended my work without a clear reason", "Android hat meine Arbeit ohne klaren Grund beendet");
            default: return "";
        }
    }
}
