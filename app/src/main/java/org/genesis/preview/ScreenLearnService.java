package org.genesis.preview;

import android.accessibilityservice.AccessibilityService;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Update 34: learns from what the owner reads on the screen. The owner switches it on in Android's
 * accessibility settings and again inside GENESIS; a notification shows that it is reading and offers Pause.
 * It reads visible text only. It never reads password fields or typed text, never reads money, password
 * or identity apps, never reads while the phone is locked, never presses or changes anything and never
 * uses the network. Notes wait encrypted in {@link ScreenInbox}.
 */
public final class ScreenLearnService extends AccessibilityService {
    static final String PREF = "genesis-screen-learn", ON = "on", PAUSED = "paused", PRIVATE_APPS = "private", BLOCKED = "blocked", PICTURES = "pictures";
    static final String TOGGLE = "org.genesis.preview.screen.TOGGLE", REFRESH = "org.genesis.preview.screen.REFRESH";
    private static final String CHANNEL = "genesis_screen_learn";
    private static final int NOTICE = 27201;
    private static volatile boolean connected;
    private final Map<String, Long> lastTime = new HashMap<>();
    private final Map<String, Integer> lastHash = new HashMap<>();
    private long lastWalk;
    private long lastPicture;

    static boolean connected() { return connected; }
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREF, 0); }
    static boolean reading(Context c) { SharedPreferences p = prefs(c); return connected && p.getBoolean(ON, false) && !p.getBoolean(PAUSED, false); }
    /** Ask the running service to show its current state (after a setting changed in the app). */
    static void refresh(Context c) { if (connected) try { c.startService(new Intent(c, ScreenLearnService.class).setAction(REFRESH)); } catch (RuntimeException ignored) {} }

    @Override protected void onServiceConnected() {
        super.onServiceConnected(); connected = true;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            if (nm != null) nm.createNotificationChannel(new NotificationChannel(CHANNEL, Lang.t("Learning from the screen", "Vom Bildschirm lernen"), NotificationManager.IMPORTANCE_LOW));
        }
        notice();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && TOGGLE.equals(intent.getAction())) {
            SharedPreferences p = prefs(this); p.edit().putBoolean(PAUSED, !p.getBoolean(PAUSED, false)).apply();
        }
        notice();
        return START_NOT_STICKY;
    }

    private void notice() {
        try {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            if (nm == null) return;
            SharedPreferences p = prefs(this);
            if (!p.getBoolean(ON, false)) { nm.cancel(NOTICE); return; }
            boolean paused = p.getBoolean(PAUSED, false);
            PendingIntent open = PendingIntent.getActivity(this, NOTICE, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            PendingIntent toggle = PendingIntent.getService(this, NOTICE + 1, new Intent(this, ScreenLearnService.class).setAction(TOGGLE), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);OneNotice.join(this,b);b.setLargeIcon(android.graphics.drawable.Icon.createWithResource(this,R.drawable.genesis_face));
            nm.notify(NOTICE, b.setSmallIcon(R.drawable.ic_stat_gen)
                .setContentTitle(paused ? Lang.t("GENESIS is not reading (paused)", "GENESIS liest nicht mit (pausiert)") : Lang.t("GENESIS is reading along", "GENESIS liest mit"))
                .setContentText(paused ? Lang.t("Tap Continue to let her learn from the screen again.", "Tippe auf Weiter, damit sie wieder vom Bildschirm lernt.")
                    : Lang.t("Visible text in allowed apps. Never passwords. Stays on this phone.", "Sichtbarer Text in erlaubten Apps. Nie Passwörter. Bleibt auf diesem Handy."))
                .setContentIntent(open).setOngoing(!paused).setOnlyAlertOnce(true)
                .addAction(paused ? R.drawable.ic_play_on : R.drawable.ic_pause_on, paused ? Lang.t("Continue", "Weiter") : Lang.t("Pause", "Pause"), toggle).build());
        } catch (RuntimeException ignored) {}
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        try { read(event); } catch (RuntimeException ignored) {} // a strange screen must never disturb the phone
    }

    private void read(AccessibilityEvent event) {
        if (event == null || event.getPackageName() == null) return;
        SharedPreferences p = prefs(this);
        if (!p.getBoolean(ON, false) || p.getBoolean(PAUSED, false)) return;
        String pkg = event.getPackageName().toString();
        Set<String> blocked = p.getStringSet(BLOCKED, new HashSet<>());
        if (!ScreenPolicy.readable(pkg, blocked, p.getBoolean(PRIVATE_APPS, false))) return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastWalk < 1500) return;
        Long before = lastTime.get(pkg);
        if (before != null && now - before < ScreenPolicy.GAP_MS) return;
        android.app.KeyguardManager guard = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (guard != null && guard.isKeyguardLocked()) return;
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null || root.getPackageName() == null || !pkg.contentEquals(root.getPackageName())) return;
        lastWalk = now;
        StringBuilder text = new StringBuilder(); int[] nodes = {0}; boolean[] secret = {false}; String[] previous = {""};
        walk(root, text, nodes, secret, previous, 0);
        if (secret[0] || ScreenPolicy.sensitiveScreen(text.toString())) { lastTime.put(pkg, now); return; }
        if (Build.VERSION.SDK_INT >= 30 && p.getBoolean(PICTURES, false) && ScreenPolicy.pictureDue(now, lastPicture)) {
            // Same screen that passed every check above: an allowed app, no password field, nothing sensitive.
            lastPicture = now;
            ScreenShots.take(this, ScreenPolicy.label(appName(pkg), pkg));
        }
        String found = text.toString().trim();
        Integer old = lastHash.get(pkg); int hash = found.hashCode();
        if (!ScreenPolicy.due(now, before == null ? 0 : before, found.length(), old != null && old == hash)) return;
        lastTime.put(pkg, now); lastHash.put(pkg, hash);
        if (lastTime.size() > 200) { lastTime.clear(); lastHash.clear(); }
        ScreenInbox.add(this, ScreenPolicy.label(appName(pkg), pkg), System.currentTimeMillis() / 1000, found);
    }

    private void walk(AccessibilityNodeInfo n, StringBuilder out, int[] nodes, boolean[] secret, String[] previous, int depth) {
        if (n == null || secret[0] || depth > 40 || nodes[0]++ > ScreenPolicy.MAX_NODES || out.length() >= ScreenPolicy.MAX_CHARS) return;
        if (n.isPassword()) { secret[0] = true; return; }   // a password field anywhere: this screen is not read at all
        if (!n.isVisibleToUser()) return;
        if (!n.isEditable()) {                              // typed text is never read
            String line = ScreenPolicy.line(n.getText());
            if (line.isEmpty()) line = ScreenPolicy.line(n.getContentDescription());
            if (!line.isEmpty() && !line.equals(previous[0])) {
                previous[0] = line;
                int room = ScreenPolicy.MAX_CHARS - out.length();
                out.append(line.length() > room ? line.substring(0, Math.max(0, room)) : line).append('\n');
            }
        }
        for (int i = 0; i < n.getChildCount() && !secret[0]; i++) walk(n.getChild(i), out, nodes, secret, previous, depth + 1);
    }

    private String appName(String pkg) {
        try { return String.valueOf(getPackageManager().getApplicationLabel(getPackageManager().getApplicationInfo(pkg, 0))); }
        catch (Exception e) { int dot = pkg.lastIndexOf('.'); return dot >= 0 && dot < pkg.length() - 1 ? pkg.substring(dot + 1) : pkg; }
    }

    @Override public void onInterrupt() {}
    @Override public boolean onUnbind(Intent intent) { connected = false; cancelNotice(); return super.onUnbind(intent); }
    @Override public void onDestroy() { connected = false; cancelNotice(); super.onDestroy(); }
    private void cancelNotice() { try { NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE); if (nm != null) nm.cancel(NOTICE); } catch (RuntimeException ignored) {} }
}
