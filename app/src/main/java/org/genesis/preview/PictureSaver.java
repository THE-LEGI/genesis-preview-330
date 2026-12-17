package org.genesis.preview;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Update 36: puts a fetched picture, video or sound, byte for byte, into the phone's own collection (Pictures, Movies or Music, folder GENESIS). */
final class PictureSaver {
    private PictureSaver() {}
    static final class Saved { Uri uri; String where = ""; boolean card; }

    static Saved save(Context c, File source, String name, String mime) throws IOException {
        Saved out = new Saved();
        if (Build.VERSION.SDK_INT < 29) {
            // Older Android: GENESIS's own picture folder, no storage permission needed.
            File dir = c.getExternalFilesDir(folder(mime));
            if (dir == null || !(dir.isDirectory() || dir.mkdirs())) throw new IOException("No picture folder.");
            File target = new File(dir, name);
            try (InputStream in = new FileInputStream(source); OutputStream o = new FileOutputStream(target)) { copy(in, o); }
            out.where = target.getPath();
            return out;
        }
        ContentResolver r = c.getContentResolver();
        List<String> volumes = new ArrayList<>();
        // The owner's card first when it is chosen as GENESIS's home and mounted.
        if (StorageHome.wanted(c) && StorageHome.card(c) != null) try { for (String v : MediaStore.getExternalVolumeNames(c)) if (!MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(v)) volumes.add(v); } catch (RuntimeException ignored) {}
        volumes.add(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        IOException last = null;
        for (String volume : volumes) {
            Uri item = null;
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, folder(mime) + "/GENESIS");
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                item = r.insert(mime.startsWith("video/") ? MediaStore.Video.Media.getContentUri(volume) : mime.startsWith("audio/") ? MediaStore.Audio.Media.getContentUri(volume) : MediaStore.Images.Media.getContentUri(volume), v);
                if (item == null) throw new IOException("The picture collection refused the file.");
                try (InputStream in = new FileInputStream(source); OutputStream o = r.openOutputStream(item)) {
                    if (o == null) throw new IOException("The picture collection refused the file.");
                    copy(in, o);
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                r.update(item, done, null, null);
                out.uri = item;
                out.card = !MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(volume);
                out.where = folder(mime) + "/GENESIS/" + name;
                return out;
            } catch (IOException | RuntimeException e) {
                if (item != null) try { r.delete(item, null, null); } catch (RuntimeException ignored) {}
                last = e instanceof IOException ? (IOException) e : new IOException("The picture could not be saved.");
            }
        }
        throw last == null ? new IOException("The picture could not be saved.") : last;
    }

    /** Pictures, Movies or Music, by the real file type. */
    static String folder(String mime) { return mime.startsWith("video/") ? Environment.DIRECTORY_MOVIES : mime.startsWith("audio/") ? Environment.DIRECTORY_MUSIC : Environment.DIRECTORY_PICTURES; }

    private static void copy(InputStream in, OutputStream out) throws IOException { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n); }
}
