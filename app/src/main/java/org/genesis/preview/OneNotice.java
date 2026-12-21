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
    static final int STUDIO = 0, WORK = 1, SESSION = 2;
    private static final Notification[] SLOTS = new Notification[3];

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
    }

    static synchronized int active() { int n = 0; for (Notification x : SLOTS) if (x != null) n++; return n; }
}
