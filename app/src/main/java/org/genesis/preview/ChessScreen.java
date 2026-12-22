package org.genesis.preview;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Update 58: chess against Gen, fully offline. The rules are in ChessRules, her choice of moves in ChessBrain
 * (both tested on the host); this class is only the screen. A start page (side, strength, board colour, piece
 * set, rules), the game (board, take-back, hint, sounds) and, after a game, rematch and a look back through
 * the moves. The game and the chosen look are kept on the phone, so closing loses nothing.
 * Nothing here uses the network, the language model or any private data.
 */
final class ChessScreen {
    private ChessScreen() {}
    static final String PREF = "genesis_chess";
    private static final int BG = 0xFF0E0D14, PANEL = 0xFF17161D, TEXT = 0xFFEDEAF7, SECOND = 0xFF9A96AB, ACCENT = 0xFFB39DFF, EDGE = 0xFF6A5AAE;

    static String levelName(int level) {
        switch (level) {
            case 1: return Lang.t("Beginner: I make many mistakes.", "Anfänger: Ich mache viele Fehler.");
            case 2: return Lang.t("Easy: I look two moves ahead.", "Leicht: Ich schaue zwei Züge voraus.");
            case 3: return Lang.t("Medium: I look three moves ahead.", "Mittel: Ich schaue drei Züge voraus.");
            case 4: return Lang.t("Strong: I think up to 1.5 seconds.", "Stark: Ich denke bis zu 1,5 Sekunden.");
            default: return Lang.t("Strongest: I think up to 4 seconds.", "Am stärksten: Ich denke bis zu 4 Sekunden.");
        }
    }

    /** A row of pictures to swipe through; the one in the middle is chosen. Used for the board colour and the piece set. */
    private static final class Strip extends HorizontalScrollView {
        interface Painter { void paint(Canvas c, int index, float w, float h); }
        interface Chosen { void chosen(int index); }
        final LinearLayout row; final int step, count; int selected; Chosen chosen; private int lastX = -1;
        private final Runnable settle = new Runnable() { @Override public void run() { if (getScrollX() != lastX) { lastX = getScrollX(); postDelayed(this, 70); } else smoothScrollTo(selected * step, 0); } };

        Strip(Context c, int count, int item, int gap, int start, final Painter painter) {
            super(c); this.count = count; step = item + 2 * gap; selected = start;
            setHorizontalScrollBarEnabled(false); setOverScrollMode(OVER_SCROLL_NEVER); setClipChildren(false); setClipToPadding(false);
            row = new LinearLayout(c); row.setClipChildren(false); row.setClipToPadding(false);
            for (int i = 0; i < count; i++) {
                final int index = i;
                View v = new View(c) { @Override protected void onDraw(Canvas canvas) { painter.paint(canvas, index, getWidth(), getHeight()); } };
                v.setOnClickListener(x -> go(index, true));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(item, item); lp.setMargins(gap, gap * 2, gap, gap * 2); row.addView(v, lp);
            }
            addView(row);
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            super.onSizeChanged(w, h, ow, oh); int pad = Math.max(0, (w - step) / 2); row.setPadding(pad, 0, pad, 0);
            post(() -> { scrollTo(selected * step, 0); look(); });
        }

        private void look() {
            float at = getScrollX() / (float) step;
            for (int i = 0; i < count; i++) { float far = Math.min(1, Math.abs(i - at)), s = 1.12f - 0.34f * far; View v = row.getChildAt(i); v.setScaleX(s); v.setScaleY(s); v.setAlpha(1f - 0.4f * far); }
        }

        @Override protected void onScrollChanged(int l, int t, int ol, int ot) {
            super.onScrollChanged(l, t, ol, ot); look();
            int now = Math.max(0, Math.min(count - 1, Math.round(l / (float) step)));
            if (now != selected) { selected = now; if (chosen != null) chosen.chosen(now); }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            boolean used = super.onTouchEvent(e);
            if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) { lastX = -1; removeCallbacks(settle); postDelayed(settle, 70); }
            return used;
        }

