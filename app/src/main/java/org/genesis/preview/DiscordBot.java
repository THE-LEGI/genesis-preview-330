package org.genesis.preview;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.net.ssl.HttpsURLConnection;

/**
 * Update 73: Gen as a Discord bot. The owner creates the bot in Discord's developer portal and gives Gen its token; Gen keeps the token sealed
 * with a key in the Android Keystore and never shows, logs or sends it anywhere except to Discord itself.
 * While the owner's switch is on, this service keeps one connection to Discord's gateway open and answers slash commands and its own buttons
 * (DiscordRules). It is always visible as a notification with Stop. It only runs while the phone is on and Gen was started; there is no hidden start.
 * Update 78: the phone is kept awake only while there is a connection. Without internet the bot rests completely and comes back with the network.
 */
public final class DiscordBot extends Service {
    static final String START = "org.genesis.preview.discord.START", STOP = "org.genesis.preview.discord.STOP";
    private static final String CHANNEL = "genesis_discord", KEY = "genesis_discord_bot", API = "https://discord.com/api/v10";
    private static final int NOTICE = 27105;
    private static final String FILE = "board.jpg";
    static volatile DiscordBot live;
    /** What the settings screen shows. Never contains the token. */
    static volatile String state = "", problem = "";
    static final List<Runnable> watchers = new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile boolean stopped; private volatile GenSocket socket; private Thread worker; private PowerManager.WakeLock wake;
    /** The phone's internet: {@code watched} is false when Android does not tell (then the bot simply tries). Guarded by {@code net}. */
    private final Object net = new Object(); private boolean watched, wakeUp; private Network network;
    /** Shorter waits keep the phone awake, so a change from Wi-Fi to mobile data takes seconds; longer ones let it sleep. */
    private static final long SHORT = 20000L;
    private final ExecutorService answers = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private DiscordRules rules;

    static SharedPreferences prefs(Context c) { return c.getApplicationContext().getSharedPreferences("genesis_discord", Context.MODE_PRIVATE); }
    static boolean on(Context c) { return prefs(c).getBoolean("on", false); }
    static boolean hasToken(Context c) { return !prefs(c).getString("token", "").isEmpty(); }
    static String application(Context c) { return prefs(c).getString("app", ""); }
    static String name(Context c) { return prefs(c).getString("name", ""); }
    static boolean claimed(Context c) { return !prefs(c).getString("owner", "").isEmpty(); }
    private static void tell() { for (Runnable r : watchers) try { r.run(); } catch (RuntimeException ignored) {} }
    private static void state(String now, String trouble) { state = now; problem = trouble; tell(); }

