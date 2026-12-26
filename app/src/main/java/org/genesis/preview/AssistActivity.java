package org.genesis.preview;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Update 78: makes Gen eligible as the assistant app of the phone. The owner chooses that in the phone's settings; then the
 * assistant gesture opens the chat, ready to type. She does not listen and does not see the screen.
 */
public final class AssistActivity extends Activity {
    /** In the intent for the window of Gen: put the cursor into the writing bar. */
    static final String READY = "genesis_ready_to_type";
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        startActivity(new Intent(this, MainActivity.class).setAction("org.genesis.preview.ASSIST").putExtra(READY, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
}
