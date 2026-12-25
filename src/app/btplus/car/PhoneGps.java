package app.btplus.car;

import android.app.AppOpsManager;
import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.location.Criteria;
import android.location.Location;
import android.location.LocationManager;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;

/**
 * Gives Android the phone's location in place of this unit's own GPS, so that every map app here
 * can use it. Android allows this only for the app chosen under "Select mock location app" in
 * Developer options. The locations themselves are never written to the log.
 */
final class PhoneGps {
    /** Without news for this long, the unit's own GPS takes over again. */
    private static final long GONE_MS = 15000;
    private static final String[] PROVIDERS = {LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER};

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static boolean on;
    private static long lastMs;
    private static float accuracy;

    private PhoneGps() {}

    static boolean allowed(Context c) {
        if (Build.VERSION.SDK_INT < 23) {
            return !"0".equals(Settings.Secure.getString(c.getContentResolver(), "mock_location"));
        }
        AppOpsManager ops = (AppOpsManager) c.getSystemService(Context.APP_OPS_SERVICE);
        try {
            return ops.checkOpNoThrow("android:mock_location", android.os.Process.myUid(), c.getPackageName())
                    == AppOpsManager.MODE_ALLOWED;
        } catch (RuntimeException unknown) {
            return false;
        }
    }

    /** Whether Location is on in the unit's settings. Map apps get no location at all without it. */
    static boolean locationOn(Context c) {
        return Settings.Secure.getInt(c.getContentResolver(), Settings.Secure.LOCATION_MODE, 0) != 0;
    }

    static synchronized boolean on() { return on; }
    static synchronized int accuracyMeters() { return Math.round(accuracy); }

    /** Takes one location. Speed and course are below 0 when the phone doesn't know them. Returns false when Android refuses. */
    static synchronized boolean take(Context context, double latitude, double longitude, float meters, float speed, float course, double altitude) {
        final Context c = context.getApplicationContext();
        LocationManager m = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        try {
            if (!on) {
                for (String p : PROVIDERS) {
                    remove(m, p);
                    m.addTestProvider(p, false, false, false, false, true, true, true, Criteria.POWER_LOW, Criteria.ACCURACY_FINE);
                    m.setTestProviderEnabled(p, true);
                }
            }
            for (String p : PROVIDERS) {
                m.setTestProviderLocation(p, fix(p, latitude, longitude, meters, speed, course, altitude));
            }
        } catch (RuntimeException refused) {
            // SecurityException while this app isn't the chosen one.
            for (String p : PROVIDERS) remove(m, p);
            if (on) UsbLog.add("phone location refused: " + refused.getClass().getSimpleName());
            on = false;
            stopService(c);
            return false;
        }
        accuracy = meters;
        Speed.told(speed);
        lastMs = SystemClock.elapsedRealtime();
        if (!on) {
            on = true;
            UsbLog.add("phone location on");
            main.post(new Runnable() {
                @Override
                public void run() {
                    c.startService(new Intent(c, Work.class));
                    main.removeCallbacksAndMessages(null);
                    main.postDelayed(new Watch(c), GONE_MS);
                }
            });
        }
        return true;
    }

    /** Android refuses a location without a time and an accuracy. */
    static Location fix(String provider, double latitude, double longitude, float meters, float speed, float course, double altitude) {
        Location l = new Location(provider);
        l.setLatitude(latitude);
        l.setLongitude(longitude);
        l.setAltitude(altitude);
        l.setAccuracy(Math.max(1, meters));
        if (speed >= 0) l.setSpeed(speed);
        if (course >= 0) l.setBearing(course);
        l.setTime(System.currentTimeMillis());
        l.setElapsedRealtimeNanos(SystemClock.elapsedRealtimeNanos());
        return l;
    }

    /** Hands the location back to the unit. Also called at the start, for what a killed app left behind. */
    static synchronized void stop(Context c) {
        LocationManager m = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (on || allowed(c)) for (String p : PROVIDERS) remove(m, p);
        if (!on) return;
        on = false;
        UsbLog.add("phone location off");
        stopService(c);
    }

    private static void remove(LocationManager m, String provider) {
        try {
            m.removeTestProvider(provider);
        } catch (RuntimeException notThere) {
            // There was none.
        }
    }

    private static void stopService(final Context c) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (!on()) c.stopService(new Intent(c, Work.class));
            }
        });
    }

    private static final class Watch implements Runnable {
        private final Context context;

        Watch(Context c) { context = c; }

        @Override
        public void run() {
            synchronized (PhoneGps.class) {
                if (!on) return;
                long left = lastMs + GONE_MS - SystemClock.elapsedRealtime();
                if (left > 0) {
                    main.postDelayed(this, left);
                    return;
                }
            }
            stop(context);
        }
    }

    /** Keeps the app alive while a map app is on the screen. */
    public static final class Work extends Service {
        @Override
        public int onStartCommand(Intent i, int flags, int id) {
            Words.load(this);
            PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                    PendingIntent.FLAG_UPDATE_CURRENT);
            startForeground(3, new Notification.Builder(this).setSmallIcon(R.drawable.icon)
                    .setContentTitle(Words.of("Maps use your iPhone's location"))
                    .setPriority(Notification.PRIORITY_LOW).setContentIntent(open).build());
            return START_NOT_STICKY;
        }

        @Override
        public IBinder onBind(Intent i) { return null; }
    }
}
