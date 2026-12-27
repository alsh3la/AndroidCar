package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.net.URLConnection;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Idle videos, wallpapers, icon packs and apps from a list in the project's repository, which its
 * owner edits. The list is only read when the page is open, and nothing is downloaded or changed
 * before the person says yes to it. The file presets/README.md in the repository describes the list.
 */
final class Presets {
    static final String IDLE = "idle", WALLPAPER = "wallpaper", ICONS = "icons", APP = "app";
    static final String APK = "preset.apk";
    private static final String FILE = "presets.json";
    private static final long LARGEST_VIDEO = 600L << 20, LARGEST_APP = 300L << 20, LARGEST_PICTURE = 15L << 20, KEEP_FREE = 50L << 20;
    private static String address = "https://raw.githubusercontent.com/alsh3la/AndroidCar/main/presets/" + FILE;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Presets() {}

    /** Something to tell the person, in the English words that Words knows. */
    static final class Problem extends IOException {
        Problem(String words) { super(words); }
    }

    static final class Item {
        final String id, type, name, about, preview, url, sha256;

        private Item(String id, String type, String name, String about, String preview, String url, String sha256) {
            this.id = id;
            this.type = type;
            this.name = name;
            this.about = about;
            this.preview = preview;
            this.url = url;
            this.sha256 = sha256;
        }

        String host() {
            try {
                return new java.net.URL(url).getHost();
            } catch (java.net.MalformedURLException checkedBefore) {
                return "";
            }
        }
    }

    // ---- The list --------------------------------------------------------------------------

    /** Blocking. The list as it was last read, for a start without internet. */
    static List<Item> saved(Context c) {
        try {
            return read(new String(Lyrics.readAll(new File(c.getFilesDir(), FILE)), "UTF-8"));
        } catch (Exception notReadYet) {
            return new ArrayList<Item>();
        }
    }

    /** Blocking. */
    static List<Item> fetch(Context c) throws IOException {
        String text = Updater.fetchText(address);
        List<Item> all;
        try {
            all = read(text);
        } catch (JSONException wrong) {
            throw new Problem("The list on GitHub has a mistake in it.");
        }
        File f = new File(c.getFilesDir(), FILE), part = new File(c.getFilesDir(), FILE + ".part");
        FileOutputStream out = new FileOutputStream(part);
        try {
            out.write(text.getBytes("UTF-8"));
        } finally {
            out.close();
        }
        if (!part.renameTo(f)) throw new IOException("couldn't save the list");
        return all;
    }

