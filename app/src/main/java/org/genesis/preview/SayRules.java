package org.genesis.preview;

/**
 * Update 78: when a message of hers may appear, in plain Java, so that a test can check it. She may write first as often as
 * she wants. She only never does it at a bad moment: at night, while Do Not Disturb is on, or during a call. And there is
 * never more than one unread notice from her: a new message joins it.
 */
final class SayRules {
    private SayRules() {}

    /** Quiet from 22:00 to 8:00. */
    static final int NIGHT = 22 * 60, MORNING = 8 * 60, DAY = 24 * 60;

    enum Hold { NONE, NOT_ALLOWED, CALL, DO_NOT_DISTURB, NIGHT }

    static boolean night(int minuteOfDay) { return minuteOfDay >= NIGHT || minuteOfDay < MORNING; }

    /** Minutes until the next morning at 8:00. At exactly 8:00 it is the morning of the next day. */
    static int toMorning(int minuteOfDay) { return minuteOfDay < MORNING ? MORNING - minuteOfDay : DAY - minuteOfDay + MORNING; }

    /**
     * Why a message has to wait, or NONE. answer: the owner has just written to her in the notice, so they are awake and
     * waiting; her reply then always appears, only without a sound at a quiet time.
     */
    static Hold hold(boolean allowed, boolean call, boolean doNotDisturb, int minuteOfDay, boolean answer) {
        if (!allowed) return Hold.NOT_ALLOWED;
        if (answer) return Hold.NONE;
        if (call) return Hold.CALL;
        if (doNotDisturb) return Hold.DO_NOT_DISTURB;
        return night(minuteOfDay) ? Hold.NIGHT : Hold.NONE;
    }

    /** A new notice may make the sound the owner chose for it. One that joins an unread notice is silent. A reply sounds, except at a quiet time. */
    static boolean sound(boolean unreadThere, boolean answer, boolean quiet) { return !quiet && (answer || !unreadThere); }

    /** Lines that stay in the notice: the newest ones. */
    static final int LINES = 10;
    static int firstShown(int lines) { return Math.max(0, lines - LINES); }

    /** Cut for a notice: whole words, at most max characters. */
    static String fit(String text, int max) {
        String t = text == null ? "" : text.trim();
        if (t.length() <= max) return t;
        int end = max - 1, space = t.lastIndexOf(' ', end);
        if (space > max / 2) end = space;
        if (Character.isHighSurrogate(t.charAt(end - 1))) end--;
        return t.substring(0, end).trim() + "…";
    }
}
