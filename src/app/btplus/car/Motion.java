package app.btplus.car;

import android.content.Context;
import android.os.SystemClock;
import android.view.View;

/**
 * Short movements between two states. They follow the app's own switch in Setup and not Android's
 * animation scale, which people turn off on slow units to speed up everything else.
 */
final class Motion implements Runnable {
    interface Step {
        /** From 0 to 1, fast at first and then slower. The last call is always 1. */
        void at(float part);
    }

    private static Boolean on;

    private final View view;
    private final Step step;
    private final long start = SystemClock.uptimeMillis(), length;
    private boolean over;

    private Motion(View v, int ms, Step s) {
        view = v;
        length = ms;
        step = s;
    }

    static boolean on(Context c) {
        if (on == null) on = c.getSharedPreferences("look", Context.MODE_PRIVATE).getBoolean("motion", true);
        return on;
    }

    static void turn(Context c, boolean to) {
        on = to;
        c.getSharedPreferences("look", Context.MODE_PRIVATE).edit().putBoolean("motion", to).apply();
    }

    /** Goes to the end at once when movement is off or the view isn't on the screen. */
    static Motion run(View v, int ms, Step s) {
        Motion m = new Motion(v, ms, s);
        if (!on(v.getContext()) || !v.isAttachedToWindow() || !v.isShown()) {
            m.over = true;
            s.at(1);
        } else {
            m.run();
        }
        return m;
    }

    /** Stops where it is. */
    void cancel() {
        over = true;
        view.removeCallbacks(this);
    }

    @Override
    public void run() {
        if (over) return;
        float t = Math.min(1, (SystemClock.uptimeMillis() - start) / (float) length);
        // A page that was left doesn't need the steps in between.
        if (!view.isAttachedToWindow()) t = 1;
        over = t >= 1;
        float left = 1 - t;
        step.at(1 - left * left * left);
        if (!over) view.postOnAnimation(this);
    }
}
