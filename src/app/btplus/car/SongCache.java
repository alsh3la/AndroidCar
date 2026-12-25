package app.btplus.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Environment;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Keeps the names and covers of the songs, so that a start doesn't have to open every song again.
 * They are kept on the drive that holds the songs, in the app's own folder: Android lets an app
 * write nowhere else on a USB stick. A song that changed gets a new key and is read again.
 */
final class SongCache {
    /** Small covers are for the lists, large ones for the pages. */
    static final int SMALL = 160, LARGE = 600;
    private static final String FOLDER = "saved", NAMES = "songs.json";
    private static final int MOST_LARGE = 800, STALE = 200;
    private static final long DRIVES_MS = 10000;
    /** Says that a song has no cover. Not an empty file: one is what a sudden power cut leaves. */
    private static final byte[] NONE = {'-'};

    private SongCache() {}

    // ---- Where ---------------------------------------------------------------------------

    private static File[] drives;
    private static long drivesAt;

    /** The app's folder on each drive. Asking Android takes a while, so it isn't done for every song. */
    private static synchronized File[] drives(Context c) {
        long now = SystemClock.elapsedRealtime();
        if (drives == null || now - drivesAt > DRIVES_MS || now < drivesAt) {
            drives = c.getExternalFilesDirs(null);
            drivesAt = now;
        }
        return drives;
    }

    /** A stick was put in or pulled out. */
    static synchronized void drivesChanged() { drives = null; }

    /** The folder for what belongs to this file. The unit's own storage stands in for a drive that can't be written. */
    private static File folder(Context c, File song) {
        for (File own : drives(c)) {
            String root = root(own);
            if (root == null || !song.getPath().startsWith(root + "/")) continue;
            File f = ready(new File(own, FOLDER));
            if (f != null) return f;
        }
        return ready(new File(c.getFilesDir(), FOLDER));
    }

    private static File ready(File f) {
        if (!f.isDirectory()) {
            if (!f.mkdirs()) return null;
            try {
                // Keeps the covers out of the gallery.
                new File(f, ".nomedia").createNewFile();
            } catch (IOException notNeeded) {
                // They only show up there.
            }
        }
        return f.canWrite() ? f : null;
    }

    private static String root(File own) {
        int cut = own == null ? -1 : own.getPath().indexOf("/Android/data/");
        return cut > 0 ? own.getPath().substring(0, cut) : null;
    }

