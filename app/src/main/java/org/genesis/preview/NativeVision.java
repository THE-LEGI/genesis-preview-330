package org.genesis.preview;

import java.nio.charset.StandardCharsets;

/** Java side of picture understanding (Update 35). The code lives in the genesis_native library next to the chat engine. */
final class NativeVision {
    private NativeVision() {}

    /** stage 1: model loaded, 2: picture understood, 3: writing (value = tokens so far). */
    interface Progress { void onProgress(int stage, int value); }

    static boolean available() { return NativeChat.AVAILABLE; }

    static native void resetCancel();
    static native void cancel();
    private static native byte[] describe(byte[] model, byte[] projector, byte[] rgb, int width, int height, byte[] question,
                                          int threads, int maxTokens, int seconds, int imageTokens, Progress progress);

    /** Looks at one picture (RGB bytes, three per pixel) and answers the question. Throws IllegalStateException with a readable reason. */
    static String describe(String model, String projector, byte[] rgb, int width, int height, String question,
                           int threads, int maxTokens, int seconds, int imageTokens, Progress progress) {
        if (!available()) throw new IllegalStateException("Native engine unavailable.");
        byte[] out = describe(model.getBytes(StandardCharsets.UTF_8), projector.getBytes(StandardCharsets.UTF_8), rgb, width, height,
            question.getBytes(StandardCharsets.UTF_8), threads, maxTokens, seconds, imageTokens, progress);
        if (out == null) throw new IllegalStateException("The model gave no description of the picture.");
        return NativeChat.partialText(out).trim();
    }
}
