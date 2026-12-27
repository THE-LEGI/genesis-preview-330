package org.genesis.preview;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import org.json.JSONObject;

/**
 * Picture model files on the phone (Update 31). One folder; a file shared by two packs (the SDXL VAE) is stored once.
 * A download is kept only when size and SHA-256 match the catalog; a small ".ok" note records the verified checksum
 * so a 7 GB file is not hashed again on every start. The owner can also import their own checkpoint (safetensors);
 * its kind (SD 1.5 or SDXL) is read from the file's own header. Pure Java so host tests can check it.
 */
final class ImageModels {
    private final File dir;
    /** Smallest accepted own model; host tests lower it. */
    long minCustomBytes = CUSTOM_MIN;

    ImageModels(File dir) { this.dir = dir; }

    File dir() { return dir; }

    File file(ImageCatalog.FileSpec f) { return new File(dir, f.localName); }

    private File note(String localName) { return new File(dir, localName + ".ok"); }

    /** True when the file is present with the catalog size and a verification note for the catalog checksum. */
    boolean ready(ImageCatalog.FileSpec f) {
        File file = file(f), ok = note(f.localName);
        if (!file.isFile() || file.length() != f.size || !ok.isFile() || ok.length() > 200) return false;
        try { return new String(readAll(ok, 200), StandardCharsets.US_ASCII).trim().equals(f.sha256); }
        catch (IOException e) { return false; }
    }

    boolean installed(ImageCatalog.Pack p) {
        for (ImageCatalog.FileSpec f : p.files) if (!present(f)) return false;
        return true;
    }

    /** A file counts as present when it is verified, or (checkpoints) when its verified 8-bit copy exists. */
    boolean present(ImageCatalog.FileSpec f) {
        return ready(f) || (ImageCatalog.CHECKPOINT.equals(f.role) && compactReady(f));
    }

    /** Bytes still to download for a pack (files shared with an installed pack count as present). */
    long missingBytes(ImageCatalog.Pack p) {
        long t = 0;
        for (ImageCatalog.FileSpec f : p.files) if (!present(f)) t += f.size - partial(f);
        return t;
    }

    /** The files of a pack that are there already (their local names). */
    java.util.Set<String> whole(ImageCatalog.Pack p) { java.util.Set<String> out = new java.util.HashSet<>(); for (ImageCatalog.FileSpec f : p.files) if (present(f)) out.add(f.localName); return out; }

    /** How much of a pack is there, 0 to 1, while its file number {@code index} (from 1) has {@code done} bytes. Everything of earlier downloads counts, so the bar goes on where it stopped. */
    static float share(ImageCatalog.Pack p, java.util.Set<String> whole, int index, long done) {
        long all = 0, there = done; for (int i = 0; i < p.files.size(); i++) { ImageCatalog.FileSpec f = p.files.get(i); all += f.size; if (i < index - 1 || i > index - 1 && whole.contains(f.localName)) there += f.size; }
        return all <= 0 ? 0f : (float) Math.min(1.0, there / (double) all);
    }

    // ------------------------------------------------------------------------------------------ 8-bit copies (SDXL)

    static final String COMPACT = ".q8.gguf";
    static final long COMPACT_MIN = 64L * 1024 * 1024;

    interface Converter { void convert(File model, File vae, File out) throws IOException; }

    File compact(ImageCatalog.FileSpec f) { return new File(dir, f.localName + COMPACT); }

    private String compactNote(ImageCatalog.FileSpec f, long length) { return "q8_0 " + f.sha256 + " " + length; }

    /** True when the 8-bit copy was completed from the verified original (the note binds it to that checksum and size). */
    boolean compactReady(ImageCatalog.FileSpec f) {
        File c = compact(f), ok = note(f.localName + COMPACT);
        if (!c.isFile() || c.length() < COMPACT_MIN || !ok.isFile() || ok.length() > 200) return false;
        try { return new String(readAll(ok, 200), StandardCharsets.US_ASCII).trim().equals(compactNote(f, c.length())); }
        catch (IOException e) { return false; }
    }

