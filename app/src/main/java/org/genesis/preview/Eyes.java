package org.genesis.preview;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Picture understanding on the phone (Update 35). Finds the installed vision pack, prepares a picture and asks the
 * model about it. The chat model is released first so both never sit in memory together. Nothing leaves the device.
 */
final class Eyes {
    private Eyes() {}

    /** The installed vision pack, best first; null when none is installed. */
    static ImageCatalog.Pack installed(Context c) {
        ImageModels models = new ImageModels(StudioService.modelDir(c));
        for (ImageCatalog.Pack p : ImageCatalog.eyes()) if (models.installed(p)) return p;
        return null;
    }

    static boolean ready(Context c) { return NativeVision.available() && installed(c) != null; }

    static byte[] read(Context c, Uri uri) throws IOException {
        try (InputStream in = c.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException(Lang.t("The picture could not be opened.", "Das Bild konnte nicht geöffnet werden."));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[64 * 1024];
            for (int n; (n = in.read(buf)) != -1; ) {
                if (out.size() + n > VisionPolicy.MAX_FILE_BYTES) throw new IOException(Lang.t("The picture file is too large (24 MB at most).", "Die Bilddatei ist zu groß (höchstens 24 MB)."));
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }

    /** Decodes a picture file at a reduced size and turns a photo upright (she cannot read lying letters); null when it is not a picture Android can read. */
    static Bitmap decode(byte[] file) {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(file, 0, file.length, bounds);
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inSampleSize = VisionPolicy.sample(bounds.outWidth, bounds.outHeight, VisionPolicy.MAX_SIDE);
        o.inPreferredConfig = Bitmap.Config.ARGB_8888;
        return Upright.turn(BitmapFactory.decodeByteArray(file, 0, file.length, o), Upright.way(file));
    }

    /** Looks at the picture and answers. Runs on the calling (worker) thread and can take minutes. */
    static String look(Context c, Bitmap picture, String question, boolean brief, NativeVision.Progress progress) throws IOException {
        ImageCatalog.Pack pack = installed(c);
        if (pack == null || !NativeVision.available())
            throw new IOException(Lang.t("I need my eyes first. Load them under Settings → Plugins → Eyes.", "Ich brauche zuerst meine Augen. Lade sie unter Einstellungen → Plugins → Augen."));
        if (picture == null) throw new IOException(Lang.t("I cannot read this file as a picture.", "Ich kann diese Datei nicht als Bild lesen."));
        int[] size = VisionPolicy.fit(picture.getWidth(), picture.getHeight(), VisionPolicy.MAX_SIDE);
        Bitmap scaled = size[0] == picture.getWidth() && size[1] == picture.getHeight() ? picture : Bitmap.createScaledBitmap(picture, size[0], size[1], true);
        int[] pixels = new int[size[0] * size[1]];
        scaled.getPixels(pixels, 0, size[0], 0, 0, size[0], size[1]);
        if (scaled != picture) scaled.recycle();
        byte[] rgb = VisionPolicy.rgb(pixels);
        ImageModels models = new ImageModels(StudioService.modelDir(c));
        android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
        ((android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(info);
        PaperEyes.aside(); SelfWork.handOver(20_000); NativeChat.release();                  // her own step ends first; both models together are too much for the phone
        try {
            return VisionPolicy.clean(NativeVision.describe(models.file(pack.file(ImageCatalog.VISION)).getAbsolutePath(),
                models.file(pack.file(ImageCatalog.PROJECTOR)).getAbsolutePath(), rgb, size[0], size[1], question, ImageEngine.threads(),
                VisionPolicy.answerTokens(brief), VisionPolicy.SECONDS, VisionPolicy.imageTokens(info.totalMem / (1024 * 1024)), progress));
        } catch (IllegalStateException e) {
            throw new IOException(e.getMessage() == null ? "Picture understanding failed." : e.getMessage());
        } finally { PaperEyes.back(); }
    }

    static String modelName(Context c) { ImageCatalog.Pack p = installed(c); return p == null ? "" : p.label.replace("Eyes: ", "") + " (picture)"; }
}
