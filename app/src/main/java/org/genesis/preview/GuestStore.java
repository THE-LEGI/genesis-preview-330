package org.genesis.preview;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.function.BooleanSupplier;

/**
 * Update 78: the guests, other language models that work for her. Their weights are large and are read only while a guest is loaded, so they lie on
 * the memory card when there is one. What the app knows about each of them (where it came from, size, SHA-256, licence) stays in its private folder.
 * Other apps and other phones can write on a memory card: before the engine gets a file from there its whole SHA-256 is compared, every time.
 *
 * A guest that becomes the leader is copied into the one private place of the chat model; the old leader first gets a whole copy among the guests.
 * Only the owner adds, removes and exchanges models. Plain file logic, tested on a computer.
 */
final class GuestStore {
    private GuestStore() {}
    interface Progress { void update(long done, long total); }

    /** What is known about one guest. */
    static final class Guest {
        String id = "", label = "", repo = "", revision = "", file = "", sha256 = "", license = "", arch = "", family = "";
        long size, added;
        /** The time stamp of the weights when every byte of them was right. */
        long seen;
        /** It thinks in a block of its own before it answers. */
        boolean thinks;
        /** The weights are not what they were. She does not use them until they are loaded again. */
        boolean broken;
        /** What she calls it: without the letters that say how its numbers were made smaller. */
        String name() { int cut = label.indexOf(" · "); return cut < 0 ? label : label.substring(0, cut); }
        String sizeText() { return size >= 1L << 30 ? String.format(java.util.Locale.ROOT, "%.1f GB", size / 1073741824.0) : (size >> 20) + " MB"; }
    }

    static Guest of(ModelCatalog.Entry e) {
        Guest g = new Guest(); g.id = e.id; g.label = e.label; g.repo = e.repo; g.revision = e.revision; g.file = e.file; g.sha256 = e.sha256; g.license = e.license; g.size = e.size; g.thinks = e.thinking; return g;
    }

    // ---- names ----

    static boolean goodId(String id) { return id != null && id.matches("[a-z0-9][a-z0-9._-]{1,60}") && !id.contains(".."); }
    private static String name(String id) { if (!goodId(id)) throw new IllegalArgumentException("Unknown model."); return "guest-" + id; }
    static File weights(File folder, String id) { return new File(folder, name(id) + ".gguf"); }
    /** Where a guest is loaded to. Only a whole and right file gets the name above. */
    static File part(File folder, String id) { return new File(folder, name(id) + ".gguf.part"); }
    private static File note(File dir, String id) { return new File(dir, name(id) + ".txt"); }

    // ---- what is known about them ----

    /** Every guest the owner has added, the oldest first; also those whose weights are missing at the moment. */
    static List<Guest> all(File dir) {
        List<Guest> out = new ArrayList<>(); File[] list = dir.listFiles((d, n) -> n.startsWith("guest-") && n.endsWith(".txt"));
        for (int i = 0; list != null && i < list.length; i++) { Guest g = read(list[i]); if (g != null) out.add(g); }
        out.sort((a, b) -> a.added != b.added ? Long.compare(a.added, b.added) : a.id.compareTo(b.id)); return out;
    }
    static Guest one(File dir, String id) { return goodId(id) ? read(note(dir, id)) : null; }

