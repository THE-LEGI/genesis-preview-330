package org.genesis.preview;

import android.app.Activity;
import android.app.Dialog;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Update 67: a gallery inside Gen. It shows the pictures and videos that are on the phone, newest first, as a grid, by album, and one at a time.
 * She only reads them to show them. Nothing is copied, changed, deleted or sent anywhere. Android asks the owner for the permission first.
 */
final class GalleryScreen {
    private GalleryScreen() {}
    static final int PERMISSION = 3701;
    interface Host { Viewer.Host viewer(); void ask(Uri picture); }

    static final class Item {
        long id, date, duration, size; int width, height; boolean video; String name = "", album = "";
        Uri uri() { return ContentUris.withAppendedId(video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id); }
    }

    private static final int TEXT = 0xFFEDEAF7, SECOND = 0xFFB9B0EE, ACCENT = 0xFFB39DFF, INK = 0xFF1D1546;
    private static Page live;

    /** The permissions Android wants for reading pictures and videos on this version. */
    static String[] wanted() {
        if (Build.VERSION.SDK_INT >= 34) return new String[]{"android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"};
        if (Build.VERSION.SDK_INT >= 33) return new String[]{"android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO"};
        return new String[]{"android.permission.READ_EXTERNAL_STORAGE"};
    }
    /** True when the owner allowed at least a part (on newer phones the owner may allow only chosen pictures). */
    static boolean allowed(Context c) { for (String p : wanted()) if (c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) return true; return false; }
    /** Android answered the permission question. */
    static void answered() { Page p = live; if (p != null && !p.closed) p.start(); }

