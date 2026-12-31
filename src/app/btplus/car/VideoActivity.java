package app.btplus.car;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.webkit.WebChromeClient;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Plays guests' videos with YouTube's own embedded player, one after another. Nobody signs in, so nothing can sign out.
 * The page is docs/w/index.html. It gets orders through its address and "car", and answers with its title.
 */
public final class VideoActivity extends Activity {
    static final String PAGE = "https://alsh3la.github.io/AndroidCar/w/";
    private static final String VIDEOS = "videos", SEARCH = "search", FROM = "from";
    private static final long LOOK_MS = 1000;

    /** The one on the screen or behind another app, or null. */
    private static VideoActivity open;

    private final Handler main = new Handler(Looper.getMainLooper());
    private Look look;
    private WebView web;
    private TextView title;
    private IconButton before, after, other;
    private String video;
    /** Another video joined from the page of guest mode, so it plays on when this is in front again. */
    private boolean goOn;
    private boolean held, searching;

    private final Runnable watch = new Runnable() {
        @Override
        public void run() {
            // Nothing plays for the driver on the road, or over a call.
            boolean road = Speed.now(VideoActivity.this) > 5, stop = road || BtLink.get().inCall();
            if (stop) {
                tell("pause()");
                title.setText(Words.of(road ? "Videos are for when you're parked." : "Not during a call."));
            }
            held = stop;
            main.postDelayed(this, LOOK_MS);
        }
    };

    private static String join(java.util.List<String> all) {
        StringBuilder s = new StringBuilder();
        for (String v : all) s.append(s.length() == 0 ? "" : ",").append(v);
        return s.toString();
    }

    static void play(Context c, java.util.List<String> videos, int from) {
        c.startActivity(new Intent(c, VideoActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(VIDEOS, join(videos)).putExtra(FROM, from));
    }

    static void search(Context c, String words) {
        c.startActivity(new Intent(c, VideoActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(SEARCH, words));
    }

    /** Puts a video after those that already play. Without any, it plays now. */
    static void add(Context c, java.util.List<String> videos) {
        if (open == null || open.video == null) {
            play(c, videos, 0);
            return;
        }
        for (String v : videos) open.tell("add('" + v + "')");
        open.goOn = true;
        c.startActivity(new Intent(c, VideoActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Words.load(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        look = new Look(this);
        LinearLayout all = look.column();
        all.setBackgroundColor(0xFF000000);
        LinearLayout bar = look.row();
        bar.setPadding(look.px(14), look.px(6), look.px(14), look.px(6));
        bar.addView(button(Signs.CLOSE, "Close", new View.OnClickListener() {
            @Override
            public void onClick(View v) { finish(); }
        }));
        title = look.text(Words.of("Loading…"), 21, Look.TEXT, true);
        Look.oneLine(title);
        LinearLayout.LayoutParams wide = new LinearLayout.LayoutParams(0, Look.WRAP, 1);
        wide.setMargins(look.px(14), 0, look.px(14), 0);
        bar.addView(title, wide);
        other = button(Signs.GO, "Open in another app", new View.OnClickListener() {
            @Override
            public void onClick(View v) { elsewhere(); }
        });
        before = button(Signs.PREVIOUS, "Previous", new View.OnClickListener() {
            @Override
            public void onClick(View v) { tell("step(-1)"); }
        });
        after = button(Signs.NEXT, "Next", new View.OnClickListener() {
            @Override
            public void onClick(View v) { tell("step(1)"); }
        });
        // The video waits here, and more can be added from there.
        bar.addView(button(Signs.PERSON, "Guest mode", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(VideoActivity.this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        }));
        bar.addView(other);
        bar.addView(before);
        bar.addView(after);
        all.addView(bar, look.wide(0));
        try {
            web = web();
            all.addView(web, look.fillBelow(0));
        } catch (RuntimeException noWebView) {
            UsbLog.add("video player: no web view, " + noWebView.getClass().getSimpleName());
            title.setText(Words.of("This unit can't show web pages. Choose another app for videos."));
        }
        setContentView(all);
        open = this;
        ask(getIntent());
    }

    private IconButton button(int sign, String name, View.OnClickListener does) {
        IconButton b = new IconButton(this, sign, Words.of(name), 0x24FFFFFF, Look.TEXT);
        b.setOnClickListener(does);
        b.setLayoutParams(look.at(look.px(56), look.px(56), 0, 0, 8));
        return b;
    }

    @SuppressLint("SetJavaScriptEnabled")
    private WebView web() {
        WebView w = new WebView(this);
        w.setBackgroundColor(0xFF000000);
        WebSettings s = w.getSettings();
        s.setJavaScriptEnabled(true);
        s.setDomStorageEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        w.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, String url) { return !ours(Uri.parse(url)); }

            @Override
            public void onReceivedError(WebView v, int code, String why, String url) {
                if (url == null || !url.startsWith(PAGE)) return;
                UsbLog.add("video player: page not loaded, " + code);
                v.loadUrl("about:blank");
                title.setText(Words.of("No internet. Check your hotspot."));
            }
        });
        w.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onReceivedTitle(WebView v, String s) { heard(s); }
        });
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("Chrome/([\\d.]+)").matcher(String.valueOf(s.getUserAgentString()));
        UsbLog.add("video player: web view " + (m.find() ? m.group(1) : "unknown"));
        return w;
    }

