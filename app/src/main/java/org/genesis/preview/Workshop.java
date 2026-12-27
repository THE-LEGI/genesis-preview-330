package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: her workshop in front of the owner. Her head (native_making) says what the next step is and remembers it. Her hands
 * do it: the model writes, the sealed box runs, two programs are compared. One page shows all of it, from the request to the
 * finished thing. What the owner puts into the background, and what was open when Gen ended, she finishes by herself later.
 *
 * Only what ran and passed its tests is saved, and it is saved before anything is shown, so nothing is lost when the page is gone.
 */
@SuppressLint("SetTextI18n")
final class Workshop {
    interface Job { JSONObject run() throws Exception; }
    interface Host {
        Activity activity();
        /** Does a job of the owner on the one lane of the app. The end comes on the main thread, but not after Gen was closed or locked. False: she is busy. */
        boolean work(Job job, GenWindows.Then end);
        /** Asks her head. Never on the main thread. */
        JSONObject head(String command, JSONObject data) throws Exception;
        /** True after "Stop", wherever the owner pressed it. */
        boolean stopped();
        /** The owner pressed "Stop" here. */
        void stop();
        /** What she does at this moment, for the status card and the notice. */
        void line(String text);
        MediaVault vault();
        /** Something new stands among the creations. show: the owner shall see it there. */
        void made(boolean show);
        /** The message in the chat that led here goes back into the bar. */
        void giveBack(String text);
        void tell(String text);
        void problem(String text);
        /** The owner allows her to work by herself, so she can go on with what is not finished here. Asked on any thread. */
        boolean alone();
        void begin();
    }

