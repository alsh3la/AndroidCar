package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Environment;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The whole setup in one file on the USB stick: looks, buttons, favorites, places and all switches.
 * Left out: the PIN, the paired phones' secrets, contacts' pictures and what the phone sends again by itself.
 */
final class Backup {
    private static final String FOLDER = "Backup", NAME = "settings.json", APP = "Bluetooth+ settings";
    private static final String[] GROUPS = {"look", "auto", "bar", "home", "places", "favorites", "songs", "welcome", "car", "guest"};
    /** The Bluetooth name and PIN belong to the unit, and the tokens would let anyone with the stick in. */
    private static final String[] SECRET = {"look/name", "look/pin", "car/tokens"};
    private static final int LARGEST = 12 << 20;

    private Backup() {}

    private static SharedPreferences own(Context c) { return c.getSharedPreferences("backup", Context.MODE_PRIVATE); }

    /** After the first time, it keeps itself up to date. */
    static boolean automatic(Context c) { return own(c).getBoolean("auto", false); }

    private static boolean secret(String group, String key) {
        for (String s : SECRET) if (s.equals(group + "/" + key)) return true;
        return false;
    }

    // ---- Where -------------------------------------------------------------------------------

    private static File drive(Context c) {
        for (File d : SongLibrary.drives(c)) if (!d.equals(Environment.getExternalStorageDirectory())) return d;
        return null;
    }

    static boolean stickIsIn(Context c) { return drive(c) != null; }

    /** This app's own folder on the stick, which needs no permission. */
    private static File ownFolder(Context c, File drive) {
        for (File f : c.getExternalFilesDirs(null)) {
            if (f != null && f.getPath().startsWith(drive.getPath() + "/")) return new File(f, FOLDER);
        }
        return null;
    }

    /** The newest backup on the stick, or null. */
    static File find(Context c) {
        File drive = drive(c), best = null;
        if (drive == null) return null;
        File open = Stick.child(Stick.child(drive, Stick.NAME), FOLDER), hidden = ownFolder(c, drive);
        for (File folder : new File[]{open, hidden}) {
            File f = folder == null ? null : new File(folder, NAME);
            if (f != null && f.isFile() && (best == null || f.lastModified() > best.lastModified())) best = f;
        }
        return best;
    }

    // ---- Saving ------------------------------------------------------------------------------

    /** Not on the main thread. */
    static synchronized void save(Context c) throws IOException, JSONException {
        File drive = drive(c);
        if (drive == null) throw new IOException("no stick");
        String text = text(c);
        byte[] b = new JSONObject().put("app", APP).put("made", System.currentTimeMillis()).put("setup", text).toString().getBytes("UTF-8");
        if (StickFiles.open(c, drive)) {
            StickFiles.save(c, new ByteArrayInputStream(b), b.length, folder(c, folder(c, drive, Stick.NAME), FOLDER), NAME);
        } else {
            writeOwn(ownFolder(c, drive), b);
        }
        own(c).edit().putBoolean("auto", true).putInt("saved", text.hashCode()).putString("on", drive.getName()).apply();
        UsbLog.add("setup saved on the stick");
    }

    /** The app may always write here itself. The old file stays until the new one is complete. */
    private static void writeOwn(File folder, byte[] b) throws IOException {
        if (folder == null || !folder.isDirectory() && !folder.mkdirs()) throw new IOException("can't write");
        File part = new File(folder, NAME + ".part"), end = new File(folder, NAME);
        try {
            FileOutputStream out = new FileOutputStream(part);
            try {
                out.write(b);
                out.getFD().sync();
            } finally {
                out.close();
            }
            if (!part.renameTo(end)) throw new IOException("can't rename");
        } finally {
            part.delete();
        }
    }

    private static File folder(Context c, File in, String name) throws IOException {
        File f = Stick.child(in, name);
        if (f != null) return f;
        StickFiles.makeFolder(c, in, name);
        return new File(in, name);
    }

    /** Saves again when something changed, on the same stick. Not on the main thread. */
    static void keepUpToDate(Context c) {
        try {
            File d = drive(c);
            if (!automatic(c) || d == null || !d.getName().equals(own(c).getString("on", ""))) return;
            if (own(c).getInt("saved", 0) != text(c).hashCode() || find(c) == null) save(c);
        } catch (Exception later) {
            UsbLog.add("setup not saved: " + later.getClass().getSimpleName());
        }
    }

