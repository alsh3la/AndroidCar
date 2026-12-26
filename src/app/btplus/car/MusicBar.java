package app.btplus.car;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.os.IBinder;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Music keys that float over a map or another app. They can be dragged, and shrink to the cover. */
public final class MusicBar extends Service implements BtLink.Listener, SongPlayer.Listener {
    /** For the setting: never, over a map that was opened from here, or over every app. */
    static final int OFF = 0, MAPS = 1, ALWAYS = 2;
    private static final int ART = 68, KEY = 66, WORDS = 200, EDGE = 12;

    /** True once a map was opened, until the person is back in this app. */
    private static boolean overMap;

    private BtLink bt;
    private SongPlayer player;
    private WindowManager windows;
    private WindowManager.LayoutParams place;
    private Grip box;
    private Look look;
    private boolean small, closed;
    private TextView title, artist;
    private IconButton play;
    private CoverSlot cover;

    static int mode(Context c) { return prefs(c).getInt("when", MAPS); }
    static void setMode(Context c, int m) { prefs(c).edit().putInt("when", m).apply(); }
    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("bar", Context.MODE_PRIVATE); }

    static boolean isOverMap() { return overMap; }

    /** Call when a map app was started. */
    static void mapOpened(Context c) {
        overMap = true;
        // Grim can send a place while another app is on the screen already.
        if (!CallService.screenInFront) left(c);
    }

    /** Call when this app leaves the screen. */
    static void left(Context c) {
        int mode = mode(c);
        if (mode == ALWAYS || mode == MAPS && overMap) c.startService(new Intent(c, MusicBar.class));
    }

    /** Call when this app is on the screen again. */
    static void back(Context c) {
        overMap = false;
        c.stopService(new Intent(c, MusicBar.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        Words.load(this);
        windows = (WindowManager) getSystemService(WINDOW_SERVICE);
        small = prefs(this).getBoolean("small", false);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(4, new Notification.Builder(this).setSmallIcon(R.drawable.icon)
                .setContentTitle(Words.of("Music controls are on the screen"))
                .setPriority(Notification.PRIORITY_MIN).setContentIntent(open).build());
        player = SongPlayer.get(this);
        player.add(this);
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        if (bt != BtLink.get()) {
            if (bt != null) bt.remove(this);
            bt = BtLink.get();
            bt.add(this);
        }
        closed = false;
        update();
        return START_NOT_STICKY;
    }

    @Override
    public void onDestroy() {
        if (bt != null) bt.remove(this);
        player.remove(this);
        hide();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public void onBtChanged() { update(); }

    @Override
    public void onPlayerChanged() { update(); }

    @Override
    public void onConfigurationChanged(Configuration c) {
        hide();
        update();
    }

    private void update() {
        // A call has the screen for itself.
        boolean wanted = !closed && !bt.inCall() && (NowPlaying.title(this) != null || bt.connected());
        if (!wanted) {
            hide();
            return;
        }
        if (box == null && !show()) return;
        String song = NowPlaying.title(this);
        cover.show(song, NowPlaying.artist(this), NowPlaying.file(this));
        AutoStart.remember(this);
        if (small) return;
        Look.say(title, song != null ? song : Words.of("Ready to play"));
        Look.put(artist, song == null ? null : NowPlaying.artist(this));
        boolean on = NowPlaying.playing(this);
        play.set(on ? IconButton.PAUSE : IconButton.PLAY, Words.of(on ? "Pause" : "Play"), look.accent, Look.ON_ACCENT);
    }

    private boolean show() {
        look = new Look(this);
        box = new Grip();
        ArtView art = new ArtView(this);
        cover = new CoverSlot(this, art, look.px(ART), look.accent);
        int pad = look.px(10);
        if (small) {
            box.setPadding(pad, pad, pad, pad);
            box.addView(art, new FrameLayout.LayoutParams(look.px(ART), look.px(ART)));
            art.setContentDescription(Words.of("Show the music controls"));
            art.setOnClickListener(resize);
        } else {
            LinearLayout row = look.row();
            row.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            row.setPadding(pad, pad, pad, pad);
            art.setContentDescription(Words.of("Open Bluetooth+"));
            art.setOnClickListener(open);
            row.addView(art, look.at(look.px(ART), look.px(ART), 0, 0, 14));
            LinearLayout words = look.column();
            title = look.text("", 22, Look.TEXT, true);
            Look.oneLine(title);
            words.addView(title, look.wide(0));
            artist = look.text("", 18, Look.SOFT, false);
            Look.oneLine(artist);
            words.addView(artist, look.wide(0));
            words.setOnClickListener(open);
            words.setContentDescription(Words.of("Open Bluetooth+"));
            row.addView(words, look.at(look.px(WORDS), Look.WRAP, 0, 0, 8));
            IconButton previous = new IconButton(this, Signs.PREVIOUS, Words.of("Previous song"), 0, Look.TEXT),
                    next = new IconButton(this, Signs.NEXT, Words.of("Next song"), 0, Look.TEXT);
            play = new IconButton(this);
            previous.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { NowPlaying.previous(MusicBar.this); }
            });
            play.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { NowPlaying.toggle(MusicBar.this); }
            });
            next.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { NowPlaying.next(MusicBar.this); }
            });
            IconButton less = new IconButton(this, Signs.SMALLER, Words.of("Make smaller"), 0, Look.SOFT).signPart(0.42f),
                    close = new IconButton(this, Signs.CLOSE, Words.of("Close"), 0, Look.SOFT).signPart(0.36f);
            less.setOnClickListener(resize);
            close.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    closed = true;
                    stopSelf();
                }
            });
            for (IconButton b : new IconButton[]{previous, play, next, less, close}) {
                row.addView(b, look.at(look.px(KEY), look.px(KEY), 0, 0, 4));
            }
            box.addView(row);
        }
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        // Nearly solid: there can be anything behind it.
        d.setColor(Look.PANEL & 0xFFFFFF | 0xF2000000);
        d.setCornerRadius(look.px(24));
        d.setStroke(Math.max(1, look.px(1)), 0x33FFFFFF);
        box.setBackground(d);

        place = new WindowManager.LayoutParams(Look.WRAP, Look.WRAP, WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        place.gravity = Gravity.TOP | Gravity.LEFT;
        box.measure(0, 0);
        Point room = room();
        // Kept as parts of the free space, so that it fits any size. At first in the middle, near the bottom.
        place.x = look.px(EDGE) + Math.round(room.x * prefs(this).getFloat(small ? "smallX" : "x", small ? 1 : 0.5f));
        place.y = look.px(EDGE) + Math.round(room.y * prefs(this).getFloat(small ? "smallY" : "y", small ? 0.6f : 1));
        try {
            windows.addView(box, place);
            return true;
        } catch (RuntimeException notAllowed) {
            UsbLog.add("music bar refused: " + notAllowed.getClass().getSimpleName());
            box = null;
            stopSelf();
            return false;
        }
    }

    /** How far the box can move, between small margins. */
    private Point room() {
        Point p = new Point();
        windows.getDefaultDisplay().getSize(p);
        p.x = Math.max(0, p.x - box.getMeasuredWidth() - 2 * look.px(EDGE));
        p.y = Math.max(0, p.y - box.getMeasuredHeight() - 2 * look.px(EDGE));
        return p;
    }

    private void hide() {
        if (box == null) return;
        windows.removeView(box);
        box = null;
    }

    private final View.OnClickListener resize = new View.OnClickListener() {
        @Override
        public void onClick(View v) {
            small = !small;
            prefs(MusicBar.this).edit().putBoolean("small", small).apply();
            hide();
            update();
        }
    };

    private final View.OnClickListener open = new View.OnClickListener() {
        @Override
        public void onClick(View v) {
            startActivity(new Intent(MusicBar.this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    };

    /** Follows a finger that slides, and leaves taps to the buttons. */
    private final class Grip extends FrameLayout {
        private final int slop = ViewConfiguration.get(MusicBar.this).getScaledTouchSlop();
        private float fromX, fromY;
        private int startX, startY;
        private boolean dragging;

        Grip() { super(MusicBar.this); }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) down(e);
            else if (e.getActionMasked() == MotionEvent.ACTION_MOVE) dragging |= far(e);
            return dragging;
        }

        @Override
        public boolean onTouchEvent(MotionEvent e) {
            int what = e.getActionMasked();
            if (what == MotionEvent.ACTION_DOWN) down(e);
            else if (what == MotionEvent.ACTION_MOVE) {
                dragging |= far(e);
                if (dragging) move(startX + Math.round(e.getRawX() - fromX), startY + Math.round(e.getRawY() - fromY));
            } else if (what == MotionEvent.ACTION_UP || what == MotionEvent.ACTION_CANCEL) {
                if (dragging) drop();
                dragging = false;
            }
            return true;
        }

        private void down(MotionEvent e) {
            dragging = false;
            fromX = e.getRawX();
            fromY = e.getRawY();
            startX = place.x;
            startY = place.y;
        }

        private boolean far(MotionEvent e) { return Math.hypot(e.getRawX() - fromX, e.getRawY() - fromY) > slop; }

        private void move(int x, int y) {
            if (box != this) return;
            Point room = room();
            int edge = look.px(EDGE);
            place.x = Math.max(edge, Math.min(edge + room.x, x));
            place.y = Math.max(edge, Math.min(edge + room.y, y));
            windows.updateViewLayout(this, place);
        }

        /** The small one goes on to the nearer side, out of the way of the map. */
        private void drop() {
            final Point room = room();
            final int edge = look.px(EDGE), x = place.x, to = !small ? x : x - edge > room.x / 2 ? edge + room.x : edge;
            prefs(MusicBar.this).edit().putFloat(small ? "smallX" : "x", room.x == 0 ? 0 : (to - edge) / (float) room.x)
                    .putFloat(small ? "smallY" : "y", room.y == 0 ? 0 : (place.y - edge) / (float) room.y).apply();
            if (to == x) return;
            Motion.run(this, 200, new Motion.Step() {
                @Override
                public void at(float t) { move(x + Math.round((to - x) * t), place.y); }
            });
        }
    }
}
