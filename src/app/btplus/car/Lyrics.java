package app.btplus.car;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The words of a song, from a .lrc file beside it or from inside the file: MP3 (ID3), FLAC and
 * M4A. Android has no call for this, so the tags are read here.
 */
final class Lyrics {
    private static final int LARGEST_TAG = 24 << 20, LARGEST_TEXT = 1 << 20;
    private static final Charset UTF8 = Charset.forName("UTF-8"), LATIN = Charset.forName("ISO-8859-1");
    private static final Pattern STAMP = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern OFFSET = Pattern.compile("(?i)\\[offset:\\s*([+-]?\\d+)\\s*\\]");

    static final class Line implements Comparable<Line> {
        final long at;
        final String words;

        Line(long at, String words) {
            this.at = at;
            this.words = words;
        }

        @Override
        public int compareTo(Line o) { return at < o.at ? -1 : at > o.at ? 1 : 0; }
    }

    final List<Line> lines;
    /** True when each line has a time, so the words can follow the song. */
    final boolean timed;

    private Lyrics(List<Line> lines, boolean timed) {
        this.lines = lines;
        this.timed = timed;
    }

    /** The line to show at a moment, or -1 before the first one. */
    int lineAt(long ms) {
        int found = -1;
        for (int i = 0; i < lines.size() && lines.get(i).at <= ms; i++) found = i;
        return found;
    }

    /** Blocking. Null when the song has no lyrics or can't be read. */
    static Lyrics of(File song) {
        Lyrics best = null;
        try {
            String path = song.getPath();
            int dot = path.lastIndexOf('.');
            File beside = new File((dot > 0 ? path.substring(0, dot) : path) + ".lrc");
            if (beside.isFile() && beside.length() < LARGEST_TEXT) best = parse(plainText(readAll(beside), false));
        } catch (Exception unreadable) {
            // Try inside the song.
        }
        if (best != null && best.timed) return best;
        try {
            for (Lyrics l : inside(song)) {
                if (best == null || l.timed && !best.timed) best = l;
            }
        } catch (Exception broken) {
            // A damaged tag: what was found so far has to do.
        }
        return best;
    }

    private static List<Lyrics> inside(File song) throws IOException {
        RandomAccessFile f = new RandomAccessFile(song, "r");
        try {
            byte[] h = new byte[12];
            f.readFully(h);
            String start = new String(h, LATIN);
            if (start.startsWith("ID3")) {
                int size = synchsafe(h, 6);
                List<Lyrics> found = id3(f, h[3], h[5], size);
                if (!found.isEmpty()) return found;
                // Some FLAC files carry an ID3 tag in front.
                f.seek(10L + size);
                byte[] next = new byte[4];
                if (f.read(next) == 4 && "fLaC".equals(new String(next, LATIN))) return flac(f);
                return found;
            }
            if (start.startsWith("fLaC")) {
                f.seek(4);
                return flac(f);
            }
            List<Lyrics> found = new ArrayList<Lyrics>();
            if (start.startsWith("ftyp", 4)) mp4(f, 0, f.length(), 0, found);
            return found;
        } finally {
            f.close();
        }
    }

    // ---- MP3 -----------------------------------------------------------------------------

    private static List<Lyrics> id3(RandomAccessFile f, int version, int flags, int size) throws IOException {
        List<Lyrics> found = new ArrayList<Lyrics>();
        if (version < 2 || version > 4 || size <= 0 || size > LARGEST_TAG) return found;
        f.seek(10);
        byte[] tag = new byte[(int) Math.min(size, f.length() - 10)];
        f.readFully(tag);
        if ((flags & 0x80) != 0 && version < 4) tag = undoUnsync(tag, 0, tag.length);
        int at = 0;
        if ((flags & 0x40) != 0 && version > 2) at = version == 4 ? synchsafe(tag, 0) : 4 + plain(tag, 0, 4);
        int head = version == 2 ? 6 : 10, letters = version == 2 ? 3 : 4;
        while (at >= 0 && at + head <= tag.length && tag[at] != 0) {
            String id = new String(tag, at, letters, LATIN);
            int length = version == 4 ? synchsafe(tag, at + 4) : plain(tag, at + letters, letters);
            if (version == 4 && !frameFollows(tag, at + head + length)) {
                // iTunes once wrote these sizes the old way.
                int old = plain(tag, at + 4, 4);
                if (frameFollows(tag, at + head + old)) length = old;
            }
            int from = at + head, to = from + length;
            if (length < 0 || to > tag.length) break;
            boolean packed = version == 3 && (tag[at + 9] & 0xC0) != 0 || version == 4 && (tag[at + 9] & 0x0C) != 0;
            if (!packed && (id.equals("USLT") || id.equals("ULT") || id.equals("SYLT") || id.equals("SLT") || id.startsWith("TXX"))) {
                if (version == 4 && (tag[at + 9] & 1) != 0) from += 4;
                byte[] d = version == 4 && (tag[at + 9] & 2) != 0 ? undoUnsync(tag, from, to) : java.util.Arrays.copyOfRange(tag, from, to);
                Lyrics l = null;
                try {
                    l = id.startsWith("U") ? words(d) : id.startsWith("S") ? timedWords(d) : ownField(d);
                } catch (RuntimeException broken) {
                    // The next frame may be fine.
                }
                if (l != null) found.add(l);
            }
            at = to;
        }
        return found;
    }

