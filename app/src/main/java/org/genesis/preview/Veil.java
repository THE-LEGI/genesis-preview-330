package org.genesis.preview;

import java.nio.charset.StandardCharsets;

/**
 * Keeps word lists and prompt fragments out of plain sight in the source. This is not secrecy: the app has to
 * read them, so anyone who wants to can decode them. Use {@code python3 scripts/veil.py} to read or write values.
 * Pure Java so host tests can use it.
 */
final class Veil {
    private Veil() {}

    private static final byte[] KEY = {0x47, 0x45, 0x4e, 0x45, 0x53, 0x49, 0x53, 0x2d, 0x76, 0x65, 0x69, 0x6c, 0x2d, 0x33, 0x34};

    static String text(String hex) {
        int n = hex.length() / 2;
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++)
            out[i] = (byte) (((Character.digit(hex.charAt(2 * i), 16) << 4) | Character.digit(hex.charAt(2 * i + 1), 16)) ^ KEY[i % KEY.length]);
        return new String(out, StandardCharsets.UTF_8);
    }

    /** One entry per line. */
    static String[] list(String hex) { return text(hex).split("\n"); }
}
