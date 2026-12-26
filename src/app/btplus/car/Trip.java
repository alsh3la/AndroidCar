package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;

import java.util.Locale;

/**
 * Adds up the distance, time and speed of a trip from the unit's GPS, which is the iPhone's while
 * Grim gives it. Only the sums are kept, never where the car was, and the log gets none of it.
 */
final class Trip implements LocationListener {
    /** The sums of one trip. Speeds are in meters per second and times of day in milliseconds. */
    static final class Sums {
        double meters;
        long movingMs, ended;
        float top;

        float average() { return movingMs == 0 ? 0 : (float) (meters * 1000 / movingMs); }
    }

    /** A stop longer than this, such as for more than fuel, ends the trip. */
    static final long PAUSE_MS = 20 * 60000;
    private static final long EVERY_MS = 2000, SAVE_MS = 20000;
    private static final int LEAST_METERS = 300;
    /** GPS is never quite still, so a slower car counts as parked. */
    private static final float STILL = 1f, IMPOSSIBLE = 90f, VAGUE_METERS = 60;
    /** Between places that are further apart in time, such as in a tunnel, the straight line counts. */
    private static final double GAP_S = 10, LONGEST_GAP_S = 600;

    private static Trip listener;
    private static Sums now, before;

    private final Context context;
    private Location last;
    private float lastSpeed;
    private long savedMs;

    private Trip(Context c) { context = c; }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("trip", Context.MODE_PRIVATE); }

    static boolean on(Context c) { return prefs(c).getBoolean("on", true); }

    static void turn(Context c, boolean on) {
        prefs(c).edit().putBoolean("on", on).apply();
        follow(c);
    }

    /** Listens for as long as this app runs, also behind a map. Call on the main thread. */
    static void follow(Context c) {
        c = c.getApplicationContext();
        LocationManager m = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        try {
            if (listener != null) m.removeUpdates(listener);
            listener = null;
            if (!on(c)) return;
            Trip t = new Trip(c);
            m.requestLocationUpdates(LocationManager.GPS_PROVIDER, EVERY_MS, 0, t, Looper.getMainLooper());
            listener = t;
        } catch (RuntimeException noGps) {
            // Without a GPS there are no trips.
        }
    }

    @Override
    public void onLocationChanged(Location l) {
        if (l.hasAccuracy() && l.getAccuracy() > VAGUE_METERS) return;
        Location from = last;
        double seconds = from == null ? 0 : (l.getElapsedRealtimeNanos() - from.getElapsedRealtimeNanos()) / 1e9;
        if (from != null && seconds >= 0 && seconds < 0.5) return;
        float line = from == null ? 0 : from.distanceTo(l);
        float speed = l.hasSpeed() ? l.getSpeed() : seconds > 0 ? (float) (line / seconds) : 0;
        if (speed > IMPOSSIBLE) return;
        float slower = Math.min(speed, lastSpeed), middle = (speed + lastSpeed) / 2;
        last = l;
        lastSpeed = speed;
        if (seconds <= 0 || seconds > LONGEST_GAP_S) return;
        double meters = middle * seconds;
        if (seconds > GAP_S) {
            meters = line;
            middle = (float) (line / seconds);
            slower = 0;
            if (middle > IMPOSSIBLE) return;
        }
        if (middle >= STILL) add(meters, (long) (seconds * 1000), slower, l.getTime());
    }

    private void add(double meters, long ms, float top, long time) {
        load(context);
        if (Math.abs(time - now.ended) > PAUSE_MS) {
            if (now.meters >= LEAST_METERS) before = now;
            now = new Sums();
            savedMs = 0;
        }
        now.meters += meters;
        now.movingMs += ms;
        // One wrong speed among right ones doesn't count.
        now.top = Math.max(now.top, top);
        now.ended = time;
        // The power goes with the ignition, so it is saved on the way.
        if (Math.abs(time - savedMs) < SAVE_MS) return;
        savedMs = time;
        SharedPreferences.Editor e = prefs(context).edit();
        write(e, "now", now);
        write(e, "before", before);
        e.apply();
    }

    private static void load(Context c) {
        if (now != null) return;
        now = read(prefs(c), "now");
        before = read(prefs(c), "before");
    }

    private static void write(SharedPreferences.Editor e, String name, Sums s) {
        e.putString(name, Math.round(s.meters) + " " + s.movingMs + " " + s.ended + " " + Math.round(s.top * 100));
    }

    private static Sums read(SharedPreferences p, String name) {
        Sums s = new Sums();
        String[] v = p.getString(name, "").split(" ");
        if (v.length != 4) return s;
        try {
            s.meters = Long.parseLong(v[0]);
            s.movingMs = Long.parseLong(v[1]);
            s.ended = Long.parseLong(v[2]);
            s.top = Long.parseLong(v[3]) / 100f;
        } catch (NumberFormatException broken) {
            return new Sums();
        }
        return s;
    }

    /** The trip that goes on now, or null. */
    static Sums current(Context c) {
        if (!on(c)) return null;
        load(c);
        return now.meters >= LEAST_METERS && Math.abs(System.currentTimeMillis() - now.ended) <= PAUSE_MS ? now : null;
    }

    /** The trip before this one, or null. */
    static Sums previous(Context c) {
        if (!on(c)) return null;
        load(c);
        // Until the car moves again, the last trip is still the newest one.
        Sums s = now.meters >= LEAST_METERS && current(c) == null ? now : before;
        return s.meters >= LEAST_METERS ? s : null;
    }

    static String line(Context c, Sums s) {
        boolean miles = Speed.miles(c);
        double far = s.meters / (miles ? 1609.344 : 1000);
        long minutes = Math.max(1, Math.round(s.movingMs / 60000.0));
        String unit = " " + Words.of(miles ? "mph" : "km/h");
        return String.format(Locale.US, far < 100 ? "%.1f" : "%.0f", far) + " " + Words.of(miles ? "mi" : "km")
                + "  ·  " + (minutes < 60 ? minutes + " " + Words.of("min") : minutes / 60 + " " + Words.of("h") + " " + minutes % 60 + " " + Words.of("min"))
                + "  ·  " + Words.of("average") + " " + pace(s.average(), miles)
                + "  ·  " + Words.of("top") + " " + pace(s.top, miles) + unit;
    }

    private static int pace(float speed, boolean miles) { return Math.round(speed * (miles ? 2.23694f : 3.6f)); }

    @Override
    public void onStatusChanged(String provider, int status, Bundle more) {}

    @Override
    public void onProviderEnabled(String provider) {}

    @Override
    public void onProviderDisabled(String provider) {}
}
