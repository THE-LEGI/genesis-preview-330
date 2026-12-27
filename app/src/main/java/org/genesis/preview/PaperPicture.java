package org.genesis.preview;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Update 78: how a page that is only a picture is shown to her eyes. A small model reads well when the lines are level and the letters large enough, and it is quick when
 * nothing is wasted on empty edges or on the table the paper lies on. All that is found on a small grey picture of the page: which way up it is, how far it is tilted,
 * where the writing stands, how tall its letters are, and where the page can be cut between two lines. The pieces are then drawn from the page itself.
 */
final class PaperPicture {
    private PaperPicture() {}

    /** The width of the small picture. A letter of eight points is about six points high in it. */
    static final int WIDE = 1000;

    /** A piece of the page: how large its picture is, which of its rows belong to it (the ones above and below show half a line of the next piece), how many times lighter it has to become, and how a point of the small picture gets there: x' = a x + c y + e, y' = b x + d y + f. */
    static final class Piece {
        final int w, h, from, to; final double light, a, b, c, d, e, f;
        Piece(int w, int h, int from, int to, double light, double a, double b, double c, double d, double e, double f) { this.w = w; this.h = h; this.from = from; this.to = to; this.light = light; this.a = a; this.b = b; this.c = c; this.d = d; this.e = e; this.f = f; }
    }
    /** What was found out about a page. */
    static final class Look {
        /** Quarter turns to the right until it stands upright, and the degrees its lines fall to the right after that. */
        int quarters; double tilt;
        /** The box of the writing in the picture that was turned and made level, and how tall its small letters are there (an "n"). x, y: the points of the writing, from its corner. */
        double left, top, right, bottom, letter; int[] rows = {}, x = {}, y = {}; int dust;
        /** How many times lighter a photo from a dark room has to become; 1 for all others. */
        double light = 1;
        /** Nothing is written on this page. */
        boolean empty() { return rows.length == 0; }
        int wide() { return (int) (right - left); }
        /** How many points of writing every row has between these two columns. */
        int[] rows(int from, int to) { if (from <= 0 && to >= wide()) return rows; int[] n = new int[rows.length]; for (int i = 0; i < y.length; i++) if (x[i] >= from && x[i] < to) n[y[i]]++; return n; }
    }

    /**
     * The pieces of a page, from the top to the bottom; none when nothing is written on it.
     * @param letter how tall an "n" shall be in the pieces · @param cell the step in which the model looks at a picture · @param most how many steps a piece may have · @param all how many the whole page may have
     */
    static List<Piece> pieces(byte[] grey, int w, int h, double letter, int cell, int most, int all) { return pieces(look(grey, w, h), w, h, letter, cell, most, all); }

