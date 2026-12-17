package org.genesis.preview;

import java.util.ArrayList;
import java.util.List;

/**
 * Picture styles (Update 31). Each style describes how a picture looks (technique, light, colour, era) and never
 * copies a named living or recent artist. Styles marked {@code adult} are mature styles: choosing one makes the
 * request count as mature, so every safeguard in {@link ImagePolicy} applies (adults only, no real people,
 * no edits of real photos). Pure Java so host tests can check it.
 */
final class ImageStyles {
    private ImageStyles() {}

    static final String GENERAL = "general", CLASSICAL = "classical", DARK = "dark", MODERN = "modern", ANIME = "anime";

    static final class Style {
        final String id, group, labelEn, labelDe, positive, negative; final boolean adult, anime;
        Style(String id, String group, String labelEn, String labelDe, boolean adult, boolean anime, String positive, String negative) {
            this.id = id; this.group = group; this.labelEn = labelEn; this.labelDe = labelDe; this.adult = adult; this.anime = anime;
            this.positive = positive; this.negative = negative;
        }
        String label() { return Lang.t(labelEn, labelDe); }
    }

    private static Style s(String id, String group, String en, String de, boolean adult, boolean anime, String positive, String negative) {
        return new Style(id, group, en, de, adult, anime, positive, negative);
    }

