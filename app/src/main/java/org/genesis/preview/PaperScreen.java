package org.genesis.preview;

import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.CalendarContract;
import android.text.InputType;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.util.LruCache;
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
import android.widget.SectionIndexer;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: a document to read, to search and to ask about: its text in the order it is read, with a small picture of every page. A tap on a page shows it large.
 * Gen answers questions, sums the document up, says what has to be done and until when, and keeps what matters; every page she names was checked before.
 */
final class PaperScreen {
    private PaperScreen() {}

    /** What the page needs from the app, the same as the page of a recording. The main window sets it when it opens and takes it away when it is destroyed. */
    static EarsScreen.Host host;

    /** Is this a file for this page? For the ways in: what another app shares, a file of a website, a finished download. Not on the main thread when the file may be far away. */
    static boolean can(Context c, Uri uri) {
        if (uri == null || !"content".equals(uri.getScheme()) && !"file".equals(uri.getScheme())) return false; if ("file".equals(uri.getScheme())) return PaperFile.readable(null, uri.getLastPathSegment());
        try { String type = c.getContentResolver().getType(uri); return PaperFile.readable(type, null) || PaperFile.readable(type, StorageArchive.displayName(c, uri)); } catch (RuntimeException e) { return false; }
    }
    /** Did another app hand over a file with "Open with"? */
    static boolean viewed(Intent i) { return i != null && Intent.ACTION_VIEW.equals(i.getAction()) && i.getData() != null && "content".equals(i.getData().getScheme()); }
    /** A document from another app ("Share" or "Open with") gets its page. False when it is something else: a link, a picture, an update. */
    static boolean take(Activity a, Intent i) {
        Object given = viewed(i) ? i.getData() : i != null && Intent.ACTION_SEND.equals(i.getAction()) ? i.getParcelableExtra(Intent.EXTRA_STREAM) : null; if (!(given instanceof Uri)) return false; Uri uri = (Uri) given; String type = i.getType(), home = uri.getAuthority();
        if (!PaperFile.readable(type, null)) try { if (!PaperFile.readable(type, StorageArchive.displayName(a, uri))) return false; } catch (RuntimeException e) { return false; }      // "application/octet-stream" says little, the name says more
        if (!"content".equals(uri.getScheme()) || home == null || home.startsWith(a.getPackageName() + ".")) android.widget.Toast.makeText(a, Lang.t("This document did not arrive. Share it again.", "Dieses Dokument ist nicht angekommen. Teile es noch einmal."), android.widget.Toast.LENGTH_LONG).show(); else open(a, uri, null);
        return true;
    }
    /** For the file chooser of the phone: only what she can read, and pictures of paper. */
    static Intent chooser() { String[] types = java.util.Arrays.copyOf(PaperFile.TYPES, PaperFile.TYPES.length + 1); types[types.length - 1] = "image/*"; return new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_MIME_TYPES, types); }
    /** @param title null = the page looks up what the document is called */
    static void open(Activity a, Uri uri, String title) { open(a, uri, null, title, null); }
    static void open(Activity a, File file, String title) { open(a, null, file, title, null); }
    /** @param closed runs when nobody needs the file any more (for files that are unsealed only as long as needed) */
    static void open(Activity a, Uri uri, File file, String title, Runnable closed) { open(a, uri, file, title, closed, -1, null); }
    /** @param page the page to begin at, or -1 */
    private static void open(Activity a, Uri uri, File file, String title, Runnable closed, int page, int[] box) {
        if (a == null || a.isFinishing() || uri == null && file == null) { if (closed != null) closed.run(); return; }
        final Dialog dialog = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); final Page p = new Page(a, dialog, uri, file, title, closed); p.goTo = page; p.goBox = box;
        dialog.setContentView(p.frame); MusicScreen.insets(p.frame); Window w = dialog.getWindow();
        if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new ColorDrawable(p.ground)); w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); }
        Viewer.immerse(w); Viewer.track(dialog, true);
        dialog.setOnDismissListener(d -> { Viewer.track(dialog, false); p.end(); });
        dialog.setOnKeyListener((d, code, e) -> { if (code != KeyEvent.KEYCODE_BACK || !p.search.isOpen()) return false; if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) p.search.open(false); return true; });
        Origin.page(dialog); dialog.show(); p.begin();
    }

    /** The page that waits for the owner to pick a document to compare with. */
    private static Page waits;
    /** The number of that question to the file chooser; the main window hands the answer to "compare". */
    static final int SECOND = 3507;
    /** The owner picked the second document. When the page is gone meanwhile, because the phone needed the memory, the document gets a page of its own. */
    static void compare(Activity a, Uri uri) { Page p = waits; waits = null; if (uri == null) return; if (p == null || p.gone || p.a != a) open(a, uri, null); else p.compare(uri); }

    /** A name that every storage accepts, without the ending of a file; the year in "Bill 05.01.2027" is no ending. */
    static String fileName(String title) {
        String s = title.replaceAll("(?i)\\.(?:pdf|docx?|docm|odt|rtf|txt|md|html?|mht(?:ml)?|epub|xlsx?|xlsm|ods|csv|tsv|pptx?|pptm|ppsx|odp|eml|xml|json|jpe?g|png|webp|heic|heif|gif|bmp)$", "").replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").trim().replaceAll("^\\.+", "");
        if (s.length() > 80) s = s.substring(0, 80).trim(); return s.isEmpty() ? Lang.t("Document", "Dokument") : s;
    }

    static final class Page implements PaperSheet.Book {
        final Activity a; final Dialog dialog; final Motion.Look k; final int ground; final FrameLayout frame, middle; final Handler ui = new Handler(Looper.getMainLooper());
        private final Uri uri; private final File file; private String title, password = ""; private final Runnable closed; private final boolean nameless;
        final SearchExpand search; final ListView list; final Rows rows = new Rows(); private final LinearLayout head, tools, panel, status; private final HorizontalScrollView toolRow; private final TextView name, detail, says, found; final TextView act; private final ImageView menu, send; private final EditText ask; private final View grows; private final TextView[] tool = new TextView[3]; private View message; private final View wait;
        String id = ""; PaperFile paper; Papers.Run run; private boolean gone, known; private String fault = "";
        List<PaperFile.Part> parts = Collections.emptyList(); int shown; private int[] ends = new int[0]; private Map<Integer, List<PaperFile.Hit>> hits = new HashMap<>(); private int hitCount, tables, letters, lit = -1;

        Page(Activity a, Dialog dialog, Uri uri, File file, String title, Runnable closed) {
            this.a = a; this.dialog = dialog; this.uri = uri; this.file = file; nameless = title == null || title.trim().isEmpty(); this.title = nameless ? file != null ? file.getName() : Lang.t("Document", "Dokument") : title.trim(); this.closed = closed;
            k = Motion.Look.of(host != null && host.light()); ground = k.light ? 0xFFF7F6FA : 0xFF000000;
            frame = new FrameLayout(a); frame.setBackgroundColor(ground); LinearLayout page = new LinearLayout(a); page.setOrientation(LinearLayout.VERTICAL); frame.addView(page, new FrameLayout.LayoutParams(-1, -1));

            // the name of the document; the search grows over it
            FrameLayout top = new FrameLayout(a); top.setMinimumHeight(px(64)); page.addView(top, new LinearLayout.LayoutParams(-1, -2));
            ImageView back = key(R.drawable.ic_arrow_left, Lang.t("Back", "Zurück"), v -> dialog.dismiss()); top.addView(back, new FrameLayout.LayoutParams(px(48), px(48), Gravity.START | Gravity.CENTER_VERTICAL)); ((FrameLayout.LayoutParams) back.getLayoutParams()).setMarginStart(px(4));
            LinearLayout names = new LinearLayout(a); names.setOrientation(LinearLayout.VERTICAL); names.setGravity(Gravity.CENTER_VERTICAL); names.setPadding(0, px(4), 0, px(4)); FrameLayout.LayoutParams n = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL); n.setMarginStart(px(56)); n.setMarginEnd(px(108)); top.addView(names, n);
            name = Cards.text(a, this.title, 17, k.text); name.setTypeface(Cards.medium()); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE); if (Build.VERSION.SDK_INT >= 28) name.setAccessibilityHeading(true); names.addView(name);
            detail = Cards.text(a, "", 13, k.soft); detail.setSingleLine(true); detail.setEllipsize(TextUtils.TruncateAt.END); names.addView(detail);
            search = new SearchExpand(a, k, Lang.t("Search in the text", "Im Text suchen"), Gravity.END, q -> { find(q); refresh(); }).over(names); FrameLayout.LayoutParams s = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL); s.setMarginStart(px(56)); s.setMarginEnd(px(56)); top.addView(search, s);
            menu = key(R.drawable.ic_dots_three_vertical, Lang.t("More", "Mehr"), v -> menu()); top.addView(menu, new FrameLayout.LayoutParams(px(48), px(48), Gravity.END | Gravity.CENTER_VERTICAL)); ((FrameLayout.LayoutParams) menu.getLayoutParams()).setMarginEnd(px(4));
            found = Cards.text(a, "", Cards.DETAIL, k.soft); found.setTypeface(Cards.medium()); found.setPadding(px(60), px(2), px(16), px(8)); found.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); page.addView(found);

            middle = new FrameLayout(a); page.addView(middle, new LinearLayout.LayoutParams(-1, 0, 1f));
            list = new ListView(a); list.setDivider(null); list.setSelector(new ColorDrawable(0)); list.setCacheColorHint(0); list.setClipToPadding(false); list.setPadding(px(16), 0, px(16), px(16)); list.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
            head = new LinearLayout(a); head.setOrientation(LinearLayout.VERTICAL); FrameLayout over = new FrameLayout(a); over.addView(head); list.addHeaderView(over, null, false); FrameLayout foot = new FrameLayout(a); foot.setPadding(0, px(12), px(12), px(4)); grows = new SkeletonFrame(a, k, SkeletonFrame.TEXT, 3); foot.addView(grows); list.addFooterView(foot, null, false); list.setAdapter(rows); middle.addView(list, new FrameLayout.LayoutParams(-1, -1));
            list.setOnItemLongClickListener((p, v, at, x) -> { Row r = rows.row(at - 1); if (r == null || r.part < 0) return false; partMenu(v, r.part); return true; });

            // below: how far she is, what she can do, and the question
            panel = new LinearLayout(a); panel.setOrientation(LinearLayout.VERTICAL); panel.setPadding(px(12), px(8), px(12), px(8)); GradientDrawable sheet = new GradientDrawable(); float r = px(Cards.BIG); sheet.setColor(k.surface); sheet.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0}); panel.setBackground(sheet); page.addView(panel, new LinearLayout.LayoutParams(-1, -2));
            status = new LinearLayout(a); status.setGravity(Gravity.CENTER_VERTICAL); status.setMinimumHeight(px(52)); panel.addView(status);
            says = Cards.text(a, "", Cards.DETAIL, k.text); says.setLineSpacing(0, 1.1f); says.setPadding(px(8), px(4), px(8), px(4)); status.addView(says, new LinearLayout.LayoutParams(0, -2, 1f));
            act = Cards.text(a, "", Cards.DETAIL, k.text); act.setTypeface(Cards.medium()); act.setGravity(Gravity.CENTER); act.setPadding(px(18), 0, px(18), 0); act.setMinHeight(px(48)); act.setBackground(Cards.touch(a, k, k.raised, 24)); act.setFocusable(true); status.addView(act, new LinearLayout.LayoutParams(-2, px(48)));
            tools = new LinearLayout(a); tools.setPadding(0, 0, 0, px(8)); toolRow = new HorizontalScrollView(a); toolRow.setHorizontalScrollBarEnabled(false); toolRow.setFillViewport(true); toolRow.addView(tools); panel.addView(toolRow);
            tool(0, R.drawable.ic_file_text, Lang.t("Summary", "Kurzfassung"), Lang.t("Gen sums up this document", "Gen fasst dieses Dokument zusammen"), this::sum);
            tool(1, R.drawable.ic_list_checks, Lang.t("To do", "Zu tun"), Lang.t("What do I have to do, and until when?", "Was muss ich tun, und bis wann?"), () -> think("todo", "", false));
            tool(2, R.drawable.ic_brain, Lang.t("Remember", "Merken"), Lang.t("Gen looks for what is worth remembering", "Gen sucht, was sie sich merken sollte"), () -> think("remember", "", false));
            LinearLayout line = new LinearLayout(a); line.setGravity(Gravity.BOTTOM); panel.addView(line); ask = new EditText(a); ask.setHint(Lang.t("Ask about this document", "Frag etwas zu diesem Dokument")); ask.setTextColor(k.text); ask.setHintTextColor(k.soft); ask.setTextSize(Cards.READ); ask.setBackground(Cards.shape(a, k.raised, 24)); ask.setPadding(px(18), px(12), px(18), px(12)); ask.setMinHeight(px(48));
            ask.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES); ask.setHorizontallyScrolling(false); ask.setMaxLines(4); ask.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING); ask.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(300)}); ask.setOnEditorActionListener((v, what, e) -> { ask(); return true; });
            line.addView(ask, new LinearLayout.LayoutParams(0, -2, 1f)); send = key(R.drawable.ic_arrow_up_on, Lang.t("Ask Gen", "Gen fragen"), v -> ask()); send.setBackground(Cards.touch(a, k, k.accent, 24)); send.setImageDrawable(Icons.sized(Icons.of(a, R.drawable.ic_arrow_up_on, k.onAccent, Icons.BIG))); LinearLayout.LayoutParams sl = new LinearLayout.LayoutParams(px(48), px(48)); sl.setMarginStart(px(8)); line.addView(send, sl);
            wait = new SkeletonFrame(a, k, SkeletonFrame.TEXT, 9); FrameLayout.LayoutParams sk = new FrameLayout.LayoutParams(-1, -1); sk.setMargins(px(20), px(12), px(20), 0); middle.addView(wait, sk); refresh();
        }

        int px(float dp) { return Cards.px(a, dp); }
        private ImageView key(int icon, String says, View.OnClickListener tap) { ImageView v = Icons.view(a, icon, k.text, Icons.BIG); v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES); v.setContentDescription(says); v.setBackground(Cards.touch(a, k, 0, 24)); v.setFocusable(true); v.setOnClickListener(tap); return v; }
        private void tool(int at, int icon, String word, String says, Runnable run) {
            TextView v = tool[at] = Cards.text(a, Icons.line(a, icon, Icons.MID, word), Cards.DETAIL, k.text); v.setTypeface(Cards.medium()); v.setSingleLine(true); v.setGravity(Gravity.CENTER); v.setPadding(px(12), 0, px(14), 0); v.setBackground(Cards.touch(a, k, k.raised, 24)); v.setContentDescription(says); v.setFocusable(true);
            v.setOnClickListener(x -> run.run()); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, px(48), 1f); if (at > 0) p.setMarginStart(px(8)); tools.addView(v, p);
        }
        void toast(String t) { try { android.widget.Toast.makeText(a, t, android.widget.Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {} }

        // ------------------------------------------------------------------------------------ reading

        private final Papers.Watcher watcher = r -> { if (gone || r != run) return; if (r.paper != null && paper != r.paper) { paper = r.paper; cards(); draw(); } if (r.parts != parts && !r.parts.isEmpty()) arrange(r.parts, r.shown); else rows.renew(); refresh(); };
        private Papers.Source source;

        /** Looks whether this document was read before, and begins to read when it was not. */
        void begin() {
            StudioService.JOBS.listen(loads); new Thread(() -> {
                final String called = nameless && uri != null ? StorageArchive.displayName(a, uri) : ""; if (!called.isEmpty() && !called.equals("resource")) ui.post(() -> { title = called; name.setText(called); });
                String found = "", why = ""; PaperFile kept = null; Papers.Source s = null; try { s = Papers.Source.open(a, uri, file); found = s.id(); kept = Papers.kept(a, found); } catch (IOException | RuntimeException e) { why = e instanceof IOException && e.getMessage() != null ? e.getMessage() : Lang.t("The document could not be opened.", "Das Dokument konnte nicht geöffnet werden."); }
                final String f = found, w = why; final PaperFile p = kept; final Papers.Source from = s; ui.post(() -> { if (gone) { if (from != null) from.close(); } else known(f, p, from, w); });
            }, "genesis-papers-open").start();
        }
        void known(String id, PaperFile kept, Papers.Source from, String why) {
            this.id = id; known = true; fault = why; paper = kept; source = from; Papers.Run now = Papers.running(); if (now != null && now.id.equals(id)) { follow(now); if (now.paper != null) paper = now.paper; if (!now.parts.isEmpty()) arrange(now.parts, now.shown); } else if (why.isEmpty()) { if (kept == null || kept.next(0, PaperFile.NEW) >= 0 || few()) read(); else order(); }
            cards(); draw(); refresh();
        }
        /** Are there a few pages that are only pictures, and can she read them now? Then she does it without being asked. */
        private boolean few() { int n = paper == null ? 0 : paper.how(PaperFile.PICTURE); return n > 0 && n <= Papers.FEW && Papers.eyes.ready(a); }
        /** Her reading glasses are being loaded for this page: when they are there she reads on. The load that failed last was told already. */
        private boolean asked; private long failed;
        private final StudioJobs.Listener loads = j -> ui.post(() -> loads(j));
        private void loads(StudioJobs.Job j) { if (gone || !StudioJobs.DOWNLOAD.equals(j.kind)) return; if (asked && Papers.eyes.ready(a) && (run == null || !run.busy())) { asked = false; read(true); } else refresh(); }
        private void follow(Papers.Run r) { if (run != null) run.watchers.remove(watcher); run = r; if (r != null) r.watchers.add(watcher); }
        /** Begins, or goes on where she stopped. */
        private void read() { read(false); }
        /** @param look the pages that are only pictures too, however many there are */
        private void read(boolean look) {
            fault = ""; if (paper != null && paper.next(0, PaperFile.NEW) > 0) order(); final Papers.Source mine; try { mine = source.twin(); } catch (IOException e) { fault = Lang.t("The document could not be opened.", "Das Dokument konnte nicht geöffnet werden."); refresh(); return; }
            follow(Papers.read(a, id, mine, title, paper, password, look)); refresh();
        }
        private void again() { Papers.forget(a, id); paper = null; arrange(Collections.<PaperFile.Part>emptyList(), 0); head.removeAllViews(); read(); }
        /** The pages are there already; the core puts them in order. */
        private void order() {
            final PaperFile p = paper; final int pages = p.read(); new Thread(() -> { List<PaperFile.Part> got = null; String why = ""; try { got = Papers.order(p, id, pages); } catch (Exception | OutOfMemoryError e) { why = Papers.said(e); } final List<PaperFile.Part> all = got; final String w = why; ui.post(() -> { if (gone || p != paper || shown > pages) return; if (all != null) arrange(all, pages); else fault = w; refresh(); }); }, "genesis-papers-order").start();
        }
        /** The place to begin at, for a document that is opened at a difference; -1 when there is none any more. */
        private int goTo = -1; private int[] goBox;
        /** New or better ordered text. What the owner is reading stays where it is. */
        private void arrange(List<PaperFile.Part> now, int pages) {
            int first = list.getFirstVisiblePosition(), off = list.getChildCount() > 0 ? list.getChildAt(0).getTop() - list.getPaddingTop() : 0; Row r = rows.row(first - 1); boolean stays = r != null && !parts.isEmpty();
            int within = 0; if (stays && r.part >= 0) while (r.part - within > 0 && parts.get(r.part - within - 1).page == r.page) within++;
            parts = now; shown = pages; tables = letters = 0; for (PaperFile.Part p : now) { if (p.kind == 't') tables++; letters += p.text.length(); } if (search.isOpen()) find(search.query()); rows.renew(); if (stays) { int at = rows.of(r.page, r.part < 0 ? -1 : within); if (at >= 0) list.setSelectionFromTop(at + 1, off); }
            if (goTo >= 0 && shown > goTo) { final int to = goTo; final int[] box = goBox; goTo = -1; ui.post(() -> { if (!gone) jump(to, box); }); }
        }

        /** Shows what is true right now. */
        void refresh() {
            if (gone) return; boolean busy = run != null && run.busy(), words = !parts.isEmpty(), whole = paper != null && paper.next(0, PaperFile.NEW) < 0, searches = search.isOpen() && !search.query().isEmpty(); int read = paper == null ? 0 : paper.read(), left = whole ? paper.how(PaperFile.PICTURE) : 0;
            found.setText(hitCount == 1 ? Lang.t("Found in 1 place", "An 1 Stelle gefunden") : Lang.t("Found in " + hitCount + " places", "An " + hitCount + " Stellen gefunden")); found.setVisibility(searches && hitCount > 0 ? View.VISIBLE : View.GONE);
            detail.setText(paper == null ? "" : paper.size() + (paper.torn ? Lang.t(" · a part of this file is missing", " · von dieser Datei fehlt ein Stück") : "")); detail.setVisibility(detail.length() == 0 ? View.GONE : View.VISIBLE); menu.setVisibility(paper != null && !busy ? View.VISIBLE : View.INVISIBLE); search.setVisibility(words ? View.VISIBLE : View.INVISIBLE);
            boolean ready = words && !busy && !thinks; for (TextView t : tool) t.setAlpha(ready ? 1f : 0.45f); send.setAlpha(ready ? 1f : 0.45f); grows.setVisibility(busy && words && !searches ? View.VISIBLE : View.GONE); head.setVisibility(searches ? View.GONE : View.VISIBLE); toolRow.setVisibility(searches ? View.GONE : View.VISIBLE); panel.setVisibility(known && fault.isEmpty() && (words || busy || left > 0) && lockedOut() == null ? View.VISIBLE : View.GONE);
            if (busy && run.state == Papers.Run.LOOKS) state(looks(), Lang.t("Stop", "Stopp"), v -> { run.stop(); act.setEnabled(false); });
            else if (busy) state(paper == null || paper.count < 2 ? Lang.t("I am reading …", "Ich lese …") : Lang.t("I am reading: ", "Ich lese: ") + read + Lang.t(" of ", " von ") + paper.size(), Lang.t("Stop", "Stopp"), v -> { run.stop(); act.setEnabled(false); });
            else if (run != null && run.state == Papers.Run.FAILED) state(run.error, Lang.t("Try again", "Noch einmal"), v -> read(run.look));
            else if (paper != null && !whole) state(Lang.t("I have read ", "Ich habe ") + read + Lang.t(" of ", " von ") + paper.size() + Lang.t(".", " gelesen."), Lang.t("Go on", "Weiter"), v -> read()); else if (left > 0) pictures(left); else state("", "", null);
            middle(busy, words, searches);
        }
        /** What her eyes do right now. */
        private String looks() {
            if (run.waits) return Lang.t("Something else goes first. Then I read on.", "Erst kommt etwas anderes dran. Dann lese ich weiter."); if (run.rests) return Lang.t("The phone is too hot. I take a short break and then go on.", "Das Handy ist zu heiß. Ich mache eine kurze Pause und lese dann weiter.");
            return Lang.t("I am looking at ", "Ich sehe mir ") + (paper.count > 1 ? paper.name(run.at) : Lang.t("it", "das Bild")) + Lang.t("", " an") + (run.part > 0 ? ": " + run.part / 10 + Lang.t("%", " %") : " …") + (run.left < 0 ? "" : "\n" + left(run.left));
        }
        private static String left(long ms) { long s = ms / 1000; return s < 50 ? Lang.t("less than a minute left", "noch weniger als eine Minute") : s < 90 ? Lang.t("about a minute left", "noch etwa eine Minute") : s < 5400 ? Lang.t("about ", "noch etwa ") + Math.round(s / 60.0) + Lang.t(" minutes left", " Minuten") : Lang.t("about ", "noch etwa ") + Math.round(s / 3600.0) + Lang.t(" hours left", " Stunden"); }
        /** Pages that are only pictures are left: she can read them, or she needs her reading glasses first. */
        private void pictures(int n) {
            String what = n == 1 ? paper.count == 1 ? Lang.t("This is only a picture.", "Das ist nur ein Bild.") : Lang.t("One page is only a picture.", "Eine Seite ist nur ein Bild.") : n + Lang.t(" pages are only pictures.", " Seiten sind nur Bilder.");
            if (Papers.eyes.ready(a)) { state(what + " " + (n == 1 ? Lang.t("I can read it.", paper.count == 1 ? "Ich kann es lesen." : "Ich kann sie lesen.") : Lang.t("I can read them. That takes a while.", "Ich kann sie lesen. Das dauert eine Weile.")), Lang.t("Read", "Lesen"), v -> read(true)); return; }
            if (!Papers.eyes.able()) { state(what + " " + Lang.t("I cannot read pictures on this phone.", "Bilder kann ich auf diesem Handy nicht lesen."), "", null); return; }
            final ImageCatalog.Pack glasses = ImageCatalog.reader(); final StudioJobs.Job j = Loads.now(glasses.id); if (j != null) { state(Loads.waits(a, j) ? Lang.t("My reading glasses wait for Wi-Fi.", "Meine Lesebrille wartet auf WLAN.") : Lang.t("I am loading my reading glasses", "Ich lade meine Lesebrille") + (j.progress > 0 ? ": " + (int) (100 * j.progress) + Lang.t("%", " %") : " …"), Lang.t("Stop", "Stopp"), v -> { asked = false; StudioService.cancel(j.id); }); asked = true; return; }
            StudioJobs.Job last = Loads.last(glasses.id); if (last != null && last.state == StudioJobs.State.FAILED && !last.error.isEmpty() && last.id != failed) { failed = last.id; toast(last.error); } final long missing = new ImageModels(StudioService.modelDir(a)).missingBytes(glasses);
            state(what + " " + Lang.t("To read I need my reading glasses (", "Zum Lesen brauche ich meine Lesebrille (") + Lang.size(missing) + ").", Lang.t("Load", "Laden"), v -> Loads.ask(a, () -> DialogStyle.builder(a), missing, mobile -> { asked = true; if (Loads.begin(a, glasses.id, mobile) == null) toast(Lang.t("Too much is waiting already. Try again later.", "Es wartet schon zu viel. Versuch es später noch einmal.")); refresh(); }));
        }
        private String lockedOut() { return run != null && run.state == Papers.Run.LOCKED ? run.error : null; }
        private void state(String words, String key, View.OnClickListener tap) {
            status.setVisibility(words.isEmpty() ? View.GONE : View.VISIBLE); if (!words.contentEquals(says.getText())) says.setText(words); act.setVisibility(key.isEmpty() ? View.GONE : View.VISIBLE); if (!key.contentEquals(act.getText())) act.setText(key); act.setEnabled(true); act.setOnClickListener(tap);
        }

        // ------------------------------------------------------------------------------------ the middle of the page when there is no text

        private String messageIs = "";
        private void middle(boolean busy, boolean words, boolean searches) {
            boolean pages = rows.getCount() > 0, waits = !known || fault.isEmpty() && lockedOut() == null && !words && !pages && (busy || run == null); wait.setVisibility(waits ? View.VISIBLE : View.GONE); list.setVisibility(!waits && (words || pages || head.getChildCount() > 0) ? View.VISIBLE : View.GONE);
            if (waits) message(""); else if (!fault.isEmpty()) message("fault"); else if (lockedOut() != null) message("lock" + run.error); else if (words) message(searches && hitCount == 0 ? "none" : ""); else if (run != null && run.state == Papers.Run.FAILED && paper == null) message("failed"); else message(!busy && !pages ? "empty" : "");
        }
        /** A friendly page instead of an empty one. */
        void message(String what) {
            if (what.equals(messageIs)) return; messageIs = what; if (message != null) middle.removeView(message); message = null; if (what.isEmpty()) return;
            LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setGravity(Gravity.CENTER); box.setPadding(px(28), px(16), px(28), px(40)); int icon = R.drawable.ic_warning_circle; String big = Lang.t("I cannot open this", "Das kann ich nicht öffnen"), small, key = ""; View.OnClickListener tap = null; EditText secret = null;
            if (what.equals("none")) { icon = R.drawable.ic_magnifying_glass; big = Lang.t("That does not stand here", "Das steht hier nicht"); small = Lang.t("Try another word, or only the beginning of it.", "Versuch ein anderes Wort oder nur seinen Anfang."); }
            else if (what.equals("empty")) { icon = R.drawable.ic_file_text; big = Lang.t("Nothing is written here", "Hier steht nichts"); small = Lang.t("I read to the end and found no text.", "Ich habe bis zum Ende gelesen und keinen Text gefunden."); }
            else if (what.startsWith("lock")) { icon = R.drawable.ic_lock_key; big = Lang.t("This file has a password", "Diese Datei hat ein Passwort"); small = password.isEmpty() ? Lang.t("Type it in, then I can read the file. I do not keep the password.", "Gib es ein, dann kann ich die Datei lesen. Ich merke mir das Passwort nicht.") : run.error; secret = secret(); key = Lang.t("Open", "Öffnen"); final EditText e = secret; tap = v -> unlock(e); }
            else { small = what.equals("fault") ? fault : run.error; if (source != null) { key = Lang.t("Try again", "Noch einmal"); tap = v -> { if (paper != null && paper.next(0, PaperFile.NEW) < 0) { fault = ""; order(); refresh(); } else read(); }; } }
            FrameLayout round = new FrameLayout(a); round.setBackground(Cards.shape(a, k.surface, 44)); round.addView(Icons.view(a, icon, k.accent, 40), new FrameLayout.LayoutParams(px(40), px(40), Gravity.CENTER)); box.addView(round, new LinearLayout.LayoutParams(px(88), px(88)));
            TextView t = Cards.text(a, big, 20, k.text); t.setTypeface(Cards.medium()); t.setGravity(Gravity.CENTER); t.setPadding(0, px(20), 0, px(8)); box.addView(t); TextView s = Cards.text(a, small, 15, k.soft); s.setGravity(Gravity.CENTER); s.setLineSpacing(0, 1.2f); box.addView(s);
            if (secret != null) { LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(px(280), -2); lp.topMargin = px(20); box.addView(secret, lp); }
            if (!key.isEmpty()) { TextView b = Cards.text(a, key, 15, k.onAccent); b.setTypeface(Cards.medium()); b.setGravity(Gravity.CENTER); b.setPadding(px(24), 0, px(24), 0); b.setMinHeight(px(48)); b.setBackground(Cards.touch(a, k, k.accent, 24)); b.setFocusable(true); b.setOnClickListener(tap); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.topMargin = px(secret != null ? 14 : 22); box.addView(b, lp); }
            ScrollView up = new ScrollView(a); up.setFillViewport(true); up.addView(box); message = up; middle.addView(up, 0, new FrameLayout.LayoutParams(-1, -1));
        }
        private EditText secret() {
            EditText e = new EditText(a); e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD); e.setTypeface(android.graphics.Typeface.DEFAULT); e.setHint(Lang.t("Password", "Passwort")); e.setTextColor(k.text); e.setHintTextColor(k.soft); e.setTextSize(Cards.READ); e.setBackground(Cards.shape(a, k.surface, 24)); e.setPadding(px(18), px(12), px(18), px(12)); e.setMinHeight(px(48)); e.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
            if (Build.VERSION.SDK_INT >= 26) e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO); e.setOnEditorActionListener((v, what, x) -> { unlock(e); return true; }); return e;
        }
        private void unlock(EditText e) { String t = e.getText().toString(); if (t.isEmpty()) return; password = t; messageIs = ""; keyboard(e); follow(null); if (book != null) { book.close(); book = null; } read(); }
        private void keyboard(View v) { InputMethodManager m = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE); if (m != null) m.hideSoftInputFromWindow(v.getWindowToken(), 0); v.clearFocus(); }

        // ------------------------------------------------------------------------------------ the pages as pictures

        /** Pages are drawn by one thread; what came into view last is drawn first. Only this thread touches the book. */
        private final GalleryRules.Reader pen = new GalleryRules.Reader(1); private Papers.Sheets book; private volatile int drawn = -1; private long round; private final LruCache<Integer, Bitmap> small = new LruCache<Integer, Bitmap>(24_000) { @Override protected int sizeOf(Integer n, Bitmap b) { return Math.max(1, b.getAllocationByteCount() / 1024); } };
        private final Set<Integer> wished = new HashSet<>();
        /** True for documents whose pages have a picture. */
        private boolean pictures() { return paper != null && source != null && (paper.kind.equals("pdf") || paper.kind.equals("picture")) && drawn != 0; }
        private void draw() { if (pictures() && book == null) rows.renew(); }
        /** Drawing thread. */
        private Papers.Sheets book() throws IOException { if (book == null) { book = Papers.drawer.open(source, paper.kind, password); drawn = book == null ? 0 : book.count(); } return book; }
        private void small(final int n) {
            if (!wished.add(n)) return; final int w = px(60), h = Math.min(px(120), Math.max(px(24), Math.round(w * shape(n)))); round++;
            pen.ask(round, () -> { if (!gone && seen(n)) return true; ui.post(() -> wished.remove(n)); return false; }, () -> {
                Bitmap b = null; boolean never = false; try { Papers.Sheets s = book(); if (s != null && n < s.count()) { b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); b.eraseColor(Color.WHITE); Matrix m = new Matrix(); m.setScale(w / 1000f, w / 1000f); s.draw(n, b, m); } } catch (IOException | RuntimeException | OutOfMemoryError e) { b = null; never = book == null; if (never) drawn = 0; }
                final Bitmap got = b; final boolean none = never; ui.post(() -> { if (gone) return; if (got != null) { small.put(n, got); wished.remove(n); for (int i = 0; i < list.getChildCount(); i++) if (list.getChildAt(i) instanceof HeadView && ((HeadView) list.getChildAt(i)).page == n) ((HeadView) list.getChildAt(i)).set(n); } else if (none) rows.renew(); });
            });
        }
        /** Is this page near the screen? */
        private volatile int from, to; private boolean seen(int n) { return n >= from - 1 && n <= to + 1; }
        @Override public int count() { return paper == null ? 1 : paper.count; }
        @Override public String name(int page) { return paper == null ? "" : paper.name(page); }
        @Override public float shape(int page) { return paper == null ? 1.414f : paper.shape(page); }
        @Override public void draw(int page, Bitmap into, Matrix at, GalleryRules.Reader.Wish still, java.util.function.Consumer<Boolean> done) {
            round++; pen.ask(round, still, () -> { boolean good = false; try { Papers.Sheets s = book(); if (s != null && page < s.count()) { s.draw(page, into, at); good = true; } } catch (IOException | RuntimeException | OutOfMemoryError ignored) {} final boolean g = good; ui.post(() -> done.accept(g)); });
        }
        /** Shows a page large, or goes to its text when it has no picture. */
        void show(int page, int[] box) { if (pictures()) PaperSheet.open(a, k, this, page, box); else jump(page, box); }
        private void jump(int page, int[] box) {
            if (search.isOpen()) search.open(false); int best = -1; for (int i = 0; i < parts.size(); i++) { PaperFile.Part p = parts.get(i); if (p.page == page && (best < 0 || box != null && p.box != null && java.util.Arrays.equals(p.box, box))) best = i; } final int part = best; int at = rows.of(page, -1); if (part >= 0) for (int i = 0; i < rows.getCount(); i++) if (rows.row(i).part == part) { at = i; break; }
            if (at < 0) return; lit = part; list.setSelectionFromTop(at + 1, px(48)); rows.notifyDataSetChanged(); ui.postDelayed(() -> { if (lit == part) { lit = -1; rows.notifyDataSetChanged(); } }, 2500);
        }

        // ------------------------------------------------------------------------------------ the rows

        /** One row of the list: the head of a page (part = -1), a part, or a block of a table. */
        private static final class Row { final int page, part, block; Row(int page, int part, int block) { this.page = page; this.part = part; this.block = block; } }
        private void find(String q) {
            hits = new HashMap<>(); hitCount = 0; if (search.isOpen() && !q.isEmpty()) for (PaperFile.Hit h : PaperFile.find(parts, q)) { List<PaperFile.Hit> here = hits.get(h.part); if (here == null) hits.put(h.part, here = new ArrayList<>()); here.add(h); hitCount++; } rows.renew(); if (hitCount > 0) list.setSelection(0);
        }
        final class Rows extends BaseAdapter implements SectionIndexer {
            private List<Row> all = new ArrayList<>(); private final Map<PaperFile.Part, PaperTable.Grid> grids = new IdentityHashMap<>(); private int room; private Integer[] sections = new Integer[0]; private int[] starts = new int[0];
            Row row(int i) { return i < 0 || i >= all.size() ? null : all.get(i); }
            /** The row of the head of a page, or of its part with this number; -1 when it is not shown. */
            int of(int page, int within) { int first = -1; for (int i = 0, n = 0; i < all.size(); i++) { Row r = all.get(i); if (r.page < page) continue; if (r.page > page) break; if (first < 0) first = i; if (r.part >= 0 && r.block == 0) { if (n == within) return i; n++; } } return first; }
            void renew() {
                List<Row> now = new ArrayList<>(); boolean searches = search.isOpen() && !search.query().isEmpty(); int count = paper == null ? 0 : paper.count, at = 0; boolean heads = pictures() || count > 1; Set<String> edges = new HashSet<>(); List<Integer> first = new ArrayList<>();
                for (int page = 0; page < count; page++) {
                    int begin = now.size(); boolean named = !pictures() && at < parts.size() && parts.get(at).page == page && parts.get(at).kind == 'h' && parts.get(at).text.trim().equalsIgnoreCase(name(page).trim()) && !searches; if (heads && !named) now.add(new Row(page, -1, 0));      // its heading is its name already
                    for (; at < parts.size() && parts.get(at).page <= page; at++) {
                        PaperFile.Part p = parts.get(at); if (searches && !hits.containsKey(at)) continue; if (p.kind == 'e' && !searches && (!edges.add(p.text.replaceAll("\\d+", "#")) || p.text.matches("\\W*(?:Seite|Page|S\\.|p\\.)?\\W*\\d*(?:\\W*(?:von|of|/)\\W*\\d+)?\\W*"))) continue;      // a running head once, page numbers never
                        if (p.kind == 't') { int blocks = (p.cells.length + PaperTable.BLOCK - 1) / PaperTable.BLOCK; for (int b = 0; b < blocks; b++) now.add(new Row(page, at, b)); } else now.add(new Row(page, at, 0));
                    }
                    if (searches && now.size() == begin + 1 && heads) now.remove(begin); else first.add(begin);
                }
                all = now; starts = new int[first.size()]; sections = new Integer[first.size()]; for (int i = 0; i < starts.length; i++) { starts[i] = first.get(i); sections[i] = starts[i] < now.size() ? now.get(starts[i]).page + 1 : i + 1; } boolean fast = count > 12 && !searches; if (list.isFastScrollEnabled() != fast) list.setFastScrollEnabled(fast); notifyDataSetChanged();
            }
            @Override public int getCount() { return all.size(); } @Override public Object getItem(int i) { return i; } @Override public long getItemId(int i) { return i; } @Override public boolean areAllItemsEnabled() { return true; } @Override public int getViewTypeCount() { return 3; }
            @Override public int getItemViewType(int i) { Row r = all.get(i); return r.part < 0 ? 0 : parts.get(r.part).kind == 't' ? 1 : 2; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                Row r = all.get(i); from = Math.min(r.page, rowPage(list.getFirstVisiblePosition(), r.page)); to = Math.max(r.page, rowPage(list.getLastVisiblePosition(), r.page)); if (r.part < 0) { HeadView v = old instanceof HeadView ? (HeadView) old : new HeadView(); v.set(r.page); return v; }
                PaperFile.Part p = parts.get(r.part); if (p.kind != 't') { WordsView v = old instanceof WordsView ? (WordsView) old : new WordsView(); v.set(r.part); return v; }
                int wide = list.getWidth() > 0 ? list.getWidth() - list.getPaddingLeft() - list.getPaddingRight() : a.getResources().getDisplayMetrics().widthPixels - px(32); if (wide != room) { room = wide; grids.clear(); } PaperTable.Grid g = grids.get(p); if (g == null) grids.put(p, g = new PaperTable.Grid(a, k, p, wide));
                FrameLayout box; PaperTable.Slide s; if (old instanceof FrameLayout && ((FrameLayout) old).getChildAt(0) instanceof PaperTable.Slide) { box = (FrameLayout) old; s = (PaperTable.Slide) box.getChildAt(0); } else { box = new FrameLayout(a); box.addView(s = new PaperTable.Slide(a)); } box.setPadding(0, r.block == 0 ? px(6) : 0, 0, (r.block + 1) * PaperTable.BLOCK >= p.cells.length ? px(10) : 0); s.set(k, g, r.block, hits.get(r.part)); return box;
            }
            private int rowPage(int position, int other) { Row r = row(position - 1); return r == null ? other : r.page; }
            @Override public Object[] getSections() { return sections; } @Override public int getPositionForSection(int s) { return starts.length == 0 ? 0 : starts[Math.max(0, Math.min(starts.length - 1, s))] + 1; }
            @Override public int getSectionForPosition(int position) { int s = java.util.Arrays.binarySearch(starts, position - 1); return Math.max(0, s >= 0 ? s : -s - 2); }
        }

        private boolean blank(int n) { for (PaperFile.Part p : parts) if (p.page == n) return false; return shown > n; }
        /** The head of a page: its small picture and its name. */
        private final class HeadView extends LinearLayout {
            private final ImageView picture; private final TextView name, more; private final ImageView sign; private int page = -1;
            HeadView() {
                super(a); setGravity(Gravity.CENTER_VERTICAL); picture = new ImageView(a); picture.setScaleType(ImageView.ScaleType.FIT_XY); picture.setClipToOutline(true); picture.setBackground(Cards.shape(a, k.light ? 0xFFFFFFFF : k.raised, 4)); if (k.light) picture.setElevation(px(1)); LayoutParams p = new LayoutParams(px(60), px(84)); p.setMarginEnd(px(14)); addView(picture, p);
                LinearLayout w = new LinearLayout(a); w.setOrientation(VERTICAL); addView(w, new LayoutParams(0, -2, 1f)); name = Cards.text(a, "", Cards.READ, k.text); name.setTypeface(Cards.medium()); w.addView(name); more = Cards.text(a, "", Cards.DETAIL, k.soft); w.addView(more); sign = Icons.view(a, R.drawable.ic_arrows_out, k.soft, Icons.MID); addView(sign, new LayoutParams(px(48), px(48)));
            }
            void set(int n) {
                page = n; boolean seen = pictures(); setPadding(0, px(n == 0 ? 8 : 22), 0, px(8)); setMinimumHeight(seen ? 0 : px(48)); picture.setVisibility(seen ? VISIBLE : GONE); sign.setVisibility(seen ? VISIBLE : GONE); name.setText(Page.this.name(n)); String s = paper == null ? "" : paper.late(n) ? Lang.t("I could not read all of this page.", "Diese Seite konnte ich nicht ganz lesen.") : paper.state(n) == PaperFile.PICTURE ? Lang.t("This page is only a picture.", "Diese Seite ist nur ein Bild.") : paper.state(n) == PaperFile.SEEN ? blank(n) ? Lang.t("I see no writing here.", "Hier sehe ich keine Schrift.") : Lang.t("Read from a picture", "Von einem Bild gelesen") : "";
                more.setText(s); more.setVisibility(s.isEmpty() ? GONE : VISIBLE); setContentDescription(name.getText() + (s.isEmpty() ? "" : ". " + s) + (seen ? ". " + Lang.t("Tap to see it large.", "Tippen, um sie groß zu sehen.") : "")); setFocusable(seen); setBackground(null);
                if (!seen) { setOnClickListener(null); setClickable(false); return; } setOnClickListener(v -> show(page, null)); LayoutParams p = (LayoutParams) picture.getLayoutParams(); int h = Math.min(px(120), Math.max(px(24), Math.round(px(60) * shape(n)))); if (p.height != h) { p.height = h; picture.setLayoutParams(p); } Bitmap b = small.get(n); picture.setImageBitmap(b); if (b == null) small(n);
            }
        }
        /** Words of a page: a heading, a paragraph, a point of a list, or what stands at the edge. */
        private final class WordsView extends LinearLayout {
            private final TextView mark, words;
            WordsView() { super(a); setBaselineAligned(true); mark = Cards.text(a, "", Cards.READ, k.soft); mark.setMinWidth(px(24)); mark.setPadding(0, 0, px(8), 0); addView(mark); words = Cards.text(a, "", Cards.READ, k.text); addView(words, new LayoutParams(0, -2, 1f)); }
            void set(int part) {
                PaperFile.Part p = parts.get(part); boolean title = p.kind == 'h', edge = p.kind == 'e'; int size = title ? p.depth <= 1 ? 21 : p.depth == 2 ? 18 : 16 : edge ? 13 : Cards.READ; words.setTextSize(size); words.setTypeface(title ? Cards.medium() : android.graphics.Typeface.DEFAULT); words.setTextColor(edge ? k.soft : k.text); words.setLineSpacing(0, title ? 1.1f : 1.22f);
                if (Build.VERSION.SDK_INT >= 28) words.setAccessibilityHeading(title); mark.setText(p.kind == 'i' ? bullet(p.mark) : ""); mark.setVisibility(p.kind == 'i' ? VISIBLE : GONE); setPadding(px(p.kind == 'i' ? 4 + 18 * Math.min(4, p.depth) : 0), px(title ? 14 : p.kind == 'i' ? 3 : 6), 0, px(title ? 4 : p.kind == 'i' ? 3 : 6));
                setBackground(part == lit ? Cards.shape(a, k.surface, Cards.SMALL) : null); List<PaperFile.Hit> here = hits.get(part); if (here == null) { words.setText(p.text); return; } SpannableString s = new SpannableString(p.text); for (PaperFile.Hit h : here) if (h.to <= s.length()) s.setSpan(new BackgroundColorSpan(MotionMath.alpha(k.accent, 0.35f)), h.from, h.to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); words.setText(s);
            }
            private String bullet(String m) { return m.length() == 1 && "-*·–—∙▪■".indexOf(m.charAt(0)) >= 0 ? "•" : m; }
        }
        private void partMenu(View v, int part) {
            final PaperFile.Part p = parts.get(part); List<CharSequence> names = new ArrayList<>(); List<Runnable> acts = new ArrayList<>(); if (pictures()) { names.add(Lang.t("Show on the page", "Auf der Seite zeigen")); acts.add(() -> show(p.page, p.box)); }
            names.add(Lang.t("Copy", "Kopieren")); acts.add(() -> { if (mayCopy()) copy(p.text); }); names.add(Lang.t("Share", "Teilen")); acts.add(() -> { if (mayCopy()) share(p.text); }); Origin.menu(a, v, names.toArray(new CharSequence[0]), acts.toArray(new Runnable[0]));
        }

        // ------------------------------------------------------------------------------------ copy, share, save

        /** A comparison holds words of two files. */
        private boolean mayCopy(JSONObject note) { if (note.optBoolean("shut")) { toast(Lang.t("The maker of the other file does not allow copying it.", "Wer die andere Datei gemacht hat, erlaubt das Kopieren nicht.")); return false; } return mayCopy(); }
        private boolean mayCopy() { if (paper != null && !paper.copy) { toast(Lang.t("The maker of this file does not allow copying it.", "Wer diese Datei gemacht hat, erlaubt das Kopieren nicht.")); return false; } return true; }
        private void menu() {
            List<CharSequence> names = new ArrayList<>(); List<Runnable> acts = new ArrayList<>(); boolean whole = paper != null && paper.next(0, PaperFile.NEW) < 0;
            if (!parts.isEmpty() && whole) {
                names.add(Lang.t("Copy the text", "Text kopieren")); acts.add(() -> { if (mayCopy()) text(this::copy); }); names.add(Lang.t("Share the text", "Text teilen")); acts.add(() -> { if (mayCopy()) text(this::share); });
                names.add(Lang.t("Save as …", "Speichern als …")); acts.add(() -> { if (!mayCopy()) return; List<CharSequence> n = new ArrayList<>(); List<Runnable> r = new ArrayList<>(); n.add("Word"); r.add(() -> save("docx", ".docx")); if (tables > 0) { n.add(Lang.t("Excel (the tables)", "Excel (die Tabellen)")); r.add(() -> save("xlsx", ".xlsx")); } n.add("Text"); r.add(() -> save("txt", ".txt")); Origin.menu(a, menu, n.toArray(new CharSequence[0]), r.toArray(new Runnable[0])); });
            }
            if (!parts.isEmpty()) { names.add(Lang.t("Compare with another document …", "Mit einem anderen Dokument vergleichen …")); acts.add(this::second); names.add(Lang.t("Frequent words", "Häufige Wörter")); acts.add(() -> think("words", "", false)); }
            if (uri != null && "content".equals(uri.getScheme())) { names.add(Lang.t("Open in another app", "In einer anderen App öffnen")); acts.add(this::elsewhere); }
            names.add(Lang.t("Read again from the start", "Von vorn lesen")); acts.add(this::again); names.add(Lang.t("Forget this document …", "Dieses Dokument vergessen …")); acts.add(this::forget); Origin.menu(a, menu, names.toArray(new CharSequence[0]), acts.toArray(new Runnable[0]));
        }
        private void forget() {
            DialogStyle.builder(a).setTitle(Lang.t("Forget this document?", "Dieses Dokument vergessen?")).setMessage(Lang.t("I forget what I have read here, and my answers about it. The file itself stays.", "Ich vergesse, was ich hier gelesen habe, und meine Antworten dazu. Die Datei selbst bleibt.")).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null)
                .setPositiveButton(Lang.t("Forget", "Vergessen"), (d, w) -> { Papers.forget(a, id); dialog.dismiss(); }).show();
        }
        private void copy(String t) { ClipboardManager c = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE); try { if (c != null) c.setPrimaryClip(ClipData.newPlainText("GENESIS", t)); if (Build.VERSION.SDK_INT < 33) toast(Lang.t("Copied", "Kopiert")); } catch (RuntimeException e) { toast(Lang.t("This text is too long to copy. Save it as a file instead.", "Dieser Text ist zum Kopieren zu lang. Speichere ihn als Datei.")); } }
        private void share(String t) {
            if (t.length() > 90_000) { toast(Lang.t("This text is too long to share. Save it as a file instead.", "Dieser Text ist zum Teilen zu lang. Speichere ihn als Datei.")); return; }
            go(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, t), Lang.t("Share the text", "Text teilen")));
        }
        /** The file itself, in the app the phone has for it. */
        private void elsewhere() {
            String type = null; try { type = a.getContentResolver().getType(uri); } catch (RuntimeException ignored) {}
            go(Intent.createChooser(new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type == null ? "*/*" : type).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), Lang.t("Open in another app", "In einer anderen App öffnen")).putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, new android.content.ComponentName[]{new android.content.ComponentName(a, MainActivity.class)}));
        }
        private void go(Intent i) { try { a.startActivity(i); } catch (RuntimeException e) { toast(Lang.t("There is no app for this.", "Dafür gibt es keine App.")); } }
        private interface Work { Object run() throws Exception; }
        /** Runs something beside the page; "done" gets the result on the main thread, or the owner hears why it did not work. */
        private void beside(Work w, java.util.function.Consumer<Object> done) { new Thread(() -> { Object got = null; String why = null; try { got = w.run(); } catch (Exception | OutOfMemoryError e) { why = Papers.said(e); } final Object g = got; final String y = why; ui.post(() -> { if (y != null) toast(y); else if (!gone) done.accept(g); }); }, "genesis-papers-beside").start(); }
        private void text(java.util.function.Consumer<String> done) { final PaperFile p = paper; beside(() -> Papers.text(p, id), t -> done.accept((String) t)); }
        private void save(String kind, String ending) {
            final PaperFile p = paper; beside(() -> { File f = Papers.written(a, p, id, kind); try { return Papers.save(a, f, fileName(title) + ending, kind.equals("txt") ? "text/plain" : kind.equals("docx") ? "application/vnd.openxmlformats-officedocument.wordprocessingml.document" : "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"); } finally { f.delete(); } },
                u -> toast(Build.VERSION.SDK_INT < 29 ? Lang.t("Saved: ", "Gespeichert: ") + ((Uri) u).getPath() : Lang.t("Saved in Download → GENESIS", "Gespeichert unter Download → GENESIS")));
        }

        // ------------------------------------------------------------------------------------ Gen thinks about it

        private boolean thinks; private volatile boolean stopped; private Runnable halt; NoteCard live;      // halt: ends what is going on right now
        private boolean mayThink() {
            if (paper == null || parts.isEmpty()) return false; if (run != null && run.busy()) { toast(Lang.t("First I read to the end. You can stop me if this is enough.", "Erst lese ich bis zum Ende. Du kannst mich stoppen, wenn das reicht.")); return false; } if (thinks) { toast(Lang.t("I am still thinking about the last one.", "Ich denke noch über das Letzte nach.")); return false; } return host != null;
        }
        private void ask() { String q = ask.getText().toString().trim(); if (q.isEmpty()) { ask.requestFocus(); return; } if (!mayThink()) return; keyboard(ask); if (think("ask", q, false)) ask.setText(""); }
        /** A long document can be summed up in a few sentences or page by page. */
        private void sum() {
            if (!mayThink()) return; if (letters < 6000) { think("summary", "", false); return; }
            Origin.menu(a, tool[0], new CharSequence[]{Lang.t("In a few sentences", "In wenigen Sätzen"), Lang.t("In detail, with the pages", "Ausführlich, mit den Seiten")}, new Runnable[]{() -> think("summary", "", false), () -> think("summary", "", true)});
        }
        /** Her core says what to write next and checks what came out; her model writes. Long documents are read part after part. */
        boolean think(String kind, String question, boolean more) {
            if (!mayThink()) return false; if (search.isOpen()) search.open(false); final PaperFile p = paper; final String id = this.id; final int pages = p.read(); final JSONObject data = new JSONObject(), note = new JSONObject();
            try { data.put("id", id).put("question", question).put("long", more).put("drafts", new JSONArray()); note.put("id", System.currentTimeMillis()).put("kind", kind).put("question", question).put("long", more); } catch (JSONException e) { return false; }
            stopped = false; halt = host::stop; final NoteCard card = new NoteCard(note, true);
            boolean goes = host.work(() -> {
                try {
                    JSONArray drafts = data.getJSONArray("drafts"); boolean handed = false;
                    while (true) {
                        JSONObject step = host.core("paper_" + kind, data); if (stopped) return new JSONObject().put("error", ""); if (step.optBoolean("gone") && !handed) { handed = true; Papers.give(p, id, pages); continue; }
                        if (step.has("error") || step.optBoolean("done")) return step; if (step.optBoolean("gone")) throw new IOException(Lang.t("That did not work.", "Das hat nicht geklappt."));
                        final int part = step.optInt("part"), parts = step.optInt("parts"); final JSONObject early = step.has("rows") ? step : null; ui.post(() -> card.progress(part, parts, early)); drafts.put(host.write(step)); if (stopped) return new JSONObject().put("error", "");
                    }
                } catch (Exception e) { return new JSONObject().put("error", stopped ? "" : e.getMessage() == null || e.getMessage().isEmpty() ? Lang.t("That did not work.", "Das hat nicht geklappt.") : e.getMessage()); }
            }, r -> done(card, p, r));
            if (!goes) return false; begins(card); return true;
        }
        private void begins(NoteCard card) { thinks = true; live = card; head.addView(card, 0, gap()); refresh(); list.setSelection(0); }
        /** What came out takes the place of the card that showed how far she is. */
        private void done(NoteCard card, PaperFile p, JSONObject r) {
            if (gone) return; thinks = false; live = null; if (r.has("error")) { head.removeView(card); if (!r.optString("error").isEmpty()) toast(ErrorsGerman.of(r.optString("error"))); refresh(); return; }
            final JSONObject note = card.note; try { for (String key : new String[]{"text", "points", "facts", "rows", "words", "differs"}) if (r.has(key)) note.put(key, r.get(key)); note.put("found", r.optBoolean("found", true)); } catch (JSONException ignored) {}
            keep(p, note, false); int at = head.indexOfChild(card); head.removeView(card); for (int i = 0; i < head.getChildCount(); i++) ((NoteCard) head.getChildAt(i)).open(false); head.addView(new NoteCard(note, false), Math.max(0, at), gap()); refresh(); list.setSelection(0);
        }

        // ------------------------------------------------------------------------------------ two documents beside each other

        /** The owner picks the document to compare with. */
        private void second() { if (!mayThink()) return; waits = this; try { a.startActivityForResult(chooser(), SECOND); } catch (RuntimeException e) { waits = null; toast(Lang.t("There is no app to choose files with.", "Es gibt keine App, mit der man Dateien auswählen kann.")); } }
        /** Reads the second document when she does not know it yet; then code alone compares the two. Main thread. */
        void compare(final Uri from) {
            if (!mayThink()) return; if (search.isOpen()) search.open(false); final PaperFile p = paper; final JSONObject note = new JSONObject(); try { note.put("id", System.currentTimeMillis()).put("kind", "differ").put("uri", from.toString()); } catch (JSONException e) { return; }
            stopped = false; halt = null; final NoteCard card = new NoteCard(note, true); begins(card); new Thread(() -> {
                String called = "", other = "", why = null; PaperFile kept = null; Papers.Source s = null;
                try { called = "file".equals(from.getScheme()) ? String.valueOf(from.getLastPathSegment()) : StorageArchive.displayName(a, from); s = Papers.Source.open(a, from, null); other = s.id(); if (other.equals(id)) why = Lang.t("That is the same file.", "Das ist dieselbe Datei."); else kept = Papers.kept(a, other); } catch (IOException | RuntimeException e) { why = Papers.said(e); }
                final String name = called.isEmpty() || called.equals("resource") ? Lang.t("Document", "Dokument") : called, o = other, w = why; final PaperFile k = kept; final Papers.Source source = s;
                ui.post(() -> { if (gone || w != null || stopped) { if (source != null) source.close(); done(card, p, error(stopped ? "" : w)); return; } try { note.put("name", fileName(name)); } catch (JSONException ignored) {} readSecond(card, p, o, source, name, k); });
            }, "genesis-papers-compare").start();
        }
        private static JSONObject error(String why) { try { return new JSONObject().put("error", why == null ? "" : why); } catch (JSONException e) { return new JSONObject(); } }
        private void readSecond(final NoteCard card, final PaperFile p, final String other, Papers.Source source, String name, PaperFile kept) {
            if (kept != null && kept.next(0, PaperFile.NEW) < 0 && (kept.how(PaperFile.PICTURE) == 0 || kept.how(PaperFile.PICTURE) > Papers.FEW || !Papers.eyes.ready(a))) { source.close(); lay(card, p, other, kept); return; }
            final Papers.Run r = Papers.read(a, other, source, name, kept, "", false); halt = r::stop; card.says(Lang.t("I am reading the other document …", "Ich lese das andere Dokument …"), -1f);
            r.watchers.add(new Papers.Watcher() {
                @Override public void read(Papers.Run x) {
                    if (gone) { x.watchers.remove(this); return; } PaperFile q = x.paper;
                    if (x.busy()) { if (q != null) card.says(Lang.t("I am reading the other document …", "Ich lese das andere Dokument …"), Math.min(1f, x.state == Papers.Run.LOOKS ? (x.at + x.part / 1000f) / q.count : q.read() / (float) q.count)); return; }
                    x.watchers.remove(this); if (x.state == Papers.Run.DONE) { lay(card, p, other, q); return; }
                    done(card, p, error(stopped ? "" : x.state == Papers.Run.LOCKED ? Lang.t("The other file has a password. Open it by itself first, then I can compare it.", "Die andere Datei hat ein Passwort. Öffne sie zuerst für sich, dann kann ich sie vergleichen.") : x.state == Papers.Run.FAILED ? x.error : Lang.t("I had to stop comparing. Try again.", "Ich musste das Vergleichen abbrechen. Versuch es noch einmal.")));
                }
            });
        }
        /** Lays the two beside each other. */
        private void lay(final NoteCard card, final PaperFile p, final String other, final PaperFile q) {
            if (q.how(PaperFile.PICTURE) == q.count) { done(card, p, error(Lang.t("The other document is only pictures. Open it by itself first and let me read it.", "Das andere Dokument besteht nur aus Bildern. Öffne es zuerst für sich und lass es mich lesen."))); return; }
            halt = null; card.says(Lang.t("I am comparing …", "Ich vergleiche …"), -1f); final String mine = id; try { card.note.put("shut", !q.copy); } catch (JSONException ignored) {}
            new Thread(() -> {
                JSONObject got; try { got = Papers.differ(p, mine, q, other, far -> { ui.post(() -> { if (!gone) card.says(Lang.t("I am comparing …", "Ich vergleiche …"), (float) far); }); return !stopped && !gone; }); if (got == null) got = error(""); } catch (Exception | OutOfMemoryError e) { got = error(Papers.said(e)); }
                final JSONObject r = got; ui.post(() -> done(card, p, r));
            }, "genesis-papers-compare").start();
        }
        private void keep(PaperFile p, JSONObject note, boolean away) { final File f = Papers.file(a, id); new Thread(() -> { try { p.note(note, away); p.keep(f, Papers.phone); } catch (IOException | RuntimeException ignored) {} }, "genesis-papers-note").start(); }
        private LinearLayout.LayoutParams gap() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.setMargins(0, px(4), 0, px(8)); return p; }
        /** The cards of earlier summaries and answers, the newest first. Only the newest is open; the others show one line until they are tapped. */
        private void cards() { head.removeAllViews(); if (live != null) head.addView(live, gap()); if (paper != null) for (JSONObject n : paper.notes()) head.addView(new NoteCard(n, false), live == null ? 0 : 1, gap()); for (int i = 1; i < head.getChildCount(); i++) ((NoteCard) head.getChildAt(i)).open(false); }

        /** Something Gen wrote about the document. While she still writes it shows how far she is. */
        final class NoteCard extends LinearLayout {
            private final JSONObject note; private ProgressButton bar; private final String kind; private final LinearLayout body, top; private TextView name, first; private ImageView dots; private boolean open = true;
            NoteCard(JSONObject note, boolean writes) {
                super(a); this.note = note; setOrientation(VERTICAL); setPadding(px(16), px(8), px(8), px(12)); setBackground(Cards.shape(a, k.surface, Cards.CARD)); kind = note.optString("kind"); boolean asks = kind.equals("ask"), keeps = kind.equals("remember"), does = kind.equals("todo"), lies = kind.equals("differ");
                top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); top.setMinimumHeight(px(48)); addView(top); top.addView(Icons.view(a, asks ? R.drawable.ic_chat_circle_text : keeps ? R.drawable.ic_brain : does ? R.drawable.ic_list_checks : kind.equals("words") ? R.drawable.ic_magnifying_glass : lies ? R.drawable.ic_files : R.drawable.ic_file_text, k.accent, Icons.MID), new LayoutParams(px(20), px(20)));
                name = Cards.text(a, asks ? note.optString("question") : keeps ? Lang.t("I can remember this", "Das kann ich mir merken") : does ? Lang.t("What you have to do", "Was du tun musst") : kind.equals("words") ? Lang.t("Frequent words", "Häufige Wörter") : lies ? note.optString("name").isEmpty() ? Lang.t("Comparing", "Vergleich") : Lang.t("Compared with ", "Verglichen mit ") + Lang.t("“", "„") + note.optString("name") + Lang.t("”", "“") : Lang.t("Summary", "Kurzfassung"), Cards.READ, k.text); name.setTypeface(Cards.medium()); first = Cards.text(a, "", Cards.DETAIL, k.soft); first.setSingleLine(true); first.setEllipsize(TextUtils.TruncateAt.END); first.setVisibility(GONE); LinearLayout names = new LinearLayout(a); names.setOrientation(VERTICAL); names.setPadding(px(10), 0, px(4), 0); names.addView(name); names.addView(first); top.addView(names, new LayoutParams(0, -2, 1f)); body = new LinearLayout(a); body.setOrientation(VERTICAL);
                if (writes) {
                    bar = new ProgressButton(a, k, "", true); addView(bar, new LayoutParams(-1, -2)); bar.start(); bar.note(Lang.t("I am reading it …", "Ich lese es …")); bar.progress(-1); addView(body);
                    TextView stop = Cards.text(a, Lang.t("Stop", "Stopp"), Cards.DETAIL, k.text); stop.setTypeface(Cards.medium()); stop.setGravity(Gravity.CENTER); stop.setPadding(px(16), 0, px(16), 0); stop.setBackground(Cards.touch(a, k, k.raised, 24)); stop.setOnClickListener(v -> { stopped = true; stop.setEnabled(false); stop.setAlpha(0.5f); if (halt != null) halt.run(); }); top.addView(stop, new LayoutParams(-2, px(48))); return;
                }
                addView(body); dots = key(R.drawable.ic_dots_three_vertical, Lang.t("More", "Mehr"), null); dots.setOnClickListener(v -> Origin.menu(a, dots, new CharSequence[]{Lang.t("Copy", "Kopieren"), Lang.t("Share", "Teilen"), Lang.t("Take away", "Wegnehmen")}, new Runnable[]{() -> { if (mayCopy(note)) copy(plain()); }, () -> { if (mayCopy(note)) share(plain()); }, () -> { head.removeView(this); if (paper != null) keep(paper, note, true); refresh(); }})); top.addView(dots, new LayoutParams(px(48), px(48)));
                fill(note); top.setFocusable(true); top.setOnClickListener(v -> open(!open)); open(true);
            }
            /** Closed, the card is one line: what it is and how it begins. */
            void open(boolean on) {
                if (bar != null) return; open = on; body.setVisibility(on ? VISIBLE : GONE); dots.setVisibility(on ? VISIBLE : GONE); name.setSingleLine(!on); name.setMaxLines(on ? 4 : 1); name.setEllipsize(TextUtils.TruncateAt.END); String s = on ? "" : begins(); first.setText(s); first.setVisibility(s.isEmpty() ? GONE : VISIBLE); setPadding(px(16), px(on ? 8 : 4), px(8), px(on ? 12 : 4));
                top.setContentDescription(name.getText() + (s.isEmpty() ? "" : ". " + s) + ". " + (on ? Lang.t("Tap to close.", "Tippen zum Schließen.") : Lang.t("Tap to open.", "Tippen zum Öffnen.")));
            }
            private String begins() { String t = note.optString("text"); for (String key : new String[]{"rows", "points"}) { JSONArray p = note.optJSONArray(key); if (t.isEmpty() && p != null && p.length() > 0 && p.optJSONObject(0) != null) t = p.optJSONObject(0).optString("text"); } return t.replace('\n', ' '); }
            private void fill(JSONObject from) {
                body.removeAllViews(); picks.clear(); JSONArray points = from.optJSONArray("points"), rows = from.optJSONArray("rows"), facts = from.optJSONArray("facts"); boolean asks = kind.equals("ask"), keeps = kind.equals("remember");
                if (!from.optString("text").isEmpty()) { TextView t = Cards.text(a, marks(from.optString("text"), points), Cards.READ, k.text); t.setLineSpacing(0, 1.18f); t.setPadding(0, px(4), px(8), px(6)); t.setMovementMethod(LinkMovementMethod.getInstance()); t.setHighlightColor(0); body.addView(t); }
                if (rows != null) for (int i = 0; i < rows.length(); i++) { JSONObject r = rows.optJSONObject(i); if (r == null) continue; if (r.optString("kind").equals("can") && i > 0 && !rows.optJSONObject(i - 1).optString("kind").equals("can")) caption(Lang.t("You may also", "Das kannst du außerdem")); deed(r); } if (facts != null && facts.length() > 0) { caption(Lang.t("In this letter", "In diesem Schreiben")); for (int i = 0; i < facts.length(); i++) fact(facts.optJSONObject(i)); }
                if (from.optJSONArray("words") != null) words(from.optJSONArray("words")); if (from.optJSONArray("differs") != null) differs(from.optJSONArray("differs"), 0);
                if (points != null) for (int i = 0; i < points.length(); i++) if (keeps) offer(points.optJSONObject(i)); else point(points.optJSONObject(i), asks || rows == null && !from.optBoolean("long") && !from.optString("text").isEmpty()); if (keeps) keeper();
            }
            /** @param early what the core has found already while her model still writes, or null */
            void progress(int part, int parts, JSONObject early) { if (bar == null) return; bar.note(parts <= 1 ? Lang.t("I am writing …", "Ich schreibe …") : Lang.t("Part ", "Teil ") + part + Lang.t(" of ", " von ") + parts); bar.progress(parts <= 1 ? -1f : (part - 1f) / parts); if (early != null && body.getChildCount() == 0) { JSONObject known = early.optJSONObject("known"); try { fill(new JSONObject().put("rows", early.optJSONArray("rows")).put("facts", known == null ? null : known.optJSONArray("facts"))); } catch (JSONException ignored) {} } }
            /** What goes on right now, in words. far: 0 to 1, or -1 when nobody knows. */
            void says(String what, float far) { if (bar == null) return; bar.note(what); bar.progress(far); }
            private void caption(String says) { TextView t = Cards.text(a, says, Cards.DETAIL, k.soft); t.setTypeface(Cards.medium()); t.setPadding(0, px(14), 0, px(2)); body.addView(t); }
            private int[] box(JSONObject p) { JSONArray x = p.optJSONArray("x"); return x == null || x.length() != 4 ? null : new int[]{x.optInt(0), x.optInt(1), x.optInt(2), x.optInt(3)}; }
            private TextView mark(JSONObject p) { TextView t = Cards.text(a, one(p.optString("mark")), Cards.LABEL, k.accent); t.setFontFeatureSettings("tnum"); t.setTypeface(Cards.medium()); return t; }
            private LinearLayout line(final JSONObject p) { LinearLayout row = new LinearLayout(a); row.setMinimumHeight(px(48)); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(0, px(6), px(8), px(6)); row.setBackground(Cards.touch(a, k, 0, Cards.SMALL)); row.setFocusable(true); row.setOnClickListener(v -> show(p.optInt("page"), box(p))); body.addView(row); return row; }
            /** What stands beside each other in a row begins on the same line; a short row stays in the middle of its 48 dp. */
            private LinearLayout beside(LinearLayout row) { LinearLayout both = new LinearLayout(a); both.setGravity(Gravity.TOP); row.addView(both, new LayoutParams(0, -2, 1f)); return both; }
            /** One thing that is written there, with its page. A tap shows the place. */
            private void point(JSONObject p, boolean quote) {
                if (p == null) return; LinearLayout row = line(p), both = beside(row); TextView at = mark(p); at.setMinWidth(px(48)); at.setMaxWidth(px(96)); at.setPadding(0, 0, px(8), 0); both.addView(at); TextView t = Cards.text(a, quote ? Lang.t("“", "„") + p.optString("text") + Lang.t("”", "“") : p.optString("text"), 15, quote ? k.soft : k.text); t.setLineSpacing(0, 1.15f); both.addView(t, new LayoutParams(0, -2, 1f)); row.setContentDescription(p.optString("mark") + ": " + p.optString("text"));
            }
            /** The words that stand there most often, with how often. A tap looks for the word. */
            private void words(JSONArray from) {
                Wrap all = new Wrap(a, px(6)); body.addView(all, new LayoutParams(-1, -2)); if (from.length() == 0) { TextView none = Cards.text(a, Lang.t("No word stands here twice.", "Kein Wort steht hier zweimal."), 15, k.soft); none.setPadding(0, px(4), 0, px(6)); body.addView(none); }
                for (int i = 0; i < from.length(); i++) {
                    JSONObject w = from.optJSONObject(i); if (w == null) continue; final String word = w.optString("word"); SpannableString s = new SpannableString(word + "  " + w.optInt("count")); s.setSpan(new ForegroundColorSpan(k.soft), word.length(), s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    TextView t = Cards.text(a, s, 15, k.text); t.setSingleLine(true); t.setGravity(Gravity.CENTER); t.setMinHeight(px(48)); t.setBackground(new android.graphics.drawable.InsetDrawable(Cards.touch(a, k, k.raised, 20), 0, px(4), 0, px(4))); t.setPadding(px(14), 0, px(14), 0); t.setFocusable(true); t.setOnClickListener(v -> { search.open(true); search.field.setText(word); search.field.setSelection(word.length()); list.setSelection(0); });
                    t.setContentDescription(word + ", " + w.optInt("count") + Lang.t(" times. Tap to look for it.", "-mal. Tippen zum Suchen.")); all.addView(t);
                }
            }
            private static final int AT_ONCE = 25;
            /** The differences of two documents, some at a time: many hundred views would make the page slow. */
            private void differs(final JSONArray all, int from) {
                int to = Math.min(all.length(), from + AT_ONCE); for (int i = from; i < to; i++) differs(all.optJSONObject(i)); if (to == all.length()) return; final int next = to, left = all.length() - to;
                final TextView more = Cards.text(a, left == 1 ? Lang.t("Show one more", "Noch einen zeigen") : Lang.t("Show ", "Weitere ") + Math.min(left, AT_ONCE) + Lang.t(" more", " zeigen"), Cards.DETAIL, k.text); more.setTypeface(Cards.medium()); more.setGravity(Gravity.CENTER); more.setBackground(Cards.touch(a, k, k.raised, 24)); more.setFocusable(true);
                more.setOnClickListener(v -> { body.removeView(more); differs(all, next); }); LayoutParams p = new LayoutParams(-1, px(48)); p.setMargins(0, px(8), px(8), px(2)); body.addView(more, p);
            }
            /** One difference: how it stands here and how it stands there, or what only one of the two has. */
            private void differs(JSONObject d) {
                if (d == null) return; LinearLayout tile = new LinearLayout(a); tile.setOrientation(VERTICAL); tile.setBackground(Cards.shape(a, k.raised, Cards.SMALL)); tile.setPadding(px(4), px(2), px(4), px(2)); LayoutParams p = new LayoutParams(-1, -2); p.setMargins(0, px(8), px(8), 0); body.addView(tile, p); String name = d.optString("name"); JSONObject here = d.optJSONObject("here"), there = d.optJSONObject("there");
                if (!name.isEmpty()) { TextView t = Cards.text(a, name, Cards.LABEL, k.soft); t.setTypeface(Cards.medium()); t.setPadding(px(8), px(6), px(8), 0); tile.addView(t); }
                if (here != null) side(tile, here, there == null ? Lang.t("Only here", "Nur hier") : Lang.t("Here", "Hier"), true); if (there != null) side(tile, there, here == null ? Lang.t("Only there", "Nur dort") : Lang.t("There", "Dort"), false);
            }
            /** What one of the two says, with the words that differ. A tap shows the place, in the other document too. */
            private void side(LinearLayout tile, final JSONObject p, String who, final boolean here) {
                LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.CENTER_VERTICAL); row.setMinimumHeight(px(48)); row.setPadding(px(8), px(6), px(8), px(6)); row.setBackground(Cards.touch(a, k, 0, Cards.SMALL)); row.setFocusable(true); tile.addView(row); LinearLayout both = beside(row), at = new LinearLayout(a); at.setOrientation(VERTICAL); at.setMinimumWidth(px(64)); at.setPadding(0, 0, px(8), 0); both.addView(at, new LayoutParams(-2, -2));
                TextView w = Cards.text(a, who, Cards.LABEL, k.soft); w.setTypeface(Cards.medium()); at.addView(w); TextView m = mark(p); m.setMaxWidth(px(96)); at.addView(m); at.setBaselineAlignedChildIndex(0); SpannableString s = new SpannableString(p.optString("text")); JSONArray marks = p.optJSONArray("differs");
                if (marks != null) for (int i = 0; i < marks.length(); i++) { JSONArray x = marks.optJSONArray(i); int a1 = x == null ? -1 : x.optInt(0, -1), b1 = x == null ? -1 : x.optInt(1, -1); if (a1 >= 0 && b1 > a1 && b1 <= s.length()) s.setSpan(new BackgroundColorSpan(MotionMath.alpha(k.accent, 0.35f)), a1, b1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
                TextView t = Cards.text(a, s, 15, k.text); t.setLineSpacing(0, 1.15f); both.addView(t, new LayoutParams(0, -2, 1f)); row.setContentDescription(who + ", " + p.optString("mark") + ": " + p.optString("text"));
                row.setOnClickListener(v -> { if (here) show(p.optInt("page"), box(p)); else if (!note.optString("uri").isEmpty()) PaperScreen.open(a, Uri.parse(note.optString("uri")), null, null, null, p.optInt("page"), box(p)); });
            }
            /** Something that has to be done or that happens: the day, how long it is until then, and what. */
            private void deed(final JSONObject p) {
                if (p == null) return; LinearLayout row = line(p); LocalDate day = null; try { if (!p.optString("day").isEmpty()) day = LocalDate.parse(p.optString("day")); } catch (RuntimeException ignored) {} long left = day == null ? 0 : ChronoUnit.DAYS.between(LocalDate.now(), day); boolean must = p.optString("kind").equals("must"), over = day != null && left < 0;
                LinearLayout both = beside(row), when = new LinearLayout(a); when.setOrientation(VERTICAL); when.setMinimumWidth(Math.max(px(84), Math.round(Cards.text(a, "", Cards.LABEL, 0).getPaint().measureText(Lang.t("in 300 days", "in 300 Tagen"))) + px(10))); when.setPadding(0, 0, px(10), 0); both.addView(when, new LayoutParams(-2, -2)); String until = day == null ? "" : over ? Lang.t("over", "vorbei") : left == 0 ? Lang.t("today", "heute") : left == 1 ? Lang.t("tomorrow", "morgen") : Lang.t("in " + left + " days", "in " + left + " Tagen");
                if (day != null) { TextView t = Cards.text(a, day(day), 15, over ? k.soft : k.accent); t.setTypeface(Cards.medium()); when.addView(t); TextView l = Cards.text(a, until, Cards.LABEL, must && !over && left <= 3 ? k.light ? k.danger : k.dangerText : k.soft); when.addView(l); } else when.addView(Icons.view(a, p.optString("term").isEmpty() ? R.drawable.ic_check_circle : R.drawable.ic_hourglass_medium, k.accent, Icons.MID), new LayoutParams(px(20), px(20))); if (day != null) when.setBaselineAlignedChildIndex(0);
                LinearLayout w = new LinearLayout(a); w.setOrientation(VERTICAL); both.addView(w, new LayoutParams(0, -2, 1f)); TextView t = Cards.text(a, p.optString("text"), 15, over ? k.soft : k.text); t.setLineSpacing(0, 1.15f); w.addView(t); w.setBaselineAlignedChildIndex(0); String more = (p.optString("time").isEmpty() ? "" : p.optString("time") + Lang.t("", " Uhr") + " · ") + (p.optString("term").isEmpty() ? "" : p.optString("term") + " · ") + one(p.optString("mark")); TextView m = Cards.text(a, more, Cards.LABEL, k.soft); m.setPadding(0, px(2), 0, 0); w.addView(m);
                row.setContentDescription((day == null ? "" : day(day) + ", " + until + ". ") + p.optString("text") + ". " + more); if (day == null || over) return; final LocalDate d = day; ImageView plan = key(R.drawable.ic_calendar_blank, Lang.t("Put it into the calendar", "In den Kalender eintragen"), v -> plan(p, d)); row.addView(plan, new LayoutParams(px(48), px(48)));
            }
            private String day(LocalDate d) { return d.format(java.time.format.DateTimeFormatter.ofPattern(Math.abs(ChronoUnit.DAYS.between(LocalDate.now(), d)) < 300 ? Lang.t("d MMM", "d. MMM") : Lang.t("d MMM yy", "d. MMM yy"), Lang.german() ? Locale.GERMAN : Locale.ENGLISH)); }
            /** The calendar app opens with everything filled in; the owner saves it there. */
            private void plan(JSONObject p, LocalDate day) {
                Intent i = new Intent(Intent.ACTION_INSERT).setData(CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, p.optString("text")).putExtra(CalendarContract.Events.DESCRIPTION, fileName(title) + ", " + p.optString("mark")); String[] t = p.optString("time").split(":"); boolean clock = t.length == 2;
                Calendar c = Calendar.getInstance(clock ? TimeZone.getDefault() : TimeZone.getTimeZone("UTC")); c.clear(); c.set(day.getYear(), day.getMonthValue() - 1, day.getDayOfMonth(), clock ? Integer.parseInt(t[0]) : 0, clock ? Integer.parseInt(t[1]) : 0); go(i.putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, c.getTimeInMillis()).putExtra(CalendarContract.EXTRA_EVENT_ALL_DAY, !clock));
            }
            /** Who wrote it, the sum, the account, the numbers. A tap offers what can be done with it. */
            private void fact(final JSONObject p) {
                if (p == null) return; final String what = p.optString("kind"), value = p.optString("value"), bare = p.optString("copy", value); LinearLayout row = line(p); LinearLayout w = new LinearLayout(a); w.setOrientation(VERTICAL); row.addView(w, new LayoutParams(0, -2, 1f)); w.addView(Cards.text(a, p.optString("name"), Cards.LABEL, k.soft)); TextView v = Cards.text(a, value, 15, k.text); if (what.equals("sum")) v.setTypeface(Cards.medium()); w.addView(v); row.addView(mark(p)); row.setContentDescription(p.optString("name") + ": " + value);
                row.setOnClickListener(x -> { List<CharSequence> names = new ArrayList<>(); List<Runnable> acts = new ArrayList<>(); if (what.equals("phone")) { names.add(Lang.t("Call", "Anrufen")); acts.add(() -> go(new Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", bare, null)))); } if (what.equals("mail")) { names.add(Lang.t("Write an e-mail", "E-Mail schreiben")); acts.add(() -> go(new Intent(Intent.ACTION_SENDTO, Uri.fromParts("mailto", bare, null)))); }
                    names.add(Lang.t("Copy", "Kopieren")); acts.add(() -> { if (mayCopy()) copy(bare); }); names.add(pictures() ? Lang.t("Show on the page", "Auf der Seite zeigen") : Lang.t("Show the place", "Stelle zeigen")); acts.add(() -> show(p.optInt("page"), box(p))); Origin.menu(a, row, names.toArray(new CharSequence[0]), acts.toArray(new Runnable[0])); });
            }
            private final List<SquashSwitch> picks = new ArrayList<>(); private TextView keep;
            private void offer(JSONObject p) {
                if (p == null) return; if (p.optBoolean("kept")) { body.addView(remembered(p.optString("text"))); return; }
                SquashSwitch s = new SquashSwitch(a, k); s.setText(p.optString("text")); s.setTextSize(15); s.setTag(p); s.setPadding(0, px(6), px(8), px(6)); s.setMinimumHeight(px(48)); s.setChecked(true); s.setOnCheckedChangeListener((b, on) -> countPicks()); picks.add(s); body.addView(s, new LayoutParams(-1, -2));
            }
            /** Something she has in her memory now. */
            private View remembered(String text) {
                LinearLayout row = new LinearLayout(a); row.setPadding(0, px(8), px(8), px(8)); row.setContentDescription(text + ", " + Lang.t("remembered", "gemerkt")); row.setFocusable(true); TextView t = Cards.text(a, text, 15, k.soft); t.setLineSpacing(0, 1.15f); row.addView(t, new LayoutParams(0, -2, 1f));
                LayoutParams p = new LayoutParams(px(20), px(20)); p.setMargins(px(12), px(1), px(16), 0); row.addView(Icons.view(a, R.drawable.ic_check_circle, k.accent, Icons.MID), p); return row;
            }
            private void keeper() {
                if (picks.isEmpty()) return; keep = Cards.text(a, "", 15, k.onAccent); keep.setTypeface(Cards.medium()); keep.setGravity(Gravity.CENTER); keep.setBackground(Cards.touch(a, k, k.accent, 24)); LayoutParams p = new LayoutParams(-1, px(48)); p.setMargins(0, px(8), px(8), px(2)); body.addView(keep, p); keep.setOnClickListener(v -> keepIt()); countPicks();
            }
            private int countPicks() { int n = 0; for (SquashSwitch s : picks) if (s.isChecked()) n++; if (keep != null) { keep.setText(n == 1 ? Lang.t("Remember this one", "Das merken") : Lang.t("Remember these ", "Diese ") + n + Lang.t("", " merken")); keep.setEnabled(n > 0); keep.setAlpha(n > 0 ? 1f : 0.5f); } return n; }
            private void keepIt() {
                if (host == null || countPicks() == 0) return; final List<SquashSwitch> chosen = new ArrayList<>(); final JSONArray rows = new JSONArray(); for (SquashSwitch s : picks) if (s.isChecked()) { chosen.add(s); rows.put(s.getTag()); } keep.setEnabled(false);
                boolean goes = host.work(() -> { try { return host.core("paper_keep", new JSONObject().put("rows", rows).put("title", fileName(title))); } catch (Exception e) { return new JSONObject().put("error", Lang.t("That did not work.", "Das hat nicht geklappt.")); } }, r -> {
                    if (gone) return; if (r.has("error")) { countPicks(); toast(ErrorsGerman.of(r.optString("error"))); return; }
                    for (SquashSwitch s : chosen) { JSONObject p = (JSONObject) s.getTag(); try { p.put("kept", true); } catch (JSONException ignored) {} picks.remove(s); int at = body.indexOfChild(s); body.removeView(s); body.addView(remembered(p.optString("text")), Math.max(0, at)); }
                    if (picks.isEmpty()) { body.removeView(keep); keep = null; } else countPicks(); if (paper != null) keep(paper, note, false);
                });
                if (!goes) countPicks();
            }
            private String plain() {
                StringBuilder b = new StringBuilder(); if (kind.equals("ask")) b.append(note.optString("question")).append("\n\n"); if (kind.equals("differ")) b.append(name.getText()).append("\n\n"); b.append(note.optString("text")); JSONArray two = note.optJSONArray("differs");
                if (two != null) for (int i = 0; i < two.length(); i++) { JSONObject d = two.optJSONObject(i); if (d == null) continue; b.append('\n'); for (String side : new String[]{"here", "there"}) { JSONObject x = d.optJSONObject(side); if (x == null) continue; boolean one = !d.has(side.equals("here") ? "there" : "here"); b.append('\n').append(side.equals("here") ? one ? Lang.t("Only here", "Nur hier") : Lang.t("Here", "Hier") : one ? Lang.t("Only there", "Nur dort") : Lang.t("There", "Dort")).append(" (").append(x.optString("mark")).append("): ").append(x.optString("text")); } } JSONArray many = note.optJSONArray("words"); if (many != null) for (int i = 0; i < many.length(); i++) b.append(i == 0 ? "\n" : ", ").append(many.optJSONObject(i).optString("word")).append(" (").append(many.optJSONObject(i).optInt("count")).append(')'); for (String key : new String[]{"rows", "facts", "points"}) { JSONArray p = note.optJSONArray(key); if (p != null) for (int i = 0; i < p.length(); i++) { JSONObject x = p.optJSONObject(i); if (x == null) continue; if (b.length() > 0) b.append('\n'); if (key.equals("facts")) b.append(x.optString("name")).append(": ").append(x.optString("value")); else b.append(key.equals("rows") && !x.optString("day").isEmpty() ? x.optString("day") + ": " : "").append(x.optString("text")).append(" (").append(x.optString("mark")).append(')'); } } return b.toString().trim();
            }
        }
        /** Puts its parts beside each other and begins a new line when one does not fit any more. */
        private static final class Wrap extends ViewGroup {
            private final int gap; Wrap(Context c, int gap) { super(c); this.gap = gap; }
            private int place(int width, boolean puts) {
                int x = 0, y = 0, high = 0; for (int i = 0; i < getChildCount(); i++) { View v = getChildAt(i); int w = v.getMeasuredWidth(), h = v.getMeasuredHeight(); if (x > 0 && x + w > width) { x = 0; y += high; high = 0; } if (puts) v.layout(x, y, x + w, y + h); x += w + gap; high = Math.max(high, h); } return y + high;
            }
            @Override protected void onMeasure(int w, int h) { int width = MeasureSpec.getSize(w); measureChildren(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED); setMeasuredDimension(width, place(width, false)); }
            @Override protected void onLayout(boolean changed, int l, int t, int r, int b) { place(r - l, true); }
        }
        /** "p. 1" never breaks at the end of a line. */
        private static String one(String mark) { return mark.length() > 12 ? mark : mark.replace(' ', '\u00a0'); }
        /** The pages she names can be tapped. */
        private CharSequence marks(String t, JSONArray points) {
            if (points != null) for (int i = 0; i < points.length(); i++) { JSONObject p = points.optJSONObject(i); String m = p == null ? "" : p.optString("mark"); if (!m.isEmpty()) t = t.replace("(" + m + ")", "(" + one(m) + ")").replace(", " + m, ", " + one(m)).replace("(" + m + ",", "(" + one(m) + ","); }
            SpannableString s = new SpannableString(t); Set<String> done = new HashSet<>(); if (points != null) for (int i = 0; i < points.length(); i++) {
                final JSONObject p = points.optJSONObject(i); String m = p == null ? "" : one(p.optString("mark")); if (m.isEmpty() || !done.add(m)) continue; JSONArray x = p.optJSONArray("x"); final int[] box = x == null || x.length() != 4 ? null : new int[]{x.optInt(0), x.optInt(1), x.optInt(2), x.optInt(3)};
                for (int at = 0; (at = t.indexOf(m, at)) >= 0; at += m.length()) { int end = at + m.length(); if (at == 0 || "( ".indexOf(t.charAt(at - 1)) < 0 || end < t.length() && Character.isLetterOrDigit(t.charAt(end))) continue; s.setSpan(new ClickableSpan() { @Override public void onClick(View v) { show(p.optInt("page"), box); } @Override public void updateDrawState(android.text.TextPaint q) { q.setColor(k.accent); q.setTypeface(Cards.medium()); } }, at, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
            } return s;
        }

        void end() {
            gone = true; ui.removeCallbacksAndMessages(null); StudioService.JOBS.unlisten(loads); if (waits == this) waits = null; if (thinks) { stopped = true; if (halt != null) halt.run(); } final Papers.Run r = run; if (r != null) r.watchers.remove(watcher); final boolean reads = r != null && r.busy();
            // What draws the pages is closed by the thread that uses it; then nobody needs the file any more, unless she reads on.
            pen.ask(Long.MAX_VALUE, () -> true, () -> { if (book != null) book.close(); book = null; if (source != null) source.close(); ui.post(pen::close); }); if (!reads && !id.isEmpty()) Papers.away(id);
            if (closed == null) return; if (!reads) { closed.run(); return; } r.watchers.add(new Papers.Watcher() { @Override public void read(Papers.Run x) { if (!x.busy()) { x.watchers.remove(this); closed.run(); } } });
        }
    }
}