    /** Only the player's page and YouTube open here. */
    static boolean ours(Uri u) {
        String host = u.getHost();
        return "https".equals(u.getScheme()) && host != null
                && (u.toString().startsWith(PAGE) || host.equals("youtube.com") || host.endsWith(".youtube.com"));
    }

    private void ask(Intent i) {
        String videos = i.getStringExtra(VIDEOS), words = i.getStringExtra(SEARCH);
        if (web == null || videos == null && words == null) return;
        video = null;
        searching = words != null;
        String to = PAGE + "?" + System.currentTimeMillis() + "#l=" + (Words.arabic() ? "ar" : "en")
                + (words != null ? "&q=" + Uri.encode(words) : "&v=" + videos + "&t=" + i.getIntExtra(FROM, 0));
        title.setText(Words.of("Loading…"));
        steps(1, 1);
        web.loadUrl(to);
    }

    /** Asking about every app takes a moment, so only once. */
    private boolean others() {
        if (others == null) others = Players.all(this).size() > 1;
        return others;
    }

    private Boolean others;

    private void steps(int at, int count) {
        before.setVisibility(count > 1 ? View.VISIBLE : View.GONE);
        after.setVisibility(count > 1 ? View.VISIBLE : View.GONE);
        before.setEnabled(at > 1);
        after.setEnabled(at < count);
        before.setAlpha(at > 1 ? 1 : 0.4f);
        after.setAlpha(at < count ? 1 : 0.4f);
        other.setVisibility(video != null && others() ? View.VISIBLE : View.GONE);
    }

    /** The page's title: what plays, or what went wrong. */
    private void heard(String s) {
        if (s == null) return;
        if (s.startsWith("bt+!|")) {
            UsbLog.add("video player: problem " + s.substring(5).replaceAll("[^a-z0-9]", ""));
            return;
        }
        if (!s.startsWith("bt+|")) return;
        String[] p = s.split("\\|", 5);
        if (p.length < 5 || !p[1].matches("\\d{1,3}") || !p[2].matches("\\d{1,3}")) return;
        int at = Integer.parseInt(p[1]), count = Integer.parseInt(p[2]);
        video = p[3].matches("[A-Za-z0-9_-]{11}") ? p[3] : null;
        steps(at, count);
        if (!held) title.setText((count > 1 ? at + " / " + count + "   " : "") + (p[4].isEmpty() ? Words.of("Loading…") : "\u2068" + p[4] + "\u2069"));
    }

    private void tell(String order) { if (web != null) web.evaluateJavascript("window.car&&car." + order, null); }

    private void elsewhere() {
        final String v = video;
        if (v == null) return;
        final java.util.List<String> all = Players.all(this);
        all.remove(Players.OWN);
        String[] names = new String[all.size()];
        for (int i = 0; i < names.length; i++) names[i] = Players.name(this, all.get(i));
        new android.app.AlertDialog.Builder(this).setTitle(Words.of("Open in another app")).setItems(names, new android.content.DialogInterface.OnClickListener() {
            @Override
            public void onClick(android.content.DialogInterface d, int i) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/watch?v=" + v)).setPackage(all.get(i)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                    finish();
                } catch (RuntimeException refused) {
                    title.setText(Words.of("This app didn't open. Choose another one."));
                }
            }
        }).show();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        ask(i);
    }

    @Override
    protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        if (web != null) web.onResume();
        if (goOn) tell("play()");
        goOn = false;
        main.removeCallbacks(watch);
        main.post(watch);
        // After the page behind has let go of the GPS.
        main.postDelayed(gps, 3000);
    }

    private final Runnable gps = new Runnable() {
        @Override
        public void run() { Speed.listen(VideoActivity.this, true); }
    };

    @Override
    protected void onPause() {
        tell("pause()");
        main.removeCallbacks(watch);
        main.removeCallbacks(gps);
        Speed.listen(this, false);
        if (web != null) web.onPause();
        super.onPause();
    }

    @Override
    public void onBackPressed() {
        if (searching && web != null && web.canGoBack()) web.goBack();
        else super.onBackPressed();
    }

    @Override
    protected void onDestroy() {
        if (open == this) open = null;
        main.removeCallbacksAndMessages(null);
        if (web != null) {
            ((android.view.ViewGroup) web.getParent()).removeView(web);
            web.destroy();
            web = null;
        }
        super.onDestroy();
    }
}
