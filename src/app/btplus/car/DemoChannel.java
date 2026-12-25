package app.btplus.car;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.SystemClock;

import java.util.ArrayList;
import java.util.List;

/**
 * Plays the module's part with made-up phones and songs, to try the app on a phone or a
 * simulator. Once a folder is picked on the Songs page, its songs play as if they came from the
 * phone. Used only when the person turns it on.
 */
final class DemoChannel implements Channel, MediaPlayer.OnCompletionListener {
    /** Has the same two fields as Topway's own reply object. */
    public static final class Reply {
        public final Object obj3, obj4;

        Reply(String first, String second) {
            obj3 = first;
            obj4 = second;
        }
    }

    private static final String[][] SAVED = {{"02AA00000001", "Demo phone"}, {"02AA00000002", "Family phone"}};
    private static final String[][] NEW = {{"02AA00000003", "Guest phone"}, {"02AA00000004", "Tablet"}};
    private static final String[][] SONGS = {
            {"Morning Drive", "Demo Band-#Road Songs", "214000"},
            {"طريق البحر", "فرقة تجريبية-#أغاني الطريق", "187000"},
            {"A Much Longer Song Title That Needs Two Lines", "Another Demo Band-#Night Route", "302000"}};

    /** Dialing this in the demo makes a call come in instead. */
    static final String INCOMING = "0000";
    private static final String[][] PEOPLE = {{"+97300000001", "Ali Demo"}, {"+97300000002", "سارة"},
            {"+97300000003", "Family"}, {"+97300000004", "Garage"}, {"+97300000005", "Office"},
            {"+97300000006", "Zain Demo"}};

    private String name = "Demo unit", pin = "0000";
    private Handler out;
    private String[] phone = SAVED[0];
    private int song;
    private boolean playing;
    private long position = 42000, since;
    /** The person's own songs, which replace the made-up ones. Set on the main thread. */
    private volatile List<SongLibrary.Song> files = new ArrayList<SongLibrary.Song>();
    private MediaPlayer player;
    private boolean pausedByCall;
    private volatile boolean closed;

    void setFiles(List<SongLibrary.Song> songs) { files = new ArrayList<SongLibrary.Song>(songs); }

    /** Ends the sound. Called on the worker, like every command. */
    @Override
    public void close() {
        closed = true;
        release();
    }

    private void release() {
        if (player != null) player.release();
        player = null;
    }

    private boolean real() { return !files.isEmpty(); }

    /** Opens the current file. Files that can't be played are skipped. */
    private void load() {
        release();
        for (int tries = 0; tries < Math.min(5, files.size()) && !closed; tries++) {
            song %= files.size();
            player = new MediaPlayer();
            try {
                player.setDataSource(files.get(song).file.getPath());
                player.prepare();
                player.setOnCompletionListener(this);
                return;
            } catch (Exception broken) {
                release();
                song++;
            }
        }
    }

    private void play(boolean on) {
        position = position();
        since = SystemClock.elapsedRealtime();
        playing = on;
        if (!real()) return;
        if (player == null) load();
        if (player == null) playing = false;
        else if (on) player.start();
        else if (player.isPlaying()) player.pause();
    }

    private void skip(int by) {
        int count = real() ? files.size() : SONGS.length;
        song = (song % count + by + count) % count;
        position = 0;
        since = SystemClock.elapsedRealtime();
        release();
        play(true);
        music();
    }

    @Override
    public void onCompletion(MediaPlayer p) {
        if (p == player) skip(1);
    }

    private static final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

    /** A made-up cover for a made-up song. */
    static Bitmap cover(String title, int size) {
        Bitmap b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(b);
        float hue = (title.hashCode() & 0x7fffffff) % 360, s = size;
        paint.setShader(new LinearGradient(0, 0, 0, s, Color.HSVToColor(new float[]{hue, 0.75f, 0.55f}),
                Color.HSVToColor(new float[]{(hue + 45) % 360, 0.6f, 0.95f}), Shader.TileMode.CLAMP));
        c.drawRect(0, 0, s, s, paint);
        paint.setShader(null);
        paint.setColor(0xFFFFF1CF);
        c.drawCircle(s * 0.66f, s * 0.42f, s * 0.16f, paint);
        for (int i = 0; i < 4; i++) {
            paint.setColor(Color.HSVToColor(new float[]{(hue + 330) % 360, 0.7f, 0.42f - i * 0.09f}));
            c.drawOval(-s * 0.3f + i * s * 0.18f, s * (0.58f + i * 0.09f), s * (1.0f + i * 0.14f), s * 1.6f, paint);
        }
        return b;
    }

    @Override
    public String open(Handler replies) {
        out = replies;
        return null;
    }