    private static boolean frameFollows(byte[] tag, int at) {
        if (at == tag.length) return true;
        if (at < 0 || at + 4 > tag.length) return false;
        if (tag[at] == 0) return true;
        for (int i = at; i < at + 4; i++) if (!(tag[i] >= 'A' && tag[i] <= 'Z' || tag[i] >= '0' && tag[i] <= '9')) return false;
        return true;
    }

    /** Encoding, language, a description, then the text. */
    private static Lyrics words(byte[] d) {
        String language = new String(d, 1, 3, LATIN);
        int text = afterText(d, 4, d[0]);
        return parse(decode(d, text, d.length, d[0], language));
    }

    /** Encoding, language, kind of time, kind of text, a description, then text and time in turn. */
    private static Lyrics timedWords(byte[] d) {
        if (d[4] != 2) return null; // Counts frames, not milliseconds.
        String language = new String(d, 1, 3, LATIN);
        int at = afterText(d, 6, d[0]);
        List<Line> lines = new ArrayList<Line>();
        StringBuilder now = new StringBuilder();
        long since = 0;
        while (at < d.length) {
            int next = afterText(d, at, d[0]);
            if (next + 4 > d.length) break;
            String part = decode(d, at, next, d[0], language);
            long time = plain(d, next, 4) & 0xFFFFFFFFL;
            // Some files give a time to each syllable: a new line starts with a line break.
            boolean fresh = part.startsWith("\n") || part.startsWith("\r");
            if (now.length() > 0 && (fresh || time - since > 8000 || part.indexOf(' ') > 0)) {
                lines.add(new Line(since, now.toString().trim()));
                now.setLength(0);
            }
            if (now.length() == 0) since = time;
            now.append(part.replaceAll("[\r\n\0]", ""));
            at = next + 4;
        }
        if (now.length() > 0) lines.add(new Line(since, now.toString().trim()));
        return lines.isEmpty() ? null : new Lyrics(lines, true);
    }

    /** A field with a name of its own, which some programs use for lyrics. */
    private static Lyrics ownField(byte[] d) {
        int text = afterText(d, 1, d[0]);
        String name = decode(d, 1, text, d[0], "").toUpperCase(Locale.US);
        return name.contains("LYRICS") ? parse(decode(d, text, d.length, d[0], "")) : null;
    }

    /** The place after a text that ends with a zero, which is two bytes in the wide encodings. */
    private static int afterText(byte[] d, int at, int encoding) {
        if (encoding == 1 || encoding == 2) {
            for (int i = at; i + 1 < d.length; i += 2) if (d[i] == 0 && d[i + 1] == 0) return i + 2;
        } else {
            for (int i = at; i < d.length; i++) if (d[i] == 0) return i + 1;
        }
        return d.length;
    }

    private static String decode(byte[] d, int from, int to, int encoding, String language) {
        byte[] part = java.util.Arrays.copyOfRange(d, from, to);
        String s;
        if (encoding == 1 || encoding == 2) {
            boolean marked = part.length > 1 && (part[0] == -1 && part[1] == -2 || part[0] == -2 && part[1] == -1);
            s = new String(part, Charset.forName(marked ? "UTF-16" : encoding == 1 ? "UTF-16LE" : "UTF-16BE"));
        } else {
            s = encoding == 3 ? new String(part, UTF8) : plainText(part, "ara".equalsIgnoreCase(language));
        }
        return s.replace("\0", "").replace("\uFEFF", "");
    }

    /** Text of an unknown encoding. Old Arabic files use Windows' own one. */
    static String plainText(byte[] b, boolean arabic) {
        if (b.length > 1 && (b[0] == -1 && b[1] == -2 || b[0] == -2 && b[1] == -1)) return new String(b, Charset.forName("UTF-16"));
        try {
            return UTF8.newDecoder().decode(ByteBuffer.wrap(b)).toString().replace("\uFEFF", "");
        } catch (CharacterCodingException notUtf8) {
            return new String(b, arabic ? Charset.forName("windows-1256") : LATIN);
        }
    }

