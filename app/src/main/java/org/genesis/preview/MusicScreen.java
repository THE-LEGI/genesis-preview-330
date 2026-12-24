package org.genesis.preview;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.LruCache;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Update 68: a music player inside Gen for the sound files on the phone: songs, albums, artists, favourites, search,
 * and a player with shuffle, repeat, a sleep timer and the list of what comes next. The music itself runs in MusicService.
 */
final class MusicScreen {
    private MusicScreen() {}
    static final int PERMISSION = 3702;
    private static final int SONGS = 0, ALBUMS = 1, ARTISTS = 2, FAVOURITES = 3;
    private static final int TEXT = 0xFFEDEAF7, SECOND = 0xFFB9B0EE, ACCENT = 0xFFB39DFF, INK = 0xFF1D1546, GOLD = 0xFFFFD75A;
    private static Page live;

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
        if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF120F2A)); w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); }
        Viewer.immerse(w); Viewer.track(dialog, true);
        MusicService.watchers.add(p.watcher);
        dialog.setOnDismissListener(d -> { p.closed = true; if (live == p) live = null; MusicService.watchers.remove(p.watcher); p.pool.shutdownNow(); p.covers.evictAll(); Viewer.track(dialog, false); });
        // The back key leads from an album or an artist to the list first, and only from there out. The music keeps playing.
        dialog.setOnKeyListener((d, code, e) -> {
            if (code != android.view.KeyEvent.KEYCODE_BACK || p.group == null) return false;
            if (e.getAction() == android.view.KeyEvent.ACTION_UP && !e.isCanceled()) { p.group = null; p.show(); }
            return true;
        });
        dialog.show(); p.start();
    }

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
        final Activity a; final Dialog dialog; final FrameLayout frame; final Handler ui = new Handler(Looper.getMainLooper());
        final ExecutorService pool = Executors.newFixedThreadPool(2); final LruCache<Long, Bitmap> covers = new LruCache<>(120); final Set<Long> bare = new HashSet<>();
        final List<MusicService.Track> all = new ArrayList<>(); final Set<String> favourites = new HashSet<>();
        int tab = SONGS; String group, query = ""; boolean closed, loaded;
        LinearLayout root, mini; FrameLayout body; TextView count, miniTitle, miniArtist, miniPlay; ImageView miniArt; EditText search; final TextView[] tabs = new TextView[4];
        BaseAdapter adapter; Runnable nowRefresh;
        final Runnable watcher = () -> { if (closed) return; mini(); if (adapter != null) adapter.notifyDataSetChanged(); if (nowRefresh != null) nowRefresh.run(); };

        Page(Activity a, Dialog dialog) {
            this.a = a; this.dialog = dialog; frame = new FrameLayout(a);
            frame.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF3A2F7A, 0xFF241D52, 0xFF120F2A}));
            favourites.addAll(MusicService.prefs(a).getStringSet("favourites", new HashSet<String>()));
            root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(10), dp(10), dp(10), dp(6)); frame.addView(root);
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout words = new LinearLayout(a); words.setOrientation(LinearLayout.VERTICAL); words.addView(label("🎵  " + Lang.t("Music", "Musik"), 22, TEXT, true)); count = label("", 13, SECOND, false); words.addView(count);
            top.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView close = chip("✕", v -> dialog.dismiss()); close.setContentDescription(Lang.t("Close", "Schließen")); top.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48))); root.addView(top);
            search = new EditText(a); search.setSingleLine(true); search.setHint("🔎  " + Lang.t("Search title, artist or album", "Titel, Interpret oder Album suchen")); search.setHintTextColor(0x99B9B0EE); search.setTextColor(TEXT); search.setTextSize(15); search.setBackground(glass(dp(22))); search.setPadding(dp(16), 0, dp(16), 0);
            search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH); search.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            search.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
                @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
                @Override public void afterTextChanged(android.text.Editable s) { String now = s.toString(); if (!now.equals(query)) { query = now; show(); } }
            });
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)); sp.setMargins(dp(3), dp(10), dp(3), 0); root.addView(search, sp);
            LinearLayout row = new LinearLayout(a); row.setPadding(0, dp(8), 0, dp(8));
            String[] names = {Lang.t("Songs", "Titel"), Lang.t("Albums", "Alben"), Lang.t("Artists", "Interpreten"), "★ " + Lang.t("Favourites", "Favoriten")};
            for (int i = 0; i < 4; i++) { final int index = i; tabs[i] = chip(names[i], v -> { tab = index; group = null; show(); }); tabs[i].setTextSize(13); tabs[i].setPadding(dp(4), 0, dp(4), 0); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), i == 3 ? 1.35f : 1); lp.setMargins(dp(3), 0, dp(3), 0); row.addView(tabs[i], lp); }
            root.addView(row);
            body = new FrameLayout(a); root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            // The small player at the bottom: what is playing, play or pause, next. A tap opens the large player.
            mini = new LinearLayout(a); mini.setGravity(Gravity.CENTER_VERTICAL); mini.setBackground(glass(dp(18))); mini.setPadding(dp(8), dp(6), dp(6), dp(6)); mini.setVisibility(View.GONE);
            miniArt = new ImageView(a); miniArt.setScaleType(ImageView.ScaleType.CENTER_CROP); round(miniArt, dp(8)); mini.addView(miniArt, new LinearLayout.LayoutParams(dp(46), dp(46)));
            LinearLayout mw = new LinearLayout(a); mw.setOrientation(LinearLayout.VERTICAL); mw.setPadding(dp(10), 0, dp(6), 0); miniTitle = label("", 15, TEXT, true); miniTitle.setSingleLine(true); miniTitle.setEllipsize(android.text.TextUtils.TruncateAt.END); miniArtist = label("", 12, SECOND, false); miniArtist.setSingleLine(true); miniArtist.setEllipsize(android.text.TextUtils.TruncateAt.END); mw.addView(miniTitle); mw.addView(miniArtist);
            mini.addView(mw, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            miniPlay = key("▶", 22, v -> MusicService.send(a, MusicService.TOGGLE)); mini.addView(miniPlay, new LinearLayout.LayoutParams(dp(50), dp(50)));
            TextView next = key("⏭", 20, v -> MusicService.send(a, MusicService.NEXT)); next.setContentDescription(Lang.t("Next", "Weiter")); mini.addView(next, new LinearLayout.LayoutParams(dp(50), dp(50)));
            mini.setOnClickListener(v -> nowPlaying());
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); ml.setMargins(0, dp(6), 0, 0); root.addView(mini, ml);
        }

        int dp(float n) { return Math.round(n * a.getResources().getDisplayMetrics().density); }
        TextView label(String text, float size, int colour, boolean bold) { TextView t = new TextView(a); t.setText(text); t.setTextSize(size); t.setTextColor(colour); if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t; }
        GradientDrawable glass(float radius) { GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x2BFFFFFF, 0x0FFFFFFF}); d.setCornerRadius(radius); d.setStroke(Math.max(1, dp(1)), 0x2EFFFFFF); return d; }
        void round(View v, final float radius) { v.setClipToOutline(true); GradientDrawable d = new GradientDrawable(); d.setColor(0x33000000); d.setCornerRadius(radius); v.setBackground(d); }
        void paint(TextView t, boolean chosen) {
            if (chosen) { GradientDrawable on = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFCDBFFF, 0xFF9C85FF}); on.setCornerRadius(dp(24)); t.setBackground(on); t.setTextColor(INK); }
            else { t.setBackground(glass(dp(24))); t.setTextColor(0xFFD9D2FF); }
        }
        TextView chip(String text, View.OnClickListener tap) { TextView t = label(text, 15, ACCENT, true); t.setGravity(Gravity.CENTER); t.setSingleLine(true); t.setMinHeight(dp(44)); t.setPadding(dp(12), 0, dp(12), 0); t.setOnClickListener(tap); paint(t, false); return t; }
        /** A round key without a frame, for play, next and the like. */
        TextView key(String sign, float size, View.OnClickListener tap) { TextView t = label(sign, size, TEXT, false); t.setGravity(Gravity.CENTER); t.setOnClickListener(tap); return t; }
        void toast(String text) { try { android.widget.Toast.makeText(a, text, android.widget.Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {} }
        boolean favourite(MusicService.Track t) { return favourites.contains(String.valueOf(t.id)); }
        void toggleFavourite(MusicService.Track t) { String k = String.valueOf(t.id); if (!favourites.remove(k)) favourites.add(k); MusicService.prefs(a).edit().putStringSet("favourites", new HashSet<>(favourites)).apply(); }

        void start() {
            if (closed) return;
            if (!allowed(a)) { explain(); return; }
            body.removeAllViews(); TextView wait = label(Lang.t("Reading your music…", "Lese deine Musik…"), 15, SECOND, false); wait.setGravity(Gravity.CENTER); body.addView(wait);
            final Context app = a.getApplicationContext();
            pool.execute(() -> { final List<MusicService.Track> found = read(app); ui.post(() -> { if (closed) return; all.clear(); all.addAll(found); loaded = true; show(); mini(); }); });
        }

        void explain() {
            body.removeAllViews(); LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setGravity(Gravity.CENTER); box.setPadding(dp(18), 0, dp(18), 0);
            TextView why = label(Lang.t("To play your music, Gen needs Android's permission to read the sound files on the phone.\n\nShe only plays them. She does not copy, change, delete or send them.", "Um deine Musik zu spielen, braucht Gen von Android die Erlaubnis, die Tondateien auf dem Handy zu lesen.\n\nSie spielt sie nur ab. Sie kopiert, ändert, löscht und sendet sie nicht."), 15, TEXT, false); why.setGravity(Gravity.CENTER); why.setLineSpacing(0, 1.2f); box.addView(why);
            TextView allow = chip(Lang.t("Allow", "Erlauben"), v -> { try { a.requestPermissions(wanted(), PERMISSION); } catch (RuntimeException e) { toast(Lang.t("Android did not open the question.", "Android hat die Frage nicht geöffnet.")); } });
            GradientDrawable gold = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFE98A, 0xFFF2C230, 0xFFD99A12}); gold.setCornerRadius(dp(28)); allow.setBackground(gold); allow.setTextColor(0xFF3A2800); allow.setMinWidth(dp(180));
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
            java.util.Collections.sort(out, (x, y) -> x.title.compareToIgnoreCase(y.title)); return out;
        }

        void mini() {
            MusicService.Track t = MusicService.current(); boolean on = t != null && MusicService.live != null;
            mini.setVisibility(on ? View.VISIBLE : View.GONE); if (!on) return;
            miniTitle.setText(t.title); miniArtist.setText(t.artist); miniPlay.setText(MusicService.playing ? "⏸" : "▶"); miniPlay.setContentDescription(MusicService.playing ? Lang.t("Pause", "Pause") : Lang.t("Play", "Abspielen")); cover(miniArt, t);
        }

        /** Puts the cover of a song into a picture frame; read in the background the first time. */
        void cover(final ImageView into, final MusicService.Track t) {
            into.setTag(t.albumId); Bitmap have = covers.get(t.albumId); into.setImageBitmap(have);
            if (have != null || bare.contains(t.albumId) || closed) return;
            try { pool.execute(() -> { final Bitmap b = MusicService.art(a.getApplicationContext(), t, 256); ui.post(() -> { if (closed) return; if (b == null) { bare.add(t.albumId); return; } covers.put(t.albumId, b); if (Long.valueOf(t.albumId).equals(into.getTag())) into.setImageBitmap(b); }); }); } catch (java.util.concurrent.RejectedExecutionException ignored) {}
        }

        /** Builds what the chosen tab shows. */
        void show() {
            if (closed || !loaded) return;
            for (int i = 0; i < 4; i++) paint(tabs[i], i == tab);
            body.removeAllViews(); adapter = null;
            final boolean groups = (tab == ALBUMS || tab == ARTISTS) && group == null;
            final List<MusicService.Track> songs = new ArrayList<>();
            for (MusicService.Track t : all) {
                if (!MusicRules.matches(query, t.title, t.artist, t.album)) continue;
                if (tab == FAVOURITES && !favourite(t)) continue;
                if (group != null && !group.equals(tab == ALBUMS ? t.album : t.artist)) continue;
                songs.add(t);
            }
            LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); ListView list = new ListView(a); list.setDivider(null); list.setSelector(new android.graphics.drawable.ColorDrawable(0)); list.setClipToPadding(false); list.setPadding(0, 0, 0, dp(10));
            if (groups) {
                final TreeMap<String, List<MusicService.Track>> map = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
                for (MusicService.Track t : songs) { String name = tab == ALBUMS ? t.album : t.artist; List<MusicService.Track> g = map.get(name); if (g == null) { g = new ArrayList<>(); map.put(name, g); } g.add(t); }
                final List<String> names = new ArrayList<>(map.keySet());
                count.setText(names.size() + (tab == ALBUMS ? Lang.t(" albums", " Alben") : Lang.t(" artists", " Interpreten")));
                if (names.isEmpty()) { none(); return; }
                adapter = new BaseAdapter() {
                    @Override public int getCount() { return names.size(); }
                    @Override public Object getItem(int i) { return names.get(i); }
                    @Override public long getItemId(int i) { return i; }
                    @Override public View getView(int i, View old, ViewGroup parent) { Row r = old instanceof Row ? (Row) old : new Row(Page.this); List<MusicService.Track> g = map.get(names.get(i)); r.group(g.get(0), names.get(i), g.size() + Lang.t(g.size() == 1 ? " song" : " songs", " Titel") + (tab == ALBUMS ? " · " + g.get(0).artist : "")); return r; }
                };
                list.setAdapter(adapter); list.setOnItemClickListener((p, v, position, id) -> { group = names.get(position); show(); });
            } else {
                long total = 0; for (MusicService.Track t : songs) total += t.duration;
                count.setText((group == null ? "" : group + " · ") + songs.size() + Lang.t(songs.size() == 1 ? " song · " : " songs · ", " Titel · ") + MusicRules.clock(total));
                if (songs.isEmpty()) { if (group != null) { group = null; show(); return; } none(); return; }
                LinearLayout head = new LinearLayout(a); head.setPadding(dp(3), 0, dp(3), dp(8));
                if (group != null) { TextView back = chip("←  " + (tab == ALBUMS ? Lang.t("Albums", "Alben") : Lang.t("Artists", "Interpreten")), v -> { group = null; show(); }); LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)); bl.setMargins(0, 0, dp(8), 0); head.addView(back, bl); }
                TextView play = chip("▶  " + Lang.t("Play all", "Alle spielen"), v -> { MusicService.setShuffle(a, false); MusicService.start(a, songs, 0); }); head.addView(play, new LinearLayout.LayoutParams(0, dp(44), 1));
                TextView mix = chip("🔀  " + Lang.t("Shuffle", "Zufall"), v -> { MusicService.setShuffle(a, true); MusicService.start(a, songs, new java.util.Random().nextInt(songs.size())); }); LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(0, dp(44), 1); xl.setMargins(dp(8), 0, 0, 0); head.addView(mix, xl);
                box.addView(head);
                adapter = new BaseAdapter() {
                    @Override public int getCount() { return songs.size(); }
                    @Override public Object getItem(int i) { return songs.get(i); }
                    @Override public long getItemId(int i) { return songs.get(i).id; }
                    @Override public View getView(int i, View old, ViewGroup parent) { Row r = old instanceof Row ? (Row) old : new Row(Page.this); r.song(songs.get(i)); return r; }
                };
                list.setAdapter(adapter); list.setOnItemClickListener((p, v, position, id) -> MusicService.start(a, songs, position));
            }
            box.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1)); body.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        void none() {
            String text = all.isEmpty() ? Lang.t("I found no music files on this phone.\n\nPut MP3, FLAC, M4A or OGG files into the Music folder of the phone or the SD card.", "Ich habe auf diesem Handy keine Musikdateien gefunden.\n\nLege MP3-, FLAC-, M4A- oder OGG-Dateien in den Ordner Music auf dem Handy oder der SD-Karte.")
                : tab == FAVOURITES && query.trim().isEmpty() ? Lang.t("No favourites yet. Tap the ☆ beside a song.", "Noch keine Favoriten. Tippe auf das ☆ neben einem Titel.") : Lang.t("Nothing found.", "Nichts gefunden.");
            TextView none = label(text, 15, SECOND, false); none.setGravity(Gravity.CENTER); none.setPadding(dp(18), 0, dp(18), 0); body.addView(none);
        }

        /** The large player: cover, title, time bar, the keys, and favourite, sleep timer and what comes next. */
        void nowPlaying() {
            if (closed || MusicService.current() == null) return;
            final Dialog one = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); final FrameLayout box = new FrameLayout(a);
            box.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF4A3A9A, 0xFF241D52, 0xFF0E0B22}));
            LinearLayout col = new LinearLayout(a); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(18), dp(10), dp(18), dp(14)); box.addView(col);
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); TextView down = chip("←", v -> one.dismiss()); down.setContentDescription(Lang.t("Back", "Zurück")); top.addView(down, new LinearLayout.LayoutParams(dp(48), dp(44)));
            final TextView place = label("", 13, SECOND, false); place.setGravity(Gravity.CENTER); top.addView(place, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView stop = chip("⏹", v -> { MusicService.send(a, MusicService.STOP); one.dismiss(); }); stop.setContentDescription(Lang.t("Stop the music", "Musik beenden")); top.addView(stop, new LinearLayout.LayoutParams(dp(48), dp(44))); col.addView(top);
            FrameLayout artBox = new FrameLayout(a); final TextView note = label("🎵", 96, 0x66FFFFFF, false); note.setGravity(Gravity.CENTER); artBox.addView(note, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            final ImageView art = new ImageView(a); art.setScaleType(ImageView.ScaleType.FIT_CENTER); artBox.addView(art, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            LinearLayout.LayoutParams al = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1); al.setMargins(0, dp(14), 0, dp(14)); col.addView(artBox, al);
            final TextView title = label("", 21, TEXT, true); title.setGravity(Gravity.CENTER); title.setMaxLines(2); title.setEllipsize(android.text.TextUtils.TruncateAt.END); col.addView(title);
            final TextView artist = label("", 15, SECOND, false); artist.setGravity(Gravity.CENTER); artist.setSingleLine(true); artist.setEllipsize(android.text.TextUtils.TruncateAt.END); artist.setPadding(0, dp(4), 0, dp(10)); col.addView(artist);
            final SeekBar bar = new SeekBar(a); bar.setMax(1000); final boolean[] dragging = {false}; col.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)));
            LinearLayout times = new LinearLayout(a); final TextView at = label("0:00", 12, SECOND, false), end = label("0:00", 12, SECOND, false); end.setGravity(Gravity.END); times.setPadding(dp(14), 0, dp(14), 0); times.addView(at, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1)); times.addView(end, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1)); col.addView(times);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) at.setText(MusicRules.clock((long) MusicService.duration() * p / 1000)); }
                @Override public void onStartTrackingTouch(SeekBar s) { dragging[0] = true; }
                @Override public void onStopTrackingTouch(SeekBar s) { dragging[0] = false; MusicService.seek((int) ((long) MusicService.duration() * s.getProgress() / 1000)); }
            });
            LinearLayout keys = new LinearLayout(a); keys.setGravity(Gravity.CENTER); keys.setPadding(0, dp(6), 0, dp(6));
            final TextView mix = key("🔀", 20, v -> MusicService.setShuffle(a, !MusicService.shuffle)), prev = key("⏮", 28, v -> MusicService.send(a, MusicService.PREV)), play = key("▶", 34, v -> MusicService.send(a, MusicService.TOGGLE)), next = key("⏭", 28, v -> MusicService.send(a, MusicService.NEXT)), again = key("🔁", 20, v -> MusicService.setRepeat(a, MusicRules.nextRepeat(MusicService.repeat)));
            prev.setContentDescription(Lang.t("Previous", "Zurück")); next.setContentDescription(Lang.t("Next", "Weiter")); mix.setContentDescription(Lang.t("Shuffle", "Zufall")); again.setContentDescription(Lang.t("Repeat", "Wiederholen"));
            GradientDrawable big = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFE98A, 0xFFF2C230, 0xFFD99A12}); big.setShape(GradientDrawable.OVAL); play.setBackground(big); play.setTextColor(0xFF3A2800);
            for (TextView t : new TextView[]{mix, prev, play, next, again}) { int size = t == play ? dp(76) : dp(56); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(size, size); lp.setMargins(dp(5), 0, dp(5), 0); keys.addView(t, lp); }
            col.addView(keys);
            LinearLayout extra = new LinearLayout(a); extra.setPadding(0, dp(8), 0, 0);
            final TextView fav = chip("", v -> { MusicService.Track t = MusicService.current(); if (t != null) { toggleFavourite(t); watcher.run(); if (tab == FAVOURITES) show(); } });
            final TextView sleep = chip("", v -> {
                String[] names = new String[MusicRules.SLEEP_MINUTES.length]; for (int i = 0; i < names.length; i++) names[i] = MusicRules.SLEEP_MINUTES[i] == 0 ? Lang.t("Off", "Aus") : MusicRules.SLEEP_MINUTES[i] + Lang.t(" minutes", " Minuten");
                DialogStyle.builder(a).setTitle(Lang.t("Stop the music after", "Musik beenden nach")).setItems(names, (d, i) -> MusicService.sleep(MusicRules.SLEEP_MINUTES[i])).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).show();
            });
            final TextView up = chip("☰  " + Lang.t("Up next", "Als Nächstes"), v -> {
                final int from = MusicService.pos, n = Math.min(60, MusicService.order.length - from); if (n <= 0) return; String[] names = new String[n];
                for (int i = 0; i < n; i++) { MusicService.Track t = MusicService.queue.get(MusicService.order[from + i]); names[i] = (i == 0 ? "▶  " : (i + 1) + ".  ") + t.title + " · " + t.artist; }
                DialogStyle.builder(a).setTitle(Lang.t("Up next", "Als Nächstes")).setItems(names, (d, i) -> { if (i > 0) MusicService.jump(a, from + i); }).setNegativeButton(Lang.t("Close", "Schließen"), null).show();
            });
            for (TextView t : new TextView[]{fav, sleep, up}) { t.setTextSize(13); t.setPadding(dp(4), 0, dp(4), 0); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(46), 1); lp.setMargins(dp(3), 0, dp(3), 0); extra.addView(t, lp); }
            col.addView(extra);
            final long[] shownFor = {-1};
            final Runnable refresh = () -> {
                MusicService.Track t = MusicService.current(); if (t == null || MusicService.live == null) { if (one.isShowing()) one.dismiss(); return; }
                title.setText(t.title); artist.setText(t.artist + " · " + t.album); place.setText((MusicService.pos + 1) + " / " + MusicService.order.length);
                play.setText(MusicService.playing ? "⏸" : "▶"); play.setContentDescription(MusicService.playing ? Lang.t("Pause", "Pause") : Lang.t("Play", "Abspielen"));
                mix.setAlpha(MusicService.shuffle ? 1f : 0.4f); again.setText(MusicService.repeat == MusicRules.REPEAT_ONE ? "🔂" : "🔁"); again.setAlpha(MusicService.repeat == MusicRules.REPEAT_OFF ? 0.4f : 1f);
                fav.setText(favourite(t) ? "★  " + Lang.t("Favourite", "Favorit") : "☆  " + Lang.t("Favourite", "Favorit")); fav.setTextColor(favourite(t) ? GOLD : 0xFFD9D2FF);
                long left = MusicService.sleepAt - System.currentTimeMillis(); sleep.setText("⏲  " + (MusicService.sleepAt > 0 && left > 0 ? Math.max(1, Math.round(left / 60000f)) + Lang.t(" min", " Min") : Lang.t("Sleep timer", "Schlaf-Timer"))); sleep.setTextColor(MusicService.sleepAt > 0 && left > 0 ? GOLD : 0xFFD9D2FF);
                if (shownFor[0] != t.id) {      // a new song: its cover in good size
                    shownFor[0] = t.id; art.setImageBitmap(covers.get(t.albumId)); final long mine = t.id; final MusicService.Track song = t;
                    try { pool.execute(() -> { final Bitmap b = MusicService.art(a.getApplicationContext(), song, 1024); ui.post(() -> { if (!closed && shownFor[0] == mine) { art.setImageBitmap(b); note.setVisibility(b == null ? View.VISIBLE : View.INVISIBLE); } }); }); } catch (java.util.concurrent.RejectedExecutionException ignored) {}
                }
                int total = MusicService.duration(), now = MusicService.position(); end.setText(MusicRules.clock(total));
                if (!dragging[0]) { at.setText(MusicRules.clock(now)); bar.setProgress(total <= 0 ? 0 : (int) Math.min(1000, (long) now * 1000 / total)); }
            };
            final Runnable[] tick = new Runnable[1]; tick[0] = () -> { if (closed || !one.isShowing()) return; refresh.run(); ui.postDelayed(tick[0], 500); };
            one.setContentView(box); insets(box);
            Window w = one.getWindow(); if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF0E0B22)); }
            Viewer.immerse(w); Viewer.track(one, true); nowRefresh = refresh;
            one.setOnDismissListener(d -> { if (nowRefresh == refresh) nowRefresh = null; ui.removeCallbacks(tick[0]); Viewer.track(one, false); });
            one.show(); tick[0].run();
        }
    }

    /** One line of the list: cover, title, a second line, and for songs the star. */
    private static final class Row extends LinearLayout {
        final Page p; final ImageView art; final TextView title, second, star; MusicService.Track track;
        Row(Page p) {
            super(p.a); this.p = p; setGravity(Gravity.CENTER_VERTICAL); setPadding(p.dp(6), p.dp(6), p.dp(2), p.dp(6)); setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
            FrameLayout frame = new FrameLayout(p.a); TextView note = p.label("🎵", 20, 0x88FFFFFF, false); note.setGravity(Gravity.CENTER); frame.addView(note, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            art = new ImageView(p.a); art.setScaleType(ImageView.ScaleType.CENTER_CROP); frame.addView(art, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)); p.round(frame, p.dp(8)); addView(frame, new LinearLayout.LayoutParams(p.dp(50), p.dp(50)));
            LinearLayout words = new LinearLayout(p.a); words.setOrientation(VERTICAL); words.setPadding(p.dp(12), 0, p.dp(6), 0);
            title = p.label("", 15, TEXT, false); title.setSingleLine(true); title.setEllipsize(android.text.TextUtils.TruncateAt.END); second = p.label("", 12, SECOND, false); second.setSingleLine(true); second.setEllipsize(android.text.TextUtils.TruncateAt.END); words.addView(title); words.addView(second);
            addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            star = p.label("☆", 22, SECOND, false); star.setGravity(Gravity.CENTER); star.setOnClickListener(v -> { if (track != null) { p.toggleFavourite(track); if (p.tab == FAVOURITES) p.show(); else p.watcher.run(); } });
            addView(star, new LinearLayout.LayoutParams(p.dp(48), p.dp(48)));
        }
        void song(MusicService.Track t) {
            track = t; boolean now = MusicService.live != null && MusicService.current() != null && MusicService.current().id == t.id;
            title.setText((now ? (MusicService.playing ? "▶  " : "⏸  ") : "") + t.title); title.setTextColor(now ? GOLD : TEXT); title.setTypeface(now ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            second.setText(t.artist + " · " + MusicRules.clock(t.duration)); star.setVisibility(VISIBLE); boolean fav = p.favourite(t); star.setText(fav ? "★" : "☆"); star.setTextColor(fav ? GOLD : SECOND);
            star.setContentDescription(Lang.t("Favourite", "Favorit")); p.cover(art, t);
        }
        void group(MusicService.Track first, String name, String line) { track = null; title.setText(name); title.setTextColor(TEXT); title.setTypeface(Typeface.DEFAULT); second.setText(line); star.setVisibility(GONE); p.cover(art, first); }
    }
}
