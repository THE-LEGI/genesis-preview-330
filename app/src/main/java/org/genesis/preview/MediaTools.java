package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.media.ExifInterface;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONObject;

/**
 * Update 78: small tools for one picture, one video or one sound. The owner chooses the file, sees the result at once and
 * keeps it with one tap. Everything happens on this phone, and the file itself stays as it is.
 */
@SuppressLint("ClickableViewAccessibility")
final class MediaTools extends Windows {
    /** What only the main window can do. */
    interface Files {
        /** Android's own window for one file. The answer comes to {@link #came}. */
        void pick(int request, String... kinds);
        /** Shows a file that was saved. */
        void show(Uri file, String mime, String name);
        /** Android's own window for a place of the owner's choice; {@code file} is copied there. */
        void elsewhere(File file, String mime, String name);
    }
    /** The numbers under which the file windows answer. From RAW on: the technical tools of the developer list. */
    static final int PICTURE = 9001, FRAME = 9002, FACTS = 9003, EVEN = 9004, RAW = 9100;
    static boolean mine(int request) { return request >= PICTURE && request < RAW + NativeMedia.LABELS.length; }
    /** The longest side of a picture that was made smaller, and the most a phone can turn in one piece. */
    static final int SMALL = 1600; private static final long WHOLE = 26_000_000L, GLANCE = 1_300_000L;
    private static final int LOUDER = 6;                                       // the tool of NativeMedia that evens out a sound

    private final StoreWindows.Host h; private final Files files; private final Handler main = new Handler(Looper.getMainLooper());
    MediaTools(StoreWindows.Host h, Files files) { super(h); this.h = h; this.files = files; }

    /** The list of tools and the window with a result, while they are open; the tool that was started last. */
    private AlertDialog list, shown; private int started = -1;
    /** The window behind the tile "Media tools". Work that runs or waits for its owner comes first. */
    void open() {
        if (CreatorService.running() || CreatorService.hasResult()) { job(); return; }
        final Sheet s = new Sheet(x -> x.show(data()));
        s.add(s.rows.tap(R.drawable.ic_image, Lang.t("Change a picture", "Ein Bild ändern"), () -> Lang.t("Turn, mirror, cut to a square, grey, smaller", "Drehen, spiegeln, quadratisch, grau, kleiner"), () -> files.pick(PICTURE, "image/*")));
        s.add(s.rows.tap(R.drawable.ic_film_strip, Lang.t("Take a picture out of a video", "Ein Bild aus einem Video holen"), () -> Lang.t("You choose the moment", "Du suchst den Moment aus"), () -> files.pick(FRAME, "video/*")));
        s.add(s.rows.tap(R.drawable.ic_waveform, Lang.t("Even out a sound", "Einen Ton angleichen"), () -> Lang.t("As loud as it can be without a crackle. Only WAV files.", "So laut, wie es ohne Knacken geht. Nur WAV-Dateien."), () -> files.pick(EVEN, "audio/x-wav", "audio/wav", "audio/vnd.wave")));
        s.add(s.rows.tap(R.drawable.ic_info, Lang.t("Facts about a file", "Angaben zu einer Datei"), () -> Lang.t("Size, length, date, camera and more", "Größe, Länge, Datum, Kamera und mehr"), () -> files.pick(FACTS, "image/*", "video/*", "audio/*")));
        if (h.developer()) {
            s.group(Lang.t("Developer", "Entwickler"));
            s.add(s.rows.tap(R.drawable.ic_wrench, Lang.t("All technical tools", "Alle technischen Werkzeuge"), () -> NativeMedia.LABELS.length + Lang.t(" tools, in English", " Werkzeuge, auf Englisch"), () -> h.from(s.dialog, this::raw)));
            s.add(s.rows.flip(R.drawable.ic_app_window, Lang.t("Background session", "Sitzung im Hintergrund"), () -> CreatorService.active() ? Lang.t("On · my answers go on when you leave me", "An · meine Antworten gehen weiter, wenn du mich verlässt") : Lang.t("Off", "Aus"), CreatorService::active, on -> { if (on) CreatorService.start(a, -1); else CreatorService.stopAll(); main.postDelayed(Rows::all, 400); }));
        }
        s.says(Cards.LABEL, LOOK.soft, () -> Lang.t("I work on a copy, here on the phone. Your file stays as it is.", "Ich arbeite an einer Kopie, hier auf dem Handy. Deine Datei bleibt, wie sie ist."));
        list = s.open(h.window().setTitle(Lang.t("Media tools", "Medien")).setNegativeButton(close(), null));
    }
    /** The technical list, as it was before. */
    private void raw() {
        final ListWindow[] w = new ListWindow[1];
        w[0] = ListWindow.open(a, h.window().setNegativeButton(back(), null), "Technical tools", "", (item, row) -> { int op = (Integer) item.about; if (NativeMedia.generated(op)) start(op, null); else files.pick(RAW + op, NativeMedia.mime(op)); }, x -> {
            List<ListWindow.Item> out = new ArrayList<>(); for (int i = 0; i < NativeMedia.LABELS.length; i++) out.add(new ListWindow.Item(NativeMedia.generated(i) ? R.drawable.ic_sparkle : NativeMedia.imageOp(i) ? R.drawable.ic_image : i == 3 || i == 4 ? R.drawable.ic_film_strip : R.drawable.ic_waveform, NativeMedia.LABELS[i], "", false, i)); x.show(out);
        });
    }
    /** The owner has chosen a file for one of the tools. What opens now leads back to the list. */
    void came(final int request, final Uri file) { if (list != null && list.isShowing()) h.from(list, () -> begin(request, file)); else begin(request, file); }
    private void begin(int request, Uri file) {
        if (request == PICTURE) picture(file); else if (request == FRAME) moment(file); else if (request == FACTS) facts(file); else if (request == EVEN) start(LOUDER, file); else if (request >= RAW) start(request - RAW, file);
    }

