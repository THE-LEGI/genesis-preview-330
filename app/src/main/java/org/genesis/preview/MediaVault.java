package org.genesis.preview;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Encrypted storage for everything GENESIS creates (Update 31): pictures, videos, documents, games, tools.
 * Each item is two files in the app's private folder: {@code <id>.gm} (content) and {@code <id>.gmeta} (title,
 * kind, prompt, time). Both use AES-256-GCM in 1 MiB chunks; the chunk index, a last-chunk flag and the item id
 * are authenticated, so reordered, truncated, swapped or edited files are rejected. The key comes from the
 * Android Keystore on the phone ({@link MediaKeys}); host tests pass their own key.
 */
final class MediaVault {
    static final String PICTURE = "picture", VIDEO = "video", DOCUMENT = "document", GAME = "game", TOOL = "tool";
    private static final byte[] MAGIC = "GMEDIA-1".getBytes(StandardCharsets.US_ASCII);
    private static final int CHUNK = 1 << 20;
    static final long MAX_ITEM = 1024L * 1024 * 1024;
    private static final SecureRandom RANDOM = new SecureRandom();

    interface KeySource { SecretKey key() throws IOException; }

    static final class Item {
        final String id, kind, title, mime, prompt; final long created, bytes; final JSONObject extra;
        Item(String id, String kind, String title, String mime, String prompt, long created, long bytes, JSONObject extra) {
            this.id = id; this.kind = kind; this.title = title; this.mime = mime; this.prompt = prompt; this.created = created; this.bytes = bytes; this.extra = extra;
        }
    }

    private final File dir; private final KeySource keys;
    MediaVault(File dir, KeySource keys) { this.dir = dir; this.keys = keys; }

    File dir() { if (!dir.isDirectory() && !dir.mkdirs()) throw new IllegalStateException("Cannot create media folder."); return dir; }

    static boolean validId(String id) { return id != null && id.matches("[a-z]+-[0-9]{13}-[0-9a-f]{8}"); }
    static boolean validKind(String k) { return PICTURE.equals(k) || VIDEO.equals(k) || DOCUMENT.equals(k) || GAME.equals(k) || TOOL.equals(k); }

    static String newId(String kind) {
        byte[] r = new byte[4]; RANDOM.nextBytes(r);
        return kind + "-" + String.format(Locale.ROOT, "%013d", System.currentTimeMillis()) + "-" + ModelStore.hex(r);
    }

    /** Stores content read from {@code in}; returns the new item. */
    Item save(String kind, String title, String mime, String prompt, JSONObject extra, InputStream in) throws IOException {
        if (!validKind(kind)) throw new IOException("Unknown kind.");
        String id = newId(kind);
        File content = new File(dir(), id + ".gm"), meta = new File(dir(), id + ".gmeta");
        File tmp = new File(dir(), id + ".part");
        long n;
        try (OutputStream out = new FileOutputStream(tmp)) { n = encrypt(in, out, id, "content"); }
        catch (IOException | RuntimeException e) { tmp.delete(); throw e; }
        if (n == 0) { tmp.delete(); throw new IOException("Empty item."); }
        if (!tmp.renameTo(content)) { tmp.delete(); throw new IOException("Cannot store item."); }
        JSONObject m = new JSONObject();
        try {
            m.put("id", id).put("kind", kind).put("title", clip(title, 120)).put("mime", clip(mime, 80)).put("prompt", clip(prompt, 4000))
             .put("created", System.currentTimeMillis()).put("bytes", n).put("extra", extra == null ? new JSONObject() : extra);
        } catch (JSONException e) { throw new IOException("Bad metadata."); }
        File mtmp = new File(dir(), id + ".mpart");
        try (OutputStream out = new FileOutputStream(mtmp)) { encrypt(new ByteArrayInputStream(m.toString().getBytes(StandardCharsets.UTF_8)), out, id, "meta"); }
        catch (IOException | RuntimeException e) { mtmp.delete(); content.delete(); throw e; }
        if (!mtmp.renameTo(meta)) { mtmp.delete(); content.delete(); throw new IOException("Cannot store item."); }
        return item(m);
    }

    Item save(String kind, String title, String mime, String prompt, JSONObject extra, byte[] data) throws IOException {
        return save(kind, title, mime, prompt, extra, new ByteArrayInputStream(data));
    }

    /** What is known of an item, as long as its file stays the same. */
    private static final class Known {
        final long changed, size; final Item item;
        Known(long changed, long size, Item item) { this.changed = changed; this.size = size; this.item = item; }
    }
    /** Update 78: reading an entry asks the phone's key store, which takes a moment each time. With hundreds of creations the Create screen stood still for seconds at every visit,
     *  so entries that were read once are remembered (at most 12 MB, the newest first) until Gen locks. */
    private static final long REMEMBERED = 12L * 1024 * 1024;
    private final java.util.HashMap<String, Known> known = new java.util.HashMap<>();
    /** Gen locks: nothing that was read stays in the memory. */
    void forget() { synchronized (known) { known.clear(); } }

