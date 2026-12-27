package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import java.io.IOException;
import java.util.Arrays;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Update 78: what the owner says into the microphone becomes text with Gen's own ears. It records only from the tap on the microphone until the owner
 * pauses, taps again or lets go. The sound is only in the memory until it was heard; it is never written to a file and never leaves the phone.
 */
final class EarsInput {
    interface Host {
        void state(int what);
        void text(String text);
        /** @param spoken true when somebody had already spoken, so the words would have to be said again */
        void failed(String message, boolean spoken);
    }
    /** She listens · she hears somebody speak · the microphone is off and she writes the rest down. */
    static final int LISTENS = 0, SPEAKS = 1, WRITES = 2;
    /** In frames of 32 ms: the pause that ends a message (1.4 s), the time to begin speaking (9 s), the longest message (two minutes; more does not fit into one message). */
    static final int PAUSE = 45, BEGIN = 280, LONGEST = 3750;

    private final Context c; private final Host host; private final String language; private final Handler main = new Handler(Looper.getMainLooper()); private final Ears.Turn turn = new Ears.Turn();
    private final BlockingQueue<EarsRules.Piece> pieces = new LinkedBlockingQueue<>(); private static final EarsRules.Piece END = new EarsRules.Piece(0, new short[0], new float[0], false);
    private volatile boolean over, gone, spoken; private volatile String fault;

    /** @param language "de" or "en": what the owner speaks */
    EarsInput(Context c, String language, Host host) { this.c = c.getApplicationContext(); this.language = language; this.host = host; }

    /** Main thread, with the permission for the microphone. False when her ears are busy with a recording. */
    boolean start() { if (!turn.take()) return false; new Thread(this::record, "genesis-microphone").start(); new Thread(this::write, "genesis-dictation").start(); return true; }
    /** The owner is finished: what was said until now is written down. */
    void finish() { over = true; }
    /** Ends everything; nothing is given out any more. */
    void cancel() { gone = over = true; turn.cancel(); }

    private void tell(int what) { main.post(() -> { if (!gone) host.state(what); }); }
    private static String busy() { return Lang.t("The microphone cannot be used right now. Perhaps another app is recording.", "Das Mikrofon lässt sich gerade nicht nutzen. Vielleicht nimmt eine andere App auf."); }

    @SuppressLint("MissingPermission")      // the caller has asked for it
    private void record() {
        AudioRecord mic = null; short[] frame = new short[EarsRules.FRAME];
        try {
            Ears.takePauses(c);
            int least = AudioRecord.getMinBufferSize(EarsRules.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            mic = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, EarsRules.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, Math.max(least, EarsRules.RATE * 2));
            if (mic.getState() != AudioRecord.STATE_INITIALIZED) throw new IOException(busy());
            mic.startRecording(); if (mic.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IOException(busy());
            tell(LISTENS); EarsRules.Cutter cutter = new EarsRules.Cutter(0); int quiet = 0, run = 0;
            for (int n = 0; !over && n < LONGEST; n++) {
                for (int had = 0; had < frame.length; ) { int got = mic.read(frame, had, frame.length - had); if (got <= 0) throw new IOException(busy()); had += got; }
                float p = NativeEars.likely(frame, frame.length, n == 0)[0]; cutter.feed(frame, 0, p); for (EarsRules.Piece q; (q = cutter.next()) != null; ) pieces.add(q);
                run = p >= 0.5f ? run + 1 : 0; quiet = p >= 0.35f ? 0 : quiet + 1;
                if (run >= 4 && !spoken) { spoken = true; tell(SPEAKS); }
                if (spoken ? quiet >= PAUSE : n >= BEGIN) break;
            }
            cutter.end(); for (EarsRules.Piece q; (q = cutter.next()) != null; ) pieces.add(q);
        } catch (IOException | RuntimeException e) { fault = e instanceof IOException && e.getMessage() != null ? e.getMessage() : busy(); }
        finally { if (mic != null) { try { mic.stop(); } catch (RuntimeException ignored) {} mic.release(); } Arrays.fill(frame, (short) 0); over = true; if (spoken) tell(WRITES); pieces.add(END); }
    }

    private void write() {
        boolean took = false; StringBuilder said = new StringBuilder(); String problem = null;
        // The model loads while the owner already speaks, so nobody has to wait for it.
        PaperEyes.aside(); try { Ears.take(c); took = true; } catch (IOException | RuntimeException e) { problem = reason(e); over = true; }
        try {
            for (EarsRules.Piece p; (p = pieces.take()) != END; Arrays.fill(p.sound, (short) 0)) {
                if (gone || problem != null) continue;
                try { said.append(' '); for (Transcript.Word w : NativeEars.words(p.sound, EarsRules.task(true, language), 0, null)) said.append(w.text); } catch (RuntimeException e) { problem = reason(e); over = true; }
            }
        } catch (InterruptedException ignored) { }
        if (took) Ears.give(c, true); PaperEyes.back(); turn.give();
        final String text = said.toString().replaceAll("\\s+", " ").trim(), why = problem != null ? problem : fault;
        main.post(() -> { if (gone) return; gone = true; if (why != null && text.isEmpty()) host.failed(why, spoken); else host.text(text); });
    }
    private static String reason(Exception e) { return e.getMessage() == null ? Lang.t("Understanding speech did not work.", "Das Verstehen hat nicht geklappt.") : ErrorsGerman.of(e.getMessage()); }
}
