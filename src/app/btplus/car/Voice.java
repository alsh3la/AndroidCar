package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.Calendar;

/**
 * The spoken welcome. The phone makes the voice and sends it in parts: a greeting for each time of the day,
 * which stays the same, and the news, which is the weather and the next appointment. The greeting plays at once.
 * The news follows it when it is fresh, or else as soon as the phone has sent it.
 * The person's own start sound, if there is one, plays in place of all this.
 */
final class Voice implements MediaPlayer.OnCompletionListener, MediaPlayer.OnErrorListener, AudioManager.OnAudioFocusChangeListener {
    static final String NEWS = "news";
    private static final long WAIT_MS = 180000, STEP_MS = 100;

    private static Voice playing;
    private static long waitUntil;

    private final Context context;
    private final ArrayDeque<File> left = new ArrayDeque<File>();
    private final Handler clock = new Handler(Looper.getMainLooper());
    /** Whether this is the person's own sound, which has a limit. */
    private boolean own;
    private long began;
    private MediaPlayer player;

    private Voice(Context c) { context = c.getApplicationContext(); }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("voice", Context.MODE_PRIVATE); }

    static boolean on(Context c) { return c.getSharedPreferences("welcome", Context.MODE_PRIVATE).getBoolean("voice", true); }

    static void turn(Context c, boolean on) {
        c.getSharedPreferences("welcome", Context.MODE_PRIVATE).edit().putBoolean("voice", on).apply();
        if (!on) stop();
    }

    // ---- What the phone sent -----------------------------------------------------------------

    static boolean isPart(String key) { return key != null && key.matches("morning|afternoon|evening|" + NEWS); }

    private static File file(Context c, String key) { return new File(new File(c.getFilesDir(), "voice"), key + ".m4a"); }

    /** What the phone needs to know to make the right words, and what is here already. */
    static String wishes(Context c) throws JSONException {
        JSONObject have = new JSONObject();
        for (String key : prefs(c).getAll().keySet()) if (file(c, key).isFile()) have.put(key, prefs(c).getString(key, ""));
        return new JSONObject().put("on", on(c) && !StartSound.chosen(c)).put("name", WelcomeScreen.name(c)).put("arabic", Words.arabic()).put("have", have).toString();
    }

    static void keep(Context c, String key, String version, InputStream in, long length) throws IOException {
        File f = file(c, key), part = new File(f.getPath() + ".part");
        f.getParentFile().mkdirs();
        java.io.FileOutputStream out = new java.io.FileOutputStream(part);
        try {
            CarServer.copy(in, out, length);
        } finally {
            out.close();
        }
        if (!part.renameTo(f)) throw new IOException("not saved");
        prefs(c).edit().putString(key, version).commit();
    }

    static void forget(Context c) {
        prefs(c).edit().clear().apply();
        File[] all = new File(c.getFilesDir(), "voice").listFiles();
        for (int i = 0; all != null && i < all.length; i++) all[i].delete();
    }

    static boolean ready(Context c) { return file(c, part()).isFile(); }

    private static String part() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return hour >= 5 && hour < 12 ? "morning" : hour >= 12 && hour < 17 ? "afternoon" : "evening";
    }

    private static boolean newsReady(Context c) {
        return Today.saysNow(c, prefs(c).getString(NEWS, null)) && file(c, NEWS).isFile();
    }

    // ---- Speaking ----------------------------------------------------------------------------

    /** Greets, and waits a while for the news. */
    static void welcome(Context c) {
        stop();
        if (BtLink.get().inCall()) return;
        if (StartSound.chosen(c)) {
            playOwn(c);
            return;
        }
        if (!on(c)) return;
        Voice v = new Voice(c);
        if (ready(c)) v.left.add(file(c, part()));
        if (newsReady(c)) v.left.add(file(c, NEWS));
        else waitUntil = SystemClock.elapsedRealtime() + WAIT_MS;
        v.begin();
    }

    /** Plays the person's own start sound. */
    static void playOwn(Context c) { playOwn(c, StartSound.file(c)); }

    static void playOwn(Context c, File f) {
        stop();
        Voice v = new Voice(c);
        v.own = true;
        v.left.add(f);
        v.begin();
    }

    static boolean ownPlaying() { return playing != null && playing.own; }

    /** Someone closed the greeting or pressed play: their own sound ends too, but a short sentence may finish. */
    static void hush() { if (ownPlaying()) stop(); }

    /** Called every second. */
    static void tick(Context c) {
        if (BtLink.get().inCall()) {
            stop();
            return;
        }
        if (waitUntil == 0 || playing != null) return;
        if (SystemClock.elapsedRealtime() > waitUntil) {
            waitUntil = 0;
        } else if (newsReady(c)) {
            waitUntil = 0;
            Voice v = new Voice(c);
            v.left.add(file(c, NEWS));
            v.begin();
        }
    }

    /** Ends what is said now, and what would still come. */
    static void stop() {
        waitUntil = 0;
        if (playing != null) playing.end();
    }

    static boolean speaking() { return playing != null; }

    private void begin() {
        if (left.isEmpty()) return;
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        // Music only gets quieter while someone speaks, but waits for another sound.
        if (audio.requestAudioFocus(this, AudioManager.STREAM_MUSIC,
                own ? AudioManager.AUDIOFOCUS_GAIN_TRANSIENT : AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        playing = this;
        next();
    }

    private void next() {
        if (player != null) player.release();
        player = null;
        File f = left.poll();
        if (f == null) {
            end();
            return;
        }
        player = new MediaPlayer();
        try {
            player.setAudioStreamType(AudioManager.STREAM_MUSIC);
            player.setOnCompletionListener(this);
            player.setOnErrorListener(this);
            player.setDataSource(f.getPath());
            player.prepare();
            player.start();
            if (own) {
                began = SystemClock.elapsedRealtime();
                clock.postDelayed(limit, STEP_MS);
            }
        } catch (Exception broken) {
            UsbLog.add((own ? "start sound" : "spoken welcome") + " failed: " + broken.getClass().getSimpleName());
            end();
        }
    }

    private final Runnable limit = new Runnable() {
        @Override
        public void run() {
            if (player == null) return;
            long ms = SystemClock.elapsedRealtime() - began;
            if (ms >= StartSound.LIMIT_MS) {
                end();
                return;
            }
            float loud = StartSound.volume(ms);
            if (loud < 1) player.setVolume(loud, loud);
            clock.postDelayed(this, STEP_MS);
        }
    };

    private void end() {
        clock.removeCallbacks(limit);
        left.clear();
        if (player != null) player.release();
        player = null;
        if (playing == this) playing = null;
        ((AudioManager) context.getSystemService(Context.AUDIO_SERVICE)).abandonAudioFocus(this);
    }

    @Override
    public void onCompletion(MediaPlayer p) { if (p == player) next(); }

    @Override
    public boolean onError(MediaPlayer p, int what, int extra) {
        UsbLog.add((own ? "start sound" : "spoken welcome") + " failed: " + what);
        end();
        return true;
    }

    @Override
    public void onAudioFocusChange(int change) { if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) end(); }
}
