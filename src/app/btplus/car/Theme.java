package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The colors of the app. Some come with it; others are small text files on the USB stick, with a
 * line such as "accent=#FF5A7A" for each part. Every theme stays dark, for driving at night.
 */
final class Theme {
    private static final Theme[] OWN = {
            own("Midnight", 0x0E1217, 0x19202A, 0x263140, 0x7CC4FF),
            own("Black", 0x000000, 0x121212, 0x242424, 0xFFFFFF),
            own("Carbon", 0x151515, 0x212121, 0x323232, 0xFF9F43),
            own("Ocean", 0x04161D, 0x0B2731, 0x123C4A, 0x3FE0D0),
            own("Forest", 0x0B1510, 0x15251C, 0x20392B, 0x8FE388),
            own("Ruby", 0x17090D, 0x281218, 0x3F1C26, 0xFF6B81),
            own("Violet", 0x120B1E, 0x1F1533, 0x30214D, 0xC39BFF),
            own("Gold", 0x14110A, 0x231E12, 0x3A311C, 0xF2C94C)};
    private static final int LARGEST = 64 << 10, LARGEST_KEPT = 1 << 20, WIDEST_KEPT = 2560;

    String name = "Midnight";
    int background, panel, raised, text = 0xFFF1F4F7, soft = 0xFFA3AFBC, accent;
    /** 0 is square and 1 is the normal roundness. */
    float corners = 1;
    /** Whether the background takes the color of the cover. */
    boolean coverColors = true;
    /** A picture for the background, or null. */
    File picture;
    private String source;

    private static Theme now;
    private static Bitmap nowPicture;
    private static int version;

    /** Changes when a wallpaper comes or goes. */
    static int version() { return version; }

    static boolean hasWallpaper(Context c) { return wallpaperFile(c).isFile(); }

    static File wallpaperFile(Context c) { return new File(c.getFilesDir(), "wallpaper"); }

    /** Keeps a picture from the phone. It goes before the picture of any theme. False when it isn't one. */
    static boolean keepWallpaper(Context c, byte[] b) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(b, 0, b.length, o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return false;
        File part = new File(c.getFilesDir(), "wallpaper.part");
        FileOutputStream out = new FileOutputStream(part);
        try {
            out.write(b);
            out.getFD().sync();
        } finally {
            out.close();
        }
        return part.renameTo(wallpaperFile(c));
    }

    /**
     * Keeps a picture from a file. A large photo is made smaller first, or it would take time and
     * memory at every start. False when it isn't a picture.
     */
    static boolean keepWallpaper(Context c, File f) throws IOException {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        if (o.outWidth <= 0 || o.outHeight <= 0) return false;
        File part = new File(c.getFilesDir(), "wallpaper.part");
        if (f.length() <= LARGEST_KEPT && o.outWidth <= WIDEST_KEPT) {
            part.delete();
            if (!f.renameTo(part)) throw new IOException("couldn't keep the picture");
            return part.renameTo(wallpaperFile(c));
        }
        Bitmap b = decode(f);
        if (b == null) throw new IOException("the picture couldn't be read");
        FileOutputStream out = new FileOutputStream(part);
        try {
            if (!b.compress(Bitmap.CompressFormat.JPEG, 92, out)) throw new IOException("couldn't keep the picture");
            out.getFD().sync();
        } finally {
            out.close();
            b.recycle();
        }
        return part.renameTo(wallpaperFile(c));
    }

    static void removeWallpaper(Context c) {
        wallpaperFile(c).delete();
        wallpaperChanged(c);
    }

    /** Call on the main thread. */
    static void wallpaperChanged(Context c) {
        load(c);
        version++;
    }

    private Theme() {}

    private static Theme own(String name, int background, int panel, int raised, int accent) {
        Theme t = new Theme();
        t.name = name;
        t.background = 0xFF000000 | background;
        t.panel = 0xFF000000 | panel;
        t.raised = 0xFF000000 | raised;
        t.accent = 0xFF000000 | accent;
        return t;
    }

    static Theme now(Context c) {
        if (now == null) load(c);
        return now;
    }

    /** What lies behind every page: the picture of the theme, darkened, or its color. */
    static Drawable backdrop() {
        return nowPicture == null ? new ColorDrawable(Look.BACKGROUND) : new Picture(nowPicture);
    }

