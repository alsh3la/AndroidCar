package app.btplus.car;

import android.os.SystemClock;
import android.util.Base64;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.nio.charset.Charset;
import java.security.SecureRandom;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * A line to a message service that speaks MQTT over a WebSocket, which is what a web page can use too.
 * It listens to one topic and can say something on others. It comes back by itself after a break.
 */
final class GuestLine extends Thread {
    interface Ear {
        void message(String text);

        void changed();
    }

    private static final Charset UTF = Charset.forName("UTF-8");
    private static final int CONNECT_MS = 10000, QUIET_MS = 40000, LONGEST = 8192;
    private static final int CONNECT = 0x10, WELCOME = 2, PUBLISH = 0x30, SUBSCRIBE = 0x82, LISTENS = 9, PING = 0xC0;
    private static final int FRAME = 2, CLOSE = 8, ASK = 9, ANSWER = 10;

    private final String url, topic;
    private final Ear ear;
    private final SecureRandom random = new SecureRandom();
    private volatile boolean over, up;
    private volatile Socket socket;
    private InputStream in;
    private OutputStream out;
    /** What is left of the frame that is being read. */
    private long left;

    GuestLine(String url, String topic, Ear ear) {
        super("guest-line");
        setDaemon(true);
        this.url = url;
        this.topic = topic;
        this.ear = ear;
    }

    boolean up() { return up; }

    /** Can wait for the network, so not for the main thread. */
    void end() {
        over = true;
        close();
    }

    /** Lost when the line is down. Whoever asked asks again. */
    void say(String to, String text) {
        if (!up) return;
        try {
            ByteArrayOutputStream b = new ByteArrayOutputStream();
            words(b, to);
            b.write(text.getBytes(UTF));
            packet(PUBLISH, b.toByteArray());
        } catch (IOException gone) {
            close();
        }
    }

    @Override
    public void run() {
        int wait = 2000;
        while (!over) {
            try {
                open();
                packet(CONNECT, hello());
                while (!over) {
                    if (hear()) wait = 2000;
                }
            } catch (IOException gone) {
                // It tries again below.
            } catch (RuntimeException odd) {
                UsbLog.add("guest mode: " + odd.getClass().getSimpleName());
            }
            close();
            set(false);
            if (over) return;
            SystemClock.sleep(wait);
            wait = Math.min(30000, wait * 2);
        }
    }

    private void set(boolean yes) {
        if (up == yes) return;
        up = yes;
        ear.changed();
    }

    private void close() {
        Socket s = socket;
        try {
            if (s != null) s.close();
        } catch (IOException closed) {
            // Nothing left to close.
        }
    }

    // ---- The connection -----------------------------------------------------------------------------

    private void open() throws IOException {
        URI at = URI.create(url);
        try {
            connect(at, null);
        } catch (SSLException unknown) {
            close();
            SSLSocketFactory newer = Roots.factory();
            if (newer == null) throw unknown;
            connect(at, newer);
        }
        byte[] key = new byte[16];
        random.nextBytes(key);
        out.write(("GET " + at.getPath() + " HTTP/1.1\r\nHost: " + at.getHost() + ":" + at.getPort()
                + "\r\nUpgrade: websocket\r\nConnection: Upgrade\r\nSec-WebSocket-Version: 13\r\nSec-WebSocket-Protocol: mqtt\r\nSec-WebSocket-Key: "
                + Base64.encodeToString(key, Base64.NO_WRAP) + "\r\n\r\n").getBytes(UTF));
        out.flush();
        String first = line();
        if (!first.startsWith("HTTP/1.1 101")) throw new IOException("refused");
        while (!line().isEmpty()) if (over) throw new IOException("over");
        left = 0;
        socket.setSoTimeout(QUIET_MS);
    }

    private void connect(URI at, SSLSocketFactory newer) throws IOException {
        Socket s = new Socket();
        socket = s;
        if (over) throw new IOException("over");
        s.connect(new InetSocketAddress(at.getHost(), at.getPort()), CONNECT_MS);
        s.setSoTimeout(CONNECT_MS);
        if (at.getScheme().equals("wss")) {
            SSLSocketFactory f = newer != null ? newer : (SSLSocketFactory) SSLSocketFactory.getDefault();
            SSLSocket safe = (SSLSocket) f.createSocket(s, at.getHost(), at.getPort(), true);
            socket = safe;
            safe.startHandshake();
            if (!Updater.NAME.verify(at.getHost(), safe.getSession())) throw new IOException("another name");
            s = safe;
        }
        in = new BufferedInputStream(s.getInputStream());
        synchronized (this) {
            out = s.getOutputStream();
        }
    }

