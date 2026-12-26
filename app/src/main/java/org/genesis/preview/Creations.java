package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Space;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * Update 78: the gallery of the Create page. Which creations exist, of which kind and how old they are is known from the
 * file names alone, so every tile stands at once. Names and small pictures are decrypted one after the other away from the
 * user interface, the visible ones first. A change touches only its own tile.
 */
@SuppressLint("ViewConstructor")
final class Creations extends LinearLayout {
    interface Open { void open(String id); }
    /** So many tiles are added at a time, and from so many creations on there is a search. */
    private static final int STEP = 60, MANY = 12, COLUMNS = 3;
    private static final String[] KINDS = {null, MediaVault.PICTURE, MediaVault.DOCUMENT, MediaVault.GAME, MediaVault.VIDEO, MediaVault.TOOL};

    private final Activity a; private final CreateStudio.Host h; private final Motion.Look look; private final Executor work; private final Open open;
    private final Handler main = new Handler(Looper.getMainLooper()); private final Rect onScreen = new Rect();
    private final GridLayout grid; private final TextView says; private final Button more; private final SearchExpand search;
    private MediaVault vault;
    private List<String> all = new ArrayList<>(); private boolean known;
    private final Map<String, Tile> tiles = new HashMap<>(); private final Map<String, MediaVault.Item> items = new HashMap<>(); private final Map<String, String> words = new HashMap<>(); private final Set<String> damaged = new HashSet<>();
    private String kind, query = ""; private int shown = STEP, turn; private boolean reading;

