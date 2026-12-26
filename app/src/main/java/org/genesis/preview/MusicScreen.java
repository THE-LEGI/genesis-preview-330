package org.genesis.preview;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.database.ContentObserver;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.provider.MediaStore;
import android.util.LruCache;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;

/**
 * A music player inside Gen for the sound files on the phone (Update 68). Update 69: a calmer look with drawn signs instead of emoji,
 * albums as a grid of covers, "Play next" by holding a song, a list of what comes next that grows and can be saved, and the owner's own playlists.
 * Update 78: gliding tabs, a search that grows out of its magnifier and finds playlists too, covers that uncover themselves, and a place to go on where the music stopped.
 * The music itself runs in MusicService.
 */
final class MusicScreen {
    private MusicScreen() {}
    static final int PERMISSION = 3702;
    private static final int SONGS = 0, ALBUMS = 1, ARTISTS = 2, LISTS = 3;
    /** From this many entries on, the queue and the choice of a playlist have their own search. */
    private static final int LONG = 12;
    private static final int TEXT = 0xFFF1EEFB, SECOND = 0xFFB3ABDD, DIM = 0x73FFFFFF, ACCENT = 0xFFB39DFF, INK = 0xFF1D1546, GOLD = 0xFFFFD75A;
    /** Update 78: the violet of this page for the moving controls, and a darker one for everything that is still on its way. */
    private static final Motion.Look LOOK = new Motion.Look(false, 0xFF3A3173, 0xFF4A4089, 0xFF5A509E, TEXT, 0xFFD3CBF7, ACCENT, INK, 0xFF443B78), WAIT = new Motion.Look(false, 0xFF292256, 0xFF382F72, 0xFF4A4088, TEXT, SECOND, ACCENT, INK, 0xFF443B78);
    /** Calm colours for songs without a cover, so the list is not a row of grey boxes. */
    private static final int[][] SHADES = {{0xFF6C5CE7, 0xFF3B2F8F}, {0xFF2E86DE, 0xFF1B4F8A}, {0xFF16A085, 0xFF0C5C4E}, {0xFFD6457A, 0xFF7C2247}, {0xFFE58E26, 0xFF8A5210}, {0xFF8E44AD, 0xFF4E2462}};
    private static Page live;
    /** What the owner chose for the sleep timer, and the end that belongs to it. */
    private static int slept; private static long sleptUntil;

    /** Update 78: where the music stopped last time: the song, the time in it in milliseconds, and what starts it there again. */
    static final class Stopped { final MusicService.Track song; final int at; final Runnable go; Stopped(MusicService.Track song, int at, Runnable go) { this.song = song; this.at = at; this.go = go; } }
    /** The player's memory is asked here and nowhere else. As long as it gives null, the place at the bottom stays free. */
    static java.util.function.Function<Context, Stopped> stopped = c -> { MusicService.Track t = MusicService.remembered(c); return t == null ? null : new Stopped(t, MusicService.rememberedAt(c), () -> MusicService.resume(c)); };

    /** A playlist the owner made: a name and the songs in their order. */
    static final class Playlist { String name = ""; final List<Long> ids = new ArrayList<>(); }
    /** An album, an artist, a playlist or the favourites: a name and its songs. */
    private static final class Group { final String name; final List<MusicService.Track> songs; Playlist list; boolean stars; Group(String name, List<MusicService.Track> songs) { this.name = name; this.songs = songs; } }

    /** Update 78: everything on the phone, ready to be shown: the songs by title, the same songs by album and by artist, and what the search looks through. It is put together away from the screen, so a tap on a tab only has to show it. */
    private static final class Library {
        final List<MusicService.Track> songs; final List<Group> albums, artists; final Map<Long, MusicService.Track> byId = new HashMap<>(); final Map<Long, String> words = new HashMap<>();
        /** Albums that are really only a folder: songs without tags or by different people. There every song has its own cover. */
        final Set<Long> mixed = new HashSet<>();
        Library(List<MusicService.Track> songs) {
            this.songs = songs; final Map<Long, String> who = new HashMap<>(); final String unknown = Lang.t("Unknown", "Unbekannt");
            for (MusicService.Track t : songs) { byId.put(t.id, t); words.put(t.id, MusicRules.words(t.title, t.artist, t.album)); String before = who.put(t.albumId, t.artist); if (t.albumId <= 0 || t.artist.equals(unknown) || before != null && !before.equalsIgnoreCase(t.artist)) mixed.add(t.albumId); }
            albums = groups(true); artists = groups(false);
        }
        private List<Group> groups(boolean album) {
            Map<String, Group> found = new LinkedHashMap<>();
            for (MusicService.Track t : songs) { String name = album ? t.album : t.artist, key = MusicRules.plain(name); Group g = found.get(key); if (g == null) found.put(key, g = new Group(name, new ArrayList<>())); g.songs.add(t); }
            List<String> keys = new ArrayList<>(found.keySet()); Collections.sort(keys); List<Group> out = new ArrayList<>(); for (String k : keys) out.add(found.get(k)); return out;
        }
        boolean same(Library o) { if (songs.size() != o.songs.size()) return false; for (int i = 0; i < songs.size(); i++) { MusicService.Track x = songs.get(i), y = o.songs.get(i); if (x.id != y.id || !words.get(x.id).equals(o.words.get(y.id))) return false; } return true; }
    }

