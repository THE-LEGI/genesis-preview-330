package org.genesis.preview;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Update 78: after a restart of the phone and after an update of Gen she looks whether she can go on with her own work. */
public final class SelfWorkReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        String what = i == null ? null : i.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(what) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(what)) SelfWork.look(c, false);
    }
}
