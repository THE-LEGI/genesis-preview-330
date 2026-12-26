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
import android.view.accessibility.AccessibilityWindowInfo;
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
 * Update 78: one app shows many pages. In a browser the address and the title decide too ({@link ScreenPages}): sign-in, bank, payment,
 * mail and health pages and private tabs are left out, and only the page itself is read, not the browser around it (address, history, open tabs).
 */
public final class ScreenLearnService extends AccessibilityService {
    static final String PREF = "genesis-screen-learn", ON = "on", PAUSED = "paused", PRIVATE_APPS = "private", BLOCKED = "blocked", PICTURES = "pictures";
    static final String TOGGLE = "org.genesis.preview.screen.TOGGLE", REFRESH = "org.genesis.preview.screen.REFRESH";
    private static final String CHANNEL = "genesis_screen_learn";
    private static final int NOTICE = 27201;
    private static volatile boolean connected;
    private final Map<String, Long> lastTime = new HashMap<>();
    private final Map<String, Integer> lastHash = new HashMap<>();
    private final ScreenPages.Addresses addresses = new ScreenPages.Addresses();
    private long lastWalk;
    private long lastPicture;

    static boolean connected() { return connected; }
    static SharedPreferences prefs(Context c) { return c.getSharedPreferences(PREF, 0); }
    static boolean reading(Context c) { SharedPreferences p = prefs(c); return connected && p.getBoolean(ON, false) && !p.getBoolean(PAUSED, false); }
    /** Ask the running service to show its current state (after a setting changed in the app). */
    static void refresh(Context c) { if (connected) try { c.startService(new Intent(c, ScreenLearnService.class).setAction(REFRESH)); } catch (RuntimeException ignored) {} }

    @Override protected void onServiceConnected() {
        super.onServiceConnected(); connected = true; SelfWork.language(this);       // Android starts this service without the main screen, which knows the language otherwise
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
            PendingIntent open = Places.open(this, Places.LEARN);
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
        Long before = lastTime.get(pkg); boolean due = now - lastWalk >= 1500 && (before == null || now - before >= ScreenPolicy.GAP_MS), browser = ScreenPages.browser(pkg);
        if (!due && !browser) return;
        android.app.KeyguardManager guard = (android.app.KeyguardManager) getSystemService(KEYGUARD_SERVICE);
        if (guard != null && guard.isKeyguardLocked()) return;
        AccessibilityNodeInfo root = root(pkg); if (root == null) return;
        if (due) lastWalk = now;
        Look seen = look(root, pkg, due); if (!due) return;
        if (seen == null) { lastTime.put(pkg, now); return; }
        if (Build.VERSION.SDK_INT >= 30 && p.getBoolean(PICTURES, false) && ScreenPolicy.pictureDue(now, lastPicture) && alone()) {
            // Same screen that passed every check above: an allowed app, an open page, no password field, nothing sensitive, and no other app beside it.
            lastPicture = now;
            ScreenShots.take(this, ScreenPolicy.label(appName(pkg), pkg), () -> { AccessibilityNodeInfo still = root(pkg); return still != null && look(still, pkg, true) != null && alone(); });
        }
        String found = ScreenPages.clean(seen.text.toString());
        Integer old = lastHash.get(pkg); int hash = found.hashCode();
        if (!ScreenPolicy.due(now, before == null ? 0 : before, found.length(), old != null && old == hash)) return;
        lastTime.put(pkg, now); lastHash.put(pkg, hash);
        if (lastTime.size() > 200) { lastTime.clear(); lastHash.clear(); }
        ScreenInbox.add(this, ScreenPolicy.label(appName(pkg), pkg), System.currentTimeMillis() / 1000, found);
    }

    /** The screen of this app, or null when another one is in front. */
    private AccessibilityNodeInfo root(String pkg) { AccessibilityNodeInfo r = getRootInActiveWindow(); return r == null || r.getPackageName() == null || !pkg.contentEquals(r.getPackageName()) ? null : r; }

