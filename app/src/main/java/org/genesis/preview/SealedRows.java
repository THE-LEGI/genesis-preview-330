package org.genesis.preview;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.List;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Update 78: a private file that only grows: rows of text, each sealed by itself (AES-256-GCM). The key of the phone opens the small key of this one file,
 * and that key opens the rows. The number of a row is part of its seal, so no row can be exchanged, moved or left out in the middle. What stands there is
 * never written again, so a full memory or an empty battery can cost only the last rows. Pure Java, so it can be tested on a computer. One thread writes.
 */
final class SealedRows {
    interface KeySource { SecretKey key() throws IOException; }
    interface Reader { /** False: this file is of no use, stop here. */ boolean row(int number, String text); }

    private static final int MOST_ROW = 16 << 20, SIGN = 12, SEAL = 16;            // bytes of a row at most · of the number that is used once · of the seal
    static final long MOST = 256L << 20;
    private final byte[] magic; private final File file; private SecretKey key; private long end; private int count;      // key of this file · where its last complete row ends · how many rows it has

    /** @param magic eight letters that tell what kind of file this is */
    SealedRows(File file, String magic) { this.file = file; this.magic = magic.getBytes(StandardCharsets.US_ASCII); }
    int count() { return count; }

    private static byte[] seal(SecretKey k, byte[] plain, String place) throws IOException {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, k); c.updateAAD(place.getBytes(StandardCharsets.US_ASCII)); byte[] iv = c.getIV(), body = c.doFinal(plain);
            if (iv == null || iv.length != SIGN) throw new IOException("Unexpected IV."); return ByteBuffer.allocate(4 + SIGN + body.length).putInt(body.length).put(iv).put(body).array();
        } catch (GeneralSecurityException e) { throw new IOException("Encryption failed."); }
    }
    private static byte[] unseal(SecretKey k, DataInputStream in, String place) throws IOException {
        int n = in.readInt(); if (n < SEAL || n > MOST_ROW) throw new IOException("Damaged."); byte[] iv = new byte[SIGN], body = new byte[n]; in.readFully(iv); in.readFully(body);
        try { Cipher c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.DECRYPT_MODE, k, new GCMParameterSpec(8 * SEAL, iv)); c.updateAAD(place.getBytes(StandardCharsets.US_ASCII)); return c.doFinal(body); }
        catch (GeneralSecurityException e) { throw new IOException("Damaged."); }
    }

    /**
     * Adds rows at the end and makes sure they are really on the disk. The first call begins the file anew, unless it was read before.
     * @param phone the key of the phone, asked for only when the file is new
     */
    void add(KeySource phone, List<String> rows) throws IOException {
        if (rows.isEmpty()) return; File dir = file.getParentFile(); if (dir != null && !dir.isDirectory() && !dir.mkdirs() && !dir.isDirectory()) throw new IOException("Cannot create the folder.");
        try (RandomAccessFile o = new RandomAccessFile(file, "rw")) {
            if (key == null) { byte[] own = new byte[32]; new SecureRandom().nextBytes(own); byte[] first = seal(phone.key(), own, "key"); key = new SecretKeySpec(own, "AES"); o.setLength(0); o.write(magic); o.write(first); end = o.getFilePointer(); count = 0; }
            long at = end; int n = count; o.setLength(at); o.seek(at);
            for (String r : rows) { byte[] b = r.getBytes(StandardCharsets.UTF_8); if (b.length > MOST_ROW - SEAL) throw new IOException("A row is too long."); o.write(seal(key, b, "row " + n)); at = o.getFilePointer(); n++; }
            o.getFD().sync(); end = at; count = n;                                 // only now they count; after an error the next rows are written over what is there
        }
    }

    /** Reads what is there. False when there is no such file or it cannot be opened. Rows at the end that were not written completely are left out. */
    boolean read(KeySource phone, Reader each) {
        if (!file.isFile() || file.length() > MOST) return false;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(file), 1 << 16))) {
            byte[] sign = new byte[magic.length]; in.readFully(sign); if (!Arrays.equals(sign, magic)) return false;
            byte[] own = unseal(phone.key(), in, "key"); SecretKey k = new SecretKeySpec(own, "AES"); long at = magic.length + 4 + SIGN + own.length + SEAL;
            for (int n = 0; ; n++) {
                byte[] plain; try { plain = unseal(k, in, "row " + n); } catch (IOException e) { break; }                  // the end of the file, or a row that is not complete
                if (!each.row(n, new String(plain, StandardCharsets.UTF_8))) return false; at += 4 + SIGN + plain.length + SEAL; end = at; count = n + 1;
            }
            key = k; return true;
        } catch (IOException e) { return false; }
    }
}
