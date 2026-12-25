package app.btplus.car;

import android.content.Context;
import android.content.Intent;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The videos on the USB stick and in this unit, to watch one of them. */
final class Videos {
    private static final String[] ENDINGS = {".mp4", ".m4v", ".mkv", ".webm", ".3gp", ".mov"};
    private static final int DEEPEST = 5, MOST = 500;

    /** The video that was chosen on the phone and not yet begun here. */
    private static File asked;

    private Videos() {}

    static boolean isVideo(String name) {
        String n = name.toLowerCase(Locale.US);
        if (n.startsWith(".")) return false;
        for (String e : ENDINGS) if (n.endsWith(e)) return true;
        return false;
    }

    /** All videos, in order of name. It reads the whole stick, so not on the main thread. */
    static List<File> all(Context c) {
        List<File> found = new ArrayList<File>();
        for (File dir : CarServer.movieFolders(c)) add(dir, 0, found);
        for (File dir : CarServer.videoFolders(c)) add(dir, 0, found);
        for (File drive : SongLibrary.drives(c)) add(drive, DEEPEST, found);
        Collections.sort(found, new Comparator<File>() {
            @Override
            public int compare(File a, File b) { return a.getName().compareToIgnoreCase(b.getName()); }
        });
        return found;
    }

    private static void add(File dir, int deeper, List<File> found) {
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (found.size() >= MOST) return;
            if (f.isDirectory()) {
                if (deeper > 0 && !f.getName().startsWith(".") && !f.getName().equals("Android")) add(f, deeper - 1, found);
            } else if (isVideo(f.getName()) && !found.contains(f)) {
                found.add(f);
            }
        }
    }

    /** Stands for a video in the requests of the phone, which never sends a path. */
    static String id(File f) { return Integer.toHexString(f.getPath().hashCode()) + "-" + Long.toHexString(f.length()); }

    static File byId(Context c, String id) {
        for (File f : all(c)) if (id(f).equals(id)) return f;
        return null;
    }

    /** Only what the phone sent can be deleted. The other files on the stick aren't this app's. */
    static boolean mayDelete(Context c, File f) {
        for (File dir : CarServer.movieFolders(c)) if (dir.equals(f.getParentFile())) return true;
        return false;
    }

    static String title(File f) {
        int dot = f.getName().lastIndexOf('.');
        return dot > 0 ? f.getName().substring(0, dot) : f.getName();
    }

    static String size(File f) {
        long mb = Math.max(1, f.length() >> 20);
        return mb < 1024 ? mb + " MB" : String.format(Locale.US, "%.1f GB", mb / 1024f);
    }

    /** Shows a video that was chosen on the phone. The main screen begins it as soon as it is in front. */
    static void ask(Context c, File f) {
        synchronized (Videos.class) { asked = f; }
        c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    static synchronized File takeAsked() {
        File f = asked;
        asked = null;
        return f;
    }
}
