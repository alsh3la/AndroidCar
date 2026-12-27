package app.btplus.car;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Environment;
import android.os.Process;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.provider.Settings;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Removes files that come back by themselves when they are needed: this app's own, or those of the
 * whole unit. Settings, songs, videos, covers sent by the phone and the log always stay.
 */
final class Cleaner {
    /** A newer unfinished file may still be on its way. */
    static final long UNFINISHED_MS = 60 * 60 * 1000L;
    private static final long SETTLE_MS = 1500, MARGIN = 1 << 20;
    private static final int DEEPEST = 12;
    /** The unit's own Bluetooth, radio and CarPlay parts work in the background. */
    private static final String[] KEEP_OPEN = {"com.tw.", "com.nwd.", "com.bt.", "com.zjinnova."};

    private Cleaner() {}

    /** What can go. */
    static final class Found {
        final List<File> files = new ArrayList<File>();
        final List<String> apps = new ArrayList<String>();
        boolean whole;
        /** Of the files. */
        long bytes;
        /** What Android can remove from inside other apps, or 0 when it doesn't say. */
        long others;
    }

    static final class Result {
        long freed, memoryBefore, memoryAfter;
    }

    /** Blocking. Changes nothing. */
    static Found look(Context c, boolean whole) {
        Found f = new Found();
        f.whole = whole;
        own(c, f);
        if (whole) {
            File shared = Environment.getExternalStorageDirectory();
            File[] apps = new File(shared, "Android/data").listFiles();
            if (apps != null) for (File app : apps) inside(new File(app, "cache"), f, 0);
            inside(new File(shared, "DCIM/.thumbnails"), f, 0);
            f.others = clearable(c);
            f.apps.addAll(background(c));
        }
        return f;
    }

    /** Blocking. */
    static Result clean(Context c, Found f) {
        Result r = new Result();
        r.memoryBefore = memory(c);
        long room = c.getFilesDir().getUsableSpace(), gone = 0;
        int left = 0;
        for (File each : f.files) {
            long size = each.length();
            if (each.delete()) gone += size;
            else if (each.exists()) left++;
        }
        String android = "not asked";
        if (f.whole) {
            android = clearOthers(c);
            ActivityManager am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
            for (String app : f.apps) am.killBackgroundProcesses(app);
        }
        Covers.trim(0);
        Runtime.getRuntime().gc();
        SystemClock.sleep(SETTLE_MS);
        r.freed = Math.max(gone, c.getFilesDir().getUsableSpace() - room);
        r.memoryAfter = memory(c);
        UsbLog.add("cleaner: " + (f.whole ? "full unit" : "own files") + ", " + f.files.size() + " files, " + left + " not removed, "
                + r.freed / 1024 + " KB freed, memory " + (r.memoryBefore >> 20) + " to " + (r.memoryAfter >> 20) + " MB, "
                + f.apps.size() + " apps asked to close, other apps' files: " + android);
        return r;
    }

    private static void own(Context c, Found f) {
        long old = System.currentTimeMillis() - UNFINISHED_MS;
        // Online covers and pictures of the presets.
        inside(c.getCacheDir(), f, 0);
        File[] mine = c.getFilesDir().listFiles();
        if (mine != null) for (File each : mine) {
            String n = each.getName();
            boolean done = n.equals(Updater.APK_NAME) ? installed(c, each)
                    : (n.endsWith(".part") || n.equals(Presets.APK) || n.equals("preset.file")) && each.lastModified() < old;
            if (done && each.isFile()) add(each, f);
        }
        // Files from the phone that never arrived whole.
        List<File> folders = new ArrayList<File>();
        for (File drive : c.getExternalFilesDirs(null)) if (drive != null) folders.add(drive);
        File stick = Stick.find(c);
        if (stick != null) folders.add(stick);
        for (File folder : folders) {
            File[] in = folder.listFiles();
            if (in == null) continue;
            for (File each : in) {
                unfinished(each, old, f);
                File[] deeper = each.isDirectory() ? each.listFiles() : null;
                if (deeper != null) for (File d : deeper) unfinished(d, old, f);
            }
        }
    }

