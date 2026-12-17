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

    static File dir(Context c) { File d = new File(c.getFilesDir(), StorageHome.SCREEN); if (!d.isDirectory()) d.mkdirs(); return d; }

    static int waiting(Context c) { String[] n = dir(c).list(); return n == null ? 0 : n.length; }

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

    /** Up to {@code limit} waiting notes, oldest first, with the files they came from. Damaged files are removed. */
    static synchronized JSONArray read(Context c, int limit, java.util.List<File> used) {
        JSONArray out = new JSONArray();
        File[] files = dir(c).listFiles((d, n) -> n.endsWith(".gscr"));
        if (files == null) return out;
        java.util.Arrays.sort(files, (a, b) -> a.getName().compareTo(b.getName()));
        for (File f : files) {
            if (out.length() >= limit) break;
            try {
                if (f.length() > 200000) throw new IOException();
                byte[] raw = new byte[(int) f.length()];
                try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.FileInputStream(f))) { in.readFully(raw); }
                int ivLen = raw.length > MAGIC.length ? raw[MAGIC.length] : 0;
                if (raw.length < MAGIC.length + 1 + 12 + 16 || ivLen < 12 || ivLen > 16) throw new IOException();
                for (int i = 0; i < MAGIC.length; i++) if (raw[i] != MAGIC[i]) throw new IOException();
                Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
                cipher.init(Cipher.DECRYPT_MODE, MediaKeys.androidKey(), new GCMParameterSpec(128, raw, MAGIC.length + 1, ivLen));
                cipher.updateAAD(MAGIC);
                byte[] plain = cipher.doFinal(raw, MAGIC.length + 1 + ivLen, raw.length - MAGIC.length - 1 - ivLen);
                out.put(new JSONObject(new String(plain, StandardCharsets.UTF_8))); used.add(f);
            } catch (Exception e) { f.delete(); }
        }
        return out;
    }

    static synchronized int clear(Context c) {
        int n = 0; File[] files = dir(c).listFiles();
        if (files != null) for (File f : files) if (f.delete()) n++;
        return n;
    }
}
