package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.format.DateFormat;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** The weather and the next appointments, as the iPhone told them last. They are never logged. */
final class Today {
    private static final long WEATHER_OLD_MS = 2 * 3600000L, STARTED_MS = 15 * 60000L, AHEAD_MS = 24 * 3600000L;

    static final class Event {
        String title, place;
        long at;
    }

    private static JSONObject now;
    private static int version;

    private Today() {}

    static int version() { return version; }

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("today", Context.MODE_PRIVATE); }

    /** {"temp": "19°", "sky": "Clear", "icon": "sun", "events": [{"t": "title", "p": "place", "at": 1766676600000}]} */
    static void keep(Context c, JSONObject o) throws JSONException {
        // Without weather in this message, the last one stays until it is old.
        JSONObject before = read(c);
        if (o.has("temp")) {
            o.put("told", System.currentTimeMillis());
        } else {
            for (String k : new String[]{"temp", "sky", "icon", "told"}) if (before.has(k)) o.put(k, before.get(k));
        }
        prefs(c).edit().putString("told", o.toString()).apply();
        now = o;
        version++;
    }

    static void forget(Context c) {
        prefs(c).edit().clear().apply();
        now = null;
        version++;
    }

    private static JSONObject read(Context c) {
        if (now == null) {
            try {
                now = new JSONObject(prefs(c).getString("told", "{}"));
            } catch (JSONException broken) {
                now = new JSONObject();
            }
        }
        return now;
    }

    private static boolean hasWeather(Context c) {
        long age = System.currentTimeMillis() - read(c).optLong("told");
        return read(c).has("temp") && age >= 0 && age < WEATHER_OLD_MS;
    }

    /** "19° Partly cloudy", or null when it isn't known now. */
    static String weather(Context c) {
        return hasWeather(c) ? (read(c).optString("temp") + " " + Words.of(read(c).optString("sky"))).trim() : null;
    }

    static String icon(Context c) { return read(c).optString("icon"); }

    /** What comes next within a day, or null. */
    static Event next(Context c) {
        JSONArray all = read(c).optJSONArray("events");
        long time = System.currentTimeMillis();
        for (int i = 0; all != null && i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            if (o == null || o.optLong("at") < time - STARTED_MS || o.optLong("at") > time + AHEAD_MS) continue;
            Event e = new Event();
            e.title = o.optString("t");
            e.place = o.optString("p").replace('\n', ' ').trim();
            e.at = o.optLong("at");
            return e;
        }
        return null;
    }

    /** "6:30 PM", or "Tomorrow 9:00 AM". */
    static String when(Context c, Event e) {
        Calendar a = Calendar.getInstance(), b = Calendar.getInstance();
        b.setTimeInMillis(e.at);
        String time = new SimpleDateFormat(DateFormat.is24HourFormat(c) ? "HH:mm" : "h:mm a", Words.arabic() ? new Locale("ar") : Locale.ENGLISH)
                .format(new Date(e.at));
        return a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR) ? time : Words.of("Tomorrow") + " " + time;
    }
}
