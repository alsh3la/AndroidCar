package app.btplus.car;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.Bitmap;
import android.graphics.drawable.Icon;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RemoteViews;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The next turn, read from the notification that Google Maps shows while it guides. Maps then works in the
 * background and doesn't have to draw its map. Notifications of other apps are never looked at.
 */
public final class Guide extends NotificationListenerService {
    static final String MAPS = "com.google.android.apps.maps";
    /** Time for Google Maps to get its route before the driving screen covers it. */
    private static final int COVER_AFTER_MS = 6000;
    private static final Pattern DISTANCE = Pattern.compile("^([\\d\\u0660-\\u0669][\\d\\u0660-\\u0669.,\\u066B\\u066C]*[\\s\\u00A0\\u202F]?[^\\s\\d\\u00B7]{1,6}\\.?)(?:\\s*[\\u00B7\\u2013-]\\s*(.+))?$"),
            CLOCK = Pattern.compile("[\\d\\u0660-\\u0669]{1,2}[:.][\\d\\u0660-\\u0669]{2}");

    static final class Turn {
        /** Any of them can be null. The distance can also be a word such as "Rerouting". */
        String distance, street, arrival;
        Drawable sign;
        /** Who guides, as shown under the turn. */
        String source = "Google Maps";
    }

    /** Stands for the iPhone, where Google Maps has the key of its notification. */
    private static final String PHONE = "phone";
    private static final long PHONE_GONE_MS = 20000;
    private static volatile boolean stopAsked;

    private static final Handler main = new Handler(Looper.getMainLooper());
    private static Turn now;
    private static String from;
    private static int version;
    private static boolean began;

    /** The next turn, or null while Google Maps doesn't guide. */
    static Turn now() { return now; }

    /** Changes with every new turn text. */
    static int version() { return version; }

    /** True once after the guidance began. */
    static boolean takeBegan() {
        boolean b = began && now != null;
        began = false;
        return b;
    }

    // ---- Directions from Grim on the iPhone ----------------------------------------------------

    static boolean fromPhone() { return PHONE.equals(from); }

    /** Takes the next turn from the phone. Call on the main thread. */
    static void told(Context c, Turn t) {
        main.removeCallbacks(phoneGone);
        main.postDelayed(phoneGone, PHONE_GONE_MS);
        boolean first = !fromPhone();
        now = t;
        version++;
        if (!first) return;
        from = PHONE;
        began = true;
        stopAsked = false;
        UsbLog.add("guidance began from the phone");
        if (!CallService.screenInFront) cover(c);
    }

    private static final Runnable phoneGone = new Runnable() {
        @Override
        public void run() { gone(PHONE); }
    };

    static void phoneEnded() {
        main.removeCallbacks(phoneGone);
        gone(PHONE);
    }

    /** The phone hears it with its next turn. */
    static void stopPhone() {
        stopAsked = true;
        phoneEnded();
    }

    /** True once after the person stopped the directions here. */
    static boolean takeStop() {
        boolean s = stopAsked;
        stopAsked = false;
        return s;
    }

    static boolean allowed(Context c) {
        String all = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
        if (all == null) return false;
        for (String one : all.split(":")) {
            ComponentName n = ComponentName.unflattenFromString(one);
            if (n != null && n.getPackageName().equals(c.getPackageName())) return true;
        }
        return false;
    }

