package org.genesis.preview;

import android.app.Activity;
import android.app.Dialog;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Update 70: Tic Tac Toe inside Gen, against her (three strengths) or against a friend on this phone, on boards of 3, 4 or 5 squares a side.
 * Everything runs on the phone. The score is kept between visits.
 */
final class TicTacScreen {
    private TicTacScreen() {}
    private static final int TEXT = 0xFFF1EEFB, SECOND = 0xFFB3ABDD, INK = 0xFF1D1546, GOLD = 0xFFFFD75A, CROSS = 0xFFB39DFF, RING = 0xFF5BE3B0;
    /** Update 78: the colours of the gliding choices: a dark hollow in the violet page, and the colour of her crosses. */
    private static final Motion.Look LOOK = new Motion.Look(false, 0xFF1C1740, 0xFF3A3170, 0x33FFFFFF, TEXT, 0xFFD9D2FF, CROSS, INK, 0x3DFFFFFF);

    static void open(final Activity a) {
        if (a == null || a.isFinishing()) return;
        final Dialog dialog = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        final Game g = new Game(a, dialog);
        dialog.setContentView(g.frame); MusicScreen.insets(g.frame);
        Window w = dialog.getWindow();
        if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(0xFF0E0B22)); }
        Viewer.immerse(w); Viewer.track(dialog, true);
        Motion.quiet = true;   // Update 78: no vibration in Tic Tac Toe
        dialog.setOnDismissListener(d -> { Motion.quiet = false; g.closed = true; g.token++; g.ui.removeCallbacksAndMessages(null); Viewer.track(dialog, false); });
        Origin.page(dialog); dialog.show(); g.round(false);
    }

    private static final class Game {
        final Activity a; final Dialog dialog; final FrameLayout frame; final SharedPreferences prefs; final Handler ui = new Handler(Looper.getMainLooper()); final java.util.Random random = new java.util.Random();
        TicTacRules t; boolean friend, closed, thinking, counted; int level, size, starter = 1, token, last = -1; long lastAt, wonAt;
        final TextView status, score; final Board board; final PillTabs who, levels, sizes; final TextView levelWord; final HoldButton clear;

        Game(Activity a, Dialog dialog) {
            this.a = a; this.dialog = dialog; prefs = a.getSharedPreferences("genesis_tictac", Activity.MODE_PRIVATE);
            friend = prefs.getBoolean("friend", false); level = Math.max(0, Math.min(2, prefs.getInt("level", 1))); size = Math.max(3, Math.min(5, prefs.getInt("size", 3)));
            frame = new FrameLayout(a); frame.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF2E2566, 0xFF1A1540, 0xFF0E0B22}));
            LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(14), dp(10), dp(14), dp(12)); root.setClipChildren(false); root.setClipToPadding(false); frame.addView(root);
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL); top.addView(label("Tic Tac Toe", 26, TEXT, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            GenIcon close = new GenIcon(a, GenIcon.CLOSE, TEXT).inset(0.27f); close.setBackground(glass(dp(23))); close.setContentDescription(Lang.t("Close", "Schließen")); close.setOnClickListener(v -> dialog.dismiss()); top.addView(close, new LinearLayout.LayoutParams(dp(46), dp(46))); root.addView(top);

            root.addView(word(Lang.t("Opponent", "Gegner")));
            // Update 78: each choice is made once and stays; a tap only lets the pill glide. A tap on what is already chosen no longer starts the round again.
            who = new PillTabs(a, LOOK, new String[]{"Gen", Lang.t("Friend on this phone", "Freund an diesem Handy")}, friend ? 1 : 0, i -> { friend = i == 1; changed(); }); root.addView(who);
            levelWord = word(Lang.t("Her strength", "Ihre Stärke")); root.addView(levelWord);
            String[] names = {Lang.t("Easy", "Leicht"), Lang.t("Medium", "Mittel"), Lang.t("Hard", "Schwer")};
            levels = new PillTabs(a, LOOK, names, level, i -> { level = i; changed(); }); root.addView(levels);
            root.addView(word(Lang.t("Board", "Brett")));
            String[] boards = new String[3]; for (int i = 0; i < 3; i++) { int n = i + 3; boards[i] = n + "×" + n + " · " + (n == 3 ? 3 : 4) + Lang.t(" in a row", " in Reihe"); }
            sizes = new PillTabs(a, LOOK, boards, size - 3, i -> { size = i + 3; changed(); }); root.addView(sizes);

            score = label("", 15, TEXT, true); score.setGravity(Gravity.CENTER); score.setPadding(0, dp(14), 0, dp(2)); root.addView(score);
            status = label("", 16, SECOND, false); status.setGravity(Gravity.CENTER); status.setMinLines(2); status.setPadding(0, dp(2), 0, dp(6)); root.addView(status);
            FrameLayout room = new FrameLayout(a); board = new Board(this); room.addView(board, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
            root.addView(room, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            LinearLayout keys = new LinearLayout(a); keys.setPadding(0, dp(10), 0, 0); keys.setBaselineAligned(false); keys.setClipChildren(false); keys.setClipToPadding(false);      // both keys at one height, with room for the small bounce of the held one
            TextView again = chip(Lang.t("New round", "Neue Runde"), v -> round(true)); GradientDrawable gold = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFE98A, 0xFFF2C230, 0xFFD99A12}); gold.setCornerRadius(dp(26)); again.setBackground(gold); again.setTextColor(0xFF3A2800); again.setTextSize(16);
            // Update 78: a score that is gone stays gone, so this one is held.
            clear = new HoldButton(a, LOOK, Lang.t("Hold to reset score", "Halten: Bilanz löschen"), Lang.t("Score reset", "Bilanz gelöscht"), this::forgetScore).icon(false).shape(0, 26); clear.setPadding(dp(12), 0, dp(12), 0); clear.setContentDescription(Lang.t("Reset score", "Bilanz löschen"));
            float wide = a.getResources().getDisplayMetrics().widthPixels - dp(38), need = Math.min(wide * 0.6f, clear.getPaint().measureText(clear.getText().toString()) * 0.8f + dp(26));      // big writing on a small phone: the longer words get more of the row
            keys.addView(again, new LinearLayout.LayoutParams(0, dp(52), 1)); LinearLayout.LayoutParams cl = new LinearLayout.LayoutParams(0, dp(52), Math.max(1f, need / (wide - need))); cl.setMargins(dp(10), 0, 0, 0); keys.addView(clear, cl); root.addView(keys);
        }

        int dp(float n) { return Math.round(n * a.getResources().getDisplayMetrics().density); }
        TextView label(String text, float size, int colour, boolean bold) { TextView v = new TextView(a); v.setText(text); v.setTextSize(size); v.setTextColor(colour); if (bold) v.setTypeface(Typeface.DEFAULT_BOLD); return v; }
        TextView word(String text) { TextView v = label(text.toUpperCase(java.util.Locale.ROOT), 11, SECOND, true); v.setLetterSpacing(0.12f); v.setPadding(dp(4), dp(10), 0, dp(4)); return v; }
        GradientDrawable glass(float radius) { GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x26FFFFFF, 0x0DFFFFFF}); d.setCornerRadius(radius); d.setStroke(Math.max(1, dp(1)), 0x26FFFFFF); return d; }
        TextView chip(String text, View.OnClickListener tap) { TextView v = label(text, 14, TEXT, true); v.setGravity(Gravity.CENTER); v.setSingleLine(true); v.setPadding(dp(8), 0, dp(8), 0); v.setOnClickListener(tap); v.setBackground(glass(dp(22))); return v; }
        /** The score is kept apart for each opponent, strength and board. */
        String key(String what) { return what + (friend ? "f" : "g" + level) + size; }
        boolean scored() { return prefs.getInt(key("x"), 0) + prefs.getInt(key("o"), 0) + prefs.getInt(key("d"), 0) > 0; }
        void forgetScore() { prefs.edit().remove(key("x")).remove(key("o")).remove(key("d")).apply(); refresh(); ui.postDelayed(this::resetReady, 1500); }
        /** The button has said long enough that the score is gone: its own words come back. */
        void resetReady() { if (closed || !clear.confirmed()) return; clear.again(); clear.setContentDescription(Lang.t("Reset score", "Bilanz löschen")); refresh(); }
        void changed() { resetReady(); prefs.edit().putBoolean("friend", friend).putInt("level", level).putInt("size", size).apply(); starter = 1; round(false); }

        /** Starts a round. The one who begins changes from round to round. */
        void round(boolean swap) {
            if (closed) return; token++; thinking = false; counted = false; last = -1; wonAt = 0; if (swap) starter = -starter;
            t = new TicTacRules(size); t.side = starter; refresh(); board.invalidate();
            if (!friend && t.side == -1) think();
        }
        void tap(int at) { if (closed || thinking || t.over() || (!friend && t.side != 1)) return; if (!t.play(at)) return; placed(at); if (!t.over() && !friend) think(); }
        void placed(int at) { last = at; lastAt = android.os.SystemClock.uptimeMillis(); if (t.row() != null) wonAt = lastAt + 220; refresh(); board.invalidate(); }
        /** Gen chooses her square in the background and sets it after a short moment, so the game has a calm rhythm. */
        void think() {
            thinking = true; refresh(); final int mine = token, lv = level; final TicTacRules copy = new TicTacRules(size); System.arraycopy(t.cells, 0, copy.cells, 0, t.cells.length); copy.side = t.side; copy.count = t.count; final long began = android.os.SystemClock.uptimeMillis();
            new Thread(() -> { int m = -1; try { m = copy.choose(lv, random); } catch (RuntimeException ignored) {} final int at = m;
                ui.postDelayed(() -> { if (closed || token != mine) return; thinking = false; if (at >= 0 && t.play(at)) placed(at); else refresh(); }, Math.max(0, 450 - (android.os.SystemClock.uptimeMillis() - began)));
            }, "gen-tictac").start();
        }
        void refresh() {
            if (closed || t == null) return;
            levels.setVisibility(friend ? View.GONE : View.VISIBLE); levelWord.setVisibility(friend ? View.GONE : View.VISIBLE);
            int w = t.winner();
            if (t.over() && !counted) { counted = true; String k = key(w == 1 ? "x" : w == -1 ? "o" : "d"); prefs.edit().putInt(k, prefs.getInt(k, 0) + 1).apply(); }
            score.setText((friend ? "X " : Lang.t("You ", "Du ")) + prefs.getInt(key("x"), 0) + "   ·   " + Lang.t("Draws ", "Remis ") + prefs.getInt(key("d"), 0) + "   ·   " + (friend ? "O " : "Gen ") + prefs.getInt(key("o"), 0));
            clear.setEnabled(clear.confirmed() || scored());      // nothing to reset: the button rests
            String line;
            if (w != 0) line = friend ? (w == 1 ? Lang.t("X wins!", "X gewinnt!") : Lang.t("O wins!", "O gewinnt!")) : w == 1 ? Lang.t("You won!", "Du hast gewonnen!") : Lang.t("I won this round.", "Diese Runde geht an mich.");
            else if (t.full()) line = Lang.t("Draw.", "Unentschieden.") + (size == 3 && !friend && level == TicTacRules.HARD ? "\n" + Lang.t("On 3×3 a draw is the best anyone can get against careful play.", "Auf 3×3 ist ein Remis das Beste, was man gegen sorgfältiges Spiel erreichen kann.") : "");
            else if (friend) line = (t.side == 1 ? Lang.t("X to move", "X ist am Zug") : Lang.t("O to move", "O ist am Zug")) + (t.count == 0 ? "\n" + Lang.t("Take turns on this phone.", "Wechselt euch an diesem Handy ab.") : "");
            else line = thinking ? Lang.t("I am thinking…", "Ich denke nach…") : t.side == 1 ? Lang.t("Your turn. You are X.", "Du bist dran. Du bist X.") + (t.count == 0 ? "\n" + Lang.t("You begin this round.", "Du beginnst diese Runde.") : "") : Lang.t("My turn.", "Ich bin dran.");
            status.setText(line); status.setTextColor(w != 0 ? GOLD : SECOND);
        }
    }

    /** The board: a square with a soft grid. Marks are drawn stroke by stroke when they are set, and the winning row gets a gold line. */
    private static final class Board extends View {
        final Game g; final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        Board(Game g) { super(g.a); this.g = g; p.setStrokeCap(Paint.Cap.ROUND); }
        @Override protected void onMeasure(int w, int h) { int side = Math.min(MeasureSpec.getSize(w), MeasureSpec.getSize(h)); int exact = MeasureSpec.makeMeasureSpec(Math.max(0, Math.min(side, g.dp(460))), MeasureSpec.EXACTLY); super.onMeasure(exact, exact); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_UP && g.t != null) { int n = g.t.n; float cell = getWidth() / (float) n; int c = (int) (e.getX() / cell), r = (int) (e.getY() / cell); if (c >= 0 && c < n && r >= 0 && r < n) g.tap(r * n + c); }
            return true;
        }
        @Override protected void onDraw(Canvas c) {
            if (g.t == null) return; int n = g.t.n; float w = getWidth(), cell = w / n, pad = cell * 0.24f; long now = android.os.SystemClock.uptimeMillis(); boolean moving = false;
            p.setStyle(Paint.Style.FILL); p.setColor(0x1AFFFFFF); c.drawRoundRect(0, 0, w, w, g.dp(22), g.dp(22), p);
            p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(g.dp(3)); p.setColor(0x55FFFFFF);
            for (int i = 1; i < n; i++) { c.drawLine(cell * i, g.dp(14), cell * i, w - g.dp(14), p); c.drawLine(g.dp(14), cell * i, w - g.dp(14), cell * i, p); }
            p.setStrokeWidth(Math.max(g.dp(4), cell * 0.1f));
            for (int i = 0; i < g.t.cells.length; i++) {
                int v = g.t.cells[i]; if (v == 0) continue; float x = (i % n) * cell, y = (i / n) * cell, grow = 1f;
                if (i == g.last) { grow = Math.min(1f, (now - g.lastAt) / 200f); if (grow < 1f) moving = true; }
                if (v == 1) {
                    p.setColor(CROSS); float a1 = Math.min(1f, grow * 2f), a2 = Math.max(0f, grow * 2f - 1f), x0 = x + pad, y0 = y + pad, x1 = x + cell - pad, y1 = y + cell - pad;
                    c.drawLine(x0, y0, x0 + (x1 - x0) * a1, y0 + (y1 - y0) * a1, p); if (a2 > 0) c.drawLine(x1, y0, x1 + (x0 - x1) * a2, y0 + (y1 - y0) * a2, p);
                } else { p.setColor(RING); c.drawArc(x + pad, y + pad, x + cell - pad, y + cell - pad, -90, 360 * grow, false, p); }
            }
            int[] row = g.t.row();
            if (row != null && g.wonAt > 0) {
                float grow = Math.max(0f, Math.min(1f, (now - g.wonAt) / 300f)); if (grow < 1f) moving = true;
                int from = row[0], to = row[row.length - 1]; float x0 = (from % n + 0.5f) * cell, y0 = (from / n + 0.5f) * cell, x1 = (to % n + 0.5f) * cell, y1 = (to / n + 0.5f) * cell;
                p.setColor(GOLD); p.setStrokeWidth(Math.max(g.dp(5), cell * 0.09f)); c.drawLine(x0, y0, x0 + (x1 - x0) * grow, y0 + (y1 - y0) * grow, p);
            }
            if (moving) postInvalidateOnAnimation();
        }
    }
}
