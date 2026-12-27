package app.btplus.car;

import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URLDecoder;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Takes covers and songs from the Grim app on the iPhone, over the hotspot or Wi-Fi that both are
 * on. Off until the person turns it on, and closed to phones that never entered the code.
 *
 * <pre>
 * GET  /hello                      who this is; the only answer without a token, next to:
 * POST /pair?code=123456           {"token": "..."}
 * GET  /log                        the log, the unit report and the answers on What's New, as one text file with a name
 * GET  /songs                      [{"name": "a.mp3", "size": 123}, ...] what was sent before
 * PUT  /songs?name=a.mp3           a song, as it is on the phone
 * PUT  /cover?title=...&artist=... the cover of a song that the phone plays over Bluetooth
 * PUT  /lyrics?title=...&artist=... its lyrics, as text with or without [mm:ss.xx] times
 * GET  /orders?title=...&artist=...  waits for what the person does here to the song that the phone
 *                                  plays: {"do": "seek", "ms": 61000}, or {} after a while.
 *                                  With &told=1 the name is also shown, because Bluetooth lacks it.
 *                                  Without a title nothing plays, and the phone only listens.
 *                                  Also {"do": "play", "id": "..."} and {"do": "library"}.
 *                                  &battery=83 and &charging=1 tell about the phone.
 * PUT  /videos?name=a.mp4          a video for the idle screen
 * GET  /movies                     {"free": bytes, "videos": [{"id": "..", "name": "..", "size": 1, "mine": true}], "now": {..}} all videos here;
 *                                  mine is what a phone sent, and now is what plays: id, name, at, length (ms), playing
 * PUT  /movies?name=a.mp4          a video to watch; it isn't used for the idle screen. DELETE /movies?id=.. removes one of mine
 * POST /watch?id=..                plays a video once; with do=toggle, stop, back or ahead instead, it steers the one on the screen
 * GET  /watch                      {"now": {..}} as in /movies, or {}. It doesn't read the stick, so it can be asked often
 * GET  /files?at=1A2B-3C4D/Music  {"open": true, "free": bytes, "items": [{"n": "a.mp3", "s": size, "t": changed, ms}, {"n": "Amr", "d": true}]}
 *                                  a folder on the USB stick; without at, the drives with their title. open: changes are allowed
 * GET  /file?at=..                 the file itself
 * PUT  /file?at=folder&name=..     saves a file there; 409 if the name is taken, unless replace=1
 * DELETE /file?at=..               deletes a file, or a folder with everything in it
 * POST /folder?at=folder&name=..   makes a folder; POST /rename?at=..&name=.. renames. For all changes 423 means that
 *                                  Android must allow them first; the question is then on this screen
 * POST /open?url=https://...       opens a web page here
 * POST /navigate?to=...&name=...    shows the way to an address or "latitude,longitude"; as=home or as=work saves it instead
 *                                  Answers {"route": "...", "name": "..."} when the person chose the phone for directions.
 *                                  With &saved=home or saved=work instead of a place, it goes there; 409 until that is set.
 * POST /turn?in=300+m&street=..&arrive=..&angle=90&kind=turn   the next turn of the phone's directions; kind is turn,
 *                                  roundabout or arrive. Answers {"stop": true} when they were stopped here. With &end=1 they are over.
 * GET  /clip, PUT /clip            the text that was copied here, or for here
 * PUT  /wallpaper                  a picture for behind the pages; POST /wallpaper?off=1 removes it
 * PUT  /today                      {"temp": "19°", "sky": "Clear", "icon": "sun", "events": [{"t": "..", "p": "place", "at": ms}]}
 *                                  for the welcome screen; the weather may be left out
 * GET  /lists                      ["name", ...] the playlists here; POST /play?list=name plays one, and without a name goes on
 * POST /location?lat=..&lon=..&acc=..&speed=..&course=..&alt=..   this unit's location; 409 until Android allows it
 *                                  Every answer to /orders can hold "car": [latitude, longitude, meters], where this unit is.
 * GET  /check?from=0               the songs that lack a title, artist, cover or lyrics, a few at a time; see SongCheck
 * GET  /playlists                  the songs and playlists here; see Playlists
 * PUT  /playlist?name=..           saves a playlist: ["1A2B-3C4D/Music/a.mp3", ...]. With &at=.. in place of that file,
 *                                  also under a new name. 409 if the name is taken. Answers {"at": ".."}. DELETE /file removes one
 * GET  /state                      what plays here; see Desk. GET /art is its cover as a JPEG, or 404
 * POST /press?do=toggle            also next, previous, shuffle, and seek with &ms=61000. With &n=.., a number of the
 *                                  phone's own for this press, it can be sent again safely when no answer came
 * POST /pick?at=1A2B-3C4D/Music/a.mp3  plays that song
 * PUT  /library                    the phone's own songs: [{"i": "id", "t": "title", "a": "artist"}, ...]
 * </pre>
 * Every other request has the header "Authorization: Bearer token".
 */
final class CarServer {
    static final int PORT = 8787;
    private static final String SERVICE = "_btplus._tcp";
    private static final int TIMEOUT_MS = 20000, WRONG_CODES = 5, MOST_PHONES = 8;
    private static final long LARGEST_COVER = 4 << 20, LARGEST_LYRICS = 1 << 20, LARGEST_CLIP = 256 << 10, LARGEST_LIBRARY = 4 << 20, LARGEST_FILE = (4L << 30) - 1, KEEP_FREE = 100L << 20;
    /** Requests of a phone that left can hang for minutes, and must not keep a new one waiting. */
    private static final int MOST_AT_ONCE = 32, MOST_PRESSES = 64;
    /** How often it looks for the phone's hotspot: at first often, because an iPhone shows it only for a while. */
    private static final long LOOK_MS = 15000, LOOK_LATER_MS = 60000, LOOK_OFTEN_MS = 5 * 60000;
    private static final long CHECK_MS = 5000, READ_AFTER_MS = 3000;

    private static CarServer instance;

    static CarServer get(Context c) {
        if (instance == null) instance = new CarServer(c.getApplicationContext());
        return instance;
    }

    private final Context context;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService workers = new ThreadPoolExecutor(0, MOST_AT_ONCE, 30, TimeUnit.SECONDS, new SynchronousQueue<Runnable>());
    /** The connections that are open now. */
    private final Set<Socket> talking = Collections.synchronizedSet(new HashSet<Socket>());
    private volatile ServerSocket socket;
    private volatile String problem;
    private String address;
    private NsdManager.RegistrationListener registration;
    private String code = newCode();
    private int wrong;
    private volatile int received;

