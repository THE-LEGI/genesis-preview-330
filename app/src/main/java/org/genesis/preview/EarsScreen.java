package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.ColorDrawable;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.method.LinkMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.webkit.MimeTypeMap;
import android.widget.AbsListView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.SeekBar;
import android.widget.TextView;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: what is said in a sound or a video, to read, to search and to listen to. The text grows while Gen listens; the page may be closed meanwhile.
 * A tap on a line plays from there. Gen can sum it up, answer questions about it and keep what matters; every time mark she writes was checked before.
 */
final class EarsScreen {
    private EarsScreen() {}

    /** What the page needs from the app. The main window sets {@link #host} when it opens and takes it away when it is destroyed. */
    interface Host {
        /** True for the light look. */
        boolean light();
        /**
         * Runs a job in the app's one line of work, never two at a time, and hands its result to "done" on the main thread.
         * False when Gen is busy with something else; the app has told the owner so.
         */
        boolean work(Job job, Done done);
        /** A command of the Python core. Only inside a job. */
        JSONObject core(String command, JSONObject data) throws Exception;
        /** Gen's own model writes on the phone. The step holds "prompt", "tokens" and "seconds". Only inside a job. */
        String write(JSONObject step) throws Exception;
        /** Ends what is being written. */
        void stop();
    }
    interface Job { JSONObject run() throws Exception; }
    interface Done { void done(JSONObject result); }
    static Host host;

