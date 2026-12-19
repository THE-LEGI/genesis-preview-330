package org.genesis.preview;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Update 47: her own voice. Every voice in voices.bin is a table of numbers; in each row the first half
 * describes how the voice sounds, the second half how it speaks (melody, tempo, stress).
 *
 * Her voice keeps Bella's sound and takes another way of speaking. Bella's own melody ends half of her
 * statements with rising pitch, like a question, and moves over 7 semitones; people end statements two to
 * three semitones low and move over 11 to 14. Sarah's melody does that, so it is the base. From there a
 * ladder of eight melodies runs from low and calm (towards River, a little of Nicole's softness in the
 * sound) to bright (away from Nicole's flat melody). VoiceMood picks a step for every sentence.
 * The steps are written into a copy of the file, in places the app does not offer as voices.
 */
final class VoiceMix {
    private VoiceMix() {}
    /** Bytes of one voice: 510 rows of 256 numbers, four bytes each. */
    static final int VOICE_BYTES = 510 * 256 * 4;

    static final int HALF = 128, ROW = 256;
    static final int BELLA = 2, NICOLE = 6, RIVER = 8, SARAH = 9;

    private static float[] read(RandomAccessFile in, int voice) throws IOException {
        byte[] raw = new byte[VOICE_BYTES];
        in.seek((long) voice * VOICE_BYTES); in.readFully(raw);
        float[] out = new float[VOICE_BYTES / 4];
        ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(out);
        return out;
    }

    /** One step of the ladder: sound and melody for an energy from VoiceMood.MIN to VoiceMood.MAX. */
    static float[] step(float energy, float[] bella, float[] nicole, float[] river, float[] sarah) {
        float[] out = new float[bella.length];
        for (int i = 0; i < out.length; i++) {
            boolean melody = i % ROW >= HALF;
            if (energy >= 0) {
                float k = energy * 0.5f;
                out[i] = melody ? sarah[i] + k * (sarah[i] - nicole[i]) : bella[i];
            } else {
                float calm = -energy, soft = -energy / 3f;
                out[i] = melody ? (1f - calm) * sarah[i] + calm * river[i] : (1f - soft) * bella[i] + soft * nicole[i];
            }
        }
        return out;
    }

    /** Writes a copy of the voice file with the ladder in the places firstSlot, firstSlot + 1, … */
    static void write(File source, File target, int firstSlot) throws IOException {
        long size = source.length();
        if (size <= 0 || size % VOICE_BYTES != 0) throw new IOException("Unexpected voice file.");
        int count = (int) (size / VOICE_BYTES);
        if (count <= SARAH || firstSlot < 0 || firstSlot + VoiceMood.STEPS > count) throw new IOException("Unknown voice.");
        File part = new File(target.getPath() + ".part");
        try (RandomAccessFile in = new RandomAccessFile(source, "r"); RandomAccessFile out = new RandomAccessFile(part, "rw")) {
            out.setLength(0);
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            float[] bella = read(in, BELLA), nicole = read(in, NICOLE), river = read(in, RIVER), sarah = read(in, SARAH);
            byte[] raw = new byte[VOICE_BYTES];
            for (int s = 0; s < VoiceMood.STEPS; s++) {
                ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().put(step(VoiceMood.energyOf(s), bella, nicole, river, sarah));
                out.seek((long) (firstSlot + s) * VOICE_BYTES); out.write(raw);
            }
            out.getFD().sync();
        }
        target.delete();
        if (!part.renameTo(target)) throw new IOException("Cannot store her voice.");
    }
}