    private final ClipboardManager clipboard;

    private CarServer(Context c) {
        context = c;
        clipboard = (ClipboardManager) c.getSystemService(Context.CLIPBOARD_SERVICE);
    }

    private SharedPreferences prefs() { return context.getSharedPreferences("car", Context.MODE_PRIVATE); }

    // ---- For Setup -----------------------------------------------------------------------

    boolean on() { return prefs().getBoolean("on", false); }

    void setOn(boolean on) {
        prefs().edit().putBoolean("on", on).apply();
        begin();
        LinkService.follow(context);
    }

    /** Keeps the link going behind other apps, and looks for the hotspot again and again. Experimental, so it can be turned off. */
    static boolean keeps(Context c) { return c.getSharedPreferences("car", Context.MODE_PRIVATE).getBoolean("keep", true); }

    void setKeeps(boolean on) {
        prefs().edit().putBoolean("keep", on).apply();
        hold(on && address != null);
        LinkService.follow(context);
    }

    synchronized String code() { return code; }
    int phones() { return tokens().size(); }
    int received() { return received; }
    String problem() { return problem; }
    /** This unit's address on the network, or null when it is on none. */
    String address() { return address; }

    void forgetPhones() {
        prefs().edit().remove("tokens").apply();
        Today.forget(context);
        Faces.clear(context);
        Voice.forget(context);
        library = null;
        redraw();
    }

    // ---- Start and stop ------------------------------------------------------------------

    /** Opens or closes, as Setup says. */
    void begin() {
        if (!on()) {
            close();
            return;
        }
        if (socket != null && !socket.isClosed()) return;
        try {
            final ServerSocket s = new ServerSocket(PORT);
            socket = s;
            problem = null;
            UsbLog.add("phone link on");
            new Thread("phone-link") {
                @Override
                public void run() { listen(s); }
            }.start();
        } catch (IOException taken) {
            problem = taken.getMessage();
            UsbLog.add("phone link failed: " + taken.getClass().getSimpleName());
        }
        main.removeCallbacks(check);
        if (socket != null) check.run();
        else main.postDelayed(check, CHECK_MS); // Tries again.
    }

    private void close() {
        main.removeCallbacks(check);
        withdraw();
        address = null;
        goneSince = 0;
        hold(false);
        ServerSocket s = socket;
        socket = null;
        synchronized (orders) {
            waiting = false;
            orders.notifyAll();
        }
        if (s == null) return;
        try {
            s.close();
        } catch (IOException ignored) {
            // It is closed either way.
        }
        PhoneGps.stop(context);
        UsbLog.add("phone link off");
    }

    /** The unit joins the hotspot at any time, and each time it can get another address. */
    private final Runnable check = new Runnable() {
        @Override
        public void run() {
            if (socket == null) {
                if (on()) begin();
                return;
            }
            String now = findAddress();
            if (now == null ? address != null : !now.equals(address)) {
                news(address, now);
                address = now;
                withdraw();
                // What was open went to the network before, and would only wait for nothing.
                hangUp();
                hold(now != null && keeps(context));
                if (now != null) announce(now);
            }
            if (now == null && keeps(context)) lookForPhone();
            main.postDelayed(this, CHECK_MS);
        }
    };

    private long goneSince, lookedAt;
    private WifiManager.WifiLock lock;

    private void news(String before, String now) {
        long t = SystemClock.elapsedRealtime();
        if (now == null) {
            goneSince = t;
            lookedAt = 0;
            UsbLog.add("phone link: the network is gone");
        } else if (before != null) {
            UsbLog.add("phone link: a new address");
        } else {
            UsbLog.add("phone link: on the network" + (goneSince == 0 ? "" : ", it was gone for " + (t - goneSince) / 1000 + " s") + signal());
            goneSince = 0;
        }
    }

    private String signal() {
        try {
            return ", signal " + wifi().getConnectionInfo().getRssi() + " dBm";
        } catch (RuntimeException unknown) {
            return "";
        }
    }

    private WifiManager wifi() { return (WifiManager) context.getSystemService(Context.WIFI_SERVICE); }

    /** Without this, the unit's Wi-Fi rests between two messages, which makes it slow and lets it miss some. */
    private void hold(boolean on) {
        try {
            if (on && lock == null) {
                lock = wifi().createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Bluetooth+");
                lock.setReferenceCounted(false);
                lock.acquire();
            } else if (!on && lock != null) {
                lock.release();
                lock = null;
            }
        } catch (RuntimeException refused) {
            lock = null;
            UsbLog.add("phone link: Wi-Fi can't be kept awake, " + refused.getClass().getSimpleName());
        }
    }

    /** Android itself looks more and more seldom. A Wi-Fi that the person turned off stays off. */
    private void lookForPhone() {
        long t = SystemClock.elapsedRealtime();
        if (goneSince == 0) goneSince = t;
        if (lookedAt != 0 && t - lookedAt < (t - goneSince < LOOK_OFTEN_MS ? LOOK_MS : LOOK_LATER_MS)) return;
        lookedAt = t;
        try {
            WifiManager w = wifi();
            if (w.isWifiEnabled() && w.startScan()) w.reconnect();
        } catch (RuntimeException refused) {
            UsbLog.add("Wi-Fi refused: " + refused.getClass().getSimpleName());
        }
    }

    /** Ends the connections that are open. */
    private void hangUp() {
        List<Socket> all;
        synchronized (talking) { all = new ArrayList<Socket>(talking); }
        for (Socket s : all) {
            try {
                s.close();
            } catch (IOException ignored) {
                // It is of no use any more.
            }
        }
    }

    private static String findAddress() {
        String other = null;
        try {
            for (NetworkInterface n : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                if (!n.isUp() || n.isLoopback()) continue;
                for (InetAddress a : Collections.list(n.getInetAddresses())) {
                    if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                    if (n.getName().startsWith("wlan")) return a.getHostAddress();
                    other = a.getHostAddress();
                }
            }
        } catch (Exception offline) {
            return null;
        }
        return other;
    }

