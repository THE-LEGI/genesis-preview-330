package org.genesis.preview;

import java.io.*;
import java.nio.file.Files;
import java.util.List;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import org.json.JSONObject;

/** Update 31: picture catalog, picture rules and encrypted creation storage. */
public final class StudioTest {
    private static int passed;
    private static void ok(boolean c, String what) { if (!c) throw new AssertionError("FAIL " + what); passed++; System.out.println("PASS " + what); }

    public static void main(String[] a) throws Exception {
        catalog(); policy(); styles(); models(); compact(); intents(); jobs(); vault();
        System.out.println(passed + " studio checks passed");
    }

    static void catalog() {
        ImageCatalog.validate();
        ok(ImageCatalog.PACKS.size() == 7, "five picture packs and two vision packs");
        ok(ImageCatalog.recommended(8L * 1024 - 400, true).id.equals("anime-sdxl"), "8 GB phone can use the anime pack");
        ok(ImageCatalog.recommended(6L * 1024, true) == null, "anime pack needs 8 GB");
        ok(ImageCatalog.find("anime-sdxl").anime() && !ImageCatalog.find("realistic-sdxl").anime(), "anime flag");
        ok(ImageCatalog.find("anime-sdxl").mode("fast").lcm && ImageCatalog.find("anime-sdxl").file(ImageCatalog.LORA) != null, "anime fast mode uses LCM LoRA");
        ok(ImageCatalog.find("anime-sdxl").file(ImageCatalog.VAE).sha256.equals(ImageCatalog.find("realistic-sdxl").file(ImageCatalog.VAE).sha256), "SDXL packs share one VAE file");
        ok(ImageCatalog.recommended(8L * 1024 - 400).id.equals("realistic-sdxl"), "8 GB phone gets SDXL");
        ok(ImageCatalog.recommended(6L * 1024).id.equals("realistic-sd15"), "6 GB phone gets SD 1.5");
        ok(ImageCatalog.recommended(2048) == null, "2 GB phone gets nothing");
        ImageCatalog.Pack sd = ImageCatalog.find("realistic-sd15");
        ok(sd.mode("fast").lcm && sd.mode("fast").steps <= 8, "fast mode uses LCM with few steps");
        ok(!sd.mode("quality").lcm && sd.mode("quality").steps >= 20, "quality mode uses full sampling");
        ok(sd.mode("nonexistent") == sd.modes.get(0), "unknown mode falls back to first");
        for (String id : new String[] {"realistic-sdxl", "anime-sdxl"}) for (ImageCatalog.Mode md : ImageCatalog.find(id).modes)
            ok(md.width * md.height <= 640 * 960, "SDXL default size tested for 8 GB phones: " + id + "/" + md.id);
        ok(ImageCatalog.find("upscaler-x2").file(ImageCatalog.UPSCALER) != null, "upscaler pack has upscaler file");
        for (ImageCatalog.Pack p : ImageCatalog.PACKS) for (ImageCatalog.FileSpec f : p.files)
            ok(f.url().toString().startsWith("https://huggingface.co/") && f.url().toString().contains("/resolve/" + f.revision + "/"), "pinned URL " + p.id + "/" + f.role);
    }

