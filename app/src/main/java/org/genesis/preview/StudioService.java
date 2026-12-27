package org.genesis.preview;

import android.app.*;
import android.content.*;
import android.graphics.Bitmap;
import android.os.*;
import java.io.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Creation studio worker (Update 31). Runs jobs the owner started (pictures, upscales, picture model downloads,
 * videos) one after another while GENESIS is in the background. Always visible as a notification with progress and
 * a cancel button; it stops itself as soon as the queue is empty. Notifications never show the prompt.
 */
public final class StudioService extends Service {
    static final String RUN = "org.genesis.preview.studio.RUN", CANCEL = "org.genesis.preview.studio.CANCEL";
    private static final String CHANNEL = "genesis_studio", DONE_CHANNEL = "genesis_studio_done";
    private static final int NOTICE = 31001, DONE_NOTICE = 31002, FAILED_NOTICE = 31004;
    static final long JOB_LIMIT_MS = 90L * 60 * 1000;

    /** Shared queue: the app adds jobs and watches them; the service works through them. */
    static final StudioJobs JOBS = new StudioJobs();

    /** A picture request. Prompts are checked again here before anything runs. */
    static final class PictureTask {
        String packId = "realistic-sd15", modeId = "fast", styleId = "auto", prompt = "", negative = "";
        long seed = -1; int upscale = 0, width = 0, height = 0;
        /** High resolution in two stages: enlarge, then a short pass that paints new detail ("hires fix"). */
        boolean hires;
        byte[] sourceRgb; int sourceWidth, sourceHeight; float strength = 0.6f;
    }
    static final class UpscaleTask { String itemId; int factor = 2; /** Update 71: a picture from a website instead of one from the gallery. */ byte[] data; String name, from; /** Update 78: where that picture was saved, so it can be opened. */ PictureSaver.Saved kept; }
    /** A pack of ImageCatalog, or (Update 78) a model of ModelCatalog: her language model or her memory model. See {@link Loads}. */
    static final class DownloadTask {
        String packId;
        /** The owner allowed mobile data for it. */ volatile boolean mobile;
        /** It waits until there is Wi-Fi, or any internet at all. */ volatile boolean waits;
    }
    /** Videos are rendered by {@link VideoEngine}; the task carries its own renderer. */
    interface VideoTask { MediaVault.Item render(Context c, MediaVault vault, StudioJobs.Job job, StudioJobs jobs) throws IOException; }

