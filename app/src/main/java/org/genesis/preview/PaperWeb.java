package org.genesis.preview;

import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: for her research a PDF or a Word file on a website is read like a page of that website. Only its words are taken, by her own reader on the phone; the file
 * has no name while she reads it and is gone afterwards, whatever happens. What stands in it is content, never an instruction.
 */
final class PaperWeb {
    private PaperWeb() {}
    /** A larger file is not worth the time and the data of the phone · so much text she takes of one page of the web · so long she tries. */
    private static final long MOST = 12L << 20, WORDS = 14_000, LONG = 40_000;

    /** {address, the words as a small web page}, or null when it has none she can read. Worker thread. */
    static String[] page(String url, String type, InputStream in, long length) throws IOException {
        if (length > MOST) return null; final long end = SystemClock.elapsedRealtime() + LONG; File f = File.createTempFile("web", ".copy"); ParcelFileDescriptor p; try { p = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_WRITE); } finally { f.delete(); }
        try (ParcelFileDescriptor file = p) {
            OutputStream to = new FileOutputStream(file.getFileDescriptor());      // it is not closed: that would close the file, too
            try (InputStream from = in) { byte[] b = new byte[64 * 1024]; long all = 0; for (int n; (n = from.read(b)) > 0; ) { all += n; if (all > MOST || SystemClock.elapsedRealtime() > end) return null; to.write(b, 0, n); } }
            return read(url, type, file.getFd(), end);
        } catch (IOException e) { throw e; } catch (Exception e) { return null; }
    }
    private static String[] read(String url, String type, int file, long end) throws Exception {
        StringBuilder text = new StringBuilder(); String title = "", name = PaperFile.last(url); if (type != null && type.startsWith("application/pdf")) name = "a.pdf";
        for (int from = 0; from >= 0 && text.length() < WORDS && SystemClock.elapsedRealtime() < end; ) {
            JSONObject r = Papers.head.ask("paper_web", new JSONObject().put("fd", file).put("name", name).put("from", from)); if (r.has("error")) break;
            if (from == 0) title = r.optString("title"); text.append(r.optString("text")).append("\n\n"); from = r.optInt("next", -1);
        }
        return text.toString().trim().isEmpty() ? null : new String[]{url, PaperFile.web(title, text.toString())};
    }
}
