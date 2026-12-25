package app.btplus.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Pictures of contacts, sent by the phone. Kept in this app's own folder only, and never in the log.
 * A picture has an id made by the phone, a version that changes with it, and the numbers it belongs to.
 */
final class Faces {
    private static final int SMALL = 150, SAME_DIGITS = 8, MOST = 1000;

    /** {"id": {"v": "version", "n": ["number", ...]}} */
    private static JSONObject index;
    private static final Map<String, String> byNumber = new HashMap<String, String>();
    private static final LruCache<String, Bitmap> small = new LruCache<String, Bitmap>(12);
    private static int version;

    private Faces() {}

    /** Changes whenever a picture comes or goes. */
    static synchronized int version() { return version; }

    static synchronized int count(Context c) { return read(c).length(); }

    private static File folder(Context c) { return new File(c.getFilesDir(), "faces"); }

    /** The end of a number, which is the same with and without the country in front. */
    private static String end(String number) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; number != null && i < number.length(); i++) {
            int d = Character.digit(number.charAt(i), 10);
            if (d >= 0) b.append(d);
        }
        return b.length() > SAME_DIGITS ? b.substring(b.length() - SAME_DIGITS) : b.toString();
    }

    private static JSONObject read(Context c) {
        if (index == null) {
            try {
                index = new JSONObject(c.getSharedPreferences("faces", Context.MODE_PRIVATE).getString("index", "{}"));
            } catch (JSONException broken) {
                index = new JSONObject();
            }
            sort();
        }
        return index;
    }

    private static void sort() {
        byNumber.clear();
        for (Iterator<String> i = index.keys(); i.hasNext(); ) {
            String id = i.next();
            JSONArray n = index.optJSONObject(id).optJSONArray("n");
            for (int k = 0; n != null && k < n.length(); k++) byNumber.put(end(n.optString(k)), id);
        }
        byNumber.remove("");
    }

    private static void changed(Context c) {
        c.getSharedPreferences("faces", Context.MODE_PRIVATE).edit().putString("index", index.toString()).apply();
        sort();
        small.evictAll();
        version++;
    }

    static boolean isId(String id) { return id != null && id.matches("[0-9a-f]{8,64}"); }

    /** {"id": "version"} of every picture, so that the phone sends only what is new. */
    static synchronized String list(Context c) throws JSONException {
        JSONObject o = new JSONObject();
        for (Iterator<String> i = read(c).keys(); i.hasNext(); ) {
            String id = i.next();
            o.put(id, index.getJSONObject(id).optString("v"));
        }
        return o.toString();
    }

    /** False when it isn't a picture, or there are too many. */
    static synchronized boolean keep(Context c, String id, String v, JSONArray numbers, byte[] picture) throws IOException, JSONException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(picture, 0, picture.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0 || !read(c).has(id) && index.length() >= MOST) return false;
        folder(c).mkdirs();
        File part = new File(folder(c), "part");
        FileOutputStream out = new FileOutputStream(part);
        try {
            out.write(picture);
        } finally {
            out.close();
        }
        if (!part.renameTo(new File(folder(c), id))) throw new IOException("not saved");
        index.put(id, new JSONObject().put("v", v).put("n", numbers));
        changed(c);
        return true;
    }

    static synchronized void remove(Context c, String id) {
        if (read(c).remove(id) == null) return;
        new File(folder(c), id).delete();
        changed(c);
    }

    static synchronized void clear(Context c) {
        read(c);
        index = new JSONObject();
        File[] all = folder(c).listFiles();
        for (int i = 0; all != null && i < all.length; i++) all[i].delete();
        changed(c);
    }

    static synchronized boolean has(Context c, String number) {
        read(c);
        return byNumber.containsKey(end(number));
    }

    /** For a circle beside a name, or null. */
    static synchronized Bitmap small(Context c, String number) {
        read(c);
        String id = byNumber.get(end(number));
        if (id == null) return null;
        Bitmap b = small.get(id);
        if (b == null) {
            b = decode(new File(folder(c), id), SMALL);
            if (b != null) small.put(id, b);
        }
        return b;
    }

    /** For the whole screen, or null. */
    static synchronized Bitmap big(Context c, String number) {
        read(c);
        String id = byNumber.get(end(number));
        return id == null ? null : decode(new File(folder(c), id), 600);
    }

    private static Bitmap decode(File f, int size) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        o.inSampleSize = 1;
        while (Math.min(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= size) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        o.inPreferredConfig = Bitmap.Config.RGB_565;
        try {
            return BitmapFactory.decodeFile(f.getPath(), o);
        } catch (OutOfMemoryError tooBig) {
            return null;
        }
    }
}
