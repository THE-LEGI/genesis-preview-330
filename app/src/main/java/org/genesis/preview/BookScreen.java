package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TableLayout;
import android.widget.TableRow;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: the page "Offline knowledge": the books on the memory card, the ones that can be loaded, a field to look something up in all
 * of them, and a quiet window to read a page. Everything slow (the card, the internet, Python) runs beside the screen.
 */
final class BookScreen {
    private BookScreen() {}
    /** A test puts made-up books and a made-up catalogue in their place. */
    static Head head = Head.PYTHON;
    static BookPacks.Web web = BookPacks.HTTPS;
    private static final long DAY = 24 * 3600_000L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    /** @param online whether the owner allows web access; without it books can be read but not loaded
     *  @param changed runs when the page closes, because Gen may know more or less than before */
    static void open(Activity a, Motion.Look look, int ground, boolean online, Runnable changed) {
        if (a == null || a.isFinishing()) return;
        final Page p = new Page(a, look, ground, online); show(p.dialog, p.frame, look, ground);
        BookService.WATCHERS.add(p.watcher);
        p.dialog.setOnDismissListener(d -> { p.end(); BookService.WATCHERS.remove(p.watcher); Viewer.track(p.dialog, false); if (changed != null) changed.run(); });
        p.dialog.setOnKeyListener((d, code, e) -> { if (code != KeyEvent.KEYCODE_BACK || p.field.length() == 0) return false; if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) p.field.setText(""); return true; });
        Origin.page(p.dialog); p.dialog.show(); p.read();
    }
    /** Opens one page of a book, for example from the source of an answer. */
    static void read(Activity a, Motion.Look look, int ground, String file, String path, String chapter) {
        if (a == null || a.isFinishing()) return;
        final Reader r = new Reader(a, look, ground); show(r.dialog, r.frame, look, ground);
        r.dialog.setOnDismissListener(d -> { r.end(); Viewer.track(r.dialog, false); });
        r.dialog.setOnKeyListener((d, code, e) -> { if (code != KeyEvent.KEYCODE_BACK || !r.find.isOpen()) return false; if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) r.find.open(false); return true; });
        Origin.page(r.dialog); r.dialog.show(); r.load(file, path, chapter);
    }
    private static void show(Dialog d, View frame, Motion.Look look, int ground) {
        d.setContentView(frame); MusicScreen.insets(frame); Window w = d.getWindow(); if (w == null) return;
        w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new ColorDrawable(ground));
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); Viewer.immerse(w); Viewer.track(d, true);
        if (look.light) { View v = w.getDecorView(); v.setSystemUiVisibility(v.getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0)); }
    }

    // ---- small parts both windows use ----

    private static JSONObject data(Object... pairs) { JSONObject o = new JSONObject(); try { for (int i = 0; i + 1 < pairs.length; i += 2) o.put(String.valueOf(pairs[i]), pairs[i + 1]); } catch (JSONException ignored) {} return o; }
    /** Asks Python; an answer with an error becomes one. */
    private static JSONObject ask(String command, JSONObject data) throws Exception { JSONObject r = head.ask(command, data); if (!r.optBoolean("ok", true) || r.has("error")) throw new IOException(r.optString("error", "")); return r; }
    private static ImageView button(Context c, Motion.Look k, int icon, String says, View.OnClickListener tap) {
        ImageView v = Icons.view(c, icon, k.text, Icons.BIG); int p = Cards.px(c, 12); v.setPadding(p, p, p, p); v.setBackground(Cards.touch(c, k, 0x00000000, 24)); v.setContentDescription(says); v.setOnClickListener(tap); return v;
    }
    private static LinearLayout.LayoutParams square(Context c) { return new LinearLayout.LayoutParams(Cards.px(c, 48), Cards.px(c, 48)); }
    private static LinearLayout.LayoutParams wide() { return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); }
    private static TextView words(Context c, Motion.Look k, CharSequence t) { TextView v = Cards.text(c, t, Cards.DETAIL, k.soft); v.setLineSpacing(0f, 1.15f); v.setPadding(Cards.px(c, Cards.SIDE), Cards.px(c, Cards.GAP), Cards.px(c, Cards.SIDE), Cards.px(c, Cards.GAP)); return v; }
    private static int sign(String kind) {
        switch (kind) {
            case "wiktionary": return R.drawable.ic_translate; case "wikivoyage": return R.drawable.ic_compass; case "ifixit": return R.drawable.ic_wrench; case "medicine": return R.drawable.ic_stethoscope;
            case "wikibooks": return R.drawable.ic_graduation_cap; case "devdocs": return R.drawable.ic_code; case "wikipedia": return R.drawable.ic_globe_simple; default: return R.drawable.ic_book_open;
        }
    }
    private static int sign(BookPacks.Pack p) { return sign(p.id.startsWith("medicine") ? "medicine" : p.id.endsWith("short") || p.id.endsWith("simple") ? "" : p.category); }
    private static String tongue(String language) { return "de".equals(language) ? Lang.t("German", "Deutsch") : "en".equals(language) ? Lang.t("English", "Englisch") : language.toUpperCase(Locale.ROOT); }

    // ---- the page with the books ----------------------------------------------------------------------------------------

    /** What the catalogue said last about a pack: only for the eyes. When a book is loaded, everything is looked up again. */
    private static final class Known { String month = ""; long bytes; int parts; }

    @SuppressLint("ViewConstructor")
    private static final class Page {
        final Activity a; final Motion.Look k; final boolean online; final Dialog dialog; final FrameLayout frame; final LinearLayout list; final ScrollView scroll; final EditText field; final ImageView clear;
        final SharedPreferences kept; final ExecutorService work = Executors.newSingleThreadExecutor(), net = Executors.newSingleThreadExecutor(); final Runnable watcher = this::moved, look = this::search;
        /** The bars that are on the screen, so that a new number changes them in place. */
        final Map<String, Cards.Row> rows = new HashMap<>(); final Map<String, ProgressButton> bars = new HashMap<>();
        JSONArray books; List<BookPacks.Ticket> half = new ArrayList<>(); String trouble = "", catalog = ""; Set<String> busy = Collections.emptySet(); int asked; boolean closed, looking;

        Page(Activity a, Motion.Look k, int ground, boolean online) {
            this.a = a; this.k = k; this.online = online; dialog = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); kept = a.getSharedPreferences("genesis_books", Context.MODE_PRIVATE);
            frame = new FrameLayout(a); frame.setBackgroundColor(ground); LinearLayout all = new LinearLayout(a); all.setOrientation(LinearLayout.VERTICAL); frame.addView(all);
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(px(Cards.SIDE), px(Cards.GAP), px(4), 0);
            top.addView(Cards.title(a, k, Lang.t("Offline knowledge", "Offline-Wissen")), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); top.addView(button(a, k, R.drawable.ic_x, Lang.t("Close", "Schließen"), v -> dialog.dismiss()), square(a)); all.addView(top);

            LinearLayout box = new LinearLayout(a); box.setGravity(Gravity.CENTER_VERTICAL); box.setBackground(Cards.shape(a, k.surface, 24)); box.setPadding(px(14), 0, 0, 0);
            box.addView(Icons.view(a, R.drawable.ic_magnifying_glass, k.soft, Icons.MID), new LinearLayout.LayoutParams(px(20), px(20)));
            field = new EditText(a); field.setHint(Lang.t("Look something up", "Etwas nachschlagen")); field.setSingleLine(true); field.setTextSize(Cards.READ); field.setTextColor(k.text); field.setHintTextColor(k.soft); field.setBackground(null); field.setPadding(px(10), 0, 0, 0); field.setMinHeight(px(48));
            field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI | 0x1000000 /* no personal learning by the keyboard */);
            field.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int x, int y, int z) {}
                @Override public void onTextChanged(CharSequence s, int x, int y, int z) {}
                @Override public void afterTextChanged(Editable s) { clear.setVisibility(s.length() > 0 ? View.VISIBLE : View.INVISIBLE); MAIN.removeCallbacks(look); if (s.toString().trim().isEmpty()) look.run(); else MAIN.postDelayed(look, 260); }
            });
            field.setOnEditorActionListener((v, id, e) -> { MAIN.removeCallbacks(look); look.run(); keyboard(); return true; });
            box.addView(field, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)); clear = button(a, k, R.drawable.ic_x, Lang.t("Empty the field", "Feld leeren"), v -> field.setText("")); clear.setVisibility(View.INVISIBLE); box.addView(clear, square(a));
            LinearLayout.LayoutParams bp = wide(); bp.setMargins(px(Cards.SIDE), px(Cards.SMALL), px(Cards.SIDE), px(Cards.GAP)); all.addView(box, bp);

            scroll = new ScrollView(a); scroll.setFillViewport(true); scroll.setClipToPadding(false); list = new LinearLayout(a); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(px(Cards.SIDE), 0, px(Cards.SIDE), px(Cards.GROUP)); scroll.addView(list);
            all.addView(scroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)); list.addView(new SkeletonFrame(a, k, SkeletonFrame.ROWS, 6), wide());
        }
        private int px(float dp) { return Cards.px(a, dp); }
        private void keyboard() { InputMethodManager m = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE); if (m != null) m.hideSoftInputFromWindow(field.getWindowToken(), 0); field.clearFocus(); }
        void end() { closed = true; MAIN.removeCallbacks(look); work.shutdownNow(); net.shutdownNow(); }
        private void on(ExecutorService where, Runnable r) { if (closed) return; try { where.execute(r); } catch (java.util.concurrent.RejectedExecutionException late) { /* the page is closed */ } }
        private void back(Runnable r) { MAIN.post(() -> { if (!closed) r.run(); }); }

        // ---- what is there ----

        /** Reads the card anew and shows it. */
        void read() {
            on(work, () -> {
                JSONArray found = null; String wrong = ""; File folder = BookService.folder(a); List<BookPacks.Ticket> open = BookPacks.unfinished(folder);
                try { ask("books_folder", data("folder", folder.getPath())); found = ask("books_list", data()).optJSONArray("books"); } catch (Exception e) { wrong = e.getMessage() == null ? "" : e.getMessage(); }
                final JSONArray list = found == null ? new JSONArray() : found; final String why = wrong; back(() -> { books = list; half = open; trouble = why; if (field.getText().toString().trim().isEmpty()) build(); lookUp(false); });
            });
        }
        /** Asks the catalogue for sizes and dates, at most once a day. */
        private void lookUp(boolean again) {
            if (!online || looking || !again && System.currentTimeMillis() - kept.getLong("time", 0) < DAY) return;
            looking = true; note();
            on(net, () -> {
                Map<String, List<BookPacks.Entry>> pages = new HashMap<>(); int bad = 0; SharedPreferences.Editor e = kept.edit();
                for (BookPacks.Pack p : BookPacks.ALL) {
                    if (closed) return; String key = p.category + "/" + p.language;
                    if (!pages.containsKey(key)) try { pages.put(key, BookPacks.books(web, p.category, p.language)); } catch (IOException | RuntimeException none) { pages.put(key, null); if (++bad == 1 && pages.size() == 1) break; }
                    List<BookPacks.Entry> all = pages.get(key); if (all == null) continue; Known n = new Known(); for (BookPacks.Entry x : BookPacks.newest(p, all)) if (x != null) { n.parts++; n.bytes += x.size; if (x.month().compareTo(n.month) > 0) n.month = x.month(); }
                    e.putString(p.id, n.month + "|" + n.bytes + "|" + n.parts);
                }
                if (bad == 0) e.putLong("time", System.currentTimeMillis()); e.apply(); final boolean failed = bad > 0;
                back(() -> { looking = false; catalog = failed ? Lang.t("Kiwix does not answer right now, so sizes may be missing.", "Kiwix antwortet gerade nicht, deshalb können Größen fehlen.") : ""; if (field.getText().toString().trim().isEmpty()) build(); });
            });
        }
        private Known known(BookPacks.Pack p) { String[] s = kept.getString(p.id, "").split("\\|"); if (s.length < 3) return null; Known n = new Known(); n.month = s[0]; try { n.bytes = Long.parseLong(s[1]); n.parts = Integer.parseInt(s[2]); } catch (NumberFormatException e) { return null; } return n; }

        /** The files of one pack that are on the card. */
        private List<JSONObject> own(BookPacks.Pack p) { List<JSONObject> out = new ArrayList<>(); for (int i = 0; i < books.length(); i++) { JSONObject b = books.optJSONObject(i); if (b != null && BookPacks.part(p, b.optString("file")) >= 0) out.add(b); } return out; }
        private long begun(BookPacks.Pack p) { long n = -1; for (BookPacks.Ticket t : half) if (BookPacks.part(p, t.file()) >= 0) n = Math.max(0, n) + BookPacks.part(BookService.folder(a), t.file()).length(); return n; }

        private void build() {
            final int y = scroll.getScrollY(); list.removeAllViews(); rows.clear(); bars.clear(); Set<String> now = new LinkedHashSet<>();
            list.addView(words(a, k, Lang.t("With books on your memory card I can look things up without internet. My answers then name the book and how old it is.", "Mit Büchern auf deiner Speicherkarte kann ich ohne Internet nachsehen. Meine Antworten nennen dann das Buch und seinen Stand.")));
            if (!trouble.isEmpty()) list.addView(words(a, k, trouble));
            List<BookPacks.Pack> loading = new ArrayList<>(), here = new ArrayList<>(), german = new ArrayList<>(), english = new ArrayList<>(); Set<String> named = new LinkedHashSet<>();
            for (BookPacks.Pack p : BookPacks.ALL) {
                List<JSONObject> own = own(p); for (JSONObject b : own) named.add(b.optString("file"));
                if (BookService.job(p.id) != null) { loading.add(p); now.add(p.id); } else if (begun(p) >= 0) loading.add(p); else if (!own.isEmpty()) here.add(p); else ("de".equals(p.language) ? german : english).add(p);
            }
            busy = now;
            if (!loading.isEmpty()) { list.addView(Cards.group(a, k, Lang.t("On its way", "Unterwegs"))); for (BookPacks.Pack p : loading) list.addView(loading(p), wide()); }
            boolean title = false;
            for (BookPacks.Pack p : here) { if (!title) { list.addView(Cards.group(a, k, Lang.t("On the card", "Auf der Karte"))); title = true; } list.addView(here(p), wide()); }
            for (int i = 0; i < books.length(); i++) { JSONObject b = books.optJSONObject(i); if (b == null || named.contains(b.optString("file"))) continue; if (!title) { list.addView(Cards.group(a, k, Lang.t("On the card", "Auf der Karte"))); title = true; } list.addView(other(b), wide()); }
            boolean de = Lang.german(); offers(de ? german : english, de); offers(de ? english : german, !de);
            note(); Cards.join(list); scroll.post(() -> scroll.scrollTo(0, y));
        }
        private void offers(List<BookPacks.Pack> some, boolean german) {
            if (some.isEmpty()) return; list.addView(Cards.group(a, k, german ? Lang.t("In German", "Auf Deutsch") : Lang.t("In English", "Auf Englisch")));
            for (BookPacks.Pack p : some) {
                Known n = known(p); TextView size = Cards.text(a, n == null || n.parts == 0 ? "" : BookPacks.size(n.bytes), Cards.DETAIL, k.soft); size.setMinWidth(px(24));
                Cards.Row r = new Cards.Row(a, k, sign(p), p.title(), p.more() + (n != null && n.parts == 0 ? " " + Lang.t("Not there at the moment.", "Gerade nicht da.") : ""), size); r.setOnClickListener(v -> offer(p, v)); list.addView(r, wide());
            }
        }
        /** Where the books come from, how much room is left, and when the sizes were looked up. */
        private void note() {
            View old = list.findViewWithTag("note"); File folder = BookService.folder(a), there = folder.exists() ? folder : folder.getParentFile(); long free = there == null ? 0 : there.getUsableSpace(), used = 0; if (books != null) for (int i = 0; i < books.length(); i++) used += books.optJSONObject(i).optLong("bytes");
            String s = (used > 0 ? Lang.t("Books: ", "Bücher: ") + BookPacks.size(used) + ". " : "") + (free > 0 ? Lang.t("Free: ", "Frei: ") + BookPacks.size(free) + ". " : "") + Lang.t("The books come from Kiwix, the free library for Wikipedia without internet (kiwix.org). I check every file before I use it.", "Die Bücher kommen von Kiwix, der freien Bibliothek für Wikipedia ohne Internet (kiwix.org). Ich prüfe jede Datei, bevor ich sie benutze.")
                + (!online ? " " + Lang.t("Web access is off, so I cannot load new books.", "Der Webzugriff ist aus, deshalb kann ich keine neuen Bücher laden.") : looking ? " " + Lang.t("I am looking up sizes and dates…", "Ich sehe gerade nach Größen und Daten…") : catalog.isEmpty() ? "" : " " + catalog)
                + "\n\n" + Lang.t("You can put your own .zim files here: ", "Eigene .zim-Dateien kannst du hierhin legen: ") + folder.getPath();
            TextView v = old instanceof TextView ? (TextView) old : words(a, k, ""); v.setTag("note"); v.setText(s); v.setTextSize(Cards.LABEL + 1); if (old == null) { LinearLayout.LayoutParams p = wide(); p.topMargin = px(Cards.GROUP); list.addView(v, p); }
        }

        // ---- one row ----

        private Cards.Row loading(final BookPacks.Pack p) {
            final BookService.Job j = BookService.job(p.id); final long there = begun(p); final boolean runs = j != null;
            String say = runs ? j.words() : (BookService.trouble(p.id) == null ? "" : BookService.trouble(p.id) + " ") + (there > 1_000_000 ? BookPacks.size(there) + Lang.t(" are already loaded.", " sind schon geladen.") : Lang.t("Not loaded yet.", "Noch nicht geladen."));
            View end = runs ? button(a, k, R.drawable.ic_x, Lang.t("Stop", "Anhalten"), v -> BookService.stop(p.id)) : button(a, k, R.drawable.ic_trash, Lang.t("Throw away what is loaded", "Geladenes verwerfen"), v -> discard(p, v));
            Cards.Row r = new Cards.Row(a, k, sign(p), name(p), say, end); ProgressButton b = new ProgressButton(a, k, Lang.t("Continue", "Weiter"), true); r.under(b); rows.put(p.id, r); bars.put(p.id, b);
            if (runs) { b.start(); b.progress(j.waiting ? -1f : j.part()); } else b.setOnClickListener(v -> offer(p, v));
            return r;
        }
        private String name(BookPacks.Pack p) { return p.title() + ("devdocs".equals(p.category) ? "" : " · " + tongue(p.language)); }
        private Cards.Row here(final BookPacks.Pack p) {
            final List<JSONObject> own = own(p); long bytes = 0, pages = 0; String month = "", bad = null; for (JSONObject b : own) { bytes += b.optLong("bytes"); pages += b.optLong("pages"); String m = BookPacks.month(b.optString("file")); if (m.compareTo(month) > 0) month = m; if (b.has("problem")) bad = b.optString("problem"); }
            Known n = known(p); final boolean newer = n != null && n.parts > 0 && n.month.compareTo(month) > 0, less = p.names.length > 1 && n != null && own.size() < n.parts; final String facts = join(BookPacks.date(month), BookPacks.size(bytes), pages > 0 ? count(pages) : "");
            Cards.Row r = new Cards.Row(a, k, sign(p), name(p), bad != null ? bad : facts + (newer ? "\n" + Lang.t("There is a newer one: ", "Es gibt ein neueres: ") + BookPacks.date(n.month) : less ? "\n" + own.size() + Lang.t(" of ", " von ") + n.parts + Lang.t(" manuals are here.", " Handbüchern sind da.") : ""), null);
            r.setOnClickListener(v -> about(name(p), p.more() + "\n\n" + facts + ".", own, newer || less ? p : null, v)); return r;
        }
        private Cards.Row other(final JSONObject b) {
            String title = b.optString("title", ""); if (title.isEmpty()) title = b.optString("file"); final String name = title, facts = join(b.optString("language").isEmpty() ? "" : tongue(b.optString("language")), BookPacks.date(b.optString("day")), BookPacks.size(b.optLong("bytes")), b.optLong("pages") > 0 ? count(b.optLong("pages")) : "");
            Cards.Row r = new Cards.Row(a, k, b.has("problem") ? R.drawable.ic_warning : R.drawable.ic_book_open, name, b.has("problem") ? b.optString("problem") : facts, null); r.setOnClickListener(v -> about(name, (b.has("problem") ? b.optString("problem") + "\n\n" : "") + facts + ".\n" + b.optString("file"), Collections.singletonList(b), null, v)); return r;
        }
        private String count(long pages) { return String.format(Lang.german() ? Locale.GERMANY : Locale.US, "%,d", pages) + Lang.t(" pages", " Seiten"); }
        private String join(String... parts) { StringBuilder s = new StringBuilder(); for (String x : parts) if (x != null && !x.isEmpty()) s.append(s.length() > 0 ? " · " : "").append(x); return s.toString(); }

        // ---- windows ----

        private void offer(final BookPacks.Pack p, View from) {
            Origin.from(from); if (!online) { DialogStyle.builder(a).setTitle(p.title()).setMessage(p.more() + "\n\n" + Lang.t("Web access is off. Turn it on first, then I can load this book.", "Der Webzugriff ist aus. Schalte ihn zuerst ein, dann kann ich dieses Buch laden.")).setPositiveButton("OK", null).show(); return; }
            Known n = known(p); File folder = BookService.folder(a), there = folder.exists() ? folder : folder.getParentFile(); long free = there == null ? 0 : there.getUsableSpace(), begun = Math.max(0, begun(p)); boolean card = StorageHome.card(a) != null, mobile = BookService.mobile(a);
            String size = n == null || n.parts == 0 ? Lang.t("I look up the size and say it before anything large is loaded.", "Die Größe sehe ich nach, bevor ich etwas Großes lade.") : (n.month.isEmpty() ? "" : BookPacks.date(n.month) + ". ") + Lang.t("Size: ", "Größe: ") + BookPacks.size(n.bytes) + (begun > 1_000_000 ? Lang.t(", of which ", ", davon sind ") + BookPacks.size(begun) + Lang.t(" are here", " schon da") : "") + ".";
            boolean room = n == null || free >= n.bytes - begun + BookPacks.RESERVE;
            StringBuilder s = new StringBuilder(p.more()).append("\n\n").append(size).append(' ').append(Lang.t("Free: ", "Frei: ")).append(BookPacks.size(free)).append(card ? Lang.t(" on the memory card.", " auf der Speicherkarte.") : Lang.t(" on the phone (no memory card is in).", " auf dem Handy (es steckt keine Speicherkarte)."));
            if (!room) s.append("\n\n").append(Lang.t("That is not enough room.", "Der Platz reicht nicht.")); else if (mobile) s.append("\n\n").append(Lang.t("You are using mobile data right now. I wait for Wi-Fi unless you allow it.", "Du bist gerade über mobile Daten im Netz. Ich warte auf WLAN, außer du erlaubst es."));
            else if (n != null && n.bytes > 4_000_000_000L) s.append("\n\n").append(Lang.t("This takes a while. It goes on while Gen is closed, and after a break it continues where it stopped.", "Das dauert eine Weile. Es geht weiter, wenn Gen zu ist, und nach einer Pause macht es dort weiter, wo es war."));
            android.app.AlertDialog.Builder b = DialogStyle.builder(a).setTitle(name(p)).setMessage(s).setNegativeButton(room ? Lang.t("Cancel", "Abbrechen") : "OK", null);
            if (room) { b.setPositiveButton(mobile ? Lang.t("Load over Wi-Fi", "Über WLAN laden") : Lang.t("Load", "Laden"), (d, w) -> begin(p, false)); if (mobile) b.setNeutralButton(Lang.t("Mobile data too", "Auch mobile Daten"), (d, w) -> begin(p, true)); }
            b.show();
        }
        private void begin(BookPacks.Pack p, boolean mobile) { BookService.load(a, p.id, mobile); build(); }
        private void discard(final BookPacks.Pack p, View from) {
            Origin.from(from); DialogStyle.builder(a).setTitle(Lang.t("Throw away what is loaded?", "Geladenes verwerfen?")).setMessage(name(p) + "\n\n" + Lang.t("The part that is already here is deleted.", "Der Teil, der schon da ist, wird gelöscht.")).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null)
                .setPositiveButton(Lang.t("Delete", "Löschen"), (d, w) -> { File folder = BookService.folder(a); for (BookPacks.Ticket t : half) if (BookPacks.part(p, t.file()) >= 0) { BookPacks.part(folder, t.file()).delete(); BookPacks.note(folder, t.file()).delete(); } half = BookPacks.unfinished(folder); build(); }).show();
        }
        private void about(String title, String text, final List<JSONObject> files, final BookPacks.Pack newer, View from) {
            Origin.from(from); android.app.AlertDialog.Builder b = DialogStyle.builder(a).setTitle(title).setMessage(text).setNegativeButton(Lang.t("Close", "Schließen"), null).setPositiveButton(Lang.t("Delete", "Löschen"), (d, w) -> delete(files));
            if (newer != null && BookService.job(newer.id) == null) b.setNeutralButton(Lang.t("Load the newer one", "Neueres laden"), (d, w) -> offer(newer, from)); b.show();
        }
        /** The words "Deleted" may only stand there when it is true, so this runs at once: a book is one file and gone in a moment. */
        private void delete(List<JSONObject> files) {
            try { ask("books_close", data()); } catch (Exception ignored) { /* nothing was open */ }
            JSONArray left = new JSONArray(); Set<String> gone = new LinkedHashSet<>(); for (JSONObject f : files) { File x = new File(BookService.folder(a), new File(f.optString("file")).getName()); if (x.delete() || !x.exists()) gone.add(f.optString("file")); }
            for (int i = 0; i < books.length(); i++) if (!gone.contains(books.optJSONObject(i).optString("file"))) left.put(books.optJSONObject(i)); books = left; build();
        }

        // ---- the loading ----

        /** The service tells that something moved. Numbers change in place; only when a book comes or goes the list is built anew. */
        private void moved() {
            if (closed || books == null) return; boolean other = false; Set<String> now = new LinkedHashSet<>(); for (BookPacks.Pack p : BookPacks.ALL) if (BookService.job(p.id) != null) now.add(p.id);
            for (String id : now) { BookService.Job j = BookService.job(id); Cards.Row r = rows.get(id); ProgressButton b = bars.get(id); if (j == null || r == null || b == null || !b.running()) { other = true; continue; } r.say(j.words()); b.progress(j.waiting || !j.running ? -1f : j.part()); }
            if (other || !now.equals(busy)) { busy = now; read(); }
        }

        // ---- looking something up ----

        private void search() {
            final String q = field.getText().toString().trim(); final int mine = ++asked; if (q.isEmpty()) { if (books != null) build(); return; } if (q.length() < 2) return;
            on(work, () -> {
                if (mine != asked) return; JSONArray found = null; String wrong = "";
                try { ask("books_folder", data("folder", BookService.folder(a).getPath())); found = ask("book_search", data("query", q)).optJSONArray("pages"); } catch (Exception e) { wrong = e.getMessage() == null ? "" : e.getMessage(); }
                final JSONArray pages = found == null ? new JSONArray() : found; final String why = wrong; back(() -> { if (mine == asked) results(q, pages, why); });
            });
        }
        private void results(String q, JSONArray pages, String why) {
            list.removeAllViews(); rows.clear(); bars.clear(); scroll.scrollTo(0, 0);
            if (pages.length() == 0) { list.addView(words(a, k, !why.isEmpty() ? why : books != null && books.length() == 0 ? Lang.t("There is no book on the card yet. Load one first.", "Es ist noch kein Buch auf der Karte. Lade zuerst eins.") : Lang.t("My books have nothing about “", "Meine Bücher haben nichts über „") + q + Lang.t("”.", "“."))); return; }
            boolean text = false;
            for (int i = 0; i < pages.length(); i++) {
                final JSONObject x = pages.optJSONObject(i); if (x == null) continue; if (!text && "text".equals(x.optString("how"))) { text = true; if (i > 0) list.addView(Cards.group(a, k, Lang.t("Pages that speak about it", "Seiten, die davon sprechen"))); }
                String also = x.optString("also"); Cards.Row r = new Cards.Row(a, k, sign(x.optString("book").toLowerCase(Locale.ROOT)), x.optString("title"), x.optString("book") + (also.isEmpty() ? "" : " · " + also), null);
                r.setOnClickListener(v -> { keyboard(); Origin.from(v); BookScreen.read(a, k, ((ColorDrawable) frame.getBackground()).getColor(), x.optString("file"), x.optString("path"), ""); }); list.addView(r, wide());
            }
            Cards.join(list);
        }
    }

    // ---- the reading window ---------------------------------------------------------------------------------------------

    /** One thing below the other: a heading, a paragraph, a point of a list, a fact, a part of a table, or code. */
    private static final class Item { char kind; int level; String text = "", more = ""; List<String[]> cells; boolean first, last, bold; String plain() { return kind == 't' ? "" : text; } }

    private static final class Reader {
        final Activity a; final Motion.Look k; final Dialog dialog; final FrameLayout frame, body; final ListView list; final SearchExpand find; final TextView count; final LinearLayout top; final ImageView up, down, more;
        final ExecutorService work = Executors.newSingleThreadExecutor(); final List<Item> items = new ArrayList<>(); final List<Integer> hits = new ArrayList<>(); final Parts rows = new Parts(); String query = "", url = "", title = ""; int at = -1; boolean closed;

        Reader(Activity a, Motion.Look k, int ground) {
            this.a = a; this.k = k; dialog = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); frame = new FrameLayout(a); frame.setBackgroundColor(ground);
            LinearLayout all = new LinearLayout(a); all.setOrientation(LinearLayout.VERTICAL); frame.addView(all); top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(px(4), px(4), px(4), px(4));
            top.addView(button(a, k, R.drawable.ic_arrow_left, Lang.t("Back", "Zurück"), v -> dialog.dismiss()), square(a));
            find = new SearchExpand(a, k, Lang.t("Search in this page", "Auf dieser Seite suchen"), Gravity.END, this::search); top.addView(find, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            count = Cards.text(a, "", Cards.LABEL, k.soft); count.setPadding(px(8), 0, 0, 0); top.addView(count); up = button(a, k, R.drawable.ic_caret_down, Lang.t("The place before", "Stelle davor"), v -> go(-1)); up.setRotation(180f); down = button(a, k, R.drawable.ic_caret_down, Lang.t("The next place", "Nächste Stelle"), v -> go(1)); top.addView(up, square(a)); top.addView(down, square(a)); up.setVisibility(View.GONE); down.setVisibility(View.GONE);
            more = button(a, k, R.drawable.ic_list, Lang.t("Chapters", "Kapitel"), this::chapters); more.setVisibility(View.GONE); top.addView(more, square(a)); all.addView(top);
            body = new FrameLayout(a); all.addView(body, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)); SkeletonFrame s = new SkeletonFrame(a, k, SkeletonFrame.TEXT, 14); s.setPadding(px(20), px(12), px(20), 0); body.addView(s);
            list = new ListView(a); list.setDivider(null); list.setSelector(new ColorDrawable(0)); list.setPadding(0, px(4), 0, px(Cards.GROUP)); list.setClipToPadding(false); list.setAdapter(rows); list.setOnItemLongClickListener((x, v, i, id) -> copy(v, i));
        }
        private int px(float dp) { return Cards.px(a, dp); }
        void end() { closed = true; work.shutdownNow(); }

        void load(final String file, final String path, final String chapter) {
            work.execute(() -> {
                JSONObject page = null; String wrong = ""; try { ask("books_folder", data("folder", BookService.folder(a).getPath())); page = ask("book_page", data("file", file, "path", path)); } catch (Exception e) { wrong = e.getMessage() == null || e.getMessage().isEmpty() ? Lang.t("I cannot open this page.", "Ich kann diese Seite nicht öffnen.") : e.getMessage(); }
                final List<Item> made = page == null ? null : items(page); final JSONObject got = page; final String why = wrong;
                MAIN.post(() -> {
                    if (closed) return; body.removeAllViews(); if (got == null) { TextView v = words(a, k, why); v.setTextSize(Cards.READ); body.addView(v); return; }
                    items.addAll(made); url = got.optString("url"); title = got.optString("title"); body.addView(list); rows.notifyDataSetChanged(); boolean any = false; for (Item i : items) any |= i.kind == 'h'; more.setVisibility(any ? View.VISIBLE : View.GONE);
                    if (!chapter.isEmpty()) for (int i = 0; i < items.size(); i++) if (items.get(i).kind == 'h' && items.get(i).text.equalsIgnoreCase(chapter)) { final int to = i; list.post(() -> list.setSelectionFromTop(to, px(8))); break; }
                });
            });
        }
        /** The parts of the page as Python found them; rows of a table that follow each other stand in one piece. */
        private List<Item> items(JSONObject page) {
            List<Item> out = new ArrayList<>(); JSONArray blocks = page.optJSONArray("blocks"); Item head = new Item(); head.kind = 'T'; head.text = page.optString("title"); String month = BookPacks.date(page.optString("day")); head.more = page.optString("book") + (month.isEmpty() ? "" : " · " + Lang.t("as of ", "Stand ") + month) + Lang.t(" · offline", " · offline"); out.add(head); Item before = head;
            for (int i = 0; blocks != null && i < blocks.length(); i++) {
                JSONArray b = blocks.optJSONArray(i); if (b == null) continue; Item x = new Item(); x.kind = (b.optString(0) + "p").charAt(0);
                switch (x.kind) {
                    case 'h': x.level = b.optInt(1); x.text = b.optString(2); break;
                    case 'f': x.text = b.optString(1); x.more = b.optString(2); x.first = before.kind != 'f'; if (!x.first) before.last = false; x.last = true; break;
                    case 't': { JSONArray c = b.optJSONArray(1); int n = c == null ? 0 : Math.min(c.length(), 12); String[] cells = new String[n]; for (int j = 0; j < n; j++) cells[j] = c.optString(j); if (before.kind == 't' && before.cells.size() < 40 && !(b.optBoolean(2) && !before.bold)) { before.cells.add(cells); if (!b.optBoolean(2)) before.bold = false; continue; } x.cells = new ArrayList<>(); x.cells.add(cells); x.bold = x.first = b.optBoolean(2); break; }
                    case 'l': { String s = b.optString(1); while (s.startsWith("\u2003")) { x.level++; s = s.substring(1); } x.text = s; break; }
                    default: x.text = b.optString(1);
                }
                out.add(x); before = x;
            }
            Item end = new Item(); end.kind = 'E'; end.text = (page.optBoolean("whole", true) ? "" : Lang.t("The page is longer; this is its beginning. ", "Die Seite ist länger; das ist ihr Anfang. ")) + Lang.t("The authors and the license stand on the original page:", "Autoren und Lizenz stehen auf der Originalseite:"); end.more = page.optString("url"); if (!end.more.isEmpty() || !page.optBoolean("whole", true)) out.add(end); return out;
        }

        // ---- finding a place ----

        private void search(String q) {
            query = q.toLowerCase(Locale.ROOT); hits.clear(); at = -1; if (query.length() > 1) for (int i = 0; i < items.size(); i++) if (has(items.get(i))) hits.add(i);
            boolean on = query.length() > 1; more.setVisibility(on ? View.GONE : View.VISIBLE); up.setVisibility(on && hits.size() > 1 ? View.VISIBLE : View.GONE); down.setVisibility(up.getVisibility()); count.setText(on ? hits.isEmpty() ? Lang.t("not found", "nicht da") : "" : ""); rows.notifyDataSetChanged(); if (!hits.isEmpty()) go(1);
        }
        private boolean has(Item i) { if (i.kind == 't') { for (String[] r : i.cells) for (String c : r) if (c.toLowerCase(Locale.ROOT).contains(query)) return true; return false; } return i.text.toLowerCase(Locale.ROOT).contains(query) || i.kind == 'f' && i.more.toLowerCase(Locale.ROOT).contains(query); }
        private void go(int step) {
            if (hits.isEmpty()) return; if (at < 0) { int from = list.getFirstVisiblePosition(); at = 0; while (at < hits.size() - 1 && hits.get(at) < from) at++; } else at = (at + step + hits.size()) % hits.size();
            count.setText((at + 1) + "/" + hits.size()); list.setSelectionFromTop(hits.get(at), px(60)); rows.notifyDataSetChanged();
        }
        private void chapters(View from) {
            final List<Integer> places = new ArrayList<>(); List<CharSequence> names = new ArrayList<>(); for (int i = 0; i < items.size(); i++) { Item x = items.get(i); if (x.kind == 'h' && x.level < 4) { places.add(i); names.add((x.level > 2 ? "\u2003" : "") + x.text); } }
            Origin.from(from); DialogStyle.builder(a).setTitle(Lang.t("Chapters", "Kapitel")).setItems(names.toArray(new CharSequence[0]), (d, i) -> list.setSelectionFromTop(places.get(i), px(8))).setNegativeButton(Lang.t("Close", "Schließen"), null).show();
        }
        private boolean copy(View v, int i) {
            final Item x = items.get(i); Origin.menu(a, v, new String[]{Lang.t("Copy this part", "Diesen Teil kopieren"), Lang.t("Copy the whole page", "Ganze Seite kopieren")}, new Runnable[]{() -> clip(plain(x)), () -> { StringBuilder s = new StringBuilder(); for (Item y : items) s.append(plain(y)).append(y.kind == 'l' || y.kind == 'f' ? "\n" : "\n\n"); clip(s.toString().trim()); }}); return true;
        }
        private String plain(Item x) { if (x.kind == 'f') return x.text + ": " + x.more; if (x.kind == 'l') return "• " + x.text; if (x.kind == 'E' || x.kind == 'T') return x.text + "\n" + x.more; if (x.kind != 't') return x.text; StringBuilder s = new StringBuilder(); for (String[] r : x.cells) s.append(TextUtils.join(" | ", r)).append('\n'); return s.toString().trim(); }
        private void clip(String s) { android.content.ClipboardManager m = (android.content.ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE); if (m != null) m.setPrimaryClip(android.content.ClipData.newPlainText(title, s)); }

        // ---- the page itself ----

        private CharSequence marked(String s, int item) {
            if (query.length() < 2) return s; String low = s.toLowerCase(Locale.ROOT); int from = low.indexOf(query); if (from < 0 || low.length() != s.length()) return s; SpannableString out = new SpannableString(s); boolean here = at >= 0 && at < hits.size() && hits.get(at) == item;
            for (int n = 0; from >= 0 && n < 200; n++, from = low.indexOf(query, from + query.length())) { out.setSpan(new BackgroundColorSpan(here ? k.accent : MotionMath.alpha(k.accent, 0.35f)), from, from + query.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); if (here) out.setSpan(new ForegroundColorSpan(k.onAccent), from, from + query.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
            return out;
        }
        private final class Parts extends BaseAdapter {
            private static final String KINDS = "ThplftcE";
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int i) { return items.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public int getViewTypeCount() { return KINDS.length(); }
            @Override public int getItemViewType(int i) { return Math.max(0, KINDS.indexOf(items.get(i).kind)); }
            @Override public boolean areAllItemsEnabled() { return false; }
            @Override public boolean isEnabled(int i) { return true; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                Item x = items.get(i); View v = old != null ? old : make(x.kind); int side = px(20);
                switch (x.kind) {
                    case 'f': { TextView[] two = (TextView[]) v.getTag(); two[0].setText(marked(x.text, i)); two[1].setText(marked(x.more, i)); float t = x.first ? px(Cards.CARD) : 0, b = x.last ? px(Cards.CARD) : 0; GradientDrawable g = new GradientDrawable(); g.setColor(k.surface); g.setCornerRadii(new float[]{t, t, t, t, b, b, b, b}); ((ViewGroup) v).getChildAt(0).setBackground(g); v.setPadding(px(Cards.SIDE), x.first ? px(Cards.GAP) : 0, px(Cards.SIDE), x.last ? px(Cards.SMALL) : 0); break; }
                    case 't': table((TableLayout) v.getTag(), x, i); break;
                    case 'T': case 'E': { TextView[] two = (TextView[]) v.getTag(); two[0].setText(x.kind == 'T' ? marked(x.text, i) : x.text); two[1].setText(x.more); two[1].setVisibility(x.more.isEmpty() ? View.GONE : View.VISIBLE); break; }
                    default: {
                        TextView t = (TextView) v.getTag(); t.setText(marked(x.kind == 'l' ? "•\u2002" + x.text : x.text, i));
                        if (x.kind == 'h') { t.setTextSize(x.level <= 2 ? 21 : x.level == 3 ? 18 : 16); t.setPadding(side, px(x.level <= 2 ? 24 : 16), side, px(6)); }
                        if (x.kind == 'l') t.setPadding(side + px(4 + 16 * Math.min(4, x.level)), px(3), side, px(3));
                    }
                }
                return v;
            }
            private View make(char kind) {
                int side = px(20); TextView t = Cards.text(a, "", Cards.READ, k.text); t.setLineSpacing(0f, 1.28f); t.setPadding(side, px(5), side, px(7)); t.setTag(t);
                if (kind == 'h') { t.setTypeface(Cards.medium()); t.setLineSpacing(0f, 1.1f); if (Build.VERSION.SDK_INT >= 28) t.setAccessibilityHeading(true); return t; }
                if (kind == 'c') { t.setTypeface(Typeface.MONOSPACE); t.setTextSize(13); t.setHorizontallyScrolling(true); t.setPadding(px(14), px(12), px(14), px(12)); HorizontalScrollView s = new HorizontalScrollView(a); s.setBackground(Cards.shape(a, k.surface, Cards.SMALL)); s.addView(t); return apart(s, t); }
                if (kind == 't') { TableLayout table = new TableLayout(a); HorizontalScrollView s = new HorizontalScrollView(a); s.setBackground(Cards.shape(a, k.surface, Cards.SMALL)); s.setClipToOutline(true); s.addView(table); return apart(s, table); }
                if (kind == 'f' || kind == 'T' || kind == 'E') {
                    LinearLayout l = new LinearLayout(a); TextView name = Cards.text(a, "", kind == 'T' ? 28 : Cards.DETAIL, kind == 'T' ? k.text : k.soft), value = Cards.text(a, "", kind == 'f' ? Cards.READ - 1 : Cards.DETAIL, kind == 'f' ? k.text : k.soft); value.setLineSpacing(0f, 1.15f);
                    if (kind == 'f') { l.setPadding(px(14), px(9), px(14), px(9)); name.setPadding(0, 0, px(12), 0); l.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.38f)); l.addView(value, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.62f)); }
                    else { l.setOrientation(LinearLayout.VERTICAL); l.addView(name); l.addView(value); l.setPadding(side, px(kind == 'T' ? 8 : 28), side, px(12)); if (kind == 'T') { name.setTypeface(Cards.medium()); value.setPadding(0, px(4), 0, 0); if (Build.VERSION.SDK_INT >= 28) name.setAccessibilityHeading(true); } else { value.setTextColor(k.accent); value.setPadding(0, px(10), 0, px(10)); value.setOnClickListener(v -> browser()); } }
                    FrameLayout f = new FrameLayout(a); f.addView(l); f.setTag(new TextView[]{name, value}); return f;
                }
                return t;
            }
            private View apart(View inside, View tag) { FrameLayout f = new FrameLayout(a); FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); p.setMargins(px(Cards.SIDE), px(6), px(Cards.SIDE), px(10)); f.addView(inside, p); f.setTag(tag); return f; }
            private void table(TableLayout t, Item x, int item) {
                t.removeAllViews(); int n = 0;
                for (String[] cells : x.cells) {
                    TableRow r = new TableRow(a); for (String c : cells) { TextView v = Cards.text(a, marked(c, item), Cards.DETAIL, k.text); v.setMaxWidth(px(230)); v.setPadding(px(12), px(8), px(8), px(8)); v.setLineSpacing(0f, 1.12f); if (x.first && n == 0) v.setTypeface(Cards.medium()); r.addView(v); }
                    if (n++ % 2 == 1) r.setBackgroundColor(MotionMath.alpha(k.edge, 0.35f)); t.addView(r);
                }
            }
        }
        private void browser() { if (!url.startsWith("https://")) return; try { a.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url))); } catch (RuntimeException none) { count.setText(Lang.t("no browser", "kein Browser")); } }
    }
}
