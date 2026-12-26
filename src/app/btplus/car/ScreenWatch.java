package app.btplus.car;

import android.os.Handler;
import android.os.Looper;

/**
 * Notes in the USB log when the screen doesn't react, and what held it. It asks the main thread
 * for a sign of life every second while the app is in front.
 */
final class ScreenWatch extends Thread {
    private static final long EVERY_MS = 1000, STUCK_MS = 1500, AGAIN_MS = 5000;
    private static final int LINES = 14;

    private static ScreenWatch running;

    private final Handler main = new Handler(Looper.getMainLooper());
    private volatile boolean ended, answered;
    private final Runnable sign = new Runnable() {
        @Override
        public void run() { answered = true; }
    };

    private ScreenWatch() {
        super("screen-watch");
        setDaemon(true);
    }

    static void begin() {
        if (running != null) return;
        running = new ScreenWatch();
        running.start();
    }

    static void end() {
        if (running == null) return;
        running.ended = true;
        running.interrupt();
        running = null;
    }

    @Override
    public void run() {
        while (!ended) {
            answered = false;
            long from = now(), next = STUCK_MS;
            main.post(sign);
            while (!answered && !ended) {
                rest(50);
                long since = now() - from;
                if (answered || ended || since < next) continue;
                next = since + AGAIN_MS;
                UsbLog.add("screen stuck for " + since + " ms at" + place());
            }
            long took = now() - from;
            if (answered && took >= STUCK_MS) UsbLog.add("screen back after " + took + " ms");
            rest(EVERY_MS);
        }
    }

    /** Stands still while the unit sleeps, so a sleep is not taken for a freeze. */
    private static long now() { return System.nanoTime() / 1000000; }

    private void rest(long ms) {
        try {
            sleep(ms);
        } catch (InterruptedException over) {
            // The loop sees that it ended.
        }
    }

    /** Where the main thread is. Only names of the program's parts. */
    private static String place() {
        StringBuilder b = new StringBuilder();
        StackTraceElement[] all = Looper.getMainLooper().getThread().getStackTrace();
        for (int i = 0; i < Math.min(LINES, all.length); i++) b.append("\n    ").append(all[i]);
        return b.toString();
    }
}
