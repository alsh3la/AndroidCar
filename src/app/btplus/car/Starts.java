package app.btplus.car;

import android.content.Context;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Counts crashes that come soon after a start. After three in a row, a bare page opens instead of
 * the app. The count is the length of a small file, because two processes use it.
 */
final class Starts {
    static final long SOON_MS = 60000;
    private static final int MOST = 3;
    private static long began;

    private Starts() {}

    static void began() { began = SystemClock.elapsedRealtime(); }

    static void crashed(Context c) {
        if (SystemClock.elapsedRealtime() - began >= SOON_MS) return;
        try {
            FileOutputStream out = new FileOutputStream(file(c), true);
            try {
                out.write('x');
                out.getFD().sync();
            } finally {
                out.close();
            }
        } catch (IOException notCounted) {
            // The app is ending anyway.
        }
    }

    static boolean failing(Context c) { return file(c).length() >= MOST; }

    static void fine(Context c) { file(c).delete(); }

    private static File file(Context c) { return new File(c.getFilesDir(), "failed-starts"); }
}
