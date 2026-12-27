package app.btplus.car;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Calendar;

/** The clock of the Home page, in one of several styles. Drawn again only when the minute changes. */
final class ClockFace extends View {
    static final int BOLD = 0, THIN = 1, FLIP = 2, GAUGE = 3, DIAL = 4;
    static final String[] NAMES = {"Bold", "Thin", "Flip cards", "Accord gauge", "Dial"};

    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL),
            LIGHT = Typeface.create("sans-serif-thin", Typeface.NORMAL),
            NARROW = Typeface.create("sans-serif-condensed", Typeface.BOLD);

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final int style, accent;
    /** From the store, or null for one of the app's own. */
    private final ClockDesign design;
    private Calendar now;
    private String shown = "";
    private int minutes;

    ClockFace(Context c, int style, int accent) { this(c, style, null, accent); }

    ClockFace(Context c, ClockDesign design, int accent) { this(c, BOLD, design, accent); }

    private ClockFace(Context c, int style, ClockDesign design, int accent) {
        super(c);
        this.design = design;
        this.style = style;
        this.accent = accent;
        tick();
    }

    /** The clock that was chosen last. */
    static ClockFace chosen(Context c, int accent) {
        ClockDesign d = ClockDesign.chosen(c);
        return d != null ? new ClockFace(c, d, accent) : new ClockFace(c, style(c), accent);
    }

    /** Whether it is about as wide as high, so the date goes beside it. */
    boolean round() { return design != null ? design.round() : round(style); }

    /** How high the Home page makes one that isn't round. */
    int height() { return design != null || style == FLIP ? 134 : 120; }

    static int style(Context c) {
        int s = c.getSharedPreferences("look", Context.MODE_PRIVATE).getInt("clock", BOLD);
        return s >= 0 && s < NAMES.length ? s : BOLD;
    }

    static void setStyle(Context c, int style) {
        c.getSharedPreferences("look", Context.MODE_PRIVATE).edit().putInt("clock", style).apply();
        ClockDesign.choose(c, null);
    }

    private static boolean round(int style) { return style == GAUGE || style == DIAL; }

    /** Shows every style as it looks now: the app's own, then those from the store. */
    static void choose(final Context c, final Look look, final Runnable chosen, final Runnable store) {
        final java.util.List<ClockDesign> more = ClockDesign.kept(c);
        ClockDesign shows = ClockDesign.chosen(c);
        int count = NAMES.length + more.size();
        LinearLayout all = look.column();
        all.setPadding(look.px(20), look.px(16), look.px(20), look.px(8));
        final AlertDialog d = new AlertDialog.Builder(c).setTitle(Words.of("Clock style")).setView(look.scroll(all))
                .setNegativeButton(Words.of("Cancel"), null)
                .setPositiveButton(Words.of("More in Grim-Store"), new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) { store.run(); }
                }).create();
        LinearLayout line = null;
        for (int i = 0; i < count; i++) {
            if (i % 3 == 0) all.addView(line = look.row(), look.wide(i == 0 ? 0 : 12));
            final int style = i;
            final ClockDesign design = i < NAMES.length ? null : more.get(i - NAMES.length);
            boolean on = design == null ? shows == null && i == style(c) : shows != null && shows.id.equals(design.id);
            String called = design == null ? Words.of(NAMES[i]) : design.name;
            LinearLayout t = look.column();
            t.setGravity(Gravity.CENTER_HORIZONTAL);
            int pad = look.px(10);
            t.setPadding(pad, pad, pad, pad);
            t.setBackground(look.round(on ? Look.RAISED : Look.PANEL, 16));
            t.addView(design == null ? new ClockFace(c, i, look.accent) : new ClockFace(c, design, look.accent), look.at(look.px(150), look.px(112), 0, 0, 0));
            TextView name = look.text(called, 19, on ? look.accent : Look.TEXT, true);
            Look.oneLine(name);
            Look.center(name);
            t.addView(name, look.wide(6));
            t.setContentDescription(called);
            t.setOnClickListener(new OnClickListener() {
                @Override
                public void onClick(View v) {
                    if (design == null) setStyle(c, style);
                    else ClockDesign.choose(c, design.id);
                    d.dismiss();
                    chosen.run();
                }
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, Look.WRAP, 1);
            p.setMarginStart(i % 3 == 0 ? 0 : look.px(12));
            line.addView(t, p);
        }
        // Keeps the last line as wide as the others.
        for (int i = count; i % 3 != 0; i++) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, 1, 1);
            p.setMarginStart(look.px(12));
            line.addView(new View(c), p);
        }
        d.show();
    }

    /** Called every second. */
    void tick() {
        String time = DrivePage.clock(getContext());
        if (time.equals(shown)) return;
        shown = time;
        now = Calendar.getInstance();
        minutes = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        setContentDescription(time);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight();
        if (design != null) {
            design.draw(c, w, h, now, shown, accent, fromRight());
            return;
        }
        paint.setShader(null);
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setTextAlign(Paint.Align.CENTER);
        if (style == FLIP) flip(c, w, h);
        else if (round(style)) round(c, w / 2, h / 2, Math.min(w, h) / 2 - 1);
        else digits(c, w, h);
    }

    private boolean fromRight() { return getLayoutDirection() == LAYOUT_DIRECTION_RTL; }

    private void digits(Canvas c, float w, float h) {
        paint.setTypeface(style == THIN ? LIGHT : MEDIUM);
        paint.setColor(Look.TEXT);
        paint.setTextSize(h * 1.1f);
        // The widest time, so the size stays the same all day.
        float widest = paint.measureText("00:00");
        if (widest > w) paint.setTextSize(paint.getTextSize() * w / widest);
        paint.setTextAlign(fromRight() ? Paint.Align.RIGHT : Paint.Align.LEFT);
        text(c, shown, fromRight() ? w : 0, h / 2);
    }

    /** Digits have no part under the line, so their middle is measured from their own height. */
    private void text(Canvas c, String s, float x, float y) { c.drawText(s, x, y + paint.getTextSize() * 0.355f, paint); }

    private void flip(Canvas c, float w, float h) {
        String[] two = shown.split(":");
        float gap = h * 0.08f, card = Math.min((w - gap) / 2, h * 1.12f), tall = Math.min(h, card / 1.05f);
        float left = fromRight() ? w - card * 2 - gap : 0, top = (h - tall) / 2;
        paint.setTypeface(NARROW);
        for (int i = 0; i < 2; i++) {
            box.set(left + i * (card + gap), top, left + i * (card + gap) + card, top + tall);
            paint.setShader(new LinearGradient(0, top, 0, top + tall, new int[]{0xFF3A3F48, 0xFF2A2E36, 0xFF1C1F25, 0xFF262A31},
                    new float[]{0, 0.495f, 0.505f, 1}, Shader.TileMode.CLAMP));
            c.drawRoundRect(box, tall * 0.13f, tall * 0.13f, paint);
            paint.setShader(null);
            paint.setColor(0xFFF4F6FA);
            paint.setTextSize(tall * 0.86f);
            text(c, two[i], box.centerX(), box.centerY());
            paint.setColor(0xCC0B0D10);
            c.drawRect(box.left, box.centerY() - tall * 0.009f, box.right, box.centerY() + tall * 0.009f, paint);
        }
    }

    private void round(Canvas c, float x, float y, float r) {
        boolean gauge = style == GAUGE;
        if (gauge) {
            paint.setShader(new LinearGradient(0, y - r, 0, y + r, 0xFFD5DAE1, 0xFF555B64, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r, paint);
            // Black in the middle, with a blue light around the edge.
            paint.setShader(new RadialGradient(x, y, r * 0.95f, new int[]{0xFF0A0D12, 0xFF0A0E15, 0xFF12407A, 0xFF4FA8FF},
                    new float[]{0, 0.8f, 0.95f, 1}, Shader.TileMode.CLAMP));
            c.drawCircle(x, y, r * 0.95f, paint);
            paint.setShader(null);
        } else {
            paint.setColor(0x24FFFFFF);
            c.drawCircle(x, y, r, paint);
        }
        paint.setTypeface(gauge ? NARROW : MEDIUM);
        for (int i = 0; i < 60; i++) {
            boolean hour = i % 5 == 0;
            if (!gauge && !hour) continue;
            paint.setColor(hour ? 0xFFFFFFFF : 0x99FFFFFF);
            paint.setStrokeWidth(r * (hour ? 0.035f : 0.014f));
            line(c, x, y, i / 60f, r * (gauge ? 0.87f : 0.9f), r * (hour ? 0.78f : 0.82f));
        }
        if (gauge) {
            paint.setColor(0xFFFFFFFF);
            paint.setTextSize(r * 0.23f);
            for (int i = 1; i <= 12; i++) {
                double a = Math.PI * i / 6;
                text(c, "" + i, x + (float) Math.sin(a) * r * 0.63f, y - (float) Math.cos(a) * r * 0.63f);
            }
            // The time again in figures, where a car shows its mileage.
            box.set(x - r * 0.27f, y + r * 0.2f, x + r * 0.27f, y + r * 0.44f);
            paint.setColor(0xFF0E2A4C);
            c.drawRoundRect(box, r * 0.04f, r * 0.04f, paint);
            paint.setColor(0xFFBFE0FF);
            paint.setTextSize(r * 0.2f);
            text(c, shown, x, box.centerY());
        }
        float hour = minutes % 720 / 720f, minute = minutes % 60 / 60f;
        paint.setColor(gauge ? 0xFFFFFFFF : Look.TEXT);
        paint.setStrokeWidth(r * (gauge ? 0.06f : 0.08f));
        line(c, x, y, hour, r * 0.46f, gauge ? -r * 0.08f : 0);
        paint.setColor(gauge ? 0xFFFF3B30 : accent);
        paint.setStrokeWidth(r * (gauge ? 0.04f : 0.05f));
        line(c, x, y, minute, r * 0.76f, gauge ? -r * 0.14f : 0);
        paint.setColor(gauge ? 0xFF20252D : accent);
        c.drawCircle(x, y, r * (gauge ? 0.1f : 0.07f), paint);
    }

    /** From one distance to another, at a part of the way around from the top. */
    private void line(Canvas c, float x, float y, float part, float from, float to) {
        double a = Math.PI * 2 * part;
        float dx = (float) Math.sin(a), dy = (float) -Math.cos(a);
        c.drawLine(x + dx * from, y + dy * from, x + dx * to, y + dy * to, paint);
    }
}
