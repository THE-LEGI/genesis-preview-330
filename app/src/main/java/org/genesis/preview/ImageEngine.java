package org.genesis.preview;

import java.io.File;
import java.io.IOException;

/**
 * Java side of the on-device picture engine (Update 31, native library genesis_image).
 * All calls block; run them on a worker thread. One job runs at a time.
 */
final class ImageEngine {
    private ImageEngine() {}

    interface Listener {
        /** stage is "loading", "sampling", "decoding", "upscaling" or similar; total 0 means unknown. */
        void step(String stage, long done, long total, float stepSeconds);
        /** Low-resolution preview of the picture while it forms (RGB, 3 bytes per pixel). */
        void preview(byte[] rgb, int width, int height);
    }

    static final class Request {
        String model, vae, preview, weightType = "";
        String[] loras = new String[0]; float[] loraStrengths = new float[0];
        String prompt = "", negative = "";
        int width = 512, height = 512, steps = 20, threads = 4;
        float cfg = 5f, strength = 0.6f;
        long seed = -1;
        String sampler = "", scheduler = "";
        byte[] sourceRgb; int sourceWidth, sourceHeight;
        /** Tiled VAE decoding (less memory for large pictures). */
        boolean vaeTiling;
        /** Two-stage high resolution: target size (0 = off), upscaler model ("" = Lanczos), refinement steps and strength. */
        int hiresWidth, hiresHeight, hiresSteps = 4; float hiresStrength = 0.35f; String hiresModel = "";
    }

    static final class Picture {
        final byte[] rgb; final int width, height;
        Picture(byte[] rgb, int width, int height) { this.rgb = rgb; this.height = height; this.width = width; }
    }

    private static volatile boolean loaded;
    private static volatile String loadProblem;

    /** Loads the native library once; returns null on success or a short reason. */
    static synchronized String load(File modelRoot) {
        if (!loaded && loadProblem == null) {
            try { System.loadLibrary("genesis_image"); loaded = true; }
            catch (UnsatisfiedLinkError e) { loadProblem = "Picture engine is not available on this device."; }
        }
        if (loaded && modelRoot != null) nativeSetRoot(canonical(modelRoot));
        return loaded ? null : loadProblem;
    }

    static boolean available() { return loaded; }

    static String canonical(File f) {
        try { return f.getCanonicalPath(); } catch (IOException e) { return f.getAbsolutePath(); }
    }

    /** Threads for the picture engine: the big cores of the phone, never more than 8. */
    static int threads() {
        int cpus = Runtime.getRuntime().availableProcessors();
        return Math.max(1, Math.min(8, cpus >= 8 ? cpus / 2 : cpus));
    }

    /**
     * Same spelling of a path as the model folder given to the engine. Android reaches the app folder
     * under two names (/data/user/0/… and /data/data/…); without this the engine refused every model
     * on a real phone as "outside the GENESIS model folder" (fixed in Update 34).
     */
    static String real(String path) { return path == null || path.isEmpty() ? "" : canonical(new File(path)); }
    private static String[] real(String[] paths) {
        if (paths == null) return null;
        String[] out = new String[paths.length];
        for (int i = 0; i < paths.length; i++) out[i] = real(paths[i]);
        return out;
    }

    static Picture generate(Request r, Listener listener) throws IOException {
        if (!loaded) throw new IOException(loadProblem == null ? "Picture engine not loaded." : loadProblem);
        int[] size = new int[2];
        try {
            byte[] rgb = nativeGenerate(real(r.model), real(r.vae), real(r.preview), nullToEmpty(r.weightType), real(r.loras), r.loraStrengths,
                r.prompt, r.negative, r.width, r.height, r.steps, r.cfg, r.seed, nullToEmpty(r.sampler), nullToEmpty(r.scheduler),
                r.sourceRgb, r.sourceWidth, r.sourceHeight, r.strength, r.threads,
                r.vaeTiling, real(r.hiresModel), r.hiresWidth, r.hiresHeight, r.hiresSteps, r.hiresStrength, listener, size);
            if (rgb == null || size[0] <= 0 || size[1] <= 0 || rgb.length != size[0] * size[1] * 3) throw new IOException("The picture engine returned an invalid picture.");
            return new Picture(rgb, size[0], size[1]);
        } catch (IllegalStateException e) {
            throw new IOException(e.getMessage() == null ? "Picture generation failed." : e.getMessage());
        }
    }

    static Picture upscale(String model, Picture in, int threads, Listener listener) throws IOException {
        if (!loaded) throw new IOException("Picture engine not loaded.");
        int[] size = new int[2];
        try {
            byte[] rgb = nativeUpscale(real(model), in.rgb, in.width, in.height, threads, listener, size);
            if (rgb == null || rgb.length != size[0] * size[1] * 3) throw new IOException("The upscaler returned an invalid picture.");
            return new Picture(rgb, size[0], size[1]);
        } catch (IllegalStateException e) {
            throw new IOException(e.getMessage() == null ? "Upscaling failed." : e.getMessage());
        }
    }

    /** Writes an 8-bit GGUF copy of an SDXL checkpoint (with its VAE). Cannot be cancelled; takes a few minutes. */
    static void convert(String model, String vae, String out, int threads) throws IOException {
        if (!loaded) throw new IOException("Picture engine not loaded.");
        try {
            if (!nativeConvert(real(model), real(vae), real(out), threads)) throw new IOException("Model conversion failed.");
        } catch (IllegalStateException e) {
            throw new IOException(e.getMessage() == null ? "Model conversion failed." : e.getMessage());
        }
    }

    static void cancel() { if (loaded) nativeCancel(); }
    static void release() { if (loaded) nativeRelease(); }

    static boolean cancelled(IOException e) { return e != null && "cancelled".equals(e.getMessage()); }

    /** Packs RGB bytes into ARGB ints for android.graphics.Bitmap. */
    static int[] argb(byte[] rgb, int width, int height) {
        int n = width * height; int[] out = new int[n];
        for (int i = 0, j = 0; i < n; i++, j += 3)
            out[i] = 0xFF000000 | ((rgb[j] & 0xFF) << 16) | ((rgb[j + 1] & 0xFF) << 8) | (rgb[j + 2] & 0xFF);
        return out;
    }

    /** Unpacks ARGB ints (from a Bitmap) into RGB bytes for the engine. */
    static byte[] rgb(int[] argb) {
        byte[] out = new byte[argb.length * 3];
        for (int i = 0, j = 0; i < argb.length; i++, j += 3) {
            int p = argb[i]; out[j] = (byte) (p >> 16); out[j + 1] = (byte) (p >> 8); out[j + 2] = (byte) p;
        }
        return out;
    }

    private static String nullToEmpty(String s) { return s == null ? "" : s; }

    static native void nativeSetRoot(String root);
    static native byte[] nativeGenerate(String model, String vae, String preview, String weightType, String[] loras, float[] loraStrengths,
                                        String prompt, String negative, int width, int height, int steps, float cfg, long seed,
                                        String sampler, String scheduler, byte[] sourceRgb, int sourceWidth, int sourceHeight,
                                        float strength, int threads, boolean vaeTiling, String hiresModel, int hiresWidth, int hiresHeight,
                                        int hiresSteps, float hiresStrength, Listener listener, int[] size);
    static native byte[] nativeUpscale(String model, byte[] rgb, int width, int height, int threads, Listener listener, int[] size);
    static native boolean nativeConvert(String model, String vae, String out, int threads);
    static native void nativeCancel();
    static native void nativeRelease();
}
