package org.genesis.preview;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.PowerManager;
import android.os.SystemClock;

/**
 * Update 78: how warm the phone is, as one of the steps in WorkRules. Three things count: Android's own state, its forecast
 * for the next seconds and the temperature of the battery. The last step is remembered, also when Android ended her meanwhile.
 */
final class Heat {
    private Heat() {}
    private static long asked;
    private static float headroom = Float.NaN;

    static synchronized int step(Context c, float celsius) {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE); int status = 0;
        try {
            if (pm != null && Build.VERSION.SDK_INT >= 29) status = pm.getCurrentThermalStatus();
            long now = SystemClock.elapsedRealtime();
            // Android gives no value when it is asked more often than about every ten seconds.
            if (pm != null && Build.VERSION.SDK_INT >= 30 && (asked == 0 || now - asked >= 10_000L)) { asked = now; headroom = pm.getThermalHeadroom(10); }
        } catch (RuntimeException ignored) {}
        SharedPreferences p = SelfWork.prefs(c); int before = p.getInt("heat", WorkRules.COOL), step = WorkRules.heat(before, celsius, headroom, status);
        if (step != before) p.edit().putInt("heat", step).apply();
        return step;
    }
}
