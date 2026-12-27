package org.genesis.preview;

import java.nio.charset.StandardCharsets;

/** Java side of her eyes for paper (Update 78): pages that are only pictures become text. The code lives in the genesis_native library next to the chat engine. */
final class NativeReader {
    private NativeReader() {}

    /** 0..1000 of the page that is being read. */
    interface Progress { void onProgress(int part); }

    private static final boolean HERE = here();
    /** An engine that was built without this part must not end the app. */
    private static boolean here() { if (!NativeChat.AVAILABLE) return false; try { resetCancel(); return true; } catch (UnsatisfiedLinkError e) { return false; } }
    static boolean available() { return HERE; }

    static native void resetCancel();
    /** Stops a reading that is running; it ends with an IllegalStateException within a moment. */
    static native void cancel();
    /** Frees the reading model. */
    static native void release();
    private static native void load(byte[] text, byte[] projector, int threads, int picture, int words);
    private static native byte[] page(byte[] rgb, int width, int height, byte[] before, byte[] after, int seconds, Progress progress);

    /**
     * Loads both halves of the reading model; they stay until release(). Throws IllegalStateException with a readable reason.
     * @param picture how many steps a page may be cut into: more steps see smaller letters and take longer
     * @param words   how many word pieces a page may have at most
     */
    static void load(String text, String projector, int threads, int picture, int words) {
        check(); load(text.getBytes(StandardCharsets.UTF_8), projector.getBytes(StandardCharsets.UTF_8), threads, picture, words);
    }
    /** Reads one page (red, green and blue of every point). before and after are what the model needs around the picture. */
    static PaperPicture.Words page(byte[] rgb, int width, int height, String before, String after, int seconds, Progress progress) {
        check(); byte[] out = page(rgb, width, height, before.getBytes(StandardCharsets.UTF_8), after.getBytes(StandardCharsets.UTF_8), seconds, progress);
        if (out == null) throw new IllegalStateException("The model could not process the picture.");
        return PaperPicture.Words.of(new String(out, StandardCharsets.UTF_8));
    }
    private static void check() { if (!available()) throw new IllegalStateException("Native engine unavailable."); }
}
