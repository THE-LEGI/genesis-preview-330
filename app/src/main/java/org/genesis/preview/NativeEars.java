package org.genesis.preview;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Java side of her ears (Update 78). The code lives in the genesis_native library next to the chat engine. */
final class NativeEars {
    private NativeEars() {}

    /** 0..1000 of the piece that is being heard. */
    interface Progress { void onProgress(int part); }

    static boolean available() { return NativeChat.AVAILABLE; }

    static native void resetCancel();
    /** Stops a hearing that is running; it ends with an IllegalStateException within a moment. */
    static native void cancel();
    /** Frees the hearing model; the small pause finder stays. */
    static native void release();
    private static native void load(byte[] text, byte[] sound, int threads);
    private static native void pauses(byte[] file);
    private static native float[] speech(short[] sound, int count, boolean fresh);
    private static native byte[] hear(short[] sound, int count, byte[] task, Progress progress);

    /** Loads both halves of the hearing model. Throws IllegalStateException with a readable reason. */
    static void load(String text, String sound, int threads) { check(); load(text.getBytes(StandardCharsets.UTF_8), sound.getBytes(StandardCharsets.UTF_8), threads); }
    /** Loads the pause finder. It is small and ready at once. */
    static void pauses(String file) { check(); pauses(file.getBytes(StandardCharsets.UTF_8)); }
    /** How likely somebody speaks, one number for every 512 samples. fresh = this is the beginning of another recording. */
    static float[] likely(short[] sound, int count, boolean fresh) { return speech(sound, count, fresh); }

    /**
     * What is said in this piece of sound: at most 30 seconds, 16,000 samples a second.
     * @param begins milliseconds that are added to every time, so the words have their place in the whole recording
     */
    static List<Transcript.Word> words(short[] sound, String task, int begins, Progress progress) {
        check(); byte[] out = hear(sound, sound.length, task.getBytes(StandardCharsets.UTF_8), progress); List<Transcript.Word> words = new ArrayList<>();
        if (out == null) return words;
        for (String row : new String(out, StandardCharsets.UTF_8).split("\n")) {
            String[] f = row.split("\t", 4); if (f.length < 4 || f[3].trim().isEmpty()) continue;
            words.add(new Transcript.Word(begins + Integer.parseInt(f[0]), begins + Integer.parseInt(f[1]), Integer.parseInt(f[2]), f[3]));
        }
        return words;
    }
    private static void check() { if (!available()) throw new IllegalStateException("Native engine unavailable."); }
}
