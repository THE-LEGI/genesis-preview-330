package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/**
 * Update 78: the jobs of the Create page. Every job keeps its own card from waiting to ready, and only what changed is
 * written anew. So a button is never torn away under the finger, and the bar runs on smoothly until it becomes the next step.
 */
@SuppressLint("ViewConstructor")
final class JobCards extends LinearLayout {
    /** What a card can offer when its job has ended. */
    interface Next {
        void open(String id);
        void create(String packId);
        void again(StudioJobs.Job job);
        void files();
        /** Shows a picture that lies with the other files on the phone. */
        void saved(android.net.Uri picture, String name);
        /** Fetches the small picture of a finished creation; answers on the user-interface thread. */
        void small(String id, Consumer<Bitmap> got);
    }
    /** An ended job stays on the page for ten minutes. */
    private static final long KEPT = 10 * 60 * 1000;

    private final Activity a; private final CreateStudio.Host h; private final Motion.Look look; private final Executor work; private final Next next;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<Long, Card> cards = new HashMap<>(); private final Set<Long> away = new HashSet<>(); private final TextView empty;

    JobCards(Activity activity, CreateStudio.Host host, Motion.Look look, Executor work, Next next) {
        super(activity);
        a = activity; h = host; this.look = look; this.work = work; this.next = next;
        setOrientation(VERTICAL);
        empty = text(Lang.t("Nothing is running. Pick something to create above.", "Gerade läuft nichts. Wähle oben, was entstehen soll."), 13, h.secondary());
        empty.setPadding(0, h.dp(6), 0, h.dp(6)); addView(empty);
    }

    /** Brings every card up to date. Newest first; cards that stay keep their place. */
    void refresh() {
        long now = System.currentTimeMillis(); List<StudioJobs.Job> jobs = StudioService.JOBS.snapshot(); Set<Long> seen = new HashSet<>();
        for (int i = jobs.size() - 1; i >= 0; i--) {
            StudioJobs.Job j = jobs.get(i);
            if (away.contains(j.id) || j.finished() && now - j.finishedAt > KEPT || !creates(j)) continue;
            Card c = cards.get(j.id);
            if (c == null) { c = new Card(j); cards.put(j.id, c); LayoutParams p = new LayoutParams(-1, -2); p.setMargins(0, h.dp(4), 0, h.dp(4)); addView(c, seen.size(), p); }
            seen.add(j.id); c.update();
        }
        for (Iterator<Map.Entry<Long, Card>> it = cards.entrySet().iterator(); it.hasNext(); ) { Map.Entry<Long, Card> e = it.next(); if (!seen.contains(e.getKey())) { removeView(e.getValue()); it.remove(); } }
        empty.setVisibility(seen.isEmpty() ? VISIBLE : GONE);
    }

    /** Her language model, her eyes and ears have their own window in the settings. Here stands only what pictures need. */
    private static boolean creates(StudioJobs.Job j) { if (!j.loads()) return true; Loads.Kind k = Loads.kind(Loads.id(j)); return k == Loads.Kind.PAINTER || k == Loads.Kind.SHARPENER; }

    /** Brings the card of a job that was just started into view, so the owner sees where it goes on. */
    void show(long id) {
        final Card c = cards.get(id); if (c == null) return;
        c.post(() -> c.requestRectangleOnScreen(new Rect(0, 0, c.getWidth(), c.getHeight()), false));
    }
    /** The owner has started this job again: the new card takes the place of the old one. */
    void hide(long id) { away.add(id); refresh(); }
    /** The creation was deleted, so its card must not offer to open it any more. */
    void forget(String resultId) { for (Card c : cards.values()) if (resultId.equals(c.job.resultId)) away.add(c.job.id); refresh(); }

    private TextView text(String t, int size, int color) { TextView v = new TextView(a); v.setText(t); v.setTextSize(size); v.setTextColor(color); return v; }

    /** What the job is called while it runs, and what came out of it. */
    private static String name(StudioJobs.Job j) {
        if (!j.finished()) return StudioService.label(j);
        switch (j.kind) {
            case StudioJobs.PICTURE: return Lang.t("Picture", "Bild");
            case StudioJobs.UPSCALE: return Lang.t("Upscaled picture", "Vergrößertes Bild");
            case StudioJobs.DOWNLOAD: return Loads.name(Loads.kind(Loads.id(j)));
            case StudioJobs.VIDEO: return "Video";
            default: return StudioService.label(j);
        }
    }

    /** Whether the same request can be given again (the data of a website picture is gone once it was read). */
    private static boolean repeatable(StudioJobs.Job j) {
        if (!(j.payload instanceof StudioService.UpscaleTask)) return true;
        StudioService.UpscaleTask t = (StudioService.UpscaleTask) j.payload; return t.itemId != null || t.data != null;
    }

