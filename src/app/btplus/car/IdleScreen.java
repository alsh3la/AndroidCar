package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.TextureView;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/**
 * Plays the videos of the stick, without sound, when nobody has touched the screen for a while.
 * Off until the person turns it on in Setup.
 */
final class IdleScreen {
    /** The settings, each with the values that its button goes through. The first is the default. */
    static final String WAIT = "idle", ORDER = "idleOrder", SWITCH = "idleSwitch", PICTURE = "idlePicture", WORDS = "idleWords";
    static final int[] MINUTES = {0, 1, 2, 5, 10}, ORDERS = {0, 1}, SECONDS = {0, 15, 30, 60, 300}, PICTURES = {0, 1}, WORDINGS = {0, 1, 2};
    private static final int SHUFFLED = 1, WHOLE = 1, NOTHING = 2;
    /** A video that stands still this many seconds, or takes this many to start, makes room for the next. */
    private static final int STUCK = 5, SLOW_START = 12;

    private final Context context;
    private final FrameLayout screen;
    private long touchedAt = SystemClock.elapsedRealtime();
    private FrameLayout cover;
    private TextView time, song;
    private Clip clip;
    /** The clip before, whose last picture stays until the next one has something to show. */
    private Clip held;
    private List<File> videos = new ArrayList<File>();
    /** The place of the video that shows, or of the last one. */
    private int at = -1;
    private int failed;
    /** Videos that this unit could not open, until the app starts again or "Show now" is pressed. */
    private static final Set<String> SKIPPED = new HashSet<String>();
    /** The name of a video that was just found to be unplayable, to tell when the videos close. */
    private String tell;
    /** Runs when the videos opened or closed. */
    Runnable changed;
    private boolean looking;
    private float downX;

    IdleScreen(Context c, FrameLayout screen) {
        context = c;
        this.screen = screen;
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("look", Context.MODE_PRIVATE); }

    static int setting(Context c, String which) { return prefs(c).getInt(which, 0); }

    /** Goes to the next of a setting's values. */
    static void change(Context c, String which, int[] values) {
        int now = setting(c, which), i = 0;
        for (int k = 0; k < values.length; k++) if (values[k] == now) i = k;
        prefs(c).edit().putInt(which, values[(i + 1) % values.length]).apply();
    }

    /** All videos on the stick, in order of name. Not on the main thread. */
    static List<File> all(Context c) {
        List<File> all = new ArrayList<File>(Stick.files(c, Stick.VIDEOS, ".mp4", ".m4v"));
        for (File dir : CarServer.videoFolders(c)) {
            File[] sent = dir.listFiles();
            if (sent == null) continue;
            Arrays.sort(sent);
            for (File f : sent) if (f.getName().toLowerCase(Locale.US).endsWith(".mp4")) all.add(f);
        }
        return all;
    }

    /** The names of the videos that the person left out. */
    static Set<String> leftOut(Context c) { return new HashSet<String>(prefs(c).getStringSet("idleLeftOut", new HashSet<String>())); }

    static void leaveOut(Context c, Set<String> names) { prefs(c).edit().putStringSet("idleLeftOut", new HashSet<String>(names)).apply(); }

    /** The videos to play. When every one was left out, all of them play. */
    static List<File> chosen(Context c, List<File> all) {
        List<File> some = new ArrayList<File>();
        Set<String> out = leftOut(c);
        for (File f : all) if (!out.contains(f.getName())) some.add(f);
        return some.isEmpty() ? all : some;
    }

    /** A changed file is another video, which gets its own try. */
    private static String key(File f) { return f.getPath() + "|" + f.length() + "|" + f.lastModified(); }

    private static Set<String> unplayable(Context c) { return new HashSet<String>(prefs(c).getStringSet("idleUnplayable", new HashSet<String>())); }

    /** Names the videos that this unit can't play, or null. The log never gets a name. */
    static String problem(Context c, List<File> videos) {
        Set<String> bad = unplayable(c);
        if (bad.isEmpty()) return null;
        StringBuilder names = new StringBuilder();
        for (File f : videos) if (bad.contains(key(f))) names.append(names.length() == 0 ? "" : ", ").append("\u2068").append(f.getName()).append("\u2069");
        return names.length() == 0 ? null : cantPlay(names.toString());
    }

    private static String cantPlay(String names) {
        return Words.of("This unit can't play ") + names + Words.of(". Send it again with Grim, which converts it.");
    }

    private void remember(File f, boolean bad) {
        Set<String> all = unplayable(context);
        if (bad ? all.add(key(f)) : all.remove(key(f))) prefs(context).edit().putStringSet("idleUnplayable", all).apply();
    }

    /** From a button: every video gets a new try. The call runs when there is none. */
    void showNow(Runnable none) {
        SKIPPED.clear();
        look(true, none);
    }