    static final List<Style> STYLES = List.of(
        s(Veil.text("26303a2a"), GENERAL, Veil.text("092a6e3627303f48"), Veil.text("0c20272b731a27441a"), false, false, "", ""),
        s(Veil.text("372d21313c"), GENERAL, Veil.text("172d21313c"), Veil.text("012a3a2a"), false, false,
            Veil.text("1504196523213c59194949024c4741352422653f203445024949591d5e5967292b2b2065735e1e041b1c0d555b24303d69732d3659170c05094913472c2c2065272c2b5903170c400d555d2b286e2221283a43"), Veil.text("3724272b27203d4a5a450d1e4c445d292262653a253f5805111b0d595a5b29696e26323b2742190b454c1e571435202021363b")),
        s(Veil.text("242c20203e28274415"), GENERAL, Veil.text("042c20203e28274415"), Veil.text("0c2c202a"), false, false,
            Veil.text("242c20203e28274415450f05415e14343127293f65734c180404035f435c2e266e293627200156011b0d4052402e266e293a2e3b591f0b0e400d405c2629222a246937480611014c425514212c2b293765734e1909061e0d544626212b21"), Veil.text("24243c313c263d015603050d5913582e2226313a2734")),
        s(Veil.text("34313b213a267e5d19171d1e4c5a40"), GENERAL, Veil.text("14313b213a26735d19171d1e4c5a40"), Veil.text("14313b213a26234204111baf8947"), false, false,
            Veil.text("34313b213a26735d19171d1e4c5a406b653d2a353d31420e4505054a5b402e2b2969733a364c1b090c1f5e13562626252121262301565d5c01401358222b3d69732a2144051549084847552e29"), Veil.text("24293b31272c214812450b0d4e5853352a3b2b37")),
        s(Veil.text("282c226823283a43020c070b"), GENERAL, Veil.text("082c226523283a43020c070b"), Veil.text("84d32222362490891a010c"), false, false,
            Veil.text("282c226523283a43020c070b0d5c5a67262f2b252820015613001f44515822652c37263a3b5e02170607484018673727263b693a4006041a18421f1430243c28732e3f4c0c001a"), Veil.text("372d21313c65731e12451b0943575135")),
        s(Veil.text("30243a20212a3c411917"), GENERAL, Veil.text("10243a20212a3c411917"), Veil.text("06343b24212c3f41"), false, false,
            Veil.text("30243a20212a3c411917491c4c5a5a332c20227f6920421011491b4c405c223662652328234804451d0955474135206265372c3f4415041d090d565020203d"), Veil.text("372d21313c65731e12451b0943575135")),
        s(Veil.text("21242031323a2a"), GENERAL, Veil.text("01242031323a2a0d17171d"), Veil.text("01242031323a2a003d10071f59"), false, false,
            Veil.text("22352726732f324302041a150d575d202c3a243f69234c1f0b1d05435418672c20312120304c020049084847552e29626525263f581b001d1e4450142b2c292d2765734017111d090d43552e2b3a2c3d2e"), Veil.text("372d21313c")),
        s(Veil.text("35202021363b7e1e12"), GENERAL, Veil.text("74016e373627374804"), Veil.text("7401631736273748040c070b"), false, false,
            Veil.text("74016e37362737480449491c454a472e262f293f30734f17160c080d5e5533203c2c3225200156150818451e4035242d2037693f44110d1d0543541867363b27203c214b17060c4c5e505533312b373a273401560d000b45135022312f2c3f"), Veil.text("372d21313c65735d170c0718445d536b653d2e363d3045")),

        s(Veil.text("26262f2136243a4e5b03000b584151"), CLASSICAL, Veil.text("06262f2136243a4e5603000b58415167363a303730"), Veil.text("062e2f2136243a5e150d0c4c6c584034313b213a2c"), true, false,
            Veil.text("26262f2136243a4e5603000b58415167363a3037307f0d1509081f5e5a5726296e2a3a25735d170c0718445d536b65222c352c734904041e05435414372a3d207f693243171106014450552b293765322a305804041d090d525032293a653e2637481a49490f455a55352a3d26263b3c0156081c1f48465967343b243f202754"),
            Veil.text("24243c313c263d01560407054056")),
        s(Veil.text("322e273c3c643600131706184450"), CLASSICAL, Veil.text("023721313a2a735a190a0d0e415c572c6566363b3c3d4a17481a18545f516e"), Veil.text("023721313a3a304513174924425f4e3426262b3a3d270d5e3601194354556a163a2c3f60"), true, false,
            Veil.text("0d243e243d2c204856100205545c192265392a3c2d31411906024c5d415d29316265162d3c0d06001b0542571867232224276930421a0a1c1e0d524622243d69732b3c4112450619595f5d29203d697339325902001b024857142c2c232a3d26734b17071b054e1f1430243d2d3a69234c06001b4c59564c33303c20"),
            Veil.text("372d21313c65731e12451b0943575135")),
        s(Veil.text("343c23273c253a5e1b"), CLASSICAL, Veil.text("143c23273c253a5e1b454f4c49565726212b2b302c"), Veil.text("143c23273c253a5e1b101a4c0b1370222e2f21362729"), false, false,
            Veil.text("343c23273c253a5e0245190d445d402e2b2969732f3a435b010c415e5a5124292b65372c304c1200070f481f1426373a653d26265b13041c4c42415a26282b2b2765734a19090d4c41565521696e21212c32401a0c02090d52582b20292a21307f0d1b101d0949135e22322b29733d3c431316"),
            Veil.text("372d21313c65734019010c1e4313572b2a3a2d3a2734")),

        s(Veil.text("252c2128362a3b4c180c0a0d41"), DARK, Veil.text("03243c2e733a265f040008000d1514252c2128362a3b4c180c0a0d41"), Veil.text("0330202e3f2c210d25101b1e4852582e3623302069750d340c060148505c262b272e"), false, false,
            Veil.text("23243c2e733a265f040008004440596b652c2c3c24364e1e0407054e5258672321373e3a7f0d19170e0d435a5767282f263b203d48041c490a5840512365392c2721734b1a001a040113462e272c203769275814001a400d525d35273c30202136495608060242505c352a23207f693b4c030b1d05435414233c3d313c393a4c1845050d43574724243e20"),
            Veil.text("253727223b3d734e190906195f401867262620363b35581a")),
        s(Veil.text("202a3a2d3a2a7e4519171b035f"), DARK, Veil.text("002a3a2d3a2a734519171b035f131267282f26322b2148"), Veil.text("002a3a2d3a2a7e6519171b035f131267082f2e322b365f"), false, false,
            Veil.text("202a3a2d3a2a734519171b035f1f142a242d24313b36015601081e46134628282f2b272030440508454c4e525a23292b293a2e3b595a45061e43524022652a2030282a0156011b0d4052402e266e21362c230d050d08084244476b652b202120360d171104035e435c22372b"),
            Veil.text("253727223b3d7349171c05054a5b406b652d2d362c214b0309")),
        s(Veil.text("372a3e68203c215f130405"), DARK, Veil.text("0b2a39272126240d504519035d134732373c2032253a5e1b"), Veil.text("0b2a39272126240d504539035d1e6732373c2032253a5e1b101a"), false, false,
            Veil.text("2b2a39272126240d060a194c5e464635202f293a3a3e01560205035e404d67242d372a253a4e5615080543475d292262652028275804041d0949135728292130213a7f0d030b0a0d435d4d6732262c3e3a3a4e1709491f4e565a22696e2e263a27421b45021941474135206e21363d32441a16"),
            Veil.text("372d21313c65734003110c080d505b2b2a3b3720")),

        s(Veil.text("372c20682639"), MODERN, Veil.text("172c20682639730b5606010948405124242520"), Veil.text("172c20682639730b5626010948405124242520"), true, false,
            Veil.text("312c2031322e360d475c5c5c5e13442e2b633023693a411a101a185f52402e2a2069732e3c58170601090d43552e2b3a2c3d2e7f0d050a0f180d525d35273c30202136495616010d495a5a20696e353f282a4b0309490a415a4633243a2c3c3c200d060a1a0901134622313c2a7328375b13171d055e5a5a20652d2a3f26265f05"),
            Veil.text("372d21313c65731e12451b0943575135")),
        s(Veil.text("242a232c2b"), MODERN, Veil.text("122b2a20212e2142030b0d4c4e5c592e3d6e63732837581a11490b5f52442f2c2d653d2625481a"), Veil.text("122b2a20212e2142030b0d416e5c592e3d6e63730c215a1706011f485d512968093732393b44154827035b5658"), true, false,
            Veil.text("322b2a20212e2142030b0d4c4e5c592e3d6265322d264102450e1e4c435c2e266e2b3c3f364156150802485f186727212937693a431d45050543564328372569732a2142051644044c47572f2c20227f693b4c1a031d03435614232a3a367f69204c020c1b054e525867203624342e365f1711000343"),
            Veil.text("372d21313c65731e12451b0943575135")),
        s(Veil.text("23243c2e7e2f324302041a15"), MODERN, Veil.text("03243c2e732f324302041a150d5a582b303d3121282744190b"), Veil.text("03243c2e7e0f324302041a15007a582b303d3121282744190b"), true, false,
            Veil.text("23243c2e732f324302041a150d5a582b303d3121282744190b454c425a5867352f2c3d3d3a431149491c42445135233b297324265e1510050d5f135523302231732f3a4a03170c1f011350352423242720300d040c044c415a532f3162653f2c32591e001b4c4c5d5067363a2036257f0d061700014c5f14302c2221363b3d480516"),
            Veil.text("372d21313c65734e17171d03425d")),
        s(Veil.text("21203a2c20217e4b17160105425d"), MODERN, Veil.text("01203a2c2021734b17160105425d"), Veil.text("01203a2c202a3b003b0a0d09"), true, false,
            Veil.text("21203a2c2021734b17160105425d142e292230203d214c020c060201135826312b3d73283d4956090c0d595b5135696e263c3b2048021710400d5b5d202d6e2d362c3f5e5a450e004240473e653d35362a26411717490444545c2b2c292d273a7f0d1b0a060854134733302a2c3c693f44110d1d054354"),
            Veil.text("24243c313c263d")),
        s(Veil.text("262b3a2d2126"), MODERN, Veil.text("062b3a2d2126730b56031c1e5f4a146f242a303f3d7a"), Veil.text("062b3a2d2126730b56231c1e5f4a146f203c32322a3b5e130b40"), true, false,
            Veil.text("262b3a2d212623421b0a1b1c455a5767233b372130734e1e041b0d4e475135696e2d26243243190c0d4c4c57412b316e273c2d2a0156010c184c5a5822216e23263b7359131d1d195f561867203635212c205e1f130c4c495a532e312f2973393244181100024a1f14342a2831733b3a405609000b4547"),
            Veil.text("21203c243f65735c03040d1e58435123696e3736283f440511000f0d525a2e282f29")),
        s(Veil.text("293628327e7a37"), MODERN, Veil.text("023721313a2a731e32454f4c5e56592e683c2032253a5e1b"), Veil.text("023721313a3a30451316495f69131267162b283a6401481709001f404647"), true, false,
            Veil.text("3420232c7e3b364c1a0c1a1844501474016e37362737480449491c454a472e262f293f30734f17160c080d405f2e2b6e363b2837441802454c5e465634303c23322a360d050608185956462e2b2969732a3a43130808184450142b2c292d27203d4a5a4501054a5b1423203a243a25"),
            Veil.text("21292f31732a3c4119101b1f0113472c203a263b")),

        s(Veil.text("262b272836"), ANIME, Veil.text("062b272836"), Veil.text("062b272836"), false, true,
            Veil.text("262b27283669204e04000c024e524467363a3c3f2c7f0d15090c0d4313582e2b2b24213d7f0d1500054c5e5b55232c20227f6925441417080259135728292130213a"), Veil.text("372d21313c65735f130405055e475d24696e7637")),
        s(Veil.text("2a24202232"), ANIME, Veil.text("0a24202232697b4f1a040a070d525a2365392d3a3d3604"), Veil.text("0a24202232697b5e150d1e0d5f491930202786cc60"), false, true,
            Veil.text("2a2a202a302121421b0049014c5d5326653e24342c7f0d05061b09485d40282b2b6973203d465609000248524633696e212a2732401f06491c4c5d512b652d2a3e393c5e1f11000343"), Veil.text("242a222a263b7f0d060d061842")),
        s(Veil.text("30202c313c263d"), ANIME, Veil.text("10202c313c263d"), Veil.text("10202c313c263d"), false, true,
            Veil.text("30202c313c263d0d05111000481f14342a2831732d3a4a1f1108000d505b2b2a3b373a273401560605094c5d142b2c2020323b270156011b0d4052402e266e293a2e3b591f0b0e"), Veil.text("372d21313c65735f130405055e475d24")),
        s(Veil.text("262b27283664364e150d00"), ANIME, Veil.text("02262d2d3a697b5e03020e095e475d31206e243d203e485f"), Veil.text("02262d2d3a697b4c181faad04a5f5d242d2b3673083d441b0040"), true, true,
            Veil.text("262b2728366920590f090c400d5e5533303c20732837581a11454c5e465320203d313a3f360d060a1a0901134622332b243f203d4a560a1c184b5a406b652d203f692045170100024a1f14342020363a3d3a5b13"), Veil.text("372d21313c65735f130405055e475d24")),
        s(Veil.text("262b2728366436550609000f4447"), ANIME, Veil.text("0f20203132207305131d190044505d33652f2b3a243604"), Veil.text("0f20203132207305131d190044495d33203d6512273a40134c"), true, true,
            Veil.text("262b2728366920590f090c400d5e5533303c20732837581a11454c484b442b2c2d2c2765734305031e400d50512b653d2d322d3a4311"), Veil.text("372d21313c65735f130405055e475d24")),
        s(Veil.text("25243c24"), ANIME, Veil.text("05243c24"), Veil.text("05243c24"), true, true,
            Veil.text("25243c2473283d441b00491f594a5822696e28263a30581a041b4c40524032372b65322d26410245040d431f14332d272638693f441800081e591f1434313c2a3d2e735e1e040d054354"), Veil.text("372d21313c65735f130405055e475d24696e363f203e")),
        s(Veil.text("3e24212c"), ANIME, Veil.text("1e24212c73613e4c1a00490f4246442b2067"), Veil.text("1e24212c73611eeed20b07095f4355263767"), true, true,
            Veil.text("262b2728366920590f090c400d415b2a2420313a2a734e1910190048135b21653a323c69324903091d4c40565a6b652324273c214856040d19414718672c20313a2432591349491f425540672927223b3d3a4311"), Veil.text("372d21313c65735f130405055e475d24")),
        s(Veil.text("3e303c2c"), ANIME, Veil.text("1e303c2c736135481b0405090d505b323522207a"), Veil.text("1e303c2c7361155f17100c025d5255356c"), true, true,
            Veil.text("262b2728366920590f090c400d415b2a2420313a2a734e1910190048135b21653a323c69324903091d4c5a5c59222b62653e2827580400490d49465833696e2c3d3d3a4017110c400d405b21316e293a2e3b591f0b0e"), Veil.text("372d21313c65735f130405055e475d24")));

