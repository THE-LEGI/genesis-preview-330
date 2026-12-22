package org.genesis.preview;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * Update 58: chess against Gen, fully offline. The rules are in ChessRules, her choice of moves in ChessBrain
 * (both tested on the host); this class is only the screen: the board, the pieces she draws herself, taps,
 * take-back, a hint, five levels and a small score. The game is kept on the phone, so closing loses nothing.
 * Nothing here uses the network, the language model or any private data.
 */
final class ChessScreen {
    private ChessScreen() {}
    static final String PREF = "genesis_chess";
    private static final int BG = 0xFF0E0D14, TEXT = 0xFFEDEAF7, SECOND = 0xFF9A96AB, ACCENT = 0xFFB39DFF;
    private static final int LIGHT = 0xFFCFC7EE, DARK = 0xFF6A5AAE;
    private static final String BASE = "M22 90 L78 90 L74 81 L26 81 Z";
    /** Her own drawings of the six pieces in a 100 x 100 box: M move, L line, Q curve, Z close, O circle (x y radius). */
    private static final String[] SHAPE = {null,
        "O 50 30 13;M37 81 Q45 62 44 44 L56 44 Q55 62 63 81 Z;" + BASE,
        "M30 81 Q29 58 44 47 L33 50 L26 43 L38 24 L43 10 L52 19 Q74 27 72 81 Z;" + BASE,
        "O 50 9 4.5;M50 13 Q67 30 58 44 L42 44 Q33 30 50 13 Z;M37 44 L63 44 L63 50 L37 50 Z;M42 50 L58 50 Q60 68 67 81 L33 81 Q40 68 42 50 Z;" + BASE,
        "M27 14 L38 14 L38 23 L45 23 L45 14 L55 14 L55 23 L62 23 L62 14 L73 14 L73 35 L27 35 Z;M34 35 L66 35 L69 81 L31 81 Z;" + BASE,
        "O 24 27 4.5;O 37 19 4.5;O 50 16 4.5;O 63 19 4.5;O 76 27 4.5;M24 31 L36 52 L37 23 L46 50 L50 20 L54 50 L63 23 L64 52 L76 31 L68 64 L32 64 Z;M32 64 L68 64 L71 81 L29 81 Z;" + BASE,
        "M46 4 L54 4 L54 10 L60 10 L60 17 L54 17 L54 26 L46 26 L46 17 L40 17 L40 10 L46 10 Z;M28 36 Q50 18 72 36 L67 64 L33 64 Z;M33 64 L67 64 L71 81 L29 81 Z;" + BASE};

    static Path shape(int kind) {
        Path p = new Path();
        for (String part : SHAPE[kind].split(";")) {
            String[] t = part.trim().split("\\s+");
            if (t[0].equals("O")) { p.addCircle(Float.parseFloat(t[1]), Float.parseFloat(t[2]), Float.parseFloat(t[3]), Path.Direction.CW); continue; }
            for (int i = 0; i < t.length; i++) {
                String c = t[i]; char op = c.charAt(0); float x = c.length() > 1 ? Float.parseFloat(c.substring(1)) : 0;
                if (op == 'M') p.moveTo(x, Float.parseFloat(t[++i]));
                else if (op == 'L') p.lineTo(x, Float.parseFloat(t[++i]));
                else if (op == 'Q') { float y = Float.parseFloat(t[++i]); p.quadTo(x, y, Float.parseFloat(t[++i]), Float.parseFloat(t[++i])); }
                else if (op == 'Z') p.close();
            }
        }
        return p;
    }

    static String levelName(int level) {
        switch (level) {
            case 1: return Lang.t("1 · Beginner", "1 · Anfänger");
            case 2: return Lang.t("2 · Easy", "2 · Leicht");
            case 3: return Lang.t("3 · Medium", "3 · Mittel");
            case 4: return Lang.t("4 · Strong", "4 · Stark");
            default: return Lang.t("5 · Strongest (thinks up to 4 seconds)", "5 · Am stärksten (denkt bis zu 4 Sekunden)");
        }
    }

    /** The whole state of one open chess screen. */
    private static final class Game {
        final Activity a; final SharedPreferences prefs; final Handler ui = new Handler(Looper.getMainLooper());
        ChessRules board = new ChessRules(); final List<String> sans = new ArrayList<>();
        int human = 1, level = 2, selected = -1, hintFrom = -1, hintTo = -1, token;
        boolean thinking, closed, helped, counted;
        ChessBrain brain; final int[] targets = new int[64]; int targetCount;
        BoardView view; TextView status, moves; ScrollView movesScroll;

