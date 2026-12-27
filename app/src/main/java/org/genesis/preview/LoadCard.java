package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.function.Consumer;

/**
 * Update 78: one model that can be loaded: what it is good for, and the one thing that can be done with it right now. The button turns into the
 * progress of the load, which also goes on when the window is closed, and grows back into what can be done next. Something that was stopped goes on
 * where it was. Removing wants to be held.
 */
@SuppressLint("ViewConstructor")
final class LoadCard extends LinearLayout {
    /** What a card stands for. It is asked again after every change. */
    abstract static class Thing {
        /** Its name in {@link Loads}, or "" when it came from the owner and cannot be loaded. */
        final String id, name;
        Thing(String id, String name) { this.id = id; this.name = name; }
        /** What it is good for, in one or two sentences. */
        abstract String about();
        /** The small line: size, licence. */
        abstract String facts();
        abstract boolean here();
        /** So many bytes are still missing. */
        long missing() { return 0; }
        boolean begun() { return false; }
        /** Why this phone cannot use it, or "". */
        String hurdle() { return ""; }
        /** A short mark beside the name, for example "Fits best"; "" = none. */
        String mark() { return ""; }
        /** Loading it is what this window recommends; the others stand back. */
        boolean main() { return true; }
        /** The owner wants it. {@code go} begins to load, maybe after a question, and hears whether mobile data may be used for it. */
        void wanted(Consumer<Boolean> go) { go.accept(false); }
        /** Takes it away. {@code done} gets "" when it is gone, otherwise the reason why it is not. */
        abstract void drop(Consumer<String> done);
        /** Taking it away takes a moment, or the owner is asked for the passphrase first. */
        boolean slow() { return false; }
        /** What can be done with it now that it is there; null = nothing to open. */
        String next() { return null; }
        void open() {}
    }

    private final Activity a; private final Motion.Look k; final Thing thing; private final TextView mark, about, facts, says, stop, costs; private final ProgressButton load; private final HoldButton remove; private boolean loaded, stopped;

    LoadCard(Activity a, Motion.Look look, Thing t) {
        super(a); this.a = a; k = look; thing = t; setOrientation(VERTICAL); setPadding(px(Cards.SIDE), px(14), px(Cards.SIDE), px(12)); android.graphics.drawable.GradientDrawable ground = Cards.shape(a, k.surface, Cards.CARD); ground.setStroke(px(1), k.edge); setBackground(ground);
        LayoutParams own = new LayoutParams(-1, -2); own.topMargin = own.bottomMargin = px(4); setLayoutParams(own);
        LinearLayout head = new LinearLayout(a); head.setGravity(Gravity.CENTER_VERTICAL); TextView title = Cards.text(a, t.name, Cards.READ, k.text); title.setTypeface(Cards.medium()); head.addView(title, new LayoutParams(0, -2, 1f));
        mark = Cards.text(a, "", Cards.LABEL, k.accent); mark.setTypeface(Cards.medium()); mark.setPadding(px(10), px(4), px(10), px(4)); mark.setBackground(Cards.shape(a, MotionMath.alpha(k.accent, 0.16f), 12)); LayoutParams mp = new LayoutParams(-2, -2); mp.setMarginStart(px(8)); head.addView(mark, mp); addView(head);
        about = words(Cards.DETAIL, k.soft); facts = words(Cards.LABEL, k.soft); load = new ProgressButton(a, k, "", true); addView(load, below(6));
        LinearLayout keys = new LinearLayout(a); stop = key(Lang.t("Stop", "Stoppen"), () -> { stopped = true; Loads.stop(thing.id); }); costs = key(Lang.t("Mobile data too", "Auch mobile Daten"), () -> Loads.begin(this.a, thing.id, true));
        keys.addView(stop, new LayoutParams(0, -2, 1f)); LayoutParams cp = new LayoutParams(0, -2, 1f); cp.setMarginStart(px(8)); keys.addView(costs, cp); addView(keys, below(2));
        says = words(Cards.DETAIL, k.accent); says.setVisibility(GONE);
        remove = new HoldButton(a, k, Lang.t("Hold to remove", "Zum Entfernen halten"), t.slow() ? Lang.t("One moment…", "Einen Moment…") : Lang.t("Removed", "Entfernt"), this::drop).tick(!t.slow()).shape(0, 22); addView(remove, below(8)); update();
    }
    private int px(float dp) { return Cards.px(a, dp); }
    private TextView key(String word, Runnable act) {
        TextView t = Cards.text(a, word, Cards.DETAIL, k.text); t.setTypeface(Cards.medium()); t.setGravity(Gravity.CENTER); t.setMinHeight(px(48)); t.setBackground(Cards.touch(a, k, k.raised, 24)); t.setFocusable(true);
        t.setOnClickListener(v -> { Origin.from(v); act.run(); update(); }); return t;
    }
    private LayoutParams below(int top) { LayoutParams p = new LayoutParams(-1, -2); p.topMargin = px(top); return p; }
    private TextView words(int size, int color) { TextView t = Cards.text(a, "", size, color); t.setLineSpacing(0f, 1.12f); addView(t, below(4)); return t; }
    private static void say(TextView t, String words) { if (!words.contentEquals(t.getText())) t.setText(words); int want = words.isEmpty() ? GONE : VISIBLE; if (t.getVisibility() != want) t.setVisibility(want); }

