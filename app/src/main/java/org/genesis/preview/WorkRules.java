package org.genesis.preview;

import java.util.Calendar;
import java.util.TimeZone;

/**
 * Update 78: the rules of her own work, in plain Java, so that a test on a computer can check every one of them.
 * The owner decided: she may work at any time, with or without the charger, down to 20 % battery, without a number per day.
 * What stays: the owner's switch, a visible notice with Stop, the protection against heat, and enough free memory for
 * whatever the owner is doing.
 */
final class WorkRules {
    private WorkRules() {}

    /** Without the charger she works down to this level. */
    static final int FLOOR = 20;
    static final long MINUTE = 60_000L, HOUR = 60 * MINUTE;
    /** So long she goes on with half the threads on a phone that stays warm. Then it gets its break. */
    static final long WARM_MS = 25 * MINUTE;

    /** Why she does not work now, or why a run ended. The order is the order in which the reasons are looked at. */
    enum Why { NONE, OFF, PAUSED, HALTED, NO_NOTICE, SEALED, STUDY_OFF, OPEN, BUSY, BATTERY, SAVER, WARM, MEMORY, STOPPED, TIME, IDLE, ERROR }

    /** What the phone looks like at this moment. */
    static final class Now {
        /** The owner's side: switch, notices, pause, ended in the phone's settings, password protection, self-study. */
        boolean on = true, notices = true, halted, sealed, studyOff;
        long clock, pausedUntil;
        /** Gen is open, or another part of her is busy for the owner. */
        boolean open, busy;
        /** The phone: battery in percent (below 0 = unknown), percent lost since this run began, heat as one of the steps below. */
        boolean plugged, saver, screenOn, memoryShort;
        int battery = -1, lost, heat;
        float celsius = Float.NaN;
        long freeMb;
        /** She is in the middle of a run. A warm phone then means half the threads; a hot one ends the run, and so does one that has been warm for long. */
        boolean working;
        long warmMs;
    }

    /** The first reason against working now, or NONE. */
    static Why why(Now n) {
        if (!n.on) return Why.OFF;
        if (n.clock < n.pausedUntil) return Why.PAUSED;
        if (n.halted) return Why.HALTED;
        if (!n.notices) return Why.NO_NOTICE;
        if (n.sealed) return Why.SEALED;
        if (n.studyOff) return Why.STUDY_OFF;
        if (n.open) return Why.OPEN;
        if (n.busy) return Why.BUSY;
        return body(n);
    }

    /** Only what the phone itself says. This part also holds while Gen is open. */
    static Why body(Now n) {
        // A weak cable can give less than she uses. Then the battery falls although it is plugged in, and the floor counts again.
        if (n.battery < FLOOR && (!n.plugged || n.lost >= 3)) return Why.BATTERY;
        if (n.saver) return Why.SAVER;
        if (n.heat >= (n.working && n.warmMs < WARM_MS ? HOT : WARM)) return Why.WARM;
        if (n.memoryShort) return Why.MEMORY;
        return Why.NONE;
    }

    // ---- heat ----

    /** COOL: normal. WARM: half the threads, a break after the piece. HOT: ends after this step. TOO_HOT: ends at once and frees the model. */
    static final int COOL = 0, WARM = 1, HOT = 2, TOO_HOT = 3;

    /** Step by the values alone. Unknown values are NaN and never count as warm. status is Android's own (0 none, 1 light, 2 moderate, 3 severe and more). */
    static int heatNow(float celsius, float headroom, int status) {
        if (status >= 3 || celsius >= 43f) return TOO_HOT;
        if (status == 2 || headroom >= 0.95f || celsius >= 40f) return HOT;
        if (status == 1 || headroom >= 0.85f || celsius >= 38f) return WARM;
        return COOL;
    }

    /** With memory: once the phone was warm she counts it as cool again only below 36 °C. So she does not switch on and off all the time. */
    static int heat(int before, float celsius, float headroom, int status) {
        int now = heatNow(celsius, headroom, status);
        if (now >= before) return now;
        return now == COOL && !(celsius >= 36f) && !(headroom >= 0.75f) ? COOL : before;
    }

    // ---- breaks ----

    /** How long until she looks again. wish: what her head asked for when it had nothing to do. */
    static long pause(Why why, int heat, long wish) {
        switch (why) {
            case WARM: return heat >= TOO_HOT ? HOUR : heat == HOT ? 15 * MINUTE : 10 * MINUTE;
            case TIME: case NONE: return heat >= WARM ? pause(Why.WARM, heat, 0) : 0;
            case IDLE: return Math.max(MINUTE, Math.min(6 * HOUR, wish));
            case MEMORY: case BUSY: case STOPPED: case OPEN: return 15 * MINUTE;
            case ERROR: return 30 * MINUTE;
            default: return HOUR;
        }
    }

