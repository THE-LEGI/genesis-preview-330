package org.genesis.preview;

import java.io.File;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;

/** Update 34: model paths, moving data to the memory card, and the rules for learning from the screen. */
public final class Update34Test {
    static int n;
    static final String[] BIG = {"picture-models", "genesis-media"};
    static void ok(boolean v, String label) { if (!v) throw new AssertionError(label); n++; System.out.println("PASS " + label); }
    static void write(File f, int bytes) throws Exception { f.getParentFile().mkdirs(); byte[] b = new byte[bytes]; new java.util.Random(bytes).nextBytes(b); Files.write(f.toPath(), b); }

    public static void main(String[] a) throws Exception {
        File tmp = Files.createTempDirectory("u34").toFile();
        // The phone reaches the app folder under two names; both must lead to the same spelling.
        File real = new File(tmp, "data/data/app/files/picture-models"); real.mkdirs();
        File alias = new File(tmp, "user0"); Files.createSymbolicLink(alias.toPath(), new File(tmp, "data/data/app").toPath());
        write(new File(real, "model.gguf"), 10);
        String root = ImageEngine.canonical(new File(alias, "files/picture-models"));
        String viaAlias = ImageEngine.real(new File(alias, "files/picture-models/model.gguf").getAbsolutePath());
        ok(viaAlias.startsWith(root + "/"), "a model reached through the second folder name is inside the model folder");
        ok(ImageEngine.real(new File(alias, "files/picture-models/new.gguf").getAbsolutePath()).startsWith(root + "/"), "also for a file that does not exist yet");
        ok(ImageEngine.real("").isEmpty() && ImageEngine.real(null).isEmpty(), "empty paths stay empty");
        ok(!ImageEngine.real(new File(alias, "files/picture-models/../secret").getAbsolutePath()).startsWith(root + "/"), "leaving the folder is still outside");

        File phone = new File(tmp, "phone"), card = new File(tmp, "card");
        write(new File(phone, "picture-models/a.gguf"), 3_000_000); write(new File(phone, "picture-models/sub/b.bin"), 1234);
        write(new File(phone, "genesis-media/picture-1.gm"), 50_000); write(new File(phone, "other/keep.txt"), 10);
        long before = StorageMove.size(new File(phone, "picture-models")) + StorageMove.size(new File(phone, "genesis-media"));
        long[] seen = {0};
        long moved = StorageMove.moveAll(phone, card, BIG, () -> false, (d, t) -> seen[0] = d);
        ok(moved == before && seen[0] == before, "everything is counted and reported");
        ok(new File(card, "picture-models/a.gguf").length() == 3_000_000 && new File(card, "picture-models/sub/b.bin").length() == 1234 && new File(card, "genesis-media/picture-1.gm").isFile(), "files arrive complete");
        ok(!new File(phone, "picture-models/a.gguf").exists() && !new File(phone, "genesis-media").exists(), "originals are removed after the copy");
        ok(new File(phone, "other/keep.txt").isFile(), "other data is not touched");
        ok(StorageMove.moveAll(phone, card, BIG, () -> false, null) == 0, "repeating does nothing");
        // Stopping half way loses nothing and can be continued.
        write(new File(card, "picture-models/big.gguf"), 5_000_000);
        int[] calls = {0};
        boolean stopped = false;
        try { StorageMove.moveAll(card, phone, BIG, () -> ++calls[0] > 2, null); } catch (java.io.IOException e) { stopped = true; }
        ok(stopped, "a stop is reported");
        ok(new File(card, "picture-models/big.gguf").length() == 5_000_000 && new File(card, "picture-models/a.gguf").isFile(), "after a stop the originals are still complete");
        File[] parts = new File(phone, "picture-models").listFiles((d, name) -> name.endsWith(".moving"));
        ok(parts == null || parts.length == 0, "no half files are left behind");
        StorageMove.moveAll(card, phone, BIG, () -> false, null);
        ok(new File(phone, "picture-models/big.gguf").length() == 5_000_000 && !new File(card, "picture-models/big.gguf").exists(), "continuing finishes the move");

        Set<String> none = new HashSet<>(), mine = new HashSet<>(); mine.add("com.game.fun");
        for (String p : new String[] {"com.android.chrome", "com.google.android.youtube", "com.supercell.clashofclans", "org.mozilla.firefox", "com.instagram.android", "com.google.android.googlequicksearchbox"})
            ok(ScreenPolicy.readable(p, none, false), "ordinary app is read: " + p);
        for (String p : new String[] {"de.sparkasse.app", "com.paypal.android.p2pmobile", "com.x8bit.bitwarden", "com.google.android.apps.authenticator2", "com.samsung.android.honeyboard", "com.android.systemui", "org.genesis.preview",
                "com.commerzbank.photoTAN", "de.number26.android", "com.binance.dev", "com.android.settings", "com.samsung.android.samsungpass", "", "not a package"})
            ok(!ScreenPolicy.readable(p, none, true), "never read, even with everything allowed: " + p);
        for (String p : new String[] {"com.whatsapp", "org.telegram.messenger", "com.google.android.gm", "com.google.android.apps.messaging", "com.sec.android.gallery3d"}) {
            ok(!ScreenPolicy.readable(p, none, false), "private app skipped by default: " + p);
            ok(ScreenPolicy.readable(p, none, true), "private app read only after the owner allowed it: " + p);
        }
        ok(!ScreenPolicy.readable("com.game.fun", mine, true) && ScreenPolicy.readable("com.game.other", mine, false), "the owner's own block list is respected");
        ok(ScreenPolicy.sensitiveScreen("Welcome back\nEnter your password") && ScreenPolicy.sensitiveScreen("Bitte PIN eingeben") && ScreenPolicy.sensitiveScreen("Your verification code"), "screens asking for secrets are skipped");
        ok(!ScreenPolicy.sensitiveScreen("How volcanoes form and why lava glows"), "ordinary reading is kept");
        ok(ScreenPolicy.label("Chrome <b>", "com.android.chrome").equals("Chrome b") && ScreenPolicy.label("", "com.android.chrome").equals("com.android.chrome") && ScreenPolicy.label("x".repeat(200), "p").length() == 60, "app names are made safe");
        ok(ScreenPolicy.line("  Hello\u00a0 world \t ").equals("Hello world") && ScreenPolicy.line("x").isEmpty() && ScreenPolicy.line(null).isEmpty() && ScreenPolicy.line("y".repeat(5000)).length() == 1500, "lines are cleaned and bounded");
        ok(ScreenPolicy.due(100_000, 0, 200, false) && !ScreenPolicy.due(100_000, 95_000, 200, false) && ScreenPolicy.due(104_000, 95_000, 200, false), "at most one note every few seconds per app");
        ok(!ScreenPolicy.due(200_000, 0, 20, false) && !ScreenPolicy.due(200_000, 0, 200, true), "tiny or unchanged screens are not noted");
        System.out.println(n + " Update 34 Java checks passed");
    }
}
