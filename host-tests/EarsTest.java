package org.genesis.preview;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.json.JSONArray;
import org.json.JSONObject;

/** Update 78: what her ears do with sound and with the words, without a phone: 16,000 samples a second, cutting in pauses, times, lines, subtitles, saving. */
public final class EarsTest {
    private static int passed;
    private static void check(boolean ok, String what) { if (!ok) throw new AssertionError(what); passed++; }

    public static void main(String[] args) throws Exception {
        narrow(); cutter(); manyCuts(); torn(); goesOn(); levels(); tasks(); placed(); sentences(); lines(); search(); subtitles(); saved(); notes();
        System.out.println("EarsTest: " + passed + " checks passed");
    }

    // ---------------------------------------------------------------------------------------- 16,000 samples a second

    private static short[] tone(int rate, int channels, double hertz, double seconds) {
        int n = (int) (rate * seconds); short[] s = new short[n * channels]; for (int i = 0; i < n; i++) for (int c = 0; c < channels; c++) s[i * channels + c] = (short) Math.round(16000 * Math.sin(2 * Math.PI * hertz * i / rate)); return s;
    }
    private static short[] through(int rate, int channels, short[] in, Random blocks) {
        EarsRules.Narrow n = new EarsRules.Narrow(rate, channels); List<short[]> parts = new ArrayList<>(); int all = 0;
        for (int at = 0; at < in.length; ) { int k = blocks == null ? in.length : Math.min(in.length - at, channels * (1 + blocks.nextInt(5000))); short[] p = n.feed(Arrays.copyOfRange(in, at, at + k), k); parts.add(p); all += p.length; at += k; }
        short[] p = n.end(); parts.add(p); all += p.length; short[] out = new short[all]; int at = 0; for (short[] x : parts) { System.arraycopy(x, 0, out, at, x.length); at += x.length; } return out;
    }
    private static double loud(short[] s) { double sum = 0; int from = s.length / 4, to = s.length * 3 / 4; for (int i = from; i < to; i++) sum += (double) s[i] * s[i]; return Math.sqrt(sum / (to - from)); }

    private static void narrow() {
        double was = 16000 / Math.sqrt(2);
        for (int rate : new int[]{8000, 11025, 16000, 22050, 32000, 44100, 48000, 96000}) for (int channels : new int[]{1, 2}) {
            short[] in = tone(rate, channels, 1000, 1.5), out = through(rate, channels, in, null); long want = ((long) in.length / channels * 16000 + rate - 1) / rate;
            check(Math.abs(out.length - want) <= 1, rate + " Hz: " + out.length + " samples instead of " + want); check(Math.abs(20 * Math.log10(loud(out) / was)) < 0.2, rate + " Hz: a tone stays as loud as it was");
            check(Arrays.equals(out, through(rate, channels, in, new Random(rate))), rate + " Hz: blocks of any size give the same");
        }
        for (int rate : new int[]{44100, 48000}) { check(loud(through(rate, 1, tone(rate, 1, 11000, 1), null)) < was / 1000, "tones the hearing model cannot take do not come back as false ones"); check(20 * Math.log10(loud(through(rate, 1, tone(rate, 1, 6500, 1), null)) / was) > -0.6, "the sharp sounds of speech stay"); }
        short[] left = tone(48000, 2, 700, 0.5); for (int i = 1; i < left.length; i += 2) left[i] = 0; check(Math.abs(loud(through(48000, 2, left, null)) / was - 0.5) < 0.01, "both sides are put together");
        try { new EarsRules.Narrow(1000, 1); check(false, "a strange rate"); } catch (IllegalArgumentException e) { check(true, "refused"); }
    }

    // ---------------------------------------------------------------------------------------- pauses

