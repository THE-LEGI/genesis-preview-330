package org.genesis.preview;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;

/** Update 58: four short sounds she makes herself (no sound files): a move, a capture, check, and the end of a game. */
final class ChessSound {
    static final int MOVE = 0, CAPTURE = 1, CHECK = 2, END = 3;
    private static final int RATE = 22050;
    private final AudioTrack[] tracks = new AudioTrack[4];
    boolean on = true;
    /** Update 63: how loud the chess sounds are, 0 to 1. */
    private float volume = 1f;
    void volume(float v) { volume = Math.max(0f, Math.min(1f, v)); for (AudioTrack t : tracks) if (t != null) try { t.setVolume(volume); } catch (RuntimeException ignored) {} }
    float volume() { return volume; }

    ChessSound() {
        // Update 60: higher and a little longer than before, so small phone speakers can play them.
        try { tracks[MOVE] = track(knock(0.10, 520, 0.8)); tracks[CAPTURE] = track(join(knock(0.06, 660, 0.9), knock(0.12, 390, 0.95))); tracks[CHECK] = track(join(tone(0.09, 880, 0.35), tone(0.13, 1175, 0.35))); tracks[END] = track(join(tone(0.14, 523, 0.35), join(tone(0.14, 659, 0.35), tone(0.3, 784, 0.4)))); }
        catch (RuntimeException e) { DiagLog.add("chess", "sound not available: " + e.getClass().getSimpleName()); }
    }

    /** A short wooden knock: a low tone and a little noise, both fading fast. */
    private static short[] knock(double seconds, double hz, double loud) {
        int n = (int) (seconds * RATE); short[] out = new short[n]; long seed = 12345; double low = 0;
        for (int i = 0; i < n; i++) { double t = i / (double) RATE, fade = Math.exp(-t * 38); seed = seed * 6364136223846793005L + 1442695040888963407L; double noise = ((seed >>> 40) / (double) (1 << 24)) * 2 - 1; low += (noise - low) * 0.25;
            out[i] = (short) (32767 * loud * fade * (0.7 * Math.sin(2 * Math.PI * hz * t) + 0.3 * low)); }
        return out;
    }

    private static short[] tone(double seconds, double hz, double loud) {
        int n = (int) (seconds * RATE); short[] out = new short[n];
        for (int i = 0; i < n; i++) { double t = i / (double) RATE, in = Math.min(1, t / 0.008), fade = Math.min(1, (seconds - t) / 0.04); out[i] = (short) (32767 * loud * in * fade * Math.sin(2 * Math.PI * hz * t)); }
        return out;
    }

    private static short[] join(short[] a, short[] b) { short[] out = new short[a.length + b.length]; System.arraycopy(a, 0, out, 0, a.length); System.arraycopy(b, 0, out, a.length, b.length); return out; }

    @SuppressWarnings("deprecation")
    private static AudioTrack track(short[] data) {
        AudioTrack t = new AudioTrack(AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT, data.length * 2, AudioTrack.MODE_STATIC);
        t.write(data, 0, data.length); return t;
    }

    void play(int which) {
        AudioTrack t = tracks[which]; if (!on || volume <= 0f || t == null || t.getState() != AudioTrack.STATE_INITIALIZED) return;
        try { if (t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) t.stop(); t.reloadStaticData(); t.play(); } catch (RuntimeException ignored) {}
    }

    void release() { for (int i = 0; i < tracks.length; i++) { if (tracks[i] != null) try { tracks[i].release(); } catch (RuntimeException ignored) {} tracks[i] = null; } }
}
