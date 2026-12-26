package org.genesis.preview;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.view.View;
import android.widget.HorizontalScrollView;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Update 78: a table of a document, easy to read on a phone: every column gets the room its words need. A table that is too wide can be pushed sideways.
 * It is drawn by itself and in blocks of rows, because the table of a bill can have hundreds of cells and a sheet thousands.
 */
final class PaperTable {
    private PaperTable() {}

    static final int BLOCK = 16;                                              // rows in one block
    private static final Pattern NUMBER = Pattern.compile("[-–−+±<>≤≥~≈(]?\\s?(?:[€$£]\\s?)?\\d[\\d.,'\\s:/–-]*\\)?\\s?(?:[%‰€$£°]|[\\p{L}µ][\\p{L}²³/%]{0,7})?\\s?\\)?");

    /** How wide the columns of a table are. Made once for the window it is shown in; its blocks are pushed sideways together. */
    static final class Grid {
        final PaperFile.Part part; final int width; private final int[] left; private final boolean[] right; private final boolean head; private final float side, up, line;
        private final TextPaint words, strong; private int pushed; private final List<Slide> slides = new ArrayList<>();

        Grid(Context c, Motion.Look k, PaperFile.Part part, int room) {
            this.part = part; head = part.depth == 1; float d = c.getResources().getDisplayMetrics().density; side = 10 * d; up = 8 * d; line = Math.max(1f, d); words = paint(c, k, false); strong = paint(c, k, true);
            String[][] rows = part.cells; int n = rows[0].length; float[] full = new float[n], least = new float[n]; right = new boolean[n];
            for (int x = 0; x < n; x++) {
                int numbers = 0, said = 0;
                for (int y = 0; y < Math.min(rows.length, 400); y++) {
                    String s = rows[y][x]; if (s.isEmpty()) continue; TextPaint p = y == 0 && head ? strong : words; full[x] = Math.max(full[x], Math.min(260 * d, wide(p, s))); for (String w : s.split("[\\s/]+|(?<=-)")) least[x] = Math.max(least[x], Math.min(180 * d, p.measureText(w)));
                    if (y > 0 || !head) { said++; if (NUMBER.matcher(s).matches()) numbers++; }
                }
                full[x] += 2 * side + 1; least[x] += 2 * side + 1; right[x] = said > 0 && numbers * 3 >= said * 2 && (x > 0 || n == 1);
            }
            float all = 0, small = 0; for (int x = 0; x < n; x++) { all += full[x]; small += least[x]; } left = new int[n + 1]; float at = 0;
            for (int x = 0; x < n; x++) { at += all <= room ? full[x] + (room - all) * full[x] / all : small < room ? least[x] + (room - small) * (full[x] - least[x]) / Math.max(1f, all - small) : Math.min(full[x], Math.max(least[x], 0.4f * room)); left[x + 1] = Math.round(at); }
            width = Math.max(room, left[n]);
        }
        private static float wide(TextPaint p, String s) { float w = 0; for (String l : s.split("\n")) w = Math.max(w, p.measureText(l)); return w; }
        private static TextPaint paint(Context c, Motion.Look k, boolean strong) { TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG); p.setColor(k.text); p.setTextSize(android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, Cards.DETAIL, c.getResources().getDisplayMetrics())); if (strong) p.setTypeface(Cards.medium()); return p; }
        int blocks() { return (part.cells.length + BLOCK - 1) / BLOCK; }
    }

    /** Some rows of a table. */
    static final class Rows extends View {
        private final Grid g; private final Motion.Look k; private final int from, to; private final StaticLayout[][] text; private final int[] top; private final boolean[][] found; private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG); private final Path shape = new Path();

        Rows(Context c, Motion.Look k, Grid g, int block, List<PaperFile.Hit> hits) {
            super(c); this.g = g; this.k = k; String[][] rows = g.part.cells; from = block * BLOCK; to = Math.min(rows.length, from + BLOCK); int n = rows[0].length; text = new StaticLayout[to - from][n]; top = new int[to - from + 1]; found = hits == null ? null : new boolean[to - from][n]; StringBuilder says = new StringBuilder();
            for (int y = from; y < to; y++) {
                int high = 0; boolean first = true;
                for (int x = 0; x < n; x++) {
                    String s = rows[y][x]; if (s.isEmpty()) continue; TextPaint p = y == 0 && g.head ? g.strong : g.words; int room = Math.max(1, g.left[x + 1] - g.left[x] - Math.round(2 * g.side));
                    // A cell without right neighbours may use their room: "Grand total" over the empty cells beside it.
                    for (int r = x + 1; r < n && rows[y][r].isEmpty() && !g.right[x] && p.measureText(s) > room; r++) room += g.left[r + 1] - g.left[r];
                    text[y - from][x] = StaticLayout.Builder.obtain(s, 0, s.length(), p, room).setAlignment(g.right[x] ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_NORMAL).setLineSpacing(0, 1.1f).setIncludePad(false).build(); high = Math.max(high, text[y - from][x].getHeight());
                    if (hits != null) { int[] at = PaperFile.cell(g.part, y, x); for (PaperFile.Hit h : hits) if (h.from < at[1] && h.to > at[0]) found[y - from][x] = true; }
                    if (says.length() < 1500) { says.append(first ? "" : ", ").append(s); first = false; }
                }
                says.append(". "); top[y - from + 1] = top[y - from] + high + Math.round(2 * g.up);
            }
            setContentDescription(says.toString().trim());
        }
        @Override protected void onMeasure(int w, int h) { setMeasuredDimension(g.width, top[top.length - 1]); }
        @Override protected void onDraw(Canvas c) {
            float r = Cards.px(getContext(), Cards.SMALL), a = from == 0 ? r : 0, b = to == g.part.cells.length ? r : 0; shape.reset(); shape.addRoundRect(new RectF(0, 0, g.width, getHeight()), new float[]{a, a, a, a, b, b, b, b}, Path.Direction.CW); paint.setColor(k.surface); c.drawPath(shape, paint);
            for (int y = 0; y < text.length; y++) {
                if (from + y > 0) { paint.setColor(from + y == 1 && g.head ? k.soft : k.edge); c.drawRect(g.side, top[y], g.width - g.side, top[y] + g.line, paint); }
                for (int x = 0; x < text[y].length; x++) {
                    if (found != null && found[y][x]) { paint.setColor(MotionMath.alpha(k.accent, 0.3f)); c.drawRoundRect(new RectF(g.left[x] + g.side / 2, top[y] + g.up / 2, g.left[x + 1] - g.side / 2, top[y + 1] - g.up / 2), g.side / 2, g.side / 2, paint); }
                    if (text[y][x] == null) continue; c.save(); c.translate(g.left[x] + g.side, top[y] + g.up); text[y][x].draw(c); c.restore();
                }
            }
        }
    }

    /** A block of rows that can be pushed sideways; the other blocks of the same table go along. */
    static final class Slide extends HorizontalScrollView {
        private Grid g;
        Slide(Context c) { super(c); setHorizontalScrollBarEnabled(false); setFillViewport(true); setOverScrollMode(OVER_SCROLL_NEVER); }
        void set(Motion.Look k, Grid grid, int block, List<PaperFile.Hit> hits) { if (g != null) g.slides.remove(this); g = grid; removeAllViews(); addView(new Rows(getContext(), k, g, block, hits)); if (isAttachedToWindow()) g.slides.add(this); post(() -> { if (g == grid) scrollTo(g.pushed, 0); }); }
        @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (g != null && !g.slides.contains(this)) g.slides.add(this); }
        @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); if (g != null) g.slides.remove(this); }
        @Override protected void onScrollChanged(int x, int y, int oldX, int oldY) { super.onScrollChanged(x, y, oldX, oldY); if (g == null || g.pushed == x) return; g.pushed = x; for (Slide s : new ArrayList<>(g.slides)) if (s != this && s.getScrollX() != x) s.scrollTo(x, 0); }
    }
}
