package org.genesis.preview;

import android.content.Context;
import android.graphics.*;
import android.media.*;
import android.speech.tts.TextToSpeech;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * On-device video renderer (Update 31). Draws each scene of a storyboard (title, text, icon, colour, gentle motion),
 * encodes H.264 with exact timestamps through MediaCodec and, when the phone's speech engine can write audio files,
 * adds spoken narration as AAC. Nothing is uploaded; the result goes into the encrypted gallery.
 * This is a slideshow-style video, not AI-generated moving footage.
 */
final class VideoEngine {
    static final int WIDTH = 1280, HEIGHT = 720, FPS = 30, VIDEO_BITRATE = 4_000_000, AUDIO_BITRATE = 96_000;
    static final long TIMEOUT_US = 10_000;

    interface Progress { void update(String stage, float fraction); }

    static final class Scene {
        final String title, text, narration, icon; final int color; double seconds; File speech; long speechSamples;
        Scene(JSONObject j) {
            title = j.optString("title"); text = j.optString("text"); narration = j.optString("narration"); icon = j.optString("icon");
            int c; try { c = Color.parseColor(j.optString("color", "#0b0618")); } catch (IllegalArgumentException e) { c = 0xFF0B0618; }
            color = c; seconds = Math.max(2, Math.min(15, j.optDouble("seconds", 5)));
        }
    }

