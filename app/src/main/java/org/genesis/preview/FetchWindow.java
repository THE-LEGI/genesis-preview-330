package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Typeface;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Update 78, animation 6: the window in which something is fetched from a website: a file, the sound of a video, a
 * sharper picture. The button that starts it becomes its own progress bar and then the next useful step. The window
 * knows nothing about the network; whoever uses it tells it only what is really known.
 */
@SuppressLint("SetTextI18n")
final class FetchWindow {
    private static final Motion.Look LOOK = CreateStudio.WINDOW;
    private final Activity a; private final float d;
    private final AlertDialog dialog; private final LinearLayout box; private final TextView state, text; private final ProgressButton go;
    private final Runnable aside; private Button left, extra; private View second;
    private Runnable stop, gone; private boolean open, runs, asked;

    /** @param what  the name of the file  @param from  the website it comes from  @param small  its small picture, or null
     *  @param other  the word of a second choice beside "Cancel" (null: none)  @param aside  what that choice does; the window is closed before */
    FetchWindow(Activity activity, String title, String what, String from, Bitmap small, String other, Runnable aside) {
        a = activity; this.aside = aside; DisplayMetrics m = a.getResources().getDisplayMetrics(); d = m.density;
        box = CreateStudio.free(new LinearLayout(a)); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(px(24), px(10), px(24), px(4)); box.setMinimumWidth(Math.min(m.widthPixels, px(480)));
        LinearLayout head = new LinearLayout(a); head.setGravity(Gravity.CENTER_VERTICAL);
        if (small != null) {
            CreateStudio.Place picture = new CreateStudio.Place(a, 1f, 0, px(12)); picture.setImageBitmap(small); picture.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(px(56), -2); p.rightMargin = px(14); head.addView(picture, p);
        }
        LinearLayout words = new LinearLayout(a); words.setOrientation(LinearLayout.VERTICAL);
        TextView name = words(15, LOOK.text); name.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); name.setSingleLine(true); name.setEllipsize(TextUtils.TruncateAt.MIDDLE); name.setText(what); words.addView(name);
        state = words(13, LOOK.soft); state.setSingleLine(true); state.setEllipsize(TextUtils.TruncateAt.MIDDLE); state.setPadding(0, px(2), 0, 0); state.setText(from); words.addView(state);
        head.addView(words, new LinearLayout.LayoutParams(0, -2, 1)); box.addView(head);
        text = words(14, LOOK.soft); text.setLineSpacing(px(2), 1f); text.setPadding(0, px(12), 0, 0); text.setVisibility(View.GONE); box.addView(text);
        go = new ProgressButton(a, LOOK, "", true); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = px(10); box.addView(go, p);
        AlertDialog.Builder b = DialogStyle.builder(a); if (other != null) b.setNeutralButton(other, null);
        dialog = b.setTitle(title).setView(box).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).create();
    }
    private int px(float dp) { return Math.round(dp * d); }
    private TextView words(int size, int color) { TextView t = new TextView(a); t.setTextSize(size); t.setTextColor(color); return t; }

    void show() {
        Viewer.track(dialog, true); dialog.setOnDismissListener(x -> { open = false; Viewer.track(dialog, false); if (gone != null) gone.run(); });
        open = true; dialog.show();
        left = dialog.getButton(AlertDialog.BUTTON_NEGATIVE); extra = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        left.setOnClickListener(v -> { if (!runs || stop == null) { close(); return; } left.setEnabled(false); say(state, Lang.t("Stopping…", "Stoppe…")); stop.run(); });
        if (extra != null && aside != null) extra.setOnClickListener(v -> { close(); aside.run(); });
    }
    boolean open() { return open; }
    void close() { if (open) dialog.dismiss(); }
    /** Runs when the window is closed, whoever closed it. */
    void gone(Runnable r) { gone = r; }
    private static void say(TextView v, String t) { if (!TextUtils.equals(v.getText(), t)) v.setText(t); }
    private void explain(String t, int color) { text.setTextColor(color); say(text, t == null ? "" : t); text.setVisibility(t == null || t.isEmpty() ? View.GONE : View.VISIBLE); }

    /** First the question: what will happen, and the button that does it. */
    void ask(String title, String words, String label, Runnable does) {
        rest(title, Lang.t("Cancel", "Abbrechen")); explain(words, LOOK.soft); asked = true; next(does);
        if (go.running()) go.back(label); else go.setText(label);
    }
    /** The button becomes the bar. An explanation that stands above it stays, so nothing jumps under the finger.
     *  @param stop  what "Stop" does; null when the work goes on without this window, which "leave" then says */
    void run(String title, String state, Runnable stop, String leave) {
        runs = true; this.stop = stop; dialog.setTitle(title); say(this.state, state); dialog.setCancelable(stop == null); go.setVisibility(View.VISIBLE); go.start(); awake(true);
        if (!asked) explain(null, LOOK.soft);
        if (left != null) { left.setEnabled(true); left.setText(stop != null ? Lang.t("Stop", "Stoppen") : leave); } if (extra != null) extra.setVisibility(View.GONE);
    }
    /** @param part  0..1, or below 0 while nobody knows how much there is  @param note  the real numbers under the bar  @param state  the line under the name, null to leave it */
    void progress(float part, String note, String state) { if (!runs) return; go.progress(part); go.note(note); if (state != null && left != null && left.isEnabled()) say(this.state, state); }
    /** The line under the name. */
    void state(String t) { say(state, t); }
    /** The explanation above the bar while something runs; null takes it away. */
    void words(String t) { explain(t, LOOK.soft); asked = t != null; }
    /** For work that goes on without this window: the way to stop it, below the bar. What would be lost wants to be held (done: what is true then); what can go on later needs only a tap (done null). A null label takes it away. */
    void second(String label, String done, Runnable act) {
        if (second != null) { box.removeView(second); second = null; } if (label == null) return;
        if (done != null) second = new HoldButton(a, LOOK, label, done, act::run).icon(false).tick(false);
        else { Button b = new Button(a, null, android.R.attr.borderlessButtonStyle); b.setAllCaps(false); b.setText(label); b.setTextSize(14); b.setTextColor(LOOK.accent); b.setMinHeight(px(48)); b.setMinimumHeight(px(48)); b.setOnClickListener(v -> { b.setEnabled(false); act.run(); }); second = b; }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = px(6); box.addView(second, p);
    }
    /** It is done: the bar fills and becomes the next step. Without one the button only closes the window. */
    void done(String title, String state, String label, Runnable does) {
        boolean ran = runs; rest(title, Lang.t("Close", "Schließen")); say(this.state, state); this.state.setTextColor(LOOK.text); if (!asked) explain(null, LOOK.soft);
        String word = label == null ? "OK" : label; if (label == null && left != null) left.setVisibility(View.GONE);
        if (ran) { go.note(null); go.finish(word, null); } else go.setText(word); next(label == null ? null : does);
    }
    /** It did not work: why, and what can be done now (label null: nothing). */
    void failed(String title, String state, String why, String label, Runnable does) { ended(title, state, why, LOOK.dangerText, label, does); }
    /** The owner has stopped it. */
    void stopped(String title, String state, String what, String label, Runnable does) { ended(title, state, what, LOOK.soft, label, does); }
    private void ended(String title, String state, String words, int color, String label, Runnable does) {
        rest(title, Lang.t("Close", "Schließen")); say(this.state, state); explain(words, color); asked = false; go.setVisibility(label == null ? View.GONE : View.VISIBLE); if (label != null) { go.back(label); next(does); }
        text.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    }

    private void next(Runnable does) { go.setOnClickListener(v -> { if (does == null) close(); else does.run(); }); }
    private void rest(String title, String word) {
        runs = false; stop = null; dialog.setTitle(title); dialog.setCancelable(true); state.setTextColor(LOOK.soft); second(null, null, null); awake(false);
        if (left != null) { left.setEnabled(true); left.setText(word); }
    }
    /** The screen stays on only while something is fetched. */
    private void awake(boolean on) { Window w = dialog.getWindow(); if (w == null) return; if (on) w.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); else w.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON); }
}
