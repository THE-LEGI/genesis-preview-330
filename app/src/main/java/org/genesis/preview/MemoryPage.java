package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.text.style.TypefaceSpan;
import android.view.Gravity;
import android.view.View;
import android.view.ViewParent;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Update 78: the page "Memory": what she keeps and how much of it, how she learns, where it lies. The magnifier beside
 * the title looks through everything at once, and what it finds takes the place of the rows while words stand in it.
 */
@SuppressLint("ViewConstructor")
final class MemoryPage extends LinearLayout {
    static final int SAVE = 0, TOLD = 1, CHATS = 2, LEARNED = 3, REPORTS = 4, PAGES = 5, BOOKS = 6, REMEMBER = 7, RECALL = 8, LESSONS = 9, SCREEN = 10, RATINGS = 11, CARD = 12, STORAGE = 13;

    interface Host {
        /** Nothing else runs that would swallow a tap. */
        boolean free();
        boolean is(int key);
        void set(int key, boolean on);
        /** The second line of a row this page cannot know by itself. */
        CharSequence says(int key);
        void open(int key);
        /** Looks for words in everything she keeps. {@code deep}: by meaning too, which takes longer. {@code then} always runs; with null when it did not work. */
        void find(String words, boolean deep, GenWindows.Then then);
        /** Search by meaning is possible on this phone right now. */
        boolean senses();
        /** Opens one entry that was found. */
        void found(JSONObject entry);
        /** Every entry of one kind that fits, in a window. */
        void every(String words, String kind, String title);
    }

    private final Context c; private final Motion.Look look; private final Host host; private final Rows rows; private final LinearLayout page, hits; private final SearchExpand search;
    private JSONObject state = new JSONObject(); private boolean known;
    /** What is typed, whether it shall be found by meaning too, whether a search runs, and how often it went on because not everything was read yet. */
    private String want = ""; private boolean deep, running; private int rounds, turn; private long since; private SkeletonFrame wait;

    MemoryPage(Context c, Motion.Look look, Host host) {
        super(c); this.c = c; this.look = look; this.host = host; rows = new Rows(c, look, host::free); setOrientation(VERTICAL);
        FrameLayout head = new FrameLayout(c); TextView title = Cards.title(c, look, Lang.t("Memory", "Gedächtnis")); FrameLayout.LayoutParams t = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL); t.setMarginEnd(px(52)); head.addView(title, t);
        search = new SearchExpand(c, look, Lang.t("Search everything", "Alles durchsuchen"), Gravity.END, this::typed).over(title); FrameLayout.LayoutParams s = new FrameLayout.LayoutParams(-1, px(46), Gravity.CENTER_VERTICAL); head.addView(search, s);
        LayoutParams h = new LayoutParams(-1, px(54)); h.setMargins(px(Cards.SIDE), px(Cards.GAP), px(Cards.GAP), 0); addView(head, h);
        page = column(); hits = column(); hits.setVisibility(GONE); addView(page, new LayoutParams(-1, -2)); addView(hits, new LayoutParams(-1, -2));

