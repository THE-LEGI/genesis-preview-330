package org.genesis.preview;

import android.app.ActivityManager;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Update 78: Gen understands speech in recordings, on the phone itself. One recording at a time is heard; it goes on when its page is closed.
 * What she has heard is saved after every piece of at most half a minute, so nothing is lost and she can go on later. No sound leaves the phone.
 */
final class Ears {
    private Ears() {}

    // ------------------------------------------------------------------------------------------ the hearing model

    static ImageCatalog.Pack pack() { return ImageCatalog.ears(); }
    static boolean installed(Context c) { return new ImageModels(StudioService.modelDir(c)).installed(pack()); }
    static boolean ready(Context c) { return NativeEars.available() && installed(c); }

    /** What the hearing model needs in the memory while it works (729 MB at most on the build computer, and a little more), and what the phone needs besides. */
    static final long NEED = 800L * 1024 * 1024, SPARE = 500L * 1024 * 1024;
    private static final Object MODEL = new Object(); private static String loaded = ""; private static volatile int users;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable LATER = () -> new Thread(Ears::free, "genesis-ears-rest").start();

    private static String path(ImageModels m, String role) { return m.file(pack().file(role)).getAbsolutePath(); }
    /** Makes the pause finder ready; it is small and quick. Worker thread. */
    static void takePauses(Context c) throws IOException {
        if (!ready(c)) throw new IOException(missing());
        try { NativeEars.pauses(path(new ImageModels(StudioService.modelDir(c)), ImageCatalog.PAUSES)); } catch (IllegalStateException e) { throw new IOException(ErrorsGerman.of(e.getMessage())); }
    }
    static String missing() { return Lang.t("Gen needs her ears first. Load them under Create → Picture models → Ears.", "Gen braucht erst ihre Ohren. Lade sie unter Erstellen → Bildmodelle → Ears."); }

    /** Loads the hearing model unless it is there already. Every take() needs one give(). Worker thread; it takes some seconds. */
    static void take(Context c) throws IOException {
        synchronized (MODEL) {
            MAIN.removeCallbacks(LATER); if (!ready(c)) throw new IOException(missing());
            ImageModels m = new ImageModels(StudioService.modelDir(c)); String text = path(m, ImageCatalog.WRITER);
            if (!text.equals(loaded)) {
                StudioJobs.Job busy = StudioService.JOBS.running();
                if (busy != null && !StudioJobs.DOWNLOAD.equals(busy.kind)) throw new IOException(Lang.t("I am creating something right now. Both together need too much memory. Try again when it is finished.", "Ich erstelle gerade etwas. Beides zusammen braucht zu viel Speicher. Versuch es noch einmal, wenn es fertig ist."));
                GenSide.stop();      // what the owner wants goes before her own work beside the window
                // The chat model stays loaded after an answer. It makes room only when there is not enough for both; it loads again with the next message.
                // release() waits for a running answer, so her own work has to end first.
                if (free(c) < NEED + SPARE) { GenSide.stopAndWait(20_000); NativeChat.release(); }
                if (free(c) < NEED) throw new IOException(Lang.t("There is not enough free memory right now. Close other apps and try again.", "Gerade ist zu wenig Speicher frei. Schließe andere Apps und versuch es noch einmal."));
                try { NativeEars.load(text, path(m, ImageCatalog.LISTENER), ImageEngine.threads()); } catch (IllegalStateException e) { throw new IOException(ErrorsGerman.of(e.getMessage())); }
                loaded = text;
            }
            users++;
        }
    }
    /** @param soon true when somebody may speak again in a moment: the model stays for one more minute then, but only when the chat model, which answers next, would still fit beside it */
    static void give(Context c, boolean soon) {
        synchronized (MODEL) { users = Math.max(0, users - 1); if (users > 0) return; }
        File chat = ModelStore.slot(new File(new File(c.getFilesDir(), "genesis-preview"), "native-model"));
        if (soon && guests == 0 && (!chat.isFile() || ModelStore.fitsRam(chat.length(), free(c)))) MAIN.postDelayed(LATER, 60_000); else free();
    }
    private static volatile int guests;
    /**
     * An answer goes first: when Gen is asked something while she listens to a recording, she stops listening for that long and her ears leave the memory.
     * Worker thread, before the chat model is loaded; it waits until the piece was heard that she is at, some seconds at most. Every aside() needs one back().
     */
    static void aside() {
        synchronized (MODEL) { guests++; MAIN.removeCallbacks(LATER); }
        for (long end = SystemClock.elapsedRealtime() + 30_000; users > 0 && SystemClock.elapsedRealtime() < end; ) SystemClock.sleep(50);
        free();
    }
    static void back() { synchronized (MODEL) { guests = Math.max(0, guests - 1); } }
    /** The phone runs out of memory: a model that only waits for the next words goes now. Main thread. */
    static void rest() { MAIN.removeCallbacks(LATER); LATER.run(); }
    private static void free() { synchronized (MODEL) { if (users > 0 || loaded.isEmpty()) return; loaded = ""; NativeEars.release(); } }
    private static long free(Context c) { ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo(); ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(m); return m.availMem; }

