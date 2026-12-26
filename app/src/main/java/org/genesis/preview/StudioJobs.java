package org.genesis.preview;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The creation queue (Update 31). The owner starts every job explicitly; jobs run one after another on the phone,
 * each with a visible notification and a cancel button. Nothing here runs on its own and nothing is retried
 * secretly: a failed job stays failed until the owner starts it again. Pure Java so host tests can check it.
 * Update 78: there are two lanes. A download needs hardly any memory, so it runs beside a picture or a video that is
 * being made. Only what a job needs comes before it.
 */
final class StudioJobs {
    static final String PICTURE = "picture", UPSCALE = "upscale", DOWNLOAD = "download", VIDEO = "video";
    enum State { QUEUED, RUNNING, DONE, FAILED, CANCELLED }

    static final int MAX_WAITING = 8, MAX_KEPT = 30;

    static final class Job {
        final long id; final String kind, title; final Object payload; final long created;
        final AtomicBoolean cancel = new AtomicBoolean();
        volatile State state = State.QUEUED;
        volatile String stage = "", error = "", resultId = "";
        volatile float progress;           // 0..1, or -1 while unknown
        volatile long startedAt, finishedAt;
        /** Where this stretch of the work began and when (Update 78): a download that goes on has a part already, and enlarging runs at another speed than painting. */
        volatile float from; volatile long fromAt;
        volatile byte[] previewRgb; volatile int previewWidth, previewHeight;
        /** Update 78: a download that the creations behind it may need, for example a sharpener. They wait for it. */
        final boolean needed;
        Job(long id, String kind, String title, Object payload, long created, boolean needed) {
            this.id = id; this.kind = kind; this.title = title; this.payload = payload; this.created = created; this.needed = needed;
        }
        boolean loads() { return DOWNLOAD.equals(kind); }
        boolean finished() { return state == State.DONE || state == State.FAILED || state == State.CANCELLED; }
        /** Seconds left, estimated from the progress so far; -1 when unknown. */
        long etaSeconds(long now) {
            if (state != State.RUNNING || progress <= from + 0.02f || progress >= 1f || startedAt <= 0) return -1;
            double spent = (now - Math.max(startedAt, fromAt)) / 1000.0;
            return Math.max(0, Math.round(spent * (1 - progress) / (progress - from)));
        }
    }

    interface Listener { void changed(Job job); }

    private final List<Job> jobs = new ArrayList<>();
    private final List<Listener> listeners = new ArrayList<>();
    private long nextId = 1;

    synchronized void listen(Listener l) { if (l != null && !listeners.contains(l)) listeners.add(l); }
    synchronized void unlisten(Listener l) { listeners.remove(l); }

    /** Adds a job; returns null when too many jobs are already waiting. */
    Job add(String kind, String title, Object payload, long now) { return add(kind, title, payload, now, false); }
    Job add(String kind, String title, Object payload, long now, boolean needed) {
        Job j;
        synchronized (this) {
            int waiting = 0;
            for (Job x : jobs) if (x.state == State.QUEUED) waiting++;
            if (waiting >= MAX_WAITING) return null;
            j = new Job(nextId++, kind, title == null ? "" : title, payload, now, needed);
            jobs.add(j);
            trim();
        }
        notify(j);
        return j;
    }

    /** The next waiting job of one lane (downloads or creations), marked running; null when nothing may start there now. */
    Job start(long now, boolean loads) {
        Job j = null;
        synchronized (this) {
            for (Job x : jobs) if (x.state == State.RUNNING && x.loads() == loads) return null;
            for (Job x : jobs) {
                if (!loads && x.needed && !x.finished()) return null;          // what was asked for after it needs it
                if (x.state == State.QUEUED && x.loads() == loads) { j = x; break; }
            }
            if (j == null) return null;
            j.state = State.RUNNING; j.startedAt = now; j.progress = -1;
        }
        notify(j);
        return j;
    }

