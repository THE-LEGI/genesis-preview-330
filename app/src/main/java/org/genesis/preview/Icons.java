package org.genesis.preview;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.Animatable2;
import android.graphics.drawable.AnimatedVectorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.LayerDrawable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.ReplacementSpan;
import android.util.DisplayMetrics;
import android.util.SparseArray;
import android.util.TypedValue;
import android.view.View;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.function.BooleanSupplier;

/**
 * Update 78: every sign of the app belongs to one family of drawings (Phosphor, MIT licence; the chess knight is from
 * Tabler, MIT licence). Only this class loads, colours and places them, so size, weight and colour are the same everywhere.
 */
final class Icons {
    private Icons() {}

    /** Sizes in dp: tabs, header and rows · chips and buttons with a word · inside a line of text. */
    static final float BIG = 24f, MID = 20f, SMALL = 16f;

    /** A sign in one colour and size. Every place gets its own copy, so a colour never leaks to another place. */
    static Drawable of(Context c, int res, int color, float dp) {
        Drawable d = c.getDrawable(res).mutate(); d.setTint(color);
        int px = Math.round(dp * c.getResources().getDisplayMetrics().density); d.setBounds(0, 0, px, px); return d;
    }

    /** An ImageView asks a drawing for its own size, and that is 24 dp in every file. This frame answers with the size that was asked for. */
    static Drawable sized(Drawable d) { int px = d.getBounds().width(); LayerDrawable l = new LayerDrawable(new Drawable[]{d}); l.setLayerSize(0, px, px); return l; }

