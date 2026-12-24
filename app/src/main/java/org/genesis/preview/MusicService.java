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
    private static final android.util.LruCache<Long, Bitmap> ART = new android.util.LruCache<>(60);

    static Track current() { return pos >= 0 && pos < order.length && order[pos] < queue.size() ? queue.get(order[pos]) : null; }
    static int position() { MusicService s = live; try { return s != null && prepared && s.player != null ? s.player.getCurrentPosition() : 0; } catch (RuntimeException e) { return 0; } }
    static int duration() { MusicService s = live; try { if (s != null && prepared && s.player != null) return s.player.getDuration(); } catch (RuntimeException ignored) {} Track t = current(); return t == null ? 0 : (int) Math.min(Integer.MAX_VALUE, t.duration); }
    static void seek(int millis) { MusicService s = live; try { if (s != null && prepared && s.player != null) { s.player.seekTo(Math.max(0, millis)); s.publish(); } } catch (RuntimeException ignored) {} }

    /** Starts this list at the chosen song. */
    static void start(Context c, List<Track> list, int index) {
        if (list == null || list.isEmpty()) return;
        List<Track> copy = new ArrayList<>(list); queue.clear(); queue.addAll(copy);
        int first = Math.max(0, Math.min(queue.size() - 1, index));
        order = MusicRules.order(queue.size(), shuffle, first, System.nanoTime()); pos = shuffle ? 0 : first; nextCount = 0;
        send(c, PLAY);
    }
    /** Plays the song at this place of the running order. */
    static void jump(Context c, int place) { if (place < 0 || place >= order.length) return; move(place); send(c, PLAY); }
    /** The player goes to this place; the count of songs that were put next follows. */
    private static void move(int place) { nextCount = MusicRules.waiting(pos, nextCount, place); pos = place; }
    static boolean running() { return live != null && current() != null; }
    /** Update 69: these songs play right after the running one. Each further one is put behind those already waiting, so a list grows in the order it was built. */
    static void playNext(Context c, List<Track> tracks) {
        if (tracks == null || tracks.isEmpty()) return;
        if (!running()) { List<Track> copy = new ArrayList<>(tracks); queue.clear(); queue.addAll(copy); order = MusicRules.order(queue.size(), false, 0, 0L); pos = 0; nextCount = 0; send(c, PLAY); return; }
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
    static void tell() { for (Runnable r : watchers) try { r.run(); } catch (RuntimeException ignored) {} }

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
    private final Runnable sleeper = () -> { sleepAt = 0; pause(); };
    private final BroadcastReceiver noisy = new BroadcastReceiver() { @Override public void onReceive(Context c, Intent i) { pause(); } };      // headphones pulled out: the music does not blare from the speaker
    private final AudioManager.OnAudioFocusChangeListener focus = change -> {
        if (change == AudioManager.AUDIOFOCUS_LOSS) { resumeOnGain = false; pause(); }
        else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) { boolean was = playing; pause(); resumeOnGain = was; }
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
        final Track t = current(); if (t == null) { quit(); return; }
        release(); prepared = false; wanted = true; playing = false;
        try {
            final MediaPlayer p = new MediaPlayer(); player = p;
            p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            p.setWakeMode(getApplicationContext(), PowerManager.PARTIAL_WAKE_LOCK);
            p.setOnPreparedListener(mp -> { if (mp != player) return; prepared = true; errors = 0; if (wanted) begin(); else publish(); });
            p.setOnCompletionListener(mp -> { if (mp != player) return; int next = MusicRules.after(pos, order.length, repeat); if (next < 0) { playing = false; wanted = false; try { mp.seekTo(0); } catch (RuntimeException ignored) {} publish(); } else { move(next); load(); } });
            p.setOnErrorListener((mp, what, extra) -> { if (mp != player) return true; DiagLog.add("music", "a song could not be played (" + what + ")"); failed(); return true; });
            p.setDataSource(getApplicationContext(), t.uri()); p.prepareAsync();
        } catch (java.io.IOException | RuntimeException e) { DiagLog.add("music", "a song could not be opened: " + e.getClass().getSimpleName()); failed(); return; }
        publish();
    }
    /** A song that cannot be played is skipped; after a few in a row the player stops instead of running through the whole list. */
    private void failed() {
        release(); prepared = false; playing = false; errors++;
        if (errors < 5 && errors < order.length) { move(MusicRules.step(pos, 1, order.length)); ui.post(this::load); } else { wanted = false; errors = 0; publish(); }
    }
    private void begin() {
        if (player == null || !prepared) { load(); return; }
        try {
            if (!focused) focused = audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            volume(1f); player.start(); playing = true; wanted = true;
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
                Bitmap cover = ART.get(t.albumId); if (cover != null) m.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, cover);
                session.setMetadata(m.build());
                if (cover == null && artFor != t.id) {      // the cover is read once in the background and then shown
                    artFor = t.id; final Context app = getApplicationContext();
                    new Thread(() -> { final Bitmap b = art(app, t, 512); if (b != null) ui.post(() -> { ART.put(t.albumId, b); if (live == MusicService.this && current() == t) publish(); }); }, "gen-music-art").start();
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
        Bitmap cover = t == null ? null : ART.get(t.albumId); if (cover != null) b.setLargeIcon(cover);
        try { Intent open = getPackageManager().getLaunchIntentForPackage(getPackageName()); if (open != null) b.setContentIntent(PendingIntent.getActivity(this, 0, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)); } catch (RuntimeException ignored) {}
        b.addAction(button(android.R.drawable.ic_media_previous, Lang.t("Previous", "Zurück"), PREV, 1))
         .addAction(button(playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play, playing ? Lang.t("Pause", "Pause") : Lang.t("Play", "Abspielen"), TOGGLE, 2))
         .addAction(button(android.R.drawable.ic_media_next, Lang.t("Next", "Weiter"), NEXT, 3))
         .addAction(button(android.R.drawable.ic_menu_close_clear_cancel, Lang.t("Close", "Schließen"), STOP, 4));
        Notification.MediaStyle style = new Notification.MediaStyle().setShowActionsInCompactView(0, 1, 2); if (session != null) style.setMediaSession(session.getSessionToken()); b.setStyle(style);
        return b.build();
    }

    /** Ends the music and removes the notice. */
    private void quit() {
        wanted = false; playing = false; prepared = false; sleepAt = 0; ui.removeCallbacksAndMessages(null); release();
        try { if (focused) audio.abandonAudioFocus(focus); } catch (RuntimeException ignored) {} focused = false;
        try { stopForeground(true); } catch (RuntimeException ignored) {}
        if (live == this) live = null;
        stopSelf(); tell();
    }

    @Override public void onDestroy() {
        ui.removeCallbacksAndMessages(null); release(); playing = false; prepared = false; sleepAt = 0;
        try { if (focused) audio.abandonAudioFocus(focus); } catch (RuntimeException ignored) {}
        try { if (noisyOn) unregisterReceiver(noisy); } catch (RuntimeException ignored) {}
        try { session.setActive(false); session.release(); } catch (RuntimeException ignored) {}
        if (live == this) live = null; tell(); super.onDestroy();
    }
}
