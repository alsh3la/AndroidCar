package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

/**
 * Moves a song that plays over Bluetooth. No unit documents a key for that, so a test tries the
 * numbers that the unit's media command leaves unused, watches where the song goes, and keeps the
 * ones that wind it forward or back. It runs only when the person starts it.
 */
final class BtSeek {
    /** What a test tells while it runs, and at its end. */
    interface Teller {
        void tell(String words, boolean over);
    }

    private static final int FIRST = 4, FIRST_NWD = 5, LAST = 9;
    private static final long WATCH_MS = 3500, REST_MS = 1200, STEP_MS = 1100;
    /** More than this next to normal playing is a jump. */
    private static final long JUMP_MS = 2500;
    private static final long ROOM_MS = 20000;
    private static final int MOST_STEPS = 45, MOST_SILENT = 4;

    private static final Handler clock = new Handler(Looper.getMainLooper());
    private static boolean testing;
    private static Runnable moving;

    private BtSeek() {}

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("seek", Context.MODE_PRIVATE); }

    private static int ahead(Context c) { return prefs(c).getInt("ahead", -1); }
    private static int back(Context c) { return prefs(c).getInt("back", -1); }

    static boolean found(Context c) { return ahead(c) >= 0 || back(c) >= 0; }

    static boolean testing() { return testing; }

    static String state(Context c) {
        return Words.of(ahead(c) >= 0 && back(c) >= 0 ? "Works on this unit, forward and back."
                : ahead(c) >= 0 ? "Works on this unit, forward only."
                : back(c) >= 0 ? "Works on this unit, back only."
                : prefs(c).getBoolean("tried", false) ? "The last test found no key for it on this unit."
                : "Experimental. Play a song on your phone, then try. It can skip or pause the song, and takes half a minute.");
    }

    // ---- Test ------------------------------------------------------------------------------

    static void test(final Context c, final Teller t) {
        final BtLink bt = BtLink.get();
        if (testing) return;
        if (bt.demo() || !bt.connected() || !bt.playing() || bt.inCall() || bt.source() > 0 && !bt.bluetoothSound()) {
            t.tell(Words.of("Play a song over Bluetooth first."), true);
            return;
        }
        if (bt.positionMs() < ROOM_MS || bt.lengthMs() - bt.positionMs() < 3 * ROOM_MS) {
            t.tell(Words.of("Let the song play for 20 seconds first, and not close to its end."), true);
            return;
        }
        stop();
        testing = true;
        UsbLog.add("seek test begins");
        t.tell(Words.of("Listening to the song…"), false);
        // The place known so far may be an old guess, and would make the first key look like a jump.
        clock.postDelayed(new Runnable() {
            @Override
            public void run() { next(c, bt, t, bt.nwd() ? FIRST_NWD : FIRST, -1, -1, false); }
        }, WATCH_MS);
    }

    private static void next(final Context c, final BtLink bt, final Teller t, final int key, final int ahead, final int back, final boolean heard) {
        if (key > LAST || ahead >= 0 && back >= 0 || !bt.connected() || bt.inCall()) {
            testing = false;
            boolean cut = !bt.connected() || bt.inCall();
            // A test that was cut short says nothing about the keys that it didn't reach.
            if (!cut || ahead >= 0 || back >= 0) {
                prefs(c).edit().putInt("ahead", ahead).putInt("back", back).putBoolean("tried", true).apply();
            }
            UsbLog.add("seek test ends, ahead " + ahead + ", back " + back + (cut ? ", cut short" : ""));
            t.tell(cut ? Words.of("The test was cut short. Try again.")
                    : !heard ? Words.of("This phone or unit doesn't tell the place in the song, so the test can't work here.") : state(c), true);
            return;
        }
        t.tell(Words.of("Trying key ") + (key - FIRST + 1) + " / " + (LAST - FIRST + 1), false);
        final long from = bt.positionMs();
        final int songs = bt.songsHeard(), told = bt.placesHeard();
        bt.mediaKey(key);
        clock.postDelayed(new Runnable() {
            @Override
            public void run() {
                long jump = bt.positionMs() - from - WATCH_MS;
                boolean same = bt.songsHeard() == songs, spoke = bt.placesHeard() != told;
                UsbLog.add("seek key " + key + ": jump " + jump + " ms, " + (same ? "same song" : "another song")
                        + (spoke ? "" : ", no place told") + (bt.playing() ? "" : ", paused"));
                boolean wound = same && spoke && bt.playing();
                final int a = wound && jump > JUMP_MS && ahead < 0 ? key : ahead;
                // Back at the very start is what a "previous" key does.
                final int b = wound && jump < -JUMP_MS && bt.positionMs() > WATCH_MS + 1500 && back < 0 ? key : back;
                final boolean h = heard || spoke;
                if (!bt.playing()) bt.mediaKey(0);
                clock.postDelayed(new Runnable() {
                    @Override
                    public void run() { next(c, bt, t, key + 1, a, b, h); }
                }, REST_MS);
            }
        }, WATCH_MS);
    }

    // ---- Moving ----------------------------------------------------------------------------

    /** Moves the song with the keys that the test found, or null without them. */
    static ProgressLine.Seeker seeker(final Context c) {
        final BtLink bt = BtLink.get();
        if (testing || !found(c) || bt.demo() || !bt.connected() || bt.title() == null || bt.lengthMs() <= 0) return null;
        return new ProgressLine.Seeker() {
            @Override
            public void onSeek(float part) { move(c, bt, (long) (part * bt.lengthMs())); }
        };
    }

    private static void stop() {
        if (moving != null) clock.removeCallbacks(moving);
        moving = null;
    }

    private static void move(Context c, final BtLink bt, final long to) {
        stop();
        final boolean forward = to > bt.positionMs();
        final int key = forward ? ahead(c) : back(c), songs = bt.songsHeard();
        if (key < 0) return;
        UsbLog.add("seek over Bluetooth, " + (forward ? "forward" : "back"));
        moving = new Runnable() {
            private int steps, silent, told = -1;

            @Override
            public void run() {
                long at = bt.positionMs();
                boolean there = forward ? at >= to - JUMP_MS : at <= to + JUMP_MS;
                silent = bt.placesHeard() == told ? silent + 1 : 0;
                told = bt.placesHeard();
                // Without news of the place it could run past it for ever.
                if (there || steps++ >= MOST_STEPS || silent >= MOST_SILENT || bt.songsHeard() != songs || !bt.connected() || bt.inCall()) {
                    UsbLog.add("seek over Bluetooth ends after " + (steps - 1) + " keys" + (there ? "" : ", not there"));
                    moving = null;
                    return;
                }
                bt.mediaKey(key);
                clock.postDelayed(this, STEP_MS);
            }
        };
        moving.run();
    }
}
