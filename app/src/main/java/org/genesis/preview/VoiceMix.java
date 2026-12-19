package org.genesis.preview;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Update 47: her own voice. Every voice in voices.bin is a table of numbers that describes how it sounds.
 * Mixing two tables gives a new voice between them: here mostly Bella with a part of the softer, lower Nicole.
 * The mix is written into a copy of the file, in the place of one voice the app does not offer.
 */
final class VoiceMix {
    private VoiceMix() {}
    /** Bytes of one voice: 510 rows of 256 numbers, four bytes each. */
    static final int VOICE_BYTES = 510 * 256 * 4;

    static void write(File source, File target, int first, int second, float secondShare, int slot) throws IOException {
        long size = source.length();
        if (size <= 0 || size % VOICE_BYTES != 0) throw new IOException("Unexpected voice file.");
        int voices = (int) (size / VOICE_BYTES);
        if (first < 0 || second < 0 || slot < 0 || first >= voices || second >= voices || slot >= voices || secondShare < 0 || secondShare > 1) throw new IOException("Unknown voice.");
        File part = new File(target.getPath() + ".part");
        byte[] a = new byte[VOICE_BYTES], b = new byte[VOICE_BYTES];
        try (RandomAccessFile in = new RandomAccessFile(source, "r"); RandomAccessFile out = new RandomAccessFile(part, "rw")) {
            out.setLength(0);
            byte[] buffer = new byte[1 << 16];
            for (int n; (n = in.read(buffer)) > 0; ) out.write(buffer, 0, n);
            in.seek((long) first * VOICE_BYTES); in.readFully(a);
            in.seek((long) second * VOICE_BYTES); in.readFully(b);
            ByteBuffer x = ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN), y = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
            float firstShare = 1f - secondShare;
            for (int i = 0; i < VOICE_BYTES; i += 4) x.putFloat(i, x.getFloat(i) * firstShare + y.getFloat(i) * secondShare);
            out.seek((long) slot * VOICE_BYTES); out.write(a);
            out.getFD().sync();
        }
        target.delete();
        if (!part.renameTo(target)) throw new IOException("Cannot store her voice.");
    }
}
