package org.genesis.preview;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * Picture models (Update 31). Each pack is a set of files pinned to an exact Hugging Face commit, size and
 * SHA-256 (read from the Hugging Face API on 16 Dec 2026). A download is accepted only when all three match.
 * Everything runs on the phone; no picture or prompt leaves the device.
 */
final class ImageCatalog {
    private ImageCatalog() {}

    static final String CHECKPOINT = "checkpoint", VAE = "vae", LORA = "lora", PREVIEW = "preview", UPSCALER = "upscaler";
    /** Update 35: a vision-language model and its projector, used to understand pictures (not to create them). */
    static final String VISION = "vision", PROJECTOR = "projector";
    /** Update 78: a speech model in two halves (one listens, one writes) and the small finder of pauses, used to understand sound (not to create it). */
    static final String LISTENER = "listener", WRITER = "writer", PAUSES = "pauses";

    static final class FileSpec {
        final String role, repo, revision, file, sha256, localName; final long size;
        FileSpec(String role, String repo, String revision, String file, long size, String sha256, String localName) {
            this.role = role; this.repo = repo; this.revision = revision; this.file = file; this.size = size; this.sha256 = sha256; this.localName = localName;
        }
        URI url() { return URI.create("https://huggingface.co/" + repo + "/resolve/" + revision + "/" + file); }
    }

    /** A way of using a pack: steps, guidance and sampler tuned for speed or quality. */
    static final class Mode {
        final String id, labelEn, labelDe, sampler, scheduler; final int steps, width, height; final float cfg; final boolean lcm;
        Mode(String id, String labelEn, String labelDe, int steps, float cfg, String sampler, String scheduler, int width, int height, boolean lcm) {
            this.id = id; this.labelEn = labelEn; this.labelDe = labelDe; this.steps = steps; this.cfg = cfg; this.sampler = sampler;
            this.scheduler = scheduler; this.width = width; this.height = height; this.lcm = lcm;
        }
    }

    static final class Pack {
        final String id, label, family, license, noteEn, noteDe; final int minRamMb; final List<FileSpec> files; final List<Mode> modes;
        Pack(String id, String label, String family, int minRamMb, String license, String noteEn, String noteDe, List<FileSpec> files, List<Mode> modes) {
            this.id = id; this.label = label; this.family = family; this.minRamMb = minRamMb; this.license = license;
            this.noteEn = noteEn; this.noteDe = noteDe; this.files = files; this.modes = modes;
        }
        long totalBytes() { long t = 0; for (FileSpec f : files) t += f.size; return t; }
        FileSpec file(String role) { for (FileSpec f : files) if (f.role.equals(role)) return f; return null; }
        Mode mode(String id) { for (Mode m : modes) if (m.id.equals(id)) return m; return modes.get(0); }
        /** Anime and illustration packs; the others are photo-realistic. */
        boolean anime() { return family.endsWith("-anime"); }
        boolean sdxl() { return family.startsWith("sdxl"); }
        boolean vision() { return family.equals("vision"); }
        /** Her ears: speech in recordings and from the microphone becomes text. */
        boolean hearing() { return family.equals("hearing"); }
        /** Her reading glasses: what stands on a scan or on a photographed letter becomes text. */
        boolean reading() { return family.equals("reading"); }
        /** Whether the pack answers well in German (the small one does not). */
        boolean german() { return !id.equals("eyes-quick"); }
        String sizeText() { return Lang.size(totalBytes()); }
    }

    private static final String RV = "SG161222/Realistic_Vision_V6.0_B1_noVAE", RV_REV = "9a857a696b9aabbf509073e0aa55ec8200b6ef7d";
    private static final String XL = "SG161222/RealVisXL_V5.0_Lightning", XL_REV = "f4454158cedaab9f0688c199561d6c92525f3a85";
    private static final String AN = "cagliostrolab/animagine-xl-4.0", AN_REV = "2b7c1b397761bf5bd3cc42e5b39ec99314a75a96";
    private static final FileSpec SDXL_VAE = new FileSpec(VAE, "madebyollin/sdxl-vae-fp16-fix", "207b116dae70ace3637169f1ddd2434b91b3a8cd", "sdxl_vae.safetensors",
        334641162L, "235745af8d86bf4a4c1b5b4f529868b37019a10f7c0b2e79ad0abca3a22bc6e1", "sdxl-vae.safetensors");
    private static final FileSpec SDXL_PREVIEW = new FileSpec(PREVIEW, "madebyollin/taesdxl", "b20258aaef75ef61e659c1e0f14f251cf0ad153e", "diffusion_pytorch_model.safetensors",
        9793292L, "ff4824aca94dd6111e0340fa749347fb74101060d9712cb5ef1ca8f1cf17502f", "taesdxl.safetensors");

