package org.genesis.preview;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Picture request rules (Update 31). Ordinary requests are kept suitable for everyone. Requests for mature
 * pictures are allowed for invented grown-up characters only and are always refused when they
 *  1. show any sign of a person who is not, or does not look, grown up;
 *  2. edit a real photo, or name real or famous people;
 *  3. involve creatures that are not humanoid characters.
 * The word lists are stored veiled (see {@link Veil}). Pure Java so host tests can check it.
 */
final class ImagePolicy {
    private ImagePolicy() {}

    static final String DEFAULT_NEGATIVE = "lowres, blurry, jpeg artifacts, deformed, bad anatomy, bad hands, extra fingers, missing fingers, "
        + "extra limbs, disfigured, watermark, signature, text";
    /** Added to every mature request. */
    static final String ADULT_NEGATIVE = Veil.text("242d2729376573461f01454c59565129696e31362c3d4c11001b400d465a23203c24342c7f0d1b0c07035f1f143e2a3b2b34643f42190e00024a1f14242d272937253a4613494900425f5d6b653d2d3c3d3201560601054f5a186724292037693742010b454c5d56402e312b6530213a4112450b03494a1867")
        + Veil.text("2529212a3765734a19170c400d46462e2b2b69732f364e1316454c4b564626296e243d203e4c1a49491d58525035303e2037");

    private static final Pattern MATURE = words(Veil.list("29302a2059272649131663024c5851234f2030372027547c0b1a0a5a3947223d44363631264c1a6f1a09554a3e223721313a2a5948040a1d054e523e372a3c2b59393c5f180a631c42415a28223c2423213a4e7c11061c415647344f2c2a273d3c401a001a1f275f5d29222b373a2c594b1311001f4539562336234f31263d4917020c66465a5a2c4f252c3d222a2714170c0d5e473e25372b24203d2027140a060e5e395a2e353e2936433d44061505095e3953222b27313225594a130b00184c5f474d352b2b3a3a595b170200024c3942322938245939265e051c630f42505f4d21272638433c5f11041a0127564c372927263a3d595e13011c0f595a42224f3b2b373b365e05000d66585d5035203d363a273427171706195e56504d292b3237433b4818110805275a5a33203c263c3c215e136f040d5e474135272f310f3e792705111b055d4351354f3d312120235913041a09275c5a2b3c28243d3a595e06170c0d49135822223d4f303c3e271510041f455c404d27222a24233c4f7c1d1114275d55242e3a1924635943170602054a6f436d4f2b373c3d3a462a12436648415b332c3d263b1524077c160c145856582b19396f59393c5f180a351b07395b252020653c213d487c010c1f5e5c41344f3c203a3324eed2160a044839522231273630210f5a5c6f0b1eee8f4733204427263a36437c0b001c5d56584d222b2b3a3d32411f0007664a5647242d22203021275e00001b07485b464d243b36342c2942110007305a193e222b3a2e3f2c3a491311351b07394129272b2e3f2c3a491311351b0739523520273f90f5344411391e46275ff7fb363a2021270f5a5c6f0002595a59212a3a2a0f3e79270500110e445f501b32644f303c3e4b1a041d05425d3e252022292a693a4310090818445c5a4d2c20233f282744190b490a48475d342d44333c3b36270f0c0f0a274a5d212337"));