    /** All items, newest first. Damaged entries are skipped. */
    List<Item> list(String kindOrNull) {
        List<Item> out = new ArrayList<>(); List<String> ids = new ArrayList<>();
        String[] names = dir().list((d, name) -> name.endsWith(".gmeta"));
        if (names == null) return out;
        for (String name : names) { String id = name.substring(0, name.length() - 6); if (validId(id)) ids.add(id); }
        ids.sort((a, b) -> b.substring(b.indexOf('-')).compareTo(a.substring(a.indexOf('-'))));      // the time is part of the name
        synchronized (known) { known.keySet().retainAll(new java.util.HashSet<>(ids)); }
        final SecretKey[] key = {null};
        MediaVault reader = new MediaVault(dir, () -> key[0] == null ? key[0] = keys.key() : key[0]);      // the key is fetched once for the whole list
        for (String id : ids) {
            if (kindOrNull != null && !id.startsWith(kindOrNull + "-")) continue;      // so is the kind: other kinds need not be read
            try { out.add(entry(reader, id)); } catch (IOException ignored) {}
        }
        out.sort((a, b) -> Long.compare(b.created, a.created));
        return out;
    }

    private Item entry(MediaVault reader, String id) throws IOException {
        File f = new File(dir(), id + ".gmeta"); long changed = f.lastModified(), size = f.length(), held = size;
        synchronized (known) { Known k = known.get(id); if (k != null && k.changed == changed && k.size == size) return k.item; }
        Item i = reader.meta(id);
        synchronized (known) {
            known.remove(id); for (Known k : known.values()) held += k.size;
            if (held <= REMEMBERED) known.put(id, new Known(changed, size, i));
        }
        return i;
    }

    Item meta(String id) throws IOException {
        if (!validId(id)) throw new IOException("Unknown item.");
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (InputStream in = new FileInputStream(new File(dir(), id + ".gmeta"))) { decrypt(in, b, id, "meta", 1 << 20); }
        try { return item(new JSONObject(b.toString("UTF-8"))); } catch (JSONException e) { throw new IOException("Damaged item."); }
    }

    void read(String id, OutputStream out) throws IOException {
        if (!validId(id)) throw new IOException("Unknown item.");
        try (InputStream in = new FileInputStream(new File(dir(), id + ".gm"))) { decrypt(in, out, id, "content", MAX_ITEM); }
    }

    byte[] readBytes(String id, long limit) throws IOException {
        if (!validId(id)) throw new IOException("Unknown item.");
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (InputStream in = new FileInputStream(new File(dir(), id + ".gm"))) { decrypt(in, b, id, "content", limit); }
        return b.toByteArray();
    }

    /** Renames an item (rewrites its encrypted metadata only). */
    Item rename(String id, String title) throws IOException {
        Item i = meta(id);
        JSONObject m = json(i);
        try { m.put("title", clip(title, 120)); } catch (JSONException e) { throw new IOException("Bad title."); }
        File tmp = new File(dir(), id + ".mpart");
        try (OutputStream out = new FileOutputStream(tmp)) { encrypt(new ByteArrayInputStream(m.toString().getBytes(StandardCharsets.UTF_8)), out, id, "meta"); }
        if (!tmp.renameTo(new File(dir(), id + ".gmeta"))) { tmp.delete(); throw new IOException("Cannot rename."); }
        synchronized (known) { known.remove(id); }      // the new file may have the same time and size
        return item(m);
    }

    boolean delete(String id) {
        if (!validId(id)) return false;
        synchronized (known) { known.remove(id); }
        boolean a = new File(dir(), id + ".gm").delete(), b = new File(dir(), id + ".gmeta").delete();
        return a || b;
    }

    long usedBytes() {
        long t = 0; File[] files = dir().listFiles();
        if (files != null) for (File f : files) t += f.length();
        return t;
    }

    /** Removes interrupted writes left by a crash. */
    void cleanup() {
        File[] files = dir().listFiles((d, n) -> n.endsWith(".part") || n.endsWith(".mpart")); long hourAgo = System.currentTimeMillis() - 3600000L;
        if (files != null) for (File f : files) if (f.lastModified() < hourAgo) f.delete();      // a younger one may belong to a creation that is being saved right now
    }

    private static Item item(JSONObject m) throws IOException {
        String id = m.optString("id"), kind = m.optString("kind");
        if (!validId(id) || !validKind(kind) || !id.startsWith(kind + "-")) throw new IOException("Damaged item.");
        JSONObject extra = m.optJSONObject("extra");
        return new Item(id, kind, m.optString("title"), m.optString("mime"), m.optString("prompt"), m.optLong("created"), m.optLong("bytes"), extra == null ? new JSONObject() : extra);
    }

