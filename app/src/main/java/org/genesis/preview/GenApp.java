package org.genesis.preview;

import android.app.Application;

/**
 * Update 78: the first thing of the app that Android starts, whatever woke it: the window, the widget, a job, a notice, the
 * music. So every part speaks the language the owner has chosen, also when the window was not open before.
 */
public final class GenApp extends Application {
    @Override public void onCreate() { super.onCreate(); SelfWork.language(this); }
}
