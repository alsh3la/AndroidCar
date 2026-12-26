package app.btplus.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadataRetriever;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Finds cover pictures: inside a song's file, as a picture beside it, or, only if the person turned
 * that on, from Apple's public music search.
 */
final class Covers {
    private static final Set<String> BESIDE = new HashSet<String>(Arrays.asList(
            "cover.jpg", "cover.jpeg", "cover.png", "folder.jpg", "folder.jpeg", "folder.png",
            "front.jpg", "front.png", "album.jpg", "albumart.jpg", "albumartsmall.jpg"));
    private static final int LARGEST = 12 << 20, TIMEOUT_MS = 10000, MOST_SAVED = 500, SAVE_PAUSE_MS = 120;
    /** How long "Apple has none" holds, and how long to wait after a failure such as no internet. */
    private static final long NONE_MS = 24 * 3600000L, RETRY_MS = 20000;
    /** Apple's search covers one country at a time. The Arabic stores know songs that the first lacks. */
    private static final String[] STORES = {"US", "SA", "EG", "GB"};
    private static volatile String state;
    static final String SEARCH = "https://itunes.apple.com/search";
    /** The address of the search, which tests point at a local server. */
    private static String search = SEARCH;

    interface Listener {
        /** The cover, or null when there is none. Called on the main thread. */
        void onCover(Bitmap cover);
        /** False once the place that asked shows something else, to skip needless work. */
        boolean wanted();
    }

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static final Handler files = worker("covers"), web = worker("covers-web");
    private static final Bitmap NONE = Bitmap.createBitmap(1, 1, Bitmap.Config.RGB_565);
    private static final LruCache<String, Bitmap> memory = new LruCache<String, Bitmap>(
            (int) Math.min(24 << 20, Runtime.getRuntime().maxMemory() / 8)) {
        @Override
        protected int sizeOf(String key, Bitmap b) { return b.getByteCount(); }
    };

    /** Enough for the floating bar and the last few songs. */
    static final int IN_BACKGROUND = 3 << 20;

    private Covers() {}

    /** Gives memory back to the app in front. What is needed again is read from the unit's own copies. */
    static void trim(int bytes) { memory.trimToSize(bytes); }

    private static Handler worker(String name) {
        HandlerThread t = new HandlerThread(name, android.os.Process.THREAD_PRIORITY_BACKGROUND);
        t.start();
        return new Handler(t.getLooper());
    }

    /** What came of the last search online, for Setup. Null before the first. */
    static String state() { return state; }

    static boolean online(Context c) {
        return c.getSharedPreferences("songs", Context.MODE_PRIVATE).getBoolean("online", false);
    }

    static void setOnline(Context c, boolean on) {
        c.getSharedPreferences("songs", Context.MODE_PRIVATE).edit().putBoolean("online", on).apply();
    }

    /** The cover of a song file. Looks online last, if that is on. */
    static void ofFile(Context c, SongLibrary.Song s, int size, boolean mayGoOnline, Listener l) {
        find(c, s.file, s.title, s.artist, size, mayGoOnline, l);
    }

    /** The cover of a song that plays over Bluetooth, from the matching file or online. */
    static void ofPlaying(Context c, String title, String artist, int size, Listener l) {
        SongLibrary.Song s = SongLibrary.get(c).match(title, artist);
        if (s == null && BtLink.get().demo()) {
            l.onCover(DemoChannel.cover(title, size));
            return;
        }
        find(c, s == null ? null : s.file, title, artist, size, true, l);
    }

