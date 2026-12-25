package app.btplus.car;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/** A sign as a picture: on a colored square, next to the icons of real apps, or alone beside words. */
final class SignIcon extends Drawable {
    private final int sign, color, size;
    private int pen = Look.ON_ACCENT;
    private final boolean alone;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();

    SignIcon(int sign, int color) { this(sign, color, 96, false); }

    private SignIcon(int sign, int color, int size, boolean alone) {
        this.sign = sign;
        this.color = color;
        this.size = size;
        this.alone = alone;
    }

    /** A light sign on a quiet square, for what belongs to this app itself. */
    static SignIcon quiet(int sign) {
        SignIcon i = new SignIcon(sign, 0x2EFFFFFF);
        i.pen = Look.TEXT;
        return i;
    }

    static SignIcon alone(int sign, int color, int size) { return new SignIcon(sign, color, size, true); }

    @Override
    public void draw(Canvas c) {
        box.set(getBounds());
        float s = Math.min(box.width(), box.height());
        if (!alone) {
            paint.setColor(color);
            c.drawRoundRect(box, s * 0.26f, s * 0.26f, paint);
        }
        Signs.draw(c, sign, box.centerX(), box.centerY(), alone ? s : s * 0.62f, alone ? color : pen, paint);
    }

    @Override
    public int getIntrinsicWidth() { return size; }

    @Override
    public int getIntrinsicHeight() { return size; }

    @Override
    public void setAlpha(int a) {}

    @Override
    public void setColorFilter(ColorFilter f) {}

    @Override
    public int getOpacity() { return PixelFormat.TRANSLUCENT; }
}