    /** Sound in which every sample tells the number of its frame, so a piece can be compared with where it came from. */
    private static short[] marked(int frame) { short[] s = new short[EarsRules.FRAME]; Arrays.fill(s, (short) (frame % 30000)); return s; }
    private static List<EarsRules.Piece> cut(float[] likely, long from) {
        EarsRules.Cutter c = new EarsRules.Cutter(from); List<EarsRules.Piece> out = new ArrayList<>(); long done = 0;
        for (int i = 0; i < likely.length; i++) { c.feed(marked(i), 0, likely[i]); check(c.done() >= done, "what is done stays done"); done = c.done(); for (EarsRules.Piece p; (p = c.next()) != null; ) out.add(p); }
        c.end(); for (EarsRules.Piece p; (p = c.next()) != null; ) out.add(p); return out;
    }
    private static float[] talk(float... seconds) {      // speech, pause, speech, pause … in seconds
        int all = 0; for (float s : seconds) all += Math.round(s * 31.25f); float[] p = new float[all]; int at = 0; for (int i = 0; i < seconds.length; i++) for (int k = Math.round(seconds[i] * 31.25f); k > 0; k--) p[at++] = i % 2 == 0 ? 0.95f : 0.02f; return p;
    }

    private static void cutter() {
        check(cut(new float[500], 0).isEmpty(), "silence is not heard at all"); float[] noise = new float[1000]; for (int i = 0; i < 1000; i += 50) noise[i] = 0.9f; check(cut(noise, 0).isEmpty(), "single clicks are no speech");
        List<EarsRules.Piece> one = cut(talk(0, 3, 2, 3), 0); check(one.size() == 1 && !one.get(0).torn, "one message"); double begins = EarsRules.ms(one.get(0).from) / 1000.0, ends = EarsRules.ms(one.get(0).to()) / 1000.0; check(begins > 2.6 && begins < 3 && ends > 5 && ends < 5.5, "with a little room on both sides: " + begins + "–" + ends);
        List<EarsRules.Piece> two = cut(talk(10, 1.6f, 10, 1.6f, 10), 0); check(two.size() == 3, "a long pause ends a piece that is long enough"); List<EarsRules.Piece> few = cut(talk(2, 1, 2, 1, 2, 1, 2), 0); check(few.size() == 1, "short sentences stay together: " + few.size());
        List<EarsRules.Piece> full = cut(talk(9, 0.3f, 9, 0.6f, 9, 0.2f, 9, 0.3f, 9), 0); for (EarsRules.Piece p : full) check(!p.torn && p.speech.length <= EarsRules.Cutter.MOST, "in pauses, at most 28.8 seconds");
    }

    /** Thousands of made-up conversations: no word is lost, none is heard twice, and no piece is too long. */
    private static void manyCuts() {
        Random r = new Random(78); int pieces = 0, torn = 0;
        for (int run = 0; run < 700; run++) {
            int n = 50 + r.nextInt(4000); float[] p = new float[n]; double talks = r.nextDouble(), often = 0.01 + 0.2 * r.nextDouble(); boolean speaks = r.nextBoolean();
            for (int i = 0; i < n; i++) { if (r.nextDouble() < often) speaks = r.nextDouble() < talks; p[i] = speaks ? 0.5f + 0.5f * r.nextFloat() : 0.35f * r.nextFloat() * (r.nextInt(20) == 0 ? 1.4f : 0.98f); }
            long from = (long) r.nextInt(1000) * EarsRules.FRAME; boolean[] heard = new boolean[n]; int last = 0;
            for (EarsRules.Piece q : cut(p, from)) {
                int a = (int) ((q.from - from) / EarsRules.FRAME), m = q.speech.length; pieces++; if (q.torn) torn++; if ((q.from - from) % EarsRules.FRAME != 0 || q.sound.length != m * EarsRules.FRAME) check(false, "whole frames");
                if (a < last || m > EarsRules.Cutter.MOST + 2 * EarsRules.Cutter.AFTER) check(false, "in order and not too long: " + a + " after " + last + ", " + m); last = a + m;
                for (int i = 0; i < m; i++) { heard[a + i] = true; if (q.sound[i * EarsRules.FRAME] != (short) ((a + i) % 30000) || q.speech[i] != p[a + i]) check(false, "the right sound"); }
                if (!q.torn && a + m < n && p[a + m - 1] >= 0.5f) check(false, "cut in a pause");
            }
            for (int i = 0, k = 0; i <= n; i++) { if (i < n && p[i] >= 0.5f) { k++; continue; } if (k >= 4) for (int x = i - k; x < i; x++) if (!heard[x]) check(false, "nothing that is said is lost: run " + run + ", frame " + x + " of " + n); k = 0; }
        }
        check(pieces > 1500 && torn > 20, "enough of everything: " + pieces + " pieces, " + torn + " without a pause");
    }

