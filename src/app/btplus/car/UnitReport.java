package app.btplus.car;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Locale;

/**
 * Saves what is needed to support another kind of unit on the USB stick: its Bluetooth apps and a
 * list of what it has. No serial number, names, phone numbers or PIN.
 */
final class UnitReport {
    static final String FOLDER = "unit-report", FILE = "report.txt";
    private static final long LARGEST = 80L << 20;

    private UnitReport() {}

    /** Blocking. Returns how many apps were copied. */
    static int save(Context c, File stick) throws IOException {
        File folder = new File(stick, FOLDER);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("can't make a folder");
        StringBuilder s = head();
        PackageManager all = c.getPackageManager();
        s.append("\nApps that came with the unit:\n");
        int copied = 0;
        for (PackageInfo p : all.getInstalledPackages(0)) {
            ApplicationInfo a = p.applicationInfo;
            if (a == null || (a.flags & ApplicationInfo.FLAG_SYSTEM) == 0) continue;
            s.append(p.packageName).append("  ").append(p.versionName).append('\n');
            if (!wanted(p.packageName) || a.sourceDir == null) continue;
            try {
                File apk = new File(a.sourceDir);
                copy(apk, new File(folder, p.packageName + ".apk"));
                copied++;
                // On some units the program is not in the APK but in a folder beside it.
                File[] kinds = new File(apk.getParentFile(), "oat").listFiles();
                if (kinds != null) for (File kind : kinds) {
                    File[] parts = kind.listFiles();
                    if (parts != null) for (File f : parts) {
                        copy(f, new File(folder, p.packageName + "." + kind.getName() + "." + f.getName()));
                    }
                }
            } catch (IOException e) {
                s.append("    not copied: ").append(e.getMessage()).append('\n');
            }
        }
        services(all, s);
        write(new java.io.ByteArrayInputStream(s.toString().getBytes("UTF-8")), new File(folder, FILE));
        UsbLog.add("unit report saved, apps " + copied);
        return copied;
    }

    /** The same list without copying any app. */
    static String text(Context c) {
        StringBuilder s = head();
        PackageManager all = c.getPackageManager();
        s.append("\nApps that came with the unit:\n");
        for (PackageInfo p : all.getInstalledPackages(0)) {
            if (p.applicationInfo != null && (p.applicationInfo.flags & ApplicationInfo.FLAG_SYSTEM) != 0) {
                s.append(p.packageName).append("  ").append(p.versionName).append('\n');
            }
        }
        services(all, s);
        return s.toString();
    }

    private static StringBuilder head() {
        StringBuilder s = new StringBuilder("Bluetooth+ unit report\n");
        s.append("Model: ").append(Build.MODEL).append("\nMaker: ").append(Build.MANUFACTURER)
                .append("\nBoard: ").append(Build.BOARD).append(" / ").append(Build.HARDWARE)
                .append("\nBuild: ").append(Build.DISPLAY)
                .append("\nAndroid: ").append(Build.VERSION.RELEASE).append(", SDK ").append(Build.VERSION.SDK_INT)
                .append("\nTopway: ").append(TopwayChannel.present()).append(' ').append(TopwayChannel.property("ro.tw.version"))
                .append("\nNWD service: ").append(NwdChannel.owner()).append('\n');
        if (NwdChannel.present()) {
            for (String type : new String[]{NwdChannel.FEATURE, NwdChannel.CALLBACK}) describe(type, s);
        }
        return s;
    }

    private static void services(PackageManager all, StringBuilder s) {
        s.append("\nServices for ").append(NwdChannel.START).append(":\n");
        for (ResolveInfo r : all.queryIntentServices(new Intent(NwdChannel.START), 0)) {
            if (r.serviceInfo != null) s.append(r.serviceInfo.packageName).append('/').append(r.serviceInfo.name).append('\n');
        }
    }

    /** The unit maker's Bluetooth and phone apps, but not Android's own. */
    static boolean wanted(String name) {
        String n = name.toLowerCase(Locale.US);
        if (n.equals(NwdChannel.owner()) || n.equals(OriginalApp.PACKAGE)) return true;
        for (String screen : NwdChannel.SCREENS) if (n.equals(screen)) return true;
        if (n.startsWith("com.android.") || n.startsWith("com.google.") || n.startsWith("android")) return false;
        for (String part : n.split("\\.")) {
            if (part.equals("bt") || part.startsWith("bluetooth") || part.startsWith("btphone") || part.startsWith("btmusic")) return true;
        }
        return false;
    }

    private static void describe(String name, StringBuilder s) {
        s.append('\n').append(name).append(":\n");
        try {
            Class<?> stub = NwdChannel.type(name + "$Stub");
            for (Method m : NwdChannel.type(name).getMethods()) {
                s.append(code(stub, m.getName())).append("  ").append(m.getReturnType().getSimpleName()).append(' ').append(m.getName()).append('(');
                for (Class<?> t : m.getParameterTypes()) s.append(t.getSimpleName()).append(' ');
                s.append(")\n");
            }
        } catch (Throwable t) {
            s.append("can't be read: ").append(t.getClass().getSimpleName()).append('\n');
        }
    }

    private static String code(Class<?> stub, String method) {
        try {
            Field f = stub.getDeclaredField("TRANSACTION_" + method);
            f.setAccessible(true);
            return String.valueOf(f.getInt(null));
        } catch (Throwable unknown) {
            return "?";
        }
    }

    private static void copy(File from, File to) throws IOException {
        if (!from.isFile()) return;
        if (from.length() > LARGEST) throw new IOException("too large");
        write(new FileInputStream(from), to);
    }

    private static void write(InputStream in, File to) throws IOException {
        try {
            FileOutputStream file = new FileOutputStream(to);
            try {
                OutputStream out = file;
                byte[] part = new byte[1 << 16];
                for (int n; (n = in.read(part)) > 0; ) out.write(part, 0, n);
                file.getFD().sync();
            } finally {
                file.close();
            }
        } finally {
            in.close();
        }
    }
}
