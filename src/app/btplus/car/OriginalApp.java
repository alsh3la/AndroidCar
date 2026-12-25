package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;

import java.io.IOException;

/** The unit's own Bluetooth app: whether it is on, and turning it off and on again. */
final class OriginalApp {
    static final String PACKAGE = "com.tw.bt";
    private static final String OFF_AT_BOOT = "originalOffAtBoot";

    private OriginalApp() {}

    /** True when it is turned off or gone. It can still be running until the unit restarts. */
    static boolean off(Context c) {
        try {
            return !c.getPackageManager().getApplicationInfo(PACKAGE, 0).enabled;
        } catch (PackageManager.NameNotFoundException gone) {
            return true;
        }
    }

    /** True when it was turned off from here and the unit has not restarted since. */
    static boolean waitsForRestart(Context c) {
        return off(c) && prefs(c).getInt(OFF_AT_BOOT, -1) == boot(c);
    }

    /** True when its background work is Bluetooth+'s to do. */
    static boolean replaced(Context c) { return off(c) && !waitsForRestart(c); }

    /** Blocking. Returns null when it worked, else what went wrong. */
    static String turn(Context c, boolean on) {
        String said;
        try {
            said = UnitShell.run(c, on ? "pm enable " + PACKAGE : "pm disable-user --user 0 " + PACKAGE);
        } catch (IOException e) {
            return e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        }
        if (off(c) == on) return said.isEmpty() ? "the unit refused" : said;
        prefs(c).edit().putInt(OFF_AT_BOOT, on ? -1 : boot(c)).commit();
        return null;
    }

    private static int boot(Context c) {
        return Build.VERSION.SDK_INT < 24 ? 0
                : Settings.Global.getInt(c.getContentResolver(), "boot_count", 0);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("original", Context.MODE_PRIVATE);
    }
}