    // ------------------------------------------------------------------------------------------ what was heard before

    private static File home(Context c) { return new File(c.getFilesDir(), "heard"); }
    static File file(Context c, String id) { return new File(home(c), id + ".heard"); }
    /** The same recording has the same number wherever it lies and whatever it is called: length and first quarter megabyte. Worker thread. */
    static String id(Context c, Uri uri, File file) throws IOException {
        MessageDigest d; try { d = MessageDigest.getInstance("SHA-256"); } catch (NoSuchAlgorithmException e) { throw new IOException(e); }
        long size = file != null ? file.length() : size(c, uri);
        try (InputStream in = file != null ? new FileInputStream(file) : c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException(Lang.t("The recording could not be opened.", "Die Aufnahme konnte nicht geöffnet werden."));
            byte[] b = new byte[16 * 1024]; int left = 256 * 1024; for (int n; left > 0 && (n = in.read(b, 0, Math.min(b.length, left))) > 0; left -= n) d.update(b, 0, n);
        } catch (java.io.FileNotFoundException | SecurityException e) { throw new IOException(Lang.t("The recording is not there any more, or I am not allowed to open it.", "Die Aufnahme ist nicht mehr da, oder ich darf sie nicht öffnen."), e); }
        d.update(Long.toString(size).getBytes(java.nio.charset.StandardCharsets.US_ASCII)); StringBuilder s = new StringBuilder(); byte[] sum = d.digest(); for (int i = 0; i < 16; i++) s.append(String.format("%02x", sum[i])); return s.toString();
    }
    private static long size(Context c, Uri uri) { try (android.content.res.AssetFileDescriptor f = c.getContentResolver().openAssetFileDescriptor(uri, "r")) { return f == null ? -1 : f.getLength(); } catch (IOException | RuntimeException e) { return -1; } }
    static Transcript kept(Context c, String id) { return Transcript.load(file(c, id), MediaKeys::androidKey); }
    /** Forgets what was heard in this recording. */
    static boolean forget(Context c, String id) { File f = file(c, id); return !f.exists() || f.delete(); }

    // ------------------------------------------------------------------------------------------ hearing a recording

    /** Her ears hear one thing at a time: a recording or the microphone. Only the one whose turn it is may stop the engine. */
    static final class Turn {
        private static Turn holder;
        boolean take() { synchronized (Turn.class) { if (holder != null) return holder == this; holder = this; NativeEars.resetCancel(); return true; } }
        void cancel() { synchronized (Turn.class) { if (holder == this) NativeEars.cancel(); } }
        void give() { synchronized (Turn.class) { if (holder == this) holder = null; } }
    }

    interface Watcher {
        /** Something is new. @param line number of the first line that is new or has changed, or -1 when no text came. Main thread. */
        void heard(Run r, int line);
    }
    private static volatile Run now;
    /** The recording that is being heard right now, or null. */
    static Run running() { Run r = now; return r != null && r.busy() ? r : null; }

