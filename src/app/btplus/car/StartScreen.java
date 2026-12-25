package app.btplus.car;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Date;
import java.util.Locale;

/** The animation when the car starts. It is drawn on a screen of 1024 by 600 and scaled to the real one. */
final class StartScreen extends View {
    static final int OFF = 0, GAUGE = 1, SMOKE = 2, TURNS = 3;
    static final String[] NAMES = {"Off", "Gauge sweep", "Grim smoke", "Take turns"};

    interface Listener {
        /** The greeting appears now. */
        void greets();
        void over();
    }

    private static final int LENGTH_MS = 2900, HOLD_MS = 600;
    private static final int LINE = 0xFF1D3550, BLUE = 0xFF4DB5FF, PALE = 0xFF8FC9F5, RED = 0xFFE2382D;
    private static final Typeface STRONG = Typeface.create("sans-serif", Typeface.BOLD), HEAVY = Typeface.create("sans-serif-black", Typeface.NORMAL),
            MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL), PLAIN = Typeface.create("sans-serif", Typeface.NORMAL);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final Listener listener;
    private final boolean gauge;
    private final String clock, day, weather, sky, greeting, line;
    private final float dayPart, weatherPart;
    private Bitmap blue, grey, red;
    private long start = -1;
    private boolean greeted, over;
    /** For the tests: one moment, from 0 to 1. */
    float still = -1;

    static int style(Context c) {
        int s = c.getSharedPreferences("welcome", Context.MODE_PRIVATE).getInt("start", TURNS);
        return s >= 0 && s < NAMES.length ? s : TURNS;
    }

    static void setStyle(Context c, int s) { c.getSharedPreferences("welcome", Context.MODE_PRIVATE).edit().putInt("start", s).apply(); }

    /** Plays over everything on this screen, or returns null when it is turned off. */
    static StartScreen play(Context c, FrameLayout screen, Listener l) {
        int s = style(c);
        if (s == OFF) return null;
        boolean gauge = s == GAUGE;
        if (s == TURNS) {
            gauge = !c.getSharedPreferences("welcome", Context.MODE_PRIVATE).getBoolean("lastGauge", false);
            c.getSharedPreferences("welcome", Context.MODE_PRIVATE).edit().putBoolean("lastGauge", gauge).apply();
        }
        StartScreen v = new StartScreen(c, gauge, l);
        // Under the shade of the night mode, which comes last.
        screen.addView(v, Math.max(0, screen.getChildCount() - 1), new FrameLayout.LayoutParams(Look.FILL, Look.FILL));
        return v;
    }

    private StartScreen(Context c, boolean gauge, Listener l) {
        super(c);
        this.gauge = gauge;
        listener = l;
        Calendar now = Calendar.getInstance();
        clock = DrivePage.clock(c);
        dayPart = (now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE)) / 1440f;
        Locale words = Words.arabic() ? new Locale("ar") : Locale.ENGLISH;
        day = new SimpleDateFormat("EEEE", words).format(new Date()).toUpperCase(words);
        String name = WelcomeScreen.name(c);
        greeting = WelcomeScreen.greeting() + (name.isEmpty() ? "" : (Words.arabic() ? "، " : ", ") + name);
        String t = Today.degrees(c);
        if (t == null) {
            // Without weather, the second dial shows the date.
            weather = "" + now.get(Calendar.DAY_OF_MONTH);
            sky = new SimpleDateFormat("MMMM", words).format(new Date()).toUpperCase(words);
            weatherPart = now.get(Calendar.DAY_OF_MONTH) / (float) now.getActualMaximum(Calendar.DAY_OF_MONTH);
        } else {
            weather = t;
            sky = Today.sky(c).toUpperCase(words);
            float d = 0;
            try {
                d = Float.parseFloat(t.replaceAll("[^0-9-]", ""));
            } catch (NumberFormatException unusual) {
                // The dial stays empty.
            }
            // More than 60 can only be Fahrenheit.
            weatherPart = Math.max(0, Math.min(1, d / (d > 60 ? 120 : 50)));
        }
        line = greeting + "   " + clock + (t == null ? "" : "   " + t + " " + Today.sky(c));
        setContentDescription(Words.of("Skip the animation"));
        setOnClickListener(new OnClickListener() {
            @Override
            public void onClick(View v) { finish(); }
        });
    }

    boolean showing() { return !over; }

    /** Ends early, and goes on with what comes after it. */
    private void finish() {
        if (over) return;
        greet();
        hide();
        listener.over();
    }

    /** Ends without anything after it, such as for a call. */
    void hide() {
        over = true;
        if (getParent() != null) ((ViewGroup) getParent()).removeView(this);
        blue = grey = red = null;
    }

    private void greet() {
        if (greeted) return;
        greeted = true;
        listener.greets();
    }

    private final Runnable end = new Runnable() {
        @Override
        public void run() { finish(); }
    };

    private final Runnable greets = new Runnable() {
        @Override
        public void run() { if (!over) greet(); }
    };

    private void begin() {
        start = SystemClock.uptimeMillis();
        postDelayed(greets, LENGTH_MS * 82 / 100);
        postDelayed(end, LENGTH_MS + HOLD_MS);
    }

    private final Runnable late = new Runnable() {
        @Override
        public void run() { if (!over && start < 0) begin(); }
    };

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        // It ends also when the screen is off and nothing is drawn.
        postDelayed(late, 1500);
    }

    @Override
    protected void onDraw(Canvas c) {
        c.drawColor(0xFF05080D);
        if (over) return;
        float t = still;
        if (t < 0) {
            // The clock starts with the first picture, because a unit that has just started is slow to show it.
            if (start < 0) begin();
            t = Motion.on(getContext()) ? Math.min(1, (SystemClock.uptimeMillis() - start) / (float) LENGTH_MS) : 1;
            if (t < 1) postInvalidateOnAnimation();
        }
        float s = Math.min(getWidth() / 1024f, getHeight() / 600f);
        c.save();
        c.translate((getWidth() - 1024 * s) / 2, (getHeight() - 600 * s) / 2);
        c.scale(s, s);
        if (gauge) gauge(c, t);
        else smoke(c, t);
        c.restore();
    }

    // ---- Gauge sweep -----------------------------------------------------------------------

    private void gauge(Canvas c, float t) {
        float on = part(t, 0, .14f), v = t < .42f ? part(t, .1f, .42f) : 1 - part(t, .42f, .68f), end = part(t, .68f, .88f);
        float x = 512, y = 300, r = 215;
        if (blue == null) blue = blob(0x2878C8);
        glow(c, blue, x, y, 330, .3f * on);
        arc(c, x, y, r + 16, 6, 0, 1, LINE, on);
        arc(c, x, y, r + 16, 6, 0, Math.max(v, end), BLUE, on);
        arc(c, x, y, r + 26, 6, .875f, 1, RED, on);
        for (int i = 0; i <= 48; i++) {
            boolean big = i % 6 == 0;
            float at = i / 48f, inner = r - (big ? 28 : i % 2 == 1 ? 8 : 14);
            stroke(i >= 42 ? 0xFFFF6A5E : at <= v + .001f ? 0xFFFFFFFF : 0xFF6D8093, big ? 5 : 2, on);
            line(c, x, y, angle(at), r, inner);
        }
        for (int i = 0; i <= 8; i++) {
            double a = angle(i / 8f);
            words(c, "" + i * 30, x + (float) Math.cos(a) * (r - 50), y + (float) Math.sin(a) * (r - 50), 20, 0xFFC5D3DF, on * (1 - end * .45f), 0, MEDIUM);
        }
        float needle = on * (1 - part(t, .64f, .76f));
        if (needle > 0) {
            double a = angle(v);
            paint.setStrokeCap(Paint.Cap.ROUND);
            // Wider and fainter lines under the needle make it glow.
            for (int w = 31; w >= 7; w -= 8) {
                stroke(0xFFFF4A3D, w, w == 7 ? needle : needle * .13f);
                line(c, x, y, a, 0, r - 34);
            }
            paint.setStrokeCap(Paint.Cap.BUTT);
            fill(0xFF17222E, needle);
            c.drawCircle(x, y, 24, paint);
        }
        words(c, "GRIM", x, y - 6, 76, 0xFFFFFFFF, end, 6, STRONG);
        words(c, "ACCORD 2008", x, y + 56, 21, PALE, part(t, .76f, .92f), 4, MEDIUM);
        float s = part(t, .72f, .95f);
        dial(c, 140, y, clock, day, s, s * dayPart);
        dial(c, 884, y, weather, sky, s, s * weatherPart);
        words(c, greeting, x, 552, 28, 0xFFFFFFFF, part(t, .82f, 1), 1, PLAIN);
    }

    private static double angle(float part) { return Math.PI * (.75 + 1.5 * part); }

    private void arc(Canvas c, float x, float y, float r, float width, float from, float to, int color, float alpha) {
        if (to <= from) return;
        stroke(color, width, alpha);
        box.set(x - r, y - r, x + r, y + r);
        c.drawArc(box, 135 + 270 * from, 270 * (to - from), false, paint);
    }

    private void dial(Canvas c, float x, float y, String big, String small, float alpha, float part) {
        if (alpha <= 0) return;
        stroke(LINE, 4, alpha);
        c.drawCircle(x, y, 88, paint);
        stroke(BLUE, 4, alpha);
        box.set(x - 88, y - 88, x + 88, y + 88);
        c.drawArc(box, -90, 360 * part, false, paint);
        words(c, big, x, y - 8, 42, 0xFFFFFFFF, alpha, 0, STRONG, 160);
        words(c, small, x, y + 32, 19, PALE, alpha, 1, MEDIUM, 142);
    }

    // ---- Grim smoke ------------------------------------------------------------------------

    private void smoke(Canvas c, float t) {
        if (grey == null) {
            grey = blob(0x5F7D9B);
            red = blob(0xBE322D);
        }
        float x = 512, f = part(t, 0, .3f) * (1 - part(t, .75f, 1) * .55f);
        for (int i = 0; i < 22; i++) {
            float q = i * .618f % 1, px = q * 1024 + (float) Math.sin(t * 4 + i) * 50;
            float py = 330 + (float) Math.sin(i * 2.3) * 120 - t * 70 * (1 + i % 3);
            glow(c, i % 4 == 0 ? red : grey, px, py, 130 + i % 5 * 25, .17f * f);
        }
        float[] at = {-235, -75, 48, 190};
        float p = part(t, .58f, .82f), light = x - 420 + p * 840;
        for (int i = 0; i < 4; i++) {
            float a = part(t, .18f + i * .09f, .42f + i * .09f);
            Shader passing = p <= 0 || p >= 1 ? null : new LinearGradient(light - 90, 0, light + 90, 0,
                    new int[]{0xFFFFFFFF, 0xFFFF6A58, 0xFFFFFFFF}, null, Shader.TileMode.CLAMP);
            paint.setShader(passing);
            words(c, "GRIM".substring(i, i + 1), x + at[i], 270 + (1 - a) * 60, 190, 0xFFFFFFFF, a, 0, HEAVY);
            paint.setShader(null);
        }
        float w = 640 * part(t, .5f, .78f);
        fill(RED, 1);
        c.drawRect(x - w / 2, 392, x + w / 2, 397, paint);
        words(c, "ACCORD 2008", x, 440, 32, 0xFFD5DFE8, part(t, .68f, .88f), 10, MEDIUM);
        words(c, line, x, 520, 26, 0xFFA9B8C6, part(t, .8f, 1), 1, PLAIN);
    }

    // ---- Parts -----------------------------------------------------------------------------

    /** How far a step is that lasts from one moment to another, slow at both ends. */
    private static float part(float t, float from, float to) {
        float v = Math.max(0, Math.min(1, (t - from) / (to - from)));
        return v * v * (3 - 2 * v);
    }

    private static int alpha(float a) { return Math.round(255 * Math.max(0, Math.min(1, a))); }

    private void stroke(int color, float width, float a) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(width);
        paint.setColor(color);
        paint.setAlpha(alpha(a));
    }

    private void fill(int color, float a) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        paint.setAlpha(alpha(a));
    }

    private void line(Canvas c, float x, float y, double a, float from, float to) {
        float dx = (float) Math.cos(a), dy = (float) Math.sin(a);
        c.drawLine(x + dx * from, y + dy * from, x + dx * to, y + dy * to, paint);
    }

    /** One small soft spot, drawn larger many times: much lighter than a new gradient each time. */
    private static Bitmap blob(int rgb) {
        Bitmap b = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888);
        Paint p = new Paint();
        p.setShader(new RadialGradient(48, 48, 48, 0xFF000000 | rgb, rgb, Shader.TileMode.CLAMP));
        new Canvas(b).drawRect(0, 0, 96, 96, p);
        return b;
    }

    private void glow(Canvas c, Bitmap b, float x, float y, float r, float a) {
        if (a <= 0) return;
        fill(0xFFFFFFFF, a);
        box.set(x - r, y - r, x + r, y + r);
        c.drawBitmap(b, null, box, paint);
    }

    private void words(Canvas c, String s, float x, float y, float size, int color, float a, float gap, Typeface face) {
        words(c, s, x, y, size, color, a, gap, face, 960);
    }

    private void words(Canvas c, String s, float x, float y, float size, int color, float a, float gap, Typeface face, float most) {
        if (a <= 0) return;
        fill(color, a);
        paint.setTypeface(face);
        paint.setTextSize(size);
        paint.setTextAlign(Paint.Align.CENTER);
        // Space between Arabic letters would tear them apart.
        boolean arabic = false;
        for (int i = 0; i < s.length(); i++) arabic |= s.charAt(i) >= 0x590 && s.charAt(i) < 0x900;
        paint.setLetterSpacing(arabic ? 0 : gap / size);
        float w = paint.measureText(s);
        if (w > most) paint.setTextSize(size * most / w);
        // The space after the last letter doesn't count.
        c.drawText(s, x + (arabic ? 0 : gap / 2), y - (paint.ascent() + paint.descent()) / 2, paint);
        paint.setLetterSpacing(0);
    }
}
