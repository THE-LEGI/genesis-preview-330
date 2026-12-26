package org.genesis.preview;

import java.util.Arrays;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Semantic memory scoring (Update 30). Vectors are computed on the phone by the owner's local
 * embedding model, stored sealed in the vault by Python, and scored here because plain Python is
 * too slow for thousands of dot products. Pure Java (no Android classes) so host tests can run it.
 *
 * Update 78: all notes, not only the newest 2,000. They come in blocks and stay as 16-bit numbers, so 20,000 notes
 * need about 20 MB. An index never changes; with() gives a new one that shares the vectors of the old one.
 */
final class SemanticIndex {
    static final int MAX_DIM = 4096, BLOCK = 400;
    /** With so many notes the spread of all similarities tells how far a hit stands out; Python (native_semantic.near) counts the same way. */
    static final int LEAD_FROM = 100;
    private static final byte OTHER = 0, FACT = 1, OWN = 2;
    final int dim; final int[] ids;                                  // the newest note first, then notes that were added later
    private final short[][] vectors; private final float[] scale; private final byte[] kinds;

    private SemanticIndex(int dim, int[] ids, short[][] vectors, float[] scale, byte[] kinds) { this.dim = dim; this.ids = ids; this.vectors = vectors; this.scale = scale; this.kinds = kinds; }

    // For a main screen that still reads everything in one piece.
    SemanticIndex(int dim, int[] ids, float[][] vectors) throws JSONException {
        Batch b = new Batch(); for (int i = 0; i < ids.length; i++) b.add(new JSONObject().put("id", ids[i]), vectors[i]);
        this.dim = dim; this.ids = ids; this.vectors = b.vectors; this.scale = b.scale; this.kinds = b.kinds;
    }
    int[][] top(float[] query, int k, float minScore) {
        float[] scores = query.length == dim ? scores(query) : new float[0]; int[] best = best(scores, k, minScore, -1); int[][] out = new int[best.length][];
        for (int i = 0; i < out.length; i++) out[i] = new int[]{ids[best[i]], Math.round(scores[best[i]] * 10000)};
        return out;
    }

    /** Collects the vectors of notes that were just computed or read. */
    static final class Batch {
        private int n, dim; private int[] ids = new int[16]; private short[][] vectors = new short[16][]; private float[] scale = new float[16]; private byte[] kinds = new byte[16];
        /** note: what Python says about it, {"id","own","fact"}. */
        void add(JSONObject note, float[] v) throws JSONException { short[] h = new short[v.length]; for (int i = 0; i < h.length; i++) h[i] = toHalf(v[i]); add(note, h); }
        private void add(JSONObject note, short[] v) throws JSONException {
            double norm = 0; for (short h : v) { double x = HALF[h & 0xffff]; norm += x * x; }
            if (v.length < 8 || v.length > MAX_DIM || dim != 0 && v.length != dim || !(norm > 1e-12) || Double.isInfinite(norm)) throw new IllegalArgumentException("Mixed vector sizes.");
            if (n == ids.length) { int more = n * 2; ids = Arrays.copyOf(ids, more); vectors = Arrays.copyOf(vectors, more); scale = Arrays.copyOf(scale, more); kinds = Arrays.copyOf(kinds, more); }
            dim = v.length; ids[n] = note.getInt("id"); vectors[n] = v; scale[n] = (float) (1 / Math.sqrt(norm)); kinds[n++] = note.optBoolean("own") ? OWN : note.optBoolean("fact") ? FACT : OTHER;
        }
        SemanticIndex index() { return n == 0 ? null : new SemanticIndex(dim, Arrays.copyOf(ids, n), Arrays.copyOf(vectors, n), Arrays.copyOf(scale, n), Arrays.copyOf(kinds, n)); }
    }

    /** Where the stored vectors come from: the answer of the command semantic_vectors. */
    interface Source { JSONObject block(JSONObject request) throws Exception; }

    /** All stored vectors of a model, a block at a time; null when there are none. When the memory does not reach for all, the oldest notes are left out: they are still found by their words. */
    static SemanticIndex read(String model, Source source) throws Exception {
        Batch all = new Batch(); JSONObject ask = new JSONObject().put("model", model).put("limit", BLOCK);
        while (true) {
            JSONObject r = source.block(ask); JSONArray items = r.optJSONArray("items");
            if (r.has("error") || items == null) return null;
            for (int i = 0; i < items.length(); i++) {
                JSONObject x = items.getJSONObject(i); short[] v = halves(x.getString("v")); if (all.n > 0 && v.length != all.dim) continue;
                all.add(x, v);
                if (all.n >= room(all.dim)) return all.index();
            }
            if (!r.has("next")) return all.index();
            ask.put("before", r.getInt("next"));
        }
    }
    /** So many notes fit: an eighth of the memory Android gives the app, at most 48 MB. */
    static int room(int dim) { return (int) (memory / (2L * dim + 24)); }
    static long memory = Math.min(48L << 20, Runtime.getRuntime().maxMemory() / 8);      // a test makes it smaller