    /** One wrong item doesn't hide the others. */
    static List<Item> read(String text) throws JSONException {
        JSONArray items = new JSONObject(text).getJSONArray("items");
        List<Item> all = new ArrayList<Item>();
        Set<String> ids = new HashSet<String>();
        for (int i = 0; i < items.length(); i++) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            String id = o.optString("id"), type = o.optString("type"), url = o.optString("url").trim(), preview = o.optString("preview").trim();
            if (!id.matches("[A-Za-z0-9_-]{1,40}") || !safe(url) || ids.contains(id)) continue;
            if (!type.equals(IDLE) && !type.equals(WALLPAPER) && !type.equals(ICONS) && !type.equals(APP)) continue;
            ids.add(id);
            // A wallpaper is its own preview when the list has none.
            if (!safe(preview)) preview = type.equals(WALLPAPER) ? url : "";
            all.add(new Item(id, type, o.optString("name", id), o.optString("about"), preview, url, o.optString("sha256").toLowerCase(Locale.US)));
        }
        return all;
    }

    /** Nobody on the way can change what comes over https. Tests use a server on this device. */
    private static boolean safe(String url) { return url.startsWith("https://") || url.startsWith("http://127.0.0.1:") && address.startsWith("http://127.0.0.1:"); }

    // ---- What is on this unit ----------------------------------------------------------------

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("presets", Context.MODE_PRIVATE); }

    private static String videoName(Item i) { return "Preset " + i.id + ".mp4"; }

    /** Blocking. The items that are in use here. */
    static Set<String> here(Context c, List<Item> all) {
        Set<String> here = new HashSet<String>();
        for (Item i : all) {
            boolean on = false;
            if (i.type.equals(IDLE)) {
                for (File dir : CarServer.videoFolders(c)) on |= new File(dir, videoName(i)).isFile();
            } else if (i.type.equals(WALLPAPER)) {
                on = Theme.hasWallpaper(c) && Theme.wallpaperFile(c).lastModified() == prefs(c).getLong("wallpaperAt", -1) && i.id.equals(prefs(c).getString("wallpaper", ""));
            } else if (i.type.equals(ICONS)) {
                on = IconPack.on(c) && i.id.equals(prefs(c).getString("icons", ""));
            } else {
                String app = prefs(c).getString("app " + i.id, "");
                try {
                    on = !app.isEmpty() && c.getPackageManager().getPackageInfo(app, 0) != null;
                } catch (android.content.pm.PackageManager.NameNotFoundException notInstalled) {
                    // Then it can be installed.
                }
            }
            if (on) here.add(i.id);
        }
        return here;
    }

    /** Blocking. Bytes, or -1 when the server doesn't say. */
    static long size(Item i) {
        try {
            java.net.HttpURLConnection h = (java.net.HttpURLConnection) Updater.open(i.url, "HEAD", 10000);
            try {
                return Long.parseLong(h.getHeaderField("Content-Length"));
            } finally {
                h.disconnect();
            }
        } catch (Exception unknown) {
            return -1;
        }
    }

    // ---- Downloading and using -----------------------------------------------------------------

    interface Listener {
        /** On the main thread, when something here changed. */
        void onPresets(boolean done);
    }

    /** The page that is open, or null. */
    static Listener listener;
    /** The item that comes now, or null. One at a time, and it goes on when the page closes. */
    static Item working;
    static int percent;
    static String said = "";
    private static volatile boolean stop;

    static void cancel() { stop = true; }

    /** Only after the person confirmed it. On the main thread. */
    static void start(Context context, final Item i) {
        if (working != null) return;
        final Context c = context.getApplicationContext();
        working = i;
        percent = -1;
        said = "";
        stop = false;
        tell(false);
        new Thread("preset") {
            @Override
            public void run() {
                String words;
                try {
                    words = use(c, i);
                    UsbLog.add("preset " + i.type + ": done");
                } catch (Problem p) {
                    words = Words.of(p.getMessage());
                    UsbLog.add("preset " + i.type + ": " + p.getMessage());
                } catch (Exception e) {
                    words = stop ? Words.of("Stopped. Nothing changed.") : why(e, i);
                    UsbLog.add("preset " + i.type + (stop ? ": stopped" : " failed: " + e.getClass().getSimpleName()
                            + (e instanceof Updater.Refused ? " " + ((Updater.Refused) e).code : "")
                            + (e.getCause() != null ? ", " + e.getCause().getClass().getSimpleName() : "")
                            + (e.getClass() == IOException.class ? ", " + e.getMessage() : "") + ", " + i.host()));
                }
                end(words);
            }
        }.start();
    }

    /** What the person can do about it. */
    private static String why(Exception e, Item i) {
        if (e instanceof Updater.Refused) return Words.of("Nothing changed. The link doesn't work: the site answered ") + ((Updater.Refused) e).code + ".";
        if (e instanceof javax.net.ssl.SSLException) return Words.of("Nothing changed. No secure connection to this site. Check the unit's date and time: ") + i.host();
        if (e instanceof java.net.UnknownHostException || e instanceof java.net.SocketException || e instanceof java.net.SocketTimeoutException) {
            return Words.of("Nothing changed. The internet connection to this site failed: ") + i.host();
        }
        return Words.of("The download failed. Nothing changed.");
    }

    static void remove(Context context, final Item i) {
        if (working != null) return;
        final Context c = context.getApplicationContext();
        working = i;
        percent = -1;
        new Thread("preset") {
            @Override
            public void run() {
                if (i.type.equals(IDLE)) {
                    for (File dir : CarServer.videoFolders(c)) new File(dir, videoName(i)).delete();
                } else if (i.type.equals(WALLPAPER)) {
                    Theme.wallpaperFile(c).delete();
                    wallpaperChanged(c);
                } else if (i.type.equals(ICONS)) {
                    IconPack.remove(c);
                }
                end(Words.of("Removed."));
            }
        }.start();
    }

    private static void end(final String words) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                working = null;
                said = words;
                tell(true);
            }
        });
    }

    private static void tell(boolean done) { if (listener != null) listener.onPresets(done); }

    private static void wallpaperChanged(final Context c) {
        MAIN.post(new Runnable() {
            @Override
            public void run() { Theme.wallpaperChanged(c); }
        });
    }

    private static String use(Context c, Item i) throws Exception {
        if (i.type.equals(IDLE)) {
            File f = new File(room(c, Math.max(0, size(i))), videoName(i));
            download(i, f, LARGEST_VIDEO, "ftyp", 4);
            Set<String> out = IdleScreen.leftOut(c);
            if (out.remove(f.getName())) IdleScreen.leaveOut(c, out);
            if (IdleScreen.setting(c, IdleScreen.WAIT) == 0) IdleScreen.change(c, IdleScreen.WAIT, IdleScreen.MINUTES);
            return Words.of("Added to the idle videos.");
        }
        File f = new File(c.getFilesDir(), i.type.equals(APP) ? APK : "preset.file");
        try {
            if (i.type.equals(WALLPAPER)) {
                download(i, f, LARGEST_PICTURE, null, 0);
                if (!Theme.keepWallpaper(c, f)) throw new Problem("The link doesn't lead to a picture.");
                prefs(c).edit().putString("wallpaper", i.id).putLong("wallpaperAt", Theme.wallpaperFile(c).lastModified()).apply();
                wallpaperChanged(c);
                return Words.of("The new wallpaper is on.");
            }
            download(i, f, i.type.equals(APP) ? LARGEST_APP : IconPack.LARGEST, "PK", 0);
            if (i.type.equals(ICONS)) {
                int icons = IconPack.use(c, f);
                prefs(c).edit().putString("icons", i.id).apply();
                return Words.of("New icons: ") + icons;
            }
        } finally {
            if (!i.type.equals(APP)) f.delete();
        }
        PackageInfo p = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
        if (p == null || c.getPackageName().equals(p.packageName)) {
            f.delete();
            throw new Problem(p == null ? "The link doesn't lead to an app." : "Bluetooth+ is updated in Setup > App.");
        }
        prefs(c).edit().putString("app " + i.id, p.packageName).apply();
        Updater.install(c, f);
        return Words.of("Follow Android's installer to finish. If it asks, allow installs from Bluetooth+.");
    }

    /** The USB stick comes last in the list and goes first here, because it has the most room. */
    private static File room(Context c, long size) throws IOException {
        File[] all = CarServer.videoFolders(c);
        for (int k = all.length - 1; k >= 0; k--) {
            all[k].mkdirs();
            if (all[k].isDirectory() && all[k].canWrite() && all[k].getUsableSpace() > size + KEEP_FREE) return all[k];
        }
        throw new Problem("There is no room for it.");
    }

    /** The first letters tell whether the link leads to the file itself, or to a page about it. */
    private static void download(final Item i, File to, long largest, String letters, int at) throws IOException {
        File part = new File(to.getPath() + ".part");
        try {
            Updater.download(i.url, part, largest, new Updater.Progress() {
                @Override
                public void downloaded(final int now) throws IOException {
                    if (stop) throw new IOException("stopped");
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() {
                            if (working != i || percent == now) return;
                            percent = now;
                            tell(false);
                        }
                    });
                }
            });
            if (letters != null) {
                byte[] first = new byte[at + letters.length()];
                FileInputStream in = new FileInputStream(part);
                int n = in.read(first);
                in.close();
                if (n < first.length || !new String(first, at, letters.length(), "US-ASCII").equals(letters)) {
                    throw new Problem("The link doesn't lead to the file itself. It needs a direct link.");
                }
            }
            if (!i.sha256.isEmpty() && !i.sha256.equals(sha256(part))) throw new Problem("The file isn't the one that the list describes.");
            to.delete();
            if (!part.renameTo(to)) throw new IOException("couldn't save it");
        } finally {
            part.delete();
        }
    }

    private static String sha256(File f) throws IOException {
        try {
            java.security.MessageDigest d = java.security.MessageDigest.getInstance("SHA-256");
            FileInputStream in = new FileInputStream(f);
            try {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) d.update(b, 0, n);
            } finally {
                in.close();
            }
            StringBuilder s = new StringBuilder();
            for (byte b : d.digest()) s.append(String.format(Locale.US, "%02x", b));
            return s.toString();
        } catch (java.security.NoSuchAlgorithmException never) {
            throw new IOException(never);
        }
    }

    // ---- Previews ------------------------------------------------------------------------------

    /** Blocking. The picture of an item, from this unit when it was here before. Null when there is none. */
    static Bitmap preview(Context c, Item i, int width) {
        if (i.preview.isEmpty()) return null;
        File folder = new File(c.getCacheDir(), "previews"), f = new File(folder, Integer.toHexString(i.preview.hashCode()) + "-" + i.preview.length());
        try {
            if (!f.isFile()) {
                folder.mkdirs();
                File part = new File(f.getPath() + ".part");
                Updater.download(i.preview, part, LARGEST_PICTURE, null);
                if (!part.renameTo(f)) return null;
            }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(f.getPath(), o);
            o.inSampleSize = 1;
            while (o.outWidth / (o.inSampleSize * 2) >= width) o.inSampleSize *= 2;
            o.inJustDecodeBounds = false;
            o.inPreferredConfig = Bitmap.Config.RGB_565;
            Bitmap b = BitmapFactory.decodeFile(f.getPath(), o);
            if (b == null) f.delete();
            return b;
        } catch (IOException offline) {
            return null;
        } catch (OutOfMemoryError tooBig) {
            return null;
        }
    }
}