    /** Renders the plan into {@code out} (MP4). Returns true when narration was included. */
    static boolean render(Context c, JSONObject plan, boolean narrate, String language, File out, File work, BooleanSupplier cancelled, Progress p) throws IOException {
        JSONArray arr = plan.optJSONArray("scenes");
        if (arr == null || arr.length() == 0) throw new IOException("The storyboard has no scenes.");
        List<Scene> scenes = new ArrayList<>();
        JSONObject intro = new JSONObject();
        try { intro.put("title", plan.optString("title")).put("seconds", 2.5).put("color", "#000000"); } catch (org.json.JSONException ignored) {}
        scenes.add(new Scene(intro));
        for (int i = 0; i < arr.length() && i < 30; i++) { JSONObject j = arr.optJSONObject(i); if (j != null) scenes.add(new Scene(j)); }

        Audio audio = null;
        if (narrate) {
            p.update(Lang.t("Recording narration…", "Nehme Sprecher auf…"), 0.02f);
            try { audio = speak(c, scenes, language, work, cancelled); } catch (IOException e) { audio = null; }
        }
        if (cancelled.getAsBoolean()) throw new IOException("cancelled");
        long totalUs = 0;
        for (Scene s : scenes) totalUs += Math.round(s.seconds * 1_000_000);

        List<Sample> audioSamples = new ArrayList<>(); MediaFormat audioFormat = null;
        if (audio != null) {
            p.update(Lang.t("Encoding sound…", "Kodiere Ton…"), 0.08f);
            audioFormat = encodeAudio(audio, scenes, audioSamples, cancelled);
        }
        MediaMuxer muxer = new MediaMuxer(out.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        boolean started = false;
        MediaCodec enc = null;
        try {
            MediaFormat f = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, WIDTH, HEIGHT);
            f.setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            f.setInteger(MediaFormat.KEY_BIT_RATE, VIDEO_BITRATE); f.setInteger(MediaFormat.KEY_FRAME_RATE, FPS); f.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1);
            enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            enc.start();
            Bitmap frame = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(frame);
            int[] argb = new int[WIDTH * HEIGHT];
            long frames = totalUs * FPS / 1_000_000, n = 0;
            int videoTrack = -1, audioTrack = -1;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false, outputDone = false;
            int sceneIndex = 0; long sceneStart = 0;
            while (!outputDone) {
                if (cancelled.getAsBoolean()) throw new IOException("cancelled");
                if (!inputDone) {
                    int in = enc.dequeueInputBuffer(TIMEOUT_US);
                    if (in >= 0) {
                        long t = n * 1_000_000L / FPS;
                        if (n >= frames) { enc.queueInputBuffer(in, 0, 0, t, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true; }
                        else {
                            while (sceneIndex < scenes.size() - 1 && t >= sceneStart + Math.round(scenes.get(sceneIndex).seconds * 1_000_000)) {
                                sceneStart += Math.round(scenes.get(sceneIndex).seconds * 1_000_000); sceneIndex++;
                            }
                            Scene s = scenes.get(sceneIndex);
                            draw(canvas, s, sceneIndex == 0, (t - sceneStart) / 1e6, s.seconds);
                            frame.getPixels(argb, 0, WIDTH, 0, 0, WIDTH, HEIGHT);
                            Image img = enc.getInputImage(in);
                            int size = fillYuv(img, argb);
                            enc.queueInputBuffer(in, 0, size, t, 0);
                            n++;
                            if (n % 15 == 0) p.update(Lang.t("Rendering video…", "Erstelle Video…"), 0.1f + 0.88f * n / Math.max(1, frames));
                        }
                    }
                }
                int o = enc.dequeueOutputBuffer(info, TIMEOUT_US);
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    videoTrack = muxer.addTrack(enc.getOutputFormat());
                    if (audioFormat != null) audioTrack = muxer.addTrack(audioFormat);
                    muxer.start(); started = true;
                    if (audioTrack >= 0) for (Sample sm : audioSamples) muxer.writeSampleData(audioTrack, ByteBuffer.wrap(sm.data), sm.info());
                } else if (o >= 0) {
                    ByteBuffer data = enc.getOutputBuffer(o);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) info.size = 0;
                    if (info.size > 0 && started && data != null) { data.position(info.offset); data.limit(info.offset + info.size); muxer.writeSampleData(videoTrack, data, info); }
                    enc.releaseOutputBuffer(o, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
                }
            }
            frame.recycle();
        } catch (IllegalStateException | IllegalArgumentException e) {
            throw new IOException(Lang.t("The phone's video encoder failed.", "Der Video-Encoder des Handys ist fehlgeschlagen."));
        } finally {
            if (enc != null) { try { enc.stop(); } catch (RuntimeException ignored) {} enc.release(); }
            try { if (started) muxer.stop(); } catch (RuntimeException ignored) {}
            muxer.release();
            for (Scene s : scenes) if (s.speech != null) s.speech.delete();
        }
        if (!started) throw new IOException(Lang.t("The video could not be written.", "Das Video konnte nicht geschrieben werden."));
        p.update(Lang.t("Saving…", "Speichere…"), 0.99f);
        return audioFormat != null;
    }

    // ------------------------------------------------------------------------------------------ drawing

    private static final TextPaint TITLE = new TextPaint(Paint.ANTI_ALIAS_FLAG), BODY = new TextPaint(Paint.ANTI_ALIAS_FLAG), ICON = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    static {
        TITLE.setColor(Color.WHITE); TITLE.setTextSize(64); TITLE.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        BODY.setColor(0xFFE9E4FF); BODY.setTextSize(40); BODY.setTypeface(Typeface.create("sans-serif", Typeface.NORMAL));
        ICON.setTextSize(120); ICON.setTextAlign(Paint.Align.CENTER);
    }
    private static final Paint BG = new Paint(Paint.ANTI_ALIAS_FLAG);

    static void draw(Canvas c, Scene s, boolean intro, double t, double length) {
        float drift = (float) (t / Math.max(1, length));
        int dark = blend(s.color, Color.BLACK, 0.65f), light = blend(s.color, 0xFFA78BFA, 0.18f);
        BG.setShader(new LinearGradient(-200 + 400 * drift, 0, WIDTH + 200 - 300 * drift, HEIGHT, light, dark, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, WIDTH, HEIGHT, BG);
        float alpha = (float) Math.min(1, Math.min(t / 0.6, (length - t) / 0.4));
        alpha = Math.max(0, alpha);
        int a = Math.round(alpha * 255);
        float rise = (1 - Math.min(1f, (float) t / 0.6f)) * 24;
        float y = intro ? HEIGHT * 0.42f : HEIGHT * 0.2f;
        if (!s.icon.isEmpty()) { ICON.setAlpha(a); c.drawText(s.icon, WIDTH / 2f, y + 60 + rise, ICON); y += 150; }
        if (!s.title.isEmpty()) {
            TITLE.setAlpha(a); TITLE.setTextSize(intro ? 76 : 60);
            y = drawBlock(c, s.title, TITLE, y + rise, 3) + 24;
        }
        if (!s.text.isEmpty()) { BODY.setAlpha(a); drawBlock(c, s.text, BODY, y + rise, 5); }
    }

    private static float drawBlock(Canvas c, String text, TextPaint paint, float y, int maxLines) {
        int width = WIDTH - 200;
        StaticLayout l = StaticLayout.Builder.obtain(text, 0, text.length(), paint, width).setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(maxLines).setEllipsize(android.text.TextUtils.TruncateAt.END).setLineSpacing(6, 1f).build();
        c.save(); c.translate(100, y); l.draw(c); c.restore();
        return y + l.getHeight();
    }

    static int blend(int a, int b, float f) {
        return Color.rgb(Math.round(Color.red(a) * (1 - f) + Color.red(b) * f), Math.round(Color.green(a) * (1 - f) + Color.green(b) * f),
            Math.round(Color.blue(a) * (1 - f) + Color.blue(b) * f));
    }

    /** ARGB → YUV 4:2:0 into the codec's own plane layout (strides vary between phones). */
    static int fillYuv(Image img, int[] argb) {
        Image.Plane[] pl = img.getPlanes();
        ByteBuffer yb = pl[0].getBuffer(), ub = pl[1].getBuffer(), vb = pl[2].getBuffer();
        int yRow = pl[0].getRowStride(), yPix = pl[0].getPixelStride(), uRow = pl[1].getRowStride(), uPix = pl[1].getPixelStride(), vRow = pl[2].getRowStride(), vPix = pl[2].getPixelStride();
        for (int y = 0; y < HEIGHT; y++) {
            int row = y * WIDTH;
            for (int x = 0; x < WIDTH; x++) {
                int p = argb[row + x], r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
                yb.put(y * yRow + x * yPix, (byte) (((66 * r + 129 * g + 25 * b + 128) >> 8) + 16));
                if ((y & 1) == 0 && (x & 1) == 0) {
                    int cx = x >> 1, cy = y >> 1;
                    ub.put(cy * uRow + cx * uPix, (byte) (((-38 * r - 74 * g + 112 * b + 128) >> 8) + 128));
                    vb.put(cy * vRow + cx * vPix, (byte) (((112 * r - 94 * g - 18 * b + 128) >> 8) + 128));
                }
            }
        }
        return WIDTH * HEIGHT * 3 / 2;
    }

    // ------------------------------------------------------------------------------------------ narration

    static final class Audio { int rate, channels; }
    private static final class Sample {
        final byte[] data; final long time; final int flags;
        Sample(byte[] d, long t, int f) { data = d; time = t; flags = f; }
        MediaCodec.BufferInfo info() { MediaCodec.BufferInfo i = new MediaCodec.BufferInfo(); i.set(0, data.length, time, flags); return i; }
    }

    /** Speaks each narration into a WAV file with the phone's own speech engine; scene lengths grow to fit. */
    static Audio speak(Context c, List<Scene> scenes, String language, File work, BooleanSupplier cancelled) throws IOException {
        CountDownLatch ready = new CountDownLatch(1); int[] status = {TextToSpeech.ERROR};
        TextToSpeech tts = new TextToSpeech(c.getApplicationContext(), s -> { status[0] = s; ready.countDown(); });
        try {
            if (!ready.await(15, TimeUnit.SECONDS) || status[0] != TextToSpeech.SUCCESS) throw new IOException("speech engine unavailable");
            tts.setLanguage("de".equals(language) ? Locale.GERMAN : Locale.ENGLISH);
            Audio audio = null;
            for (int i = 0; i < scenes.size(); i++) {
                Scene s = scenes.get(i);
                if (s.narration.isEmpty() || cancelled.getAsBoolean()) continue;
                File f = new File(work, "narration-" + i + ".wav");
                CountDownLatch done = new CountDownLatch(1); boolean[] ok = {false};
                String id = "scene-" + i;
                tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                    @Override public void onStart(String u) {}
                    @Override public void onDone(String u) { if (id.equals(u)) { ok[0] = true; done.countDown(); } }
                    @Override public void onError(String u) { done.countDown(); }
                });
                if (tts.synthesizeToFile(s.narration, null, f, id) != TextToSpeech.SUCCESS) continue;
                if (!done.await(60, TimeUnit.SECONDS) || !ok[0]) { f.delete(); continue; }
                Wav w = Wav.read(f);
                if (w == null) { f.delete(); continue; }
                if (audio == null) { audio = new Audio(); audio.rate = w.rate; audio.channels = w.channels; }
                if (w.rate != audio.rate || w.channels != audio.channels) { f.delete(); continue; }
                s.speech = f; s.speechSamples = w.frames;
                s.seconds = Math.max(s.seconds, Math.min(30, w.frames / (double) w.rate + 0.8));
            }
            return audio;
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); throw new IOException("interrupted"); }
        finally { tts.shutdown(); }
    }

    /** 16-bit PCM WAV reader: finds the "fmt " and "data" chunks. */
    static final class Wav {
        int rate, channels; long frames; long dataOffset, dataBytes;
        static Wav read(File f) throws IOException {
            try (RandomAccessFile r = new RandomAccessFile(f, "r")) {
                byte[] head = new byte[12]; r.readFully(head);
                if (!new String(head, 0, 4, "US-ASCII").equals("RIFF") || !new String(head, 8, 4, "US-ASCII").equals("WAVE")) return null;
                Wav w = new Wav(); int bits = 0;
                while (r.getFilePointer() + 8 <= r.length()) {
                    byte[] ch = new byte[8]; r.readFully(ch);
                    String id = new String(ch, 0, 4, "US-ASCII");
                    long len = ByteBuffer.wrap(ch, 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt() & 0xffffffffL;
                    if (id.equals("fmt ")) {
                        byte[] fmt = new byte[(int) Math.min(len, 64)]; r.readFully(fmt); r.seek(r.getFilePointer() + len - fmt.length);
                        ByteBuffer b = ByteBuffer.wrap(fmt).order(ByteOrder.LITTLE_ENDIAN);
                        if (b.getShort(0) != 1) return null;
                        w.channels = b.getShort(2); w.rate = b.getInt(4); bits = b.getShort(14);
                    } else if (id.equals("data")) {
                        w.dataOffset = r.getFilePointer(); w.dataBytes = Math.min(len, r.length() - w.dataOffset); break;
                    } else r.seek(r.getFilePointer() + len + (len & 1));
                }
                if (bits != 16 || w.channels < 1 || w.channels > 2 || w.rate < 8000 || w.rate > 48000 || w.dataBytes <= 0) return null;
                w.frames = w.dataBytes / (2L * w.channels);
                return w;
            }
        }
    }

    /** Lays the narration of each scene at the scene's start, silence elsewhere, and encodes AAC. */
    static MediaFormat encodeAudio(Audio a, List<Scene> scenes, List<Sample> out, BooleanSupplier cancelled) throws IOException {
        MediaFormat f = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, a.rate, a.channels);
        f.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC); f.setInteger(MediaFormat.KEY_BIT_RATE, AUDIO_BITRATE);
        f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
        MediaCodec enc = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
        MediaFormat outFormat = null;
        try {
            enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE); enc.start();
            long totalFrames = 0; for (Scene s : scenes) totalFrames += Math.round(s.seconds * a.rate);
            int frameBytes = 2 * a.channels;
            long written = 0; int sceneIndex = 0; long sceneStart = 0;
            RandomAccessFile speech = null; Wav wav = null;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false, outputDone = false;
            try {
                while (!outputDone) {
                    if (cancelled.getAsBoolean()) throw new IOException("cancelled");
                    if (!inputDone) {
                        int in = enc.dequeueInputBuffer(TIMEOUT_US);
                        if (in >= 0) {
                            ByteBuffer buf = enc.getInputBuffer(in); buf.clear();
                            long t = written * 1_000_000L / a.rate;
                            if (written >= totalFrames) { enc.queueInputBuffer(in, 0, 0, t, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inputDone = true; }
                            else {
                                int chunk = (int) Math.min(Math.min(buf.capacity(), 8192) / frameBytes, totalFrames - written);
                                byte[] pcm = new byte[chunk * frameBytes];
                                for (int k = 0; k < chunk; k++) {
                                    long pos = written + k;
                                    while (sceneIndex < scenes.size() - 1 && pos >= sceneStart + Math.round(scenes.get(sceneIndex).seconds * a.rate)) {
                                        sceneStart += Math.round(scenes.get(sceneIndex).seconds * a.rate); sceneIndex++;
                                        if (speech != null) { speech.close(); speech = null; }
                                        Scene s = scenes.get(sceneIndex);
                                        if (s.speech != null) { wav = Wav.read(s.speech); speech = new RandomAccessFile(s.speech, "r"); speech.seek(wav.dataOffset); }
                                    }
                                    long local = pos - sceneStart;
                                    if (speech != null && wav != null && local < wav.frames) speech.readFully(pcm, k * frameBytes, frameBytes);
                                }
                                buf.put(pcm);
                                enc.queueInputBuffer(in, 0, pcm.length, t, 0);
                                written += chunk;
                            }
                        }
                    }
                    int o = enc.dequeueOutputBuffer(info, TIMEOUT_US);
                    if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) outFormat = enc.getOutputFormat();
                    else if (o >= 0) {
                        ByteBuffer data = enc.getOutputBuffer(o);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && info.size > 0 && data != null) {
                            byte[] copy = new byte[info.size]; data.position(info.offset); data.get(copy);
                            out.add(new Sample(copy, info.presentationTimeUs, info.flags & ~MediaCodec.BUFFER_FLAG_END_OF_STREAM));
                        }
                        enc.releaseOutputBuffer(o, false);
                        if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true;
                    }
                }
            } finally { if (speech != null) speech.close(); }
        } catch (IllegalStateException | IllegalArgumentException e) { return null; }
        finally { try { enc.stop(); } catch (RuntimeException ignored) {} enc.release(); }
        return outFormat;
    }
}
