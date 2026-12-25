package app.btplus.car;

import android.util.Base64;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads the names and the cover of a FLAC file itself. Android's own reader misses the cover when an ID3 tag
 * stands in front of the song, or when the picture is kept among the names, as some tag editors do.
 */
final class Flac {
    private static final int NAMES = 4, PICTURE = 6, FRONT = 3, MOST_BLOCKS = 128;

    /** KEY and value, in the order of the file. */
    final List<String[]> names = new ArrayList<String[]>();
    private byte[] picture;
    private boolean front;

    private Flac() {}

    static boolean is(File f) { return f.getName().toLowerCase(Locale.US).endsWith(".flac"); }

    /** Null when this isn't FLAC inside. Without the pictures it reads much less. */
    static Flac read(File song, boolean pictures) throws IOException {
        RandomAccessFile f = new RandomAccessFile(song, "r");
        try {
            byte[] h = new byte[10];
            f.readFully(h);
            long at = 0;
            if (h[0] == 'I' && h[1] == 'D' && h[2] == '3') {
                at = 10 + ((h[6] & 127) << 21 | (h[7] & 127) << 14 | (h[8] & 127) << 7 | h[9] & 127);
                if ((h[5] & 0x10) != 0) at += 10;
            }
            f.seek(at);
            if (f.readInt() != 0x664C6143) return null;
            Flac flac = new Flac();
            try {
                flac.blocks(f, pictures);
            } catch (EOFException cut) {
                // What came before the damage still counts.
            }
            return flac;
        } finally {
            f.close();
        }
    }

    private void blocks(RandomAccessFile f, boolean pictures) throws IOException {
        for (int i = 0; i < MOST_BLOCKS; i++) {
            int kind = f.readUnsignedByte(), size = f.readUnsignedByte() << 16 | f.readUnsignedShort();
            long next = f.getFilePointer() + size;
            if (next > f.length()) throw new EOFException();
            if ((kind & 127) == NAMES || pictures && !front && (kind & 127) == PICTURE) {
                byte[] d = new byte[size];
                f.readFully(d);
                if ((kind & 127) == NAMES) names(d, pictures);
                else picture(d);
            }
            if ((kind & 128) != 0) return;
            f.seek(next);
        }
    }

    private void names(byte[] d, boolean pictures) throws IOException {
        if (d.length < 8) return;
        long at = 4 + little(d, 0);
        if (at + 4 > d.length) return;
        long count = little(d, (int) at);
        at += 4;
        for (long i = 0; i < count && at + 4 <= d.length; i++) {
            long n = little(d, (int) at);
            at += 4;
            if (at + n > d.length) return;
            String s = new String(d, (int) at, (int) n, "UTF-8");
            at += n;
            int is = s.indexOf('=');
            if (is <= 0) continue;
            String key = s.substring(0, is).trim().toUpperCase(Locale.US), value = s.substring(is + 1);
            if (!key.equals("METADATA_BLOCK_PICTURE") && !key.equals("COVERART")) {
                names.add(new String[]{key, value});
            } else if (pictures && !front) {
                try {
                    byte[] b = Base64.decode(value, Base64.DEFAULT);
                    if (key.equals("COVERART")) take(b, 0, b.length, false);
                    else picture(b);
                } catch (IllegalArgumentException damaged) {
                    // Another picture may be fine.
                }
            }
        }
    }

    /** Kind, type of picture, description, four sizes, length and then the picture. */
    private void picture(byte[] d) {
        if (d.length < 8) return;
        boolean isFront = big(d, 0) == FRONT;
        long at = 8 + big(d, 4);
        if (at + 4 <= d.length) at += 4 + big(d, (int) at) + 16;
        if (at + 4 <= d.length) {
            long n = big(d, (int) at);
            at += 4;
            if (n > 0 && at + n <= d.length && starts(d, (int) at)) {
                take(d, (int) at, (int) n, isFront);
                return;
            }
        }
        // Some editors write a wrong length. The picture itself is easy to recognize.
        for (int i = 8; i < d.length - 8; i++) {
            if (starts(d, i)) {
                take(d, i, d.length - i, isFront);
                return;
            }
        }
    }

    private void take(byte[] d, int from, int length, boolean isFront) {
        if (length <= 0 || picture != null && !isFront) return;
        picture = new byte[length];
        System.arraycopy(d, from, picture, 0, length);
        front = isFront;
    }

    /** JPEG, PNG or WebP. */
    private static boolean starts(byte[] d, int at) {
        if (at + 12 > d.length) return false;
        return (d[at] & 255) == 0xFF && (d[at + 1] & 255) == 0xD8 && (d[at + 2] & 255) == 0xFF
                || (d[at] & 255) == 0x89 && d[at + 1] == 'P' && d[at + 2] == 'N' && d[at + 3] == 'G'
                || d[at] == 'R' && d[at + 1] == 'I' && d[at + 2] == 'F' && d[at + 3] == 'F' && d[at + 8] == 'W' && d[at + 9] == 'E';
    }

    /** The front cover, or else any picture, or null. */
    byte[] picture() { return picture; }

    /** The first value of this name, or null. */
    String name(String key) {
        for (String[] n : names) if (n[0].equals(key) && !n[1].trim().isEmpty()) return n[1].trim();
        return null;
    }

    private static long little(byte[] b, int at) {
        return (b[at] & 255 | (b[at + 1] & 255) << 8 | (b[at + 2] & 255) << 16 | (b[at + 3] & 255) << 24) & 0xFFFFFFFFL;
    }

    private static long big(byte[] b, int at) {
        return ((b[at] & 255) << 24 | (b[at + 1] & 255) << 16 | (b[at + 2] & 255) << 8 | b[at + 3] & 255) & 0xFFFFFFFFL;
    }
}
