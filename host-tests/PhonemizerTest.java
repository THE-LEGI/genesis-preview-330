package org.genesis.preview;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/** Update 47: English text to the sounds of the natural voice (word list, small words, endings, unknown words). */
public final class PhonemizerTest {
    static int n;
    static void ok(boolean value, String label) { if (!value) throw new AssertionError(label); n++; System.out.println("PASS " + label); }
    static Phonemizer p;
    static void same(String text, String sounds) {
        String got = p.sounds(text);
        if (!got.equals(sounds)) throw new AssertionError(text + " -> " + got + " (expected " + sounds + ")");
        n++; System.out.println("PASS " + text);
    }
    public static void main(String[] x) throws Exception {
        p = new Phonemizer(Files.readAllBytes(Paths.get(x.length > 0 ? x[0] : "app/src/main/assets/voice/lexicon.tsv")));
        ok(p.size() > 180000, "the word list is complete");
        same("Good morning.", "ɡˈʊd mˈɔɹnɪŋ.");
        same("A cat sat on the mat, and the apple fell to the ground.", "ɐ kˈæt sˈæt ˌɔn ðə mˈæt, ænd ði ˈæpᵊl fˈɛl tə ðə ɡɹˈWnd.");
        same("What do you want to listen to?", "wˌʌt dˈu ju wˈɑnt tə lˈɪsᵊn tu?");
        same("I want to record a record.", "ˌI wˈɑnt tə ɹəkˈɔɹd ɐ ɹˈɛkəɹd.");
        same("I have read the book you want to read.", "ˌI hæv ɹˈɛd ðə bˈʊk ju wˈɑnt tə ɹˈid.");
        same("She used to live here.", "ʃˌi jˈust tə lˈɪv hˈɪɹ.");
        same("Plan A is better than plan B.", "plˈæn ˈA ɪz bˈɛTəɹ ðən plˈæn bˈi.");
        same("I don't think it's Julian's USB cable.", "ˌI dˈOnt θˈɪŋk ɪts ʤˈuljənz jˌuˌɛsbˈi kˈAbᵊl.");
        same("GENESIS and Genesis and genesis.", "ʤˈɛnəsɪs ænd ʤˈɛnəsɪs ænd ʤˈɛnəsɪs.");
        same("The users' phones.", "ðə jˈuzəɹz fˈOnz.");
        same("WhatsApp and YouTube are open.", "wˌʌtsˈæp ænd jˈutˌub ɑɹ ˈOpᵊn.");
        same("You should've asked.", "jˌu ʃˌʊdəv ˈæskt.");
        ok(p.sounds("The A54 has 8 GB.").contains("fˈɪfti fˈɔɹ") && p.sounds("It is 5G.").contains("fˈIv ʤˈi"), "numbers that are left in a word are spoken");
        ok(p.sounds("Naïve café").startsWith("nɑˈiv kæfˈA"), "accents on letters do not make a word unknown");
        String odd = p.sounds("The Zorblaxian gizmo.");
        ok(p.guessed.contains("Zorblaxian") && odd.startsWith("ðə z") && odd.endsWith("ɡˈɪzmO."), "a word nobody listed is still spoken, and noted as guessed");
        ok(p.sounds("").isEmpty() && p.sounds(null).isEmpty() && p.sounds("😀 ###").isEmpty(), "nothing to say gives nothing");
        String all = p.sounds("Wait — really?! Yes… no; maybe: (ok) \"fine\" 100% & more @ home + extras.");
        for (int i = 0; i < all.length(); i++) ok(";:,.!?—… AIOQWYaiuæɑɒɔəɛɜɪʊʌᵻbdfhjklmnpstvwzðŋɡɹʃʒʤʧθˈˌᵊɐT".indexOf(all.charAt(i)) >= 0, "only signs the voice knows: " + all.charAt(i));
        ok(all.contains("pəɹsˈɛnt") && all.contains("ænd") && all.contains("plˈʌs"), "percent, and, plus are spoken as words");
        ok(Phonemizer.applyStress("həlO", 0.5).equals("hˌəlO") && Phonemizer.applyStress("həlˈO", -1.0).equals("həlˌO") && Phonemizer.applyStress("həlˈO", -2.0).equals("həlO") && Phonemizer.applyStress("həlˈO", null).equals("həlˈO"), "stress marks follow the rules");
        ok(Phonemizer.spellOut("blorf").equals("blˈɔɹf") && Phonemizer.spellOut("") .isEmpty(), "letter rules for unknown words");
        StringBuilder longText = new StringBuilder();
        for (int i = 0; i < 60; i++) longText.append("this is a long sentence, ");
        List<String> parts = Phonemizer.pieces(p.sounds(longText.toString()), 400);
        boolean fit = parts.size() > 1;
        for (String part : parts) fit &= part.length() <= 400 && !part.isEmpty();
        ok(fit, "a very long sentence is cut into parts the voice can take");
        ok(Phonemizer.pieces("abc", 400).size() == 1 && Phonemizer.pieces("", 400).isEmpty(), "short text stays whole");
        ok(VoicePackFacts.check(), "voice file list is consistent");
        java.io.File src = java.io.File.createTempFile("voices", ".bin"), dst = java.io.File.createTempFile("mixed", ".bin");
        java.nio.ByteBuffer three = java.nio.ByteBuffer.allocate(3 * VoiceMix.VOICE_BYTES).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        for (int v = 0; v < 3; v++) for (int i = 0; i < VoiceMix.VOICE_BYTES / 4; i++) three.putFloat(v == 0 ? 1f : v == 1 ? 3f : 9f);
        Files.write(src.toPath(), three.array());
        VoiceMix.write(src, dst, new int[]{0, 1}, new float[]{0.75f, 0.25f}, 2);
        java.nio.ByteBuffer got = java.nio.ByteBuffer.wrap(Files.readAllBytes(dst.toPath())).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        ok(dst.length() == src.length() && got.getFloat(0) == 1f && got.getFloat(VoiceMix.VOICE_BYTES) == 3f && got.getFloat(2 * VoiceMix.VOICE_BYTES) == 1.5f && got.getFloat(3 * VoiceMix.VOICE_BYTES - 4) == 1.5f, "her own voice is three quarters of one voice and one quarter of another; the other voices stay as they are");
        boolean refused = false; try { VoiceMix.write(src, dst, new int[]{0, 7}, new float[]{0.75f, 0.25f}, 2); } catch (java.io.IOException e) { refused = true; }
        boolean uneven = false; try { VoiceMix.write(src, dst, new int[]{0, 1}, new float[]{0.75f, 0.5f}, 2); } catch (java.io.IOException e) { uneven = true; }
        ok(uneven, "shares that do not add up to one are refused");
        ok(refused, "a voice that is not in the file is refused");
        src.delete(); dst.delete();
        System.out.println("PhonemizerTest: " + n + " checks passed");
    }
    /** The file list of the voice without Android classes: read from the source text. */
    static final class VoicePackFacts {
        static boolean check() throws Exception {
            String s = new String(Files.readAllBytes(Paths.get("app/src/main/java/org/genesis/preview/VoicePack.java")), "UTF-8");
            return s.contains("325560556L, 28200960L") && s.contains("b40f62b166ac8164b0627ef48a0b358eda0985e272fb03ef5252e7206305da11") && s.contains("1c5a5b983d3d50d8586d437a51f3faa2da7919ce76a013c081e65671a3447c29")
                && s.contains("/resolve/f7b96bb6bef5c5da4d3aa4f4e0498fbbf62dc78b/") && s.contains("MIX_VOICES = {2, 9, 8}") && s.contains("MIX_SHARES = {0.45f, 0.45f, 0.10f}") && s.contains("DEFAULT_VOICE = MIX_SLOT");
        }
    }
}
