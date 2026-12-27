package app.btplus.car;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.Intent;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Other icons for the unit's apps and for the shortcuts of this app. Two kinds of files work: a ZIP
 * of pictures named after what they are for ("com.waze.png", "do-map.png"), and the APK of an icon
 * pack for Android launchers, which is only read and never installed. The icons that this unit
 * needs are kept as small pictures, so the pack is opened again only when other apps are there.
 */
final class IconPack {
    static final long LARGEST = 150L << 20;
    private static final int SIZE = 144;
    private static final String PACK = "icons.pack", FOLDER = "icons";
    /** What replaces the signs of the shortcuts. Read by the main thread. */
    private static volatile Map<String, Drawable> shortcuts = new HashMap<String, Drawable>();

    private IconPack() {}

    static boolean on(Context c) { return pack(c).isFile(); }

    static File pack(Context c) { return new File(c.getFilesDir(), PACK); }

    private static File folder(Context c) { return new File(c.getFilesDir(), FOLDER); }

    static Drawable shortcut(String id, Drawable usual) {
        Drawable mine = shortcuts.get(id);
        return mine == null ? usual : mine;
    }

    /** Blocking. Takes the downloaded file over. Returns how many icons fit this unit. */
    static synchronized int use(Context c, File file) throws IOException {
        int found = make(c, file, wanted(c));
        if (found == 0) throw new Presets.Problem("This pack has no icons for the apps on this unit.");
        File pack = pack(c);
        pack.delete();
        if (!file.renameTo(pack)) throw new IOException("couldn't save the pack");
        return found;
    }

    static synchronized void remove(Context c) {
        pack(c).delete();
        empty(folder(c));
        shortcuts = new HashMap<String, Drawable>();
    }

    /** Blocking. The pack's icons for these apps, by their id. Looks into the pack again when the apps changed. */
    static synchronized Map<String, Drawable> all(Context c) {
        Map<String, Drawable> all = new HashMap<String, Drawable>();
        if (!on(c)) return all;
        Set<String> wanted = wanted(c);
        String now = String.valueOf(wanted.hashCode());
        if (!now.equals(c.getSharedPreferences("presets", Context.MODE_PRIVATE).getString("iconApps", ""))) {
            try {
                make(c, pack(c), wanted);
            } catch (IOException damaged) {
                UsbLog.add("icon pack can't be read: " + damaged.getClass().getSimpleName());
            }
        }
        Map<String, Drawable> own = new HashMap<String, Drawable>();
        for (String id : wanted) {
            Bitmap b = BitmapFactory.decodeFile(new File(folder(c), fileName(id)).getPath());
            if (b != null) (id.startsWith(Apps.DO) ? own : all).put(id, new BitmapDrawable(c.getResources(), b));
        }
        shortcuts = own;
        return all;
    }

    /** The apps of this unit and the shortcuts of this app. */
    private static Set<String> wanted(Context c) {
        Set<String> ids = new TreeSet<String>();
        for (ResolveInfo i : c.getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            ids.add(i.activityInfo.packageName + "/" + i.activityInfo.name);
        }
        for (String id : Apps.SHORTCUTS) ids.add(Apps.DO + id);
        return ids;
    }

    private static String fileName(String id) { return id.replaceAll("[^A-Za-z0-9._-]", "_") + ".png"; }

    private static void empty(File folder) {
        File[] old = folder.listFiles();
        if (old != null) for (File f : old) f.delete();
        folder.delete();
    }

    private static int make(Context c, File pack, Set<String> wanted) throws IOException {
        File next = new File(c.getFilesDir(), FOLDER + ".new");
        empty(next);
        if (!next.mkdirs()) throw new IOException("can't make a folder");
        int found;
        try {
            found = pictures(pack, wanted, next);
            if (found == 0) found = launcherPack(c, pack, wanted, next);
        } catch (OutOfMemoryError tooBig) {
            throw new IOException("a picture is too big");
        }
        if (found == 0) {
            empty(next);
            return 0;
        }
        empty(folder(c));
        if (!next.renameTo(folder(c))) throw new IOException("couldn't save the icons");
        c.getSharedPreferences("presets", Context.MODE_PRIVATE).edit().putString("iconApps", String.valueOf(wanted.hashCode())).apply();
        return found;
    }

    private static void save(Bitmap b, File folder, String id) throws IOException {
        FileOutputStream out = new FileOutputStream(new File(folder, fileName(id)));
        try {
            b.compress(Bitmap.CompressFormat.PNG, 100, out);
        } finally {
            out.close();
        }
    }

    // ---- A ZIP of pictures ---------------------------------------------------------------------