    private static void find(Context context, final File file, final String title, final String artist,
                             final int size, boolean mayGoOnline, final Listener l) {
        final Context c = context.getApplicationContext();
        final boolean goOnline = mayGoOnline && online(c) && title != null && artist != null;
        final String key = file == null ? null : size + "|" + file.getPath() + "|" + file.lastModified();
        Bitmap ready = key == null ? null : memory.get(key);
        if (ready != null && ready != NONE) {
            l.onCover(ready);
            return;
        }
        if (file == null || ready == NONE) {
            withoutFile(c, title, artist, size, goOnline, l);
            return;
        }
        files.post(new Runnable() {
            @Override
            public void run() {
                if (!l.wanted()) return;
                Bitmap b = null;
                try {
                    b = fromFile(c, file, size);
                } catch (Throwable unreadable) {
                    // A broken or huge picture: the record is shown instead.
                }
                memory.put(key, b == null ? NONE : b);
                final Bitmap cover = b;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!l.wanted()) return;
                        if (cover == null) withoutFile(c, title, artist, size, goOnline, l);
                        else l.onCover(cover);
                    }
                });
            }
        });
    }

    // ---- From the phone ------------------------------------------------------------------

    private static volatile int kept;

    /** Changes whenever the phone sent a cover. */
    static int kept() { return kept; }

    private static File keptFile(Context c, String title, String artist) {
        return new File(new File(c.getFilesDir(), "sent-covers"), id(title, artist));
    }

    private static String id(String title, String artist) {
        return Integer.toHexString(SongLibrary.plain(title).hashCode()) + Integer.toHexString(SongLibrary.plain(artist).hashCode());
    }

    /** Keeps a cover that the phone sent for one of its songs. False when it isn't a picture. */
    static synchronized boolean keep(Context c, String title, String artist, byte[] data) throws IOException {
        if (decode(data, 64) == null) return false;
        File f = keptFile(c, title, artist), dir = f.getParentFile();
        dir.mkdirs();
        File[] old = dir.listFiles();
        if (old != null && old.length >= MOST_SAVED) for (File o : old) o.delete();
        store(data, f);
        kept++;
        return true;
    }

    /** The lyrics that the phone sent for one of its songs. The file may not exist. */
    static File lyricsFile(Context c, String title, String artist) {
        return new File(new File(c.getFilesDir(), "sent-lyrics"), id(title, artist));
    }

    static synchronized void keepLyrics(Context c, String title, String artist, byte[] text) throws IOException {
        File f = lyricsFile(c, title, artist), dir = f.getParentFile();
        dir.mkdirs();
        File[] old = dir.listFiles();
        if (old != null && old.length >= MOST_SAVED) for (File o : old) o.delete();
        store(text, f);
    }

    private static void store(byte[] data, File f) throws IOException {
        File part = new File(f.getParentFile(), "part");
        FileOutputStream out = new FileOutputStream(part);
        try {
            out.write(data);
        } finally {
            out.close();
        }
        part.renameTo(f);
    }

    /** The cover that the phone sent, or else one from the web if that is on. */
    static void withoutFile(final Context c, final String title, final String artist, final int size,
                                    final boolean goOnline, final Listener l) {
        final File sent = title == null ? null : keptFile(c, title, artist);
        if (sent == null || !sent.isFile()) {
            if (goOnline) fromWeb(c, title, artist, size, l);
            else l.onCover(null);
            return;
        }
        files.post(new Runnable() {
            @Override
            public void run() {
                if (!l.wanted()) return;
                Bitmap b = null;
                try {
                    b = decode(read(new FileInputStream(sent)), size);
                } catch (Throwable unreadable) {
                    // The record is shown instead.
                }
                final Bitmap cover = b;
                main.post(new Runnable() {
                    @Override
                    public void run() { if (l.wanted()) l.onCover(cover); }
                });
            }
        });
    }

    /** Something that goes on as long as this holds. */
    interface Wish {
        boolean holds();
    }

    /** Saves the small covers of these songs little by little, behind any cover that a page waits for. */
    static void saveAll(final Context c, final List<SongLibrary.Song> songs, final Wish wish) {
        if (songs.isEmpty()) return;
        files.postDelayed(new Runnable() {
            private int at;

            @Override
            public void run() {
                if (!wish.holds()) return;
                try {
                    fromFile(c, songs.get(at).file, SongCache.SMALL);
                } catch (Throwable unreadable) {
                    // It shows the record.
                }
                if (++at < songs.size()) files.postDelayed(this, SAVE_PAUSE_MS);
                else UsbLog.add("covers saved: " + songs.size());
            }
        }, SAVE_PAUSE_MS);
    }

    private static Bitmap fromFile(Context c, File song, int size) throws IOException {
        byte[] saved = SongCache.cover(c, song, size);
        if (saved == null) {
            byte[] inside = inside(song);
            Bitmap b = inside == null || inside.length == 0 ? null : decode(inside, room(size));
            // A song that can't be opened now isn't noted as one without a cover.
            byte[] made = inside == null ? null : SongCache.keep(c, song, size, b);
            if (made != null) return decode(made, size);
            if (b != null) return b;
        } else if (saved.length > 0) {
            Bitmap b = decode(saved, size);
            if (b != null) return b;
        }
        File[] near = song.getParentFile().listFiles();
        if (near == null) return null;
        for (File f : near) {
            if (!BESIDE.contains(f.getName().toLowerCase(Locale.US)) || f.length() > LARGEST) continue;
            byte[] beside = SongCache.cover(c, f, size);
            Bitmap b = beside == null || beside.length == 0 ? null : decode(beside, size);
            if (b == null) {
                b = decode(read(new FileInputStream(f)), room(size));
                byte[] made = b == null ? null : SongCache.keep(c, f, size, b);
                if (made != null) b = decode(made, size);
            }
            if (b != null) return b;
        }
        return null;
    }

    /** What is saved must be good enough for every page of its kind. */
    private static int room(int size) { return size <= SongCache.SMALL ? SongCache.SMALL : Math.max(size, SongCache.LARGE); }

    /** The picture in a song, an empty array when it has none, or null when the song can't be read. */
    private static byte[] inside(File song) {
        if (Flac.is(song)) {
            try {
                Flac f = Flac.read(song, true);
                if (f != null && f.picture() != null) return f.picture();
            } catch (IOException damaged) {
                // Android may still read it.
            }
        }
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(song.getPath());
            byte[] b = r.getEmbeddedPicture();
            return b == null ? new byte[0] : b;
        } catch (RuntimeException unreadable) {
            return null;
        } finally {
            close(r);
        }
    }

    /** Whether a song has a cover, inside or beside it. Null when it can't be read. */
    static Boolean has(File song) {
        byte[] b = inside(song);
        if (b != null && b.length > 0) return true;
        File[] near = song.getParentFile().listFiles();
        if (near != null) for (File f : near) if (BESIDE.contains(f.getName().toLowerCase(Locale.US))) return true;
        return b == null ? null : Boolean.FALSE;
    }

    static void close(MediaMetadataRetriever r) {
        try {
            r.release();
        } catch (Exception ignored) {
            // Nothing is left to free.
        }
    }

    /** A picture at about the asked size, so that large covers don't fill the unit's memory. */
    private static Bitmap decode(byte[] data, int size) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, o);
        int smaller = Math.min(o.outWidth, o.outHeight);
        if (smaller <= 0) return null;
        o.inSampleSize = 1;
        while (smaller / (o.inSampleSize * 2) >= size) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        return BitmapFactory.decodeByteArray(data, 0, data.length, o);
    }

    // ---- Online --------------------------------------------------------------------------

    private static void fromWeb(final Context c, final String title, final String artist, final int size, final Listener l) {
        web.post(new Runnable() {
            @Override
            public void run() {
                if (!l.wanted()) return;
                Bitmap b = null;
                try {
                    byte[] data = saved(c, title, artist);
                    if (data.length > 0) b = decode(data, size);
                    state = b == null ? "Apple has no cover for this song." : "found a cover.";
                } catch (Throwable e) {
                    // Often the unit isn't online yet, so it is tried again while the song lasts.
                    state = e instanceof javax.net.ssl.SSLException ? "no safe connection. Check the unit's date and time."
                            : "no internet connection.";
                    final Runnable again = this;
                    main.postDelayed(new Runnable() {
                        @Override
                        public void run() { if (l.wanted() && online(c)) web.post(again); }
                    }, RETRY_MS);
                    UsbLog.add("online cover failed: " + e.getClass().getSimpleName());
                }
                final Bitmap cover = b;
                main.post(new Runnable() {
                    @Override
                    public void run() { if (l.wanted()) l.onCover(cover); }
                });
            }
        });
    }

    /** The picture's bytes, kept on the unit after the first time. Empty when Apple has none. */
    private static byte[] saved(Context c, String title, String artist) throws Exception {
        File dir = new File(c.getCacheDir(), "covers");
        File f = new File(dir, id(title, artist));
        long age = System.currentTimeMillis() - f.lastModified();
        if (f.isFile() && (f.length() > 0 || age >= 0 && age < NONE_MS)) return read(new FileInputStream(f));
        byte[] data = new byte[0];
        String address = null;
        for (String store : STORES) if (address == null) address = search(title, artist, store);
        if (address != null) data = download(address);
        dir.mkdirs();
        File[] old = dir.listFiles();
        if (old != null && old.length >= MOST_SAVED) for (File o : old) o.delete();
        store(data, f);
        UsbLog.add("online cover: " + (data.length > 0 ? "found" : "none"));
        return data;
    }

    private static String search(String title, String artist, String store) throws Exception {
        String words = URLEncoder.encode(artist + " " + title, "UTF-8");
        JSONArray all = new JSONObject(new String(download(search + "?media=music&entity=song&limit=25&country=" + store + "&term=" + words), "UTF-8"))
                .getJSONArray("results");
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.getJSONObject(i);
            String art = o.optString("artworkUrl100");
            // A wrong cover is worse than none, so both names must fit.
            if (!art.isEmpty() && SongLibrary.same(title, artist, o.optString("trackName"), o.optString("artistName"))) {
                return art.replace("100x100", "600x600");
            }
        }
        return null;
    }

    private static byte[] download(String address) throws IOException {
        if (!address.startsWith("https://") && search.equals(SEARCH)) throw new IOException("not a safe address");
        HttpURLConnection h = (HttpURLConnection) new URL(address).openConnection();
        h.setConnectTimeout(TIMEOUT_MS);
        h.setReadTimeout(TIMEOUT_MS);
        try {
            if (h.getResponseCode() != 200) throw new IOException("the server said " + h.getResponseCode());
            return read(h.getInputStream());
        } finally {
            h.disconnect();
        }
    }

    static byte[] read(InputStream in) throws IOException {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) {
                out.write(b, 0, n);
                if (out.size() > LARGEST) throw new IOException("too big");
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }
}
