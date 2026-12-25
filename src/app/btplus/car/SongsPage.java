package app.btplus.car;

import android.graphics.Bitmap;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** The Songs page: the songs of one folder with their covers, or the picker for that folder. */
final class SongsPage {
    private final Look look;
    private final SongLibrary library;
    private final SongPlayer player;
    private final LinearLayout root;
    private boolean picking;
    /** The folder shown in the picker, or null for the list of drives. */
    private File looking;
    private String shape;
    private int shownVersion = -1;

    private TextView folderName, note, title, artist, elapsed, total, message;
    private ListView list;
    private RowAdapter adapter;
    private List<SongLibrary.Song> songs = new ArrayList<SongLibrary.Song>();
    private ArtView art;
    private ProgressLine progress;
    private IconButton play;
    private LinearLayout panel;
    private SongLibrary.Song shownSong;
    private boolean shownPlaying;

    SongsPage(Look look) {
        this.look = look;
        library = SongLibrary.get(look.context);
        player = SongPlayer.get(look.context);
        root = look.row();
        root.setGravity(Gravity.TOP);
    }

    View view() {
        library.load();
        return root;
    }

    void update() {
        String now = picking ? "pick" + looking : library.folder() == null ? "empty" : "list";
        if (!now.equals(shape)) {
            shape = now;
            shownVersion = -1;
            shownSong = null;
            list = null;
            root.removeAllViews();
            if (picking) buildPicker();
            else if (library.folder() == null) buildEmpty();
            else buildList();
        }
        if (list != null) updateList();
    }

    /** Called every second, for the time in the song. */
    void tick() {
        if (list == null || player.song() == null) return;
        long length = player.lengthMs(), at = Math.min(player.positionMs(), length);
        progress.setPart(length > 0 ? (float) at / length : 0);
        elapsed.setText(MainActivity.clockText(at));
        total.setText(MainActivity.clockText(length));
    }

    // ---- Songs ---------------------------------------------------------------------------

