package org.genesis.preview;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Update 78: loads the books the owner chose, one after another. A large Wikipedia takes hours, so this goes on while Gen is closed: with a
 * notice that shows how far it is and has a Stop, over Wi-Fi only unless the owner allowed mobile data. What is loaded stays after every
 * stop, and it goes on from there.
 */
public final class BookService extends Service {
    private static final String STOP = "org.genesis.preview.books.STOP", CHANNEL = "genesis_books";
    private static final int NOTICE = 31101, READY = 31102;

    /** What happens with one pack right now. Written by the worker, read by the screen. */
    static final class Job {
        final String pack; volatile long done, all; volatile boolean checking, waiting, stop, running; volatile boolean mobile; volatile double perSecond;
        private long mark, markDone;
        Job(String pack, boolean mobile) { this.pack = pack; this.mobile = mobile; }
        float part() { return all <= 0 ? -1f : Math.min(1f, done / (float) all); }
        /** "12.3 of 23.4 GB · about 2 h 10 min left" */
        String words() {
            if (!running) return Lang.t("Waits for the book before it", "Wartet auf das Buch davor");
            if (waiting) return Lang.t("Waits for Wi-Fi", "Wartet auf WLAN");
            if (all <= 0) return Lang.t("Looks up the newest book…", "Sieht nach dem neuesten Buch…");
            if (checking) return Lang.t("Checks the file: ", "Prüft die Datei: ") + Math.round(100 * part()) + " %";
            String s = BookPacks.size(done) + Lang.t(" of ", " von ") + BookPacks.size(all);
            return perSecond < 1000 || done >= all ? s : s + Lang.t(" · about ", " · noch etwa ") + time((long) ((all - done) / perSecond)) + Lang.t(" left", "");
        }
        /** Only as exact as such a guess can be: "4 min", "1 h 20 min", "9 h". */
        static String time(long seconds) {
            long m = Math.max(1, Math.round(seconds / 60.0)); if (m < 60) return m + Lang.t(" min", " Min."); m = Math.round(m / 10.0) * 10; long h = m / 60;
            return h + Lang.t(" h", " Std.") + (h < 6 && m % 60 > 0 ? " " + m % 60 + Lang.t(" min", " Min.") : "");
        }
        private void at(long done, long all, boolean checking) {
            long now = SystemClock.elapsedRealtime(); if (mark == 0 || checking != this.checking || done < markDone) { mark = now; markDone = done; perSecond = 0; }
            else if (now - mark > 8000) { double v = (done - markDone) * 1000d / (now - mark); perSecond = perSecond <= 0 ? v : 0.6 * perSecond + 0.4 * v; mark = now; markDone = done; }
            this.done = done; this.all = all; this.checking = checking; waiting = false;
        }
    }
    private static final Map<String, Job> QUEUE = new LinkedHashMap<>();
    /** Why the last try of a pack ended, until the next one. */
    private static final Map<String, String> TROUBLE = new LinkedHashMap<>();
    /** Called on the main thread whenever something changed. */
    static final CopyOnWriteArrayList<Runnable> WATCHERS = new CopyOnWriteArrayList<>();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private Thread worker; private long told;

    /** Where the books are: GENESIS's own folder on the memory card. Only a phone without a card keeps them itself. */
    static File folder(Context c) { File card = StorageHome.card(c); return new File(card != null ? card : c.getFilesDir(), "books"); }
    static Job job(String pack) { synchronized (QUEUE) { return QUEUE.get(pack); } }
    static String trouble(String pack) { synchronized (QUEUE) { return TROUBLE.get(pack); } }
    static boolean busy() { synchronized (QUEUE) { return !QUEUE.isEmpty(); } }
    /** Whether the way to the internet costs data volume. */
    static boolean mobile(Context c) { try { ConnectivityManager m = c.getSystemService(ConnectivityManager.class); return m != null && m.getActiveNetwork() != null && m.isActiveNetworkMetered(); } catch (RuntimeException e) { return false; } }
    private static boolean online(Context c) { try { ConnectivityManager m = c.getSystemService(ConnectivityManager.class); return m == null || m.getActiveNetwork() != null; } catch (RuntimeException e) { return true; } }

