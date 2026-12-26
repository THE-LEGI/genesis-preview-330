package org.genesis.preview;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Update 78: "Ask Gen" in the menu that appears when text is marked in any app. The text goes into the writing bar; the owner decides what happens with it. */
public final class AskTextActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        CharSequence text = Intent.ACTION_PROCESS_TEXT.equals(getIntent().getAction()) ? getIntent().getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT) : null;
        if (text != null && !text.toString().trim().isEmpty())
            startActivity(new Intent(this, MainActivity.class).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text.toString().trim()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }
}
