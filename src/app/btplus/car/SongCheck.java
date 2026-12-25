package app.btplus.car;

import android.content.Context;
import android.media.MediaMetadataRetriever;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.List;

/** Finds what the songs here lack, a few songs at a time. The phone then looks for it and mends the files. */
final class SongCheck {
    private static final int AT_ONCE = 15;

    private SongCheck() {}

    /** {"all": 420, "next": 30, "songs": [{"at", "s", "ms", "t", "a", "b", "need": ["title", "artist", "cover", "lyrics"]}]} with only the songs that need something. */
    static JSONObject from(Context c, List<SongLibrary.Song> all, int from) throws JSONException {
        JSONArray found = new JSONArray();
        int end = Math.min(all.size(), Math.max(0, from) + AT_ONCE);
        for (int i = Math.max(0, from); i < end; i++) {
            JSONObject o = check(c, all.get(i));
            if (o != null) found.put(o);
        }
        JSONObject answer = new JSONObject().put("all", all.size()).put("songs", found);
        return end < all.size() ? answer.put("next", end) : answer;
    }

    private static JSONObject check(Context c, SongLibrary.Song s) throws JSONException {
        String at = StickFiles.place(c, s.file), title = null, artist = null, album = null, ms = null;
        if (at == null || !s.file.isFile()) return null;
        MediaMetadataRetriever r = new MediaMetadataRetriever();
        try {
            r.setDataSource(s.file.getPath());
            title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE);
            artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST);
            album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM);
            ms = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
        } catch (RuntimeException unreadable) {
            // A damaged song can't be mended with a new tag.
            if (!Flac.is(s.file)) return null;
        } finally {
            Covers.close(r);
        }
        if (Flac.is(s.file)) {
            try {
                Flac f = Flac.read(s.file, false);
                if (f == null) return null;
                if (f.name("TITLE") != null) title = f.name("TITLE");
                if (f.name("ARTIST") != null) artist = f.name("ARTIST");
                if (f.name("ALBUM") != null) album = f.name("ALBUM");
            } catch (IOException unreadable) {
                return null;
            }
        }
        JSONArray need = new JSONArray();
        if (empty(title)) need.put("title");
        if (empty(artist)) need.put("artist");
        Boolean cover = Covers.has(s.file);
        if (cover == null) return null;
        if (!cover) need.put("cover");
        if (Lyrics.of(s.file) == null) need.put("lyrics");
        if (need.length() == 0) return null;
        long length = 0;
        try {
            if (ms != null) length = Long.parseLong(ms);
        } catch (NumberFormatException unknown) {
            // The phone then matches by the names alone.
        }
        return new JSONObject().put("at", at).put("s", s.file.length()).put("ms", length).put("t", empty(title) ? "" : title.trim())
                .put("a", empty(artist) ? "" : artist.trim()).put("b", empty(album) ? "" : album.trim()).put("need", need);
    }

    private static boolean empty(String s) { return s == null || s.trim().isEmpty() || s.trim().equalsIgnoreCase("<unknown>"); }
}
