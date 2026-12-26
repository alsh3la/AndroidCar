package app.btplus.car;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.IBinder;
import android.os.SystemClock;

/**
 * Gets everything going when the car starts: opens the app, looks for the phone's hotspot and goes
 * on with the music that played last. Each part is off until it is turned on in Setup.
 */
public final class AutoStart extends Service {
    private static final long STEP_MS = 2000, GIVE_UP_MS = 180000, ASLEEP_MS = 300000;
    /** How many steps a phone may take to start by itself before play is pressed. */
    private static final int PHONE_STEPS = 3;

    private static BroadcastReceiver watcher;
    private static long darkSince;
    /** What the last note said, so that it is written only when it changes. */
    private static Boolean notedFile;

    private final Handler clock = new Handler();
    private long start;
    private int steps, connectedSteps;
    private boolean opens, musicDone;

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("auto", Context.MODE_PRIVATE); }

    static boolean opensApp(Context c) { return prefs(c).getBoolean("open", false); }
    static boolean continuesMusic(Context c) { return prefs(c).getBoolean("music", false); }

    static void set(Context c, boolean app, boolean on) {
        prefs(c).edit().putBoolean(app ? "open" : "music", on).apply();
        watch(c);
    }

    /** Notes whether a file or the phone plays, for the next start. */
    static void remember(Context c) {
        if (BtLink.get().demo() || !NowPlaying.playing(c)) return;
        boolean file = NowPlaying.isFile(c);
        if (notedFile != null && notedFile == file) return;
        notedFile = file;
        prefs(c).edit().putBoolean("file", file).apply();
    }

    /** The unit has started. */
    static void booted(Context c) {
        if (opensApp(c) || continuesMusic(c)) c.startService(new Intent(c, AutoStart.class).putExtra("boot", true));
    }

    /** Many units only sleep when the car is off, and then nothing tells that they start again but the screen. */
    static void watch(Context any) {
        final Context c = any.getApplicationContext();
        if (watcher != null || !continuesMusic(c) && !WelcomeScreen.on(c) && !StartSound.chosen(c)) return;
        watcher = new BroadcastReceiver() {
            @Override
            public void onReceive(Context x, Intent i) {
                long now = SystemClock.elapsedRealtime();
                if (Intent.ACTION_SCREEN_OFF.equals(i.getAction())) {
                    darkSince = now;
                } else if (darkSince > 0) {
                    long slept = now - darkSince;
                    darkSince = 0;
                    UsbLog.add("screen on after " + slept / 1000 + " s");
                    if (slept >= ASLEEP_MS) WelcomeScreen.woke();
                    if (slept >= ASLEEP_MS && continuesMusic(c)) c.startService(new Intent(c, AutoStart.class));
                }
            }
        };
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_SCREEN_ON);
        c.registerReceiver(watcher, f);
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        Words.load(this);
        UsbLog.begin(this);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(5, new Notification.Builder(this).setSmallIcon(R.drawable.icon)
                .setContentTitle(Words.of("Getting your music ready"))
                .setPriority(Notification.PRIORITY_MIN).setContentIntent(open).build());
        opens = i != null && i.getBooleanExtra("boot", false) && opensApp(this);
        musicDone = !continuesMusic(this);
        start = SystemClock.elapsedRealtime();
        steps = connectedSteps = 0;
        UsbLog.add("automatic start");
        watch(this);
        clock.removeCallbacks(step);
        clock.postDelayed(step, STEP_MS);
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        clock.removeCallbacks(step);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) { return null; }

    private final Runnable step = new Runnable() {
        @Override
        public void run() {
            if (opens) {
                opens = false;
                startActivity(new Intent(AutoStart.this, MainActivity.class).putExtra("home", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            BtLink bt = BtLink.get();
            if (!bt.open() && !bt.opening()) bt.start();
            boolean linked = joinHotspot();
            if (!musicDone) music(bt);
            steps++;
            if (musicDone && linked || SystemClock.elapsedRealtime() - start > GIVE_UP_MS) stopSelf();
            else clock.postDelayed(this, STEP_MS);
        }
    };

    /** An iPhone's hotspot is only visible for a while, so the unit looks for it again and again. */
    private boolean joinHotspot() {
        CarServer link = CarServer.get(this);
        if (!link.on()) return true;
        link.begin();
        if (link.address() != null) return true;
        if (steps % 5 != 0) return false;
        try {
            WifiManager w = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            if (!w.isWifiEnabled()) w.setWifiEnabled(true);
            else if (w.startScan()) w.reconnect();
        } catch (RuntimeException refused) {
            UsbLog.add("Wi-Fi refused: " + refused.getClass().getSimpleName());
        }
        return false;
    }

    private void music(BtLink bt) {
        SongPlayer player = SongPlayer.get(this);
        if (bt.playing() || player.playing()) {
            done("plays already");
            return;
        }
        if (bt.inCall() || Voice.ownPlaying()) return;
        // The unit went back to the radio or another source by itself, or the person chose it.
        if (bt.source() > 0 && !bt.bluetoothSound()) {
            done("left source " + bt.source() + " alone");
            return;
        }
        if (prefs(this).getBoolean("file", false)) {
            SongLibrary library = SongLibrary.get(this);
            library.load();
            player.restore(library.songs());
            if (player.song() == null) return;
            player.toggle();
            done("goes on with a file");
        } else if (bt.connected() && ++connectedSteps >= PHONE_STEPS) {
            bt.playPause();
            done("goes on with the phone");
        }
    }

    private void done(String how) {
        musicDone = true;
        UsbLog.add("automatic start: " + how);
    }
}