    /** Begins to listen, or goes on where she stopped. Main thread, while the app is open. The caller made sure that nothing else is being heard. */
    static Run hear(Context c, String id, Uri uri, File file, String title, Transcript before) {
        Run r = new Run(c.getApplicationContext(), id, uri, file, title, before); now = r; r.begin(); return r;
    }

    /** One recording and what was heard in it so far. */
    static final class Run {
        static final int LOADS = 0, HEARS = 1, STOPPED = 2, DONE = 3, FAILED = 4;
        final String id, title; private final Context app; private final Uri uri; private final File file; volatile Transcript text;
        volatile int state = LOADS; volatile String error = ""; private volatile boolean stop, held; private final Turn turn = new Turn();
        /** She answers something else first and listens on afterwards · the phone is too hot and gets a break. */
        volatile boolean waits, rests;
        /** Where she is, and how long the recording is, in milliseconds (0 = the file does not say it). How long it will still take, -1 = not known yet. */
        volatile int at, length; volatile long left = -1;
        final List<Watcher> watchers = new CopyOnWriteArrayList<>(); private long told, asked, read, from, since; private boolean took;      // when the page heard of it last · when she asked for the notice last · samples that were read · the sample where she began, and when

        Run(Context app, String id, Uri uri, File file, String title, Transcript before) { this.app = app; this.id = id; this.uri = uri; this.file = file; this.title = title; text = before; if (before != null) { at = before.until(); length = before.length; } }
        boolean busy() { return state == LOADS || state == HEARS; }
        /** Ends the hearing within a moment. What was heard is kept. */
        void stop() { stop = true; turn.cancel(); }

        private void begin() {
            // The same small notice that keeps a long answer alive also keeps the hearing alive when the owner leaves the app.
            hold(); new Thread(this::work, "genesis-ears").start();
        }
        /** Main thread. An answer that ends takes the notice away with it, so she asks for it again. Android allows that only while the app is open. */
        private void hold() { asked = SystemClock.elapsedRealtime(); if (busy() && !WorkService.wanted()) held = WorkService.begin(app, this::stop); }
        private void say(int state, int line) { this.state = state; MAIN.post(() -> { for (Watcher w : watchers) w.heard(this, line); }); }

        private void work() {
            EarsSource s = null; int end = STOPPED;
            try {
                while (!stop && !turn.take()) SystemClock.sleep(100);                              // the owner is still speaking to her
                if (!stop) { takePauses(app); take(app); took = true; }
                if (!stop) {
                    from = text == null ? 0 : EarsRules.samples(text.until()); since = SystemClock.elapsedRealtime(); s = new EarsSource(app, uri, file, from);
                    if (text == null) { length = s.length; text = new Transcript(title, length); }
                    say(HEARS, -1); if (listen(s)) { text.finish(); text.keep(file(app, id), MediaKeys::androidKey, null, 0); end = DONE; }
                }
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                if (!stop) { end = FAILED; error = e instanceof IOException && e.getMessage() != null ? e.getMessage() : e instanceof IllegalStateException && e.getMessage() != null ? ErrorsGerman.of(e.getMessage()) : Lang.t("Listening did not work.", "Das Zuhören hat nicht geklappt."); }
            } finally { if (s != null) s.close(); if (took) give(app, false); turn.give(); }
            left = -1; final int last = end; if (held) MAIN.post(() -> WorkService.end(app)); say(last, -1);
        }