    /**
     * The model file the engine should load for an SDXL pack: the 8-bit copy, made once from the verified original
     * (with the pack's VAE built in). For a downloaded pack the 16-bit original is deleted afterwards to free about
     * 7 GB; it can be downloaded again. Own models keep their original.
     */
    File compactFor(ImageCatalog.Pack p, boolean dropOriginal, Converter converter) throws IOException {
        ImageCatalog.FileSpec cp = p.file(ImageCatalog.CHECKPOINT);
        if (cp == null) throw new IOException("No checkpoint.");
        File out = compact(cp);
        if (compactReady(cp)) return out;
        File src = file(cp);
        // Own models have no download note; their size and checksum were checked on import.
        boolean verified = ready(cp) || (!dropOriginal && src.isFile() && src.length() == cp.size);
        if (!verified) throw new IOException(Lang.t("I need this picture model first. Load it under Settings → Plugins → Picture models.", "Ich brauche zuerst dieses Bildmodell. Lade es unter Einstellungen → Plugins → Bildmodelle."));
        long need = cp.size * 7 / 10 + 512L * 1024 * 1024;
        if (dir.getUsableSpace() < need)
            throw new IOException(Lang.t("Not enough free storage to prepare the model (" + Lang.size(need) + " needed).",
                "Zu wenig freier Speicher, um das Modell vorzubereiten (" + Lang.size(need) + " nötig)."));
        ImageCatalog.FileSpec vaeSpec = p.file(ImageCatalog.VAE);
        File vae = vaeSpec != null && ready(vaeSpec) ? file(vaeSpec) : null;
        File tmp = new File(dir, cp.localName + COMPACT + ".tmp");
        tmp.delete();
        try {
            converter.convert(src, vae, tmp);
            if (!tmp.isFile() || tmp.length() < COMPACT_MIN) throw new IOException("Model conversion produced no file.");
            out.delete();
            if (!tmp.renameTo(out)) throw new IOException("Cannot store the prepared model.");
        } finally { tmp.delete(); }
        writeAtomic(note(cp.localName + COMPACT), (compactNote(cp, out.length()) + "\n").getBytes(StandardCharsets.US_ASCII));
        if (dropOriginal) { src.delete(); note(cp.localName).delete(); }
        return out;
    }

    long partial(ImageCatalog.FileSpec f) {
        File part = new File(dir, f.localName + ".part");
        return part.isFile() && part.length() <= f.size ? part.length() : 0;
    }

    interface FileProgress { void update(ImageCatalog.FileSpec file, int index, int count, long done, long total); }

    /** Brings one file, all of it and checked, and returns its SHA-256. */
    interface Fetch { String fetch(java.net.URI url, File part, long size, String sha256, ModelDownload.Progress progress) throws IOException; }

    /** Downloads every missing file of a pack, resuming partial files. */
    void download(ImageCatalog.Pack p, ModelDownload.Opener opener, BooleanSupplier cancelled, FileProgress progress) throws IOException {
        download(p, (url, part, size, sha256, seen) -> ModelDownload.fetch(opener, url, part, size, sha256, ModelDownload.PICTURE_MAX_BYTES, cancelled, seen), progress);
    }
    void download(ImageCatalog.Pack p, Fetch fetch, FileProgress progress) throws IOException {
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create the picture model folder.");
        int i = 0;
        for (ImageCatalog.FileSpec f : p.files) {
            i++;
            if (present(f)) continue;
            final int index = i;
            File part = new File(dir, f.localName + ".part");
            String sha = fetch.fetch(f.url(), part, f.size, f.sha256,
                (done, total) -> { if (progress != null) progress.update(f, index, p.files.size(), done, total); });
            if (!sha.equals(f.sha256)) { part.delete(); throw new IOException("Checksum mismatch: the file was discarded."); }
            File target = file(f);
            target.delete();
            if (!part.renameTo(target)) throw new IOException("Cannot store the picture model.");
            writeAtomic(note(f.localName), (f.sha256 + "\n").getBytes(StandardCharsets.US_ASCII));
        }
    }

    /** Removes a pack's files that no other installed pack uses. Returns the bytes freed. */
    long remove(ImageCatalog.Pack p) {
        long freed = 0;
        for (ImageCatalog.FileSpec f : p.files) {
            boolean shared = false;
            for (ImageCatalog.Pack o : ImageCatalog.PACKS)
                if (o != p && installed(o) && o.files.stream().anyMatch(x -> x.localName.equals(f.localName))) shared = true;
            if (shared) continue;
            File file = file(f), small = compact(f);
            freed += file.length() + small.length();
            file.delete(); note(f.localName).delete(); new File(dir, f.localName + ".part").delete();
            small.delete(); note(f.localName + COMPACT).delete();
        }
        return freed;
    }

    // ------------------------------------------------------------------------------------------ own models

    static final long CUSTOM_MIN = 100L * 1024 * 1024, CUSTOM_MAX = ModelDownload.PICTURE_MAX_BYTES;
    static final int MAX_CUSTOM = 12, HEADER_MAX = 16 * 1024 * 1024;

    static final class Custom {
        final String id, label, family; final long size; final String sha256;
        Custom(String id, String label, String family, long size, String sha256) {
            this.id = id; this.label = label; this.family = family; this.size = size; this.sha256 = sha256;
        }
        String fileName() { return id + ".safetensors"; }
    }

