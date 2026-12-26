package app.btplus.car;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/**
 * Tells where an MP3 really goes on after a move. Android looks the place up in a small table of
 * the file that has only 256 steps, and then counts on from the time that was asked for. The sound
 * can be a second away from that, and with it the lyrics.
 */
final class Mp3Clock {
    private static final int[] KBITS_1 = {0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0},
            KBITS_2 = {0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0}, RATES = {44100, 48000, 32000, 0};
    /** An hour and more. Longer files keep Android's time. */
    private static final int MOST_FRAMES = 200000;

    private final RandomAccessFile in;
    private final long size;
    private final byte[] part = new byte[1 << 16];
    private long partAt = -1;
    private int partLength;

    private int length, samples, rate, xing;

    private Mp3Clock(RandomAccessFile in) throws IOException {
        this.in = in;
        size = in.length();
    }

    /** Blocking. How much later than asked for the song goes on, in ms. 0 when that isn't known. */
    static long shift(File f, long ms) {
        if (!f.getName().toLowerCase(java.util.Locale.US).endsWith(".mp3")) return 0;
        try {
            RandomAccessFile in = new RandomAccessFile(f, "r");
            try {
                return new Mp3Clock(in).shift(ms);
            } finally {
                in.close();
            }
        } catch (IOException gone) {
            return 0;
        }
    }

    private long shift(long ms) throws IOException {
        long first = 0;
        while (at(first) == 'I' && at(first + 1) == 'D' && at(first + 2) == '3') {
            first += 10 + ((at(first + 6) & 127) << 21 | (at(first + 7) & 127) << 14 | (at(first + 8) & 127) << 7 | at(first + 9) & 127);
        }
        if (!frame(first)) return 0;
        long table = first + 4 + xing;
        boolean known = word(table) == 0x58696E67 || word(table) == 0x496E666F; // "Xing" or "Info"
        // All three parts are needed: the number of frames, the bytes and the table.
        if (!known || (word(table + 4) & 7) != 7) return 0;
        double all = word(table + 8) * (double) samples * 1000 / rate, percent = ms * 100.0 / all;
        long bytes = word(table + 12) & 0xFFFFFFFFL;
        if (all <= 0 || percent <= 0 || percent >= 100) return 0;
        int step = (int) percent;
        double from = step == 0 ? 0 : at(table + 16 + step), to = step < 99 ? at(table + 17 + step) : 256;
        long place = first + (long) ((from + (to - from) * (percent - step)) / 256 * bytes);

        // The frame with the table holds no sound, so the first one after it is at 0.
        long p = first + length;
        for (int i = 0; i < MOST_FRAMES; i++) {
            if (p >= place) return Math.round(i * (double) samples * 1000 / rate) - ms;
            if (!frame(p)) return 0;
            p += length;
        }
        return 0;
    }

    /** Reads the head of a frame. */
    private boolean frame(long p) throws IOException {
        int h = word(p);
        int version = h >>> 19 & 3, bits = h >>> 12 & 15;
        if (h >>> 21 != 0x7FF || version == 1 || (h >>> 17 & 3) != 1 || bits == 0 || bits == 15 || (h >>> 10 & 3) == 3) return false;
        boolean one = version == 3, mono = (h >>> 6 & 3) == 3;
        rate = RATES[h >>> 10 & 3] >> (one ? 0 : version == 2 ? 1 : 2);
        samples = one ? 1152 : 576;
        length = (one ? KBITS_1 : KBITS_2)[bits] * 1000 * (samples / 8) / rate + (h >>> 9 & 1);
        xing = one ? mono ? 17 : 32 : mono ? 9 : 17;
        return true;
    }

    private int word(long p) throws IOException { return at(p) << 24 | at(p + 1) << 16 | at(p + 2) << 8 | at(p + 3); }

    private int at(long p) throws IOException {
        if (p < 0 || p >= size) return 0;
        if (partAt < 0 || p < partAt || p >= partAt + partLength) {
            in.seek(p);
            partAt = p;
            partLength = Math.max(0, in.read(part));
            if (partLength == 0) return 0;
        }
        return part[(int) (p - partAt)] & 255;
    }
}