    boolean showing() { return cover != null; }

    /** Any key, or a call. Returns true when it only closed the video. */
    boolean touched() {
        touchedAt = SystemClock.elapsedRealtime();
        if (!showing()) return false;
        hide();
        return true;
    }

    /** A finger on the screen: a tap closes the video, and a swipe goes to another one. True when it was for the video. */
    boolean finger(MotionEvent e) {
        touchedAt = SystemClock.elapsedRealtime();
        if (!showing()) return false;
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
            downX = e.getX();
        } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
            float moved = e.getX() - downX;
            if (videos.size() > 1 && Math.abs(moved) > screen.getWidth() / 8f) {
                failed = 0;
                go(moved < 0 ? 1 : -1);
            } else {
                hide();
            }
        }
        return true;
    }

    /** Called every second. */
    void tick() {
        int minutes = setting(context, WAIT);
        if (BtLink.get().inCall()) {
            touched();
        } else if (showing()) {
            write();
            if (clip != null) clip.watch();
        } else if (minutes > 0 && SystemClock.elapsedRealtime() - touchedAt >= minutes * 60000L) {
            look(false, null);
        }
    }

    /** Looks for the videos in the background, because a slow stick takes seconds, and then shows them. */
    private void look(final boolean asked, final Runnable none) {
        if (looking || showing()) return;
        looking = true;
        final long from = touchedAt;
        final Set<String> skipped = new HashSet<String>(SKIPPED);
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread("idle-videos") {
            @Override
            public void run() {
                final List<File> found = new ArrayList<File>();
                for (File f : chosen(context, all(context))) if (!skipped.contains(key(f))) found.add(f);
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        looking = false;
                        // A touch meanwhile means that somebody is there.
                        if (!screen.isAttachedToWindow() || BtLink.get().inCall() || !asked && touchedAt != from) return;
                        if (found.isEmpty() && none != null) none.run();
                        show(found);
                    }
                });
            }
        }.start();
    }

    private void show(List<File> found) {
        touchedAt = SystemClock.elapsedRealtime();
        videos = found;
        if (videos.isEmpty() || showing()) return;
        failed = 0;
        Look look = new Look(context);
        cover = new FrameLayout(context);
        cover.setBackgroundColor(0xFF000000);
        cover.setKeepScreenOn(true);
        cover.setContentDescription(Words.of("Idle video"));
        LinearLayout words = look.column();
        time = look.text("", 64, 0xFFFFFFFF, true);
        time.setIncludeFontPadding(false);
        song = look.text("", 24, 0xFFFFFFFF, false);
        for (TextView t : new TextView[]{time, song}) {
            Look.oneLine(t);
            t.setShadowLayer(look.px(8), 0, look.px(1), 0xE0000000);
        }
        words.addView(time, look.wide(0));
        words.addView(song, look.wide(4));
        words.setPadding(look.px(32), 0, look.px(32), look.px(24));
        cover.addView(words, new FrameLayout.LayoutParams(Look.FILL, Look.WRAP, Gravity.BOTTOM));
        // Above the page, but under the shade of the night mode.
        screen.addView(cover, 1, new FrameLayout.LayoutParams(Look.FILL, Look.FILL));
        write();
        UsbLog.add("idle video on, " + videos.size() + " videos");
        go(1);
        if (changed != null) changed.run();
    }

    private void write() {
        int wording = setting(context, WORDS);
        Look.put(time, wording == NOTHING ? null : DrivePage.clock(context));
        String title = wording == 0 && NowPlaying.playing(context) ? NowPlaying.title(context) : null, artist = NowPlaying.artist(context);
        Look.put(song, title == null ? null : artist == null ? title : title + "    " + artist);
    }

    void hide() {
        if (!showing()) return;
        if (clip != null) clip.end();
        clip = null;
        dropHeld();
        screen.removeView(cover);
        cover = null;
        if (tell != null) Toast.makeText(context, cantPlay(tell), Toast.LENGTH_LONG).show();
        tell = null;
        if (changed != null) changed.run();
    }

    /** Shows the next video, or with -1 the one before. After the last comes the first again. */
    private void go(int step) {
        int n = videos.size();
        if (setting(context, ORDER) == SHUFFLED && n > 1) {
            // Any but the one that just played.
            at = at < 0 || at >= n ? new Random().nextInt(n) : (at + 1 + new Random().nextInt(n - 1)) % n;
        } else {
            at = ((at + step) % n + n) % n;
        }
        if (clip != null && clip.shown) {
            dropHeld();
            held = clip;
            held.release();
        } else if (clip != null) {
            clip.end();
        }
        clip = new Clip(videos.get(at));
        UsbLog.add("idle video " + (at + 1) + " of " + n);
    }

    private void dropHeld() {
        if (held != null) held.end();
        held = null;
    }

    private void fail(String why) {
        UsbLog.add("idle video failed: " + why);
        if (++failed >= videos.size()) hide();
        else go(1);
    }

    /** The unit can't open this video, so the others go on without it. */
    private void drop(File f, String why) {
        // A stick that was pulled out says nothing about the video.
        if (!f.canRead() || f.length() == 0) {
            fail(why);
            return;
        }
        UsbLog.add("idle video failed: " + why + ", left out");
        SKIPPED.add(key(f));
        remember(f, true);
        tell = "\u2068" + f.getName() + "\u2069";
        videos.remove(at);
        at--;
        if (videos.isEmpty()) hide();
        else go(1);
    }

    /**
     * One video with a picture and a player of its own. Some units can't give a second video to a
     * picture that already showed one, so nothing is shared.
     */
    private final class Clip implements TextureView.SurfaceTextureListener, MediaPlayer.OnPreparedListener,
            MediaPlayer.OnCompletionListener, MediaPlayer.OnErrorListener {
        private final File file;
        private final TextureView picture;
        private MediaPlayer player;
        private Surface surface;
        private boolean started, moved, shown;
        private int age, still, last;

        Clip(File file) {
            this.file = file;
            picture = new TextureView(context);
            picture.setSurfaceTextureListener(this);
            cover.addView(picture, 0, new FrameLayout.LayoutParams(Look.FILL, Look.FILL, Gravity.CENTER));
        }

        void end() {
            release();
            cover.removeView(picture);
        }

        private void release() {
            MediaPlayer p = player;
            player = null;
            started = false;
            if (p != null) p.release();
            if (surface != null) surface.release();
            surface = null;
        }

        /** Called every second. Some players never say that a video ended, so this looks for itself. */
        void watch() {
            age++;
            if (!started) {
                if (player != null && age >= SLOW_START) fail("no start");
                return;
            }
            int now, length;
            try {
                now = player.getCurrentPosition();
                length = player.getDuration();
            } catch (IllegalStateException broken) {
                fail("lost");
                return;
            }
            still = now == last ? still + 1 : 0;
            if (now != last && last > 0) {
                if (!moved) remember(file, false);
                moved = true;
                failed = 0;
            }
            last = now;
            int most = setting(context, SWITCH);
            if (most > 0 && age >= most && videos.size() > 1) {
                go(1);
            } else if (still >= (length > 0 && now >= length - 1000 ? 2 : STUCK)) {
                if (moved) go(1);
                else fail("stands still");
            }
        }

        @Override
        public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) {
            if (clip != this) return;
            surface = new Surface(s);
            age = 0;
            player = new MediaPlayer();
            player.setOnPreparedListener(this);
            player.setOnCompletionListener(this);
            player.setOnErrorListener(this);
            try {
                player.setDataSource(file.getPath());
                player.setSurface(surface);
                player.setVolume(0, 0);
                player.prepareAsync();
            } catch (Exception unreadable) {
                drop(file, unreadable.getClass().getSimpleName());
            }
        }

        @Override
        public void onPrepared(MediaPlayer p) {
            if (p != player) return;
            fit(p.getVideoWidth(), p.getVideoHeight());
            // A single video goes round by itself, without a new start.
            p.setLooping(videos.size() == 1);
            p.start();
            started = true;
        }

        /** Fills the screen and cuts off what sticks out, or shows all of it between black bars. */
        private void fit(int width, int height) {
            float w = picture.getWidth(), h = picture.getHeight();
            if (width <= 0 || height <= 0 || w <= 0 || h <= 0) return;
            float scale = setting(context, PICTURE) == WHOLE ? Math.min(w / width, h / height) : Math.max(w / width, h / height);
            Matrix m = new Matrix();
            m.setScale(width * scale / w, height * scale / h, w / 2, h / 2);
            picture.setTransform(m);
        }

        @Override
        public void onCompletion(MediaPlayer p) {
            if (p != player || !started) return;
            failed = 0;
            go(1);
        }

        @Override
        public boolean onError(MediaPlayer p, int what, int extra) {
            if (p != player) return true;
            // One that already played, or a media service that stopped, is not the video's fault.
            if (moved || what == MediaPlayer.MEDIA_ERROR_SERVER_DIED) fail(what + "," + extra);
            else drop(file, what + "," + extra);
            return true;
        }

        @Override
        public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
            release();
            return true;
        }

        @Override
        public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {
            if (started) fit(player.getVideoWidth(), player.getVideoHeight());
        }

        @Override
        public void onSurfaceTextureUpdated(SurfaceTexture s) {
            if (shown || clip != this || cover == null) return;
            shown = true;
            // This comes while the screen is being drawn, when no view may be taken away.
            cover.post(new Runnable() {
                @Override
                public void run() { if (clip == Clip.this) dropHeld(); }
            });
        }
    }
}
