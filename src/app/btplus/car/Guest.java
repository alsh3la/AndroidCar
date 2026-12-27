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
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.nio.charset.Charset;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Guest mode. A guest scans the code on the screen, and a web page sends the name of a YouTube video
 * through a message service on the internet. The code holds a secret made new each time. Every message is
 * locked with it, so the service can't read them, and nobody without the code can send one. A message
 * can only name a video and never plays anything by itself: that takes a tap on this unit.
 */
final class Guest {
    static final String PAGE = "https://alsh3la.github.io/AndroidCar/g/#";
    private static String service = "https://ntfy.sh/";
    private static final int MOST = 20, LONGEST = 8192, READ_MS = 100000, END_MS = 30 * 60000;
    private static final Charset UTF = Charset.forName("UTF-8");

    static final int WAITS = 0, PLAYED = 1;

    static final class Wish {
        final String id, name, video;
        final int from;
        /** Read by the main thread. They come a little later than the wish itself. */
        String title;
        Bitmap picture;
        int state = WAITS;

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
    /** Whether the service can be reached now, and whether a guest has the page open. */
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
    private final Set<String> known = new HashSet<String>();
    private final ExecutorService answers = Executors.newSingleThreadExecutor();
    private volatile boolean over;
    private volatile HttpURLConnection line;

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
        final Guest g = now;
        new Thread("guest") {
            @Override
            public void run() { g.hear(); }
        }.start();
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
        g.over = true;
        g.answers.shutdown();
        wishes.clear();
        connected = met = false;
        // Closing a connection can wait for the network.
        new Thread("guest-end") {
            @Override
            public void run() {
                HttpURLConnection l = g.line;
                if (l != null) l.disconnect();
            }
        }.start();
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
        if (BtLink.get().inCall()) return "Not during a call.";
        if (Speed.now(c) > 5) return "Videos are for when you're parked.";
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + w.video + (w.from > 0 ? "&t=" + w.from + "s" : "")))
                .addCategory(Intent.CATEGORY_BROWSABLE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        String app = player(c, i);
        if (app == null) return NO_PLAYER;
        try {
            c.startActivity(i.setPackage(app));
        } catch (RuntimeException refused) {
            return NO_PLAYER;
        }
        w.state = PLAYED;
        if (now != null) now.answer(w.id, "playing");
        awake();
        UsbLog.add("guest mode: a video was opened");
        tell();
        return null;
    }

    static final String NO_PLAYER = "No app here can play YouTube. SmartTube is in Grim-Store.";

    /** SmartTube is light and made for large screens. Then YouTube itself, then a browser. */
    private static String player(Context c, Intent i) {
        String best = null;
        int rank = 9;
        for (ResolveInfo r : c.getPackageManager().queryIntentActivities(i, 0)) {
            String id = r.activityInfo.packageName;
            int is = id.contains("smarttube") || id.startsWith("com.teamsmart.") ? 0 : id.contains("youtube") ? 1 : 2;
            if (is >= rank) continue;
            rank = is;
            best = id;
        }
        return best;
    }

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
                    android.widget.Toast.makeText(context, Words.of("A guest sent a video. Open Guest mode in Bluetooth+ to play it."), android.widget.Toast.LENGTH_LONG).show();
                }
            }
        });
        new Thread("guest-video") {
            @Override
            public void run() { describe(w); }
        }.start();
    }

    /** The title and the picture. Without them the wish still works. */
    private void describe(final Wish w) {
        String title = null;
        try {
            title = new JSONObject(Updater.fetchText("https://www.youtube.com/oembed?format=json&url=https%3A%2F%2Fwww.youtube.com%2Fwatch%3Fv%3D" + w.video)).optString("title", null);
        } catch (Exception unknown) {
            // A private video has no title here, or the internet is slow.
        }
        File f = new File(context.getCacheDir(), "guest-" + w.id);
        Bitmap b = null;
        try {
            Updater.download("https://i.ytimg.com/vi/" + w.video + "/mqdefault.jpg", f, 1 << 20, null);
            b = BitmapFactory.decodeFile(f.getPath());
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
                w.title = found;
                w.picture = picture;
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
                try {
                    Updater.post(service + out, lock(new JSONObject().put("i", id).put("s", state).toString()).getBytes(UTF));
                } catch (Exception lost) {
                    // The guest sees no answer. The wish is here anyway.
                }
            }
        });
    }

    private void hear() {
        String last = "all";
        int wait = 2000;
        while (!over) {
            try {
                HttpURLConnection h = (HttpURLConnection) Updater.open(service + in + "/json?since=" + last, "GET", READ_MS);
                line = h;
                if (over) h.disconnect();
                reach(true);
                wait = 2000;
                InputStream s = h.getInputStream();
                StringBuilder text = new StringBuilder();
                for (int b; !over && (b = s.read()) >= 0; ) {
                    if (b != '\n') {
                        if (text.length() > LONGEST) throw new IOException("too long");
                        // The locked messages have only plain letters.
                        text.append((char) b);
                        continue;
                    }
                    String id = heard(text.toString());
                    if (id != null) last = id;
                    text.setLength(0);
                }
            } catch (IOException gone) {
                reach(false);
            } catch (RuntimeException odd) {
                reach(false);
            }
            if (over) return;
            android.os.SystemClock.sleep(wait);
            wait = Math.min(30000, wait * 2);
        }
    }

    private void reach(final boolean yes) {
        MAIN.post(new Runnable() {
            @Override
            public void run() {
                if (now != Guest.this || connected == yes) return;
                connected = yes;
                tell();
            }
        });
    }

    /** Returns the service's own number of the message, or null when it wasn't one. */
    private String heard(String text) {
        String number;
        JSONObject o;
        try {
            JSONObject all = new JSONObject(text);
            if (!all.optString("event").equals("message")) return null;
            number = all.getString("id");
            if (!number.matches("[A-Za-z0-9]{1,40}")) return null;
            o = new JSONObject(unlock(all.getString("message")));
        } catch (JSONException odd) {
            return null;
        } catch (GeneralSecurityException notFromThisCode) {
            return null;
        } catch (IllegalArgumentException notLocked) {
            return null;
        }
        final String id = o.optString("i"), kind = o.optString("k");
        // The same message twice counts once.
        if (!id.matches("[a-z0-9]{8,32}") || known.size() > 2000 || !known.add(id)) return number;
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
            String name = o.optString("n").replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").trim();
            if (name.length() > 24) name = name.substring(0, 24);
            wish(new Wish(id, name, o.optString("v"), Math.max(0, Math.min(86400, o.optInt("t")))));
        }
        return number;
    }
}