    /** Looks again at how things stand. */
    void update() {
        boolean here = thing.here(); String hurdle = here ? "" : thing.hurdle(); StudioJobs.Job j = here || thing.id.isEmpty() ? null : Loads.now(thing.id);
        say(mark, thing.mark()); say(about, thing.about()); say(facts, thing.facts()); if (!hurdle.isEmpty()) say(says, hurdle);
        show(remove, here || remove.confirmed()); show(stop, j != null && !j.cancel.get()); show(costs, j != null && !j.cancel.get() && Loads.waits(a, j));
        if (j != null) {
            boolean ends = j.cancel.get(), waits = j.state == StudioJobs.State.QUEUED; show(load, true); load.start(); load.note(ends ? Lang.t("Stopping…", "Stoppe…") : waits ? Lang.t("Waiting…", "Wartet…") : j.stage); load.progress(ends || waits ? -1f : j.progress); loaded = true; return;
        }
        if (here) {
            if (load.running() && thing.next() != null) load.calm(false).finish(thing.next(), v -> thing.open()); else if (!loaded || thing.next() == null) show(load, false);
            return;
        }
        show(load, hurdle.isEmpty() && !thing.id.isEmpty()); load.calm(!thing.main()); String label = (thing.begun() ? Lang.t("Go on loading · ", "Weiterladen · ") : Lang.t("Load · ", "Laden · ")) + Lang.size(thing.missing());
        if (load.running()) { load.setOnClickListener(this::start); load.back(label); fault(); } else load.reset(label, this::start);
    }
    private static void show(View v, boolean on) { int want = on ? VISIBLE : GONE; if (v.getVisibility() != want) v.setVisibility(want); }
    private void start(View v) {
        Origin.from(v); say(says, ""); stopped = false;
        thing.wanted(mobile -> { if (Loads.begin(a, thing.id, mobile) == null) say(says, Lang.t("Too much is waiting already. Let something finish first.", "Es wartet schon zu viel. Lass erst etwas fertig werden.")); update(); });
    }
    /** Why it stopped by itself. */
    private void fault() { StudioJobs.Job last = stopped ? null : Loads.last(thing.id); if (last != null && last.state == StudioJobs.State.FAILED && !last.error.isEmpty()) say(says, last.error); }
    private void drop() {
        final boolean[] told = {false}; postDelayed(() -> { if (!told[0]) remove.again(); }, 2500);          // the owner may have closed the question for the passphrase
        thing.drop(why -> {
            told[0] = true;
            if (!why.isEmpty() || thing.here()) { remove.post(remove::again); say(says, why.isEmpty() ? Lang.t("Removing did not work.", "Das Entfernen hat nicht geklappt.") : why); return; }
            loaded = false; postDelayed(() -> { remove.again(); say(says, ""); Rows.all(); update(); }, 900);
        });
    }
}