    static final List<Pack> PACKS = List.of(
        new Pack("realistic-sd15", "Realistic Vision 6 (SD 1.5)", "sd1", 4000, "CreativeML OpenRAIL-M · MIT · OpenRAIL++",
            "Photo-realistic people and scenes. Fast mode about 6 steps, quality mode about 25.",
            "Fotorealistische Menschen und Szenen. Schnell-Modus etwa 6 Schritte, Qualitäts-Modus etwa 25.",
            List.of(
                new FileSpec(CHECKPOINT, RV, RV_REV, "Realistic_Vision_V6.0_NV_B1_fp16.safetensors", 2132625894L,
                    "c48bfd159cd7a6507b128685e963c398fa72399cefafaf603781df50ce836cc7", "realistic-vision-6.safetensors"),
                new FileSpec(VAE, "stabilityai/sd-vae-ft-mse-original", "629b3ad3030ce36e15e70c5db7d91df0d60c627f", "vae-ft-mse-840000-ema-pruned.safetensors",
                    334641190L, "735e4c3a447a3255760d7f86845f09f937809baa529c17370d83e4c3758f3c75", "sd15-vae.safetensors"),
                new FileSpec(LORA, "latent-consistency/lcm-lora-sdv1-5", "cf2fced511dbe7e26c8d1d397e728fbab875db4b", "pytorch_lora_weights.safetensors",
                    134621556L, "8f90d840e075ff588a58e22c6586e2ae9a6f7922996ee6649a7f01072333afe4", "lcm-sd15.safetensors"),
                new FileSpec(PREVIEW, "madebyollin/taesd", "614f76814bbe30edbe2e627ace1c2234c81a2c0e", "diffusion_pytorch_model.safetensors",
                    9793292L, "db169d69145ec4ff064e49d99c95fa05d3eb04ee453de35824a6d0f325513549", "taesd.safetensors")),
            List.of(new Mode("fast", "Fast", "Schnell", 6, 1.5f, "lcm", "discrete", 512, 768, true),
                    new Mode("quality", "Quality", "Qualität", 25, 5.0f, "dpm++2m", "karras", 512, 768, false))),
        new Pack("realistic-sdxl", "RealVisXL 5 Lightning (SDXL)", "sdxl", 7500, "OpenRAIL++ · MIT",
            "Most realistic detail. Needs 8 GB RAM. Prepared once on the phone (8-bit). Slow: about 15+ minutes per picture; 2× upscaling adds sharpness.",
            "Realistischste Details. Braucht 8 GB RAM. Wird einmalig auf dem Handy vorbereitet (8 Bit). Langsam: etwa 15+ Minuten pro Bild; 2×-Hochskalieren macht es schärfer.",
            List.of(
                new FileSpec(CHECKPOINT, XL, XL_REV, "RealVisXL_V5.0_Lightning_fp16.safetensors", 6938065512L,
                    "fabcadd9330dcc4f9702063428d40b9d4d07168d8acefc819b8d1d9db466b3ec", "realvisxl-5-lightning.safetensors"),
                SDXL_VAE, SDXL_PREVIEW),
            List.of(new Mode("maximum", "Maximum", "Maximum", 6, 1.5f, "dpm++2m_sde", "karras", 640, 960, false))),
        new Pack("anime-sdxl", "Animagine XL 4.0 (anime & illustration)", "sdxl-anime", 7500, "CreativeML OpenRAIL++-M · CC BY-NC 4.0 (DMD2)",
            "Anime, manga, comic and illustration styles. Needs 8 GB RAM. Prepared once on the phone (8-bit). Fast mode: 4 steps (DMD2, non-commercial licence, private use).",
            "Anime-, Manga-, Comic- und Illustrationsstile. Braucht 8 GB RAM. Wird einmalig auf dem Handy vorbereitet (8 Bit). Schnell-Modus: 4 Schritte (DMD2, nicht-kommerzielle Lizenz, private Nutzung).",
            List.of(
                new FileSpec(CHECKPOINT, AN, AN_REV, "animagine-xl-4.0-opt.safetensors", 6938350040L,
                    "6327eca98bfb6538dd7a4edce22484a1bbc57a8cff6b11d075d40da1afb847ac", "animagine-xl-4.safetensors"),
                SDXL_VAE,
                // DMD2 4-step distillation (Yin et al. 2024). Tested on the build computer with this model at 640×960:
                // 4 steps followed the prompt better than 8 LCM steps; peak memory 4.2 GB with tiled decoding.
                new FileSpec(LORA, "tianweiy/DMD2", "be22767697a1f3ca656b73c776e15fa335c86c6c", "dmd2_sdxl_4step_lora_fp16.safetensors",
                    393854592L, "b3d9173815a4b595991c3a7a0e0e63ad821080f314a0b2a3cc31ecd7fcf2cbb8", "dmd2-sdxl-4step.safetensors"),
                SDXL_PREVIEW),
            List.of(new Mode("fast", "Fast", "Schnell", 4, 1.5f, "lcm", "discrete", 640, 960, true),
                    new Mode("quality", "Quality", "Qualität", 25, 5.0f, "euler_a", "discrete", 640, 960, false))),
        new Pack("upscaler-x2", "Real-ESRGAN 2×", "esrgan", 3000, "BSD-3-Clause",
            "Doubles width and height and sharpens details.", "Verdoppelt Breite und Höhe und schärft Details.",
            List.of(new FileSpec(UPSCALER, "ai-forever/Real-ESRGAN", "8110204ebf8d25c031b66c26c2d1098aa831157e", "RealESRGAN_x2.pth",
                67061725L, "c830d067d54fc767b9543a8432f36d91bc2de313584e8bbfe4ac26a47339e899", "esrgan-x2.pth")),
            List.of()),
        new Pack("upscaler-x4", "Real-ESRGAN 4×", "esrgan", 3000, "BSD-3-Clause",
            "Four times the width and height; slower.", "Vierfache Breite und Höhe; langsamer.",
            List.of(new FileSpec(UPSCALER, "ai-forever/Real-ESRGAN", "8110204ebf8d25c031b66c26c2d1098aa831157e", "RealESRGAN_x4.pth",
                67040989L, "aa00f09ad753d88576b21ed977e97d634976377031b178acc3b5b238df463400", "esrgan-x4.pth")),
            List.of()),
        // Picture understanding (Update 35). Sizes and checksums read from the Hugging Face API on 17 Dec 2026; both packs were
        // downloaded, hash-checked and run with the GENESIS 35 engine on a computer (German and English text read correctly
        // by the first one). Speed on a phone was not measured.
        new Pack("eyes-sharp", "Eyes: Qwen3-VL 2B", "vision", 6000, "Apache-2.0",
            "I describe a picture and read the text in it, in English and German. About 1–3 minutes per picture.",
            "Ich beschreibe ein Bild und lese den Text darin, auf Deutsch und Englisch. Etwa 1–3 Minuten pro Bild.",
            List.of(
                new FileSpec(VISION, "Qwen/Qwen3-VL-2B-Instruct-GGUF", "52d6c8ffea26cc873ac5ad116f8631268d7eb503", "Qwen3VL-2B-Instruct-Q4_K_M.gguf",
                    1107409952L, "089d75c52f4b7ffc56ba998ffc50aae89fcafc755f9e7208aacca281dca6c2ae", "eyes-qwen3vl-2b.gguf"),
                new FileSpec(PROJECTOR, "Qwen/Qwen3-VL-2B-Instruct-GGUF", "52d6c8ffea26cc873ac5ad116f8631268d7eb503", "mmproj-Qwen3VL-2B-Instruct-Q8_0.gguf",
                    445053216L, "f9a68fabba69c3b81e153367b2c7521030b0fa8bb0de400c9599c8e6725f9c82", "eyes-qwen3vl-2b-projector.gguf")),
            List.of()),
        new Pack("eyes-quick", "Eyes: SmolVLM2 500M", "vision", 3000, "Apache-2.0",
            "Small and fast picture understanding. Answers in English only and reads text less reliably.",
            "Kleines, schnelles Bildverständnis. Antwortet nur auf Englisch und liest Text weniger zuverlässig.",
            List.of(
                new FileSpec(VISION, "ggml-org/SmolVLM2-500M-Video-Instruct-GGUF", "ccd7aae53bcb1997355c2f094959e72b3642ce17", "SmolVLM2-500M-Video-Instruct-Q8_0.gguf",
                    436808704L, "6f67b8036b2469fcd71728702720c6b51aebd759b78137a8120733b4d66438bc", "eyes-smolvlm2-500m.gguf"),
                new FileSpec(PROJECTOR, "ggml-org/SmolVLM2-500M-Video-Instruct-GGUF", "ccd7aae53bcb1997355c2f094959e72b3642ce17", "mmproj-SmolVLM2-500M-Video-Instruct-Q8_0.gguf",
                    108785184L, "921dc7e259f308e5b027111fa185efcbf33db13f6e35749ddf7f5cdb60ef520b", "eyes-smolvlm2-500m-projector.gguf")),
            List.of()),
        // Speech (Update 78). Sizes and checksums were checked on the downloaded files. Measured on the build computer with 120 German and 120 English
        // recordings of FLEURS: 4.1 and 5.1 of 100 words differ from the written text. Speed on a phone was not measured.
        new Pack("ears", "Ears: Cohere Transcribe 2 Nano", "hearing", 4000, "Apache-2.0 · MIT",
            "I understand speech in sounds and videos and from the microphone, in English, German and twelve more languages.",
            "Ich verstehe Sprache in Tönen und Videos und vom Mikrofon, auf Deutsch, Englisch und in zwölf weiteren Sprachen.",
            List.of(
                new FileSpec(LISTENER, "ggml-org/cohere-transcribe-2.0-nano-GGUF", "b136349f147af4160b079e667e00601eda37a4a8", "mmproj-cohere-transcribe-2.0-nano-Q8_0.gguf",
                    383457888L, "8d63b09ac86cea21f190e35a3e7dabd0a1357499590fa9c7984c6e72c51ef90c", "ears-transcribe2-nano-listener.gguf"),
                new FileSpec(WRITER, "ggml-org/cohere-transcribe-2.0-nano-GGUF", "b136349f147af4160b079e667e00601eda37a4a8", "cohere-transcribe-2.0-nano-Q8_0.gguf",
                    89564544L, "f74c2d3aad7fd4d21a35d4f073c52f773174f23f08e45714310defbc5ca711b7", "ears-transcribe2-nano-writer.gguf"),
                new FileSpec(PAUSES, "handy-computer/silero-vad-v6.2-gguf", "a9b2d61c20ae4ddf3644edb34969e8185a485448", "silero-vad-v6.2-F32.gguf",
                    1241056L, "0d871a800c420fdd5d1b17a3aea4296d1c39608f0ff4a9295eb76457eb1c88e6", "ears-silero-vad-6.gguf")),
            List.of()),
        // Reading paper (Update 78). Sizes and checksums were checked on the downloaded files.
        new Pack("reader", "Reading glasses: GLM-OCR", "reading", 4000, "MIT",
            "I read letters, bills and scans: pages that are only a picture. In English, German and more languages. A few minutes per page.",
            "Ich lese Briefe, Rechnungen und Scans: Seiten, die nur ein Bild sind. Auf Deutsch, Englisch und in weiteren Sprachen. Ein paar Minuten pro Seite.",
            List.of(
                new FileSpec(VISION, "ggml-org/GLM-OCR-GGUF", "65a42de1148dbed2297e922b5dbc7d9b70c36578", "GLM-OCR-Q8_0.gguf",
                    950433408L, "45bc244a6446aff850521dc41f18bc8d7105ad5f0c2c8c28af04e7cc4f4d50b1", "reader-glm-ocr.gguf"),
                new FileSpec(PROJECTOR, "ggml-org/GLM-OCR-GGUF", "65a42de1148dbed2297e922b5dbc7d9b70c36578", "mmproj-GLM-OCR-Q8_0.gguf",
                    484403648L, "9c4b58e33e316ed142eb5dcb41abec3844d3e6e5dc361ffb782c3fa9d175141f", "reader-glm-ocr-projector.gguf")),
            List.of()));

