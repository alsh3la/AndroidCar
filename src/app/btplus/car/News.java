package app.btplus.car;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What every version brought. The list is one file in the project's repository. A copy of it comes
 * with the app, and what GitHub has beyond that is added to the file on this unit.
 */
final class News {
    private static final String FILE = "whatsnew.json";
    private static String address = "https://raw.githubusercontent.com/alsh3la/AndroidCar/main/res/raw/" + FILE;

    private News() {}

    /** Something that a person can try, and say whether it works. */
    static final class Test {
        final String id, words;

        Test(String id, String words) {
            this.id = id;
            this.words = words;
        }
    }

    static final class Version {
        final String name, date;
        final boolean experimental;
        final List<String> news = new ArrayList<String>();
        final List<Test> tests = new ArrayList<Test>();

        Version(JSONObject o) {
            name = o.optString("v");
            date = o.optString("date");
            experimental = o.optBoolean("experimental");
            String language = Words.arabic() ? "ar" : "en";
            JSONArray lines = o.optJSONArray(language), tries = o.optJSONArray("test");
            for (int i = 0; lines != null && i < lines.length(); i++) news.add(lines.optString(i));
            for (int i = 0; tries != null && i < tries.length(); i++) {
                JSONObject t = tries.optJSONObject(i);
                if (t != null && t.optString("id").matches("[a-z0-9-]{1,30}")) tests.add(new Test(t.optString("id"), t.optString(language)));
            }
        }
    }

    /** Blocking. All versions, the newest first. */
    static synchronized List<Version> all(Context c) {
        List<Version> all = new ArrayList<Version>();
        for (JSONObject o : together(c).values()) all.add(new Version(o));
        Collections.sort(all, new Comparator<Version>() {
            @Override
            public int compare(Version a, Version b) { return order(b.name, a.name); }
        });
        return all;
    }

    /** Blocking. Adds what GitHub has to the file here. Returns how many versions were new. */
    static synchronized int fetch(Context c) throws IOException {
        Map<String, JSONObject> known = together(c);
        int before = known.size();
        if (add(known, Updater.fetchText(address)) == 0) throw new IOException("the list looks wrong");
        JSONArray versions = new JSONArray();
        for (JSONObject o : known.values()) versions.put(o);
        byte[] now;
        try {
            now = new JSONObject().put("versions", versions).toString().getBytes("UTF-8");
        } catch (JSONException never) {
            throw new IOException(never);
        }
        File f = new File(c.getFilesDir(), FILE), part = new File(c.getFilesDir(), FILE + ".part");
        FileOutputStream out = new FileOutputStream(part);
        try {
            out.write(now);
            out.getFD().sync();
        } finally {
            out.close();
        }
        if (!part.renameTo(f)) throw new IOException("couldn't save the list");
        return known.size() - before;
    }

    private static Map<String, JSONObject> together(Context c) {
        Map<String, JSONObject> all = new HashMap<String, JSONObject>();
        try {
            add(all, text(c.getResources().openRawResource(R.raw.whatsnew)));
        } catch (IOException missing) {
            // The saved file may still have it.
        }
        try {
            // Later words from GitHub win over those that came with the app.
            add(all, text(new FileInputStream(new File(c.getFilesDir(), FILE))));
        } catch (IOException notSavedYet) {
            // The list that came with the app is there.
        }
        return all;
    }

    private static int add(Map<String, JSONObject> all, String text) {
        int added = 0;
        try {
            JSONArray versions = new JSONObject(text).getJSONArray("versions");
            for (int i = 0; i < versions.length(); i++) {
                JSONObject o = versions.optJSONObject(i);
                if (o == null || !o.optString("v").matches("\\d{1,4}\\.\\d{1,4}")) continue;
                all.put(o.optString("v"), o);
                added++;
            }
        } catch (JSONException damaged) {
            return added;
        }
        return added;
    }

    /** 0.9 is older than 0.10. */
    static int order(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        int first = Integer.parseInt(x[0]) - Integer.parseInt(y[0]);
        return first != 0 ? first : Integer.parseInt(x[1]) - Integer.parseInt(y[1]);
    }

    private static String text(InputStream in) throws IOException {
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            return out.toString("UTF-8");
        } finally {
            in.close();
        }
    }

    static String installed(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (Exception unknown) {
            return "0.0";
        }
    }

    // ---- What the person said ------------------------------------------------------------------

    private static SharedPreferences prefs(Context c) { return c.getSharedPreferences("news", Context.MODE_PRIVATE); }

    /** True once after an update, and never after the first install. */
    static boolean fresh(Context c) {
        String now = installed(c), seen = prefs(c).getString("seen", null);
        if (now.equals(seen)) return false;
        prefs(c).edit().putString("seen", now).apply();
        if (seen != null) return true;
        try {
            PackageInfo p = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return p.lastUpdateTime > p.firstInstallTime;
        } catch (Exception unknown) {
            return false;
        }
    }

    /** "works", "doesn't work", or null before an answer. */
    static String answer(Context c, String version, String test) { return prefs(c).getString(version + " " + test, null); }

    static void answer(Context c, String version, String test, boolean works) {
        String said = works ? "works" : "doesn't work";
        prefs(c).edit().putString(version + " " + test, said).apply();
        UsbLog.add("answer: " + version + " " + test + ": " + said);
    }

    /** All answers, for the log that a phone sends. */
    static String answers(Context c) {
        StringBuilder s = new StringBuilder();
        for (Map.Entry<String, ?> e : new java.util.TreeMap<String, Object>(prefs(c).getAll()).entrySet()) {
            if (e.getKey().indexOf(' ') > 0) s.append("  ").append(e.getKey()).append(": ").append(e.getValue()).append('\n');
        }
        return s.length() == 0 ? "  none yet\n" : s.toString();
    }
}