        TextView safe = Cards.text(c, Lang.t("Everything stays encrypted on this phone.", "Alles bleibt verschlüsselt auf diesem Handy."), Cards.DETAIL, look.soft); safe.setPadding(px(Cards.SIDE), 0, px(Cards.SIDE), 0); add(safe);
        group(Lang.t("What I keep", "Was ich behalte"));
        tap(SAVE, R.drawable.ic_pencil_simple, Lang.t("Save a note", "Notiz speichern"), () -> Lang.t("Something I shall remember", "Etwas, das ich mir merken soll"));
        tap(TOLD, R.drawable.ic_user_circle, Lang.t("What you told me", "Was du mir gesagt hast"), () -> many("told", Lang.t("note", "Notiz"), Lang.t("notes", "Notizen")));
        tap(CHATS, R.drawable.ic_chat_circle, Lang.t("Conversations", "Unterhaltungen"), () -> many("chats", Lang.t("chat", "Chat"), Lang.t("chats", "Chats")));
        tap(LEARNED, R.drawable.ic_graduation_cap, Lang.t("What I learned", "Was ich gelernt habe"), () -> many("facts", Lang.t("key fact with its source", "Merksatz mit Quelle"), Lang.t("key facts, each with its source", "Merksätze, jeder mit Quelle")));
        tap(REPORTS, R.drawable.ic_file_text, Lang.t("My reports", "Meine Berichte"), () -> many("reports", Lang.t("report", "Bericht"), Lang.t("reports", "Berichte")));
        tap(PAGES, R.drawable.ic_globe_simple, Lang.t("Pages I have read", "Seiten, die ich gelesen habe"), () -> many("pages", Lang.t("page", "Seite"), Lang.t("pages", "Seiten")));
        // a place to read appears when there is something to read; books are loaded in the window "Plugins"
        Cards.Row books = rows.tap(R.drawable.ic_books, Lang.t("Offline knowledge", "Offline-Wissen"), () -> host.says(BOOKS), () -> host.open(BOOKS)); add(rows.when(books, () -> host.is(BOOKS)));

        group(Lang.t("How I learn", "Wie ich lerne"));
        flip(REMEMBER, R.drawable.ic_note_pencil, Lang.t("Remember by myself", "Mir selbst etwas merken"), () -> host.is(REMEMBER) ? Lang.t("On · facts about you that you say in a chat", "An · Angaben über dich, die du im Chat machst") : off(), true);
        flip(RECALL, R.drawable.ic_clock_counter_clockwise, Lang.t("Use earlier chats", "Frühere Chats nutzen"), () -> host.is(RECALL) ? Lang.t("On · when they fit your question", "An · wenn sie zu deiner Frage passen") : off(), false);
        flip(LESSONS, R.drawable.ic_list_checks, Lang.t("Learn from your corrections", "Aus deinen Korrekturen lernen"), () -> { int n = state.optInt("lessons"); return (host.is(LESSONS) ? Lang.t("On", "An") : off()) + (n == 0 ? "" : " · " + things(n, Lang.t("correction or rule", "Korrektur oder Regel"), Lang.t("corrections and rules", "Korrekturen und Regeln"))); }, true);
        flip(SCREEN, R.drawable.ic_device_mobile, Lang.t("Learn from my screen", "Von meinem Bildschirm lernen"), () -> host.says(SCREEN), true);
        tap(RATINGS, R.drawable.ic_thumbs_up, Lang.t("Your ratings", "Deine Bewertungen"), () -> { int up = state.optInt("up"), down = state.optInt("down"); return !known ? "" : up + down == 0 ? Lang.t("None yet", "Noch keine") : up + Lang.t(" good · ", " gut · ") + down + Lang.t(" wrong", " falsch"); });

