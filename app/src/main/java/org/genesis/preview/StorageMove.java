package org.genesis.preview;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.function.BooleanSupplier;

/** Update 34: moving folders between the phone and the memory card. Plain file logic, tested on the build computer. */
final class StorageMove {
    private StorageMove() {}
    static final long RESERVE = 512L * 1024 * 1024;
    interface Progress { void update(long done, long total); }

    static long size(File f) {
        if (f == null || !f.exists()) return 0;
        if (f.isFile()) return f.length();
        long n = 0; File[] list = f.listFiles();
        if (list != null) for (File x : list) n += size(x);
        return n;
    }

    /** Bytes that still have to be copied (files already complete at the target are not counted). */
    static long pending(File from, File to) {
        if (!from.exists()) return 0;
        if (from.isFile()) return to.isFile() && to.length() == from.length() ? 0 : from.length();
        long n = 0; File[] list = from.listFiles();
        if (list != null) for (File x : list) n += pending(x, new File(to, x.getName()));
        return n;
    }

    static long moveAll(File fromRoot, File toRoot, String[] names, BooleanSupplier cancelled, Progress progress) throws IOException {
        long total = 0;
        for (String n : names) total += pending(new File(fromRoot, n), new File(toRoot, n));
        if (!toRoot.isDirectory() && !toRoot.mkdirs()) throw new IOException(Lang.t("The target folder cannot be created.", "Der Zielordner kann nicht angelegt werden."));
        if (toRoot.getUsableSpace() < total + RESERVE)
            throw new IOException(Lang.t("Not enough free space at the target: needs ", "Am Ziel ist zu wenig Platz: benötigt ") + (total + RESERVE) / (1024 * 1024) + " MB.");
        long[] done = {0};
        // Copy everything first; originals are removed only after every copy is complete.
        for (String n : names) copyTree(new File(fromRoot, n), new File(toRoot, n), cancelled, progress, done, total);
        for (String n : names) removeCopied(new File(fromRoot, n), new File(toRoot, n));
        return total;
    }

    private static void copyTree(File from, File to, BooleanSupplier cancelled, Progress progress, long[] done, long total) throws IOException {
        if (!from.exists()) return;
        if (from.isDirectory()) {
            if (!to.isDirectory() && !to.mkdirs()) throw new IOException(Lang.t("A folder cannot be created at the target.", "Ein Ordner kann am Ziel nicht angelegt werden."));
            File[] list = from.listFiles();
            if (list != null) for (File x : list) copyTree(x, new File(to, x.getName()), cancelled, progress, done, total);
            return;
        }
        if (to.isFile() && to.length() == from.length()) return;
        File part = new File(to.getParentFile(), to.getName() + ".moving");
        byte[] buffer = new byte[1 << 20];
        try (InputStream in = new FileInputStream(from); OutputStream out = new FileOutputStream(part)) {
            int n;
            while ((n = in.read(buffer)) > 0) {
                if (cancelled != null && cancelled.getAsBoolean()) throw new IOException(Lang.t("Stopped. Nothing was lost; you can continue later.", "Gestoppt. Nichts ging verloren; du kannst später fortsetzen."));
                out.write(buffer, 0, n); done[0] += n;
                if (progress != null) progress.update(done[0], total);
            }
            if (out instanceof FileOutputStream) ((FileOutputStream) out).getFD().sync();
        } catch (IOException e) { part.delete(); throw e; }
        if (part.length() != from.length() || !part.renameTo(to)) { part.delete(); throw new IOException(Lang.t("A file could not be copied completely.", "Eine Datei konnte nicht vollständig kopiert werden.")); }
    }

    /** Deletes an original only when its complete copy exists. */
    private static void removeCopied(File from, File to) {
        if (!from.exists()) return;
        if (from.isDirectory()) {
            File[] list = from.listFiles();
            if (list != null) for (File x : list) removeCopied(x, new File(to, x.getName()));
            File[] left = from.listFiles();
            if (left != null && left.length == 0) from.delete();
            return;
        }
        if (to.isFile() && to.length() == from.length()) from.delete();
    }
}