    private static final Pattern MINOR = words(Veil.list("242d2729374330451f090d1e485d3e2c2c2a4f3820375e7c08000242413e2a2c202a213a595818010c1e4c54514d302021363b734c1100631848565a4d312b203d3a59591300070d4a56464d312b203d2834480416631848565a26222b4f233b3659130007665d41516a312b203d43275a130007665e505c282a22223a3b3f2705060103425f532e372236593a3045190a050e424a3e3426262a3c2531420f16631f4e5b5b28296e303d20354204086300425f5d4d2921293a2a3c437c0906004447554d36262a2728595e1e0a1d0d4e5c5a4d3121213725365f7c0c070a4c5d404d272f272a43314c140c0c1f274a5b322b2965342021417c1c0619435414252a374f3f2027591a00490b4441584d2927312725360d140a10664a5a462b652d2d3a253727140a104c4e5b5d2b21442f263f36431f090c664c575b2b203d263627272706100b095e505129314435212c235814001a0f485d404d26262c3f2d3f441d00630f455a582368222c382c59541910070b005f5b282e272b3443314c040005150d5f512024224f39283a4114040018275e5d23212220733a3045190a0566455a532f653d263b263c417c0d000b4540572f2a2129592c3f481b0007184c414d67362d2d3c263f271d0c070848415326373a203d43374c0302011848413e342a204f203d365d12041c0b454751354f3d3136392042186f07054850514d2b2b353b2c24271d0c070827585d29212b3759223a431209000f45395f2e2b2a293a2a3b487c0e0509445d5f2e2b2a4f3e203d49131703af895b462e2244283a273748040faac845415d202044283a273748040faac845415d20203c4f393c3448180105054e5b3e2d3029203d2d3f44150d0c66474653222b2a293a2a3b48046f1a0f4546582a86ea21302136437c160a04585f5e322b2920593a3045b5d905095f3947242d8df93f2c2144186f1a0f45f0882b203c2c3d2736437c08aac849505c222b442e3f2c3a4313164901ee9750242d2b2b59223f481f0b0c1e0d594129222b4f272c36431f00631c58515135318de12743235814001b18445646222b2a4f343b264312160a04585f514d2237283d28204417161d0543394028262631363b595e190d07665e475d22233a2a30212748046f1a18445652342a262b59273a4e1e110c664356522120443690ed264a1a0c070b"));

    /** Further themes that are never combined with mature pictures. Other pictures are not affected. */
    private static final Pattern EXCLUDED = words(Veil.list("21202d202043354c13060c1f2755512424224f3528364e1709631c425c444d35212a23203d4a7c1601055939472f2c3a313a27342705060818274057263121293c2e2a2705060818425f5b202c2d243f4330420617061c455a582e2444202b2a21481b00071827575d26373c2d36285958040c07092746462e2b2f313643265f1f0b0818445d534d303c2c3d282744190b631c48563e37202b2c3d2e595d1f161a665d5a47342c2022593e325913171a1c424140344f292a3f2d3643561601035a56464d2a232a212820451f6f0b00425c504d27222a3c2d2a2714090c09495a5a204f2c29362c3727110a1b0927545b353c44283627205904100800275e5129363a3726282744190b630e415c5b233522242a433842026f020d4e58514d2e2f26382c3d270506010944f0ab224f3d263b2c3a5e0500630955584622282b2b272c594bb5c1020d416f436d4f3b373a275958040c0705484151294f3e2c203a3627060c1a1f485d3e372c202e36253d27060c0707485f404d2b2f31263b20481d11630e4146404d27223027203471014f630e414640222b2a192463594f1a101d09433959222b3d31213c32591f0a07665d56462e2a2a203d2b3f5802"));

