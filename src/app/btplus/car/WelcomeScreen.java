package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;

/** A greeting when the car starts: the time, the weather, the next appointment and the last music. */
final class WelcomeScreen {
    private static final long SHOW_MS = 8000, STEP_MS = 200, NEWS_MS = 5000, STARTED_MS = 600000, WOKE_MS = 60000;

    /** One greeting for each start of the unit. */
    private static boolean greeted;
    private static long wokeAt;

    private final Context context;
    private final FrameLayout screen;
    private final Handler clock = new Handler();
    private final Runnable gone;
    private FrameLayout cover;
    private LinearLayout next;
    private TextView time, weather, eventTitle, eventNote, songState, title, artist;
    private TextView go;
    private TextView tripName, trip;
    private ImageView sky;
    private View song;
    private IconButton play;
    private CoverSlot slot;
    private ProgressLine line;
    private long shown, until;
    private int told;

    /** @param gone runs when the greeting closes */
    WelcomeScreen(Context c, FrameLayout screen, Runnable gone) {
        context = c;
        this.screen = screen;
        this.gone = gone;
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("welcome", Context.MODE_PRIVATE); }

    static boolean on(Context c) { return prefs(c).getBoolean("on", true); }

    static void turn(Context c, boolean on) { prefs(c).edit().putBoolean("on", on).apply(); }

    static String name(Context c) { return prefs(c).getString("name", ""); }

    static void setName(Context c, String name) { prefs(c).edit().putString("name", name).apply(); }

    /** The unit only slept while the car was off, and is back. */
    static void woke() { wokeAt = SystemClock.elapsedRealtime(); }

    /** True once after the car started. */
    static boolean due() {
        long now = SystemClock.elapsedRealtime();
        // A greeting long after the start would only be in the way.
        boolean d = wokeAt > 0 && now - wokeAt < WOKE_MS || !greeted && now < STARTED_MS;
        greeted = true;
        wokeAt = 0;
        return d;
    }

    boolean showing() { return cover != null; }