    private static void torn() {
        float[] p = talk(70); for (int i = 0; i < p.length; i++) p[i] = 0.9f - (i % 40 == 7 ? 0.3f : 0); EarsRules.Cutter c = new EarsRules.Cutter(0); int next = 0, rounds = 0;
        for (int i = 0; i < p.length; i++) {
            c.feed(marked(i), 0, p[i]);
            for (EarsRules.Piece q; (q = c.next()) != null; rounds++) {
                int a = (int) (q.from / EarsRules.FRAME); check(q.torn && a == next, "goes on exactly where the last whole word ended: " + a + " / " + next); int back = q.speech.length - 40; c.again(q, back); next = a + back;
            }
        }
        c.end(); EarsRules.Piece q = c.next(); check(rounds >= 2 && q != null && q.from == (long) next * EarsRules.FRAME && q.sound[0] == (short) next, "the last piece too, after " + rounds);
    }

    private static void goesOn() {
        float[] p = talk(12, 2, 12, 2, 12, 2, 12); List<EarsRules.Piece> all = cut(p, 0); check(all.size() == 4, "four pieces"); long at = all.get(1).to(); int frame = (int) (at / EarsRules.FRAME);
        List<EarsRules.Piece> rest = cut(Arrays.copyOfRange(p, frame, p.length), at); check(rest.size() == 2 && rest.get(0).from == all.get(2).from && rest.get(1).to() == all.get(3).to(), "an interrupted hearing goes on with the same pieces");
        check(EarsRules.samples(EarsRules.ms(at)) == at, "a saved time is the same sample again: " + at);
        for (long f = 0; f < 200000; f++) if (EarsRules.samples(EarsRules.ms(f * EarsRules.FRAME)) != f * EarsRules.FRAME) check(false, "frame " + f); check(true, "for every frame of two hours");
    }

    private static void levels() {
        check(EarsRules.level(new short[512], 0) == 0, "silence"); short[] s = tone(16000, 1, 500, 0.1); check(EarsRules.level(s, 0) > 40, "loud"); for (int i = 0; i < s.length; i++) s[i] /= 60; int low = EarsRules.level(s, 0); check(low > 2 && low < 30, "low: " + low);
    }

    private static void tasks() {
        check(EarsRules.task(false, "").equals("<|verbatim|><|unklang|>") && EarsRules.task(true, "de").equals("<|clean|><|de|>") && EarsRules.task(false, "xx\"<|").equals("<|verbatim|><|unklang|>"), "what the writer is asked for");
        check(EarsRules.language("Ich habe heute mit der Frau von nebenan gesprochen und sie ist nicht da.").equals("de") && EarsRules.language("There was a man at the door and he had not said what it was for.").equals("en"), "clear languages");
        check(EarsRules.language("Hallo zusammen").isEmpty() && EarsRules.language("Je ne sais pas pourquoi il est venu hier soir chez nous").isEmpty(), "unclear ones stay open");
        check(EarsRules.fits("kurz", 10).equals("kurz") && EarsRules.fits("eins zwei drei vier", 12).equals("eins zwei …") && EarsRules.fits("abcdefghijklmnop", 10).length() <= 10, "a message that is too long keeps its beginning"); String longer = "wort ".repeat(500).trim(); check(EarsRules.fits(longer, 2000).length() <= 2000 && EarsRules.fits(longer, 2000).endsWith("wort …"), "whole words");
    }

