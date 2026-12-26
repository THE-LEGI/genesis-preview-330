package org.genesis.preview;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.ActionMode;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.SearchEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.AbsListView;

/**
 * Update 78, animation 7: every window grows out of the thing that was tapped and goes back into it. A short menu
 * opened from a small button stands right next to that button. The place of the last touch is noted for each window
 * of Gen; only its position on the screen is kept, no content.
 */
final class Origin {
    /** A window that comes later than this after a touch was not opened by it and grows from its own middle. */
    private static final long RECENT = 9000;
    private static final Rect AT = new Rect(); private static float fingerX, fingerY; private static long when = -RECENT;
    private static final int[][] POP = {{R.style.Pop00, R.style.Pop10, R.style.Pop20}, {R.style.Pop01, R.style.Pop11, R.style.Pop21}, {R.style.Pop02, R.style.Pop12, R.style.Pop22}},
        PAGE = {{R.style.Page00, R.style.Page10, R.style.Page20}, {R.style.Page01, R.style.Page11, R.style.Page21}, {R.style.Page02, R.style.Page12, R.style.Page22}};

    /** The tapped thing on the screen (empty when nothing tappable was under the finger). */
    final Rect at; final float x, y;
    private Origin(Rect at, float x, float y) { this.at = at; this.x = x; this.y = y; }

