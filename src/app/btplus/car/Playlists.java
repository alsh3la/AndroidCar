package app.btplus.car;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The playlists on the stick, as the phone sees and edits them. They stay plain .m3u8 files, like those of the PC tool. */
final class Playlists {
    static final String FAVORITES = "Favorites", FAVORITES_ARABIC = "\u0627\u0644\u0645\u0641\u0636\u0644\u0629";

    private Playlists() {}

    static boolean isFavorites(String name) { return name.equalsIgnoreCase(FAVORITES) || name.equals(FAVORITES_ARABIC); }

    /**
     * {"songs": [{"at", "t", "a"}], "lists": [{"n": name, "at": file, "songs": [places in songs], "lost": 2}]}
     * Lost is how many songs of the list aren't here.
     */
    static JSONObject all(Context c, SongLibrary library) throws JSONException {
        JSONArray songs = new JSONArray(), lists = new JSONArray();
        Map<SongLibrary.Song, Integer> places = new HashMap<SongLibrary.Song, Integer>();
        for (SongLibrary.Song s : library.songs()) {
            String at = StickFiles.place(c, s.file);
            if (at == null) continue;
            places.put(s, songs.length());
            songs.put(new JSONObject().put("at", at).put("t", s.title).put("a", s.artist == null ? "" : s.artist));
        }
        for (SongLibrary.Playlist l : library.playlists()) {
            String at = l.file == null ? null : StickFiles.place(c, l.file);
            if (at == null) continue;
            JSONArray in = new JSONArray();
            for (SongLibrary.Song s : l.songs) if (places.containsKey(s)) in.put(places.get(s).intValue());
            lists.put(new JSONObject().put("n", l.name).put("at", at).put("songs", in).put("lost", l.lost));
        }
        return new JSONObject().put("songs", songs).put("lists", lists);
    }

    /** Saves a list under this name, in place of the old file if there is one. Returns the new file. */
    static File save(Context c, SongLibrary library, File old, String name, JSONArray places) throws IOException, JSONException {
        File folder = old != null ? old.getParentFile() : folder(c, library);
        File end = new File(folder, name + ".m3u8");
        if (end.exists() && (old == null || !end.getName().equalsIgnoreCase(old.getName()))) throw new Taken();
        Map<String, SongLibrary.Song> known = new HashMap<String, SongLibrary.Song>();
        for (SongLibrary.Song s : library.songs()) known.put(StickFiles.place(c, s.file), s);
        StringBuilder text = new StringBuilder("#EXTM3U\r\n");
        for (int i = 0; i < places.length(); i++) {
            SongLibrary.Song s = known.get(places.getString(i));
            // It was deleted meanwhile.
            if (s == null) continue;
            text.append("#EXTINF:-1,").append(oneLine((s.artist == null ? "" : s.artist + " - ") + s.title)).append("\r\n")
                    .append(path(folder, s.file)).append("\r\n");
        }
        if (text.indexOf("\r\n#EXTINF") < 0) throw new JSONException("no songs");
        byte[] b = text.toString().getBytes("UTF-8");
        StickFiles.save(c, new ByteArrayInputStream(b), b.length, folder, end.getName());
        if (old != null && !end.getName().equalsIgnoreCase(old.getName())) StickFiles.delete(c, old);
        return end;
    }

    /** The name was used by another list. */
    static final class Taken extends IOException {
        Taken() { super("name taken"); }
    }

    private static File folder(Context c, SongLibrary library) throws IOException {
        File stick = Stick.find(c);
        if (stick == null) {
            if (library.folder() == null) throw new IOException("no songs folder");
            return library.folder();
        }
        File f = Stick.child(stick, Stick.PLAYLISTS);
        if (f != null) return f;
        StickFiles.makeFolder(c, stick, Stick.PLAYLISTS);
        return new File(stick, Stick.PLAYLISTS);
    }

    private static String oneLine(String s) { return s.replaceAll("[\\r\\n]+", " "); }

    /** Seen from the folder of the list, so that a computer finds the songs too. */
    static String path(File from, File song) {
        String[] a = from.getPath().split("/"), b = song.getPath().split("/");
        int same = 0;
        while (same < a.length && same < b.length - 1 && a[same].equals(b[same])) same++;
        StringBuilder p = new StringBuilder();
        for (int i = same; i < a.length; i++) p.append("../");
        for (int i = same; i < b.length; i++) p.append(b[i]).append(i < b.length - 1 ? "/" : "");
        return p.toString();
    }
}
