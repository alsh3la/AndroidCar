package app.btplus.car;

import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;

/** Where the car is, for the paired iPhone, which remembers the last place as the parking spot. Never logged or kept here. */
final class Whereabouts implements LocationListener {
    private static final long OLD_MS = 120000;
    /** The phone hears sooner about a car that moved this far. */
    private static final float MOVED_METERS = 25;

    private static Whereabouts listener;
    private static Location last, told;
    private static long lastMs;

    private Whereabouts() {}

    /** Listens while the phone is there. Call on the main thread. */
    static void follow(Context c, boolean on) {
        if (on == (listener != null)) return;
        LocationManager m = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        try {
            if (!on) {
                m.removeUpdates(listener);
                listener = null;
                return;
            }
            listener = new Whereabouts();
            m.requestLocationUpdates(LocationManager.GPS_PROVIDER, 4000, 5, listener, Looper.getMainLooper());
        } catch (RuntimeException noGps) {
            listener = null;
        }
    }

    /** [latitude, longitude, accuracy in meters], or null when it isn't known now. */
    static synchronized JSONArray now() {
        if (last == null) return null;
        // Without movement there is no news, and the car still is where it was.
        if (listener == null && SystemClock.elapsedRealtime() - lastMs > OLD_MS) return null;
        told = last;
        try {
            return new JSONArray().put(last.getLatitude()).put(last.getLongitude()).put(Math.round(last.getAccuracy()));
        } catch (JSONException noNumber) {
            return null;
        }
    }

    static synchronized boolean moved() { return last != null && (told == null || last.distanceTo(told) > MOVED_METERS); }

    @Override
    public void onLocationChanged(Location l) {
        synchronized (Whereabouts.class) {
            last = l;
            lastMs = SystemClock.elapsedRealtime();
        }
    }

    @Override
    public void onStatusChanged(String provider, int status, Bundle more) {}

    @Override
    public void onProviderEnabled(String provider) {}

    @Override
    public void onProviderDisabled(String provider) {}
}