        /** Reads, finds the pauses, hears piece after piece. True when the end of the recording was reached. */
        private boolean listen(EarsSource s) throws IOException {
            EarsRules.Cutter c = new EarsRules.Cutter(from); read = from; short[] rest = new short[0]; boolean fresh = true;
            for (short[] block; !stop && (block = s.next()) != null; ) {
                int had = rest.length; rest = Arrays.copyOf(rest, had + block.length); System.arraycopy(block, 0, rest, had, block.length);
                int n = rest.length / EarsRules.FRAME; if (n < 16) continue;                   // half a second at a time is quicker than single frames
                cut(c, rest, n, fresh); fresh = false; rest = Arrays.copyOfRange(rest, n * EarsRules.FRAME, rest.length); show(EarsRules.ms(c.done()));
            }
            if (stop) return false;
            rest = Arrays.copyOf(rest, (rest.length + EarsRules.FRAME - 1) / EarsRules.FRAME * EarsRules.FRAME); cut(c, rest, rest.length / EarsRules.FRAME, fresh);
            if (stop) return false; c.end(); for (EarsRules.Piece p; !stop && (p = c.next()) != null; ) hear(c, p);
            return !stop;
        }
        private void cut(EarsRules.Cutter c, short[] sound, int frames, boolean fresh) throws IOException {
            if (frames == 0) return; float[] likely = NativeEars.likely(sound, frames * EarsRules.FRAME, fresh);
            for (int i = 0; i < frames; i++, read += EarsRules.FRAME) text.loud((int) (EarsRules.ms(read) / Transcript.STEP), EarsRules.level(sound, i * EarsRules.FRAME));
            for (int i = 0; i < likely.length && !stop; i++) { c.feed(sound, i * EarsRules.FRAME, likely[i]); for (EarsRules.Piece p; !stop && (p = c.next()) != null; ) hear(c, p); }
        }
        /** An answer in the chat goes first. */
        private void polite() throws IOException {
            if (guests == 0 || stop) return; long began = SystemClock.elapsedRealtime(); give(app, false); took = false; waits = true; say(HEARS, -1);
            while (guests > 0 && !stop) SystemClock.sleep(100);
            waits = false; since += SystemClock.elapsedRealtime() - began; if (!stop) { take(app); took = true; say(HEARS, -1); }
        }
        /** Hours of listening make a phone hot. When Android calls it too hot, she takes a break, half a minute at a time. */
        private void cool() {
            if (stop || !hot()) return; long began = SystemClock.elapsedRealtime(); rests = true; say(HEARS, -1);
            do for (int i = 0; i < 300 && !stop && guests == 0; i++) SystemClock.sleep(100); while (!stop && guests == 0 && hot());
            rests = false; since += SystemClock.elapsedRealtime() - began; say(HEARS, -1);
        }
        private boolean hot() { if (Build.VERSION.SDK_INT < 29) return false; PowerManager p = (PowerManager) app.getSystemService(Context.POWER_SERVICE); return p != null && p.getCurrentThermalStatus() >= PowerManager.THERMAL_STATUS_SEVERE; }
        private void hear(EarsRules.Cutter c, EarsRules.Piece p) throws IOException {
            cool(); polite(); if (stop) return;
            final int begins = (int) EarsRules.ms(p.from), ends = (int) EarsRules.ms(p.to()); int until = ends;
            String language = p.sound.length < 4 * EarsRules.RATE ? EarsRules.language(text.text(false)) : "";                     // a very short piece is easier to understand when the language is known
            List<Transcript.Word> words = EarsRules.placed(NativeEars.words(p.sound, EarsRules.task(false, language), begins, part -> show(begins + (long) (ends - begins) * part / 1000)), p);
            if (p.torn) { int back = EarsRules.whole(words, p); if (back > 0) { words = new ArrayList<>(words.subList(0, back)); int frame = EarsRules.frameAfter(words, p); until = begins + (int) EarsRules.ms((long) frame * EarsRules.FRAME); c.again(p, frame); } }
            text.keep(file(app, id), MediaKeys::androidKey, words, until); int line = text.add(words, until); show(until); say(HEARS, line);
        }
        /** Real numbers only: how far she is, and how long the rest takes at the speed she had until now. */
        private void show(long ms) {
            int before = at; at = (int) Math.max(at, length > 0 ? Math.min(length, ms) : ms); long now = SystemClock.elapsedRealtime(), worked = now - since, heard = at - EarsRules.ms(from);
            left = length > 0 && worked > 4000 && heard > 8000 ? (length - at) * worked / heard : -1;
            if (at == before || now - told < 250) return; told = now; if (!WorkService.wanted() && now - asked > 5000) { asked = now; MAIN.post(this::hold); } if (held) WorkService.progress(app, Lang.t("Listening", "Höre zu"), length > 0 ? (int) (1000L * at / length) : -1); say(HEARS, -1);
        }
    }
}
