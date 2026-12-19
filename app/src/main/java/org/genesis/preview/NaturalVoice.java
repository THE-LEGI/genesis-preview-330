package org.genesis.preview;

import android.app.ActivityManager;
import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;
import com.k2fsa.sherpa.onnx.GeneratedAudio;
import com.k2fsa.sherpa.onnx.GenerationConfig;
import com.k2fsa.sherpa.onnx.OfflineTts;
import com.k2fsa.sherpa.onnx.OfflineTtsConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig;
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig;
import java.io.File;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Update 47: the natural voice. A computer-made female voice (Kokoro-82M) that runs on the phone
 * through the sherpa-onnx engine; nothing is sent anywhere while she speaks.
 *
 * One thread makes the sound sentence by sentence, a second one plays it, so the next sentence is
 * being prepared while the current one is heard. The model (about 600 MB of memory) is loaded for
 * speaking and given back two minutes after the last sentence, or at once when Android runs low.
 */
final class NaturalVoice {
    interface Events {
        void part(int index, int count);
        void done();
        void failed(String message);
    }

    private static final Object ENGINE = new Object();
    private static OfflineTts tts;
    private static Phonemizer phonemizer;
    private static volatile long lastUse;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final long IDLE_MS = 120000;
    private static final int MAX_SIGNS = 400;
    /** How fast the phone made the last answer: seconds of speech and seconds of work (0 = not measured yet). */
    static volatile float lastAudioSeconds, lastWorkSeconds;

    private volatile boolean stopped;
    private volatile AudioTrack track;
    private Thread maker, player;

    private static final class Piece {
        final int index, count; final float[] samples; final int rate, pauseMs;
        Piece(int index, int count, float[] samples, int rate, int pauseMs) { this.index = index; this.count = count; this.samples = samples; this.rate = rate; this.pauseMs = pauseMs; }
    }
    private static final Piece END = new Piece(-1, 0, null, 0, 0);

    /** Whether the next sentence is spoken in the same breath: not after a long pause (new line, new paragraph), and not too long. */
    static boolean joins(int have, int add, int pauseBefore, boolean first) {
        return pauseBefore < 700 && have + 1 + add <= (first ? 110 : 240);
    }

    boolean running() { return !stopped && maker != null; }