    /** One job. */
    private final class Card extends LinearLayout {
        final StudioJobs.Job job;
        private final LinearLayout row; private final TextView what, line; private final ProgressButton bar;
        private View stop; private boolean stopRuns; private long stopStays;
        private CreateStudio.Place picture; private byte[] painted; private boolean seen;
        private StudioJobs.State shown;

        Card(StudioJobs.Job j) {
            super(a);
            job = j; setOrientation(VERTICAL); setPadding(h.dp(14), h.dp(12), h.dp(14), h.dp(12)); setBackground(h.card());
            CreateStudio.free(this); row = CreateStudio.free(new LinearLayout(a)); row.setGravity(Gravity.CENTER_VERTICAL); row.setMinimumHeight(h.dp(48));   // so nothing below moves when the button beside the words leaves
            LinearLayout words = new LinearLayout(a); words.setOrientation(VERTICAL); words.setPadding(0, 0, h.dp(10), 0);
            what = text("", 15, h.text()); what.setTypeface(android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)); words.addView(what);
            if (!j.title.isEmpty()) { TextView t = text(j.title, 13, h.secondary()); t.setMaxLines(2); t.setEllipsize(TextUtils.TruncateAt.END); t.setPadding(0, h.dp(2), 0, 0); words.addView(t); }
            row.addView(words, new LinearLayout.LayoutParams(0, -2, 1)); addView(row);
            line = text("", 12, h.secondary()); line.setPadding(0, h.dp(6), 0, 0); addView(line);
            bar = new ProgressButton(a, look, "", true); bar.setVisibility(GONE); LayoutParams p = new LayoutParams(-1, -2); p.topMargin = h.dp(4); addView(bar, p);
        }

        void update() {
            StudioJobs.State s = job.state; boolean ends = job.cancel.get() && !job.finished();
            say(what, name(job)); side(!job.finished() && !ends, s == StudioJobs.State.RUNNING);
            if (s == StudioJobs.State.QUEUED) say(line, StudioService.JOBS.held(job) ? Lang.t("Waits for the job before it", "Wartet auf den Auftrag davor") : Lang.t("Starts…", "Startet…"));
            else if (s == StudioJobs.State.RUNNING) runs(ends);
            else if (s != shown) ended(s);
            shown = s;
        }
        private void say(TextView v, String t) { if (!t.contentEquals(v.getText())) v.setText(t); }

        // ---- the way to stop ----

        private void side(boolean open, boolean runs) {
            if (!open) { if (stop != null && SystemClock.uptimeMillis() >= stopStays) { row.removeView(stop); stop = null; } return; }
            boolean load = StudioJobs.DOWNLOAD.equals(job.kind);
            if (stop != null && (load || stopRuns == runs || stop.isPressed())) return;
            if (stop != null) row.removeView(stop);
            stopRuns = runs; Button cancel;
            // A download goes on later where it stopped, so a tap is enough. A picture or a video in the making is lost: that wants to be held.
            if (load) { cancel = CreateStudio.quiet(h, look, Lang.t("Stop", "Stoppen"), v -> end()); cancel.setMinWidth(0); cancel.setMinimumWidth(0); cancel.setPadding(h.dp(16), 0, h.dp(16), 0); }
            else {
                HoldButton hold = new HoldButton(a, look, Lang.t("Hold to cancel", "Zum Abbrechen halten"), runs ? Lang.t("Stopping…", "Stoppe…") : Lang.t("Cancelled", "Abgebrochen"), this::end).icon(false).tick(!runs);
                hold.setTextSize(13); hold.setPadding(h.dp(13), 0, h.dp(13), 0); cancel = hold;
            }
            stop = cancel; row.addView(cancel, new LinearLayout.LayoutParams(-2, -2));
        }
        /** The held button says for a moment what happened before it leaves. */
        private void end() { stopStays = SystemClock.uptimeMillis() + (StudioJobs.DOWNLOAD.equals(job.kind) ? 0 : 900); StudioService.cancel(job.id); main.post(JobCards.this::refresh); main.postDelayed(JobCards.this::refresh, 950); }

        // ---- running ----

