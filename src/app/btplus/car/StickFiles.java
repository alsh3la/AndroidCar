package app.btplus.car;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The files on the USB stick, for the phone. Any app may read a stick, but Android lets it write only to a
 * folder of its own, until the person allows the whole stick once. Then the changes go through Android's
 * document provider instead of straight to the file.
 *
 * A place is written as the drive's name and the folders below it: "1A2B-3C4D/Music/a.mp3".
 */
final class StickFiles {
    static final int ASK = 41;
    private static final String PROVIDER = "com.android.externalstorage.documents";

    /** For the tests, which run as root and may write everywhere. */
    static boolean onlyAsProvider;

    /** Android hasn't been asked to allow changes on this stick, or refused. */
    static final class Locked extends IOException {
        Locked() { super("needs permission"); }
    }

    private StickFiles() {}

    // ---- Places --------------------------------------------------------------------------

    /** The file at a place, or null when it leads nowhere or out of its drive. */
    static File at(Context c, String place) throws IOException {
        String[] parts = place.split("/");
        for (File drive : SongLibrary.drives(c)) {
            if (!drive.getName().equals(parts[0])) continue;
            File f = drive;
            for (int i = 1; i < parts.length; i++) {
                if (parts[i].isEmpty() || parts[i].equals(".") || parts[i].equals("..")) return null;
                f = new File(f, parts[i]);
            }
            String root = drive.getCanonicalPath(), real = f.getCanonicalPath();
            return real.equals(root) || real.startsWith(root + "/") ? f : null;
        }
        return null;
    }

    /** The other way around: the place of a file, or null when it is on no drive. */
    static String place(Context c, File f) {
        File drive = driveOf(c, f);
        return drive == null ? null : drive.getName() + f.getPath().substring(drive.getPath().length());
    }

    private static File driveOf(Context c, File f) {
        for (File drive : SongLibrary.drives(c)) {
            if (f.equals(drive) || f.getPath().startsWith(drive.getPath() + "/")) return drive;
        }
        return null;
    }

    /** The drives themselves and the folders where Android keeps the files of all apps must stay. */
    static boolean mustStay(Context c, File f) {
        File drive = driveOf(c, f);
        if (drive == null || f.equals(drive)) return true;
        String below = f.getPath().substring(drive.getPath().length() + 1);
        return below.equalsIgnoreCase("Android") || below.toLowerCase(java.util.Locale.US).matches("android/[^/]+");
    }

    /** A name that a stick can store, or null. */
    static String name(String given) {
        if (given == null) return null;
        String n = given.replaceAll("[\\x00-\\x1f/\\\\:*?\"<>|]", "_").trim();
        // Windows can't open names that end with a dot.
        while (n.endsWith(".")) n = n.substring(0, n.length() - 1).trim();
        return n.isEmpty() || n.length() > 200 ? null : n;
    }

    // ---- Permission ----------------------------------------------------------------------

    private static boolean direct(File folder) { return !onlyAsProvider && folder.canWrite(); }

    /** Whether files in this folder can be changed. */
    static boolean open(Context c, File folder) { return direct(folder) || tree(c, folder) != null; }

    /** What the person allowed for the drive of this file, or null. */
    private static Uri tree(Context c, File f) {
        File drive = driveOf(c, f);
        if (drive == null) return null;
        for (UriPermission p : c.getContentResolver().getPersistedUriPermissions()) {
            if (p.isWritePermission() && PROVIDER.equals(p.getUri().getAuthority())
                    && DocumentsContract.getTreeDocumentId(p.getUri()).equals(id(drive, drive))) return p.getUri();
        }
        return null;
    }

    private static String id(File drive, File f) {
        String volume = drive.equals(Environment.getExternalStorageDirectory()) ? "primary" : drive.getName();
        return volume + ":" + (f.equals(drive) ? "" : f.getPath().substring(drive.getPath().length() + 1));
    }

    private static Uri document(Context c, File f) throws Locked {
        Uri tree = tree(c, f);
        if (tree == null) throw new Locked();
        return DocumentsContract.buildDocumentUriUsingTree(tree, id(driveOf(c, f), f));
    }

    /** The first USB drive whose files can't be changed yet, or null. */
    static File locked(Context c) {
        for (File d : SongLibrary.drives(c)) {
            if (!d.equals(Environment.getExternalStorageDirectory()) && !open(c, d)) return d;
        }
        return null;
    }

