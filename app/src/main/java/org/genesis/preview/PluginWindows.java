package org.genesis.preview;

import android.app.AlertDialog;
import android.os.SystemClock;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Update 78: everything Gen can load to be able to do more, in one window: what is there, what is on its way, and what it takes. One row leads to each
 * of them. Behind it stands what it is good for, a card for everything that can be loaded, and what can be done with it next.
 */
final class PluginWindows extends Windows {
    interface Host extends StoreWindows.Host {
        /** The working memory of this phone in MB; 0 = nobody knows. */
        long ram();
        /** Android's own window for choosing a model file of the owner: {@link Loads.Kind#BRAIN}, {@link Loads.Kind#MEANING} or {@link Loads.Kind#PAINTER}. */
        void own(Loads.Kind kind);
        /** Takes the language model or the memory model away. {@code done} gets "" when it is gone, otherwise the reason why it is not. */
        void forget(Loads.Kind kind, Consumer<String> done);
        /** Measures how fast she reads and writes. {@code done} gets the numbers, or null after the reason has been shown. */
        void measure(GenWindows.Then done);
        /** A new picture with this model. */
        void paint(String pack);
        /** The owner chooses a picture, and she looks at it. */
        void see();
        /** The owner chooses a recording, and she listens to it. */
        void hear();
        /** The owner chooses a document, and she reads it. */
        void paper();
        void books();
        void languages();
        /** Her team: other models that check her. */
        void team();
    }
    /** What the last measurement brought; see {@link #speed}. */
    static final String SPEED = "speed78";

    private final Host h;
    PluginWindows(Host host) { super(host); h = host; }

    // ---- what is here ----

    private File file(String slot) { return ModelStore.slot(Loads.dir(a), slot); }
    private ImageModels models() { return new ImageModels(StudioService.modelDir(a)); }
    static ModelCatalog.Entry entry(String slot, long bytes) { for (ModelCatalog.Entry e : ModelCatalog.forSlot(ModelCatalog.ENTRIES, slot)) if (e.size == bytes) return e; return null; }
    /** The name of the model in this place, or "" when there is none. Her core reads the name of a file that came from the owner. */
    private String name(String slot) throws Exception {
        long bytes = file(slot).length(); if (bytes == 0) return ""; ModelCatalog.Entry e = entry(slot, bytes); if (e != null) return Loads.name(e, null);
        String own = h.core("model_info", data("slot", slot)).optString("name"); return own.isEmpty() ? Lang.t("A file of your own", "Eine eigene Datei") : own;
    }
    /** So much of something that was begun lies here: "1.1 of 2.5 GB", or "". */
    private static String half(long done, long all) { return done <= 0 || done >= all ? "" : Lang.part(done, all); }
    private String half(ImageModels m, ImageCatalog.Pack p) { long begun = 0; for (ImageCatalog.FileSpec f : p.files) begun += m.partial(f); return begun == 0 ? "" : half(p.totalBytes() - m.missingBytes(p) + begun, p.totalBytes()); }

    private JSONObject state() throws Exception {
        JSONObject o = data("brain", name(ModelStore.CHAT), "meaning", name(ModelStore.EMBED)); long sum = file(ModelStore.CHAT).length() + file(ModelStore.EMBED).length();
        for (ModelCatalog.Entry e : ModelCatalog.ENTRIES) { String s = half(ModelStore.downloadPart(Loads.dir(a), e.id).length(), e.size); if (!s.isEmpty()) o.put("half" + Loads.kind(e.id), s); }
        ImageModels m = models(); List<String> eyes = new ArrayList<>(), painters = new ArrayList<>(), sharp = new ArrayList<>();
        for (ImageCatalog.Pack p : ImageCatalog.PACKS) {
            Loads.Kind k = Loads.kind(p.id); if (!m.installed(p)) { String s = half(m, p); if (!s.isEmpty()) o.put("half" + k, s); continue; }
            if (k == Loads.Kind.EARS) o.put("ears", true); else if (k == Loads.Kind.GLASSES) o.put("glasses", true); else (k == Loads.Kind.EYES ? eyes : k == Loads.Kind.PAINTER ? painters : sharp).add(Loads.name(null, p));
        }
        for (ImageModels.Custom own : m.list()) painters.add(own.label);
        File[] books = BookService.folder(a).listFiles((d, n) -> n.endsWith(".zim")); if (books != null) for (File f : books) sum += f.length();
        LangPacks packs = LangBox.packs(a); StringBuilder names = new StringBuilder(); List<String> known = packs.installed(); for (int i = 0; i < Math.min(3, known.size()); i++) names.append(i == 0 ? "" : ", ").append(LangPacks.name(known.get(i)));
        return with(o, "eyes", eyes.isEmpty() ? "" : eyes.get(0), "painters", painters.size(), "painter", painters.isEmpty() ? "" : painters.get(0), "sharp", sharp.size(), "books", books == null ? 0 : books.length,
            "languages", known.size(), "names", names + (known.size() > 3 ? Lang.t(" and ", " und ") + (known.size() - 3) + Lang.t(" more", " weitere") : ""), "bytes", sum + StorageHome.size(m.dir()) + packs.taken());
    }

