package app.btplus.car;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** The driving screen: the cover, the time and three keys that are easy to hit. */
final class DrivePage {
    private static final int ART = 500;

    private final Context context;
    private final LinearLayout root;
    private final TextView time, date, trip, again, title, artist, speed, unit;
    private final View speedBox;
    private final IconButton play;
    private final ProgressLine progress;
    private final CoverSlot cover;
    private final Look look;
    private final LyricsBox lyrics;
    /** The next turn, over the cover while Google Maps guides. */
    private final LinearLayout guide;
    private final ImageView sign;
    private final TextView distance, street, arrival, source;
    private int guideShown = -1;

    DrivePage(final Look look, View background, View.OnClickListener close) {
        this.look = look;
        context = look.context;
        root = look.row();
        root.setKeepScreenOn(true);
        root.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) { Speed.listen(context, true); }

            @Override
            public void onViewDetachedFromWindow(View v) { Speed.listen(context, false); }
        });
        ArtView art = new ArtView(context);
        art.tint(background);
        cover = new CoverSlot(context, art, look.px(ART), look.accent);
        FrameLayout frame = new FrameLayout(context);
        frame.addView(art, new FrameLayout.LayoutParams(Look.FILL, Look.FILL));
        lyrics = new LyricsBox(look, frame, false);
        guide = look.column();
        guide.setGravity(Gravity.CENTER_HORIZONTAL);
        guide.setBackground(look.round(Look.PANEL, 24));
        int pad = look.px(24);
        guide.setPadding(pad, pad, pad, look.px(16));
        sign = new ImageView(context);
        guide.addView(sign, look.at(look.px(170), look.px(170), 0, 0, 0));
        distance = look.text("", 72, Look.TEXT, true);
        distance.setMaxLines(1);
        distance.setIncludeFontPadding(false);
        Look.center(distance);
        guide.addView(distance, look.wide(4));
        street = look.text("", 34, Look.TEXT, true);
        street.setMaxLines(3);
        street.setEllipsize(TextUtils.TruncateAt.END);
        Look.center(street);
        guide.addView(street, look.fillBelow(8));
        arrival = look.text("", 24, look.accent, false);
        arrival.setMaxLines(2);
        Look.center(arrival);
        guide.addView(arrival, look.wide(4));
        source = look.text("", 18, Look.SOFT, false);
        Look.center(source);
        guide.addView(source, look.wide(4));
        guide.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (Guide.fromPhone()) askStop();
                else Places.showGoogle(context);
            }
        });
        guide.setVisibility(View.GONE);
        frame.addView(guide, new FrameLayout.LayoutParams(Look.FILL, Look.FILL));
        root.addView(frame, look.at(look.px(ART), look.px(ART), 0, 0, 36));

        LinearLayout side = look.column();
        LinearLayout top = look.row();
        time = look.text("", 72, Look.TEXT, true);
        time.setMaxLines(1);
        time.setIncludeFontPadding(false);
        top.addView(time, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        date = look.text("", 22, Look.SOFT, false);
        Look.oneLine(date);
        LinearLayout fast = look.column();
        speed = look.text("", 54, look.accent, true);
        speed.setMaxLines(1);
        speed.setIncludeFontPadding(false);
        Look.center(speed);
        fast.addView(speed, look.at(Look.FILL, Look.WRAP, 0, 0, 0));
        unit = look.text("", 18, Look.SOFT, false);
        Look.center(unit);
        fast.addView(unit, look.at(Look.FILL, Look.WRAP, 0, 0, 0));
        speedBox = fast;
        top.addView(fast, look.at(look.px(110), Look.WRAP, 0, 4, 0));
        IconButton end = new IconButton(context, Signs.CLOSE, Words.of("Close"), 0x24FFFFFF, Look.TEXT).signPart(0.44f);
        end.setOnClickListener(close);
        LinearLayout.LayoutParams e = look.at(look.px(72), look.px(72), 0, 12, 0);
        e.gravity = Gravity.TOP;
        top.addView(end, e);
        side.addView(top, look.wide(0));
        side.addView(date, look.wide(2));
        trip = look.text("", 19, Look.SOFT, false);
        Look.oneLine(trip);
        side.addView(trip, look.wide(2));

        LinearLayout words = look.column();
        words.setGravity(Gravity.CENTER_VERTICAL);
        again = look.text(Words.of("Continue where you stopped"), 22, look.accent, true);
        words.addView(again, look.wide(0));
        title = look.text("", 40, Look.TEXT, true);
        title.setMaxLines(2);
        title.setEllipsize(TextUtils.TruncateAt.END);
        words.addView(title, look.wide(0));
        artist = look.text("", 28, Look.SOFT, false);
        Look.oneLine(artist);
        words.addView(artist, look.wide(6));
        side.addView(words, look.fillBelow(0));

        progress = new ProgressLine(context, 0x40FFFFFF, look.accent, look.px(10));
        side.addView(progress, look.at(Look.FILL, look.px(48), 0, 0, 0));
        LinearLayout keys = look.row();
        keys.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        keys.setGravity(Gravity.CENTER);
        IconButton previous = new IconButton(context), next = new IconButton(context);
        previous.set(IconButton.PREVIOUS, Words.of("Previous song"), 0x24FFFFFF, Look.TEXT);
        next.set(IconButton.NEXT, Words.of("Next song"), 0x24FFFFFF, Look.TEXT);
        play = new IconButton(context);
        keys.addView(previous, look.at(look.px(124), look.px(124), 0, 0, 12));
        keys.addView(play, look.at(look.px(148), look.px(148), 0, 0, 12));
        keys.addView(next, look.at(look.px(124), look.px(124), 0, 0, 0));
        previous.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { NowPlaying.previous(context); }
        });
        play.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (NowPlaying.lastFile(context) != null) SongPlayer.get(context).toggle();
                else NowPlaying.toggle(context);
            }
        });
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { NowPlaying.next(context); }
        });
        Swipe.on(art, previous, next);
        side.addView(keys, look.wide(4));
        root.addView(side, new LinearLayout.LayoutParams(0, look.px(ART), 1));
    }

    View view() { return root; }

    private void showSpeed() {
        int now = Speed.now(context);
        speedBox.setVisibility(now < 0 ? View.GONE : View.VISIBLE);
        if (now < 0) return;
        Look.say(speed, String.format(Locale.US, "%d", now));
        Look.say(unit, Words.of(Speed.miles(context) ? "mph" : "km/h"));
    }

    private void askStop() {
        new AlertDialog.Builder(context).setTitle(Words.of("Stop the directions?"))
                .setNegativeButton(Words.of("Cancel"), null)
                .setPositiveButton(Words.of("Stop"), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int button) {
                        Guide.stopPhone();
                        showGuide();
                    }
                }).show();
    }

    private void showGuide() {
        if (guideShown == Guide.version()) return;
        guideShown = Guide.version();
        Guide.Turn t = Guide.now();
        guide.setVisibility(t == null ? View.GONE : View.VISIBLE);
        if (t == null) return;
        sign.setImageDrawable(t.sign);
        sign.setVisibility(t.sign == null ? View.GONE : View.VISIBLE);
        Look.put(distance, t.distance);
        street.setText(t.street == null ? "" : t.street);
        Look.put(arrival, t.arrival);
        source.setText(t.source);
        guide.setContentDescription(Words.of(Guide.fromPhone() ? "Stop the directions" : "Open the map"));
    }

    void update() {
        String song = NowPlaying.title(context), by = NowPlaying.artist(context);
        SongLibrary.Song file = NowPlaying.file(context);
        boolean waits = song == null;
        if (waits) {
            // Nothing plays, so the last song is offered.
            String[] phone = NowPlaying.lastOfPhone(context);
            file = NowPlaying.lastFile(context);
            song = file != null ? file.title : phone != null ? phone[0] : null;
            by = file != null ? file.artist : phone != null ? phone[1] : null;
        }
        again.setVisibility(waits && song != null ? View.VISIBLE : View.GONE);
        Look.say(title, song != null ? song : Words.of(BtLink.get().connected() ? "Ready to play" : "No phone connected"));
        Look.put(artist, song == null ? null : by);
        boolean on = NowPlaying.playing(context);
        play.set(on ? IconButton.PAUSE : IconButton.PLAY, Words.of(on ? "Pause" : "Play"), look.accent, Look.ON_ACCENT);
        cover.show(song, by, file);
        lyrics.follow(file != null || song == null ? file : SongLibrary.get(context).match(song, by), file != null ? null : song, by);
        tick();
    }

    static String day() {
        return new SimpleDateFormat("EEEE d MMMM", Words.arabic() ? new Locale("ar") : Locale.ENGLISH).format(new Date());
    }

    static String clock(Context c) {
        return new SimpleDateFormat(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm", Locale.ENGLISH).format(new Date());
    }

    /** Called every second. */
    void tick() {
        Look.say(time, clock(context));
        Look.say(date, day());
        Trip.Sums driven = Trip.current(context);
        Look.put(trip, driven == null ? null : Trip.line(context, driven));
        showSpeed();
        showGuide();
        long at = NowPlaying.positionMs(context), length = NowPlaying.lengthMs(context);
        boolean known = NowPlaying.title(context) != null && at >= 0 && length > 0;
        progress.setVisibility(known ? View.VISIBLE : View.INVISIBLE);
        progress.setSeeker(!NowPlaying.isFile(context) ? CarServer.get(context).seeker() : new ProgressLine.Seeker() {
            @Override
            public void onSeek(float part) {
                SongPlayer p = SongPlayer.get(context);
                p.seek((long) (part * p.lengthMs()));
            }
        });
        if (known) progress.setPart((float) at / length);
    }
}
