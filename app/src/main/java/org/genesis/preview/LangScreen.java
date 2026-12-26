package org.genesis.preview;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.ConnectivityManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.InputType;
import android.text.SpannableString;
import android.text.TextUtils;
import android.text.style.TypefaceSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.JSONObject;

/**
 * Update 78: her programming languages in one window: what each is good for, what it takes, loading, trying, deleting, its licence.
 * And a page where the owner runs a program with own words (see {@link #play}). The files are looked at away from the main thread,
 * because a memory card can be slow. A load belongs to no window, so it goes on when the window is closed.
 */
final class LangScreen {
    private LangScreen() {}

    /** The window with all languages. changed: runs on the main thread when a language came or went and whenever a load has ended. */
    static void open(Activity a, Runnable changed) { if (!gone(a)) new All(a, LangBox.packs(a), changed).open(); }
    /** Runs a program with the owner's own words, as often as wanted. */
    static void play(Activity a, String title, String lang, String code) { play(a, title, lang, code, ""); }
    /** input: what stands in the field at the beginning. */
    static void play(Activity a, String title, String lang, String code, String input) { play(a, title, lang, code, input, ""); }
    /** about: what the program does, in her words. */
    static void play(Activity a, String title, String lang, String code, String input, String about) { if (!gone(a) && LangPacks.known(lang)) new Play(a, LangBox.packs(a), title, lang, code, input, "", about).open(); }
    /** The same page for a program in JavaScript, which needs no pack. page: the sealed page with the program in it. */
    static void script(Activity a, String title, String code, String page, String about) { if (!gone(a)) new Play(a, LangBox.packs(a), title, "js", code, "", page, about).open(); }
    /**
     * Makes sure that a language is here, with every module this program imports (code may be null). then: runs at once when
     * nothing is missing, otherwise after the load. A small language begins to load by itself on Wi-Fi, a large one asks first.
     * no: the owner does not want it now, or this phone cannot run it.
     */
    static void first(Activity a, String lang, String code, Runnable then, Runnable no) { if (gone(a) || !LangPacks.known(lang)) no.run(); else First.look(a, LangBox.packs(a), lang, code, then, no); }

    private static boolean gone(Activity a) { return a == null || a.isFinishing() || a.isDestroyed(); }

    // ---- loads ----

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** The loads the owner asked for, why the last one of a language did not bring everything, and the windows that want to know. Main thread only. */
    private static final Map<String, AtomicBoolean> JOBS = new HashMap<>(); private static final Map<String, String> WHY = new HashMap<>(); private static final Set<Runnable> WATCH = new LinkedHashSet<>();

    private static Runnable rest;
    /** True while a language is being loaded for the owner: then the app may go on in the background. */
    static boolean working() { return !JOBS.isEmpty(); }
    /** The same, for the app when it goes to the background. over: runs once when the last load has ended. */
    static boolean working(Runnable over) { rest = working() ? over : null; return working(); }
    private static final AtomicInteger PLAYING = new AtomicInteger();
    /** True while a program runs for the owner: her own work beside the window waits so long, because a language needs much memory. Asked on any thread. */
    static boolean playing() { return PLAYING.get() > 0; }
    /** For "Stop" in the notification. What is loaded stays. */
    static void stopAll() { for (String id : new ArrayList<>(JOBS.keySet())) stop(id); }

    static void load(Context context, LangPacks packs, String id, Collection<String> modules, Runnable over) {
        if (JOBS.containsKey(id)) return; Context c = context.getApplicationContext(); AtomicBoolean stop = new AtomicBoolean(); JOBS.put(id, stop); WHY.remove(id); tell();
        new Thread(() -> {
            String why = ""; long[] shown = {0};
            try { packs.load(id, modules, () -> { notice(c, packs, id, shown); return stop.get(); }); }
            catch (LangPacks.Stopped e) { why = e.getMessage(); }
            catch (IOException | RuntimeException e) { why = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(); DiagLog.add("languages", id + " could not be loaded: " + why); }
            String said = why; MAIN.post(() -> { JOBS.remove(id); if (!said.isEmpty()) WHY.put(id, said); WorkService.progress(c, "", -1); tell(); if (over != null) over.run(); if (JOBS.isEmpty() && rest != null) { Runnable r = rest; rest = null; r.run(); } });
        }, "genesis-language").start();
    }
    /** The line in the notification while Gen is not on the screen. */
    private static void notice(Context c, LangPacks packs, String id, long[] shown) {
        long now = SystemClock.elapsedRealtime(); if (now - shown[0] < 700) return; shown[0] = now;
        LangPacks.Load l = LangPacks.loading(); if (l == null || !l.id.equals(id) || l.all == 0) return;
        try { WorkService.progress(c, Lang.t("Loading ", "Lädt ") + packs.pack(id).name, (int) (1000 * l.done() / l.all)); } catch (IOException ignored) {}
    }
    private static void stop(String id) { AtomicBoolean s = JOBS.get(id); if (s != null) s.set(true); LangPacks.Load l = LangPacks.loading(); if (l != null && l.id.equals(id)) l.stop(); }
    private static void tell() { for (Runnable r : new ArrayList<>(WATCH)) r.run(); }
    /** The owner's own Stop is told too, but it is no fault. */
    private static boolean calm(String why) { return why.equals(new LangPacks.Stopped().getMessage()); }

    /** What is known about one language. */
    private static final class State {
        final LangPacks.Pack p; final boolean here, begun; final long need, size, frees, more, moreSize; final List<String> modules = new ArrayList<>(); final String hindrance;
        State(LangPacks packs, String id) throws IOException {
            p = packs.pack(id); here = packs.installed(id); begun = packs.begun(id); need = packs.need(id); size = packs.size(id); hindrance = LangBox.hindrance(p);
            moreSize = packs.modules(id, modules); more = packs.need(id, every(p)); frees = packs.frees(id) - moreSize;
        }
        static List<String> every(LangPacks.Pack p) { List<String> all = new ArrayList<>(); for (LangPacks.Module m : p.modules) all.add(m.id); return all; }
    }

    // ---- parts of a page ----

