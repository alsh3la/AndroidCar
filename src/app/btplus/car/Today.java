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
    private static final long WEATHER_OLD_MS = 12 * 3600000L, SPOKEN_OLD_MS = 3600000L, STARTED_MS = 15 * 60000L, AHEAD_MS = 24 * 3600000L;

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
        o.put("came", System.currentTimeMillis());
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

    /** "19° Partly cloudy", or null when it isn't known now. After an hour without the phone it says how old it is. */
    static String weather(Context c) {
        return hasWeather(c) ? (read(c).optString("temp") + " " + Words.of(read(c).optString("sky"))).trim() + age(c) : null;
    }

    /** The same without the words for the sky, for a narrow place. */
    static String temperature(Context c) { return hasWeather(c) ? read(c).optString("temp") + age(c) : null; }

    /** "19°" alone, or null when it isn't known now. */
    static String degrees(Context c) { return hasWeather(c) ? read(c).optString("temp") : null; }

    static String sky(Context c) { return Words.of(read(c).optString("sky")); }

    /** Whether the spoken news with this version still tells what is true now. */
    static boolean saysNow(Context c, String version) {
        long time = System.currentTimeMillis(), age = time - read(c).optLong("came"), until = read(c).optLong("until");
        return version != null && version.equals(read(c).optString("say", null)) && age >= 0 && age < SPOKEN_OLD_MS && (until == 0 || time < until);
    }

    private static String age(Context c) {
        long hours = (System.currentTimeMillis() - read(c).optLong("told")) / 3600000L;
        return hours < 1 ? "" : Words.arabic() ? "، قبل " + hours + " س" : ", " + hours + " h ago";
    }

    /** An old reading keeps its sky, but no sun at night and no moon by day. */
    static String icon(Context c) {
        String i = read(c).optString("icon");
        int hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
        if (age(c).isEmpty()) return i;
        if (hour < 5 || hour >= 19) return i.equals("sun") ? "moon" : i.equals("partly") ? "partlynight" : i;
        return hour < 7 || hour >= 17 ? i : i.equals("moon") ? "sun" : i.equals("partlynight") ? "partly" : i;
    }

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
