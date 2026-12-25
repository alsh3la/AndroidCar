package app.btplus.car;

import android.content.Context;

/** The one song that plays now, whether it is a file on the unit or comes from the phone. */
final class NowPlaying {
    /** True while the last thing that played was a file. */
    private static boolean local;
    /** How many songs the phone had sent while the file was the current one. */
    private static int heard;

    private NowPlaying() {}

    /** After a start, the restored file shows until the phone sends or plays something. */
    static void fileFirst() {
        local = BtLink.get().title() == null;
        heard = BtLink.get().songsHeard();
    }

    static boolean isFile(Context c) {
        SongPlayer p = SongPlayer.get(c);
        BtLink bt = BtLink.get();
        if (p.playing()) {
            local = true;
            heard = bt.songsHeard();
        } else if (p.song() == null || bt.playing() || bt.connected() && bt.songsHeard() != heard) {
            local = false;
        }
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

    // ---- The last song, for when nothing plays ------------------------------------------------

    private static String noted;

    private static android.content.SharedPreferences last(Context c) { return c.getSharedPreferences("last", Context.MODE_PRIVATE); }

    /** Keeps the name of the phone's song, because the phone only tells it while it plays. */
    static void remember(Context c) {
        boolean file = isFile(c);
        String title = title(c), artist = artist(c), now = file + "\n" + title + "\n" + artist;
        if (title == null || BtLink.get().demo() || now.equals(noted)) return;
        noted = now;
        android.content.SharedPreferences.Editor e = last(c).edit();
        if (file) e.clear();
        else e.putString("title", title).putString("artist", artist);
        e.apply();
    }

    /** The title and artist of the phone's last song, when it is the one to go on with. */
    static String[] lastOfPhone(Context c) {
        String title = last(c).getString("title", null);
        return title == null || BtLink.get().demo() || !BtLink.get().connected() || title(c) != null ? null
                : new String[]{title, last(c).getString("artist", null)};
    }

    /** The file to go on with, or null. */
    static SongLibrary.Song lastFile(Context c) {
        return title(c) != null || lastOfPhone(c) != null ? null : SongPlayer.get(c).song();
    }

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