    /** Tells the network, so that the phone finds this unit by itself. */
    private void announce(String at) {
        try {
            NsdServiceInfo i = new NsdServiceInfo();
            i.setServiceName("Bluetooth+");
            i.setServiceType(SERVICE);
            i.setPort(PORT);
            i.setAttribute("host", at);
            i.setAttribute("port", "" + PORT);
            NsdManager.RegistrationListener l = new NsdManager.RegistrationListener() {
                @Override
                public void onRegistrationFailed(NsdServiceInfo i, int why) { UsbLog.add("phone link not announced: " + why); }
                @Override
                public void onUnregistrationFailed(NsdServiceInfo i, int why) {}
                @Override
                public void onServiceRegistered(NsdServiceInfo i) { UsbLog.add("phone link announced"); }
                @Override
                public void onServiceUnregistered(NsdServiceInfo i) {}
            };
            ((NsdManager) context.getSystemService(Context.NSD_SERVICE)).registerService(i, NsdManager.PROTOCOL_DNS_SD, l);
            registration = l;
        } catch (RuntimeException noDiscovery) {
            // The phone also looks by itself, or the person types the address.
            UsbLog.add("phone link not announced: " + noDiscovery.getClass().getSimpleName());
        }
    }

    private void withdraw() {
        if (registration == null) return;
        try {
            ((NsdManager) context.getSystemService(Context.NSD_SERVICE)).unregisterService(registration);
        } catch (RuntimeException gone) {
            // It never got through.
        }
        registration = null;
    }

    // ---- Pairing -------------------------------------------------------------------------

    private static String newCode() { return String.format(Locale.US, "%06d", new SecureRandom().nextInt(1000000)); }

    private Set<String> tokens() { return new HashSet<String>(prefs().getStringSet("tokens", new HashSet<String>())); }

    /** A token for the right code, or null. A code works once, and not after a few wrong tries. */
    private synchronized String pair(String given) {
        if (!code.equals(given)) {
            if (++wrong >= WRONG_CODES) {
                code = newCode();
                wrong = 0;
            }
            return null;
        }
        code = newCode();
        wrong = 0;
        byte[] b = new byte[24];
        new SecureRandom().nextBytes(b);
        StringBuilder token = new StringBuilder();
        for (byte x : b) token.append(String.format(Locale.US, "%02x", x));
        Set<String> all = tokens();
        if (all.size() >= MOST_PHONES) all.clear();
        all.add(token.toString());
        prefs().edit().putStringSet("tokens", all).apply();
        UsbLog.add("phone link: a phone was paired");
        return token.toString();
    }

    // ---- Requests ------------------------------------------------------------------------

    private void listen(ServerSocket s) {
        while (socket == s) {
            try {
                final Socket phone = s.accept();
                try {
                    workers.execute(new Runnable() {
                        @Override
                        public void run() { serve(phone); }
                    });
                } catch (RejectedExecutionException tooMany) {
                    phone.close();
                }
            } catch (IOException closed) {
                if (s.isClosed()) return;
                // Nothing comes in while the unit has no room for a connection, so it doesn't try without a pause.
                SystemClock.sleep(200);
            }
        }
    }

    /** An answer that isn't "200 OK". */
    private static final class Refused extends IOException {
        final int status;

        Refused(int status, String why) {
            super(why);
            this.status = status;
        }
    }

    private void serve(Socket phone) {
        talking.add(phone);
        try {
            phone.setSoTimeout(TIMEOUT_MS);
            InputStream in = new BufferedInputStream(phone.getInputStream(), 65536);
            int status = 200;
            String answer;
            try {
                answer = answer(in, phone);
            } catch (org.json.JSONException notJson) {
                status = 400;
                answer = "{\"error\":\"not JSON\"}";
            } catch (Refused r) {
                status = r.status;
                // Unread data would cut the connection before the phone sees the answer.
                phone.setSoTimeout(500);
                try {
                    byte[] rest = new byte[65536];
                    for (int i = 0; i < 1024 && in.read(rest) >= 0; i++) { /* thrown away */ }
                } catch (IOException noMore) {
                    // Then the answer can go.
                }
                answer = new JSONObject().put("error", r.getMessage()).toString();
            }
            // A file has gone out already.
            if (answer != null) write(phone, status, answer);
        } catch (Exception broken) {
            // One that was closed here is no news.
            if (!phone.isClosed()) UsbLog.add("phone link: " + broken.getClass().getSimpleName());
        } finally {
            talking.remove(phone);
            try {
                phone.close();
            } catch (IOException ignored) {
                // Nothing more to send.
            }
        }
    }

    /** The newest presses, by the phone and its number for them. */
    private final java.util.LinkedHashSet<String> presses = new java.util.LinkedHashSet<String>();

    private boolean firstTime(String press) {
        synchronized (presses) {
            if (!presses.add(press)) return false;
            if (presses.size() > MOST_PRESSES) presses.remove(presses.iterator().next());
            return true;
        }
    }

    private static void write(Socket phone, int status, String answer) throws IOException {
        byte[] b = answer.getBytes("UTF-8");
        String head = "HTTP/1.1 " + status + (status == 200 ? " OK" : " Refused") + "\r\nContent-Type: application/json\r\nContent-Length: "
                + b.length + "\r\nConnection: close\r\n\r\n";
        phone.getOutputStream().write(head.getBytes("US-ASCII"));
        phone.getOutputStream().write(b);
        phone.getOutputStream().flush();
        phone.shutdownOutput();
    }

