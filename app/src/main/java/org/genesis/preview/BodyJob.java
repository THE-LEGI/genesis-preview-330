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
                    Lang.set(c.getSharedPreferences("MainActivity", MODE_PRIVATE).getString("ui_language", Lang.SYSTEM), java.util.Locale.getDefault().getLanguage());
                    List<BodyRules.Finding> serious = Body.serious(c);
                    if (!serious.isEmpty()) tell(c, serious.get(0));
                    String week = Body.weekDue(c);
                    if (week != null) weekly(c, week);
                }
            } catch (RuntimeException ignored) {
            } finally { try { jobFinished(params, false); } catch (RuntimeException ignored) {} }
        }, "genesis-body").start();
        return true;
    }

    @Override public boolean onStopJob(JobParameters params) { return false; }

    /** Update 54: once a week, the week in a few lines. */
    private static void weekly(Context c, String text) {
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); if (nm == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CHANNEL, Lang.t("GENESIS body check", "GENESIS Körper-Check"), NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent show = PendingIntent.getActivity(c, NOTICE + 1, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);OneNotice.join(c,b);
            b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(Lang.t("Gen: my week with this phone", "Gen: Meine Woche mit diesem Handy")).setContentText(Lang.t("Tap to open. The full report is in Settings → Body check.", "Tippen zum Öffnen. Der ganze Bericht steht in Einstellungen → Körper-Check.")).setStyle(new Notification.BigTextStyle().bigText(text)).setContentIntent(show).setAutoCancel(true);
            nm.notify(NOTICE + 1, b.build());
        } catch (RuntimeException ignored) {}
    }

    private static void tell(Context c, BodyRules.Finding f) {
        SharedPreferences p = c.getSharedPreferences(Body.PREF, 0); long now = System.currentTimeMillis();
        if (now - p.getLong("told:" + f.key, 0) < 12 * BodyRules.HOUR) return;
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); if (nm == null) return;
        try {
            if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CHANNEL, Lang.t("GENESIS body check", "GENESIS Körper-Check"), NotificationManager.IMPORTANCE_DEFAULT));
            PendingIntent show = PendingIntent.getActivity(c, NOTICE, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);OneNotice.join(c,b);
            b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(Lang.t("Gen: the phone needs attention", "Gen: Das Handy braucht Aufmerksamkeit")).setContentText(f.text).setStyle(new Notification.BigTextStyle().bigText(f.text)).setContentIntent(show).setAutoCancel(true);
            nm.notify(NOTICE, b.build());
            p.edit().putLong("told:" + f.key, now).apply();
        } catch (RuntimeException ignored) {}
    }
}
