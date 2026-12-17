package org.genesis.preview;

import java.util.List;

/** Update 35: picture understanding rules and catalog entries. Run on a computer, no Android needed. */
public final class Update35Test {
    private static int n;
    private static void ok(boolean value, String label) { if (!value) throw new AssertionError(label); n++; System.out.println("PASS " + label); }

    public static void main(String[] args) {
        int[] s = VisionPolicy.fit(4000, 3000, 896);
        ok(s[0] == 896 && s[1] == 672, "a large photo is scaled to the longest side");
        s = VisionPolicy.fit(1080, 2340, 896);
        ok(s[1] == 896 && s[0] == 414, "a tall screenshot keeps its shape");
        s = VisionPolicy.fit(640, 480, 896);
        ok(s[0] == 640 && s[1] == 480, "a small picture is not enlarged");
        s = VisionPolicy.fit(5000, 20, 896);
        ok(s[0] == 896 && s[1] >= 16, "a very thin picture never falls below the smallest size");
        boolean threw = false; try { VisionPolicy.fit(0, 10, 896); } catch (IllegalArgumentException e) { threw = true; }
        ok(threw, "an empty picture is refused");
        ok(VisionPolicy.sample(4000, 3000, 896) == 4 && VisionPolicy.sample(800, 600, 896) == 1 && VisionPolicy.sample(12000, 9000, 896) == 8, "large files are decoded at a reduced size");
        ok(4000 / VisionPolicy.sample(4000, 3000, 896) >= 896, "reduced decoding never goes below the size the model gets");
        ok(VisionPolicy.imageTokens(7600) == 576 && VisionPolicy.imageTokens(5600) == 400 && VisionPolicy.imageTokens(3500) == 256, "picture detail follows the phone's memory");
        byte[] rgb = VisionPolicy.rgb(new int[] {0xFFFF0000, 0xFF00FF00, 0xFF0000FF, 0x00000000, 0x80000000});
        ok(rgb.length == 15 && (rgb[0] & 255) == 255 && rgb[1] == 0 && rgb[2] == 0 && (rgb[4] & 255) == 255 && (rgb[8] & 255) == 255, "colours are converted in the right order");
        ok((rgb[9] & 255) == 255 && (rgb[10] & 255) == 255 && (rgb[11] & 255) == 255 && Math.abs((rgb[12] & 255) - 127) <= 1, "transparent pixels become white");
        ok(VisionPolicy.question("", true, true).startsWith("Beschreibe") && VisionPolicy.question("", true, false).startsWith("Describe") && VisionPolicy.question(null, false, true).startsWith("Describe"),
            "the default question follows the language the model can answer in");
        ok(VisionPolicy.question("Was steht da?", true, true).equals("Was steht da?\nAntworte auf Deutsch.") && VisionPolicy.question("What is this?", false, true).equals("What is this?"), "the owner's question is kept");
        ok(VisionPolicy.question("x".repeat(5000), false, true).length() == 1500, "an overlong question is shortened");
        ok(VisionPolicy.chatLine("", true).equals("🖼 Was ist auf diesem Bild?") && VisionPolicy.chatLine(" Wer ist das? ", true).equals("🖼 Wer ist das?") && VisionPolicy.chatLine("x".repeat(3000), false).length() <= 2000,
            "the chat shows a picture question within the chat's length limit");
        ok(VisionPolicy.clean(" A cat.<end_of_utterance> ").equals("A cat.") && VisionPolicy.clean("Ein Hund<|im_end|>").equals("Ein Hund") && VisionPolicy.clean(null).isEmpty(), "leftover model markers are removed");
        ok(VisionPolicy.worthLooking(800, 600) && !VisionPolicy.worthLooking(100, 600) && !VisionPolicy.worthLooking(800, 20) && !VisionPolicy.worthLooking(20000, 500), "tiny and absurd pictures are skipped");
        ok(VisionPolicy.PAGE_PICTURES == 3 && VisionPolicy.MAX_SIDE == 896 && VisionPolicy.SECONDS >= 300, "limits are the documented ones");

        ImageCatalog.validate();
        List<ImageCatalog.Pack> eyes = ImageCatalog.eyes();
        ok(eyes.size() == 2 && eyes.get(0).id.equals("eyes-sharp") && eyes.get(1).id.equals("eyes-quick"), "two vision packs, the better one first");
        for (ImageCatalog.Pack p : eyes) {
            ok(p.vision() && p.modes.isEmpty() && p.file(ImageCatalog.VISION) != null && p.file(ImageCatalog.PROJECTOR) != null && p.files.size() == 2, "vision pack is complete: " + p.id);
            ok(p.file(ImageCatalog.VISION).localName.endsWith(".gguf") && p.file(ImageCatalog.PROJECTOR).localName.endsWith(".gguf") && p.license.equals("Apache-2.0"), "vision pack files and licence: " + p.id);
            ok(p.file(ImageCatalog.VISION).url().toString().startsWith("https://huggingface.co/") && p.file(ImageCatalog.VISION).url().toString().contains("/resolve/" + p.file(ImageCatalog.VISION).revision + "/"), "pinned download address: " + p.id);
        }
        ok(eyes.get(0).german() && !eyes.get(1).german(), "only the larger model answers in German");
        ok(eyes.get(0).totalBytes() == 1107409952L + 445053216L && eyes.get(1).totalBytes() == 436808704L + 108785184L, "sizes are the measured ones");
        for (ImageCatalog.Pack p : ImageCatalog.generators()) ok(!p.vision(), "picture creation does not offer a vision pack: " + p.id);
        ok(ImageCatalog.recommended(8000) != null && !ImageCatalog.recommended(8000).vision() && ImageCatalog.find("upscaler-x2") != null && !ImageCatalog.find("upscaler-x2").vision(), "existing packs are unchanged");

        ok(ScreenPolicy.pictureDue(1000, 0) && !ScreenPolicy.pictureDue(100000, 1) && ScreenPolicy.pictureDue(200000, 1000), "screen pictures keep a three-minute gap");
        ok(ScreenPolicy.PICTURE_GAP_MS >= 180000 && ScreenPolicy.PICTURE_SIDE <= VisionPolicy.MAX_SIDE, "screen pictures are rare and small");
        System.out.println(n + " Update 35 checks passed");
    }
}
