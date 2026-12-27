package org.genesis.preview;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Update 78: what the windows behind the pages Gen and Memory share: their parts, their spaces and the way something is deleted. */
class Windows {
    static final Motion.Look LOOK = Motion.Look.DARK;                         // the windows of Gen are dark in both looks
    final Activity a; private final GenWindows.Host host;
    Windows(GenWindows.Host host) { this.host = host; a = host.activity(); }

    /** A button of an open window that does something without closing it. */
    static void stays(AlertDialog d, int which, final Runnable act) { View b = d.getButton(which); if (b != null) b.setOnClickListener(v -> { Origin.from(v); act.run(); }); }
    /** The main button of a window with a field. The window stays until {@code act} closes it, and it does that only when her core has kept the words: what the owner typed is never lost. */
    static void saves(AlertDialog d, final Runnable act) { final View b = d.getButton(AlertDialog.BUTTON_POSITIVE); if (b != null) b.setOnClickListener(v -> { Origin.from(v); b.setClickable(false); act.run(); b.postDelayed(() -> b.setClickable(true), 1500); }); }
    /** A button of an open window that opens the next one. That one leads back here. */
    final void leads(final AlertDialog d, int which, final Runnable open) { stays(d, which, () -> host.from(d, open)); }

    /** A yes that only the owner can give. {@code password} is empty when none is needed. */
    interface Act { void with(String password); }

    final int px(float dp) { return Cards.px(a, dp); }
    static JSONObject data(Object... pairs) { return with(new JSONObject(), pairs); }
    static JSONObject with(JSONObject o, Object... pairs) { try { for (int i = 0; i + 1 < pairs.length; i += 2) o.put((String) pairs[i], pairs[i + 1]); } catch (JSONException e) { throw new IllegalStateException(e); } return o; }
    static JSONArray list(JSONObject o, String key) { JSONArray all = o == null ? null : o.optJSONArray(key); return all == null ? new JSONArray() : all; }
    static String close() { return Lang.t("Close", "Schließen"); }
    static String back() { return Lang.t("Back", "Zurück"); }
    static String cancel() { return Lang.t("Cancel", "Abbrechen"); }
    /** One line of a longer text. */
    static String brief(String s, int most) { s = s.replaceAll("\\s+", " ").trim(); return s.length() <= most ? s : s.substring(0, most).trim() + "…"; }