    /** Puts a book in line. False when Android does not let the service start. */
    static boolean load(Context c, String pack, boolean mobile) {
        synchronized (QUEUE) { TROUBLE.remove(pack); Job j = QUEUE.get(pack); if (j != null) { j.mobile |= mobile; return true; } QUEUE.put(pack, new Job(pack, mobile)); }
        try { Intent i = new Intent(c, BookService.class); if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i); changed(); return true; }
        catch (RuntimeException e) { synchronized (QUEUE) { QUEUE.remove(pack); TROUBLE.put(pack, Lang.t("Android did not let the download start. Open Gen and try again.", "Android hat das Laden nicht starten lassen. Öffne Gen und versuch es noch einmal.")); } changed(); return false; }
    }
    static void stop(String pack) { synchronized (QUEUE) { Job j = QUEUE.get(pack); if (j == null) return; j.stop = true; if (!j.running) QUEUE.remove(pack); } changed(); }
    private static void changed() { MAIN.post(() -> { for (Runnable r : WATCHERS) try { r.run(); } catch (RuntimeException ignored) {} }); }

    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel(CHANNEL, Lang.t("Gen: books for offline knowledge", "Gen: Bücher für Offline-Wissen"), NotificationManager.IMPORTANCE_LOW));
    }
    @Override public int onStartCommand(Intent intent, int flags, int id) {
        try { if (Build.VERSION.SDK_INT >= 34) startForeground(NOTICE, notice(null), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE); else startForeground(NOTICE, notice(null)); }
        catch (RuntimeException e) { synchronized (QUEUE) { QUEUE.clear(); } changed(); stopSelf(); return START_NOT_STICKY; }
        if (intent != null && STOP.equals(intent.getAction())) { List<String> all; synchronized (QUEUE) { all = new ArrayList<>(QUEUE.keySet()); } for (String p : all) stop(p); }
        if (worker == null) { worker = new Thread(this::work, "books"); worker.start(); }
        return START_NOT_STICKY;
    }

    private void work() {
        PowerManager.WakeLock awake = null; WifiManager.WifiLock wifi = null;
        try { awake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GENESIS:Books"); awake.setReferenceCounted(false); } catch (RuntimeException ignored) {}
        try { wifi = ((WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE)).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "GENESIS:Books"); wifi.setReferenceCounted(false); wifi.acquire(); } catch (RuntimeException ignored) {}
        final PowerManager.WakeLock lock = awake;
        while (true) {
            Job j; synchronized (QUEUE) { j = QUEUE.isEmpty() ? null : QUEUE.values().iterator().next(); if (j != null) j.running = true; }
            if (j == null) break;
            changed(); String trouble = null; boolean ready = false;
            try {
                hold(lock);
                try { pack(j, lock); } catch (BookPacks.Gone older) { pack(j, lock); }                 // the unfinished file is no longer there: the newest one instead
                ready = true;
            }
            catch (BookPacks.Stopped stopped) { /* the owner's wish: nothing to say */ }
            catch (IOException | RuntimeException e) { trouble = words(e); DiagLog.add("books", j.pack + ": " + e.getClass().getSimpleName() + " " + e.getMessage()); }
            synchronized (QUEUE) { QUEUE.remove(j.pack); if (trouble != null) TROUBLE.put(j.pack, trouble); }
            changed(); if (ready || trouble != null) announce(j.pack, trouble);
        }
        try { if (lock != null) lock.release(); } catch (RuntimeException ignored) {}
        try { if (wifi != null) wifi.release(); } catch (RuntimeException ignored) {}
        MAIN.post(() -> { worker = null; if (busy()) { worker = new Thread(this::work, "books"); worker.start(); } else { stopForeground(true); stopSelf(); } });
    }
    private static void hold(PowerManager.WakeLock lock) { try { if (lock != null) lock.acquire(20 * 60 * 1000L); } catch (RuntimeException ignored) {} }

    private void pack(final Job j, final PowerManager.WakeLock lock) throws IOException {
        final BookPacks.Pack p = BookPacks.find(j.pack); if (p == null) throw new IOException("Unknown book.");
        final File folder = folder(this); if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException(Lang.t("I cannot write to the memory card.", "Ich kann nicht auf die Speicherkarte schreiben."));
        final long[] held = {SystemClock.elapsedRealtime()};
        BookPacks.Guard guard = new BookPacks.Guard() {
            @Override public boolean stopped() { return j.stop; }
            @Override public void rest(int seconds) {
                long until = SystemClock.elapsedRealtime() + seconds * 1000L, since = SystemClock.elapsedRealtime(); boolean free = false;
                while (!j.stop) {
                    boolean closed = !online(BookService.this) || !j.mobile && mobile(BookService.this);
                    if (closed != j.waiting) { j.waiting = closed; tell(j, true); }
                    long now = SystemClock.elapsedRealtime(); if (!closed && now >= until) break;
                    if (closed && !free && now - since > 60_000L) { free = true; try { if (lock != null) lock.release(); } catch (RuntimeException ignored) {} }      // hours without Wi-Fi must not cost the battery
                    try { Thread.sleep(closed ? 3000 : 400); } catch (InterruptedException e) { j.stop = true; }
                }
                if (free) hold(lock);
            }
        };
        guard.rest(0); if (j.stop) throw new BookPacks.Stopped();
        // An unfinished file goes on first, exactly as it was begun. Then the newest file of every part that is not there yet.
        List<BookPacks.Ticket> todo = new ArrayList<>(); boolean[] have = new boolean[p.names.length];
        for (BookPacks.Ticket t : BookPacks.unfinished(folder)) { int part = BookPacks.part(p, t.file()); if (part >= 0 && !have[part]) { todo.add(t); have[part] = true; } }
        if (todo.size() < p.names.length) {
            List<BookPacks.Entry> newest = BookPacks.newest(p, BookPacks.books(BookPacks.HTTPS, p.category, p.language)); int found = 0;
            for (int i = 0; i < newest.size(); i++) { BookPacks.Entry e = newest.get(i); if (e == null || have[i]) continue; found++; if (!new File(folder, e.file()).isFile()) { if (j.stop) throw new BookPacks.Stopped(); todo.add(BookPacks.ticket(BookPacks.HTTPS, e)); } }
            if (todo.isEmpty() && found == 0) throw new IOException(Lang.t("Kiwix does not offer this book at the moment.", "Kiwix bietet dieses Buch gerade nicht an."));
        }
        long all = 0, before = 0; for (BookPacks.Ticket t : todo) all += t.size;
        long need = BookPacks.RESERVE; for (BookPacks.Ticket t : todo) need += t.size - Math.min(t.size, BookPacks.part(folder, t.file()).length());
        if (folder.getUsableSpace() < need) throw new IOException(Lang.t("Not enough room on the card: ", "Nicht genug Platz auf der Karte: ") + BookPacks.size(need) + Lang.t(" are needed, ", " werden gebraucht, ") + BookPacks.size(folder.getUsableSpace()) + Lang.t(" are free.", " sind frei."));
        final long total = all;
        for (BookPacks.Ticket t : todo) {
            final long base = before;
            File done = BookPacks.load(BookPacks.HTTPS, t, folder, guard, (at, size, checking) -> {
                long now = SystemClock.elapsedRealtime(); if (now - held[0] > 10 * 60 * 1000L) { held[0] = now; hold(lock); }
                if (checking) j.at(at, size, true); else j.at(base + at, total, false); tell(j, false);
            });
            before += t.size; int part = BookPacks.part(p, t.file());
            // The older file of the same book is of no use any more.
            File[] old = folder.listFiles((d, n) -> !n.equals(done.getName()) && part >= 0 && BookPacks.part(p, n) == part && n.compareTo(done.getName()) != 0); if (old != null) for (File f : old) if (!f.delete()) DiagLog.add("books", "an older file could not be removed");
        }
    }
    private static String words(Exception e) {
        if (e instanceof BookPacks.Gone) return Lang.t("Kiwix does not offer this book at the moment.", "Kiwix bietet dieses Buch gerade nicht an.");
        String m = e.getMessage(); if (m == null || m.isEmpty()) m = e.getClass().getSimpleName();
        return m.startsWith("HTTP ") || m.equals("No connection.") ? Lang.t("Kiwix does not answer right now. Try again later.", "Kiwix antwortet gerade nicht. Versuch es später noch einmal.") : m;
    }

    private void tell(Job j, boolean now) { long t = SystemClock.elapsedRealtime(); if (!now && t - told < 900) return; told = t; changed(); try { getSystemService(NotificationManager.class).notify(NOTICE, notice(j)); } catch (RuntimeException ignored) {} }
    private PendingIntent home(int code) { return PendingIntent.getActivity(this, code, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE); }
    private Notification notice(Job j) {
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);OneNotice.join(this,b);
        BookPacks.Pack p = j == null ? null : BookPacks.find(j.pack); PendingIntent stop = PendingIntent.getService(this, NOTICE, new Intent(this, BookService.class).setAction(STOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle("Gen · " + (p == null ? Lang.t("Books", "Bücher") : p.title())).setContentText(j == null ? Lang.t("Begins…", "Beginnt…") : j.words()).setContentIntent(home(NOTICE)).setOngoing(true).setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE).addAction(R.drawable.ic_x, Lang.t("Stop", "Anhalten"), stop);
        if (j != null && j.all > 0 && !j.waiting) b.setProgress(1000, Math.round(1000 * Math.max(0f, j.part())), false); else if (j == null || !j.waiting) b.setProgress(0, 0, true);
        return b.build();
    }
    private void announce(String pack, String trouble) {
        BookPacks.Pack p = BookPacks.find(pack); if (p == null || MainActivity.visible) return;
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);OneNotice.join(this,b);
        b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle("Gen · " + p.title()).setContentText(trouble != null ? trouble : Lang.t("The book is ready. I can look things up in it without internet.", "Das Buch ist fertig. Ich kann ohne Internet darin nachsehen.")).setContentIntent(home(READY)).setAutoCancel(true).setVisibility(Notification.VISIBILITY_PRIVATE);
        try { getSystemService(NotificationManager.class).notify(READY, b.build()); } catch (RuntimeException ignored) {}
    }
    @Override public void onTaskRemoved(Intent root) { super.onTaskRemoved(root); }          // what the owner started goes on, visibly
    @Override public void onDestroy() { synchronized (QUEUE) { for (Job j : QUEUE.values()) j.stop = true; if (worker == null) QUEUE.clear(); } super.onDestroy(); }
    @Override public IBinder onBind(Intent intent) { return null; }
}