        private void runs(boolean ends) {
            boolean real = !ends && (StudioJobs.UPSCALE.equals(job.kind) ? job.progress > 0f : job.progress >= 0f);   // the sharpener can say how far it is once its first square is done
            bar.setVisibility(VISIBLE); bar.start(); bar.progress(real ? job.progress : -1f);
            long eta = real && job.progress < 0.9f ? job.etaSeconds(System.currentTimeMillis()) : -1;
            say(line, ends ? Lang.t("Stopping…", "Stoppe…") : job.stage + (eta >= 0 ? Lang.t(" · about ", " · noch etwa ") + StudioJobs.duration(eta) : ""));
            if (StudioJobs.PICTURE.equals(job.kind)) preview();
        }
        /** The picture as it comes into being. Its place waits in the right proportions until the first look is there. */
        private void preview() {
            if (picture == null) {
                picture = new CreateStudio.Place(a, ratio(), h.dp(220), h.dp(12)); Shimmer.wait(picture, look, 12); picture.setContentDescription(Lang.t("Live preview of the picture", "Live-Vorschau des Bildes"));
                LayoutParams p = new LayoutParams(-2, -2); p.gravity = Gravity.CENTER_HORIZONTAL; p.topMargin = h.dp(8); addView(picture, p);
            }
            final byte[] rgb = job.previewRgb; final int w = job.previewWidth, high = job.previewHeight;
            if (rgb == null || rgb == painted || w <= 0 || rgb.length != w * high * 3) return;
            painted = rgb;
            work.execute(() -> {
                final Bitmap b = Bitmap.createBitmap(ImageEngine.argb(rgb, w, high), w, high, Bitmap.Config.ARGB_8888);
                main.post(() -> { if (painted == rgb && !job.finished()) place(b); });
            });
        }
        private void place(Bitmap b) {
            picture.ratio(b.getHeight() / (float) b.getWidth());
            if (seen) picture.setImageBitmap(b); else { seen = true; Shimmer.show(picture, b); }
        }
        /** Height by width of the picture that was asked for. */
        private float ratio() {
            if (!(job.payload instanceof StudioService.PictureTask)) return 1.5f;
            StudioService.PictureTask t = (StudioService.PictureTask) job.payload; if (t.width > 0 && t.height > 0) return t.height / (float) t.width;
            ImageCatalog.Pack p = ImageCatalog.find(t.packId); if (p == null || p.modes.isEmpty()) return 1.5f;
            ImageCatalog.Mode m = p.mode(t.modeId); return m.height / (float) m.width;
        }

        // ---- ended ----

        private void ended(StudioJobs.State s) {
            if (shown != null) line.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);   // TalkBack says how it ended, not every step on the way
            line.setTextSize(s == StudioJobs.State.FAILED ? 13 : 12); line.setTextColor(s == StudioJobs.State.FAILED ? h.problem() : h.secondary());
            if (s == StudioJobs.State.FAILED) setBackground(problemCard());
            if (s != StudioJobs.State.DONE && picture != null) { removeView(picture); picture = null; }
            if (s == StudioJobs.State.DONE) ready();
            else {
                boolean load = StudioJobs.DOWNLOAD.equals(job.kind), stopped = s == StudioJobs.State.CANCELLED;
                say(line, !stopped ? (job.error.isEmpty() ? Lang.t("The job failed.", "Der Auftrag ist fehlgeschlagen.") : job.error)
                    : load ? Lang.t("Paused. It goes on where it stopped.", "Pausiert. Es geht dort weiter, wo es aufgehört hat.") : Lang.t("Cancelled.", "Abgebrochen."));
                if (repeatable(job)) turn(false, !stopped ? Lang.t("Try again", "Nochmal versuchen") : load ? Lang.t("Continue", "Weiterladen") : Lang.t("Start again", "Nochmal starten"), v -> next.again(job));
                else bar.setVisibility(GONE);
            }
        }
        private void ready() {
            say(line, Lang.t("Ready", "Fertig") + " · " + StudioJobs.duration((job.finishedAt - job.startedAt) / 1000));
            final String made = job.resultId;
            if (!made.isEmpty()) {
                turn(true, Lang.t("Open", "Öffnen"), v -> next.open(made));
                if (picture != null) { picture.setContentDescription(null); picture.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); picture.setOnClickListener(v -> next.open(made)); next.small(made, b -> { if (b != null && picture != null) place(b); }); }
                return;
            }
            if (StudioJobs.UPSCALE.equals(job.kind)) { say(line, line.getText() + Lang.t(" · saved with your files", " · bei deinen Dateien gespeichert")); final PictureSaver.Saved kept = ((StudioService.UpscaleTask) job.payload).kept; if (kept != null && kept.uri != null) turn(true, Lang.t("Open", "Öffnen"), v -> next.saved(kept.uri, job.title)); else turn(true, Lang.t("My files", "Meine Dateien"), v -> next.files()); return; }
            ImageCatalog.Pack p = job.payload instanceof StudioService.DownloadTask ? ImageCatalog.find(((StudioService.DownloadTask) job.payload).packId) : null;
            if (p != null && !p.modes.isEmpty()) turn(true, Lang.t("Create a picture", "Bild erstellen"), v -> next.create(p.id));
            else bar.setVisibility(GONE);                               // a sharpener: there is nothing to open
        }
        /** The bar grows into the next step; a card that was not watched shows that step at once. */
        private void turn(boolean good, String label, OnClickListener does) {
            boolean ran = shown == StudioJobs.State.RUNNING; bar.setVisibility(VISIBLE);
            if (!ran) bar.reset(label, does); else if (good) bar.finish(label, does); else { bar.setOnClickListener(does); bar.back(label); }
        }
    }

    private Drawable problemCard() {
        GradientDrawable d = new GradientDrawable(); d.setColor(0x262A1A4A); d.setCornerRadius(h.dp(14)); d.setStroke(h.dp(1), h.problem());
        return d;
    }
}
