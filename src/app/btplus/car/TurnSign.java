package app.btplus.car;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** An arrow for the next turn. It bends as far as the road does. */
final class TurnSign extends Drawable {
    private static final float THICK = 0.11f, HEAD = 0.17f, RING = 0.17f;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final boolean roundabout;
    /** In degrees: 0 goes straight on, 90 is right and -90 is left. */
    private final float angle;

    TurnSign(float angle, boolean roundabout, int color) {
        this.angle = angle;
        this.roundabout = roundabout;
        paint.setColor(color);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    @Override
    public void draw(Canvas c) {
        float size = Math.min(getBounds().width(), getBounds().height());
        c.save();
        c.translate(getBounds().exactCenterX() - size / 2, getBounds().exactCenterY() - size / 2);
        c.scale(size, size);
        paint.setStrokeWidth(THICK);
        paint.setStyle(Paint.Style.STROKE);
        if (!roundabout && Math.abs(angle) > 160) {
            // Back the way it came: an arch, to the side that the angle names.
            float side = angle < 0 ? -1 : 1, x = 0.5f - side * 0.18f, end = 0.5f + side * 0.18f;
            Path p = new Path();
            p.moveTo(x, 0.92f);
            p.lineTo(x, 0.34f);
            p.arcTo(new RectF(0.32f, 0.16f, 0.68f, 0.52f), side > 0 ? 180 : 0, side * 180);
            p.lineTo(end, 0.55f);
            c.drawPath(p, paint);
            head(c, end, 0.55f, 180);
        } else {
            float y = roundabout ? 0.46f : Math.abs(angle) > 100 ? 0.36f : 0.45f, from = roundabout ? RING : 0;
            double turn = Math.toRadians(angle);
            float dx = (float) Math.sin(turn), dy = (float) -Math.cos(turn);
            float x2 = 0.5f + dx * 0.27f, y2 = y + dy * 0.27f;
            if (roundabout) c.drawCircle(0.5f, y, RING, paint);
            Path p = new Path();
            p.moveTo(0.5f, 0.92f);
            p.lineTo(0.5f, y + from);
            if (roundabout) p.moveTo(0.5f + dx * from, y + dy * from);
            p.lineTo(x2, y2);
            c.drawPath(p, paint);
            head(c, x2, y2, angle);
        }
        c.restore();
    }

    private void head(Canvas c, float x, float y, float toward) {
        c.save();
        c.translate(x, y);
        c.rotate(toward);
        Path p = new Path();
        p.moveTo(-HEAD, 0);
        p.lineTo(0, -HEAD);
        p.lineTo(HEAD, 0);
        p.close();
        paint.setStyle(Paint.Style.FILL);
        c.drawPath(p, paint);
        c.restore();
    }

    @Override
    public void setAlpha(int a) { paint.setAlpha(a); }

    @Override
    public void setColorFilter(ColorFilter f) { paint.setColorFilter(f); }

    @Override
    public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
