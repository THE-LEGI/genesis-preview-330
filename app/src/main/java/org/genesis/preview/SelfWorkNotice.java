package org.genesis.preview;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;

/**
 * Update 78: the notice that stands there the whole time while she works on her own. It says what she does, never the content,
 * and on the lock screen not even that. Its buttons: Stop (off until the owner switches her on again) and a pause until tomorrow.
 */
final class SelfWorkNotice {
    private SelfWorkNotice() {}
    /** For a run inside a job. The service uses the one place all of Gen's services share (OneNotice). */
    static final int ID = 90101;
    static final String CHANNEL = "gen_self";
    static final String STOP = "org.genesis.preview.self.STOP", PAUSE = "org.genesis.preview.self.PAUSE";

    /** She never works unseen: without permission for this notice nothing runs. */
    static boolean allowed(Context c) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) return false;
        NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm == null || !nm.areNotificationsEnabled()) return false;
        if (Build.VERSION.SDK_INT >= 26) { NotificationChannel ch = nm.getNotificationChannel(CHANNEL); if (ch != null && ch.getImportance() == NotificationManager.IMPORTANCE_NONE) return false; }
        return true;
    }

    /** since: when this run began, as a time of System.currentTimeMillis(). */
    static Notification build(Context c, String text, long since) {
        String title = Lang.t("Gen works on her own", "Gen arbeitet selbstständig");
        if (Build.VERSION.SDK_INT >= 26) { NotificationManager nm = c.getSystemService(NotificationManager.class); if (nm != null) nm.createNotificationChannel(new NotificationChannel(CHANNEL, title, NotificationManager.IMPORTANCE_LOW)); }
        PendingIntent show = PendingIntent.getActivity(c, ID, new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);OneNotice.join(c,b);
        b.setLargeIcon(Icon.createWithResource(c, R.drawable.genesis_face)).setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(title).setContentText(text).setContentIntent(show)
            .setOngoing(true).setOnlyAlertOnce(true).setWhen(since).setShowWhen(true).setUsesChronometer(true).setCategory(Notification.CATEGORY_SERVICE)
            .setVisibility(Notification.VISIBILITY_PRIVATE).setPublicVersion(locked(c, title))
            .addAction(button(c, STOP, R.drawable.ic_stat_gen, Lang.t("Stop", "Stopp"))).addAction(button(c, PAUSE, R.drawable.ic_stat_gen, Lang.t("Pause until tomorrow", "Pause bis morgen")));
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);      // visible from the first second
        return b.build();
    }
    private static Notification locked(Context c, String title) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);OneNotice.join(c,b);
        return b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(title).build();
    }
    private static Notification.Action button(Context c, String action, int icon, String name) {
        PendingIntent tap = PendingIntent.getBroadcast(c, action.hashCode(), new Intent(c, Buttons.class).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Action.Builder(Icon.createWithResource(c, icon), name, tap).build();
    }

    /** The two buttons. Not exported: only Gen's own notice can reach it. */
    public static final class Buttons extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            String what = i == null ? null : i.getAction(); SelfWork.OpenApp app = SelfWork.openApp;
            if (STOP.equals(what)) { SelfWork.stop(c); if (app != null) app.stop(); }
            else if (PAUSE.equals(what)) { SelfWork.pause(c); if (app != null) app.stop(); }
        }
    }
}