    static Style find(String id) { for (Style s : STYLES) if (s.id.equals(id)) return s; return STYLES.get(0); }

    static List<Style> group(String group) {
        List<Style> out = new ArrayList<>();
        for (Style s : STYLES) if (s.group.equals(group)) out.add(s);
        return out;
    }

    /** Quality tags the anime model was trained with. */
    static final String ANIME_POSITIVE = "masterpiece, high score, great score, absurdres";
    static final String ANIME_NEGATIVE = "worst quality, low quality, low score, bad score, average score, cropped, username, error, missing finger, extra digits, fewer digits";

    /** A finished request: either a refusal, or the prompts that go to the engine. */
    static final class Recipe {
        final String refusal, positive, negative; final boolean adult;
        private Recipe(String refusal, String positive, String negative, boolean adult) {
            this.refusal = refusal; this.positive = positive; this.negative = negative; this.adult = adult;
        }
        boolean allowed() { return refusal == null; }
    }

    /**
     * Combines the description, the style and the model. Checks run on the owner's own words together with the style,
     * so a style can never hide a blocked request and a harmless description stays suitable for everyone unless a mature style
     * was chosen.
     */
    static Recipe recipe(ImageCatalog.Pack pack, Style style, String prompt, String extraNegative, boolean fromPhoto) {
        Style st = style == null ? STYLES.get(0) : style;
        String text = prompt == null ? "" : prompt.trim();
        String refusal = ImagePolicy.refusal(text, fromPhoto, st.adult);
        if (refusal != null) return new Recipe(refusal, "", "", st.adult);
        boolean adult = st.adult || ImagePolicy.mature(text);
        StringBuilder pos = new StringBuilder(ImagePolicy.positive(text, adult));
        if (!st.positive.isEmpty()) pos.append(", ").append(st.positive);
        StringBuilder extra = new StringBuilder(st.negative);
        if (pack != null && pack.anime()) {
            pos.append(", ").append(ANIME_POSITIVE);
            if (extra.length() > 0) extra.append(", ");
            extra.append(ANIME_NEGATIVE);
        }
        if (extraNegative != null && !extraNegative.trim().isEmpty()) {
            if (extra.length() > 0) extra.append(", ");
            extra.append(extraNegative.trim());
        }
        return new Recipe(null, pos.toString(), ImagePolicy.negative(text, extra.toString(), adult), adult);
    }

    /** The pack a style should use: the anime model for anime styles when it is installed, otherwise the photo model. */
    static ImageCatalog.Pack packFor(Style style, ImageCatalog.Pack photo, ImageCatalog.Pack anime) {
        if (style != null && style.anime && anime != null) return anime;
        return photo != null ? photo : anime;
    }

    static void validate() {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (Style s : STYLES) {
            if (!ids.add(s.id) || !s.id.matches("[a-z0-9-]+")) throw new IllegalStateException("Bad style id " + s.id);
            String all = (s.positive + " " + s.negative).toLowerCase(java.util.Locale.ROOT);
            // Styles describe looks. They never name people and never point towards youth.
            for (String banned : new String[] {" by ", "in the style of", Veil.text("2b2a222c"), Veil.text("342d213132"), Veil.text("33202b2b"), "young", "girl", "boy", "school", "petite", Veil.text("242d272937")})
                if (all.contains(banned)) throw new IllegalStateException("Style " + s.id + " contains '" + banned.trim() + "'");
            if (s.positive.length() > 400 || s.negative.length() > 200) throw new IllegalStateException("Style too long " + s.id);
        }
    }
}
