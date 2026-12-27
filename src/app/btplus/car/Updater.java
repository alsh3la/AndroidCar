package app.btplus.car;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLException;
import javax.net.ssl.SSLSession;
import javax.net.ssl.SSLSocketFactory;

/**
 * Checks GitHub for a newer build of Bluetooth+ and installs it. The list and the APK are plain
 * files in the project's repository, so no account or service is needed, only internet on the unit.
 */
final class Updater {
    /** A small text file: version number, version name, APK address, then notes. */
    static final String MANIFEST = "https://raw.githubusercontent.com/alsh3la/AndroidCar/main/releases/update.txt";
    static final String APK_NAME = "update.apk";
    private static final int CONNECT_MS = 15000, READ_MS = 60000, LARGEST = 32 << 20;
    private static final Pattern GITHUB_FILE = Pattern.compile("https://github\\.com/([^/?#]+/[^/?#]+)/(?:blob|raw)/([^?#]+)(?:[?#].*)?");

    /** The addresses of the lists, which tests point at a local server. */
    private static String manifest = MANIFEST, backManifest = "https://raw.githubusercontent.com/alsh3la/AndroidCar/main/releases/back.txt";

    /** Asks Android's own check whether the certificate is for this site, in so many words, so that no system leaves it out. */
    private static final HostnameVerifier NAME = new HostnameVerifier() {
        @Override
        public boolean verify(String host, SSLSession session) {
            return HttpsURLConnection.getDefaultHostnameVerifier().verify(host, session);
        }
    };

    private Updater() {}

    interface Progress {
        void downloaded(int percent) throws IOException;
    }

    static final class Release {
        final int versionCode;
        final String versionName, apkUrl, notes;

        Release(int versionCode, String versionName, String apkUrl, String notes) {
            this.versionCode = versionCode;
            this.versionName = versionName;
            this.apkUrl = apkUrl;
            this.notes = notes;
        }
    }

