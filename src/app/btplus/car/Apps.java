package app.btplus.car;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.widget.Toast;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** The unit's other apps, shortcuts into this app, the favorites among both, and the home screen setting. */
final class Apps {
    /** How many favorites fit on the home page. */
    static final int ON_HOME = 5;
    private static final int MOST_RECENT = 10;
    /** What an icon pack can have a picture for, besides the apps. */
    static final String[] SHORTCUTS = {"favorites", "all", "drive", "map", "home", "work", "keypad", "night", "video", "watch", "wifi", "store", "guest"};
    /** Shortcuts have an id that starts like this, and apps the name of their activity. */
    static final String DO = "do:", LIST = "do:list:";
    private static final String ALIAS = "app.btplus.car.HomeScreen";
    /** What a car needs most, looked for in the names of the installed apps. */
    private static final String[][] LIKELY = {
            {"apps.maps", "waze", "navi", "maps", "sygic", "osmand", "here."}, {"radio", ".fm"},
            {"zlink", "carplay", "tlink", "carbit", "androidauto"}, {"youtube"}, {"android.settings", "settings"}};

    static final class App {
        final String id, name;
        final Drawable icon;

        App(String id, String name, Drawable icon) {
            this.id = id;
            this.name = name;
            this.icon = id.startsWith(DO) ? IconPack.shortcut(id, icon) : icon;
        }

        @Override
        public boolean equals(Object o) { return o instanceof App && ((App) o).id.equals(id); }

        @Override
        public int hashCode() { return id.hashCode(); }
    }

    interface Listener {
        void onApps();
    }

    private static List<App> all = new ArrayList<App>();

    private Apps() {}

    static List<App> all() { return all; }

