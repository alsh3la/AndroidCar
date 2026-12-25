package app.btplus.car;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** The people to call with one tap. Kept on the unit only, and never in the log. */
final class Favorites {
    private Favorites() {}

    static List<BtLink.Person> all(Context c) {
        List<BtLink.Person> l = new ArrayList<BtLink.Person>();
        try {
            JSONArray a = new JSONArray(c.getSharedPreferences("favorites", Context.MODE_PRIVATE).getString("people", "[]"));
            for (int i = 0; i + 1 < a.length(); i += 2) {
                l.add(new BtLink.Person(a.isNull(i) ? null : a.getString(i), a.getString(i + 1)));
            }
        } catch (JSONException broken) {
            // Starts again with an empty list.
        }
        return l;
    }

    static boolean has(List<BtLink.Person> all, BtLink.Person p) {
        for (BtLink.Person f : all) if (f.number.equals(p.number)) return true;
        return false;
    }

    /** Adds the person, or removes them when they are there. */
    static void toggle(Context c, BtLink.Person p) {
        JSONArray a = new JSONArray();
        boolean there = false;
        for (BtLink.Person f : all(c)) {
            if (f.number.equals(p.number)) there = true;
            else a.put(f.name).put(f.number);
        }
        if (!there) a.put(p.name).put(p.number);
        c.getSharedPreferences("favorites", Context.MODE_PRIVATE).edit().putString("people", a.toString()).apply();
    }
}
