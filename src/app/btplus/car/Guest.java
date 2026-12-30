package app.btplus.car;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Guest mode. A guest scans the code on the screen, and a web page sends the name of a YouTube video
 * through open message services on the internet, two at once in case one is down. The code holds a secret made new each time. Every message is
 * locked with it, so the services can't read them, and nobody without the code can send one. A message
 * can only name a video and never plays anything by itself: that takes a tap on this unit.
 */
final class Guest implements GuestLine.Ear {
    static final String PAGE = "https://alsh3la.github.io/AndroidCar/g/#";
    /** The page uses the same ones. They take messages from web pages, which ntfy.sh doesn't. */
    private static String[] services = {"wss://broker.emqx.io:8084/mqtt", "wss://broker.hivemq.com:8884/mqtt"};
    private static final int MOST = 20, END_MS = 30 * 60000;
    private static final Charset UTF = Charset.forName("UTF-8");

    static final int WAITS = 0, PLAYED = 1, LINED_UP = 2;
    /** SmartTube needs its player open before it lines videos up, or else the next one replaces the first. */
    private static final int PLAYER_MS = 15000, NEXT_MS = 2500;
    private static final int MOST_FAVORITES = 50;

    static final class Wish {
        final String id, name, video;
        final int from;
        /** Read by the main thread. They come a little later than the wish itself. */
        String title;
        Bitmap picture;
        boolean asked;
        int state = WAITS;
        /** Words to search for instead of a video, or null. */
        String search;
        /** Where to drive, or the map link that still has to be read. Both null for anything else. */
        Places.Place place;
        String link;
        boolean reading;

        boolean isPlace() { return place != null || link != null; }

        Wish(String id, String name, String video, int from) {
            this.id = id;
            this.name = name;
            this.video = video;
            this.from = from;
        }
    }

    interface Listener {
        void onGuest();
    }

    /** The page that is open, or null. Like the rest here, only for the main thread. */
    static Listener listener;
    static final List<Wish> wishes = new ArrayList<Wish>();
    /** Whether a service can be reached now, and whether a guest has the page open. */
    static boolean connected, met;
    private static Guest now;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Runnable END = new Runnable() {
        @Override
        public void run() { stop(); }
    };

    private final Context context;
    private final String secret, in, out;
    private final SecretKeySpec key;
    private final SecureRandom random = new SecureRandom();
    /** What was answered to each message, for when it comes again because the answer got lost. */
    private final Map<String, String> known = new HashMap<String, String>();
    private final List<GuestLine> lines = new ArrayList<GuestLine>();
    private final ExecutorService answers = Executors.newSingleThreadExecutor();

    private Guest(Context c) {
        context = c.getApplicationContext();
        byte[] b = new byte[16];
        random.nextBytes(b);
        secret = code(b);
        in = topic("in");
        out = topic("out");
        key = new SecretKeySpec(hash("key"), "AES");
    }

    // ---- On and off ------------------------------------------------------------------------------

    static boolean on() { return now != null; }

    /** What the code on the screen says. */
    static String address() { return PAGE + now.secret; }

    static void start(Context c) {
        if (now != null) return;
        wishes.clear();
        connected = met = false;
        now = new Guest(c);
        for (String s : services) now.lines.add(new GuestLine(s, now.in, now));
        for (GuestLine l : now.lines) l.start();
        awake();
        LinkService.follow(c);
        UsbLog.add("guest mode: on");
        tell();
    }

    /** The code stops working for everyone. */
    static void stop() {
        MAIN.removeCallbacks(END);
        if (now == null) return;
        final Guest g = now;
        now = null;
        g.answer("", "closed");
        // After the last word, the lines go down.
        g.answers.execute(new Runnable() {
            @Override
            public void run() {
                for (GuestLine l : g.lines) l.end();
            }
        });
        g.answers.shutdown();
        wishes.clear();
        connected = met = false;
        LinkService.follow(g.context);
        UsbLog.add("guest mode: off");
        tell();
    }

    /** It ends by itself when no guest did anything for a while. */
    private static void awake() {
        MAIN.removeCallbacks(END);
        MAIN.postDelayed(END, END_MS);
    }

    private static void tell() { if (listener != null) listener.onGuest(); }

    // ---- What guests want --------------------------------------------------------------------------

    static void refuse(Wish w) {
        if (!wishes.remove(w)) return;
        if (now != null && w.state == WAITS) now.answer(w.id, "no");
        tell();
    }

    /** Null when the video opens now, or else what is in the way. */
    static String play(Context c, Wish w) {
        MAIN.removeCallbacks(NEXT);
        coming.clear();
        return open(c, w, false);
    }

