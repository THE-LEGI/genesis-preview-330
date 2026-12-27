package org.genesis.preview;

import android.content.Context;
import android.os.Environment;
import java.io.File;
import java.io.IOException;
import java.util.function.BooleanSupplier;

/**
 * Update 34: where the large data lives. The owner may keep picture models and the encrypted gallery
 * on the memory card (GENESIS's own folder there, no extra permission). Gallery files stay encrypted
 * with the phone key. When the card is missing GENESIS keeps working from the phone and tidies up
 * once the card is back.
 */
final class StorageHome {
    private StorageHome() {}
    static final String PREF = "genesis-storage-home", KEY = "card";
    /** Folders that may live on the card. */
    static final String[] BIG = {"picture-models", "genesis-media", "languages", "guests"};
    static final String COPIES = "memory-copies", SCREEN = "screen-inbox";

    /** Update 78: a copy of her memory on the card every day. As long as nobody has chosen, it goes with the choice for the files. */
    static boolean daily(Context c) { return c.getSharedPreferences(PREF, 0).getBoolean("daily", wanted(c)); }
    static void daily(Context c, boolean on) { c.getSharedPreferences(PREF, 0).edit().putBoolean("daily", on).apply(); }

    static final long QUIET_LIMIT = 200L * 1024 * 1024;
    interface Progress { void update(long done, long total); }
    /** Large data still on the phone although the card is chosen. */
    static long leftOnPhone(Context c) { long n = 0; for (String name : BIG) n += StorageMove.size(new File(c.getFilesDir(), name)); return n; }

    /** GENESIS's own folder on a mounted removable card, or null. */
    static File card(Context c) {
        try {
            for (File f : c.getExternalFilesDirs(null)) {
                if (f == null) continue;
                try {
                    if (Environment.isExternalStorageRemovable(f) && Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState(f))
                        && (f.isDirectory() || f.mkdirs())) return f;
                } catch (RuntimeException ignored) {}
            }
        } catch (RuntimeException ignored) {}
        return null;
    }

    static boolean wanted(Context c) { return c.getSharedPreferences(PREF, 0).getBoolean(KEY, false); }
    static void want(Context c, boolean card) { c.getSharedPreferences(PREF, 0).edit().putBoolean(KEY, card).commit(); }

    /** Folder for one kind of large data: on the card when chosen and present, otherwise on the phone. */
    static File dir(Context c, String name) {
        File card = wanted(c) ? card(c) : null;
        return new File(card != null ? card : c.getFilesDir(), name);
    }

    /** Moves the large folders to the card or back. Safe to repeat after a stop or failure. */
    static long move(Context c, boolean toCard, BooleanSupplier cancelled, Progress progress) throws IOException {
        File card = card(c);
        if (card == null) throw new IOException(Lang.t("No memory card found. Insert the card and try again.", "Keine Speicherkarte gefunden. Karte einlegen und erneut versuchen."));
        if (Guests.working()) throw new IOException(Lang.t("A model for my team is being loaded. Try again when it is there.", "Gerade wird ein Modell für mein Team geladen. Versuch es noch einmal, wenn es da ist."));
        File from = toCard ? c.getFilesDir() : card, to = toCard ? card : c.getFilesDir();
        if (!LangPacks.moving()) throw new IOException(Lang.t("A programming language is being loaded. Try again when it is there.", "Gerade wird eine Programmiersprache geladen. Versuch es noch einmal, wenn sie da ist."));
        try {
            long moved = moveAll(from, to, BIG, cancelled, progress);
            want(c, toCard);
            return moved;
        } finally { LangPacks.moved(); }
    }

    /** Files created on the phone while the card was away go to the card. Quiet; returns bytes moved. */
    static long adopt(Context c, BooleanSupplier cancelled) {
        if (!wanted(c)) return 0;
        File card = card(c);
        if (card == null) return 0;
        // Only small leftovers are tidied silently; a large amount is moved by the owner, with progress and Stop.
        if (leftOnPhone(c) > QUIET_LIMIT || Guests.working() || !LangPacks.moving()) return 0;
        try { return moveAll(c.getFilesDir(), card, BIG, cancelled, null); } catch (IOException e) { return 0; } finally { LangPacks.moved(); }
    }

    static long size(File f) { return StorageMove.size(f); }
    static long moveAll(File fromRoot, File toRoot, String[] names, BooleanSupplier cancelled, Progress progress) throws IOException {
        return StorageMove.moveAll(fromRoot, toRoot, names, cancelled, progress == null ? null : progress::update);
    }
}
