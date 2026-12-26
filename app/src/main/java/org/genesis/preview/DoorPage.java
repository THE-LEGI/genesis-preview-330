package org.genesis.preview;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Update 78: the door of the app. She rests behind it while her memory is locked. On a phone where she has no memory yet she introduces
 * herself, and an earlier memory can be brought back from here.
 */
final class DoorPage extends LinearLayout {
    interface Host {
        void open(String password); void begin(String password, String again);
        void finger(); void updates(); void card(); void file(); void language(String id);
        /** Nothing else is being done right now. */
        boolean free();
    }
    private final Motion.Look look; private final Host h; private final FaceView face; private final TextView wrong; private final ProgressButton go; private final EditText one, two; private final String label; private final TextView about; private TextView rule; private int wide, tall; private boolean tight;

    /** @param locked she has a memory, it only has to be opened. @param more the phone can open it with a fingerprint, or (without a memory) copies lie on the card. */
    DoorPage(Context c, Motion.Look look, Host host, boolean locked, boolean more) {
        super(c); this.look = look; h = host; setOrientation(VERTICAL); setGravity(Gravity.CENTER_VERTICAL); setPadding(px(8), px(16), px(8), px(16)); final Rows rows = new Rows(c, look, host::free);
        face = new FaceView(c, look); face.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); face.state(locked ? FaceView.RESTING : FaceView.READY); LayoutParams f = new LayoutParams(px(104), px(104)); f.gravity = Gravity.CENTER_HORIZONTAL; f.bottomMargin = px(16); addView(face, f);
        add(words(locked ? Lang.ui("Unlock your GENESIS") : Lang.t("Hello, I am Gen.", "Hallo, ich bin Gen."), Cards.TITLE, look.text, true), 0);
        about = words(locked ? Lang.t("What I know is encrypted on this phone.", "Was ich weiß, liegt verschlüsselt auf diesem Handy.") : Lang.t("I think, learn and remember on this phone. What I know about you stays here.", "Ich denke, lerne und merke mir alles auf diesem Handy. Was ich über dich weiß, bleibt hier."), Cards.READ, look.soft, false); add(about, 6);
        if (!locked) {
            PillTabs tongue = new PillTabs(c, look, new String[]{"English", "Deutsch"}, Lang.german() ? 1 : 0, i -> h.language(i == 1 ? Lang.GERMAN : Lang.ENGLISH)); add(tongue, 16);
            if (more) before(rows, true);
            rule = words(Lang.t("Choose a passphrase with at least 12 characters. It protects my memory, and nobody can reset it. Keep it in a safe place.", "Wähle eine Passphrase mit mindestens 12 Zeichen. Sie schützt mein Gedächtnis, und niemand kann sie zurücksetzen. Bewahre sie gut auf."), Cards.DETAIL, look.soft, false); add(rule, 20);
        }
        label = locked ? "Unlock" : "Create new installation";
        one = field(locked ? "Owner passphrase" : "New owner passphrase", locked); two = locked ? null : field("Repeat passphrase", true);
        wrong = words("", Cards.DETAIL, look.dangerText, false); wrong.setVisibility(GONE); wrong.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE); add(wrong, 8);
        go = new ProgressButton(c, look, Lang.ui(label), true); go.setOnClickListener(v -> act()); add(go, 16);
        if (locked) {
            LinearLayout group = group(20); if (more) group.addView(rows.tap(R.drawable.ic_fingerprint, Lang.t("Unlock with fingerprint or PIN", "Mit Fingerabdruck oder PIN entsperren"), null, h::finger));
            group.addView(rows.tap(R.drawable.ic_clock_counter_clockwise, Lang.t("Copies from before updates", "Kopien von vor den Updates"), () -> Lang.t("If my memory does not open any more", "Falls mein Gedächtnis nicht mehr aufgeht"), h::updates)); Cards.join(group); rows.refresh();
        } else if (!more) before(rows, false);
    }
    /** Nobody should have to look for the button. On a small screen she takes less room, so that everything down to the button stands on it; the keyboard does not count. */
    @Override protected void onMeasure(int w, int h) {
        if (MeasureSpec.getSize(w) != wide) { wide = MeasureSpec.getSize(w); tall = 0; } int room = MeasureSpec.getSize(h);
        if (MeasureSpec.getMode(h) != MeasureSpec.EXACTLY && room * 4 > tall * 3) tall = room;                 // much less than before is the keyboard; with an exact height the page only gets what it asked for
        fit(false); super.onMeasure(w, h); if (tall > 0 && needed() > tall) { fit(true); super.onMeasure(w, h); }
    }
    private int needed() {
        int sum = getPaddingTop() + getPaddingBottom(), last = two == null ? getChildCount() - 1 : indexOfChild((View) go);
        for (int i = 0; i <= last; i++) { View v = getChildAt(i); if (v.getVisibility() == GONE) continue; LayoutParams p = (LayoutParams) v.getLayoutParams(); sum += v.getMeasuredHeight() + p.topMargin + p.bottomMargin; } return sum;
    }
    private void fit(boolean small) {
        if (tight == small) return; tight = small; LayoutParams f = (LayoutParams) face.getLayoutParams(); f.width = f.height = px(small ? 56 : 104); f.bottomMargin = px(small ? 6 : 16); face.setLayoutParams(f);
        about.setVisibility(small ? GONE : VISIBLE); setPadding(px(8), px(small ? 4 : 16), px(8), px(small ? 4 : 16)); if (rule != null) ((LayoutParams) rule.getLayoutParams()).topMargin = px(small ? 10 : 20); ((LayoutParams) go.getLayoutParams()).topMargin = px(small ? 8 : 16);
    }
    /** An earlier memory of hers: from the card when copies lie there, and from a file in every case. */
    private void before(Rows rows, boolean card) {
        add(words(card ? Lang.t("I found copies of an earlier memory of mine.", "Ich habe Kopien eines früheren Gedächtnisses von mir gefunden.") : Lang.t("Do you know me already?", "Kennst du mich schon?"), Cards.DETAIL, look.soft, false), 24); LinearLayout group = group(8);
        if (card) group.addView(rows.tap(R.drawable.ic_sd_card, Lang.t("Bring it back from the card", "Von der Karte zurückholen"), null, h::card));
        group.addView(rows.tap(R.drawable.ic_folder_open, Lang.t("Bring back a copy from a file", "Kopie aus einer Datei zurückholen"), () -> card ? "" : Lang.t("With everything I knew on another phone", "Mit allem, was ich auf einem anderen Handy wusste"), h::file)); Cards.join(group); rows.refresh();
    }

    private void act() {
        if (go.running()) return; String a = one.getText().toString(), b = two == null ? "" : two.getText().toString();
        if (two != null && a.length() < 12) { say(Lang.t("The passphrase needs at least 12 characters.", "Die Passphrase braucht mindestens 12 Zeichen.")); return; }
        if (two != null && !a.equals(b)) { say(Lang.t("The two passphrases are not the same.", "Die beiden Passphrasen sind nicht gleich.")); return; }
        if (a.isEmpty()) { say(Lang.t("Type your passphrase first.", "Tippe zuerst deine Passphrase ein.")); return; }
        if (!h.free()) return; say(""); go.progress(-1f); face.show(FaceView.THINKING); one.setText(""); if (two != null) two.setText(""); if (two == null) h.open(a); else h.begin(a, b);
    }
    /** It did not open. The reason stands under the field. */
    void refused(String why) { go.back(Lang.ui(label)); say(why); }
    private void say(String why) { wrong.setText(why); wrong.setVisibility(why.isEmpty() ? GONE : VISIBLE); if (!why.isEmpty()) face.show(FaceView.UNSURE); }

    private EditText field(String hint, boolean last) {
        final EditText e = new EditText(getContext()); e.setHint(Lang.ui(hint)); e.setTextSize(Cards.READ); e.setTextColor(look.text); e.setHintTextColor(look.soft); e.setBackground(Cards.shape(getContext(), look.raised, Cards.SMALL)); e.setPadding(px(16), 0, px(56), 0); e.setSingleLine(true); e.setMinHeight(px(52));
        hidden(e, true); if (Build.VERSION.SDK_INT >= 26) e.setAutofillHints(View.AUTOFILL_HINT_PASSWORD); e.setImeOptions((last ? EditorInfo.IME_ACTION_DONE : EditorInfo.IME_ACTION_NEXT) | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        if (last) e.setOnEditorActionListener((v, id, key) -> { if (id != EditorInfo.IME_ACTION_DONE) return false; act(); return true; });
        e.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { if (s.length() == 0) return; if (two != null || label.equals("Unlock")) face.state(FaceView.READY); face.typing(); if (wrong != null && wrong.getVisibility() == VISIBLE) say(""); }
        });
        final ImageButton eye = new ImageButton(getContext()); eye.setBackground(null); final boolean[] open = {false};
        final Runnable draw = () -> { eye.setImageDrawable(Icons.of(getContext(), open[0] ? R.drawable.ic_eye_slash : R.drawable.ic_eye, look.soft, Icons.MID)); eye.setContentDescription(open[0] ? Lang.t("Hide the passphrase", "Passphrase verbergen") : Lang.t("Show the passphrase", "Passphrase zeigen")); };
        eye.setOnClickListener(v -> { open[0] = !open[0]; int at = e.getSelectionEnd(); hidden(e, !open[0]); e.setSelection(Math.max(0, Math.min(at, e.length()))); draw.run(); }); draw.run();
        FrameLayout box = new FrameLayout(getContext()); box.addView(e, new FrameLayout.LayoutParams(-1, px(52))); box.addView(eye, new FrameLayout.LayoutParams(px(52), px(52), Gravity.END)); add(box, last && label.equals("Unlock") ? 20 : 12); return e;
    }
    /** The phone's own letters, also while the passphrase is covered; the keyboard never learns it. */
    private static void hidden(EditText e, boolean on) {
        e.setInputType(InputType.TYPE_CLASS_TEXT | (on ? InputType.TYPE_TEXT_VARIATION_PASSWORD : InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)); e.setTypeface(Typeface.DEFAULT); e.setTransformationMethod(on ? PasswordTransformationMethod.getInstance() : null);
    }

    private TextView words(String text, int size, int color, boolean strong) { TextView v = Cards.text(getContext(), text, size, color); v.setGravity(Gravity.CENTER_HORIZONTAL); v.setLineSpacing(0f, 1.12f); if (strong) v.setTypeface(Cards.medium()); return v; }
    private LinearLayout group(int top) { LinearLayout l = new LinearLayout(getContext()); l.setOrientation(VERTICAL); add(l, top); return l; }
    private void add(View v, int top) { LayoutParams p = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT); p.topMargin = px(top); addView(v, p); }
    private int px(int dp) { return Cards.px(getContext(), dp); }
}
