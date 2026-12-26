package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Update 78: the card above every page: her living face and, in words, what she does. It is the only place with a living
 * face. On her own page it grows, because there she is the subject; everywhere else it stays small.
 */
@SuppressLint("ViewConstructor")
final class StatusCard extends LinearLayout {
    private static final float SMALL = 36f, LARGE = 76f;
    final FaceView face; final TextView title, status, summary;
    private final MotionMath.Spring size = new MotionMath.Spring(0f, 15f, 0.72f, 0.002f); private final Motion.Loop loop = new Motion.Loop(this, this::advance, false);
    private boolean large;

    StatusCard(Context c, Motion.Look look, TextView status) {
        super(c); this.status = status;
        setGravity(Gravity.CENTER_VERTICAL); setBackground(Cards.touch(c, look, look.surface, Cards.CARD)); setClickable(true); setFocusable(true);
        face = new FaceView(c, look); face.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); addView(face);                  // the words beside it say the same
        LinearLayout words = new LinearLayout(c); words.setOrientation(VERTICAL); LayoutParams p = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f); p.setMarginStart(px(Cards.SMALL)); addView(words, p);
        title = Cards.text(c, "", Cards.READ, look.text); title.setTypeface(Cards.medium()); words.addView(title);
        status.setTextSize(Cards.DETAIL); status.setTextColor(look.soft); status.setPadding(0, px(2), 0, 0); words.addView(status);
        summary = Cards.text(c, "", Cards.LABEL, look.soft); summary.setPadding(0, px(2), 0, 0); summary.setSingleLine(true); summary.setEllipsize(TextUtils.TruncateAt.END); words.addView(summary);
        place();
    }
    private int px(float dp) { return Cards.px(getContext(), dp); }

    /** Her own page is open, or another one. */
    void large(boolean on) {
        if (on == large) return; large = on;
        if (Motion.off(getContext()) || !isShown()) { size.jump(on ? 1f : 0f); place(); } else { size.go(on ? 1f : 0f); loop.start(); }
    }
    private boolean advance(float s) { boolean more = size.step(s); place(); return more; }
    /** The face keeps its own sharp size while it grows: it is drawn anew, not stretched. */
    private void place() {
        float at = Math.max(0f, size.at); int side = px(MotionMath.mix(SMALL, LARGE, at)), edge = px(MotionMath.mix(8f, 16f, at));
        LayoutParams p = (LayoutParams) face.getLayoutParams(); if (p.width != side) { p.width = p.height = side; face.setLayoutParams(p); }
        setPadding(px(MotionMath.mix(12f, 16f, at)), edge, px(16), edge);
        title.setTextSize(MotionMath.mix(Cards.READ, 22f, Math.min(1f, at)));
        summary.setMaxLines(at > 0.5f ? 2 : 1);
    }
    /** All words at once, for TalkBack. */
    void describe() { CharSequence s = status.getText(); setContentDescription(s.length() == 0 || status.getVisibility() == View.GONE ? title.getText() : TextUtils.concat(title.getText(), ". ", s)); }
}