    private static byte[] undoUnsync(byte[] b, int from, int to) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(to - from);
        for (int i = from; i < to; i++) {
            out.write(b[i]);
            if (b[i] == -1 && i + 1 < to && b[i + 1] == 0) i++;
        }
        return out.toByteArray();
    }

    private static int synchsafe(byte[] b, int at) {
        return (b[at] & 0x7F) << 21 | (b[at + 1] & 0x7F) << 14 | (b[at + 2] & 0x7F) << 7 | b[at + 3] & 0x7F;
    }

    private static int plain(byte[] b, int at, int count) {
        int n = 0;
        for (int i = 0; i < count; i++) n = n << 8 | b[at + i] & 255;
        return n;
    }

    // ---- FLAC and M4A --------------------------------------------------------------------

    private static List<Lyrics> flac(RandomAccessFile f) throws IOException {
        List<Lyrics> found = new ArrayList<Lyrics>();
        for (int block = 0; block < 128; block++) {
            int kind = f.readUnsignedByte(), size = f.readUnsignedByte() << 16 | f.readUnsignedShort();
            if ((kind & 127) == 4) {
                byte[] d = new byte[size];
                f.readFully(d);
                int at = 4 + little(d, 0), count = little(d, at);
                at += 4;
                for (int i = 0; i < count && at + 4 <= d.length; i++) {
                    int n = little(d, at);
                    String s = new String(d, at + 4, n, UTF8);
                    at += 4 + n;
                    int is = s.indexOf('=');
                    if (is > 0 && s.substring(0, is).toUpperCase(Locale.US).contains("LYRICS")) {
                        Lyrics l = parse(s.substring(is + 1));
                        if (l != null) found.add(l);
                    }
                }
                return found;
            }
            f.skipBytes(size);
            if ((kind & 128) != 0) break;
        }
        return found;
    }

    private static int little(byte[] b, int at) {
        return b[at] & 255 | (b[at + 1] & 255) << 8 | (b[at + 2] & 255) << 16 | (b[at + 3] & 255) << 24;
    }

    /** Walks down moov, udta, meta and ilst to the lyrics. */
    private static void mp4(RandomAccessFile f, long from, long to, int depth, List<Lyrics> found) throws IOException {
        for (long at = from; at + 8 <= to; ) {
            f.seek(at);
            long size = f.readInt() & 0xFFFFFFFFL;
            byte[] n = new byte[4];
            f.readFully(n);
            String name = new String(n, LATIN);
            int head = 8;
            if (size == 1) {
                size = f.readLong();
                head = 16;
            } else if (size == 0) {
                size = to - at;
            }
            if (size < head || at + size > to) return;
            if (name.equals("moov") || name.equals("udta") || name.equals("ilst") || name.equals("\u00A9lyr")) {
                mp4(f, at + head, at + size, depth + 1, found);
            } else if (name.equals("meta")) {
                mp4(f, at + head + 4, at + size, depth + 1, found);
            } else if (name.equals("data") && depth == 5 && size - 16 < LARGEST_TEXT) {
                // Depth 5 is inside the lyrics: other fields are not walked into.
                f.seek(at + 16);
                byte[] d = new byte[(int) size - 16];
                f.readFully(d);
                Lyrics l = parse(new String(d, UTF8));
                if (l != null) found.add(l);
            }
            at += size;
        }
    }

    // ---- Text ----------------------------------------------------------------------------

    /** Reads lines with times such as [01:23.45], or plain lines when there are none. */
    static Lyrics parse(String text) {
        if (text == null || text.trim().isEmpty()) return null;
        String[] all = text.replace("\r\n", "\n").replace('\r', '\n').split("\n");
        long offset = 0;
        List<Line> lines = new ArrayList<Line>(), simple = new ArrayList<Line>();
        for (String s : all) {
            Matcher o = OFFSET.matcher(s);
            if (o.find()) {
                offset = Long.parseLong(o.group(1).replace("+", ""));
                continue;
            }
            Matcher m = STAMP.matcher(s);
            List<Long> times = new ArrayList<Long>();
            int end = 0;
            while (m.find() && s.substring(end, m.start()).trim().isEmpty()) {
                String part = m.group(3) == null ? "0" : m.group(3);
                long ms = Long.parseLong(part) * (part.length() == 1 ? 100 : part.length() == 2 ? 10 : 1);
                times.add(Long.parseLong(m.group(1)) * 60000 + Long.parseLong(m.group(2)) * 1000 + ms);
                end = m.end();
            }
            String words = s.substring(end).replaceAll("<\\d+:\\d+(?:[.:]\\d+)?>", "").trim();
            for (long t : times) lines.add(new Line(t, words));
            // Skips headings such as [ar:Name].
            if (times.isEmpty() && !words.matches("\\[[a-zA-Z#]+:.*\\]")) simple.add(new Line(0, words));
        }
        if (lines.isEmpty()) return simple.isEmpty() ? null : new Lyrics(simple, false);
        List<Line> moved = new ArrayList<Line>();
        for (Line l : lines) moved.add(new Line(Math.max(0, l.at - offset), l.words));
        Collections.sort(moved);
        return new Lyrics(moved, true);
    }

    static byte[] readAll(File f) throws IOException {
        if (f.length() > LARGEST_TEXT) throw new IOException("too big");
        byte[] b = new byte[(int) f.length()];
        InputStream in = new FileInputStream(f);
        try {
            for (int at = 0, n; at < b.length; at += n) if ((n = in.read(b, at, b.length - at)) < 0) throw new EOFException();
        } finally {
            in.close();
        }
        return b;
    }
}
