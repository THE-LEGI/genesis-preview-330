package org.genesis.preview;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.Gravity;
import android.widget.TextView;

/**
 * Update 71: a key that shows a cleanly drawn sign instead of a symbol character or an emoji, with or without a word beside it.
 * The pages keep writing "✕" or "📁 Files"; this key turns the first character into its drawn sign, so every page looks the same on every phone.
 */
final class GenKey extends TextView {
    private int sign;                 // the drawn sign plus one; 0 means plain text (no initialiser: the text is set while the view is still being built)
    private boolean alone;            // true when the key is only the sign
    private Paint paint; private Path path; private RectF box;

    GenKey(Context c) { super(c); }

    /** The sign that stands for a symbol, or -1. */
    static int signFor(String symbol) {
        switch (symbol) {
            case "✕": return GenIcon.CLOSE; case "←": return GenIcon.BACK; case "⋮": return GenIcon.MORE; case "⬇": return GenIcon.DOWNLOAD; case "▶": return GenIcon.PLAY; case "⏸": return GenIcon.PAUSE;
            case "📁": return GenIcon.FOLDER; case "📖": return GenIcon.READ; case "📤": return GenIcon.SHARE; case "ℹ️": return GenIcon.INFO; case "👁": return GenIcon.EYE; case "♪": return GenIcon.NOTE;
            default: return -1;
        }
    }

    @Override public void setText(CharSequence text, BufferType type) {
        String t = text == null ? "" : text.toString(); int space = t.indexOf(' '); String first = space < 0 ? t : t.substring(0, space); int found = signFor(first);
        if (found < 0) { sign = 0; alone = false; super.setText(text, type); return; }
        sign = found + 1; alone = space < 0; String rest = alone ? "" : t.substring(space).trim();
        if (getContentDescription() == null && !rest.isEmpty()) setContentDescription(rest);
        super.setText(alone ? "" : rest, type); room(); invalidate();
    }
    /** Update 78: Android hands a key its own text once more when it becomes a single line. The symbol has left that text by then, so the sign is kept here. Before this the keys of the gallery were empty circles. */
    @Override public void setSingleLine(boolean one) { int s = sign; boolean a = alone; super.setSingleLine(one); sign = s; alone = a; }
    /** Keeps room on the left for the sign when a word follows. */
    private void room() { if (sign > 0 && !alone) setCompoundDrawablePadding(0); }
    private float size() { return Math.min(getHeight() * 0.42f, getResources().getDisplayMetrics().density * 22f); }

    @Override public int getCompoundPaddingLeft() { return super.getCompoundPaddingLeft() + (sign > 0 && !alone ? Math.round(getResources().getDisplayMetrics().density * 26f) : 0); }

    /** Update 78: in a wide key with a word in the middle the sign stands beside its word and not alone at the edge. */
    private float beside() {
        if ((getGravity() & Gravity.HORIZONTAL_GRAVITY_MASK) != Gravity.CENTER_HORIZONTAL || getLayout() == null || getLayout().getLineCount() != 1) return 0f;
        return Math.max(0f, (getWidth() - getCompoundPaddingLeft() - getCompoundPaddingRight() - getLayout().getLineWidth(0)) / 2f);
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (sign <= 0) return;
        if (paint == null) { paint = new Paint(Paint.ANTI_ALIAS_FLAG); path = new Path(); box = new RectF(); }
        float s = size(); int colour = getCurrentTextColor();
        c.save();
        if (alone) c.translate(getScrollX() + (getWidth() - s) / 2f, getScrollY() + (getHeight() - s) / 2f);
        else c.translate(getScrollX() + super.getCompoundPaddingLeft() + beside(), getScrollY() + (getHeight() - s) / 2f);
        GenIcon.draw(c, sign - 1, colour, s, s, 0f, paint, path, box);
        c.restore();
    }
}
