package org.genesis.preview;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: Gen reads documents, on the phone itself: letters, bills, contracts, manuals. Her core reads page after page in the background; what she has read is
 * saved sealed after a moment, so nothing is lost and nothing is read twice. One document is read at a time. This class also draws the pages of the file.
 */
final class Papers {
    private Papers() {}

    /** Her core, the key of the phone and what draws the pages. A test puts made-up ones in their place. */
    static Head head = Head.PYTHON; static SealedRows.KeySource phone = MediaKeys::androidKey; static Drawer drawer = Papers::sheets;
    interface Drawer { Sheets open(Source s, String kind, String password) throws IOException; }
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** Handing a document to the core takes several calls that belong together. */
    private static final Object HAND = new Object();

    // ------------------------------------------------------------------------------------------ what was read before

    private static File home(Context c) { return new File(c.getFilesDir(), "papers"); }
    static File file(Context c, String id) { return new File(home(c), id + ".paper"); }
    static PaperFile kept(Context c, String id) { return PaperFile.load(file(c, id), phone); }
    /** Forgets what was read in this document. */
    static boolean forget(Context c, String id) { File f = file(c, id); return !f.exists() || f.delete(); }

    // ------------------------------------------------------------------------------------------ the document itself

    static final class Gone extends IOException { Gone(Throwable why) { super(Lang.t("The document is not there any more, or I am not allowed to open it.", "Das Dokument ist nicht mehr da, oder ich darf es nicht öffnen."), why); } }

    /** The file of a document, open and readable at any place. Some apps hand a document over only as a stream; that is written into a file of its own first and deleted again. */
    static final class Source implements Closeable {
        private static final long SMALL = 32L << 20, MOST = 1L << 30;
        private final ParcelFileDescriptor fd; private final File copy; final long size;
        private Source(ParcelFileDescriptor fd, File copy) { this.fd = fd; this.copy = copy; size = fd.getStatSize(); }

