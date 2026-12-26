package org.genesis.preview;

import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.ListView;
import android.widget.TextView;

/**
 * Update 52: one look for every small window of Gen. A dark rounded card with a violet edge, real buttons
 * (the main one filled, the others outlined) and list choices drawn as rows you can see are tappable.
 * Only the look changes: texts, order and behaviour of every window stay as they were.
 */
final class DialogStyle {
    static final int CARD = 0xFF17161D, EDGE = 0x80A991F7, ACCENT = 0xFFA991F7, TEXT = 0xFFF2F0F8, SOFT = 0xFFB9B5C6, ROW = 0xFF24222D, OFF = 0xFF3A3842;

    private DialogStyle() {}

    /** A builder whose windows get the Gen look. */
    static Builder builder(Context context) { return new Builder(context); }

    /** Update 78: remembers what its window is made of, so the window can move and ask in the right way. */
    static class Builder extends AlertDialog.Builder {
        private boolean list, words; private View body; private CharSequence yes; private android.content.DialogInterface.OnClickListener yesDoes; private boolean tap, still, unsure;
        Builder(Context context) { super(context); }
        @Override public AlertDialog.Builder setItems(CharSequence[] items, android.content.DialogInterface.OnClickListener l) { list = true; return super.setItems(Icons.lead(getContext(), items, Icons.MID), l); }
        @Override public AlertDialog.Builder setSingleChoiceItems(CharSequence[] items, int checked, android.content.DialogInterface.OnClickListener l) { list = true; return super.setSingleChoiceItems(Icons.lead(getContext(), items, Icons.MID), checked, l); }
        @Override public AlertDialog.Builder setMultiChoiceItems(CharSequence[] items, boolean[] checked, android.content.DialogInterface.OnMultiChoiceClickListener l) { list = true; return super.setMultiChoiceItems(Icons.lead(getContext(), items, Icons.MID), checked, l); }
        @Override public AlertDialog.Builder setMessage(CharSequence m) { words = m != null && m.length() > 0; return super.setMessage(m); }
        @Override public AlertDialog.Builder setView(View v) { body = v; return super.setView(framed(v)); }
        @Override public AlertDialog.Builder setPositiveButton(CharSequence t, android.content.DialogInterface.OnClickListener l) { yes = t; yesDoes = l; return super.setPositiveButton(t, l); }
        /** The main button reacts to a tap although its word sounds final (for example because another question follows). */
        Builder tap() { tap = true; return this; }
        /** Whether the final action works is only known afterwards: the button then does not claim it. */
        Builder unsure() { unsure = true; return this; }
        /** The window takes the place of the same window: nothing moves. */
        void still() { still = true; }
        /** True when it only offers a list of choices. */
        boolean menu() { return list && !words && body == null; }
        @Override public AlertDialog create() { return watch(super.create(), this); }
    }

    /** Update 78: a field never touches the edge of its window. */
    private static View framed(View v) {
        if (v == null) return null; final int side = Math.round(20 * v.getResources().getDisplayMetrics().density);
        if (v instanceof android.widget.EditText) {
            android.widget.LinearLayout box = new android.widget.LinearLayout(v.getContext()); box.setOrientation(android.widget.LinearLayout.VERTICAL); box.setPadding(side, 0, side, 0);
            android.widget.LinearLayout.LayoutParams p = new android.widget.LinearLayout.LayoutParams(-1, -2); p.setMargins(0, side / 2, 0, side / 4); box.addView(v, p); return box;
        }
        View in = v instanceof android.widget.ScrollView && ((ViewGroup) v).getChildCount() == 1 ? ((ViewGroup) v).getChildAt(0) : v;
        if (in instanceof android.widget.LinearLayout && in.getPaddingLeft() == 0 && in.getPaddingRight() == 0) for (int i = 0; i < ((ViewGroup) in).getChildCount(); i++) if (((ViewGroup) in).getChildAt(i) instanceof android.widget.EditText) { in.setPadding(side, in.getPaddingTop(), side, in.getPaddingBottom()); break; }
        return v;
    }