    private void buildEmpty() {
        LinearLayout c = look.column();
        c.addView(look.text("Play songs from a USB stick", 36, Look.TEXT, true), look.wide(24));
        c.addView(look.text("Pick a folder. Its songs show here with their covers, and Bluetooth songs use the same covers.",
                24, Look.SOFT, false), look.wide(12));
        TextView b = look.button("Choose a folder", true);
        b.setOnClickListener(pick);
        c.addView(b, look.at(Look.WRAP, look.px(76), 28, 0, 0));
        root.addView(c, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
    }

    private void buildList() {
        LinearLayout left = look.column();
        LinearLayout top = look.row();
        folderName = look.text("", 26, Look.TEXT, true);
        Look.oneLine(folderName);
        top.addView(folderName, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        TextView again = look.button("Refresh", false);
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { library.read(); }
        });
        top.addView(again, look.at(Look.WRAP, look.px(64), 0, 12, 0));
        TextView change = look.button("Change folder", false);
        change.setOnClickListener(pick);
        top.addView(change, look.at(Look.WRAP, look.px(64), 0, 12, 0));
        left.addView(top, look.wide(0));
        note = look.text("", 20, Look.SOFT, false);
        left.addView(note, look.wide(8));
        list = new ListView(look.context);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        adapter = new RowAdapter();
        list.setAdapter(adapter);
        left.addView(list, look.fillBelow(10));
        root.addView(left, new LinearLayout.LayoutParams(0, Look.FILL, 1));

        panel = look.column();
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        art = new ArtView(look.context);
        panel.addView(art, look.at(look.px(236), look.px(236), 0, 0, 0));
        title = look.text("", 24, Look.TEXT, true);
        Look.oneLine(title);
        title.setGravity(Gravity.CENTER);
        panel.addView(title, look.wide(10));
        artist = look.text("", 19, Look.SOFT, false);
        Look.oneLine(artist);
        artist.setGravity(Gravity.CENTER);
        panel.addView(artist, look.wide(2));
        progress = new ProgressLine(look.context, Look.RAISED, look.accent);
        // The line is thin, so its touch area is a taller box around it.
        LinearLayout touch = look.row();
        touch.setContentDescription("Place in the song");
        touch.addView(progress, new LinearLayout.LayoutParams(Look.FILL, look.px(8)));
        touch.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (e.getAction() == MotionEvent.ACTION_UP && v.getWidth() > 0) {
                    float part = Math.max(0, Math.min(1, e.getX() / v.getWidth()));
                    player.seek((long) (part * player.lengthMs()));
                    tick();
                }
                return true;
            }
        });
        panel.addView(touch, look.at(Look.FILL, look.px(34), 2, 0, 0));
        LinearLayout numbers = look.row();
        elapsed = look.text("", 16, Look.SOFT, false);
        total = look.text("", 16, Look.SOFT, false);
        total.setGravity(Gravity.END);
        numbers.addView(elapsed, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        numbers.addView(total, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        panel.addView(numbers, look.wide(0));
        LinearLayout keys = look.row();
        IconButton previous = new IconButton(look.context), next = new IconButton(look.context);
        previous.set(IconButton.PREVIOUS, "Previous file", Look.RAISED, Look.TEXT);
        next.set(IconButton.NEXT, "Next file", Look.RAISED, Look.TEXT);
        play = new IconButton(look.context);
        keys.addView(previous, look.at(look.px(72), look.px(72), 0, 0, 16));
        keys.addView(play, look.at(look.px(86), look.px(86), 0, 0, 16));
        keys.addView(next, look.at(look.px(72), look.px(72), 0, 0, 0));
        previous.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { player.previous(); }
        });
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { player.toggle(); }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { player.next(); }
        });
        LinearLayout.LayoutParams k = new LinearLayout.LayoutParams(Look.WRAP, Look.WRAP);
        k.topMargin = look.px(4);
        panel.addView(keys, k);
        message = look.text("", 18, look.accent, false);
        root.addView(panel, look.at(look.px(300), Look.FILL, 0, 36, 0));
        left.addView(message, look.wide(6));
    }

    private void updateList() {
        SongLibrary.Song s = player.song();
        boolean moved = s != shownSong || player.playing() != shownPlaying;
        if (shownVersion != library.version()) {
            shownVersion = library.version();
            songs = library.songs();
            String name = library.folder().getName();
            for (File d : SongLibrary.drives(look.context)) {
                if (d.equals(library.folder())) name = SongLibrary.driveName(d);
            }
            folderName.setText(name);
            Look.put(note, songs.isEmpty() ? library.scanning() ? "Looking for songs…"
                    : !library.found() ? "This folder can't be read. Is the USB stick in? Tap Refresh once it is."
                    : "No songs in this folder." : songs.size() + (songs.size() == 1 ? " song" : " songs"));
            adapter.notifyDataSetChanged();
        } else if (moved) {
            adapter.notifyDataSetChanged();
        }
        panel.setVisibility(s == null ? View.GONE : View.VISIBLE);
        Look.put(message, player.problem());
        shownPlaying = player.playing();
        if (s == null) return;
        title.setText(s.title);
        Look.put(artist, s.artist);
        play.set(player.playing() ? IconButton.PAUSE : IconButton.PLAY,
                player.playing() ? "Pause file" : "Play file", look.accent, Look.ON_ACCENT);
        if (s != shownSong) {
            shownSong = s;
            art.setSong(s.title + s.artist, look.accent);
            show(art, s, look.px(236), true);
        }
        tick();
    }

    /** Puts a song's cover on a view, unless the view has moved on to another song by then. */
    private void show(final ArtView on, final SongLibrary.Song s, int size, boolean mayGoOnline) {
        on.setTag(s);
        Covers.ofFile(look.context, s, size, mayGoOnline, new Covers.Listener() {
            @Override
            public void onCover(Bitmap b) { on.setCover(b); }
            @Override
            public boolean wanted() { return on.getTag() == s; }
        });
    }

    private final class RowAdapter extends BaseAdapter {
        @Override
        public int getCount() { return songs.size(); }

        @Override
        public Object getItem(int i) { return songs.get(i); }

        @Override
        public long getItemId(int i) { return i; }

        @Override
        public View getView(final int i, View old, ViewGroup parent) {
            LinearLayout frame = (LinearLayout) old;
            if (frame == null) {
                LinearLayout r = look.row();
                r.setPadding(look.px(8), look.px(8), look.px(18), look.px(8));
                r.setBackground(look.round(Look.PANEL, 14));
                r.addView(new ArtView(look.context), look.at(look.px(72), look.px(72), 0, 0, 18));
                LinearLayout words = look.column();
                TextView name = look.text("", 24, Look.TEXT, false), under = look.text("", 18, Look.SOFT, false);
                Look.oneLine(name);
                Look.oneLine(under);
                words.addView(name, look.wide(0));
                words.addView(under, look.wide(0));
                r.addView(words, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
                // The row sits in a frame, because a list drops its rows' own margins.
                frame = look.column();
                frame.setPadding(0, 0, 0, look.px(8));
                frame.addView(r, look.wide(0));
            }
            SongLibrary.Song s = songs.get(i);
            LinearLayout r = (LinearLayout) frame.getChildAt(0), words = (LinearLayout) r.getChildAt(1);
            ArtView small = (ArtView) r.getChildAt(0);
            TextView name = (TextView) words.getChildAt(0);
            name.setText(s.title);
            name.setTextColor(s == player.song() ? look.accent : Look.TEXT);
            Look.put((TextView) words.getChildAt(1), s.artist);
            if (small.getTag() != s) {
                small.setSong(s.title + s.artist, look.accent);
                show(small, s, look.px(72), false);
            }
            r.setContentDescription("Play " + s.title);
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { player.play(songs, i); }
            });
            return frame;
        }
    }

    // ---- Folder picker -------------------------------------------------------------------

    private final View.OnClickListener pick = new View.OnClickListener() {
        @Override
        public void onClick(View v) {
            picking = true;
            looking = library.folder() != null && library.folder().isDirectory() ? library.folder() : null;
            update();
        }
    };

    private void look(File at) {
        looking = at;
        update();
    }

    private void buildPicker() {
        final List<File> drives = SongLibrary.drives(look.context);
        LinearLayout c = look.column();
        LinearLayout top = look.row();
        TextView where = look.text(looking == null ? "Choose a drive"
                : drives.contains(looking) ? SongLibrary.driveName(looking) : looking.getName(), 26, Look.TEXT, true);
        Look.oneLine(where);
        top.addView(where, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        if (looking != null) {
            TextView up = look.button("Back", false);
            up.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { look(drives.contains(looking) ? null : looking.getParentFile()); }
            });
            top.addView(up, look.at(Look.WRAP, look.px(64), 0, 12, 0));
        }
        TextView cancel = look.button("Cancel", false);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                picking = false;
                update();
            }
        });
        top.addView(cancel, look.at(Look.WRAP, look.px(64), 0, 12, 0));
        if (looking != null) {
            TextView use = look.button("Use this folder", true);
            use.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    picking = false;
                    library.setFolder(looking);
                    update();
                }
            });
            top.addView(use, look.at(Look.WRAP, look.px(64), 0, 12, 0));
        }
        c.addView(top, look.wide(0));

        List<File> folders = new ArrayList<File>();
        int here = 0;
        File[] inside = looking == null ? null : looking.listFiles();
        if (looking == null) folders.addAll(drives);
        else if (inside != null) {
            for (File f : inside) {
                if (f.isDirectory() && !f.getName().startsWith(".") && !"Android".equals(f.getName())) folders.add(f);
                else if (SongLibrary.isSong(f)) here++;
            }
            Collections.sort(folders);
        }
        c.addView(look.text(looking == null ? drives.isEmpty() ? "No drive can be read. Plug in a USB stick and try again."
                        : "Your USB stick shows here when it is plugged in."
                : here + (here == 1 ? " song" : " songs") + " here. Folders inside are included too.", 20, Look.SOFT, false), look.wide(8));
        LinearLayout rows = look.column();
        for (final File f : folders) {
            TextView t = look.text(looking == null ? SongLibrary.driveName(f) : f.getName(), 24, Look.TEXT, false);
            Look.oneLine(t);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(look.px(22), 0, look.px(22), 0);
            t.setBackground(look.round(Look.PANEL, 14));
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { look(f); }
            });
            rows.addView(t, look.at(Look.FILL, look.px(72), 8, 0, 0));
        }
        c.addView(look.scroll(rows), look.fillBelow(8));
        root.addView(c, new LinearLayout.LayoutParams(0, Look.FILL, 1));
    }
}
