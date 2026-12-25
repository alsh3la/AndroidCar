package app.btplus.car;

import android.content.Context;
import android.media.MediaMetadataRetriever;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import java.io.File;
import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** The songs in the folder that the person picked. Used on the main thread; reads on a worker. */
final class SongLibrary {
    private static final Set<String> TYPES = new HashSet<String>(Arrays.asList(
            "mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma"));
    private static final int DEEPEST = 6, MOST = 5000;

    static final class Song {
        final File file;
        String title, artist, album;
        private String words;

        /** For the search field: every name of the song as plain letters. */
        String words() {
            if (words == null) words = letters(title + " " + artist + " " + album);
            return words;
        }

        Song(File file) {
            this.file = file;
            String name = file.getName();
            int dot = name.lastIndexOf('.');
            if (dot > 0) name = name.substring(0, dot);
            int dash = name.indexOf(" - ");
            title = dash > 0 ? name.substring(dash + 3).trim() : name;
            artist = dash > 0 ? name.substring(0, dash).trim() : null;
        }
    }

    interface Listener {
        void onSongsChanged();
    }

    private static SongLibrary instance;

    static SongLibrary get(Context c) {
        if (instance == null) instance = new SongLibrary(c.getApplicationContext());
        return instance;
    }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Handler worker;
    private final List<Listener> listeners = new ArrayList<Listener>();
    private List<Song> songs = new ArrayList<Song>();
    private File folder;
    private boolean scanning, found;
    /** Counts scans, so that a scan of an earlier folder is dropped. */
    private volatile int scan;
    private int version;

    private SongLibrary(Context c) {
        context = c;
        HandlerThread t = new HandlerThread("songs", android.os.Process.THREAD_PRIORITY_BACKGROUND);
        t.start();
        worker = new Handler(t.getLooper());
        String saved = c.getSharedPreferences("songs", Context.MODE_PRIVATE).getString("folder", null);
        folder = saved == null ? null : new File(saved);
    }

    void add(Listener l) { if (!listeners.contains(l)) listeners.add(l); }
    void remove(Listener l) { listeners.remove(l); }

    File folder() { return folder; }
    List<Song> songs() { return songs; }
    boolean scanning() { return scanning; }
    /** False when the folder can't be read, for example because its USB stick is out. */
    boolean found() { return found; }
    int version() { return version; }

    void setFolder(File f) {
        folder = f;
        context.getSharedPreferences("songs", Context.MODE_PRIVATE).edit().putString("folder", f.getPath()).apply();
        songs = new ArrayList<Song>();
        read();
    }

    /** Reads the folder, unless that was done or is going on. */
    void load() {
        if (folder != null && !scanning && (!found || songs.isEmpty())) read();
    }

    void read() {
        if (folder == null) return;
        final File from = folder;
        final int id = ++scan;
        scanning = true;
        changed();
        worker.post(new Runnable() {
            @Override
            public void run() {
                List<Song> all = new ArrayList<Song>();
                boolean there = from.isDirectory() && from.listFiles() != null;
                if (there) collect(from, 0, all, id);
                sort(all);
                publish(id, all, there, all.isEmpty());
                // Names come first, because reading the tags of a big folder takes a while.
                for (Song s : all) {
                    if (id != scan) return;
                    readTags(s);
                }
                List<Song> sorted = new ArrayList<Song>(all);
                sort(sorted);
                if (!all.isEmpty()) publish(id, sorted, true, true);
                UsbLog.add("songs folder: " + (there ? all.size() + " songs" : "not found"));
            }
        });
    }

    private void publish(final int id, final List<Song> all, final boolean there, final boolean done) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (id != scan) return;
                songs = all;
                found = there;
                scanning = !done;
                changed();
            }
        });
    }

    private void changed() {
        version++;
        for (Listener l : new ArrayList<Listener>(listeners)) l.onSongsChanged();
    }

    private void collect(File dir, int depth, List<Song> into, int id) {
        File[] files = dir.listFiles();
        if (files == null || id != scan) return;
        for (File f : files) {
            if (into.size() >= MOST) return;
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth < DEEPEST && !"Android".equals(f.getName())) collect(f, depth + 1, into, id);
            } else if (isSong(f)) {
                into.add(new Song(f));
            }
        }
    }

    static boolean isSong(File f) {
        String n = f.getName();
        return !n.startsWith(".") && TYPES.contains(n.substring(n.lastIndexOf('.') + 1).toLowerCase(Locale.US));
    }

    private static void readTags(Song s) {
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(s.file.getPath());
            String title = clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE));
            String artist = clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST));
            if (title != null) s.title = title;
            if (artist != null) s.artist = artist;
            s.album = clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM));
            s.words = null;
        } catch (RuntimeException unreadable) {
            // The file name stands in.
        } finally {
            Covers.close(r);
        }
    }

    private static String clean(String s) { return s == null || s.trim().isEmpty() ? null : s.trim(); }

    private static void sort(List<Song> all) {
        final Collator order = Collator.getInstance();
        Collections.sort(all, new Comparator<Song>() {
            @Override
            public int compare(Song a, Song b) {
                int c = order.compare(a.title, b.title);
                return c != 0 ? c : a.file.compareTo(b.file);
            }
        });
    }

    /** The file of a song that plays over Bluetooth, or null. */
    Song match(String title, String artist) {
        for (Song s : songs) if (same(title, artist, s.title, s.artist)) return s;
        return null;
    }

    static boolean same(String title, String artist, String otherTitle, String otherArtist) {
        String t = plain(title);
        if (t.isEmpty() || !t.equals(plain(otherTitle))) return false;
        String a = plain(artist), b = plain(otherArtist);
        return a.isEmpty() || b.isEmpty() || a.contains(b) || b.contains(a);
    }

    /** A name without case, accents, punctuation and additions such as "(Live)" or "feat.". */
    static String plain(String s) {
        if (s == null) return "";
        String whole = letters(s);
        String cut = letters(s.replaceAll("\\([^)]*\\)|\\[[^\\]]*\\]", " ").replaceAll("(?i)\\b(feat|ft)\\b.*", " "));
        return cut.isEmpty() ? whole : cut;
    }

    static String letters(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFKD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT)
                .replace('\u0649', '\u064A').replace('\u0629', '\u0647').replace("\u0640", "")
                .replaceAll("[^\\p{L}\\p{N}]", "");
    }

    /** The unit's own storage and every drive that an app may read. */
    static List<File> drives(Context c) {
        List<File> all = new ArrayList<File>();
        addDrive(all, Environment.getExternalStorageDirectory());
        for (File f : c.getExternalFilesDirs(null)) {
            int cut = f == null ? -1 : f.getPath().indexOf("/Android/data/");
            if (cut > 0) addDrive(all, new File(f.getPath().substring(0, cut)));
        }
        File[] mounted = new File("/storage").listFiles();
        if (mounted != null) {
            for (File f : mounted) {
                if (!"emulated".equals(f.getName()) && !"self".equals(f.getName())) addDrive(all, f);
            }
        }
        return all;
    }

    private static void addDrive(List<File> all, File f) {
        if (f != null && !all.contains(f) && f.listFiles() != null) all.add(f);
    }

    static String driveName(File f) {
        return f.equals(Environment.getExternalStorageDirectory()) ? Words.of("This unit") : "USB: " + f.getName();
    }
}