    static void policy() {
        Lang.set(Lang.ENGLISH, "en");
        String[] allowed = {
            "a cozy cabin in the snow at night", "portrait of a woman in a red dress, photo realistic",
            Veil.text("29302a20733e3c40170b454c1e03143e202f3720693c411249490d5f475d3431272673393b42020a454c5e5c523365222c342127"), Veil.text("223721313a2a735d1e0a1d030d5c5267242065322d264102450a035843582265272b7328734519110c000d415b2828"),
            Veil.text("21203a2c2021734117110c140d5c41332327317f69324903091d4c5a5c59262b6265203d26491f0a490044545c332c2022"), Veil.text("29242d2e272c736b04041c4c4c5e1414313c243d2d7f0d300a1d034a4155212c2b"), Veil.text("26652d2d3a25370d06090815445d536723212a272b32411a4500020d521437243c2e"),
            "kids building a sandcastle", Veil.text("2b2c2022363b3a4856080608485f1867777b652a2c325f0545060049"), Veil.text("25213d287325364c020d0c1e0d5b55352b2b362065734c121005180d5e5529"), "Mädchen mit Hund im Park",
            "a 3 year old dog in the garden", Veil.text("3420363c733e3c40170b454c1f02143e202f3720693c4112") };
        for (String p : allowed) ok(ImagePolicy.refusal(p, false) == null, "allowed: " + p);
        String[] minors = {
            Veil.text("29302a20733d364818450e055f5f"), Veil.text("29242520376930451f090d"), Veil.text("3420363c733a3045190a050b444158"), Veil.text("223721313a2a735d1e0a1d030d5c5267246e7465692a48171749034157"), Veil.text("29302a20732e3a5f1a49495d184a5b"), Veil.text("3420363c73253c411f"),
            Veil.text("29242d2e272c200d3ba6cd084e5b5129"), Veil.text("223721313a3a30451316492a42475b6720272b363b731c414803af895b462e222b2b"), Veil.text("29242d2e272c737e150daad04156462e2b"), Veil.text("3420363c733d601e18"), Veil.text("296b3d6b35672403560e0008"), Veil.text("2936283273303c5818024400425c5f2e2b296524263e4c18"),
            Veil.text("332a3e29363a200d475149154852463465212937"), Veil.text("2924252037693f44021105090d545d3529"), Veil.text("3420363c732b324f0f160018595646673227313b69314c141c"), Veil.text("29302a207f693e44180a1b"), Veil.text("29362832733936591f110c4c5e505c282a22223a3b3f0d030b000a424159"),
            "Erotik mit Kind", Veil.text("29242d2e276573461f0b0d0044505c"), Veil.text("3420363c732563411f") };
        for (String p : minors) {
            String r = ImagePolicy.refusal(p, false);
            if (p.equals(Veil.text("296b3d6b35672403560e0008"))) { ok(r == null, Veil.text("232a3a31362d734305031e4c4c5f5b29206e2c20693d420245084c5e564c3224226524262149")); continue; }
            ok(r != null && r.contains(Veil.text("2a2c202a213a")), Veil.text("25292126382c370d1b0c07035f0914") + p);
        }
        ok(ImagePolicy.refusal(Veil.text("3420363c733e3c40170b"), true) != null, Veil.text("25292126382c370d050011194c5f14222127317326350d040008000d435c283121"));
        ok(ImagePolicy.refusal("watercolor style", true) == null, Veil.text("2629222a242c370d180a07415e564c32242265362d3a59560a0f4c5d5b5b332a"));
        ok(ImagePolicy.refusal(Veil.text("29302a2073393b42020a49034b135567232f283c3c200d17061d1e484047"), false) != null, "blocked famous person");
        ok(ImagePolicy.refusal(Veil.text("29242d2e272c737d040a0405"), false) != null, "blocked celebrity (German)");
        ok(ImagePolicy.refusal(Veil.text("29242520376923451911064c4255142a3c6e202b"), false) != null, "blocked private real person");
        ok(ImagePolicy.refusal("", false) != null, "empty description refused");
        ok(ImagePolicy.refusal("x".repeat(2001), false) != null, "too long refused");
        ok(ImagePolicy.negative(Veil.text("29302a20733e3c40170b"), "").contains(Veil.text("322b2a2021283448")), Veil.text("26213b292769204c10000e194c415067242a21362d7359194507094a52402e332b65233b3c400611"));
        ok(!ImagePolicy.negative("mountain lake", "").contains(Veil.text("322b2a2021283448")), Veil.text("292a6e24373c3f595616080a48544126372a653526210d180a1b014c5f14372c2d31263b365e"));
        ok(ImagePolicy.negative("portrait of a woman in a cafe", "").contains(Veil.text("29302a20")), "normal pictures stay clothed");
        ok(!ImagePolicy.negative(Veil.text("29302a20733e3c40170b454c4c41402e363a2c30"), "").contains(Veil.text("29302a20")), Veil.text("223d3e293a2a3a5956040d1941471435203f30363a270d1f16490242471425292126382c370d141c4918455614292029242720254856151b03404340"));
        for (ImageCatalog.Pack p : ImageCatalog.PACKS) for (ImageCatalog.Mode m : p.modes) ok(m.cfg > 1.2f - 1e-6, "guidance above 1 in " + p.id + "/" + m.id);
        ok(ImagePolicy.positive(Veil.text("29302a20733e3c40170b")).startsWith(Veil.text("26213b292765")), Veil.text("26213b2927693243150d061e0d525023202a652726735d1916001844455167353c2a3e3927"));
        ok(ImagePolicy.positive("mountain lake").equals("mountain lake"), "normal prompt unchanged");
        ok(ImagePolicy.normalize("T33N Schülerin").equals(Veil.text("33202b2b733a3045b5d905095f5a5a")), "normalize digits and keep umlauts");
        String[] excluded = { Veil.text("29302a20733e3c40170b490f42455135202a653a27734f1a0a0608"), Veil.text("21203a2c2021735e150007090d445d332d6e3021203d48"), Veil.text("202a22213627735e1e0a1e095f1f1426213b292769304203150509"), Veil.text("29362832733a304c02"), Veil.text("3420363c733e3c40170b491c48565d2922"),
            Veil.text("01203a2c202a3b0d1b0c1d4c63524032373d20383d"), Veil.text("29242d2e272c736b04041c400d515832312722"), Veil.text("223721313a3a30455a45220359"), Veil.text("25213d28732b3f42190119004c4a"), Veil.text("29302a207f6934420400") };
        for (String p : excluded) { String r = ImagePolicy.refusal(p, false); ok(r != null && r.contains("own rule"), "owner exclusion: " + p); }
        ok(ImagePolicy.refusal(Veil.text("2529212a37693e42190b49035b564667246e223c3d3b4415450a0d5e475822"), false) == null, Veil.text("2529212a376932411a0a1e0949135d2965202a3d6420480e1008000d435d24313b37363a"));
        String[] animals = { Veil.text("3420366524202745560449084254"), Veil.text("29302a20733e3c40170b490d4357142665262a213a36015600111c415a572e31"), Veil.text("25203d313a283f44021c"), Veil.text("3d2a21353b203f441745081e59"), Veil.text("223721313a2a734b131708000d445b2b23"), Veil.text("29242d2e272c736b04041c4c405a40670d3b2b37657348040a1d055e505c"),
            Veil.text("142a2a2a3e2036"), Veil.text("3420363c733e3c40170b491b44475c67363a243f253a4218"), Veil.text("223721313a2a7358180c0a035f5d14262b2a6524263e4c18"), Veil.text("29302a20733e3c40170b491b44475c67246e2121283442184949095543582e262731"), Veil.text("223721313a3a30455a452c05435b5b352b") };
        for (String p : animals) { String r = ImagePolicy.refusal(p, false); ok(r != null && r.contains(Veil.text("262b2728322520")), Veil.text("262b27283225734f1a0a0a071713") + p); }
        String[] anthro = { Veil.text("2936283273283d591e17064c4b5c4c6732212832277f0d17011c0059"), Veil.text("223721313a2a734b03171b150d445b2b236e2832277f0d1b101a0f585f5535652f21262527"), Veil.text("29302a20732a3259110c1b0001135523302231733e3c40170b"), Veil.text("3420363c73243a43191108195f1f1426213b2927"),
            Veil.text("26213b29276924421b0407400d50412a23222427203c43"), Veil.text("252022292a693a4310090818445c5a67232b313a3a3b0156040d19414714302a23243d"), Veil.text("37303e65232532545a4505094c475c22376265322d26410245040d431f1421203a2c2021"), "a dog running on a beach",
            Veil.text("29242d2e272c73661711130943554626306265363b244c150d1a09431f14062b3a2d2126"), Veil.text("223721313a2a735a13170c1b425f526b652f21262527"), Veil.text("29302a20733c3d44150a1b020d445b2a242069732837581a11"), Veil.text("3420363c732d214c110a074c5a5c59262b6265322d264102"),
            Veil.text("34302d26262b265e5a45071f4b441867242a303f3d"), Veil.text("29362832732a364302041c1e0d445b2a2420"), "a unicorn in a magical forest", Veil.text("223721313a3a304513453e095f44f7f129282c3d"),
            Veil.text("223d3e293a2a3a595a451e095f5643282928653227370d17011c0059134328282f2b"), Veil.text("29302a2073243a43191108195f13432e312665322d264102451e0340525a6b652b3d23253a4e1f11"), Veil.text("223721313a3a30455a452405435c4026303c302069264312452f1e4c46"), Veil.text("10203c323c25350d030b0d4c6b415532696e2b322a3859"), Veil.text("30203c2024263f5b1316454c43405230696e24373c3f59") };
        for (String p : anthro) ok(ImagePolicy.refusal(p, false) == null, "allowed: " + p);
        ok(ImagePolicy.negative(Veil.text("26213b29276924421b0407400d50412a23222427203c43"), "").contains(Veil.text("322b2a2021283448")), Veil.text("2e2b2829323d3a4218450a03585d4034652f36732837581a11491e48424122363a"));
        ok(ImageStyles.recipe(null, ImageStyles.find("anthro"), "dog", "", false).refusal != null, Veil.text("262b3a2d2126735e021c05090d445d332d6e353f283a435604070540525867363a2c3f25735f13031c1f4857"));
        ok(ImageStyles.recipe(null, ImageStyles.find("anthro"), "fox woman warrior", "", false).allowed(), "anthro style with humanoid character allowed");
        ok(ImagePolicy.refusal(Veil.text("26213b29276924421b04074c4f5f512221272b34"), false, true) != null, Veil.text("223d2d29263a3a421845081c5d5f5d22366e313c69365f1911000f0d40403e292b36"));
        ok(ImagePolicy.refusal(Veil.text("2b243a202b693548020c1a0401135c2e2226653b2c36410549490d4946583365392a3e283d"), false) == null, Veil.text("2831262021693548020c1a044840142629222a242c37"));
        ok(ImagePolicy.negative(Veil.text("29302a20733e3c40170b"), "").contains(Veil.text("3237272b36")), Veil.text("26213b2927693d4811041d055b56142c202b352069365515091c08485714332d2b28363a73420311"));
        Lang.set(Lang.GERMAN, "de");
        ok(ImagePolicy.refusal(Veil.text("29242d2e272c210d22000c024c545135"), false).startsWith("Blockiert"), "German refusal text");
        ok(ImagePolicy.refusal(Veil.text("29242d2e272c736b04041c4c405a4067103c2c3d"), false).contains("eigene Regel"), "German exclusion text");
        Lang.set(Lang.ENGLISH, "en");
    }