    Creations(Activity activity, CreateStudio.Host host, Motion.Look look, Executor work, TextView title, Open open) {
        super(activity);
        a = activity; h = host; this.look = look; this.work = work; this.open = open; setOrientation(VERTICAL);
        FrameLayout head = new FrameLayout(a); title.setPadding(0, 0, 0, 0); head.addView(title, new FrameLayout.LayoutParams(-2, -2, Gravity.CENTER_VERTICAL | Gravity.START));
        search = new SearchExpand(a, look, Lang.t("Search your creations", "Deine Werke durchsuchen"), Gravity.END, q -> { query = q.toLowerCase(Locale.ROOT); chosen(); });
        search.setVisibility(GONE); search.field.setOnKeyListener((v, code, e) -> { if (code != KeyEvent.KEYCODE_BACK || !search.isOpen()) return false; if (e.getAction() == KeyEvent.ACTION_UP) search.open(false); return true; });
        head.addView(search, new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL)); LayoutParams hp = new LayoutParams(-1, -2); hp.topMargin = h.dp(12); addView(head, hp);
        PillTabs kinds = CreateStudio.fit(new PillTabs(a, look, new String[] {Lang.t("All", "Alle"), Lang.t("Pictures", "Bilder"), Lang.t("Documents", "Dokumente"), Lang.t("Games", "Spiele"), "Videos", Lang.t("Tools", "Werkzeuge")}, 0, i -> { kind = KINDS[i]; chosen(); }));
        kinds.setContentDescription(Lang.t("Filter gallery", "Galerie filtern")); LayoutParams kp = new LayoutParams(-1, -2); kp.setMargins(0, h.dp(4), 0, h.dp(8)); addView(kinds, kp);
        says = h.label("", 13); says.setTextColor(h.secondary()); says.setVisibility(GONE); addView(says);
        grid = new GridLayout(a); grid.setColumnCount(COLUMNS); addView(grid, new LayoutParams(-1, -2));
        more = h.button("", v -> { shown += STEP; lay(); read(); }); more.setVisibility(GONE); addView(more);
    }

    /** Another choice is shown. The page keeps enough height, so the choices stay under the finger also when only a few tiles are left. */
    private void chosen() {
        for (android.view.ViewParent p = getParent(); p != null; p = p.getParent()) if (p instanceof ScrollView) { setMinimumHeight(((View) p).getHeight()); break; }
        shown = STEP; lay(); read();
    }

    void vault(MediaVault v) { if (vault != v) { vault = v; damaged.clear(); } refresh(); }

    /** Reads which creations there are; tiles that are already there stay untouched. */
    void refresh() {
        final MediaVault v = vault; final int mine = ++turn; if (v == null) return;
        work.execute(() -> {
            List<String> found; try { found = names(v); } catch (RuntimeException e) { found = null; }
            final List<String> ids = found;
            main.post(() -> {
                if (mine != turn) return;
                if (ids == null) { h.problem(Lang.t("The gallery could not be opened.", "Die Galerie konnte nicht geöffnet werden.")); return; }
                known = true; all = ids; Set<String> there = new HashSet<>(ids); tiles.keySet().retainAll(there); items.keySet().retainAll(there); words.keySet().retainAll(there);
                search.setVisibility(ids.size() >= MANY || search.isOpen() ? VISIBLE : GONE); lay(); read();
            });
        });
    }
    /** Every creation from its file name, newest first. */
    private static List<String> names(MediaVault v) {
        String[] files = v.dir().list((d, n) -> n.endsWith(".gmeta")); List<String> ids = new ArrayList<>(); if (files == null) return ids;
        for (String f : files) { String id = f.substring(0, f.length() - 6); if (MediaVault.validId(id)) ids.add(id); }
        ids.sort((x, y) -> { int c = when(y).compareTo(when(x)); return c != 0 ? c : x.compareTo(y); }); return ids;
    }
    static String kindOf(String id) { return id.substring(0, id.indexOf('-')); }
    private static String when(String id) { int at = id.indexOf('-') + 1; return id.substring(at, at + 13); }

    /** What is already decrypted of a creation (without its small picture), or null. */
    MediaVault.Item item(String id) { return items.get(id); }
    /** The small picture that already stands in its tile, or null. */
    Bitmap small(String id) { Tile t = tiles.get(id); return t == null ? null : t.small; }
    /** A creation has a new name. */
    void renamed(MediaVault.Item it) { keep(it); Tile t = tiles.get(it.id); if (t != null && t.filled) t.name(it); if (!query.isEmpty()) lay(); }
    /** A creation is gone. */
    void removed(String id) { all.remove(id); tiles.remove(id); items.remove(id); words.remove(id); lay(); }

    private void keep(MediaVault.Item it) {
        if (it.extra != null) it.extra.remove("thumb");                 // the small picture stands in the tile; as text it would only take memory
        items.put(it.id, it); words.put(it.id, (it.title + "\n" + (it.prompt.length() > 800 ? it.prompt.substring(0, 800) : it.prompt)).toLowerCase(Locale.ROOT));
    }

    // ---- what is shown ----

    private List<String> wanted() {
        List<String> out = new ArrayList<>(); String[] parts = query.split("\\s+");
        for (String id : all) if (!damaged.contains(id) && (kind == null || id.startsWith(kind + "-")) && (query.isEmpty() || matches(words.get(id), parts))) out.add(id);
        return out;
    }
    private static boolean matches(String text, String[] parts) { if (text == null) return false; for (String p : parts) if (!text.contains(p)) return false; return true; }

    /** Brings the grid to what should be seen now. Tiles that stay are not touched. */
    private void lay() {
        List<String> want = wanted(); int n = Math.min(shown, want.size()); Set<String> stay = new HashSet<>(want.subList(0, n));
        for (int i = grid.getChildCount() - 1; i >= 0; i--) { View v = grid.getChildAt(i); if (!(v instanceof Tile) || !stay.contains(((Tile) v).id) || tiles.get(((Tile) v).id) != v) grid.removeViewAt(i); }
        for (int i = 0; i < n; i++) {
            Tile t = tiles.get(want.get(i)); if (t == null) { t = new Tile(want.get(i)); tiles.put(t.id, t); }
            if (grid.getChildAt(i) == t) continue;
            if (t.getParent() != null) grid.removeView(t); grid.addView(t, i, place());
        }
        for (int i = n; i > 0 && i < COLUMNS; i++) grid.addView(new Space(a), place());   // one creation alone keeps the size of a tile
        int hidden = want.size() - n; more.setVisibility(hidden > 0 ? VISIBLE : GONE); if (hidden > 0) more.setText(Lang.t("Show more (", "Mehr zeigen (") + hidden + ")");
        say(want.size());
    }
    private GridLayout.LayoutParams place() {
        GridLayout.LayoutParams p = new GridLayout.LayoutParams(GridLayout.spec(GridLayout.UNDEFINED, 1f), GridLayout.spec(GridLayout.UNDEFINED, 1f));
        p.width = 0; p.height = h.dp(116); p.setMargins(h.dp(3), h.dp(3), h.dp(3), h.dp(3));
        return p;
    }
    /** One line above the tiles when there is something to say. */
    private void say(int found) {
        int of = 0, open = 0, bad = 0; for (String id : all) if (kind == null || id.startsWith(kind + "-")) { if (damaged.contains(id)) bad++; else { of++; if (!words.containsKey(id)) open++; } }
        String t = "";
        if (!known) t = "";
        else if (!query.isEmpty()) t = open > 0 ? Lang.t("Searching… ", "Suche… ") + (of - open) + Lang.t(" of ", " von ") + of : found == 0 ? Lang.t("Nothing found. Try another word.", "Nichts gefunden. Versuch ein anderes Wort.") : "";
        else if (bad > 0) t = bad == 1 ? Lang.t("One creation is damaged and cannot be shown.", "Ein Werk ist beschädigt und kann nicht gezeigt werden.") : bad + Lang.t(" creations are damaged and cannot be shown.", " Werke sind beschädigt und können nicht gezeigt werden.");
        else if (all.isEmpty()) t = Lang.t("Your creations will appear here.", "Deine Werke erscheinen hier.");
        else if (found == 0) t = Lang.t("Nothing of this kind yet.", "Davon gibt es noch nichts.");
        says.setText(t); says.setVisibility(t.isEmpty() ? GONE : VISIBLE);
    }

    // ---- reading ----

    /** Decrypts the next creation that is waited for, then the one after it. */
    private void read() {
        final MediaVault v = vault; if (reading || v == null) return;
        final String id = next(); if (id == null) return;
        final boolean draw = tiles.containsKey(id); reading = true;
        work.execute(() -> {
            MediaVault.Item got = null; Bitmap b = null;
            try { got = v.meta(id); if (draw) b = picture(got); } catch (java.io.IOException | RuntimeException | OutOfMemoryError ignored) {}
            final MediaVault.Item it = got; final Bitmap small = b;
            main.post(() -> { reading = false; if (v == vault && all.contains(id)) took(id, it, small); read(); });
        });
    }
    /** The tiles on the screen come first, then the other tiles, then (while searching) everything else. */
    private String next() {
        String first = null;
        for (int i = 0; i < grid.getChildCount(); i++) {
            if (!(grid.getChildAt(i) instanceof Tile)) continue; Tile t = (Tile) grid.getChildAt(i); if (t.filled) continue;
            if (t.getGlobalVisibleRect(onScreen)) return t.id; if (first == null) first = t.id;
        }
        if (first != null || query.isEmpty()) return first;
        for (String id : all) if (!words.containsKey(id) && !damaged.contains(id)) return id;
        return null;
    }
    private void took(String id, MediaVault.Item it, Bitmap small) {
        if (it == null) { damaged.add(id); tiles.remove(id); lay(); return; }
        keep(it); Tile t = tiles.get(id); if (t != null && !t.filled) t.fill(it, small);
        if (!query.isEmpty()) lay();
    }
    /** The small picture out of an item, or null. */
    static Bitmap picture(MediaVault.Item it) {
        String thumb = it.extra == null ? "" : it.extra.optString("thumb", ""); if (thumb.isEmpty()) return null;
        try { byte[] jpg = android.util.Base64.decode(thumb, android.util.Base64.DEFAULT); return BitmapFactory.decodeByteArray(jpg, 0, jpg.length); } catch (IllegalArgumentException e) { return null; }
    }

    /** One creation. Its sign is known at once, its name and picture follow. */
    private final class Tile extends FrameLayout {
        final String id; boolean filled; Bitmap small; private final ImageView picture; private TextView name;

        Tile(String id) {
            super(a);
            this.id = id; setBackground(h.card()); setClickable(true); setFocusable(true); setContentDescription(CreateStudio.kindName(kindOf(id))); setOnClickListener(v -> open.open(id));
            GradientDrawable mask = new GradientDrawable(); mask.setColor(Color.WHITE); mask.setCornerRadius(h.dp(16)); setForeground(new RippleDrawable(ColorStateList.valueOf(look.accent & 0x00FFFFFF | 0x40000000), null, mask));
            picture = new ImageView(a); picture.setScaleType(ImageView.ScaleType.CENTER_CROP); picture.setClipToOutline(true); picture.setBackground(h.card()); picture.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            Shimmer.wait(picture, look, 16); addView(picture, new LayoutParams(-1, -1));
            if (!MediaVault.PICTURE.equals(kindOf(id))) sign();
        }
        /** The sign of its kind with room for the name below. */
        private void sign() {
            LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setGravity(Gravity.CENTER); box.setPadding(h.dp(6), h.dp(6), h.dp(6), h.dp(6));
            TextView icon = h.label(CreateStudio.icon(kindOf(id)), 26); icon.setGravity(Gravity.CENTER); box.addView(icon);
            name = h.label("", 12); name.setGravity(Gravity.CENTER); name.setMaxLines(2); name.setMinLines(2); name.setEllipsize(TextUtils.TruncateAt.END); box.addView(name); addView(box, new LayoutParams(-1, -1));
        }
        void fill(MediaVault.Item it, Bitmap b) {
            filled = true; small = b;
            if (b != null) { if (name != null) { removeViewAt(1); name = null; } Shimmer.show(picture, b); }
            else { removeView(picture); if (name == null) sign(); }
            name(it);
        }
        void name(MediaVault.Item it) { setContentDescription(CreateStudio.kindName(it.kind) + ": " + it.title); if (name != null) name.setText(it.title); }
    }
}
