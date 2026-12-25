package app.btplus.car;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity implements BtLink.Listener,
        SongLibrary.Listener, SongPlayer.Listener {
    private static final int MUSIC = 0, SONGS = 1, PHONES = 2, CALLS = 3, SETUP = 4;
    private static final int FILL = Look.FILL, WRAP = Look.WRAP;

    private final Handler clock = new Handler();
    private BtLink bt;
    private SharedPreferences prefs;
    private Look look;
    private CallsPage calls;
    private SongsPage songs;
    private SongLibrary library;
    private SongPlayer player;
    /** The Bluetooth song whose cover was asked for, with what that search could use. */
    private String coverFor;
    private int page = MUSIC;
    /** The page to go back to when a call that opened the Calls page ends. */
    private int pageBeforeCall = -1;
    private boolean callSeen, wantsSound;
    private FrameLayout content;
    private TextView[] tabs;
    private TextView phoneStatus;

    private ArtView art;
    private TextView title, artist, album, elapsed, total;
    private ProgressLine progress;
    private View times;
    private IconButton play, previous, next;
    private TextView musicAction;
    private LinearLayout pairedList, foundList;
    private TextView searchButton, phonesNotice, searchHint;
    private TextView checkState, checkReplies, recordButton, callsNote, originalButton, originalNote, unitName, unitPin, putBack;
    private String phonesShown;
    /** Whether the unit takes the off command from this app, or null while that is checked. */
    private Boolean shellReady;
    private boolean turning;
    /** The newer version the updater found, or null. Shared across activity restarts. */
    private static Updater.Release available;
    private static boolean checkedThisRun;
    private boolean downloading;
    private String updateNoteText = "";
    private TextView appVersion, updateButton, updateNote;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            showPosition();
            if (page == CALLS) calls.tick();
            if (page == SONGS) songs.tick();
            clock.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        UsbLog.begin(this);
        bt = BtLink.get();
        prefs = getSharedPreferences("look", MODE_PRIVATE);
        library = SongLibrary.get(this);
        player = SongPlayer.get(this);
        if (state != null) page = state.getInt("page", MUSIC);
        build();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("page", page);
    }

    @Override
    protected void onStart() {
        super.onStart();
        bt = BtLink.get();
        bt.add(this);
        if (!bt.demo()) CallService.follow(this);
        CallService.screenChanged(true);
        library.add(this);
        player.add(this);
        library.load();
        bt.start();
        wantsSound = page == MUSIC;
        if (!checkedThisRun && !bt.demo()) {
            checkedThisRun = true;
            checkUpdate(false);
        }
        update();
        clock.post(tick);
    }

    @Override
    protected void onStop() {
        clock.removeCallbacks(tick);
        bt.stopSearch();
        bt.remove(this);
        library.remove(this);
        player.remove(this);
        CallService.screenChanged(false);
        super.onStop();
    }

    @Override
    public void onConfigurationChanged(Configuration c) {
        super.onConfigurationChanged(c);
        build();
        update();
    }

    @Override
    public void onBtChanged() { update(); }

    @Override
    public void onSongsChanged() {
        if (page == SONGS || page == MUSIC) update();
    }

    @Override
    public void onPlayerChanged() {
        if (page == SONGS) update();
    }

    // ---- Frame ---------------------------------------------------------------------------

    private void build() {
        look = new Look(this);

        LinearLayout root = look.column();
        root.setBackgroundColor(Look.BACKGROUND);
        root.setPadding(look.px(28), look.px(14), look.px(28), look.px(20));

        LinearLayout bar = look.row();
        String[] names = {"Music", "Songs", "Phones", "Calls", "Setup"};
        tabs = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            final int target = i;
            tabs[i] = look.text(names[i], 24, Look.SOFT, true);
            tabs[i].setGravity(Gravity.CENTER);
            tabs[i].setPadding(look.px(24), 0, look.px(24), 0);
            tabs[i].setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { open(target); }
            });
            bar.addView(tabs[i], look.at(WRAP, look.px(64), 0, 0, 8));
        }
        phoneStatus = look.text("", 20, Look.SOFT, false);
        Look.oneLine(phoneStatus);
        phoneStatus.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        bar.addView(phoneStatus, new LinearLayout.LayoutParams(0, look.px(64), 1));
        root.addView(bar, new LinearLayout.LayoutParams(FILL, WRAP));

        content = new FrameLayout(this);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(FILL, 0, 1);
        p.topMargin = look.px(16);
        root.addView(content, p);
        setContentView(root);
        showPage();
    }

    private void open(int target) {
        pageBeforeCall = -1;
        wantsSound = target == MUSIC;
        go(target);
    }

    private void go(int target) {
        if (target == page) return;
        if (page == PHONES) bt.stopSearch();
        page = target;
        showPage();
        update();
    }

    private void showPage() {
        for (int i = 0; i < tabs.length; i++) {
            boolean on = i == page;
            tabs[i].setTextColor(on ? Look.ON_ACCENT : Look.SOFT);
            tabs[i].setBackground(look.round(on ? look.accent : Look.BACKGROUND, 32));
            tabs[i].setSelected(on);
        }
        content.removeAllViews();
        phonesShown = null;
        coverFor = null;
        calls = new CallsPage(look, bt);
        songs = new SongsPage(look);
        View v = page == MUSIC ? musicPage() : page == SONGS ? songs.view() : page == PHONES ? phonesPage()
                : page == CALLS ? calls.view() : setupPage();
        content.addView(v, new FrameLayout.LayoutParams(FILL, FILL));
    }

    private void update() {
        if (bt.inCall() != callSeen) {
            callSeen = bt.inCall();
            int target = callSeen ? CALLS : pageBeforeCall;
            pageBeforeCall = callSeen && page != CALLS ? page : -1;
            if (target >= 0 && target != page) {
                go(target);
                return;
            }
        }
        // Once for each visit to the Music page, so the radio can be chosen again afterwards.
        if (wantsSound && bt.connected()) {
            wantsSound = false;
            // A song from the folder keeps playing until play is pressed here.
            if (!player.playing()) bt.useBluetoothSound();
        }
        String name = bt.phoneName();
        phoneStatus.setText(bt.connected() ? (name == null ? "Phone connected" : name)
                : bt.connecting() != null ? "Connecting…" : bt.open() ? "No phone" : "");
        if (bt.demo()) phoneStatus.setText("Demo: " + phoneStatus.getText());
        phoneStatus.setTextColor(bt.connected() ? Look.TEXT : Look.SOFT);
        if (page == MUSIC) updateMusic();
        else if (page == SONGS) songs.update();
        else if (page == PHONES) updatePhones();
        else if (page == CALLS) calls.update();
        else updateSetup();
    }

    // ---- Music ---------------------------------------------------------------------------

    private static final int ART = 430;

    private View musicPage() {
        LinearLayout page = look.row();
        art = new ArtView(this);
        page.addView(art, look.at(look.px(ART), look.px(ART), 0, 0, 40));

        LinearLayout side = look.column();
        side.setGravity(Gravity.CENTER_VERTICAL);
        title = look.text("", 42, Look.TEXT, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        side.addView(title, look.wide(0));
        artist = look.text("", 28, Look.TEXT, false);
        Look.oneLine(artist);
        side.addView(artist, look.wide(10));
        album = look.text("", 22, Look.SOFT, false);
        Look.oneLine(album);
        side.addView(album, look.wide(4));

        LinearLayout t = look.column();
        progress = new ProgressLine(this, Look.RAISED, look.accent);
        t.addView(progress, new LinearLayout.LayoutParams(FILL, look.px(8)));
        LinearLayout numbers = look.row();
        elapsed = look.text("", 18, Look.SOFT, false);
        total = look.text("", 18, Look.SOFT, false);
        total.setGravity(Gravity.END);
        numbers.addView(elapsed, new LinearLayout.LayoutParams(0, WRAP, 1));
        numbers.addView(total, new LinearLayout.LayoutParams(0, WRAP, 1));
        t.addView(numbers, look.wide(8));
        times = t;
        side.addView(t, look.wide(24));

        LinearLayout keys = look.row();
        previous = new IconButton(this);
        previous.set(IconButton.PREVIOUS, "Previous song", Look.RAISED, Look.TEXT);
        play = new IconButton(this);
        next = new IconButton(this);
        next.set(IconButton.NEXT, "Next song", Look.RAISED, Look.TEXT);
        keys.addView(previous, look.at(look.px(100), look.px(100), 0, 0, 24));
        keys.addView(play, look.at(look.px(124), look.px(124), 0, 0, 24));
        keys.addView(next, look.at(look.px(100), look.px(100), 0, 0, 0));
        previous.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                player.pause();
                bt.previous();
            }
        });
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                player.pause();
                bt.playPause();
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                player.pause();
                bt.next();
            }
        });
        musicAction = look.button("", true);
        side.addView(keys, look.wide(20));
        side.addView(musicAction, look.at(WRAP, look.px(76), 24, 0, 0));
        page.addView(side, new LinearLayout.LayoutParams(0, FILL, 1));
        return page;
    }

    private void updateMusic() {
        boolean song = bt.connected() && bt.title() != null;
        String heading, line;
        if (bt.opening()) {
            heading = "Starting Bluetooth…";
            line = "";
        } else if (!bt.open()) {
            heading = noModule() ? "This isn't a Topway unit" : "Can't reach this unit's Bluetooth";
            line = noModule() ? "Try the demo to look around." : "The original Bluetooth app still works.";
        } else if (!bt.connected()) {
            heading = "No phone connected";
            line = "Connect one to play music.";
        } else {
            heading = song ? bt.title() : "Ready to play";
            line = song ? bt.artist() : "Press play to start your music.";
        }
        title.setText(heading);
        Look.put(artist, line);
        Look.put(album, song ? bt.album() : null);
        showCover(song);

        boolean keys = bt.connected();
        ((View) play.getParent()).setVisibility(keys ? View.VISIBLE : View.GONE);
        play.set(bt.playing() ? IconButton.PAUSE : IconButton.PLAY,
                bt.playing() ? "Pause" : "Play", look.accent, Look.ON_ACCENT);
        if (keys || bt.opening()) {
            musicAction.setVisibility(View.GONE);
        } else {
            musicAction.setVisibility(View.VISIBLE);
            musicAction.setText(bt.open() ? "Choose a phone" : noModule() ? "Start demo" : "Open original app");
            musicAction.setOnClickListener(bt.open() ? new View.OnClickListener() {
                @Override
                public void onClick(View v) { MainActivity.this.open(PHONES); }
            } : noModule() ? new View.OnClickListener() {
                @Override
                public void onClick(View v) { switchDemo(); }
            } : openFactoryApp);
        }
        showPosition();
    }

    private void showCover(boolean song) {
        // The folder's songs are part of it: a cover may turn up once they are read.
        final String now = song ? bt.title() + "\n" + bt.artist() + "\n" + library.version() : "";
        if (now.equals(coverFor)) return;
        String before = coverFor;
        coverFor = now;
        if (!song || before == null || !before.startsWith(bt.title() + "\n" + bt.artist() + "\n")) {
            art.setSong(song ? bt.title() + bt.artist() : null, look.accent);
        }
        if (!song) return;
        final ArtView on = art;
        Covers.ofPlaying(this, bt.title(), bt.artist(), look.px(ART), new Covers.Listener() {
            @Override
            public void onCover(android.graphics.Bitmap b) { on.setCover(b); }
            @Override
            public boolean wanted() { return on == art && now.equals(coverFor); }
        });
    }

    /** True on a phone or a simulator, where only the demo can run. */
    private boolean noModule() { return !bt.demo() && !TopwayChannel.present(); }

    private void showPosition() {
        if (page != MUSIC || times == null) return;
        long at = bt.positionMs(), length = bt.lengthMs();
        boolean known = bt.connected() && bt.title() != null && at >= 0 && length > 0;
        times.setVisibility(known ? View.VISIBLE : View.GONE);
        if (!known) return;
        progress.setPart((float) at / length);
        elapsed.setText(clockText(at));
        total.setText(clockText(length));
    }

    static String clockText(long ms) {
        long s = ms / 1000;
        return s >= 3600 ? String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
                : String.format(Locale.US, "%d:%02d", s / 60, s % 60);
    }

    // ---- Phones --------------------------------------------------------------------------

    private View phonesPage() {
        LinearLayout page = look.row();
        page.setGravity(Gravity.TOP);

        LinearLayout left = look.column();
        left.addView(look.text("Your phones", 26, Look.TEXT, true), look.wide(0));
        phonesNotice = look.text("", 20, look.accent, false);
        left.addView(phonesNotice, look.wide(8));
        pairedList = look.column();
        left.addView(look.scroll(pairedList), look.fillBelow(12));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, FILL, 1);
        l.rightMargin = look.px(40);
        page.addView(left, l);

        LinearLayout right = look.column();
        right.addView(look.text("Add a phone", 26, Look.TEXT, true), look.wide(0));
        searchHint = look.text("", 20, Look.SOFT, false);
        right.addView(searchHint, look.wide(8));
        searchButton = look.button("", true);
        searchButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bt.searching()) bt.stopSearch();
                else bt.search();
            }
        });
        right.addView(searchButton, look.at(WRAP, look.px(72), 16, 0, 0));
        foundList = look.column();
        right.addView(look.scroll(foundList), look.fillBelow(12));
        page.addView(right, new LinearLayout.LayoutParams(0, FILL, 1));
        return page;
    }

    private void updatePhones() {
        Look.put(phonesNotice, bt.open() ? bt.notice() : null);
        searchButton.setEnabled(bt.open());
        searchButton.setAlpha(bt.open() ? 1f : 0.35f);
        searchButton.setText(bt.searching() ? "Stop searching" : "Search for phones");
        searchHint.setText(!bt.open() ? "Bluetooth control isn't available. See Setup."
                : bt.unitName() == null ? "Open Bluetooth settings on your phone first."
                : "Open Bluetooth settings on your phone. This unit is called \"" + bt.unitName() + "\".");

        // Rebuilt only when it differs, so the lists keep their place while music plays.
        List<BtLink.Phone> known = bt.paired(), found = bt.found();
        StringBuilder now = new StringBuilder();
        for (BtLink.Phone p : known) now.append(p.address).append(p.name).append(bt.isConnected(p)).append(';');
        now.append('|');
        for (BtLink.Phone p : found) now.append(p.address).append(p.name).append(';');
        now.append(bt.connecting() == null ? "" : bt.connecting().address).append(bt.open()).append(bt.searching());
        if (now.toString().equals(phonesShown)) return;
        phonesShown = now.toString();

        pairedList.removeAllViews();
        for (BtLink.Phone p : known) pairedList.addView(phoneRow(p, false), look.wide(10));
        if (known.isEmpty() && bt.open()) pairedList.addView(look.text("No phones saved on this unit yet.", 20, Look.SOFT, false), look.wide(4));
        foundList.removeAllViews();
        for (BtLink.Phone p : found) foundList.addView(phoneRow(p, true), look.wide(10));
        if (found.isEmpty() && bt.searching()) foundList.addView(look.text("Searching…", 20, Look.SOFT, false), look.wide(4));
    }

    private View phoneRow(final BtLink.Phone p, boolean isNew) {
        final boolean on = bt.isConnected(p);
        boolean busy = bt.connecting() != null && bt.connecting().address.equals(p.address);
        LinearLayout r = look.row();
        r.setPadding(look.px(22), look.px(8), look.px(10), look.px(8));
        r.setBackground(look.round(Look.PANEL, 14));
        LinearLayout words = look.column();
        words.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = look.text(p.label(), 24, Look.TEXT, false);
        Look.oneLine(name);
        words.addView(name, look.wide(0));
        if (on) words.addView(look.text("Connected", 18, look.accent, false), look.wide(0));
        r.addView(words, new LinearLayout.LayoutParams(0, look.px(64), 1));
        TextView act = look.button(busy ? "Connecting…" : on ? "Disconnect" : isNew ? "Pair" : "Connect", false);
        act.setEnabled(!busy);
        act.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (on) bt.disconnect();
                else bt.connect(p);
            }
        });
        r.addView(act, look.at(WRAP, look.px(64), 0, 12, 0));
        return r;
    }

    // ---- Setup ---------------------------------------------------------------------------

    private View setupPage() {
        LinearLayout page = look.column();

        LinearLayout app = look.row();
        appVersion = look.text("", 26, Look.TEXT, true);
        app.addView(appVersion, new LinearLayout.LayoutParams(0, WRAP, 1));
        updateButton = action("", new View.OnClickListener() {
            @Override
            public void onClick(View v) { onUpdateButton(); }
        });
        app.addView(updateButton, look.at(WRAP, look.px(64), 0, 0, 0));
        page.addView(app, look.wide(0));
        updateNote = look.text("", 20, look.accent, false);
        page.addView(updateNote, look.wide(8));

        LinearLayout top = look.row();
        top.addView(look.text("Color", 26, Look.TEXT, true), look.at(WRAP, WRAP, 0, 0, 28));
        for (int i = 0; i < Look.ACCENTS.length; i++) {
            final int choice = i;
            boolean on = Look.ACCENTS[i] == look.accent;
            TextView b = look.text(Look.ACCENT_NAMES[i], 20, on ? Look.ON_ACCENT : Look.ACCENTS[i], true);
            b.setGravity(Gravity.CENTER);
            b.setPadding(look.px(26), 0, look.px(26), 0);
            b.setBackground(look.round(on ? look.accent : Look.PANEL, 32));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.edit().putInt("accent", choice).apply();
                    build();
                    update();
                }
            });
            top.addView(b, look.at(WRAP, look.px(64), 0, 0, 12));
        }
        page.addView(top, look.wide(20));

        LinearLayout covers = look.row();
        final TextView coversNote = look.text("", 20, Look.SOFT, false);
        final TextView online = action("", null);
        final Runnable showOnline = new Runnable() {
            @Override
            public void run() {
                boolean on = Covers.online(MainActivity.this);
                online.setText(on ? "Turn off" : "Turn on");
                online.setContentDescription(on ? "Turn off online covers" : "Turn on online covers");
                coversNote.setText(on ? "On. Song and artist names go to Apple's music search when your files have no cover."
                        : "Off. Covers come only from the folder on the Songs page.");
            }
        };
        online.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Covers.setOnline(MainActivity.this, !Covers.online(MainActivity.this));
                showOnline.run();
            }
        });
        showOnline.run();
        LinearLayout coverWords = look.column();
        coverWords.addView(look.text("Online covers", 26, Look.TEXT, true), look.wide(0));
        coverWords.addView(coversNote, look.wide(2));
        covers.addView(coverWords, new LinearLayout.LayoutParams(0, WRAP, 1));
        covers.addView(online, look.at(WRAP, look.px(64), 0, 16, 0));
        page.addView(covers, look.wide(20));

        LinearLayout names = look.row();
        unitName = look.text("", 24, Look.TEXT, false);
        Look.oneLine(unitName);
        names.addView(unitName, new LinearLayout.LayoutParams(0, WRAP, 1));
        names.addView(action("Change name", new View.OnClickListener() {
            @Override
            public void onClick(View v) { edit(false); }
        }), look.at(WRAP, look.px(64), 0, 12, 24));
        unitPin = look.text("", 24, Look.TEXT, false);
        names.addView(unitPin, look.at(WRAP, WRAP, 0, 0, 0));
        names.addView(action("Change PIN", new View.OnClickListener() {
            @Override
            public void onClick(View v) { edit(true); }
        }), look.at(WRAP, look.px(64), 0, 12, 0));
        page.addView(names, look.wide(20));
        putBack = look.button("", true);
        putBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bt.unitName() == null) bt.setUnitName(prefs.getString("name", "CAR"));
                if (bt.pin() == null) bt.setPin(prefs.getString("pin", "0000"));
            }
        });
        page.addView(putBack, look.at(WRAP, look.px(64), 12, 0, 0));

        LinearLayout check = look.row();
        check.addView(look.text("Bluetooth check", 26, Look.TEXT, true), new LinearLayout.LayoutParams(0, WRAP, 1));
        check.addView(action("Check again", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                bt.start();
                checkAccess();
            }
        }), look.at(WRAP, look.px(64), 0, 0, 12));
        check.addView(action(bt.demo() ? "Stop demo" : "Demo", new View.OnClickListener() {
            @Override
            public void onClick(View v) { switchDemo(); }
        }), look.at(WRAP, look.px(64), 0, 0, 12));
        check.addView(action("Open original app", openFactoryApp), look.at(WRAP, look.px(64), 0, 0, 0));
        page.addView(check, look.wide(24));

        checkState = look.text("", 20, Look.TEXT, false);
        checkState.setLineSpacing(0, 1.2f);
        page.addView(checkState, look.wide(12));
        originalButton = action("", new View.OnClickListener() {
            @Override
            public void onClick(View v) { askToTurnOriginal(); }
        });
        page.addView(originalButton, look.at(WRAP, look.px(64), 14, 0, 0));
        originalNote = look.text("", 20, look.accent, false);
        Look.put(originalNote, null);
        page.addView(originalNote, look.wide(10));
        LinearLayout tests = look.row();
        recordButton = action("", new View.OnClickListener() {
            @Override
            public void onClick(View v) { bt.setRecording(!bt.recording()); }
        });
        tests.addView(recordButton, look.at(WRAP, look.px(64), 0, 0, 12));
        if (bt.demo()) {
            tests.addView(action("Demo a call", new View.OnClickListener() {
                @Override
                public void onClick(View v) { bt.dial(DemoChannel.INCOMING); }
            }), look.at(WRAP, look.px(64), 0, 0, 0));
        }
        page.addView(tests, look.wide(14));
        callsNote = look.text("Recording. Have someone call you, answer, then hang up.", 20, look.accent, false);
        page.addView(callsNote, look.wide(10));
        checkReplies = look.text("", 18, Look.SOFT, false);
        checkReplies.setLineSpacing(0, 1.2f);
        page.addView(checkReplies, look.wide(12));
        checkAccess();
        return look.scroll(page);
    }

    private TextView action(String words, View.OnClickListener l) {
        TextView t = look.button(words, false);
        t.setOnClickListener(l);
        return t;
    }

    private void edit(final boolean pin) {
        final EditText field = new EditText(this);
        String now = pin ? bt.pin() : bt.unitName();
        field.setText(now == null ? "" : now);
        field.setSelection(field.length());
        field.setInputType(pin ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(pin ? 4 : 20)});
        new AlertDialog.Builder(this).setTitle(pin ? "PIN (4 digits)" : "Name that phones see")
                .setView(field)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String s = field.getText().toString().trim();
                        if (pin ? s.length() != 4 : s.isEmpty()) {
                            Toast.makeText(MainActivity.this, pin ? "The PIN needs 4 digits. Nothing changed."
                                    : "The name can't be empty. Nothing changed.", Toast.LENGTH_LONG).show();
                        } else if (pin) {
                            bt.setPin(s);
                        } else {
                            bt.setUnitName(s);
                        }
                    }
                }).show();
    }

    private void checkAccess() {
        new Thread(new Runnable() {
            @Override
            public void run() {
                final boolean ready = UnitShell.ready();
                clock.post(new Runnable() {
                    @Override
                    public void run() {
                        shellReady = ready;
                        UsbLog.add("unit commands: " + (ready ? "ready" : "closed"));
                        if (page == SETUP) updateSetup();
                    }
                });
            }
        }).start();
    }

    private void askToTurnOriginal() {
        final boolean on = OriginalApp.off(this);
        if (!on && bt.soundPath() != 0) {
            Look.put(originalNote, "Not available: the unit's Bluetooth sound may go through the original app.");
            return;
        }
        if (!Boolean.TRUE.equals(shellReady)) {
            Look.put(originalNote, "The unit doesn't take this command yet. In Developer options, turn on USB debugging "
                    + "and any option for debugging over Wi-Fi or network. Then tap Check again.");
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(on ? "Turn the original app back on?" : "Turn the original app off?")
                .setMessage(on ? "It takes over again after a restart."
                        : "After a restart, Bluetooth+ handles calls and music alone. You can turn the original back on here.\n\n"
                        + "If Android asks to allow USB debugging, check \"Always allow\" and tap Allow.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton(on ? "Turn on" : "Turn off", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) { turnOriginal(on); }
                }).show();
    }

    private void turnOriginal(final boolean on) {
        turning = true;
        Look.put(originalNote, "Working. If Android asks, tap Allow.");
        updateSetup();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final String problem = OriginalApp.turn(getApplicationContext(), on);
                UsbLog.add("original app " + (on ? "on" : "off") + ": " + (problem == null ? "done" : "FAILED: " + problem));
                clock.post(new Runnable() {
                    @Override
                    public void run() {
                        turning = false;
                        if (!bt.demo()) CallService.follow(MainActivity.this);
                        if (page != SETUP) return;
                        Look.put(originalNote, problem == null
                                ? "Done. Restart the unit now, so that the change takes effect."
                                : "That didn't work (" + problem + "). Nothing changed.");
                        updateSetup();
                    }
                });
            }
        }).start();
    }

    private void switchDemo() {
        bt.remove(this);
        bt = BtLink.setDemo(!bt.demo());
        bt.add(this);
        if (!bt.demo()) CallService.follow(this);
        bt.start();
        showPage();
        update();
    }

    private boolean checkingUpdate;

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "?";
        }
    }

    private void onUpdateButton() {
        if (available == null) checkUpdate(true);
        else downloadAndInstall();
    }

    /** Looks for a newer version. Quiet on start; shows the outcome when the person asks. */
    private void checkUpdate(final boolean loud) {
        if (checkingUpdate || downloading) return;
        checkingUpdate = true;
        if (loud) updateNoteText = "";
        if (page == SETUP) updateSetup();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String problem = null;
                Updater.Release found = null;
                try {
                    found = Updater.check(getApplicationContext());
                } catch (Exception e) {
                    problem = e.getMessage() == null ? "couldn't reach GitHub" : e.getMessage();
                }
                final String error = problem;
                final Updater.Release release = found;
                clock.post(new Runnable() {
                    @Override
                    public void run() {
                        checkingUpdate = false;
                        if (release != null) available = release;
                        if (release != null) updateNoteText = "";
                        else if (loud && error != null) updateNoteText = "Couldn't check for updates: " + error + ".";
                        else if (loud) updateNoteText = "You have the latest version.";
                        UsbLog.add("update check: " + (release != null ? "v" + release.versionName + " available"
                                : error != null ? "failed: " + error : "up to date"));
                        if (page == SETUP) updateSetup();
                    }
                });
            }
        }).start();
    }

    private void downloadAndInstall() {
        final Updater.Release r = available;
        if (r == null || downloading) return;
        downloading = true;
        updateNoteText = "Downloading version " + r.versionName + "…";
        updateSetup();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String problem = null;
                java.io.File apk = null;
                try {
                    apk = Updater.download(getApplicationContext(), r, new Updater.Progress() {
                        @Override
                        public void downloaded(final int percent) {
                            clock.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (!downloading) return;
                                    updateNoteText = percent < 0 ? "Downloading version " + r.versionName + "…"
                                            : "Downloading version " + r.versionName + "… " + percent + "%";
                                    if (page == SETUP) updateSetup();
                                }
                            });
                        }
                    });
                } catch (Exception e) {
                    problem = e.getMessage() == null ? "the download failed" : e.getMessage();
                }
                final String error = problem;
                final java.io.File file = apk;
                clock.post(new Runnable() {
                    @Override
                    public void run() {
                        downloading = false;
                        if (error != null) {
                            updateNoteText = "Couldn't download the update: " + error + ".";
                            UsbLog.add("update download failed: " + error);
                        } else {
                            try {
                                Updater.install(getApplicationContext(), file);
                                updateNoteText = "Follow Android's installer to finish. If it asks, allow installs from Bluetooth+.";
                                UsbLog.add("update download: v" + r.versionName + " ok, installer opened");
                            } catch (RuntimeException noInstaller) {
                                updateNoteText = "This unit has no installer that Bluetooth+ can open.";
                                UsbLog.add("update installer refused: " + noInstaller.getClass().getSimpleName());
                            }
                        }
                        if (page == SETUP) updateSetup();
                    }
                });
            }
        }).start();
    }

    private void updateSetup() {
        appVersion.setText("Bluetooth+ " + versionName());
        boolean busy = checkingUpdate || downloading;
        updateButton.setEnabled(!busy && !bt.demo());
        updateButton.setText(downloading ? "Downloading…"
                : available != null ? "Install " + available.versionName
                : checkingUpdate ? "Checking…" : "Check for updates");
        if (updateNoteText.isEmpty() && available != null) {
            updateNoteText = "Version " + available.versionName + " is ready to install."
                    + (available.notes.isEmpty() ? "" : " " + available.notes);
        }
        Look.put(updateNote, bt.demo() ? null : updateNoteText);
        // Remembered, so that they can be put back if the unit ever loses them again.
        if (!bt.demo() && bt.unitName() != null) prefs.edit().putString("name", bt.unitName()).apply();
        if (!bt.demo() && bt.pin() != null) prefs.edit().putString("pin", bt.pin()).apply();
        unitName.setText("Name: " + (bt.unitName() == null ? "none" : bt.unitName()));
        unitPin.setText("PIN: " + (bt.pin() == null ? "none" : bt.pin()));
        Look.put(putBack, bt.lostNameOrPin() ? "Put the name and PIN back" : null);

        DisplayMetrics m = getResources().getDisplayMetrics();
        String system = TopwayChannel.property("ro.tw.version");
        StringBuilder s = new StringBuilder();
        s.append("Control channel: ").append(TopwayChannel.present() ? "found" : "not on this unit")
                .append(TopwayChannel.moduleInUse() ? "" : ", but this unit uses Android's Bluetooth");
        s.append("\nLink: ").append(bt.opening() ? "opening" : bt.open() ? "open" : "closed")
                .append(bt.error() == null ? "" : " (" + bt.error() + ")");
        s.append("\nReplies: ").append(bt.replyCount())
                .append("    Phone: ").append(bt.connected() ? "connected" : "none")
                .append("    Sound source: ").append(bt.source())
                .append("    Song title: ").append(bt.title() == null ? "none" : "received");
        if (TopwayChannel.present()) {
            boolean off = OriginalApp.off(this);
            s.append("\nOriginal app: ").append(!off ? "on"
                            : OriginalApp.waitsForRestart(this) ? "off after a restart" : "off, Bluetooth+ does its work")
                    .append("\nSafe to turn the original off: ").append(bt.soundPath() == 0 ? "yes"
                            : bt.soundPath() == 1 ? "NO, the unit's Bluetooth sound goes through it" : "unknown, so no")
                    .append(" (").append(bt.soundPath()).append(")")
                    .append("\nUnit commands: ").append(shellReady == null ? "checking…" : shellReady ? "ready" : "closed");
        }
        s.append("\nLog: ").append(UsbLog.status());
        s.append("\nUnit: ").append(system.isEmpty() ? "unknown version" : system)
                .append("    SDK ").append(Build.VERSION.SDK_INT)
                .append("    Screen ").append(m.widthPixels).append(" x ").append(m.heightPixels)
                .append(" at ").append(m.densityDpi);
        checkState.setText(s);
        originalButton.setVisibility(TopwayChannel.present() && !bt.demo() ? View.VISIBLE : View.GONE);
        originalButton.setText(OriginalApp.off(this) ? "Turn original app back on" : "Turn original app off");
        originalButton.setEnabled(!turning);
        recordButton.setText(bt.recording() ? "Stop recording" : "Record a call's codes");
        callsNote.setVisibility(bt.recording() ? View.VISIBLE : View.GONE);
        String r = bt.recentReplies(), recorded = bt.recordedReplies();
        checkReplies.setText((recorded.isEmpty() ? "" : "Call recording (no names or numbers):\n" + recorded + "\n\n")
                + (r.isEmpty() ? "No replies yet." : "Latest replies, newest first (no names or numbers):\n" + r));
    }

    // ---- Original app --------------------------------------------------------------------

    private final View.OnClickListener openFactoryApp = new View.OnClickListener() {
        @Override
        public void onClick(View v) {
            Intent i = getPackageManager().getLaunchIntentForPackage(OriginalApp.PACKAGE);
            try {
                if (i == null) throw new IllegalStateException();
                startActivity(i);
            } catch (Exception e) {
                Toast.makeText(MainActivity.this,
                        "Couldn't open the original Bluetooth app. Open it from the home screen.",
                        Toast.LENGTH_LONG).show();
            }
        }
    };
}