    /** All songs on the phone. Worker thread. */
    static List<MusicService.Track> songs(Context c) { return Page.read(c); }
    static String[] wanted() { return new String[]{Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO" : "android.permission.READ_EXTERNAL_STORAGE"}; }
    static boolean allowed(Context c) { return c.checkSelfPermission(wanted()[0]) == PackageManager.PERMISSION_GRANTED; }
    static void answered() { Page p = live; if (p != null && !p.closed) p.start(); }

    static void open(final Activity a) {
        if (a == null || a.isFinishing()) return;
        MusicService.restore(a);
        final Dialog dialog = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        final Page p = new Page(a, dialog); live = p;
        dialog.setContentView(p.frame); insets(p.frame);
        Window w = dialog.getWindow();
        if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new ColorDrawable(0xFF0E0B22)); w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); }
        Viewer.immerse(w); Viewer.track(dialog, true);
        MusicService.watchers.add(p.watcher);
        dialog.setOnDismissListener(d -> { if (live == p) live = null; MusicService.watchers.remove(p.watcher); p.end(); Viewer.track(dialog, false); });
        // The back key closes the search first, then leads from an album, an artist or a playlist to the list, and only from there out. The music keeps playing.
        dialog.setOnKeyListener((d, code, e) -> backKey(code, e, p.inside(), p::back));
        Origin.page(dialog); dialog.show(); p.start(); p.tick.run();
    }
    /** The back key does this step instead of closing the window. */
    private static boolean backKey(int code, KeyEvent e, boolean inside, Runnable step) { if (code != KeyEvent.KEYCODE_BACK || !inside) return false; if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) step.run(); return true; }

    /** Keeps a page clear of the phone's own bars and of the keyboard. */
    static void insets(View frame) {
        frame.setOnApplyWindowInsetsListener((v, in) -> {
            int l, t, r, b;
            if (Build.VERSION.SDK_INT >= 30) { android.graphics.Insets bars = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout() | android.view.WindowInsets.Type.ime()); l = bars.left; t = bars.top; r = bars.right; b = bars.bottom; }
            else { l = in.getSystemWindowInsetLeft(); t = in.getSystemWindowInsetTop(); r = in.getSystemWindowInsetRight(); b = in.getSystemWindowInsetBottom(); }
            v.setPadding(l, t, r, b); return in;
        });
    }

    private static final class Page {
        final Activity a; final Dialog dialog; final FrameLayout frame, body, bar; final Handler ui = new Handler(Looper.getMainLooper()); final ExecutorService pool = Executors.newFixedThreadPool(2);
        /** Update 78: the covers have their own threads: what came into view last is read first, what was scrolled past is left out. */
        final GalleryRules.Reader small = new GalleryRules.Reader(2);
        /** Covers in the memory, counted in kilobytes; bare: songs that have none. */
        final LruCache<Long, Bitmap> covers = new LruCache<Long, Bitmap>(48_000) { @Override protected int sizeOf(Long key, Bitmap b) { return Math.max(1, b.getAllocationByteCount() / 1024); } }; final Set<Long> bare = java.util.concurrent.ConcurrentHashMap.newKeySet();
        Library library = new Library(new ArrayList<>()); final Set<String> favourites = new HashSet<>(); final List<Playlist> playlists = new ArrayList<>();
        int tab = SONGS; Group open; String query = ""; volatile boolean closed; boolean ready, loaded, barred; Parcelable before; float fromX, fromY; Stopped rest;
        final SearchExpand find; final PillTabs tabs; final TextView count, miniTitle, miniArtist; final GenIcon miniPlay, miniNext; final Cover miniArt; final View miniLine;
        View content; FrameLayout inner; SkeletonFrame waits; AbsListView list; Shown now; TextView none; final List<View> plays = new ArrayList<>(); Runnable nowRefresh, queueRefresh;
        final Runnable watcher = () -> { if (closed) return; mini(); if (now != null) now.notifyDataSetChanged(); if (nowRefresh != null) nowRefresh.run(); if (queueRefresh != null) queueRefresh.run(); };
        final Runnable tick = new Runnable() { @Override public void run() { if (closed) return; line(); ui.postDelayed(this, 1000); } };
        /** Songs that came to the phone or left it show up by themselves. */
        final Runnable again = this::read; final ContentObserver eye = new ContentObserver(ui) { @Override public void onChange(boolean self) { ui.removeCallbacks(again); ui.postDelayed(again, 600); } };

        Page(Activity a, Dialog dialog) {
            this.a = a; this.dialog = dialog; frame = new FrameLayout(a);
            frame.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF2E2566, 0xFF1A1540, 0xFF0E0B22}));
            favourites.addAll(MusicService.prefs(a).getStringSet("favourites", new HashSet<String>())); loadPlaylists();
            LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(14), dp(8), dp(14), dp(8)); root.setClipChildren(false); root.setClipToPadding(false); frame.addView(root);
            FrameLayout top = new FrameLayout(a); TextView title = label(Lang.t("Music", "Musik"), 26, TEXT, true); title.setSingleLine(true); title.setPadding(dp(4), 0, 0, 0); if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true); top.addView(title, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL));
            find = search(Lang.t("Search title, artist, album", "Titel, Künstler, Album suchen"), q -> { if (q.equals(query)) return; query = q; fill(); if (list != null) list.setSelection(0); }).over(title);      // open, it lies over the title; the line below keeps counting
            FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46), Gravity.CENTER_VERTICAL); fl.setMargins(0, 0, dp(54), 0); top.addView(find, fl);
            View close = key(GenIcon.CLOSE, TEXT, v -> dialog.dismiss(), Lang.t("Close", "Schließen")); close.setBackground(touch(glass(dp(24)))); top.addView(close, new FrameLayout.LayoutParams(dp(46), dp(46), Gravity.END | Gravity.CENTER_VERTICAL)); root.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)));
            count = label("", 13, SECOND, false); one(count); count.setPadding(dp(4), 0, 0, 0); count.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); root.addView(count);      // TalkBack says how many are found
            tabs = new PillTabs(a, LOOK, new String[]{Lang.t("Songs", "Titel"), Lang.t("Albums", "Alben"), Lang.t("Artists", "Künstler"), Lang.t("Playlists", "Playlists")}, tab, this::pick).repeat(true);
            LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); tl.setMargins(0, dp(9), 0, dp(10)); root.addView(tabs, tl);
            FrameLayout stage = new FrameLayout(a); stage.setClipChildren(false); root.addView(stage, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            body = new FrameLayout(a); stage.addView(body, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); body.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol) ui.post(this::columns); });      // the phone was turned
            frame.getViewTreeObserver().addOnWindowFocusChangeListener(has -> { if (has && !ready && allowed(a)) start(); });      // allowed in the phone's settings
            // The small player at the bottom: what is playing, a thin line for the time, play or pause, next. A tap opens the large player.
            bar = new FrameLayout(a); GradientDrawable back = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF3D3187, 0xFF2A2163}); back.setCornerRadius(dp(18)); back.setStroke(Math.max(1, dp(1)), 0x33FFFFFF); bar.setBackground(touch(back)); bar.setClipToOutline(true); bar.setElevation(dp(6));
            LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(8), dp(8), dp(4), dp(8)); miniArt = new Cover(this, GenIcon.NOTE, 10); row.addView(miniArt, new LinearLayout.LayoutParams(dp(46), dp(46)));
            LinearLayout words = new LinearLayout(a); words.setOrientation(LinearLayout.VERTICAL); words.setPadding(dp(12), 0, dp(6), 0); miniTitle = label("", 15, TEXT, true); one(miniTitle); miniArtist = label("", 12, SECOND, false); one(miniArtist); words.addView(miniTitle); words.addView(miniArtist); row.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            miniPlay = key(GenIcon.PLAY, TEXT, v -> { if (rest != null) rest.go.run(); else MusicService.send(a, MusicService.TOGGLE); }, "").lively(); row.addView(miniPlay, new LinearLayout.LayoutParams(dp(48), dp(48)));
            miniNext = key(GenIcon.NEXT, TEXT, v -> MusicService.send(a, MusicService.NEXT), Lang.t("Next", "Weiter")); row.addView(miniNext, new LinearLayout.LayoutParams(dp(48), dp(48))); bar.addView(row);
            miniLine = new View(a); miniLine.setBackgroundColor(GOLD); miniLine.setPivotX(0); miniLine.setScaleX(0); bar.addView(miniLine, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2), Gravity.BOTTOM));
            bar.setOnClickListener(v -> { if (rest != null) rest.go.run(); else nowPlaying(); }); bar.setVisibility(View.GONE); stage.addView(bar, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        }
        /** The window is gone: nothing goes on in the background. */
        void end() { closed = true; try { a.getContentResolver().unregisterContentObserver(eye); } catch (RuntimeException ignored) {} ui.removeCallbacksAndMessages(null); pool.shutdownNow(); small.close(); covers.evictAll(); }

        int dp(float n) { return Math.round(n * a.getResources().getDisplayMetrics().density); }
        TextView label(String text, float size, int colour, boolean bold) { TextView t = new TextView(a); t.setText(text); t.setTextSize(size); t.setTextColor(colour); if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t; }
        void one(TextView t) { t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); }
        /** Words that did not change are left alone: a second time they would lay the page out again. */
        static void say(TextView t, String text) { if (!android.text.TextUtils.equals(t.getText(), text)) t.setText(text); }
        GradientDrawable glass(float radius) { GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x26FFFFFF, 0x0DFFFFFF}); d.setCornerRadius(radius); d.setStroke(Math.max(1, dp(1)), 0x26FFFFFF); return d; }
        /** Update 78: keys answer the finger at once, also when the player needs a moment. */
        Drawable touch(Drawable on) { return new RippleDrawable(ColorStateList.valueOf(0x38FFFFFF), on, null); }
        SearchExpand search(String hint, SearchExpand.Change then) { SearchExpand s = new SearchExpand(a, LOOK, hint, Gravity.END, then); s.field.setEllipsize(android.text.TextUtils.TruncateAt.END); return s; }
        /** A key that is only a drawn sign. */
        GenIcon key(int kind, int colour, View.OnClickListener tap, String says) {
            GenIcon g = new GenIcon(a, kind, colour).inset(0.27f); g.setOnClickListener(tap); if (says != null && !says.isEmpty()) g.setContentDescription(says);
            RippleDrawable r = new RippleDrawable(ColorStateList.valueOf(0x40FFFFFF), null, new ColorDrawable(0xFFFFFFFF)); r.setRadius(dp(23)); g.setBackground(r); return g;
        }
        /** A key with a sign and a word, on glass or filled. */
        LinearLayout pill(int kind, String word, boolean filled, View.OnClickListener tap) {
            LinearLayout l = new LinearLayout(a); l.setGravity(Gravity.CENTER); l.setPadding(dp(12), 0, dp(14), 0); l.setOnClickListener(tap);
            if (filled) { GradientDrawable on = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFCDBFFF, 0xFF9C85FF}); on.setCornerRadius(dp(24)); l.setBackground(touch(on)); } else l.setBackground(touch(glass(dp(24))));
            l.addView(new GenIcon(a, kind, filled ? INK : TEXT).inset(0.06f), new LinearLayout.LayoutParams(dp(18), dp(18)));
            TextView t = label(word, 14, filled ? INK : TEXT, true); one(t); fit(t); t.setPadding(dp(8), 0, 0, 0); l.addView(t); l.setTag(t); return l;
        }
        /** A word that is too long for its key becomes smaller instead of losing its end. */
        void fit(TextView t) { if (Build.VERSION.SDK_INT < 26) return; t.setHorizontallyScrolling(false); t.setAutoSizeTextTypeUniformWithConfiguration(dp(9), Math.round(t.getTextSize()), 1, android.util.TypedValue.COMPLEX_UNIT_PX); }
        static int wide(View v) { v.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED); return v.getMeasuredWidth(); }
        void toast(String text) { try { android.widget.Toast.makeText(a, text, android.widget.Toast.LENGTH_SHORT).show(); } catch (RuntimeException ignored) {} }
        boolean favourite(MusicService.Track t) { return favourites.contains(String.valueOf(t.id)); }
        void toggleFavourite(MusicService.Track t) { String k = String.valueOf(t.id); if (!favourites.remove(k)) favourites.add(k); MusicService.prefs(a).edit().putStringSet("favourites", new HashSet<>(favourites)).apply(); }

        void loadPlaylists() {
            try { org.json.JSONArray arr = new org.json.JSONArray(MusicService.prefs(a).getString("playlists", "[]"));
                for (int i = 0; i < arr.length(); i++) { org.json.JSONObject o = arr.getJSONObject(i); Playlist p = new Playlist(); p.name = o.optString("name"); org.json.JSONArray ids = o.optJSONArray("ids"); if (ids != null) for (int k = 0; k < ids.length(); k++) p.ids.add(ids.getLong(k)); playlists.add(p); }
            } catch (org.json.JSONException ignored) {}
        }
        void savePlaylists() {
            try { org.json.JSONArray arr = new org.json.JSONArray(); for (Playlist p : playlists) { org.json.JSONArray ids = new org.json.JSONArray(); for (Long id : p.ids) ids.put(id.longValue()); arr.put(new org.json.JSONObject().put("name", p.name).put("ids", ids)); }
                MusicService.prefs(a).edit().putString("playlists", arr.toString()).apply();
            } catch (org.json.JSONException ignored) {}
        }
        List<MusicService.Track> songsOf(Playlist p) { List<MusicService.Track> out = new ArrayList<>(); for (Long id : p.ids) { MusicService.Track t = library.byId.get(id); if (t != null) out.add(t); } return out; }
        List<MusicService.Track> starred() { List<MusicService.Track> out = new ArrayList<>(); if (!favourites.isEmpty()) for (MusicService.Track t : library.songs) if (favourite(t)) out.add(t); return out; }
        /** The favourites first, then the owner's own lists. */
        List<Group> lists() { List<Group> out = new ArrayList<>(); Group best = new Group(Lang.t("Favourites", "Favoriten"), starred()); best.stars = true; out.add(best); for (Playlist p : playlists) { Group g = new Group(p.name, songsOf(p)); g.list = p; out.add(g); } return out; }
        void newPlaylist(String name, List<MusicService.Track> songs) { Playlist p = new Playlist(); p.name = name; for (MusicService.Track t : songs) p.ids.add(t.id); playlists.add(p); savePlaylists(); changed(); }
        /** Favourites or playlists are different now. */
        void changed() { fill(); if (nowRefresh != null) nowRefresh.run(); }

        /** Asks for a name in a small window. */
        void askName(String title, String now, final java.util.function.Consumer<String> then) {
            final EditText name = new EditText(a); name.setSingleLine(true); name.setText(now); name.setSelection(name.getText().length()); name.setHint(Lang.t("Name", "Name"));
            name.setTextColor(DialogStyle.TEXT); name.setHintTextColor(DialogStyle.SOFT); name.setBackgroundTintList(ColorStateList.valueOf(DialogStyle.ACCENT));      // Update 78: the window is dark in both themes, the light theme wrote black on it
            FrameLayout wrap = new FrameLayout(a); wrap.setPadding(dp(20), dp(8), dp(20), 0); wrap.addView(name);
            DialogStyle.builder(a).setTitle(title).setView(wrap).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Save", "Speichern"), (d, w) -> { String n = name.getText().toString().trim(); if (!n.isEmpty()) then.accept(n); }).show();
        }
        /** Puts songs into a playlist the owner picks, or into a new one. */
        void addToPlaylist(final List<MusicService.Track> songs) {
            if (songs.isEmpty()) return; final List<Playlist> lists = new ArrayList<>(playlists); final String title = Lang.t("Add to playlist", "Zur Playlist hinzufügen"), fresh = "＋  " + Lang.t("New playlist", "Neue Playlist");
            final java.util.function.Consumer<Playlist> into = p -> {
                if (p == null) askName(Lang.t("New playlist", "Neue Playlist"), "", n -> { newPlaylist(n, songs); toast(Lang.t("Saved: ", "Gespeichert: ") + n); });
                else { for (MusicService.Track t : songs) p.ids.add(t.id); savePlaylists(); toast(Lang.t("Added to ", "Hinzugefügt zu ") + p.name); changed(); }
            };
            if (lists.size() < LONG) {
                String[] names = new String[lists.size() + 1]; names[0] = fresh; for (int i = 0; i < lists.size(); i++) names[i + 1] = lists.get(i).name + "  ·  " + lists.get(i).ids.size();
                DialogStyle.builder(a).setTitle(title).setItems(names, (d, i) -> into.accept(i == 0 ? null : lists.get(i - 1))).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).show(); return;
            }
            // Update 78: with many playlists a magnifier stands beside the title. "New playlist" always stays on top.
            final List<Playlist> shown = new ArrayList<>(lists);
            final BaseAdapter rows = new BaseAdapter() {
                @Override public int getCount() { return shown.size() + 1; }
                @Override public Object getItem(int i) { return i; }
                @Override public long getItemId(int i) { return i; }
                @Override public View getView(int i, View old, ViewGroup parent) { TextView t = old instanceof TextView ? (TextView) old : label("", 16, DialogStyle.TEXT, false); if (old == null) { one(t); t.setGravity(Gravity.CENTER_VERTICAL); } t.setText(i == 0 ? fresh : shown.get(i - 1).name + "  ·  " + shown.get(i - 1).ids.size()); return t; }
            };
            FrameLayout head = new FrameLayout(a); head.setPadding(dp(20), dp(16), dp(20), dp(6)); TextView name = label(title, 20, DialogStyle.TEXT, true); one(name); name.setPadding(dp(4), 0, 0, 0); FrameLayout.LayoutParams nl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL); nl.setMargins(0, 0, dp(54), 0); head.addView(name, nl);
            final SearchExpand by = new SearchExpand(a, Motion.Look.DARK, Lang.t("Search playlist", "Playlist suchen"), Gravity.END, q -> { shown.clear(); for (Playlist p : lists) if (MusicRules.matches(q, p.name, null, null)) shown.add(p); rows.notifyDataSetChanged(); }).over(name); head.addView(by, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46), Gravity.CENTER_VERTICAL));
            final AlertDialog pick = DialogStyle.builder(a).setCustomTitle(head).setAdapter(rows, (d, i) -> into.accept(i == 0 ? null : shown.get(i - 1))).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).create();
            pick.setOnKeyListener((d, code, e) -> backKey(code, e, by.isOpen(), () -> by.open(false))); pick.show();
            Window w = pick.getWindow(); if (w != null) { w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM); w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); }      // the field stands in the title, where Android expects no typing
            final ListView l = pick.getListView(); l.post(() -> { if (l.getHeight() == 0) return; l.getLayoutParams().height = l.getHeight(); l.requestLayout(); });      // the window keeps its size while the owner types
        }
        void playNext(List<MusicService.Track> songs) {
            if (songs.isEmpty()) return; boolean was = MusicService.running(); MusicService.playNext(a, songs);
            toast(!was ? Lang.t("Playing now", "Wird jetzt gespielt") : (songs.size() == 1 ? Lang.t("Plays next: ", "Spielt als Nächstes: ") + songs.get(0).title : songs.size() + Lang.t(" songs play next", " Titel spielen als Nächstes")) + " · " + MusicService.nextCount + Lang.t(" waiting", " warten"));
        }
        /** What can be done with one song: opened by holding it or by its three dots. @param place where it stands in the opened playlist */
        void songMenu(final MusicService.Track t, final int row, final int place) {
            final List<MusicService.Track> one = Collections.singletonList(t); final List<String> names = new ArrayList<>(); final List<Runnable> acts = new ArrayList<>();
            names.add(Lang.t("Play next", "Als Nächstes spielen")); acts.add(() -> playNext(one));
            names.add(Lang.t("Add to the end of the queue", "Ans Ende der Warteliste")); acts.add(() -> { MusicService.addLast(a, one); toast(Lang.t("Added to the queue", "Zur Warteliste hinzugefügt")); });
            names.add(Lang.t("Add to playlist…", "Zur Playlist hinzufügen…")); acts.add(() -> addToPlaylist(one));
            names.add(favourite(t) ? Lang.t("Remove from favourites", "Aus Favoriten entfernen") : Lang.t("Add to favourites", "Zu Favoriten hinzufügen")); acts.add(() -> { if (open != null && open.stars) closeGap(list, row); toggleFavourite(t); changed(); });
            names.add(Lang.t("What is said here?", "Was wird hier gesagt?")); acts.add(() -> EarsScreen.open(a, t.uri(), t.title));
            final AlertDialog menu = DialogStyle.builder(a).setTitle(t.title).setItems(names.toArray(new String[0]), (d, i) -> acts.get(i).run()).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).create();
            if (open != null && open.list != null) {      // Update 78: this forgets the song's place in the playlist, so it stands apart from the harmless choices and wants to be held
                final Playlist p = open.list; HoldButton out = new HoldButton(a, Motion.Look.DARK, Lang.t("Hold to remove from this playlist", "Halten: aus Playlist entfernen"), Lang.t("Removed", "Entfernt"), () -> {
                    int seen = -1; for (int i = 0; i < p.ids.size(); i++) if (library.byId.containsKey(p.ids.get(i)) && ++seen == place) { p.ids.remove(i); break; }
                    closeGap(list, row); savePlaylists(); changed(); ui.postDelayed(() -> { try { menu.dismiss(); } catch (RuntimeException ignored) {} }, 430);      // so the owner sees that it happened
                }).shape(0, 14);
                FrameLayout wrap = new FrameLayout(a); wrap.setPadding(dp(16), 0, dp(16), dp(6)); wrap.setClipToPadding(false); wrap.addView(out, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(50))); menu.setView(wrap);
            }
            menu.show();
        }
        /** The same for a whole album, artist or playlist. */
        void groupMenu(final Group g) {
            final List<String> names = new ArrayList<>(); final List<Runnable> acts = new ArrayList<>(); final List<MusicService.Track> songs = g.songs; final Playlist p = g.list;
            names.add(Lang.t("Play next", "Als Nächstes spielen")); acts.add(() -> playNext(songs));
            names.add(Lang.t("Add to the end of the queue", "Ans Ende der Warteliste")); acts.add(() -> { MusicService.addLast(a, songs); if (!songs.isEmpty()) toast(Lang.t("Added to the queue", "Zur Warteliste hinzugefügt")); });
            if (p == null) { names.add(Lang.t("Add to playlist…", "Zur Playlist hinzufügen…")); acts.add(() -> addToPlaylist(songs)); }
            else {
                names.add(Lang.t("Rename", "Umbenennen")); acts.add(() -> askName(Lang.t("Rename playlist", "Playlist umbenennen"), p.name, n -> { p.name = n; savePlaylists(); changed(); }));
                names.add(Lang.t("Delete playlist", "Playlist löschen")); acts.add(() -> DialogStyle.builder(a).setTitle(Lang.t("Delete playlist?", "Playlist löschen?")).setMessage(Lang.t("“" + p.name + "” is removed. The music files stay.", "„" + p.name + "“ wird entfernt. Die Musikdateien bleiben.")).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Delete", "Löschen"), (d, w) -> { if (now != null && now.kind == LISTS) closeGap(list, now.groups.indexOf(g)); playlists.remove(p); savePlaylists(); changed(); }).show());
            }
            DialogStyle.builder(a).setTitle(g.name).setItems(names.toArray(new String[0]), (d, i) -> acts.get(i).run()).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).show();
        }
        /** Update 78: call it right before a row is taken out: the rows below close the gap softly, so one sees what has gone. */
        static void closeGap(final AbsListView l, final int gone) {
            if (l == null || gone < 0 || !l.isShown() || Motion.off(l.getContext())) return; final int first = l.getFirstVisiblePosition(), n = l.getChildCount(); final int[] tops = new int[n]; for (int i = 0; i < n; i++) tops[i] = l.getChildAt(i).getTop();
            l.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() {
                @Override public boolean onPreDraw() {
                    if (l.isLayoutRequested()) return true; l.getViewTreeObserver().removeOnPreDrawListener(this);
                    for (int i = 0; i < l.getChildCount(); i++) {
                        View v = l.getChildAt(i); int at = l.getFirstVisiblePosition() + i, was = (at < gone ? at : at + 1) - first; float from = (was < 0 ? -v.getHeight() : was < n ? tops[was] : l.getHeight()) - v.getTop(); if (from == 0f) continue;
                        v.setTranslationY(from); v.animate().translationY(0f).setStartDelay(0).setDuration(220).setInterpolator(new android.view.animation.DecelerateInterpolator(1.8f)).start();
                    }
                    return true;
                }
            });
        }

        /** Asks for the permission when it is missing, otherwise reads the list. Until it is there, its place shows the shape of what will come. */
        void start() {
            if (closed) return;
            if (!allowed(a)) { explain(); return; }
            if (!ready) {
                ready = true; show(0, null); mini();
                try { a.getContentResolver().registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, eye); } catch (RuntimeException ignored) {}
            }
            read();
        }
        void read() { final Context app = a.getApplicationContext(); try { pool.execute(() -> { final Library found = new Library(read(app)); ui.post(() -> { if (!closed) take(found); }); }); } catch (RejectedExecutionException ignored) {} }
        /** The list from the phone: the first one, or a new one because songs came or went. */
        void take(Library found) {
            if (loaded && found.same(library)) return; final boolean first = !loaded; loaded = true; library = found; boolean gone = false;
            if (open != null && open.list == null && !open.stars) { Group again = null; for (Group g : tab == ALBUMS ? found.albums : found.artists) if (MusicRules.plain(g.name).equals(MusicRules.plain(open.name))) again = g; open = again; gone = again == null; }
            if (gone) show(0, null); else fill(); if (first && waits != null) { waits.show(inner); inner.getLayoutParams().height = ViewGroup.LayoutParams.MATCH_PARENT; waits = null; } mini();
        }

        void explain() {
            ready = false; now = null; list = null; waits = null; body.removeAllViews(); LinearLayout box = new LinearLayout(a); content = box; box.setOrientation(LinearLayout.VERTICAL); box.setGravity(Gravity.CENTER); box.setPadding(dp(18), 0, dp(18), 0);
            box.addView(new GenIcon(a, GenIcon.NOTE, ACCENT), new LinearLayout.LayoutParams(dp(84), dp(84)));
            TextView why = label(Lang.t("To play your music, Gen needs Android's permission to read the sound files on the phone.\n\nShe only plays them. She does not copy, change, delete or send them.", "Um deine Musik zu spielen, braucht Gen von Android die Erlaubnis, die Tondateien auf dem Handy zu lesen.\n\nSie spielt sie nur ab. Sie kopiert, ändert, löscht und sendet sie nicht."), 15, TEXT, false); why.setGravity(Gravity.CENTER); why.setLineSpacing(0, 1.2f); why.setPadding(0, dp(12), 0, 0); box.addView(why);
            TextView allow = label(Lang.t("Allow", "Erlauben"), 16, 0xFF3A2800, true); allow.setGravity(Gravity.CENTER); allow.setOnClickListener(v -> { try { a.requestPermissions(wanted(), PERMISSION); } catch (RuntimeException e) { toast(Lang.t("Android did not open the question.", "Android hat die Frage nicht geöffnet.")); } });
            GradientDrawable gold = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFE98A, 0xFFF2C230, 0xFFD99A12}); gold.setCornerRadius(dp(28)); allow.setBackground(touch(gold)); allow.setMinWidth(dp(190));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(52)); lp.setMargins(0, dp(22), 0, dp(12)); box.addView(allow, lp);
            TextView later = label(Lang.t("If Android no longer asks: phone Settings → Apps → Gen → Permissions → Music and audio.", "Falls Android nicht mehr fragt: Handy-Einstellungen → Apps → Gen → Berechtigungen → Musik und Audio."), 12, SECOND, false); later.setGravity(Gravity.CENTER); box.addView(later);
            body.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); count.setText("");
        }

        /** Reads the list of music files from Android's media index, sorted by title. Ringtones and notification sounds are left out. Worker thread. */
        static List<MusicService.Track> read(Context c) {
            List<MusicService.Track> out = new ArrayList<>(); String unknown = Lang.t("Unknown", "Unbekannt");
            try (Cursor k = c.getContentResolver().query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, new String[]{"_id", "title", "artist", "album", "album_id", "duration", "_display_name"}, "is_music != 0", null, null)) {
                if (k != null) while (k.moveToNext()) {
                    MusicService.Track t = new MusicService.Track(); t.id = k.getLong(0); t.title = MusicRules.shown(k.isNull(1) ? null : k.getString(1), k.isNull(6) ? unknown : k.getString(6));
                    t.artist = MusicRules.shown(k.isNull(2) ? null : k.getString(2), unknown); t.album = MusicRules.shown(k.isNull(3) ? null : k.getString(3), unknown); t.albumId = k.getLong(4); t.duration = k.getLong(5); out.add(t);
                }
            } catch (RuntimeException e) { DiagLog.add("music", "list not read: " + e.getClass().getSimpleName()); }
            final Map<MusicService.Track, String> names = new IdentityHashMap<>(); for (MusicService.Track t : out) names.put(t, MusicRules.plain(t.title)); Collections.sort(out, (x, y) -> names.get(x).compareTo(names.get(y))); return out;
        }

        /** What the bar at the bottom says: the running song, or where the music stopped last time. */
        void mini() {
            final MusicService.Track t = MusicService.current(); final boolean on = t != null && MusicService.live != null; if (on) rest = null; else if (rest == null) rest = stopped.apply(a);
            bar(on || rest != null); if (!on && rest == null) return; final MusicService.Track song = on ? t : rest.song; final boolean plays = on && MusicService.playing;
            say(miniTitle, (on ? "" : Lang.t("Continue: ", "Weiter: ")) + song.title); say(miniArtist, on ? t.artist : song.artist + " · " + Lang.t("from ", "ab ") + MusicRules.clock(rest.at)); miniArt.show(song); line();
            miniPlay.set(plays ? GenIcon.PAUSE : GenIcon.PLAY); miniPlay.setContentDescription(plays ? Lang.t("Pause", "Pause") : Lang.t("Play", "Abspielen")); miniNext.setVisibility(on ? View.VISIBLE : View.GONE);
        }
        void line() { if (!barred) return; long total = rest != null ? rest.song.duration : MusicService.duration(), at = rest != null ? rest.at : MusicService.position(); miniLine.setScaleX(total <= 0 ? 0f : Math.max(0f, Math.min(1f, at / (float) total))); }
        /** Update 78: the bar rises over the list, and only then the list ends above it. It leaves the same way, so nothing jumps. */
        void bar(boolean on) {
            if (on == barred) return; barred = on; bar.animate().cancel(); final float below = dp(86);
            if (Motion.off(a) || !frame.isShown() || !frame.isLaidOut()) { bar.setTranslationY(0f); bar.setVisibility(on ? View.VISIBLE : View.GONE); room(on); return; }
            if (on) { if (bar.getVisibility() != View.VISIBLE) { bar.setVisibility(View.VISIBLE); bar.setTranslationY(below); } bar.animate().translationY(0f).setDuration(280).setInterpolator(new android.view.animation.DecelerateInterpolator(2f)).withEndAction(() -> room(true)).start(); }
            else { room(false); bar.animate().translationY(below).setDuration(200).setInterpolator(new android.view.animation.AccelerateInterpolator(1.4f)).withEndAction(() -> bar.setVisibility(View.GONE)).start(); }
        }
        void room(boolean taken) { ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) body.getLayoutParams(); lp.bottomMargin = taken ? dp(70) : 0; body.setLayoutParams(lp); }

        /** Which cover belongs to a song: usually the one of its album. */
        long key(MusicService.Track t) { return t.albumId <= 0 || library.mixed.contains(t.albumId) ? ~t.id : t.albumId; }
        static long slot(long key, boolean large) { return key * 2 + (large ? 1 : 0); }
        /** A cover that is in the memory already, the large one first; null when there is none yet. */
        Bitmap kept(MusicService.Track t) { long key = key(t); Bitmap b = covers.get(slot(key, true)); return b != null ? b : covers.get(slot(key, false)); }
        /** The cover for a row or, larger, for an album; null when the song has none. Worker thread. */
        Bitmap cover(MusicService.Track t, long key, boolean large) {
            Bitmap b = covers.get(slot(key, large)); if (b != null || closed || bare.contains(key)) return b;
            b = covers.get(slot(key, true)); if (b == null) b = MusicService.art(a.getApplicationContext(), t, large ? 512 : 256); if (b == null) { if (!closed) bare.add(key); return null; }
            if (!large) b = shrink(b, dp(54)); b.prepareToDraw(); covers.put(slot(key, large), b); return b;      // small ones are light, so a quick scroll stays smooth
        }
        /** Makes a picture smaller by halves, so nothing in it breaks up. */
        static Bitmap shrink(Bitmap b, int side) {
            try { for (int least = Math.min(b.getWidth(), b.getHeight()); least > side * 1.25f; least = Math.min(b.getWidth(), b.getHeight())) { float k = Math.max(0.5f, side / (float) least); b = Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * k)), Math.max(1, Math.round(b.getHeight() * k)), true); } }
            catch (RuntimeException | OutOfMemoryError ignored) {} return b;
        }
        /** The cover in its full sharpness, straight from the music file. When there is none inside, Android's own picture has to do. Worker thread. */
        static Bitmap sharp(Context c, MusicService.Track t) {
            android.media.MediaMetadataRetriever r = new android.media.MediaMetadataRetriever();
            try {
                r.setDataSource(c, t.uri()); byte[] raw = r.getEmbeddedPicture(); if (raw != null) {
                    android.graphics.BitmapFactory.Options o = new android.graphics.BitmapFactory.Options(); o.inJustDecodeBounds = true; android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.length, o);
                    o.inSampleSize = GalleryRules.sample(o.outWidth, o.outHeight, 1024); o.inJustDecodeBounds = false; Bitmap b = android.graphics.BitmapFactory.decodeByteArray(raw, 0, raw.length, o); if (b != null) return b;
                }
            } catch (RuntimeException | OutOfMemoryError ignored) {} finally { try { r.release(); } catch (Exception ignored) {} }
            return MusicService.art(c, t, 1024);
        }

        /** Update 78: a list with a soft light behind the row under the finger. */
        <T extends AbsListView> T calm(T l) {
            GradientDrawable under = new GradientDrawable(); under.setColor(0x1FFFFFFF); under.setCornerRadius(dp(14)); StateListDrawable s = new StateListDrawable(); s.addState(new int[]{android.R.attr.state_pressed}, under); s.addState(new int[0], new ColorDrawable(0)); s.setExitFadeDuration(160);
            l.setSelector(s); l.setClipToPadding(false); l.setPadding(0, 0, 0, dp(12)); l.setVerticalScrollBarEnabled(false); return l;
        }
        ListView newList() { ListView l = calm(new ListView(a)); l.setDivider(null); return l; }
        TextView none() { TextView t = label("", 15, SECOND, false); t.setGravity(Gravity.CENTER); t.setPadding(dp(18), 0, dp(18), 0); t.setLineSpacing(0, 1.2f); return t; }
        int across() { android.util.DisplayMetrics m = a.getResources().getDisplayMetrics(); return Math.max(2, Math.min(5, Math.round(m.widthPixels / m.density) / 180)); }
        void columns() { if (list instanceof GridView) { GridView grid = (GridView) list; grid.setNumColumns(across()); } }

        boolean inside() { return find.isOpen() || open != null; }
        void back() { if (find.isOpen()) find.open(false); else leave(); }
        /** Out of an album, an artist or a playlist: the list is where it was, and the page goes back behind the row it came from. */
        void leave() { open = null; show(-2, null); if (before != null && list != null) list.onRestoreInstanceState(before); before = null; }
        /** Into it: all its songs show, also when the search has only found one of them. */
        void enter(Group g, View tapped) { before = query.isEmpty() && list != null ? list.onSaveInstanceState() : null; query = ""; find.open(false); open = g; show(2, tapped); }
        /** A tab was tapped. The chosen one again: out of the album, or back to the top. */
        void pick(int index) {
            if (index == tab && open == null) { if (list != null) list.smoothScrollToPosition(0); return; }
            if (index == tab) { leave(); return; }
            int way = Integer.signum(index - tab); tab = index; open = null; before = null; show(way, null);
        }

        /** Builds the page of the chosen tab. What stands in it comes from fill(). @param way -1 or 1 from the side, 2 out of the tapped row, -2 back behind it, 0 at once */
        void show(int way, View tapped) {
            if (closed || !ready) return; final int kind = open != null ? SONGS : tab; final LinearLayout page = new LinearLayout(a); page.setOrientation(LinearLayout.VERTICAL); plays.clear(); if (kind == SONGS || kind == LISTS) page.addView(head(kind));
            inner = new FrameLayout(a); none = none(); inner.addView(none, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            if (kind == ALBUMS) { GridView grid = calm(new GridView(a)); list = grid; columns(); grid.setHorizontalSpacing(dp(12)); grid.setVerticalSpacing(dp(14)); } else list = newList();      // albums as a grid of covers
            inner.addView(list, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); waits = loaded ? null : kind == ALBUMS ? new SkeletonFrame(a, LOOK, SkeletonFrame.TILES, 14, across()).lined(12, Card.words(this) + dp(14), 16) : new SkeletonFrame(a, LOOK, SkeletonFrame.LIST, 14).plain(Row.HIGH, Row.ART, kind == ARTISTS ? Row.ART / 2f : 10); page.addView(waits != null ? waits : inner, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            final Shown rows = now = new Shown(this, kind); fill(); list.setAdapter(rows); list.setEmptyView(none); GalleryScreen.typed(list, find);
            list.setOnItemClickListener((p, v, position, id) -> { if (rows != now || position >= rows.getCount()) return; GalleryScreen.away(find); if (kind == SONGS) MusicService.start(a, rows.songs, position); else enter(rows.groups.get(position), v); });
            list.setOnItemLongClickListener((p, v, position, id) -> { if (rows != now || position >= rows.getCount()) return false; GalleryScreen.away(find); Origin.from(v); rows.menu(position); return true; });
            if (kind == LISTS && a.getResources().getConfiguration().screenHeightDp >= 480) { TextView hint = label(Lang.t("Tip: hold a song and choose “Play next”. The list grows with every song, and under “Up next” you can save it as a playlist.", "Tipp: Halte einen Titel und wähle „Als Nächstes spielen“. Die Liste wächst mit jedem Titel, und unter „Als Nächstes“ kannst du sie als Playlist speichern."), 12, SECOND, false); hint.setPadding(dp(4), dp(6), dp(4), dp(4)); page.addView(hint); }
            if (tapped != null) { int[] at = new int[2], here = new int[2]; tapped.getLocationInWindow(at); body.getLocationInWindow(here); fromX = at[0] - here[0] + tapped.getWidth() / 2f; fromY = at[1] - here[1] + tapped.getHeight() / 2f; }
            final View old = content; content = page; GalleryScreen.swap(body, old, page, way, fromX, fromY);
        }
        /** The keys above the songs: out of the group, play them all, or mixed. Above the playlists: a new one. */
        LinearLayout head(int kind) {
            LinearLayout head = new LinearLayout(a); head.setPadding(0, 0, 0, dp(10)); head.setGravity(Gravity.CENTER_VERTICAL);
            if (kind == LISTS) { head.addView(pill(GenIcon.PLUS, Lang.t("New playlist", "Neue Playlist"), false, v -> askName(Lang.t("New playlist", "Neue Playlist"), "", n -> newPlaylist(n, new ArrayList<>()))), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44))); return head; }
            if (open != null) { View back = key(GenIcon.BACK, TEXT, v -> leave(), Lang.t("Back", "Zurück")); back.setBackground(touch(glass(dp(22)))); LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(44), dp(44)); bl.setMargins(0, 0, dp(8), 0); head.addView(back, bl); }
            View play = pill(GenIcon.PLAY, Lang.t("Play all", "Alle spielen"), true, v -> { MusicService.setShuffle(a, false); MusicService.start(a, now.songs, 0); }), mix = pill(GenIcon.SHUFFLE, Lang.t("Shuffle", "Zufall"), false, v -> { if (now.songs.isEmpty()) return; MusicService.setShuffle(a, true); MusicService.start(a, now.songs, new java.util.Random().nextInt(now.songs.size())); });
            head.addView(play, new LinearLayout.LayoutParams(0, dp(44), 1)); LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(0, dp(44), 1); xl.setMargins(dp(8), 0, 0, 0); head.addView(mix, xl); plays.add(play); plays.add(mix); return head;
        }

        /** What stands on the page. It follows the opened group, the search and every change; the list itself stays, so nothing jumps. */
        void fill() {
            if (closed || now == null) return; final Shown s = now; s.songs.clear(); s.places.clear(); s.groups.clear(); final String[] asked = MusicRules.asked(query);
            if (s.kind == SONGS) { int place = 0; for (MusicService.Track t : open == null ? library.songs : open.list != null ? songsOf(open.list) : open.stars ? starred() : open.songs) { if (MusicRules.finds(asked, library.words.get(t.id))) { s.songs.add(t); s.places.add(place); } place++; } }
            else for (Group g : s.kind == ALBUMS ? library.albums : s.kind == ARTISTS ? library.artists : lists()) if (asked.length == 0 || MusicRules.matches(query, g.name, null, null) || any(asked, g)) s.groups.add(g);
            final boolean some = !s.songs.isEmpty(); for (View v : plays) { v.setVisibility(some || !loaded || !query.isEmpty() ? View.VISIBLE : View.GONE); v.setEnabled(some); v.setAlpha(some ? 1f : 0.4f); }
            say(count, counted(s)); say(none, nothing(s)); s.notifyDataSetChanged();
        }
        boolean any(String[] asked, Group g) { for (MusicService.Track t : g.songs) if (MusicRules.finds(asked, library.words.get(t.id))) return true; return false; }
        String counted(Shown s) {
            if (!loaded) return Lang.t("Reading your music…", "Lese deine Musik…"); final int n = s.getCount();
            if (s.kind == ALBUMS) return n + Lang.t(n == 1 ? " album" : " albums", n == 1 ? " Album" : " Alben"); if (s.kind == ARTISTS) return n + Lang.t(n == 1 ? " artist" : " artists", " Künstler"); if (s.kind == LISTS) return n + Lang.t(n == 1 ? " playlist" : " playlists", n == 1 ? " Playlist" : " Playlists");
            long total = 0; for (MusicService.Track t : s.songs) total += t.duration; return (open == null ? "" : (open.list != null ? open.list.name : open.name) + " · ") + n + Lang.t(n == 1 ? " song" : " songs", " Titel") + (n == 0 ? "" : " · " + MusicRules.clock(total));
        }
        String nothing(Shown s) {
            if (loaded && library.songs.isEmpty() && s.kind != LISTS) return Lang.t("I found no music files on this phone.\n\nPut MP3, FLAC, M4A or OGG files into the Music folder of the phone or the SD card.", "Ich habe auf diesem Handy keine Musikdateien gefunden.\n\nLege MP3-, FLAC-, M4A- oder OGG-Dateien in den Ordner Music auf dem Handy oder der SD-Karte.");
            if (!query.isEmpty() || open == null) return Lang.t("Nothing found.", "Nichts gefunden."); if (open.stars) return Lang.t("No favourites yet. Hold a song and choose “Add to favourites”.", "Noch keine Favoriten. Halte einen Titel und wähle „Zu Favoriten hinzufügen“.");
            return open.list != null ? Lang.t("This playlist is empty. Hold a song and choose “Add to playlist”.", "Diese Playlist ist leer. Halte einen Titel und wähle „Zur Playlist hinzufügen“.") : Lang.t("Nothing found.", "Nichts gefunden.");
        }

        /** A window that fills the screen and belongs to this page. */
        Dialog window(FrameLayout box, int ground) {
            Dialog one = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); one.setContentView(box); insets(box); Window w = one.getWindow();
            if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new ColorDrawable(ground)); w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); }
            Viewer.immerse(w); Viewer.track(one, true); return one;
        }

        /** The large player: cover, title, time bar, the keys, and favourite, sleep timer and what comes next. */
        void nowPlaying() {
            if (closed || MusicService.current() == null) return;
            final FrameLayout box = new FrameLayout(a); final Dialog one = window(box, 0xFF0B091C); final boolean calm = Motion.off(a);
            final GradientDrawable back = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF4A3A9A, 0xFF1F1848, 0xFF0B091C}); box.setBackground(back);
            LinearLayout col = new LinearLayout(a); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(22), dp(10), dp(22), dp(16)); box.addView(col);
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); top.addView(key(GenIcon.DOWN, TEXT, v -> one.dismiss(), Lang.t("Back", "Zurück")), new LinearLayout.LayoutParams(dp(48), dp(48)));
            LinearLayout mid = new LinearLayout(a); mid.setOrientation(LinearLayout.VERTICAL); mid.setGravity(Gravity.CENTER); TextView playingWord = label(Lang.t("NOW PLAYING", "LÄUFT GERADE"), 11, SECOND, true); playingWord.setLetterSpacing(0.14f); playingWord.setGravity(Gravity.CENTER); mid.addView(playingWord); final TextView place = label("", 13, TEXT, false); place.setGravity(Gravity.CENTER); mid.addView(place);
            top.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            top.addView(key(GenIcon.STOP, TEXT, v -> { MusicService.send(a, MusicService.STOP); one.dismiss(); }, Lang.t("Stop the music", "Musik beenden")), new LinearLayout.LayoutParams(dp(48), dp(48))); col.addView(top);
            // Update 78: two covers lie on top of each other, so the next one can fade in over the one before.
            FrameLayout room = new FrameLayout(a); room.setClipChildren(false); room.setClipToPadding(false); final Cover[] art = new Cover[2];
            for (int i = 1; i >= 0; i--) { art[i] = new Cover(this, GenIcon.NOTE, 22); art[i].square = true; art[i].setElevation(dp(14)); FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER); cl.setMargins(dp(6), dp(16), dp(6), dp(20)); room.addView(art[i], cl); } art[1].setVisibility(View.INVISIBLE);
            final LinearLayout pair = new LinearLayout(a), controls = new LinearLayout(a); controls.setOrientation(LinearLayout.VERTICAL); pair.addView(room); pair.addView(controls); col.addView(pair, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            LinearLayout names = new LinearLayout(a); names.setGravity(Gravity.CENTER_VERTICAL); LinearLayout nw = new LinearLayout(a); nw.setOrientation(LinearLayout.VERTICAL);
            final TextView title = label("", 22, TEXT, true); one(title); final TextView artist = label("", 15, SECOND, false); one(artist); artist.setPadding(0, dp(3), 0, 0); nw.addView(title); nw.addView(artist);
            names.addView(nw, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            final GenIcon fav = key(GenIcon.STAR, TEXT, v -> { MusicService.Track t = MusicService.current(); if (t != null) { toggleFavourite(t); Motion.toggleTick(v, favourite(t)); changed(); } }, null).inset(0.2f).lively(); names.addView(fav, new LinearLayout.LayoutParams(dp(48), dp(48))); controls.addView(names);
            final SeekBar bar = new SeekBar(a); bar.setMax(1000); bar.setProgressTintList(ColorStateList.valueOf(GOLD)); bar.setThumbTintList(ColorStateList.valueOf(GOLD)); bar.setProgressBackgroundTintList(ColorStateList.valueOf(0x66FFFFFF)); bar.setPadding(dp(8), 0, dp(8), 0); bar.setContentDescription(Lang.t("Place in the song", "Stelle im Titel"));
            final boolean[] dragging = {false}; LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)); sl.setMargins(-dp(8), dp(8), -dp(8), 0); controls.addView(bar, sl);
            LinearLayout times = new LinearLayout(a); final TextView at = label("0:00", 12, SECOND, false), end = label("0:00", 12, SECOND, false); end.setGravity(Gravity.END); times.addView(at, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1)); times.addView(end, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1)); controls.addView(times);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) at.setText(MusicRules.clock((long) MusicService.duration() * p / 1000)); }
                @Override public void onStartTrackingTouch(SeekBar s) { dragging[0] = true; }
                @Override public void onStopTrackingTouch(SeekBar s) { dragging[0] = false; MusicService.seek((int) ((long) MusicService.duration() * s.getProgress() / 1000)); }
            });
            LinearLayout keys = new LinearLayout(a); keys.setGravity(Gravity.CENTER); keys.setPadding(0, dp(10), 0, dp(8));
            final GenIcon mix = key(GenIcon.SHUFFLE, DIM, v -> MusicService.setShuffle(a, !MusicService.shuffle), null), prev = key(GenIcon.PREV, TEXT, v -> MusicService.send(a, MusicService.PREV), Lang.t("Previous", "Zurück")), play = key(GenIcon.PLAY, 0xFF3A2800, v -> MusicService.send(a, MusicService.TOGGLE), null), next = key(GenIcon.NEXT, TEXT, v -> MusicService.send(a, MusicService.NEXT), Lang.t("Next", "Weiter")), again = key(GenIcon.REPEAT, DIM, v -> MusicService.setRepeat(a, MusicRules.nextRepeat(MusicService.repeat)), null);
            GradientDrawable big = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFE98A, 0xFFF2C230, 0xFFD99A12}); big.setShape(GradientDrawable.OVAL); play.setBackground(touch(big)); play.setElevation(dp(8)); play.inset(0.3f).lively(); prev.inset(0.22f); next.inset(0.22f); mix.inset(0.26f).lively(); again.inset(0.26f).lively();
            GenIcon[] five = {mix, prev, play, next, again};
            for (int i = 0; i < 5; i++) { int size = five[i] == play ? dp(76) : five[i] == prev || five[i] == next ? dp(60) : dp(48); keys.addView(five[i], new LinearLayout.LayoutParams(size, size)); if (i < 4) keys.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1)); }
            controls.addView(keys);
            LinearLayout extra = new LinearLayout(a); extra.setPadding(0, dp(10), 0, 0); final LinearLayout sleep = pill(GenIcon.TIMER, "", false, v -> timer()), up = pill(GenIcon.QUEUE, "", false, v -> upNext());
            extra.addView(sleep, new LinearLayout.LayoutParams(0, dp(46), 1)); LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(0, dp(46), 1); ul.setMargins(dp(10), 0, 0, 0); extra.addView(up, ul); controls.addView(extra);
            // Update 78: held sideways the cover had shrunk to a dot. Now it stands on the left and everything else beside it, also when the phone is turned while the player is open.
            final Runnable arrange = () -> {
                boolean wide = a.getResources().getConfiguration().orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE; pair.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL); pair.setGravity(Gravity.CENTER_VERTICAL);
                room.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 2) : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1)); LinearLayout.LayoutParams rl = wide ? new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 3) : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); rl.setMargins(wide ? dp(20) : 0, 0, 0, 0); controls.setLayoutParams(rl);
            };
            arrange.run(); box.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> { if (r - l != or - ol) ui.post(arrange); });
            // The page takes on the colour of the cover and glides from one song's colour to the next.
            final java.util.function.IntConsumer paint = tone -> back.setColors(new int[]{tone, 0xFF1A1540, 0xFF0B091C}); final int[] tones = {0xFF4A3A9A, 0xFF4A3A9A}; final float[] way = {1f}; final java.util.concurrent.atomic.AtomicLong shownFor = new java.util.concurrent.atomic.AtomicLong(-1);
            final Motion.Loop glide = new Motion.Loop(box, s -> { way[0] = Math.min(1f, way[0] + s / 0.45f); paint.accept(MotionMath.mixColor(tones[0], tones[1], MotionMath.easeInOut(way[0]))); return way[0] < 1f; });
            final java.util.function.IntConsumer colour = tone -> { if (tone == tones[1]) return; tones[0] = MotionMath.mixColor(tones[0], tones[1], MotionMath.easeInOut(way[0])); tones[1] = tone; if (calm || !box.isLaidOut()) { way[0] = 1f; paint.accept(tone); } else { way[0] = 0f; glide.start(); } };
            final Runnable refresh = () -> {
                final MusicService.Track t = MusicService.current(); if (t == null || MusicService.live == null) { if (one.isShowing()) one.dismiss(); return; }
                say(title, t.title); say(artist, t.artist + " · " + t.album); say(place, (MusicService.pos + 1) + " / " + MusicService.order.length);
                final boolean plays = MusicService.playing, star = favourite(t), mixed = MusicService.shuffle; final int repeat = MusicService.repeat;
                play.set(plays ? GenIcon.PAUSE : GenIcon.PLAY); play.setContentDescription(plays ? Lang.t("Pause", "Pause") : Lang.t("Play", "Abspielen")); fav.set(star ? GenIcon.STAR_ON : GenIcon.STAR); fav.tint(star ? GOLD : TEXT); fav.setContentDescription(star ? Lang.t("Favourite, on", "Favorit, an") : Lang.t("Favourite, off", "Favorit, aus"));
                mix.tint(mixed ? GOLD : DIM); mix.lit(mixed); mix.setContentDescription(mixed ? Lang.t("Shuffle, on", "Zufall, an") : Lang.t("Shuffle, off", "Zufall, aus"));
                again.set(repeat == MusicRules.REPEAT_ONE ? GenIcon.REPEAT_ONE : GenIcon.REPEAT); again.tint(repeat == MusicRules.REPEAT_OFF ? DIM : GOLD); again.lit(repeat != MusicRules.REPEAT_OFF); again.setContentDescription(repeat == MusicRules.REPEAT_OFF ? Lang.t("Repeat, off", "Wiederholen, aus") : repeat == MusicRules.REPEAT_ALL ? Lang.t("Repeat all songs", "Alle Titel wiederholen") : Lang.t("Repeat this song", "Diesen Titel wiederholen"));
                long left = MusicService.sleepAt - System.currentTimeMillis(); boolean timed = MusicService.sleepAt > 0 && left > 0; TextView sw = (TextView) sleep.getTag(); say(sw, timed ? Math.max(1, Math.round(left / 60000f)) + Lang.t(" min left", " Min übrig") : Lang.t("Sleep timer", "Schlaf-Timer")); sw.setTextColor(timed ? GOLD : TEXT);
                say((TextView) up.getTag(), Lang.t("Up next", "Als Nächstes") + " · " + Math.max(0, MusicService.order.length - MusicService.pos - 1));
                if (shownFor.get() != t.id) {      // a new song: its cover in good size, and the page takes on the cover's colour
                    final boolean first = shownFor.getAndSet(t.id) < 0; final Bitmap have = kept(t); if (first) { if (have != null || bare.contains(key(t))) art[0].put(t, have); else art[0].await(t); if (have != null) colour.accept(tone(have)); }
                    try { pool.execute(() -> {
                        if (shownFor.get() != t.id) return; final Bitmap b = sharp(a.getApplicationContext(), t); final int tone = b == null ? SHADES[(int) Math.floorMod(t.albumId, (long) SHADES.length)][1] : tone(b);
                        ui.post(() -> { if (closed || shownFor.get() != t.id) return; if (art[0].waits) art[0].arrived(t, b); else if (b != null || art[0].shown != key(t)) turn(art, t, b); colour.accept(tone); });
                    }); } catch (RejectedExecutionException ignored) {}
                }
                int total = MusicService.duration(), now = MusicService.position(); say(end, MusicRules.clock(total));
                if (!dragging[0]) { say(at, MusicRules.clock(now)); bar.setProgress(total <= 0 ? 0 : (int) Math.min(1000, (long) now * 1000 / total)); }
            };
            final Runnable[] beat = new Runnable[1]; beat[0] = () -> { if (closed || !one.isShowing()) return; refresh.run(); ui.postDelayed(beat[0], 500); }; nowRefresh = refresh;
            one.setOnDismissListener(d -> { if (nowRefresh == refresh) nowRefresh = null; ui.removeCallbacks(beat[0]); Viewer.track(one, false); });
            Origin.page(one); one.show(); beat[0].run();
        }
        /** The next cover fades in over the one before; a sharper one over the same. */
        static void turn(Cover[] two, MusicService.Track t, Bitmap b) {
            final Cover old = two[0], next = two[1]; two[0] = next; two[1] = old; old.animate().cancel(); next.animate().cancel(); old.setAlpha(1f); next.put(t, b); next.setVisibility(View.VISIBLE); next.bringToFront();
            if (Motion.off(next.getContext()) || !old.isShown()) { next.setAlpha(1f); old.setVisibility(View.INVISIBLE); return; }
            next.setAlpha(0f); next.animate().alpha(1f).setDuration(280).withEndAction(() -> old.setVisibility(View.INVISIBLE)).start();
        }
        /** A calm, dark colour taken from a cover, for the background of the large player. */
        static int tone(Bitmap b) {
            try { int[] px = new int[144]; Bitmap.createScaledBitmap(shrink(b, 12), 12, 12, true).getPixels(px, 0, 12, 0, 0, 12, 12); float[] hsv = new float[3]; android.graphics.Color.colorToHSV(MusicRules.tone(px), hsv); hsv[1] = Math.min(0.75f, hsv[1] * 1.15f); hsv[2] = Math.max(0.28f, Math.min(0.5f, hsv[2] * 0.6f)); return android.graphics.Color.HSVToColor(hsv); }
            catch (RuntimeException | OutOfMemoryError e) { return 0xFF4A3A9A; }
        }

        /** Update 78: the sleep timer as a row to slide in. It counts from the tap on; the line below says when the music will stop. */
        void timer() {
            final int[] minutes = MusicRules.SLEEP_MINUTES; final String[] names = new String[minutes.length]; for (int i = 0; i < names.length; i++) names[i] = minutes[i] == 0 ? Lang.t("Off", "Aus") : String.valueOf(minutes[i]);
            int at = MusicRules.sleepPlace(MusicService.sleepAt == 0 ? 0 : MusicService.sleepAt - System.currentTimeMillis()); if (MusicService.sleepAt != 0 && MusicService.sleepAt == sleptUntil) for (int i = 0; i < minutes.length; i++) if (minutes[i] == slept) at = i;
            LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(20), dp(6), dp(20), 0); box.setMinimumWidth(dp(360)); TextView unit = label(Lang.t("Minutes", "Minuten"), 13, DialogStyle.SOFT, false); unit.setPadding(dp(4), 0, 0, dp(6)); box.addView(unit);
            final TextView when = label("", 14, DialogStyle.TEXT, false); when.setPadding(dp(4), dp(12), dp(4), dp(4)); when.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); final PillTabs[] row = new PillTabs[1];
            final Runnable tell = () -> {
                say(when, MusicService.sleepAt == 0 ? Lang.t("The music plays on.", "Die Musik spielt weiter.") : Lang.t("The music stops at ", "Die Musik endet um ") + android.text.format.DateFormat.getTimeFormat(a).format(new java.util.Date(MusicService.sleepAt)) + Lang.t(".", android.text.format.DateFormat.is24HourFormat(a) ? " Uhr." : "."));
                for (int i = 1; i < minutes.length; i++) row[0].getChildAt(i).setContentDescription(minutes[i] + Lang.t(" minutes", " Minuten") + (row[0].selected() == i ? Lang.t(", selected", ", ausgewählt") : ""));
            };
            row[0] = new PillTabs(a, Motion.Look.DARK, names, at, i -> { MusicService.sleep(minutes[i]); slept = minutes[i]; sleptUntil = MusicService.sleepAt; tell.run(); }); box.addView(row[0]); box.addView(when); tell.run();
            DialogStyle.builder(a).setTitle(Lang.t("Stop the music after", "Musik beenden nach")).setView(box).setPositiveButton(Lang.t("Done", "Fertig"), null).show();
        }

        /** What comes next: the running song and everything after it. Songs can be played at once or taken out, and the whole list can be saved as a playlist. */
        void upNext() {
            if (closed || !MusicService.running()) return;
            final FrameLayout box = new FrameLayout(a); final Dialog one = window(box, 0xFF0E0B22); box.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF2E2566, 0xFF1A1540, 0xFF0E0B22}));
            LinearLayout col = new LinearLayout(a); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(14), dp(8), dp(14), dp(8)); box.addView(col); final ListView lv = newList(); final List<Integer> places = new ArrayList<>(); final String[] asked = {""}; final Runnable[] refresh = new Runnable[1];
            FrameLayout top = new FrameLayout(a); View back = key(GenIcon.BACK, TEXT, v -> one.dismiss(), Lang.t("Back", "Zurück")); back.setBackground(touch(glass(dp(23)))); top.addView(back, new FrameLayout.LayoutParams(dp(46), dp(46), Gravity.START | Gravity.CENTER_VERTICAL));
            LinearLayout words = new LinearLayout(a); words.setOrientation(LinearLayout.VERTICAL); TextView name = label(Lang.t("Up next", "Als Nächstes"), 22, TEXT, true); if (Build.VERSION.SDK_INT >= 28) name.setAccessibilityHeading(true); words.addView(name); final TextView info = label("", 13, SECOND, false); one(info); words.addView(info);
            FrameLayout.LayoutParams wl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL); wl.setMargins(dp(58), 0, dp(50), 0); top.addView(words, wl);
            final SearchExpand find = search(Lang.t("Search in the queue", "Warteliste durchsuchen"), q -> { asked[0] = q; refresh[0].run(); lv.setSelection(0); }).over(name); FrameLayout.LayoutParams fl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46), Gravity.CENTER_VERTICAL); fl.setMargins(dp(54), 0, 0, 0); top.addView(find, fl); col.addView(top, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout head = new LinearLayout(a); head.setPadding(dp(14), dp(12), dp(14), dp(10)); head.setClipToPadding(false); col.setClipToPadding(false);      // reaches the edges of the screen, so the held key is never cut when it swings
            LinearLayout keep = pill(GenIcon.PLUS, Lang.t("Save as playlist", "Als Playlist speichern"), true, v -> {
                final List<MusicService.Track> now = new ArrayList<>(); for (int i = Math.max(0, MusicService.pos); i < MusicService.order.length; i++) now.add(MusicService.queue.get(MusicService.order[i]));
                if (!now.isEmpty()) askName(Lang.t("Save as playlist", "Als Playlist speichern"), "", n -> { newPlaylist(n, now); toast(Lang.t("Saved: ", "Gespeichert: ") + n + " · " + now.size()); });
            });
            final HoldButton clear = new HoldButton(a, LOOK, Lang.t("Hold to clear", "Zum Leeren halten"), Lang.t("Cleared", "Geleert"), MusicService::clearUpcoming).shape(0, 24); clear.setPadding(dp(8), 0, dp(8), 0);
            final boolean beside = wide(keep) + wide(clear) + dp(36) <= a.getResources().getDisplayMetrics().widthPixels; if (!beside) head.setOrientation(LinearLayout.VERTICAL);      // large letters: one below the other
            LinearLayout.LayoutParams kl = new LinearLayout.LayoutParams(beside ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT, dp(46), beside ? 1 : 0), cl = new LinearLayout.LayoutParams(kl); cl.weight = kl.weight; cl.setMargins(beside ? dp(8) : 0, beside ? 0 : dp(8), 0, 0); head.addView(keep, kl); head.addView(clear, cl);
            LinearLayout.LayoutParams hl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); hl.setMargins(-dp(14), 0, -dp(14), 0); col.addView(head, hl);
            final Runnable settle = () -> clear.animate().alpha(0f).setDuration(140).withEndAction(() -> { clear.again(); refresh[0].run(); clear.animate().alpha(1f).setDuration(180).start(); }).start();      // “Cleared” has been read: the key rests until songs wait again
            final BaseAdapter rows = new BaseAdapter() {
                @Override public int getCount() { return places.size(); }
                @Override public Object getItem(int i) { return i; }
                @Override public long getItemId(int i) { return i; }
                @Override public View getView(final int i, View old, ViewGroup parent) {
                    Row r = old instanceof Row ? (Row) old : new Row(Page.this); final int place = places.get(i), ahead = place - MusicService.pos; if (place >= MusicService.order.length) return r;
                    r.queued(MusicService.queue.get(MusicService.order[place]), ahead, ahead > 0 && ahead <= MusicService.nextCount, v -> { closeGap(lv, i); MusicService.removeAt(place); }); return r;
                }
            };
            FrameLayout room = new FrameLayout(a); TextView none = none(); none.setText(Lang.t("Nothing found.", "Nichts gefunden.")); room.addView(none, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); room.addView(lv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); col.addView(room, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            lv.setAdapter(rows); lv.setEmptyView(none); GalleryScreen.typed(lv, find); lv.setOnItemClickListener((p, v, position, id) -> { GalleryScreen.away(find); if (position < places.size() && places.get(position) > MusicService.pos) MusicService.jump(a, places.get(position)); });
            refresh[0] = () -> {
                if (!MusicService.running()) { if (one.isShowing()) one.dismiss(); return; } final int from = Math.max(0, MusicService.pos), all = MusicService.order.length, waiting = Math.max(0, all - from - 1); long total = 0; places.clear(); final String[] typed = MusicRules.asked(asked[0]);
                for (int i = from; i < all; i++) { MusicService.Track t = MusicService.queue.get(MusicService.order[i]); if (i > from) total += t.duration; if (typed.length == 0 || MusicRules.finds(typed, MusicRules.words(t.title, t.artist, t.album))) places.add(i); }
                say(info, waiting == 0 ? Lang.t("No song is waiting", "Es wartet kein Titel") : waiting + Lang.t(waiting == 1 ? " song waiting · " : " songs waiting · ", waiting == 1 ? " Titel wartet · " : " Titel warten · ") + MusicRules.clock(total)); if (waiting > 0 && clear.confirmed()) clear.again(); clear.setEnabled(waiting > 0 || clear.confirmed()); ui.removeCallbacks(settle); if (clear.confirmed()) ui.postDelayed(settle, 1600);
                find.setVisibility(waiting >= LONG || find.isOpen() ? View.VISIBLE : View.INVISIBLE); rows.notifyDataSetChanged();
            };
            final Runnable follow = refresh[0]; queueRefresh = follow; one.setOnKeyListener((d, code, e) -> backKey(code, e, find.isOpen(), () -> find.open(false)));
            one.setOnDismissListener(d -> { if (queueRefresh == follow) queueRefresh = null; Viewer.track(one, false); });
            Origin.page(one); one.show(); follow.run();
        }
    }

    /** What stands on one page. Every page has its own, so the one that is just leaving is not disturbed by the next. */
    private static final class Shown extends BaseAdapter {
        final Page p; final int kind; final List<MusicService.Track> songs = new ArrayList<>(); final List<Group> groups = new ArrayList<>();
        /** Where the songs stand in the opened playlist, also while a search shows only some of them. */
        final List<Integer> places = new ArrayList<>();
        Shown(Page p, int kind) { this.p = p; this.kind = kind; }
        @Override public int getCount() { return kind == SONGS ? songs.size() : groups.size(); }
        @Override public Object getItem(int i) { return i; }
        @Override public long getItemId(int i) { return i; }
        void menu(int i) { if (kind == SONGS) p.songMenu(songs.get(i), i, places.get(i)); else p.groupMenu(groups.get(i)); }
        @Override public View getView(final int i, View old, ViewGroup parent) {
            if (kind == ALBUMS) { Card c = old instanceof Card ? (Card) old : new Card(p); c.bind(groups.get(i)); return c; }
            Row r = old instanceof Row ? (Row) old : new Row(p);
            if (kind == SONGS) r.song(songs.get(i), v -> menu(i)); else { Group g = groups.get(i); r.group(g, g.stars ? GenIcon.STAR_ON : g.list != null ? GenIcon.LIST : GenIcon.PERSON, kind == ARTISTS, v -> menu(i)); } return r;
        }
    }

    /** A frame for a cover with round corners. While its picture is on the way a soft light runs over it (Update 78); a song without one shows a calm colour and a drawn sign. */
    private static final class Cover extends FrameLayout {
        static final long NONE = Long.MIN_VALUE; private static final int[] QUIET = {0xFF342D60, 0xFF342D60};
        final Page p; final ImageView picture; final GenIcon sign; final GradientDrawable shade = new GradientDrawable(); final View veil; final GenIcon state; boolean square, waits; private float round;
        /** Whose cover belongs here now. The reading threads look at it too: a cover nobody waits for is not read. */
        volatile long shown = NONE;
        Cover(Page p, int kind, float round) {
            super(p.a); this.p = p; this.round = round; shade.setOrientation(GradientDrawable.Orientation.TL_BR); shade.setColors(SHADES[0]); shade.setCornerRadius(p.dp(round)); setBackground(shade); setClipToOutline(true);
            sign = new GenIcon(p.a, kind, 0xCCFFFFFF).inset(0.28f); addView(sign, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            picture = new ImageView(p.a); picture.setScaleType(ImageView.ScaleType.CENTER_CROP); addView(picture, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            veil = new View(p.a); veil.setBackgroundColor(0x99000000); veil.setVisibility(GONE); addView(veil, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            state = new GenIcon(p.a, GenIcon.PLAY, GOLD).inset(0.3f).lively(); state.setVisibility(GONE); addView(state, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        @Override protected void onMeasure(int w, int h) {
            if (!square) { super.onMeasure(w, h); return; }
            int side = MeasureSpec.getSize(w); if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED) side = Math.min(side, MeasureSpec.getSize(h));
            int exact = MeasureSpec.makeMeasureSpec(Math.max(0, side), MeasureSpec.EXACTLY); super.onMeasure(exact, exact);
        }
        void round(float dp) { if (round != dp) { round = dp; shade.setCornerRadius(p.dp(dp)); } }

        /** Shows the cover of this song: at once when it is in the memory, otherwise as soon as it is read. */
        void show(final MusicService.Track t) {
            if (t == null) { put(null, null); return; } final long key = p.key(t); if (key == shown) return;      // it is here already or on its way
            final Bitmap have = p.covers.get(Page.slot(key, square)); if (have != null || p.bare.contains(key)) { put(t, have); return; }
            final Bitmap rough = square ? p.kept(t) : null; if (rough != null) put(t, rough); else await(t);      // the small one from the list stands in until the large one is there
            p.small.ask(p.frame.getDrawingTime(), () -> key == shown, () -> { final Bitmap b = p.cover(t, key, square); p.ui.post(() -> { if (!p.closed && key == shown) arrived(t, b); }); });
        }
        /** Stands here at once and without any movement: a cover, or the colour and the sign of a song that has none. */
        void put(MusicService.Track t, Bitmap b) { shown = t == null ? NONE : p.key(t); waits = false; rest(); picture.setImageBitmap(b); plain(t, b == null); }
        /** The place is empty and waits for its cover. */
        void await(MusicService.Track t) { shown = p.key(t); rest(); plain(t, false); Shimmer.wait(picture, WAIT, round); waits = true; }
        /** The cover is there and uncovers itself, or there is none: then the light goes out over the colour of the song. */
        void arrived(MusicService.Track t, Bitmap b) {
            final boolean soft = waits && isShown() && !Motion.off(getContext()); if (b == null && !waits) return; waits = false;
            if (b != null) { if (soft) Shimmer.show(picture, b); else picture.setImageBitmap(b); return; } plain(t, true);
            if (soft) picture.animate().alpha(0f).setDuration(220).withEndAction(() -> { picture.setImageDrawable(null); picture.setAlpha(1f); }).start(); else picture.setImageDrawable(null);
        }
        private void rest() { picture.animate().cancel(); picture.setAlpha(1f); }
        private void plain(MusicService.Track t, boolean bare) { sign.setVisibility(bare ? VISIBLE : GONE); shade.setColors(!bare ? QUIET : SHADES[t == null ? 0 : (int) Math.floorMod(t.albumId, (long) SHADES.length)]); }
        /** Lays a dark veil with a play or pause sign over the cover of the running song. */
        void running(boolean on, boolean playing) { veil.setVisibility(on ? VISIBLE : GONE); state.setVisibility(on ? VISIBLE : GONE); if (on) state.set(playing ? GenIcon.PAUSE : GenIcon.PLAY); }
    }

    /** One line of a list: cover, title, a second line, and a key at the end. */
    private static final class Row extends LinearLayout {
        /** Height of a line and side of its cover in dp; the placeholders have the same. */
        static final int HIGH = 66, ART = 52;
        final Page p; final Cover art; final TextView title, second, tag; final GenIcon end; final GradientDrawable glow; private boolean now;
        Row(Page p) {
            super(p.a); this.p = p; setGravity(Gravity.CENTER_VERTICAL); setPadding(p.dp(6), p.dp(7), 0, p.dp(7)); setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS); setMinimumHeight(p.dp(HIGH));
            glow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0x33FFD75A, 0x0AFFD75A}); glow.setCornerRadius(p.dp(14));
            art = new Cover(p, GenIcon.NOTE, 10); addView(art, new LinearLayout.LayoutParams(p.dp(ART), p.dp(ART)));
            LinearLayout words = new LinearLayout(p.a); words.setOrientation(VERTICAL); words.setPadding(p.dp(14), 0, p.dp(6), 0);
            LinearLayout first = new LinearLayout(p.a); first.setGravity(Gravity.CENTER_VERTICAL); title = p.label("", 16, TEXT, false); p.one(title); first.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            tag = p.label("", 10, INK, true); tag.setPadding(p.dp(7), p.dp(1), p.dp(7), p.dp(1)); GradientDrawable chip = new GradientDrawable(); chip.setColor(GOLD); chip.setCornerRadius(p.dp(9)); tag.setBackground(chip); tag.setVisibility(GONE); LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); tl.setMargins(p.dp(8), 0, 0, 0); first.addView(tag, tl);
            second = p.label("", 13, SECOND, false); p.one(second); second.setPadding(0, p.dp(2), 0, 0); words.addView(first); words.addView(second);
            addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            end = p.key(GenIcon.MORE, SECOND, null, null).inset(0.3f); addView(end, new LinearLayout.LayoutParams(p.dp(46), p.dp(52)));
        }
        private void base(String name, String line, boolean now, int endKind, View.OnClickListener tap, String says) {
            title.setText(name); title.setTextColor(now ? GOLD : TEXT); title.setTypeface(now ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT); second.setText(line); setBackground(now ? glow : null); this.now = now;
            end.set(endKind); end.setVisibility(tap == null ? INVISIBLE : VISIBLE); end.setOnClickListener(tap); end.setClickable(tap != null); end.setContentDescription(says); tag.setVisibility(GONE);
        }
        void song(MusicService.Track t, View.OnClickListener more) {
            boolean now = MusicService.running() && MusicService.current().id == t.id;
            base(t.title, t.artist + " · " + MusicRules.clock(t.duration) + (p.favourite(t) ? "  ★" : ""), now, GenIcon.MORE, more, Lang.t("More", "Mehr")); art.sign.set(GenIcon.NOTE); art.round(10); art.show(t); art.running(now, MusicService.playing);
        }
        void group(Group g, int sign, boolean circle, View.OnClickListener more) { int n = g.songs.size(); base(g.name, n + Lang.t(n == 1 ? " song" : " songs", " Titel"), false, GenIcon.MORE, more, Lang.t("More", "Mehr")); art.sign.set(sign); art.round(circle ? 26 : 10); art.show(n == 0 ? null : g.songs.get(0)); art.running(false, false); }
        void queued(MusicService.Track t, int ahead, boolean chosen, View.OnClickListener remove) {
            base(t.title, t.artist + " · " + MusicRules.clock(t.duration), ahead == 0, GenIcon.CLOSE, ahead == 0 ? null : remove, Lang.t("Remove", "Entfernen")); art.sign.set(GenIcon.NOTE); art.round(10); art.show(t); art.running(ahead == 0, MusicService.playing);
            if (chosen) { tag.setText(Lang.t("NEXT", "NÄCHSTER")); tag.setVisibility(VISIBLE); }
        }
        /** TalkBack also hears what only a colour or a sign shows: the song that plays, and a favourite. */
        @Override public CharSequence getContentDescription() { return title.length() == 0 ? null : title.getText() + ", " + second.getText().toString().replace("  ★", Lang.t(", favourite", ", Favorit")) + (!now ? "" : MusicService.playing ? Lang.t(", plays now", ", läuft gerade") : Lang.t(", paused", ", angehalten")); }
    }

    /** One album in the grid: a large square cover with the name and the artist below. */
    private static final class Card extends LinearLayout {
        final Cover art; final TextView name, line;
        Card(Page p) {
            super(p.a); setOrientation(VERTICAL); art = new Cover(p, GenIcon.DISC, 16); art.square = true; art.setElevation(p.dp(4)); addView(art, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            name = p.label("", 15, TEXT, true); p.one(name); name.setPadding(p.dp(4), p.dp(8), p.dp(4), 0); line = p.label("", 12, SECOND, false); p.one(line); line.setPadding(p.dp(4), p.dp(1), p.dp(4), 0); addView(name); addView(line);
        }
        /** How high the two lines below a cover are, for the placeholders. */
        static int words(Page p) { Card c = new Card(p); c.name.setText("A"); c.line.setText("A"); int side = p.dp(100); c.measure(View.MeasureSpec.makeMeasureSpec(side, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED); return c.getMeasuredHeight() - side; }
        void bind(Group g) { name.setText(g.name); line.setText(g.songs.get(0).artist + " · " + g.songs.size()); art.show(g.songs.get(0)); }
    }
}
