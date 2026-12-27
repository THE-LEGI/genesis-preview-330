package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Update 78: a window with a list that has to be read first. It opens at once with the shape of its rows, the rows then
 * take their place; a longer list gets a magnifier beside its title. When another window that was opened from here is
 * closed again, the list reads itself anew, so what was removed there is gone here too.
 */
final class ListWindow {
    /** One line of the list. {@code strong}: it wants to be noticed (not read yet, chosen, running). {@code about} null: this line only tells something. */
    static final class Item {
        final int icon; final CharSequence title, detail; final boolean strong; final Object about;
        Item(int icon, CharSequence title, CharSequence detail, boolean strong, Object about) { this.icon = icon; this.title = title; this.detail = detail == null ? "" : detail; this.strong = strong; this.about = about; }
    }
    interface Chosen { void chosen(Item item, View row); }
    /** What the three dots at the end of a row offer. The menu opens out of them. */
    interface More { void more(Item item, View dots); }
    /** Reads the list and hands it to {@link #show}, at once or later. */
    interface Reads { void read(ListWindow window); }

    private static final int SEARCH_FROM = 12, NEAR = 12;
    private static final Motion.Look LOOK = Motion.Look.DARK;                 // the windows of Gen are dark in both looks

    private final Activity a; private final String empty; private final Chosen chosen; private final Reads reads;
    private final List<Item> all = new ArrayList<>(), shown = new ArrayList<>(); private final Lines lines = new Lines();
    private final SkeletonFrame frame; private final ListView list; private final TextView none; private final SearchExpand search; private final TextView name; private String query = "";
    /** A long list comes in parts: what reads the next one (null: this is all), whether that goes on now, and how much was there before the window was covered. */
    private Reads next; private boolean asking; private int before; private List<Item> gathered; private More more;
    /** The window itself. Available as soon as {@link #open} has returned. */
    AlertDialog dialog;

    /**
     * Shows the window and starts reading.
     * @param b      a builder of Gen; more buttons may be set already, "Close" is added when there is no other way out
     * @param empty  what stands there when the list has no entry
     * @param chosen null for a list that only tells something
     */
    static ListWindow open(Activity a, AlertDialog.Builder b, String title, String empty, Chosen chosen, Reads reads) { ListWindow w = new ListWindow(a, b, title, empty, chosen, reads); reads.read(w); return w; }

