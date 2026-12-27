package app.btplus.remote;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkProperties;
import android.net.Network;
import android.net.RouteInfo;

import android.os.SystemClock;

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
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/** The car's unit on the network. CarServer in the car app describes the requests. Not for the main thread. */
final class Car {
    static final int PORT = 8787;
    private static final int CONNECT_MS = 3000, READ_MS = 20000, PRESS_MS = 8000, KNOCK_MS = 700, AT_ONCE = 48;

    /** What the car answered. */
    static final class Answer {
        final int status;
        final byte[] body;
        /** What the car calls the file in it, or null. */
        final String name;

        Answer(int status, byte[] body, String name) {
            this.status = status;
            this.body = body;
            this.name = name;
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

    private static ConnectivityManager networks;

    Car(Context c) {
        prefs = c.getSharedPreferences("car", Context.MODE_PRIVATE);
        networks = (ConnectivityManager) c.getApplicationContext().getSystemService(Context.CONNECTIVITY_SERVICE);
    }

    /**
     * Opens it over the network that the car is on. On a Wi-Fi without internet, Android sends
     * everything else over mobile data, where the car can't be reached.
     */
    private static HttpURLConnection open(URL u) throws IOException {
        if (networks != null && u.getHost().matches("[0-9.]+") && !u.getHost().startsWith("127.")) {
            try {
                InetAddress car = InetAddress.getByName(u.getHost());
                for (Network n : networks.getAllNetworks()) {
                    LinkProperties p = networks.getLinkProperties(n);
                    if (p == null) continue;
                    for (RouteInfo r : p.getRoutes()) {
                        if (!r.isDefaultRoute() && r.matches(car)) return (HttpURLConnection) n.openConnection(u, Proxy.NO_PROXY);
                    }
                }
            } catch (RuntimeException refused) {
                // Then the usual way.
            }
        }
        // The car is on the phone's own network, so a proxy could never reach it.
        return (HttpURLConnection) u.openConnection(Proxy.NO_PROXY);
    }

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

    /**
     * Sends a press until the car answers, for as long as somebody still expects it. The number in it
     * lets the car count it once. Returns null when the car didn't get it.
     */
    Answer press(String path, boolean again) {
        long until = SystemClock.elapsedRealtime() + PRESS_MS;
        String numbered = path + "&n=" + UUID.randomUUID();
        for (int tries = 1; ; tries++) {
            try {
                return ask("POST", numbered, null, 0, null);
            } catch (IOException lost) {
                if (!again || SystemClock.elapsedRealtime() > until) return null;
            }
            // It may have a new address.
            String now = tries == 2 ? find() : null;
            if (now != null) setHost(now);
            SystemClock.sleep(400);
        }
    }

    Answer put(String path, byte[] body) throws IOException { return ask("PUT", path, new ByteArrayInputStream(body), body.length, null); }

    Answer put(String path, InputStream body, long length, Progress p) throws IOException { return ask("PUT", path, body, length, p); }

    private Answer ask(String method, String path, InputStream body, long length, Progress p) throws IOException {
        String host = host(), token = prefs.getString("token", null);
        if (host == null || token == null) throw new IOException("not paired");
        return ask(host, token, method, path, body, length, CONNECT_MS, p);
    }

    private static Answer ask(String host, String token, String method, String path, InputStream body, long length, int patience, Progress p) throws IOException {
        HttpURLConnection c = open(new URL("http://" + host + path));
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
            String about = c.getHeaderField("Content-Disposition");
            int from = about == null ? -1 : about.indexOf("filename=\""), to = about == null ? -1 : about.lastIndexOf('"');
            return new Answer(status, all.toByteArray(), from >= 0 && to > from + 10 ? about.substring(from + 10, to) : null);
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
