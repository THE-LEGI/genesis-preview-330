package org.genesis.preview;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/** Update 58: loads the piece pictures that ship inside the app and colours them for the chosen board. */
final class ChessArt {
    private ChessArt() {}
    static final int ORIGINAL = -1;
    private static final Map<Integer, Bitmap> READY = new HashMap<>();
    private static final Map<String, Bitmap> RAW = new HashMap<>();

    private static Bitmap raw(Context c, String path) {
        Bitmap b = RAW.get(path); if (b != null) return b;
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inScaled = false; o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        try (InputStream in = c.getAssets().open(path)) { b = BitmapFactory.decodeStream(in, null, o); } catch (java.io.IOException | RuntimeException e) { DiagLog.add("chess", "picture missing: " + path); }
        if (b != null) RAW.put(path, b);
        return b;
    }

    /** piece: ChessRules code, positive for the bright side. board: 0..11, or ORIGINAL for the colours as drawn. Null only if a picture is missing. */
    static synchronized Bitmap piece(Context c, int set, int board, int piece) {
        int key = (set << 16) | ((board + 1) << 8) | (piece + 8); Bitmap done = READY.get(key); if (done != null) return done;
        String base = "chess/" + ChessTint.SETS[set] + "/" + (piece > 0 ? 'l' : 'd') + " pnbrqk".charAt(Math.abs(piece));
        Bitmap src = raw(c, base + ".png"); if (src == null) return null;
        if (board == ORIGINAL) { READY.put(key, src); return src; }
        Bitmap mask = raw(c, base + "_m.png"); if (mask == null || mask.getWidth() != src.getWidth() || mask.getHeight() != src.getHeight()) { READY.put(key, src); return src; }
        int w = src.getWidth(), h = src.getHeight(); int[] px = new int[w * h], mk = new int[w * h];
        src.getPixels(px, 0, w, 0, 0, w, h); mask.getPixels(mk, 0, w, 0, 0, w, h);
        ChessTint.apply(px, mk, piece > 0, ChessTint.DARK[board]);
        Bitmap out = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888); READY.put(key, out); return out;
    }

    /** Coloured copies are dropped when the screen closes; the small originals stay for the next time. */
    static synchronized void forget() { READY.clear(); }
}