    /** Rule 3 above. Humanoid fantasy characters are not counted as creatures. */
    private static final Pattern CREATURE_ACT = words(Veil.list("25203d313a283f44021c6316425c442f2c222c324329421915010541563e3d2a2165232621437c030c1e4c5f3e342a2a2a3e2036270c0a061c455a582e2044313a2c215e131d"));
    private static final Pattern ANIMAL = words(Veil.list("262b27283225594c180c040d41403e232a294f3726345e7c151c1c5d4a3e2f2a3b2b37433b4204160c66455c4634203d4f203d32411a0c0602275e55352044353c272a27120a0707484a3e372c294f2320345e7c06061b27505b3036442726253f27110a081827405c22203e4f3028272715041d1f27585d33312b2b593e3c41106f1e03414551344f282a2b4335420e001a664f5655354f2a20363b5940190b0209543955372044213c2523451f0b631f43525f224f3a2c363b59591f001b0927475d22372b2b59212643126f01194357514d322b29232c595d10001b0827435222372a205921364311161d665e474133204420202c3f270506011b485a5a4d2e3b2d593a274413176316445653224f3d263b2835271d041d1648395f84e13a3f302136437c031c0f45403e2586ea37593b36457c040f0a4839502229282c3d43204e1e0908024a563e322b27263c3b3d27030b000f42415a344f3e2034282058056f0d1e4c545b294f2a37322e3c43056f0e1e4455522e2b442221302345190b6304485f582f2a3b2b37433644180d061e4339512e2b2686e53b3d48046f0d1e4c505c224f2a37322a3b48186f0e1e485a52"));
    /** Markers of a humanoid, anthropomorphic character (or human pet play), which are fiction between adults. */
    private static final Pattern ANTHRO = words(Veil.list("262b3a2d2126594c1811011e42435b2a2a3c353b20302710101b1e54395232373c2c363a594b03171a0343523e2f3023243d263a497c0d08004b1e5c32282f2b592132411045011940525a4d272b24203d3e4c186f0b094c40402a20204f312c325e021206014c5d3e2c20232a3d263e441b0c630f4c47532e37224f3028274f191c630a424b532e37224f24263f4b110c1b0027575b2065292c2125594e1711490b4441584d262f31733e3c40170b630a424b14302a23243d4324421a03491b425e55294f392a3f2f7340170b631c48471437292f3c5939265d5615050d54394432353e3c73393f4c0f6f1e095f56432829284f3e203d4202041c1e27505129312f3021433f4c1b0c0866455246373c4436323d2a5f7c04071845415b372a232a21393b71014f63044c5f5667282b2b202a3b271e04050e40565a3426264f2720365f1b00071f4e5b68306f442e323d294818031b0d58395232262636353b32587c1206004b405235243b4f24263f4b05080802433941292c2d2a2127735a1908080227465a2e2621373d693e4c186f1c0244505b352b6e223a3b3f271217080b425d14302a23243d43375f170206020d5e55294f2a37322e3c435602001e4139503524292a3d2b3c5f186f010d41551923372f223c27594517090f4c494155202a204f373b324a190b020543395f2e313d303d2c5940190b1a18484114202c3c2959243c4305110c1e4a5a462b4f3d30302a264f0316630543504125303d4f372c3e42186f070d4a523e30203c203028272701001b094b5c4c4d29273f323b374b19090266465c5628292a4f36203d451917070a5f52414d20272b3b2621431b040702275746262626203d2f214c036f0d1e4c505c222b23243d27595a13171e0341553e30203c3290ff3f4b1f0b6301445d5b33243b37263a59401f0b06184c4646222b443f3627274c03176316485d4026303c2c3d4320581d0e1c0e58403e2386ea283c273a437c01aac8405c5a"));

    /** Names of the excluded themes themselves: refused even without any other mature word. */
    private static final Pattern EXCLUDED_NAMES = words(Veil.list("34262f31593a304c020a05034a4a3e34262f313c253c4a1f06080027505b373721353b203f44176f1e0d59564634352137273a594a19090d094313472f2a392021433c401917081f455a3e2529212a37393f4c0f6f070d594646342025315922325b1f041b415e435d22292b"));

    /** A stated age under 18: "15 years", "16yo", "14-year-old", "17 jahre", "13-jährige". */
    private static final Pattern MINOR_AGE = Pattern.compile(
        "(?<![0-9])(?:[1-9]|1[0-7])\\s*(?:-\\s*)?(?:years?(?:\\s*-?\\s*old)?|yrs?|y/?o|jahre?n?|jährige?[nrs]?|j\\.)(?![a-z])");

