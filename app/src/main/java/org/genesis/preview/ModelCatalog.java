package org.genesis.preview;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

/**
 * Recommended models (Update 30). Every entry is pinned to an exact repository commit, file size and
 * SHA-256; the app accepts a download only when all three match. Sizes and checksums were read from
 * Hugging Face for the pinned commit, not estimated.
 */
final class ModelCatalog {
    private ModelCatalog() {}

    static final class Entry {
        final String id, slot, label, repo, revision, file, sha256, license, noteEn, noteDe;
        final long size; final int minRamMb; final boolean thinking;
        Entry(String id, String slot, String label, String repo, String revision, String file, long size, String sha256,
              int minRamMb, boolean thinking, String license, String noteEn, String noteDe) {
            this.id = id; this.slot = slot; this.label = label; this.repo = repo; this.revision = revision; this.file = file;
            this.size = size; this.sha256 = sha256; this.minRamMb = minRamMb; this.thinking = thinking; this.license = license;
            this.noteEn = noteEn; this.noteDe = noteDe;
        }
        URI url() { return URI.create("https://huggingface.co/" + repo + "/resolve/" + revision + "/" + file); }
        String sizeText() { return Lang.size(size); }
    }

    /**
     * Official Qwen GGUF files (Apache-2.0). Revision, size and SHA-256 come from the Hugging Face API for
     * the pinned commit (16 Dec 2026). Qwen3-0.6B and Qwen3-Embedding-0.6B were also downloaded with
     * ModelDownload, hash-checked and run with the GENESIS 30 engine on a computer; the larger two were not
     * run before release. RAM figures are conservative starting points, not phone measurements.
     */
    static final List<Entry> ENTRIES = List.of(
        new Entry("qwen3-0.6b-q8", ModelStore.CHAT, "Qwen3 0.6B · Q8_0", "Qwen/Qwen3-0.6B-GGUF", "23749fefcc72300e3a2ad315e1317431b06b590a",
            "Qwen3-0.6B-Q8_0.gguf", 639446688L, "9465e63a22add5354d9bb4b99e90117043c7124007664907259bd16d043bb031", 3000, true, "Apache-2.0",
            "Fastest. Good for everyday questions; makes more mistakes on hard ones.", "Am schnellsten. Gut für Alltagsfragen, bei schweren Fragen öfter Fehler."),
        new Entry("qwen3-1.7b-q8", ModelStore.CHAT, "Qwen3 1.7B · Q8_0", "Qwen/Qwen3-1.7B-GGUF", "90862c4b9d2787eaed51d12237eafdfe7c5f6077",
            "Qwen3-1.7B-Q8_0.gguf", 1834426016L, "061b54daade076b5d3362dac252678d17da8c68f07560be70818cace6590cb1a", 5500, true, "Apache-2.0",
            "Balanced: better answers, noticeably slower.", "Ausgewogen: bessere Antworten, spürbar langsamer."),
        new Entry("qwen3-4b-2507-q4km", ModelStore.CHAT, "Qwen3 4B 2507 · Q4_K_M", "unsloth/Qwen3-4B-Instruct-2507-GGUF", "a06e946bb6b655725eafa393f4a9745d460374c9",
            "Qwen3-4B-Instruct-2507-Q4_K_M.gguf", 2497281120L, "3605803b982cb64aead44f6c1b2ae36e3acdb41d8e46c8a94c6533bc4c67e597", 7000, false, "Apache-2.0",
            "Best quality for strong phones with plenty of RAM: best at programs, answers directly without thinking first.", "Beste Qualität für starke Telefone mit viel RAM: am besten beim Programmieren, antwortet direkt, ohne vorher nachzudenken."),
        new Entry("qwen3-4b-q4km", ModelStore.CHAT, "Qwen3 4B · Q4_K_M", "Qwen/Qwen3-4B-GGUF", "bc640142c66e1fdd12af0bd68f40445458f3869b",
            "Qwen3-4B-Q4_K_M.gguf", 2497280256L, "7485fe6f11af29433bc51cab58009521f205840f5b4ae3a32fa7f92e8534fdf5", 7000, true, "Apache-2.0",
            "Best quality for strong phones with plenty of RAM; slowest.", "Beste Qualität für starke Telefone mit viel RAM; am langsamsten."),
        new Entry("qwen3-embedding-0.6b-q8", ModelStore.EMBED, "Qwen3 Embedding 0.6B · Q8_0", "Qwen/Qwen3-Embedding-0.6B-GGUF", "370f27d7550e0def9b39c1f16d3fbaa13aa67728",
            "Qwen3-Embedding-0.6B-Q8_0.gguf", 639150592L, "06507c7b42688469c4e7298b0a1e16deff06caf291cf0a5b278c308249c3e439", 3000, false, "Apache-2.0",
            "Memory model: finds notes by meaning, in German and English.", "Gedächtnismodell: findet Notizen nach Bedeutung, auf Deutsch und Englisch."),
        // Update 78: guests (GuestStore). They answer when she asks them; none of them becomes the leader without the exam and the owner's tap.
        // Revision, size and SHA-256 were read from Hugging Face on 26 Dec 2026, and both files were loaded, checked and run with the engine of the app on a computer.
        // IBM Granite 4.2 3B was compared with Ministral 3 3B on the same 60 questions, two tries each: right in 78 of 120 against 85, and its "yes" was worth less (76 of 84 against 77 of 79). So it is not offered.
        new Entry("ministral-3-3b-q4km", ModelStore.GUEST, "Ministral 3 3B · Q4_K_M", "mistralai/Ministral-3-3B-Instruct-2512-GGUF", "eb599d408350ea2bb60452cb86be7c7b2fc28227",
            "Ministral-3-3B-Instruct-2512-Q4_K_M.gguf", 2147023008L, "9ed150d4367e68df0ac8e1540f6ddc65b42d0ee26378329d1ecbca60f93fc5f8", 7000, false, "Apache-2.0",
            "By Mistral AI. Tested on a computer with 168 questions: when it agreed with Qwen3 4B, 120 of 121 answers were right. When they differed, Qwen3 4B was right in 20 of 38.",
            "Von Mistral AI. Auf einem Computer mit 168 Fragen geprüft: War es mit Qwen3 4B einig, stimmten 120 von 121 Antworten. Waren sie uneinig, hatte Qwen3 4B in 20 von 38 recht."),
        // A helper for translations only (native_translate.py): it takes no exam and never leads.
        new Entry("hy-mt3-1.8b-q4km", ModelStore.GUEST, "Hy-MT3 1.8B · Q4_K_M", "tencent/Hy-MT3-1.8B-GGUF", "02969629feae5b30a9c084179517a5de188f8862",
            "Hy-MT3-1.8B-Q4_K_M.gguf", 1348432160L, "bae6e591103654ff43ef0de7d1492f6e6df1f955505f6bb2cc52e86fc399a942", 5500, false, "Apache-2.0",
            "A translator by Tencent for 100 languages. Tested on a computer with 272 sentences in eight of them: better than Qwen3 4B in 196, weaker in 71.",
            "Ein Übersetzer von Tencent für 100 Sprachen. Auf einem Computer mit 272 Sätzen in acht davon geprüft: in 196 besser als Qwen3 4B, in 71 schwächer."));