    // ---- what is on its way ----

    /** Something that is being loaded: how it stands in a few words, and how far it is (below 0 = nobody knows). */
    private static final class Move { final String words; final float part; Move(String words, float part) { this.words = words; this.part = part; } }
    private static String loading(float part) { return part < 0 ? Lang.t("Loading…", "Lädt…") : Lang.t("Loading · ", "Lädt · ") + (int) (100 * part) + " %"; }
    private static Move move(Loads.Kind k) {
        StudioJobs.Job j = Loads.now(k); if (j == null) return null; if (j.cancel.get()) return new Move(Lang.t("Stopping…", "Stoppe…"), -1f);
        if (j.state == StudioJobs.State.QUEUED) return new Move(Lang.t("Waits for the load before it", "Wartet auf den Download davor"), -1f);
        return new Move(((StudioService.DownloadTask) j.payload).waits ? j.stage : loading(j.progress), j.progress);
    }
    private static Move book() {
        for (BookPacks.Pack p : BookPacks.ALL) { BookService.Job j = BookService.job(p.id); if (j != null && j.running) return new Move(j.waiting ? j.words() : p.title() + " · " + loading(j.part()), j.part()); } return null;
    }
    private static Move language() { LangPacks.Load l = LangPacks.loading(); if (l == null) return null; float part = l.all <= 0 ? -1f : Math.min(1f, l.done() / (float) l.all); return new Move(LangPacks.name(l.id) + " · " + loading(part), part); }
    private static Move guest() { Guests.Job j = Guests.job(); if (j == null) return null; float part = j.all <= 0 ? -1f : Math.min(1f, j.done / (float) j.all); return new Move(j.label + " · " + (j.waits ? Lang.t("Waits for Wi-Fi", "Wartet auf WLAN") : loading(part)), part); }
    private interface Moving { Move now(); }

