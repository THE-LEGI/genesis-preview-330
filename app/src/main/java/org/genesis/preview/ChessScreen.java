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
 * Update 59: pieces slide and can be dragged, taken pieces are shown, special moves are marked in gold, she plays
 * named openings, and after a game she can look back at every move and explain the weak ones.
 * Update 60: 1,500 puzzles without any timer, 250 achievements counted from the games themselves, and an estimated Elo.
 * Update 61: a tidier start page (Play first, tiles with icons, buttons only as wide as their words), two more
 * boards, and everything kept clear of the phone's own bars.
 * Update 78: switches, gliding choices, buttons that are held and a search; they take the colour of the chosen board.
 * Nothing here uses the network, the language model or any private data.
 */
final class ChessScreen {
    private ChessScreen() {}
    static final String PREF = "genesis_chess";
    private static final int BG = 0xFF0E0D14, PANEL = 0xFF17161D, TEXT = 0xFFEDEAF7, SECOND = 0xFFBDB6DA, ACCENT = 0xFFB39DFF, EDGE = 0xFF6A5AAE;

    /** Update 60: what her Elo setting means, in words. The numbers are rough; her real strength is not measured yet. */
    static String eloName(int elo) {
        String how = elo < 550 ? Lang.t("Beginner: I make many mistakes and sometimes play any move.", "Anfänger: Ich mache viele Fehler und spiele manchmal irgendeinen Zug.")
            : elo < 850 ? Lang.t("Easy: I look two moves ahead and still slip.", "Leicht: Ich schaue zwei Züge voraus und patze noch.")
            : elo < 1150 ? Lang.t("Medium: I look three moves ahead.", "Mittel: Ich schaue drei Züge voraus.")
            : elo < 1400 ? Lang.t("Strong: I look deeper and think up to 1.5 seconds.", "Stark: Ich schaue tiefer und denke bis zu 1,5 Sekunden.")
            : Lang.t("Strongest: I think up to 4 seconds.", "Am stärksten: Ich denke bis zu 4 Sekunden.");
        return how + " " + Lang.t("(The number is an estimate.)", "(Die Zahl ist eine Schätzung.)");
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
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(item, item); lp.setMargins(gap, item / 10 + gap, gap, item / 10 + gap); row.addView(v, lp);      // room above and below for the bigger one in the middle
            }
            addView(row);
        }

        // Update 60: the side room is set while measuring. Before, it was set too late in the layout, so the last
        // items could not be reached and the saved choice slipped to another one each time the page opened.
        private boolean ready;
        @Override protected void onMeasure(int w, int h) {
            int pad = Math.max(0, (MeasureSpec.getSize(w) - step) / 2); if (row.getPaddingLeft() != pad) row.setPadding(pad, 0, pad, 0);
            super.onMeasure(w, h);
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            super.onLayout(changed, l, t, r, b);
            if (!ready || changed) { final int keep = selected; ready = false; scrollTo(keep * step, 0); selected = keep; ready = true; look(); }
        }

        private void look() {
            float at = getScrollX() / (float) step;
            for (int i = 0; i < count; i++) { float far = Math.min(1, Math.abs(i - at)), s = 1.2f - 0.6f * far; View v = row.getChildAt(i); v.setScaleX(s); v.setScaleY(s); v.setAlpha(1f - 0.5f * far); }      // Update 61: the one in the middle is twice the size of its neighbours
        }

        @Override protected void onScrollChanged(int l, int t, int ol, int ot) {
            super.onScrollChanged(l, t, ol, ot); look();
            int now = Math.max(0, Math.min(count - 1, Math.round(l / (float) step)));
            if (ready && now != selected) { selected = now; if (chosen != null) chosen.chosen(now); }
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            boolean used = super.onTouchEvent(e);
            if (e.getAction() == MotionEvent.ACTION_UP || e.getAction() == MotionEvent.ACTION_CANCEL) { lastX = -1; removeCallbacks(settle); postDelayed(settle, 70); }
            return used;
        }

        void go(int index, boolean smooth) { removeCallbacks(settle); if (smooth) smoothScrollTo(index * step, 0); else scrollTo(index * step, 0); }
        void repaint() { for (int i = 0; i < count; i++) row.getChildAt(i).invalidate(); }
    }

    /** Tiles side by side, all equally wide. Update 78: with big writing on a small phone all of them write a little smaller, before a name breaks in the middle of a word. */
    private static class Tiles extends LinearLayout {
        private float normal;
        Tiles(Context c) { super(c); }
        @Override protected void onMeasure(int w, int h) {
            int n = getChildCount(); float fit = 1f;
            if (n > 0 && normal == 0) normal = ((TextView) getChildAt(0)).getTextSize();
            for (int i = 0; i < n; i++) {
                TextView t = (TextView) getChildAt(i); LayoutParams lp = (LayoutParams) t.getLayoutParams(); float room = MeasureSpec.getSize(w) / (float) n - lp.leftMargin - lp.rightMargin - t.getPaddingLeft() - t.getPaddingRight() - 2;
                String[] lines = t.getText().toString().split("\n"); if (lines.length < 2) continue;
                Paint p = new Paint(t.getPaint()); p.setTextSize(normal); for (String word : lines[1].split(" ")) fit = Math.min(fit, room / Math.max(1f, p.measureText(word)));
            }
            for (int i = 0; i < n; i++) ((TextView) getChildAt(i)).setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, normal * Math.max(0.6f, fit));      // does nothing when the size stays
            super.onMeasure(w, h);
        }
    }

    /** Update 78, animation 4 for the picture tiles: one coloured frame that glides from tile to tile, below their words and above their edges. */
    private static final class Frames extends Tiles {
        final MotionMath.Pill pill = new MotionMath.Pill(); final Motion.Loop loop = new Motion.Loop(this, pill::step); final Paint paint = Motion.paint(); final RectF box = new RectF(); final float d; int at, colour; private boolean placed;
        Frames(Context c, int chosen) { super(c); at = chosen; d = c.getResources().getDisplayMetrics().density; setWillNotDraw(false); setClipChildren(false); }
        void colour(int c) { colour = c; invalidate(); }
        void mark() { for (int i = 0; i < getChildCount(); i++) getChildAt(i).setSelected(i == at); }      // spoken by TalkBack
        void choose(int index) { at = index; mark(); aim(isLaidOut() && isShown() && !Motion.off(getContext())); }
        private void aim(boolean glide) {
            View v = getChildAt(at); if (v == null || v.getWidth() == 0) return;
            if (glide && placed) { pill.go(v.getLeft(), v.getRight()); loop.start(); } else { pill.jump(v.getLeft(), v.getRight()); placed = true; invalidate(); }
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) { super.onLayout(changed, l, t, r, b); if (changed || !placed) aim(false); }
        @Override protected void onDetachedFromWindow() { loop.stop(); placed = false; super.onDetachedFromWindow(); }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); requestLayout(); }
        @Override protected void dispatchDraw(Canvas c) {
            View v = getChildAt(at); if (!placed || v == null) { super.dispatchDraw(c); return; }
            float line = d, round = 20 * d; box.set(Math.max(d, pill.left.at) + line, v.getTop() + line, Math.min(getWidth() - d, pill.right.at) - line, v.getBottom() - line);
            paint.setStyle(Paint.Style.FILL); paint.setColor(MotionMath.alpha(colour, 0.14f)); c.drawRoundRect(box, round, round, paint);
            super.dispatchDraw(c);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2 * d); paint.setColor(colour); c.drawRoundRect(box, round - line, round - line, paint);
        }
    }

    /** Everything one open chess screen knows. */
    private static final class Game {
        final Activity a; final SharedPreferences prefs; final Handler ui = new Handler(Looper.getMainLooper()); final Dialog dialog; final FrameLayout frame; final ChessSound sound = new ChessSound();
        ChessRules board = new ChessRules(), shown; final List<String> sans = new ArrayList<>();
        int human = 1, side = 1, level = 2, genElo = 700, playElo = 700, menuY, look = 0, set = 3, selected = -1, hintFrom = -1, hintTo = -1, token, review = -1;
        boolean original, thinking, closed, helped, counted, inGame, atMenu, viewing, dropped, cardHidden, friend, duo;      // Update 70: friend = the owner chose a friend as opponent; duo = the running game is such a game
        ChessBrain brain; final int[] targets = new int[64], targetMove = new int[64]; final boolean[] targetSpecial = new boolean[64]; int targetCount;
        int boardCap = Integer.MAX_VALUE; final TextView[] ahead = new TextView[2]; final View[] lamps = new View[2]; TextView opened; int eloChange, gained; boolean rated;
        BoardView view; TextView status, moves, line; ScrollView movesScroll; HorizontalScrollView lineScroll; final TextView[] keys = new TextView[4]; LinearLayout reviewRow; ProgressButton analyse; TakenView takenTop, takenBottom;
        int animFrom = -1, animTo, animPiece, animMs; long animStart, endAt;
        ChessReview judged, judging; String lastResult = "", name = "";
        final java.util.Map<Integer, Bitmap> shapes = new java.util.HashMap<>();
        // Update 60
        final java.util.Map<String, Integer> stats = new java.util.HashMap<>(); final java.util.Set<String> have = new java.util.HashSet<>(); int elo = ChessAwards.START_ELO;
        List<ChessPuzzles.Puzzle> puzzles; ChessPuzzles.Puzzle puzzle; int puzzleAt, puzzleStep, puzzleRun; boolean puzzleSolved, puzzleClean; String puzzleNote = ""; StringBuilder solved = new StringBuilder(); final View[] takenLines = new View[2];

        Game(Activity a, Dialog dialog) { this.a = a; this.dialog = dialog; prefs = a.getSharedPreferences(PREF, Context.MODE_PRIVATE); frame = new FrameLayout(a); frame.setBackground(backdrop());
            if (!ChessBook.loaded()) { final Context app = a.getApplicationContext(); new Thread(() -> {      // Update 64: the full table of openings, read once beside the screen
                try (java.io.InputStream in = app.getAssets().open("chess/openings.txt")) { ChessBook.load(in); } catch (java.io.IOException | RuntimeException e) { DiagLog.add("chess", "openings table not read: " + e.getClass().getSimpleName()); }
            }, "chess-openings").start(); }
            readPuzzles();
        }
        /** Update 64: a button with the icon above the word. */
        static String face(String icon, String word) { return icon + "\n" + word; }

        int dp(float n) { return Math.round(n * a.getResources().getDisplayMetrics().density); }
        int boardIndex() { return original ? ChessArt.ORIGINAL : look; }
        Bitmap art(int piece) { return ChessArt.piece(a, set, boardIndex(), piece); }

        /** Update 70: true while two people play each other on this phone. Then nobody is "Gen": both sides are moved by hand and nothing is counted. */
        boolean two() { return duo && puzzle == null && !viewing; }
        /** The side that may be moved by hand right now. */
        int me() { return two() ? board.side : human; }

        // Update 78: the colours of the moving parts on all chess pages. Their accent belongs to the chosen board.
        Motion.Look tint;
        void dye() { tint = new Motion.Look(false, 0xFF211A48, 0xFF3A3170, 0x33FFFFFF, TEXT, SOFT, ChessTint.CONTROL[look], INK, 0x3DFFFFFF); }
        /** What takes the new colour when another board is chosen on the start page. The page itself is not built again, so nothing jumps. */
        final List<Runnable> recolour = new ArrayList<>();
        void now(Runnable r) { r.run(); recolour.add(r); }

        void load() {
            friend = prefs.getBoolean("friend", false); duo = prefs.getBoolean("duo", false);
            human = prefs.getInt("human", 1) == -1 ? -1 : 1; side = prefs.getInt("side", 1); level = Math.max(1, Math.min(ChessBrain.LEVELS, prefs.getInt("level", 2)));
            genElo = Math.max(ChessBrain.ELO_MIN, Math.min(ChessBrain.ELO_MAX, prefs.getInt("genElo", ChessAwards.LEVEL_ELO[level]))); level = ChessAwards.band(genElo); playElo = prefs.getInt("playElo", genElo);
            look = Math.max(0, Math.min(ChessTint.BOARDS - 1, prefs.getInt("board", ChessTint.FIRST))); set = Math.max(0, Math.min(ChessTint.SETS.length - 1, prefs.getInt("set", 3)));
            original = prefs.getBoolean("original", false); sound.on = prefs.getBoolean("sound", true); sound.volume(prefs.getInt("volume", 100) / 100f); name = cleanName(prefs.getString("name", ""));
            elo = prefs.getInt("elo", ChessAwards.START_ELO); solved = new StringBuilder(prefs.getString("pz", "")); puzzleAt = prefs.getInt("pzAt", 0); stats.clear(); have.clear();
            try { org.json.JSONObject o = new org.json.JSONObject(prefs.getString("stats", "{}")); for (java.util.Iterator<String> k = o.keys(); k.hasNext(); ) { String key = k.next(); stats.put(key, o.optInt(key)); }
                org.json.JSONArray got = new org.json.JSONArray(prefs.getString("awards", "[]")); for (int i = 0; i < got.length(); i++) have.add(got.optString(i)); } catch (org.json.JSONException e) { DiagLog.add("chess", "numbers unreadable; starting them again"); }
            helped = prefs.getBoolean("helped", false); counted = prefs.getBoolean("counted", false);
            board = new ChessRules(); sans.clear();
            for (String part : prefs.getString("moves", "").split(",")) {
                if (part.isEmpty()) continue;
                int m; try { m = Integer.parseInt(part); } catch (NumberFormatException e) { break; }
                if (!board.legalList().contains(m)) break;      // a damaged save ends at the last good move
                sans.add(board.san(m)); board.make(m);
            }
            dye();
        }

        void save() {
            SharedPreferences.Editor e = prefs.edit().putBoolean("friend", friend).putInt("side", side).putInt("level", level).putInt("genElo", genElo).putInt("board", look).putInt("set", set).putBoolean("original", original).putBoolean("sound", sound.on).putInt("volume", Math.round(sound.volume() * 100));
            if (!viewing && puzzle == null) {       // an old game or a puzzle that is only being looked at never replaces the game in progress
                StringBuilder out = new StringBuilder();
                for (int i = 0; i < board.ply; i++) { if (i > 0) out.append(','); out.append(board.moveAt(i)); }
                e.putString("moves", out.toString()).putInt("playElo", playElo).putInt("human", human).putBoolean("duo", duo).putBoolean("helped", helped).putBoolean("counted", counted);
            }
            e.apply();
        }

        /** Update 60: after anything was counted: see whether an achievement is reached, keep the numbers, and say so. */
        void earn() {
            List<ChessAwards.Award> fresh = ChessAwards.fresh(stats, have);
            prefs.edit().putString("stats", new org.json.JSONObject(stats).toString()).putString("awards", new org.json.JSONArray(have).toString()).putInt("elo", elo).apply();
            if (fresh.isEmpty() || closed) return;
            StringBuilder text = new StringBuilder(); for (int i = 0; i < fresh.size() && i < 4; i++) text.append(i > 0 ? "\n" : "").append("🏆 ").append(fresh.get(i).name());
            if (fresh.size() > 4) text.append("\n+ ").append(fresh.size() - 4);
            try { android.widget.Toast.makeText(a, text.toString(), android.widget.Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {}
        }
        void count(String key) { ChessAwards.add(stats, key, 1); earn(); }

        /** Update 59: the owner's name in the game. Kept short and on one line; it stays on this phone. */
        /** A real game against Gen that is not over yet (not a puzzle, not an old game being looked at). */
        boolean matchRunning() { return inGame && puzzle == null && !viewing && board.status() == ChessRules.PLAYING; }

        static String cleanName(String raw) { String t = raw == null ? "" : raw.replaceAll("[\\p{Cntrl}]", " ").replaceAll("\\s+", " ").trim(); return t.length() > 16 ? t.substring(0, 16).trim() : t; }
        String player() { return name.isEmpty() ? Lang.t("You", "Du") : name; }

        /** Update 62: the name as a card: a round letter, the name, what a tap does, and a pencil. */
        LinearLayout nameCard() {
            final LinearLayout card = new LinearLayout(a); card.setGravity(Gravity.CENTER_VERTICAL); card.setPadding(dp(12), dp(10), dp(14), dp(10)); card.setMinimumHeight(dp(64));
            card.setBackground(glass(dp(22)));
            final TextView letter = new Icons.Label(a); letter.setTextSize(20); letter.setTypeface(Typeface.DEFAULT_BOLD); letter.setTextColor(0xFF14121E); letter.setGravity(Gravity.CENTER);
            final GradientDrawable round = new GradientDrawable(); round.setShape(GradientDrawable.OVAL); round.setColor(ACCENT); round.setStroke(dp(2.5f), GOLD); card.addView(letter, new LinearLayout.LayoutParams(dp(56), dp(56)));
            final GradientDrawable ring = new GradientDrawable(); ring.setShape(GradientDrawable.OVAL); ring.setColor(0); ring.setStroke(dp(2.5f), GOLD);
            final TextView words = label("", 16, TEXT, true); words.setPadding(dp(12), 0, dp(8), 0); words.setLineSpacing(0, 1.15f); card.addView(words, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView pencil = label("✒️", 18, ACCENT, false); card.addView(pencil);
            final Runnable show = () -> {
                // Update 63: the Elo stands beside the name; the round field shows the profile picture, or the first letter when there is none.
                String rating = "   Elo " + elo, small = ChessAwards.get(stats, "wins") + Lang.t(" won · ", " gewonnen · ") + ChessAwards.get(stats, "losses") + Lang.t(" lost · ", " verloren · ") + ChessAwards.get(stats, "draws") + Lang.t(" drawn", " remis"); android.text.SpannableString text = new android.text.SpannableString(player() + rating + "\n" + small);
                int at = player().length(); text.setSpan(new android.text.style.ForegroundColorSpan(GOLD), at, at + rating.length(), 0);
                int from = text.length() - small.length(); text.setSpan(new android.text.style.RelativeSizeSpan(0.78f), from, text.length(), 0); text.setSpan(new android.text.style.ForegroundColorSpan(SECOND), from, text.length(), 0); text.setSpan(new android.text.style.StyleSpan(Typeface.NORMAL), from, text.length(), 0);
                words.setText(text); Bitmap face = face();
                if (face == null) { letter.setText(initial(name)); letter.setBackground(round); } else { letter.setText(""); letter.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{new BitmapDrawable(a.getResources(), face), ring})); }
            };
            show.run(); nameShown = show; card.setContentDescription(Lang.t("Player name: ", "Spielername: ") + player()); card.setOnClickListener(v -> askName(show));
            letter.setContentDescription(Lang.t("Profile picture", "Profilbild")); letter.setOnClickListener(v -> askPicture());
            return card;
        }

        // ---------- Update 63: a profile picture, taken with the camera app or chosen from storage. It stays in Gen's own folder on the phone. ----------
        Runnable nameShown; Bitmap faceRound; boolean faceRead;
        java.io.File faceFile() { return new java.io.File(a.getFilesDir(), "chess_profile.png"); }
        /** The saved picture cut to a circle, or null. */
        Bitmap face() {
            if (faceRead) return faceRound; faceRead = true; faceRound = null;
            try {
                java.io.File f = faceFile(); if (!f.isFile()) return null; Bitmap src = android.graphics.BitmapFactory.decodeFile(f.getPath()); if (src == null) return null;
                Bitmap out = Bitmap.createBitmap(src.getWidth(), src.getHeight(), Bitmap.Config.ARGB_8888); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setShader(new android.graphics.BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP));
                new Canvas(out).drawCircle(src.getWidth() / 2f, src.getHeight() / 2f, Math.min(src.getWidth(), src.getHeight()) / 2f, p); faceRound = out;
            } catch (RuntimeException | OutOfMemoryError e) { DiagLog.add("chess", "profile picture unreadable: " + e.getClass().getSimpleName()); }
            return faceRound;
        }
        void askPicture() {
            String[] items = {"📷  " + Lang.t("Take a photo", "Foto aufnehmen"), "🖼  " + Lang.t("Choose from storage", "Aus dem Speicher wählen")};
            android.app.AlertDialog.Builder window = DialogStyle.builder(a).setTitle(Lang.t("Profile picture", "Profilbild")).setItems(items, (d, i) -> {
                try {
                    if (i == 0) {      // the phone's camera app takes the photo; Gen needs no camera permission
                        android.content.Intent shot = new android.content.Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE); photoAt = null;
                        if (android.os.Build.VERSION.SDK_INT >= 29) try {      // a full-size photo, so it stays sharp when cut; the camera writes it to a place Gen made for it
                            android.content.ContentValues v = new android.content.ContentValues(); v.put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, "gen-chess-profile-" + System.currentTimeMillis() + ".jpg"); v.put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg"); v.put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Gen");
                            photoAt = a.getContentResolver().insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
                            if (photoAt != null) { shot.putExtra(android.provider.MediaStore.EXTRA_OUTPUT, photoAt); shot.addFlags(android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION); }
                        } catch (RuntimeException e) { photoAt = null; }
                        pickStarted = android.os.SystemClock.elapsedRealtime(); a.startActivityForResult(shot, PHOTO);
                    }
                    else { pickStarted = android.os.SystemClock.elapsedRealtime(); a.startActivityForResult(new android.content.Intent(android.content.Intent.ACTION_GET_CONTENT).setType("image/*").addCategory(android.content.Intent.CATEGORY_OPENABLE), IMAGE); }
                } catch (RuntimeException e) { toast(i == 0 ? Lang.t("No camera app answered.", "Keine Kamera-App hat geantwortet.") : Lang.t("No file picker answered.", "Keine Dateiauswahl hat geantwortet.")); }
            });
            // Update 78: a removed picture is gone for good. So it is no longer one of the choices but the button of the window, which has to be held.
            if (faceFile().isFile()) window.setPositiveButton(Lang.t("Remove", "Entfernen"), (d, w) -> removePicture(d));
            window.show();
        }
        void removePicture(android.content.DialogInterface window) {
            if (!faceFile().delete() && faceFile().isFile()) { DiagLog.add("chess", "profile picture not removed"); window.dismiss(); toast(Lang.t("I could not remove the picture.", "Ich konnte das Bild nicht entfernen.")); return; }
            faceRead = false; if (nameShown != null) nameShown.run();
        }
        void toast(String text) { try { android.widget.Toast.makeText(a, text, android.widget.Toast.LENGTH_LONG).show(); } catch (RuntimeException ignored) {} }
        android.net.Uri photoAt;
        /** Reads a picture file of the phone, at most about 1,000 points on its short side, turned upright. Web addresses are not read. */
        Bitmap readPicture(android.net.Uri uri) throws java.io.IOException {
            if (uri == null || !"content".equals(uri.getScheme())) return null;
            android.graphics.BitmapFactory.Options size = new android.graphics.BitmapFactory.Options(); size.inJustDecodeBounds = true;
            try (java.io.InputStream in = a.getContentResolver().openInputStream(uri)) { android.graphics.BitmapFactory.decodeStream(in, null, size); }
            if (size.outWidth <= 0 || size.outHeight <= 0) return null;
            android.graphics.BitmapFactory.Options read = new android.graphics.BitmapFactory.Options(); read.inSampleSize = ChessReplay.sample(size.outWidth, size.outHeight, 720); Bitmap src;
            try (java.io.InputStream in = a.getContentResolver().openInputStream(uri)) { src = android.graphics.BitmapFactory.decodeStream(in, null, read); }
            int turn = 0; try (java.io.InputStream in = a.getContentResolver().openInputStream(uri)) { int o = new android.media.ExifInterface(in).getAttributeInt(android.media.ExifInterface.TAG_ORIENTATION, 1); turn = o == 6 ? 90 : o == 3 ? 180 : o == 8 ? 270 : 0; } catch (java.io.IOException | RuntimeException ignored) {}
            if (src != null && turn != 0) { android.graphics.Matrix m = new android.graphics.Matrix(); m.postRotate(turn); src = Bitmap.createBitmap(src, 0, 0, src.getWidth(), src.getHeight(), m, true); }
            return src;
        }
        /** The camera or the picker answered: read the picture and let the owner cut it. */
        void takePicture(int request, int result, android.content.Intent data) {
            android.net.Uri shot = photoAt; photoAt = null; Bitmap src = null;
            try {
                if (result == Activity.RESULT_OK) {
                    if (request == PHOTO) { if (shot != null) src = readPicture(shot); if (src == null && data != null) { Object o = data.getExtras() == null ? null : data.getExtras().get("data"); if (o instanceof Bitmap) src = (Bitmap) o; } }
                    else if (data != null) src = readPicture(data.getData());
                    if (src == null) toast(Lang.t("I could not read that picture.", "Ich konnte dieses Bild nicht lesen."));
                }
            } catch (java.io.IOException | RuntimeException | OutOfMemoryError e) { DiagLog.add("chess", "profile picture not read: " + e.getClass().getSimpleName()); toast(Lang.t("I could not read that picture.", "Ich konnte dieses Bild nicht lesen.")); }
            if (shot != null) try { a.getContentResolver().delete(shot, null, null); } catch (RuntimeException ignored) {}      // the full-size photo was only needed for cutting; it does not stay in the gallery
            if (src != null && !closed) cutPicture(src);
        }
        /** Update 63: the owner moves and zooms the picture inside a circle; what the circle shows becomes the profile picture. */
        void cutPicture(final Bitmap src) {
            final CropView crop = new CropView(a, src); LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); box.setGravity(Gravity.CENTER_HORIZONTAL); box.setPadding(dp(16), dp(6), dp(16), 0);
            TextView how = label(Lang.t("Move the picture with one finger. Zoom with two fingers or with the slider.", "Bewege das Bild mit einem Finger. Zoome mit zwei Fingern oder mit dem Regler."), 13, SECOND, false); how.setPadding(0, 0, 0, dp(8)); box.addView(how);
            box.addView(crop, new LinearLayout.LayoutParams(dp(264), dp(264)));
            android.widget.SeekBar zoom = new android.widget.SeekBar(a); zoom.setMax(100); zoom.setPadding(dp(18), dp(12), dp(18), dp(4)); zoom.setProgressTintList(android.content.res.ColorStateList.valueOf(ACCENT)); zoom.setThumbTintList(android.content.res.ColorStateList.valueOf(ACCENT)); zoom.setContentDescription("Zoom");
            zoom.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(android.widget.SeekBar b, int value, boolean byOwner) { if (byOwner) crop.zoom(1f + value / 100f * (CropView.MAX - 1f)); }
                @Override public void onStartTrackingTouch(android.widget.SeekBar b) {} @Override public void onStopTrackingTouch(android.widget.SeekBar b) {}
            });
            crop.onZoom = () -> zoom.setProgress(Math.round((crop.times() - 1f) / (CropView.MAX - 1f) * 100)); box.addView(zoom, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            DialogStyle.builder(a).setTitle(Lang.t("Cut the picture", "Bild zuschneiden")).setView(box).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null)
                .setPositiveButton(Lang.t("Use it", "Verwenden"), (d, w) -> {
                    try { Bitmap small = crop.result(256); try (java.io.FileOutputStream out = new java.io.FileOutputStream(faceFile())) { small.compress(Bitmap.CompressFormat.PNG, 100, out); } faceRead = false; if (nameShown != null && atMenu) nameShown.run(); }
                    catch (java.io.IOException | RuntimeException | OutOfMemoryError e) { DiagLog.add("chess", "profile picture not saved: " + e.getClass().getSimpleName()); toast(Lang.t("I could not save that picture.", "Ich konnte dieses Bild nicht speichern.")); }
                }).show();
        }

        /** The first letter of the name in upper case, or a pawn when there is no name. */
        static String initial(String name) { String t = cleanName(name); return t.isEmpty() ? "♟" : new String(Character.toChars(t.codePointAt(0))).toUpperCase(java.util.Locale.ROOT); }

        void askName(final Runnable done) {
            final int max = 16; final android.widget.EditText field = new android.widget.EditText(a); field.setSingleLine(true); field.setText(name); field.setSelection(name.length()); field.setHint(Lang.t("For example: Alex", "Zum Beispiel: Alex"));
            field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(max)}); field.setTextColor(TEXT); field.setHintTextColor(SECOND); field.setTextSize(18);
            field.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME | android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS); field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            field.setBackgroundTintList(android.content.res.ColorStateList.valueOf(ACCENT));
            final TextView clear = label("✕", 18, SECOND, true); clear.setGravity(Gravity.CENTER); clear.setContentDescription(Lang.t("Clear", "Leeren")); clear.setOnClickListener(v -> field.setText(""));
            LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.CENTER_VERTICAL); row.addView(field, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1)); row.addView(clear, new LinearLayout.LayoutParams(dp(48), dp(48)));
            final TextView under = label("", 13, SECOND, false);
            final Runnable count = () -> { int n = field.getText().length(); under.setText(Lang.t("Shown above the board and on the result card. Leave it empty to be called \"You\".", "Steht über dem Brett und auf der Ergebnis-Karte. Leer lassen, dann heißt du „Du“.") + "\n" + n + " / " + max); clear.setVisibility(n == 0 ? View.INVISIBLE : View.VISIBLE); };
            field.addTextChangedListener(new android.text.TextWatcher() { public void beforeTextChanged(CharSequence c, int x, int y, int z) {} public void onTextChanged(CharSequence c, int x, int y, int z) {} public void afterTextChanged(android.text.Editable e) { count.run(); } });
            count.run();
            LinearLayout box = new LinearLayout(a); box.setOrientation(LinearLayout.VERTICAL); int pad = dp(20); box.setPadding(pad, dp(8), dp(8), 0); box.addView(row); under.setPadding(dp(4), dp(2), dp(12), 0); box.addView(under);
            final Runnable keep = () -> { name = cleanName(field.getText().toString()); prefs.edit().putString("name", name).apply(); done.run(); if (!name.isEmpty()) { stats.put("named", 1); earn(); } };
            final android.app.AlertDialog box2 = DialogStyle.builder(a).setTitle(Lang.t("Player name", "Spielername")).setView(box)
                .setPositiveButton(Lang.t("Save", "Speichern"), (d, w) -> keep.run()).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).create();
            field.setOnEditorActionListener((v, action, e) -> { if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE) return false; keep.run(); box2.dismiss(); return true; });      // "Done" on the keyboard saves
            if (box2.getWindow() != null) box2.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            box2.show(); field.requestFocus();
        }

        /** The last twenty finished games are kept, newest first. */
        void keep(String result) {
            try {
                org.json.JSONArray old = new org.json.JSONArray(prefs.getString("archive", "[]")), now = new org.json.JSONArray();
                StringBuilder out = new StringBuilder(); for (int i = 0; i < board.ply; i++) { if (i > 0) out.append(','); out.append(board.moveAt(i)); }
                now.put(new org.json.JSONObject().put("m", out.toString()).put("h", human).put("l", ChessAwards.band(playElo)).put("e", playElo).put("r", result).put("t", System.currentTimeMillis()));
                for (int i = 0; i < old.length() && now.length() < 20; i++) now.put(old.get(i));
                prefs.edit().putString("archive", now.toString()).apply();
            } catch (org.json.JSONException e) { DiagLog.add("chess", "game not kept: " + e.getClass().getSimpleName()); }
        }

        /** A second board with the same game: for her to think on, or to look back at an earlier move. */
        ChessRules copy(int plies) { ChessRules c = new ChessRules(); for (int i = 0; i < plies; i++) c.make(board.moveAt(i)); return c; }

        void stopThinking() { stopReplay(); token++; thinking = false; if (brain != null) brain.cancel(); if (judging != null) { judging.cancel(); judging = null; } }

        void newGame() {
            leaveMenu(); stopThinking(); viewing = false; judged = null; cardHidden = false; animFrom = -1; playElo = genElo; puzzle = null; duo = friend; human = duo ? 1 : side == 0 ? ((System.nanoTime() & 1) == 0 ? 1 : -1) : side; board = new ChessRules(); sans.clear(); selected = -1; targetCount = 0; hintFrom = hintTo = -1; helped = false; counted = false; review = -1; shown = null;
            save(); showGame(); if (!two() && board.side != human) think();
        }

        /** Where the rook stands in a castling move. */
        int rookOf(int m) { int to = ChessRules.to(m); return (to & 7) == 6 ? to + 1 : to - 2; }

        void addTarget(int square, int move, boolean special) {
            for (int i = 0; i < targetCount; i++) if (targets[i] == square) return;
            targets[targetCount] = square; targetMove[targetCount] = move; targetSpecial[targetCount++] = special;
        }

        /** Update 59: special moves show up from either piece. King: the castling square and the rook. Rook: the king. Pawn: en passant and promotion. */
        void select(int s) {
            selected = -1; targetCount = 0;
            if (s < 0 || board.sq[s] * me() <= 0) return;
            int[] m = new int[256]; int n = board.legal(m); boolean rook = Math.abs(board.sq[s]) == ChessRules.R;
            for (int i = 0; i < n; i++) {
                int f = ChessRules.flags(m[i]); boolean castle = (f & ChessRules.F_CASTLE) != 0;
                if (ChessRules.from(m[i]) == s) { addTarget(ChessRules.to(m[i]), m[i], castle || (f & ChessRules.F_EP) != 0 || ChessRules.promo(m[i]) != 0); if (castle) addTarget(rookOf(m[i]), m[i], true); }
                else if (castle && rook && rookOf(m[i]) == s) addTarget(ChessRules.from(m[i]), m[i], true);
            }
            if (targetCount > 0) selected = s;
        }

        int targetAt(int s) { for (int i = 0; i < targetCount; i++) if (targets[i] == s) return i; return -1; }
        boolean target(int s) { return targetAt(s) >= 0; }
        boolean mayMove() { return !closed && !thinking && !viewing && !(puzzle != null && puzzleSolved) && review < 0 && (two() || board.side == human) && board.status() == ChessRules.PLAYING; }

        void tap(int s) {
            if (!mayMove()) { if (board.status() != ChessRules.PLAYING && !cardHidden) { cardHidden = true; view.invalidate(); } return; }
            hintFrom = hintTo = -1; int at = selected >= 0 ? targetAt(s) : -1;
            if (at >= 0) {
                final int move = targetMove[at];
                if (ChessRules.promo(move) == 0) { play(move); return; }
                promote(ChessRules.from(move), ChessRules.to(move)); return;
            }
            select(s); view.invalidate();
        }

        /** Update 62: the four choices as rows, each with the chosen piece in its chosen colour in front of the word. Update 78: the window stands right beside the square the pawn has reached. */
        void promote(final int from, final int to) {
            final int[] kinds = {ChessRules.Q, ChessRules.R, ChessRules.B, ChessRules.N}; String[] words = {Lang.t("Queen", "Dame"), Lang.t("Rook", "Turm"), Lang.t("Bishop", "Läufer"), Lang.t("Knight", "Springer")};
            CharSequence[] rows = new CharSequence[kinds.length];
            for (int i = 0; i < kinds.length; i++) { android.text.SpannableString row = new android.text.SpannableString("  " + words[i]); row.setSpan(new PieceSpan(ChessArt.piece(a, set, boardIndex(), me() * kinds[i]), dp(42), dp(14)), 0, 1, 0); rows[i] = row; }
            originAt(to); DialogStyle.builder(a).setTitle(Lang.t("Promote the pawn to", "Bauer umwandeln in")).setItems(rows, (d, i) -> play(board.find(from, to, kinds[i]))).show();
        }
        /** Lets the next window stand beside this square. The board is one single view, so the square gets a view of its own for that moment. */
        void originAt(int square) {
            int[] b = new int[2], f = new int[2]; view.getLocationOnScreen(b); frame.getLocationOnScreen(f); int cell = view.getWidth() / 8, x = b[0] - f[0] + Math.round(view.left(square)), y = b[1] - f[1] + Math.round(view.top(square));
            View spot = new View(a); frame.addView(spot, new FrameLayout.LayoutParams(cell, cell)); spot.layout(x, y, x + cell, y + cell); Origin.from(spot); frame.removeView(spot);
        }

        void play(int m) {
            if (m == 0 || closed) return;
            if (puzzle != null) { puzzleMove(m); return; }
            boolean takes = board.sq[ChessRules.to(m)] != 0 || (ChessRules.flags(m) & ChessRules.F_EP) != 0;
            // The piece slides to its square, unless the owner just carried it there by hand or turned sliding off.
            animMs = dropped ? 0 : 210; dropped = false;
            if (animMs > 0) { animFrom = ChessRules.from(m); animTo = ChessRules.to(m); animPiece = ChessRules.promo(m) != 0 ? (board.side == 1 ? ChessRules.promo(m) : -ChessRules.promo(m)) : board.sq[animFrom]; animStart = android.os.SystemClock.uptimeMillis(); } else animFrom = -1;
            sans.add(board.san(m)); board.make(m); selected = -1; targetCount = 0;
            int state = board.status(); sound.play(state != ChessRules.PLAYING ? ChessSound.END : board.inCheck() ? ChessSound.CHECK : takes ? ChessSound.CAPTURE : ChessSound.MOVE);
            if (state != ChessRules.PLAYING) { endAt = android.os.SystemClock.uptimeMillis(); cardHidden = false; }
            save(); refresh();
            if (state == ChessRules.PLAYING && !two() && board.side != human) think();
        }

        void think() {
            if (closed || board.status() != ChessRules.PLAYING) return;
            thinking = true; final int mine = ++token; final ChessBrain b = new ChessBrain(copy(board.ply), System.nanoTime()); brain = b; final int lv = playElo;      // the strength this game was started with
            final int known = ChessBook.move(board, new java.util.Random(System.nanoTime()));      // an opening she knows, a different one each time
            refresh();
            Thread t = new Thread(() -> {
                long began = System.nanoTime(); int m = 0;
                try { m = known != 0 ? known : b.chooseElo(lv); } catch (RuntimeException e) { DiagLog.add("chess", "her move failed: " + e.getClass().getSimpleName()); }
                long wait = 450 - (System.nanoTime() - began) / 1000000L;      // a move that comes at once is hard to follow
                if (wait > 0) try { Thread.sleep(wait); } catch (InterruptedException ignored) {}
                final int found = m;
                ui.post(() -> { if (closed || mine != token) return; thinking = false; if (found != 0 && board.legalList().contains(found)) play(found); else refresh(); });
            }, "genesis-chess");
            t.setPriority(Thread.NORM_PRIORITY - 1); t.start();
        }

        void undo() {
            if (closed || viewing || puzzle != null || board.ply == 0) return;
            stopThinking();
            if (two()) { board.unmake(); sans.remove(sans.size() - 1); selected = -1; targetCount = 0; hintFrom = hintTo = -1; animFrom = -1; save(); refresh(); return; }      // between two people one move goes back
            count("takebacks");
            // Back to the owner's last own turn: her answer and the owner's move before it.
            do { board.unmake(); sans.remove(sans.size() - 1); } while (board.ply > 0 && board.side != human);
            selected = -1; targetCount = 0; hintFrom = hintTo = -1; helped = true; animFrom = -1; save(); refresh();
            if (board.side != human) think();
        }

        void hint() {
            if (!mayMove() || puzzle != null) return;
            if (!two()) count("hints"); thinking = true; helped = true; final int mine = ++token; final ChessBrain b = new ChessBrain(copy(board.ply), System.nanoTime()); brain = b; refresh();
            say(Lang.t("I look for a good move for you…", "Ich suche einen guten Zug für dich…"));
            new Thread(() -> {
                int m = 0; try { m = b.choose(6, 1500, 0); } catch (RuntimeException ignored) {}
                final int found = m;
                ui.post(() -> { if (closed || mine != token) return; thinking = false; if (found != 0) { hintFrom = ChessRules.from(found); hintTo = ChessRules.to(found); } save(); refresh(); });
            }, "genesis-chess-hint").start();
        }

        /** After a game: step through it move by move. to = how many moves have been played on the board shown. */
        LinearLayout replayRow; TextView replayKey, replaySpeed; android.widget.SeekBar replayBar; boolean playing; int speedAt = ChessReplay.NORMAL, playToken;
        /** Plays the game forward from the move shown; from the start when it stands at the end. */
        void startReplay() {
            if (closed || !inGame || puzzle != null || board.status() == ChessRules.PLAYING && !viewing) return;
            if (review < 0 || review >= board.ply) lookBack(0);
            playing = true; final int mine = ++playToken; replayKey.setText("⏸");
            ui.postDelayed(new Runnable() { @Override public void run() {
                if (closed || !playing || mine != playToken || !inGame) return;
                if (review < 0 || review >= board.ply) { stopReplay(); return; }
                stepReplay(); if (review >= board.ply) stopReplay(); else ui.postDelayed(this, ChessReplay.delay(speedAt));
            } }, ChessReplay.delay(speedAt));
        }
        void stopReplay() { playing = false; playToken++; if (replayKey != null) replayKey.setText("▶"); }
        /** One move forward with its sound, the piece sliding as in the game. */
        void stepReplay() {
            int m = board.moveAt(review); ChessRules before = copy(review); boolean takes = before.sq[ChessRules.to(m)] != 0 || (ChessRules.flags(m) & ChessRules.F_EP) != 0;
            lookBack(review + 1); sound.play(shown.status() == ChessRules.MATE ? ChessSound.END : shown.inCheck() ? ChessSound.CHECK : takes ? ChessSound.CAPTURE : ChessSound.MOVE);
        }

        void lookBack(int to) {
            review = Math.max(0, Math.min(board.ply, to)); shown = copy(review); animFrom = -1; cardHidden = true; refresh();
        }

        String analyseWord() { return judged == null ? "🔍  " + Lang.t("Analysis", "Analyse") : "⚠️  " + Lang.t("Mistakes", "Fehler"); }
        void askAnalyse(View v) { stopReplay(); analyse(); }

        /** Update 59: she goes through the finished game again and judges every move. Runs beside the screen, with a visible count. */
        void analyse() {
            if (closed || judging != null) return;
            if (judged != null) { firstWeak(); return; }
            final ChessReview job = new ChessReview(); judging = job; final int[] game = new int[board.ply]; for (int i = 0; i < game.length; i++) game[i] = board.moveAt(i);
            final ProgressButton bar = analyse; cardHidden = true; bar.start(); view.invalidate();      // Update 78: the button turns into the bar of its own work
            Thread t = new Thread(() -> {
                ChessReview r = null;
                try { r = ChessReview.run(game, 4, 350, (done, total) -> ui.post(() -> { if (judging == job) bar.progress(done / (float) Math.max(1, total)); }), job); }
                catch (RuntimeException e) { DiagLog.add("chess", "analysis failed: " + e.getClass().getSimpleName()); }
                final ChessReview done = r;
                ui.post(() -> { if (closed || judging != job) return; judging = null;
                    if (done == null) { bar.back(analyseWord()); toast(Lang.t("The analysis did not work. Please try it again.", "Die Analyse hat nicht geklappt. Bitte versuche es noch einmal.")); return; }
                    judged = done; bar.finish(analyseWord(), this::askAnalyse); ChessAwards.add(stats, "analyses", 1); int mine = human == 1 ? done.whiteAccuracy : done.blackAccuracy, worst = 0;
                    for (ChessReview.Move m : done.moves) if (m.white == (human == 1)) worst = Math.max(worst, m.label);
                    if (!viewing && !helped) {       // judged achievements only for a game just played without help
                        if (worst < ChessReview.BLUNDER) stats.put("noblunder", 1); if (worst < ChessReview.MISTAKE) stats.put("nomistake", 1);
                        if (!duo && board.status() == ChessRules.MATE && board.side != human) for (int mark : new int[]{70, 80, 90, 95}) if (mine >= mark) stats.put("acc." + mark, 1);
                    }
                    earn(); firstWeak(); });
            }, "genesis-chess-review");
            t.setPriority(Thread.NORM_PRIORITY - 1); t.start();
        }

        /** Jumps to the owner's next weak move after the one shown, and starts again from the front after the last. */
        void firstWeak() {
            int n = judged.moves.size(), start = review < 0 || review >= n ? 0 : review;
            for (int k = 0; k < n; k++) { int i = (start + k) % n; ChessReview.Move m = judged.moves.get(i); if (m.white == (human == 1) && m.label >= ChessReview.MISTAKE) { lookBack(i + 1); return; } }
            lookBack(review < 0 ? 0 : review);
        }

        String score() {
            return "Elo " + ChessAwards.RANGE[level] + ": " + prefs.getInt("win" + level, 0) + Lang.t(" won, ", " gewonnen, ") + prefs.getInt("loss" + level, 0) + Lang.t(" lost, ", " verloren, ") + prefs.getInt("draw" + level, 0) + Lang.t(" drawn", " remis");
        }

        /** Update 62: the lines above the board: the first one strong, the rest smaller and softer. */
        void say(String text) {
            int cut = text.indexOf('\n'); android.text.SpannableString out = new android.text.SpannableString(text);
            out.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, cut < 0 ? text.length() : cut, 0); out.setSpan(new android.text.style.RelativeSizeSpan(1.18f), 0, cut < 0 ? text.length() : cut, 0);
            if (cut >= 0) out.setSpan(new android.text.style.ForegroundColorSpan(0xFFE2DDF7), cut, text.length(), 0);
            status.setText(out);
        }

        void key(int i, String text, View.OnClickListener tap) { keys[i].setText(text); paint(keys[i], false); keys[i].setOnClickListener(tap); keys[i].setVisibility(text == null ? View.GONE : View.VISIBLE); }

        void refresh() {
            if (closed || !inGame) return;
            if (puzzle != null) { refreshPuzzle(); return; }
            int state = board.status(); String line; boolean over = state != ChessRules.PLAYING; String opening = ChessBook.title(shown != null ? shown : board, Lang.german());
            if (!over) {
                line = two() ? (board.side == 1 ? Lang.t("White to move", "Weiß ist am Zug") : Lang.t("Black to move", "Schwarz ist am Zug")) + (board.inCheck() ? Lang.t(" · check!", " · Schach!") : "") + (hintFrom >= 0 ? Lang.t(" · idea: ", " · Idee: ") + ChessRules.name(hintFrom) + "–" + ChessRules.name(hintTo) : "")
                    : (thinking && board.side != human ? Lang.t("I am thinking…", "Ich denke nach…")
                    : (board.side == human ? Lang.t("Your move", "Du bist am Zug") : Lang.t("My move", "Ich bin am Zug")) + (board.inCheck() ? Lang.t(" · check!", " · Schach!") : "")
                      + (hintFrom >= 0 ? Lang.t(" · my idea: ", " · meine Idee: ") + ChessRules.name(hintFrom) + "–" + ChessRules.name(hintTo) : ""))
                    ;
            } else {
                String result; String key;
                if (state == ChessRules.MATE) { boolean won = board.side != human; result = two() ? (board.side == -1 ? Lang.t("Checkmate. White won!", "Schachmatt. Weiß hat gewonnen!") : Lang.t("Checkmate. Black won!", "Schachmatt. Schwarz hat gewonnen!")) : won ? Lang.t("Checkmate. You won!", "Schachmatt. Du hast gewonnen!") : Lang.t("Checkmate. I won.", "Schachmatt. Ich habe gewonnen."); key = won ? "win" : "loss"; }
                else { key = "draw"; result = state == ChessRules.STALEMATE ? Lang.t("Draw: stalemate (no legal move, no check).", "Remis: Patt (kein erlaubter Zug, kein Schach).") : state == ChessRules.DRAW_FIFTY ? Lang.t("Draw: 50 moves without a capture or pawn move.", "Remis: 50 Züge ohne Schlagen oder Bauernzug.") : state == ChessRules.DRAW_REPEAT ? Lang.t("Draw: the same position three times.", "Remis: dreimal dieselbe Stellung.") : Lang.t("Draw: too little material to mate.", "Remis: zu wenig Material zum Mattsetzen."); }
                lastResult = result;
                if (!counted && !viewing && two()) { counted = true; rated = false; save(); }      // a game between two people is not counted: no score, no Elo, no achievements, not in the last games
                if (!counted && !viewing) { counted = true; keep(key); rated = !helped; final int was = elo, had = have.size();
                    if (!helped) {       // only games played without take-back and hint count for the score, the Elo and the achievements
                        int range = ChessAwards.band(playElo);
                        prefs.edit().putInt(key + range, prefs.getInt(key + range, 0) + 1).apply();
                        int[] game = new int[board.ply]; for (int i = 0; i < game.length; i++) game[i] = board.moveAt(i);
                        ChessAwards.game(stats, game, human, range, look, set, original); elo = ChessAwards.eloAgainst(elo, playElo, "win".equals(key) ? 1 : "loss".equals(key) ? 0 : 0.5); earn(); eloChange = elo - was; gained = have.size() - had;
                    }
                    save(); }
                String exact = judged == null ? "" : two() ? Lang.t("Accuracy: White ", "Genauigkeit: Weiß ") + judged.whiteAccuracy + Lang.t(" % · Black ", " % · Schwarz ") + judged.blackAccuracy + " %" : Lang.t("Accuracy: you ", "Genauigkeit: du ") + (human == 1 ? judged.whiteAccuracy : judged.blackAccuracy) + " % · Gen " + (human == 1 ? judged.blackAccuracy : judged.whiteAccuracy) + " %";
                if (review >= 0) {
                    ChessReview.Move m = judged != null && review > 0 && review <= judged.moves.size() ? judged.moves.get(review - 1) : null;
                    line = Lang.t("Move ", "Zug ") + review + Lang.t(" of ", " von ") + board.ply + (review > 0 ? " · " + sans.get(review - 1) + (m == null ? "" : ChessReview.mark(m.label) + " · " + ChessReview.labelName(m.label)) : "") + "\n" + (exact.isEmpty() ? result : exact);
                } else { String more = !exact.isEmpty() ? exact : viewing ? Lang.t("An earlier game.", "Eine frühere Partie.") : rated && counted ? "Elo " + (eloChange >= 0 ? "+" : "") + eloChange + (gained > 0 ? "  ·  🏅 +" + gained : "") : ""; line = result + (more.isEmpty() ? "" : "\n" + more); }      // Update 64: the score and the clean-game rule are no longer shown here; they are on the start page and in the rules
            }
            say(line);
            if (opened != null) { opened.setText("📖  " + opening); if (puzzle == null) opened.setVisibility(opening.isEmpty() ? View.INVISIBLE : View.VISIBLE); }
            if (ahead[0] != null) { int lead = lead(shown != null ? shown : board, human); ahead[1].setText("+" + lead); ahead[1].setVisibility(lead > 0 ? View.VISIBLE : View.GONE); ahead[0].setText("+" + -lead); ahead[0].setVisibility(lead < 0 ? View.VISIBLE : View.GONE);
                lamps[1].setVisibility(!over && !viewing && board.side == human ? View.VISIBLE : View.INVISIBLE); lamps[0].setVisibility(!over && !viewing && board.side != human ? View.VISIBLE : View.INVISIBLE); }
            ChessReview.Move seen = judged != null && review > 0 && review <= judged.moves.size() ? judged.moves.get(review - 1) : null;
            if (seen != null) {
                // Looking at one judged move: what she thinks of it, in words.
                String who = two() ? (seen.white ? Lang.t("White: ", "Weiß: ") : Lang.t("Black: ", "Schwarz: ")) : seen.white == (human == 1) ? Lang.t("Your move ", "Dein Zug ") : Lang.t("My move ", "Mein Zug ");
                moves.setText(who + seen.san + ChessReview.mark(seen.label) + ": " + ChessReview.labelName(seen.label) + "." + (seen.why.isEmpty() ? (seen.label <= ChessReview.GOOD ? "" : " " + Lang.t(seen.bestSan + " was a little better.", seen.bestSan + " war etwas besser.")) : "\n" + seen.why));
                moves.setTextColor(TEXT);
            } else {
                moves.setText(!sans.isEmpty() ? "" : two() ? Lang.t("Two players on this phone. White begins. After each move, hand the phone over. This game is not counted.", "Zwei Spieler an diesem Handy. Weiß beginnt. Gebt das Handy nach jedem Zug weiter. Diese Partie wird nicht gezählt.") : human == 1 ? Lang.t("You play White. Tap a piece, then the square it should go to, or drag it there.", "Du spielst Weiß. Tippe eine Figur an, dann das Zielfeld, oder ziehe sie dorthin.") : Lang.t("You play Black. Tap a piece, then the square it should go to, or drag it there.", "Du spielst Schwarz. Tippe eine Figur an, dann das Zielfeld, oder ziehe sie dorthin."));
                moves.setTextColor(SECOND);
            }
            movesScroll.setVisibility(moves.length() == 0 ? View.INVISIBLE : View.VISIBLE);      // the place stays, so the buttons keep their position
            writeLine(over);
            reviewRow.setVisibility(over ? View.VISIBLE : View.GONE);
            replayRow.setVisibility(over ? View.VISIBLE : View.GONE); if (over) { replayBar.setMax(Math.max(1, board.ply)); replayBar.setProgress(review < 0 ? board.ply : review); }
            if (over) {
                if (judging == null) analyse.setText(analyseWord());
                if (viewing) key(0, face("🗃️", Lang.t("Last games", "Letzte Partien")), v -> { stopThinking(); viewing = false; judged = null; load(); showArchive(); });      // an old game is only looked at; it never starts or replaces a game
                else { key(0, face("🔄", Lang.t("Rematch", "Revanche")), v -> { count("rematches"); newGame(); }); gold(keys[0]); }
                key(1, face("🏠", Lang.t("Menu", "Menü")), v -> showMenu()); key(2, null, null); key(3, null, null);
            } else {
                key(0, face("↩️", Lang.t("Take back", "Zurück")), v -> undo()); key(1, face("💡", Lang.t("Hint", "Tipp")), v -> hint()); key(2, null, null); key(3, face("🏠", Lang.t("Menu", "Menü")), v -> showMenu());
            }
            view.invalidate(); takenTop.invalidate(); takenBottom.invalidate();
        }

        /** Update 64: all moves in one line that is moved sideways. The move on the board is marked; after the game a tap on a move shows it. */
        void writeLine(final boolean over) {
            android.text.SpannableStringBuilder list = new android.text.SpannableStringBuilder(); final int at = (review < 0 ? sans.size() : review) - 1; int markAt = -1;
            for (int i = 0; i < sans.size(); i++) {
                if (i % 2 == 0) { int n = list.length(); list.append(String.valueOf(i / 2 + 1)).append(". "); list.setSpan(new android.text.style.ForegroundColorSpan(SECOND), n, list.length(), 0); }
                int start = list.length(); list.append(" ").append(sans.get(i)); if (judged != null && i < judged.moves.size()) list.append(ChessReview.mark(judged.moves.get(i).label)); list.append(" "); int end = list.length();
                if (i == at) { markAt = start; list.setSpan(new android.text.style.BackgroundColorSpan(MotionMath.alpha(tint.accent, 0.4f)), start, end, 0); list.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), start, end, 0); }
                if (over) { final int to = i + 1; list.setSpan(new android.text.style.ClickableSpan() {
                    @Override public void onClick(View v) { stopReplay(); lookBack(to); }
                    @Override public void updateDrawState(android.text.TextPaint p) {}      // no underline, no link colour
                }, start, end, 0); }
                list.append(i % 2 == 0 ? " " : "    ");
            }
            if (list.length() == 0) list.append(Lang.t("The moves appear here.", "Hier erscheinen die Züge."));
            line.setText(list); line.setMovementMethod(over ? android.text.method.LinkMovementMethod.getInstance() : null); line.setTextColor(sans.isEmpty() ? SECOND : TEXT);
            final int mark = markAt;
            lineScroll.post(() -> { if (closed || line.getLayout() == null) return; int x = mark < 0 ? 0 : (int) line.getLayout().getPrimaryHorizontal(mark) + line.getPaddingLeft(); lineScroll.smoothScrollTo(Math.max(0, x - lineScroll.getWidth() / 2), 0); });
        }

        /** A taken piece as a simple one-colour shape with a black edge. */
        Bitmap shape(int kind, boolean bright) {
            int key = kind * 4 + (bright ? 1 : 0) + look * 64 + set * 1024; Bitmap done = shapes.get(key); if (done != null) return done;
            Bitmap src = ChessArt.piece(a, set, ChessArt.ORIGINAL, kind); if (src == null) return null;
            Bitmap alpha = src.extractAlpha(); int edge = Math.max(2, src.getHeight() / 26), w = src.getWidth() + 2 * edge, h = src.getHeight() + 2 * edge;
            Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(out); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setColor(0xFF0E0D14);
            for (int i = 0; i < 12; i++) { double turn = i * Math.PI / 6; c.drawBitmap(alpha, edge + (float) Math.cos(turn) * edge, edge + (float) Math.sin(turn) * edge, p); }
            p.setColor(bright ? ChessTint.TAKEN_WHITE : ChessTint.TAKEN_BLACK); c.drawBitmap(alpha, edge, edge, p);      // Update 62: always plain white and plain black
            alpha.recycle(); shapes.put(key, out); return out;
        }

        // Update 64: one look for all of chess. A deep violet background with a soft gold and a soft green glow, cards like glass, gold only for what matters.
        static final int GOLD = 0xFFF2D24B, INK = 0xFF1D1546, SOFT = 0xFFD9D2FF;
        android.graphics.drawable.Drawable backdrop() {
            GradientDrawable base = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFF3A2F7A, 0xFF241D52, 0xFF120F2A});
            GradientDrawable sun = new GradientDrawable(); sun.setGradientType(GradientDrawable.RADIAL_GRADIENT); sun.setColors(new int[]{0x3DF2D24B, 0x00F2D24B}); sun.setGradientRadius(dp(300)); sun.setGradientCenter(0.92f, 0f);
            GradientDrawable leaf = new GradientDrawable(); leaf.setGradientType(GradientDrawable.RADIAL_GRADIENT); leaf.setColors(new int[]{0x265BE3B0, 0x005BE3B0}); leaf.setGradientRadius(dp(300)); leaf.setGradientCenter(0f, 1f);
            return new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base, sun, leaf});
        }
        GradientDrawable glass(float radius) { GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x2BFFFFFF, 0x0FFFFFFF}); d.setCornerRadius(radius); d.setStroke(Math.max(1, dp(1)), 0x2EFFFFFF); return d; }
        /** The gold look for the one button that matters most on a page. */
        void gold(TextView t) { GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{0xFFFFE98A, 0xFFF2C230, 0xFFD99A12}); d.setCornerRadius(dp(28)); t.setBackground(d); t.setTextColor(0xFF3A2800); }
        /** A glass card with a small title in capital letters. */
        LinearLayout card(String title) {
            LinearLayout c = new LinearLayout(a); c.setOrientation(LinearLayout.VERTICAL); c.setPadding(dp(12), dp(12), dp(12), dp(12)); c.setBackground(glass(dp(22)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(4), dp(10), dp(4), 0); c.setLayoutParams(lp);
            if (!title.isEmpty()) { TextView t = label(title, 12, 0xFFB9B0EE, true); t.setAllCaps(true); t.setLetterSpacing(0.14f); t.setPadding(dp(4), 0, 0, dp(8)); c.addView(t); }
            return c;
        }

        TextView label(String text, float size, int colour, boolean bold) {
            TextView t = new Icons.Label(a); t.setText(text); t.setTextSize(size); t.setTextColor(colour); if (bold) t.setTypeface(Typeface.DEFAULT_BOLD); return t;
        }

        TextView chip(String text, View.OnClickListener tap) {
            TextView t = label(text, 15, ACCENT, true); t.setGravity(Gravity.CENTER); t.setMinHeight(dp(48)); t.setPadding(dp(14), 0, dp(14), 0); t.setOnClickListener(tap); paint(t, false); return t;
        }

        void paint(TextView t, boolean chosen) {
            if (chosen) { GradientDrawable on = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{MotionMath.mixColor(tint.accent, 0xFFFFFFFF, 0.32f), tint.accent}); on.setCornerRadius(dp(24)); t.setBackground(on); t.setTextColor(INK); } else { t.setBackground(glass(dp(24))); t.setTextColor(SOFT); }
        }

        void miniBoard(Canvas c, float w, float h, int squares, int light, int dark, float round) {
            // Update 64: the small board is painted into its own picture and then drawn as one rounded shape. The old way cut the corners afterwards
            // and could leave thin lines of a square behind the round corners.
            int bw = Math.max(1, Math.round(w)), bh = Math.max(1, Math.round(h)); Bitmap board = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888); Canvas b = new Canvas(board); Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            float cell = bw / (float) squares; for (int y = 0; y < squares; y++) for (int x = 0; x < squares; x++) { p.setColor(((x + y) & 1) == 0 ? light : dark); b.drawRect(x * cell, y * cell, (x + 1) * cell, (y + 1) * cell, p); }
            p.setShader(new LinearGradient(0, 0, bw, bh, new int[]{0x38FFFFFF, 0x00FFFFFF, 0x2E000000}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP)); b.drawRect(0, 0, bw, bh, p);
            Paint out = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); out.setShader(new android.graphics.BitmapShader(board, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)); c.drawRoundRect(new RectF(0, 0, w, h), round, round, out);
        }

        void piece(Canvas c, Bitmap b, float x, float y, float cell, Paint p) {
            if (b == null) return; float scale = cell * 0.9f / 208f, w = b.getWidth() * scale, h = b.getHeight() * scale;
            if (w > cell * 0.96f) { float k = cell * 0.96f / w; w *= k; h *= k; }
            c.drawBitmap(b, null, new RectF(x + (cell - w) / 2, y + cell * 0.95f - h, x + (cell + w) / 2, y + cell * 0.95f), p);
        }

        /** Update 61: a button only as wide as its words (never stretched over the screen), with an icon in front. */
        TextView pill(String icon, String text, boolean primary, View.OnClickListener tap) {
            TextView t = chip((icon.isEmpty() ? "" : icon + "  ") + text, tap); t.setPadding(dp(22), 0, dp(22), 0); t.setMinWidth(dp(96)); paint(t, primary); return t;
        }
        /** Views side by side in the middle of the page, each as wide as it needs. */
        LinearLayout line(View... views) {
            LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.CENTER);
            for (View v : views) { LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(4), dp(4), dp(4), dp(4)); row.addView(v, lp); }
            return row;
        }
        /** Update 78: buttons side by side; below each other, all equally wide, when their words do not fit into one row. */
        LinearLayout fitting(final View... views) {
            LinearLayout row = new LinearLayout(a) { @Override protected void onMeasure(int w, int h) {
                int need = 0, most = dp(240); for (View v : views) { v.measure(0, 0); need += v.getMeasuredWidth() + dp(8); most = Math.max(most, v.getMeasuredWidth()); }
                boolean stack = need > MeasureSpec.getSize(w); setOrientation(stack ? VERTICAL : HORIZONTAL);
                for (View v : views) v.getLayoutParams().width = stack ? Math.min(most, MeasureSpec.getSize(w) - dp(8)) : ViewGroup.LayoutParams.WRAP_CONTENT;
                super.onMeasure(w, h);
            } };
            row.setGravity(Gravity.CENTER); row.setBaselineAligned(false); row.setClipChildren(false);
            for (View v : views) { LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(dp(4), dp(4), dp(4), dp(4)); row.addView(v, lp); }
            return row;
        }
        /** Update 78: a control in the middle of its row, never wider than the page. {@code wide} below 0 = the whole row. */
        FrameLayout middle(final int wide) {
            return new FrameLayout(a) { @Override protected void onMeasure(int w, int h) { for (int i = 0; i < getChildCount(); i++) { LayoutParams lp = (LayoutParams) getChildAt(i).getLayoutParams(); lp.width = wide < 0 ? LayoutParams.MATCH_PARENT : Math.min(wide, MeasureSpec.getSize(w)); lp.gravity = Gravity.CENTER_HORIZONTAL; } super.onMeasure(w, h); } };
        }
        /** Update 78: a choice of short words with a gliding pill, only as wide as the words need. */
        int pillsWide(String[] names) {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL)); p.setTextSize(14 * a.getResources().getDisplayMetrics().scaledDensity);
            float most = dp(88); for (String n : names) most = Math.max(most, p.measureText(n) + dp(28)); return Math.round(names.length * most) + dp(8);
        }
        /** A tile: a big icon, a name and one small line. Used for the pages and for the side to play. */
        TextView tile(String icon, String title, String small, View.OnClickListener tap) {
            android.text.SpannableString text = new android.text.SpannableString(icon + "\n" + title + (small.isEmpty() ? "" : "\n" + small));
            text.setSpan(new android.text.style.RelativeSizeSpan(1.7f), 0, icon.length(), 0);
            if (!small.isEmpty()) { int from = text.length() - small.length(); text.setSpan(new android.text.style.RelativeSizeSpan(0.82f), from, text.length(), 0); text.setSpan(new android.text.style.ForegroundColorSpan(SOFT), from, text.length(), 0); }      // Update 78: brighter, so it can be read inside a frame of every board colour
            TextView t = new TextView(a); t.setText(text); t.setTextSize(15); t.setTextColor(TEXT); t.setTypeface(Typeface.DEFAULT_BOLD); t.setGravity(Gravity.CENTER); t.setLineSpacing(0, 1.15f); t.setPadding(dp(6), dp(12), dp(6), dp(12)); t.setOnClickListener(tap); t.setBackground(glass(dp(20))); return t;
        }
        /** Update 78: tiles of which one is chosen. The coloured frame glides to the tapped one; a tap on the chosen one does nothing. */
        Frames frames(int chosen, final Strip.Chosen pick, TextView... all) {
            final Frames row = new Frames(a, chosen);
            for (int i = 0; i < all.length; i++) {
                final int index = i; all[i].setOnClickListener(v -> { if (index == row.at) return; row.choose(index); pick.chosen(index); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1); lp.setMargins(dp(4), dp(4), dp(4), dp(4)); row.addView(all[i], lp);
            }
            row.mark(); now(() -> row.colour(tint.accent)); return row;
        }
        /** Tiles in one row, all the same width. */
        LinearLayout tiles(TextView... all) {
            LinearLayout row = new Tiles(a);
            for (TextView t : all) { LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1); lp.setMargins(dp(4), dp(4), dp(4), dp(4)); row.addView(t, lp); }
            return row;
        }
        void showMenu() {
            if (search != null) { search.open(false); search = null; } writing(false); recolour.clear(); stopThinking(); inGame = false; atMenu = true; review = -1; shown = null; judged = null; if (viewing || puzzle != null) { viewing = false; puzzle = null; load(); } save();
            ScrollView scroll = new ScrollView(a); LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); int pad = dp(12); root.setPadding(pad, pad, pad, dp(24)); scroll.addView(root);
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(label("♟  " + Lang.t("Chess against Gen", "Schach gegen Gen"), 22, TEXT, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            TextView close = chip("✕", v -> dialog.dismiss()); close.setContentDescription(Lang.t("Close", "Schließen")); close.setPadding(0, 0, 0, 0); top.addView(close, new LinearLayout.LayoutParams(dp(48), dp(48))); root.addView(top);
            final TextView tally = label(score(), 13, SECOND, false); tally.setPadding(dp(4), dp(4), 0, 0);      // the score against this strength; it stands in the Opponent card
            root.addView(nameCard());

            // The main action first: no scrolling to the bottom to start a game.
            boolean running = board.ply > 0 && board.status() == ChessRules.PLAYING;
            if (running) {
                TextView go = pill("▶", Lang.t("Continue", "Fortsetzen"), true, v -> { leaveMenu(); showGame(); if (!two() && board.side != human) think(); }); go.setTextSize(17); go.setMinHeight(dp(56)); gold(go);
                // Update 78: a new game ends the running one for good, so this button is held.
                HoldButton fresh = new HoldButton(a, tint, "＋  " + Lang.t("Hold for a new game", "Halten: neue Partie"), Lang.t("New game", "Neue Partie"), this::newGame).icon(false).shape(0, 28);
                fresh.setMinimumHeight(dp(56)); fresh.setMinHeight(dp(56)); fresh.setContentDescription(Lang.t("New game", "Neue Partie")); root.addView(fitting(go, fresh));
            } else { TextView play = pill("▶", Lang.t("Play", "Spielen"), true, v -> newGame()); play.setMinHeight(dp(56)); play.setLetterSpacing(0.08f); play.setMinWidth(dp(240)); play.setTextSize(19); gold(play); root.addView(line(play)); }
            root.addView(tiles(tile("🧩", Lang.t("PUZZLES", "RÄTSEL"), solvedCount() + " / " + Math.max(1500, solved.length()), v -> showPuzzle(puzzleAt)), tile("🏅", Lang.t("ACHIEVEMENTS", "ERFOLGE"), have.size() + " / " + ChessAwards.ALL.size(), v -> showAwards())));
            root.addView(tiles(tile("🗃️", Lang.t("LAST GAMES", "LETZTE PARTIEN"), kept() + Lang.t(" kept", " aufbewahrt"), v -> showArchive()), tile("📖", Lang.t("RULES", "REGELN"), ChessGuide.PAGES.length + Lang.t(" pages", " Seiten"), v -> showRules())));

            // Attacker = White (moves first), Defender = Black.
            final View sideRow = frames(side == 1 ? 0 : side == -1 ? 1 : 2, index -> { side = index == 0 ? 1 : index == 1 ? -1 : 0; save(); },
                tile("🪓", Lang.t("Attacker", "Angreifer"), Lang.t("White, moves first", "Weiß, zieht zuerst"), null), tile("🛡", Lang.t("Defender", "Verteidiger"), Lang.t("Black", "Schwarz"), null), tile("🎲", Lang.t("Random", "Zufall"), Lang.t("either one", "eins von beiden"), null));
            final LinearLayout foe = card(Lang.t("Opponent", "Gegner"));
            // Update 70: against Gen, or against a friend on this phone.
            final List<View> forGen = new ArrayList<>(); final TextView withFriend = label(Lang.t("White is at the bottom and begins. After each move, hand the phone over. Games against a friend are not counted: no score, no Elo, no achievements.", "Weiß ist unten und beginnt. Gebt das Handy nach jedem Zug weiter. Partien gegen einen Freund werden nicht gezählt: keine Bilanz, kein Elo, keine Erfolge."), 13, SECOND, false); withFriend.setPadding(dp(4), dp(8), dp(4), 0);
            final Runnable whoNow = () -> { for (View v : forGen) v.setVisibility(friend ? View.GONE : View.VISIBLE); withFriend.setVisibility(friend ? View.VISIBLE : View.GONE); };
            foe.addView(frames(friend ? 1 : 0, index -> { friend = index == 1; whoNow.run(); save(); }, tile("🤖", "Gen", Lang.t("she plays against you", "sie spielt gegen dich"), null), tile("👥", Lang.t("Friend", "Freund"), Lang.t("two on this phone", "zu zweit an diesem Handy"), null)));
            foe.addView(withFriend); foe.addView(sideRow); forGen.add(sideRow);
            // Update 60: her strength as an Elo number on a slider, in steps of 50.
            final TextView about = label(eloName(genElo), 14, SECOND, false); final TextView number = label("Elo " + genElo, 26, ACCENT, true); number.setGravity(Gravity.CENTER); number.setPadding(0, dp(8), 0, 0); foe.addView(number);
            android.widget.SeekBar bar = new android.widget.SeekBar(a); bar.setMax((ChessBrain.ELO_MAX - ChessBrain.ELO_MIN) / ChessBrain.ELO_STEP); bar.setProgress((genElo - ChessBrain.ELO_MIN) / ChessBrain.ELO_STEP); bar.setPadding(dp(18), dp(10), dp(18), dp(10));
            bar.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF)); now(() -> { number.setTextColor(tint.accent); bar.setProgressTintList(android.content.res.ColorStateList.valueOf(tint.accent)); });
            bar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(android.widget.SeekBar b, int value, boolean byOwner) { genElo = ChessBrain.ELO_MIN + value * ChessBrain.ELO_STEP; level = ChessAwards.band(genElo); number.setText("Elo " + genElo); about.setText(eloName(genElo)); tally.setText(score()); }
                @Override public void onStartTrackingTouch(android.widget.SeekBar b) {}
                @Override public void onStopTrackingTouch(android.widget.SeekBar b) { save(); }
            });
            foe.addView(bar, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            about.setPadding(dp(4), dp(6), 0, 0); foe.addView(about); foe.addView(tally); root.addView(foe); forGen.add(number); forGen.add(bar); forGen.add(about); forGen.add(tally); whoNow.run();

            final TextView boardName = label("", 18, TEXT, true); boardName.setGravity(Gravity.CENTER); final Strip[] strips = new Strip[2];
            final LinearLayout style = card(Lang.t("Look", "Aussehen")); style.addView(boardName);
            strips[0] = new Strip(a, ChessTint.BOARDS, dp(104), dp(4), ChessTint.place(look), (c, i, w, h) -> miniBoard(c, w, h, 4, ChessTint.LIGHT[ChessTint.SHOWN[i]], ChessTint.DARK[ChessTint.SHOWN[i]], dp(12)));      // Classic first
            style.addView(strips[0], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            // Update 62: scrolling only shows a board; it becomes the board to play on with "Select". On the chosen one the button says "Selected".
            final int[] peek = {look}; final TextView pickBoard = pill("", "", false, null); style.addView(line(pickBoard));
            final Runnable pickText = () -> { boolean mine = peek[0] == look; pickBoard.setText(mine ? "✓  " + Lang.t("Selected", "Gewählt") : Lang.t("Select", "Wählen")); paint(pickBoard, mine); };

            final TextView setName = label("", 18, TEXT, true); setName.setGravity(Gravity.CENTER);
            setName.setPadding(0, dp(12), 0, 0); style.addView(setName);
            final Paint smooth = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
            strips[1] = new Strip(a, ChessTint.SETS.length, dp(124), dp(4), set, (c, i, w, h) -> {
                // Update 61: the chosen board is always the background here, with matched and with original piece colours.
                miniBoard(c, w, h, 2, ChessTint.LIGHT[peek[0]], ChessTint.DARK[peek[0]], dp(12)); if (dressed == BARE) return; float cell = w / 2; int b = dressed;
                piece(c, ChessArt.piece(a, i, b, -ChessRules.K), 0, 0, cell, smooth); piece(c, ChessArt.piece(a, i, b, -ChessRules.N), cell, 0, cell, smooth);
                piece(c, ChessArt.piece(a, i, b, ChessRules.Q), 0, cell, cell, smooth); piece(c, ChessArt.piece(a, i, b, ChessRules.K), cell, cell, cell, smooth);
            });
            style.addView(strips[1], new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            final Runnable names = () -> { boardName.setText(ChessTint.boardName(peek[0])); boardName.setTextColor(ChessTint.light(ChessTint.DARK[peek[0]]) < 0.3f ? TEXT : ChessTint.CONTROL[peek[0]]); setName.setText(ChessTint.setName(set)); pickText.run(); };
            final Runnable dress = () -> dress(original ? ChessArt.ORIGINAL : peek[0], strips[1]); dress.run();
            strips[0].chosen = i -> { peek[0] = ChessTint.SHOWN[i]; names.run(); strips[1].repaint(); if (!original) dress.run(); };
            pickBoard.setOnClickListener(v -> { if (peek[0] == look) return; look = peek[0]; dye(); count("spins"); save(); for (Runnable r : recolour) r.run(); pickText.run(); });
            strips[1].chosen = i -> { set = i; names.run(); save(); };
            final String[] worn = {"🎨  " + Lang.t("Matched", "Passend"), "🖼  " + Lang.t("Original", "Original")}; final FrameLayout wornAt = middle(pillsWide(worn)); wornAt.setPadding(0, dp(6), 0, dp(4)); style.addView(wornAt);
            now(() -> { wornAt.removeAllViews(); wornAt.addView(new PillTabs(a, tint, worn, original ? 1 : 0, i -> { original = i == 1; dress.run(); save(); })); });
            names.run(); root.addView(style);

            final LinearLayout audio = card(Lang.t("Sound", "Ton"));
            // Update 78: on or off is a switch now; it changes in place.
            final FrameLayout toneAt = middle(-1); audio.addView(toneAt);
            now(() -> {
                final SquashSwitch tone = new SquashSwitch(a, tint); tone.setTextSize(16); tone.setPadding(dp(4), 0, dp(4), 0); final Runnable toneText = () -> tone.setText(Icons.lead(a, sound.on ? "🔊  " + Lang.t("Sound is on", "Ton ist an") : "🔇  " + Lang.t("Sound is off", "Ton ist aus"), 0f)); toneText.run(); tone.setChecked(sound.on);
                tone.setOnCheckedChangeListener((b, on) -> { sound.on = on; if (on) sound.play(ChessSound.MOVE); toneText.run(); save(); }); toneAt.removeAllViews(); toneAt.addView(tone);
            });
            // Update 63: how loud the chess sounds are.
            final TextView loud = label("", 14, SECOND, false); loud.setGravity(Gravity.CENTER); final Runnable loudText = () -> loud.setText(Lang.t("Volume: ", "Lautstärke: ") + Math.round(sound.volume() * 100) + " %"); loudText.run(); audio.addView(loud);
            android.widget.SeekBar vol = new android.widget.SeekBar(a); vol.setMax(20); vol.setProgress(Math.round(sound.volume() * 20)); vol.setPadding(dp(18), dp(10), dp(18), dp(10));
            now(() -> { vol.setProgressTintList(android.content.res.ColorStateList.valueOf(tint.accent)); vol.setThumbTintList(android.content.res.ColorStateList.valueOf(tint.accent)); }); vol.setContentDescription(Lang.t("Volume", "Lautstärke"));
            vol.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(android.widget.SeekBar b, int value, boolean byOwner) { sound.volume(value / 20f); loudText.run(); }
                @Override public void onStartTrackingTouch(android.widget.SeekBar b) {}
                @Override public void onStopTrackingTouch(android.widget.SeekBar b) { if (sound.on) sound.play(ChessSound.MOVE); save(); }
            });
            audio.addView(vol, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); root.addView(audio);
            frame.removeAllViews(); frame.addView(scroll); menuView = scroll; final int back = menuY; scroll.post(() -> scroll.scrollTo(0, back));
        }

        /**
         * Update 78: the sixteen pieces of the look card are coloured beside the screen. Before, every swipe to another board and every change of the
         * piece colours stood still for that moment; now the pictures shown last stay until the new ones are ready.
         */
        static final int BARE = Integer.MIN_VALUE; int dressed = BARE; volatile int dressing;
        void dress(final int colours, final Strip show) {
            final int mine = ++dressing;
            new Thread(() -> {
                for (int i = 0; i < ChessTint.SETS.length; i++) for (int kind : new int[]{-ChessRules.K, -ChessRules.N, ChessRules.Q, ChessRules.K}) { if (mine != dressing) return; ChessArt.piece(a, i, colours, kind); }
                ui.post(() -> { if (closed || mine != dressing) return; dressed = colours; show.repaint(); });
            }, "chess-dress").start();
        }

        int kept() { try { return new org.json.JSONArray(prefs.getString("archive", "[]")).length(); } catch (org.json.JSONException e) { return 0; } }

        /** The last twenty finished games; tap one to look at it again and let her analyse it. */
        void showArchive() {
            leaveMenu(); atMenu = false; inGame = false;
            ScrollView scroll = new ScrollView(a); LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); int pad = dp(14); root.setPadding(pad, pad, pad, pad); scroll.addView(root);
            LinearLayout top = new LinearLayout(a); top.setGravity(Gravity.CENTER_VERTICAL);
            top.addView(label(Lang.t("Last games", "Letzte Partien"), 22, TEXT, true), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            top.addView(chip("←  " + Lang.t("Back", "Zurück"), v -> showMenu())); root.addView(top);
            org.json.JSONArray list; try { list = new org.json.JSONArray(prefs.getString("archive", "[]")); } catch (org.json.JSONException e) { list = new org.json.JSONArray(); }
            if (list.length() == 0) { TextView none = label(Lang.t("No finished game yet. The last 20 are kept here.", "Noch keine beendete Partie. Die letzten 20 werden hier aufbewahrt."), 15, SECOND, false); none.setPadding(0, dp(18), 0, 0); root.addView(none); }
            java.text.DateFormat day = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT);
            for (int i = 0; i < list.length(); i++) {
                final org.json.JSONObject o = list.optJSONObject(i); if (o == null) continue;
                String r = o.optString("r"), result = "win".equals(r) ? Lang.t("You won", "Du hast gewonnen") : "loss".equals(r) ? Lang.t("I won", "Ich habe gewonnen") : Lang.t("Draw", "Remis"); String m = o.optString("m"); int count = m.isEmpty() ? 0 : m.split(",").length;
                TextView row = chip(day.format(new java.util.Date(o.optLong("t"))) + "\n" + result + " · " + "Elo " + (o.has("e") ? String.valueOf(o.optInt("e")) : ChessAwards.RANGE[Math.max(1, Math.min(5, o.optInt("l", 1)))]) + " · " + (o.optInt("h", 1) == 1 ? Lang.t("you White", "du Weiß") : Lang.t("you Black", "du Schwarz")) + " · " + count + Lang.t(" moves", " Züge"), v -> openOld(o));
                row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL); row.setTextSize(14); row.setPadding(dp(16), dp(8), dp(16), dp(8)); row.setTextColor(TEXT);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.setMargins(0, dp(8), 0, 0); root.addView(row, lp);
            }
            frame.removeAllViews(); frame.addView(scroll);
        }

        void openOld(org.json.JSONObject o) {
            ChessRules old = new ChessRules(); List<String> names = new ArrayList<>();
            for (String part : o.optString("m").split(",")) { if (part.isEmpty()) continue; int m; try { m = Integer.parseInt(part); } catch (NumberFormatException e) { break; } if (!old.legalList().contains(m)) break; names.add(old.san(m)); old.make(m); }
            if (old.ply == 0) return;
            stopThinking(); count("oldgames"); viewing = true; board = old; sans.clear(); sans.addAll(names); human = o.optInt("h", 1) == -1 ? -1 : 1; judged = null; selected = -1; targetCount = 0; hintFrom = hintTo = -1; animFrom = -1;
            showGame(); if (board.status() != ChessRules.PLAYING) lookBack(board.ply);
        }

        /** Update 60: the start page comes back where it was left, not at the top. */
        ScrollView menuView;
        void leaveMenu() { if (atMenu && menuView != null) menuY = menuView.getScrollY(); }

        TextView head(String text) { TextView t = label(text, 13, SECOND, true); t.setAllCaps(true); t.setLetterSpacing(0.06f); t.setPadding(0, dp(18), 0, dp(8)); return t; }

        /** Update 62: the whole game on one page, each rule with a picture in the chosen board and pieces. Update 78: with a search that leaves only the chapters with the wanted words. */
        void showRules() {
            leaveMenu(); atMenu = false; inGame = false; stats.put("rules", 1); earn();
            final ScrollView scroll = new ScrollView(a); LinearLayout root = new LinearLayout(a); root.setOrientation(LinearLayout.VERTICAL); int pad = dp(14); root.setPadding(pad, 0, pad, dp(28)); scroll.addView(root);
            final TextView none = note(); none.setText(noHit()); root.addView(none); final List<Chapter> all = new ArrayList<>(); final int[] left = {-1};
            for (String[] r : ChessGuide.PAGES) {
                int kind = "KQRBNP".indexOf(r[0]) < 0 || r[0].isEmpty() ? 0 : new int[]{ChessRules.K, ChessRules.Q, ChessRules.R, ChessRules.B, ChessRules.N, ChessRules.P}["KQRBNP".indexOf(r[0])];
                Chapter c = new Chapter(this, kind, Lang.t(r[1], r[2]), Lang.t(r[3], r[4])); root.addView(c); all.add(c);
                if (!r[5].isEmpty()) { Diagram d = new Diagram(this, r[5], ChessGuide.dots(r[5], r[6]), ChessGuide.arrows(r[7])); LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp.gravity = Gravity.CENTER_HORIZONTAL; lp.topMargin = dp(10); c.addView(d, lp); }
            }
            searchPage("📖  " + Lang.t("The rules of chess", "Die Schachregeln"), Lang.t("Search the rules", "Regeln durchsuchen"), scroll, words -> {
                if (!words.isEmpty() && left[0] < 0) left[0] = scroll.getScrollY();
                boolean any = false; for (Chapter c : all) any |= c.only(words); none.setVisibility(any ? View.GONE : View.VISIBLE);
                final int to = words.isEmpty() ? Math.max(0, left[0]) : 0; if (words.isEmpty()) left[0] = -1;
                scroll.getViewTreeObserver().addOnPreDrawListener(new android.view.ViewTreeObserver.OnPreDrawListener() { @Override public boolean onPreDraw() { scroll.getViewTreeObserver().removeOnPreDrawListener(this); scroll.scrollTo(0, to); return true; } });      // after a search the page is back where it was
            });
        }

        /** A row of taken pieces with the player's name at its end. */
        /** Update 62: a lighter band behind the taken pieces and the move list, so black pieces and the text stand out. */
        void panel(View v) { GradientDrawable back = new GradientDrawable(); back.setColor(0x52000000); back.setCornerRadius(dp(16)); back.setStroke(Math.max(1, dp(1)), 0x1FFFFFFF); v.setBackground(back); }

        LinearLayout named(TakenView row, String who, boolean top) {
            LinearLayout line = new LinearLayout(a); line.setGravity(Gravity.CENTER_VERTICAL); line.setPadding(dp(8), dp(5), dp(10), dp(5));
            TextView face = new Icons.Label(a); face.setGravity(Gravity.CENTER); face.setTextSize(13); face.setTypeface(Typeface.DEFAULT_BOLD); face.setTextColor(INK);
            GradientDrawable round = new GradientDrawable(); round.setShape(GradientDrawable.OVAL); round.setColor(top ? 0xFF5BE3B0 : ACCENT); round.setStroke(dp(1.5f), 0xFFFFFFFF); Bitmap pic = top || two() ? null : face();
            if (pic == null) { face.setText(two() ? who.substring(0, 1) : top ? "G" : initial(name)); face.setBackground(round); } else { GradientDrawable ring = new GradientDrawable(); ring.setShape(GradientDrawable.OVAL); ring.setColor(0); ring.setStroke(dp(1.5f), 0xFFFFFFFF); face.setBackground(new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{new BitmapDrawable(a.getResources(), pic), ring})); }
            line.addView(face, new LinearLayout.LayoutParams(dp(30), dp(30)));
            TextView t = label(who, 14, TEXT, true); t.setSingleLine(true); t.setEllipsize(android.text.TextUtils.TruncateAt.END); t.setMaxWidth(dp(120)); t.setPadding(dp(8), 0, dp(6), 0); line.addView(t);
            TextView rate = label(String.valueOf(top ? playElo : elo), 12, SECOND, false); rate.setPadding(0, 0, dp(6), 0); line.addView(rate); if (viewing || duo) rate.setVisibility(View.GONE);
            line.addView(row, new LinearLayout.LayoutParams(0, dp(24), 1));
            TextView adv = label("", 12, 0xFF3A2800, true); adv.setPadding(dp(7), dp(2), dp(7), dp(2)); GradientDrawable badge = new GradientDrawable(); badge.setColor(GOLD); badge.setCornerRadius(dp(10)); adv.setBackground(badge); adv.setVisibility(View.GONE); line.addView(adv);
            View dot = new View(a); GradientDrawable lamp = new GradientDrawable(); lamp.setShape(GradientDrawable.OVAL); lamp.setColor(0xFF5BE3B0); dot.setBackground(lamp); LinearLayout.LayoutParams dl = new LinearLayout.LayoutParams(dp(10), dp(10)); dl.setMargins(dp(8), 0, 0, 0); dot.setVisibility(View.INVISIBLE); line.addView(dot, dl);
            ahead[top ? 0 : 1] = adv; lamps[top ? 0 : 1] = dot; line.setBackground(glass(dp(16))); return line;
        }
        /** Who is ahead in pieces (pawn 1, knight and bishop 3, rook 5, queen 9), seen from the owner. */
        static int lead(ChessRules b, int human) {
            int sum = 0; for (int p : b.sq) { int k = Math.abs(p), v = k == ChessRules.P ? 1 : k == ChessRules.N || k == ChessRules.B ? 3 : k == ChessRules.R ? 5 : k == ChessRules.Q ? 9 : 0; sum += p > 0 ? v : -v; }
            return sum * human;
        }

        void showGame() {
            inGame = true; atMenu = false; review = -1; shown = null; cardHidden = viewing || puzzle != null;
            // The board is as wide as the screen allows; only a thin gap keeps it off the edges.
            // Update 66: the page first measures everything except the board, then the board gets exactly the room that is left. So the bottom buttons can never slide off the screen, however many rows there are.
            LinearLayout root = new LinearLayout(a) {
                @Override protected void onMeasure(int w, int h) {
                    int have = MeasureSpec.getSize(h);
                    if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED && have > 0) {
                        // Update 67: Android remembers the last size of a view and does not ask again. The board must be asked again each time, or it keeps the big size from play when the extra rows appear after the game. That was why the bottom buttons were still cut.
                        boardCap = 0; if (view != null) view.forceLayout(); super.onMeasure(w, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)); int rest = getMeasuredHeight();
                        if (puzzle == null && movesScroll != null) rest += dp(56) - movesScroll.getMeasuredHeight();      // the words about a move always get the same small room, so the board does not change its size from move to move
                        boardCap = Math.max(dp(140), have - rest);
                    } else boardCap = Integer.MAX_VALUE;
                    if (view != null) view.forceLayout();
                    super.onMeasure(w, h);
                }
            };
            root.setOrientation(LinearLayout.VERTICAL); int pad = dp(12), edge = dp(4); root.setPadding(edge, pad, edge, pad);
                 // Update 64: the page background is the same on every chess page
            status = label("", 15, TEXT, false); status.setPadding(pad - edge, dp(4), pad - edge, dp(4)); status.setMinLines(2); if (puzzle != null) root.addView(status); else status.setGravity(Gravity.CENTER);
            // Update 64: the opening as a small label at the top; one bar for each player with picture, name, Elo, taken pieces, who is ahead and whose move it is.
            opened = label("", 13, SOFT, false); opened.setSingleLine(true); opened.setEllipsize(android.text.TextUtils.TruncateAt.END); opened.setPadding(dp(12), dp(6), dp(12), dp(6)); panel(opened);
            LinearLayout.LayoutParams op = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); op.setMargins(0, 0, 0, dp(6)); root.addView(opened, op); if (puzzle != null) opened.setVisibility(View.GONE);
            takenTop = new TakenView(this, true); takenLines[0] = named(takenTop, two() ? Lang.t("Black", "Schwarz") : "Gen", true); root.addView(takenLines[0]);
            view = new BoardView(this); LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); bp.gravity = Gravity.CENTER_HORIZONTAL; bp.setMargins(0, dp(6), 0, dp(6)); root.addView(view, bp);
            view.setOutlineProvider(new android.view.ViewOutlineProvider() { @Override public void getOutline(View v, android.graphics.Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), dp(8)); } }); view.setClipToOutline(true); view.setElevation(dp(10));      // round corners and a shadow under the board
            takenBottom = new TakenView(this, false); takenLines[1] = named(takenBottom, two() ? Lang.t("White", "Weiß") : player(), false); root.addView(takenLines[1]);
            // Update 64: the moves stand in one line that is moved sideways; the words about a move have their own place below.
            line = label("", 16, TEXT, false); line.setSingleLine(true); line.setHorizontallyScrolling(true); line.setPadding(dp(12), dp(10), dp(12), dp(10)); line.setHighlightColor(0);
            lineScroll = new HorizontalScrollView(a); lineScroll.setHorizontalScrollBarEnabled(false); lineScroll.setFillViewport(true); lineScroll.addView(line, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)); panel(lineScroll); lineScroll.setHorizontalFadingEdgeEnabled(true); lineScroll.setFadingEdgeLength(dp(22));      // Update 78: as wide as its text, so it grows with each move; before, it kept its first width and the newest moves of a long game could not be seen
            LinearLayout.LayoutParams lp0 = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT); lp0.setMargins(0, dp(4), 0, 0); root.addView(lineScroll, lp0); if (puzzle != null) lineScroll.setVisibility(View.GONE); else root.addView(status);
            moves = label("", 14, TEXT, false); moves.setPadding(pad - edge, dp(6), pad - edge, dp(6)); moves.setLineSpacing(0, 1.15f);
            movesScroll = new ScrollView(a); movesScroll.addView(moves); panel(movesScroll); movesScroll.setVerticalFadingEdgeEnabled(true); movesScroll.setFadingEdgeLength(dp(14));      // Update 78: a soft edge where there is more, instead of cut letters
            LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1); mp.setMargins(0, dp(4), 0, dp(6));
            if (puzzle != null) { mp.height = ViewGroup.LayoutParams.WRAP_CONTENT; mp.weight = 0; mp.topMargin = dp(12); moves.setGravity(Gravity.CENTER); moves.setTextSize(16); moves.setTypeface(Typeface.DEFAULT_BOLD); moves.setPadding(dp(12), dp(14), dp(12), dp(14)); }
            root.addView(movesScroll, mp); if (puzzle != null) root.addView(new View(a), new LinearLayout.LayoutParams(1, 0, 1));      // in a puzzle the note is a short band; the buttons stay at the bottom
            if (puzzle != null) root.addView(puzzleRow()); else { buildReplay(); replayRow.setVisibility(View.GONE); root.addView(replayRow); buildReview(); root.addView(reviewRow); }
            LinearLayout buttons = new LinearLayout(a); buttons.setGravity(Gravity.CENTER);
            for (int i = 0; i < keys.length; i++) { keys[i] = chip("", null); keys[i].setMaxLines(2); keys[i].setTextSize(13); keys[i].setLineSpacing(dp(2), 1f); keys[i].setMinHeight(dp(64)); keys[i].setPadding(dp(6), dp(6), dp(6), dp(6));      // Update 64: icon above the word
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1); lp.setMargins(dp(3), 0, dp(3), 0); buttons.addView(keys[i], lp); }
            root.addView(buttons);
            if (puzzle != null) { takenLines[0].setVisibility(View.GONE); takenLines[1].setVisibility(View.GONE); }
            frame.removeAllViews(); frame.addView(root); refresh();
        }

        /** The buttons of one row below the board, as wide as their share says. */
        LinearLayout below(float[] shares, TextView... all) {
            LinearLayout row = new LinearLayout(a); row.setGravity(Gravity.CENTER); row.setPadding(0, 0, 0, dp(6));
            for (int i = 0; i < all.length; i++) { TextView t = all[i]; LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, shares[i]); lp.setMargins(dp(3), 0, dp(3), 0); if (t instanceof ProgressButton) t.setMaxLines(1); else t.setSingleLine(true); t.setMinHeight(dp(46)); t.setMinimumHeight(dp(46)); t.setPadding(dp(6), 0, dp(6), 0); row.addView(t, lp); }      // the height is set after the one-line rule, which would otherwise make these buttons very flat; the button that draws itself must not get that rule, it moves the drawing out of sight
            return row;
        }
        /** After a game: to the start, one back, one on, to the end, and the analysis. */
        void buildReview() {
            TextView first = chip("⏮", v -> { stopReplay(); lookBack(0); }), back = chip("◀", v -> { stopReplay(); lookBack((review < 0 ? board.ply : review) - 1); }), on = chip("▶", v -> { stopReplay(); lookBack((review < 0 ? board.ply : review) + 1); }), last = chip("⏭", v -> { stopReplay(); lookBack(board.ply); });
            first.setContentDescription(Lang.t("First move", "Erster Zug")); back.setContentDescription(Lang.t("One move back", "Ein Zug zurück")); on.setContentDescription(Lang.t("One move on", "Ein Zug weiter")); last.setContentDescription(Lang.t("Last move", "Letzter Zug"));
            analyse = new ProgressButton(a, tint, analyseWord(), true); analyse.setOnClickListener(this::askAnalyse); reviewRow = below(new float[]{1, 1, 1, 1, 2.4f}, first, back, on, last, analyse);
        }
        /** Update 63: a finished game is played back like a video: play or pause, a bar to move through it, and the speed. */
        void buildReplay() {
            replayRow = new LinearLayout(a); replayRow.setGravity(Gravity.CENTER_VERTICAL); replayRow.setPadding(0, 0, 0, dp(6));
            replayKey = chip("▶", v -> { if (playing) stopReplay(); else startReplay(); }); replayKey.setPadding(0, 0, 0, 0); replayKey.setContentDescription(Lang.t("Play or pause", "Abspielen oder anhalten")); replayRow.addView(replayKey, new LinearLayout.LayoutParams(dp(52), dp(48)));
            replayBar = new android.widget.SeekBar(a); replayBar.setProgressTintList(android.content.res.ColorStateList.valueOf(tint.accent)); replayBar.setThumbTintList(android.content.res.ColorStateList.valueOf(0xFFFFFFFF)); replayBar.setPadding(dp(16), dp(12), dp(16), dp(12));
            replayBar.setOnSeekBarChangeListener(new android.widget.SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(android.widget.SeekBar b, int value, boolean byOwner) { if (byOwner) lookBack(value); }
                @Override public void onStartTrackingTouch(android.widget.SeekBar b) { stopReplay(); }
                @Override public void onStopTrackingTouch(android.widget.SeekBar b) {}
            });
            replayLine = new LinearLayout(a); replayLine.setGravity(Gravity.CENTER_VERTICAL); replayLine.addView(replayBar, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            replaySpeed = chip("", v -> speeds(true)); replaySpeed.setPadding(0, 0, 0, 0); replayLine.addView(replaySpeed, new LinearLayout.LayoutParams(dp(64), dp(48))); speedWord();
            // Update 78: all speeds side by side with a gliding pill. They lie over the bar while one is chosen, so the board keeps its size. Before, each tap went one speed further and the one before was five taps away.
            String[] names = new String[ChessReplay.SPEEDS.length]; for (int i = 0; i < names.length; i++) names[i] = ChessReplay.label(i);
            replaySpeeds = new PillTabs(a, tint, names, speedAt, this::speed).repeat(true); replaySpeeds.setAlpha(0f); replaySpeeds.setVisibility(View.INVISIBLE);
            FrameLayout place = new FrameLayout(a); place.addView(replayLine); place.addView(replaySpeeds); replayRow.addView(place, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
        LinearLayout replayLine; PillTabs replaySpeeds; final Runnable speedsAway = () -> speeds(false);
        void speedWord() { replaySpeed.setText(ChessReplay.label(speedAt)); replaySpeed.setContentDescription(Lang.t("Speed", "Tempo") + ", " + ChessReplay.label(speedAt)); }
        boolean speedsOpen() { return inGame && puzzle == null && replaySpeeds != null && replaySpeeds.getVisibility() == View.VISIBLE; }
        void speeds(boolean on) { ui.removeCallbacks(speedsAway); if (on) replaySpeeds.select(speedAt); fade(replaySpeeds, on); fade(replayLine, !on); }
        /** A speed counts at once, also in the middle of a replay. The bar comes back when the pill has arrived. */
        void speed(int index) { boolean other = index != speedAt; speedAt = index; speedWord(); if (other && playing) startReplay(); ui.removeCallbacks(speedsAway); ui.postDelayed(speedsAway, other ? 620 : 0); }
        /** Shows or hides something softly; what is hidden takes no touches. */
        static void fade(final View v, final boolean on) { v.animate().cancel(); if (on) v.setVisibility(View.VISIBLE); v.animate().alpha(on ? 1f : 0f).setDuration(on ? 160 : 110).withEndAction(() -> { if (!on) v.setVisibility(View.INVISIBLE); }); }

        // ---------- Update 60: puzzles ----------
        int solvedCount() { int n = 0; for (int i = 0; i < solved.length(); i++) if (solved.charAt(i) == '1') n++; return n; }
        boolean isSolved(int i) { return i < solved.length() && solved.charAt(i) == '1'; }

        /** Update 78: read beside the screen as soon as chess opens, so the first tap on the puzzles opens one at once. Before, that tap stood still while the file was read. */
        void readPuzzles() {
            final Context app = a.getApplicationContext();
            new Thread(() -> {
                StringBuilder text = new StringBuilder();
                try (java.io.BufferedReader in = new java.io.BufferedReader(new java.io.InputStreamReader(app.getAssets().open("chess/puzzles.txt"), java.nio.charset.StandardCharsets.UTF_8))) { String line; while ((line = in.readLine()) != null) text.append(line).append('\n'); }
                catch (java.io.IOException | RuntimeException e) { DiagLog.add("chess", "puzzles missing: " + e.getClass().getSimpleName()); }
                final List<ChessPuzzles.Puzzle> all = ChessPuzzles.parseAll(text.toString());
                ui.post(() -> { if (closed) return; puzzles = all; if (wanted >= 0 && atMenu) showPuzzle(wanted); });
            }, "chess-puzzles").start();
        }
        /** The puzzle that was tapped before the file was read. */
        int wanted = -1;

        /** Any puzzle, at any time, in any order. Nothing counts down and nothing runs out. */
        void showPuzzle(int index) {
            if (puzzles == null) { wanted = index; return; }
            wanted = -1; if (puzzles.isEmpty()) { toast(Lang.t("I could not read the puzzles.", "Ich konnte die Rätsel nicht lesen.")); return; }
            leaveMenu(); stopThinking(); viewing = false; judged = null; puzzleAt = Math.max(0, Math.min(puzzles.size() - 1, index)); puzzle = puzzles.get(puzzleAt); puzzleStep = 0; puzzleSolved = false; puzzleClean = true; puzzleNote = "";
            ChessRules b = new ChessRules(); try { b.set(puzzle.fen); } catch (RuntimeException e) { puzzle = null; DiagLog.add("chess", "puzzle unreadable"); return; }
            board = b; human = b.side; sans.clear(); selected = -1; targetCount = 0; hintFrom = hintTo = -1; animFrom = -1; prefs.edit().putInt("pzAt", puzzleAt).apply();
            showGame();
        }

        void puzzleMove(int m) {
            if (puzzleSolved) return;
            if (!ChessPuzzles.right(puzzle, board, puzzleStep, m)) { puzzleClean = false; puzzleRun = 0; selected = -1; targetCount = 0; dropped = false; puzzleNote = Lang.t("Not this move. Look again, there is no hurry.", "Dieser Zug ist es nicht. Schau noch einmal, es eilt nicht."); refresh(); return; }
            puzzleNote = ""; hintFrom = hintTo = -1; slide(m);
            if (board.status() == ChessRules.MATE || puzzle.kind == ChessPuzzles.WIN) { puzzleDone(); return; }
            puzzleStep = 1; refresh(); final int mine = ++token;
            ui.postDelayed(() -> { if (closed || mine != token || puzzle == null) return; int answer = ChessPuzzles.answer(board); if (answer != 0) slide(answer); refresh(); }, 500);
        }

        /** Plays a move on the board with its sound and movement, without the rest of a normal game. */
        void slide(int m) {
            boolean takes = board.sq[ChessRules.to(m)] != 0 || (ChessRules.flags(m) & ChessRules.F_EP) != 0;
            animMs = dropped ? 0 : 210; dropped = false;
            if (animMs > 0) { animFrom = ChessRules.from(m); animTo = ChessRules.to(m); animPiece = ChessRules.promo(m) != 0 ? (board.side == 1 ? ChessRules.promo(m) : -ChessRules.promo(m)) : board.sq[animFrom]; animStart = android.os.SystemClock.uptimeMillis(); } else animFrom = -1;
            sans.add(board.san(m)); board.make(m); selected = -1; targetCount = 0;
            sound.play(board.status() == ChessRules.MATE ? ChessSound.END : board.inCheck() ? ChessSound.CHECK : takes ? ChessSound.CAPTURE : ChessSound.MOVE);
        }

        void puzzleDone() {
            puzzleSolved = true; boolean first = !isSolved(puzzleAt);
            if (first) {
                while (solved.length() <= puzzleAt) solved.append('0'); solved.setCharAt(puzzleAt, '1'); prefs.edit().putString("pz", solved.toString()).apply();
                stats.put("puzzles", solvedCount()); if (puzzle.kind == ChessPuzzles.MATE2) ChessAwards.add(stats, "puzzles.2", 1);
                if (puzzleClean) { puzzleRun++; ChessAwards.best(stats, "best.puzzlerun", puzzleRun); }
                earn();
            }
            refresh();
        }

        void puzzleHelp(boolean whole) {
            if (puzzle == null || puzzleSolved || board.side != human) return;
            int m = ChessPuzzles.show(puzzle, board, puzzleStep); if (m == 0) return;
            puzzleClean = false; puzzleRun = 0; hintFrom = ChessRules.from(m); hintTo = whole ? ChessRules.to(m) : -1;
            puzzleNote = whole ? Lang.t("The move is ", "Der Zug ist ") + board.san(m) + "." : Lang.t("Look at the piece on ", "Schau auf die Figur auf ") + ChessRules.name(hintFrom) + "."; refresh();
        }

        int nextOpen() { for (int k = 1; k <= puzzles.size(); k++) { int i = (puzzleAt + k) % puzzles.size(); if (!isSolved(i)) return i; } return puzzleAt; }

        void askNumber() {
            final android.widget.EditText field = new android.widget.EditText(a); field.setInputType(android.text.InputType.TYPE_CLASS_NUMBER); field.setHint("1 – " + puzzles.size()); field.setTextColor(TEXT); field.setHintTextColor(SECOND); field.setTextSize(18); field.setBackgroundTintList(android.content.res.ColorStateList.valueOf(tint.accent));
            field.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(String.valueOf(puzzles.size()).length())}); field.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_GO);
            FrameLayout box = new FrameLayout(a); int pad = dp(20); box.setPadding(pad, dp(8), pad, 0); box.addView(field);
            final Runnable go = () -> showPuzzle(Integer.parseInt(field.getText().toString()) - 1);      // only digits can be written, at most as many as the last number has
            final android.app.AlertDialog window = DialogStyle.builder(a).setTitle(Lang.t("Go to puzzle number", "Zu Rätsel Nummer")).setView(box)
                .setPositiveButton(Lang.t("Open", "Öffnen"), (d, w) -> go.run()).setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).create();
            // Update 78: the keyboard is there at once and its "Go" opens the puzzle; without a number the button waits (before, the window closed without a word).
            field.setOnEditorActionListener((v, action, e) -> { if (field.length() > 0) { window.dismiss(); go.run(); } return true; });
            final Runnable ready = () -> { android.widget.Button open = window.getButton(android.app.AlertDialog.BUTTON_POSITIVE); if (open != null) open.setEnabled(field.length() > 0); };
            field.addTextChangedListener(new android.text.TextWatcher() { public void beforeTextChanged(CharSequence c, int x, int y, int z) {} public void onTextChanged(CharSequence c, int x, int y, int z) {} public void afterTextChanged(android.text.Editable e) { ready.run(); } });
            if (window.getWindow() != null) window.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE);
            window.show(); field.requestFocus(); ready.run();
        }

        /**
         * Update 62: Previous, number, Next in one row; Hint, Solution, Menu in the other. Update 78: this row belongs to the puzzles alone. Before, it was the row of
         * a finished game, whose arrows stayed in it: they cut the words, and a tap on one of them froze the puzzle.
         */
        LinearLayout puzzleRow() {
            before = chip("←  " + Lang.t("Previous", "Zurück"), v -> showPuzzle(puzzleAt - 1)); after = chip(Lang.t("Next", "Weiter") + "  →", v -> showPuzzle(puzzleAt + 1));
            return below(new float[]{1.2f, 0.8f, 1.2f}, before, chip("#  " + Lang.t("No.", "Nr."), v -> askNumber()), after);
        }
        TextView before, after;

        void refreshPuzzle() {
            say("🧩  " + Lang.t("Puzzle ", "Rätsel ") + (puzzleAt + 1) + " / " + puzzles.size() + (isSolved(puzzleAt) ? "  ✓" : "") + "\n" + ChessPuzzles.task(puzzle, human == 1) + "  ·  " + solvedCount() + Lang.t(" solved", " gelöst"));
            moves.setTextColor(puzzleSolved ? 0xFF5BE3B0 : TEXT);
            moves.setText(puzzleSolved ? "✅  " + Lang.t("Solved! ", "Gelöst! ") + String.join(" ", sans) : !puzzleNote.isEmpty() ? puzzleNote : puzzleStep == 1 ? "👍  " + Lang.t("Right. Now finish it.", "Richtig. Jetzt mach es zu Ende.") : "🔎  " + Lang.t("Find the move. Take all the time you like.", "Finde den Zug. Nimm dir so viel Zeit, wie du magst."));
            before.setEnabled(puzzleAt > 0); after.setEnabled(puzzleAt < puzzles.size() - 1); for (TextView t : new TextView[]{before, after}) t.setAlpha(t.isEnabled() ? 1f : 0.4f); paint(after, puzzleSolved);
            key(0, face("💡", Lang.t("Hint", "Tipp")), v -> puzzleHelp(false)); key(1, face("✅", Lang.t("Solution", "Lösung")), v -> puzzleHelp(true)); key(2, null, null); key(3, face("🏠", Lang.t("Menu", "Menü")), v -> showMenu());
            view.invalidate();
        }

        // ---------- Update 60: achievements and numbers ----------
        /** Update 78: the bar with title, search and way back stays at the top, and only the rows on the screen exist. Before, all 250 were built again with each tap on a filter. */
        void showAwards() {
            leaveMenu(); atMenu = false; inGame = false;
            // Update 64: a ring shows how far the owner is, with the open achievement that is closest; three filters; open ones show a bar.
            ChessAwards.Award near = null; float best = -1;
            for (ChessAwards.Award w : ChessAwards.ALL) { if (have.contains(w.id) || w.need <= 1) continue; float f = Math.min(w.need, ChessAwards.get(stats, w.stat)) / (float) w.need; if (f > best) { best = f; near = w; } }
            final LinearLayout above = new LinearLayout(a), overview = new LinearLayout(a); above.setOrientation(LinearLayout.VERTICAL); overview.setOrientation(LinearLayout.VERTICAL); above.addView(overview);
            LinearLayout headCard = card(""); headCard.setOrientation(LinearLayout.HORIZONTAL); headCard.setGravity(Gravity.CENTER_VERTICAL);
            headCard.addView(new Meter(this, have.size() / (float) Math.max(1, ChessAwards.ALL.size()), GOLD, true), new LinearLayout.LayoutParams(dp(72), dp(72)));
            LinearLayout side = new LinearLayout(a); side.setOrientation(LinearLayout.VERTICAL); side.setPadding(dp(14), 0, 0, 0);
            side.addView(label(have.size() + Lang.t(" of ", " von ") + ChessAwards.ALL.size(), 19, TEXT, true));
            if (near != null) { TextView next = label(Lang.t("Next: ", "Als Nächstes: ") + near.name() + " · " + Math.min(near.need, ChessAwards.get(stats, near.stat)) + " / " + near.need, 13, SECOND, false); next.setPadding(0, dp(3), 0, dp(8)); side.addView(next); side.addView(new Meter(this, best, GOLD, false), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(7))); }
            headCard.addView(side, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1)); overview.addView(headCard);
            int g = ChessAwards.get(stats, "games");
            TextView numbers = label(Lang.t("Counted games: ", "Gezählte Partien: ") + g + " · " + ChessAwards.get(stats, "wins") + Lang.t(" won, ", " gewonnen, ") + ChessAwards.get(stats, "losses") + Lang.t(" lost, ", " verloren, ") + ChessAwards.get(stats, "draws") + Lang.t(" drawn", " remis")
                + "\n" + Lang.t("Your Elo (estimate): ", "Deine Elo (Schätzung): ") + elo + " · " + Lang.t("Puzzles solved: ", "Rätsel gelöst: ") + solvedCount(), 13, SECOND, false);
            numbers.setPadding(dp(6), dp(10), 0, dp(4)); numbers.setLineSpacing(0, 1.2f); overview.addView(numbers);
            final List<ChessAwards.Award> shown = new ArrayList<>(); final int[] which = {0}, left = {-1, 0};
            final android.widget.BaseAdapter rows = new android.widget.BaseAdapter() {
                @Override public int getCount() { return shown.size(); }
                @Override public Object getItem(int i) { return shown.get(i); }
                @Override public long getItemId(int i) { return i; }
                @Override public boolean areAllItemsEnabled() { return false; }
                @Override public boolean isEnabled(int i) { return false; }      // the rows are only read
                @Override public View getView(int i, View old, ViewGroup parent) { AwardRow row = old instanceof AwardRow ? (AwardRow) old : new AwardRow(Game.this); row.show(shown.get(i)); return row; }
            };
            final TextView none = note(); final android.widget.ListView list = new android.widget.ListView(a);
            final Runnable fill = () -> {
                String words = search.query(); shown.clear();
                for (int pass = 0; pass < 2; pass++) for (ChessAwards.Award w : ChessAwards.ALL) {
                    boolean got = have.contains(w.id); if (got != (pass == 0)) continue;       // earned ones first
                    if (which[0] == 1 && !got || which[0] == 2 && got) continue;
                    if (words.isEmpty() || ChessGuide.find(w.name() + " " + w.text(), words) != null) shown.add(w);
                }
                overview.setVisibility(words.isEmpty() ? View.VISIBLE : View.GONE);      // what was found stands at the top, also above the keyboard
                none.setText(!words.isEmpty() ? noHit() : which[0] == 1 ? Lang.t("Nothing earned yet. The first ones come with your first game.", "Noch nichts geschafft. Die ersten kommen mit deiner ersten Partie.") : Lang.t("All done! You have every achievement.", "Alles geschafft! Du hast jeden Erfolg."));
                none.setVisibility(shown.isEmpty() ? View.VISIBLE : View.GONE); rows.notifyDataSetChanged();
            };
            String[] names = {Lang.t("All", "Alle"), Lang.t("Earned", "Geschafft"), Lang.t("Open", "Offen")};
            FrameLayout filter = middle(pillsWide(names)); filter.setPadding(0, dp(6), 0, dp(4)); filter.addView(new PillTabs(a, tint, names, 0, i -> { which[0] = i; fill.run(); })); above.addView(filter); above.addView(none); above.setAccessibilityDelegate(new View.AccessibilityDelegate());
            list.setDivider(null); list.setSelector(new android.graphics.drawable.ColorDrawable(0)); list.setItemsCanFocus(true); list.setClipToPadding(false); list.setPadding(dp(14), 0, dp(14), dp(14)); list.addHeaderView(above, null, false);
            searchPage("🏅  " + Lang.t("Achievements", "Erfolge") + " · " + have.size() + " / " + ChessAwards.ALL.size(), Lang.t("Search achievements", "Erfolge durchsuchen"), list, words -> {
                if (!words.isEmpty() && left[0] < 0 && list.getChildCount() > 0) { left[0] = list.getFirstVisiblePosition(); left[1] = list.getChildAt(0).getTop(); }
                fill.run(); if (!words.isEmpty()) list.setSelection(0); else if (left[0] >= 0) { list.setSelectionFromTop(left[0], left[1]); left[0] = -1; }      // after a search the list is back where it was
            });
            fill.run(); list.setAdapter(rows);
        }

        // ---------- Update 78: pages with a search ----------
        SearchExpand search;
        /** Said when no entry has the wanted words. */
        static String noHit() { return Lang.t("Nothing found. Try another word.", "Nichts gefunden. Versuche ein anderes Wort."); }
        TextView note() { TextView t = label("", 15, SOFT, false); t.setGravity(Gravity.CENTER); t.setPadding(dp(16), dp(28), dp(16), dp(16)); t.setVisibility(View.GONE); return t; }

        /** A page that moves below a bar which stays: the title, the round magnifier that opens over it, and the way back. */
        void searchPage(String title, String hint, final View page, SearchExpand.Change found) {
            LinearLayout all = new LinearLayout(a), bar = new LinearLayout(a); all.setOrientation(LinearLayout.VERTICAL); bar.setGravity(Gravity.CENTER_VERTICAL); bar.setPadding(dp(14), dp(14), dp(14), dp(10));
            TextView t = label(title, 22, TEXT, true); t.setGravity(Gravity.CENTER_VERTICAL); t.setMaxLines(2); t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            if (android.os.Build.VERSION.SDK_INT >= 26) t.setAutoSizeTextTypeUniformWithConfiguration(13, 22, 1, android.util.TypedValue.COMPLEX_UNIT_SP); else t.setTextSize(17);      // a long title gets smaller instead of losing its end
            FrameLayout place = new FrameLayout(a); FrameLayout.LayoutParams tp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46)); tp.rightMargin = dp(52); place.addView(t, tp);
            search = new SearchExpand(a, tint, hint, Gravity.END, found); place.addView(search, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(46))); bar.addView(place, new LinearLayout.LayoutParams(0, dp(46), 1));
            LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT); bp.leftMargin = dp(8); bar.addView(chip("←  " + Lang.t("Back", "Zurück"), v -> showMenu()), bp);
            all.addView(bar); page.setVerticalFadingEdgeEnabled(true); page.setFadingEdgeLength(dp(16)); all.addView(page, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
            page.setOnTouchListener((v, e) -> { if (e.getActionMasked() == MotionEvent.ACTION_DOWN && search != null && search.isOpen()) { android.view.inputmethod.InputMethodManager m = (android.view.inputmethod.InputMethodManager) a.getSystemService(Context.INPUT_METHOD_SERVICE); if (m != null) m.hideSoftInputFromWindow(v.getWindowToken(), 0); } return false; });      // whoever touches the list wants to read it, so the keyboard makes room
            writing(true); frame.removeAllViews(); frame.addView(all);
        }
        /** The phone's back key closes an open search first. */
        boolean closeSearch() { if (search == null || !search.isAttachedToWindow() || !search.isOpen()) return false; search.open(false); return true; }
        /** Only a page with a search makes room for the keyboard. Before, the board also shrank behind a small window with a text field. */
        boolean writing;
        void writing(boolean on) { writing = on; frame.requestApplyInsets(); Window w = dialog.getWindow(); if (w != null) w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN | (on ? android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE : android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING)); }
    }

    /** Update 78: one achievement. The rows are filled again and again while the list moves. */
    private static final class AwardRow extends LinearLayout {
        final Game g; final TextView medal, name, what, mark; final Meter bar; final GradientDrawable round = new GradientDrawable(), edge;
        AwardRow(Game g) {
            super(g.a); this.g = g; setGravity(Gravity.CENTER_VERTICAL);
            medal = new Icons.Label(g.a, true); medal.setTextSize(22); medal.setGravity(Gravity.CENTER); round.setShape(GradientDrawable.OVAL); round.setColor(0x66000000); medal.setBackground(round); addView(medal, new LayoutParams(g.dp(46), g.dp(46)));
            LinearLayout words = new LinearLayout(g.a); words.setOrientation(VERTICAL); words.setPadding(g.dp(12), 0, g.dp(8), 0); name = g.label("", 15, TEXT, true); words.addView(name); what = g.label("", 13, SECOND, false); what.setPadding(0, g.dp(2), 0, 0); words.addView(what);
            bar = new Meter(g, 0, g.tint.accent, false); LayoutParams bp = new LayoutParams(LayoutParams.MATCH_PARENT, g.dp(6)); bp.setMargins(0, g.dp(7), 0, 0); words.addView(bar, bp); addView(words, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
            mark = g.label("", 12, SECOND, false); addView(mark); edge = g.glass(g.dp(18)); setBackground(new android.graphics.drawable.InsetDrawable(edge, g.dp(4), g.dp(7), g.dp(4), 0)); setPadding(g.dp(16), g.dp(17), g.dp(18), g.dp(10));
            setAccessibilityDelegate(new View.AccessibilityDelegate());      // without its own one the list would call each row "disabled", because it cannot be tapped (the same for the head of the list)
        }
        /** Update 62: a medal with its own picture; the ring shows the step (bronze, silver, gold, diamond) and locked ones are dimmed. */
        void show(ChessAwards.Award w) {
            boolean got = g.have.contains(w.id); int now = Math.min(w.need, ChessAwards.get(g.stats, w.stat)), ring = ChessAwards.TIER[ChessAwards.tier(w)];
            medal.setText(ChessAwards.icon(w)); medal.setAlpha(got ? 1f : 0.4f); round.setStroke(Math.max(2, g.dp(2.5f)), got ? ring : 0x55FFFFFF);
            name.setText(w.name()); name.setTextColor(got ? TEXT : Game.SOFT); what.setText(w.text()); bar.setVisibility(!got && w.need > 1 ? VISIBLE : GONE); bar.show(now / (float) Math.max(1, w.need));
            mark.setText(got ? "✓" : now + "/" + w.need); mark.setTextSize(got ? 17 : 12); mark.setTextColor(got ? Game.GOLD : SECOND); mark.setTypeface(got ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
            edge.setStroke(Math.max(1, g.dp(got ? 1.5f : 1)), got ? ring : 0x2EFFFFFF); setAlpha(got ? 1f : 0.9f);
            setContentDescription(w.name() + ". " + w.text() + " " + (got ? Lang.t("Earned", "Geschafft") : now + Lang.t(" of ", " von ") + w.need));
        }
    }

    /** Update 78: one chapter of the rules. During a search only the chapters with the wanted words stay, and the words are marked in them. */
    private static final class Chapter extends LinearLayout {
        final Game g; final String title, text; final TextView head, body;
        Chapter(Game g, int kind, String title, String text) {
            super(g.a); this.g = g; this.title = title; this.text = text; setOrientation(VERTICAL);
            head = g.label(title, 17, TEXT, true); head.setPadding(0, g.dp(18), 0, g.dp(4)); head.setGravity(Gravity.CENTER_VERTICAL);
            Bitmap b = kind == 0 ? null : g.art(kind);
            if (b != null) { BitmapDrawable d = new BitmapDrawable(g.a.getResources(), b); int h = g.dp(40); d.setBounds(0, 0, Math.round(h * b.getWidth() / (float) b.getHeight()), h); head.setCompoundDrawables(d, null, null, null); head.setCompoundDrawablePadding(g.dp(10)); }
            addView(head); body = g.label(text, 15, 0xFFCFCBDD, false); body.setLineSpacing(0, 1.2f); addView(body);
        }
        boolean only(String words) {
            int[] at = ChessGuide.find(title + "\n" + text, words); setVisibility(at == null ? GONE : VISIBLE); if (at == null) return false;
            android.text.SpannableString up = new android.text.SpannableString(title), low = new android.text.SpannableString(text); int cut = title.length() + 1;
            for (int i = 0; i < at.length; i += 2) {
                if (at[i + 1] - at[i] < 2) continue;      // a single letter stands everywhere
                boolean below = at[i] >= cut; int move = below ? cut : 0; (below ? low : up).setSpan(new android.text.style.BackgroundColorSpan(MotionMath.alpha(g.tint.accent, 0.45f)), at[i] - move, at[i + 1] - move, 0);
            }
            head.setText(up); body.setText(low); return true;
        }
    }

    /** Update 78: a piece in front of a word in a list, in a box of its own so that the words stand below each other. */
    private static final class PieceSpan extends android.text.style.ReplacementSpan {
        final Bitmap art; final int size, gap; final RectF box = new RectF(); final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        PieceSpan(Bitmap art, int size, int gap) { this.art = art; this.size = size; this.gap = gap; }
        @Override public int getSize(Paint p, CharSequence text, int start, int end, Paint.FontMetricsInt line) {
            if (line != null) { Paint.FontMetricsInt words = p.getFontMetricsInt(); int middle = (words.ascent + words.descent) / 2; line.ascent = line.top = middle - size / 2; line.descent = line.bottom = middle + size / 2; }
            return size + gap;
        }
        @Override public void draw(Canvas c, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint p) {
            if (art == null) return; Paint.FontMetricsInt words = p.getFontMetricsInt(); float middle = y + (words.ascent + words.descent) / 2f, k = Math.min(size / (float) art.getWidth(), size / (float) art.getHeight()), w = art.getWidth() * k, h = art.getHeight() * k;
            box.set(x + (size - w) / 2, middle - h / 2, x + (size + w) / 2, middle + h / 2); c.drawBitmap(art, null, box, paint);
        }
    }

    /** Update 64: how far something is, as a ring with the number inside or as a bar. */
    private static final class Meter extends View {
        final Game g; float part; final int colour; final boolean ring; final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        Meter(Game g, float part, int colour, boolean ring) { super(g.a); this.g = g; this.colour = colour; this.ring = ring; show(part); }
        void show(float part) { this.part = Math.max(0f, Math.min(1f, part)); invalidate(); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            if (ring) {
                float thick = w * 0.12f; RectF box = new RectF(thick / 2, thick / 2, w - thick / 2, h - thick / 2); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(thick); paint.setStrokeCap(Paint.Cap.ROUND);
                paint.setColor(0x66000000); c.drawArc(box, 0, 360, false, paint); paint.setColor(colour); if (part > 0) c.drawArc(box, -90, 360 * part, false, paint);
                paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFFFFFFF); paint.setTypeface(Typeface.DEFAULT_BOLD); paint.setTextSize(w * 0.24f); paint.setTextAlign(Paint.Align.CENTER); c.drawText(Math.round(part * 100) + " %", w / 2, h / 2 + w * 0.085f, paint);
            } else {
                paint.setStyle(Paint.Style.FILL); paint.setColor(0x66000000); c.drawRoundRect(new RectF(0, 0, w, h), h / 2, h / 2, paint);
                if (part > 0) { paint.setColor(colour); c.drawRoundRect(new RectF(0, 0, Math.max(h, w * part), h), h / 2, h / 2, paint); }
            }
        }
    }

    /** Update 62: a small board for the rules page. It shows a position in the chosen colours and pieces, dots where a piece may go, and arrows for a move. */
    private static final class Diagram extends View {
        final Game g; final ChessRules b = new ChessRules(); final int[] dots, arrows; final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Diagram(Game g, String fen, int[] dots, int[] arrows) { super(g.a); this.g = g; b.set(fen); this.dots = dots; this.arrows = arrows; }
        @Override protected void onMeasure(int w, int h) { int side = Math.min(MeasureSpec.getSize(w), g.dp(232)); setMeasuredDimension(side, side); }
        @Override protected void onDraw(Canvas c) {
            float cell = getWidth() / 8f; int light = ChessTint.LIGHT[g.look], dark = ChessTint.DARK[g.look];
            for (int s = 0; s < 64; s++) { int col = s & 7, row = 7 - (s >> 3); paint.setColor(((s & 7) + (s >> 3)) % 2 == 0 ? dark : light); c.drawRect(col * cell, row * cell, (col + 1) * cell, (row + 1) * cell, paint); }
            for (int s = 0; s < 64; s++) { if (b.sq[s] == 0) continue; Bitmap art = ChessArt.piece(g.a, g.set, g.boardIndex(), b.sq[s]); if (art != null) g.piece(c, art, (s & 7) * cell, (7 - (s >> 3)) * cell, cell, paint); }
            paint.setColor(0xD0F2D24B); for (int s : dots) c.drawCircle(((s & 7) + 0.5f) * cell, (7 - (s >> 3) + 0.5f) * cell, cell * 0.17f, paint);
            paint.setColor(0xF0FF4F93); paint.setStrokeWidth(cell * 0.13f); paint.setStrokeCap(Paint.Cap.ROUND);
            for (int m : arrows) {
                float x1 = ((m & 7) + 0.5f) * cell, y1 = (7 - ((m & 63) >> 3) + 0.5f) * cell, x2 = (((m >> 6) & 7) + 0.5f) * cell, y2 = (7 - (((m >> 6) & 63) >> 3) + 0.5f) * cell;
                double turn = Math.atan2(y2 - y1, x2 - x1); float head = cell * 0.34f; c.drawLine(x1, y1, x2, y2, paint);
                c.drawLine(x2, y2, x2 - head * (float) Math.cos(turn - 0.5), y2 - head * (float) Math.sin(turn - 0.5), paint); c.drawLine(x2, y2, x2 - head * (float) Math.cos(turn + 0.5), y2 - head * (float) Math.sin(turn + 0.5), paint);
            }
        }
    }

    /** Update 63: a picture that is moved with one finger and zoomed with two; the circle shows what is kept. */
    private static final class CropView extends View {
        static final float MAX = 4f;
        final Bitmap src; final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); final android.graphics.Matrix at = new android.graphics.Matrix(); final android.graphics.Path veil = new android.graphics.Path();
        float scale, least, x, y, lastX, lastY; boolean moving; Runnable onZoom; final android.view.ScaleGestureDetector pinch;
        CropView(Context c, Bitmap src) {
            super(c); this.src = src;
            pinch = new android.view.ScaleGestureDetector(c, new android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
                @Override public boolean onScale(android.view.ScaleGestureDetector d) { zoomAt(scale * d.getScaleFactor(), d.getFocusX(), d.getFocusY()); if (onZoom != null) onZoom.run(); return true; }
            });
        }
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { least = ChessReplay.cover(src.getWidth(), src.getHeight(), w); scale = least; x = (w - src.getWidth() * scale) / 2; y = (h - src.getHeight() * scale) / 2; veil.reset(); veil.setFillType(android.graphics.Path.FillType.EVEN_ODD); veil.addRect(0, 0, w, h, android.graphics.Path.Direction.CW); veil.addCircle(w / 2f, h / 2f, w / 2f, android.graphics.Path.Direction.CW); }
        float times() { return least <= 0 ? 1f : scale / least; }
        void zoom(float times) { zoomAt(least * times, getWidth() / 2f, getHeight() / 2f); }
        void zoomAt(float to, float fx, float fy) {
            if (least <= 0) return; float next = Math.max(least, Math.min(least * MAX, to)), k = next / scale; x = fx - (fx - x) * k; y = fy - (fy - y) * k; scale = next; hold(); invalidate();
        }
        void hold() { x = ChessReplay.hold(x, src.getWidth() * scale, getWidth()); y = ChessReplay.hold(y, src.getHeight() * scale, getHeight()); }
        @Override public boolean onTouchEvent(MotionEvent e) {
            pinch.onTouchEvent(e); if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN: lastX = e.getX(); lastY = e.getY(); moving = true; break;
                case MotionEvent.ACTION_POINTER_DOWN: case MotionEvent.ACTION_POINTER_UP: moving = false; break;      // after a pinch the next single touch starts fresh
                case MotionEvent.ACTION_MOVE: if (moving && e.getPointerCount() == 1 && !pinch.isInProgress()) { x += e.getX() - lastX; y += e.getY() - lastY; lastX = e.getX(); lastY = e.getY(); hold(); invalidate(); } break;
                default: moving = false;
            }
            return true;
        }
        @Override protected void onDraw(Canvas c) {
            at.reset(); at.postScale(scale, scale); at.postTranslate(x, y); c.drawBitmap(src, at, paint);
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xB0100E18); c.drawPath(veil, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(getWidth() / 90f); paint.setColor(0xFFB39DFF); c.drawCircle(getWidth() / 2f, getHeight() / 2f, getWidth() / 2f - paint.getStrokeWidth() / 2, paint); paint.setStyle(Paint.Style.FILL);
        }
        /** What the window shows, as a square picture of the given size. */
        Bitmap result(int size) {
            Bitmap out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888); Canvas c = new Canvas(out); float k = size / (float) Math.max(1, getWidth());
            android.graphics.Matrix m = new android.graphics.Matrix(); m.postScale(scale, scale); m.postTranslate(x, y); m.postScale(k, k); c.drawBitmap(src, m, new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG)); return out;
        }
    }

    /** Update 59: one thin row of taken pieces. Above the board: the pieces Gen took. Below: the pieces the owner took. Every piece stays visible; no numbers. */
    private static final class TakenView extends View {
        private static final int[] ORDER = {ChessRules.Q, ChessRules.R, ChessRules.B, ChessRules.N, ChessRules.P};
        private static final String[] ICON = new String[7]; static { ICON[ChessRules.P] = "\u265F"; ICON[ChessRules.N] = "\u265E"; ICON[ChessRules.B] = "\u265D"; ICON[ChessRules.R] = "\u265C"; ICON[ChessRules.Q] = "\u265B"; ICON[ChessRules.K] = "\u265A"; }
        private static Typeface font;
        final Game g; final boolean top; final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        TakenView(Game g, boolean top) { super(g.a); this.g = g; this.top = top; }
        @Override protected void onDraw(Canvas c) {
            ChessRules b = g.shown != null ? g.shown : g.board; int sign = top ? g.human : -g.human; int[] taken = new int[7];
            for (int i = 0; i < b.ply; i++) { int cap = b.capturedAt(i); if (cap * sign > 0) taken[Math.abs(cap)]++; }      // what was really captured; a promoted pawn is not a taken pawn
            // Update 64: plain chess icons from a small font inside the app, not the chosen piece set. White ones are white with a black edge, black ones are black.
            if (font == null) try { font = Typeface.createFromAsset(g.a.getAssets(), "chess/icons.ttf"); } catch (RuntimeException e) { font = Typeface.DEFAULT; }
            paint.setTypeface(font); paint.setTextSize(getHeight() * 0.84f); float x = g.dp(8), gap = g.dp(1), base = getHeight() * 0.80f;
            for (int kind : ORDER) for (int n = taken[kind]; n > 0; n--) {
                String icon = ICON[kind];
                if (sign > 0) { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(getHeight() / 9f); paint.setStrokeJoin(Paint.Join.ROUND); paint.setColor(0xFF000000); c.drawText(icon, x, base, paint); }
                paint.setStyle(Paint.Style.FILL); paint.setColor(sign > 0 ? ChessTint.TAKEN_WHITE : ChessTint.TAKEN_BLACK); c.drawText(icon, x, base, paint); x += paint.measureText(icon) + gap;
            }
        }
    }

    /** The board: squares, marks and pieces. The owner's side is always at the bottom. */
    private static final class BoardView extends View {
        final Game g; final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG); final Paint shine = new Paint(); final int light, dark;
        int dragFrom = -1; float dragX, dragY, downX, downY; boolean dragging;
        private static final int GOLD = 0xFFF2D24B; private static final int[] PARTY = {0xFFF2D24B, 0xFFB39DFF, 0xFF5BE3B0, 0xFFFF4F93, 0xFF4FC3F7, 0xFFFFFFFF};
        BoardView(Game g) { super(g.a); this.g = g; light = ChessTint.LIGHT[g.look]; dark = ChessTint.DARK[g.look]; setContentDescription(Lang.t("Chess board", "Schachbrett")); }

        @Override protected void onMeasure(int w, int h) { int side = Math.max(0, Math.min(MeasureSpec.getSize(w), g.boardCap)); setMeasuredDimension(side, side); }      // never taller than the room left for it, so the buttons stay on screen
        @Override protected void onSizeChanged(int w, int h, int ow, int oh) { shine.setShader(new LinearGradient(0, 0, w, h, new int[]{0x38FFFFFF, 0x00FFFFFF, 0x2E000000}, new float[]{0, 0.45f, 1}, Shader.TileMode.CLAMP)); }

        int squareAt(float x, float y) {
            float cell = getWidth() / 8f; int col = (int) Math.floor(x / cell), row = (int) Math.floor(y / cell);
            if (col < 0 || col > 7 || row < 0 || row > 7) return -1;
            return g.human == 1 ? (7 - row) * 8 + col : row * 8 + (7 - col);
        }
        float left(int s) { int file = s & 7; return (g.human == 1 ? file : 7 - file) * getWidth() / 8f; }
        float top(int s) { int rank = s >> 3; return (g.human == 1 ? 7 - rank : rank) * getWidth() / 8f; }

        /** Tap a piece and then a square, or carry the piece there with the finger. Both always work. */
        @Override public boolean onTouchEvent(MotionEvent e) {
            int s = squareAt(e.getX(), e.getY());
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragFrom = -1; dragging = false; g.dropped = false; downX = e.getX(); downY = e.getY();
                    if (g.mayMove() && s >= 0 && !(g.selected >= 0 && g.target(s)) && g.board.sq[s] * g.me() > 0) { g.hintFrom = g.hintTo = -1; g.select(s); if (g.selected == s) { dragFrom = s; dragX = downX; dragY = downY; } invalidate(); }
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (dragFrom >= 0) { dragX = e.getX(); dragY = e.getY(); if (!dragging && Math.hypot(dragX - downX, dragY - downY) > getWidth() / 8f * 0.3f) dragging = true; if (dragging) invalidate(); }
                    return true;
                case MotionEvent.ACTION_UP:
                    boolean carried = dragging; int from = dragFrom; dragFrom = -1; dragging = false;
                    if (carried) { if (s >= 0 && s != from && g.selected == from && g.target(s)) { g.dropped = true; g.tap(s); } invalidate(); }
                    else if (from < 0 && s >= 0) g.tap(s);      // a press on a piece already chose it; any other tap is a destination or clears the choice
                    performClick(); return true;
                case MotionEvent.ACTION_CANCEL: dragFrom = -1; dragging = false; invalidate(); return true;
                default: return true;
            }
        }
        @Override public boolean performClick() { return super.performClick(); }

        @Override protected void onDraw(Canvas c) {
            float cell = getWidth() / 8f; ChessRules b = g.shown != null ? g.shown : g.board; int last = b.lastMove(), check = b.inCheck() ? b.king(b.side) : -1;
            long now = android.os.SystemClock.uptimeMillis(); float slide = g.animFrom >= 0 && g.shown == null && g.animMs > 0 ? (now - g.animStart) / (float) g.animMs : 2; if (slide >= 1) g.animFrom = -1;
            ChessReview.Move seen = g.judged != null && g.review > 0 && g.review <= g.judged.moves.size() ? g.judged.moves.get(g.review - 1) : null;
            int betterFrom = seen != null && seen.label >= ChessReview.INACCURACY ? ChessRules.from(seen.best) : g.hintFrom, betterTo = seen != null && seen.label >= ChessReview.INACCURACY ? ChessRules.to(seen.best) : g.hintTo;
            paint.setStyle(Paint.Style.FILL);
            for (int s = 0; s < 64; s++) { float x = left(s), y = top(s); paint.setColor((((s & 7) + (s >> 3)) & 1) == 0 ? dark : light); c.drawRect(x, y, x + cell, y + cell, paint); }
            c.drawRect(0, 0, getWidth(), getHeight(), shine);
            paint.setTypeface(Typeface.DEFAULT_BOLD); paint.setTextSize(cell * 0.2f);
            for (int s = 0; s < 64; s++) {
                int file = s & 7, rank = s >> 3; float x = left(s), y = top(s); boolean darkSquare = ((file + rank) & 1) == 0; paint.setStyle(Paint.Style.FILL);
                if (last != 0 && (s == ChessRules.from(last) || s == ChessRules.to(last))) { paint.setColor(0x70F2D24B); c.drawRect(x, y, x + cell, y + cell, paint); }
                if (s == betterFrom || s == betterTo) { paint.setColor(0x885BE3B0); c.drawRect(x, y, x + cell, y + cell, paint); }
                if (s == check) { paint.setColor(0xA0E5484D); c.drawRect(x, y, x + cell, y + cell, paint); }
                if (s == g.selected) { paint.setColor(0x99FFFFFF); c.drawRect(x, y, x + cell, y + cell, paint); }
                paint.setColor(darkSquare ? light : dark);
                if (x < 1) c.drawText(String.valueOf((char) ('1' + rank)), x + cell * 0.05f, y + cell * 0.22f, paint);
                if (y > getHeight() - cell - 1) c.drawText(String.valueOf((char) ('a' + file)), x + cell * 0.82f, y + cell * 0.95f, paint);
            }
            for (int s = 0; s < 64; s++) {
                float x = left(s), y = top(s); int p = b.sq[s];
                boolean moving = slide < 1 && s == g.animTo, carried = dragging && s == dragFrom;
                if (p != 0 && !moving && !carried) { paint.setColor(0xFFFFFFFF); paint.setStyle(Paint.Style.FILL); g.piece(c, g.art(p), x, y, cell, paint); }
                int at = g.selected >= 0 ? g.targetAt(s) : -1;
                if (at >= 0) {
                    boolean special = g.targetSpecial[at];
                    if (special) { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(cell * 0.08f); paint.setColor(GOLD); c.drawCircle(x + cell / 2, y + cell / 2, cell * 0.42f, paint); }      // castling, en passant, promotion
                    if (p == 0) { paint.setStyle(Paint.Style.FILL); paint.setColor(special ? GOLD : 0x9916141F); c.drawCircle(x + cell / 2, y + cell / 2, cell * 0.15f, paint); }
                    else if (!special) { paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(cell * 0.07f); paint.setColor(0xDDE5484D); c.drawCircle(x + cell / 2, y + cell / 2, cell * 0.44f, paint); }
                }
            }
            paint.setStyle(Paint.Style.FILL); paint.setColor(0xFFFFFFFF);
            if (slide < 1) {      // the piece on its way, slowing down as it arrives
                float t = 1 - (1 - Math.max(0, slide)) * (1 - Math.max(0, slide));
                g.piece(c, g.art(g.animPiece), left(g.animFrom) + (left(g.animTo) - left(g.animFrom)) * t, top(g.animFrom) + (top(g.animTo) - top(g.animFrom)) * t, cell, paint);
                postInvalidateOnAnimation();
            }
            if (dragging && dragFrom >= 0 && g.board.sq[dragFrom] != 0) { float big = cell * 1.5f; g.piece(c, g.art(g.board.sq[dragFrom]), dragX - big / 2, dragY - big * 1.15f, big, paint); }      // lifted above the finger so it stays visible
            if (b == g.board && g.board.status() != ChessRules.PLAYING && !g.cardHidden) card(c, now);
        }

        /** The end of a game: a card with the result, and confetti when the owner won. A tap on the board puts it away. */
        void card(Canvas c, long now) {
            float w = getWidth(), age = (now - g.endAt) / 1000f, in = Math.min(1, Math.max(0, age / 0.35f)); boolean won = g.board.status() == ChessRules.MATE && (g.two() || g.board.side != g.human);
            if (won && age < 3.2f) {
                for (int i = 0; i < 70; i++) { float seed = i * 12.9898f, x = (float) ((Math.sin(seed) * 43758.5453) % 1 + 1) % 1 * w + (float) Math.sin(age * 3 + i) * w * 0.03f, fall = age * (0.35f + (i % 7) * 0.06f) - (i % 10) * 0.05f; if (fall < 0) continue;
                    paint.setColor(PARTY[i % PARTY.length]); paint.setAlpha((int) (255 * Math.max(0, 1 - age / 3.2f))); c.save(); c.rotate(age * 200 + i * 40, x, fall * w); c.drawRect(x - w * 0.012f, fall * w - w * 0.006f, x + w * 0.012f, fall * w + w * 0.006f, paint); c.restore(); }
                postInvalidateOnAnimation();
            } else if (in < 1) postInvalidateOnAnimation();
            String[] text = g.lastResult.split("\\. |: ", 2); String title = won ? Lang.t("You won!", "Du hast gewonnen!") : g.board.status() == ChessRules.MATE ? Lang.t("I won.", "Ich habe gewonnen.") : Lang.t("Draw", "Remis");
            String sub = g.board.status() == ChessRules.MATE ? Lang.t("Checkmate", "Schachmatt") : text.length > 1 ? text[1] : "";
            RectF box = new RectF(w * 0.12f, w * 0.36f, w * 0.88f, w * 0.64f); paint.setAlpha(255); paint.setStyle(Paint.Style.FILL); paint.setColor(0xF017161D); paint.setAlpha((int) (240 * in)); c.drawRoundRect(box, w * 0.05f, w * 0.05f, paint);
            paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(w * 0.008f); paint.setColor(won ? GOLD : EDGE); paint.setAlpha((int) (255 * in)); c.drawRoundRect(box, w * 0.05f, w * 0.05f, paint);
            paint.setStyle(Paint.Style.FILL); paint.setTextAlign(Paint.Align.CENTER); paint.setColor(won ? GOLD : TEXT); paint.setAlpha((int) (255 * in)); paint.setTextSize(w * 0.075f); while (paint.measureText(title) > w * 0.7f && paint.getTextSize() > w * 0.03f) paint.setTextSize(paint.getTextSize() * 0.94f); c.drawText(title, w / 2, w * 0.48f, paint);
            paint.setTypeface(Typeface.DEFAULT); paint.setColor(SECOND); paint.setAlpha((int) (255 * in)); paint.setTextSize(w * 0.036f); float max = w * 0.7f; while (paint.measureText(sub) > max && paint.getTextSize() > w * 0.022f) paint.setTextSize(paint.getTextSize() * 0.94f); c.drawText(sub, w / 2, w * 0.56f, paint);
            paint.setTextAlign(Paint.Align.LEFT); paint.setAlpha(255);
        }
    }

    /** Update 63: request numbers for the profile picture, and the open chess window that receives the answer. */
    static final int PHOTO = 3601, IMAGE = 3602;
    private static Game live;
    private static long pickStarted;
    /** True while the camera or the picker for the profile picture is open (for five minutes at most). */
    static boolean picking() { return live != null && !live.closed && pickStarted > 0 && android.os.SystemClock.elapsedRealtime() - pickStarted < 300_000L; }
    static void picture(int request, int result, android.content.Intent data) { pickStarted = 0; Game g = live; if (g == null || g.closed) return; g.takePicture(request, result, data); }

    static void open(final Activity a) {
        if (a == null || a.isFinishing()) return;
        final Dialog dialog = new Dialog(a, android.R.style.Theme_DeviceDefault_NoActionBar);
        final Game g = new Game(a, dialog); g.load(); live = g;
        dialog.setContentView(g.frame);
        // Update 61: the page keeps clear of the phone's own bars (status bar, navigation bar, camera cut-out), so no button lies under them.
        g.frame.setOnApplyWindowInsetsListener((v, in) -> {
            int l, t, r, b;
            if (android.os.Build.VERSION.SDK_INT >= 30) { android.graphics.Insets bars = in.getInsets(android.view.WindowInsets.Type.systemBars() | android.view.WindowInsets.Type.displayCutout() | (g.writing ? android.view.WindowInsets.Type.ime() : 0)); l = bars.left; t = bars.top; r = bars.right; b = bars.bottom; }
            else { l = in.getSystemWindowInsetLeft(); t = in.getSystemWindowInsetTop(); r = in.getSystemWindowInsetRight(); b = in.getSystemWindowInsetBottom(); }
            v.setPadding(l, t, r, b); return in;
        });
        Window w = dialog.getWindow();
        if (w != null) { w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT); w.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(BG)); }
        Viewer.immerse(w); Viewer.track(dialog, true);
        Motion.quiet = true;   // no vibration in chess
        dialog.setOnDismissListener(d -> { Motion.quiet = false; g.closed = true; g.dressing++; if (live == g) live = null; g.stopThinking(); g.ui.removeCallbacksAndMessages(null); g.save(); g.sound.release(); ChessArt.forget(); g.shapes.clear(); Viewer.track(dialog, false); });
        // The back key leads from the game or the rules to the start page first, and only from there out.
        // Update 62: the phone's back key never ends a running match; there it only says how to leave. Everywhere else it goes one step back.
        dialog.setOnKeyListener((d, code, e) -> {
            if (code != android.view.KeyEvent.KEYCODE_BACK || g.atMenu) return false;
            if (e.getAction() != android.view.KeyEvent.ACTION_UP) return true;
            if (g.speedsOpen()) { g.speeds(false); return true; }
            if (g.closeSearch()) return true;
            if (g.matchRunning()) { try { android.widget.Toast.makeText(a, Lang.t("The game goes on. Use Menu to leave it.", "Die Partie läuft weiter. Zum Verlassen „Menü“ antippen."), android.widget.Toast.LENGTH_SHORT).show(); } catch (RuntimeException ignored) {} }
            else g.showMenu();
            return true;
        });
        g.showMenu();
        Origin.page(dialog); dialog.show();
    }
}
