package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;

/** The home page: the time, the song, people to call and buttons for other apps. */
final class HomePage {
    private static final int ART = 206, PEOPLE = 4;
    /** The parts of the page whose panels can be hidden, as they are saved. */
    static final String[] PARTS = {"clearPeople", "clearMusic"},
            PART_NAMES = {"Contacts", "Music player"};
    private static final int CONTACTS = 0, MUSIC = 1;

    private final Look look;
    private final Context context;
    private final LinearLayout root, people, apps;
    private final TextView title, artist;
    private final LinearLayout when;
    private ClockFace clock;
    private TextView date, greeting, dot, weather;
    private ImageView sky;
    private String skyShown;
    private final IconButton play;
    private final ProgressLine progress;
    private final CoverSlot cover;
    private final View.OnClickListener allApps, calls, drive;
    private String peopleShown, appsShown;

    HomePage(final Look look, View background, View.OnClickListener drive, View.OnClickListener allApps, View.OnClickListener calls) {
        this.look = look;
        this.allApps = allApps;
        this.calls = calls;
        this.drive = drive;
        context = look.context;
        root = look.column();

        LinearLayout top = look.row();
        when = look.column();
        when.setGravity(Gravity.CENTER_VERTICAL);
        when.setBackground(look.round(0, 18));
        when.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                ClockFace.choose(context, look, new Runnable() {
                    @Override
                    public void run() {
                        layClock();
                        tick();
                    }
                });
            }
        });
        layClock();
        top.addView(when, new LinearLayout.LayoutParams(0, Look.FILL, 1));

        LinearLayout song = look.row();
        int pad = look.px(14);
        song.setPadding(pad, pad, pad, pad);
        ArtView art = new ArtView(context);
        art.tint(background);
        art.setContentDescription(Words.of("Driving screen"));
        art.setOnClickListener(drive);
        cover = new CoverSlot(context, art, look.px(ART), look.accent);
        song.addView(art, look.at(look.px(ART), look.px(ART), 0, 0, 20));
        LinearLayout side = look.column();
        side.setGravity(Gravity.CENTER_VERTICAL);
        title = look.sliding(28, Look.TEXT);
        side.addView(title, look.wide(0));
        artist = look.text("", 21, Look.SOFT, false);
        Look.oneLine(artist);
        side.addView(artist, look.wide(2));
        progress = new ProgressLine(context, 0x40FFFFFF, look.accent, look.px(6));
        side.addView(progress, look.at(Look.FILL, look.px(28), 4, 0, 0));
        LinearLayout keys = look.row();
        keys.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        keys.setGravity(Gravity.CENTER);
        IconButton previous = new IconButton(context), next = new IconButton(context);
        play = new IconButton(context);
        previous.set(IconButton.PREVIOUS, Words.of("Previous song"), 0x24FFFFFF, Look.TEXT);
        next.set(IconButton.NEXT, Words.of("Next song"), 0x24FFFFFF, Look.TEXT);
        keys.addView(previous, look.at(look.px(72), look.px(72), 0, 0, 16));
        keys.addView(play, look.at(look.px(88), look.px(88), 0, 0, 16));
        keys.addView(next, look.at(look.px(72), look.px(72), 0, 0, 0));
        side.addView(keys, look.wide(4));
        song.addView(side, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        previous.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { NowPlaying.previous(context); }
        });
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { NowPlaying.toggle(context); }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { NowPlaying.next(context); }
        });
        Swipe.on(art, previous, next);
        panel(song, MUSIC, 26);
        top.addView(song, look.at(look.px(560), Look.WRAP, 0, 20, 0));
        root.addView(top, look.wide(0));

        people = look.row();
        root.addView(people, look.at(Look.FILL, look.px(64), 14, 0, 0));
        apps = look.row();
        root.addView(apps, look.fillBelow(14));
    }

    View view() { return root; }

    /** The greeting with the weather, the clock in the chosen style, and the date. */
    private void layClock() {
        when.removeAllViews();
        skyShown = null;
        LinearLayout line = look.row();
        View mark = new View(context);
        mark.setBackground(look.round(look.accent, 5));
        line.addView(mark, look.at(look.px(9), look.px(9), 0, 0, 9));
        greeting = look.text("", 19, Look.SOFT, true);
        greeting.setMaxLines(1);
        // Space between Arabic letters would tear them apart.
        if (!Words.arabic()) greeting.setLetterSpacing(0.08f);
        line.addView(greeting);
        dot = look.text("·", 19, Look.SOFT, true);
        line.addView(dot, look.at(Look.WRAP, Look.WRAP, 0, 8, 8));
        sky = new ImageView(context);
        line.addView(sky, look.at(look.px(30), look.px(30), 0, 0, 7));
        weather = look.text("", 19, Look.TEXT, true);
        Look.oneLine(weather);
        line.addView(weather, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        when.addView(line, look.at(Look.FILL, look.px(32), 0, 0, 0));
        int style = ClockFace.style(context);
        clock = new ClockFace(context, style, look.accent);
        date = look.text("", ClockFace.round(style) ? 28 : 24, Look.SOFT, false);
        if (ClockFace.round(style)) {
            LinearLayout both = look.row();
            both.addView(clock, look.at(look.px(196), look.px(196), 0, 0, 20));
            date.setMaxLines(3);
            both.addView(date, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
            when.addView(both, look.wide(6));
        } else {
            when.addView(clock, look.at(Look.FILL, look.px(style == ClockFace.FLIP ? 134 : 120), 10, 0, 0));
            Look.oneLine(date);
            when.addView(date, look.wide(8));
        }
        if (Theme.pictured()) shade(when);
    }

    private void showWeather() {
        greeting.setText(WelcomeScreen.greeting().toUpperCase(java.util.Locale.ENGLISH));
        String full = Today.weather(context);
        for (View v : new View[]{dot, sky, weather}) v.setVisibility(full == null ? View.GONE : View.VISIBLE);
        if (full == null) return;
        // The words for the sky go first when the line is too short. The picture says the same.
        boolean fits = weather.getWidth() == 0 || weather.getPaint().measureText(full) <= weather.getWidth();
        weather.setText(fits ? full : Today.temperature(context));
        String icon = Today.icon(context);
        if (icon.equals(skyShown)) return;
        skyShown = icon;
        sky.setImageDrawable(new WeatherSign(icon));
    }

    static boolean clear(Context c, int part) {
        return c.getSharedPreferences("look", Context.MODE_PRIVATE).getBoolean(PARTS[part], false);
    }

    static void setClear(Context c, boolean[] parts) {
        SharedPreferences.Editor e = c.getSharedPreferences("look", Context.MODE_PRIVATE).edit();
        for (int i = 0; i < PARTS.length; i++) e.putBoolean(PARTS[i], parts[i]);
        e.apply();
    }

    /** The panel behind a part. A hidden one still shows where it is touched, and its words get a shadow to stay readable. */
    private void panel(View v, int part, float radius) {
        boolean clear = clear(context, part);
        v.setBackground(clear ? look.round(0, radius) : look.card(radius));
        if (clear) shade(v);
    }

    /** Apps stand on the page itself. */
    private void light(View tile) {
        tile.setBackground(look.round(0, 26));
        if (Theme.pictured()) shade(tile);
        Press.on(tile);
    }

    private void shade(View v) {
        if (v instanceof TextView) ((TextView) v).setShadowLayer(look.px(5), 0, look.px(1), 0xE0000000);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) shade(((ViewGroup) v).getChildAt(i));
    }

    void update() {
        String song = NowPlaying.title(context);
        title.setText(song != null ? song : Words.of(BtLink.get().connected() ? "Ready to play" : "No phone connected"));
        Look.put(artist, song == null ? null : NowPlaying.artist(context));
        boolean on = NowPlaying.playing(context);
        play.set(on ? IconButton.PAUSE : IconButton.PLAY, Words.of(on ? "Pause" : "Play"), look.accent, Look.ON_ACCENT);
        cover.show(song, NowPlaying.artist(context), NowPlaying.file(context));
        updatePeople();
        updateApps();
        tick();
    }

    /** Called every second. */
    void tick() {
        clock.tick();
        showWeather();
        date.setText(DrivePage.day());
        long at = NowPlaying.positionMs(context), length = NowPlaying.lengthMs(context);
        boolean known = NowPlaying.title(context) != null && at >= 0 && length > 0;
        progress.setVisibility(known ? View.VISIBLE : View.INVISIBLE);
        if (known) progress.setPart((float) at / length);
    }

    private void updatePeople() {
        List<BtLink.Person> all = Favorites.all(context);
        // A new picture counts too.
        StringBuilder now = new StringBuilder().append(Faces.version());
        for (BtLink.Person p : all) now.append(p.name).append('\n').append(p.number).append('\n');
        if (now.toString().equals(peopleShown)) return;
        peopleShown = now.toString();
        people.removeAllViews();
        people.addView(driveButton(), Math.min(PEOPLE, all.size()) > 2 ? look.at(look.px(150), Look.FILL, 0, 0, 0) : slot(0));
        for (int i = 0; i < Math.min(PEOPLE, all.size()); i++) {
            final BtLink.Person p = all.get(i);
            LinearLayout b = look.row();
            b.setGravity(Gravity.CENTER);
            b.setPadding(look.px(8), 0, look.px(16), 0);
            Avatar face = new Avatar(context);
            face.show(p);
            b.addView(face, look.at(look.px(46), look.px(46), 0, 0, 12));
            TextView name = look.text(p.label(), 22, Look.TEXT, true);
            Look.oneLine(name);
            b.addView(name, look.at(Look.WRAP, Look.WRAP, 0, 0, 0));
            panel(b, CONTACTS, 32);
            b.setContentDescription(Words.of("Call ") + p.label());
            b.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (BtLink.get().connected()) BtLink.get().dial(p.number);
                    else Toast.makeText(context, Words.of("Connect a phone first."), Toast.LENGTH_SHORT).show();
                }
            });
            people.addView(Press.on(b), slot(i + 1));
        }
        if (all.isEmpty()) {
            TextView b = chip(Words.of("Star people in Contacts to call them from here"));
            b.setTextColor(Look.SOFT);
            b.setOnClickListener(calls);
            LinearLayout.LayoutParams wide = slot(1);
            wide.weight = 2;
            people.addView(b, wide);
        }
    }

    /** Only an edge in the accent color, so that play stays the strongest button on the page. */
    private View driveButton() {
        LinearLayout b = look.row();
        b.setGravity(Gravity.CENTER);
        android.graphics.drawable.GradientDrawable edge = new android.graphics.drawable.GradientDrawable();
        edge.setCornerRadius(look.px(32));
        edge.setStroke(Math.max(1, look.px(2)), look.accent);
        android.graphics.drawable.GradientDrawable mask = new android.graphics.drawable.GradientDrawable();
        mask.setCornerRadius(look.px(32));
        mask.setColor(0xFFFFFFFF);
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x3CFFFFFF), edge, mask));
        b.addView(look.sign(look.text(Words.of("Drive"), 22, look.accent, true), Signs.WHEEL, 28));
        b.setContentDescription(Words.of("Drive"));
        b.setOnClickListener(drive);
        return Press.on(b);
    }

    private TextView chip(String words) {
        TextView b = look.text(words, 22, Look.TEXT, true);
        Look.oneLine(b);
        Look.center(b);
        b.setPadding(look.px(14), 0, look.px(14), 0);
        panel(b, CONTACTS, 32);
        return b;
    }

    /** One of several equal places in a row. */
    private LinearLayout.LayoutParams slot(int i) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Look.FILL, 1);
        p.setMarginStart(i == 0 ? 0 : look.px(12));
        return p;
    }

    private void updateApps() {
        List<Apps.App> chosen = Apps.buttons(context);
        chosen = chosen.subList(0, Math.min(Apps.ON_HOME, chosen.size()));
        // The list itself counts too: an update of an app brings a new icon.
        String now = System.identityHashCode(Apps.all()) + "";
        for (Apps.App a : chosen) now += a.id + a.name;
        if (now.equals(appsShown)) return;
        appsShown = now;
        apps.removeAllViews();
        int i = 0;
        for (final Apps.App a : chosen) {
            LinearLayout t = AppsPage.tile(look, 68);
            ((ImageView) t.getChildAt(0)).setImageDrawable(a.icon);
            ((TextView) t.getChildAt(1)).setText(a.name);
            light(t);
            t.setContentDescription(a.name);
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { Apps.open(context, a); }
            });
            apps.addView(t, slot(i++));
        }
        LinearLayout t = AppsPage.tile(look, 68);
        ((ImageView) t.getChildAt(0)).setImageDrawable(SignIcon.quiet(Signs.GRID));
        ((TextView) t.getChildAt(1)).setText(Words.of("All apps"));
        light(t);
        t.setContentDescription(Words.of("All apps"));
        t.setOnClickListener(allApps);
        apps.addView(t, slot(i));
    }
}
