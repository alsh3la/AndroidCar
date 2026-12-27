package app.btplus.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

/** The music here as a phone's remote control sees and steers it. Called by the workers of the phone link. */
final class Desk {
    private static final long PATIENCE_MS = 5000;
    private static final int COVER = 600;

    private static final Handler main = new Handler(Looper.getMainLooper());

    private Desk() {}

    /** The player and the Bluetooth link belong to the main thread. */
    private static <T> T there(Callable<T> work) throws Exception {
        FutureTask<T> f = new FutureTask<T>(work);
        main.post(f);
        return f.get(PATIENCE_MS, TimeUnit.MILLISECONDS);
    }

    /** {"title", "artist", "playing", "at", "length", "file", "seek", "shuffle", "phone", "once"}; once: presses can have a number; without a title nothing is known to play. */
    static String state(final Context c) throws Exception {
        return there(new Callable<String>() {
            @Override
            public String call() throws Exception {
                boolean file = NowPlaying.isFile(c);
                return new JSONObject().putOpt("title", NowPlaying.title(c)).putOpt("artist", NowPlaying.artist(c))
                        .put("playing", NowPlaying.playing(c)).put("at", NowPlaying.positionMs(c)).put("length", NowPlaying.lengthMs(c))
                        .put("file", file).put("seek", file || CarServer.get(c).seeker() != null)
                        .put("shuffle", SongPlayer.get(c).shuffle()).put("phone", BtLink.get().connected()).put("once", true).toString();
            }
        });
    }

    /** False for a press that isn't known. */
    static boolean press(final Context c, final String what, final long ms) throws Exception {
        return there(new Callable<Boolean>() {
            @Override
            public Boolean call() {
                SongPlayer p = SongPlayer.get(c);
                if ("toggle".equals(what)) {
                    if (NowPlaying.lastFile(c) != null) p.toggle();
                    else NowPlaying.toggle(c);
                } else if ("next".equals(what)) NowPlaying.next(c);
                else if ("previous".equals(what)) NowPlaying.previous(c);
                else if ("shuffle".equals(what)) p.setShuffle(!p.shuffle());
                else if ("seek".equals(what) && NowPlaying.isFile(c)) p.seek(Math.max(0, Math.min(ms, p.lengthMs())));
                else if ("seek".equals(what)) {
                    ProgressLine.Seeker s = CarServer.get(c).seeker();
                    long length = NowPlaying.lengthMs(c);
                    if (s != null && length > 0) s.onSeek(Math.max(0, Math.min(1, (float) ms / length)));
                } else return false;
                return true;
            }
        });
    }

    /** Plays this song, and goes on with the songs around it. False when it isn't there. */
    static boolean pick(final Context c, final String at) throws Exception {
        return there(new Callable<Boolean>() {
            @Override
            public Boolean call() {
                List<SongLibrary.Song> all = SongLibrary.get(c).songs();
                for (int i = 0; i < all.size(); i++) {
                    if (!at.equals(StickFiles.place(c, all.get(i).file))) continue;
                    SongPlayer.get(c).play(all, i);
                    return true;
                }
                return false;
            }
        });
    }

    /** The cover of what plays as a JPEG, or null. */
    static byte[] cover(final Context c) throws Exception {
        final CountDownLatch came = new CountDownLatch(1);
        final Bitmap[] cover = {null};
        final Covers.Listener l = new Covers.Listener() {
            @Override
            public void onCover(Bitmap b) {
                cover[0] = b;
                came.countDown();
            }

            @Override
            public boolean wanted() { return came.getCount() > 0; }
        };
        main.post(new Runnable() {
            @Override
            public void run() {
                SongLibrary.Song file = NowPlaying.file(c);
                if (NowPlaying.title(c) == null) came.countDown();
                else if (file != null) Covers.ofFile(c, file, COVER, true, l);
                else Covers.ofPlaying(c, NowPlaying.title(c), NowPlaying.artist(c), COVER, l);
            }
        });
        came.await(PATIENCE_MS, TimeUnit.MILLISECONDS);
        Bitmap b = cover[0];
        if (b == null) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 85, out);
        return out.toByteArray();
    }
}
