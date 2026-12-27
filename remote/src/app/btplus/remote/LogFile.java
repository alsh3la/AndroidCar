package app.btplus.remote;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;

/** Hands the car's log to the app that the person picks to send it with. */
public final class LogFile extends ContentProvider {
    private static final String FOLDER = "logs";

    /** Blocking. Keeps only the newest one. */
    static Uri save(Context c, String name, byte[] text) throws IOException {
        File folder = new File(c.getCacheDir(), FOLDER);
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("can't make a folder");
        File[] old = folder.listFiles();
        if (old != null) for (File f : old) f.delete();
        String safe = name != null && name.matches("[A-Za-z0-9._-]{1,120}\\.txt") ? name : "bluetooth-plus-log.txt";
        FileOutputStream out = new FileOutputStream(new File(folder, safe));
        try {
            out.write(text);
        } finally {
            out.close();
        }
        return new Uri.Builder().scheme("content").authority(c.getPackageName() + ".logs").appendPath(safe).build();
    }

    static Intent share(Uri log) {
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_STREAM, log)
                .putExtra(Intent.EXTRA_SUBJECT, log.getLastPathSegment()).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        // The permission to read goes with this, also through Android's list of apps.
        i.setClipData(android.content.ClipData.newRawUri(null, log));
        return i;
    }

    private File file(Uri uri) {
        String name = uri.getLastPathSegment();
        return new File(new File(getContext().getCacheDir(), FOLDER), name == null ? "" : new File(name).getName());
    }

    @Override
    public boolean onCreate() { return true; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] want, String sel, String[] args, String order) {
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        c.addRow(new Object[]{file(uri).getName(), file(uri).length()});
        return c;
    }

    @Override
    public String getType(Uri uri) { return "text/plain"; }

    @Override
    public Uri insert(Uri uri, ContentValues v) { return null; }

    @Override
    public int delete(Uri uri, String sel, String[] args) { return 0; }

    @Override
    public int update(Uri uri, ContentValues v, String sel, String[] args) { return 0; }
}