    @Override
    public String send(int command, int... n) {
        int first = n.length > 0 ? n[0] : 0;
        switch (command) {
            case 3:
                if (first == 3) {
                    for (int i = 0; i < SAVED.length; i++) reply(0, 4, i + 1, 0, SAVED[i][0], SAVED[i][1]);
                } else if (phone != null) {
                    reply(0, 4, 0, 0, phone[0], phone[1]);
                }
                break;
            case 6:
                phone = null;
                play(false);
                reply(200, 7, 0, 0, null, null);
                break;
            case 8:
                reply(0, 9, phone == null ? 1 : 3, 0, null, null);
                break;
            case 10:
                if (first == 1) {
                    holdForCall();
                    reply(300, 11, 2, 0, null, null);
                }
                else if (first == 0 || first == 2) endCall();
                break;
            case 22:
                if (first == 1) reply(0, 23, 1, 0, null, null);
                if (first == 1 || first == 255) {
                    for (int i = 0; i < PEOPLE.length; i++) reply(first == 1 ? 250 * i : 0, 24, i, 0, PEOPLE[i][0], PEOPLE[i][1]);
                }
                if (first == 1) reply(1600, 23, 0, 0, null, null);
                break;
            case 26:
                reply(0, 27, 2 << 24 | 1 << 24, 0, PEOPLE[2][0], PEOPLE[2][1]);
                reply(0, 27, 1, 0, PEOPLE[4][0], PEOPLE[4][1]);
                reply(0, 27, 1 << 24 | 2, 0, "+97300000009", null);
                break;
            case 40465:
                music();
                break;
            case 20:
                if (phone == null) break;
                if (first >= 2) {
                    skip(first == 2 ? 1 : -1);
                } else {
                    play(first == 0 && !playing);
                    music();
                }
                break;
            case 28:
                if (first == 255) {
                    for (int i = 0; i < NEW.length; i++) reply(900 * (i + 1), 29, i + 1, 0, NEW[i][0], NEW[i][1]);
                    reply(4000, 29, 0, 0, null, null);
                } else if (first > 0 && first <= NEW.length) {
                    join(NEW[first - 1]);
                }
                break;
            case 30:
                reply(0, 31, 0, 0, name, null);
                break;
            case 32:
                reply(0, 33, 0, 0, pin, null);
                break;
            default:
                break;
        }
        return null;
    }

    @Override
    public String sendText(int command, int number, String text) {
        if (command == 30) {
            name = text;
        } else if (command == 32) {
            pin = text;
        } else if (command == 10) {
            String[] who = {text, null};
            for (String[] p : PEOPLE) if (p[0].equals(text)) who = p;
            if (INCOMING.equals(text)) who = PEOPLE[0];
            holdForCall();
            reply(0, 11, INCOMING.equals(text) ? 1 : 4, 0, who[0], who[1]);
            if (!INCOMING.equals(text)) reply(2500, 11, 2, 0, who[0], who[1]);
        } else {
            for (String[] p : SAVED) if (p[0].equals(text)) join(p);
        }
        return null;
    }

    @Override
    public String sendBytes(int command, int number, byte[] data) { return null; }

    @Override
    public int ask(int command) { return 0; }

    /** A phone pauses its music by itself during a call. */
    private void holdForCall() {
        if (!playing) return;
        pausedByCall = true;
        play(false);
        music();
    }

    private void endCall() {
        out.removeMessages(11);
        reply(0, 11, 0, 0, null, null);
        if (!pausedByCall) return;
        pausedByCall = false;
        play(true);
        music();
    }

    private void join(String[] p) {
        phone = p;
        reply(1500, 7, 2, 0, null, null);
    }

    private long position() {
        if (real()) return player == null ? 0 : player.getCurrentPosition();
        long p = position + (playing ? SystemClock.elapsedRealtime() - since : 0);
        return Math.min(p, Long.parseLong(SONGS[song][2]));
    }

    private void music() {
        if (real()) {
            if (player == null) load();
            if (player == null) return;
            SongLibrary.Song f = files.get(song);
            reply(0, 55, 0, 0, f.title, (f.artist == null ? "" : f.artist) + "-#" + (f.album == null ? "" : f.album));
            reply(0, 71, (int) position(), player.getDuration(), null, null);
            reply(0, 21, playing ? 1 : 0, 0, null, null);
            return;
        }
        song %= SONGS.length;
        String[] s = SONGS[song];
        reply(0, 55, 0, 0, s[0], s[1]);
        reply(0, 71, (int) position(), Integer.parseInt(s[2]), null, null);
        reply(0, 21, playing ? 1 : 0, 0, null, null);
    }

    private void reply(long delay, int what, int a, int b, String first, String second) {
        Object o = first == null && second == null ? null : new Reply(first, second);
        out.sendMessageDelayed(out.obtainMessage(what, a, b, o), delay);
    }
}
