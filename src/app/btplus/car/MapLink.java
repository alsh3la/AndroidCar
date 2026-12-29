package app.btplus.car;

import android.net.Uri;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds the place behind a Google Maps link, so that any map app can show the way to it. */
final class MapLink {
    private static final int MOST_STEPS = 5, WAIT_MS = 4000;
    private static final String NUMBER = "(-?\\d{1,3}\\.\\d+)";
    /** The place itself, and the middle of the map that shows it. */
    private static final Pattern PIN = Pattern.compile("!3d" + NUMBER + "!4d" + NUMBER),
            MIDDLE = Pattern.compile("/@" + NUMBER + "," + NUMBER),
            POINT = Pattern.compile("\\s*" + NUMBER + "\\s*,\\s*" + NUMBER + "\\s*");

    private MapLink() {}

    /** Follows a short link to the long one. Null when the link isn't from Google Maps or tells no place. */
    static Places.Place find(String link) {
        try {
            for (int i = 0; i < MOST_STEPS && ours(Uri.parse(link)); i++) {
                Places.Place p = read(link);
                if (p != null) return p;
                HttpURLConnection c = (HttpURLConnection) new URL(link).openConnection();
                try {
                    c.setInstanceFollowRedirects(false);
                    c.setConnectTimeout(WAIT_MS);
                    c.setReadTimeout(WAIT_MS);
                    c.setRequestProperty("User-Agent", "Mozilla/5.0");
                    String next = c.getHeaderField("Location");
                    if (next == null) return null;
                    link = new URL(new URL(link), next).toString();
                } finally {
                    c.disconnect();
                }
            }
        } catch (IOException noInternet) {
            UsbLog.add("map link not read: " + noInternet.getClass().getSimpleName());
        }
        return null;
    }

    static boolean ours(String link) { return ours(Uri.parse(link)); }

    private static boolean ours(Uri u) {
        String host = u.getHost();
        return "https".equalsIgnoreCase(u.getScheme()) && host != null
                && host.toLowerCase(java.util.Locale.US).matches("maps\\.app\\.goo\\.gl|goo\\.gl|([a-z]+\\.)?google\\.[a-z]{2,3}(\\.[a-z]{2})?");
    }

    /** The place that a long link names, or null. */
    static Places.Place read(String link) {
        Uri u = Uri.parse(link);
        if (u.isOpaque()) return null;
        String more = u.getQueryParameter("continue");
        if (more != null && ours(Uri.parse(more))) return read(more);
        List<String> path = u.getPathSegments();
        String name = null, asked = null;
        for (int i = 0; i + 1 < path.size(); i++) {
            String next = path.get(i + 1).replace('+', ' ').trim();
            if (next.isEmpty() || next.startsWith("@") || next.startsWith("data=")) continue;
            if (path.get(i).equals("place")) name = next;
            else if (path.get(i).equals("search")) asked = next;
        }
        if (name != null && POINT.matcher(name).matches()) {
            asked = name;
            name = null;
        }
        // The last pin is the place, or the end of a route.
        String pin = null;
        for (Matcher m = PIN.matcher(link); m.find();) pin = m.group(1) + "," + m.group(2);
        if (pin != null) return new Places.Place(name, pin);
        for (String key : new String[]{"destination", "daddr", "q", "query"}) {
            String s = u.getQueryParameter(key);
            if (asked == null && s != null && !s.trim().isEmpty() && !s.startsWith("place_id:")) asked = s;
        }
        if (asked != null) {
            Matcher m = POINT.matcher(asked);
            return new Places.Place(name, m.matches() ? m.group(1) + "," + m.group(2) : asked);
        }
        Matcher m = MIDDLE.matcher(link);
        if (name != null) return new Places.Place(name, m.find() ? m.group(1) + "," + m.group(2) : name);
        return null;
    }
}
