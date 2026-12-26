package org.genesis.preview;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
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
import android.widget.GridView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * A music player inside Gen for the sound files on the phone (Update 68). Update 69: a calmer look with drawn signs instead of emoji,
 * albums as a grid of covers, "Play next" by holding a song, a list of what comes next that grows and can be saved, and the owner's own playlists.
 * The music itself runs in MusicService.
 */
final class MusicScreen {
    private MusicScreen() {}
    static final int PERMISSION = 3702;
    private static final int SONGS = 0, ALBUMS = 1, ARTISTS = 2, LISTS = 3;
    private static final int TEXT = 0xFFF1EEFB, SECOND = 0xFFB3ABDD, DIM = 0x73FFFFFF, ACCENT = 0xFFB39DFF, INK = 0xFF1D1546, GOLD = 0xFFFFD75A;
    /** Calm colours for songs without a cover, so the list is not a row of grey boxes. */
    private static final int[][] SHADES = {{0xFF6C5CE7, 0xFF3B2F8F}, {0xFF2E86DE, 0xFF1B4F8A}, {0xFF16A085, 0xFF0C5C4E}, {0xFFD6457A, 0xFF7C2247}, {0xFFE58E26, 0xFF8A5210}, {0xFF8E44AD, 0xFF4E2462}};
    private static Page live;

