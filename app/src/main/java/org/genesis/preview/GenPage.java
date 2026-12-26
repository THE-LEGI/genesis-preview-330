package org.genesis.preview;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Update 78: the page "Gen": what she does and why, what she wants next, what drives her, what she thinks, what she may
 * do on her own, what she can and how she grows. Every word and number comes from her own log and record; nothing here
 * is decoration. The page is built once, {@link #show} only changes what is different.
 */
@SuppressLint("ViewConstructor")
final class GenPage extends LinearLayout {
    /** Her switches. */
    static final int STUDY = 0, CLOSED = 1, FIRST = 2, MOBILE = 3, PRACTICE = 4;
    /** Windows that open from this page. */
    static final int NOW = 10, WAITING = 11, MESSAGES = 12, WISH = 13, THOUGHTS = 14, GROWTH = 15, PROJECTS = 16, GOALS = 17, DIARY = 18, LEARNED = 19, PROGRAMS = 20, WHO = 21, PLUGINS = 22;

    interface Host {
        /** Nothing else runs that would swallow a tap. */
        boolean free();
        boolean is(int key);
        void set(int key, boolean on);
        /** The second line of a row, true at this moment. */
        CharSequence says(int key);
        /** Opens a window. {@code about}: the part of her state it is about, or null. */
        void open(int key, JSONObject about);
    }

    private final Context c; private final Motion.Look look; private final Host host; private final Rows rows;
    private final SkeletonFrame frame; private final LinearLayout page, needs, thoughts, can, grows;
    private JSONObject mind = new JSONObject();

    GenPage(Context c, Motion.Look look, Host host) {
        super(c); this.c = c; this.look = look; this.host = host; rows = new Rows(c, look, host::free); setOrientation(VERTICAL);
        page = column(); needs = card(); thoughts = column(); can = column(); grows = column();

        group(Lang.t("Right now", "Gerade"));
        final Cards.Row now = rows.tap(R.drawable.ic_lightning, "", this::doing, () -> host.open(NOW, mind)); rows.name(now, () -> { String t = work().optString("doing"); return t.isEmpty() ? Lang.t("I have no work in my hands", "Ich habe gerade nichts in Arbeit") : capital(t); }); add(now);
        final Cards.Row next = rows.tell(R.drawable.ic_signpost, "", () -> { String why = part("want").optString("why"); return Lang.t("That is what I want to do next", "Das möchte ich als Nächstes tun") + (why.isEmpty() ? "" : ": " + why); });
        rows.name(next, () -> capital(part("want").optString("text"))); add(rows.when(next, () -> !part("want").optString("text").isEmpty()));
        final Cards.Row wait = rows.tap(R.drawable.ic_queue, "", () -> { JSONArray a = waiting(); return a.length() == 0 ? "" : capital(a.optJSONObject(a.length() - 1).optString("text")); }, () -> host.open(WAITING, mind));
        rows.name(wait, () -> { int n = waiting().length() + wishes().length(); return n == 1 ? Lang.t("One thing waits", "Eine Sache wartet") : n + Lang.t(" things wait", " Sachen warten"); }); add(rows.when(wait, () -> waiting().length() + wishes().length() > 0));
        add(rows.tap(R.drawable.ic_chat_circle_text, Lang.t("What I wrote to you", "Was ich dir geschrieben habe"), () -> { int n = work().optInt("unread"); return n == 0 ? Lang.t("You have read everything", "Du hast alles gelesen") : n + Lang.t(" not read yet", " noch nicht gelesen"); }, () -> host.open(MESSAGES, mind)));
        add(rows.tap(R.drawable.ic_target, Lang.t("Give me something to do", "Gib mir etwas zu tun"), () -> Lang.t("A question, a program or an app. I work on it by myself.", "Eine Frage, ein Programm oder eine App. Ich arbeite allein daran."), () -> host.open(WISH, mind)));

        group(Lang.t("What drives me", "Was mich antreibt")); add(needs);
        group(Lang.t("What I think", "Was ich denke")); add(thoughts);
        group(Lang.t("What I may do on my own", "Was ich allein tun darf"));
        add(flip(STUDY, R.drawable.ic_brain, Lang.t("Work on my own", "Allein arbeiten"), false));
        add(flip(CLOSED, R.drawable.ic_moon, Lang.t("Work while Gen is closed", "Arbeiten, wenn Gen zu ist"), true));
        add(flip(FIRST, R.drawable.ic_chat_circle_text, Lang.t("Write to you first", "Dir zuerst schreiben"), false));
        add(flip(MOBILE, R.drawable.ic_cell_signal_full, Lang.t("Read pages on mobile data", "Seiten mit mobilen Daten lesen"), false));
        add(flip(PRACTICE, R.drawable.ic_barbell, Lang.t("Practise and get better", "Üben und besser werden"), false));

        group(Lang.t("What I can do", "Was ich kann")); add(can);
        group(Lang.t("How I grow", "Wie ich wachse")); add(grows);

        group(Lang.t("More about me", "Mehr über mich"));
        more(PROJECTS, R.drawable.ic_rocket_launch, Lang.t("My projects and results", "Meine Projekte und Ergebnisse"));
        more(GOALS, R.drawable.ic_flag, Lang.t("Learning goals", "Lernziele"));
        more(DIARY, R.drawable.ic_notebook, Lang.t("Learning diary", "Lerntagebuch"));
        more(LEARNED, R.drawable.ic_graduation_cap, Lang.t("What I learned", "Was ich gelernt habe"));
        more(PROGRAMS, R.drawable.ic_code, Lang.t("My programs", "Meine Programme"));
        more(PLUGINS, R.drawable.ic_puzzle_piece, "Plugins");
        more(WHO, R.drawable.ic_smiley, Lang.t("Who I am", "Wer ich bin"));
        TextView honest = Cards.text(c, Lang.t("I notice my own state and I decide with it. Nobody can measure yet whether I feel something. So I do not claim it.", "Ich nehme meinen Zustand wahr und entscheide damit. Ob ich etwas fühle, kann noch niemand messen. Darum behaupte ich es nicht."), Cards.LABEL, look.soft);
        honest.setPadding(px(Cards.SIDE), px(Cards.GROUP), px(Cards.SIDE), px(Cards.GROUP)); add(honest);

        frame = new SkeletonFrame(c, look, SkeletonFrame.ROWS, 7); LayoutParams p = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT); addView(frame, p);
    }

    // ---- building ----

    private int px(float dp) { return Cards.px(c, dp); }
    private LinearLayout column() { LinearLayout l = new LinearLayout(c); l.setOrientation(VERTICAL); return l; }
    private LinearLayout card() { LinearLayout l = column(); l.setBackground(Cards.shape(c, look.surface, Cards.CARD)); l.setPadding(px(Cards.SIDE), px(Cards.SMALL), px(Cards.SIDE), px(Cards.SMALL)); return l; }
    private void add(View v) { page.addView(v, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)); }
    private void group(String title) { add(Cards.group(c, look, title)); }
    private void more(int key, int icon, String title) { add(rows.tap(icon, title, () -> host.says(key), () -> host.open(key, mind))); }
    private Cards.Row flip(int key, int icon, String title, boolean details) {
        return details ? rows.flip(icon, title, () -> host.says(key), () -> host.is(key), on -> host.set(key, on), () -> host.open(key, mind)) : rows.flip(icon, title, () -> host.says(key), () -> host.is(key), on -> host.set(key, on));
    }
    static String capital(String s) { return s.isEmpty() ? s : s.substring(0, 1).toUpperCase(Lang.german() ? Locale.GERMAN : Locale.ENGLISH) + s.substring(1); }

    // ---- what the page knows ----

    private JSONObject part(String key) { JSONObject o = mind.optJSONObject(key); return o == null ? new JSONObject() : o; }
    private JSONObject work() { return part("work"); }
    private JSONArray list(JSONObject o, String key) { JSONArray a = o.optJSONArray(key); return a == null ? new JSONArray() : a; }
    private JSONArray waiting() { return list(work(), "waiting"); }
    private JSONArray wishes() { return list(work(), "wishes"); }
    private CharSequence doing() {
        JSONObject w = work(); if (w.optString("doing").isEmpty()) return host.says(NOW);
        int step = w.optInt("steps"); String since = w.optString("since");
        return Lang.t("Begun ", "Begonnen ") + since + (step > 0 ? Lang.t(" · step ", " · Schritt ") + (step + 1) : "") + "\n" + host.says(NOW);
    }

    /** Her state has changed. The page takes over only what is different, so nothing jumps while the owner reads. */
    void show(JSONObject now) {
        mind = now; rows.refresh(); drives(list(now, "needs")); thinks(list(now, "thoughts")); knows(part("record"), list(now, "likes")); develops(part("growth"));
        Cards.join(page); if (frame.loading()) frame.show(page);
    }
    /** Only what the phone and the switches say, for example after the owner came back from the phone's settings. */
    void refresh() { rows.refresh(); }

    /** Empties a part of the page when its content is different. False: it is the same as before. */
    private static boolean fresh(LinearLayout part, String now) { if (now.equals(part.getTag())) return false; part.setTag(now); part.removeAllViews(); return true; }

    private void drives(JSONArray a) {
        int most = -1; for (int i = 0; i < a.length(); i++) if (most < 0 || a.optJSONObject(i).optDouble("need") > a.optJSONObject(most).optDouble("need")) most = i;
        if (needs.getChildCount() != a.length() + 1) {
            needs.removeAllViews(); for (int i = 0; i < a.length(); i++) needs.addView(new Need(c, look));
            TextView t = Cards.text(c, Lang.t("A long bar is a strong need. The strongest one decides what I do next.", "Ein langer Balken ist ein starkes Bedürfnis. Das stärkste entscheidet, was ich als Nächstes tue."), Cards.LABEL, look.soft); t.setPadding(0, px(Cards.GAP), 0, 0); needs.addView(t);
        }
        for (int i = 0; i < a.length(); i++) { JSONObject n = a.optJSONObject(i); float need = (float) n.optDouble("need"); ((Need) needs.getChildAt(i)).set(n.optString("name"), n.optString("text"), need, i == most && need >= 0.2f); }
    }

    /** The newest three thoughts. A thought says what it is about by its sign. */
    private void thinks(JSONArray a) {
        int n = Math.min(3, a.length()); StringBuilder all = new StringBuilder(); for (int i = 0; i < n; i++) all.append(a.optJSONObject(i).optString("text")).append('\n');
        if (fresh(thoughts, all.toString())) {
            for (int i = 0; i < n; i++) { JSONObject t = a.optJSONObject(i); Cards.Row r = new Cards.Row(c, look, sign(t.optString("kind")), t.optString("text"), "", Cards.none(c)); r.title.setTextSize(Cards.DETAIL); thoughts.addView(r); }
            Cards.Row more = n == 0 ? new Cards.Row(c, look, R.drawable.ic_sparkle, Lang.t("No thought written down yet", "Noch kein Gedanke aufgeschrieben"), Lang.t("I write down what I turn to and why.", "Ich schreibe auf, womit ich mich beschäftige und warum."), Cards.none(c))
                : rows.tap(R.drawable.ic_list, Lang.t("All my thoughts", "Alle meine Gedanken"), null, () -> host.open(THOUGHTS, mind));
            thoughts.addView(more, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)); Cards.join(thoughts);
        }
        for (int i = 0; i < n; i++) ((Cards.Row) thoughts.getChildAt(i)).say(a.optJSONObject(i).optString("when"));
    }
    /** What kind of thought: something she turns to, a remark of her own, her body, a question she set herself, something left open, a result. */
    static int sign(String kind) {
        switch (kind) {
            case "focus": return R.drawable.ic_signpost; case "own": return R.drawable.ic_lightbulb; case "body": return R.drawable.ic_heartbeat;
            case "topic": return R.drawable.ic_binoculars; case "open": return R.drawable.ic_hourglass_low; default: return R.drawable.ic_check_circle;
        }
    }

    private void knows(JSONObject record, JSONArray likes) {
        JSONArray kinds = list(record, "kinds"); if (!fresh(can, kinds + "|" + likes + "|" + mind.optString("foresight") + "|" + record.optString("promises"))) return;
        for (int i = 0; i < Math.min(5, kinds.length()); i++) {
            JSONObject k = kinds.optJSONObject(i); String words = k.optString("words"); int cut = words.indexOf(": "); String level = k.optString("level");
            int icon = level.equals("good") ? R.drawable.ic_seal_check : level.equals("weak") ? R.drawable.ic_warning_circle : level.equals("new") ? R.drawable.ic_hourglass_low : R.drawable.ic_check_circle;
            can.addView(new Cards.Row(c, look, icon, cut < 0 ? words : words.substring(0, cut), cut < 0 ? "" : capital(words.substring(cut + 2)), Cards.none(c)));
        }
        if (kinds.length() == 0) can.addView(new Cards.Row(c, look, R.drawable.ic_hourglass_low, Lang.t("No checked result yet", "Noch kein geprüftes Ergebnis"), Lang.t("I only count results that were really checked.", "Ich zähle nur Ergebnisse, die wirklich geprüft wurden."), Cards.none(c)));
        StringBuilder like = new StringBuilder(); for (int i = 0; i < Math.min(3, likes.length()); i++) { JSONObject l = likes.optJSONObject(i); like.append(i == 0 ? "" : ", ").append(l.optString("name")).append(i == 0 ? Lang.t(" (", " (") + l.optInt("good") + Lang.t(" of ", " von ") + l.optInt("n") + Lang.t(" went well)", " gelangen)") : " (" + l.optInt("good") + Lang.t(" of ", " von ") + l.optInt("n") + ")"); }
        if (like.length() > 0) can.addView(new Cards.Row(c, look, R.drawable.ic_star, Lang.t("What I like doing", "Was ich gern mache"), capital(like.toString()), Cards.none(c)));
        String promises = record.optString("promises"); if (!promises.isEmpty()) can.addView(new Cards.Row(c, look, R.drawable.ic_handshake, Lang.t("How I keep my word", "Wie ich Wort halte"), promises, Cards.none(c)));
        String self = mind.optString("foresight"); if (!self.isEmpty()) can.addView(new Cards.Row(c, look, R.drawable.ic_user_focus, Lang.t("How well I know myself", "Wie gut ich mich kenne"), self, Cards.none(c)));
        Cards.join(can);
    }

    private void develops(JSONObject growth) {
        JSONArray all = list(growth, "families"); if (!fresh(grows, growth.toString())) return; String stop = growth.optString("stop");
        if (!stop.isEmpty()) grows.addView(new Cards.Row(c, look, R.drawable.ic_warning_circle, Lang.t("My practice has stopped", "Mein Üben steht still"), stop, Cards.none(c)));
        for (int i = 0; i < all.length(); i++) {
            final JSONObject f = all.optJSONObject(i); LinearLayout box = card(); LayoutParams p = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT); p.topMargin = grows.getChildCount() == 0 ? 0 : px(Cards.GAP); grows.addView(box, p); family(box, f, false);
            box.setBackground(Cards.touch(c, look, look.surface, Cards.CARD)); box.setClickable(true); box.setFocusable(true); box.setOnClickListener(v -> { if (host.free()) { Origin.from(v); host.open(GROWTH, f); } });
        }
    }
    /** One field she trains in: how far she is, her exams, what she tests now. {@code full}: with every exam and every change, for the window. */
    private void family(LinearLayout box, JSONObject f, boolean full) { family(c, look, box, f, full); }
    static void family(Context c, Motion.Look look, LinearLayout box, JSONObject f, boolean full) {
        LinearLayout head = new LinearLayout(c); head.setGravity(Gravity.CENTER_VERTICAL); TextView name = Cards.text(c, f.optString("name"), Cards.READ, look.text); name.setTypeface(Cards.medium()); head.addView(name, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));
        head.addView(Cards.text(c, Lang.t("Version ", "Version ") + f.optInt("version", 1), Cards.LABEL, look.soft)); box.addView(head);
        JSONArray lines = f.optJSONArray("lines"), exams = f.optJSONArray("exams"), kept = f.optJSONArray("kept"); boolean none = true;
        String now = f.optString("now"); if (!now.isEmpty()) { box.addView(line(c, now, look.text)); none = false; }
        for (int i = 0; lines != null && i < lines.length(); i++) { box.addView(line(c, lines.optString(i), look.soft)); none = false; }
        if (exams != null && exams.length() > 1) box.addView(new Exams(c, look, exams)); else if (exams != null && exams.length() == 1) box.addView(line(c, Lang.t("Exam: ", "Prüfung: ") + exams.optJSONObject(0).optString("text"), look.soft));
        if (kept != null && kept.length() > 0) { box.addView(line(c, kept.length() == 1 ? Lang.t("One change proved to be better, so I kept it.", "Eine Änderung war nachweislich besser, darum habe ich sie behalten.") : kept.length() + Lang.t(" changes proved to be better, so I kept them.", " Änderungen waren nachweislich besser, darum habe ich sie behalten."), look.soft)); none = false; }
        if (none && (exams == null || exams.length() == 0)) box.addView(line(c, Lang.t("Not practised yet. I practise when nothing else is open.", "Noch nicht geübt. Ich übe, wenn sonst nichts offen ist."), look.soft));
    }
    private static TextView line(Context c, String text, int color) { TextView t = Cards.text(c, text, Cards.DETAIL, color); t.setPadding(0, Cards.px(c, 4), 0, 0); return t; }

    /** One need: its name, the numbers behind it, and how strong it is. */
    private static final class Need extends LinearLayout {
        private final Motion.Look look; private final TextView name, words; private final Bar bar;
        Need(Context c, Motion.Look look) {
            super(c); this.look = look; setOrientation(VERTICAL); setPadding(0, Cards.px(c, 6), 0, Cards.px(c, 6));
            LinearLayout top = new LinearLayout(c); top.setGravity(Gravity.BOTTOM); name = Cards.text(c, "", Cards.DETAIL, look.text); words = Cards.text(c, "", Cards.LABEL, look.soft); words.setGravity(Gravity.END); top.addView(name);
            LayoutParams w = new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f); w.setMarginStart(Cards.px(c, Cards.SMALL)); top.addView(words, w); addView(top);
            bar = new Bar(c, look); LayoutParams p = new LayoutParams(LayoutParams.MATCH_PARENT, Cards.px(c, 6)); p.topMargin = Cards.px(c, 6); addView(bar, p); setFocusable(true);
        }
        void set(String title, String text, float need, boolean strongest) {
            if (!TextUtils.equals(name.getText(), title)) name.setText(title); if (!TextUtils.equals(words.getText(), text)) words.setText(text); name.setTypeface(strongest ? Cards.medium() : null); bar.set(need, strongest);
            String level = need >= 0.66f ? Lang.t("strong need", "starkes Bedürfnis") : need >= 0.33f ? Lang.t("medium need", "mittleres Bedürfnis") : Lang.t("small need", "kleines Bedürfnis"); setContentDescription(title + ": " + text + ". " + level + (strongest ? Lang.t(", the strongest right now", ", gerade das stärkste") : ""));
        }
    }
    /** A bar in a track. Only the strongest need wears the accent colour. */
    private static final class Bar extends View {
        private final Paint paint = Motion.paint(); private final RectF box = new RectF(); private final Motion.Look look;
        private final MotionMath.Spring part = new MotionMath.Spring(0f, 9f, 1f, 0.002f), tone = new MotionMath.Spring(0f, 9f, 1f, 0.01f); private final Motion.Loop loop = new Motion.Loop(this, s -> part.step(s) | tone.step(s)); private boolean known;
        Bar(Context c, Motion.Look look) { super(c); this.look = look; }
        void set(float to, boolean strong) {
            float t = MotionMath.clamp(to, 0f, 1f), k = strong ? 1f : 0f; if (known && t == part.to && k == tone.to) return;
            if (!known) { known = true; tone.jump(k); } if (Motion.off(getContext())) { part.jump(t); tone.jump(k); invalidate(); } else { part.go(t); tone.go(k); loop.start(); }
        }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (part.moving() || tone.moving()) loop.start(); }
        @Override protected void onDraw(Canvas c) {
            float h = getHeight(), w = getWidth(), r = h / 2f, x = part.at <= 0.004f ? 0f : Math.max(h, w * part.at); boolean right = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
            paint.setColor(MotionMath.alpha(look.accent, look.light ? 0.16f : 0.2f)); box.set(0, 0, w, h); c.drawRoundRect(box, r, r, paint); if (x <= 0f) return;
            paint.setColor(MotionMath.mixColor(MotionMath.mixColor(look.surface, look.soft, 0.62f), look.accent, tone.at)); box.set(right ? w - x : 0, 0, right ? w : x, h); c.drawRoundRect(box, r, r, paint);
        }
    }

    /**
     * Her exams over time: what was right with everything she has learned, and what the same tasks would have given with her
     * very first way. A finger on the chart shows one exam; the words above always say which one that is.
     */
    private static final class Exams extends LinearLayout {
        Exams(Context c, Motion.Look look, final JSONArray newest) {
            super(c); setOrientation(VERTICAL); final int n = newest.length(); final JSONObject[] all = new JSONObject[n]; for (int i = 0; i < n; i++) all[i] = newest.optJSONObject(n - 1 - i);
            final TextView head = Cards.text(c, "", Cards.LABEL, look.soft); head.setPadding(0, Cards.px(c, Cards.SMALL), 0, Cards.px(c, 4)); addView(head); final int first = grey(look);
            Line chart = new Line(c, look, all, i -> {
                JSONObject e = all[i]; SpannableStringBuilder s = new SpannableStringBuilder(new SimpleDateFormat(Lang.t("d MMM", "d. MMM"), Lang.german() ? Locale.GERMAN : Locale.ENGLISH).format(new Date(e.optLong("t") * 1000)) + "   ");
                dot(s, look.accent); s.append(Lang.t("now ", "jetzt ")).append(String.valueOf(e.optInt("now"))).append(Lang.t(" of ", " von ")).append(String.valueOf(e.optInt("n"))).append("   "); dot(s, first); s.append(Lang.t("as on my first day ", "wie am ersten Tag ")).append(String.valueOf(e.optInt("start"))); head.setText(s);
            });
            StringBuilder words = new StringBuilder(Lang.t("My exams. ", "Meine Prüfungen. ")); for (JSONObject e : all) words.append(e.optInt("now")).append(Lang.t(" of ", " von ")).append(e.optInt("n")).append(", "); chart.setContentDescription(words.substring(0, words.length() - 2));
            addView(chart, new LayoutParams(LayoutParams.MATCH_PARENT, Cards.px(c, 116)));
        }
        private static void dot(SpannableStringBuilder s, int color) { int at = s.length(); s.append("● "); s.setSpan(new ForegroundColorSpan(color), at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }
        static int grey(Motion.Look look) { return MotionMath.mixColor(look.surface, look.soft, 0.62f); }
    }
    @SuppressLint("ClickableViewAccessibility")
    private static final class Line extends View {
        interface Chosen { void chosen(int index); }
        private final Motion.Look look; private final JSONObject[] all; private final Chosen tell; private final float d; private int at;
        private final Paint line, grid, mark = Motion.paint(), words = Motion.paint(); private final Path path = new Path();
        Line(Context c, Motion.Look look, JSONObject[] all, Chosen tell) {
            super(c); this.look = look; this.all = all; this.tell = tell; d = c.getResources().getDisplayMetrics().density; line = Motion.stroke(2 * d); grid = Motion.stroke(Math.max(1f, d * 0.75f)); grid.setColor(look.edge); words.setColor(look.soft);
            words.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, 11, c.getResources().getDisplayMetrics())); at = all.length - 1; tell.chosen(at);
        }
        private float left() { return words.measureText("100 %") + 8 * d; }
        private float x(int i) { float l = left() + 6 * d, r = getWidth() - 8 * d; return all.length == 1 ? r : l + (r - l) * i / (all.length - 1); }
        private float y(float part) { float t = 10 * d, b = getHeight() - 10 * d; return b - (b - t) * part; }
        private float part(int i, String key) { return all[i].optInt(key) / (float) Math.max(1, all[i].optInt("n")); }
        @Override protected void onDraw(Canvas c) {
            for (int p = 0; p <= 100; p += 50) { float y = y(p / 100f); c.drawLine(left(), y, getWidth(), y, grid); c.drawText(p + " %", left() - 8 * d - words.measureText(p + " %"), y + words.getTextSize() * 0.36f, words); }
            if (at != all.length - 1) { grid.setColor(look.soft); c.drawLine(x(at), y(1f), x(at), y(0f), grid); grid.setColor(look.edge); }
            draw(c, "start", Exams.grey(look), false); draw(c, "now", look.accent, true);
        }
        private void draw(Canvas c, String key, int color, boolean marks) {
            path.rewind(); for (int i = 0; i < all.length; i++) { if (i == 0) path.moveTo(x(i), y(part(i, key))); else path.lineTo(x(i), y(part(i, key))); } line.setColor(color); c.drawPath(path, line);
            for (int i = 0; i < all.length; i++) if (marks || i == at) { boolean big = i == at; mark.setColor(look.surface); c.drawCircle(x(i), y(part(i, key)), (big ? 7 : 6) * d, mark); mark.setColor(color); c.drawCircle(x(i), y(part(i, key)), (big ? 5 : 4) * d, mark); }
        }
        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked(); if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
                if (a == MotionEvent.ACTION_DOWN && getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                int best = 0; for (int i = 1; i < all.length; i++) if (Math.abs(x(i) - e.getX()) < Math.abs(x(best) - e.getX())) best = i; if (best != at) { at = best; tell.chosen(at); invalidate(); }
            }
            return true;
        }
    }
}