    private String answer(InputStream in, Socket phone) throws Exception {
        String[] first = line(in).split(" ");
        if (first.length < 3) throw new Refused(400, "not a request");
        Map<String, String> heads = new HashMap<String, String>();
        for (int i = 0; ; i++) {
            String l = line(in);
            if (l.isEmpty()) break;
            if (i > 60) throw new Refused(400, "too many headers");
            int colon = l.indexOf(':');
            if (colon > 0) heads.put(l.substring(0, colon).trim().toLowerCase(Locale.US), l.substring(colon + 1).trim());
        }
        int mark = first[1].indexOf('?');
        String what = first[0] + " " + (mark < 0 ? first[1] : first[1].substring(0, mark));
        Map<String, String> asked = new HashMap<String, String>();
        if (mark >= 0) {
            for (String p : first[1].substring(mark + 1).split("&")) {
                int is = p.indexOf('=');
                if (is > 0) asked.put(p.substring(0, is), URLDecoder.decode(p.substring(is + 1), "UTF-8"));
            }
        }
        long length = -1;
        try {
            if (heads.containsKey("content-length")) length = Long.parseLong(heads.get("content-length"));
        } catch (NumberFormatException wrongLength) {
            throw new Refused(400, "wrong length");
        }

        if (what.equals("GET /hello")) {
            return new JSONObject().put("app", "Bluetooth+").put("link", 1).toString();
        }
        if (what.equals("POST /pair")) {
            String token = pair(asked.get("code"));
            if (token == null) throw new Refused(403, "wrong code");
            return new JSONObject().put("token", token).toString();
        }
        String who = heads.get("authorization");
        if (who == null || !who.startsWith("Bearer ") || !tokens().contains(who.substring(7))) throw new Refused(401, "not paired");
        if (what.equals("GET /songs")) return songs();
        if (what.equals("GET /files")) return files(asked.get("at"));
        if (what.equals("GET /file")) {
            sendFile(phone, place(asked.get("at")));
            return null;
        }
        if (what.equals("GET /check")) {
            int from;
            try {
                from = asked.get("from") == null ? 0 : Integer.parseInt(asked.get("from"));
            } catch (NumberFormatException wrong) {
                throw new Refused(400, "from is a number");
            }
            return SongCheck.from(context, SongLibrary.get(context).songs(), from).toString();
        }
        if (what.equals("GET /state")) return Desk.state(context);
        if (what.equals("GET /log")) {
            UsbLog.begin(context);
            byte[] log = LogForPhone.text(context);
            java.io.OutputStream out = phone.getOutputStream();
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Disposition: attachment; filename=\"" + LogForPhone.name(context)
                    + "\"\r\nContent-Length: " + log.length + "\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
            out.write(log);
            out.flush();
            phone.shutdownOutput();
            UsbLog.add("log: sent to a phone, " + (log.length >> 10) + " KB");
            return null;
        }
        if (what.equals("GET /art")) {
            byte[] cover = Desk.cover(context);
            if (cover == null) throw new Refused(404, "no cover");
            java.io.OutputStream out = phone.getOutputStream();
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: image/jpeg\r\nContent-Length: " + cover.length + "\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
            out.write(cover);
            out.flush();
            phone.shutdownOutput();
            return null;
        }
        if (what.equals("POST /press")) {
            String press = asked.get("n") == null ? null : who.hashCode() + "/" + asked.get("n");
            if (press != null && !firstTime(press)) return "{}";
            boolean known;
            try {
                known = Desk.press(context, asked.get("do"), (long) number(asked, "ms", 0));
            } catch (Exception failed) {
                // The phone may send it again.
                synchronized (presses) { presses.remove(press); }
                throw failed;
            }
            if (!known) throw new Refused(400, "unknown");
            return "{}";
        }
        if (what.equals("POST /pick")) {
            if (asked.get("at") == null || !Desk.pick(context, asked.get("at"))) throw new Refused(404, "not there");
            return "{}";
        }
        if (what.equals("GET /playlists")) return Playlists.all(context, SongLibrary.get(context)).toString();
        if (what.equals("PUT /playlist")) {
            if (length < 0 || length > LARGEST_LIBRARY) throw new Refused(length < 0 ? 411 : 413, "wrong length");
            return new JSONObject().put("at", change(what, asked, in, length)).toString();
        }
        if (what.equals("PUT /file") || what.equals("DELETE /file") || what.equals("POST /folder") || what.equals("POST /rename")) {
            change(what, asked, in, length);
            return "{}";
        }
        if (what.equals("GET /watch")) return new JSONObject().putOpt("now", VideoScreen.now()).toString();
        if (what.equals("GET /movies")) return movies();
        if (what.equals("DELETE /movies")) {
            File f = Videos.byId(context, String.valueOf(asked.get("id")));
            if (f == null) throw new Refused(404, "no such video");
            if (!Videos.mayDelete(context, f)) throw new Refused(403, "not sent from a phone");
            if (!f.delete()) throw new Refused(409, "can't be deleted");
            return "{}";
        }
        if (what.equals("POST /watch")) {
            final String press = asked.get("do");
            if (press == null) {
                File f = Videos.byId(context, String.valueOf(asked.get("id")));
                if (f == null) throw new Refused(404, "no such video");
                Videos.ask(context, f);
            } else {
                main.post(new Runnable() {
                    @Override
                    public void run() { VideoScreen.press(press); }
                });
            }
            return "{}";
        }
        if (what.equals("POST /open")) {
            open(asked.get("url"));
            return "{}";
        }
        if (what.equals("POST /navigate")) {
            if (asked.containsKey("saved")) return goSaved(asked.get("saved"));
            return navigate(asked.get("to"), asked.get("name"), asked.get("as"));
        }
        if (what.equals("POST /turn")) return turn(asked);
        if (what.equals("GET /clip")) {
            CharSequence copied = clipboard != null && clipboard.hasPrimaryClip() ? clipboard.getPrimaryClip().getItemAt(0).coerceToText(context) : null;
            return new JSONObject().put("text", copied == null ? "" : copied.toString()).toString();
        }
        if (what.equals("GET /lists")) {
            JSONArray names = new JSONArray();
            for (SongLibrary.Playlist l : SongLibrary.get(context).playlists()) names.put(l.name);
            return names.toString();
        }
        if (what.equals("POST /play")) {
            playList(asked.get("list"));
            return "{}";
        }
        if (what.equals("POST /wallpaper")) {
            main.post(new Runnable() {
                @Override
                public void run() { Theme.removeWallpaper(context); }
            });
            return "{}";
        }
        if (what.equals("POST /location")) {
            locate(asked);
            return "{}";
        }
        if (what.equals("GET /orders")) {
            tellBattery(asked.get("battery"), asked.containsKey("charging"));
            return order(asked.get("title"), asked.get("artist"), asked.containsKey("told"));
        }
        if (what.equals("GET /voice")) return Voice.wishes(context);
        if (what.equals("GET /startsound")) return new JSONObject().put("seconds", StartSound.LIMIT_MS / 1000).putOpt("name", StartSound.name(context)).toString();
        if (what.equals("DELETE /startsound")) {
            StartSound.remove(context);
            redraw();
            return "{}";
        }
        if (what.equals("GET /faces")) return Faces.list(context);
        if (what.equals("DELETE /faces")) {
            if (asked.get("id") == null) Faces.clear(context);
            else Faces.remove(context, asked.get("id"));
            redraw();
            return "{}";
        }
        if (!what.startsWith("PUT ")) throw new Refused(404, "unknown");
        if (length <= 0) throw new Refused(411, "no length");
        if ("100-continue".equalsIgnoreCase(heads.get("expect"))) {
            phone.getOutputStream().write("HTTP/1.1 100 Continue\r\n\r\n".getBytes("US-ASCII"));
        }
        if (what.equals("PUT /cover")) {
            if (length > LARGEST_COVER) throw new Refused(413, "too big");
            String title = asked.get("title");
            if (title == null || title.isEmpty()) throw new Refused(400, "no title");
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) length);
            copy(in, out, length);
            if (!Covers.keep(context, title, asked.get("artist"), out.toByteArray())) throw new Refused(415, "not a picture");
            redraw();
            return "{}";
        }
        if (what.equals("PUT /wallpaper")) {
            if (length > LARGEST_COVER) throw new Refused(413, "too big");
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) length);
            copy(in, out, length);
            if (!Theme.keepWallpaper(context, out.toByteArray())) throw new Refused(415, "not a picture");
            main.post(new Runnable() {
                @Override
                public void run() { Theme.wallpaperChanged(context); }
            });
            return "{}";
        }
        if (what.equals("PUT /today")) {
            if (length > LARGEST_CLIP) throw new Refused(413, "too long");
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) length);
            copy(in, out, length);
            final JSONObject told = new JSONObject(new String(out.toByteArray(), "UTF-8"));
            main.post(new Runnable() {
                @Override
                public void run() {
                    try {
                        Today.keep(context, told);
                    } catch (org.json.JSONException never) {
                        // Only text and numbers go in.
                    }
                }
            });
            return "{}";
        }
        if (what.equals("PUT /voice")) {
            if (!Voice.isPart(asked.get("part")) || asked.get("v") == null) throw new Refused(400, "unknown part");
            if (length > LARGEST_LYRICS) throw new Refused(413, "too big");
            Voice.keep(context, asked.get("part"), asked.get("v"), in, length);
            return "{}";
        }
        if (what.equals("PUT /startsound")) {
            if (length > StartSound.LARGEST) throw new Refused(413, "too big");
            String name = asked.get("name");
            try {
                StartSound.keep(context, in, length, name == null ? "" : name);
            } catch (StartSound.Unplayable e) {
                throw new Refused(415, "can't play this");
            }
            AutoStart.watch(context);
            redraw();
            return "{}";
        }
        if (what.equals("PUT /faces")) {
            if (length > LARGEST_LYRICS) throw new Refused(413, "too big");
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) length);
            copy(in, out, length);
            // Numbers never go in the address, which could end up in a log.
            JSONObject o = new JSONObject(new String(out.toByteArray(), "UTF-8"));
            if (!Faces.isId(o.optString("id"))) throw new Refused(400, "no id");
            byte[] picture;
            try {
                picture = android.util.Base64.decode(o.getString("picture"), android.util.Base64.DEFAULT);
            } catch (IllegalArgumentException broken) {
                throw new Refused(415, "not a picture");
            }
            if (!Faces.keep(context, o.getString("id"), o.optString("v"), o.getJSONArray("numbers"), picture)) throw new Refused(415, "not a picture");
            redraw();
            return "{}";
        }
        if (what.equals("PUT /clip")) {
            if (length > LARGEST_CLIP) throw new Refused(413, "too long");
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) length);
            copy(in, out, length);
            final String text = new String(out.toByteArray(), "UTF-8");
            main.post(new Runnable() {
                @Override
                public void run() {
                    clipboard.setPrimaryClip(ClipData.newPlainText("iPhone", text));
                    Toast.makeText(context, Words.of("Copied from your iPhone. Hold a text field to paste."), Toast.LENGTH_LONG).show();
                }
            });
            return "{}";
        }
        if (what.equals("PUT /lyrics")) {
            if (length > LARGEST_LYRICS) throw new Refused(413, "too big");
            String title = asked.get("title");
            if (title == null || title.isEmpty()) throw new Refused(400, "no title");
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) length);
            copy(in, out, length);
            Covers.keepLyrics(context, title, asked.get("artist"), out.toByteArray());
            redraw();
            return "{}";
        }
        if (what.equals("PUT /library")) {
            if (length > LARGEST_LIBRARY) throw new Refused(413, "too big");
            ByteArrayOutputStream out = new ByteArrayOutputStream((int) length);
            copy(in, out, length);
            JSONArray a = new JSONArray(new String(out.toByteArray(), "UTF-8"));
            List<PhoneSong> l = new ArrayList<PhoneSong>();
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                l.add(new PhoneSong(o.getString("i"), o.getString("t"), o.optString("a")));
            }
            library = l;
            redraw();
            return "{}";
        }
        if (what.equals("PUT /videos")) {
            save(in, safeName(asked.get("name"), true), length, videoFolders(context));
            UsbLog.add("phone link: a video came, " + (length >> 10) + " KB");
            return "{}";
        }
        if (what.equals("PUT /movies")) {
            save(in, safeName(asked.get("name"), true), length, movieFolders(context));
            UsbLog.add("phone link: a video to watch came, " + (length >> 10) + " KB");
            return "{}";
        }
        if (what.equals("PUT /songs")) {
            save(in, safeName(asked.get("name"), false), length, folders(context));
            received++;
            UsbLog.add("phone link: a song came, " + (length >> 10) + " KB");
            main.removeCallbacks(readSongs);
            main.postDelayed(readSongs, READ_AFTER_MS);
            return "{}";
        }
        throw new Refused(404, "unknown");
    }

    private final Runnable show = new Runnable() {
        @Override
        public void run() { SongLibrary.get(context).coversChanged(); }
    };

    private void redraw() { main.post(show); }

    // ---- Battery and links -----------------------------------------------------------------

    private int battery = -1;
    private boolean charging;

    private void tellBattery(String percent, boolean charging) {
        int now = -1;
        try {
            if (percent != null) now = Math.max(0, Math.min(100, Integer.parseInt(percent)));
        } catch (NumberFormatException unknown) {
            // Then it isn't shown.
        }
        synchronized (orders) {
            boolean same = now == battery && charging == this.charging;
            battery = now;
            this.charging = charging;
            if (same) return;
        }
        redraw();
    }

    /** The phone's battery as text, or null when it isn't known now. */
    String battery() {
        synchronized (orders) {
            return battery < 0 || !listening() ? null : battery + "%" + (charging ? " +" : "");
        }
    }

    private void open(String url) throws IOException {
        // Only web pages: other links could start anything on this unit.
        if (url == null || !url.matches("(?i)https?://[^\\s]+")) throw new Refused(400, "not a web link");
        try {
            context.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException noBrowser) {
            throw new Refused(501, "no browser");
        }
        UsbLog.add("phone link: opened a web page");
    }

    // ---- Navigation ------------------------------------------------------------------------

    private String goSaved(String which) throws Exception {
        if (!Places.HOME.equals(which) && !Places.WORK.equals(which)) throw new Refused(400, "unknown");
        Places.Place p = Places.saved(context, which);
        if (p == null) throw new Refused(409, "not set");
        return go(p);
    }

    /** Starts the way there, or tells the phone to find it. */
    private String go(Places.Place p) throws Exception {
        if (Places.byPhone(context)) {
            Places.remember(context, p);
            redraw();
            return new JSONObject().put("route", p.to).put("name", p.name).toString();
        }
        if (!Places.go(context, p)) throw new Refused(501, "no map app");
        redraw();
        return "{}";
    }

    /** Asks the phone for the way. False when Grim isn't listening. */
    boolean route(Places.Place p) {
        synchronized (orders) {
            if (!listening()) return false;
            try {
                order = new JSONObject().put("do", "route").put("to", p.to).put("name", p.name);
            } catch (org.json.JSONException never) {
                return false;
            }
            orders.notifyAll();
        }
        UsbLog.add("phone link: asked for directions");
        return true;
    }

    private String turn(Map<String, String> asked) throws Exception {
        if (asked.containsKey("end")) {
            main.post(new Runnable() {
                @Override
                public void run() { Guide.phoneEnded(); }
            });
            return "{}";
        }
        if (Guide.takeStop()) return "{\"stop\":true}";
        final Guide.Turn t = new Guide.Turn();
        t.distance = brief(asked.get("in"));
        t.street = brief(asked.get("street"));
        t.arrival = brief(asked.get("arrive"));
        if (t.distance == null && t.street == null) throw new Refused(400, "no turn");
        String kind = asked.get("kind");
        t.sign = "arrive".equals(kind) ? SignIcon.alone(Signs.PIN, Look.TEXT, 240)
                : new TurnSign((float) Math.max(-180, Math.min(180, number(asked, "angle", 0))), "roundabout".equals(kind), Look.TEXT);
        t.source = Words.of("From your iPhone");
        main.post(new Runnable() {
            @Override
            public void run() { Guide.told(context, t); }
        });
        return "{}";
    }

    private static String brief(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        s = s.trim();
        return s.length() > 200 ? s.substring(0, 200) : s;
    }

    private void playList(String name) throws IOException {
        List<SongLibrary.Song> found = null;
        if (name != null && !name.trim().isEmpty()) {
            String wanted = SongLibrary.plain(name);
            for (SongLibrary.Playlist l : SongLibrary.get(context).playlists()) {
                if (SongLibrary.plain(l.name).equals(wanted)) found = l.songs;
            }
            if (found == null || found.isEmpty()) throw new Refused(409, "no such list");
        }
        final List<SongLibrary.Song> songs = found;
        main.post(new Runnable() {
            @Override
            public void run() {
                if (songs != null) SongPlayer.get(context).play(songs, 0);
                else if (!NowPlaying.playing(context)) NowPlaying.toggle(context);
            }
        });
    }

    private String navigate(String to, String name, String as) throws Exception {
        if (to == null || to.trim().isEmpty() || to.length() > 500) throw new Refused(400, "no place");
        Places.Place p = new Places.Place(name, to);
        if (to.matches("(?i)[a-z][a-z0-9+.-]*://.*")) {
            // Only Google's own app understands its links, so the place behind it is looked up.
            p = MapLink.find(to);
            if (p == null) {
                if (as != null) throw new Refused(400, "a link can't be saved");
                open(to);
                return "{}";
            }
        }
        if (Places.HOME.equals(as) || Places.WORK.equals(as)) Places.save(context, as, p);
        else if (as != null) throw new Refused(400, "unknown");
        else return go(p);
        redraw();
        return "{}";
    }

    private void locate(Map<String, String> asked) throws IOException {
        double lat = number(asked, "lat", Double.NaN), lon = number(asked, "lon", Double.NaN);
        if (!(Math.abs(lat) <= 90 && Math.abs(lon) <= 180)) throw new Refused(400, "no location");
        if (!PhoneGps.take(context, lat, lon, (float) number(asked, "acc", 50), (float) number(asked, "speed", -1),
                (float) number(asked, "course", -1), number(asked, "alt", 0))) {
            throw new Refused(409, "not allowed yet");
        }
    }

    private static double number(Map<String, String> asked, String key, double other) throws IOException {
        String s = asked.get(key);
        if (s == null) return other;
        try {
            double d = Double.parseDouble(s);
            if (!Double.isNaN(d) && !Double.isInfinite(d)) return d;
        } catch (NumberFormatException wrong) {
            // Refused below.
        }
        throw new Refused(400, "not a number");
    }

    // ---- What is done here to the phone's song ---------------------------------------------

    private static final long WAIT_MS = 20000, MOVING_WAIT_MS = 6000, AWAY_MS = 4000, PHONE_LEFT_MS = 60000;
    private final Object orders = new Object();
    /** Counts the requests that wait, because only the newest one is still heard by the phone. */
    private int newest;
    private boolean waiting;
    private long waitedAt;
    private String playingTitle, playingArtist;
    private boolean told;
    /** What the phone should do next, or null. */
    private JSONObject order;

    /** A song in Grim on the phone. */
    static final class PhoneSong {
        final String id, title, artist, words;

        PhoneSong(String id, String title, String artist) {
            this.id = id;
            this.title = title;
            this.artist = artist;
            words = SongLibrary.letters(title + " " + artist);
        }
    }

    /** Null until the phone sent it since this app started. */
    private volatile List<PhoneSong> library;

    /** The songs in Grim on the phone. Empty when no phone told them. */
    List<PhoneSong> library() {
        List<PhoneSong> l = library;
        return l == null || !on() ? Collections.<PhoneSong>emptyList() : l;
    }

    /** Plays a song on the phone. False when Grim isn't listening. */
    boolean play(PhoneSong s) {
        synchronized (orders) {
            if (!listening()) return false;
            try {
                order = new JSONObject().put("do", "play").put("id", s.id);
            } catch (org.json.JSONException never) {
                return false;
            }
            orders.notifyAll();
        }
        SongPlayer.get(context).pause();
        BtLink.get().expectPlaying();
        UsbLog.add("phone link: chose a song");
        return true;
    }

    /** Waits until the person does something here, or a while. */
    private String order(String title, String artist, boolean told) throws Exception {
        if (title != null && title.isEmpty()) title = null;
        synchronized (orders) {
            int me = ++newest;
            orders.notifyAll();
            boolean other = title == null ? playingTitle != null : !title.equals(playingTitle);
            // A place in the last song means nothing in this one.
            if (other && order != null && "seek".equals(order.optString("do"))) order = null;
            if (library == null && order == null) order = new JSONObject().put("do", "library");
            playingTitle = title;
            playingArtist = artist;
            this.told = told;
            waiting = true;
            if (other) redraw();
            main.removeCallbacks(phoneLeft);
            main.post(phoneCame);
            // A moving car tells its place more often, so that the parking spot is right.
            long until = System.currentTimeMillis() + (Whereabouts.moved() ? MOVING_WAIT_MS : WAIT_MS);
            while (me == newest && order == null && socket != null) {
                long left = until - System.currentTimeMillis();
                if (left <= 0) break;
                orders.wait(left);
            }
            if (me != newest) return "{}";
            waiting = false;
            waitedAt = System.currentTimeMillis();
            main.postDelayed(phoneLeft, PHONE_LEFT_MS);
            if (told) main.postDelayed(show, AWAY_MS + 200); // The name goes away with the phone.
            JSONObject now = order == null ? new JSONObject() : order;
            order = null;
            JSONArray here = Whereabouts.now();
            if (here != null) now.put("car", here);
            return now.toString();
        }
    }

    private final Runnable phoneCame = new Runnable() {
        @Override
        public void run() { Whereabouts.follow(context, true); }
    }, phoneLeft = new Runnable() {
        @Override
        public void run() { Whereabouts.follow(context, false); }
    };

    /** Between two requests the phone is still there. */
    private boolean listening() { return socket != null && (waiting || Math.abs(System.currentTimeMillis() - waitedAt) < AWAY_MS); }

    /** The name of a song that the phone can't send over Bluetooth, or null. */
    static String toldTitle() {
        CarServer s = instance;
        if (s == null) return null;
        synchronized (s.orders) {
            return s.told && s.playingTitle != null && s.listening() ? s.playingTitle : null;
        }
    }

    static String toldArtist() {
        CarServer s = instance;
        if (s == null) return null;
        synchronized (s.orders) {
            return s.playingArtist;
        }
    }

    /** Moves the phone's song when it is let go of, or null when Grim isn't playing the song that shows. */
    ProgressLine.Seeker seeker() {
        final BtLink bt = BtLink.get();
        if (!bt.connected() || bt.title() == null || bt.lengthMs() <= 0) return null;
        synchronized (orders) {
            if (!listening() || playingTitle == null || !SongLibrary.plain(playingTitle).equals(SongLibrary.plain(bt.title()))) return BtSeek.seeker(context);
        }
        return new ProgressLine.Seeker() {
            @Override
            public void onSeek(float part) {
                long to = (long) (part * bt.lengthMs());
                synchronized (orders) {
                    try {
                        order = new JSONObject().put("do", "seek").put("ms", to);
                    } catch (org.json.JSONException never) {
                        return;
                    }
                    orders.notifyAll();
                }
                bt.moved(to);
                UsbLog.add("phone link: moved the song");
            }
        };
    }

    /** One line of the request's head. */
    private static String line(InputStream in) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        for (int c; (c = in.read()) != '\n'; ) {
            if (c < 0) throw new IOException("ended early");
            if (b.size() > 8192) throw new Refused(431, "too long");
            if (c != '\r') b.write(c);
        }
        return b.toString("UTF-8");
    }

    static void copy(InputStream in, java.io.OutputStream out, long length) throws IOException {
        byte[] b = new byte[65536];
        while (length > 0) {
            int n = in.read(b, 0, (int) Math.min(b.length, length));
            if (n < 0) throw new IOException("ended early");
            out.write(b, 0, n);
            length -= n;
        }
    }

    // ---- The files on the stick ----------------------------------------------------------

    private static final int MOST_FILES = 3000;

    private File place(String at) throws IOException {
        File f = at == null ? null : StickFiles.at(context, at);
        if (f == null || !f.exists()) throw new Refused(404, "not there");
        return f;
    }

    private String files(String at) throws Exception {
        JSONArray items = new JSONArray();
        if (at == null || at.isEmpty()) {
            for (File d : SongLibrary.drives(context)) {
                items.put(new JSONObject().put("n", d.getName()).put("title", SongLibrary.driveName(d)).put("d", true)
                        .put("free", d.getUsableSpace()).put("total", d.getTotalSpace()));
            }
            return new JSONObject().put("items", items).toString();
        }
        File folder = place(at);
        if (!folder.isDirectory()) throw new Refused(400, "not a folder");
        for (File f : StickFiles.list(folder)) {
            if (items.length() >= MOST_FILES) break;
            JSONObject o = new JSONObject().put("n", f.getName());
            if (f.isDirectory()) o.put("d", true);
            else o.put("s", f.length()).put("t", f.lastModified());
            items.put(o);
        }
        return new JSONObject().put("open", StickFiles.open(context, folder)).put("free", folder.getUsableSpace()).put("items", items).toString();
    }

    private static void sendFile(Socket phone, File f) throws IOException {
        if (!f.isFile()) throw new Refused(400, "not a file");
        long length = f.length();
        InputStream from;
        try {
            from = StickFiles.read(f);
        } catch (IOException unreadable) {
            throw new Refused(403, "can't be read");
        }
        try {
            java.io.OutputStream out = phone.getOutputStream();
            out.write(("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nContent-Length: " + length
                    + "\r\nConnection: close\r\n\r\n").getBytes("US-ASCII"));
            copy(from, out, length);
            out.flush();
            phone.shutdownOutput();
        } finally {
            from.close();
        }
    }

    /** Returns where a playlist was saved, and null for the other changes. */
    private String change(String what, Map<String, String> asked, InputStream in, long length) throws IOException {
        boolean list = what.equals("PUT /playlist");
        File f = list && asked.get("at") == null ? null : place(asked.get("at"));
        String name = StickFiles.name(asked.get("name"));
        String saved = null;
        try {
            if (list) {
                if (name == null || Playlists.isFavorites(name)) throw new Refused(name == null ? 400 : 409, "not this name");
                if (f != null && !f.getName().toLowerCase(Locale.US).matches(".*\\.m3u8?")) throw new Refused(400, "not a playlist");
                ByteArrayOutputStream out = new ByteArrayOutputStream((int) length);
                copy(in, out, length);
                try {
                    saved = StickFiles.place(context, Playlists.save(context, SongLibrary.get(context), f, name, new JSONArray(new String(out.toByteArray(), "UTF-8"))));
                } catch (Playlists.Taken taken) {
                    throw new Refused(409, "name taken");
                } catch (org.json.JSONException wrong) {
                    throw new Refused(400, "not a list");
                }
            } else if (what.equals("DELETE /file")) {
                if (StickFiles.mustStay(context, f)) throw new Refused(403, "must stay");
                StickFiles.delete(context, f);
            } else {
                if (name == null) throw new Refused(400, "no name");
                boolean rename = what.equals("POST /rename");
                if (rename && StickFiles.mustStay(context, f)) throw new Refused(403, "must stay");
                if (!rename && !f.isDirectory()) throw new Refused(400, "not a folder");
                File end = new File(rename ? f.getParentFile() : f, name);
                boolean save = what.equals("PUT /file");
                // On a stick "a.mp3" and "A.mp3" are the same file, so this only changes the letters.
                boolean itself = rename && end.getName().equalsIgnoreCase(f.getName());
                if (end.exists() && !itself && !(save && end.isFile() && "1".equals(asked.get("replace")))) throw new Refused(409, "name taken");
                if (rename) {
                    StickFiles.rename(context, f, name);
                } else if (save) {
                    if (length < 0 || length > LARGEST_FILE) throw new Refused(length < 0 ? 411 : 413, "wrong length");
                    if (f.getUsableSpace() < length + KEEP_FREE) throw new Refused(507, "no room");
                    StickFiles.save(context, in, length, f, name);
                } else {
                    StickFiles.makeFolder(context, f, name);
                }
            }
        } catch (StickFiles.Locked locked) {
            StickFiles.want(context);
            throw new Refused(423, locked.getMessage());
        } catch (Refused known) {
            throw known;
        } catch (IOException failed) {
            UsbLog.add("phone link: " + what + " failed: " + failed.getClass().getSimpleName());
            throw new Refused(500, "couldn't be done");
        } catch (RuntimeException refused) {
            // Android's provider refuses with several kinds.
            UsbLog.add("phone link: " + what + " refused: " + refused.getClass().getSimpleName());
            throw new Refused(403, "Android refused");
        }
        UsbLog.add("phone link: files changed, " + what);
        main.removeCallbacks(readSongs);
        main.postDelayed(readSongs, list ? 300 : 3000);
        return saved;
    }

    // ---- Songs ---------------------------------------------------------------------------

    /** Where songs from the phone are: on each drive, in the one folder that Android lets this app write to. */
    static File[] folders(Context c) { return own(c, "From iPhone"); }

    static File[] videoFolders(Context c) { return own(c, "Videos from iPhone"); }

    /** Videos from the phone to watch. The idle screen doesn't look here. */
    static File[] movieFolders(Context c) { return own(c, "Movies from iPhone"); }

    private String movies() throws Exception {
        JSONArray all = new JSONArray();
        for (File f : Videos.all(context)) {
            all.put(new JSONObject().put("id", Videos.id(f)).put("name", Videos.title(f)).put("size", f.length()).put("mine", Videos.mayDelete(context, f)));
        }
        long free = 0;
        File[] own = movieFolders(context);
        // Where the next video would go: the stick is last.
        for (int i = own.length - 1; i >= 0 && free == 0; i--) {
            own[i].mkdirs();
            if (own[i].canWrite()) free = Math.max(0, own[i].getUsableSpace() - KEEP_FREE);
        }
        return new JSONObject().put("free", free).put("videos", all).putOpt("now", VideoScreen.now()).toString();
    }

    private static File[] own(Context c, String name) {
        File[] own = c.getExternalFilesDirs(null);
        List<File> l = new ArrayList<File>();
        for (File f : own) if (f != null) l.add(new File(f, name));
        return l.toArray(new File[0]);
    }

    private String songs() throws Exception {
        JSONArray all = new JSONArray();
        for (File dir : folders(context)) {
            File[] files = dir.listFiles();
            if (files == null) continue;
            for (File f : files) if (SongLibrary.isSong(f)) all.put(new JSONObject().put("name", f.getName()).put("size", f.length()));
        }
        return all.toString();
    }

    /** The name without anything that leads to another folder or that a USB stick can't store. */
    static String safeName(String name, boolean video) throws IOException {
        if (name == null) throw new Refused(400, "no name");
        String n = name.replace('\\', '/');
        n = n.substring(n.lastIndexOf('/') + 1).replaceAll("[\\x00-\\x1f:*?\"<>|]", "_").trim();
        if (n.length() > 120) n = n.substring(0, 110).trim() + n.substring(n.lastIndexOf('.') < 0 ? n.length() : Math.max(110, n.lastIndexOf('.')));
        boolean right = video ? n.toLowerCase(Locale.US).endsWith(".mp4") && !n.startsWith(".") : SongLibrary.isSong(new File(n));
        if (!right) throw new Refused(415, "wrong kind of file");
        return n;
    }

    private void save(InputStream in, String safe, long length, File[] all) throws IOException {
        if (length > LARGEST_FILE) throw new Refused(413, "too big");
        File dir = null;
        // The USB stick comes last in the list and goes first here, because it has the most room.
        for (int i = all.length - 1; i >= 0 && dir == null; i--) {
            all[i].mkdirs();
            if (all[i].isDirectory() && all[i].canWrite() && all[i].getUsableSpace() > length + KEEP_FREE) dir = all[i];
        }
        if (dir == null) throw new Refused(507, "no room");
        File part = File.createTempFile("sending", ".part", dir);
        try {
            FileOutputStream out = new FileOutputStream(part);
            try {
                copy(in, out, length);
                out.getFD().sync();
            } finally {
                out.close();
            }
            File f = new File(dir, safe);
            f.delete();
            if (!part.renameTo(f)) throw new IOException("can't name it");
        } finally {
            part.delete();
        }
    }

    private final Runnable readSongs = new Runnable() {
        @Override
        public void run() { SongLibrary.get(context).received(); }
    };
}
