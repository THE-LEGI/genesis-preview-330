package org.genesis.preview;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.util.function.BooleanSupplier;

/**
 * Update 47: the files of the natural voice (Kokoro-82M v1.0, Apache-2.0, packaged for sherpa-onnx).
 * A computer-made voice; it is not a recording or a copy of any real person.
 *
 * Downloaded once from Hugging Face over HTTPS when the owner asks for it, from one fixed version of
 * the files, and accepted only when size and SHA-256 match. The request carries nothing about the owner.
 */
final class VoicePack {
    private VoicePack() {}

    static final String SOURCE = "https://huggingface.co/csukuangfj/kokoro-multi-lang-v1_0/resolve/f7b96bb6bef5c5da4d3aa4f4e0498fbbf62dc78b/";
    static final String[] FILES = {"model.onnx", "voices.bin"};
    static final long[] SIZES = {325560556L, 28200960L};
    static final String[] SHA256 = {
        "b40f62b166ac8164b0627ef48a0b358eda0985e272fb03ef5252e7206305da11",
        "1c5a5b983d3d50d8586d437a51f3faa2da7919ce76a013c081e65671a3447c29"};
    static final long TOTAL = SIZES[0] + SIZES[1];
    static final int TOTAL_MB = (int) (TOTAL / 1048576L);
    /** Free memory the voice needs while it speaks (measured on a computer: about 620 MB at most). */
    static final long RAM_NEEDED = 900L * 1024 * 1024;

    /** The voices offered: {number inside voices.bin, name, short description (English), (German)}. All female, American English. */
    static final String[][] VOICES = {
        {"10", "Bella · relaxed", "her own voice: calm, ends sentences like a person", "ihre eigene Stimme: ruhig, beendet Sätze wie ein Mensch"},
        {"2", "Bella", "lively, bright", "lebhaft, hell"},
        {"3", "Heart", "warm, calm", "warm, ruhig"},
        {"6", "Nicole", "soft, close", "weich, nah"},
        {"9", "Sarah", "clear, friendly", "klar, freundlich"},
        {"1", "Aoede", "light, melodic", "leicht, melodisch"},
        {"5", "Kore", "firm, even", "fest, gleichmäßig"},
        {"7", "Nova", "neutral, modern", "neutral, modern"},
        {"4", "Jessica", "young, quick", "jung, flott"},
        {"8", "River", "low, relaxed", "tief, entspannt"},
        {"0", "Alloy", "plain, steady", "schlicht, stetig"},
    };
    /** Her own voice, stored in place 10: Bella's sound with the falling sentence endings of Sarah and the calm of River.
     *  Measured on 40 statements: Bella alone ends 50 % of them rising; this mix 10 %, and 2.2 semitones below
     *  her middle pitch. Three real speakers measured the same way end 2.4 to 3.4 semitones lower. */
    static final int[] MIX_VOICES = {2, 9, 8};
    static final float[] MIX_SHARES = {0.45f, 0.45f, 0.10f};
    static final int MIX_SLOT = 10;
    static final String MIXED = "voices-gen47-b45s45r10.bin";
    static final int DEFAULT_VOICE = MIX_SLOT;
    /** A little slower than the model's own tempo; calm voices speak slower and with softer sound. */
    static final int DEFAULT_RATE = 94;

    /** The voice file with her own voice in it; made once from the downloaded file. */
    static File voices(Context c) throws IOException {
        File d = dir(c), mixed = new File(d, MIXED), source = new File(d, FILES[1]);
        if (mixed.length() != SIZES[1]) VoiceMix.write(source, mixed, MIX_VOICES, MIX_SHARES, MIX_SLOT);
        return mixed;
    }

    static boolean voiceKnown(int id) { for (String[] v : VOICES) if (Integer.parseInt(v[0]) == id) return true; return false; }
    static String voiceName(int id) { for (String[] v : VOICES) if (Integer.parseInt(v[0]) == id) return v[1]; return VOICES[0][1]; }

    static File dir(Context c) { return new File(c.getFilesDir(), "voice-natural-1"); }
    private static File ready(Context c) { return new File(dir(c), "ready"); }

    /** True after a complete, checked download. */
    static boolean installed(Context c) {
        File d = dir(c);
        if (!ready(c).isFile() || !new File(d, "tokens.txt").isFile()) return false;
        for (int i = 0; i < FILES.length; i++) if (new File(d, FILES[i]).length() != SIZES[i]) return false;
        return true;
    }

    static boolean enoughStorage(Context c) {
        File d = dir(c);
        long have = 0;
        for (String f : FILES) have += Math.max(new File(d, f).length(), new File(d, f + ".part").length());
        File base = c.getFilesDir();
        return base != null && base.getUsableSpace() > Math.max(0, TOTAL - have) + ModelStore.RESERVE;
    }

    interface Progress { void update(long done, long total); }

    /** Runs on a worker thread. Can be cancelled and continued later; finished files are kept. */
    static void download(Context c, BooleanSupplier cancelled, Progress progress) throws IOException {
        File d = dir(c);
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException("Cannot create the voice folder.");
        ready(c).delete();
        long before = 0;
        for (int i = 0; i < FILES.length; i++) {
            File target = new File(d, FILES[i]), part = new File(d, FILES[i] + ".part");
            final long base = before;
            if (target.length() != SIZES[i]) {
                target.delete();
                ModelDownload.fetch(ModelDownload.https(cancelled), URI.create(SOURCE + FILES[i]), part, SIZES[i], SHA256[i], ModelDownload.PICTURE_MAX_BYTES, cancelled,
                    (done, total) -> progress.update(base + done, TOTAL));
                if (!part.renameTo(target)) throw new IOException("Cannot store the voice file.");
            }
            before += SIZES[i];
            progress.update(before, TOTAL);
        }
        try (InputStream in = c.getAssets().open("voice/tokens.txt"); OutputStream out = new FileOutputStream(new File(d, "tokens.txt"))) {
            byte[] b = new byte[4096];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        }
        voices(c);
        if (!ready(c).createNewFile() && !ready(c).isFile()) throw new IOException("Cannot finish the voice setup.");
    }

    static void delete(Context c) {
        File d = dir(c);
        File[] all = d.listFiles();
        if (all != null) for (File f : all) f.delete();
        d.delete();
    }
}