        void go(int index, boolean smooth) { removeCallbacks(settle); if (smooth) smoothScrollTo(index * step, 0); else scrollTo(index * step, 0); }
        void repaint() { for (int i = 0; i < count; i++) row.getChildAt(i).invalidate(); }
    }

    /** Everything one open chess screen knows. */
    private static final class Game {
        final Activity a; final SharedPreferences prefs; final Handler ui = new Handler(Looper.getMainLooper()); final Dialog dialog; final FrameLayout frame; final ChessSound sound = new ChessSound();
        ChessRules board = new ChessRules(), shown; final List<String> sans = new ArrayList<>();
        int human = 1, side = 1, level = 2, look = 0, set = 3, selected = -1, hintFrom = -1, hintTo = -1, token, review = -1;
        boolean original, thinking, closed, helped, counted, inGame, atMenu;
        ChessBrain brain; final int[] targets = new int[64]; int targetCount;
        BoardView view; TextView status, moves; ScrollView movesScroll; final TextView[] keys = new TextView[4];

        Game(Activity a, Dialog dialog) { this.a = a; this.dialog = dialog; prefs = a.getSharedPreferences(PREF, Context.MODE_PRIVATE); frame = new FrameLayout(a); frame.setBackgroundColor(BG); }

        int dp(float n) { return Math.round(n * a.getResources().getDisplayMetrics().density); }
        int boardIndex() { return original ? ChessArt.ORIGINAL : look; }
        Bitmap art(int piece) { return ChessArt.piece(a, set, boardIndex(), piece); }

        void load() {
            human = prefs.getInt("human", 1) == -1 ? -1 : 1; side = prefs.getInt("side", 1); level = Math.max(1, Math.min(ChessBrain.LEVELS, prefs.getInt("level", 2)));
            look = Math.max(0, Math.min(ChessTint.BOARDS - 1, prefs.getInt("board", 0))); set = Math.max(0, Math.min(ChessTint.SETS.length - 1, prefs.getInt("set", 3)));
            original = prefs.getBoolean("original", false); sound.on = prefs.getBoolean("sound", true);
            helped = prefs.getBoolean("helped", false); counted = prefs.getBoolean("counted", false);
            board = new ChessRules(); sans.clear();
            for (String part : prefs.getString("moves", "").split(",")) {
                if (part.isEmpty()) continue;
                int m; try { m = Integer.parseInt(part); } catch (NumberFormatException e) { break; }
                if (!board.legalList().contains(m)) break;      // a damaged save ends at the last good move
                sans.add(board.san(m)); board.make(m);
            }
        }

        void save() {
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < board.ply; i++) { if (i > 0) out.append(','); out.append(board.moveAt(i)); }
            prefs.edit().putString("moves", out.toString()).putInt("human", human).putInt("side", side).putInt("level", level).putInt("board", look).putInt("set", set)
                .putBoolean("original", original).putBoolean("sound", sound.on).putBoolean("helped", helped).putBoolean("counted", counted).apply();
        }

        /** A second board with the same game: for her to think on, or to look back at an earlier move. */
        ChessRules copy(int plies) { ChessRules c = new ChessRules(); for (int i = 0; i < plies; i++) c.make(board.moveAt(i)); return c; }

        void stopThinking() { token++; thinking = false; if (brain != null) brain.cancel(); }

        void newGame() {
            stopThinking(); human = side == 0 ? ((System.nanoTime() & 1) == 0 ? 1 : -1) : side; board = new ChessRules(); sans.clear(); selected = -1; targetCount = 0; hintFrom = hintTo = -1; helped = false; counted = false; review = -1; shown = null;
            save(); showGame(); if (board.side != human) think();
        }

        void select(int s) {
            selected = -1; targetCount = 0;
            if (s < 0 || board.sq[s] * human <= 0) return;
            int[] m = new int[256]; int n = board.legal(m);
            for (int i = 0; i < n; i++) if (ChessRules.from(m[i]) == s && (targetCount == 0 || targets[targetCount - 1] != ChessRules.to(m[i]))) targets[targetCount++] = ChessRules.to(m[i]);
            if (targetCount > 0) selected = s;
        }

        boolean target(int s) { for (int i = 0; i < targetCount; i++) if (targets[i] == s) return true; return false; }

        void tap(int s) {
            if (closed || thinking || review >= 0 || board.side != human || board.status() != ChessRules.PLAYING) return;
            hintFrom = hintTo = -1;
            if (selected >= 0 && target(s)) {
                final int from = selected; final boolean promotes = Math.abs(board.sq[from]) == ChessRules.P && ((s >> 3) == 7 || (s >> 3) == 0);
                if (!promotes) { play(board.find(from, s, 0)); return; }
                final int[] kinds = {ChessRules.Q, ChessRules.R, ChessRules.B, ChessRules.N};
                DialogStyle.builder(a).setTitle(Lang.t("Promote the pawn to", "Bauer umwandeln in"))
                    .setItems(new String[]{Lang.t("Queen", "Dame"), Lang.t("Rook", "Turm"), Lang.t("Bishop", "Läufer"), Lang.t("Knight", "Springer")}, (d, i) -> play(board.find(from, s, kinds[i]))).show();
                return;
            }
            select(s); view.invalidate();
        }

        void play(int m) {
            if (m == 0 || closed) return;
            boolean takes = board.sq[ChessRules.to(m)] != 0 || (ChessRules.flags(m) & ChessRules.F_EP) != 0;
            sans.add(board.san(m)); board.make(m); selected = -1; targetCount = 0;
            int state = board.status(); sound.play(state != ChessRules.PLAYING ? ChessSound.END : board.inCheck() ? ChessSound.CHECK : takes ? ChessSound.CAPTURE : ChessSound.MOVE);
            save(); refresh();
            if (state == ChessRules.PLAYING && board.side != human) think();
        }

        void think() {
            if (closed || board.status() != ChessRules.PLAYING) return;
            thinking = true; final int mine = ++token; final ChessBrain b = new ChessBrain(copy(board.ply), System.nanoTime()); brain = b; final int lv = level;
            refresh();
            Thread t = new Thread(() -> {
                long began = System.nanoTime(); int m = 0;
                try { m = b.choose(lv); } catch (RuntimeException e) { DiagLog.add("chess", "her move failed: " + e.getClass().getSimpleName()); }
                long wait = 450 - (System.nanoTime() - began) / 1000000L;      // a move that comes at once is hard to follow
                if (wait > 0) try { Thread.sleep(wait); } catch (InterruptedException ignored) {}
                final int found = m;
                ui.post(() -> { if (closed || mine != token) return; thinking = false; if (found != 0 && board.legalList().contains(found)) play(found); else refresh(); });
            }, "genesis-chess");
            t.setPriority(Thread.NORM_PRIORITY - 1); t.start();
        }

        void undo() {
            if (closed || board.ply == 0) return;
            stopThinking();
            // Back to the owner's last own turn: her answer and the owner's move before it.
            do { board.unmake(); sans.remove(sans.size() - 1); } while (board.ply > 0 && board.side != human);
            selected = -1; targetCount = 0; hintFrom = hintTo = -1; helped = true; save(); refresh();
            if (board.side != human) think();
        }

        void hint() {
            if (closed || thinking || board.side != human || board.status() != ChessRules.PLAYING) return;
            thinking = true; helped = true; final int mine = ++token; final ChessBrain b = new ChessBrain(copy(board.ply), System.nanoTime()); brain = b; refresh();
            status.setText(Lang.t("I look for a good move for you…", "Ich suche einen guten Zug für dich…"));
            new Thread(() -> {
                int m = 0; try { m = b.choose(6, 1500, 0); } catch (RuntimeException ignored) {}
                final int found = m;
                ui.post(() -> { if (closed || mine != token) return; thinking = false; if (found != 0) { hintFrom = ChessRules.from(found); hintTo = ChessRules.to(found); } save(); refresh(); });
            }, "genesis-chess-hint").start();
        }

        /** After a game: step through it move by move. to = how many moves have been played on the board shown. */
        void lookBack(int to) {
            review = Math.max(0, Math.min(board.ply, to)); shown = copy(review); refresh();
        }

        String score() {
            return Lang.t("Level ", "Stufe ") + level + ": " + prefs.getInt("win" + level, 0) + Lang.t(" won, ", " gewonnen, ") + prefs.getInt("loss" + level, 0) + Lang.t(" lost, ", " verloren, ") + prefs.getInt("draw" + level, 0) + Lang.t(" drawn", " remis");
        }

        void key(int i, String text, View.OnClickListener tap) { keys[i].setText(text); keys[i].setOnClickListener(tap); keys[i].setVisibility(text == null ? View.GONE : View.VISIBLE); }

        void refresh() {
            if (closed || !inGame) return;
            int state = board.status(); String line; boolean over = state != ChessRules.PLAYING;
            if (!over) {
                line = thinking && board.side != human ? Lang.t("I am thinking…", "Ich denke nach…")
                    : (board.side == human ? Lang.t("Your move", "Du bist am Zug") : Lang.t("My move", "Ich bin am Zug")) + (board.inCheck() ? Lang.t(" · check!", " · Schach!") : "")
                      + (hintFrom >= 0 ? Lang.t(" · my idea: ", " · meine Idee: ") + ChessRules.name(hintFrom) + "–" + ChessRules.name(hintTo) : "");
            } else {
                String result; String key;
                if (state == ChessRules.MATE) { boolean won = board.side != human; result = won ? Lang.t("Checkmate. You won!", "Schachmatt. Du hast gewonnen!") : Lang.t("Checkmate. I won.", "Schachmatt. Ich habe gewonnen."); key = won ? "win" : "loss"; }
                else { key = "draw"; result = state == ChessRules.STALEMATE ? Lang.t("Draw: stalemate (no legal move, no check).", "Remis: Patt (kein erlaubter Zug, kein Schach).") : state == ChessRules.DRAW_FIFTY ? Lang.t("Draw: 50 moves without a capture or pawn move.", "Remis: 50 Züge ohne Schlagen oder Bauernzug.") : state == ChessRules.DRAW_REPEAT ? Lang.t("Draw: the same position three times.", "Remis: dreimal dieselbe Stellung.") : Lang.t("Draw: too little material to mate.", "Remis: zu wenig Material zum Mattsetzen."); }
                if (!counted) { counted = true; if (!helped) prefs.edit().putInt(key + level, prefs.getInt(key + level, 0) + 1).apply(); save(); }
                line = review >= 0 ? Lang.t("Looking back: move ", "Rückblick: Zug ") + review + Lang.t(" of ", " von ") + board.ply + (review > 0 ? " · " + sans.get(review - 1) : "") + "\n" + result
                    : result + "\n" + (helped ? Lang.t("Not counted: this game used take-back or a hint. ", "Nicht gezählt: In dieser Partie gab es Zurücknehmen oder einen Tipp. ") : "") + score();
            }
            status.setText(line);
            StringBuilder list = new StringBuilder();
            for (int i = 0; i < sans.size(); i++) { if (i % 2 == 0) list.append(i / 2 + 1).append(". "); list.append(sans.get(i)).append(i % 2 == 0 ? " " : "   "); }
            moves.setText(list.length() == 0 ? (human == 1 ? Lang.t("You play White. Tap a piece, then the square it should go to.", "Du spielst Weiß. Tippe eine Figur an, dann das Zielfeld.") : Lang.t("You play Black. Tap a piece, then the square it should go to.", "Du spielst Schwarz. Tippe eine Figur an, dann das Zielfeld.")) : list.toString().trim());
            if (review < 0) movesScroll.post(() -> movesScroll.fullScroll(View.FOCUS_DOWN));
            if (over) {
                key(0, "◀", v -> lookBack((review < 0 ? board.ply : review) - 1)); key(1, "▶", v -> lookBack((review < 0 ? board.ply : review) + 1));
                key(2, Lang.t("Rematch", "Revanche"), v -> newGame()); key(3, Lang.t("Menu", "Menü"), v -> showMenu());
            } else {
                key(0, Lang.t("Take back", "Zurück"), v -> undo()); key(1, Lang.t("Hint", "Tipp"), v -> hint()); key(2, null, null); key(3, Lang.t("Menu", "Menü"), v -> showMenu());
            }
            view.invalidate();
        }

        TextView label(String text, float size, int colour, boolean bold) {
            TextView t = new TextView(a); t.setText(text); t.setTextSize(size); t.setTextColor(colour); if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t;
        }

        TextView chip(String text, View.OnClickListener tap) {
            TextView t = label(text, 15, ACCENT, true); t.setGravity(Gravity.CENTER); t.setMinHeight(dp(48)); t.setPadding(dp(14), 0, dp(14), 0); t.setOnClickListener(tap); paint(t, false); return t;
        }

        void paint(TextView t, boolean chosen) {
            GradientDrawable edge = new GradientDrawable(); edge.setColor(chosen ? EDGE : PANEL); edge.setCornerRadius(dp(24)); edge.setStroke(Math.max(1, dp(1.5f)), EDGE); t.setBackground(edge); t.setTextColor(chosen ? 0xFFFFFFFF : ACCENT);
        }

        /** A row where exactly one chip is chosen. */
        LinearLayout choice(String[] names, int chosen, final Strip.Chosen pick) {
            LinearLayout row = new LinearLayout(a); final TextView[] all = new TextView[names.length];
            for (int i = 0; i < names.length; i++) {
                final int index = i; all[i] = chip(names[i], v -> { for (int k = 0; k < all.length; k++) paint(all[k], k == index); pick.chosen(index); }); paint(all[i], i == chosen);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1); lp.setMargins(dp(3), 0, dp(3), 0); row.addView(all[i], lp);
            }
            return row;
        }

        void miniBoard(Canvas c, float w, float h, int squares, int light, int dark, float round) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); int layer = c.saveLayer(0, 0, w, h, null);
            float cell = w / squares; for (int y = 0; y < squares; y++) for (int x = 0; x < squares; x++) { p.setColor(((x + y) & 1) == 0 ? light : dark); c.drawRect(x * cell, y * cell, (x + 1) * cell, (y + 1) * cell, p); }
            p.setShader(new LinearGradient(0, 0, w, h, new int[]{0x38FFFFFF, 0x00FFFFFF, 0x2E000000}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP)); c.drawRect(0, 0, w, h, p); p.setShader(null);
            // round the corners by cutting everything outside a rounded square
            p.setXfermode(new android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)); Bitmap cut = Bitmap.createBitmap(Math.max(1, (int) w), Math.max(1, (int) h), Bitmap.Config.ALPHA_8); new Canvas(cut).drawRoundRect(new RectF(0, 0, w, h), round, round, new Paint(Paint.ANTI_ALIAS_FLAG)); c.drawBitmap(cut, 0, 0, p); p.setXfermode(null);
            c.restoreToCount(layer);
        }

        void piece(Canvas c, Bitmap b, float x, float y, float cell, Paint p) {
            if (b == null) return; float scale = cell * 0.9f / 208f, w = b.getWidth() * scale, h = b.getHeight() * scale;
            if (w > cell * 0.96f) { float k = cell * 0.96f / w; w *= k; h *= k; }
            c.drawBitmap(b, null, new RectF(x + (cell - w) / 2, y + cell * 0.95f - h, x + (cell + w) / 2, y + cell * 0.95f), p);
        }

        void showMenu() {
            stopThinking(); inGame = false; atMenu = true; review = -1; shown = null; save();
            ScrollView scroll = new ScrollView(a); LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); int pad = dp(14); root.setPadding(pad, pad, pad, pad); scroll.addView(root);
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(label(Lang.t("Chess against Gen", "Schach gegen Gen"), 22, TEXT, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            top.addView(chip(Lang.t("Close", "Schließen"), v -> dialog.dismiss())); root.addView(top);
            final TextView tally = label(score(), 14, SECOND, false); tally.setPadding(0, dp(4), 0, 0); root.addView(tally);

            root.addView(head(Lang.t("You play", "Du spielst")));
            root.addView(choice(new String[]{Lang.t("White", "Weiß"), Lang.t("Black", "Schwarz"), Lang.t("Random", "Zufall")}, side == 1 ? 0 : side == -1 ? 1 : 2, i -> { side = i == 0 ? 1 : i == 1 ? -1 : 0; save(); }));

            root.addView(head(Lang.t("My strength", "Meine Stärke")));
            final TextView about = label(levelName(level), 14, SECOND, false);
            root.addView(choice(new String[]{"1", "2", "3", "4", "5"}, level - 1, i -> { level = i + 1; about.setText(levelName(level)); tally.setText(score()); save(); }));
            about.setPadding(dp(4), dp(6), 0, 0); root.addView(about);

            final TextView boardName = label("", 18, TEXT, true); final Strip[] strips = new Strip[2];
            root.addView(head(Lang.t("Board", "Brett"))); root.addView(boardName);
            strips[0] = new Strip(a, ChessTint.BOARDS, dp(96), dp(6), look, (c, i, w, h) -> miniBoard(c, w, h, 4, ChessTint.LIGHT[i], ChessTint.DARK[i], dp(12)));
            root.addView(strips[0], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            TextView spin = chip(Lang.t("Spin", "Drehen"), v -> strips[0].go((int) (Math.random() * ChessTint.BOARDS), true)); LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); sp.gravity = Gravity.CENTER_HORIZONTAL; root.addView(spin, sp);

            final TextView setName = label("", 18, TEXT, true);
            root.addView(head(Lang.t("Pieces", "Figuren"))); root.addView(setName);
            final Paint smooth = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            strips[1] = new Strip(a, ChessTint.SETS.length, dp(120), dp(6), set, (c, i, w, h) -> {
                int shownBoard = original ? 0 : look; miniBoard(c, w, h, 2, ChessTint.LIGHT[shownBoard], ChessTint.DARK[shownBoard], dp(12)); float cell = w / 2; int b = boardIndex();
                piece(c, ChessArt.piece(a, i, b, -ChessRules.K), 0, 0, cell, smooth); piece(c, ChessArt.piece(a, i, b, -ChessRules.N), cell, 0, cell, smooth);
                piece(c, ChessArt.piece(a, i, b, ChessRules.Q), 0, cell, cell, smooth); piece(c, ChessArt.piece(a, i, b, ChessRules.K), cell, cell, cell, smooth);
            });
            root.addView(strips[1], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            final Runnable names = () -> { boardName.setText(ChessTint.boardName(look)); boardName.setTextColor(ChessTint.DARK[look] | 0xFF000000); setName.setText(ChessTint.setName(set)); };
            strips[0].chosen = i -> { look = i; names.run(); strips[1].repaint(); save(); };
            strips[1].chosen = i -> { set = i; names.run(); save(); };
            root.addView(choice(new String[]{Lang.t("Colours fit the board", "Farben passen zum Brett"), Lang.t("Original colours", "Originalfarben")}, original ? 1 : 0, i -> { original = i == 1; strips[1].repaint(); save(); }));
            names.run();

            root.addView(head(Lang.t("Sound", "Ton")));
            root.addView(choice(new String[]{Lang.t("On", "An"), Lang.t("Off", "Aus")}, sound.on ? 0 : 1, i -> { sound.on = i == 0; if (sound.on) sound.play(ChessSound.MOVE); save(); }));

            View gap = new View(a); root.addView(gap, new LinearLayout.LayoutParams(1, dp(18)));
            boolean running = board.ply > 0 && board.status() == ChessRules.PLAYING;
            if (running) { TextView go = chip(Lang.t("Continue the game", "Partie fortsetzen"), v -> { showGame(); if (board.side != human) think(); }); paint(go, true); root.addView(go); root.addView(new View(a), new LinearLayout.LayoutParams(1, dp(8))); }
            TextView play = chip(running ? Lang.t("New game", "Neue Partie") : Lang.t("Play", "Spielen"), v -> newGame()); paint(play, !running); root.addView(play);
            root.addView(new View(a), new LinearLayout.LayoutParams(1, dp(8)));
            root.addView(chip(Lang.t("Rules", "Regeln"), v -> showRules()));
            frame.removeAllViews(); frame.addView(scroll);
        }

        TextView head(String text) { TextView t = label(text, 13, SECOND, true); t.setAllCaps(true); t.setLetterSpacing(0.06f); t.setPadding(0, dp(18), 0, dp(8)); return t; }

        void showRules() {
            atMenu = false;
            ScrollView scroll = new ScrollView(a); LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); int pad = dp(14); root.setPadding(pad, pad, pad, pad); scroll.addView(root);
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(label(Lang.t("The rules of chess", "Die Schachregeln"), 22, TEXT, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            top.addView(chip(Lang.t("Back", "Zurück"), v -> showMenu())); root.addView(top);
            rule(root, 0, Lang.t("The goal", "Das Ziel"), Lang.t("Attack the other king so that it cannot escape. That is checkmate, and the game is won. White moves first, then the players take turns.", "Greife den gegnerischen König so an, dass er nicht mehr entkommen kann. Das ist Schachmatt, und die Partie ist gewonnen. Weiß beginnt, dann wird abwechselnd gezogen."));
            rule(root, ChessRules.K, Lang.t("King", "König"), Lang.t("One square in any direction. It may never move onto a square that is attacked.", "Ein Feld in jede Richtung. Er darf nie auf ein angegriffenes Feld ziehen."));
            rule(root, ChessRules.Q, Lang.t("Queen", "Dame"), Lang.t("Any number of squares straight or diagonally. The strongest piece.", "Beliebig weit gerade oder schräg. Die stärkste Figur."));
            rule(root, ChessRules.R, Lang.t("Rook", "Turm"), Lang.t("Any number of squares straight: forward, back, left or right.", "Beliebig weit gerade: vor, zurück, links oder rechts."));
            rule(root, ChessRules.B, Lang.t("Bishop", "Läufer"), Lang.t("Any number of squares diagonally. It always stays on squares of one colour.", "Beliebig weit schräg. Er bleibt immer auf Feldern einer Farbe."));
            rule(root, ChessRules.N, Lang.t("Knight", "Springer"), Lang.t("Two squares straight and one to the side, like an L. It is the only piece that jumps over others.", "Zwei Felder gerade und eines zur Seite, wie ein L. Er springt als einzige Figur über andere."));
            rule(root, ChessRules.P, Lang.t("Pawn", "Bauer"), Lang.t("One square forward; from its start square it may go two. It captures one square diagonally forward. It never moves back.", "Ein Feld vorwärts; vom Startfeld aus auch zwei. Er schlägt ein Feld schräg nach vorn. Er zieht nie zurück."));
            rule(root, 0, Lang.t("Capturing", "Schlagen"), Lang.t("Move onto a square with an enemy piece and that piece leaves the board.", "Ziehst du auf ein Feld mit einer gegnerischen Figur, verlässt diese das Brett."));
            rule(root, 0, Lang.t("Castling", "Rochade"), Lang.t("King and rook move together: the king goes two squares toward the rook, the rook jumps to the other side of the king. Allowed only if neither has moved yet, no piece stands between them, and the king is not in check and does not pass or land on an attacked square. Tap the king, then the square two steps to the side.", "König und Turm ziehen zusammen: Der König geht zwei Felder zum Turm, der Turm springt auf die andere Seite des Königs. Nur erlaubt, wenn beide noch nicht gezogen haben, keine Figur dazwischen steht und der König nicht im Schach steht und kein angegriffenes Feld überquert oder betritt. Tippe den König an, dann das Feld zwei Schritte daneben."));
            rule(root, 0, Lang.t("En passant", "En passant"), Lang.t("If a pawn moves two squares and lands next to your pawn, you may capture it as if it had moved only one square. Only on the very next move.", "Zieht ein Bauer zwei Felder und landet neben deinem Bauern, darfst du ihn so schlagen, als wäre er nur ein Feld gezogen. Nur im direkt folgenden Zug."));
            rule(root, 0, Lang.t("Promotion", "Umwandlung"), Lang.t("A pawn that reaches the last row becomes a queen, rook, bishop or knight. You choose.", "Ein Bauer, der die letzte Reihe erreicht, wird zu Dame, Turm, Läufer oder Springer. Du wählst."));
            rule(root, 0, Lang.t("Check", "Schach"), Lang.t("Your king is attacked. You must end it at once: move the king, capture the attacker, or put a piece in between.", "Dein König ist angegriffen. Du musst das sofort beenden: König wegziehen, den Angreifer schlagen oder eine Figur dazwischenstellen."));
            rule(root, 0, Lang.t("Draw", "Remis"), Lang.t("Nobody wins when: a player has no legal move but is not in check (stalemate); the same position comes three times; 50 moves pass without a capture or pawn move; or neither side has enough pieces left to mate.", "Niemand gewinnt, wenn: ein Spieler keinen erlaubten Zug hat, aber nicht im Schach steht (Patt); dieselbe Stellung dreimal entsteht; 50 Züge ohne Schlagen oder Bauernzug vergehen; oder keiner mehr genug Figuren zum Mattsetzen hat."));
            frame.removeAllViews(); frame.addView(scroll);
        }

        void rule(LinearLayout root, int kind, String title, String text) {
            TextView t = label(title, 17, TEXT, true); t.setPadding(0, dp(18), 0, dp(4)); t.setGravity(Gravity.CENTER_VERTICAL);
            Bitmap b = kind == 0 ? null : art(kind);
            if (b != null) { BitmapDrawable d = new BitmapDrawable(a.getResources(), b); int h = dp(40); d.setBounds(0, 0, Math.round(h * b.getWidth() / (float) b.getHeight()), h); t.setCompoundDrawables(d, null, null, null); t.setCompoundDrawablePadding(dp(10)); }
            root.addView(t); TextView body = label(text, 15, 0xFFCFCBDD, false); body.setLineSpacing(0, 1.2f); root.addView(body);
        }

        void showGame() {
            inGame = true; atMenu = false; review = -1; shown = null;
            // The board is as wide as the screen allows; only a thin gap keeps it off the edges.
            LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); int pad = dp(12), edge = dp(4); root.setPadding(edge, pad, edge, pad);
            status = label("", 15, TEXT, false); status.setPadding(pad - edge, 0, pad - edge, dp(8)); status.setMinLines(2); root.addView(status);
            view = new BoardView(this); LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); bp.gravity = Gravity.CENTER_HORIZONTAL; root.addView(view, bp);
            moves = label("", 14, SECOND, false); moves.setPadding(pad - edge, dp(8), pad - edge, dp(8)); moves.setLineSpacing(0, 1.15f);
            movesScroll = new ScrollView(a); movesScroll.addView(moves); root.addView(movesScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            LinearLayout buttons = new LinearLayout(a); buttons.setGravity(Gravity.CENTER);
            for (int i = 0; i < keys.length; i++) { keys[i] = chip("", null); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1); lp.setMargins(dp(3), 0, dp(3), 0); buttons.addView(keys[i], lp); }
            root.addView(buttons);
            frame.removeAllViews(); frame.addView(root); refresh();
        }
    }

    /** The board: squares, marks and pieces. The owner's side is always at the bottom. */
    private static final class BoardView extends View {
        final Game g; final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); final Paint shine = new Paint(); final int light, dark;
        BoardView(Game g) { super(g.a); this.g = g; light = ChessTint.LIGHT[g.look]; dark = ChessTint.DARK[g.look]; setContentDescription(Lang.t("Chess board", "Schachbrett")); }

        @Override protected void onMeasure(int w, int h) { int width = MeasureSpec.getSize(w), room = g.frame.getHeight() - g.dp(190); int side = room > g.dp(160) ? Math.min(width, room) : width; setMeasuredDimension(side, side); }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { shine.setShader(new LinearGradient(0, 0, w, h, new int[]{0x38FFFFFF, 0x00FFFFFF, 0x2E000000}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP)); }

        int squareAt(float x, float y) {
            float cell = getWidth() / 8f; int col = (int) (x / cell), row = (int) (y / cell);
            if (col < 0 || col > 7 || row < 0 || row > 7) return -1;
            return g.human == 1 ? (7 - row) * 8 + col : row * 8 + (7 - col);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_UP) { int s = squareAt(e.getX(), e.getY()); if (s >= 0) g.tap(s); performClick(); }
            return true;
        }
        @Override public boolean performClick() { return super.performClick(); }

        @Override protected void onDraw(Canvas c) {
            float cell = getWidth() / 8f; ChessRules b = g.shown != null ? g.shown : g.board; int last = b.lastMove(), check = b.inCheck() ? b.king(b.side) : -1;
            paint.setStyle(Paint.Style.FILL);
            for (int s = 0; s < 64; s++) {
                int file = s & 7, rank = s >> 3, col = g.human == 1 ? file : 7 - file, row = g.human == 1 ? 7 - rank : rank; float x = col * cell, y = row * cell;
                paint.setColor(((file + rank) & 1) == 0 ? dark : light); c.drawRect(x, y, x + cell, y + cell, paint);
            }
            c.drawRect(0, 0, getWidth(), getHeight(), shine);
            paint.setTypeface(Typeface.DEFAULT_BOLD); paint.setTextSize(cell * 0.2f);
            for (int s = 0; s < 64; s++) {
                int file = s & 7, rank = s >> 3, col = g.human == 1 ? file : 7 - file, row = g.human == 1 ? 7 - rank : rank;
                float x = col * cell, y = row * cell; boolean darkSquare = ((file + rank) & 1) == 0; paint.setStyle(Paint.Style.FILL);
                if (last != 0 && (s == ChessRules.from(last) || s == ChessRules.to(last))) { paint.setColor(0x70F2D24B); c.drawRect(x, y, x + cell, y + cell, paint); }
                if (s == g.hintFrom || s == g.hintTo) { paint.setColor(0x885BE3B0); c.drawRect(x, y, x + cell, y + cell, paint); }
                if (s == check) { paint.setColor(0xA0E5484D); c.drawRect(x, y, x + cell, y + cell, paint); }
                if (s == g.selected) { paint.setColor(0x99FFFFFF); c.drawRect(x, y, x + cell, y + cell, paint); }
                paint.setColor(darkSquare ? light : dark);
                if (col == 0) c.drawText(String.valueOf((char) ('1' + rank)), x + cell * 0.05f, y + cell * 0.22f, paint);
                if (row == 7) c.drawText(String.valueOf((char) ('a' + file)), x + cell * 0.82f, y + cell * 0.95f, paint);
                int p = b.sq[s]; if (p != 0) { paint.setColor(0xFFFFFFFF); g.piece(c, g.art(p), x, y, cell, paint); }
                if (g.selected >= 0 && g.target(s)) {
                    if (p == 0) { paint.setStyle(Paint.Style.FILL); paint.setColor(0x9916141F); c.drawCircle(x + cell / 2, y + cell / 2, cell * 0.15f, paint); }
                    else { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(cell * 0.07f); paint.setColor(0xDDE5484D); c.drawCircle(x + cell / 2, y + cell / 2, cell * 0.44f, paint); }
                }
            }
        }
    }

    static void open(final Activity a) {
        if (a == null || a.isFinishing()) return;
        final Dialog dialog = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        final Game g = new Game(a, dialog); g.load();
        dialog.setContentView(g.frame);
        Window w = dialog.getWindow();
        if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG)); }
        Viewer.immerse(w); Viewer.track(dialog, true);
        dialog.setOnDismissListener(d -> { g.closed = true; g.stopThinking(); g.ui.removeCallbacksAndMessages(null); g.save(); g.sound.release(); ChessArt.forget(); Viewer.track(dialog, false); });
        // The back key leads from the game or the rules to the start page first, and only from there out.
        dialog.setOnKeyListener((d, code, e) -> { if (code != android.view.KeyEvent.KEYCODE_BACK || g.atMenu) return false; if (e.getAction() == android.view.KeyEvent.ACTION_UP) g.showMenu(); return true; });
        g.showMenu();
        dialog.show();
    }
}