    void progress(Job j, String stage, float progress) {
        if (j.finished()) return;
        j.stage = stage == null ? "" : stage; j.progress = progress;
        notify(j);
    }

    /** From here on the time that is left is worked out anew: {@code progress} is what was done before. */
    void progressFrom(Job j, String stage, float progress, long now) { if (j.finished()) return; j.from = Math.max(0f, progress); j.fromAt = now; progress(j, stage, progress); }

    void preview(Job j, byte[] rgb, int w, int h) {
        if (j.finished() || rgb == null || rgb.length != w * h * 3) return;
        j.previewRgb = rgb; j.previewWidth = w; j.previewHeight = h;
        notify(j);
    }

    void done(Job j, String resultId, long now) { finish(j, State.DONE, "", resultId, now); }

    void fail(Job j, String error, long now) { finish(j, j.cancel.get() ? State.CANCELLED : State.FAILED, error, "", now); }

    /** Cancels a waiting job at once, or asks a running job to stop. Returns false for unknown or finished jobs. */
    boolean cancel(long id, long now) {
        Job j = find(id);
        if (j == null || j.finished()) return false;
        j.cancel.set(true);
        if (j.state == State.QUEUED) finish(j, State.CANCELLED, "", "", now); else notify(j);      // Update 78: every list says "Stopping…" at once, not only with the next step of the work
        return true;
    }

    void cancelAll(long now) { for (Job j : snapshot()) cancel(j.id, now); }

    private void finish(Job j, State s, String error, String resultId, long now) {
        synchronized (this) {
            if (j.finished()) return;
            j.state = s; j.error = error == null ? "" : error; j.resultId = resultId == null ? "" : resultId; j.finishedAt = now;
            if (s == State.DONE) j.progress = 1f;
            j.previewRgb = null;
        }
        notify(j);
    }

    synchronized Job find(long id) { for (Job j : jobs) if (j.id == id) return j; return null; }

    synchronized List<Job> snapshot() { return new ArrayList<>(jobs); }

    /** What is being made right now. It needs much memory, so other heavy work waits for it; a download does not count. */
    synchronized Job making() { for (Job j : jobs) if (j.state == State.RUNNING && !j.loads()) return j; return null; }
    synchronized Job loading() { for (Job j : jobs) if (j.state == State.RUNNING && j.loads()) return j; return null; }
    /** The job a notice speaks about: a creation before a download. */
    synchronized Job running() { Job j = making(); return j != null ? j : loading(); }
    /** True while this job waits because another one has to end first. */
    synchronized boolean held(Job j) { return j.state == State.QUEUED && (j.loads() ? loading() != null : making() != null || needed(j)); }
    private boolean needed(Job j) { for (Job x : jobs) { if (x == j) return false; if (x.needed && !x.finished()) return true; } return false; }

    synchronized boolean busy() { for (Job j : jobs) if (!j.finished()) return true; return false; }

    synchronized int waiting() { int n = 0; for (Job j : jobs) if (j.state == State.QUEUED) n++; return n; }

    /** Removes finished jobs from the list (results stay in the gallery). */
    synchronized void clearFinished() { jobs.removeIf(Job::finished); }

    private void trim() {
        while (jobs.size() > MAX_KEPT) {
            Job oldest = null;
            for (Job j : jobs) if (j.finished()) { oldest = j; break; }
            if (oldest == null) return;
            jobs.remove(oldest);
        }
    }

    private void notify(Job j) {
        List<Listener> copy;
        synchronized (this) { copy = new ArrayList<>(listeners); }
        for (Listener l : copy) { try { l.changed(j); } catch (RuntimeException ignored) {} }
    }

    /** "3 min 20 s" / "3 Min. 20 s". */
    static String duration(long seconds) {
        if (seconds < 0) return "";
        if (seconds < 60) return seconds + " s";
        long m = seconds / 60, s = seconds % 60;
        if (m >= 60) return (m / 60) + " h " + (m % 60) + Lang.t(" min", " Min.");
        return m + Lang.t(" min ", " Min. ") + s + " s";
    }
}