    /** Reads the list again, because apps come and go. Tells the listener on the main thread. */
    static void load(Context c, final Listener l) {
        final Context context = c.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        new Thread(new Runnable() {
            @Override
            public void run() {
                PackageManager m = context.getPackageManager();
                final List<App> found = new ArrayList<App>();
                java.util.Map<String, Drawable> pack = IconPack.all(context);
                for (ResolveInfo i : m.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
                    if (i.activityInfo.packageName.equals(context.getPackageName())) continue;
                    String id = new ComponentName(i.activityInfo.packageName, i.activityInfo.name).flattenToString();
                    Drawable mine = pack.get(id);
                    try {
                        found.add(new App(id, i.loadLabel(m).toString().trim(), mine != null ? mine : i.loadIcon(m)));
                    } catch (RuntimeException broken) {
                        // One broken app must not hide the others.
                    }
                }
                final Collator order = Collator.getInstance();
                Collections.sort(found, new Comparator<App>() {
                    @Override
                    public int compare(App a, App b) { return order.compare(a.name, b.name); }
                });
                main.post(new Runnable() {
                    @Override
                    public void run() {
                        all = found;
                        l.onApps();
                    }
                });
            }
        }).start();
    }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("home", Context.MODE_PRIVATE); }

    /** Things this app can do with one tap. The stick's playlists are among them. */
    static List<App> shortcuts(Context c) {
        List<App> l = new ArrayList<App>();
        l.add(new App(DO + "favorites", Words.of("Shuffle favorites"), new SignIcon(Signs.STAR, 0xFFFFBE55)));
        l.add(new App(DO + "all", Words.of("Shuffle all songs"), new SignIcon(Signs.SHUFFLE, 0xFF6FDC9A)));
        l.add(new App(DO + "drive", Words.of("Driving screen"), new SignIcon(Signs.WHEEL, 0xFF7CC4FF)));
        l.add(new App(DO + "map", Words.of("Map"), new SignIcon(Signs.PIN, 0xFFFFBE55)));
        l.add(new App(DO + Places.HOME, Words.of("Go home"), new SignIcon(Signs.HOME, 0xFF7CC4FF)));
        l.add(new App(DO + Places.WORK, Words.of("Go to work"), new SignIcon(Signs.WORK, 0xFFC39BFF)));
        l.add(new App(DO + "keypad", Words.of("Calls"), new SignIcon(Signs.PHONE, 0xFF6FDC9A)));
        l.add(new App(DO + "night", Words.of("Night mode"), new SignIcon(Signs.MOON, 0xFFC39BFF)));
        l.add(new App(DO + "video", Words.of("Idle video"), new SignIcon(Signs.VIDEO, 0xFFFF7A6B)));
        l.add(new App(DO + "watch", Words.of("Videos"), new SignIcon(Signs.VIDEO, 0xFF7CC4FF)));
        l.add(new App(DO + "wifi", Words.of("Wi-Fi settings"), new SignIcon(Signs.WIFI, 0xFF3FE0D0)));
        l.add(new App(DO + "store", Words.of("Grim-Store"), new SignIcon(Signs.STORE, 0xFFFFBE55)));
        l.add(new App(DO + "guest", Words.of("Guest mode"), new SignIcon(Signs.PERSON, 0xFFFF5FA8)));
        for (SongLibrary.Playlist p : SongLibrary.get(c).playlists()) {
            l.add(new App(LIST + p.name, p.name, new SignIcon(Signs.NOTE, 0xFFFF9F43)));
        }
        return l;
    }

    private static List<App> byId(Context c, String ids) {
        List<App> l = new ArrayList<App>(), known = new ArrayList<App>(all);
        known.addAll(shortcuts(c));
        for (String id : ids.split("\n")) for (App a : known) if (a.id.equals(id)) l.add(a);
        return l;
    }

    /** The favorites, in the order they were chosen. Until the person picks some, likely ones are found. */
    static List<App> buttons(Context c) {
        String saved = prefs(c).getString("buttons", null);
        if (saved != null) return byId(c, saved);
        List<App> l = new ArrayList<App>();
        for (String[] kind : LIKELY) {
            App best = null;
            for (String word : kind) {
                for (App a : all) if (best == null && !l.contains(a) && a.id.toLowerCase(Locale.US).contains(word)) best = a;
            }
            if (best != null) l.add(best);
        }
        return l;
    }

    /** Adds a favorite or takes it away. Returns whether it is one now. */
    static boolean toggle(Context c, App app) {
        List<String> ids = new ArrayList<String>();
        String saved = prefs(c).getString("buttons", null);
        // Keeps the places of what is away for now, such as a playlist while the stick is out.
        if (saved != null) ids.addAll(Arrays.asList(saved.split("\n")));
        else for (App a : buttons(c)) ids.add(a.id);
        ids.remove("");
        boolean on = !ids.remove(app.id);
        if (on) ids.add(app.id);
        save(c, "buttons", ids);
        return on;
    }

    private static void save(Context c, String key, List<String> ids) {
        StringBuilder b = new StringBuilder();
        for (String id : ids) b.append(id).append('\n');
        prefs(c).edit().putString(key, b.toString()).apply();
    }

    /** The apps opened from here, the latest first. */
    static List<App> recent(Context c) { return byId(c, prefs(c).getString("recent", "")); }

    private static void remember(Context c, App a) {
        List<String> ids = new ArrayList<String>(Arrays.asList(prefs(c).getString("recent", "").split("\n")));
        ids.remove("");
        ids.remove(a.id);
        ids.add(0, a.id);
        save(c, "recent", ids.subList(0, Math.min(MOST_RECENT, ids.size())));
    }

    static void open(Context c, App a) {
        if (a.id.startsWith(DO)) {
            ((MainActivity) c).shortcut(a.id);
            return;
        }
        remember(c, a);
        try {
            c.startActivity(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(ComponentName.unflattenFromString(a.id))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED));
            for (Places.MapApp m : Places.mapApps(c)) if (a.id.startsWith(m.id + "/")) MusicBar.mapOpened(c);
        } catch (RuntimeException gone) {
            Toast.makeText(c, Words.of("This app can't be opened."), Toast.LENGTH_LONG).show();
        }
    }

    // ---- Home screen ---------------------------------------------------------------------

    /** Whether Android may offer this app as the home screen. Off until the person turns it on. */
    static boolean homeOffered(Context c) {
        return c.getPackageManager().getComponentEnabledSetting(new ComponentName(c.getPackageName(), ALIAS))
                == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
    }

    static boolean isHome(Context c) {
        if (!homeOffered(c)) return false;
        ResolveInfo i = c.getPackageManager().resolveActivity(homeIntent(), PackageManager.MATCH_DEFAULT_ONLY);
        return i != null && i.activityInfo.packageName.equals(c.getPackageName());
    }

    static void offerHome(Context c, boolean on) {
        c.getPackageManager().setComponentEnabledSetting(new ComponentName(c.getPackageName(), ALIAS),
                on ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED : PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP);
        UsbLog.add("home screen " + (on ? "offered" : "off"));
    }

    private static Intent homeIntent() {
        return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** Lets the person pick the home screen: in Android's settings, or in the question that Home brings up. */
    static void chooseHome(Context c) {
        try {
            c.startActivity(new Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (ActivityNotFoundException noPage) {
            c.startActivity(homeIntent());
        }
    }

    /**
     * Called when the app is about to die from an error. A home screen that keeps failing would
     * lock the person out of the unit, so after two in a minute the old one comes back.
     */
    static void crashed(Context c) {
        long now = System.currentTimeMillis(), last = prefs(c).getLong("crashed", 0);
        prefs(c).edit().putLong("crashed", now).commit();
        if (homeOffered(c) && now - last >= 0 && now - last < 60000) offerHome(c, false);
    }
}
