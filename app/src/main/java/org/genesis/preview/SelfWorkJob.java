package org.genesis.preview;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.job.JobParameters;
import android.app.job.JobService;
import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import org.genesis.preview.WorkRules.Why;

/**
 * Update 78: her own work in runs of up to 25 minutes, one after the other. Android starts such a run without any special
 * permission, charging or not. Two job numbers take turns, because planning a number that is running would stop that run.
 * With the owner's permission for unrestricted battery use the job only starts the service, which goes on for hours.
 */
public final class SelfWorkJob extends JobService {
    private volatile SelfWorkLoop mine;
    private volatile int number;                // the job that is running it; one object serves all numbers

    @Override public boolean onStartJob(final JobParameters p) {
        final Context c = getApplicationContext(); final int other = WorkRules.other(p.getJobId());
        SelfWork.language(c);
        if (Say.mine(p.getJobId())) { Say.deliver(c, p.getJobId(), () -> end(p)); return true; }
        if (SelfWork.running() || SelfWorkService.active()) return false;                 // whoever works now plans the next run
        Why w = SelfWork.why(c);
        if (w != Why.NONE || SelfWork.settle() > 0) { SelfWork.plan(c, other, w, 0); SelfWork.changed(c); return false; }
        if (SelfWork.unrestricted(c) && SelfWorkService.start(c)) return false;
        final SelfWorkLoop l = SelfWork.maker.make(c);
        if (!SelfWork.claim(l)) { SelfWork.plan(c, other, Why.OPEN, 0); return false; }
        number = p.getJobId(); mine = l; final long since = System.currentTimeMillis();
        SelfWork.show(""); show(p, SelfWorkNotice.build(c, SelfWork.line(), since));
        l.report(new SelfWorkLoop.Events() { @Override public void line(String now) { SelfWork.show(now); post(c, SelfWorkNotice.build(c, SelfWork.line(), since)); SelfWork.changed(c); } });
        new Thread(() -> {
            long pause = WorkRules.pause(Why.ERROR, 0, 0);
            try { pause = SelfWork.work(c, l, SystemClock.elapsedRealtime() + WorkRules.pieceMs(Build.VERSION.SDK_INT), wait -> false); }     // returns only when all threads of the model have ended
            finally { mine = null; SelfWork.plan(c, other, l.why, pause); clear(c); SelfWork.changed(c); end(p); }
        }, "genesis-selfwork").start();
        return true;
    }

    /** Android wants the run to end: its time is over, the phone is too warm, or the owner stopped it in the list of active apps. */
    @Override public boolean onStopJob(JobParameters p) {
        SelfWorkLoop l = mine; if (l == null || p.getJobId() != number) return false;
        int reason = Build.VERSION.SDK_INT >= 31 ? p.getStopReason() : 0;
        if (Build.VERSION.SDK_INT >= 31 && reason == JobParameters.STOP_REASON_USER) SelfWork.halted(this);
        l.stop(); DiagLog.add("own", "Android ended the run, reason " + reason);
        SelfWork.plan(getApplicationContext(), WorkRules.other(p.getJobId()), Why.STOPPED, 0);
        return false;                                                                     // the other number is planned already
    }

    private void show(JobParameters p, Notification n) {
        // From Android 14 on the notice belongs to the job: Android takes it away with the job, also when it ends her abruptly.
        if (Build.VERSION.SDK_INT >= 34) try { setNotification(p, SelfWorkNotice.ID, n, JobService.JOB_END_NOTIFICATION_POLICY_REMOVE); return; } catch (RuntimeException ignored) {}
        post(this, n);
    }
    private static void post(Context c, Notification n) { try { NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm != null) nm.notify(SelfWorkNotice.ID, n); } catch (RuntimeException ignored) {} }
    private static void clear(Context c) { try { NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm != null) nm.cancel(SelfWorkNotice.ID); } catch (RuntimeException ignored) {} OneNotice.later(c); }
    private void end(JobParameters p) { try { jobFinished(p, false); } catch (RuntimeException ignored) {} }
}
