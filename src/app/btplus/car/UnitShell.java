package app.btplus.car;

import android.content.Context;
import android.util.Base64;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAKeyGenParameterSpec;

import javax.crypto.Cipher;

/**
 * Runs a command through the unit's own debugging service, as a computer would with adb, but from
 * the unit itself. Android asks the person on the screen before it lets the app in.
 */
final class UnitShell {
    static final int PORT = 5555;
    private static final int CONNECT = 0x4e584e43, AUTH = 0x48545541, OPEN = 0x4e45504f,
            OKAY = 0x59414b4f, CLOSE = 0x45534c43, WRITE = 0x45545257;
    private static final int TOKEN = 1, SIGNATURE = 2, PUBLIC_KEY = 3;
    private static final int VERSION = 0x01000000, MOST_DATA = 4096, KEY_BITS = 2048, PUBLIC_EXPONENT = 65537, STREAM = 1;
    private static final int ANSWER_MS = 10000, PERSON_MS = 60000;
    /** Marks the signed token as a SHA-1 hash, as the PKCS #1 standard wants. */
    private static final byte[] SHA1_MARK = {0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e, 0x03,
            0x02, 0x1a, 0x05, 0x00, 0x04, 0x14};

    private UnitShell() {}

    /** Blocking. True when the debugging service takes connections. Needs no network. */
    static boolean ready() {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress("127.0.0.1", PORT), 1000);
            return true;
        } catch (IOException closed) {
            return false;
        } finally {
            close(s);
        }
    }

    /** Blocking, up to a minute while the person answers Android's question. */
    static String run(Context c, String command) throws IOException {
        Socket s = new Socket();
        try {
            s.connect(new InetSocketAddress("127.0.0.1", PORT), 2000);
            s.setSoTimeout(ANSWER_MS);
            DataInputStream in = new DataInputStream(s.getInputStream());
            OutputStream out = s.getOutputStream();
            signIn(s, in, out, key(c));
            send(out, OPEN, STREAM, 0, text("shell:" + command));
            ByteArrayOutputStream said = new ByteArrayOutputStream();
            while (true) {
                Packet p = read(in);
                if (p.command == WRITE) {
                    said.write(p.data);
                    send(out, OKAY, STREAM, p.first, new byte[0]);
                } else if (p.command == CLOSE) {
                    return said.toString("UTF-8").trim();
                }
            }
        } catch (GeneralSecurityException e) {
            throw new IOException("can't make a key: " + e.getMessage());
        } catch (RuntimeException e) {
            // Security code differs from unit to unit, and a crash here would hide the reason.
            throw new IOException("can't use the key: " + e);
        } finally {
            close(s);
        }
    }

    private static void signIn(Socket s, DataInputStream in, OutputStream out, RSAPrivateKey key)
            throws IOException, GeneralSecurityException {
        send(out, CONNECT, VERSION, MOST_DATA, text("host::"));
        boolean signed = false, asked = false;
        while (true) {
            Packet p;
            try {
                p = read(in);
            } catch (SocketTimeoutException e) {
                throw new IOException(asked ? "nobody tapped Allow" : "no answer");
            }
            if (p.command == CONNECT) {
                s.setSoTimeout(ANSWER_MS);
                return;
            }
            if (p.command != AUTH || p.first != TOKEN) continue;
            if (!signed) {
                signed = true;
                send(out, AUTH, SIGNATURE, 0, sign(key, p.data));
            } else if (!asked) {
                // The key is new to the unit, so Android now asks the person.
                asked = true;
                s.setSoTimeout(PERSON_MS);
                send(out, AUTH, PUBLIC_KEY, 0, text(publicKey(key) + " bluetooth-plus"));
            } else {
                throw new IOException("not allowed");
            }
        }
    }

    private static byte[] sign(RSAPrivateKey key, byte[] token) throws GeneralSecurityException {
        Cipher c = Cipher.getInstance("RSA/ECB/PKCS1Padding");
        c.init(Cipher.ENCRYPT_MODE, key);
        c.update(SHA1_MARK);
        return c.doFinal(token);
    }

    /** The key in the debugging service's own layout: sizes, then numbers with the low byte first. */
    static String publicKey(RSAPrivateKey key) {
        int bytes = KEY_BITS / 8;
        BigInteger n = key.getModulus(), word = BigInteger.ONE.shiftLeft(32);
        BigInteger r = BigInteger.ONE.shiftLeft(KEY_BITS);
        ByteBuffer b = ByteBuffer.allocate(12 + 2 * bytes).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(bytes / 4);
        b.putInt(word.subtract(n.mod(word).modInverse(word)).intValue());
        b.put(lowFirst(n, bytes));
        b.put(lowFirst(r.multiply(r).mod(n), bytes));
        b.putInt(PUBLIC_EXPONENT);
        return Base64.encodeToString(b.array(), Base64.NO_WRAP);
    }

    private static byte[] lowFirst(BigInteger n, int size) {
        byte[] high = n.toByteArray(), low = new byte[size];
        for (int i = 0; i < size && i < high.length; i++) low[i] = high[high.length - 1 - i];
        return low;
    }

    /** Kept in the app's private folder, so that the person is asked only once. */
    private static RSAPrivateKey key(Context c) throws IOException, GeneralSecurityException {
        File f = new File(c.getFilesDir(), "unit-shell-key");
        if (f.length() > 0) {
            byte[] saved = new byte[(int) f.length()];
            DataInputStream in = new DataInputStream(new FileInputStream(f));
            try {
                in.readFully(saved);
            } finally {
                in.close();
            }
            return (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(new PKCS8EncodedKeySpec(saved));
        }
        KeyPairGenerator g = KeyPairGenerator.getInstance("RSA");
        g.initialize(new RSAKeyGenParameterSpec(KEY_BITS, BigInteger.valueOf(PUBLIC_EXPONENT)));
        RSAPrivateKey made = (RSAPrivateKey) g.generateKeyPair().getPrivate();
        FileOutputStream out = new FileOutputStream(f);
        try {
            out.write(made.getEncoded());
        } finally {
            out.close();
        }
        return made;
    }

    private static byte[] text(String s) { return (s + "\0").getBytes(java.nio.charset.Charset.forName("UTF-8")); }

    private static final class Packet {
        int command, first;
        byte[] data;
    }

    private static void send(OutputStream out, int command, int a, int b, byte[] data) throws IOException {
        int sum = 0;
        for (byte x : data) sum += x & 255;
        ByteBuffer p = ByteBuffer.allocate(24 + data.length).order(ByteOrder.LITTLE_ENDIAN);
        p.putInt(command).putInt(a).putInt(b).putInt(data.length).putInt(sum).putInt(~command).put(data);
        out.write(p.array());
        out.flush();
    }

    private static Packet read(DataInputStream in) throws IOException {
        byte[] head = new byte[24];
        in.readFully(head);
        ByteBuffer h = ByteBuffer.wrap(head).order(ByteOrder.LITTLE_ENDIAN);
        Packet p = new Packet();
        p.command = h.getInt(0);
        p.first = h.getInt(4);
        int length = h.getInt(12);
        if (h.getInt(20) != ~p.command || length < 0 || length > 1 << 20) throw new IOException("unexpected answer");
        p.data = new byte[length];
        in.readFully(p.data);
        return p;
    }

    private static void close(Socket s) {
        try {
            s.close();
        } catch (IOException ignored) {
            // Nothing more to send.
        }
    }
}