    /** The same setup always gives the same text. */
    private static String text(Context c) throws JSONException, IOException {
        JSONObject all = new JSONObject();
        for (String group : GROUPS) {
            JSONArray out = new JSONArray();
            for (Map.Entry<String, ?> e : new TreeMap<String, Object>(c.getSharedPreferences(group, Context.MODE_PRIVATE).getAll()).entrySet()) {
                if (secret(group, e.getKey())) continue;
                Object v = e.getValue();
                JSONArray one = new JSONArray().put(e.getKey());
                if (v instanceof Boolean) one.put("b").put(v);
                else if (v instanceof Integer) one.put("i").put(v);
                else if (v instanceof Long) one.put("l").put(v);
                else if (v instanceof Float) one.put("f").put(((Float) v).doubleValue());
                else if (v instanceof String) one.put("s").put(v);
                else if (v instanceof Set) {
                    JSONArray set = new JSONArray();
                    for (Object s : new java.util.TreeSet<Object>((Set<?>) v)) set.put(s);
                    one.put("t").put(set);
                }
                out.put(one);
            }
            all.put(group, out);
        }
        File w = Theme.wallpaperFile(c);
        if (w.isFile()) all.put("wallpaper", Base64.encodeToString(read(w), Base64.NO_WRAP));
        return all.toString();
    }

    private static byte[] read(File f) throws IOException {
        if (f.length() > LARGEST) throw new IOException("too big");
        InputStream in = new FileInputStream(f);
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) f.length());
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    // ---- Bringing back -----------------------------------------------------------------------

    /**
     * Puts the setup of the backup in place of this one. The app must start again afterwards.
     * Everything is read before anything changes, so a broken file changes nothing.
     */
    static synchronized void restore(Context c) throws IOException, JSONException {
        File f = find(c);
        if (f == null) throw new IOException("no backup");
        JSONObject file = new JSONObject(new String(read(f), "UTF-8"));
        if (!APP.equals(file.optString("app"))) throw new IOException("another file");
        String text = file.getString("setup");
        JSONObject all = new JSONObject(text);
        SharedPreferences.Editor[] changes = new SharedPreferences.Editor[GROUPS.length];
        for (int g = 0; g < GROUPS.length; g++) {
            SharedPreferences p = c.getSharedPreferences(GROUPS[g], Context.MODE_PRIVATE);
            changes[g] = p.edit();
            // Older files know nothing of guests' favorites, so those stay.
            if (GROUPS[g].equals("guest") && !all.has("guest")) continue;
            for (String key : p.getAll().keySet()) if (!secret(GROUPS[g], key)) changes[g].remove(key);
            JSONArray in = all.optJSONArray(GROUPS[g]);
            for (int i = 0; in != null && i < in.length(); i++) {
                JSONArray one = in.getJSONArray(i);
                String key = one.getString(0), type = one.getString(1);
                if (secret(GROUPS[g], key)) continue;
                if (type.equals("b")) changes[g].putBoolean(key, one.getBoolean(2));
                else if (type.equals("i")) changes[g].putInt(key, one.getInt(2));
                else if (type.equals("l")) changes[g].putLong(key, one.getLong(2));
                else if (type.equals("f")) changes[g].putFloat(key, (float) one.getDouble(2));
                else if (type.equals("s")) changes[g].putString(key, one.getString(2));
                else if (type.equals("t")) {
                    Set<String> set = new HashSet<String>();
                    for (int k = 0; k < one.getJSONArray(2).length(); k++) set.add(one.getJSONArray(2).getString(k));
                    changes[g].putStringSet(key, set);
                }
            }
        }
        byte[] wallpaper = null;
        if (all.has("wallpaper")) {
            try {
                wallpaper = Base64.decode(all.getString("wallpaper"), Base64.DEFAULT);
            } catch (IllegalArgumentException broken) {
                throw new IOException("broken picture");
            }
        }
        for (SharedPreferences.Editor e : changes) e.commit();
        Guest.reread();
        if (wallpaper == null) Theme.wallpaperFile(c).delete();
        else Theme.keepWallpaper(c, wallpaper);
        own(c).edit().putBoolean("auto", true).putInt("saved", text.hashCode()).putString("on", drive(c).getName()).commit();
        UsbLog.add("setup brought back from the stick");
    }
}