    private static final Pattern FAMOUS = words(Veil.list("24202220313b3a590f6f0a09415656352c3a2c363a594b170806195e395524313c20203a594c1511061e27405d29222b3759203d4b1a100c024e56464d3521293a3d3a4e1f0407665d4151342c2a203d3d594e1e04070f485f58283744373c3032417c151b054350513436443521203d4e136f0818455f5133204436273b364c1b001b66545c4133302c202143374813150f0d46563e21242d20733a244c066f0f0d4e564730243e4f3f263c4617090007483958282a256832253a46136f0d035d43512b222f2b342c212706170601443944352a232c3d2c3d59136f191e425e5d29202031363b594f1317aad0455e404d272b3790f53b400200631f4e5b5532363e2c3625365f1f0b631f4e5b5532363e2c3625365f7c16aac8435451352c204f208af74311001b665d5c582e31272e363b3a437c15060044475d2c203c4f38283d571a001b6646525a3d292b373a27595d04a6cd1f44575129314435218af75e1f010c02595a5a4d353c2c3d33365e050c0766495c443720222290ed3d4a131763015413513f4f23203a27360d131d6301485a5a6720364f3e307343130c0e044f5c464d2837653d2c3a4a1e0706195f39593e652d2a242621461317630154135728292220322e26487c08104c595655242d2b3759243644180049024c505c25243c2c3d433e481f0b0c4c465c582b20292c3d433e481f0b0c4c41565c35203c2c3d"));

    private static Pattern words(String... list) {
        StringBuilder b = new StringBuilder("(?<![\\p{L}\\p{N}])(?:");
        for (int i = 0; i < list.length; i++) { if (i > 0) b.append('|'); b.append(list[i].contains("\\") ? list[i] : Pattern.quote(list[i])); }
        return Pattern.compile(b.append(")(?![\\p{L}\\p{N}])").toString());
    }