    // ---- a picture ---------------------------------------------------------------------------------------------
    /** What the owner wants to have changed. The square is cut first, then everything is turned the way it was seen. */
    static final class Change {
        int turns; boolean mirror, square, grey, small;
        void turn() { turns = turns + 1 & 3; }
        /** Mirrors what can be seen now, also after a turn. */
        void flip() { turns = 4 - turns & 3; mirror = !mirror; }
        boolean any() { return turns != 0 || mirror || square || grey || small; }
    }
    /** Width and height after the changes. */
    static int[] size(int w, int h, Change c) {
        if (c.square) w = h = Math.min(w, h);
        if (c.small && Math.max(w, h) > SMALL) { double k = (double) SMALL / Math.max(w, h); w = Math.max(1, (int) Math.round(w * k)); h = Math.max(1, (int) Math.round(h * k)); }
        return (c.turns & 1) == 1 ? new int[] {h, w} : new int[] {w, h};
    }
    /** A new picture with every change, made in one step so that nothing is drawn twice. {@code b} stays as it is. */
    static Bitmap made(Bitmap b, Change c) {
        int w = b.getWidth(), h = b.getHeight(), cw = c.square ? Math.min(w, h) : w, ch = c.square ? cw : h; int[] to = size(w, h, c);
        float kx = (float) ((c.turns & 1) == 1 ? to[1] : to[0]) / cw, ky = (float) ((c.turns & 1) == 1 ? to[0] : to[1]) / ch;
        Matrix m = new Matrix(); m.postTranslate(-((w - cw) / 2 + cw / 2f), -((h - ch) / 2 + ch / 2f)); m.postScale(c.mirror ? -kx : kx, ky); m.postRotate(90 * c.turns); m.postTranslate(to[0] / 2f, to[1] / 2f);
        Bitmap out = Bitmap.createBitmap(to[0], to[1], Bitmap.Config.ARGB_8888); out.setHasAlpha(b.hasAlpha()); Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        if (c.grey) { ColorMatrix grey = new ColorMatrix(); grey.setSaturation(0); p.setColorFilter(new ColorMatrixColorFilter(grey)); }
        new Canvas(out).drawBitmap(b, m, p); return out;
    }
    /** Reads a picture upright. @param dots the most it may have, @param real gets width and height of the file itself */
    private static Bitmap read(ContentResolver r, Uri file, long dots, int[] real) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true;
        try (InputStream in = r.openInputStream(file)) { BitmapFactory.decodeStream(in, null, o); }
        if (o.outWidth <= 0 || o.outHeight <= 0) throw new IOException(unread());
        int way = Upright.way(() -> r.openInputStream(file)), s = 1; boolean lies = Upright.lies(way); real[0] = lies ? o.outHeight : o.outWidth; real[1] = lies ? o.outWidth : o.outHeight;
        while ((long) (o.outWidth / s) * (o.outHeight / s) > dots) s *= 2;
        for (o.inJustDecodeBounds = false, o.inPreferredConfig = Bitmap.Config.ARGB_8888; ; s *= 2) {
            o.inSampleSize = s;
            try (InputStream in = r.openInputStream(file)) { Bitmap b = BitmapFactory.decodeStream(in, null, o); if (b == null) throw new IOException(unread()); return Upright.turn(b, way); }
            catch (OutOfMemoryError little) { if (s > 16) throw new IOException(full()); }
        }
    }
    private static String unread() { return Lang.t("I cannot read this picture.", "Dieses Bild kann ich nicht lesen."); }
    private static String full() { return Lang.t("The free memory is not enough for this. Close other apps and try again.", "Der freie Speicher reicht dafür nicht. Schließe andere Apps und versuch es noch einmal."); }

    private void picture(final Uri file) {
        final Change c = new Change(); final Bitmap[] glance = new Bitmap[1]; final int[] real = new int[2]; final String[] name = {""}; final long[] bytes = {-1}; final AlertDialog[] d = new AlertDialog[1];
        final LinearLayout box = column(); final Stage stage = new Stage(a); box.addView(stage, new LinearLayout.LayoutParams(-1, stage.high));
        final TextView line = text(Lang.t("I open the picture…", "Ich öffne das Bild…"), Cards.DETAIL, LOOK.soft); line.setGravity(Gravity.CENTER); box.addView(line);
        final LinearLayout tools = new LinearLayout(a); tools.setBaselineAligned(false); box.addView(tools, below(px(2)));
        final ProgressButton save = new ProgressButton(a, LOOK, Lang.t("Save a copy", "Kopie speichern"), true); save.setEnabled(false); box.addView(save, below(px(10)));
        final Runnable tell = () -> { int[] now = size(real[0], real[1], c); line.setText(real[0] == 0 ? "" : now[0] == real[0] && now[1] == real[1] ? dots(real) + (bytes[0] > 0 ? " · " + Lang.size(bytes[0]) : "") : dots(real) + "  →  " + dots(now)); };
        final Runnable keep = () -> {
            save.start(); final Change want = new Change(); want.turns = c.turns; want.mirror = c.mirror; want.square = c.square; want.grey = c.grey; want.small = c.small;
            h.beside(() -> finished(file, want, name[0], save), r -> { if (r == null) save.back(null); else saved(save, r); });
        };
        final Runnable changed = () -> { Bitmap b = glance[0]; if (b == null) return; Change seen = new Change(); seen.turns = c.turns; seen.mirror = c.mirror; seen.square = c.square; seen.grey = c.grey; stage.set(made(b, seen)); tell.run(); save.reset(Lang.t("Save a copy", "Kopie speichern"), v -> keep.run()); save.setEnabled(c.any()); };
        tool(tools, R.drawable.ic_arrow_clockwise, Lang.t("Turn", "Drehen"), false, on -> { if (glance[0] == null) return; c.turn(); stage.turn(changed); });
        tool(tools, R.drawable.ic_flip_horizontal, Lang.t("Mirror", "Spiegeln"), false, on -> { if (glance[0] == null) return; c.flip(); stage.flip(changed); });
        tool(tools, R.drawable.ic_crop, Lang.t("Square", "Quadrat"), true, on -> { c.square = on; changed.run(); });
        tool(tools, R.drawable.ic_circle_half, Lang.t("Grey", "Grau"), true, on -> { c.grey = on; changed.run(); });
        tool(tools, R.drawable.ic_resize, Lang.t("Smaller", "Kleiner"), true, on -> { c.small = on; changed.run(); }); even(tools);
        d[0] = h.window().setTitle(Lang.t("Change a picture", "Ein Bild ändern")).setView(scroll(box)).setNegativeButton(close(), null).show();
        h.beside(() -> { name[0] = name(file, "picture"); bytes[0] = bytes(file); glance[0] = read(a.getContentResolver(), file, GLANCE, real); return data(); },
            r -> { if (r == null) { d[0].dismiss(); return; } stage.show(glance[0]); tell.run(); });
    }
    /** The copy in full size, in the gallery. Without a see-through part it becomes a JPEG, which is far smaller at the same look. */
    private JSONObject finished(Uri file, Change c, String name, ProgressButton bar) throws IOException {
        int[] real = new int[2]; Bitmap whole = null, out = null; File place = File.createTempFile("genesis-media-", ".tmp", a.getCacheDir());
        try {
            // For a small copy the reader halves the picture as often as it can: that is smoother than one big step.
            long dots = WHOLE; if (c.small) { int[] at = new int[2]; bounds(file, at); int s = 1; while (Math.max(at[0], at[1]) / (s * 2) >= SMALL) s *= 2; dots = Math.max(1, (long) (at[0] / s) * (at[1] / s)); }
            for (int half = 0; ; half++) {
                try { whole = read(a.getContentResolver(), file, dots >> 2 * half, real); part(bar, .4f); out = made(whole, c); break; }
                catch (OutOfMemoryError little) { if (whole != null) whole.recycle(); whole = null; if (half > 2) throw new IOException(full()); }
            }
            part(bar, .6f); boolean clear = out.hasAlpha(); String mime = clear ? "image/png" : "image/jpeg";
            try (FileOutputStream o = new FileOutputStream(place)) { if (!out.compress(clear ? Bitmap.CompressFormat.PNG : Bitmap.CompressFormat.JPEG, c.small ? 90 : 95, o)) throw new IOException(full()); }
            part(bar, .9f); String called = stem(name) + "-gen." + (clear ? "png" : "jpg"); PictureSaver.Saved s = PictureSaver.save(a, place, called, mime);
            return data("uri", String.valueOf(s.uri == null ? Uri.fromFile(new File(s.where)) : s.uri), "mime", mime, "name", called, "card", s.card, "line", out.getWidth() + " × " + out.getHeight() + " · " + Lang.size(place.length()));
        } finally { if (whole != null) whole.recycle(); if (out != null) out.recycle(); place.delete(); }
    }
    private void bounds(Uri file, int[] at) throws IOException { BitmapFactory.Options o = new BitmapFactory.Options(); o.inJustDecodeBounds = true; try (InputStream in = a.getContentResolver().openInputStream(file)) { BitmapFactory.decodeStream(in, null, o); } at[0] = o.outWidth; at[1] = o.outHeight; }
    private void part(ProgressButton bar, float to) { main.post(() -> bar.progress(to)); }
    /** The button of a window whose copy lies in the gallery now: it says so and leads there. */
    private void saved(ProgressButton b, final JSONObject r) {
        final String name = r.optString("name"); b.finish(Lang.t("Saved. Show it", "Gespeichert. Zeigen"), v -> files.show(Uri.parse(r.optString("uri")), r.optString("mime"), name));
        h.tell(Lang.t("Saved as ", "Gespeichert als ") + name + (r.optBoolean("card") ? Lang.t(", on the memory card", ", auf der Speicherkarte") : "") + (r.optString("line").isEmpty() ? "" : " · " + r.optString("line")));
    }

    /** The place where a picture is seen. It turns and mirrors under the finger, then the real result takes its place. */
    @SuppressLint("ViewConstructor")
    static final class Stage extends FrameLayout {
        final int high; private final ImageView view; private boolean moving;
        Stage(Context c) {
            super(c); high = Math.min(Math.round(c.getResources().getDisplayMetrics().heightPixels * .40f), Cards.px(c, 340)); setBackground(Cards.shape(c, LOOK.raised, Cards.CARD)); setClipToOutline(true);
            view = new ImageView(c); view.setScaleType(ImageView.ScaleType.FIT_CENTER); addView(view, new LayoutParams(-1, -1)); Shimmer.wait(view, LOOK, Cards.CARD);
        }
        void show(Bitmap b) { view.setAlpha(Motion.off(getContext()) ? 1f : 0f); view.setImageBitmap(b); view.animate().alpha(1f).setDuration(220).start(); view.setContentDescription(Lang.t("The picture", "Das Bild")); }
        void set(Bitmap b) { view.animate().cancel(); moving = false; view.setAlpha(1f); view.setRotation(0); view.setScaleX(1); view.setScaleY(1); view.setImageBitmap(b); }
        /** A quarter turn. A picture that changes from upright to lying gets smaller or larger on the way, so nothing jumps at the end. */
        void turn(Runnable then) {
            android.graphics.drawable.Drawable d = view.getDrawable(); float w = view.getWidth(), t = view.getHeight(); if (moving || d == null || w <= 0 || t <= 0 || Motion.off(getContext())) { then.run(); return; }
            float pw = Math.max(1, d.getIntrinsicWidth()), ph = Math.max(1, d.getIntrinsicHeight()), k = Math.min(w / ph, t / pw) / Math.min(w / pw, t / ph); moving = true;
            view.animate().rotation(90).scaleX(k).scaleY(k).setDuration(240).withEndAction(then).start();
        }
        void flip(Runnable then) { if (moving || Motion.off(getContext())) { then.run(); return; } moving = true; view.animate().scaleX(-1).setDuration(240).withEndAction(then).start(); }
    }
    private interface Tap { void tap(boolean on); }
    /** One tool under the picture: a sign with its name. A {@code stays} tool is on or off, the others act at once. */
    private void tool(LinearLayout line, int icon, String name, final boolean stays, final Tap act) {
        final LinearLayout v = new LinearLayout(a); v.setOrientation(LinearLayout.VERTICAL); v.setGravity(Gravity.CENTER); v.setMinimumHeight(px(58)); v.setPadding(px(2), px(8), px(2), px(6)); v.setBackground(Cards.touch(a, LOOK, LOOK.raised, Cards.SMALL));
        final ImageView i = Icons.view(a, icon, LOOK.text, Icons.MID); v.addView(i, new LinearLayout.LayoutParams(px(Icons.MID), px(Icons.MID))); final TextView t = Cards.text(a, name, Cards.LABEL, LOOK.soft); t.setGravity(Gravity.CENTER); t.setSingleLine(true); t.setPadding(0, px(4), 0, 0); v.addView(t);
        v.setContentDescription(name); v.setFocusable(true); final boolean[] on = {false};
        v.setOnClickListener(x -> {
            if (stays) { on[0] = !on[0]; v.setBackground(Cards.touch(a, LOOK, on[0] ? LOOK.accent : LOOK.raised, Cards.SMALL)); i.setImageDrawable(Icons.of(a, icon, on[0] ? LOOK.onAccent : LOOK.text, Icons.MID)); t.setTextColor(on[0] ? LOOK.onAccent : LOOK.soft); v.setSelected(on[0]); if (Build.VERSION.SDK_INT >= 30) v.setStateDescription(on[0] ? Lang.t("On", "An") : Lang.t("Off", "Aus")); Motion.toggleTick(v, on[0]); }
            act.tap(on[0]);
        });
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1f); p.setMargins(line.getChildCount() == 0 ? 0 : px(2), 0, px(2), 0); line.addView(v, p);
    }
    /** The names under the signs share one size: the largest at which the longest of them is still whole. */
    private void even(final LinearLayout line) {
        line.addOnLayoutChangeListener((v, l, t, r, b, wasL, wasT, wasR, wasB) -> {
            if (r - l == wasR - wasL) return; float whole = Cards.LABEL * a.getResources().getDisplayMetrics().scaledDensity, k = 1f; final List<TextView> names = new ArrayList<>();
            for (int i = 0; i < line.getChildCount(); i++) {
                LinearLayout one = (LinearLayout) line.getChildAt(i); TextView n = (TextView) one.getChildAt(1); names.add(n); float room = one.getWidth() - one.getPaddingLeft() - one.getPaddingRight() - 1;
                Paint p = new Paint(n.getPaint()); p.setTextSize(whole); k = Math.min(k, room / Math.max(1, p.measureText(n.getText().toString())));
            }
            final float size = whole * Math.max(.6f, k); line.post(() -> { for (TextView n : names) n.setTextSize(TypedValue.COMPLEX_UNIT_PX, size); });
        });
    }

    // ---- one moment of a video ---------------------------------------------------------------------------------
    /** Reads single pictures of a video, one after the other on its own thread. Only the newest wish counts. */
    private final class Film {
        private final ExecutorService one = Executors.newSingleThreadExecutor(); private final MediaMetadataRetriever r = new MediaMetadataRetriever(); private final Uri file; private volatile long wish = -1; private volatile boolean closed;
        long millis; int wide, high;
        Film(Uri file) { this.file = file; }
        interface Seen { void seen(Bitmap b); }
        void open(final Runnable ready, final Runnable not) {
            one.execute(() -> {
                boolean good = false;
                try { r.setDataSource(a, file); millis = number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)); int w = (int) number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)), t = (int) number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)); long turned = number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)); boolean lies = turned == 90 || turned == 270; wide = lies ? t : w; high = lies ? w : t; good = millis > 0 && wide > 0 && high > 0; }
                catch (RuntimeException e) { DiagLog.add("media", "video not opened: " + e.getClass().getSimpleName()); }
                final boolean go = good; main.post(go ? ready : not);
            });
        }
        /** @param exact the very picture of this moment; without it the next one that can be read quickly */
        void look(final long at, final boolean exact, final Seen seen) {
            wish = at; if (closed) return;
            one.execute(() -> {
                if (closed || wish != at) return; Bitmap b = null;
                try {
                    int how = exact ? MediaMetadataRetriever.OPTION_CLOSEST : MediaMetadataRetriever.OPTION_CLOSEST_SYNC; double k = Math.min(1.0, 1080.0 / Math.max(wide, high));
                    b = Build.VERSION.SDK_INT >= 27 ? r.getScaledFrameAtTime(at * 1000, how, Math.max(1, (int) (wide * k)), Math.max(1, (int) (high * k))) : r.getFrameAtTime(at * 1000, how);
                } catch (RuntimeException | OutOfMemoryError e) { DiagLog.add("media", "no picture at " + at + " ms: " + e.getClass().getSimpleName()); }
                final Bitmap got = b; if (got != null) main.post(() -> { if (!closed) seen.seen(got); });
            });
        }
        Bitmap whole(final long at) throws Exception { return one.submit(() -> r.getFrameAtTime(at * 1000, MediaMetadataRetriever.OPTION_CLOSEST)).get(); }
        void close() { if (closed) return; closed = true; one.execute(() -> { try { r.release(); } catch (Exception ignored) {} }); one.shutdown(); }
    }
    private void moment(final Uri file) {
        final Film film = new Film(file); final AlertDialog[] d = new AlertDialog[1];
        final LinearLayout box = column(); final Stage stage = new Stage(a); box.addView(stage, new LinearLayout.LayoutParams(-1, stage.high));
        final TextView line = text(Lang.t("I open the video…", "Ich öffne das Video…"), Cards.DETAIL, LOOK.soft); line.setGravity(Gravity.CENTER); box.addView(line);
        final LinearLayout seek = new LinearLayout(a); seek.setGravity(Gravity.CENTER_VERTICAL); final SeekBar bar = new SeekBar(a); bar.setEnabled(false); bar.setContentDescription(Lang.t("Moment of the video", "Moment des Videos")); bar.setMinimumHeight(px(48));
        bar.setProgressTintList(ColorStateList.valueOf(LOOK.accent)); bar.setThumbTintList(ColorStateList.valueOf(LOOK.accent)); bar.setProgressBackgroundTintList(ColorStateList.valueOf(LOOK.off));
        final ImageButton before = step(R.drawable.ic_caret_left, Lang.t("A little earlier", "Ein wenig früher")), after = step(R.drawable.ic_caret_right, Lang.t("A little later", "Ein wenig später"));
        seek.addView(before, new LinearLayout.LayoutParams(px(48), px(48))); seek.addView(bar, new LinearLayout.LayoutParams(0, -2, 1f)); seek.addView(after, new LinearLayout.LayoutParams(px(48), px(48))); box.addView(seek);
        final ProgressButton save = new ProgressButton(a, LOOK, Lang.t("Save this picture", "Dieses Bild speichern"), true); save.setEnabled(false); box.addView(save, below(px(8)));
        final Runnable keep = () -> { save.start(); final long at = bar.getProgress(); h.beside(() -> frame(film, file, at, save), r -> { if (r == null) save.back(null); else saved(save, r); }); };
        final Runnable tell = () -> line.setText(clock(bar.getProgress()) + Lang.t(" of ", " von ") + clock(film.millis) + " · " + film.wide + " × " + film.high);
        final Runnable fresh = () -> { tell.run(); if (!save.running()) { save.reset(Lang.t("Save this picture", "Dieses Bild speichern"), v -> keep.run()); save.setEnabled(true); } };
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar b, int at, boolean user) { fresh.run(); if (user) film.look(at, false, stage::set); }
            @Override public void onStartTrackingTouch(SeekBar b) { }
            @Override public void onStopTrackingTouch(SeekBar b) { film.look(b.getProgress(), true, stage::set); }
        });
        before.setOnClickListener(v -> { bar.setProgress(Math.max(0, bar.getProgress() - 100)); film.look(bar.getProgress(), true, stage::set); });
        after.setOnClickListener(v -> { bar.setProgress(Math.min(bar.getMax(), bar.getProgress() + 100)); film.look(bar.getProgress(), true, stage::set); });
        box.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() { @Override public void onViewAttachedToWindow(View v) { } @Override public void onViewDetachedFromWindow(View v) { film.close(); } });
        d[0] = h.window().setTitle(Lang.t("A picture out of a video", "Ein Bild aus einem Video")).setView(scroll(box)).setNegativeButton(close(), null).show();
        film.open(() -> { bar.setMax((int) Math.min(Integer.MAX_VALUE, film.millis)); bar.setEnabled(true); bar.setKeyProgressIncrement(100); bar.setProgress((int) (film.millis / 2)); fresh.run(); film.look(bar.getProgress(), true, stage::show); },
            () -> { d[0].dismiss(); h.tell(Lang.t("I cannot open this video.", "Dieses Video kann ich nicht öffnen.")); });
    }
    private ImageButton step(int icon, String says) { ImageButton b = new ImageButton(a); b.setImageDrawable(Icons.of(a, icon, LOOK.text, Icons.BIG)); b.setBackground(Cards.touch(a, LOOK, 0, Cards.BIG)); b.setContentDescription(says); return b; }
    /** The picture of this moment in the full size of the video. */
    private JSONObject frame(Film film, Uri file, long at, ProgressButton bar) throws Exception {
        File place = File.createTempFile("genesis-media-", ".tmp", a.getCacheDir()); Bitmap b = null;
        try {
            b = film.whole(at); if (b == null) throw new IOException(Lang.t("I got no picture at this moment. Choose another one.", "An dieser Stelle bekam ich kein Bild. Nimm eine andere.")); part(bar, .6f);
            try (FileOutputStream o = new FileOutputStream(place)) { if (!b.compress(Bitmap.CompressFormat.JPEG, 95, o)) throw new IOException(full()); }
            part(bar, .9f); String called = stem(name(file, "video")) + "-" + clock(at).replace(':', '-').replace('.', '-').replace(',', '-') + ".jpg"; PictureSaver.Saved s = PictureSaver.save(a, place, called, "image/jpeg");
            return data("uri", String.valueOf(s.uri == null ? Uri.fromFile(new File(s.where)) : s.uri), "mime", "image/jpeg", "name", called, "card", s.card, "line", b.getWidth() + " × " + b.getHeight() + " · " + Lang.size(place.length()));
        } finally { if (b != null) b.recycle(); place.delete(); }
    }

    // ---- facts about a file ------------------------------------------------------------------------------------
    private void facts(final Uri file) {
        ListWindow.open(a, h.window().setNegativeButton(close(), null), Lang.t("Facts about this file", "Angaben zu dieser Datei"), Lang.t("I found out nothing about this file.", "Über diese Datei habe ich nichts herausgefunden."), null, w -> {
            final List<ListWindow.Item> out = new ArrayList<>(); h.beside(() -> { tell(out, file); return data(); }, r -> w.show(out));
        });
    }
    private void fact(List<ListWindow.Item> out, int icon, String what, String value) { if (value != null && !value.trim().isEmpty()) out.add(new ListWindow.Item(icon, value.trim(), what, false, null)); }
    private void tell(List<ListWindow.Item> out, Uri file) {
        ContentResolver r = a.getContentResolver(); String mime = String.valueOf(r.getType(file)); long bytes = bytes(file);
        fact(out, mime.startsWith("video/") ? R.drawable.ic_film_strip : mime.startsWith("audio/") ? R.drawable.ic_music_note : R.drawable.ic_image, Lang.t("Name", "Name"), name(file, "")); fact(out, R.drawable.ic_files, Lang.t("Kind", "Art"), "null".equals(mime) ? "" : mime.replaceFirst("^[a-z]+/(x-)?", "").toUpperCase(Locale.ROOT)); if (bytes > 0) fact(out, R.drawable.ic_hard_drives, Lang.t("Size of the file", "Größe der Datei"), Lang.size(bytes));
        if (mime.startsWith("video/") || mime.startsWith("audio/")) media(out, file, mime.startsWith("video/")); else photo(out, file);
    }
    private void photo(List<ListWindow.Item> out, Uri file) {
        try {
            int[] at = new int[2]; bounds(file, at); int way = Upright.way(() -> a.getContentResolver().openInputStream(file)); if (at[0] > 0) { int w = Upright.lies(way) ? at[1] : at[0], t = Upright.lies(way) ? at[0] : at[1]; fact(out, R.drawable.ic_arrows_out, Lang.t("Width × height", "Breite × Höhe"), w + " × " + t + (w * (long) t >= 1_000_000 ? String.format(Lang.german() ? Locale.GERMAN : Locale.ENGLISH, " (%.1f %s)", w * (double) t / 1e6, Lang.t("megapixels", "Megapixel")) : "")); }
            try (InputStream in = a.getContentResolver().openInputStream(file)) {
                if (in == null) return; ExifInterface x = new ExifInterface(in); String made = x.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL), maker = x.getAttribute(ExifInterface.TAG_MAKE), model = x.getAttribute(ExifInterface.TAG_MODEL);
                if (made != null && made.length() >= 16) fact(out, R.drawable.ic_calendar_blank, Lang.t("Taken on", "Aufgenommen am"), day(made.substring(0, 10).replace(':', '-')) + ", " + made.substring(11, 16));
                fact(out, R.drawable.ic_camera, Lang.t("Camera", "Kamera"), model == null ? maker : maker == null || model.toLowerCase(Locale.ROOT).startsWith(maker.toLowerCase(Locale.ROOT)) ? model : maker + " " + model);
                double shut = x.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, 0), open = x.getAttributeDouble(ExifInterface.TAG_F_NUMBER, 0); int speed = x.getAttributeInt("PhotographicSensitivity", x.getAttributeInt("ISOSpeedRatings", 0));
                String light = (shut > 0 ? (shut >= .5 ? String.format(Locale.ROOT, "%.1f s", shut) : "1/" + Math.round(1 / shut) + " s") : "") + (open > 0 ? String.format(Locale.ROOT, "  ·  f/%.1f", open) : "") + (speed > 0 ? "  ·  ISO " + speed : ""); fact(out, R.drawable.ic_sun_horizon, Lang.t("Light", "Belichtung"), light.replaceFirst("^\\s*·\\s*", ""));
                fact(out, R.drawable.ic_compass, Lang.t("Place of the photo. Android may hide it from me.", "Ort des Fotos. Android kann ihn vor mir verbergen."), x.getLatLong(new float[2]) ? Lang.t("The place where it was taken is in this file", "Der Ort der Aufnahme steht in dieser Datei") : Lang.t("I see no place in this file", "Ich sehe in dieser Datei keinen Ort"));
            }
        } catch (IOException | RuntimeException e) { DiagLog.add("media", "picture facts: " + e.getClass().getSimpleName()); }
    }
    private void media(List<ListWindow.Item> out, Uri file, boolean video) {
        MediaMetadataRetriever r = new MediaMetadataRetriever(); Locale l = Lang.german() ? Locale.GERMAN : Locale.ENGLISH;
        try {
            r.setDataSource(a, file); long ms = number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)), rate = number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)); if (ms > 0) fact(out, R.drawable.ic_timer, Lang.t("Length", "Länge"), clock(ms));
            if (video) {
                long w = number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)), t = number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)), turned = number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)); if (w > 0 && t > 0) fact(out, R.drawable.ic_arrows_out, Lang.t("Width × height", "Breite × Höhe"), turned == 90 || turned == 270 ? t + " × " + w : w + " × " + t);
                if (Build.VERSION.SDK_INT >= 28 && ms > 0) { long n = number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)); if (n > 0) fact(out, R.drawable.ic_film_slate, Lang.t("Pictures a second", "Bilder je Sekunde"), String.format(l, "%.1f", n * 1000.0 / ms)); }
                fact(out, R.drawable.ic_speaker_high, Lang.t("Sound", "Ton"), "yes".equalsIgnoreCase(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)) ? Lang.t("With sound", "Mit Ton") : Lang.t("Without sound", "Ohne Ton"));
            } else {
                fact(out, R.drawable.ic_music_notes, Lang.t("Title", "Titel"), r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)); fact(out, R.drawable.ic_microphone, Lang.t("By", "Von"), r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)); fact(out, R.drawable.ic_vinyl_record, "Album", r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM));
                if (Build.VERSION.SDK_INT >= 31) { long hz = number(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)); if (hz > 0) fact(out, R.drawable.ic_waveform, Lang.t("Sampling", "Abtastung"), String.format(l, "%.1f kHz", hz / 1000.0)); }
            }
            if (rate > 0) fact(out, R.drawable.ic_gauge, Lang.t("Data a second", "Daten je Sekunde"), rate >= 1_000_000 ? String.format(l, "%.1f Mbit/s", rate / 1e6) : rate / 1000 + " kbit/s");
        } catch (RuntimeException e) { DiagLog.add("media", "file facts: " + e.getClass().getSimpleName()); }
        finally { try { r.release(); } catch (Exception ignored) { } }
    }

    // ---- work in the background --------------------------------------------------------------------------------
    /** Starts one of the tools that go on when the owner leaves the app. */
    private void start(final int op, final Uri file) {
        if (op < 0 || op >= NativeMedia.LABELS.length || !NativeMedia.generated(op) && file == null) return; if (CreatorService.running() || CreatorService.hasResult()) { job(); return; }
        h.owner(Lang.t("Work on this file", "Diese Datei bearbeiten"), password -> h.ask("authorize_local_action", data("password", password, "confirmed", true), r -> {
            if (!CreatorService.submit(a, op, file, System.currentTimeMillis())) { h.tell(Lang.t("Android does not let me work in the background now.", "Android lässt mich gerade nicht im Hintergrund arbeiten.")); return; } started = op; job();
        }));
    }
    /** The running work, then what came out of it. A notice leads here too. */
    void job() {
        if (CreatorService.hasResult()) { CreatorService.Result r = CreatorService.take(); if (r != null) result(r); return; } if (!CreatorService.running()) { open(); return; }
        final LinearLayout box = column(); final ProgressButton bar = new ProgressButton(a, LOOK, Lang.t("I work on it…", "Ich arbeite daran…"), true); box.addView(text(Lang.t("You can leave me meanwhile. I tell you when it is ready.", "Du kannst mich solange verlassen. Ich sage dir Bescheid, wenn es fertig ist."), Cards.READ, LOOK.text)); box.addView(bar, below(px(10)));
        final AlertDialog d = h.window().setTitle(name(CreatorService.op() < 0 ? started : CreatorService.op())).setView(scroll(box)).setNegativeButton(Lang.t("Stop", "Stopp"), (x, y) -> CreatorService.cancelJob()).setPositiveButton(Lang.t("Hide", "Ausblenden"), null).show(); bar.start(); bar.progress(-1);
        main.post(new Runnable() { @Override public void run() {
            if (!d.isShowing()) return; if (CreatorService.running()) { main.postDelayed(this, 200); return; }
            final CreatorService.Result r = CreatorService.take(); if (r != null) h.from(d, () -> result(r)); d.dismiss();      // the result has the same title, so it takes the place of this window
        } });
    }
    private void result(final CreatorService.Result r) {
        final boolean sound = NativeMedia.exportMime(r.op).startsWith("audio/"); final LinearLayout box = column();
        if (r.output == null) { box.addView(reading(r.failed ? sound && r.op != 5 ? Lang.t("I can only work on plain WAV files (16 bit). This file is something else.", "Ich kann nur einfache WAV-Dateien (16 Bit) bearbeiten. Diese Datei ist etwas anderes.") : Lang.t("That did not work with this file.", "Mit dieser Datei hat das nicht geklappt.") : r.info)); h.window().setTitle(name(r.op)).setView(scroll(box)).setNegativeButton(close(), null).show(); return; }
        final String mime = NativeMedia.exportMime(r.op), called = "Gen-" + new java.text.SimpleDateFormat("yyyy-MM-dd-HHmmss", Locale.ROOT).format(new java.util.Date()) + (sound ? ".wav" : ".png");
        if (!sound) { Stage stage = new Stage(a); box.addView(stage, new LinearLayout.LayoutParams(-1, stage.high)); Bitmap b = BitmapFactory.decodeFile(r.output.getPath()); if (b != null) stage.show(b); }
        box.addView(text(r.op == LOUDER ? Lang.t("The sound is evened out. Listen to it, then save it.", "Der Ton ist angeglichen. Hör ihn dir an, dann speichere ihn.") : r.info, Cards.DETAIL, LOOK.soft));
        final ProgressButton save = new ProgressButton(a, LOOK, Lang.t("Save it", "Speichern"), true); box.addView(save, below(px(8)));
        save.setOnClickListener(v -> { save.start(); h.beside(() -> { PictureSaver.Saved s = PictureSaver.save(a, r.output, called, mime); return data("uri", String.valueOf(s.uri == null ? Uri.fromFile(new File(s.where)) : s.uri), "mime", mime, "name", called, "card", s.card, "line", Lang.size(r.output.length())); }, x -> { if (x == null) save.back(null); else saved(save, x); }); });
        AlertDialog.Builder b = h.window().setTitle(name(r.op)).setView(scroll(box)).setNegativeButton(close(), null).setNeutralButton(Lang.t("Another place", "Anderer Ort"), null); if (sound) b.setPositiveButton(Lang.t("Listen", "Anhören"), null);
        final AlertDialog d = shown = b.show(); stays(d, AlertDialog.BUTTON_NEUTRAL, () -> files.elsewhere(r.output, mime, called)); if (sound) stays(d, AlertDialog.BUTTON_POSITIVE, () -> files.show(Uri.fromFile(r.output), mime, called));
        box.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() { @Override public void onViewAttachedToWindow(View v) { } @Override public void onViewDetachedFromWindow(View v) { if (!leaving) r.output.delete(); } });
    }
    /** Android's window for a place is open: the file must stay until it has been copied. */
    boolean leaving;
    /** The owner is back from that window, with a copy or without. The file stays only while its window is still open. */
    void left(File file) { leaving = false; if (file != null && (shown == null || !shown.isShowing())) file.delete(); }
    private static String name(int op) { return op == LOUDER ? Lang.t("Even out a sound", "Einen Ton angleichen") : op >= 0 && op < NativeMedia.LABELS.length ? NativeMedia.LABELS[op] : Lang.t("Media tools", "Medien"); }

    // ---- small things ------------------------------------------------------------------------------------------
    static long number(String s) { try { return s == null ? 0 : Long.parseLong(s.trim()); } catch (NumberFormatException e) { return 0; } }
    /** 1:03.4, or 1:02:03 for something longer than an hour. */
    static String clock(long ms) { long s = ms / 1000; return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Lang.german() ? Locale.GERMAN : Locale.ENGLISH, "%d:%04.1f", s / 60, ms / 100 % 600 / 10.0); }
    private static String dots(int[] at) { return at[0] + " × " + at[1]; }
    /** The name without its ending, without signs that a card does not take. */
    static String stem(String name) { String s = name.replaceFirst("\\.[A-Za-z0-9]{1,5}$", "").replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]", "-").trim(); return s.isEmpty() ? "Gen" : s.length() > 60 ? s.substring(0, 60).trim() : s; }
    private String name(Uri file, String none) {
        try (Cursor c = "content".equals(file.getScheme()) ? a.getContentResolver().query(file, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null) : null) { if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0); } catch (RuntimeException ignored) { }
        return "file".equals(file.getScheme()) && file.getLastPathSegment() != null ? file.getLastPathSegment() : none;
    }
    private long bytes(Uri file) {
        try (Cursor c = "content".equals(file.getScheme()) ? a.getContentResolver().query(file, new String[] {OpenableColumns.SIZE}, null, null, null) : null) { if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getLong(0); } catch (RuntimeException ignored) { }
        return "file".equals(file.getScheme()) && file.getPath() != null ? new File(file.getPath()).length() : -1;
    }
}
