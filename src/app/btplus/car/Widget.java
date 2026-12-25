package app.btplus.car;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Handler;
import android.os.Looper;
import android.widget.RemoteViews;

/** The home screen widget: the song, its cover and the three keys. */
public final class Widget extends AppWidgetProvider {
    private static final String KEY = "app.btplus.car.WIDGET_KEY";
    private static final int COVER = 220;
    private static final long WAIT_MS = 8000;

    private static Watcher watcher;

    /** Keeps the widgets in step for as long as the app is alive. */
    static void follow(Context c) {
        if (watcher == null) watcher = new Watcher(c.getApplicationContext());
        BtLink.get().add(watcher);
        SongPlayer.get(c).add(watcher);
        watcher.look();
    }

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        follow(c);
        watcher.draw();
    }

    @Override
    public void onReceive(Context c, Intent i) {
        if (!KEY.equals(i.getAction())) {
            super.onReceive(c, i);
            return;
        }
        follow(c);
        watcher.press(i.getIntExtra("key", IconButton.PLAY));
    }

    private static final class Watcher implements BtLink.Listener, SongPlayer.Listener {
        private final Context context;
        private final Handler main = new Handler(Looper.getMainLooper());
        private String shown, wanted;
        private Bitmap cover;
        /** A key that was pressed before the phone was there, or -1. */
        private int waiting = -1;

        Watcher(Context c) { context = c; }

        @Override
        public void onBtChanged() {
            if (waiting >= 0 && BtLink.get().connected()) {
                int key = waiting;
                waiting = -1;
                press(key);
            }
            look();
        }

        @Override
        public void onPlayerChanged() { look(); }

        void press(int key) {
            BtLink bt = BtLink.get();
            if (!NowPlaying.isFile(context) && !bt.connected()) {
                // The app was not running. The key follows as soon as the phone answers.
                waiting = key;
                main.postDelayed(new Runnable() {
                    @Override
                    public void run() { waiting = -1; }
                }, WAIT_MS);
                bt.start();
            } else if (key == IconButton.NEXT) {
                NowPlaying.next(context);
            } else if (key == IconButton.PREVIOUS) {
                NowPlaying.previous(context);
            } else {
                NowPlaying.toggle(context);
            }
        }

        private int[] ids() {
            AppWidgetManager m = AppWidgetManager.getInstance(context);
            return m == null ? new int[0] : m.getAppWidgetIds(new ComponentName(context, Widget.class));
        }

        /** Draws again only when something on the widget differs: progress comes every second. */
        void look() {
            String title = NowPlaying.title(context), artist = NowPlaying.artist(context);
            final String song = title + "\n" + artist + "\n" + SongLibrary.get(context).version();
            String now = song + NowPlaying.playing(context) + Words.arabic();
            if (now.equals(shown) || ids().length == 0) return;
            shown = now;
            if (!song.equals(wanted)) {
                wanted = song;
                cover = null;
                Covers.Listener l = new Covers.Listener() {
                    @Override
                    public void onCover(Bitmap b) {
                        cover = b;
                        draw();
                    }
                    @Override
                    public boolean wanted() { return song.equals(wanted); }
                };
                SongLibrary.Song file = NowPlaying.file(context);
                if (file != null) Covers.ofFile(context, file, COVER, true, l);
                else if (title != null) Covers.ofPlaying(context, title, artist, COVER, l);
            }
            draw();
        }

        void draw() {
            int[] ids = ids();
            if (ids.length == 0) return;
            String title = NowPlaying.title(context), artist = NowPlaying.artist(context);
            RemoteViews v = new RemoteViews(context.getPackageName(), R.layout.widget);
            v.setTextViewText(R.id.title, title == null ? "Bluetooth+" : title);
            v.setTextViewText(R.id.artist, title == null ? Words.of("Press play to start your music.") : artist == null ? "" : artist);
            if (cover == null) {
                v.setImageViewResource(R.id.cover, R.drawable.icon);
            } else {
                // A widget may only carry a small picture.
                int smaller = Math.min(cover.getWidth(), cover.getHeight());
                Bitmap square = Bitmap.createBitmap(cover, (cover.getWidth() - smaller) / 2, (cover.getHeight() - smaller) / 2, smaller, smaller);
                v.setImageViewBitmap(R.id.cover, Bitmap.createScaledBitmap(square, COVER, COVER, true));
            }
            boolean on = NowPlaying.playing(context);
            v.setImageViewResource(R.id.play, on ? R.drawable.pause : R.drawable.play);
            v.setContentDescription(R.id.play, Words.of(on ? "Pause" : "Play"));
            v.setContentDescription(R.id.previous, Words.of("Previous song"));
            v.setContentDescription(R.id.next, Words.of("Next song"));
            v.setOnClickPendingIntent(R.id.play, key(IconButton.PLAY));
            v.setOnClickPendingIntent(R.id.next, key(IconButton.NEXT));
            v.setOnClickPendingIntent(R.id.previous, key(IconButton.PREVIOUS));
            v.setOnClickPendingIntent(R.id.widget, PendingIntent.getActivity(context, 0,
                    new Intent(context, MainActivity.class), PendingIntent.FLAG_UPDATE_CURRENT));
            AppWidgetManager.getInstance(context).updateAppWidget(ids, v);
        }

        private PendingIntent key(int key) {
            return PendingIntent.getBroadcast(context, key, new Intent(context, Widget.class).setAction(KEY).putExtra("key", key),
                    PendingIntent.FLAG_UPDATE_CURRENT);
        }
    }
}