    /** A sign beside a word. The word says it already, so TalkBack skips the sign. */
    static ImageView view(Context c, int res, int color, float dp) {
        ImageView v = new ImageView(c); v.setScaleType(ImageView.ScaleType.CENTER); v.setImageDrawable(sized(of(c, res, color, dp)));
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO); return v;
    }

    /** A sign and a word as one text, for buttons, chips, menus and the lists in windows. It takes the colour of the text. A size of 0 fits the sign to the letters. */
    static CharSequence line(Context c, int res, float dp, CharSequence word) {
        SpannableStringBuilder b = new SpannableStringBuilder(" "); mark(b, 0, new Mark(c, res, dp, word.length() > 0)); return b.append(word);
    }
    /** Only the sign, for a button without a word. Such a button needs a content description. */
    static CharSequence sign(Context c, int res, float dp) { return line(c, res, dp, ""); }

    /** These also belong to ordinary sentences ("tap ⋮ at the top"), so they become signs only at the beginning of a line. */
    private static final String IN_TEXT = "⋮←↑✓✗✕○＋♪◀▶⏎★";
    /** The owner chose these (chess: axe, card box, medal, pen; the pen also for a new chat), so texts keep them as they are. */
    private static final String KEPT = "🪓🗃🏅✒";
    private static final int ALL = 0, LINES = 1, FIRST = 2;

    /** Exchanges the picture characters in one of our own texts for the signs. Never use it on what the owner or Gen wrote. */
    static CharSequence signs(Context c, CharSequence text, float dp) { return exchange(c, text, dp, ALL, null, KEPT); }
    /** Only signs at the beginning of a line, for lists of steps and results: the words behind them can come from a web page. */
    static CharSequence lines(Context c, CharSequence text, float dp) { return exchange(c, text, dp, LINES, null, KEPT); }
    /** The same for a report with 🟢 🟡 🔴: each level has its own shape and its own colour, so it can also be read without seeing colours. */
    static CharSequence levels(Context c, CharSequence text, float dp, Motion.Look look) { return exchange(c, text, dp, LINES, look, KEPT); }
    /** Only a sign at the very beginning: for menus, lists and buttons, because the words behind it can be the owner's. */
    static CharSequence lead(Context c, CharSequence text, float dp) { return exchange(c, text, dp, FIRST, null, KEPT); }
    /** The same for a button or a text view that is there already. */
    static void lead(TextView v, float dp) { v.setText(lead(v.getContext(), v.getText(), dp)); }
    static CharSequence[] lead(Context c, CharSequence[] texts, float dp) { if (texts == null) return null; CharSequence[] r = new CharSequence[texts.length]; for (int i = 0; i < r.length; i++) r[i] = texts[i] == null ? null : lead(c, texts[i], dp); return r; }

    private static CharSequence exchange(Context c, CharSequence text, float dp, int where, Motion.Look look, String kept) {
        SpannableStringBuilder b = new SpannableStringBuilder(text); boolean begin = true;                         // begin: only spaces and signs stand before this place of the line
        for (int i = 0; i < b.length(); ) {
            char at = b.charAt(i); int n = Character.charCount(Character.codePointAt(b, i)); String s = b.subSequence(i, i + n).toString();
            boolean stays = kept.contains(s) || b.getSpans(i, i + n, ReplacementSpan.class).length > 0;        // chosen by the owner · has a drawing of its own already, like YouTube's red sign
            int res = !stays && (begin || where == ALL && IN_TEXT.indexOf(at) < 0) ? forSign(s) : 0;
            if (res == 0) { i += n; begin = at == '\n' ? where != FIRST : begin && at == ' '; if (where == FIRST && !begin) break; continue; }
            int end = i + n; if (end < b.length() && b.charAt(end) == '\uFE0F') end++;
            int sign = end; while (end < b.length() && b.charAt(end) == ' ') end++;
            Mark m = new Mark(c, res, dp, end > sign && end < b.length());
            if (look != null) m.fixed(s.equals("🔴") ? FaceView.signal(look, FaceView.ERROR) : s.equals("🟡") ? FaceView.signal(look, FaceView.WARNING) : s.equals("🟢") ? look.accent : 0);
            Object[] big = b.getSpans(i, i + 1, RelativeSizeSpan.class); b.replace(i, end, " "); mark(b, i, m);
            for (Object o : big) if (b.getSpanStart(o) != i) b.setSpan(o, i, Math.max(i + 1, b.getSpanEnd(o)), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);   // a larger sign stays larger
            begin = end == sign; i++;
        }
        return b;
    }
    /** A sign with a small number at its upper right corner (new notices); 0 shows the sign alone. {@code ground} is the colour behind it. */
    static CharSequence count(Context c, int res, float dp, int number, Motion.Look look, int ground) {
        SpannableStringBuilder b = new SpannableStringBuilder(" "); Mark m = new Mark(c, res, dp, false); if (number > 0) m.number(Integer.toString(Math.min(number, 99)), look, ground, c.getResources().getDisplayMetrics());
        mark(b, 0, m); return b;
    }
    private static void mark(SpannableStringBuilder b, int at, Mark m) { b.setSpan(m, at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE); }

    /** A text view for our own short texts (never for what somebody wrote): whenever its text changes, picture characters at the beginning of a line become signs that fit the letters. */
    static final class Label extends TextView {
        private final boolean every;
        Label(Context c) { this(c, false); }
        /** every = also the signs that the owner chose, for a place where all neighbours are drawn signs. */
        Label(Context c, boolean every) { super(c); this.every = every; }
        @Override public void setText(CharSequence t, BufferType type) { super.setText(t == null ? null : exchange(getContext(), t, 0f, LINES, null, every ? "" : KEPT), type); }
    }

    private static final SparseArray<Drawable> DRAWN = new SparseArray<>();                                         // main thread only
    /** For views that draw their words themselves: like Canvas.drawText with the start of the text at x, but a picture character at the beginning is drawn as its sign. It keeps the place of the old one, so nothing has to be measured anew. */
    static void draw(Context c, Canvas to, String text, float x, float y, Paint p) {
        int end = text.isEmpty() ? 0 : Character.charCount(text.codePointAt(0)), res = end == 0 || KEPT.contains(text.substring(0, end)) ? 0 : forSign(text.substring(0, end)); if (res == 0) { to.drawText(text, x, y, p); return; }
        while (end < text.length() && (text.charAt(end) == '\uFE0F' || text.charAt(end) == ' ')) end++;
        Drawable d = DRAWN.get(res); if (d == null) DRAWN.put(res, d = c.getDrawable(res).mutate());
        float s = 1.3f * p.getTextSize(); int l = Math.round(x), t = Math.round(y + Mark.middle(p) - s / 2f); d.setBounds(l, t, l + Math.round(s), t + Math.round(s)); d.setTint(p.getColor()); d.draw(to);
        to.drawText(text, end, text.length(), x + p.measureText(text, 0, end), y, p);
    }

    /** One sign becomes another: the old one shrinks away, the new one springs up in the same place. */
    static void swap(ImageView v, int res, int color, float dp) {
        Drawable next = sized(of(v.getContext(), res, color, dp)); v.animate().cancel();
        if (Motion.off(v.getContext()) || !v.isShown()) { v.setScaleX(1f); v.setScaleY(1f); v.setImageDrawable(next); return; }
        v.animate().scaleX(0.6f).scaleY(0.6f).setDuration(70).setInterpolator(new AccelerateInterpolator()).withEndAction(() -> {
            v.setImageDrawable(next); v.animate().scaleX(1f).scaleY(1f).setDuration(200).setInterpolator(new OvershootInterpolator(2f)).start();
        }).start();
    }

    /**
     * Plays a moving sign (ic_av_...) and leaves the still one behind. While {@code again} says yes another round follows,
     * so it always ends in its resting picture. Without animations only the still sign is shown.
     */
    static void play(ImageView v, int moving, int still, int color, float dp, BooleanSupplier again) {
        Drawable rest = sized(of(v.getContext(), still, color, dp));
        if (Motion.off(v.getContext())) { v.setImageDrawable(rest); return; }
        AnimatedVectorDrawable a = (AnimatedVectorDrawable) of(v.getContext(), moving, color, dp); Drawable shown = sized(a); v.setImageDrawable(shown);
        a.registerAnimationCallback(new Animatable2.AnimationCallback() {
            @Override public void onAnimationEnd(Drawable d) {
                if (v.getDrawable() != shown) return;                              // another sign stands there now
                if (again != null && v.isShown() && again.getAsBoolean()) a.start(); else v.setImageDrawable(rest);
            }
        });
        a.start();
    }

    /** A sign inside a line: in the colour of the text, centred on its capital letters. */
    private static final class Mark extends ReplacementSpan {
        private final Drawable d; private final boolean word, fits; private final float unit; private int shade = 0xFFFFFFFF, own;
        private String number; private Paint pill; private int accent, ink, ground;
        Mark(Context c, int res, float dp, boolean word) { d = of(c, res, 0xFFFFFFFF, dp); this.word = word; fits = dp == 0f; unit = c.getResources().getDisplayMetrics().density; }
        /** A colour of its own instead of the colour of the text; 0 = the colour of the text. */
        void fixed(int color) { own = color; }
        /** Without a fixed size a sign is 1.3 times as high as the size of the letters, in steps of 2 dp, at most 28 dp: 16 dp beside 12 sp, 20 beside 15, 28 beside 22. */
        private int size(Paint p) { if (fits) { int px = Math.round(Math.min(14, Math.round(p.getTextSize() * 0.65f / unit)) * 2 * unit); if (px != d.getBounds().width()) d.setBounds(0, 0, px, px); } return d.getBounds().width(); }
        /** A pill 16 dp high with a number of 11 sp; a rim of 2 dp in the colour of the ground keeps it apart from the sign. */
        void number(String n, Motion.Look look, int ground, DisplayMetrics m) {
            number = n; accent = look.accent; ink = look.onAccent; this.ground = ground; pill = Motion.paint(); pill.setTextAlign(Paint.Align.CENTER); pill.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); pill.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, m));
        }
        /** Middle of a capital letter above the baseline: Roboto's capitals are 0.711 of the text size high. */
        private static float middle(Paint p) { return -0.3555f * p.getTextSize(); }
        @Override public int getSize(Paint p, CharSequence t, int from, int to, Paint.FontMetricsInt f) {
            int s = size(p);
            if (f != null) {
                float half = s / 2f; int up = (int) Math.floor(middle(p) - half), down = (int) Math.ceil(middle(p) + half);
                f.ascent = Math.min(f.ascent, up); f.top = Math.min(f.top, up); f.descent = Math.max(f.descent, down); f.bottom = Math.max(f.bottom, down);
            }
            return s + (word ? Math.round(s * 0.4f) : 0);
        }
        @Override public void draw(Canvas c, CharSequence t, int from, int to, float x, int top, int y, int bottom, Paint p) {
            size(p); int color = own != 0 ? own : p.getColor(); if (shade != color) { shade = color; d.setTint(shade); }
            c.save(); c.translate(Math.round(x), Math.round(y + middle(p) - d.getBounds().height() / 2f)); d.draw(c);
            if (number != null) {
                float h = 16f * unit, w = Math.max(h, pill.measureText(number) + 8f * unit), l = d.getBounds().width() * 0.5f + unit, t0 = -4f * unit, r = 2f * unit;
                pill.setColor(ground); c.drawRoundRect(l - r, t0 - r, l + w + r, t0 + h + r, h / 2f + r, h / 2f + r, pill);
                pill.setColor(accent); c.drawRoundRect(l, t0, l + w, t0 + h, h / 2f, h / 2f, pill);
                pill.setColor(ink); c.drawText(number, l + w / 2f, t0 + h / 2f - middle(pill), pill);
            }
            c.restore();
        }
    }

    /** The sign for a picture character of the old look; 0 = no sign, leave the text as it is. */
    static int forSign(String s) {
        switch (s) {
            case "🗃": return R.drawable.ic_archive;
            case "↩": return R.drawable.ic_arrow_counter_clockwise;
            case "←": return R.drawable.ic_arrow_left;
            case "↑": return R.drawable.ic_arrow_up;
            case "🔄": case "⬆": return R.drawable.ic_arrows_clockwise;
            case "⛶": return R.drawable.ic_arrows_out;
            case "🪓": return R.drawable.ic_axe;
            case "💪": return R.drawable.ic_barbell;
            case "🔔": return R.drawable.ic_bell;
            case "🕊": return R.drawable.ic_bird;
            case "📖": return R.drawable.ic_book_open;
            case "📚": return R.drawable.ic_books;
            case "🥊": return R.drawable.ic_boxing_glove;
            case "🧠": return R.drawable.ic_brain;
            case "🧹": return R.drawable.ic_broom;
            case "🗓": return R.drawable.ic_calendar_blank;
            case "📷": return R.drawable.ic_camera;
            case "🏰": case "🏯": return R.drawable.ic_castle_turret;
            case "💬": return R.drawable.ic_chat_circle;
            case "✓": return R.drawable.ic_check;
            case "✅": case "🟢": return R.drawable.ic_check_circle;
            case "♟": return R.drawable.ic_chess;
            case "○": case "⭕": return R.drawable.ic_circle;
            case "📋": return R.drawable.ic_clipboard_text;
            case "☁": return R.drawable.ic_cloud;
            case "🌧": return R.drawable.ic_cloud_rain;
            case "🧭": return R.drawable.ic_compass;
            case "👑": return R.drawable.ic_crown;
            case "🤴": return R.drawable.ic_crown_cross;
            case "👸": return R.drawable.ic_crown_simple;
            case "📱": return R.drawable.ic_device_mobile;
            case "💎": return R.drawable.ic_diamond;
            case "🎲": return R.drawable.ic_dice_five;
            case "⋮": return R.drawable.ic_dots_three_vertical;
            case "⬇": case "⤓": return R.drawable.ic_download_simple;
            case "👁": return R.drawable.ic_eye;
            case "👂": return R.drawable.ic_ear;
            case "📄": return R.drawable.ic_file_text;
            case "📑": case "🗂": return R.drawable.ic_files;
            case "🎬": return R.drawable.ic_film_slate;
            case "🎞": return R.drawable.ic_film_strip;
            case "👆": return R.drawable.ic_fingerprint;
            case "🔥": return R.drawable.ic_fire;
            case "🧪": return R.drawable.ic_flask;
            case "💾": return R.drawable.ic_floppy_disk;
            case "📁": return R.drawable.ic_folder;
            case "📂": return R.drawable.ic_folder_open;
            case "👣": return R.drawable.ic_footprints;
            case "🎮": return R.drawable.ic_game_controller;
            case "⚙": return R.drawable.ic_gear_six;
            case "👻": return R.drawable.ic_ghost;
            case "🌐": return R.drawable.ic_globe_simple;
            case "🎓": return R.drawable.ic_graduation_cap;
            case "🏗": return R.drawable.ic_hammer;
            case "☝": return R.drawable.ic_hand_pointing;
            case "🤝": return R.drawable.ic_handshake;
            case "💔": return R.drawable.ic_heart_break;
            case "🩺": return R.drawable.ic_heartbeat;
            case "🐢": return R.drawable.ic_hourglass_low;
            case "⏳": return R.drawable.ic_hourglass_medium;
            case "🏠": return R.drawable.ic_house;
            case "🖼": return R.drawable.ic_image;
            case "ℹ": return R.drawable.ic_info;
            case "⏎": return R.drawable.ic_key_return;
            case "🍂": return R.drawable.ic_leaf;
            case "💡": return R.drawable.ic_lightbulb;
            case "⚡": return R.drawable.ic_lightning;
            case "🔗": return R.drawable.ic_link_simple;
            case "☰": return R.drawable.ic_list;
            case "🗒": return R.drawable.ic_list_checks;
            case "🔐": return R.drawable.ic_lock_key;
            case "🔒": return R.drawable.ic_lock_simple;
            case "🔎": case "🔍": return R.drawable.ic_magnifying_glass;
            case "🎭": return R.drawable.ic_mask_happy;
            case "🏅": return R.drawable.ic_medal;
            case "📣": return R.drawable.ic_megaphone;
            case "🎤": case "🎙": return R.drawable.ic_microphone;
            case "📺": return R.drawable.ic_monitor_play;
            case "🙈": return R.drawable.ic_moon_stars;
            case "♪": return R.drawable.ic_music_note;
            case "🎵": return R.drawable.ic_music_notes;
            case "📝": return R.drawable.ic_note;
            case "✒": return R.drawable.ic_note_pencil;
            case "📔": return R.drawable.ic_notebook;
            case "📦": return R.drawable.ic_package;
            case "🎨": return R.drawable.ic_palette;
            case "📎": return R.drawable.ic_paperclip;
            case "⏸": return R.drawable.ic_pause_on;
            case "☮": return R.drawable.ic_peace;
            case "✏": return R.drawable.ic_pencil_simple;
            case "🚶": return R.drawable.ic_person_simple_walk;
            case "🌱": return R.drawable.ic_plant;
            case "◀": return R.drawable.ic_play_back_on;
            case "▶": return R.drawable.ic_play_on;
            case "🔌": return R.drawable.ic_plug;
            case "＋": return R.drawable.ic_plus;
            case "📌": return R.drawable.ic_push_pin;
            case "🧩": return R.drawable.ic_puzzle_piece;
            case "🌈": return R.drawable.ic_rainbow;
            case "🔁": return R.drawable.ic_repeat;
            case "🤖": return R.drawable.ic_robot;
            case "🚀": return R.drawable.ic_rocket_launch;
            case "📜": return R.drawable.ic_scroll;
            case "💽": return R.drawable.ic_sd_card;
            case "📤": return R.drawable.ic_share_network;
            case "🛡": return R.drawable.ic_shield;
            case "⏮": return R.drawable.ic_skip_back_on;
            case "⏭": return R.drawable.ic_skip_forward_on;
            case "☠": return R.drawable.ic_skull;
            case "🧊": return R.drawable.ic_snowflake;
            case "✨": return R.drawable.ic_sparkle;
            case "🔊": return R.drawable.ic_speaker_high;
            case "🔇": return R.drawable.ic_speaker_slash;
            case "★": case "⭐": return R.drawable.ic_star;
            case "🌅": return R.drawable.ic_sun_horizon;
            case "⚔": case "🗡": return R.drawable.ic_sword;
            case "🎯": return R.drawable.ic_target;
            case "👎": return R.drawable.ic_thumbs_down;
            case "👍": return R.drawable.ic_thumbs_up;
            case "⏱": return R.drawable.ic_timer;
            case "🧰": return R.drawable.ic_toolbox;
            case "🌍": return R.drawable.ic_translate;
            case "🗑": return R.drawable.ic_trash;
            case "🏆": return R.drawable.ic_trophy;
            case "🪞": return R.drawable.ic_user_focus;
            case "👥": return R.drawable.ic_users;
            case "🧱": return R.drawable.ic_wall;
            case "⚠": return R.drawable.ic_warning;
            case "🟡": return R.drawable.ic_warning_circle;
            case "🔴": return R.drawable.ic_warning_on;
            case "🛠": return R.drawable.ic_wrench;
            case "✗": case "✕": case "✖": case "❌": return R.drawable.ic_x;
            default: return 0;
        }
    }
}
