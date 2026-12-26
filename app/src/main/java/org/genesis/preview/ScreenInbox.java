package org.genesis.preview;

import android.content.Context;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Update 34: screen notes wait here, encrypted with the phone key (Android Keystore, AES-256-GCM),
 * until the owner unlocks GENESIS. Then they move into the encrypted memory and the files are deleted.
 * Kept on the phone itself, never on the memory card.
 */
final class ScreenInbox {
    private ScreenInbox() {}
    private static final byte[] MAGIC = "GSCREEN1".getBytes(StandardCharsets.US_ASCII);
    static final int MAX_FILES = 2000;
    private static final SecureRandom RANDOM = new SecureRandom();

    /** The file itself is broken and can never be read again. Everything else (a locked key store, a full memory) may pass: then the file stays. */
    private static final class Damaged extends IOException { Damaged() { super("damaged"); } }

    /** Update 78: opens one sealed file. Only {@link Damaged} means that it may be deleted. */
    private static byte[] open(File f, long limit) throws Exception {
        if (f.length() > limit || f.length() < MAGIC.length + 1 + 12 + 16) throw new Damaged();
        byte[] raw = new byte[(int) f.length()];
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f))) { in.readFully(raw); }
        int ivLen = raw[MAGIC.length]; if (ivLen < 12 || ivLen > 16) throw new Damaged();
        for (int i = 0; i < MAGIC.length; i++) if (raw[i] != MAGIC[i]) throw new Damaged();
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, MediaKeys.androidKey(), new GCMParameterSpec(128, raw, MAGIC.length + 1, ivLen));
        cipher.updateAAD(MAGIC);
        try { return cipher.doFinal(raw, MAGIC.length + 1 + ivLen, raw.length - MAGIC.length - 1 - ivLen); }
        catch (javax.crypto.AEADBadTagException broken) { throw new Damaged(); }
    }
    private static JSONObject json(byte[] b, int from, int length) throws IOException {
        try { return new JSONObject(new String(b, from, length, StandardCharsets.UTF_8)); } catch (org.json.JSONException broken) { throw new Damaged(); }
    }
    /** The waiting files of one kind, oldest first. */
    private static File[] files(Context c, String kind) {
        File[] files = dir(c).listFiles((d, n) -> n.endsWith(kind)); if (files == null) return new File[0];
        java.util.Arrays.sort(files, (a, b) -> a.getName().compareTo(b.getName())); return files;
    }

    static File dir(Context c) { File d = new File(c.getFilesDir(), StorageHome.SCREEN); if (!d.isDirectory()) d.mkdirs(); return d; }

    static int waiting(Context c) { String[] n = dir(c).list((d, x) -> x.endsWith(".gscr")); return n == null ? 0 : n.length; }

    // ---- Update 35: screen pictures wait here too (small JPEG files, same encryption) until the owner lets GENESIS look at them.
    static final int MAX_PICTURES = 40, MAX_PICTURE_BYTES = 600000;

    static int waitingPictures(Context c) { String[] n = dir(c).list((d, x) -> x.endsWith(".gpic")); return n == null ? 0 : n.length; }

    static final class Picture { String app; long time; byte[] jpeg; File file; }

    static synchronized boolean addPicture(Context c, String app, long seconds, byte[] jpeg) {
        try {
            if (jpeg == null || jpeg.length < 500 || jpeg.length > MAX_PICTURE_BYTES || waitingPictures(c) >= MAX_PICTURES) return false;
            byte[] head = new JSONObject().put("app", app).put("time", seconds).toString().getBytes(StandardCharsets.UTF_8);
            byte[] plain = new byte[2 + head.length + jpeg.length];
            plain[0] = (byte) (head.length >> 8); plain[1] = (byte) head.length;
            System.arraycopy(head, 0, plain, 2, head.length); System.arraycopy(jpeg, 0, plain, 2 + head.length, jpeg.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, MediaKeys.androidKey());
            cipher.updateAAD(MAGIC);
            byte[] iv = cipher.getIV(), sealed = cipher.doFinal(plain);
            byte[] r = new byte[4]; RANDOM.nextBytes(r);
            File d = dir(c), tmp = new File(d, "p-" + System.currentTimeMillis() + "-" + ModelStore.hex(r) + ".tmp"), dst = new File(d, tmp.getName().replace(".tmp", ".gpic"));
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) { o.write(MAGIC); o.write(iv.length); o.write(iv); o.write(sealed); }
            return tmp.renameTo(dst) || !tmp.delete();
        } catch (Exception e) { return false; }
    }

    /** The oldest waiting screen picture that is not in {@code skip}, or null. A damaged file is removed; one that cannot be opened right now stays
     *  and is added to {@code skip}, so the caller goes on with the next one. The caller deletes {@code file} when done. */
    static synchronized Picture nextPicture(Context c, java.util.Set<String> skip) {
        for (File f : files(c, ".gpic")) {
            if (skip.contains(f.getName())) continue;
            try {
                byte[] plain = open(f, MAX_PICTURE_BYTES + 4096); int head = plain.length < 2 ? 0 : ((plain[0] & 255) << 8) | (plain[1] & 255);
                if (head <= 0 || 2 + head >= plain.length) throw new Damaged();
                JSONObject meta = json(plain, 2, head);
                Picture p = new Picture(); p.app = meta.optString("app"); p.time = meta.optLong("time"); p.file = f;
                p.jpeg = java.util.Arrays.copyOfRange(plain, 2 + head, plain.length);
                return p;
            } catch (Damaged broken) { f.delete(); }
            catch (Exception | OutOfMemoryError later) { skip.add(f.getName()); DiagLog.add("screen", "picture not readable now: " + later.getClass().getSimpleName()); }
        }
        return null;
    }
    static Picture nextPicture(Context c) { return nextPicture(c, new java.util.HashSet<>()); }

    static synchronized int clearPictures(Context c) {
        int n = 0; File[] files = dir(c).listFiles((d, x) -> x.endsWith(".gpic"));
        if (files != null) for (File f : files) if (f.delete()) n++;
        return n;
    }

    /** Adds one note. Silently skipped when the inbox is full, so it can never fill the phone. */
    static synchronized boolean add(Context c, String app, long seconds, String text) {
        try {
            File d = dir(c);
            String[] names = d.list();
            if (names != null && names.length >= MAX_FILES) return false;
            byte[] plain = new JSONObject().put("app", app).put("time", seconds).put("text", text).toString().getBytes(StandardCharsets.UTF_8);
            SecretKey key = MediaKeys.androidKey();
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE, key);
            cipher.updateAAD(MAGIC);
            byte[] iv = cipher.getIV(), sealed = cipher.doFinal(plain);
            byte[] out = new byte[MAGIC.length + 1 + iv.length + sealed.length];
            System.arraycopy(MAGIC, 0, out, 0, MAGIC.length); out[MAGIC.length] = (byte) iv.length;
            System.arraycopy(iv, 0, out, MAGIC.length + 1, iv.length); System.arraycopy(sealed, 0, out, MAGIC.length + 1 + iv.length, sealed.length);
            byte[] r = new byte[4]; RANDOM.nextBytes(r);
            File tmp = new File(d, "n-" + System.currentTimeMillis() + "-" + ModelStore.hex(r) + ".tmp"), dst = new File(d, tmp.getName().replace(".tmp", ".gscr"));
            try (java.io.FileOutputStream o = new java.io.FileOutputStream(tmp)) { o.write(out); }
            return tmp.renameTo(dst) || !tmp.delete();
        } catch (Exception e) { return false; }
    }

    /** Up to {@code limit} waiting notes, oldest first, with the files they came from. Damaged files are removed; when the key store does not answer, the notes wait for the next time. */
    static synchronized JSONArray read(Context c, int limit, java.util.List<File> used) {
        JSONArray out = new JSONArray(); int trouble = 0; long hourAgo = System.currentTimeMillis() - 3600000L;
        for (File half : files(c, ".tmp")) if (half.lastModified() < hourAgo) half.delete();      // left behind when the app was ended while writing
        for (File f : files(c, ".gscr")) {
            if (out.length() >= limit || trouble >= 3) break;
            try { byte[] plain = open(f, 200000); out.put(json(plain, 0, plain.length)); used.add(f); }
            catch (Damaged broken) { f.delete(); }
            catch (Exception | OutOfMemoryError later) { trouble++; DiagLog.add("screen", "note not readable now: " + later.getClass().getSimpleName()); }
        }
        return out;
    }

    static synchronized int clear(Context c) {
        int n = 0; File[] files = dir(c).listFiles();
        if (files != null) for (File f : files) if (f.delete()) n++;
        return n;
    }
}