    static List<Piece> pieces(Look l, int w, int h, double letter, int cell, int most, int all) {
        if (l.empty()) return Collections.emptyList(); List<int[]> parts = parts(l); double size = 1; for (int[] p : parts) size += (double) (p[1] - p[0]) * (p[3] - p[2]);
        double large = Math.min(Math.min(letter / Math.max(2, l.letter), 4), Math.sqrt((double) all * cell * cell / size));
        List<Piece> out = new ArrayList<>(); double r = Math.toRadians(l.tilt), cos = Math.cos(r), sin = Math.sin(r);
        // the quarter turns first: a point of the picture as it lies becomes one of the picture as it stands
        double[] q = l.quarters == 1 ? new double[]{0, 1, -1, 0, h, 0} : l.quarters == 2 ? new double[]{-1, 0, 0, -1, w, h} : l.quarters == 3 ? new double[]{0, -1, 1, 0, 0, w} : new double[]{1, 0, 0, 1, 0, 0};
        for (int[] part : parts) {
            double wide = part[3] - part[2]; int across = Math.max(2, (int) Math.ceil(wide * large / cell - 0.15)); double s = Math.min(large * 1.15, across * cell / wide);
            int[] cuts = cuts(l.rows(part[2], part[3]), part[0], part[1], (int) Math.ceil(across * Math.ceil((part[1] - part[0]) * s / cell) / most), l.letter, wide);
            for (int i = 0; i + 1 < cuts.length; i++) {
                double t = l.top + cuts[i], b = l.top + cuts[i + 1]; if (b - t < 2) continue; int tall = Math.max(2, (int) Math.ceil((b - t) * s / cell - 0.1)) * cell; double e = (across * cell - wide * s) / 2 - (l.left + part[2]) * s, f = (tall - (b - t) * s) / 2 - t * s;
                // x' = s (cos x + sin y) + e, y' = s (cos y - sin x) + f, with x and y after the quarter turns
                out.add(new Piece(across * cell, tall, Math.max(0, (int) Math.ceil(t * s + f)), Math.min(tall, (int) (b * s + f)), l.light, s * (cos * q[0] + sin * q[1]), s * (cos * q[1] - sin * q[0]), s * (cos * q[2] + sin * q[3]), s * (cos * q[3] - sin * q[2]), s * (cos * q[4] + sin * q[5]) + e, s * (cos * q[5] - sin * q[4]) + f));
            }
        }
        return out;
    }
    /** The parts of the page with writing on them, in the order they are read: {first row, row behind the last, first column, column behind the last}. Large gaps between them are not shown to her. Where text stands in columns, every column is a part of its own. */
    static List<int[]> parts(Look l) { List<int[]> out = new ArrayList<>(); parts(l, 0, l.rows.length, 0, l.wide(), out); return out; }
    private static void parts(Look l, int top, int bottom, int left, int right, List<int[]> out) {
        int gap = (int) (6 * l.letter), edge = (int) Math.ceil(1.5 * l.letter), last = -1, dust = Math.max(1, l.dust * (right - left) / Math.max(1, l.wide())); int[] rows = l.rows(left, right); List<int[]> bands = new ArrayList<>();
        for (int y = top; y < bottom; y++) { if (rows[y] <= dust) continue; if (last < 0 || y - last > gap) bands.add(new int[]{Math.max(last < 0 ? top : last + edge, y - edge), 0}); last = y; bands.get(bands.size() - 1)[1] = Math.min(bottom, y + 1 + edge); }
        for (int[] b : bands) {
            int[] g = gutter(l, b[0], b[1], left, right); if (g == null) { out.add(new int[]{b[0], b[1], left, right}); continue; }
            if (g[0] > b[0]) parts(l, b[0], g[0], left, right, out); parts(l, g[0], g[1], left, g[2], out); parts(l, g[0], g[1], g[2], right, out); if (g[1] < b[1]) parts(l, g[1], b[1], left, right, out);
        }
    }
    private static final int DOT = 4;
    /** The gap between two columns of running text: {first row, row behind the last, the middle of the gap}; null when there is none. The gaps of a table do not count: between its words there are more of them. */
    private static int[] gutter(Look l, int top, int bottom, int left, int right) {
        int m = (right - left) / DOT, n = (bottom - top) / DOT, gap = Math.max(3, (int) Math.ceil(1.7 * l.letter / DOT)), least = (int) Math.ceil(Math.max(0.2 * l.wide(), 16 * l.letter) / DOT), high = (int) Math.ceil(20 * l.letter / DOT); if (m < 2 * least + gap || n < high) return null;
        int[][] sum = new int[n][m + 1]; for (int i = 0; i < l.y.length; i++) { int x = l.x[i] - left, y = l.y[i] - top; if (x >= 0 && y >= 0 && x / DOT < m && y / DOT < n) sum[y / DOT][x / DOT + 1]++; } for (int[] row : sum) for (int x = 0; x < m; x++) row[x + 1] += row[x];
        int[] best = null, no = {-1, -1, -1}; int most = high - 1, space = Math.max(3, (int) (3.2 * l.letter / DOT)), speck = (int) (0.15 * l.letter * l.letter);
        for (int x = least; x + gap + least <= m; x++) for (int y = 0, from = 0; y <= n; y++) {
            if (y < n && sum[y][x + gap] - sum[y][x] <= speck) continue; int a = from, b = y; from = y + 1; while (a < b && sum[a][m] == 0) a++; while (b > a && sum[b - 1][m] == 0) b--;
            if (b - a <= most || no[0] == a && no[1] == b && x < no[2] + gap) continue;
            if (!clean(sum, a, b, x, gap)) continue;
            if (columns(sum, a, b, 0, x, gap, least, space) && columns(sum, a, b, x + gap, m, gap, least, space)) { most = b - a; best = new int[]{a, b, x, x + gap}; } else no = new int[]{a, b, x};
        }
        if (best == null) return null; int from = best[2], to = best[3]; while (from > 0 && empty(sum, best, from - 1)) from--; while (to < m && empty(sum, best, to)) to++;      // the whole width of the gap
        int[] rows = l.rows(left, right); int far = (int) (1.3 * l.letter) + DOT;      // a line that goes across both columns has tall letters and tails, they stay with it
        boolean above = false, below = false; for (int y = 0; y < best[0]; y++) above |= sum[y][m] > 0; for (int y = best[1]; y < n; y++) below |= sum[y][m] > 0;
        return new int[]{above ? quiet(rows, top + best[0] * DOT, 1, far) : top, below ? quiet(rows, top + best[1] * DOT, -1, far) : bottom, left + (from + to) * DOT / 2};
    }
    /** The next row without ink from here on, or the emptiest one that is not further away than this. */
    private static int quiet(int[] rows, int from, int step, int far) { int best = from; for (int k = 0; k <= far; k++) { int y = from + step * k; if (y < 0 || y >= rows.length) break; if (rows[y] < rows[Math.min(rows.length - 1, best)]) best = y; if (rows[y] == 0) return y; } return best; }
    private static boolean empty(int[][] sum, int[] rows, int x) { int ink = 0; for (int y = rows[0]; y < rows[1]; y++) ink += sum[y][x + 1] - sum[y][x]; return ink * 6 <= rows[1] - rows[0]; }
    /** Only some specks of a bad copy may lie in a gap. */
    private static boolean clean(int[][] sum, int top, int bottom, int x, int gap) { int dirt = 0; for (int y = top; y < bottom; y++) if (sum[y][x + gap] != sum[y][x]) dirt++; return dirt * 8 <= bottom - top; }
    /** One column of running text, or more of them beside each other. */
    private static boolean columns(int[][] sum, int top, int bottom, int left, int right, int gap, int least, int space) {
        if (flows(sum, top, bottom, left, right, space)) return true;
        for (int x = left + least; x + gap + least <= right; x++) if (clean(sum, top, bottom, x, gap) && flows(sum, top, bottom, left, x, space) && columns(sum, top, bottom, x + gap, right, gap, least, space)) return true; return false;
    }
    /** Do lines of running text stand here? Many of them reach from one side to the other without a space that is larger than the ones between words; the rows of a table hardly ever do. */
    private static boolean flows(int[][] sum, int top, int bottom, int left, int right, int space) {
        int with = 0, full = 0;
        for (int y = top; y + 1 < bottom; y++) {
            int first = -1, last = -1, large = 0; for (int x = left; x < right; x++) { if (sum[y][x + 1] == sum[y][x] && sum[y + 1][x + 1] == sum[y + 1][x]) continue; if (first < 0) first = x; else large = Math.max(large, x - last - 1); last = x; }
            if (first < 0) continue; with++; if ((last - first + 1) * 10 >= (right - left) * 6 && large <= space) full++;
        }
        return with * 10 >= (bottom - top) * 4 && full * 20 >= with * 7;
    }

