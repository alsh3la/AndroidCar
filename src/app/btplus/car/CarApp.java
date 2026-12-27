package app.btplus.car;

import android.app.Application;

/** Lets the Bluetooth link find out what kind of unit this is, whichever part starts first. */
public final class CarApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        Roots.begin(this);
        NwdChannel.look(this);
        Trip.follow(this);
    }

    /** Another app came to the front, or the unit is short of memory. A heavy map needs it more. */
    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_BACKGROUND || level == TRIM_MEMORY_RUNNING_CRITICAL) Covers.trim(0);
        else if (level == TRIM_MEMORY_UI_HIDDEN || level == TRIM_MEMORY_RUNNING_LOW) Covers.trim(Covers.IN_BACKGROUND);
    }
}
