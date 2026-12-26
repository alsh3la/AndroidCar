package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaPlayer;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * The person's own sound for the start of the car, in place of the spoken welcome. The app keeps a copy, so it
 * plays before the USB stick or the phone is ready. Voice plays it, and ends it after LIMIT_MS.
 */
final class StartSound {
    static final int LIMIT_MS = 15000, FADE_MS = 1500;
    static final long LARGEST = 60 << 20;
    /** Sounds for the start can be here on the USB stick, apart from the songs. */
    static final String FOLDER = "Start sounds";

    /** The file isn't a sound that this unit can play. */
    static final class Unplayable extends IOException {
        Unplayable() { super("can't play this"); }
    }

    private StartSound() {}

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("startsound", Context.MODE_PRIVATE); }

    static File file(Context c) { return new File(new File(c.getFilesDir(), "start"), "sound"); }

    static boolean chosen(Context c) { return file(c).isFile(); }

    /** What it is called, or null when there is none. */
    static String name(Context c) { return chosen(c) ? prefs(c).getString("name", "") : null; }

    static void keep(Context c, File from) throws IOException {
        if (from.length() > LARGEST) throw new IOException("too big");
        FileInputStream in = new FileInputStream(from);
        try {
            keep(c, in, from.length(), from.getName());
        } finally {
            in.close();
        }
    }

    /** The old sound stays until the new one is complete and plays. Not on the main thread. */
    static synchronized void keep(Context c, InputStream in, long length, String name) throws IOException {
        File end = file(c), part = new File(end.getPath() + ".part");
        end.getParentFile().mkdirs();
        try {
            FileOutputStream out = new FileOutputStream(part);
            try {
                CarServer.copy(in, out, length);
            } finally {
                out.close();
            }
            check(part);
            if (!part.renameTo(end)) throw new IOException("not saved");
        } finally {
            part.delete();
        }
        int dot = name.lastIndexOf('.');
        prefs(c).edit().putString("name", dot > 0 ? name.substring(0, dot) : name).commit();
        UsbLog.add("start sound saved");
    }

    private static void check(File f) throws IOException {
        MediaPlayer p = new MediaPlayer();
        try {
            p.setDataSource(f.getPath());
            p.prepare();
        } catch (IOException broken) {
            throw new Unplayable();
        } catch (RuntimeException broken) {
            throw new Unplayable();
        } finally {
            p.release();
        }
    }

    static synchronized void remove(Context c) {
        file(c).delete();
        prefs(c).edit().clear().apply();
    }

    /** How loud it is after this time: full, then softer until the limit. */
    static float volume(long ms) { return ms <= LIMIT_MS - FADE_MS ? 1 : Math.max(0, (LIMIT_MS - ms) / (float) FADE_MS); }
}
