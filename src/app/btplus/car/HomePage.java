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
    static final String[] PARTS = {"clearApps", "clearPeople", "clearMusic"},
            PART_NAMES = {"App icons", "Contacts", "Music player"};
    private static final int APPS = 0, CONTACTS = 1, MUSIC = 2;

    private final Look look;
    private final Context context;
    private final LinearLayout root, people, apps;
    private final TextView time, date, title, artist;
    private final IconButton play;
    private final ProgressLine progress;
    private final CoverSlot cover;
    private final View.OnClickListener allApps, calls;
    private String peopleShown, appsShown;

    HomePage(Look look, View background, View.OnClickListener drive, View.OnClickListener allApps, View.OnClickListener calls) {
        this.look = look;
        this.allApps = allApps;
        this.calls = calls;
        context = look.context;
        root = look.column();

        LinearLayout top = look.row();
        LinearLayout when = look.column();
        when.setGravity(Gravity.CENTER_VERTICAL);
        time = look.text("", 112, Look.TEXT, true);
        time.setMaxLines(1);
        time.setIncludeFontPadding(false);
        when.addView(time, look.wide(0));
        date = look.text("", 24, Look.SOFT, false);
        Look.oneLine(date);
        when.addView(date, look.wide(4));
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
        title = look.text("", 28, Look.TEXT, true);
        Look.oneLine(title);
        side.addView(title, look.wide(0));
        artist = look.text("", 21, Look.SOFT, false);
        Look.oneLine(artist);
        side.addView(artist, look.wide(2));
        progress = new ProgressLine(context, 0x40FFFFFF, look.accent, look.px(6));
        side.addView(progress, look.at(Look.FILL, look.px(28), 4, 0, 0));
        LinearLayout keys = look.row();
        keys.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        IconButton previous = new IconButton(context), next = new IconButton(context);
        play = new IconButton(context);
        previous.set(IconButton.PREVIOUS, Words.of("Previous song"), 0x24FFFFFF, Look.TEXT);
        next.set(IconButton.NEXT, Words.of("Next song"), 0x24FFFFFF, Look.TEXT);
        keys.addView(previous, look.at(look.px(78), look.px(78), 0, 0, 14));
        keys.addView(play, look.at(look.px(92), look.px(92), 0, 0, 14));
        keys.addView(next, look.at(look.px(78), look.px(78), 0, 0, 0));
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
        panel(song, MUSIC, 18);
        top.addView(song, look.at(look.px(560), Look.WRAP, 0, 20, 0));
        root.addView(top, look.wide(0));

        people = look.row();
        root.addView(people, look.at(Look.FILL, look.px(64), 14, 0, 0));
        apps = look.row();
        root.addView(apps, look.fillBelow(14));
    }

    View view() { return root; }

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
        time.setText(DrivePage.clock(context));
        date.setText(DrivePage.day());
        long at = NowPlaying.positionMs(context), length = NowPlaying.lengthMs(context);
        boolean known = NowPlaying.title(context) != null && at >= 0 && length > 0;
        progress.setVisibility(known ? View.VISIBLE : View.INVISIBLE);
        if (known) progress.setPart((float) at / length);
    }

    private void updatePeople() {
        List<BtLink.Person> all = Favorites.all(context);
        StringBuilder now = new StringBuilder();
        for (BtLink.Person p : all) now.append(p.name).append('\n').append(p.number).append('\n');
        if (now.toString().equals(peopleShown)) return;
        peopleShown = now.toString();
        people.removeAllViews();
        for (int i = 0; i < Math.min(PEOPLE, all.size()); i++) {
            final BtLink.Person p = all.get(i);
            LinearLayout b = look.row();
            b.setGravity(Gravity.CENTER);
            b.setPadding(look.px(8), 0, look.px(16), 0);
            Avatar face = new Avatar(context);
            face.show(p.name);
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
            people.addView(b, slot(i));
        }
        if (all.isEmpty()) {
            TextView b = chip(Words.of("Star people in Contacts to call them from here"));
            b.setTextColor(Look.SOFT);
            b.setOnClickListener(calls);
            people.addView(b, slot(0));
        }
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
            LinearLayout t = AppsPage.tile(look, 58);
            ((ImageView) t.getChildAt(0)).setImageDrawable(a.icon);
            ((TextView) t.getChildAt(1)).setText(a.name);
            panel(t, APPS, 18);
            t.setContentDescription(a.name);
            t.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { Apps.open(context, a); }
            });
            apps.addView(t, slot(i++));
        }
        LinearLayout t = AppsPage.tile(look, 58);
        ((ImageView) t.getChildAt(0)).setImageDrawable(new SignIcon(Signs.GRID, look.accent));
        ((TextView) t.getChildAt(1)).setText(Words.of("All apps"));
        panel(t, APPS, 18);
        t.setContentDescription(Words.of("All apps"));
        t.setOnClickListener(allApps);
        apps.addView(t, slot(i));
    }
}
