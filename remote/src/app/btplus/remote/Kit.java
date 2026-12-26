package app.btplus.remote;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The looks: the same dark panels and round buttons as in the car. */
final class Kit {
    static final int BACK = 0xFF0E1217, PANEL = 0xFF19202A, RAISED = 0xFF263140, TEXT = 0xFFF1F4F7, SOFT = 0xFFA3AFBD, ACCENT = 0xFF7CC4FF, ON_ACCENT = 0xFF0E1217;
    static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT, WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    final Context context;
    private final float density;

    Kit(Context c) {
        context = c;
        density = c.getResources().getDisplayMetrics().density;
    }

    int dp(float size) { return Math.round(size * density); }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(context);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(context);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    TextView text(String words, float size, int color, boolean strong) {
        TextView t = new TextView(context);
        t.setText(words);
        t.setTextSize(size);
        t.setTextColor(color);
        if (strong) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        return t;
    }

    static void oneLine(TextView t) {
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
    }

    GradientDrawable round(int color, float corner) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(corner));
        return d;
    }

    Drawable touch(int color, float corner) {
        return new RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), round(color, corner), round(0xFFFFFFFF, corner));
    }

    TextView button(String words, boolean main, View.OnClickListener l) {
        TextView t = text(words, 16, main ? ON_ACCENT : TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_GRAVITY);
        t.setMinHeight(dp(48));
        t.setPadding(dp(18), dp(8), dp(18), dp(8));
        t.setBackground(touch(main ? ACCENT : RAISED, 24));
        t.setOnClickListener(l);
        t.setFocusable(true);
        return t;
    }

    EditText field(String hint) {
        EditText e = new EditText(context);
        e.setHint(hint);
        e.setTextSize(17);
        e.setTextColor(TEXT);
        e.setHintTextColor(SOFT);
        e.setBackground(round(PANEL, 16));
        e.setPadding(dp(16), dp(12), dp(16), dp(12));
        e.setMinHeight(dp(52));
        e.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        return e;
    }

    LinearLayout.LayoutParams at(int w, int h, float top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = dp(top);
        return p;
    }

    LinearLayout.LayoutParams wide(float top) { return at(FILL, WRAP, top); }

    LinearLayout.LayoutParams share(float start) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, WRAP, 1);
        p.setMarginStart(dp(start));
        return p;
    }
}
