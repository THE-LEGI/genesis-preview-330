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
        int voices = 18, per = VoiceMix.VOICE_BYTES / 4;
        java.nio.ByteBuffer file = java.nio.ByteBuffer.allocate(voices * VoiceMix.VOICE_BYTES).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        for (int v = 0; v < voices; v++) for (int i = 0; i < per; i++) file.putFloat(v);
        Files.write(src.toPath(), file.array());
        VoiceMix.write(src, dst, 10);
        java.nio.FloatBuffer got = java.nio.ByteBuffer.wrap(Files.readAllBytes(dst.toPath())).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer();
        ok(dst.length() == src.length() && got.get(2 * per) == 2f && got.get(9 * per + 200) == 9f, "the other voices stay as they are");
        int neutral = 10 + VoiceMood.step(0f), bright = 10 + VoiceMood.step(1f), calm = 10 + VoiceMood.step(-0.4f);
        ok(got.get(neutral * per) == 2f && got.get(neutral * per + 127) == 2f && Math.abs(got.get(neutral * per + 128) - 9f) < 1e-4, "her voice has Bella's sound and Sarah's way of speaking");
        ok(got.get(bright * per) == 2f && Math.abs(got.get(bright * per + 255) - 10.5f) < 1e-4, "the bright step keeps Bella's sound and moves the melody away from the flat voice");
        ok(Math.abs(got.get(calm * per + 128) - 8.6f) < 1e-4 && Math.abs(got.get(calm * per) - (2f + 4f * 0.4f / 3f)) < 1e-4, "the calm step leans to the low voice and is a little softer");
        ok(bright == 17 && calm == 10 && VoiceMood.STEPS == 8, "the ladder has eight steps in the places 10 to 17");
        boolean refused = false; try { VoiceMix.write(src, dst, 11); } catch (java.io.IOException e) { refused = true; }
        ok(refused, "a ladder that does not fit into the file is refused");
        String sorry = "Sorry, I could not open the last website because it asked me to sign in.", news = "But here is the good news, your report is finished and it looks great!", plain = "The largest picture is in the folder with the other downloads.";
        float eSorry = VoiceMood.energy(sorry, 3, false, false), eNews = VoiceMood.energy(news, 4, false, false), ePlain = VoiceMood.energy(plain, 1, false, false);
        ok(eSorry < -0.2f && eNews > 0.6f && ePlain > eSorry && ePlain < eNews, "a sorry is spoken low, good news bright, a plain sentence in between");
        ok(VoiceMood.tempo(sorry, 3) < VoiceMood.tempo(news, 4), "a sorry is slower than good news");
        ok(VoiceMood.energy(plain, 1, false, false) == ePlain && VoiceMood.energy(plain, 2, false, false) != ePlain, "the same sentence in the same place always sounds the same; in another place it differs a little");
        ok(VoiceMood.energy("Great, thanks!", 0, true, true) <= 0f, "very short sentences are never pushed higher");
        boolean inside = true;
        for (int i = 0; i < 200; i++) { String t = "Sentence number " + i + (i % 3 == 0 ? "!" : i % 3 == 1 ? "?" : "."); float e = VoiceMood.energy(t, i, i % 5 == 0, i % 7 == 0), k = VoiceMood.tempo(t, i); inside &= e >= VoiceMood.MIN && e <= VoiceMood.MAX && k >= 0.82f && k <= 1.14f; }
        ok(inside, "energy and tempo stay inside their limits");
        ok(VoiceMood.pitch(0.5f) == 1f && VoiceMood.pitch(-0.4f) < 0.95f && VoiceMood.pitch(-0.4f) > 0.93f && VoiceMood.pitch(-3f) == VoiceMood.pitch(-0.4f), "only calm moments are played lower, at most one semitone");
        float[] tone = new float[2400]; for (int i = 0; i < tone.length; i++) tone[i] = (float) Math.sin(i * 0.05);
        float[] low = VoicePlan.repitch(tone, 0.944f);
        ok(VoicePlan.repitch(tone, 1f) == tone && Math.abs(low.length - 2400 / 0.944f) < 2 && Math.abs(low[1000] - (float) Math.sin(1000 * 0.944 * 0.05)) < 0.01f, "lowering the pitch stretches the sound by the same amount");
        ok(VoicePlan.joins(60, 40, 300, true) && !VoicePlan.joins(60, 60, 300, true) && VoicePlan.joins(120, 100, 300, false) && !VoicePlan.joins(60, 40, 800, false), "sentences share a breath only when they are close together and short enough");
        List<SpeechText.Segment> talk = new java.util.ArrayList<>();
        talk.add(new SpeechText.Segment("Good morning, I checked your list and two of the five things are done already.", 350));
        talk.add(new SpeechText.Segment(sorry, 350)); talk.add(new SpeechText.Segment("That is a rule I keep and it protects your accounts.", 800)); talk.add(new SpeechText.Segment(news, 350)); talk.add(new SpeechText.Segment("Okay.", 0));
        List<VoicePlan.Part> breaths = VoicePlan.of(p, talk);
        int said = 0; float lowest = 9, highest = -9; boolean sane = true;
        for (VoicePlan.Part part : breaths) { said += part.sentences; lowest = Math.min(lowest, part.energy); highest = Math.max(highest, part.energy); sane &= !part.sounds.isEmpty() && part.tempo >= 0.82f && part.tempo <= 1.14f; }
        ok(said == talk.size() && sane && breaths.size() >= 3 && breaths.size() < talk.size(), "every sentence is spoken once; the short last one shares a breath");
        ok(lowest < -0.1f && highest > 0.6f, "the breaths of one answer differ in mood");
        src.delete(); dst.delete();
        System.out.println("PhonemizerTest: " + n + " checks passed");
    }
    /** The file list of the voice without Android classes: read from the source text. */
    static final class VoicePackFacts {
        static boolean check() throws Exception {
            String s = new String(Files.readAllBytes(Paths.get("app/src/main/java/org/genesis/preview/VoicePack.java")), "UTF-8");
            return s.contains("325560556L, 28200960L") && s.contains("b40f62b166ac8164b0627ef48a0b358eda0985e272fb03ef5252e7206305da11") && s.contains("1c5a5b983d3d50d8586d437a51f3faa2da7919ce76a013c081e65671a3447c29")
                && s.contains("/resolve/f7b96bb6bef5c5da4d3aa4f4e0498fbbf62dc78b/") && s.contains("MIX_SLOT = 10") && s.contains("MIXED = \"voices-gen47-ladder.bin\"") && s.contains("DEFAULT_VOICE = MIX_SLOT");
        }
    }
}
