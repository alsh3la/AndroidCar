package app.btplus.car;

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;

/** Plays one video, once, with its sound. The picture is hidden while the car drives. */
final class VideoScreen implements TextureView.SurfaceTextureListener, MediaPlayer.OnPreparedListener,
        MediaPlayer.OnCompletionListener, MediaPlayer.OnErrorListener, AudioManager.OnAudioFocusChangeListener {
    private static final int BUTTONS_MS = 4000, STEP_MS = 10000;

    /** What the phone is told and may ask. Null while no video is on the screen. */
    private static volatile VideoScreen current;
    private volatile File file;
    private volatile int positionMs, lengthMs;
    private volatile boolean wanted;

    private final Context context;
    private final FrameLayout screen;
    private final Runnable changed;
    private final AudioManager audio;
    private final Handler clock = new Handler(Looper.getMainLooper());
    private FrameLayout cover;
    private View buttons, blind;
    private IconButton play;
    private ProgressLine progress;
    private TextView elapsed, total;
    private TextureView picture;
    private Surface surface;
    private MediaPlayer player;
    private boolean ready, inCall, resumeLater;
    private long touchedAt;

    /** Changed runs when the video comes or goes. */
    VideoScreen(Context c, FrameLayout screen, Runnable changed) {
        context = c;
        this.screen = screen;
        this.changed = changed;
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
    }

    boolean showing() { return cover != null; }

    void open(File f) {
        close();
        if (BtLink.get().inCall()) {
            tell("Videos wait until the call ends.");
            return;
        }
        SongPlayer.get(context).pause();
        BtLink.get().leaveSound();
        if (audio.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            tell("Another app is using the sound.");
            return;
        }
        file = f;
        wanted = true;
        current = this;
        UsbLog.add("video starts, " + Videos.size(f));
        lay();
        Speed.listen(context, true);
        changed.run();
        clock.post(tick);
    }

    private void lay() {
        final Look look = new Look(context);
        cover = new FrameLayout(context);
        cover.setBackgroundColor(0xFF000000);
        cover.setKeepScreenOn(true);
        cover.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        cover.setContentDescription(Words.of("Video"));
        cover.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { showButtons(buttons.getVisibility() != View.VISIBLE); }
        });
        picture = new TextureView(context);
        picture.setSurfaceTextureListener(this);
        cover.addView(picture, new FrameLayout.LayoutParams(Look.FILL, Look.FILL));

        TextView driving = look.text(Words.of("The picture is hidden while you drive. The sound goes on."), 28, 0xFFFFFFFF, true);
        Look.center(driving);
        driving.setBackgroundColor(0xFF000000);
        driving.setPadding(look.px(60), 0, look.px(60), 0);
        blind = driving;
        blind.setVisibility(View.GONE);
        cover.addView(blind, new FrameLayout.LayoutParams(Look.FILL, Look.FILL));

        FrameLayout over = new FrameLayout(context);
        LinearLayout top = look.row();
        top.setBackgroundColor(0x99000000);
        top.setPadding(look.px(28), look.px(12), look.px(20), look.px(12));
        TextView title = look.text(Videos.title(file), 26, 0xFFFFFFFF, true);
        Look.oneLine(title);
        top.addView(title, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        IconButton shut = new IconButton(context, Signs.CLOSE, Words.of("Close video"), 0x40FFFFFF, 0xFFFFFFFF).signPart(0.44f);
        shut.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { close(); }
        });
        top.addView(shut, look.at(look.px(68), look.px(68), 0, 16, 0));
        over.addView(top, new FrameLayout.LayoutParams(Look.FILL, Look.WRAP, Gravity.TOP));

        LinearLayout below = look.row();
        below.setBackgroundColor(0x99000000);
        below.setPadding(look.px(24), look.px(12), look.px(28), look.px(14));
        IconButton back = new IconButton(context, Signs.PREVIOUS, Words.of("Back 10 seconds"), 0x40FFFFFF, 0xFFFFFFFF);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { move(-STEP_MS); }
        });
        play = new IconButton(context);
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { toggle(); }
        });
        IconButton ahead = new IconButton(context, Signs.NEXT, Words.of("Ahead 10 seconds"), 0x40FFFFFF, 0xFFFFFFFF);
        ahead.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { move(STEP_MS); }
        });
        below.addView(back, look.at(look.px(68), look.px(68), 0, 0, 10));
        below.addView(play, look.at(look.px(84), look.px(84), 0, 0, 10));
        below.addView(ahead, look.at(look.px(68), look.px(68), 0, 0, 20));
        elapsed = look.text("", 20, 0xFFFFFFFF, false);
        total = look.text("", 20, 0xFFFFFFFF, false);
        progress = new ProgressLine(context, 0x55FFFFFF, look.accent, look.px(8));
        progress.setContentDescription(Words.of("Place in the video"));
        progress.setSeeker(new ProgressLine.Seeker() {
            @Override
            public void onSeek(float part) { seek((int) (part * lengthMs)); }
        });
        below.addView(elapsed, look.at(Look.WRAP, Look.WRAP, 0, 0, 8));
        below.addView(progress, new LinearLayout.LayoutParams(0, look.px(64), 1));
        below.addView(total, look.at(Look.WRAP, Look.WRAP, 0, 8, 0));
        // A touch between the buttons doesn't hide them.
        below.setClickable(true);
        over.addView(below, new FrameLayout.LayoutParams(Look.FILL, Look.WRAP, Gravity.BOTTOM));
        buttons = over;
        cover.addView(over, new FrameLayout.LayoutParams(Look.FILL, Look.FILL));
        // Above the page, but under the shade of the night mode.
        screen.addView(cover, 1, new FrameLayout.LayoutParams(Look.FILL, Look.FILL));
        showButtons(true);
        write();
    }

    private void showButtons(boolean on) {
        touchedAt = SystemClock.elapsedRealtime();
        buttons.setVisibility(on ? View.VISIBLE : View.GONE);
    }

    private void tell(String words) { Toast.makeText(context, Words.of(words), Toast.LENGTH_LONG).show(); }

    // ---- Steering ------------------------------------------------------------------------

    void toggle() {
        resumeLater = false;
        play(!wanted);
        showButtons(true);
    }

    private void play(boolean on) {
        if (on && !wanted && audio.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return;
        if (on) BtLink.get().leaveSound();
        wanted = on;
        if (ready && on) player.start();
        else if (ready) player.pause();
        write();
    }

    void move(int by) { seek(positionMs + by); }

    private void seek(int ms) {
        if (!ready) return;
        positionMs = Math.max(0, Math.min(lengthMs - 500, ms));
        player.seekTo(positionMs);
        showButtons(true);
        write();
    }

    void close() {
        if (!showing()) return;
        clock.removeCallbacks(tick);
        release();
        audio.abandonAudioFocus(this);
        screen.removeView(cover);
        cover = null;
        file = null;
        wanted = resumeLater = inCall = false;
        positionMs = lengthMs = 0;
        if (current == this) current = null;
        changed.run();
    }

    private void release() {
        ready = false;
        if (player != null) player.release();
        player = null;
        if (surface != null) surface.release();
        surface = null;
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            boolean call = BtLink.get().inCall();
            if (call != inCall) {
                // The call page is under the video.
                inCall = call;
                if (call) {
                    boolean was = wanted;
                    play(false);
                    resumeLater = was;
                } else if (resumeLater) {
                    resumeLater = false;
                    play(true);
                }
                cover.setVisibility(call ? View.GONE : View.VISIBLE);
            }
            blind.setVisibility(Speed.driving(blind.getVisibility() == View.VISIBLE) ? View.VISIBLE : View.GONE);
            if (wanted && SystemClock.elapsedRealtime() - touchedAt > BUTTONS_MS) buttons.setVisibility(View.GONE);
            if (ready) positionMs = player.getCurrentPosition();
            write();
            clock.postDelayed(this, 500);
        }
    };

    private void write() {
        if (cover == null) return;
        play.set(wanted ? IconButton.PAUSE : IconButton.PLAY, Words.of(wanted ? "Pause video" : "Play video"), new Look(context).accent, Look.ON_ACCENT);
        progress.setPart(lengthMs > 0 ? (float) positionMs / lengthMs : 0);
        Look.put(elapsed, time(positionMs));
        Look.put(total, time(lengthMs));
    }

    private static String time(int ms) {
        int s = ms / 1000;
        return s < 3600 ? String.format(java.util.Locale.US, "%d:%02d", s / 60, s % 60)
                : String.format(java.util.Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60);
    }

    // ---- The phone -----------------------------------------------------------------------

    /** What plays now, for the phone: id, place and length. Null when nothing does. */
    static org.json.JSONObject now() throws org.json.JSONException {
        VideoScreen v = current;
        File f = v == null ? null : v.file;
        return f == null ? null : new org.json.JSONObject().put("id", Videos.id(f)).put("name", Videos.title(f))
                .put("at", v.positionMs).put("length", v.lengthMs).put("playing", v.wanted);
    }

    /** Main thread only. False when no video is on the screen. */
    static void press(String what) {
        VideoScreen v = current;
        if (v == null || !v.showing()) return;
        if (what.equals("toggle")) v.toggle();
        else if (what.equals("stop")) v.close();
        else if (what.equals("back")) v.move(-STEP_MS);
        else if (what.equals("ahead")) v.move(STEP_MS);
    }

    // ---- The player ----------------------------------------------------------------------

    @Override
    public void onSurfaceTextureAvailable(SurfaceTexture s, int w, int h) {
        if (cover == null || player != null) return;
        surface = new Surface(s);
        player = new MediaPlayer();
        player.setAudioStreamType(AudioManager.STREAM_MUSIC);
        player.setOnPreparedListener(this);
        player.setOnCompletionListener(this);
        player.setOnErrorListener(this);
        try {
            player.setDataSource(file.getPath());
            player.setSurface(surface);
            player.prepareAsync();
        } catch (Exception unreadable) {
            failed(unreadable.getClass().getSimpleName());
        }
    }

    @Override
    public void onPrepared(MediaPlayer p) {
        if (p != player) return;
        ready = true;
        lengthMs = Math.max(0, p.getDuration());
        fit();
        if (positionMs > 0) p.seekTo(positionMs);
        if (wanted) p.start();
        write();
    }

    /** Shows the whole picture, with black bars where it doesn't fit. */
    private void fit() {
        float w = picture.getWidth(), h = picture.getHeight(), vw = player.getVideoWidth(), vh = player.getVideoHeight();
        if (w <= 0 || h <= 0 || vw <= 0 || vh <= 0) return;
        float scale = Math.min(w / vw, h / vh);
        Matrix m = new Matrix();
        m.setScale(vw * scale / w, vh * scale / h, w / 2, h / 2);
        picture.setTransform(m);
    }

    @Override
    public void onCompletion(MediaPlayer p) { if (p == player && ready) close(); }

    @Override
    public boolean onError(MediaPlayer p, int what, int extra) {
        if (p == player) failed(what + "," + extra);
        return true;
    }

    private void failed(String why) {
        UsbLog.add("video failed: " + why);
        close();
        tell("This unit can't play that video. Send it from Grim to convert it.");
    }

    @Override
    public boolean onSurfaceTextureDestroyed(SurfaceTexture s) {
        release();
        return true;
    }

    @Override
    public void onSurfaceTextureSizeChanged(SurfaceTexture s, int w, int h) { if (ready) fit(); }

    @Override
    public void onSurfaceTextureUpdated(SurfaceTexture s) {}

    @Override
    public void onAudioFocusChange(int change) {
        if (change == AudioManager.AUDIOFOCUS_LOSS) {
            resumeLater = false;
            if (wanted) play(false);
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT && wanted) {
            play(false);
            resumeLater = true;
        } else if (change == AudioManager.AUDIOFOCUS_GAIN && resumeLater && !inCall) {
            resumeLater = false;
            play(true);
        }
    }
}
