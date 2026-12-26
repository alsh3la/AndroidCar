package app.btplus.car;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.media.MediaMetadataRetriever;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.text.Collator;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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

        /** The names as plain() gives them. Making them is slow, and every song is compared to find one. */
        Plain plain() {
            Plain p = plain;
            if (p == null || p.from != title || p.by != artist) plain = p = new Plain(title, artist);
            return p;
        }

        private volatile Plain plain;

        void name(String title, String artist, String album) {
            this.title = title;
            this.artist = artist;
            this.album = album;
            words = null;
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

    private static final class Plain {
        final String from, by, title, artist, key;

        Plain(String from, String by) {
            this.from = from;
            this.by = by;
            title = SongLibrary.plain(from);
            artist = SongLibrary.plain(by);
            key = letters(from) + "|" + (by == null ? "" : letters(by));
        }
    }

    /** Songs in the order that the list was made in. */
    static final class Playlist {
        final String name;
        final List<Song> songs = new ArrayList<Song>();
        File file;
        /** How many songs of the list weren't found. */
        int lost;

        Playlist(String name) { this.name = name; }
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
    private List<Playlist> playlists = new ArrayList<Playlist>();
    /** The songs that a list called Favorites on the stick names. */
    private Set<Song> listed = new HashSet<Song>();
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
        IntentFilter drives = new IntentFilter(Intent.ACTION_MEDIA_MOUNTED);
        drives.addAction(Intent.ACTION_MEDIA_UNMOUNTED);
        drives.addDataScheme("file");
        c.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent i) {
                SongCache.drivesChanged();
                look();
            }
        }, drives);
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
        // Picked while a prepared stick was in: the person prefers this folder to the stick.
        context.getSharedPreferences("songs", Context.MODE_PRIVATE).edit().putString("folder", f.getPath())
                .putBoolean("overStick", Stick.find(context) != null).apply();
        songs = new ArrayList<Song>();
        read();
    }

    private boolean looking;

    /** Finds the folder to use, then reads it. On the worker, because a stick can be slow to answer. */
    private void look() {
        final int id = ++scan;
        looking = true;
        worker.post(new Runnable() {
            @Override
            public void run() {
                final File now = choose();
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        // Another folder was picked, or a drive came or went meanwhile.
                        if (id != scan) return;
                        looking = false;
                        if (now != null && !now.equals(folder)) {
                            folder = now;
                            found = false;
                            songs = new ArrayList<Song>();
                            playlists = new ArrayList<Playlist>();
                        }
                        read();
                    }
                });
            }
        });
    }

    /** Uses the songs of a prepared stick by itself, unless the person picked another folder. */
    private File choose() {
        SharedPreferences p = context.getSharedPreferences("songs", Context.MODE_PRIVATE);
        String saved = p.getString("folder", null);
        File picked = saved == null ? null : new File(saved), stick = Stick.find(context), now = picked;
        if (stick != null && (picked == null || !p.getBoolean("overStick", false) || !picked.isDirectory())) {
            File music = Stick.child(stick, Stick.MUSIC);
            now = music == null ? stick : music;
        }
        if (now == null) {
            // Songs from the phone are enough to start with.
            for (File f : CarServer.folders(context)) if (now == null && hasSongs(f)) now = f;
        }
        return now;
    }

    private static boolean hasSongs(File dir) {
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) if (isSong(f)) return true;
        return false;
    }

    /** New songs came from the phone. */
    void received() {
        if (folder == null) look();
        else read();
    }

    /** A cover came from the phone. */
    void coversChanged() { changed(); }

    /** Reads the folder, unless that was done or is going on. */
    void load() {
        if (!looking && !scanning && (!found || songs.isEmpty())) look();
    }

    void read() {
        if (folder == null) return;
        final File from = folder;
        final int id = ++scan;
        looking = false;
        scanning = true;
        changed();
        worker.post(new Runnable() {
            @Override
            public void run() {
                List<File> lists = Stick.files(context, Stick.PLAYLISTS, ".m3u8", ".m3u");
                List<Song> all = new ArrayList<Song>();
                boolean there = from.isDirectory() && from.listFiles() != null;
                if (there) collect(from, 0, all, lists, id);
                // They are in "Android", which collect() passes over, so no song counts twice.
                for (File f : CarServer.folders(context)) if (!f.equals(from)) collect(f, 0, all, lists, id);
                there |= !all.isEmpty();
                // Only songs that are new or changed since the last time are opened.
                SongCache.Names names = new SongCache.Names(context, from);
                List<Song> unknown = new ArrayList<Song>();
                for (Song s : all) if (!names.fill(s)) unknown.add(s);
                sort(all);
                List<Playlist> made = readLists(lists, all);
                publish(id, all, made, there, unknown.isEmpty());
                // Names come first, because reading the tags of a big folder takes a while.
                for (Song s : unknown) {
                    if (id != scan) return;
                    if (readTags(s)) names.add(s);
                }
                List<Song> sorted = new ArrayList<Song>(all);
                sort(sorted);
                if (!unknown.isEmpty()) publish(id, sorted, made, true, true);
                UsbLog.add("songs folder: " + (there ? all.size() + " songs, " + made.size() + " playlists, " + unknown.size() + " read" : "not found"));
                if (all.isEmpty() || id != scan) return;
                names.done();
                Covers.saveAll(context, SongCache.missing(context, all), new Covers.Wish() {
                    @Override
                    public boolean holds() { return id == scan; }
                });
            }
        });
    }

    private void publish(final int id, final List<Song> all, final List<Playlist> made, final boolean there, final boolean done) {
        // Here and not at the first search, which is on the main thread.
        for (Song s : all) s.plain();
        main.post(new Runnable() {
            @Override
            public void run() {
                if (id != scan) return;
                songs = all;
                playlists = new ArrayList<Playlist>();
                listed = new HashSet<Song>();
                for (Playlist l : made) {
                    // One list for the stars, whether they were given here or on the computer.
                    if (Playlists.isFavorites(l.name)) listed.addAll(l.songs);
                    else playlists.add(l);
                }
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

    private void collect(File dir, int depth, List<Song> into, List<File> lists, int id) {
        File[] files = dir.listFiles();
        if (files == null || id != scan) return;
        for (File f : files) {
            if (into.size() >= MOST) return;
            if (f.getName().startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth < DEEPEST && !"Android".equals(f.getName())) collect(f, depth + 1, into, lists, id);
            } else if (isSong(f)) {
                into.add(new Song(f));
            } else if (f.getName().toLowerCase(Locale.US).matches(".*\\.m3u8?") && !lists.contains(f)) {
                lists.add(f);
            }
        }
    }

    // ---- Playlists and favorites ---------------------------------------------------------

    List<Playlist> playlists() { return playlists; }

    private static List<Playlist> readLists(List<File> files, List<Song> all) {
        Map<String, List<Song>> byName = new HashMap<String, List<Song>>();
        for (Song s : all) {
            String name = fileName(s.file.getPath());
            List<Song> same = byName.get(name);
            if (same == null) byName.put(name, same = new ArrayList<Song>());
            same.add(s);
        }
        List<Playlist> made = new ArrayList<Playlist>();
        for (File f : files) {
            try {
                String name = f.getName().substring(0, f.getName().lastIndexOf('.'));
                byte[] b = Lyrics.readAll(f);
                Playlist l = readList(name, Lyrics.plainText(b, false), byName);
                // An old list in Arabic may use Windows' own letters.
                Playlist arabic = readList(name, Lyrics.plainText(b, true), byName);
                if (arabic.songs.size() > l.songs.size()) l = arabic;
                l.file = f;
                if (!l.songs.isEmpty()) made.add(l);
            } catch (IOException gone) {
                // The stick was pulled out.
            }
        }
        final Collator order = Collator.getInstance();
        Collections.sort(made, new Comparator<Playlist>() {
            @Override
            public int compare(Playlist a, Playlist b) { return order.compare(a.name, b.name); }
        });
        return made;
    }

    /**
     * Finds the songs by the end of their path, because a list made on a computer has drive
     * letters and folders that this unit doesn't know.
     */
    private static Playlist readList(String name, String text, Map<String, List<Song>> byName) {
        Playlist l = new Playlist(name);
        for (String line : text.split("[\r\n]+")) {
            String path = line.trim().replace('\\', '/');
            if (path.startsWith("#PLAYLIST:") && path.length() > 10) {
                Playlist named = new Playlist(path.substring(10).trim());
                named.songs.addAll(l.songs);
                named.lost = l.lost;
                l = named;
            }
            if (path.isEmpty() || path.startsWith("#")) continue;
            List<Song> same = byName.get(fileName(path));
            Song best = null;
            int most = 0;
            if (same != null) {
                for (Song s : same) {
                    int n = sameEnd(path, s.file.getPath());
                    if (n > most) {
                        most = n;
                        best = s;
                    }
                }
            }
            if (best != null) l.songs.add(best);
            else l.lost++;
        }
        return l;
    }

    private static String fileName(String path) {
        return Normalizer.normalize(path.substring(path.lastIndexOf('/') + 1), Normalizer.Form.NFC).toLowerCase(Locale.ROOT);
    }

    /** How many parts at the end of two paths are the same. */
    private static int sameEnd(String a, String b) {
        String[] x = a.split("/"), y = b.split("/");
        int n = 0;
        while (n < x.length && n < y.length && fileName(x[x.length - 1 - n]).equals(fileName(y[y.length - 1 - n]))) n++;
        return n;
    }

    private static String key(Song s) { return s.plain().key; }

    /** The songs starred here, and those that lost the star they had from the stick. */
    private Set<String> stars(boolean given) {
        return new HashSet<String>(context.getSharedPreferences("songs", Context.MODE_PRIVATE)
                .getStringSet(given ? "stars" : "unstarred", new HashSet<String>()));
    }

    List<Song> favorites() {
        Set<String> given = stars(true), taken = stars(false);
        List<Song> l = new ArrayList<Song>();
        for (Song s : songs) if (given.contains(key(s)) || listed.contains(s) && !taken.contains(key(s))) l.add(s);
        return l;
    }

    boolean isFavorite(Song s) {
        SharedPreferences p = context.getSharedPreferences("songs", Context.MODE_PRIVATE);
        Set<String> none = Collections.<String>emptySet();
        return p.getStringSet("stars", none).contains(key(s))
                || listed.contains(s) && !p.getStringSet("unstarred", none).contains(key(s));
    }

    void setFavorite(Song s, boolean on) {
        Set<String> given = stars(true), taken = stars(false);
        if (on) given.add(key(s));
        else given.remove(key(s));
        if (on || !listed.contains(s)) taken.remove(key(s));
        else taken.add(key(s));
        context.getSharedPreferences("songs", Context.MODE_PRIVATE).edit()
                .putStringSet("stars", given).putStringSet("unstarred", taken).apply();
        changed();
    }

    static boolean isSong(File f) {
        String n = f.getName();
        return !n.startsWith(".") && TYPES.contains(n.substring(n.lastIndexOf('.') + 1).toLowerCase(Locale.US));
    }

    /** False when the file can't be read, which may only be so now. */
    private static boolean readTags(Song s) {
        if (Flac.is(s.file)) {
            try {
                Flac f = Flac.read(s.file, false);
                if (f != null && f.name("TITLE") != null) {
                    s.title = f.name("TITLE");
                    if (f.name("ARTIST") != null) s.artist = f.name("ARTIST");
                    s.album = f.name("ALBUM");
                    s.words = null;
                    return true;
                }
            } catch (IOException damaged) {
                // Android may still read it.
            }
        }
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(s.file.getPath());
            String title = clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE));
            String artist = clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST));
            if (title != null) s.title = title;
            if (artist != null) s.artist = artist;
            s.album = clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM));
            s.words = null;
            return true;
        } catch (RuntimeException unreadable) {
            // The file name stands in.
            return false;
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
        // The pages ask with every message from the phone, mostly about the same song.
        if (matchIn != songs || matchVersion != version || !equal(title, matchTitle) || !equal(artist, matchArtist)) {
            matchIn = songs;
            matchVersion = version;
            matchTitle = title;
            matchArtist = artist;
            match = search(new Plain(title, artist));
        }
        return match;
    }

    private List<Song> matchIn;
    private int matchVersion;
    private String matchTitle, matchArtist;
    private Song match;

    private static boolean equal(String a, String b) { return a == null ? b == null : a.equals(b); }

    private Song search(Plain wanted) {
        for (Song s : songs) if (same(wanted, s.plain())) return s;
        return null;
    }

    static boolean same(String title, String artist, String otherTitle, String otherArtist) {
        return same(new Plain(title, artist), new Plain(otherTitle, otherArtist));
    }

    private static boolean same(Plain a, Plain b) {
        return !a.title.isEmpty() && a.title.equals(b.title)
                && (a.artist.isEmpty() || b.artist.isEmpty() || a.artist.contains(b.artist) || b.artist.contains(a.artist));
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
