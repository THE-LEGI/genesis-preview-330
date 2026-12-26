package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Update 78: the list of files, for what a page holds and for what is saved on the phone. The kinds stand side by side
 * with their numbers, a search looks through all of them, and a row is only built when it comes into sight, so thousands
 * of files open as fast as ten. While the list is being read, its place shows the shape of the rows.
 */
@SuppressLint({"ViewConstructor", "SetTextI18n"})
final class FileList extends LinearLayout {
    /** Height of a row and width of its square picture, in dp. */
    static final int SIZE = 68;
    /** From this many files on a search helps. */
    private static final int MANY = 12;

    /** Builds the row of a file when it comes into sight. "away" turns true as soon as it has left again, or the window was closed: a late picture then has nowhere to go. */
    interface Rows { View row(int kind, Object file, int place, AtomicBoolean away); }
    /** The words a file is found by. */
    interface Words { String of(Object file); }

    /** What stands between the files: a sentence, a heading, or something to tap. */
    static final class Extra {
        final String text; final boolean head; final Runnable act;
        Extra(String text, boolean head, Runnable act) { this.text = text; this.head = head; this.act = act; }
    }

    private final Activity a; private final Viewer.Host h; private final Motion.Look look; private String[] names, none; private final Rows rows; private final Words words;
    private List<List<Object>> all = new ArrayList<>(); private final List<Object> seen = new ArrayList<>(); private final List<Integer> places = new ArrayList<>(); private int[] first, top;
    private final FrameLayout choices; private PillTabs tabs; private String counted; private final SkeletonFrame frame; private final ListView list; private final SearchExpand search;
    private final Set<AtomicBoolean> live = new HashSet<>(); private int kind; private boolean chosen, loaded; private String query = "";