    private static Transcript.Word w(int from, int to, String text) { return new Transcript.Word(from, to, 95, text); }
    private static void placed() {
        // two words, a pause of a second from frame 40 to 71, two words; the writer puts the border half a second too late
        float[] p = new float[120]; Arrays.fill(p, 0.9f); for (int i = 0; i < 8; i++) p[i] = 0; for (int i = 40; i < 71; i++) p[i] = 0.01f; for (int i = 112; i < 120; i++) p[i] = 0; EarsRules.Piece piece = new EarsRules.Piece(16000, new short[120 * 512], p, false);
        List<Transcript.Word> got = EarsRules.placed(Arrays.asList(w(1000, 1800, "Guten"), w(1800, 2700, " Tag"), w(2700, 4000, " Herr"), w(4000, 4840, " Weber.")), piece);
        check(got.get(0).from == 1000 + 8 * 32 && got.get(1).to == 1000 + 40 * 32 && got.get(2).from == 1000 + 71 * 32 && got.get(3).to == 1000 + 112 * 32, "words end and begin at the pause"); check(got.get(0).to == 1800 && got.get(2).to == 4000 && got.get(1).text.equals(" Tag"), "everything else stays");
        check(EarsRules.placed(new ArrayList<>(), piece).isEmpty(), "no words"); check(EarsRules.placed(Arrays.asList(w(1000, 4840, "Ja")), piece).get(0).to == 1000 + 112 * 32, "a single word");
        // the second word would begin before anybody speaks; a click of 64 ms stands alone in the pause behind the sentence
        float[] q1 = new float[160]; Arrays.fill(q1, 8, 50, 0.9f); Arrays.fill(q1, 90, 92, 0.8f); Arrays.fill(q1, 110, 150, 0.9f); EarsRules.Piece click = new EarsRules.Piece(0, new short[160 * 512], q1, false);
        got = EarsRules.placed(Arrays.asList(w(0, 160, "Es"), w(160, 900, " regnet"), w(900, 2700, " heute."), w(2700, 3440, " Morgen"), w(3440, 4800, " nicht.")), click);
        check(got.get(0).from == 8 * 32 && got.get(1).from >= 8 * 32 + 60 && got.get(1).to == 900 && got.get(2).to == 50 * 32, "nobody speaks before the first sound: " + got.get(1).from); check(got.get(3).from == 110 * 32 && got.get(3).to > got.get(3).from && got.get(4).to == 150 * 32, "a click in a pause is no word: " + got.get(3).from);
        float[] q2 = new float[60]; Arrays.fill(q2, 20, 24, 0.9f); got = EarsRules.placed(Arrays.asList(w(0, 1900, "Ja.")), new EarsRules.Piece(0, new short[60 * 512], q2, false)); check(got.get(0).from == 20 * 32 && got.get(0).to == 24 * 32, "a very short word that is all there is stays a word");
        Random r = new Random(4); for (int run = 0; run < 2000; run++) {
            int m = 40 + r.nextInt(800); float[] q = new float[m]; boolean on = true; for (int i = 0; i < m; i++) { if (r.nextInt(12) == 0) on = r.nextInt(3) > 0; q[i] = on ? 0.8f : 0.1f; } List<Transcript.Word> in = new ArrayList<>(); int at = 0; while (at < m * 32 - 200) { int to = at + 80 * (1 + r.nextInt(12)); in.add(w(at, Math.min(to, m * 32), " x")); at = to; }
            int last = 0; for (Transcript.Word x : EarsRules.placed(in, new EarsRules.Piece(0, new short[m * 512], q, false))) { if (x.from < last || x.to <= x.from) check(false, "times never run backwards"); last = x.from; }
        }
        check(true, "times stay in order");
        List<Transcript.Word> many = new ArrayList<>(); for (int i = 0; i < 70; i++) many.add(w(i * 400, i * 400 + 400, " w" + i)); EarsRules.Piece cut = new EarsRules.Piece(0, new short[900 * 512], new float[900], true); int n = EarsRules.whole(many, cut); check(n == 68, "the words at the cut are heard again: " + n);
        int frame = EarsRules.frameAfter(many.subList(0, n), cut); check(Math.abs(frame * 32 - 68 * 400) <= 32, "from the end of the last whole word on"); check(EarsRules.whole(many.subList(0, 5), new EarsRules.Piece(0, new short[90 * 512], new float[90], true)) == 0, "a short piece is kept as it is");
    }

    // ---------------------------------------------------------------------------------------- the text

