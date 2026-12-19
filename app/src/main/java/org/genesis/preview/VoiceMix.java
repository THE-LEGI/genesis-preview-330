package org.genesis.preview;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Update 47: her own voice. Every voice in voices.bin is a table of numbers that describes how it sounds.
 * Mixing tables gives a new voice between them. Bella alone ends half of her statements with rising pitch,
 * which sounds like a question; people end statements two to three semitones lower. Sarah and River end
 * their sentences that way, so her voice is Bella with their sentence melody (measured, see UPDATE_QUEUE.md).
 * The mix is written into a copy of the file, in the place of one voice the app does not offer.
 */
final class VoiceMix {
    private VoiceMix() {}
    /** Bytes of one voice: 510 rows of 256 numbers, four bytes each. */
    static final int VOICE_BYTES = 510 * 256 * 4;

    static void write(File source, File target, int[] voices, float[] shares, int slot) throws IOException {
        long size = source.length();
        if (size <= 0 || size % VOICE_BYTES != 0) throw new IOException("Unexpected voice file.");
        int count = (int) (size / VOICE_BYTES);
        if (voices == null || shares == null || voices.length == 0 || voices.length != shares.length || slot < 0 || slot >= count) throw new IOException("Unknown voice.");
        float sum = 0;
        for (int i = 0; i < voices.length; i++) { if (voices[i] < 0 || voices[i] >= count || shares[i] < 0) throw new IOException("Unknown voice."); sum += shares[i]; }
        if (Math.abs(sum - 1f) > 0.001f) throw new IOException("The shares of a mixed voice must add up to one.");
        File part = new File(target.getPath() + ".part");
        float[] mixed = new float[VOICE_BYTES / 4];
        byte[] one = new byte[VOICE_BYTES];
        try (RandomAccessFile in = new RandomAccessFile(source, "r"); RandomAccessFile out = new RandomAccessFile(part, "rw")) {
            out.setLength(0);
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            for (int v = 0; v < voices.length; v++) {
                in.seek((long) voices[v] * VOICE_BYTES); in.readFully(one);
                ByteBuffer x = ByteBuffer.wrap(one).order(ByteOrder.LITTLE_ENDIAN);
                for (int i = 0; i < mixed.length; i++) mixed[i] += x.getFloat(i * 4) * shares[v];
            }
            ByteBuffer y = ByteBuffer.wrap(one).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < mixed.length; i++) y.putFloat(i * 4, mixed[i]);
            out.seek((long) slot * VOICE_BYTES); out.write(one);
            out.getFD().sync();
        }
        target.delete();
        if (!part.renameTo(target)) throw new IOException("Cannot store her voice.");
    }
}