    /** Looks at the small picture of a page (0 = black, 255 = white). */
    static Look look(byte[] grey, int w, int h) {
        double light = light(grey); if (light > 1) { grey = grey.clone(); lighter(grey, light); } Look l = found(grey, w, h); l.light = light; return l;
    }
    private static Look found(byte[] grey, int w, int h) {
        boolean[] ink = ink(grey, w, h), paper = paper(grey, w, h); if (paper != null) for (int i = 0; i < ink.length; i++) ink[i] &= paper[i];
        int[][] found = clean(ink, w, h); int[] p = found[0], text = found[1]; Look l = new Look(); if (p.length < 40) return l; if (text.length < 40) text = p;
        double[] lies = tilt(text, w, false), side = tilt(text, w, true); boolean on = side[1] > 1.6 * lies[1]; int wide = on ? h : w, high = on ? w : h; l.quarters = on ? 1 : 0; l.tilt = on ? side[0] : lies[0]; if (on) { p = turned(p, w, h, 1); text = turned(text, w, h, 1); }
        if (above(text, wide, high, l.tilt) < 0) { p = turned(p, wide, high, 2); text = turned(text, wide, high, 2); l.quarters += 2; }      // letters reach up more often than down: nearly every line has tall ones, few have a tail
        l.letter = letter(text, wide, high, l.tilt); p = swept(p, found[2], wide, high, l.letter); if (p.length < 40) return l;
        double r = Math.toRadians(l.tilt), cos = Math.cos(r), sin = Math.sin(r); int off = (int) Math.ceil(Math.abs(sin) * Math.max(wide, high)) + 2; int[] rows = new int[high + 2 * off], cols = new int[wide + 2 * off];
        l.x = new int[p.length]; l.y = new int[p.length]; for (int i = 0; i < p.length; i++) { double x = p[i] % wide, y = p[i] / wide; rows[l.y[i] = at(cos * y - sin * x + off, rows)]++; cols[l.x[i] = at(cos * x + sin * y + off, cols)]++; }
        l.dust = Math.max(1, wide / 500); int[] v = ends(rows, l.dust), u = ends(cols, Math.max(1, high / 700)); int pad = WIDE / 70; l.top = v[0] - pad; l.bottom = v[1] + pad; l.left = u[0] - pad; l.right = u[1] + pad;
        l.rows = new int[(int) (l.bottom - l.top)]; for (int i = 0; i < l.rows.length; i++) { int y = (int) l.top + i; l.rows[i] = y < 0 || y >= rows.length ? 0 : rows[y]; }
        int k = 0; for (int i = 0; i < p.length; i++) { int x = l.x[i] - (int) l.left, y = l.y[i] - (int) l.top; if (x >= 0 && y >= 0 && x < l.wide() && y < l.rows.length) { l.x[k] = x; l.y[k++] = y; } } l.x = Arrays.copyOf(l.x, k); l.y = Arrays.copyOf(l.y, k);
        l.left -= off; l.right -= off; l.top -= off; l.bottom -= off; return l;
    }
    private static int at(double v, int[] in) { return Math.max(0, Math.min(in.length - 1, (int) Math.round(v))); }
    /** The first and the last place where more than a speck of dust lies. */
    private static int[] ends(int[] n, int least) { int a = 0, b = n.length - 1; while (a < b && n[a] <= least) a++; while (b > a && n[b] <= least) b--; return a < b ? new int[]{a, b + 1} : new int[]{0, n.length}; }