        /** Worker thread. */
        static Source open(Context c, Uri uri, File file) throws IOException {
            try {
                if (file != null) return new Source(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), null);
                ParcelFileDescriptor p = c.getContentResolver().openFileDescriptor(uri, "r"); if (p == null) throw new Gone(null); if (anywhere(p)) return new Source(p, null);
                try (InputStream in = new ParcelFileDescriptor.AutoCloseInputStream(p)) { return copy(c, in, size(c, uri)); }
            } catch (FileNotFoundException | SecurityException e) { throw new Gone(e); }
        }
        /** Only a real file can be read at any place; a pipe cannot. */
        private static boolean anywhere(ParcelFileDescriptor p) { try { Os.lseek(p.getFileDescriptor(), 0, OsConstants.SEEK_SET); return p.getStatSize() >= 0; } catch (ErrnoException e) { return false; } }
        private static long size(Context c, Uri uri) { try (AssetFileDescriptor f = c.getContentResolver().openAssetFileDescriptor(uri, "r")) { return f == null ? -1 : f.getLength(); } catch (IOException | RuntimeException e) { return -1; } }
        private static Source copy(Context c, InputStream in, long size) throws IOException {
            File card = size > SMALL ? StorageHome.card(c) : null, dir = new File(card != null ? card : c.getCacheDir(), "papers"); sweep(dir); if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new IOException("Cannot create the folder.");
            File f = new File(dir, UUID.randomUUID() + ".copy"); boolean good = false;
            try (OutputStream o = new FileOutputStream(f)) {
                byte[] b = new byte[64 * 1024]; long all = 0; for (int n; (n = in.read(b)) != -1; ) { all += n; if (all > MOST) throw new IOException(Lang.t("This file is too large to read.", "Diese Datei ist zu groß zum Lesen.")); o.write(b, 0, n); } good = true;
            } finally { if (!good) f.delete(); }
            return new Source(ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY), f);
        }
        /** Copies that stayed because the app was ended. */
        private static void sweep(File dir) { File[] old = dir.listFiles((d, n) -> n.endsWith(".copy")); if (old != null) for (File f : old) if (System.currentTimeMillis() - f.lastModified() > 24L * 3600 * 1000) f.delete(); }

        int number() { return fd.getFd(); }
        /** The same open file once more, for somebody who closes it. */
        ParcelFileDescriptor again() throws IOException { return fd.dup(); }
        /** The same for the reading, which goes on when the page is closed. A copy that is deleted meanwhile stays readable for it. */
        Source twin() throws IOException { return new Source(fd.dup(), null); }
        /** Everything, without moving the place where others read. */
        private byte[] all() throws IOException { byte[] b = new byte[(int) size]; int at = 0; try { for (int n; at < b.length && (n = Os.pread(fd.getFileDescriptor(), b, at, b.length - at, at)) > 0; ) at += n; } catch (ErrnoException e) { throw new IOException(e); } return at == b.length ? b : java.util.Arrays.copyOf(b, at); }
        /** The same document has the same number wherever it lies and whatever it is called: length and first quarter megabyte. */
        String id() throws IOException {
            MessageDigest d; try { d = MessageDigest.getInstance("SHA-256"); } catch (NoSuchAlgorithmException e) { throw new IOException(e); }
            byte[] b = new byte[16 * 1024]; long at = 0; try { for (int n; at < 256 * 1024 && (n = Os.pread(fd.getFileDescriptor(), b, 0, b.length, at)) > 0; at += n) d.update(b, 0, n); } catch (ErrnoException e) { throw new IOException(e); }
            d.update(Long.toString(size).getBytes(StandardCharsets.US_ASCII)); StringBuilder s = new StringBuilder(); byte[] sum = d.digest(); for (int i = 0; i < 16; i++) s.append(String.format("%02x", sum[i])); return s.toString();
        }
        @Override public void close() { try { fd.close(); } catch (IOException ignored) {} if (copy != null) copy.delete(); }
    }

    // ------------------------------------------------------------------------------------------ the pages as pictures

    /** Draws the pages of a document. Only one thread at a time may use it. */
    interface Sheets extends Closeable {
        int count();
        /** Height of a page for a width of 1. */
        float shape(int page) throws IOException;
        /** Draws a page. The matrix turns points of the page, which is 1000 wide, into points of the picture. */
        void draw(int page, Bitmap into, Matrix at) throws IOException;
        @Override void close();
    }

    /** The pictures of a document, or null when its kind has none (Word, a web page …). Worker thread. */
    private static Sheets sheets(Source s, String kind, String password) throws IOException {
        if ("pdf".equals(kind)) return new PdfSheets(s, password);
        if ("picture".equals(kind)) return new PhotoSheet(s);
        return null;
    }

    private static final class PdfSheets implements Sheets {
        private final PdfRenderer r;
        PdfSheets(Source s, String password) throws IOException {
            ParcelFileDescriptor own = s.again();
            try { r = password.isEmpty() || Build.VERSION.SDK_INT < 35 ? new PdfRenderer(own) : new PdfRenderer(own, new android.graphics.pdf.LoadParams.Builder().setPassword(password).build()); }
            catch (IOException | RuntimeException e) { try { own.close(); } catch (IOException ignored) {} throw e instanceof IOException ? (IOException) e : new IOException(e); }
        }
        @Override public int count() { return r.getPageCount(); }
        @Override public float shape(int page) throws IOException { try (PdfRenderer.Page p = r.openPage(page)) { return p.getHeight() / (float) Math.max(1, p.getWidth()); } catch (RuntimeException e) { throw new IOException(e); } }
        @Override public void draw(int page, Bitmap into, Matrix at) throws IOException {
            try (PdfRenderer.Page p = r.openPage(page)) { Matrix m = new Matrix(); m.setScale(1000f / Math.max(1, p.getWidth()), 1000f / Math.max(1, p.getWidth())); m.postConcat(at); p.render(into, null, m, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY); }
            catch (RuntimeException e) { throw new IOException(e); }
        }
        @Override public void close() { try { r.close(); } catch (RuntimeException ignored) {} }
    }
    /** A photo of a letter is a document of one page. */
    private static final class PhotoSheet implements Sheets {
        private static final int SIDE = 3200; private Bitmap b;
        PhotoSheet(Source s) throws IOException {
            if (s.size > VisionPolicy.MAX_FILE_BYTES) throw new IOException(Lang.t("The picture file is too large (24 MB at most).", "Die Bilddatei ist zu groß (höchstens 24 MB)."));
            b = photo(s.all(), SIDE); if (b == null) throw new IOException(Lang.t("This file is not a picture GENESIS can read.", "Diese Datei ist kein Bild, das GENESIS lesen kann."));
        }
        @Override public int count() { return 1; }
        @Override public float shape(int page) { return b.getHeight() / (float) b.getWidth(); }
        @Override public void draw(int page, Bitmap into, Matrix at) { Matrix m = new Matrix(); m.setScale(1000f / b.getWidth(), 1000f / b.getWidth()); m.postConcat(at); new Canvas(into).drawBitmap(b, m, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG)); }
        @Override public void close() {}
    }
    /** A photo, upright, with sides of at most this many points; null when it is no picture Android can read. */
    static Bitmap photo(byte[] raw, int side) {
        android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options(); o.inJustDecodeBounds = true; android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.length, o); if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        android.graphics.BitmapFactory.Options p = new android.graphics.BitmapFactory.Options(); p.inSampleSize = VisionPolicy.sample(o.outWidth, o.outHeight, side); return Upright.turn(android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.length, p), Upright.way(raw));
    }

    // ------------------------------------------------------------------------------------------ reading

    interface Watcher {
        /** Something is new. Main thread. */
        void read(Run r);
    }
    private static volatile Run now;
    /** The document that is being read right now, or null. */
    static Run running() { Run r = now; return r != null && r.busy() ? r : null; }

    /** So many pages that are only pictures are read without asking; more of them take a while, so the owner decides. */
    static final int FEW = 3;
    /** Begins to read, or goes on where she stopped. Another document that is being read ends; what was read of it is kept. Main thread. The source is closed at the end. @param look the owner wants the pages that are only pictures too, however many there are */
    static Run read(Context c, String id, Source from, String title, PaperFile before, String password, boolean look) {
        Run last = running(); if (last != null) last.stop(); Run r = new Run(c.getApplicationContext(), id, from, title, before, password, look, last); now = r; new Thread(r::work, "genesis-papers").start(); return r;
    }
    /** What her eyes see on a page. A test puts made-up ones in their place. */
    interface Eyes { boolean able(); boolean ready(Context c); void take(Context c) throws IOException; void halt(); void free(); boolean guest(); boolean hot(Context c); PaperPicture.Words read(Sheets from, int page, PaperEyes.Watch watch) throws IOException; }
    static Eyes eyes = new Eyes() {
        @Override public boolean able() { return NativeReader.available(); } @Override public boolean ready(Context c) { return PaperEyes.ready(c); } @Override public void take(Context c) throws IOException { PaperEyes.take(c); } @Override public void halt() { NativeReader.cancel(); } @Override public void free() { PaperEyes.free(); } @Override public boolean guest() { return PaperEyes.guest(); } @Override public boolean hot(Context c) { return PaperEyes.hot(c); }
        @Override public PaperPicture.Words read(Sheets from, int page, PaperEyes.Watch watch) throws IOException { return PaperEyes.read(from, page, watch); }
    };

    /** One document and what was read of it so far. */
    static final class Run {
        static final int OPENS = 0, READS = 1, STOPPED = 2, DONE = 3, FAILED = 4, LOCKED = 5, LOOKS = 6;
        final String id, title; private final Context app; private final Source from; private final String password; final boolean look; private Run before; volatile PaperFile paper;
        volatile int state = OPENS; volatile String error = ""; private volatile boolean stop, over, lacks;
        /** The parts of the pages in order, as far as they are read; a new list every time. They cover the first "shown" pages. */
        volatile List<PaperFile.Part> parts = Collections.emptyList(); volatile int shown;
        /** While her eyes read: the page they are at, 0 to 1000 of it, and how long all of them will still take (in milliseconds, -1 = not known yet). An answer goes first · the phone is too hot and gets a break. */
        volatile int at, part; volatile long left = -1; volatile boolean waits, rests; private long told; private boolean held;
        final List<Watcher> watchers = new CopyOnWriteArrayList<>();

        Run(Context app, String id, Source from, String title, PaperFile kept, String password, boolean look, Run before) { this.app = app; this.id = id; this.from = from; this.title = title; paper = kept; this.password = password; this.look = look; this.before = before; }
        boolean busy() { return state == OPENS || state == READS || state == LOOKS; }
        /** Ends the reading: after the page she is at, or at once while her eyes are at a page, because that would take too long. */
        void stop() { stop = true; if (state != LOOKS) return; eyes.halt(); synchronized (bell) { bell.notifyAll(); } }
        private final Object bell = new Object();
        /** Waits, but not when she shall stop. */
        private void pause(long ms) { synchronized (bell) { if (!stop) try { bell.wait(ms); } catch (InterruptedException e) { stop = true; } } }
        /** Android reports that the memory runs out. What was read is saved; the owner sees why she stopped. */
        void lacks() { if (state != LOOKS) return; lacks = true; stop(); }
        private void say(int state) { this.state = state; MAIN.post(() -> { for (Watcher w : watchers) w.read(this); }); }

        private void work() {
            int end = STOPPED; boolean open = false;
            try {
                for (Run b = before; b != null && !b.over; ) SystemClock.sleep(20); before = null;      // the one before writes its last page
                if (!stop && (paper == null || paper.next(0, PaperFile.NEW) >= 0)) {
                    JSONObject about = ask("paper_open", new JSONObject().put("id", id).put("fd", from.number()).put("name", title).put("password", password));
                    if (about.optBoolean("locked")) { error = ErrorsGerman.of(about.optString("text")); end = LOCKED; return; }
                    open = true; if (paper == null || paper.count != about.optInt("pages")) paper = new PaperFile(title, about);
                }
                if (!stop) { say(READS); if (pages() && (paper.next(0, PaperFile.PICTURE) < 0 || !look && paper.how(PaperFile.PICTURE) > FEW || !eyes.ready(app) || pictures())) end = DONE; }
            } catch (Stopped e) { end = STOPPED; } catch (Exception | OutOfMemoryError e) { if (!stop) { end = FAILED; error = said(e); } }
            finally {
                if (lacks && end == STOPPED) { end = FAILED; error = Lang.t("The phone is running out of memory, so I stopped. Close other apps and try again.", "Dem Handy geht der Speicher aus, deshalb habe ich aufgehört. Schließe andere Apps und versuch es noch einmal."); }
                try { if (paper != null) paper.keep(file(app, id), phone); } catch (IOException | RuntimeException e) { if (end == DONE) { end = FAILED; error = Lang.t("I could not save what I have read. Is there enough free space?", "Ich konnte nicht speichern, was ich gelesen habe. Ist noch genug Platz frei?"); } }
                if (open) try { ask("paper_close", new JSONObject().put("id", id)); } catch (Exception ignored) {} from.close(); over = true; MAIN.post(() -> { if (held && Ears.running() == null) WorkService.leave(app); }); say(end);
            }
        }
        /** Reads every page that is not read yet. True at the end of the document. */
        private boolean pages() throws Exception {
            long saved = SystemClock.elapsedRealtime(), told = saved, looked = saved; shown = 0;
            for (int n; (n = paper.next(0, PaperFile.NEW)) >= 0; ) {
                if (stop) return false; JSONObject page = ask("paper_page", new JSONObject().put("id", id).put("n", n)); if (!paper.put(page)) throw new IOException(Lang.t("This page could not be read.", "Diese Seite konnte nicht gelesen werden.")); long t = SystemClock.elapsedRealtime();
                if (t - saved > 1500) { paper.keep(file(app, id), phone); saved = t; }
                int read = paper.read(); if (t - looked > 1200 && read >= Math.max(4, 2 * shown) && read < paper.count) { order(this, read); looked = SystemClock.elapsedRealtime(); say(READS); told = looked; } else if (t - told > 250) { told = t; say(READS); }
            }
            order(this, paper.count); return !stop;
        }

        /** Her eyes read the pages that are only pictures, one after the other, a minute or more each. Every page is saved at once. A page they cannot read stays a picture; the others are read all the same. */
        private boolean pictures() throws Exception {
            say(LOOKS); MAIN.post(this::hold); Sheets s; try { s = drawer.open(from, paper.kind, password); } catch (IOException | RuntimeException e) { throw new IOException(Lang.t("I cannot look at the pages of this file.", "Die Seiten dieser Datei kann ich mir nicht ansehen."), e); } if (s == null) return true; boolean took = false; long worked = 0; int done = 0; IOException last = null;
            try {
                for (int n = -1; !stop && (n = paper.next(n + 1, PaperFile.PICTURE)) >= 0; ) {
                    at = n; part = 0; if (!room(took)) { took = false; if (stop) break; }
                    say(LOOKS); if (!took) { took = true; eyes.take(app); } final long began = SystemClock.elapsedRealtime(), before = worked; final int over = done, rest = paper.how(PaperFile.PICTURE); PaperPicture.Words got;
                    try { got = eyes.read(s, n, now -> look(now, over, rest, before, began)); } catch (IOException e) { last = e; continue; }
                    if (got == null) { n--; continue; }      // something went first: this page once more
                    JSONObject page = ask("paper_scan", new JSONObject().put("n", n).put("text", got.text)); page.put("sure", got.sure); if (!got.whole) page.put("late", true); if (!paper.put(page)) throw new IOException(Lang.t("This page could not be read.", "Diese Seite konnte nicht gelesen werden."));
                    paper.keep(file(app, id), phone); worked += SystemClock.elapsedRealtime() - began; done++; order(this, paper.count); say(LOOKS);
                }
                if (last != null && done == 0) throw last;
            } finally { if (took) eyes.free(); s.close(); left = -1; }
            return !stop;
        }
        /** The small notice keeps her reading when the owner leaves the app. Her ears may have used it meanwhile. */
        private void hold() { if (state == LOOKS && Ears.running() == null) held = WorkService.join(app, this::stop); }
        /** An answer in the chat goes first, and a phone that is too hot gets a break. False when the model had to leave the memory for that. */
        private boolean room(boolean took) {
            if (!eyes.guest() && !eyes.hot(app)) return true; if (took) eyes.free();
            while (!stop && ((waits = eyes.guest()) | (rests = !waits && eyes.hot(app)))) { say(LOOKS); pause(rests ? 30_000 : 500); } waits = rests = false; MAIN.post(this::hold); return false;
        }
        /** Real numbers only: how far she is with this page, and how long the rest takes at the speed she had until now. True when she shall stop. */
        private boolean look(int now, int over, int rest, long before, long began) {
            part = now; long t = SystemClock.elapsedRealtime(); if (over > 0 || now > 150) left = Math.round((before + t - began) / (over + now / 1000.0) * (rest - now / 1000.0));
            if (t - told > 300) { told = t; if (held) WorkService.progress(app, Lang.t("Reading", "Lese"), now); say(LOOKS); } return stop || eyes.guest();
        }
    }
    private static final class Stopped extends IOException {}
    /** An answer of the core; its errors become exceptions, in the language of the owner. */
    private static JSONObject ask(String command, JSONObject data) throws Exception {
        JSONObject r = head.ask(command, data); if (r.has("error")) throw new IOException(ErrorsGerman.of(r.optString("error"))); if (r.optBoolean("gone")) throw new Stopped(); return r;
    }
    static String said(Throwable e) { return e instanceof IOException && e.getMessage() != null && !(e instanceof Stopped) ? e.getMessage() : e instanceof OutOfMemoryError ? Lang.t("There is not enough free memory right now. Close other apps and try again.", "Gerade ist zu wenig Speicher frei. Schließe andere Apps und versuch es noch einmal.") : Lang.t("Reading did not work.", "Das Lesen hat nicht geklappt."); }

    // ------------------------------------------------------------------------------------------ handing it to the core

    private static final int LETTERS = 400_000, VIEW = 40;
    /** Gives the core the first pages of a document, so that she can put them in order and think about them. Worker thread. */
    static JSONObject give(PaperFile p, String id, int pages) throws Exception { return give(p, id, pages, false); }
    /** @param beside it is the second one of two that are compared; the first one stays */
    private static JSONObject give(PaperFile p, String id, int pages, boolean beside) throws Exception {
        synchronized (HAND) {
            JSONObject r = new JSONObject();
            for (int n = 0; n < pages; ) {
                JSONObject d = new JSONObject().put("id", id).put("title", PaperScreen.fileName(p.title)).put("unit", p.unit).put("copy", p.copy).put("beside", beside).put("first", n == 0); if (n == 0) { JSONArray names = new JSONArray(); for (int i = 0; i < p.count; i++) names.put(p.own(i)); d.put("names", names); }
                JSONArray some = new JSONArray(); for (int size = 0; n < pages && size < LETTERS; n++) { String s = p.page(n); if (s == null) s = "{\"parts\":[]}"; some.put(s); size += s.length(); } r = ask("paper_load", d.put("pages", some).put("more", n < pages));
            }
            return r;
        }
    }
    /** The pages in the order they are read, with their headings, lists and tables. */
    private static void order(Run r, int pages) throws Exception { List<PaperFile.Part> all = order(r.paper, r.id, pages); r.parts = all; r.shown = pages; }
    static List<PaperFile.Part> order(PaperFile p, String id, int pages) throws Exception {
        synchronized (HAND) {
            give(p, id, pages); List<PaperFile.Part> out = new ArrayList<>();
            for (int a = 0; a < pages; a += VIEW) { JSONArray some = ask("paper_view", new JSONObject().put("id", id).put("from", a).put("to", Math.min(pages, a + VIEW))).optJSONArray("pages"); if (some != null) for (int i = 0; i < some.length(); i++) { JSONObject o = some.getJSONObject(i); out.addAll(PaperFile.parts(o.getInt("n"), o.optJSONArray("parts"))); } }
            return out;
        }
    }
    interface Far { /** 0 to 1. False: stop. */ boolean on(double part); }
    /** What is different in two documents that were read. The core compares them in portions, so that nothing else has to wait. Worker thread. Null when it was stopped. */
    static JSONObject differ(PaperFile p, String id, PaperFile other, String otherId, Far far) throws Exception {
        JSONObject two = new JSONObject().put("id", id).put("other", otherId).put("seen", p.how(PaperFile.SEEN) + other.how(PaperFile.SEEN) > 0).put("left", p.how(PaperFile.PICTURE) + other.how(PaperFile.PICTURE));
        synchronized (HAND) { give(p, id, p.read()); give(other, otherId, other.read(), true); while (true) { JSONObject r = ask("paper_differ", two); if (r.optBoolean("done")) return r; if (!far.on(r.optDouble("far", 0))) return null; } }
    }
    /** The page is closed: the core forgets the document. */
    static void away(String id) { new Thread(() -> { try { head.ask("paper_close", new JSONObject().put("id", id).put("page", true)); } catch (Exception | LinkageError ignored) {} }, "genesis-papers-away").start(); }

    // ------------------------------------------------------------------------------------------ as a file of its own

    /** Asks the core for something about a document and hands it the document first when it does not have it (any more). */
    private static JSONObject about(PaperFile p, String id, String command, JSONObject data) throws Exception { synchronized (HAND) { try { return ask(command, data.put("id", id)); } catch (Stopped e) { give(p, id, p.read()); return ask(command, data); } } }
    /** The whole text. Worker thread. */
    static String text(PaperFile p, String id) throws Exception { return about(p, id, "paper_text", new JSONObject()).getString("text"); }
    /** The document as Word, Excel or text: the core writes it into a file of the app. The caller deletes it. Worker thread. */
    static File written(Context c, PaperFile p, String id, String kind) throws Exception {
        File dir = new File(c.getCacheDir(), "papers"); if (!dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new IOException("Cannot create the folder."); File f = new File(dir, UUID.randomUUID() + ".copy");
        try { about(p, id, "paper_save", new JSONObject().put("kind", kind).put("path", f.getAbsolutePath())); return f; } catch (Exception e) { f.delete(); throw e; }
    }
    /** Puts a file into the Download folder: on the memory card when there is one, otherwise on the phone. */
    static Uri save(Context c, File from, String name, String mime) throws IOException {
        if (Build.VERSION.SDK_INT < 29) { File dir = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS); if (dir == null || !(dir.isDirectory() || dir.mkdirs())) throw new IOException("No folder."); File f = new File(dir, name); try (InputStream in = new FileInputStream(from); OutputStream o = new FileOutputStream(f)) { pour(in, o); } return Uri.fromFile(f); }
        ContentResolver r = c.getContentResolver(); List<String> places = new ArrayList<>(); try { for (String v : MediaStore.getExternalVolumeNames(c)) if (!MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(v)) places.add(v); } catch (RuntimeException ignored) {} places.add(MediaStore.VOLUME_EXTERNAL_PRIMARY); IOException last = null;
        for (String place : places) {
            Uri item = null;
            try {
                ContentValues v = new ContentValues(); v.put(MediaStore.MediaColumns.DISPLAY_NAME, name); v.put(MediaStore.MediaColumns.MIME_TYPE, mime); v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/GENESIS"); v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                item = r.insert(MediaStore.Downloads.getContentUri(place), v); if (item == null) throw new IOException("Refused."); try (InputStream in = new FileInputStream(from); OutputStream o = r.openOutputStream(item)) { if (o == null) throw new IOException("Refused."); pour(in, o); }
                ContentValues done = new ContentValues(); done.put(MediaStore.MediaColumns.IS_PENDING, 0); r.update(item, done, null, null); return item;
            } catch (IOException | RuntimeException e) { if (item != null) try { r.delete(item, null, null); } catch (RuntimeException ignored) {} last = e instanceof IOException ? (IOException) e : new IOException(e); }
        }
        throw last == null ? new IOException("Refused.") : last;
    }
    private static void pour(InputStream in, OutputStream o) throws IOException { byte[] b = new byte[64 * 1024]; for (int n; (n = in.read(b)) != -1; ) o.write(b, 0, n); }
}