    private static void unfinished(File each, long old, Found f) {
        String n = each.getName();
        if (n.startsWith("sending") && n.endsWith(".part") && each.isFile() && each.lastModified() < old) add(each, f);
    }

    /** True for an update that is in use already. */
    private static boolean installed(Context c, File apk) {
        PackageManager pm = c.getPackageManager();
        PackageInfo in = pm.getPackageArchiveInfo(apk.getPath(), 0);
        return in == null || in.versionCode <= Updater.installedCode(c);
    }

    private static void inside(File folder, Found f, int depth) {
        File[] all = depth > DEEPEST || isLink(folder) ? null : folder.listFiles();
        if (all == null) return;
        for (File each : all) {
            if (each.isDirectory()) inside(each, f, depth + 1);
            else if (!isLink(each)) add(each, f);
        }
    }

    /** A link could lead to something that has to stay. */
    private static boolean isLink(File f) {
        try {
            File parent = f.getParentFile();
            File here = parent == null ? f : new File(parent.getCanonicalFile(), f.getName());
            return !here.getCanonicalFile().equals(here.getAbsoluteFile());
        } catch (IOException unsure) {
            return true;
        }
    }

    private static void add(File each, Found f) {
        f.files.add(each);
        f.bytes += each.length();
    }

    /** Apps that the person opens, without the unit's own parts, the home screen and the keyboard. */
    private static Set<String> background(Context c) {
        PackageManager pm = c.getPackageManager();
        Set<String> found = new LinkedHashSet<String>();
        for (ResolveInfo i : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            ApplicationInfo a = i.activityInfo.applicationInfo;
            boolean keep = a.uid < Process.FIRST_APPLICATION_UID || a.uid == Process.myUid();
            for (String start : KEEP_OPEN) keep |= a.packageName.startsWith(start);
            if (!keep) found.add(a.packageName);
        }
        for (ResolveInfo i : pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)) {
            found.remove(i.activityInfo.packageName);
        }
        String keyboard = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.DEFAULT_INPUT_METHOD);
        if (keyboard != null) found.remove(keyboard.split("/")[0]);
        return found;
    }

    private static long memory(Context c) {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        ((ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(m);
        return m.availMem;
    }

    // An app can't reach another app's files. From Android 8 it can ask for room, and Android then
    // removes temporary files of other apps to make it. Nothing is written into that room.

    private static long allocatable(Context c) throws Exception {
        Object storage = c.getSystemService(Context.STORAGE_SERVICE);
        return (Long) StorageManager.class.getMethod("getAllocatableBytes", UUID.class).invoke(storage, unitStorage());
    }

    private static UUID unitStorage() throws Exception {
        return (UUID) StorageManager.class.getField("UUID_DEFAULT").get(null);
    }

    private static long clearable(Context c) {
        if (Build.VERSION.SDK_INT < 26) return 0;
        try {
            // Android leaves its own reserve out of what it offers.
            long reserve = (Long) StorageManager.class.getMethod("getStorageLowBytes", File.class)
                    .invoke(c.getSystemService(Context.STORAGE_SERVICE), c.getFilesDir());
            return Math.max(0, allocatable(c) + reserve - c.getFilesDir().getUsableSpace());
        } catch (Exception notHere) {
            return 0;
        }
    }

    /** For the log: how it went. */
    private static String clearOthers(Context c) {
        if (Build.VERSION.SDK_INT < 26) return "needs Android 8";
        try {
            long room = allocatable(c) - MARGIN;
            if (room <= 0) return "Android offers none";
            StorageManager.class.getMethod("allocateBytes", UUID.class, long.class)
                    .invoke(c.getSystemService(Context.STORAGE_SERVICE), unitStorage(), room);
            return "asked";
        } catch (Exception e) {
            Throwable why = e.getCause() == null ? e : e.getCause();
            return "refused, " + why.getClass().getSimpleName();
        }
    }
}