    static int installedCode(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
        } catch (Exception e) {
            return 0;
        }
    }

    /** Blocking. Returns a newer release, null when up to date, or throws on a problem. */
    static Release check(Context c) throws IOException {
        Release r = read(manifest);
        return r.versionCode <= installedCode(c) ? null : r;
    }

    /** Blocking. The version to go back to from this one, or null when the list is about another. */
    static Release before(Context c) throws IOException {
        Release r = read(backManifest);
        return GoBack.fits(installedCode(c), r.versionCode) ? r : null;
    }

    private static Release read(String list) throws IOException {
        String[] lines = fetchText(list).split("\n", 4);
        if (lines.length < 3) throw new IOException("the update list looks wrong");
        int code;
        try {
            code = Integer.parseInt(lines[0].trim());
        } catch (NumberFormatException e) {
            throw new IOException("the update list looks wrong");
        }
        String url = lines[2].trim();
        if (!url.startsWith("https://") && list.startsWith("https://")) throw new IOException("the update address isn't safe");
        return new Release(code, lines[1].trim(), url, lines.length > 3 ? lines[3].trim() : "");
    }

    /** Blocking. Downloads the APK into the app's folder and returns it. */
    static File download(Context c, Release r, String name, Progress progress) throws IOException {
        File f = new File(c.getFilesDir(), name);
        File part = new File(c.getFilesDir(), name + ".part");
        download(r.apkUrl, part, LARGEST, progress);
        f.delete();
        if (!part.renameTo(f)) throw new IOException("couldn't save the download");
        return f;
    }

    /** Blocking. Writes what is at an address into a file. */
    static void download(String url, File to, long largest, Progress progress) throws IOException {
        URLConnection u = open(url);
        long total = u.getContentLength();
        InputStream in = u.getInputStream();
        FileOutputStream out = new FileOutputStream(to);
        try {
            byte[] b = new byte[65536];
            long got = 0;
            int last = -1;
            for (int n; (n = in.read(b)) > 0; ) {
                out.write(b, 0, n);
                got += n;
                if (got > largest) throw new IOException("the file is too big");
                int pc = total > 0 ? (int) (got * 100 / total) : -1;
                if (progress != null && pc != last) {
                    progress.downloaded(pc);
                    last = pc;
                }
            }
            out.getFD().sync();
        } finally {
            out.close();
            in.close();
        }
        if (to.length() == 0) throw new IOException("the download was empty");
    }

    /** Blocking. Sends a short text. */
    static void post(String url, byte[] text) throws IOException {
        SSLSocketFactory newer = null;
        for (int turn = 0; ; turn++) {
            HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
            try {
                h.setConnectTimeout(CONNECT_MS);
                h.setReadTimeout(10000);
                if (h instanceof HttpsURLConnection && newer != null) {
                    ((HttpsURLConnection) h).setSSLSocketFactory(newer);
                    ((HttpsURLConnection) h).setHostnameVerifier(NAME);
                }
                h.setRequestMethod("POST");
                h.setDoOutput(true);
                h.setFixedLengthStreamingMode(text.length);
                h.setRequestProperty("Content-Type", "text/plain");
                h.getOutputStream().write(text);
                if (h.getResponseCode() / 100 != 2) throw new Refused(h.getResponseCode());
                return;
            } catch (SSLException unknown) {
                newer = Roots.factory();
                if (turn > 0 || newer == null) throw unknown;
            } finally {
                h.disconnect();
            }
        }
    }

    /** Blocking. Some bytes from the middle of a file. Fails when the server can only send all of it. */
    static byte[] part(String url, long from, int length) throws IOException {
        String at = direct(url), range = "bytes=" + from + "-" + (from + length - 1);
        URLConnection u;
        try {
            u = connect(at, "GET", 10000, null, range);
        } catch (SSLException unknown) {
            SSLSocketFactory newer = Roots.factory();
            if (newer == null) throw unknown;
            u = connect(at, "GET", 10000, newer, range);
        }
        try {
            if (!(u instanceof HttpURLConnection) || ((HttpURLConnection) u).getResponseCode() != 206) throw new IOException("no parts");
            byte[] b = new byte[length];
            new java.io.DataInputStream(u.getInputStream()).readFully(b);
            return b;
        } finally {
            if (u instanceof HttpURLConnection) ((HttpURLConnection) u).disconnect();
        }
    }

    /**
     * Opens Android's installer. Android itself asks to allow installs from Bluetooth+ the first
     * time, and refuses an APK that isn't signed with the same key as this one.
     */
    static void install(Context c, File apk) {
        Uri uri;
        if (Build.VERSION.SDK_INT >= 24) {
            uri = Uri.parse("content://" + c.getPackageName() + ".updates/" + apk.getName());
        } else {
            // Older installers only read plain files.
            apk.setReadable(true, false);
            uri = Uri.fromFile(apk);
        }
        c.startActivity(new Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    static String fetchText(String url) throws IOException {
        URLConnection u = open(url);
        InputStream in = u.getInputStream();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) {
                out.write(b, 0, n);
                if (out.size() > 1 << 20) throw new IOException("the update list is too big");
            }
        } finally {
            in.close();
        }
        return new String(out.toByteArray(), java.nio.charset.Charset.forName("UTF-8"));
    }

    private static URLConnection open(String url) throws IOException { return open(url, "GET", READ_MS); }

    /** Tries it as Android would, and once more with newer certificates when Android doesn't know the site's. */
    static URLConnection open(String url, String method, int readMs) throws IOException {
        String at = direct(url);
        try {
            return connect(at, method, readMs, null);
        } catch (SSLException unknown) {
            SSLSocketFactory newer = Roots.factory();
            if (newer == null) throw unknown;
            URLConnection u = connect(at, method, readMs, newer);
            UsbLog.add("newer certificates were needed for " + new URL(at).getHost());
            return u;
        }
    }

    private static URLConnection connect(String url, String method, int readMs, SSLSocketFactory newer) throws IOException { return connect(url, method, readMs, newer, null); }

    private static URLConnection connect(String url, String method, int readMs, SSLSocketFactory newer, String range) throws IOException {
        URLConnection u = new URL(url).openConnection();
        if (range != null) u.setRequestProperty("Range", range);
        u.setConnectTimeout(CONNECT_MS);
        u.setReadTimeout(readMs);
        if (u instanceof HttpsURLConnection && newer != null) {
            ((HttpsURLConnection) u).setSSLSocketFactory(newer);
            ((HttpsURLConnection) u).setHostnameVerifier(NAME);
        }
        if (u instanceof HttpURLConnection) {
            HttpURLConnection h = (HttpURLConnection) u;
            h.setRequestMethod(method);
            h.setInstanceFollowRedirects(true);
            int code = h.getResponseCode();
            if (code / 100 != 2) throw new Refused(code);
        }
        return u;
    }

    /** The link of a file's page on GitHub, as the browser shows it, becomes the link of the file itself. */
    static String direct(String url) {
        // Spaces and letters such as Arabic ones, as in a name that was typed by hand.
        url = Uri.encode(url, ":/?#[]@!$&'()*+,;=%");
        Matcher m = GITHUB_FILE.matcher(url);
        return m.matches() ? "https://raw.githubusercontent.com/" + m.group(1) + "/" + m.group(2) : url;
    }

    /** The server answered, but not with the file. */
    static final class Refused extends IOException {
        final int code;

        Refused(int code) {
            super("the server said " + code);
            this.code = code;
        }
    }
}
