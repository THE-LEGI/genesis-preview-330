package org.genesis.preview;

import android.content.Context;
import android.graphics.drawable.ColorDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.LinearLayout;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Update 78: rows that know their own state. A page or a window is built once; {@link #refresh} then reads every state
 * again in place. So nothing jumps after a tap, and a switch glides to where things really stand: while the owner still
 * has to confirm something it stays where it is, and when something could not be changed it goes back.
 */
final class Rows {
    interface Says { CharSequence says(); }
    interface Is { boolean is(); }
    interface Flip { void flip(boolean on); }
    interface Number { int number(); }

    /** Every page and window that still exists, so a change made in one place shows in all of them. */
    private static final List<WeakReference<Rows>> ALL = new ArrayList<>();

    private final Context c; private final Motion.Look look; private final Is open;
    private final List<Runnable> live = new ArrayList<>(); private final Set<ViewGroup> moved = new LinkedHashSet<>();

    /** @param open may something be tapped right now? */
    Rows(Context c, Motion.Look look, Is open) { this.c = c; this.look = look; this.open = open; ALL.add(new WeakReference<>(this)); }

    /** A row that opens something. {@code more} may be null. */
    Cards.Row tap(int icon, CharSequence title, Says more, Runnable go) {
        Cards.Row r = row(icon, title, more, null); r.setOnClickListener(v -> act(v, go)); return r;
    }
    /** The first line of this row changes too. */
    void name(final Cards.Row r, final Says name) { Runnable now = () -> r.name(name.says()); live.add(now); now.run(); }
    /** A row that only tells something. */
    Cards.Row tell(int icon, CharSequence title, Says more) { Cards.Row r = row(icon, title, more, Cards.none(c)); r.setClickable(false); r.setBackground(null); r.ends(true, true); return r; }

    /** A row with a switch. A tap anywhere on it turns it on or off. */
    Cards.Row flip(int icon, CharSequence title, Says more, Is now, Flip flip) { return flip(icon, title, more, now, flip, null); }
    /** The same with two places to tap: the words open {@code details}, only the switch itself turns something on or off. */
    Cards.Row flip(int icon, CharSequence title, Says more, final Is now, final Flip flip, final Runnable details) {
        final SquashSwitch s = new SquashSwitch(c, look); s.setChecked(now.is()); s.setClickable(false); s.setFocusable(false); s.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        final View target, end;
        if (details == null) end = s;
        else {
            LinearLayout box = new LinearLayout(c); box.setGravity(Gravity.CENTER_VERTICAL); box.setMinimumHeight(Cards.px(c, 48));
            View line = new View(c); line.setBackground(new ColorDrawable(look.edge)); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Math.max(1, Cards.px(c, 1)), Cards.px(c, 32)); lp.setMarginEnd(Cards.px(c, Cards.SMALL));
            box.addView(line, lp); box.addView(s); box.setClickable(true); box.setFocusable(true); end = box;
        }
        final Cards.Row r = row(icon, title, more, end); target = details == null ? r : end;
        View.OnClickListener turn = v -> { if (!open.is()) return; Origin.from(v); boolean before = now.is(); flip.flip(!before); all(); if (now.is() != before) Motion.toggleTick(v, now.is()); };
        target.setOnClickListener(turn); if (details != null) { r.setOnClickListener(v -> act(v, details)); target.setContentDescription(title); }
        target.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) { super.onInitializeAccessibilityNodeInfo(host, info); info.setClassName("android.widget.Switch"); info.setCheckable(true); info.setChecked(now.is()); }
        });
        final Runnable state = () -> { boolean is = now.is(); if (s.isChecked() != is) s.setChecked(is); if (Build.VERSION.SDK_INT >= 30) target.setStateDescription(is ? Lang.t("On", "An") : Lang.t("Off", "Aus")); };
        live.add(state); state.run(); return r;
    }

    /** A row with a short choice below its words. */
    Cards.Row pick(int icon, CharSequence title, Says more, String[] names, final Number now, final PillTabs.Pick pick) {
        final PillTabs[] tabs = new PillTabs[1];
        tabs[0] = new PillTabs(c, look, names, now.number(), i -> { if (open.is()) pick.pick(i); all(); if (now.number() != i) tabs[0].select(now.number()); });
        Cards.Row r = row(icon, title, more, Cards.none(c)); r.setClickable(false); r.setFocusable(false); r.under(tabs[0]);
        live.add(() -> { if (tabs[0].selected() != now.number()) tabs[0].select(now.number()); }); return r;
    }

    /** Shows a view only while something is true. */
    <V extends View> V when(final V v, final Is shown) {
        Runnable look = () -> { int want = shown.is() ? View.VISIBLE : View.GONE; if (v.getVisibility() == want) return; v.setVisibility(want); if (v.getParent() instanceof ViewGroup) moved.add((ViewGroup) v.getParent()); };
        live.add(look); look.run(); return v;
    }
    /** Anything else that shall be read again with the rows. */
    void also(Runnable r) { live.add(r); }

    private Cards.Row row(int icon, CharSequence title, final Says more, View end) {
        final Cards.Row r = new Cards.Row(c, look, icon, title, more == null ? "" : more.says(), end);
        r.setClickable(true); r.setFocusable(true); r.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        if (more != null) live.add(() -> r.say(more.says())); return r;
    }
    private void act(View v, Runnable go) { if (!open.is()) return; Origin.from(v); go.run(); }

    /** Reads every state again. One that cannot be read right now keeps its old picture. */
    void refresh() {
        for (Runnable r : new ArrayList<>(live)) try { r.run(); } catch (RuntimeException ignored) {}
        for (ViewGroup g : moved) Cards.join(g); moved.clear();
    }
    /** The same for every page and window that is open. Main thread only. */
    static void all() {
        for (int i = ALL.size() - 1; i >= 0; i--) { Rows r = ALL.get(i).get(); if (r == null) ALL.remove(i); else r.refresh(); }
    }
}