    /** Shows Android's question for one drive. False when this unit has none. */
    static boolean ask(Activity a, File drive) {
        Intent simple = Build.VERSION.SDK_INT >= 24 && Build.VERSION.SDK_INT < 29 ? simpleQuestion(a, drive) : null;
        // The other way: the person picks the stick in Android's own list.
        for (Intent i : new Intent[]{simple, new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)}) {
            if (i == null) continue;
            try {
                a.startActivityForResult(i, ASK);
                return true;
            } catch (RuntimeException notThere) {
                UsbLog.add("stick question not there: " + notThere.getClass().getSimpleName());
            }
        }
        return false;
    }

    /** StorageVolume.createAccessIntent(null), which asks for a whole drive. This app is built against an older Android. */
    private static Intent simpleQuestion(Context c, File drive) {
        try {
            Object manager = c.getSystemService(Context.STORAGE_SERVICE);
            for (Object v : (List<?>) StorageManager.class.getMethod("getStorageVolumes").invoke(manager)) {
                if (drive.getName().equals(v.getClass().getMethod("getUuid").invoke(v))) {
                    return (Intent) v.getClass().getMethod("createAccessIntent", String.class).invoke(v, (Object) null);
                }
            }
        } catch (Exception notHere) {
            UsbLog.add("no simple stick question: " + notHere.getClass().getSimpleName());
        }
        return null;
    }

    /** Keeps Android's permission. False when the person refused or picked something else than a whole drive. */
    static boolean allowed(Context c, Intent answer) {
        Uri tree = answer == null ? null : answer.getData();
        if (tree == null || !PROVIDER.equals(tree.getAuthority())) return false;
        c.getContentResolver().takePersistableUriPermission(tree,
                Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        boolean whole = DocumentsContract.getTreeDocumentId(tree).endsWith(":");
        UsbLog.add("stick allowed" + (whole ? "" : ", but only one folder"));
        return whole;
    }

    // ---- Changes -------------------------------------------------------------------------

    static void makeFolder(Context c, File folder, String name) throws IOException {
        if (direct(folder)) {
            if (!new File(folder, name).mkdir()) throw new IOException("can't make the folder");
        } else if (DocumentsContract.createDocument(c.getContentResolver(), document(c, folder), DocumentsContract.Document.MIME_TYPE_DIR, name) == null) {
            throw new IOException("can't make the folder");
        }
    }

    static void rename(Context c, File f, String name) throws IOException {
        if (direct(f.getParentFile())) {
            if (!f.renameTo(new File(f.getParentFile(), name))) throw new IOException("can't rename");
        } else if (DocumentsContract.renameDocument(c.getContentResolver(), document(c, f), name) == null
                && !new File(f.getParentFile(), name).exists()) {
            throw new IOException("can't rename");
        }
    }

    /** Deletes a file, or a folder with everything in it. */
    static void delete(Context c, File f) throws IOException {
        boolean gone = direct(f.getParentFile()) ? remove(f) : DocumentsContract.deleteDocument(c.getContentResolver(), document(c, f));
        if (!gone && f.exists()) throw new IOException("can't delete");
    }

    private static boolean remove(File f) throws IOException {
        // A link is deleted itself, never what it leads to.
        boolean link = !f.getCanonicalFile().equals(new File(f.getParentFile().getCanonicalFile(), f.getName()));
        File[] in = link ? null : f.listFiles();
        if (in != null) for (File each : in) remove(each);
        return f.delete();
    }

    /** Saves a file under this name. Until it is complete it has another name, and an older file stays. */
    static void save(Context c, InputStream in, long length, File folder, String name) throws IOException {
        String part = "sending-" + Long.toHexString(System.nanoTime()) + ".part";
        File made = new File(folder, part), end = new File(folder, name);
        ContentResolver r = c.getContentResolver();
        OutputStream out;
        if (direct(folder)) {
            out = new FileOutputStream(made);
        } else {
            Uri u = DocumentsContract.createDocument(r, document(c, folder), "application/octet-stream", part);
            out = u == null ? null : r.openOutputStream(u);
            if (out == null) throw new IOException("can't write");
        }
        boolean done = false;
        try {
            try {
                CarServer.copy(in, out, length);
                if (out instanceof FileOutputStream) {
                    try {
                        ((FileOutputStream) out).getFD().sync();
                    } catch (java.io.SyncFailedException notHere) {
                        // Not every provider can. The file is written all the same.
                    }
                }
            } finally {
                out.close();
            }
            if (end.exists()) delete(c, end);
            rename(c, made, name);
            done = true;
        } finally {
            if (!done && made.exists()) delete(c, made);
        }
    }

    static InputStream read(File f) throws IOException { return new FileInputStream(f); }

    /** What is in a folder: folders first, then by name. */
    static List<File> list(File folder) {
        List<File> all = new ArrayList<File>();
        File[] in = folder.listFiles();
        if (in != null) java.util.Collections.addAll(all, in);
        java.util.Collections.sort(all, new java.util.Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                boolean x = a.isDirectory(), y = b.isDirectory();
                return x == y ? a.getName().compareToIgnoreCase(b.getName()) : x ? -1 : 1;
            }
        });
        return all;
    }

    // ---- The question from the phone -----------------------------------------------------

    private static boolean wanted;

    /** The phone wants to change something: this screen shows Android's question, once for each try. */
    static void want(Context c) {
        synchronized (StickFiles.class) { wanted = true; }
        c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    static synchronized boolean takeWanted() {
        boolean w = wanted;
        wanted = false;
        return w;
    }
}