    /** Picture-understanding packs, best first. */
    static List<Pack> eyes() {
        List<Pack> out = new ArrayList<>();
        for (Pack p : PACKS) if (p.vision()) out.add(p);
        return out;
    }

    /** Her ears: speech in recordings and from the microphone. */
    static Pack ears() { return find("ears"); }

    /** Her reading glasses: scans and photographed letters. */
    static Pack reader() { return find("reader"); }

    static Pack find(String id) { for (Pack p : PACKS) if (p.id.equals(id)) return p; return null; }

    static List<Pack> generators() {
        List<Pack> out = new ArrayList<>();
        for (Pack p : PACKS) if (!p.modes.isEmpty()) out.add(p);
        return out;
    }

    /** The best photo-realistic generator that fits the phone's RAM; null if none fits. */
    static Pack recommended(long totalRamMb) { return recommended(totalRamMb, false); }

    static Pack recommended(long totalRamMb, boolean anime) {
        Pack best = null;
        for (Pack p : generators())
            if (p.anime() == anime && p.minRamMb <= totalRamMb && (best == null || p.minRamMb > best.minRamMb)) best = p;
        return best;
    }

    static void validate() {
        java.util.Set<String> ids = new java.util.HashSet<>(), names = new java.util.HashSet<>();
        java.util.Map<String, String> shared = new java.util.HashMap<>(); // one local file name = one exact file, across packs
        for (Pack p : PACKS) {
            if (!ids.add(p.id) || !p.id.matches("[a-z0-9-]+")) throw new IllegalStateException("Bad pack id " + p.id);
            if (p.files.isEmpty()) throw new IllegalStateException("Empty pack " + p.id);
            boolean generator = !p.modes.isEmpty();
            if (generator && p.file(CHECKPOINT) == null) throw new IllegalStateException("No checkpoint " + p.id);
            if ((p.vision() || p.reading()) && (p.file(VISION) == null || p.file(PROJECTOR) == null || p.files.size() != 2)) throw new IllegalStateException("Incomplete vision pack " + p.id);
            if (p.hearing() && (p.file(LISTENER) == null || p.file(WRITER) == null || p.file(PAUSES) == null || p.files.size() != 3)) throw new IllegalStateException("Incomplete hearing pack " + p.id);
            if (!generator && !p.vision() && !p.reading() && !p.hearing() && p.file(UPSCALER) == null) throw new IllegalStateException("No upscaler " + p.id);
            for (FileSpec f : p.files) {
                if (!f.repo.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+") || !f.revision.matches("[0-9a-f]{40}") || !f.file.matches("[A-Za-z0-9_.-]+\\.(safetensors|pth|gguf)"))
                    throw new IllegalStateException("Bad location " + p.id);
                if (!f.sha256.matches("[0-9a-f]{64}") || f.size < 1024 || f.size > 8L * 1024 * 1024 * 1024) throw new IllegalStateException("Bad size or checksum " + p.id);
                if (!f.localName.matches("[a-z0-9-]+\\.(safetensors|pth|gguf)")) throw new IllegalStateException("Bad local name " + p.id);
                if (!names.add(p.id + "/" + f.localName)) throw new IllegalStateException("Duplicate file " + f.localName);
                String before = shared.putIfAbsent(f.localName, f.sha256);
                if (before != null && !before.equals(f.sha256)) throw new IllegalStateException("Two files named " + f.localName);
                if (!ModelDownload.allowedStart(f.url())) throw new IllegalStateException("Bad URL " + p.id);
            }
            for (Mode m : p.modes) {
                // Guidance must stay above 1: at exactly 1 the negative prompt (and its safeguards) is ignored.
                if (m.steps < 1 || m.steps > 60 || m.cfg < 1.2f || m.cfg > 12 || m.width % 64 != 0 || m.height % 64 != 0 || m.width > 1536 || m.height > 1536)
                    throw new IllegalStateException("Bad mode " + p.id + "/" + m.id);
                if (m.lcm && p.file(LORA) == null) throw new IllegalStateException("LCM mode without LoRA " + p.id);
            }
        }
    }
}
