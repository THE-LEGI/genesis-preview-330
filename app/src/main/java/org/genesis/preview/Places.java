package org.genesis.preview;

import android.app.Activity;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

import java.security.SecureRandom;

/**
 * Update 78: a tap on one of Gen's notices or on a widget button leads to the place it speaks about, not just "into the app".
 *
 * The main screen can be started by every app on the phone, and some places do something at once ("Speak" turns the microphone on). So the
 * intent carries a random key that only this installation knows; without it a place is ignored. Gen herself opens the place only after she is
 * unlocked: until then it waits in the intent.
 */
final class Places {
    private Places() {}
    static final String ASK = "ask", SPEAK = "speak", CREATE = "create", CHAT = "chat", BODY = "body", DISCORD = "discord", LEARN = "learn", MUSIC = "music", STUDY = "study", PLUGINS = "plugins";
    private static final String GO = "org.genesis.preview.GO.", KEY = "genesis_place_key", UPDATE = "update";
    private static final int CODE = 27200;

    private static synchronized String key(Context c) {
        SharedPreferences p = c.getApplicationContext().getSharedPreferences("genesis_places", Context.MODE_PRIVATE); String k = p.getString("key", ""); if (k.length() == 32) return k;
        byte[] b = new byte[16]; new SecureRandom().nextBytes(b); StringBuilder s = new StringBuilder(32); for (byte x : b) s.append(Character.forDigit((x >> 4) & 15, 16)).append(Character.forDigit(x & 15, 16));
        p.edit().putString("key", s.toString()).commit(); return s.toString();
    }
    /** What a notice or a button starts. Every place has its own action: Android treats intents that differ only in their extras as the same one. */
    static PendingIntent open(Context c, String place) { return PendingIntent.getActivity(c, CODE, to(c, place), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE); }
    static Intent to(Context c, String place) { return new Intent(c, MainActivity.class).setAction(GO + place).putExtra(KEY, key(c)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP); }
    /** The notices about a new version: the update window, or straight to the finished installation. */
    static PendingIntent update(Context c, boolean install) {
        Intent i = new Intent(c, MainActivity.class).setAction(GO + UPDATE + (install ? ".install" : "")).putExtra("genesis_update_notice", true).putExtra("genesis_install_ready", install).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, CODE, i, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    /** Where the tap that started or woke the main screen should lead, or null. The place is used up by this call. */
    static String take(Activity a) {
        Intent i = a.getIntent(); String action = i == null ? null : i.getAction(); if (action == null || !action.startsWith(GO)) return null;
        if ((i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) { drop(a); return null; }      // opened from the list of recent apps: the button was tapped long ago, "Speak" must not start the microphone again
        String sent; try { sent = i.getStringExtra(KEY); } catch (RuntimeException e) { sent = null; }      // extras of a foreign app may hold things this app cannot read
        if (sent == null || !sent.equals(key(a))) return null;
        String place = action.substring(GO.length()); drop(a); return place;
    }
    /** Forgets the place without opening it: Android hands the old intent over again when it rebuilds the screen after the app was ended. */
    static void drop(Activity a) {
        Intent i = a.getIntent(); if (i != null && i.getAction() != null && i.getAction().startsWith(GO)) { i.setAction(Intent.ACTION_MAIN); i.removeExtra(KEY); }
    }
}
