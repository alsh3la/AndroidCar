package app.btplus.car;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * Hands the downloaded APK to Android's installer. A plain file address isn't allowed for this on
 * Android 7 and newer, so the installer reads it through here instead, with a one-time permission.
 */
public final class UpdateFiles extends ContentProvider {
    @Override
    public boolean onCreate() { return true; }

    /** The newer version, the one to go back to, or an app that the person chose from the presets, and nothing else. */
    private File file(Uri uri) {
        return new File(getContext().getFilesDir(), name(uri.getLastPathSegment()));
    }

    private static String name(String asked) { return GoBack.NAME.equals(asked) || Presets.APK.equals(asked) ? asked : Updater.APK_NAME; }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        return ParcelFileDescriptor.open(file(uri), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri uri, String[] want, String sel, String[] args, String order) {
        MatrixCursor c = new MatrixCursor(new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE});
        c.addRow(new Object[]{"bluetooth-plus.apk", file(uri).length()});
        return c;
    }

    @Override
    public String getType(Uri uri) { return "application/vnd.android.package-archive"; }

    @Override
    public Uri insert(Uri uri, ContentValues v) { return null; }

    @Override
    public int delete(Uri uri, String sel, String[] args) { return 0; }

    @Override
    public int update(Uri uri, ContentValues v, String sel, String[] args) { return 0; }
}
