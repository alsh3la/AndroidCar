package app.btplus.car;

import android.content.Context;
import android.content.pm.PackageInfo;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

/**
 * Keeps the version before this one at hand. Android never installs an older version over a newer
 * one, and removing the app would remove its settings. So the older version is published again with
 * a higher number: 0.40 is number 400, and the 0.39 to go back to from there is 401.
 */
final class GoBack {
    static final String NAME = "back.apk", ON_STICK = "go-back";

    private GoBack() {}

    /** Numbers of one version differ only in their last digit. */
    static boolean fits(int installed, int back) { return back > installed && back / 10 == installed / 10; }

    /** The version to go back to when its file is here and right for this one, or null. Reads the file. */
    static String ready(Context c) {
        File f = file(c);
        if (!f.isFile()) return null;
        PackageInfo p = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
        return p != null && c.getPackageName().equals(p.packageName) && fits(Updater.installedCode(c), p.versionCode) ? p.versionName : null;
    }

    /** Blocking. Gets the file once, and puts a copy on the stick for the day the app can't open. */
    static synchronized String prepare(Context c) throws IOException {
        String version = ready(c);
        if (version == null) {
            Updater.Release r = Updater.before(c);
            if (r == null) return null;
            Updater.download(c, r, NAME, null);
            version = ready(c);
            if (version == null) {
                file(c).delete();
                throw new IOException("the older version doesn't fit");
            }
            UsbLog.add("go back: " + version + " is ready");
        }
        try {
            copy(file(c), version);
        } catch (IOException full) {
            UsbLog.add("go back: no copy on the stick, " + full.getClass().getSimpleName());
        }
        return version;
    }

    static void install(Context c) { Updater.install(c, file(c)); }

    private static File file(Context c) { return new File(c.getFilesDir(), NAME); }

    private static void copy(File from, String version) throws IOException {
        File stick = UsbLog.stick();
        if (stick == null) return;
        File folder = new File(stick, ON_STICK), to = new File(folder, "bluetooth-plus-" + version + "-back.apk");
        if (to.length() == from.length()) return;
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("can't make a folder");
        File[] old = folder.listFiles();
        if (old != null) for (File f : old) f.delete();
        FileInputStream in = new FileInputStream(from);
        try {
            FileOutputStream out = new FileOutputStream(to);
            try {
                byte[] b = new byte[65536];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                out.getFD().sync();
            } finally {
                out.close();
            }
        } finally {
            in.close();
        }
    }
}
