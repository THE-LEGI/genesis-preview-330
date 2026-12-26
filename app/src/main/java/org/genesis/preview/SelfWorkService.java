package org.genesis.preview;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.genesis.preview.WorkRules.Why;

/**
 * Update 78: her own work for hours, and her answer when the owner replies in a notice. Android lets it start in the background
 * only with the owner's permission for unrestricted battery use, or right after a tap of the owner; otherwise the job does the work.
 * The notice with Stop stands there the whole time. The processor is kept awake only while she works, never during a break.
 */
public final class SelfWorkService extends Service {
    static final String REPLY = "org.genesis.preview.self.REPLY";
    /** No end from the clock: the rules end a run. The value only tells her head that there is plenty of time. */
    private static final long LONG_RUN = 12 * WorkRules.HOUR;
    /** Breaks up to this length are spent here. For a longer one the service ends, and the next look is planned. */
    private static final long SHORT_BREAK = 20 * WorkRules.MINUTE;
    /** After a reply she stays ready for a moment, because the owner often writes again. */
    private static final long LISTEN = 3 * WorkRules.MINUTE;
    /** One step never takes longer; the lock is renewed with every step. */
    private static final long AWAKE = 40 * WorkRules.MINUTE;
    /** A run that is just ending gives its place back within this time. */
    private static final long ENDING = 30_000L;

    private static volatile SelfWorkService live;
    private static volatile long asked = -60_000L;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ConcurrentLinkedQueue<String[]> mail = new ConcurrentLinkedQueue<>();
    private final Object bell = new Object();
    private boolean rang;                       // guarded by bell
    private volatile boolean closed;
    private Thread worker;                      // main thread only
    private int lastStart;                      // main thread only
    private PowerManager.WakeLock awake;
    private volatile long since;

    /** False when Android does not allow it now. */
    static boolean start(Context c) {
        try {
            Intent i = new Intent(c, SelfWorkService.class); asked = SystemClock.elapsedRealtime();
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
            return true;
        } catch (RuntimeException refused) { asked = -60_000L; return false; }      // ForegroundServiceStartNotAllowedException, from Android 12 on
    }
    /** It works, has a break, or was asked to start a moment ago. */
    static boolean active() { return live != null || SystemClock.elapsedRealtime() - asked < 10_000L; }
    /** Ends a break: there is news, or Gen was opened. */
    static void wake() { SelfWorkService s = live; if (s != null) s.ring(); }