    /** Loads the model when needed. Called with the ENGINE lock held. */
    private static void ensure(Context app) throws Exception {
        if (phonemizer == null) try (InputStream in = app.getAssets().open("voice/lexicon.tsv")) { phonemizer = Phonemizer.load(in); }
        if (tts != null) return;
        if (!VoicePack.installed(app)) throw new IllegalStateException(Lang.t("The natural voice is not downloaded yet. Open Voice → Natural voice.", "Die natürliche Stimme ist noch nicht geladen. Öffne Stimme → Natürliche Stimme."));
        ActivityManager am = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
        if (am != null) am.getMemoryInfo(info);
        if (am == null || info.lowMemory || info.availMem < VoicePack.RAM_NEEDED)
            throw new IllegalStateException(Lang.t("Not enough free memory for the natural voice right now. Close other apps and try again.", "Gerade ist nicht genug Speicher für die natürliche Stimme frei. Schließe andere Apps und versuche es noch einmal."));
        File dir = VoicePack.dir(app);
        OfflineTtsKokoroModelConfig kokoro = new OfflineTtsKokoroModelConfig();
        kokoro.setModel(new File(dir, VoicePack.FILES[0]).getAbsolutePath());
        kokoro.setVoices(VoicePack.voices(app).getAbsolutePath());
        kokoro.setTokens(new File(dir, "tokens.txt").getAbsolutePath());
        OfflineTtsModelConfig model = new OfflineTtsModelConfig();
        model.setKokoro(kokoro);
        model.setNumThreads(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors() / 2)));
        model.setProvider("cpu");
        OfflineTtsConfig config = new OfflineTtsConfig();
        config.setModel(model);
        config.setMaxNumSentences(1);
        tts = new OfflineTts(null, config);
        DiagLog.add("voice", "Natural voice loaded");
    }

    /** Gives the model's memory back. Safe to call at any time; a running sentence finishes first. */
    static void release() {
        new Thread(() -> {
            synchronized (ENGINE) {
                if (tts == null) return;
                try { tts.release(); } catch (Throwable ignored) { }
                tts = null;
                DiagLog.add("voice", "Natural voice released");
            }
        }, "genesis-voice-release").start();
    }

    static boolean loaded() { return tts != null; }

    private static void idleLater() {
        lastUse = System.currentTimeMillis();
        MAIN.postDelayed(() -> { if (System.currentTimeMillis() - lastUse >= IDLE_MS - 500) release(); }, IDLE_MS);
    }

    private static float[] make(String sounds, int sid, float speed) {
        int[] codes = sounds.codePoints().toArray();
        GenerationConfig g = new GenerationConfig();
        g.setSid(sid);
        g.setSpeed(speed);
        g.setPhonemeCodepoints(new int[][]{codes});
        GeneratedAudio audio = tts.generateWithConfig("", g);
        return audio == null ? null : audio.getSamples();
    }

    /** Softens the first and last 8 ms and brings every sentence to the same level without cutting peaks. */
    static void shape(float[] s, int rate) {
        float peak = 0;
        for (float v : s) { float a = v < 0 ? -v : v; if (a > peak) peak = a; }
        float gain = peak < 0.01f ? 1f : Math.min(2.5f, 0.85f / peak);
        int fade = Math.min(s.length / 2, rate * 8 / 1000);
        for (int i = 0; i < s.length; i++) {
            float v = s[i] * gain;
            if (i < fade) v *= i / (float) fade;
            if (i >= s.length - fade) v *= (s.length - 1 - i) / (float) fade;
            s[i] = v;
        }
    }

    void speak(Context context, List<SpeechText.Segment> plan, int sid, float speed, float volume, Events events) {
        final Context app = context.getApplicationContext();
        final BlockingQueue<Piece> queue = new LinkedBlockingQueue<>(3);
        maker = new Thread(() -> {
            float audioSeconds = 0, workSeconds = 0;
            try {
                // Sentences that belong together are spoken in one breath: the voice then shapes the melody across
                // them, like a person does. The first group stays short so she starts quickly.
                final List<String> groups = new java.util.ArrayList<>();
                final List<int[]> facts = new java.util.ArrayList<>();          // {pause after, tempo}
                synchronized (ENGINE) {
                    if (stopped) return;
                    ensure(app);
                    for (int i = 0; i < plan.size(); i++) {
                        SpeechText.Segment segment = plan.get(i);
                        String sounds = phonemizer.sounds(segment.text);
                        if (sounds.isEmpty()) continue;
                        int last = groups.size() - 1;
                        if (last >= 0 && joins(groups.get(last).length(), sounds.length(), facts.get(last)[0], last == 0)) {
                            groups.set(last, groups.get(last) + " " + sounds);
                            facts.get(last)[0] = segment.pauseMs;
                        } else { groups.add(sounds); facts.add(new int[]{segment.pauseMs, segment.ratePercent}); }
                    }
                }
                final int count = groups.size();
                for (int i = 0; i < count && !stopped; i++) {
                    float[] joined = null;
                    int rate = 24000;
                    synchronized (ENGINE) {
                        if (stopped) break;
                        ensure(app);
                        long start = System.nanoTime();
                        rate = tts.sampleRate();
                        for (String sounds : Phonemizer.pieces(groups.get(i), MAX_SIGNS)) {
                            if (stopped) break;
                            float[] made = make(sounds, sid, Math.max(0.6f, Math.min(1.5f, speed * facts.get(i)[1] / 100f)));
                            if (made == null || made.length == 0) continue;
                            if (joined == null) joined = made;
                            else { float[] both = new float[joined.length + made.length]; System.arraycopy(joined, 0, both, 0, joined.length); System.arraycopy(made, 0, both, joined.length, made.length); joined = both; }
                        }
                        workSeconds += (System.nanoTime() - start) / 1e9f;
                        lastUse = System.currentTimeMillis();
                    }
                    if (joined == null) joined = new float[0];
                    audioSeconds += joined.length / (float) rate;
                    shape(joined, rate);
                    queue.put(new Piece(i, count, joined, rate, facts.get(i)[0]));
                }
                if (audioSeconds > 0) { lastAudioSeconds = audioSeconds; lastWorkSeconds = workSeconds; }
                queue.put(END);
            } catch (InterruptedException ignored) {
            } catch (Throwable t) {
                if (!stopped) {
                    stopped = true;
                    String m = t instanceof IllegalStateException && t.getMessage() != null ? t.getMessage()
                        : t instanceof UnsatisfiedLinkError || t instanceof NoClassDefFoundError ? Lang.t("The natural voice engine is missing in this build.", "Der Motor der natürlichen Stimme fehlt in dieser Version.")
                        : t instanceof OutOfMemoryError ? Lang.t("Not enough memory for the natural voice.", "Nicht genug Speicher für die natürliche Stimme.")
                        : Lang.t("The natural voice could not speak this: ", "Die natürliche Stimme konnte das nicht sprechen: ") + t.getClass().getSimpleName();
                    DiagLog.add("voice", "Natural voice failed: " + t);
                    Thread p = player; if (p != null) p.interrupt();
                    events.failed(m);
                }
            }
        }, "genesis-voice-make");
        player = new Thread(() -> {
            AudioTrack out = null;
            long frames = 0;
            int rate = 24000;
            try {
                while (!stopped) {
                    Piece piece = queue.take();
                    if (piece == END) break;
                    if (out == null) {
                        rate = piece.rate;
                        int min = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT);
                        out = new AudioTrack.Builder()
                            .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                            .setAudioFormat(new AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                            .setBufferSizeInBytes(Math.max(min, rate * 4 / 2)).setTransferMode(AudioTrack.MODE_STREAM).build();
                        out.setVolume(Math.max(0f, Math.min(1f, volume)));
                        track = out;
                        out.play();
                    }
                    if (stopped) break;
                    events.part(piece.index, piece.count);
                    frames += write(out, piece.samples);
                    int silence = (int) ((long) rate * Math.max(0, Math.min(4000, piece.pauseMs)) / 1000);
                    if (silence > 0) frames += write(out, new float[silence]);
                }
                if (!stopped && out != null) {
                    out.stop();   // lets what is already buffered play to the end
                    long deadline = System.currentTimeMillis() + 5000;
                    while (!stopped && (out.getPlaybackHeadPosition() & 0xffffffffL) < frames && System.currentTimeMillis() < deadline) Thread.sleep(40);
                }
                if (!stopped) { stopped = true; idleLater(); events.done(); }
            } catch (InterruptedException ignored) {
            } catch (Throwable t) {
                if (!stopped) { stopped = true; DiagLog.add("voice", "Natural voice playback failed: " + t); events.failed(Lang.t("The sound could not be played.", "Der Ton konnte nicht abgespielt werden.")); }
            } finally {
                track = null;
                if (out != null) { try { out.pause(); out.flush(); } catch (Throwable ignored) { } try { out.release(); } catch (Throwable ignored) { } }
                Thread m = maker; if (m != null) m.interrupt();
            }
        }, "genesis-voice-play");
        maker.start();
        player.start();
    }

    private int write(AudioTrack out, float[] samples) {
        int at = 0;
        while (at < samples.length && !stopped) {
            int n = out.write(samples, at, Math.min(4800, samples.length - at), AudioTrack.WRITE_BLOCKING);
            if (n <= 0) break;
            at += n;
        }
        return at;
    }

    void stop() {
        if (stopped) return;
        stopped = true;
        AudioTrack t = track;
        if (t != null) try { t.pause(); t.flush(); } catch (Throwable ignored) { }
        Thread m = maker, p = player;
        if (m != null) m.interrupt();
        if (p != null) p.interrupt();
        idleLater();
    }
}