    private String line() throws IOException {
        StringBuilder s = new StringBuilder();
        for (int b; (b = in.read()) != '\n'; ) {
            if (b < 0 || s.length() > 2000) throw new EOFException();
            if (b != '\r') s.append((char) b);
        }
        return s.toString();
    }

    /** One frame. Those of a client have to be mixed with four random bytes. */
    private synchronized void frame(int kind, byte[] what) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(what.length + 8);
        b.write(0x80 | kind);
        if (what.length < 126) {
            b.write(0x80 | what.length);
        } else {
            b.write(0x80 | 126);
            b.write(what.length >> 8);
            b.write(what.length);
        }
        byte[] mix = new byte[4];
        random.nextBytes(mix);
        b.write(mix);
        for (int i = 0; i < what.length; i++) b.write(what[i] ^ mix[i & 3]);
        out.write(b.toByteArray());
        out.flush();
    }

    /** The next byte that the service says, across frames. */
    private int next() throws IOException {
        while (left == 0) {
            int first;
            for (int quiet = 0; ; ) {
                try {
                    first = in.read();
                    break;
                } catch (SocketTimeoutException nothing) {
                    // Without an answer to this either, the line is dead.
                    if (++quiet > 1) throw nothing;
                    packet(PING, new byte[0]);
                }
            }
            int second = in.read(), kind = first & 15;
            if (first < 0 || second < 0) throw new EOFException();
            long length = second & 127;
            if (length >= 126) {
                int more = length == 126 ? 2 : 8;
                length = 0;
                for (int i = 0; i < more; i++) length = length << 8 | must();
            }
            if (kind == CLOSE || length < 0) throw new EOFException();
            if (kind < CLOSE) {
                left = length;
                continue;
            }
            if (length > 125) throw new IOException("odd frame");
            byte[] b = new byte[(int) length];
            for (int i = 0; i < b.length; i++) b[i] = (byte) must();
            if (kind == ASK) frame(ANSWER, b);
        }
        left--;
        return must();
    }

    private int must() throws IOException {
        int b = in.read();
        if (b < 0) throw new EOFException();
        return b;
    }

    // ---- MQTT 3.1.1 -----------------------------------------------------------------------------------

    private static void words(ByteArrayOutputStream b, String s) throws IOException {
        byte[] w = s.getBytes(UTF);
        b.write(w.length >> 8);
        b.write(w.length);
        b.write(w);
    }

    private void packet(int kind, byte[] what) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(what.length + 5);
        b.write(kind);
        int n = what.length;
        do {
            b.write(n > 127 ? n % 128 | 128 : n);
            n /= 128;
        } while (n > 0);
        b.write(what);
        frame(FRAME, b.toByteArray());
    }

    private byte[] hello() throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        words(b, "MQTT");
        // Version 3.1.1, nothing kept from earlier, and quiet for 60 seconds at most.
        b.write(new byte[]{4, 2, 0, 60});
        words(b, "bp" + Long.toHexString(random.nextLong() >>> 8));
        return b.toByteArray();
    }

    /** One packet. True when it was the answer that the topic is heard now. */
    private boolean hear() throws IOException {
        int kind = next(), length = 0;
        for (int shift = 0, b = 128; (b & 128) != 0; shift += 7) {
            if (shift > 21) throw new IOException("odd packet");
            b = next();
            length |= (b & 127) << shift;
        }
        if (length > LONGEST) throw new IOException("too long");
        byte[] b = new byte[length];
        for (int i = 0; i < length; i++) b[i] = (byte) next();
        if (kind >> 4 == WELCOME) {
            if (length < 2 || b[1] != 0) throw new IOException("not welcome");
            ByteArrayOutputStream s = new ByteArrayOutputStream();
            s.write(0);
            s.write(1);
            words(s, topic);
            s.write(0);
            packet(SUBSCRIBE, s.toByteArray());
        } else if (kind >> 4 == LISTENS) {
            if (length < 3 || (b[2] & 128) != 0) throw new IOException("not heard");
            set(true);
            return true;
        } else if (kind >> 4 == PUBLISH >> 4 && length > 2) {
            int at = 2 + ((b[0] & 255) << 8 | b[1] & 255) + ((kind & 6) != 0 ? 2 : 0);
            if (at < length) ear.message(new String(b, at, length - at, UTF));
        }
        return false;
    }
}