    /** A playlist the owner made: a name and the songs in their order. */
    static final class Playlist { String name = ""; final List<Long> ids = new ArrayList<>(); }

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
        if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF0E0B22)); w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); }
        Viewer.immerse(w); Viewer.track(dialog, true);
        MusicService.watchers.add(p.watcher);
        dialog.setOnDismissListener(d -> { p.closed = true; if (live == p) live = null; MusicService.watchers.remove(p.watcher); p.ui.removeCallbacksAndMessages(null); p.pool.shutdownNow(); p.covers.evictAll(); Viewer.track(dialog, false); });
        // The back key leads from an album, an artist or a playlist to the list first, and only from there out. The music keeps playing.
        dialog.setOnKeyListener((d, code, e) -> {
            if (code != android.view.KeyEvent.KEYCODE_BACK || !p.inside()) return false;
            if (e.getAction() == android.view.KeyEvent.ACTION_UP && !e.isCanceled()) p.leave();
            return true;
        });
        Origin.page(dialog); dialog.show(); p.start(); p.tick.run();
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
        final List<MusicService.Track> all = new ArrayList<>(); final Map<Long, MusicService.Track> byId = new HashMap<>(); final Set<String> favourites = new HashSet<>(); final List<Playlist> playlists = new ArrayList<>();
        int tab = SONGS; String group, query = ""; Playlist list; boolean stars, closed, loaded;
        LinearLayout root, mini; FrameLayout body; TextView count, miniTitle, miniArtist; GenIcon miniPlay; Cover miniArt; View miniLine; EditText search; final TextView[] tabs = new TextView[4];
        BaseAdapter adapter; Runnable nowRefresh, queueRefresh;
        final Runnable watcher = () -> { if (closed) return; mini(); if (adapter != null) adapter.notifyDataSetChanged(); if (nowRefresh != null) nowRefresh.run(); if (queueRefresh != null) queueRefresh.run(); };
        final Runnable tick = new Runnable() { @Override public void run() { if (closed) return; line(); ui.postDelayed(this, 1000); } };

        Page(Activity a, Dialog dialog) {
            this.a = a; this.dialog = dialog; frame = new FrameLayout(a);
            frame.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF2E2566, 0xFF1A1540, 0xFF0E0B22}));
            favourites.addAll(MusicService.prefs(a).getStringSet("favourites", new HashSet<String>())); loadPlaylists();
            root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(14), dp(10), dp(14), dp(8)); frame.addView(root);
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout words = new LinearLayout(a); words.setOrientation(LinearLayout.VERTICAL); words.addView(label(Lang.t("Music", "Musik"), 26, TEXT, true)); count = label("", 13, SECOND, false); words.addView(count);
            top.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            View close = key(GenIcon.CLOSE, TEXT, v -> dialog.dismiss(), Lang.t("Close", "Schließen")); close.setBackground(glass(dp(24))); top.addView(close, new LinearLayout.LayoutParams(dp(46), dp(46))); root.addView(top);
            LinearLayout find = new LinearLayout(a); find.setGravity(Gravity.CENTER_VERTICAL); find.setBackground(glass(dp(24))); find.setPadding(dp(14), 0, dp(10), 0);
            find.addView(new GenIcon(a, GenIcon.SEARCH, SECOND).inset(0.05f), new LinearLayout.LayoutParams(dp(20), dp(20)));
            search = new EditText(a); search.setSingleLine(true); search.setHint(Lang.t("Search title, artist or album", "Titel, Interpret oder Album suchen")); search.setHintTextColor(0x99B3ABDD); search.setTextColor(TEXT); search.setTextSize(15); search.setBackground(null); search.setPadding(dp(10), 0, 0, 0);
            search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH); search.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            search.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) {}
                @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
                @Override public void afterTextChanged(android.text.Editable s) { String now = s.toString(); if (!now.equals(query)) { query = now; show(); } }
            });
            find.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(48)); sp.setMargins(0, dp(12), 0, 0); root.addView(find, sp);
            LinearLayout row = new LinearLayout(a); row.setPadding(0, dp(10), 0, dp(10));
            String[] names = {Lang.t("Songs", "Titel"), Lang.t("Albums", "Alben"), Lang.t("Artists", "Interpreten"), Lang.t("Playlists", "Playlists")};
            for (int i = 0; i < 4; i++) { final int index = i; tabs[i] = label(names[i], 14, SECOND, true); tabs[i].setGravity(Gravity.CENTER); tabs[i].setSingleLine(true); tabs[i].setOnClickListener(v -> { tab = index; group = null; list = null; stars = false; show(); }); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(42), i == 2 ? 1.25f : 1); lp.setMargins(i == 0 ? 0 : dp(6), 0, 0, 0); row.addView(tabs[i], lp); }
            root.addView(row);
            body = new FrameLayout(a); root.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            // The small player at the bottom: what is playing, a thin line for the time, play or pause, next. A tap opens the large player.
            FrameLayout bar = new FrameLayout(a); GradientDrawable back = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0xFF3D3187, 0xFF2A2163}); back.setCornerRadius(dp(18)); back.setStroke(Math.max(1, dp(1)), 0x33FFFFFF); bar.setBackground(back); bar.setClipToOutline(true); bar.setElevation(dp(6));
            mini = new LinearLayout(a); mini.setGravity(Gravity.CENTER_VERTICAL); mini.setPadding(dp(8), dp(8), dp(4), dp(8));
            miniArt = new Cover(this, GenIcon.NOTE, dp(10)); mini.addView(miniArt, new LinearLayout.LayoutParams(dp(46), dp(46)));
            LinearLayout mw = new LinearLayout(a); mw.setOrientation(LinearLayout.VERTICAL); mw.setPadding(dp(12), 0, dp(6), 0); miniTitle = label("", 15, TEXT, true); one(miniTitle); miniArtist = label("", 12, SECOND, false); one(miniArtist); mw.addView(miniTitle); mw.addView(miniArtist);
            mini.addView(mw, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            miniPlay = key(GenIcon.PLAY, TEXT, v -> MusicService.send(a, MusicService.TOGGLE), ""); mini.addView(miniPlay, new LinearLayout.LayoutParams(dp(48), dp(48)));
            mini.addView(key(GenIcon.NEXT, TEXT, v -> MusicService.send(a, MusicService.NEXT), Lang.t("Next", "Weiter")), new LinearLayout.LayoutParams(dp(48), dp(48)));
            bar.addView(mini); miniLine = new View(a); miniLine.setBackgroundColor(GOLD); miniLine.setPivotX(0); miniLine.setScaleX(0); bar.addView(miniLine, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(2), Gravity.BOTTOM));
            bar.setOnClickListener(v -> nowPlaying()); bar.setVisibility(View.GONE); miniBar = bar;
            LinearLayout.LayoutParams ml = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); ml.setMargins(0, dp(8), 0, 0); root.addView(bar, ml);
        }
        View miniBar;

        int dp(float n) { return Math.round(n * a.getResources().getDisplayMetrics().density); }
        TextView label(String text, float size, int colour, boolean bold) { TextView t = new TextView(a); t.setText(text); t.setTextSize(size); t.setTextColor(colour); if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t; }
        void one(TextView t) { t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); }
        GradientDrawable glass(float radius) { GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x26FFFFFF, 0x0DFFFFFF}); d.setCornerRadius(radius); d.setStroke(Math.max(1, dp(1)), 0x26FFFFFF); return d; }
        /** A key that is only a drawn sign. */
        GenIcon key(int kind, int colour, View.OnClickListener tap, String says) { GenIcon g = new GenIcon(a, kind, colour).inset(0.27f); g.setOnClickListener(tap); if (says != null && !says.isEmpty()) g.setContentDescription(says); return g; }
        /** A key with a sign and a word, on glass or filled. */
        LinearLayout pill(int kind, String word, boolean filled, View.OnClickListener tap) {
            LinearLayout l = new LinearLayout(a); l.setGravity(Gravity.CENTER); l.setPadding(dp(12), 0, dp(14), 0); l.setOnClickListener(tap);
            if (filled) { GradientDrawable on = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFCDBFFF, 0xFF9C85FF}); on.setCornerRadius(dp(24)); l.setBackground(on); } else l.setBackground(glass(dp(24)));
            l.addView(new GenIcon(a, kind, filled ? INK : TEXT).inset(0.06f), new LinearLayout.LayoutParams(dp(18), dp(18)));
            TextView t = label(word, 14, filled ? INK : TEXT, true); one(t); t.setPadding(dp(8), 0, 0, 0); l.addView(t); l.setTag(t); return l;
        }
        void toast(String text) { try { android.widget.Toast.makeText(a, text, android.widget.Toast.LENGTH_SHORT).show(); } catch (RuntimeException ignored) {} }
        boolean favourite(MusicService.Track t) { return favourites.contains(String.valueOf(t.id)); }
        void toggleFavourite(MusicService.Track t) { String k = String.valueOf(t.id); if (!favourites.remove(k)) favourites.add(k); MusicService.prefs(a).edit().putStringSet("favourites", new HashSet<>(favourites)).apply(); }
        boolean inside() { return group != null || list != null || stars; }
        void leave() { group = null; list = null; stars = false; show(); }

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
        List<MusicService.Track> songsOf(Playlist p) { List<MusicService.Track> out = new ArrayList<>(); for (Long id : p.ids) { MusicService.Track t = byId.get(id); if (t != null) out.add(t); } return out; }
        List<MusicService.Track> starred() { List<MusicService.Track> out = new ArrayList<>(); for (MusicService.Track t : all) if (favourite(t)) out.add(t); return out; }

        /** Asks for a name in a small window. */
        void askName(String title, String now, final java.util.function.Consumer<String> then) {
            final EditText name = new EditText(a); name.setSingleLine(true); name.setText(now); name.setSelection(name.getText().length()); name.setHint(Lang.t("Name", "Name"));
            FrameLayout wrap = new FrameLayout(a); wrap.setPadding(dp(20), dp(8), dp(20), 0); wrap.addView(name);
            DialogStyle.builder(a).setTitle(title).setView(wrap).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Save", "Speichern"), (d, w) -> { String n = name.getText().toString().trim(); if (!n.isEmpty()) then.accept(n); }).show();
        }
        /** Puts songs into a playlist the owner picks, or into a new one. */
        void addToPlaylist(final List<MusicService.Track> songs) {
            if (songs.isEmpty()) return; String[] names = new String[playlists.size() + 1]; names[0] = "＋  " + Lang.t("New playlist", "Neue Playlist"); for (int i = 0; i < playlists.size(); i++) names[i + 1] = playlists.get(i).name + "  ·  " + playlists.get(i).ids.size();
            DialogStyle.builder(a).setTitle(Lang.t("Add to playlist", "Zur Playlist hinzufügen")).setItems(names, (d, i) -> {
                if (i == 0) askName(Lang.t("New playlist", "Neue Playlist"), "", n -> { Playlist p = new Playlist(); p.name = n; for (MusicService.Track t : songs) p.ids.add(t.id); playlists.add(p); savePlaylists(); toast(Lang.t("Saved: ", "Gespeichert: ") + n); if (tab == LISTS) show(); });
                else { Playlist p = playlists.get(i - 1); for (MusicService.Track t : songs) p.ids.add(t.id); savePlaylists(); toast(Lang.t("Added to ", "Hinzugefügt zu ") + p.name); if (tab == LISTS) show(); }
            }).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).show();
        }
        void playNext(List<MusicService.Track> songs) {
            if (songs.isEmpty()) return; boolean was = MusicService.running(); MusicService.playNext(a, songs);
            toast(!was ? Lang.t("Playing now", "Wird jetzt gespielt") : (songs.size() == 1 ? Lang.t("Plays next: ", "Spielt als Nächstes: ") + songs.get(0).title : songs.size() + Lang.t(" songs play next", " Titel spielen als Nächstes")) + " · " + MusicService.nextCount + Lang.t(" waiting", " warten"));
        }
        /** What can be done with one song: opened by holding it or by its three dots. */
        void songMenu(final MusicService.Track t, final int placeInList) {
            final List<MusicService.Track> one = java.util.Collections.singletonList(t); final List<String> names = new ArrayList<>(); final List<Runnable> acts = new ArrayList<>();
            names.add(Lang.t("Play next", "Als Nächstes spielen")); acts.add(() -> playNext(one));
            names.add(Lang.t("Add to the end of the queue", "Ans Ende der Warteliste")); acts.add(() -> { MusicService.addLast(a, one); toast(Lang.t("Added to the queue", "Zur Warteliste hinzugefügt")); });
            names.add(Lang.t("Add to playlist…", "Zur Playlist hinzufügen…")); acts.add(() -> addToPlaylist(one));
            names.add(favourite(t) ? Lang.t("Remove from favourites", "Aus Favoriten entfernen") : Lang.t("Add to favourites", "Zu Favoriten hinzufügen")); acts.add(() -> { toggleFavourite(t); if (stars) show(); else watcher.run(); });
            if (list != null && placeInList >= 0 && query.trim().isEmpty()) { final Playlist p = list; names.add(Lang.t("Remove from this playlist", "Aus dieser Playlist entfernen")); acts.add(() -> { int seen = -1; for (int i = 0; i < p.ids.size(); i++) if (byId.containsKey(p.ids.get(i)) && ++seen == placeInList) { p.ids.remove(i); break; } savePlaylists(); show(); }); }
            DialogStyle.builder(a).setTitle(t.title).setItems(names.toArray(new String[0]), (d, i) -> acts.get(i).run()).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).show();
        }
        /** The same for a whole album, artist or playlist. */
        void groupMenu(String title, final List<MusicService.Track> songs, final Playlist p) {
            final List<String> names = new ArrayList<>(); final List<Runnable> acts = new ArrayList<>();
            names.add(Lang.t("Play next", "Als Nächstes spielen")); acts.add(() -> playNext(songs));
            names.add(Lang.t("Add to the end of the queue", "Ans Ende der Warteliste")); acts.add(() -> { MusicService.addLast(a, songs); if (!songs.isEmpty()) toast(Lang.t("Added to the queue", "Zur Warteliste hinzugefügt")); });
            if (p == null) { names.add(Lang.t("Add to playlist…", "Zur Playlist hinzufügen…")); acts.add(() -> addToPlaylist(songs)); }
            else {
                names.add(Lang.t("Rename", "Umbenennen")); acts.add(() -> askName(Lang.t("Rename playlist", "Playlist umbenennen"), p.name, n -> { p.name = n; savePlaylists(); show(); }));
                names.add(Lang.t("Delete playlist", "Playlist löschen")); acts.add(() -> DialogStyle.builder(a).setTitle(Lang.t("Delete playlist?", "Playlist löschen?")).setMessage("“" + p.name + "” " + Lang.t("is removed. The music files stay.", "wird entfernt. Die Musikdateien bleiben.")).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Delete", "Löschen"), (d, w) -> { playlists.remove(p); savePlaylists(); if (list == p) list = null; show(); }).show());
            }
            DialogStyle.builder(a).setTitle(title).setItems(names.toArray(new String[0]), (d, i) -> acts.get(i).run()).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).show();
        }

        void start() {
            if (closed) return;
            if (!allowed(a)) { explain(); return; }
            body.removeAllViews(); TextView wait = label(Lang.t("Reading your music…", "Lese deine Musik…"), 15, SECOND, false); wait.setGravity(Gravity.CENTER); body.addView(wait);
            final Context app = a.getApplicationContext();
            pool.execute(() -> { final List<MusicService.Track> found = read(app); ui.post(() -> { if (closed) return; all.clear(); all.addAll(found); byId.clear(); for (MusicService.Track t : found) byId.put(t.id, t); loaded = true; show(); mini(); }); });
        }

        void explain() {
            body.removeAllViews(); LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setGravity(Gravity.CENTER); box.setPadding(dp(18), 0, dp(18), 0);
            box.addView(new GenIcon(a, GenIcon.NOTE, ACCENT), new LinearLayout.LayoutParams(dp(84), dp(84)));
            TextView why = label(Lang.t("To play your music, Gen needs Android's permission to read the sound files on the phone.\n\nShe only plays them. She does not copy, change, delete or send them.", "Um deine Musik zu spielen, braucht Gen von Android die Erlaubnis, die Tondateien auf dem Handy zu lesen.\n\nSie spielt sie nur ab. Sie kopiert, ändert, löscht und sendet sie nicht."), 15, TEXT, false); why.setGravity(Gravity.CENTER); why.setLineSpacing(0, 1.2f); why.setPadding(0, dp(12), 0, 0); box.addView(why);
            TextView allow = label(Lang.t("Allow", "Erlauben"), 16, 0xFF3A2800, true); allow.setGravity(Gravity.CENTER); allow.setOnClickListener(v -> { try { a.requestPermissions(wanted(), PERMISSION); } catch (RuntimeException e) { toast(Lang.t("Android did not open the question.", "Android hat die Frage nicht geöffnet.")); } });
            GradientDrawable gold = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFE98A, 0xFFF2C230, 0xFFD99A12}); gold.setCornerRadius(dp(28)); allow.setBackground(gold); allow.setMinWidth(dp(190));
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
            miniBar.setVisibility(on ? View.VISIBLE : View.GONE); if (!on) return;
            miniTitle.setText(t.title); miniArtist.setText(t.artist); miniPlay.set(MusicService.playing ? GenIcon.PAUSE : GenIcon.PLAY); miniPlay.setContentDescription(MusicService.playing ? Lang.t("Pause", "Pause") : Lang.t("Play", "Abspielen")); miniArt.show(t); line();
        }
        void line() { if (miniBar.getVisibility() != View.VISIBLE) return; int total = MusicService.duration(); miniLine.setScaleX(total <= 0 ? 0f : Math.max(0f, Math.min(1f, MusicService.position() / (float) total))); }

        /** Reads a cover in the background the first time and hands it to the frame that waits for it. */
        void cover(final Cover into, final MusicService.Track t) {
            Bitmap have = covers.get(t.albumId); into.picture.setImageBitmap(have);
            if (have != null || bare.contains(t.albumId) || closed) return;
            try { pool.execute(() -> { final Bitmap b = MusicService.art(a.getApplicationContext(), t, 320); ui.post(() -> { if (closed) return; if (b == null) { bare.add(t.albumId); return; } covers.put(t.albumId, b); if (into.shown == t.albumId) into.picture.setImageBitmap(b); }); }); } catch (java.util.concurrent.RejectedExecutionException ignored) {}
        }

        ListView newList() { ListView l = new ListView(a); l.setDivider(null); l.setSelector(new android.graphics.drawable.ColorDrawable(0)); l.setClipToPadding(false); l.setPadding(0, 0, 0, dp(12)); l.setVerticalScrollBarEnabled(false); return l; }

        /** Builds what the chosen tab shows. */
        void show() {
            if (closed || !loaded) return;
            for (int i = 0; i < 4; i++) { boolean on = i == tab; if (on) { GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFCDBFFF, 0xFF9C85FF}); d.setCornerRadius(dp(21)); tabs[i].setBackground(d); } else tabs[i].setBackground(glass(dp(21))); tabs[i].setTextColor(on ? INK : SECOND); }
            body.removeAllViews(); adapter = null;
            if (tab == LISTS && list == null && !stars) { showPlaylists(); return; }
            final boolean groups = (tab == ALBUMS || tab == ARTISTS) && group == null;
            final List<MusicService.Track> songs = new ArrayList<>();
            for (MusicService.Track t : (list != null ? songsOf(list) : stars ? starred() : all)) {
                if (!MusicRules.matches(query, t.title, t.artist, t.album)) continue;
                if (group != null && !group.equals(tab == ALBUMS ? t.album : t.artist)) continue;
                songs.add(t);
            }
            LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL);
            if (groups) {
                final TreeMap<String, List<MusicService.Track>> map = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
                for (MusicService.Track t : songs) { String name = tab == ALBUMS ? t.album : t.artist; List<MusicService.Track> g = map.get(name); if (g == null) { g = new ArrayList<>(); map.put(name, g); } g.add(t); }
                final List<String> names = new ArrayList<>(map.keySet());
                count.setText(names.size() + (tab == ALBUMS ? Lang.t(" albums", " Alben") : Lang.t(" artists", " Interpreten")));
                if (names.isEmpty()) { none(); return; }
                if (tab == ALBUMS) {      // albums as a grid of covers
                    GridView grid = new GridView(a); grid.setNumColumns(Math.max(2, Math.min(5, Math.round(a.getResources().getDisplayMetrics().widthPixels / a.getResources().getDisplayMetrics().density) / 180))); grid.setHorizontalSpacing(dp(12)); grid.setVerticalSpacing(dp(14)); grid.setSelector(new android.graphics.drawable.ColorDrawable(0)); grid.setClipToPadding(false); grid.setPadding(0, 0, 0, dp(12)); grid.setVerticalScrollBarEnabled(false);
                    adapter = new BaseAdapter() {
                        @Override public int getCount() { return names.size(); }
                        @Override public Object getItem(int i) { return names.get(i); }
                        @Override public long getItemId(int i) { return i; }
                        @Override public View getView(int i, View old, ViewGroup parent) { Card c = old instanceof Card ? (Card) old : new Card(Page.this); List<MusicService.Track> g = map.get(names.get(i)); c.bind(g.get(0), names.get(i), g.get(0).artist + " · " + g.size()); return c; }
                    };
                    grid.setAdapter(adapter); grid.setOnItemClickListener((p, v, position, id) -> { group = names.get(position); show(); });
                    grid.setOnItemLongClickListener((p, v, position, id) -> { groupMenu(names.get(position), map.get(names.get(position)), null); return true; });
                    box.addView(grid, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
                } else {
                    ListView lv = newList();
                    adapter = new BaseAdapter() {
                        @Override public int getCount() { return names.size(); }
                        @Override public Object getItem(int i) { return names.get(i); }
                        @Override public long getItemId(int i) { return i; }
                        @Override public View getView(int i, View old, ViewGroup parent) { Row r = old instanceof Row ? (Row) old : new Row(Page.this); final List<MusicService.Track> g = map.get(names.get(i)); final String name = names.get(i); r.group(g.get(0), GenIcon.PERSON, true, name, g.size() + Lang.t(g.size() == 1 ? " song" : " songs", " Titel"), v -> groupMenu(name, g, null)); return r; }
                    };
                    lv.setAdapter(adapter); lv.setOnItemClickListener((p, v, position, id) -> { group = names.get(position); show(); });
                    lv.setOnItemLongClickListener((p, v, position, id) -> { groupMenu(names.get(position), map.get(names.get(position)), null); return true; });
                    box.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
                }
            } else {
                long total = 0; for (MusicService.Track t : songs) total += t.duration; String where = list != null ? list.name : stars ? Lang.t("Favourites", "Favoriten") : group;
                count.setText((where == null ? "" : where + " · ") + songs.size() + Lang.t(songs.size() == 1 ? " song · " : " songs · ", " Titel · ") + MusicRules.clock(total));
                LinearLayout head = new LinearLayout(a); head.setPadding(0, 0, 0, dp(10)); head.setGravity(Gravity.CENTER_VERTICAL);
                if (inside()) { View back = key(GenIcon.BACK, TEXT, v -> leave(), Lang.t("Back", "Zurück")); back.setBackground(glass(dp(22))); LinearLayout.LayoutParams bl = new LinearLayout.LayoutParams(dp(44), dp(44)); bl.setMargins(0, 0, dp(8), 0); head.addView(back, bl); }
                if (!songs.isEmpty()) {
                    head.addView(pill(GenIcon.PLAY, Lang.t("Play all", "Alle spielen"), true, v -> { MusicService.setShuffle(a, false); MusicService.start(a, songs, 0); }), new LinearLayout.LayoutParams(0, dp(44), 1));
                    LinearLayout.LayoutParams xl = new LinearLayout.LayoutParams(0, dp(44), 1); xl.setMargins(dp(8), 0, 0, 0); head.addView(pill(GenIcon.SHUFFLE, Lang.t("Shuffle", "Zufall"), false, v -> { MusicService.setShuffle(a, true); MusicService.start(a, songs, new java.util.Random().nextInt(songs.size())); }), xl);
                }
                if (head.getChildCount() > 0) box.addView(head);
                if (songs.isEmpty()) { if (group != null) { group = null; show(); return; } body.addView(box); none(); return; }
                ListView lv = newList();
                adapter = new BaseAdapter() {
                    @Override public int getCount() { return songs.size(); }
                    @Override public Object getItem(int i) { return songs.get(i); }
                    @Override public long getItemId(int i) { return i; }
                    @Override public View getView(final int i, View old, ViewGroup parent) { Row r = old instanceof Row ? (Row) old : new Row(Page.this); r.song(songs.get(i), v -> songMenu(songs.get(i), i)); return r; }
                };
                lv.setAdapter(adapter); lv.setOnItemClickListener((p, v, position, id) -> MusicService.start(a, songs, position));
                lv.setOnItemLongClickListener((p, v, position, id) -> { songMenu(songs.get(position), position); return true; });
                box.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            }
            body.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }

        /** The playlists: the favourites first, then the owner's own lists, and a key for a new one. */
        void showPlaylists() {
            count.setText((playlists.size() + 1) + Lang.t(" playlists", " Playlists"));
            LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); LinearLayout head = new LinearLayout(a); head.setPadding(0, 0, 0, dp(10));
            head.addView(pill(GenIcon.PLUS, Lang.t("New playlist", "Neue Playlist"), false, v -> askName(Lang.t("New playlist", "Neue Playlist"), "", n -> { Playlist p = new Playlist(); p.name = n; playlists.add(p); savePlaylists(); show(); })), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(44)));
            box.addView(head); ListView lv = newList();
            adapter = new BaseAdapter() {
                @Override public int getCount() { return playlists.size() + 1; }
                @Override public Object getItem(int i) { return i; }
                @Override public long getItemId(int i) { return i; }
                @Override public View getView(int i, View old, ViewGroup parent) {
                    Row r = old instanceof Row ? (Row) old : new Row(Page.this);
                    if (i == 0) { final List<MusicService.Track> s = starred(); r.group(s.isEmpty() ? null : s.get(0), GenIcon.STAR_ON, false, Lang.t("Favourites", "Favoriten"), s.size() + Lang.t(s.size() == 1 ? " song" : " songs", " Titel"), v -> groupMenu(Lang.t("Favourites", "Favoriten"), s, null)); }
                    else { final Playlist p = playlists.get(i - 1); final List<MusicService.Track> s = songsOf(p); r.group(s.isEmpty() ? null : s.get(0), GenIcon.LIST, false, p.name, s.size() + Lang.t(s.size() == 1 ? " song" : " songs", " Titel"), v -> groupMenu(p.name, s, p)); }
                    return r;
                }
            };
            lv.setAdapter(adapter); lv.setOnItemClickListener((p, v, position, id) -> { if (position == 0) stars = true; else list = playlists.get(position - 1); show(); });
            lv.setOnItemLongClickListener((p, v, position, id) -> { if (position == 0) groupMenu(Lang.t("Favourites", "Favoriten"), starred(), null); else groupMenu(playlists.get(position - 1).name, songsOf(playlists.get(position - 1)), playlists.get(position - 1)); return true; });
            box.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            TextView hint = label(Lang.t("Tip: hold a song and choose “Play next”. The list grows with every song, and under “Up next” you can save it as a playlist.", "Tipp: Halte einen Titel und wähle „Als Nächstes spielen“. Die Liste wächst mit jedem Titel, und unter „Als Nächstes“ kannst du sie als Playlist speichern."), 12, SECOND, false); hint.setPadding(dp(4), dp(6), dp(4), dp(4)); box.addView(hint);
            body.addView(box, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        void none() {
            String text = all.isEmpty() ? Lang.t("I found no music files on this phone.\n\nPut MP3, FLAC, M4A or OGG files into the Music folder of the phone or the SD card.", "Ich habe auf diesem Handy keine Musikdateien gefunden.\n\nLege MP3-, FLAC-, M4A- oder OGG-Dateien in den Ordner Music auf dem Handy oder der SD-Karte.")
                : !query.trim().isEmpty() ? Lang.t("Nothing found.", "Nichts gefunden.") : stars ? Lang.t("No favourites yet. Hold a song and choose “Add to favourites”.", "Noch keine Favoriten. Halte einen Titel und wähle „Zu Favoriten hinzufügen“.") : list != null ? Lang.t("This playlist is empty. Hold a song and choose “Add to playlist”.", "Diese Playlist ist leer. Halte einen Titel und wähle „Zur Playlist hinzufügen“.") : Lang.t("Nothing found.", "Nichts gefunden.");
            TextView none = label(text, 15, SECOND, false); none.setGravity(Gravity.CENTER); none.setPadding(dp(18), 0, dp(18), 0); none.setLineSpacing(0, 1.2f); body.addView(none);
        }

        /** The large player: cover, title, time bar, the keys, and favourite, sleep timer and what comes next. */
        void nowPlaying() {
            if (closed || MusicService.current() == null) return;
            final Dialog one = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); final FrameLayout box = new FrameLayout(a);
            final GradientDrawable back = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF4A3A9A, 0xFF1F1848, 0xFF0B091C}); box.setBackground(back);
            LinearLayout col = new LinearLayout(a); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(22), dp(10), dp(22), dp(16)); box.addView(col);
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); top.addView(key(GenIcon.DOWN, TEXT, v -> one.dismiss(), Lang.t("Back", "Zurück")), new LinearLayout.LayoutParams(dp(48), dp(48)));
            LinearLayout mid = new LinearLayout(a); mid.setOrientation(LinearLayout.VERTICAL); mid.setGravity(Gravity.CENTER); TextView playingWord = label(Lang.t("NOW PLAYING", "LÄUFT GERADE"), 11, SECOND, true); playingWord.setLetterSpacing(0.14f); mid.addView(playingWord); final TextView place = label("", 13, TEXT, false); mid.addView(place);
            top.addView(mid, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            top.addView(key(GenIcon.STOP, TEXT, v -> { MusicService.send(a, MusicService.STOP); one.dismiss(); }, Lang.t("Stop the music", "Musik beenden")), new LinearLayout.LayoutParams(dp(48), dp(48))); col.addView(top);
            FrameLayout room = new FrameLayout(a); final Cover art = new Cover(this, GenIcon.NOTE, dp(22)); art.square = true; art.setElevation(dp(14));
            FrameLayout.LayoutParams cl = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER); cl.setMargins(dp(6), dp(16), dp(6), dp(20)); room.addView(art, cl); room.setClipChildren(false); room.setClipToPadding(false);
            col.addView(room, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            LinearLayout names = new LinearLayout(a); names.setGravity(Gravity.CENTER_VERTICAL); LinearLayout nw = new LinearLayout(a); nw.setOrientation(LinearLayout.VERTICAL);
            final TextView title = label("", 22, TEXT, true); one(title); final TextView artist = label("", 15, SECOND, false); one(artist); artist.setPadding(0, dp(3), 0, 0); nw.addView(title); nw.addView(artist);
            names.addView(nw, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            final GenIcon fav = key(GenIcon.STAR, TEXT, v -> { MusicService.Track t = MusicService.current(); if (t != null) { toggleFavourite(t); watcher.run(); if (stars) show(); } }, Lang.t("Favourite", "Favorit")); fav.inset(0.2f); names.addView(fav, new LinearLayout.LayoutParams(dp(48), dp(48))); col.addView(names);
            final SeekBar bar = new SeekBar(a); bar.setMax(1000); bar.setProgressTintList(ColorStateList.valueOf(GOLD)); bar.setThumbTintList(ColorStateList.valueOf(GOLD)); bar.setProgressBackgroundTintList(ColorStateList.valueOf(0x66FFFFFF)); bar.setPadding(dp(8), 0, dp(8), 0);
            final boolean[] dragging = {false}; LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(40)); sl.setMargins(-dp(8), dp(8), -dp(8), 0); col.addView(bar, sl);
            LinearLayout times = new LinearLayout(a); final TextView at = label("0:00", 12, SECOND, false), end = label("0:00", 12, SECOND, false); end.setGravity(Gravity.END); times.addView(at, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1)); times.addView(end, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1)); col.addView(times);
            bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar s, int p, boolean user) { if (user) at.setText(MusicRules.clock((long) MusicService.duration() * p / 1000)); }
                @Override public void onStartTrackingTouch(SeekBar s) { dragging[0] = true; }
                @Override public void onStopTrackingTouch(SeekBar s) { dragging[0] = false; MusicService.seek((int) ((long) MusicService.duration() * s.getProgress() / 1000)); }
            });
            LinearLayout keys = new LinearLayout(a); keys.setGravity(Gravity.CENTER); keys.setPadding(0, dp(10), 0, dp(8));
            final GenIcon mix = key(GenIcon.SHUFFLE, DIM, v -> MusicService.setShuffle(a, !MusicService.shuffle), Lang.t("Shuffle", "Zufall")), prev = key(GenIcon.PREV, TEXT, v -> MusicService.send(a, MusicService.PREV), Lang.t("Previous", "Zurück")), play = key(GenIcon.PLAY, 0xFF3A2800, v -> MusicService.send(a, MusicService.TOGGLE), ""), next = key(GenIcon.NEXT, TEXT, v -> MusicService.send(a, MusicService.NEXT), Lang.t("Next", "Weiter")), again = key(GenIcon.REPEAT, DIM, v -> MusicService.setRepeat(a, MusicRules.nextRepeat(MusicService.repeat)), Lang.t("Repeat", "Wiederholen"));
            GradientDrawable big = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFE98A, 0xFFF2C230, 0xFFD99A12}); big.setShape(GradientDrawable.OVAL); play.setBackground(big); play.setElevation(dp(8)); play.inset(0.3f); prev.inset(0.22f); next.inset(0.22f); mix.inset(0.26f); again.inset(0.26f);
            GenIcon[] five = {mix, prev, play, next, again};
            for (int i = 0; i < 5; i++) { int size = five[i] == play ? dp(76) : five[i] == prev || five[i] == next ? dp(60) : dp(48); keys.addView(five[i], new LinearLayout.LayoutParams(size, size)); if (i < 4) keys.addView(new View(a), new LinearLayout.LayoutParams(0, 1, 1)); }
            col.addView(keys);
            LinearLayout extra = new LinearLayout(a); extra.setPadding(0, dp(10), 0, 0);
            final LinearLayout sleep = pill(GenIcon.TIMER, "", false, v -> {
                String[] opts = new String[MusicRules.SLEEP_MINUTES.length]; for (int i = 0; i < opts.length; i++) opts[i] = MusicRules.SLEEP_MINUTES[i] == 0 ? Lang.t("Off", "Aus") : MusicRules.SLEEP_MINUTES[i] + Lang.t(" minutes", " Minuten");
                DialogStyle.builder(a).setTitle(Lang.t("Stop the music after", "Musik beenden nach")).setItems(opts, (d, i) -> MusicService.sleep(MusicRules.SLEEP_MINUTES[i])).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).show();
            });
            final LinearLayout up = pill(GenIcon.QUEUE, "", false, v -> upNext());
            extra.addView(sleep, new LinearLayout.LayoutParams(0, dp(46), 1)); LinearLayout.LayoutParams ul = new LinearLayout.LayoutParams(0, dp(46), 1); ul.setMargins(dp(10), 0, 0, 0); extra.addView(up, ul); col.addView(extra);
            final long[] shownFor = {-1};
            final Runnable refresh = () -> {
                MusicService.Track t = MusicService.current(); if (t == null || MusicService.live == null) { if (one.isShowing()) one.dismiss(); return; }
                title.setText(t.title); artist.setText(t.artist + " · " + t.album); place.setText((MusicService.pos + 1) + " / " + MusicService.order.length);
                play.set(MusicService.playing ? GenIcon.PAUSE : GenIcon.PLAY); play.setContentDescription(MusicService.playing ? Lang.t("Pause", "Pause") : Lang.t("Play", "Abspielen"));
                mix.tint(MusicService.shuffle ? GOLD : DIM); again.set(MusicService.repeat == MusicRules.REPEAT_ONE ? GenIcon.REPEAT_ONE : GenIcon.REPEAT); again.tint(MusicService.repeat == MusicRules.REPEAT_OFF ? DIM : GOLD);
                fav.set(favourite(t) ? GenIcon.STAR_ON : GenIcon.STAR); fav.tint(favourite(t) ? GOLD : TEXT);
                long left = MusicService.sleepAt - System.currentTimeMillis(); boolean timed = MusicService.sleepAt > 0 && left > 0; TextView sw = (TextView) sleep.getTag(); sw.setText(timed ? Math.max(1, Math.round(left / 60000f)) + Lang.t(" min left", " Min übrig") : Lang.t("Sleep timer", "Schlaf-Timer")); sw.setTextColor(timed ? GOLD : TEXT);
                int waiting = Math.max(0, MusicService.order.length - MusicService.pos - 1); ((TextView) up.getTag()).setText(Lang.t("Up next", "Als Nächstes") + " · " + waiting);
                if (shownFor[0] != t.id) {      // a new song: its cover in good size, and the page takes on the cover's colour
                    shownFor[0] = t.id; art.show(t); final long mine = t.id; final MusicService.Track song = t;
                    try { pool.execute(() -> { final Bitmap b = MusicService.art(a.getApplicationContext(), song, 1024); final int tone = b == null ? SHADES[(int) Math.floorMod(song.albumId, (long) SHADES.length)][1] : tone(b); ui.post(() -> { if (closed || shownFor[0] != mine) return; if (b != null) art.picture.setImageBitmap(b); back.setColors(new int[]{tone, 0xFF1A1540, 0xFF0B091C}); }); }); } catch (java.util.concurrent.RejectedExecutionException ignored) {}
                }
                int total = MusicService.duration(), now = MusicService.position(); end.setText(MusicRules.clock(total));
                if (!dragging[0]) { at.setText(MusicRules.clock(now)); bar.setProgress(total <= 0 ? 0 : (int) Math.min(1000, (long) now * 1000 / total)); }
            };
            final Runnable[] beat = new Runnable[1]; beat[0] = () -> { if (closed || !one.isShowing()) return; refresh.run(); ui.postDelayed(beat[0], 500); };
            one.setContentView(box); insets(box);
            Window w = one.getWindow(); if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF0B091C)); }
            Viewer.immerse(w); Viewer.track(one, true); nowRefresh = refresh;
            one.setOnDismissListener(d -> { if (nowRefresh == refresh) nowRefresh = null; ui.removeCallbacks(beat[0]); Viewer.track(one, false); });
            Origin.page(one); one.show(); beat[0].run();
        }

        /** A calm, dark colour taken from a cover, for the background of the large player. */
        static int tone(Bitmap b) {
            try { Bitmap dot = Bitmap.createScaledBitmap(b, 1, 1, true); int c = dot.getPixel(0, 0); float[] hsv = new float[3]; android.graphics.Color.colorToHSV(c, hsv); hsv[1] = Math.min(0.75f, hsv[1] * 1.15f); hsv[2] = Math.max(0.28f, Math.min(0.5f, hsv[2] * 0.6f)); return android.graphics.Color.HSVToColor(hsv); }
            catch (RuntimeException | OutOfMemoryError e) { return 0xFF4A3A9A; }
        }

        /** What comes next: the running song and everything after it. Songs can be played at once or taken out, and the whole list can be saved as a playlist. */
        void upNext() {
            if (closed || !MusicService.running()) return;
            final Dialog one = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); final FrameLayout box = new FrameLayout(a);
            box.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF2E2566, 0xFF1A1540, 0xFF0E0B22}));
            LinearLayout col = new LinearLayout(a); col.setOrientation(LinearLayout.VERTICAL); col.setPadding(dp(14), dp(10), dp(14), dp(8)); box.addView(col);
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); View back = key(GenIcon.BACK, TEXT, v -> one.dismiss(), Lang.t("Back", "Zurück")); back.setBackground(glass(dp(23))); top.addView(back, new LinearLayout.LayoutParams(dp(46), dp(46)));
            LinearLayout words = new LinearLayout(a); words.setOrientation(LinearLayout.VERTICAL); words.setPadding(dp(12), 0, 0, 0); words.addView(label(Lang.t("Up next", "Als Nächstes"), 22, TEXT, true)); final TextView info = label("", 13, SECOND, false); words.addView(info); top.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1)); col.addView(top);
            LinearLayout head = new LinearLayout(a); head.setPadding(0, dp(12), 0, dp(10));
            head.addView(pill(GenIcon.PLUS, Lang.t("Save as playlist", "Als Playlist speichern"), true, v -> {
                final List<MusicService.Track> now = new ArrayList<>(); for (int i = Math.max(0, MusicService.pos); i < MusicService.order.length; i++) now.add(MusicService.queue.get(MusicService.order[i]));
                if (!now.isEmpty()) askName(Lang.t("Save as playlist", "Als Playlist speichern"), "", n -> { Playlist p = new Playlist(); p.name = n; for (MusicService.Track t : now) p.ids.add(t.id); playlists.add(p); savePlaylists(); toast(Lang.t("Saved: ", "Gespeichert: ") + n + " · " + now.size()); if (tab == LISTS) show(); });
            }), new LinearLayout.LayoutParams(0, dp(44), 1.5f));
            LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, dp(44), 1); cl.setMargins(dp(8), 0, 0, 0); head.addView(pill(GenIcon.CLOSE, Lang.t("Clear", "Leeren"), false, v -> MusicService.clearUpcoming()), cl); col.addView(head);
            ListView lv = newList();
            final BaseAdapter rows = new BaseAdapter() {
                @Override public int getCount() { return Math.max(0, MusicService.order.length - Math.max(0, MusicService.pos)); }
                @Override public Object getItem(int i) { return i; }
                @Override public long getItemId(int i) { return i; }
                @Override public View getView(int i, View old, ViewGroup parent) {
                    Row r = old instanceof Row ? (Row) old : new Row(Page.this); final int placeNow = MusicService.pos + i; if (placeNow < 0 || placeNow >= MusicService.order.length) return r;
                    MusicService.Track t = MusicService.queue.get(MusicService.order[placeNow]);
                    r.queued(t, i, i > 0 && i <= MusicService.nextCount, v -> MusicService.removeAt(placeNow)); return r;
                }
            };
            lv.setAdapter(rows); lv.setOnItemClickListener((p, v, position, id) -> { if (position > 0) MusicService.jump(a, MusicService.pos + position); });
            col.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            final Runnable refresh = () -> { if (!MusicService.running()) { if (one.isShowing()) one.dismiss(); return; } int waiting = Math.max(0, MusicService.order.length - MusicService.pos - 1); long total = 0; for (int i = MusicService.pos + 1; i < MusicService.order.length; i++) total += MusicService.queue.get(MusicService.order[i]).duration; info.setText(waiting + Lang.t(waiting == 1 ? " song waiting · " : " songs waiting · ", " Titel warten · ") + MusicRules.clock(total)); rows.notifyDataSetChanged(); };
            one.setContentView(box); insets(box);
            Window w = one.getWindow(); if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF0E0B22)); }
            Viewer.immerse(w); Viewer.track(one, true); queueRefresh = refresh;
            one.setOnDismissListener(d -> { if (queueRefresh == refresh) queueRefresh = null; Viewer.track(one, false); });
            Origin.page(one); one.show(); refresh.run();
        }
    }

    /** A frame for a cover with round corners. Without a picture it shows a calm colour and a drawn sign. */
    private static final class Cover extends FrameLayout {
        final Page p; final ImageView picture; final GenIcon sign; final GradientDrawable shade = new GradientDrawable(); final View veil; final GenIcon state; long shown = -1; boolean square;
        Cover(Page p, int kind, float radius) {
            super(p.a); this.p = p; shade.setOrientation(GradientDrawable.Orientation.TL_BR); shade.setColors(SHADES[0]); shade.setCornerRadius(radius); setBackground(shade); setClipToOutline(true);
            sign = new GenIcon(p.a, kind, 0xCCFFFFFF).inset(0.28f); addView(sign, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            picture = new ImageView(p.a); picture.setScaleType(ImageView.ScaleType.CENTER_CROP); addView(picture, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            veil = new View(p.a); veil.setBackgroundColor(0x99000000); veil.setVisibility(GONE); addView(veil, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
            state = new GenIcon(p.a, GenIcon.PLAY, GOLD).inset(0.3f); state.setVisibility(GONE); addView(state, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        @Override protected void onMeasure(int w, int h) {
            if (!square) { super.onMeasure(w, h); return; }
            int side = MeasureSpec.getSize(w); if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED) side = Math.min(side, MeasureSpec.getSize(h));
            int exact = MeasureSpec.makeMeasureSpec(Math.max(0, side), MeasureSpec.EXACTLY); super.onMeasure(exact, exact);
        }
        void round(boolean circle) { post(() -> shade.setCornerRadius(circle ? getHeight() / 2f : p.dp(10))); }
        void show(MusicService.Track t) {
            if (t == null) { shown = -1; picture.setImageBitmap(null); shade.setColors(SHADES[0]); return; }
            shown = t.albumId; shade.setColors(SHADES[(int) Math.floorMod(t.albumId, (long) SHADES.length)]); p.cover(this, t);
        }
        /** Lays a dark veil with a play or pause sign over the cover of the running song. */
        void running(boolean on, boolean playing) { veil.setVisibility(on ? VISIBLE : GONE); state.setVisibility(on ? VISIBLE : GONE); if (on) state.set(playing ? GenIcon.PAUSE : GenIcon.PLAY); }
    }

    /** One line of a list: cover, title, a second line, and a key at the end. */
    private static final class Row extends LinearLayout {
        final Page p; final Cover art; final TextView title, second, tag; final GenIcon end; final GradientDrawable glow;
        Row(Page p) {
            super(p.a); this.p = p; setGravity(Gravity.CENTER_VERTICAL); setPadding(p.dp(6), p.dp(7), 0, p.dp(7)); setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS); setMinimumHeight(p.dp(66));
            glow = new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[]{0x33FFD75A, 0x0AFFD75A}); glow.setCornerRadius(p.dp(14));
            art = new Cover(p, GenIcon.NOTE, p.dp(10)); addView(art, new LinearLayout.LayoutParams(p.dp(52), p.dp(52)));
            LinearLayout words = new LinearLayout(p.a); words.setOrientation(VERTICAL); words.setPadding(p.dp(14), 0, p.dp(6), 0);
            LinearLayout first = new LinearLayout(p.a); first.setGravity(Gravity.CENTER_VERTICAL); title = p.label("", 16, TEXT, false); p.one(title); first.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            tag = p.label("", 10, INK, true); tag.setPadding(p.dp(7), p.dp(1), p.dp(7), p.dp(1)); GradientDrawable chip = new GradientDrawable(); chip.setColor(GOLD); chip.setCornerRadius(p.dp(9)); tag.setBackground(chip); tag.setVisibility(GONE); LinearLayout.LayoutParams tl = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); tl.setMargins(p.dp(8), 0, 0, 0); first.addView(tag, tl);
            second = p.label("", 13, SECOND, false); p.one(second); second.setPadding(0, p.dp(2), 0, 0); words.addView(first); words.addView(second);
            addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            end = new GenIcon(p.a, GenIcon.MORE, SECOND).inset(0.3f); addView(end, new LinearLayout.LayoutParams(p.dp(46), p.dp(52)));
        }
        private void base(String name, String line, boolean now, int endKind, View.OnClickListener tap, String says) {
            title.setText(name); title.setTextColor(now ? GOLD : TEXT); title.setTypeface(now ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT); second.setText(line); setBackground(now ? glow : null);
            end.set(endKind); end.setVisibility(tap == null ? INVISIBLE : VISIBLE); end.setOnClickListener(tap); end.setClickable(tap != null); end.setContentDescription(says); tag.setVisibility(GONE);
        }
        void song(MusicService.Track t, View.OnClickListener more) {
            boolean now = MusicService.running() && MusicService.current().id == t.id;
            base(t.title, t.artist + " · " + MusicRules.clock(t.duration) + (p.favourite(t) ? "  ★" : ""), now, GenIcon.MORE, more, Lang.t("More", "Mehr")); art.sign.set(GenIcon.NOTE); art.round(false); art.show(t); art.running(now, MusicService.playing);
        }
        void group(MusicService.Track first, int sign, boolean circle, String name, String line, View.OnClickListener more) { base(name, line, false, GenIcon.MORE, more, Lang.t("More", "Mehr")); art.sign.set(sign); art.round(circle); art.show(first); art.running(false, false); }
        void queued(MusicService.Track t, int place, boolean chosen, View.OnClickListener remove) {
            base(t.title, t.artist + " · " + MusicRules.clock(t.duration), place == 0, GenIcon.CLOSE, place == 0 ? null : remove, Lang.t("Remove", "Entfernen")); art.sign.set(GenIcon.NOTE); art.round(false); art.show(t); art.running(place == 0, MusicService.playing);
            if (chosen) { tag.setText(Lang.t("NEXT", "NÄCHSTER")); tag.setVisibility(VISIBLE); }
        }
    }

    /** One album in the grid: a large square cover with the name and the artist below. */
    private static final class Card extends LinearLayout {
        final Cover art; final TextView name, line;
        Card(Page p) {
            super(p.a); setOrientation(VERTICAL); art = new Cover(p, GenIcon.DISC, p.dp(16)); art.square = true; art.setElevation(p.dp(4)); addView(art, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            name = p.label("", 15, TEXT, true); p.one(name); name.setPadding(p.dp(4), p.dp(8), p.dp(4), 0); line = p.label("", 12, SECOND, false); p.one(line); line.setPadding(p.dp(4), p.dp(1), p.dp(4), 0); addView(name); addView(line);
        }
        void bind(MusicService.Track first, String album, String second) { name.setText(album); line.setText(second); art.show(first); }
    }
}
