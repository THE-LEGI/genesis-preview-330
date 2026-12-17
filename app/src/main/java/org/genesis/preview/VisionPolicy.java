package org.genesis.preview;

/** Rules for picture understanding (Update 35). Pure Java so host tests can check it. */
final class VisionPolicy {
    private VisionPolicy() {}

    /** Longest side handed to the model. Larger pictures are scaled down first: more detail costs much more time. */
    static final int MAX_SIDE = 896;
    static final int MAX_FILE_BYTES = 24 * 1024 * 1024;
    static final int SECONDS = 600;
    /** Pictures of a web page that are looked at when a link is read, and the smallest side worth looking at. */
    static final int PAGE_PICTURES = 3, MIN_SIDE = 160;

    /** Width and height after scaling so the longer side is at most {@code maxSide}; never below 16. */
    static int[] fit(int width, int height, int maxSide) {
        if (width <= 0 || height <= 0) throw new IllegalArgumentException("Empty picture.");
        int longer = Math.max(width, height);
        if (longer <= maxSide) return new int[] {Math.max(16, width), Math.max(16, height)};
        double scale = maxSide / (double) longer;
        return new int[] {Math.max(16, (int) Math.round(width * scale)), Math.max(16, (int) Math.round(height * scale))};
    }

    /** Power-of-two reduction for decoding a large file without loading it at full size. */
    static int sample(int width, int height, int maxSide) {
        int sample = 1;
        while (Math.max(width, height) / (sample * 2) >= maxSide) sample *= 2;
        return sample;
    }

    /** Picture detail by phone memory: more picture tokens read small text better but take longer. */
    static int imageTokens(long totalRamMb) { return totalRamMb >= 7000 ? 576 : totalRamMb >= 5000 ? 400 : 256; }

    static int answerTokens(boolean brief) { return brief ? 160 : 320; }

    /** Opaque RGB bytes from Android's ARGB pixels; transparent pixels become white. */
    static byte[] rgb(int[] argb) {
        byte[] out = new byte[argb.length * 3];
        for (int i = 0, o = 0; i < argb.length; i++) {
            int p = argb[i], a = p >>> 24, r = (p >> 16) & 255, g = (p >> 8) & 255, b = p & 255;
            if (a < 255) { r = (r * a + 255 * (255 - a)) / 255; g = (g * a + 255 * (255 - a)) / 255; b = (b * a + 255 * (255 - a)) / 255; }
            out[o++] = (byte) r; out[o++] = (byte) g; out[o++] = (byte) b;
        }
        return out;
    }

    /** The owner's question, or a default one, with the answer language added when the model can follow it. */
    static String question(String asked, boolean german, boolean modelSpeaksGerman) {
        String q = asked == null ? "" : asked.trim();
        if (q.length() > 1500) q = q.substring(0, 1500);
        boolean answerGerman = german && modelSpeaksGerman;
        if (q.isEmpty()) q = answerGerman ? "Beschreibe dieses Bild genau. Gib lesbaren Text wörtlich wieder." : "Describe this picture in detail. Quote any text you can read.";
        else if (answerGerman) q += "\nAntworte auf Deutsch.";
        return q;
    }

    /** Question used for pictures of a web page and of the screen: short, factual, in English for the memory. */
    static String noteQuestion() { return "Describe this picture in two or three sentences. Quote any important text you can read."; }

    static boolean worthLooking(int width, int height) { return width >= MIN_SIDE && height >= MIN_SIDE && Math.max(width, height) <= 12000; }

    /** How the chat shows a picture question. */
    static String chatLine(String asked, boolean german) {
        String q = asked == null ? "" : asked.trim();
        if (q.length() > 1900) q = q.substring(0, 1900);
        return "🖼 " + (q.isEmpty() ? (german ? "Was ist auf diesem Bild?" : "What is in this picture?") : q);
    }

    /** Removes stray template tokens some models append. */
    static String clean(String answer) {
        String a = answer == null ? "" : answer;
        for (String t : new String[] {"<end_of_utterance>", "<|im_end|>", "<|endoftext|>"}) a = a.replace(t, "");
        return a.trim();
    }
}
