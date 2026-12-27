package app.btplus.car;

import android.graphics.Bitmap;

import java.util.Arrays;

/** Makes a QR code from a short text: up to 106 bytes, with room to repair about 15 percent of it. */
final class Qr {
    /** For versions 1 to 6: the data and repair bytes of one block, and how many blocks there are. */
    private static final int[] DATA = {16, 28, 44, 32, 43, 27}, REPAIR = {10, 16, 26, 18, 24, 16}, BLOCKS = {1, 1, 1, 2, 2, 4};

    private final int size, version;
    private final boolean[][] dark, taken;

    private Qr(int version) {
        this.version = version;
        size = version * 4 + 17;
        dark = new boolean[size][size];
        taken = new boolean[size][size];
    }

    /** True where a square is dark, by row and column. */
    static boolean[][] of(byte[] text) {
        int v = 1;
        while (v <= DATA.length && DATA[v - 1] * BLOCKS[v - 1] < text.length + 2) v++;
        if (v > DATA.length) throw new IllegalArgumentException("too long");
        byte[] all = bytes(text, v);
        Qr best = null;
        int least = Integer.MAX_VALUE;
        for (int mask = 0; mask < 8; mask++) {
            Qr q = new Qr(v);
            q.frame(mask);
            q.fill(all, mask);
            int bad = q.penalty();
            if (bad >= least) continue;
            least = bad;
            best = q;
        }
        return best.dark;
    }

    /** With the white edge that scanners need. */
    static Bitmap picture(String text, int width) {
        boolean[][] dark = of(text.getBytes(java.nio.charset.Charset.forName("UTF-8")));
        int n = dark.length + 8, one = Math.max(1, width / n), all = n * one;
        int[] line = new int[all];
        Bitmap b = Bitmap.createBitmap(all, all, Bitmap.Config.RGB_565);
        for (int y = 0; y < all; y++) {
            int row = y / one - 4;
            for (int x = 0; x < all; x++) {
                int column = x / one - 4;
                boolean on = row >= 0 && column >= 0 && row < dark.length && column < dark.length && dark[row][column];
                line[x] = on ? 0xFF000000 : 0xFFFFFFFF;
            }
            b.setPixels(line, 0, all, 0, y, all, 1);
        }
        return b;
    }

    // ---- The bytes ---------------------------------------------------------------------------

    private static byte[] bytes(byte[] text, int v) {
        int data = DATA[v - 1], repair = REPAIR[v - 1], blocks = BLOCKS[v - 1];
        byte[] in = new byte[data * blocks];
        // Four bits for "bytes", eight for the length, the text, and four zeros.
        in[0] = (byte) (0x40 | text.length >> 4);
        in[1] = (byte) (text.length << 4);
        for (int i = 0; i < text.length; i++) {
            in[i + 1] |= (text[i] & 255) >> 4;
            in[i + 2] = (byte) (text[i] << 4);
        }
        for (int i = text.length + 2, k = 0; i < in.length; i++, k++) in[i] = (byte) (k % 2 == 0 ? 0xEC : 0x11);
        byte[] out = new byte[(data + repair) * blocks];
        int[] factors = factors(repair);
        for (int b = 0; b < blocks; b++) {
            byte[] one = Arrays.copyOfRange(in, b * data, (b + 1) * data), rest = rest(one, factors);
            for (int i = 0; i < data; i++) out[i * blocks + b] = one[i];
            for (int i = 0; i < repair; i++) out[(data + i) * blocks + b] = rest[i];
        }
        return out;
    }

    private static int times(int a, int b) {
        int r = 0;
        for (int i = 7; i >= 0; i--) {
            r = r << 1 ^ (r >>> 7) * 0x11D;
            r ^= (b >>> i & 1) * a;
        }
        return r;
    }

    private static int[] factors(int degree) {
        int[] f = new int[degree];
        f[degree - 1] = 1;
        int root = 1;
        for (int i = 0; i < degree; i++) {
            for (int j = 0; j < degree; j++) {
                f[j] = times(f[j], root);
                if (j + 1 < degree) f[j] ^= f[j + 1];
            }
            root = times(root, 2);
        }
        return f;
    }

