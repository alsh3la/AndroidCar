package app.btplus.car;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;

/** How fast the car goes: from the iPhone while it shares its location, or else from this unit's GPS. */
final class Speed implements LocationListener {
    private static final long GONE_MS = 5000;
    /** Below this, a parked car seems to creep, because GPS is never quite still. */
    private static final float STILL = 0.7f;

    private static float last = -1;
    private static long lastMs;
    private static Speed listener;

    private Speed() {}

    /** Takes a speed in meters per second. Below 0 means that the source doesn't know it. */
    static synchronized void told(float now) {
        last = now;
        lastMs = SystemClock.elapsedRealtime();
    }

    /** The number to show, or -1 when the speed isn't known now. */
    static synchronized int now(Context c) {
        if (last < 0 || SystemClock.elapsedRealtime() - lastMs > GONE_MS) return -1;
        return last < STILL ? 0 : Math.round(last * (miles(c) ? 2.23694f : 3.6f));
    }

    /** True while the car drives. Once it does, only a much slower speed counts as standing. */
    static synchronized boolean driving(boolean already) {
        if (last < 0 || SystemClock.elapsedRealtime() - lastMs > GONE_MS) return false;
        return last > (already ? 1f : 2.5f);
    }

    static boolean miles(Context c) { return c.getSharedPreferences("look", Context.MODE_PRIVATE).getBoolean("miles", false); }
    static void setMiles(Context c, boolean on) { c.getSharedPreferences("look", Context.MODE_PRIVATE).edit().putBoolean("miles", on).apply(); }

    /** Reads the unit's own GPS, only while the speed is on the screen. */
    static void listen(Context c, boolean on) {
        LocationManager m = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        try {
            if (listener != null) m.removeUpdates(listener);
            listener = null;
            if (!on) return;
            listener = new Speed();
            m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, listener, Looper.getMainLooper());
        } catch (RuntimeException noGps) {
            // The iPhone can still tell it.
            listener = null;
        }
    }

    @Override
    public void onLocationChanged(Location l) { told(l.hasSpeed() ? l.getSpeed() : -1); }

    @Override
    public void onStatusChanged(String provider, int status, Bundle more) {}

    @Override
    public void onProviderEnabled(String provider) {}

    @Override
    public void onProviderDisabled(String provider) {}
}
