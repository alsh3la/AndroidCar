package app.btplus.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.io.File;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** The Songs page: the songs of one folder with their covers, or the picker for that folder. */
final class SongsPage {
    private final Look look;
    private final SongLibrary library;
    private final SongPlayer player;
    private final LinearLayout root;
    private boolean picking;
    /** The last song that was chosen from the phone didn't reach it. */
    private boolean phoneAway;
    /** The folder shown in the picker, or null for the list of drives. */
    private File looking;
    private String shape;
    private int shownVersion = -1;

    private static final int ALL = 0, ARTISTS = 1, ALBUMS = 2, PLAYLISTS = 3, PHONE = 4;
    private static final int ART = 222;

    /** An artist or an album, with its songs in the order of the list. */
    private static final class Group {
        String name;
        final List<SongLibrary.Song> songs = new ArrayList<SongLibrary.Song>();
    }

    private int mode = ALL;
    /** The name of the artist or album that is open, or null for the whole list. */
    private String group;
    private String search = "";
    private boolean searching;
    private EditText find;
    private View under;
    private TextView[] chips;
    private TextView back, again;
    private Set<SongLibrary.Song> favorites = new HashSet<SongLibrary.Song>();
    private List<Object> rows = new ArrayList<Object>();
    private CoverSlot cover;
    private IconButton shuffle, repeat;

    private TextView note, title, artist, elapsed, total, message;
    private ListView list;
    private RowAdapter adapter;
    private List<SongLibrary.Song> songs = new ArrayList<SongLibrary.Song>();
    private ArtView art;
    private ProgressLine progress;
    private IconButton play;
    private LinearLayout panel;
    private SongLibrary.Song shownSong;
    private final View background;
    private final View.OnClickListener drive, watchVideos;
    private boolean shownPlaying;

    SongsPage(Look look, View background, View.OnClickListener drive, View.OnClickListener watchVideos) {
        this.background = background;
        this.drive = drive;
        this.watchVideos = watchVideos;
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
        String now = picking ? "pick" + looking : library.folder() == null && !phoneKnown() ? "empty" : "list";
        if (!now.equals(shape)) {
            shape = now;
            shownVersion = -1;
            shownSong = null;
            list = null;
            root.removeAllViews();
            if (picking) buildPicker();
            else if (library.folder() == null && !phoneKnown()) buildEmpty();
            else buildList();
        }
        if (list != null) updateList();
    }

    /** Called every second, for the time in the song. */
    void tick() {
        if (list == null || player.song() == null) return;
        long length = player.lengthMs(), at = Math.min(player.positionMs(), length);
        progress.setPart(length > 0 ? (float) at / length : 0);
        Look.say(elapsed, MainActivity.clockText(at));
        Look.say(total, MainActivity.clockText(length));
    }

    // ---- Songs ---------------------------------------------------------------------------

    private boolean phoneKnown() { return !CarServer.get(look.context).library().isEmpty(); }