    static void open(final Activity a, final Host host) {
        if (a == null || a.isFinishing()) return;
        final Dialog dialog = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        final Page p = new Page(a, dialog, host); live = p;
        dialog.setContentView(p.frame);
        p.frame.setOnApplyWindowInsetsListener((v, in) -> {
            int l, t, r, b;
            if (Build.VERSION.SDK_INT >= 30) { android.graphics.Insets bars = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout()); l = bars.left; t = bars.top; r = bars.right; b = bars.bottom; }
            else { l = in.getSystemWindowInsetLeft(); t = in.getSystemWindowInsetTop(); r = in.getSystemWindowInsetRight(); b = in.getSystemWindowInsetBottom(); }
            v.setPadding(l, t, r, b); return in;
        });
        Window w = dialog.getWindow();
        if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF120F2A)); }
        Viewer.immerse(w); Viewer.track(dialog, true);
        dialog.setOnDismissListener(d -> { p.closed = true; if (live == p) live = null; p.pool.shutdownNow(); p.small.close(); p.thumbs.evictAll(); Viewer.track(dialog, false); });
        // The back key leads from an album to the albums first, and only from there out.
        dialog.setOnKeyListener((d, code, e) -> {
            if (code != android.view.KeyEvent.KEYCODE_BACK || p.album == null) return false;
            if (e.getAction() == android.view.KeyEvent.ACTION_UP && !e.isCanceled()) { p.album = null; p.show(); }
            return true;
        });
        Origin.page(dialog); dialog.show(); p.start();
    }

    private static final class Page {
        final Activity a; final Dialog dialog; final Host host; final FrameLayout frame; final Handler ui = new Handler(Looper.getMainLooper());
        final ExecutorService pool = Executors.newFixedThreadPool(2); final LruCache<String, Bitmap> thumbs = new LruCache<>(240);
        /** Update 78: the small pictures have their own threads, so the list and the large picture never wait behind them. */
        final GalleryRules.Reader small = new GalleryRules.Reader(3);
        final List<Item> all = new ArrayList<>(); List<Item> shown = new ArrayList<>(); int tab = GalleryRules.ALL; String album; boolean closed, loaded;
        LinearLayout root; FrameLayout body; TextView count; final TextView[] tabs = new TextView[4];

        Page(Activity a, Dialog dialog, Host host) {
            this.a = a; this.dialog = dialog; this.host = host; frame = new FrameLayout(a);
            GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF3A2F7A, 0xFF241D52, 0xFF120F2A}); frame.setBackground(base);
            root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(10), dp(10), dp(10), 0); frame.addView(root);
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout words = new LinearLayout(a); words.setOrientation(LinearLayout.VERTICAL); words.addView(label(Lang.t("Gallery", "Galerie"), 26, TEXT, true)); count = label("", 13, SECOND, false); words.addView(count);
            top.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView close = chip("✕", v -> dialog.dismiss()); close.setContentDescription(Lang.t("Close", "Schließen")); top.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48))); root.addView(top);
            LinearLayout row = new LinearLayout(a); row.setPadding(0, dp(10), 0, dp(8));
            String[] names = {Lang.t("All", "Alle"), Lang.t("Pictures", "Bilder"), Lang.t("Videos", "Videos"), Lang.t("Albums", "Alben")};
            for (int i = 0; i < 4; i++) { final int index = i; tabs[i] = chip(names[i], v -> { tab = index; album = null; show(); }); tabs[i].setTextSize(14); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1); lp.setMargins(dp(3), 0, dp(3), 0); row.addView(tabs[i], lp); }
            root.addView(row);
            body = new FrameLayout(a); root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        }

        int dp(float n) { return Math.round(n * a.getResources().getDisplayMetrics().density); }
        TextView label(String text, float size, int colour, boolean bold) { TextView t = new TextView(a); t.setText(text); t.setTextSize(size); t.setTextColor(colour); if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t; }
        GradientDrawable glass(float radius) { GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x2BFFFFFF, 0x0FFFFFFF}); d.setCornerRadius(radius); d.setStroke(Math.max(1, dp(1)), 0x2EFFFFFF); return d; }
        void paint(TextView t, boolean chosen) {
            if (chosen) { GradientDrawable on = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFCDBFFF, 0xFF9C85FF}); on.setCornerRadius(dp(24)); t.setBackground(on); t.setTextColor(INK); }
            else { t.setBackground(glass(dp(24))); t.setTextColor(0xFFD9D2FF); }
        }
        TextView chip(String text, View.OnClickListener tap) { TextView t = new GenKey(a); t.setText(text); t.setTextSize(15); t.setTextColor(ACCENT); t.setTypeface(Typeface.DEFAULT_BOLD);      // Update 71: drawn signs instead of emoji
            t.setGravity(Gravity.CENTER); t.setSingleLine(true); t.setMinHeight(dp(44)); t.setPadding(dp(12), 0, dp(12), 0); t.setOnClickListener(tap); paint(t, false); return t; }
        void toast(String text) { try { android.widget.Toast.makeText(a, text, android.widget.Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {} }

        /** Asks for the permission when it is missing, otherwise reads the list. */
        void start() {
            if (closed) return;
            if (!allowed(a)) { explain(); return; }
            body.removeAllViews(); TextView wait = label(Lang.t("Reading your pictures and videos…", "Lese deine Bilder und Videos…"), 15, SECOND, false); wait.setGravity(Gravity.CENTER); body.addView(wait);
            final Context app = a.getApplicationContext();
            pool.execute(() -> { final List<Item> found = read(app); ui.post(() -> { if (closed) return; all.clear(); all.addAll(found); loaded = true; show(); }); });
        }

        void explain() {
            body.removeAllViews(); LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setGravity(Gravity.CENTER); box.setPadding(dp(18), 0, dp(18), 0);
            TextView why = label(Lang.t("To show your pictures and videos, Gen needs Android's permission to read them.\n\nShe only shows them. She does not copy, change, delete or send them.", "Um deine Bilder und Videos zu zeigen, braucht Gen von Android die Erlaubnis, sie zu lesen.\n\nSie zeigt sie nur. Sie kopiert, ändert, löscht und sendet sie nicht."), 15, TEXT, false); why.setGravity(Gravity.CENTER); why.setLineSpacing(0, 1.2f); box.addView(why);
            TextView allow = chip(Lang.t("Allow", "Erlauben"), v -> { try { a.requestPermissions(wanted(), PERMISSION); } catch (RuntimeException e) { toast(Lang.t("Android did not open the question.", "Android hat die Frage nicht geöffnet.")); } });
            GradientDrawable gold = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFE98A, 0xFFF2C230, 0xFFD99A12}); gold.setCornerRadius(dp(28)); allow.setBackground(gold); allow.setTextColor(0xFF3A2800); allow.setMinWidth(dp(180));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(52)); lp.setMargins(0, dp(22), 0, dp(12)); box.addView(allow, lp);
            TextView later = label(Lang.t("If Android no longer asks: phone Settings → Apps → Gen → Permissions → Photos and videos.", "Falls Android nicht mehr fragt: Handy-Einstellungen → Apps → Gen → Berechtigungen → Fotos und Videos."), 12, SECOND, false); later.setGravity(Gravity.CENTER); box.addView(later);
            body.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); count.setText("");
        }

        /** Reads the list of pictures and videos from Android's media index, newest first. Worker thread. */
        static List<Item> read(Context c) {
            List<Item> out = new ArrayList<>();
            for (int pass = 0; pass < 2; pass++) {
                final boolean video = pass == 1; Uri table = video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                String[] cols = video ? new String[]{"_id", "_display_name", "datetaken", "date_added", "bucket_display_name", "_size", "width", "height", "duration"} : new String[]{"_id", "_display_name", "datetaken", "date_added", "bucket_display_name", "_size", "width", "height"};
                try (Cursor k = c.getContentResolver().query(table, cols, null, null, null)) {
                    if (k == null) continue;
                    while (k.moveToNext()) {
                        Item it = new Item(); it.video = video; it.id = k.getLong(0); it.name = k.isNull(1) ? "" : k.getString(1); long taken = k.isNull(2) ? 0 : k.getLong(2); it.date = taken > 0 ? taken : k.getLong(3) * 1000L;
                        it.album = k.isNull(4) ? "" : k.getString(4); it.size = k.getLong(5); it.width = k.getInt(6); it.height = k.getInt(7); if (video) it.duration = k.getLong(8); out.add(it);
                    }
                } catch (RuntimeException e) { DiagLog.add("gallery", "list not read: " + e.getClass().getSimpleName()); }
            }
            java.util.Collections.sort(out, (x, y) -> Long.compare(y.date, x.date)); return out;
        }

        /** Builds what the chosen tab shows. */
        void show() {
            if (closed || !loaded) return;
            for (int i = 0; i < 4; i++) paint(tabs[i], i == tab);
            body.removeAllViews();
            if (tab == GalleryRules.ALBUMS && album == null) { showAlbums(); return; }
            shown = new ArrayList<>(); for (Item it : all) if (GalleryRules.shows(tab, it.video) && (album == null || album.equals(it.album))) shown.add(it);
            int pictures = 0; for (Item it : shown) if (!it.video) pictures++;
            count.setText((album == null ? "" : album + " · ") + pictures + Lang.t(" pictures · ", " Bilder · ") + (shown.size() - pictures) + Lang.t(" videos", " Videos"));
            if (shown.isEmpty()) { TextView none = label(Lang.t("Nothing here yet.", "Hier ist noch nichts."), 15, SECOND, false); none.setGravity(Gravity.CENTER); body.addView(none); return; }
            LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
            if (album != null) { TextView back = chip("← " + Lang.t("Albums", "Alben"), v -> { album = null; show(); }); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)); lp.setMargins(dp(3), 0, 0, dp(8)); box.addView(back, lp); }
            GridView grid = new GridView(a); int cols = GalleryRules.columns(Math.round(a.getResources().getDisplayMetrics().widthPixels / a.getResources().getDisplayMetrics().density));
            grid.setNumColumns(cols); grid.setHorizontalSpacing(dp(3)); grid.setVerticalSpacing(dp(3)); grid.setSelector(new android.graphics.drawable.ColorDrawable(0)); grid.setClipToPadding(false); grid.setPadding(0, 0, 0, dp(16));
            final List<Item> list = shown;
            grid.setAdapter(new BaseAdapter() {
                @Override public int getCount() { return list.size(); }
                @Override public Object getItem(int i) { return list.get(i); }
                @Override public long getItemId(int i) { return list.get(i).id; }
                @Override public View getView(int i, View old, ViewGroup parent) { Cell cell = old instanceof Cell ? (Cell) old : new Cell(Page.this); cell.bind(list.get(i), null); return cell; }
            });
            grid.setOnItemClickListener((parent, view, position, id) -> look(list, position));
            box.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1)); body.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        /** The albums: one tile for each folder, with its newest picture and how many are inside. */
        void showAlbums() {
            final Map<String, List<Item>> groups = new LinkedHashMap<>();
            for (Item it : all) { List<Item> g = groups.get(it.album); if (g == null) { g = new ArrayList<>(); groups.put(it.album, g); } g.add(it); }
            final List<String> names = new ArrayList<>(groups.keySet());
            count.setText(names.size() + Lang.t(" albums · ", " Alben · ") + all.size() + Lang.t(" items", " Einträge"));
            if (names.isEmpty()) { TextView none = label(Lang.t("Nothing here yet.", "Hier ist noch nichts."), 15, SECOND, false); none.setGravity(Gravity.CENTER); body.addView(none); return; }
            GridView grid = new GridView(a); grid.setNumColumns(2); grid.setHorizontalSpacing(dp(8)); grid.setVerticalSpacing(dp(8)); grid.setSelector(new android.graphics.drawable.ColorDrawable(0)); grid.setClipToPadding(false); grid.setPadding(dp(2), 0, dp(2), dp(16));
            grid.setAdapter(new BaseAdapter() {
                @Override public int getCount() { return names.size(); }
                @Override public Object getItem(int i) { return names.get(i); }
                @Override public long getItemId(int i) { return i; }
                @Override public View getView(int i, View old, ViewGroup parent) {
                    Cell cell = old instanceof Cell ? (Cell) old : new Cell(Page.this); List<Item> g = groups.get(names.get(i));
                    cell.bind(g.get(0), (names.get(i).isEmpty() ? Lang.t("Other", "Sonstige") : names.get(i)) + "\n" + g.size()); return cell;
                }
            });
            grid.setOnItemClickListener((parent, view, position, id) -> { album = names.get(position); show(); });
            body.addView(grid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        /** A small picture of an item, from Android's own thumbnails. Worker thread. */
        Bitmap thumb(Item it) {
            try {
                if (Build.VERSION.SDK_INT >= 29) return a.getContentResolver().loadThumbnail(it.uri(), new android.util.Size(320, 320), null);
                return it.video ? MediaStore.Video.Thumbnails.getThumbnail(a.getContentResolver(), it.id, MediaStore.Video.Thumbnails.MINI_KIND, null) : MediaStore.Images.Thumbnails.getThumbnail(a.getContentResolver(), it.id, MediaStore.Images.Thumbnails.MINI_KIND, null);
            } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) { return null; }
        }

        /** The picture in a size that fits the screen, turned upright. Worker thread. */
        Bitmap full(Item it) {
            try {
                if (it.video) return thumb(it);
                int want = Math.max(a.getResources().getDisplayMetrics().widthPixels, a.getResources().getDisplayMetrics().heightPixels);
                if (Build.VERSION.SDK_INT >= 28) return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(a.getContentResolver(), it.uri()), (decoder, info, source) -> {
                    decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE); decoder.setTargetSampleSize(GalleryRules.sample(info.getSize().getWidth(), info.getSize().getHeight(), want)); });
                android.graphics.BitmapFactory.Options size = new android.graphics.BitmapFactory.Options(); size.inJustDecodeBounds = true;
                try (java.io.InputStream in = a.getContentResolver().openInputStream(it.uri())) { android.graphics.BitmapFactory.decodeStream(in, null, size); }
                android.graphics.BitmapFactory.Options read = new android.graphics.BitmapFactory.Options(); read.inSampleSize = GalleryRules.sample(size.outWidth, size.outHeight, want); Bitmap src;
                try (java.io.InputStream in = a.getContentResolver().openInputStream(it.uri())) { src = android.graphics.BitmapFactory.decodeStream(in, null, read); }
                int turn = 0; try (java.io.InputStream in = a.getContentResolver().openInputStream(it.uri())) { int o = new android.media.ExifInterface(in).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1); turn = o == 6 ? 90 : o == 3 ? 180 : o == 8 ? 270 : 0; } catch (java.io.IOException | RuntimeException ignored) {}
                if (src != null && turn != 0) { Matrix m = new Matrix(); m.postRotate(turn); src = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true); }
                return src;
            } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) { DiagLog.add("gallery", "picture not read: " + e.getClass().getSimpleName()); return null; }
        }

        /** One item at a time: swipe to the next, pinch or double tap to zoom, and share, details or a question to Gen. */
        void look(final List<Item> list, int position) {
            if (closed || list.isEmpty()) return;
            final Dialog one = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); final int[] at = {GalleryRules.step(position, 0, list.size())}; final java.util.concurrent.atomic.AtomicInteger token = new java.util.concurrent.atomic.AtomicInteger();
            final FrameLayout box = new FrameLayout(a); box.setBackgroundColor(0xFF000000); final ZoomView view = new ZoomView(this); box.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            final LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(dp(8), dp(8), dp(8), dp(8)); top.setBackgroundColor(0x99000000);
            TextView back = chip("←", v -> one.dismiss()); back.setContentDescription(Lang.t("Back", "Zurück")); top.addView(back, new LinearLayout.LayoutParams(dp(48), dp(44)));
            final TextView title = label("", 14, TEXT, false); title.setPadding(dp(10), 0, dp(6), 0); title.setMaxLines(2); title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            box.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
            final LinearLayout bottom = new LinearLayout(a); bottom.setGravity(Gravity.CENTER); bottom.setPadding(dp(6), dp(8), dp(6), dp(8)); bottom.setBackgroundColor(0x99000000);
            final TextView share = chip("📤 " + Lang.t("Share", "Teilen"), null), details = chip("ℹ️ " + Lang.t("Details", "Details"), null), ask = chip("👁 " + Lang.t("Ask Gen", "Gen fragen"), null);
            for (TextView t : new TextView[]{share, details, ask}) { t.setTextSize(14); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1); lp.setMargins(dp(3), 0, dp(3), 0); bottom.addView(t, lp); }
            box.addView(bottom, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
            final java.text.DateFormat day = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT);
            final Runnable load = () -> {
                final Item it = list.get(at[0]); final int mine = token.incrementAndGet();
                title.setText((at[0] + 1) + " / " + list.size() + " · " + it.name + "\n" + day.format(new java.util.Date(it.date)));
                ask.setVisibility(it.video ? View.GONE : View.VISIBLE); view.set(thumbs.get(key(it)), it.video);      // the small picture at once, the sharp one when it is read
                pool.execute(() -> { if (token.get() != mine) return; final Bitmap big = full(it); ui.post(() -> { if (!closed && token.get() == mine && big != null) view.set(big, it.video); }); });      // pictures that were swiped past are not read at all
            };
            view.onLeft = () -> { if (at[0] < list.size() - 1) { at[0]++; load.run(); } }; view.onRight = () -> { if (at[0] > 0) { at[0]--; load.run(); } };
            view.onTap = () -> {
                Item it = list.get(at[0]);
                if (it.video) { try { Viewer.play(a, host.viewer(), it.uri(), "video", it.name, null); } catch (RuntimeException e) { toast(Lang.t("This video could not be opened.", "Dieses Video ließ sich nicht öffnen.")); } }
                else { boolean hide = top.getVisibility() == View.VISIBLE; top.setVisibility(hide ? View.INVISIBLE : View.VISIBLE); bottom.setVisibility(hide ? View.INVISIBLE : View.VISIBLE); }
            };
            share.setOnClickListener(v -> { Item it = list.get(at[0]); try { Intent send = new Intent(Intent.ACTION_SEND).setType(it.video ? "video/*" : "image/*").putExtra(Intent.EXTRA_STREAM, it.uri()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION); a.startActivity(Intent.createChooser(send, Lang.t("Share", "Teilen"))); } catch (RuntimeException e) { toast(Lang.t("Sharing is not available.", "Teilen ist nicht verfügbar.")); } });
            details.setOnClickListener(v -> { Item it = list.get(at[0]);
                String text = Lang.t("Name: ", "Name: ") + it.name + "\n" + Lang.t("Date: ", "Datum: ") + day.format(new java.util.Date(it.date)) + "\n" + Lang.t("Album: ", "Album: ") + (it.album.isEmpty() ? "–" : it.album) + "\n" + Lang.t("Size: ", "Größe: ") + GalleryRules.size(it.size)
                    + (it.width > 0 && it.height > 0 ? "\n" + Lang.t("Resolution: ", "Auflösung: ") + it.width + " × " + it.height : "") + (it.video ? "\n" + Lang.t("Length: ", "Länge: ") + ViewerRules.clock((int) Math.min(Integer.MAX_VALUE, it.duration)) : "");
                DialogStyle.builder(a).setTitle(it.video ? Lang.t("Video", "Video") : Lang.t("Picture", "Bild")).setMessage(text).setPositiveButton(Lang.t("Close", "Schließen"), null).show(); });
            ask.setOnClickListener(v -> { Item it = list.get(at[0]); one.dismiss(); dialog.dismiss(); host.ask(it.uri()); });
            one.setContentView(box);
            box.setOnApplyWindowInsetsListener((v, in) -> { int t, b; if (Build.VERSION.SDK_INT >= 30) { android.graphics.Insets bars = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout()); t = bars.top; b = bars.bottom; } else { t = in.getSystemWindowInsetTop(); b = in.getSystemWindowInsetBottom(); } v.setPadding(0, t, 0, b); return in; });
            Window w = one.getWindow(); if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF000000)); }
            Viewer.immerse(w); Viewer.track(one, true); one.setOnDismissListener(d -> { token.incrementAndGet(); Viewer.track(one, false); });
            Origin.page(one); one.show(); load.run();
        }

        static String key(Item it) { return (it.video ? "v" : "p") + it.id; }
    }

    /** One square in the grid: the small picture, the length of a video, or the name of an album. */
    private static final class Cell extends FrameLayout {
        final Page p; final ImageView picture; final TextView badge; volatile String showing = "";      // read by the threads too: a picture nobody waits for is not read
        Cell(Page p) {
            super(p.a); this.p = p; picture = new ImageView(p.a); picture.setScaleType(ImageView.ScaleType.CENTER_CROP); picture.setBackgroundColor(0x33000000);
            addView(picture, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            badge = p.label("", 12, 0xFFFFFFFF, true); badge.setPadding(p.dp(6), p.dp(2), p.dp(6), p.dp(2)); GradientDrawable dark = new GradientDrawable(); dark.setColor(0xB3000000); dark.setCornerRadius(p.dp(8)); badge.setBackground(dark);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START); lp.setMargins(p.dp(4), 0, p.dp(4), p.dp(4)); addView(badge, lp);
            setClipToOutline(true); GradientDrawable round = new GradientDrawable(); round.setColor(0x22000000); round.setCornerRadius(p.dp(6)); setBackground(round);
        }
        @Override protected void onMeasure(int w, int h) { super.onMeasure(w, w); }      // always a square
        void bind(final Item it, String words) {
            final String key = Page.key(it); final boolean same = key.equals(showing); showing = key;
            if (words != null) { badge.setText(words); badge.setVisibility(VISIBLE); } else if (it.video) { badge.setText("▶ " + ViewerRules.clock((int) Math.min(Integer.MAX_VALUE, it.duration))); badge.setVisibility(VISIBLE); } else badge.setVisibility(GONE);
            if (same || p.closed) return;      // the picture is here already or on its way
            final Bitmap have = p.thumbs.get(key); picture.setImageBitmap(have); if (have != null) return;
            p.small.ask(p.body.getDrawingTime(), () -> key.equals(showing), () -> { final Bitmap b = p.thumb(it); p.ui.post(() -> { if (p.closed || b == null) return; p.thumbs.put(key, b); if (key.equals(showing)) picture.setImageBitmap(b); }); });
        }
    }

    /** One picture that is zoomed with two fingers or a double tap, moved with one finger, and swiped to the next one when it is not zoomed. */
    private static final class ZoomView extends View {
        final Page p; final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); final Matrix at = new Matrix();
        Bitmap pic; boolean video; float zoom = 1f, x, y; Runnable onLeft, onRight, onTap; final android.view.ScaleGestureDetector pinch; final android.view.GestureDetector moves;
        ZoomView(Page p) {
            super(p.a); this.p = p;
            pinch = new android.view.ScaleGestureDetector(p.a, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(android.view.ScaleGestureDetector d) { if (video) return true; zoom = Math.max(1f, Math.min(6f, zoom * d.getScaleFactor())); hold(); invalidate(); return true; }
            });
            moves = new android.view.GestureDetector(p.a, new android.view.GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onSingleTapConfirmed(MotionEvent e) { if (onTap != null) onTap.run(); return true; }
                @Override public boolean onDoubleTap(MotionEvent e) { if (video) return false; zoom = zoom > 1.01f ? 1f : 2.5f; x = y = 0; hold(); invalidate(); return true; }
                @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) { if (zoom <= 1.01f) return false; x -= dx; y -= dy; hold(); invalidate(); return true; }
                @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) {
                    if (zoom > 1.01f || Math.abs(vx) < Math.abs(vy) * 1.5f || Math.abs(vx) < 900) return false;
                    if (vx < 0) { if (onLeft != null) onLeft.run(); } else if (onRight != null) onRight.run(); return true;
                }
            });
        }
        void set(Bitmap b, boolean isVideo) { pic = b; video = isVideo; zoom = 1f; x = y = 0; invalidate(); }
        float fit() { return pic == null ? 1f : Math.min(getWidth() / (float) pic.getWidth(), getHeight() / (float) pic.getHeight()); }
        void hold() { if (pic == null) return; float k = fit() * zoom; x = GalleryRules.hold(x, pic.getWidth() * k, getWidth()); y = GalleryRules.hold(y, pic.getHeight() * k, getHeight()); }
        @Override public boolean onTouchEvent(MotionEvent e) { pinch.onTouchEvent(e); if (!pinch.isInProgress()) moves.onTouchEvent(e); return true; }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (pic != null) { float k = fit() * zoom; at.reset(); at.postScale(k, k); at.postTranslate((w - pic.getWidth() * k) / 2 + x, (h - pic.getHeight() * k) / 2 + y); c.drawBitmap(pic, at, paint); }
            if (video) {      // a round play button in the middle
                float r = Math.min(w, h) * 0.11f; paint.setStyle(Paint.Style.FILL); paint.setColor(0xB3000000); c.drawCircle(w / 2, h / 2, r, paint); paint.setColor(0xFFFFFFFF);
                android.graphics.Path tri = new android.graphics.Path(); tri.moveTo(w / 2 - r * 0.32f, h / 2 - r * 0.48f); tri.lineTo(w / 2 + r * 0.5f, h / 2); tri.lineTo(w / 2 - r * 0.32f, h / 2 + r * 0.48f); tri.close(); c.drawPath(tri, paint);
            }
        }
    }
}
