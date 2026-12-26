package app.btplus.car;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Colors, sizes and the plain building blocks that every screen shares. */
final class Look {
    /** The colors of the chosen theme, set each time a screen is built. */
    static int BACKGROUND = 0xFF0E1217, PANEL = 0xFF19202A, RAISED = 0xFF263140,
            TEXT = 0xFFF1F4F7, SOFT = 0xFFA3AFBC;
    static final int ON_ACCENT = 0xFF0E1217,
            ANSWER = 0xFF6FDC9A, HANG_UP = 0xFFFF7A6B;
    static final int[] ACCENTS = {0xFF7CC4FF, 0xFFFF7A6B, 0xFFFFBE55, 0xFF6FDC9A};
    static final String[] ACCENT_NAMES = {"Blue", "Red", "Amber", "Green"};
    /** The choice of color that means the theme's own one. */
    static final int THEME_ACCENT = -1;
    /** Corners so round that both ends of a button are half circles. */
    static final float PILL = 40;
    static final int FILL = ViewGroup.LayoutParams.MATCH_PARENT,
            WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    final Context context;
    final int accent;
    private final float unit, corners;

    Look(Context c) {
        context = c;
        Theme theme = Theme.now(c);
        BACKGROUND = theme.background;
        PANEL = theme.panel;
        RAISED = theme.raised;
        TEXT = theme.text;
        SOFT = theme.soft;
        corners = theme.corners;
        int choice = accentChoice(c);
        accent = choice == THEME_ACCENT ? theme.accent : ACCENTS[choice];
        // Sizes are drawn for 1024 x 576 and scaled to the real screen: these units often
        // report a wrong density.
        DisplayMetrics m = c.getResources().getDisplayMetrics();
        // The status bar takes a part of the height, more on some screens than on others.
        int id = c.getResources().getIdentifier("status_bar_height", "dimen", "android");
        int bar = id == 0 ? 0 : c.getResources().getDimensionPixelSize(id);
        unit = Math.min(m.widthPixels / 1024f, (m.heightPixels - bar) / 576f);
    }

    static int accentChoice(Context c) {
        int choice = c.getSharedPreferences("look", Context.MODE_PRIVATE).getInt("accent", THEME_ACCENT);
        return choice >= 0 && choice < ACCENTS.length ? choice : THEME_ACCENT;
    }

    int px(float size) { return Math.round(size * unit); }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(context);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(context);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    ScrollView scroll(View inside) {
        ScrollView s = new ScrollView(context);
        s.addView(inside, new FrameLayout.LayoutParams(FILL, WRAP));
        return s;
    }

    TextView text(String words, float size, int color, boolean strong) {
        return write(new TextView(context), words, size, color, strong);
    }

    /** One line that slides by when it is too long. */
    TextView sliding(float size, int color) {
        TextView t = write(new SlideText(context), "", size, color, true);
        oneLine(t);
        return t;
    }

    private TextView write(TextView t, String words, float size, int color, boolean strong) {
        t.setText(words);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * unit);
        // Follows the screen, not the first letter, so Arabic and English names line up.
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
        if (strong) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    static void center(TextView t) {
        t.setGravity(Gravity.CENTER);
        t.setTextAlignment(View.TEXT_ALIGNMENT_CENTER);
    }

    static void end(TextView t) {
        t.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        t.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_END);
    }

    /** For words that are looked at again and again: writing the same ones would lay out the page anew. */
    static void say(TextView t, CharSequence words) {
        if (!TextUtils.equals(t.getText(), words == null ? "" : words)) t.setText(words);
    }

    static void oneLine(TextView t) {
        // Not setSingleLine: it lays right-to-left text out far off to the side.
        t.setMaxLines(1);
        t.setEllipsize(TextUtils.TruncateAt.END);
    }

    TextView button(String words, boolean main) {
        TextView t = text(words, 22, main ? ON_ACCENT : TEXT, true);
        center(t);
        t.setPadding(px(28), 0, px(28), 0);
        t.setBackground(round(main ? accent : RAISED, PILL));
        return Press.on(t);
    }

    RippleDrawable round(int color, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius * corners * unit);
        return new RippleDrawable(ColorStateList.valueOf(Color.argb(60, 255, 255, 255)), d, d);
    }

    /** A see-through panel that takes on the color of whatever is behind it. */
    RippleDrawable card(float radius) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{0x2EFFFFFF, 0x14FFFFFF});
        d.setCornerRadius(radius * corners * unit);
        d.setStroke(Math.max(1, px(1)), 0x1AFFFFFF);
        GradientDrawable mask = new GradientDrawable();
        mask.setColor(0xFFFFFFFF);
        mask.setCornerRadius(radius * corners * unit);
        return new RippleDrawable(ColorStateList.valueOf(0x3CFFFFFF), d, mask);
    }

    /** Puts a sign before the words of a button. */
    TextView sign(TextView t, int sign, float size) {
        t.setCompoundDrawablesRelativeWithIntrinsicBounds(SignIcon.alone(sign, t.getCurrentTextColor(), px(size)), null, null, null);
        t.setCompoundDrawablePadding(px(10));
        return t;
    }

    /** One line of a list of settings: words with a note under them, and the control at the end. */
    LinearLayout setting(String title, TextView note, View... controls) {
        LinearLayout r = row(), words = column();
        words.addView(text(title, 24, TEXT, true), wide(0));
        if (note != null) words.addView(note, wide(2));
        r.addView(words, new LinearLayout.LayoutParams(0, WRAP, 1));
        r.setMinimumHeight(px(64));
        if (controls.length == 1 && controls[0] instanceof Toggle) {
            // The whole line is easier to hit than the switch alone.
            final View only = controls[0];
            r.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) { only.performClick(); }
            });
        }
        for (View v : controls) r.addView(v, v instanceof Toggle ? at(px(86), px(60), 0, 16, 0) : at(WRAP, px(60), 0, 12, 0));
        return r;
    }

    static void put(TextView t, String words) {
        say(t, words);
        t.setVisibility(TextUtils.isEmpty(words) ? View.GONE : View.VISIBLE);
    }

    /** Start and end are left and right in English, and the other way round in Arabic. */
    LinearLayout.LayoutParams at(int w, int h, float top, float start, float end) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.topMargin = px(top);
        p.setMarginStart(px(start));
        p.setMarginEnd(px(end));
        return p;
    }

    LinearLayout.LayoutParams wide(float top) { return at(FILL, WRAP, top, 0, 0); }

    LinearLayout.LayoutParams fillBelow(float top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(FILL, 0, 1);
        p.topMargin = px(top);
        return p;
    }

    /** A button in a color of its own, such as Answer. */
    TextView button(String words, int color) {
        TextView t = button(words, true);
        t.setBackground(round(color, PILL));
        return t;
    }
}
