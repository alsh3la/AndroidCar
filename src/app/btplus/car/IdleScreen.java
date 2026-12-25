package app.btplus.car;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.MediaPlayer;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * Plays the videos of the stick, without sound, when nobody has touched the screen for a while.
 * Off until the person turns it on in Setup.
 */
final class IdleScreen implements TextureView.SurfaceTextureListener, MediaPlayer.OnPreparedListener,
        MediaPlayer.OnCompletionListener, MediaPlayer.OnErrorListener {
    static final int[] MINUTES = {0, 1, 2, 5, 10};

    private final Context context;
    private final FrameLayout screen;
    private long touchedAt = SystemClock.elapsedRealtime();
    private FrameLayout cover;
    private TextureView picture;
    private TextView time, song;
    private MediaPlayer player;
    private Surface surface;
    private List<File> videos = new ArrayList<File>();
    private int at, failed;

    IdleScreen(Context c, FrameLayout screen) {
        context = c;
        this.screen = screen;
    }

    static int minutes(Context c) { return c.getSharedPreferences("look", Context.MODE_PRIVATE).getInt("idle", 0); }

    static void setMinutes(Context c, int m) {
        c.getSharedPreferences("look", Context.MODE_PRIVATE).edit().putInt("idle", m).apply();
    }

    static List<File> videos(Context c) { return Stick.files(c, Stick.VIDEOS, ".mp4", ".m4v"); }

    boolean showing() { return cover != null; }

    /** Any touch or key. Returns true when it only closed the video. */
    boolean touched() {
        touchedAt = SystemClock.elapsedRealtime();
        if (!showing()) return false;
        hide();
        return true;
    }

    /** Called every second. */
    void tick() {
        int minutes = minutes(context);
        if (BtLink.get().inCall()) {
            touched();
        } else if (showing()) {
            write();
        } else if (minutes > 0 && SystemClock.elapsedRealtime() - touchedAt >= minutes * 60000L) {
            show();
        }
    }

    void show() {
        touchedAt = SystemClock.elapsedRealtime();
        videos = videos(context);
        if (videos.isEmpty() || showing()) return;
        at %= videos.size();
        failed = 0;
        Look look = new Look(context);
        cover = new FrameLayout(context);
        cover.setBackgroundColor(0xFF000000);
        cover.setKeepScreenOn(true);
        cover.setContentDescription(Words.of("Idle video"));
        picture = new TextureView(context);
        picture.setSurfaceTextureListener(this);
        cover.addView(picture, new FrameLayout.LayoutParams(Look.FILL, Look.FILL, Gravity.CENTER));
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
    }

    private void write() {
        time.setText(DrivePage.clock(context));
        String title = NowPlaying.playing(context) ? NowPlaying.title(context) : null, artist = NowPlaying.artist(context);
        Look.put(song, title == null ? null : artist == null ? title : title + "    " + artist);
    }

    void hide() {
        if (!showing()) return;
        release();
        screen.removeView(cover);
        cover = null;
        picture = null;
    }

    private void release() {
        if (player != null) player.release();
        player = null;
    }

    private void play() {
        release();
        if (surface == null) return;
        player = new MediaPlayer();
        player.setOnPreparedListener(this);
        player.setOnCompletionListener(this);
        player.setOnErrorListener(this);
        try {
            player.setDataSource(videos.get(at).getPath());
            player.setSurface(surface);
            player.setVolume(0, 0);
            player.prepareAsync();
        } catch (Exception unreadable) {
            skip(unreadable.getClass().getSimpleName());
        }
    }

    private void skip(String why) {
        UsbLog.add("idle video failed: " + why);
        at = (at + 1) % videos.size();
        if (++failed >= videos.size()) hide();
        else play();
    }

    @Override
    public void onPrepared(MediaPlayer p) {
        if (p != player || picture == null) return;
        failed = 0;
        fill(p.getVideoWidth(), p.getVideoHeight());
        p.setLooping(videos.size() == 1);
        p.start();
    }

    /** Fills the screen and cuts off what sticks out, so the picture is not stretched. */
    private void fill(int width, int height) {
        float w = picture.getWidth(), h = picture.getHeight();
        if (width <= 0 || height <= 0 || w <= 0 || h <= 0) return;
        float scale = Math.max(w / width, h / height);
        Matrix m = new Matrix();
        m.setScale(width * scale / w, height * scale / h, w / 2, h / 2);
        picture.setTransform(m);
    }

    @Override
    public void onCompletion(MediaPlayer p) {
        if (p != player || !showing()) return;
        at = (at + 1) % videos.size();
        play();
    }

    @Override
    public boolean onError(MediaPlayer p, int what, int extra) {
        if (p == player && showing()) skip(what + "," + extra);
        return true;
    }

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) {
        surface = new Surface(s);
        play();
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
        release();
        if (surface != null) surface.release();
        surface = null;
        return true;
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) {
        if (player != null && player.isPlaying()) fill(player.getVideoWidth(), player.getVideoHeight());
    }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture s) {}
}
