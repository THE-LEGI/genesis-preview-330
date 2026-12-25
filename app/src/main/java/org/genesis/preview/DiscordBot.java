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
 */
public final class DiscordBot extends Service {
    static final String START = "org.genesis.preview.discord.START", STOP = "org.genesis.preview.discord.STOP";
    private static final String CHANNEL = "genesis_discord", KEY = "genesis_discord_bot", API = "https://discord.com/api/v10";
    private static final int NOTICE = 27105;
    static volatile DiscordBot live;
    /** What the settings screen shows. Never contains the token. */
    static volatile String state = "", problem = "";
    static final List<Runnable> watchers = new java.util.concurrent.CopyOnWriteArrayList<>();
    private volatile boolean stopped; private volatile GenSocket socket; private Thread worker; private PowerManager.WakeLock wake;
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
    /** Stops the bot and deletes the token and its key from this phone. */
    static void forget(Context c) {
        stop(c); prefs(c).edit().clear().apply();
        try { KeyStore ks = KeyStore.getInstance("AndroidKeyStore"); ks.load(null); ks.deleteEntry(KEY); } catch (Exception ignored) {}
        state("", "");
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
        PendingIntent show = PendingIntent.getActivity(this, NOTICE, new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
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
            try { PowerManager pm = (PowerManager) getSystemService(POWER_SERVICE); if (pm != null) { wake = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "genesis:discord"); wake.setReferenceCounted(false); wake.acquire(); } } catch (RuntimeException ignored) {}
            rules = new DiscordRules(phone, new java.util.Random()); rules.owner = prefs(this).getString("owner", "");
            worker = new Thread(this::run, "genesis-discord"); worker.start();
        }
        return START_NOT_STICKY;      // after Android ended the app, the bot stays off until Gen is opened again; nothing restarts in secret
    }

    private void finish() {
        stopped = true; GenSocket s = socket; if (s != null) s.close(); if (worker != null) worker.interrupt();
        try { if (wake != null && wake.isHeld()) wake.release(); } catch (RuntimeException ignored) {}
        try { stopForeground(true); } catch (RuntimeException ignored) {}
        stopSelf(); if (problem.isEmpty()) state("", ""); else tell();
    }
    @Override public void onDestroy() { stopped = true; GenSocket s = socket; if (s != null) s.close(); answers.shutdownNow(); try { if (wake != null && wake.isHeld()) wake.release(); } catch (RuntimeException ignored) {} if (live == this) live = null; super.onDestroy(); }

    // ---------------------------------------------------------------- the connection

    private void run() {
        String token; try { token = token(this); } catch (Exception e) { say("", Lang.t("The saved token cannot be read. Enter it again.", "Das gespeicherte Token lässt sich nicht lesen. Gib es neu ein.")); main.post(this::finish); return; }
        final java.util.Random random = new java.util.Random(); int attempt = 0; String session = null, host = "gateway.discord.gg"; long[] seq = {-1};
        while (!stopped) {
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
                        while (!stopped) { if (!acked[0]) { ws.close(); return; } acked[0] = false; ws.send(DiscordRules.heartbeat(seqNow[0])); Thread.sleep(interval); }      // no answer to the last beat: the line is dead
                    } catch (InterruptedException | IOException | org.json.JSONException | RuntimeException ignored) { ws.close(); }
                }, "genesis-discord-beat");
                beat.start(); ws.timeout((int) (interval * 2 + 15000));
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
            try { Thread.sleep(wait); } catch (InterruptedException e) { break; }
        }
    }

    private static JSONObject http(String method, String url, String token, String body) throws IOException {
        HttpsURLConnection c = (HttpsURLConnection) new java.net.URL(url).openConnection();
        try {
            c.setRequestMethod(method); c.setConnectTimeout(10000); c.setReadTimeout(15000); c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent", "DiscordBot (https://discord.com/developers, 1.0)"); if (token != null) c.setRequestProperty("Authorization", "Bot " + token);
            if (body != null) { byte[] b = body.getBytes(StandardCharsets.UTF_8); c.setDoOutput(true); c.setRequestProperty("Content-Type", "application/json"); c.setFixedLengthStreamingMode(b.length); try (OutputStream o = c.getOutputStream()) { o.write(b); } }
            int code = c.getResponseCode(); JSONObject out = new JSONObject(); try { out.put("code", code); } catch (org.json.JSONException ignored) {}
            try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) { if (in != null) { byte[] buf = new byte[4096]; int n, total = 0; while ((n = in.read(buf)) > 0 && total < 262144) total += n; } }
            return out;
        } finally { c.disconnect(); }
    }
    /** Tells Discord which commands exist. Done once per version of Gen: a new version of the app brings the bot's new commands by itself. */
    private void register(String token, String application) {
        String version; try { version = String.valueOf(getPackageManager().getPackageInfo(getPackageName(), 0).versionName); } catch (Exception e) { version = "?"; }
        if (!application.matches("\\d{5,25}") || version.equals(prefs(this).getString("registered", ""))) return;
        try { int code = http("PUT", API + "/applications/" + application + "/commands", token, DiscordRules.commands().toString()).optInt("code"); if (code >= 200 && code < 300) prefs(this).edit().putString("registered", version).apply(); DiagLog.add("discord", "commands registered: " + code); }
        catch (Exception e) { DiagLog.add("discord", "commands not registered: " + e.getClass().getSimpleName()); }
    }
    private void answer(JSONObject interaction) {
        try {
            String id = interaction.optString("id"), reply = interaction.optString("token"); if (!id.matches("\\d{5,25}") || !reply.matches("[A-Za-z0-9_.-]{20,400}")) return;
            String ownerBefore = rules.owner; JSONObject body = rules.handle(interaction); if (body == null) return;
            if (!rules.owner.equals(ownerBefore)) { prefs(this).edit().putString("owner", rules.owner).apply(); tell(); }
            int code = http("POST", API + "/interactions/" + id + "/" + reply + "/callback", null, body.toString()).optInt("code"); if (code >= 300) DiagLog.add("discord", "answer refused: " + code);
        } catch (Exception e) { DiagLog.add("discord", "answer failed: " + e.getClass().getSimpleName()); }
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
        @Override public String now() { return onMain(() -> { MusicService.Track t = MusicService.running() ? MusicService.current() : null; return t == null ? "" : line(t) + (MusicService.playing ? "" : " (paused)"); }, ""); }
        @Override public List<String> upNext(final int limit) {
            return onMain(() -> { List<String> out = new ArrayList<>(); if (!MusicService.running()) return out; int[] order = MusicService.order; for (int p = MusicService.pos + 1; p < order.length && out.size() < limit; p++) if (order[p] >= 0 && order[p] < MusicService.queue.size()) out.add(line(MusicService.queue.get(order[p]))); return out; }, new ArrayList<String>());
        }
        @Override public String play(String query) {
            final Context c = getApplicationContext(); String need = Build.VERSION.SDK_INT >= 33 ? android.Manifest.permission.READ_MEDIA_AUDIO : android.Manifest.permission.READ_EXTERNAL_STORAGE;
            if (Build.VERSION.SDK_INT >= 23 && c.checkSelfPermission(need) != android.content.pm.PackageManager.PERMISSION_GRANTED) return "!Gen may not read the phone's music yet. Open Music in Gen once and allow it.";
            final List<MusicService.Track> found = new ArrayList<>(); String like = "%" + query.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            try (Cursor k = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, new String[]{"_id", "title", "artist", "album", "album_id", "duration"}, "is_music != 0 AND (title LIKE ? ESCAPE '\\' OR artist LIKE ? ESCAPE '\\')", new String[]{like, like}, "title")) {
                while (k != null && k.moveToNext() && found.size() < 30) { MusicService.Track t = new MusicService.Track(); t.id = k.getLong(0); t.title = k.getString(1) == null ? "" : k.getString(1); t.artist = k.getString(2) == null ? "" : k.getString(2); t.album = k.getString(3) == null ? "" : k.getString(3); t.albumId = k.getLong(4); t.duration = k.getLong(5); found.add(t); }
            } catch (RuntimeException e) { return "!I could not read the phone's music."; }
            if (found.isEmpty()) return "";
            String lower = query.toLowerCase(java.util.Locale.ROOT); int best = 0; for (int i = 0; i < found.size(); i++) if (found.get(i).title.toLowerCase(java.util.Locale.ROOT).startsWith(lower)) { best = i; break; }
            final int first = best; onMain(() -> { MusicService.start(c, found, first); return true; }, false);
            for (int i = 0; i < 15 && MusicService.live == null; i++) try { Thread.sleep(100); } catch (InterruptedException e) { Thread.currentThread().interrupt(); break; }
            if (MusicService.live == null) return "!Android did not let the player start while Gen is closed. Open Gen on the phone once, then try again.";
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
