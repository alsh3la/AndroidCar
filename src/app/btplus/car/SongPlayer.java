package app.btplus.car;

import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.MediaPlayer;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Plays the songs of the picked folder through the unit's normal sound. Main thread only. */
final class SongPlayer implements BtLink.Listener, AudioManager.OnAudioFocusChangeListener,
        MediaPlayer.OnPreparedListener, MediaPlayer.OnCompletionListener, MediaPlayer.OnErrorListener {
    interface Listener {
        void onPlayerChanged();
    }

    private static SongPlayer instance;

    static SongPlayer get(Context c) {
        if (instance == null) instance = new SongPlayer(c.getApplicationContext());
        return instance;
    }

    private final Context context;
    private final AudioManager audio;
    private final List<Listener> listeners = new ArrayList<Listener>();
    private boolean shuffle, repeatOne;
    /** The songs in the order of the list, for when shuffle is turned off. */
    private List<SongLibrary.Song> ordered = new ArrayList<SongLibrary.Song>();
    private List<SongLibrary.Song> queue = new ArrayList<SongLibrary.Song>();
    private int at = -1, failures;
    private MediaPlayer player;
    private MediaSession session;
    private BtLink bt;
    private boolean ready, wanted, resumeLater, inCall;
    private int lastSource;
    private String problem;

    private SongPlayer(Context c) {
        context = c;
        audio = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        shuffle = c.getSharedPreferences("songs", Context.MODE_PRIVATE).getBoolean("shuffle", false);
        repeatOne = c.getSharedPreferences("songs", Context.MODE_PRIVATE).getBoolean("repeatOne", false);
    }

    void add(Listener l) { if (!listeners.contains(l)) listeners.add(l); }
    void remove(Listener l) { listeners.remove(l); }

    SongLibrary.Song song() { return at < 0 ? null : queue.get(at); }
    /** True while a song plays or is about to. */
    boolean playing() { return wanted; }
    String problem() { return problem; }
    long positionMs() { return ready ? player.getCurrentPosition() : 0; }
    long lengthMs() { return ready ? Math.max(0, player.getDuration()) : 0; }

    void play(List<SongLibrary.Song> songs, int index) {
        ordered = new ArrayList<SongLibrary.Song>(songs);
        failures = 0;
        open(arrange(ordered.get(index)));
    }

    /** Fills the queue in list order or mixed, and returns the place of the song in it. */
    private int arrange(SongLibrary.Song now) {
        queue = new ArrayList<SongLibrary.Song>(ordered);
        if (!shuffle) return queue.indexOf(now);
        Collections.shuffle(queue);
        queue.remove(now);
        queue.add(0, now);
        return 0;
    }

    boolean shuffle() { return shuffle; }
    boolean repeatOne() { return repeatOne; }

    void setShuffle(boolean on) {
        shuffle = on;
        context.getSharedPreferences("songs", Context.MODE_PRIVATE).edit().putBoolean("shuffle", on).apply();
        if (at >= 0) at = arrange(song());
        changed();
    }

    void setRepeatOne(boolean on) {
        repeatOne = on;
        context.getSharedPreferences("songs", Context.MODE_PRIVATE).edit().putBoolean("repeatOne", on).apply();
        changed();
    }

    void toggle() {
        if (wanted) pause();
        else if (at >= 0) resume();
    }

    void next() { if (at >= 0) skip(1); }

    void previous() {
        if (at < 0) return;
        // As on other players: the first press goes back to the start of the song.
        if (positionMs() > 5000) seek(0);
        else skip(-1);
    }

    private void skip(int by) {
        failures = 0;
        open((at + by + queue.size()) % queue.size());
    }

    void seek(long ms) {
        if (ready) player.seekTo((int) ms);
        changed();
    }

    void pause() {
        resumeLater = false;
        hold();
    }

    private void hold() {
        if (!wanted) return;
        wanted = false;
        if (ready) player.pause();
        changed();
    }

    private void resume() {
        if (!takeSound()) return;
        wanted = true;
        problem = null;
        if (player == null) open(at);
        else if (ready) player.start();
        changed();
    }

    private void open(int index) {
        at = index;
        release();
        problem = null;
        if (!takeSound()) return;
        wanted = true;
        player = new MediaPlayer();
        player.setAudioStreamType(AudioManager.STREAM_MUSIC);
        player.setOnPreparedListener(this);
        player.setOnCompletionListener(this);
        player.setOnErrorListener(this);
        try {
            player.setDataSource(song().file.getPath());
            player.prepareAsync();
        } catch (Exception e) {
            failed(e.getClass().getSimpleName());
            return;
        }
        changed();
    }

    private void release() {
        ready = false;
        if (player == null) return;
        player.release();
        player = null;
    }

    private void failed(String why) {
        UsbLog.add("song failed: " + why);
        release();
        // One bad file is skipped. When all fail, the stick is probably out.
        if (++failures < Math.min(queue.size(), 5) && song().file.getParentFile().isDirectory()) {
            open((at + 1) % queue.size());
            return;
        }
        wanted = false;
        problem = song().file.isFile() ? Words.of("This song can't be played.") : Words.of("The song isn't there. Is the USB stick in?");
        changed();
    }

    /** Stops Bluetooth music and asks Android for the speakers. */
    private boolean takeSound() {
        BtLink now = BtLink.get();
        if (bt != now) {
            if (bt != null) bt.remove(this);
            bt = now;
            bt.add(this);
        }
        if (bt.inCall()) {
            problem = Words.of("Songs wait until the call ends.");
            changed();
            return false;
        }
        bt.leaveSound();
        lastSource = bt.source();
        if (audio.requestAudioFocus(this, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
            problem = Words.of("Another app is using the sound.");
            changed();
            return false;
        }
        UsbLog.add("song starts, sound source " + lastSource);
        return true;
    }

    @Override
    public void onPrepared(MediaPlayer p) {
        if (p != player) return;
        ready = true;
        failures = 0;
        if (wanted) player.start();
        changed();
    }

    @Override
    public void onCompletion(MediaPlayer p) {
        if (p != player || !ready) return;
        if (repeatOne) open(at);
        else skip(1);
    }

    @Override
    public boolean onError(MediaPlayer p, int what, int extra) {
        if (p == player) failed(what + "," + extra);
        return true;
    }

    @Override
    public void onAudioFocusChange(int change) {
        if (change == AudioManager.AUDIOFOCUS_LOSS) {
            pause();
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
            if (wanted) {
                hold();
                resumeLater = true;
            }
        } else if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            if (ready) player.setVolume(0.3f, 0.3f);
        } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
            if (ready) player.setVolume(1f, 1f);
            comeBack();
        }
    }

    private void comeBack() {
        if (!resumeLater || inCall) return;
        resumeLater = false;
        resume();
    }

    /** The module's calls and Bluetooth music don't go through Android, so they are watched here. */
    @Override
    public void onBtChanged() {
        if (bt.inCall() != inCall) {
            inCall = bt.inCall();
            if (inCall && wanted) {
                hold();
                resumeLater = true;
            } else if (!inCall) {
                comeBack();
            }
        }
        int source = bt.source();
        if (source != lastSource) {
            lastSource = source;
            if (wanted) UsbLog.add("sound source " + source + " during a song");
            if (bt.bluetoothSound()) pause();
        }
    }

    private void changed() {
        if (wanted) context.startService(new Intent(context, SongService.class));
        else context.stopService(new Intent(context, SongService.class));
        tellAndroid();
        for (Listener l : new ArrayList<Listener>(listeners)) l.onPlayerChanged();
    }

    /** Lets the unit's media keys and other screens see and steer the song. */
    private void tellAndroid() {
        SongLibrary.Song s = song();
        if (s == null) return;
        if (session == null) {
            session = new MediaSession(context, "Bluetooth+");
            session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
            session.setCallback(new MediaSession.Callback() {
                @Override
                public void onPlay() { if (!wanted) toggle(); }
                @Override
                public void onPause() { pause(); }
                @Override
                public void onSkipToNext() { next(); }
                @Override
                public void onSkipToPrevious() { previous(); }
            });
        }
        session.setMetadata(new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, s.title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, s.artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, s.album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, lengthMs()).build());
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(wanted ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, positionMs(), 1f).build());
        session.setActive(wanted || resumeLater);
    }
}
