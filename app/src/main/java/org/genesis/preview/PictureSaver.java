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

    static Saved save(Context c, File source, String name, String mime) throws IOException { return save(c, source, name, mime, ""); }

    /** The same, sorted by where it came from: Pictures/GENESIS/Web/example.org, …/GIFs/example.org, Movies/…, Music/…. */
    static Saved save(Context c, File source, String name, String mime, String pageUrl) throws IOException {
        Saved out = new Saved();
        final String place = place(mime, pageUrl);
        if (Build.VERSION.SDK_INT < 29) {
            // Older Android: GENESIS's own picture folder, no storage permission needed.
            File dir = c.getExternalFilesDir(place);
            if (dir == null || !(dir.isDirectory() || dir.mkdirs())) throw new IOException("No picture folder.");
            File target = new File(dir, name);
            try (InputStream in = new FileInputStream(source); OutputStream o = new FileOutputStream(target)) { copy(in, o); }
            out.where = target.getPath();
            return out;
        }
        ContentResolver r = c.getContentResolver();
        List<String> volumes = new ArrayList<>();
        // The owner's card first when it is chosen as GENESIS's home and mounted.
        // Downloads always go to the memory card when one is in the phone; the phone itself is the fallback.
        try { for (String v : MediaStore.getExternalVolumeNames(c)) if (!MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(v)) volumes.add(v); } catch (RuntimeException ignored) {}
        volumes.add(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        IOException last = null;
        for (String volume : volumes) {
            Uri item = null;
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, place);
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
                out.where = place + "/" + name;
                return out;
            } catch (IOException | RuntimeException e) {
                if (item != null) try { r.delete(item, null, null); } catch (RuntimeException ignored) {}
                last = e instanceof IOException ? (IOException) e : new IOException("The picture could not be saved.");
            }
        }
        throw last == null ? new IOException("The picture could not be saved.") : last;
    }

    /** Pictures, Movies or Music, by the real file type. Update 78: a document from a website goes to the Download folder. */
    static String folder(String mime) { return mime.startsWith("video/") ? Environment.DIRECTORY_MOVIES : mime.startsWith("audio/") ? Environment.DIRECTORY_MUSIC : ViewerRules.documentEnding(mime).isEmpty() ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_DOWNLOADS; }

    /** Update 40: a file that is written straight into the collection while it downloads, without a second copy on the phone. */
    static final class Pending {
        OutputStream out; Saved saved = new Saved();
        private ContentResolver resolver; private Uri item; private File file;
        /** Makes the finished file visible. */
        void commit() throws IOException {
            try { out.close(); } catch (IOException e) { abort(); throw e; }
            if (item != null) { ContentValues done = new ContentValues(); done.put(MediaStore.MediaColumns.IS_PENDING, 0); resolver.update(item, done, null, null); }
        }
        /** Removes what was written so far. */
        void abort() {
            try { if (out != null) out.close(); } catch (IOException ignored) {}
            try { if (item != null) resolver.delete(item, null, null); } catch (RuntimeException ignored) {}
            if (file != null) file.delete();
        }
    }

    static Pending begin(Context c, String name, String mime, String pageUrl) throws IOException { return begin(c, name, mime, pageUrl, -1); }
    /** Free bytes on a storage place of the phone, or -1 when Android does not tell. */
    static long free(Context c, String volume) {
        if (Build.VERSION.SDK_INT < 30) return -1;
        try {
            android.os.storage.StorageManager sm = (android.os.storage.StorageManager) c.getSystemService(Context.STORAGE_SERVICE);
            for (File dir : c.getExternalFilesDirs(null)) {
                if (dir == null) continue;
                android.os.storage.StorageVolume v = sm.getStorageVolume(dir);
                if (v != null && volume.equalsIgnoreCase(String.valueOf(v.getMediaStoreVolumeName()))) return dir.getUsableSpace();
            }
        } catch (RuntimeException ignored) {}
        return -1;
    }
    /** Update 46: need = size of the file when the website tells it. A memory card without room for it is passed over and the phone is used. */
    static Pending begin(Context c, String name, String mime, String pageUrl, long need) throws IOException {
        Pending p = new Pending();
        final String place = place(mime, pageUrl);
        if (Build.VERSION.SDK_INT < 29) {
            File dir = c.getExternalFilesDir(place);
            if (dir == null || !(dir.isDirectory() || dir.mkdirs())) throw new IOException("No folder for the file.");
            p.file = new File(dir, name); p.out = new FileOutputStream(p.file); p.saved.where = p.file.getPath();
            return p;
        }
        p.resolver = c.getContentResolver();
        List<String> volumes = new ArrayList<>();
        try { for (String v : MediaStore.getExternalVolumeNames(c)) if (!MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(v)) volumes.add(v); } catch (RuntimeException ignored) {}
        volumes.add(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        IOException last = null;
        for (String volume : volumes) {
            Uri item = null;
            if (!MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(volume) && !ViewerRules.fits(need, free(c, volume))) { last = new IOException("The memory card has too little room for this file."); continue; }
            try {
                ContentValues v = new ContentValues();
                v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
                v.put(MediaStore.MediaColumns.MIME_TYPE, mime);
                v.put(MediaStore.MediaColumns.RELATIVE_PATH, place);
                v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                item = p.resolver.insert(mime.startsWith("video/") ? MediaStore.Video.Media.getContentUri(volume) : mime.startsWith("audio/") ? MediaStore.Audio.Media.getContentUri(volume) : ViewerRules.documentEnding(mime).isEmpty() ? MediaStore.Images.Media.getContentUri(volume) : MediaStore.Downloads.getContentUri(volume), v);
                if (item == null) throw new IOException("The collection refused the file.");
                OutputStream o = p.resolver.openOutputStream(item);
                if (o == null) throw new IOException("The collection refused the file.");
                p.out = o; p.item = item; p.saved.uri = item; p.saved.card = !MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(volume); p.saved.where = place + "/" + name;
                return p;
            } catch (IOException | RuntimeException e) {
                if (item != null) try { p.resolver.delete(item, null, null); } catch (RuntimeException ignored) {}
                last = e instanceof IOException ? (IOException) e : new IOException("The file could not be saved: " + e.getMessage());
            }
        }
        throw last == null ? new IOException("The file could not be saved.") : last;
    }

    /** Folder inside the collection: kind of file, then the website it came from. */
    static String place(String mime, String pageUrl) {
        String site = site(pageUrl);
        return folder(mime) + "/GENESIS/" + ("image/gif".equals(mime) ? "GIFs" : "Web") + (site.isEmpty() ? "" : "/" + site);
    }

    /** Host name of the page as a safe folder name ("www." removed); empty when there is none. */
    static String site(String pageUrl) {
        if (pageUrl == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^https://([A-Za-z0-9.-]{1,120})(?::\\d+)?(?:[/?#]|$)").matcher(pageUrl.trim());
        if (!m.find()) return "";
        String host = m.group(1).toLowerCase(java.util.Locale.ROOT).replaceAll("^www\\.", "").replaceAll("\\.{2,}", ".").replaceAll("^[.-]+|[.-]+$", "");
        return host.length() > 60 ? host.substring(0, 60) : host;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException { byte[] b = new byte[65536]; int n; while ((n = in.read(b)) > 0) out.write(b, 0, n); }
}