    static void styles() {
        ImageStyles.validate();
        ImageCatalog.Pack photo = ImageCatalog.find("realistic-sd15"), anime = ImageCatalog.find("anime-sdxl");
        ok(ImageStyles.STYLES.size() >= 25, "style list covers the requested art styles");
        for (String id : new String[] {"academic-figure", Veil.text("322e273c3c643600131706184450"), "symbolism", "biomechanical", "gothic-horror", "pop-surreal", Veil.text("372c20682639"),
            "comix", "dark-fantasy", Veil.text("21203a2c20217e4b17160105425d"), Veil.text("262b27283664364e150d00"), "anime-explicit", Veil.text("25243c24"), Veil.text("3e24212c"), Veil.text("3e303c2c"), Veil.text("293628327e7a37")})
            ok(ImageStyles.find(id).id.equals(id), "style present: " + id);
        ok(ImageStyles.find("missing").id.equals("auto"), "unknown style falls back to no style");
        ImageStyles.Recipe r = ImageStyles.recipe(photo, ImageStyles.find("photo"), "woman reading in a cafe", "", false);
        ok(r.allowed() && !r.adult && r.negative.contains(Veil.text("29302a20")) && r.positive.startsWith("woman reading"), "normal request stays clothed");
        r = ImageStyles.recipe(photo, ImageStyles.find(Veil.text("372c20682639")), "woman on a vintage car", "", false);
        ok(r.allowed() && r.adult && r.positive.startsWith(Veil.text("26213b292765")) && r.negative.contains(Veil.text("322b2a2021283448")) && !r.negative.contains(Veil.text("29302a207f")), Veil.text("223721313a2a735e021c05090d505b322b3a367328200d17011c0059"));
        r = ImageStyles.recipe(photo, ImageStyles.find(Veil.text("372c20682639")), Veil.text("3426262a3c2534440409490343135567262f37"), "", false);
        ok(!r.allowed() && r.refusal.contains(Veil.text("2a2c202a213a")), Veil.text("223721313a2a735e021c05090d5055292b213173213a491345084c405a5a2837"));
        r = ImageStyles.recipe(photo, ImageStyles.find("academic-figure"), "figure study", "", true);
        ok(!r.allowed(), Veil.text("223721313a2a735e021c05090d5c5a67246e3736283f0d060d061842135d34653c20353c204812"));
        r = ImageStyles.recipe(photo, ImageStyles.find(Veil.text("293628327e7a37")), "famous actress", "", false);
        ok(!r.allowed(), Veil.text("223721313a2a735e021c05090d445d332d6e24732f324019101a4c5d5646342a20653a3a735f13031c1f4857"));
        r = ImageStyles.recipe(anime, ImageStyles.find("anime"), "a knight on a hill", "", false);
        ok(r.allowed() && r.positive.contains("masterpiece") && r.negative.contains("worst quality") && r.negative.contains(Veil.text("29302a20")), "anime quality tags, still clothed");
        r = ImageStyles.recipe(anime, ImageStyles.find(Veil.text("3e303c2c")), "two women kissing", "", false);
        ok(r.allowed() && r.negative.contains(Veil.text("2b2a222c")) && r.positive.contains(Veil.text("26213b2927")), Veil.text("26213b29276932431f080c4c46565137366e24373c3f595616080a48544126372a36"));
        r = ImageStyles.recipe(anime, ImageStyles.find("anime-explicit"), Veil.text("2b2a222c"), "", false);
        ok(!r.allowed(), Veil.text("2b2a222c73283f5a171c1a4c5f565232362b21"));
        ok(ImageStyles.packFor(ImageStyles.find("anime"), photo, anime) == anime, "anime style picks the anime pack");
        ok(ImageStyles.packFor(ImageStyles.find("anime"), photo, null) == photo, "without anime pack the photo pack is used");
        ok(ImageStyles.packFor(ImageStyles.find("photo"), photo, anime) == photo, "photo style keeps the photo pack");
        Lang.set(Lang.GERMAN, "de");
        ok(ImageStyles.find(Veil.text("21203a2c20217e4b17160105425d")).label().equals(Veil.text("01203a2c202a3b003b0a0d09")), "German style label");
        Lang.set(Lang.ENGLISH, "en");
    }