    private static SecretKey key(boolean create) throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
        if (ks.containsAlias(KEY)) return (SecretKey) ks.getKey(KEY, null);
        if (!create) throw new IOException("No bot token saved.");
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());
        return kg.generateKey();
    }
    /** Seals the token with a Keystore key. The shape is checked first, so a pasted password or a wrong text is not stored. */
    static void saveToken(Context c, String token) throws Exception {
        String t = token == null ? "" : token.trim(); if (t.regionMatches(true, 0, "Bot ", 0, 4)) t = t.substring(4).trim();
        if (!DiscordRules.tokenShape(t)) throw new IOException(Lang.t("This does not look like a bot token. Copy it from the Bot page of your application in Discord's developer portal.", "Das sieht nicht wie ein Bot-Token aus. Kopiere es von der Seite „Bot“ deiner Anwendung im Discord-Entwicklerportal."));
        Cipher x = Cipher.getInstance("AES/GCM/NoPadding"); x.init(Cipher.ENCRYPT_MODE, key(true));
        String sealed = Base64.encodeToString(x.getIV(), Base64.NO_WRAP) + ":" + Base64.encodeToString(x.doFinal(t.getBytes(StandardCharsets.UTF_8)), Base64.NO_WRAP);
        if (!prefs(c).edit().putString("token", sealed).remove("app").remove("name").remove("registered").remove("owner").commit()) throw new IOException("Cannot save the token.");
    }
    private static String token(Context c) throws Exception {
        String[] a = prefs(c).getString("token", "").split(":", -1); if (a.length != 2) throw new IOException("No bot token saved.");
        Cipher x = Cipher.getInstance("AES/GCM/NoPadding"); x.init(Cipher.DECRYPT_MODE, key(false), new GCMParameterSpec(128, Base64.decode(a[0], Base64.NO_WRAP)));
        return new String(x.doFinal(Base64.decode(a[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
    }
    /** Deletes the token and its key from this phone and stops the bot. The secrets go first, so nothing that fails afterwards can keep them. */
    static void forget(Context c) {
        prefs(c).edit().clear().commit();
        try { KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null); ks.deleteEntry(KEY); } catch (Exception ignored) {}
        stop(c); prefs(c).edit().clear().commit(); synchronized (GAMES) { games(c).delete(); }      // also what the running bot wrote in the meantime
        state("", "");
    }
    private static final Object GAMES = new Object();
    private static java.io.File games(Context c) { return new java.io.File(c.getApplicationContext().getFilesDir(), "discord_games.json"); }
    /** Writes the running games down after each move, so neither an update of Gen nor a restart of the phone ends them. */
    private void keep() {
        synchronized (GAMES) {
            if (!hasToken(this)) return; java.io.File to = games(this), half = new java.io.File(to.getPath() + ".new");
            try {
                if (rules.running() == 0) { to.delete(); return; }
                try (java.io.FileOutputStream out = new java.io.FileOutputStream(half)) { out.write(rules.save().toString().getBytes(StandardCharsets.UTF_8)); out.getFD().sync(); }
                if (!half.renameTo(to)) throw new IOException("rename");
            } catch (Exception e) { half.delete(); DiagLog.add("discord", "games not kept: " + e.getClass().getSimpleName()); }
        }
    }
    private void takeUp() {
        synchronized (GAMES) {
            java.io.File from = games(this); if (!from.isFile() || from.length() > 1000000) return;
            try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(from))) { byte[] b = new byte[(int) from.length()]; in.readFully(b); int n = rules.restore(new JSONObject(new String(b, StandardCharsets.UTF_8))); if (n > 0) DiagLog.add("discord", "games taken up: " + n); }
            catch (Exception e) { DiagLog.add("discord", "games not readable: " + e.getClass().getSimpleName()); }
        }
    }
    /** The owner's switch. Starting is only possible while Gen is open (Android's rule for services with a notice). */
    static boolean start(Context c) {
        if (!hasToken(c)) return false; prefs(c).edit().putBoolean("on", true).apply();
        try { Intent i = new Intent(c.getApplicationContext(), DiscordBot.class).setAction(START); if (Build.VERSION.SDK_INT >= 26) c.getApplicationContext().startForegroundService(i); else c.getApplicationContext().startService(i); return true; }
        catch (RuntimeException e) { DiagLog.add("discord", "not started: " + e.getClass().getSimpleName()); return false; }
    }
    static void stop(Context c) {
        prefs(c).edit().putBoolean("on", false).apply(); DiscordBot s = live;
        if (s != null) s.finish(); else state("", "");
    }
    /** When Gen opens and the switch is on, the bot comes back. */
    static void resume(Context c) { if (on(c) && hasToken(c) && live == null) start(c); }
    /** A fresh six-digit code for "/gen claim". Shown only inside the app; one try, then it is gone. "" when the bot is not running. */
    static String claimCode() {
        DiscordBot s = live; if (s == null || s.rules == null) return "";
        String code = String.format(java.util.Locale.ROOT, "%06d", new java.security.SecureRandom().nextInt(1000000)); s.rules.claimCode = code; return code;
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate(); live = this;
        if (Build.VERSION.SDK_INT >= 26) { NotificationManager nm = getSystemService(NotificationManager.class); if (nm != null) nm.createNotificationChannel(new NotificationChannel(CHANNEL, Lang.t("Gen's Discord bot", "Gens Discord-Bot"), NotificationManager.IMPORTANCE_LOW)); }
    }

    private Notification notification() {
        PendingIntent show = Places.open(this, Places.DISCORD);
        PendingIntent stop = PendingIntent.getService(this, NOTICE + 1, new Intent(this, DiscordBot.class).setAction(STOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this);OneNotice.join(this,b); if (Build.VERSION.SDK_INT >= 26) b.setChannelId(CHANNEL);
        String line = state.isEmpty() ? Lang.t("Connecting…", "Verbinde…") : state;
        return b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(Lang.t("Gen's Discord bot is on", "Gens Discord-Bot ist an")).setContentText(line)
            .setContentIntent(show).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, Lang.t("Stop", "Stopp"), stop).build();
    }
    private void notice() { try { NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE); if (nm != null && !stopped) nm.notify(NOTICE, notification()); } catch (RuntimeException ignored) {} }
    private void say(String now, String trouble) { state(now, trouble); notice(); }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        // Android requires startForeground after startForegroundService, also when the bot is stopped right away.
        try { if (Build.VERSION.SDK_INT >= 34) startForeground(NOTICE, notification(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE); else startForeground(NOTICE, notification()); }
        catch (RuntimeException e) { DiagLog.add("discord", "no notice: " + e.getClass().getSimpleName()); finish(); return START_NOT_STICKY; }
        if (intent != null && STOP.equals(intent.getAction())) { prefs(this).edit().putBoolean("on", false).apply(); finish(); return START_NOT_STICKY; }
        if (worker == null && !stopped) {
            try { PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE); if (pm != null) { wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "genesis:discord"); wake.setReferenceCounted(false); } } catch (RuntimeException ignored) {}
            rules = new DiscordRules(phone, new java.util.Random()); rules.owner = prefs(this).getString("owner", ""); watchNetwork();
            worker = new Thread(this::run, "genesis-discord"); worker.start();
        }
        return START_NOT_STICKY;      // after Android ended the app, the bot stays off until Gen is opened again; nothing restarts in secret
    }

    /** Ends everything; safe on the main thread: the line is only cut here, its own thread closes it properly. */
    private void finish() {
        letGo(); try { stopForeground(true); } catch (RuntimeException ignored) {}
        stopSelf(); if (problem.isEmpty()) state("", ""); else tell();
    }
    private void letGo() {
        stopped = true; GenSocket s = socket; if (s != null) s.cut(); Thread w = worker; if (w != null) w.interrupt(); rest();
        try { ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE); if (cm != null && watched) { watched = false; cm.unregisterNetworkCallback(netWatch); } } catch (RuntimeException ignored) {}
    }
    @Override public void onDestroy() { letGo(); answers.shutdown(); if (live == this) live = null; super.onDestroy(); }      // an answer that is already being written is still sent

    // ---------------------------------------------------------------- when the phone may sleep

    /** Keeps the processor on for this long. Each heartbeat asks again, so a hanging thread can never keep the phone awake. */
    private synchronized void awake(long millis) { try { if (wake != null && !stopped) wake.acquire(millis); } catch (RuntimeException ignored) {} }
    private synchronized void rest() { try { if (wake != null && wake.isHeld()) wake.release(); } catch (RuntimeException ignored) {} }

    private final ConnectivityManager.NetworkCallback netWatch = new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network now) { changed(now, now); }
        @Override public void onLost(Network gone) { changed(null, gone); }
    };
    /** Another network carries the phone now (or none): a connection over the old one is dead, so it is ended at once instead of waiting for a missed heartbeat. */
    private void changed(Network now, Network about) {
        boolean cut;
        synchronized (net) { if (now == null && network != null && !network.equals(about)) return; cut = network != null && !network.equals(now); network = now; if (now != null) wakeUp = true; net.notifyAll(); }
        if (now != null) awake(15000); GenSocket s = socket; if (cut && s != null) s.cut();
    }
    private void watchNetwork() {
        try { ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE); if (cm == null) return; synchronized (net) { network = cm.getActiveNetwork(); watched = true; } cm.registerDefaultNetworkCallback(netWatch); }
        catch (RuntimeException e) { synchronized (net) { watched = false; } }      // a known fault of some Android 11 phones; then the bot tries again after its usual waits
    }
    /** Without internet: no attempts, no wake lock, just waiting for the network. */
    private void waitForNetwork() throws InterruptedException {
        synchronized (net) { if (!watched || network != null) return; }
        rest(); say(Lang.t("No internet right now. I come back by myself.", "Gerade kein Internet. Ich komme von selbst wieder."), "");
        synchronized (net) { while (!stopped && watched && network == null) net.wait(); }
    }
    /** The wait before the next attempt. A returning network ends it early; a long one lets the phone sleep and sets an alarm. */
    private void pause(long millis) throws InterruptedException {
        long until = android.os.SystemClock.elapsedRealtime() + millis; final android.app.AlarmManager.OnAlarmListener ring = () -> { awake(15000); synchronized (net) { wakeUp = true; net.notifyAll(); } };
        android.app.AlarmManager alarms = millis <= SHORT ? null : (android.app.AlarmManager) getSystemService(ALARM_SERVICE);
        if (alarms == null) awake(millis + 5000);
        else { try { alarms.set(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, until, "genesis:discord", ring, main); } catch (RuntimeException ignored) {} rest(); }
        try { synchronized (net) { wakeUp = false; long left; while (!stopped && !wakeUp && (left = until - android.os.SystemClock.elapsedRealtime()) > 0) net.wait(left); } }
        finally { if (alarms != null) try { alarms.cancel(ring); } catch (RuntimeException ignored) {} }
    }

    // ---------------------------------------------------------------- the connection

    private void run() {
        String token; try { token = token(this); } catch (Exception e) { say("", Lang.t("The saved token cannot be read. Enter it again.", "Das gespeicherte Token lässt sich nicht lesen. Gib es neu ein.")); main.post(this::finish); return; }
        takeUp(); final java.util.Random random = new java.util.Random(); int attempt = 0; String session = null, host = "gateway.discord.gg"; long[] seq = {-1};
        while (!stopped) {
            try { waitForNetwork(); } catch (InterruptedException e) { break; }
            if (stopped) break; awake(60000);
            say(Lang.t("Connecting…", "Verbinde…"), ""); int closed = -1; final boolean[] acked = {true}; Thread beat = null;
            try (GenSocket ws = new GenSocket(session == null ? "gateway.discord.gg" : host, 443, "/?v=10&encoding=json", true)) {
                socket = ws; ws.connect(15000);
                String first = ws.read(); JSONObject hello = first == null ? null : new JSONObject(first);
                if (hello == null || hello.optInt("op") != 10) throw new IOException("no hello");
                final long interval = Math.max(5000, Math.min(120000, hello.getJSONObject("d").optLong("heartbeat_interval", 41250)));
                ws.send(session != null ? DiscordRules.resume(token, session, seq[0]) : DiscordRules.identify(token));
                final long[] seqNow = seq;
                beat = new Thread(() -> {
                    try {
                        Thread.sleep((long) (interval * random.nextDouble()));
                        while (!stopped) { if (!acked[0]) { ws.close(); return; } awake(interval + 60000); acked[0] = false; ws.send(DiscordRules.heartbeat(seqNow[0])); Thread.sleep(interval); }      // no answer to the last beat: the line is dead
                    } catch (InterruptedException | IOException | org.json.JSONException | RuntimeException ignored) { ws.close(); }
                }, "genesis-discord-beat");
                awake(interval + 60000); beat.start(); ws.timeout((int) (interval * 2 + 15000));
                while (!stopped) {
                    String text = ws.read(); if (text == null) { closed = ws.closeCode; break; }
                    JSONObject m = new JSONObject(text); if (!m.isNull("s")) seq[0] = m.optLong("s", seq[0]);
                    switch (m.optInt("op", -1)) {
                        case 0: {
                            String t = m.optString("t"); JSONObject d = m.optJSONObject("d"); if (d == null) break;
                            if ("READY".equals(t)) {
                                attempt = 0; session = d.optString("session_id", null); String again = d.optString("resume_gateway_url").replaceFirst("^wss://", "").replaceAll("[/?].*$", "");
                                host = again.matches("[a-z0-9.-]{1,80}\\.discord\\.gg") ? again : "gateway.discord.gg";      // only Discord's own hosts are ever used
                                JSONObject app = d.optJSONObject("application"), user = d.optJSONObject("user"); String id = app == null ? "" : app.optString("id"), name = user == null ? "" : DiscordRules.plain(user.optString("username"), 40);
                                if (id.matches("\\d{5,25}")) prefs(this).edit().putString("app", id).putString("name", name).apply();
                                say(Lang.t("Online as ", "Online als ") + (name.isEmpty() ? "bot" : name), ""); register(token, id);
                            } else if ("RESUMED".equals(t)) { attempt = 0; say(Lang.t("Online as ", "Online als ") + name(this), ""); }
                            else if ("INTERACTION_CREATE".equals(t)) { final JSONObject one = d; answers.execute(() -> answer(one)); }
                            break;
                        }
                        case 1: ws.send(DiscordRules.heartbeat(seq[0])); break;
                        case 11: acked[0] = true; break;
                        case 7: closed = 4000; break;                                            // Discord asks for a reconnect; the session goes on
                        case 9: if (!m.optBoolean("d")) { session = null; seq[0] = -1; } closed = 4000; Thread.sleep(1000 + random.nextInt(4000)); break;
                        default: break;
                    }
                    if (closed == 4000) break;
                }
            } catch (InterruptedException e) { break; }
            catch (Exception e) { if (!stopped) DiagLog.add("discord", "connection: " + e.getClass().getSimpleName()); }
            finally { socket = null; if (beat != null) beat.interrupt(); }
            if (stopped) break;
            if (closed > 0 && DiscordRules.fatal(closed)) {
                prefs(this).edit().putBoolean("on", false).apply();
                say("", closed == 4004 ? Lang.t("Discord refused the token. Reset it in the developer portal and enter the new one.", "Discord hat das Token abgelehnt. Setze es im Entwicklerportal zurück und gib das neue ein.") : Lang.t("Discord refused the bot's settings (code ", "Discord hat die Einstellungen des Bots abgelehnt (Code ") + closed + ").");
                DiagLog.add("discord", "stopped, close code " + closed); main.post(this::finish); return;
            }
            if (closed > 0 && !DiscordRules.resumable(closed)) { session = null; seq[0] = -1; }
            long wait = DiscordRules.backoff(attempt++, random); say(Lang.t("Reconnecting soon…", "Verbinde gleich neu…"), "");
            try { pause(wait); } catch (InterruptedException e) { break; }
        }
        rest();
    }

    private static JSONObject http(String method, String url, String token, String body) throws IOException { return http(method, url, token, body, null); }
    /** With a picture the answer goes as two parts: the message as JSON and the PNG as its file 0. */
    private static JSONObject http(String method, String url, String token, String body, byte[] png) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection) new java.net.URL(url).openConnection();
        try {
            c.setRequestMethod(method); c.setConnectTimeout(10000); c.setReadTimeout(15000); c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "DiscordBot (https://discord.com/developers, 1.0)"); if (token != null) c.setRequestProperty("Authorization", "Bot " + token);
            if (body != null && png != null) {
                String edge = "gen" + Long.toHexString(new java.security.SecureRandom().nextLong()) + Long.toHexString(System.nanoTime());
                java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream(png.length + body.length() + 400);
                all.write(("--" + edge + "\r\nContent-Disposition: form-data; name=\"payload_json\"\r\nContent-Type: application/json\r\n\r\n").getBytes(StandardCharsets.UTF_8)); all.write(body.getBytes(StandardCharsets.UTF_8));
                all.write(("\r\n--" + edge + "\r\nContent-Disposition: form-data; name=\"files[0]\"; filename=\"" + FILE + "\"\r\nContent-Type: image/jpeg\r\n\r\n").getBytes(StandardCharsets.UTF_8)); all.write(png); all.write(("\r\n--" + edge + "--\r\n").getBytes(StandardCharsets.UTF_8));
                c.setDoOutput(true); c.setRequestProperty("Content-Type", "multipart/form-data; boundary=" + edge); c.setFixedLengthStreamingMode(all.size()); try (OutputStream o = c.getOutputStream()) { all.writeTo(o); }
            } else if (body != null) { byte[] b = body.getBytes(StandardCharsets.UTF_8); c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json"); c.setFixedLengthStreamingMode(b.length); try (OutputStream o = c.getOutputStream()) { o.write(b); } }
            int code = c.getResponseCode(); JSONObject out = new JSONObject(); try { out.put("code", code); } catch (org.json.JSONException ignored) {}
            try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) { if (in != null) { byte[] buf = new byte[4096]; int n, total = 0; while ((n = in.read(buf)) > 0 && total < 262144) total += n; } }
            return out;
        } finally { c.disconnect(); }
    }
    /** Tells Discord which commands exist. Done once per version of Gen: a new version of the app brings the bot's new commands by itself. */
    private void register(String token, String application) {
        String version; try { version = String.valueOf(getPackageManager().getPackageInfo(getPackageName(), 0).versionName); } catch (Exception e) { version = "?"; }
        if (!application.matches("\\d{5,25}") || version.equals(prefs(this).getString("registered", ""))) return;
        try { int code = http("PUT", API + "/applications/" + application + "/commands", token, DiscordRules.commands().toString()).optInt("code"); if (code >= 200 && code < 300) prefs(this).edit().putString("registered", version).remove("classic").apply(); DiagLog.add("discord", "commands registered: " + code); }
        catch (Exception e) { DiagLog.add("discord", "commands not registered: " + e.getClass().getSimpleName()); }
    }
    private void answer(JSONObject interaction) {
        reply(interaction); JSONObject d = interaction.optJSONObject("data"); String about = d == null ? "" : d.optString("custom_id", d.optString("name"));
        if (about.matches("(ch|ttt):.*|chess|tictactoe")) keep();      // after the answer: Discord waits only three seconds for it
    }
    private void reply(JSONObject interaction) {
        try {
            String id = interaction.optString("id"), reply = interaction.optString("token"); if (!id.matches("\\d{5,25}") || !reply.matches("[A-Za-z0-9_.-]{20,400}")) return;
            String ownerBefore = rules.owner; JSONObject body = rules.handle(interaction); if (body == null) return;
            if (!rules.owner.equals(ownerBefore)) { prefs(this).edit().putString("owner", rules.owner).apply(); tell(); }
            byte[] png = null; JSONObject data = body.optJSONObject("data"); String address = API + "/interactions/" + id + "/" + reply + "/callback"; int code;
            if (data != null && data.has("_board")) {
                JSONObject board = (JSONObject) data.remove("_board"); String plain = String.valueOf(data.remove("_text")); png = picture(board);
                if (png == null) { data.put("content", data.optString("content") + "\n" + plain).put("attachments", new org.json.JSONArray()).put("embeds", new org.json.JSONArray()); code = http("POST", address, null, body.toString()).optInt("code"); }      // no picture possible: the board as text
                else {
                    boolean big = !prefs(this).getBoolean("classic", false);
                    code = http("POST", address, null, new JSONObject().put("type", body.getInt("type")).put("data", big ? DiscordRules.large(data, FILE) : DiscordRules.classic(data, FILE)).toString(), png).optInt("code");
                    if (big && code == 400) {      // Discord did not take the large layout: remember it and answer in the classic one right away
                        prefs(this).edit().putBoolean("classic", true).apply(); DiagLog.add("discord", "large layout refused, using the classic one");
                        code = http("POST", address, null, new JSONObject().put("type", body.getInt("type")).put("data", DiscordRules.classic(data, FILE)).toString(), png).optInt("code");
                    }
                }
            } else code = http("POST", address, null, body.toString()).optInt("code");
            if (code >= 300) DiagLog.add("discord", "answer refused: " + code);
        } catch (Exception e) { DiagLog.add("discord", "answer failed: " + e.getClass().getSimpleName()); }
    }

    // ---------------------------------------------------------------- the chess picture, with the board and pieces chosen in Gen

    /** Draws the position with the owner's board colour and piece set: last move, picked piece, its squares and the frame of the control pad. Null when drawing fails. */
    private byte[] picture(JSONObject b) {
        android.graphics.Bitmap bmp = null;
        try {
            ChessRules pos = new ChessRules(b.getString("fen")); int view = b.optInt("view", 1), cursor = b.optInt("cursor", -1), selected = b.optInt("selected", -1), from = b.optInt("from", -1), to = b.optInt("to", -1);
            org.json.JSONArray marks = b.optJSONArray("targets"); boolean[] target = new boolean[64]; for (int i = 0; marks != null && i < marks.length(); i++) { int t = marks.optInt(i, -1); if (t >= 0 && t < 64) target[t] = true; }
            SharedPreferences look = getSharedPreferences(ChessScreen.PREF, MODE_PRIVATE);
            int board = Math.max(0, Math.min(ChessTint.BOARDS - 1, look.getInt("board", ChessTint.FIRST))), set = Math.max(0, Math.min(ChessTint.SETS.length - 1, look.getInt("set", 3))); boolean original = look.getBoolean("original", false);
            int[] tones = ChessTint.tones(board); final int cell = 104, edge = 40, rim = 8, size = cell * 8 + edge * 2;
            bmp = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888); android.graphics.Canvas c = new android.graphics.Canvas(bmp);
            android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG | android.graphics.Paint.FILTER_BITMAP_FLAG);
            // The "Dusk" background of Gen's own chess screen, then a dark rim with a thin bright line around the board.
            p.setShader(new android.graphics.LinearGradient(0, 0, 0, size, ChessTint.DUSK, null, android.graphics.Shader.TileMode.CLAMP)); c.drawRect(0, 0, size, size, p); p.setShader(null);
            p.setColor(0x55000000); c.drawRoundRect(new android.graphics.RectF(edge - rim + 3, edge - rim + 6, size - edge + rim + 3, size - edge + rim + 6), 14, 14, p);
            p.setColor(0xFF1B1A2E); c.drawRoundRect(new android.graphics.RectF(edge - rim, edge - rim, size - edge + rim, size - edge + rim), 14, 14, p);
            p.setStyle(android.graphics.Paint.Style.STROKE); p.setStrokeWidth(2); p.setColor(0x66FFFFFF); c.drawRoundRect(new android.graphics.RectF(edge - rim, edge - rim, size - edge + rim, size - edge + rim), 14, 14, p);
            p.setTextSize(24); p.setTextAlign(android.graphics.Paint.Align.CENTER); p.setFakeBoldText(true);
            for (int row = 0; row < 8; row++) for (int col = 0; col < 8; col++) {
                int r = view == 1 ? 7 - row : row, f = view == 1 ? col : 7 - col, sq = r * 8 + f, x = edge + col * cell, y = edge + row * cell, v = pos.sq[sq];
                p.setStyle(android.graphics.Paint.Style.FILL); p.setColor(tones[((r + f) & 1) == 1 ? 0 : 1]); c.drawRect(x, y, x + cell, y + cell, p);
                if (sq == from || sq == to) { p.setColor(0x73F2C94C); c.drawRect(x, y, x + cell, y + cell, p); }
                if (sq == selected) { p.setColor(0x9934C759); c.drawRect(x, y, x + cell, y + cell, p); }
                if (v != 0) {
                    p.setColor(0x33000000); c.drawOval(new android.graphics.RectF(x + cell * 0.2f, y + cell * 0.8f, x + cell * 0.8f, y + cell * 0.94f), p);      // a soft shadow under the piece
                    android.graphics.Bitmap art = ChessArt.piece(this, set, original ? ChessArt.ORIGINAL : board, v); p.setColor(0xFF000000); if (art != null) c.drawBitmap(art, null, new android.graphics.Rect(x + 4, y + 4, x + cell - 4, y + cell - 4), p);
                }
                if (target[sq]) {
                    if (v == 0) { p.setColor(0xDD34C759); c.drawCircle(x + cell / 2f, y + cell / 2f, cell * 0.17f, p); p.setStyle(android.graphics.Paint.Style.STROKE); p.setStrokeWidth(3); p.setColor(0xFF10331B); c.drawCircle(x + cell / 2f, y + cell / 2f, cell * 0.17f, p); }
                    else { p.setStyle(android.graphics.Paint.Style.STROKE); p.setStrokeWidth(9); p.setColor(0xF0FF453A); c.drawCircle(x + cell / 2f, y + cell / 2f, cell * 0.44f, p); }      // a red ring: this piece can be taken
                }
            }
            if (cursor >= 0 && cursor < 64) {
                int r = cursor >> 3, f = cursor & 7, col = view == 1 ? f : 7 - f, row = view == 1 ? 7 - r : r, x = edge + col * cell, y = edge + row * cell; android.graphics.RectF box = new android.graphics.RectF(x + 6, y + 6, x + cell - 6, y + cell - 6);
                p.setStyle(android.graphics.Paint.Style.STROKE); p.setStrokeWidth(22); p.setColor(0x3300E5FF); c.drawRoundRect(box, 12, 12, p); p.setStrokeWidth(14); p.setColor(0xFF000000); c.drawRoundRect(box, 12, 12, p); p.setStrokeWidth(8); p.setColor(0xFF00E5FF); c.drawRoundRect(box, 12, 12, p);
            }
            p.setStyle(android.graphics.Paint.Style.FILL); p.setColor(0xFFF1EFFF);
            for (int i = 0; i < 8; i++) {
                String file = String.valueOf((char) ('a' + (view == 1 ? i : 7 - i))), rank = String.valueOf(view == 1 ? 8 - i : i + 1); float mid = edge + i * cell + cell / 2f;
                c.drawText(file, mid, size - 5, p); c.drawText(rank, (edge - rim) / 2f, mid + 9, p);
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(65536); return bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, out) ? out.toByteArray() : null;
        } catch (Exception | OutOfMemoryError e) { DiagLog.add("discord", "no board picture: " + e.getClass().getSimpleName()); return null; }
        finally { if (bmp != null) bmp.recycle(); }
    }

    // ---------------------------------------------------------------- the phone side: Gen's own music player

    private <T> T onMain(final java.util.concurrent.Callable<T> job, T otherwise) {
        final Object[] out = {otherwise}; final CountDownLatch done = new CountDownLatch(1);
        main.post(() -> { try { out[0] = job.call(); } catch (Exception ignored) {} done.countDown(); });
        try { done.await(2, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        @SuppressWarnings("unchecked") T result = (T) out[0]; return result;
    }
    private static String line(MusicService.Track t) { String a = DiscordRules.plain(t.artist, 60), s = DiscordRules.plain(t.title, 90); return a.isEmpty() || "unknown".equalsIgnoreCase(a) ? s : s + " · " + a; }
    private final DiscordRules.Phone phone = new DiscordRules.Phone() {
        @Override public String now() { return onMain(() -> { MusicService.Track t = MusicService.running() ? MusicService.current() : null; return t == null ? "" : line(t) + (MusicService.playing ? "" : DiscordRules.PAUSED); }, ""); }
        @Override public List<String> upNext(final int limit) {
            return onMain(() -> { List<String> out = new ArrayList<>(); if (!MusicService.running()) return out; int[] order = MusicService.order; for (int p = MusicService.pos + 1; p < order.length && out.size() < limit; p++) if (order[p] >= 0 && order[p] < MusicService.queue.size()) out.add(line(MusicService.queue.get(order[p]))); return out; }, new ArrayList<String>());
        }
        @Override public String play(String query) {
            final Context c = getApplicationContext(); String need = Build.VERSION.SDK_INT >= 33 ? android.Manifest.permission.READ_MEDIA_AUDIO : android.Manifest.permission.READ_EXTERNAL_STORAGE;
            if (Build.VERSION.SDK_INT >= 23 && c.checkSelfPermission(need) != android.content.pm.PackageManager.PERMISSION_GRANTED) return DiscordRules.NOT_ALLOWED;
            final List<MusicService.Track> found = new ArrayList<>(); String like = "%" + query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            try (Cursor k = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, new String[]{"_id", "title", "artist", "album", "album_id", "duration"}, "is_music != 0 AND (title LIKE ? ESCAPE '\\' OR artist LIKE ? ESCAPE '\\')", new String[]{like, like}, "title")) {
                while (k != null && k.moveToNext() && found.size() < 30) { MusicService.Track t = new MusicService.Track(); t.id = k.getLong(0); t.title = k.getString(1) == null ? "" : k.getString(1); t.artist = k.getString(2) == null ? "" : k.getString(2); t.album = k.getString(3) == null ? "" : k.getString(3); t.albumId = k.getLong(4); t.duration = k.getLong(5); found.add(t); }
            } catch (RuntimeException e) { return DiscordRules.NOT_READABLE; }
            if (found.isEmpty()) return "";
            String lower = query.toLowerCase(java.util.Locale.ROOT); int best = 0; for (int i = 0; i < found.size(); i++) if (found.get(i).title.toLowerCase(java.util.Locale.ROOT).startsWith(lower)) { best = i; break; }
            final int first = best; onMain(() -> { MusicService.start(c, found, first); return true; }, false);
            for (int i = 0; i < 15 && MusicService.live == null; i++) try { Thread.sleep(100); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            if (MusicService.live == null) return DiscordRules.NOT_STARTED;
            return line(found.get(first));
        }
        @Override public boolean control(final String action) {
            return onMain(() -> {
                if (!MusicService.running()) return false; Context c = getApplicationContext();
                if ("next".equals(action)) MusicService.send(c, MusicService.NEXT); else if ("previous".equals(action)) MusicService.send(c, MusicService.PREV);
                else if ("pause".equals(action) == MusicService.playing) MusicService.send(c, MusicService.TOGGLE);
                return true;
            }, false);
        }
    };
}