    /** True for a recording that lies on the phone; she does not listen to addresses in the web. */
    static boolean can(Uri uri) { return uri != null && ("content".equals(uri.getScheme()) || "file".equals(uri.getScheme())); }
    /** @param title null = the page looks up what the recording is called */
    static void open(Activity a, Uri uri, String title) { open(a, uri, null, title, null); }
    static void open(Activity a, File file, String title) { open(a, null, file, title, null); }
    /** @param closed runs when nobody needs the file any more: the page is closed and she does not listen to it (for own videos that are unsealed only as long as needed). */
    static void open(Activity a, Uri uri, File file, String title, Runnable closed) {
        if (a == null || a.isFinishing() || uri == null && file == null) { if (closed != null) closed.run(); return; }
        final Dialog dialog = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar); final Page p = new Page(a, dialog, uri, file, title, closed);
        dialog.setContentView(p.frame); MusicScreen.insets(p.frame); dialog.setVolumeControlStream(AudioManager.STREAM_MUSIC); Window w = dialog.getWindow();
        if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new ColorDrawable(p.ground)); w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); }
        Viewer.immerse(w); Viewer.track(dialog, true);
        dialog.setOnDismissListener(d -> { Viewer.track(dialog, false); p.end(); });
        dialog.setOnKeyListener((d, code, e) -> { if (code != KeyEvent.KEYCODE_BACK || !p.search.isOpen()) return false; if (e.getAction() == KeyEvent.ACTION_UP && !e.isCanceled()) p.search.open(false); return true; });
        Origin.page(dialog); dialog.show(); p.begin();
    }

    static final Pattern MARK = Pattern.compile("\\[((?:\\d{1,2}:)?\\d{1,2}:\\d{2})\\]");
    /** Milliseconds of a time mark such as 2:45 or 1:02:45. */
    static int time(String mark) { int s = 0; for (String part : mark.split(":")) s = s * 60 + Integer.parseInt(part); return s * 1000; }

    static final class Page {
        final Activity a; final Dialog dialog; final Motion.Look k; final int ground; final FrameLayout frame, middle; final Handler ui = new Handler(Looper.getMainLooper());
        private final Uri uri; private final File file; private String title; private final Runnable closed; private final boolean nameless;
        final SearchExpand search; final ListView list; private final Lines lines = new Lines(); private final LinearLayout head, tools, panel, status; private final HorizontalScrollView toolRow; private final TextView name, detail, says, more, found; private final FrameLayout foot; private final View grows; private final TextView[] tool = new TextView[3];
        private final TextView act; final EarsWave wave; private final ImageView play, menu; private final TextView clock, speed; private View message, wait;
        String id = ""; Transcript text; Ears.Run run; private boolean gone, known; private String fault = "";
        private List<Transcript.Line> all = new ArrayList<>(); private int[] shown; private Map<Integer, List<Transcript.Hit>> hits = new HashMap<>(); private int hitCount;

        Page(Activity a, Dialog dialog, Uri uri, File file, String title, Runnable closed) {
            this.a = a; this.dialog = dialog; this.uri = uri; this.file = file; nameless = title == null || title.trim().isEmpty(); this.title = nameless ? file != null ? file.getName() : Lang.t("Recording", "Aufnahme") : title.trim(); this.closed = closed;
            k = Motion.Look.of(host != null && host.light()); ground = k.light ? 0xFFF7F6FA : 0xFF000000;
            frame = new FrameLayout(a); frame.setBackgroundColor(ground); LinearLayout page = new LinearLayout(a); page.setOrientation(LinearLayout.VERTICAL); frame.addView(page, new FrameLayout.LayoutParams(-1, -1));

            // the name of the recording; the search grows over it
            FrameLayout top = new FrameLayout(a); page.addView(top, new LinearLayout.LayoutParams(-1, px(64)));
            ImageView back = key(R.drawable.ic_arrow_left, Lang.t("Back", "Zurück"), v -> dialog.dismiss()); top.addView(back, new FrameLayout.LayoutParams(px(48), px(48), Gravity.START | Gravity.CENTER_VERTICAL)); ((FrameLayout.LayoutParams) back.getLayoutParams()).setMarginStart(px(4));
            LinearLayout names = new LinearLayout(a); names.setOrientation(LinearLayout.VERTICAL); names.setGravity(Gravity.CENTER_VERTICAL); FrameLayout.LayoutParams n = new FrameLayout.LayoutParams(-1, -1); n.setMarginStart(px(56)); n.setMarginEnd(px(108)); top.addView(names, n);
            name = Cards.text(a, this.title, 17, k.text); name.setTypeface(Cards.medium()); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE); if (Build.VERSION.SDK_INT >= 28) name.setAccessibilityHeading(true); names.addView(name);
            detail = Cards.text(a, "", 13, k.soft); detail.setSingleLine(true); detail.setEllipsize(TextUtils.TruncateAt.END); names.addView(detail);
            search = new SearchExpand(a, k, Lang.t("Search in the text", "Im Text suchen"), Gravity.END, q -> { find(q); refresh(); }); FrameLayout.LayoutParams s = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_VERTICAL); s.setMarginStart(px(56)); s.setMarginEnd(px(56)); top.addView(search, s);
            top.getViewTreeObserver().addOnPreDrawListener(() -> { float seen = 1f - search.field.getAlpha(); if (names.getAlpha() != seen) names.setAlpha(seen); return true; });
            menu = key(R.drawable.ic_dots_three_vertical, Lang.t("More", "Mehr"), v -> menu()); top.addView(menu, new FrameLayout.LayoutParams(px(48), px(48), Gravity.END | Gravity.CENTER_VERTICAL)); ((FrameLayout.LayoutParams) menu.getLayoutParams()).setMarginEnd(px(4));

            // what Gen can do with the text
            tools = new LinearLayout(a); tools.setPadding(px(12), px(2), px(12), px(8)); toolRow = new HorizontalScrollView(a); toolRow.setHorizontalScrollBarEnabled(false); toolRow.setFillViewport(true); toolRow.addView(tools); page.addView(toolRow);
            found = Cards.text(a, "", Cards.DETAIL, k.soft); found.setTypeface(Cards.medium()); found.setGravity(Gravity.CENTER_VERTICAL); found.setPadding(px(60), px(2), px(16), px(8)); found.setMinHeight(px(54)); found.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); page.addView(found);
            tool(0, R.drawable.ic_chat_circle_text, Lang.t("Ask Gen", "Gen fragen"), Lang.t("Ask Gen about this recording", "Gen zu dieser Aufnahme fragen"), this::ask);
            tool(1, R.drawable.ic_list_checks, Lang.t("Summary", "Kurzfassung"), Lang.t("Gen sums up this recording", "Gen fasst diese Aufnahme zusammen"), () -> think("summary", ""));
            tool(2, R.drawable.ic_brain, Lang.t("Remember", "Merken"), Lang.t("Gen looks for what is worth remembering", "Gen sucht, was sie sich merken sollte"), () -> think("remember", ""));

            middle = new FrameLayout(a); page.addView(middle, new LinearLayout.LayoutParams(-1, 0, 1f));
            list = new ListView(a); list.setDivider(null); list.setSelector(new ColorDrawable(0)); list.setCacheColorHint(0); list.setClipToPadding(false); list.setPadding(px(8), 0, px(8), px(12)); list.setVerticalScrollBarEnabled(true); list.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
            head = new LinearLayout(a); head.setOrientation(LinearLayout.VERTICAL); head.setPadding(px(4), 0, px(4), 0); list.addHeaderView(head, null, false);
            foot = new FrameLayout(a); foot.setPadding(px(52), px(12), px(12), px(4)); grows = new SkeletonFrame(a, k, SkeletonFrame.TEXT, 2); foot.addView(grows); list.addFooterView(foot, null, false); list.setAdapter(lines); middle.addView(list, new FrameLayout.LayoutParams(-1, -1));
            list.setOnItemClickListener((p, v, at, x) -> { Integer line = lines.line(at - 1); if (line != null) from(all.get(line).from()); });
            list.setOnItemLongClickListener((p, v, at, x) -> { Integer line = lines.line(at - 1); if (line == null) return false; lineMenu(v, line); return true; });
            list.setOnScrollListener(new AbsListView.OnScrollListener() { @Override public void onScrollStateChanged(AbsListView v, int state) { if (state == SCROLL_STATE_TOUCH_SCROLL) touched = SystemClock.elapsedRealtime(); } @Override public void onScroll(AbsListView v, int first, int seen, int count) {} });
            more = Cards.text(a, Lang.t("New text below", "Neuer Text unten"), Cards.DETAIL, k.onAccent); more.setTypeface(Cards.medium()); more.setGravity(Gravity.CENTER); more.setPadding(px(18), 0, px(18), 0); more.setBackground(Cards.touch(a, k, k.accent, 20)); more.setVisibility(View.GONE); more.setOnClickListener(v -> bottom());
            FrameLayout.LayoutParams ml = new FrameLayout.LayoutParams(-2, px(40), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL); ml.bottomMargin = px(12); middle.addView(more, ml);

            // below: how far she is, and the player
            panel = new LinearLayout(a); panel.setOrientation(LinearLayout.VERTICAL); panel.setPadding(px(16), px(6), px(16), px(8)); android.graphics.drawable.GradientDrawable sheet = new android.graphics.drawable.GradientDrawable(); float r = px(Cards.BIG); sheet.setColor(k.surface); sheet.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0}); panel.setBackground(sheet); page.addView(panel, new LinearLayout.LayoutParams(-1, -2));
            status = new LinearLayout(a); status.setGravity(Gravity.CENTER_VERTICAL); status.setMinimumHeight(px(52)); panel.addView(status);
            says = Cards.text(a, "", Cards.DETAIL, k.text); says.setLineSpacing(0, 1.1f); says.setPadding(px(4), px(6), px(8), px(6)); status.addView(says, new LinearLayout.LayoutParams(0, -2, 1f));
            act = Cards.text(a, "", Cards.DETAIL, k.text); act.setTypeface(Cards.medium()); act.setGravity(Gravity.CENTER); act.setPadding(px(18), 0, px(18), 0); act.setMinHeight(px(44)); act.setBackground(Cards.touch(a, k, k.raised, 22)); act.setFocusable(true); status.addView(act, new LinearLayout.LayoutParams(-2, px(44)));
            LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.CENTER_VERTICAL); row.setMinimumHeight(px(56)); panel.addView(row, new LinearLayout.LayoutParams(-1, -2));
            play = key(R.drawable.ic_play_on, Lang.t("Play", "Abspielen"), v -> toggle()); play.setBackground(Cards.touch(a, k, k.accent, 24)); play.setImageDrawable(Icons.of(a, R.drawable.ic_play_on, k.onAccent, Icons.MID)); row.addView(play, new LinearLayout.LayoutParams(px(48), px(48)));
            wave = new EarsWave(a, k); LinearLayout.LayoutParams wl = new LinearLayout.LayoutParams(0, px(48), 1f); wl.setMarginStart(px(12)); wl.setMarginEnd(px(10)); row.addView(wave, wl);
            LinearLayout side = new LinearLayout(a); side.setOrientation(LinearLayout.VERTICAL); side.setGravity(Gravity.CENTER); side.setMinimumHeight(px(48)); row.addView(side, new LinearLayout.LayoutParams(-2, -2));      // grows with large text
            clock = Cards.text(a, "0:00", Cards.LABEL, k.soft); clock.setFontFeatureSettings("tnum"); clock.setGravity(Gravity.CENTER); clock.setMinWidth(px(44)); side.addView(clock);
            speed = Cards.text(a, "1×", Cards.LABEL, k.text); speed.setTypeface(Cards.medium()); speed.setGravity(Gravity.CENTER); speed.setMinWidth(px(44)); speed.setMinHeight(px(26)); speed.setBackground(Cards.touch(a, k, k.raised, 13)); speed.setOnClickListener(v -> faster()); side.addView(speed, new LinearLayout.LayoutParams(-2, -2));
            wave.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar b, int at, boolean user) { if (user) clock.setText(Transcript.clock(at)); }
                @Override public void onStartTrackingTouch(SeekBar b) { drags = true; } @Override public void onStopTrackingTouch(SeekBar b) { drags = false; if (player != null) seek(b.getProgress()); else from(b.getProgress()); }
            });
            wait = new SkeletonFrame(a, k, SkeletonFrame.TEXT, 9); FrameLayout.LayoutParams sk = new FrameLayout.LayoutParams(-1, -1); sk.setMargins(px(20), px(12), px(20), 0); middle.addView(wait, sk); refresh();
        }

        int px(float dp) { return Cards.px(a, dp); }
        private ImageView key(int icon, String says, View.OnClickListener tap) { ImageView v = Icons.view(a, icon, k.text, Icons.BIG); v.setScaleType(ImageView.ScaleType.CENTER); v.setContentDescription(says); v.setBackground(Cards.touch(a, k, 0, 24)); v.setFocusable(true); v.setOnClickListener(tap); return v; }
        private void tool(int at, int icon, String word, String says, Runnable run) {
            TextView v = tool[at] = Cards.text(a, Icons.line(a, icon, Icons.MID, word), Cards.DETAIL, k.text); v.setTypeface(Cards.medium()); v.setSingleLine(true); v.setGravity(Gravity.CENTER); v.setPadding(px(12), 0, px(14), 0); v.setBackground(Cards.touch(a, k, k.surface, 22)); v.setContentDescription(says); v.setFocusable(true);
            v.setOnClickListener(x -> run.run()); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, px(44), 1f); if (at > 0) p.setMarginStart(px(8)); tools.addView(v, p);
        }

        // ------------------------------------------------------------------------------------ listening

        private final Ears.Watcher watcher = (r, line) -> { if (gone || r != run) return; if (line >= 0) grow(); refresh(); };

        /** Looks whether this recording was heard before, and begins to listen when it was not. */
        void begin() {
            StudioService.JOBS.listen(loads);
            new Thread(() -> {
                final String called = nameless && uri != null ? StorageArchive.displayName(a, uri) : ""; if (!called.isEmpty() && !called.equals("resource")) ui.post(() -> { title = called; name.setText(called); });
                String found = "", why = ""; Transcript kept = null; try { found = Ears.id(a, uri, file); kept = Ears.kept(a, found); } catch (IOException | RuntimeException e) { why = e instanceof IOException && e.getMessage() != null ? e.getMessage() : Lang.t("The recording could not be opened.", "Die Aufnahme konnte nicht geöffnet werden."); }
                final String f = found, w = why; final Transcript t = kept; ui.post(() -> { if (!gone) known(f, t, w); });
            }, "genesis-ears-open").start();
        }
        void known(String id, Transcript kept, String why) {
            this.id = id; known = true; fault = why; text = kept; Ears.Run now = Ears.running(); if (now != null && now.id.equals(id)) follow(now); else if (why.isEmpty() && kept == null && now == null && Ears.ready(a)) listen();
            grow(); cards(); refresh();
        }
        private Ears.Run beside; private final Ears.Watcher others = (r, line) -> { if (!gone && !r.busy()) refresh(); };
        /** She listens to something else at the moment. When that is done, this page may go on. */
        private void beside(Ears.Run r) { if (r == beside) return; if (beside != null) beside.watchers.remove(others); beside = r; if (r != null) r.watchers.add(others); }
        private void follow(Ears.Run r) { if (run != null) run.watchers.remove(watcher); run = r; if (r != null) { r.watchers.add(watcher); if (r.text != null) text = r.text; } }
        /** Begins, or goes on where she stopped. */
        private void listen() { fault = ""; follow(Ears.hear(a, id, uri, file, title, text)); refresh(); }
        private void again() { Ears.forget(a, id); text = null; all = new ArrayList<>(); shown = null; head.removeAllViews(); lines.notifyDataSetChanged(); listen(); }

        /** New text has come. */
        private void grow() {
            if (run != null && run.text != null) text = run.text; if (text == null) return; boolean below = atBottom(); int before = all.size(); all = text.lines(); if (search.isOpen()) find(search.query()); lines.notifyDataSetChanged();
            if (all.size() > before && before > 0 && !playing()) { if (below) bottom(); else more.setVisibility(View.VISIBLE); }
        }
        private boolean atBottom() { return list.getChildCount() == 0 || list.getLastVisiblePosition() >= list.getCount() - 1 && list.getChildAt(list.getChildCount() - 1).getBottom() <= list.getHeight() + px(24); }
        private void bottom() { more.setVisibility(View.GONE); if (list.getCount() > 0) list.smoothScrollToPosition(list.getCount() - 1); }

        /** Shows what is true right now. */
        void refresh() {
            if (gone) return; boolean busy = run != null && run.busy(), words = !all.isEmpty(), searches = search.isOpen() && !search.query().isEmpty(); int until = busy ? run.at : text == null ? 0 : text.until(), length = Math.max(until, text != null && text.length > 0 ? text.length : run != null ? run.length : 0);
            Ears.Run other = Ears.running(); if (other != null && run != null && other.id.equals(run.id)) other = null; beside(other);
            found.setText(hitCount == 1 ? Lang.t("Found in 1 place", "An 1 Stelle gefunden") : Lang.t("Found in " + hitCount + " places", "An " + hitCount + " Stellen gefunden")); found.setVisibility(searches && hitCount > 0 ? View.VISIBLE : View.GONE);
            detail.setText(length <= 0 ? "" : Transcript.clock(length) + (text != null && text.whole() ? Lang.t(" · heard to the end", " · ganz angehört") : ""));
            wave.show(text == null ? new byte[0] : text.loud(), until, length); if (!playing() && !drags) clock.setText(Transcript.clock(player != null ? position() : length));
            menu.setVisibility(words || text != null && text.whole() ? View.VISIBLE : View.INVISIBLE); search.setVisibility(words ? View.VISIBLE : View.INVISIBLE);
            for (TextView t : tool) { t.setAlpha(words && !busy && !thinks ? 1f : 0.45f); } toolRow.setVisibility(words && !searches ? View.VISIBLE : View.GONE); grows.setVisibility(busy && words && !searches ? View.VISIBLE : View.GONE);
            panel.setVisibility(known && fault.isEmpty() && length > 0 ? View.VISIBLE : View.GONE);
            if (busy) {
                String how = run.state == Ears.Run.LOADS ? Lang.t("I am getting ready to listen …", "Ich mache mich bereit zum Zuhören …") : run.waits ? Lang.t("First I answer you. Then I go on listening.", "Erst antworte ich dir. Dann höre ich weiter zu.") : run.rests ? Lang.t("The phone is too hot. I take a short break and then go on.", "Das Handy ist zu heiß. Ich mache eine kurze Pause und höre dann weiter zu.") : Lang.t("I am listening: ", "Ich höre zu: ") + Transcript.clock(run.at) + (length > run.at ? Lang.t(" of ", " von ") + Transcript.clock(length) : "") + (run.left < 0 ? "" : "\n" + left(run.left));
                state(how, Lang.t("Stop", "Stopp"), v -> { run.stop(); act.setEnabled(false); });
            } else if (run != null && run.state == Ears.Run.FAILED) state(run.error, Lang.t("Try again", "Noch einmal"), v -> listen());
            else if (text != null && !text.whole()) state(other != null ? Lang.t("I am listening to another recording right now.", "Ich höre gerade eine andere Aufnahme an.") : Lang.t("I stopped at ", "Ich habe bei ") + Transcript.clock(text.until()) + Lang.t(".", " aufgehört."), other != null ? "" : Lang.t("Go on", "Weiter"), v -> { if (Ears.ready(a)) listen(); else refresh(); });
            else state("", "", null);
            middle(busy, words, searches, other);
        }
        private static String left(long ms) { long s = ms / 1000; return s < 50 ? Lang.t("less than a minute left", "noch weniger als eine Minute") : s < 90 ? Lang.t("about a minute left", "noch etwa eine Minute") : s < 5400 ? Lang.t("about ", "noch etwa ") + Math.round(s / 60.0) + Lang.t(" minutes left", " Minuten") : Lang.t("about ", "noch etwa ") + Math.round(s / 3600.0) + Lang.t(" hours left", " Stunden"); }
        private void state(String words, String key, View.OnClickListener tap) {
            status.setVisibility(words.isEmpty() ? View.GONE : View.VISIBLE); if (!words.contentEquals(says.getText())) says.setText(words); act.setVisibility(key.isEmpty() ? View.GONE : View.VISIBLE); if (!key.contentEquals(act.getText())) { act.setText(key); act.setEnabled(true); } act.setOnClickListener(tap);
        }

        // ------------------------------------------------------------------------------------ the middle of the page when there is no text

        private String messageIs = ""; private ProgressButton load; private TextView stopLoad;
        private final StudioJobs.Listener loads = j -> ui.post(() -> loads(j));
        private void loads(StudioJobs.Job j) { if (gone || !StudioJobs.DOWNLOAD.equals(j.kind)) return; if (known && text == null && run == null && fault.isEmpty() && Ears.ready(a) && Ears.running() == null) listen(); else refresh(); }

        private void middle(boolean busy, boolean words, boolean searches, Ears.Run other) {
            boolean waits = !known || busy && !words && fault.isEmpty(); wait.setVisibility(waits ? View.VISIBLE : View.GONE); list.setVisibility(words || head.getChildCount() > 0 ? View.VISIBLE : View.GONE);
            if (waits) message(""); else if (!fault.isEmpty()) message("fault");
            else if (words) message(searches && hitCount == 0 ? "none" : "");
            else if (text != null && text.whole()) message("silent"); else if (!Ears.ready(a)) message(NativeEars.available() ? "pack" : "never");
            else if (run != null && run.state == Ears.Run.FAILED && run.length <= 0) message("failed"); else if (other != null) message("other"); else message(run != null || text != null ? "" : "start");
            if (messageIs.equals("pack")) pack();
        }
        /** A friendly page instead of an empty one. */
        void message(String what) {
            if (what.equals(messageIs)) return; messageIs = what; if (message != null) middle.removeView(message); message = null; load = null; if (what.isEmpty()) return;
            LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setGravity(Gravity.CENTER); box.setPadding(px(28), px(16), px(28), px(40)); int icon = R.drawable.ic_ear; String big, small, key = ""; View.OnClickListener tap = null;
            switch (what) {
                case "none": icon = R.drawable.ic_magnifying_glass; big = Lang.t("Nobody says that", "Das sagt hier niemand"); small = Lang.t("Try another word, or only the beginning of it.", "Versuch ein anderes Wort oder nur seinen Anfang."); break;
                case "silent": big = Lang.t("Nobody speaks here", "Hier spricht niemand"); small = Lang.t("I listened to the end and heard no words.", "Ich habe bis zum Ende zugehört und keine Worte gehört."); key = Lang.t("Listen again", "Noch einmal anhören"); tap = v -> { if (Ears.ready(a) && Ears.running() == null) again(); }; break;
                case "pack": big = Lang.t("Gen needs her ears for this", "Dafür braucht Gen ihre Ohren"); ImageCatalog.Pack p = Ears.pack(); small = Lang.t(p.noteEn, p.noteDe) + "\n\n" + Lang.t("It is loaded once and stays on the phone. Nothing you play to her leaves it.", "Das wird einmal geladen und bleibt auf dem Handy. Nichts, was du ihr vorspielst, verlässt es."); break;
                case "never": big = Lang.t("Listening does not work on this phone", "Zuhören geht auf diesem Handy nicht"); small = Lang.t("Gen's own engine cannot run here.", "Gens eigene Technik läuft hier nicht."); break;
                case "failed": icon = R.drawable.ic_warning_circle; big = Lang.t("I cannot hear this", "Das kann ich nicht anhören"); small = run.error; key = Lang.t("Try again", "Noch einmal"); tap = v -> listen(); break;
                case "other": { Ears.Run r = Ears.running(); big = Lang.t("I am listening to something else", "Ich höre gerade etwas anderes an"); small = (r == null ? "" : r.title + "\n\n") + Lang.t("One after the other: I can hear only one recording at a time.", "Eins nach dem anderen: Ich kann nur eine Aufnahme auf einmal hören."); key = Lang.t("Stop that and listen here", "Das beenden und hier zuhören"); tap = v -> instead(); break; }
                case "fault": icon = R.drawable.ic_warning_circle; big = Lang.t("I cannot open this", "Das kann ich nicht öffnen"); small = fault; break;
                default: big = Lang.t("Shall I listen?", "Soll ich zuhören?"); small = Lang.t("I write down what is said. Nothing leaves the phone.", "Ich schreibe auf, was gesagt wird. Nichts verlässt das Handy."); key = Lang.t("Listen", "Zuhören"); tap = v -> { if (Ears.ready(a)) listen(); else refresh(); };
            }
            FrameLayout round = new FrameLayout(a); round.setBackground(Cards.shape(a, k.surface, 44)); round.addView(Icons.view(a, icon, k.accent, 40), new FrameLayout.LayoutParams(px(40), px(40), Gravity.CENTER)); box.addView(round, new LinearLayout.LayoutParams(px(88), px(88)));
            TextView t = Cards.text(a, big, 20, k.text); t.setTypeface(Cards.medium()); t.setGravity(Gravity.CENTER); t.setPadding(0, px(20), 0, px(8)); box.addView(t); TextView s = Cards.text(a, small, 15, k.soft); s.setGravity(Gravity.CENTER); s.setLineSpacing(0, 1.2f); box.addView(s);
            if (what.equals("pack")) {
                load = new ProgressButton(a, k, "", true); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2); lp.topMargin = px(20); box.addView(load, lp);
                stopLoad = Cards.text(a, Lang.t("Stop", "Stopp"), Cards.DETAIL, k.soft); stopLoad.setTypeface(Cards.medium()); stopLoad.setGravity(Gravity.CENTER); stopLoad.setBackground(Cards.touch(a, k, 0, 22)); stopLoad.setOnClickListener(v -> { StudioJobs.Job j = loading(); if (j != null) StudioService.cancel(j.id); }); box.addView(stopLoad, new LinearLayout.LayoutParams(px(120), px(44)));
            } else if (!key.isEmpty()) { TextView b = Cards.text(a, key, 15, k.onAccent); b.setTypeface(Cards.medium()); b.setGravity(Gravity.CENTER); b.setPadding(px(24), 0, px(24), 0); b.setMinHeight(px(48)); b.setBackground(Cards.touch(a, k, k.accent, 24)); b.setFocusable(true); b.setOnClickListener(tap); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2); lp.topMargin = px(22); box.addView(b, lp); }
            android.widget.ScrollView up = new android.widget.ScrollView(a); up.setFillViewport(true); up.addView(box); message = up; middle.addView(up, 0, new FrameLayout.LayoutParams(-1, -1));
        }
        /** The other recording ends within a moment; what was heard of it is kept. */
        private void instead() { Ears.Run r = Ears.running(); if (r == null) { refresh(); return; } r.stop(); ui.postDelayed(new Runnable() { int n; @Override public void run() { if (gone) return; if (Ears.running() == null) { messageIs = ""; listen(); } else if (++n < 200) ui.postDelayed(this, 100); } }, 100); }

        private static StudioJobs.Job loading() { for (StudioJobs.Job j : StudioService.JOBS.snapshot()) if (!j.finished() && j.payload instanceof StudioService.DownloadTask && Ears.pack().id.equals(((StudioService.DownloadTask) j.payload).packId)) return j; return null; }
        void pack() {
            StudioJobs.Job j = loading(); ImageModels m = new ImageModels(StudioService.modelDir(a)); boolean begun = false; for (ImageCatalog.FileSpec f : Ears.pack().files) if (m.partial(f) > 0 || m.file(f).isFile()) begun = true;
            String label = (begun ? Lang.t("Go on loading · ", "Weiterladen · ") : Lang.t("Load · ", "Laden · ")) + Math.round(m.missingBytes(Ears.pack()) / 1048576.0) + " MB"; stopLoad.setVisibility(j == null ? View.INVISIBLE : View.VISIBLE);
            if (j != null) { load.start(); load.note(j.state == StudioJobs.State.QUEUED ? Lang.t("Waiting …", "Wartet …") : j.stage); load.progress(j.state == StudioJobs.State.QUEUED ? -1f : j.progress); return; }
            StudioJobs.Job last = null; for (StudioJobs.Job x : StudioService.JOBS.snapshot()) if (x.payload instanceof StudioService.DownloadTask && Ears.pack().id.equals(((StudioService.DownloadTask) x.payload).packId)) last = x;
            if (load.running()) load.back(label); else load.reset(label, v -> { StudioService.DownloadTask t = new StudioService.DownloadTask(); t.packId = Ears.pack().id; if (StudioService.submit(a, StudioJobs.DOWNLOAD, Ears.pack().label, t) == null) toast(Lang.t("Too much is waiting already. Try again later.", "Es wartet schon zu viel. Versuch es später noch einmal.")); refresh(); });
            if (last != null && last.state == StudioJobs.State.FAILED && !last.error.isEmpty() && last.id != told) { told = last.id; toast(last.error); }
        }
        private long told;
        void toast(String t) { try { android.widget.Toast.makeText(a, t, android.widget.Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {} }

        // ------------------------------------------------------------------------------------ the lines

        private void find(String q) {
            hits = new HashMap<>(); hitCount = 0; shown = null; if (!search.isOpen() || q.isEmpty() || text == null) { lines.notifyDataSetChanged(); return; }
            List<Integer> rows = new ArrayList<>(); for (Transcript.Hit h : text.find(q)) { if (h.line >= all.size()) break; List<Transcript.Hit> here = hits.get(h.line); if (here == null) { hits.put(h.line, here = new ArrayList<>()); rows.add(h.line); } here.add(h); hitCount++; }
            shown = new int[rows.size()]; for (int i = 0; i < shown.length; i++) shown[i] = rows.get(i); lines.notifyDataSetChanged();
        }
        private final class Lines extends BaseAdapter {
            @Override public int getCount() { return shown == null ? all.size() : shown.length; } @Override public Object getItem(int i) { return i; } @Override public long getItemId(int i) { Integer l = line(i); return l == null ? -1 : l; } @Override public boolean hasStableIds() { return true; }
            Integer line(int row) { return row < 0 || row >= getCount() ? null : shown == null ? row : shown[row]; }
            @Override public View getView(int row, View old, ViewGroup parent) { LineView v = old instanceof LineView ? (LineView) old : new LineView(); v.set(shown == null ? row : shown[row]); return v; }
        }
        /** A line: when it is said, and what. The line that is played stands out, and so does the word that is heard at the moment. */
        private final class LineView extends LinearLayout {
            private final TextView at, words; private int line = -1;
            LineView() {
                super(a); setPadding(px(8), px(9), px(10), px(9)); setBaselineAligned(true);
                at = Cards.text(a, "", Cards.LABEL, k.soft); at.setFontFeatureSettings("tnum"); at.setMinWidth(px(44)); addView(at); words = Cards.text(a, "", Cards.READ, k.text); words.setLineSpacing(0, 1.18f); addView(words, new LayoutParams(0, -2, 1f));
            }
            void set(int line) {
                this.line = line; Transcript.Line l = all.get(line); boolean live = line == lineNow; at.setText(Transcript.clock(l.from())); at.setTextColor(live ? k.accent : k.soft); setBackground(Cards.touch(a, k, live ? k.surface : 0, Cards.CARD));
                SpannableString s = new SpannableString(l.text()); List<Transcript.Hit> here = hits.get(line); if (here != null) for (Transcript.Hit h : here) mark(s, h.from, h.to, MotionMath.alpha(k.accent, 0.35f), 0);
                if (live && wordNow >= 0 && wordNow < l.words.size()) { int[] p = l.place(wordNow); mark(s, p[0], p[1], 0, k.accent); } words.setText(s); setContentDescription(spoken(l.from()) + ": " + l.text());
            }
            private void mark(SpannableString s, int from, int to, int ground, int color) { if (from < 0 || to > s.length() || from >= to) return; s.setSpan(ground != 0 ? new BackgroundColorSpan(ground) : new ForegroundColorSpan(color), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
        }
        /** A time as TalkBack should say it. */
        private static String spoken(int ms) { int s = ms / 1000; return (s >= 3600 ? s / 3600 + Lang.t(" hours ", " Stunden ") : "") + (s >= 60 ? s / 60 % 60 + Lang.t(" minutes ", " Minuten ") : "") + s % 60 + Lang.t(" seconds", " Sekunden"); }
        private void lineMenu(View v, int line) {
            final Transcript.Line l = all.get(line); Origin.menu(a, v, new CharSequence[]{Lang.t("Play from here", "Ab hier abspielen"), Lang.t("Copy", "Kopieren"), Lang.t("Share", "Teilen")}, new Runnable[]{() -> from(l.from()), () -> copy(l.text()), () -> share(l.text())});
        }

        // ------------------------------------------------------------------------------------ playing

        private MediaPlayer player; private boolean ready, drags; private int wanted = -1, lineNow = -1, wordNow = -1; private float pace = 1f; private long touched;
        private final AudioManager.OnAudioFocusChangeListener focus = change -> { if (change < 0) ui.post(this::pause); };
        boolean playing() { try { return ready && player.isPlaying(); } catch (RuntimeException e) { return false; } }
        private int position() { try { return ready ? Math.max(0, player.getCurrentPosition()) : Math.max(0, wanted); } catch (RuntimeException e) { return 0; } }

        /** Plays from this moment on. */
        void from(int ms) {
            wanted = Math.max(0, ms); touched = 0; if (player != null) { if (ready) { seek(wanted); start(); } return; }
            final MediaPlayer p = player = new MediaPlayer(); ready = false;
            try {
                p.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()); if (file != null) p.setDataSource(file.getAbsolutePath()); else p.setDataSource(a, uri);
                p.setOnPreparedListener(m -> { if (player != p) return; ready = true; seek(wanted); start(); }); p.setOnErrorListener((m, what, extra) -> { silent(); return true; }); p.setOnCompletionListener(m -> { paused(); seek(0); }); p.prepareAsync(); tick();
            } catch (IOException | RuntimeException e) { silent(); }
        }
        private void silent() { free(); toast(Lang.t("This cannot be played here.", "Das lässt sich hier nicht abspielen.")); refresh(); }
        /** The time of a word can be a little late, so the sound begins a moment earlier and no syllable is missing. The chosen line stays marked meanwhile. */
        private void seek(int ms) { try { if (ready) { int early = Math.max(0, ms - 250); if (Build.VERSION.SDK_INT >= 26) player.seekTo(early, MediaPlayer.SEEK_CLOSEST); else player.seekTo(early); } wanted = ms; wave.at(ms); place(ms, true); } catch (RuntimeException ignored) {} }
        private void start() {
            AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE);
            try { if (am != null) am.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT); player.start(); if (pace != 1f) player.setPlaybackParams(player.getPlaybackParams().setSpeed(pace)); } catch (RuntimeException e) { silent(); return; }
            key(true); if (dialog.getWindow() != null) dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); tick();
        }
        void pause() { try { if (playing()) player.pause(); } catch (RuntimeException ignored) {} paused(); }
        private void paused() { key(false); AudioManager am = (AudioManager) a.getSystemService(Context.AUDIO_SERVICE); try { if (am != null) am.abandonAudioFocus(focus); } catch (RuntimeException ignored) {} if (dialog.getWindow() != null) dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }
        private void key(boolean on) { play.setImageDrawable(Icons.of(a, on ? R.drawable.ic_pause_on : R.drawable.ic_play_on, k.onAccent, Icons.MID)); play.setContentDescription(on ? Lang.t("Pause", "Pause") : Lang.t("Play", "Abspielen")); }
        private void toggle() { if (playing()) pause(); else if (player != null && ready) start(); else from(Math.max(0, wanted)); }
        private void faster() { pace = pace < 1.2f ? 1.5f : pace < 1.7f ? 2f : 1f; speed.setText(pace == 1f ? "1×" : pace == 2f ? "2×" : Lang.t("1.5×", "1,5×")); speed.setContentDescription(Lang.t("Speed ", "Tempo ") + speed.getText()); try { if (playing()) player.setPlaybackParams(player.getPlaybackParams().setSpeed(pace)); } catch (RuntimeException ignored) {} }

        private final Runnable beat = new Runnable() { @Override public void run() { if (gone || player == null) return; if (playing()) { int ms = position(); if (!drags) { wave.at(ms); clock.setText(Transcript.clock(ms)); } if (ms >= wanted) place(ms, false); } ui.postDelayed(this, playing() ? 60 : 400); } };
        private void tick() { ui.removeCallbacks(beat); ui.post(beat); }
        /** Finds the line and the word that are heard now; the list goes along unless the owner has just moved it. */
        void place(int ms, boolean jump) {
            int line = -1; for (int lo = 0, hi = all.size() - 1; lo <= hi; ) { int mid = (lo + hi) / 2; if (all.get(mid).from() <= ms + 40) { line = mid; lo = mid + 1; } else hi = mid - 1; } int word = line < 0 ? -1 : all.get(line).at(ms + 40);
            if (line == lineNow && word == wordNow) return; int before = lineNow; lineNow = line; wordNow = word; for (int i = 0; i < list.getChildCount(); i++) { View v = list.getChildAt(i); if (v instanceof LineView && (((LineView) v).line == line || ((LineView) v).line == before)) ((LineView) v).set(((LineView) v).line); }
            if (line != before && line >= 0 && shown == null && (jump || SystemClock.elapsedRealtime() - touched > 4000)) { int row = line + 1; if (row <= list.getFirstVisiblePosition() || row >= list.getLastVisiblePosition()) list.smoothScrollToPositionFromTop(row, px(72), 260); }
        }
        private void free() { MediaPlayer p = player; player = null; ready = false; if (p != null) try { p.release(); } catch (RuntimeException ignored) {} paused(); }

        // ------------------------------------------------------------------------------------ copy, share, save

        private void menu() {
            boolean busy = run != null && run.busy(); List<CharSequence> names = new ArrayList<>(); List<Runnable> acts = new ArrayList<>();
            if (!all.isEmpty()) {
                names.add(Lang.t("Copy the text", "Text kopieren")); acts.add(() -> copy(text.text(false))); names.add(Lang.t("Share the text", "Text teilen")); acts.add(() -> share(text.text(false)));
                names.add(Lang.t("Save as …", "Speichern als …")); acts.add(() -> Origin.menu(a, menu, new CharSequence[]{Lang.t("Text", "Text"), Lang.t("Text with times", "Text mit Zeiten"), Lang.t("Subtitles (SRT)", "Untertitel (SRT)"), Lang.t("Subtitles (VTT)", "Untertitel (VTT)")},
                    new Runnable[]{() -> save(".txt", text.text(false)), () -> save(".txt", text.text(true)), () -> save(".srt", text.srt()), () -> save(".vtt", text.vtt())}));
            }
            if (!busy) { names.add(Lang.t("Listen again from the start", "Von vorn anhören")); acts.add(() -> { if (!Ears.ready(a)) { again0(); return; } if (Ears.running() != null) toast(Lang.t("I am listening to another recording right now.", "Ich höre gerade eine andere Aufnahme an.")); else again(); }); names.add(Lang.t("Delete this text …", "Diesen Text löschen …")); acts.add(this::forget); }
            Origin.menu(a, menu, names.toArray(new CharSequence[0]), acts.toArray(new Runnable[0]));
        }
        private void again0() { toast(Ears.missing()); }
        private void forget() {
            DialogStyle.builder(a).setTitle(Lang.t("Delete this text?", "Diesen Text löschen?")).setMessage(Lang.t("I forget what I heard in this recording. The recording itself stays.", "Ich vergesse, was ich in dieser Aufnahme gehört habe. Die Aufnahme selbst bleibt.")).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null)
                .setPositiveButton(Lang.t("Delete", "Löschen"), (d, w) -> { Ears.forget(a, id); dialog.dismiss(); }).show();
        }
        private void copy(String t) { ClipboardManager c = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE); try { if (c != null) c.setPrimaryClip(ClipData.newPlainText("GENESIS", t)); if (Build.VERSION.SDK_INT < 33) toast(Lang.t("Copied", "Kopiert")); } catch (RuntimeException e) { toast(Lang.t("This text is too long to copy. Save it as a file instead.", "Dieser Text ist zum Kopieren zu lang. Speichere ihn als Datei.")); } }
        /** A very long text does not fit through Android's share window, so it goes as a file. */
        private void share(String t) {
            if (t.length() > 90_000 && Build.VERSION.SDK_INT < 29) { toast(Lang.t("This text is too long to share. Save it as a file instead.", "Dieser Text ist zum Teilen zu lang. Speichere ihn als Datei.")); return; }
            if (t.length() > 90_000) { store(".txt", t, u -> send(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))); return; }
            send(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_SUBJECT, title).putExtra(Intent.EXTRA_TEXT, t));
        }
        private void send(Intent i) { try { a.startActivity(Intent.createChooser(i, Lang.t("Share the text", "Text teilen"))); } catch (RuntimeException e) { toast(Lang.t("There is no app for this.", "Dafür gibt es keine App.")); } }
        private void save(String ending, String t) { store(ending, t, u -> toast(Build.VERSION.SDK_INT < 29 ? Lang.t("Saved: ", "Gespeichert: ") + u.getPath() : Lang.t("Saved in Download → GENESIS", "Gespeichert unter Download → GENESIS"))); }
        private void store(String ending, String t, java.util.function.Consumer<Uri> done) {
            new Thread(() -> { Uri u = null; String why = null; try { u = write(a, fileName(title) + ending, t); } catch (IOException | RuntimeException e) { why = Lang.t("The file could not be saved.", "Die Datei konnte nicht gespeichert werden."); } final Uri got = u; final String w = why; ui.post(() -> { if (w != null) toast(w); else if (!gone) done.accept(got); }); }, "genesis-ears-save").start();
        }

        // ------------------------------------------------------------------------------------ Gen thinks about it

        private boolean thinks; private volatile boolean stopped; NoteCard live;
        private boolean mayThink() {
            if (run != null && run.busy()) { toast(Lang.t("First I listen to the end. You can stop me if this is enough.", "Erst höre ich bis zum Ende zu. Du kannst mich stoppen, wenn das reicht.")); return false; } if (thinks) { toast(Lang.t("I am still thinking about the last one.", "Ich denke noch über das Letzte nach.")); return false; } return host != null;
        }
        private void ask() {
            if (!mayThink()) return; final EditText q = new EditText(a); q.setHint(Lang.t("What do you want to know?", "Was möchtest du wissen?")); q.setMaxLines(4); q.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(300)}); FrameLayout box = new FrameLayout(a); box.setPadding(px(20), px(4), px(20), 0); box.addView(q);
            android.app.AlertDialog d = DialogStyle.builder(a).setTitle(Lang.t("Ask Gen about it", "Gen dazu fragen")).setView(box).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setPositiveButton(Lang.t("Ask", "Fragen"), (x, w) -> { String t = q.getText().toString().trim(); if (!t.isEmpty()) think("ask", t); }).create();
            if (d.getWindow() != null) d.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE); d.show(); q.requestFocus();
        }
        /** Her core says what to write next and checks what came out; her model writes. Long recordings are read part after part. */
        void think(String kind, String question) {
            if (!mayThink()) return; final Transcript t = text; final JSONObject data = new JSONObject(), note = new JSONObject();
            try { data.put("lines", rows(t)).put("title", title).put("question", question).put("drafts", new JSONArray()); note.put("id", System.currentTimeMillis()).put("kind", kind).put("question", question); } catch (JSONException e) { return; }
            stopped = false; final NoteCard card = new NoteCard(note, true);
            boolean goes = host.work(() -> {
                try {
                    JSONArray drafts = data.getJSONArray("drafts");
                    while (true) {
                        JSONObject step = host.core("ears_" + kind, data); if (step.has("error") || step.optBoolean("done")) return step; if (stopped) return new JSONObject().put("error", "");
                        final int part = step.optInt("part"), parts = step.optInt("parts"); ui.post(() -> card.progress(part, parts)); drafts.put(host.write(step)); if (stopped) return new JSONObject().put("error", "");
                    }
                } catch (Exception e) { return new JSONObject().put("error", stopped ? "" : e.getMessage() == null || e.getMessage().isEmpty() ? Lang.t("That did not work.", "Das hat nicht geklappt.") : e.getMessage()); }
            }, r -> {
                if (gone) return; thinks = false; live = null; if (r.has("error")) { head.removeView(card); if (!r.optString("error").isEmpty()) toast(r.optString("error")); refresh(); return; }
                try { note.put("text", r.optString("text")).put("points", r.optJSONArray("points") == null ? new JSONArray() : r.optJSONArray("points")); } catch (JSONException ignored) {}
                keep(t, note, false); int at = head.indexOfChild(card); head.removeView(card); head.addView(new NoteCard(note, false), Math.max(0, at), gap()); refresh(); list.setSelection(0);
            });
            if (!goes) return; thinks = true; live = card; head.addView(card, 0, gap()); list.setVisibility(View.VISIBLE); list.setSelection(0); refresh();
        }
        private void keep(Transcript t, JSONObject note, boolean gone) { final String id = this.id; new Thread(() -> { try { t.note(Ears.file(a, id), MediaKeys::androidKey, note, gone); } catch (IOException | RuntimeException ignored) {} }, "genesis-ears-note").start(); }
        private LinearLayout.LayoutParams gap() { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.setMargins(0, px(4), 0, px(8)); return p; }
        /** The cards of earlier summaries and answers, the newest first. */
        private void cards() { head.removeAllViews(); if (live != null) head.addView(live, gap()); if (text != null) for (JSONObject n : text.notes()) head.addView(new NoteCard(n, false), live == null ? 0 : 1, gap()); }

        /** Something Gen wrote about the recording. While she still writes it shows how far she is. */
        final class NoteCard extends LinearLayout {
            private final JSONObject note; private ProgressButton bar;
            NoteCard(JSONObject note, boolean writes) {
                super(a); this.note = note; setOrientation(VERTICAL); setPadding(px(16), px(10), px(8), px(12)); setBackground(Cards.shape(a, k.surface, Cards.CARD)); String kind = note.optString("kind"); boolean asks = "ask".equals(kind), keeps = "remember".equals(kind);
                LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); addView(top); top.addView(Icons.view(a, asks ? R.drawable.ic_chat_circle_text : keeps ? R.drawable.ic_brain : R.drawable.ic_list_checks, k.accent, Icons.MID), new LayoutParams(px(20), px(20)));
                TextView name = Cards.text(a, asks ? note.optString("question") : keeps ? Lang.t("I can remember this", "Das kann ich mir merken") : Lang.t("Summary", "Kurzfassung"), Cards.READ, k.text); name.setTypeface(Cards.medium()); name.setPadding(px(10), 0, px(4), 0); top.addView(name, new LayoutParams(0, -2, 1f));
                if (writes) {
                    top.setMinimumHeight(px(44)); bar = new ProgressButton(a, k, "", true); addView(bar, new LayoutParams(-1, -2)); bar.start(); bar.note(Lang.t("I am reading it …", "Ich lese es …")); bar.progress(-1);
                    TextView stop = Cards.text(a, Lang.t("Stop", "Stopp"), Cards.DETAIL, k.text); stop.setTypeface(Cards.medium()); stop.setGravity(Gravity.CENTER); stop.setPadding(px(16), 0, px(16), 0); stop.setBackground(Cards.touch(a, k, k.raised, 20)); stop.setOnClickListener(v -> { stopped = true; stop.setEnabled(false); stop.setAlpha(0.5f); if (host != null) host.stop(); }); top.addView(stop, new LayoutParams(-2, px(40))); return;
                }
                final ImageView dots = key(R.drawable.ic_dots_three_vertical, Lang.t("More", "Mehr"), null); dots.setOnClickListener(v -> Origin.menu(a, dots, new CharSequence[]{Lang.t("Copy", "Kopieren"), Lang.t("Share", "Teilen"), Lang.t("Take away", "Wegnehmen")}, new Runnable[]{() -> copy(plain()), () -> share(plain()), () -> { head.removeView(this); if (text != null) keep(text, note, true); refresh(); }})); top.addView(dots, new LayoutParams(px(44), px(44)));
                if (!note.optString("text").isEmpty()) { TextView t = Cards.text(a, marks(note.optString("text")), Cards.READ, k.text); t.setLineSpacing(0, 1.18f); t.setPadding(0, px(4), px(8), px(6)); t.setMovementMethod(LinkMovementMethod.getInstance()); t.setHighlightColor(0); t.setLinkTextColor(k.accent); addView(t); }
                JSONArray points = note.optJSONArray("points"); if (points != null) for (int i = 0; i < points.length(); i++) if (keeps) offer(points.optJSONObject(i)); else point(points.optJSONObject(i), asks);
                if (keeps) keeper();
            }
            void progress(int part, int parts) { if (bar == null) return; bar.note(parts <= 1 ? Lang.t("I am writing …", "Ich schreibe …") : Lang.t("Part ", "Teil ") + part + Lang.t(" of ", " von ") + parts); bar.progress(parts <= 1 ? -1f : (part - 1f) / parts); }
            /** One thing that is said, with its time. A tap plays it. */
            private void point(JSONObject p, boolean quote) {
                if (p == null) return; final int ms = p.optInt("at"); LinearLayout row = new LinearLayout(a); row.setPadding(0, px(6), px(8), px(6)); row.setBackground(Cards.touch(a, k, 0, Cards.SMALL)); TextView at = Cards.text(a, Transcript.clock(ms), Cards.LABEL, k.accent); at.setFontFeatureSettings("tnum"); at.setTypeface(Cards.medium()); at.setMinWidth(px(48)); row.addView(at);
                TextView t = Cards.text(a, quote ? Lang.t("“", "„") + p.optString("text") + Lang.t("”", "“") : p.optString("text"), 15, quote ? k.soft : k.text); t.setLineSpacing(0, 1.15f); row.addView(t, new LayoutParams(0, -2, 1f)); row.setFocusable(true); row.setOnClickListener(v -> from(ms)); row.setContentDescription(spoken(ms) + ": " + p.optString("text")); addView(row);
            }
            private final List<SquashSwitch> picks = new ArrayList<>(); private TextView keep;
            private void offer(JSONObject p) {
                if (p == null) return; if (p.optBoolean("kept")) { addView(remembered(p.optString("text"))); return; }
                SquashSwitch s = new SquashSwitch(a, k); s.setText(p.optString("text")); s.setTextSize(15); s.setTag(p); s.setPadding(0, px(6), px(8), px(6)); s.setChecked(true); s.setOnCheckedChangeListener((b, on) -> count()); picks.add(s); addView(s, new LayoutParams(-1, -2));
            }
            /** Something she has in her memory now. */
            private View remembered(String text) {
                LinearLayout row = new LinearLayout(a); row.setPadding(0, px(8), px(8), px(8)); row.setContentDescription(text + ", " + Lang.t("remembered", "gemerkt")); row.setFocusable(true); TextView t = Cards.text(a, text, 15, k.soft); t.setLineSpacing(0, 1.15f); row.addView(t, new LayoutParams(0, -2, 1f));
                LayoutParams p = new LayoutParams(px(20), px(20)); p.setMargins(px(12), px(1), px(16), 0); row.addView(Icons.view(a, R.drawable.ic_check_circle, k.accent, Icons.MID), p); return row;
            }
            private void keeper() {
                if (picks.isEmpty()) return; keep = Cards.text(a, "", 15, k.onAccent); keep.setTypeface(Cards.medium()); keep.setGravity(Gravity.CENTER); keep.setBackground(Cards.touch(a, k, k.accent, 24)); LayoutParams p = new LayoutParams(-1, px(48)); p.setMargins(0, px(8), px(8), px(2)); addView(keep, p); keep.setOnClickListener(v -> keepIt()); count();
            }
            private int count() { int n = 0; for (SquashSwitch s : picks) if (s.isChecked()) n++; if (keep != null) { keep.setText(n == 1 ? Lang.t("Remember this one", "Das merken") : Lang.t("Remember these ", "Diese ") + n + Lang.t("", " merken")); keep.setEnabled(n > 0); keep.setAlpha(n > 0 ? 1f : 0.5f); } return n; }
            private void keepIt() {
                if (host == null || count() == 0) return; final List<SquashSwitch> chosen = new ArrayList<>(); final JSONArray rows = new JSONArray(); for (SquashSwitch s : picks) if (s.isChecked()) { chosen.add(s); rows.put(s.getTag()); } keep.setEnabled(false);
                boolean goes = host.work(() -> { try { return host.core("ears_keep", new JSONObject().put("rows", rows).put("title", title)); } catch (Exception e) { return new JSONObject().put("error", Lang.t("That did not work.", "Das hat nicht geklappt.")); } }, r -> {
                    if (gone) return; if (r.has("error")) { count(); toast(r.optString("error")); return; }
                    for (SquashSwitch s : chosen) { JSONObject p = (JSONObject) s.getTag(); try { p.put("kept", true); } catch (JSONException ignored) {} picks.remove(s); int at = indexOfChild(s); removeView(s); addView(remembered(p.optString("text")), Math.max(1, at)); }
                    if (picks.isEmpty()) { removeView(keep); keep = null; } else count(); if (text != null) keep(text, note, false);
                });
                if (!goes) count();
            }
            private String plain() { StringBuilder b = new StringBuilder(); if ("ask".equals(note.optString("kind"))) b.append(note.optString("question")).append("\n\n"); b.append(note.optString("text")); JSONArray p = note.optJSONArray("points"); if (p != null) for (int i = 0; i < p.length(); i++) { JSONObject x = p.optJSONObject(i); if (x != null) b.append(b.length() > 0 ? "\n" : "").append('[').append(Transcript.clock(x.optInt("at"))).append("] ").append(x.optString("text")); } return b.toString().trim(); }
        }
        /** The time marks in her text can be tapped. */
        private CharSequence marks(String t) {
            SpannableString s = new SpannableString(t); for (Matcher m = MARK.matcher(t); m.find(); ) { final int ms = time(m.group(1)); s.setSpan(new ClickableSpan() { @Override public void onClick(View v) { from(ms); } @Override public void updateDrawState(android.text.TextPaint p) { p.setColor(k.accent); p.setTypeface(Cards.medium()); } }, m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); } return s;
        }

        void end() {
            gone = true; beside(null); ui.removeCallbacksAndMessages(null); StudioService.JOBS.unlisten(loads); free(); if (thinks) { stopped = true; if (host != null) host.stop(); } final Ears.Run r = run; if (r != null) r.watchers.remove(watcher);
            if (closed == null) return; if (r == null || !r.busy()) { closed.run(); return; }
            r.watchers.add(new Ears.Watcher() { @Override public void heard(Ears.Run x, int line) { if (!x.busy()) { x.watchers.remove(this); closed.run(); } } });
        }
    }

    /** The lines as her core reads them: beginning, end, words. */
    static JSONArray rows(Transcript t) throws JSONException { JSONArray r = new JSONArray(); for (Transcript.Line l : t.lines()) r.put(new JSONArray().put(l.from()).put(l.to()).put(l.text())); return r; }

    /** A name that every storage accepts, without the ending the recording had. */
    static String fileName(String title) { String s = title.replaceAll("\\.[A-Za-z0-9]{2,4}$", "").replaceAll("[\\\\/:*?\"<>|\\p{Cntrl}]+", " ").replaceAll("\\s+", " ").trim().replaceAll("^\\.+", ""); if (s.length() > 80) s = s.substring(0, 80).trim(); return s.isEmpty() ? Lang.t("Recording", "Aufnahme") : s; }

    /** Saves a text in the Download folder: on the memory card when there is one, otherwise on the phone. */
    private static Uri write(Context c, String name, String t) throws IOException {
        byte[] data = t.getBytes(StandardCharsets.UTF_8);
        if (Build.VERSION.SDK_INT < 29) { File dir = c.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS); if (dir == null || !(dir.isDirectory() || dir.mkdirs())) throw new IOException("No folder."); File f = new File(dir, name); try (FileOutputStream o = new FileOutputStream(f)) { o.write(data); } return Uri.fromFile(f); }
        ContentResolver r = c.getContentResolver(); List<String> places = new ArrayList<>(); try { for (String v : MediaStore.getExternalVolumeNames(c)) if (!MediaStore.VOLUME_EXTERNAL_PRIMARY.equals(v)) places.add(v); } catch (RuntimeException ignored) {} places.add(MediaStore.VOLUME_EXTERNAL_PRIMARY);
        String type = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT)); IOException last = null;
        for (String place : places) {
            Uri item = null;
            try {
                ContentValues v = new ContentValues(); v.put(MediaStore.MediaColumns.DISPLAY_NAME, name); v.put(MediaStore.MediaColumns.MIME_TYPE, type == null ? "application/octet-stream" : type); v.put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/GENESIS"); v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                item = r.insert(MediaStore.Downloads.getContentUri(place), v); if (item == null) throw new IOException("Refused."); try (OutputStream o = r.openOutputStream(item)) { if (o == null) throw new IOException("Refused."); o.write(data); }
                ContentValues done = new ContentValues(); done.put(MediaStore.MediaColumns.IS_PENDING, 0); r.update(item, done, null, null); return item;
            } catch (IOException | RuntimeException e) { if (item != null) try { r.delete(item, null, null); } catch (RuntimeException ignored) {} last = e instanceof IOException ? (IOException) e : new IOException(e); }
        }
        throw last == null ? new IOException("Refused.") : last;
    }
}
