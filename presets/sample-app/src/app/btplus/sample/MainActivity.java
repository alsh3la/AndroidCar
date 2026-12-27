package app.btplus.sample;

import android.app.Activity;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;

/** Only shows that the installation from the presets worked. */
public final class MainActivity extends Activity {
    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        TextView t = new TextView(this);
        t.setText("It works. You can uninstall this sample.");
        t.setTextSize(26);
        t.setGravity(Gravity.CENTER);
        setContentView(t);
    }
}
