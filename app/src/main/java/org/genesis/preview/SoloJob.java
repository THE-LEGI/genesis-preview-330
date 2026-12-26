package org.genesis.preview;

import android.content.Context;

/**
 * Update 76, since update 78 only a door: her work while Gen is closed lives in SelfWork (switches, state, next start),
 * SelfWorkLoop (one small step after the other), SelfWorkJob and SelfWorkService. The window of Gen still asks here.
 */
final class SoloJob {
    private SoloJob() {}
    /** Gen was opened: the run ends after the current word. Normally that takes well under a second; the limit is only for a very long save. */
    private static final long LIMIT_MS = 25_000L;

    static boolean on(Context c) { return SelfWork.on(c); }
    static void set(Context c, boolean on) { SelfWork.set(c, on); }
    /** The last run in one line: when, how many steps, battery, heat and why it ended. Never content. */
    static String last(Context c) { return SelfWork.last(c); }
    /** Gen was opened and her data is open: a stop from outside is over, and the next run is planned. */
    static void ensure(Context c) { SelfWork.opened(c); }
    static boolean noticeAllowed(Context c) { return SelfWorkNotice.allowed(c); }
    /** Returns as soon as her head and the model are free. The loaded model stays for the chat. */
    static void stopAndWait() { SelfWork.handOver(LIMIT_MS); }
}