    private static int pictures(File pack, Set<String> wanted, File to) throws IOException {
        ZipFile zip = new ZipFile(pack);
        try {
            Map<String, ZipEntry> named = new HashMap<String, ZipEntry>();
            for (Enumeration<? extends ZipEntry> e = zip.entries(); e.hasMoreElements(); ) {
                ZipEntry z = e.nextElement();
                String n = z.getName().substring(z.getName().lastIndexOf('/') + 1).toLowerCase(Locale.US);
                if (!z.isDirectory() && n.matches(".+\\.(png|webp|jpg)")) named.put(n.substring(0, n.lastIndexOf('.')), z);
            }
            int found = 0;
            for (String id : wanted) {
                String name = id.startsWith(Apps.DO) ? "do-" + id.substring(Apps.DO.length()) : id.substring(0, id.indexOf('/'));
                ZipEntry z = named.get(name.toLowerCase(Locale.US));
                Bitmap b = z == null ? null : decode(zip, z);
                if (b == null) continue;
                save(b, to, id);
                found++;
            }
            return found;
        } finally {
            zip.close();
        }
    }

    private static Bitmap decode(ZipFile zip, ZipEntry z) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        InputStream in = zip.getInputStream(z);
        BitmapFactory.decodeStream(in, null, o);
        in.close();
        if (o.outWidth <= 0 || o.outHeight <= 0) return null;
        o.inSampleSize = 1;
        while (Math.max(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= SIZE) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        in = zip.getInputStream(z);
        try {
            Bitmap b = BitmapFactory.decodeStream(in, null, o);
            return b == null ? null : fit(b);
        } finally {
            in.close();
        }
    }

    private static Bitmap fit(Bitmap b) {
        int most = Math.max(b.getWidth(), b.getHeight());
        return most <= SIZE ? b : Bitmap.createScaledBitmap(b, Math.max(1, b.getWidth() * SIZE / most), Math.max(1, b.getHeight() * SIZE / most), true);
    }

    // ---- The APK of an icon pack ---------------------------------------------------------------

    private static int launcherPack(Context c, File pack, Set<String> wanted, File to) throws IOException {
        PackageManager m = c.getPackageManager();
        PackageInfo p = m.getPackageArchiveInfo(pack.getPath(), 0);
        if (p == null || p.applicationInfo == null) return 0;
        ApplicationInfo a = p.applicationInfo;
        a.sourceDir = a.publicSourceDir = pack.getPath();
        try {
            Resources r = m.getResourcesForApplication(a);
            Map<String, String> names = names(r, a.packageName, wanted);
            int found = 0;
            for (String id : wanted) {
                String name = names.get(id);
                if (name == null && id.indexOf('/') > 0) name = names.get(id.substring(0, id.indexOf('/')));
                if (name == null) continue;
                int which = r.getIdentifier(name, "drawable", a.packageName);
                if (which == 0) which = r.getIdentifier(name, "mipmap", a.packageName);
                if (which == 0) continue;
                Drawable d;
                try {
                    d = r.getDrawable(which);
                } catch (RuntimeException broken) {
                    continue;
                }
                if (d == null) continue;
                Bitmap b = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
                d.setBounds(0, 0, SIZE, SIZE);
                d.draw(new Canvas(b));
                save(b, to, id);
                found++;
            }
            return found;
        } catch (PackageManager.NameNotFoundException unreadable) {
            return 0;
        } catch (XmlPullParserException damaged) {
            throw new IOException(damaged);
        }
    }

    /** From the list in the pack: the picture for each app here, by activity and also by package. */
    private static Map<String, String> names(Resources r, String owner, Set<String> wanted) throws IOException, XmlPullParserException {
        Map<String, String> names = new HashMap<String, String>();
        Set<String> packages = new HashSet<String>();
        for (String id : wanted) if (id.indexOf('/') > 0) packages.add(id.substring(0, id.indexOf('/')));
        InputStream text = null;
        XmlPullParser x;
        int list = r.getIdentifier("appfilter", "xml", owner);
        if (list != 0) {
            x = r.getXml(list);
        } else {
            try {
                text = r.getAssets().open("appfilter.xml");
            } catch (IOException noList) {
                return names;
            }
            x = Xml.newPullParser();
            x.setInput(text, null);
        }
        try {
            for (int e = x.getEventType(); e != XmlPullParser.END_DOCUMENT; e = x.next()) {
                if (e != XmlPullParser.START_TAG || !"item".equals(x.getName())) continue;
                String app = x.getAttributeValue(null, "component"), picture = x.getAttributeValue(null, "drawable");
                if (app == null || picture == null) continue;
                int from = app.indexOf('{'), mid = app.indexOf('/'), end = app.lastIndexOf('}');
                if (from < 0 || mid < from || end < mid) continue;
                String of = app.substring(from + 1, mid), screen = app.substring(mid + 1, end);
                if (!packages.contains(of)) continue;
                names.put(of + "/" + (screen.startsWith(".") ? of + screen : screen), picture);
                if (!names.containsKey(of)) names.put(of, picture);
            }
        } finally {
            if (text != null) text.close();
        }
        return names;
    }
}