    /** Whether covers may color the background now. */
    static boolean tints() { return now == null || now.coverColors && nowPicture == null; }

    static boolean pictured() { return nowPicture != null; }

    /** Shows the wallpaper clearly, or faded behind a list. */
    static void clear(View behind, boolean clear) {
        if (!(behind.getBackground() instanceof Picture)) return;
        final Picture p = (Picture) behind.getBackground();
        final int from = p.shade, to = clear ? p.least : FADED;
        if (from == to) return;
        Motion.run(behind, 200, new Motion.Step() {
            @Override
            public void at(float t) {
                p.shade = Math.round(from + (to - from) * t);
                p.invalidateSelf();
            }
        });
    }

    private static final int USUAL = 0xB8, FADED = 0xE0;

    private static final class Picture extends Drawable {
        private final Bitmap picture;
        /** How much black lies over it, and the least that keeps white words readable on it. */
        private int shade = USUAL;
        private final int least;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);

        Picture(Bitmap b) {
            picture = b;
            // The brightest tenth of the picture counts.
            Bitmap small = Bitmap.createScaledBitmap(b, 16, 16, true);
            float[] all = new float[256];
            for (int i = 0; i < 256; i++) {
                int c = small.getPixel(i % 16, i / 16);
                all[i] = (0.3f * Color.red(c) + 0.59f * Color.green(c) + 0.11f * Color.blue(c)) / 255;
            }
            java.util.Arrays.sort(all);
            float bright = Math.max(0.01f, all[230]);
            least = Math.round(255 * Math.max(0.15f, Math.min(0.72f, 1 - 0.34f / bright)));
        }

        @Override
        public void draw(Canvas c) {
            float w = getBounds().width(), h = getBounds().height();
            float k = Math.max(w / picture.getWidth(), h / picture.getHeight());
            Matrix m = new Matrix();
            m.setScale(k, k);
            m.postTranslate((w - picture.getWidth() * k) / 2, (h - picture.getHeight() * k) / 2);
            c.drawBitmap(picture, m, paint);
            // Dark enough for the words, even on a white picture.
            c.drawColor(shade << 24);
        }

        @Override
        public void setAlpha(int a) {}

        @Override
        public void setColorFilter(ColorFilter f) {}