    static Intent settings() { return new Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); }

    @Override
    public void onListenerConnected() {
        StatusBarNotification[] all = null;
        try {
            all = getActiveNotifications();
        } catch (RuntimeException notReady) {
            UsbLog.add("guide not ready: " + notReady.getClass().getSimpleName());
        }
        if (all != null) for (StatusBarNotification n : all) onNotificationPosted(n);
    }

    @Override
    public void onNotificationPosted(final StatusBarNotification n) {
        if (n == null || !MAPS.equals(n.getPackageName())) return;
        final Context c = getApplicationContext();
        main.post(new Runnable() {
            @Override
            public void run() { posted(c, n.getKey(), n.getNotification()); }
        });
    }

    @Override
    public void onNotificationRemoved(final StatusBarNotification n) {
        if (n == null || !MAPS.equals(n.getPackageName())) return;
        main.post(new Runnable() {
            @Override
            public void run() { gone(n.getKey()); }
        });
    }

    @Override
    public void onDestroy() {
        // Without the listener nothing would take an old turn away.
        if (from != null) gone(from);
        super.onDestroy();
    }

    static void posted(final Context c, String key, Notification n) {
        if ((n.flags & Notification.FLAG_ONGOING_EVENT) == 0 || (n.flags & Notification.FLAG_GROUP_SUMMARY) != 0) return;
        if (fromPhone()) return;
        boolean known = key.equals(from);
        Turn t = read(c, n);
        // Maps also has lasting notifications for downloads and for a shared location.
        boolean guides = "navigation".equals(n.category)
                || t.distance != null && t.arrival != null && CLOCK.matcher(t.arrival).find();
        if (!known && !guides) return;
        if (t.distance == null && t.street == null) return;
        now = t;
        version++;
        if (known) return;
        from = key;
        began = true;
        // The words themselves stay out of the log.
        UsbLog.add("guidance began: distance " + (t.distance != null) + ", street " + (t.street != null)
                + ", arrival " + (t.arrival != null) + ", sign " + (t.sign != null));
        main.postDelayed(new Runnable() {
            @Override
            public void run() {
                if (began && now != null && MusicBar.isOverMap() && !CallService.screenInFront) cover(c);
            }
        }, COVER_AFTER_MS);
    }

    /** Puts this app over the map. Maps isn't told that the person left, so it doesn't leave a small map behind. */
    private static void cover(Context c) {
        c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION));
    }

    static void gone(String key) {
        if (!key.equals(from)) return;
        from = null;
        now = null;
        began = false;
        version++;
    }

    private static Turn read(Context c, Notification n) {
        String title = words(n, Notification.EXTRA_TITLE), text = words(n, Notification.EXTRA_TEXT), sub = words(n, Notification.EXTRA_SUB_TEXT);
        Drawable sign = sign(c, n);
        if (title == null && text == null) {
            // Older versions of Maps draw their own notification.
            List<String> found = new ArrayList<String>();
            ImageView biggest = drawn(c, n, found);
            if (biggest != null) sign = biggest.getDrawable();
            for (String s : found) {
                if (sub == null && CLOCK.matcher(s).find()) sub = s;
                else if (title == null) title = s;
                else if (text == null) text = s;
            }
        }
        Turn t = new Turn();
        t.arrival = sub;
        t.sign = sign;
        t.street = text;
        Matcher m = title == null ? null : DISTANCE.matcher(title);
        if (m != null && m.matches()) {
            t.distance = m.group(1);
            if (m.group(2) != null) t.street = m.group(2);
        } else if (title != null) {
            // A short state such as "Rerouting…", or a direction without a distance.
            if (text == null) t.street = title;
            else t.street = title + "\n" + text;
        }
        return t;
    }

    private static String words(Notification n, String key) {
        CharSequence s = n.extras == null ? null : n.extras.getCharSequence(key);
        String t = s == null ? "" : s.toString().trim();
        return t.isEmpty() ? null : t;
    }

    private static Drawable sign(Context c, Notification n) {
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                Icon i = n.getLargeIcon();
                if (i != null) return i.loadDrawable(c);
            }
            Object b = n.extras == null ? null : n.extras.get(Notification.EXTRA_LARGE_ICON);
            return b instanceof Bitmap ? new BitmapDrawable(c.getResources(), (Bitmap) b) : null;
        } catch (RuntimeException unreadable) {
            return null;
        }
    }

    /** Builds the notification off the screen, adds its words to the list and returns its biggest picture. */
    private static ImageView drawn(Context c, Notification n, List<String> words) {
        RemoteViews r = n.bigContentView != null ? n.bigContentView : n.contentView;
        if (r == null) return null;
        try {
            FrameLayout box = new FrameLayout(c);
            View v = r.apply(c, box);
            int wide = View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.AT_MOST);
            v.measure(wide, View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
            return collect(v, words, null);
        } catch (RuntimeException unreadable) {
            UsbLog.add("guidance not read: " + unreadable.getClass().getSimpleName());
            return null;
        }
    }

    private static ImageView collect(View v, List<String> words, ImageView biggest) {
        if (v.getVisibility() != View.VISIBLE) return biggest;
        if (v instanceof TextView) {
            String s = ((TextView) v).getText().toString().trim();
            if (!s.isEmpty()) words.add(s);
        } else if (v instanceof ImageView && ((ImageView) v).getDrawable() != null) {
            if (biggest == null || v.getMeasuredWidth() > biggest.getMeasuredWidth()) return (ImageView) v;
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) biggest = collect(g.getChildAt(i), words, biggest);
        }
        return biggest;
    }
}
