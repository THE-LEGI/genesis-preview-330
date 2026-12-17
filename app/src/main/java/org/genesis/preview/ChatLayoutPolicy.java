package org.genesis.preview;

/** Keep secondary shortcuts out of compact conversation windows. Main menu remains available. */
final class ChatLayoutPolicy {
    private ChatLayoutPolicy() {}
    static boolean showControls(boolean unlocked, boolean imeVisible, int usableHeightDp) {
        return unlocked && !imeVisible && usableHeightDp >= 420;
    }
    /** Space the conversation itself keeps when the shortcut panel is shown. */
    static final int MIN_CHAT_DP = 220;
    /**
     * Measured decision: chatSpaceDp is the height the conversation would have without the panel,
     * panelDp the panel's own height. The panel never pushes the conversation (or the composer) away.
     */
    static boolean showControls(boolean unlocked, boolean imeVisible, int usableHeightDp, int chatSpaceDp, int panelDp) {
        return showControls(unlocked, imeVisible, usableHeightDp) && panelDp > 0 && chatSpaceDp - panelDp >= MIN_CHAT_DP;
    }
}
