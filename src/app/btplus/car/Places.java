package app.btplus.car;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** The places to drive to, and the map app that shows the way. None of them goes into the log. */
final class Places {
    static final String HOME = "home", WORK = "work";
    private static final int MOST_RECENT = 12;
    private static final String GOOGLE = Guide.MAPS, PHONE = "phone", WAZE = "com.waze";
    private static final String NUMBER = "-?\\d{1,3}(\\.\\d+)?";

    static final class Place {
        /** What the person sees, and what the map app gets: an address, a name or "latitude,longitude". */
        final String name, to;

        Place(String name, String to) {
            this.to = to.trim();
            this.name = name == null || name.trim().isEmpty() ? this.to : name.trim();
        }
    }

    static final class MapApp {
        final String id, name;

        MapApp(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    private Places() {}

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("places", Context.MODE_PRIVATE); }

    // ---- Saved places ----------------------------------------------------------------------

    private static JSONObject json(Place p) throws JSONException { return new JSONObject().put("n", p.name).put("t", p.to); }

    /** Home or work, or null while it isn't set. */
    static Place saved(Context c, String which) {
        String s = prefs(c).getString(which, null);
        if (s == null) return null;
        try {
            JSONObject o = new JSONObject(s);
            return new Place(o.getString("n"), o.getString("t"));
        } catch (JSONException broken) {
            return null;
        }
    }

    static void save(Context c, String which, Place p) {
        try {
            prefs(c).edit().putString(which, json(p).toString()).apply();
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** The latest first. */
    static List<Place> recent(Context c) {
        List<Place> l = new ArrayList<Place>();
        try {
            JSONArray a = new JSONArray(prefs(c).getString("recent", "[]"));
            for (int i = 0; i < a.length(); i++) l.add(new Place(a.getJSONObject(i).getString("n"), a.getJSONObject(i).getString("t")));
        } catch (JSONException broken) {
            // Starts over with the next one.
        }
        return l;
    }

    private static void write(Context c, List<Place> l) {
        JSONArray a = new JSONArray();
        try {
            for (Place p : l) a.put(json(p));
        } catch (JSONException impossible) {
            throw new IllegalStateException(impossible);
        }
        prefs(c).edit().putString("recent", a.toString()).apply();
    }

    static void forget(Context c, Place gone) {
        List<Place> l = new ArrayList<Place>();
        for (Place p : recent(c)) if (!p.to.equals(gone.to)) l.add(p);
        write(c, l);
    }

    static void remember(Context c, Place p) {
        for (String w : new String[]{HOME, WORK}) {
            Place s = saved(c, w);
            if (s != null && s.to.equals(p.to)) return;
        }
        forget(c, p);
        List<Place> l = recent(c);
        l.add(0, p);
        write(c, l.subList(0, Math.min(MOST_RECENT, l.size())));
    }

    /** Brings Google Maps to the front, where its guidance goes on. */
    static boolean showGoogle(Context c) {
        Intent i = c.getPackageManager().getLaunchIntentForPackage(Guide.MAPS);
        return i != null && start(c, i) && overMap(c);
    }

    // ---- Map apps --------------------------------------------------------------------------

    static List<MapApp> mapApps(Context c) {
        List<MapApp> l = new ArrayList<MapApp>();
        PackageManager m = c.getPackageManager();
        for (ResolveInfo i : m.queryIntentActivities(new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=a")), 0)) {
            String id = i.activityInfo.packageName;
            boolean twice = false;
            for (MapApp a : l) twice |= a.id.equals(id);
            if (!twice) l.add(new MapApp(id, i.activityInfo.applicationInfo.loadLabel(m).toString()));
        }
        // The iPhone is offered last, so it is only used without being chosen when there is nothing else.
        CarServer phone = CarServer.get(c);
        if (phone.on() && phone.phones() > 0) l.add(new MapApp(PHONE, Words.of("Your iPhone")));
        return l;
    }

    static boolean byPhone(Context c) {
        MapApp a = mapApp(c);
        return a != null && a.id.equals(PHONE);
    }

    /** Why directions couldn't start. */
    static String problem(Context c) {
        return byPhone(c) ? "Grim isn't answering. Open it on your iPhone." : "Install a map app first, such as Google Maps, Waze or Organic Maps.";
    }

    /** The chosen map app, or a likely one until the person chooses. Null when the unit has none. */
    static MapApp mapApp(Context c) {
        List<MapApp> l = mapApps(c);
        for (String id : new String[]{prefs(c).getString("app", ""), GOOGLE, WAZE}) for (MapApp a : l) if (a.id.equals(id)) return a;
        return l.isEmpty() ? null : l.get(0);
    }

    static void choose(Context c, MapApp a) { prefs(c).edit().putString("app", a.id).apply(); }

    static boolean open(Context c) {
        MapApp a = mapApp(c);
        Intent i = a == null ? null : c.getPackageManager().getLaunchIntentForPackage(a.id);
        return i != null && start(c, i) && overMap(c);
    }

    /** Shows the way in the map app, or on Google's web page without one. Returns false when nothing can. */
    static boolean go(Context c, Place p) {
        remember(c, p);
        MapApp a = mapApp(c);
        if (a != null && a.id.equals(PHONE)) return CarServer.get(c).route(p);
        String to = Uri.encode(p.to);
        if (a != null && start(c, new Intent(Intent.ACTION_VIEW, Uri.parse(link(a.id, p.to))).setPackage(a.id))) {
            UsbLog.add("navigation asked from " + a.id);
            return overMap(c);
        }
        UsbLog.add("navigation asked without a map app");
        return start(c, new Intent(Intent.ACTION_VIEW,
                Uri.parse("https://www.google.com/maps/dir/?api=1&dir_action=navigate&destination=" + to)));
    }

    /** Google Maps and Waze start driving directions right away. Others show the place first. */
    private static String link(String app, String to) {
        boolean point = to.matches(NUMBER + ",\\s*" + NUMBER);
        if (point) to = to.replaceAll("\\s", "");
        if (app.equals(GOOGLE)) return "google.navigation:q=" + Uri.encode(to);
        if (app.equals(WAZE)) return "https://waze.com/ul?navigate=yes&" + (point ? "ll=" : "q=") + Uri.encode(to);
        return "geo:" + (point ? to : "0,0") + "?q=" + Uri.encode(to);
    }

    private static boolean overMap(Context c) {
        MusicBar.mapOpened(c);
        return true;
    }

    private static boolean start(Context c, Intent i) {
        try {
            c.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException notThere) {
            return false;
        }
    }
}