    private static final List<Wish> coming = new ArrayList<Wish>();
    private static Context from;
    private static final Runnable NEXT = new Runnable() {
        @Override
        public void run() {
            // Back in this app, or on the road, nothing should jump in front.
            if (coming.isEmpty() || MainActivity.seen || open(from, coming.remove(0), true) != null) coming.clear();
            else if (!coming.isEmpty()) MAIN.postDelayed(this, NEXT_MS);
        }
    };

    /** One after another, after what already plays there. */
    static String lineUp(Context c, List<Wish> all) {
        if (all.isEmpty()) return null;
        MAIN.removeCallbacks(NEXT);
        coming.clear();
        if (Players.chosen(c).equals(Players.OWN)) {
            String wrong = notNow(c);
            if (wrong != null) return wrong;
            List<String> videos = new ArrayList<String>();
            for (Wish w : all) videos.add(w.video);
            VideoActivity.add(c, videos);
            for (Wish w : new ArrayList<Wish>(all)) opened(w, LINED_UP, "queued");
            return null;
        }
        List<Wish> rest = new ArrayList<Wish>(all);
        String wrong = open(c, rest.remove(0), true);
        if (wrong != null || rest.isEmpty()) return wrong;
        from = c.getApplicationContext();
        coming.addAll(rest);
        MAIN.postDelayed(NEXT, PLAYER_MS);
        return null;
    }

    private static String notNow(Context c) {
        if (BtLink.get().inCall()) return "Not during a call.";
        return Speed.now(c) > 5 ? "Videos are for when you're parked." : null;
    }

