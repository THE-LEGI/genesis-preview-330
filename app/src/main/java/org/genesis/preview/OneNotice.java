package org.genesis.preview;

import android.app.Notification;
import android.app.NotificationManager;
import android.content.Context;

/**
 * Update 53: Gen shows one ongoing notification, not one per background part. Her parts (creating, answering in
 * the background, the open session) all use the same notification place; shown is the most important one that
 * is active. When that part ends, the next one takes the place again. Android keeps a shared notification until
 * the last part using it has stopped.
 */
final class OneNotice {
    private OneNotice() {}
    static final int ID = 27001;
    /** Most important first. */
    static final int STUDIO = 0, WORK = 1, SESSION = 2, OWN = 3;      // Update 78: OWN = her own work while Gen is closed
    private static final Notification[] SLOTS = new Notification[4];

    /** Remembers what this part wants to show and returns what is shown now (for startForeground). */
    static synchronized Notification top(int slot, Notification mine) {
        SLOTS[slot] = mine;
        for (Notification n : SLOTS) if (n != null) return n;
        return mine;
    }

    /** This part has something new to show. */
    static synchronized void post(Context c, int slot, Notification mine) {
        Notification show = top(slot, mine);
        try { NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); if (nm != null) nm.notify(ID, show); } catch (RuntimeException ignored) {}
    }

    /** This part is over: the next most important one takes the place, or the notification goes. */
    static synchronized void clear(Context c, int slot) {
        SLOTS[slot] = null;
        Notification next = null; for (Notification n : SLOTS) if (n != null) { next = n; break; }
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); if (nm == null) return;
            if (next != null) nm.notify(ID, next);
        } catch (RuntimeException ignored) {}
        later(c);
    }

    // Update 56: everything Gen shows belongs to one bundle. With two or more notices Android folds them into one
    // panel with one icon in the top bar; opening the panel shows each of them.
    static final String GROUP = "genesis";
    static final int SUMMARY = 27000;
    private static final String CHANNEL = "genesis_bundle";
    private static final android.os.Handler MAIN = new android.os.Handler(android.os.Looper.getMainLooper());

    /** Puts a notice into Gen's bundle. Called for every notification she builds. */
    static Notification.Builder join(Context c, Notification.Builder b) {
        b.setGroup(GROUP);
        if (android.os.Build.VERSION.SDK_INT >= 26) b.setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN);
        later(c);
        return b;
    }

    /** Checks the bundle a moment later, when Android has taken the new notice in. */
    static void later(Context c) {
        final Context app = c.getApplicationContext();
        MAIN.removeCallbacksAndMessages(GROUP);
        MAIN.postAtTime(() -> bundle(app), GROUP, android.os.SystemClock.uptimeMillis() + 700);
        MAIN.postAtTime(() -> bundle(app), GROUP, android.os.SystemClock.uptimeMillis() + 4000);
    }

    /** Two or more notices: the bundle head is shown. Fewer: it goes, so a single notice stands alone. */
    static void bundle(Context c) {
        try {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE); if (nm == null) return;
            int count = 0; boolean head = false; android.service.notification.StatusBarNotification first = null;
            for (android.service.notification.StatusBarNotification n : nm.getActiveNotifications()) { if (n.getId() == SUMMARY) { head = true; continue; } count++; if (before(n, first)) first = n; }
            if (count < 2) { if (head) nm.cancel(SUMMARY); return; }
            if (android.os.Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new android.app.NotificationChannel(CHANNEL, Lang.t("Gen: bundle of her notices", "Gen: Bündel ihrer Hinweise"), NotificationManager.IMPORTANCE_LOW));
            Notification.Builder b = android.os.Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(c, CHANNEL) : new Notification.Builder(c);
            android.app.PendingIntent open = first == null ? null : first.getNotification().contentIntent; if (open == null) open = Places.open(c, Places.CHAT);
            b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle("Gen").setContentText(count + Lang.t(" notices", " Hinweise")).setGroup(GROUP).setGroupSummary(true).setContentIntent(open).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE);
            if (android.os.Build.VERSION.SDK_INT >= 26) b.setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN);
            nm.notify(SUMMARY, b.build());
        } catch (RuntimeException ignored) {}
    }

    /** Update 78: a tap on the bundle leads where its most important notice leads: something finished comes before something that still runs, the newest first. */
    private static boolean before(android.service.notification.StatusBarNotification n, android.service.notification.StatusBarNotification than) {
        if (n.getNotification().contentIntent == null) return false; if (than == null) return true;
        return n.isOngoing() != than.isOngoing() ? !n.isOngoing() : n.getPostTime() > than.getPostTime();
    }

    /** Update 78: she is making or finishing something for the owner. Her own work waits for that. */
    static synchronized boolean busy() { return SLOTS[STUDIO] != null || SLOTS[WORK] != null; }
    static synchronized int active() { int n = 0; for (Notification x : SLOTS) if (x != null) n++; return n; }
}
