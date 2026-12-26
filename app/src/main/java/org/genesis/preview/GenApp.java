package org.genesis.preview;

import android.app.Application;
import android.content.res.Configuration;

/**
 * Runs first whenever Android starts Gen's process, also when it starts only a job, a notice, a tile or a widget (Update 78).
 * Before, only the main screen set the chosen language, so after a restart of the phone an English app wrote German notices.
 */
public final class GenApp extends Application {
    @Override public void onCreate() { super.onCreate(); language(); }
    /** The phone's own language was changed: Gen goes along when the owner chose "like the phone". */
    @Override public void onConfigurationChanged(Configuration now) { super.onConfigurationChanged(now); language(); }
    private void language() { try { SelfWork.language(this); } catch (RuntimeException notYet) { DiagLog.add("app", "language not read: " + notYet.getClass().getSimpleName()); } }
}
