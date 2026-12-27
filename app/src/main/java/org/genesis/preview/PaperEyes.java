package org.genesis.preview;

import android.app.ActivityManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Update 78: Gen reads pages that are only pictures: a scan, a letter that was photographed. Her reading glasses, a small model for this one thing, write down what stands
 * there, on the phone itself; they stay loaded for all pages of a document and leave the memory afterwards. An answer in the chat goes first: she stops in the middle of a
 * page then and goes on later.
 */
final class PaperEyes {
    private PaperEyes() {}

    // ------------------------------------------------------------------------------------------ the reading model

    /** How the model wants to be asked for the text of a page (its makers say so), and the step in which it looks at a picture. */
    private static final String BEFORE = "[gMASK]<sop><|user|>\n", AFTER = "Text Recognition:<|assistant|>\n"; private static final int CELL = 28;
    /** How tall an "n" is in the picture she looks at · how many steps a piece of a page, a whole page may have · how many word pieces a piece may have. */
    private static final int LETTER = 9, PIECE = 640, PAGE = 2600, WORDS = 1600, SECONDS = 900;

    static boolean ready(Context c) { return NativeReader.available() && new ImageModels(StudioService.modelDir(c)).installed(ImageCatalog.reader()); }
    static String missing() { return Lang.t("To read pages that are only pictures I need my reading glasses. Load them under Settings → Plugins → Reading glasses.", "Um Seiten zu lesen, die nur Bilder sind, brauche ich meine Lesebrille. Lade sie unter Einstellungen → Plugins → Lesebrille."); }

    /** What the reading model needs in the memory while it works, and what the phone needs besides. */
    private static final long NEED = 2000L * 1024 * 1024, SPARE = 500L * 1024 * 1024;
    private static final Object MODEL = new Object(); private static String loaded = ""; private static volatile boolean works; private static volatile int guests;

    /** Loads the reading model unless it is there already. free() ends it. Worker thread; it takes some seconds. */
    static void take(Context c) throws IOException {
        synchronized (MODEL) {
            works = true; if (!ready(c)) throw new IOException(missing()); ImageModels m = new ImageModels(StudioService.modelDir(c)); ImageCatalog.Pack p = ImageCatalog.reader();
            String text = m.file(p.file(ImageCatalog.VISION)).getAbsolutePath(), projector = m.file(p.file(ImageCatalog.PROJECTOR)).getAbsolutePath(); if (text.equals(loaded)) return;
            SelfWork.handOver(20_000);      // what the owner wants goes before her own work
            if (free(c) < NEED + SPARE) NativeChat.release();      // the chat model loads again with the next message
            if (free(c) < NEED) throw new IOException(Lang.t("There is not enough free memory right now. Close other apps and try again.", "Gerade ist zu wenig Speicher frei. Schließe andere Apps und versuch es noch einmal."));
            try { NativeReader.resetCancel(); NativeReader.load(text, projector, ImageEngine.threads(), PIECE + PIECE / 4, WORDS); } catch (IllegalStateException e) { throw new IOException(ErrorsGerman.of(e.getMessage())); } loaded = text;
        }
    }
    /** The reading is over, or something else goes first: the model leaves the memory. */
    static void free() { synchronized (MODEL) { if (!loaded.isEmpty()) { loaded = ""; NativeReader.release(); } works = false; } }
    private static long free(Context c) { ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo(); ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(m); return m.availMem; }

    /** An answer goes first: she stops reading within a moment and makes room. Worker thread, before the chat model is loaded. Every aside() needs one back(). */
    static void aside() {
        synchronized (PaperEyes.class) { guests++; } if (!works) return; NativeReader.cancel();
        for (long end = SystemClock.elapsedRealtime() + 30_000; works && SystemClock.elapsedRealtime() < end; ) SystemClock.sleep(50);
    }
    static void back() { synchronized (PaperEyes.class) { guests = Math.max(0, guests - 1); } }
    /** Android reports that the memory runs out: she stops, the pages she has read are saved. */
    static void rest() { Papers.Run r = Papers.running(); if (r != null) r.lacks(); }
    /** Must she make room? Her ears need the memory and the processor as well, and so does a picture she is making. */
    static boolean guest() { return guests > 0 || Ears.running() != null || StudioService.JOBS.making() != null; }
    /** When Android calls the phone too hot she takes a break. */
    static boolean hot(Context c) { if (Build.VERSION.SDK_INT < 29) return false; PowerManager p = (PowerManager) c.getSystemService(Context.POWER_SERVICE); return p != null && p.getCurrentThermalStatus() >= PowerManager.THERMAL_STATUS_SEVERE; }