    // ------------------------------------------------------------------------------------------ ink and paper

    /** The lightest twentieth of the picture is the paper. When it is dark grey the photo was taken without much light. */
    private static double light(byte[] g) { int[] n = new int[256]; for (byte v : g) n[v & 255]++; int k = 255; for (int left = g.length / 20; k > 0 && (left -= n[k]) >= 0; k--); return k >= 170 ? 1 : Math.min(8, 235.0 / Math.max(1, k)); }
    /** Makes a picture so many times lighter. */
    static void lighter(byte[] g, double light) { if (light <= 1) return; byte[] to = new byte[256]; for (int i = 0; i < 256; i++) to[i] = (byte) Math.min(255, Math.round(i * light)); for (int i = 0; i < g.length; i++) g[i] = to[g[i] & 255]; }
    /** How much neighbours differ without any reason: the noise of a small camera in a dark room. */
    private static double noise(byte[] g, int w) { int[] n = new int[256]; int all = 0; for (int i = 0; i + 2 < g.length; i += 3) { if (i % w >= w - 2) continue; n[Math.abs((g[i] & 255) - (g[i + 2] & 255))]++; all++; } int k = 0; for (int left = all / 2; k < 255 && (left -= n[k]) >= 0; k++); return k / 0.95; }

    /** Which points are darker than what lies around them: a shadow or a yellow page changes nothing. */
    private static boolean[] ink(byte[] g, int w, int h) {
        long[] s = new long[(w + 1) * (h + 1)]; for (int y = 0; y < h; y++) { long row = 0; for (int x = 0; x < w; x++) { row += g[y * w + x] & 255; s[(y + 1) * (w + 1) + x + 1] = s[y * (w + 1) + x + 1] + row; } }
        boolean[] ink = new boolean[w * h]; int r = Math.max(8, w / 26); double noise = 3 * noise(g, w);
        for (int y = 0; y < h; y++) { int a = Math.max(0, y - r), b = Math.min(h, y + r + 1); for (int x = 0; x < w; x++) { int c = Math.max(0, x - r), d = Math.min(w, x + r + 1); double mean = (s[b * (w + 1) + d] - s[a * (w + 1) + d] - s[b * (w + 1) + c] + s[a * (w + 1) + c]) / (double) ((b - a) * (d - c)); ink[y * w + x] = (g[y * w + x] & 255) < mean - Math.max(mean * 0.18 + 4, noise); } }
        return ink;
    }

