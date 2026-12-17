package org.genesis.preview;

import java.util.Arrays;

/**
 * Semantic memory scoring (Update 30). Vectors are computed on the phone by the owner's local
 * embedding model, stored sealed in the vault by Python, and scored here because plain Python is
 * too slow for thousands of dot products. Pure Java (no Android classes) so host tests can run it.
 */
final class SemanticIndex {
    static final int MAX_DIM = 4096, MAX_ITEMS = 2000;
    final int dim; final int[] ids; final float[][] vectors;

    SemanticIndex(int dim, int[] ids, float[][] vectors) {
        if (dim < 8 || dim > MAX_DIM || ids.length != vectors.length || ids.length > MAX_ITEMS) throw new IllegalArgumentException("Invalid semantic index.");
        for (float[] v : vectors) if (v.length != dim) throw new IllegalArgumentException("Mixed vector sizes.");
        this.dim = dim; this.ids = ids; this.vectors = vectors;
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

    /** Best matches first: {id, score*10000} pairs, only scores >= minScore, at most k. */
    int[][] top(float[] query, int k, float minScore) {
        if (query.length != dim || k < 1) return new int[0][];
        int[] bestId = new int[k]; float[] best = new float[k]; int count = 0;
        for (int i = 0; i < ids.length; i++) {
            float[] v = vectors[i]; float s = 0; for (int j = 0; j < dim; j++) s += v[j] * query[j];
            if (s < minScore || (count == k && s <= best[k - 1])) continue;
            int pos = count < k ? count++ : k - 1;
            while (pos > 0 && best[pos - 1] < s) { best[pos] = best[pos - 1]; bestId[pos] = bestId[pos - 1]; pos--; }
            best[pos] = s; bestId[pos] = ids[i];
        }
        int[][] out = new int[count][];
        for (int i = 0; i < count; i++) out[i] = new int[]{bestId[i], Math.round(best[i] * 10000)};
        return out;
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
        float[] v = new float[len / 2];
        for (int i = 0; i < v.length; i++) v[i] = fromHalf((short) ((b[2 * i] & 255) | (b[2 * i + 1] << 8)));
        return v;
    }
}
