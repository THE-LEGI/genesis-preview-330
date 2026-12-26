package org.genesis.preview;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import java.util.List;

/**
 * Update 52: about once an hour Gen takes one measurement of the phone (battery, heat, working memory, storage),
 * also while the app is closed. It takes a moment, uses no internet and reads nothing personal. The owner sees
 * the switch in Settings → Body check and can turn the watch off. Only a serious finding makes a notification,
 * and the same one at most once in twelve hours.
 */
public final class BodyJob extends JobService {
    private static final int ID = 90052, NOTICE = 90053;
    private static final String CHANNEL = "genesis_body";

    static void ensure(Context c) {
        try {
            JobScheduler js = c.getSystemService(JobScheduler.class); if (js == null) return;
            if (!Body.watching(c) && !SelfWork.on(c)) { js.cancel(ID); return; }
            if (js.getPendingJob(ID) != null) return;
            js.schedule(new JobInfo.Builder(ID, new ComponentName(c, BodyJob.class)).setPeriodic(60 * 60000L).setPersisted(true).build());
        } catch (RuntimeException ignored) {}
    }

    @Override public boolean onStartJob(final JobParameters params) {
        final Context c = getApplicationContext();
        new Thread(() -> {
            try {
                SelfWork.look(c, false);                             // Update 78: can she go on with her own work?
                if (Body.watching(c)) {
                    SelfWork.language(c);
                    tell(c, Body.serious(c));
                    String week = Body.weekDue(c);
                    if (week != null) weekly(c, week);
                }
                tidy(c);
            } catch (RuntimeException ignored) {
            } finally { try { jobFinished(params, false); } catch (RuntimeException ignored) {} }
        }, "genesis-body").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return false; }

    /** Update 78: after large deletions her database gives the room back to the phone. Only while it is charging, Gen is not on the screen and nothing is going on; when her data is closed, nothing happens. */
    private static void tidy(Context c) {
        WorkRules.Now n = SelfWork.now(c); if (!n.plugged || n.busy || MainActivity.visible || SelfWork.running()) return;
        try { if (com.chaquo.python.Python.isStarted()) Head.PYTHON.ask("tidy", new org.json.JSONObject()); } catch (Exception | LinkageError ignored) {}
    }

    /** Update 54: once a week, the week in a few lines. */
    private static void weekly(Context c, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); if (nm == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CHANNEL, Lang.t("GENESIS body check", "GENESIS Körper-Check"), NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent show = Places.open(c, Places.BODY);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);OneNotice.join(c,b);
            b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(Lang.t("Gen: my week with this phone", "Gen: Meine Woche mit diesem Handy")).setContentText(Lang.t("Tap to open. The full report is in Settings → Body check.", "Tippen zum Öffnen. Der ganze Bericht steht in Einstellungen → Körper-Check.")).setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(show).setAutoCancel(true);
            nm.notify(NOTICE + 1, b.build());
        } catch (RuntimeException ignored) {}
    }

    private static void tell(Context c, List<BodyRules.Finding> serious) {
        final SharedPreferences p = c.getSharedPreferences(Body.PREF, 0); long now = System.currentTimeMillis();
        List<BodyRules.Finding> all = BodyRules.worth(serious, key -> p.getLong("told:" + key, 0), now); if (all.isEmpty()) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); if (nm == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CHANNEL, Lang.t("GENESIS body check", "GENESIS Körper-Check"), NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent show = Places.open(c, Places.BODY); String first = all.get(0).text, text = BodyRules.lines(all);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);OneNotice.join(c,b);
            b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(Lang.t("Gen: the phone needs attention", "Gen: Das Handy braucht Aufmerksamkeit")).setContentText(all.size() == 1 ? first : all.size() + Lang.t(" things. ", " Punkte. ") + first).setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(show).setAutoCancel(true);
            nm.notify(NOTICE, b.build());
            SharedPreferences.Editor e = p.edit(); for (BodyRules.Finding f : all) e.putLong("told:" + f.key, now); e.apply();
        } catch (RuntimeException ignored) {}
    }
}
