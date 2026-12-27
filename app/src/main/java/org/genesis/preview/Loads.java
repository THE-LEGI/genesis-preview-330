package org.genesis.preview;

import android.app.AlertDialog;
import android.content.Context;
import java.io.File;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Update 78: what Gen can load to be able to do more: her language and memory models, her eyes and ears, picture models. Every load is a job of the
 * studio, so it goes on in the background with a visible notice, can be stopped, and goes on later where it was. It has a lane of its own there:
 * meanwhile she answers, and a picture goes on being painted.
 */
final class Loads {
    private Loads() {}
    /** What a load is good for. That decides how it is called. */
    enum Kind { BRAIN, MEANING, EYES, GLASSES, EARS, SHARPENER, PAINTER }

    /** Where the chat model and the memory model live: always on the phone itself, because every question needs them at once. */
    static File dir(Context c) { return new File(new File(c.getFilesDir(), "genesis-preview"), "native-model"); }

    static Kind kind(String id) {
        ModelCatalog.Entry e = ModelCatalog.find(ModelCatalog.ENTRIES, id); if (e != null) return ModelStore.EMBED.equals(e.slot) ? Kind.MEANING : Kind.BRAIN;
        ImageCatalog.Pack p = ImageCatalog.find(id); return p == null ? Kind.PAINTER : p.vision() ? Kind.EYES : p.reading() ? Kind.GLASSES : p.hearing() ? Kind.EARS : p.modes.isEmpty() ? Kind.SHARPENER : Kind.PAINTER;
    }
    /** The model or pack this job loads; "" for a creation. */
    static String id(StudioJobs.Job j) { String id = j.payload instanceof StudioService.DownloadTask ? ((StudioService.DownloadTask) j.payload).packId : ""; return id == null ? "" : id; }

    /** The load of this model that waits or runs, or null. */
    static StudioJobs.Job now(String id) { for (StudioJobs.Job j : StudioService.JOBS.snapshot()) if (!j.finished() && id.equals(id(j))) return j; return null; }
    /** The newest one, also when it has ended, or null. */
    static StudioJobs.Job last(String id) { StudioJobs.Job last = null; for (StudioJobs.Job j : StudioService.JOBS.snapshot()) if (id.equals(id(j))) last = j; return last; }
    /** One of this kind that waits or runs, or null. */
    static StudioJobs.Job now(Kind k) { for (StudioJobs.Job j : StudioService.JOBS.snapshot()) if (!j.finished() && !id(j).isEmpty() && kind(id(j)) == k) return j; return null; }

    /** Begins to load, or finds the load that is on its way already. Null when too much is waiting. @param mobile mobile data may be used for it too; otherwise it waits for Wi-Fi */
    static StudioJobs.Job begin(Context c, String id, boolean mobile) {
        StudioJobs.Job j = now(id); if (j != null && !j.cancel.get()) { if (mobile) ((StudioService.DownloadTask) j.payload).mobile = true; return j; }
        ModelCatalog.Entry e = ModelCatalog.find(ModelCatalog.ENTRIES, id); ImageCatalog.Pack p = ImageCatalog.find(id); if (e == null && p == null) return null;
        StudioService.DownloadTask t = new StudioService.DownloadTask(); t.packId = id; t.mobile = mobile; return StudioService.submit(c, StudioJobs.DOWNLOAD, name(e, p), t);
    }
    /** Something large is to be loaded. Without Wi-Fi the owner says first whether it may cost data volume; {@code go} gets the answer. */
    static void ask(Context c, Supplier<AlertDialog.Builder> window, long bytes, Consumer<Boolean> go) {
        if (!BookService.mobile(c)) { go.accept(false); return; }
        window.get().setTitle(Lang.t("Load without Wi-Fi?", "Ohne WLAN laden?")).setMessage(Lang.t("You are using mobile data right now, and this is ", "Du bist gerade über mobile Daten im Netz, und das sind ") + Lang.size(bytes) + Lang.t(". I wait for Wi-Fi unless you allow it.", ". Ich warte auf WLAN, außer du erlaubst es."))
            .setNegativeButton(Lang.t("Cancel", "Abbrechen"), null).setNeutralButton(Lang.t("Mobile data too", "Auch mobile Daten"), (d, w) -> go.accept(true)).setPositiveButton(Lang.t("Load over Wi-Fi", "Über WLAN laden"), (d, w) -> go.accept(false)).show();
    }
    /** This load stands still until there is Wi-Fi, and mobile data would do. */
    static boolean waits(Context c, StudioJobs.Job j) { StudioService.DownloadTask t = (StudioService.DownloadTask) j.payload; return t.waits && !t.mobile && BookService.online(c); }
    static void stop(String id) { StudioJobs.Job j = now(id); if (j != null) StudioService.cancel(j.id); }