        group(Lang.t("Where it lies", "Wo es liegt"));
        tap(CARD, R.drawable.ic_hard_drives, Lang.t("Memory card", "Speicherkarte"), () -> host.says(CARD));
        tap(STORAGE, R.drawable.ic_archive, Lang.t("Copies of my memory", "Kopien meines Gedächtnisses"), () -> host.says(STORAGE));
        View end = new View(c); page.addView(end, new LayoutParams(1, px(Cards.GROUP))); Cards.join(page);
    }

    // ---- building ----

    private int px(float dp) { return Cards.px(c, dp); }
    private LinearLayout column() { LinearLayout l = new LinearLayout(c); l.setOrientation(VERTICAL); return l; }
    private void add(View v) { page.addView(v, new LayoutParams(-1, -2)); }
    private void group(String title) { add(Cards.group(c, look, title)); }
    private void tap(int key, int icon, String title, Rows.Says says) { add(rows.tap(icon, title, says, () -> host.open(key))); }
    private void flip(int key, int icon, String title, Rows.Says says, boolean details) { add(details ? rows.flip(icon, title, says, () -> host.is(key), on -> host.set(key, on), () -> host.open(key)) : rows.flip(icon, title, says, () -> host.is(key), on -> host.set(key, on))); }
    private static String off() { return Lang.t("Off", "Aus"); }
    private static String things(int n, String one, String many) { return n == 1 ? "1 " + one : n + " " + many; }
    private String many(String key, String one, String many) { int n = state.optInt(key); return !known ? "" : n == 0 ? Lang.t("Nothing yet", "Noch nichts") : things(n, one, many); }

    /** How much there is of everything has been read. */
    void show(JSONObject now) { state = now; known = true; refresh(); }
    /** The rows read their states again. While something is searched, it is searched again, because an entry may be gone. */
    void refresh() { rows.refresh(); if (!want.isEmpty()) go(); }
    /** The phone's back arrow closes an open search first. */
    boolean back() { if (!search.isOpen()) return false; search.open(false); return true; }

    // ---- the search ----

    private void typed(String words) {
        String now = words.length() < 2 ? "" : words; if (now.equals(want)) return; boolean first = want.isEmpty(); want = now; deep = false; rounds = 0;
        if (now.isEmpty()) { hits.setVisibility(GONE); hits.removeAllViews(); wait = null; page.setVisibility(VISIBLE); up(); return; }
        if (first) { page.setVisibility(GONE); hits.removeAllViews(); wait = new SkeletonFrame(c, look, SkeletonFrame.ROWS, 5); LayoutParams p = new LayoutParams(-1, -2); p.topMargin = px(Cards.SIDE); hits.addView(wait, p); hits.setVisibility(VISIBLE); up(); }
        go();
    }
    /** Only one search at a time. When other words were typed meanwhile, the newest ones come next. */
    private void go() {
        long now = SystemClock.uptimeMillis(); if (want.isEmpty() || running && now - since < 20_000) return; running = true; since = now; final int mine = ++turn; final String words = want; final boolean sense = deep;     // one that never answered (Gen was left meanwhile) must not block the next one
        host.find(words, sense, r -> {
            if (mine != turn) return; running = false; if (want.isEmpty()) return; if (!words.equals(want) || sense != deep) { go(); return; }
            if (r != null) fill(words, r); else if (wait != null) fill(words, new JSONObject());
            if (r != null && !r.optBoolean("whole", true) && rounds++ < 40) go();                // a large memory is read in short steps, the list grows meanwhile
        });
    }
    private void up() { for (ViewParent p = getParent(); p != null; p = p.getParent()) if (p instanceof ScrollView) { ((ScrollView) p).scrollTo(0, 0); return; } }

    static String name(String kind) {
        switch (kind) {
            case "you": return Lang.t("What you told me", "Was du mir gesagt hast"); case "fact": return Lang.t("What I learned", "Was ich gelernt habe"); case "chat": return "Chats";
            case "report": return Lang.t("My reports", "Meine Berichte"); case "page": return Lang.t("What I read", "Was ich gelesen habe"); default: return Lang.t("My own work", "Meine eigene Arbeit");
        }
    }
    static int sign(String kind) {
        switch (kind) {
            case "you": return R.drawable.ic_user_circle; case "fact": return R.drawable.ic_graduation_cap; case "chat": return R.drawable.ic_chat_circle;
            case "report": return R.drawable.ic_file_text; case "page": return R.drawable.ic_globe_simple; default: return R.drawable.ic_rocket_launch;
        }
    }
    private void fill(final String words, JSONObject r) {
        JSONArray items = r.optJSONArray("items"); JSONObject count = r.optJSONObject("count"); int n = items == null ? 0 : items.length(); boolean whole = r.optBoolean("whole", true);
        LinearLayout now = column(); String last = "";
        for (int i = 0; i < n; i++) {
            final JSONObject x = items.optJSONObject(i); final String kind = x.optString("kind"); int all = count == null ? 0 : count.optInt(kind);
            if (!kind.equals(last)) { now.addView(Cards.group(c, look, name(kind) + (all > 1 ? " · " + all : "")), new LayoutParams(-1, -2)); last = kind; }
            Cards.Row row = new Cards.Row(c, look, sign(kind), mark(head(x), words, look), mark(rest(x), words, look), null); row.title.setMaxLines(3); row.title.setEllipsize(TextUtils.TruncateAt.END); row.detail.setMaxLines(4); row.detail.setEllipsize(TextUtils.TruncateAt.END);
            row.setClickable(true); row.setFocusable(true); row.setOnClickListener(v -> { if (host.free()) { Origin.from(v); host.found(x); } }); now.addView(row, new LayoutParams(-1, -2));
            boolean ends = i == n - 1 || !kind.equals(items.optJSONObject(i + 1).optString("kind")); int shown = 0; for (int k = i; k >= 0 && kind.equals(items.optJSONObject(k).optString("kind")); k--) shown++;
            if (ends && all > shown) { Cards.Row more = rows.tap(R.drawable.ic_list, Lang.t("Show all ", "Alle zeigen: ") + all, null, () -> host.every(words, kind, name(kind))); now.addView(more); }
        }
        if (n == 0) { TextView none = Cards.text(c, whole ? Lang.t("I found nothing with these words.", "Mit diesen Wörtern habe ich nichts gefunden.") : Lang.t("I still look…", "Ich suche noch…"), Cards.READ, look.soft); none.setPadding(px(Cards.SIDE), px(Cards.GROUP), px(Cards.SIDE), px(Cards.GAP)); now.addView(none, new LayoutParams(-1, -2)); }
        if (!deep && host.senses()) { if (n > 0) now.addView(Cards.group(c, look, Lang.t("Not found?", "Nicht gefunden?")), new LayoutParams(-1, -2)); now.addView(rows.tap(R.drawable.ic_sparkle, Lang.t("Search by meaning", "Nach dem Sinn suchen"), () -> Lang.t("Finds the same thing in other words too", "Findet dasselbe auch in anderen Worten"), () -> { deep = true; rounds = 0; go(); })); }
        View end = new View(c); now.addView(end, new LayoutParams(1, px(Cards.GROUP))); Cards.join(now);
        if (wait != null && wait.getParent() == hits) { wait.show(now); wait = null; } else { hits.removeAllViews(); hits.addView(now, new LayoutParams(-1, -2)); }
    }
    /** The first line: the owner's own words and key facts are their own title. */
    static String head(JSONObject x) { String t = x.optString("title"); return t.isEmpty() ? x.optString("text") : t; }
    static String rest(JSONObject x) {
        String kind = x.optString("kind"), when = Windows.day(x.optString("when")), site = x.optString("link").isEmpty() ? "" : PictureSaver.site(x.optString("link")), text = x.optString("title").isEmpty() ? "" : x.optString("text"); int places = x.optInt("places");
        String foot = when + (site.isEmpty() ? "" : " · " + site) + (places > 1 ? " · " + places + Lang.t(" places", " Stellen") : ""); return text.isEmpty() ? foot : kind.equals("fact") ? foot + " · " + text : text + "\n" + foot;
    }
    /** The typed words stand out by their weight, never by the accent colour, because that one means "you can tap this". */
    static CharSequence mark(String text, String words, Motion.Look look) {
        SpannableString s = null; String low = text.toLowerCase(Locale.ROOT); if (low.length() != text.length()) return text;
        for (String w : words.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (w.length() < 2) continue;
            for (int at = low.indexOf(w); at >= 0; at = low.indexOf(w, at + w.length())) {
                if (at > 0 && Character.isLetterOrDigit(low.charAt(at - 1)) && w.length() < 4) continue;
                if (s == null) s = new SpannableString(text); s.setSpan(new TypefaceSpan("sans-serif-medium"), at, at + w.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); s.setSpan(new ForegroundColorSpan(look.text), at, at + w.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
        return s == null ? text : s;
    }
}