    /**
     * Reads the screen, or returns null when it must not be read: its fields, its page and its words decide. Mail and messages follow the switch for private apps.
     * @param whole false: no note is due, only the address of the browser is kept in mind, because the address bar hides as soon as the owner scrolls
     */
    private Look look(AccessibilityNodeInfo root, String pkg, boolean whole) {
        boolean browser = ScreenPages.browser(pkg); String address = "";
        if (browser) {
            Look bar = new Look(true, false); walk(root, bar, false, 0);
            if (!bar.web || bar.typing && keyboard()) return null;              // screens of the browser itself (history, open tabs), or an address that is just being typed
            address = addresses.of(pkg, bar.address.toString(), bar.title);
            if (!whole || address == null || bar.secret || ScreenPages.privateTab(bar.own)) return null;
        }
        Look k = new Look(browser, true); walk(root, k, false, 0); String text = k.text.toString();
        if (k.secret || ScreenPolicy.sensitiveScreen(text)) return null;
        int kind = Math.max(k.web ? ScreenPages.page(browser ? address : k.address.toString(), k.title) : ScreenPages.OPEN, ScreenPages.words(text));
        return kind == ScreenPages.OPEN || kind == ScreenPages.TALK && prefs(this).getBoolean(PRIVATE_APPS, false) ? k : null;
    }

    private boolean keyboard() { for (AccessibilityWindowInfo w : getWindows()) if (w.getType() == AccessibilityWindowInfo.TYPE_INPUT_METHOD) return true; return false; }

    /** A picture shows everything: also a second app beside this one (split screen, floating window) and what is being typed. */
    private boolean alone() {
        if (keyboard()) return false; SharedPreferences p = prefs(this); Set<String> blocked = p.getStringSet(BLOCKED, new HashSet<>()); boolean privateApps = p.getBoolean(PRIVATE_APPS, false);
        for (AccessibilityWindowInfo w : getWindows()) {
            AccessibilityNodeInfo r = w.getType() == AccessibilityWindowInfo.TYPE_APPLICATION ? w.getRoot() : null;
            if (r != null && r.getPackageName() != null && !ScreenPolicy.readable(r.getPackageName().toString(), blocked, privateApps)) return false;
        }
        return true;
    }

    /** What one look at the screen finds. The address and the browser's own words serve the decision only and are gone with it. */
    private static final class Look {
        final StringBuilder text = new StringBuilder(), own = new StringBuilder(), address = new StringBuilder();
        final boolean browser, into; String title = "", previous = ""; int nodes, places; boolean web, secret, typing;
        /** @param into false: only the browser around the page, for its address and title */
        Look(boolean browser, boolean into) { this.browser = browser; this.into = into; }

        void keep(String line) {
            if (line.isEmpty() || line.equals(previous)) return;
            previous = line; int room = ScreenPolicy.MAX_CHARS - text.length();
            text.append(line.length() > room ? line.substring(0, Math.max(0, room)) : line).append('\n');
        }
        /** Something that stands outside a page: perhaps its address. */
        void around(CharSequence words) {
            if (words == null) return; if (own.length() < 3000) own.append(words.length() > 200 ? words.subSequence(0, 200) : words).append('\n');
            String a = ScreenPages.address(words); if (!a.isEmpty() && places++ < 4) address.append(address.length() > 0 ? "\n" : "").append(a);
        }
    }

    /** @param page true below the element that holds a web page */
    private void walk(AccessibilityNodeInfo n, Look k, boolean page, int depth) {
        if (n == null || k.secret || depth > 40 || k.nodes++ > ScreenPolicy.MAX_NODES || k.text.length() >= ScreenPolicy.MAX_CHARS) return;
        if (n.isPassword()) { k.secret = true; return; }    // a password field anywhere: this screen is not read at all
        if (!n.isVisibleToUser()) return;
        if (n.isEditable() && ScreenPages.secretField(n.getInputType(), about(n))) { k.secret = true; return; }      // also with the password made visible, and fields for cards and codes
        boolean web = !page && "android.webkit.WebView".contentEquals(String.valueOf(n.getClassName()));
        String line = ScreenPolicy.line(n.getText()); if (line.isEmpty()) line = ScreenPolicy.line(n.getContentDescription());
        if (web) { k.web = true; k.title += (k.title.isEmpty() ? "" : "\n") + line; if (!k.into) return; }
        else if (!page) { k.around(n.getText()); k.around(n.getContentDescription()); k.typing |= n.isEditable() && n.isFocused(); }
        if (!n.isEditable() && (page || web || !k.browser)) k.keep(line);                    // typed text is never read
        for (int i = 0; i < n.getChildCount() && !k.secret; i++) walk(n.getChild(i), k, page || web, depth + 1);
    }

    /** What a field is for: its hint, its name inside the app and its label. */
    private static String about(AccessibilityNodeInfo n) {
        CharSequence hint = Build.VERSION.SDK_INT >= 26 ? n.getHintText() : null;
        return hint + "\n" + n.getViewIdResourceName() + "\n" + n.getContentDescription() + (Build.VERSION.SDK_INT >= 26 && n.isShowingHintText() ? "\n" + n.getText() : "");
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
