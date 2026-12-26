package app.btplus.car;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * The folder "Bluetooth+" that a computer puts on a USB stick, with Music, Playlists, Themes and
 * Videos in it. It is used by itself as soon as the stick is in.
 */
final class Stick {
    static final String NAME = "Bluetooth+", MUSIC = "Music", PLAYLISTS = "Playlists", THEMES = "Themes", VIDEOS = "Videos";

    private Stick() {}

    /** The prepared folder, or null. A USB stick goes before the unit's own storage. */
    static File find(Context c) {
        File own = null;
        for (File drive : SongLibrary.drives(c)) {
            File f = on(drive);
            if (f == null) continue;
            if (!drive.equals(android.os.Environment.getExternalStorageDirectory())) return f;
            own = f;
        }
        return own;
    }

    /** At the top of the drive, or one folder down, such as in Download. */
    private static File on(File drive) {
        File f = child(drive, NAME);
        File[] all = f != null ? null : drive.listFiles();
        if (all != null) {
            for (File d : all) if (f == null && d.isDirectory() && !"Android".equals(d.getName())) f = child(d, NAME);
        }
        return f;
    }

    static File child(File folder, String name) {
        File[] all = folder == null ? null : folder.listFiles();
        if (all != null) for (File f : all) {
            // The name first: asking a slow stick about every file takes seconds.
            if (f.getName().equalsIgnoreCase(name) && f.isDirectory()) return f;
        }
        return null;
    }

    /** The files in one of the folders that end in one of these letters, in order of name. */
    static List<File> files(Context c, String folder, String... endings) {
        List<File> found = new ArrayList<File>();
        File in = child(find(c), folder);
        File[] all = in == null ? null : in.listFiles();
        if (all == null) return found;
        for (File f : all) {
            String n = f.getName().toLowerCase(Locale.US);
            if (n.startsWith(".")) continue;
            for (String e : endings) if (n.endsWith(e) && f.isFile()) found.add(f);
        }
        Collections.sort(found);
        return found;
    }
}