    /** The name of a model without the word for what it does. */
    static String name(ModelCatalog.Entry e, ImageCatalog.Pack p) { return e != null ? e.label.replaceFirst(" · (?:Q\\d\\w*)$", "") : p.label.replaceFirst("^(?:Eyes|Ears|Reading glasses): ", ""); }
    /** True while a picture that waits or is being painted needs this model. */
    static boolean painting(String id) {
        for (StudioJobs.Job j : StudioService.JOBS.snapshot()) if (!j.finished() && j.payload instanceof StudioService.PictureTask && id.equals(((StudioService.PictureTask) j.payload).packId)) return true;
        return false;
    }

    // ---- words ----

    /** What it is. */
    static String name(Kind k) {
        switch (k) {
            case BRAIN: return Lang.t("Language model", "Sprachmodell");
            case MEANING: return Lang.t("Memory model", "Gedächtnismodell");
            case EYES: return Lang.t("My eyes", "Meine Augen");
            case GLASSES: return Lang.t("My reading glasses", "Meine Lesebrille");
            case EARS: return Lang.t("My ears", "Meine Ohren");
            case SHARPENER: return Lang.t("Sharpener", "Schärfer");
            default: return Lang.t("Picture model", "Bildmodell");
        }
    }
    /** What happens while it is loaded. */
    static String doing(Kind k) {
        switch (k) {
            case BRAIN: return Lang.t("Loading a language model", "Lade ein Sprachmodell");
            case MEANING: return Lang.t("Loading my memory model", "Lade mein Gedächtnismodell");
            case EYES: return Lang.t("Loading my eyes", "Lade meine Augen");
            case GLASSES: return Lang.t("Loading my reading glasses", "Lade meine Lesebrille");
            case EARS: return Lang.t("Loading my ears", "Lade meine Ohren");
            case SHARPENER: return Lang.t("Loading a sharpener", "Lade einen Schärfer");
            default: return Lang.t("Loading a picture model", "Lade ein Bildmodell");
        }
    }
    /** What she can do now that it is there. */
    static String ready(Kind k) {
        switch (k) {
            case BRAIN: return Lang.t("My new language model is ready. I use it from the next answer on.", "Mein neues Sprachmodell ist da. Ab der nächsten Antwort benutze ich es.");
            case MEANING: return Lang.t("I find notes by their meaning now.", "Ich finde Notizen jetzt nach ihrer Bedeutung.");
            case EYES: return Lang.t("My eyes are ready. I can look at pictures now.", "Meine Augen sind da. Ich kann jetzt Bilder ansehen.");
            case GLASSES: return Lang.t("My reading glasses are ready. I can read letters and scans now.", "Meine Lesebrille ist da. Ich kann jetzt Briefe und Scans lesen.");
            case EARS: return Lang.t("My ears are ready. I understand speech in recordings now.", "Meine Ohren sind da. Ich verstehe jetzt Sprache in Aufnahmen.");
            case SHARPENER: return Lang.t("The sharpener is ready.", "Der Schärfer ist da.");
            default: return Lang.t("The picture model is ready.", "Das Bildmodell ist da.");
        }
    }
    /** What did not work; the reason follows. */
    static String broken(Kind k) {
        switch (k) {
            case BRAIN: return Lang.t("The language model is not loaded completely.", "Das Sprachmodell ist nicht ganz geladen.");
            case MEANING: return Lang.t("My memory model is not loaded completely.", "Mein Gedächtnismodell ist nicht ganz geladen.");
            case EYES: return Lang.t("My eyes are not loaded completely.", "Meine Augen sind nicht ganz geladen.");
            case GLASSES: return Lang.t("My reading glasses are not loaded completely.", "Meine Lesebrille ist nicht ganz geladen.");
            case EARS: return Lang.t("My ears are not loaded completely.", "Meine Ohren sind nicht ganz geladen.");
            case SHARPENER: return Lang.t("The sharpener is not loaded completely.", "Der Schärfer ist nicht ganz geladen.");
            default: return Lang.t("The picture model is not loaded completely.", "Das Bildmodell ist nicht ganz geladen.");
        }
    }
}