        @Override
        public int getOpacity() { return PixelFormat.OPAQUE; }
    }

    static List<Theme> own() {
        List<Theme> l = new ArrayList<Theme>();
        for (Theme t : OWN) l.add(t);
        return l;
    }

    /** The themes to choose from: the app's own, then those on the stick. Not on the main thread. */
    static List<Theme> all(Context c) {
        List<Theme> l = own();
        for (File f : Stick.files(c, Stick.THEMES, ".theme", ".txt")) {
            try {
                if (f.length() > LARGEST) continue;
                String name = f.getName().substring(0, f.getName().lastIndexOf('.'));
                Theme t = read(Lyrics.plainText(Lyrics.readAll(f), false), name, f.getParentFile());
                if (t != null) l.add(t);
            } catch (IOException gone) {
                // The stick was pulled out.
            }
        }
        return l;
    }

    /** Null when the text names no color at all. */
    static Theme read(String text, String name, File folder) {
        Theme t = own(name, 0x0E1217, 0x19202A, 0x263140, 0x7CC4FF);
        t.source = text;
        boolean panel = false, raised = false, any = false;
        for (String line : text.split("[\r\n]+")) {
            int is = line.indexOf('=');
            if (is < 0) continue;
            String key = line.substring(0, is).trim().toLowerCase(Locale.US), value = line.substring(is + 1).trim();
            if (key.equals("name") && !value.isEmpty()) t.name = value;
            else if (key.equals("corners")) t.corners = number(value);
            else if (key.equals("covercolors")) t.coverColors = !value.matches("(?i)off|no|false|0");
            else if (key.equals("picture") && !value.isEmpty() && !value.contains("/") && !value.contains("\\")) t.picture = new File(folder, value);
            else {
                int color;
                try {
                    color = 0xFF000000 | Color.parseColor(value.startsWith("#") ? value : "#" + value);
                } catch (RuntimeException notAColor) {
                    continue;
                }
                any = true;
                if (key.equals("background")) t.background = color;
                else if (key.equals("panel")) panel = (t.panel = color) != 0;
                else if (key.equals("raised")) raised = (t.raised = color) != 0;
                else if (key.equals("text")) t.text = color;
                else if (key.equals("soft")) t.soft = color;
                else if (key.equals("accent")) t.accent = color;
            }
        }
        if (!any) return null;
        t.background = dark(t.background, 0.16f);
        t.panel = dark(panel ? t.panel : lighter(t.background, 0.06f), 0.24f);
        t.raised = dark(raised ? t.raised : lighter(t.background, 0.14f), 0.34f);
        // Words must stay readable, whatever the file says.
        if (contrast(t.text, t.raised) < 4.5f) t.text = 0xFFF1F4F7;
        if (contrast(t.soft, t.panel) < 3.5f) t.soft = 0xFFB4BEC9;
        if (contrast(t.accent, t.background) < 3f) t.accent = 0xFF7CC4FF;
        return t;
    }

    private static float number(String s) {
        try {
            return Math.max(0, Math.min(2, Float.parseFloat(s)));
        } catch (NumberFormatException e) {
            return 1;
        }
    }

    private static int dark(int color, float most) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        // Blue looks darker than green of the same strength, but this keeps every one low.
        hsv[2] = Math.min(hsv[2], most);
        return Color.HSVToColor(hsv);
    }

    private static int lighter(int color, float by) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[2] = Math.min(1, hsv[2] + by);
        return Color.HSVToColor(hsv);
    }

    private static float light(int color) {
        double sum = 0;
        double[] parts = {Color.red(color) / 255.0, Color.green(color) / 255.0, Color.blue(color) / 255.0}, share = {0.2126, 0.7152, 0.0722};
        for (int i = 0; i < 3; i++) sum += share[i] * (parts[i] <= 0.03928 ? parts[i] / 12.92 : Math.pow((parts[i] + 0.055) / 1.055, 2.4));
        return (float) sum;
    }

    static float contrast(int a, int b) {
        float x = light(a), y = light(b);
        return (Math.max(x, y) + 0.05f) / (Math.min(x, y) + 0.05f);
    }

    // ---- The chosen one ------------------------------------------------------------------

    private static void load(Context c) {
        SharedPreferences p = c.getSharedPreferences("look", Context.MODE_PRIVATE);
        String name = p.getString("theme", OWN[0].name), text = p.getString("themeText", null);
        Theme t = null;
        if (text != null) t = read(text, name, c.getFilesDir());
        else for (Theme o : OWN) if (o.name.equals(name)) t = o;
        now = t == null ? OWN[0] : t;
        File f = pictureFile(c);
        nowPicture = hasWallpaper(c) ? decode(wallpaperFile(c)) : null;
        if (nowPicture == null && text != null && f.isFile()) nowPicture = decode(f);
    }

    private static File pictureFile(Context c) { return new File(c.getFilesDir(), "theme-picture"); }

    /** Keeps a copy, so a theme from the stick stays when the stick is out. */
    void choose(Context c) {
        File f = pictureFile(c);
        f.delete();
        if (picture != null && picture.isFile() && picture.length() < 12 << 20) {
            try {
                InputStream in = new FileInputStream(picture);
                FileOutputStream out = new FileOutputStream(f);
                try {
                    byte[] b = new byte[16384];
                    for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                } finally {
                    in.close();
                    out.close();
                }
            } catch (IOException e) {
                f.delete();
            }
        }
        c.getSharedPreferences("look", Context.MODE_PRIVATE).edit().putString("theme", name)
                .putString("themeText", source).putInt("accent", Look.THEME_ACCENT).apply();
        load(c);
    }

    private static Bitmap decode(File f) {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(f.getPath(), o);
        o.inSampleSize = 1;
        while (Math.min(o.outWidth / 2, o.outHeight) / (o.inSampleSize * 2) >= 600) o.inSampleSize *= 2;
        o.inJustDecodeBounds = false;
        try {
            return BitmapFactory.decodeFile(f.getPath(), o);
        } catch (OutOfMemoryError tooBig) {
            return null;
        }
    }
}