    private ListWindow(Activity a, AlertDialog.Builder b, String title, String empty, Chosen chosen, Reads reads) {
        this.a = a; this.empty = empty; this.chosen = chosen; this.reads = reads;
        FrameLayout head = new FrameLayout(a); head.setPadding(px(22), px(16), px(16), px(4)); name = Cards.text(a, title, 20, LOOK.text); name.setTypeface(Cards.medium()); name.setMaxLines(2); name.setEllipsize(TextUtils.TruncateAt.END);
        FrameLayout.LayoutParams n = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL); n.setMarginEnd(px(52)); head.addView(name, n);
        search = new SearchExpand(a, LOOK, Lang.t("Search", "Suchen"), Gravity.END, q -> { query = q.trim().toLowerCase(Locale.ROOT); fill(); }).over(name); search.setVisibility(View.GONE); head.addView(search, new FrameLayout.LayoutParams(-1, px(46), Gravity.CENTER_VERTICAL)); head.setMinimumHeight(px(66));
        list = new ListView(a); list.setAdapter(lines); list.setDivider(null); list.setDividerHeight(0); list.setSelector(Cards.touch(a, LOOK, 0, Cards.SMALL)); list.setVerticalScrollBarEnabled(true); list.setClipToPadding(false);
        list.setOnItemClickListener((p, v, i, id) -> { if (chosen != null && i < shown.size() && shown.get(i).about != null) { Origin.from(v); chosen.chosen(shown.get(i), v); } });
        list.setOnItemLongClickListener((p, v, i, id) -> { if (more == null || i >= shown.size()) return false; more.more(shown.get(i), v); return true; });
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener() {
            @Override public void onScrollStateChanged(android.widget.AbsListView v, int state) {}
            @Override public void onScroll(android.widget.AbsListView v, int first, int seen, int total) { if (total > 0 && first + seen >= total - NEAR) part(); }
        });
        none = Cards.text(a, "", Cards.READ, LOOK.soft); none.setPadding(px(16), px(8), px(16), px(12)); none.setVisibility(View.GONE); none.setLineSpacing(0f, 1.12f);
        frame = new SkeletonFrame(a, LOOK, SkeletonFrame.ROWS, 4);
        LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.addView(frame, new LinearLayout.LayoutParams(-1, -2)); box.addView(none, new LinearLayout.LayoutParams(-1, -2));
        Place place = new Place(a); place.setPadding(px(6), 0, px(6), 0); place.addView(box, new FrameLayout.LayoutParams(-1, -2));
        dialog = b.setCustomTitle(head).setView(place).create(); OPEN.put(dialog, this); dialog.show();
        final Window w = dialog.getWindow(); if (w != null) { w.clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM); w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN); }      // the field stands in the title, where Android expects no typing
    }
    private int px(float dp) { return Cards.px(a, dp); }

    /** The rows get three dots at their end. Call it right after {@link #open}. */
    void more(More m) { more = m; lines.notifyDataSetChanged(); }

    /** The list has been read, for the first time or again. */
    void show(List<Item> items) { show(items, null); }
    /** Only the first part of a long list. {@code next} reads the following one and hands it to {@link #add}; it is called when the end comes near, and while a search needs the rest. */
    void show(List<Item> items, Reads next) {
        this.next = next; asking = false; if (next != null && items.size() < before) { gathered = new ArrayList<>(items); part(); return; }          // read again: first as much as stood here before, so nothing jumps
        before = 0; gathered = null; all.clear(); all.addAll(items); shown();
    }
    void add(List<Item> items, Reads next) {
        this.next = next; asking = false;
        if (gathered != null) { gathered.addAll(items); List<Item> now = gathered; if (next != null && now.size() < before) { part(); return; } show(now, next); return; }
        all.addAll(items); shown();
    }
    private void shown() { full(); if (all.size() >= SEARCH_FROM) search.setVisibility(View.VISIBLE); fill(); if (frame.loading()) { frame.show(list); RowGlide.on(list, LOOK); } }
    private void part() { if (next == null || asking) return; asking = true; next.read(this); }
    /** This button makes sense only while the list has entries. */
    void only(int button) { full = button; full(); }
    private int full; private void full() { android.widget.Button b = full == 0 ? null : dialog.getButton(full); if (b != null) b.setVisibility(all.isEmpty() ? View.GONE : View.VISIBLE); }
    /** Another title, for example with the number of entries. */
    void title(String text) { name.setText(text); }
    boolean loading() { return frame.loading(); }
    /** Something in the list was changed from here: it reads itself again. */
    void again() { before = next == null ? 0 : all.size(); reads.read(this); }
    void close() { try { dialog.dismiss(); } catch (RuntimeException ignored) {} }
    private static final java.util.Map<android.content.DialogInterface, ListWindow> OPEN = new java.util.WeakHashMap<>();
    /** Something was changed from somewhere else: every list that can be seen reads itself again. One that is covered does it when it comes back. */
    static void all() { for (ListWindow w : new ArrayList<>(OPEN.values())) if (w.dialog.isShowing() && w.list.isShown() && !w.frame.loading() && !w.asking) w.again(); }
    /** For the key listener of the window: the phone's back arrow closes an open search first. True: it did, and nothing else shall happen. */
    static boolean back(android.content.DialogInterface d) { ListWindow w = OPEN.get(d); if (w == null || !w.search.isOpen()) return false; w.search.open(false); return true; }

    private void fill() {
        if (!query.isEmpty() && list.getHeight() > 0) list.setMinimumHeight(list.getHeight());                 // the window keeps its size while the owner types
        else if (query.isEmpty()) list.setMinimumHeight(0);
        shown.clear(); String[] words = query.isEmpty() ? new String[0] : query.split("\\s+");
        for (Item i : all) { String text = (i.title + " " + i.detail).toLowerCase(Locale.ROOT); boolean fits = true; for (String w : words) fits &= text.contains(w); if (fits) shown.add(i); }
        lines.notifyDataSetChanged(); boolean nothing = shown.isEmpty(), rest = next != null && !query.isEmpty();
        none.setText(all.isEmpty() ? empty : rest ? Lang.t("I still look…", "Ich suche noch…") : Lang.t("Nothing found.", "Nichts gefunden.")); none.setVisibility(nothing ? View.VISIBLE : View.GONE); if (rest) part();
    }

    /** A thin line above a row, as far in as its words. Drawn here, because Android leaves it out in a list that cannot be tapped. */
    private Drawable hair() { LayerDrawable l = new LayerDrawable(new Drawable[]{new ColorDrawable(LOOK.edge)}); l.setLayerHeight(0, Math.max(1, px(1))); l.setLayerGravity(0, Gravity.TOP | Gravity.FILL_HORIZONTAL); l.setLayerInsetRelative(0, px(Cards.SIDE + Icons.BIG + Cards.SIDE), 0, px(Cards.SIDE), 0); return l; }

    private final class Lines extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { return chosen != null && i < shown.size() && shown.get(i).about != null; }
        @Override public View getView(int i, View old, ViewGroup parent) {
            final Item item = shown.get(i); Cards.Row r = old instanceof Cards.Row ? (Cards.Row) old : null;
            if (r == null) { r = new Cards.Row(a, LOOK, R.drawable.ic_info, "", "", more != null ? dots() : chosen == null ? Cards.none(a) : null); }
            boolean opens = chosen != null && item.about != null; int first = opens ? 4 : 40, second = opens ? 3 : 40; if (r.title.getMaxLines() != first) { r.title.setMaxLines(first); r.title.setEllipsize(TextUtils.TruncateAt.END); r.detail.setMaxLines(second); r.detail.setEllipsize(TextUtils.TruncateAt.END); }      // what cannot be opened is shown completely
            if (chosen != null) r.getChildAt(r.getChildCount() - 1).setVisibility(opens ? View.VISIBLE : View.INVISIBLE);
            r.setBackground(i == 0 ? null : hair()); r.name(item.title); r.say(item.detail); r.title.setTypeface(item.strong ? Cards.medium() : null);
            if (r.sign != null) { r.sign.setVisibility(item.icon == 0 ? View.GONE : View.VISIBLE); if (item.icon != 0) r.sign.setImageDrawable(Icons.sized(Icons.of(a, item.icon, item.strong ? LOOK.accent : LOOK.soft, Icons.BIG))); }
            if (more != null) { View dots = r.getChildAt(r.getChildCount() - 1); dots.setOnClickListener(v -> more.more(item, v)); dots.setContentDescription(Lang.t("More about ", "Mehr zu ") + item.title); }
            return r;
        }
        /** The dots must not take the focus, otherwise Android gives the row itself no tap any more. */
        private View dots() { android.widget.ImageView v = Icons.view(a, R.drawable.ic_dots_three_vertical, LOOK.soft, Icons.MID); v.setMinimumWidth(px(48)); v.setMinimumHeight(px(48)); v.setClickable(true); v.setFocusable(false); v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES); v.setBackground(Cards.touch(a, LOOK, 0, 24)); return v; }
    }

    /** At most two thirds of the screen high. Notices when the window comes back after another one covered it. */
    @SuppressLint("ViewConstructor")
    private final class Place extends FrameLayout {
        private boolean hidden;
        Place(Context c) { super(c); }
        @Override protected void onMeasure(int w, int h) { int most = Math.round(getResources().getDisplayMetrics().heightPixels * 0.64f), room = MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED ? most : Math.min(most, MeasureSpec.getSize(h)); super.onMeasure(w, MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST)); }
        @Override public void onVisibilityAggregated(boolean seen) { super.onVisibilityAggregated(seen); if (!seen) hidden = true; else if (hidden) { hidden = false; if (!frame.loading()) again(); } }
    }
}
