package app.btplus.car;

import android.content.Context;

/** The one song that plays now, whether it is a file on the unit or comes from the phone. */
final class NowPlaying {
    /** True while the last thing that played was a file. */
    private static boolean local;

    private NowPlaying() {}

    /** After a start, the restored file shows until the phone plays something. */
    static void fileFirst() { local = true; }

    static boolean isFile(Context c) {
        SongPlayer p = SongPlayer.get(c);
        if (p.playing()) local = true;
        else if (p.song() == null || BtLink.get().playing()) local = false;
        return local;
    }

    static SongLibrary.Song file(Context c) { return isFile(c) ? SongPlayer.get(c).song() : null; }

    /** Null when nothing is known to play. */
    static String title(Context c) {
        BtLink bt = BtLink.get();
        return isFile(c) ? SongPlayer.get(c).song().title : bt.connected() ? bt.title() : null;
    }

    static String artist(Context c) {
        return isFile(c) ? SongPlayer.get(c).song().artist : BtLink.get().connected() ? BtLink.get().artist() : null;
    }

    static boolean playing(Context c) { return isFile(c) ? SongPlayer.get(c).playing() : BtLink.get().playing(); }

    static long positionMs(Context c) { return isFile(c) ? SongPlayer.get(c).positionMs() : BtLink.get().positionMs(); }
    static long lengthMs(Context c) { return isFile(c) ? SongPlayer.get(c).lengthMs() : BtLink.get().lengthMs(); }

    static void toggle(Context c) {
        if (isFile(c)) SongPlayer.get(c).toggle();
        else BtLink.get().playPause();
    }

    static void next(Context c) {
        if (isFile(c)) SongPlayer.get(c).next();
        else BtLink.get().next();
    }

    static void previous(Context c) {
        if (isFile(c)) SongPlayer.get(c).previous();
        else BtLink.get().previous();
    }
}
