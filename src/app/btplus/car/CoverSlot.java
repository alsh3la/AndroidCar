package app.btplus.car;

import android.content.Context;
import android.graphics.Bitmap;

/** A place on a page that follows the song: shows its cover, or the record until one turns up. */
final class CoverSlot {
    private final Context context;
    private final ArtView art;
    private final int size, accent;
    private String song, wanted;
    /** The cover that any page showed last, so that the next page starts with it. */
    private static String lastSong;
    private static Bitmap last;

    CoverSlot(Context c, ArtView art, int size, int accent) {
        context = c;
        this.art = art;
        this.size = size;
        this.accent = accent;
    }

    /** Pass a null title when no song is known, and the file when it is one from the folder. */
    void show(String title, String artist, SongLibrary.Song file) {
        final String name = title == null ? "" : title + "\n" + artist + (file == null ? "" : "\n" + file.file);
        // The folder counts too: a cover may turn up once its songs are read.
        final String now = name + "\n" + SongLibrary.get(context).version() + "\n" + Covers.kept();
        if (now.equals(wanted)) return;
        wanted = now;
        if (!name.equals(song)) art.setSong(title == null ? null : title + artist, accent);
        boolean fresh = song == null;
        song = name;
        if (title == null) return;
        if (fresh && name.equals(lastSong) && last != null) art.setCover(last);
        Covers.Listener l = new Covers.Listener() {
            @Override
            public void onCover(Bitmap b) {
                if (name.equals(lastSong) && last != null) art.replaceCover(b);
                art.setCover(b);
                lastSong = name;
                last = b;
            }
            @Override
            public boolean wanted() { return now.equals(wanted); }
        };
        if (file != null) Covers.ofFile(context, file, size, true, l);
        else Covers.ofPlaying(context, title, artist, size, l);
    }
}