    /** Words of 300 ms, one after the other; "|" is a pause of three seconds, "/" one of half a second. */
    private static List<Transcript.Word> say(int from, String text) {
        List<Transcript.Word> out = new ArrayList<>(); int at = from; for (String x : text.split(" ")) { if (x.equals("|")) { at += 3000; continue; } if (x.equals("/")) { at += 500; continue; } out.add(w(at, at + 300, (out.isEmpty() && from == 0 ? "" : " ") + x)); at += 300; } return out;
    }
    private static void sentences() {
        check(Transcript.sentenceEnds(" heute.", " Morgen") && Transcript.sentenceEnds(" heute?“", " Nein"), "a sentence ends"); check(!Transcript.sentenceEnds(" Dr.", " Weber") && !Transcript.sentenceEnds(" am", " Montag") && !Transcript.sentenceEnds(" 3.", " Mai") && !Transcript.sentenceEnds(" z.B.", " Heute") && !Transcript.sentenceEnds(" etc.", " und"), "a point that ends nothing"); check(Transcript.sentenceEnds(" 1998.", " Danach"), "a year at the end");
    }
    private static void lines() {
        Transcript t = new Transcript("x", 60000); check(t.empty() && t.until() == 0 && !t.whole(), "new");
        check(t.add(say(0, "Guten Morgen zusammen. Wir haben heute drei Punkte und nicht viel Zeit dafür. Zuerst kommt der Umzug."), 9000) == 0, "first line"); List<Transcript.Line> l = t.lines(); check(l.size() == 2 && l.get(0).text().equals("Guten Morgen zusammen. Wir haben heute drei Punkte und nicht viel Zeit dafür.") && l.get(1).text().equals("Zuerst kommt der Umzug."), "short sentences share a line, a full one ends: " + l.get(0).text());
        check(t.add(say(12000, "Und danach das Lager."), 15000) == 2 && t.lines().size() == 3, "a pause begins a new line"); check(t.add(say(13200 + 100, "Es ist gross."), 16000) == 2 && t.lines().size() == 3, "and what follows at once goes on in the same line");
        Transcript.Line x = t.lines().get(0); int[] p = x.place(1); check(x.text().substring(p[0], p[1]).equals("Morgen") && x.text().substring(x.place(0)[0], x.place(0)[1]).equals("Guten"), "the place of a word"); check(x.at(350) == 1 && x.at(0) == 0 && x.at(100000) == x.words.size() - 1, "the word that is heard now");
        for (Transcript.Line y : t.lines()) for (int i = 0; i < y.words.size(); i++) { int[] q = y.place(i); check(y.text().substring(q[0], q[1]).equals(y.words.get(i).text.trim()), "every place"); }
        check(Transcript.clock(165000).equals("2:45") && Transcript.clock(3765000).equals("1:02:45") && Transcript.clock(-5).equals("0:00"), "times to read"); check(t.text(true).startsWith("[0:00] Guten Morgen") && t.text(true).contains("\n[0:12] Und danach") && !t.text(false).contains("["), "the text with and without times");
        StringBuilder b = new StringBuilder(); for (int i = 0; i < 400; i++) b.append(i == 0 ? "" : " ").append("wort").append(i); Transcript endless = new Transcript("", 0); endless.add(say(0, b.toString()), 120000); for (Transcript.Line y : endless.lines()) check(y.text().length() <= 410, "somebody who never ends a sentence"); check(endless.words().size() == 400, "all words");
    }
    private static void search() {
        Transcript t = new Transcript("x", 0); t.add(say(0, "Über die Brücke gehen wir übermorgen. | Die BRÜCKE ist neu, sagt O’Neill."), 9000); check(t.find("brucke").size() == 2 && t.find("Brücke").size() == 2 && t.find("ÜBER").size() == 2 && t.find("o'neill").size() == 1 && t.find("die  brücke").size() == 2 && t.find("Tunnel").isEmpty() && t.find(" ").isEmpty(), "large, small and marked letters");
        Transcript.Hit h = t.find("neu").get(0); check(h.line == 1 && t.lines().get(1).text().substring(h.from, h.to).equals("neu"), "the place in the line");
    }
    private static void subtitles() {
        Transcript t = new Transcript("x", 0); Random r = new Random(9); StringBuilder b = new StringBuilder(); String[] some = {"und", "der", "Vermieter,", "möchte", "heute", "Donaudampfschifffahrt", "ja.", "nein?", "ab", "Straße", "/", "wir", "sehen", "das", "Haus.", "|", "Dann"}; for (int i = 0; i < 900; i++) b.append(i == 0 ? "" : " ").append(some[r.nextInt(some.length)]); t.add(say(0, b.toString().replaceAll("^[|/] ", "")), 600000);
        int last = -1; StringBuilder all = new StringBuilder(); List<Transcript.Cue> cues = t.cues(); for (Transcript.Cue c : cues) { check(c.from >= last && c.to > c.from, "one after the other"); last = c.to; String[] rows = c.text.split("\n"); check(rows.length <= 2 && rows[0].length() <= 42 && rows[rows.length - 1].length() <= 42, "two rows of 42 letters: " + c.text); all.append(all.length() == 0 ? "" : " ").append(c.text.replace('\n', ' ')); }
        StringBuilder said = new StringBuilder(); for (Transcript.Word x : t.words()) said.append(x.text); check(all.toString().equals(said.toString().trim()), "every word stands in exactly one subtitle"); int shorts = 0; for (int i = 0; i + 1 < cues.size(); i++) if (cues.get(i).to - cues.get(i).from < 1000 && cues.get(i + 1).from - cues.get(i).to > 100) shorts++; check(shorts == 0, "nobody has to read faster than needed");
        Transcript u = new Transcript("x", 0); u.add(Arrays.asList(w(1500, 2000, "Tom"), w(2000, 2400, " &"), w(2400, 3000, " <Anna>."), w(3723456, 3724956, " Ende.")), 0); check(u.srt().equals("1\n00:00:01,500 --> 00:00:03,000\nTom & <Anna>.\n\n2\n01:02:03,456 --> 01:02:04,956\nEnde.\n\n"), "SRT: " + u.srt()); check(u.vtt().equals("WEBVTT\n\n00:00:01.500 --> 00:00:03.000\nTom &amp; &lt;Anna&gt;.\n\n01:02:03.456 --> 01:02:04.956\nEnde.\n\n"), "VTT: " + u.vtt());
        check(Transcript.rows("Der Vermieter möchte die Unterschrift bis zum fünfzehnten haben.").split("\n").length == 2 && Transcript.rows("x".repeat(60)) == null, "two even rows"); check(new Transcript("x", 5).srt().isEmpty() && new Transcript("x", 5).vtt().equals("WEBVTT\n\n"), "nothing was said");
    }