    final LinearLayout column() { LinearLayout l = new LinearLayout(a); l.setOrientation(LinearLayout.VERTICAL); l.setPadding(px(22), px(4), px(22), px(8)); return l; }
    final TextView text(CharSequence t, int size, int color) { TextView v = Cards.text(a, t, size, color); v.setLineSpacing(0f, 1.12f); v.setPadding(0, px(4), 0, px(4)); return v; }
    /** A longer text of hers or of the owner. Written marks become real formatting, and parts of it can be copied. */
    final TextView reading(String t) { TextView v = text(RichText.marked(t) ? RichText.of(t, a.getResources().getDisplayMetrics().density) : t, Cards.READ, LOOK.text); v.setTextIsSelectable(true); return v; }
    static View scroll(View v) { ScrollView s = new ScrollView(v.getContext()); s.addView(v); return s; }
    static String when(long t) { return new SimpleDateFormat(Lang.t("d MMM, HH:mm", "d. MMM, HH:mm"), Lang.german() ? Locale.GERMAN : Locale.ENGLISH).format(new Date(t * 1000)); }
    /** A day as her core writes it (2026-12-24 or 2026-12-24 18:05), the way people write it. This year needs no number. */
    static String day(String s) {
        if (s == null || s.length() < 10) return s == null ? "" : s;
        try {
            Date d = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).parse(s.substring(0, 10)); if (d == null) return s; Locale l = Lang.german() ? Locale.GERMAN : Locale.ENGLISH;
            boolean now = s.startsWith(new SimpleDateFormat("yyyy", Locale.ROOT).format(new Date())); return new SimpleDateFormat(now ? Lang.t("d MMM", "d. MMM") : Lang.t("d MMM yyyy", "d. MMM yyyy"), l).format(d);
        } catch (java.text.ParseException e) { return s; }
    }

    final EditText field(String hint, int lines) {
        EditText e = new EditText(a); e.setHint(hint); e.setTextSize(Cards.READ); e.setTextColor(LOOK.text); e.setHintTextColor(LOOK.soft); e.setBackground(Cards.shape(a, LOOK.raised, Cards.SMALL)); e.setPadding(px(14), px(12), px(14), px(12)); e.setGravity(Gravity.TOP | Gravity.START);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES); e.setMinLines(lines); e.setMaxLines(Math.max(lines, 8)); return e;
    }
    static LinearLayout.LayoutParams below(int top) { LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = top; return p; }
    /** Fields stand in this window, but the keyboard waits until the owner taps one. */
    static void quiet(AlertDialog d) { Window w = d.getWindow(); if (w != null) w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE | WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN); }
    /** The main button works only while the field holds at least so many letters and something else than {@code before}. */
    static void needs(AlertDialog d, final EditText e, final int least, final String before) {
        final View go = d.getButton(AlertDialog.BUTTON_POSITIVE); if (go == null) return;
        final Runnable look = () -> { String now = e.getText().toString().trim(); go.setEnabled(now.length() >= least && !now.equals(before.trim())); }; look.run();
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int i, int n, int k) {}
            @Override public void onTextChanged(CharSequence s, int i, int n, int k) {}
            @Override public void afterTextChanged(Editable s) { look.run(); }
        });
    }
    /** What cannot be taken back stands at the end of a window and wants to be held. The window closes when it has really happened; when it did not, the button is ready again. */
    final View last(final AlertDialog[] window, String hold, final Runnable act) {
        final HoldButton[] b = new HoldButton[1];
        b[0] = new HoldButton(a, LOOK, hold, Lang.t("One moment…", "Moment…"), () -> { act.run(); b[0].postDelayed(() -> { if (window[0] != null && window[0].isShowing()) b[0].again(); }, 2500); }).tick(false).shape(0, 22);
        LinearLayout.LayoutParams p = below(px(16)); p.bottomMargin = px(4); b[0].setLayoutParams(p); return b[0];
    }
    /** The windows made of rows that were opened and still exist. */
    private static final java.util.Set<Sheet> SHEETS = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    /** Something changed that an open window may show, for example when a longer job has ended. A covered window reads itself again when it comes back. */
    static void fresh() { for (Sheet s : new java.util.ArrayList<>(SHEETS)) if (s.known && s.dialog != null && s.dialog.isShowing()) s.read(); Rows.all(); }
    /** What reads a window made of rows, and gives it the answer with {@link Sheet#show}. */
    interface Reads { void read(Sheet sheet); }
    /** A window made of rows and words. Fill {@link #page}, then {@link #open} it. It reads itself again when the owner comes back to it, and nothing jumps then. */
    final class Sheet {
        final LinearLayout page = new LinearLayout(a); final Rows rows = new Rows(a, LOOK, () -> true); JSONObject now = new JSONObject(); AlertDialog dialog;
        private final SkeletonFrame frame = new SkeletonFrame(a, LOOK, SkeletonFrame.ROWS, 4); private final Reads reads; private boolean known;
        Sheet(Reads reads) { this.reads = reads; page.setOrientation(LinearLayout.VERTICAL); page.setPadding(px(6), 0, px(6), px(8)); }
        <V extends View> V add(V v) { page.addView(v, new LinearLayout.LayoutParams(-1, -2)); return v; }
        void group(String title) { add(Cards.group(a, LOOK, title)); }
        /** Words between the rows, true at this moment. Nothing to say takes no room. */
        TextView says(int size, int color, Rows.Says words) {
            final TextView t = text("", size, color); t.setPadding(px(16), px(6), px(16), px(6));
            rows.also(() -> { CharSequence s = words.says(); if (!android.text.TextUtils.equals(t.getText(), s)) t.setText(s); t.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE); }); return add(t);
        }
        /** The window closes by itself when the thing it is about is not there any more. */
        void lives(Rows.Is there) { rows.also(() -> { if (known && dialog != null && !there.is()) dialog.dismiss(); }); }
        /** Its state has been read. */
        void show(JSONObject state) { known = true; now = state; rows.refresh(); Cards.join(page); if (frame.loading()) frame.show(page); }
        void read() { reads.read(this); }
        AlertDialog open(AlertDialog.Builder b) {
            LinearLayout place = new LinearLayout(a) { private boolean hidden; @Override public void onVisibilityAggregated(boolean seen) { super.onVisibilityAggregated(seen); if (!seen) hidden = true; else if (hidden) { hidden = false; if (known) read(); } } };
            place.addView(frame, new LinearLayout.LayoutParams(-1, -2)); dialog = b.setView(scroll(place)).create(); SHEETS.add(this); dialog.show(); if (!known) read(); return dialog;
        }
    }
    final void copy(String text) { ClipboardManager m = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE); if (m != null) m.setPrimaryClip(ClipData.newPlainText("Gen", text)); }
}
