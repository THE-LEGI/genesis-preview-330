package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.*;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.json.JSONObject;

/**
 * The "Create" tab (Update 31): start a creation, watch running jobs with live previews, browse the encrypted gallery
 * and manage picture models. Everything is built in code like the rest of GENESIS. The activity supplies the look
 * (colours, buttons, dialogs) and the creation flows that need the language model.
 */
final class CreateStudio {
    interface Host {
        int dp(int n); int bg(); int surface(); int text(); int secondary(); int accent(); int problem();
        Button button(String text, View.OnClickListener l); Button primary(String text, View.OnClickListener l);
        TextView label(String text, int size); android.graphics.drawable.Drawable card();
        AlertDialog.Builder dialog();
        EditText input(String hint);
        void problem(String message);
        void createDocument(); void createGame(); void createVideo(); void createTool(); void createApp();
        /** Update 77: change a program or app of hers by a wish, and read its code. */
        void improve(MediaVault.Item item); void showCode(MediaVault.Item item);
        void export(MediaVault.Item item);
        void openGame(MediaVault.Item item);
        void runTool(MediaVault.Item item);
        void importPictureModel();
        long totalRamMb();
    }

    /** Update 78: colours inside windows. They are always dark, also when the app itself is light. */
    static final Motion.Look WINDOW = new Motion.Look(false, DialogStyle.ROW, 0xFF2F2C3B, 0xFF3D394B, DialogStyle.TEXT, DialogStyle.SOFT, DialogStyle.ACCENT, 0xFF15131C, DialogStyle.OFF);
    /** Update 78: decrypting and decoding happens here, never on the user-interface thread. The threads end by themselves when there is nothing to do. */
    private static final ThreadPoolExecutor WORK = new ThreadPoolExecutor(2, 2, 20, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> { Thread t = new Thread(r, "studio-view"); t.setDaemon(true); return t; });
    static { WORK.allowCoreThreadTimeOut(true); }

    private final Activity a; private final Host h; private final Motion.Look look; private final Handler main = new Handler(Looper.getMainLooper());
    private final LinearLayout page; private final JobCards jobs; private final Creations creations;
    private MediaVault vault;
    private final StudioJobs.Listener listener; private final AtomicBoolean told = new AtomicBoolean();
    private boolean attached;

    CreateStudio(Activity activity, Host host) {
        a = activity; h = host; look = Motion.Look.of(Color.luminance(h.bg()) > 0.5f);
        page = new LinearLayout(a); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(0, h.dp(4), 0, h.dp(24));
        TextView title = h.label(Lang.t("Create", "Erstellen"), 24); title.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        page.addView(title);
        TextView sub = h.label(Lang.t("Everything is made on this phone. Results are stored encrypted.", "Alles entsteht auf diesem Handy. Ergebnisse werden verschlüsselt gespeichert."), 13);
        sub.setTextColor(h.secondary()); page.addView(sub);

        GridLayout tiles = new GridLayout(a); tiles.setColumnCount(2); tiles.setUseDefaultMargins(false);
        tile(tiles, R.drawable.ic_image, Lang.t("Picture", "Bild"), Lang.t("Photo, art, anime", "Foto, Kunst, Anime"), v -> pictureDialog(null));
        tile(tiles, R.drawable.ic_file_text, Lang.t("Document", "Dokument"), "Word · Excel · PowerPoint · PDF", v -> h.createDocument());
        tile(tiles, R.drawable.ic_game_controller, Lang.t("Game", "Spiel"), Lang.t("Playable HTML5 game", "Spielbares HTML5-Spiel"), v -> h.createGame());
        tile(tiles, R.drawable.ic_chess, Lang.t("Chess", "Schach"), Lang.t("Play against Gen, offline", "Gegen Gen spielen, offline"), v -> ChessScreen.open(a));
        tile(tiles, R.drawable.ic_film_slate, Lang.t("Video", "Video"), Lang.t("Slides, text, narration", "Folien, Text, Sprecher"), v -> h.createVideo());
        tile(tiles, R.drawable.ic_code, Lang.t("Program", "Programm"), Lang.t("She writes, tests and fixes it", "Sie schreibt, testet und repariert es"), v -> h.createTool());
        tile(tiles, R.drawable.ic_app_window, Lang.t("Mini app", "Mini-App"), Lang.t("A page with its own interface", "Eine Seite mit eigener Oberfläche"), v -> h.createApp());
        tile(tiles, R.drawable.ic_download_simple, Lang.t("Picture models", "Bildmodelle"), Lang.t("Download or import", Veil.text("0b242a203d693c491317490540435b35312720212c3d")), v -> modelsDialog());
        page.addView(tiles);

        page.addView(section(Lang.t("In progress", "In Arbeit")));
        jobs = new JobCards(a, h, look, WORK, new JobCards.Next() {
            @Override public void open(String id) { CreateStudio.this.open(id); }
            @Override public void create(String packId) { StudioService.PictureTask t = new StudioService.PictureTask(); t.packId = packId; pictureDialog(t); }
            @Override public void again(StudioJobs.Job job) { StudioJobs.Job j = StudioService.submit(a, job.kind, job.title, job.payload); if (j != null) jobs.hide(job.id); started(j); }
            @Override public void files() { Viewer.myFiles(a, viewer()); }
            @Override public void saved(android.net.Uri picture, String name) { Viewer.savedPicture(a, viewer(), picture, name); }
            @Override public void small(String id, Consumer<Bitmap> got) {
                final MediaVault v = vault; if (v == null) return;
                WORK.execute(() -> { Bitmap b = null; try { b = Creations.picture(v.meta(id)); } catch (IOException | RuntimeException ignored) {} final Bitmap small = b; main.post(() -> got.accept(small)); });
            }
        });
        page.addView(jobs);
        creations = new Creations(a, h, look, WORK, section(Lang.t("Gallery", "Galerie")), this::open); page.addView(creations);

        // Many progress events in a row lead to one update of the cards.
        listener = j -> {
            if (told.compareAndSet(false, true)) main.post(() -> { told.set(false); if (attached) jobs.refresh(); });
            if (j.finished()) main.post(() -> { if (attached) creations.refresh(); });
        };
        final File copies = copies(); WORK.execute(() -> { File[] old = copies.listFiles(); if (old != null) for (File f : old) f.delete(); });
    }

    View view() { return page; }

    void attach(MediaVault vault) {
        this.vault = vault;
        if (!attached) { attached = true; StudioService.JOBS.listen(listener); }
        jobs.refresh(); creations.vault(vault);
    }

    void detach() { attached = false; StudioService.JOBS.unlisten(listener); }