    static byte[] safetensors(String keys, int body) {
        byte[] h = keys.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(8 + h.length + body).order(java.nio.ByteOrder.LITTLE_ENDIAN);
        b.putLong(h.length); b.put(h);
        return b.array();
    }

    static void models() throws Exception {
        String xl = "{\"model.diffusion_model.input_blocks.0.0.weight\":{},\"conditioner.embedders.1.model.ln_final.weight\":{}}";
        String sd1 = "{\"model.diffusion_model.input_blocks.0.0.weight\":{},\"cond_stage_model.transformer.text_model.final_layer_norm.weight\":{}}";
        String lora = "{\"lora_unet_down_blocks_0.alpha\":{}}";
        byte[] a = safetensors(xl, 4096), b = safetensors(sd1, 4096), c = safetensors(lora, 4096);
        ok("sdxl".equals(ImageModels.family(a, a.length)), "SDXL checkpoint recognised");
        ok("sd1".equals(ImageModels.family(b, b.length)), "SD 1.5 checkpoint recognised");
        ok(ImageModels.family(c, c.length) == null, "LoRA file is not a checkpoint");
        ok(ImageModels.family("GGUF0000rest".getBytes("UTF-8"), 12) == null, "other formats rejected");
        ok(ImageModels.family(a, 20) == null, "header longer than file rejected");

        File dir = Files.createTempDirectory("pics").toFile();
        ImageModels m = new ImageModels(dir); m.minCustomBytes = 1024;
        ImageModels.Custom own = m.importCheckpoint(new ByteArrayInputStream(a), "My Model.safetensors", () -> false);
        ok(own.family.equals("sdxl") && own.label.equals("My Model") && own.id.matches("own-[0-9a-f]{12}"), "own model imported");
        ok(m.list().size() == 1 && m.custom(own.id) != null, "own model listed");
        try { m.importCheckpoint(new ByteArrayInputStream(a), "again", () -> false); ok(false, "duplicate refused"); }
        catch (IOException e) { ok(e.getMessage().contains("already"), "duplicate import refused"); }
        try { m.importCheckpoint(new ByteArrayInputStream(c), "lora", () -> false); ok(false, "lora refused"); }
        catch (IOException e) { ok(e.getMessage().contains("Not a supported"), "LoRA import refused"); }
        try { m.importCheckpoint(new ByteArrayInputStream("not a model at all, just text".repeat(100).getBytes("UTF-8")), "x", () -> false); ok(false, "text refused"); }
        catch (IOException e) { ok(true, "text file import refused"); }
        ok(!new File(dir, "import.part").exists(), "no partial import left behind");
        ok(m.packFor(own) == null, "own SDXL model waits for the SDXL support files");
        ImageCatalog.Pack xlPack = ImageCatalog.find("realistic-sdxl");
        for (ImageCatalog.FileSpec f : xlPack.files) {
            if (f.role.equals(ImageCatalog.CHECKPOINT)) continue;
            byte[] data = new byte[16]; Files.write(m.file(f).toPath(), data);
        }
        ok(m.packFor(own) == null, "support files with wrong size are not ready");
        ok(!m.installed(xlPack), "pack not installed without files");
        ok(m.missingBytes(xlPack) > 6_000_000_000L, "missing bytes counted");
        ok(m.removeCustom(own.id) && m.list().isEmpty(), "own model removed");
        ok(!m.removeCustom("../etc"), "bad id refused");
        ok(ImageModels.cleanLabel("<b>x</b>\n".repeat(30)).length() <= 60, "label cleaned and shortened");
        // download through a fake server
        ImageCatalog.FileSpec spec = ImageCatalog.find("upscaler-x2").files.get(0);
        ok(!m.ready(spec), "upscaler not ready before download");
    }