        Game(Activity a) { this.a = a; prefs = a.getSharedPreferences(PREF, Context.MODE_PRIVATE); }

        float dp(float n) { return n * a.getResources().getDisplayMetrics().density; }

        void load() {
            human = prefs.getInt("human", 1) == -1 ? -1 : 1; level = Math.max(1, Math.min(ChessBrain.LEVELS, prefs.getInt("level", 2)));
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
            prefs.edit().putString("moves", out.toString()).putInt("human", human).putInt("level", level).putBoolean("helped", helped).putBoolean("counted", counted).apply();
        }

        /** A second board with the same game, for her to think on in the background. */
        ChessRules copy() { ChessRules c = new ChessRules(); for (int i = 0; i < board.ply; i++) c.make(board.moveAt(i)); return c; }

        void stopThinking() { token++; thinking = false; if (brain != null) brain.cancel(); }

        void newGame(int colour) {
            stopThinking(); human = colour; board = new ChessRules(); sans.clear(); selected = -1; hintFrom = hintTo = -1; helped = false; counted = false;
            save(); refresh(); if (board.side != human) think();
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
            if (closed || thinking || board.side != human || board.status() != ChessRules.PLAYING) return;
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
            sans.add(board.san(m)); board.make(m); selected = -1; targetCount = 0; save(); refresh();
            if (board.status() == ChessRules.PLAYING && board.side != human) think();
        }

        void think() {
            if (closed || board.status() != ChessRules.PLAYING) return;
            thinking = true; final int mine = ++token; final ChessRules work = copy(); final ChessBrain b = new ChessBrain(work, System.nanoTime()); brain = b; final int lv = level;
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
            thinking = true; helped = true; final int mine = ++token; final ChessBrain b = new ChessBrain(copy(), System.nanoTime()); brain = b; refresh();
            status.setText(Lang.t("I look for a good move for you…", "Ich suche einen guten Zug für dich…"));
            new Thread(() -> {
                int m = 0; try { m = b.choose(6, 1500, 0); } catch (RuntimeException ignored) {}
                final int found = m;
                ui.post(() -> { if (closed || mine != token) return; thinking = false; if (found != 0) { hintFrom = ChessRules.from(found); hintTo = ChessRules.to(found); } save(); refresh(); });
            }, "genesis-chess-hint").start();
        }

        String score() {
            return Lang.t("Level ", "Stufe ") + level + ": " + prefs.getInt("win" + level, 0) + Lang.t(" won, ", " gewonnen, ") + prefs.getInt("loss" + level, 0) + Lang.t(" lost, ", " verloren, ") + prefs.getInt("draw" + level, 0) + Lang.t(" drawn", " remis");
        }

        void refresh() {
            if (closed) return;
            int state = board.status(); String line;
            if (state == ChessRules.PLAYING) {
                line = thinking && board.side != human ? Lang.t("I am thinking…", "Ich denke nach…")
                    : (board.side == human ? Lang.t("Your move", "Du bist am Zug") : Lang.t("My move", "Ich bin am Zug")) + (board.inCheck() ? Lang.t(" · check!", " · Schach!") : "")
                      + (hintFrom >= 0 ? Lang.t(" · my idea: ", " · meine Idee: ") + ChessRules.name(hintFrom) + "–" + ChessRules.name(hintTo) : "");
            } else {
                String result; String key;
                if (state == ChessRules.MATE) { boolean won = board.side != human; result = won ? Lang.t("Checkmate. You won!", "Schachmatt. Du hast gewonnen!") : Lang.t("Checkmate. I won.", "Schachmatt. Ich habe gewonnen."); key = won ? "win" : "loss"; }
                else { key = "draw"; result = state == ChessRules.STALEMATE ? Lang.t("Draw: stalemate (no legal move, no check).", "Remis: Patt (kein erlaubter Zug, kein Schach).") : state == ChessRules.DRAW_FIFTY ? Lang.t("Draw: 50 moves without a capture or pawn move.", "Remis: 50 Züge ohne Schlagen oder Bauernzug.") : state == ChessRules.DRAW_REPEAT ? Lang.t("Draw: the same position three times.", "Remis: dreimal dieselbe Stellung.") : Lang.t("Draw: too little material to mate.", "Remis: zu wenig Material zum Mattsetzen."); }
                if (!counted) { counted = true; if (!helped) prefs.edit().putInt(key + level, prefs.getInt(key + level, 0) + 1).apply(); save(); }
                line = result + "\n" + (helped ? Lang.t("Not counted: this game used take-back or a hint. ", "Nicht gezählt: In dieser Partie gab es Zurücknehmen oder einen Tipp. ") : "") + score();
            }
            status.setText(line);
            StringBuilder list = new StringBuilder();
            for (int i = 0; i < sans.size(); i++) { if (i % 2 == 0) list.append(i / 2 + 1).append(". "); list.append(sans.get(i)).append(i % 2 == 0 ? " " : "   "); }
            moves.setText(list.length() == 0 ? Lang.t("Tap a piece, then the square it should go to. You play " + (human == 1 ? "White" : "Black") + ".", "Tippe eine Figur an, dann das Zielfeld. Du spielst " + (human == 1 ? "Weiß" : "Schwarz") + ".") : list.toString().trim());
            movesScroll.post(() -> movesScroll.fullScroll(View.FOCUS_DOWN));
            view.invalidate();
        }
    }

