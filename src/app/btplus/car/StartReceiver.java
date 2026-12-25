package app.btplus.car;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Starts the background work with the unit, but only while the original app is off. */
public final class StartReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context c, Intent i) {
        String action = i.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            CallService.follow(c);
        }
    }
}