    private static String open(Context c, Wish w, boolean line) {
        if (w.isPlace()) return drive(c, w);
        String wrong = notNow(c), app = Players.chosen(c);
        if (wrong != null) return wrong;
        if (line && !Players.smart(app)) return NO_LIST;
        try {
            if (app.equals(Players.OWN)) own(c, w);
            else if (w.search != null && Players.newPipe(app)) {
                // NewPipe takes no links to searches, only this.
                c.startActivity(c.getPackageManager().getLaunchIntentForPackage(app).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        .putExtra("key_open_search", true).putExtra("key_service_id", 0).putExtra("key_search_string", w.search));
            } else {
                Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(w.search != null ? "https://www.youtube.com/results?search_query=" + Uri.encode(w.search) : "https://www.youtube.com/watch?v=" + w.video + (w.from > 0 ? "&t=" + w.from + "s" : "")))
                        .addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (line) i.putExtra("add_to_queue", true);
                i.setPackage(app);
                // Not every app takes a search.
                if (w.search != null && c.getPackageManager().queryIntentActivities(i, 0).isEmpty()) own(c, w);
                else c.startActivity(i);
            }
        } catch (RuntimeException refused) {
            return NO_PLAYER;
        }
        opened(w, line ? LINED_UP : PLAYED, line ? "queued" : w.search != null ? "search" : "playing");
        return null;
    }

    private static void own(Context c, Wish w) {
        if (w.search != null) VideoActivity.search(c, w.search);
        else VideoActivity.play(c, java.util.Collections.singletonList(w.video), w.from);
    }

    private static void opened(Wish w, int state, String answer) {
        w.state = state;
        if (now != null && wishes.contains(w)) now.answer(w.id, answer);
        awake();
        UsbLog.add(w.search != null ? "guest mode: a search was opened" : "guest mode: a video was opened");
        tell();
    }

    /** Unlike a video, the way to a place is also for the road. */
    private static String drive(Context c, Wish w) {
        if (w.place == null) {
            if (!w.reading) read(w);
            return "The map link is still being read. Try again in a moment, or ask for the address.";
        }
        if (!Places.go(c, w.place)) return Places.problem(c);
        w.state = PLAYED;
        if (now != null && wishes.contains(w)) now.answer(w.id, "map");
        awake();
        UsbLog.add("guest mode: a place was opened");
        tell();
        return null;
    }

    /** Finds the place behind a map link. Only Google's own addresses are ever asked. */
    private static void read(final Wish w) {
        w.reading = true;
        new Thread("guest-place") {
            @Override
            public void run() {
                final Places.Place p = MapLink.find(w.link);
                MAIN.post(new Runnable() {
                    @Override
                    public void run() {
                        w.reading = false;
                        w.place = p;
                        tell();
                    }
                });
            }
        }.start();
    }

    static final String NO_PLAYER = "This app didn't open. Choose another one.", NO_LIST = "Playlists work in the Bluetooth+ player and in SmartTube.";

    // ---- Favorites -----------------------------------------------------------------------------------

    private static List<Wish> favorites;

    private static android.content.SharedPreferences saved(Context c) { return c.getSharedPreferences("guest", Context.MODE_PRIVATE); }

    static List<Wish> favorites(Context c) {
        if (favorites == null) {
            favorites = new ArrayList<Wish>();
            try {
                org.json.JSONArray a = new org.json.JSONArray(saved(c).getString("favorites", "[]"));
                for (int i = 0; i < a.length() && i < MOST_FAVORITES; i++) {
                    JSONObject o = a.getJSONObject(i);
                    if (!o.optString("v").matches("[A-Za-z0-9_-]{11}")) continue;
                    Wish w = new Wish("", "", o.optString("v"), 0);
                    w.title = o.optString("t", null);
                    favorites.add(w);
                }
            } catch (JSONException odd) {
                // Then it starts over.
            }
        }
        return favorites;
    }

    /** After a backup was brought back. */
    static void reread() {
        MAIN.post(new Runnable() {
            @Override
            public void run() { favorites = null; }
        });
    }

    static boolean favorite(Context c, Wish w) {
        for (Wish f : favorites(c)) if (f.video.equals(w.video)) return true;
        return false;
    }

    /** Saves it, or takes it out again. False when there is no room. */
    static boolean turnFavorite(Context c, Wish w) {
        List<Wish> all = favorites(c);
        boolean was = false;
        for (int i = all.size() - 1; i >= 0; i--) {
            if (!all.get(i).video.equals(w.video)) continue;
            all.remove(i);
            was = true;
        }
        if (!was) {
            if (all.size() >= MOST_FAVORITES) return false;
            Wish f = new Wish("", "", w.video, 0);
            f.title = w.title;
            f.picture = w.picture;
            all.add(0, f);
        }
        keep(c);
        tell();
        return true;
    }

    private static void keep(Context c) {
        org.json.JSONArray a = new org.json.JSONArray();
        try {
            for (Wish f : favorites) a.put(new JSONObject().put("v", f.video).put("t", f.title));
        } catch (JSONException never) {
            return;
        }
        saved(c).edit().putString("favorites", a.toString()).apply();
    }

    /** Their pictures, one at a time, when the list is looked at. */
    static void drawFavorites(final Context c) {
        final Context app = c.getApplicationContext();
        for (final Wish f : favorites(c)) {
            if (f.asked || f.picture != null) continue;
            f.asked = true;
            PICTURES.execute(new Runnable() {
                @Override
                public void run() { describe(app, f); }
            });
        }
    }

    private static final ExecutorService PICTURES = Executors.newSingleThreadExecutor();

    private void wish(final Wish w) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (now != Guest.this) return;
                met = true;
                awake();
                int waiting = 0;
                for (Wish x : wishes) if (x.state == WAITS) waiting++;
                if (waiting >= MOST) {
                    answer(w.id, "full");
                    return;
                }
                wishes.add(0, w);
                answer(w.id, "waiting");
                tell();
                if (listener == null) {
                    android.widget.Toast.makeText(context, Words.of(w.isPlace() ? "A guest sent a place. Open Guest mode in Bluetooth+ to drive there." : w.search != null ? "A guest wants to search. Open Guest mode in Bluetooth+ to see it." : "A guest sent a video. Open Guest mode in Bluetooth+ to play it."), android.widget.Toast.LENGTH_LONG).show();
                }
            }
        });
        if (w.link != null) read(w);
        if (w.video.isEmpty()) return;
        new Thread("guest-video") {
            @Override
            public void run() { describe(context, w); }
        }.start();
    }

    /** The title and the picture. Without them the wish still works. */
    private static void describe(final Context context, final Wish w) {
        String title = null;
        try {
            title = new JSONObject(Updater.fetchText("https://www.youtube.com/oembed?format=json&url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3D" + w.video)).optString("title", null);
        } catch (Exception unknown) {
            // A private video has no title here, or the internet is slow.
        }
        File f = new File(context.getCacheDir(), "guest-" + w.video + w.id);
        Bitmap b = null;
        try {
            Updater.download("https://i.ytimg.com/vi/" + w.video + "/mqdefault.jpg", f, 1 << 20, null);
            BitmapFactory.Options small = new BitmapFactory.Options();
            small.inPreferredConfig = Bitmap.Config.RGB_565;
            b = BitmapFactory.decodeFile(f.getPath(), small);
        } catch (IOException none) {
            // Then it shows the sign of a video.
        } finally {
            f.delete();
        }
        final String found = title;
        final Bitmap picture = b;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                w.picture = picture;
                if (found != null) {
                    w.title = found;
                    // One that was saved before its name was known.
                    for (Wish f : favorites(context)) {
                        if (!f.video.equals(w.video) || f.title != null && f != w) continue;
                        f.title = found;
                        keep(context);
                    }
                }
                tell();
            }
        });
    }

    // ---- The messages ------------------------------------------------------------------------------

    private byte[] hash(String use) {
        try {
            return MessageDigest.getInstance("SHA-256").digest((use + ":" + secret).getBytes(UTF));
        } catch (GeneralSecurityException never) {
            throw new IllegalStateException(never);
        }
    }

    private String topic(String use) {
        StringBuilder s = new StringBuilder("bp");
        for (byte b : Arrays.copyOf(hash(use), 15)) s.append(String.format(java.util.Locale.US, "%02x", b));
        return s.toString();
    }

    private static String code(byte[] b) { return Base64.encodeToString(b, Base64.URL_SAFE | Base64.NO_PADDING | Base64.NO_WRAP); }

    private String lock(String text) throws GeneralSecurityException {
        byte[] iv = new byte[12];
        random.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, iv));
        byte[] in = c.doFinal(text.getBytes(UTF)), all = Arrays.copyOf(iv, 12 + in.length);
        System.arraycopy(in, 0, all, 12, in.length);
        return code(all);
    }

    /** Fails when it wasn't locked with this code. */
    private String unlock(String message) throws GeneralSecurityException {
        byte[] all = Base64.decode(message, Base64.URL_SAFE);
        if (all.length < 28) throw new GeneralSecurityException("short");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, all, 0, 12));
        return new String(c.doFinal(all, 12, all.length - 12), UTF);
    }

    private void answer(final String id, final String state) {
        if (answers.isShutdown()) return;
        answers.execute(new Runnable() {
            @Override
            public void run() {
                synchronized (known) {
                    if (known.containsKey(id)) known.put(id, state);
                }
                send(id, state);
            }
        });
    }

    private void send(String id, String state) {
        String text;
        try {
            text = lock(new JSONObject().put("i", id).put("s", state).toString());
        } catch (Exception never) {
            return;
        }
        for (GuestLine l : lines) l.say(out, text);
    }

    @Override
    public void changed() {
        boolean any = false;
        for (GuestLine l : lines) any |= l.up();
        final boolean yes = any;
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (now != Guest.this || connected == yes) return;
                connected = yes;
                tell();
            }
        });
    }

    @Override
    public void message(String text) {
        JSONObject o;
        try {
            o = new JSONObject(unlock(text));
        } catch (JSONException odd) {
            return;
        } catch (GeneralSecurityException notFromThisCode) {
            return;
        } catch (IllegalArgumentException notLocked) {
            return;
        }
        final String id = o.optString("i"), kind = o.optString("k");
        if (!id.matches("[a-z0-9]{8,32}")) return;
        // The same message twice counts once. It comes over both lines, and again when the guest got no answer.
        final String before;
        synchronized (known) {
            before = known.get(id);
            if (before == null) {
                if (known.size() > 2000) return;
                known.put(id, "");
            }
        }
        if (before != null) {
            if (!before.isEmpty() && !answers.isShutdown()) answer(id, before);
            return;
        }
        if (kind.equals("hi")) {
            MAIN.post(new Runnable() {
                @Override
                public void run() {
                    if (now != Guest.this) return;
                    met = true;
                    tell();
                }
            });
            answer(id, "here");
        } else if (kind.equals("play") && o.optString("v").matches("[A-Za-z0-9_-]{11}")) {
            wish(new Wish(id, plain(o.optString("n"), 24), o.optString("v"), Math.max(0, Math.min(86400, o.optInt("t")))));
        } else if (kind.equals("find")) {
            String words = plain(o.optString("q"), 80);
            if (words.isEmpty()) return;
            Wish w = new Wish(id, plain(o.optString("n"), 24), "", 0);
            w.search = words;
            wish(w);
        } else if (kind.equals("place")) {
            Wish w = new Wish(id, plain(o.optString("n"), 24), "", 0);
            double lat = o.optDouble("la"), lon = o.optDouble("lo");
            String name = plain(o.optString("p"), 80), to = plain(o.optString("q"), 500);
            if (Math.abs(lat) <= 90 && Math.abs(lon) <= 180) {
                if (name.isEmpty()) name = w.name.isEmpty() ? Words.of("A guest's location") : Words.of("Location of ") + "\u2068" + w.name + "\u2069";
                w.place = new Places.Place(name, String.format(java.util.Locale.US, "%.6f,%.6f", lat, lon));
            } else if (to.matches("(?i)[a-z][a-z0-9+.-]*://.*")) {
                if (!MapLink.ours(to)) return;
                w.link = to;
            } else if (to.isEmpty()) {
                return;
            } else {
                w.place = new Places.Place(null, to);
            }
            wish(w);
        }
    }

    /** One line of a guest's words, without signs that could hide or turn others. */
    private static String plain(String s, int most) {
        s = s.replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").trim();
        return s.length() > most ? s.substring(0, most).trim() : s;
    }
}
