package app.btplus.car;

import android.content.Context;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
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
    private final TextView time, date, title, artist;
    private final IconButton play;
    private final ProgressLine progress;
    private final CoverSlot cover;
    private final Look look;
    private final LyricsBox lyrics;

    DrivePage(final Look look, View background, View.OnClickListener close) {
        this.look = look;
        context = look.context;
        root = look.row();
        root.setKeepScreenOn(true);
        ArtView art = new ArtView(context);
        art.tint(background);
        cover = new CoverSlot(context, art, look.px(ART), look.accent);
        FrameLayout frame = new FrameLayout(context);
        frame.addView(art, new FrameLayout.LayoutParams(Look.FILL, Look.FILL));
        lyrics = new LyricsBox(look, frame, false);
        root.addView(frame, look.at(look.px(ART), look.px(ART), 0, 0, 36));

        LinearLayout side = look.column();
        LinearLayout top = look.row();
        LinearLayout when = look.column();
        time = look.text("", 72, Look.TEXT, true);
        time.setMaxLines(1);
        time.setIncludeFontPadding(false);
        when.addView(time, look.wide(0));
        date = look.text("", 22, Look.SOFT, false);
        Look.oneLine(date);
        when.addView(date, look.wide(2));
        top.addView(when, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        TextView end = look.button(Words.of("Close"), false);
        end.setOnClickListener(close);
        LinearLayout.LayoutParams e = look.at(Look.WRAP, look.px(72), 0, 12, 0);
        e.gravity = Gravity.TOP;
        top.addView(end, e);
        side.addView(top, look.wide(0));

        LinearLayout words = look.column();
        words.setGravity(Gravity.CENTER_VERTICAL);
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
        previous.set(IconButton.PREVIOUS, Words.of("Previous song"), 0x33FFFFFF, Look.TEXT);
        next.set(IconButton.NEXT, Words.of("Next song"), 0x33FFFFFF, Look.TEXT);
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
            public void onClick(View v) { NowPlaying.toggle(context); }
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

    void update() {
        String song = NowPlaying.title(context);
        title.setText(song != null ? song : Words.of(BtLink.get().connected() ? "Ready to play" : "No phone connected"));
        Look.put(artist, song == null ? null : NowPlaying.artist(context));
        boolean on = NowPlaying.playing(context);
        play.set(on ? IconButton.PAUSE : IconButton.PLAY, Words.of(on ? "Pause" : "Play"), look.accent, Look.ON_ACCENT);
        SongLibrary.Song file = NowPlaying.file(context);
        cover.show(song, NowPlaying.artist(context), file);
        lyrics.follow(file != null || song == null ? file : SongLibrary.get(context).match(song, NowPlaying.artist(context)),
                file != null ? null : song, NowPlaying.artist(context));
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
        time.setText(clock(context));
        date.setText(day());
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
