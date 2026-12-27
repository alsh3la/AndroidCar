package app.btplus.car;

import android.content.Context;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Writes what the app does to a USB stick, when one is plugged in. Lines wait in memory until
 * then. Callers must leave out names, phone numbers, songs and the PIN.
 */
final class UsbLog {
    static final String FILE = "bluetooth-plus-log.txt";
    private static final int MOST_WAITING = 4000;
    private static final long WRITE_EVERY_MS = 2000, LOOK_EVERY_MS = 10000, LARGEST_FILE = 2 << 20;

    private static final List<String> waiting = new ArrayList<String>();
    private static Context context;
    private static Handler writer;
    private static volatile String status = "starting";
    private static volatile boolean noStick;

    private UsbLog() {}

    static synchronized void begin(Context c) {
        if (context != null) return;
        context = c.getApplicationContext();
        Starts.began();
        HandlerThread t = new HandlerThread("usb-log");
        t.start();
        writer = new Handler(t.getLooper());
        String version = "?";
        try {
            version = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception unknown) {
            // The log is still useful without it.
        }
        add("==== Bluetooth+ " + version + " started, " + Build.MODEL + ", SDK " + Build.VERSION.SDK_INT + ", "
                + (NwdChannel.present() ? "NWD service, " : "")
                + TopwayChannel.property("ro.tw.version") + ", original app "
                + (OriginalApp.off(c) ? "off" : "on"));
        final Context app = c.getApplicationContext();
        final Thread.UncaughtExceptionHandler before = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override
            public void uncaughtException(Thread thread, Throwable e) {
                StringWriter s = new StringWriter();
                e.printStackTrace(new PrintWriter(s));
                add("CRASH on " + thread.getName() + "\n" + s);
                write();
                Starts.crashed(app);
                Apps.crashed(app);
                if (before != null) before.uncaughtException(thread, e);
            }
        });
        writer.post(new Runnable() {
            private long looked = -LOOK_EVERY_MS;

            @Override
            public void run() {
                // Asking for the stick wakes other parts of Android, so without news it is asked for less often.
                long now = SystemClock.elapsedRealtime();
                boolean news;
                synchronized (waiting) {
                    news = !waiting.isEmpty();
                }
                if (news && !noStick || now - looked >= LOOK_EVERY_MS) {
                    looked = now;
                    write();
                }
                writer.postDelayed(this, WRITE_EVERY_MS);
            }
        });
    }

    static void add(String line) {
        String at = new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US).format(new Date());
        synchronized (waiting) {
            if (waiting.size() >= MOST_WAITING) waiting.remove(0);
            waiting.add(at + "  " + line);
        }
    }

    /** Where the log stands, for the Setup page. */
    static String status() { return status; }

    private static synchronized void write() {
        File folder = stick();
        noStick = folder == null;
        if (folder == null) {
            status = "waiting for a USB stick";
            return;
        }
        List<String> lines;
        synchronized (waiting) {
            lines = new ArrayList<String>(waiting);
        }
        if (lines.isEmpty()) return;
        StringBuilder b = new StringBuilder();
        for (String l : lines) b.append(l).append('\n');
        File f = new File(folder, FILE);
        try {
            if (f.length() > LARGEST_FILE) {
                File old = new File(folder, "older-" + FILE);
                old.delete();
                if (!f.renameTo(old)) throw new IOException("can't start a new file");
            }
            FileOutputStream out = new FileOutputStream(f, true);
            try {
                out.write(b.toString().getBytes("UTF-8"));
                // The stick may be pulled out, or the car turned off, at any time.
                out.getFD().sync();
            } finally {
                out.close();
            }
            synchronized (waiting) {
                waiting.removeAll(new java.util.HashSet<String>(lines));
            }
            status = "saving to the USB stick";
        } catch (IOException e) {
            status = "can't write to the USB stick (" + e.getMessage() + ")";
        }
    }

    /** Writes the newest part of the log, from the stick and from memory. A line that is being saved comes only once. */
    static synchronized void copyTo(java.io.OutputStream out) throws IOException {
        File folder = stick();
        if (folder != null) {
            File now = new File(folder, FILE);
            try {
                long left = LARGEST_FILE - now.length();
                if (left > 0) tail(new File(folder, "older-" + FILE), left, out);
                tail(now, LARGEST_FILE, out);
            } catch (IOException pulledOut) {
                out.write("(the rest on the USB stick can't be read)\n".getBytes("UTF-8"));
            }
        }
        List<String> lines;
        synchronized (waiting) {
            lines = new ArrayList<String>(waiting);
        }
        for (String l : lines) out.write((l + "\n").getBytes("UTF-8"));
    }

    private static void tail(File f, long most, java.io.OutputStream out) throws IOException {
        if (!f.isFile()) return;
        java.io.RandomAccessFile in = new java.io.RandomAccessFile(f, "r");
        try {
            if (in.length() > most) {
                in.seek(in.length() - most);
                in.readLine();
            }
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
        } finally {
            in.close();
        }
    }

    /** The app's own folder on the first removable drive: Android lets an app write there. */
    static File stick() {
        for (File f : context.getExternalFilesDirs(null)) {
            if (f == null) continue;
            try {
                if (Environment.isExternalStorageRemovable(f)
                        && Environment.MEDIA_MOUNTED.equals(Environment.getExternalStorageState(f))) return f;
            } catch (IllegalArgumentException notADrive) {
                // Try the next one.
            }
        }
        return null;
    }
}
