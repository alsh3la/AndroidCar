package app.btplus.car;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity implements BtLink.Listener,
        SongLibrary.Listener, SongPlayer.Listener {
    private static final int MUSIC = 0, SONGS = 1, PHONES = 2, CALLS = 3, SETUP = 4, DRIVE = 5, HOME = 6, MAP = 7, APPS = 8, VIDEOS = 9, NEWS = 10, PRESETS = 11, GUEST = 12;
    private static final int FILL = Look.FILL, WRAP = Look.WRAP;

    private final Handler clock = new Handler();
    private BtLink bt;
    private SharedPreferences prefs;
    private Look look;
    private CallsPage calls;
    private SongsPage songs;
    private SongLibrary library;
    private SongPlayer player;
    private CoverSlot cover;
    private DrivePage drive;
    private HomePage home;
    private AppsPage apps;
    private MapPage map;
    private LyricsBox lyrics;
    private IdleScreen idle;
    /** True until the finger that closed the video is lifted. */
    private boolean swallow, swallowKey;
    private LinearLayout root;
    private LinearLayout bar;
    private TabBar pills;
    private View dim;
    private int page = MUSIC;
    /** The page to go back to when a call that opened the Calls page ends. */
    private int pageBeforeCall = -1;
    private boolean callSeen, wantsSound;
    private FrameLayout content;
    /** By page. Only the pages in the menu have one. */
    private TextView[] tabs;
    private IconButton setup, star;
    private MapSettings mapSettings;
    private TextView phonesLine;
    private TextView phoneStatus;
    private boolean statusSign;
    private int themeShown;
    private WelcomeScreen welcome;
    private VideoScreen video;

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
    private static final long CHECK_AGAIN_MS = 60000;
    private int checksLeft = 10;
    private final Runnable checkAgain = new Runnable() {
        @Override
        public void run() { if (!isFinishing() && available == null) checkUpdate(false); }
    };
    /** The version that can be gone back to, once its file is here. */
    private static String backTo;
    private int pageBeforeNews = SETUP;
    private TextView goBack, goBackNote;
    private String updateNoteText = "";
    private TextView linkNote, linkForget;
    private Toggle linkSwitch;
    private TextView appVersion, updateButton, updateNote;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (themeShown != Theme.version()) {
                build();
                update();
            }
            // The news that the unit woke up can come after this screen is back.
            greet();
            Voice.tick(MainActivity.this);
            showPosition();
            java.io.File chosen = Videos.takeAsked();
            if (chosen != null) watch(chosen);
            if (StickFiles.takeWanted()) askForStick();
            // Nobody touches the screen during a film, which isn't idle time.
            if (video.showing()) idle.touched();
            if (Guide.takeBegan() && page != DRIVE && !bt.inCall()) {
                video.close();
                idle.touched();
                welcome.hide();
                MainActivity.this.open(DRIVE);
            }
            if (page == CALLS) calls.tick();
            if (page == SONGS) songs.tick();
            if (page == DRIVE) drive.tick();
            if (page == HOME) home.tick();
            if (page == APPS) apps.tick();
            if (page == MAP) map.tick();
            showNight();
            idle.tick();
            if (page == SETUP && linkNote != null) showLink();
            if (page == SETUP && mapSettings != null) mapSettings.tick();
            showBars();
            clock.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        UsbLog.begin(this);
        if (Starts.failing(this)) {
            startActivity(new Intent(this, RescueActivity.class));
            finish();
            return;
        }
        Starts.began();
        clock.postDelayed(new Runnable() {
            @Override
            public void run() { Starts.fine(getApplicationContext()); }
        }, Starts.SOON_MS);
        Words.load(this);
        bt = BtLink.get();
        prefs = getSharedPreferences("look", MODE_PRIVATE);
        library = SongLibrary.get(this);
        player = SongPlayer.get(this);
        Widget.follow(this);
        if (!PhoneGps.on()) PhoneGps.stop(this);
        CarServer.get(this).begin();
        LinkService.follow(this);
        if (state != null) page = state.getInt("page", MUSIC);
        else if (asHome(getIntent())) page = HOME;
        if (News.fresh(this)) {
            pageBeforeNews = page == NEWS ? HOME : page;
            page = NEWS;
        }
        build();
    }

    private static boolean asHome(Intent i) { return i != null && (i.hasCategory(Intent.CATEGORY_HOME) || i.getBooleanExtra("home", false)); }

    /** The unit's Home button, when this app is the home screen. */
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (!asHome(i)) return;
        idle.touched();
        if (!bt.inCall()) open(HOME);
    }

    private final Apps.Listener appsRead = new Apps.Listener() {
        @Override
        public void onApps() {
            if (page == HOME) home.update();
            else if (page == APPS) apps.update();
        }
    };

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putInt("page", page);
    }

    /** Whether this screen is in front now. */
    static boolean seen;

    @Override
    protected void onStart() {
        super.onStart();
        seen = true;
        bt = BtLink.get();
        bt.add(this);
        if (!bt.demo()) CallService.follow(this);
        CallService.screenChanged(true);
        ScreenWatch.begin();
        MusicBar.back(this);
        AutoStart.watch(this);
        library.add(this);
        player.add(this);
        library.load();
        player.restore(library.songs());
        Apps.load(this, appsRead);
        bt.start();
        wantsSound = page == MUSIC || page == DRIVE || page == HOME;
        if (!checkedThisRun && !bt.demo()) {
            checkedThisRun = true;
            checkUpdate(false);
        }
        // The home screen may have been chosen in Android's settings meanwhile.
        if (page == SETUP) showPage();
        update();
        clock.post(tick);
        greet();
    }

    /** Once after each start of the car, but never over a call or directions. */
    private void greet() {
        if (!WelcomeScreen.due() || bt.inCall() || Guide.now() != null) return;
        startUp();
    }

    private StartScreen start;

    /** The animation, then the welcome screen, and the voice with them. */
    private void startUp() {
        endStart();
        // The person's own sound goes with the animation, a voice waits for the greeting.
        final boolean own = StartSound.chosen(this);
        if (own) Voice.welcome(this);
        start = StartScreen.play(this, screen, new StartScreen.Listener() {
            @Override
            public void greets() { if (!own) Voice.welcome(MainActivity.this); }

            @Override
            public void over() {
                start = null;
                idle.touched();
                if (WelcomeScreen.on(MainActivity.this)) welcome.show();
                showBars();
            }
        });
        if (start == null) {
            if (WelcomeScreen.on(this)) welcome.show();
            if (!own) Voice.welcome(this);
        }
        showBars();
    }

    private void endStart() {
        if (start != null) start.hide();
        start = null;
    }

    @Override
    protected void onStop() {
        seen = false;
        clock.removeCallbacks(tick);
        idle.hide();
        endStart();
        Voice.stop();
        welcome.hide();
        video.close();
        saveSetup();
        bt.stopSearch();
        bt.remove(this);
        library.remove(this);
        player.remove(this);
        CallService.screenChanged(false);
        ScreenWatch.end();
        if (!isChangingConfigurations()) {
            MusicBar.left(this);
            Covers.trim(Covers.IN_BACKGROUND);
        }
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
        bt.setDemoFiles(library.songs());
        player.restore(library.songs());
        if (page == SONGS || page == MUSIC || page == DRIVE || page == HOME || page == APPS || page == MAP) update();
    }

    @Override
    public void onPlayerChanged() {
        if (page == SONGS || page == DRIVE || page == HOME || page == APPS) update();
    }

    // ---- Frame ---------------------------------------------------------------------------

    private void build() {
        look = new Look(this);

        root = look.column();
        root.setLayoutDirection(Words.arabic() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        root.setBackground(Theme.backdrop());
        themeShown = Theme.version();
        root.setPadding(look.px(28), look.px(14), look.px(28), look.px(20));

        bar = look.row();
        pills = new TabBar(this, look.accent, look.px(32));
        bar.addView(pills, new LinearLayout.LayoutParams(WRAP, WRAP));
        int[] order = {HOME, MAP, MUSIC, SONGS, CALLS}, signs = {Signs.HOME, Signs.PIN, Signs.NOTE, Signs.SONGS, Signs.PHONE};
        String[] names = {"Home", "Map", "Music", "Songs", "Calls"};
        tabs = new TextView[GUEST + 1];
        for (int n = 0; n < order.length; n++) {
            final int target = order[n];
            TextView t = look.text(Words.of(names[n]), 22, Look.SOFT, true);
            Look.center(t);
            t.setPadding(look.px(17), 0, look.px(19), 0);
            t.setBackground(look.round(0, 32));
            t.setTag(signs[n]);
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { open(target); }
            });
            tabs[target] = t;
            pills.addView(Press.on(t), look.at(WRAP, look.px(60), 0, 0, 4));
        }
        LinearLayout end = look.row();
        end.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        phoneStatus = look.text("", 19, Look.SOFT, false);
        Look.oneLine(phoneStatus);
        phoneStatus.setGravity(Gravity.CENTER_VERTICAL);
        phoneStatus.setPadding(look.px(14), 0, look.px(14), 0);
        phoneStatus.setBackground(look.round(0, 32));
        phoneStatus.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { open(PHONES); }
        });
        end.addView(phoneStatus, new LinearLayout.LayoutParams(WRAP, look.px(60)));
        bar.addView(end, new LinearLayout.LayoutParams(0, look.px(60), 1));
        setup = new IconButton(this);
        setup.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { open(SETUP); }
        });
        bar.addView(setup, look.at(look.px(60), look.px(60), 0, 4, 0));
        root.addView(bar, new LinearLayout.LayoutParams(FILL, WRAP));

        content = new FrameLayout(this);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(FILL, 0, 1);
        p.topMargin = look.px(16);
        root.addView(content, p);
        screen = new FrameLayout(this);
        if (idle != null) idle.hide();
        idle = new IdleScreen(this, screen);
        idle.changed = new Runnable() {
            @Override
            public void run() {
                showBars();
                // A video that failed is named in Setup.
                if (page == SETUP && !idle.showing()) readStick();
            }
        };
        if (video != null) video.close();
        video = new VideoScreen(this, screen, new Runnable() {
            @Override
            public void run() {
                showBars();
                idle.touched();
                // The driving screen reads the speed too.
                if (!video.showing()) Speed.listen(MainActivity.this, page == DRIVE);
            }
        });
        if (welcome != null) welcome.hide();
        welcome = new WelcomeScreen(this, screen, new Runnable() {
            @Override
            public void run() {
                idle.touched();
                showBars();
            }
        });
        screen.addView(root, new FrameLayout.LayoutParams(FILL, FILL));
        // Takes no touches, so everything under it still works.
        dim = new View(this);
        dim.setBackgroundColor(0x80000000);
        screen.addView(dim, new FrameLayout.LayoutParams(FILL, FILL));
        setContentView(screen);
        showNight();
        showPage();
    }

    private void open(int target) {
        pageBeforeCall = -1;
        wantsSound = target == MUSIC || target == DRIVE || target == HOME;
        if (target == DRIVE) pageBeforeDrive = page;
        if (target == VIDEOS && page != VIDEOS) pageBeforeVideos = page;
        go(target);
    }

    /** Does what a shortcut on the home page or in the launcher stands for. */
    void shortcut(String id) {
        if (id.equals(Apps.DO + "drive")) {
            open(DRIVE);
        } else if (id.equals(Apps.DO + "keypad")) {
            open(CALLS);
        } else if (id.equals(Apps.DO + "map")) {
            open(MAP);
        } else if (id.equals(Apps.DO + Places.HOME) || id.equals(Apps.DO + Places.WORK)) {
            Places.Place p = Places.saved(this, id.substring(Apps.DO.length()));
            if (p == null) {
                open(MAP);
                tell("Set your home and work on the Map page first.");
            } else if (!Places.go(this, p)) {
                tell(Places.problem(this));
            }
        } else if (id.equals(Apps.DO + "night")) {
            boolean on = dim.getVisibility() == View.VISIBLE;
            prefs.edit().putInt("night", on ? 0 : 2).apply();
            showNight();
        } else if (id.equals(Apps.DO + "video")) {
            idle.showNow(new Runnable() {
                @Override
                public void run() { tell("Put MP4 files in the folder Bluetooth+/Videos on the USB stick."); }
            });
        } else if (id.equals(Apps.DO + "watch")) {
            open(VIDEOS);
        } else if (id.equals(Apps.DO + "store")) {
            openStore();
        } else if (id.equals(Apps.DO + "guest")) {
            openGuest();
        } else if (id.equals(Apps.DO + "wifi")) {
            startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS));
        } else {
            List<SongLibrary.Song> list = library.songs();
            boolean mix = !id.startsWith(Apps.LIST);
            if (id.equals(Apps.DO + "favorites")) list = library.favorites();
            for (SongLibrary.Playlist p : library.playlists()) if (id.equals(Apps.LIST + p.name)) list = p.songs;
            if (list.isEmpty()) {
                tell(library.songs().isEmpty() ? "No songs found. Is the USB stick in?" : "No favorites yet. Tap a star on the Songs page.");
                return;
            }
            if (mix) player.setShuffle(true);
            player.play(list, mix ? new java.util.Random().nextInt(list.size()) : 0);
        }
    }

    private void tell(String words) { Toast.makeText(this, Words.of(words), Toast.LENGTH_LONG).show(); }

    private int pageBeforeDrive = MUSIC;

    private final View.OnClickListener openDrive = new View.OnClickListener() {
        @Override
        public void onClick(View v) { open(DRIVE); }
    };

    @Override
    public void onBackPressed() {
        if (video.showing()) video.close();
        else if (page == DRIVE) go(pageBeforeDrive);
        else if (page == VIDEOS) go(pageBeforeVideos);
        else if (page == NEWS) go(pageBeforeNews);
        else if (page == PRESETS) leaveStore();
        else if (page == GUEST) leaveGuest();
        else if (page == APPS) go(HOME);
        else if (page == PHONES) backToSetup();
        else if (!Apps.isHome(this)) super.onBackPressed();
        // There is nothing behind a home screen.
        else go(HOME);
    }

    /** Hides the unit's own bars on the driving screen and during a video. */
    private void showBars() {
        getWindow().getDecorView().setSystemUiVisibility(page != DRIVE && !idle.showing() && !welcome.showing() && !video.showing() ? 0 : View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    /** The touch that closes the video doesn't also press what is under it. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        boolean forVideo = idle.finger(e);
        if (e.getActionMasked() == MotionEvent.ACTION_DOWN) swallow = forVideo;
        else swallow |= forVideo;
        if (forVideo && !idle.showing()) showBars();
        return swallow || super.dispatchTouchEvent(e);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        // The keys on the steering wheel change the song or the volume and leave the video on.
        if (down && e.getKeyCode() == KeyEvent.KEYCODE_BACK && welcome.showing()) {
            welcome.hide();
            swallowKey = true;
        }
        if (down && (!e.isSystem() || e.getKeyCode() == KeyEvent.KEYCODE_BACK) && idle.touched()) {
            swallowKey = true;
            showBars();
        }
        if (swallowKey) {
            swallowKey = down;
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** Dims the app at night: 0 is never, 1 is from 6 PM to 6 AM, 2 is always. */
    private void showNight() {
        int mode = prefs.getInt("night", 0), hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        dim.setVisibility(mode == 2 || mode == 1 && (hour >= 18 || hour < 6) ? View.VISIBLE : View.GONE);
    }

    private void go(int target) {
        if (target == page) return;
        if (page == PHONES) bt.stopSearch();
        page = target;
        showPage();
        update();
        arrive();
    }

    private void showPage() {
        View chosen = null;
        for (int i = 0; i < tabs.length; i++) {
            if (tabs[i] == null) continue;
            boolean on = i == page || i == HOME && page == APPS || i == SONGS && page == VIDEOS || i == guestTab() && page == GUEST;
            tabs[i].setTextColor(on ? Look.ON_ACCENT : Look.SOFT);
            look.sign(tabs[i], (Integer) tabs[i].getTag(), 25);
            if (on) chosen = tabs[i];
            tabs[i].setSelected(on);
        }
        pills.choose(chosen);
        boolean inSetup = page == SETUP || page == PHONES || page == NEWS || page == PRESETS || page == GUEST && pageBeforeGuest == SETUP;
        setup.set(Signs.SLIDERS, Words.of("Setup"), inSetup ? look.accent : 0x24FFFFFF, inSetup ? Look.ON_ACCENT : Look.TEXT);
        setup.setSelected(inSetup);
        Theme.clear(root, page == HOME || page == DRIVE);
        mapSettings = null;
        content.removeAllViews();
        phonesShown = null;
        // The other pages take their color from the cover on them.
        if (page != MUSIC && page != DRIVE && page != HOME && page != SONGS) Backdrop.show(root, Look.BACKGROUND);
        bar.setVisibility(page == DRIVE || page == APPS ? View.GONE : View.VISIBLE);
        showBars();
        ((LinearLayout.LayoutParams) content.getLayoutParams()).topMargin = look.px(page == DRIVE ? 2 : page == APPS ? 0 : 16);
        if (page == DRIVE) {
            drive = new DrivePage(look, root, new View.OnClickListener() {
                @Override
                public void onClick(View v) { go(pageBeforeDrive); }
            });
        }
        if (page == HOME) {
            home = new HomePage(look, root, openDrive, new View.OnClickListener() {
                @Override
                public void onClick(View v) { MainActivity.this.open(APPS); }
            }, new View.OnClickListener() {
                @Override
                public void onClick(View v) { MainActivity.this.open(CALLS); }
            }, moreClocks);
        }
        if (page == APPS) {
            apps = new AppsPage(look, new View.OnClickListener() {
                @Override
                public void onClick(View v) { go(HOME); }
            }, openDrive);
        }
        if (page == MAP) map = new MapPage(look);
        calls = new CallsPage(look, bt);
        songs = new SongsPage(look, root, openDrive, new View.OnClickListener() {
            @Override
            public void onClick(View v) { MainActivity.this.open(VIDEOS); }
        });
        View v = page == MUSIC ? musicPage() : page == SONGS ? songs.view() : page == PHONES ? phonesPage()
                : page == CALLS ? calls.view() : page == DRIVE ? drive.view() : page == HOME ? home.view() : page == APPS ? apps.view()
                : page == MAP ? map.view() : page == VIDEOS ? videosPage() : page == NEWS ? newsPage() : page == PRESETS ? presetsPage() : page == GUEST ? guestPage() : setupPage();
        content.addView(v, new FrameLayout.LayoutParams(FILL, FILL));
    }

    private int pageBeforeGuest = HOME;

    private void openGuest() {
        if (page == GUEST) return;
        pageBeforeGuest = page == SETUP || page == VIDEOS ? page : HOME;
        go(GUEST);
    }

    private void leaveGuest() {
        if (pageBeforeGuest == SETUP) backToSetup();
        else go(pageBeforeGuest);
    }

    private int guestTab() { return pageBeforeGuest == VIDEOS ? SONGS : pageBeforeGuest; }

    private View guestPage() {
        return new GuestPage(look, new View.OnClickListener() {
            @Override
            public void onClick(View v) { leaveGuest(); }
        }).view();
    }

    private int pageBeforeStore = SETUP;

    private void openStore() {
        if (page == PRESETS) return;
        if (Presets.working == null) Presets.said = "";
        pageBeforeStore = page == SETUP ? SETUP : HOME;
        go(PRESETS);
    }

    private void leaveStore() {
        if (pageBeforeStore == SETUP) backToSetup();
        else go(pageBeforeStore);
    }

    private final Runnable moreClocks = new Runnable() {
        @Override
        public void run() {
            PresetsPage.showClocks();
            openStore();
        }
    };

    private void backToSetup() {
        setupAgain = true;
        go(SETUP);
    }

    private int pageBeforeVideos = SONGS;

    private View presetsPage() {
        return new PresetsPage(look, new View.OnClickListener() {
            @Override
            public void onClick(View v) { leaveStore(); }
        }, appsRead).view();
    }

    private View newsPage() {
        return new NewsPage(look, new View.OnClickListener() {
            @Override
            public void onClick(View v) { go(pageBeforeNews); }
        }).view();
    }

    private View videosPage() {
        return new VideosPage(look, new View.OnClickListener() {
            @Override
            public void onClick(View v) { go(pageBeforeVideos); }
        }, new View.OnClickListener() {
            @Override
            public void onClick(View v) { openGuest(); }
        }, new VideosPage.Player() {
            @Override
            public void play(java.io.File f) { watch(f); }
        }).view();
    }

    private void watch(java.io.File f) {
        idle.touched();
        welcome.hide();
        video.open(f);
    }

    /** A new page rises a little as it appears. */
    private void arrive() {
        final View v = content.getChildAt(0);
        final int from = look.px(18);
        Motion.run(content, 200, new Motion.Step() {
            @Override
            public void at(float t) {
                v.setAlpha(0.2f + 0.8f * t);
                v.setTranslationY(from * (1 - t));
            }
        });
    }

    private CallerPhoto caller;
    private FrameLayout screen;

    /** The picture of whoever calls, over everything else. */
    private void showCaller() {
        if (caller != null && caller.getParent() == screen && caller.fits(bt)) return;
        if (caller != null) screen.removeView(caller);
        caller = CallerPhoto.of(this, bt);
        // Under the shade of the night mode, which comes last.
        if (caller != null) screen.addView(caller, screen.getChildCount() - 1, new FrameLayout.LayoutParams(FILL, FILL));
    }

    private void update() {
        if (bt.inCall()) endStart();
        if (bt.takeCallFailed()) Toast.makeText(this, Words.of("The call didn't go through. Try again."), Toast.LENGTH_LONG).show();
        welcome.update();
        showCaller();
        if (bt.inCall() != callSeen) {
            callSeen = bt.inCall();
            if (callSeen && idle.touched()) showBars();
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
            // A song from the folder keeps playing until play is pressed here. The Home page
            // doesn't take the speakers from the radio either.
            if (!player.playing() && (page != HOME || bt.source() <= 0)) bt.useBluetoothSound();
        } else if (!bt.connected() && (page == MUSIC || page == DRIVE || page == HOME)) {
            // For a phone that connects later, so its song shows at once.
            wantsSound = true;
        }
        AutoStart.remember(this);
        NowPlaying.remember(this);
        String name = bt.phoneName();
        String status = bt.connected() ? (name == null ? Words.of("Phone connected") : name)
                : bt.connecting() != null ? Words.of("Connecting…") : bt.open() ? Words.of("No phone") : "";
        if (bt.demo()) status = Words.of("Demo: ") + status;
        String battery = CarServer.get(this).battery();
        if (battery != null && bt.connected()) status += "   " + battery;
        Look.say(phoneStatus, status);
        phoneStatus.setTextColor(bt.connected() ? Look.TEXT : Look.SOFT);
        if (bt.connected() != statusSign || phoneStatus.getCompoundDrawablePadding() == 0) {
            statusSign = bt.connected();
            phoneStatus.setCompoundDrawablesRelativeWithIntrinsicBounds(
                    SignIcon.alone(Signs.DEVICE, statusSign ? look.accent : Look.SOFT, look.px(24)), null, null, null);
            phoneStatus.setCompoundDrawablePadding(look.px(8));
        }
        if (page == MUSIC) updateMusic();
        else if (page == SONGS) songs.update();
        else if (page == PHONES) updatePhones();
        else if (page == CALLS) calls.update();
        else if (page == DRIVE) drive.update();
        else if (page == HOME) home.update();
        else if (page == APPS) apps.update();
        else if (page == MAP) map.update();
        else if (page == SETUP) updateSetup();
    }

    // ---- Music ---------------------------------------------------------------------------

    private static final int ART = 430;

    private View musicPage() {
        LinearLayout page = look.row();
        art = new ArtView(this);
        art.tint(root);
        art.setOnClickListener(openDrive);
        art.setContentDescription(Words.of("Driving screen"));
        cover = new CoverSlot(this, art, look.px(ART), look.accent);
        FrameLayout frame = new FrameLayout(this);
        frame.addView(art, new FrameLayout.LayoutParams(FILL, FILL));
        IconButton words = new IconButton(this).signPart(0.5f);
        lyrics = new LyricsBox(look, frame, true, words);
        page.addView(frame, look.at(look.px(ART), look.px(ART), 0, 0, 40));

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
        t.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        progress = new ProgressLine(this, 0x40FFFFFF, look.accent, look.px(8));
        t.addView(progress, new LinearLayout.LayoutParams(FILL, look.px(28)));
        LinearLayout numbers = look.row();
        elapsed = look.text("", 18, Look.SOFT, false);
        total = look.text("", 18, Look.SOFT, false);
        Look.end(total);
        numbers.addView(elapsed, new LinearLayout.LayoutParams(0, WRAP, 1));
        numbers.addView(total, new LinearLayout.LayoutParams(0, WRAP, 1));
        t.addView(numbers, look.wide(0));
        times = t;
        side.addView(t, look.wide(14));

        LinearLayout keys = look.row();
        keys.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        previous = new IconButton(this);
        previous.set(IconButton.PREVIOUS, Words.of("Previous song"), 0x24FFFFFF, Look.TEXT);
        play = new IconButton(this);
        next = new IconButton(this);
        next.set(IconButton.NEXT, Words.of("Next song"), 0x24FFFFFF, Look.TEXT);
        star = new IconButton(this).signPart(0.5f);
        LinearLayout middle = look.row();
        middle.setGravity(Gravity.CENTER);
        middle.addView(previous, look.at(look.px(92), look.px(92), 0, 0, 14));
        middle.addView(play, look.at(look.px(116), look.px(116), 0, 0, 14));
        middle.addView(next, look.at(look.px(92), look.px(92), 0, 0, 0));
        keys.addView(star, look.at(look.px(68), look.px(68), 0, 0, 0));
        keys.addView(middle, new LinearLayout.LayoutParams(0, WRAP, 1));
        keys.addView(words, look.at(look.px(68), look.px(68), 0, 0, 0));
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
        Swipe.on(art, previous, next);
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
            heading = Words.of("Starting Bluetooth…");
            line = "";
        } else if (!bt.open()) {
            heading = noModule() ? Words.of("This unit's Bluetooth isn't supported yet") : Words.of("Can't reach this unit's Bluetooth");
            line = noModule() ? Words.of("Songs, videos and maps still work.") : Words.of("The original Bluetooth app still works.");
        } else if (!bt.connected()) {
            heading = Words.of("No phone connected");
            line = Words.of("Connect one to play music.");
        } else {
            heading = song ? bt.title() : Words.of("Ready to play");
            line = song ? bt.artist() : Words.of("Press play to start your music.");
        }
        Look.say(title, heading);
        Look.put(artist, line);
        Look.put(album, song ? bt.album() : null);
        cover.show(song ? bt.title() : null, bt.artist(), null);
        final SongLibrary.Song file = song ? library.match(bt.title(), bt.artist()) : null;
        // Only songs that are on the stick too can be favorites.
        star.setVisibility(file == null ? View.INVISIBLE : View.VISIBLE);
        if (file != null) {
            final boolean favorite = library.isFavorite(file);
            star.set(favorite ? Signs.STAR : Signs.STAR_EMPTY, Words.of(favorite ? "Remove from favorites: " : "Add to favorites: ") + file.title,
                    0, favorite ? look.accent : Look.SOFT);
            star.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { library.setFavorite(file, !favorite); }
            });
        }
        lyrics.follow(file, song ? bt.title() : null, bt.artist());

        boolean keys = bt.connected();
        ((View) star.getParent()).setVisibility(keys ? View.VISIBLE : View.GONE);
        play.set(bt.playing() ? IconButton.PAUSE : IconButton.PLAY,
                bt.playing() ? Words.of("Pause") : Words.of("Play"), look.accent, Look.ON_ACCENT);
        if (bt.demo() && keys && library.songs().isEmpty()) {
            musicAction.setVisibility(View.VISIBLE);
            musicAction.setText(Words.of("Play my own songs"));
            musicAction.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { MainActivity.this.open(SONGS); }
            });
        } else if (keys || bt.opening()) {
            musicAction.setVisibility(View.GONE);
        } else {
            musicAction.setVisibility(View.VISIBLE);
            musicAction.setText(bt.open() ? Words.of(bt.nwd() ? "Open original app" : "Choose a phone") : noModule() ? Words.of("Start demo") : Words.of("Open original app"));
            musicAction.setOnClickListener(bt.open() && !bt.nwd() ? new View.OnClickListener() {
                @Override
                public void onClick(View v) { MainActivity.this.open(PHONES); }
            } : noModule() ? new View.OnClickListener() {
                @Override
                public void onClick(View v) { switchDemo(); }
            } : openFactoryApp);
        }
        showPosition();
    }

    /** True on a phone or a simulator, where only the demo can run. */
    private boolean noModule() { return !bt.demo() && !TopwayChannel.present() && !NwdChannel.present(); }

    private void showPosition() {
        if (page != MUSIC || times == null) return;
        long at = bt.positionMs(), length = bt.lengthMs();
        boolean known = bt.connected() && bt.title() != null && at >= 0 && length > 0;
        times.setVisibility(known ? View.VISIBLE : View.GONE);
        if (!known) return;
        progress.setSeeker(CarServer.get(this).seeker());
        progress.setPart((float) at / length);
        Look.say(elapsed, clockText(at));
        Look.say(total, clockText(length));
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
        left.setPadding(look.px(22), look.px(18), look.px(22), look.px(8));
        left.setBackground(look.card(20));
        LinearLayout head = look.row();
        IconButton back = new IconButton(this, Signs.BACK, Words.of("Back"), 0x24FFFFFF, Look.TEXT).signPart(0.46f);
        back.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { backToSetup(); }
        });
        head.addView(back, look.at(look.px(56), look.px(56), 0, 0, 14));
        head.addView(look.text(Words.of("Your phones"), 26, Look.TEXT, true));
        left.addView(head, look.wide(0));
        phonesNotice = look.text("", 20, look.accent, false);
        left.addView(phonesNotice, look.wide(8));
        pairedList = look.column();
        left.addView(look.scroll(pairedList), look.fillBelow(12));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, FILL, 1);
        l.setMarginEnd(look.px(18));
        page.addView(left, l);

        LinearLayout right = look.column();
        right.setPadding(look.px(22), look.px(18), look.px(22), look.px(8));
        right.setBackground(look.card(20));
        right.addView(look.text(Words.of("Add a phone"), 26, Look.TEXT, true), look.wide(0));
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
        right.addView(searchButton, look.at(FILL, look.px(72), 16, 0, 0));
        foundList = look.column();
        right.addView(look.scroll(foundList), look.fillBelow(12));
        page.addView(right, new LinearLayout.LayoutParams(0, FILL, 1));
        return page;
    }

    private void updatePhones() {
        Look.put(phonesNotice, bt.open() ? bt.notice() : null);
        boolean search = bt.open() && !bt.nwd();
        searchButton.setEnabled(search);
        searchButton.setAlpha(search ? 1f : 0.35f);
        searchButton.setText(bt.searching() ? Words.of("Stop searching") : Words.of("Search for phones"));
        searchHint.setText(!bt.open() ? Words.of("Bluetooth control isn't available. See Setup.")
                : bt.nwd() ? Words.of("On this unit, connect your phone in the original Bluetooth app.")
                : bt.unitName() == null ? Words.of("Open Bluetooth settings on your phone first.")
                : Words.of("Open Bluetooth settings on your phone. This unit is called \"") + bt.unitName() + "\".");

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
        if (known.isEmpty() && bt.open()) pairedList.addView(look.text(Words.of("No phones saved on this unit yet."), 20, Look.SOFT, false), look.wide(4));
        foundList.removeAllViews();
        for (BtLink.Phone p : found) foundList.addView(phoneRow(p, true), look.wide(10));
        if (found.isEmpty() && bt.searching()) foundList.addView(look.text(Words.of("Searching…"), 20, Look.SOFT, false), look.wide(4));
    }

    private View phoneRow(final BtLink.Phone p, boolean isNew) {
        final boolean on = bt.isConnected(p);
        boolean busy = bt.connecting() != null && bt.connecting().address.equals(p.address);
        LinearLayout r = look.row();
        r.setPaddingRelative(look.px(12), look.px(8), look.px(10), look.px(8));
        r.setBackground(look.round(0x1FFFFFFF, 16));
        Avatar face = new Avatar(this);
        face.showSign(Signs.DEVICE, on ? look.accent & 0xFFFFFF | 0x66000000 : Look.RAISED);
        r.addView(face, look.at(look.px(52), look.px(52), 0, 0, 14));
        LinearLayout words = look.column();
        words.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = look.text(p.label(), 24, Look.TEXT, false);
        Look.oneLine(name);
        words.addView(name, look.wide(0));
        if (on) words.addView(look.text(Words.of("Connected"), 18, look.accent, false), look.wide(0));
        r.addView(words, new LinearLayout.LayoutParams(0, look.px(64), 1));
        TextView act = look.button(busy ? Words.of("Connecting…") : on ? Words.of("Disconnect") : isNew ? Words.of("Pair") : Words.of("Connect"), false);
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

    private boolean setupAgain;

    private View setupPage() {
        Sections parts = new Sections(look, setupAgain);
        setupAgain = false;
        LinearLayout page = parts.add("Look", Signs.COVER);

        TextView open = look.button(Words.of("Open store"), true);
        open.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { openStore(); }
        });
        page.addView(look.setting(Words.of("Grim-Store"), note("Looks, clocks, wallpapers, icons, videos, start sounds and apps."), open), look.wide(0));

        LinearLayout themes = look.row();
        readStick();
        for (final Theme t : StickFacts.last == null ? Theme.own() : StickFacts.last.themes) {
            boolean on = t.name.equals(Theme.now(this).name);
            TextView b = look.text(Words.of(t.name), 20, t.accent, true);
            Look.center(b);
            b.setPadding(look.px(26), 0, look.px(26), 0);
            // Each button wears its own theme.
            GradientDrawable d = new GradientDrawable();
            d.setColor(t.background);
            d.setCornerRadius(look.px(32));
            d.setStroke(look.px(on ? 4 : 2), on ? t.accent : t.raised);
            b.setBackground(d);
            b.setSelected(on);
            b.setContentDescription(Words.of("Theme: ") + Words.of(t.name));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    t.choose(MainActivity.this);
                    rebuildSetup();
                }
            });
            themes.addView(b, look.at(WRAP, look.px(64), 0, 0, 12));
        }
        LinearLayout themeRow = look.row();
        themeRow.addView(look.text(Words.of("Theme"), 24, Look.TEXT, true), look.at(look.px(120), WRAP, 0, 0, 0));
        HorizontalScrollView slide = new HorizontalScrollView(this);
        slide.setHorizontalScrollBarEnabled(false);
        slide.addView(themes);
        themeRow.addView(slide, new LinearLayout.LayoutParams(0, WRAP, 1));
        page.addView(themeRow, look.wide(12));

        LinearLayout colorRow = look.row(), top = look.row();
        colorRow.addView(look.text(Words.of("Color"), 24, Look.TEXT, true), look.at(look.px(120), WRAP, 0, 0, 0));
        HorizontalScrollView colors = new HorizontalScrollView(this);
        colors.setHorizontalScrollBarEnabled(false);
        colors.addView(top);
        colorRow.addView(colors, new LinearLayout.LayoutParams(0, WRAP, 1));
        for (int i = Look.THEME_ACCENT; i < Look.ACCENTS.length; i++) {
            final int choice = i;
            boolean on = i == Look.accentChoice(this);
            int color = i < 0 ? Theme.now(this).accent : Look.ACCENTS[i];
            TextView b = look.text(Words.of(i < 0 ? "From theme" : Look.ACCENT_NAMES[i]), 20, on ? Look.ON_ACCENT : color, true);
            Look.center(b);
            b.setPadding(look.px(26), 0, look.px(26), 0);
            b.setBackground(look.round(on ? look.accent : Look.RAISED, 32));
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    prefs.edit().putInt("accent", choice).apply();
                    rebuildSetup();
                }
            });
            top.addView(b, look.at(WRAP, look.px(64), 0, 0, 12));
        }
        page.addView(colorRow, look.wide(12));

        final String[] nights = {"Never", "6 PM to 6 AM", "Always"};
        final TextView night = action(Words.of(nights[prefs.getInt("night", 0)]), null);
        night.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int mode = (prefs.getInt("night", 0) + 1) % 3;
                prefs.edit().putInt("night", mode).apply();
                night.setText(Words.of(nights[mode]));
                showNight();
            }
        });
        page.addView(look.setting(Words.of("Night mode"), null, night), look.wide(12));
        if (Theme.hasWallpaper(this)) {
            page.addView(look.setting(Words.of("Wallpaper"), note("A picture from your phone or Grim-Store."), action(Words.of("Remove"), new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Theme.removeWallpaper(MainActivity.this);
                    rebuildSetup();
                }
            })), look.wide(12));
        }
        page.addView(look.setting(Words.of("Clock style"), note("You can also tap the clock on the Home page."),
                action(Words.of("Choose"), new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        ClockFace.choose(MainActivity.this, look, new Runnable() {
                            @Override
                            public void run() { say("Saved. It shows on the Home page."); }
                        }, moreClocks);
                    }
                })), look.wide(12));
        page.addView(look.setting(Words.of("Home page panels"), note("Hide the background behind contacts or the music player."),
                action(Words.of("Choose"), new View.OnClickListener() {
                    @Override
                    public void onClick(View v) { choosePanels(); }
                })), look.wide(12));
        final Toggle motion = new Toggle(this, look.accent);
        motion.show(Motion.on(this), Words.of("Smooth movement"));
        motion.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Motion.turn(MainActivity.this, !Motion.on(MainActivity.this));
                motion.show(Motion.on(MainActivity.this), Words.of("Smooth movement"));
            }
        });
        page.addView(look.setting(Words.of("Smooth movement"), note("Turn this off if the unit feels slow."), motion), look.wide(12));
        addIdleVideo(page);

        addStart(parts.add("Start", Signs.START));

        page = parts.add("Driving", Signs.WHEEL);
        addDriving(page);
        mapSettings = new MapSettings(look, page);

        page = parts.add("Music", Signs.NOTE);
        final TextView coversNote = look.text("", 20, Look.SOFT, false);
        final Toggle online = new Toggle(this, look.accent);
        final Runnable showOnline = new Runnable() {
            @Override
            public void run() {
                boolean on = Covers.online(MainActivity.this);
                String last = Covers.state();
                online.show(on, on ? Words.of("Turn off online covers") : Words.of("Turn on online covers"));
                coversNote.setText(on ? Words.of("On. Song and artist names go to Apple's music search when your files have no cover.")
                        + (last == null ? "" : "\n" + Words.of("Last search: ") + Words.of(last))
                        : Words.of("Off. Covers come only from the folder on the Songs page."));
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
        page.addView(look.setting(Words.of("Online covers"), coversNote, online), look.wide(0));
        TextView covers = look.text(SongCache.state(this, library.folder()), 22, Look.SOFT, false);
        covers.setGravity(android.view.Gravity.CENTER_VERTICAL);
        page.addView(look.setting(Words.of("Saved covers"), note("Song names and covers are kept, so that they don't have to be read at every start."), covers), look.wide(14));
        final TextView seekNote = look.text(BtSeek.state(this), 20, Look.SOFT, false);
        page.addView(look.setting(Words.of("Move Bluetooth songs"), seekNote, action(Words.of("Try"), new View.OnClickListener() {
            @Override
            public void onClick(final View v) {
                v.setEnabled(false);
                BtSeek.test(getApplicationContext(), new BtSeek.Teller() {
                    @Override
                    public void tell(String words, boolean over) {
                        seekNote.setText(words);
                        if (over) v.setEnabled(true);
                    }
                });
            }
        })), look.wide(14));

        page = parts.add("Phone link", Signs.DEVICE);
        addPhoneLink(page);


        page = parts.add("Bluetooth", Signs.PHONE);
        phonesLine = look.text("", 20, Look.SOFT, false);
        View.OnClickListener toPhones = new View.OnClickListener() {
            @Override
            public void onClick(View v) { MainActivity.this.open(PHONES); }
        };
        LinearLayout phones = look.setting(Words.of("Phones"), phonesLine, action(Words.of("Choose"), toPhones));
        phones.setContentDescription(Words.of("Phones"));
        phones.setOnClickListener(toPhones);
        page.addView(phones, look.wide(0));
        LinearLayout names = look.row();
        unitName = look.text("", 24, Look.TEXT, false);
        Look.oneLine(unitName);
        names.addView(unitName, new LinearLayout.LayoutParams(0, WRAP, 1));
        names.addView(action(Words.of("Change name"), new View.OnClickListener() {
            @Override
            public void onClick(View v) { edit(false); }
        }), look.at(WRAP, look.px(60), 0, 12, 0));
        page.addView(names, look.wide(12));
        names = look.row();
        unitPin = look.text("", 24, Look.TEXT, false);
        names.addView(unitPin, new LinearLayout.LayoutParams(0, WRAP, 1));
        names.addView(action(Words.of("Change PIN"), new View.OnClickListener() {
            @Override
            public void onClick(View v) { edit(true); }
        }), look.at(WRAP, look.px(60), 0, 12, 0));
        page.addView(names, look.wide(12));
        putBack = look.button("", true);
        putBack.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (bt.unitName() == null) bt.setUnitName(prefs.getString("name", "CAR"));
                if (bt.pin() == null) bt.setPin(prefs.getString("pin", "0000"));
            }
        });
        page.addView(putBack, look.at(WRAP, look.px(64), 12, 0, 0));

        originalButton = action("", new View.OnClickListener() {
            @Override
            public void onClick(View v) { askToTurnOriginal(); }
        });
        page.addView(originalButton, look.at(WRAP, look.px(64), 14, 0, 0));
        originalNote = look.text("", 20, look.accent, false);
        Look.put(originalNote, null);
        page.addView(originalNote, look.wide(10));

        page = parts.add("App", Signs.GRID);
        LinearLayout app = look.row();
        appVersion = look.text("", 24, Look.TEXT, true);
        app.addView(appVersion, new LinearLayout.LayoutParams(0, WRAP, 1));
        updateButton = action("", new View.OnClickListener() {
            @Override
            public void onClick(View v) { onUpdateButton(); }
        });
        app.addView(updateButton, look.at(WRAP, look.px(60), 0, 0, 0));
        page.addView(app, look.wide(0));
        updateNote = look.text("", 20, look.accent, false);
        page.addView(updateNote, look.wide(8));
        page.addView(look.setting(Words.of("What's New"), note("Every version, what to try, and buttons to say what works."), action(Words.of("Open"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pageBeforeNews = SETUP;
                go(NEWS);
            }
        })), look.wide(14));
        goBackNote = note("");
        goBack = action(Words.of("Go back"), new View.OnClickListener() {
            @Override
            public void onClick(View v) { askGoBack(); }
        });
        page.addView(look.setting(Words.of("Version before"), goBackNote, goBack), look.wide(14));
        TextView language = action(Words.arabic() ? "English" : "\u0627\u0644\u0639\u0631\u0628\u064a\u0629", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Words.setArabic(MainActivity.this, !Words.arabic());
                updateNoteText = "";
                rebuildSetup();
                Widget.follow(MainActivity.this);
            }
        });
        page.addView(look.setting(Words.of("Language"), null, language), look.wide(14));
        addBackup(page);
        addCleaner(page);

        page = parts.add("Help", Signs.HELP);
        LinearLayout check = look.row();
        page.addView(look.text(Words.of("Bluetooth check"), 24, Look.TEXT, true), look.wide(0));
        check.addView(action(Words.of("Check again"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                bt.start();
                checkAccess();
            }
        }), look.at(WRAP, look.px(64), 0, 0, 12));
        check.addView(action(bt.demo() ? Words.of("Stop demo") : Words.of("Demo"), new View.OnClickListener() {
            @Override
            public void onClick(View v) { switchDemo(); }
        }), look.at(WRAP, look.px(64), 0, 0, 12));
        check.addView(action(Words.of("Open original app"), openFactoryApp), look.at(WRAP, look.px(64), 0, 0, 0));
        page.addView(check, look.wide(10));

        final TextView barNote = note("Use this when the original app's call bar stays on the screen after a call. It doesn't end calls.");
        page.addView(look.setting(Words.of("Stuck call bar"), barNote, action(Words.of("Remove bar"), new View.OnClickListener() {
            @Override
            public void onClick(final View v) {
                v.setEnabled(false);
                bt.clearCallBar(new BtLink.BarTeller() {
                    @Override
                    public void tell(String words, boolean over) {
                        barNote.setText(words);
                        if (over) v.setEnabled(true);
                    }
                });
            }
        })), look.wide(14));

        final TextView reportNote = note("For a unit that isn't fully supported: copies its Bluetooth apps and a list of its parts. No names, numbers or PIN.");
        page.addView(look.setting(Words.of("Unit report"), reportNote, action(Words.of("Save to USB"), new View.OnClickListener() {
            @Override
            public void onClick(View v) { saveReport(v, reportNote); }
        })), look.wide(14));

        addAirTest(page);

        checkState = look.text("", 20, Look.TEXT, false);
        checkState.setLineSpacing(0, 1.2f);
        page.addView(checkState, look.wide(12));
        LinearLayout tests = look.row();
        recordButton = action("", new View.OnClickListener() {
            @Override
            public void onClick(View v) { bt.setRecording(!bt.recording()); }
        });
        tests.addView(recordButton, look.at(WRAP, look.px(64), 0, 0, 12));
        if (bt.demo()) {
            tests.addView(action(Words.of("Demo a call"), new View.OnClickListener() {
                @Override
                public void onClick(View v) { bt.dial(DemoChannel.INCOMING); }
            }), look.at(WRAP, look.px(64), 0, 0, 0));
        }
        page.addView(tests, look.wide(14));
        callsNote = look.text(Words.of("Recording. Have someone call you, answer, then hang up."), 20, look.accent, false);
        page.addView(callsNote, look.wide(10));
        checkReplies = look.text("", 18, Look.SOFT, false);
        checkReplies.setLineSpacing(0, 1.2f);
        page.addView(checkReplies, look.wide(12));
        checkAccess();
        return parts.view();
    }

    /** What the cleaner said last, and whether it is at work. */
    private String cleanerSaid;
    private boolean cleaning;
    private TextView cleanerNote;

    private void addCleaner(LinearLayout page) {
        cleanerNote = look.text(cleanerSaid != null ? cleanerSaid : cleanerHint(), 20, Look.SOFT, false);
        page.addView(look.setting(Words.of("Cleaner"), cleanerNote), look.wide(14));
        LinearLayout buttons = look.row();
        buttons.addView(action(Words.of("Bluetooth+ only"), new View.OnClickListener() {
            @Override
            public void onClick(View v) { lookForWaste(false); }
        }), look.at(WRAP, look.px(60), 0, 0, 12));
        buttons.addView(action(Words.of("Full unit"), new View.OnClickListener() {
            @Override
            public void onClick(View v) { lookForWaste(true); }
        }), look.at(WRAP, look.px(60), 0, 0, 12));
        buttons.addView(action(Words.of("Android's storage page"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                try {
                    startActivity(new Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS));
                } catch (RuntimeException notHere) {
                    sayCleaner(Words.of("This unit doesn't have that page."));
                }
            }
        }), look.at(WRAP, look.px(60), 0, 0, 0));
        page.addView(buttons, look.wide(8));
    }

    private static String cleanerHint() {
        return Words.of("Removes temporary files and frees memory. Your settings, songs, videos and saved covers stay.");
    }

    private void sayCleaner(String words) {
        cleanerSaid = words;
        if (cleanerNote != null) cleanerNote.setText(words);
    }

    private static String size(long bytes) {
        return bytes < 1 << 20 ? (bytes + 1023) / 1024 + " KB" : bytes < 1L << 30 ? (bytes >> 20) + " MB"
                : String.format(java.util.Locale.US, "%.1f GB", bytes / (float) (1 << 30));
    }

    /** Looks first, then asks: nothing is removed before a yes. */
    private void lookForWaste(final boolean whole) {
        if (cleaning) return;
        cleaning = true;
        sayCleaner(Words.of("Looking…"));
        final android.content.Context app = getApplicationContext();
        new Thread("cleaner") {
            @Override
            public void run() {
                Cleaner.Found f = null;
                try {
                    f = Cleaner.look(app, whole);
                } catch (RuntimeException e) {
                    UsbLog.add("cleaner: couldn't look, " + e.getClass().getSimpleName());
                }
                final Cleaner.Found found = f;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        cleaning = false;
                        if (isFinishing()) return;
                        if (found == null) sayCleaner(Words.of("The cleaner couldn't finish."));
                        else askToClean(found);
                    }
                });
            }
        }.start();
    }

    private void askToClean(final Cleaner.Found f) {
        sayCleaner(cleanerHint());
        String what = "• " + Words.of(f.whole ? "Temporary files: " : "Temporary files of Bluetooth+: ") + size(f.bytes);
        if (f.whole) {
            if (f.others > 0) what += "\n• " + Words.of("Temporary files inside other apps: up to ") + size(f.others);
            what += "\n• " + Words.of("Apps in the background are closed. An app that plays music or guides you should go on.");
        }
        what += "\n\n" + Words.of("Settings, songs, videos and sign-ins stay.");
        new AlertDialog.Builder(this).setTitle(Words.of(f.whole ? "Clean the full unit?" : "Clean Bluetooth+?")).setMessage(what)
                .setNegativeButton(Words.of("Cancel"), null)
                .setPositiveButton(Words.of("Clean now"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) { clean(f); }
                }).show();
    }

    private void clean(final Cleaner.Found f) {
        if (cleaning) return;
        cleaning = true;
        sayCleaner(Words.of("Cleaning…"));
        final android.content.Context app = getApplicationContext();
        new Thread("cleaner") {
            @Override
            public void run() {
                String said;
                try {
                    Cleaner.Result r = Cleaner.clean(app, f);
                    said = Words.of("Done. Storage freed: ") + size(r.freed) + "\n" + Words.of("Free memory: ") + size(r.memoryAfter)
                            + Words.of(", before: ") + size(r.memoryBefore);
                } catch (RuntimeException e) {
                    UsbLog.add("cleaner: FAILED, " + e.getClass().getSimpleName());
                    said = Words.of("The cleaner couldn't finish.");
                }
                final String result = said;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        cleaning = false;
                        sayCleaner(result);
                    }
                });
            }
        }.start();
    }

    private void saveReport(final View button, final TextView note) {
        final java.io.File stick = UsbLog.stick();
        if (stick == null) {
            note.setText(Words.of("Plug in a USB stick first."));
            return;
        }
        button.setEnabled(false);
        note.setText(Words.of("Saving… Leave the USB stick in."));
        final android.content.Context app = getApplicationContext();
        new Thread("unit-report") {
            @Override
            public void run() {
                String said;
                try {
                    int apps = UnitReport.save(app, stick);
                    said = Words.of("Saved. Apps copied: ") + apps + "\n" + new java.io.File(stick, UnitReport.FOLDER).getPath();
                } catch (Exception e) {
                    UsbLog.add("unit report FAILED: " + e.getClass().getSimpleName());
                    said = Words.of("Couldn't save the report: ") + e.getMessage();
                }
                final String result = said;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        button.setEnabled(true);
                        note.setText(result);
                    }
                });
            }
        }.start();
    }

    /** Setup shows what it knew about the stick, and follows when that is different now. */
    private void readStick() {
        StickFacts.read(this, new Runnable() {
            @Override
            public void run() { if (page == SETUP && !isFinishing() && !idle.showing()) rebuildSetup(); }
        });
    }

    private void rebuildSetup() {
        setupAgain = true;
        build();
        update();
    }

    private TextView note(String words) { return look.text(Words.of(words), 20, Look.SOFT, false); }

    /** What happens on the road: the floating controls, the speed and the trip. */
    private void addDriving(LinearLayout page) {
        final String[] bars = {"Off", "Over maps", "Over every app"};
        final TextView bar = action(Words.of(bars[MusicBar.mode(this)]), null);
        bar.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int mode = (MusicBar.mode(MainActivity.this) + 1) % bars.length;
                MusicBar.setMode(MainActivity.this, mode);
                bar.setText(Words.of(bars[mode]));
            }
        });
        page.addView(look.setting(Words.of("Floating music controls"),
                note("Play and skip while a map is open. Drag them where you like."), bar), look.wide(0));

        final TextView speed = action(Words.of(Speed.miles(this) ? "mph" : "km/h"), null);
        speed.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Speed.setMiles(MainActivity.this, !Speed.miles(MainActivity.this));
                speed.setText(Words.of(Speed.miles(MainActivity.this) ? "mph" : "km/h"));
            }
        });
        page.addView(look.setting(Words.of("Speed"),
                note("Shows on the driving screen, from your iPhone's or this unit's GPS. It can differ from the car's own."), speed), look.wide(14));

        final String trips = Words.of("Trip report");
        final Toggle counts = new Toggle(this, look.accent);
        counts.show(Trip.on(this), trips);
        counts.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Trip.turn(MainActivity.this, !Trip.on(MainActivity.this));
                counts.show(Trip.on(MainActivity.this), trips);
            }
        });
        Trip.Sums driven = Trip.current(this) != null ? Trip.current(this) : Trip.previous(this);
        TextView tripNote = note("Distance, driving time and speed, from GPS. Only the sums are kept, not where you went.");
        if (driven != null) tripNote.append("\n" + Words.of(Trip.current(this) != null ? "This trip" : "Last trip") + ": " + Trip.line(this, driven));
        page.addView(look.setting(trips, tripNote, counts), look.wide(14));
    }

    /** What happens when the car starts. */
    private void addStart(LinearLayout page) {
        for (int i = 0; i < 2; i++) {
            final boolean app = i == 0;
            final String name = Words.of(app ? "Open with the car" : "Continue my music");
            final Toggle t = new Toggle(this, look.accent);
            t.show(app ? AutoStart.opensApp(this) : AutoStart.continuesMusic(this), name);
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean on = !(app ? AutoStart.opensApp(MainActivity.this) : AutoStart.continuesMusic(MainActivity.this));
                    AutoStart.set(MainActivity.this, app, on);
                    t.show(on, name);
                }
            });
            page.addView(look.setting(name, note(app ? "Bluetooth+ opens by itself when the unit starts."
                    : "Plays your last music when the car starts, from the phone or the stick. The radio is left alone."), t), look.wide(app ? 0 : 14));
        }

        final String greeting = Words.of("Welcome screen");
        final Toggle greets = new Toggle(this, look.accent);
        greets.show(WelcomeScreen.on(this), greeting);
        greets.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                WelcomeScreen.turn(MainActivity.this, !WelcomeScreen.on(MainActivity.this));
                greets.show(WelcomeScreen.on(MainActivity.this), greeting);
            }
        });
        page.addView(look.setting(greeting, note("Greets you when the car starts, if Bluetooth+ opens with it."),
                action(Words.of("Your name"), new View.OnClickListener() {
                    @Override
                    public void onClick(View v) { askName(); }
                }), action(Words.of("Try it"), new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        welcome.show();
                        showBars();
                    }
                }), greets), look.wide(14));
        addStartShow(page);

        final boolean offered = Apps.homeOffered(this);
        Toggle home = new Toggle(this, look.accent);
        home.show(offered, offered ? Words.of("Stop being the home screen") : Words.of("Become the home screen"));
        home.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Apps.offerHome(MainActivity.this, !offered);
                if (!offered) Apps.chooseHome(MainActivity.this);
                rebuildSetup();
            }
        });
        TextView homeNote = note(!offered ? "Shows the Home page when the unit starts and when you press Home. You can go back at any time."
                : Apps.isHome(this) ? "Bluetooth+ is the home screen. Turn off brings the old one back."
                : "Almost done: tap Choose and pick Bluetooth+. If asked, tap Always.");
        if (offered) {
            page.addView(look.setting(Words.of("Home screen"), homeNote, action(Words.of("Choose"), new View.OnClickListener() {
                @Override
                public void onClick(View v) { Apps.chooseHome(MainActivity.this); }
            }), home), look.wide(14));
        } else {
            page.addView(look.setting(Words.of("Home screen"), homeNote, home), look.wide(14));
        }
    }

    private void addAirTest(LinearLayout page) {
        final TextView airNote = note("Tells whether this unit hears your car's A/C. It only listens and sends nothing to the car. Park first, with the engine on.");
        page.addView(look.setting(Words.of("A/C test"), airNote, action(Words.of("Start test"), new View.OnClickListener() {
            @Override
            public void onClick(final View v) {
                if (AirTest.testing()) return;
                v.setEnabled(false);
                AirTest.start(new AirTest.Teller() {
                    @Override
                    public void tell(String words, boolean over) {
                        airNote.setText(words);
                        if (over) v.setEnabled(true);
                    }
                });
            }
        })), look.wide(14));
    }

    /** Covers and songs from the Grim app on the iPhone. */
    private void addPhoneLink(LinearLayout page) {
        linkNote = look.text("", 20, Look.SOFT, false);
        final CarServer link = CarServer.get(this);
        linkForget = action(Words.of("Forget phones"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                link.forgetPhones();
                showLink();
            }
        });
        linkSwitch = new Toggle(this, look.accent);
        linkSwitch.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                link.setOn(!link.on());
                showLink();
            }
        });
        page.addView(look.setting(Words.of("Your phone"), linkNote, linkForget, linkSwitch), look.wide(0));
        final Toggle keep = new Toggle(this, look.accent);
        keep.show(CarServer.keeps(this), Words.of("Keep the link alive"));
        keep.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                link.setKeeps(!CarServer.keeps(MainActivity.this));
                keep.show(CarServer.keeps(MainActivity.this), Words.of("Keep the link alive"));
            }
        });
        page.addView(look.setting(Words.of("Keep the link alive"), note("Experimental. Works behind other apps, and looks for your phone again by itself."), keep), look.wide(14));
        page.addView(look.setting(Words.of("Guest mode"), note("A guest scans a code and sends a YouTube link. You decide what plays."), action(Words.of("Open"), new View.OnClickListener() {
            @Override
            public void onClick(View v) { openGuest(); }
        })), look.wide(14));
        final TextView player = action(Players.name(this, Players.chosen(this)), null);
        player.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Players.ask(MainActivity.this, new Runnable() {
                    @Override
                    public void run() { player.setText(Players.name(MainActivity.this, Players.chosen(MainActivity.this))); }
                });
            }
        });
        page.addView(look.setting(Words.of("Play videos in"), note("The app for guests' videos and searches."), player), look.wide(14));
        boolean locked = StickFiles.locked(this) != null;
        View allow = action(Words.of("Allow"), new View.OnClickListener() {
            @Override
            public void onClick(View v) { askForStick(); }
        });
        allow.setVisibility(locked ? View.VISIBLE : View.GONE);
        page.addView(look.setting(Words.of("Files on the USB stick"), note(locked
                ? "Grim can look at the files. To let it change or delete them, allow it once for this stick."
                : "Grim can look at the files, change them and delete them."), allow), look.wide(14));
        showLink();
    }

    /** Android's own question, because this app may only write to a folder of its own. */
    private void askForStick() {
        java.io.File drive = StickFiles.locked(this);
        if (drive != null && !StickFiles.ask(this, drive)) say("This unit can't allow changes on the USB stick.");
    }

    @Override
    protected void onActivityResult(int request, int result, Intent answer) {
        super.onActivityResult(request, result, answer);
        if (request != StickFiles.ASK || result != RESULT_CANCELED && StickFiles.allowed(this, answer)) {
            if (request == StickFiles.ASK && page == SETUP) go(SETUP);
            return;
        }
        say("Changes on the USB stick aren't allowed yet. If a list opens, pick the whole stick.");
    }

    private void say(String words) { android.widget.Toast.makeText(this, Words.of(words), android.widget.Toast.LENGTH_LONG).show(); }

    private void showLink() {
        CarServer link = CarServer.get(this);
        boolean on = link.on();
        linkSwitch.show(on, Words.of(on ? "Turn off the phone link" : "Turn on the phone link"));
        linkForget.setVisibility(link.phones() > 0 ? View.VISIBLE : View.GONE);
        String code = link.code();
        linkNote.setText(!on ? Words.of("Off. Connects Grim on an iPhone or Bluetooth+ Remote on Android, over your phone's hotspot or the same Wi-Fi.")
                : link.problem() != null ? Words.of("Can't start: ") + link.problem()
                : link.address() == null ? Words.of("On. Now connect this unit to your phone's hotspot.")
                : Words.of("Code for your phone: ") + code.substring(0, 3) + " " + code.substring(3) + "\n" + Words.of("Address: ") + link.address()
                + (link.phones() > 0 ? "\n" + Words.of("Paired phones: ") + link.phones() : "")
                + (link.received() > 0 ? "    " + Words.of("Songs received: ") + link.received() : ""));
    }

    private void addIdleVideo(LinearLayout page) {
        final StickFacts stick = StickFacts.last;
        final int videos = stick == null ? 0 : stick.videos.size();
        TextView words = note(stick == null ? "Looking at the USB stick…" : videos == 0 ? "Put MP4 files in the folder Bluetooth+/Videos on the USB stick."
                : "Plays the stick's videos, without sound, when the screen isn't touched. For when you're parked.");
        if (videos > 0) words.append(" (" + videos + ")");
        page.addView(look.setting(Words.of("Idle video"), words, idleButton(IdleScreen.WAIT, IdleScreen.MINUTES)), look.wide(12));
        if (videos == 0) return;
        if (stick.videoProblem != null) page.addView(look.text(stick.videoProblem, 20, Look.TEXT, false), look.wide(8));
        LinearLayout first = look.row(), second = look.row(), third = look.row();
        first.addView(idleButton(IdleScreen.SWITCH, IdleScreen.SECONDS), look.at(WRAP, look.px(60), 0, 0, 12));
        first.addView(idleButton(IdleScreen.ORDER, IdleScreen.ORDERS), look.at(WRAP, look.px(60), 0, 0, 0));
        second.addView(idleButton(IdleScreen.PICTURE, IdleScreen.PICTURES), look.at(WRAP, look.px(60), 0, 0, 12));
        third.addView(idleButton(IdleScreen.WORDS, IdleScreen.WORDINGS), look.at(WRAP, look.px(60), 0, 0, 12));
        final TextView pick = action(pickText(), null);
        pick.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { chooseVideos(pick); }
        });
        second.addView(pick, look.at(WRAP, look.px(60), 0, 0, 0));
        page.addView(first, look.wide(12));
        page.addView(second, look.wide(12));
        third.addView(action(Words.of("Show now"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                idle.showNow(null);
            }
        }), look.at(WRAP, look.px(60), 0, 0, 0));
        page.addView(third, look.wide(12));
        page.addView(look.text(Words.of("During a video, swipe for the next one and tap to close it."), 20, Look.SOFT, false), look.wide(8));
    }

    /** A button that goes through the values of one of the idle video's settings. */
    private TextView idleButton(final String which, final int[] values) {
        final TextView t = action(idleText(which), null);
        t.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                IdleScreen.change(MainActivity.this, which, values);
                t.setText(idleText(which));
            }
        });
        return t;
    }

    private String idleText(String which) {
        int n = IdleScreen.setting(this, which);
        if (which.equals(IdleScreen.WAIT)) return n == 0 ? Words.of("Off") : Words.of("After ") + n + Words.of(n == 1 ? " minute" : " minutes");
        if (which.equals(IdleScreen.SWITCH)) {
            return Words.of("Next video: ") + (n == 0 ? Words.of("when it ends")
                    : Words.of("after ") + (n < 60 ? n + Words.of(" seconds") : n / 60 + Words.of(n == 60 ? " minute" : " minutes")));
        }
        if (which.equals(IdleScreen.ORDER)) return Words.of("Order: ") + Words.of(n == 0 ? "by name" : "random");
        if (which.equals(IdleScreen.PICTURE)) return Words.of("Picture: ") + Words.of(n == 0 ? "fills the screen" : "all of it");
        return Words.of("Show: ") + Words.of(n == 0 ? "clock and song" : n == 1 ? "clock" : "only the video");
    }

    private String pickText() {
        return Words.of("Videos: ") + IdleScreen.chosen(this, StickFacts.last.videos).size() + " / " + StickFacts.last.videos.size();
    }

    private void chooseVideos(final TextView button) {
        List<java.io.File> all = StickFacts.last.videos;
        final java.util.Set<String> out = IdleScreen.leftOut(this);
        final String[] names = new String[all.size()];
        boolean[] on = new boolean[names.length];
        for (int i = 0; i < names.length; i++) {
            names[i] = all.get(i).getName();
            on[i] = !out.contains(names[i]);
        }
        new AlertDialog.Builder(this).setTitle(Words.of("Videos to play"))
                .setMultiChoiceItems(names, on, new android.content.DialogInterface.OnMultiChoiceClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int i, boolean checked) {
                        if (checked) out.remove(names[i]);
                        else out.add(names[i]);
                    }
                })
                .setPositiveButton(Words.of("Done"), new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        IdleScreen.leaveOut(MainActivity.this, out);
                        button.setText(pickText());
                    }
                }).show();
    }

    private TextView action(String words, View.OnClickListener l) {
        TextView t = look.button(words, false);
        t.setOnClickListener(l);
        return t;
    }

    private void choosePanels() {
        final boolean[] hidden = new boolean[HomePage.PARTS.length];
        String[] names = new String[hidden.length];
        for (int i = 0; i < hidden.length; i++) {
            hidden[i] = HomePage.clear(this, i);
            names[i] = Words.of(HomePage.PART_NAMES[i]);
        }
        new AlertDialog.Builder(this).setTitle(Words.of("Hide the background of"))
                .setMultiChoiceItems(names, hidden, new DialogInterface.OnMultiChoiceClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int i, boolean checked) {
                        hidden[i] = checked;
                        HomePage.setClear(MainActivity.this, hidden);
                    }
                })
                .setPositiveButton(Words.of("Done"), null).show();
    }

    /** The animation and the voice that go with the welcome screen. */
    private void addStartShow(LinearLayout page) {
        final TextView style = action(Words.of(StartScreen.NAMES[StartScreen.style(this)]), null);
        style.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int s = (StartScreen.style(MainActivity.this) + 1) % StartScreen.NAMES.length;
                StartScreen.setStyle(MainActivity.this, s);
                style.setText(Words.of(StartScreen.NAMES[s]));
            }
        });
        page.addView(look.setting(Words.of("Start animation"), note("Plays before the welcome screen. Play shows the whole start."),
                action(Words.of("Play"), new View.OnClickListener() {
                    @Override
                    public void onClick(View v) { startUp(); }
                }), style), look.wide(14));
        final String name = Words.of("Spoken welcome");
        final Toggle speaks = new Toggle(this, look.accent);
        speaks.show(Voice.on(this), name);
        speaks.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Voice.turn(MainActivity.this, !Voice.on(MainActivity.this));
                speaks.show(Voice.on(MainActivity.this), name);
            }
        });
        page.addView(look.setting(name, note(StartSound.chosen(this) ? "Your own start sound plays instead." : Voice.ready(this) ? "Says hello, the weather and your next appointment. Everyone in the car hears it."
                : "Your iPhone makes the voice. It comes by itself when Grim is connected."), speaks), look.wide(14));
        addStartSound(page);
    }

    /** The person's own sound in place of the voice. */
    private void addStartSound(LinearLayout page) {
        String is = StartSound.name(this);
        TextView note = note("Your own sound instead of the voice, up to 15 seconds. Choose one here or send it from Grim.");
        if (is != null) note.setText(is.isEmpty() ? Words.of("From your iPhone") : is);
        TextView choose = action(Words.of("Choose"), new View.OnClickListener() {
            @Override
            public void onClick(View v) { chooseStartSound(); }
        });
        if (is == null) {
            page.addView(look.setting(Words.of("Start sound"), note, choose), look.wide(14));
            return;
        }
        TextView listen = action(Words.of("Play"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // The second tap ends it.
                if (Voice.ownPlaying()) Voice.stop();
                else if (!bt.inCall()) Voice.playOwn(MainActivity.this);
            }
        });
        page.addView(look.setting(Words.of("Start sound"), note, listen, choose, action(Words.of("Remove"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Voice.stop();
                StartSound.remove(MainActivity.this);
                rebuildSetup();
            }
        })), look.wide(14));
    }

    /** The sounds in their own folder on the stick first, then every song. */
    private void chooseStartSound() {
        new Thread("start-sounds") {
            @Override
            public void run() {
                final List<java.io.File> found = Stick.files(MainActivity.this, StartSound.FOLDER, ".mp3", ".m4a", ".aac", ".wav", ".flac", ".ogg");
                clock.post(new Runnable() {
                    @Override
                    public void run() { if (!isFinishing()) chooseStartSound(found); }
                });
            }
        }.start();
    }

    private void chooseStartSound(final List<java.io.File> files) {
        java.util.List<String> names = new java.util.ArrayList<String>();
        for (java.io.File f : files) names.add(new SongLibrary.Song(f).title);
        for (SongLibrary.Song s : library.songs()) {
            if (files.contains(s.file)) continue;
            files.add(s.file);
            names.add(s.artist == null ? s.title : s.title + " · " + s.artist);
        }
        if (files.isEmpty()) {
            say("Put a sound in Bluetooth+ > Start sounds on the USB stick, or send one from Grim.");
            return;
        }
        new AlertDialog.Builder(this).setTitle(Words.of("Start sound"))
                .setItems(names.toArray(new String[0]), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int i) { keepStartSound(files.get(i)); }
                })
                .setNegativeButton(Words.of("Cancel"), null).show();
    }

    private void keepStartSound(final java.io.File f) {
        final android.content.Context app = getApplicationContext();
        new Thread("start sound") {
            @Override
            public void run() {
                boolean done = false;
                try {
                    StartSound.keep(app, f);
                    done = true;
                } catch (java.io.IOException e) {
                    UsbLog.add("start sound not saved: " + e.getClass().getSimpleName());
                }
                final boolean ok = done;
                clock.post(new Runnable() {
                    @Override
                    public void run() {
                        if (isFinishing()) return;
                        if (ok) {
                            AutoStart.watch(app);
                            Voice.playOwn(app);
                        } else {
                            say("This sound couldn't be used.");
                        }
                        if (page == SETUP) rebuildSetup();
                    }
                });
            }
        }.start();
    }

    // ---- The setup on the USB stick --------------------------------------------------------

    private void addBackup(LinearLayout page) {
        final StickFacts stick = StickFacts.last;
        final boolean in = stick != null && stick.stickIn;
        final long savedAt = stick == null ? 0 : stick.savedAt;
        String state = stick == null ? Words.of("Looking at the USB stick…") : !in ? Words.of("Put a USB stick in to save your setup on it.")
                : savedAt == 0 ? Words.of("Keeps looks, buttons, favorites, places and switches. Anyone with the stick can read them.")
                : Words.of("Last saved: ") + new java.text.SimpleDateFormat("d MMMM, H:mm", Words.arabic() ? new java.util.Locale("ar") : java.util.Locale.ENGLISH)
                        .format(new java.util.Date(savedAt)) + (Backup.automatic(this) ? ". " + Words.of("Changes are saved by themselves.") : "");
        TextView save = action(Words.of("Save now"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                v.setEnabled(false);
                onStick(true);
            }
        });
        TextView back = action(Words.of("Bring back"), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                // One tap after a reset. A setup in use is only replaced after a question.
                if (!Backup.automatic(MainActivity.this)) {
                    onStick(false);
                    return;
                }
                new AlertDialog.Builder(MainActivity.this).setTitle(Words.of("Bring back the saved setup?"))
                        .setMessage(Words.of("It replaces the setup you have now."))
                        .setNegativeButton(Words.of("Cancel"), null)
                        .setPositiveButton(Words.of("Bring back"), new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface d, int which) { onStick(false); }
                        }).show();
            }
        });
        save.setVisibility(in ? View.VISIBLE : View.GONE);
        back.setVisibility(savedAt != 0 ? View.VISIBLE : View.GONE);
        page.addView(look.setting(Words.of("Setup on the USB stick"), look.text(state, 20, Look.SOFT, false), back, save), look.wide(14));
    }

    private void onStick(final boolean save) {
        final android.content.Context app = getApplicationContext();
        new Thread("setup") {
            @Override
            public void run() {
                boolean done = false;
                try {
                    if (save) Backup.save(app);
                    else Backup.restore(app);
                    done = true;
                } catch (Exception e) {
                    UsbLog.add("setup " + (save ? "not saved: " : "not brought back: ") + e.getClass().getSimpleName());
                }
                final boolean ok = done;
                clock.post(new Runnable() {
                    @Override
                    public void run() { stickDone(save, ok); }
                });
            }
        }.start();
    }

    private void stickDone(boolean save, boolean ok) {
        if (save || !ok) {
            say(save ? ok ? "Your setup is on the stick." : "The setup couldn't be saved on this stick." : "The saved setup couldn't be read. Nothing changed.");
            if (page == SETUP && !isFinishing()) rebuildSetup();
            return;
        }
        // Many parts read their settings only when the app starts.
        restarting = true;
        startActivity(android.content.Intent.makeRestartActivityTask(getComponentName()));
        Runtime.getRuntime().exit(0);
    }

    private boolean restarting;

    /** In the background, and only when something changed. */
    private void saveSetup() {
        if (restarting || !Backup.automatic(this)) return;
        final android.content.Context app = getApplicationContext();
        new Thread("setup") {
            @Override
            public void run() { Backup.keepUpToDate(app); }
        }.start();
    }

    private void askName() {
        final EditText field = new EditText(this);
        field.setText(WelcomeScreen.name(this));
        field.setSelection(field.length());
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_WORDS);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(24)});
        new AlertDialog.Builder(this).setTitle(Words.of("Your name")).setView(field)
                .setNegativeButton(Words.of("Cancel"), null)
                .setPositiveButton(Words.of("Save"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        WelcomeScreen.setName(MainActivity.this, field.getText().toString().trim());
                    }
                }).show();
    }

    private void edit(final boolean pin) {
        final EditText field = new EditText(this);
        String now = pin ? bt.pin() : bt.unitName();
        field.setText(now == null ? "" : now);
        field.setSelection(field.length());
        field.setInputType(pin ? InputType.TYPE_CLASS_NUMBER : InputType.TYPE_CLASS_TEXT);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(pin ? 4 : 20)});
        new AlertDialog.Builder(this).setTitle(pin ? Words.of("PIN (4 digits)") : Words.of("Name that phones see"))
                .setView(field)
                .setNegativeButton(Words.of("Cancel"), null)
                .setPositiveButton(Words.of("Save"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        String s = field.getText().toString().trim();
                        if (pin ? s.length() != 4 : s.isEmpty()) {
                            Toast.makeText(MainActivity.this, pin ? Words.of("The PIN needs 4 digits. Nothing changed.")
                                    : Words.of("The name can't be empty. Nothing changed."), Toast.LENGTH_LONG).show();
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
            Look.put(originalNote, Words.of("Not available: the unit's Bluetooth sound may go through the original app."));
            return;
        }
        if (!Boolean.TRUE.equals(shellReady)) {
            Look.put(originalNote, Words.of("The unit doesn't take this command yet. In Developer options, turn on USB debugging ")
                    + Words.of("and any option for debugging over Wi-Fi or network. Then tap Check again."));
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(on ? Words.of("Turn the original app back on?") : Words.of("Turn the original app off?"))
                .setMessage(on ? Words.of("It takes over again after a restart.")
                        : Words.of("After a restart, Bluetooth+ handles calls and music alone. You can turn the original back on here.\n\n")
                        + Words.of("If Android asks to allow USB debugging, check \"Always allow\" and tap Allow."))
                .setNegativeButton(Words.of("Cancel"), null)
                .setPositiveButton(on ? Words.of("Turn on") : Words.of("Turn off"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) { turnOriginal(on); }
                }).show();
    }

    private void turnOriginal(final boolean on) {
        turning = true;
        Look.put(originalNote, Words.of("Working. If Android asks, tap Allow."));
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
                                ? Words.of("Done. Restart the unit now, so that the change takes effect.")
                                : Words.of("That didn't work (") + problem + Words.of("). Nothing changed."));
                        updateSetup();
                    }
                });
            }
        }).start();
    }

    private void switchDemo() {
        bt.remove(this);
        bt = BtLink.setDemo(!bt.demo());
        bt.setDemoFiles(library.songs());
        Widget.follow(this);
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
                        else if (loud && error != null) updateNoteText = Words.of("Couldn't check for updates: ") + error + ".";
                        else if (loud) updateNoteText = Words.of("You have the latest version.");
                        UsbLog.add("update check: " + (release != null ? "v" + release.versionName + " available"
                                : error != null ? "failed: " + error : "up to date"));
                        // The hotspot often comes some time after the start.
                        if (error != null && !loud && checksLeft-- > 0) clock.postDelayed(checkAgain, CHECK_AGAIN_MS);
                        if (page == SETUP) updateSetup();
                    }
                });
                if (error == null) getReady();
            }
        }).start();
    }

    /** Blocking. Once there is internet: the list of versions, and the version before this one. */
    private void getReady() {
        final android.content.Context app = getApplicationContext();
        try {
            int more = News.fetch(app);
            if (more > 0) UsbLog.add("what's new: " + more + " more versions");
        } catch (Exception e) {
            UsbLog.add("what's new failed: " + e.getMessage());
        }
        String version;
        try {
            version = GoBack.prepare(app);
        } catch (Exception e) {
            UsbLog.add("go back failed: " + e.getMessage());
            version = GoBack.ready(app);
        }
        final String found = version;
        clock.post(new Runnable() {
            @Override
            public void run() {
                backTo = found;
                if (page == SETUP) updateSetup();
            }
        });
    }

    private void askGoBack() {
        if (backTo == null) return;
        new AlertDialog.Builder(this).setTitle(Words.of("Go back to ") + backTo + "?")
                .setMessage(Words.of("Your settings stay. To return to this version, wait for the next update."))
                .setPositiveButton(Words.of("Go back"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int which) {
                        try {
                            GoBack.install(getApplicationContext());
                            updateNoteText = Words.of("Follow Android's installer to finish. If it asks, allow installs from Bluetooth+.");
                            UsbLog.add("go back: installer opened for " + backTo);
                        } catch (RuntimeException noInstaller) {
                            updateNoteText = Words.of("This unit has no installer that Bluetooth+ can open.");
                            UsbLog.add("go back: installer refused, " + noInstaller.getClass().getSimpleName());
                        }
                        if (page == SETUP) updateSetup();
                    }
                }).setNegativeButton(Words.of("Cancel"), null).show();
    }

    private void downloadAndInstall() {
        final Updater.Release r = available;
        if (r == null || downloading) return;
        downloading = true;
        updateNoteText = Words.of("Downloading version ") + r.versionName + "…";
        updateSetup();
        new Thread(new Runnable() {
            @Override
            public void run() {
                String problem = null;
                java.io.File apk = null;
                try {
                    apk = Updater.download(getApplicationContext(), r, Updater.APK_NAME, new Updater.Progress() {
                        @Override
                        public void downloaded(final int percent) {
                            clock.post(new Runnable() {
                                @Override
                                public void run() {
                                    if (!downloading) return;
                                    updateNoteText = percent < 0 ? Words.of("Downloading version ") + r.versionName + "…"
                                            : Words.of("Downloading version ") + r.versionName + "… " + percent + "%";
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
                            updateNoteText = Words.of("Couldn't download the update: ") + error + ".";
                            UsbLog.add("update download failed: " + error);
                        } else {
                            try {
                                Updater.install(getApplicationContext(), file);
                                updateNoteText = Words.of("Follow Android's installer to finish. If it asks, allow installs from Bluetooth+.");
                                UsbLog.add("update download: v" + r.versionName + " ok, installer opened");
                            } catch (RuntimeException noInstaller) {
                                updateNoteText = Words.of("This unit has no installer that Bluetooth+ can open.");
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
        phonesLine.setText(phoneStatus.getText());
        boolean busy = checkingUpdate || downloading;
        updateButton.setEnabled(!busy && !bt.demo());
        updateButton.setText(downloading ? Words.of("Downloading…")
                : available != null ? Words.of("Install ") + available.versionName
                : checkingUpdate ? Words.of("Checking…") : Words.of("Check for updates"));
        if (updateNoteText.isEmpty() && available != null) {
            updateNoteText = Words.of("Version ") + available.versionName + Words.of(" is ready to install.")
                    + (available.notes.isEmpty() ? "" : " " + available.notes);
        }
        Look.put(updateNote, bt.demo() ? null : updateNoteText);
        goBack.setEnabled(backTo != null);
        goBackNote.setText(backTo == null ? Words.of("Kept on this unit after the next check for updates, if there is one.")
                : backTo + Words.of(" is kept on this unit. Going back keeps your settings."));
        // Remembered, so that they can be put back if the unit ever loses them again.
        if (!bt.demo() && bt.unitName() != null) prefs.edit().putString("name", bt.unitName()).apply();
        if (!bt.demo() && bt.pin() != null) prefs.edit().putString("pin", bt.pin()).apply();
        unitName.setText(Words.of("Name: ") + (bt.unitName() == null ? "none" : bt.unitName()));
        unitPin.setText(Words.of("PIN: ") + (bt.pin() == null ? "none" : bt.pin()));
        Look.put(putBack, bt.lostNameOrPin() ? Words.of("Put the name and PIN back") : null);

        DisplayMetrics m = getResources().getDisplayMetrics();
        String system = TopwayChannel.property("ro.tw.version");
        StringBuilder s = new StringBuilder();
        s.append("Control channel: ").append(TopwayChannel.present() ? "found" : NwdChannel.present() ? "NWD service" : "not on this unit")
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
        originalButton.setText(OriginalApp.off(this) ? Words.of("Turn original app back on") : Words.of("Turn original app off"));
        originalButton.setEnabled(!turning);
        recordButton.setText(bt.recording() ? Words.of("Stop recording") : Words.of("Record a call's codes"));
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
            for (String screen : NwdChannel.SCREENS) if (i == null) i = getPackageManager().getLaunchIntentForPackage(screen);
            try {
                if (i == null) throw new IllegalStateException();
                startActivity(i);
            } catch (Exception e) {
                Toast.makeText(MainActivity.this,
                        Words.of("Couldn't open the original Bluetooth app. Open it from the home screen."),
                        Toast.LENGTH_LONG).show();
            }
        }
    };
}
