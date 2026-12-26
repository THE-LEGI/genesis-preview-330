package org.genesis.preview;

import android.content.Context;
import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaCodecList;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.net.Uri;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Update 78: the sound of any sound or video file, as the hearing model wants it: 16,000 samples a second, one channel, block after block.
 * Android's own decoders do the work. Only a small block is in the memory at any time, so a recording may be hours long. Worker thread only.
 */
final class EarsSource implements Closeable {
    private static final long WAIT_US = 10_000, STUCK_MS = 15_000;
    private final MediaExtractor in = new MediaExtractor(); private MediaCodec codec; private EarsRules.Narrow narrow;
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo(); private boolean fed, over; private int rate, channels, kind;
    /** Length of the recording in milliseconds, 0 when the file does not say it. */
    final int length;
    private final long from; private long at = -1;              // the first sample that is wanted · number of the next sample

    /** @param from number of the first sample that is wanted (16,000 for every second) */
    EarsSource(Context c, Uri uri, File file, long from) throws IOException {
        this.from = Math.max(0, from);
        try {
            if (file != null) in.setDataSource(file.getAbsolutePath()); else in.setDataSource(c, uri, null);
            MediaFormat f = choose(); length = f.containsKey(MediaFormat.KEY_DURATION) ? (int) Math.min(Integer.MAX_VALUE, Math.max(0, f.getLong(MediaFormat.KEY_DURATION) / 1000)) : 0;
            // a little earlier than asked: some decoders need the parts before to find their way
            if (this.from > 0) in.seekTo(Math.max(0, this.from * 1_000_000 / EarsRules.RATE - 100_000), MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            codec = MediaCodec.createDecoderByType(f.getString(MediaFormat.KEY_MIME)); codec.configure(f, null, null, 0); codec.start(); shape(f);
        } catch (IOException | RuntimeException e) { close(); throw e instanceof Told ? (Told) e : new IOException(cannot(), e); }
    }
    /** A reason that is already written for the owner. */
    static final class Told extends IOException { Told(String m) { super(m); } }
    private static String cannot() { return Lang.t("Your phone cannot read the sound of this file.", "Dein Handy kann den Ton dieser Datei nicht lesen."); }

    /** Selects the first sound track that this phone can decode. */
    private MediaFormat choose() throws IOException {
        boolean sound = false, locked = false; MediaCodecList all = new MediaCodecList(MediaCodecList.REGULAR_CODECS);
        for (int i = 0; i < in.getTrackCount(); i++) {
            MediaFormat f = in.getTrackFormat(i); String mime = f.getString(MediaFormat.KEY_MIME); if (mime == null || !mime.startsWith("audio/")) continue; sound = true;
            if (mime.startsWith("audio/enc") || in.getPsshInfo() != null && !in.getPsshInfo().isEmpty()) { locked = true; continue; }
            if (decodes(all, mime)) { in.selectTrack(i); return f; }
        }
        throw new Told(!sound ? Lang.t("There is no sound in this file.", "In dieser Datei ist kein Ton.")
            : locked ? Lang.t("This file is protected against copying, so I cannot listen to it.", "Diese Datei ist kopiergeschützt, deshalb kann ich sie nicht anhören.") : cannot());
    }
    private static boolean decodes(MediaCodecList all, String mime) { for (MediaCodecInfo c : all.getCodecInfos()) if (!c.isEncoder()) for (String t : c.getSupportedTypes()) if (t.equalsIgnoreCase(mime)) return true; return false; }

    private void shape(MediaFormat f) {
        rate = f.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? f.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 0; channels = f.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 0;
        kind = f.containsKey(MediaFormat.KEY_PCM_ENCODING) ? f.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
    }

    /** Number of the first sample of the next block. */
    long at() { return at < 0 ? from : at; }

    /** The next block, or null at the end of the recording. A block can be empty. */
    short[] next() throws IOException {
        long idle = android.os.SystemClock.elapsedRealtime();
        try {
            while (!over) {
                boolean moved = !fed && feed(); int i = codec.dequeueOutputBuffer(info, moved ? 0 : WAIT_US);
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { short[] rest = narrow == null ? null : narrow.end(); shape(codec.getOutputFormat()); narrow = null; if (rest != null && rest.length > 0) return wanted(rest); }
                else if (i >= 0) {
                    short[] block = null; over = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    try { if (info.size > 0) { ByteBuffer b = codec.getOutputBuffer(i); if (b != null) { b.position(info.offset); b.limit(info.offset + info.size); block = take(b.slice().order(ByteOrder.nativeOrder()), info.presentationTimeUs); } } }
                    finally { codec.releaseOutputBuffer(i, false); }
                    if (block != null) return wanted(block);
                    continue;
                }
                if (moved) idle = android.os.SystemClock.elapsedRealtime(); else if (android.os.SystemClock.elapsedRealtime() - idle > STUCK_MS) throw new IOException(cannot());
            }
        } catch (IllegalStateException e) { throw new IOException(Lang.t("The sound of this file breaks off here: the file is damaged.", "Der Ton dieser Datei bricht hier ab: Die Datei ist beschädigt."), e); }
        if (narrow == null) return null;
        short[] rest = narrow.end(); narrow = null; return wanted(rest);
    }
    /** Hands the decoder one more packet. */
    private boolean feed() {
        int i = codec.dequeueInputBuffer(0); if (i < 0) return false; ByteBuffer b = codec.getInputBuffer(i); int n = b == null ? -1 : in.readSampleData(b, 0);
        if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); fed = true; } else { codec.queueInputBuffer(i, 0, n, Math.max(0, in.getSampleTime()), 0); in.advance(); }
        return true;
    }

    private short[] take(ByteBuffer b, long us) throws IOException {
        if (rate <= 0 || channels <= 0) throw new IOException(cannot());
        if (narrow == null) { try { narrow = new EarsRules.Narrow(rate, channels); } catch (IllegalArgumentException e) { throw new IOException(cannot(), e); } if (at < 0) at = Math.max(0, us) * EarsRules.RATE / 1_000_000; }
        float[] f = numbers(b); short[] block = narrow.feed(f, f.length);
        // A hole in the recording (for example a video whose sound begins later) becomes silence, so every word keeps its time.
        long hole = us * EarsRules.RATE / 1_000_000 - at; if (hole > EarsRules.RATE * 4 / 10 && hole < 600L * EarsRules.RATE) { short[] longer = new short[(int) hole + block.length]; System.arraycopy(block, 0, longer, (int) hole, block.length); return longer; }
        return block;
    }
    private float[] numbers(ByteBuffer b) throws IOException {
        float[] f;
        if (kind == AudioFormat.ENCODING_PCM_FLOAT) { f = new float[b.remaining() / 4]; b.asFloatBuffer().get(f); }
        else if (kind == AudioFormat.ENCODING_PCM_8BIT) { f = new float[b.remaining()]; for (int i = 0; i < f.length; i++) f[i] = ((b.get() & 255) - 128) / 128f; }
        else if (kind == 21) { f = new float[b.remaining() / 3]; for (int i = 0; i < f.length; i++) { int low = b.get() & 255, mid = b.get() & 255, high = b.get(); f[i] = (high << 16 | mid << 8 | low) / 8388608f; } }      // 24 bits in three bytes
        else if (kind == 22) { f = new float[b.remaining() / 4]; for (int i = 0; i < f.length; i++) f[i] = b.getInt() / 2147483648f; }                                                                            // 32 bits
        else if (kind == AudioFormat.ENCODING_PCM_16BIT) { f = new float[b.remaining() / 2]; for (int i = 0; i < f.length; i++) f[i] = b.getShort() / 32768f; }
        else throw new IOException(cannot());
        return f;
    }
    /** Leaves out what lies before the wanted beginning. */
    private short[] wanted(short[] block) {
        long begins = at; at += block.length; if (begins >= from) return block;
        return at <= from ? new short[0] : java.util.Arrays.copyOfRange(block, (int) (from - begins), block.length);
    }
    @Override public void close() {
        MediaCodec c = codec; codec = null; if (c != null) { try { c.stop(); } catch (RuntimeException ignored) {} try { c.release(); } catch (RuntimeException ignored) {} }
        try { in.release(); } catch (RuntimeException ignored) {}
    }
}
