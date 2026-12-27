package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.View;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;

/**
 * Update 78, animation 8: a round magnifier that stretches into a search field. Closed it takes only its own round
 * place; open it fills the width, the magnifier glides to the left edge, then the hint and the caret appear.
 * An empty field closes again by itself when the owner leaves it.
 */
@SuppressLint("ViewConstructor")
final class SearchExpand extends FrameLayout {
    interface Change { void text(String query); }
    private static final float SIZE = 46f;
    private final MotionMath.Expand move = new MotionMath.Expand();
    private final Motion.Loop loop = new Motion.Loop(this, this::advance);
    private final Paint paint = Motion.paint(), line; private final RectF box = new RectF();
    private final Motion.Look look; private final float d; private final int side; private final Change change; private final Runnable tell = this::tell; private String told = ""; private boolean open;
    final EditText field;

    /** @param side Gravity.START, CENTER_HORIZONTAL or END: where the round button rests */
    SearchExpand(Context c, Motion.Look look, String hint, int side, Change change) {
        super(c);
        this.look = look; this.side = side; this.change = change; d = c.getResources().getDisplayMetrics().density; line = Motion.stroke(2f * d);
        setWillNotDraw(false); setMinimumHeight(Math.round(SIZE * d));
        field = new EditText(c); field.setHint(hint); field.setSingleLine(true); field.setTextSize(15); field.setTextColor(look.text); field.setHintTextColor(look.soft); field.setBackground(null); field.setPadding(0, 0, 0, 0);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS); field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI | 0x1000000 /* no personal learning by the keyboard */);
        if (android.os.Build.VERSION.SDK_INT >= 29) { android.graphics.drawable.GradientDrawable caret = new android.graphics.drawable.GradientDrawable(); caret.setColor(look.accent); caret.setSize(Math.round(2 * d), Math.round(18 * d)); field.setTextCursorDrawable(caret); }
        field.setGravity(Gravity.CENTER_VERTICAL); field.setVisibility(INVISIBLE); field.setAlpha(0f);
        LayoutParams lp = new LayoutParams(-1, Math.round(SIZE * d)); lp.setMargins(Math.round(SIZE * d), 0, Math.round(SIZE * d), 0); addView(field, lp);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int n) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int n) {}
            @Override public void afterTextChanged(Editable s) { removeCallbacks(tell); postDelayed(tell, 160); invalidate(); }
        });
        field.setOnEditorActionListener((v, id, e) -> { removeCallbacks(tell); tell(); keyboard(false); return true; });
        field.setOnFocusChangeListener((v, has) -> { if (!has && open && query().isEmpty()) open(false); });
        field.setOnKeyListener((v, code, e) -> { if (code == KeyEvent.KEYCODE_BACK && open && query().isEmpty() && e.getAction() == KeyEvent.ACTION_UP) { open(false); return true; } return false; });
        words();
    }
    private View under;
    /** The words that the open field lies over. They fade while it grows, so no letter looks out beside its round end. */
    SearchExpand over(View words) { under = words; return this; }
    String query() { return field.getText().toString().trim(); }
    boolean isOpen() { return open; }
    private void tell() { String q = query(); if (q.equals(told)) return; told = q; if (change != null) change.text(q); }
    private void words() { setContentDescription(open ? null : field.getHint()); setClickable(true); setFocusable(!open); }
    private void keyboard(boolean on) {
        InputMethodManager m = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE); if (m == null) return;
        if (on) { field.requestFocus(); m.showSoftInput(field, 0); } else m.hideSoftInputFromWindow(getWindowToken(), 0);
    }

    void open(boolean on) {
        if (open == on) return; open = on; words();
        if (on) { field.setVisibility(VISIBLE); keyboard(true); } else { if (!query().isEmpty()) field.setText(""); removeCallbacks(tell); tell(); keyboard(false); field.clearFocus(); }
        if (Motion.off(getContext()) || !isLaidOut()) { move.jump(on); settle(); invalidate(); } else { move.go(on); loop.start(); }
    }
    private boolean advance(float s) { boolean more = move.step(s); settle(); return more; }
    private void settle() { if (under != null) under.setAlpha(1f - Math.max(0f, Math.min(1f, move.open.at))); float w = getWidth(); if (w > 0) field.setTranslationX(left(w, Math.min(w, MotionMath.mix(SIZE * d, w, Math.max(0f, move.open.at))))); field.setAlpha(move.hint); if (!open && move.hint <= 0f && field.getVisibility() == VISIBLE) field.setVisibility(INVISIBLE); }
    @Override protected void onDetachedFromWindow() { removeCallbacks(tell); loop.stop(); move.jump(open); settle(); super.onDetachedFromWindow(); }

    private float left(float w, float wide) { float free = w - wide; return side == Gravity.START ? 0f : side == Gravity.END ? free : free / 2f; }
    @SuppressLint("ClickableViewAccessibility")
    @Override public boolean onTouchEvent(MotionEvent e) {
        float w = getWidth(), h = SIZE * d;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN && !open) { float l = left(w, h); if (e.getX() < l - 6 * d || e.getX() > l + h + 6 * d) return false; }   // beside the round button nothing happens
        if (e.getActionMasked() == MotionEvent.ACTION_UP && open && e.getX() > w - h) { if (query().isEmpty()) open(false); else { field.setText(""); keyboard(true); } return true; }
        return super.onTouchEvent(e);
    }
    @Override public boolean performClick() { super.performClick(); if (!open) open(true); else keyboard(true); return true; }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = SIZE * d, wide = Math.min(w, MotionMath.mix(h, w, Math.max(0f, move.open.at))), l = MotionMath.clamp(left(w, wide), 0f, w - wide), half = 0.6f * d;
        box.set(l + half, half, l + wide - half, h - half);
        paint.setStyle(Paint.Style.FILL); paint.setColor(isPressed() && !open ? look.raised : look.surface); c.drawRoundRect(box, h / 2, h / 2, paint);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(1.2f * d); paint.setColor(isFocused() || (open && field.hasFocus()) ? look.accent : look.edge); c.drawRoundRect(box, h / 2, h / 2, paint);
        line.setColor(MotionMath.mixColor(look.text, look.soft, MotionMath.clamp(move.open.at, 0f, 1f))); Motion.magnifier(c, l + h / 2f, h / 2f, 20 * d, line);
        if (move.hint > 0f) { line.setColor(MotionMath.alpha(look.soft, move.hint)); Motion.cross(c, l + wide - h / 2f, h / 2f, 17 * d, line); }
    }
    @Override public CharSequence getAccessibilityClassName() { return open ? "android.view.ViewGroup" : "android.widget.Button"; }
}