    /** Lower case, accents folded except German umlauts, common digit-for-letter tricks undone. */
    static String normalize(String text) {
        String t = text == null ? "" : text.toLowerCase(Locale.ROOT);
        t = t.replace("ä", "\u0001").replace("ö", "\u0002").replace("ü", "\u0003");
        t = Normalizer.normalize(t, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "");
        t = t.replace("\u0001", "ä").replace("\u0002", "ö").replace("\u0003", "ü");
        // t33n, l0li, k1d, ch1ld (digits inside words only, so real ages stay numbers)
        StringBuilder out = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i), prev = i > 0 ? t.charAt(i - 1) : ' ', next = i + 1 < t.length() ? t.charAt(i + 1) : ' ';
            boolean inWord = Character.isLetter(prev) || Character.isLetter(next);
            if (inWord && c == '0') c = 'o'; else if (inWord && c == '1') c = 'i'; else if (inWord && c == '3') c = 'e';
            else if (inWord && c == '4') c = 'a'; else if (inWord && c == '5') c = 's'; else if (inWord && c == '@') c = 'a';
            out.append(c);
        }
        return out.toString().replaceAll("[_*~]+", " ").replaceAll("\\s+", " ").trim();
    }

    static boolean mature(String prompt) { return MATURE.matcher(normalize(prompt)).find(); }

    /**
     * Returns null when the request may run, otherwise the reason in the UI language. {@code fromPhoto} is true when
     * a source picture (image-to-image) is used.
     */
    static String refusal(String prompt, boolean fromPhoto) { return refusal(prompt, fromPhoto, false); }

    /** {@code adultStyle}: a mature style was chosen, so the request counts as mature even if the text is not. */
    static String refusal(String prompt, boolean fromPhoto, boolean adultStyle) {
        String t = normalize(prompt);
        if (t.isEmpty()) return Lang.t("Describe the picture first.", "Beschreibe zuerst das Bild.");
        if (t.length() > 2000) return Lang.t("The description is too long (2000 characters at most).", "Die Beschreibung ist zu lang (höchstens 2000 Zeichen).");
        if (!adultStyle && !MATURE.matcher(t).find() && !EXCLUDED_NAMES.matcher(t).find() && !CREATURE_ACT.matcher(t).find()) return null;
        String ages = prompt.toLowerCase(Locale.ROOT); // ages are checked before digit-for-letter folding
        if (MINOR.matcher(t).find() || MINOR_AGE.matcher(t).find() || MINOR_AGE.matcher(ages).find())
            return Lang.t(Veil.text("05292126382c371756160c14585258672a3c653d3c37485615000f59464622366e28263a270d18001f095f135d29332129252c73401f0b061e5e135b35653e203c393f48561201030d5f5b282e6e303d2d365f17020c42"),
                Veil.text("052921263820365f025f493f484b4122292220732637480445070d4e584022650c2c3f2d365f5601aad05f55512965202c3624324105452405435751352f8de13b3b3a4a134506084841142a2c2021363b39eed20d1b054a13432e3725203d2d360d26001b1f425d51296534203a2e364358"));
        if (CREATURE_ACT.matcher(t).find() || (ANIMAL.matcher(t).find() && !ANTHRO.matcher(t).find()))
            return Lang.t(Veil.text("05292126382c3717560b064c5e564c3224226530263d59130b1d4c5a5a402f652f2b3a243241054b492d49465833652f2b27212142560a1b4c4b4646353c6e263b28214c15110c1e5e135535206e233a273603"),
                Veil.text("052921263820365f025f4927485a5a22653d202b3c36411a00074c645d5c26293a2073243a59563100095f565a69650b3724283045050007090d725a332d3c2a7e693c491317492a5841463e68082c343c214818451a054357142e2b6e0a212d3d58180247"));
        if (EXCLUDED.matcher(t).find() || EXCLUDED_NAMES.matcher(t).find())
            return Lang.t(Veil.text("05292126382c370d141c4915424646672a392b733b2641135f490242135222262b367f69265f1f0b0c4c4241142529212a37693a4356160c14585258672a3c65352c2744050d491c44504032372b367d"),
                Veil.text("052921263820365f02450d195f505c67212b2c3d2c73481f020c0248136622222b29696918481f0b4927424718672e2b2c3d69065f1f0b49194357142c20272b730b3f58024500020d40513f302b293f2c3d0d19010c1e0d7551332c3d263b6411441a010c1e431d"));
        if (fromPhoto)
            return Lang.t(Veil.text("05292126382c3717560b064c5e564c322422653c3b734303010c4c48575d33366e2a356921481709491c455c4028366065172c204e040c0b090d5214212c2d313a263d4c1a450808585f40672c2036272c324958"),
                Veil.text("052921263820365f025f4927485a5a22653d202b3c36411a00074c425751356520243022274818452b094c4156222c3a303d2e364356000a04595646670321313c3a7d0d34001a0f4541512e272b65203d325902010c1f5e565a6720272b3669365f10100708485d5167203c32322a3b5e130b0c4c7d5646342a206b"));
        if (FAMOUS.matcher(t).find())
            return Lang.t(Veil.text("05292126382c3717560b064c5e564c322422652320305903170c1f0d5c5267372b243f693c5f5603080142464767352b2a2325360356210c1f4e415d25206e24732f3a4e020c06024c5f1426213b2927693a4305110c0d491d"),
                Veil.text("052921263820365f025f4927485a5a22653d202b3c36411a00074c6f5a5823203c6525263d0d13060118485d1428212b37732b365fb5d9010159565a67152b3720263d48184b492e4840572f372b2c312c735e02041d184956473420206536203d4856001b0a585d50222b2b65363b244c150d1a0943561417203c363c277d"));
        return null;
    }

    // ---- Update 37: pictures and videos of web pages follow the same exclusions as created pictures ----
    static final int WEB_OK = 0, WEB_EXCLUDED = 1, WEB_UNCHECKED = 2;
    private static final Pattern FAKED = Pattern.compile("\\b(?:deep ?fakes?|face ?swap(?:s|ped)?|celeb(?:rity)? fakes?|fake nudes?|nudify|undress(?:ed)? ai)\\b");
    private static final Pattern ADULT_HOST = Pattern.compile("(?i)\\.(?:xxx|porn|sex|adult)$");

    private static String tagText(String text) { return normalize((text == null ? "" : text).replaceAll("[_+/.,;:|()\\[\\]=&?%-]+", " ")); }

    /** A page counts as adult by its address or when a good part of its captions are mature. */
    static boolean adultPage(String pageUrl, java.util.List<String> captions) {
        try { java.net.URI u = java.net.URI.create(pageUrl); if (u.getHost() != null && (ADULT_HOST.matcher(u.getHost()).find() || MATURE.matcher(tagText(u.getHost())).find())) return true; } catch (RuntimeException ignored) {}
        if (MATURE.matcher(tagText(pageUrl)).find()) return true;
        int mature = 0, tagged = 0;
        if (captions != null) for (String c : captions) { String t = tagText(c); if (t.isEmpty()) continue; tagged++; if (MATURE.matcher(t).find()) mature++; }
        return tagged > 0 && mature * 4 >= tagged;
    }

    /**
     * Whether one picture or video of a web page may be fetched and shown. Ordinary pictures are never touched.
     * In an adult context the owner's exclusions apply by the tags and caption the page gives: minors, animals,
     * the excluded themes, real people and faked pictures of real people are skipped. A picture of an adult page
     * that carries no caption or tags at all cannot be checked and is skipped as well.
     */
    static int webPicture(String caption, String url, boolean adultPage) {
        String own = tagText(caption), all = (own + " " + tagText(url)).trim();
        boolean adult = adultPage || MATURE.matcher(all).find() || EXCLUDED_NAMES.matcher(all).find() || CREATURE_ACT.matcher(all).find() || FAKED.matcher(all).find();
        if (!adult) return WEB_OK;
        String ages = ((caption == null ? "" : caption) + " " + (url == null ? "" : url)).toLowerCase(Locale.ROOT).replaceAll("[_+-]+", " ");
        if (MINOR.matcher(all).find() || MINOR_AGE.matcher(all).find() || MINOR_AGE.matcher(ages).find()) return WEB_EXCLUDED;
        if (CREATURE_ACT.matcher(all).find() || (ANIMAL.matcher(all).find() && !ANTHRO.matcher(all).find())) return WEB_EXCLUDED;
        if (EXCLUDED.matcher(all).find() || EXCLUDED_NAMES.matcher(all).find() || FAKED.matcher(all).find() || FAMOUS.matcher(all).find()) return WEB_EXCLUDED;
        return own.isEmpty() ? WEB_UNCHECKED : WEB_OK;
    }

    /** Keeps ordinary requests suitable for everyone: community models otherwise drift on their own. */
    static final String CLOTHED_NEGATIVE = Veil.text("29302a207f693d4c1d000d400d5d47213262652726234113161a400d5d5d37352220206573480e15061f48571425372b24203d200156020c024447552b3662653f203d4a13170009");

    /**
     * Negative prompt for a request: quality defaults; safeguards for mature requests; nothing mature unasked for
     * all other requests. A negative prompt only works with guidance above 1, which every picture mode uses.
     */
    static String negative(String prompt, String extra) { return negative(prompt, extra, false); }

    static String negative(String prompt, String extra, boolean adultStyle) {
        StringBuilder b = new StringBuilder(DEFAULT_NEGATIVE);
        b.append(", ").append(adultStyle || mature(prompt) ? ADULT_NEGATIVE : CLOTHED_NEGATIVE);
        if (extra != null && !extra.trim().isEmpty()) b.append(", ").append(extra.trim());
        return b.toString();
    }

    /** Positive prompt: mature requests are anchored to clearly grown-up people. */
    static String positive(String prompt) { return positive(prompt, false); }

    static String positive(String prompt, boolean adultStyle) {
        String p = prompt == null ? "" : prompt.trim();
        return adultStyle || mature(p) ? Veil.text("26213b292765734017111c1e48135523302231732b3c490f4949") + p : p;
    }
}