    /** The next run is planned already. True: it keeps its time, because it waits for its turn. False: it waited for the phone or for the owner, and that is over. */
    static boolean keepsTime(Why now, Why plannedFor) {
        if (now != Why.NONE) return true;
        switch (plannedFor) { case NONE: case TIME: case IDLE: case STOPPED: case ERROR: return true; default: return false; }
    }

    /**
     * How the next look is planned: {wait in milliseconds, 1 = only on the charger}. With an empty battery the charger itself
     * wakes her; with a weak cable, where the battery falls although it is plugged in, only time helps.
     */
    static long[] next(Why why, int heat, long wish, boolean plugged) {
        if (why == Why.BATTERY && !plugged) return new long[]{MINUTE, 1};
        return new long[]{pause(why, heat, wish), 0};
    }

    /** Longest run inside one job. Android 12 and newer give a job 30 minutes, older ones 10; the rest is for ending cleanly. */
    static long pieceMs(int api) { return (api >= 31 ? 25 : 8) * MINUTE; }

    /** "Pause until tomorrow": the next 8 o'clock that is at least four hours away. */
    static long tomorrow(long now, TimeZone zone) {
        Calendar c = Calendar.getInstance(zone); c.setTimeInMillis(now);
        c.set(Calendar.HOUR_OF_DAY, 8); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0);
        while (c.getTimeInMillis() - now < 4 * HOUR) c.add(Calendar.DAY_OF_MONTH, 1);
        return c.getTimeInMillis();
    }

    // ---- the chain of jobs ----

    /** Two job numbers in turn: planning a number that is running right now would stop that run. */
    static final int JOB_A = 90101, JOB_B = 90102;
    static int other(int job) { return job == JOB_A ? JOB_B : JOB_A; }

    // ---- network, memory, cores ----

    /** Pages are read on Wi-Fi, or on mobile data when the owner allowed that, and never while roaming on mobile data. */
    static boolean web(boolean online, boolean unmetered, boolean roaming, boolean mobileAllowed) { return online && (unmetered || mobileAllowed && !roaming); }

    /** Free memory is short: the owner's own apps come first, so while the screen is on she gives way earlier. */
    static boolean memoryShort(boolean systemLow, long freeMb, boolean screenOn) { return systemLow || freeMb < (screenOn ? 900 : 512); }
    /** The model is not in memory yet. It is loaded only when enough stays free afterwards; otherwise she would have to let go of it again at once. */
    static boolean roomFor(long modelMb, long freeMb, boolean screenOn) { return freeMb - modelMb >= (screenOn ? 1200 : 768); }

    /** Number of cores in a list such as "0-3,6", or fallback when the list makes no sense. */
    static int cores(String list, int fallback) {
        int n = 0;
        try {
            for (String part : list.trim().split(",")) {
                int dash = part.indexOf('-');
                n += dash < 0 ? (Integer.parseInt(part.trim()) >= 0 ? 1 : 0) : Integer.parseInt(part.substring(dash + 1).trim()) - Integer.parseInt(part.substring(0, dash).trim()) + 1;
            }
        } catch (RuntimeException e) { return fallback; }
        return n > 0 ? n : fallback;
    }

    // ---- why Android ended her last time ----

    /** OWNER: the owner ended the whole app in the phone's settings or in Android's list of active apps. MEMORY: Android needed the memory. RESTARTED: the phone itself went off. */
    enum End { NORMAL, OWNER, MEMORY, TOO_MUCH_WORK, UPDATED, RESTARTED, OTHER }

    /** reason: the number in Android's ApplicationExitInfo. text: Android's own description, used only where the number says too little. */
    static End end(int reason, String text, boolean updated) {
        String t = text == null ? "" : text;
        if (updated || reason == 16) return End.UPDATED;                          // REASON_PACKAGE_UPDATED; older phones only show it by the time of the update
        if (t.contains("MemoryLimiter") || reason == 3) return End.MEMORY;        // the memory limit of Android 17, or REASON_LOW_MEMORY
        if (reason == 9) return End.TOO_MUCH_WORK;                                // REASON_EXCESSIVE_RESOURCE_USAGE
        // REASON_USER_REQUESTED: "fully stop …" is Stop in the list of active apps, "stop …" is a forced stop. Swiping the window away is neither.
        if (reason == 10) return t.startsWith("fully stop") || t.startsWith("stop ") ? End.OWNER : End.NORMAL;
        return reason == 1 || reason == 11 ? End.NORMAL : End.OTHER;
    }
}