    /** A window that lives: it moves with every load, also with one that was begun somewhere else, and reads itself again when something is there or gone. */
    private void live(final Sheet s, final Runnable moved) {
        final AtomicBoolean due = new AtomicBoolean(), again = new AtomicBoolean(); final boolean[] busy = {false}, here = {false};
        final Runnable look = () -> { due.set(false); if (!here[0]) return; if (again.getAndSet(false)) s.read(); s.rows.refresh(); moved.run(); };
        final StudioJobs.Listener jobs = j -> { if (j.finished()) again.set(true); if (due.compareAndSet(false, true)) s.page.post(look); };
        final Runnable books = () -> { boolean now = BookService.busy(); if (busy[0] && !now) again.set(true); busy[0] = now; look.run(); };
        final Runnable tick = new Runnable() { private boolean ran; @Override public void run() { if (!here[0]) return; boolean now = LangPacks.loading() != null; if (now || ran) { if (ran && !now) again.set(true); ran = now; look.run(); } s.page.postDelayed(this, 900); } };
        s.page.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View v) { here[0] = true; StudioService.JOBS.listen(jobs); BookService.WATCHERS.add(books); Guests.watch(look, true); s.page.removeCallbacks(tick); s.page.post(tick); }
            @Override public void onViewDetachedFromWindow(View v) { here[0] = false; StudioService.JOBS.unlisten(jobs); BookService.WATCHERS.remove(books); Guests.watch(look, false); s.page.removeCallbacks(tick); }
        });
    }

    // ---- the first window ----

    /** @param there is it loaded? null = this opens something else, so an arrow stands at the end */
    private void part(final Sheet s, int sign, String name, final String half, final Moving moving, final Rows.Is there, final Rows.Says here, final Runnable open) {
        final Cards.Row r = s.rows.tap(sign, name, () -> {
            Move m = moving.now(); if (m != null) return m.words; String begun = half.isEmpty() ? "" : s.now.optString("half" + half);
            return begun.isEmpty() ? here.says() : Lang.t("Half loaded · ", "Halb geladen · ") + begun;
        }, () -> h.from(s.dialog, open)).tight();
        final LoadLine line = new LoadLine(a, LOOK.accent, MotionMath.alpha(LOOK.accent, 0.2f)); r.under(line); line.getLayoutParams().height = px(3); line.setVisibility(View.GONE); final boolean[] on = {false};
        s.rows.also(() -> {
            Move m = moving.now(); boolean now = m != null && m.part >= 0; if (now != on[0]) { on[0] = now; line.setVisibility(now ? View.VISIBLE : View.GONE); if (now) line.begin(); }
            if (now) line.to(Math.min(0.995f, m.part));
            if (there != null) { boolean got = there.is(); r.mark(got ? R.drawable.ic_check_circle : R.drawable.ic_download_simple, got ? LOOK.accent : LOOK.soft, got ? Lang.t("Loaded", "Geladen") : Lang.t("Not loaded yet", "Fehlt noch")); }
        }); s.add(r);
    }
    private void part(Sheet s, int sign, String name, final Loads.Kind k, Rows.Is there, Rows.Says here, Runnable open) { part(s, sign, name, k.name(), () -> move(k), there, here, open); }
    private void gap(Sheet s) { LinearLayout gap = new LinearLayout(a); s.add(gap); gap.setMinimumHeight(px(10)); }

    /** Everything on one screen: her mind, her senses, her hands. The sign at the end says what is loaded and what can be loaded. */
    void open() {
        final Sheet s = new Sheet(x -> h.beside(this::state, r -> { if (r != null) x.show(r); }));
        s.says(Cards.DETAIL, LOOK.soft, () -> { long b = s.now.optLong("bytes"); return Lang.t("All of this works on your phone, without the internet. ", "All das arbeitet auf deinem Handy, ohne Internet. ") + (b == 0 ? Lang.t("Nothing is loaded yet.", "Noch ist nichts geladen.") : Lang.t("It takes ", "Es belegt ") + Lang.size(b) + "."); });
        final Rows.Is brain = () -> !s.now.optString("brain").isEmpty(), meaning = () -> !s.now.optString("meaning").isEmpty(), eyes = () -> !s.now.optString("eyes").isEmpty(), glasses = () -> s.now.optBoolean("glasses"), ears = () -> s.now.optBoolean("ears");
        part(s, R.drawable.ic_brain, Loads.name(Loads.Kind.BRAIN), Loads.Kind.BRAIN, brain, () -> brain.is() ? s.now.optString("brain") : Lang.t("I need it to talk with you", "Damit rede ich mit dir"), () -> brain(""));
        part(s, R.drawable.ic_users_three, Lang.t("My team", "Mein Team"), "", PluginWindows::guest, null, () -> Lang.t("Other models that check my answers", "Andere Modelle prüfen mich"), h::team);
        part(s, R.drawable.ic_magnifying_glass, Lang.t("Find by meaning", "Nach Bedeutung finden"), Loads.Kind.MEANING, meaning, () -> meaning.is() ? Lang.t("I find notes by their meaning", "Ich finde Notizen nach Bedeutung") : Lang.t("I find more notes with it", "Damit finde ich mehr Notizen"), this::meaning);
        part(s, R.drawable.ic_books, Lang.t("Books", "Bücher"), "", PluginWindows::book, () -> s.now.optInt("books") > 0, () -> { int n = s.now.optInt("books"); return n == 0 ? Lang.t("Wikipedia and more", "Wikipedia und mehr") : n == 1 ? Lang.t("One book, also without a network", "Ein Buch, auch ohne Netz") : n + Lang.t(" books, also without a network", " Bücher, auch ohne Netz"); }, h::books);
        gap(s);
        part(s, R.drawable.ic_eye, Lang.t("Eyes", "Augen"), Loads.Kind.EYES, eyes, () -> eyes.is() ? s.now.optString("eyes") : Lang.t("I see pictures with them", "Damit sehe ich Bilder"), () -> eyes(""));
        part(s, R.drawable.ic_eyeglasses, Lang.t("Reading glasses", "Lesebrille"), Loads.Kind.GLASSES, glasses, () -> glasses.is() ? Lang.t("I read letters and scans", "Ich lese Briefe und Scans") : Lang.t("I read letters and scans with them", "Damit lese ich Briefe und Scans"), () -> glasses(""));
        part(s, R.drawable.ic_ear, Lang.t("Ears", "Ohren"), Loads.Kind.EARS, ears, () -> ears.is() ? Lang.t("I hear speech in sounds and videos", "Ich höre Sprache in Ton und Video") : Lang.t("I hear speech with them", "Damit höre ich Sprache"), () -> ears(""));
        gap(s);
        part(s, R.drawable.ic_image, Lang.t("Picture models", "Bildmodelle"), Loads.Kind.PAINTER, () -> s.now.optInt("painters") > 0, () -> { int n = s.now.optInt("painters"); return n == 0 ? Lang.t("I create pictures with them", "Damit erstelle ich Bilder") : n == 1 ? s.now.optString("painter") : n + Lang.t(" loaded", " geladen"); }, () -> painters(""));
        part(s, R.drawable.ic_arrows_out, Lang.t("Sharpeners", "Schärfer"), Loads.Kind.SHARPENER, () -> s.now.optInt("sharp") > 0, () -> { int n = s.now.optInt("sharp"); return n == 0 ? Lang.t("They load when I need them", "Sie laden, wenn ich sie brauche") : n == 1 ? Lang.t("One is loaded", "Einer ist geladen") : Lang.t("Both are loaded", "Beide sind geladen"); }, this::sharpeners);
        part(s, R.drawable.ic_brackets_curly, Lang.t("Programming languages", "Programmiersprachen"), "", PluginWindows::language, null, () -> { int n = s.now.optInt("languages"); return "JavaScript" + (n == 0 ? Lang.t(" and twelve more", " und zwölf weitere") : ", " + s.now.optString("names")); }, h::languages);
        live(s, () -> { }); s.open(h.window().setTitle("Plugins").setNegativeButton(close(), null));
    }

    // ---- one kind of model ----

    /** A window with cards that can be loaded. They change in place while a load goes on. */
    private final class Shelf {
        final Sheet s; final List<LoadCard> cards = new ArrayList<>();
        Shelf(Reads reads) { s = new Sheet(reads); }
        void card(LoadCard.Thing t) { LoadCard c = new LoadCard(a, LOOK, t); cards.add(c); s.add(c); ((LinearLayout.LayoutParams) c.getLayoutParams()).setMargins(0, px(4), 0, px(4)); }
        void says(String words) { s.says(Cards.DETAIL, LOOK.soft, () -> words); }
        void gap() { LinearLayout gap = new LinearLayout(a); s.add(gap); gap.setMinimumHeight(px(8)); }
        void open(String title) {
            live(s, () -> { for (LoadCard c : cards) c.update(); });
            s.open(h.window().setTitle(title).setNegativeButton(back(), null));
            AlertDialog old = shown; boolean same = title.equals(shownAs); shown = s.dialog; shownAs = title; if (same && old != null && old != s.dialog && old.isShowing()) old.dismiss();
        }
    }
    /** The window of cards that was opened last. The same one made anew takes its place. */
    private AlertDialog shown; private String shownAs = "";
    /** Nothing in the window has to be read first, or only something small. @param why what the owner wanted when the window opened by itself; it stands there until {@code there} */
    private Shelf shelf(final String why, final Rows.Is there) {
        Shelf w = new Shelf(x -> x.show(data())); if (!why.isEmpty()) w.s.says(Cards.READ, LOOK.accent, () -> there.is() ? "" : why); return w;
    }
    /** A file of the owner has become a model: its window shows it. */
    void came(Loads.Kind k) {
        Runnable open = k == Loads.Kind.BRAIN ? () -> brain("") : k == Loads.Kind.MEANING ? this::meaning : () -> painters("");
        if (shown != null && shown.isShowing()) h.from(shown, open); else open.run();
    }

    /** A model she uses in every answer. There is one place for each kind, so a new one takes the place of the old one. */
    private final class Mind extends LoadCard.Thing {
        final ModelCatalog.Entry e; final boolean best;
        Mind(ModelCatalog.Entry e, boolean best) { super(e.id, Loads.name(e, null)); this.e = e; this.best = best; }
        @Override String about() { return Lang.t(e.noteEn, e.noteDe) + (h.ram() > 0 && e.minRamMb > h.ram() && hurdle().isEmpty() ? Lang.t(" This phone has a little less working memory than I would like for it.", " Dieses Handy hat etwas weniger Arbeitsspeicher, als ich dafür gern hätte.") : ""); }
        @Override String facts() { return Lang.size(e.size) + " · " + e.license + " · Hugging Face"; }
        @Override boolean here() { return file(e.slot).length() == e.size; }
        @Override long missing() { return e.size - part(); }
        private long part() { return ModelStore.downloadPart(Loads.dir(a), e.id).length(); }
        @Override boolean begun() { return part() > 0; }
        @Override String hurdle() { return h.ram() > 0 && e.minRamMb * 2L > h.ram() * 3 ? Lang.t("It needs more working memory than this phone has.", "Es braucht mehr Arbeitsspeicher, als dieses Handy hat.") : ""; }
        @Override String mark() { return here() ? Lang.t("In use", "Im Einsatz") : best ? Lang.t("Best for this phone", "Am besten für dieses Handy") : ""; }
        @Override boolean main() { return best; }
        @Override void wanted(Consumer<Boolean> go) {
            h.owner(Loads.name(e, null), password -> h.ask("authorize_local_action", data("password", password, "confirmed", true), r -> Loads.ask(a, h::step, missing(), go)));
        }
        @Override void drop(Consumer<String> done) { h.forget(Loads.kind(e.id), done); }
        @Override boolean slow() { return true; }
    }
    /** The model in this place came from a file of the owner. */
    private final class Own extends LoadCard.Thing {
        private final String slot;
        Own(String slot, String name) { super("", name); this.slot = slot; }
        @Override String about() { return Lang.t("A file of your own.", "Eine eigene Datei von dir."); }
        @Override String facts() { return Lang.size(file(slot).length()); }
        @Override boolean here() { long n = file(slot).length(); return n > 0 && entry(slot, n) == null; }
        @Override String mark() { return here() ? Lang.t("In use", "Im Einsatz") : ""; }
        @Override void drop(Consumer<String> done) { h.forget(ModelStore.EMBED.equals(slot) ? Loads.Kind.MEANING : Loads.Kind.BRAIN, done); }
        @Override boolean slow() { return true; }
    }
    /** The cards of one place: first the model that is there, then the one that fits best. The older 4B is only shown to somebody who has it. */
    private void minds(Shelf w, String slot, String own) {
        ModelCatalog.Entry best = ModelCatalog.recommended(ModelCatalog.ENTRIES, slot, h.ram() == 0 ? Long.MAX_VALUE : h.ram()); List<Mind> all = new ArrayList<>(); if (!own.isEmpty()) w.card(new Own(slot, own));
        for (ModelCatalog.Entry e : ModelCatalog.forSlot(ModelCatalog.ENTRIES, slot)) { Mind m = new Mind(e, e == best); if (e.id.equals("qwen3-4b-q4km") && !m.here() && !m.begun() && Loads.now(e.id) == null) continue; all.add(m); }
        all.sort((x, y) -> Integer.compare(rank(x), rank(y))); for (Mind m : all) w.card(m);
    }
    private static int rank(Mind m) { return m.here() ? 0 : m.best ? 1 : m.hurdle().isEmpty() ? 2 : 3; }
    private String own(String slot, JSONObject r) { long n = file(slot).length(); return n == 0 || entry(slot, n) != null ? "" : r.optString("name", Lang.t("A file of your own", "Eine eigene Datei")); }

    /** @param why a message could not be answered without a language model; "" when the owner came by themselves */
    void brain(final String why) { h.beside(() -> data("name", name(ModelStore.CHAT)), r -> { if (r != null) brain(why, r); }); }
    private void brain(String why, JSONObject known) {
        Shelf w = shelf(why, () -> file(ModelStore.CHAT).length() > 0);
        w.says(Lang.t("With it I think and write. A new one takes the place of the old one as soon as it is complete. I can answer while it loads.", "Damit denke und schreibe ich. Ein neues ersetzt das alte, sobald es vollständig ist. Ich kann antworten, während es lädt."));
        minds(w, ModelStore.CHAT, own(ModelStore.CHAT, known)); w.gap();
        w.s.add(w.s.rows.when(w.s.rows.tap(R.drawable.ic_gauge, Lang.t("How fast am I?", "Wie schnell bin ich?"), this::pace, () -> h.from(w.s.dialog, this::speed)), () -> file(ModelStore.CHAT).length() > 0));
        w.s.add(w.s.rows.tap(R.drawable.ic_folder_open, Lang.t("Use a file of your own", "Eine eigene Datei nutzen"), () -> Lang.t("A Qwen language model as a GGUF file, up to 3 GB", "Ein Qwen-Sprachmodell als GGUF-Datei, bis 3 GB"), () -> h.own(Loads.Kind.BRAIN)));
        w.open(Loads.name(Loads.Kind.BRAIN));
    }
    private void meaning() { h.beside(() -> data("name", name(ModelStore.EMBED)), r -> { if (r != null) meaning(r); }); }
    private void meaning(JSONObject known) {
        Shelf w = shelf("", () -> true);
        w.says(Lang.t("A small extra model. With it I find what I know by its meaning and not only by the same words. If you ask “Where is the key for downstairs?”, I find the note “The cellar key hangs by the door.”", "Ein kleines Zusatzmodell. Damit finde ich, was ich weiß, nach der Bedeutung und nicht nur nach gleichen Wörtern. Fragst du „Wo ist der Schlüssel für unten?“, finde ich die Notiz „Der Kellerschlüssel hängt an der Tür.“"));
        minds(w, ModelStore.EMBED, own(ModelStore.EMBED, known)); w.gap();
        w.s.add(w.s.rows.tap(R.drawable.ic_folder_open, Lang.t("Use a file of your own", "Eine eigene Datei nutzen"), () -> Lang.t("A sentence-embedding model as a GGUF file", "Ein Satz-Embedding-Modell als GGUF-Datei"), () -> h.own(Loads.Kind.MEANING)));
        w.open(Lang.t("Find by meaning", "Nach Bedeutung finden"));
    }

    /** Eyes, ears, picture models and sharpeners: sets of files that lie together in one folder. */
    private class Pack extends LoadCard.Thing {
        final ImageCatalog.Pack p; private final ImageModels m; private final boolean best;
        Pack(ImageModels m, ImageCatalog.Pack p, boolean best) { super(p.id, Loads.name(null, p)); this.m = m; this.p = p; this.best = best; }
        @Override String about() { return Lang.t(p.noteEn, p.noteDe); }
        @Override String facts() { return Lang.size(p.totalBytes()) + " · " + p.license + " · Hugging Face"; }
        @Override boolean here() { return m.installed(p); }
        @Override long missing() { return m.missingBytes(p); }
        @Override boolean begun() { for (ImageCatalog.FileSpec f : p.files) if (m.partial(f) > 0) return true; return false; }
        @Override String hurdle() { return h.ram() > 0 && p.minRamMb > h.ram() + 600 ? Lang.t("It needs more working memory than this phone has.", "Es braucht mehr Arbeitsspeicher, als dieses Handy hat.") : ""; }
        @Override String mark() { return best && !here() && hurdle().isEmpty() ? Lang.t("Best for this phone", "Am besten für dieses Handy") : ""; }
        @Override boolean main() { return best; }
        @Override void wanted(Consumer<Boolean> go) { Loads.ask(a, h::step, missing(), go); }
        @Override void drop(Consumer<String> done) {
            if (Loads.painting(p.id)) { done.accept(Lang.t("A picture needs this model right now.", "Ein Bild braucht dieses Modell gerade.")); return; }
            m.remove(p); done.accept(m.installed(p) ? Lang.t("Removing did not work.", "Das Entfernen hat nicht geklappt.") : "");
        }
    }

    /** @param why the owner wanted something that needs them; "" when they came by themselves. The same holds for the windows below. */
    void eyes(String why) {
        final Shelf w = shelf(why, () -> Eyes.ready(a)); final ImageModels m = models(); ImageCatalog.Pack best = null; for (ImageCatalog.Pack p : ImageCatalog.eyes()) if (best == null && (h.ram() == 0 || p.minRamMb <= h.ram() + 600)) best = p;
        w.says(Lang.t("With them I say what is in a picture and read the text in it. No picture leaves the phone. One is enough. If both are here, I use the first one.", "Damit sage ich, was auf einem Bild ist, und lese den Text darin. Kein Bild verlässt das Handy. Eines genügt. Sind beide da, nehme ich das erste."));
        for (final ImageCatalog.Pack p : ImageCatalog.eyes()) w.card(new Pack(m, p, p == best) { @Override String next() { return Lang.t("Look at a picture", "Ein Bild ansehen"); } @Override void open() { h.see(); } });
        w.s.add(w.s.rows.when(w.s.rows.tap(R.drawable.ic_image, Lang.t("Look at a picture", "Ein Bild ansehen"), () -> Lang.t("Choose one, and ask me about it", "Wähle eines aus und frag mich dazu"), h::see), () -> Eyes.ready(a)));
        w.open(Lang.t("Eyes", "Augen"));
    }
    void glasses(String why) {
        final ImageModels m = models(); final Shelf w = shelf(why, () -> m.installed(ImageCatalog.reader()));
        w.says(Lang.t("Some pages are only a picture: a scan, a photo of a letter. With my reading glasses I can read them too. Then you can search in them and ask about them. No page leaves the phone.", "Manche Seiten sind nur ein Bild: ein Scan, ein Foto von einem Brief. Mit der Lesebrille kann ich auch sie lesen. Danach kannst du darin suchen und danach fragen. Keine Seite verlässt das Handy."));
        w.card(new Pack(m, ImageCatalog.reader(), false) { @Override boolean main() { return true; } @Override String next() { return Lang.t("Choose a document", "Ein Dokument wählen"); } @Override void open() { h.paper(); } });
        w.s.add(w.s.rows.when(w.s.rows.tap(R.drawable.ic_file_text, Lang.t("Choose a document", "Ein Dokument wählen"), () -> Lang.t("A PDF, a scan or a photo of a letter", "Eine PDF, ein Scan oder ein Foto von einem Brief"), h::paper), () -> m.installed(ImageCatalog.reader())));
        w.open(Lang.t("Reading glasses", "Lesebrille"));
    }
    void ears(String why) {
        final Shelf w = shelf(why, () -> Ears.ready(a));
        w.says(Lang.t("With them I write down what is said in sounds and videos, with the time of each sentence. When you dictate, I listen with them too. No sound leaves the phone.", "Damit schreibe ich auf, was in Tönen und Videos gesagt wird, mit der Zeit zu jedem Satz. Auch beim Diktieren höre ich damit zu. Kein Ton verlässt das Handy."));
        w.card(new Pack(models(), ImageCatalog.ears(), false) { @Override boolean main() { return true; } @Override String next() { return Lang.t("Choose a recording", "Eine Aufnahme wählen"); } @Override void open() { h.hear(); } });
        w.s.add(w.s.rows.when(w.s.rows.tap(R.drawable.ic_waveform, Lang.t("Choose a recording", "Eine Aufnahme wählen"), () -> Lang.t("A sound or a video on this phone", "Ein Ton oder ein Video auf diesem Handy"), h::hear), () -> Ears.ready(a)));
        w.open(Lang.t("Ears", "Ohren"));
    }
    void painters(String why) {
        final Shelf w = shelf(why, () -> paints()); final ImageModels m = models(); final ImageCatalog.Pack best = ImageCatalog.recommended(h.ram() == 0 ? Long.MAX_VALUE : h.ram());
        w.says(Lang.t("With them I create pictures from your words. Each has its own style. No picture and no word of yours leaves the phone.", "Damit erstelle ich Bilder aus deinen Worten. Jedes hat seinen eigenen Stil. Kein Bild und kein Wort von dir verlässt das Handy."));
        for (final ImageCatalog.Pack p : ImageCatalog.generators()) w.card(new Pack(m, p, p == best) { @Override String next() { return Lang.t("Create a picture", "Ein Bild erstellen"); } @Override void open() { h.paint(p.id); } });
        for (final ImageModels.Custom own : m.list()) w.card(new LoadCard.Thing("", own.label) {
            private boolean gone;
            @Override String about() { return m.packFor(own) == null ? Lang.t("A file of your own. It needs the matching model above for its extra files.", "Eine eigene Datei von dir. Sie braucht das passende Modell oben für ihre Zusatzdateien.") : Lang.t("A file of your own.", "Eine eigene Datei von dir."); }
            @Override String facts() { return Lang.size(own.size) + " · " + (own.family.equals("sdxl") ? "SDXL" : "SD 1.5"); }
            @Override boolean here() { return !gone; }
            @Override void drop(Consumer<String> done) { if (Loads.painting(own.id)) { done.accept(Lang.t("A picture needs this model right now.", "Ein Bild braucht dieses Modell gerade.")); return; } gone = m.removeCustom(own.id); done.accept(gone ? "" : Lang.t("Removing did not work.", "Das Entfernen hat nicht geklappt.")); }
        });
        w.gap();
        w.s.add(w.s.rows.tap(R.drawable.ic_folder_open, Lang.t("Use a file of your own", "Eine eigene Datei nutzen"), () -> Lang.t("A picture model as a .safetensors file (SD 1.5 or SDXL)", "Ein Bildmodell als .safetensors-Datei (SD 1.5 oder SDXL)"), () -> h.own(Loads.Kind.PAINTER)));
        w.open(Lang.t("Picture models", "Bildmodelle"));
    }
    private boolean paints() { ImageModels m = models(); for (ImageCatalog.Pack p : ImageCatalog.generators()) if (m.installed(p)) return true; return false; }
    private void sharpeners() {
        final Shelf w = shelf("", () -> true); final ImageModels m = models();
        w.says(Lang.t("They make a picture larger and sharper. When a picture needs one, it loads by itself.", "Sie machen ein Bild größer und schärfer. Braucht ein Bild einen davon, lädt er von selbst."));
        for (ImageCatalog.Pack p : ImageCatalog.PACKS) if (Loads.kind(p.id) == Loads.Kind.SHARPENER) w.card(new Pack(m, p, false));
        w.open(Lang.t("Sharpeners", "Schärfer"));
    }

    /** A file of the owner is copied to its place. The window shows how far it is and can stop it; it stays until the copy has ended. */
    final class Copying {
        private final AlertDialog window; private final ProgressButton bar; private long told; private boolean ends;
        Copying(String name, final Runnable stop) {
            LinearLayout c = column(); c.addView(reading(name)); bar = new ProgressButton(a, LOOK, "", true); bar.start(); bar.progress(-1f); LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2); p.topMargin = px(12); c.addView(bar, p);
            window = h.window().setTitle(Lang.t("I copy the model", "Ich kopiere das Modell")).setView(c).setCancelable(false).setNegativeButton(cancel(), null).create(); window.show();
            stays(window, AlertDialog.BUTTON_NEGATIVE, () -> { ends = true; stop.run(); bar.progress(-1f); bar.note(Lang.t("Stopping…", "Stoppe…")); });
        }
        /** The same file, counted while it is read. @param all its size, or below 1 when nobody knows it */
        InputStream read(InputStream in, final long all) {
            return new FilterInputStream(in) {
                private long done;
                private int seen(int n) { if (n > 0) { done += n; at(done, all); } return n; }
                @Override public int read() throws IOException { int b = super.read(); if (b >= 0) seen(1); return b; }
                @Override public int read(byte[] b, int off, int len) throws IOException { return seen(super.read(b, off, len)); }
            };
        }
        private void at(final long done, final long all) {
            long now = SystemClock.uptimeMillis(); if (now - told < 150) return; told = now;
            bar.post(() -> { if (ends) return; boolean whole = all > 0 && done >= all; bar.progress(all <= 0 || whole ? -1f : done / (float) all); bar.note(whole ? Lang.t("I check it…", "Ich prüfe es…") : all > 0 ? Lang.part(done, all) : Lang.size(done)); });
        }
        void over() { window.dismiss(); }
    }

    // ---- her pace ----

    /** Words a second out of what was measured. A word is about 1.4 tokens in English and 2 in German. */
    private static double words(JSONObject m) { return m.optDouble("write") * (Lang.german() ? 0.5 : 0.7); }

    private JSONObject measured() { try { return new JSONObject(h.prefs().getString(SPEED, "{}")); } catch (JSONException e) { return new JSONObject(); } }
    private static String number(double v) { String s = v >= 9.95 ? String.valueOf(Math.round(v)) : String.valueOf(Math.round(v * 10) / 10.0); return Lang.german() ? s.replace('.', ',') : s; }
    private String pace() { JSONObject m = measured(); return m.has("write") ? Lang.t("About ", "Etwa ") + number(words(m)) + Lang.t(" words a second · ", " Wörter pro Sekunde · ") + StoreWindows.ago(m.optLong("t")) : Lang.t("Not measured yet", "Noch nicht gemessen"); }
    private void speed() {
        final Sheet s = new Sheet(x -> x.show(measured())); final Rows.Is known = () -> s.now.has("write");
        final TextView big = s.says(34, LOOK.text, () -> known.is() ? number(words(s.now)) : ""); big.setTypeface(Cards.medium()); big.setPadding(px(16), px(4), px(16), 0);
        s.says(Cards.READ, LOOK.text, () -> known.is() ? Lang.t("words a second, about, while I write", "Wörter pro Sekunde etwa, wenn ich schreibe") : Lang.t("I read a short text and write an answer to it. This shows how fast I am on this phone.", "Ich lese einen kurzen Text und schreibe eine Antwort darauf. So zeigt sich, wie schnell ich auf diesem Handy bin."));
        s.says(Cards.DETAIL, LOOK.soft, () -> {
            if (!known.is()) return ""; double load = s.now.optDouble("load", -1); String l = "\n";
            return s.now.optString("name") + " · " + StoreWindows.ago(s.now.optLong("t")) + l + Lang.t("Writing: ", "Schreiben: ") + number(s.now.optDouble("write")) + Lang.t(" tokens a second", " Token pro Sekunde") + l + Lang.t("Reading: ", "Lesen: ") + number(s.now.optDouble("read")) + Lang.t(" tokens a second", " Token pro Sekunde")
                + (load < 0 ? "" : l + Lang.t("Getting ready: ", "Bereit werden: ") + number(load) + Lang.t(" seconds", " Sekunden")) + l + Lang.t("Heat, power saving and other apps change these numbers.", "Wärme, Stromsparen und andere Apps verändern diese Zahlen.");
        });
        final ProgressButton go = new ProgressButton(a, LOOK, "", true); final View.OnClickListener[] act = new View.OnClickListener[1]; final Rows.Says word = () -> known.is() ? Lang.t("Measure again", "Noch einmal messen") : Lang.t("Measure now", "Jetzt messen");
        act[0] = v -> { go.progress(-1f); go.note(Lang.t("This takes up to a minute.", "Das dauert bis zu einer Minute.")); h.measure(r -> {
            if (r == null) { go.back(word.says().toString()); return; } h.prefs().edit().putString(SPEED, r.toString()).apply(); s.read(); go.finish(Lang.t("Measured", "Gemessen"), act[0]); go.postDelayed(() -> { if (!go.running()) go.reset(word.says().toString(), act[0]); }, 2600); Rows.all();
        }); };
        s.add(go); LinearLayout.LayoutParams p = (LinearLayout.LayoutParams) go.getLayoutParams(); p.setMargins(px(16), px(16), px(16), px(4)); s.rows.also(() -> { if (!go.running() && go.getText().length() == 0) go.reset(word.says().toString(), act[0]); });
        s.open(h.window().setTitle(Lang.t("How fast am I?", "Wie schnell bin ich?")).setNegativeButton(back(), null));
    }
}
