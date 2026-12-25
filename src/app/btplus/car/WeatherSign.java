package app.btplus.car;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** A small picture of the weather, on a square of 24 by 24. */
final class WeatherSign extends Drawable {
    private static final int SUN = 0xFFFFC857, MOON = 0xFFD7DEF0, CLOUD = 0xFFE6ECF2, DROPS = 0xFF7CC4FF;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String kind;

    /** sun, moon, partly, partlynight, cloud, rain, snow, storm or fog. Anything else is a cloud. */
    WeatherSign(String kind) { this.kind = kind; }

    @Override
    public void draw(Canvas c) {
        float s = Math.min(getBounds().width(), getBounds().height()) / 24f;
        c.save();
        c.translate(getBounds().left, getBounds().top);
        c.scale(s, s);
        if (kind.equals("sun")) {
            sun(c, 12, 12, 5);
        } else if (kind.equals("moon")) {
            moon(c, 12, 12, 8);
        } else {
            if (kind.equals("partly")) sun(c, 9.5f, 9, 4);
            if (kind.equals("partlynight")) moon(c, 9, 8.5f, 6);
            boolean low = kind.startsWith("partly");
            if (!low) c.translate(-3, kind.equals("cloud") ? -3.5f : -6);
            cloud(c);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(1.7f);
            if (kind.equals("rain") || kind.equals("fog")) {
                p.setColor(kind.equals("rain") ? DROPS : MOON);
                for (int i = 0; i < 3; i++) {
                    if (kind.equals("rain")) c.drawLine(11 + i * 4, 23, 10 + i * 4, 26, p);
                    else if (i < 2) c.drawLine(9 + i, 23.5f + i * 3, 20 + i, 23.5f + i * 3, p);
                }
            } else if (kind.equals("snow")) {
                p.setColor(0xFFFFFFFF);
                for (int i = 0; i < 3; i++) c.drawCircle(11 + i * 4, i == 1 ? 26 : 23.8f, 1.1f, p);
            } else if (kind.equals("storm")) {
                p.setColor(SUN);
                Path bolt = new Path();
                bolt.moveTo(16, 19.5f);
                bolt.lineTo(12, 25);
                bolt.lineTo(15, 25);
                bolt.lineTo(13.5f, 29);
                bolt.lineTo(18.5f, 23);
                bolt.lineTo(15.5f, 23);
                bolt.close();
                c.drawPath(bolt, p);
            }
        }
        c.restore();
    }

    private void sun(Canvas c, float x, float y, float r) {
        p.setColor(SUN);
        p.setStrokeWidth(1.8f);
        p.setStrokeCap(Paint.Cap.ROUND);
        c.drawCircle(x, y, r, p);
        for (int i = 0; i < 8; i++) {
            float dx = (float) Math.cos(Math.PI * i / 4), dy = (float) Math.sin(Math.PI * i / 4);
            c.drawLine(x + dx * (r + 2.3f), y + dy * (r + 2.3f), x + dx * (r + 3.7f), y + dy * (r + 3.7f), p);
        }
    }

    private void moon(Canvas c, float x, float y, float r) {
        p.setColor(MOON);
        Path full = new Path(), bite = new Path();
        full.addCircle(x, y, r, Path.Direction.CW);
        bite.addCircle(x + r * 0.55f, y - r * 0.35f, r * 0.85f, Path.Direction.CW);
        full.op(bite, Path.Op.DIFFERENCE);
        c.drawPath(full, p);
    }

    private void cloud(Canvas c) {
        p.setColor(CLOUD);
        c.drawCircle(11, 17, 3.4f, p);
        c.drawCircle(15.5f, 14.8f, 4.4f, p);
        c.drawCircle(19.5f, 17.3f, 3.1f, p);
        c.drawRoundRect(new RectF(8, 16.6f, 22.4f, 20.4f), 2, 2, p);
    }

    @Override
    public void setAlpha(int a) { p.setAlpha(a); }

    @Override
    public void setColorFilter(ColorFilter f) { p.setColorFilter(f); }

    @Override
    public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