    private static final int LONGEST = 4000;
    /** Reading and small questions to her head, one after the other, never on the main thread. */
    private static final ExecutorService READ = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "genesis-workshop"); t.setDaemon(true); return t; });

    private final Host h; private final Activity a; private final Handler main = new Handler(Looper.getMainLooper());
    private volatile Hands hands;
    /** What was typed and did not become anything yet, for the next time this page is opened. */
    private final Map<String, String[]> kept = new HashMap<>();
    /** Tests put other hands in here. */
    Supplier<Hands> maker;
    /** The page that is open, for tests. */
    Bench bench;

    Workshop(Host host) { h = host; a = host.activity(); maker = () -> new QuietHands(a) { @Override public boolean windowOpen() { return true; } }; }

    // ---- what the rest of Gen asks for ----

    /** A new program or app. typed: the owner has described it in the chat already (message: what they wrote there); otherwise the page asks. */
    void make(String kind, String typed, String message) {
        Bench b = new Bench(kind, null); if (typed == null || typed.trim().isEmpty()) { b.ask(""); b.open(); return; }
        b.message = message; b.request = typed.trim(); b.open(); b.start();
    }
    /** The owner says what shall be different. The old version stays beside the new one. */
    void change(MediaVault.Item item) { read(item, raw -> { Bench b = new Bench(MediaVault.TOOL.equals(item.kind) ? "program" : "app", item); b.old(raw); b.ask(""); b.open(); }); }
    void use(MediaVault.Item item) { read(item, raw -> run(item.title, new JSONObject(raw))); }
    /** An app or a game fills the screen. */
    void open(MediaVault.Item item) { read(item, raw -> Sandbox.play(a, raw, item.title)); }
    /** The text of a creation. An app is shown as she wrote it, without the lines the workshop adds for the sealed box. */
    void code(MediaVault.Item item) {
        final boolean app = !MediaVault.TOOL.equals(item.kind);
        read(item, raw -> { if (app) READ.execute(() -> { final String text = source(raw); main.post(() -> show(item.title, "html", text)); }); else { JSONObject s = new JSONObject(raw); show(item.title, s.optString("lang"), s.optString("code")); } });
    }
    /** Ends the step that is running; what is there stays with her head. Any thread. */
    void halt() { Hands q = hands; if (q != null) q.stop(); }

    private interface Raw { void got(String text) throws JSONException; }
    private boolean gone() { return a.isFinishing() || a.isDestroyed(); }
    /** Reads and opens a sealed creation beside the main thread. */
    private void read(MediaVault.Item item, Raw then) {
        READ.execute(() -> {
            String raw = null; try { raw = new String(h.vault().readBytes(item.id, 4L * 1024 * 1024), StandardCharsets.UTF_8); } catch (IOException | RuntimeException ignored) {}
            final String text = raw; main.post(() -> { if (gone()) return; try { if (text == null) throw new JSONException(""); then.got(text); } catch (JSONException e) { h.problem(Lang.t("It could not be opened.", "Es konnte nicht geöffnet werden.")); } });
        });
    }
    private String source(String page) { try { String s = h.head("workshop", GenWindows.data("op", "source", "kind", "app", "html", page)).optString("text"); return s.isEmpty() ? page : s; } catch (Exception e) { return page; } }
    private void show(String title, String lang, String code) { if (gone()) return; LangScreen.Page p = new LangScreen.Page(a, title); LinearLayout c = p.body(); LangScreen.program(p, c, lang, code, true); p.open(); }
    /** Every program gets the same page: input, Run, Stop, output. One in JavaScript also needs the sealed page around it. */
    private void run(String title, JSONObject spec) {
        final String lang = spec.optString("lang"), code = spec.optString("code"), about = spec.optString("description"); if (LangPacks.known(lang)) { LangScreen.play(a, title, lang, code, "", about); return; }
        READ.execute(() -> { String page = ""; try { page = h.head("make", GenWindows.data("op", "page", "spec", spec)).optString("html"); } catch (Exception ignored) {} final String html = page;
            main.post(() -> { if (gone()) return; if (html.isEmpty()) h.problem(Lang.t("The program could not be opened.", "Das Programm konnte nicht geöffnet werden.")); else LangScreen.script(a, title, code, html, about); }); });
    }

    // ---- the work: one step after the other, beside the main thread ----

    private static JSONObject end(String why, String text) throws JSONException { return new JSONObject().put("why", why).put("text", text == null ? "" : text); }
    private static List<String> list(JSONArray l) { List<String> out = new ArrayList<>(); for (int i = 0; l != null && i < l.length(); i++) out.add(l.optString(i)); return out; }

    /** Goes on until it is over, needs the owner, or cannot go on: {"op":"done", …} or {"why": …, "text": …}. */
    private JSONObject go(JSONObject next, Bench b) throws Exception {
        final Hands my = maker.get(); hands = my; my.counting(b::wrote); my.telling(b::tells);
        try {
            while (true) {
                if (next.has("error")) return end("error", next.optString("error"));
                if (next.optString("op").equals("done")) return settled(next, b);
                String pack = next.optString("pack"); if (!pack.isEmpty() && !LangBox.packs(a).installed(pack)) return end("pack", pack);
                b.step(next); JSONObject back = GenWindows.data("op", "took", "id", next.optInt("id"));
                try {
                    my.ready(true); if (b.halted()) throw new Hands.Failed("stopped", "");
                    switch (next.optString("op")) {
                        case "ask": { Hands.Answer x = my.ask(next); back.put("text", x.text).put("millis", x.millis).put("tokens", x.tokens); break; }
                        case "run": { List<String> in = list(next.optJSONArray("inputs")); back.put("outputs", pack.isEmpty() ? my.run(next.optString("html"), in) : my.runLang(pack, next.optString("code"), in)); break; }
                        case "open": back.put("errors", my.open(next.optString("html"))); break;
                        default: throw new Hands.Failed("error", "a step I do not know");
                    }
                } catch (Hands.Failed e) {
                    String why = b.halted() ? "stopped" : e.why.equals("stopped") ? "warm" : e.why;       // nobody stopped her, so the phone got too hot
                    DiagLog.add("workshop", b.kind + " ended: " + why + " " + e.getMessage()); JSONObject r = end(why, e.getMessage());
                    if (why.equals("pack")) return r.put("code", next.optString("code"));                 // the owner decides about a large language, then it goes on here
                    if (why.equals("no_model") || why.equals("stopped") && !b.aside) h.head("make", GenWindows.data("op", "forget")); else later(r);
                    return r;
                }
                next = h.head("make", back);
            }
        } finally { hands = null; }
    }
    /** She keeps what is not finished and goes on with it by herself, when the owner allows that. r gets "later". */
    private void later(JSONObject r) throws Exception {
        String wish = h.head("make", GenWindows.data("op", "failed")).optString("wish"); if (wish.isEmpty()) return;
        if (h.alone()) r.put("later", true); else h.head("work_drop", GenWindows.data("what", wish));
    }
    private JSONObject settled(JSONObject done, Bench b) throws Exception {
        String end = done.optString("end"); DiagLog.add("workshop", b.kind + " " + end + " after " + done.optInt("rounds") + " rounds, form " + (NativeChat.AVAILABLE ? NativeChat.grammarRuns() : 0));
        if (end.equals("works")) {
            try { b.made = save(done, b); } catch (IOException | RuntimeException e) { b.unsaved = done; return end("save", "").put("code", code(done)); }
            JSONObject k = h.head("make", GenWindows.data("op", "kept", "item", b.made.id)); done.put("again", k.optBoolean("again") && h.alone());
        } else if (end.equals("fails")) { if (!b.program) done.put("source", source(done.optString("html"))); later(done); }
        return done;
    }
    private static String code(JSONObject done) { JSONObject s = done.optJSONObject("spec"); return s == null ? done.optString("source") : s.optString("code"); }

    /** Worker thread. The owner's own words stand with it, so a later change knows what it was for. */
    private MediaVault.Item save(JSONObject done, Bench b) throws IOException, JSONException {
        JSONObject spec = done.optJSONObject("spec"), x = new JSONObject().put("rounds", done.optInt("rounds")).put("workshop", true);
        String asked = b.wish.isEmpty() ? b.request : (b.request + "\n" + b.wish).trim(); if (asked.length() > LONGEST) asked = asked.substring(0, LONGEST);
        if (b.program) {
            if (spec == null) throw new IOException("no program"); JSONArray tests = spec.optJSONArray("tests");
            x.put("tests", tests == null ? 0 : tests.length()).put("description", spec.optString("description")); if (LangPacks.known(spec.optString("lang"))) x.put("lang", spec.optString("lang"));
            return h.vault().save(MediaVault.TOOL, spec.optString("name", "Program"), "application/json", asked, x, spec.toString().getBytes(StandardCharsets.UTF_8));
        }
        String title = done.optString("title"); return h.vault().save(MediaVault.GAME, title.isEmpty() ? "App" : title, "text/html", asked, x.put("app", true), done.optString("html").getBytes(StandardCharsets.UTF_8));
    }

    // ---- the page ----

    final class Bench extends LangScreen.Page {
        final String kind; final boolean program; private final MediaVault.Item from;
        /** What the owner wants, and the change they want. */
        private volatile String request = "", wish = "";
        /** The message in the chat that led here. */
        private String message;
        private String examples = "", picked = "", html = ""; private JSONObject spec;
        /** What was saved, and what works but could not be saved. */
        private volatile MediaVault.Item made; private volatile JSONObject unsaved;
        /** She works; the owner sent her to the background; the owner stopped her; a language is missing and the owner decides about it. */
        private boolean runs, waits; private volatile boolean aside, stopping;
        private final LinearLayout c; final ProgressButton go; private final LinearLayout side; final Button left, right; final EditText[] fields = new EditText[2];
        private Cards.Row speech; private TextView now, rounds, fault; private String line = "";
        private boolean on; private int round; private long began; private volatile int words; private final Runnable tick = this::note;

        Bench(String kind, MediaVault.Item from) {
            super(Workshop.this.a, ""); this.kind = kind; program = kind.equals("program"); this.from = from; name();
            if (from != null && from.prompt != null) { request = from.prompt.trim(); if (request.length() > LONGEST) request = request.substring(0, LONGEST); }
            c = body(); LinearLayout foot = LangScreen.column(a); foot.setPadding(px(Cards.SIDE), px(Cards.GAP), px(Cards.SIDE), px(Cards.SMALL)); CreateStudio.free(foot);
            go = new ProgressButton(a, k, "", true); foot.addView(go, LangScreen.wide(0)); side = new LinearLayout(a); left = LangScreen.quiet(a, k, "", null); right = LangScreen.quiet(a, k, "", null);
            side.addView(left, new LinearLayout.LayoutParams(0, -2, 1f)); side.addView(right, new LinearLayout.LayoutParams(0, -2, 1f)); foot.addView(side, LangScreen.wide(px(2)));
            root.addView(foot, LangScreen.wide(0));
        }
        private void name() { title(from != null ? Lang.t("Change: ", "Ändern: ") + from.title : program ? Lang.t("New program", "Neues Programm") : Lang.t("New app", "Neue App")); }
        /** What she changes. */
        void old(String raw) throws JSONException { if (program) spec = new JSONObject(raw); else html = raw; }
        /** Asked by the thread that works. */
        boolean halted() { return aside || h.stopped(); }

        /** Everything on the page gives way to the next part. The keys stay below, so nobody has to scroll for them. */
        private void fresh() {
            if (on && !Motion.off(a) && c.isLaidOut()) android.transition.TransitionManager.beginDelayedTransition(c, new android.transition.Fade(android.transition.Fade.IN).setDuration(180));
            c.removeAllViews(); fields[0] = fields[1] = null; speech = null; now = rounds = fault = null; if (c.getParent() instanceof ScrollView) ((ScrollView) c.getParent()).scrollTo(0, 0);
        }
        private void keys(String l, View.OnClickListener left, String r, View.OnClickListener right) {
            key(this.left, l, left); key(this.right, r, right); LangScreen.show(side, l != null || r != null); int gap = l != null && r != null ? px(4) : 0;       // one key alone is as wide as the large one
            ((LinearLayout.LayoutParams) this.left.getLayoutParams()).rightMargin = gap; ((LinearLayout.LayoutParams) this.right.getLayoutParams()).leftMargin = gap; side.requestLayout();
        }
        private void key(Button b, String word, View.OnClickListener does) { LangScreen.show(b, word != null); b.setEnabled(true); b.setAlpha(1f); if (word != null) { b.setText(word); b.setOnClickListener(v -> { v.setEnabled(false); v.setAlpha(0.45f); does.onClick(v); }); } }
        /** The large key is ready for something else. */
        private void next(String word, View.OnClickListener does) { go.setEnabled(true); go.setOnClickListener(does); if (go.running()) go.back(word); else go.reset(word, does); }
        private TextView read(CharSequence t) { TextView v = Cards.text(a, t, Cards.READ, k.text); v.setLineSpacing(0f, 1.12f); v.setTextIsSelectable(true); return v; }
        private TextView says(CharSequence t) { TextView v = read(t); v.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(v, LangScreen.wide(px(Cards.GAP))); return v; }
        private void adds(CharSequence t, int above) { if (t.length() == 0) return; TextView v = soft(t); v.setTextIsSelectable(true); c.addView(v, LangScreen.wide(px(above))); }
        private void group(String title, View v) { c.addView(Cards.group(a, k, title)); c.addView(v, LangScreen.wide(0)); }
        private LinearLayout tray(View v) { LinearLayout l = LangScreen.column(a); l.setBackground(Cards.shape(a, k.surface, Cards.CARD)); l.setPadding(px(Cards.SIDE), px(Cards.SMALL), px(Cards.SIDE), px(Cards.SMALL)); l.addView(v); return l; }
        private void when(EditText e, Runnable changed) { e.addTextChangedListener(new TextWatcher() { @Override public void beforeTextChanged(CharSequence s, int i, int n, int m) {} @Override public void onTextChanged(CharSequence s, int i, int n, int m) {} @Override public void afterTextChanged(Editable s) { changed.run(); } }); }

        // the owner describes it

        void ask(String trouble) {
            fresh(); name(); final boolean change = from != null; String[] old = kept.get(kind);
            c.addView(soft(change ? Lang.t("I change it, test it again and save the new version beside the old one.", "Ich ändere es, teste es noch einmal und speichere die neue Fassung neben der alten.")
                : program ? Lang.t("I write a program, run it in my sealed box and repair what fails. I save it only when every test passes. It takes a text and gives a text back.", "Ich schreibe ein Programm, lasse es in meiner abgeschlossenen Box laufen und repariere, was fehlschlägt. Ich speichere es nur, wenn jeder Test besteht. Es bekommt einen Text und gibt einen Text zurück.")
                : Lang.t("I write an app as one page with buttons and a display. I open it in my sealed box, press its buttons and repair what fails. It works offline and cannot reach your files.", "Ich schreibe eine App als eine Seite mit Knöpfen und Anzeige. Ich öffne sie in meiner abgeschlossenen Box, drücke ihre Knöpfe und repariere, was fehlschlägt. Sie läuft offline und kommt nicht an deine Dateien.")));
            final EditText what = fields[0] = LangScreen.field(a, k, change ? Lang.t("For example: make the numbers bigger", "Zum Beispiel: Mach die Zahlen größer") : program ? Lang.t("For example: count the words", "Zum Beispiel: Zähle die Wörter") : Lang.t("For example: a stopwatch with laps", "Zum Beispiel: eine Stoppuhr mit Runden"), 3, false);
            what.setText(change ? wish : !request.isEmpty() ? request : old != null ? old[0] : ""); what.setSelection(what.length());
            group(change ? Lang.t("What shall I change?", "Was soll ich ändern?") : program ? Lang.t("What shall it do?", "Was soll es tun?") : Lang.t("What shall the app do?", "Was soll die App tun?"), what); when(what, () -> { warn(""); speech(); });
            if (program && !change) {
                EditText given = fields[1] = LangScreen.field(a, k, "hello world => 2", 2, true); given.setText(!examples.isEmpty() ? examples : old != null ? old[1] : "");
                group(Lang.t("Your examples: input => result", "Deine Beispiele: Eingabe => Ergebnis"), given); TextView why = soft(Lang.t("You can leave this empty. But one example of yours tells me more than ten sentences.", "Das kann leer bleiben. Aber ein Beispiel von dir sagt mir mehr als zehn Sätze.")); why.setPadding(px(Cards.SIDE), px(6), px(Cards.SIDE), 0); c.addView(why);
                speech = new Cards.Row(a, k, R.drawable.ic_brackets_curly, Lang.t("Language", "Sprache"), "", Icons.view(a, R.drawable.ic_caret_down, k.soft, Icons.SMALL)); speech.setOnClickListener(this::languages); c.addView(speech, LangScreen.wide(px(Cards.GROUP))); speech();
            }
            warn(trouble); keys(null, null, null, null); next(change ? Lang.t("Change", "Ändern") : Lang.t("Create", "Erstellen"), v -> typed());
        }
        /** Why it does not begin. An empty text takes the line away. */
        private void warn(String text) {
            if (text.isEmpty()) { if (fault != null) { c.removeView(fault); fault = null; } return; }
            if (fault == null) { fault = Cards.text(a, "", Cards.DETAIL, k.dangerText); fault.setPadding(px(Cards.SIDE), px(Cards.SMALL), px(Cards.SIDE), 0); fault.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); c.addView(fault); }
            final TextView t = fault; t.setText(text); t.post(() -> t.requestRectangleOnScreen(new android.graphics.Rect(0, 0, t.getWidth(), t.getHeight())));
        }
        /** The language: the one the owner has chosen here, or the one they name in the text; without both it is JavaScript. */
        private void speech() { if (speech == null) return; String l = picked.isEmpty() ? CreationIntent.language(fields[0].getText().toString()) : picked; speech.say(LangPacks.known(l) ? LangPacks.name(l) : "JavaScript"); }
        private void languages(View row) {
            String[] names = new String[LangPacks.IDS.length + 1]; Runnable[] does = new Runnable[names.length]; names[0] = "JavaScript"; does[0] = () -> { picked = "js"; speech(); };
            for (int i = 1; i < names.length; i++) { final String id = LangPacks.IDS[i - 1]; names[i] = LangPacks.name(id); does[i] = () -> { picked = id; speech(); }; }
            Origin.menu(a, row, names, does);
        }
        private void typed() {
            String t = fields[0].getText().toString().trim(); if (t.isEmpty() || t.length() > LONGEST) { warn(Lang.t("Describe it in 1–4000 characters.", "Beschreibe es in 1–4000 Zeichen.")); return; }
            if (from != null) wish = t; else { request = t; examples = fields[1] == null ? "" : fields[1].getText().toString(); if (message == null) kept.put(kind, new String[]{request, examples}); }
            start();
        }

        // she works

        void start() {
            final JSONObject d = GenWindows.data("op", "begin", "kind", kind, "request", request.isEmpty() ? wish : request, "examples", examples, "lang", picked, "wish", wish, "html", html, "spec", spec == null ? JSONObject.NULL : spec);
            made = null; unsaved = null; begin(d, 6);
        }
        /** Something short may still be running for the owner: then she waits for it instead of asking for another tap. */
        private void begin(JSONObject d, int tries) {
            if (closed || lane(() -> go(h.head("make", d), this))) return; if (fields[0] == null) ask("");
            go.setEnabled(tries == 0); if (tries > 0) ui.postDelayed(() -> begin(d, tries - 1), 400); else warn(Lang.t("I am still working on something else. Your text stays here. Tap again when I am done.", "Ich arbeite noch an etwas anderem. Dein Text bleibt hier. Tippe noch einmal, wenn ich fertig bin."));
        }
        /** False when something else runs for the owner. */
        private boolean lane(Job job) { aside = stopping = waits = false; if (!h.work(job, this::over)) return false; work(); return true; }
        /** After something that only the owner could do: the same step again. */
        private void resume(int tries) {
            if (closed || lane(() -> go(h.head("make", GenWindows.data("op", "go_on")), this))) return;
            if (tries > 0) ui.postDelayed(() -> resume(tries - 1), 400); else { quietly("forget"); failed(Lang.t("I am busy with something else.", "Ich bin mit etwas anderem beschäftigt."), "", "", false); }
        }
        private void work() {
            InputMethodManager m = (InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE); if (m != null) m.hideSoftInputFromWindow(root.getWindowToken(), 0);
            fresh(); name(); runs = true; round = 1; words = 0; line = ""; began = SystemClock.elapsedRealtime(); TextView t = read(from != null ? wish : request); t.setTextIsSelectable(false); t.setMaxLines(6); t.setEllipsize(TextUtils.TruncateAt.END);
            group(from != null ? Lang.t("Your change", "Deine Änderung") : Lang.t("Your request", "Dein Wunsch"), tray(t));
            now = read(Lang.t("I prepare the work…", "Ich bereite alles vor…")); now.setTextIsSelectable(false); now.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE); rounds = soft(""); LangScreen.show(rounds, false); LinearLayout l = tray(now); l.addView(rounds, LangScreen.wide(px(6))); group(Lang.t("What I do", "Was ich tue"), l);
            go.setEnabled(true); go.setOnClickListener(null); go.start(); go.progress(-1f); note();
            keys(Lang.t("Stop", "Stoppen"), v -> { say(Lang.t("I stop…", "Ich stoppe…")); stopping = true; h.stop(); }, h.alone() ? Lang.t("In the background", "Im Hintergrund") : null, v -> { say(Lang.t("I put it aside…", "Ich lege es beiseite…")); aside(); });
        }
        private void aside() { aside = true; halt(); }
        private void say(String text) { if (now != null) now.setText(text); }
        /** Worker thread: the next step begins. */
        void step(JSONObject s) {
            words = 0; final String text = s.optString("line"), log = s.optString("log"); final int n = s.optInt("round", 1);
            main.post(() -> { h.line(text); if (!runs || closed) return; round = n; line = text; if (!aside && !stopping) say(text); if (rounds != null) { rounds.setText(marked(log)); LangScreen.show(rounds, !log.isEmpty()); } note(); });
        }
        /** Worker thread: so many words of the answer are there. */
        void wrote(int n) { words = n; }
        /** Worker thread: something takes longer, such as loading a module; an empty text when that is over. */
        void tells(String text) { main.post(() -> { if (!runs || closed || aside || stopping) return; say(text.isEmpty() ? line : text); }); }
        /** The numbers that are really known: which try it is, how much is written, how long it has taken. */
        private void note() {
            ui.removeCallbacks(tick); if (!runs || closed) return; int n = words;
            go.note(Lang.t("Round ", "Runde ") + round + (n > 0 ? " · " + n + Lang.t(n == 1 ? " token" : " tokens", " Token") : "") + " · " + StudioJobs.duration((SystemClock.elapsedRealtime() - began) / 1000)); ui.postDelayed(tick, 500);
        }
        /** What failed in the rounds is easier to find with a colour. */
        private CharSequence marked(String log) {
            SpannableStringBuilder s = new SpannableStringBuilder(log); int at = 0;
            for (String l : log.split("\n", -1)) { int bad = l.indexOf('✗'), good = l.indexOf('✓'); if (bad >= 0 && bad < 6) s.setSpan(new ForegroundColorSpan(k.dangerText), at + bad, at + l.length(), 0); else if (good >= 0 && good < 6) s.setSpan(new ForegroundColorSpan(k.accent), at + good, at + good + 1, 0); at += l.length() + 1; }
            return s;
        }

        // the end of the work

        private void over(JSONObject r) {
            boolean away = aside, halted = stopping; runs = aside = stopping = false; ui.removeCallbacks(tick); String why = r.optString("why"), end = r.optString("end");
            if (closed) { gone(r, away); return; }
            if (r.optString("op").equals("done")) { if (end.equals("works")) works(r); else fails(r); return; }
            switch (why) {
                case "stopped":
                    if (away && r.optBoolean("later")) { d.dismiss(); goesOn(); } else if (message != null) { h.giveBack(message); d.dismiss(); } else ask("");
                    return;
                case "pack": {
                    say(Lang.t("I need ", "Ich brauche ") + LangPacks.name(r.optString("text")) + Lang.t(" for this.", " dafür.")); keys(null, null, Lang.t("Close", "Schließen"), v -> d.dismiss()); waits = true; String code = r.optString("code");
                    LangScreen.first(a, r.optString("text"), code.isEmpty() ? null : code, () -> resume(50), () -> { if (closed) return; waits = false; quietly("forget"); failed(Lang.t("Without it I cannot run the program, so I did not save it.", "Ohne sie kann ich das Programm nicht ausführen, deshalb habe ich es nicht gespeichert."), "", "", false); }); return;
                }
                case "error": if (rounds != null && line.isEmpty() && !r.optString("text").isEmpty() && message == null) { ask(ErrorsGerman.of(r.optString("text"))); return; }       // her head did not take the request: the owner can correct it at once
                default: failed(reason(why, r.optString("text")), r.optString("code"), "", r.optBoolean("later")); if (unsaved != null) next(Lang.t("Save again", "Noch einmal speichern"), v -> { final JSONObject done = unsaved; if (done != null) lane(() -> settled(done, this)); });
            }
        }
        private String reason(String why, String text) {
            switch (why) {
                case "memory": return Lang.t("There is not enough free memory right now. Close other apps and try again.", "Es ist gerade nicht genug Arbeitsspeicher frei. Schließ andere Apps und versuch es noch einmal.");
                case "warm": return Lang.t("The phone is too hot. Let it cool down, then try again.", "Das Handy ist zu heiß. Lass es abkühlen und versuch es dann noch einmal.");
                case "time": return Lang.t("It took too long, so I stopped.", "Es hat zu lange gedauert, deshalb habe ich aufgehört.");
                case "no_model": return Lang.t("I need a language model first. Load one under Settings → Plugins → Language model.", "Ich brauche zuerst ein Sprachmodell. Lade eines unter Einstellungen → Plugins → Sprachmodell.");
                case "save": return Lang.t("It works, but it could not be saved. Perhaps the storage is full.", "Es läuft, konnte aber nicht gespeichert werden. Vielleicht ist der Speicher voll.");
                default: return text.isEmpty() ? Lang.t("Something went wrong.", "Etwas ist schiefgegangen.") : ErrorsGerman.of(text);
            }
        }
        /** Her head shall forget the open job, or keep it for herself ("failed"). */
        private void quietly(String op) { READ.execute(() -> { try { if (op.equals("failed")) later(new JSONObject()); else h.head("make", GenWindows.data("op", op)); } catch (Exception ignored) {} }); }
        private void goesOn() { h.tell(Lang.t("I go on with it by myself and tell you when it is ready.", "Ich mache allein damit weiter und sage dir, wenn es fertig ist.")); main.postDelayed(h::begin, 600); }
        private void came(String log) { if (log.isEmpty()) return; TextView t = soft(marked(log)); t.setTextIsSelectable(true); group(Lang.t("What happened", "Was geschah"), tray(t)); }

        private void works(JSONObject r) {
            fresh(); kept.remove(kind); final MediaVault.Item item = made; final JSONObject s = r.optJSONObject("spec"); final JSONArray odd = r.optJSONArray("doubts"); h.made(true); title(item.title); int n = r.optInt("rounds"); String again = n <= 1 ? "" : Lang.t(" after " + n + " rounds", " nach " + n + " Runden");
            says(r.optBoolean("shelf") ? Lang.t("I already knew a program for this. I ran it again, and every test passed.", "Dafür kannte ich schon ein Programm. Ich habe es noch einmal laufen lassen, und jeder Test hat bestanden.")
                : program ? Lang.t("It works. Every test passed", "Es läuft. Jeder Test hat bestanden") + again + "." : odd != null && odd.length() > 0 ? Lang.t("It opens", "Sie öffnet sich") + again + Lang.t(" without an error. But I noticed something that I could not put right:", " ohne Fehler. Aber mir ist etwas aufgefallen, das ich nicht beheben konnte:")
                : Lang.t("It works", "Sie läuft") + again + Lang.t(". I opened it and pressed its buttons, and no fault appeared.", ". Ich habe sie geöffnet und ihre Knöpfe gedrückt, und es kam kein Fehler."));
            for (int i = 0; odd != null && i < odd.length(); i++) adds("• " + odd.optString(i), 6);
            if (s != null) adds(s.optString("description"), 6); came(r.optString("log"));
            if (program) {
                if (r.optInt("corrected") > 0) adds(Lang.t("✓* is a test that I corrected after working it out again.", "✓* ist ein Test, den ich nach erneutem Nachrechnen korrigiert habe."), Cards.GAP);
                if (r.optInt("fixed") == 0) adds(Lang.t("These tests are my own. They show that the program does what I think is right, not that I understood you correctly. To be sure, give me one or two examples of your own.", "Diese Tests stammen von mir. Sie zeigen, dass das Programm tut, was ich für richtig halte, nicht, dass ich dich richtig verstanden habe. Für Sicherheit gib mir ein oder zwei eigene Beispiele."), Cards.SMALL);
                if (r.optBoolean("again")) adds(Lang.t("Later I write it a second time in another way and compare both. If I find a mistake, I tell you.", "Später schreibe ich es ein zweites Mal auf andere Art und vergleiche beide. Wenn ich einen Fehler finde, sage ich es dir."), Cards.GAP);
            } else adds(Lang.t("Whether every button does the right thing I cannot see. Try it, and tell me what I shall change.", "Ob jeder Knopf das Richtige tut, kann ich nicht sehen. Probier es aus und sag mir, was ich ändern soll."), Cards.SMALL);
            if (s != null) LangScreen.program(this, c, s.optString("lang"), s.optString("code"), false);
            keys(Lang.t("Change it…", "Ändern…"), v -> { d.dismiss(); change(item); }, Lang.t("Close", "Schließen"), v -> d.dismiss());
            go.finish(program ? Lang.t("Use it", "Benutzen") : Lang.t("Open it", "Öffnen"), v -> { d.dismiss(); if (program) Workshop.this.run(item.title, s); else Workshop.this.open(item); });
        }
        private void fails(JSONObject r) {
            int n = r.optInt("rounds"); JSONObject s = r.optJSONObject("spec"); tongue = s == null ? "" : s.optString("lang"); failed(program ? Lang.t("After " + n + " rounds not every test passes, so I did not save it.", "Nach " + n + " Runden besteht nicht jeder Test, deshalb habe ich es nicht gespeichert.") : Lang.t("After " + n + " rounds the app still shows a fault, so I did not save it.", "Nach " + n + " Runden zeigt die App noch einen Fehler, deshalb habe ich sie nicht gespeichert."), code(r), r.optString("log"), r.optBoolean("later"));
            if (!program && !r.optString("html").isEmpty()) keys(Lang.t("Save anyway", "Trotzdem speichern"), v -> READ.execute(() -> {
                MediaVault.Item one = null; try { one = save(r, this); } catch (IOException | JSONException | RuntimeException ignored) {} final MediaVault.Item item = one;
                main.post(() -> { if (item == null) { left.setEnabled(true); left.setAlpha(1f); h.problem(Lang.t("It could not be saved.", "Es konnte nicht gespeichert werden.")); return; } h.made(true); d.dismiss(); Workshop.this.open(item); });
            }), Lang.t("Close", "Schließen"), v -> d.dismiss());
        }
        /** The language of the program that did not work, for its colours. */
        private String tongue = "";
        private void failed(String why, String code, String log, boolean later) {
            fresh(); if (message != null) h.giveBack(message); title(unsaved != null ? Lang.t("Not saved yet", "Noch nicht gespeichert") : Lang.t("Not finished yet", "Noch nicht fertig")); says(why);
            if (later || !log.isEmpty()) adds(later ? Lang.t("I keep it in mind and try again by myself. When it works, I tell you. One example of yours helps me most.", "Ich behalte es im Kopf und versuche es allein weiter. Wenn es läuft, sage ich es dir. Am meisten hilft mir ein Beispiel von dir.")
                : program ? Lang.t("Describe it more precisely, or give me one or two examples of your own.", "Beschreibe es genauer, oder gib mir ein oder zwei eigene Beispiele.") : Lang.t("Describe it more precisely, or ask for a simpler app first.", "Beschreibe sie genauer, oder wünsch dir zuerst eine einfachere App."), 6);
            came(log); if (!code.isEmpty()) LangScreen.program(this, c, program ? tongue : "html", code, false); keys(null, null, Lang.t("Close", "Schließen"), v -> d.dismiss()); next(Lang.t("Try again", "Noch einmal versuchen"), v -> ask(""));
        }

        // the page is opened and closed

        @Override void open() { bench = this; super.open(); on = true; }
        /** Closing the page is no Stop. She goes on by herself; when that is not allowed, she works to the end as a job of the owner. */
        @Override void end() { if (bench == this) bench = null; if (runs) { if (!stopping && h.alone()) aside(); } else if (waits) { waits = false; quietly("failed"); } }
        /** The work ended after its page was closed. */
        private void gone(JSONObject r, boolean away) {
            String why = r.optString("why"); if (made != null) { h.made(false); h.tell(Lang.t("Finished: ", "Fertig: ") + made.title); return; }
            if (r.optBoolean("later")) { if (away) goesOn(); return; } if (why.equals("stopped")) return;
            if (why.equals("pack")) { quietly("failed"); h.tell(Lang.t("I need ", "Ich brauche ") + LangPacks.name(r.optString("text")) + Lang.t(" for this. Load it under Settings → Plugins → Programming languages.", " dafür. Lade es unter Einstellungen → Plugins → Programmiersprachen.")); return; }
            h.tell(program ? Lang.t("The program does not work yet.", "Das Programm klappt noch nicht.") : Lang.t("The app does not work yet.", "Die App klappt noch nicht."));
        }
    }
}