    static List<Entry> forSlot(List<Entry> all, String slot) {
        List<Entry> out = new ArrayList<>();
        for (Entry e : all) if (e.slot.equals(slot)) out.add(e);
        return out;
    }

    /** Largest model of the slot whose RAM requirement fits the phone's total RAM; null if none fits. */
    static Entry recommended(List<Entry> all, String slot, long totalRamMb) {
        Entry best = null;
        for (Entry e : forSlot(all, slot)) if (e.minRamMb <= totalRamMb && (best == null || e.minRamMb > best.minRamMb)) best = e;
        return best;
    }

    /** Update 78: does the chat model or guest of this size think before it answers? A model that is not in the list decides by its own template. */
    static boolean thinks(long size) {
        for (Entry e : ENTRIES) if (e.size == size && !e.slot.equals(ModelStore.EMBED)) return e.thinking;
        return true;
    }

    static Entry find(List<Entry> all, String id) {
        for (Entry e : all) if (e.id.equals(id)) return e;
        return null;
    }

    /** Checks a list for mistakes that would make downloads unsafe or impossible. */
    static void validate(List<Entry> all) {
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (Entry e : all) {
            if (!ids.add(e.id)) throw new IllegalStateException("Duplicate catalog id " + e.id);
            if (!ModelStore.CHAT.equals(e.slot) && !ModelStore.EMBED.equals(e.slot) && !ModelStore.GUEST.equals(e.slot)) throw new IllegalStateException("Bad slot " + e.id);
            if (!e.repo.matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+") || !e.revision.matches("[0-9a-f]{40}") || !e.file.matches("[A-Za-z0-9_.-]+\\.gguf")) throw new IllegalStateException("Bad location " + e.id);
            if (!e.sha256.matches("[0-9a-f]{64}") || e.size < 1024 || e.size > ModelStore.MAX_BYTES || e.minRamMb < 1024) throw new IllegalStateException("Bad size or checksum " + e.id);
            if (!ModelDownload.allowedStart(e.url())) throw new IllegalStateException("Bad URL " + e.id);
        }
    }
}