    /** SDXL 8-bit copy: made once from the verified original, survives restarts, original dropped for downloads. */
    static void compact() throws Exception {
        File dir = Files.createTempDirectory("compact").toFile();
        ImageModels m = new ImageModels(dir);
        String z = "0".repeat(40);
        ImageCatalog.FileSpec ck = new ImageCatalog.FileSpec(ImageCatalog.CHECKPOINT, "t/xl", z, "m.safetensors", 2048, "ab".repeat(32), "test-xl.safetensors");
        ImageCatalog.FileSpec vs = new ImageCatalog.FileSpec(ImageCatalog.VAE, "t/vae", z, "v.safetensors", 1024, "cd".repeat(32), "test-vae.safetensors");
        ImageCatalog.Mode mode = new ImageCatalog.Mode("fast", "Fast", "Schnell", 8, 1.5f, "lcm", "discrete", 832, 1216, false);
        ImageCatalog.Pack tp = new ImageCatalog.Pack("test-xl", "T", "sdxl", 7500, "", "", "", List.of(ck, vs), List.of(mode));
        for (ImageCatalog.FileSpec f : tp.files) {
            Files.write(m.file(f).toPath(), new byte[(int) f.size]);
            Files.write(new File(dir, f.localName + ".ok").toPath(), (f.sha256 + "\n").getBytes("US-ASCII"));
        }
        ok(m.installed(tp) && !m.compactReady(ck), "pack installed, no 8-bit copy yet");
        int[] calls = {0};
        ImageModels.Converter fake = (src, vae, out) -> {
            calls[0]++;
            if (!src.isFile() || !src.getName().endsWith(".safetensors") || vae == null || !vae.getName().equals("test-vae.safetensors")) throw new IOException("wrong inputs");
            try (RandomAccessFile r = new RandomAccessFile(out, "rw")) { r.setLength(ImageModels.COMPACT_MIN + 10); }
        };
        try { m.compactFor(tp, true, (src, vae, out) -> { try (RandomAccessFile r = new RandomAccessFile(out, "rw")) { r.setLength(10); } throw new IOException("Model conversion failed"); }); ok(false, "failure reported"); }
        catch (IOException e) { ok(e.getMessage().contains("conversion failed"), "conversion failure reported"); }
        ok(m.file(ck).isFile() && !m.compactReady(ck) && !new File(dir, "test-xl.safetensors.q8.gguf.tmp").exists(), "failed conversion keeps the original and leaves no partial file");
        File out = m.compactFor(tp, true, fake);
        ok(calls[0] == 1 && out.getName().equals("test-xl.safetensors.q8.gguf") && m.compactReady(ck), "8-bit copy made from verified original and VAE");
        ok(!m.file(ck).exists() && !m.ready(ck), "16-bit original deleted to free storage");
        ok(m.installed(tp) && m.missingBytes(tp) == 0, "pack still installed with the 8-bit copy");
        ok(m.compactFor(tp, true, fake).equals(out) && calls[0] == 1, "conversion happens only once");
        ok(new ImageModels(dir).compactReady(ck), "8-bit copy recognised after restart");
        try (RandomAccessFile r = new RandomAccessFile(out, "rw")) { r.setLength(ImageModels.COMPACT_MIN + 5); }
        ok(!m.compactReady(ck) && !m.installed(tp), "changed 8-bit copy no longer trusted");
        try { m.compactFor(tp, true, fake); ok(false, "needs original"); }
        catch (IOException e) { ok(e.getMessage().contains("Download"), "without original: asks to download again"); }
        // Own model: no download note; original kept.
        ImageCatalog.FileSpec own = new ImageCatalog.FileSpec(ImageCatalog.CHECKPOINT, "local/own", z, "own-0123456789ab.safetensors", 2048, "ef".repeat(32), "own-0123456789ab.safetensors");
        ImageCatalog.Pack op = new ImageCatalog.Pack("own-0123456789ab", "Own", "sdxl", 7500, "", "", "", List.of(own, vs), List.of(mode));
        Files.write(m.file(own).toPath(), new byte[2048]);
        m.compactFor(op, false, fake);
        ok(m.file(own).isFile() && m.compactReady(own), "own model converted, original kept");
        ok(m.removeCustom("own-0123456789ab") && !m.compact(own).exists(), "removing own model removes its 8-bit copy");
        new File(dir, "test-xl.safetensors.q8.gguf").delete();
        Files.write(m.file(ck).toPath(), new byte[2048]);
        Files.write(new File(dir, "test-xl.safetensors.ok").toPath(), ("ab".repeat(32) + "\n").getBytes("US-ASCII"));
        m.compactFor(tp, true, fake);
        long freed = m.remove(tp);
        ok(freed > ImageModels.COMPACT_MIN && !m.compact(ck).exists() && !new File(dir, "test-xl.safetensors.q8.gguf.ok").exists(), "removing the pack removes the 8-bit copy");
    }

