package app.btplus.car;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * What opens when Bluetooth+ keeps closing right after its start. It runs in a process of its own
 * and uses as little of the app as it can, so that it still opens.
 */
public final class RescueActivity extends Activity {
    private TextView note;
    private Button back, newer;
    private Updater.Release release;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        Words.load(this);
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setGravity(Gravity.CENTER);
        page.setPadding(40, 30, 40, 30);
        page.addView(text(Words.of("Bluetooth+ closed by itself three times"), 28));
        page.addView(text(Words.of("You can go back to the version before. Your settings stay."), 20));
        back = button(new View.OnClickListener() {
            @Override
            public void onClick(View v) { install(true); }
        });
        newer = button(new View.OnClickListener() {
            @Override
            public void onClick(View v) { install(false); }
        });
        Button again = button(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Starts.fine(RescueActivity.this);
                startActivity(new Intent(RescueActivity.this, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                finish();
            }
        });
        again.setText(Words.of("Try again"));
        again.setVisibility(View.VISIBLE);
        page.addView(back);
        page.addView(newer);
        page.addView(again);
        note = text(Words.of("Looking for other versions…"), 18);
        page.addView(note);
        ScrollView all = new ScrollView(this);
        all.setFillViewport(true);
        all.setBackgroundColor(0xFF101418);
        all.addView(page);
        setContentView(all);
        look();
    }

    private void look() {
        new Thread("rescue") {
            @Override
            public void run() {
                show(GoBack.ready(RescueActivity.this), null, false);
                String version = null;
                Updater.Release found = null;
                try {
                    found = Updater.check(RescueActivity.this);
                } catch (Exception offline) {
                    // What is already here can still be installed.
                }
                try {
                    version = GoBack.prepare(RescueActivity.this);
                } catch (Exception offline) {
                    version = GoBack.ready(RescueActivity.this);
                }
                show(version, found, true);
            }
        }.start();
    }

    private void show(final String version, final Updater.Release found, final boolean done) {
        runOnUiThread(new Runnable() {
            @Override
            public void run() {
                if (version != null) {
                    back.setText(Words.of("Go back to ") + version);
                    back.setVisibility(View.VISIBLE);
                }
                if (found != null) {
                    release = found;
                    newer.setText(Words.of("Install ") + found.versionName);
                    newer.setVisibility(View.VISIBLE);
                }
                if (done) note.setText(version == null && found == null ? Words.of("No other version is here. Connect the unit to the internet and open this page again.") : "");
            }
        });
    }

    private void install(final boolean older) {
        note.setText(Words.of("Downloading…"));
        new Thread("rescue") {
            @Override
            public void run() {
                String said = Words.of("Follow Android's installer to finish. If it asks, allow installs from Bluetooth+.");
                try {
                    // The next start is that of another version, so it counts from the beginning.
                    if (older) GoBack.install(RescueActivity.this);
                    else Updater.install(RescueActivity.this, Updater.download(RescueActivity.this, release, Updater.APK_NAME, null));
                    Starts.fine(RescueActivity.this);
                } catch (Exception e) {
                    said = Words.of("Couldn't download the update: ") + e.getMessage();
                }
                final String result = said;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() { note.setText(result); }
                });
            }
        }.start();
    }

    private TextView text(String words, int size) {
        TextView t = new TextView(this);
        t.setText(words);
        t.setTextSize(size);
        t.setTextColor(0xFFF2F4F6);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 10, 0, 10);
        return t;
    }

    private Button button(View.OnClickListener l) {
        Button b = new Button(this);
        b.setAllCaps(false);
        b.setTextSize(22);
        b.setMinWidth(420);
        b.setLayoutParams(new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        b.setVisibility(View.GONE);
        b.setOnClickListener(l);
        return b;
    }
}
