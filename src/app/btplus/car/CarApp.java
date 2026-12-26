package app.btplus.car;

import android.app.Application;

/** Lets the Bluetooth link find out what kind of unit this is, whichever part starts first. */
public final class CarApp extends Application {
    @Override
    public void onCreate() {
        super.onCreate();
        NwdChannel.look(this);
    }
}