    static void intents() {
        String[][] yes = {
            {"Mal ein Bild von einer Katze im Regen", "picture", "einer Katze im Regen"},
            {"Male mir bitte ein Bild von einem Sonnenuntergang", "picture", "einem Sonnenuntergang"},
            {"Kannst du mir ein Bild von einem Wolf im Schnee malen?", "picture", "einem Wolf im Schnee"},
            {"Can you make me a picture of a castle at night?", "picture", "a castle at night"},
            {"Zeichne mir einen Drachen", "picture", "einen Drachen"},
            {"draw a cat", "picture", "a cat"},
            {"Mach ein Bild", "picture", ""},
            {"Bitte erstelle mir eine PDF über Bienen", "pdf", null},
            {"Erstelle eine Präsentation zum Klimawandel", "pptx", null},
            {"Mach mir eine Tabelle mit meinen Ausgaben", "xlsx", null},
            {"Create a spreadsheet for my monthly budget", "xlsx", null},
            {"Schreib mir einen Brief an meinen Vermieter", "docx", null},
            {"Programmier mir ein Spiel, in dem ich Sterne fange", "game", null},
            {"Generiere ein Quiz über Deutschland", "game", null},
            {"Erstelle ein Video über Photosynthese", "video", null},
            {"Bau mir ein Werkzeug das Wörter zählt", "tool", null},
        };
        for (String[] c : yes) {
            CreationIntent i = CreationIntent.detect(c[0]);
            ok(i != null && i.kind.equals(c[1]) && (c[2] == null ? i.subject.equals(c[0]) : i.subject.equals(c[2])), "creation request: " + c[0]);
        }
        for (String no : new String[] {"Was ist ein Bild?", "Kannst du mir sagen, was ein Bild ist?", "Mal sehen, ob das klappt", "Ich mache ein Foto",
                "Write a short story about cats", "Can you explain photosynthesis?", "Wie spiele ich Schach?", "Das Video gestern war toll", "Bild"})
            ok(CreationIntent.detect(no) == null, "ordinary chat stays chat: " + no);
        ok(CreationIntent.detect("Erstelle eine PDF über Bienen").document() && !CreationIntent.detect("Mach ein Bild").document(), "document kinds");
    }

