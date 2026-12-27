package org.genesis.preview;

import java.util.List;
import java.util.Map;

public final class SpeechTextTest {
    private static int n;
    private static void check(boolean ok, String label) { if (!ok) throw new AssertionError(label); n++; System.out.println("PASS " + label); }
    private static void eq(String got, String want, String label) { if (!got.equals(want)) throw new AssertionError(label + "\n got:  " + got + "\n want: " + want); n++; System.out.println("PASS " + label); }
    private static String en(String s) { return SpeechText.clean(s, "en", null); }
    /** Pauses vary by up to ±12% on purpose. */
    private static boolean near(int actual, double expected) { return Math.abs(actual - expected) <= expected * 0.12 + 1; }

    public static void main(String[] args) {
        // numbers
        eq(SpeechText.words(0), "zero", "zero");
        eq(SpeechText.words(42), "forty-two", "tens");
        eq(SpeechText.words(105), "one hundred five", "hundreds");
        eq(SpeechText.words(1234567), "one million two hundred thirty-four thousand five hundred sixty-seven", "millions");
        eq(SpeechText.ordinal(1), "first", "ordinal first");
        eq(SpeechText.ordinal(22), "twenty-second", "ordinal compound");
        eq(SpeechText.ordinal(40), "fortieth", "ordinal tens");
        eq(SpeechText.ordinal(12), "twelfth", "ordinal twelfth");
        eq(SpeechText.year(1984), "nineteen eighty-four", "year");
        eq(SpeechText.year(2005), "two thousand five", "year 2000s");
        eq(SpeechText.year(2026), "twenty twenty-six", "year 2020s");
        eq(SpeechText.year(1905), "nineteen oh five", "year oh");
        eq(SpeechText.year(1900), "nineteen hundred", "year hundred");
        eq(en("I have 3 cats."), "I have three cats.", "plain number");
        eq(en("It costs $12.50 today."), "It costs twelve dollars and fifty cents today.", "dollars and cents");
        eq(en("Only $1."), "Only one dollar.", "singular dollar");
        eq(en("That is 5€ or 5 €."), "That is five euros or five euros.", "euro after number");
        eq(en("Meet at 14:30."), "Meet at fourteen thirty.", "24 hour time");
        eq(en("Meet at 9:05 pm."), "Meet at nine oh five PM.", "pm time");
        eq(en("Back at 10:00."), "Back at ten o'clock.", "o'clock");
        eq(en("Born in 1984."), "Born in nineteen eighty-four.", "year in text");
        eq(en("The 1990s were loud."), "The nineteen nineties were loud.", "decade");
        eq(en("Pi is 3.14."), "Pi is three point one four.", "decimal");
        eq(en("About 1,500 people."), "About one thousand five hundred people.", "thousands separator");
        eq(en("It is 21st century."), "It is twenty-first century.", "ordinal suffix");
        eq(en("It is 25°C outside."), "It is twenty-five degrees Celsius outside.", "celsius");
        eq(en("Battery at 80%."), "Battery at eighty percent.", "percent");
        eq(en("Drive 1 km then 3 km."), "Drive one kilometer then three kilometers.", "units singular and plural");
        eq(en("You need 8 GB of RAM."), "You need eight gigabytes of RAM.", "gigabytes, short acronym kept");
        eq(en("Pages 3-5."), "Pages three to five.", "number range");
        eq(en("It was -5 degrees."), "It was minus five degrees.", "negative");
        eq(en("Call 0123456789012345."), "Call zero one two three four five six seven eight nine zero one two three four five.", "long digit string");
        // abbreviations and symbols
        eq(en("Fruit, e.g. apples."), "Fruit, for example apples.", "e.g.");
        eq(en("Cats vs. dogs."), "Cats versus dogs.", "vs.");
        eq(en("Bread, milk, etc."), "Bread, milk, and so on.", "etc. at sentence end keeps one full stop");
        eq(en("Ask Dr. Smith."), "Ask Doctor Smith.", "doctor");
        eq(en("Salt & pepper."), "Salt and pepper.", "ampersand");
        eq(en("Input -> output."), "Input to output.", "arrow");
        eq(en("Yes/no."), "Yes or no.", "slash between words");
        eq(en("Issue #42."), "Issue number forty-two.", "hash number");
        // markup, links, emojis
        eq(en("**Bold** and *italic* and `code`."), "Bold and italic and code.", "emphasis and inline code");
        eq(en("# Title\nText."), "Title.\nText.", "heading becomes its own sentence");
        eq(en("- one\n- two"), "one.\ntwo.", "bullets become sentences");
        eq(en("See [the docs](https://example.com/x) now."), "See the docs now.", "markdown link text kept");
        eq(en("Visit https://example.com/a?b=1 today."), "Visit a link today.", "bare URL not spelled out");
        eq(en("Great job 🎉👍!"), "Great job!", "emojis not read");
        eq(en("Hello ❤️ there."), "Hello there.", "emoji with variation selector");
        eq(en("Text\n```\nprint(1)\n```\nMore."), "Text\n\nThe code is shown in the chat.\n\nMore.", "code block summarised as its own paragraph");
        eq(en("| a | b |\n|---|---|\n| 1 | 2 |"), "a, b.\none, two.", "table rows read as lists");
        eq(en("snake_case_name"), "snake case name", "underscores become spaces");
        eq(en("I am GENESIS."), "I am Genesis.", "capital word read as word");
        eq(en("Use HTTPS and JSON."), "Use HTTPS and JSON.", "acronyms stay spelled");
        // German: markup cleaned, numbers left to the German engine
        eq(SpeechText.clean("**Hallo** 🎉 es kostet 5 €.", "de", null), "Hallo es kostet 5 €.", "german cleaned, numbers untouched");
        eq(SpeechText.clean("Siehe https://x.de bitte.", "de", null), "Siehe ein Link bitte.", "german link");
        // dictionary
        Map<String, String> d = SpeechText.dictionary("GENESIS = Jeh-neh-sis\nNEXUS=Nexus\nbad\n=x\nok = <script>\n" + "x".repeat(70) + "=y");
        check(d.size() == 2, "dictionary keeps only valid entries");
        eq(SpeechText.clean("Hi, I am GENESIS.", "en", d), "Hi, I am Jeh-neh-sis.", "owner pronunciation wins");
        eq(SpeechText.clean("genesis", "en", d), "Jeh-neh-sis", "dictionary is case-insensitive");
        eq(SpeechText.clean("Genesisfan", "en", d), "Genesisfan", "dictionary matches whole words only");
        StringBuilder many = new StringBuilder(); for (int i = 0; i < 150; i++) many.append("w").append(i).append("=v\n");
        check(SpeechText.dictionary(many.toString()).size() == SpeechText.MAX_DICTIONARY, "dictionary size limited");
        // segments and pauses
        List<SpeechText.Segment> s = SpeechText.segments("Hello there. How are you? Fine!", "en", null, 100, 500);
        check(s.size() == 3, "one segment per sentence");
        eq(s.get(0).text, "Hello there.", "first sentence alone for a fast start");
        check(near(s.get(0).pauseMs, SpeechText.PAUSE_SENTENCE), "full stop pause");
        check(near(s.get(1).pauseMs, SpeechText.PAUSE_QUESTION), "question pause");
        check(s.get(2).pauseMs == 0, "no pause after the end");
        s = SpeechText.segments("First paragraph.\n\nSecond paragraph.", "en", null, 100, 500);
        check(near(s.get(0).pauseMs, SpeechText.PAUSE_PARAGRAPH), "paragraph pause");
        s = SpeechText.segments("Short\nNext line", "en", null, 100, 500);
        check(near(s.get(0).pauseMs, SpeechText.PAUSE_LINE), "line pause");
        String longSentence = "This sentence has many words so that the speaker needs to take a short breath before saying all of it clearly.";
        s = SpeechText.segments("Okay. " + longSentence, "en", null, 100, 500);
        check(near(s.get(0).pauseMs, SpeechText.PAUSE_SENTENCE + SpeechText.BREATH_MS), "breath before a long sentence");
        s = SpeechText.segments("One. Two.", "en", null, 50, 500);
        check(near(s.get(0).pauseMs, SpeechText.PAUSE_SENTENCE / 2.0), "pause scale applies");
        s = SpeechText.segments("One. Two.", "en", null, 999, 500);
        check(near(s.get(0).pauseMs, SpeechText.PAUSE_SENTENCE * 1.5), "pause scale is bounded");
        StringBuilder big = new StringBuilder(); for (int i = 0; i < 60; i++) big.append("word").append(i).append(i % 7 == 6 ? ", " : " ");
        s = SpeechText.segments(big.toString().trim() + ".", "en", null, 100, 120);
        check(s.size() > 1, "over-long sentence split");
        for (SpeechText.Segment g : s) check(g.text.length() <= 120, "segment within engine limit: " + g.text.length());
        check(near(s.get(0).pauseMs, SpeechText.PAUSE_COMMA), "split uses a short comma pause");
        s = SpeechText.segments("Version 2.5 is out. Mr. Smith agrees.", "en", null, 100, 500);
        check(s.size() == 2, "decimals and titles do not end sentences");
        s = SpeechText.segments("Wait... then go.", "en", null, 100, 500);
        check(near(s.get(0).pauseMs, SpeechText.PAUSE_ELLIPSIS), "ellipsis pause");
        boolean threw = false; try { SpeechText.segments("🎉👍", "en", null, 100, 500); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "emoji-only answer is not spoken");
        threw = false; try { SpeechText.segments("x".repeat(VoicePolicy.MAX_TEXT + 1), "en", null, 100, 500); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "oversized text refused");
        threw = false; try { SpeechText.segments(null, "en", null, 100, 500); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "null refused");
        String surrogate = "a".repeat(119) + "😀" + "b".repeat(50);
        s = SpeechText.segments(surrogate, "en", null, 100, 120);
        for (SpeechText.Segment g : s) check(g.text.length() <= 120, "no split inside a character");
        s = SpeechText.segments("Sure. This is the explanation you asked for today. Does that help you now?", "en", null, 100, 500);
        check(s.get(0).ratePercent == 104, "short reply slightly quicker");
        check(s.get(1).ratePercent == 100, "ordinary sentence at the chosen speed");
        check(s.get(2).ratePercent == 96, "closing sentence slightly slower");
        for (SpeechText.Segment g : s) check(g.ratePercent >= 96 && g.ratePercent <= 104, "tempo variation stays within 4%");
        s = SpeechText.segments(big.toString().trim() + ".", "en", null, 100, 120);
        check(s.get(0).ratePercent == 100, "split parts of one sentence keep one tempo");
        // dynamic delivery
        check(SpeechText.tone("Great news, you passed! Congratulations!") == SpeechText.Tone.BRIGHT, "happy answer is lively");
        check(SpeechText.tone("I'm sorry, that is difficult.") == SpeechText.Tone.GENTLE, "sad answer is gentle");
        check(SpeechText.tone("The train leaves at noon.") == SpeechText.Tone.WARM, "neutral answer is warm");
        check(SpeechText.tone("Great, but be careful.") == SpeechText.Tone.GENTLE, "caution wins over excitement");
        String plainTwo = "The first sentence is here. The second sentence follows now.";
        List<SpeechText.Segment> warm = SpeechText.segments(plainTwo, "en", null, 100, 500);
        List<SpeechText.Segment> gentle = SpeechText.segments("I'm sorry. " + plainTwo, "en", null, 100, 500);
        List<SpeechText.Segment> bright = SpeechText.segments("Great! Awesome! " + plainTwo, "en", null, 100, 500);
        check(gentle.get(gentle.size() - 2).pauseMs > warm.get(0).pauseMs, "gentle answers pause longer");
        check(gentle.get(gentle.size() - 2).ratePercent < warm.get(0).ratePercent, "gentle answers speak slower");
        check(bright.get(bright.size() - 2).ratePercent > warm.get(0).ratePercent, "lively answers speak faster");
        check(bright.get(bright.size() - 2).pauseMs < gentle.get(gentle.size() - 2).pauseMs, "lively answers pause shorter");
        for (List<SpeechText.Segment> l : List.of(warm, gentle, bright)) for (SpeechText.Segment g : l) check(g.ratePercent >= 94 && g.ratePercent <= 106, "tempo stays within 6%");
        check(SpeechText.jitter("Hello.", 3) == SpeechText.jitter("Hello.", 3), "variation is repeatable");
        boolean varied = false; for (int i = 0; i < 20; i++) { int j = SpeechText.jitter("Sentence " + i + ".", i); check(j >= -12 && j <= 12, "variation bounded"); if (j != SpeechText.jitter("Sentence 0.", 0)) varied = true; }
        check(varied, "pauses are not all identical");
        int normal = SpeechText.segments("One more time. Two more times.", "en", null, 100, 500, 100).get(0).pauseMs;
        int fast = SpeechText.segments("One more time. Two more times.", "en", null, 100, 500, 144).get(0).pauseMs;
        int slow = SpeechText.segments("One more time. Two more times.", "en", null, 100, 500, 64).get(0).pauseMs;
        check(fast < normal && slow > normal, "faster speech, shorter pauses");
        check(Math.abs(fast - normal * Math.sqrt(100.0 / 144)) <= 2, "speed scaling is square-root");
        eq(en("It works — mostly."), "It works, mostly.", "dash becomes a short pause");
        eq(en("The app (version 31) is ready."), "The app, version thirty-one, is ready.", "brackets become an aside");
        eq(en("She said \"hello\" twice."), "She said hello twice.", "quote marks not read");
        String guide = VoicePolicy.spokenGuide("en");
        check(guide.contains("spoken aloud in English") && guide.contains("contractions") && guide.contains("no lists"), "spoken guide for English voice replies");
        check(guide.contains("Do not claim to execute actions"), "spoken guide keeps the no-action rule");
        check(VoicePolicy.spokenGuide("de").contains("German") && !VoicePolicy.spokenGuide("de").contains("I'm"), "German guide without English contractions");
        check(guide.getBytes(java.nio.charset.StandardCharsets.UTF_8).length < 600, "spoken guide stays small for the prompt");
        // Update 78: her exact answers use the signs of mathematics.
        eq(en("**x = 2 or x = 3**"), "x equals two or x equals three", "a solution is read, not its stars");
        eq(en("√50 = 5√2 ≈ 7.07"), "square root of fifty equals five square root of two is about seven point zero seven", "roots in English");
        eq(en("x² − 5x + 6 = 0"), "x squared minus five x plus six equals zero", "a square and a minus");
        eq(en("f′(x) = 3x²"), "f prime of x equals three x squared", "a derivative");
        eq(en("2¹⁰ = 1024"), "two to the power of ten equals one thousand twenty-four", "a power");
        eq(en("π × 5² ≈ 78.54 cm²."), "pie times five squared is about seventy-eight point five four square centimeters.", "area with its unit");
        eq(SpeechText.clean("√50 = 5√2 ≈ 7,07", "de", null), "Wurzel aus 50 gleich 5 Wurzel aus 2 ist ungefähr 7,07", "roots in German");
        eq(SpeechText.clean("17 × 23 = 391", "de", null), "17 mal 23 gleich 391", "times in German");
        eq(SpeechText.clean("Die Fläche ist 78,54 cm².", "de", null), "Die Fläche ist 78,54 Quadratzentimeter.", "a German unit");
        eq(SpeechText.clean("x² − 5x + 6 = 0", "de", null), "x hoch 2 minus 5 x + 6 gleich 0", "a German equation");
        eq(en("x³/6 at 120 km/h ≈ 5"), "x cubed over six at one hundred twenty kilometers per hour is about five", "a fraction and a speed");
        eq(SpeechText.clean("e^(2x)", "de", null), "e hoch (2 x)", "a power with brackets");
        eq(SpeechText.clean("Heute · Berlin", "de", null), "Heute · Berlin", "a dot between two words is no sum");
        check(SpeechText.mathSigns("Plain text.", true).equals("Plain text."), "text without such signs stays as it is");
        System.out.println(n + " speech text checks passed");
    }
}
