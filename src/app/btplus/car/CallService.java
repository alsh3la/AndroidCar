package app.btplus.car;

import android.app.Notification;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Handler;
import android.os.IBinder;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Does the original app's background work while that app is off: keeps the line to the module
 * open and shows calls on top of whatever is on the screen.
 */
public final class CallService extends Service implements BtLink.Listener {
    /** True while the main screen is in front, which shows calls itself. */
    static boolean screenInFront;
    private static CallService running;

    private final Handler clock = new Handler();
    private BtLink bt;
    private WindowManager windows;
    private View card;
    private TextView who, state;
    private Avatar face;
    private int shownCall;

    /** Starts or stops the service to match whether the original app is on. */
    static void follow(Context c) {
        Intent i = new Intent(c, CallService.class);
        boolean needed = TopwayChannel.present() && OriginalApp.replaced(c);
        BtLink.get().setAlone(needed);
        if (needed) c.startService(i);
        else c.stopService(i);
    }

    static void screenChanged(boolean inFront) {
        screenInFront = inFront;
        if (running != null) running.onBtChanged();
    }

    @Override
    public void onCreate() {
        super.onCreate();
        running = this;
        UsbLog.begin(this);
        Words.load(this);
        UsbLog.add("background work started");
        windows = (WindowManager) getSystemService(WINDOW_SERVICE);
        PendingIntent open = PendingIntent.getActivity(this, 0, new Intent(this, MainActivity.class),
                PendingIntent.FLAG_UPDATE_CURRENT);
        startForeground(1, new Notification.Builder(this).setSmallIcon(R.drawable.icon)
                .setContentTitle(Words.of("Bluetooth+ is handling calls and music"))
                .setPriority(Notification.PRIORITY_MIN).setContentIntent(open).build());
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        if (bt != BtLink.get()) {
            if (bt != null) bt.remove(this);
            bt = BtLink.get();
            bt.add(this);
        }
        // Also set here: Android can restart the service in a new process.
        bt.setAlone(OriginalApp.replaced(this));
        if (!bt.open()) bt.start();
        return START_STICKY;
    }

    @Override
    public void onDestroy() {
        running = null;
        if (bt != null) bt.remove(this);
        hide();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent i) { return null; }

    @Override
    public void onBtChanged() {
        if (!bt.inCall() || screenInFront) {
            hide();
            return;
        }
        if (card != null && (shownCall != bt.call() || card instanceof CallerPhoto && !((CallerPhoto) card).fits(bt)
                || !(card instanceof CallerPhoto) && bt.call() == BtLink.INCOMING && bt.secondCaller() == null && Faces.has(this, number()))) hide();
        if (card == null) show();
        write();
    }

    private String number() { return bt.caller() == null ? null : bt.caller().number; }

    private void show() {
        shownCall = bt.call();
        CallerPhoto photo = CallerPhoto.of(this, bt);
        if (photo != null) {
            who = state = null;
            face = null;
            WindowManager.LayoutParams p = new WindowManager.LayoutParams(Look.FILL, Look.FILL, WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT);
            try {
                windows.addView(photo, p);
                card = photo;
                return;
            } catch (RuntimeException notAllowed) {
                // Goes on with the small window, which knows what to do then.
            }
        }
        final Look look = new Look(this);
        LinearLayout box = look.row();
        box.setLayoutDirection(Words.arabic() ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        box.setPadding(look.px(20), look.px(16), look.px(20), look.px(16));
        box.setBackground(look.round(Look.PANEL, 24));
        face = new Avatar(this);
        box.addView(face, look.at(look.px(76), look.px(76), 0, 0, 18));
        LinearLayout words = look.column();
        who = look.text("", 28, Look.TEXT, true);
        Look.oneLine(who);
        words.addView(who, look.wide(0));
        state = look.text("", 20, Look.SOFT, false);
        words.addView(state, look.wide(4));
        words.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(CallService.this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        });
        box.addView(words, new LinearLayout.LayoutParams(0, Look.WRAP, 1));
        IconButton end = new IconButton(this, Signs.HANG_UP, bt.call() == BtLink.INCOMING ? Words.of("Decline") : Words.of("Hang up"),
                Look.HANG_UP, Look.ON_ACCENT);
        end.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) { bt.hangUp(); }
        });
        box.addView(end, look.at(look.px(84), look.px(84), 0, 16, 0));
        if (bt.call() == BtLink.INCOMING) {
            IconButton answer = new IconButton(this, Signs.PHONE, Words.of("Answer"), Look.ANSWER, Look.ON_ACCENT);
            answer.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { bt.answer(); }
            });
            box.addView(answer, look.at(look.px(84), look.px(84), 0, 24, 0));
        }

        WindowManager.LayoutParams p = new WindowManager.LayoutParams(look.px(760), Look.WRAP,
                WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        p.y = look.px(20);
        try {
            windows.addView(box, p);
            card = box;
            clock.post(tick);
        } catch (RuntimeException notAllowed) {
            UsbLog.add("call window refused: " + notAllowed.getClass().getSimpleName());
            // Without the right to draw on top, bring the whole screen up instead.
            startActivity(new Intent(this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        }
    }

    private void write() {
        if (card == null) return;
        BtLink.Person p = bt.caller();
        if (who != null) who.setText(p == null ? Words.of("Unknown caller") : p.label());
        if (face != null) face.show(p);
        if (state != null) state.setText(CallsPage.stateText(bt));
    }

    private void hide() {
        clock.removeCallbacks(tick);
        if (card == null) return;
        windows.removeView(card);
        card = null;
    }

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            write();
            clock.postDelayed(this, 1000);
        }
    };
}