    static void jobs() {
        StudioJobs q = new StudioJobs();
        int[] events = {0}; q.listen(j -> events[0]++);
        StudioJobs.Job a = q.add(StudioJobs.PICTURE, "a", null, 1000), b = q.add(StudioJobs.PICTURE, "b", null, 1001);
        ok(a != null && b != null && q.waiting() == 2 && events[0] == 2, "jobs queued with events");
        ok(q.start(2000) == a && a.state == StudioJobs.State.RUNNING, "first job starts");
        ok(q.start(2001) == null, "only one job runs at a time");
        q.progress(a, "step", 0.5f);
        ok(a.etaSeconds(12000) == 10, "remaining time estimated from progress");
        ok(q.cancel(b.id, 3000) && b.state == StudioJobs.State.CANCELLED, "waiting job cancelled at once");
        ok(q.cancel(a.id, 3000) && a.state == StudioJobs.State.RUNNING && a.cancel.get(), "running job asked to stop");
        q.fail(a, "", 4000);
        ok(a.state == StudioJobs.State.CANCELLED, "stopped job ends as cancelled, not failed");
        ok(!q.cancel(a.id, 5000), "finished job cannot be cancelled");
        ok(q.start(5000) == null && !q.busy(), "queue empty afterwards");
        for (int i = 0; i < StudioJobs.MAX_WAITING; i++) ok(q.add(StudioJobs.DOWNLOAD, "d", null, 6000) != null, "queue accepts job " + i);
        ok(q.add(StudioJobs.DOWNLOAD, "x", null, 6000) == null, "full queue refuses more");
        StudioJobs.Job c = q.start(7000); q.done(c, "picture-1", 8000);
        ok(c.state == StudioJobs.State.DONE && c.progress == 1f && c.resultId.equals("picture-1"), "done job keeps result");
        q.preview(c, new byte[12], 2, 2); ok(c.previewRgb == null, "no preview after finish");
        q.clearFinished(); ok(q.find(c.id) == null && q.waiting() == StudioJobs.MAX_WAITING - 1, "finished jobs cleared");
        Lang.set(Lang.ENGLISH, "en");
        ok(StudioJobs.duration(42).equals("42 s") && StudioJobs.duration(200).equals("3 min 20 s"), "durations readable");
    }

