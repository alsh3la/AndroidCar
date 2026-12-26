package app.btplus.remote;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.Proxy;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** The car's unit on the network. CarServer in the car app describes the requests. Not for the main thread. */
final class Car {
    static final int PORT = 8787;
    private static final int CONNECT_MS = 3000, READ_MS = 20000, KNOCK_MS = 700, AT_ONCE = 48;

    /** What the car answered. */
    static final class Answer {
        final int status;
        final byte[] body;

        Answer(int status, byte[] body) {
            this.status = status;
            this.body = body;
        }

        boolean ok() { return status == 200; }

        JSONObject json() {
            try {
                return new JSONObject(new String(body, "UTF-8"));
            } catch (JSONException none) {
                return new JSONObject();
            } catch (java.io.UnsupportedEncodingException never) {
                return new JSONObject();
            }
        }
    }

    interface Progress {
        void sent(long bytes);
    }

    private final SharedPreferences prefs;

    Car(Context c) { prefs = c.getSharedPreferences("car", Context.MODE_PRIVATE); }

    boolean paired() { return prefs.contains("token"); }

    /** Host and port, or null before the car was found. */
    String host() { return prefs.getString("host", null); }

    void setHost(String host) { prefs.edit().putString("host", host).apply(); }

    void forget() { prefs.edit().remove("token").apply(); }

    // ---- Finding ---------------------------------------------------------------------------

    /** Adds the usual port to an address that a person typed, or returns null if it can't be one. */
    static String address(String typed) {
        String s = typed.trim();
        if (!s.matches("[A-Za-z0-9.-]+(:\\d{1,5})?")) return null;
        return s.indexOf(':') < 0 ? s + ":" + PORT : s;
    }

    /** Asks every address near this phone for the car. Null when it isn't there. */
    static String find() {
        final AtomicReference<String> found = new AtomicReference<String>();
        ExecutorService knocks = Executors.newFixedThreadPool(AT_ONCE);
        for (final String a : near()) {
            knocks.execute(new Runnable() {
                @Override
                public void run() {
                    if (found.get() == null && isCar(a + ":" + PORT, KNOCK_MS)) found.compareAndSet(null, a + ":" + PORT);
                }
            });
        }
        knocks.shutdown();
        try {
            for (int i = 0; i < 100 && found.get() == null && !knocks.awaitTermination(100, TimeUnit.MILLISECONDS); i++) { /* goes on */ }
        } catch (InterruptedException stop) {
            Thread.currentThread().interrupt();
        }
        knocks.shutdownNow();
        return found.get();
    }

    private static List<String> near() {
        List<String> all = new ArrayList<String>();
        // Both apps can be on one device, such as in a simulator.
        all.add("127.0.0.1");
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                // Only the hotspot, Wi-Fi and cables, never the network of the phone company.
                if (!n.isUp() || !n.getName().matches("(wlan|swlan|softap|ap|eth|rndis|usb|bt-pan|bnep|br).*")) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    String own = a.getHostAddress(), start = own.substring(0, own.lastIndexOf('.') + 1);
                    for (int i = 1; i < 255; i++) if (!all.contains(start + i)) all.add(start + i);
                }
            }
        } catch (IOException offline) {
            // Then there is only this device.
        }
        return all;
    }

    static boolean isCar(String host, int patience) {
        try {
            Answer a = ask(host, null, "GET", "/hello", null, 0, patience, null);
            return a.ok() && "Bluetooth+".equals(a.json().optString("app"));
        } catch (IOException nobody) {
            return false;
        }
    }

    /** True when the code was right. */
    boolean pair(String host, String code) throws IOException {
        Answer a = ask(host, null, "POST", "/pair?code=" + in(code), null, 0, CONNECT_MS, null);
        String token = a.json().optString("token");
        if (!a.ok() || token.isEmpty()) return false;
        prefs.edit().putString("host", host).putString("token", token).apply();
        return true;
    }

    // ---- Asking ----------------------------------------------------------------------------

    static String in(String words) {
        try {
            return URLEncoder.encode(words, "UTF-8");
        } catch (java.io.UnsupportedEncodingException never) {
            throw new IllegalStateException(never);
        }
    }

    Answer get(String path) throws IOException { return ask("GET", path, null, 0, null); }

    Answer post(String path) throws IOException { return ask("POST", path, null, 0, null); }

    Answer put(String path, byte[] body) throws IOException { return ask("PUT", path, new ByteArrayInputStream(body), body.length, null); }

    Answer put(String path, InputStream body, long length, Progress p) throws IOException { return ask("PUT", path, body, length, p); }

    private Answer ask(String method, String path, InputStream body, long length, Progress p) throws IOException {
        String host = host(), token = prefs.getString("token", null);
        if (host == null || token == null) throw new IOException("not paired");
        return ask(host, token, method, path, body, length, CONNECT_MS, p);
    }

    private static Answer ask(String host, String token, String method, String path, InputStream body, long length, int patience, Progress p) throws IOException {
        // The car is on the phone's own network, so a proxy could never reach it.
        HttpURLConnection c = (HttpURLConnection) new URL("http://" + host + path).openConnection(Proxy.NO_PROXY);
        try {
            c.setRequestMethod(method);
            c.setConnectTimeout(patience);
            c.setReadTimeout(patience < CONNECT_MS ? 2 * patience : READ_MS);
            // The token must never follow to another address.
            c.setInstanceFollowRedirects(false);
            c.setUseCaches(false);
            if (token != null) c.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                c.setDoOutput(true);
                c.setFixedLengthStreamingMode(length);
                OutputStream out = c.getOutputStream();
                copy(body, out, p);
                out.close();
            }
            int status = c.getResponseCode();
            InputStream in = status < 400 ? c.getInputStream() : c.getErrorStream();
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            if (in != null) copy(in, all, null);
            return new Answer(status, all.toByteArray());
        } finally {
            c.disconnect();
        }
    }

    private static void copy(InputStream in, OutputStream out, Progress p) throws IOException {
        byte[] b = new byte[65536];
        long all = 0;
        for (int n; (n = in.read(b)) > 0; ) {
            out.write(b, 0, n);
            all += n;
            if (p != null) p.sent(all);
        }
    }
}
