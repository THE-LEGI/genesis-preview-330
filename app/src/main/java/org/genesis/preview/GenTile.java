package org.genesis.preview;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;

/**
 * Update 78: Gen in the quick settings, the fields one pulls down from the top of the screen. It shows whether she works,
 * waits or is off. A tap switches her own work on and off, a long press opens Gen.
 */
public final class GenTile extends TileService {
    /** The tile looks again only when something changed; it costs nothing in between. */
    static void refresh(Context c) { try { requestListeningState(c, new ComponentName(c, GenTile.class)); } catch (RuntimeException ignored) {} }

    @Override public void onStartListening() { SelfWork.language(this); show(); }
    @Override public void onClick() {
        SelfWork.language(this);
        if (SelfWork.on(this) && !SelfWork.paused(this)) { SelfWork.set(this, false); SelfWork.OpenApp app = SelfWork.openApp; if (app != null) app.stop(); show(); return; }      // off always works, also on a locked phone
        if (isLocked()) unlockAndRun(this::on); else on();
    }
    private void on() {
        if (!SelfWorkNotice.allowed(this)) { open(); return; }                       // she never works unseen; the window of Gen explains it and asks
        SelfWork.set(this, true); show();                                            // when Android refuses the service here, as Android 14 does, the job does the work
    }

    private void show() {
        Tile t = getQsTile(); if (t == null) return;
        int state = SelfWork.state(this); String now = state == SelfWork.WORKS ? Lang.t("Works", "Arbeitet") : state == SelfWork.WAITS ? Lang.t("Waits", "Wartet") : Lang.t("Off", "Aus");
        t.setIcon(Icon.createWithResource(this, R.drawable.ic_stat_gen)); t.setLabel(Lang.t("Gen works", "Gen arbeitet"));
        t.setState(state == SelfWork.OFF ? Tile.STATE_INACTIVE : Tile.STATE_ACTIVE);
        t.setContentDescription(Lang.t("Gen works on her own: ", "Gen arbeitet selbstständig: ") + SelfWork.stateLine(this));
        if (Build.VERSION.SDK_INT >= 29) t.setSubtitle(now);
        if (Build.VERSION.SDK_INT >= 30) t.setStateDescription(now);
        t.updateTile();
    }

    @SuppressLint("StartActivityAndCollapseDeprecated") @SuppressWarnings("deprecation")
    private void open() {
        Intent i = new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT >= 34) startActivityAndCollapse(PendingIntent.getActivity(this, 90104, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)); else startActivityAndCollapse(i);
    }
}