    /** The board: squares, marks and pieces. The owner's side is always at the bottom. */
    private static final class BoardView extends View {
        final Game g; final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); final Path[] unit = new Path[7]; final Path drawn = new Path(); final Matrix matrix = new Matrix();
        BoardView(Game g) { super(g.a); this.g = g; for (int k = 1; k <= 6; k++) unit[k] = shape(k); setContentDescription(Lang.t("Chess board", "Schachbrett")); }

        @Override protected void onMeasure(int w, int h) { int side = Math.min(MeasureSpec.getSize(w), Math.max(1, MeasureSpec.getSize(h) > 0 ? MeasureSpec.getSize(h) : MeasureSpec.getSize(w))); setMeasuredDimension(side, side); }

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
            float cell = getWidth() / 8f; ChessRules b = g.board; int last = b.lastMove(), check = b.inCheck() ? b.king(b.side) : -1;
            paint.setTypeface(Typeface.DEFAULT_BOLD); paint.setTextSize(cell * 0.2f);
            for (int s = 0; s < 64; s++) {
                int file = s & 7, rank = s >> 3, col = g.human == 1 ? file : 7 - file, row = g.human == 1 ? 7 - rank : rank;
                float x = col * cell, y = row * cell; boolean dark = ((file + rank) & 1) == 0;
                paint.setStyle(Paint.Style.FILL); paint.setColor(dark ? DARK : LIGHT); c.drawRect(x, y, x + cell, y + cell, paint);
                if (last != 0 && (s == ChessRules.from(last) || s == ChessRules.to(last))) { paint.setColor(0x66F2D24B); c.drawRect(x, y, x + cell, y + cell, paint); }
                if (s == g.hintFrom || s == g.hintTo) { paint.setColor(0x885BE3B0); c.drawRect(x, y, x + cell, y + cell, paint); }
                if (s == check) { paint.setColor(0x99E5484D); c.drawRect(x, y, x + cell, y + cell, paint); }
                if (s == g.selected) { paint.setColor(0x99FFFFFF); c.drawRect(x, y, x + cell, y + cell, paint); }
                paint.setColor(dark ? LIGHT : DARK);
                if (col == 0) c.drawText(String.valueOf((char) ('1' + rank)), x + cell * 0.05f, y + cell * 0.22f, paint);
                if (row == 7) c.drawText(String.valueOf((char) ('a' + file)), x + cell * 0.82f, y + cell * 0.95f, paint);
                int p = b.sq[s];
                if (p != 0) {
                    matrix.setScale(cell / 100f, cell / 100f); matrix.postTranslate(x, y); unit[Math.abs(p)].transform(matrix, drawn);
                    paint.setStyle(Paint.Style.FILL); paint.setColor(p > 0 ? 0xFFF6F3FF : 0xFF231F30); c.drawPath(drawn, paint);
                    paint.setStyle(Paint.Style.STROKE); paint.setStrokeJoin(Paint.Join.ROUND); paint.setStrokeWidth(cell * 0.032f); paint.setColor(p > 0 ? 0xFF231F30 : 0xFFCFC4FF); c.drawPath(drawn, paint);
                }
                if (g.selected >= 0 && g.target(s)) {
                    if (p == 0) { paint.setStyle(Paint.Style.FILL); paint.setColor(0x8823203A); c.drawCircle(x + cell / 2, y + cell / 2, cell * 0.15f, paint); }
                    else { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(cell * 0.07f); paint.setColor(0xCCE5484D); c.drawCircle(x + cell / 2, y + cell / 2, cell * 0.44f, paint); }
                }
            }
        }
    }

    private static TextView chip(Game g, String text, View.OnClickListener tap) {
        TextView t = new TextView(g.a); t.setText(text); t.setTextColor(ACCENT); t.setTextSize(15); t.setGravity(Gravity.CENTER); t.setTypeface(Typeface.DEFAULT_BOLD);
        android.graphics.drawable.GradientDrawable edge = new android.graphics.drawable.GradientDrawable(); edge.setColor(0xFF17161D); edge.setCornerRadius(g.dp(24)); edge.setStroke(Math.max(1, Math.round(g.dp(1.5f))), 0xFF6A5AAE);
        t.setBackground(edge); t.setMinHeight(Math.round(g.dp(48))); t.setPadding(Math.round(g.dp(10)), 0, Math.round(g.dp(10)), 0); t.setOnClickListener(tap);
        return t;
    }

    static void open(final Activity a) {
        if (a == null || a.isFinishing()) return;
        final Game g = new Game(a); g.load();
        LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG); int pad = Math.round(g.dp(12)); root.setPadding(pad, pad, pad, pad);
        LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(a); title.setText(Lang.t("Chess against Gen", "Schach gegen Gen")); title.setTextColor(TEXT); title.setTextSize(20); title.setTypeface(Typeface.DEFAULT_BOLD);
        top.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final Dialog dialog = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        TextView close = chip(g, Lang.t("Close", "Schließen"), v -> dialog.dismiss()); top.addView(close);
        root.addView(top);
        g.status = new TextView(a); g.status.setTextColor(TEXT); g.status.setTextSize(15); g.status.setPadding(0, pad, 0, pad); g.status.setMinLines(2); root.addView(g.status);
        g.view = new BoardView(g); root.addView(g.view, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        g.moves = new TextView(a); g.moves.setTextColor(SECOND); g.moves.setTextSize(14); g.moves.setPadding(0, pad, 0, pad); g.moves.setLineSpacing(0, 1.15f);
        g.movesScroll = new ScrollView(a); g.movesScroll.addView(g.moves); root.addView(g.movesScroll, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        LinearLayout buttons = new LinearLayout(a); buttons.setGravity(Gravity.CENTER);
        final TextView[] levelChip = new TextView[1];
        View fresh = chip(g, Lang.t("New game", "Neue Partie"), v -> DialogStyle.builder(a).setTitle(Lang.t("New game: which side do you play?", "Neue Partie: Welche Seite spielst du?"))
            .setItems(new String[]{Lang.t("White (you begin)", "Weiß (du beginnst)"), Lang.t("Black (I begin)", "Schwarz (ich beginne)"), Lang.t("Let chance decide", "Der Zufall entscheidet")}, (d, i) -> g.newGame(i == 0 ? 1 : i == 1 ? -1 : (System.nanoTime() & 1) == 0 ? 1 : -1)).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).show());
        View back = chip(g, Lang.t("Take back", "Zurück"), v -> g.undo());
        View hint = chip(g, Lang.t("Hint", "Tipp"), v -> g.hint());
        levelChip[0] = chip(g, Lang.t("Level ", "Stufe ") + g.level, v -> {
            String[] names = new String[ChessBrain.LEVELS]; for (int i = 0; i < names.length; i++) names[i] = levelName(i + 1);
            DialogStyle.builder(a).setTitle(Lang.t("How strong should I play?", "Wie stark soll ich spielen?")).setSingleChoiceItems(names, g.level - 1, (d, i) -> { g.level = i + 1; g.save(); levelChip[0].setText(Lang.t("Level ", "Stufe ") + g.level); d.dismiss(); g.refresh(); }).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).show();
        });
        int gap = Math.round(g.dp(6));
        for (View b : new View[]{fresh, back, hint, levelChip[0]}) { LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1); lp.setMargins(gap / 2, 0, gap / 2, 0); buttons.addView(b, lp); }
        root.addView(buttons);
        dialog.setContentView(root);
        Window w = dialog.getWindow();
        if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG)); }
        Viewer.immerse(w); Viewer.track(dialog, true);
        dialog.setOnDismissListener(d -> { g.closed = true; g.stopThinking(); g.ui.removeCallbacksAndMessages(null); g.save(); Viewer.track(dialog, false); });
        dialog.show();
        g.refresh();
        if (g.board.status() == ChessRules.PLAYING && g.board.side != g.human) g.think();
    }
}