    private static final int BLOCK = 12;
    /** Where the paper lies in a photo or in a scan with black edges; null when the picture is nothing but paper. */
    private static boolean[] paper(byte[] g, int w, int h) {
        int m = Math.max(1, w / BLOCK), n = Math.max(1, h / BLOCK); int[] light = new int[m * n], all = new int[256], one = new int[256];
        for (int y = 0; y < n; y++) for (int x = 0; x < m; x++) {      // how light a block is where nothing is written on it
            Arrays.fill(one, 0); int count = 0; for (int v = y * BLOCK; v < Math.min(h, (y + 1) * BLOCK); v += 2) for (int u = x * BLOCK; u < Math.min(w, (x + 1) * BLOCK); u += 2) { one[g[v * w + u] & 255]++; count++; }
            int k = 255; for (int left = count / 4; k > 0 && (left -= one[k]) >= 0; k--); light[y * m + x] = k; all[k]++;
        }
        long sum = 0; for (int i = 0; i < 256; i++) sum += (long) i * all[i]; long low = 0; int count = 0, cut = 0, total = m * n; double best = -1, apart = 0;
        for (int i = 0; i < 255; i++) { count += all[i]; low += (long) i * all[i]; if (count == 0 || count == total) continue; double a = low / (double) count, b = (sum - low) / (double) (total - count), v = (double) count * (total - count) * (b - a) * (b - a); if (v > best) { best = v; cut = i; apart = b - a; } }
        int dark = 0, edge = 0; for (int x = 0; x < m; x++) { edge += 2; if (light[x] <= cut) dark++; if (light[(n - 1) * m + x] <= cut) dark++; } for (int y = 0; y < n; y++) { edge += 2; if (light[y * m] <= cut) dark++; if (light[y * m + m - 1] <= cut) dark++; }
        if (apart < 45 || dark * 8 < edge) return null;
        // the largest light place, with everything it goes around
        int[] mark = new int[m * n], stack = new int[m * n]; int id = 0, most = 0, chosen = 0;
        for (int i = 0; i < mark.length; i++) if (mark[i] == 0 && light[i] > cut) { id++; int size = fill(mark, stack, m, n, i, id, light, cut, true); if (size > most) { most = size; chosen = id; } }
        if (most * 6 < total) return null; boolean[] out = new boolean[m * n]; int[] outside = new int[m * n];
        for (int i = 0; i < mark.length; i++) if ((i < m || i >= mark.length - m || i % m == 0 || i % m == m - 1) && mark[i] != chosen && outside[i] == 0) { stack[0] = i; int top = 1; outside[i] = 1; while (top > 0) { int p = stack[--top], x = p % m, y = p / m; for (int d = 0; d < 4; d++) { int u = x + (d == 0 ? 1 : d == 1 ? -1 : 0), v = y + (d == 2 ? 1 : d == 3 ? -1 : 0); if (u < 0 || v < 0 || u >= m || v >= n) continue; int q = v * m + u; if (outside[q] == 0 && mark[q] != chosen) { outside[q] = 1; stack[top++] = q; } } } }
        for (int y = 0; y < n; y++) for (int x = 0; x < m; x++) { boolean in = true; for (int v = Math.max(0, y - 1); in && v <= Math.min(n - 1, y + 1); v++) for (int u = Math.max(0, x - 1); u <= Math.min(m - 1, x + 1); u++) if (outside[v * m + u] == 1) { in = false; break; } out[y * m + x] = in; }
        boolean[] p = new boolean[w * h]; for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) p[y * w + x] = out[Math.min(n - 1, y / BLOCK) * m + Math.min(m - 1, x / BLOCK)]; return p;
    }
    private static int fill(int[] mark, int[] stack, int m, int n, int from, int id, int[] light, int cut, boolean bright) {
        int top = 0, size = 0; stack[top++] = from; mark[from] = id;
        while (top > 0) { int p = stack[--top], x = p % m, y = p / m; size++; for (int d = 0; d < 4; d++) { int u = x + (d == 0 ? 1 : d == 1 ? -1 : 0), v = y + (d == 2 ? 1 : d == 3 ? -1 : 0); if (u < 0 || v < 0 || u >= m || v >= n) continue; int q = v * m + u; if (mark[q] == 0 && light[q] > cut == bright) { mark[q] = id; stack[top++] = q; } } }
        return size;
    }

    /** {the points of ink, spot after spot, without the smallest specks, those of them that can be letters: no rules of a table, no pictures, no edge of the paper, where each spot ends in the first list}. */
    private static int[][] clean(boolean[] ink, int w, int h) {
        int[] stack = new int[w * h], out = new int[w * h], text = new int[w * h], ends = new int[w * h / 5 + 1]; int n = 0, m = 0, spots = 0; boolean[] seen = new boolean[w * h];
        for (int i = 0; i < ink.length; i++) {
            if (!ink[i] || seen[i]) continue; int top = 0, begin = n, low = h, high = 0, left = w, right = 0; stack[top++] = i; seen[i] = true;
            while (top > 0) {
                int p = stack[--top], x = p % w, y = p / w; out[n++] = p; low = Math.min(low, y); high = Math.max(high, y); left = Math.min(left, x); right = Math.max(right, x);
                for (int v = Math.max(0, y - 1); v <= Math.min(h - 1, y + 1); v++) for (int u = Math.max(0, x - 1); u <= Math.min(w - 1, x + 1); u++) { int q = v * w + u; if (ink[q] && !seen[q]) { seen[q] = true; stack[top++] = q; } }
            }
            if (n - begin < 5) { n = begin; continue; } ends[spots++] = n; if (Math.min(high - low, right - left) < w / 16 && Math.max(high - low, right - left) < w / 3 && n - begin > (high - low + right - left + 2) / 2 + 1) { System.arraycopy(out, begin, text, m, n - begin); m += n - begin; }
        }
        return new int[][]{Arrays.copyOf(out, n), Arrays.copyOf(text, m), Arrays.copyOf(ends, spots)};
    }

    /** Takes away what would make the box of the writing too large: the specks of a bad copy, which are small spots with nothing larger near them, and scratches or rules that go right across the page. */
    private static int[] swept(int[] p, int[] ends, int w, int h, double letter) {
        int cell = Math.max(4, (int) (2.5 * letter)), m = w / cell + 1, n = h / cell + 1; int[] large = new int[m * n], out = new int[p.length]; int k = 0; double least = 0.22 * letter * letter;
        for (int turn = 0; turn < 2; turn++) for (int s = 0, i = 0; s < ends.length; i = ends[s++]) {
            int end = ends[s]; if (end - i > w / 3) { int low = h, high = 0, left = w, right = 0; for (int j = i; j < end; j++) { low = Math.min(low, p[j] / w); high = Math.max(high, p[j] / w); left = Math.min(left, p[j] % w); right = Math.max(right, p[j] % w); } if (right - left > w / 3 && high - low < 1.5 * letter) continue; }
            if (turn == 0) { if (end - i >= least) for (int j = i; j < end; j++) large[p[j] / w / cell * m + p[j] % w / cell] = 1; continue; }
            boolean near = end - i >= least; int x = p[i] % w / cell, y = p[i] / w / cell; for (int v = Math.max(0, y - 1); !near && v <= Math.min(n - 1, y + 1); v++) for (int u = Math.max(0, x - 1); u <= Math.min(m - 1, x + 1); u++) near |= large[v * m + u] == 1; if (near) { System.arraycopy(p, i, out, k, end - i); k += end - i; }
        }
        return Arrays.copyOf(out, k);
    }

    // ------------------------------------------------------------------------------------------ level and upright

    /** The same points after quarter turns to the right. */
    private static int[] turned(int[] p, int w, int h, int quarters) { int[] out = new int[p.length]; for (int i = 0; i < p.length; i++) { int x = p[i] % w, y = p[i] / w; out[i] = quarters == 1 ? x * h + h - 1 - y : (h - 1 - y) * w + w - 1 - x; } return out; }
    /** {the degrees the lines fall to the right, how clearly the points stand in lines}. @param side for the page after a quarter turn to the right */
    private static double[] tilt(int[] p, int w, boolean side) {
        int step = Math.max(1, p.length / 50000), n = 0; double[] x = new double[p.length / step + 1], y = new double[x.length]; double far = 1; for (int i = 0; i < p.length; i += step) { double u = p[i] % w, v = p[i] / w; x[n] = side ? -v : u; y[n++] = side ? u : v; far = Math.max(far, Math.max(u, v)); }
        double zero = lines(x, y, n, 0, far), best = zero, a = 0; for (double t = -8; t <= 8.01; t += 0.5) { double s = lines(x, y, n, t, far); if (s > best) { best = s; a = t; } }
        for (double d : new double[]{0.25, 0.12, 0.06}) { double mid = a; for (int k = -1; k <= 1; k += 2) { double s = lines(x, y, n, mid + k * d, far); if (s > best) { best = s; a = mid + k * d; } } }
        return new double[]{best > 1.12 * zero && Math.abs(a) >= 0.2 ? a : 0, best / n};
    }
    /** How sharply rows with ink and rows without change when the page is made level by this many degrees. */
    private static double lines(double[] x, double[] y, int n, double degrees, double far) { double t = Math.tan(Math.toRadians(degrees)); int off = (int) (far * 0.15) + 4; int[] c = new int[(int) far + 2 * off + 2]; for (int i = 0; i < n; i++) c[at(y[i] - x[i] * t + off, c)]++; double s = 0; for (int i = 1; i < c.length; i++) s += (double) (c[i] - c[i - 1]) * (c[i] - c[i - 1]); return s; }

    /** The lines of a page in eight slabs beside each other, so that columns do not disturb each other: {top, first row of the small letters, last row of them, bottom, ink} of every line. */
    private static List<int[]> found(int[] p, int w, int h, double tilt) {
        final int slabs = 8; double r = Math.toRadians(tilt), cos = Math.cos(r), sin = Math.sin(r); int off = (int) Math.ceil(Math.abs(sin) * Math.max(w, h)) + 2, high = h + 2 * off; int[][] rows = new int[slabs][high];
        for (int q : p) { double x = q % w, y = q / w; int k = Math.max(0, Math.min(slabs - 1, (int) ((cos * x + sin * y) * slabs / w))); rows[k][at(cos * y - sin * x + off, rows[k])]++; }
        List<int[]> out = new ArrayList<>();
        for (int[] c : rows) for (int y = 0; y < high; y++) {
            if (c[y] == 0) continue; int from = y, most = 0, ink = 0; while (y < high && c[y] > 0) { most = Math.max(most, c[y]); ink += c[y++]; } if (y - from < 4 || y - from > 90 || most < 6) continue;
            int a = from, b = y - 1; while (c[a] * 2 < most) a++; while (c[b] * 2 < most) b--; if (b - a >= 2) out.add(new int[]{from, a, b, y, ink});
        }
        return out;
    }
    /** More than 0 when the letters reach up more than down. */
    private static double above(int[] p, int w, int h, double tilt) { double up = 0; for (int[] l : found(p, w, h, tilt)) up += Math.signum((l[1] - l[0]) - (l[3] - 1 - l[2])); return up; }
    /** How tall an "n" is in the small print of the page: most of its lines are at least as large. */
    private static double letter(int[] p, int w, int h, double tilt) { List<Integer> n = new ArrayList<>(); for (int[] l : found(p, w, h, tilt)) n.add(l[2] - l[1] + 1); if (n.isEmpty()) return 7; Collections.sort(n); int a = n.size() * 15 / 100, b = Math.max(a + 1, n.size() * 45 / 100); double sum = 0; for (int i = a; i < b; i++) sum += n.get(i); return sum / (b - a); }

    // ------------------------------------------------------------------------------------------ cutting

    /** Where the rows from a to b are cut into n pieces: in the emptiest places near equal parts. The first is a, the last one b. */
    private static int[] cuts(int[] rows, int a, int b, int n, double letter, double wide) {
        n = Math.max(1, n); int k = Math.max(1, (int) (letter / 3)); int[] out = new int[n + 1]; out[0] = a; out[n] = b;
        for (int i = 1; i < n; i++) {
            double want = out[i - 1] + (b - out[i - 1]) / (double) (n - i + 1), room = 0.24 * (b - a) / n, best = Double.MAX_VALUE; int from = -1, to = -1;
            for (int y = Math.max(out[i - 1] + 1, (int) (want - room)); y <= Math.min(b - 1, (int) (want + room)); y++) {
                double cost = 0; for (int v = Math.max(0, y - k); v <= Math.min(rows.length - 1, y + k); v++) cost += rows[v]; cost += 0.02 * wide * Math.abs(y - want) / room;
                if (cost < best - 0.5) { best = cost; from = to = y; } else if (cost <= best + 0.5 && to == y - 1) to = y;
            }
            out[i] = from < 0 ? (int) want : (from + to) / 2;
        }
        return out;
    }

    /** Above and below a piece half a line of the next one could be seen: its first and its last row are repeated there. rgb: three bytes for a point. */
    static void rims(byte[] rgb, Piece p) {
        int row = p.w * 3; for (int y = 0; y < p.from; y++) System.arraycopy(rgb, p.from * row, rgb, y * row, row); for (int y = p.to; y < p.h; y++) System.arraycopy(rgb, (p.to - 1) * row, rgb, y * row, row);
    }
    /** What her eyes wrote down of a page or of a piece of it. whole: false when they stopped in the middle or went round in circles, so the end may be missing. sure: how sure they were of their letters, 0 to 100, for the piece they were least sure of. */
    static final class Words {
        final String text; final boolean whole; final int sure; Words(String text, boolean whole, int sure) { this.text = text; this.whole = whole; this.sure = sure; }
        /** The engine puts a row in front of the text: 1 or 0, how sure, how many word pieces, parted by tabs. */
        static Words of(String raw) {
            int end = raw.indexOf('\n'); String[] first = raw.substring(0, Math.max(0, end)).split("\t"); if (first.length < 3) throw new IllegalStateException("The model could not process the picture.");
            return new Words(raw.substring(end + 1), first[0].equals("1"), Integer.parseInt(first[1]));
        }
        /** The pieces of a page, one below the other; a form feed stands between them, because a sentence may go on there (native_seen.py). */
        static Words of(List<Words> pieces) { StringBuilder b = new StringBuilder(); boolean whole = true; int sure = 100; for (Words w : pieces) { String t = w.text.replace('\f', '\n').trim(); if (!t.isEmpty()) b.append(b.length() > 0 ? "\n\f\n" : "").append(t); whole &= w.whole; sure = Math.min(sure, w.sure); } return new Words(b.toString(), whole, sure); }
    }

    /** The colours of a picture that was drawn twice as large, made smaller by taking the middle of four points: thin strokes stay whole. */
    static byte[] half(int[] argb, int w, int h) {
        byte[] out = new byte[(w / 2) * (h / 2) * 3]; int k = 0;
        for (int y = 0; y + 1 < h; y += 2) for (int x = 0; x + 1 < w; x += 2) { int a = argb[y * w + x], b = argb[y * w + x + 1], c = argb[(y + 1) * w + x], d = argb[(y + 1) * w + x + 1]; for (int s = 16; s >= 0; s -= 8) out[k++] = (byte) (((a >> s & 255) + (b >> s & 255) + (c >> s & 255) + (d >> s & 255) + 2) / 4); }
        return out;
    }
    static byte[] grey(byte[] rgb) { byte[] out = new byte[rgb.length / 3]; for (int i = 0, k = 0; i < out.length; i++, k += 3) out[i] = (byte) ((299 * (rgb[k] & 255) + 587 * (rgb[k + 1] & 255) + 114 * (rgb[k + 2] & 255) + 500) / 1000); return out; }
}