    /** The colours of the page that opens this one: the activity's own theme says whether it is light. */
    private static Motion.Look look(Context c) { TypedValue v = new TypedValue(); return Motion.Look.of(c.getTheme().resolveAttribute(android.R.attr.colorBackground, v, true) && v.type >= TypedValue.TYPE_FIRST_COLOR_INT && v.type <= TypedValue.TYPE_LAST_COLOR_INT && Color.luminance(v.data) > 0.5f); }
    private static int ground(Motion.Look k) { return k.light ? 0xFFF7F6FA : 0xFF000000; }
    static LinearLayout column(Context c) { LinearLayout l = new LinearLayout(c); l.setOrientation(LinearLayout.VERTICAL); return l; }
    static LinearLayout.LayoutParams wide(int top) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = top; return p; }
    static void show(View v, boolean on) { v.setVisibility(on ? View.VISIBLE : View.GONE); }
    /** A sign that is a key of its own. */
    private static ImageView key(Context c, Motion.Look k, int sign, String word, View.OnClickListener l) {
        ImageView v = Icons.view(c, sign, k.text, Icons.BIG); v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES); v.setContentDescription(word); v.setFocusable(true); v.setBackground(Cards.touch(c, k, 0x00000000, 24)); v.setOnClickListener(l); return v;
    }
    /** A quiet key as high and as round as the ones above and below it. */
    static Button quiet(Context c, Motion.Look k, String word, View.OnClickListener l) {
        Button b = new Button(c); b.setText(word); b.setAllCaps(false); b.setTextSize(15); b.setTypeface(Cards.medium()); b.setTextColor(k.text); b.setStateListAnimator(null); b.setMinHeight(Cards.px(c, 48)); b.setMinimumHeight(Cards.px(c, 48)); b.setPadding(0, 0, 0, 0);
        GradientDrawable g = Cards.shape(c, k.raised, 23); g.setStroke(Math.max(1, Cards.px(c, 1)), k.edge); int in = Cards.px(c, 1);
        b.setBackground(new InsetDrawable(new RippleDrawable(ColorStateList.valueOf(MotionMath.alpha(k.accent, 0.2f)), g, null), 0, in, 0, in)); b.setOnClickListener(l); return b;
    }
    /** A short word that is a key, at the end of a heading. */
    private static TextView word(Context c, Motion.Look k, int sign, String word, String says, View.OnClickListener l) {
        TextView v = Cards.text(c, Icons.line(c, sign, Icons.SMALL, word), Cards.DETAIL, k.accent); v.setTypeface(Cards.medium()); v.setGravity(Gravity.CENTER_VERTICAL); v.setMinHeight(Cards.px(c, 48)); v.setPadding(Cards.px(c, 12), 0, Cards.px(c, 12), 0);
        v.setBackground(Cards.touch(c, k, 0x00000000, Cards.SMALL)); v.setFocusable(true); v.setContentDescription(says); v.setOnClickListener(l); return v;
    }
    /** A field for the owner's own words. letters: every sign counts, as in a program. */
    static EditText field(Context c, Motion.Look k, String hint, int lines, boolean letters) {
        EditText e = new EditText(c); e.setTextSize(Cards.READ); e.setTextColor(k.text); e.setHintTextColor(k.soft); e.setHighlightColor(MotionMath.alpha(k.accent, 0.35f)); if (letters) e.setTypeface(Typeface.MONOSPACE); e.setHint(letters ? plain(hint) : hint);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | (letters ? InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS : InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)); e.setMinLines(lines); e.setMaxLines(8); e.setGravity(Gravity.TOP | Gravity.START);
        int side = Cards.px(c, Cards.SIDE), high = Cards.px(c, 12); e.setPadding(side, high, side, high); GradientDrawable g = Cards.shape(c, k.surface, Cards.SMALL); g.setStroke(Math.max(1, Cards.px(c, 1)), k.edge); e.setBackground(g);
        if (Build.VERSION.SDK_INT >= 29) { GradientDrawable cursor = Cards.shape(c, k.accent, 1); cursor.setSize(Cards.px(c, 2), 0); e.setTextCursorDrawable(cursor); } return e;
    }
    /** Her words in a field that otherwise shows the letters of a program. */
    private static CharSequence plain(String text) { SpannableString s = new SpannableString(text); s.setSpan(new TypefaceSpan("sans-serif"), 0, text.length(), 0); return s; }
    static TextView mono(Context c, Motion.Look k, String text) { TextView t = Cards.text(c, text, Cards.DETAIL, k.text); t.setTypeface(Typeface.MONOSPACE); t.setTextIsSelectable(true); t.setHighlightColor(MotionMath.alpha(k.accent, 0.35f)); return t; }
    /** The program itself on a page. Closed at first when it is not what the owner came for. */
    static void program(Page p, LinearLayout c, String code, boolean open) {
        Activity a = p.a; LinearLayout all = p.card(), head = new LinearLayout(a); head.setGravity(Gravity.CENTER_VERTICAL); head.setPadding(p.px(Cards.SIDE), 0, 0, 0); head.setMinimumHeight(p.px(56)); head.setBackground(p.press());
        head.addView(Cards.text(a, Lang.t("The code", "Der Code"), Cards.READ, p.k.text), new LinearLayout.LayoutParams(0, -2, 1f)); head.addView(word(a, p.k, R.drawable.ic_copy, Lang.t("Copy", "Kopieren"), Lang.t("Copy the code", "Code kopieren"), v -> copy(a, code)));
        ImageView arrow = p.arrow(); LinearLayout.LayoutParams s = new LinearLayout.LayoutParams(p.px(16), p.px(16)); s.setMarginEnd(p.px(Cards.SIDE)); head.addView(arrow, s); all.addView(head);
        TextView t = mono(a, p.k, code); t.setTextSize(13); t.setHorizontallyScrolling(true); HorizontalScrollView side = new HorizontalScrollView(a); side.addView(t); FrameLayout in = new FrameLayout(a); in.setPadding(p.px(Cards.SIDE), 0, p.px(Cards.SIDE), p.px(Cards.SIDE)); in.addView(side);
        Fold f = new Fold(a, head, arrow, Lang.t("The code", "Der Code"), in); all.addView(f); c.addView(all, wide(p.px(Cards.GROUP))); if (open) f.set(true);
    }
    private static void copy(Context c, String text) {
        ClipboardManager m = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE); if (m == null) return;
        String some = text.length() > 200_000 ? text.substring(0, 200_000) : text;            // Android refuses more than about a megabyte
        try { m.setPrimaryClip(ClipData.newPlainText("GENESIS", some)); } catch (RuntimeException e) { return; }
        if (Build.VERSION.SDK_INT < 33) Toast.makeText(c, Lang.t("Copied.", "Kopiert."), Toast.LENGTH_SHORT).show();      // newer phones show it themselves
    }

    /** A part of a page that opens and closes below the line that was tapped. What stands under it moves along. */
    private static final class Fold extends FrameLayout {
        private final MotionMath.Spring at = new MotionMath.Spring(0f, 20f, 1f, 0.002f); private final Motion.Loop loop = new Motion.Loop(this, this::advance, false);
        private final View inside, line; private final ImageView arrow; private String name;
        /** line: what is tapped. name: what TalkBack says of it, before "open" or "closed". */
        Fold(Context c, View line, ImageView arrow, String name, View inside) {
            super(c); this.line = line; this.arrow = arrow; this.name = name; this.inside = inside; addView(inside, new LayoutParams(-1, -2)); setVisibility(GONE);
            line.setFocusable(true); line.setOnClickListener(v -> set(!open())); say();
            line.setAccessibilityDelegate(new AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View v, AccessibilityNodeInfo i) { super.onInitializeAccessibilityNodeInfo(v, i); i.addAction(open() ? AccessibilityNodeInfo.AccessibilityAction.ACTION_COLLAPSE : AccessibilityNodeInfo.AccessibilityAction.ACTION_EXPAND); }
                @Override public boolean performAccessibilityAction(View v, int action, android.os.Bundle b) {
                    if (action != AccessibilityNodeInfo.ACTION_EXPAND && action != AccessibilityNodeInfo.ACTION_COLLAPSE) return super.performAccessibilityAction(v, action, b);
                    set(action == AccessibilityNodeInfo.ACTION_EXPAND); return true;
                }
            });
        }
        boolean open() { return at.to > 0f; }
        void set(boolean on) {
            if (on == open()) return; if (on) setVisibility(VISIBLE); at.go(on ? 1f : 0f); say();
            if (Motion.off(getContext()) || !isShown()) { at.jump(at.to); turn(); rest(); } else loop.start();
        }
        void name(String name) { this.name = name; say(); }
        private void say() { line.setContentDescription(name + ". " + (open() ? Lang.t("Open", "Offen") : Lang.t("Closed", "Zu"))); }
        private boolean advance(float s) { boolean more = at.step(s); turn(); if (open()) follow(); if (more) requestLayout(); else rest(); return more; }
        private void turn() { arrow.setRotation(180f * at.at); inside.setAlpha(MotionMath.clamp(at.at, 0f, 1f)); }
        private void rest() { setVisibility(open() ? VISIBLE : GONE); requestLayout(); if (open()) post(this::follow); }
        /** The page scrolls along, so that what opens is seen. */
        private void follow() { View all = (View) getParent(); if (all != null && open()) all.requestRectangleOnScreen(new Rect(0, 0, all.getWidth(), getBottom()), true); }
        @Override protected void onMeasure(int w, int h) { super.onMeasure(w, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)); setMeasuredDimension(getMeasuredWidth(), Math.round(getMeasuredHeight() * MotionMath.clamp(at.at, 0f, 1f))); }
        @Override protected void onDetachedFromWindow() { loop.stop(); super.onDetachedFromWindow(); }
    }

    /** The keys for something that can be loaded: "Download" becomes a bar with real numbers, with "Stop" below; afterwards there is something to do with it, and "Hold to delete". */
    private static final class Keys extends LinearLayout {
        private final Motion.Look k; private final TextView fault; private final ProgressButton main; private final Button stop; final HoldButton delete;
        Keys(Context c, Motion.Look k, Runnable halt, String hold, Runnable drop) {
            super(c); setOrientation(VERTICAL); CreateStudio.free(this);
            this.k = k; fault = Cards.text(c, "", Cards.DETAIL, k.dangerText); fault.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE); fault.setPadding(0, 0, 0, Cards.px(c, 4)); fault.setVisibility(GONE); addView(fault);
            main = new ProgressButton(c, k, "", true); addView(main, new LayoutParams(-1, -2));
            stop = LangScreen.quiet(c, k, Lang.t("Stop", "Stoppen"), v -> { v.setEnabled(false); halt.run(); }); stop.setVisibility(GONE); addView(stop, new LayoutParams(-1, -2));
            delete = drop == null ? null : new HoldButton(c, k, hold, Lang.t("Deleted", "Gelöscht"), drop::run).shape(1, 23); if (delete != null) { delete.setVisibility(GONE); addView(delete, new LayoutParams(-1, -2)); }
        }
        /** l: what is being loaded, or null while it waits for its turn. */
        void runs(LangPacks.Load l, String waits) {
            boolean end = l != null && l.stopping(); fault.setVisibility(GONE); main.setVisibility(VISIBLE); if (delete != null) delete.setVisibility(GONE);
            if (stop.getVisibility() != VISIBLE) { stop.setEnabled(true); stop.setVisibility(VISIBLE); }
            main.start(); main.progress(l == null || l.all == 0 ? -1f : l.done() / (float) l.all);
            main.note(end ? Lang.t("Stopping…", "Stoppt…") : l == null ? waits : l.opening() ? Lang.t("Unpacking…", "Packt aus…") : LangPacks.mb(l.done()) + Lang.t(" of ", " von ") + LangPacks.mb(l.all));
        }
        /** Nothing is being loaded. label "": there is nothing to do with it. done: the load that ran here has brought everything. */
        void rests(String label, View.OnClickListener does, boolean done, boolean deletable, String why) {
            stop.setVisibility(GONE); fault.setText(why); fault.setTextColor(calm(why) ? k.soft : k.dangerText); LangScreen.show(fault, !why.isEmpty()); LangScreen.show(main, !label.isEmpty());
            if (main.running() && done && !label.isEmpty()) main.finish(label, does); else if (main.running()) { main.setOnClickListener(does); main.back(label); } else if (!main.getText().toString().equals(label)) main.reset(label, does);
            if (delete != null && !delete.confirmed()) LangScreen.show(delete, deletable);
        }
    }
    private static boolean mobile(Context c) { try { ConnectivityManager m = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE); return m != null && m.getActiveNetwork() != null && m.isActiveNetworkMetered(); } catch (RuntimeException e) { return false; } }

    /** A full page of its own, like the gallery: a title, a key that closes it, and what stands below. */
    static class Page {
        final Activity a; final Dialog d; final Motion.Look k; final LinearLayout root; final Handler ui = new Handler(Looper.getMainLooper()); volatile boolean closed; private final TextView name;
        Page(Activity a, CharSequence title) {
            this.a = a; k = look(a); d = new Dialog(a, k.light ? android.R.style.Theme_DeviceDefault_Light_NoActionBar : android.R.style.Theme_DeviceDefault_NoActionBar); root = column(a); root.setBackgroundColor(ground(k));
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); top.setPadding(px(Cards.SIDE), px(8), px(Cards.GAP), px(4));
            name = Cards.title(a, k, title); name.setPadding(0, 0, 0, 0); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.END); top.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
            top.addView(key(a, k, R.drawable.ic_x, Lang.t("Close", "Schließen"), v -> d.dismiss()), new LinearLayout.LayoutParams(px(48), px(48))); root.addView(top, wide(0));
        }
        int px(float dp) { return Cards.px(a, dp); }
        /** The same page goes on with something else. */
        void title(CharSequence title) { name.setText(title); }
        void open() {
            if (gone(a)) return; d.setContentView(root); Window w = d.getWindow();
            if (w != null) {
                w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new ColorDrawable(ground(k))); w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); bars(w);
            }
            Viewer.immerse(w); Viewer.clear(root); Viewer.track(d, true); d.setOnDismissListener(x -> { closed = true; ui.removeCallbacksAndMessages(null); Viewer.track(d, false); end(); }); Origin.page(d); d.show();
        }
        /** The window is closed. */
        void end() {}
        /** On a light page the signs in the phone's own bars are dark. */
        @SuppressWarnings("deprecation")
        private void bars(Window w) {
            w.setStatusBarColor(ground(k)); w.setNavigationBarColor(ground(k)); if (!k.light) return;
            if (Build.VERSION.SDK_INT >= 30) { WindowInsetsController c = w.getInsetsController(); int both = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS; if (c != null) c.setSystemBarsAppearance(both, both); }
            else w.getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | (Build.VERSION.SDK_INT >= 26 ? View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : 0));
        }
        /** Everything below the title scrolls. */
        LinearLayout body() { ScrollView s = new ScrollView(a); s.setClipToPadding(false); LinearLayout c = column(a); c.setPadding(px(Cards.SIDE), 0, px(Cards.SIDE), px(Cards.GROUP)); s.addView(c, new FrameLayout.LayoutParams(-1, -2)); root.addView(s, new LinearLayout.LayoutParams(-1, 0, 1f)); return c; }
        ImageView arrow() { return Icons.view(a, R.drawable.ic_caret_down, k.soft, Icons.SMALL); }
        /** One surface for lines that open. */
        LinearLayout card() { LinearLayout l = column(a); l.setBackground(Cards.shape(a, k.surface, Cards.CARD)); l.setClipToOutline(true); return l; }
        /** What a touch looks like on such a line. */
        RippleDrawable press() { return new RippleDrawable(ColorStateList.valueOf(MotionMath.alpha(k.accent, 0.2f)), null, new ColorDrawable(Color.WHITE)); }
        TextView soft(CharSequence text) { TextView t = Cards.text(a, text, Cards.DETAIL, k.soft); t.setLineSpacing(0f, 1.1f); return t; }
    }

    // ---- all languages ----

    static final class All extends Page {
        private final LangPacks packs; private final Runnable changed, watch = this::read; private final ExecutorService pool = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "genesis-languages"); t.setDaemon(true); return t; });
        private final TextView sum; private final SkeletonFrame wait; private final List<Line> lines = new ArrayList<>(); private String before = ""; private boolean card;

        All(Activity a, LangPacks packs, Runnable changed) {
            super(a, Lang.t("Programming languages", "Programmiersprachen")); this.packs = packs; this.changed = changed; LinearLayout c = body();
            c.addView(soft(Lang.t("She writes, runs and checks programs in these languages. Once a language is here, it works without the internet.", "In diesen Sprachen schreibt, startet und prüft sie Programme. Ist eine Sprache einmal da, geht es ohne Internet.")));
            sum = Cards.text(a, " ", Cards.DETAIL, k.text); sum.setTypeface(Cards.medium()); c.addView(sum, wide(px(Cards.GAP)));
            wait = new SkeletonFrame(a, k, SkeletonFrame.LIST, 9); c.addView(wait, wide(px(12)));
            c.addView(Cards.group(a, k, Lang.t("Written, but not run here", "Geschrieben, aber hier nicht ausgeführt")));
            TextView more = soft(Lang.t("Swift, Kotlin, Ruby, R, Bash, Perl, PowerShell, Haskell and others: she can write these, too. Under such a program it says that it was not tested.", "Swift, Kotlin, Ruby, R, Bash, Perl, PowerShell, Haskell und andere: Auch die kann sie schreiben. Unter so einem Programm steht, dass es nicht getestet ist."));
            more.setPadding(px(Cards.SIDE), 0, px(Cards.SIDE), 0); c.addView(more);
            Cards.Row r = new Cards.Row(a, k, R.drawable.ic_scroll, Lang.t("Licences", "Lizenzen"), Lang.t("Names, versions, sources and full texts", "Namen, Versionen, Quellen und volle Texte"), null); r.setClickable(true); r.setFocusable(true); r.setOnClickListener(v -> licences(a)); c.addView(r, wide(px(Cards.GROUP)));
            WATCH.add(watch); pool.execute(() -> { packs.tidy(); look(); }); tick();
        }
        @Override void end() { WATCH.remove(watch); pool.shutdown(); }

        private void read() { if (!closed) pool.execute(this::look); }
        /** Looks at the files, away from the main thread. */
        private void look() {
            List<State> all = new ArrayList<>(); for (String id : LangPacks.IDS) try { all.add(new State(packs, id)); } catch (IOException | RuntimeException e) { DiagLog.add("languages", "the list of " + id + " cannot be read"); }
            long taken = packs.taken(); boolean wants = StorageHome.wanted(a), there = wants && StorageHome.card(a) != null; ui.post(() -> { if (!closed) show(all, taken, there, wants && !there); });
        }
        private void show(List<State> all, long taken, boolean card, boolean missing) {
            this.card = card; int here = 0; for (State s : all) if (s.here) here++;
            sum.setText(missing ? Lang.t("The memory card is missing. Until it is back, languages lie on the phone.", "Die Speicherkarte fehlt. Bis sie wieder da ist, liegen Sprachen auf dem Handy.")
                : taken == 0 ? Lang.t("None is loaded yet.", "Noch ist keine geladen.") : here + Lang.t(" loaded · ", " geladen · ") + LangPacks.mb(taken) + place());
            if (lines.isEmpty()) wait.show(list(all)); else for (State s : all) for (Line l : lines) if (l.id.equals(s.p.id)) l.show(s);
        }
        private String place() { return card ? Lang.t(" on the memory card", " auf der Speicherkarte") : Lang.t(" on the phone", " auf dem Handy"); }

        /** One surface with thin lines. JavaScript stands first: it needs nothing, because every phone has it. */
        private View list(List<State> all) {
            LinearLayout l = card(), js = head("JS", "JavaScript", Lang.t("For small tools, games and apps.", "Für kleine Werkzeuge, Spiele und Apps."), true); ((TextView) js.findViewWithTag("end")).setText(Lang.t("Always here", "Immer da")); js.setFocusable(true); js.setContentDescription("JavaScript. " + Lang.t("For small tools, games and apps. Always here.", "Für kleine Werkzeuge, Spiele und Apps. Immer da.")); l.addView(js);
            for (State s : all) {
                View thin = new View(a); thin.setBackgroundColor(k.edge); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, Math.max(1, px(1))); p.setMarginStart(px(72)); l.addView(thin, p);
                Line x = new Line(s); lines.add(x); l.addView(x);
            }
            tick(LangPacks.loading()); return l;
        }
        /** Letters in a square, the name with its state at the end, and what the language is good for. */
        private LinearLayout head(String sign, String name, String about, boolean on) {
            LinearLayout h = new LinearLayout(a); h.setGravity(Gravity.CENTER_VERTICAL); h.setBaselineAligned(false); h.setPadding(px(Cards.SIDE), px(12), px(Cards.SIDE), px(12)); h.setMinimumHeight(px(64));
            TextView t = Cards.text(a, sign, sign.length() < 3 ? 16 : sign.length() == 3 ? 14 : 12, 0); t.setTag("sign"); t.setTypeface(Cards.medium()); t.setGravity(Gravity.CENTER); t.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); light(t, on);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(px(40), px(40)); p.setMarginEnd(px(Cards.SIDE)); h.addView(t, p);
            LinearLayout words = column(a), first = new LinearLayout(a); first.setGravity(Gravity.CENTER_VERTICAL); first.setBaselineAligned(false); first.addView(Cards.text(a, name, Cards.READ, k.text), new LinearLayout.LayoutParams(0, -2, 1f));
            TextView end = Cards.text(a, "", Cards.DETAIL, k.soft); end.setTag("end"); first.addView(end); words.addView(first); TextView more = Cards.text(a, about, Cards.DETAIL, k.soft); more.setPadding(0, px(2), 0, 0); words.addView(more); h.addView(words, new LinearLayout.LayoutParams(0, -2, 1f)); return h;
        }
        /** A language that is here has its letters on the accent colour. */
        private void light(TextView sign, boolean on) { sign.setTextColor(on ? k.onAccent : k.soft); sign.setBackground(Cards.shape(a, on ? k.accent : k.raised, Cards.SMALL)); }

        /** Looks at the running load: five times a second while there is one. Her own work can load a language, too. */
        private void tick() { if (closed) return; LangPacks.Load l = LangPacks.loading(); tick(l); ui.postDelayed(this::tick, l != null || working() ? 200 : 1000); }
        private void tick(LangPacks.Load l) { for (Line x : lines) x.tick(l); String now = l == null ? "" : l.id; if (!now.equals(before)) { before = now; read(); } }

        /** One language: the line that is always there, and what opens below it. */
        private final class Line extends LinearLayout {
            final String id; private final LinearLayout head; private final TextView sign, end, facts, extras; private final Fold fold; private final Keys keys, extra; private final View more; private State s; private boolean busy; private String why = "";

            Line(State s) {
                super(a); setOrientation(VERTICAL); id = s.p.id; head = head(id.equals("python") ? "Py" : id.equals("typescript") ? "TS" : s.p.name, s.p.name, s.p.about(), s.here); sign = head.findViewWithTag("sign"); end = head.findViewWithTag("end");
                ImageView arrow = arrow(); LayoutParams p = new LayoutParams(px(16), px(16)); p.setMarginStart(px(Cards.GAP)); ((LinearLayout) end.getParent()).addView(arrow, p);
                head.setBackground(press()); addView(head);
                LinearLayout in = CreateStudio.free(column(a)); in.setPadding(px(Cards.SIDE), 0, px(Cards.SIDE), px(Cards.SIDE));
                facts = soft(""); in.addView(facts, wide(0)); keys = new Keys(a, k, () -> LangScreen.stop(id), Lang.t("Hold to delete", "Zum Löschen halten"), () -> drop(false)); in.addView(keys, wide(px(Cards.GAP)));
                LinearLayout m = CreateStudio.free(column(a)); TextView t = Cards.text(a, Lang.t("Modules for AI and data", "Module für KI und Daten"), Cards.DETAIL, k.text); t.setTypeface(Cards.medium()); m.addView(t, wide(px(Cards.SIDE))); extras = soft(""); m.addView(extras, wide(px(2)));
                extra = new Keys(a, k, () -> LangScreen.stop(id), Lang.t("Hold to delete the modules", "Zum Löschen der Module halten"), () -> drop(true)); m.addView(extra, wide(px(Cards.GAP))); more = m; in.addView(m, wide(0));
                in.addView(row(Lang.t("Engine", "Technik"), s.p.engine), wide(px(Cards.SIDE))); in.addView(row(Lang.t("Licence", "Lizenz"), s.p.licence), wide(px(4))); in.addView(row(Lang.t("Source", "Quelle"), s.p.home.replace("https://", "")), wide(px(4)));
                fold = new Fold(a, head, arrow, s.p.name + ". " + s.p.about(), in); addView(fold); show(s);
            }
            private View row(String name, String value) {
                LinearLayout r = new LinearLayout(a); r.setBaselineAligned(true); r.addView(Cards.text(a, name, Cards.LABEL, k.soft), new LayoutParams(px(56), -2)); r.addView(Cards.text(a, value, Cards.LABEL, k.text), new LayoutParams(0, -2, 1f)); return r;
            }

            void show(State now) {
                s = now; light(sign, s.here); boolean runs = loads(LangPacks.loading()); facts.setText(facts(runs)); if (runs) { tick(LangPacks.loading()); return; }
                boolean done = busy; busy = false; String fresh = WHY.remove(id), too = s.hindrance; if (fresh != null) why = fresh;
                if (s.here) end.setText(Icons.sign(a, R.drawable.ic_check, Icons.MID)); else end.setText(Icons.line(a, R.drawable.ic_download_simple, Icons.SMALL, LangPacks.mb(s.need)));
                end.setTextColor(s.here ? k.accent : k.soft); fold.name(s.p.name + ". " + s.p.about() + " " + (s.here ? Lang.t("Loaded", "Geladen") : LangPacks.mb(s.need) + Lang.t(" to load", " zu laden")));
                keys.rests(s.here ? (too.isEmpty() ? Lang.t("Try it", "Ausprobieren") : "") : !too.isEmpty() ? "" : (s.begun ? Lang.t("Continue · ", "Weiterladen · ") : Lang.t("Download · ", "Laden · ")) + LangPacks.mb(s.need), s.here ? v -> example() : v -> load(false), done && s.here, s.here || s.begun, s.here ? "" : why);
                LangScreen.show(more, s.here && !s.p.modules.isEmpty() && too.isEmpty()); if (s.p.modules.isEmpty()) return;
                extras.setText(s.modules.isEmpty() ? Lang.t("numpy, pandas, scikit-learn and scipy: for many numbers, for tables, and to learn from data. What a program needs is loaded when it runs.", "numpy, pandas, scikit-learn und scipy: für viele Zahlen, für Tabellen und um aus Daten zu lernen. Was ein Programm braucht, wird geladen, wenn es läuft.")
                    : Lang.t("Here: ", "Da sind: ") + String.join(", ", s.modules) + " · " + LangPacks.mb(s.moreSize));
                extra.rests(s.more == 0 ? "" : (s.modules.isEmpty() ? Lang.t("Download all · ", "Alle laden · ") : Lang.t("Download the others · ", "Die übrigen laden · ")) + LangPacks.mb(s.more), v -> load(true), false, !s.modules.isEmpty(), s.here ? why : "");
            }
            /** What it takes, in numbers. While it is being loaded the bar tells the rest. */
            private String facts(boolean runs) {
                String size = LangPacks.mb(s.size) + place() + ".";
                if (s.here) return (s.hindrance.isEmpty() ? "" : s.hindrance + " ") + Lang.t("It takes ", "Sie belegt ") + size + (s.frees * 10 < s.size * 9 ? Lang.t(" Deleting it frees ", " Löschen macht ") + LangPacks.mb(s.frees) + Lang.t(", because another language needs the rest.", " frei, weil eine andere Sprache den Rest braucht.") : "");
                if (!s.hindrance.isEmpty()) return s.hindrance; String data = mobile(a) ? Lang.t(" You are not on Wi-Fi now, so it uses your mobile data.", " Du bist gerade nicht im WLAN, das geht also von deinen mobilen Daten ab.") : "";
                return runs ? Lang.t("It then takes ", "Sie belegt dann ") + size + data : LangPacks.mb(s.need) + (s.begun ? Lang.t(" are still to load.", " sind noch zu laden.") : Lang.t(" to load.", " zu laden.")) + Lang.t(" Then it takes ", " Dann belegt sie ") + size + data;
            }
            private boolean loads(LangPacks.Load l) { return JOBS.containsKey(id) || l != null && l.id.equals(id); }
            void tick(LangPacks.Load l) {
                if (!loads(l)) return; boolean mine = l != null && l.id.equals(id); busy = true; why = "";
                String waits = l == null || mine ? "" : Lang.t("Waits for the other load…", "Wartet auf die andere…"); (s.here ? extra : keys).runs(mine ? l : null, waits);
                if (!mine) return; end.setTextColor(k.accent); end.setText(l.all == 0 ? "" : 100 * l.done() / l.all + " %");
            }
            private void load(boolean modules) { (modules ? extra : keys).runs(null, ""); LangScreen.load(a, packs, id, modules ? State.every(s.p) : Collections.emptyList(), changed); }
            private void example() { new Play(a, packs, Lang.t("Example in ", "Beispiel in ") + s.p.name, id, s.p.code, s.p.input, "", "").open(); }
            /** The button already says "Deleted" in this moment, so the files go at once; the line follows when that was seen. */
            private void drop(boolean modules) {
                pool.execute(() -> {
                    try { if (modules) packs.deleteModules(id); else packs.delete(id); } catch (IOException e) { DiagLog.add("languages", "modules of " + id + " could not be deleted"); }
                    ui.postDelayed(() -> { (modules ? extra : keys).delete.again(); read(); if (changed != null) changed.run(); }, 700);
                });
            }
        }
    }

    // ---- a language that is needed now ----

    /** A small window: which language or module is missing, its size, and the load. When everything is here, the work goes on by itself. */
    static final class First {
        static void look(Activity a, LangPacks packs, String lang, String code, Runnable then, Runnable no) {
            new Thread(() -> {
                String why = ""; State s = null; List<String> modules = packs.missing(lang, code);
                try { s = new State(packs, lang); why = s.hindrance; } catch (IOException e) { why = Lang.t("The list of this language cannot be read.", "Die Liste dieser Sprache lässt sich nicht lesen."); }
                State now = s; String too = why; long need = packs.need(lang, modules); boolean alone = need <= LangPacks.ALONE && SelfWork.web(a);
                MAIN.post(() -> { if (gone(a)) no.run(); else if (!too.isEmpty()) { DialogStyle.builder(a).setMessage(too).setPositiveButton("OK", null).show(); no.run(); } else if (now.here && modules.isEmpty()) then.run(); else new First(a, packs, now.p, now.here, modules, need, then, no, alone); });
            }, "genesis-language-look").start();
        }

        private final Activity a; private final LangPacks packs; private final LangPacks.Pack p; private final List<String> modules; private final long need; private final Runnable then, no, watch = this::watch; private final Keys keys; private final AlertDialog d; private boolean ran, over;

        First(Activity a, LangPacks packs, LangPacks.Pack p, boolean here, List<String> modules, long need, Runnable then, Runnable no, boolean alone) {
            this.a = a; this.packs = packs; this.p = p; this.modules = modules; this.need = need; this.then = then; this.no = no; Motion.Look k = CreateStudio.WINDOW;
            LinearLayout box = CreateStudio.free(column(a)); int side = Cards.px(a, 24); box.setPadding(side, Cards.px(a, 4), side, Cards.px(a, 4));
            box.addView(Cards.text(a, here ? String.join(", ", modules) + ". " + LangPacks.mb(need) + Lang.t(", loaded once. After that it works without the internet.", ", einmal geladen. Danach geht es ohne Internet.") : p.about() + Lang.t(" It is loaded once (", " Sie wird einmal geladen (") + LangPacks.mb(need) + Lang.t(") and then works without the internet.", ") und geht dann ohne Internet."), Cards.READ, k.text));
            keys = new Keys(a, k, () -> LangScreen.stop(p.id), "", null); box.addView(keys, wide(Cards.px(a, Cards.GAP))); rest("");
            d = DialogStyle.builder(a).setTitle(here ? Lang.t(p.name + " needs modules", p.name + " braucht Module") : Lang.t("I need " + p.name + " for this", "Dafür brauche ich " + p.name)).setView(box).setNegativeButton(Lang.t("Not now", "Nicht jetzt"), null).create();
            WATCH.add(watch); Viewer.track(d, true); d.setOnDismissListener(x -> { WATCH.remove(watch); Viewer.track(d, false); if (over) return; over = true; if (ran) LangScreen.stop(p.id); no.run(); }); d.show(); if (alone) load();
        }
        private void rest(String why) { keys.rests((why.isEmpty() ? Lang.t("Download · ", "Laden · ") : calm(why) ? Lang.t("Continue · ", "Weiterladen · ") : Lang.t("Try again · ", "Nochmal · ")) + LangPacks.mb(why.isEmpty() ? need : packs.need(p.id, modules)), v -> load(), false, false, why); }
        private void load() { ran = true; keys.runs(null, ""); LangScreen.load(a, packs, p.id, modules, null); tick(); }
        private void tick() { if (over || !d.isShowing()) return; LangPacks.Load l = LangPacks.loading(); if (!JOBS.containsKey(p.id)) return; boolean mine = l != null && l.id.equals(p.id); keys.runs(mine ? l : null, l == null || mine ? "" : Lang.t("Waits for the other load…", "Wartet auf die andere…")); MAIN.postDelayed(this::tick, 200); }
        /** A load has begun or ended. No reason to complain means that everything came. */
        private void watch() {
            if (over || !ran || JOBS.containsKey(p.id)) return; String why = WHY.remove(p.id); ran = false;
            if (why == null) { over = true; d.dismiss(); then.run(); } else rest(why);
        }
    }

    // ---- running a program ----

    /**
     * A program with a field for what it reads, its output, and its text. The page of the language stays open as long as this window,
     * so every further run begins at once. One thread does everything that has to do with that page.
     */
    static final class Play extends Page {
        /** A text view gets slow with more than this. "Copy" takes everything. */
        private static final int SHOWN = 20_000;
        private final LangPacks packs; private final String lang, code, page; private final LangPacks.Pack p; private final EditText input; private final ProgressButton run; private final Button stop; private final LinearLayout result; private final TextView output, fault, line; private final View copy;
        private final ExecutorService worker = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "genesis-play"); t.setDaemon(true); return t; }); private final QuietBox box; private final LangBox langs;
        private boolean busy, warm; private volatile boolean enough; private volatile long began; private String whole = "";

        /** page: for JavaScript the sealed page around the program; empty for every language with a pack. */
        Play(Activity a, LangPacks packs, String title, String lang, String code, String text, String page, String about) {
            super(a, title); this.packs = packs; this.lang = lang; this.code = code; this.page = page; box = new QuietBox(a); langs = new LangBox(a, box); LangPacks.Pack found = null; try { found = packs.pack(lang); } catch (IOException ignored) {} p = found; LinearLayout c = body();
            if (!about.trim().isEmpty()) { TextView t = Cards.text(a, about.trim(), Cards.READ, k.text); t.setLineSpacing(0f, 1.12f); t.setPadding(0, 0, 0, px(4)); c.addView(t); }
            c.addView(soft(name() + (p == null ? "" : " · " + p.engine)));
            c.addView(group(Lang.t("Input", "Eingabe"), null)); input = field(a, k, Lang.t("What the program gets to read. It may stay empty.", "Was das Programm zu lesen bekommt. Darf leer bleiben."), 2, true); input.setText(text); c.addView(input, wide(0));
            run = new ProgressButton(a, k, Lang.t("Run", "Ausführen"), true); run.setOnClickListener(v -> run()); c.addView(run, wide(px(Cards.GAP))); stop = quiet(a, k, Lang.t("Stop", "Stoppen"), v -> halt()); stop.setVisibility(View.GONE); c.addView(stop, wide(0));
            result = column(a); copy = word(a, k, R.drawable.ic_copy, Lang.t("Copy", "Kopieren"), Lang.t("Copy the output", "Ausgabe kopieren"), v -> copy(a, whole)); result.addView(group(Lang.t("Output", "Ausgabe"), copy));
            LinearLayout card = column(a); card.setBackground(Cards.shape(a, k.surface, Cards.CARD)); card.setPadding(px(Cards.SIDE), px(12), px(Cards.SIDE), px(12)); output = mono(a, k, ""); card.addView(output); fault = Cards.text(a, "", Cards.DETAIL, k.dangerText); fault.setTextIsSelectable(true); card.addView(fault, wide(0)); result.addView(card, wide(0));
            line = Cards.text(a, "", Cards.LABEL, k.soft); line.setPadding(px(Cards.SIDE), px(6), px(Cards.SIDE), 0); line.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); result.addView(line); result.setVisibility(View.GONE); c.addView(result, wide(0));
            program(this, c, code, !text.isEmpty());
        }
        private String name() { return p != null ? p.name : lang.equals("js") ? "JavaScript" : lang; }
        private View group(String title, View end) { LinearLayout r = new LinearLayout(a); r.setGravity(Gravity.BOTTOM); r.addView(Cards.group(a, k, title), new LinearLayout.LayoutParams(0, -2, 1f)); if (end != null) r.addView(end); return r; }
        private void run() {
            if (busy || closed || p == null && page.isEmpty()) return; busy = true; enough = false; began = 0; InputMethodManager m = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE); if (m != null) m.hideSoftInputFromWindow(input.getWindowToken(), 0); input.clearFocus();
            run.start(); run.progress(-1f); stop.setEnabled(true); stop.setVisibility(View.VISIBLE); tell(); String text = input.getText().toString(); PLAYING.incrementAndGet();
            worker.execute(() -> { JSONObject r = null; Hands.Failed why = null; try { r = once(text); } catch (Hands.Failed e) { why = e; } catch (RuntimeException e) { why = new Hands.Failed("error", String.valueOf(e.getMessage())); } finally { PLAYING.decrementAndGet(); } JSONObject got = r; Hands.Failed no = why; ui.post(() -> { if (!closed) over(got, no); }); });
        }
        /** What happens now, with the seconds that have really passed. */
        private void tell() { if (!busy || closed) return; long t = began; run.note(enough ? Lang.t("Stopping…", "Stoppt…") : t == 0 ? Lang.t("Starting " + name() + "…", name() + " startet…") : Lang.t("Working · ", "Arbeitet · ") + (SystemClock.elapsedRealtime() - t) / 1000 + " s"); ui.postDelayed(this::tell, 250); }
        /** Worker thread. Android may have ended the page while Gen was away, to get its memory: then a new one does the work. */
        private JSONObject once(String text) throws Hands.Failed {
            for (boolean again = warm; ; again = false) try {
                box.ready(); if (enough) throw new Hands.Failed("stopped", ""); GenSide.stopAndWait(5000);
                if (p == null) { began = SystemClock.elapsedRealtime(); org.json.JSONArray row = box.run(page, Collections.singletonList(text)).optJSONArray(0); if (enough) throw new Hands.Failed("stopped", ""); return GenWindows.data("ok", row != null && row.optString(1).equals("ok"), "out", row == null ? "" : row.optString(2), "ms", SystemClock.elapsedRealtime() - began); }
                LangBox.room(a, p);
                JSONObject r = langs.play(lang, code, text, new LangPage.Look() { @Override public void running() { began = SystemClock.elapsedRealtime(); } @Override public boolean enough() { return enough; } }); warm = true; return r;
            } catch (Hands.Failed e) { warm = false; began = 0; if (!again || !e.why.equals("memory")) throw e; }
        }
        /** Asks the program to end, so that what it printed is still shown. While the language is only starting, its page is closed. */
        private void halt() { if (!busy) return; enough = true; stop.setEnabled(false); if (began == 0 || p == null) box.stop(); else ui.postDelayed(() -> { if (busy && enough) box.stop(); }, 3000); }

        void over(JSONObject r, Hands.Failed why) {
            busy = false; stop.setVisibility(View.GONE); String again = Lang.t("Run again", "Nochmal ausführen");
            if (why != null && why.why.equals("pack")) { run.back(Lang.t("Run", "Ausführen")); first(a, lang, code, this::run, () -> {}); return; }
            boolean ok = r != null && r.optBoolean("ok"); if (ok) run.finish(again, v -> run()); else run.back(again);
            String said = r == null ? failed(why) : p == null ? "" : LangPage.said(r, p), out = r == null ? "" : ok ? r.optString("out") : r.optString("printed"), wrong = r == null || !said.isEmpty() ? said : ok ? "" : r.optString("out");
            whole = out + (wrong.isEmpty() ? "" : (out.isEmpty() ? "" : "\n") + wrong); String seen = out.length() > SHOWN ? out.substring(0, SHOWN) + "…" : out.replaceAll("\\s+$", ""); output.setText(seen); LangScreen.show(output, !seen.isEmpty()); fault.setText(wrong.length() > SHOWN ? wrong.substring(0, SHOWN) + "…" : wrong); fault.setTypeface(said.isEmpty() ? Typeface.MONOSPACE : Typeface.DEFAULT); fault.setPadding(0, seen.isEmpty() ? 0 : px(Cards.GAP), 0, 0); LangScreen.show(fault, !wrong.isEmpty());
            if (seen.isEmpty() && wrong.isEmpty()) { output.setText(plain(whole.isEmpty() ? Lang.t("It ran and printed nothing.", "Es lief und hat nichts ausgegeben.") : Lang.t("It ran and printed only empty lines.", "Es lief und hat nur leere Zeilen ausgegeben."))); LangScreen.show(output, true); } LangScreen.show(copy, !whole.isEmpty());
            line.setText(r == null ? "" : (ok ? Lang.t("Done in ", "Fertig in ") : Lang.t("Ended after ", "Beendet nach ")) + seconds(r.optLong("ms")) + (out.length() > SHOWN ? Lang.t(" · shown are the first ", " · gezeigt sind die ersten ") + SHOWN + Lang.t(" characters, “Copy” takes more", " Zeichen, „Kopieren“ nimmt mehr") : "")); LangScreen.show(line, line.length() > 0);
            LangScreen.show(result, true); result.post(() -> result.requestRectangleOnScreen(new Rect(0, 0, result.getWidth(), Math.min(result.getHeight(), px(220))), false));
        }
        private static String seconds(long ms) { return ms < 1000 ? ms + " ms" : String.format(java.util.Locale.ROOT, "%.1f s", ms / 1000.0).replace('.', Lang.german() ? ',' : '.'); }
        private String failed(Hands.Failed e) {
            switch (e.why) {
                case "stopped": return Lang.t("You stopped it.", "Du hast es gestoppt.");
                case "memory": return Lang.t("There was not enough free memory. Close other apps and try again.", "Es war nicht genug Arbeitsspeicher frei. Schließ andere Apps und versuch es noch einmal.");
                case "time": return Lang.t(name() + " did not start in time. Try again.", name() + " ist nicht rechtzeitig gestartet. Versuch es noch einmal.");
                default: String too = p == null ? "" : LangBox.hindrance(p); return !too.isEmpty() ? too : Lang.t(name() + " did not start. ", name() + " ist nicht gestartet. ") + e.getMessage();
            }
        }
        @Override void end() { enough = true; box.stop(); worker.execute(langs::close); worker.shutdown(); }
    }

    // ---- licences ----

    /** A rule, an address or a row of a table stays a line of its own; a point of a list or a label begins one. */
    private static final String ALONE = "[-=*_]{3}.*|https?:.*|.*\\S\\s{3,}\\S.*", BEGINS = "([*•-]|\\(?[0-9a-z]{1,2}[.)]) .*|(Licence|Source|Loaded from):.*";
    /** These texts were broken into lines for a wide screen; a sentence is put together again. A short line ends where it did. */
    static String flow(String part) {
        StringBuilder b = new StringBuilder(); boolean open = false;
        for (String l : part.split("\n")) {
            String t = l.trim(); boolean alone = t.matches(ALONE), on = open && !alone && !t.matches(BEGINS);
            if (b.length() > 0) b.append(on ? " " : "\n"); b.append(on ? t : l); open = l.length() >= 50 && !alone;
        }
        return b.toString();
    }
    /** The names, versions, addresses and full texts of everything a language is made of. A list, because the texts are long. */
    static void licences(Activity a) {
        if (gone(a)) return; Page p = new Page(a, Lang.t("Licences", "Lizenzen")); List<String> parts = new ArrayList<>();
        try (InputStream in = a.getAssets().open("licences/languages.txt")) { ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] b = new byte[1 << 14]; for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n); for (String s : new String(out.toByteArray(), StandardCharsets.UTF_8).split("\n[ \t]*\n")) if (!s.trim().isEmpty()) parts.add(flow(s)); }
        catch (IOException e) { parts.add(Lang.t("The licence texts cannot be read.", "Die Lizenztexte lassen sich nicht lesen.")); }
        ListView l = new ListView(a); l.setDivider(null); l.setSelector(new ColorDrawable(0)); l.setPadding(p.px(Cards.SIDE), 0, p.px(Cards.SIDE), p.px(Cards.GROUP)); l.setClipToPadding(false);
        l.setAdapter(new ArrayAdapter<String>(a, 0, parts) {
            @Override public View getView(int i, View old, ViewGroup g) { TextView t = old instanceof TextView ? (TextView) old : Cards.text(a, "", Cards.LABEL, p.k.text); t.setText(getItem(i)); t.setPadding(0, p.px(6), 0, p.px(6)); return t; }
            @Override public boolean isEnabled(int i) { return false; }
        });
        p.root.addView(l, new LinearLayout.LayoutParams(-1, 0, 1f)); p.open();
    }
}
