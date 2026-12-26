package org.genesis.preview;

import android.graphics.Bitmap;
import android.graphics.Matrix;
import android.media.ExifInterface;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Which side of a photo is up (Update 78). A camera stores the picture as its sensor saw it and only writes beside it how to
 * hold it; Android's decoder leaves the turning to the app. Without it a photo taken upright lies on its side: on the screen,
 * in every copy, and for her eyes, which then have to read lying letters.
 */
final class Upright {
    private Upright() {}
    interface Source { InputStream open() throws IOException; }

    /** 1 to 8 as the photo says; 1 (it is upright) also when it says nothing or cannot be read. */
    static int way(Source photo) {
        try (InputStream in = photo.open()) { int way = in == null ? 1 : new ExifInterface(in).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1); return way < 1 || way > 8 ? 1 : way; }
        catch (IOException | RuntimeException | OutOfMemoryError unknown) { return 1; }
    }
    static int way(byte[] photo) { return way(() -> new ByteArrayInputStream(photo)); }
    static int way(File photo) { return way(() -> new FileInputStream(photo)); }

    /** From five on it lies on its side: width and height change places. */
    static boolean lies(int way) { return way >= 5 && way <= 8; }

    /** The picture the right way up; {@code b} is freed when a new one was made. When the memory is short it stays as it is: a lying picture is better than none. */
    static Bitmap turn(Bitmap b, int way) {
        if (b == null || way < 2 || way > 8) return b;
        Matrix m = new Matrix(); m.setRotate(way == 3 || way == 4 ? 180 : way == 5 || way == 6 ? 90 : way > 6 ? 270 : 0);
        if (way == 2 || way == 4 || way == 5 || way == 7) m.postScale(-1, 1);       // a mirrored photo, as front cameras take them
        try { Bitmap up = Bitmap.createBitmap(b, 0, 0, b.getWidth(), b.getHeight(), m, true); if (up != b) b.recycle(); return up; } catch (OutOfMemoryError little) { return b; }
    }
}