    /** The same for a file as long as it isn't changed, also when the stick is in another port. */
    private static String key(Context c, File f) {
        String path = f.getPath();
        for (File own : drives(c)) {
            String root = root(own);
            if (root != null && path.startsWith(root + "/")) path = path.substring(root.length());
        }
        // Read again once: older versions didn't find every FLAC cover, and saved that there was none.
        if (Flac.is(f)) path += "|2";
        try {
            byte[] d = MessageDigest.getInstance("MD5").digest((path + "|" + f.length() + "|" + f.lastModified()).getBytes("UTF-8"));
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < 10; i++) b.append(String.format("%02x", d[i]));
            return b.toString();
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static void store(File f, byte[] data, boolean surely) throws IOException {
        File part = new File(f.getPath() + ".part");
        FileOutputStream out = new FileOutputStream(part);
        try {
            out.write(data);
            if (surely) out.getFD().sync();
        } finally {
            out.close();
        }
        if (!part.renameTo(f)) part.delete();
    }

    // ---- Names ---------------------------------------------------------------------------

    /** The names of the songs in one folder. Used on one thread. */
    static final class Names {
        private final Context context;
        private final File file;
        private final Map<String, String[]> known = new HashMap<String, String[]>(), used = new HashMap<String, String[]>();
        private int added;

        Names(Context c, File songs) {
            context = c;
            File dir = folder(c, new File(songs, "x"));
            file = dir == null ? null : new File(dir, NAMES);
            if (file == null || !file.isFile()) return;
            try {
                JSONObject all = new JSONObject(new String(Covers.read(new FileInputStream(file)), "UTF-8"));
                for (java.util.Iterator<String> i = all.keys(); i.hasNext();) {
                    String k = i.next();
                    JSONArray a = all.getJSONArray(k);
                    known.put(k, new String[]{a.getString(0), a.isNull(1) ? null : a.getString(1), a.isNull(2) ? null : a.getString(2)});
                }
            } catch (IOException unreadable) {
                known.clear();
            } catch (JSONException broken) {
                known.clear();
            }
        }

        /** Fills in the names if they are known. */
        boolean fill(SongLibrary.Song s) {
            String k = key(context, s.file);
            String[] n = known.get(k);
            if (n == null) return false;
            used.put(k, n);
            s.name(n[0], n[1], n[2]);
            return true;
        }

        void add(SongLibrary.Song s) {
            used.put(key(context, s.file), new String[]{s.title, s.artist, s.album});
            // The car can be turned off long before a large folder is done.
            if (++added % 200 == 0) save();
        }

        /** Writes only what still exists, and only if anything is new. */
        void done() {
            if (added > 0 || used.size() < known.size()) save();
        }

        private void save() {
            if (file == null) return;
            try {
                JSONObject all = new JSONObject();
                for (Map.Entry<String, String[]> e : used.entrySet()) {
                    JSONArray a = new JSONArray();
                    for (String n : e.getValue()) a.put(n == null ? JSONObject.NULL : n);
                    all.put(e.getKey(), a);
                }
                store(file, all.toString().getBytes("UTF-8"), true);
            } catch (IOException full) {
                UsbLog.add("song names not saved: " + full.getClass().getSimpleName());
            } catch (JSONException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
    }

    // ---- Covers --------------------------------------------------------------------------

    private static File picture(Context c, File of, int size) {
        File dir = folder(c, of);
        return dir == null ? null : new File(dir, key(c, of) + (size <= SMALL ? ".s" : ".l"));
    }

    /** The saved picture's bytes, an empty array when the file is known to have none, or null when nothing is saved. */
    static byte[] cover(Context c, File of, int size) {
        File f = picture(c, of, size);
        if (f == null || !f.isFile() || f.length() == 0) return null;
        try {
            byte[] b = Covers.read(new FileInputStream(f));
            return Arrays.equals(b, NONE) ? new byte[0] : b;
        } catch (IOException gone) {
            return null;
        }
    }

    /** Saves a cover, or with null that there is none. Returns the picture as it was made ready to save. */
    static byte[] keep(Context c, File of, int size, Bitmap b) {
        File f = picture(c, of, size);
        byte[] made = null;
        try {
            if (b == null) {
                if (f != null) store(f, NONE, false);
                return null;
            }
            int most = size <= SMALL ? SMALL : LARGE;
            float less = most / (float) Math.min(b.getWidth(), b.getHeight());
            Bitmap small = less >= 1 ? b : Bitmap.createScaledBitmap(b, Math.max(1, Math.round(b.getWidth() * less)),
                    Math.max(1, Math.round(b.getHeight() * less)), true);
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            small.compress(Bitmap.CompressFormat.JPEG, 88, out);
            made = out.toByteArray();
            if (f != null) store(f, made, false);
        } catch (IOException full) {
            UsbLog.add("cover not saved: " + full.getClass().getSimpleName());
        }
        return made;
    }

    /** The songs whose small cover isn't saved yet. Also clears away what belongs to songs that are gone. */
    static List<SongLibrary.Song> missing(Context c, List<SongLibrary.Song> all) {
        List<SongLibrary.Song> missing = new ArrayList<SongLibrary.Song>();
        Map<File, Set<String>> there = new HashMap<File, Set<String>>();
        Set<String> keys = new HashSet<String>();
        for (SongLibrary.Song s : all) {
            File f = picture(c, s.file, SMALL);
            if (f == null) continue;
            Set<String> names = there.get(f.getParentFile());
            if (names == null) {
                String[] n = f.getParentFile().list();
                there.put(f.getParentFile(), names = new HashSet<String>(n == null ? new ArrayList<String>() : Arrays.asList(n)));
            }
            keys.add(f.getName().substring(0, f.getName().length() - 2));
            if (!names.contains(f.getName())) missing.add(s);
        }
        for (Map.Entry<File, Set<String>> e : there.entrySet()) clean(e.getKey(), e.getValue(), keys);
        return missing;
    }

    private static void clean(File dir, Set<String> names, Set<String> keys) {
        List<File> gone = new ArrayList<File>(), large = new ArrayList<File>();
        for (String n : names) {
            if (!n.endsWith(".s") && !n.endsWith(".l")) continue;
            if (!keys.contains(n.substring(0, n.length() - 2))) gone.add(new File(dir, n));
            else if (n.endsWith(".l")) large.add(new File(dir, n));
        }
        // Pictures that lie beside songs are counted here too, and are simply saved again.
        if (gone.size() > STALE) for (File f : gone) f.delete();
        if (large.size() <= MOST_LARGE) return;
        final Map<File, Long> age = new HashMap<File, Long>();
        for (File f : large) age.put(f, f.lastModified());
        Collections.sort(large, new Comparator<File>() {
            @Override
            public int compare(File a, File b) { return age.get(a).compareTo(age.get(b)); }
        });
        for (File f : large.subList(0, large.size() - MOST_LARGE / 2)) f.delete();
    }

    /** For Setup: how many songs have a saved cover or are known to have none, and where. */
    static String state(Context c, File songs) {
        File dir = songs == null ? null : folder(c, new File(songs, "x"));
        String[] names = dir == null ? null : dir.list();
        int n = 0;
        if (names != null) for (String s : names) if (s.endsWith(".s")) n++;
        boolean usb = false;
        try {
            usb = dir != null && !dir.getPath().startsWith(c.getFilesDir().getPath()) && Environment.isExternalStorageRemovable(dir);
        } catch (IllegalArgumentException notADrive) {
            // Then it isn't a stick.
        }
        return n + " " + Words.of(usb ? "on the USB stick" : "on this unit");
    }
}