    private static byte[] rest(byte[] data, int[] factors) {
        byte[] r = new byte[factors.length];
        for (byte b : data) {
            int f = (b ^ r[0]) & 255;
            System.arraycopy(r, 1, r, 0, r.length - 1);
            r[r.length - 1] = 0;
            for (int i = 0; i < r.length; i++) r[i] ^= (byte) times(factors[i], f);
        }
        return r;
    }

    // ---- The picture --------------------------------------------------------------------------

    private void set(int row, int column, boolean on) {
        dark[row][column] = on;
        taken[row][column] = true;
    }

    private void frame(int mask) {
        for (int i = 0; i < size; i++) {
            set(6, i, i % 2 == 0);
            set(i, 6, i % 2 == 0);
        }
        corner(3, 3);
        corner(3, size - 4);
        corner(size - 4, 3);
        if (version > 1) {
            int at = version * 4 + 10;
            for (int y = -2; y <= 2; y++) for (int x = -2; x <= 2; x++) set(at + y, at + x, Math.max(Math.abs(x), Math.abs(y)) != 1);
        }
        // Which mask is used, twice. The level of repair is the zero in front of it.
        int rest = mask;
        for (int i = 0; i < 10; i++) rest = rest << 1 ^ (rest >>> 9) * 0x537;
        int bits = (mask << 10 | rest) ^ 0x5412;
        for (int i = 0; i < 15; i++) {
            boolean on = (bits >>> i & 1) != 0;
            if (i < 6) set(i, 8, on);
            else if (i < 8) set(i + 1, 8, on);
            else if (i == 8) set(8, 7, on);
            else set(8, 14 - i, on);
            if (i < 8) set(8, size - 1 - i, on);
            else set(size - 15 + i, 8, on);
        }
        set(size - 8, 8, true);
    }

    private void corner(int row, int column) {
        for (int y = -4; y <= 4; y++) {
            for (int x = -4; x <= 4; x++) {
                int r = row + y, c = column + x, far = Math.max(Math.abs(x), Math.abs(y));
                if (r >= 0 && c >= 0 && r < size && c < size) set(r, c, far != 2 && far != 4);
            }
        }
    }

    private void fill(byte[] all, int mask) {
        int bit = 0;
        for (int right = size - 1; right >= 1; right -= 2) {
            if (right == 6) right = 5;
            for (int k = 0; k < size; k++) {
                boolean up = (right + 1 & 2) == 0;
                int row = up ? size - 1 - k : k;
                for (int c = right; c > right - 2; c--) {
                    if (taken[row][c]) continue;
                    boolean on = bit < all.length * 8 && (all[bit >>> 3] >>> 7 - (bit & 7) & 1) != 0;
                    bit++;
                    dark[row][c] = on ^ masked(mask, row, c);
                }
            }
        }
    }

    private static boolean masked(int mask, int y, int x) {
        switch (mask) {
            case 0: return (x + y) % 2 == 0;
            case 1: return y % 2 == 0;
            case 2: return x % 3 == 0;
            case 3: return (x + y) % 3 == 0;
            case 4: return (x / 3 + y / 2) % 2 == 0;
            case 5: return x * y % 2 + x * y % 3 == 0;
            case 6: return (x * y % 2 + x * y % 3) % 2 == 0;
            default: return ((x + y) % 2 + x * y % 3) % 2 == 0;
        }
    }

    /** Long lines and squares of one color are hard to read. */
    private int penalty() {
        int bad = 0, on = 0;
        for (int turned = 0; turned < 2; turned++) {
            for (int a = 0; a < size; a++) {
                int run = 0;
                boolean last = false;
                for (int b = 0; b < size; b++) {
                    boolean d = turned == 0 ? dark[a][b] : dark[b][a];
                    run = b > 0 && d == last ? run + 1 : 1;
                    last = d;
                    if (run == 5) bad += 3;
                    else if (run > 5) bad++;
                }
            }
        }
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                if (dark[y][x]) on++;
                if (y > 0 && x > 0 && dark[y][x] == dark[y - 1][x] && dark[y][x] == dark[y][x - 1] && dark[y][x] == dark[y - 1][x - 1]) bad += 3;
            }
        }
        return bad + Math.abs(on * 20 - size * size * 10) / (size * size) * 10;
    }
}