    @Override public void onCreate() {
        super.onCreate(); SelfWork.language(this); live = this; since = System.currentTimeMillis();
        PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE);
        if (pm != null) { awake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "genesis:selfwork"); awake.setReferenceCounted(false); }
    }

    @Override public int onStartCommand(Intent i, int flags, int startId) {
        lastStart = startId; closed = false; live = this;
        // Android demands this within seconds after every start, also when there turns out to be nothing to do.
        try {
            Notification n = OneNotice.top(OneNotice.OWN, SelfWorkNotice.build(this, SelfWork.line(), since));
            if (Build.VERSION.SDK_INT >= 34) startForeground(OneNotice.ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE); else startForeground(OneNotice.ID, n);
        } catch (RuntimeException refused) {
            DiagLog.add("own", "Android refused the service: " + refused.getClass().getSimpleName());
            if (worker == null) { SelfWork.plan(this, WorkRules.JOB_A, Why.STOPPED, 0); close(); }
            return START_NOT_STICKY;
        }
        if (i != null && REPLY.equals(i.getAction())) { String[] m = Say.answer(this, i); if (m != null && !SelfWork.pass(m[0], m[1])) mail.add(m); ring(); }
        if (worker == null) { if (i != null && REPLY.equals(i.getAction()) && mail.isEmpty()) close(); else begin(); }
        return START_NOT_STICKY;                // no blind restart by Android: the next look checks every rule again
    }
    private void begin() { worker = new Thread(this::work, "genesis-selfwork"); worker.start(); }

    private void work() {
        Why why = Why.NONE; long pause = 0;
        try {
            while (!closed) {
                SelfWorkLoop l = SelfWork.maker.make(this).report(new SelfWorkLoop.Events() {
                    @Override public void line(String now) { stayAwake(true); SelfWork.show(now); say(SelfWork.line()); SelfWork.changed(SelfWorkService.this); }
                });
                for (String[] m; (m = mail.poll()) != null; ) l.message(m[0], m[1]);
                long calm = l.owes() ? 0 : SelfWork.settle();
                if (calm > 0) { say(Lang.t("I begin in a moment.", "Ich fange gleich an.")); SelfWork.resting(this, Why.NONE, calm); rest(calm); continue; }
                if (!l.owes() && (why = SelfWork.why(this)) != Why.NONE) { pause = WorkRules.pause(why, SelfWork.now(this).heat, 0); if (!shortBreak(why, pause)) break; continue; }
                if (!SelfWork.claim(l, ENDING)) { giveBack(l); why = Why.OPEN; break; }
                stayAwake(true);
                pause = SelfWork.work(this, l, SystemClock.elapsedRealtime() + LONG_RUN, wait -> l.replied || wait < 2 * WorkRules.MINUTE);
                why = l.why;
                if (l.replied && !l.stopped() && pause > LISTEN) { say(Lang.t("I am here in case you write again.", "Ich bin noch da, falls du weiterschreibst.")); rest(LISTEN); if (!mail.isEmpty() || closed) continue; SelfWork.letGo(); }
                if (closed || !mail.isEmpty()) continue;
                if (pause > 0 && !shortBreak(why, pause)) break;
            }
        } catch (RuntimeException e) { why = Why.ERROR; pause = WorkRules.pause(why, 0, 0); DiagLog.add("own", "service: " + e.getClass().getSimpleName()); }
        stayAwake(false); final Why last = why; final long wait = pause;
        main.post(() -> {
            worker = null;
            // The owner wrote at the very last moment, or left Gen again right after opening it: she goes on.
            if (!closed && (!mail.isEmpty() || (last == Why.OPEN || last == Why.STOPPED) && SelfWork.why(this) == Why.NONE)) { begin(); return; }
            SelfWork.letGo(); SelfWork.plan(this, WorkRules.JOB_A, last, wait); close(); SelfWork.changed(this);
        });
    }

    /** A break that is worth staying for. False: the service ends, the next look is planned. */
    private boolean shortBreak(Why why, long ms) {
        if (closed || ms > SHORT_BREAK || !SelfWork.on(this) || why == Why.OPEN || why == Why.STOPPED) return false;
        SelfWork.letGo(); SelfWork.resting(this, why, ms);
        String until = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(new java.util.Date(System.currentTimeMillis() + ms));
        say(Lang.t("Short break until about ", "Kurze Pause bis etwa ") + until + ": " + SelfWork.reason(why, SelfWork.now(this)));
        rest(ms); return !closed;
    }

    /**
     * Waits. A new message, Stop and the opening of Gen end it early. For a longer break the processor may sleep, and an alarm of
     * Android wakes her, up to ten minutes late; a few minutes are simply waited for.
     */
    private void rest(long ms) {
        AlarmManager am = ms > LISTEN ? (AlarmManager) getSystemService(ALARM_SERVICE) : null;
        AlarmManager.OnAlarmListener alarm = () -> { stayAwake(true); ring(); };
        long end = SystemClock.elapsedRealtime() + ms;
        if (am != null) am.setWindow(AlarmManager.ELAPSED_REALTIME_WAKEUP, end, Math.max(60_000L, ms / 2), "genesis-break", alarm, main);
        stayAwake(am == null);
        synchronized (bell) {
            while (!rang && !closed && SystemClock.elapsedRealtime() < end) try { bell.wait(Math.max(1, end - SystemClock.elapsedRealtime())); } catch (InterruptedException e) { break; }
            rang = false;
        }
        if (am != null) am.cancel(alarm);
    }
    private void ring() { synchronized (bell) { rang = true; bell.notifyAll(); } }

    /** Gen is open now: what the owner wrote in the notice goes to the window. */
    private void giveBack(SelfWorkLoop l) { for (String[] m; (m = l.unread()) != null; ) { SelfWork.OpenApp app = SelfWork.openApp; if (app == null || !app.reply(m[0], m[1])) Say.cannotAnswer(this, Why.OPEN); } }
    private void say(String text) { if (!closed) OneNotice.post(this, OneNotice.OWN, SelfWorkNotice.build(this, text, since)); }
    private void stayAwake(boolean on) { PowerManager.WakeLock w = awake; if (w == null) return; try { if (on) w.acquire(AWAKE); else if (w.isHeld()) w.release(); } catch (RuntimeException ignored) {} }

    private void close() {
        closed = true; stayAwake(false);
        try { if (Build.VERSION.SDK_INT >= 24) stopForeground(STOP_FOREGROUND_REMOVE); else stopForeground(true); } catch (RuntimeException ignored) {}
        OneNotice.clear(this, OneNotice.OWN);
        if (live == this) live = null; asked = -60_000L;
        stopSelf(lastStart);
    }
    @Override public void onDestroy() { closed = true; ring(); if (live == this) { live = null; SelfWork.halt(); } OneNotice.clear(this, OneNotice.OWN); stayAwake(false); super.onDestroy(); }
    @Override public IBinder onBind(Intent i) { return null; }
}
