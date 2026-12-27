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
    static final String IDLE = "idle", WALLPAPER = "wallpaper", ICONS = "icons", APP = "app", CLOCK = "clock", SOUND = "sound", LOOK = "look";
    private static final List<String> TYPES = java.util.Arrays.asList(IDLE, WALLPAPER, ICONS, APP, CLOCK, SOUND, LOOK);
    static final String APK = "preset.apk";
    private static final String FILE = "presets.json";
    private static final long LARGEST_VIDEO = 600L << 20, LARGEST_APP = 300L << 20, LARGEST_PICTURE = 15L << 20, LARGEST_SOUND = 20L << 20, KEEP_FREE = 50L << 20;
    private static String address = "https://raw.githubusercontent.com/alsh3la/AndroidCar/main/presets/" + FILE;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private Presets() {}

    /** Something to tell the person, in the English words that Words knows. */
    static final class Problem extends IOException {
        Problem(String words) { super(words); }
    }

    static final class Item {
        final String id, type, name, about, preview, url, sha256;
        /** Only for a look: the items that belong to it, and its colors as the text of a theme. */
        final List<String> parts;
        final String colors;

        private Item(String id, String type, String name, String about, String preview, String url, String sha256, List<String> parts, String colors) {
            this.id = id;
            this.type = type;
            this.name = name;
            this.about = about;
            this.preview = preview;
            this.url = url;
            this.sha256 = sha256;
            this.parts = parts;
            this.colors = colors;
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
            if (!id.matches("[A-Za-z0-9_-]{1,40}") || ids.contains(id) || !TYPES.contains(type)) continue;
            List<String> parts = type.equals(LOOK) ? parts(o) : new ArrayList<String>();
            String colors = type.equals(LOOK) ? colors(o.optJSONObject("colors")) : "";
            if (type.equals(LOOK) ? parts.isEmpty() && colors.isEmpty() : !safe(url)) continue;
            ids.add(id);
            // A wallpaper is its own preview when the list has none.
            if (!safe(preview)) preview = type.equals(WALLPAPER) ? url : "";
            all.add(new Item(id, type, o.optString("name", id), o.optString("about"), preview, url, o.optString("sha256").toLowerCase(Locale.US), parts, colors));
        }
        return all;
    }

    private static List<String> parts(JSONObject o) {
        List<String> ids = new ArrayList<String>();
        JSONArray a = o.optJSONArray("parts");
        for (int i = 0; a != null && i < a.length() && i < 8; i++) ids.add(a.optString(i));
        return ids;
    }

    private static String colors(JSONObject o) {
        StringBuilder s = new StringBuilder();
        if (o != null) {
            for (String key : new String[]{"accent", "background", "panel", "raised", "text", "soft"}) {
                String color = o.optString(key);
                if (color.matches("#[0-9A-Fa-f]{6}")) s.append(key).append('=').append(color).append('\n');
            }
        }
        return s.toString();
    }

    /** The items of a look that are in the list. A look can't hold another look or an app. */
    static List<Item> parts(Item look, List<Item> all) {
        List<Item> l = new ArrayList<Item>();
        for (String id : look.parts) for (Item i : all) if (i.id.equals(id) && !i.type.equals(LOOK) && !i.type.equals(APP)) l.add(i);
        return l;
    }

    /** Nobody on the way can change what comes over https. Tests use a server on this device. */
    private static boolean safe(String url) { return url.startsWith("https://") || url.startsWith("http://127.0.0.1:") && address.startsWith("http://127.0.0.1:"); }

    // ---- What is on this unit ----------------------------------------------------------------

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("presets", Context.MODE_PRIVATE); }

    private static String videoName(Item i) { return "Preset " + i.id + ".mp4"; }

    /** Blocking. The items that are in use here. */
    static Set<String> here(Context c, List<Item> all) {
        Set<String> here = new HashSet<String>();
        for (Item i : all) if (!i.type.equals(LOOK) && isHere(c, i)) here.add(i.id);
        for (Item i : all) {
            if (!i.type.equals(LOOK) || !i.id.equals(prefs(c).getString("look", ""))) continue;
            boolean on = i.colors.isEmpty() || i.colors.equals(look(c).getString("themeText", null));
            for (Item p : parts(i, all)) on &= here.contains(p.id) && (!p.type.equals(CLOCK) || p.id.equals(look(c).getString("clockId", null)));
            if (on) here.add(i.id);
        }
        return here;
    }

    private static SharedPreferences look(Context c) { return c.getSharedPreferences("look", Context.MODE_PRIVATE); }

    private static boolean isHere(Context c, Item i) {
        boolean on = false;
        if (i.type.equals(IDLE)) {
            for (File dir : CarServer.videoFolders(c)) on |= new File(dir, videoName(i)).isFile();
        } else if (i.type.equals(WALLPAPER)) {
            on = Theme.hasWallpaper(c) && Theme.wallpaperFile(c).lastModified() == prefs(c).getLong("wallpaperAt", -1) && i.id.equals(prefs(c).getString("wallpaper", ""));
        } else if (i.type.equals(CLOCK)) {
            on = ClockDesign.has(c, i.id);
        } else if (i.type.equals(SOUND)) {
            on = StartSound.chosen(c) && StartSound.file(c).lastModified() == prefs(c).getLong("soundAt", -1) && i.id.equals(prefs(c).getString("sound", ""));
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
        return on;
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
    private static boolean hearing;
    private static Runnable afterHearing;

    static void cancel() { stop = true; }

    /** Only after the person confirmed it. On the main thread. */
    static void start(Context context, final Item i) {
        final Context c = context.getApplicationContext();
        if (working != null) {
            // A yes while the sound to listen to still comes waits for it.
            if (hearing && working == i) afterHearing = new Runnable() {
                @Override
                public void run() { start(c, i); }
            };
            return;
        }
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
                if (i.type.equals(LOOK)) removeLook(c, i);
                else take(c, i);
                end(Words.of("Removed."));
            }
        }.start();
    }

    private static void take(Context c, Item i) {
        if (i.type.equals(IDLE)) {
            for (File dir : CarServer.videoFolders(c)) new File(dir, videoName(i)).delete();
        } else if (i.type.equals(WALLPAPER)) {
            Theme.wallpaperFile(c).delete();
            wallpaperChanged(c);
        } else if (i.type.equals(ICONS)) {
            IconPack.remove(c);
        } else if (i.type.equals(CLOCK)) {
            ClockDesign.remove(c, i.id);
        } else if (i.type.equals(SOUND)) {
            StartSound.remove(c);
        }
    }

    // ---- Looks -----------------------------------------------------------------------------------

    /** What the look itself brought goes, and the colors from before come back. */
    private static void removeLook(Context c, Item look) {
        Set<String> brought = prefs(c).getStringSet("lookParts", new HashSet<String>());
        for (Item i : parts(look, saved(c))) if (brought.contains(i.id) && isHere(c, i)) take(c, i);
        SharedPreferences p = prefs(c);
        if (!look.colors.isEmpty() && look.colors.equals(look(c).getString("themeText", null))) {
            look(c).edit().putString("theme", p.getString("themeBefore", "Midnight")).putString("themeText", p.getString("themeTextBefore", null))
                    .putInt("accent", p.getInt("accentBefore", Look.THEME_ACCENT)).apply();
        }
        p.edit().remove("look").remove("lookParts").apply();
        wallpaperChanged(c);
    }

    /** Every part that can be had is used. What is missing is told at the end. */
    private static String useLook(final Context c, final Item look) throws Exception {
        List<Item> parts = parts(look, saved(c));
        Set<String> brought = new HashSet<String>();
        String missing = "";
        Exception first = null;
        for (Item i : parts) {
            if (isHere(c, i)) {
                if (i.type.equals(CLOCK)) ClockDesign.choose(c, i.id);
                continue;
            }
            try {
                use(c, i);
                brought.add(i.id);
            } catch (Exception e) {
                if (stop) {
                    for (Item done : parts) if (brought.contains(done.id)) take(c, done);
                    throw e;
                }
                if (first == null) first = e;
                missing += (missing.isEmpty() ? "" : ", ") + i.name;
                UsbLog.add("preset look: no " + i.type + ", " + e.getClass().getSimpleName());
            }
        }
        if (first != null && brought.isEmpty()) throw first;
        SharedPreferences.Editor e = prefs(c).edit().putString("look", look.id).putStringSet("lookParts", brought);
        if (!look.colors.isEmpty()) {
            String now = look(c).getString("themeText", null);
            if (!look.colors.equals(now)) {
                e.putString("themeBefore", look(c).getString("theme", "Midnight")).putString("themeTextBefore", now)
                        .putInt("accentBefore", Look.accentChoice(c));
            }
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    Theme t = Theme.read(look.colors, look.name, c.getFilesDir());
                    if (t != null) t.choose(c);
                    Theme.wallpaperChanged(c);
                }
            });
        }
        e.apply();
        return missing.isEmpty() ? Words.of("The new look is on.") : Words.of("The new look is on, but this part didn't come: ") + missing;
    }

    // ---- Does an app fit? ------------------------------------------------------------------------

    /** Blocking. Looks only at the end of the file, where an app lists what it holds. Null when it fits or nobody knows. */
    static String misfit(Item i, long size) {
        if (!i.type.equals(APP) || size < 22) return null;
        try {
            int n = (int) Math.min(size, 65557);
            byte[] end = Updater.part(i.url, size - n, n);
            int at = n - 22;
            while (at >= 0 && int4(end, at) != 0x06054b50) at--;
            if (at < 0) return null;
            long length = int4(end, at + 12) & 0xFFFFFFFFL, from = int4(end, at + 16) & 0xFFFFFFFFL;
            if (length > 8 << 20 || from + length > size) return null;
            byte[] list = from >= size - n ? java.util.Arrays.copyOfRange(end, (int) (from - size + n), (int) (from - size + n + length)) : Updater.part(i.url, from, (int) length);
            List<String> names = new ArrayList<String>();
            for (int p = 0; p + 46 <= list.length && int4(list, p) == 0x02014b50; ) {
                int name = int2(list, p + 28);
                if (p + 46 + name > list.length) break;
                names.add(new String(list, p + 46, name, "UTF-8"));
                p += 46 + name + int2(list, p + 30) + int2(list, p + 32);
            }
            return misfit(names);
        } catch (Exception unknown) {
            return null;
        }
    }

    private static int int2(byte[] b, int at) { return b[at] & 255 | (b[at + 1] & 255) << 8; }

    private static int int4(byte[] b, int at) { return int2(b, at) | int2(b, at + 2) << 16; }

    /** An app with parts for certain processors needs one of them to be this unit's. */
    private static String misfit(List<String> names) {
        Set<String> made = new java.util.TreeSet<String>();
        for (String n : names) if (n.matches("lib/[^/]+/.+\\.so")) made.add(n.substring(4, n.indexOf('/', 4)));
        if (made.isEmpty()) return null;
        for (String mine : android.os.Build.SUPPORTED_ABIS) if (made.contains(mine)) return null;
        return Words.of("This app is made for another processor, so it can't be installed. This unit needs: ") + "\u2068" + android.os.Build.SUPPORTED_ABIS[0] + "\u2069";
    }

    private static List<String> names(File apk) {
        List<String> names = new ArrayList<String>();
        try {
            java.util.zip.ZipFile z = new java.util.zip.ZipFile(apk);
            try {
                for (java.util.Enumeration<? extends java.util.zip.ZipEntry> e = z.entries(); e.hasMoreElements(); ) names.add(e.nextElement().getName());
            } finally {
                z.close();
            }
        } catch (IOException notAZip) {
            // Then it holds nothing.
        }
        return names;
    }

    // ---- Listening before choosing -----------------------------------------------------------------

    /** Blocking. The sound of an item, kept until the unit needs the room. */
    private static File sound(Context c, Item i) throws IOException {
        File f = new File(new File(c.getCacheDir(), "previews"), "sound-" + Integer.toHexString(i.url.hashCode()));
        if (f.isFile()) return f;
        f.getParentFile().mkdirs();
        download(i, f, LARGEST_SOUND, null, 0);
        return f;
    }

    /** On the main thread. The second tap ends it. */
    static void listen(Context context, final Item i) {
        if (Voice.ownPlaying()) {
            Voice.stop();
            return;
        }
        if (working != null || BtLink.get().inCall()) return;
        final Context c = context.getApplicationContext();
        working = i;
        hearing = true;
        afterHearing = null;
        percent = -1;
        said = "";
        stop = false;
        tell(false);
        new Thread("preset-sound") {
            @Override
            public void run() {
                String words = "";
                try {
                    final File f = sound(c, i);
                    MAIN.post(new Runnable() {
                        @Override
                        public void run() { if (afterHearing == null && !BtLink.get().inCall()) Voice.playOwn(c, f); }
                    });
                } catch (Problem p) {
                    words = Words.of(p.getMessage());
                } catch (Exception e) {
                    words = stop ? Words.of("Stopped. Nothing changed.") : why(e, i);
                }
                end(words);
            }
        }.start();
    }

    private static void end(final String words) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                working = null;
                said = words;
                hearing = false;
                Runnable next = afterHearing;
                afterHearing = null;
                if (next != null && !stop) next.run();
                else tell(true);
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

    private static String use(final Context c, Item i) throws Exception {
        if (i.type.equals(IDLE)) {
            File f = new File(room(c, Math.max(0, size(i))), videoName(i));
            download(i, f, LARGEST_VIDEO, "ftyp", 4);
            Set<String> out = IdleScreen.leftOut(c);
            if (out.remove(f.getName())) IdleScreen.leaveOut(c, out);
            if (IdleScreen.setting(c, IdleScreen.WAIT) == 0) IdleScreen.change(c, IdleScreen.WAIT, IdleScreen.MINUTES);
            return Words.of("Added to the idle videos.");
        }
        if (i.type.equals(LOOK)) return useLook(c, i);
        if (i.type.equals(SOUND)) {
            File f = sound(c, i);
            FileInputStream in = new FileInputStream(f);
            try {
                StartSound.keep(c, in, f.length(), i.name);
            } catch (StartSound.Unplayable broken) {
                throw new Problem("The link doesn't lead to a sound that this unit can play.");
            } finally {
                in.close();
                f.delete();
            }
            prefs(c).edit().putString("sound", i.id).putLong("soundAt", StartSound.file(c).lastModified()).apply();
            MAIN.post(new Runnable() {
                @Override
                public void run() { AutoStart.watch(c); }
            });
            return Words.of("It plays when the car starts, if Bluetooth+ opens with it.");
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
            if (i.type.equals(CLOCK)) {
                download(i, f, ClockDesign.LARGEST, null, 0);
                ClockDesign.keep(c, i.id, new String(Lyrics.readAll(f), "UTF-8"));
                return Words.of("The new clock is on the Home page.");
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
        List<String> names = names(f);
        String misfit = misfit(names);
        if (misfit != null) {
            f.delete();
            throw new Problem(misfit);
        }
        if (p == null || c.getPackageName().equals(p.packageName)) {
            f.delete();
            throw new Problem(p == null ? names.contains("AndroidManifest.xml") ? "Android can't open this app here. It may need a newer Android than this unit has." : "The link doesn't lead to an app." : "Bluetooth+ is updated in Setup > App.");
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
                            if (working == null || percent == now) return;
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