    /** False when the vault holds another number of vectors than this index: notes were deleted, so it has to be read again. */
    boolean matches(int stored) { return ids.length == Math.min(stored, room(dim)); }

    /** This index and the notes of the batch, which take the place of their older wording. The oldest notes make room for new ones. */
    SemanticIndex with(Batch b) {
        if (b.n == 0) return this;
        if (b.dim != dim) throw new IllegalArgumentException("Mixed vector sizes.");
        java.util.HashMap<Integer, Integer> places = new java.util.HashMap<>(); for (int i = 0; i < ids.length; i++) places.put(ids[i], i);
        int most = ids.length + b.n, n = ids.length; int[] id = Arrays.copyOf(ids, most); short[][] v = Arrays.copyOf(vectors, most); float[] s = Arrays.copyOf(scale, most); byte[] k = Arrays.copyOf(kinds, most);
        for (int i = 0; i < b.n; i++) {
            Integer old = places.get(b.ids[i]); int at = old != null ? old : n++; if (old == null) places.put(b.ids[i], at);
            id[at] = b.ids[i]; v[at] = b.vectors[i]; s[at] = b.scale[i]; k[at] = b.kinds[i];
        }
        int room = Math.max(1, room(dim));
        if (n > room) {
            int[] sorted = Arrays.copyOf(id, n); Arrays.sort(sorted); int oldest = sorted[n - room], all = n; n = 0;
            for (int i = 0; i < all; i++) if (id[i] >= oldest) { id[n] = id[i]; v[n] = v[i]; s[n] = s[i]; k[n++] = k[i]; }
        }
        return new SemanticIndex(dim, Arrays.copyOf(id, n), Arrays.copyOf(v, n), Arrays.copyOf(s, n), Arrays.copyOf(k, n));
    }

    /** Truncate (Matryoshka models only; dims 0 keeps all) and L2-normalize. */
    static float[] prepare(float[] v, int dims) {
        if (v == null || v.length < 8) throw new IllegalArgumentException("Invalid embedding.");
        int n = dims > 0 && dims < v.length ? dims : Math.min(v.length, MAX_DIM);
        double norm = 0; for (int i = 0; i < n; i++) { if (!Float.isFinite(v[i])) throw new IllegalArgumentException("Invalid embedding."); norm += (double) v[i] * v[i]; }
        if (norm <= 1e-12) throw new IllegalArgumentException("Empty embedding.");
        float scale = (float) (1.0 / Math.sqrt(norm)); float[] out = new float[n];
        for (int i = 0; i < n; i++) out[i] = v[i] * scale;
        return out;
    }

    /**
     * The notes that are nearest to a question, for Python: [{"id","score","lead"}], best first. The k best of all notes, of the owner's notes and of her key facts,
     * because among thousands of excerpts from web pages the owner's own note would find no place. lead: how far a hit stands out from all other notes, in spreads.
     */
    JSONArray hits(float[] query, int k, float minScore) throws JSONException {
        JSONArray out = new JSONArray(); if (query.length != dim || k < 1) return out;
        float[] scores = scores(query); int[] top = best(scores, 3, -2, -1); double sum = 0, squares = 0; int n = ids.length - top.length;
        for (float s : scores) { sum += s; squares += (double) s * s; }
        for (int i : top) { sum -= scores[i]; squares -= (double) scores[i] * scores[i]; }
        double mean = n > 0 ? sum / n : 0, spread = n > 0 ? Math.sqrt(Math.max(0, squares / n - mean * mean)) : 0;
        java.util.TreeSet<Integer> found = new java.util.TreeSet<>((a, b) -> scores[a] != scores[b] ? Float.compare(scores[b], scores[a]) : a - b);
        for (int kind : new int[]{-1, OWN, FACT}) for (int i : best(scores, k, minScore, kind)) found.add(i);
        for (int i : found) {
            JSONObject hit = new JSONObject().put("id", ids[i]).put("score", Math.round(Math.max(-1, Math.min(1, scores[i])) * 10000) / 10000.0);
            if (ids.length >= LEAD_FROM && spread > 1e-6) hit.put("lead", Math.round((scores[i] - mean) / spread * 100) / 100.0);
            out.put(hit);
        }
        return out;
    }
    private float[] scores(float[] query) {
        float[] out = new float[ids.length];
        for (int i = 0; i < out.length; i++) { short[] v = vectors[i]; float s = 0; for (int j = 0; j < v.length; j++) s += HALF[v[j] & 0xffff] * query[j]; out[i] = s * scale[i]; }
        return out;
    }
    /** The places of the k best scores of one kind (-1: any), best first. */
    private int[] best(float[] scores, int k, float minScore, int kind) {
        int[] best = new int[k]; int count = 0;
        for (int i = 0; i < scores.length; i++) {
            float s = scores[i]; if (s < minScore || kind >= 0 && kinds[i] != kind || count == k && s <= scores[best[k - 1]]) continue;
            int pos = count < k ? count++ : k - 1;
            while (pos > 0 && scores[best[pos - 1]] < s) { best[pos] = best[pos - 1]; pos--; }
            best[pos] = i;
        }
        return Arrays.copyOf(best, count);
    }

