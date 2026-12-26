package org.genesis.preview;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.MediaStore;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Update 68: plays the owner's own music files, also while Gen is in the background or the screen is off.
 * It runs only after the owner started a song, always shows a notice with Previous, Play/Pause, Next and Close, and ends when the owner closes it.
 * It reads the files only to play them. Nothing is changed, copied or sent.
 * Update 78: the list, the song and the time in it are kept ({@link MusicMemory}), so the music goes on where it stopped, also after the app was closed.
 */
public final class MusicService extends Service {
    static final String PLAY = "org.genesis.preview.music.PLAY", TOGGLE = "org.genesis.preview.music.TOGGLE", NEXT = "org.genesis.preview.music.NEXT", PREV = "org.genesis.preview.music.PREV", STOP = "org.genesis.preview.music.STOP";
    static final String CHANNEL = "genesis_music"; static final int NOTICE = 6801;

    static final class Track {
        long id, albumId, duration; String title = "", artist = "", album = "";
        Uri uri() { return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id); }
    }

    // All of this is touched on the main thread only.
    static final List<Track> queue = new ArrayList<>(); static int[] order = new int[0]; static int pos = -1;
    static boolean shuffle, playing, prepared; static int repeat, nextCount; static long sleepAt; static MusicService live;
    static final List<Runnable> watchers = new CopyOnWriteArrayList<>();
    /** The covers of the last songs for the notice and the lock screen, about 1 MB each. By song, not by album: Android puts files without a named album that lie in one folder into the same "album". */
    private static final android.util.LruCache<Long, Bitmap> ART = new android.util.LruCache<>(4);

    static Track current() { return pos >= 0 && pos < order.length && order[pos] < queue.size() ? queue.get(order[pos]) : null; }
    static int position() { MusicService s = live; try { return s != null && prepared && s.player != null ? s.player.getCurrentPosition() : 0; } catch (RuntimeException e) { return 0; } }
    static int duration() { MusicService s = live; try { if (s != null && prepared && s.player != null) return s.player.getDuration(); } catch (RuntimeException ignored) {} Track t = current(); return t == null ? 0 : (int) Math.min(Integer.MAX_VALUE, t.duration); }
    static void seek(int millis) { MusicService s = live; try { if (s != null && prepared && s.player != null) { s.player.seekTo(Math.max(0, millis)); s.publish(); } } catch (RuntimeException ignored) {} }

    /** Starts this list at the chosen song. */
    static void start(Context c, List<Track> list, int index) {
        if (list == null || list.isEmpty()) return;
        List<Track> copy = new ArrayList<>(list); queue.clear(); queue.addAll(copy);
        int first = Math.max(0, Math.min(queue.size() - 1, index));
        order = MusicRules.order(queue.size(), shuffle, first, System.nanoTime()); pos = shuffle ? 0 : first; nextCount = restAt = 0; over = false;
        send(c, PLAY);
    }
    /** Plays the song at this place of the running order. */
    static void jump(Context c, int place) { if (place < 0 || place >= order.length) return; move(place); send(c, PLAY); }
    /** The player goes to this place; the count of songs that were put next follows. */
    private static void move(int place) { nextCount = MusicRules.waiting(pos, nextCount, place); pos = place; restAt = 0; }
    static boolean running() { return live != null && current() != null; }
    /** Update 69: these songs play right after the running one. Each further one is put behind those already waiting, so a list grows in the order it was built. */
    static void playNext(Context c, List<Track> tracks) {
        if (tracks == null || tracks.isEmpty()) return;
        if (!running()) { List<Track> copy = new ArrayList<>(tracks); queue.clear(); queue.addAll(copy); order = MusicRules.order(queue.size(), false, 0, 0L); pos = nextCount = restAt = 0; over = false; send(c, PLAY); return; }
        for (Track t : new ArrayList<>(tracks)) { queue.add(t); order = MusicRules.insert(order, pos + 1 + nextCount, queue.size() - 1); nextCount++; }
        tell();
    }
    /** These songs play after everything else. */
    static void addLast(Context c, List<Track> tracks) {
        if (tracks == null || tracks.isEmpty()) return;
        if (!running()) { playNext(c, tracks); return; }
        for (Track t : new ArrayList<>(tracks)) { queue.add(t); order = MusicRules.insert(order, order.length, queue.size() - 1); }
        tell();
    }
    /** Takes a song that has not played yet out of the list. */
    static void removeAt(int place) { if (place <= pos || place >= order.length) return; if (place <= pos + nextCount) nextCount--; order = MusicRules.remove(order, place); tell(); }
    /** Empties everything after the running song. */
    static void clearUpcoming() { if (pos < 0 || pos >= order.length) return; order = java.util.Arrays.copyOf(order, pos + 1); nextCount = 0; tell(); }
    static void setShuffle(Context c, boolean on) {
        shuffle = on; prefs(c).edit().putBoolean("shuffle", on).apply();
        if (pos >= 0 && pos < order.length) order = MusicRules.reshuffle(order, pos + nextCount, order[pos], on, System.nanoTime());
        tell();
    }
    static void setRepeat(Context c, int mode) { repeat = mode; prefs(c).edit().putInt("repeat", mode).apply(); tell(); }
    static android.content.SharedPreferences prefs(Context c) { return c.getApplicationContext().getSharedPreferences("genesis_music", Context.MODE_PRIVATE); }
    static void restore(Context c) { shuffle = prefs(c).getBoolean("shuffle", false); repeat = prefs(c).getInt("repeat", MusicRules.REPEAT_OFF); }
    static void tell() { if (live != null) keep(live); for (Runnable r : watchers) try { r.run(); } catch (RuntimeException ignored) {} }

    // ---- Update 78: going on where the music stopped ----
    /** The time in the current song. */
    private static int restAt; private static Track startWith;
    /** True after the list has ended by itself: then there is nothing left to go on with. */
    private static boolean over;
    /** What the files say, so only changes are written. */
    private static int[] keptOrder; private static int keptPos, keptNext, keptAt; private static MusicMemory memory; private static boolean nothing; private static long asked;
    /** Reads and writes the files, one after the other and never on the screen thread. The thread ends when there is nothing to do. */
    private static final java.util.concurrent.ThreadPoolExecutor DISK = new java.util.concurrent.ThreadPoolExecutor(1, 1, 5, java.util.concurrent.TimeUnit.SECONDS, new java.util.concurrent.LinkedBlockingQueue<>(), r -> new Thread(r, "gen-music-memory"));
    static { DISK.allowCoreThreadTimeOut(true); }
    private interface Work { void on(MusicMemory m) throws java.io.IOException; }
    private static void disk(Context c, Work w) {
        final Context app = c.getApplicationContext();
        DISK.execute(() -> { try { if (memory == null) memory = new MusicMemory(new java.io.File(app.getNoBackupFilesDir(), "music")); w.on(memory); } catch (java.io.IOException | RuntimeException e) { DiagLog.add("music", "place not kept: " + e.getClass().getSimpleName()); } });
    }

    /** The song the music stopped at, as long as the player is closed. It answers from the memory; the first question only lets a worker read what was kept, and the watchers hear when it is there. */
    static Track remembered(Context c) {
        if (live != null) return null; Track t = current(); if (t != null) return over ? null : t;
        long now = android.os.SystemClock.elapsedRealtime(); if (nothing || asked > 0 && now - asked < 5000 || !MusicScreen.allowed(c)) return null; asked = now; final Context app = c.getApplicationContext();
        disk(app, m -> {
            final MusicMemory.State all = m.read(); final java.util.Map<Long, Track> songs = new java.util.HashMap<>(); if (all != null) for (Track one : MusicScreen.songs(app)) songs.put(one.id, one);
            final MusicMemory.State s = all == null ? null : MusicMemory.without(all, songs.keySet()); new Handler(Looper.getMainLooper()).post(() -> { nothing = all == null; if (s != null && live == null && current() == null) again(s, songs, s.songs.length == all.songs.length); });
        });
        return null;
    }
    /** The kept list is the list of the player again. @param whole false: songs are missing, so the file has to be written anew when the music goes on */
    private static void again(MusicMemory.State s, java.util.Map<Long, Track> songs, boolean whole) {
        queue.clear(); for (long id : s.songs) queue.add(songs.get(id)); order = s.order; pos = keptPos = s.pos; nextCount = keptNext = s.next; restAt = keptAt = s.at; keptOrder = whole ? order : null; over = false; tell();
    }
    /** How far that song had played, in milliseconds. */
    static int rememberedAt(Context c) { return remembered(c) == null ? 0 : restAt; }
    /** Goes on with that list, at the same place of the same song. */
    static void resume(Context c) { if (remembered(c) == null) return; startWith = current(); send(c, PLAY); }

    /** Keeps the list when it has changed, and the place in it. */
    private static void keep(Context c) {
        if (over || current() == null) return; if (live != null && prepared) restAt = position(); final boolean whole = order != keptOrder;
        if (!whole && pos == keptPos && nextCount == keptNext && Math.abs(restAt - keptAt) < 1000) return;
        keptOrder = order; keptPos = pos; keptNext = nextCount; keptAt = restAt; nothing = false; final long[] songs = new long[whole ? queue.size() : 0]; for (int i = 0; i < songs.length; i++) songs[i] = queue.get(i).id;
        final MusicMemory.State s = new MusicMemory.State(songs, order, pos, nextCount, restAt); disk(c, m -> { if (whole) m.keep(s); else m.place(s.pos, s.next, s.at); });
    }
    /** The list is over. */
    private static void finished(Context c) { over = true; keptOrder = null; restAt = 0; disk(c, MusicMemory::forget); }

    static void send(Context c, String action) {
        if (live == null && !PLAY.equals(action)) return;      // nothing is running, so there is nothing to pause, skip or stop
        Intent i = new Intent(c.getApplicationContext(), MusicService.class).setAction(action);
        try { if (Build.VERSION.SDK_INT >= 26 && live == null) c.getApplicationContext().startForegroundService(i); else c.getApplicationContext().startService(i); }
        catch (RuntimeException e) { DiagLog.add("music", "player not started: " + e.getClass().getSimpleName()); }
    }
    /** The owner chose when the music stops by itself; 0 turns the timer off. */
    static void sleep(int minutes) {
        MusicService s = live; sleepAt = minutes <= 0 ? 0 : System.currentTimeMillis() + minutes * 60_000L;
        if (s != null) { s.ui.removeCallbacks(s.sleeper); if (minutes > 0) s.ui.postDelayed(s.sleeper, minutes * 60_000L); }
        tell();
    }

    /** The cover of a song's album, or null when the file has none. Worker thread. */
    static Bitmap art(Context c, Track t, int size) {
        if (t == null) return null;
        try {
            if (Build.VERSION.SDK_INT >= 29) return c.getContentResolver().loadThumbnail(t.uri(), new android.util.Size(size, size), null);
            try (java.io.InputStream in = c.getContentResolver().openInputStream(ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), t.albumId))) {
                android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options(); o.inSampleSize = 2; return android.graphics.BitmapFactory.decodeStream(in, null, o);
            }
        } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) { return null; }
    }

    private MediaPlayer player; private MediaSession session; private AudioManager audio; private final Handler ui = new Handler(Looper.getMainLooper());
    private boolean resumeOnGain, focused, noisyOn, wanted; private int errors; private long artFor = -1;
    /** Update 78: songs that could not be played since the last one that could, and what the notice says when the music had to stop because of them. */
    private final List<String> lost = new ArrayList<>(); private String trouble = "";
    private final Runnable sleeper = () -> { sleepAt = 0; pause(); };
    /** While music plays the place is kept every twenty seconds; it would otherwise be lost when Android ends the app without a word or the battery is empty. */
    private final Runnable keeper = new Runnable() { @Override public void run() { if (playing) { keep(MusicService.this); ui.postDelayed(this, 20_000); } } };
    private final BroadcastReceiver noisy = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { pause(); } };      // headphones pulled out: the music does not blare from the speaker
    private final AudioManager.OnAudioFocusChangeListener focus = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS) { quiet(); pause(); }      // another app plays now. Going on later asks for the sound again, so the two never play at once.
        else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) { boolean was = wanted; pause(); resumeOnGain = was; }      // also when the song was only just being opened
        else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) volume(0.25f);
        else if (change == AudioManager.AUDIOFOCUS_GAIN) { volume(1f); if (resumeOnGain) { resumeOnGain = false; begin(); } }
    };

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public void onCreate() {
        super.onCreate(); live = this; restore(this); audio = (AudioManager) getSystemService(AUDIO_SERVICE);
        if (Build.VERSION.SDK_INT >= 26) { NotificationChannel ch = new NotificationChannel(CHANNEL, Lang.t("Gen: music", "Gen: Musik"), NotificationManager.IMPORTANCE_LOW); ch.setShowBadge(false); getSystemService(NotificationManager.class).createNotificationChannel(ch); }
        session = new MediaSession(this, "GenMusic");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { if (!playing) toggle(); }
            @Override public void onPause() { pause(); }
            @Override public void onSkipToNext() { skip(1); }
            @Override public void onSkipToPrevious() { skip(-1); }
            @Override public void onSeekTo(long at) { seek((int) Math.min(Integer.MAX_VALUE, at)); }
            @Override public void onStop() { quit(); }
        });
        session.setActive(true);
        try { if (Build.VERSION.SDK_INT >= 33) registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY), Context.RECEIVER_NOT_EXPORTED); else registerReceiver(noisy, new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)); noisyOn = true; } catch (RuntimeException ignored) {}
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String action = intent == null ? null : intent.getAction();
        foreground();                                           // Android wants the notice at once
        if (current() == null || action == null) { quit(); return START_NOT_STICKY; }
        if (PLAY.equals(action)) load(); else if (TOGGLE.equals(action)) toggle(); else if (NEXT.equals(action)) skip(1); else if (PREV.equals(action)) skip(-1); else if (STOP.equals(action)) quit();
        return START_NOT_STICKY;
    }

    private void foreground() {
        try { if (Build.VERSION.SDK_INT >= 29) startForeground(NOTICE, notice(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK); else startForeground(NOTICE, notice()); }
        catch (RuntimeException e) { DiagLog.add("music", "notice not shown: " + e.getClass().getSimpleName()); }
    }

    private void volume(float v) { try { if (player != null) player.setVolume(v, v); } catch (RuntimeException ignored) {} }

    /** Opens the current song and plays it when it is ready. */
    private void load() {
        final Track t = current(); if (t == null) { quit(); return; } final int from = t == startWith ? restAt : 0;
        release(); prepared = false; wanted = true; playing = false; over = false; restAt = from; startWith = null;
        try {
            final MediaPlayer p = new MediaPlayer(); player = p;
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            p.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
            p.setOnPreparedListener(mp -> { if (mp != player) return; if (from > 0 && from < mp.getDuration()) mp.seekTo(from); prepared = true; errors = 0; trouble = ""; skipped(); if (wanted) begin(); else publish(); });
            p.setOnCompletionListener(mp -> { if (mp != player) return; int next = MusicRules.after(pos, order.length, repeat); if (next < 0) { playing = false; wanted = false; quiet(); try { mp.seekTo(0); } catch (RuntimeException ignored) {} finished(this); publish(); } else { move(next); load(); } });
            p.setOnErrorListener((mp, what, extra) -> { if (mp != player) return true; DiagLog.add("music", "a song could not be played (" + what + ")"); failed(); return true; });
            p.setDataSource(getApplicationContext(), t.uri()); p.prepareAsync();
        } catch (java.io.IOException | RuntimeException e) { DiagLog.add("music", "a song could not be opened: " + e.getClass().getSimpleName()); failed(); return; }
        publish();
    }
    /** A song that cannot be played is skipped; after a few in a row the player stops instead of running through the whole list. The owner hears of both. */
    private void failed() {
        release(); prepared = false; playing = false; errors++; Track t = current(); if (t != null) lost.add(t.title);
        int next = MusicRules.pass(pos, order.length, repeat);
        if (errors < 5 && errors < order.length && next >= 0) { move(next); ui.post(this::load); return; }
        wanted = false; errors = 0; quiet(); trouble = MusicRules.silent(lost); lost.clear(); say(trouble); publish();
    }
    /** After skipped songs the next one plays: one message for all of them. */
    private void skipped() { if (!lost.isEmpty()) say(MusicRules.skipped(lost)); lost.clear(); }
    private void say(String text) { try { android.widget.Toast.makeText(getApplicationContext(), text, android.widget.Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {} }
    /** Gives the sound back to the phone; the next start asks for it again. */
    private void quiet() { resumeOnGain = false; try { if (focused) audio.abandonAudioFocus(focus); } catch (RuntimeException ignored) {} focused = false; }
    private void begin() {
        if (player == null || !prepared) { load(); return; }
        try {
            if (!focused) focused = audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            if (!focused) { wanted = false; playing = false; say(Lang.t("Another app needs the sound right now, for example for a call.", "Den Ton braucht gerade eine andere App, zum Beispiel für einen Anruf.")); publish(); return; }
            volume(1f); player.start(); playing = true; wanted = true; over = false; ui.removeCallbacks(keeper); ui.postDelayed(keeper, 20_000);
        } catch (RuntimeException e) { playing = false; }
        publish();
    }
    private void pause() { wanted = false; resumeOnGain = false; try { if (player != null && prepared && player.isPlaying()) player.pause(); } catch (RuntimeException ignored) {} playing = false; publish(); }
    private void toggle() { if (playing) pause(); else begin(); }
    private void skip(int by) {
        if (order.length == 0) return;
        if (by < 0 && MusicRules.restarts(position())) { seek(0); return; }
        move(MusicRules.step(pos, by, order.length)); load();
    }
    private void release() { MediaPlayer p = player; player = null; if (p != null) try { p.reset(); p.release(); } catch (RuntimeException ignored) {} }

    /** Tells the phone (lock screen, headset keys, notice) and the open screen what is playing now. */
    private void publish() {
        final Track t = current();
        try {
            if (t != null) {
                MediaMetadata.Builder m = new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, t.title).putString(MediaMetadata.METADATA_KEY_ARTIST, t.artist).putString(MediaMetadata.METADATA_KEY_ALBUM, t.album).putLong(MediaMetadata.METADATA_KEY_DURATION, duration());
                Bitmap cover = ART.get(t.id); if (cover != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover);
                session.setMetadata(m.build());
                if (cover == null && artFor != t.id) {      // the cover is read once in the background and then shown
                    artFor = t.id; final Context app = getApplicationContext();
                    new Thread(() -> { final Bitmap b = art(app, t, 512); if (b != null) ui.post(() -> { ART.put(t.id, b); if (live == MusicService.this && current() == t) publish(); }); }, "gen-music-art").start();
                }
            }
            session.setPlaybackState(new PlaybackState.Builder().setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS | PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_STOP)
                .setState(playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, position(), playing ? 1f : 0f).build());
            if (live == this) getSystemService(NotificationManager.class).notify(NOTICE, notice());
        } catch (RuntimeException e) { DiagLog.add("music", "state not published: " + e.getClass().getSimpleName()); }
        tell();
    }

    private PendingIntent key(String action, int code) { return PendingIntent.getService(this, code, new Intent(this, MusicService.class).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE); }
    private Notification.Action button(int icon, String word, String action, int code) { return new Notification.Action.Builder(Icon.createWithResource(this, icon), word, key(action, code)).build(); }

    private Notification notice() {
        Track t = current(); Notification.Builder b = new Notification.Builder(this);OneNotice.join(this,b); if (Build.VERSION.SDK_INT >= 26) b.setChannelId(CHANNEL);      // the music notice belongs to Gen's one bundle
        b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle(t == null ? Lang.t("Music", "Musik") : t.title).setContentText(t == null ? "" : t.artist).setOnlyAlertOnce(true).setShowWhen(false).setOngoing(playing).setVisibility(Notification.VISIBILITY_PUBLIC);
        Bitmap cover = t == null ? null : ART.get(t.id); if (cover != null) b.setLargeIcon(cover); if (!trouble.isEmpty()) b.setContentText(trouble);
        b.setContentIntent(Places.open(this, Places.MUSIC));
        b.addAction(button(R.drawable.ic_skip_back_on, Lang.t("Previous", "Zurück"), PREV, 1))
         .addAction(button(playing ? R.drawable.ic_pause_on : R.drawable.ic_play_on, playing ? Lang.t("Pause", "Pause") : Lang.t("Play", "Abspielen"), TOGGLE, 2))
         .addAction(button(R.drawable.ic_skip_forward_on, Lang.t("Next", "Weiter"), NEXT, 3))
         .addAction(button(R.drawable.ic_x, Lang.t("Close", "Schließen"), STOP, 4));
        Notification.MediaStyle style = new Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2); if (session != null) style.setMediaSession(session.getSessionToken()); b.setStyle(style);
        return b.build();
    }

    /** Ends the music and removes the notice. */
    private void quit() {
        keep(this); wanted = false; playing = false; prepared = false; sleepAt = 0; ui.removeCallbacksAndMessages(null); release(); quiet();
        try { stopForeground(true); } catch (RuntimeException ignored) {}
        if (live == this) live = null;
        stopSelf(); tell();
    }

    @Override public void onDestroy() {
        if (live == this) keep(this); ui.removeCallbacksAndMessages(null); release(); playing = false; prepared = false; sleepAt = 0; quiet();
        try { if (noisyOn) unregisterReceiver(noisy); } catch (RuntimeException ignored) {}
        try { session.setActive(false); session.release(); } catch (RuntimeException ignored) {}
        if (live == this) live = null; tell(); super.onDestroy();
    }
}
