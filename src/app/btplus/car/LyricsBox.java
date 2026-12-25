package app.btplus.car;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;

/** Shows the lyrics over the cover, and moves along with the song when they have times. */
final class LyricsBox {
    private static final long STEP_MS = 200;
    private static Handler reader;
    /** Kept while pages come and go, so that the words stay open from song to song. */
    private static boolean open;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Look look;
    private final ScrollView view;
    private final LinearLayout column;
    private final TextView button;
    private final boolean phoneOnly;
    private String song;
    private Lyrics lyrics;
    private int shown = -2;

    /**
     * Adds itself and its button to the frame that holds the cover. The button hides while there
     * are no lyrics. On the Music page only the phone's song counts, not a file that plays.
     */
    LyricsBox(Look look, FrameLayout over, boolean phoneOnly) {
        this.look = look;
        this.phoneOnly = phoneOnly;
        column = look.column();
        view = new ScrollView(look.context);
        view.setVerticalScrollBarEnabled(false);
        view.setBackground(look.round(0xD9000000, 14));
        view.setClipToOutline(true);
        view.addView(column, new FrameLayout.LayoutParams(Look.FILL, Look.WRAP));
        over.addView(view, new FrameLayout.LayoutParams(Look.FILL, Look.FILL));
        button = look.button("", false);
        button.setTextColor(0xFFFFFFFF);
        button.setBackground(look.round(0xC0000000, 14));
        FrameLayout.LayoutParams b = new FrameLayout.LayoutParams(Look.WRAP, look.px(64), Gravity.BOTTOM | Gravity.END);
        b.setMargins(look.px(12), look.px(12), look.px(12), look.px(12));
        over.addView(button, b);
        button.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                open = !open;
                show();
            }
        });
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) { main.post(step); }

            @Override
            public void onViewDetachedFromWindow(View v) { main.removeCallbacks(step); }
        });
        show();
    }

    /**
     * Call when the song may have changed. The file is null when no file of the song is known. Then,
     * or when it has no lyrics, those that the phone sent are used.
     */
    void follow(final SongLibrary.Song file, String title, String artist) {
        File f = title == null ? null : Covers.lyricsFile(look.context, title, artist);
        final File sent = f != null && f.isFile() ? f : null;
        final String now = file == null && sent == null ? null
                : (file == null ? "" : file.file.getPath()) + "\n" + (sent == null ? "" : sent.getName() + sent.lastModified());
        if (now == null ? song == null : now.equals(song)) return;
        song = now;
        lyrics = null;
        show();
        if (now == null) return;
        if (reader == null) {
            HandlerThread t = new HandlerThread("lyrics");
            t.start();
            reader = new Handler(t.getLooper());
        }
        reader.post(new Runnable() {
            @Override
            public void run() {
                Lyrics found = file == null ? null : Lyrics.of(file.file);
                try {
                    if (found == null && sent != null) found = Lyrics.parse(Lyrics.plainText(Lyrics.readAll(sent), false));
                } catch (IOException gone) {
                    // The cover stays.
                }
                final Lyrics l = found;
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        if (!now.equals(song)) return;
                        lyrics = l;
                        show();
                    }
                });
            }
        });
    }

    private void show() {
        button.setVisibility(lyrics == null ? View.GONE : View.VISIBLE);
        button.setText(open ? Words.of("Cover") : Words.of("Lyrics"));
        view.setVisibility(open && lyrics != null ? View.VISIBLE : View.GONE);
        column.removeAllViews();
        shown = -2;
        if (view.getVisibility() != View.VISIBLE) return;
        // Room above and below lets the first and last line reach the middle.
        int side = look.px(24), room = lyrics.timed ? look.px(190) : look.px(24);
        column.setPadding(side, room, side, room);
        for (Lyrics.Line l : lyrics.lines) {
            TextView t = look.text(l.words.isEmpty() ? "\u266A" : l.words, 28, lyrics.timed ? 0x80FFFFFF : 0xFFFFFFFF, true);
            t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
            t.setGravity(Gravity.CENTER);
            if (!lyrics.timed && l.words.isEmpty()) t.setText("");
            column.addView(t, look.wide(lyrics.timed ? 16 : 6));
        }
        view.scrollTo(0, 0);
        move();
    }

    private void move() {
        if (lyrics == null || !lyrics.timed || view.getVisibility() != View.VISIBLE) return;
        int now = lyrics.lineAt((phoneOnly ? BtLink.get().positionMs() : NowPlaying.positionMs(look.context)) + STEP_MS / 2);
        if (now == shown) return;
        if (shown >= 0 && shown < column.getChildCount()) ((TextView) column.getChildAt(shown)).setTextColor(0x80FFFFFF);
        shown = now;
        if (now < 0) return;
        TextView t = (TextView) column.getChildAt(now);
        t.setTextColor(look.accent);
        if (t.getHeight() == 0) {
            shown = -2; // Not laid out yet: the next step tries again.
            return;
        }
        view.smoothScrollTo(0, t.getTop() + t.getHeight() / 2 - view.getHeight() / 2);
    }

    private final Runnable step = new Runnable() {
        @Override
        public void run() {
            move();
            main.postDelayed(this, STEP_MS);
        }
    };
}