    /** Styles the window as soon as it is on screen (its buttons and list only exist from then on). */
    static AlertDialog watch(final AlertDialog dialog, final Builder made) {
        try {
            final Window w = dialog.getWindow(); if (w == null) return dialog; MADE.put(dialog, true); final Origin from = Origin.now(); Origin.watch(w); w.setWindowAnimations(R.style.Pop11);
            w.getDecorView().addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                private boolean placed;
                @Override public void onViewAttachedToWindow(View v) {
                    SHOWN.remove(dialog); SHOWN.add(dialog);
                    try { apply(dialog); } catch (RuntimeException ignored) {}
                    v.getViewTreeObserver().addOnGlobalLayoutListener(() -> { try { dress(v, CARD); } catch (RuntimeException ignored) {} });      // before the first picture, and again when something comes into the window
                    try { if (made != null) hold(dialog, made); } catch (RuntimeException ignored) {}
                    if (placed) return; placed = true;
                    try { if (made != null && made.still) w.setWindowAnimations(0); else Origin.grow(w, from, made != null && made.menu(), Math.round(FRAME * v.getResources().getDisplayMetrics().density)); } catch (RuntimeException ignored) {}
                }
                @Override public void onViewDetachedFromWindow(View v) { SHOWN.remove(dialog); }
            });
        } catch (RuntimeException ignored) {}
        return dialog;
    }
    /** Update 78: every window of this style that is on the screen, the newest last. Only used on the main thread. */
    private static final java.util.LinkedHashSet<AlertDialog> SHOWN = new java.util.LinkedHashSet<>();
    /** All that were made and still exist. One that was shown in this very moment is not on the screen yet, but it must close as well. */
    private static final java.util.Map<AlertDialog, Boolean> MADE = new java.util.WeakHashMap<>();
    /** Closes them all, the newest first. Called when Gen locks: also the small windows of the browser, the gallery, the music and the games must not stay above the locked screen. */
    static void closeOpen() {
        java.util.List<AlertDialog> all = new java.util.ArrayList<>(SHOWN); SHOWN.clear(); for (AlertDialog d : new java.util.ArrayList<>(MADE.keySet())) if (d.isShowing() && !all.contains(d)) all.add(d);
        for (int i = all.size() - 1; i >= 0; i--) try { all.get(i).dismiss(); } catch (RuntimeException ignored) {}
    }
    /** Transparent frame around the visible card, in dp. */
    private static final float FRAME = 14f;

    /** Main buttons that cannot be taken back: the word in both languages, what holding does, what stands there afterwards. */
    private static final String[][] FINAL = {
        {"Delete", "Löschen", "Hold to delete", "Zum Löschen halten", "Deleted", "Gelöscht"}, {"Remove", "Entfernen", "Hold to remove", "Zum Entfernen halten", "Removed", "Entfernt"},
        {"Clear", "Leeren", "Hold to clear", "Zum Leeren halten", "Cleared", "Geleert"}, {"Forget", "Vergessen", "Hold to forget", "Zum Vergessen halten", "Forgotten", "Vergessen"},
        {"Reset", "Zurücksetzen", "Hold to reset", "Zum Zurücksetzen halten", "Reset", "Zurückgesetzt"}, {"Revoke", "Widerrufen", "Hold to revoke", "Zum Widerrufen halten", "Revoked", "Widerrufen"},
        {"Disconnect", "Trennen", "Hold to disconnect", "Zum Trennen halten", "Disconnected", "Getrennt"}, {"Restore", "Wiederherstellen", "Hold to restore", "Zum Wiederherstellen halten", "", ""},
        {"Install anyway", "Trotzdem installieren", "Hold to install anyway", "Halten: trotzdem installieren", "", ""},
    };
    /** The words of a final action in the current language {hold, done}, or null when a tap is fine. */
    static String[] lasting(CharSequence word) {
        if (word == null) return null; String w = word.toString().trim();
        for (String[] f : FINAL) if (f[0].equalsIgnoreCase(w) || f[1].equalsIgnoreCase(w)) return new String[]{Lang.t(f[2], f[3]), Lang.t(f[4], f[5])};
        return null;
    }
    private static boolean asksPassphrase(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE) return false;   // the field is hidden when no passphrase is needed
        if (v instanceof android.widget.EditText) return ((android.widget.EditText) v).getTransformationMethod() instanceof android.text.method.PasswordTransformationMethod;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) if (asksPassphrase(((ViewGroup) v).getChildAt(i))) return true;
        return false;
    }
    /** Update 78, animation 2: what cannot be taken back wants to be held. The button of the window gives its place and its action to a HoldButton. */
    private static void hold(final AlertDialog dialog, final Builder made) {
        final String[] words = made.tap ? null : lasting(made.yes); final Button b = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (words == null || b == null || b.getVisibility() != View.VISIBLE || !(b.getParent() instanceof ViewGroup)) return;
        final ViewGroup bar = (ViewGroup) b.getParent(); final boolean sure = !made.unsure && !words[1].isEmpty() && !asksPassphrase(made.body);   // with a passphrase nobody knows yet whether it will happen
        HoldButton h = new HoldButton(dialog.getContext(), Motion.Look.DARK, words[0], sure ? words[1] : Lang.t("One moment…", "Moment…"), () -> {
            if (made.yesDoes != null) made.yesDoes.onClick(dialog, AlertDialog.BUTTON_POSITIVE);
            bar.postDelayed(() -> { try { dialog.dismiss(); } catch (RuntimeException ignored) {} }, 430);   // so the owner sees that it happened
        });
        h.asked().tick(sure).shape(4, 22); bar.addView(h, bar.indexOfChild(b) + 1, new android.widget.LinearLayout.LayoutParams(-2, -2)); b.setVisibility(View.GONE);
    }

    static void apply(AlertDialog dialog) {
        Window w = dialog.getWindow(); if (w == null) return;
        final float d = dialog.getContext().getResources().getDisplayMetrics().density;
        GradientDrawable card = new GradientDrawable(); card.setColor(CARD); card.setCornerRadius(22 * d); card.setStroke(Math.max(1, Math.round(1.5f * d)), EDGE);
        w.setBackgroundDrawable(new InsetDrawable(card, Math.round(FRAME * d)));
        int titleId = dialog.getContext().getResources().getIdentifier("alertTitle", "id", "android");
        View title = titleId == 0 ? null : dialog.findViewById(titleId);
        if (title instanceof TextView) { ((TextView) title).setTextColor(TEXT); ((TextView) title).setTypeface(android.graphics.Typeface.DEFAULT_BOLD); }
        View message = dialog.findViewById(android.R.id.message);
        if (message instanceof TextView) {
            TextView m = (TextView) message; m.setTextColor(TEXT); m.setLineSpacing(0f, 1.12f);
            // Update 56: written marks (# heading, **bold**, - point, ---) are shown as real formatting in every window.
            CharSequence shown = m.getText();
            if (!(shown instanceof android.text.Spanned) && RichText.marked(shown)) m.setText(RichText.of(shown.toString(), d));
        }
        button(dialog.getButton(AlertDialog.BUTTON_POSITIVE), true, d);
        button(dialog.getButton(AlertDialog.BUTTON_NEGATIVE), false, d);
        button(dialog.getButton(AlertDialog.BUTTON_NEUTRAL), false, d);
        keepButtonsVisible(dialog);
        final ListView list = dialog.getListView();
        if (list != null) {
            list.setDivider(new ColorDrawable(Color.TRANSPARENT)); list.setDividerHeight(0); list.setSelector(new ColorDrawable(Color.TRANSPARENT));
            list.setPadding(list.getPaddingLeft(), Math.round(4 * d), list.getPaddingRight(), Math.round(8 * d)); list.setClipToPadding(false);
            // Update 54: the rows are styled inside the adapter, so the window is measured with their real height
            // and shows every choice without scrolling when the screen has room.
            final android.widget.ListAdapter base = list.getAdapter();
            if (base != null && !(base instanceof Rows)) {
                int checked = list.getChoiceMode() == ListView.CHOICE_MODE_SINGLE ? list.getCheckedItemPosition() : -1;
                android.util.SparseBooleanArray many = list.getChoiceMode() == ListView.CHOICE_MODE_MULTIPLE ? list.getCheckedItemPositions() : null;
                if (many != null) many = many.clone();
                list.setAdapter(new Rows(base, d));
                if (checked >= 0) list.setItemChecked(checked, true);
                if (many != null) for (int i = 0; i < many.size(); i++) if (many.valueAt(i)) list.setItemChecked(many.keyAt(i), true);
                RowGlide.on(list, Motion.Look.DARK);
            }
        }
    }

    /**
     * Update 54: buttons are never hidden behind scrolling. When a window has much text and its buttons stand below
     * each other, Android only keeps the first button in view and makes the rest scroll. Here the button area asks
     * for its full height, so the text scrolls instead and every button stays visible.
     */
    private static void keepButtonsVisible(AlertDialog dialog) {
        Button any = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        if (any == null || any.getVisibility() != View.VISIBLE) any = dialog.getButton(AlertDialog.BUTTON_NEGATIVE);
        if (any == null || any.getVisibility() != View.VISIBLE) any = dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        if (any == null || !(any.getParent() instanceof ViewGroup)) return;
        final ViewGroup bar = (ViewGroup) any.getParent();
        if (!(bar.getParent() instanceof android.widget.ScrollView)) return;
        final android.widget.ScrollView panel = (android.widget.ScrollView) bar.getParent();
        final int[] asked = {0};
        bar.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int want = (b - t) + panel.getPaddingTop() + panel.getPaddingBottom();
            if (want <= 0 || want == asked[0]) return;
            asked[0] = want;
            panel.post(() -> { try { panel.setMinimumHeight(asked[0]); panel.requestLayout(); } catch (RuntimeException ignored) {} });
        });
    }

    /** Hands every row of a list through unchanged, only dressed as a tappable row. */
    private static final class Rows extends android.widget.BaseAdapter {
        final android.widget.ListAdapter base; final float d;
        Rows(android.widget.ListAdapter base, float d) { this.base = base; this.d = d; }
        @Override public int getCount() { return base.getCount(); }
        @Override public Object getItem(int position) { return base.getItem(position); }
        @Override public long getItemId(int position) { return base.getItemId(position); }
        @Override public boolean hasStableIds() { return base.hasStableIds(); }
        @Override public int getViewTypeCount() { return base.getViewTypeCount(); }
        @Override public int getItemViewType(int position) { return base.getItemViewType(position); }
        @Override public boolean isEnabled(int position) { return base.isEnabled(position); }
        @Override public boolean areAllItemsEnabled() { return base.areAllItemsEnabled(); }
        @Override public boolean isEmpty() { return base.isEmpty(); }
        @Override public void registerDataSetObserver(android.database.DataSetObserver o) { super.registerDataSetObserver(o); base.registerDataSetObserver(o); }
        @Override public void unregisterDataSetObserver(android.database.DataSetObserver o) { super.unregisterDataSetObserver(o); base.unregisterDataSetObserver(o); }
        @Override public View getView(int position, View convert, ViewGroup parent) {
            View v = base.getView(position, convert, parent);
            if (v != null) try { if (v != convert) row(v, d); dress(v, ROW); } catch (RuntimeException ignored) {}
            return v;
        }
    }

    /** A list choice as its own rounded row, so it reads as something to tap. */
    private static void row(View child, float d) {
        if (child == null) return;
        GradientDrawable normal = new GradientDrawable(); normal.setColor(ROW); normal.setCornerRadius(14 * d);
        GradientDrawable pressed = new GradientDrawable(); pressed.setColor(0xFF3B3650); pressed.setCornerRadius(14 * d); pressed.setStroke(Math.max(1, Math.round(d)), ACCENT);
        StateListDrawable states = new StateListDrawable(); states.addState(new int[]{android.R.attr.state_pressed}, pressed); states.addState(new int[0], normal);
        int side = Math.round(16 * d), gap = Math.round(4 * d);
        int left = child.getPaddingLeft(), right = child.getPaddingRight();
        child.setBackground(new InsetDrawable(states, side, gap, side, gap));
        child.setPadding(Math.max(left, side + Math.round(14 * d)), child.getPaddingTop(), Math.max(right, side + Math.round(14 * d)), child.getPaddingBottom());
        child.setMinimumHeight(Math.round(56 * d));
        if (child instanceof TextView) ((TextView) child).setTextColor(TEXT);
    }

    private static final int[] OFFLINE = {-android.R.attr.state_enabled}, CHOSEN = {android.R.attr.state_checked}, ACTIVE = {android.R.attr.state_focused};
    /** The signs of check boxes, choices and switches: violet when chosen, quiet when not. */
    private static final ColorStateList MARK = new ColorStateList(new int[][]{OFFLINE, CHOSEN, {}}, new int[]{0xFF6E6A7C, ACCENT, SOFT});
    /** Fields and controls that have their colours already. */
    private static final java.util.Map<View, Boolean> DRESSED = new java.util.WeakHashMap<>();
    /**
     * Update 78: windows are always dark, also when the app is light. What was made for a light page (words, fields, check boxes, sliders) gets the colours that can be read
     * here, also when it comes into the window later. Whatever brings its own ground, like a button, keeps its words as they are.
     */
    private static void dress(View v, int ground) {
        if (v == null || v instanceof PillTabs || v instanceof HoldButton || v instanceof ProgressButton || v instanceof SearchExpand) return;      // they bring their own ground
        final int own = ground(v.getBackground()); if (own != 0) ground = own;
        if (Ink.dark(ground)) {
            if (own == 0 && v instanceof TextView) words((TextView) v, ground);
            if (own == 0 && v instanceof android.widget.EditText) box((android.widget.EditText) v);
            if (DRESSED.put(v, true) == null) { if (v instanceof android.widget.EditText) cursor((android.widget.EditText) v); else if (v instanceof TextView || v instanceof android.widget.ProgressBar) marks(v); }
        }
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) dress(((ViewGroup) v).getChildAt(i), ground);
    }
    /** Words and hint in a colour that can be read. */
    private static void words(TextView t, int ground) {
        ColorStateList all = t.getTextColors(); int now = all.getColorForState(new int[]{android.R.attr.state_enabled}, all.getDefaultColor()), off = all.getColorForState(new int[0], now), good = Ink.on(ground, now);
        if (good != now || Ink.on(ground, off) != off) t.setTextColor(new ColorStateList(new int[][]{OFFLINE, {}}, new int[]{0xFF8A8796, good}));
        if (t.getHint() != null) { now = t.getHintTextColors().getDefaultColor(); good = Ink.on(ground, now); if (good != now) t.setHintTextColor(good); }
    }
    /** A field that only has the line of Android gets a ground of its own, with a violet edge while one writes in it. A field with a shape of its own keeps it. */
    private static void box(android.widget.EditText e) {
        android.graphics.drawable.Drawable b = e.getBackground(); while (b instanceof android.graphics.drawable.DrawableWrapper) b = ((android.graphics.drawable.DrawableWrapper) b).getDrawable();
        if (!(b instanceof StateListDrawable) && !(b instanceof android.graphics.drawable.NinePatchDrawable)) return;
        final float d = e.getResources().getDisplayMetrics().density; GradientDrawable calm = new GradientDrawable(), busy = new GradientDrawable();
        calm.setColor(ROW); calm.setCornerRadius(12 * d); busy.setColor(ROW); busy.setCornerRadius(12 * d); busy.setStroke(Math.max(1, Math.round(1.5f * d)), ACCENT);
        StateListDrawable states = new StateListDrawable(); states.addState(ACTIVE, busy); states.addState(new int[0], calm);
        e.setBackgroundTintList(null); e.setBackground(states); int side = Math.round(14 * d), high = Math.round(12 * d); e.setPadding(side, high, side, high); if (e.getMinLines() > 1) e.setGravity(android.view.Gravity.TOP | android.view.Gravity.START);
        if (e.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) { ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) e.getLayoutParams(); if (p.topMargin == 0 && p.bottomMargin == 0) { p.topMargin = p.bottomMargin = Math.round(4 * d); e.setLayoutParams(p); } }
    }
    /** The cursor, the handles beside chosen words and the light behind them. */
    private static void cursor(android.widget.EditText e) {
        e.setHighlightColor(0x66A991F7); if (android.os.Build.VERSION.SDK_INT < 29) return;
        e.setTextCursorDrawable(violet(e.getTextCursorDrawable())); e.setTextSelectHandle(violet(e.getTextSelectHandle())); e.setTextSelectHandleLeft(violet(e.getTextSelectHandleLeft())); e.setTextSelectHandleRight(violet(e.getTextSelectHandleRight()));
    }
    private static android.graphics.drawable.Drawable violet(android.graphics.drawable.Drawable sign) { if (sign == null) return null; sign = sign.mutate(); sign.setTint(ACCENT); return sign; }
    /** Check boxes, choices, switches, sliders and progress bars that nobody gave a colour. */
    private static void marks(View v) {
        if (v instanceof android.widget.CheckedTextView) { if (((TextView) v).getCompoundDrawableTintList() == null) ((TextView) v).setCompoundDrawableTintList(MARK); if (((android.widget.CheckedTextView) v).getCheckMarkTintList() == null) ((android.widget.CheckedTextView) v).setCheckMarkTintList(MARK); }
        if (v instanceof android.widget.CompoundButton && !(v instanceof SquashSwitch) && ((android.widget.CompoundButton) v).getButtonTintList() == null) ((android.widget.CompoundButton) v).setButtonTintList(MARK);
        if (v instanceof android.widget.Switch) { android.widget.Switch s = (android.widget.Switch) v; if (s.getThumbTintList() == null) s.setThumbTintList(MARK); if (s.getTrackTintList() == null) s.setTrackTintList(MARK); }
        if (v instanceof android.widget.AbsSeekBar && ((android.widget.AbsSeekBar) v).getThumbTintList() == null) ((android.widget.AbsSeekBar) v).setThumbTintList(ColorStateList.valueOf(ACCENT));
        if (!(v instanceof android.widget.ProgressBar)) return; android.widget.ProgressBar p = (android.widget.ProgressBar) v; ColorStateList violet = ColorStateList.valueOf(ACCENT);
        if (p.getProgressTintList() == null) { p.setProgressTintList(violet); p.setSecondaryProgressTintList(violet); p.setProgressBackgroundTintList(ColorStateList.valueOf(SOFT)); }          // Android draws the tracks at 30 % if (p.getIndeterminateTintList() == null) p.setIndeterminateTintList(violet);
    }
    /** The solid colour a background gives to what stands on it, or 0 when one looks through it. */
    private static int ground(android.graphics.drawable.Drawable b) {
        while (b instanceof android.graphics.drawable.DrawableWrapper) b = ((android.graphics.drawable.DrawableWrapper) b).getDrawable();
        int c = 0;
        if (b instanceof ColorDrawable) c = ((ColorDrawable) b).getColor();
        else if (b instanceof GradientDrawable) { ColorStateList one = ((GradientDrawable) b).getColor(); int[] more = one == null ? ((GradientDrawable) b).getColors() : null; c = one != null ? one.getDefaultColor() : more != null && more.length > 0 ? more[more.length / 2] : 0; }
        else if (b instanceof android.graphics.drawable.LayerDrawable) { android.graphics.drawable.LayerDrawable all = (android.graphics.drawable.LayerDrawable) b; for (int i = 0; i < all.getNumberOfLayers() && c == 0; i++) if (all.getId(i) != android.R.id.mask) c = ground(all.getDrawable(i)); }
        else if (b instanceof android.graphics.drawable.DrawableContainer && b.getCurrent() != b) c = ground(b.getCurrent());
        return (c >>> 24) > 0xE0 ? c | 0xFF000000 : 0;
    }

    /** The main button is filled, the others are outlined; both are plainly buttons. */
    private static void button(Button b, boolean main, float d) {
        if (b == null || b.getVisibility() != View.VISIBLE || b.getText() == null || b.getText().length() == 0) return;
        GradientDrawable on = new GradientDrawable(); on.setCornerRadius(22 * d);
        if (main) on.setColor(ACCENT); else { on.setColor(Color.TRANSPARENT); on.setStroke(Math.max(1, Math.round(1.5f * d)), ACCENT); }
        GradientDrawable down = new GradientDrawable(); down.setCornerRadius(22 * d); down.setColor(main ? 0xFFC9BAFF : 0xFF3B3650); if (!main) down.setStroke(Math.max(1, Math.round(1.5f * d)), ACCENT);
        GradientDrawable off = new GradientDrawable(); off.setCornerRadius(22 * d); if (main) off.setColor(OFF); else { off.setColor(Color.TRANSPARENT); off.setStroke(Math.max(1, Math.round(d)), OFF); }
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled}, off); states.addState(new int[]{android.R.attr.state_pressed}, down); states.addState(new int[0], on);
        int gap = Math.round(4 * d);
        b.setBackground(new InsetDrawable(states, gap, gap, gap, gap));
        b.setAllCaps(false); Icons.lead(b, Icons.MID); b.setTextSize(15); b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}}, new int[]{0xFF8A8796, main ? 0xFF15131C : ACCENT}));
        b.setMinHeight(Math.round(48 * d)); b.setMinimumHeight(Math.round(48 * d)); b.setMinWidth(Math.round(72 * d));
        b.setPadding(Math.round(18 * d), 0, Math.round(18 * d), 0);
    }
}