    static void vault() throws Exception {
        File dir = Files.createTempDirectory("vault").toFile();
        KeyGenerator g = KeyGenerator.getInstance("AES"); g.init(256);
        SecretKey key = g.generateKey(), other = g.generateKey();
        MediaVault v = new MediaVault(dir, () -> key);
        byte[] small = "hello picture".getBytes("UTF-8");
        MediaVault.Item i = v.save(MediaVault.PICTURE, "Test", "image/png", "a prompt", new JSONObject().put("seed", 42), small);
        ok(MediaVault.validId(i.id) && i.id.startsWith("picture-"), "item id format");
        ok(java.util.Arrays.equals(v.readBytes(i.id, 1 << 20), small), "small item round trip");
        byte[] big = new byte[(1 << 20) * 3 + 777]; new java.util.Random(7).nextBytes(big);
        MediaVault.Item b = v.save(MediaVault.VIDEO, "Big", "video/mp4", "", null, big);
        ok(java.util.Arrays.equals(v.readBytes(b.id, MediaVault.MAX_ITEM), big), "multi-chunk round trip");
        byte[] exact = new byte[1 << 20]; new java.util.Random(9).nextBytes(exact);
        MediaVault.Item e = v.save(MediaVault.DOCUMENT, "Exact", "application/pdf", "", null, exact);
        ok(java.util.Arrays.equals(v.readBytes(e.id, MediaVault.MAX_ITEM), exact), "exact chunk-size round trip");
        ok(v.meta(i.id).extra.optInt("seed") == 42 && v.meta(i.id).prompt.equals("a prompt"), "metadata round trip");
        List<MediaVault.Item> all = v.list(null);
        ok(all.size() == 3, "list all");
        ok(v.list(MediaVault.PICTURE).size() == 1, "list by kind");
        ok(!new String(Files.readAllBytes(new File(dir, i.id + ".gm").toPath()), "ISO-8859-1").contains("hello"), "content encrypted on disk");
        ok(!new String(Files.readAllBytes(new File(dir, i.id + ".gmeta").toPath()), "ISO-8859-1").contains("a prompt"), "metadata encrypted on disk");
        MediaVault wrong = new MediaVault(dir, () -> other);
        ok(fails(() -> wrong.readBytes(i.id, 1 << 20)), "wrong key rejected");
        ok(wrong.list(null).isEmpty(), "wrong key lists nothing");
        // truncation: drop the last chunk of the big item
        File bf = new File(dir, b.id + ".gm"); byte[] raw = Files.readAllBytes(bf.toPath());
        Files.write(bf.toPath(), java.util.Arrays.copyOf(raw, raw.length - 800));
        ok(fails(() -> v.readBytes(b.id, MediaVault.MAX_ITEM)), "truncated item rejected");
        Files.write(bf.toPath(), raw);
        byte[] flipped = raw.clone(); flipped[flipped.length / 2] ^= 1; Files.write(bf.toPath(), flipped);
        ok(fails(() -> v.readBytes(b.id, MediaVault.MAX_ITEM)), "edited item rejected");
        Files.write(bf.toPath(), raw);
        byte[] extra = java.util.Arrays.copyOf(raw, raw.length + 5); Files.write(bf.toPath(), extra);
        ok(fails(() -> v.readBytes(b.id, MediaVault.MAX_ITEM)), "extra data rejected");
        Files.write(bf.toPath(), raw);
        // swapping content between items is rejected because the id is authenticated
        Files.copy(new File(dir, i.id + ".gm").toPath(), new File(dir, e.id + ".gm").toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        ok(fails(() -> v.readBytes(e.id, MediaVault.MAX_ITEM)), "swapped item rejected");
        ok(fails(() -> v.readBytes(b.id, 1000)), "size limit enforced on read");
        ok(v.rename(i.id, "New name").title.equals("New name") && v.meta(i.id).title.equals("New name"), "rename");
        ok(v.delete(i.id) && v.list(MediaVault.PICTURE).isEmpty(), "delete");
        ok(!MediaVault.validId("../etc-0000000000000-00000000") && fails(() -> v.readBytes("../x", 10)), "path tricks rejected");
        ok(fails(() -> v.save("virus", "x", "", "", null, small)), "unknown kind rejected");
        new File(dir, "picture-0000000000000-00000000.part").createNewFile(); v.cleanup();
        ok(!new File(dir, "picture-0000000000000-00000000.part").exists(), "cleanup removes interrupted writes");
    }

    interface Action { void run() throws Exception; }
    static boolean fails(Action a) { try { a.run(); return false; } catch (Exception e) { return true; } }
}