    /** Where the owner has just tapped, or null when that is too long ago. */
    static Origin now() {
        if (SystemClock.uptimeMillis() - when > RECENT) return null;
        Rect r = new Rect(AT); return new Origin(r, r.isEmpty() ? fingerX : r.width() > r.height() * 4 ? fingerX : r.exactCenterX(), r.isEmpty() ? fingerY : r.exactCenterY());
    }
    /** Names the place by hand, for example the row a long press belongs to. */
    static void from(View v) {
        if (v == null || !v.isAttachedToWindow()) return; int[] p = new int[2]; v.getLocationOnScreen(p); AT.set(p[0], p[1], p[0] + v.getWidth(), p[1] + v.getHeight());
        if (SystemClock.uptimeMillis() - when > RECENT || !AT.contains((int) fingerX, (int) fingerY)) { fingerX = AT.exactCenterX(); fingerY = AT.exactCenterY(); }
        when = SystemClock.uptimeMillis();
    }
    /** Called with every touch of a window; only the first contact counts. */
    static void note(View root, MotionEvent e) {
        if (root == null || e.getActionMasked() != MotionEvent.ACTION_DOWN) return;
        try {
            fingerX = e.getRawX(); fingerY = e.getRawY(); when = SystemClock.uptimeMillis(); AT.setEmpty();
            View v = under(root, e.getX(), e.getY(), null);
            if (v != null) { int[] p = new int[2]; v.getLocationOnScreen(p); AT.set(p[0], p[1], p[0] + v.getWidth(), p[1] + v.getHeight()); }
        } catch (RuntimeException ignored) {}
    }
    /** The innermost tappable thing at this point. */
    private static View under(View v, float x, float y, View best) {
        if (v.isClickable() || v.isLongClickable() || v.getParent() instanceof AbsListView) best = v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = g.getChildCount() - 1; i >= 0; i--) {
                View c = g.getChildAt(i); if (c.getVisibility() != View.VISIBLE) continue;
                float cx = x + g.getScrollX() - c.getX(), cy = y + g.getScrollY() - c.getY();
                if (cx >= 0 && cy >= 0 && cx < c.getWidth() && cy < c.getHeight()) return under(c, cx, cy, best);
            }
        }
        return best;
    }

    /** Notes the touches of this window too. */
    static void watch(Window w) { if (w != null && w.getCallback() != null && !(w.getCallback() instanceof Taps)) w.setCallback(new Taps(w, w.getCallback())); }

    /** A window that fills the screen: it opens towards the owner from the tapped place. Call it before show(). */
    static void page(Dialog dialog) {
        try {
            Window w = dialog.getWindow(); if (w == null) return; watch(w);
            Origin o = now(); android.util.DisplayMetrics m = dialog.getContext().getResources().getDisplayMetrics();
            w.setWindowAnimations(o == null ? R.style.Page11 : PAGE[MotionMath.Place.third(o.y, m.heightPixels)][MotionMath.Place.third(o.x, m.widthPixels)]);
        } catch (RuntimeException ignored) {}
    }

    /**
     * A small window. Call it when it has just been attached: before it is first drawn it gets its place and its
     * growing point, then it springs up.
     * @param menu true when it only holds a list of choices, so it may stand next to its button
     * @param inset transparent frame around the visible card
     */
    static void grow(final Window w, final Origin from, final boolean menu, final int inset) {
        final View decor = w.getDecorView(); final float d = decor.getResources().getDisplayMetrics().density; final int screen = decor.getResources().getDisplayMetrics().widthPixels;
        final boolean calm = Motion.off(decor.getContext()), beside = menu && from != null && !from.at.isEmpty() && from.at.width() < screen * 0.45f && from.at.height() < 150 * d;
        if (beside) { WindowManager.LayoutParams lp = w.getAttributes(); lp.gravity = Gravity.TOP | Gravity.LEFT; lp.x = lp.y = 0; lp.width = Math.min(screen, Math.round(330 * d) + 2 * inset); w.setAttributes(lp); }
        final int[] tries = {0};
        decor.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
            @Override public boolean onPreDraw() {
                try {
                    int ww = decor.getWidth(), hh = decor.getHeight(); if (ww == 0 || hh == 0) return true;
                    int[] here = new int[2]; decor.getLocationOnScreen(here); MotionMath.Place p;
                    if (beside) {
                        Rect free = new Rect(); decor.getWindowVisibleDisplayFrame(free);
                        p = MotionMath.Place.menu(from.at.left, from.at.top, from.at.right, from.at.bottom, free.left, free.top, free.right, free.bottom, ww, hh, inset, Math.round(6 * d));
                        if ((Math.abs(p.x - here[0]) > 1 || Math.abs(p.y - here[1]) > 1) && tries[0]++ < 3) {
                            WindowManager.LayoutParams lp = w.getAttributes(); lp.x += p.x - here[0]; lp.y += p.y - here[1]; lp.windowAnimations = style(p, ww, hh); w.setAttributes(lp); return false;   // not seen yet: first to its place
                        }
                        p.x = here[0]; p.y = here[1];
                    } else {
                        p = MotionMath.Place.middle(here[0], here[1], from == null ? here[0] + ww / 2f : from.x, from == null ? here[1] + hh / 2f : from.y, ww, hh, inset);
                        if (w.getAttributes().windowAnimations != style(p, ww, hh)) w.setWindowAnimations(style(p, ww, hh));
                    }
                    decor.getViewTreeObserver().removeOnPreDrawListener(this);
                    if (!calm) {
                        Rect free = new Rect(); decor.getWindowVisibleDisplayFrame(free); float edge = 4 * d, over = Math.min(
                            MotionMath.Pop.room(p.x + inset, p.x + ww - inset, p.x + p.pivotX, free.left + edge, free.right - edge), MotionMath.Pop.room(p.y + inset, p.y + hh - inset, p.y + p.pivotY, free.top + edge, free.bottom - edge));
                        spring(decor, p.pivotX, p.pivotY, from == null ? 0.86f : MotionMath.Pop.startFor(ww / d, hh / d), over);
                    }
                } catch (RuntimeException e) { try { decor.getViewTreeObserver().removeOnPreDrawListener(this); } catch (RuntimeException ignored) {} rest(decor); }
                return true;
            }
        });
    }
    private static int style(MotionMath.Place p, int w, int h) { return POP[MotionMath.Place.third(p.pivotY, h)][MotionMath.Place.third(p.pivotX, w)]; }

    /** A window that waited behind another one comes back: only a short nod, it was there before. */
    static void again(AlertDialog dialog) {
        try { View v = dialog.getWindow() == null ? null : dialog.getWindow().getDecorView(); if (v != null && v.getWidth() > 0 && !Motion.off(v.getContext())) spring(v, v.getWidth() / 2f, v.getHeight() / 2f, 0.93f, 0f); } catch (RuntimeException ignored) {}
    }

    private static void spring(final View v, float px, float py, float start, float over) {
        final MotionMath.Pop pop = new MotionMath.Pop(start, over);
        v.setPivotX(px); v.setPivotY(py); v.setScaleX(start); v.setScaleY(start);
        // The content is drawn once and then only moved, so the text stays smooth while the window grows.
        v.setLayerType(View.LAYER_TYPE_HARDWARE, null);
        final Runnable end = () -> rest(v);
        final Motion.Loop loop = new Motion.Loop(v, s -> { boolean more = pop.step(s); v.setScaleX(pop.scale.at); v.setScaleY(pop.scale.at); if (!more) { v.removeCallbacks(end); rest(v); } return more; }, false);
        loop.start(); v.postDelayed(() -> { loop.stop(); end.run(); }, 1200);   // whatever happens: after this it stands at its full size
    }
    private static void rest(View v) { try { v.setScaleX(1f); v.setScaleY(1f); if (v.getLayerType() == View.LAYER_TYPE_HARDWARE) v.setLayerType(View.LAYER_TYPE_NONE, null); } catch (RuntimeException ignored) {} }

    /** A short menu next to a view, for screens that have no window builder of their own. */
    static void menu(Activity a, View beside, CharSequence[] names, final Runnable[] acts) {
        if (a == null || a.isFinishing() || a.isDestroyed()) return; from(beside);
        AlertDialog m = DialogStyle.builder(a).setItems(names, (d, i) -> { if (i >= 0 && i < acts.length && acts[i] != null) acts[i].run(); }).create(); m.setCanceledOnTouchOutside(true); m.show();
    }

    /** Hands everything through unchanged and only notes where a touch began. */
    private static final class Taps implements Window.Callback {
        private final Window window; private final Window.Callback to;
        Taps(Window window, Window.Callback to) { this.window = window; this.to = to; }
        @Override public boolean dispatchTouchEvent(MotionEvent e) { note(window.peekDecorView(), e); return to.dispatchTouchEvent(e); }
        @Override public boolean dispatchKeyEvent(KeyEvent e) { return to.dispatchKeyEvent(e); }
        @Override public boolean dispatchKeyShortcutEvent(KeyEvent e) { return to.dispatchKeyShortcutEvent(e); }
        @Override public boolean dispatchTrackballEvent(MotionEvent e) { return to.dispatchTrackballEvent(e); }
        @Override public boolean dispatchGenericMotionEvent(MotionEvent e) { return to.dispatchGenericMotionEvent(e); }
        @Override public boolean dispatchPopulateAccessibilityEvent(AccessibilityEvent e) { return to.dispatchPopulateAccessibilityEvent(e); }
        @Override public View onCreatePanelView(int id) { return to.onCreatePanelView(id); }
        @Override public boolean onCreatePanelMenu(int id, Menu m) { return to.onCreatePanelMenu(id, m); }
        @Override public boolean onPreparePanel(int id, View v, Menu m) { return to.onPreparePanel(id, v, m); }
        @Override public boolean onMenuOpened(int id, Menu m) { return to.onMenuOpened(id, m); }
        @Override public boolean onMenuItemSelected(int id, MenuItem i) { return to.onMenuItemSelected(id, i); }
        @Override public void onWindowAttributesChanged(WindowManager.LayoutParams lp) { to.onWindowAttributesChanged(lp); }
        @Override public void onContentChanged() { to.onContentChanged(); }
        @Override public void onWindowFocusChanged(boolean has) { to.onWindowFocusChanged(has); }
        @Override public void onAttachedToWindow() { to.onAttachedToWindow(); }
        @Override public void onDetachedFromWindow() { to.onDetachedFromWindow(); }
        @Override public void onPanelClosed(int id, Menu m) { to.onPanelClosed(id, m); }
        @Override public boolean onSearchRequested() { return to.onSearchRequested(); }
        @Override public boolean onSearchRequested(SearchEvent e) { return to.onSearchRequested(e); }
        @Override public ActionMode onWindowStartingActionMode(ActionMode.Callback c) { return to.onWindowStartingActionMode(c); }
        @Override public ActionMode onWindowStartingActionMode(ActionMode.Callback c, int type) { return to.onWindowStartingActionMode(c, type); }
        @Override public void onActionModeStarted(ActionMode m) { to.onActionModeStarted(m); }
        @Override public void onActionModeFinished(ActionMode m) { to.onActionModeFinished(m); }
        @Override public void onProvideKeyboardShortcuts(java.util.List<android.view.KeyboardShortcutGroup> data, Menu m, int id) { to.onProvideKeyboardShortcuts(data, m, id); }
        @Override public void onPointerCaptureChanged(boolean has) { if (android.os.Build.VERSION.SDK_INT >= 26) to.onPointerCaptureChanged(has); }
    }
}
