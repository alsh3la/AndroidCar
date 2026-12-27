package app.btplus.remote;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Outline;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The remote control: what plays in the car, its songs, and things to send there. */
public final class MainActivity extends Activity {
    private static final int PLAYER = 0, SONGS = 1, SEND = 2;
    private static final int PICK_SONGS = 1, PICK_VIDEO = 2;
    private static final long POLL_MS = 1000, AWAY_POLL_MS = 3000, OLD_SONGS_MS = 60000;
    /** After this many silent polls the car may have another address. */
    private static final int LOST = 3;
    private static final Pattern LINK = Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE);

    private final Handler main = new Handler(Looper.getMainLooper());
    /** Presses and polls, in their order; and what takes long. */
    private final ExecutorService quick = Executors.newSingleThreadExecutor(), slow = Executors.newSingleThreadExecutor();
    private Car car;
    private Kit kit;
    private boolean shown, asking;
    private int page = PLAYER, silent;

    private FrameLayout content;
    private TextView status;
    private final TextView[] tabs = new TextView[3];
    private EditText codeField, addressField, words;
    private TextView connectNote, sendNote;

    private ImageView art;
    private TextView title, artist, source, at, length;
    private ProgressLine line;
    private IconButton play, previous, next, shuffle;
    private String artOf;
    private Bitmap cover;
    /** The last news about the song, and when it came. */
    private JSONObject state;
    private long stateMs;

    private JSONArray allSongs = new JSONArray(), lists = new JSONArray();
    private long songsMs = -OLD_SONGS_MS;
    private final List<JSONObject> rows = new ArrayList<JSONObject>();
    private String wanted = "", list;
    private LinearLayout chips;
    private TextView noSongs;
    private BaseAdapter adapter;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        T.load(this);
        car = new Car(this);
        kit = new Kit(this);
        build();
        if (saved == null) take(getIntent());
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        take(i);
    }

    @Override
    protected void onStart() {
        super.onStart();
        shown = true;
        main.post(poll);
    }

    @Override
    protected void onStop() {
        shown = false;
        main.removeCallbacks(poll);
        super.onStop();
    }

    @Override
    protected void onDestroy() {
        quick.shutdown();
        slow.shutdown();
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (car.paired() && page != PLAYER) open(PLAYER);
        else super.onBackPressed();
    }

    // ---- The frame ---------------------------------------------------------------------------

    private void build() {
        LinearLayout root = kit.column();
        root.setBackgroundColor(Kit.BACK);
        root.setFitsSystemWindows(true);
        root.setLayoutDirection(T.arabic() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        LinearLayout top = kit.row();
        top.setPaddingRelative(kit.dp(20), kit.dp(10), kit.dp(8), kit.dp(6));
        LinearLayout names = kit.column();
        names.addView(kit.text("Bluetooth+ Remote", 20, Kit.TEXT, true));
        status = kit.text("", 14, Kit.SOFT, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        names.addView(status);
        top.addView(names, kit.share(0));
        IconButton menu = new IconButton(this, Signs.SLIDERS, T.of("Menu"), 0, Kit.TEXT);
        menu.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { menu(); }
        });
        top.addView(menu, new LinearLayout.LayoutParams(kit.dp(48), kit.dp(48)));
        root.addView(top);
        content = new FrameLayout(this);
        root.addView(content, new LinearLayout.LayoutParams(Kit.FILL, 0, 1));

        LinearLayout bar = kit.row();
        bar.setPadding(kit.dp(12), kit.dp(6), kit.dp(12), kit.dp(10));
        String[] tabNames = {"Player", "Songs", "Send"};
        for (int i = 0; i < tabs.length; i++) {
            final int to = i;
            tabs[i] = kit.button(T.of(tabNames[i]), false, new View.OnClickListener() {
                @Override
                public void onClick(View v) { open(to); }
            });
            bar.addView(tabs[i], kit.share(i == 0 ? 0 : 8));
        }
        root.addView(bar);
        setContentView(root);
        open(page);
    }

    private void menu() {
        String language = T.arabic() ? "English" : "العربية";
        String[] all = car.paired() ? new String[]{language, T.of("Send the car's log"), T.of("Disconnect from this car")} : new String[]{language};
        new AlertDialog.Builder(this).setItems(all, new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int i) {
                if (i == 1) {
                    sendLog();
                    return;
                }
                if (i == 0) T.setArabic(MainActivity.this, !T.arabic());
                else {
                    car.forget();
                    state = null;
                }
                build();
            }
        }).show();
    }

    private void open(int to) {
        page = to;
        boolean paired = car.paired();
        ((View) tabs[0].getParent()).setVisibility(paired ? View.VISIBLE : View.GONE);
        for (int i = 0; i < tabs.length; i++) {
            tabs[i].setBackground(kit.touch(i == to ? Kit.ACCENT : Kit.PANEL, 24));
            tabs[i].setTextColor(i == to ? Kit.ON_ACCENT : Kit.TEXT);
            tabs[i].setSelected(i == to);
        }
        content.removeAllViews();
        content.addView(!paired ? connectPage() : to == PLAYER ? playerPage() : to == SONGS ? songsPage() : sendPage());
        if (!paired) status.setText("");
        else if (status.length() == 0) status.setText(T.of("Connecting…"));
        if (paired && to == PLAYER) showState();
        if (paired && to == SONGS) loadSongs();
    }

    private View scrolling(LinearLayout page) {
        page.setPadding(kit.dp(20), kit.dp(12), kit.dp(20), kit.dp(20));
        ScrollView s = new ScrollView(this);
        s.setFillViewport(true);
        s.addView(page, new ScrollView.LayoutParams(Kit.FILL, Kit.WRAP));
        return s;
    }

    /** Runs on the main thread, unless the screen is gone. */
    private void then(final Runnable r) {
        main.post(new Runnable() {
            @Override
            public void run() { if (!isDestroyed()) r.run(); }
        });
    }

    // ---- Connecting --------------------------------------------------------------------------

    private View connectPage() {
        LinearLayout p = kit.column();
        p.addView(kit.text(T.of("Connect to your car"), 26, Kit.TEXT, true));
        for (String s : new String[]{"1. Turn on this phone's hotspot and connect the car's screen to it. The same Wi-Fi works too.",
                "2. In the car, open Bluetooth+ > Setup > Phone link and turn it on.", "3. Type the 6 digit code that shows there."}) {
            p.addView(kit.text(T.of(s), 16, Kit.SOFT, false), kit.wide(12));
        }
        codeField = kit.field(T.of("Code"));
        codeField.setInputType(InputType.TYPE_CLASS_NUMBER);
        codeField.setTextSize(24);
        p.addView(codeField, kit.wide(20));
        addressField = kit.field(T.of("Address, only if the car isn't found"));
        addressField.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        p.addView(addressField, kit.wide(10));
        p.addView(kit.button(T.of("Connect"), true, new View.OnClickListener() {
            @Override
            public void onClick(View v) { connect(v); }
        }), kit.wide(16));
        connectNote = kit.text("", 16, Kit.ACCENT, false);
        connectNote.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        p.addView(connectNote, kit.wide(14));
        return scrolling(p);
    }

    private void connect(final View button) {
        final String code = codeField.getText().toString().replaceAll("\\D", "");
        String typed = addressField.getText().toString().trim();
        final String given = typed.isEmpty() ? null : Car.address(typed);
        if (code.length() != 6) {
            connectNote.setText(T.of("The code has 6 digits."));
            return;
        }
        if (!typed.isEmpty() && given == null) {
            connectNote.setText(T.of("That isn't an address."));
            return;
        }
        button.setEnabled(false);
        connectNote.setText(T.of("Looking for the car…"));
        slow.execute(new Runnable() {
            @Override
            public void run() {
                String host = given == null ? Car.find() : Car.isCar(given, 3000) ? given : null;
                String problem = host == null ? "The car wasn't found. Check the hotspot, or type the address that the car shows." : null;
                try {
                    if (host != null && !car.pair(host, code)) problem = "Wrong code. The car may show a new one now.";
                } catch (IOException lost) {
                    problem = "The car isn't answering. Is it on, and on your hotspot?";
                }
                final String why = problem;
                then(new Runnable() {
                    @Override
                    public void run() {
                        button.setEnabled(true);
                        if (why != null) {
                            connectNote.setText(T.of(why));
                            return;
                        }
                        silent = 0;
                        artOf = null;
                        songsMs = -OLD_SONGS_MS;
                        status.setText("");
                        open(waiting == null ? PLAYER : SEND);
                        main.removeCallbacks(poll);
                        main.post(poll);
                        if (waiting != null) take(waiting);
                    }
                });
            }
        });
    }

    private void forgotten() {
        car.forget();
        state = null;
        open(PLAYER);
        connectNote.setText(T.of("The car forgot this phone. Type the new code."));
    }

    // ---- Player ------------------------------------------------------------------------------

    private View playerPage() {
        LinearLayout p = kit.column();
        p.setGravity(Gravity.CENTER_HORIZONTAL);
        art = new ImageView(this);
        art.setScaleType(ImageView.ScaleType.CENTER_CROP);
        art.setBackground(kit.round(Kit.PANEL, 24));
        art.setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View v, Outline o) { o.setRoundRect(0, 0, v.getWidth(), v.getHeight(), kit.dp(24)); }
        });
        art.setClipToOutline(true);
        android.util.DisplayMetrics d = getResources().getDisplayMetrics();
        // Leaves room for the buttons on short phones, and when it lies on its side.
        int side = Math.min(d.widthPixels - kit.dp(56), Math.max(kit.dp(140), Math.round(d.heightPixels * 0.42f)));
        p.addView(art, kit.at(side, side, 4));
        source = kit.text("", 14, Kit.ACCENT, true);
        p.addView(source, kit.wide(18));
        title = kit.text("", 26, Kit.TEXT, true);
        title.setMaxLines(2);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        p.addView(title, kit.wide(2));
        artist = kit.text("", 18, Kit.SOFT, false);
        Kit.oneLine(artist);
        p.addView(artist, kit.wide(2));
        line = new ProgressLine(this, 0x40FFFFFF, Kit.ACCENT, kit.dp(5));
        // Time runs from left to right in both languages, like the buttons.
        line.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        p.addView(line, kit.at(Kit.FILL, kit.dp(40), 8));
        LinearLayout times = kit.row();
        times.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        at = kit.text("", 13, Kit.SOFT, false);
        times.addView(at, kit.share(0));
        length = kit.text("", 13, Kit.SOFT, false);
        times.addView(length);
        p.addView(times, kit.wide(0));
        LinearLayout keys = kit.row();
        keys.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        keys.setGravity(Gravity.CENTER);
        shuffle = key(Signs.SHUFFLE, "Shuffle off", "shuffle");
        previous = key(Signs.PREVIOUS, "Previous song", "previous");
        play = key(Signs.PLAY, "Play", "toggle");
        next = key(Signs.NEXT, "Next song", "next");
        keys.addView(shuffle, keyAt(48, 0));
        keys.addView(previous, keyAt(64, 12));
        keys.addView(play, keyAt(80, 12));
        keys.addView(next, keyAt(64, 12));
        // Keeps play in the middle.
        keys.addView(new View(this), keyAt(48, 12));
        p.addView(keys, kit.wide(12));
        return scrolling(p);
    }

    private LinearLayout.LayoutParams keyAt(int size, int start) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(kit.dp(size), kit.dp(size));
        p.setMarginStart(kit.dp(start));
        return p;
    }

    private IconButton key(int sign, String name, final String press) {
        IconButton b = new IconButton(this, sign, T.of(name), Kit.RAISED, Kit.TEXT);
        b.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { press(press, 0); }
        });
        return b;
    }

    private void press(final String what, final long ms) {
        // Shows at once; the next news corrects it.
        if (state != null) {
            try {
                if (what.equals("toggle")) state.put("at", place()).put("playing", !state.optBoolean("playing"));
                if (what.equals("shuffle")) state.put("shuffle", !state.optBoolean("shuffle"));
                if (what.equals("seek")) state.put("at", ms);
                stateMs = SystemClock.elapsedRealtime();
            } catch (JSONException never) {
                // Only plain values go in.
            }
            showState();
        }
        final boolean again = state != null && state.optBoolean("once");
        quick.execute(new Runnable() {
            @Override
            public void run() {
                final boolean lost = car.press("/press?do=" + what + "&ms=" + ms, again) == null;
                then(new Runnable() {
                    @Override
                    public void run() {
                        if (lost) android.widget.Toast.makeText(MainActivity.this, T.of("The car didn't get that. Try again."), android.widget.Toast.LENGTH_SHORT).show();
                        main.removeCallbacks(poll);
                        if (shown) main.postDelayed(poll, 300);
                    }
                });
            }
        });
    }

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            if (!shown || !car.paired()) return;
            main.removeCallbacks(this);
            showState();
            if (asking) {
                main.postDelayed(this, POLL_MS);
                return;
            }
            asking = true;
            quick.execute(new Runnable() {
                @Override
                public void run() {
                    Car.Answer a = null;
                    try {
                        a = car.get("/state");
                    } catch (IOException away) {
                        // Null stands for it.
                    }
                    final Car.Answer got = a;
                    then(new Runnable() {
                        @Override
                        public void run() { heard(got); }
                    });
                }
            });
        }
    };

    private void heard(Car.Answer a) {
        asking = false;
        if (!car.paired()) return;
        if (a != null && a.status == 401) {
            forgotten();
            return;
        }
        if (a == null) {
            if (++silent == LOST) lookAgain();
            if (silent >= LOST) {
                status.setText(T.of("The car isn't answering. Is it on, and on your hotspot?"));
                state = null;
            }
        } else {
            silent = 0;
            status.setText(T.of(a.status == 404 ? "Bluetooth+ in the car needs version 0.37 or newer." : "Connected"));
            state = a.ok() ? a.json() : null;
            stateMs = SystemClock.elapsedRealtime();
        }
        showState();
        main.removeCallbacks(poll);
        if (shown) main.postDelayed(poll, a == null ? AWAY_POLL_MS : POLL_MS);
    }

    /** Each time it joins the hotspot, the car can get another address. */
    private void lookAgain() {
        slow.execute(new Runnable() {
            @Override
            public void run() {
                final String host = Car.find();
                then(new Runnable() {
                    @Override
                    public void run() {
                        if (host != null) car.setHost(host);
                        // Looks again after some more silence.
                        else if (silent >= LOST) silent = 0;
                    }
                });
            }
        });
    }

    private long place() {
        long p = state.optLong("at", -1);
        if (p >= 0 && state.optBoolean("playing")) p += SystemClock.elapsedRealtime() - stateMs;
        return p;
    }

    private void showState() {
        if (page != PLAYER || title == null || !car.paired()) return;
        String song = state == null ? null : state.optString("title", null);
        boolean there = state != null, playing = there && state.optBoolean("playing"), file = there && state.optBoolean("file");
        title.setText(song != null ? song : there ? T.of("Nothing is playing") : "");
        artist.setText(song == null ? "" : state.optString("artist"));
        source.setText(song == null ? "" : T.of(file ? "From the USB stick" : "Over Bluetooth"));
        play.set(playing ? Signs.PAUSE : Signs.PLAY, T.of(playing ? "Pause" : "Play"), Kit.ACCENT, Kit.ON_ACCENT);
        boolean mixed = there && state.optBoolean("shuffle");
        shuffle.set(Signs.SHUFFLE, T.of(mixed ? "Shuffle on" : "Shuffle off"), 0, mixed ? Kit.ACCENT : Kit.SOFT);
        shuffle.setVisibility(file ? View.VISIBLE : View.INVISIBLE);
        for (IconButton b : new IconButton[]{play, previous, next}) b.setEnabled(there);
        final long all = there ? state.optLong("length") : 0;
        long now = there ? Math.min(place(), all) : -1;
        boolean known = song != null && all > 0 && now >= 0;
        line.setVisibility(known ? View.VISIBLE : View.INVISIBLE);
        at.setText(known ? time(now) : "");
        length.setText(known ? time(all) : "");
        line.setSeeker(!known || !state.optBoolean("seek") ? null : new ProgressLine.Seeker() {
            @Override
            public void onSeek(float part) { press("seek", (long) (part * all)); }
        });
        if (known) line.setPart((float) now / all);
        String of = song == null ? null : song + "\n" + state.optString("artist");
        if (of == null ? artOf != null : !of.equals(artOf)) {
            artOf = of;
            cover = null;
            if (of != null) loadArt(of, 0);
        }
        Object shows = cover != null ? cover : of == null ? "" : of;
        if (shows.equals(art.getTag())) return;
        art.setTag(shows);
        if (cover != null) art.setImageBitmap(cover);
        else art.setImageDrawable(new Note());
    }

    static String time(long ms) { return String.format(Locale.US, "%d:%02d", ms / 60000, ms / 1000 % 60); }

    private void loadArt(final String of, final int tries) {
        slow.execute(new Runnable() {
            @Override
            public void run() {
                Bitmap b = null;
                boolean away = false;
                try {
                    Car.Answer a = car.get("/art");
                    if (a.ok()) b = BitmapFactory.decodeByteArray(a.body, 0, a.body.length);
                } catch (IOException lost) {
                    away = true;
                }
                final Bitmap got = b;
                final boolean again = away && tries < 2;
                then(new Runnable() {
                    @Override
                    public void run() {
                        // Another song plays by now.
                        if (!of.equals(artOf)) return;
                        cover = got;
                        if (got == null && again) loadArt(of, tries + 1);
                        showState();
                    }
                });
            }
        });
    }

    /** Stands in for a cover. */
    private static final class Note extends android.graphics.drawable.Drawable {
        private final android.graphics.Paint paint = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

        @Override
        public void draw(Canvas c) {
            android.graphics.Rect b = getBounds();
            Signs.draw(c, Signs.NOTE, b.exactCenterX(), b.exactCenterY(), Math.min(b.width(), b.height()) * 0.4f, Kit.RAISED, paint);
        }

        @Override
        public void setAlpha(int a) {}

        @Override
        public void setColorFilter(android.graphics.ColorFilter f) {}

        @Override
        public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    // ---- Songs -------------------------------------------------------------------------------

    private View songsPage() {
        LinearLayout p = kit.column();
        p.setPadding(kit.dp(20), kit.dp(8), kit.dp(20), 0);
        EditText search = kit.field(T.of("Search songs"));
        search.setSingleLine(true);
        search.setText(wanted);
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {}

            @Override
            public void afterTextChanged(Editable e) {
                wanted = e.toString();
                sift();
            }
        });
        p.addView(search, kit.wide(0));
        HorizontalScrollView s = new HorizontalScrollView(this);
        s.setHorizontalScrollBarEnabled(false);
        chips = kit.row();
        s.addView(chips);
        p.addView(s, kit.wide(10));
        noSongs = kit.text("", 16, Kit.SOFT, false);
        p.addView(noSongs, kit.wide(12));
        ListView l = new ListView(this);
        l.setDivider(null);
        l.setSelector(kit.touch(0, 12));
        adapter = new BaseAdapter() {
            @Override
            public int getCount() { return rows.size(); }

            @Override
            public Object getItem(int i) { return rows.get(i); }

            @Override
            public long getItemId(int i) { return i; }

            @Override
            public View getView(int i, View old, ViewGroup in) {
                LinearLayout r = (LinearLayout) old;
                if (r == null) {
                    r = kit.column();
                    r.setPadding(kit.dp(4), kit.dp(9), kit.dp(4), kit.dp(9));
                    r.setMinimumHeight(kit.dp(60));
                    r.setGravity(Gravity.CENTER_VERTICAL);
                    for (int k = 0; k < 2; k++) {
                        TextView t = kit.text("", k == 0 ? 17 : 14, k == 0 ? Kit.TEXT : Kit.SOFT, k == 0);
                        Kit.oneLine(t);
                        r.addView(t, kit.wide(0));
                    }
                }
                JSONObject o = rows.get(i);
                ((TextView) r.getChildAt(0)).setText(o.optString("t"));
                TextView by = (TextView) r.getChildAt(1);
                by.setText(o.optString("a"));
                by.setVisibility(by.length() == 0 ? View.GONE : View.VISIBLE);
                return r;
            }
        };
        l.setAdapter(adapter);
        l.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> a, View v, int i, long id) {
                if (i < rows.size()) order("/pick?at=" + Car.in(rows.get(i).optString("at")), null);
                open(PLAYER);
            }
        });
        p.addView(l, new LinearLayout.LayoutParams(Kit.FILL, 0, 1));
        showLists();
        sift();
        return p;
    }

    private void loadSongs() {
        if (SystemClock.elapsedRealtime() - songsMs < OLD_SONGS_MS) return;
        slow.execute(new Runnable() {
            @Override
            public void run() {
                final JSONObject o;
                try {
                    Car.Answer a = car.get("/playlists");
                    if (!a.ok()) return;
                    o = a.json();
                } catch (IOException away) {
                    return;
                }
                then(new Runnable() {
                    @Override
                    public void run() {
                        songsMs = SystemClock.elapsedRealtime();
                        allSongs = o.optJSONArray("songs") == null ? new JSONArray() : o.optJSONArray("songs");
                        lists = o.optJSONArray("lists") == null ? new JSONArray() : o.optJSONArray("lists");
                        if (page != SONGS || !car.paired()) return;
                        showLists();
                        sift();
                    }
                });
            }
        });
    }

    private void showLists() {
        chips.removeAllViews();
        for (int i = -1; i < lists.length(); i++) {
            final String name = i < 0 ? null : lists.optJSONObject(i).optString("n");
            boolean on = name == null ? list == null : name.equals(list);
            TextView t = kit.button(name == null ? T.of("All songs") : name, on, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    list = name;
                    showLists();
                    sift();
                }
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(Kit.WRAP, Kit.WRAP);
            p.setMarginEnd(kit.dp(8));
            chips.addView(t, p);
            if (on && name != null) {
                IconButton go = new IconButton(this, Signs.PLAY, T.of("Play") + " " + name, Kit.RAISED, Kit.ACCENT);
                go.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        order("/play?list=" + Car.in(name), null);
                        open(PLAYER);
                    }
                });
                LinearLayout.LayoutParams g = new LinearLayout.LayoutParams(kit.dp(48), kit.dp(48));
                g.setMarginEnd(kit.dp(8));
                chips.addView(go, g);
            }
        }
    }

    /** Leaves the songs of the chosen list that have every word that was typed. */
    private void sift() {
        rows.clear();
        String[] parts = wanted.trim().toLowerCase(Locale.ROOT).split("\\s+");
        JSONArray in = null;
        for (int i = 0; i < lists.length(); i++) if (lists.optJSONObject(i).optString("n").equals(list)) in = lists.optJSONObject(i).optJSONArray("songs");
        for (int i = 0; i < (in == null ? allSongs : in).length(); i++) {
            JSONObject o = allSongs.optJSONObject(in == null ? i : in.optInt(i));
            if (o == null) continue;
            String of = (o.optString("t") + " " + o.optString("a")).toLowerCase(Locale.ROOT);
            boolean fits = true;
            for (String part : parts) fits &= of.contains(part);
            if (fits) rows.add(o);
        }
        noSongs.setText(rows.isEmpty() && songsMs > 0 ? T.of(allSongs.length() == 0 ? "No songs on the car's USB stick." : "Nothing found.") : "");
        noSongs.setVisibility(noSongs.length() == 0 ? View.GONE : View.VISIBLE);
        adapter.notifyDataSetChanged();
    }

    // ---- Sending -----------------------------------------------------------------------------

    private View sendPage() {
        LinearLayout p = kit.column();
        String before = words == null ? "" : words.getText().toString();
        words = kit.field(T.of("A place, a link or any text"));
        words.setText(before);
        words.setMaxLines(4);
        p.addView(words, kit.wide(0));
        p.addView(kit.button(T.of("Navigate"), true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String s = typed();
                if (s != null) navigate(s);
            }
        }), kit.wide(12));
        p.addView(pair("Open page", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String s = typed();
                if (s == null) return;
                String link = link(s);
                if (link == null) say("That isn't a web link.");
                else order("/open?url=" + Car.in(link), "Opened in the car.");
            }
        }, "Copy to the car", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String s = typed();
                if (s != null) copy(s);
            }
        }), kit.wide(10));
        p.addView(pair("Home", saved("home"), "Work", saved("work")), kit.wide(10));
        p.addView(pair("Send songs", pick(PICK_SONGS, "audio/*"), "Play a video", pick(PICK_VIDEO, "video/mp4")), kit.wide(28));
        sendNote = kit.text("", 16, Kit.ACCENT, true);
        sendNote.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        p.addView(sendNote, kit.wide(18));
        p.addView(kit.text(T.of("In other apps, such as Google Maps, you can also use Share > Bluetooth+ Remote."), 14, Kit.SOFT, false), kit.wide(12));
        return scrolling(p);
    }

    private LinearLayout pair(String a, View.OnClickListener onA, String b, View.OnClickListener onB) {
        LinearLayout r = kit.row();
        r.addView(kit.button(T.of(a), false, onA), kit.share(0));
        r.addView(kit.button(T.of(b), false, onB), kit.share(10));
        return r;
    }

    private String typed() {
        String s = words.getText().toString().trim();
        if (!s.isEmpty()) return s;
        say("Type something first.");
        return null;
    }

    private View.OnClickListener saved(final String which) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) { order("/navigate?saved=" + which, "The car is starting the way there."); }
        };
    }

    private View.OnClickListener pick(final int what, final String type) {
        return new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type)
                        .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, what == PICK_SONGS);
                try {
                    startActivityForResult(i, what);
                } catch (android.content.ActivityNotFoundException noFiles) {
                    say("The file couldn't be read.");
                }
            }
        };
    }

    /** The first web link in a text, or null. */
    static String link(String text) {
        Matcher m = LINK.matcher(text);
        return m.find() ? m.group() : null;
    }

    /** What to ask the car for a place. Maps shares its name and its link together. */
    static String way(String text) {
        String link = link(text);
        if (link == null) return "/navigate?to=" + Car.in(text);
        String name = text.replace(link, "").trim();
        int end = name.indexOf('\n');
        if (end > 0) name = name.substring(0, end).trim();
        return "/navigate?to=" + Car.in(link) + (name.isEmpty() ? "" : "&name=" + Car.in(name));
    }

    private void navigate(String text) { order(way(text), "The car is starting the way there."); }

    private void copy(final String text) {
        slow.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    tell(car.put("/clip", text.getBytes("UTF-8")), "Copied to the car.");
                } catch (IOException away) {
                    tell(null, null);
                }
            }
        });
    }

    private void order(final String path, final String done) {
        quick.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    tell(car.post(path), done);
                } catch (IOException away) {
                    tell(null, null);
                }
            }
        });
    }

    /** Says how it went. A null answer means that the car didn't. */
    private void tell(final Car.Answer a, final String done) {
        then(new Runnable() {
            @Override
            public void run() {
                if (a != null && a.ok()) {
                    if (done != null) say(a.json().has("route") ? "The car leaves directions to Grim. In the car, choose a map app in Setup > Map." : done);
                } else if (a != null && a.status == 401) forgotten();
                else say(problem(a));
            }
        });
    }

    private static String problem(Car.Answer a) {
        if (a == null) return "The car isn't answering. Is it on, and on your hotspot?";
        switch (a.status) {
            case 409: return !"not set".equals(a.json().optString("error")) ? "It didn't work. Try again." : "Set it in the car first, on the Map page.";
            case 413: return "It is too big.";
            case 415: return "The car can't use this kind of file.";
            case 501: return "There is no app for it in the car.";
            case 507: return "There is no room in the car.";
            default: return "It didn't work. Try again.";
        }
    }

    /** Gets the log from the car and opens Android's list of apps to send it with. */
    private void sendLog() {
        say("Getting the car's log…");
        slow.execute(new Runnable() {
            @Override
            public void run() {
                String problem = null;
                android.net.Uri log = null;
                try {
                    Car.Answer a = car.get("/log");
                    if (a.ok()) {
                        String phone = "\n==== Sent with Bluetooth+ Remote " + getPackageManager().getPackageInfo(getPackageName(), 0).versionName
                                + " on " + android.os.Build.MODEL + ", SDK " + android.os.Build.VERSION.SDK_INT + "\n";
                        java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
                        all.write(a.body);
                        all.write(phone.getBytes("UTF-8"));
                        log = LogFile.save(MainActivity.this, a.name, all.toByteArray());
                    } else {
                        problem = a.status == 404 ? "Update Bluetooth+ in the car to 0.40 first." : "It didn't work. Try again.";
                    }
                } catch (Exception lost) {
                    problem = "The car isn't connected.";
                }
                final String said = problem;
                final android.net.Uri found = log;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) return;
                        if (said != null) say(said);
                        else startActivity(Intent.createChooser(LogFile.share(found), T.of("Send the car's log")));
                    }
                });
            }
        });
    }

    private void say(String what) { sayAs(T.of(what)); }

    private void sayAs(String what) {
        if (page == SEND && sendNote != null) sendNote.setText(what);
        else android.widget.Toast.makeText(this, what, android.widget.Toast.LENGTH_LONG).show();
    }

    @Override
    protected void onActivityResult(int what, int result, Intent i) {
        if (result != RESULT_OK || i == null) return;
        List<Uri> all = new ArrayList<Uri>();
        if (i.getClipData() != null) for (int k = 0; k < i.getClipData().getItemCount(); k++) all.add(i.getClipData().getItemAt(k).getUri());
        else if (i.getData() != null) all.add(i.getData());
        send(all, what);
    }

    private void send(List<Uri> all, final int what) {
        for (int i = 0; i < all.size(); i++) {
            final Uri u = all.get(i);
            final String count = all.size() == 1 ? "" : " (" + (i + 1) + " / " + all.size() + ")";
            slow.execute(new Runnable() {
                @Override
                public void run() { send(u, what, count); }
            });
        }
    }

    private void send(Uri u, int what, final String count) {
        // Another app could name one of this app's own files, such as the one with the key to the car.
        if (u == null || !ContentResolver.SCHEME_CONTENT.equals(u.getScheme())) {
            fail("The file couldn't be read.");
            return;
        }
        String name = null;
        long size = -1;
        try {
            Cursor c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null);
            if (c != null) {
                if (c.moveToFirst()) {
                    name = c.getString(0);
                    if (!c.isNull(1)) size = c.getLong(1);
                }
                c.close();
            }
        } catch (RuntimeException unknown) {
            // The file itself can still tell its size.
        }
        InputStream in = null;
        try {
            if (size <= 0) {
                AssetFileDescriptor d = getContentResolver().openAssetFileDescriptor(u, "r");
                if (d != null) {
                    size = d.getLength();
                    d.close();
                }
            }
            in = getContentResolver().openInputStream(u);
        } catch (IOException gone) {
            // Said below.
        } catch (RuntimeException notAllowed) {
            // Said below.
        }
        if (in == null || size <= 0) {
            fail("The file couldn't be read.");
            return;
        }
        if (name == null) name = "file";
        if (what == PICK_VIDEO && !name.toLowerCase(Locale.US).endsWith(".mp4")) {
            close(in);
            fail("Videos have to be MP4.");
            return;
        }
        final String shown = name;
        final long all = size;
        try {
            Car.Answer a = car.put((what == PICK_VIDEO ? "/movies" : "/songs") + "?name=" + Car.in(name), in, size, new Car.Progress() {
                private int last = -1;

                @Override
                public void sent(long bytes) {
                    final int part = (int) (bytes * 100 / all);
                    if (part == last) return;
                    last = part;
                    then(new Runnable() {
                        @Override
                        public void run() { if (page == SEND) sayAs(T.of("Sending: ") + shown + count + "  " + part + "%"); }
                    });
                }
            });
            if (a.ok() && what == PICK_VIDEO) watch(name);
            songsMs = -OLD_SONGS_MS;
            tell(a, "Sent.");
        } catch (IOException away) {
            tell(null, null);
        } finally {
            close(in);
        }
    }

    /** Plays the video that was just sent. */
    private void watch(String name) throws IOException {
        JSONArray v = car.get("/movies").json().optJSONArray("videos");
        for (int i = 0; v != null && i < v.length(); i++) {
            if (name.equals(v.optJSONObject(i).optString("name"))) {
                car.post("/watch?id=" + Car.in(v.optJSONObject(i).optString("id")));
                return;
            }
        }
    }

    private static void close(InputStream in) {
        try {
            in.close();
        } catch (IOException ignored) {
            // It was only read.
        }
    }

    private void fail(final String why) {
        then(new Runnable() {
            @Override
            public void run() { say(why); }
        });
    }

    // ---- Shared from other apps ----------------------------------------------------------------

    /** Kept until the car is connected. */
    private Intent waiting;

    private void take(final Intent i) {
        waiting = null;
        if (i == null || i.getAction() == null || !i.getAction().startsWith(Intent.ACTION_SEND)) return;
        if (!car.paired()) {
            waiting = i;
            connectNote.setText(T.of("Connect to the car first."));
            return;
        }
        open(SEND);
        final String text = i.getStringExtra(Intent.EXTRA_TEXT);
        final List<Uri> files = new ArrayList<Uri>();
        ArrayList<Uri> many = Intent.ACTION_SEND_MULTIPLE.equals(i.getAction()) ? i.<Uri>getParcelableArrayListExtra(Intent.EXTRA_STREAM) : null;
        if (many != null) files.addAll(many);
        else if (i.getParcelableExtra(Intent.EXTRA_STREAM) != null) files.add(i.<Uri>getParcelableExtra(Intent.EXTRA_STREAM));
        if (files.isEmpty()) {
            // One tap on Navigate, Open page or Copy does the rest.
            if (text != null) words.setText(text.trim());
            return;
        }
        // Any app can start this screen, so the person decides.
        new AlertDialog.Builder(this).setTitle(T.of("Send to the car")).setMessage(names(files))
                .setNegativeButton(T.of("Cancel"), null).setPositiveButton(T.of("Send"), new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface d, int button) {
                for (Uri u : files) {
                    List<Uri> one = new ArrayList<Uri>();
                    one.add(u);
                    String type = ContentResolver.SCHEME_CONTENT.equals(u.getScheme()) ? getContentResolver().getType(u) : null;
                    send(one, type != null && type.startsWith("video/") ? PICK_VIDEO : PICK_SONGS);
                }
            }
        }).show();
    }

    private String names(List<Uri> files) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < files.size() && i < 5; i++) s.append(i == 0 ? "" : "\n").append(files.get(i).getLastPathSegment());
        return files.size() > 5 ? s + "\n+" + (files.size() - 5) : s.toString();
    }
}