    private TextView section(String text) {
        TextView t = h.label(text, 17); t.setPadding(0, h.dp(18), 0, h.dp(6));
        t.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
        t.setAccessibilityHeading(true);
        return t;
    }

    private void tile(GridLayout grid, int icon, String title, String detail, View.OnClickListener l) {
        LinearLayout t = new LinearLayout(a); t.setOrientation(LinearLayout.VERTICAL); t.setPadding(h.dp(14), h.dp(12), h.dp(14), h.dp(12));
        t.setBackground(h.card()); t.setMinimumHeight(h.dp(88)); t.setClickable(true); t.setFocusable(true); t.setOnClickListener(l);
        t.addView(Icons.view(a, icon, h.accent(), Icons.BIG), new LinearLayout.LayoutParams(h.dp(24), h.dp(24)));
        TextView n = h.label(title, 15); n.setPadding(0, h.dp(8), 0, 0); t.addView(n);
        TextView d = h.label(detail, 12); d.setTextColor(h.secondary()); d.setPadding(0, 0, 0, 0); t.addView(d);
        t.setContentDescription(title + ". " + detail);
        GridLayout.LayoutParams p = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f));
        p.width = 0; p.setMargins(h.dp(4), h.dp(4), h.dp(4), h.dp(4));
        grid.addView(t, p);
    }

    void refreshJobs() { jobs.refresh(); }
    void refreshGallery() { creations.refresh(); }

    static String icon(String kind) {
        switch (kind) { case MediaVault.PICTURE: return "🖼"; case MediaVault.DOCUMENT: return "📄"; case MediaVault.GAME: return "🎮"; case MediaVault.VIDEO: return "🎬"; default: return "🧰"; }
    }

    static String kindName(String kind) {
        switch (kind) {
            case MediaVault.PICTURE: return Lang.t("Picture", "Bild"); case MediaVault.DOCUMENT: return Lang.t("Document", "Dokument");
            case MediaVault.GAME: return Lang.t("Game", "Spiel"); case MediaVault.VIDEO: return "Video"; default: return Lang.t("Tool", "Werkzeug");
        }
    }

    // ------------------------------------------------------------------------------------------ parts for windows and cards

    private LinearLayout column(int side) { LinearLayout b = new LinearLayout(a); b.setOrientation(LinearLayout.VERTICAL); b.setPadding(h.dp(side), h.dp(4), h.dp(side), h.dp(4)); return wide(b); }
    /** For the views right around a hold button: it grows a little for a moment when it is done, and must not be cut off. */
    static <T extends ViewGroup> T free(T v) { v.setClipChildren(false); v.setClipToPadding(false); return v; }
    /** All windows of this page are equally wide, whatever stands in them. */
    private <T extends View> T wide(T v) { v.setMinimumWidth(Math.min(a.getResources().getDisplayMetrics().widthPixels, h.dp(480))); return v; }
    private TextView words(String t, int size, int color) { TextView v = h.label(t, size); v.setTextColor(color); return v; }
    private EditText field(EditText e) { e.setTextColor(WINDOW.text); e.setHintTextColor(WINDOW.soft); e.setBackgroundTintList(ColorStateList.valueOf(WINDOW.accent)); return e; }
    /** A button inside a window: the main one filled, the others as rows one can see are tappable. */
    private Button button(String t, boolean first, View.OnClickListener l) { return button(t, first, first ? 28 : 14, l); }
    private Button button(String t, boolean first, int round, View.OnClickListener l) {
        Button b = first ? h.primary(t, l) : h.button(t, l); b.setTextColor(first ? WINDOW.onAccent : WINDOW.text);
        GradientDrawable g = new GradientDrawable(); g.setColor(first ? WINDOW.accent : WINDOW.surface); g.setCornerRadius(h.dp(round)); b.setBackground(new RippleDrawable(ColorStateList.valueOf(first ? 0x40FFFFFF : 0x50A991F7), g, null));
        return b;
    }
    /** A quiet button on a card, with an edge so it is seen as one. */
    static Button quiet(Host h, Motion.Look look, String t, View.OnClickListener l) {
        Button b = h.button(t, l); GradientDrawable g = new GradientDrawable(); g.setColor(look.raised); g.setCornerRadius(h.dp(12)); g.setStroke(Math.max(1, h.dp(1)), look.edge); b.setTextColor(look.text);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(look.accent & 0x00FFFFFF | 0x40000000), g, null)); return b;
    }
    private static LinearLayout.LayoutParams line(int top, int bottom) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.setMargins(0, top, 0, bottom); return p; }

    /** Long words get more room than short ones, so a row of choices fits without cutting a word. */
    static PillTabs fit(PillTabs row) {
        float d = row.getResources().getDisplayMetrics().density;
        for (int i = 0; i < row.getChildCount(); i++) { TextView t = (TextView) row.getChildAt(i); t.setLayoutParams(new LinearLayout.LayoutParams(0, -2, t.getPaint().measureText(t.getText().toString()) + 16 * d)); }
        return row;
    }

    /** A place for a picture that knows its proportions before the picture is there, so nothing jumps when it arrives. */
    @SuppressLint("ViewConstructor")
    static final class Place extends ImageView {
        private float ratio; private final int most;
        /** @param ratio height by width  @param most the greatest height in pixels, 0 for any  @param round corners in pixels */
        Place(Context c, float ratio, int most, final int round) {
            super(c); this.ratio = ratio; this.most = most; setScaleType(ScaleType.CENTER_CROP); setClipToOutline(true);
            setOutlineProvider(new ViewOutlineProvider() { @Override public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), round); } });
        }
        void ratio(float r) { if (Math.abs(r - ratio) > 0.01f) { ratio = r; requestLayout(); } }
        @Override protected void onMeasure(int wide, int high) {
            float w = MeasureSpec.getSize(wide), t = w * ratio; if (most > 0 && t > most) { t = most; w = most / ratio; }
            setMeasuredDimension(Math.round(w), Math.round(t));
        }
    }

    // ------------------------------------------------------------------------------------------ one creation

    /**
     * Update 78: the window stands at once, because a new game opens on top of it right after. What has to be decrypted
     * first fills its place when it is there.
     */
    void open(String id) {
        if (vault == null) return;
        if (!MediaVault.validId(id)) { h.problem(Lang.t("This item is damaged or missing.", "Dieser Eintrag ist beschädigt oder fehlt.")); return; }
        final MediaVault v = vault; final MediaVault.Item known = creations.item(id); final boolean picture = MediaVault.PICTURE.equals(Creations.kindOf(id));
        FrameLayout box = wide(free(new FrameLayout(a))); box.setPadding(h.dp(16), h.dp(8), h.dp(16), h.dp(4)); ScrollView sv = new ScrollView(a); sv.addView(box);
        final AlertDialog d = h.dialog().setTitle(known == null ? kindName(Creations.kindOf(id)) : known.title).setView(sv).setNegativeButton(Lang.t("Close", "Schließen"), null).create();
        if (known != null) box.addView(content(d, v, known, creations.small(id)));
        else {
            final SkeletonFrame wait = free(new SkeletonFrame(a, WINDOW, picture ? SkeletonFrame.CARD : SkeletonFrame.ROWS, picture ? 2 : 4)); box.addView(wait, new FrameLayout.LayoutParams(-1, -2));
            WORK.execute(() -> {
                MediaVault.Item got = null; Bitmap b = null; try { got = v.meta(id); b = Creations.picture(got); } catch (IOException | RuntimeException ignored) {}
                final MediaVault.Item it = got; final Bitmap small = b;
                main.post(() -> {
                    if (!d.isShowing()) return;
                    if (it == null) { d.dismiss(); h.problem(Lang.t("This item is damaged or missing.", "Dieser Eintrag ist beschädigt oder fehlt.")); }
                    else { d.setTitle(it.title); wait.show(content(d, v, it, small)); }
                });
            });
        }
        d.show();
    }

    /** What a creation is and what can be done with it. */
    private View content(final AlertDialog d, final MediaVault v, final MediaVault.Item it, Bitmap small) {
        LinearLayout box = free(new LinearLayout(a)); box.setOrientation(LinearLayout.VERTICAL); final JSONObject x = it.extra == null ? new JSONObject() : it.extra;
        boolean picture = MediaVault.PICTURE.equals(it.kind), tool = MediaVault.TOOL.equals(it.kind), app = MediaVault.GAME.equals(it.kind) && x.optBoolean("app");
        if (picture) box.addView(full(d, v, it, x, small), line(0, h.dp(4)));
        TextView t = words(facts(it, x), 13, WINDOW.soft); t.setTextIsSelectable(true); box.addView(t, line(0, h.dp(6)));

        List<String> names = new ArrayList<>(); List<Runnable> does = new ArrayList<>(); int first = 0;
        if (MediaVault.GAME.equals(it.kind)) { first = 1; names.add(app ? Lang.t("Open", "Öffnen") : Lang.t("Play", "Spielen")); does.add(() -> h.openGame(it)); }
        if (tool) { first = 1; names.add(Lang.t("Use", "Benutzen")); does.add(() -> h.runTool(it)); }
        if (MediaVault.VIDEO.equals(it.kind)) box.addView(player(d, v, it), line(0, 0));
        if (tool || app) {
            names.add(Lang.t("Change it…", "Ändern…")); does.add(() -> h.improve(it));
            names.add(Lang.t("Show the code", "Code zeigen")); does.add(() -> h.showCode(it));
        }
        names.add(Lang.t("Save to phone…", "Auf dem Handy speichern…")); does.add(() -> h.export(it));
        if (picture) {
            names.add(Lang.t("Upscale 2×", "2× vergrößern")); does.add(() -> upscale(it, 2));
            names.add(Lang.t("Same again (new seed)", "Nochmal (neuer Seed)")); does.add(() -> again(it, false));
            names.add(Lang.t("Change description…", "Beschreibung ändern…")); does.add(() -> again(it, true));
        }
        names.add(Lang.t("Rename…", "Umbenennen…")); does.add(() -> rename(it));
        for (int i = 0; i < names.size(); i++) { final Runnable r = does.get(i); box.addView(button(names.get(i), i < first, w -> { d.dismiss(); r.run(); })); }
        box.addView(remover(d, v, it), line(h.dp(3), h.dp(3)));
        return box;
    }
    private static String facts(MediaVault.Item it, JSONObject x) {
        StringBuilder info = new StringBuilder();
        if (!it.prompt.isEmpty()) info.append(it.prompt).append("\n\n");
        if (x.has("width")) info.append(x.optInt("width")).append(" × ").append(x.optInt("height")).append(" px");
        if (x.has("seed")) info.append(" · Seed ").append(x.optLong("seed"));
        if (x.has("seconds")) info.append(" · ").append(StudioJobs.duration(x.optLong("seconds")));
        info.append("\n").append(java.text.DateFormat.getDateTimeInstance().format(new java.util.Date(it.created))).append(" · ").append(size(it.bytes));
        return info.toString().trim();
    }

    static String size(long bytes) {
        if (bytes < 1024 * 1024) return Math.max(1, bytes / 1024) + " KB";
        return String.format(java.util.Locale.ROOT, "%.1f MB", bytes / 1048576.0);
    }

    /** The picture in its full size. Until it is decrypted, its small version or the light of a loading picture stands in the same place. */
    private View full(final AlertDialog d, final MediaVault v, final MediaVault.Item it, JSONObject x, final Bitmap small) {
        final FrameLayout box = new FrameLayout(a); int w = x.optInt("width"), t = x.optInt("height");
        final Place p = new Place(a, w > 0 && t > 0 ? t / (float) w : small != null ? small.getHeight() / (float) small.getWidth() : 1.5f, 0, h.dp(12)); p.setContentDescription(it.title); box.addView(p);
        if (small != null) p.setImageBitmap(small); else Shimmer.wait(p, WINDOW, 12);
        WORK.execute(() -> {
            Bitmap got = null; try { got = decode(v.readBytes(it.id, 64L * 1024 * 1024)); } catch (IOException | RuntimeException | OutOfMemoryError ignored) {}
            final Bitmap b = got;
            main.post(() -> {
                if (!d.isShowing()) return;
                if (b == null) { box.removeAllViews(); TextView no = words(Lang.t("The picture could not be opened.", "Das Bild konnte nicht geöffnet werden."), 14, WINDOW.accent); box.addView(no); return; }   // it can still be deleted
                p.ratio(b.getHeight() / (float) b.getWidth()); if (small != null) p.setImageBitmap(b); else Shimmer.show(p, b);
            });
        });
        return box;
    }
    private static Bitmap decode(byte[] png) {
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inSampleSize = 1;
        BitmapFactory.Options bounds = new BitmapFactory.Options(); bounds.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(png, 0, png.length, bounds);
        while (bounds.outWidth / o.inSampleSize > 2048 || bounds.outHeight / o.inSampleSize > 2048) o.inSampleSize *= 2;
        return BitmapFactory.decodeByteArray(png, 0, png.length, o);
    }

    // ---- Update 78: her videos play inside Gen ----

    /** The player needs a plain file, so a copy is decrypted for as long as the player is open. */
    private File copies() { return new File(a.getCacheDir(), "studio-play"); }
    private View player(final AlertDialog d, final MediaVault v, final MediaVault.Item it) {
        final ProgressButton b = new ProgressButton(a, WINDOW, Lang.t("Play", "Abspielen"), true);
        b.setOnClickListener(w -> {
            b.start(); final File copy = new File(copies(), it.id + ".mp4");
            WORK.execute(() -> {
                boolean good = copies().isDirectory() || copies().mkdirs();
                if (good) try (OutputStream out = new Counted(new FileOutputStream(copy), n -> { if (it.bytes > 0) main.post(() -> b.progress(Math.min(1f, n / (float) it.bytes))); })) { v.read(it.id, out); } catch (IOException | RuntimeException e) { good = false; }
                final boolean ok = good;
                main.post(() -> {
                    b.back(Lang.t("Play", "Abspielen"));
                    if (ok && d.isShowing()) Viewer.play(a, viewer(), Uri.fromFile(copy), it.mime, it.title, null, null, copy::delete); else copy.delete();
                    if (!ok && d.isShowing()) h.problem(Lang.t("The video could not be opened.", "Das Video konnte nicht geöffnet werden."));
                });
            });
        });
        return b;
    }
    /** Tells how many bytes have been written. */
    private static final class Counted extends java.io.FilterOutputStream {
        private final Consumer<Long> tell; private long n;
        Counted(OutputStream out, Consumer<Long> tell) { super(out); this.tell = tell; }
        @Override public void write(byte[] b, int off, int len) throws IOException { out.write(b, off, len); n += len; tell.accept(n); }
        @Override public void write(int b) throws IOException { out.write(b); n++; }
    }
    /** What her player and her file list need to know about this page. */
    private Viewer.Host viewer() {
        return new Viewer.Host() {
            @Override public void read(String title, String url, String text, boolean signIn) {}
            @Override public void saved(String answer, Uri uri, String mime, String pageUrl) {}
            @Override public int background() { return h.bg(); } @Override public int surface() { return h.surface(); } @Override public int text() { return h.text(); }
            @Override public int secondary() { return h.secondary(); } @Override public int accent() { return h.accent(); } @Override public int dp(int n) { return h.dp(n); }
        };
    }

    // ---- rename, delete, once more ----

    private void rename(MediaVault.Item it) {
        final MediaVault v = vault; EditText e = field(h.input(Lang.t("Name", "Name"))); e.setText(it.title);
        h.dialog().setTitle(Lang.t("Rename", "Umbenennen")).setView(pad(e)).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null)
            .setPositiveButton(Lang.t("Save", "Speichern"), (d, w) -> {
                String name = e.getText().toString().trim();
                if (name.isEmpty() || v == null) return;
                WORK.execute(() -> {
                    MediaVault.Item got = null; try { got = v.rename(it.id, name); } catch (IOException | RuntimeException ignored) {}
                    final MediaVault.Item now = got; main.post(() -> { if (now != null) creations.renamed(now); else h.problem(Lang.t("Renaming failed.", "Umbenennen fehlgeschlagen.")); });
                });
            }).show();
    }

    /** Update 78: deleting is final, so the button wants to be held; no second window asks. It says "Deleted" only when the files are really gone. */
    private View remover(final AlertDialog d, final MediaVault v, final MediaVault.Item it) {
        final HoldButton[] b = new HoldButton[1];
        b[0] = new HoldButton(a, WINDOW, Lang.t("Hold to delete", "Zum Löschen halten"), Lang.t("Deleted", "Gelöscht"), () -> {
            if (!v.delete(it.id) && new File(v.dir(), it.id + ".gmeta").exists()) { b[0].post(b[0]::again); h.problem(Lang.t("Deleting failed.", "Löschen fehlgeschlagen.")); return; }
            creations.removed(it.id); jobs.forget(it.id); b[0].postDelayed(d::dismiss, 650);
        });
        return b[0].shape(0, 14);
    }

    private View pad(View v) { FrameLayout f = new FrameLayout(a); f.setPadding(h.dp(20), h.dp(8), h.dp(20), 0); f.addView(v); return f; }

    private void upscale(MediaVault.Item it, int factor) {
        ImageCatalog.Pack up = ImageCatalog.find(factor == 4 ? "upscaler-x4" : "upscaler-x2");
        Runnable go = () -> { StudioService.UpscaleTask t = new StudioService.UpscaleTask(); t.itemId = it.id; t.factor = factor; started(StudioService.submit(a, StudioJobs.UPSCALE, it.title, t)); };
        if (new ImageModels(StudioService.modelDir(a)).installed(up)) go.run(); else offerDownload(up, go);
    }

    /** Update 78: everything the owner had chosen comes back: format, what to avoid, sharpening. Older pictures tell their format by their shape. */
    private void again(MediaVault.Item it, boolean edit) {
        JSONObject x = it.extra == null ? new JSONObject() : it.extra;
        StudioService.PictureTask t = new StudioService.PictureTask();
        t.prompt = it.prompt; t.packId = x.optString("pack", t.packId); t.modeId = x.optString("mode", t.modeId); t.styleId = x.optString("style", t.styleId); t.hires = x.optBoolean("hires");
        t.negative = x.optString("avoid"); t.upscale = x.optInt("sharpen");
        ImageModels models = new ImageModels(StudioService.modelDir(a)); ImageCatalog.Pack p = null; for (ImageCatalog.Pack q : usable(models)) if (q.id.equals(t.packId)) p = q;
        java.util.regex.Matcher asked = java.util.regex.Pattern.compile("(\\d{2,4})x(\\d{2,4})").matcher(x.optString("format"));
        if (asked.matches()) { t.width = Integer.parseInt(asked.group(1)); t.height = Integer.parseInt(asked.group(2)); }
        else if (!x.has("format") && p != null) format(t, p.mode(t.modeId), x.optInt("width") < x.optInt("height") ? 0 : x.optInt("width") == x.optInt("height") ? 1 : 2);
        if (edit || p == null) pictureDialog(t); else started(StudioService.submit(a, StudioJobs.PICTURE, StudioService.title(t.prompt), t));   // without its model the owner chooses another one
    }

    private void started(StudioJobs.Job j) {
        if (j == null) h.problem(Lang.t("Too many jobs are waiting. Let some finish first.", "Zu viele Aufträge warten. Lass erst einige fertig werden."));
        jobs.refresh(); if (j != null) jobs.show(j.id);
    }

    // ------------------------------------------------------------------------------------------ picture

    private static final String[] SIZES_EN = {"Portrait", "Square", "Landscape"}, SIZES_DE = {"Hochformat", "Quadrat", "Querformat"};

    private static final int[] RESOLUTIONS = {0, 1, 2, 4};
    /** The models a picture can be painted with right now: built-in ones that are installed, and own ones. */
    private static List<ImageCatalog.Pack> usable(ImageModels models) {
        List<ImageCatalog.Pack> packs = new ArrayList<>();
        for (ImageCatalog.Pack p : ImageCatalog.generators()) if (models.installed(p)) packs.add(p);
        for (ImageModels.Custom c : models.list()) { ImageCatalog.Pack p = models.packFor(c); if (p != null) packs.add(p); }
        return packs;
    }
    /** Width and height for a format: 0 portrait (what the model paints by itself), 1 square, 2 landscape. */
    private static void format(StudioService.PictureTask t, ImageCatalog.Mode m, int format) {
        int longSide = Math.max(m.width, m.height), shortSide = Math.min(m.width, m.height);
        if (format == 1) { int s = ((longSide + shortSide) / 2) / 64 * 64; t.width = s; t.height = s; }
        else if (format == 2) { t.width = longSide; t.height = shortSide; }
    }
    /** "1024 × 1536 px": how large the finished picture will be. */
    private static String pixels(ImageCatalog.Mode m, int format, int up) {
        StudioService.PictureTask t = new StudioService.PictureTask(); format(t, m, format); long w = t.width > 0 ? t.width : m.width, high = t.height > 0 ? t.height : m.height;
        if (up == 1) { w = Math.min(2048, w * 2) / 8 * 8; high = Math.min(2048, high * 2) / 8 * 8; } else if (up > 1) { w *= up; high *= up; }
        return w + " × " + high + " px";
    }

    void pictureDialog(StudioService.PictureTask preset) {
        ImageModels models = new ImageModels(StudioService.modelDir(a));
        List<ImageCatalog.Pack> packs = usable(models);
        if (packs.isEmpty()) {
            h.dialog().setTitle(Lang.t("First, a picture model", "Zuerst ein Bildmodell"))
                .setMessage(Lang.t("GENESIS paints pictures on this phone and needs a picture model once (2–8 GB, over Wi-Fi recommended).",
                    "GENESIS malt Bilder auf diesem Handy und braucht dafür einmal ein Bildmodell (2–8 GB, am besten über WLAN)."))
                .setNegativeButton(Lang.t("Later", "Später"), null).setPositiveButton(Lang.t("Choose model", "Modell wählen"), (d, w) -> modelsDialog()).show();
            return;
        }
        StudioService.PictureTask t = preset != null ? preset : new StudioService.PictureTask();
        LinearLayout box = column(20);
        EditText prompt = field(h.input(Lang.t("Describe the picture", "Beschreibe das Bild"))); prompt.setMinLines(3); prompt.setMaxLines(6); prompt.setGravity(Gravity.TOP | Gravity.START); prompt.setText(t.prompt);
        prompt.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE | android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        box.addView(prompt);

        final ImageStyles.Style[] style = {ImageStyles.find(t.styleId)};
        Button styleButton = button(Lang.t("Style: ", "Stil: ") + style[0].label(), false, null);
        styleButton.setOnClickListener(v -> styleChooser(style[0], s -> { style[0] = s; styleButton.setText(Lang.t("Style: ", "Stil: ") + s.label()); }));
        box.addView(styleButton);

        String[] packNames = new String[packs.size()]; int packIndex = 0;
        for (int i = 0; i < packs.size(); i++) { packNames[i] = packs.get(i).label; if (packs.get(i).id.equals(t.packId)) packIndex = i; }
        final int[] pi = {packIndex};
        // Update 78: the short choices stand side by side; the line above each one says what the choice means right now.
        final int[] quality = {"quality".equals(t.modeId) ? 1 : 0}, size = {t.width <= 0 || t.width < t.height ? 0 : t.width == t.height ? 1 : 2}, up = {t.hires ? 1 : t.upscale};
        TextView qualityIs = words("", 13, WINDOW.soft), sizeIs = words("", 13, WINDOW.soft), upIs = words("", 13, WINDOW.soft); final Runnable[] tell = new Runnable[1];
        Button packButton = button(Lang.t("Model: ", "Modell: ") + packNames[pi[0]], false, null);
        packButton.setOnClickListener(v -> h.dialog().setTitle(Lang.t("Picture model", "Bildmodell")).setSingleChoiceItems(packNames, pi[0], (d, i) -> {
            pi[0] = i; packButton.setText(Lang.t("Model: ", "Modell: ") + packNames[i]); tell[0].run(); d.dismiss(); }).show());
        box.addView(packButton);
        PillTabs speeds = choice(box, qualityIs, new String[] {Lang.t("Fast", "Schnell"), Lang.t("Quality", "Qualität")}, quality[0], i -> { quality[0] = i; tell[0].run(); });
        choice(box, sizeIs, Lang.german() ? SIZES_DE : SIZES_EN, size[0], i -> { size[0] = i; tell[0].run(); });
        // Resolution: 0 standard, 1 high (2× with new detail, "hires fix"), 2 / 4 sharpen with the ESRGAN upscaler.
        int now = 0; for (int i = 0; i < RESOLUTIONS.length; i++) if (RESOLUTIONS[i] == up[0]) now = i;
        choice(box, upIs, new String[] {"Standard", Lang.t("High", "Hoch"), Lang.t("Sharpen 2×", "Schärfen 2×"), Lang.t("Sharpen 4×", "Schärfen 4×")}, now, i -> { up[0] = RESOLUTIONS[i]; tell[0].run(); });
        tell[0] = () -> {
            ImageCatalog.Pack p = packs.get(pi[0]); boolean one = p.modes.size() < 2, not = up[0] == 1 && p.sdxl(); ImageCatalog.Mode m = p.mode(quality[0] == 1 ? "quality" : "fast");
            qualityIs.setVisibility(one ? View.GONE : View.VISIBLE); speeds.setVisibility(one ? View.GONE : View.VISIBLE);   // some models have a single speed
            qualityIs.setText(quality[0] == 1 ? Lang.t("Speed: slower, more detail", "Tempo: langsamer, mehr Details") : Lang.t("Speed: fewer steps, ready sooner", "Tempo: weniger Schritte, eher fertig"));
            sizeIs.setText(Lang.t("Format: ", "Format: ") + pixels(m, size[0], not ? 0 : up[0]));
            upIs.setTextColor(not ? WINDOW.accent : WINDOW.soft);
            upIs.setText(Lang.t("Resolution: ", "Auflösung: ") + (not ? Lang.t("not with this model, take “Sharpen 2×”", "nicht mit diesem Modell, nimm „Schärfen 2×“") : up[0] == 0 ? Lang.t("as the model paints it", "wie das Modell es malt")
                : up[0] == 1 ? Lang.t("new detail, about 5× longer", "neue Details, ca. 5× länger") : up[0] == 2 ? Lang.t("the fast way to a large picture", "der schnelle Weg zum großen Bild") : Lang.t("very large, takes longer", "sehr groß, dauert länger")));
        };
        tell[0].run();

        EditText avoid = field(h.input(Lang.t("Avoid (optional)", "Vermeiden (optional)"))); avoid.setText(t.negative); TextView avoidIs = words(Lang.t("Avoid (optional)", "Vermeiden (optional)"), 13, WINDOW.soft); avoidIs.setPadding(0, h.dp(12), 0, 0); avoid.setHint(Lang.t("Nothing", "Nichts")); avoid.setId(View.generateViewId()); avoidIs.setLabelFor(avoid.getId()); box.addView(avoidIs); box.addView(avoid);
        // Update 34: plain guidance for someone who has never used the app.
        TextView note = h.label(Lang.t(
            Veil.text("102d2f31733e3c5f1d16534c5d565b37292b69732a3b4c04040a184841476b652d373628275804001a400d435826262b3673283d49560a0b064850403465272b733d3b48560601035e565a67363a3c3f2c7f0d1f0b0a0058575d29226e2021262744154519054e474135203d653c2f734418130c0259565067242a303f3d200d5e161d1541564767282f37382c370d475d424503393e")
            + Veil.text("102d2f31732d3c48054507035913432837257f73283d54020d00024a13432e3126653e203d420416454c5e564c322422652320305903170c1f0d5c5267372b243f693c5f5603080142464767352b2a2325360156160c1458525867202a2c273a73421045190442475b34696e243d203e4c1a164905431347223d3b243f69234415111c1e48401867242021732f364e1316454c58415d29206e2a21693141190a0d422739")
            + "Tip: say who or what, where, the light and the mood. Write under \u201cAvoid\u201d what you do not want to see. A picture can take several minutes; you may leave the app meanwhile.",
            Veil.text("03243d65342c3b594c4524094340572f202069730f3a4a03170c0201136322362b2b7f691c5f02004919435714002029203d3a27eed20b0d090d5a5967222b3290ed3b410200074c7e475d2b696e24262a3b0d131706184440572f206e073a25374804450c1e4b465a232020202169165f01040a045e565a22376e6d003d3a41134504055913057f6e676b5943")
            + Veil.text("03243d65342c3b59560b000f45470e67242229363a73401f114921445d5022372486f7212144110007400d40513f302b293f2c736f1f090d095f1351242d3a2021693c491317490e4841f7fb2d2331363b737d13171a0343565a6b653d202b3c36411a00492e485246252027312627344818451f03431372283121367f69074413170c4c445d143420363036253f4818452b05415751352b6e363c3e3a48562e0618011361352c20653c2d365f56270519591d3e4d")
            + "Tipp: Schreib, wer oder was, wo, welches Licht und welche Stimmung. Unter \u201eVermeiden\u201c steht, was du nicht sehen willst. Ein Bild kann mehrere Minuten dauern; du kannst die App solange verlassen."), 12);
        note.setTextColor(WINDOW.soft); box.addView(note);
        TextView problem = words("", 13, DialogStyle.ACCENT); problem.setVisibility(View.GONE); box.addView(problem);
        ScrollView sv = new ScrollView(a); sv.addView(box);

        AlertDialog dlg = h.dialog().setTitle(Lang.t("New picture", "Neues Bild")).setView(sv)
            .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Create", "Erstellen"), null).create();
        dlg.setOnShowListener(x -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            ImageCatalog.Pack p = packs.get(pi[0]);
            ImageStyles.Recipe r = ImageStyles.recipe(p, style[0], prompt.getText().toString(), avoid.getText().toString(), false);
            if (!r.allowed()) { problem.setText(r.refusal); problem.setVisibility(View.VISIBLE); return; }
            StudioService.PictureTask task = new StudioService.PictureTask();
            task.prompt = prompt.getText().toString().trim(); task.negative = avoid.getText().toString().trim(); task.styleId = style[0].id;
            task.packId = p.id; task.modeId = quality[0] == 1 ? "quality" : "fast";
            if (p.mode(task.modeId).id.equals(task.modeId) == false) task.modeId = p.modes.get(0).id;
            format(task, p.mode(task.modeId), size[0]);
            task.hires = up[0] == 1; task.upscale = up[0] == 1 ? 0 : up[0];
            if (task.hires && p.sdxl()) {
                // Not measured for SDXL on an 8 GB phone yet: offer the tested ESRGAN path instead.
                problem.setText(Lang.t("For SDXL models use \u201csharpen 2×\u201d; high resolution with new detail is available for SD 1.5 models.",
                    "Für SDXL-Modelle nimm \u201eschärfen 2×\u201c; hohe Auflösung mit neuen Details gibt es für SD-1.5-Modelle."));
                problem.setVisibility(View.VISIBLE); return;
            }
            // Update 34: a missing sharpener is fetched automatically; jobs run in order, so it is ready before the picture needs it.
            ImageCatalog.Pack sharpener = task.upscale > 0 ? ImageCatalog.find(task.upscale == 4 ? "upscaler-x4" : "upscaler-x2") : null;
            boolean fetch = sharpener != null && !models.installed(sharpener) && !downloading(sharpener);
            dlg.dismiss();
            if (fetch) {
                download(sharpener);
                android.widget.Toast.makeText(a, Lang.t("Downloading the sharpener first (", "Lade zuerst den Schärfer (") + ImageModels.gb(models.missingBytes(sharpener))
                    + Lang.t("), then the picture starts.", "), danach startet das Bild."), android.widget.Toast.LENGTH_LONG).show();
            }
            started(StudioService.submit(a, StudioJobs.PICTURE, StudioService.title(task.prompt), task));
        }));
        dlg.show();
    }

    /** One line that explains, and the choices below it. */
    private PillTabs choice(LinearLayout box, TextView says, String[] names, int now, PillTabs.Pick pick) {
        PillTabs row = fit(new PillTabs(a, WINDOW, names, now, pick)); says.setPadding(0, h.dp(12), 0, h.dp(5)); box.addView(says); box.addView(row, line(0, 0)); return row;
    }

    interface StylePick { void picked(ImageStyles.Style s); }

    /** Update 78: all styles in one window. The groups stand side by side; a tap runs to the group, and while the owner scrolls the light goes along. */
    private void styleChooser(ImageStyles.Style now, StylePick pick) {
        String[] groups = {ImageStyles.GENERAL, ImageStyles.CLASSICAL, ImageStyles.DARK, ImageStyles.MODERN, ImageStyles.ANIME};
        String[] names = {Lang.t("General", "Allgemein"), Lang.t(Veil.text("04292f362020304c1a454f4c48415b332c2d65323b27"), Veil.text("0c292f362020204e1e454f4c48415b332c3d263b2c7366030b1a18")), Lang.t("Dark & surreal", "Dunkel & surreal"),
            Lang.t(Veil.text("0a2a2a202127730b56040d194147142e292230203d214c020c0602"), Veil.text("0a2a2a202127730b56201b1b4c505c342020203d641a411a101a185f52402e2a20")), "Anime · Manga · Webtoon"};
        String[] brief = {Lang.t("General", "Allgemein"), Lang.t("Classic", "Klassisch"), Lang.t("Dark", "Dunkel"), "Modern", "Anime"};
        final LinearLayout list = column(16); final ScrollView sv = new ScrollView(a); sv.addView(list); final View[] heads = new View[groups.length]; final View[] chosen = new View[1]; final AlertDialog[] d = new AlertDialog[1]; int start = 0;
        for (int g = 0; g < groups.length; g++) {
            if (groups[g].equals(now.group)) start = g;
            TextView head = words(names[g], 13, WINDOW.soft); head.setPadding(h.dp(4), h.dp(12), 0, h.dp(4)); head.setAccessibilityHeading(true); heads[g] = head; list.addView(head);
            for (ImageStyles.Style s : ImageStyles.group(groups[g])) {
                boolean on = s == now; Button b = button(s.label() + (s.adult ? Veil.text("6787f965627178") : ""), on, 14, v -> { d[0].dismiss(); pick.picked(s); }); b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START); b.setPadding(h.dp(16), 0, h.dp(16), 0);
                if (on) { chosen[0] = b; b.setSelected(true); } list.addView(b);
            }
        }
        final int[] goal = {-1};
        final PillTabs tabs = fit(new PillTabs(a, WINDOW, brief, start, i -> { goal[0] = i; sv.smoothScrollTo(0, heads[i].getTop()); })).repeat(true);
        sv.setOnTouchListener((v, e) -> { if (e.getActionMasked() == MotionEvent.ACTION_DOWN) goal[0] = -1; return false; });
        sv.setOnScrollChangeListener((v, x, y, ox, oy) -> {
            int at = 0; for (int g = 0; g < heads.length; g++) if (heads[g].getTop() <= y + h.dp(24)) at = g;
            if (y >= list.getHeight() - sv.getHeight() - 1) at = heads.length - 1;           // at the end the last group counts, even when it cannot come up to the top
            if (goal[0] >= 0) { if (at == goal[0]) goal[0] = -1; return; }                    // on the way to the tapped group nothing in between lights up
            if (at != tabs.selected()) tabs.select(at);
        });
        if (chosen[0] != null) sv.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {   // the window opens where the current style stands
            @Override public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) { v.removeOnLayoutChangeListener(this); int to = chosen[0].getTop() - h.dp(60); if (to > 0) { goal[0] = tabs.selected(); sv.scrollTo(0, to); } }
        });
        LinearLayout box = column(0); LinearLayout.LayoutParams tp = line(h.dp(2), h.dp(2)); tp.leftMargin = h.dp(16); tp.rightMargin = h.dp(16); box.addView(tabs, tp); box.addView(sv, new LinearLayout.LayoutParams(-1, 0, 1));
        d[0] = h.dialog().setTitle(Lang.t("Style", "Stil")).setView(box).setNegativeButton(Lang.t("Close", "Schließen"), null).create(); d[0].show();
    }

    // ------------------------------------------------------------------------------------------ models

    /** Update 78: every model keeps its card while the window is open; a download runs inside its own button. */
    void modelsDialog() {
        final ImageModels models = new ImageModels(StudioService.modelDir(a)); LinearLayout box = column(16);
        final AlertDialog[] holder = new AlertDialog[1]; final List<ModelCard> cards = new ArrayList<>();
        for (ImageCatalog.Pack p : ImageCatalog.PACKS) { ModelCard c = new ModelCard(models, p, holder); cards.add(c); box.addView(c, line(h.dp(4), h.dp(4))); }
        for (ImageModels.Custom own : models.list()) box.addView(ownCard(models, own), line(h.dp(4), h.dp(4)));
        box.addView(button(Lang.t("Import own model (.safetensors)…", Veil.text("022c29203d2c200d3b0a0d09415f142e283e2a213d3a480400074c051d4726232b31362720420416408ead95")), false, v -> { if (holder[0] != null) holder[0].dismiss(); h.importPictureModel(); }));
        TextView note = h.label(Lang.t("Downloads come only from Hugging Face and are kept only when size and SHA-256 match exactly.",
            "Downloads kommen nur von Hugging Face und werden nur behalten, wenn Größe und SHA-256 genau stimmen."), 12);
        note.setTextColor(WINDOW.soft); box.addView(note);
        ScrollView sv = new ScrollView(a); sv.addView(box);
        final StudioJobs.Listener live = j -> main.post(() -> { for (ModelCard c : cards) if (c.is(j)) c.update(); });
        sv.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { StudioService.JOBS.listen(live); }
            @Override public void onViewDetachedFromWindow(View v) { StudioService.JOBS.unlisten(live); }
        });
        holder[0] = h.dialog().setTitle(Lang.t("Picture models", "Bildmodelle")).setView(sv).setNegativeButton(Lang.t("Close", "Schließen"), null).create();
        holder[0].show();
    }

    private LinearLayout modelCard(String title) {
        LinearLayout c = free(new LinearLayout(a)); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(h.dp(14), h.dp(10), h.dp(14), h.dp(12));
        GradientDrawable g = new GradientDrawable(); g.setColor(WINDOW.surface); g.setCornerRadius(h.dp(16)); c.setBackground(g); c.addView(words(title, 15, WINDOW.text)); return c;
    }
    /** An own model. Its file came from the owner, so removing it wants to be held. */
    private View ownCard(final ImageModels models, final ImageModels.Custom own) {
        final LinearLayout c = modelCard(own.label);
        c.addView(words((own.family.equals("sdxl") ? "SDXL" : "SD 1.5") + " · " + ImageModels.gb(own.size) + Lang.t(" · own model", " · eigenes Modell")
            + (models.packFor(own) == null ? Lang.t("\nNeeds the matching built-in pack for its support files.", "\nBraucht das passende eingebaute Paket für die Zusatzdateien.") : ""), 12, WINDOW.soft));
        final HoldButton[] b = new HoldButton[1];
        b[0] = new HoldButton(a, WINDOW, Lang.t("Hold to remove", "Zum Entfernen halten"), Lang.t("Removed", "Entfernt"), () -> {
            if (inUse(own.id) || !models.removeCustom(own.id)) { b[0].post(b[0]::again); c.addView(words(inUse(own.id) ? Lang.t("A picture needs this model right now.", "Ein Bild braucht dieses Modell gerade.") : Lang.t("Removing failed.", "Entfernen fehlgeschlagen."), 12, WINDOW.accent)); return; }
            c.postDelayed(() -> c.setVisibility(View.GONE), 900);
        });
        c.addView(b[0].shape(0, 14), line(h.dp(6), 0)); return c;
    }
    /** True while a waiting or running picture still needs this model. */
    private static boolean inUse(String packId) {
        for (StudioJobs.Job j : StudioService.JOBS.snapshot()) if (!j.finished() && j.payload instanceof StudioService.PictureTask && packId.equals(((StudioService.PictureTask) j.payload).packId)) return true;
        return false;
    }

    /** One picture model: what it is, and the one thing that can be done with it right now. */
    private final class ModelCard extends FrameLayout {
        private final ImageModels models; private final ImageCatalog.Pack p; private final AlertDialog[] window; private final TextView facts, says; private final ProgressButton load; private final Button stop; private final HoldButton remove; private boolean loaded, stopped;

        ModelCard(ImageModels models, ImageCatalog.Pack p, AlertDialog[] window) {
            super(a); this.models = models; this.p = p; this.window = window; LinearLayout c = modelCard(p.label); addView(c);
            facts = words("", 12, WINDOW.soft); c.addView(facts);
            load = new ProgressButton(a, WINDOW, "", true); c.addView(load, line(h.dp(4), 0));
            stop = quiet(h, WINDOW, Lang.t("Stop", "Stoppen"), v -> { stopped = true; StudioJobs.Job j = loading(p); if (j != null) StudioService.cancel(j.id); jobs.refresh(); update(); }); c.addView(stop, line(h.dp(2), 0));
            says = words("", 12, WINDOW.accent); says.setVisibility(GONE); c.addView(says);
            remove = new HoldButton(a, WINDOW, Lang.t("Hold to remove", "Zum Entfernen halten"), Lang.t("Removed", "Entfernt"), this::drop).shape(0, 14); c.addView(remove, line(h.dp(6), 0)); update();
        }
        boolean is(StudioJobs.Job j) { return j.payload instanceof StudioService.DownloadTask && p.id.equals(((StudioService.DownloadTask) j.payload).packId); }

        void update() {
            boolean installed = models.installed(p), weak = h.totalRamMb() > 0 && p.minRamMb > h.totalRamMb() + 600; StudioJobs.Job j = installed ? null : loading(p);
            facts.setText(Lang.t(p.noteEn, p.noteDe) + "\n" + p.sizeText() + " · " + p.license + (installed ? Lang.t(" · installed", " · installiert") : ""));
            if (weak) say(Lang.t("Needs more RAM than this phone has.", "Braucht mehr RAM, als dieses Handy hat."));
            remove.setVisibility(installed || remove.confirmed() ? VISIBLE : GONE); stop.setVisibility(j != null && !j.cancel.get() ? VISIBLE : GONE);
            if (j != null) { load.setVisibility(VISIBLE); load.start(); load.note(j.cancel.get() ? Lang.t("Stopping…", "Stoppe…") : j.state == StudioJobs.State.QUEUED ? Lang.t("Waiting…", "Wartet…") : j.stage); load.progress(j.cancel.get() || j.state == StudioJobs.State.QUEUED ? -1f : j.progress); loaded = true; return; }
            if (installed) {
                boolean paints = !p.modes.isEmpty();
                if (load.running() && paints) load.finish(Lang.t("Create a picture", "Bild erstellen"), v -> { close(); StudioService.PictureTask t = new StudioService.PictureTask(); t.packId = p.id; pictureDialog(t); });
                else if (!loaded || !paints) load.setVisibility(GONE);
                return;
            }
            load.setVisibility(weak ? GONE : VISIBLE); String label = label();
            if (load.running()) { load.setOnClickListener(this::start); load.back(label); fault(); } else load.reset(label, this::start);
        }
        /** A download that was stopped before goes on where it was. */
        private String label() {
            boolean begun = false; for (ImageCatalog.FileSpec f : p.files) if (models.partial(f) > 0) begun = true;
            return (begun ? Lang.t("Continue · ", "Weiterladen · ") : Lang.t("Download ", "Laden ")) + ImageModels.gb(models.missingBytes(p));
        }
        private void start(View v) { says.setVisibility(GONE); stopped = false; load.start(); download(p); update(); }
        private void fault() {
            if (stopped) return; StudioJobs.Job last = null; for (StudioJobs.Job j : StudioService.JOBS.snapshot()) if (is(j)) last = j;
            if (last != null && last.state == StudioJobs.State.FAILED && !last.error.isEmpty()) say(last.error);
        }
        private void say(String t) { says.setText(t); says.setVisibility(VISIBLE); }
        private void drop() {
            if (inUse(p.id)) { remove.post(remove::again); say(Lang.t("A picture needs this model right now.", "Ein Bild braucht dieses Modell gerade.")); return; }
            models.remove(p);
            if (models.installed(p)) { remove.post(remove::again); say(Lang.t("Removing failed.", "Entfernen fehlgeschlagen.")); return; }
            loaded = false; postDelayed(() -> { remove.again(); says.setVisibility(GONE); update(); }, 900);
        }
        private void close() { if (window[0] != null) window[0].dismiss(); }
    }

    private void offerDownload(ImageCatalog.Pack p, Runnable then) {
        h.dialog().setTitle(p.label).setMessage(Lang.t("This sharpener is needed once (", "Dieser Schärfer wird einmal gebraucht (") + ImageModels.gb(new ImageModels(StudioService.modelDir(a)).missingBytes(p))
                + Lang.t("). After the download your picture is enlarged by itself.", "). Nach dem Laden wird dein Bild von selbst vergrößert."))
            .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Download", "Laden"), (d, w) -> { if (!downloading(p)) download(p); then.run(); }).show();
    }

    /** The download of this pack that is waiting or running, or null. */
    private static StudioJobs.Job loading(ImageCatalog.Pack p) {
        for (StudioJobs.Job j : StudioService.JOBS.snapshot()) if (!j.finished() && StudioJobs.DOWNLOAD.equals(j.kind) && (p.label.equals(j.title) || j.payload instanceof StudioService.DownloadTask && p.id.equals(((StudioService.DownloadTask) j.payload).packId))) return j;
        return null;
    }
    /** True while a download of this pack is already waiting or running, so it is not queued twice. */
    private static boolean downloading(ImageCatalog.Pack p) { return loading(p) != null; }

    private void download(ImageCatalog.Pack p) {
        if (downloading(p)) return;
        StudioService.DownloadTask t = new StudioService.DownloadTask(); t.packId = p.id;
        started(StudioService.submit(a, StudioJobs.DOWNLOAD, p.label, t));
    }

    static int color(String hex) { return Color.parseColor(hex); }
}