    // ------------------------------------------------------------------------------------------ a page

    interface Watch {
        /** 0 to 1000 of this page. True when she shall stop. Worker thread, several times a second. */
        boolean at(int part);
    }

    /** Reads a page; null when she was stopped in the middle. Worker thread, after take(); it takes a minute or more. */
    static PaperPicture.Words read(Papers.Sheets from, int page, Watch watch) throws IOException {
        List<PaperPicture.Piece> pieces = pieces(from, page); long size = 1, done = 0; for (PaperPicture.Piece p : pieces) size += (long) p.w * p.h;
        List<PaperPicture.Words> all = new ArrayList<>(); NativeReader.resetCancel();
        for (PaperPicture.Piece p : pieces) {
            final long before = done, mine = (long) p.w * p.h, sum = size; final boolean[] stop = {watch.at((int) (1000 * before / sum))}; if (stop[0]) return null;
            byte[] rgb = draw(from, page, p);
            try { all.add(NativeReader.page(rgb, p.w, p.h, BEFORE, AFTER, SECONDS, part -> { if (!stop[0] && watch.at((int) ((1000 * before + mine * part) / sum))) { stop[0] = true; NativeReader.cancel(); } })); }
            catch (IllegalStateException e) { if (stop[0] || watch.at((int) (1000 * before / sum))) return null; throw new IOException(ErrorsGerman.of(e.getMessage())); }
            if (stop[0]) return null; done += mine;
        }
        return PaperPicture.Words.of(all);
    }
    /** Where the writing stands on this page, and how it is cut into pieces she can see well. */
    private static List<PaperPicture.Piece> pieces(Papers.Sheets from, int page) throws IOException {
        int w = PaperPicture.WIDE, h = Math.max(1, Math.min(4 * w, Math.round(w * from.shape(page)))); Bitmap b = Bitmap.createBitmap(2 * w, 2 * h, Bitmap.Config.ARGB_8888); int[] argb = new int[4 * w * h];
        try { b.eraseColor(Color.WHITE); Matrix m = new Matrix(); m.setScale(2 * w / 1000f, 2 * w / 1000f); from.draw(page, b, m); b.getPixels(argb, 0, 2 * w, 0, 0, 2 * w, 2 * h); } finally { b.recycle(); }
        return PaperPicture.pieces(PaperPicture.grey(PaperPicture.half(argb, 2 * w, 2 * h)), w, h, LETTER, CELL, PIECE, PAGE);
    }
    /** A piece as she sees it. It is drawn twice as large and made smaller by taking the middle, so that thin strokes stay whole. */
    private static byte[] draw(Papers.Sheets from, int page, PaperPicture.Piece p) throws IOException {
        Bitmap b = Bitmap.createBitmap(2 * p.w, 2 * p.h, Bitmap.Config.ARGB_8888); int[] argb = new int[4 * p.w * p.h]; float k = 1000f / PaperPicture.WIDE;      // the page is 1000 wide for the one who draws, the small picture WIDE
        try { b.eraseColor(Color.WHITE); Matrix m = new Matrix(); m.setValues(new float[]{(float) p.a / k, (float) p.c / k, (float) p.e, (float) p.b / k, (float) p.d / k, (float) p.f, 0, 0, 1}); m.postScale(2, 2); from.draw(page, b, m); b.getPixels(argb, 0, 2 * p.w, 0, 0, 2 * p.w, 2 * p.h); } finally { b.recycle(); }
        byte[] rgb = PaperPicture.half(argb, 2 * p.w, 2 * p.h); PaperPicture.lighter(rgb, p.light); PaperPicture.rims(rgb, p); return rgb;
    }
}
