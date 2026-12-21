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
        if (message instanceof TextView) { ((TextView) message).setTextColor(TEXT); ((TextView) message).setLineSpacing(0f, 1.12f); }
        button(dialog.getButton(AlertDialog.BUTTON_POSITIVE), true, d);
        button(dialog.getButton(AlertDialog.BUTTON_NEGATIVE), false, d);
        button(dialog.getButton(AlertDialog.BUTTON_NEUTRAL), false, d);
        final ListView list = dialog.getListView();
        if (list != null) {
            list.setDivider(new ColorDrawable(Color.TRANSPARENT)); list.setDividerHeight(0); list.setSelector(new ColorDrawable(Color.TRANSPARENT));
            list.setPadding(list.getPaddingLeft(), Math.round(4 * d), list.getPaddingRight(), Math.round(8 * d)); list.setClipToPadding(false);
            list.setOnHierarchyChangeListener(new ViewGroup.OnHierarchyChangeListener() {
                @Override public void onChildViewAdded(View parent, View child) { row(child, d); }
                @Override public void onChildViewRemoved(View parent, View child) {}
            });
            for (int i = 0; i < list.getChildCount(); i++) row(list.getChildAt(i), d);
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
