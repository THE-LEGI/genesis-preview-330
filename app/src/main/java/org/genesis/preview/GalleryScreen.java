package org.genesis.preview;

import android.app.Activity;
import android.app.Dialog;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * Update 67: a gallery inside Gen. It shows the pictures and videos that are on the phone, newest first, as a grid, by album, and one at a time.
 * She only reads them to show them and sends nothing anywhere. Android asks the owner for the permission first.
 * Update 78: holding a picture starts choosing several, to share or to delete them. Deleting goes only through Android's own window, which asks the owner; she has no other way.
 */
final class GalleryScreen {
    private GalleryScreen() {}
    static final int PERMISSION = 3701;
    /** Android's own question before something is deleted. Its answer needs no handling: the list follows what is really on the phone. */
    private static final int DELETE = 3703;
    interface Host { Viewer.Host viewer(); void ask(Uri picture); }

    static final class Item {
        long id, date, duration, size; int width, height; boolean video; String name = "", album = "", words = "";
        Uri uri() { return ContentUris.withAppendedId(video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id); }
    }

    private static final int TEXT = 0xFFEDEAF7, SECOND = 0xFFB9B0EE, ACCENT = 0xFFB39DFF, INK = 0xFF1D1546;
    /** Update 78: the violet of this page for the moving controls, and a darker one for the places that wait for their picture. */
    private static final Motion.Look LOOK = new Motion.Look(false, 0xFF453B80, 0xFF574C98, 0xFF6358A4, TEXT, 0xFFD9D2FF, ACCENT, INK, 0xFF4A4272), WAIT = new Motion.Look(false, 0xFF2C2560, 0xFF3D3384, 0xFF51479C, TEXT, SECOND, ACCENT, INK, 0xFF4A4272);
    private static Page live;
    /** Dates and numbers in the language of the page, also when the phone itself speaks another one. */
    private static java.util.Locale tongue() { java.util.Locale phone = java.util.Locale.getDefault(); return phone.getLanguage().equals(Lang.code()) ? phone : Lang.german() ? java.util.Locale.GERMANY : java.util.Locale.UK; }
    private static String size(long bytes) { String s = GalleryRules.size(bytes); return Lang.german() ? s.replace('.', ',') : s; }

    /** The permissions Android wants for reading pictures and videos on this version. */
    static String[] wanted() {
        if (Build.VERSION.SDK_INT >= 34) return new String[]{"android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO", "android.permission.READ_MEDIA_VISUAL_USER_SELECTED"};
        if (Build.VERSION.SDK_INT >= 33) return new String[]{"android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO"};
        return new String[]{"android.permission.READ_EXTERNAL_STORAGE"};
    }
    /** True when the owner allowed at least a part (on newer phones the owner may allow only chosen pictures). */
    static boolean allowed(Context c) { for (String p : wanted()) if (c.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED) return true; return false; }
    /** Newer phones have a third answer: only chosen pictures. */
    static boolean part(Context c) { return Build.VERSION.SDK_INT >= 34 && allowed(c) && c.checkSelfPermission("android.permission.READ_MEDIA_IMAGES") != PackageManager.PERMISSION_GRANTED && c.checkSelfPermission("android.permission.READ_MEDIA_VIDEO") != PackageManager.PERMISSION_GRANTED; }
    /** Android answered the permission question. */
    static void answered() { Page p = live; if (p != null && !p.closed) p.start(); }