    // IEEE 754 half precision, little-endian: the format Python's struct 'e' reads and writes.
    static short toHalf(float f) {
        int bits = Float.floatToIntBits(f), sign = (bits >>> 16) & 0x8000, exp = ((bits >>> 23) & 0xff) - 127 + 15, mant = bits & 0x7fffff;
        if (((bits >>> 23) & 0xff) == 0xff) return (short) (sign | 0x7c00 | (mant != 0 ? 0x200 : 0));
        if (exp >= 31) return (short) (sign | 0x7c00);
        if (exp <= 0) {
            if (exp < -10) return (short) sign;
            mant |= 0x800000; int shift = 14 - exp; int half = mant >> shift;
            if (((mant >> (shift - 1)) & 1) != 0 && (((mant & ((1 << (shift - 1)) - 1)) != 0) || (half & 1) != 0)) half++;
            return (short) (sign | half);
        }
        int half = sign | (exp << 10) | (mant >> 13);
        if ((mant & 0x1000) != 0 && ((mant & 0x2fff) != 0)) half++;   // round half to even
        return (short) half;
    }

    static float fromHalf(short h) {
        int bits = h & 0xffff, sign = (bits & 0x8000) << 16, exp = (bits >>> 10) & 0x1f, mant = bits & 0x3ff;
        if (exp == 0) { if (mant == 0) return Float.intBitsToFloat(sign); float v = mant / 1024f / 16384f; return sign != 0 ? -v : v; }
        if (exp == 31) return Float.intBitsToFloat(sign | 0x7f800000 | (mant << 13));
        return Float.intBitsToFloat(sign | ((exp - 15 + 127) << 23) | (mant << 13));
    }

    /** Every 16-bit number as a float: looking it up is several times faster than taking it apart. */
    private static final float[] HALF = new float[1 << 16];
    static { for (int h = 0; h < HALF.length; h++) HALF[h] = fromHalf((short) h); }

    private static final char[] B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/".toCharArray();
    private static final int[] DEC = new int[128];
    static { Arrays.fill(DEC, -1); for (int i = 0; i < 64; i++) DEC[B64[i]] = i; }

    static String encode(float[] v) {
        byte[] b = new byte[v.length * 2];
        for (int i = 0; i < v.length; i++) { short h = toHalf(v[i]); b[2 * i] = (byte) h; b[2 * i + 1] = (byte) (h >> 8); }
        StringBuilder s = new StringBuilder((b.length + 2) / 3 * 4);
        for (int i = 0; i < b.length; i += 3) {
            int n = (b[i] & 255) << 16 | (i + 1 < b.length ? (b[i + 1] & 255) << 8 : 0) | (i + 2 < b.length ? b[i + 2] & 255 : 0);
            s.append(B64[n >> 18 & 63]).append(B64[n >> 12 & 63]).append(i + 1 < b.length ? B64[n >> 6 & 63] : '=').append(i + 2 < b.length ? B64[n & 63] : '=');
        }
        return s.toString();
    }

    static float[] decode(String s) {
        short[] h = halves(s); float[] v = new float[h.length]; for (int i = 0; i < v.length; i++) v[i] = HALF[h[i] & 0xffff];
        return v;
    }
    /** The numbers of a stored vector as they are. */
    private static short[] halves(String s) {
        if (s == null || s.length() % 4 != 0 || s.isEmpty() || s.length() > (MAX_DIM * 2 + 2) / 3 * 4) throw new IllegalArgumentException("Invalid vector.");
        int pad = s.endsWith("==") ? 2 : s.endsWith("=") ? 1 : 0, len = s.length() / 4 * 3 - pad;
        if (len % 2 != 0) throw new IllegalArgumentException("Invalid vector.");
        byte[] b = new byte[len]; int o = 0;
        for (int i = 0; i < s.length(); i += 4) {
            int n = 0;
            for (int j = 0; j < 4; j++) {
                char c = s.charAt(i + j); int d;
                if (c == '=' && i + 4 == s.length() && j >= 4 - pad) d = 0;
                else if (c >= 128 || (d = DEC[c]) < 0) throw new IllegalArgumentException("Invalid vector.");
                n = n << 6 | d;
            }
            for (int j = 0; j < 3 && o < len; j++) b[o++] = (byte) (n >> (16 - 8 * j));
        }
        short[] v = new short[len / 2];
        for (int i = 0; i < v.length; i++) v[i] = (short) ((b[2 * i] & 255) | (b[2 * i + 1] << 8));
        return v;
    }
}
