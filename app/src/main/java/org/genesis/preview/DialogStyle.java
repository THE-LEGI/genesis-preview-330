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
    static AlertDialog.Builder builder(Context context) {
        return new AlertDialog.Builder(context) { @Override public AlertDialog create() { return watch(super.create()); } };
    }

    /** Styles the window as soon as it is on screen (its buttons and list only exist from then on). */
    static AlertDialog watch(final AlertDialog dialog) {
        try {
            Window w = dialog.getWindow(); if (w == null) return dialog;
            w.getDecorView().addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View v) { try { apply(dialog); } catch (RuntimeException ignored) {} }
                @Override public void onViewDetachedFromWindow(View v) {}
            });
        } catch (RuntimeException ignored) {}
        return dialog;
    }

    static void apply(AlertDialog dialog) {
        Window w = dialog.getWindow(); if (w == null) return;
        final float d = dialog.getContext().getResources().getDisplayMetrics().density;
        GradientDrawable card = new GradientDrawable(); card.setColor(CARD); card.setCornerRadius(22 * d); card.setStroke(Math.max(1, Math.round(1.5f * d)), EDGE);
        w.setBackgroundDrawable(new InsetDrawable(card, Math.round(14 * d)));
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
            if (v != null && v != convert) try { row(v, d); } catch (RuntimeException ignored) {}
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
        b.setAllCaps(false); b.setTextSize(15); b.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        b.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled}, {}}, new int[]{0xFF8A8796, main ? 0xFF15131C : ACCENT}));
        b.setMinHeight(Math.round(48 * d)); b.setMinimumHeight(Math.round(48 * d)); b.setMinWidth(Math.round(72 * d));
        b.setPadding(Math.round(18 * d), 0, Math.round(18 * d), 0);
    }
}