    private static JSONObject json(Item i) throws IOException {
        try {
            return new JSONObject().put("id", i.id).put("kind", i.kind).put("title", i.title).put("mime", i.mime).put("prompt", i.prompt)
                .put("created", i.created).put("bytes", i.bytes).put("extra", i.extra);
        } catch (JSONException e) { throw new IOException("Bad metadata."); }
    }

    private static String clip(String s, int max) { s = s == null ? "" : s.trim(); return s.length() > max ? s.substring(0, max) : s; }

    // ---- chunked AES-GCM ----
    private long encrypt(InputStream in, OutputStream out, String id, String part) throws IOException {
        SecretKey key = keys.key();
        byte[] salt = new byte[8]; RANDOM.nextBytes(salt);
        out.write(MAGIC); out.write(salt);
        byte[] head = concat(MAGIC, salt, (id + "/" + part).getBytes(StandardCharsets.UTF_8));
        byte[] buf = new byte[CHUNK], next = new byte[CHUNK];
        int n = readFully(in, buf); long total = 0; long index = 0;
        while (true) {
            int m = n == CHUNK ? readFully(in, next) : 0;
            boolean last = m <= 0;
            byte[] ct = gcm(Cipher.ENCRYPT_MODE, key, null, aad(head, index, last), buf, n);
            out.write(ByteBuffer.allocate(4).putInt(ct.length - 12).array()); out.write(ct);
            total += n; index++;
            if (total > MAX_ITEM) throw new IOException("Item too large.");
            if (last) break;
            byte[] t = buf; buf = next; next = t; n = m;
        }
        return total;
    }

    private void decrypt(InputStream in, OutputStream out, String id, String part, long limit) throws IOException {
        SecretKey key = keys.key();
        DataInputStream d = new DataInputStream(new BufferedInputStream(in, CHUNK + 64));
        byte[] magic = new byte[MAGIC.length], salt = new byte[8];
        d.readFully(magic); d.readFully(salt);
        if (!java.util.Arrays.equals(magic, MAGIC)) throw new IOException("Not a GENESIS media file.");
        byte[] head = concat(MAGIC, salt, (id + "/" + part).getBytes(StandardCharsets.UTF_8));
        long index = 0, total = 0;
        while (true) {
            int len;
            try { len = d.readInt(); } catch (EOFException e) { throw new IOException("Media file truncated."); }
            if (len < 16 || len > CHUNK + 16) throw new IOException("Media file damaged.");
            byte[] nonce = new byte[12], body = new byte[len];
            d.readFully(nonce); d.readFully(body);
            byte[] plain;
            boolean last;
            try { plain = gcm(Cipher.DECRYPT_MODE, key, nonce, aad(head, index, false), body, body.length); last = false; }
            catch (IOException notMiddle) {
                plain = gcm(Cipher.DECRYPT_MODE, key, nonce, aad(head, index, true), body, body.length); last = true;
            }
            total += plain.length;
            if (total > limit) throw new IOException("Item larger than allowed here.");
            out.write(plain); index++;
            if (last) { if (d.read() != -1) throw new IOException("Media file has extra data."); return; }
        }
    }

    private static byte[] gcm(int mode, SecretKey key, byte[] nonce, byte[] aad, byte[] data, int len) throws IOException {
        try {
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            if (mode == Cipher.ENCRYPT_MODE) {
                c.init(Cipher.ENCRYPT_MODE, key);   // Keystore keys require a random IV chosen by the cipher
                c.updateAAD(aad);
                byte[] ct = c.doFinal(data, 0, len), iv = c.getIV();
                if (iv == null || iv.length != 12) throw new IOException("Unexpected IV.");
                return concat(iv, ct, new byte[0]);
            }
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, nonce));
            c.updateAAD(aad);
            return c.doFinal(data, 0, len);
        } catch (java.security.GeneralSecurityException e) {
            throw new IOException(mode == Cipher.DECRYPT_MODE ? "Media file damaged or from another device." : "Encryption failed.");
        }
    }

    private static byte[] aad(byte[] head, long index, boolean last) {
        return concat(head, ByteBuffer.allocate(9).putLong(index).put((byte) (last ? 1 : 0)).array(), new byte[0]);
    }

    private static int readFully(InputStream in, byte[] buf) throws IOException {
        int off = 0;
        while (off < buf.length) { int r = in.read(buf, off, buf.length - off); if (r < 0) break; off += r; }
        return off;
    }

    private static byte[] concat(byte[] a, byte[] b, byte[] c) {
        byte[] o = new byte[a.length + b.length + c.length];
        System.arraycopy(a, 0, o, 0, a.length); System.arraycopy(b, 0, o, a.length, b.length); System.arraycopy(c, 0, o, a.length + b.length, c.length);
        return o;
    }
}