    /** @param none  for every kind: what to say when there is nothing of it */
    FileList(Activity activity, Viewer.Host host, String title, View close, String[] names, String[] none, Rows rows, Words words) {
        super(activity); a = activity; h = host; look = Motion.Look.of(Color.luminance(h.background()) > 0.5f); this.names = names; this.none = none; this.rows = rows; this.words = words; first = new int[names.length]; top = new int[names.length];
        setOrientation(VERTICAL); setBackgroundColor(h.background()); for (int i = 0; i < names.length; i++) all.add(new ArrayList<>());
        FrameLayout head = new FrameLayout(a); head.setBackgroundColor(h.surface()); LinearLayout bar = new LinearLayout(a); bar.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = new TextView(a); t.setText(title); t.setTextSize(17); t.setTextColor(h.text()); t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); t.setSingleLine(true); t.setEllipsize(TextUtils.TruncateAt.END); t.setPadding(h.dp(4), 0, h.dp(64), 0);
        bar.addView(close, new LayoutParams(h.dp(56), h.dp(56))); bar.addView(t, new LayoutParams(0, -2, 1f)); head.addView(bar, new FrameLayout.LayoutParams(-1, h.dp(56)));
        search = new SearchExpand(a, look, Lang.t("Search the files", "Dateien durchsuchen"), Gravity.END, q -> { query = q.toLowerCase(Locale.ROOT); fill(false); }); search.setVisibility(GONE);
        search.field.setOnKeyListener((v, code, e) -> { if (code != KeyEvent.KEYCODE_BACK || !search.isOpen()) return false; if (e.getAction() == KeyEvent.ACTION_UP) search.open(false); return true; });
        FrameLayout.LayoutParams sp = new FrameLayout.LayoutParams(-1, h.dp(46), Gravity.CENTER_VERTICAL); sp.setMargins(h.dp(56), 0, h.dp(8), 0); head.addView(search, sp); addView(head, new LayoutParams(-1, -2));
        choices = new FrameLayout(a); choices.setPadding(h.dp(12), h.dp(10), h.dp(12), h.dp(2)); addView(choices, new LayoutParams(-1, -2));
        list = new ListView(a); list.setDivider(null); list.setDividerHeight(h.dp(8)); list.setSelector(new ColorDrawable(0)); list.setCacheColorHint(0); list.setClipToPadding(false); list.setPadding(0, 0, 0, h.dp(24)); list.setItemsCanFocus(true); list.setOverScrollMode(OVER_SCROLL_IF_CONTENT_SCROLLS);
        list.setScrollBarStyle(SCROLLBARS_OUTSIDE_OVERLAY); list.setRecyclerListener(FileList.this::away); list.setAdapter(adapter);
        frame = new SkeletonFrame(a, look, SkeletonFrame.LIST, 7); LayoutParams p = new LayoutParams(-1, 0, 1f); p.setMargins(h.dp(12), h.dp(8), h.dp(12), 0); addView(frame, p);
        count(false);
    }

    /** One more kind that is only offered when there is something of it. To be called before {@link #show}. */
    void more(String name, String nothing) { int n = names.length + 1; names = java.util.Arrays.copyOf(names, n); none = java.util.Arrays.copyOf(none, n); first = java.util.Arrays.copyOf(first, n); top = java.util.Arrays.copyOf(top, n); names[n - 1] = name; none[n - 1] = nothing; }
    /** The files are known now, or they have changed. */
    void show(List<List<Object>> lists) {
        all = lists; int many = 0; for (int k = 0; k < names.length; k++) many += files(k); if (many < MANY && search.isOpen()) search.open(false); search.setVisibility(many >= MANY ? VISIBLE : GONE);
        if (!chosen && files(kind) == 0) for (int k = 0; k < names.length; k++) if (files(k) > 0) { kind = k; break; }
        loaded = true; count(true); fill(true); if (frame.loading()) { frame.show(list); list.setLayoutParams(new FrameLayout.LayoutParams(-1, -1)); }
    }
    /** The window is closed: nothing that is still being fetched may touch a row any more. */
    void close() { for (AtomicBoolean f : live) f.set(true); live.clear(); }
    int kind() { return kind; }
    void pick(int k) { chosen = true; tabs.select(k); go(k); }

    private int files(int k) { int n = 0; for (Object o : all.get(k)) if (!(o instanceof Extra)) n++; return n; }
    /** The kinds with their numbers. They are only built again when a number has changed. */
    private void count(boolean known) {
        String[] labels = new String[names.length]; for (int k = 0; k < names.length; k++) labels[k] = known ? names[k] + " " + files(k) : names[k];
        String now = TextUtils.join("|", labels); if (now.equals(counted)) return; counted = now;
        tabs = CreateStudio.fit(new PillTabs(a, look, labels, kind, k -> { chosen = true; go(k); })); choices.removeAllViews(); choices.addView(tabs, new FrameLayout.LayoutParams(-1, -2));
    }
    /** Every kind keeps the place it was scrolled to. */
    private void go(int k) {
        if (k == kind) return; View v = list.getChildAt(0); first[kind] = list.getFirstVisiblePosition(); top[kind] = v == null ? 0 : v.getTop() - list.getPaddingTop();
        kind = k; if (loaded) { fill(false); list.setSelectionFromTop(query.isEmpty() ? first[k] : 0, query.isEmpty() ? top[k] : 0); }
    }
    private boolean fits(Object o) { if (o instanceof Extra) return false; String w = words.of(o).toLowerCase(Locale.ROOT); for (String part : query.split("\\s+")) if (!w.contains(part)) return false; return true; }
    private void fill(boolean stay) {
        if (!loaded) return; seen.clear(); places.clear(); int n = 0;
        for (Object o : all.get(kind)) { boolean file = !(o instanceof Extra); if (query.isEmpty() || fits(o)) { seen.add(o); places.add(n); } if (file) n++; }
        if (seen.isEmpty()) {
            if (query.isEmpty()) seen.add(new Extra(none[kind], false, null));
            else {
                seen.add(new Extra(Lang.t("Nothing here matches “" + query + "”.", "Nichts hier passt zu „" + query + "“."), false, null));
                for (int k = 0; k < names.length; k++) { int found = 0; for (Object o : all.get(k)) if (fits(o)) found++; if (found > 0) { final int to = k; seen.add(new Extra(names[k] + ": " + found, false, () -> pick(to))); } }
            }
            while (places.size() < seen.size()) places.add(0);
        }
        adapter.notifyDataSetChanged(); if (!stay && !query.isEmpty()) list.setSelection(0);
    }

    private void away(View v) { Object t = v.getTag(); if (t instanceof AtomicBoolean) { ((AtomicBoolean) t).set(true); live.remove(t); } }
    private final BaseAdapter adapter = new BaseAdapter() {
        @Override public int getCount() { return seen.size(); }
        @Override public Object getItem(int i) { return seen.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { return false; }        // a row takes its taps itself
        @Override public View getView(int i, View old, ViewGroup parent) {
            if (old != null) away(old); Object o = seen.get(i); View v;
            if (o instanceof Extra) v = extra((Extra) o); else { AtomicBoolean gone = new AtomicBoolean(false); live.add(gone); v = rows.row(kind, o, places.get(i), gone); v.setTag(gone); }
            v.setLayoutParams(new AbsListView.LayoutParams(-1, -2)); return v;
        }
    };
    private View extra(Extra e) {
        TextView t = new Icons.Label(a); t.setText(e.text); t.setTextSize(e.act != null ? 15 : e.head ? 13 : 14); t.setTextColor(e.act != null ? h.accent() : h.secondary()); t.setLineSpacing(h.dp(2), 1f);
        if (e.act == null) { t.setPadding(h.dp(6), h.dp(e.head ? 14 : 18), h.dp(6), h.dp(e.head ? 2 : 6)); return t; }
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); t.setGravity(Gravity.CENTER_VERTICAL); t.setMinHeight(h.dp(52)); t.setPadding(h.dp(16), h.dp(8), h.dp(16), h.dp(8)); t.setFocusable(true); t.setBackground(card(look, h.surface(), h.dp(16))); t.setOnClickListener(v -> e.act.run()); return t;
    }
    private static RippleDrawable card(Motion.Look look, int color, float round) { return new RippleDrawable(ColorStateList.valueOf(look.accent & 0x00FFFFFF | 0x33000000), shape(color, round), shape(Color.WHITE, round)); }
    private static GradientDrawable shape(int color, float round) { GradientDrawable g = new GradientDrawable(); g.setColor(color); g.setCornerRadius(round); return g; }

    /** One row: a card with a square at its left, the name, a line below it, and room for keys at the right. */
    static final class Line extends LinearLayout {
        final TextView name, under; private final FrameLayout square; private final Viewer.Host h; private final Motion.Look look;
        Line(Activity a, Viewer.Host host, String title, String below) {
            super(a); h = host; look = Motion.Look.of(Color.luminance(h.background()) > 0.5f); setGravity(Gravity.CENTER_VERTICAL); setMinimumHeight(h.dp(SIZE)); setFocusable(true); setBackground(card(look, h.surface(), h.dp(16))); setClipToOutline(true);
            square = new FrameLayout(a); addView(square, new LayoutParams(h.dp(SIZE), h.dp(SIZE)));
            LinearLayout texts = new LinearLayout(a); texts.setOrientation(VERTICAL); texts.setPadding(h.dp(12), 0, h.dp(4), 0);
            name = new TextView(a); name.setText(title); name.setTextSize(15); name.setTextColor(h.text()); name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE); texts.addView(name);
            under = new TextView(a); under.setText(below); under.setTextSize(12.5f); under.setTextColor(h.secondary()); under.setSingleLine(true); under.setEllipsize(TextUtils.TruncateAt.END); under.setPadding(0, h.dp(2), 0, 0); texts.addView(under);
            addView(texts, new LayoutParams(0, -2, 1f));
        }
        /** The square shows a picture of the file; the soft light stands there until it has come. "dark": a white sign lies on it, which must be seen without a picture, too. */
        ImageView picture(boolean waits, boolean dark) { ImageView v = new ImageView(getContext()); Motion.Look l = dark ? Motion.Look.DARK : look; v.setScaleType(ImageView.ScaleType.CENTER_CROP); v.setBackgroundColor(MotionMath.mixColor(l.surface, l.light ? 0xFF000000 : 0xFFFFFFFF, l.light ? 0.09f : 0.1f)); if (waits) Shimmer.wait(v, l, 0); square.addView(v, new FrameLayout.LayoutParams(-1, -1)); return v; }
        /** A small sign in the square: alone on its own ground, or on top of the picture. */
        TextView sign(String text, float size, int color, int ground) { TextView v = new GenKey((Activity) getContext()); v.setText(text); v.setTextSize(size); v.setTextColor(color); v.setGravity(Gravity.CENTER); if (ground != 0) v.setBackgroundColor(ground); else v.setShadowLayer(4f, 0f, 0f, Color.BLACK); square.addView(v, new FrameLayout.LayoutParams(-1, -1)); return v; }
    }
}