    private static Guest read(File f) {
        Properties p = new Properties();
        try (Reader r = new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8)) { p.load(r); } catch (IOException | IllegalArgumentException e) { return null; }
        Guest g = new Guest(); g.id = p.getProperty("id", ""); g.label = p.getProperty("label", ""); g.repo = p.getProperty("repo", ""); g.revision = p.getProperty("revision", ""); g.file = p.getProperty("file", "");
        g.sha256 = p.getProperty("sha256", ""); g.license = p.getProperty("license", ""); g.arch = p.getProperty("arch", ""); g.family = p.getProperty("family", "");
        g.size = number(p, "size"); g.added = number(p, "added"); g.seen = number(p, "seen"); g.thinks = "true".equals(p.getProperty("thinks")); g.broken = "true".equals(p.getProperty("broken"));
        return goodId(g.id) && f.getName().equals(name(g.id) + ".txt") && g.sha256.matches("[0-9a-f]{64}") && g.size >= 1024 ? g : null;
    }
    private static long number(Properties p, String key) { try { return Long.parseLong(p.getProperty(key, "0").trim()); } catch (NumberFormatException e) { return 0; } }

    static synchronized void write(File dir, Guest g) throws IOException {
        Properties p = new Properties(); String[] all = {"id", g.id, "label", g.label, "repo", g.repo, "revision", g.revision, "file", g.file, "sha256", g.sha256, "license", g.license, "arch", g.arch, "family", g.family,
            "size", "" + g.size, "added", "" + g.added, "seen", "" + g.seen, "thinks", "" + g.thinks, "broken", "" + g.broken};
        for (int i = 0; i < all.length; i += 2) p.setProperty(all[i], all[i + 1] == null ? "" : all[i + 1]);
        File to = note(dir, g.id), part = new File(dir, to.getName() + ".new");
        try (FileOutputStream out = new FileOutputStream(part); Writer w = new OutputStreamWriter(out, StandardCharsets.UTF_8)) { p.store(w, null); w.flush(); out.getFD().sync(); }
        if (!part.renameTo(to)) { part.delete(); throw new IOException("Could not save the guest."); }
    }

    // ---- the weights ----

    /** The weights of a guest in the first place that has them, or null. Only their size is looked at. */
    static File find(Guest g, List<File> places) { for (File p : places) { File f = weights(p, g.id); if (f.isFile() && f.length() == g.size) return f; } return null; }

    /**
     * Takes a guest in. Its part file is complete and its SHA-256 was right a moment ago (ModelDownload). validator looks at the head of the file
     * with plain code, before the engine ever sees it, and may fill in what it finds there.
     */
    static synchronized void admit(File dir, File folder, Guest g, BooleanSupplier cancelled, ModelStore.Validator validator) throws Exception {
        File part = part(folder, g.id), to = weights(folder, g.id);
        if (!part.isFile() || part.length() != g.size) throw new IOException("Incomplete model file.");
        ModelStore.checkHeader(part); validator.validate(part);
        if (cancelled.getAsBoolean()) throw new IOException("Cancelled.");
        if (to.isFile() && !to.delete() || !part.renameTo(to)) throw new IOException("Could not publish model.");
        g.seen = to.lastModified(); g.broken = false; write(dir, g);
    }

    /**
     * Right before the engine loads a guest: is every byte still what it was? always: the file lies where others can write. Otherwise its size and time
     * are enough. False: it is not, and she does not use it any more until the owner loads it again. Nothing is deleted.
     */
    static boolean sound(File dir, Guest g, File weights, boolean always, BooleanSupplier cancelled) throws IOException {
        if (g.broken || weights.length() != g.size) return false;
        if (!always && g.seen != 0 && g.seen == weights.lastModified()) return true;
        boolean right = ModelStore.sha256(weights, cancelled).equals(g.sha256);
        if (right && g.seen == weights.lastModified()) return true;
        g.seen = right ? weights.lastModified() : 0; g.broken = !right; write(dir, g); return right;
    }

    /** The owner removes a guest: weights, a half loaded file and what is known about it. False when a file could not be deleted. */
    static synchronized boolean remove(File dir, String id, List<File> places) {
        boolean gone = true;
        for (File p : places) for (File f : new File[]{weights(p, id), part(p, id)}) if (f.isFile()) gone &= f.delete();
        File n = note(dir, id); return gone && (!n.isFile() || n.delete());
    }

    // ---- who leads ----

    /**
     * Makes a guest the leader; the way back is the same step once more. First the old leader gets a whole copy among the guests, then the new one is
     * copied into the place of the chat model, and it takes that place only when every byte of it was right. So nothing is lost wherever this stops.
     * onPhone: the guests lie on the phone itself; then the second copy of the new leader is deleted at the end, because it would only take room.
     */
    static synchronized void lead(File dir, File folder, Guest next, File weights, Guest old, boolean onPhone, BooleanSupplier cancelled, Progress progress) throws Exception {
        File now = ModelStore.slot(dir); boolean keep = now.isFile() && old != null && !old.id.equals(next.id); final long[] done = {0};
        File kept = keep ? weights(folder, old.id) : null; if (keep) { Guest known = one(dir, old.id); if (known != null && known.sha256.equals(old.sha256) && kept.isFile() && kept.length() == old.size && !known.broken) keep = false; }
        final long total = next.size + (keep ? now.length() : 0);
        if (dir.getUsableSpace() < next.size + (keep && onPhone ? now.length() : 0) + ModelStore.RESERVE || keep && folder.getUsableSpace() < now.length() + ModelStore.RESERVE) throw new IOException("Not enough free storage to exchange the models.");
        if (keep) {
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Cannot create model folder.");
            File part = part(folder, old.id); MessageDigest digest = digest();
            try (InputStream in = new FileInputStream(now); FileOutputStream out = new FileOutputStream(part)) {
                byte[] b = new byte[1 << 18];
                for (int n; (n = in.read(b)) > 0; ) { if (cancelled.getAsBoolean()) throw new IOException("Cancelled."); out.write(b, 0, n); digest.update(b, 0, n); done[0] += n; progress.update(done[0], total); }
                out.getFD().sync();
            } catch (IOException e) { part.delete(); throw e; }
            String sha = ModelStore.hex(digest.digest());
            if (part.length() != now.length() || !old.sha256.isEmpty() && !old.sha256.equals(sha)) { part.delete(); throw new IOException("The file of the current model is damaged. Nothing was changed."); }
            if (kept.isFile() && !kept.delete() || !part.renameTo(kept)) { part.delete(); throw new IOException("Could not publish model."); }
            old.sha256 = sha; old.size = now.length(); old.seen = kept.lastModified(); old.broken = false; write(dir, old);
        }
        final MessageDigest digest = digest();
        try (InputStream in = new FilterInputStream(new FileInputStream(weights)) {
            @Override public int read(byte[] b, int off, int len) throws IOException { int n = super.read(b, off, len); if (n > 0) { digest.update(b, off, n); done[0] += n; progress.update(done[0], total); } return n; }
        }) {
            // Checked on the way, before the file gets its place: what is read here is what is kept.
            ModelStore.install(dir, ModelStore.CHAT, in, next.size, cancelled, f -> { if (!ModelStore.hex(digest.digest()).equals(next.sha256)) throw new IOException("Checksum mismatch: the file was discarded."); }, true);
        }
        if (onPhone) weights.delete();
    }
    private static MessageDigest digest() throws IOException { try { return MessageDigest.getInstance("SHA-256"); } catch (java.security.GeneralSecurityException e) { throw new IOException("SHA-256 unavailable."); } }
}
