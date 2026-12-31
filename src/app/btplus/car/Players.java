package app.btplus.car;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;

/** The apps that can play a guest's YouTube videos, and the one that was chosen. */
final class Players {
    /** YouTube's own player inside this app. */
    static final String OWN = "own";
    private static final String CHOSEN = "player", NEWPIPE = "newpipe";

    private Players() {}

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("guest", Context.MODE_PRIVATE); }

    static boolean smart(String app) { return app.contains("smarttube") || app.startsWith("com.teamsmart."); }

    /** Only NewPipe itself is known to take words to search for this way. */
    static boolean newPipe(String app) { return app.contains(NEWPIPE); }

    private static Intent link() {
        return new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=AAAAAAAAAA1")).addCategory(Intent.CATEGORY_BROWSABLE);
    }

    private static boolean opens(Context c, String id) {
        return !c.getPackageManager().queryIntentActivities(link().setPackage(id), 0).isEmpty();
    }

    /**
     * The own player first, then each app that opens YouTube links. Once one app is set to always open them, Android
     * names only that one, so every app on the unit is also asked by its name.
     */
    static List<String> all(Context c) {
        PackageManager m = c.getPackageManager();
        List<String> l = new ArrayList<String>();
        l.add(OWN);
        for (ResolveInfo r : m.queryIntentActivities(link(), 0)) add(c, l, r.activityInfo.packageName);
        for (ResolveInfo r : m.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)) {
            String id = r.activityInfo.packageName;
            if (!l.contains(id) && opens(c, id)) add(c, l, id);
        }
        return l;
    }

    private static void add(Context c, List<String> l, String id) {
        if (!l.contains(id) && !id.equals(c.getPackageName())) l.add(id);
    }

    static boolean asked(Context c) { return prefs(c).contains(CHOSEN); }

    /** The chosen one. The own player steps in for an app that is gone. */
    static String chosen(Context c) {
        String id = prefs(c).getString(CHOSEN, OWN);
        return id.equals(OWN) || opens(c, id) ? id : OWN;
    }

    static String name(Context c, String id) {
        if (id.equals(OWN)) return Words.of("Bluetooth+ player");
        try {
            return c.getPackageManager().getApplicationInfo(id, 0).loadLabel(c.getPackageManager()).toString();
        } catch (PackageManager.NameNotFoundException gone) {
            return id;
        }
    }

    static void choose(Context c, String id) {
        prefs(c).edit().putString(CHOSEN, id).apply();
        UsbLog.add("guest mode: videos open in " + id);
    }

    /** Asks which app to use from now on, and then goes on. */
    static void ask(final Context c, final Runnable then) {
        final List<String> all = all(c);
        UsbLog.add("guest mode: apps for videos: " + all);
        String[] names = new String[all.size()];
        for (int i = 0; i < names.length; i++) {
            String id = all.get(i);
            names[i] = name(c, id) + (id.equals(OWN) ? Words.of(" · no account needed") : "");
        }
        new AlertDialog.Builder(c).setTitle(Words.of("Play videos in"))
                .setSingleChoiceItems(names, all.indexOf(chosen(c)), new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface d, int i) {
                        choose(c, all.get(i));
                        d.dismiss();
                        then.run();
                    }
                }).setNegativeButton(Words.of("Cancel"), null).show();
    }
}