    private void buildEmpty() {
        LinearLayout c = look.column();
        c.addView(look.text(Words.of("Play songs from a USB stick"), 36, Look.TEXT, true), look.wide(24));
        c.addView(look.text(Words.of("Pick a folder. Its songs show here with their covers, and Bluetooth songs use the same covers."),
                24, Look.SOFT, false), look.wide(12));
        TextView b = look.button(Words.of("Choose a folder"), true);
        b.setOnClickListener(pick);
        LinearLayout buttons = look.row();
        buttons.addView(b, look.at(Look.WRAP, look.px(76), 0, 0, 14));
        TextView watch = look.button(Words.of("Videos"), false);
        watch.setOnClickListener(watchVideos);
        buttons.addView(watch, look.at(Look.WRAP, look.px(76), 0, 0, 0));
        c.addView(buttons, look.wide(28));
        c.addView(look.text(Words.of("A stick prepared on a computer, with a folder called Bluetooth+, is used by itself."),
                20, Look.SOFT, false), look.wide(28));
        root.addView(c, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
    }

    private void buildList() {
        LinearLayout left = look.column();
        LinearLayout top = look.row(), kinds = look.row();
        final android.widget.HorizontalScrollView slide = new android.widget.HorizontalScrollView(look.context);
        slide.setHorizontalScrollBarEnabled(false);
        slide.setHorizontalFadingEdgeEnabled(true);
        slide.setFadingEdgeLength(look.px(24));
        slide.addView(kinds);
        String[] names = {"All", "Artists", "Albums", "Playlists", "iPhone"};
        chips = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            final int which = i;
            chips[i] = look.text(Words.of(names[i]), 20, Look.SOFT, true);
            Look.center(chips[i]);
            chips[i].setPadding(look.px(17), 0, look.px(17), 0);
            chips[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    mode = which;
                    group = null;
                    shownVersion = -1;
                    update();
                }
            });
            kinds.addView(Press.on(chips[i]), look.at(Look.WRAP, look.px(56), 0, 0, 6));
        }
        find = new EditText(look.context);
        find.setText(search);
        find.setContentDescription(Words.of("Search songs"));
        find.setTextColor(Look.TEXT);
        find.setHintTextColor(Look.SOFT);
        find.setTextSize(TypedValue.COMPLEX_UNIT_PX, look.px(20));
        find.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        find.setBackground(look.round(Look.PANEL, Look.PILL));
        find.setPadding(look.px(22), 0, look.px(22), 0);
        find.setMaxLines(1);
        find.setInputType(InputType.TYPE_CLASS_TEXT);
        find.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        find.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence c, int a, int b, int d) {}

            @Override
            public void onTextChanged(CharSequence c, int a, int b, int d) {}

            @Override
            public void afterTextChanged(Editable e) {
                search = e.toString();
                shownVersion = -1;
                updateList();
            }
        });
        top.addView(slide, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        top.addView(find, new LinearLayout.LayoutParams(0, look.px(56), 1));
        final IconButton lens = round(Signs.SEARCH, "Search"), watch = round(Signs.VIDEO, "Videos"), change = round(Signs.FOLDER, "Folder");
        final Runnable swap = new Runnable() {
            @Override
            public void run() {
                slide.setVisibility(searching ? View.GONE : View.VISIBLE);
                find.setVisibility(searching ? View.VISIBLE : View.GONE);
                watch.setVisibility(searching ? View.GONE : View.VISIBLE);
                change.setVisibility(searching ? View.GONE : View.VISIBLE);
                lens.set(searching ? Signs.CLOSE : Signs.SEARCH, Words.of(searching ? "Close the search" : "Search"), 0x24FFFFFF, Look.TEXT);
            }
        };
        lens.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                searching = !searching;
                swap.run();
                InputMethodManager keys = (InputMethodManager) look.context.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (searching) {
                    find.requestFocus();
                    keys.showSoftInput(find, 0);
                } else {
                    keys.hideSoftInputFromWindow(find.getWindowToken(), 0);
                    find.setText("");
                }
            }
        });
        watch.setOnClickListener(watchVideos);
        change.setOnClickListener(pick);
        top.addView(lens, look.at(look.px(56), look.px(56), 0, 8, 0));
        top.addView(watch, look.at(look.px(56), look.px(56), 0, 8, 0));
        top.addView(change, look.at(look.px(56), look.px(56), 0, 8, 0));
        swap.run();
        left.addView(top, look.wide(0));

        LinearLayout under = look.row();
        back = look.button(Words.of("Back"), false);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                group = null;
                shownVersion = -1;
                update();
            }
        });
        under.addView(back, look.at(Look.WRAP, look.px(56), 0, 0, 14));
        note = look.text("", 20, Look.SOFT, false);
        under.addView(note, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        again = look.button(Words.of("Refresh"), false);
        again.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { library.read(); }
        });
        under.addView(again, look.at(Look.WRAP, look.px(56), 0, 14, 0));
        this.under = under;
        left.addView(under, look.wide(8));
        list = new ListView(look.context);
        list.setDivider(null);
        list.setSelector(android.R.color.transparent);
        adapter = new RowAdapter();
        list.setAdapter(adapter);
        left.addView(list, look.fillBelow(10));
        root.addView(left, new LinearLayout.LayoutParams(0, Look.FILL, 1));

        // On a lower screen or with larger letters the cover gives way, so the buttons below it are never cut off.
        panel = new LinearLayout(look.context) {
            @Override
            protected void onMeasure(int w, int h) {
                ViewGroup.LayoutParams p = art.getLayoutParams();
                int full = look.px(ART);
                p.width = p.height = full;
                if (MeasureSpec.getMode(h) != MeasureSpec.UNSPECIFIED) {
                    super.onMeasure(w, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                    int over = getMeasuredHeight() - MeasureSpec.getSize(h);
                    if (over > 0) p.width = p.height = Math.max(look.px(60), full - over);
                }
                super.onMeasure(w, h);
            }
        };
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setGravity(Gravity.CENTER_HORIZONTAL);
        art = new ArtView(look.context);
        art.tint(background);
        art.setOnClickListener(drive);
        art.setContentDescription(Words.of("Driving screen"));
        cover = new CoverSlot(look.context, art, look.px(ART), look.accent);
        panel.addView(art, look.at(look.px(ART), look.px(ART), 0, 0, 0));
        title = look.sliding(24, Look.TEXT);
        Look.center(title);
        panel.addView(title, look.wide(10));
        artist = look.text("", 19, Look.SOFT, false);
        Look.oneLine(artist);
        Look.center(artist);
        panel.addView(artist, look.wide(2));
        progress = new ProgressLine(look.context, 0x40FFFFFF, look.accent, look.px(8));
        progress.setContentDescription(Words.of("Place in the song"));
        progress.setSeeker(new ProgressLine.Seeker() {
            @Override
            public void onSeek(float part) {
                player.seek((long) (part * player.lengthMs()));
                tick();
            }
        });
        panel.addView(progress, look.at(Look.FILL, look.px(40), 2, 0, 0));
        LinearLayout numbers = look.row();
        numbers.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        elapsed = look.text("", 16, Look.SOFT, false);
        total = look.text("", 16, Look.SOFT, false);
        Look.end(total);
        numbers.addView(elapsed, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        numbers.addView(total, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        panel.addView(numbers, look.wide(0));
        LinearLayout keys = look.row();
        keys.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        shuffle = new IconButton(look.context);
        repeat = new IconButton(look.context);
        shuffle.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { player.setShuffle(!player.shuffle()); }
        });
        repeat.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { player.setRepeatOne(!player.repeatOne()); }
        });
        IconButton previous = new IconButton(look.context), next = new IconButton(look.context);
        previous.set(IconButton.PREVIOUS, Words.of("Previous file"), 0x24FFFFFF, Look.TEXT);
        next.set(IconButton.NEXT, Words.of("Next file"), 0x24FFFFFF, Look.TEXT);
        play = new IconButton(look.context);
        keys.addView(shuffle, look.at(look.px(56), look.px(56), 0, 0, 7));
        keys.addView(previous, look.at(look.px(66), look.px(66), 0, 0, 7));
        keys.addView(play, look.at(look.px(82), look.px(82), 0, 0, 7));
        keys.addView(next, look.at(look.px(66), look.px(66), 0, 0, 7));
        keys.addView(repeat, look.at(look.px(56), look.px(56), 0, 0, 0));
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
        root.addView(panel, look.at(look.px(356), Look.FILL, 0, 28, 0));
        left.addView(message, look.wide(6));
    }

    private IconButton round(int sign, String name) { return new IconButton(look.context, sign, Words.of(name), 0x24FFFFFF, Look.TEXT).signPart(0.46f); }

    private void updateList() {
        SongLibrary.Song s = player.song();
        boolean moved = s != shownSong || player.playing() != shownPlaying;
        if (shownVersion != library.version()) {
            shownVersion = library.version();
            chips[PHONE].setVisibility(phoneKnown() ? View.VISIBLE : View.GONE);
            if (!phoneKnown() && mode == PHONE) mode = ALL;
            if (library.folder() == null) mode = PHONE;
            songs = library.songs();
            fill();
            for (int i = 0; i < chips.length; i++) {
                chips[i].setTextColor(i == mode ? Look.ON_ACCENT : Look.SOFT);
                chips[i].setBackground(look.round(i == mode ? look.accent : 0x1FFFFFFF, Look.PILL));
            }
            back.setVisibility(group == null ? View.GONE : View.VISIBLE);
            note.setText(mode == PHONE ? Words.of("In Grim on your iPhone") + "    " + count(rows.size()) : songs.isEmpty() ? library.scanning() ? Words.of("Looking for songs…")
                    : !library.found() ? Words.of("This folder can't be read. Is the USB stick in? Tap Refresh once it is.")
                    : Words.of("No songs in this folder.") : rows.isEmpty() ? search.isEmpty() && mode == PLAYLISTS && group == null
                    ? Words.of("No playlists yet. Tap a star, or make lists on a computer.") : Words.of("Nothing matches.")
                    : group != null ? group : library.folder().getName() + "    " + count(songs.size()));
            find.setHint(Words.of("Search in ") + count(songs.size()));
            list.setContentDescription(note.getText());
            adapter.notifyDataSetChanged();
        } else if (moved) {
            adapter.notifyDataSetChanged();
        }
        panel.setVisibility(s == null ? View.GONE : View.VISIBLE);
        Look.put(message, mode == PHONE && phoneAway ? Words.of("Grim isn't answering. Open it on your iPhone and try again.") : player.problem());
        boolean trouble = mode != PHONE && songs.isEmpty() && !library.scanning() || player.problem() != null;
        again.setVisibility(trouble ? View.VISIBLE : View.GONE);
        // While all is well the list has the room of this line too.
        under.setVisibility(trouble || group != null || rows.isEmpty() ? View.VISIBLE : View.GONE);
        shownPlaying = player.playing();
        if (s == null) return;
        title.setText(s.title);
        Look.put(artist, s.artist);
        play.set(player.playing() ? IconButton.PAUSE : IconButton.PLAY,
                player.playing() ? Words.of("Pause file") : Words.of("Play file"), look.accent, Look.ON_ACCENT);
        shownSong = s;
        shuffle.set(IconButton.SHUFFLE, Words.of(player.shuffle() ? "Shuffle is on" : "Shuffle is off"),
                player.shuffle() ? look.accent : 0, player.shuffle() ? Look.ON_ACCENT : Look.TEXT);
        repeat.set(player.repeatOne() ? IconButton.REPEAT_ONE : IconButton.REPEAT,
                Words.of(player.repeatOne() ? "Repeats this song" : "Repeats the list"),
                player.repeatOne() ? look.accent : 0, player.repeatOne() ? Look.ON_ACCENT : Look.TEXT);
        cover.show(s.title, s.artist, s);
        tick();
    }

    private static String count(int n) { return n + Words.of(n == 1 ? " song" : " songs"); }

    /** Works out the rows: songs, or artists or albums until one of them is open. */
    private void fill() {
        rows = new ArrayList<Object>();
        String words = SongLibrary.letters(search);
        favorites = new HashSet<SongLibrary.Song>(library.favorites());
        if (mode == PLAYLISTS) {
            fillLists(words);
            return;
        }
        if (mode == PHONE) {
            for (CarServer.PhoneSong s : CarServer.get(look.context).library()) if (s.words.contains(words)) rows.add(s);
            return;
        }
        Map<String, Group> groups = new TreeMap<String, Group>(Collator.getInstance());
        for (SongLibrary.Song s : songs) {
            if (!words.isEmpty() && !s.words().contains(words)) continue;
            String name = mode == ARTISTS ? s.artist : s.album;
            if (name == null) name = Words.of(mode == ARTISTS ? "Unknown artist" : "Unknown album");
            if (mode == ALL || name.equals(group)) {
                rows.add(s);
            } else if (group == null) {
                Group g = groups.get(name);
                if (g == null) {
                    g = new Group();
                    g.name = name;
                    groups.put(name, g);
                }
                g.songs.add(s);
            }
        }
        rows.addAll(groups.values());
    }

    /** The favorites come first. Songs keep the order of their list. */
    private void fillLists(String words) {
        List<Group> all = new ArrayList<Group>();
        Group stars = new Group();
        stars.name = Words.of("Favorites");
        stars.songs.addAll(library.favorites());
        if (!stars.songs.isEmpty()) all.add(stars);
        for (SongLibrary.Playlist l : library.playlists()) {
            Group g = new Group();
            g.name = l.name;
            g.songs.addAll(l.songs);
            all.add(g);
        }
        for (Group g : all) {
            if (group == null) {
                if (SongLibrary.letters(g.name).contains(words)) rows.add(g);
            } else if (g.name.equals(group)) {
                for (SongLibrary.Song s : g.songs) if (s.words().contains(words)) rows.add(s);
                return;
            }
        }
    }

    /** The song that plays has a panel of its own and moving bars. */
    private void mark(LinearLayout r, boolean on, boolean plays) {
        if (r.getTag() == null || (Boolean) r.getTag() != on) r.setBackground(on ? look.card(22) : look.round(0, 22));
        r.setTag(on);
        PlayingBars bars = (PlayingBars) r.getChildAt(2);
        bars.setVisibility(on ? View.VISIBLE : View.GONE);
        bars.move(on && plays);
    }

    private void playOnPhone(CarServer.PhoneSong s) {
        phoneAway = !CarServer.get(look.context).play(s);
        updateList();
    }

    private void fillPhoneRow(LinearLayout r, final CarServer.PhoneSong s) {
        final ArtView small = (ArtView) r.getChildAt(0);
        LinearLayout words = (LinearLayout) r.getChildAt(1);
        TextView name = (TextView) words.getChildAt(0);
        name.setText(s.title);
        name.setTextColor(s.title.equals(BtLink.get().title()) && !NowPlaying.isFile(look.context) ? look.accent : Look.TEXT);
        Look.put((TextView) words.getChildAt(1), s.artist);
        r.getChildAt(3).setVisibility(View.GONE);
        mark(r, s.title.equals(BtLink.get().title()) && !NowPlaying.isFile(look.context), BtLink.get().playing());
        if (small.getTag() != s) {
            small.setSong(s.title + s.artist, look.accent);
            small.setTag(s);
            Covers.withoutFile(look.context, s.title, s.artist, look.px(72), false, new Covers.Listener() {
                @Override
                public void onCover(Bitmap b) { small.setCover(b); }
                @Override
                public boolean wanted() { return small.getTag() == s; }
            });
        }
        r.setContentDescription(Words.of("Play on the iPhone: ") + s.title);
        r.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { playOnPhone(s); }
        });
    }

    /** The songs of a row's list, to play on from there. */
    private void playFrom(SongLibrary.Song s) {
        List<SongLibrary.Song> queue = new ArrayList<SongLibrary.Song>();
        for (Object o : rows) if (o instanceof SongLibrary.Song) queue.add((SongLibrary.Song) o);
        player.play(queue, queue.indexOf(s));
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
        public int getCount() { return rows.size(); }

        @Override
        public Object getItem(int i) { return rows.get(i); }

        @Override
        public long getItemId(int i) { return i; }

        @Override
        public View getView(final int i, View old, ViewGroup parent) {
            LinearLayout frame = (LinearLayout) old;
            if (frame == null) {
                LinearLayout r = look.row();
                r.setPaddingRelative(look.px(12), look.px(9), look.px(8), look.px(9));
                r.addView(new ArtView(look.context).still(), look.at(look.px(64), look.px(64), 0, 0, 18));
                LinearLayout words = look.column();
                TextView name = look.text("", 24, Look.TEXT, false), under = look.text("", 18, Look.SOFT, false);
                Look.oneLine(name);
                Look.oneLine(under);
                words.addView(name, look.wide(0));
                words.addView(under, look.wide(0));
                r.addView(words, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
                r.addView(new PlayingBars(look.context, look.accent), look.at(look.px(28), look.px(28), 0, 10, 4));
                r.addView(new IconButton(look.context), look.at(look.px(60), look.px(60), 0, 4, 0));
                // The row sits in a frame, because a list drops its rows' own margins.
                frame = look.column();
                frame.setPadding(0, 0, 0, look.px(4));
                frame.addView(r, look.wide(0));
            }
            final Object item = rows.get(i);
            if (item instanceof CarServer.PhoneSong) {
                fillPhoneRow((LinearLayout) frame.getChildAt(0), (CarServer.PhoneSong) item);
                return frame;
            }
            final Group g = item instanceof Group ? (Group) item : null;
            final SongLibrary.Song s = g == null ? (SongLibrary.Song) item : g.songs.get(0);
            LinearLayout r = (LinearLayout) frame.getChildAt(0), words = (LinearLayout) r.getChildAt(1);
            ArtView small = (ArtView) r.getChildAt(0);
            TextView name = (TextView) words.getChildAt(0);
            name.setText(g == null ? s.title : g.name);
            name.setTextColor(g == null && s == player.song() ? look.accent : Look.TEXT);
            Look.put((TextView) words.getChildAt(1), g == null ? s.artist : count(g.songs.size()));
            mark(r, g == null && s == player.song(), player.playing());
            if (small.getTag() != s) {
                small.setSong(s.title + s.artist, look.accent);
                show(small, s, look.px(72), false);
            }
            IconButton star = (IconButton) r.getChildAt(3);
            star.setVisibility(g == null ? View.VISIBLE : View.GONE);
            final boolean favorite = favorites.contains(s);
            star.set(favorite ? Signs.STAR : Signs.STAR_EMPTY, Words.of(favorite ? "Remove from favorites: " : "Add to favorites: ") + s.title,
                    0, favorite ? look.accent : Look.SOFT);
            star.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { library.setFavorite(s, !favorite); }
            });
            r.setContentDescription(g == null ? Words.of("Play ") + s.title : g.name);
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (g == null) {
                        playFrom(s);
                        return;
                    }
                    group = g.name;
                    shownVersion = -1;
                    update();
                }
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
        TextView where = look.text(looking == null ? Words.of("Choose a drive")
                : drives.contains(looking) ? SongLibrary.driveName(looking) : looking.getName(), 26, Look.TEXT, true);
        Look.oneLine(where);
        top.addView(where, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        if (looking != null) {
            TextView up = look.button(Words.of("Back"), false);
            up.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { look(drives.contains(looking) ? null : looking.getParentFile()); }
            });
            top.addView(up, look.at(Look.WRAP, look.px(64), 0, 12, 0));
        }
        TextView cancel = look.button(Words.of("Cancel"), false);
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                picking = false;
                update();
            }
        });
        top.addView(cancel, look.at(Look.WRAP, look.px(64), 0, 12, 0));
        if (looking != null) {
            TextView use = look.button(Words.of("Use this folder"), true);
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
        c.addView(look.text(looking == null ? drives.isEmpty() ? Words.of("No drive can be read. Plug in a USB stick and try again.")
                        : Words.of("Your USB stick shows here when it is plugged in.")
                : count(here) + Words.of(" here. Folders inside are included too."), 20, Look.SOFT, false), look.wide(8));
        LinearLayout rows = look.column();
        for (final File f : folders) {
            TextView t = look.text(looking == null ? SongLibrary.driveName(f) : f.getName(), 24, Look.TEXT, false);
            Look.oneLine(t);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(look.px(22), 0, look.px(22), 0);
            t.setBackground(look.round(Look.PANEL, 20));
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
