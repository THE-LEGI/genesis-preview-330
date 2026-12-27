package org.genesis.preview;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.genesis.preview.WorkRules.Why;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: her own side of the open window. Here runs her work beside it, the same loop as in the background. Here her
 * state is read, and short questions of the windows reach her core without waiting behind a long job of the owner.
 *
 * She always gives way: a key in the bar, a message or any other job of the owner ends her step after the current word.
 * The step is not lost, it comes again when it is quiet. What the owner answers to one of her messages comes before all else.
 *
 * Everything here is called on the main thread, except {@link #stop} and {@link #stopAndWait}.
 */
final class GenSide {
    /** The window. */
    interface Host {
        /** Her core. Called on a thread of its own. */
        JSONObject call(String command, JSONObject data) throws Exception;
        /** The window exists and she is unlocked. */
        boolean alive();
        /** The owner lets her work on her own. */
        boolean allowed();
        /** Nothing goes on for the owner, nobody types, and she may work where Gen stands now. */
        boolean quiet();
        /** Gen is on the screen. Asked on any thread. */
        boolean seen();
        /** What she does, or why she waits, is different now. */
        void changed();
        /** Her state was read again. */
        void feels(JSONObject mind);
        /** Something came out of her work: kind, text, strong. */
        void did(JSONObject event);
        /** She wrote a message to the owner. */
        void wrote();
        void problem(String text);
    }
    /** Another way to make a loop, for tests. */
    interface Maker { SelfWorkLoop make(); }

    /** So long nobody has touched Gen before she begins something of her own. */
    static final long SETTLE = 90_000L;
    /** How soon she looks again when something is in the way. */
    private static final long LOOK = 60_000L;
    /** One run beside the window; then her state and the phone are looked at anew. */
    private static final long RUN = 30 * WorkRules.MINUTE;

    /** Only one for the whole app: an older window that Android destroys later must not work beside the new one. */
    private static volatile SelfWorkLoop loop;
    private static final ExecutorService ASIDE = Executors.newSingleThreadExecutor(r -> new Thread(r, "genesis-aside"));

    private final Context c; private final Host h; private final Handler main = new Handler(Looper.getMainLooper());
    private final List<String[]> mail = new ArrayList<>();
    private final Runnable look = this::look, read = this::read;
    private String line = ""; private long later; private Why rests = Why.NONE; private boolean reading, again; private volatile boolean closed;
    Maker maker;
    /** Her state when it was read last, or null. */
    JSONObject mind;

    GenSide(Context context, Host host) {
        c = context.getApplicationContext(); h = host;
        maker = () -> new SelfWorkLoop(c, new QuietHands(c) { @Override public boolean windowOpen() { return true; } });
    }

    // ---- making room; from any thread ----

    /** She ends after the current word. Returns at once. */
    static void stop() { SelfWorkLoop l = loop; if (l != null) l.stop(); }
    /** The same, and returns when nothing of hers beside the window uses the engine any more. */
    static void stopAndWait(long ms) { SelfWorkLoop l = loop; if (l != null) l.stopAndWait(ms); }
    /** The owner types: she makes room at once, unless she writes an answer to the owner. */
    static void typed() { SelfWorkLoop l = loop; if (l != null && !l.owes()) l.stop(); }
    static boolean working() { SelfWorkLoop l = loop; return l != null && !l.stopped(); }

    // ---- when she works ----

    /** The next look whether she can begin. */
    void soon(long ms) { main.removeCallbacks(look); if (!closed) main.postDelayed(look, ms); }
    /** The owner touched Gen. What runs already goes on, something new only begins when it is quiet again. */
    void touched() { if (loop == null && mail.isEmpty()) soon(SETTLE); }
    /** There is something new to do, for example a goal of the owner: her rest is over. */
    void news() { later = 0; rests = Why.NONE; soon(SETTLE); }
    /** The owner says: begin now. */
    void begin() { later = 0; rests = Why.NONE; soon(0); }
    /**
     * The owner answered one of her messages. That works at any time, also when her own work is switched off. Her head keeps the words at once, so they
     * survive also when the app is closed before she begins; then {@code kept} runs. Without {@code kept} a failure is tried again with her next step.
     */
    void answered(final String id, final String text, final Runnable kept) {
        if (text.isEmpty()) { owed(id, text); return; }                                    // her head has these words already
        JSONObject d = new JSONObject(); try { d.put("id", id).put("text", text); } catch (JSONException ignored) {}
        ask("work_heard", d, r -> { owed(id, ""); if (kept != null) kept.run(); }, kept != null ? null : () -> owed(id, text));
    }
    /** The owner waits for a reply: that is her next step. */
    private void owed(String id, String text) {
        SelfWorkLoop l = loop; if (l != null && !l.stopped()) { l.message(id, text); return; }
        mail.add(new String[]{id, text}); soon(0);
    }

    private void look() {
        if (closed || !h.alive() || loop != null) return;                                 // the end of a run looks again by itself
        boolean owed = !mail.isEmpty();
        if (!owed) {
            if (!h.allowed()) return;                                                     // the switch looks again
            long wait = later - SystemClock.elapsedRealtime(); if (wait > 0) { soon(wait); return; }
        }
        if (!h.quiet()) { soon(owed ? 2000L : LOOK); return; }
        if (!owed && WorkRules.body(SelfWork.now(c)) != Why.NONE) { soon(LOOK); h.changed(); return; }
        start();
    }

    private void start() {
        final SelfWorkLoop l = maker.make(); final long[] pause = {15 * WorkRules.MINUTE};
        l.report(new SelfWorkLoop.Events() {
            @Override public void line(String now) { main.post(() -> { if (loop == l) { line = now; h.changed(); } }); }
            @Override public void event(JSONObject e) { main.post(() -> { if (!closed && h.alive()) { h.did(e); readSoon(1500); } }); }
            @Override public boolean message(JSONObject m) { if (closed || !h.seen()) return false; main.post(() -> { if (!closed && h.alive()) h.wrote(); }); return true; }
        });
        for (String[] m : mail) l.message(m[0], m[1]); mail.clear(); later = 0; rests = Why.NONE; loop = l;
        new Thread(() -> {
            try {
                if (SelfWork.running() && !SelfWork.ended(20_000L)) l.stop();             // a run behind other apps ends first
                pause[0] = l.run(SystemClock.elapsedRealtime() + RUN);
            } catch (Throwable e) { DiagLog.crash("own work", e); }
            finally { main.post(() -> over(l, pause[0])); }
        }, "genesis-selfwork").start();
    }

    /** A run has ended. She rests when there is nothing to do, when the phone is warm or when something went wrong; otherwise she goes on when it is quiet. */
    private void over(SelfWorkLoop l, long pause) {
        if (loop == l) loop = null;
        for (String[] m; (m = l.unread()) != null; ) mail.add(m);
        line = ""; rests = l.why == Why.IDLE || l.why == Why.WARM || l.why == Why.ERROR ? l.why : Why.NONE; later = rests == Why.NONE ? 0 : SystemClock.elapsedRealtime() + pause;
        if (l.why == Why.ERROR) DiagLog.add("own", "run beside the window ended: " + l.detail);
        h.changed(); readSoon(500); soon(mail.isEmpty() ? Math.max(SETTLE, rests == Why.NONE ? 0 : pause) : 500L);
    }

    /** What she does at this moment, or why she waits. */
    String state() {
        if (working()) return line.isEmpty() ? SelfWork.line() : line;
        if (!h.allowed()) return Lang.t("I do nothing on my own. The switch \"Work on my own\" is off.", "Ich tue nichts von allein. Der Schalter „Allein arbeiten“ ist aus.");
        WorkRules.Now n = SelfWork.now(c); Why w = WorkRules.body(n); if (w != Why.NONE) return Lang.t("I wait: ", "Ich warte: ") + SelfWork.reason(w, n) + ".";
        long wait = later - SystemClock.elapsedRealtime();
        if (wait > LOOK) {
            String at = DateFormat.getTimeInstance(DateFormat.SHORT, Lang.german() ? java.util.Locale.GERMAN : java.util.Locale.ENGLISH).format(new Date(System.currentTimeMillis() + wait));
            return rests == Why.WARM ? Lang.t("I let the phone cool down until about ", "Ich lasse das Handy abkühlen, bis etwa ") + at + "."
                : rests == Why.ERROR ? Lang.t("Something went wrong. I try again at about ", "Etwas ging schief. Ich versuche es wieder, etwa um ") + at + "."
                : Lang.t("Nothing to do right now. I look again at about ", "Gerade ist nichts zu tun. Ich sehe wieder nach, etwa um ") + at + ".";
        }
        return Lang.t("I begin when you leave Gen alone for a moment.", "Ich fange an, sobald du Gen kurz in Ruhe lässt.");
    }

    // ---- her core, beside everything else ----

    /** A short question to her core. The answer comes on the main thread. A problem is shown by the window, then nothing comes back. */
    void ask(String command, JSONObject data, GenWindows.Then then) { ask(command, data, then, null); }
    /** The same; {@code failed} runs when it did not work, after the problem has been shown. */
    void ask(String command, JSONObject data, GenWindows.Then then, Runnable failed) {
        if (closed || !h.alive()) return;
        ASIDE.execute(() -> {
            JSONObject r; try { r = h.call(command, data); } catch (Exception | LinkageError e) { r = new JSONObject(); try { r.put("error", e instanceof IllegalStateException && e.getMessage() != null ? e.getMessage() : "Operation failed (" + e.getClass().getSimpleName() + ")."); } catch (JSONException ignored) {} }
            final JSONObject answer = r;
            main.post(() -> { if (closed || !h.alive()) return; String trouble = answer.optString("error"); if (!trouble.isEmpty()) { h.problem(trouble); if (failed != null) failed.run(); } else if (then != null) then.then(answer); });
        });
    }

    /** Her state is read soon; several wishes in a row become one. */
    void readSoon(long ms) { main.removeCallbacks(read); if (!closed) main.postDelayed(read, ms); }
    private void read() {
        if (closed || !h.alive()) return; if (reading) { again = true; return; } reading = true;
        final WorkRules.Now n = SelfWork.now(c); final boolean works = working();
        ASIDE.execute(() -> {
            JSONObject r = null;
            try {
                JSONObject q = new JSONObject().put("plugged", n.plugged).put("free_mb", n.freeMb).put("screen_on", n.screenOn).put("working", works); if (n.battery >= 0) q.put("battery", n.battery);
                if (!Float.isNaN(n.celsius)) q.put("celsius", Math.round(n.celsius * 10) / 10.0); r = h.call("mind", q);
            } catch (Exception | LinkageError ignored) {}
            final JSONObject m = r;
            main.post(() -> { reading = false; if (again) { again = false; readSoon(300); } if (closed || !h.alive() || m == null || m.has("error")) return; mind = m; h.feels(m); });
        });
    }

    // ---- the end ----

    /** Gen is locked: nothing of hers stays in memory, and she stops. */
    void forget() { stop(); main.removeCallbacks(look); main.removeCallbacks(read); mind = null; mail.clear(); line = ""; }
    /** The window is gone. */
    void close() { closed = true; forget(); }
}