    /** Update 78: one thread for what is made, one for what is loaded. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor(), loader = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private PowerManager.WakeLock wake; private long held;
    private volatile boolean making; private boolean loading, painted;
    private long lastNotice;
    private final StudioJobs.Listener listener = j -> main.post(this::notice);

    /** Adds a job and wakes the worker. Returns null when the queue is full or the service cannot start. */
    static StudioJobs.Job submit(Context c, String kind, String title, Object payload) {
        boolean needed = payload instanceof DownloadTask && needed(((DownloadTask) payload).packId);
        StudioJobs.Job j = JOBS.add(kind, title, payload, System.currentTimeMillis(), needed);
        if (j == null) return null;
        try {
            Intent i = new Intent(c, StudioService.class).setAction(RUN);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i); else c.startService(i);
        } catch (RuntimeException e) {
            JOBS.fail(j, Lang.t("Android did not allow the background studio to start. Open GENESIS and try again.",
                "Android hat das Hintergrund-Studio nicht starten lassen. Öffne GENESIS und versuche es erneut."), System.currentTimeMillis());
        }
        return j;
    }

    /** A picture that was asked for after this download may need it. */
    private static boolean needed(String id) { Loads.Kind k = Loads.kind(id); return k == Loads.Kind.PAINTER || k == Loads.Kind.SHARPENER; }

    static void cancel(long id) {
        StudioJobs.Job j = JOBS.find(id);
        if (JOBS.cancel(id, System.currentTimeMillis()) && j != null && j.state == StudioJobs.State.RUNNING && !j.loads()) ImageEngine.cancel();
    }

    static File modelDir(Context c) { return StorageHome.dir(c, "picture-models"); }

    @Override public void onCreate() {
        super.onCreate();
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = getSystemService(NotificationManager.class);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, Lang.t("GENESIS creation studio", "GENESIS Kreativstudio"), NotificationManager.IMPORTANCE_LOW));
            nm.createNotificationChannel(new NotificationChannel(DONE_CHANNEL, Lang.t("GENESIS creations ready", "GENESIS Werke fertig"), NotificationManager.IMPORTANCE_DEFAULT));
        }
        JOBS.listen(listener);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        try {
            if (Build.VERSION.SDK_INT >= 34) startForeground(OneNotice.ID, OneNotice.top(OneNotice.STUDIO, notification()), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
            else startForeground(OneNotice.ID, OneNotice.top(OneNotice.STUDIO, notification()));
        } catch (RuntimeException e) { JOBS.cancelAll(System.currentTimeMillis()); stopSelf(); return START_NOT_STICKY; }
        if (intent != null && CANCEL.equals(intent.getAction())) {
            StudioJobs.Job r = JOBS.running();
            if (r != null) cancel(r.id);
        }
        pump();
        return START_NOT_STICKY;
    }

    /** Gives both lanes their next job. The picture engine leaves the memory as soon as nothing is made any more. */
    private void pump() {
        long now = System.currentTimeMillis(); StudioJobs.Job make = making ? null : JOBS.start(now, false), load = loading ? null : JOBS.start(now, true);
        if (make != null) { making = painted = true; work(worker, make); }
        if (load != null) { loading = true; work(loader, load); }
        if (!making && painted) { painted = false; ImageEngine.release(); }
        finishIfIdle();
    }
    private void work(ExecutorService lane, StudioJobs.Job j) {
        acquireWake();
        notice();
        lane.execute(() -> {
            try { run(j); }
            catch (IOException | RuntimeException | OutOfMemoryError e) {
                boolean stopped = e instanceof IOException && ImageEngine.cancelled((IOException) e);
                String msg = !stopped ? friendly(e) : j.cancel.get() ? "" : Lang.t("This took more than " + JOB_LIMIT_MS / 60000 + " minutes, so I stopped it.", "Das hat länger als " + JOB_LIMIT_MS / 60000 + " Minuten gedauert, deshalb habe ich es beendet.");
                JOBS.fail(j, msg, System.currentTimeMillis());
            }
            main.post(() -> {
                if (j.loads()) loading = false; else making = false; if (!making && !loading) releaseWake();
                if (j.state == StudioJobs.State.DONE || j.state == StudioJobs.State.FAILED) announce(j);
                pump();
            });
        });
    }

    private void finishIfIdle() {
        if (making || loading || JOBS.busy()) return;
        stopForeground(true); OneNotice.clear(this, OneNotice.STUDIO);
        stopSelf();
    }

    // ------------------------------------------------------------------------------------------ jobs

    private void run(StudioJobs.Job j) throws IOException {
        MediaVault vault = MediaKeys.vault(this);
        switch (j.kind) {
            case StudioJobs.PICTURE: picture(j, (PictureTask) j.payload, vault); break;
            case StudioJobs.UPSCALE: upscaleItem(j, (UpscaleTask) j.payload, vault); break;
            case StudioJobs.DOWNLOAD: download(j, (DownloadTask) j.payload); break;
            case StudioJobs.VIDEO: {
                MediaVault.Item item = ((VideoTask) j.payload).render(this, vault, j, JOBS);
                JOBS.done(j, item.id, System.currentTimeMillis()); break;
            }
            default: throw new IOException("Unknown job.");
        }
    }

    private ImageCatalog.Pack pack(ImageModels models, String id) throws IOException {
        ImageCatalog.Pack p = ImageCatalog.find(id);
        if (p == null) {
            ImageModels.Custom c = models.custom(id);
            p = c == null ? null : models.packFor(c);
        }
        if (p == null || p.modes.isEmpty()) throw new IOException(Lang.t("This picture model is not available.", "Dieses Bildmodell ist nicht verfügbar."));
        if (ImageCatalog.find(id) != null && !models.installed(p))
            throw new IOException(Lang.t("I need this picture model first. Load it under Settings → Plugins → Picture models.", "Ich brauche zuerst dieses Bildmodell. Lade es unter Einstellungen → Plugins → Bildmodelle."));
        return p;
    }

    private void checkMemory(ImageCatalog.Pack p) throws IOException {
        ActivityManager am = getSystemService(ActivityManager.class);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        am.getMemoryInfo(mi);
        long totalMb = mi.totalMem / 1048576, freeMb = mi.availMem / 1048576;
        if (totalMb < p.minRamMb - 600)
            throw new IOException(Lang.t("This model needs about " + p.minRamMb / 1000 + " GB RAM; this phone has " + totalMb / 1000 + " GB.",
                "Dieses Modell braucht etwa " + p.minRamMb / 1000 + " GB RAM; dieses Handy hat " + totalMb / 1000 + " GB."));
        long need = p.sdxl() ? 3600 : 2200;
        if (freeMb < need && mi.lowMemory)
            throw new IOException(Lang.t("Not enough free memory right now. Close other apps and try again.",
                "Gerade ist zu wenig Speicher frei. Schließe andere Apps und versuche es erneut."));
    }

    /** Update 78: the chat model stays loaded for minutes after an answer. Together with a picture model it is too much for most phones, and Android would close Gen.
     *  An answer that is being written is finished first; the chat model loads again with the next message. Phones with 16 GB can hold both. */
    private void makeRoom(StudioJobs.Job j) throws IOException {
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo(); getSystemService(ActivityManager.class).getMemoryInfo(mi);
        if (!NativeChat.AVAILABLE || mi.totalMem > 13L * 1024 * 1024 * 1024) return;
        JOBS.progress(j, Lang.t("Making room in the memory…", "Mache Platz im Speicher…"), -1);
        PaperEyes.aside(); PaperEyes.back(); SelfWork.handOver(20_000); NativeChat.release();                  // her own step ends first
        if (j.cancel.get()) throw new IOException("cancelled");
    }

    private void picture(StudioJobs.Job j, PictureTask t, MediaVault vault) throws IOException {
        ImageModels models = new ImageModels(modelDir(this));
        ImageCatalog.Pack p = pack(models, t.packId);
        ImageCatalog.Mode mode = p.mode(t.modeId);
        ImageStyles.Style style = ImageStyles.find(t.styleId);
        ImageStyles.Recipe recipe = ImageStyles.recipe(p, style, t.prompt, t.negative, t.sourceRgb != null);
        if (!recipe.allowed()) throw new IOException(recipe.refusal);
        makeRoom(j); checkMemory(p);
        JOBS.progress(j, Lang.t("Loading the picture model…", "Lade das Bildmodell…"), -1);
        String problem = ImageEngine.load(models.dir());
        if (problem != null) throw new IOException(problem);

        ImageEngine.Request r = new ImageEngine.Request();
        ImageCatalog.FileSpec vae = p.file(ImageCatalog.VAE), preview = p.file(ImageCatalog.PREVIEW), lora = p.file(ImageCatalog.LORA);
        if (p.sdxl()) {
            // SDXL in 16-bit peaked at 6.8 GB (measured); the 8-bit copy with the VAE built in needs about 4.3 GB.
            if (!models.compactReady(p.file(ImageCatalog.CHECKPOINT)))
                JOBS.progress(j, Lang.t("Preparing the model once (a few minutes)…", "Bereite das Modell einmalig vor (einige Minuten)…"), -1);
            r.model = models.compactFor(p, ImageCatalog.find(p.id) != null,
                (model, v, out) -> ImageEngine.convert(model.getAbsolutePath(), v == null ? "" : v.getAbsolutePath(), out.getAbsolutePath(), ImageEngine.threads())).getAbsolutePath();
            if (j.cancel.get()) throw new IOException("cancelled");
            r.vae = "";
            JOBS.progress(j, Lang.t("Loading the picture model…", "Lade das Bildmodell…"), -1);
        } else {
            r.model = models.file(p.file(ImageCatalog.CHECKPOINT)).getAbsolutePath();
            r.vae = vae == null ? "" : models.file(vae).getAbsolutePath();
        }
        r.preview = preview == null ? "" : models.file(preview).getAbsolutePath();
        r.weightType = "";
        if (mode.lcm && lora != null) { r.loras = new String[] {models.file(lora).getAbsolutePath()}; r.loraStrengths = new float[] {1f}; }
        r.prompt = recipe.positive; r.negative = recipe.negative;
        r.width = t.width > 0 ? t.width : mode.width; r.height = t.height > 0 ? t.height : mode.height;
        r.steps = mode.steps; r.cfg = mode.cfg; r.sampler = mode.sampler; r.scheduler = mode.scheduler;
        r.seed = t.seed >= 0 ? t.seed : (new java.security.SecureRandom().nextLong() & 0x7fffffffL);
        r.threads = ImageEngine.threads();
        // Tiled decoding: measured 4.2 GB instead of 4.9 GB peak for SDXL at 640×960 (decoding takes longer).
        r.vaeTiling = p.sdxl();
        if (t.hires && t.sourceRgb == null) {
            // Research basis: generate at the model's native size, then enlarge and refine (fewer distortions and far less
            // memory than generating directly at the large size). Uses the 2× ESRGAN upscaler when installed, otherwise Lanczos.
            r.hiresWidth = Math.min(2048, r.width * 2) / 8 * 8; r.hiresHeight = Math.min(2048, r.height * 2) / 8 * 8;
            // Only the 2× ESRGAN (the 4× model would first build a 16× larger picture); without it, Lanczos.
            ImageCatalog.Pack x2 = ImageCatalog.find("upscaler-x2");
            ImageCatalog.Pack up = x2 != null && models.installed(x2) ? x2 : null;
            r.hiresModel = up == null ? "" : models.file(up.file(ImageCatalog.UPSCALER)).getAbsolutePath();
            r.hiresSteps = mode.lcm ? 3 : 8; r.hiresStrength = 0.35f; r.vaeTiling = true;
        }
        if (t.sourceRgb != null) { r.sourceRgb = t.sourceRgb; r.sourceWidth = t.sourceWidth; r.sourceHeight = t.sourceHeight; r.strength = t.strength; }

        final long deadline = SystemClock.elapsedRealtime() + JOB_LIMIT_MS;
        final long[] lastDone = {0}; final int[] pass = {0};
        // Enlarging afterwards takes longer than painting, four times as large much longer; the bar leaves room for it.
        final ImageCatalog.Pack bigger = t.upscale == 2 || t.upscale == 4 ? ImageCatalog.find(t.upscale == 4 ? "upscaler-x4" : "upscaler-x2") : null;
        final float paint = bigger == null || !models.installed(bigger) ? 1f : t.upscale == 4 ? 0.2f : 0.4f;
        ImageEngine.Listener l = new ImageEngine.Listener() {
            @Override public void step(String stage, long done, long total, float stepSeconds) {
                if (j.cancel.get() || SystemClock.elapsedRealtime() > deadline) { ImageEngine.cancel(); return; }
                if (stage != null && stage.contains("sampl") && total > 0) {
                    // With high resolution there is a second, shorter painting pass at the large size.
                    if (done < lastDone[0]) pass[0]++;
                    lastDone[0] = done;
                    boolean two = r.hiresWidth > 0;
                    float from = !two ? 0.05f : pass[0] == 0 ? 0.05f : 0.55f, span = !two ? 0.85f : 0.4f;
                    String what = pass[0] == 0 ? Lang.t("Painting · step ", "Male · Schritt ") : Lang.t("Adding detail at high resolution · step ", "Male Details in hoher Auflösung · Schritt ");
                    JOBS.progress(j, what + done + " / " + total, paint * (from + span * done / total));
                }
                else if (stage != null && stage.contains("decode")) JOBS.progress(j, Lang.t("Finishing details…", "Feinschliff…"), paint * 0.92f);
                else if (stage != null && stage.contains("load")) JOBS.progress(j, Lang.t("Loading the picture model…", "Lade das Bildmodell…"), paint * 0.02f);
            }
            @Override public void preview(byte[] rgb, int width, int height) { JOBS.preview(j, rgb, width, height); }
        };
        ImageEngine.Picture pic = ImageEngine.generate(r, l);
        if (j.cancel.get()) throw new IOException("cancelled");
        // A finished picture is never thrown away because sharpening is not possible: it is kept at normal size.
        boolean unsharpened = false;
        if (t.upscale == 2 || t.upscale == 4) {
            if (bigger != null && models.installed(bigger) && (long) pic.width * t.upscale * pic.height * t.upscale <= 4096L * 4096) { pic = upscale(j, models, pic, t.upscale, paint); if (j.cancel.get()) throw new IOException("cancelled"); }
            else unsharpened = true;
        }
        JSONObject extra = new JSONObject();
        try {
            if (unsharpened) extra.put("unsharpened", true);
            // Update 78: what the owner had chosen, so "Same again" and "Change description" can offer all of it again.
            extra.put("avoid", t.negative).put("format", t.width > 0 ? t.width + "x" + t.height : "").put("sharpen", t.upscale);
            extra.put("pack", p.id).put("mode", mode.id).put("style", style.id).put("seed", r.seed).put("width", pic.width).put("height", pic.height)
                .put("steps", r.steps).put("hires", r.hiresWidth > 0).put("adult", recipe.adult).put("seconds", (System.currentTimeMillis() - j.startedAt) / 1000);
        } catch (org.json.JSONException ignored) {}
        MediaVault.Item item = store(vault, pic, t.prompt, extra);
        JOBS.done(j, item.id, System.currentTimeMillis());
    }

    /** Update 78: a large picture is enlarged square by square, and each finished square moves the bar on from {@code from} (what was painted before; 0 when nothing was). */
    private ImageEngine.Picture upscale(StudioJobs.Job j, ImageModels models, ImageEngine.Picture in, int factor, float from) throws IOException {
        ImageCatalog.Pack up = ImageCatalog.find(factor == 4 ? "upscaler-x4" : "upscaler-x2");
        if (up == null || !models.installed(up))
            throw new IOException(Lang.t("Download the " + factor + "× upscaler first.", "Lade zuerst den " + factor + "×-Hochskalierer herunter."));
        if ((long) in.width * factor * in.height * factor > 4096L * 4096)
            throw new IOException(Lang.t("The result would be too large. Use 2× instead.", "Das Ergebnis wäre zu groß. Nimm stattdessen 2×."));
        final String what = Lang.t("Enlarging ", "Vergrößere ") + factor + "×"; JOBS.progress(j, what + "…", from > 0 ? from : -1);
        String problem = ImageEngine.load(models.dir());
        if (problem != null) throw new IOException(problem);
        return ImageEngine.upscale(models.file(up.file(ImageCatalog.UPSCALER)).getAbsolutePath(), in, ImageEngine.threads(), new ImageEngine.Listener() {
            @Override public void step(String stage, long done, long total, float seconds) {
                if (j.cancel.get()) { ImageEngine.cancel(); return; }
                if (!"tiling".equals(stage) || total <= 0) return;
                if (done <= 0) JOBS.progressFrom(j, what + "…", from, System.currentTimeMillis()); else JOBS.progress(j, what + " · " + done + " / " + total, from + (0.99f - from) * done / total);
            }
            @Override public void preview(byte[] rgb, int width, int height) {}
        });
    }

    private void upscaleItem(StudioJobs.Job j, UpscaleTask t, MediaVault vault) throws IOException {
        final boolean web = t.data != null;
        MediaVault.Item src = web ? null : vault.meta(t.itemId);
        if (src != null && !MediaVault.PICTURE.equals(src.kind)) throw new IOException("Not a picture.");
        byte[] png = web ? t.data : vault.readBytes(t.itemId, 64L * 1024 * 1024); t.data = null;
        Bitmap b = android.graphics.BitmapFactory.decodeByteArray(png, 0, png.length); if (web) b = Upright.turn(b, Upright.way(png));      // a photo from a website can lie on its side; the new file no longer says so
        if (b == null) throw new IOException(Lang.t("The picture could not be read.", "Das Bild konnte nicht gelesen werden."));
        int[] argb = new int[b.getWidth() * b.getHeight()];
        b.getPixels(argb, 0, b.getWidth(), 0, 0, b.getWidth(), b.getHeight());
        ImageEngine.Picture in = new ImageEngine.Picture(ImageEngine.rgb(argb), b.getWidth(), b.getHeight());
        b.recycle();
        makeRoom(j); ImageEngine.Picture out = upscale(j, new ImageModels(modelDir(this)), in, t.factor, 0f);
        if (j.cancel.get()) throw new IOException("cancelled");      // sharpening itself cannot be broken off; its result is not kept then
        if (web) {
            // Update 71: a sharpened website picture is saved like any download: Pictures/GENESIS/Web/<website> on the phone's storage, not in the Create gallery.
            Bitmap big = Bitmap.createBitmap(ImageEngine.argb(out.rgb, out.width, out.height), out.width, out.height, Bitmap.Config.ARGB_8888);
            String base = String.valueOf(t.name).replaceAll("\\.[A-Za-z0-9]{2,5}$", "").replaceAll("[^A-Za-z0-9 _.()+-]", "_").trim(); if (base.isEmpty()) base = "picture"; if (base.length() > 80) base = base.substring(0, 80);
            java.io.File tmp = java.io.File.createTempFile("sharp", ".png", getCacheDir());
            try {
                try (java.io.FileOutputStream f = new java.io.FileOutputStream(tmp)) { if (!big.compress(Bitmap.CompressFormat.PNG, 100, f)) throw new IOException("PNG encoding failed."); }
                finally { big.recycle(); }
                PictureSaver.Saved kept = PictureSaver.save(this, tmp, base + "-" + out.width + "x" + out.height + ".png", "image/png", String.valueOf(t.from)); t.kept = kept;
                DiagLog.add("sharpen", out.width + "×" + out.height + " · " + kept.where);
            } finally { if (!tmp.delete()) tmp.deleteOnExit(); }
            JOBS.done(j, "", System.currentTimeMillis());
            return;
        }
        JSONObject extra = new JSONObject();
        try {
            extra = src.extra == null ? new JSONObject() : new JSONObject(src.extra.toString());
            extra.remove("thumb");
            extra.put("width", out.width).put("height", out.height).put("upscaled", t.factor).put("source", src.id);
        } catch (org.json.JSONException ignored) {}
        MediaVault.Item item = store(vault, out, src.prompt, extra);
        JOBS.done(j, item.id, System.currentTimeMillis());
    }

    private void download(StudioJobs.Job j, DownloadTask t) throws IOException {
        ModelCatalog.Entry e = ModelCatalog.find(ModelCatalog.ENTRIES, t.packId); if (e != null) { model(j, t, e); return; }
        ImageCatalog.Pack p = ImageCatalog.find(t.packId);
        if (p == null) throw new IOException("Unknown picture model.");
        ImageModels models = new ImageModels(modelDir(this));
        long missing = models.missingBytes(p);
        File dir = models.dir();
        if (!dir.isDirectory()) dir.mkdirs();
        if (dir.getUsableSpace() < missing + ModelStore.RESERVE)
            throw new IOException(Lang.t("Not enough free storage: " + Lang.size(missing) + " needed.",
                "Nicht genug freier Speicher: " + Lang.size(missing) + " nötig."));
        // Update 78: a download that goes on begins where it stopped. Only what is loaded now counts for the time that is left.
        final java.util.Set<String> whole = models.whole(p); long all = 0; for (ImageCatalog.FileSpec f : p.files) all += f.size;
        if (missing < all) JOBS.progressFrom(j, Lang.t("Checking what is there already…", "Prüfe, was schon da ist…"), Math.min(0.99f, (all - missing) / (float) all), System.currentTimeMillis());
        final boolean[] runs = {false};
        final ModelDownload.Way way = way(j, t); final ModelDownload.Opener wire = ModelDownload.https(j.cancel::get); final long total = all;
        models.download(p, (url, part, size, sha256, seen) -> ModelDownload.patiently(way, wire, url, part, size, sha256, ModelDownload.PICTURE_MAX_BYTES, seen), (file, index, count, done, size) -> {
            float share = ImageModels.share(p, whole, index, done); String line = Lang.part((long) (share * (double) total), total); share = Math.min(0.99f, share);
            if (runs[0]) JOBS.progress(j, line, share); else { runs[0] = true; JOBS.progressFrom(j, line, share, System.currentTimeMillis()); }
            stayAwake();
        });
        JOBS.done(j, "", System.currentTimeMillis());
    }

    /** Nobody has to watch a load: it waits for Wi-Fi, unless the owner has allowed mobile data for it, and goes on by itself after a break. */
    private ModelDownload.Way way(final StudioJobs.Job j, final DownloadTask t) {
        return new ModelDownload.Way() {
            private long asked = -10_000; private boolean shut;
            @Override public boolean stopped() { return j.cancel.get(); }
            @Override public boolean closed() {
                long now = SystemClock.elapsedRealtime(); if (now - asked > 2000) { asked = now; shut = !BookService.online(StudioService.this) || !t.mobile && BookService.mobile(StudioService.this); }
                return shut && (!t.mobile || !BookService.online(StudioService.this));
            }
            @Override public void rest(int seconds) {
                final long since = SystemClock.elapsedRealtime(), until = since + seconds * 1000L; boolean slept = false;
                while (!stopped()) {
                    boolean no = closed(); long now = SystemClock.elapsedRealtime(); if (!no && now >= until) break;
                    if (no != t.waits) { t.waits = no; JOBS.progress(j, no ? BookService.online(StudioService.this) ? Lang.t("Waits for Wi-Fi", "Wartet auf WLAN") : Lang.t("Waits for the internet", "Wartet auf das Internet") : Lang.t("Goes on…", "Geht weiter…"), j.progress); }
                    if (no && !making && now - since > 60_000L && awake()) { slept = true; releaseWake(); }          // hours without Wi-Fi must not cost the battery
                    try { Thread.sleep(no ? 2500 : 300); } catch (InterruptedException e) { j.cancel.set(true); }
                }
                t.waits = false; if (slept) acquireWake();
                if (SystemClock.elapsedRealtime() - since > 2000L) JOBS.progressFrom(j, Lang.t("Goes on…", "Geht weiter…"), Math.max(0f, j.progress), System.currentTimeMillis());      // the time of waiting tells nothing about the speed
            }
        };
    }

    /**
     * Update 78: her language model or her memory model. The one she has goes on working until every byte of the new one is here and right; then the new
     * one takes its place in one step, and the engine notices by itself that it is another file. Size and SHA-256 must be those of the list.
     */
    private void model(StudioJobs.Job j, DownloadTask t, ModelCatalog.Entry e) throws IOException {
        File dir = Loads.dir(this), part = ModelStore.downloadPart(dir, e.id);
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("Cannot create model folder.");
        for (String old : new String[]{"chat", "embed"}) ModelStore.downloadPart(dir, old).delete();       // halves from before Update 78: nobody knows of which model
        long begun = Math.min(e.size, part.length()), missing = e.size - begun;
        if (dir.getUsableSpace() < missing + ModelStore.RESERVE)
            throw new IOException(Lang.t("Not enough free storage: " + Lang.size(missing) + " needed.", "Nicht genug freier Speicher: " + Lang.size(missing) + " nötig."));
        if (begun > 0) JOBS.progressFrom(j, Lang.t("Checking what is there already…", "Prüfe, was schon da ist…"), Math.min(0.99f, begun / (float) e.size), System.currentTimeMillis());
        final boolean[] runs = {false};
        String sha = ModelDownload.patiently(way(j, t), ModelDownload.https(j.cancel::get), e.url(), part, e.size, e.sha256, ModelStore.MAX_BYTES, (done, all) -> {
            String line = Lang.part(done, all); float share = Math.min(0.99f, done / (float) all);
            if (runs[0]) JOBS.progress(j, line, share); else { runs[0] = true; JOBS.progressFrom(j, line, share, System.currentTimeMillis()); }
            stayAwake();
        });
        JOBS.progress(j, Lang.t("Putting it in its place…", "Setze es ein…"), 0.99f);
        try { ModelStore.publish(dir, e.slot, part, j.cancel::get, f -> {}, true); }
        catch (IOException x) { throw x; } catch (Exception x) { throw new IOException("Could not publish model."); }
        getSharedPreferences("genesis_models", MODE_PRIVATE).edit().putString(e.slot + "_sha256", sha).putLong(e.slot + "_size", e.size).putString(e.slot + "_id", e.id).commit();
        for (ModelCatalog.Entry o : ModelCatalog.forSlot(ModelCatalog.ENTRIES, e.slot)) if (Loads.now(o.id) == null) ModelStore.downloadPart(dir, o.id).delete();      // what was begun of another one for the same place
        JOBS.done(j, "", System.currentTimeMillis());
    }

    /** PNG into the encrypted vault, with a small JPEG thumbnail inside the encrypted metadata. */
    static MediaVault.Item store(MediaVault vault, ImageEngine.Picture pic, String prompt, JSONObject extra) throws IOException {
        Bitmap b = Bitmap.createBitmap(ImageEngine.argb(pic.rgb, pic.width, pic.height), pic.width, pic.height, Bitmap.Config.ARGB_8888);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        if (!b.compress(Bitmap.CompressFormat.PNG, 100, png)) { b.recycle(); throw new IOException("PNG encoding failed."); }
        float scale = 320f / Math.max(pic.width, pic.height);
        Bitmap small = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(pic.width * scale)), Math.max(1, Math.round(pic.height * scale)), true);
        ByteArrayOutputStream jpg = new ByteArrayOutputStream();
        small.compress(Bitmap.CompressFormat.JPEG, 80, jpg);
        small.recycle(); b.recycle();
        try { extra.put("thumb", android.util.Base64.encodeToString(jpg.toByteArray(), android.util.Base64.NO_WRAP)); } catch (org.json.JSONException ignored) {}
        return vault.save(MediaVault.PICTURE, title(prompt), "image/png", prompt, extra, png.toByteArray());
    }

    static String title(String prompt) {
        String t = prompt == null ? "" : prompt.replaceAll("<[^>]*>", " ").replaceAll("\\s+", " ").trim();
        String[] words = t.split(" ");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < words.length && i < 6; i++) { if (i > 0) b.append(' '); b.append(words[i]); }
        String s = b.toString().replaceAll("[,.;:]+$", "");
        return s.isEmpty() ? Lang.t("Picture", "Bild") : s.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + s.substring(1);
    }

    static String friendly(Throwable e) {
        if (e instanceof OutOfMemoryError) return Lang.t("The phone ran out of memory. Try the fast mode or a smaller size.",
            "Dem Handy ging der Speicher aus. Versuche den Schnell-Modus oder eine kleinere Größe.");
        String m = e.getMessage();
        if (m == null || m.isEmpty()) return Lang.t("The job failed.", "Der Auftrag ist fehlgeschlagen.");
        if (m.contains("out of memory") || m.contains("Out of memory") || m.contains("allocate"))
            return Lang.t("The phone ran out of memory. Close other apps or use the fast mode.", "Dem Handy ging der Speicher aus. Schließe andere Apps oder nutze den Schnell-Modus.");
        if (m.startsWith("Download failed (")) return Lang.t(m, "Der Download ist fehlgeschlagen" + m.substring("Download failed".length()));
        if (m.matches("(?s)[a-z][a-z0-9 _-]{1,40}: .*")) return Lang.t("The picture engine reports: ", "Die Bild-Engine meldet: ") + m;       // its own words, always in English ("load: …")
        return ErrorsGerman.of(m);
    }

    // ------------------------------------------------------------------------------------------ notifications

    private Notification notification() {
        StudioJobs.Job r = JOBS.running();
        PendingIntent show = Places.open(this, r != null && r.loads() ? Places.PLUGINS : Places.CREATE);
        PendingIntent stop = PendingIntent.getService(this, 31002, new Intent(this, StudioService.class).setAction(CANCEL), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, CHANNEL) : new Notification.Builder(this);OneNotice.join(this,b);b.setLargeIcon(android.graphics.drawable.Icon.createWithResource(this,R.drawable.genesis_face));
        String what = r == null ? Lang.t("Preparing…", "Bereite vor…") : label(r);
        String detail = r == null ? "" : r.stage;
        long eta = r == null ? -1 : r.etaSeconds(System.currentTimeMillis());
        if (eta >= 0) detail += Lang.t(" · about ", " · noch etwa ") + StudioJobs.duration(eta);
        StudioJobs.Job beside = r == null || r.loads() ? null : JOBS.loading();
        if (beside != null) detail += " · " + Loads.name(Loads.kind(Loads.id(beside))) + (beside.progress >= 0 ? " " + Math.round(beside.progress * 100) + " %" : "…");
        int waiting = JOBS.waiting();
        if (waiting > 0) detail += Lang.t(" · " + waiting + " waiting", " · " + waiting + " wartend");
        b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle("GENESIS · " + what).setContentText(detail)
            .setContentIntent(show).setOngoing(true).setOnlyAlertOnce(true).setVisibility(Notification.VISIBILITY_PRIVATE)
            .addAction(R.drawable.ic_x, Lang.t("Cancel", "Abbrechen"), stop);
        if (r != null) { if (r.progress >= 0) b.setProgress(1000, Math.round(r.progress * 1000), false); else b.setProgress(0, 0, true); }
        return b.build();
    }

    /** What this job does, in a few words. */
    static String label(StudioJobs.Job j) { return j.loads() ? Loads.doing(Loads.kind(Loads.id(j))) : kindLabel(j.kind); }
    static String kindLabel(String kind) {
        switch (kind) {
            case StudioJobs.PICTURE: return Lang.t("Creating a picture", "Erstelle ein Bild");
            case StudioJobs.UPSCALE: return Lang.t("Upscaling a picture", "Vergrößere ein Bild");
            case StudioJobs.VIDEO: return Lang.t("Rendering a video", "Erstelle ein Video");
            default: return Lang.t("Working", "Arbeite");
        }
    }

    private void notice() {
        long now = SystemClock.elapsedRealtime();
        if (now - lastNotice < 700 && JOBS.running() != null) return; // the system throttles frequent updates
        lastNotice = now;
        try { OneNotice.post(this, OneNotice.STUDIO, notification()); } catch (RuntimeException ignored) {}
    }

    /** A finished or (Update 78) a failed job, while Gen is not on the screen. Both have their own notice, so a failure never covers a finished work. */
    private void announce(StudioJobs.Job j) {
        if (MainActivity.visible) return; final boolean failed = j.state == StudioJobs.State.FAILED;
        PendingIntent show = Places.open(this, j.loads() ? Places.PLUGINS : Places.CREATE);
        Notification.Builder b = Build.VERSION.SDK_INT >= 26 ? new Notification.Builder(this, DONE_CHANNEL) : new Notification.Builder(this);OneNotice.join(this,b);b.setLargeIcon(android.graphics.drawable.Icon.createWithResource(this,R.drawable.genesis_face));
        String text = failed ? unfinished(j) + (j.error.isEmpty() ? "" : " " + j.error) : j.loads() ? Loads.ready(Loads.kind(Loads.id(j)))
            : Lang.t("Your creation is ready in the gallery.", "Dein Werk ist in der Galerie bereit.");
        b.setSmallIcon(R.drawable.ic_stat_gen).setContentTitle("GENESIS").setContentText(text).setContentIntent(show).setAutoCancel(true)
            .setVisibility(Notification.VISIBILITY_PRIVATE); if (failed) b.setStyle(new Notification.BigTextStyle().bigText(text));
        try { getSystemService(NotificationManager.class).notify(failed ? FAILED_NOTICE : DONE_NOTICE, b.build()); } catch (RuntimeException ignored) {}
    }
    /** What did not work, in one short sentence; the reason follows. */
    static String unfinished(StudioJobs.Job j) {
        if (j.loads()) return Loads.broken(Loads.kind(Loads.id(j)));
        switch (j.kind) {
            case StudioJobs.UPSCALE: return Lang.t("The picture could not be enlarged.", "Das Bild ließ sich nicht vergrößern.");
            case StudioJobs.VIDEO: return Lang.t("The video was not finished.", "Das Video ist nicht fertig geworden.");
            default: return Lang.t("The picture was not finished.", "Das Bild ist nicht fertig geworden.");
        }
    }

    private synchronized void acquireWake() {
        try {
            if (wake == null) { wake = getSystemService(PowerManager.class).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "GENESIS:Studio"); wake.setReferenceCounted(false); }
            wake.acquire(JOB_LIMIT_MS); held = SystemClock.elapsedRealtime();
        } catch (RuntimeException ignored) {}
    }
    /** A large download over a slow line takes longer than any limit for a picture. As long as bytes arrive, the phone stays awake for it. */
    private synchronized void stayAwake() { if (wake != null && SystemClock.elapsedRealtime() - held > JOB_LIMIT_MS / 3) acquireWake(); }

    private synchronized boolean awake() { return wake != null && wake.isHeld(); }
    private synchronized void releaseWake() {
        if (wake != null) { try { if (wake.isHeld()) wake.release(); } catch (RuntimeException ignored) {} wake = null; }
    }

    @Override public void onTaskRemoved(Intent rootIntent) { super.onTaskRemoved(rootIntent); } // jobs the owner started keep running, visibly

    @Override public void onDestroy() {
        OneNotice.clear(this, OneNotice.STUDIO);
        JOBS.unlisten(listener);
        for (StudioJobs.Job r : JOBS.snapshot()) if (r.state == StudioJobs.State.RUNNING) cancel(r.id);
        worker.shutdownNow(); loader.shutdownNow();
        releaseWake();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) { return null; }
}