    // ---------------------------------------------------------------------------------------- saved

    private static final SecretKey PHONE = new SecretKeySpec(new byte[32], "AES"), OTHER = new SecretKeySpec(new byte[]{1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1}, "AES");
    private static String all(Transcript t) { StringBuilder b = new StringBuilder(t.title).append(t.length).append(t.until()).append(t.whole()); for (Transcript.Word x : t.words()) b.append(x.from).append('-').append(x.to).append(x.sure).append(x.text); return b + Arrays.toString(t.loud()) + t.notes(); }
    private static void saved() throws Exception {
        File dir = Files.createTempDirectory("ears").toFile(), f = new File(new File(dir, "heard"), "a.heard"); check(Transcript.load(f, () -> PHONE) == null, "nothing there yet");
        Transcript t = new Transcript("Oma „1999“.mp3", 40000); String[] parts = {"Geheimwort Mühle.", "", "Zweiter Teil, mit \"Zeichen\"\tund\nmehr.", "Schluss."}; long[] size = new long[5];
        for (int i = 0; i < 4; i++) { for (int k = i * 39; k < i * 39 + 39; k++) t.loud(k, (k * 7) % 52); List<Transcript.Word> x = parts[i].isEmpty() ? new ArrayList<>() : say(i * 10000, parts[i]); t.keep(f, () -> PHONE, x, i * 10000 + 9000); t.add(x, i * 10000 + 9000); size[i] = f.length(); Transcript back = Transcript.load(f, () -> PHONE); check(back != null && back.until() == t.until() && back.text(false).equals(t.text(false)) && !back.whole(), "after piece " + i); }
        String raw = new String(Files.readAllBytes(f.toPath()), "ISO-8859-1"); check(!raw.contains("Geheimwort") && !raw.contains("Oma") && !raw.contains("Schluss"), "nothing of it can be read in the file"); t.finish(); t.keep(f, () -> PHONE, null, 0); size[4] = f.length(); check(all(Transcript.load(f, () -> PHONE)).equals(all(t)), "read back complete, with the wave");
        check(Transcript.load(f, () -> OTHER) == null, "another key opens nothing"); check(Transcript.load(f, () -> { throw new IOException("locked"); }) == null, "no key, no text");
        // the battery is empty in the middle of writing: every length of the file gives everything that was complete before
        byte[] whole = Files.readAllBytes(f.toPath()); File cut = new File(dir, "cut.heard"); for (int n = 0; n < whole.length; n += 3) {
            Files.write(cut.toPath(), Arrays.copyOf(whole, n)); Transcript c = Transcript.load(cut, () -> PHONE); int complete = 0; for (int i = 0; i < 4; i++) if (n >= size[i]) complete = i + 1; if ((c == null ? 0 : c.until()) != (complete == 0 ? 0 : (complete - 1) * 10000 + 9000)) check(false, "cut at " + n);
            if (c != null && complete < 4) { List<Transcript.Word> x = say(complete * 10000, "Neu gehört."); c.keep(cut, () -> PHONE, x, complete * 10000 + 5000); c.add(x, complete * 10000 + 5000); Transcript d = Transcript.load(cut, () -> PHONE); if (d == null || !d.text(false).equals(c.text(false)) || d.until() != c.until()) check(false, "goes on after a cut at " + n); }
        }
        check(true, "nothing but the last piece can be lost");
        byte[] bad = whole.clone(); int at = (int) size[1] + 30; bad[at] ^= 4; Files.write(cut.toPath(), bad); check(Transcript.load(cut, () -> PHONE).until() == 19000, "a changed row and everything behind it is left out");
        byte[] moved = Arrays.copyOf(whole, whole.length); System.arraycopy(whole, (int) size[1], moved, (int) size[0], (int) (size[2] - size[1])); Files.write(cut.toPath(), Arrays.copyOf(moved, (int) (size[0] + size[2] - size[1]))); check(Transcript.load(cut, () -> PHONE).until() == 9000, "a row cannot be moved to another place");
        Transcript again = new Transcript("Oma", 40000); again.keep(f, () -> PHONE, say(0, "Von vorn."), 2000); again.add(say(0, "Von vorn."), 2000); check(Transcript.load(f, () -> PHONE).text(false).equals("Von vorn."), "listening again begins the file anew"); try (RandomAccessFile o = new RandomAccessFile(cut, "rw")) { o.setLength(0); o.write("something else entirely, longer than any head of the file".getBytes()); } check(Transcript.load(cut, () -> PHONE) == null, "a strange file");
        for (File x : dir.listFiles()) { if (x.isDirectory()) for (File y : x.listFiles()) y.delete(); x.delete(); } dir.delete();
    }
    private static void notes() throws Exception {
        File f = File.createTempFile("ears", ".heard"); f.delete(); Transcript t = new Transcript("x", 1000); t.keep(f, () -> PHONE, say(0, "Hallo du."), 1000); t.add(say(0, "Hallo du."), 1000);
        JSONObject a = new JSONObject().put("id", 5L).put("kind", "summary").put("text", "Ein Gruß.").put("points", new JSONArray().put(new JSONObject().put("at", 0).put("text", "Hallo"))), b = new JSONObject().put("id", 6L).put("kind", "ask").put("question", "Wer?");
        t.note(f, () -> PHONE, a, false); t.note(f, () -> PHONE, b, false); t.note(f, () -> PHONE, new JSONObject(a.toString()).put("text", "Ein kurzer Gruß."), false); Transcript r = Transcript.load(f, () -> PHONE); check(r.notes().size() == 2 && r.notes().get(1).getString("text").equals("Ein kurzer Gruß.") && r.text(false).equals("Hallo du."), "what she wrote stays with the text, the newest wording counts");
        t.note(f, () -> PHONE, b, true); r = Transcript.load(f, () -> PHONE); check(r.notes().size() == 1 && r.notes().get(0).getLong("id") == 5, "and can be taken away"); r.finish(); r.keep(f, () -> PHONE, null, 0); check(Transcript.load(f, () -> PHONE).whole() && Transcript.load(f, () -> PHONE).notes().size() == 1, "together with everything else"); f.delete();
    }
}