    static void open(final Activity a, final Host host) {
        if (a == null || a.isFinishing()) return;
        final Dialog dialog = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        final Page p = new Page(a, dialog, host); live = p;
        dialog.setContentView(p.frame); MusicScreen.insets(p.frame);
        Window w = dialog.getWindow();
        if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new ColorDrawable(0xFF120F2A)); w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); }
        Viewer.immerse(w); Viewer.track(dialog, true);
        dialog.setOnDismissListener(d -> { if (live == p) live = null; p.end(); Viewer.track(dialog, false); });
        // The back key ends choosing first, then the search, then leads from an album to the albums, and only from there out.
        dialog.setOnKeyListener((d, code, e) -> {
            if (code != KeyEvent.KEYCODE_BACK || !p.inside()) return false;
            if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) p.back();
            return true;
        });
        Origin.page(dialog); dialog.show(); p.start();
    }

    /**
     * Update 78: puts new content into a page (music uses this too). The old one leaves quickly, and only then the new one shows, so two lists never lie on top of each other.
     * @param way -1 or 1: it comes from the side the pill has moved to; 2: it grows out of the tapped place (x, y); -2: the page before settles back behind that place; 0: at once
     */
    static void swap(final FrameLayout room, final View old, final View fresh, int way, float x, float y) {
        room.addView(fresh, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); final boolean was = old != null && old.getParent() == room;
        if (way == 0 || Motion.off(room.getContext()) || !room.isShown()) { if (was) room.removeView(old); return; }
        final boolean side = Math.abs(way) == 1; final float far = 30 * room.getResources().getDisplayMetrics().density;
        if (was) {
            old.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS); old.animate().cancel(); android.view.ViewPropertyAnimator go = old.animate().alpha(0f).setStartDelay(0).setDuration(60).setInterpolator(new android.view.animation.AccelerateInterpolator()).withEndAction(() -> room.removeView(old));
            if (side) go.translationX(-way * far * 0.5f); else { old.setPivotX(x); old.setPivotY(y); go.scaleX(way > 0 ? 1.06f : 0.92f).scaleY(way > 0 ? 1.06f : 0.92f); } go.start();
        }
        fresh.setAlpha(0f); if (side) fresh.setTranslationX(way * far); else { fresh.setPivotX(x); fresh.setPivotY(y); fresh.setScaleX(way > 0 ? 0.82f : 1.06f); fresh.setScaleY(way > 0 ? 0.82f : 1.06f); }
        fresh.animate().alpha(1f).translationX(0f).scaleX(1f).scaleY(1f).setStartDelay(was ? 60 : 0).setDuration(230).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).start();
    }

    /** Update 78: whoever scrolls or opens something has finished typing: the keyboard makes room, the words stay (music uses this too). */
    static void typed(android.widget.AbsListView list, final SearchExpand find) {
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView v, int state) { if (state == SCROLL_STATE_TOUCH_SCROLL) away(find); }
            @Override public void onScroll(android.widget.AbsListView v, int first, int visible, int total) {}
        });
    }
    static void away(SearchExpand find) { android.view.inputmethod.InputMethodManager m = (android.view.inputmethod.InputMethodManager) find.getContext().getSystemService(Context.INPUT_METHOD_SERVICE); if (find.isOpen() && m != null) m.hideSoftInputFromWindow(find.getWindowToken(), 0); }

    private static final class Page {
        final Activity a; final Dialog dialog; final Host host; final FrameLayout frame, body; final Handler ui = new Handler(Looper.getMainLooper());
        final ExecutorService pool = Executors.newFixedThreadPool(2); final LruCache<String, Bitmap> thumbs = new LruCache<>(240); final Set<String> bare = java.util.concurrent.ConcurrentHashMap.newKeySet();      // bare: Android has no small picture for these
        /** Update 78: the small pictures have their own threads, so the list and the large picture never wait behind them. */
        final GalleryRules.Reader small = new GalleryRules.Reader(3);
        /** Everything on the phone, what stands in the grid right now, and what the owner has chosen. */
        final List<Item> all = new ArrayList<>(); Tiles now; final Map<String, Item> chosen = new LinkedHashMap<>();
        int tab = GalleryRules.ALL, pictures; String album, query = "", flying = ""; volatile boolean closed; boolean ready, loaded, choosing, asking; Parcelable albumsAt; Big big; float fromX, fromY;
        final TextView title, count, close; final LinearLayout some; final SearchExpand find; final PillTabs tabs; View content; Grid grid; TextView none, every; View askKey; LinearLayout bar;
        /** How far the marks for choosing are visible; one movement for all squares. */
        final MotionMath.Spring ring = new MotionMath.Spring(0f, 26f, 1f, 0.004f); final Motion.Loop rings; final Paint fill = Motion.paint(), line; final Path path = new Path();
        final Runnable again = this::read; final ContentObserver eye = new ContentObserver(ui) { @Override public void onChange(boolean self) { ui.removeCallbacks(again); ui.postDelayed(again, 600); } };

        Page(Activity a, Dialog dialog, Host host) {
            this.a = a; this.dialog = dialog; this.host = host; frame = new FrameLayout(a); line = Motion.stroke(dp(2));
            GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF3A2F7A, 0xFF241D52, 0xFF120F2A}); frame.setBackground(base);
            LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(10), dp(8), dp(10), 0); frame.addView(root);
            FrameLayout top = new FrameLayout(a); title = label("", 26, TEXT, true); title.setSingleLine(true); title.setPadding(dp(4), 0, 0, 0); if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
            top.addView(title, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL));
            find = new SearchExpand(a, LOOK, Lang.t("Name, album or month", "Name, Album oder Monat"), Gravity.END, q -> { query = q; fill(); }).over(title);      // open, it lies over the title; the line below keeps counting
            FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46), Gravity.CENTER_VERTICAL); fl.setMargins(0, 0, dp(54), 0); top.addView(find, fl);
            close = chip("✕", v -> { if (choosing) unchoose(); else dialog.dismiss(); }); top.addView(close, new FrameLayout.LayoutParams(dp(46), dp(46), Gravity.END | Gravity.CENTER_VERTICAL)); root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
            count = label("", 13, SECOND, false); count.setPadding(dp(4), 0, 0, 0); count.setSingleLine(true); count.setEllipsize(android.text.TextUtils.TruncateAt.END); count.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); root.addView(count);      // TalkBack says how many are found or chosen
            tabs = new PillTabs(a, LOOK, new String[]{Lang.t("All", "Alle"), Lang.t("Pictures", "Bilder"), Lang.t("Videos", "Videos"), Lang.t("Albums", "Alben")}, tab, this::pick).repeat(true);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); tl.setMargins(0, dp(9), 0, dp(9)); root.addView(tabs, tl);
            // Update 78: who allowed only chosen pictures sees why the others are missing, and can choose more.
            some = new LinearLayout(a); some.setGravity(Gravity.CENTER_VERTICAL); some.setPadding(dp(4), 0, 0, dp(9)); some.addView(label(Lang.t("You see only what you chose.", "Du siehst nur deine Auswahl."), 13, SECOND, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView choose = chip(Lang.t("Choose more", "Mehr auswählen"), v -> permit()); choose.setPadding(dp(16), 0, dp(16), 0); some.addView(choose, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44))); some.setVisibility(View.GONE); root.addView(some, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            body = new FrameLayout(a); root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            body.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol) ui.post(this::columns); });      // the phone was turned
            frame.getViewTreeObserver().addOnWindowFocusChangeListener(has -> { if (has) returned(); });
            rings = new Motion.Loop(frame, s -> { boolean more = ring.step(s); if (grid != null) for (int i = 0; i < grid.getChildCount(); i++) grid.getChildAt(i).invalidate(); return more; }, false); header();
        }
        /** The window is gone: nothing goes on in the background. */
        void end() { closed = true; try { a.getContentResolver().unregisterContentObserver(eye); } catch (RuntimeException ignored) {} ui.removeCallbacksAndMessages(null); pool.shutdownNow(); small.close(); thumbs.evictAll(); }

        int dp(float n) { return Math.round(n * a.getResources().getDisplayMetrics().density); }
        TextView label(String text, float size, int colour, boolean bold) { TextView t = new Icons.Label(a); t.setText(text); t.setTextSize(size); t.setTextColor(colour); if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t; }
        GradientDrawable glass(float radius) { GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x2BFFFFFF, 0x0FFFFFFF}); d.setCornerRadius(radius); d.setStroke(Math.max(1, dp(1)), 0x2EFFFFFF); return d; }
        TextView chip(String text, View.OnClickListener tap) { TextView t = new GenKey(a); t.setText(text); t.setTextSize(15); t.setTypeface(Typeface.DEFAULT_BOLD);      // Update 71: drawn signs instead of emoji
            t.setGravity(Gravity.CENTER); t.setSingleLine(true); t.setMinHeight(dp(44)); t.setPadding(dp(8), 0, dp(8), 0); t.setOnClickListener(tap); t.setBackground(glass(dp(24))); t.setTextColor(0xFFD9D2FF); return t; }
        void toast(String text) { try { android.widget.Toast.makeText(a, text, android.widget.Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {} }

        /** Asks for the permission when it is missing, otherwise reads the list. The places of the pictures are there at once. */
        void start() {
            if (closed) return; some.setVisibility(part(a) ? View.VISIBLE : View.GONE);
            if (!allowed(a)) { explain(); return; }
            if (!ready) {
                ready = true; show(0, null);
                try { a.getContentResolver().registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, eye); a.getContentResolver().registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, eye); } catch (RuntimeException ignored) {}
            }
            read();
        }
        void read() { final Context app = a.getApplicationContext(); try { pool.execute(() -> { final List<Item> found = read(app); ui.post(() -> { if (!closed) take(found); }); }); } catch (RejectedExecutionException ignored) {} }
        /** The list from the phone: the first one, or a new one because something was taken, received or deleted. */
        void take(List<Item> found) {
            boolean same = loaded && found.size() == all.size(); for (int i = 0; same && i < found.size(); i++) same = key(found.get(i)).equals(key(all.get(i))) && found.get(i).size == all.get(i).size; if (same) return;
            loaded = true; all.clear(); all.addAll(found); Set<String> there = new HashSet<>(); boolean inside = false; for (Item it : all) { there.add(key(it)); inside |= it.album.equals(album); }
            chosen.keySet().retainAll(there); if (album != null && !inside) { album = null; show(0, null); } else fill();
            mode(); if (big != null) big.refresh(there);
        }

        void permit() { try { a.requestPermissions(wanted(), PERMISSION); } catch (RuntimeException e) { toast(Lang.t("Android did not open the question.", "Android hat die Frage nicht geöffnet.")); } }
        void explain() {
            ready = false; grid = null; body.removeAllViews(); LinearLayout box = new LinearLayout(a); content = box; box.setOrientation(LinearLayout.VERTICAL); box.setGravity(Gravity.CENTER); box.setPadding(dp(18), 0, dp(18), 0);
            TextView why = label(Lang.t("To show your pictures and videos, Gen needs Android's permission to read them.\n\nShe only shows them. Sharing and deleting happen only when you choose it, and Android asks you again before anything is deleted.", "Um deine Bilder und Videos zu zeigen, braucht Gen von Android die Erlaubnis, sie zu lesen.\n\nSie zeigt sie nur. Geteilt oder gelöscht wird nur, was du selbst auswählst, und vor dem Löschen fragt Android dich noch einmal."), 15, TEXT, false); why.setGravity(Gravity.CENTER); why.setLineSpacing(0, 1.2f); box.addView(why);
            TextView allow = chip(Lang.t("Allow", "Erlauben"), v -> permit());
            GradientDrawable gold = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFE98A, 0xFFF2C230, 0xFFD99A12}); gold.setCornerRadius(dp(28)); allow.setBackground(gold); allow.setTextColor(0xFF3A2800); allow.setMinWidth(dp(180));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(52)); lp.setMargins(0, dp(22), 0, dp(12)); box.addView(allow, lp);
            TextView later = label(Lang.t("If Android no longer asks: phone Settings → Apps → Gen → Permissions → Photos and videos.", "Falls Android nicht mehr fragt: Handy-Einstellungen → Apps → Gen → Berechtigungen → Fotos und Videos."), 12, SECOND, false); later.setGravity(Gravity.CENTER); box.addView(later);
            body.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); count.setText("");
        }

        /** Reads the list of pictures and videos from Android's media index, newest first. Worker thread. */
        static List<Item> read(Context c) {
            List<Item> out = new ArrayList<>(); java.util.Calendar day = java.util.Calendar.getInstance();
            for (int pass = 0; pass < 2; pass++) {
                final boolean video = pass == 1; Uri table = video ? MediaStore.Video.Media.EXTERNAL_CONTENT_URI : MediaStore.Images.Media.EXTERNAL_CONTENT_URI;
                String[] cols = {"_id", "_display_name", "datetaken", "date_added", "bucket_display_name", "_size", "width", "height", video ? "duration" : "orientation"};
                try (Cursor k = c.getContentResolver().query(table, cols, null, null, null)) {
                    if (k == null) continue;
                    while (k.moveToNext()) {
                        Item it = new Item(); it.video = video; it.id = k.getLong(0); it.name = k.isNull(1) ? "" : k.getString(1); long taken = k.isNull(2) ? 0 : k.getLong(2); it.date = taken > 0 ? taken : k.getLong(3) * 1000L;
                        it.album = k.isNull(4) ? "" : k.getString(4); it.size = k.getLong(5); it.width = k.getInt(6); it.height = k.getInt(7); if (video) it.duration = k.getLong(8); else if (k.getInt(8) % 180 != 0) { int w = it.width; it.width = it.height; it.height = w; }      // phones store upright photos lying down plus a turn
                        day.setTimeInMillis(it.date); it.words = GalleryRules.words(it.name, it.album, video, day.get(java.util.Calendar.YEAR), day.get(java.util.Calendar.MONTH) + 1, day.get(java.util.Calendar.DAY_OF_MONTH)); out.add(it);
                    }
                } catch (RuntimeException e) { DiagLog.add("gallery", "list not read: " + e.getClass().getSimpleName()); }
            }
            Collections.sort(out, (x, y) -> Long.compare(y.date, x.date)); return out;
        }

        boolean albums() { return tab == GalleryRules.ALBUMS && album == null; }
        static String key(Item it) { return (it.video ? "v" : "p") + it.id; }
        boolean inside() { return choosing || find.isOpen() || album != null; }
        void back() { if (choosing) unchoose(); else if (find.isOpen()) find.open(false); else leave(); }
        /** Out of an album: the albums are where they were, and the page goes back behind the tile it came from. */
        void leave() { album = null; show(-2, null); if (albumsAt != null && grid != null) grid.onRestoreInstanceState(albumsAt); albumsAt = null; }
        /** A tab was tapped. The chosen one again: out of the album, or back to the top. */
        void pick(int index) {
            if (index == tab && album == null) { if (grid != null) grid.smoothScrollToPosition(0); return; }
            if (index == tab) { leave(); return; }
            int way = Integer.signum(index - tab); tab = index; album = null; albumsAt = null; show(way, null);
        }

        /** Builds the page of the chosen tab: pictures side by side, or the albums in two wide columns. What stands in it comes from fill(). @param way -1 or 1 from the side, 2 into the tapped album, -2 out of it, 0 at once */
        void show(int way, View tapped) {
            if (closed || !ready) return; final boolean albums = albums();
            LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
            if (album != null) { TextView back = chip("← " + Lang.t("Albums", "Alben"), v -> leave()); back.setPadding(dp(10), 0, dp(16), 0); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)); lp.setMargins(0, 0, 0, dp(8)); box.addView(back, lp); }
            FrameLayout room = new FrameLayout(a); none = label("", 15, SECOND, false); none.setGravity(Gravity.CENTER); none.setLineSpacing(0, 1.2f); room.addView(none, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            grid = new Grid(a); columns(); grid.setHorizontalSpacing(dp(albums ? 8 : 3)); grid.setVerticalSpacing(dp(albums ? 8 : 3)); grid.setSelector(new ColorDrawable(0)); grid.setClipToPadding(false); room(); room.addView(grid, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            box.addView(room, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1)); final Tiles tiles = now = new Tiles(this, albums); fill(); grid.setAdapter(tiles); grid.setEmptyView(none);
            typed(grid, find); grid.setOnItemClickListener((parent, view, position, id) -> {
                if (tiles != now || tiles.waits || position >= tiles.items.size()) return; away(find); Item it = tiles.items.get(position);
                if (albums) { albumsAt = grid.onSaveInstanceState(); album = it.album; show(2, view); }
                else if (choosing) { choose(it); Motion.toggleTick(view, chosen.containsKey(key(it))); }
                else new Big(this, position);
            });
            // Update 78: holding a picture starts choosing. An album is only opened, so nobody gathers hundreds of pictures by accident.
            grid.setOnItemLongClickListener((parent, view, position, id) -> { if (tiles != now || tiles.waits || albums || position >= tiles.items.size()) return false; choose(tiles.items.get(position)); return true; });
            if (tapped != null) { int[] at = new int[2], here = new int[2]; tapped.getLocationInWindow(at); body.getLocationInWindow(here); fromX = at[0] - here[0] + tapped.getWidth() / 2f; fromY = at[1] - here[1] + tapped.getHeight() / 2f; }
            final View old = content; content = box; swap(body, old, box, way, fromX, fromY);
        }
        void columns() { if (grid == null) return; android.util.DisplayMetrics m = a.getResources().getDisplayMetrics(); int wide = Math.round(m.widthPixels / m.density); grid.setNumColumns(albums() ? Math.max(2, wide / 210) : GalleryRules.columns(wide)); }
        /** Room below the last row, so it can be pushed above the keys for the chosen ones. */
        void room() { if (grid != null) grid.setPadding(0, 0, 0, dp(choosing ? 104 : 16)); }

        /** What stands in the grid. It follows the tab, the album, the search and what changes on the phone; the grid itself stays, so nothing jumps. */
        void fill() {
            if (closed || grid == null) return; final List<Item> tiles = now.items; tiles.clear(); now.captions.clear(); pictures = 0; now.waits = !loaded; final String[] asked = GalleryRules.asked(query);
            if (now.albums) {
                Map<String, Integer> many = new LinkedHashMap<>();      // the list is newest first, so each album shows its newest picture
                for (Item it : all) if (GalleryRules.finds(asked, it.words)) { Integer n = many.get(it.album); if (n == null) tiles.add(it); many.put(it.album, n == null ? 1 : n + 1); pictures++; }
                for (Item it : tiles) now.captions.add((it.album.isEmpty() ? Lang.t("Other", "Sonstige") : it.album) + "\n" + many.get(it.album));
            } else for (Item it : all) if (GalleryRules.shows(tab, it.video) && (album == null || album.equals(it.album)) && GalleryRules.finds(asked, it.words)) { tiles.add(it); if (!it.video) pictures++; }
            none.setText(query.trim().isEmpty() ? Lang.t("Nothing here yet.", "Hier ist noch nichts.") : Lang.t("Nothing found.\nTry a name, an album or a month.", "Nichts gefunden.\nVersuche einen Namen, ein Album oder einen Monat.")); header(); keys();
            now.notifyDataSetChanged();
        }
        void header() {
            title.setText(choosing ? Lang.t("Choose", "Auswählen") : Lang.t("Gallery", "Galerie")); close.setContentDescription(choosing ? Lang.t("Stop choosing", "Auswahl beenden") : Lang.t("Close", "Schließen"));
            if (choosing) { long sum = 0; for (Item it : chosen.values()) sum += it.size; count.setText(chosen.size() + Lang.t(" chosen · ", " gewählt · ") + size(sum)); }
            else if (!loaded) count.setText(Lang.t("Reading your pictures and videos…", "Lese deine Bilder und Videos…"));
            else if (albums()) { int n = now.items.size(); count.setText(n + Lang.t(n == 1 ? " album · " : " albums · ", n == 1 ? " Album · " : " Alben · ") + pictures + Lang.t(pictures == 1 ? " item" : " items", pictures == 1 ? " Eintrag" : " Einträge")); }
            else {
                int videos = now.items.size() - pictures; String p = pictures + Lang.t(pictures == 1 ? " picture" : " pictures", pictures == 1 ? " Bild" : " Bilder"), v = videos + Lang.t(videos == 1 ? " video" : " videos", videos == 1 ? " Video" : " Videos");
                count.setText((album == null ? "" : (album.isEmpty() ? Lang.t("Other", "Sonstige") : album) + " · ") + (tab == GalleryRules.PICTURES ? p : tab == GalleryRules.VIDEOS ? v : p + " · " + v));
            }
        }

        /** Chooses an item, or takes it back out. The choice stays while the owner changes the tab, the album or the search. */
        void choose(Item it) { String k = key(it); if (chosen.remove(k) == null) chosen.put(k, it); mode(); }
        void unchoose() { chosen.clear(); mode(); }
        /** Everything that is shown now; again: none of it. */
        void chooseAll() { List<Item> now = shown(); if (allChosen(now)) for (Item it : now) chosen.remove(key(it)); else for (Item it : now) chosen.put(key(it), it); mode(); }
        List<Item> shown() { if (!albums()) return now == null ? new ArrayList<>() : now.items; List<Item> out = new ArrayList<>(); String[] asked = GalleryRules.asked(query); for (Item it : all) if (GalleryRules.finds(asked, it.words)) out.add(it); return out; }
        boolean allChosen(List<Item> now) { if (chosen.size() < now.size()) return false; for (Item it : now) if (!chosen.containsKey(key(it))) return false; return true; }
        /** Follows what is chosen: the marks on the pictures, the words at the top and the keys at the bottom. */
        void mode() {
            boolean on = !chosen.isEmpty(), calm = Motion.off(a);
            if (on != choosing) { choosing = on; if (calm) ring.jump(on ? 1f : 0f); else ring.go(on ? 1f : 0f); rings.start(); bar(on, calm); room(); }
            header(); keys(); if (grid != null) for (int i = 0; i < grid.getChildCount(); i++) { Cell c = (Cell) grid.getChildAt(i); c.mark(chosen.containsKey(c.showing), !calm); c.invalidate(); }
        }
        /** The keys for the chosen ones rise from below and leave the same way. */
        void bar(boolean on, boolean calm) {
            if (bar == null) {
                if (!on) return; bar = new LinearLayout(a); GradientDrawable card = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF4A3F88, 0xFF372E6C}); card.setCornerRadius(dp(24)); card.setStroke(Math.max(1, dp(1)), 0x40FFFFFF); bar.setBackground(card); bar.setElevation(dp(12)); bar.setPadding(dp(6), 0, dp(6), 0); bar.setClickable(true);
                every = act(Sign.TICK, Lang.t("All", "Alle"), v -> chooseAll()); act(GenIcon.SHARE, Lang.t("Share", "Teilen"), v -> share(new ArrayList<>(chosen.values()))); askKey = (View) act(GenIcon.EYE, Lang.t("Ask Gen", "Gen fragen"), v -> askGen()).getParent();
                if (Build.VERSION.SDK_INT >= 30) act(Sign.BIN, Lang.t("Delete", "Löschen"), v -> remove(new ArrayList<>(chosen.values())));      // only where Android itself asks the owner
                FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(66), Gravity.BOTTOM); lp.setMargins(dp(12), 0, dp(12), dp(12)); frame.addView(bar, lp); bar.setVisibility(View.GONE);
            }
            bar.animate().cancel(); final View b = bar; float below = dp(100);
            if (on) { if (b.getVisibility() != View.VISIBLE) { b.setVisibility(View.VISIBLE); b.setTranslationY(calm ? 0 : below); } b.animate().translationY(0f).setDuration(260).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).withEndAction(null).start(); }
            else b.animate().translationY(below).setDuration(180).setInterpolator(new android.view.animation.AccelerateInterpolator(1.4f)).withEndAction(() -> b.setVisibility(View.GONE)).start();
        }
        /** One key of that bar: its sign above its word. */
        TextView act(int sign, String word, View.OnClickListener tap) {
            LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL); l.setGravity(Gravity.CENTER); l.setOnClickListener(tap); l.addView(new Sign(a, sign, TEXT), new LinearLayout.LayoutParams(dp(24), dp(24)));
            TextView t = label(word, 12, TEXT, true); t.setGravity(Gravity.CENTER); t.setSingleLine(true); t.setPadding(0, dp(4), 0, 0); l.addView(t); bar.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1)); return t;
        }
        void keys() { if (bar == null) return; boolean none = allChosen(shown()); every.setText(none ? Lang.t("None", "Keine") : Lang.t("All", "Alle")); ((View) every.getParent()).setContentDescription(none ? Lang.t("Choose none", "Keine auswählen") : Lang.t("Choose all", "Alle auswählen")); askKey.setAlpha(single() == null ? 0.45f : 1f); }
        /** The one picture a question can be about, or null. */
        Item single() { Item it = chosen.size() == 1 ? chosen.values().iterator().next() : null; return it == null || it.video ? null : it; }
        void askGen() { Item it = single(); if (it == null) { toast(Lang.t("For a question choose exactly one picture.", "Wähle für eine Frage genau ein Bild.")); return; } dialog.dismiss(); host.ask(it.uri()); }
        boolean tooMany(List<Item> items) { if (items.size() <= GalleryRules.MANY) return false; toast(Lang.t("At most ", "Höchstens ") + GalleryRules.MANY + Lang.t(" at once. You chose ", " auf einmal. Du hast ") + items.size() + Lang.t(".", " gewählt.")); return true; }

        /** Hands the items to Android's own share window. */
        void share(List<Item> items) {
            if (items.isEmpty() || tooMany(items)) return; ArrayList<Uri> uris = new ArrayList<>(); int videos = 0; for (Item it : items) { uris.add(it.uri()); if (it.video) videos++; }
            Intent send = uris.size() == 1 ? new Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.get(0)) : new Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris);
            send.setType(videos == 0 ? "image/*" : videos == uris.size() ? "video/*" : "*/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            try { a.startActivity(Intent.createChooser(send, Lang.t("Share", "Teilen"))); } catch (RuntimeException e) { toast(Lang.t("Sharing is not available.", "Teilen ist nicht verfügbar.")); }
        }
        /** Update 78: Android shows its own window with the items and asks the owner. Only a yes there deletes anything; the list then follows by itself. */
        void remove(List<Item> items) {
            if (Build.VERSION.SDK_INT < 30 || items.isEmpty() || tooMany(items)) return; List<Uri> uris = new ArrayList<>(); for (Item it : items) uris.add(it.uri());
            try { a.startIntentSenderForResult(MediaStore.createDeleteRequest(a.getContentResolver(), uris).getIntentSender(), DELETE, null, 0, 0, 0); asking = true; }
            catch (android.content.IntentSender.SendIntentException | RuntimeException e) { DiagLog.add("gallery", "delete question not opened: " + e.getClass().getSimpleName()); toast(Lang.t("Android did not open its question. Nothing was deleted.", "Android hat seine Frage nicht geöffnet. Es wurde nichts gelöscht.")); }
        }
        /** Back from Android's question: read the list again, also on phones that do not announce changes. */
        void returned() { if (!ready && allowed(a)) start(); else if (asking) { asking = false; ui.removeCallbacks(again); ui.postDelayed(again, 250); } }

        Cell cell(String key) { if (grid != null) for (int i = 0; i < grid.getChildCount(); i++) { Cell c = (Cell) grid.getChildAt(i); if (c.showing.equals(key)) return c; } return null; }
        /** The picture that is open now leaves its square empty, so there is only one of it. */
        void fly(String key) { flying = key; if (grid != null) for (int i = 0; i < grid.getChildCount(); i++) { Cell c = (Cell) grid.getChildAt(i); c.picture.setAlpha(c.showing.equals(key) && !key.isEmpty() ? 0f : 1f); } }
        /** Moves the grid behind the large picture so that its square is fully on the screen when it goes back. */
        void reach(String key) {
            if (grid == null || grid.getHeight() == 0) return; Cell c = cell(key); int low = grid.getHeight() - grid.getPaddingBottom();
            if (c != null) { if (c.getTop() < 0) grid.scrollListBy(c.getTop()); else if (c.getBottom() > low) grid.scrollListBy(c.getBottom() - low); return; }
            for (int i = 0; i < now.items.size(); i++) if (key(now.items.get(i)).equals(key)) { grid.setSelection(i); return; }
        }

        /** What TalkBack says about an item. */
        String says(Item it, String caption) {
            if (caption != null) return caption.replace("\n", ", ");
            return (it.video ? Lang.t("Video, ", "Video, ") + ViewerRules.clock((int) Math.min(Integer.MAX_VALUE, it.duration)) + ", " : Lang.t("Picture, ", "Bild, ")) + java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.LONG, java.text.DateFormat.SHORT, tongue()).format(new java.util.Date(it.date));
        }

        /** The small picture of an item, from the memory or from the phone; null when there is none. Worker thread. */
        Bitmap tiny(Item it) { String k = key(it); Bitmap b = thumbs.get(k); if (b == null && !closed && !bare.contains(k)) { b = thumb(it, 320); if (b != null) thumbs.put(k, b); else bare.add(k); } return b; }
        /** Android's own small picture of an item. Worker thread. */
        Bitmap thumb(Item it, int size) {
            try {
                if (Build.VERSION.SDK_INT >= 29) return a.getContentResolver().loadThumbnail(it.uri(), new android.util.Size(size, size), null);
                return it.video ? MediaStore.Video.Thumbnails.getThumbnail(a.getContentResolver(), it.id, MediaStore.Video.Thumbnails.MINI_KIND, null) : MediaStore.Images.Thumbnails.getThumbnail(a.getContentResolver(), it.id, MediaStore.Images.Thumbnails.MINI_KIND, null);
            } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) { return null; }
        }

        /** The picture in a size that fits the screen, turned upright. Worker thread. */
        Bitmap full(Item it) {
            try {
                if (it.video) return thumb(it, 1024);
                int want = Math.max(a.getResources().getDisplayMetrics().widthPixels, a.getResources().getDisplayMetrics().heightPixels);
                if (Build.VERSION.SDK_INT >= 28) return android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(a.getContentResolver(), it.uri()), (decoder, info, source) -> {
                    decoder.setAllocator(android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE); decoder.setTargetSampleSize(GalleryRules.sample(info.getSize().getWidth(), info.getSize().getHeight(), want)); });
                android.graphics.BitmapFactory.Options size = new android.graphics.BitmapFactory.Options(); size.inJustDecodeBounds = true;
                try (java.io.InputStream in = a.getContentResolver().openInputStream(it.uri())) { android.graphics.BitmapFactory.decodeStream(in, null, size); }
                android.graphics.BitmapFactory.Options read = new android.graphics.BitmapFactory.Options(); read.inSampleSize = GalleryRules.sample(size.outWidth, size.outHeight, want); Bitmap src;
                try (java.io.InputStream in = a.getContentResolver().openInputStream(it.uri())) { src = android.graphics.BitmapFactory.decodeStream(in, null, read); }
                return Upright.turn(src, Upright.way(() -> a.getContentResolver().openInputStream(it.uri())));
            } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) { DiagLog.add("gallery", "picture not read: " + e.getClass().getSimpleName()); return null; }
        }
    }

    /**
     * One item at a time: swipe to the next, pinch or double tap to zoom, and share, delete, details or a question to Gen.
     * Update 78: the picture grows out of its square in the grid and goes back into it, also when it is pulled down.
     */
    private static final class Big {
        final Page p; final Dialog one; final List<Item> list; int at; final LinearLayout top, bottom; final TextView title, when; final View ask; final ZoomView view; final ColorDrawable night = new ColorDrawable(0xFF000000); final boolean flies;
        /** Grows with every turn of the page, so a picture that was swiped past is not read any more. */
        final java.util.concurrent.atomic.AtomicInteger token = new java.util.concurrent.atomic.AtomicInteger(); final java.text.DateFormat day = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT, tongue());

        Big(final Page p, int position) {
            this.p = p; list = new ArrayList<>(p.now.items); at = GalleryRules.step(position, 0, list.size()); final Activity a = p.a; p.big = this;
            one = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); final FrameLayout box = new FrameLayout(a); box.setBackground(night); view = new ZoomView(this); box.addView(view, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(p.dp(8), p.dp(8), p.dp(8), p.dp(8)); top.setBackgroundColor(0x99000000);
            TextView back = p.chip("←", v -> leave()); back.setContentDescription(Lang.t("Back", "Zurück")); top.addView(back, new LinearLayout.LayoutParams(p.dp(44), p.dp(44)));
            LinearLayout words = new LinearLayout(a); words.setOrientation(LinearLayout.VERTICAL); words.setPadding(p.dp(10), 0, p.dp(8), 0); title = p.label("", 14, TEXT, false); when = p.label("", 13, SECOND, false); words.addView(title); words.addView(when);
            title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE); when.setSingleLine(true); when.setEllipsize(android.text.TextUtils.TruncateAt.END); top.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));      // two lines of their own, so a long name never pushes the date away
            if (Build.VERSION.SDK_INT >= 30) { FrameLayout bin = new FrameLayout(a); bin.setBackground(p.glass(p.dp(22))); bin.addView(new Sign(a, Sign.BIN, 0xFFD9D2FF), new FrameLayout.LayoutParams(p.dp(22), p.dp(22), Gravity.CENTER)); bin.setContentDescription(Lang.t("Delete", "Löschen")); bin.setOnClickListener(v -> p.remove(Collections.singletonList(list.get(at)))); top.addView(bin, new LinearLayout.LayoutParams(p.dp(44), p.dp(44))); }
            box.addView(top, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP));
            bottom = new LinearLayout(a); bottom.setGravity(Gravity.CENTER); bottom.setPadding(p.dp(6), p.dp(8), p.dp(6), p.dp(8)); bottom.setBackgroundColor(0x99000000);
            ask = p.chip("👁 " + Lang.t("Ask Gen", "Gen fragen"), v -> { Item it = list.get(at); if (it.video) { EarsScreen.open(a, it.uri(), it.name); return; } one.dismiss(); p.dialog.dismiss(); p.host.ask(it.uri()); });
            for (View t : new View[]{p.chip("📤 " + Lang.t("Share", "Teilen"), v -> p.share(Collections.singletonList(list.get(at)))), p.chip("ℹ️ " + Lang.t("Details", "Details"), v -> details()), ask}) { fit((TextView) t); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, p.dp(46), 1); lp.setMargins(p.dp(3), 0, p.dp(3), 0); bottom.addView(t, lp); }
            box.addView(bottom, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
            one.setContentView(box); MusicScreen.insets(box); box.getViewTreeObserver().addOnWindowFocusChangeListener(has -> { if (has) p.returned(); });
            final String key = Page.key(list.get(at)); view.home = p.cell(key); flies = view.home != null && p.thumbs.get(key) != null && !Motion.off(a);
            Window w = one.getWindow(); if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new ColorDrawable(flies ? 0 : 0xFF000000)); }      // see-through while the picture flies: the grid stays visible behind it
            Viewer.immerse(w); Viewer.track(one, true);
            one.setOnDismissListener(d -> { token.addAndGet(100); if (p.big == this) p.big = null; if (!p.closed) p.fly(""); Viewer.track(one, false); });
            one.setOnKeyListener((d, code, e) -> { if (code != KeyEvent.KEYCODE_BACK) return false; if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) leave(); return true; });
            if (flies) { Origin.watch(w); if (w != null) w.setWindowAnimations(0); view.arrive(); } else Origin.page(one);
            one.show(); load();
        }
        /** The three words get a little smaller instead of being cut off on a narrow phone or with large letters. */
        private void fit(TextView t) { t.setTextSize(14); if (Build.VERSION.SDK_INT < 26) return; t.setHorizontallyScrolling(false); t.setAutoSizeTextTypeUniformWithConfiguration(9, 14, 1, android.util.TypedValue.COMPLEX_UNIT_SP); }
        boolean has(int by) { return at + by >= 0 && at + by < list.size(); }
        void turn(int by) { if (!has(by)) return; at += by; view.home = null; load(); }

        /** Shows the item at this place: the small picture at once, the sharp one when it is read. */
        void load() {
            final Item it = list.get(at); final int mine = token.incrementAndGet(); title.setText((at + 1) + " / " + list.size() + " · " + it.name); when.setText(day.format(new java.util.Date(it.date))); ((TextView) ask).setText(it.video ? Icons.line(p.a, R.drawable.ic_ear, Icons.MID, Lang.t("As text", "Als Text")) : "👁 " + Lang.t("Ask Gen", "Gen fragen")); ask.setContentDescription(it.video ? Lang.t("What is said here?", "Was wird hier gesagt?") : Lang.t("Ask Gen", "Gen fragen"));
            view.around(has(-1) ? list.get(at - 1) : null, it, has(1) ? list.get(at + 1) : null); view.setContentDescription(p.says(it, null)); if (view.settled()) landed();
            near(it, mine); if (has(1)) near(list.get(at + 1), mine); if (has(-1)) near(list.get(at - 1), mine);
            try { p.pool.execute(() -> { if (token.get() != mine) return; final Bitmap b = p.full(it); if (b != null) b.prepareToDraw(); p.ui.post(() -> { if (!p.closed && token.get() == mine) view.sharp(b); }); }); } catch (RejectedExecutionException ignored) {}
        }
        private void near(final Item it, final int mine) {
            if (p.thumbs.get(Page.key(it)) != null) return;
            p.small.ask(SystemClock.uptimeMillis(), () -> token.get() - mine < 2, () -> { final Bitmap b = p.tiny(it); if (b != null) p.ui.post(() -> { if (!p.closed) view.low(it, b); }); });
        }
        /** The picture fills the screen now: its square in the grid is made ready for the way back. */
        void landed() { if (!flies) return; String key = Page.key(list.get(at)); p.reach(key); p.fly(key); }
        /** Some items are no longer on the phone. */
        void refresh(Set<String> there) {
            int before = 0; boolean gone = false; for (int i = 0; i < list.size(); i++) { boolean stays = there.contains(Page.key(list.get(i))); gone |= !stays; if (stays && i < at) before++; } if (!gone) return;
            for (java.util.Iterator<Item> i = list.iterator(); i.hasNext(); ) if (!there.contains(Page.key(i.next()))) i.remove();
            if (list.isEmpty()) { one.dismiss(); return; } at = Math.min(before, list.size() - 1); load();
        }
        void leave() { if (!flies || Motion.off(p.a)) { one.dismiss(); return; } if (view.leaving) return; String key = Page.key(list.get(at)); p.reach(key); view.home = p.cell(key); if (view.home != null) p.fly(key); bars(false); view.leave(); }
        /** A tap: plays the video, or hides and shows the bars. */
        void tap() {
            Item it = list.get(at);
            if (it.video) { try { Viewer.play(p.a, p.host.viewer(), it.uri(), "video", it.name, null); } catch (RuntimeException e) { p.toast(Lang.t("This video could not be opened.", "Dieses Video ließ sich nicht öffnen.")); } }
            else bars(top.getVisibility() != View.VISIBLE);
        }
        private void bars(boolean on) { for (final View v : new View[]{top, bottom}) { v.animate().cancel(); if (on) { v.setVisibility(View.VISIBLE); v.animate().alpha(1f).setDuration(150).withEndAction(null).start(); } else v.animate().alpha(0f).setDuration(130).withEndAction(() -> v.setVisibility(View.INVISIBLE)).start(); } }
        /** How much of the black page and of the bars is there; bars below 0: they go their own way. */
        void dark(float part, float bars) { night.setAlpha(Math.round(255 * part)); if (bars >= 0f && bars != top.getAlpha() && top.getVisibility() == View.VISIBLE) { top.setAlpha(bars); bottom.setAlpha(bars); } }
        void details() {
            Item it = list.get(at);
            String text = Lang.t("Name: ", "Name: ") + it.name + "\n" + Lang.t("Date: ", "Datum: ") + day.format(new java.util.Date(it.date)) + "\n" + Lang.t("Album: ", "Album: ") + (it.album.isEmpty() ? "–" : it.album) + "\n" + Lang.t("Size: ", "Größe: ") + size(it.size)
                + (it.width > 0 && it.height > 0 ? "\n" + Lang.t("Resolution: ", "Auflösung: ") + it.width + " × " + it.height : "") + (it.video ? "\n" + Lang.t("Length: ", "Länge: ") + ViewerRules.clock((int) Math.min(Integer.MAX_VALUE, it.duration)) : "");
            DialogStyle.builder(p.a).setTitle(it.video ? Lang.t("Video", "Video") : Lang.t("Picture", "Bild")).setMessage(text).setPositiveButton(Lang.t("Close", "Schließen"), null).show();
        }
    }

    /** What stands in one grid. Every grid keeps its own list, so the one that is just leaving is not disturbed by the next. */
    private static final class Tiles extends BaseAdapter {
        final Page p; final boolean albums; final List<Item> items = new ArrayList<>(); final List<String> captions = new ArrayList<>(); boolean waits;
        Tiles(Page p, boolean albums) { this.p = p; this.albums = albums; }
        @Override public int getCount() { return waits ? 30 : items.size(); }      // until the list is read, the places are there and wait with a soft light
        @Override public Object getItem(int i) { return waits ? null : items.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public View getView(int i, View old, ViewGroup parent) { Cell cell = old instanceof Cell ? (Cell) old : new Cell(p, albums); if (!((Grid) parent).sizing) cell.bind(waits ? null : items.get(i), waits || !albums ? null : captions.get(i)); return cell; }
    }
    /** Android asks for the first square once more, only to measure it. All squares have the same size, so that one needs no picture; before, the first picture was read twice. */
    private static final class Grid extends GridView {
        boolean sizing; Grid(Context c) { super(c); }
        @Override protected void onMeasure(int w, int h) { sizing = true; try { super.onMeasure(w, h); } finally { sizing = false; } }
    }

    /** One square in the grid: the small picture, the length of a video, or the name of an album. While choosing it carries a mark. */
    private static final class Cell extends FrameLayout {
        final Page p; final Photo picture; final TextView badge; final boolean album; final GradientDrawable ground = new GradientDrawable(); volatile String showing = "";      // read by the threads too: a picture nobody waits for is not read
        private Item item; private String caption; private boolean waits; private GenIcon blank;
        private final MotionMath.Spring pick = new MotionMath.Spring(0f, 28f, 0.72f, 0.004f); private final Motion.Loop loop = new Motion.Loop(this, s -> { boolean more = pick.step(s); shape(); return more; });
        Cell(Page p, boolean album) {
            super(p.a); this.p = p; this.album = album; picture = new Photo(p.a); picture.setScaleType(ImageView.ScaleType.CENTER_CROP); GradientDrawable round = new GradientDrawable(); round.setColor(0x33000000); round.setCornerRadius(p.dp(album ? 14 : 6)); picture.setBackground(round); picture.setClipToOutline(true);
            addView(picture, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            badge = p.label("", 12, 0xFFFFFFFF, true); badge.setPadding(p.dp(6), p.dp(2), p.dp(6), p.dp(2)); GradientDrawable dark = new GradientDrawable(); dark.setColor(0xB3000000); dark.setCornerRadius(p.dp(8)); badge.setBackground(dark);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.START); lp.setMargins(p.dp(album ? 6 : 4), 0, p.dp(4), p.dp(album ? 6 : 4)); addView(badge, lp);
            ground.setCornerRadius(p.dp(album ? 14 : 6)); ground.setColor(0); setBackground(ground);
        }
        @Override protected void onMeasure(int w, int h) { super.onMeasure(w, w); }      // always a square
        /** @param it null while the list is still being read */
        void bind(final Item it, String words) {
            item = it; caption = words; if (it == null) { showing = ""; badge.setVisibility(GONE); if (!waits) { Shimmer.wait(picture, WAIT, album ? 14 : 6); waits = true; } return; }
            final String key = Page.key(it); final boolean same = key.equals(showing), first = showing.isEmpty(); showing = key; picture.setAlpha(key.equals(p.flying) ? 0f : 1f); mark(!album && p.chosen.containsKey(key), false);
            if (words != null) { badge.setText(words); badge.setVisibility(VISIBLE); } else if (it.video) { badge.setText("▶ " + ViewerRules.clock((int) Math.min(Integer.MAX_VALUE, it.duration))); badge.setVisibility(VISIBLE); } else badge.setVisibility(GONE);
            if (same || p.closed) return;      // the picture is here already or on its way
            if (blank != null) blank.setVisibility(GONE);
            final Bitmap have = p.thumbs.get(key); if (have != null) { waits = false; picture.setImageBitmap(have); return; } if (p.bare.contains(key)) { arrived(null); return; }
            if (!(first && waits)) { Shimmer.wait(picture, WAIT, album ? 14 : 6); waits = true; }      // the light of the first moment simply goes on
            p.small.ask(p.body.getDrawingTime(), () -> key.equals(showing), () -> { final Bitmap b = p.tiny(it); p.ui.post(() -> { if (!p.closed && key.equals(showing)) arrived(b); }); });
        }
        /** The picture is there and uncovers itself, or there is none: then a calm sign stands in its place and nothing keeps moving. */
        private void arrived(Bitmap b) {
            waits = false; if (b != null) { Shimmer.show(picture, b); return; } picture.setImageDrawable(null);
            if (blank == null) { blank = new GenIcon(p.a, GenIcon.INFO, 0x59FFFFFF).inset(0.36f); addView(blank, 1, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); } blank.setVisibility(VISIBLE);
        }
        /** Chosen: the picture steps back a little in a violet frame. */
        void mark(boolean on, boolean glide) { float to = on ? 1f : 0f; if (pick.to == to && (glide || !loop.running())) return; if (glide && isLaidOut()) { pick.go(to, on ? 28f : 34f, on ? 0.72f : 1f, 0f); loop.start(); } else { loop.stop(); pick.jump(to); shape(); invalidate(); } }
        private void shape() { float k = 1f - 0.15f * pick.at, in = getWidth() * 0.075f * pick.at; picture.setScaleX(k); picture.setScaleY(k); badge.setTranslationX(in); badge.setTranslationY(-in); ground.setColor(MotionMath.alpha(0xFF8F7BE0, MotionMath.clamp(pick.at, 0f, 1f) * 0.75f)); }
        /** The ring to tap while choosing, filled with a tick when the picture is chosen. */
        @Override protected void dispatchDraw(Canvas c) {
            super.dispatchDraw(c); float seen = MotionMath.clamp(p.ring.at, 0f, 1f); if (seen <= 0f || album || item == null) return;
            float d = getResources().getDisplayMetrics().density, r = 10.5f * d * (0.6f + 0.4f * seen), x = 17 * d, y = 17 * d, on = MotionMath.clamp(pick.at, 0f, 1f);
            p.fill.setColor(MotionMath.alpha(0x59000000, seen * (1f - on))); c.drawCircle(x, y, r, p.fill); p.line.setStrokeWidth(1.7f * d); p.line.setColor(MotionMath.alpha(0xF2FFFFFF, seen)); c.drawCircle(x, y, r, p.line);
            if (on <= 0f) return; p.fill.setColor(MotionMath.alpha(ACCENT, seen)); c.drawCircle(x, y, r * Math.max(0f, pick.at), p.fill); p.line.setStrokeWidth(2f * d); p.line.setColor(MotionMath.alpha(INK, seen * on)); Motion.tick(c, x, y, 15 * d * on, p.line, p.path);
        }
        @Override public CharSequence getContentDescription() { return item == null ? null : p.says(item, caption); }
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) { super.onInitializeAccessibilityNodeInfo(info); if (p.choosing && !album && item != null) { info.setCheckable(true); info.setChecked(p.chosen.containsKey(showing)); } }
    }

    /** A picture whose place never changes by itself: a new one is only drawn. Without this the whole grid was laid out again for every picture that arrived. */
    private static final class Photo extends ImageView {
        Photo(Context c) { super(c); }
        @Override public void requestLayout() { if (getWidth() == 0) super.requestLayout(); }
    }

    /** A sign of the bottom bar: bin and tick come from the shared drawings, all others from GenIcon. */
    private static final class Sign extends View {
        static final int BIN = -1, TICK = -2; private final int kind, colour; private final Paint line, paint = Motion.paint(); private final RectF box = new RectF(); private final Path path = new Path();
        Sign(Context c, int kind, int colour) { super(c); this.kind = kind; this.colour = colour; line = Motion.stroke(1.8f * c.getResources().getDisplayMetrics().density); line.setColor(colour); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), s = Math.min(w, h);
            if (kind == BIN) Motion.bin(c, w / 2, h / 2, s * 0.92f, line, box, path); else if (kind == TICK) { c.drawCircle(w / 2, h / 2, s * 0.39f, line); Motion.tick(c, w / 2, h / 2, s * 0.5f, line, path); } else GenIcon.draw(c, kind, colour, w, h, 0f, paint, path, box);
        }
    }

    /**
     * One picture that is zoomed with two fingers or a double tap, moved with one finger, and pushed to the next one when it is not zoomed.
     * Update 78: the neighbours follow the finger, the sharp picture fades in over the small one and keeps the zoom, and pulling it down sends it back into the grid.
     */
    private static final class ZoomView extends View {
        /** A picture and what has been read of it: the small one first, then the sharp one. */
        private static final class Slide {
            Item it; Bitmap low, sharp;
            float ratio() { Bitmap b = sharp != null ? sharp : low; return b != null ? b.getWidth() / (float) b.getHeight() : it.width > 0 && it.height > 0 ? it.width / (float) it.height : 0.75f; }
        }
        final Big big; final float d; private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); private final Matrix at = new Matrix(); private final RectF to = new RectF(), square = new RectF(); private final Path path = new Path(); private final int[] two = new int[2];
        private Slide left, mid, right; Cell home; boolean leaving; private boolean arriving, broken, dead;
        /** Zoom and place, measured from the middle of the window. A glide moves all three together; below zoom 1 the picture is being pulled down. */
        private float zoom = 1f, x, y, z0, x0, y0, z1, x1, y1, glide = 1f, fresh = 1f, wide, high, flung; private int drag;
        /** open: 0 in its square of the grid, 1 in the window. push: how far it is moved aside. */
        private final MotionMath.Spring open = new MotionMath.Spring(1f, 17f, 0.95f, 0.0015f), push = new MotionMath.Spring(0f, 21f, 1f, 0.4f);
        private final Motion.Loop loop = new Motion.Loop(this, this::step); private final android.view.ScaleGestureDetector pinch; private final android.view.GestureDetector moves;

        ZoomView(Big big) {
            super(big.p.a); this.big = big; d = getResources().getDisplayMetrics().density; setFocusable(true); setClickable(true); if (Build.VERSION.SDK_INT >= 26) setDefaultFocusHighlightEnabled(false);
            pinch = new android.view.ScaleGestureDetector(big.p.a, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(android.view.ScaleGestureDetector g) {
                    if (mid.it.video || drag != 0) return true; float z = Math.max(1f, Math.min(6f, zoom * g.getScaleFactor())), k = z / zoom, px = g.getFocusX() - getWidth() / 2f, py = g.getFocusY() - getHeight() / 2f;
                    zoom = z; x = px - (px - x) * k; y = py - (py - y) * k; glide = 1f; hold(); invalidate(); return true;      // the place under the fingers stays under them
                }
            });
            moves = new android.view.GestureDetector(big.p.a, new android.view.GestureDetector.SimpleOnGestureListener() {
                @Override public boolean onDown(MotionEvent e) { return true; }
                @Override public boolean onSingleTapConfirmed(MotionEvent e) { performClick(); return true; }
                @Override public boolean onDoubleTap(MotionEvent e) { if (mid.it.video || drag != 0) return false; if (zoom > 1.01f) glideTo(1f, 0f, 0f); else glideTo(2.5f, (getWidth() / 2f - e.getX()) * 1.5f, (getHeight() / 2f - e.getY()) * 1.5f); return true; }
                @Override public boolean onScroll(MotionEvent a, MotionEvent b, float dx, float dy) {
                    if (zoom > 1.01f) { glide = 1f; x -= dx; y -= dy; hold(); invalidate(); return true; } if (b.getPointerCount() > 1) return true;
                    if (drag == 0) drag = Math.abs(dx) >= Math.abs(dy) ? 1 : dy < 0 ? 2 : 3;      // the first movement decides: sideways, down, or nothing
                    if (drag == 1) { float next = push.at - dx; push.jump(push.at - dx * (next > 0 && !big.has(-1) || next < 0 && !big.has(1) ? 0.35f : 1f)); }
                    else if (drag == 2) { glide = 1f; x -= dx; y -= dy; zoom = 1f - 0.35f * MotionMath.clamp(y / (getHeight() * 0.6f), 0f, 0.99f); dark(); }
                    invalidate(); return true;
                }
                @Override public boolean onFling(MotionEvent a, MotionEvent b, float vx, float vy) { flung = drag == 1 ? vx : drag == 2 ? vy : 0f; return true; }
            });
        }

        /** The pictures around this place. One that is here already keeps what has been read of it. */
        void around(Item before, Item now, Item after) {
            Slide l = slide(before), m = slide(now), r = slide(after); if (m != mid) { zoom = 1f; x = y = 0f; glide = fresh = 1f; broken = false; } left = l; mid = m; right = r; invalidate();
        }
        private Slide slide(Item it) { if (it == null) return null; if (left != null && left.it == it) return left; if (mid != null && mid.it == it) return mid; if (right != null && right.it == it) return right; Slide s = new Slide(); s.it = it; s.low = big.p.thumbs.get(Page.key(it)); return s; }
        void low(Item it, Bitmap b) { boolean soft = mid != null && mid.it == it && mid.low == null && mid.sharp == null; for (Slide s : new Slide[]{left, mid, right}) if (s != null && s.it == it) s.low = b; if (soft) soften(); invalidate(); }
        /** The sharp picture is read, or it cannot be read and the small one stays. */
        void sharp(Bitmap b) { if (b == null) broken = mid.low == null; else { mid.sharp = b; soften(); } invalidate(); }
        private void soften() { if (Motion.off(getContext())) return; fresh = 0f; loop.start(); }

        /** Starts as the small picture in its square. The movement begins when the window is really there; a loop that is started earlier stops again at once. */
        void arrive() { arriving = true; open.jump(0f); open.go(1f); big.dark(0f, 0f); }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (arriving) loop.start(); }
        /** Goes back into its square, or fades when that is not on the screen. */
        void leave() { leaving = true; arriving = false; open.go(0f, 23f, 1f, 0f); loop.start(); }
        boolean settled() { return !arriving && !leaving; }

        private boolean step(float s) {
            boolean flying = open.step(s), more = flying | push.step(s);
            if (glide < 1f) { glide = Math.min(1f, glide + s / 0.26f); float t = MotionMath.easeOut(glide); zoom = MotionMath.mix(z0, z1, t); x = MotionMath.mix(x0, x1, t); y = MotionMath.mix(y0, y1, t); more = true; }
            if (fresh < 1f && !arriving) { fresh = Math.min(1f, fresh + s / 0.2f); more = true; }      // a large picture is handed to the screen only after the flight, so that stays smooth
            if (!push.moving()) { if (left != null) left.sharp = null; if (right != null) right.sharp = null; }
            dark(); if (leaving && !flying) { big.one.dismiss(); return false; } if (arriving && !flying) { arriving = false; big.landed(); more |= fresh < 1f; } return more;
        }
        /** The black page and the bars follow the picture. */
        private void dark() { float part = MotionMath.clamp(open.at, 0f, 1f), pulled = zoom < 1f ? (1f - zoom) / 0.35f : 0f; big.dark(part * (1f - 0.85f * pulled), arriving ? part : leaving ? -1f : 1f - Math.min(1f, pulled * 4f)); }
        private void glideTo(float z, float nx, float ny) {
            size(mid); z0 = zoom; x0 = x; y0 = y; z1 = z; x1 = GalleryRules.hold(nx, wide * z, getWidth()); y1 = GalleryRules.hold(ny, high * z, getHeight()); glide = 0f;
            if (Motion.off(getContext())) { zoom = z1; x = x1; y = y1; glide = 1f; dark(); } loop.start(); invalidate();
        }
        private void size(Slide s) { float r = s.ratio(); wide = Math.min(getWidth(), getHeight() * r); high = wide / r; }
        private void hold() { size(mid); x = GalleryRules.hold(x, wide * zoom, getWidth()); y = GalleryRules.hold(y, high * zoom, getHeight()); }

        @android.annotation.SuppressLint("ClickableViewAccessibility")      // TalkBack taps through performClick and turns the page with its own scroll actions
        @Override public boolean onTouchEvent(MotionEvent e) {
            int what = e.getActionMasked(); if (what == MotionEvent.ACTION_DOWN) { dead = leaving || open.at < 0.9f; flung = 0f; drag = 0; if (!dead && push.moving()) { push.jump(push.at); drag = 1; } }      // caught while it still slides
            if (dead || leaving) return true; pinch.onTouchEvent(e); moves.onTouchEvent(e); if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) release(what == MotionEvent.ACTION_CANCEL); return true;
        }
        private void release(boolean stopped) {
            int was = drag; drag = 0;
            if (was == 1) {
                int by = stopped ? 0 : GalleryRules.turn(push.at, getWidth(), flung, 420 * d); if (!big.has(by)) by = 0; float from = push.at; if (by != 0) { big.turn(by); from += by * (getWidth() + 24 * d); }
                push.jump(from); if (Motion.off(getContext())) push.jump(0f); else { push.go(0f); push.speed = by == 0 ? 0f : MotionMath.clamp(flung, -6000 * d, 6000 * d); } loop.start();
            } else if (was == 2) { if (!stopped && (y > 96 * d && flung > -200 * d || flung > 900 * d)) big.leave(); else glideTo(1f, 0f, 0f); }
        }
        @Override public boolean performClick() { super.performClick(); big.tap(); return true; }
        @Override public boolean onKeyDown(int code, KeyEvent e) { int by = code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : code == KeyEvent.KEYCODE_DPAD_LEFT ? -1 : 0; if (by == 0 || !big.has(by)) return super.onKeyDown(code, e); big.turn(by); return true; }
        @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(info); info.setScrollable(true); if (big.has(1)) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD); if (big.has(-1)) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
        }
        @Override public boolean performAccessibilityAction(int what, android.os.Bundle args) { int by = what == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? 1 : what == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ? -1 : 0; if (by == 0 || !big.has(by)) return super.performAccessibilityAction(what, args); big.turn(by); return true; }

        @Override protected void onDraw(Canvas c) {
            if (mid == null || getWidth() == 0) return; float aside = push.at, step = getWidth() + 24 * d;
            if (aside > 0f && left != null) draw(c, left, aside - step, 1f, 0f, 0f, 1f, false); if (aside < 0f && right != null) draw(c, right, aside + step, 1f, 0f, 0f, 1f, false);
            draw(c, mid, aside, zoom, x, y, fresh, open.at != 1f);
        }
        private void draw(Canvas c, Slide s, float dx, float zoom, float x, float y, float fresh, boolean flies) {
            size(s); float cx = getWidth() / 2f + x + dx, cy = getHeight() / 2f + y, hw = wide * zoom / 2, hh = high * zoom / 2, part = MotionMath.clamp(open.at, 0f, 1f), seen = 1f; to.set(cx - hw, cy - hh, cx + hw, cy + hh);
            c.save();
            if (flies && square()) {      // between its square and the window: the cut-out of the square widens to the whole picture
                float k = open.at, round = 6 * d * (1f - part); to.set(MotionMath.mix(square.left, to.left, k), MotionMath.mix(square.top, to.top, k), MotionMath.mix(square.right, to.right, k), MotionMath.mix(square.bottom, to.bottom, k)); path.rewind(); path.addRoundRect(to, round, round, Path.Direction.CW); c.clipPath(path);
            } else if (flies) { seen = part; c.scale(0.9f + 0.1f * part, 0.9f + 0.1f * part, cx, cy); }
            Bitmap over = s.sharp != null ? s.sharp : s.low, under = s.sharp != null ? s.low : null;
            if (over == null || under == null && fresh < 1f) { paint.setStyle(Paint.Style.FILL); paint.setColor(MotionMath.alpha(0xFF1B1838, seen)); c.drawRect(to, paint); }      // its shape is already there before anything is read
            if (under != null && fresh < 1f) put(c, under, seen); if (over != null && fresh > 0f) put(c, over, seen * fresh);
            if (over == null && broken) { paint.setColor(0xFFB9B0EE); paint.setTextSize(15 * getResources().getDisplayMetrics().scaledDensity); paint.setTextAlign(Paint.Align.CENTER); c.drawText(Lang.t("This picture cannot be shown.", "Dieses Bild lässt sich nicht zeigen."), cx, cy, paint); }
            if (s.it.video) {      // a round play button in the middle
                float r = Math.min(getWidth(), getHeight()) * 0.11f; cx = to.centerX(); cy = to.centerY(); paint.setStyle(Paint.Style.FILL); paint.setColor(MotionMath.alpha(0xB3000000, seen * part)); c.drawCircle(cx, cy, r, paint);
                paint.setColor(MotionMath.alpha(0xFFFFFFFF, seen * part)); path.rewind(); path.moveTo(cx - r * 0.32f, cy - r * 0.48f); path.lineTo(cx + r * 0.5f, cy); path.lineTo(cx - r * 0.32f, cy + r * 0.48f); path.close(); c.drawPath(path, paint);
            }
            c.restore();
        }
        private void put(Canvas c, Bitmap b, float seen) { float k = Math.max(to.width() / b.getWidth(), to.height() / b.getHeight()); at.setScale(k, k); at.postTranslate(to.centerX() - b.getWidth() * k / 2, to.centerY() - b.getHeight() * k / 2); paint.setColor(MotionMath.alpha(0xFF000000, seen)); c.drawBitmap(b, at, paint); }
        /** Where its square lies now, seen from this view; false when it is not on the screen. */
        private boolean square() {
            Cell h = home; if (h == null || !h.isAttachedToWindow() || h.getWidth() == 0) return false; h.getLocationOnScreen(two); float l = two[0], t = two[1]; getLocationOnScreen(two); square.set(l - two[0], t - two[1], l - two[0] + h.getWidth(), t - two[1] + h.getHeight()); return true;
        }
    }
}