    /**
     * Reads the family from a safetensors header: "sdxl" (two text encoders), "sd1" (one text encoder), or null when
     * the file is not a supported picture checkpoint.
     */
    static String family(byte[] start, long fileLength) {
        if (start == null || start.length < 8) return null;
        long n = ByteBuffer.wrap(start, 0, 8).order(ByteOrder.LITTLE_ENDIAN).getLong();
        if (n < 2 || n > HEADER_MAX || 8 + n > fileLength || 8 + n > start.length) return null;
        String header = new String(start, 8, (int) n, StandardCharsets.UTF_8);
        if (!header.startsWith("{")) return null;
        boolean unet = header.contains("\"model.diffusion_model.");
        if (!unet) return null;
        if (header.contains("\"conditioner.embedders.1.")) return "sdxl";
        if (header.contains("\"cond_stage_model.transformer.") || header.contains("\"cond_stage_model.model.")) return "sd1";
        return null;
    }

    static int headerLength(byte[] first8) {
        long n = ByteBuffer.wrap(first8, 0, 8).order(ByteOrder.LITTLE_ENDIAN).getLong();
        return n < 2 || n > HEADER_MAX ? -1 : (int) n;
    }

    /**
     * Imports an owner-provided checkpoint. It is copied, hashed and checked before it is accepted. The label is the
     * owner's own name for it (shortened and cleaned).
     */
    Custom importCheckpoint(InputStream in, String label, BooleanSupplier cancelled) throws IOException {
        if (list().size() >= MAX_CUSTOM) throw new IOException(Lang.t("Too many own picture models. Remove one first.", "Zu viele eigene Bildmodelle. Entferne zuerst eines."));
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create the picture model folder.");
        File part = new File(dir, "import.part");
        part.delete();
        MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); } catch (Exception e) { throw new IOException("SHA-256 unavailable."); }
        long size = 0;
        ByteArrayOutputStream head = new ByteArrayOutputStream();
        int headNeed = 8;
        try (OutputStream out = new FileOutputStream(part)) {
            byte[] buf = new byte[256 * 1024]; int n;
            while ((n = in.read(buf)) != -1) {
                if (cancelled.getAsBoolean()) throw new IOException(Lang.t("Import cancelled.", "Import abgebrochen."));
                size += n;
                if (size > CUSTOM_MAX) throw new IOException(Lang.t("The file is too large (8 GB at most).", "Die Datei ist zu groß (höchstens 8 GB)."));
                for (int off = 0; off < n && head.size() < headNeed; ) {
                    int take = Math.min(n - off, headNeed - head.size());
                    head.write(buf, off, take); off += take;
                    if (headNeed == 8 && head.size() >= 8) {
                        int h = headerLength(head.toByteArray());
                        if (h < 0) throw new IOException(Lang.t("This is not a safetensors picture model.", "Das ist kein Safetensors-Bildmodell."));
                        headNeed = 8 + h;
                    }
                }
                digest.update(buf, 0, n);
                out.write(buf, 0, n);
            }
            if (out instanceof FileOutputStream) ((FileOutputStream) out).getFD().sync();
        } catch (IOException e) { part.delete(); throw e; }
        try {
            if (size < minCustomBytes) throw new IOException(Lang.t("The file is too small to be a picture model.", "Die Datei ist zu klein für ein Bildmodell."));
            String family = family(head.toByteArray(), size);
            if (family == null) throw new IOException(Lang.t("Not a supported model. Use an SD 1.5 or SDXL checkpoint (.safetensors).",
                "Kein unterstütztes Modell. Nutze einen SD-1.5- oder SDXL-Checkpoint (.safetensors)."));
            String sha = ModelDownload.hex(digest.digest());
            for (Custom c : list()) if (c.sha256.equals(sha)) throw new IOException(Lang.t("This model is already imported.", "Dieses Modell ist bereits importiert."));
            String id = "own-" + sha.substring(0, 12);
            Custom c = new Custom(id, cleanLabel(label), family, size, sha);
            File target = new File(dir, c.fileName());
            if (!part.renameTo(target)) throw new IOException("Cannot store the picture model.");
            JSONObject meta = new JSONObject();
            try { meta.put("label", c.label).put("family", family).put("size", size).put("sha256", sha); } catch (org.json.JSONException e) { throw new IOException(e); }
            writeAtomic(new File(dir, id + ".json"), meta.toString().getBytes(StandardCharsets.UTF_8));
            return c;
        } finally { part.delete(); }
    }

    static String cleanLabel(String label) {
        String l = label == null ? "" : label.replaceAll("\\.(safetensors|ckpt|gguf)$", "").replaceAll("[\\p{Cntrl}<>\"]", " ").replaceAll("\\s+", " ").trim();
        if (l.isEmpty()) l = Lang.t("Own model", "Eigenes Modell");
        return l.length() > 60 ? l.substring(0, 60) : l;
    }

    List<Custom> list() {
        List<Custom> out = new ArrayList<>();
        File[] files = dir.listFiles((d, n) -> n.matches("own-[0-9a-f]{12}\\.json"));
        if (files == null) return out;
        java.util.Arrays.sort(files);
        for (File f : files) {
            try {
                JSONObject j = new JSONObject(new String(readAll(f, 4096), StandardCharsets.UTF_8));
                String id = f.getName().replace(".json", ""), family = j.getString("family");
                Custom c = new Custom(id, cleanLabel(j.getString("label")), family, j.getLong("size"), j.getString("sha256"));
                File model = new File(dir, c.fileName());
                if ((family.equals("sd1") || family.equals("sdxl")) && model.isFile() && model.length() == c.size) out.add(c);
            } catch (IOException | org.json.JSONException ignored) {}
        }
        return out;
    }

    Custom custom(String id) { for (Custom c : list()) if (c.id.equals(id)) return c; return null; }

    boolean removeCustom(String id) {
        if (id == null || !id.matches("own-[0-9a-f]{12}")) return false;
        boolean a = new File(dir, id + ".safetensors").delete(), b = new File(dir, id + ".json").delete();
        new File(dir, id + ".safetensors" + COMPACT).delete(); new File(dir, id + ".safetensors" + COMPACT + ".ok").delete();
        return a || b;
    }

    /**
     * A pack that runs an own checkpoint with the support files (VAE, LCM LoRA, preview) of the matching built-in pack.
     * Returns null when the matching support pack is not installed yet.
     */
    ImageCatalog.Pack packFor(Custom c) {
        ImageCatalog.Pack base = ImageCatalog.find(c.family.equals("sdxl") ? "realistic-sdxl" : "realistic-sd15");
        ImageCatalog.Pack anime = ImageCatalog.find("anime-sdxl");
        if (base == null) return null;
        List<ImageCatalog.FileSpec> files = new ArrayList<>();
        files.add(new ImageCatalog.FileSpec(ImageCatalog.CHECKPOINT, "local/own", "0000000000000000000000000000000000000000", c.fileName(), c.size, c.sha256, c.fileName()));
        for (ImageCatalog.FileSpec f : base.files) if (!f.role.equals(ImageCatalog.CHECKPOINT)) files.add(f);
        // SDXL: the LCM LoRA ships with the anime pack.
        if (c.family.equals("sdxl") && anime != null && anime.file(ImageCatalog.LORA) != null && ready(anime.file(ImageCatalog.LORA))) files.add(anime.file(ImageCatalog.LORA));
        for (ImageCatalog.FileSpec f : files) if (f != files.get(0) && !ready(f)) return null;
        List<ImageCatalog.Mode> modes = new ArrayList<>();
        boolean lcm = files.stream().anyMatch(f -> f.role.equals(ImageCatalog.LORA));
        int w = c.family.equals("sdxl") ? 640 : 512, h = c.family.equals("sdxl") ? 960 : 768;  // SDXL: tested peak 4.9 GB at 640×960
        if (lcm) modes.add(new ImageCatalog.Mode("fast", "Fast", "Schnell", c.family.equals("sdxl") ? 4 : 6, 1.5f, "lcm", "discrete", w, h, true));  // SDXL: DMD2 4-step LoRA
        modes.add(new ImageCatalog.Mode("quality", "Quality", "Qualität", 25, 5.0f, "dpm++2m", "karras", w, h, false));
        return new ImageCatalog.Pack(c.id, c.label, c.family.equals("sdxl") ? "sdxl" : "sd1", c.family.equals("sdxl") ? 7500 : 4000,
            Lang.t("Own model", "Eigenes Modell"), "", "", files, modes);
    }

    // ------------------------------------------------------------------------------------------ helpers

    private static byte[] readAll(File f, int limit) throws IOException {
        if (f.length() > limit) throw new IOException("File too large.");
        try (InputStream in = new FileInputStream(f)) { return in.readAllBytes(); }
    }

    private static void writeAtomic(File target, byte[] data) throws IOException {
        File tmp = new File(target.getPath() + ".tmp");
        try (FileOutputStream out = new FileOutputStream(tmp)) { out.write(data); out.getFD().sync(); }
        if (!tmp.renameTo(target)) { tmp.delete(); throw new IOException("Cannot write " + target.getName()); }
    }

}