    void show() {
        if (showing()) return;
        Look look = new Look(context);
        cover = new FrameLayout(context);
        cover.setBackground(Theme.backdrop());
        cover.setLayoutDirection(Words.arabic() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        cover.setContentDescription(Words.of("Close the greeting"));
        cover.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Voice.hush();
                hide();
            }
        });

        LinearLayout page = look.column();
        page.setPadding(look.px(48), look.px(26), look.px(48), look.px(22));
        LinearLayout top = look.row();
        top.setGravity(Gravity.TOP);
        LinearLayout hello = look.column();
        String name = name(context);
        if (!name.isEmpty()) hello.addView(look.text(greeting(), 34, Look.SOFT, false), look.wide(0));
        TextView big = look.text(name.isEmpty() ? greeting() : name, name.isEmpty() ? 64 : 84, Look.TEXT, true);
        Look.oneLine(big);
        hello.addView(big, look.wide(0));
        hello.addView(look.text(DrivePage.day(), 24, Look.SOFT, false), look.wide(4));
        top.addView(hello, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        LinearLayout right = look.column();
        right.setGravity(Gravity.END);
        time = look.text("", 92, Look.TEXT, true);
        time.setIncludeFontPadding(false);
        right.addView(time, look.at(Look.WRAP, Look.WRAP, 0, 24, 0));
        LinearLayout outside = look.row();
        sky = new ImageView(context);
        outside.addView(sky, look.at(look.px(56), look.px(56), 0, 0, 12));
        weather = look.text("", 24, Look.TEXT, true);
        outside.addView(weather);
        right.addView(outside, look.at(Look.WRAP, Look.WRAP, 6, 0, 0));
        top.addView(right);
        page.addView(top, look.wide(0));
        page.addView(new View(context), new LinearLayout.LayoutParams(1, 0, 1));
        LinearLayout driven = look.row();
        driven.setBackground(look.card(18));
        driven.setPadding(look.px(26), look.px(8), look.px(26), look.px(8));
        tripName = look.text("", 21, look.accent, true);
        driven.addView(tripName, look.at(Look.WRAP, Look.WRAP, 0, 0, 20));
        trip = look.text("", 21, Look.TEXT, false);
        Look.oneLine(trip);
        driven.addView(trip, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        LinearLayout.LayoutParams d = look.wide(0);
        d.bottomMargin = look.px(14);
        page.addView(driven, d);

        LinearLayout cards = look.row();
        next = look.column();
        next.setBackground(look.card(22));
        next.setPadding(look.px(26), look.px(22), look.px(26), look.px(20));
        next.addView(look.text(Words.of("Next appointment"), 19, look.accent, true), look.wide(0));
        eventTitle = look.text("", 30, Look.TEXT, true);
        Look.oneLine(eventTitle);
        next.addView(eventTitle, look.wide(2));
        eventNote = look.text("", 21, Look.SOFT, false);
        Look.oneLine(eventNote);
        next.addView(eventNote, look.wide(2));
        go = look.sign(look.button(Words.of("Navigate"), true), Signs.PIN, 28);
        next.addView(go, look.at(Look.WRAP, look.px(68), 14, 0, 0));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, look.px(236), 1);
        p.setMarginEnd(look.px(20));
        cards.addView(next, p);

        LinearLayout music = look.row();
        song = music;
        music.setBackground(look.card(22));
        music.setPadding(look.px(20), look.px(20), look.px(24), look.px(20));
        ArtView art = new ArtView(context);
        art.tint(cover);
        slot = new CoverSlot(context, art, look.px(196), look.accent);
        music.addView(art, look.at(look.px(196), look.px(196), 0, 0, 22));
        LinearLayout side = look.column();
        songState = look.text("", 19, look.accent, true);
        side.addView(songState, look.wide(0));
        title = look.text("", 30, Look.TEXT, true);
        Look.oneLine(title);
        side.addView(title, look.wide(2));
        artist = look.text("", 21, Look.SOFT, false);
        Look.oneLine(artist);
        side.addView(artist, look.wide(2));
        play = new IconButton(context);
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Voice.hush();
                NowPlaying.toggle(context);
                hide();
            }
        });
        side.addView(play, look.at(look.px(78), look.px(78), 10, 0, 0));
        music.addView(side, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        cards.addView(music, new LinearLayout.LayoutParams(0, look.px(236), 1));
        page.addView(cards, look.wide(0));
        line = new ProgressLine(context, 0x26FFFFFF, look.accent, look.px(4));
        page.addView(line, look.at(Look.FILL, look.px(16), 14, 0, 0));
        cover.addView(page, new FrameLayout.LayoutParams(Look.FILL, Look.FILL));
        // Under the shade of the night mode, which comes last.
        screen.addView(cover, Math.max(0, screen.getChildCount() - 1), new FrameLayout.LayoutParams(Look.FILL, Look.FILL));

        shown = SystemClock.elapsedRealtime();
        until = shown + SHOW_MS;
        told = Today.version();
        update();
        clock.post(step);
    }

    static String greeting() {
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        return Words.of(hour >= 5 && hour < 12 ? "Good morning" : hour >= 12 && hour < 17 ? "Good afternoon" : "Good evening");
    }

    void update() {
        if (!showing()) return;
        time.setText(DrivePage.clock(context));
        String w = Today.weather(context);
        ((View) sky.getParent()).setVisibility(w == null ? View.GONE : View.VISIBLE);
        if (w != null) {
            weather.setText(w);
            sky.setImageDrawable(new WeatherSign(Today.icon(context)));
        }
        Trip.Sums goesOn = Trip.current(context), driven = goesOn != null ? goesOn : Trip.previous(context);
        ((View) trip.getParent()).setVisibility(driven == null ? View.GONE : View.VISIBLE);
        if (driven != null) {
            tripName.setText(Words.of(goesOn != null ? "This trip" : "Last trip"));
            trip.setText(Trip.line(context, driven));
        }
        final Today.Event e = Today.next(context);
        next.setVisibility(e == null ? View.GONE : View.VISIBLE);
        if (e != null) {
            eventTitle.setText(e.title);
            eventNote.setText(Today.when(context, e) + (e.place.isEmpty() ? "" : Words.arabic() ? "، " + e.place : ", " + e.place));
            go.setVisibility(e.place.isEmpty() ? View.GONE : View.VISIBLE);
            go.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (!Places.go(context, new Places.Place(e.place, e.place))) {
                        Toast.makeText(context, Words.of(Places.problem(context)), Toast.LENGTH_LONG).show();
                    }
                    hide();
                }
            });
        }
        String s = NowPlaying.title(context);
        song.setVisibility(s == null ? View.GONE : View.VISIBLE);
        if (s != null) {
            boolean on = NowPlaying.playing(context);
            songState.setText(Words.of(on ? "Now playing" : "Continue"));
            title.setText(s);
            Look.put(artist, NowPlaying.artist(context));
            play.set(on ? IconButton.PAUSE : IconButton.PLAY, Words.of(on ? "Pause" : "Play"), new Look(context).accent, Look.ON_ACCENT);
            slot.show(s, NowPlaying.artist(context), NowPlaying.file(context));
        }
    }

    private final Runnable step = new Runnable() {
        @Override
        public void run() {
            if (!showing()) return;
            long now = SystemClock.elapsedRealtime();
            if (BtLink.get().inCall() || now >= until) {
                hide();
                return;
            }
            if (told != Today.version()) {
                // The iPhone has just connected: leave a moment to read what it says.
                told = Today.version();
                until = Math.max(until, now + NEWS_MS);
                update();
            }
            line.setPart((float) (now - shown) / (until - shown));
            clock.postDelayed(this, STEP_MS);
        }
    };

    void hide() {
        if (!showing()) return;
        clock.removeCallbacks(step);
        ((ViewGroup) cover.getParent()).removeView(cover);
        cover = null;
        gone.run();
    }
}
