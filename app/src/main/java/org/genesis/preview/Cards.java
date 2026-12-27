package org.genesis.preview;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Update 78: one look for every page, list and card. Spaces, corners and text sizes stand only here.
 * Rows that follow each other become ONE surface with thin lines (see {@link #join}) instead of many small cards on black.
 */
final class Cards {
    private Cards() {}

    /** Spaces in dp: side of a page · between things that belong together · above a new group. */
    static final int SIDE = 16, GAP = 8, GROUP = 24;
    /** Corners in dp: tags and small pictures · fields and buttons · cards and lists · composer, windows and sheets. */
    static final int TINY = 8, SMALL = 12, CARD = 16, BIG = 28;
    /** Text in sp: page title · text to read and row titles · second lines and buttons · labels, the smallest text of all. */
    static final int TITLE = 24, READ = 16, DETAIL = 14, LABEL = 12;

    static int px(Context c, float dp) { return Math.round(dp * c.getResources().getDisplayMetrics().density); }
    static Typeface medium() { return Typeface.create("sans-serif-medium", Typeface.NORMAL); }

    /** A filled shape with round corners. */
    static GradientDrawable shape(Context c, int color, float corner) { GradientDrawable d = new GradientDrawable(); d.setColor(color); d.setCornerRadius(px(c, corner)); return d; }
    /** The same shape for something that can be tapped. */
    static Drawable touch(Context c, Motion.Look k, int color, float corner) { return new RippleDrawable(ColorStateList.valueOf(MotionMath.alpha(k.accent, 0.2f)), shape(c, color, corner), shape(c, 0xFFFFFFFF, corner)); }

    static TextView text(Context c, CharSequence text, int sp, int color) { TextView v = new TextView(c); v.setText(text); v.setTextSize(sp); v.setTextColor(color); return v; }
    /** The title of a page. */
    static TextView title(Context c, Motion.Look k, CharSequence text) { TextView v = text(c, text, TITLE, k.text); v.setTypeface(medium()); v.setPadding(0, px(c, GAP), 0, 0); return heading(v); }
    /** The title of a group. It is not in the accent colour, because that colour means "you can tap this". */
    static TextView group(Context c, Motion.Look k, CharSequence text) { TextView v = text(c, text, DETAIL, k.soft); v.setTypeface(medium()); v.setPadding(px(c, SIDE), px(c, GROUP), px(c, SIDE), px(c, GAP)); return heading(v); }
    /** TalkBack can jump from heading to heading, since Android 9. */
    private static TextView heading(TextView v) { if (Build.VERSION.SDK_INT >= 28) v.setAccessibilityHeading(true); return v; }

    /** For the end of a row that only tells something: no arrow, and no room taken (an empty View would take all there is). */
    static View none(Context c) { return new android.widget.Space(c); }

    /** One line of a list: sign, title, short explanation, and at the end an arrow, a value or a switch. */
    static final class Row extends LinearLayout {
        private final Motion.Look k; final TextView title, detail; /** The sign at the start, or null. */ final ImageView sign; private final LinearLayout words; private ImageView mark; private int marked; private CharSequence state = "";
        Row(Context c, Motion.Look k, int icon, CharSequence name, CharSequence more, View end) {
            super(c); this.k = k; setGravity(Gravity.CENTER_VERTICAL); setPadding(px(c, SIDE), px(c, SMALL), px(c, SIDE), px(c, SMALL)); setMinimumHeight(px(c, 64)); setBaselineAligned(false);
            View place = icon == 0 ? new View(c) : Icons.view(c, icon, k.soft, Icons.BIG); LayoutParams s = new LayoutParams(px(c, Icons.BIG), px(c, Icons.BIG)); s.setMarginEnd(px(c, SIDE)); addView(place, s);
            words = new LinearLayout(c); words.setOrientation(VERTICAL); addView(words, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
            sign = icon == 0 ? null : (ImageView) place; title = text(c, name, READ, k.text); words.addView(title);
            detail = text(c, "", DETAIL, k.soft); detail.setPadding(0, px(c, 2), 0, 0); words.addView(detail); say(more);
            LayoutParams e = new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT); e.setMarginStart(px(c, SMALL));
            if (end == null) end = mark = Icons.view(c, R.drawable.ic_caret_right, k.soft, Icons.SMALL); addView(end, e);
            ends(true, true);
        }
        /** Changes the second line in place; an empty one takes no room. TalkBack reads both lines as one. */
        void say(CharSequence more) {
            boolean none = more == null || more.length() == 0; int want = none ? GONE : VISIBLE;
            if (!TextUtils.equals(detail.getText(), none ? "" : more)) detail.setText(none ? "" : more);
            if (detail.getVisibility() != want) detail.setVisibility(want);
            describe();
        }
        /** Changes the first line in place. */
        void name(CharSequence name) { if (!TextUtils.equals(title.getText(), name)) title.setText(name); describe(); }
        private void describe() { CharSequence all = detail.getVisibility() == GONE ? title.getText() : TextUtils.concat(title.getText(), ". ", detail.getText()); setContentDescription(state.length() == 0 ? all : TextUtils.concat(all, ". ", state)); }
        /** For a long list that shall stand on one screen: less air above and below. Still high enough to tap. */
        Row tight() { setPadding(px(getContext(), SIDE), px(getContext(), 6), px(getContext(), SIDE), px(getContext(), 6)); setMinimumHeight(px(getContext(), 54)); return this; }
        /** Another sign at the end in place of the arrow, with its meaning for TalkBack. */
        void mark(int icon, int color, CharSequence means) {
            if (mark == null || marked == icon) return; marked = icon; state = means; mark.setImageDrawable(Icons.of(getContext(), icon, color, Icons.MID));
            ViewGroup.LayoutParams p = mark.getLayoutParams(); p.width = p.height = px(getContext(), Icons.MID); mark.setLayoutParams(p); describe();
        }
        /** Something that belongs to this row and stands below its words, for example a short choice. */
        void under(View v) { LayoutParams p = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT); p.topMargin = px(getContext(), GAP); words.addView(v, p); }
        /** Round corners only where the list begins and ends; a thin line, as far in as the words, above every other row. */
        void ends(boolean first, boolean last) {
            Context c = getContext(); float a = first ? px(c, CARD) : 0f, b = last ? px(c, CARD) : 0f; float[] round = {a, a, a, a, b, b, b, b};
            GradientDrawable sheet = new GradientDrawable(), mask = new GradientDrawable(); sheet.setColor(k.surface); sheet.setCornerRadii(round); mask.setColor(0xFFFFFFFF); mask.setCornerRadii(round); Drawable ground = sheet;
            if (!first) {
                LayerDrawable two = new LayerDrawable(new Drawable[]{sheet, new ColorDrawable(k.edge)}); two.setLayerHeight(1, Math.max(1, px(c, 1))); two.setLayerGravity(1, Gravity.TOP | Gravity.FILL_HORIZONTAL);
                two.setLayerInsetRelative(1, px(c, SIDE + Icons.BIG + SIDE), 0, 0, 0); ground = two;
            }
            setBackground(new RippleDrawable(ColorStateList.valueOf(MotionMath.alpha(k.accent, 0.2f)), ground, mask));
        }
    }
    /** Makes one list out of rows that follow each other. Call it when a page is complete, and again when a row was shown or hidden. */
    static void join(ViewGroup page) {
        Row before = null; boolean first = true;
        for (int i = 0; i <= page.getChildCount(); i++) {
            View v = i < page.getChildCount() ? page.getChildAt(i) : null; if (v != null && v.getVisibility() == View.GONE) continue;
            Row row = v instanceof Row ? (Row) v : null;
            if (before != null) { before.ends(first, row == null); first = false; }
            if (row == null) first = true; else if (row.getLayoutParams() instanceof ViewGroup.MarginLayoutParams) { ViewGroup.MarginLayoutParams p = (ViewGroup.MarginLayoutParams) row.getLayoutParams(); p.topMargin = p.bottomMargin = 0; row.setLayoutParams(p); }
            before = row;
        }
    }
}
